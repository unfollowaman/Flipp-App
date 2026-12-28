package com.example.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.example.PdfErrorMapper
import com.example.PdfOperationError
import com.example.PdfToTextScreen
import com.example.PdfUtils
import com.example.ScratchFileManager
import com.example.pdfengine.PdfBoxEngineRuntime
import com.example.pdfengine.PdfBoxManipulationAndAuthoring
import com.example.scanner.ScannedPage
import com.example.scanner.ScannedPageSource
import com.example.scanner.ScannerPdfEngine
import com.example.ui.theme.MyApplicationTheme
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OcrSubsystemAndPdfIntegrationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PdfBoxEngineRuntime.ensureInitialized(context)
        ScratchFileManager.clearStaleScratchFiles(context.cacheDir)
        OfflineOcrRegistry.reset()
        tempDir = File(context.cacheDir, "ocr_integration_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        OfflineOcrRegistry.reset()
        ScratchFileManager.clearStaleScratchFiles(context.cacheDir)
        tempDir.deleteRecursively()
    }

    private class FakeRecordingDriver(
        private val onRecognize: (pageNumber: Int, bitmap: Bitmap) -> OcrPageResult = { page, bmp ->
            defaultTextResultStatic(page, "Recognized line on page $page (${bmp.width}x${bmp.height})", 0.91f)
        },
        private val perPageDelayMs: Long = 0L,
        private val startLatch: CountDownLatch? = null
    ) : TesseractDriver {
        override val driverName: String = "Fake Tesseract 5.5"
        val recognizedPages = mutableListOf<Int>()
        val recognizedBitmaps = mutableListOf<Pair<Int, Int>>()
        val stopped = AtomicBoolean(false)
        val closed = AtomicBoolean(false)
        var initializedDataPath: String? = null
        var initializedLanguage: String? = null

        override fun initialize(dataPath: String, language: String, pageSegMode: OcrPageSegMode): Boolean {
            initializedDataPath = dataPath
            initializedLanguage = language
            return File(dataPath, "tessdata/eng.traineddata").isFile
        }

        override fun recognize(
            pageNumber: Int,
            bitmap: Bitmap,
            pageWidthPt: Float,
            pageHeightPt: Float,
            onProgressPercent: (Int) -> Unit
        ): OcrPageResult {
            recognizedPages += pageNumber
            recognizedBitmaps += bitmap.width to bitmap.height
            startLatch?.countDown()
            if (perPageDelayMs > 0L) {
                var elapsed = 0L
                while (elapsed < perPageDelayMs && !stopped.get() && !Thread.currentThread().isInterrupted) {
                    Thread.sleep(10L)
                    elapsed += 10L
                }
            }
            if (stopped.get() || Thread.currentThread().isInterrupted) {
                throw CancellationException("Stopped inside driver")
            }
            onProgressPercent(50)
            onProgressPercent(100)
            return onRecognize(pageNumber, bitmap)
        }

        override fun stop() {
            stopped.set(true)
        }

        override fun close() {
            closed.set(true)
        }
    }

    @Test
    fun bundledEnglishAssetIsPresentAndUnpackedAtomically() {
        assertTrue(
            "English tessdata_fast asset must be bundled",
            OcrLanguageCatalog.isAssetPresent(context, OcrLanguageCatalog.ENGLISH)
        )

        val installedRoot = TessDataAssetInstaller.ensureLanguagesInstalled(
            context = context,
            languages = listOf(OcrLanguageCatalog.ENGLISH)
        )
        val trainedData = File(installedRoot, "tessdata/eng.traineddata")
        assertTrue(trainedData.isFile)
        assertTrue("eng.traineddata should be non-trivial (~4.1 MB)", trainedData.length() > 3_500_000L)

        // Second call hits cache idempotently without leaving .tmp artifacts
        val secondRoot = TessDataAssetInstaller.ensureLanguagesInstalled(
            context = context,
            languages = listOf(OcrLanguageCatalog.ENGLISH)
        )
        assertEquals(installedRoot.canonicalPath, secondRoot.canonicalPath)
        val leftovers = File(installedRoot, "tessdata").listFiles()?.filter { it.name.contains(".tmp.") }.orEmpty()
        assertTrue(leftovers.isEmpty())
    }

    @Test
    fun clearScannedPdfExtractsReadableTextViaOfflineOcr() {
        val fakeDriver = FakeRecordingDriver(onRecognize = { page, bmp ->
            assertTrue("Rendered bitmap must be legible resolution", maxOf(bmp.width, bmp.height) >= 1000)
            defaultTextResult(page, "Invoice Number: FLIPP-2026-$page", 0.93f)
        })
        val engine = TesseractOfflineOcrEngine(
            context = context,
            driverFactory = { fakeDriver },
            runtimeSupportedOverride = true
        )
        OfflineOcrRegistry.register(engine)

        val scannedPdf = createScannedImagePdf(
            name = "clear_scan.pdf",
            pageCount = 1,
            pageColor = Color.WHITE,
            drawText = true
        )

        val progressUpdates = mutableListOf<OcrProgress>()
        val result = PdfUtils.extractTextFromPdfDetailed(
            context = context,
            pdfUri = Uri.fromFile(scannedPdf),
            ocrEngine = engine,
            onProgress = { progressUpdates += it }
        )

        assertEquals(1, result.totalPages)
        assertEquals(0, result.digitalPages)
        assertEquals(1, result.ocrPages)
        assertTrue(result.combinedText.contains("Invoice Number: FLIPP-2026-1"))
        assertEquals(93, result.averageConfidencePercent)
        assertFalse(result.hasLowConfidencePages)
        assertEquals(listOf(1), fakeDriver.recognizedPages)
        assertTrue(progressUpdates.any { it.isUsingOcr })
        assertTrue(progressUpdates.last().fraction >= 0.99f)
        assertEquals("eng", fakeDriver.initializedLanguage)
        assertLeftoverScratchClean()
    }

    @Test
    fun lowResolutionAndLowContrastImageTriggersUpscalingAndPreprocessing() {
        val seenDimensions = mutableListOf<Pair<Int, Int>>()
        val fakeDriver = FakeRecordingDriver(onRecognize = { page, bmp ->
            seenDimensions += bmp.width to bmp.height
            defaultTextResult(page, "Receipt Total $42.50", 0.84f)
        })
        val engine = TesseractOfflineOcrEngine(
            context = context,
            driverFactory = { fakeDriver },
            runtimeSupportedOverride = true
        )

        // Low-res 280x140 muddy gray document photo
        val imgFile = File(tempDir, "low_res_receipt.png")
        val lowRes = createDocumentSampleBitmap(280, 140, bgColor = Color.rgb(185, 185, 185), inkColor = Color.rgb(115, 115, 115))
        FileOutputStream(imgFile).use { lowRes.compress(Bitmap.CompressFormat.PNG, 100, it) }
        lowRes.recycle()

        val result = PdfUtils.extractTextFromImage(
            context = context,
            imageUri = Uri.fromFile(imgFile),
            config = OcrConfig(minUpscaleEdge = 1000, preprocessImages = true),
            ocrEngine = engine
        )

        assertEquals(OcrSourceKind.IMAGE, result.sourceKind)
        assertEquals("Receipt Total $42.50", result.text)
        assertEquals(84, result.confidencePercent)
        assertTrue(
            "Low-res image should be upscaled to >=1000px longest edge, got $seenDimensions",
            seenDimensions.single().first >= 1000
        )
    }

    @Test
    fun rotatedExifJpegImageDecodesUprightBeforeOcr() {
        var passedW = 0
        var passedH = 0
        val fakeDriver = FakeRecordingDriver(onRecognize = { page, bmp ->
            passedW = bmp.width
            passedH = bmp.height
            defaultTextResult(page, "Rotated Contract Clause", 0.88f)
        })
        val engine = TesseractOfflineOcrEngine(
            context = context,
            driverFactory = { fakeDriver },
            runtimeSupportedOverride = true
        )

        // Save wide bitmap (1200x600) with EXIF ROTATE_90 -> upright becomes tall (height > width)
        val jpgFile = File(tempDir, "exif_rotated.jpg")
        val wideBmp = createDocumentSampleBitmap(1200, 600, Color.WHITE, Color.BLACK)
        FileOutputStream(jpgFile).use { wideBmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        wideBmp.recycle()

        val exif = ExifInterface(jpgFile.absolutePath)
        exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
        exif.saveAttributes()

        val result = runBlocking {
            OcrRepository.recognizeImage(
                context = context,
                imageUri = Uri.fromFile(jpgFile),
                ocrEngine = engine
            )
        }

        assertEquals("Rotated Contract Clause", result.text)
        assertTrue("Expected EXIF 90deg image to become portrait (passedH=$passedH > passedW=$passedW)", passedH > passedW)
    }

    @Test
    fun multiPageScannedPdfPreservesExactPageOrdering() {
        val fakeDriver = FakeRecordingDriver(onRecognize = { page, _ ->
            defaultTextResult(page, "Section $page Content", 0.90f)
        })
        val engine = TesseractOfflineOcrEngine(
            context = context,
            driverFactory = { fakeDriver },
            runtimeSupportedOverride = true
        )

        val multiPdf = createScannedImagePdf(
            name = "four_page_scan.pdf",
            pageCount = 4,
            pageColor = Color.WHITE,
            drawText = true
        )

        val result = PdfUtils.extractTextFromPdfDetailed(
            context = context,
            pdfUri = Uri.fromFile(multiPdf),
            ocrEngine = engine
        )

        assertEquals(4, result.totalPages)
        assertEquals(4, result.ocrPages)
        assertEquals(listOf(1, 2, 3, 4), fakeDriver.recognizedPages)
        val idx1 = result.combinedText.indexOf("Section 1 Content")
        val idx2 = result.combinedText.indexOf("Section 2 Content")
        val idx3 = result.combinedText.indexOf("Section 3 Content")
        val idx4 = result.combinedText.indexOf("Section 4 Content")
        assertTrue(idx1 in 0 until idx2 && idx2 < idx3 && idx3 < idx4)
    }

    @Test
    fun mixedDigitalAndScannedPdfAvoidsUnnecessaryOcrOnDigitalPages() {
        val fakeDriver = FakeRecordingDriver(onRecognize = { page, _ ->
            defaultTextResult(page, "OCR Scanned Appendix Two", 0.87f)
        })
        val engine = TesseractOfflineOcrEngine(
            context = context,
            driverFactory = { fakeDriver },
            runtimeSupportedOverride = true
        )

        val mixedPdf = createMixedDigitalAndScannedPdf(
            name = "mixed_contract.pdf",
            page1Digital = "Page 1 Digital Heading: Terms and Conditions apply.",
            page3Digital = "Page 3 Digital Conclusion: Signed and dated locally."
        )

        val result = PdfUtils.extractTextFromPdfDetailed(
            context = context,
            pdfUri = Uri.fromFile(mixedPdf),
            ocrEngine = engine
        )

        assertEquals(3, result.totalPages)
        assertEquals(2, result.digitalPages)
        assertEquals(1, result.ocrPages)
        assertTrue(result.isMixedDocument)
        assertEquals("Only scanned page 2 should invoke native OCR", listOf(2), fakeDriver.recognizedPages)

        val p1 = result.combinedText.indexOf("Page 1 Digital Heading")
        val p2 = result.combinedText.indexOf("OCR Scanned Appendix Two")
        val p3 = result.combinedText.indexOf("Page 3 Digital Conclusion")
        assertTrue("Exact mixed page order preserved", p1 in 0 until p2 && p2 < p3)
    }

    @Test
    fun blankWhitePdfAndBlankImageSkipDriverAndReportCleanly() {
        val driverCalls = AtomicInteger(0)
        val fakeDriver = FakeRecordingDriver(onRecognize = { page, _ ->
            driverCalls.incrementAndGet()
            defaultTextResult(page, "", 1f)
        })
        val engine = TesseractOfflineOcrEngine(
            context = context,
            driverFactory = { fakeDriver },
            runtimeSupportedOverride = true
        )

        val blankImg = File(tempDir, "blank_white.png")
        val whiteBmp = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        FileOutputStream(blankImg).use { whiteBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        whiteBmp.recycle()

        val imgResult = PdfUtils.extractTextFromImage(context, Uri.fromFile(blankImg), ocrEngine = engine)
        assertEquals("", imgResult.text)
        assertNotNull(imgResult.warning)

        val blankPdf = createScannedImagePdf(
            name = "blank_page.pdf",
            pageCount = 1,
            pageColor = Color.WHITE,
            drawText = false
        )
        val pdfResult = PdfUtils.extractTextFromPdfDetailed(context, Uri.fromFile(blankPdf), ocrEngine = engine)
        assertEquals("", pdfResult.combinedText)
        assertEquals(1, pdfResult.blankPages)
        assertEquals(0, pdfResult.ocrPages)
        assertEquals("Blank inputs must not waste Tesseract OCR inference", 0, driverCalls.get())
    }

    @Test
    fun corruptedPdfAndSinglePageFailureHandleErrorsGracefully() {
        val fakeDriver = FakeRecordingDriver(onRecognize = { page, _ ->
            if (page == 1) throw RuntimeException("Simulated native page fault")
            defaultTextResult(page, "Healthy Page 2 Text", 0.89f)
        })
        val engine = TesseractOfflineOcrEngine(
            context = context,
            driverFactory = { fakeDriver },
            runtimeSupportedOverride = true
        )

        // 1. Corrupt root file
        val corruptPdf = File(tempDir, "corrupt.pdf").apply { writeText("NOT_A_VALID_PDF_STREAM_000") }
        try {
            PdfUtils.extractTextFromPdfDetailed(context, Uri.fromFile(corruptPdf), ocrEngine = engine)
            fail("Expected OcrException.UnreadableDocumentException")
        } catch (e: OcrException.UnreadableDocumentException) {
            assertEquals(PdfOperationError.CorruptedDocument, PdfErrorMapper.fromThrowable(e))
        }

        // 2. Two-page PDF where page 1 fails inside driver -> page 2 still completes & page 1 reports warning
        val twoPagePdf = createScannedImagePdf("partial_fault.pdf", pageCount = 2, pageColor = Color.WHITE, drawText = true)
        val partialResult = PdfUtils.extractTextFromPdfDetailed(context, Uri.fromFile(twoPagePdf), ocrEngine = engine)
        assertEquals(2, partialResult.totalPages)
        assertEquals(1, partialResult.unreadablePages)
        assertEquals(1, partialResult.ocrPages)
        assertTrue(partialResult.combinedText.contains("Healthy Page 2 Text"))
        assertTrue(partialResult.warnings.any { it.contains("Page 1") })
    }

    @Test
    fun encryptedPdfThrowsExplicitEncryptedExceptionAndMapsCleanly() {
        val engine = TesseractOfflineOcrEngine(
            context = context,
            driverFactory = { FakeRecordingDriver() },
            runtimeSupportedOverride = true
        )

        val encryptedFile = File(tempDir, "locked.pdf")
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            val policy = StandardProtectionPolicy("owner123", "user123", AccessPermission()).apply {
                encryptionKeyLength = 256
            }
            doc.protect(policy)
            doc.save(encryptedFile)
        }

        try {
            PdfUtils.extractTextFromPdfDetailed(context, Uri.fromFile(encryptedFile), ocrEngine = engine)
            fail("Expected EncryptedDocumentException")
        } catch (e: OcrException.EncryptedDocumentException) {
            assertEquals(PdfOperationError.MissingPassword, PdfErrorMapper.fromThrowable(e))
        }
    }

    @Test
    fun unsupportedLanguageIsRejectedOfflineWithZeroNetwork() {
        val engine = TesseractOfflineOcrEngine(
            context = context,
            driverFactory = { FakeRecordingDriver() },
            runtimeSupportedOverride = true
        )
        val sampleImg = File(tempDir, "sample.png")
        val bmp = createDocumentSampleBitmap(400, 400, Color.WHITE, Color.BLACK)
        FileOutputStream(sampleImg).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()

        try {
            PdfUtils.extractTextFromImage(
                context = context,
                imageUri = Uri.fromFile(sampleImg),
                config = OcrConfig(language = "spa"),
                ocrEngine = engine
            )
            fail("Expected UnsupportedLanguageException")
        } catch (e: OcrException.UnsupportedLanguageException) {
            assertTrue(e.message!!.contains("spa"))
            assertTrue(e.message!!.contains("eng"))
        }
    }

    @Test
    fun cancelledOcrJobInvokesDriverStopAndCleansScratchDirectory() = runBlocking {
        val recognitionStarted = CountDownLatch(1)
        val fakeDriver = FakeRecordingDriver(
            perPageDelayMs = 2_000L,
            startLatch = recognitionStarted
        )
        val engine = TesseractOfflineOcrEngine(
            context = context,
            driverFactory = { fakeDriver },
            runtimeSupportedOverride = true
        )

        val scanPdf = createScannedImagePdf("cancellable.pdf", pageCount = 3, pageColor = Color.WHITE, drawText = true)
        val job = async(Dispatchers.IO) {
            OcrRepository.extractPdfText(
                context = context,
                pdfUri = Uri.fromFile(scanPdf),
                ocrEngine = engine
            )
        }

        assertTrue("OCR should begin recognizing page 1", recognitionStarted.await(5, TimeUnit.SECONDS))
        OcrRepository.cancelActive()
        job.cancel()
        delay(80)

        try {
            job.await()
            fail("Expected CancellationException")
        } catch (_: CancellationException) {
            // Expected structured cancellation
        }
        assertTrue("Driver stop() must be invoked on cancellation", fakeDriver.stopped.get())
        assertLeftoverScratchClean()
    }

    @Test
    fun pdfToWordUsesOfflineOcrAndIncludesRecognizedTextAndMedia() {
        val fakeDriver = FakeRecordingDriver(onRecognize = { page, _ ->
            defaultTextResult(page, "Scanned Memo Heading\nAction item completed offline.", 0.52f)
        })
        val engine = TesseractOfflineOcrEngine(
            context = context,
            driverFactory = { fakeDriver },
            runtimeSupportedOverride = true
        )
        OfflineOcrRegistry.register(engine)

        val scanPdf = createScannedImagePdf("word_scan.pdf", pageCount = 1, pageColor = Color.WHITE, drawText = true)
        val outDocx = File(tempDir, "word_from_scan.docx")
        FileOutputStream(outDocx).use { out ->
            val report = PdfBoxManipulationAndAuthoring.convertPdfToWordWithReport(
                context = context,
                pdfUri = Uri.fromFile(scanPdf),
                outputStream = out,
                ocrEngine = engine
            )
            assertTrue(report.ocrAppliedPages > 0)
            assertEquals(1, report.ocrAppliedPages)
            assertTrue("Confidence 52% should emit review warning: ${report.warnings}", report.warnings.any { it.contains("low offline OCR confidence", ignoreCase = true) })
        }

        ZipFile(outDocx).use { zip ->
            val docXml = zip.getInputStream(zip.getEntry("word/document.xml")).bufferedReader().readText()
            assertTrue("DOCX must include OCR heading/text", docXml.contains("Scanned Memo Heading"))
            assertTrue(docXml.contains("Action item completed offline."))
            assertTrue("Scanned page image should still be preserved", zip.entries().toList().any { it.name.startsWith("word/media/") })
        }
    }

    @Test
    fun scannerSearchablePdfContractInjectsExtractableInvisibleTextLayer() {
        val pageImgFile = File(tempDir, "scanner_page.png")
        val pageBmp = createDocumentSampleBitmap(800, 1100, Color.WHITE, Color.BLACK)
        FileOutputStream(pageImgFile).use { pageBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        pageBmp.recycle()

        val fakeDriver = FakeRecordingDriver(onRecognize = { page, _ ->
            OcrPageResult(
                pageNumber = page,
                blocks = listOf(
                    OcrRecognizedBlock(
                        lines = listOf(
                            OcrRecognizedLine(
                                text = "Flipp Scanner Searchable Line",
                                bounds = OcrNormalizedBox(0.10f, 0.20f, 0.85f, 0.25f),
                                confidence = 0.94f,
                                estimatedFontSizePt = 14f
                            )
                        ),
                        bounds = OcrNormalizedBox(0.10f, 0.20f, 0.85f, 0.25f),
                        confidence = 0.94f
                    )
                ),
                averageConfidence = 0.94f,
                engineName = "Fake Tesseract 5.5"
            )
        })
        val engine = TesseractOfflineOcrEngine(
            context = context,
            driverFactory = { fakeDriver },
            runtimeSupportedOverride = true
        )
        OfflineOcrRegistry.register(engine)

        val scannedPage = ScannedPage(
            id = "scan-1",
            source = ScannedPageSource.ImageFile(pageImgFile),
            sourceLabel = "Scan 1"
        )

        val layers = runBlocking {
            ScannerPdfEngine.buildSearchableTextLayers(
                context = context,
                pages = listOf(scannedPage)
            )
        }
        assertEquals(1, layers.size)
        assertTrue(layers[0].lines.any { it.text == "Flipp Scanner Searchable Line" })

        val pdfBytes = ByteArrayOutputStream().also { out ->
            ScannerPdfEngine.exportToA4Pdf(listOf(scannedPage), out)
        }.toByteArray()

        val searchableBytes = ByteArrayOutputStream().also { out ->
            PDDocument.load(pdfBytes).use { doc ->
                PdfBoxSearchableTextOverlay.appendInvisibleTextLayer(
                    document = doc,
                    page = doc.getPage(0),
                    layer = layers.first()
                )
                doc.save(out)
            }
        }.toByteArray()

        PDDocument.load(searchableBytes).use { doc ->
            val extracted = PDFTextStripper().getText(doc)
            assertTrue(extracted.contains("Flipp Scanner Searchable Line"))
        }
    }

    @Test
    fun pdfToTextScreenDisplaysOfflineOcrControlsAndAccessibleTouchTargets() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                PdfToTextScreen(onBack = {})
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Choose PDF").assertExists()
        composeTestRule.onNodeWithTag("choose_file_button").assertHeightIsAtLeast(48.dp)
        composeTestRule.onNodeWithText("Choose Image (JPG / PNG)").assertExists()
        composeTestRule.onNodeWithTag("choose_image_ocr_button").assertHeightIsAtLeast(48.dp)
    }

    private fun defaultTextResult(page: Int, text: String, conf: Float): OcrPageResult =
        defaultTextResultStatic(page, text, conf)

    companion object {
        private fun defaultTextResultStatic(page: Int, text: String, conf: Float): OcrPageResult {
            if (text.isBlank()) {
                return OcrPageResult(pageNumber = page, blocks = emptyList(), averageConfidence = conf, engineName = "Fake")
            }
            val lines = text.lines().mapIndexed { idx, line ->
                val top = (0.08f + idx * 0.08f).coerceAtMost(0.90f)
                OcrRecognizedLine(
                    text = line,
                    bounds = OcrNormalizedBox(0.08f, top, 0.90f, top + 0.05f),
                    confidence = conf,
                    estimatedFontSizePt = 12f
                )
            }
            return OcrPageResult(
                pageNumber = page,
                blocks = listOf(OcrRecognizedBlock(lines, OcrNormalizedBox(0.08f, 0.08f, 0.90f, 0.92f), conf)),
                averageConfidence = conf,
                engineName = "Fake"
            )
        }
    }

    private fun createDocumentSampleBitmap(
        width: Int,
        height: Int,
        bgColor: Int,
        inkColor: Int
    ): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(bgColor)
        val paint = Paint().apply {
            color = inkColor
            style = Paint.Style.FILL
        }
        // Horizontal dark bands simulating crisp printed lines so blank detector sees contrast
        canvas.drawRect(width * 0.1f, height * 0.18f, width * 0.85f, height * 0.25f, paint)
        canvas.drawRect(width * 0.1f, height * 0.35f, width * 0.78f, height * 0.42f, paint)
        canvas.drawRect(width * 0.1f, height * 0.52f, width * 0.65f, height * 0.59f, paint)
        return bmp
    }

    private fun createScannedImagePdf(
        name: String,
        pageCount: Int,
        pageColor: Int,
        drawText: Boolean
    ): File {
        val file = File(tempDir, name)
        PDDocument().use { doc ->
            repeat(pageCount) { idx ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                if (drawText) {
                    val bmp = createDocumentSampleBitmap(480, 680, pageColor, Color.BLACK)
                    try {
                        val pdImg = JPEGFactory.createFromImage(doc, bmp, 0.85f)
                        PDPageContentStream(doc, page).use { cs ->
                            cs.drawImage(pdImg, 36f, 40f, 520f, 750f)
                        }
                    } finally {
                        bmp.recycle()
                    }
                } else {
                    val bmp = Bitmap.createBitmap(200, 280, Bitmap.Config.ARGB_8888).apply { eraseColor(pageColor) }
                    try {
                        val pdImg = JPEGFactory.createFromImage(doc, bmp, 0.80f)
                        PDPageContentStream(doc, page).use { cs ->
                            cs.drawImage(pdImg, 36f, 40f, 520f, 750f)
                        }
                    } finally {
                        bmp.recycle()
                    }
                }
            }
            doc.save(file)
        }
        return file
    }

    private fun createMixedDigitalAndScannedPdf(
        name: String,
        page1Digital: String,
        page3Digital: String
    ): File {
        val file = File(tempDir, name)
        PDDocument().use { doc ->
            // Page 1: digital
            val p1 = PDPage(PDRectangle.A4).also { doc.addPage(it) }
            PDPageContentStream(doc, p1).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 14f)
                cs.newLineAtOffset(54f, 740f)
                cs.showText(page1Digital)
                cs.endText()
            }

            // Page 2: image-only scanned page
            val p2 = PDPage(PDRectangle.A4).also { doc.addPage(it) }
            val scanBmp = createDocumentSampleBitmap(480, 680, Color.WHITE, Color.BLACK)
            try {
                val pdImg = JPEGFactory.createFromImage(doc, scanBmp, 0.85f)
                PDPageContentStream(doc, p2).use { cs ->
                    cs.drawImage(pdImg, 36f, 40f, 520f, 750f)
                }
            } finally {
                scanBmp.recycle()
            }

            // Page 3: digital
            val p3 = PDPage(PDRectangle.A4).also { doc.addPage(it) }
            PDPageContentStream(doc, p3).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 14f)
                cs.newLineAtOffset(54f, 740f)
                cs.showText(page3Digital)
                cs.endText()
            }

            doc.save(file)
        }
        return file
    }

    private fun assertLeftoverScratchClean() {
        val root = File(context.cacheDir, "flipp_scratch_v1")
        if (!root.exists()) return
        val remaining = root.listFiles()?.toList().orEmpty()
        assertTrue("Expected zero leftover scratch directories/files, found: $remaining", remaining.isEmpty())
    }
}
