package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.res.Configuration

/**
 * Application entry point coordinating OS-level memory pressure signals with Flipp's bounded
 * PDF/thumbnail bitmap caches while keeping cold startup lightweight and 100% offline.
 */
class FlippApplication : Application(), ComponentCallbacks2 {

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        PdfBitmapCache.onTrimMemory(level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        PdfBitmapCache.clearAll()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
    }
}
