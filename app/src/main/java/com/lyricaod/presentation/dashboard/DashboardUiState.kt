package com.lyricaod.presentation.dashboard

import com.lyricaod.domain.model.AppSettings
import com.lyricaod.domain.model.ConnectionStatus
import com.lyricaod.domain.model.MediaPlaybackState
import com.lyricaod.domain.model.PermissionState
import com.lyricaod.service.PresentationOutcome

data class DashboardUiState(
    val settings: AppSettings = AppSettings(),
    val permissionState: PermissionState = PermissionState(),
    val connectionStatus: ConnectionStatus = ConnectionStatus(),
    val playbackState: MediaPlaybackState = MediaPlaybackState(),
    val interpolatedPositionMs: Long = 0L,
    val presentationOutcome: PresentationOutcome = PresentationOutcome.IDLE
)
