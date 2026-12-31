package com.example

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.ocr.OfflineOcrEngine
import com.example.ocr.OfflineOcrRegistry
import com.example.ocr.OcrNormalizedBox
import com.example.ocr.OcrPageResult
import com.example.ocr.OcrRecognizedBlock
import com.example.ocr.OcrRecognizedLine
import com.example.pdfengine.PdfBoxCompressionSupport
import com.example.scanner.PdfScannerViewModel
import com.example.scanner.ScannedPage
import com.example.scanner.ScannedPageSource
import com.example.scanner.ScannerExportFormat
import com.example.scanner.ui.ScannerExportView
import com.example.screens.FilesHubScreen
import com.example.screens.SessionInspectedFile
import com.example.ui.components.StitchInlineProgressCard
import com.example.ui.theme.MyApplicationTheme
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runInterruptible
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class P0P1P2RemediationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @After
    fun resetGlobalState() {
        OfflineOcrRegistry.reset()
        PdfBitmapCache.clearAll()
        Thread.interrupted()
    }

    @Test
    fun toolWorkflowHost_cancelProcessing_cancelsJobInvokesHookAndResetsStage() {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val host = ToolWorkflowHost(
                toolKey = "compress_pdf",
                scope = scope,
                savedStateHandle = SavedStateHandle(),
                initialStage = 2
            )
            host.stage = 3
            host.progressController.begin(0.35f, "Working...", "Running")

            val started = CountDownLatch(1)
            val hookCalled = CountDownLatch(1)
            val interrupted = CountDownLatch(1)
            val tokenBefore = host.launchWork(onCancel = { hookCalled.countDown() }) {
                try {
                    runInterruptible {
                        started.countDown()
                        Thread.sleep(5_000L)
                    }
                } catch (e: CancellationException) {
                    interrupted.countDown()
                    throw e
                }
            }

            assertTrue("Worker should enter blocking I/O", started.await(2, TimeUnit.SECONDS))
            assertTrue(host.hasActiveJob)
            host.cancelProcessing(hasSelectedInput = true)

            assertTrue("onCancel hook must be invoked", hookCalled.await(2, TimeUnit.SECONDS))
            assertTrue("Blocking I/O should be interrupted promptly", interrupted.await(2, TimeUnit.SECONDS))
            assertFalse(host.isCurrentRun(tokenBefore))
            assertFalse(host.hasActiveJob)
            assertEquals(2, host.stage)
            assertEquals(0f, host.progressController.progress, 0.001f)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun cooperativeInterruption_abortsCompressionAndImageExportPromptly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PDFBoxResourceLoader.init(context)

        val srcPdf = File.createTempFile("interrupt_src_", ".pdf").apply { deleteOnExit() }
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(48f, 700f)
                cs.showText("Interruptible document page")
                cs.endText()
            }
            doc.save(srcPdf)
        }

        try {
            Thread.currentThread().interrupt()
            assertThrows(CancellationException::class.java) {
                PdfBoxCompressionSupport.compress(
                    context = context,
                    pdfUri = Uri.fromFile(srcPdf),
                    level = "RECOMMENDED",
                    outputStream = ByteArrayOutputStream()
                )
            }
        } finally {
            Thread.interrupted()
        }

        try {
            Thread.currentThread().interrupt()
            assertThrows(CancellationException::class.java) {
                PdfFastImageExporter.exportToZipStream(
                    context = context,
                    pdfUri = Uri.fromFile(srcPdf),
                    format = "PNG",
                    scale = 1,
                    pageRange = null,
                    outputStream = ByteArrayOutputStream(),
                    entryNameProvider = { idx -> "page_$idx.png" },
                    onProgress = { _, _ -> }
                )
            }
        } finally {
            Thread.interrupted()
        }
    }

    @Test
    fun flippApplication_trimMemoryAndLowMemory_clearBitmapCaches() {
        val app = ApplicationProvider.getApplicationContext<Context>() as FlippApplication
        val uri = Uri.parse("content://com.example.docs/sample.pdf")
        val thumb = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        PdfBitmapCache.putThumbnailBitmap(
            uri = uri,
            pageIndex = 0,
            maxThumbEdge = PdfBitmapCache.COMPACT_HUB_THUMB_EDGE,
            bitmap = thumb
        )
        assertNotNull(
            PdfBitmapCache.getCachedThumbnailBitmap(
                uri,
                0,
                PdfBitmapCache.COMPACT_HUB_THUMB_EDGE
            )
        )

        app.onLowMemory()
        assertNull(
            PdfBitmapCache.getCachedThumbnailBitmap(
                uri,
                0,
                PdfBitmapCache.COMPACT_HUB_THUMB_EDGE
            )
        )

        PdfBitmapCache.putThumbnailBitmap(
            uri = uri,
            pageIndex = 0,
            maxThumbEdge = PdfBitmapCache.COMPACT_HUB_THUMB_EDGE,
            bitmap = thumb
        )
        @Suppress("DEPRECATION")
        app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        assertNull(
            PdfBitmapCache.getCachedThumbnailBitmap(
                uri,
                0,
                PdfBitmapCache.COMPACT_HUB_THUMB_EDGE
            )
        )
        thumb.recycle()
    }

    @Test
    fun strictInitialUriValidation_surfacesStage5ErrorForEncryptedOrCorruptPdfs() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PDFBoxResourceLoader.init(context)

        val encryptedFile = File.createTempFile("locked_initial_", ".pdf").apply { deleteOnExit() }
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            val policy = StandardProtectionPolicy("owner123", "user123", AccessPermission()).apply {
                encryptionKeyLength = 128
            }
            doc.protect(policy)
            doc.save(encryptedFile)
        }
        val lockedUri = Uri.fromFile(encryptedFile)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                CompressPdfScreen(onBack = {}, initialUri = lockedUri)
            }
        }
        composeTestRule.waitUntil(timeoutMillis = 10_000L) {
            composeTestRule.onAllNodesWithTag("tool_error_card").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("tool_error_card").assertIsDisplayed()
        assertTrue(
            composeTestRule.onAllNodesWithTag("compress_action_button").fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun splitPdfScreen_corruptInitialUri_transitionsDirectlyToStage5Error() {
        val corruptFile = File.createTempFile("corrupt_split_", ".pdf").apply {
            deleteOnExit()
            writeText("BAD_PDF_DATA")
        }
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                SplitPdfScreen(onBack = {}, initialUri = Uri.fromFile(corruptFile))
            }
        }
        composeTestRule.waitUntil(timeoutMillis = 10_000L) {
            composeTestRule.onAllNodesWithTag("tool_error_card").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("tool_error_card").assertIsDisplayed()
    }

    @Test
    fun normalizeSignatureStrokes_preservesSquareAspectRatioWithoutSquash() {
        val squareStroke = listOf(
            listOf(Offset(100f, 100f), Offset(200f, 200f))
        )
        val mapped = normalizeSignatureStrokes(
            strokes = squareStroke,
            sourceWidth = 400f,
            sourceHeight = 400f,
            targetWidth = 400f,
            targetHeight = 160f
        )
        val p0 = mapped[0][0]
        val p1 = mapped[0][1]
        val dx = abs(p1.x - p0.x)
        val dy = abs(p1.y - p0.y)
        assertEquals("Diagonal stroke should remain 1:1 without horizontal stretch", dx, dy, 0.01f)
    }

    @Test
    fun stitchInlineProgressCard_resetsMonotonicLatchOnOperationKeyChangeAndShowsCancel() {
        var opKey by mutableStateOf("op_1")
        var pct by mutableFloatStateOf(0.82f)
        var cancelled = false

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                StitchInlineProgressCard(
                    label = "Processing...",
                    progress = pct,
                    detail = "Locally on device",
                    operationKey = opKey,
                    onCancel = { cancelled = true }
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("82%").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tool_cancel_button")
            .assertHeightIsAtLeast(48.dp)
            .assertIsDisplayed()

        // New operation starts at 15%: monotonic latch must reset rather than stay pinned at 82%
        composeTestRule.runOnIdle {
            opKey = "op_2"
            pct = 0.15f
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("15%").assertIsDisplayed()

        composeTestRule.onNodeWithTag("tool_cancel_button").performClick()
        assertTrue(cancelled)
    }

    @Test
    fun scannerExport_optInSearchableOcr_defaultsFastAndEmbedsTextOnlyWhenEnabled() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PDFBoxResourceLoader.init(context)

        var ocrCalls = 0
        val fakeOcrEngine = object : OfflineOcrEngine {
            override val engineId: String = "fake_test_ocr"
            override val displayName: String = "FakeTestOCR"
            override val isAvailable: Boolean = true
            override fun recognizePage(
                pageNumber: Int,
                pageBitmap: Bitmap,
                pageWidthPt: Float,
                pageHeightPt: Float
            ): OcrPageResult {
                ocrCalls += 1
                return OcrPageResult(
                    pageNumber = pageNumber,
                    blocks = listOf(
                        OcrRecognizedBlock(
                            lines = listOf(
                                OcrRecognizedLine(
                                    text = "FLIPP_SEARCHABLE_SCAN_TOKEN",
                                    bounds = OcrNormalizedBox(0.1f, 0.2f, 0.8f, 0.26f),
                                    confidence = 0.95f,
                                    estimatedFontSizePt = 14f
                                )
                            ),
                            bounds = OcrNormalizedBox(0.1f, 0.2f, 0.8f, 0.26f),
                            confidence = 0.95f
                        )
                    ),
                    averageConfidence = 0.95f,
                    engineName = displayName
                )
            }
        }
        OfflineOcrRegistry.register(fakeOcrEngine)

        val vm = PdfScannerViewModel(
            ioDispatcher = Dispatchers.Unconfined,
            computeDispatcher = Dispatchers.Unconfined
        )
        vm.attachApplicationContext(context)
        val op = vm.ensureSessionOperation(context.cacheDir)
        val imgFile = File(op.directory, "ocr_toggle_page.png")
        Bitmap.createBitmap(400, 550, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
            FileOutputStream(imgFile).use { out -> compress(Bitmap.CompressFormat.PNG, 100, out) }
            recycle()
        }
        vm.insertOrReplacePage(
            ScannedPage(
                id = "scan-ocr-1",
                source = ScannedPageSource.ImageFile(imgFile),
                sourceLabel = "Page 1"
            ),
            replacingId = null,
            openEdit = false
        )

        // 1. Default state: makeSearchablePdf is false -> fast image-only PDF, zero OCR invocations
        assertFalse(vm.uiState.value.makeSearchablePdf)
        var fastResult: com.example.scanner.PreparedExportResult? = null
        vm.prepareExport(context.cacheDir) { fastResult = it }
        composeTestRule.waitUntil(timeoutMillis = 10_000L) {
            fastResult != null || vm.uiState.value.errorMessage != null
        }
        assertNull(vm.uiState.value.errorMessage)
        val verifiedFastResult = checkNotNull(fastResult)
        assertFalse(verifiedFastResult.isSearchable)
        assertEquals(0, ocrCalls)

        // 2. Opt-in enabled: makeSearchablePdf = true -> runs offline OCR & appends invisible text layer
        vm.setMakeSearchablePdf(true)
        assertTrue(vm.uiState.value.makeSearchablePdf)
        var ocrResult: com.example.scanner.PreparedExportResult? = null
        vm.prepareExport(context.cacheDir) { ocrResult = it }
        composeTestRule.waitUntil(timeoutMillis = 10_000L) {
            ocrResult != null || vm.uiState.value.errorMessage != null
        }
        assertNull(vm.uiState.value.errorMessage)
        val verifiedOcrResult = checkNotNull(ocrResult)
        assertTrue(verifiedOcrResult.isSearchable)
        assertEquals(1, ocrCalls)

        PDDocument.load(verifiedOcrResult.primaryFile).use { doc ->
            val extracted = PDFTextStripper().getText(doc)
            assertTrue(
                "Expected invisible OCR token in exported PDF, got: '$extracted'",
                extracted.contains("FLIPP_SEARCHABLE_SCAN_TOKEN")
            )
        }
        vm.resetSession()
    }

    @Test
    fun scannerExportView_rendersSearchableToggleOnlyForPdfAndFiresCallback() {
        val page = ScannedPage(
            id = "p1",
            source = ScannedPageSource.ImageFile(File("/tmp/nonexistent.png")),
            sourceLabel = "Scan 1"
        )
        var format by mutableStateOf(ScannerExportFormat.PDF)
        var searchable by mutableStateOf(false)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                ScannerExportView(
                    pages = listOf(page),
                    documentName = "Scan_Test",
                    exportFormat = format,
                    makeSearchablePdf = searchable,
                    preparedExport = null,
                    statusMessage = null,
                    onBack = {},
                    onDocumentNameChange = {},
                    onExportFormatChange = { format = it },
                    onMakeSearchablePdfChange = { searchable = it },
                    onSaveToDevice = {},
                    onShareDocument = {},
                    onShareIndividualPage = {},
                    onStartNewScan = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("scanner_searchable_pdf_toggle")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsOff()
            .performClick()
        assertTrue(searchable)

        composeTestRule.runOnIdle { format = ScannerExportFormat.JPG }
        composeTestRule.waitForIdle()
        assertTrue(
            composeTestRule.onAllNodesWithTag("scanner_searchable_pdf_toggle")
                .fetchSemanticsNodes()
                .isEmpty()
        )
    }

    @Test
    fun filesHub_autoTrackedSessionFilesSupportClearHistoryButton() {
        val vm = ToolSessionViewModel(SavedStateHandle())
        val sampleUri = Uri.parse("content://com.example.docs/exported_invoice.pdf")
        vm.addSessionFile(
            SessionInspectedFile(
                uri = sampleUri,
                name = "exported_invoice.pdf",
                sizeBytes = 4096L,
                mimeType = "application/pdf",
                pageCount = 3,
                thumbnail = null
            )
        )

        composeTestRule.setContent {
            val files by vm.sessionFiles.collectAsStateWithLifecycle()
            MyApplicationTheme(darkTheme = true) {
                FilesHubScreen(
                    sessionFiles = files,
                    onFileInspected = vm::addSessionFile,
                    onRemoveFile = vm::removeSessionFile,
                    onClearSessionFiles = vm::clearSessionFiles
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("exported_invoice.pdf").assertExists()
        composeTestRule.onNodeWithTag("files_clear_history_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_clear_history_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dismiss_clear_history_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, vm.sessionFiles.value.size)

        composeTestRule.onNodeWithTag("files_clear_history_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_clear_history_button").performClick()
        composeTestRule.waitForIdle()
        assertTrue(vm.sessionFiles.value.isEmpty())
        assertTrue(
            composeTestRule.onAllNodesWithTag("files_clear_history_button")
                .fetchSemanticsNodes()
                .isEmpty()
        )
    }
}
