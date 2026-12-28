package com.example.ocr

import android.graphics.Bitmap
import com.example.AppLogger
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/**
 * Low-level native OCR engine driver abstraction decoupled from [TessBaseAPI] JNI so
 * orchestration, language validation, cancellation, and multi-page pipelines are fully
 * unit-testable on JVM as well as backed by Tesseract 5.5 + Leptonica on Android devices.
 */
interface TesseractDriver : Closeable {
    val driverName: String

    fun initialize(dataPath: String, language: String, pageSegMode: OcrPageSegMode): Boolean

    fun recognize(
        pageNumber: Int,
        bitmap: Bitmap,
        pageWidthPt: Float,
        pageHeightPt: Float,
        onProgressPercent: (Int) -> Unit = {}
    ): OcrPageResult

    /**
     * Thread-safe cooperative cancellation signal for an in-flight recognition call.
     */
    fun stop()

    override fun close()
}

fun interface TesseractDriverFactory {
    fun create(): TesseractDriver
}

/**
 * Production Android JNI driver backed by `cz.adaptech.tesseract4android:tesseract4android:4.9.0`
 * (Tesseract OCR 5.5.0 LSTM + Leptonica 1.85.0). Operates 100% offline with zero network code.
 */
internal class AndroidTesseractDriver : TesseractDriver {

    override val driverName: String = "Tesseract 5.5 Offline OCR"

    private val lifecycleLock = Any()
    private val closed = AtomicBoolean(false)
    private var api: TessBaseAPI? = null

    @Volatile
    private var activeProgressCallback: ((Int) -> Unit)? = null

    override fun initialize(dataPath: String, language: String, pageSegMode: OcrPageSegMode): Boolean {
        synchronized(lifecycleLock) {
            if (closed.get()) return false
            return try {
                val instance = api ?: TessBaseAPI { progressValues ->
                    activeProgressCallback?.invoke(progressValues.percent.coerceIn(0, 100))
                }.also { api = it }

                val ok = instance.init(dataPath, language, TessBaseAPI.OEM_LSTM_ONLY)
                if (!ok) {
                    runCatching { instance.recycle() }
                    api = null
                    return false
                }
                instance.pageSegMode = mapPageSegMode(pageSegMode)
                // Suppress Tesseract debug disk logging for strict privacy hygiene.
                instance.setVariable("debug_file", "/dev/null")
                true
            } catch (e: UnsatisfiedLinkError) {
                throw OcrException.ModelUnavailableException(
                    "Native offline OCR library is unavailable on this runtime architecture.",
                    e
                )
            } catch (e: LinkageError) {
                throw OcrException.ModelUnavailableException(
                    "Unable to load native offline OCR library.",
                    e
                )
            }
        }
    }

    override fun recognize(
        pageNumber: Int,
        bitmap: Bitmap,
        pageWidthPt: Float,
        pageHeightPt: Float,
        onProgressPercent: (Int) -> Unit
    ): OcrPageResult {
        val instance = synchronized(lifecycleLock) {
            if (closed.get()) {
                throw OcrException.EngineExecutionException("OCR driver has already been closed.")
            }
            api ?: throw OcrException.ModelUnavailableException("OCR engine is not initialized.")
        }

        val imgW = bitmap.width.coerceAtLeast(1).toFloat()
        val imgH = bitmap.height.coerceAtLeast(1).toFloat()
        activeProgressCallback = onProgressPercent

        try {
            instance.setImage(bitmap)
            // Triggers native LSTM recognition and progress callbacks once.
            val rawUtf8Text = instance.utF8Text.orEmpty()
            val overallConf = (instance.meanConfidence().coerceIn(0, 100)) / 100f

            val blocks = extractBlocks(
                instance = instance,
                imgW = imgW,
                imgH = imgH,
                pageHeightPt = pageHeightPt,
                fallbackConf = overallConf,
                fallbackText = rawUtf8Text
            )

            val avgBlockConf = if (blocks.isNotEmpty()) {
                blocks.map { it.confidence }.average().toFloat().coerceIn(0f, 1f)
            } else {
                overallConf
            }

            return OcrPageResult(
                pageNumber = pageNumber,
                blocks = blocks,
                averageConfidence = avgBlockConf,
                engineName = driverName
            )
        } catch (t: Throwable) {
            if (t is OcrException) throw t
            AppLogger.e("AndroidTesseractDriver", "Native OCR recognition error on page $pageNumber", t)
            throw OcrException.EngineExecutionException("Offline OCR recognition failed on page $pageNumber.", t)
        } finally {
            activeProgressCallback = null
            synchronized(lifecycleLock) {
                if (!closed.get()) {
                    runCatching { api?.clear() }
                }
            }
        }
    }

    override fun stop() {
        // TessBaseAPI.stop() sets ETEXT_DESC::cancel atomically on native side;
        // guard against concurrent recycle() via lifecycleLock.
        synchronized(lifecycleLock) {
            if (!closed.get()) {
                runCatching { api?.stop() }
            }
        }
    }

    override fun close() {
        synchronized(lifecycleLock) {
            if (closed.compareAndSet(false, true)) {
                activeProgressCallback = null
                runCatching { api?.recycle() }
                api = null
            }
        }
    }

    private fun extractBlocks(
        instance: TessBaseAPI,
        imgW: Float,
        imgH: Float,
        pageHeightPt: Float,
        fallbackConf: Float,
        fallbackText: String
    ): List<OcrRecognizedBlock> {
        val iterator = runCatching { instance.resultIterator }.getOrNull()
        if (iterator != null) {
            try {
                iterator.begin()
                val groupedBlocks = mutableListOf<OcrRecognizedBlock>()
                val currentLines = mutableListOf<OcrRecognizedLine>()

                fun flushBlock() {
                    if (currentLines.isEmpty()) return
                    val minL = currentLines.minOf { it.bounds.left }
                    val minT = currentLines.minOf { it.bounds.top }
                    val maxR = currentLines.maxOf { it.bounds.right }
                    val maxB = currentLines.maxOf { it.bounds.bottom }
                    val blockConf = currentLines.map { it.confidence }.average().toFloat().coerceIn(0f, 1f)
                    groupedBlocks += OcrRecognizedBlock(
                        lines = currentLines.toList(),
                        bounds = OcrNormalizedBox(minL, minT, maxR, maxB),
                        confidence = blockConf
                    )
                    currentLines.clear()
                }

                var hasMore = true
                var stepCount = 0
                while (hasMore && stepCount < MAX_LINES_PER_PAGE) {
                    stepCount++
                    if (currentLines.isNotEmpty() &&
                        iterator.isAtBeginningOf(TessBaseAPI.PageIteratorLevel.RIL_BLOCK)
                    ) {
                        flushBlock()
                    }
                    val lineText = iterator.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)
                        ?.replace('\n', ' ')
                        ?.trim()
                        .orEmpty()
                    if (lineText.isNotEmpty()) {
                        val rect = iterator.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)
                        val left = (rect.left / imgW).coerceIn(0f, 0.99f)
                        val top = (rect.top / imgH).coerceIn(0f, 0.99f)
                        val right = (rect.right / imgW).coerceIn((left + 0.01f).coerceAtMost(1f), 1f)
                        val bottom = (rect.bottom / imgH).coerceIn((top + 0.008f).coerceAtMost(1f), 1f)
                        val lineConf = (iterator.confidence(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE) / 100f)
                            .takeIf { it.isFinite() && it > 0f }
                            ?.coerceIn(0f, 1f)
                            ?: fallbackConf
                        val boxHeightPt = (bottom - top) * pageHeightPt.coerceAtLeast(1f)
                        val estFontPt = (boxHeightPt * 0.82f).coerceIn(7f, 44f)
                        currentLines += OcrRecognizedLine(
                            text = lineText,
                            bounds = OcrNormalizedBox(left, top, right, bottom),
                            confidence = lineConf,
                            estimatedFontSizePt = estFontPt,
                            isBold = estFontPt >= 16f
                        )
                    }
                    hasMore = iterator.next(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)
                }
                flushBlock()
                if (groupedBlocks.isNotEmpty()) {
                    return groupedBlocks
                }
            } finally {
                runCatching { iterator.delete() }
            }
        }

        val cleanedFallback = fallbackText.trim()
        if (cleanedFallback.isEmpty()) return emptyList()

        val rawLines = cleanedFallback.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val step = 0.86f / rawLines.size.coerceAtLeast(1)
        val lines = rawLines.mapIndexed { idx, line ->
            val top = (0.06f + idx * step).coerceIn(0f, 0.96f)
            val bottom = (top + step * 0.78f).coerceIn(top + 0.01f, 0.99f)
            OcrRecognizedLine(
                text = line,
                bounds = OcrNormalizedBox(0.07f, top, 0.93f, bottom),
                confidence = fallbackConf,
                estimatedFontSizePt = 11f,
                isBold = false
            )
        }
        return listOf(
            OcrRecognizedBlock(
                lines = lines,
                bounds = OcrNormalizedBox(0.07f, 0.06f, 0.93f, 0.94f),
                confidence = fallbackConf
            )
        )
    }

    private fun mapPageSegMode(mode: OcrPageSegMode): Int = when (mode) {
        OcrPageSegMode.AUTO -> TessBaseAPI.PageSegMode.PSM_AUTO
        OcrPageSegMode.SINGLE_COLUMN -> TessBaseAPI.PageSegMode.PSM_SINGLE_COLUMN
        OcrPageSegMode.SINGLE_BLOCK -> TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK
        OcrPageSegMode.SPARSE_TEXT -> TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT
    }

    companion object {
        private const val MAX_LINES_PER_PAGE = 2500

        /**
         * Safely probes whether Tesseract native libraries can be linked on the current runtime
         * without throwing an uncaught [UnsatisfiedLinkError].
         */
        fun isNativeRuntimeSupported(): Boolean {
            return try {
                // Touching TessBaseAPI static initializer loads libtesseract.so / libleptonica.so.
                Class.forName(TessBaseAPI::class.java.name)
                val probe = TessBaseAPI()
                probe.recycle()
                true
            } catch (_: Throwable) {
                false
            }
        }
    }
}
