package com.lyricaod.service

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.os.SystemClock
import com.lyricaod.di.ApplicationScope
import com.lyricaod.domain.model.AodPresentationMode
import com.lyricaod.domain.model.AppSettings
import com.lyricaod.domain.model.MediaPlaybackState
import com.lyricaod.domain.repository.MediaStateRepository
import com.lyricaod.domain.repository.SettingsRepository
import com.lyricaod.presentation.aod.AodActivity
import com.lyricaod.receiver.ScreenStateReceiver
import com.lyricaod.util.AppLogger
import com.lyricaod.util.PermissionChecker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

enum class PresentationOutcome(val summary: String) {
    IDLE("Waiting for playback"),
    MANUAL_ONLY("Manual launch mode"),
    LAUNCHED_ON_LOCK_SCREEN("Lock-screen AOD launch requested (fallback notification active)"),
    OVERLAY_ACTIVE("AOD overlay active (Display Over Other Apps)"),
    FALLBACK_NOTIFICATION_ACTIVE("Notification fallback active (tap notification to open AOD)"),
    FALLBACK_PERMISSION_MISSING("Background launch restricted; grant Notification Permission for fallback"),
    SCREEN_OFF_RECORDED("Screen off recorded; waiting for wake event")
}

/**
 * Coordinates screen-state events, optional Display Over Other Apps overlay presentation,
 * automatic lock-screen AOD launches on screen-off / screen-on while music is playing,
 * and permitted fallback notifications when OS BAL blocks background launch.
 */
@Singleton
class AodPresentationCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val mediaStateRepository: MediaStateRepository,
    private val fallbackNotifier: AodFallbackNotifier,
    private val permissionChecker: PermissionChecker,
    private val overlayPresenter: AodOverlayPresenter,
    @ApplicationScope private val appScope: CoroutineScope
) {
    private val _presentationOutcome = MutableStateFlow(PresentationOutcome.IDLE)
    val presentationOutcome: StateFlow<PresentationOutcome> = _presentationOutcome.asStateFlow()

    private val _isScreenOn = MutableStateFlow(readInitialScreenOn())
    val isScreenOn: StateFlow<Boolean> = _isScreenOn.asStateFlow()

    @Volatile
    private var isStarted = false

    @Volatile
    private var latestSettings = AppSettings()

    @Volatile
    private var latestPlayback = MediaPlaybackState()

    @Volatile
    private var isAodVisible = false

    @Volatile
    private var lastAodPauseElapsedMs = 0L

    @Volatile
    private var dismissedInCurrentLockCycle = false

    @Volatile
    private var unlockedInCurrentSession = false

    private var pendingScreenOffLaunchJob: Job? = null
    private var overlayLaunchJob: Job? = null
    private var overlayPauseTimeoutJob: Job? = null

    private val screenStateReceiver = ScreenStateReceiver(
        onScreenOff = { handleScreenOff() },
        onScreenOn = { handleScreenOn() },
        onUserPresent = { handleUserPresent() }
    )

    init {
        appScope.launch {
            combine(
                settingsRepository.settingsFlow,
                mediaStateRepository.playbackState
            ) { settings, playback ->
                settings to playback
            }.collect { (settings, playback) ->
                latestSettings = settings
                latestPlayback = playback
                if (isStarted) {
                    reconcilePresentation(triggerLockScreenAttempt = false, allowTurnScreenOn = false)
                }
            }
        }
    }

    fun start() {
        if (isStarted) return
        isStarted = true
        _isScreenOn.value = readInitialScreenOn()
        screenStateReceiver.register(context)
        reconcilePresentation(triggerLockScreenAttempt = false, allowTurnScreenOn = false)
    }

    fun stop() {
        if (!isStarted &&
            _presentationOutcome.value == PresentationOutcome.IDLE &&
            !overlayPresenter.isShowing
        ) {
            return
        }
        isStarted = false
        pendingScreenOffLaunchJob?.cancel()
        pendingScreenOffLaunchJob = null
        overlayLaunchJob?.cancel()
        overlayLaunchJob = null
        overlayPauseTimeoutJob?.cancel()
        overlayPauseTimeoutJob = null
        dismissedInCurrentLockCycle = false
        unlockedInCurrentSession = false
        overlayPresenter.hide()
        screenStateReceiver.unregister(context)
        fallbackNotifier.dismiss()
        _presentationOutcome.value = PresentationOutcome.IDLE
    }

    fun onAodVisibleChanged(visible: Boolean) {
        isAodVisible = visible
        if (visible) {
            overlayLaunchJob?.cancel()
            overlayLaunchJob = null
            overlayPauseTimeoutJob?.cancel()
            overlayPauseTimeoutJob = null
            overlayPresenter.hide()
        } else {
            lastAodPauseElapsedMs = SystemClock.elapsedRealtime()
        }
    }

    fun onUserDismissedAod() {
        dismissedInCurrentLockCycle = true
        isAodVisible = false
        overlayLaunchJob?.cancel()
        overlayLaunchJob = null
        overlayPauseTimeoutJob?.cancel()
        overlayPauseTimeoutJob = null
        overlayPresenter.hide()
        lastAodPauseElapsedMs = SystemClock.elapsedRealtime()
    }

    internal fun handleScreenOff() {
        _isScreenOn.value = false
        dismissedInCurrentLockCycle = false
        unlockedInCurrentSession = false
        pendingScreenOffLaunchJob?.cancel()
        overlayLaunchJob?.cancel()
        overlayLaunchJob = null
        overlayPauseTimeoutJob?.cancel()
        overlayPauseTimeoutJob = null

        if (!isStarted) return

        val settings = latestSettings
        val playback = latestPlayback
        val recentlyExitedAod = lastAodPauseElapsedMs > 0L &&
            (SystemClock.elapsedRealtime() - lastAodPauseElapsedMs) in 0L..1_800L

        // If the user pressed power while AOD was already visible, let the screen stay off instead of re-waking it.
        if (isAodVisible || recentlyExitedAod || overlayPresenter.isShowing) {
            overlayPresenter.hide()
            _presentationOutcome.value = if (playback.isPlaying) {
                PresentationOutcome.SCREEN_OFF_RECORDED
            } else {
                PresentationOutcome.IDLE
            }
            return
        }

        if (!settings.isMasterEnabled || !playback.isControllerConnected || !playback.isPlaying) {
            return
        }

        if (settings.presentationMode == AodPresentationMode.SMART_LOCK_SCREEN) {
            // Delay briefly so the power-off transition completes before waking into the pure-black AOD interface.
            pendingScreenOffLaunchJob = appScope.launch {
                delay(SCREEN_OFF_LAUNCH_DELAY_MS)
                if (!isStarted || _isScreenOn.value || isAodVisible) return@launch
                if (!latestPlayback.isPlaying || !latestPlayback.isControllerConnected) return@launch
                withContext(Dispatchers.Main) {
                    reconcilePresentation(
                        triggerLockScreenAttempt = true,
                        allowTurnScreenOn = true
                    )
                }
            }
        } else {
            reconcilePresentation(triggerLockScreenAttempt = false, allowTurnScreenOn = false)
        }
    }

    internal fun handleScreenOn() {
        _isScreenOn.value = true
        pendingScreenOffLaunchJob?.cancel()
        pendingScreenOffLaunchJob = null

        if (!isStarted) return
        val shouldAttempt = !isAodVisible &&
            !dismissedInCurrentLockCycle &&
            overlayLaunchJob?.isActive != true &&
            (!unlockedInCurrentSession || isKeyguardLocked())
        reconcilePresentation(
            triggerLockScreenAttempt = shouldAttempt,
            allowTurnScreenOn = false
        )
    }

    internal fun handleUserPresent() {
        dismissedInCurrentLockCycle = false
        unlockedInCurrentSession = true
        pendingScreenOffLaunchJob?.cancel()
        pendingScreenOffLaunchJob = null
        overlayLaunchJob?.cancel()
        overlayLaunchJob = null
        overlayPauseTimeoutJob?.cancel()
        overlayPauseTimeoutJob = null
        overlayPresenter.hide()
        if (!isStarted) return
        reconcilePresentation(triggerLockScreenAttempt = false, allowTurnScreenOn = false)
    }

    private fun reconcilePresentation(
        triggerLockScreenAttempt: Boolean,
        allowTurnScreenOn: Boolean
    ) {
        val settings = latestSettings
        val playback = latestPlayback

        if (!settings.isMasterEnabled || !playback.isControllerConnected || !playback.hasTrackMetadata) {
            overlayLaunchJob?.cancel()
            overlayPauseTimeoutJob?.cancel()
            overlayPresenter.hide()
            fallbackNotifier.dismiss()
            _presentationOutcome.value = PresentationOutcome.IDLE
            return
        }

        when (settings.presentationMode) {
            AodPresentationMode.MANUAL_ONLY -> {
                overlayLaunchJob?.cancel()
                overlayPauseTimeoutJob?.cancel()
                overlayPresenter.hide()
                fallbackNotifier.dismiss()
                _presentationOutcome.value = PresentationOutcome.MANUAL_ONLY
            }

            AodPresentationMode.NOTIFICATION_SHORTCUT_ONLY -> {
                overlayLaunchJob?.cancel()
                overlayPauseTimeoutJob?.cancel()
                overlayPresenter.hide()
                if (playback.isPlaying) {
                    val posted = fallbackNotifier.showOrUpdate(playback)
                    _presentationOutcome.value = if (posted) {
                        PresentationOutcome.FALLBACK_NOTIFICATION_ACTIVE
                    } else {
                        PresentationOutcome.FALLBACK_PERMISSION_MISSING
                    }
                } else {
                    fallbackNotifier.dismiss()
                    _presentationOutcome.value = PresentationOutcome.IDLE
                }
            }

            AodPresentationMode.SMART_LOCK_SCREEN -> {
                if (!playback.isPlaying) {
                    overlayLaunchJob?.cancel()
                    fallbackNotifier.dismiss()
                    if (overlayPresenter.isShowing) {
                        scheduleOverlayPauseTimeout(settings.pauseTimeoutSeconds)
                    } else {
                        overlayPauseTimeoutJob?.cancel()
                        _presentationOutcome.value = PresentationOutcome.IDLE
                    }
                    return
                }

                overlayPauseTimeoutJob?.cancel()
                overlayPauseTimeoutJob = null
                val notificationPosted = fallbackNotifier.showOrUpdate(playback)

                if (triggerLockScreenAttempt && !isAodVisible) {
                    val overlayShown = permissionChecker.hasOverlayPermission() &&
                        overlayPresenter.show { onUserDismissedAod() }

                    if (overlayShown) {
                        overlayLaunchJob?.cancel()
                        overlayLaunchJob = appScope.launch(Dispatchers.Main) {
                            delay(OVERLAY_BAL_WARMUP_MS)
                            if (!isStarted || isAodVisible || dismissedInCurrentLockCycle || !latestPlayback.isPlaying) {
                                return@launch
                            }
                            attemptLockScreenActivityLaunch(allowTurnScreenOn = allowTurnScreenOn)
                        }
                        _presentationOutcome.value = PresentationOutcome.OVERLAY_ACTIVE
                    } else {
                        val launched = attemptLockScreenActivityLaunch(allowTurnScreenOn = allowTurnScreenOn)
                        _presentationOutcome.value = when {
                            launched -> PresentationOutcome.LAUNCHED_ON_LOCK_SCREEN
                            notificationPosted -> PresentationOutcome.FALLBACK_NOTIFICATION_ACTIVE
                            else -> PresentationOutcome.FALLBACK_PERMISSION_MISSING
                        }
                    }
                } else if (overlayPresenter.isShowing) {
                    _presentationOutcome.value = PresentationOutcome.OVERLAY_ACTIVE
                } else if (!_isScreenOn.value) {
                    _presentationOutcome.value = PresentationOutcome.SCREEN_OFF_RECORDED
                } else {
                    _presentationOutcome.value = if (notificationPosted) {
                        PresentationOutcome.FALLBACK_NOTIFICATION_ACTIVE
                    } else {
                        PresentationOutcome.FALLBACK_PERMISSION_MISSING
                    }
                }
            }
        }
    }

    private fun scheduleOverlayPauseTimeout(pauseTimeoutSeconds: Int) {
        if (overlayPauseTimeoutJob?.isActive == true) return
        val timeoutMs = pauseTimeoutSeconds.coerceIn(1, 30) * 1_000L
        overlayPauseTimeoutJob = appScope.launch {
            delay(timeoutMs)
            if (!overlayPresenter.isShowing || latestPlayback.isPlaying) return@launch
            withContext(Dispatchers.Main) {
                overlayPresenter.hide()
                if (!latestPlayback.isPlaying) {
                    _presentationOutcome.value = PresentationOutcome.IDLE
                }
            }
        }
    }

    private fun attemptLockScreenActivityLaunch(allowTurnScreenOn: Boolean): Boolean {
        return try {
            val intent = AodActivity.createIntent(
                context = context,
                previewMode = false,
                lockScreenMode = true,
                allowTurnScreenOn = allowTurnScreenOn
            ).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            AppLogger.i(TAG, "Background lock-screen launch blocked by OS; fallback notification remains active: ${e.message}")
            false
        }
    }

    private fun readInitialScreenOn(): Boolean {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return true
        return powerManager.isInteractive
    }

    private fun isKeyguardLocked(): Boolean {
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            ?: return false
        return keyguard.isKeyguardLocked
    }

    companion object {
        private const val TAG = "AodPresentationCoord"
        private const val SCREEN_OFF_LAUNCH_DELAY_MS = 320L
        private const val OVERLAY_BAL_WARMUP_MS = 120L
    }
}
