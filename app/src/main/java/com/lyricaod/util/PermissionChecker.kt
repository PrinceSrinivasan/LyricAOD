package com.lyricaod.util

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.lyricaod.domain.model.PermissionState
import com.lyricaod.domain.model.SupportedMusicApps
import com.lyricaod.service.SpotifyNotificationListener
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PermissionChecker @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        const val SPOTIFY_PACKAGE = SupportedMusicApps.SPOTIFY_PACKAGE
    }

    fun getPermissionState(isListenerConnected: Boolean): PermissionState {
        val installed = installedMusicApps()
        return PermissionState(
            isSpotifyInstalled = isSpotifyInstalled() || installed.isNotEmpty(),
            installedMusicApps = installed,
            hasNotificationAccess = hasNotificationAccess(),
            hasOverlayPermission = hasOverlayPermission(),
            hasPostNotificationsPermission = hasPostNotificationsPermission(),
            isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations(),
            isNotificationListenerConnected = isListenerConnected,
            isPostNotificationsRequired = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        )
    }

    fun hasOverlayPermission(): Boolean = Settings.canDrawOverlays(context)

    fun installedMusicApps(): List<String> = SupportedMusicApps.ALL
        .filter { isPackageInstalled(it.packageName) }
        .map { it.displayName }
        .distinct()

    fun isAnyMusicAppInstalled(): Boolean =
        SupportedMusicApps.ALL.any { isPackageInstalled(it.packageName) }

    fun isSpotifyInstalled(): Boolean = isPackageInstalled(SPOTIFY_PACKAGE)

    fun isPackageInstalled(packageName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (e: Exception) {
            AppLogger.w("PermissionChecker", "Failed checking package $packageName", e)
            false
        }
    }

    fun hasNotificationAccess(): Boolean {
        val enabledPackages = NotificationManagerCompat.getEnabledListenerPackages(context)
        if (enabledPackages.contains(context.packageName)) {
            return true
        }
        val flat = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        val listenerComponent = ComponentName(context, SpotifyNotificationListener::class.java)
        return flat.split(":").any { entry ->
            ComponentName.unflattenFromString(entry) == listenerComponent
        }
    }

    fun hasPostNotificationsPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return true
        }
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isIgnoringBatteryOptimizations(): Boolean {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return false
        return powerManager.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun createNotificationListenerSettingsIntent(): Intent {
        val component = ComponentName(context, SpotifyNotificationListener::class.java)
        val detailIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).apply {
                putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    component.flattenToString()
                )
            }
        } else {
            null
        }
        val fallbackIntent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        return if (detailIntent != null && detailIntent.resolveActivity(context.packageManager) != null) {
            detailIntent
        } else {
            fallbackIntent
        }
    }

    fun createBatteryOptimizationIntent(): Intent {
        val directIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = "package:${context.packageName}".toUri()
        }
        return if (directIntent.resolveActivity(context.packageManager) != null) {
            directIntent
        } else {
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        }
    }

    fun requestListenerRebindIfNeeded(isCurrentlyConnected: Boolean) {
        if (!isCurrentlyConnected && hasNotificationAccess()) {
            try {
                NotificationListenerService.requestRebind(
                    ComponentName(context, SpotifyNotificationListener::class.java)
                )
            } catch (e: Exception) {
                AppLogger.w("PermissionChecker", "Failed requesting listener rebind", e)
            }
        }
    }

    fun createAppNotificationSettingsIntent(): Intent {
        return Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
    }

    fun createAppDetailsSettingsIntent(): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = "package:${context.packageName}".toUri()
        }
    }

    fun createOverlaySettingsIntent(): Intent {
        val directIntent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            "package:${context.packageName}".toUri()
        )
        return if (directIntent.resolveActivity(context.packageManager) != null) {
            directIntent
        } else {
            createAppDetailsSettingsIntent()
        }
    }
}
