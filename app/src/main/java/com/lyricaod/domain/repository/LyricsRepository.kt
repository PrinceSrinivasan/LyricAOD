package com.lyricaod.domain.repository

import com.lyricaod.domain.model.LyricsLookupResult
import com.lyricaod.domain.model.TrackQuery

interface LyricsRepository {
    suspend fun getLyrics(track: TrackQuery): LyricsLookupResult
    suspend fun clearCache()
}
