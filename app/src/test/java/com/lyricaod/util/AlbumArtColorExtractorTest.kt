package com.lyricaod.util

import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AlbumArtColorExtractorTest {

    @Test
    fun `extracts dominant color while clamping brightness for subtle OLED gradient`() {
        val brightRedPixels = IntArray(64) { Color.rgb(255, 40, 30) }
        val extracted = AlbumArtColorExtractor.extractFromPixels(brightRedPixels)

        val hsv = FloatArray(3)
        Color.colorToHSV(extracted, hsv)

        // Hue near red (~0..15 or ~345..360), brightness capped <= 0.55 so background is never too bright
        assertTrue(hsv[0] < 20f || hsv[0] > 340f)
        assertTrue(hsv[2] <= 0.56f)
        assertTrue(hsv[1] <= 0.74f)
    }

    @Test
    fun `returns muted fallback for empty or pure black art`() {
        val pureBlack = IntArray(16) { Color.BLACK }
        assertEquals(
            AlbumArtColorExtractor.DEFAULT_MUTED_ACCENT_ARGB,
            AlbumArtColorExtractor.extractFromPixels(pureBlack)
        )
    }

    @Test
    fun `extractPalette returns distinct muted multi-tone palette for colorful art`() {
        val mixedPixels = IntArray(64) { idx ->
            if (idx < 40) Color.rgb(220, 40, 80) else Color.rgb(40, 120, 230)
        }
        val palette = AlbumArtColorExtractor.extractPaletteFromPixels(mixedPixels)
        assertTrue(palette.primaryArgb != palette.secondaryArgb)
    }
}
