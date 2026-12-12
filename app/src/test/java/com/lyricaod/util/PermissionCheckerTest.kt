package com.lyricaod.util

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageInfo
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.lyricaod.domain.model.SupportedMusicApps
import com.lyricaod.domain.usecase.TrackKeyNormalizer
import com.lyricaod.service.SpotifyNotificationListener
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
class PermissionCheckerTest {

    private lateinit var context: Application
    private lateinit var permissionChecker: PermissionChecker

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        permissionChecker = PermissionChecker(context)
    }

    @Test
    fun `detects spotify youtube music and apple music installations`() {
        assertFalse(permissionChecker.isSpotifyInstalled())
        assertFalse(permissionChecker.isAnyMusicAppInstalled())

        val shadowPm = Shadows.shadowOf(context.packageManager)
        shadowPm.installPackage(PackageInfo().apply { packageName = PermissionChecker.SPOTIFY_PACKAGE })
        assertTrue(permissionChecker.isSpotifyInstalled())

        shadowPm.installPackage(PackageInfo().apply { packageName = SupportedMusicApps.YOUTUBE_MUSIC_PACKAGE })
        shadowPm.installPackage(PackageInfo().apply { packageName = SupportedMusicApps.YOUTUBE_MUSIC_MORPHE_PACKAGE })
        shadowPm.installPackage(PackageInfo().apply { packageName = SupportedMusicApps.APPLE_MUSIC_PACKAGE })

        assertTrue(permissionChecker.isAnyMusicAppInstalled())
        assertEquals(
            listOf("Spotify", "YouTube Music", "Apple Music"),
            permissionChecker.installedMusicApps()
        )
    }

    @Test
    fun `normalizes youtube music topic and video suffix metadata cleanly`() {
        assertEquals(
            "The Weeknd",
            TrackKeyNormalizer.cleanForSearch("The Weeknd - Topic")
        )
        assertEquals(
            "Blinding Lights",
            TrackKeyNormalizer.cleanForSearch("Blinding Lights (Official Audio)")
        )
    }

    @Test
    fun `detects notification access from secure settings and runtime post notification permission`() {
        assertFalse(permissionChecker.hasNotificationAccess())

        val component = ComponentName(context, SpotifyNotificationListener::class.java)
        Settings.Secure.putString(
            context.contentResolver,
            "enabled_notification_listeners",
            component.flattenToString()
        )
        assertTrue(permissionChecker.hasNotificationAccess())

        Shadows.shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(permissionChecker.hasPostNotificationsPermission())

        Shadows.shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertTrue(permissionChecker.hasPostNotificationsPermission())
    }

    @Test
    fun `creates notification listener settings intent targeting our component`() {
        val intent = permissionChecker.createNotificationListenerSettingsIntent()
        assertEquals(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, intent.action)
    }
}
