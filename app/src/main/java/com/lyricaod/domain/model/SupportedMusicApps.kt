package com.lyricaod.domain.model

data class MusicAppSpec(
    val packageName: String,
    val displayName: String
)

/**
 * Supported media applications for real-time MediaSession playback & lyric synchronization.
 */
object SupportedMusicApps {
    const val SPOTIFY_PACKAGE = "com.spotify.music"
    const val YOUTUBE_MUSIC_PACKAGE = "com.google.android.apps.youtube.music"
    const val YOUTUBE_MUSIC_REVANCED_PACKAGE = "app.revanced.android.apps.youtube.music"
    const val YOUTUBE_MUSIC_MORPHE_PACKAGE = "app.morphe.android.apps.youtube.music"
    const val APPLE_MUSIC_PACKAGE = "com.apple.android.music"

    val ALL: List<MusicAppSpec> = listOf(
        MusicAppSpec(SPOTIFY_PACKAGE, "Spotify"),
        MusicAppSpec(YOUTUBE_MUSIC_PACKAGE, "YouTube Music"),
        MusicAppSpec(YOUTUBE_MUSIC_REVANCED_PACKAGE, "YouTube Music"),
        MusicAppSpec(YOUTUBE_MUSIC_MORPHE_PACKAGE, "YouTube Music"),
        MusicAppSpec(APPLE_MUSIC_PACKAGE, "Apple Music")
    )

    val PACKAGES: Set<String> = ALL.mapTo(linkedSetOf()) { it.packageName }

    fun displayNameFor(packageName: String?): String? =
        ALL.firstOrNull { it.packageName == packageName }?.displayName

    fun isSupported(packageName: String?): Boolean =
        packageName != null && packageName in PACKAGES
}
