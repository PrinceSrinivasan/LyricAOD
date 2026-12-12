package com.lyricaod.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lyricaod.data.local.LyricsDatabase
import com.lyricaod.data.local.LyricsLruCache
import com.lyricaod.data.remote.LyricsApiService
import com.lyricaod.domain.model.LyricsLookupResult
import com.lyricaod.domain.model.TrackQuery
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.MediaType.Companion.toMediaType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LyricsRepositoryAndApiTest {

    private lateinit var server: MockWebServer
    private lateinit var apiService: LyricsApiService
    private lateinit var database: LyricsDatabase
    private lateinit var memoryCache: LyricsLruCache
    private lateinit var repository: LyricsRepositoryImpl

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        server = MockWebServer()
        server.start()

        val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            explicitNulls = false
        }
        apiService = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(LyricsApiService::class.java)

        database = Room.inMemoryDatabaseBuilder(context, LyricsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        memoryCache = LyricsLruCache(maxEntries = 16)
        val provider = LrclibLyricsProvider(apiService)
        repository = LyricsRepositoryImpl(
            providers = listOf(provider),
            lyricsDao = database.lyricsDao(),
            memoryCache = memoryCache
        )
    }

    @After
    fun tearDown() {
        database.close()
        server.close()
    }

    @Test
    fun `primary endpoint succeeds and normalized cache prevents duplicate requests`() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "application/json")
                .body(
                    """
                    {
                      "id": 101,
                      "trackName": "Blinding Lights",
                      "artistName": "The Weeknd",
                      "duration": 200.0,
                      "instrumental": false,
                      "syncedLyrics": "[00:10.00]I've been tryna call\n[00:14.00]I've been on my own for long enough"
                    }
                    """.trimIndent()
                )
                .build()
        )

        val first = repository.getLyrics(TrackQuery("Blinding Lights", "The Weeknd", 200_000L))
        assertTrue(first is LyricsLookupResult.Success)
        assertEquals(2, (first as LyricsLookupResult.Success).lyrics.lines.size)

        // Different capitalization and extra whitespace hits same normalized LRU cache key
        val second = repository.getLyrics(TrackQuery("  blinding   lights ", "THE WEEKND", 200_000L))
        assertTrue(second is LyricsLookupResult.Success)
        assertEquals(1, server.requestCount)

        // Clearing memory cache restores from Room DB without another network call
        memoryCache.clear()
        val fromRoom = repository.getLyrics(TrackQuery("Blinding Lights", "The Weeknd", 200_000L))
        assertTrue(fromRoom is LyricsLookupResult.Success)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `falls back to search when primary returns 404 and picks best matching duration`() = runTest {
        server.enqueue(MockResponse.Builder().code(404).build())
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "application/json")
                .body(
                    """
                    [
                      {
                        "id": 1,
                        "trackName": "Midnight City",
                        "artistName": "M83",
                        "duration": 420.0,
                        "syncedLyrics": "[00:05.00]Wrong extended remix"
                      },
                      {
                        "id": 2,
                        "trackName": "Midnight City",
                        "artistName": "M83",
                        "duration": 243.0,
                        "syncedLyrics": "[00:12.00]Waiting in a car"
                      }
                    ]
                    """.trimIndent()
                )
                .build()
        )

        val result = repository.getLyrics(TrackQuery("Midnight City", "M83", 243_000L))
        assertTrue(result is LyricsLookupResult.Success)
        val success = result as LyricsLookupResult.Success
        assertEquals("Waiting in a car", success.lyrics.lines.first().text)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `rate limit error is surfaced cleanly without caching as permanent not found`() = runTest {
        server.enqueue(MockResponse.Builder().code(429).build())

        val errorResult = repository.getLyrics(TrackQuery("Song", "Artist", 180_000L))
        assertTrue(errorResult is LyricsLookupResult.Error)

        // Next call can retry immediately when server recovers
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "application/json")
                .body(
                    """
                    {
                      "id": 55,
                      "trackName": "Song",
                      "artistName": "Artist",
                      "duration": 180.0,
                      "syncedLyrics": "[00:02.00]Recovered line"
                    }
                    """.trimIndent()
                )
                .build()
        )

        val recovered = repository.getLyrics(TrackQuery("Song", "Artist", 180_000L))
        assertTrue(recovered is LyricsLookupResult.Success)
        assertEquals(2, server.requestCount)
    }
}
