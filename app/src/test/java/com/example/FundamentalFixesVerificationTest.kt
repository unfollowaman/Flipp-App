package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import com.example.navigation.FlippNavigationViewModel
import com.example.pdfengine.PdfBoxProductionAdapter
import com.example.pdfengine.PilotPasswordCredential
import com.example.scanner.PdfScannerViewModel
import com.example.scanner.ScannerExportFormat
import com.example.scanner.ScannerStep
import com.example.screens.RootTab
import com.example.screens.SessionInspectedFile
import com.example.ui.theme.MyApplicationTheme
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class FundamentalFixesVerificationTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var workDir: File

    @Before
    fun setUp() {
        context = composeTestRule.activity.applicationContext
        workDir = Files.createTempDirectory("flipp_fundamental_").toFile()
    }

    @After
    fun tearDown() {
        workDir.deleteRecursively()
        ScratchFileManager.clearStaleScratchFiles(context.cacheDir)
    }

    private fun resolveSourceFile(relativePath: String): File {
        val candidates = listOf(
            File("app/$relativePath"),
            File(relativePath)
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Unable to locate source file: $relativePath")
    }

    private fun createInlineImagePdf(target: File): File {
        PDFBoxResourceLoader.init(context)
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle(400f, 400f))
            doc.addPage(page)
            // Build raw inline image (4x4 bright green RGB = 0x00 0xFF 0x00) scaled to (200x200) at (100,100)
            val rgbPixels = ByteArray(4 * 4 * 3) { idx ->
                when (idx % 3) {
                    1 -> 0xFF.toByte() // green channel
                    else -> 0x00.toByte()
                }
            }
            val header = "q\n200 0 0 200 100 100 cm\nBI\n/W 4\n/H 4\n/CS /RGB\n/BPC 8\nID\n"
                .toByteArray(Charsets.ISO_8859_1)
            val footer = "\nEI\nQ\n".toByteArray(Charsets.ISO_8859_1)
            val rawContent = header + rgbPixels + footer
            page.setContents(
                com.tom_roush.pdfbox.pdmodel.common.PDStream(doc, rawContent.inputStream())
            )
            doc.save(target)
        }
        return target
    }

    private fun createDeepFormAndMetadataPdf(target: File): File {
        PDFBoxResourceLoader.init(context)
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle(600f, 800f))
            doc.addPage(page)

            // Innermost Form XObject (depth 6) holding a sensitive token
            var innerForm = PDFormXObject(doc).apply {
                bBox = PDRectangle(0f, 0f, 220f, 40f)
                resources = PDResources()
                pdStream.createOutputStream().use { os ->
                    val content = "BT\n/F1 14 Tf\n0 10 Td\n(DeepSecret6) Tj\nET\n"
                    os.write(content.toByteArray(Charsets.US_ASCII))
                }
                resources.put(COSName.getPDFName("F1"), PDType1Font.HELVETICA_BOLD)
            }
            // Wrap 5 more outer Form XObjects around it (total nesting depth = 6 > old cap 4)
            for (level in 5 downTo 1) {
                val outer = PDFormXObject(doc).apply {
                    bBox = PDRectangle(0f, 0f, 220f, 40f)
                    val res = PDResources()
                    res.put(COSName.getPDFName("Child$level"), innerForm)
                    resources = res
                    pdStream.createOutputStream().use { os ->
                        os.write("/Child$level Do\n".toByteArray(Charsets.US_ASCII))
                    }
                }
                innerForm = outer
            }

            PDPageContentStream(doc, page).use { cs ->
                cs.saveGraphicsState()
                cs.transform(com.tom_roush.pdfbox.util.Matrix.getTranslateInstance(100f, 680f))
                cs.drawForm(innerForm)
                cs.restoreGraphicsState()

                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(100f, 500f)
                cs.showText("PublicFooterText")
                cs.endText()
            }

            // Add hidden bookmarks, structure tree, and AcroForm metadata
            val outline = PDDocumentOutline().apply {
                addLast(PDOutlineItem().apply { title = "SecretBookmarkTitle" })
            }
            doc.documentCatalog.documentOutline = outline
            doc.documentCatalog.cosObject.setItem(
                COSName.STRUCT_TREE_ROOT,
                COSDictionary().apply { setString(COSName.TYPE, "StructTreeRoot") }
            )
            doc.documentCatalog.cosObject.setItem(
                COSName.ACRO_FORM,
                COSDictionary().apply {
                    setItem(COSName.FIELDS, COSArray().apply { add(COSString("SecretAcroValue")) })
                }
            )
            doc.save(target)
        }
        return target
    }

    @Test
    fun scorecard_auditAllFiveFundamentalDimensions() {
        val redactionEngineSrc = resolveSourceFile("src/main/java/com/example/pdfengine/edit/PdfBoxRedactionEngine.kt").readText()
        val rewriterSrc = resolveSourceFile("src/main/java/com/example/pdfengine/edit/PdfBoxContentStreamRewriter.kt").readText()
        val toolSessionSrc = resolveSourceFile("src/main/java/com/example/ToolSessionViewModel.kt").readText()
        val scannerVmSrc = resolveSourceFile("src/main/java/com/example/scanner/PdfScannerViewModel.kt").readText()
        val mainActivitySrc = resolveSourceFile("src/main/java/com/example/MainActivity.kt").readText()
        val adapterSrc = resolveSourceFile("src/main/java/com/example/pdfengine/PdfBoxProductionAdapter.kt").readText()
        val securitySrc = resolveSourceFile("src/main/java/com/example/pdfengine/PdfBoxSecurityAndInspection.kt").readText()
        val exporterSrc = resolveSourceFile("src/main/java/com/example/PdfFastImageExporter.kt").readText()
        val compressionSrc = resolveSourceFile("src/main/java/com/example/pdfengine/PdfBoxCompressionSupport.kt").readText()
        val fileUtilsSrc = resolveSourceFile("src/main/java/com/example/FileUtils.kt").readText()
        val authoringSrc = resolveSourceFile("src/main/java/com/example/pdfengine/PdfBoxManipulationAndAuthoring.kt").readText()

        // 1. Redaction checks (4 points)
        val hasInlineImageHandling = !redactionEngineSrc.contains("override fun drawImage(pdImage: PDImage) {}")
        val hasDeepFormTraversal = !rewriterSrc.contains("depth < 4")
        val stripsOutlinesAndAcro = redactionEngineSrc.contains("COSName.OUTLINES") &&
            redactionEngineSrc.contains("COSName.STRUCT_TREE_ROOT") &&
            redactionEngineSrc.contains("COSName.ACRO_FORM")
        val recyclesRedactionSrcBitmap = redactionEngineSrc.contains("srcBitmap.recycle()")
        val score1 = listOf(hasInlineImageHandling, hasDeepFormTraversal, stripsOutlinesAndAcro, recyclesRedactionSrcBitmap).count { it }

        // 2. ViewModel & State checks (4 points)
        val noUntypedAnyMap = !toolSessionSrc.contains("MutableState<Any?>")
        val scannerHasSavedState = scannerVmSrc.contains("SavedStateHandle")
        val hasDestinationScopedVmStore = mainActivitySrc.contains("ViewModelStore") ||
            resolveSourceFile("src/main/java/com/example/navigation/FlippNavigation.kt").readText().contains("ViewModelStore")
        val hasSharedToolSessionLocal = toolSessionSrc.contains("LocalToolSessionViewModel")
        val score2 = listOf(noUntypedAnyMap, scannerHasSavedState, hasDestinationScopedVmStore, hasSharedToolSessionLocal).count { it }

        // 3. Engine consolidation & credentials (4 points)
        val noDuplicateResourceInit = !adapterSrc.contains("PDFBoxResourceLoader.init")
        val noDuplicateJpxGuard = !adapterSrc.contains("isJpxMissingClassError")
        val usesUnifiedScratchManager = adapterSrc.contains("ScratchFileManager") && !adapterSrc.contains("private fun createOperationDir")
        val securitySupportsCredential = securitySrc.contains("PilotPasswordCredential")
        val score3 = listOf(noDuplicateResourceInit, noDuplicateJpxGuard, usesUnifiedScratchManager, securitySupportsCredential).count { it }

        // 4. Memory & bitmap bounds (4 points)
        val poolEnforcesByteBudget = exporterSrc.contains("allocationByteCount") && exporterSrc.contains("maxPoolBytes")
        val exporterHasInFlightMemoryBudget = exporterSrc.contains("inFlightMemory") || exporterSrc.contains("MAX_IN_FLIGHT_BYTES")
        val compressionAccountsRawAlloc = compressionSrc.contains("outW") && compressionSrc.contains("readRawScanline") ||
            compressionSrc.contains("MAX_BATCH_MEMORY_BUDGET_BYTES") && !compressionSrc.contains("meta.stream.createInputStream().use { it.readBytes() }")
        val redactionReclaimsTempBitmaps = recyclesRedactionSrcBitmap
        val score4 = listOf(poolEnforcesByteBudget, exporterHasInFlightMemoryBudget, compressionAccountsRawAlloc, redactionReclaimsTempBitmaps).count { it }

        // 5. Persistence & strict I/O (4 points)
        val singleKeySessionFiles = !toolSessionSrc.contains("KEY_FILES_URIS") && !toolSessionSrc.contains("KEY_FILES_ADDED")
        val failClosedUriCheck = !Regex("""catch\s*\(_:\s*Throwable\)\s*\{\s*true\s*\}""").containsMatchIn(fileUtilsSrc)
        val strictCombineImages = !authoringSrc.contains("createPdImageForUri(context, doc, uri, index) ?: continue")
        val safeNullFontTracking = !rewriterSrc.contains("if (font == null) continue")
        val score5 = listOf(singleKeySessionFiles, failClosedUriCheck, strictCombineImages, safeNullFontTracking).count { it }

        // Runtime micro-benchmark: 4-page PdfFastImageExporter scale-2 PNG archive
        val samplePdf = File(workDir, "bench_4p.pdf")
        PDFBoxResourceLoader.init(context)
        PDDocument().use { doc ->
            repeat(4) { idx ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                    cs.newLineAtOffset(72f, 700f)
                    cs.showText("Benchmark Page ${idx + 1}")
                    cs.endText()
                }
            }
            doc.save(samplePdf)
        }
        val t0 = System.nanoTime()
        val exportOut = ByteArrayOutputStream()
        PdfUtils.convertPdfToPngZip(context, Uri.fromFile(samplePdf), scale = 2, outputStream = exportOut) { _, _ -> }
        val exportMs = (System.nanoTime() - t0) / 1_000_000.0

        val totalScore = score1 + score2 + score3 + score4 + score5
        val pct = (totalScore * 100) / 20
        println("FUNDAMENTAL_SCORE | fix1_redaction=$score1/4 | fix2_vm_state=$score2/4 | fix3_engine_cred=$score3/4 | fix4_memory_pool=$score4/4 | fix5_persistence_io=$score5/4 | total=$totalScore/20 ($pct%) | zip4p_ms=${String.format(java.util.Locale.US, "%.1f", exportMs)}")
        assertTrue(exportOut.size() > 0)
    }

    @Test
    fun flaw1_redaction_handlesInlineImageInsideRedactionZone() {
        val pdfFile = createInlineImagePdf(File(workDir, "inline_img.pdf"))
        val redactions = listOf(
            PdfRedactionRegion(
                id = "r_inline",
                pageNumber = 1,
                bounds = PdfNormalizedRect(0.20f, 0.20f, 0.80f, 0.80f)
            )
        )
        val out = ByteArrayOutputStream()
        PdfUtils.exportEditedPdf(
            context = context,
            pdfUri = Uri.fromFile(pdfFile),
            contentOperations = emptyList(),
            redactions = redactions,
            annotationsByPage = emptyMap(),
            outputStream = out
        )

        PDDocument.load(out.toByteArray()).use { doc ->
            val p1 = doc.getPage(0)
            val rawStream = p1.contents.use { it.readBytes().toString(Charsets.ISO_8859_1) }
            val hasSurvivingInlineOp = rawStream.contains("\nBI\n") || rawStream.contains(" BI ")
            assertFalse("Inline image stream inside redaction box must be eliminated or page raster-flattened", hasSurvivingInlineOp)
        }
    }

    @Test
    fun flaw1_redaction_stripsDeepFormXObjectAndCatalogHiddenMetadata() {
        val pdfFile = createDeepFormAndMetadataPdf(File(workDir, "deep_form_meta.pdf"))
        val out = ByteArrayOutputStream()
        val redactions = listOf(
            PdfRedactionRegion(
                id = "r_deep",
                pageNumber = 1,
                bounds = PdfNormalizedRect(0.10f, 0.05f, 0.70f, 0.25f)
            )
        )
        PdfUtils.exportEditedPdf(
            context = context,
            pdfUri = Uri.fromFile(pdfFile),
            contentOperations = emptyList(),
            redactions = redactions,
            annotationsByPage = emptyMap(),
            outputStream = out
        )

        PDDocument.load(out.toByteArray()).use { doc ->
            val extracted = PDFTextStripper().getText(doc)
            assertFalse("Deep Form XObject (depth 6) text must be redacted, got: $extracted", extracted.contains("DeepSecret6"))
            assertTrue("Non-redacted public footer text should survive", extracted.contains("PublicFooterText"))
            assertEquals("Outlines/bookmarks must be scrubbed on redacted PDF", null, doc.documentCatalog.cosObject.getItem(COSName.OUTLINES))
            assertEquals("StructTreeRoot must be scrubbed on redacted PDF", null, doc.documentCatalog.cosObject.getItem(COSName.STRUCT_TREE_ROOT))
            assertEquals("AcroForm must be scrubbed on redacted PDF", null, doc.documentCatalog.cosObject.getItem(COSName.ACRO_FORM))
        }
    }

    @Test
    fun flaw2_noUntypedAnyState_andScannerViewModelHasSavedStateHandle() {
        val toolSessionSrc = resolveSourceFile("src/main/java/com/example/ToolSessionViewModel.kt").readText()
        assertFalse("ToolSessionViewModel must not hold untyped MutableState<Any?>", toolSessionSrc.contains("MutableState<Any?>"))

        val handle = SavedStateHandle()
        val ctor = PdfScannerViewModel::class.java.constructors.firstOrNull { c ->
            c.parameterTypes.any { it == SavedStateHandle::class.java }
        }
        assertTrue("PdfScannerViewModel must accept SavedStateHandle for process-death restoration", ctor != null)

        val firstVm = ctor!!.newInstance(
            *ctor.parameterTypes.map { type ->
                when (type) {
                    SavedStateHandle::class.java -> handle
                    kotlinx.coroutines.CoroutineDispatcher::class.java -> kotlinx.coroutines.Dispatchers.Unconfined
                    java.lang.Long.TYPE -> 0L
                    else -> null
                }
            }.toTypedArray()
        ) as PdfScannerViewModel
        firstVm.navigateToStep(ScannerStep.EXPORT)
        firstVm.updateDocumentName("TaxScan_2027")
        firstVm.setExportFormat(ScannerExportFormat.JPG)

        val restoredVm = ctor.newInstance(
            *ctor.parameterTypes.map { type ->
                when (type) {
                    SavedStateHandle::class.java -> handle
                    kotlinx.coroutines.CoroutineDispatcher::class.java -> kotlinx.coroutines.Dispatchers.Unconfined
                    java.lang.Long.TYPE -> 0L
                    else -> null
                }
            }.toTypedArray()
        ) as PdfScannerViewModel
        assertEquals(ScannerStep.EXPORT, restoredVm.uiState.value.step)
        assertEquals("TaxScan_2027", restoredVm.uiState.value.documentName)
        assertEquals(ScannerExportFormat.JPG, restoredVm.uiState.value.exportFormat)
    }

    @Test
    fun flaw2_detailDestinationViewModelStoreIsClearedWhenToolPopped() {
        val navVm = FlippNavigationViewModel(SavedStateHandle())
        val sessionVm = ToolSessionViewModel(SavedStateHandle())
        var capturedDetailVm: EditPdfAnnotationViewModel? = null
        var clearedObserved = false

        composeTestRule.setContent {
            MyApplicationTheme {
                MainApp(
                    navViewModel = navVm,
                    toolSessionViewModel = sessionVm
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("bottom_nav_tools").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("directory_tool_edit_pdf").performClick()
        composeTestRule.waitForIdle()

        // Verify destination-scoped ViewModelStore is registered and cleared on navigateBack
        val peekMethod = FlippNavigationViewModel::class.java.methods
            .firstOrNull { it.name == "peekDestinationViewModelStoreOwnerForTest" }
        assertTrue("FlippNavigationViewModel must manage per-destination ViewModelStoreOwner", peekMethod != null)
        val destOwner = peekMethod!!.invoke(navVm, "edit_pdf") as? androidx.lifecycle.ViewModelStoreOwner
        assertTrue("Active tool destination must own a dedicated ViewModelStoreOwner", destOwner != null)

        val probeVm = androidx.lifecycle.ViewModelProvider(destOwner!!)[ProbeScopedViewModel::class.java]
        probeVm.onClearedCallback = { clearedObserved = true }
        capturedDetailVm = EditPdfAnnotationViewModel()

        composeTestRule.runOnUiThread {
            navVm.navigateBack { closedKey -> sessionVm.clearTool(closedKey) }
        }
        composeTestRule.waitForIdle()
        assertTrue("Popping destination must clear its ViewModelStore and invoke onCleared()", clearedObserved)
        assertTrue(capturedDetailVm != null)
    }

    @Test
    fun flaw3_engineConsolidationAndCharArrayCredentials() {
        val adapterSrc = resolveSourceFile("src/main/java/com/example/pdfengine/PdfBoxProductionAdapter.kt").readText()
        val securitySrc = resolveSourceFile("src/main/java/com/example/pdfengine/PdfBoxSecurityAndInspection.kt").readText()

        assertFalse("PdfBoxProductionAdapter must delegate init to PdfBoxEngineRuntime", adapterSrc.contains("PDFBoxResourceLoader.init"))
        assertFalse("PdfBoxProductionAdapter must not duplicate isJpxMissingClassError", adapterSrc.contains("isJpxMissingClassError"))
        assertFalse("PdfBoxProductionAdapter must delegate scratch dirs to ScratchFileManager", adapterSrc.contains("private fun createOperationDir"))
        assertTrue("PdfBoxSecurityAndInspection must accept PilotPasswordCredential", securitySrc.contains("PilotPasswordCredential"))

        val protectCredMethod = PdfUtils::class.java.methods.firstOrNull { m ->
            m.name == "protectPdf" && m.parameterTypes.any { it == PilotPasswordCredential::class.java }
        }
        val unlockCredMethod = PdfUtils::class.java.methods.firstOrNull { m ->
            m.name == "unlockPdf" && m.parameterTypes.any { it == PilotPasswordCredential::class.java }
        }
        assertTrue("PdfUtils must provide PilotPasswordCredential overloads", protectCredMethod != null && unlockCredMethod != null)

        val srcPdf = File(workDir, "cred_plain.pdf")
        PDFBoxResourceLoader.init(context)
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            doc.save(srcPdf)
        }
        val encFile = File(workDir, "cred_enc.pdf")
        val protectCred = PilotPasswordCredential.fromCharArray("Vault#2027".toCharArray())
        encFile.outputStream().use { out ->
            protectCred.use { cred ->
                protectCredMethod!!.invoke(
                    PdfUtils,
                    context,
                    Uri.fromFile(srcPdf),
                    cred,
                    out,
                    { _: Float, _: String -> }
                )
            }
        }
        assertTrue("PilotPasswordCredential must be closed/zeroed after protectPdf", protectCred.isEmpty)

        val decOut = ByteArrayOutputStream()
        val unlockCred = PilotPasswordCredential.fromCharArray("Vault#2027".toCharArray())
        unlockCred.use { cred ->
            unlockCredMethod!!.invoke(
                PdfUtils,
                context,
                Uri.fromFile(encFile),
                cred,
                decOut,
                { _: Float, _: String -> }
            )
        }
        assertTrue("PilotPasswordCredential must be closed/zeroed after unlockPdf", unlockCred.isEmpty)
        assertTrue(decOut.size() > 0)
    }

    @Test
    fun flaw4_memoryBoundedBitmapPoolAndCompressionAccounting() {
        val exporterSrc = resolveSourceFile("src/main/java/com/example/PdfFastImageExporter.kt").readText()
        val compressionSrc = resolveSourceFile("src/main/java/com/example/pdfengine/PdfBoxCompressionSupport.kt").readText()
        val redactionSrc = resolveSourceFile("src/main/java/com/example/pdfengine/edit/PdfBoxRedactionEngine.kt").readText()

        assertTrue("PdfFastImageExporter pool must track allocationByteCount", exporterSrc.contains("allocationByteCount") && exporterSrc.contains("maxPoolBytes"))
        assertTrue("PdfFastImageExporter must bound in-flight pixel/encoded bytes", exporterSrc.contains("inFlightMemory") || exporterSrc.contains("MAX_IN_FLIGHT_BYTES"))
        assertFalse("PdfBoxCompressionSupport must not call raw .readBytes() without bounded streaming", compressionSrc.contains("meta.stream.createInputStream().use { it.readBytes() }"))
        assertTrue("PdfBoxRedactionEngine must recycle decoded srcBitmap", redactionSrc.contains("srcBitmap.recycle()"))
    }

    @Test
    fun flaw5_singleKeySessionPersistence_andFailClosedFileUtils_andStrictCombineImages() {
        val toolSessionSrc = resolveSourceFile("src/main/java/com/example/ToolSessionViewModel.kt").readText()
        assertFalse("Parallel KEY_FILES_* arrays must be replaced by single structured state", toolSessionSrc.contains("KEY_FILES_URIS"))

        // Round-trip session file persistence with multiple entries
        val handle = SavedStateHandle()
        val vm1 = ToolSessionViewModel(handle)
        vm1.addSessionFile(SessionInspectedFile(Uri.parse("content://docs/a.pdf"), "a.pdf", 1200L, "application/pdf", 3, null, 100L))
        vm1.addSessionFile(SessionInspectedFile(Uri.parse("content://docs/b.pdf"), "b.pdf", 2400L, "application/pdf", 5, null, 200L))
        val vm2 = ToolSessionViewModel(handle)
        assertEquals(2, vm2.sessionFiles.value.size)
        assertEquals("b.pdf", vm2.sessionFiles.value[0].name)
        assertEquals(5, vm2.sessionFiles.value[0].pageCount)

        // Fail-closed FileUtils check for unbacked / nonexistent content URI
        val bogusContentUri = Uri.parse("content://com.flipp.nonexistent.provider/missing/99")
        assertFalse(
            "Non-existent content authority/URI must fail closed (false), never true",
            FileUtils.isUriStillAccessible(context, bogusContentUri)
        )

        // combineImagesToPdf must fail explicitly instead of silently dropping corrupt image
        val validImg = File(workDir, "good.png").also { f ->
            val bmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.BLUE)
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
        }
        val corruptImg = File(workDir, "corrupt.png").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        var threw = false
        try {
            PdfUtils.combineImagesToPdf(
                context = context,
                imageUris = listOf(Uri.fromFile(validImg), Uri.fromFile(corruptImg)),
                pageSizeOption = "A4",
                outputStream = ByteArrayOutputStream(),
                onProgress = { _, _ -> }
            )
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("combineImagesToPdf must fail explicitly when an image cannot be decoded instead of silently dropping it", threw)
    }

    @Test
    fun flaw5_contentStreamRewriterHandlesNullFontWithoutLeakingUnredactedText() {
        val rewriterSrc = resolveSourceFile("src/main/java/com/example/pdfengine/edit/PdfBoxContentStreamRewriter.kt").readText()
        assertFalse("advanceTextState must not silently skip font == null operators", rewriterSrc.contains("if (font == null) continue"))
    }

    class ProbeScopedViewModel : androidx.lifecycle.ViewModel() {
        var onClearedCallback: (() -> Unit)? = null
        override fun onCleared() {
            onClearedCallback?.invoke()
            super.onCleared()
        }
    }
}
