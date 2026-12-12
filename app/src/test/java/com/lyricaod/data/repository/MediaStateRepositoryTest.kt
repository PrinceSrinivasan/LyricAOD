package com.lyricaod.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.lyricaod.domain.model.SupportedMusicApps
import com.lyricaod.domain.usecase.PositionInterpolator
import com.lyricaod.util.PermissionChecker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MediaStateRepositoryTest {

    private lateinit var context: Context
    private lateinit var scope: CoroutineScope
    private lateinit var repository: MediaStateRepositoryImpl

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        repository = MediaStateRepositoryImpl(
            context = context,
            permissionChecker = PermissionChecker(context),
            imageLoader = ImageLoader(context),
            appScope = scope
        )
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun `attaching controller extracts metadata album art and playback state`() {
        val art = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, "Midnight City")
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "M83")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, 243_000L)
            .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art)
            .build()

        val state = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 30_000L, 1.0f, SystemClock.elapsedRealtime())
            .setActions(
                PlaybackState.ACTION_PLAY or
                    PlaybackState.ACTION_PAUSE or
                    PlaybackState.ACTION_SKIP_TO_NEXT or
                    PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                    PlaybackState.ACTION_SEEK_TO
            )
            .build()

        val fakeHandle = FakeMediaControllerHandle(
            currentMetadata = metadata,
            currentPlaybackState = state
        )

        repository.attachController(fakeHandle)
        val snapshot = repository.playbackState.value

        assertTrue(snapshot.isControllerConnected)
        assertTrue(snapshot.isPlaying)
        assertEquals("Midnight City", snapshot.trackTitle)
        assertEquals("M83", snapshot.artistName)
        assertEquals(243_000L, snapshot.durationMs)
        assertEquals(30_000L, snapshot.positionMs)
        assertNotNull(snapshot.albumArt)
        assertNull(snapshot.playbackError)
    }

    @Test
    fun `playback controls invoke underlying handle and clamp seek`() {
        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, "Track")
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "Artist")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, 120_000L)
            .build()

        val state = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 10_000L, 1.0f, SystemClock.elapsedRealtime())
            .setActions(
                PlaybackState.ACTION_PLAY or
                    PlaybackState.ACTION_PAUSE or
                    PlaybackState.ACTION_SKIP_TO_NEXT or
                    PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                    PlaybackState.ACTION_SEEK_TO
            )
            .build()

        val fakeHandle = FakeMediaControllerHandle(metadata, state)
        repository.attachController(fakeHandle)

        repository.togglePlayPause()
        assertEquals(1, fakeHandle.pauseCount)

        repository.play()
        assertEquals(1, fakeHandle.playCount)

        repository.skipToNext()
        assertEquals(1, fakeHandle.nextCount)

        repository.skipToPrevious()
        assertEquals(1, fakeHandle.previousCount)

        repository.seekTo(500_000L)
        assertEquals(120_000L, fakeHandle.lastSeekMs)

        repository.seekTo(-50L)
        assertEquals(0L, fakeHandle.lastSeekMs)
    }

    @Test
    fun `unsupported operation and disconnected controller fail gracefully without crashing`() {
        repository.play()
        assertEquals("No active music player connected", repository.playbackState.value.playbackError)

        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, "Ad")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, 30_000L)
            .build()
        val state = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 5_000L, 1.0f, SystemClock.elapsedRealtime())
            .setActions(PlaybackState.ACTION_PAUSE) // Seek and skip unsupported
            .build()

        val fakeHandle = FakeMediaControllerHandle(metadata, state)
        repository.attachController(fakeHandle)

        repository.skipToNext()
        assertEquals(0, fakeHandle.nextCount)
        assertTrue(repository.playbackState.value.playbackError?.contains("unavailable") == true)

        repository.detachController()
        assertFalse(repository.playbackState.value.isControllerConnected)
        assertFalse(repository.playbackState.value.isPlaying)
        assertEquals("", repository.playbackState.value.trackTitle)
    }

    @Test
    fun `seek updates interpolated position calculation immediately`() {
        val now = 50_000L
        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, "Song")
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "Band")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, 180_000L)
            .build()
        val initial = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 10_000L, 1.0f, now)
            .build()
        val fakeHandle = FakeMediaControllerHandle(metadata, initial)
        repository.attachController(fakeHandle)

        val afterSeek = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 92_000L, 2.0f, now)
            .build()
        fakeHandle.currentPlaybackState = afterSeek
        repository.onPlaybackStateChanged(afterSeek)

        val computed = PositionInterpolator.computeCurrentPositionMs(
            state = repository.playbackState.value,
            nowElapsedRealtimeMs = now + 1_500L
        )
        assertEquals(95_000L, computed)
    }

    @Test
    fun `identifies youtube music and apple music controllers cleanly`() {
        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, "Cruel Summer")
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "Taylor Swift")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, 178_000L)
            .build()
        val state = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 12_000L, 1.0f, SystemClock.elapsedRealtime())
            .build()

        repository.attachController(
            FakeMediaControllerHandle(
                currentMetadata = metadata,
                currentPlaybackState = state,
                packageName = SupportedMusicApps.YOUTUBE_MUSIC_PACKAGE
            )
        )
        assertEquals("YouTube Music", repository.playbackState.value.activePlayerName)
        assertEquals(SupportedMusicApps.YOUTUBE_MUSIC_PACKAGE, repository.playbackState.value.activePackageName)

        repository.attachController(
            FakeMediaControllerHandle(
                currentMetadata = metadata,
                currentPlaybackState = state,
                packageName = SupportedMusicApps.APPLE_MUSIC_PACKAGE
            )
        )
        assertEquals("Apple Music", repository.playbackState.value.activePlayerName)
        assertEquals(SupportedMusicApps.APPLE_MUSIC_PACKAGE, repository.playbackState.value.activePackageName)
    }

    private class FakeMediaControllerHandle(
        override var currentMetadata: MediaMetadata? = null,
        override var currentPlaybackState: PlaybackState? = null,
        override val packageName: String = PermissionChecker.SPOTIFY_PACKAGE
    ) : MediaControllerHandle {
        var playCount = 0
        var pauseCount = 0
        var nextCount = 0
        var previousCount = 0
        var lastSeekMs: Long? = null

        override fun play() {
            playCount++
        }

        override fun pause() {
            pauseCount++
        }

        override fun skipToNext() {
            nextCount++
        }

        override fun skipToPrevious() {
            previousCount++
        }

        override fun seekTo(positionMs: Long) {
            lastSeekMs = positionMs
        }
    }
}
