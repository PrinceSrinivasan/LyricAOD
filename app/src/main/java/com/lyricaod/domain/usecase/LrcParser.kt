package com.lyricaod.domain.usecase

import com.lyricaod.domain.model.LyricLine
import com.lyricaod.domain.model.LyricWord
import com.lyricaod.domain.model.LyricsSource
import com.lyricaod.domain.model.SynchronizedLyrics

/**
 * Parses standard LRC ([mm:ss.xx], [mm:ss.xxx]) and Enhanced LRC (<mm:ss.xx>, <mm:ss.xxx>)
 * lyrics without inventing word timestamps for line-synchronized files.
 */
object LrcParser {

    private val lineTimestampRegex = Regex("\\[(\\d{1,3}):(\\d{2})(?:\\.(\\d{1,3}))?\\]")
    private val wordTimestampRegex = Regex("<(\\d{1,3}):(\\d{2})(?:\\.(\\d{1,3}))?>")
    private val offsetTagRegex = Regex("^\\[offset:\\s*([+-]?\\d+)\\s*\\]$", RegexOption.IGNORE_CASE)
    private val metadataTagRegex = Regex("^\\[(ar|ti|al|au|length|by|re|ve|la):.*\\]$", RegexOption.IGNORE_CASE)

    private const val DEFAULT_FINAL_LINE_DURATION_MS = 5_000L
    private const val DEFAULT_FINAL_WORD_DURATION_MS = 800L

    private data class RawParsedLine(
        val timeMs: Long,
        val baseTimeMs: Long,
        val body: String
    )

    fun parse(rawLrc: String?, trackDurationMs: Long = 0L): SynchronizedLyrics {
        if (rawLrc.isNullOrBlank()) {
            return SynchronizedLyrics(
                lines = emptyList(),
                source = LyricsSource.NONE,
                isWordSynchronized = false
            )
        }

        val lines = rawLrc.lines()
        var offsetMs = 0L

        // First pass: capture [offset:±ms] so it applies regardless of line position in the file.
        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            val offsetMatch = offsetTagRegex.matchEntire(trimmed)
            if (offsetMatch != null) {
                offsetMs = offsetMatch.groupValues[1].toLongOrNull() ?: 0L
            }
        }

        val rawEntries = mutableListOf<RawParsedLine>()
        var hasWordTimestamps = false

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            if (offsetTagRegex.matches(trimmed) || metadataTagRegex.matches(trimmed)) continue

            val tagMatches = lineTimestampRegex.findAll(trimmed).toList()
            if (tagMatches.isEmpty()) {
                // Ignore lines with invalid or missing timestamps safely.
                continue
            }

            // Collect leading contiguous/all line-level timestamps and extract body after the last tag.
            val parsedTimes = mutableListOf<Long>()
            var lastTagEnd = 0
            for (match in tagMatches) {
                val ms = parseTimestampMatch(match)
                if (ms != null) {
                    parsedTimes += ms
                    lastTagEnd = match.range.last + 1
                }
            }

            if (parsedTimes.isEmpty()) continue

            val body = trimmed.substring(lastTagEnd)
            if (wordTimestampRegex.containsMatchIn(body)) {
                hasWordTimestamps = true
            }

            val firstBaseMs = (parsedTimes.first() - offsetMs).coerceAtLeast(0L)
            for (timeMs in parsedTimes) {
                // Standard LRC offset: positive offset makes lyrics appear earlier (subtract offset).
                val adjustedMs = (timeMs - offsetMs).coerceAtLeast(0L)
                rawEntries += RawParsedLine(
                    timeMs = adjustedMs,
                    baseTimeMs = firstBaseMs,
                    body = body
                )
            }
        }

        if (rawEntries.isEmpty()) {
            return SynchronizedLyrics(
                lines = emptyList(),
                source = LyricsSource.NONE,
                isWordSynchronized = false
            )
        }

        val sortedEntries = rawEntries.sortedBy { it.timeMs }
        val parsedLines = ArrayList<LyricLine>(sortedEntries.size)

        for (i in sortedEntries.indices) {
            val entry = sortedEntries[i]
            val nextLineStartMs = sortedEntries.getOrNull(i + 1)?.timeMs
            val lineEndMs = when {
                nextLineStartMs != null && nextLineStartMs >= entry.timeMs -> nextLineStartMs
                trackDurationMs > entry.timeMs -> trackDurationMs
                else -> entry.timeMs + DEFAULT_FINAL_LINE_DURATION_MS
            }

            val words = if (hasWordTimestamps && wordTimestampRegex.containsMatchIn(entry.body)) {
                parseEnhancedWords(
                    body = entry.body,
                    lineStartMs = entry.timeMs,
                    lineEndMs = lineEndMs,
                    offsetMs = offsetMs,
                    repeatDeltaMs = entry.timeMs - entry.baseTimeMs
                )
            } else {
                val cleanText = stripAllWordTags(entry.body).trim()
                if (cleanText.isEmpty()) {
                    emptyList()
                } else {
                    listOf(
                        LyricWord(
                            text = cleanText,
                            startTimeMs = entry.timeMs,
                            endTimeMs = lineEndMs.coerceAtLeast(entry.timeMs)
                        )
                    )
                }
            }

            parsedLines += LyricLine(
                words = words,
                startTimeMs = entry.timeMs,
                endTimeMs = lineEndMs.coerceAtLeast(entry.timeMs)
            )
        }

        val detectedWordSync = hasWordTimestamps && parsedLines.any { it.words.size > 1 || wordTimestampRegex.containsMatchIn(rawLrc) }

        return SynchronizedLyrics(
            lines = parsedLines,
            source = if (detectedWordSync) LyricsSource.ENHANCED_LRC else LyricsSource.LRCLIB,
            isWordSynchronized = detectedWordSync
        )
    }

    private fun parseEnhancedWords(
        body: String,
        lineStartMs: Long,
        lineEndMs: Long,
        offsetMs: Long,
        repeatDeltaMs: Long
    ): List<LyricWord> {
        val matches = wordTimestampRegex.findAll(body).toList()
        if (matches.isEmpty()) return emptyList()

        data class RawSegment(
            val timeMs: Long,
            val text: String
        )

        val segments = mutableListOf<RawSegment>()
        var trailingEndTimeMs: Long? = null

        // Handle optional untagged prefix before the first word tag.
        val firstMatch = matches.first()
        if (firstMatch.range.first > 0) {
            val prefix = body.substring(0, firstMatch.range.first)
            if (prefix.isNotBlank()) {
                segments += RawSegment(lineStartMs, prefix.trimStart())
            }
        }

        for (i in matches.indices) {
            val match = matches[i]
            val parsedMs = parseTimestampMatch(match) ?: continue
            val adjustedMs = (parsedMs - offsetMs + repeatDeltaMs).coerceAtLeast(0L)

            val textStart = match.range.last + 1
            val textEnd = if (i + 1 < matches.size) matches[i + 1].range.first else body.length
            val rawText = body.substring(textStart, textEnd)

            if (rawText.isEmpty()) {
                // An empty trailing tag like <00:15.20> at the end of a line marks the prior word's end time.
                if (i == matches.lastIndex && segments.isNotEmpty()) {
                    trailingEndTimeMs = adjustedMs
                }
                continue
            }

            if (rawText.isBlank()) {
                // Attach standalone spaces onto the previous token so spacing is preserved without creating empty highlighted words.
                if (segments.isNotEmpty()) {
                    val last = segments.removeAt(segments.lastIndex)
                    segments += last.copy(text = last.text + rawText)
                }
                continue
            }

            segments += RawSegment(
                timeMs = adjustedMs,
                text = rawText
            )
        }

        if (segments.isEmpty()) return emptyList()

        val sortedSegments = segments.sortedBy { it.timeMs }
        val result = ArrayList<LyricWord>(sortedSegments.size)

        for (i in sortedSegments.indices) {
            val current = sortedSegments[i]
            val isLast = i == sortedSegments.lastIndex
            val cleanedText = if (isLast) current.text.trimEnd() else current.text
            if (cleanedText.isBlank()) continue

            val nextStart = sortedSegments.getOrNull(i + 1)?.timeMs
            val endMs = when {
                nextStart != null && nextStart >= current.timeMs -> nextStart
                isLast && trailingEndTimeMs != null && trailingEndTimeMs >= current.timeMs -> trailingEndTimeMs
                lineEndMs > current.timeMs -> lineEndMs
                else -> current.timeMs + DEFAULT_FINAL_WORD_DURATION_MS
            }

            result += LyricWord(
                text = cleanedText,
                startTimeMs = current.timeMs,
                endTimeMs = endMs.coerceAtLeast(current.timeMs)
            )
        }

        return result
    }

    private fun stripAllWordTags(text: String): String {
        return wordTimestampRegex.replace(text, "")
    }

    private fun parseTimestampMatch(match: MatchResult): Long? {
        val minutes = match.groupValues[1].toLongOrNull() ?: return null
        val seconds = match.groupValues[2].toLongOrNull() ?: return null
        if (seconds >= 60L) return null

        val fractionRaw = match.groupValues.getOrNull(3).orEmpty()
        val millis = when (fractionRaw.length) {
            0 -> 0L
            1 -> (fractionRaw.toLongOrNull() ?: return null) * 100L
            2 -> (fractionRaw.toLongOrNull() ?: return null) * 10L
            3 -> fractionRaw.toLongOrNull() ?: return null
            else -> return null
        }

        return (minutes * 60_000L) + (seconds * 1_000L) + millis
    }
}
