package com.lyricaod.domain.usecase

import com.lyricaod.domain.model.LyricsLookupResult
import com.lyricaod.domain.model.LyricsSource
import com.lyricaod.domain.model.MediaPlaybackState
import com.lyricaod.domain.model.TrackQuery
import com.lyricaod.domain.repository.LyricsRepository
import com.lyricaod.domain.repository.MediaStateRepository
import com.lyricaod.util.NetworkMonitor
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LyricsSyncEngineTest {

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @After
    fun tearDown() {
        engineScope.cancel()
    }

    @Test
    fun `cancels outdated track fetch when track switches rapidly and updates sync on seek`() = runTest {
        val fakeMediaRepo = FakeMediaStateRepository()
        val firstTrackGate = CompletableDeferred<LyricsLookupResult>()
        val secondLyrics = LrcParser.parse("[00:10.00]Second Track First Line\n[00:20.00]Second Track Second Line", 60_000L)

        val fakeLyricsRepo = object : LyricsRepository {
            override suspend fun getLyrics(track: TrackQuery): LyricsLookupResult {
                return if (track.title == "Track One") {
                    firstTrackGate.await()
                } else {
                    LyricsLookupResult.Success(secondLyrics, "[00:10.00]Second Track First Line")
                }
            }

            override suspend fun clearCache() = Unit
        }

        val networkMonitor = NetworkMonitor(ApplicationProvider.getApplicationContext())
        val syncEngine = LyricsSyncEngine(fakeMediaRepo, fakeLyricsRepo, networkMonitor, engineScope)
        syncEngine.setAodVisible(true)

        // Start Track One (slow network)
        fakeMediaRepo.emit(
            MediaPlaybackState(
                isSpotifyAvailable = true,
                isControllerConnected = true,
                isPlaying = false,
                trackTitle = "Track One",
                artistName = "Artist A",
                durationMs = 120_000L,
                positionMs = 5_000L
            )
        )
        assertTrue(syncEngine.syncState.value.isLoading)

        // Rapidly switch to Track Two before Track One completes
        fakeMediaRepo.emit(
            MediaPlaybackState(
                isSpotifyAvailable = true,
                isControllerConnected = true,
                isPlaying = false,
                trackTitle = "Track Two",
                artistName = "Artist B",
                durationMs = 60_000L,
                positionMs = 12_000L
            )
        )

        assertFalse(syncEngine.syncState.value.isLoading)
        assertTrue(syncEngine.syncState.value.lyricsAvailable)
        assertEquals("Second Track First Line", syncEngine.syncState.value.currentLine?.text)

        // Even if Track One resolves late, it must not overwrite Track Two
        val firstLyrics = LrcParser.parse("[00:01.00]Stale First Track", 120_000L)
        firstTrackGate.complete(LyricsLookupResult.Success(firstLyrics, "[00:01.00]Stale First Track"))
        assertEquals("Second Track First Line", syncEngine.syncState.value.currentLine?.text)

        // Seeking while paused updates current line immediately
        fakeMediaRepo.emit(
            fakeMediaRepo.playbackState.value.copy(positionMs = 22_000L)
        )
        assertEquals("Second Track Second Line", syncEngine.syncState.value.currentLine?.text)
        assertEquals(LyricsSource.LRCLIB, syncEngine.syncState.value.source)

        syncEngine.setAodVisible(false)
    }

    private class FakeMediaStateRepository : MediaStateRepository {
        private val _state = MutableStateFlow(MediaPlaybackState())
        override val playbackState: StateFlow<MediaPlaybackState> = _state

        fun emit(state: MediaPlaybackState) {
            _state.value = state
        }

        override fun play() = Unit
        override fun pause() = Unit
        override fun togglePlayPause() = Unit
        override fun skipToNext() = Unit
        override fun skipToPrevious() = Unit
        override fun seekTo(positionMs: Long) = Unit
    }
}
