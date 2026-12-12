package com.lyricaod.presentation.aod

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lyricaod.domain.model.AppSettings
import com.lyricaod.domain.model.LyricsSource
import com.lyricaod.domain.model.MediaPlaybackState
import com.lyricaod.domain.repository.MediaStateRepository
import com.lyricaod.domain.repository.SettingsRepository
import com.lyricaod.domain.usecase.LrcParser
import com.lyricaod.domain.usecase.LyricsSyncEngine
import com.lyricaod.domain.usecase.PositionInterpolator
import com.lyricaod.domain.usecase.WordSyncEngine
import com.lyricaod.util.AlbumArtColorExtractor
import com.lyricaod.util.CoverPaletteColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.roundToInt

@HiltViewModel
class AodViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val mediaStateRepository: MediaStateRepository,
    private val lyricsSyncEngine: LyricsSyncEngine
) : ViewModel() {

    private val _previewRequested = MutableStateFlow(false)
    private val _isVisible = MutableStateFlow(false)
    private val _samplePlaying = MutableStateFlow(true)
    private val _samplePositionMs = MutableStateFlow(2_000L)
    private val _displayPositionMs = MutableStateFlow(0L)
    private val _pauseCountdownSeconds = MutableStateFlow(0)
    private val _coverPalette = MutableStateFlow(CoverPaletteColors())

    private val _closeEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val closeEvents: SharedFlow<Unit> = _closeEvents.asSharedFlow()

    private var positionTickerJob: Job? = null
    private var pauseTimeoutJob: Job? = null
    private var sampleTickerJob: Job? = null
    private var colorJob: Job? = null
    private var lastColoredBitmap: Bitmap? = null

    private var hasSeenPlaybackWhileOpen = false
    private var wasPlayingPreviously = false

    private val sampleLyrics = LrcParser.parse(
        rawLrc = """
            [00:00.00]<00:00.00>Previous <00:00.60>sample <00:01.20>lyric <00:01.70>line<00:02.00>
            [00:02.00]<00:02.00>Word <00:02.60>by <00:03.10>word <00:03.70>karaoke <00:04.40>preview<00:05.20>
            [00:05.20]<00:05.20>Next <00:05.80>sample <00:06.40>lyric <00:07.00>line<00:08.00>
            [00:08.00]<00:08.00>Ambient <00:08.60>cover <00:09.20>gradient <00:09.80>glow<00:10.50>
        """.trimIndent(),
        trackDurationMs = SAMPLE_DURATION_MS
    ).copy(source = LyricsSource.ENHANCED_LRC, isWordSynchronized = true)

    val uiState: StateFlow<AodUiState> = combine(
        settingsRepository.settingsFlow,
        mediaStateRepository.playbackState,
        combine(lyricsSyncEngine.syncState, lyricsSyncEngine.activeLyrics) { sync, rawLyrics ->
            sync to rawLyrics
        },
        combine(_previewRequested, _samplePlaying, _samplePositionMs) { preview, samplePlay, samplePos ->
            Triple(preview, samplePlay, samplePos)
        },
        combine(_displayPositionMs, _pauseCountdownSeconds, _coverPalette) { pos, countdown, palette ->
            Triple(pos, countdown, palette)
        }
    ) { settings, playback, lyricsPair, sampleState, timing ->
        val (liveSync, liveLyrics) = lyricsPair
        val (previewRequested, samplePlaying, samplePosMs) = sampleState
        val (liveDisplayPos, countdown, coverPalette) = timing

        val useSamplePreview = previewRequested && !playback.hasTrackMetadata
        if (useSamplePreview) {
            val sampleSync = WordSyncEngine.computeSyncState(
                lyrics = sampleLyrics,
                positionMs = samplePosMs,
                isLoading = false,
                errorMessage = null
            )
            AodUiState(
                settings = settings,
                playbackState = MediaPlaybackState(
                    isSpotifyAvailable = playback.isSpotifyAvailable,
                    isPlaying = samplePlaying,
                    trackTitle = "Preview Track",
                    artistName = "Sample UI Mode (Music inactive)",
                    durationMs = SAMPLE_DURATION_MS,
                    positionMs = samplePosMs,
                    lastPositionUpdateTime = SystemClock.elapsedRealtime(),
                    playbackSpeed = 1.0f,
                    isControllerConnected = false,
                    isPreviewMode = true
                ),
                lyricsSyncState = sampleSync,
                activeLyrics = sampleLyrics,
                displayPositionMs = samplePosMs,
                accentColorArgb = AlbumArtColorExtractor.PREVIEW_ACCENT_ARGB,
                secondaryAccentColorArgb = AlbumArtColorExtractor.PREVIEW_SECONDARY_ACCENT_ARGB,
                tertiaryAccentColorArgb = AlbumArtColorExtractor.PREVIEW_TERTIARY_ACCENT_ARGB,
                isSamplePreviewActive = true,
                isPauseTimeoutWarning = false,
                pauseCountdownSeconds = 0
            )
        } else {
            val resolvedPos = if (playback.isPlaying) {
                liveDisplayPos
            } else {
                PositionInterpolator.computeCurrentPositionMs(
                    state = playback,
                    nowElapsedRealtimeMs = SystemClock.elapsedRealtime()
                )
            }
            AodUiState(
                settings = settings,
                playbackState = playback,
                lyricsSyncState = liveSync,
                activeLyrics = liveLyrics,
                displayPositionMs = resolvedPos,
                accentColorArgb = coverPalette.primaryArgb,
                secondaryAccentColorArgb = coverPalette.secondaryArgb,
                tertiaryAccentColorArgb = coverPalette.tertiaryArgb,
                isSamplePreviewActive = false,
                isPauseTimeoutWarning = countdown > 0,
                pauseCountdownSeconds = countdown
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AodUiState()
    )

    init {
        viewModelScope.launch {
            mediaStateRepository.playbackState.collect { playback ->
                handlePlaybackTransition(playback)
                updateCoverAccent(playback.albumArt)
            }
        }
    }

    fun setPreviewRequested(preview: Boolean) {
        _previewRequested.value = preview
        reconcileTimers()
    }

    fun onVisibilityChanged(visible: Boolean) {
        _isVisible.value = visible
        lyricsSyncEngine.setAodVisible(visible)
        if (visible) {
            val current = mediaStateRepository.playbackState.value
            if (!_previewRequested.value && !current.isPlaying &&
                (current.hasTrackMetadata || !current.isControllerConnected)
            ) {
                startPauseTimeout()
            }
        } else {
            cancelPauseTimeout()
        }
        reconcileTimers()
    }

    private fun updateCoverAccent(bitmap: Bitmap?) {
        if (bitmap === lastColoredBitmap) return
        lastColoredBitmap = bitmap
        colorJob?.cancel()
        if (bitmap == null) {
            _coverPalette.value = CoverPaletteColors()
            return
        }
        colorJob = viewModelScope.launch {
            val extracted = withContext(Dispatchers.Default) {
                AlbumArtColorExtractor.extractPalette(bitmap)
            }
            _coverPalette.value = extracted
        }
    }

    private fun handlePlaybackTransition(playback: MediaPlaybackState) {
        _displayPositionMs.value = PositionInterpolator.computeCurrentPositionMs(
            state = playback,
            nowElapsedRealtimeMs = SystemClock.elapsedRealtime()
        )

        val useSample = _previewRequested.value && !playback.hasTrackMetadata
        if (useSample) {
            cancelPauseTimeout()
            reconcileTimers()
            return
        }

        if (playback.isPlaying && playback.isControllerConnected) {
            hasSeenPlaybackWhileOpen = true
            wasPlayingPreviously = true
            cancelPauseTimeout()
        } else if (_isVisible.value && (wasPlayingPreviously || hasSeenPlaybackWhileOpen || !_previewRequested.value)) {
            wasPlayingPreviously = false
            startPauseTimeout()
        }

        reconcileTimers()
    }

    private fun reconcileTimers() {
        val visible = _isVisible.value
        val playback = mediaStateRepository.playbackState.value
        val useSample = _previewRequested.value && !playback.hasTrackMetadata

        if (!visible) {
            positionTickerJob?.cancel()
            positionTickerJob = null
            sampleTickerJob?.cancel()
            sampleTickerJob = null
            return
        }

        if (useSample) {
            positionTickerJob?.cancel()
            positionTickerJob = null
            if (_samplePlaying.value && sampleTickerJob?.isActive != true) {
                sampleTickerJob = viewModelScope.launch {
                    while (isActive) {
                        delay(40L)
                        if (!_samplePlaying.value || !_isVisible.value) break
                        val next = _samplePositionMs.value + 40L
                        _samplePositionMs.value = if (next >= SAMPLE_DURATION_MS) 0L else next
                    }
                }
            } else if (!_samplePlaying.value) {
                sampleTickerJob?.cancel()
                sampleTickerJob = null
            }
        } else {
            sampleTickerJob?.cancel()
            sampleTickerJob = null
            if (playback.isPlaying && positionTickerJob?.isActive != true) {
                positionTickerJob = viewModelScope.launch {
                    while (isActive) {
                        val latest = mediaStateRepository.playbackState.value
                        if (!latest.isPlaying || !_isVisible.value) break
                        _displayPositionMs.value = PositionInterpolator.computeCurrentPositionMs(
                            state = latest,
                            nowElapsedRealtimeMs = SystemClock.elapsedRealtime()
                        )
                        delay(100L)
                    }
                }
            } else if (!playback.isPlaying) {
                positionTickerJob?.cancel()
                positionTickerJob = null
            }
        }
    }

    private fun startPauseTimeout() {
        if (pauseTimeoutJob?.isActive == true) return
        pauseTimeoutJob = viewModelScope.launch {
            val timeoutSeconds = runCatching {
                settingsRepository.settingsFlow.first().pauseTimeoutSeconds
            }.getOrDefault(AppSettings().pauseTimeoutSeconds)

            for (remaining in timeoutSeconds downTo 1) {
                val latest = mediaStateRepository.playbackState.value
                if ((latest.isPlaying && latest.isControllerConnected) || !_isVisible.value) {
                    _pauseCountdownSeconds.value = 0
                    return@launch
                }
                _pauseCountdownSeconds.value = remaining
                delay(1_000L)
            }
            _pauseCountdownSeconds.value = 0
            val finalState = mediaStateRepository.playbackState.value
            if ((!finalState.isPlaying || !finalState.isControllerConnected) && _isVisible.value) {
                _closeEvents.tryEmit(Unit)
            }
        }
    }

    private fun cancelPauseTimeout() {
        pauseTimeoutJob?.cancel()
        pauseTimeoutJob = null
        _pauseCountdownSeconds.value = 0
    }

    fun togglePlayPause() {
        val state = uiState.value
        if (state.isSamplePreviewActive) {
            _samplePlaying.value = !_samplePlaying.value
            reconcileTimers()
        } else {
            mediaStateRepository.togglePlayPause()
        }
    }

    fun skipToNext() {
        if (uiState.value.isSamplePreviewActive) {
            _samplePositionMs.value = 0L
        } else {
            mediaStateRepository.skipToNext()
        }
    }

    fun skipToPrevious() {
        if (uiState.value.isSamplePreviewActive) {
            _samplePositionMs.value = 0L
        } else {
            mediaStateRepository.skipToPrevious()
        }
    }

    fun seekTo(positionMs: Long) {
        if (uiState.value.isSamplePreviewActive) {
            _samplePositionMs.value = positionMs.coerceIn(0L, SAMPLE_DURATION_MS)
        } else {
            _displayPositionMs.value = positionMs
            mediaStateRepository.seekTo(positionMs)
        }
    }

    fun retryLyrics() {
        lyricsSyncEngine.retryCurrentTrack()
    }

    fun adjustBrightnessByPercent(deltaPercent: Int) {
        val currentPercent = (uiState.value.settings.aodBrightness * 100f).roundToInt()
        val nextPercent = (currentPercent + deltaPercent).coerceIn(1, 100)
        viewModelScope.launch {
            settingsRepository.setAodBrightness(nextPercent / 100f)
        }
    }

    override fun onCleared() {
        positionTickerJob?.cancel()
        sampleTickerJob?.cancel()
        pauseTimeoutJob?.cancel()
        colorJob?.cancel()
        lyricsSyncEngine.setAodVisible(false)
    }

    companion object {
        private const val SAMPLE_DURATION_MS = 10_500L
    }
}
