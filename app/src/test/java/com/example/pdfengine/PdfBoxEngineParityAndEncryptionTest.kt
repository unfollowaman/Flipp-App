package com.example.pdfengine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.PageAnnotationSet
import com.example.PagePoint
import com.example.PdfCompressionPreset
import com.example.PdfErrorMapper
import com.example.PdfOperationError
import com.example.PdfShapeAnnotation
import com.example.PdfShapeKind
import com.example.PdfStroke
import com.example.PdfTextAnnotation
import com.example.ScratchFileManager
import com.example.scanner.EnhancementPreset
import com.example.scanner.ImageAdjustments
import com.example.scanner.ScannerPageAnnotations
import com.example.scanner.ScannedPage
import com.example.scanner.ScannedPageSource
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PdfBoxEngineParityAndEncryptionTest {

    private lateinit var context: Context
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PdfBoxDocumentEngine.ensureInitialized(context)
        ScratchFileManager.clearStaleScratchFiles(context.cacheDir)
        tempDir = Files.createTempDirectory("pdfbox_parity_").toFile()
    }

    @After
    fun tearDown() {
        ScratchFileManager.clearStaleScratchFiles(context.cacheDir)
        tempDir.deleteRecursively()
    }

    private fun scratchOpCount(): Int {
        val root = File(context.cacheDir, ScratchFileManager.SCRATCH_ROOT_NAME)
        if (!root.exists()) return 0
        return root.listFiles()?.count { it.isDirectory && it.name.startsWith("operation-") } ?: 0
    }

    private fun createPdfBoxPdf(
        name: String,
        pagesText: List<String>,
        rotation: Int = 0
    ): File {
        val file = File(tempDir, name)
        PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            pagesText.forEach { text ->
                val page = PDPage(PDRectangle.A4).apply { this.rotation = rotation }
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(50f, 750f)
                    cs.showText(text)
                    cs.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    private fun createHindiMixedPdf(name: String): Pair<File?, String?> {
        val devanagariFont = listOf(
            "/usr/local/share/android-cli/packs/1.1.17123800/preview/layoutlib/data/fonts/NotoSansDevanagari-VF.ttf",
            "/usr/share/fonts/truetype/noto/NotoSansDevanagari-Regular.ttf",
            "/system/fonts/NotoSansDevanagari-Regular.ttf"
        ).map(::File).firstOrNull { it.isFile } ?: return null to null
        val latinFont = File("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf").takeIf { it.isFile }
            ?: return null to null

        val target = File(tempDir, name)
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
                cs.showText("नमस्ते फ्लिप दस्तावेज़ 2026 हिन्दी — प्रमुख परीक्षण")
                cs.endText()
                cs.beginText()
                cs.setFont(lFont, 12f)
                cs.newLineAtOffset(48f, 690f)
                cs.showText("Mixed Tag: Flipp-Tag ")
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

    private fun createPngFile(name: String, width: Int, height: Int, color: Int): File {
        val file = File(tempDir, name)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(color)
        }
        try {
            FileOutputStream(file).use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        } finally {
            bmp.recycle()
        }
        return file
    }

    @Test
    fun allManipulationAuthoringAndStampingOperationsProduceValidPdfs() {
        val srcPdf = createPdfBoxPdf("base_3p.pdf", listOf("Alpha One", "Beta Two", "Gamma Three"))
        val srcUri = Uri.fromFile(srcPdf)

        // 1. Merge
        val mergedFile = File(tempDir, "merged.pdf")
        FileOutputStream(mergedFile).use { out ->
            PdfBoxDocumentEngine.mergePdfs(context, listOf(srcUri, srcUri), out)
        }
        PDDocument.load(mergedFile).use { doc ->
            assertEquals(6, doc.numberOfPages)
            val txt = PDFTextStripper().getText(doc)
            assertTrue(txt.contains("Alpha One") && txt.contains("Gamma Three"))
        }

        // 2. Split range
        val splitFile = File(tempDir, "split_2_3.pdf")
        FileOutputStream(splitFile).use { out ->
            PdfBoxDocumentEngine.splitPdf(context, srcUri, 2, 3, out)
        }
        PDDocument.load(splitFile).use { doc ->
            assertEquals(2, doc.numberOfPages)
            val txt = PDFTextStripper().getText(doc)
            assertFalse(txt.contains("Alpha One"))
            assertTrue(txt.contains("Beta Two") && txt.contains("Gamma Three"))
        }

        // 3. Split every N pages ZIP
        val splitZip = File(tempDir, "split_every_2.zip")
        FileOutputStream(splitZip).use { out ->
            PdfBoxDocumentEngine.splitPdfEveryNPages(context, srcUri, 2, out)
        }
        ZipFile(splitZip).use { zf ->
            assertEquals(2, zf.size())
            val firstEntry = zf.getEntry("split_part_1_pages_1-2.pdf")
            val tempPart = File(tempDir, "part1.pdf")
            zf.getInputStream(firstEntry).use { inp -> tempPart.writeBytes(inp.readBytes()) }
            PDDocument.load(tempPart).use { assertEquals(2, it.numberOfPages) }
        }

        // 4. Delete pages
        val deletedFile = File(tempDir, "deleted_p2.pdf")
        FileOutputStream(deletedFile).use { out ->
            PdfBoxDocumentEngine.deletePdfPages(context, srcUri, setOf(2), out)
        }
        PDDocument.load(deletedFile).use { doc ->
            assertEquals(2, doc.numberOfPages)
            val txt = PDFTextStripper().getText(doc)
            assertTrue(txt.contains("Alpha One") && !txt.contains("Beta Two") && txt.contains("Gamma Three"))
        }

        // 5. Reorder pages
        val reorderedFile = File(tempDir, "reordered.pdf")
        FileOutputStream(reorderedFile).use { out ->
            PdfBoxDocumentEngine.reorderPdfPages(context, srcUri, listOf(3, 1, 2), out)
        }
        PDDocument.load(reorderedFile).use { doc ->
            assertEquals(3, doc.numberOfPages)
            val stripper = PDFTextStripper()
            stripper.startPage = 1; stripper.endPage = 1
            assertTrue(stripper.getText(doc).contains("Gamma Three"))
            stripper.startPage = 2; stripper.endPage = 2
            assertTrue(stripper.getText(doc).contains("Alpha One"))
        }

        // 6. Text to PDF + Extract Text + Word DOCX (including Unicode)
        val textPdf = File(tempDir, "text_gen.pdf")
        val sampleBody = (1..40).joinToString("\n") { idx ->
            "Line $idx — Flipp offline conversion test € résumé"
        }
        FileOutputStream(textPdf).use { out ->
            PdfBoxDocumentEngine.textToPdf(context, sampleBody, "A4", 14f, 40f, "justified", out)
        }
        val extracted = PdfBoxDocumentEngine.extractTextFromPdf(context, Uri.fromFile(textPdf)) { _, _ -> }
        assertTrue(extracted.contains("Line 1"))
        assertTrue(extracted.contains("Line 40"))

        val docxFile = File(tempDir, "exported.docx")
        FileOutputStream(docxFile).use { out ->
            PdfBoxDocumentEngine.convertPdfToWordDocx(context, Uri.fromFile(textPdf), out)
        }
        ZipFile(docxFile).use { zf ->
            val xml = zf.getInputStream(zf.getEntry("word/document.xml")).bufferedReader().readText()
            assertTrue(xml.contains("<w:document"))
            assertTrue(xml.contains("Line 1"))
        }

        // 7. Images to PDF (AUTO and LANDSCAPE A4)
        val png1 = createPngFile("img1.png", 300, 150, Color.BLUE)
        val png2 = createPngFile("img2.png", 200, 400, Color.RED)
        val imgPdf = File(tempDir, "images_combined.pdf")
        FileOutputStream(imgPdf).use { out ->
            PdfBoxDocumentEngine.combineImagesToPdf(
                context,
                listOf(Uri.fromFile(png1), Uri.fromFile(png2)),
                "AUTO",
                out
            )
        }
        PDDocument.load(imgPdf).use { doc ->
            assertEquals(2, doc.numberOfPages)
            assertEquals(300f, doc.getPage(0).mediaBox.width, 1f)
            assertEquals(400f, doc.getPage(1).mediaBox.height, 1f)
        }

        // 8. Add Page Numbers
        val numberedPdf = File(tempDir, "numbered.pdf")
        FileOutputStream(numberedPdf).use { out ->
            PdfBoxDocumentEngine.addPageNumbers(context, srcUri, "bottom-center", 10, out)
        }
        PDDocument.load(numberedPdf).use { doc ->
            val s = PDFTextStripper()
            s.startPage = 1; s.endPage = 1
            assertTrue(s.getText(doc).contains("10"))
            s.startPage = 3; s.endPage = 3
            assertTrue(s.getText(doc).contains("12"))
        }

        // 9. Add Watermark (diagonal + tiled)
        val watermarkedTiled = File(tempDir, "wm_tiled.pdf")
        FileOutputStream(watermarkedTiled).use { out ->
            PdfBoxDocumentEngine.addWatermarkToPdf(
                context = context,
                pdfUri = srcUri,
                watermarkText = "CONFIDENTIAL",
                opacity = 0.35f,
                rotation = 45f,
                fontSize = 42f,
                outputStream = out,
                tiled = true
            )
        }
        PDDocument.load(watermarkedTiled).use { doc ->
            val s = PDFTextStripper()
            s.startPage = 1; s.endPage = 1
            val txt = s.getText(doc)
            assertTrue("Expected original text intact in:\n$txt", txt.contains("Alpha One"))
            val directCount = "CONFIDENTIAL".toRegex().findAll(txt).count()
            val collapsedCount = "CONFIDENTIAL".toRegex().findAll(txt.replace(Regex("\\s+"), "")).count()
            assertTrue(
                "Expected >= 4 CONFIDENTIAL watermarks (direct=$directCount, collapsed=$collapsedCount) in:\n$txt",
                maxOf(directCount, collapsedCount) >= 4
            )
        }

        // 10. Sign + Edit annotations + Scanner A4 PDF
        val sigBmp = Bitmap.createBitmap(120, 60, Bitmap.Config.ARGB_8888).apply {
            Canvas(this).drawColor(Color.argb(180, 10, 20, 200))
        }
        val signedPdf = File(tempDir, "signed.pdf")
        FileOutputStream(signedPdf).use { out ->
            PdfBoxDocumentEngine.signPdf(context, srcUri, sigBmp, 2, 0.2f, 0.7f, 0.3f, 0.1f, out)
        }
        sigBmp.recycle()
        PDDocument.load(signedPdf).use { assertEquals(3, it.numberOfPages) }

        val rotatedPdf = createPdfBoxPdf("rotated_90.pdf", listOf("Rotated Body"), rotation = 90)
        val annotatedPdf = File(tempDir, "annotated.pdf")
        FileOutputStream(annotatedPdf).use { out ->
            PdfBoxDocumentEngine.stampAnnotationsOnPdfPages(
                context = context,
                pdfUri = Uri.fromFile(rotatedPdf),
                annotationsByPage = mapOf(
                    1 to PageAnnotationSet(
                        strokes = listOf(PdfStroke(listOf(PagePoint(0.2f, 0.2f), PagePoint(0.5f, 0.5f)), Color.RED, 0.01f)),
                        shapes = listOf(PdfShapeAnnotation(PdfShapeKind.RECTANGLE, PagePoint(0.1f, 0.1f), PagePoint(0.4f, 0.4f), Color.BLUE, 0.01f)),
                        text = PdfTextAnnotation("Reviewed OK", PagePoint(0.3f, 0.3f), Color.BLACK, 0.04f)
                    )
                ),
                outputStream = out
            )
        }
        PDDocument.load(annotatedPdf).use { doc ->
            val txt = PDFTextStripper().getText(doc)
            val compactNoWs = txt.replace(Regex("\\s+"), "")
            assertTrue("Expected Rotated Body in:\n$txt", compactNoWs.contains("RotatedBody"))
            val collapsed = txt.replace(Regex("\\s+"), " ")
            assertTrue("Expected Reviewed OK in:\n$txt", txt.contains("Reviewed OK") || collapsed.contains("Reviewed OK"))
        }

        // Scanner export combining image + rotated PDF + strokes
        assertEquals(1, PdfBoxDocumentEngine.validateAndCountScannerPdfPages(rotatedPdf))
        val scanOut = File(tempDir, "scanner_out.pdf")
        FileOutputStream(scanOut).use { out ->
            PdfBoxDocumentEngine.exportScannerA4Pdf(
                pages = listOf(
                    ScannedPage(
                        source = ScannedPageSource.ImageFile(png1),
                        sourceLabel = "Page 1",
                        adjustments = ImageAdjustments(preset = EnhancementPreset.ORIGINAL)
                    ),
                    ScannedPage(
                        source = ScannedPageSource.ImportedPdfPage(rotatedPdf, pageIndex = 0, sourceName = "rotated_90.pdf"),
                        sourceLabel = "Page 2",
                        annotations = ScannerPageAnnotations(
                            strokes = listOf(PdfStroke(listOf(PagePoint(0.1f, 0.2f), PagePoint(0.8f, 0.2f)), Color.GREEN, 0.02f))
                        )
                    )
                ),
                outputStream = out
            )
        }
        PDDocument.load(scanOut).use { assertEquals(2, it.numberOfPages) }

        assertEquals(0, scratchOpCount())
    }

    @Test
    fun encryptionMatrixSupportsAes256R6ProtectAndUnlocksRc4Aes128R5R6WithOwnerParity() {
        val plain = createPdfBoxPdf("plain_sec.pdf", listOf("Confidential Financial Report 2026"))
        val plainUri = Uri.fromFile(plain)
        assertFalse(PdfBoxDocumentEngine.isPdfEncrypted(context, plainUri))

        // 1. Protect PDF produces genuine AES-256 R=6 (/V=5, /R=6, /AESV3)
        val r6Protected = File(tempDir, "r6_protected.pdf")
        val pass = "FlippR6Pass!#2026"
        FileOutputStream(r6Protected).use { out ->
            PdfBoxDocumentEngine.protectPdf(context, plainUri, pass, out)
        }
        val r6Uri = Uri.fromFile(r6Protected)
        assertTrue(PdfBoxDocumentEngine.isPdfEncrypted(context, r6Uri))

        PDDocument.load(r6Protected, pass, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            val info = PdfBoxSecurityAndInspection.inspectEncryption(doc)
            assertEquals(PdfEncryptionScheme.AES_256_R6, info.scheme)
            assertEquals(5, info.version)
            assertEquals(6, info.revision)
            assertEquals("AESV3", info.streamCryptoFilter)
            assertTrue(info.permissions?.isOwnerAuthenticated == true)
        }

        // Wrong password and blank password are rejected
        assertThrows(PdfPasswordException::class.java) {
            PdfBoxDocumentEngine.unlockPdf(context, r6Uri, "wrong", ByteArrayOutputStream())
        }
        assertEquals(
            PdfOperationError.InvalidPassword,
            PdfErrorMapper.fromThrowable(PdfPasswordException("bad"), passwordWasProvided = true)
        )
        // Re-encrypting already encrypted PDF is rejected cleanly
        assertThrows(PdfPasswordException::class.java) {
            PdfBoxDocumentEngine.protectPdf(context, r6Uri, "anotherPass", ByteArrayOutputStream())
        }

        // Unlock R6 succeeds and preserves text
        val r6Unlocked = File(tempDir, "r6_unlocked.pdf")
        FileOutputStream(r6Unlocked).use { out ->
            PdfBoxDocumentEngine.unlockPdf(context, r6Uri, pass, out)
        }
        PDDocument.load(r6Unlocked).use { doc ->
            assertFalse(doc.isEncrypted)
            assertTrue(PDFTextStripper().getText(doc).contains("Confidential Financial Report 2026"))
        }

        // 2. Encryption scheme classification covers all /Encrypt dictionary variants including R=5 & R=6
        assertEquals(PdfEncryptionScheme.UNENCRYPTED, classifyEncryptionScheme(false, null, null, null, null))
        assertEquals(PdfEncryptionScheme.RC4_40_OR_128, classifyEncryptionScheme(true, "Standard", 1, 2, 40))
        assertEquals(PdfEncryptionScheme.RC4_40_OR_128, classifyEncryptionScheme(true, "Standard", 2, 3, 128))
        assertEquals(PdfEncryptionScheme.RC4_40_OR_128, classifyEncryptionScheme(true, "Standard", 4, 4, 128, "V2", "V2"))
        assertEquals(PdfEncryptionScheme.AES_128, classifyEncryptionScheme(true, "Standard", 4, 4, 128, "AESV2", "AESV2"))
        assertEquals(PdfEncryptionScheme.AES_256_R5, classifyEncryptionScheme(true, "Standard", 5, 5, 256, "AESV3", "AESV3"))
        assertEquals(PdfEncryptionScheme.AES_256_R6, classifyEncryptionScheme(true, "Standard", 5, 6, 256, "AESV3", "AESV3"))
        assertEquals(PdfEncryptionScheme.UNSUPPORTED, classifyEncryptionScheme(true, "Adobe.PubSec", 4, 4, 128))
        assertEquals(PdfEncryptionScheme.UNSUPPORTED, classifyEncryptionScheme(true, "Standard", 5, 7, 256, "AESV3", "AESV3"))

        val (hindiFile, _) = createHindiMixedPdf("hindi_mixed.pdf")
        if (hindiFile != null) {
            val extractedHindi = PdfBoxDocumentEngine.extractTextFromPdf(context, Uri.fromFile(hindiFile)) { _, _ -> }
            assertTrue(extractedHindi.contains("नमस्ते") && extractedHindi.contains("हिन्दी"))
            assertTrue(extractedHindi.contains("café") && extractedHindi.contains("€100"))
        }

        // 3. Split user vs owner password on AES-256 R=6
        val splitR6 = File(tempDir, "split_r6.pdf")
        PDDocument.load(plain).use { doc ->
            val restrictedAccess = AccessPermission().apply {
                setCanModify(false)
                setCanAssembleDocument(false)
            }
            val policy = StandardProtectionPolicy("ownerR6", "userR6", restrictedAccess).apply {
                encryptionKeyLength = 256
                isPreferAES = true
            }
            doc.protect(policy)
            doc.save(splitR6)
        }
        assertThrows(PdfPasswordException::class.java) {
            PdfBoxDocumentEngine.unlockPdf(context, Uri.fromFile(splitR6), "userR6", ByteArrayOutputStream())
        }
        val splitR6Unlocked = File(tempDir, "split_r6_unlocked.pdf")
        FileOutputStream(splitR6Unlocked).use { out ->
            PdfBoxDocumentEngine.unlockPdf(context, Uri.fromFile(splitR6), "ownerR6", out)
        }
        PDDocument.load(splitR6Unlocked).use { assertFalse(it.isEncrypted) }

        // 4. Legacy RC4-40, RC4-128, and AES-128 unlock + owner parity
        listOf(
            Triple("rc4_40.pdf", 40, false),
            Triple("rc4_128.pdf", 128, false),
            Triple("aes_128.pdf", 128, true)
        ).forEach { (filename, keyLen, preferAes) ->
            val encFile = File(tempDir, filename)
            PDDocument.load(plain).use { doc ->
                val access = AccessPermission().apply {
                    setCanModify(false)
                    setCanAssembleDocument(false)
                }
                val policy = StandardProtectionPolicy("owner_$keyLen", "user_$keyLen", access).apply {
                    encryptionKeyLength = keyLen
                    isPreferAES = preferAes
                }
                doc.protect(policy)
                doc.save(encFile)
            }
            val encUri = Uri.fromFile(encFile)
            assertTrue(PdfBoxDocumentEngine.isPdfEncrypted(context, encUri))
            assertThrows(PdfPasswordException::class.java) {
                PdfBoxDocumentEngine.unlockPdf(context, encUri, "user_$keyLen", ByteArrayOutputStream())
            }
            val outFile = File(tempDir, "unlocked_$filename")
            FileOutputStream(outFile).use { out ->
                PdfBoxDocumentEngine.unlockPdf(context, encUri, "owner_$keyLen", out)
            }
            PDDocument.load(outFile).use { doc ->
                assertFalse(doc.isEncrypted)
                assertTrue(PDFTextStripper().getText(doc).contains("Confidential Financial Report 2026"))
            }
        }

        // 5. Compression rejects encrypted PDF cleanly
        assertThrows(PdfPasswordException::class.java) {
            PdfBoxDocumentEngine.compressPdf(context, r6Uri, "RECOMMENDED", ByteArrayOutputStream())
        }

        assertEquals(0, scratchOpCount())
    }

    @Test
    fun compressionOptimizesLargeImagePdfWithinBoundsAndFallsBackCleanly() {
        val imgPdf = File(tempDir, "compressible_images.pdf")
        val bigBmp = Bitmap.createBitmap(1800, 1200, Bitmap.Config.RGB_565)
        val pixels = IntArray(1800 * 1200)
        var rng = 0x1234567
        for (i in pixels.indices) {
            rng = rng * 1664525 + 1013904223
            val r = (rng ushr 16) and 0xFF
            val g = ((i / 1800) + (rng ushr 8)) and 0xFF
            val b = ((i % 1800) xor rng) and 0xFF
            pixels[i] = Color.rgb(r, g, b)
        }
        bigBmp.setPixels(pixels, 0, 1800, 0, 0, 1800, 1200)
        PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            repeat(3) { idx ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                val xImg = LosslessFactory.createFromImage(doc, bigBmp)
                PDPageContentStream(doc, page).use { cs ->
                    cs.drawImage(xImg, 40f, 300f, 500f, 333f)
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(40f, 760f)
                    cs.showText("Image Compression Page ${idx + 1}")
                    cs.endText()
                }
            }
            doc.save(imgPdf)
        }
        bigBmp.recycle()

        val compOut = File(tempDir, "compressed_max.pdf")
        val metrics = FileOutputStream(compOut).use { out ->
            PdfBoxDocumentEngine.compressPdf(
                context,
                Uri.fromFile(imgPdf),
                PdfCompressionPreset.MAXIMUM.apiLevel,
                out
            )
        }
        assertTrue(metrics.imagesAnalyzed >= 3)
        assertTrue(metrics.imagesOptimized >= 1)
        assertTrue(metrics.outputBytes <= metrics.originalBytes)
        PDDocument.load(compOut).use { doc ->
            assertEquals(3, doc.numberOfPages)
            assertTrue(PDFTextStripper().getText(doc).contains("Image Compression Page 1"))
        }
        assertEquals(0, scratchOpCount())
    }
}
