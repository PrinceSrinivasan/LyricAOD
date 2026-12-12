package com.lyricaod.domain.usecase

import com.lyricaod.domain.model.LyricLine
import com.lyricaod.domain.model.LyricWord
import com.lyricaod.domain.model.LyricsSource
import com.lyricaod.domain.model.LyricsSyncState
import com.lyricaod.domain.model.SynchronizedLyrics

/**
 * Deterministic binary-search synchronization engine for line-level and word-level lyrics.
 */
object WordSyncEngine {

    private const val UPCOMING_LINES_COUNT = 3

    fun findActiveLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        if (positionMs < lines.first().startTimeMs) return -1

        var low = 0
        var high = lines.lastIndex
        var result = -1

        while (low <= high) {
            val mid = (low + high) ushr 1
            val lineStart = lines[mid].startTimeMs
            if (lineStart <= positionMs) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result
    }

    fun findActiveWordIndex(
        words: List<LyricWord>,
        positionMs: Long,
        isWordSynchronized: Boolean
    ): Int {
        if (!isWordSynchronized || words.isEmpty()) return -1
        if (positionMs < words.first().startTimeMs) return -1
        if (positionMs >= words.last().endTimeMs) return words.size

        var low = 0
        var high = words.lastIndex
        var candidate = -1

        while (low <= high) {
            val mid = (low + high) ushr 1
            if (words[mid].startTimeMs <= positionMs) {
                candidate = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return candidate
    }

    fun computeSyncState(
        lyrics: SynchronizedLyrics?,
        positionMs: Long,
        isLoading: Boolean = false,
        errorMessage: String? = null
    ): LyricsSyncState {
        val safePos = positionMs.coerceAtLeast(0L)
        if (lyrics == null || lyrics.lines.isEmpty()) {
            return LyricsSyncState(
                currentPositionMs = safePos,
                lyricsAvailable = false,
                isWordSynchronized = false,
                source = LyricsSource.NONE,
                isLoading = isLoading,
                errorMessage = errorMessage
            )
        }

        val lines = lyrics.lines
        val activeIndex = findActiveLineIndex(lines, safePos)

        val previousLine = if (activeIndex > 0) lines[activeIndex - 1] else null
        val currentLine = if (activeIndex >= 0) lines[activeIndex] else null
        val upcomingStart = (activeIndex + 1).coerceAtLeast(0)
        val upcomingLines = if (upcomingStart < lines.size) {
            lines.subList(
                upcomingStart,
                (upcomingStart + UPCOMING_LINES_COUNT).coerceAtMost(lines.size)
            )
        } else {
            emptyList()
        }

        val activeWordIndex = if (currentLine != null) {
            findActiveWordIndex(
                words = currentLine.words,
                positionMs = safePos,
                isWordSynchronized = lyrics.isWordSynchronized
            )
        } else {
            -1
        }

        val activeWordProgress = if (
            currentLine != null &&
            lyrics.isWordSynchronized &&
            activeWordIndex in currentLine.words.indices
        ) {
            val word = currentLine.words[activeWordIndex]
            val duration = (word.endTimeMs - word.startTimeMs).coerceAtLeast(1L)
            ((safePos - word.startTimeMs).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

        return LyricsSyncState(
            previousLine = previousLine,
            currentLine = currentLine,
            nextLine = upcomingLines.firstOrNull(),
            nextLines = upcomingLines,
            currentLineIndex = activeIndex,
            activeWordIndex = activeWordIndex,
            activeWordProgress = activeWordProgress,
            currentPositionMs = safePos,
            lyricsAvailable = true,
            isWordSynchronized = lyrics.isWordSynchronized,
            source = lyrics.source,
            isLoading = isLoading,
            errorMessage = errorMessage
        )
    }
}
