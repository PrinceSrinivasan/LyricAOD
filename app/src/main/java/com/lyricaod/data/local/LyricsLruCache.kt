package com.lyricaod.data.local

import com.lyricaod.domain.model.LyricsLookupResult

data class CachedLyricsEntry(
    val cacheKey: String,
    val result: LyricsLookupResult,
    val expiresAtMs: Long
)

/**
 * Thread-safe bounded in-memory LRU cache supporting both positive and negative lyrics lookups.
 */
class LyricsLruCache(
    private val maxEntries: Int = 100
) {
    private val map = object : LinkedHashMap<String, CachedLyricsEntry>(maxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedLyricsEntry>?): Boolean {
            return size > maxEntries
        }
    }

    @Synchronized
    fun get(key: String, nowMs: Long = System.currentTimeMillis()): LyricsLookupResult? {
        val entry = map[key] ?: return null
        if (entry.expiresAtMs <= nowMs) {
            map.remove(key)
            return null
        }
        return entry.result
    }

    @Synchronized
    fun put(key: String, result: LyricsLookupResult, expiresAtMs: Long) {
        map[key] = CachedLyricsEntry(
            cacheKey = key,
            result = result,
            expiresAtMs = expiresAtMs
        )
    }

    @Synchronized
    fun clear() {
        map.clear()
    }

    @Synchronized
    fun size(): Int = map.size
}
