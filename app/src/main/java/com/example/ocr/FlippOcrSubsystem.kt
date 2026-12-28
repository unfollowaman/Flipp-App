package com.example.ocr

import android.content.Context
import com.example.AppLogger

/**
 * Coordinates lifecycle initialization for Flipp's shared offline OCR subsystem.
 */
object FlippOcrSubsystem {

    private val initLock = Any()

    @Volatile
    private var defaultEngine: TesseractOfflineOcrEngine? = null

    /**
     * Initializes the shared bundled offline OCR engine (if the bundled `.traineddata` assets and
     * Android native runtime are present) and registers it with [OfflineOcrRegistry].
     */
    fun initialize(context: Context): OfflineOcrEngine {
        synchronized(initLock) {
            val existing = defaultEngine
            if (existing != null && existing.isAvailable) {
                OfflineOcrRegistry.register(existing)
                return existing
            }
            val candidate = TesseractOfflineOcrEngine(context.applicationContext)
            defaultEngine = candidate
            return if (candidate.isAvailable) {
                OfflineOcrRegistry.register(candidate)
                candidate
            } else {
                AppLogger.w("FlippOcrSubsystem", "Tesseract native runtime unavailable in current environment")
                OfflineOcrRegistry.get()
            }
        }
    }

    internal fun initializeIfBundled(context: Context): OfflineOcrEngine? {
        return synchronized(initLock) {
            val existing = defaultEngine
            if (existing != null && existing.isAvailable) {
                OfflineOcrRegistry.register(existing)
                return existing
            }
            val candidate = TesseractOfflineOcrEngine(context.applicationContext)
            if (candidate.isAvailable) {
                defaultEngine = candidate
                OfflineOcrRegistry.register(candidate)
                candidate
            } else {
                null
            }
        }
    }
}
