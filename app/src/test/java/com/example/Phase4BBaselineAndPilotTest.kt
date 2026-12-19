package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.pdfengine.ItextGProductionAdapter
import com.example.pdfengine.PdfBoxProductionAdapter
import com.example.pdfengine.PdfEnginePilotFlags
import com.example.pdfengine.PdfEnginePilotSelector
import com.example.pdfengine.PilotPasswordCredential
import com.example.pdfengine.PilotPdfOperation
import com.example.pdfengine.ProductionPdfBackend
import com.example.pdfengine.ProductionPdfEngineRouter
import com.example.pdfengine.ProductionPdfResult
import com.itextpdf.text.Document
import com.itextpdf.text.Image as ItextImage
import com.itextpdf.text.PageSize
import com.itextpdf.text.Paragraph
import com.itextpdf.text.Rectangle
import com.itextpdf.text.pdf.PdfDictionary
import com.itextpdf.text.pdf.PdfName
import com.itextpdf.text.pdf.PdfNumber
import com.itextpdf.text.pdf.PdfReader
import com.itextpdf.text.pdf.PdfStamper
import com.itextpdf.text.pdf.PdfWriter
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import kotlinx.coroutines.CancellationException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.system.measureNanoTime

/**
 * Reproducible Phase 4B.0 production baseline (all 12 fixture classes) and
 * Phase 4B.1 safe PdfBox-Android pilot verification suite.
 *
 * NOTE: Measures JVM/Robolectric SDK 34 behavior only — NOT physical Android ART runtime.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase4BBaselineAndPilotTest {

    private lateinit var context: Context
    private lateinit var workDir: File
    private lateinit var fixtures: BaselineFixtures

    private data class BaselineFixtures(
        val singlePageText: File,
        val multiPage20: File,
        val imageHeavy8: File,
        val scanned10: File,
        val hindiUnicode: File?,
        val hindiFontUsed: String?,
        val rotatedCropped: File,
        val encryptedR5: File,
        val encryptedR6: File,
        val corrupted: File,
        val largeDoc50: File,
        val objStmDoc: File,
        val unusualSizes: File
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        workDir = Files.createTempDirectory("flipp_phase4b_").toFile()
        fixtures = generateFixtures(File(workDir, "fixtures"))
    }

    @After
    fun tearDown() {
        workDir.deleteRecursively()
        File(context.cacheDir, PdfBoxProductionAdapter.DEFAULT_SCRATCH_SUBDIR).deleteRecursively()
    }

    private fun sha256Hex(file: File): String = sha256Hex(file.readBytes())

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun createTextPdf(target: File, pages: List<String>, pageSize: Rectangle = PageSize.A4): File {
        FileOutputStream(target).use { out ->
            val doc = Document(pageSize)
            PdfWriter.getInstance(doc, out)
            doc.open()
            pages.forEachIndexed { idx, line ->
                if (idx > 0) doc.newPage()
                doc.add(Paragraph(line))
            }
            doc.close()
        }
        return target
    }

    private fun createImageHeavyPdf(target: File, pageCount: Int, width: Int, height: Int, quality: Int): File {
        FileOutputStream(target).use { out ->
            val doc = Document(PageSize.A4)
            PdfWriter.getInstance(doc, out)
            doc.open()
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val paint = Paint()
            try {
                for (i in 0 until pageCount) {
                    if (i > 0) doc.newPage()
                    canvas.drawColor(Color.rgb(245, 240, 225))
                    paint.color = Color.rgb((i * 31) % 220, (i * 57) % 200, 180)
                    canvas.drawRect(30f, 30f, (width - 30).toFloat(), (height - 30).toFloat(), paint)
                    paint.color = Color.BLACK
                    paint.textSize = 42f
                    canvas.drawText("Flipp 4B Page ${i + 1}", 80f, 140f, paint)
                    val jpgOut = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.JPEG, quality, jpgOut)
                    val img = ItextImage.getInstance(jpgOut.toByteArray())
                    img.scaleToFit(PageSize.A4.width - 72f, PageSize.A4.height - 72f)
                    doc.add(img)
                }
            } finally {
                bmp.recycle()
                doc.close()
            }
        }
        return target
    }

    private fun createUnicodeHindiPdf(target: File): Pair<File?, String?> {
        val devanagariFont = listOf(
            "/usr/local/share/android-cli/packs/1.1.17123800/preview/layoutlib/data/fonts/NotoSansDevanagari-VF.ttf",
            "/usr/share/fonts/truetype/noto/NotoSansDevanagari-Regular.ttf",
            "/system/fonts/NotoSansDevanagari-Regular.ttf"
        ).map(::File).firstOrNull { it.isFile } ?: return null to null
        val latinFont = File("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf").takeIf { it.isFile }
            ?: return null to null

        PDFBoxResourceLoader.init(context.applicationContext)
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            val lFont = PDType0Font.load(doc, latinFont)
            val hFont = PDType0Font.load(doc, devanagariFont)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(lFont, 14f)
                cs.newLineAtOffset(50f, 760f)
                cs.showText(LATIN_EXTENDED_SAMPLE)
                cs.endText()
                cs.beginText()
                cs.setFont(hFont, 14f)
                cs.newLineAtOffset(50f, 720f)
                cs.showText(HINDI_SAMPLE)
                cs.endText()
            }
            doc.save(target)
        }
        return target to "${latinFont.name} + ${devanagariFont.name}"
    }

    private fun createRotatedCroppedPdf(source: File, target: File): File {
        val reader = PdfReader(source.readBytes())
        try {
            FileOutputStream(target).use { out ->
                val stamper = PdfStamper(reader, out)
                val rotations = listOf(0, 90, 180, 270)
                for (p in 1..reader.numberOfPages) {
                    val pageDict: PdfDictionary = reader.getPageN(p)
                    pageDict.put(PdfName.ROTATE, PdfNumber(rotations[(p - 1) % rotations.size]))
                    pageDict.put(PdfName.CROPBOX, com.itextpdf.text.pdf.PdfArray(floatArrayOf(20f, 20f, 520f, 700f)))
                }
                stamper.close()
            }
        } finally {
            reader.close()
        }
        return target
    }

    private fun createUnusualSizesPdf(target: File): File {
        FileOutputStream(target).use { out ->
            val doc = Document(PageSize.LETTER)
            PdfWriter.getInstance(doc, out)
            doc.open()
            doc.add(Paragraph("Page 1: Letter 612x792"))
            doc.setPageSize(PageSize.LEGAL)
            doc.newPage()
            doc.add(Paragraph("Page 2: Legal 612x1008"))
            doc.setPageSize(Rectangle(226f, 840f)) // Narrow receipt
            doc.newPage()
            doc.add(Paragraph("Page 3: Narrow Receipt 226x840"))
            doc.setPageSize(Rectangle(1224f, 792f)) // Tabloid landscape
            doc.newPage()
            doc.add(Paragraph("Page 4: Tabloid Wide 1224x792"))
            doc.close()
        }
        return target
    }

    private fun encryptItextR5(source: File, target: File, password: String): File {
        val reader = PdfReader(source.readBytes())
        try {
            FileOutputStream(target).use { out ->
                val stamper = PdfStamper(reader, out)
                stamper.setEncryption(
                    password.toByteArray(),
                    password.toByteArray(),
                    PdfWriter.ALLOW_PRINTING or PdfWriter.ALLOW_COPY,
                    PdfWriter.ENCRYPTION_AES_256
                )
                stamper.close()
            }
        } finally {
            reader.close()
        }
        return target
    }

    private fun encryptPdfBoxR6(source: File, target: File, password: String): File {
        PDFBoxResourceLoader.init(context.applicationContext)
        PDDocument.load(source).use { doc ->
            val ap = AccessPermission().apply { setCanPrint(true); setCanExtractContent(true) }
            val spp = StandardProtectionPolicy(password, password, ap).apply { encryptionKeyLength = 256 }
            doc.protect(spp)
            doc.save(target)
        }
        return target
    }

    private fun compressItextObjStm(source: File, target: File): File {
        FileOutputStream(target).use { out ->
            PdfUtils.compressPdf(context, Uri.fromFile(source), "RECOMMENDED", out)
        }
        return target
    }

    private fun generateFixtures(dir: File): BaselineFixtures {
        dir.mkdirs()
        val single = createTextPdf(
            File(dir, "01_single_text.pdf"),
            listOf("Flipp Phase 4B single-page English baseline document.")
        )
        val multi20 = createTextPdf(
            File(dir, "02_multipage_20.pdf"),
            (1..20).map { i -> "PAGE_MARKER_${i.toString().padStart(2, '0')} — " + "Flipp baseline content line. ".repeat(12) }
        )
        val image8 = createImageHeavyPdf(File(dir, "03_image_heavy_8.pdf"), 8, 800, 600, 88)
        val scanned10 = createImageHeavyPdf(File(dir, "04_scanned_10.pdf"), 10, 1200, 1600, 85)
        val (hindiFile, fontUsed) = createUnicodeHindiPdf(File(dir, "05_hindi_unicode.pdf"))
        val rotSource = createTextPdf(
            File(dir, "06_rot_src.pdf"),
            (1..4).map { "Rotated page $it" }
        )
        val rotated = createRotatedCroppedPdf(rotSource, File(dir, "06_rotated_cropped.pdf"))
        val encR5 = encryptItextR5(single, File(dir, "07_encrypted_r5.pdf"), TEST_PASSWORD)
        val encR6 = encryptPdfBoxR6(single, File(dir, "08_encrypted_r6.pdf"), TEST_PASSWORD)
        val corrupt = File(dir, "09_corrupted.pdf").apply {
            writeBytes("%PDF-1.7\nCORRUPTED_TRUNCATED_STREAM".toByteArray())
        }
        val large50 = createTextPdf(
            File(dir, "10_large_50.pdf"),
            (1..50).map { i -> "LARGE_PAGE_${i.toString().padStart(2, '0')} — " + "Offline PDF processing line. ".repeat(20) }
        )
        val objStm = compressItextObjStm(multi20, File(dir, "11_objstm_compressed.pdf"))
        val unusual = createUnusualSizesPdf(File(dir, "12_unusual_sizes.pdf"))

        return BaselineFixtures(
            singlePageText = single,
            multiPage20 = multi20,
            imageHeavy8 = image8,
            scanned10 = scanned10,
            hindiUnicode = hindiFile,
            hindiFontUsed = fontUsed,
            rotatedCropped = rotated,
            encryptedR5 = encR5,
            encryptedR6 = encR6,
            corrupted = corrupt,
            largeDoc50 = large50,
            objStmDoc = objStm,
            unusualSizes = unusual
        )
    }

    @Test
    fun phase4B0_baselineRecordsAll12FixturesAcrossItextAndPdfBox() {
        val itext = ItextGProductionAdapter()
        val pdfBox = PdfBoxProductionAdapter()
        val goodPw = PilotPasswordCredential.fromTempString(TEST_PASSWORD)
        try {
            val allPlain = listOf(
                "01_single_text" to fixtures.singlePageText,
                "02_multipage_20" to fixtures.multiPage20,
                "03_image_heavy_8" to fixtures.imageHeavy8,
                "04_scanned_10" to fixtures.scanned10,
                "06_rotated_cropped" to fixtures.rotatedCropped,
                "10_large_50" to fixtures.largeDoc50,
                "11_objstm_compressed" to fixtures.objStmDoc,
                "12_unusual_sizes" to fixtures.unusualSizes
            )

            for ((label, file) in allPlain) {
                val uri = Uri.fromFile(file)
                val hash = sha256Hex(file).take(16)
                val iMetaRes = itext.inspectMetadata(context, uri)
                val bMetaRes = pdfBox.inspectMetadata(context, uri)
                assertTrue("iText inspect failed on $label: $iMetaRes", iMetaRes is ProductionPdfResult.Success)
                assertTrue("PdfBox inspect failed on $label: $bMetaRes", bMetaRes is ProductionPdfResult.Success)
                val iMeta = (iMetaRes as ProductionPdfResult.Success).value
                val bMeta = (bMetaRes as ProductionPdfResult.Success).value
                assertEquals("Page count mismatch on $label", iMeta.pageCount, bMeta.pageCount)

                val iMs = measureNanoTime { itext.extractText(context, uri) } / 1_000_000L
                val bMs = measureNanoTime { pdfBox.extractText(context, uri) } / 1_000_000L
                println("[4B0_BASE] $label | bytes=${file.length()} | sha256=$hash.. | pages=${iMeta.pageCount} | iExtractMs=$iMs | bExtractMs=$bMs | producer=${iMeta.producer}")
            }

            // Compression baseline on existing iTextG PdfUtils.compressPdf
            val compTargets = listOf(
                "02_multipage_20" to fixtures.multiPage20,
                "04_scanned_10" to fixtures.scanned10,
                "10_large_50" to fixtures.largeDoc50,
                "11_objstm_compressed" to fixtures.objStmDoc
            )
            for ((label, file) in compTargets) {
                val outBytes = ByteArrayOutputStream()
                val ms = measureNanoTime {
                    PdfUtils.compressPdf(context, Uri.fromFile(file), "RECOMMENDED", outBytes)
                } / 1_000_000L
                val deltaPct = (outBytes.size() - file.length()) * 100.0 / file.length()
                println("[4B0_COMPRESS] $label | in=${file.length()}B | out=${outBytes.size()}B (${String.format("%.2f", deltaPct)}%) | ms=$ms | outSha=${sha256Hex(outBytes.toByteArray()).take(16)}..")
            }

            // Unusual page dimensions parity
            val unusualBox = (pdfBox.inspectMetadata(context, Uri.fromFile(fixtures.unusualSizes)) as ProductionPdfResult.Success).value
            assertEquals(226f, unusualBox.pages[2].mediaWidthPt, 1f)
            assertEquals(840f, unusualBox.pages[2].mediaHeightPt, 1f)
            assertEquals(1224f, unusualBox.pages[3].mediaWidthPt, 1f)

            // Rotated pages parity
            val rotI = (itext.inspectMetadata(context, Uri.fromFile(fixtures.rotatedCropped)) as ProductionPdfResult.Success).value
            val rotB = (pdfBox.inspectMetadata(context, Uri.fromFile(fixtures.rotatedCropped)) as ProductionPdfResult.Success).value
            assertEquals(listOf(0, 90, 180, 270), rotI.pages.map { it.rotationDegrees })
            assertEquals(listOf(0, 90, 180, 270), rotB.pages.map { it.rotationDegrees })

            // Encryption baseline (read-only inspection)
            val r5I = itext.inspectMetadata(context, Uri.fromFile(fixtures.encryptedR5), goodPw)
            val r5B = pdfBox.inspectMetadata(context, Uri.fromFile(fixtures.encryptedR5), goodPw)
            val r6I = itext.inspectMetadata(context, Uri.fromFile(fixtures.encryptedR6), goodPw)
            val r6B = pdfBox.inspectMetadata(context, Uri.fromFile(fixtures.encryptedR6), goodPw)
            assertEquals(5, (r5I as ProductionPdfResult.Success).value.encryptionRevision)
            assertEquals(5, (r5B as ProductionPdfResult.Success).value.encryptionRevision)
            assertTrue(r6I is ProductionPdfResult.Failure && r6I.error == PdfOperationError.UnsupportedEncryption)
            assertEquals(6, (r6B as ProductionPdfResult.Success).value.encryptionRevision)
            println("[4B0_CRYPTO] R5(iText=V${r5I.value.encryptionVersion}/R${r5I.value.encryptionRevision}, box=V${r5B.value.encryptionVersion}/R${r5B.value.encryptionRevision}) | R6(iText=UnsupportedEncryption, box=V${r6B.value.encryptionVersion}/R${r6B.value.encryptionRevision})")

            // Corrupted baseline
            val corruptI = itext.inspectMetadata(context, Uri.fromFile(fixtures.corrupted))
            val corruptB = pdfBox.inspectMetadata(context, Uri.fromFile(fixtures.corrupted))
            assertTrue(corruptI is ProductionPdfResult.Failure && corruptI.error == PdfOperationError.CorruptedDocument)
            assertTrue(corruptB is ProductionPdfResult.Failure && corruptB.error == PdfOperationError.CorruptedDocument)
            println("[4B0_CORRUPT] iText=${(corruptI as ProductionPdfResult.Failure).error} | box=${(corruptB as ProductionPdfResult.Failure).error}")

            // Hindi Unicode extraction (NOT visual GSUB font shaping)
            val hindiFile = fixtures.hindiUnicode
            println("[4B0_HINDI] font=${fixtures.hindiFontUsed} present=${hindiFile != null}")
            if (hindiFile != null) {
                val iHindi = (itext.extractText(context, Uri.fromFile(hindiFile)) as ProductionPdfResult.Success).value
                val bHindi = (pdfBox.extractText(context, Uri.fromFile(hindiFile)) as ProductionPdfResult.Success).value
                val iOk = iHindi.contains("नमस्ते") && iHindi.contains("हिन्दी")
                val bOk = bHindi.contains("नमस्ते") && bHindi.contains("हिन्दी")
                val bLatin = bHindi.contains("café") && bHindi.contains("€100")
                println("[4B0_HINDI_RESULT] iTextHindi=$iOk boxHindi=$bOk boxLatin=$bLatin (extraction only; NOT GSUB shaping)")
                assertTrue(bOk && bLatin)
            }
        } finally {
            goodPw.close()
        }
    }

    @Test
    fun phase4B1_pilotFlagDefaultsToFalseAndNeverInitializesPdfBox() {
        assertFalse(PdfEnginePilotFlags.DEFAULT_PDFBOX_PILOT_ENABLED)
        assertFalse(PdfEnginePilotFlags.PRODUCTION_DEFAULT.pdfBoxPilotEnabled)
        assertEquals(
            ProductionPdfBackend.ITEXTG,
            PdfEnginePilotSelector.selectBackend(PilotPdfOperation.INSPECT_METADATA)
        )
        assertEquals(
            ProductionPdfBackend.ITEXTG,
            PdfEnginePilotSelector.selectBackend(PilotPdfOperation.EXTRACT_TEXT)
        )

        val pdfBoxAdapter = PdfBoxProductionAdapter()
        val router = ProductionPdfEngineRouter(pdfBoxAdapter = pdfBoxAdapter)
        val res = router.inspectMetadata(context, Uri.fromFile(fixtures.singlePageText))
        assertTrue(res is ProductionPdfResult.Success)
        assertEquals(ProductionPdfBackend.ITEXTG, (res as ProductionPdfResult.Success).backend)
        assertFalse("PdfBox must stay uninitialized when pilot flag is false", pdfBoxAdapter.isInitialized)
    }

    @Test
    fun phase4B1_explicitlyEnabledFlagRoutesApprovedOpsAndNeverSilentlyFallsBack() {
        val enabledFlags = PdfEnginePilotFlags(pdfBoxPilotEnabled = true)
        val pdfBoxAdapter = PdfBoxProductionAdapter()
        val router = ProductionPdfEngineRouter(flags = enabledFlags, pdfBoxAdapter = pdfBoxAdapter)

        assertEquals(ProductionPdfBackend.PDFBOX_ANDROID, router.resolveBackend(PilotPdfOperation.INSPECT_METADATA))
        assertEquals(ProductionPdfBackend.PDFBOX_ANDROID, router.resolveBackend(PilotPdfOperation.EXTRACT_TEXT))

        val extract = router.extractText(context, Uri.fromFile(fixtures.multiPage20))
        assertTrue(extract is ProductionPdfResult.Success)
        assertEquals(ProductionPdfBackend.PDFBOX_ANDROID, (extract as ProductionPdfResult.Success).backend)
        assertTrue(extract.value.contains("PAGE_MARKER_01") && extract.value.contains("PAGE_MARKER_20"))
        assertTrue(pdfBoxAdapter.isInitialized)

        // Failure on PdfBox must NOT silently fall back to iTextG
        val corruptRes = router.inspectMetadata(context, Uri.fromFile(fixtures.corrupted))
        assertTrue(corruptRes is ProductionPdfResult.Failure)
        assertEquals(ProductionPdfBackend.PDFBOX_ANDROID, (corruptRes as ProductionPdfResult.Failure).backend)
        assertEquals(PdfOperationError.CorruptedDocument, corruptRes.error)

        // Non-pilot operation explicitly refused
        val unlockDenied = router.rejectUnsupportedOperation("UNLOCK_PRODUCTION")
        assertEquals(ProductionPdfBackend.PDFBOX_ANDROID, unlockDenied.backend)
        assertEquals("UNLOCK_PRODUCTION", unlockDenied.operationName)

        // Restricting allowedPilotOperations routes excluded op back to iTextG
        val inspectOnly = ProductionPdfEngineRouter(
            flags = PdfEnginePilotFlags(
                pdfBoxPilotEnabled = true,
                allowedPilotOperations = setOf(PilotPdfOperation.INSPECT_METADATA)
            )
        )
        assertEquals(ProductionPdfBackend.PDFBOX_ANDROID, inspectOnly.resolveBackend(PilotPdfOperation.INSPECT_METADATA))
        assertEquals(ProductionPdfBackend.ITEXTG, inspectOnly.resolveBackend(PilotPdfOperation.EXTRACT_TEXT))
    }

    @Test
    fun phase4B1_passwordLifecycleErrorTranslationAndScratchCleanup() {
        val raw = "SuperSecret4B!".toCharArray()
        val cred = PilotPasswordCredential.fromCharArray(raw)
        assertEquals("PilotPasswordCredential(***)", cred.toString())
        cred.useChars { assertTrue(it.contentEquals(raw)) }
        cred.useUtf8Bytes { assertEquals(raw.size, it.size) }
        cred.close()
        assertTrue(cred.isEmpty)
        try {
            cred.copyChars()
            fail("Closed credential must reject copyChars()")
        } catch (_: IllegalStateException) {
            // Expected
        }

        val pdfBox = PdfBoxProductionAdapter()
        val badPw = PilotPasswordCredential.fromTempString("WrongPw!")
        try {
            val missing = pdfBox.inspectMetadata(context, Uri.fromFile(fixtures.encryptedR6), password = null)
            assertTrue(missing is ProductionPdfResult.Failure && missing.error == PdfOperationError.MissingPassword)

            val wrong = pdfBox.extractText(context, Uri.fromFile(fixtures.encryptedR6), password = badPw)
            assertTrue(wrong is ProductionPdfResult.Failure && wrong.error == PdfOperationError.InvalidPassword)

            val good = pdfBox.extractText(context, Uri.fromFile(fixtures.largeDoc50), password = null)
            assertTrue(good is ProductionPdfResult.Success && good.value.contains("LARGE_PAGE_50"))
        } finally {
            badPw.close()
        }

        // Verify zero leftover scratch dirs under cacheDir/pdfbox_pilot
        val scratchRoot = File(context.cacheDir, PdfBoxProductionAdapter.DEFAULT_SCRATCH_SUBDIR)
        val remaining = scratchRoot.listFiles()?.toList().orEmpty()
        assertTrue("Expected zero leftover PdfBox scratch dirs, found $remaining", remaining.isEmpty())
    }

    @Test
    fun phase4B1_cancellationExceptionPropagatesThroughRouter() {
        val cancellingAdapter = object : com.example.pdfengine.PilotPdfEngineAdapter {
            override val backend = ProductionPdfBackend.PDFBOX_ANDROID
            override fun inspectMetadata(context: Context, pdfUri: Uri, password: PilotPasswordCredential?): ProductionPdfResult<com.example.pdfengine.PdfInspectionMetadata> {
                throw CancellationException("Cancelled inspect")
            }
            override fun extractText(context: Context, pdfUri: Uri, password: PilotPasswordCredential?): ProductionPdfResult<String> {
                throw CancellationException("Cancelled extract")
            }
        }
        val router = ProductionPdfEngineRouter(
            flags = PdfEnginePilotFlags(pdfBoxPilotEnabled = true),
            pdfBoxAdapter = cancellingAdapter
        )
        try {
            router.inspectMetadata(context, Uri.fromFile(fixtures.singlePageText))
            fail("CancellationException must propagate")
        } catch (_: CancellationException) {
            // Expected
        }
        try {
            router.extractText(context, Uri.fromFile(fixtures.singlePageText))
            fail("CancellationException must propagate")
        } catch (_: CancellationException) {
            // Expected
        }
    }

    @Test
    fun phase4B1_existingItextGProductionToolsRemainUnchanged() {
        val mergedOut = ByteArrayOutputStream()
        PdfUtils.mergePdfs(context, listOf(Uri.fromFile(fixtures.singlePageText), Uri.fromFile(fixtures.multiPage20)), mergedOut) { _, _ -> }
        val mergedReader = PdfReader(mergedOut.toByteArray())
        try {
            assertEquals(21, mergedReader.numberOfPages)
        } finally {
            mergedReader.close()
        }

        val protectedOut = ByteArrayOutputStream()
        PdfUtils.protectPdf(context, Uri.fromFile(fixtures.singlePageText), "ProdKeep!1", protectedOut)
        assertTrue(protectedOut.size() > 0)
        val encFile = File(workDir, "prod_enc.pdf").apply { writeBytes(protectedOut.toByteArray()) }
        val unlockedOut = ByteArrayOutputStream()
        PdfUtils.unlockPdf(context, Uri.fromFile(encFile), "ProdKeep!1", unlockedOut)
        val text = PdfUtils.extractTextFromPdf(context, Uri.fromFile(File(workDir, "prod_dec.pdf").apply { writeBytes(unlockedOut.toByteArray()) })) { _, _ -> }
        assertTrue(text.contains("single-page English baseline"))
        assertFalse(PdfReader.unethicalreading)
    }

    companion object {
        private const val TEST_PASSWORD = "FlippPhase4B!TestPw"
        private const val HINDI_SAMPLE = "नमस्ते फ्लिप दस्तावेज़ 2026 हिन्दी"
        private const val LATIN_EXTENDED_SAMPLE = "café résumé €100 — naïve"
    }
}
