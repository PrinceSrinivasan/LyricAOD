package com.lyricaod.domain.usecase

import org.junit.Assert.assertEquals
import org.junit.Test

class PositionInterpolatorTest {

    @Test
    fun `interpolates playback position using elapsed realtime and speed`() {
        val result = PositionInterpolator.computeCurrentPositionMs(
            positionMs = 10_000L,
            lastPositionUpdateTime = 1_000L,
            playbackSpeed = 1.5f,
            isPlaying = true,
            durationMs = 200_000L,
            nowElapsedRealtimeMs = 5_000L
        )
        assertEquals(16_000L, result)
    }

    @Test
    fun `freezes position when paused`() {
        val result = PositionInterpolator.computeCurrentPositionMs(
            positionMs = 45_000L,
            lastPositionUpdateTime = 1_000L,
            playbackSpeed = 1.0f,
            isPlaying = false,
            durationMs = 200_000L,
            nowElapsedRealtimeMs = 25_000L
        )
        assertEquals(45_000L, result)
    }

    @Test
    fun `clamps interpolated position to track duration`() {
        val result = PositionInterpolator.computeCurrentPositionMs(
            positionMs = 195_000L,
            lastPositionUpdateTime = 1_000L,
            playbackSpeed = 1.0f,
            isPlaying = true,
            durationMs = 200_000L,
            nowElapsedRealtimeMs = 20_000L
        )
        assertEquals(200_000L, result)
    }

    @Test
    fun `clamps negative base position to zero`() {
        val result = PositionInterpolator.computeCurrentPositionMs(
            positionMs = -500L,
            lastPositionUpdateTime = 0L,
            playbackSpeed = 1.0f,
            isPlaying = false,
            durationMs = 200_000L,
            nowElapsedRealtimeMs = 10_000L
        )
        assertEquals(0L, result)
    }
}
