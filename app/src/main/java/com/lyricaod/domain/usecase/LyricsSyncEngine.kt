package com.lyricaod.domain.usecase

import android.os.SystemClock
import com.lyricaod.di.ApplicationScope
import com.lyricaod.domain.model.LyricsLookupResult
import com.lyricaod.domain.model.LyricsSource
import com.lyricaod.domain.model.LyricsSyncState
import com.lyricaod.domain.model.MediaPlaybackState
import com.lyricaod.domain.model.SynchronizedLyrics
import com.lyricaod.domain.model.TrackQuery
import com.lyricaod.domain.repository.LyricsRepository
import com.lyricaod.domain.repository.MediaStateRepository
import com.lyricaod.util.NetworkMonitor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

data class LyricsServiceStatus(
    val connected: Boolean = false,
    val message: String = "Idle"
)

/**
 * Observes Spotify playback from [MediaStateRepository], retrieves synchronized lyrics via
 * [LyricsRepository], cancels stale track fetches, and drives a lifecycle-aware sync ticker
 * only while the AOD screen is visible and playback is active.
 */
@Singleton
class LyricsSyncEngine @Inject constructor(
    private val mediaStateRepository: MediaStateRepository,
    private val lyricsRepository: LyricsRepository,
    private val networkMonitor: NetworkMonitor,
    @ApplicationScope private val appScope: CoroutineScope
) {
    private val _syncState = MutableStateFlow(LyricsSyncState())
    val syncState: StateFlow<LyricsSyncState> = _syncState.asStateFlow()

    private val _activeLyrics = MutableStateFlow<SynchronizedLyrics?>(null)
    val activeLyrics: StateFlow<SynchronizedLyrics?> = _activeLyrics.asStateFlow()

    private val _serviceStatus = MutableStateFlow(LyricsServiceStatus())
    val serviceStatus: StateFlow<LyricsServiceStatus> = _serviceStatus.asStateFlow()

    private val _isAodVisible = MutableStateFlow(false)
    @Volatile
    private var isActivityVisible = false
    @Volatile
    private var isOverlayVisible = false

    private var loadedTrackKey: String? = null
    private var loadedLyrics: SynchronizedLyrics? = null
    private var isLoadingTrack: Boolean = false
    private var lookupErrorMessage: String? = null
    private var hasRetryableError: Boolean = false

    private var fetchJob: Job? = null
    private var tickerJob: Job? = null

    init {
        appScope.launch {
            mediaStateRepository.playbackState.collect { playback ->
                onPlaybackUpdated(playback)
            }
        }
        appScope.launch {
            var wasOnline = networkMonitor.isOnline.value
            networkMonitor.isOnline.collect { online ->
                if (online && !wasOnline && hasRetryableError) {
                    retryCurrentTrack()
                }
                wasOnline = online
            }
        }
    }

    fun setAodVisible(visible: Boolean) {
        if (isActivityVisible == visible) return
        isActivityVisible = visible
        updateCombinedVisibility()
    }

    fun setOverlayVisible(visible: Boolean) {
        if (isOverlayVisible == visible) return
        isOverlayVisible = visible
        updateCombinedVisibility()
    }

    private fun updateCombinedVisibility() {
        val visible = isActivityVisible || isOverlayVisible
        if (_isAodVisible.value == visible) return
        _isAodVisible.value = visible
        reconcileTicker(mediaStateRepository.playbackState.value)
        if (visible) {
            emitSyncSnapshot(mediaStateRepository.playbackState.value)
        }
    }

    fun retryCurrentTrack() {
        val state = mediaStateRepository.playbackState.value
        if (!state.hasTrackMetadata) return
        loadedTrackKey = null
        onPlaybackUpdated(state)
    }

    private fun onPlaybackUpdated(playback: MediaPlaybackState) {
        if (!playback.hasTrackMetadata || !playback.isControllerConnected) {
            if (!playback.isControllerConnected && !playback.hasTrackMetadata) {
                fetchJob?.cancel()
                loadedTrackKey = null
                loadedLyrics = null
                _activeLyrics.value = null
                isLoadingTrack = false
                lookupErrorMessage = null
                _serviceStatus.value = LyricsServiceStatus(false, "Waiting for playback")
                stopTicker()
                _syncState.value = LyricsSyncState()
                return
            }
        }

        val query = TrackQuery(
            title = playback.trackTitle,
            artist = playback.artistName,
            durationMs = playback.durationMs
        )

        if (!query.isValid) {
            fetchJob?.cancel()
            loadedTrackKey = null
            loadedLyrics = null
            _activeLyrics.value = null
            isLoadingTrack = false
            lookupErrorMessage = "No synced lyrics available"
            stopTicker()
            emitSyncSnapshot(playback)
            return
        }

        val trackKey = TrackKeyNormalizer.normalizeCacheKey(query.artist, query.title)
        if (trackKey != loadedTrackKey) {
            loadedTrackKey = trackKey
            loadedLyrics = null
            _activeLyrics.value = null
            lookupErrorMessage = null
            isLoadingTrack = true
            _serviceStatus.value = LyricsServiceStatus(false, "Fetching lyrics...")
            emitSyncSnapshot(playback)
            fetchLyricsForTrack(trackKey, query)
        } else {
            emitSyncSnapshot(playback)
        }

        reconcileTicker(playback)
    }

    private fun fetchLyricsForTrack(expectedKey: String, query: TrackQuery) {
        fetchJob?.cancel()
        fetchJob = appScope.launch {
            try {
                val result = lyricsRepository.getLyrics(query)
                if (expectedKey != loadedTrackKey) return@launch

                isLoadingTrack = false
                when (result) {
                    is LyricsLookupResult.Success -> {
                        loadedLyrics = result.lyrics
                        _activeLyrics.value = result.lyrics
                        lookupErrorMessage = null
                        hasRetryableError = false
                        _serviceStatus.value = LyricsServiceStatus(
                            connected = true,
                            message = "Connected (${result.lyrics.source.displayName})"
                        )
                    }

                    is LyricsLookupResult.NotFound -> {
                        loadedLyrics = null
                        _activeLyrics.value = null
                        lookupErrorMessage = result.reason
                        hasRetryableError = false
                        _serviceStatus.value = LyricsServiceStatus(
                            connected = true,
                            message = result.reason
                        )
                    }

                    is LyricsLookupResult.Error -> {
                        loadedLyrics = null
                        _activeLyrics.value = null
                        lookupErrorMessage = result.message
                        hasRetryableError = result.isRetryable
                        _serviceStatus.value = LyricsServiceStatus(
                            connected = false,
                            message = result.message
                        )
                    }
                }

                val latestPlayback = mediaStateRepository.playbackState.value
                emitSyncSnapshot(latestPlayback)
                reconcileTicker(latestPlayback)
            } catch (ce: CancellationException) {
                throw ce
            }
        }
    }

    private fun reconcileTicker(playback: MediaPlaybackState) {
        val lyrics = loadedLyrics
        val shouldTick = _isAodVisible.value &&
            playback.isPlaying &&
            lyrics != null &&
            lyrics.lines.isNotEmpty()

        if (!shouldTick) {
            stopTicker()
            return
        }

        if (tickerJob?.isActive == true) return

        val intervalMs = if (lyrics.isWordSynchronized) {
            WORD_SYNC_INTERVAL_MS
        } else {
            LINE_SYNC_INTERVAL_MS
        }

        tickerJob = appScope.launch {
            while (isActive) {
                val latest = mediaStateRepository.playbackState.value
                if (!_isAodVisible.value || !latest.isPlaying || loadedLyrics == null) {
                    break
                }
                emitSyncSnapshot(latest)
                delay(intervalMs)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun emitSyncSnapshot(
        playback: MediaPlaybackState,
        nowElapsedRealtimeMs: Long = SystemClock.elapsedRealtime()
    ) {
        val currentPos = PositionInterpolator.computeCurrentPositionMs(
            state = playback,
            nowElapsedRealtimeMs = nowElapsedRealtimeMs
        )
        val computed = WordSyncEngine.computeSyncState(
            lyrics = loadedLyrics,
            positionMs = currentPos,
            isLoading = isLoadingTrack,
            errorMessage = lookupErrorMessage
        )
        if (_syncState.value != computed) {
            _syncState.value = computed
        }
    }

    companion object {
        private const val WORD_SYNC_INTERVAL_MS = 25L
        private const val LINE_SYNC_INTERVAL_MS = 100L
    }
}
