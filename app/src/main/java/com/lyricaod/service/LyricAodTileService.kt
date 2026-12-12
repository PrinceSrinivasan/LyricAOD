package com.lyricaod.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.lyricaod.MainActivity
import com.lyricaod.R
import com.lyricaod.domain.repository.MediaStateRepository
import com.lyricaod.domain.repository.SettingsRepository
import com.lyricaod.presentation.aod.AodActivity
import com.lyricaod.util.AppLogger
import com.lyricaod.util.PermissionChecker
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Android Quick Settings (Control Center) tile to launch LyricAOD directly into live AOD
 * when supported music is playing, or enable monitoring & open the Dashboard.
 */
@AndroidEntryPoint
class LyricAodTileService : TileService() {

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var mediaStateRepository: MediaStateRepository

    @Inject
    lateinit var permissionChecker: PermissionChecker

    private var tileScope: CoroutineScope? = null
    private var stateJob: Job? = null

    @Volatile
    private var latestMasterEnabled = false

    override fun onStartListening() {
        super.onStartListening()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        tileScope = scope
        stateJob = scope.launch {
            combine(
                settingsRepository.settingsFlow,
                mediaStateRepository.playbackState
            ) { settings, playback ->
                settings.isMasterEnabled to playback
            }.collect { (enabled, playback) ->
                latestMasterEnabled = enabled
                renderTile(
                    isMasterEnabled = enabled,
                    trackTitle = playback.trackTitle,
                    playerName = playback.resolvedPlayerName,
                    hasTrack = playback.hasTrackMetadata
                )
            }
        }
    }

    override fun onStopListening() {
        stateJob?.cancel()
        stateJob = null
        tileScope?.cancel()
        tileScope = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope.launch {
            try {
                if (!permissionChecker.hasNotificationAccess()) {
                    openActivityAndCollapse(
                        Intent(this@LyricAodTileService, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                    )
                    return@launch
                }

                if (!latestMasterEnabled) {
                    settingsRepository.setMasterEnabled(true)
                    latestMasterEnabled = true
                }

                val playback = mediaStateRepository.playbackState.value
                val targetIntent = if (playback.hasTrackMetadata || playback.isPlaying) {
                    AodActivity.createIntent(
                        context = this@LyricAodTileService,
                        previewMode = false,
                        lockScreenMode = false,
                        allowTurnScreenOn = false
                    ).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                } else {
                    Intent(this@LyricAodTileService, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                }
                openActivityAndCollapse(targetIntent)
            } finally {
                scope.cancel()
            }
        }
    }

    private fun renderTile(
        isMasterEnabled: Boolean,
        trackTitle: String,
        playerName: String,
        hasTrack: Boolean
    ) {
        val tile = qsTile ?: return
        val hasAccess = permissionChecker.hasNotificationAccess()

        tile.state = when {
            !hasAccess -> Tile.STATE_INACTIVE
            isMasterEnabled || hasTrack -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.label = getString(R.string.qs_tile_label)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                !hasAccess -> "Setup needed"
                hasTrack -> trackTitle.ifBlank { playerName }
                isMasterEnabled -> "Ready • Tap to open"
                else -> "Tap to start"
            }
        }
        try {
            tile.updateTile()
        } catch (e: Exception) {
            AppLogger.w(TAG, "Failed updating Quick Settings tile", e)
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openActivityAndCollapse(intent: Intent) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pendingIntent = PendingIntent.getActivity(
                    this,
                    REQUEST_CODE_TILE_LAUNCH,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pendingIntent)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        } catch (e: Exception) {
            AppLogger.w(TAG, "Tile launch fallback to startActivity", e)
            runCatching { startActivity(intent) }
        }
    }

    companion object {
        private const val TAG = "LyricAodTile"
        private const val REQUEST_CODE_TILE_LAUNCH = 3102
    }
}
