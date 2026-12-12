package com.lyricaod.presentation.dashboard

import android.content.Intent
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lyricaod.data.repository.MediaStateRepositoryImpl
import com.lyricaod.domain.model.AodOrientationMode
import com.lyricaod.domain.model.ConnectionStatus
import com.lyricaod.domain.repository.MediaStateRepository
import com.lyricaod.domain.repository.SettingsRepository
import com.lyricaod.domain.usecase.LyricsSyncEngine
import com.lyricaod.domain.usecase.PositionInterpolator
import com.lyricaod.service.AodPresentationCoordinator
import com.lyricaod.util.PermissionChecker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val mediaStateRepository: MediaStateRepository,
    private val mediaStateRepositoryImpl: MediaStateRepositoryImpl,
    private val lyricsSyncEngine: LyricsSyncEngine,
    private val presentationCoordinator: AodPresentationCoordinator,
    private val permissionChecker: PermissionChecker
) : ViewModel() {

    private val _permissionState = MutableStateFlow(
        permissionChecker.getPermissionState(mediaStateRepositoryImpl.listenerConnected.value)
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    private val interpolatedPositionFlow = mediaStateRepository.playbackState
        .flatMapLatest { state ->
            if (state.isPlaying && state.hasTrackMetadata) {
                flow {
                    while (true) {
                        emit(
                            PositionInterpolator.computeCurrentPositionMs(
                                state = state,
                                nowElapsedRealtimeMs = SystemClock.elapsedRealtime()
                            )
                        )
                        delay(500L)
                    }
                }
            } else {
                flowOf(
                    PositionInterpolator.computeCurrentPositionMs(
                        state = state,
                        nowElapsedRealtimeMs = SystemClock.elapsedRealtime()
                    )
                )
            }
        }

    val uiState: StateFlow<DashboardUiState> = combine(
        settingsRepository.settingsFlow,
        _permissionState,
        mediaStateRepository.playbackState,
        interpolatedPositionFlow,
        combine(
            lyricsSyncEngine.serviceStatus,
            presentationCoordinator.presentationOutcome
        ) { lyricsInfo, outcome -> lyricsInfo to outcome }
    ) { settings, permissions, playback, positionMs, servicePair ->
        val (lyricsInfo, outcome) = servicePair
        val connectionStatus = ConnectionStatus(
            spotifyDetected = permissions.hasAnyMusicAppInstalled,
            detectedMusicApps = permissions.installedMusicApps,
            activePlayerName = playback.activePlayerName,
            notificationAccessGranted = permissions.hasNotificationAccess,
            mediaSessionAvailable = playback.isControllerConnected,
            lyricsServiceConnected = lyricsInfo.connected,
            lyricsStatusMessage = lyricsInfo.message
        )
        DashboardUiState(
            settings = settings,
            permissionState = permissions,
            connectionStatus = connectionStatus,
            playbackState = playback,
            interpolatedPositionMs = positionMs,
            presentationOutcome = outcome
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = DashboardUiState(permissionState = _permissionState.value)
    )

    init {
        viewModelScope.launch {
            mediaStateRepositoryImpl.listenerConnected.collect { connected ->
                refreshPermissions(connected)
            }
        }
    }

    fun refreshPermissions(
        isListenerConnected: Boolean = mediaStateRepositoryImpl.listenerConnected.value
    ) {
        permissionChecker.requestListenerRebindIfNeeded(isListenerConnected)
        mediaStateRepositoryImpl.refreshSpotifyAvailability()
        _permissionState.value = permissionChecker.getPermissionState(isListenerConnected)
    }

    fun setMasterEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setMasterEnabled(enabled)
        }
    }

    fun setOrientationMode(mode: AodOrientationMode) {
        viewModelScope.launch {
            settingsRepository.setOrientationMode(mode)
        }
    }

    fun togglePlayPause() = mediaStateRepository.togglePlayPause()

    fun skipToNext() = mediaStateRepository.skipToNext()

    fun skipToPrevious() = mediaStateRepository.skipToPrevious()

    fun notificationAccessIntent(): Intent = permissionChecker.createNotificationListenerSettingsIntent()

    fun overlayPermissionIntent(): Intent = permissionChecker.createOverlaySettingsIntent()

    fun batteryOptimizationIntent(): Intent = permissionChecker.createBatteryOptimizationIntent()

    fun appNotificationSettingsIntent(): Intent = permissionChecker.createAppNotificationSettingsIntent()

    fun appDetailsSettingsIntent(): Intent = permissionChecker.createAppDetailsSettingsIntent()
}
