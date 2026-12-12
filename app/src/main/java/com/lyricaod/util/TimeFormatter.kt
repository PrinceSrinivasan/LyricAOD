package com.lyricaod.util

import java.util.Locale

object TimeFormatter {
    /**
     * Formats duration in milliseconds as m:ss (e.g., 0:00, 3:45).
     */
    fun formatElapsed(ms: Long): String {
        val safeSeconds = (ms.coerceAtLeast(0L)) / 1000L
        val minutes = safeSeconds / 60L
        val seconds = safeSeconds % 60L
        return String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}
