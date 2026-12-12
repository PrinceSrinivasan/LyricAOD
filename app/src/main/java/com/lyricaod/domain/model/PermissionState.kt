package com.lyricaod.domain.model

data class PermissionState(
    val isSpotifyInstalled: Boolean = false,
    val installedMusicApps: List<String> = emptyList(),
    val hasNotificationAccess: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val hasPostNotificationsPermission: Boolean = true,
    val isIgnoringBatteryOptimizations: Boolean = false,
    val isNotificationListenerConnected: Boolean = false,
    val isPostNotificationsRequired: Boolean = false
) {
    val hasAnyMusicAppInstalled: Boolean
        get() = isSpotifyInstalled || installedMusicApps.isNotEmpty()
}

enum class ServiceStatusLevel {
    CONNECTED,
    WARNING,
    DISCONNECTED
}

data class ConnectionStatus(
    val spotifyDetected: Boolean = false,
    val detectedMusicApps: List<String> = emptyList(),
    val activePlayerName: String = "",
    val notificationAccessGranted: Boolean = false,
    val mediaSessionAvailable: Boolean = false,
    val lyricsServiceConnected: Boolean = false,
    val lyricsStatusMessage: String = "Idle"
)
