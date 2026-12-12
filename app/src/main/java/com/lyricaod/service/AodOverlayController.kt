package com.lyricaod.service

import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.lyricaod.di.ApplicationScope
import com.lyricaod.domain.model.AodOrientationMode
import com.lyricaod.domain.model.AppSettings
import com.lyricaod.domain.model.LyricsSyncState
import com.lyricaod.domain.model.MediaPlaybackState
import com.lyricaod.domain.model.SynchronizedLyrics
import com.lyricaod.domain.repository.MediaStateRepository
import com.lyricaod.domain.repository.SettingsRepository
import com.lyricaod.domain.usecase.LyricsSyncEngine
import com.lyricaod.domain.usecase.PositionInterpolator
import com.lyricaod.presentation.aod.AodScreen
import com.lyricaod.presentation.aod.AodUiState
import com.lyricaod.presentation.theme.LyricAodTheme
import com.lyricaod.util.AlbumArtColorExtractor
import com.lyricaod.util.AppLogger
import com.lyricaod.util.CoverPaletteColors
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

interface AodOverlayPresenter {
    val isShowing: Boolean
    fun show(onExitRequested: () -> Unit): Boolean
    fun hide()
}

object NoOpAodOverlayPresenter : AodOverlayPresenter {
    override val isShowing: Boolean = false
    override fun show(onExitRequested: () -> Unit): Boolean = false
    override fun hide() = Unit
}

/**
 * Renders the genuine Jetpack Compose [AodScreen] inside a fullscreen OLED-black
 * `TYPE_APPLICATION_OVERLAY` window when "Display over other apps" is granted.
 *
 * Satisfies Android 14/15 `BAL_ALLOW_SAW_PERMISSION` requirements so the lock-screen
 * [com.lyricaod.presentation.aod.AodActivity] can wake cleanly over lock screens, and serves as
 * a live interactive AOD overlay whenever overlay presentation is active.
 */
@Singleton
class AodOverlayController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val mediaStateRepository: MediaStateRepository,
    private val lyricsSyncEngine: LyricsSyncEngine,
    @ApplicationScope private val appScope: CoroutineScope
) : AodOverlayPresenter {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager: WindowManager? by lazy {
        context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    }

    @Volatile
    private var _isShowing = false
    override val isShowing: Boolean
        get() = _isShowing

    private var overlayView: ComposeView? = null
    private var overlayOwner: OverlayLifecycleOwner? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private var stateCollectionJob: Job? = null
    private var accentExtractionJob: Job? = null
    private var lastColoredBitmap: Bitmap? = null
    private var currentPalette: CoverPaletteColors = CoverPaletteColors()

    private val overlayUiState = MutableStateFlow(AodUiState())

    override fun show(onExitRequested: () -> Unit): Boolean {
        if (!Settings.canDrawOverlays(context)) {
            return false
        }
        if (_isShowing && overlayView != null) {
            return true
        }
        _isShowing = true
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return attachOnMain(onExitRequested)
        }
        mainHandler.post {
            if (_isShowing) {
                attachOnMain(onExitRequested)
            }
        }
        return true
    }

    override fun hide() {
        val wasActive = _isShowing || overlayView != null
        _isShowing = false
        stateCollectionJob?.cancel()
        stateCollectionJob = null
        accentExtractionJob?.cancel()
        accentExtractionJob = null
        lastColoredBitmap = null

        if (!wasActive) return
        lyricsSyncEngine.setOverlayVisible(false)
        if (Looper.myLooper() == Looper.getMainLooper()) {
            detachOnMain()
        } else {
            mainHandler.post { detachOnMain() }
        }
    }

    private fun attachOnMain(onExitRequested: () -> Unit): Boolean {
        if (overlayView != null) return true
        val wm = windowManager ?: run {
            _isShowing = false
            return false
        }

        val initialPlayback = mediaStateRepository.playbackState.value
        val initialSync = lyricsSyncEngine.syncState.value
        val initialLyrics = lyricsSyncEngine.activeLyrics.value
        val initialSettings = overlayUiState.value.settings
        val initialBrightness = initialSettings.aodBrightness

        overlayUiState.value = buildUiState(
            settings = overlayUiState.value.settings,
            playback = initialPlayback,
            syncState = initialSync,
            activeLyrics = initialLyrics,
            palette = currentPalette
        )

        val owner = OverlayLifecycleOwner().also { it.performCreate() }
        val composeView = ComposeView(context).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                val uiState by overlayUiState.collectAsStateWithLifecycle()
                LyricAodTheme {
                    AodScreen(
                        uiState = uiState,
                        onTogglePlayPause = { mediaStateRepository.togglePlayPause() },
                        onSkipPrevious = { mediaStateRepository.skipToPrevious() },
                        onSkipNext = { mediaStateRepository.skipToNext() },
                        onSeek = { mediaStateRepository.seekTo(it) },
                        onAdjustBrightness = { delta -> adjustBrightnessByPercent(delta) },
                        onRetryLyrics = { lyricsSyncEngine.retryCurrentTrack() },
                        onExit = {
                            hide()
                            onExitRequested()
                        }
                    )
                }
            }
        }

        val params = createLayoutParams(initialBrightness, initialSettings.orientationMode)

        return try {
            wm.addView(composeView, params)
            owner.performStartAndResume()
            applyImmersiveOverlayInsets(composeView)
            overlayView = composeView
            overlayOwner = owner
            overlayParams = params
            _isShowing = true
            lyricsSyncEngine.setOverlayVisible(true)
            startStateCollection()
            AppLogger.i(TAG, "AOD overlay attached")
            true
        } catch (e: Exception) {
            AppLogger.w(TAG, "Failed attaching AOD overlay window", e)
            owner.performDestroy()
            runCatching { wm.removeViewImmediate(composeView) }
            overlayView = null
            overlayOwner = null
            overlayParams = null
            _isShowing = false
            false
        }
    }

    private fun detachOnMain() {
        val view = overlayView
        val owner = overlayOwner
        overlayView = null
        overlayOwner = null
        overlayParams = null

        if (view != null) {
            try {
                view.disposeComposition()
                windowManager?.removeViewImmediate(view)
            } catch (e: Exception) {
                AppLogger.w(TAG, "Error removing AOD overlay window", e)
            }
        }
        owner?.performDestroy()
    }

    private fun startStateCollection() {
        stateCollectionJob?.cancel()
        stateCollectionJob = appScope.launch {
            combine(
                settingsRepository.settingsFlow,
                mediaStateRepository.playbackState,
                lyricsSyncEngine.syncState,
                lyricsSyncEngine.activeLyrics
            ) { settings, playback, syncState, activeLyrics ->
                OverlayInputs(settings, playback, syncState, activeLyrics)
            }.collect { inputs ->
                updateCoverAccent(inputs.playback.albumArt)
                val updated = buildUiState(
                    settings = inputs.settings,
                    playback = inputs.playback,
                    syncState = inputs.syncState,
                    activeLyrics = inputs.activeLyrics,
                    palette = currentPalette
                )
                overlayUiState.value = updated
                updateWindowAppearance(
                    brightness = inputs.settings.aodBrightness,
                    orientationMode = inputs.settings.orientationMode
                )
            }
        }
    }

    private fun updateCoverAccent(bitmap: Bitmap?) {
        if (bitmap === lastColoredBitmap) return
        lastColoredBitmap = bitmap
        accentExtractionJob?.cancel()
        if (bitmap == null) {
            currentPalette = CoverPaletteColors()
            overlayUiState.value = overlayUiState.value.copy(
                accentColorArgb = currentPalette.primaryArgb,
                secondaryAccentColorArgb = currentPalette.secondaryArgb,
                tertiaryAccentColorArgb = currentPalette.tertiaryArgb
            )
            return
        }
        accentExtractionJob = appScope.launch {
            val extracted = withContext(Dispatchers.Default) {
                AlbumArtColorExtractor.extractPalette(bitmap)
            }
            currentPalette = extracted
            overlayUiState.value = overlayUiState.value.copy(
                accentColorArgb = extracted.primaryArgb,
                secondaryAccentColorArgb = extracted.secondaryArgb,
                tertiaryAccentColorArgb = extracted.tertiaryArgb
            )
        }
    }

    private fun adjustBrightnessByPercent(deltaPercent: Int) {
        val currentPercent = (overlayUiState.value.settings.aodBrightness * 100f).roundToInt()
        val nextBrightness = (currentPercent + deltaPercent).coerceIn(1, 100) / 100f
        overlayUiState.value = overlayUiState.value.copy(
            settings = overlayUiState.value.settings.copy(aodBrightness = nextBrightness)
        )
        updateWindowAppearance(
            brightness = nextBrightness,
            orientationMode = overlayUiState.value.settings.orientationMode
        )
        appScope.launch {
            settingsRepository.setAodBrightness(nextBrightness)
        }
    }

    private fun updateWindowAppearance(
        brightness: Float,
        orientationMode: AodOrientationMode
    ) {
        val clamped = brightness.coerceIn(0.01f, 1.0f)
        val desiredOrientation = toScreenOrientation(orientationMode)
        mainHandler.post {
            val view = overlayView ?: return@post
            val params = overlayParams ?: return@post
            if (params.screenBrightness == clamped && params.screenOrientation == desiredOrientation) {
                return@post
            }
            params.screenBrightness = clamped
            params.screenOrientation = desiredOrientation
            runCatching { windowManager?.updateViewLayout(view, params) }
        }
    }

    private fun toScreenOrientation(mode: AodOrientationMode): Int = when (mode) {
        AodOrientationMode.VERTICAL -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        AodOrientationMode.HORIZONTAL -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    private fun buildUiState(
        settings: AppSettings,
        playback: MediaPlaybackState,
        syncState: LyricsSyncState,
        activeLyrics: SynchronizedLyrics?,
        palette: CoverPaletteColors
    ): AodUiState {
        val pos = PositionInterpolator.computeCurrentPositionMs(
            state = playback,
            nowElapsedRealtimeMs = SystemClock.elapsedRealtime()
        )
        return AodUiState(
            settings = settings,
            playbackState = playback,
            lyricsSyncState = syncState,
            activeLyrics = activeLyrics,
            displayPositionMs = pos,
            accentColorArgb = palette.primaryArgb,
            secondaryAccentColorArgb = palette.secondaryArgb,
            tertiaryAccentColorArgb = palette.tertiaryArgb,
            isSamplePreviewActive = false
        )
    }

    @Suppress("DEPRECATION")
    private fun createLayoutParams(
        brightness: Float,
        orientationMode: AodOrientationMode
    ): WindowManager.LayoutParams {
        val flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE

        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            screenBrightness = brightness.coerceIn(0.01f, 1.0f)
            screenOrientation = toScreenOrientation(orientationMode)
            gravity = Gravity.TOP or Gravity.START
            title = "LyricAodOverlay"
        }
    }

    private fun applyImmersiveOverlayInsets(view: ComposeView) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        view.post {
            runCatching {
                view.windowInsetsController?.apply {
                    hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                    systemBarsBehavior =
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            }
        }
    }

    private data class OverlayInputs(
        val settings: AppSettings,
        val playback: MediaPlaybackState,
        val syncState: LyricsSyncState,
        val activeLyrics: SynchronizedLyrics?
    )

    private class OverlayLifecycleOwner :
        LifecycleOwner,
        SavedStateRegistryOwner,
        ViewModelStoreOwner {

        private val lifecycleRegistry = LifecycleRegistry(this)
        private val savedStateController = SavedStateRegistryController.create(this)
        private val store = ViewModelStore()

        override val lifecycle: Lifecycle
            get() = lifecycleRegistry

        override val savedStateRegistry: SavedStateRegistry
            get() = savedStateController.savedStateRegistry

        override val viewModelStore: ViewModelStore
            get() = store

        fun performCreate() {
            savedStateController.performAttach()
            savedStateController.performRestore(null)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        }

        fun performStartAndResume() {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }

        fun performDestroy() {
            if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            }
            if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            }
            if (lifecycleRegistry.currentState != Lifecycle.State.DESTROYED) {
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            }
            store.clear()
        }
    }

    companion object {
        private const val TAG = "AodOverlayCtrl"
    }
}
