package com.lyricaod.util

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class CoverPaletteColors(
    val primaryArgb: Int = AlbumArtColorExtractor.DEFAULT_MUTED_ACCENT_ARGB,
    val secondaryArgb: Int = AlbumArtColorExtractor.DEFAULT_SECONDARY_ACCENT_ARGB,
    val tertiaryArgb: Int = AlbumArtColorExtractor.DEFAULT_TERTIARY_ACCENT_ARGB
)

/**
 * Extracts a restrained, OLED-friendly color palette from album artwork without requiring
 * external palette libraries. Caps saturation and brightness so gradients remain dark and subtle.
 */
object AlbumArtColorExtractor {

    const val DEFAULT_MUTED_ACCENT_ARGB: Int = 0xFF1A1E26.toInt()
    const val DEFAULT_SECONDARY_ACCENT_ARGB: Int = 0xFF28192A.toInt()
    const val DEFAULT_TERTIARY_ACCENT_ARGB: Int = 0xFF132229.toInt()
    const val PREVIEW_ACCENT_ARGB: Int = 0xFF6B1E18.toInt()
    const val PREVIEW_SECONDARY_ACCENT_ARGB: Int = 0xFF4E1B3A.toInt()
    const val PREVIEW_TERTIARY_ACCENT_ARGB: Int = 0xFF2B2246.toInt()

    fun extractAccentArgb(bitmap: Bitmap?): Int = extractPalette(bitmap).primaryArgb

    fun extractPalette(bitmap: Bitmap?): CoverPaletteColors {
        if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return CoverPaletteColors()
        }
        return try {
            val sampleW = min(32, bitmap.width)
            val sampleH = min(32, bitmap.height)
            val scaled = if (bitmap.width > 32 || bitmap.height > 32) {
                Bitmap.createScaledBitmap(bitmap, sampleW, sampleH, true)
            } else {
                bitmap
            }
            val pixels = IntArray(sampleW * sampleH)
            scaled.getPixels(pixels, 0, sampleW, 0, 0, sampleW, sampleH)
            if (scaled !== bitmap) {
                scaled.recycle()
            }
            extractPaletteFromPixels(pixels)
        } catch (e: Exception) {
            AppLogger.w("AlbumArtColor", "Failed extracting cover accent palette", e)
            CoverPaletteColors()
        }
    }

    internal fun extractFromPixels(pixels: IntArray): Int =
        extractPaletteFromPixels(pixels).primaryArgb

    internal fun extractPaletteFromPixels(pixels: IntArray): CoverPaletteColors {
        if (pixels.isEmpty()) return CoverPaletteColors()

        // Bucket hues into 24 bins (15 degrees each) weighted by saturation & mid-range luminance.
        val bucketCount = 24
        val weights = FloatArray(bucketCount)
        val rSum = FloatArray(bucketCount)
        val gSum = FloatArray(bucketCount)
        val bSum = FloatArray(bucketCount)

        var fallbackWeight = 0f
        var fallbackR = 0f
        var fallbackG = 0f
        var fallbackB = 0f

        for (pixel in pixels) {
            val a = (pixel ushr 24) and 0xFF
            if (a < 128) continue
            val r = ((pixel ushr 16) and 0xFF) / 255f
            val g = ((pixel ushr 8) and 0xFF) / 255f
            val b = (pixel and 0xFF) / 255f

            val maxC = max(r, max(g, b))
            val minC = min(r, min(g, b))
            val delta = maxC - minC
            val saturation = if (maxC > 0f) delta / maxC else 0f
            val brightness = maxC

            if (brightness < 0.08f || (brightness > 0.96f && saturation < 0.18f)) continue

            if (saturation < 0.16f) {
                val w = 0.25f * brightness
                fallbackWeight += w
                fallbackR += r * w
                fallbackG += g * w
                fallbackB += b * w
                continue
            }

            val hueDeg = computeHueDegrees(r, g, b, maxC, delta)
            val bin = ((hueDeg / 360f) * bucketCount).toInt().coerceIn(0, bucketCount - 1)
            val weight = saturation * saturation * (0.4f + brightness * 0.6f)
            weights[bin] += weight
            rSum[bin] += r * weight
            gSum[bin] += g * weight
            bSum[bin] += b * weight
        }

        var bestBin = -1
        var bestWeight = 0f
        for (i in 0 until bucketCount) {
            if (weights[i] > bestWeight) {
                bestWeight = weights[i]
                bestBin = i
            }
        }

        val (rawR, rawG, rawB) = if (bestBin >= 0 && bestWeight > 0.05f) {
            Triple(rSum[bestBin] / bestWeight, gSum[bestBin] / bestWeight, bSum[bestBin] / bestWeight)
        } else if (fallbackWeight > 0f) {
            Triple(fallbackR / fallbackWeight, fallbackG / fallbackWeight, fallbackB / fallbackWeight)
        } else {
            return CoverPaletteColors()
        }

        // Clamp saturation and brightness so the background glow stays moody and never too bright.
        val primaryHsv = FloatArray(3)
        rgbToHsv(rawR, rawG, rawB, primaryHsv)
        primaryHsv[1] = primaryHsv[1].coerceIn(0f, 0.72f)
        primaryHsv[2] = primaryHsv[2].coerceIn(0.18f, 0.54f)
        val primaryArgb = hsvToArgb(primaryHsv[0], primaryHsv[1], primaryHsv[2])

        val secondBin = findDistinctBin(weights, bucketCount, bestBin, minBinDistance = 2, minWeight = bestWeight * 0.14f)
        val secondaryArgb = if (secondBin >= 0) {
            val sHsv = FloatArray(3)
            rgbToHsv(rSum[secondBin] / weights[secondBin], gSum[secondBin] / weights[secondBin], bSum[secondBin] / weights[secondBin], sHsv)
            sHsv[1] = sHsv[1].coerceIn(0.14f, 0.68f)
            sHsv[2] = sHsv[2].coerceIn(0.18f, 0.48f)
            hsvToArgb(sHsv[0], sHsv[1], sHsv[2])
        } else {
            val shiftedHue = (primaryHsv[0] + 36f) % 360f
            hsvToArgb(shiftedHue, primaryHsv[1].coerceIn(0.18f, 0.65f), (primaryHsv[2] * 0.88f).coerceIn(0.16f, 0.44f))
        }

        val thirdBin = findDistinctBin(weights, bucketCount, bestBin, minBinDistance = 4, minWeight = bestWeight * 0.10f)
            .takeIf { it != secondBin } ?: -1
        val tertiaryArgb = if (thirdBin >= 0) {
            val tHsv = FloatArray(3)
            rgbToHsv(rSum[thirdBin] / weights[thirdBin], gSum[thirdBin] / weights[thirdBin], bSum[thirdBin] / weights[thirdBin], tHsv)
            tHsv[1] = tHsv[1].coerceIn(0.14f, 0.64f)
            tHsv[2] = tHsv[2].coerceIn(0.15f, 0.42f)
            hsvToArgb(tHsv[0], tHsv[1], tHsv[2])
        } else {
            val compHue = (primaryHsv[0] - 32f + 360f) % 360f
            hsvToArgb(compHue, primaryHsv[1].coerceIn(0.16f, 0.60f), (primaryHsv[2] * 0.78f).coerceIn(0.14f, 0.38f))
        }

        return CoverPaletteColors(
            primaryArgb = primaryArgb,
            secondaryArgb = secondaryArgb,
            tertiaryArgb = tertiaryArgb
        )
    }

    private fun findDistinctBin(
        weights: FloatArray,
        bucketCount: Int,
        referenceBin: Int,
        minBinDistance: Int,
        minWeight: Float
    ): Int {
        if (referenceBin < 0 || minWeight <= 0f) return -1
        var bestIdx = -1
        var bestW = minWeight
        for (i in 0 until bucketCount) {
            val rawDist = abs(i - referenceBin)
            val circularDist = min(rawDist, bucketCount - rawDist)
            if (circularDist >= minBinDistance && weights[i] > bestW) {
                bestW = weights[i]
                bestIdx = i
            }
        }
        return bestIdx
    }

    private fun computeHueDegrees(r: Float, g: Float, b: Float, maxC: Float, delta: Float): Float {
        if (delta <= 0f) return 0f
        val rawHue = when (maxC) {
            r -> ((g - b) / delta) % 6f
            g -> ((b - r) / delta) + 2f
            else -> ((r - g) / delta) + 4f
        }
        val deg = rawHue * 60f
        return if (deg < 0f) deg + 360f else deg
    }

    private fun rgbToHsv(r: Float, g: Float, b: Float, out: FloatArray) {
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        out[0] = computeHueDegrees(r, g, b, maxC, delta)
        out[1] = if (maxC > 0f) delta / maxC else 0f
        out[2] = maxC
    }

    private fun hsvToArgb(hue: Float, sat: Float, value: Float): Int {
        val c = value * sat
        val x = c * (1f - kotlin.math.abs(((hue / 60f) % 2f) - 1f))
        val m = value - c
        val (r1, g1, b1) = when {
            hue < 60f -> Triple(c, x, 0f)
            hue < 120f -> Triple(x, c, 0f)
            hue < 180f -> Triple(0f, c, x)
            hue < 240f -> Triple(0f, x, c)
            hue < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((r1 + m) * 255f).toInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).toInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).toInt().coerceIn(0, 255)
        return Color.argb(255, r, g, b)
    }
}
