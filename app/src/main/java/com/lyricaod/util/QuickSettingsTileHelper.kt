package com.lyricaod.util

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import androidx.core.content.ContextCompat
import com.lyricaod.R
import com.lyricaod.service.LyricAodTileService

object QuickSettingsTileHelper {

    fun requestAddTile(context: Context, onResultMessage: (String) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            onResultMessage("Swipe down twice, tap Edit, and drag LyricAOD into Control Center.")
            return
        }

        val statusBarManager = context.getSystemService(StatusBarManager::class.java)
        if (statusBarManager == null) {
            onResultMessage("Add LyricAOD from your Control Center edit menu.")
            return
        }

        try {
            statusBarManager.requestAddTileService(
                ComponentName(context, LyricAodTileService::class.java),
                context.getString(R.string.qs_tile_label),
                Icon.createWithResource(context, R.drawable.ic_tile_lyrics),
                ContextCompat.getMainExecutor(context)
            ) { resultCode ->
                val message = when (resultCode) {
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                        "LyricAOD added to Control Center"
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                        "LyricAOD tile is already in Control Center"
                    else ->
                        "Tile not added; you can add LyricAOD anytime from Control Center edit."
                }
                onResultMessage(message)
            }
        } catch (e: Exception) {
            AppLogger.w("QSTileHelper", "requestAddTileService failed", e)
            onResultMessage("Add LyricAOD from your Control Center edit menu.")
        }
    }
}
