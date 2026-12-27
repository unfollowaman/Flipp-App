package com.example.scanner

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import com.example.PagePoint
import com.example.PdfStroke
import com.example.ScratchFileManager
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DocumentImageProcessorAndPdfEngineTest {

    private fun createSampleImageFile(dir: File, name: String, width: Int = 200, height: Int = 300, fillColor: Int = Color.rgb(220, 210, 195)): File {
        val file = File(dir, name)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(fillColor)
        val paint = Paint().apply { color = Color.rgb(25, 40, 180) }
        canvas.drawRect(width * 0.2f, height * 0.2f, width * 0.8f, height * 0.4f, paint)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        return file
    }

    private fun createSamplePdfFile(dir: File, name: String, pageCount: Int = 2): File {
        PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())
        val file = File(dir, name)
        PDDocument().use { doc ->
            repeat(pageCount) { idx ->
                val page = PDPage(PDRectangle.LETTER)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(48f, 720f)
                    cs.showText("Imported PDF Page ${idx + 1}")
                    cs.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    @Test
    fun imageProcessorAppliesGrayscaleBlackWhiteDocumentAndManualTuningNonDestructively() {
        val src = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(src)
        canvas.drawColor(Color.rgb(215, 205, 195))
        canvas.drawRect(8f, 8f, 32f, 32f, Paint().apply { color = Color.rgb(30, 60, 200) })

        val gray = DocumentImageProcessor.applyEnhancements(
            src,
            ImageAdjustments(preset = EnhancementPreset.GRAYSCALE)
        )
        val bw = DocumentImageProcessor.applyEnhancements(
            src,
            ImageAdjustments(preset = EnhancementPreset.BLACK_WHITE, threshold = 0.5f)
        )
        val doc = DocumentImageProcessor.applyEnhancements(
            src,
            ImageAdjustments(preset = EnhancementPreset.DOCUMENT, brightness = 0.1f, contrast = 1.2f, sharpness = 0.4f)
        )
        try {
            // Grayscale pixels have equal R, G, B channels
            val gp = gray.getPixel(16, 16)
            assertEquals(Color.red(gp), Color.green(gp))
            assertEquals(Color.green(gp), Color.blue(gp))

            // Black & White pixels are strictly 0 or 255
            val darkBw = bw.getPixel(16, 16)
            val lightBw = bw.getPixel(50, 50)
            assertEquals(0, Color.red(darkBw))
            assertEquals(255, Color.red(lightBw))

            // Document enhancement whitens shaded background toward white
            val docBg = doc.getPixel(50, 50)
            assertTrue("Document preset should brighten paper background", Color.red(docBg) > 235)
        } finally {
            src.recycle()
            gray.recycle()
            bw.recycle()
            doc.recycle()
        }
    }

    @Test
    fun computeInSampleSizeBoundsVeryLargeImagesSafely() {
        val sample = DocumentImageProcessor.computeInSampleSize(8000, 6000, 1000)
        assertEquals(8, sample)
        assertTrue(8000 / sample <= 1000)
    }

    @Test
    fun fitContentToA4PreservesAspectRatioWithoutDistortion() {
        val landscape = ScannerPdfEngine.fitContentToA4(contentWidth = 1600f, contentHeight = 900f)
        assertEquals(1600f / 900f, landscape.width / landscape.height, 0.001f)
        assertTrue(landscape.left >= ScannerPdfEngine.A4_MARGIN_PT - 0.1f)
        assertTrue(landscape.width <= ScannerPdfEngine.A4_WIDTH_PT - ScannerPdfEngine.A4_MARGIN_PT * 2f + 0.1f)

        val portrait = ScannerPdfEngine.fitContentToA4(contentWidth = 1000f, contentHeight = 2000f)
        assertEquals(0.5f, portrait.width / portrait.height, 0.001f)
        assertTrue(portrait.height <= ScannerPdfEngine.A4_HEIGHT_PT - ScannerPdfEngine.A4_MARGIN_PT * 2f + 0.1f)
    }

    @Test
    fun exportToA4PdfCombinesScannedImagesImportedPdfsAndVectorAnnotationsOnFixedA4() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val op = ScratchFileManager.beginOperation(context.cacheDir)
        try {
            val scanImg = createSampleImageFile(op.directory, "scan1.png", 400, 200)
            val importedPdf = createSamplePdfFile(op.directory, "imported.pdf", pageCount = 2)

            val annotatedScanPage = ScannedPage(
                source = ScannedPageSource.ImageFile(scanImg),
                annotations = ScannerPageAnnotations().addStroke(
                    PdfStroke(
                        points = listOf(PagePoint(0.1f, 0.2f), PagePoint(0.8f, 0.7f)),
                        colorArgb = ScannerPenPalette.INK_RED,
                        width = 0.015f
                    )
                ),
                sourceLabel = "Scan 1"
            )
            val importedPage1 = ScannedPage(
                source = ScannedPageSource.ImportedPdfPage(importedPdf, 0, "imported.pdf"),
                sourceLabel = "imported.pdf (p.1)"
            )
            val importedPage2 = ScannedPage(
                source = ScannedPageSource.ImportedPdfPage(importedPdf, 1, "imported.pdf"),
                rotationDegrees = 90,
                sourceLabel = "imported.pdf (p.2)"
            )

            val pdfBytes = ByteArrayOutputStream()
            val progressCalls = mutableListOf<Pair<Int, Int>>()
            ScannerPdfEngine.exportToA4Pdf(
                pages = listOf(annotatedScanPage, importedPage1, importedPage2),
                outputStream = pdfBytes,
                onProgress = { done, total -> progressCalls.add(done to total) }
            )

            assertEquals(listOf(1 to 3, 2 to 3, 3 to 3), progressCalls)

            PDDocument.load(pdfBytes.toByteArray()).use { doc ->
                assertEquals(3, doc.numberOfPages)
                for (p in 0 until 3) {
                    val box = doc.getPage(p).mediaBox
                    assertEquals(ScannerPdfEngine.A4_WIDTH_PT, box.width, 0.5f)
                    assertEquals(ScannerPdfEngine.A4_HEIGHT_PT, box.height, 0.5f)
                }
            }
        } finally {
            op.close()
        }
    }

    @Test
    fun exportLargeMultiPageDocumentAndBatchImagesZipSucceeds() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val op = ScratchFileManager.beginOperation(context.cacheDir)
        try {
            val scanImg = createSampleImageFile(op.directory, "page.png", 120, 160)
            val pages = (1..15).map { idx ->
                ScannedPage(source = ScannedPageSource.ImageFile(scanImg), sourceLabel = "Scan $idx")
            }

            val pdfOut = ByteArrayOutputStream()
            ScannerPdfEngine.exportToA4Pdf(pages, pdfOut, maxImageDimension = 300)
            PDDocument.load(pdfOut.toByteArray()).use { doc ->
                assertEquals(15, doc.numberOfPages)
            }

            // Export first 3 pages to individual JPGs and package into ZIP
            val exportedImgs = ScannerPdfEngine.exportPagesToImageFiles(
                pages = pages.take(3),
                baseName = "Receipt Batch",
                format = ScannerExportFormat.JPG,
                operation = op,
                maxDimension = 300
            )
            assertEquals(3, exportedImgs.size)
            assertEquals("Receipt_Batch_page_01.jpg", exportedImgs[0].fileName)
            assertTrue(exportedImgs.all { it.file.isFile && it.file.length() > 0L })

            val zipOut = ByteArrayOutputStream()
            ScannerPdfEngine.packageImagesToZip(exportedImgs, zipOut)
            val entryNames = mutableListOf<String>()
            ZipInputStream(zipOut.toByteArray().inputStream()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    entryNames.add(entry.name)
                    entry = zis.nextEntry
                }
            }
            assertEquals(
                listOf("Receipt_Batch_page_01.jpg", "Receipt_Batch_page_02.jpg", "Receipt_Batch_page_03.jpg"),
                entryNames
            )
        } finally {
            op.close()
        }
    }

    @Test
    fun namingSanitizationCorruptedPdfRejectionAndShareIntentsWork() {
        assertEquals("Scan_001", ScannerPdfEngine.defaultBaseName(1))
        assertEquals("Scan_012", ScannerPdfEngine.defaultBaseName(12))
        assertEquals("Invoice_2026.pdf", ScannerPdfEngine.buildExportFileName("Invoice 2026.pdf", "pdf"))
        assertEquals("Scan_001.png", ScannerPdfEngine.buildExportFileName("   ", "png"))
        assertEquals("My_Doc.jpg", ScannerPdfEngine.buildExportFileName("My/Doc:*?", "jpg"))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val op = ScratchFileManager.beginOperation(context.cacheDir)
        try {
            val corrupted = File(op.directory, "corrupt.pdf").apply {
                writeText("not-a-valid-pdf-stream")
            }
            try {
                ScannerPdfEngine.validateAndCountPdfPages(corrupted)
                fail("Expected IllegalArgumentException for corrupted PDF")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message!!.contains("corrupted", ignoreCase = true))
            }

            // Empty page export rejected cleanly
            try {
                ScannerPdfEngine.exportToA4Pdf(emptyList(), ByteArrayOutputStream())
                fail("Expected IllegalArgumentException for empty page list")
            } catch (_: IllegalArgumentException) {
            }

            // Share intents use FileProvider content URI and grant read permission
            val pdfFile = createSamplePdfFile(op.directory, "share_doc.pdf", 1)
            val singleChooser = ScannerShareHelper.buildShareSingleFileIntent(context, pdfFile, "application/pdf")
            assertEquals(Intent.ACTION_CHOOSER, singleChooser.action)
            assertTrue((singleChooser.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
            val targetIntent = IntentCompat.getParcelableExtra(singleChooser, Intent.EXTRA_INTENT, Intent::class.java)
            assertNotNull(targetIntent)
            assertEquals(Intent.ACTION_SEND, targetIntent!!.action)
            assertEquals("application/pdf", targetIntent.type)
            assertNotNull(targetIntent.clipData)

            val img1 = createSampleImageFile(op.directory, "s1.png")
            val img2 = createSampleImageFile(op.directory, "s2.png")
            val multiChooser = ScannerShareHelper.buildShareMultipleImagesIntent(context, listOf(img1, img2), "image/png")
            val multiTarget = IntentCompat.getParcelableExtra(multiChooser, Intent.EXTRA_INTENT, Intent::class.java)
            assertEquals(Intent.ACTION_SEND_MULTIPLE, multiTarget?.action)
            assertEquals(2, multiTarget?.clipData?.itemCount)
        } finally {
            op.close()
        }
    }
}
