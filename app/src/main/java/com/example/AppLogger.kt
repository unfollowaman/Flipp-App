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

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        if (debugLoggingEnabled && throwable != null) {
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
        if (debugLoggingEnabled && throwable != null) {
            Log.w(tag, message, throwable)
        } else if (debugLoggingEnabled) {
            Log.w(tag, message)
        } else {
            Log.w(tag, message)
        }
    }
}
