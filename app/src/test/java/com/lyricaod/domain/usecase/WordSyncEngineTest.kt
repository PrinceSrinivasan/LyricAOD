package com.lyricaod.domain.usecase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WordSyncEngineTest {

    private val enhancedLyrics = LrcParser.parse(
        """
            [00:10.00]<00:10.00>First <00:10.50>line <00:11.00>here<00:11.50>
            [00:20.00]<00:20.00>Second <00:20.60>line <00:21.20>now<00:21.90>
            [00:30.00]<00:30.00>Final <00:30.40>line
        """.trimIndent(),
        trackDurationMs = 35_000L
    )

    private val lineOnlyLyrics = LrcParser.parse(
        """
            [00:05.00]Line one
            [00:15.00]Line two
        """.trimIndent(),
        trackDurationMs = 25_000L
    )

    @Test
    fun `binary search finds active line and active word across playback and seeks`() {
        // Before first line
        val beforeStart = WordSyncEngine.computeSyncState(enhancedLyrics, 4_000L)
        assertNull(beforeStart.previousLine)
        assertNull(beforeStart.currentLine)
        assertEquals(enhancedLyrics.lines[0], beforeStart.nextLine)
        assertEquals(-1, beforeStart.activeWordIndex)

        // Inside second word of first line
        val midFirst = WordSyncEngine.computeSyncState(enhancedLyrics, 10_700L)
        assertNull(midFirst.previousLine)
        assertEquals(enhancedLyrics.lines[0], midFirst.currentLine)
        assertEquals(enhancedLyrics.lines[1], midFirst.nextLine)
        assertEquals(1, midFirst.activeWordIndex)

        // After final word of first line finishes (before second line starts)
        val afterFirstWords = WordSyncEngine.computeSyncState(enhancedLyrics, 12_000L)
        assertEquals(3, afterFirstWords.activeWordIndex)

        // Forward seek to third word of second line
        val forwardSeek = WordSyncEngine.computeSyncState(enhancedLyrics, 21_400L)
        assertEquals(enhancedLyrics.lines[0], forwardSeek.previousLine)
        assertEquals(enhancedLyrics.lines[1], forwardSeek.currentLine)
        assertEquals(enhancedLyrics.lines[2], forwardSeek.nextLine)
        assertEquals(2, forwardSeek.activeWordIndex)

        // Backward seek back to first word of first line
        val backwardSeek = WordSyncEngine.computeSyncState(enhancedLyrics, 10_100L)
        assertEquals(0, backwardSeek.activeWordIndex)
        assertEquals(enhancedLyrics.lines[0], backwardSeek.currentLine)
    }

    @Test
    fun `line-synchronized lyrics honestly disable word highlighting`() {
        val state = WordSyncEngine.computeSyncState(lineOnlyLyrics, 16_000L)
        assertTrue(state.lyricsAvailable)
        assertFalse(state.isWordSynchronized)
        assertEquals("Line one", state.previousLine?.text)
        assertEquals("Line two", state.currentLine?.text)
        assertNull(state.nextLine)
        assertEquals(-1, state.activeWordIndex)
    }
}
