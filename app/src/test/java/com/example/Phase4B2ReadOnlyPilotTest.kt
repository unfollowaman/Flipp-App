package com.example

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.pdfengine.ItextGProductionAdapter
import com.example.pdfengine.PdfBoxProductionAdapter
import com.example.pdfengine.PdfEnginePilotFlags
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
import com.itextpdf.text.pdf.PdfArray
import com.itextpdf.text.pdf.PdfDictionary
import com.itextpdf.text.pdf.PdfName
import com.itextpdf.text.pdf.PdfNumber
import com.itextpdf.text.pdf.PdfReader
import com.itextpdf.text.pdf.PdfStamper
import com.itextpdf.text.pdf.PdfWriter
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.measureNanoTime

/**
 * Phase 4B.2 read-only PdfBox-Android pilot evaluation suite.
 *
 * Scope:
 * - Metadata inspection (valid, missing, malformed, encrypted, rotated, unusual sizes)
 * - Text extraction comparison (normalized parity, page ordering, Unicode, Hindi/Devanagari)
 * - Repeated-operation lifecycle, coarse JVM heap telemetry, stream close & scratch cleanup
 * - SAF error mapping (FileNotFoundException, SecurityException, null stream, mid-read IO, interrupt)
 * - Production isolation (default-off flag, lazy init, zero silent fallback, iTextG unchanged)
 *
 * IMPORTANT: Executes on host JVM / Robolectric SDK 34 only — NOT a physical Android device or ART runtime.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase4B2ReadOnlyPilotTest {

    private lateinit var context: Context
    private lateinit var workDir: File
    private val itext = ItextGProductionAdapter()
    private val pdfBox = PdfBoxProductionAdapter()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        workDir = Files.createTempDirectory("flipp_phase4b2_").toFile()
    }

    @After
    fun tearDown() {
        Thread.interrupted() // Ensure interrupt flag never leaks across tests
        workDir.deleteRecursively()
        File(context.cacheDir, PdfBoxProductionAdapter.DEFAULT_SCRATCH_SUBDIR).deleteRecursively()
    }

    private fun normalizeWhitespace(text: String): String =
        text.replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace(Regex("[ \\t\\u00A0]+"), " ")
            .replace(Regex(" *\\n+ *"), "\n")
            .trim()

    private fun assertZeroScratchLeftovers() {
        val root = File(context.cacheDir, PdfBoxProductionAdapter.DEFAULT_SCRATCH_SUBDIR)
        val remaining = root.listFiles()?.toList().orEmpty()
        assertTrue("Expected zero leftover PdfBox scratch dirs, found $remaining", remaining.isEmpty())
    }

    private fun createTextPdf(
        name: String,
        pages: List<String>,
        pageSize: Rectangle = PageSize.A4,
        title: String? = null,
        author: String? = null,
        subject: String? = null,
        creator: String? = null
    ): File {
        val target = File(workDir, name)
        FileOutputStream(target).use { out ->
            val doc = Document(pageSize)
            PdfWriter.getInstance(doc, out)
            if (title != null) doc.addTitle(title)
            if (author != null) doc.addAuthor(author)
            if (subject != null) doc.addSubject(subject)
            if (creator != null) doc.addCreator(creator)
            doc.open()
            pages.forEachIndexed { idx, line ->
                if (idx > 0) doc.newPage()
                doc.add(Paragraph(line))
            }
            doc.close()
        }
        return target
    }

    private fun createImagePdf(name: String, pageCount: Int, width: Int, height: Int, quality: Int): File {
        val target = File(workDir, name)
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
                    canvas.drawColor(Color.rgb(240, 238, 228))
                    paint.color = Color.rgb((i * 29) % 210, (i * 53) % 190, 175)
                    canvas.drawRect(24f, 24f, (width - 24).toFloat(), (height - 24).toFloat(), paint)
                    paint.color = Color.BLACK
                    paint.textSize = 36f
                    canvas.drawText("Scan Page ${i + 1}", 64f, 120f, paint)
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

    private fun createMalformedMetadataPdf(source: File, name: String): File {
        val target = File(workDir, name)
        val reader = PdfReader(source.readBytes())
        try {
            FileOutputStream(target).use { out ->
                val stamper = PdfStamper(reader, out)
                val infoDict = reader.trailer.getAsDict(PdfName.INFO) ?: PdfDictionary().also {
                    reader.trailer.put(PdfName.INFO, it)
                }
                // Inject non-string COS types into Info dictionary to verify graceful handling
                infoDict.put(PdfName.TITLE, PdfNumber(42))
                infoDict.put(PdfName.AUTHOR, PdfArray().apply { add(PdfNumber(99)) })
                infoDict.put(PdfName.SUBJECT, com.itextpdf.text.pdf.PdfString("Valid Subject"))
                stamper.close()
            }
        } finally {
            reader.close()
        }
        return target
    }

    private fun createRotatedPdf(source: File, name: String): File {
        val target = File(workDir, name)
        val reader = PdfReader(source.readBytes())
        try {
            FileOutputStream(target).use { out ->
                val stamper = PdfStamper(reader, out)
                val rotations = listOf(0, 90, 180, 270)
                for (p in 1..reader.numberOfPages) {
                    val dict = reader.getPageN(p)
                    dict.put(PdfName.ROTATE, PdfNumber(rotations[(p - 1) % rotations.size]))
                    dict.put(PdfName.CROPBOX, PdfArray(floatArrayOf(18f, 18f, 540f, 740f)))
                }
                stamper.close()
            }
        } finally {
            reader.close()
        }
        return target
    }

    private fun createHindiMixedPdf(name: String): Pair<File?, String?> {
        val devanagariFont = listOf(
            "/usr/local/share/android-cli/packs/1.1.17123800/preview/layoutlib/data/fonts/NotoSansDevanagari-VF.ttf",
            "/usr/share/fonts/truetype/noto/NotoSansDevanagari-Regular.ttf",
            "/system/fonts/NotoSansDevanagari-Regular.ttf"
        ).map(::File).firstOrNull { it.isFile } ?: return null to null
        val latinFont = File("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf").takeIf { it.isFile }
            ?: return null to null

        val target = File(workDir, name)
        PDFBoxResourceLoader.init(context.applicationContext)
        PDDocument().use { doc ->
            doc.documentInformation = PDDocumentInformation().apply {
                title = "Hindi Mixed Baseline"
                author = "Flipp Test"
                subject = "Devanagari Extraction"
                creator = "PdfBox-Android"
            }
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            val lFont = PDType0Font.load(doc, latinFont)
            val hFont = PDType0Font.load(doc, devanagariFont)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(lFont, 13f)
                cs.newLineAtOffset(48f, 760f)
                cs.showText("English line: café résumé €100 — naïve 2026")
                cs.endText()
                cs.beginText()
                cs.setFont(hFont, 13f)
                cs.newLineAtOffset(48f, 725f)
                cs.showText(HINDI_CONJUNCT_SAMPLE)
                cs.endText()
                cs.beginText()
                cs.setFont(lFont, 12f)
                cs.newLineAtOffset(48f, 690f)
                cs.showText("Mixed Tag: Flipp-4B2 ")
                cs.endText()
                cs.beginText()
                cs.setFont(hFont, 12f)
                cs.newLineAtOffset(200f, 690f)
                cs.showText("प्रमुख परीक्षण")
                cs.endText()
            }
            doc.save(target)
        }
        return target to "${latinFont.name} + ${devanagariFont.name}"
    }

    private fun createEncryptedR6Pdf(source: File, name: String, password: String): File {
        val target = File(workDir, name)
        PDFBoxResourceLoader.init(context.applicationContext)
        PDDocument.load(source).use { doc ->
            val ap = AccessPermission().apply { setCanPrint(true); setCanExtractContent(true) }
            val spp = StandardProtectionPolicy(password, password, ap).apply { encryptionKeyLength = 256 }
            doc.protect(spp)
            doc.save(target)
        }
        return target
    }

    @Test
    fun stageB_metadataInspectionCoversValidMissingMalformedAndEncrypted() {
        val rich = createTextPdf(
            name = "rich_meta.pdf",
            pages = listOf("Page 1 metadata", "Page 2 metadata"),
            title = "Flipp Technical Spec",
            author = "Flipp Engineering",
            subject = "Phase 4B.2 Metadata",
            creator = "Flipp JUnit"
        )
        val missing = createTextPdf(name = "missing_meta.pdf", pages = listOf("No metadata"))
        val malformed = createMalformedMetadataPdf(rich, "malformed_meta.pdf")
        val rotated = createRotatedPdf(
            createTextPdf("rot_base.pdf", listOf("R0", "R90", "R180", "R270")),
            "rotated_meta.pdf"
        )
        val encryptedR6 = createEncryptedR6Pdf(rich, "enc_r6_meta.pdf", "PilotPw#4B2")

        // Valid full metadata parity
        val iRich = (itext.inspectMetadata(context, Uri.fromFile(rich)) as ProductionPdfResult.Success).value
        val bRich = (pdfBox.inspectMetadata(context, Uri.fromFile(rich)) as ProductionPdfResult.Success).value
        assertEquals(iRich.pageCount, bRich.pageCount)
        assertEquals(iRich.title, bRich.title)
        assertEquals(iRich.author, bRich.author)
        assertEquals(iRich.subject, bRich.subject)
        assertEquals(iRich.creator, bRich.creator)
        assertEquals(iRich.producer, bRich.producer)
        assertEquals(iRich.isEncrypted, bRich.isEncrypted)
        assertEquals(iRich.pdfVersion, bRich.pdfVersion)
        println("[4B2_META] valid: v=${bRich.pdfVersion} pages=${bRich.pageCount} title=${bRich.title} author=${bRich.author} subject=${bRich.subject} creator=${bRich.creator}")

        // Missing metadata gracefully returns null
        val bMissing = (pdfBox.inspectMetadata(context, Uri.fromFile(missing)) as ProductionPdfResult.Success).value
        assertNull(bMissing.title)
        assertNull(bMissing.author)
        assertNull(bMissing.subject)
        assertNull(bMissing.creator)
        assertNotNull(bMissing.producer)
        println("[4B2_META] missing: title=null author=null subject=null creator=null producerPresent=true")

        // Malformed metadata does not fail document inspection
        val bMalformedRes = pdfBox.inspectMetadata(context, Uri.fromFile(malformed))
        assertTrue("Malformed /Info must not crash PdfBox: $bMalformedRes", bMalformedRes is ProductionPdfResult.Success)
        val bMalformed = (bMalformedRes as ProductionPdfResult.Success).value
        assertEquals(2, bMalformed.pageCount)
        println("[4B2_META] malformed: pages=${bMalformed.pageCount} title=${bMalformed.title} author=${bMalformed.author} subject=${bMalformed.subject}")

        // Rotation & crop parity
        val iRot = (itext.inspectMetadata(context, Uri.fromFile(rotated)) as ProductionPdfResult.Success).value
        val bRot = (pdfBox.inspectMetadata(context, Uri.fromFile(rotated)) as ProductionPdfResult.Success).value
        assertEquals(listOf(0, 90, 180, 270), iRot.pages.map { it.rotationDegrees })
        assertEquals(listOf(0, 90, 180, 270), bRot.pages.map { it.rotationDegrees })
        assertEquals(iRot.pages[0].cropWidthPt, bRot.pages[0].cropWidthPt, 0.5f)
        assertEquals(iRot.pages[0].cropHeightPt, bRot.pages[0].cropHeightPt, 0.5f)

        // Encrypted R=6 metadata scope
        val noPw = pdfBox.inspectMetadata(context, Uri.fromFile(encryptedR6), password = null)
        assertTrue(noPw is ProductionPdfResult.Failure && noPw.error == PdfOperationError.MissingPassword)
        val iEncR6 = itext.inspectMetadata(context, Uri.fromFile(encryptedR6), PilotPasswordCredential.fromTempString("PilotPw#4B2"))
        assertTrue(iEncR6 is ProductionPdfResult.Failure && iEncR6.error == PdfOperationError.UnsupportedEncryption)
        val cred = PilotPasswordCredential.fromTempString("PilotPw#4B2")
        try {
            val bEncR6 = pdfBox.inspectMetadata(context, Uri.fromFile(encryptedR6), password = cred)
            assertTrue(bEncR6 is ProductionPdfResult.Success)
            val encMeta = (bEncR6 as ProductionPdfResult.Success).value
            assertTrue(encMeta.isEncrypted)
            assertEquals(5, encMeta.encryptionVersion)
            assertEquals(6, encMeta.encryptionRevision)
            assertEquals("Flipp Technical Spec", encMeta.title)
        } finally {
            cred.close()
        }
        assertZeroScratchLeftovers()
    }

    @Test
    fun stageC_textExtractionComparisonIncludesNormalizedParityAndHindiEvaluation() {
        val multi20 = createTextPdf(
            "extract_20.pdf",
            (1..20).map { i -> "SECTION_${i.toString().padStart(2, '0')} ALPHA BETA GAMMA LINE $i" }
        )
        val image8 = createImagePdf("extract_img_8.pdf", 8, 640, 480, 82)
        val rotated = createRotatedPdf(
            createTextPdf("extract_rot_src.pdf", (1..4).map { "ROT_PAGE_$it CONTENT" }),
            "extract_rot.pdf"
        )
        val unusual = File(workDir, "extract_unusual.pdf").also { target ->
            FileOutputStream(target).use { out ->
                val doc = Document(Rectangle(226f, 840f))
                PdfWriter.getInstance(doc, out)
                doc.open()
                doc.add(Paragraph("NARROW_RECEIPT_TEXT_01"))
                doc.setPageSize(Rectangle(1224f, 792f))
                doc.newPage()
                doc.add(Paragraph("WIDE_TABLOID_TEXT_02"))
                doc.close()
            }
        }
        val (hindiFile, fontLabel) = createHindiMixedPdf("extract_hindi_mixed.pdf")

        // Multi-page normalized comparison & strict reading order
        val iMulti = normalizeWhitespace((itext.extractText(context, Uri.fromFile(multi20)) as ProductionPdfResult.Success).value)
        val bMulti = normalizeWhitespace((pdfBox.extractText(context, Uri.fromFile(multi20)) as ProductionPdfResult.Success).value)
        assertEquals("Normalized 20-page text should match", iMulti, bMulti)
        var lastIdx = -1
        for (i in 1..20) {
            val marker = "SECTION_${i.toString().padStart(2, '0')}"
            val idx = bMulti.indexOf(marker)
            assertTrue("Missing or out-of-order $marker", idx > lastIdx)
            lastIdx = idx
            assertEquals("Duplicate marker $marker", idx, bMulti.lastIndexOf(marker))
        }
        println("[4B2_TEXT] multi20_normalized_exact_match=true chars=${bMulti.length}")

        // Image-only PDF yields empty text (no OCR)
        val iImg = (itext.extractText(context, Uri.fromFile(image8)) as ProductionPdfResult.Success).value
        val bImg = (pdfBox.extractText(context, Uri.fromFile(image8)) as ProductionPdfResult.Success).value
        assertTrue(iImg.isEmpty() && bImg.isEmpty())
        println("[4B2_TEXT] image8_empty=true")

        // Rotated pages & unusual sizes
        val bRotRaw = (pdfBox.extractText(context, Uri.fromFile(rotated)) as ProductionPdfResult.Success).value
        val iRotRaw = (itext.extractText(context, Uri.fromFile(rotated)) as ProductionPdfResult.Success).value
        val bRotNorm = normalizeWhitespace(bRotRaw)
        val iRotNorm = normalizeWhitespace(iRotRaw)
        val rotatedLineExactMatch = iRotNorm == bRotNorm
        val bRotCollapsed = bRotRaw.replace(Regex("\\s+"), "")
        val iRotCollapsed = iRotRaw.replace(Regex("\\s+"), "")
        val rotatedCharsPreserved = bRotCollapsed == iRotCollapsed
        // Probe sortByPosition=true to document whether it changes 90/270 rotation splitting
        val bRotSorted = PDDocument.load(rotated).use { doc ->
            com.tom_roush.pdfbox.text.PDFTextStripper().apply { sortByPosition = true }.getText(doc)
        }
        val rotatedSortedMatches = normalizeWhitespace(bRotSorted) == iRotNorm
        val bUnusual = normalizeWhitespace((pdfBox.extractText(context, Uri.fromFile(unusual)) as ProductionPdfResult.Success).value)
        val bUnusualCollapsed = bUnusual.replace(Regex("\\s+"), "")
        assertTrue("Unexpected narrow/wide unusual text: $bUnusual", bUnusualCollapsed.contains("NARROW_RECEIPT_TEXT_01") && bUnusualCollapsed.contains("WIDE_TABLOID_TEXT_02"))
        println(
            "[4B2_TEXT] rotated_line_exact_match=$rotatedLineExactMatch " +
                "rotated_chars_preserved=$rotatedCharsPreserved " +
                "rotated_sortByPosition_matches=$rotatedSortedMatches " +
                "unusual_present=true unusual_wrapped=${!bUnusual.contains("NARROW_RECEIPT_TEXT_01")}"
        )
        println("[4B2_TEXT_UNUSUAL] '$bUnusual'")
        println("[4B2_TEXT_ROT] iCollapsed='$iRotCollapsed' bCollapsed='$bRotCollapsed'")
        println("[4B2_TEXT_ROT_SORTED] '${normalizeWhitespace(bRotSorted)}'")

        // Detailed Hindi/Devanagari code-point & conjunct evaluation
        if (hindiFile != null) {
            val iHindi = (itext.extractText(context, Uri.fromFile(hindiFile)) as ProductionPdfResult.Success).value
            val bHindi = (pdfBox.extractText(context, Uri.fromFile(hindiFile)) as ProductionPdfResult.Success).value
            val iViramaCount = iHindi.count { it == '\u094D' }
            val bViramaCount = bHindi.count { it == '\u094D' }
            val bDevanagariCount = bHindi.count { it in '\u0900'..'\u097F' }
            val iDevanagariCount = iHindi.count { it in '\u0900'..'\u097F' }
            val bMatraI = bHindi.contains('\u093F') // ि
            val bMatraE = bHindi.contains('\u0947') // े
            val bConjunct = bHindi.contains("नमस्ते") && bHindi.contains("प्रमुख") && bHindi.contains("हिन्दी")
            val bMixedOrder = bHindi.indexOf("Flipp-4B2") in 0 until bHindi.lastIndexOf("प्रमुख")
            val bLatinExt = bHindi.contains("café") && bHindi.contains("résumé") && bHindi.contains("€100") && bHindi.contains("naïve")
            println(
                "[4B2_HINDI] font=$fontLabel iDev=$iDevanagariCount bDev=$bDevanagariCount " +
                    "iVirama=$iViramaCount bVirama=$bViramaCount matraI=$bMatraI matraE=$bMatraE " +
                    "conjuncts=$bConjunct mixedOrder=$bMixedOrder latinExt=$bLatinExt " +
                    "visualGsubShaping=NOT_VERIFIED"
            )
            assertTrue("Devanagari characters missing in PdfBox output", bDevanagariCount > 0)
            assertEquals("Virama count mismatch between engines", iViramaCount, bViramaCount)
            assertTrue("Expected matras and conjunct code-points preserved", bMatraI && bMatraE && bConjunct && bLatinExt && bMixedOrder)
        } else {
            println("[4B2_HINDI] font=UNAVAILABLE skipped")
        }
        assertTrue("Expected rotated page character sequences preserved (ignoring whitespace breaks)", rotatedCharsPreserved)
        assertZeroScratchLeftovers()
    }

    @Test
    fun stageD_repeatedLifecycleLarge100PagesAndHeapTelemetry() {
        val small = createTextPdf("perf_small.pdf", listOf("Small document baseline line."))
        val multi20 = createTextPdf("perf_20.pdf", (1..20).map { i -> "P$i " + "Offline PDF evaluation line. ".repeat(14) })
        val large50 = createTextPdf("perf_50.pdf", (1..50).map { i -> "L$i " + "Large document evaluation line. ".repeat(16) })
        val large100 = createTextPdf("perf_100.pdf", (1..100).map { i -> "HUNDRED_$i " + "Stress line. ".repeat(10) })
        val image8 = createImagePdf("perf_img8.pdf", 8, 800, 600, 85)

        // Warmup once
        pdfBox.extractText(context, Uri.fromFile(small))
        itext.extractText(context, Uri.fromFile(small))

        val targets = listOf(
            "small_1p" to small,
            "multi_20p" to multi20,
            "large_50p" to large50,
            "image_8p" to image8
        )
        val iterations = 10
        val rt = Runtime.getRuntime()
        for ((label, file) in targets) {
            val uri = Uri.fromFile(file)
            System.gc()
            val iHeapBefore = (rt.totalMemory() - rt.freeMemory()) / 1024
            val iMsTotal = measureNanoTime {
                repeat(iterations) {
                    val m = itext.inspectMetadata(context, uri)
                    val t = itext.extractText(context, uri)
                    assertTrue(m is ProductionPdfResult.Success && t is ProductionPdfResult.Success)
                }
            } / 1_000_000L
            System.gc()
            val iHeapAfter = (rt.totalMemory() - rt.freeMemory()) / 1024

            System.gc()
            val bHeapBefore = (rt.totalMemory() - rt.freeMemory()) / 1024
            val bMsTotal = measureNanoTime {
                repeat(iterations) {
                    val m = pdfBox.inspectMetadata(context, uri)
                    val t = pdfBox.extractText(context, uri)
                    assertTrue(m is ProductionPdfResult.Success && t is ProductionPdfResult.Success)
                }
            } / 1_000_000L
            System.gc()
            val bHeapAfter = (rt.totalMemory() - rt.freeMemory()) / 1024
            println(
                "[4B2_PERF] $label bytes=${file.length()} iters=$iterations " +
                    "iAvgMs=${iMsTotal / iterations} iHeapKB=${iHeapBefore}->${iHeapAfter} " +
                    "bAvgMs=${bMsTotal / iterations} bHeapKB=${bHeapBefore}->${bHeapAfter} (HOST_JVM_ONLY)"
            )
        }

        // 100-page document validation
        val m100 = pdfBox.inspectMetadata(context, Uri.fromFile(large100))
        val t100 = pdfBox.extractText(context, Uri.fromFile(large100))
        assertTrue(m100 is ProductionPdfResult.Success && m100.value.pageCount == 100)
        assertTrue(t100 is ProductionPdfResult.Success && t100.value.contains("HUNDRED_100"))
        println("[4B2_PERF] large_100p=PASS bytes=${large100.length()}")

        assertZeroScratchLeftovers()
    }

    @Test
    fun stageE_safErrorsStreamClosureScratchCleanupAndCancellation() {
        val valid = createTextPdf("saf_valid.pdf", listOf("SAF Valid Line"))
        val empty = File(workDir, "saf_empty.pdf").apply { writeBytes(ByteArray(0)) }
        val corrupt = File(workDir, "saf_corrupt.pdf").apply { writeBytes("%PDF-1.7\nTRUNCATED_BAD".toByteArray()) }

        val authority = "com.example.test.phase4b2.saf"
        val streamCloseCount = AtomicInteger(0)
        val openCount = AtomicInteger(0)
        val throwMidRead = AtomicBoolean(false)

        val provider = object : ContentProvider() {
            override fun onCreate(): Boolean = true
            override fun openFile(uri: Uri, mode: String): android.os.ParcelFileDescriptor? {
                return when (uri.lastPathSegment) {
                    "missing" -> throw FileNotFoundException("Document deleted by provider")
                    "denied" -> throw SecurityException("Permission Denial: reading content URI not allowed")
                    "null" -> null
                    else -> null
                }
            }
            override fun query(uri: Uri, p: Array<out String>?, s: String?, sa: Array<out String>?, so: String?): Cursor? = null
            override fun getType(uri: Uri): String? = "application/pdf"
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
            override fun delete(uri: Uri, s: String?, sa: Array<out String>?): Int = 0
            override fun update(uri: Uri, values: ContentValues?, s: String?, sa: Array<out String>?): Int = 0
        }
        ShadowContentResolver.registerProviderInternal(authority, provider)
        val shadowResolver = org.robolectric.Shadows.shadowOf(context.contentResolver)

        fun trackedStream(): InputStream {
            openCount.incrementAndGet()
            return object : FilterInputStream(FileInputStream(valid)) {
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (throwMidRead.get()) throw IOException("Simulated SAF stream break")
                    return super.read(b, off, len)
                }
                override fun close() {
                    streamCloseCount.incrementAndGet()
                    super.close()
                }
            }
        }

        // 1. Successful SAF open closes stream cleanly
        val validUri = Uri.parse("content://$authority/valid_ok")
        shadowResolver.registerInputStream(validUri, trackedStream())
        val okRes = pdfBox.extractText(context, validUri)
        assertTrue(okRes is ProductionPdfResult.Success && okRes.value.contains("SAF Valid Line"))
        assertEquals(openCount.get(), streamCloseCount.get())

        // 2. Missing file maps to ProcessingFailure (NOT CorruptedDocument or MissingPassword)
        val missingFileUri = Uri.fromFile(File(workDir, "does_not_exist_4b2.pdf"))
        val missingRes = pdfBox.inspectMetadata(context, missingFileUri)
        println("[4B2_SAF] missingRes=$missingRes")
        assertTrue("Expected ProcessingFailure for missing file, got $missingRes", missingRes is ProductionPdfResult.Failure && missingRes.error is PdfOperationError.ProcessingFailure)

        // 3. SAF SecurityException maps to PermissionDenied (NOT CorruptedDocument or MissingPassword)
        val deniedRes = pdfBox.inspectMetadata(context, Uri.parse("content://$authority/denied"))
        println("[4B2_SAF] deniedRes=$deniedRes")
        assertTrue("Expected PermissionDenied for SAF SecurityException, got $deniedRes", deniedRes is ProductionPdfResult.Failure && deniedRes.error == PdfOperationError.PermissionDenied)

        // 4. Null stream & zero-byte file map to CorruptedDocument
        shadowResolver.registerInputStream(Uri.parse("content://$authority/empty_stream"), ByteArrayInputStream(ByteArray(0)))
        val emptyStreamRes = pdfBox.inspectMetadata(context, Uri.parse("content://$authority/empty_stream"))
        assertTrue("Expected CorruptedDocument for empty stream, got $emptyStreamRes", emptyStreamRes is ProductionPdfResult.Failure && emptyStreamRes.error == PdfOperationError.CorruptedDocument)
        val emptyRes = pdfBox.inspectMetadata(context, Uri.fromFile(empty))
        assertTrue(emptyRes is ProductionPdfResult.Failure && emptyRes.error == PdfOperationError.CorruptedDocument)

        // 5. Mid-read IOException closes stream cleanly and never leaks raw exception
        val midReadUri = Uri.parse("content://$authority/valid_io_err")
        shadowResolver.registerInputStream(midReadUri, trackedStream())
        throwMidRead.set(true)
        val midReadRes = pdfBox.extractText(context, midReadUri)
        throwMidRead.set(false)
        assertTrue(midReadRes is ProductionPdfResult.Failure)
        assertEquals("Stream must close even after mid-read IOException", openCount.get(), streamCloseCount.get())

        // 6. Corrupted PDF on extractText maps to CorruptedDocument
        val corruptRes = pdfBox.extractText(context, Uri.fromFile(corrupt))
        assertTrue(corruptRes is ProductionPdfResult.Failure && corruptRes.error == PdfOperationError.CorruptedDocument)

        // 7. Cooperative thread-interrupt cancellation propagates and cleans scratch
        val interruptUri = Uri.parse("content://$authority/valid_interrupt")
        shadowResolver.registerInputStream(interruptUri, trackedStream())
        Thread.currentThread().interrupt()
        try {
            pdfBox.extractText(context, interruptUri)
            fail("Interrupted read must propagate CancellationException")
        } catch (_: CancellationException) {
            // Expected
        } finally {
            Thread.interrupted()
        }
        assertEquals("Stream must close on interruption", openCount.get(), streamCloseCount.get())

        assertZeroScratchLeftovers()
    }

    @Test
    fun stageF_productionIsolationDefaultsAndLazyInitRemainIntact() {
        assertFalse(PdfEnginePilotFlags.DEFAULT_PDFBOX_PILOT_ENABLED)
        assertFalse(PdfEnginePilotFlags.PRODUCTION_DEFAULT.pdfBoxPilotEnabled)

        val lazyAdapter = PdfBoxProductionAdapter()
        val router = ProductionPdfEngineRouter(pdfBoxAdapter = lazyAdapter)
        val sample = createTextPdf("iso_sample.pdf", listOf("Production isolation check"))

        val meta = router.inspectMetadata(context, Uri.fromFile(sample))
        val text = router.extractText(context, Uri.fromFile(sample))
        assertTrue(meta is ProductionPdfResult.Success && meta.backend == ProductionPdfBackend.ITEXTG)
        assertTrue(text is ProductionPdfResult.Success && text.backend == ProductionPdfBackend.ITEXTG)
        assertFalse("PdfBox must stay uninitialized when default flag is false", lazyAdapter.isInitialized)

        // Verify existing production PdfUtils remains untouched and unethicalreading is false
        val legacyText = PdfUtils.extractTextFromPdf(context, Uri.fromFile(sample)) { _, _ -> }
        assertTrue(legacyText.contains("Production isolation check"))
        assertFalse(PdfUtils.isPdfEncrypted(context, Uri.fromFile(sample)))
        assertFalse(PdfReader.unethicalreading)

        // Verify non-pilot operations are explicitly rejected without silent fallback
        val enabledRouter = ProductionPdfEngineRouter(
            flags = PdfEnginePilotFlags(pdfBoxPilotEnabled = true),
            pdfBoxAdapter = lazyAdapter
        )
        assertEquals(ProductionPdfBackend.PDFBOX_ANDROID, enabledRouter.resolveBackend(PilotPdfOperation.INSPECT_METADATA))
        val rejected = enabledRouter.rejectUnsupportedOperation("COMPRESS_PDF")
        assertEquals(ProductionPdfBackend.PDFBOX_ANDROID, rejected.backend)
        assertEquals("COMPRESS_PDF", rejected.operationName)

        // Verify password redaction
        val pw = PilotPasswordCredential.fromTempString("DoNotLog!4B2")
        assertEquals("PilotPasswordCredential(***)", pw.toString())
        pw.close()
        assertTrue(pw.isEmpty)
        assertZeroScratchLeftovers()
    }

    companion object {
        private const val HINDI_CONJUNCT_SAMPLE = "नमस्ते फ्लिप दस्तावेज़ 2026 हिन्दी — प्रमुख परीक्षण"
    }
}
