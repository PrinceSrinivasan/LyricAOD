package com.lyricaod.domain.usecase

import com.lyricaod.domain.model.LyricsSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {

    @Test
    fun `parses centiseconds milliseconds metadata and sorts out-of-order lines`() {
        val raw = """
            [ar:M83]
            [ti:Midnight City]
            [al:Hurry Up, We're Dreaming]
            [00:25.500]Waiting in a car
            [00:12.40]Waiting for a ride in the dark
            [invalid:line]
            [00:75.00]Invalid seconds ignored
            [00:18.00]
        """.trimIndent()

        val parsed = LrcParser.parse(raw, trackDurationMs = 240_000L)

        assertFalse(parsed.isWordSynchronized)
        assertEquals(LyricsSource.LRCLIB, parsed.source)
        assertEquals(3, parsed.lines.size)

        assertEquals(12_400L, parsed.lines[0].startTimeMs)
        assertEquals("Waiting for a ride in the dark", parsed.lines[0].text)
        assertEquals(18_000L, parsed.lines[0].endTimeMs)

        // Empty lyric line preserved as instrumental gap
        assertEquals(18_000L, parsed.lines[1].startTimeMs)
        assertTrue(parsed.lines[1].isInstrumentalGap)

        assertEquals(25_500L, parsed.lines[2].startTimeMs)
        assertEquals("Waiting in a car", parsed.lines[2].text)
        assertEquals(240_000L, parsed.lines[2].endTimeMs)

        // Plain LRC never invents fake word timestamps
        assertEquals(1, parsed.lines[0].words.size)
        assertEquals(12_400L, parsed.lines[0].words[0].startTimeMs)
        assertEquals(18_000L, parsed.lines[0].words[0].endTimeMs)
    }

    @Test
    fun `applies offset tag and expands multiple timestamps per line`() {
        val raw = """
            [offset:+500]
            [00:10.00][00:40.00]Chorus line
            [00:20.00]Verse line
        """.trimIndent()

        val parsed = LrcParser.parse(raw)

        assertEquals(3, parsed.lines.size)
        assertEquals(9_500L, parsed.lines[0].startTimeMs)
        assertEquals("Chorus line", parsed.lines[0].text)

        assertEquals(19_500L, parsed.lines[1].startTimeMs)
        assertEquals("Verse line", parsed.lines[1].text)

        assertEquals(39_500L, parsed.lines[2].startTimeMs)
        assertEquals("Chorus line", parsed.lines[2].text)
    }

    @Test
    fun `parses enhanced lrc word timestamps preserving spacing punctuation and trailing end tags`() {
        val raw = """
            [00:10.00]<00:10.00>Hello <00:10.45>world, <00:10.95>how<00:11.20>dy!<00:11.80>
            [00:15.00]<00:15.00>Next <00:15.50>line
        """.trimIndent()

        val parsed = LrcParser.parse(raw)

        assertTrue(parsed.isWordSynchronized)
        assertEquals(LyricsSource.ENHANCED_LRC, parsed.source)
        assertEquals(2, parsed.lines.size)

        val firstWords = parsed.lines[0].words
        assertEquals(4, firstWords.size)
        assertEquals("Hello ", firstWords[0].text)
        assertEquals(10_000L, firstWords[0].startTimeMs)
        assertEquals(10_450L, firstWords[0].endTimeMs)

        assertEquals("world, ", firstWords[1].text)
        assertEquals(10_450L, firstWords[1].startTimeMs)
        assertEquals(10_950L, firstWords[1].endTimeMs)

        assertEquals("how", firstWords[2].text)
        assertEquals(10_950L, firstWords[2].startTimeMs)
        assertEquals(11_200L, firstWords[2].endTimeMs)

        assertEquals("dy!", firstWords[3].text)
        assertEquals(11_200L, firstWords[3].startTimeMs)
        assertEquals(11_800L, firstWords[3].endTimeMs)
        assertEquals("Hello world, howdy!", parsed.lines[0].text)

        val secondWords = parsed.lines[1].words
        assertEquals(2, secondWords.size)
        assertEquals("Next ", secondWords[0].text)
        assertEquals(15_000L, secondWords[0].startTimeMs)
        assertEquals(15_500L, secondWords[0].endTimeMs)
        assertEquals("line", secondWords[1].text)
        assertEquals(15_500L, secondWords[1].startTimeMs)
    }
}
