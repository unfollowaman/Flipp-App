package com.example.ocr

import android.content.Context
import android.graphics.Bitmap
import com.example.AppLogger
import java.io.File
import kotlinx.coroutines.CancellationException

/**
 * Production offline [ConfigurableOfflineOcrEngine] backed by Tesseract 5.5 + bundled `tessdata_fast`
 * models.
 *
 * Concurrency & memory discipline:
 * - Serializes native Tesseract initialization and page recognition behind [engineLock] so
 *   only one native LSTM heap is active at a time on 3–4 GB RAM devices.
 * - Unpacks bundled `.traineddata` assets atomically on first use with zero internet calls.
 * - Supports cooperative cancellation via [stopCurrentRecognition].
 */
class TesseractOfflineOcrEngine internal constructor(
    context: Context,
    private val driverFactory: TesseractDriverFactory = TesseractDriverFactory { AndroidTesseractDriver() },
    private val runtimeSupportedOverride: Boolean? = null
) : ConfigurableOfflineOcrEngine {

    private val appContext: Context = context.applicationContext
    private val engineLock = Any()

    @Volatile
    private var activeDriver: TesseractDriver? = null
    private var initializedLang: String? = null
    private var initializedPsm: OcrPageSegMode? = null
    private var cachedDataPath: File? = null

    override val engineId: String = "tesseract_offline_5_5"
    override val displayName: String = "Tesseract Offline OCR (English)"

    override val supportedLanguageCodes: Set<String> =
        OcrLanguageCatalog.bundledLanguages.mapTo(linkedSetOf()) { it.code }

    override val isAvailable: Boolean
        get() {
            val bundledPresent = OcrLanguageCatalog.isAssetPresent(appContext, OcrLanguageCatalog.ENGLISH)
            val runtimeOk = runtimeSupportedOverride ?: AndroidTesseractDriver.isNativeRuntimeSupported()
            return bundledPresent && runtimeOk
        }

    override fun recognizePage(
        pageNumber: Int,
        pageBitmap: Bitmap,
        pageWidthPt: Float,
        pageHeightPt: Float
    ): OcrPageResult = recognizePage(
        pageNumber = pageNumber,
        pageBitmap = pageBitmap,
        pageWidthPt = pageWidthPt,
        pageHeightPt = pageHeightPt,
        config = OcrConfig(),
        onProgressPercent = {}
    )

    override fun recognizePage(
        pageNumber: Int,
        pageBitmap: Bitmap,
        pageWidthPt: Float,
        pageHeightPt: Float,
        config: OcrConfig,
        onProgressPercent: (Int) -> Unit
    ): OcrPageResult {
        if (Thread.currentThread().isInterrupted) {
            throw CancellationException("OCR cancelled before starting page $pageNumber")
        }

        val validatedSpecs = OcrLanguageCatalog.validateRequestedLanguages(config.language)
        val normalizedLangSpec = validatedSpecs.joinToString("+") { it.code }

        if (runtimeSupportedOverride == false) {
            throw OcrException.ModelUnavailableException(
                "Offline OCR engine is unavailable on this runtime."
            )
        }

        val prepared = OcrImagePreprocessor.prepareBitmapForOcr(pageBitmap, config)
        try {
            if (prepared.isLikelyBlank) {
                onProgressPercent(100)
                return OcrPageResult(
                    pageNumber = pageNumber,
                    blocks = emptyList(),
                    averageConfidence = 1f,
                    engineName = displayName
                )
            }

            synchronized(engineLock) {
                if (Thread.currentThread().isInterrupted) {
                    throw CancellationException("OCR cancelled on page $pageNumber")
                }

                val dataDir = cachedDataPath ?: TessDataAssetInstaller.ensureLanguagesInstalled(
                    context = appContext,
                    languages = validatedSpecs
                ).also { cachedDataPath = it }

                val driver = ensureInitializedDriver(
                    dataDir = dataDir,
                    language = normalizedLangSpec,
                    pageSegMode = config.pageSegMode
                )

                val result = driver.recognize(
                    pageNumber = pageNumber,
                    bitmap = prepared.bitmap,
                    pageWidthPt = pageWidthPt,
                    pageHeightPt = pageHeightPt,
                    onProgressPercent = onProgressPercent
                )

                if (Thread.currentThread().isInterrupted) {
                    throw CancellationException("OCR cancelled on page $pageNumber")
                }
                return result
            }
        } finally {
            if (prepared.ownsBitmap && !prepared.bitmap.isRecycled) {
                prepared.bitmap.recycle()
            }
        }
    }

    override fun stopCurrentRecognition() {
        runCatching { activeDriver?.stop() }
    }

    fun release() {
        synchronized(engineLock) {
            runCatching { activeDriver?.close() }
            activeDriver = null
            initializedLang = null
            initializedPsm = null
        }
    }

    private fun ensureInitializedDriver(
        dataDir: File,
        language: String,
        pageSegMode: OcrPageSegMode
    ): TesseractDriver {
        val current = activeDriver
        if (current != null && initializedLang == language && initializedPsm == pageSegMode) {
            return current
        }
        runCatching { current?.close() }
        activeDriver = null
        initializedLang = null
        initializedPsm = null

        val fresh = driverFactory.create()
        val ok = try {
            fresh.initialize(dataDir.absolutePath, language, pageSegMode)
        } catch (t: Throwable) {
            runCatching { fresh.close() }
            if (t is OcrException) throw t
            AppLogger.e("TesseractOfflineOcrEngine", "Failed initializing Tesseract driver", t)
            throw OcrException.ModelUnavailableException("Failed to initialize offline OCR model.", t)
        }
        if (!ok) {
            runCatching { fresh.close() }
            throw OcrException.ModelUnavailableException(
                "Offline OCR failed to load bundled language data for '$language'."
            )
        }
        activeDriver = fresh
        initializedLang = language
        initializedPsm = pageSegMode
        return fresh
    }
}
