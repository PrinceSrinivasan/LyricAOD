package com.lyricaod.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.lyricaod.util.AppLogger

/**
 * Dynamically registered screen-state receiver.
 * Registered only when LyricAOD monitoring is active and unregistered cleanly when disabled.
 */
class ScreenStateReceiver(
    private val onScreenOff: () -> Unit,
    private val onScreenOn: () -> Unit,
    private val onUserPresent: () -> Unit
) : BroadcastReceiver() {

    private var isRegistered = false

    override fun onReceive(context: Context?, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_SCREEN_OFF -> {
                AppLogger.d(TAG, "ACTION_SCREEN_OFF received")
                onScreenOff()
            }
            Intent.ACTION_SCREEN_ON -> {
                AppLogger.d(TAG, "ACTION_SCREEN_ON received")
                onScreenOn()
            }
            Intent.ACTION_USER_PRESENT -> {
                AppLogger.d(TAG, "ACTION_USER_PRESENT received")
                onUserPresent()
            }
        }
    }

    fun register(context: Context) {
        if (isRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(
            context,
            this,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        isRegistered = true
        AppLogger.i(TAG, "Dynamic ScreenStateReceiver registered")
    }

    fun unregister(context: Context) {
        if (!isRegistered) return
        try {
            context.unregisterReceiver(this)
        } catch (_: IllegalArgumentException) {
            // Already unregistered.
        }
        isRegistered = false
        AppLogger.i(TAG, "Dynamic ScreenStateReceiver unregistered")
    }

    companion object {
        private const val TAG = "ScreenStateReceiver"
    }
}
