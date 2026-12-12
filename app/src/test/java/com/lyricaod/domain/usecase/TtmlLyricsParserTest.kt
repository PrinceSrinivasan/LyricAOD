package com.lyricaod.domain.usecase

import com.lyricaod.domain.model.LyricsSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TtmlLyricsParserTest {

    @Test
    fun `parses word-level TTML spans preserving spaces and syllable joins`() {
        val ttml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word">
              <body dur="3:21.570">
                <div begin="27.395" end="32.529">
                  <p begin="27.395" end="28.960" itunes:key="L1">
                    <span begin="27.395" end="27.549">I</span> <span begin="27.549" end="27.740">been</span> <span begin="27.740" end="28.077">tryna</span> <span begin="28.077" end="28.960">call</span>
                  </p>
                  <p begin="30.189" end="32.529" itunes:key="L2">
                    <span begin="30.189" end="30.500">long</span> <span begin="31.839" end="31.996">e</span><span begin="31.996" end="32.529">nough</span>
                  </p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val parsed = TtmlLyricsParser.parse(ttml)

        assertTrue(parsed.isWordSynchronized)
        assertEquals(LyricsSource.BETTER_LYRICS, parsed.source)
        assertEquals(2, parsed.lines.size)

        val line1 = parsed.lines[0]
        assertEquals("I been tryna call", line1.text)
        assertEquals(4, line1.words.size)
        assertEquals("I ", line1.words[0].text)
        assertEquals(27_395L, line1.words[0].startTimeMs)
        assertEquals(27_549L, line1.words[0].endTimeMs)

        val line2 = parsed.lines[1]
        assertEquals("long enough", line2.text)
        assertEquals(3, line2.words.size)
        assertEquals("long ", line2.words[0].text)
        assertEquals("e", line2.words[1].text)
        assertEquals("nough", line2.words[2].text)
    }

    @Test
    fun `parses line-only TTML honestly as non-word-synchronized`() {
        val ttml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Line">
              <body>
                <div>
                  <p begin="10.127" end="14.254">It's you, it's always you</p>
                  <p begin="1:14.880" end="1:19.994">If I'm ever gonna fall in love</p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val parsed = TtmlLyricsParser.parse(ttml)
        assertFalse(parsed.isWordSynchronized)
        assertEquals(2, parsed.lines.size)
        assertEquals(10_127L, parsed.lines[0].startTimeMs)
        assertEquals(74_880L, parsed.lines[1].startTimeMs)
    }
}
