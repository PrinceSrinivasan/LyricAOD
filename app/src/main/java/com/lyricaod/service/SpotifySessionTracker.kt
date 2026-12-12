package com.lyricaod.service

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import com.lyricaod.data.repository.AndroidMediaControllerHandle
import com.lyricaod.data.repository.MediaStateRepositoryImpl
import com.lyricaod.domain.model.SupportedMusicApps
import com.lyricaod.util.AppLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates MediaSessionManager active-session discovery and binds a MediaController.Callback
 * to Spotify's active MediaSession.
 */
@Singleton
class SpotifySessionTracker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaStateRepository: MediaStateRepositoryImpl
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listenerComponent = ComponentName(context, SpotifyNotificationListener::class.java)

    private var mediaSessionManager: MediaSessionManager? = null
    private var activeController: MediaController? = null
    private var activeToken: MediaSession.Token? = null
    private var isTracking = false

    private val activeSessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        onSessionsUpdated(controllers.orEmpty())
    }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            mediaStateRepository.onPlaybackStateChanged(state)
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            mediaStateRepository.onMetadataChanged(metadata)
        }

        override fun onSessionDestroyed() {
            AppLogger.i(TAG, "Spotify MediaSession destroyed")
            clearActiveController()
            refreshActiveSessions()
        }
    }

    fun startTracking() {
        if (isTracking) {
            refreshActiveSessions()
            return
        }
        val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        if (manager == null) {
            AppLogger.w(TAG, "MediaSessionManager unavailable")
            return
        }
        mediaSessionManager = manager
        try {
            manager.addOnActiveSessionsChangedListener(
                activeSessionsListener,
                listenerComponent,
                mainHandler
            )
            isTracking = true
            mediaStateRepository.setMonitoringActive(true)
            refreshActiveSessions()
        } catch (se: SecurityException) {
            AppLogger.w(TAG, "Missing notification listener permission for MediaSessionManager", se)
            stopTracking()
        } catch (e: Exception) {
            AppLogger.e(TAG, "Failed registering MediaSessionManager listener", e)
            stopTracking()
        }
    }

    fun stopTracking() {
        if (isTracking) {
            try {
                mediaSessionManager?.removeOnActiveSessionsChangedListener(activeSessionsListener)
            } catch (e: Exception) {
                AppLogger.w(TAG, "Error removing active sessions listener", e)
            }
        }
        isTracking = false
        clearActiveController()
        mediaStateRepository.setMonitoringActive(false)
    }

    fun refreshActiveSessions() {
        if (!isTracking) return
        val manager = mediaSessionManager ?: return
        try {
            val controllers = manager.getActiveSessions(listenerComponent)
            onSessionsUpdated(controllers)
        } catch (se: SecurityException) {
            AppLogger.w(TAG, "Notification access revoked while querying active sessions", se)
            stopTracking()
        } catch (e: Exception) {
            AppLogger.w(TAG, "Failed querying active sessions", e)
        }
    }

    fun onSpotifyNotificationToken(token: MediaSession.Token?) {
        if (!isTracking || token == null) return
        if (activeController != null && activeToken == token) return
        try {
            val controller = MediaController(context, token)
            if (SupportedMusicApps.isSupported(controller.packageName)) {
                val currentIsPlaying = isActivelyPlaying(activeController)
                val incomingIsPlaying = isActivelyPlaying(controller)
                if (activeController == null || incomingIsPlaying || !currentIsPlaying) {
                    bindController(controller)
                }
            }
        } catch (e: Exception) {
            AppLogger.w(TAG, "Failed attaching MediaController from notification token", e)
        }
    }

    internal fun onSessionsUpdated(controllers: List<MediaController>) {
        if (!isTracking) return
        val supportedControllers = controllers.filter {
            SupportedMusicApps.isSupported(it.packageName)
        }
        val preferred = supportedControllers.firstOrNull { isActivelyPlaying(it) }
            ?: supportedControllers.firstOrNull { it.sessionToken == activeToken }
            ?: supportedControllers.firstOrNull()

        if (preferred == null) {
            if (activeController != null) {
                AppLogger.i(TAG, "No active supported music MediaSession found; detaching controller")
            }
            clearActiveController()
            return
        }

        if (activeController?.sessionToken == preferred.sessionToken) {
            mediaStateRepository.onMetadataChanged(preferred.metadata)
            mediaStateRepository.onPlaybackStateChanged(preferred.playbackState)
            return
        }

        bindController(preferred)
    }

    private fun isActivelyPlaying(controller: MediaController?): Boolean {
        val state = controller?.playbackState?.state ?: return false
        return state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
    }

    private fun bindController(controller: MediaController) {
        clearActiveController(notifyRepository = false)
        activeController = controller
        activeToken = controller.sessionToken
        controller.registerCallback(controllerCallback, mainHandler)
        val appName = SupportedMusicApps.displayNameFor(controller.packageName) ?: controller.packageName
        AppLogger.i(TAG, "Connected to $appName MediaController")
        mediaStateRepository.attachController(AndroidMediaControllerHandle(controller))
    }

    private fun clearActiveController(notifyRepository: Boolean = true) {
        val current = activeController
        if (current != null) {
            try {
                current.unregisterCallback(controllerCallback)
            } catch (e: Exception) {
                AppLogger.w(TAG, "Failed unregistering MediaController callback", e)
            }
        }
        activeController = null
        activeToken = null
        if (notifyRepository) {
            mediaStateRepository.detachController()
        }
    }

    companion object {
        private const val TAG = "SpotifySessionTracker"
    }
}
