package com.lyricaod.presentation.aod

import androidx.compose.ui.text.font.FontWeight
import androidx.test.core.app.ApplicationProvider
import com.lyricaod.presentation.theme.LyricFonts
import com.lyricaod.domain.model.AodBackgroundMode
import com.lyricaod.domain.model.AodOrientationMode
import com.lyricaod.domain.model.AodPresentationMode
import com.lyricaod.domain.model.AppSettings
import com.lyricaod.domain.model.LyricFont
import com.lyricaod.domain.model.LyricsLookupResult
import com.lyricaod.domain.model.MediaPlaybackState
import com.lyricaod.domain.model.TrackQuery
import com.lyricaod.domain.repository.LyricsRepository
import com.lyricaod.domain.repository.MediaStateRepository
import com.lyricaod.domain.repository.SettingsRepository
import com.lyricaod.domain.usecase.LrcParser
import com.lyricaod.domain.usecase.LyricsSyncEngine
import com.lyricaod.util.NetworkMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AodViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var appScope: CoroutineScope

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        appScope = CoroutineScope(SupervisorJob() + testDispatcher)
    }

    @After
    fun tearDown() {
        appScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun `preview mode exposes sample word-synced state without Spotify and toggles play-pause locally`() = runTest(testDispatcher) {
        val settingsRepo = FakeSettingsRepo(AppSettings(pauseTimeoutSeconds = 5))
        val mediaRepo = FakeMediaRepo()
        val syncEngine = LyricsSyncEngine(
            mediaStateRepository = mediaRepo,
            lyricsRepository = EmptyLyricsRepo(),
            networkMonitor = NetworkMonitor(ApplicationProvider.getApplicationContext()),
            appScope = appScope
        )
        val vm = AodViewModel(settingsRepo, mediaRepo, syncEngine)
        val collectJob = launch { vm.uiState.collect {} }

        vm.setPreviewRequested(true)
        vm.onVisibilityChanged(true)
        runCurrent()

        val state = vm.uiState.value
        assertTrue(state.isSamplePreviewActive)
        assertTrue(state.playbackState.isPreviewMode)
        assertTrue(state.lyricsSyncState.isWordSynchronized)
        assertTrue(state.playbackState.isPlaying)

        vm.togglePlayPause()
        runCurrent()
        assertFalse(vm.uiState.value.playbackState.isPlaying)

        vm.onVisibilityChanged(false)
        collectJob.cancel()
    }

    @Test
    fun `pause timeout closes AOD after configured seconds unless resumed`() = runTest(testDispatcher) {
        val settingsRepo = FakeSettingsRepo(AppSettings(pauseTimeoutSeconds = 3))
        val mediaRepo = FakeMediaRepo()
        val sampleLyrics = LrcParser.parse("[00:01.00]Line one", 60_000L)
        val lyricsRepo = object : LyricsRepository {
            override suspend fun getLyrics(track: TrackQuery) =
                LyricsLookupResult.Success(sampleLyrics, "[00:01.00]Line one")
            override suspend fun clearCache() = Unit
        }
        val syncEngine = LyricsSyncEngine(
            mediaStateRepository = mediaRepo,
            lyricsRepository = lyricsRepo,
            networkMonitor = NetworkMonitor(ApplicationProvider.getApplicationContext()),
            appScope = appScope
        )
        val vm = AodViewModel(settingsRepo, mediaRepo, syncEngine)
        var closeCount = 0
        val closeJob = launch { vm.closeEvents.collect { closeCount++ } }
        val stateJob = launch { vm.uiState.collect {} }

        vm.setPreviewRequested(false)
        vm.onVisibilityChanged(true)

        // Start playing, then pause, then resume before timeout
        mediaRepo.state.value = MediaPlaybackState(
            isSpotifyAvailable = true,
            isControllerConnected = true,
            isPlaying = true,
            trackTitle = "Track",
            artistName = "Artist",
            durationMs = 60_000L
        )
        runCurrent()

        mediaRepo.state.value = mediaRepo.state.value.copy(isPlaying = false)
        runCurrent()
        advanceTimeBy(1_500L)
        runCurrent()
        assertEquals(0, closeCount)

        // Resume within timeout cancels close
        mediaRepo.state.value = mediaRepo.state.value.copy(isPlaying = true)
        runCurrent()
        advanceTimeBy(4_000L)
        runCurrent()
        assertEquals(0, closeCount)

        // Pause again and wait full 3 seconds -> closes
        mediaRepo.state.value = mediaRepo.state.value.copy(isPlaying = false)
        runCurrent()
        advanceTimeBy(3_500L)
        runCurrent()
        assertEquals(1, closeCount)

        vm.onVisibilityChanged(false)
        stateJob.cancel()
        closeJob.cancel()
    }

    @Test
    fun `default lyric settings expose 20 OFL bold fonts normal case and static gradient background`() {
        val defaults = AppSettings()
        assertEquals(LyricFont.INTER_MEDIUM, defaults.lyricFont)
        assertEquals(20, LyricFont.entries.size)
        assertFalse(defaults.lyricsUppercase)
        assertEquals(AodBackgroundMode.STATIC_GRADIENT, defaults.backgroundMode)
        assertEquals(3, AodBackgroundMode.entries.size)
        assertEquals(AodOrientationMode.VERTICAL, defaults.orientationMode)
        assertEquals(2, AodOrientationMode.entries.size)
        assertTrue(LyricFont.ARCHIVO_BLACK in LyricFont.entries)
        assertTrue(LyricFont.CAPRASIMO in LyricFont.entries)
        assertTrue(LyricFont.BODONI_MODA in LyricFont.entries)
        assertTrue(LyricFont.CORMORANT_GARAMOND in LyricFont.entries)
        assertTrue(LyricFont.PIRATA_ONE in LyricFont.entries)
        assertTrue(LyricFont.SPACE_GROTESK in LyricFont.entries)
        assertTrue(LyricFont.BRICOLAGE_GROTESQUE in LyricFont.entries)
        assertTrue(LyricFont.SYNE in LyricFont.entries)
        assertTrue(LyricFont.ANTON in LyricFont.entries)
        assertTrue(LyricFont.FRAUNCES in LyricFont.entries)
        LyricFont.entries.forEach { font ->
            val resolved = LyricFonts.resolve(font)
            assertEquals(FontWeight.ExtraBold, resolved.activeWeight)
            assertEquals(FontWeight.ExtraBold, resolved.adjacentWeight)
        }
    }

    @Test
    fun `adjustBrightnessByPercent steps by 2 and clamps to 1 through 100 percent`() = runTest(testDispatcher) {
        val settingsRepo = FakeSettingsRepo(AppSettings(aodBrightness = 0.25f))
        val mediaRepo = FakeMediaRepo()
        val syncEngine = LyricsSyncEngine(
            mediaStateRepository = mediaRepo,
            lyricsRepository = EmptyLyricsRepo(),
            networkMonitor = NetworkMonitor(ApplicationProvider.getApplicationContext()),
            appScope = appScope
        )
        val vm = AodViewModel(settingsRepo, mediaRepo, syncEngine)
        val job = launch { vm.uiState.collect {} }
        runCurrent()

        vm.adjustBrightnessByPercent(2)
        runCurrent()
        assertEquals(0.27f, settingsRepo.flow.value.aodBrightness, 0.0001f)

        vm.adjustBrightnessByPercent(-2)
        runCurrent()
        assertEquals(0.25f, settingsRepo.flow.value.aodBrightness, 0.0001f)

        settingsRepo.flow.value = settingsRepo.flow.value.copy(aodBrightness = 0.02f)
        runCurrent()
        vm.adjustBrightnessByPercent(-2)
        runCurrent()
        assertEquals(0.01f, settingsRepo.flow.value.aodBrightness, 0.0001f)

        job.cancel()
    }

    @Test
    fun `aod uiState updates orientationMode dynamically when settings change`() = runTest(testDispatcher) {
        val settingsRepo = FakeSettingsRepo(AppSettings(orientationMode = AodOrientationMode.VERTICAL))
        val mediaRepo = FakeMediaRepo()
        val syncEngine = LyricsSyncEngine(
            mediaStateRepository = mediaRepo,
            lyricsRepository = EmptyLyricsRepo(),
            networkMonitor = NetworkMonitor(ApplicationProvider.getApplicationContext()),
            appScope = appScope
        )
        val vm = AodViewModel(settingsRepo, mediaRepo, syncEngine)
        val job = launch { vm.uiState.collect {} }
        runCurrent()

        assertEquals(AodOrientationMode.VERTICAL, vm.uiState.value.settings.orientationMode)

        settingsRepo.setOrientationMode(AodOrientationMode.HORIZONTAL)
        runCurrent()
        assertEquals(AodOrientationMode.HORIZONTAL, vm.uiState.value.settings.orientationMode)

        job.cancel()
    }

    private class FakeSettingsRepo(initial: AppSettings) : SettingsRepository {
        val flow = MutableStateFlow(initial)
        override val settingsFlow: Flow<AppSettings> = flow
        override suspend fun setMasterEnabled(enabled: Boolean) = Unit
        override suspend fun setUse24HourClock(use24Hour: Boolean) = Unit
        override suspend fun setShowAlbumArt(show: Boolean) = Unit
        override suspend fun setShowNotificationIcons(show: Boolean) = Unit
        override suspend fun setLyricsFontSizeSp(sizeSp: Float) = Unit
        override suspend fun setAodBrightness(brightness: Float) {
            flow.value = flow.value.copy(aodBrightness = brightness.coerceIn(0.01f, 1.0f))
        }
        override suspend fun setPauseTimeoutSeconds(seconds: Int) = Unit
        override suspend fun setBurnInProtectionEnabled(enabled: Boolean) = Unit
        override suspend fun setBurnInShiftIntervalSeconds(seconds: Int) = Unit
        override suspend fun setPresentationMode(mode: AodPresentationMode) = Unit
        override suspend fun setLyricFont(font: LyricFont) {
            flow.value = flow.value.copy(lyricFont = font)
        }
        override suspend fun setLyricsUppercase(uppercase: Boolean) {
            flow.value = flow.value.copy(lyricsUppercase = uppercase)
        }
        override suspend fun setBackgroundMode(mode: AodBackgroundMode) {
            flow.value = flow.value.copy(backgroundMode = mode)
        }
        override suspend fun setOrientationMode(mode: AodOrientationMode) {
            flow.value = flow.value.copy(orientationMode = mode)
        }
    }

    private class FakeMediaRepo : MediaStateRepository {
        val state = MutableStateFlow(MediaPlaybackState())
        override val playbackState: StateFlow<MediaPlaybackState> = state
        override fun play() = Unit
        override fun pause() = Unit
        override fun togglePlayPause() = Unit
        override fun skipToNext() = Unit
        override fun skipToPrevious() = Unit
        override fun seekTo(positionMs: Long) = Unit
    }

    private class EmptyLyricsRepo : LyricsRepository {
        override suspend fun getLyrics(track: TrackQuery) = LyricsLookupResult.NotFound()
        override suspend fun clearCache() = Unit
    }
}
