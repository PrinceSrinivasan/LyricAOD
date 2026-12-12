package com.lyricaod.domain.repository

import com.lyricaod.domain.model.LyricsLookupResult
import com.lyricaod.domain.model.LyricsSource
import com.lyricaod.domain.model.TrackQuery

interface LyricsProvider {
    val source: LyricsSource
    val supportsWordTiming: Boolean
    suspend fun fetchLyrics(track: TrackQuery): LyricsLookupResult
}
