package com.lyricaod.domain.repository

import com.lyricaod.domain.model.MediaPlaybackState
import kotlinx.coroutines.flow.StateFlow

interface MediaStateRepository {
    val playbackState: StateFlow<MediaPlaybackState>

    fun play()
    fun pause()
    fun togglePlayPause()
    fun skipToNext()
    fun skipToPrevious()
    fun seekTo(positionMs: Long)
}
