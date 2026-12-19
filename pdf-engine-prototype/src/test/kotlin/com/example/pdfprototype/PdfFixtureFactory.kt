package com.example.pdfprototype

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
import com.itextpdf.text.pdf.PdfString
import com.itextpdf.text.pdf.PdfWriter
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.PDSignature
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Generates deterministic, representative PDF fixtures for Phase 3 prototype benchmarks.
 * Covers all 9 fixture classes required by the Phase 3 validation matrix.
 */
data class PrototypeFixtures(
    val simpleText: File,
    val mergeCompanion: File,
    val multiPage20: File,
    val imageHeavy8: File,
    val scanned10: File,
    val hindiUnicode: File?,
    val hindiFontUsed: String?,
    val hindiExpectedText: String,
    val latinExpectedText: String,
    val mixedPageSizes: File,
    val rotatedAndCropped: File,
    val encryptedR5Itext: File,
    val encryptedR6PdfBox: File,
    val largeDoc50: File,
    val alreadyObjStm: File,
    val signedStub: File,
    val corrupted: File,
    val emptyFile: File
)

object PdfFixtureFactory {

    const val TEST_PASSWORD = "FlippPhase3!TestPw"
    const val WRONG_PASSWORD = "WrongPassword999"

    const val HINDI_SAMPLE = "नमस्ते फ्लिप दस्तावेज़ 2026 हिन्दी"
    const val LATIN_EXTENDED_SAMPLE = "café résumé €100 — naïve"

    private val DEVANAGARI_FONT_CANDIDATES = listOf(
        "/usr/local/share/android-cli/packs/1.1.17123800/preview/layoutlib/data/fonts/NotoSansDevanagari-VF.ttf",
        "/usr/share/fonts/truetype/noto/NotoSansDevanagari-Regular.ttf",
        "/system/fonts/NotoSansDevanagari-Regular.ttf"
    )

    private val LATIN_FONT_CANDIDATES = listOf(
        "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
    )

    fun createAll(context: Context, dir: File): PrototypeFixtures {
        PDFBoxResourceLoader.init(context.applicationContext)
        dir.mkdirs()

        val simpleText = createTextPdf(
            File(dir, "01_simple_text.pdf"),
            listOf("Flipp Phase 3 simple English document. Offline PDF engine evaluation baseline.")
        )
        val mergeCompanion = createTextPdf(
            File(dir, "01b_merge_companion.pdf"),
            listOf(
                "Companion PDF Page 1 — MERGE_SECOND_ALPHA",
                "Companion PDF Page 2 — MERGE_SECOND_BETA"
            )
        )
        val multiPage20 = createTextPdf(
            File(dir, "02_multipage_20.pdf"),
            (1..20).map { i -> "PAGE_MARKER_${i.toString().padStart(2, '0')} — " + "Flipp offline benchmark paragraph line. ".repeat(14) }
        )
        val imageHeavy8 = createImageHeavyPdf(File(dir, "03_image_heavy_8.pdf"), pageCount = 8, width = 800, height = 600, quality = 88)
        val scanned10 = createImageHeavyPdf(File(dir, "04_scanned_10.pdf"), pageCount = 10, width = 1200, height = 1600, quality = 85)
        val (hindiFile, fontUsed) = createUnicodeHindiPdf(File(dir, "05_hindi_unicode.pdf"))
        val mixedPageSizes = createMixedPageSizesPdf(File(dir, "06_mixed_sizes.pdf"))
        val rotatedAndCropped = createRotatedAndCroppedPdf(File(dir, "07_rotated_cropped.pdf"))
        val encryptedR5 = encryptWithItextR5(simpleText, File(dir, "08a_encrypted_r5.pdf"), TEST_PASSWORD)
        val encryptedR6 = encryptWithPdfBoxR6(simpleText, File(dir, "08b_encrypted_r6.pdf"), TEST_PASSWORD)
        val largeDoc50 = createLargeMixedPdf(File(dir, "09_large_50.pdf"), pageCount = 50)
        val alreadyObjStm = compressWithItextObjStm(multiPage20, File(dir, "10_already_objstm.pdf"))
        val signedStub = createSignedStubPdf(File(dir, "11_signed_stub.pdf"))
        val corrupted = File(dir, "12_corrupted.pdf").apply { writeText("NOT_A_VALID_PDF_HEADER_%GARBAGE_DATA") }
        val emptyFile = File(dir, "13_empty.pdf").apply { createNewFile() }

        return PrototypeFixtures(
            simpleText = simpleText,
            mergeCompanion = mergeCompanion,
            multiPage20 = multiPage20,
            imageHeavy8 = imageHeavy8,
            scanned10 = scanned10,
            hindiUnicode = hindiFile,
            hindiFontUsed = fontUsed,
            hindiExpectedText = HINDI_SAMPLE,
            latinExpectedText = LATIN_EXTENDED_SAMPLE,
            mixedPageSizes = mixedPageSizes,
            rotatedAndCropped = rotatedAndCropped,
            encryptedR5Itext = encryptedR5,
            encryptedR6PdfBox = encryptedR6,
            largeDoc50 = largeDoc50,
            alreadyObjStm = alreadyObjStm,
            signedStub = signedStub,
            corrupted = corrupted,
            emptyFile = emptyFile
        )
    }

    private fun createTextPdf(target: File, pages: List<String>): File {
        FileOutputStream(target).use { out ->
            val doc = Document(PageSize.A4, 48f, 48f, 48f, 48f)
            val writer = PdfWriter.getInstance(doc, out)
            // Keep streams uncompressed on simple/multi fixtures to reflect real-world unoptimized inputs.
            writer.compressionLevel = 0
            doc.open()
            doc.addTitle(target.nameWithoutExtension)
            pages.forEachIndexed { idx, text ->
                if (idx > 0) doc.newPage()
                doc.add(Paragraph(text))
            }
            doc.close()
            writer.close()
        }
        return target
    }

    private fun generateJpegBytes(width: Int, height: Int, seed: Int, quality: Int): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        return try {
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.rgb(245, 243, 238))
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            for (stripe in 0 until 12) {
                paint.color = Color.rgb(
                    (seed * 37 + stripe * 19) % 200,
                    (seed * 53 + stripe * 29) % 200,
                    (seed * 71 + stripe * 41) % 200
                )
                val y = stripe * (height / 12f)
                canvas.drawRect(24f, y + 6f, width - 24f, y + height / 15f, paint)
            }
            paint.color = Color.DKGRAY
            paint.textSize = (height / 24f).coerceAtLeast(18f)
            canvas.drawText("SCAN_PAGE_$seed", 48f, height / 2f, paint)
            ByteArrayOutputStream().also { baos ->
                bmp.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            }.toByteArray()
        } finally {
            bmp.recycle()
        }
    }

    private fun createImageHeavyPdf(target: File, pageCount: Int, width: Int, height: Int, quality: Int): File {
        FileOutputStream(target).use { out ->
            val doc = Document(PageSize.A4, 24f, 24f, 24f, 24f)
            val writer = PdfWriter.getInstance(doc, out)
            doc.open()
            for (i in 1..pageCount) {
                if (i > 1) doc.newPage()
                val imgBytes = generateJpegBytes(width, height, i, quality)
                val img = ItextImage.getInstance(imgBytes)
                img.scaleToFit(PageSize.A4.width - 48f, PageSize.A4.height - 48f)
                img.setAbsolutePosition(24f, 24f)
                doc.add(img)
                doc.add(Paragraph("Image page $i"))
            }
            doc.close()
            writer.close()
        }
        return target
    }

    private fun createUnicodeHindiPdf(target: File): Pair<File?, String?> {
        val devFont = DEVANAGARI_FONT_CANDIDATES.map(::File).firstOrNull { it.isFile && it.length() > 0L }
        val latFont = LATIN_FONT_CANDIDATES.map(::File).firstOrNull { it.isFile && it.length() > 0L }
        if (devFont == null && latFont == null) return null to null

        return try {
            PDDocument().use { doc ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    var y = 760f
                    if (latFont != null) {
                        val latinPdFont = PDType0Font.load(doc, latFont)
                        cs.beginText()
                        cs.setFont(latinPdFont, 14f)
                        cs.newLineAtOffset(48f, y)
                        cs.showText(LATIN_EXTENDED_SAMPLE)
                        cs.endText()
                        y -= 36f
                    }
                    if (devFont != null) {
                        val hindiPdFont = PDType0Font.load(doc, devFont)
                        cs.beginText()
                        cs.setFont(hindiPdFont, 16f)
                        cs.newLineAtOffset(48f, y)
                        cs.showText(HINDI_SAMPLE)
                        cs.endText()
                    }
                }
                doc.save(target)
            }
            target to listOfNotNull(latFont?.name, devFont?.name).joinToString(" + ")
        } catch (e: Exception) {
            System.out.println("[FIXTURE] Hindi PDF creation warning: ${e.javaClass.simpleName}: ${e.message}")
            null to "${devFont?.name ?: "none"} (FAILED: ${e.javaClass.simpleName})"
        }
    }

    private fun createMixedPageSizesPdf(target: File): File {
        val sizes = listOf(
            PageSize.A4,                    // 595 x 842
            PageSize.LETTER.rotate(),       // 792 x 612 (Landscape)
            PageSize.LEGAL,                 // 612 x 1008
            Rectangle(200f, 200f)           // Square
        )
        FileOutputStream(target).use { out ->
            val doc = Document(sizes.first(), 24f, 24f, 24f, 24f)
            val writer = PdfWriter.getInstance(doc, out)
            doc.open()
            sizes.forEachIndexed { idx, rect ->
                if (idx > 0) {
                    doc.pageSize = rect
                    doc.newPage()
                }
                doc.add(Paragraph("Size page ${idx + 1}: ${rect.width.toInt()}x${rect.height.toInt()} pt"))
            }
            doc.close()
            writer.close()
        }
        return target
    }

    private fun createRotatedAndCroppedPdf(target: File): File {
        val temp = File(target.parentFile, "${target.nameWithoutExtension}_raw.pdf")
        FileOutputStream(temp).use { out ->
            val doc = Document(Rectangle(600f, 800f))
            val writer = PdfWriter.getInstance(doc, out)
            doc.open()
            listOf(0, 90, 180, 270).forEachIndexed { idx, rot ->
                if (idx > 0) doc.newPage()
                doc.add(Paragraph("Rotated page rot=$rot"))
            }
            doc.close()
            writer.close()
        }
        val reader = PdfReader(temp.absolutePath)
        try {
            FileOutputStream(target).use { out ->
                val stamper = PdfStamper(reader, out)
                try {
                    listOf(0, 90, 180, 270).forEachIndexed { idx, rot ->
                        val dict: PdfDictionary = reader.getPageN(idx + 1)
                        dict.put(PdfName.ROTATE, PdfNumber(rot))
                        dict.put(PdfName.CROPBOX, com.itextpdf.text.pdf.PdfArray(floatArrayOf(50f, 60f, 550f, 740f)))
                    }
                } finally {
                    stamper.close()
                }
            }
        } finally {
            reader.close()
            temp.delete()
        }
        return target
    }

    private fun encryptWithItextR5(src: File, target: File, password: String): File {
        val reader = PdfReader(src.absolutePath)
        try {
            FileOutputStream(target).use { out ->
                val stamper = PdfStamper(reader, out)
                try {
                    val pwBytes = password.toByteArray(Charsets.UTF_8)
                    stamper.setEncryption(
                        pwBytes,
                        pwBytes,
                        PdfWriter.ALLOW_PRINTING or PdfWriter.ALLOW_COPY,
                        PdfWriter.ENCRYPTION_AES_256
                    )
                } finally {
                    stamper.close()
                }
            }
        } finally {
            reader.close()
        }
        return target
    }

    private fun encryptWithPdfBoxR6(src: File, target: File, password: String): File {
        PDDocument.load(src).use { doc ->
            val ap = AccessPermission().apply {
                setCanPrint(true)
                setCanExtractContent(true)
                setCanExtractForAccessibility(false)
                setCanModify(false)
            }
            val spp = StandardProtectionPolicy(password, password, ap).apply {
                encryptionKeyLength = 256
                permissions = ap
            }
            doc.protect(spp)
            doc.save(target)
        }
        return target
    }

    private fun createLargeMixedPdf(target: File, pageCount: Int): File {
        FileOutputStream(target).use { out ->
            val doc = Document(PageSize.A4, 36f, 36f, 36f, 36f)
            val writer = PdfWriter.getInstance(doc, out)
            writer.compressionLevel = 0
            doc.open()
            val smallImg = generateJpegBytes(320, 240, 7, 80)
            for (i in 1..pageCount) {
                if (i > 1) doc.newPage()
                doc.add(Paragraph("LARGE_DOC_PAGE_$i — " + "Benchmark payload text content. ".repeat(18)))
                if (i % 5 == 0) {
                    val img = ItextImage.getInstance(smallImg)
                    img.scaleToFit(240f, 180f)
                    doc.add(img)
                }
            }
            doc.close()
            writer.close()
        }
        return target
    }

    private fun compressWithItextObjStm(src: File, target: File): File {
        val reader = PdfReader(src.absolutePath)
        try {
            FileOutputStream(target).use { out ->
                val stamper = PdfStamper(reader, out)
                try {
                    stamper.setFullCompression()
                    stamper.writer.compressionLevel = 9
                } finally {
                    stamper.close()
                }
            }
        } finally {
            reader.close()
        }
        return target
    }

    private fun createSignedStubPdf(target: File): File {
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            val sig = PDSignature().apply {
                setFilter(PDSignature.FILTER_ADOBE_PPKLITE)
                setSubFilter(PDSignature.SUBFILTER_ADBE_PKCS7_DETACHED)
                name = "Test Signer"
            }
            doc.addSignature(sig)
            doc.save(target)
        }
        return target
    }
}
