package com.lyricaod.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class LyricsSource(val displayName: String) {
    BETTER_LYRICS("BetterLyrics"),
    LYRICS_PLUS("LyricsPlus"),
    ENHANCED_LRC("Enhanced LRC"),
    LRCLIB("LRCLIB"),
    WORD_PROVIDER("Word Sync Provider"),
    TRANSCRIPTION_ALIGNMENT("Audio Alignment"),
    NONE("Unavailable")
}

@Serializable
data class LyricWord(
    val text: String,
    val startTimeMs: Long,
    val endTimeMs: Long
)

@Serializable
data class LyricLine(
    val words: List<LyricWord>,
    val startTimeMs: Long,
    val endTimeMs: Long
) {
    val text: String
        get() = words.joinToString(separator = "") { it.text }

    val isInstrumentalGap: Boolean
        get() = words.isEmpty() || text.isBlank()
}

@Serializable
data class SynchronizedLyrics(
    val lines: List<LyricLine>,
    val source: LyricsSource,
    val isWordSynchronized: Boolean
)

data class TrackQuery(
    val title: String,
    val artist: String,
    val durationMs: Long = 0L
) {
    val isValid: Boolean
        get() = title.isNotBlank() && artist.isNotBlank()
}

sealed interface LyricsLookupResult {
    data class Success(
        val lyrics: SynchronizedLyrics,
        val rawSyncedLrc: String
    ) : LyricsLookupResult

    data class NotFound(
        val isInstrumental: Boolean = false,
        val reason: String = "No synced lyrics available"
    ) : LyricsLookupResult

    data class Error(
        val message: String,
        val isRetryable: Boolean = true
    ) : LyricsLookupResult
}

data class LyricsSyncState(
    val previousLine: LyricLine? = null,
    val currentLine: LyricLine? = null,
    val nextLine: LyricLine? = null,
    val nextLines: List<LyricLine> = emptyList(),
    val currentLineIndex: Int = -1,
    val activeWordIndex: Int = -1,
    val activeWordProgress: Float = 0f,
    val currentPositionMs: Long = 0L,
    val lyricsAvailable: Boolean = false,
    val isWordSynchronized: Boolean = false,
    val source: LyricsSource = LyricsSource.NONE,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)
