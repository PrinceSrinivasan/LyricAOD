package com.lyricaod.service

import android.Manifest
import android.app.Application
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.lyricaod.domain.model.AodBackgroundMode
import com.lyricaod.domain.model.AodOrientationMode
import com.lyricaod.domain.model.AodPresentationMode
import com.lyricaod.domain.model.AppSettings
import com.lyricaod.domain.model.LyricFont
import com.lyricaod.domain.model.MediaPlaybackState
import com.lyricaod.domain.repository.MediaStateRepository
import com.lyricaod.domain.repository.SettingsRepository
import com.lyricaod.util.PermissionChecker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ScreenStateAndPresentationTest {

    private lateinit var context: Application
    private lateinit var scope: CoroutineScope
    private lateinit var settingsRepo: FakeSettingsRepository
    private lateinit var mediaRepo: FakeMediaRepository
    private lateinit var coordinator: AodPresentationCoordinator

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        settingsRepo = FakeSettingsRepository()
        mediaRepo = FakeMediaRepository()
        val permissionChecker = PermissionChecker(context)
        coordinator = AodPresentationCoordinator(
            context = context,
            settingsRepository = settingsRepo,
            mediaStateRepository = mediaRepo,
            fallbackNotifier = AodFallbackNotifier(context, permissionChecker),
            permissionChecker = permissionChecker,
            overlayPresenter = NoOpAodOverlayPresenter,
            appScope = scope
        )
    }

    @After
    fun tearDown() {
        coordinator.stop()
        scope.cancel()
    }

    @Test
    fun `screen off records state and screen on with locked keyguard launches lock screen AOD`() {
        settingsRepo.settings.value = AppSettings(
            isMasterEnabled = true,
            presentationMode = AodPresentationMode.SMART_LOCK_SCREEN
        )
        mediaRepo.state.value = MediaPlaybackState(
            isSpotifyAvailable = true,
            isControllerConnected = true,
            isPlaying = true,
            trackTitle = "Starboy",
            artistName = "The Weeknd",
            durationMs = 230_000L
        )
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        Shadows.shadowOf(keyguard).setKeyguardLocked(true)

        coordinator.start()

        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(coordinator.isScreenOn.value)

        // Wait past SCREEN_OFF_LAUNCH_DELAY_MS (320ms) so screen-off auto-launch executes cleanly
        Thread.sleep(450L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(PresentationOutcome.LAUNCHED_ON_LOCK_SCREEN, coordinator.presentationOutcome.value)

        val startedOnOff = Shadows.shadowOf(context).nextStartedActivity
        assertTrue(startedOnOff != null)

        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(coordinator.isScreenOn.value)
        assertEquals(PresentationOutcome.LAUNCHED_ON_LOCK_SCREEN, coordinator.presentationOutcome.value)

        val startedOnWake = Shadows.shadowOf(context).nextStartedActivity
        assertTrue(startedOnWake != null)

        val notifManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertTrue(Shadows.shadowOf(notifManager).allNotifications.isNotEmpty())
    }

    @Test
    fun `stopping coordinator unregisters receiver and dismisses fallback notification`() {
        settingsRepo.settings.value = AppSettings(
            isMasterEnabled = true,
            presentationMode = AodPresentationMode.NOTIFICATION_SHORTCUT_ONLY
        )
        mediaRepo.state.value = MediaPlaybackState(
            isSpotifyAvailable = true,
            isControllerConnected = true,
            isPlaying = true,
            trackTitle = "Track",
            artistName = "Artist",
            durationMs = 100_000L
        )

        coordinator.start()
        assertEquals(PresentationOutcome.FALLBACK_NOTIFICATION_ACTIVE, coordinator.presentationOutcome.value)

        coordinator.stop()
        assertEquals(PresentationOutcome.IDLE, coordinator.presentationOutcome.value)
        val notifManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertTrue(Shadows.shadowOf(notifManager).allNotifications.isEmpty())
    }

    private class FakeSettingsRepository : SettingsRepository {
        val settings = MutableStateFlow(AppSettings())
        override val settingsFlow: Flow<AppSettings> = settings
        override suspend fun setMasterEnabled(enabled: Boolean) { settings.value = settings.value.copy(isMasterEnabled = enabled) }
        override suspend fun setUse24HourClock(use24Hour: Boolean) = Unit
        override suspend fun setShowAlbumArt(show: Boolean) = Unit
        override suspend fun setShowNotificationIcons(show: Boolean) = Unit
        override suspend fun setLyricsFontSizeSp(sizeSp: Float) = Unit
        override suspend fun setAodBrightness(brightness: Float) = Unit
        override suspend fun setPauseTimeoutSeconds(seconds: Int) = Unit
        override suspend fun setBurnInProtectionEnabled(enabled: Boolean) = Unit
        override suspend fun setBurnInShiftIntervalSeconds(seconds: Int) = Unit
        override suspend fun setPresentationMode(mode: AodPresentationMode) = Unit
        override suspend fun setLyricFont(font: LyricFont) = Unit
        override suspend fun setLyricsUppercase(uppercase: Boolean) = Unit
        override suspend fun setBackgroundMode(mode: AodBackgroundMode) = Unit
        override suspend fun setOrientationMode(mode: AodOrientationMode) = Unit
    }

    private class FakeMediaRepository : MediaStateRepository {
        val state = MutableStateFlow(MediaPlaybackState())
        override val playbackState: StateFlow<MediaPlaybackState> = state
        override fun play() = Unit
        override fun pause() = Unit
        override fun togglePlayPause() = Unit
        override fun skipToNext() = Unit
        override fun skipToPrevious() = Unit
        override fun seekTo(positionMs: Long) = Unit
    }
}
