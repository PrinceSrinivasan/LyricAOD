package com.lyricaod.domain.model

enum class AodPresentationMode(val label: String, val description: String) {
    SMART_LOCK_SCREEN(
        label = "Smart Lock-Screen",
        description = "Attempts lock-screen display when permitted; falls back to an AOD notification when blocked by Android."
    ),
    NOTIFICATION_SHORTCUT_ONLY(
        label = "Notification Fallback Only",
        description = "Posts a persistent AOD launch notification while music plays without attempting background launches."
    ),
    MANUAL_ONLY(
        label = "Manual Only",
        description = "Monitors Spotify, YouTube Music, and Apple Music playback for Dashboard and manual AOD launches."
    )
}

enum class AodBackgroundMode(val label: String, val description: String) {
    NONE(
        label = "No Background",
        description = "Pure OLED black canvas (#000000) with no ambient color."
    ),
    STATIC_GRADIENT(
        label = "Static Gradient",
        description = "Subtle stationary glow sampled from the album cover."
    ),
    MOVING_GRADIENT(
        label = "Moving Gradient",
        description = "Slow organic Apple Music-style ambient color motion from the cover."
    )
}

enum class AodOrientationMode(val label: String, val description: String) {
    VERTICAL(
        label = "Vertical",
        description = "Portrait layout with top header, centered lyrics, and bottom controls."
    ),
    HORIZONTAL(
        label = "Horizontal",
        description = "Landscape split with clock, cover, player, and brightness on the left and lyrics on the right."
    )
}

data class AppSettings(
    val isMasterEnabled: Boolean = false,
    val use24HourClock: Boolean = true,
    val showAlbumArt: Boolean = true,
    val showNotificationIcons: Boolean = true,
    val lyricsFontSizeSp: Float = 30f,
    val aodBrightness: Float = 0.25f,
    val pauseTimeoutSeconds: Int = 6,
    val burnInProtectionEnabled: Boolean = true,
    val burnInShiftIntervalSeconds: Int = 60,
    val presentationMode: AodPresentationMode = AodPresentationMode.SMART_LOCK_SCREEN,
    val lyricFont: LyricFont = LyricFont.INTER_MEDIUM,
    val lyricsUppercase: Boolean = false,
    val backgroundMode: AodBackgroundMode = AodBackgroundMode.STATIC_GRADIENT,
    val orientationMode: AodOrientationMode = AodOrientationMode.VERTICAL
)
