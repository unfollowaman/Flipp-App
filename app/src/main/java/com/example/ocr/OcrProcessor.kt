package com.example.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.example.AppLogger
import com.example.pdfengine.PdfBoxEngineRuntime
import com.example.pdfengine.PdfBoxSecurityAndInspection
import com.example.pdfengine.PdfPasswordException
import com.tom_roush.pdfbox.contentstream.PDFGraphicsStreamEngine
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImage
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.IOException
import java.util.concurrent.locks.ReentrantLock
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Shared coordinator for offline OCR over images (`JPEG`, `PNG`, `WEBP`, `BMP`) and PDFs
 * (scanned, digital, mixed, and blank documents).
 *
 * Designed strictly for 3–4 GB RAM Android devices:
 * - Processes PDFs one page at a time using disk-backed `ScratchFileManager` + `setupTempFileOnly`.
 * - Serializes OCR jobs with [processingLock] so simultaneous calls never double native memory.
 * - Opens `PdfRenderer` lazily only when a page lacks usable digital text.
 * - Recycles every rendered/decoded page bitmap deterministically in `finally` blocks.
 */
object OcrProcessor {

    private const val TAG = "OcrProcessor"
    private val processingLock = ReentrantLock()

    @Volatile
    private var activeEngine: ConfigurableOfflineOcrEngine? = null

    /**
     * Signals any active native OCR pass to abort cooperatively.
     */
    fun cancelActive() {
        runCatching { activeEngine?.stopCurrentRecognition() }
    }

    /**
     * Recognizes text from a user-selected image [Uri] (`JPEG`, `PNG`, `WEBP`, `BMP`), honoring
     * EXIF orientation and bounded memory downsampling.
     */
    fun recognizeImageUri(
        context: Context,
        imageUri: Uri,
        config: OcrConfig = OcrConfig(),
        ocrEngine: OfflineOcrEngine = OfflineOcrRegistry.getOrInitialize(context),
        isCancelled: () -> Boolean = { false },
        onProgress: (OcrProgress) -> Unit = {}
    ): OcrPageExtractionResult {
        OcrLanguageCatalog.validateRequestedLanguages(config.language)
        checkCancelled(isCancelled)

        onProgress(
            OcrProgress(
                currentPage = 1,
                totalPages = 1,
                fraction = 0.08f,
                phase = OcrPhase.PREPARING,
                message = "Decoding image offline...",
                isUsingOcr = true
            )
        )

        val decoded = OcrImagePreprocessor.decodeImageUri(context, imageUri, config.maxImageDimension)
        return try {
            recognizeImageBitmap(
                bitmap = decoded,
                config = config,
                ocrEngine = ocrEngine,
                pageNumber = 1,
                isCancelled = isCancelled,
                onProgress = onProgress
            )
        } finally {
            if (!decoded.isRecycled) {
                decoded.recycle()
            }
        }
    }

    /**
     * Recognizes text from an in-memory [Bitmap] without mutating or recycling the caller's bitmap.
     */
    fun recognizeImageBitmap(
        bitmap: Bitmap,
        config: OcrConfig = OcrConfig(),
        ocrEngine: OfflineOcrEngine = OfflineOcrRegistry.get(),
        pageNumber: Int = 1,
        isCancelled: () -> Boolean = { false },
        onProgress: (OcrProgress) -> Unit = {}
    ): OcrPageExtractionResult {
        OcrLanguageCatalog.validateRequestedLanguages(config.language)
        checkCancelled(isCancelled)

        if (!ocrEngine.isAvailable) {
            throw OcrException.ModelUnavailableException(
                "Offline OCR engine is unavailable for image recognition."
            )
        }

        acquireLockInterruptibly(isCancelled)
        val configurable = ocrEngine as? ConfigurableOfflineOcrEngine
        activeEngine = configurable
        try {
            checkCancelled(isCancelled)
            onProgress(
                OcrProgress(
                    currentPage = pageNumber,
                    totalPages = 1,
                    fraction = 0.20f,
                    phase = OcrPhase.RECOGNIZING_TEXT,
                    message = "Running offline OCR...",
                    isUsingOcr = true
                )
            )

            val pageWidthPt = bitmap.width.coerceAtLeast(1).toFloat()
            val pageHeightPt = bitmap.height.coerceAtLeast(1).toFloat()
            val ocrResult = runEngineRecognition(
                ocrEngine = ocrEngine,
                pageNumber = pageNumber,
                bitmap = bitmap,
                pageWidthPt = pageWidthPt,
                pageHeightPt = pageHeightPt,
                config = config,
                isCancelled = isCancelled
            ) { pct ->
                if (!isCancelled()) {
                    val mapped = 0.20f + 0.76f * (pct.coerceIn(0, 100) / 100f)
                    onProgress(
                        OcrProgress(
                            currentPage = pageNumber,
                            totalPages = 1,
                            fraction = mapped,
                            phase = OcrPhase.RECOGNIZING_TEXT,
                            message = "Recognizing text offline ($pct%)...",
                            isUsingOcr = true
                        )
                    )
                }
            }

            checkCancelled(isCancelled)
            val text = ocrResult.toPlainText().trim()
            val confidencePct = (ocrResult.averageConfidence * 100f).roundToInt().coerceIn(0, 100)
            val isLowConf = text.isNotBlank() && confidencePct < config.lowConfidenceThresholdPercent
            val warning = when {
                text.isBlank() -> "No readable text was detected in this image."
                isLowConf -> "Low OCR confidence ($confidencePct%). Please review the recognized text."
                else -> null
            }

            onProgress(
                OcrProgress(
                    currentPage = pageNumber,
                    totalPages = 1,
                    fraction = 1f,
                    phase = OcrPhase.FINALIZING,
                    message = "Complete",
                    isUsingOcr = true
                )
            )

            return OcrPageExtractionResult(
                pageNumber = pageNumber,
                sourceKind = OcrSourceKind.IMAGE,
                text = text,
                ocrResult = ocrResult,
                confidencePercent = if (text.isBlank()) null else confidencePct,
                isLowConfidence = isLowConf,
                warning = warning
            )
        } finally {
            if (activeEngine === configurable) {
                activeEngine = null
            }
            processingLock.unlock()
        }
    }

    /**
     * Extracts readable text from any unencrypted PDF (digital, scanned, mixed, or blank),
     * automatically using fast embedded text extraction for digital pages and offline OCR for
     * scanned pages while preserving exact 1..N page ordering.
     */
    fun extractPdfText(
        context: Context,
        pdfUri: Uri,
        config: OcrConfig = OcrConfig(),
        ocrEngine: OfflineOcrEngine = OfflineOcrRegistry.getOrInitialize(context),
        isCancelled: () -> Boolean = { false },
        onProgress: (OcrProgress) -> Unit = {}
    ): OcrDocumentResult {
        val validatedLanguages = OcrLanguageCatalog.validateRequestedLanguages(config.language)
        val langSpec = validatedLanguages.joinToString("+") { it.code }
        checkCancelled(isCancelled)

        onProgress(
            OcrProgress(
                currentPage = 0,
                totalPages = 1,
                fraction = 0.04f,
                phase = OcrPhase.PREPARING,
                message = "Opening PDF locally...",
                isUsingOcr = false
            )
        )

        acquireLockInterruptibly(isCancelled)
        val configurable = ocrEngine as? ConfigurableOfflineOcrEngine
        activeEngine = configurable
        try {
            return PdfBoxEngineRuntime.withSeekablePdfAndScratch(context, pdfUri) { stagedFile, scratchDir ->
                checkCancelled(isCancelled)
                val usage = PdfBoxEngineRuntime.tempFileUsage(scratchDir)
                val document = PdfBoxEngineRuntime.runWithJpxCodecGuard {
                    try {
                        PDDocument.load(stagedFile, usage)
                    } catch (e: com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException) {
                        throw OcrException.EncryptedDocumentException(cause = e)
                    } catch (e: PdfPasswordException) {
                        throw OcrException.EncryptedDocumentException(cause = e)
                    } catch (e: Throwable) {
                        throw OcrException.UnreadableDocumentException(
                            "Could not open this PDF. It may be damaged or corrupted.",
                            e
                        )
                    }
                }

                var androidPfd: ParcelFileDescriptor? = null
                var androidRenderer: PdfRenderer? = null
                var pdfBoxRenderer: PDFRenderer? = null

                try {
                    document.use { doc ->
                        if (doc.isEncrypted) {
                            throw OcrException.EncryptedDocumentException()
                        }
                        val numPages = doc.numberOfPages
                        if (numPages <= 0) {
                            throw OcrException.UnreadableDocumentException("This PDF contains zero pages.")
                        }

                        val stripper = PDFTextStripper()
                        val pageResults = ArrayList<OcrPageExtractionResult>(numPages)
                        val warnings = mutableListOf<String>()
                        var digitalCount = 0
                        var ocrCount = 0
                        var blankCount = 0
                        var unreadableCount = 0
                        val confidences = mutableListOf<Int>()

                        for (pageIndex0 in 0 until numPages) {
                            checkCancelled(isCancelled)
                            val pageNumber = pageIndex0 + 1
                            val baseFrac = 0.06f + 0.88f * (pageIndex0.toFloat() / numPages.toFloat())
                            val pageSpanFrac = 0.88f / numPages.toFloat()

                            onProgress(
                                OcrProgress(
                                    currentPage = pageNumber,
                                    totalPages = numPages,
                                    fraction = baseFrac,
                                    phase = OcrPhase.CHECKING_DIGITAL_TEXT,
                                    message = "Reading page $pageNumber of $numPages...",
                                    isUsingOcr = false
                                )
                            )

                            val page = doc.getPage(pageIndex0)
                            val digitalText = extractDigitalPageTextSafe(doc, stripper, pageNumber)

                            if (isUsableDigitalText(digitalText, config.minDigitalCharsPerPage)) {
                                digitalCount++
                                pageResults += OcrPageExtractionResult(
                                    pageNumber = pageNumber,
                                    sourceKind = OcrSourceKind.PDF_DIGITAL,
                                    text = digitalText.trim()
                                )
                                continue
                            }

                            val hasVisualContent = pageHasVisualContent(page)
                            if (!hasVisualContent && digitalText.isBlank()) {
                                blankCount++
                                pageResults += OcrPageExtractionResult(
                                    pageNumber = pageNumber,
                                    sourceKind = OcrSourceKind.PDF_BLANK,
                                    text = ""
                                )
                                continue
                            }

                            if (!ocrEngine.isAvailable) {
                                unreadableCount++
                                val fallback = digitalText.trim()
                                val warnMsg = "Page $pageNumber appears scanned, but the offline OCR engine is unavailable."
                                warnings += warnMsg
                                pageResults += OcrPageExtractionResult(
                                    pageNumber = pageNumber,
                                    sourceKind = OcrSourceKind.UNREADABLE,
                                    text = fallback,
                                    warning = warnMsg
                                )
                                continue
                            }

                            // Lazy-open renderer only on the first page requiring OCR
                            onProgress(
                                OcrProgress(
                                    currentPage = pageNumber,
                                    totalPages = numPages,
                                    fraction = baseFrac + pageSpanFrac * 0.15f,
                                    phase = OcrPhase.RENDERING_PAGE,
                                    message = "Rendering scanned page $pageNumber of $numPages for offline OCR...",
                                    isUsingOcr = true
                                )
                            )

                            if (androidRenderer == null && androidPfd == null) {
                                runCatching {
                                    val pfd = ParcelFileDescriptor.open(stagedFile, ParcelFileDescriptor.MODE_READ_ONLY)
                                    androidPfd = pfd
                                    androidRenderer = PdfRenderer(pfd)
                                }
                            }

                            val geometry = PdfBoxSecurityAndInspection.pageGeometryOf(page)
                            val displayW = geometry.displayWidth.coerceAtLeast(1f)
                            val displayH = geometry.displayHeight.coerceAtLeast(1f)

                            val renderedBitmap = renderSinglePageBitmap(
                                androidRenderer = androidRenderer,
                                pdfBoxRendererProvider = {
                                    pdfBoxRenderer ?: PDFRenderer(doc).also { pdfBoxRenderer = it }
                                },
                                pageIndex0 = pageIndex0,
                                displayW = displayW,
                                displayH = displayH,
                                maxDimension = config.maxImageDimension
                            )

                            if (renderedBitmap == null) {
                                unreadableCount++
                                val warnMsg = "Could not render page $pageNumber for offline OCR."
                                warnings += warnMsg
                                pageResults += OcrPageExtractionResult(
                                    pageNumber = pageNumber,
                                    sourceKind = OcrSourceKind.UNREADABLE,
                                    text = digitalText.trim(),
                                    warning = warnMsg
                                )
                                continue
                            }

                            try {
                                checkCancelled(isCancelled)
                                onProgress(
                                    OcrProgress(
                                        currentPage = pageNumber,
                                        totalPages = numPages,
                                        fraction = baseFrac + pageSpanFrac * 0.30f,
                                        phase = OcrPhase.RECOGNIZING_TEXT,
                                        message = "Running offline OCR on page $pageNumber of $numPages...",
                                        isUsingOcr = true
                                    )
                                )

                                val ocrPageResult = runEngineRecognition(
                                    ocrEngine = ocrEngine,
                                    pageNumber = pageNumber,
                                    bitmap = renderedBitmap,
                                    pageWidthPt = displayW,
                                    pageHeightPt = displayH,
                                    config = config,
                                    isCancelled = isCancelled
                                ) { pct ->
                                    if (!isCancelled()) {
                                        val pFrac = baseFrac + pageSpanFrac * (0.30f + 0.65f * (pct.coerceIn(0, 100) / 100f))
                                        onProgress(
                                            OcrProgress(
                                                currentPage = pageNumber,
                                                totalPages = numPages,
                                                fraction = pFrac,
                                                phase = OcrPhase.RECOGNIZING_TEXT,
                                                message = "Running offline OCR on page $pageNumber of $numPages ($pct%)...",
                                                isUsingOcr = true
                                            )
                                        )
                                    }
                                }

                                val ocrText = ocrPageResult.toPlainText().trim()
                                val combinedPageText = combineDigitalAndOcr(digitalText.trim(), ocrText)

                                if (combinedPageText.isBlank()) {
                                    blankCount++
                                    pageResults += OcrPageExtractionResult(
                                        pageNumber = pageNumber,
                                        sourceKind = OcrSourceKind.PDF_BLANK,
                                        text = "",
                                        ocrResult = ocrPageResult
                                    )
                                } else {
                                    ocrCount++
                                    val confPct = (ocrPageResult.averageConfidence * 100f).roundToInt().coerceIn(0, 100)
                                    confidences += confPct
                                    val lowConf = confPct < config.lowConfidenceThresholdPercent
                                    val pageWarning = if (lowConf) {
                                        "Page $pageNumber had low OCR confidence ($confPct%)."
                                    } else {
                                        null
                                    }
                                    if (pageWarning != null) warnings += pageWarning

                                    pageResults += OcrPageExtractionResult(
                                        pageNumber = pageNumber,
                                        sourceKind = OcrSourceKind.PDF_OCR,
                                        text = combinedPageText,
                                        ocrResult = ocrPageResult,
                                        confidencePercent = confPct,
                                        isLowConfidence = lowConf,
                                        warning = pageWarning
                                    )
                                }
                            } catch (e: OcrException.UnsupportedLanguageException) {
                                throw e
                            } catch (e: CancellationException) {
                                throw e
                            } catch (t: Throwable) {
                                AppLogger.w(TAG, "Page $pageNumber OCR failed safely", t)
                                unreadableCount++
                                val warnMsg = "Page $pageNumber could not be recognized cleanly."
                                warnings += warnMsg
                                pageResults += OcrPageExtractionResult(
                                    pageNumber = pageNumber,
                                    sourceKind = OcrSourceKind.UNREADABLE,
                                    text = digitalText.trim(),
                                    warning = warnMsg
                                )
                            } finally {
                                if (!renderedBitmap.isRecycled) {
                                    renderedBitmap.recycle()
                                }
                            }
                        }

                        checkCancelled(isCancelled)
                        val combinedText = pageResults
                            .map { it.text.trim() }
                            .filter { it.isNotEmpty() }
                            .joinToString("\n\n")

                        val avgConf = if (confidences.isNotEmpty()) {
                            confidences.average().roundToInt().coerceIn(0, 100)
                        } else {
                            null
                        }
                        val hasLowConf = pageResults.any { it.isLowConfidence }

                        onProgress(
                            OcrProgress(
                                currentPage = numPages,
                                totalPages = numPages,
                                fraction = 1f,
                                phase = OcrPhase.FINALIZING,
                                message = "Complete",
                                isUsingOcr = ocrCount > 0
                            )
                        )

                        return@withSeekablePdfAndScratch OcrDocumentResult(
                            pages = pageResults,
                            combinedText = combinedText,
                            totalPages = numPages,
                            digitalPages = digitalCount,
                            ocrPages = ocrCount,
                            blankPages = blankCount,
                            unreadablePages = unreadableCount,
                            averageConfidencePercent = avgConf,
                            hasLowConfidencePages = hasLowConf,
                            warnings = warnings.distinct(),
                            engineName = ocrEngine.displayName,
                            languageCode = langSpec
                        )
                    }
                } finally {
                    runCatching { androidRenderer?.close() }
                    runCatching { androidPfd?.close() }
                }
            }
        } finally {
            if (activeEngine === configurable) {
                activeEngine = null
            }
            processingLock.unlock()
        }
    }

    private fun runEngineRecognition(
        ocrEngine: OfflineOcrEngine,
        pageNumber: Int,
        bitmap: Bitmap,
        pageWidthPt: Float,
        pageHeightPt: Float,
        config: OcrConfig,
        isCancelled: () -> Boolean,
        onProgressPercent: (Int) -> Unit
    ): OcrPageResult {
        checkCancelled(isCancelled)
        return if (ocrEngine is ConfigurableOfflineOcrEngine) {
            ocrEngine.recognizePage(
                pageNumber = pageNumber,
                pageBitmap = bitmap,
                pageWidthPt = pageWidthPt,
                pageHeightPt = pageHeightPt,
                config = config,
                onProgressPercent = { pct ->
                    if (isCancelled()) {
                        ocrEngine.stopCurrentRecognition()
                    } else {
                        onProgressPercent(pct)
                    }
                }
            )
        } else {
            ocrEngine.recognizePage(pageNumber, bitmap, pageWidthPt, pageHeightPt)
        }
    }

    private fun renderSinglePageBitmap(
        androidRenderer: PdfRenderer?,
        pdfBoxRendererProvider: () -> PDFRenderer,
        pageIndex0: Int,
        displayW: Float,
        displayH: Float,
        maxDimension: Int
    ): Bitmap? {
        if (androidRenderer != null && pageIndex0 < androidRenderer.pageCount) {
            val fromAndroid = runCatching {
                androidRenderer.openPage(pageIndex0).use { page ->
                    val pageW = page.width.coerceAtLeast(1)
                    val pageH = page.height.coerceAtLeast(1)
                    val scale = maxDimension.toFloat() / max(pageW, pageH).toFloat()
                    val targetW = max(16, (pageW * scale).roundToInt())
                    val targetH = max(16, (pageH * scale).roundToInt())
                    val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }.getOrNull()
            if (fromAndroid != null) return fromAndroid
        }

        return runCatching {
            val longestPt = max(displayW, displayH).coerceAtLeast(1f)
            val scale = (maxDimension.toFloat() / longestPt).coerceIn(1.0f, 3.0f)
            PdfBoxEngineRuntime.runWithJpxCodecGuard {
                pdfBoxRendererProvider().renderImage(pageIndex0, scale)
            }
        }.getOrNull()
    }

    private fun extractDigitalPageTextSafe(
        doc: PDDocument,
        stripper: PDFTextStripper,
        pageNumber: Int
    ): String = runCatching {
        stripper.startPage = pageNumber
        stripper.endPage = pageNumber
        stripper.getText(doc).orEmpty()
    }.getOrElse { "" }

    internal fun isUsableDigitalText(rawText: String, minMeaningfulChars: Int): Boolean {
        val meaningful = rawText.filter { !it.isWhitespace() && !it.isISOControl() }
        if (meaningful.length < minMeaningfulChars) return false
        val validChars = meaningful.count { ch -> ch != '\uFFFD' && (ch.isLetterOrDigit() || ch in ".,;:-!?()/%$@#&'\"+") }
        val validRatio = validChars.toFloat() / meaningful.length.toFloat()
        return validRatio >= 0.45f
    }

    private fun pageHasVisualContent(page: PDPage): Boolean {
        val resources = page.resources
        if (resources != null) {
            val hasXObjects = runCatching { resources.xObjectNames.iterator().hasNext() }.getOrElse { false }
            if (hasXObjects) return true
        }
        return runCatching {
            val detector = VisualDrawingDetector(page)
            detector.processPage(page)
            detector.hasVisualMarks
        }.getOrElse {
            page.hasContents()
        }
    }

    private fun combineDigitalAndOcr(digitalText: String, ocrText: String): String {
        if (digitalText.isBlank()) return ocrText
        if (ocrText.isBlank()) return digitalText
        if (ocrText.contains(digitalText, ignoreCase = true)) return ocrText
        if (digitalText.contains(ocrText, ignoreCase = true)) return digitalText
        return "$digitalText\n$ocrText"
    }

    private fun acquireLockInterruptibly(isCancelled: () -> Boolean) {
        checkCancelled(isCancelled)
        try {
            processingLock.lockInterruptibly()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw CancellationException("OCR job cancelled while waiting for engine")
        }
    }

    private fun checkCancelled(isCancelled: () -> Boolean) {
        if (isCancelled() || Thread.currentThread().isInterrupted) {
            cancelActive()
            throw CancellationException("Offline OCR operation cancelled")
        }
    }

    private class VisualDrawingDetector(page: PDPage) : PDFGraphicsStreamEngine(page) {
        var hasVisualMarks: Boolean = false
        override fun appendRectangle(p0: android.graphics.PointF, p1: android.graphics.PointF, p2: android.graphics.PointF, p3: android.graphics.PointF) {
            hasVisualMarks = true
        }
        override fun drawImage(pdImage: PDImage) {
            hasVisualMarks = true
        }
        override fun clip(windingRule: android.graphics.Path.FillType) {}
        override fun moveTo(x: Float, y: Float) {}
        override fun lineTo(x: Float, y: Float) {
            hasVisualMarks = true
        }
        override fun curveTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
            hasVisualMarks = true
        }
        override fun getCurrentPoint(): android.graphics.PointF = android.graphics.PointF(0f, 0f)
        override fun closePath() {}
        override fun endPath() {}
        override fun strokePath() {
            hasVisualMarks = true
        }
        override fun fillPath(windingRule: android.graphics.Path.FillType) {
            hasVisualMarks = true
        }
        override fun fillAndStrokePath(windingRule: android.graphics.Path.FillType) {
            hasVisualMarks = true
        }
        override fun shadingFill(shadingName: COSName) {
            hasVisualMarks = true
        }
        override fun processOperator(
            operator: com.tom_roush.pdfbox.contentstream.operator.Operator,
            operands: MutableList<COSBase>
        ) {
            if (hasVisualMarks) return
            super.processOperator(operator, operands)
        }
    }
}
