package com.lyricaod.data.repository

import com.lyricaod.data.remote.LyricsPlusApiService
import com.lyricaod.data.remote.LyricsPlusLineDto
import com.lyricaod.data.remote.LyricsPlusMetadataDto
import com.lyricaod.data.remote.LyricsPlusResponseDto
import com.lyricaod.domain.model.LyricLine
import com.lyricaod.domain.model.LyricWord
import com.lyricaod.domain.model.LyricsLookupResult
import com.lyricaod.domain.model.LyricsSource
import com.lyricaod.domain.model.SynchronizedLyrics
import com.lyricaod.domain.model.TrackQuery
import com.lyricaod.domain.repository.LyricsProvider
import com.lyricaod.domain.usecase.TrackKeyNormalizer
import com.lyricaod.util.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

@Singleton
class LyricsPlusProvider @Inject constructor(
    private val apiService: LyricsPlusApiService
) : LyricsProvider {

    override val source: LyricsSource = LyricsSource.LYRICS_PLUS
    override val supportsWordTiming: Boolean = true

    override suspend fun fetchLyrics(track: TrackQuery): LyricsLookupResult {
        if (!track.isValid) {
            return LyricsLookupResult.NotFound(reason = "Missing track metadata")
        }

        val durationSeconds = if (track.durationMs > 0L) {
            (track.durationMs / 1000.0).roundToInt().coerceAtLeast(1)
        } else {
            null
        }

        val rawSong = track.title.trim()
        val rawArtist = track.artist.trim()
        val cleanedSong = TrackKeyNormalizer.cleanForSearch(rawSong)
        val cleanedArtist = TrackKeyNormalizer.cleanForSearch(rawArtist)

        return try {
            val primary = queryOnce(rawSong, rawArtist, durationSeconds, track)
            if (primary is LyricsLookupResult.Success) {
                return primary
            }
            if (!cleanedSong.equals(rawSong, ignoreCase = true) ||
                !cleanedArtist.equals(rawArtist, ignoreCase = true)
            ) {
                val cleaned = queryOnce(cleanedSong, cleanedArtist, durationSeconds, track)
                if (cleaned is LyricsLookupResult.Success) {
                    return cleaned
                }
            }
            primary
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: SocketTimeoutException) {
            AppLogger.w(TAG, "LyricsPlus timed out", e)
            LyricsLookupResult.Error("LyricsPlus timed out", isRetryable = true)
        } catch (e: UnknownHostException) {
            AppLogger.w(TAG, "No internet connection for LyricsPlus", e)
            LyricsLookupResult.Error("No internet connection", isRetryable = true)
        } catch (e: IOException) {
            AppLogger.w(TAG, "Network I/O error in LyricsPlus", e)
            LyricsLookupResult.Error("Network error while fetching word lyrics", isRetryable = true)
        } catch (e: SerializationException) {
            AppLogger.w(TAG, "Malformed LyricsPlus JSON", e)
            LyricsLookupResult.Error("Invalid LyricsPlus response", isRetryable = false)
        } catch (e: Exception) {
            AppLogger.w(TAG, "Unexpected LyricsPlus error", e)
            LyricsLookupResult.Error(e.message ?: "LyricsPlus error", isRetryable = true)
        }
    }

    private suspend fun queryOnce(
        title: String,
        artist: String,
        durationSeconds: Int?,
        originalTrack: TrackQuery
    ): LyricsLookupResult {
        val response = apiService.getLyrics(
            title = title,
            artist = artist,
            durationSeconds = durationSeconds
        )

        if (response.code() == 404) {
            return LyricsLookupResult.NotFound()
        }
        if (response.code() == 429) {
            return LyricsLookupResult.Error("LyricsPlus rate limit reached", isRetryable = true)
        }
        if (!response.isSuccessful) {
            return LyricsLookupResult.Error("LyricsPlus HTTP ${response.code()}", isRetryable = response.code() >= 500)
        }

        val dto = response.body() ?: return LyricsLookupResult.NotFound()
        return parseDto(dto, originalTrack)
    }

    internal fun parseDto(
        dto: LyricsPlusResponseDto,
        track: TrackQuery
    ): LyricsLookupResult {
        if (!isMetadataCompatible(dto.metadata, track)) {
            return LyricsLookupResult.NotFound(reason = "LyricsPlus metadata mismatch")
        }

        val rawLines = dto.lyrics.orEmpty()
        if (rawLines.isEmpty()) {
            return LyricsLookupResult.NotFound()
        }

        val isWordType = dto.type.equals("Word", ignoreCase = true)
        val isLineType = dto.type.equals("Line", ignoreCase = true)
        if (!isWordType && !isLineType) {
            return LyricsLookupResult.NotFound()
        }

        val filteredLines = rawLines.filterIndexed { index, line ->
            !(index == 0 && isLikelyCreditLine(line, dto.metadata))
        }
        if (filteredLines.isEmpty()) {
            return LyricsLookupResult.NotFound()
        }

        val mappedLines = ArrayList<LyricLine>(filteredLines.size)
        var anyWordTokens = false

        for (i in filteredLines.indices) {
            val item = filteredLines[i]
            val lineStartMs = item.time.coerceAtLeast(0L)
            val nextStartMs = filteredLines.getOrNull(i + 1)?.time?.coerceAtLeast(lineStartMs)
            val lineEndMs = when {
                item.duration > 0L -> lineStartMs + item.duration
                nextStartMs != null && nextStartMs > lineStartMs -> nextStartMs
                track.durationMs > lineStartMs -> track.durationMs
                else -> lineStartMs + 4_000L
            }

            val words = if (isWordType && !item.syllabus.isNullOrEmpty()) {
                val parsedWords = convertSyllabus(item.syllabus, lineEndMs)
                if (parsedWords.isNotEmpty()) {
                    anyWordTokens = true
                    parsedWords
                } else {
                    emptyList()
                }
            } else {
                val text = item.text.trim()
                if (text.isEmpty()) emptyList()
                else listOf(LyricWord(text = text, startTimeMs = lineStartMs, endTimeMs = lineEndMs))
            }

            if (words.isEmpty()) continue

            mappedLines += LyricLine(
                words = words,
                startTimeMs = lineStartMs,
                endTimeMs = lineEndMs
            )
        }

        if (mappedLines.isEmpty()) {
            return LyricsLookupResult.NotFound()
        }

        val sorted = mappedLines.sortedBy { it.startTimeMs }
        val lyrics = SynchronizedLyrics(
            lines = sorted,
            source = LyricsSource.LYRICS_PLUS,
            isWordSynchronized = isWordType && anyWordTokens
        )
        return LyricsLookupResult.Success(lyrics = lyrics, rawSyncedLrc = "")
    }

    private fun convertSyllabus(
        syllabus: List<com.lyricaod.data.remote.LyricsPlusSyllableDto>,
        lineEndMs: Long
    ): List<LyricWord> {
        val merged = mutableListOf<LyricWord>()
        for (token in syllabus) {
            val text = token.text
            if (text.isEmpty()) continue
            if (text.isBlank()) {
                if (merged.isNotEmpty()) {
                    val prev = merged.removeAt(merged.lastIndex)
                    merged += prev.copy(text = prev.text + text)
                }
                continue
            }
            val start = token.time.coerceAtLeast(0L)
            val end = if (token.duration > 0L) start + token.duration else lineEndMs.coerceAtLeast(start)
            merged += LyricWord(
                text = text,
                startTimeMs = start,
                endTimeMs = end.coerceAtLeast(start)
            )
        }
        if (merged.isEmpty()) return emptyList()
        val last = merged.last()
        merged[merged.lastIndex] = last.copy(text = last.text.trimEnd())
        return merged.filter { it.text.isNotEmpty() }.sortedBy { it.startTimeMs }
    }

    private fun isMetadataCompatible(
        metadata: LyricsPlusMetadataDto?,
        track: TrackQuery
    ): Boolean {
        if (metadata == null) return true
        val metaTitle = TrackKeyNormalizer.normalizeForMatch(metadata.title.orEmpty())
        val metaArtist = TrackKeyNormalizer.normalizeForMatch(metadata.artist.orEmpty())
        val targetTitle = TrackKeyNormalizer.normalizeForMatch(track.title)
        val targetArtist = TrackKeyNormalizer.normalizeForMatch(track.artist)

        if (metaTitle.isNotEmpty() && targetTitle.isNotEmpty()) {
            val titleMatch = metaTitle == targetTitle ||
                metaTitle.contains(targetTitle) ||
                targetTitle.contains(metaTitle)
            if (!titleMatch) return false
        }
        if (metaArtist.isNotEmpty() && targetArtist.isNotEmpty()) {
            val artistMatch = metaArtist == targetArtist ||
                metaArtist.contains(targetArtist) ||
                targetArtist.contains(metaArtist)
            if (!artistMatch) return false
        }
        return true
    }

    private fun isLikelyCreditLine(
        line: LyricsPlusLineDto,
        metadata: LyricsPlusMetadataDto?
    ): Boolean {
        val trimmed = line.text.trim()
        if (trimmed.isEmpty()) return false
        // QQ Music / KPOE frequently prepends a songwriter credit line formatted like "Writer A/Writer B/Writer C".
        if (trimmed.count { it == '/' } >= 2) {
            val syl = line.syllabus.orEmpty()
            if (syl.size > 3 && syl.map { it.duration }.distinct().size <= 2) {
                return true
            }
        }
        val writers = metadata?.songWriters.orEmpty()
        if (writers.isNotEmpty() && writers.count { trimmed.contains(it, ignoreCase = true) } >= 2) {
            return true
        }
        val lower = trimmed.lowercase()
        return lower.startsWith("lyrics by") || lower.startsWith("composed by") || lower.startsWith("written by")
    }

    companion object {
        private const val TAG = "LyricsPlusProvider"
    }
}
