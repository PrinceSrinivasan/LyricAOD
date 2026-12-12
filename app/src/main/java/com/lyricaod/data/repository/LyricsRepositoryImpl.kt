package com.lyricaod.data.repository

import com.lyricaod.data.local.LyricsCacheEntity
import com.lyricaod.data.local.LyricsDao
import com.lyricaod.data.local.LyricsLruCache
import com.lyricaod.domain.model.LyricsLookupResult
import com.lyricaod.domain.model.LyricsSource
import com.lyricaod.domain.model.SynchronizedLyrics
import com.lyricaod.domain.model.TrackQuery
import com.lyricaod.domain.repository.LyricsProvider
import com.lyricaod.domain.repository.LyricsRepository
import com.lyricaod.domain.usecase.LrcParser
import com.lyricaod.domain.usecase.TrackKeyNormalizer
import com.lyricaod.util.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LyricsRepositoryImpl @Inject constructor(
    private val providers: List<@JvmSuppressWildcards LyricsProvider>,
    private val lyricsDao: LyricsDao,
    private val memoryCache: LyricsLruCache,
    private val json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false }
) : LyricsRepository {

    private val inFlightMutex = Mutex()
    private val inFlightRequests = mutableMapOf<String, CompletableDeferred<LyricsLookupResult>>()

    override suspend fun getLyrics(track: TrackQuery): LyricsLookupResult {
        if (!track.isValid) {
            return LyricsLookupResult.NotFound(reason = "No active track metadata")
        }

        val key = TrackKeyNormalizer.normalizeCacheKey(track.artist, track.title)
        val now = System.currentTimeMillis()

        memoryCache.get(key, now)?.let { cached ->
            return cached
        }

        try {
            val dbEntry = lyricsDao.getByKey(key)
            if (dbEntry != null && dbEntry.expiresAtMs > now) {
                val restored = restoreFromEntity(dbEntry, track.durationMs)
                if (restored != null) {
                    memoryCache.put(key, restored, dbEntry.expiresAtMs)
                    return restored
                }
            }
        } catch (e: Exception) {
            AppLogger.w(TAG, "Failed reading Room lyrics cache", e)
        }

        val deferred = inFlightMutex.withLock {
            inFlightRequests[key]?.let { existing ->
                return@withLock existing to false
            }
            val created = CompletableDeferred<LyricsLookupResult>()
            inFlightRequests[key] = created
            created to true
        }

        val requestDeferred = deferred.first
        val isOwner = deferred.second

        if (!isOwner) {
            return requestDeferred.await()
        }

        return try {
            val fetched = fetchFromProviders(track)
            cacheResultIfApplicable(key, track, fetched, System.currentTimeMillis())
            requestDeferred.complete(fetched)
            fetched
        } catch (ce: CancellationException) {
            requestDeferred.cancel(ce)
            throw ce
        } catch (t: Throwable) {
            val fallbackError = LyricsLookupResult.Error(
                message = t.message ?: "Lyrics lookup failed",
                isRetryable = true
            )
            requestDeferred.complete(fallbackError)
            fallbackError
        } finally {
            inFlightMutex.withLock {
                if (inFlightRequests[key] === requestDeferred) {
                    inFlightRequests.remove(key)
                }
            }
        }
    }

    override suspend fun clearCache() {
        memoryCache.clear()
        try {
            lyricsDao.clearAll()
        } catch (e: Exception) {
            AppLogger.w(TAG, "Failed clearing Room lyrics cache", e)
        }
    }

    /**
     * Queries word-capable providers first and returns immediately once true word-by-word
     * synchronized lyrics are found. If a provider returns line-only lyrics, keeps it as
     * fallback and continues checking remaining providers for word-level timings before falling back.
     */
    private suspend fun fetchFromProviders(track: TrackQuery): LyricsLookupResult {
        val orderedProviders = providers.sortedByDescending { it.supportsWordTiming }
        var lineFallback: LyricsLookupResult.Success? = null
        var lastError: LyricsLookupResult.Error? = null
        var lastNotFound: LyricsLookupResult.NotFound? = null

        for (provider in orderedProviders) {
            when (val result = provider.fetchLyrics(track)) {
                is LyricsLookupResult.Success -> {
                    if (result.lyrics.isWordSynchronized) {
                        return result
                    }
                    if (lineFallback == null) {
                        lineFallback = result
                    }
                }
                is LyricsLookupResult.NotFound -> lastNotFound = result
                is LyricsLookupResult.Error -> lastError = result
            }
        }

        return lineFallback ?: lastError ?: lastNotFound ?: LyricsLookupResult.NotFound()
    }

    private suspend fun cacheResultIfApplicable(
        key: String,
        track: TrackQuery,
        result: LyricsLookupResult,
        now: Long
    ) {
        when (result) {
            is LyricsLookupResult.Success -> {
                val expiresAt = now + POSITIVE_TTL_MS
                memoryCache.put(key, result, expiresAt)
                val serializedJson = runCatching {
                    json.encodeToString(SynchronizedLyrics.serializer(), result.lyrics)
                }.getOrNull()

                runCatching {
                    lyricsDao.upsert(
                        LyricsCacheEntity(
                            cacheKey = key,
                            artistName = TrackKeyNormalizer.normalizeSegment(track.artist),
                            trackTitle = TrackKeyNormalizer.normalizeSegment(track.title),
                            rawSyncedLrc = result.rawSyncedLrc,
                            serializedLyricsJson = serializedJson,
                            sourceName = result.lyrics.source.name,
                            isWordSynchronized = result.lyrics.isWordSynchronized,
                            isNegative = false,
                            isInstrumental = false,
                            reason = null,
                            cachedAtMs = now,
                            expiresAtMs = expiresAt
                        )
                    )
                }.onFailure { AppLogger.w(TAG, "Failed persisting lyrics cache", it) }
            }

            is LyricsLookupResult.NotFound -> {
                val expiresAt = now + NEGATIVE_TTL_MS
                memoryCache.put(key, result, expiresAt)
                runCatching {
                    lyricsDao.upsert(
                        LyricsCacheEntity(
                            cacheKey = key,
                            artistName = TrackKeyNormalizer.normalizeSegment(track.artist),
                            trackTitle = TrackKeyNormalizer.normalizeSegment(track.title),
                            rawSyncedLrc = null,
                            serializedLyricsJson = null,
                            sourceName = LyricsSource.NONE.name,
                            isWordSynchronized = false,
                            isNegative = true,
                            isInstrumental = result.isInstrumental,
                            reason = result.reason,
                            cachedAtMs = now,
                            expiresAtMs = expiresAt
                        )
                    )
                }.onFailure { AppLogger.w(TAG, "Failed persisting negative cache", it) }
            }

            is LyricsLookupResult.Error -> Unit
        }
    }

    private fun restoreFromEntity(
        entity: LyricsCacheEntity,
        durationMs: Long
    ): LyricsLookupResult? {
        if (entity.isNegative) {
            return LyricsLookupResult.NotFound(
                isInstrumental = entity.isInstrumental,
                reason = entity.reason ?: "No synced lyrics available"
            )
        }
        val serialized = entity.serializedLyricsJson
        if (!serialized.isNullOrBlank()) {
            val decoded = runCatching {
                json.decodeFromString(SynchronizedLyrics.serializer(), serialized)
            }.getOrNull()
            if (decoded != null && decoded.lines.isNotEmpty()) {
                return LyricsLookupResult.Success(
                    lyrics = decoded,
                    rawSyncedLrc = entity.rawSyncedLrc.orEmpty()
                )
            }
        }
        val raw = entity.rawSyncedLrc ?: return null
        val parsed = LrcParser.parse(raw, durationMs)
        if (parsed.lines.isEmpty()) return null
        val source = LyricsSource.entries.firstOrNull { it.name == entity.sourceName } ?: parsed.source
        return LyricsLookupResult.Success(
            lyrics = parsed.copy(source = source),
            rawSyncedLrc = raw
        )
    }

    companion object {
        private const val TAG = "LyricsRepository"
        private const val POSITIVE_TTL_MS = 14L * 24L * 60L * 60L * 1000L
        private const val NEGATIVE_TTL_MS = 6L * 60L * 60L * 1000L
    }
}
