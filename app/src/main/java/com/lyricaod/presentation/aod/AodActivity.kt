package com.lyricaod.presentation.aod

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.lyricaod.domain.model.AodOrientationMode
import com.lyricaod.presentation.theme.LyricAodTheme
import com.lyricaod.service.AodPresentationCoordinator
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class AodActivity : ComponentActivity() {

    @Inject
    lateinit var presentationCoordinator: AodPresentationCoordinator

    private val viewModel: AodViewModel by viewModels()
    private var launchedOnLockScreen: Boolean = false
    private var unlockReceiverRegistered: Boolean = false

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_USER_PRESENT && launchedOnLockScreen) {
                finish()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setShowWhenLocked(true)
        setTurnScreenOn(intent.getBooleanExtra(EXTRA_ALLOW_TURN_SCREEN_ON, false))
        hideSystemBars()

        applyLaunchExtras(intent)
        registerUnlockReceiverIfNeeded()
        applyOrientation(viewModel.uiState.value.settings.orientationMode)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.closeEvents.collect {
                        finish()
                    }
                }
                launch {
                    viewModel.uiState
                        .map { it.settings.orientationMode }
                        .distinctUntilChanged()
                        .collect { mode ->
                            applyOrientation(mode)
                        }
                }
            }
        }

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(uiState.settings.aodBrightness) {
                applyScreenBrightness(uiState.settings.aodBrightness)
            }

            LyricAodTheme {
                AodScreen(
                    uiState = uiState,
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onSkipPrevious = viewModel::skipToPrevious,
                    onSkipNext = viewModel::skipToNext,
                    onSeek = viewModel::seekTo,
                    onAdjustBrightness = viewModel::adjustBrightnessByPercent,
                    onRetryLyrics = viewModel::retryLyrics,
                    onExit = {
                        presentationCoordinator.onUserDismissedAod()
                        finish()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        setTurnScreenOn(intent.getBooleanExtra(EXTRA_ALLOW_TURN_SCREEN_ON, false))
        applyLaunchExtras(intent)
    }

    override fun onResume() {
        super.onResume()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()
        presentationCoordinator.onAodVisibleChanged(true)
        viewModel.onVisibilityChanged(true)
    }

    override fun onPause() {
        presentationCoordinator.onAodVisibleChanged(false)
        viewModel.onVisibilityChanged(false)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        hideSystemBars()
    }

    override fun onDestroy() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        unregisterUnlockReceiver()
        super.onDestroy()
    }

    private fun applyLaunchExtras(launchIntent: Intent?) {
        val isPreview = launchIntent?.getBooleanExtra(EXTRA_PREVIEW_MODE, false) ?: false
        val fromLockScreen = launchIntent?.getBooleanExtra(EXTRA_LOCK_SCREEN_MODE, false) ?: false
        launchedOnLockScreen = fromLockScreen && !isPreview
        viewModel.setPreviewRequested(isPreview)
    }

    private fun registerUnlockReceiverIfNeeded() {
        if (unlockReceiverRegistered) return
        val filter = IntentFilter(Intent.ACTION_USER_PRESENT)
        ContextCompat.registerReceiver(
            this,
            unlockReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        unlockReceiverRegistered = true
    }

    private fun unregisterUnlockReceiver() {
        if (!unlockReceiverRegistered) return
        try {
            unregisterReceiver(unlockReceiver)
        } catch (_: IllegalArgumentException) {
            // Receiver already unregistered.
        }
        unlockReceiverRegistered = false
    }

    private fun hideSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun applyScreenBrightness(brightness: Float) {
        val attributes = window.attributes
        val clamped = brightness.coerceIn(0.01f, 1.0f)
        if (attributes.screenBrightness != clamped) {
            attributes.screenBrightness = clamped
            window.attributes = attributes
        }
    }

    private fun applyOrientation(mode: AodOrientationMode) {
        val desiredOrientation = when (mode) {
            AodOrientationMode.VERTICAL -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            AodOrientationMode.HORIZONTAL -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        if (requestedOrientation != desiredOrientation) {
            requestedOrientation = desiredOrientation
            hideSystemBars()
        }
    }

    companion object {
        const val EXTRA_PREVIEW_MODE = "extra_preview_mode"
        const val EXTRA_LOCK_SCREEN_MODE = "extra_lock_screen_mode"
        const val EXTRA_ALLOW_TURN_SCREEN_ON = "extra_allow_turn_screen_on"

        fun createIntent(
            context: Context,
            previewMode: Boolean = false,
            lockScreenMode: Boolean = false,
            allowTurnScreenOn: Boolean = false
        ): Intent = Intent(context, AodActivity::class.java).apply {
            putExtra(EXTRA_PREVIEW_MODE, previewMode)
            putExtra(EXTRA_LOCK_SCREEN_MODE, lockScreenMode)
            putExtra(EXTRA_ALLOW_TURN_SCREEN_ON, allowTurnScreenOn)
        }
    }
}
