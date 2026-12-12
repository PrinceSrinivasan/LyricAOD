package com.lyricaod.util

import android.util.Log

/**
 * Lightweight structured logger wrapper that never crashes in local JVM unit tests
 * where android.util.Log methods may throw if unmocked.
 */
object AppLogger {
    private const val PREFIX = "LyricAOD"

    fun d(tag: String, message: String) {
        safeLog { Log.d("$PREFIX:$tag", message) }
    }

    fun i(tag: String, message: String) {
        safeLog { Log.i("$PREFIX:$tag", message) }
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        safeLog {
            if (throwable != null) {
                Log.w("$PREFIX:$tag", message, throwable)
            } else {
                Log.w("$PREFIX:$tag", message)
            }
        }
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        safeLog {
            if (throwable != null) {
                Log.e("$PREFIX:$tag", message, throwable)
            } else {
                Log.e("$PREFIX:$tag", message)
            }
        }
    }

    private inline fun safeLog(block: () -> Unit) {
        try {
            block()
        } catch (_: RuntimeException) {
            // Ignored during non-Android unit test execution.
        }
    }
}
