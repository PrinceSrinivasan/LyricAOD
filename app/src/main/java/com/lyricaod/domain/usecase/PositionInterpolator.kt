package com.lyricaod.domain.usecase

import com.lyricaod.domain.model.MediaPlaybackState

/**
 * Pure position interpolation calculator so playback interpolation can be
 * tested deterministically on JVM without Android framework dependencies.
 */
object PositionInterpolator {
    fun computeCurrentPositionMs(
        positionMs: Long,
        lastPositionUpdateTime: Long,
        playbackSpeed: Float,
        isPlaying: Boolean,
        durationMs: Long,
        nowElapsedRealtimeMs: Long
    ): Long {
        val base = positionMs.coerceAtLeast(0L)
        val raw = if (!isPlaying || lastPositionUpdateTime <= 0L) {
            base
        } else {
            val delta = (nowElapsedRealtimeMs - lastPositionUpdateTime).coerceAtLeast(0L)
            val effectiveSpeed = if (playbackSpeed > 0f) playbackSpeed else 1.0f
            base + (delta * effectiveSpeed).toLong()
        }
        return if (durationMs > 0L) {
            raw.coerceIn(0L, durationMs)
        } else {
            raw.coerceAtLeast(0L)
        }
    }

    fun computeCurrentPositionMs(
        state: MediaPlaybackState,
        nowElapsedRealtimeMs: Long
    ): Long = computeCurrentPositionMs(
        positionMs = state.positionMs,
        lastPositionUpdateTime = state.lastPositionUpdateTime,
        playbackSpeed = state.playbackSpeed,
        isPlaying = state.isPlaying,
        durationMs = state.durationMs,
        nowElapsedRealtimeMs = nowElapsedRealtimeMs
    )
}
