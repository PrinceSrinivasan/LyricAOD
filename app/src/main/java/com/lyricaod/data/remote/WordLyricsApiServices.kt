package com.lyricaod.data.remote

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query
import retrofit2.http.Url

interface BetterLyricsApiService {

    @GET("getLyrics")
    suspend fun getLyrics(
        @Query("s") song: String,
        @Query("a") artist: String,
        @Query("d") durationSeconds: Int? = null
    ): Response<BetterLyricsResponseDto>

    @GET
    suspend fun getLyricsFromUrl(
        @Url fullUrl: String,
        @Query("s") song: String,
        @Query("a") artist: String,
        @Query("d") durationSeconds: Int? = null
    ): Response<BetterLyricsResponseDto>

    companion object {
        const val PRIMARY_BASE_URL = "https://lyrics-api.boidu.dev/"
        const val FALLBACK_URL = "https://api.betterlyrics.org/getLyrics"
    }
}

interface LyricsPlusApiService {

    @GET("v2/lyrics/get")
    suspend fun getLyrics(
        @Query("title") title: String,
        @Query("artist") artist: String,
        @Query("duration") durationSeconds: Int? = null
    ): Response<LyricsPlusResponseDto>

    companion object {
        const val BASE_URL = "https://lyricsplus.binimum.org/"
    }
}
