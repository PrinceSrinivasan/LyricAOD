package com.lyricaod.presentation.aod

import com.lyricaod.domain.model.AppSettings
import com.lyricaod.domain.model.LyricLine
import com.lyricaod.domain.model.LyricsSyncState
import com.lyricaod.domain.model.MediaPlaybackState
import com.lyricaod.domain.model.SynchronizedLyrics
import com.lyricaod.util.AlbumArtColorExtractor

data class AodUiState(
    val settings: AppSettings = AppSettings(),
    val playbackState: MediaPlaybackState = MediaPlaybackState(),
    val lyricsSyncState: LyricsSyncState = LyricsSyncState(),
    val activeLyrics: SynchronizedLyrics? = null,
    val displayPositionMs: Long = 0L,
    val accentColorArgb: Int = AlbumArtColorExtractor.DEFAULT_MUTED_ACCENT_ARGB,
    val secondaryAccentColorArgb: Int = AlbumArtColorExtractor.DEFAULT_SECONDARY_ACCENT_ARGB,
    val tertiaryAccentColorArgb: Int = AlbumArtColorExtractor.DEFAULT_TERTIARY_ACCENT_ARGB,
    val isSamplePreviewActive: Boolean = false,
    val isPauseTimeoutWarning: Boolean = false,
    val pauseCountdownSeconds: Int = 0
)

data class LyricsDisplaySnapshot(
    val previousLine: LyricLine? = null,
    val currentLine: LyricLine? = null,
    val nextLines: List<LyricLine> = emptyList(),
    val currentLineIndex: Int = -1,
    val activeWordIndex: Int = -1,
    val activeWordProgress: Float = 0f,
    val lyricsAvailable: Boolean = false,
    val isWordSynchronized: Boolean = false,
    val isLoading: Boolean = false,
    val sourceLabel: String = "",
    val errorMessage: String? = null
) {
    companion object {
        fun from(sync: LyricsSyncState): LyricsDisplaySnapshot = LyricsDisplaySnapshot(
            previousLine = sync.previousLine,
            currentLine = sync.currentLine,
            nextLines = sync.nextLines,
            currentLineIndex = sync.currentLineIndex,
            activeWordIndex = sync.activeWordIndex,
            activeWordProgress = sync.activeWordProgress,
            lyricsAvailable = sync.lyricsAvailable,
            isWordSynchronized = sync.isWordSynchronized,
            isLoading = sync.isLoading,
            sourceLabel = if (sync.lyricsAvailable) {
                val mode = if (sync.isWordSynchronized) "Word-synced" else "Line-synced"
                "$mode • ${sync.source.displayName}"
            } else {
                ""
            },
            errorMessage = sync.errorMessage
        )
    }
}
