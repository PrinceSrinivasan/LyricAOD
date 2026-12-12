package com.lyricaod.data.remote

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

interface LyricsApiService {

    @GET("api/get")
    suspend fun getLyrics(
        @Query("artist_name") artistName: String,
        @Query("track_name") trackName: String,
        @Query("duration") durationSeconds: Int? = null
    ): Response<LrclibTrackDto>

    @GET("api/search")
    suspend fun searchLyrics(
        @Query("q") query: String
    ): Response<List<LrclibTrackDto>>

    companion object {
        const val BASE_URL = "https://lrclib.net/"
    }
}
