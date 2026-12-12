package com.lyricaod.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.lyricaod.R
import com.lyricaod.domain.model.MediaPlaybackState
import com.lyricaod.presentation.aod.AodActivity
import com.lyricaod.util.AppLogger
import com.lyricaod.util.PermissionChecker
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Posts a permitted, user-visible interactive notification to open AodActivity when Spotify plays
 * and automatic lock-screen activity launch is blocked or disabled.
 * Intentionally does NOT use setFullScreenIntent or overlay windows to bypass Android restrictions.
 */
@Singleton
class AodFallbackNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val permissionChecker: PermissionChecker
) {
    private val notificationManager: NotificationManagerCompat =
        NotificationManagerCompat.from(context)

    fun showOrUpdate(playback: MediaPlaybackState): Boolean {
        if (!permissionChecker.hasPostNotificationsPermission()) {
            return false
        }
        ensureChannel()

        val launchIntent = AodActivity.createIntent(
            context = context,
            previewMode = false,
            lockScreenMode = false,
            allowTurnScreenOn = false
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE_OPEN_AOD,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = playback.trackTitle.ifBlank { "${playback.resolvedPlayerName} Active" }
        val artist = playback.artistName.ifBlank { "Tap to view synchronized lyrics" }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText("$artist • Tap to open LyricAOD")
            .setSubText("LyricAOD")
            .setOngoing(playback.isPlaying)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            .build()

        return try {
            notificationManager.notify(NOTIFICATION_ID, notification)
            true
        } catch (se: SecurityException) {
            AppLogger.w(TAG, "POST_NOTIFICATIONS permission denied while posting fallback", se)
            false
        } catch (e: Exception) {
            AppLogger.w(TAG, "Failed posting AOD fallback notification", e)
            false
        }
    }

    fun dismiss() {
        try {
            notificationManager.cancel(NOTIFICATION_ID)
        } catch (e: Exception) {
            AppLogger.w(TAG, "Failed dismissing AOD fallback notification", e)
        }
    }

    private fun ensureChannel() {
        val systemManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        if (systemManager.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            "AOD Quick-Launch",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Displays a lock-screen/shade shortcut to open LyricAOD when automatic launch is restricted."
            setShowBadge(false)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
        }
        systemManager.createNotificationChannel(channel)
    }

    companion object {
        private const val TAG = "AodFallbackNotifier"
        private const val CHANNEL_ID = "lyricaod_quick_launch"
        private const val NOTIFICATION_ID = 4102
        private const val REQUEST_CODE_OPEN_AOD = 4103
    }
}
