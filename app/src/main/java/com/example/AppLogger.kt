package com.example

import android.util.Log

/**
 * Lightweight logger abstraction for the application.
 *
 * Debug/info messages and full throwable stack traces are emitted only when [debugLoggingEnabled]
 * is true (`BuildConfig.DEBUG` by default) so release builds avoid leaking technical internals.
 */
object AppLogger {
    @Volatile
    internal var debugLoggingEnabled: Boolean = BuildConfig.DEBUG

    private const val RELEASE_ERROR_MARKER = "Operation error"
    private const val RELEASE_WARNING_MARKER = "Operation warning"

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        if (!debugLoggingEnabled) {
            Log.e(tag, RELEASE_ERROR_MARKER)
        } else if (throwable != null) {
            Log.e(tag, message, throwable)
        } else {
            Log.e(tag, message)
        }
    }

    fun d(tag: String, message: String) {
        if (debugLoggingEnabled) {
            Log.d(tag, message)
        }
    }

    fun i(tag: String, message: String) {
        if (debugLoggingEnabled) {
            Log.i(tag, message)
        }
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        if (!debugLoggingEnabled) {
            Log.w(tag, RELEASE_WARNING_MARKER)
        } else if (throwable != null) {
            Log.w(tag, message, throwable)
        } else {
            Log.w(tag, message)
        }
    }
}
