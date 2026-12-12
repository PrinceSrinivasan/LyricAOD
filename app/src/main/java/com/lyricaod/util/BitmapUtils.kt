package com.lyricaod.util

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.os.Build
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

object BitmapUtils {

    fun extractInlineAlbumArt(metadata: MediaMetadata?, maxSizePx: Int = 512): Bitmap? {
        if (metadata == null) return null
        val raw = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        return scaleAndCopy(raw, maxSizePx)
    }

    fun extractAlbumArtUri(metadata: MediaMetadata?): String? {
        if (metadata == null) return null
        return metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_ART_URI)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
    }

    fun scaleAndCopy(source: Bitmap?, maxSizePx: Int = 512): Bitmap? {
        if (source == null || source.isRecycled || source.width <= 0 || source.height <= 0) {
            return null
        }
        return try {
            val largest = max(source.width, source.height)
            if (largest <= maxSizePx) {
                source.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                val scale = maxSizePx.toFloat() / largest.toFloat()
                val targetW = (source.width * scale).roundToInt().coerceAtLeast(1)
                val targetH = (source.height * scale).roundToInt().coerceAtLeast(1)
                source.scale(targetW, targetH)
            }
        } catch (e: Exception) {
            AppLogger.w("BitmapUtils", "Failed scaling album art bitmap", e)
            null
        }
    }

    fun iconToBitmap(context: Context, icon: Icon?, sizePx: Int = 48): Bitmap? {
        if (icon == null) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && icon.type == Icon.TYPE_RESOURCE) {
            val resPackage = runCatching { icon.resPackage }.getOrNull()
            if (!resPackage.isNullOrBlank() && resPackage != context.packageName) {
                val visible = try {
                    context.packageManager.getApplicationInfo(resPackage, 0)
                    true
                } catch (_: PackageManager.NameNotFoundException) {
                    false
                }
                if (!visible) return null
            }
        }
        return try {
            val drawable = icon.loadDrawable(context) ?: return null
            val bitmap = createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, sizePx, sizePx)
            drawable.draw(canvas)
            bitmap
        } catch (e: Exception) {
            AppLogger.w("BitmapUtils", "Failed converting notification icon to Bitmap", e)
            null
        }
    }

    suspend fun loadBitmapFromUri(
        context: Context,
        imageLoader: ImageLoader,
        uriString: String?,
        maxSizePx: Int = 512
    ): Bitmap? {
        if (uriString.isNullOrBlank()) return null
        return withContext(Dispatchers.IO) {
            try {
                val request = ImageRequest.Builder(context)
                    .data(uriString)
                    .size(maxSizePx)
                    .allowHardware(false)
                    .build()
                val result = imageLoader.execute(request)
                if (result is SuccessResult) {
                    scaleAndCopy(result.image.toBitmap(), maxSizePx)
                } else {
                    null
                }
            } catch (e: Exception) {
                AppLogger.w("BitmapUtils", "Failed loading artwork URI: $uriString", e)
                null
            }
        }
    }
}
