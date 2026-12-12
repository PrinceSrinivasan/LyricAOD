package com.lyricaod.presentation.aod

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AodActivityTest {

    @Test
    fun `preview mode launches cleanly and retains FLAG_KEEP_SCREEN_ON only while active`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val intent = AodActivity.createIntent(context, previewMode = true, lockScreenMode = false)

        val controller = Robolectric.buildActivity(AodActivity::class.java, intent)
        val activity = controller.create().start().resume().get()

        val flagsActive = activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        assertTrue(flagsActive != 0)
        assertFalse(activity.isFinishing)

        // Device unlock broadcast should NOT close Preview Mode
        context.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertFalse(activity.isFinishing)

        controller.pause()
        val flagsPaused = activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        assertTrue(flagsPaused == 0)

        controller.stop().destroy()
    }

    @Test
    fun `lock screen mode finishes automatically when device unlocks`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        Shadows.shadowOf(keyguard).setKeyguardLocked(true)

        val intent = AodActivity.createIntent(context, previewMode = false, lockScreenMode = true)
        val controller = Robolectric.buildActivity(AodActivity::class.java, intent)
        val activity = controller.create().start().resume().get()
        assertFalse(activity.isFinishing)

        Shadows.shadowOf(keyguard).setKeyguardLocked(false)
        context.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(activity.isFinishing)

        controller.pause().stop().destroy()
    }

    @Test
    fun `default vertical orientation mode requests portrait orientation on AodActivity`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val intent = AodActivity.createIntent(context, previewMode = true, lockScreenMode = false)

        val controller = Robolectric.buildActivity(AodActivity::class.java, intent)
        val activity = controller.create().start().resume().get()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, activity.requestedOrientation)

        controller.pause().stop().destroy()
    }
}
