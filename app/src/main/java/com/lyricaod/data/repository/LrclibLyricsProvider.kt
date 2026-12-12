package com.lyricaod.data.repository

import com.lyricaod.data.remote.LrclibTrackDto
import com.lyricaod.data.remote.LyricsApiService
import com.lyricaod.domain.model.LyricsLookupResult
import com.lyricaod.domain.model.LyricsSource
import com.lyricaod.domain.model.TrackQuery
import com.lyricaod.domain.repository.LyricsProvider
import com.lyricaod.domain.usecase.LrcParser
import com.lyricaod.domain.usecase.TrackKeyNormalizer
import com.lyricaod.util.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.roundToInt

@Singleton
class LrclibLyricsProvider @Inject constructor(
    private val apiService: LyricsApiService
) : LyricsProvider {

    override val source: LyricsSource = LyricsSource.LRCLIB
    override val supportsWordTiming: Boolean = false

    override suspend fun fetchLyrics(track: TrackQuery): LyricsLookupResult {
        if (!track.isValid) {
            return LyricsLookupResult.NotFound(reason = "Missing track metadata")
        }

        return try {
            val durationSeconds = if (track.durationMs > 0L) {
                (track.durationMs / 1000.0).roundToInt().coerceAtLeast(1)
            } else {
                null
            }

            // 1. Primary lookup: GET /api/get
            val primaryResponse = apiService.getLyrics(
                artistName = track.artist.trim(),
                trackName = track.title.trim(),
                durationSeconds = durationSeconds
            )

            when {
                primaryResponse.code() == 429 -> {
                    return LyricsLookupResult.Error(
                        message = "Lyrics service rate limit reached. Try again shortly.",
                        isRetryable = true
                    )
                }
                primaryResponse.code() >= 500 -> {
                    return LyricsLookupResult.Error(
                        message = "Lyrics service unavailable (HTTP ${primaryResponse.code()})",
                        isRetryable = true
                    )
                }
                primaryResponse.isSuccessful -> {
                    val dto = primaryResponse.body()
                    if (dto != null) {
                        val candidateDurationMs = dto.duration?.let { (it * 1000.0).roundToInt().toLong() } ?: 0L
                        val durationMismatch = track.durationMs > 10_000L &&
                            candidateDurationMs > 0L &&
                            abs(candidateDurationMs - track.durationMs) > MAX_DURATION_DELTA_MS

                        if (!durationMismatch && !dto.syncedLyrics.isNullOrBlank()) {
                            val parsed = LrcParser.parse(dto.syncedLyrics, track.durationMs)
                            if (parsed.lines.isNotEmpty()) {
                                return LyricsLookupResult.Success(parsed, dto.syncedLyrics)
                            }
                        }
                        if (dto.instrumental && dto.syncedLyrics.isNullOrBlank()) {
                            return LyricsLookupResult.NotFound(
                                isInstrumental = true,
                                reason = "Instrumental track"
                            )
                        }
                    }
                }
            }

            // 2. Fallback search: GET /api/search?q={artist} {title}
            val rawQuery = "${track.artist.trim()} ${track.title.trim()}"
            val searchResult = searchAndSelect(rawQuery, track)
            if (searchResult != null) return searchResult

            // 3. Secondary cleaned query fallback (strips remastered/feat/live tags)
            val cleanedArtist = TrackKeyNormalizer.cleanForSearch(track.artist)
            val cleanedTitle = TrackKeyNormalizer.cleanForSearch(track.title)
            val cleanedQuery = "$cleanedArtist $cleanedTitle".trim()
            if (cleanedQuery.isNotBlank() && !cleanedQuery.equals(rawQuery, ignoreCase = true)) {
                val cleanedResult = searchAndSelect(cleanedQuery, track)
                if (cleanedResult != null) return cleanedResult
            }

            LyricsLookupResult.NotFound(reason = "No synced lyrics available")
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: SocketTimeoutException) {
            AppLogger.w(TAG, "LRCLIB request timed out", e)
            LyricsLookupResult.Error("Lyrics request timed out", isRetryable = true)
        } catch (e: UnknownHostException) {
            AppLogger.w(TAG, "Network unreachable while fetching lyrics", e)
            LyricsLookupResult.Error("No internet connection", isRetryable = true)
        } catch (e: IOException) {
            AppLogger.w(TAG, "Network I/O failure while fetching lyrics", e)
            LyricsLookupResult.Error("Network error while fetching lyrics", isRetryable = true)
        } catch (e: SerializationException) {
            AppLogger.w(TAG, "Invalid LRCLIB JSON response", e)
            LyricsLookupResult.Error("Unexpected lyrics server response", isRetryable = false)
        } catch (e: Exception) {
            AppLogger.e(TAG, "Unexpected error querying LRCLIB", e)
            LyricsLookupResult.Error(e.message ?: "Unable to fetch lyrics", isRetryable = true)
        }
    }

    private suspend fun searchAndSelect(
        query: String,
        track: TrackQuery
    ): LyricsLookupResult? {
        val response = apiService.searchLyrics(query)
        if (response.code() == 429) {
            return LyricsLookupResult.Error(
                message = "Lyrics service rate limit reached. Try again shortly.",
                isRetryable = true
            )
        }
        if (response.code() >= 500) {
            return LyricsLookupResult.Error(
                message = "Lyrics service unavailable (HTTP ${response.code()})",
                isRetryable = true
            )
        }
        if (!response.isSuccessful) {
            return null
        }

        val candidates = response.body().orEmpty()
        val best = selectBestCandidate(candidates, track) ?: return null
        val rawSynced = best.syncedLyrics ?: return null
        val parsed = LrcParser.parse(rawSynced, track.durationMs)
        if (parsed.lines.isEmpty()) return null

        return LyricsLookupResult.Success(parsed, rawSynced)
    }

    internal fun selectBestCandidate(
        candidates: List<LrclibTrackDto>,
        track: TrackQuery
    ): LrclibTrackDto? {
        val targetArtist = TrackKeyNormalizer.normalizeForMatch(track.artist)
        val targetTitle = TrackKeyNormalizer.normalizeForMatch(track.title)

        var bestCandidate: LrclibTrackDto? = null
        var bestScore = Int.MIN_VALUE

        for (candidate in candidates) {
            if (candidate.syncedLyrics.isNullOrBlank()) continue

            val candidateDurationMs = candidate.duration?.let { (it * 1000.0).roundToInt().toLong() } ?: 0L
            if (track.durationMs > 10_000L && candidateDurationMs > 0L) {
                val delta = abs(candidateDurationMs - track.durationMs)
                if (delta > MAX_DURATION_DELTA_MS) continue
            }

            val candArtist = TrackKeyNormalizer.normalizeForMatch(candidate.artistName.orEmpty())
            val candTitle = TrackKeyNormalizer.normalizeForMatch(candidate.trackName.orEmpty())

            val artistScore = when {
                candArtist.isEmpty() || targetArtist.isEmpty() -> 0
                candArtist == targetArtist -> 60
                candArtist.contains(targetArtist) || targetArtist.contains(candArtist) -> 35
                else -> -40
            }

            val titleScore = when {
                candTitle.isEmpty() || targetTitle.isEmpty() -> 0
                candTitle == targetTitle -> 60
                candTitle.contains(targetTitle) || targetTitle.contains(candTitle) -> 30
                else -> -50
            }

            // Reject items that don't match title well unless artist & duration are overwhelmingly exact.
            if (titleScore < 0) continue

            val durationScore = if (track.durationMs > 0L && candidateDurationMs > 0L) {
                val delta = abs(candidateDurationMs - track.durationMs)
                when {
                    delta <= 2_000L -> 40
                    delta <= 5_000L -> 25
                    delta <= 10_000L -> 15
                    else -> 5
                }
            } else {
                0
            }

            val total = artistScore + titleScore + durationScore
            if (total >= MIN_MATCH_SCORE && total > bestScore) {
                bestScore = total
                bestCandidate = candidate
            }
        }

        return bestCandidate
    }

    companion object {
        private const val TAG = "LrclibProvider"
        private const val MAX_DURATION_DELTA_MS = 15_000L
        private const val MIN_MATCH_SCORE = 65
    }
}
