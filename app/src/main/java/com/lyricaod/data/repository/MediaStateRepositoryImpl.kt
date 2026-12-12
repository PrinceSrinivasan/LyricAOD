package com.lyricaod.data.repository

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.SystemClock
import coil3.ImageLoader
import com.lyricaod.di.ApplicationScope
import com.lyricaod.domain.model.MediaPlaybackState
import com.lyricaod.domain.model.NotificationIconModel
import com.lyricaod.domain.model.SupportedMusicApps
import com.lyricaod.domain.repository.MediaStateRepository
import com.lyricaod.util.AppLogger
import com.lyricaod.util.BitmapUtils
import com.lyricaod.util.PermissionChecker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Abstraction over Android MediaController transport controls and snapshots
 * so playback behavior can be tested cleanly without requiring a live Spotify process.
 */
interface MediaControllerHandle {
    val packageName: String
    val currentMetadata: MediaMetadata?
    val currentPlaybackState: PlaybackState?
    fun play()
    fun pause()
    fun skipToNext()
    fun skipToPrevious()
    fun seekTo(positionMs: Long)
}

class AndroidMediaControllerHandle(
    val controller: MediaController
) : MediaControllerHandle {
    override val packageName: String get() = controller.packageName
    override val currentMetadata: MediaMetadata? get() = controller.metadata
    override val currentPlaybackState: PlaybackState? get() = controller.playbackState

    override fun play() = controller.transportControls.play()
    override fun pause() = controller.transportControls.pause()
    override fun skipToNext() = controller.transportControls.skipToNext()
    override fun skipToPrevious() = controller.transportControls.skipToPrevious()
    override fun seekTo(positionMs: Long) = controller.transportControls.seekTo(positionMs)
}

@Singleton
class MediaStateRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val permissionChecker: PermissionChecker,
    private val imageLoader: ImageLoader,
    @ApplicationScope private val appScope: CoroutineScope
) : MediaStateRepository {

    private val _playbackState = MutableStateFlow(
        MediaPlaybackState(isSpotifyAvailable = permissionChecker.isAnyMusicAppInstalled())
    )
    override val playbackState: StateFlow<MediaPlaybackState> = _playbackState.asStateFlow()

    private val _listenerConnected = MutableStateFlow(false)
    val listenerConnected: StateFlow<Boolean> = _listenerConnected.asStateFlow()

    private val _monitoringActive = MutableStateFlow(false)
    val monitoringActive: StateFlow<Boolean> = _monitoringActive.asStateFlow()

    @Volatile
    private var activeHandle: MediaControllerHandle? = null

    private var artworkFetchJob: Job? = null
    private var lastArtUriLoaded: String? = null
    private var supportedActions: Long = 0L

    fun setListenerConnected(connected: Boolean) {
        _listenerConnected.value = connected
        if (!connected) {
            detachController()
        } else {
            refreshSpotifyAvailability()
        }
    }

    fun setMonitoringActive(active: Boolean) {
        _monitoringActive.value = active
        if (!active) {
            detachController()
            _playbackState.value = MediaPlaybackState(
                isSpotifyAvailable = permissionChecker.isAnyMusicAppInstalled(),
                activeNotificationIcons = emptyList()
            )
        }
    }

    fun refreshSpotifyAvailability() {
        val installed = permissionChecker.isAnyMusicAppInstalled()
        _playbackState.update { it.copy(isSpotifyAvailable = installed) }
    }

    fun attachController(handle: MediaControllerHandle) {
        activeHandle = handle
        applySnapshot(
            metadata = handle.currentMetadata,
            state = handle.currentPlaybackState,
            controllerConnected = true
        )
    }

    fun detachController() {
        activeHandle = null
        artworkFetchJob?.cancel()
        artworkFetchJob = null
        lastArtUriLoaded = null
        supportedActions = 0L
        _playbackState.update { current ->
            MediaPlaybackState(
                isSpotifyAvailable = permissionChecker.isAnyMusicAppInstalled(),
                activeNotificationIcons = current.activeNotificationIcons,
                isControllerConnected = false
            )
        }
    }

    fun onMetadataChanged(metadata: MediaMetadata?) {
        applySnapshot(
            metadata = metadata,
            state = activeHandle?.currentPlaybackState,
            controllerConnected = activeHandle != null
        )
    }

    fun onPlaybackStateChanged(state: PlaybackState?) {
        applySnapshot(
            metadata = activeHandle?.currentMetadata,
            state = state,
            controllerConnected = activeHandle != null
        )
    }

    fun updateNotificationIcons(icons: List<NotificationIconModel>) {
        _playbackState.update { it.copy(activeNotificationIcons = icons) }
    }

    private fun applySnapshot(
        metadata: MediaMetadata?,
        state: PlaybackState?,
        controllerConnected: Boolean
    ) {
        val pkg = if (controllerConnected) activeHandle?.packageName.orEmpty() else ""
        val playerName = if (controllerConnected) {
            SupportedMusicApps.displayNameFor(pkg) ?: "Music"
        } else {
            ""
        }

        val title = firstNonBlankMetadata(
            metadata,
            MediaMetadata.METADATA_KEY_TITLE,
            MediaMetadata.METADATA_KEY_DISPLAY_TITLE
        )

        val artist = firstNonBlankMetadata(
            metadata,
            MediaMetadata.METADATA_KEY_ARTIST,
            MediaMetadata.METADATA_KEY_ALBUM_ARTIST,
            MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE
        )

        val durationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L
        val inlineArt = BitmapUtils.extractInlineAlbumArt(metadata)
        val artUri = BitmapUtils.extractAlbumArtUri(metadata)

        val isPlaying = state?.state == PlaybackState.STATE_PLAYING
        val positionMs = state?.position?.coerceAtLeast(0L) ?: 0L
        val updateTime = state?.lastPositionUpdateTime?.let {
            if (it > 0L) it else SystemClock.elapsedRealtime()
        } ?: SystemClock.elapsedRealtime()
        val speed = state?.playbackSpeed?.let { if (it > 0f) it else 1.0f } ?: 1.0f
        supportedActions = state?.actions ?: 0L

        val playbackError = if (state?.state == PlaybackState.STATE_ERROR) {
            state.errorMessage?.toString()?.takeIf { it.isNotBlank() } ?: "${playerName.ifBlank { "Music" }} playback error"
        } else {
            null
        }

        val previous = _playbackState.value
        val trackChanged = title != previous.trackTitle || artist != previous.artistName

        val resolvedArt = when {
            inlineArt != null -> {
                artworkFetchJob?.cancel()
                lastArtUriLoaded = null
                inlineArt
            }
            !artUri.isNullOrBlank() && artUri == lastArtUriLoaded && !trackChanged -> {
                previous.albumArt
            }
            else -> null
        }

        _playbackState.update { current ->
            current.copy(
                isSpotifyAvailable = permissionChecker.isAnyMusicAppInstalled() || controllerConnected,
                activePlayerName = playerName,
                activePackageName = pkg,
                isPlaying = isPlaying,
                trackTitle = title,
                artistName = artist,
                albumArt = resolvedArt,
                durationMs = durationMs,
                positionMs = if (durationMs > 0L) positionMs.coerceIn(0L, durationMs) else positionMs,
                lastPositionUpdateTime = updateTime,
                playbackSpeed = speed,
                playbackError = playbackError,
                isControllerConnected = controllerConnected
            )
        }

        if (inlineArt == null && !artUri.isNullOrBlank() && (artUri != lastArtUriLoaded || trackChanged)) {
            fetchUriArtwork(artUri, expectedTitle = title, expectedArtist = artist)
        } else if (inlineArt == null && artUri.isNullOrBlank()) {
            artworkFetchJob?.cancel()
            lastArtUriLoaded = null
        }
    }

    private fun firstNonBlankMetadata(metadata: MediaMetadata?, vararg keys: String): String {
        if (metadata == null) return ""
        for (key in keys) {
            val value = metadata.getString(key)?.trim()
            if (!value.isNullOrEmpty()) return value
        }
        return ""
    }

    private fun fetchUriArtwork(uriString: String, expectedTitle: String, expectedArtist: String) {
        artworkFetchJob?.cancel()
        lastArtUriLoaded = uriString
        artworkFetchJob = appScope.launch {
            val bitmap = BitmapUtils.loadBitmapFromUri(context, imageLoader, uriString)
            if (bitmap != null) {
                _playbackState.update { current ->
                    if (current.trackTitle == expectedTitle && current.artistName == expectedArtist) {
                        current.copy(albumArt = bitmap)
                    } else {
                        current
                    }
                }
            }
        }
    }

    override fun play() {
        executeControl(PlaybackState.ACTION_PLAY, "Play") { it.play() }
    }

    override fun pause() {
        executeControl(PlaybackState.ACTION_PAUSE, "Pause") { it.pause() }
    }

    override fun togglePlayPause() {
        if (_playbackState.value.isPlaying) {
            pause()
        } else {
            play()
        }
    }

    override fun skipToNext() {
        executeControl(PlaybackState.ACTION_SKIP_TO_NEXT, "Skip next") { it.skipToNext() }
    }

    override fun skipToPrevious() {
        executeControl(PlaybackState.ACTION_SKIP_TO_PREVIOUS, "Skip previous") {
            it.skipToPrevious()
        }
    }

    override fun seekTo(positionMs: Long) {
        val duration = _playbackState.value.durationMs
        val clamped = if (duration > 0L) {
            positionMs.coerceIn(0L, duration)
        } else {
            positionMs.coerceAtLeast(0L)
        }
        executeControl(PlaybackState.ACTION_SEEK_TO, "Seek") { it.seekTo(clamped) }
    }

    private inline fun executeControl(
        requiredAction: Long,
        operationName: String,
        command: (MediaControllerHandle) -> Unit
    ) {
        val handle = activeHandle
        if (handle == null) {
            AppLogger.w(TAG, "$operationName ignored: MediaController unavailable")
            _playbackState.update { it.copy(playbackError = "No active music player connected") }
            return
        }
        val actions = supportedActions
        val playPauseAlias = requiredAction == PlaybackState.ACTION_PLAY ||
            requiredAction == PlaybackState.ACTION_PAUSE
        val isSupported = actions == 0L ||
            (actions and requiredAction) != 0L ||
            (playPauseAlias && (actions and PlaybackState.ACTION_PLAY_PAUSE) != 0L)

        if (!isSupported) {
            AppLogger.w(TAG, "$operationName not supported by current media session")
            _playbackState.update {
                it.copy(playbackError = "$operationName is unavailable for this item")
            }
            return
        }

        try {
            command(handle)
            _playbackState.update { it.copy(playbackError = null) }
        } catch (e: Exception) {
            AppLogger.e(TAG, "Transport command failed: $operationName", e)
            _playbackState.update {
                it.copy(playbackError = "Playback control failed: ${e.message ?: operationName}")
            }
        }
    }

    companion object {
        private const val TAG = "MediaStateRepo"
    }
}
