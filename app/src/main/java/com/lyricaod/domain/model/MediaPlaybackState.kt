package com.lyricaod.domain.model

import android.graphics.Bitmap

/**
 * UI-safe representation of an active status-bar notification icon.
 * Never leaks android.graphics.drawable.Icon or sensitive notification text into Composables.
 */
data class NotificationIconModel(
    val key: String,
    val packageName: String,
    val iconBitmap: Bitmap?
)

data class MediaPlaybackState(
    val isSpotifyAvailable: Boolean = false,
    val activePlayerName: String = "",
    val activePackageName: String = "",
    val isPlaying: Boolean = false,
    val trackTitle: String = "",
    val artistName: String = "",
    val albumArt: Bitmap? = null,
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val lastPositionUpdateTime: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val activeNotificationIcons: List<NotificationIconModel> = emptyList(),
    val playbackError: String? = null,
    val isControllerConnected: Boolean = false,
    val isPreviewMode: Boolean = false
) {
    val hasTrackMetadata: Boolean
        get() = trackTitle.isNotBlank() || artistName.isNotBlank()

    val resolvedPlayerName: String
        get() = activePlayerName.ifBlank { "Music Player" }
}
