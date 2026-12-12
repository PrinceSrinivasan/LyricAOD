package com.lyricaod.data.repository

import com.lyricaod.data.remote.BetterLyricsApiService
import com.lyricaod.data.remote.BetterLyricsResponseDto
import com.lyricaod.domain.model.LyricsLookupResult
import com.lyricaod.domain.model.LyricsSource
import com.lyricaod.domain.model.TrackQuery
import com.lyricaod.domain.repository.LyricsProvider
import com.lyricaod.domain.usecase.TrackKeyNormalizer
import com.lyricaod.domain.usecase.TtmlLyricsParser
import com.lyricaod.util.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import retrofit2.Response
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

@Singleton
class BetterLyricsProvider @Inject constructor(
    private val apiService: BetterLyricsApiService
) : LyricsProvider {

    override val source: LyricsSource = LyricsSource.BETTER_LYRICS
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

        val cleanedSong = TrackKeyNormalizer.cleanForSearch(track.title)
        val cleanedArtist = TrackKeyNormalizer.cleanForSearch(track.artist)

        return try {
            val rawResult = queryEndpoint(
                song = track.title.trim(),
                artist = track.artist.trim(),
                durationSeconds = durationSeconds,
                trackDurationMs = track.durationMs
            )
            if (rawResult is LyricsLookupResult.Success) {
                return rawResult
            }

            if (!cleanedSong.equals(track.title.trim(), ignoreCase = true) ||
                !cleanedArtist.equals(track.artist.trim(), ignoreCase = true)
            ) {
                val cleanedResult = queryEndpoint(
                    song = cleanedSong,
                    artist = cleanedArtist,
                    durationSeconds = durationSeconds,
                    trackDurationMs = track.durationMs
                )
                if (cleanedResult is LyricsLookupResult.Success) {
                    return cleanedResult
                }
            }

            rawResult
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: SocketTimeoutException) {
            AppLogger.w(TAG, "BetterLyrics timed out", e)
            LyricsLookupResult.Error("BetterLyrics timed out", isRetryable = true)
        } catch (e: UnknownHostException) {
            AppLogger.w(TAG, "No internet connection for BetterLyrics", e)
            LyricsLookupResult.Error("No internet connection", isRetryable = true)
        } catch (e: IOException) {
            AppLogger.w(TAG, "Network I/O error in BetterLyrics", e)
            LyricsLookupResult.Error("Network error while fetching word lyrics", isRetryable = true)
        } catch (e: SerializationException) {
            AppLogger.w(TAG, "Malformed BetterLyrics JSON", e)
            LyricsLookupResult.Error("Invalid BetterLyrics response", isRetryable = false)
        } catch (e: Exception) {
            AppLogger.w(TAG, "Unexpected BetterLyrics error", e)
            LyricsLookupResult.Error(e.message ?: "BetterLyrics error", isRetryable = true)
        }
    }

    private suspend fun queryEndpoint(
        song: String,
        artist: String,
        durationSeconds: Int?,
        trackDurationMs: Long
    ): LyricsLookupResult {
        val primary = runCatching {
            apiService.getLyrics(song = song, artist = artist, durationSeconds = durationSeconds)
        }.getOrNull()

        val response = if (primary != null && primary.isSuccessful) {
            primary
        } else if (primary == null || primary.code() >= 500 || primary.code() == 429) {
            apiService.getLyricsFromUrl(
                fullUrl = BetterLyricsApiService.FALLBACK_URL,
                song = song,
                artist = artist,
                durationSeconds = durationSeconds
            )
        } else {
            primary
        }

        return parseResponse(response, trackDurationMs)
    }

    private fun parseResponse(
        response: Response<BetterLyricsResponseDto>,
        trackDurationMs: Long
    ): LyricsLookupResult {
        if (response.code() == 404) {
            return LyricsLookupResult.NotFound()
        }
        if (response.code() == 429) {
            return LyricsLookupResult.Error("BetterLyrics rate limit reached", isRetryable = true)
        }
        if (!response.isSuccessful) {
            return LyricsLookupResult.Error("BetterLyrics HTTP ${response.code()}", isRetryable = response.code() >= 500)
        }

        val dto = response.body() ?: return LyricsLookupResult.NotFound()
        if (dto.score != null && dto.score < MIN_MATCH_SCORE) {
            return LyricsLookupResult.NotFound(reason = "No confident lyrics match")
        }

        val parsed = TtmlLyricsParser.parse(
            ttmlXml = dto.ttml,
            trackDurationMs = trackDurationMs,
            source = LyricsSource.BETTER_LYRICS
        )
        if (parsed.lines.isEmpty()) {
            return LyricsLookupResult.NotFound()
        }
        return LyricsLookupResult.Success(
            lyrics = parsed,
            rawSyncedLrc = dto.ttml.orEmpty()
        )
    }

    companion object {
        private const val TAG = "BetterLyricsProvider"
        private const val MIN_MATCH_SCORE = 0.50
    }
}
