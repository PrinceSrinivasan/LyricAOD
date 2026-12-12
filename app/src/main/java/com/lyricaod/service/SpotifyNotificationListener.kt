package com.lyricaod.service

import android.app.Notification
import android.media.session.MediaSession
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.lyricaod.data.repository.MediaStateRepositoryImpl
import com.lyricaod.di.ApplicationScope
import com.lyricaod.domain.model.NotificationIconModel
import com.lyricaod.domain.model.SupportedMusicApps
import com.lyricaod.domain.repository.SettingsRepository
import com.lyricaod.util.AppLogger
import com.lyricaod.util.BitmapUtils
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * System-bound NotificationListenerService that links Spotify media notifications
 * with MediaSessionManager and exposes UI-safe status-bar notification icons.
 */
@AndroidEntryPoint
class SpotifyNotificationListener : NotificationListenerService() {

    @Inject
    lateinit var mediaStateRepository: MediaStateRepositoryImpl

    @Inject
    lateinit var sessionTracker: SpotifySessionTracker

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var presentationCoordinator: AodPresentationCoordinator

    @Inject
    @ApplicationScope
    lateinit var appScope: CoroutineScope

    private var settingsJob: Job? = null

    @Volatile
    private var isMasterEnabled = false

    @Volatile
    private var isConnected = false

    @Volatile
    private var lastNotificationIconKeys: List<String> = emptyList()

    override fun onListenerConnected() {
        super.onListenerConnected()
        AppLogger.i(TAG, "NotificationListener connected")
        isConnected = true
        mediaStateRepository.setListenerConnected(true)
        observeSettings()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        AppLogger.w(TAG, "NotificationListener disconnected")
        isConnected = false
        settingsJob?.cancel()
        settingsJob = null
        presentationCoordinator.stop()
        sessionTracker.stopTracking()
        lastNotificationIconKeys = emptyList()
        mediaStateRepository.updateNotificationIcons(emptyList())
        mediaStateRepository.setListenerConnected(false)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (!isConnected || !isMasterEnabled || sbn == null) return

        if (SupportedMusicApps.isSupported(sbn.packageName)) {
            val token = extractMediaSessionToken(sbn)
            if (token != null) {
                sessionTracker.onSpotifyNotificationToken(token)
            } else {
                sessionTracker.refreshActiveSessions()
            }
        }
        refreshActiveNotificationIcons()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        if (!isConnected || !isMasterEnabled || sbn == null) return

        if (SupportedMusicApps.isSupported(sbn.packageName)) {
            sessionTracker.refreshActiveSessions()
        }
        refreshActiveNotificationIcons()
    }

    override fun onDestroy() {
        settingsJob?.cancel()
        settingsJob = null
        presentationCoordinator.stop()
        sessionTracker.stopTracking()
        super.onDestroy()
    }

    private fun observeSettings() {
        settingsJob?.cancel()
        settingsJob = appScope.launch {
            settingsRepository.settingsFlow
                .map { it.isMasterEnabled }
                .distinctUntilChanged()
                .collect { enabled ->
                    isMasterEnabled = enabled
                    if (enabled && isConnected) {
                        sessionTracker.startTracking()
                        presentationCoordinator.start()
                        refreshActiveNotificationIcons()
                    } else {
                        presentationCoordinator.stop()
                        sessionTracker.stopTracking()
                        lastNotificationIconKeys = emptyList()
                        mediaStateRepository.updateNotificationIcons(emptyList())
                    }
                }
        }
    }

    private fun extractMediaSessionToken(sbn: StatusBarNotification): MediaSession.Token? {
        val extras = sbn.notification?.extras ?: return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras.getParcelable(Notification.EXTRA_MEDIA_SESSION)
        }
    }

    private fun refreshActiveNotificationIcons() {
        val active = try {
            activeNotifications
        } catch (e: SecurityException) {
            AppLogger.w(TAG, "SecurityException reading activeNotifications", e)
            emptyArray()
        } catch (e: Exception) {
            AppLogger.w(TAG, "Failed reading activeNotifications", e)
            emptyArray()
        }

        val candidates = active
            .asSequence()
            .filter { sbn ->
                sbn.packageName != packageName &&
                    !SupportedMusicApps.isSupported(sbn.packageName) &&
                    (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0 &&
                    sbn.notification.category != Notification.CATEGORY_TRANSPORT
            }
            .distinctBy { it.packageName }
            .take(MAX_TRACKED_ICONS)
            .toList()

        val keys = candidates.map { "${it.key}:${it.notification.smallIcon?.hashCode() ?: 0}" }
        if (keys == lastNotificationIconKeys) {
            return
        }
        lastNotificationIconKeys = keys

        val models = candidates.mapNotNull { sbn ->
            val bitmap = BitmapUtils.iconToBitmap(this, sbn.notification.smallIcon)
                ?: return@mapNotNull null
            NotificationIconModel(
                key = sbn.key,
                packageName = sbn.packageName,
                iconBitmap = bitmap
            )
        }

        mediaStateRepository.updateNotificationIcons(models)
    }

    companion object {
        private const val TAG = "SpotifyListener"
        private const val MAX_TRACKED_ICONS = 8
    }
}
