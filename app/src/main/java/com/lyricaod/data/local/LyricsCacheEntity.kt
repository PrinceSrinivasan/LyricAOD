package com.lyricaod.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "lyrics_cache")
data class LyricsCacheEntity(
    @PrimaryKey
    val cacheKey: String,
    val artistName: String,
    val trackTitle: String,
    val rawSyncedLrc: String?,
    val serializedLyricsJson: String?,
    val sourceName: String,
    val isWordSynchronized: Boolean,
    val isNegative: Boolean,
    val isInstrumental: Boolean,
    val reason: String?,
    val cachedAtMs: Long,
    val expiresAtMs: Long
)
