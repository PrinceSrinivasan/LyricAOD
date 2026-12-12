package com.lyricaod.data.repository

import com.lyricaod.data.remote.LyricsPlusLineDto
import com.lyricaod.data.remote.LyricsPlusMetadataDto
import com.lyricaod.data.remote.LyricsPlusResponseDto
import com.lyricaod.data.remote.LyricsPlusSyllableDto
import com.lyricaod.domain.model.LyricsLookupResult
import com.lyricaod.domain.model.LyricsSource
import com.lyricaod.domain.model.TrackQuery
import okhttp3.OkHttpClient
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class LyricsPlusProviderTest {

    private val json = Json { ignoreUnknownKeys = true }

    private val provider = LyricsPlusProvider(
        apiService = Retrofit.Builder()
            .baseUrl("https://lyricsplus.binimum.org/")
            .client(OkHttpClient())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(com.lyricaod.data.remote.LyricsPlusApiService::class.java)
    )

    @Test
    fun `parses word-level syllabus and strips leading songwriter credit line`() {
        val dto = LyricsPlusResponseDto(
            type = "Word",
            metadata = LyricsPlusMetadataDto(
                title = "It's You",
                artist = "Ali Gatie",
                songWriters = listOf("Ali Gatie", "Adrian Allahverdi")
            ),
            lyrics = listOf(
                LyricsPlusLineDto(
                    time = 6104,
                    duration = 4294,
                    text = "Adrian Allahverdi/Ali Gatie/Andrew Wansel",
                    syllabus = listOf(
                        LyricsPlusSyllableDto(6104, 226, "Adrian"),
                        LyricsPlusSyllableDto(6330, 226, " "),
                        LyricsPlusSyllableDto(6556, 226, "Allahverdi"),
                        LyricsPlusSyllableDto(6782, 226, "/"),
                        LyricsPlusSyllableDto(7008, 226, "Ali"),
                        LyricsPlusSyllableDto(7234, 226, " "),
                        LyricsPlusSyllableDto(7460, 226, "Gatie")
                    )
                ),
                LyricsPlusLineDto(
                    time = 10406,
                    duration = 4680,
                    text = "It's you it's always you",
                    syllabus = listOf(
                        LyricsPlusSyllableDto(10406, 162, "It's "),
                        LyricsPlusSyllableDto(10568, 694, "you "),
                        LyricsPlusSyllableDto(12439, 151, "it's "),
                        LyricsPlusSyllableDto(12590, 425, "always "),
                        LyricsPlusSyllableDto(13015, 567, "you")
                    )
                )
            )
        )

        val result = provider.parseDto(dto, TrackQuery("It's You", "Ali Gatie", 212_000L))
        assertTrue(result is LyricsLookupResult.Success)
        val success = result as LyricsLookupResult.Success
        assertTrue(success.lyrics.isWordSynchronized)
        assertEquals(LyricsSource.LYRICS_PLUS, success.lyrics.source)
        assertEquals(1, success.lyrics.lines.size)
        assertEquals("It's you it's always you", success.lyrics.lines[0].text)
        assertEquals(5, success.lyrics.lines[0].words.size)
    }

    @Test
    fun `rejects mismatched track metadata`() {
        val dto = LyricsPlusResponseDto(
            type = "Word",
            metadata = LyricsPlusMetadataDto(title = "Refix Track", artist = "Other Artist"),
            lyrics = listOf(LyricsPlusLineDto(time = 1000, duration = 2000, text = "Line"))
        )
        val result = provider.parseDto(dto, TrackQuery("It's You", "Ali Gatie"))
        assertTrue(result is LyricsLookupResult.NotFound)
    }
}
