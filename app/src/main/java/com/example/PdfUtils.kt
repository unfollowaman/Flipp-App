package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import com.itextpdf.text.BaseColor
import com.itextpdf.text.Document
import com.itextpdf.text.Element
import com.itextpdf.text.Font
import com.itextpdf.text.Image
import com.itextpdf.text.Paragraph
import com.itextpdf.text.PageSize
import com.itextpdf.text.Rectangle
import com.itextpdf.text.pdf.BaseFont
import com.itextpdf.text.pdf.PdfContentByte
import com.itextpdf.text.pdf.PdfGState
import com.itextpdf.text.pdf.PdfCopy
import com.itextpdf.text.pdf.PdfReader
import com.itextpdf.text.pdf.PdfStamper
import com.itextpdf.text.pdf.PdfWriter
import com.itextpdf.text.pdf.parser.PdfTextExtractor
import com.itextpdf.text.exceptions.BadPasswordException
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class ConvertedPageResult(
    val pageIndex: Int,
    val filename: String,
    val file: ScratchArtifact,
    val bitmap: Bitmap?
)

class ConversionResult(
    val pages: List<ConvertedPageResult>,
    val zipFile: ScratchArtifact
) : Closeable {
    private var closed = false

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        pages.forEach { page ->
            page.file.close()
            page.bitmap?.recycle()
        }
        zipFile.close()
    }
}

object PdfUtils {

    private const val MAX_RENDER_EDGE = 4096
    private const val MAX_IMAGE_EMBED_EDGE = 2400
    private val unethicalReadingLock = Any()

    private fun computeBoundedSize(pageWidth: Int, pageHeight: Int, scale: Int, maxEdge: Int = MAX_RENDER_EDGE): Pair<Int, Int> {
        val rawW = (pageWidth * scale).coerceAtLeast(1)
        val rawH = (pageHeight * scale).coerceAtLeast(1)
        val longest = maxOf(rawW, rawH)
        return if (longest > maxEdge) {
            val factor = maxEdge.toFloat() / longest.toFloat()
            Pair((rawW * factor).toInt().coerceAtLeast(1), (rawH * factor).toInt().coerceAtLeast(1))
        } else {
            Pair(rawW, rawH)
        }
    }

    /**
     * Renders all pages of a PDF to a ZIP output stream.
     */
    fun convertPdfToPngZip(
        context: Context,
        pdfUri: Uri,
        scale: Int,
        outputStream: OutputStream,
        onProgress: (Int, Int) -> Unit
    ) {
        val contentResolver = context.contentResolver
        val pfd = contentResolver.openFileDescriptor(pdfUri, "r") ?: throw Exception("Failed to open file descriptor")

        pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                val pageCount = renderer.pageCount
                val zipOut = ZipOutputStream(outputStream.buffered())
                zipOut.setLevel(Deflater.NO_COMPRESSION)

                try {
                    var reusableBitmap: Bitmap? = null
                    try {
                        for (i in 0 until pageCount) {
                            renderer.openPage(i).use { page ->
                                val (width, height) = computeBoundedSize(page.width, page.height, scale.coerceIn(1, 4))

                                val bitmap = if (reusableBitmap != null && !reusableBitmap.isRecycled && reusableBitmap.width == width && reusableBitmap.height == height) {
                                    reusableBitmap.eraseColor(Color.TRANSPARENT)
                                    reusableBitmap
                                } else {
                                    reusableBitmap?.let { if (!it.isRecycled) it.recycle() }
                                    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                                        reusableBitmap = it
                                    }
                                }

                                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                                val entry = ZipEntry("page_${i + 1}.png")
                                zipOut.putNextEntry(entry)
                                bitmap.compress(Bitmap.CompressFormat.PNG, 100, zipOut)
                                zipOut.closeEntry()

                                onProgress(i + 1, pageCount)
                            }
                        }
                    } finally {
                        reusableBitmap?.let { if (!it.isRecycled) it.recycle() }
                    }
                    zipOut.finish()
                    zipOut.flush()
                } finally {
                    zipOut.close()
                }
            }
        }
    }

    /**
     * Gets total page count of a PDF using Android PdfRenderer.
     */
    fun getPdfPageCount(context: Context, pdfUri: Uri): Int {
        val contentResolver = context.contentResolver
        return contentResolver.openFileDescriptor(pdfUri, "r")?.use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                renderer.pageCount
            }
        } ?: 0
    }

    /**
     * Combines multiple images into a single PDF.
     */
    fun combineImagesToPdf(
        context: Context,
        imageUris: List<Uri>,
        pageSizeOption: String, // "A4", "LETTER", "AUTO"
        outputStream: OutputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        orientation: String = "PORTRAIT" // "PORTRAIT", "LANDSCAPE"
    ) {
        if (imageUris.isEmpty()) throw IllegalArgumentException("No images selected")
        val total = imageUris.size
        val optionUpper = pageSizeOption.uppercase()
        val isAuto = optionUpper == "AUTO"
        val isLandscape = orientation.uppercase() == "LANDSCAPE"

        val baseSize = when (optionUpper) {
            "A4" -> PageSize.A4
            "LETTER" -> PageSize.LETTER
            else -> PageSize.A4
        }
        val docSize = if (isLandscape && !isAuto) baseSize.rotate() else baseSize

        val bufferedOut = outputStream.buffered()
        val doc = Document(docSize, 36f, 36f, 36f, 36f)
        val writer = PdfWriter.getInstance(doc, bufferedOut)

        doc.open()
        var addedPages = 0
        try {
            for ((index, uri) in imageUris.withIndex()) {
                val imageBytes = prepareNormalizedImageBytes(context, uri) ?: continue
                val image = Image.getInstance(imageBytes)

                if (isAuto) {
                    val rect = Rectangle(image.width, image.height)
                    doc.setPageSize(rect)
                    doc.newPage()
                    image.setAbsolutePosition(0f, 0f)
                    doc.add(image)
                } else {
                    doc.newPage()
                    val targetWidth = doc.pageSize.width - doc.leftMargin() - doc.rightMargin()
                    val targetHeight = doc.pageSize.height - doc.topMargin() - doc.bottomMargin()

                    image.scaleToFit(targetWidth, targetHeight)

                    val x = (doc.pageSize.width - image.scaledWidth) / 2f
                    val y = (doc.pageSize.height - image.scaledHeight) / 2f
                    image.setAbsolutePosition(x, y)
                    doc.add(image)
                }
                addedPages++
                onProgress(index + 1, total)
            }
            if (addedPages == 0) {
                throw IllegalArgumentException("None of the selected images could be read")
            }
            doc.close()
            writer.close()
            bufferedOut.flush()
        } catch (e: Throwable) {
            try {
                if (doc.isOpen) doc.close()
            } catch (_: Throwable) {}
            try {
                writer.close()
            } catch (_: Throwable) {}
            throw e
        }
    }

    /**
     * Merges multiple PDF files into one.
     */
    fun mergePdfs(
        context: Context,
        pdfUris: List<Uri>,
        outputStream: OutputStream,
        onProgress: (Int, Int) -> Unit
    ) {
        if (pdfUris.isEmpty()) throw IllegalArgumentException("No PDF files selected to merge")
        val bufferedOut = outputStream.buffered()
        val doc = Document()
        val copy = PdfCopy(doc, bufferedOut)
        doc.open()

        var importedPages = 0
        try {
            val total = pdfUris.size
            for ((index, uri) in pdfUris.withIndex()) {
                val inputStream = context.contentResolver.openInputStream(uri)
                    ?: throw java.io.FileNotFoundException("File not found: $uri")
                inputStream.use { stream ->
                    val reader = PdfReader(stream)
                    try {
                        val numPages = reader.numberOfPages
                        for (p in 1..numPages) {
                            copy.addPage(copy.getImportedPage(reader, p))
                            importedPages++
                        }
                        copy.freeReader(reader)
                    } finally {
                        reader.close()
                    }
                }
                onProgress(index + 1, total)
            }
            if (importedPages == 0) {
                throw IllegalArgumentException("Selected PDFs contain no pages")
            }
            doc.close()
            copy.close()
            bufferedOut.flush()
        } catch (e: Throwable) {
            try {
                if (doc.isOpen) doc.close()
            } catch (_: Throwable) {}
            try {
                copy.close()
            } catch (_: Throwable) {}
            throw e
        }
    }

    /**
     * Extracts a page range from a PDF.
     */
    fun splitPdf(
        context: Context,
        pdfUri: Uri,
        startPage: Int,
        endPage: Int,
        outputStream: OutputStream
    ) {
        val inputStream = context.contentResolver.openInputStream(pdfUri)
            ?: throw java.io.FileNotFoundException("Failed to open input stream: $pdfUri")
        inputStream.use { stream ->
            val reader = PdfReader(stream)
            try {
                val numPages = reader.numberOfPages
                if (startPage < 1 || endPage > numPages || startPage > endPage) {
                    throw IllegalArgumentException("No valid pages in range.")
                }

                val bufferedOut = outputStream.buffered()
                val doc = Document()
                val copy = PdfCopy(doc, bufferedOut)
                doc.open()
                try {
                    for (p in startPage..endPage) {
                        copy.addPage(copy.getImportedPage(reader, p))
                    }
                    doc.close()
                    copy.close()
                } catch (e: Throwable) {
                    try {
                        if (doc.isOpen) doc.close()
                    } catch (_: Throwable) {}
                    try {
                        copy.close()
                    } catch (_: Throwable) {}
                    throw e
                }
            } finally {
                reader.close()
            }
        }
    }

    /**
     * Encrypts a PDF file using AES-256 password encryption.
     */
    fun protectPdf(
        context: Context,
        pdfUri: Uri,
        password: String,
        outputStream: OutputStream
    ) {
        require(password.isNotEmpty()) { "Password cannot be empty" }
        val inputStream = context.contentResolver.openInputStream(pdfUri)
            ?: throw Exception("Failed to open input stream for PDF")
        inputStream.use { stream ->
            val reader = PdfReader(stream)
            try {
                val bufferedOut = outputStream.buffered()
                val stamper = PdfStamper(reader, bufferedOut)
                try {
                    stamper.setEncryption(
                        password.toByteArray(),
                        password.toByteArray(),
                        PdfWriter.ALLOW_PRINTING or PdfWriter.ALLOW_COPY,
                        PdfWriter.ENCRYPTION_AES_256
                    )
                } finally {
                    stamper.close()
                }
                bufferedOut.flush()
            } finally {
                reader.close()
            }
        }
    }

    /**
     * Stitche page numbers onto an existing PDF with coordinates and custom font.
     */
    fun addPageNumbers(
        context: Context,
        pdfUri: Uri,
        position: String, // "top-left", "top-center", "top-right", "bottom-left", "bottom-center", "bottom-right"
        startNumber: Int,
        outputStream: OutputStream
    ) {
        context.contentResolver.openInputStream(pdfUri)?.use { inputStream ->
            val reader = PdfReader(inputStream)
            try {
                val totalPages = reader.numberOfPages
                val bufferedOut = outputStream.buffered()
                val stamper = PdfStamper(reader, bufferedOut)
                try {
                    val baseFont = BaseFont.createFont(BaseFont.HELVETICA_BOLD, BaseFont.WINANSI, BaseFont.EMBEDDED)

                    val fontSize = 11f
                    val margin = 36f

                    val isLeft = position.contains("left")
                    val isCenter = position.contains("center")
                    val isTop = position.contains("top")

                    val alignment = when {
                        isLeft -> Element.ALIGN_LEFT
                        isCenter -> Element.ALIGN_CENTER
                        else -> Element.ALIGN_RIGHT
                    }

                    for (i in 1..totalPages) {
                        val overContent = stamper.getOverContent(i)
                        val pageSize = reader.getPageSize(i)
                        val width = pageSize.width
                        val height = pageSize.height

                        val currentNumber = startNumber + (i - 1)
                        val labelText = currentNumber.toString()

                        val x = when {
                            isLeft -> margin
                            isCenter -> width / 2f
                            else -> width - margin
                        }

                        val y = if (isTop) height - margin else margin

                        overContent.beginText()
                        overContent.setFontAndSize(baseFont, fontSize)
                        overContent.showTextAligned(alignment, labelText, x, y, 0f)
                        overContent.endText()
                    }
                } finally {
                    stamper.close()
                }
                bufferedOut.flush()
            } finally {
                reader.close()
            }
        } ?: throw Exception("Failed to open file descriptor")
    }

    /**
     * Converts text to a PDF file.
     */
    fun textToPdf(
        context: Context,
        text: String,
        pageSizeOption: String, // "A4", "LETTER"
        fontSize: Float,
        margin: Float,
        alignment: String, // "left", "center", "right", "justified"
        outputStream: OutputStream
    ) {
        val docSize = when (pageSizeOption.uppercase()) {
            "A4" -> PageSize.A4
            "LETTER" -> PageSize.LETTER
            else -> PageSize.A4
        }

        val bufferedOut = outputStream.buffered()
        val doc = Document(docSize, margin, margin, margin, margin)
        val writer = PdfWriter.getInstance(doc, bufferedOut)

        doc.open()
        try {
            val baseFont = BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.EMBEDDED)
            val font = Font(baseFont, fontSize)

            val paragraph = Paragraph(text.ifEmpty { " " }, font)

            when (alignment.lowercase()) {
                "left" -> paragraph.alignment = Element.ALIGN_LEFT
                "center" -> paragraph.alignment = Element.ALIGN_CENTER
                "right" -> paragraph.alignment = Element.ALIGN_RIGHT
                "justified" -> paragraph.alignment = Element.ALIGN_JUSTIFIED
                else -> paragraph.alignment = Element.ALIGN_LEFT
            }

            doc.add(paragraph)
            doc.close()
            writer.close()
            bufferedOut.flush()
        } catch (e: Throwable) {
            try {
                if (doc.isOpen) doc.close()
            } catch (_: Throwable) {}
            try {
                writer.close()
            } catch (_: Throwable) {}
            throw e
        }
    }

    /**
     * Extracts text from a PDF file.
     */
    fun extractTextFromPdf(
        context: Context,
        pdfUri: Uri,
        onProgress: (Int, Int) -> Unit
    ): String {
        val inputStream = context.contentResolver.openInputStream(pdfUri)
            ?: throw Exception("Failed to open input stream for PDF")
        return inputStream.use { stream ->
            val reader = PdfReader(stream)
            try {
                val numPages = reader.numberOfPages
                val stringBuilder = StringBuilder()
                for (i in 1..numPages) {
                    val textFromPage = PdfTextExtractor.getTextFromPage(reader, i)
                    if (!textFromPage.isNullOrBlank()) {
                        if (stringBuilder.isNotEmpty()) {
                            stringBuilder.append('\n').append('\n')
                        }
                        stringBuilder.append(textFromPage.trim())
                    }
                    onProgress(i, numPages)
                }
                stringBuilder.toString()
            } finally {
                reader.close()
            }
        }
    }

    private fun readBytesFromUri(context: Context, uri: Uri): ByteArray? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
        } catch (_: Exception) {
            null
        }
    }

    private fun prepareNormalizedImageBytes(context: Context, uri: Uri): ByteArray? {
        return try {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { input ->
                android.graphics.BitmapFactory.decodeStream(input, null, bounds)
            } ?: return null

            val origW = bounds.outWidth
            val origH = bounds.outHeight
            if (origW <= 0 || origH <= 0) return null

            val orientation = ImageUtils.readExifOrientation(context, uri)
            val needsOrientation = orientation != androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL &&
                orientation != androidx.exifinterface.media.ExifInterface.ORIENTATION_UNDEFINED
            val needsDownscale = maxOf(origW, origH) > MAX_IMAGE_EMBED_EDGE

            if (!needsOrientation && !needsDownscale) {
                return readBytesFromUri(context, uri)
            }

            val normalized = ImageUtils.decodeNormalizedBitmap(context, uri, MAX_IMAGE_EMBED_EDGE)
                ?: return null
            try {
                val baos = ByteArrayOutputStream()
                normalized.compress(Bitmap.CompressFormat.JPEG, 92, baos)
                baos.toByteArray()
            } finally {
                if (!normalized.isRecycled) normalized.recycle()
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Converts PDF pages to individual image files (PNG/JPG) and compiles them into a ZIP archive.
     */
    fun convertPdfToImages(
        context: Context,
        pdfUri: Uri,
        format: String = "PNG",
        scale: Int = 2,
        pageRange: IntRange? = null,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): ConversionResult {
        val isJpg = format.uppercase() == "JPG" || format.uppercase() == "JPEG"
        val extension = if (isJpg) "jpg" else "png"
        val compressFormat = if (isJpg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG
        val compressQuality = if (isJpg) 85 else 100

        val operation = ScratchFileManager.beginOperation(context.cacheDir)
        val results = mutableListOf<ConvertedPageResult>()

        try {
            val zipFile = operation.createTempFile("converted_images_", ".zip")
            val pfd = context.contentResolver.openFileDescriptor(pdfUri, "r")
                ?: throw Exception("Failed to open file descriptor for PDF")
            pfd.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    val totalPages = renderer.pageCount
                    val range = pageRange ?: (0 until totalPages)
                    val validRange = range.filter { it in 0 until totalPages }
                    val count = validRange.size
                    if (count == 0) {
                        throw IllegalArgumentException("No valid pages selected to convert")
                    }

                    ZipOutputStream(operation.openOutputStream(zipFile).buffered()).use { zipOut ->
                        if (!isJpg) {
                            zipOut.setLevel(Deflater.NO_COMPRESSION)
                        }

                        for ((index, pageIndex) in validRange.withIndex()) {
                            renderer.openPage(pageIndex).use { page ->
                                val (width, height) = computeBoundedSize(page.width, page.height, scale.coerceIn(1, 4))
                                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                                var thumbBitmap: Bitmap? = null
                                try {
                                    if (isJpg) bitmap.eraseColor(Color.WHITE)
                                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                                    val filename = "page-${String.format("%03d", pageIndex + 1)}.$extension"
                                    val pageFile = operation.createTempFile("page_${pageIndex + 1}_", ".$extension")
                                    operation.openOutputStream(pageFile).use { fos ->
                                        bitmap.compress(compressFormat, compressQuality, fos)
                                        fos.flush()
                                    }

                                    zipOut.putNextEntry(ZipEntry(filename))
                                    operation.openInputStream(pageFile).use { it.copyTo(zipOut) }
                                    zipOut.closeEntry()

                                    // Downsample thumbnail via Matrix + Canvas without intermediate Bitmap.createScaledBitmap.
                                    val thumbScale = 300f / maxOf(width, height).coerceAtLeast(1)
                                    val thumbWidth = maxOf(1, (width * thumbScale).toInt())
                                    val thumbHeight = maxOf(1, (height * thumbScale).toInt())
                                    thumbBitmap = Bitmap.createBitmap(thumbWidth, thumbHeight, Bitmap.Config.ARGB_8888).also { target ->
                                        val canvas = android.graphics.Canvas(target)
                                        val matrix = android.graphics.Matrix().apply {
                                            postScale(thumbWidth.toFloat() / width.toFloat(), thumbHeight.toFloat() / height.toFloat())
                                        }
                                        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
                                        canvas.drawBitmap(bitmap, matrix, paint)
                                    }

                                    val pageArtifact = operation.retain(pageFile)
                                    try {
                                        results.add(
                                            ConvertedPageResult(
                                                pageIndex = pageIndex,
                                                filename = filename,
                                                file = pageArtifact,
                                                bitmap = thumbBitmap
                                            )
                                        )
                                    } catch (exception: Throwable) {
                                        pageArtifact.close()
                                        throw exception
                                    }
                                    thumbBitmap = null
                                } finally {
                                    if (!bitmap.isRecycled) bitmap.recycle()
                                    thumbBitmap?.let { if (!it.isRecycled) it.recycle() }
                                }
                            }

                            onProgress(index + 1, count)
                        }
                        zipOut.finish()
                    }
                }
            }

            if (!zipFile.isFile || zipFile.length() <= 0L) {
                throw IllegalStateException("Generated image archive is empty")
            }
            val zipArtifact = operation.retain(zipFile)
            return try {
                ConversionResult(pages = results, zipFile = zipArtifact)
            } catch (exception: Throwable) {
                zipArtifact.close()
                throw exception
            }
        } catch (exception: Throwable) {
            results.forEach { page ->
                page.file.close()
                page.bitmap?.let { if (!it.isRecycled) it.recycle() }
            }
            throw exception
        } finally {
            operation.close()
        }
    }

    /**
     * Splits a PDF into multiple documents of N pages each, bundled into a ZIP file.
     */
    fun splitPdfEveryNPages(
        context: Context,
        pdfUri: Uri,
        n: Int,
        outputStream: OutputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ) {
        val inputStream = context.contentResolver.openInputStream(pdfUri)
            ?: throw Exception("Failed to open input stream")
        inputStream.use { stream ->
            val reader = PdfReader(stream)
            try {
                val numPages = reader.numberOfPages
                if (n < 1 || numPages == 0) {
                    throw IllegalArgumentException("Invalid split configuration")
                }

                val chunks = (1..numPages).chunked(n)
                ZipOutputStream(outputStream.buffered()).use { zipOut ->
                    for ((index, chunk) in chunks.withIndex()) {
                        val start = chunk.first()
                        val end = chunk.last()
                        val entryName = "split_part_${index + 1}_pages_${start}-${end}.pdf"
                        zipOut.putNextEntry(ZipEntry(entryName))

                        val doc = Document()
                        val copy = PdfCopy(doc, zipOut)
                        copy.setCloseStream(false)
                        doc.open()
                        try {
                            for (p in chunk) {
                                copy.addPage(copy.getImportedPage(reader, p))
                            }
                            doc.close()
                            copy.close()
                        } catch (e: Throwable) {
                            try {
                                if (doc.isOpen) doc.close()
                            } catch (_: Throwable) {}
                            try {
                                copy.close()
                            } catch (_: Throwable) {}
                            throw e
                        }
                        zipOut.closeEntry()
                        onProgress(index + 1, chunks.size)
                    }
                    zipOut.finish()
                }
            } finally {
                reader.close()
            }
        }
    }

    /**
     * Checks whether a PDF file is encrypted/password-protected.
     */
    fun isPdfEncrypted(context: Context, pdfUri: Uri): Boolean {
        try {
            context.contentResolver.openFileDescriptor(pdfUri, "r")?.use { pfd ->
                try {
                    val renderer = PdfRenderer(pfd)
                    renderer.close()
                } catch (e: SecurityException) {
                    return true
                }
            }
        } catch (e: Throwable) {
            // Check via PdfReader
        }
        return try {
            context.contentResolver.openInputStream(pdfUri)?.use { stream ->
                val reader = PdfReader(stream)
                try {
                    reader.isEncrypted
                } finally {
                    reader.close()
                }
            } ?: false
        } catch (e: BadPasswordException) {
            true
        } catch (e: Throwable) {
            false
        }
    }

    /**
     * Decrypts an encrypted PDF with the provided password.
     */
    fun unlockPdf(
        context: Context,
        pdfUri: Uri,
        password: String,
        outputStream: OutputStream
    ) {
        val stream = context.contentResolver.openInputStream(pdfUri)
            ?: throw Exception("Failed to open input stream")
        stream.use { s ->
            val reader = PdfReader(s, password.toByteArray())
            try {
                val stamper = PdfStamper(reader, outputStream.buffered())
                stamper.close()
            } finally {
                reader.close()
            }
        }
    }

    /**
     * Stamps a signature image onto the specified page of a PDF.
     */
    fun signPdf(
        context: Context,
        pdfUri: Uri,
        signatureBitmap: Bitmap,
        pageIndex: Int, // 1-based index
        xRatio: Float,
        yRatio: Float,
        widthRatio: Float,
        heightRatio: Float,
        outputStream: OutputStream
    ) {
        require(!signatureBitmap.isRecycled && signatureBitmap.width > 0 && signatureBitmap.height > 0) {
            "Signature image is missing or invalid"
        }
        val stream = context.contentResolver.openInputStream(pdfUri)
            ?: throw Exception("Failed to open input stream")
        stream.use { s ->
            val reader = PdfReader(s)
            try {
                val bufferedOut = outputStream.buffered()
                val stamper = PdfStamper(reader, bufferedOut)
                try {
                    val targetPage = if (pageIndex in 1..reader.numberOfPages) pageIndex else 1
                    val overContent = stamper.getOverContent(targetPage)
                    val pageSize = reader.getPageSize(targetPage)

                    val streamBytes = ByteArrayOutputStream()
                    signatureBitmap.compress(Bitmap.CompressFormat.PNG, 100, streamBytes)
                    val image = Image.getInstance(streamBytes.toByteArray())

                    val targetWidth = pageSize.width * widthRatio.coerceIn(0.1f, 0.9f)
                    val targetHeight = (targetWidth / signatureBitmap.width) * signatureBitmap.height
                    image.scaleToFit(targetWidth, targetHeight)

                    val x = (pageSize.width * xRatio).coerceIn(0f, (pageSize.width - targetWidth).coerceAtLeast(0f))
                    val y = (pageSize.height * (1f - yRatio) - targetHeight).coerceIn(0f, (pageSize.height - targetHeight).coerceAtLeast(0f))

                    image.setAbsolutePosition(x, y)
                    overContent.addImage(image)
                } finally {
                    stamper.close()
                }
                bufferedOut.flush()
            } finally {
                reader.close()
            }
        }
    }

    /**
     * Deletes specified pages from a PDF.
     */
    fun deletePdfPages(
        context: Context,
        pdfUri: Uri,
        pagesToDelete: Set<Int>, // 1-based page indices
        outputStream: OutputStream
    ) {
        val stream = context.contentResolver.openInputStream(pdfUri)
            ?: throw Exception("Failed to open input stream")
        stream.use { s ->
            val reader = PdfReader(s)
            try {
                val total = reader.numberOfPages
                val remainingPages = (1..total).filter { it !in pagesToDelete }
                if (remainingPages.isEmpty()) {
                    throw IllegalArgumentException("Cannot delete all pages from PDF")
                }

                val bufferedOut = outputStream.buffered()
                val doc = Document()
                val copy = PdfCopy(doc, bufferedOut)
                doc.open()
                try {
                    for (p in remainingPages) {
                        copy.addPage(copy.getImportedPage(reader, p))
                    }
                    doc.close()
                    copy.close()
                    bufferedOut.flush()
                } catch (e: Throwable) {
                    try {
                        if (doc.isOpen) doc.close()
                    } catch (_: Throwable) {}
                    try {
                        copy.close()
                    } catch (_: Throwable) {}
                    throw e
                }
            } finally {
                reader.close()
            }
        }
    }

    /**
     * Reorders pages in a PDF according to the given order list.
     */
    fun reorderPdfPages(
        context: Context,
        pdfUri: Uri,
        newOrder: List<Int>, // 1-based page indices
        outputStream: OutputStream
    ) {
        val stream = context.contentResolver.openInputStream(pdfUri)
            ?: throw Exception("Failed to open input stream")
        stream.use { s ->
            val reader = PdfReader(s)
            try {
                val total = reader.numberOfPages
                val validOrder = newOrder.filter { it in 1..total }
                if (validOrder.isEmpty()) {
                    throw IllegalArgumentException("Invalid reorder list")
                }

                val bufferedOut = outputStream.buffered()
                val doc = Document()
                val copy = PdfCopy(doc, bufferedOut)
                doc.open()
                try {
                    for (p in validOrder) {
                        copy.addPage(copy.getImportedPage(reader, p))
                    }
                    doc.close()
                    copy.close()
                    bufferedOut.flush()
                } catch (e: Throwable) {
                    try {
                        if (doc.isOpen) doc.close()
                    } catch (_: Throwable) {}
                    try {
                        copy.close()
                    } catch (_: Throwable) {}
                    throw e
                }
            } finally {
                reader.close()
            }
        }
    }

    /**
     * Compresses a PDF file using full object stream compression.
     * Note: Rejects password-protected PDFs rather than bypassing owner permissions with global static flags.
     */
    fun compressPdf(
        context: Context,
        pdfUri: Uri,
        level: String = "RECOMMENDED", // "RECOMMENDED", "MAXIMUM"
        outputStream: OutputStream
    ) {
        val stream = context.contentResolver.openInputStream(pdfUri)
            ?: throw Exception("Failed to open input stream")
        stream.use { s ->
            val reader = PdfReader(s)
            try {
                val bufferedOut = outputStream.buffered()
                val stamper = PdfStamper(reader, bufferedOut)
                try {
                    stamper.setFullCompression()
                    stamper.writer.compressionLevel = if (level.uppercase() == "MAXIMUM") 9 else 6
                } finally {
                    stamper.close()
                }
                bufferedOut.flush()
            } finally {
                reader.close()
            }
        }
    }

    /**
     * Converts a PDF to an offline-compatible Word .docx document.
     */
    fun convertPdfToWordDocx(
        context: Context,
        pdfUri: Uri,
        outputStream: OutputStream
    ) {
        val extractedText = extractTextFromPdf(context, pdfUri) { _, _ -> }
        val paragraphs = extractedText.split("\n\n").filter { it.isNotBlank() }

        ZipOutputStream(outputStream.buffered()).use { zipOut ->
            // 1. [Content_Types].xml
            zipOut.putNextEntry(ZipEntry("[Content_Types].xml"))
            val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>""".trimIndent()
            zipOut.write(contentTypes.toByteArray(Charsets.UTF_8))
            zipOut.closeEntry()

            // 2. _rels/.rels
            zipOut.putNextEntry(ZipEntry("_rels/.rels"))
            val rels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>""".trimIndent()
            zipOut.write(rels.toByteArray(Charsets.UTF_8))
            zipOut.closeEntry()

            // 3. word/document.xml
            zipOut.putNextEntry(ZipEntry("word/document.xml"))
            val docXml = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>
""")
                for (para in paragraphs) {
                    append("    <w:p><w:r><w:t>")
                    append(escapeAndSanitizeXml(para))
                    append("</w:t></w:r></w:p>\n")
                }
                append("""    <w:sectPr/>
  </w:body>
</w:document>""")
            }
            zipOut.write(docXml.toByteArray(Charsets.UTF_8))
            zipOut.closeEntry()

            zipOut.finish()
        }
    }

    private fun escapeAndSanitizeXml(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            val code = ch.code
            val validXmlChar = code == 0x9 || code == 0xA || code == 0xD ||
                (code in 0x20..0xD7FF) || (code in 0xE000..0xFFFD)
            if (!validXmlChar) continue
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * Stamps text watermark onto each page of a PDF document.
     */
    fun addWatermarkToPdf(
        context: Context,
        pdfUri: Uri,
        watermarkText: String,
        opacity: Float = 0.5f,
        rotation: Float = 45f,
        fontSize: Float = 48f,
        outputStream: OutputStream,
        tiled: Boolean = false
    ) {
        val stream = context.contentResolver.openInputStream(pdfUri)
            ?: throw Exception("Failed to open input stream")
        stream.use { s ->
            val reader = PdfReader(s)
            try {
                val bufferedOut = outputStream.buffered()
                val stamper = PdfStamper(reader, bufferedOut)
                try {
                    val baseFont = BaseFont.createFont(BaseFont.HELVETICA_BOLD, BaseFont.WINANSI, BaseFont.EMBEDDED)
                    val gState = com.itextpdf.text.pdf.PdfGState()
                    gState.setFillOpacity(opacity.coerceIn(0.05f, 1f))

                    for (i in 1..reader.numberOfPages) {
                        val overContent = stamper.getOverContent(i)
                        val pageSize = reader.getPageSizeWithRotation(i)
                        val width = pageSize.width
                        val height = pageSize.height

                        overContent.saveState()
                        overContent.setGState(gState)
                        overContent.beginText()
                        if (tiled) {
                            val tileFontSize = (fontSize * 0.65f).coerceIn(14f, 44f)
                            overContent.setFontAndSize(baseFont, tileFontSize)
                            val cols = 3
                            val rows = 4
                            val stepX = width / cols
                            val stepY = height / rows
                            for (row in 0 until rows) {
                                for (col in 0 until cols) {
                                    val x = (col + 0.5f) * stepX
                                    val y = (row + 0.5f) * stepY
                                    overContent.showTextAligned(
                                        Element.ALIGN_CENTER,
                                        watermarkText,
                                        x,
                                        y,
                                        rotation
                                    )
                                }
                            }
                        } else {
                            overContent.setFontAndSize(baseFont, fontSize)
                            overContent.showTextAligned(
                                Element.ALIGN_CENTER,
                                watermarkText,
                                width / 2f,
                                height / 2f,
                                rotation
                            )
                        }
                        overContent.endText()
                        overContent.restoreState()
                    }
                } finally {
                    stamper.close()
                }
                bufferedOut.flush()
            } finally {
                reader.close()
            }
        }
    }

    /**
     * Stamps an annotation or markup overlay bitmap directly onto a page of a PDF.
     */
    fun stampOverlayOnPdfPage(
        context: Context,
        pdfUri: Uri,
        overlayBitmap: Bitmap,
        pageIndex: Int,
        outputStream: OutputStream
    ) {
        require(!overlayBitmap.isRecycled && overlayBitmap.width > 0 && overlayBitmap.height > 0) {
            "Overlay bitmap is invalid"
        }
        val stream = context.contentResolver.openInputStream(pdfUri)
            ?: throw Exception("Failed to open input stream")
        stream.use { s ->
            val reader = PdfReader(s)
            try {
                val bufferedOut = outputStream.buffered()
                val stamper = PdfStamper(reader, bufferedOut)
                try {
                    val targetPage = if (pageIndex in 1..reader.numberOfPages) pageIndex else 1
                    val overContent = stamper.getOverContent(targetPage)
                    val pageSize = reader.getPageSize(targetPage)

                    val streamBytes = ByteArrayOutputStream()
                    overlayBitmap.compress(Bitmap.CompressFormat.PNG, 100, streamBytes)
                    val image = Image.getInstance(streamBytes.toByteArray())
                    image.scaleToFit(pageSize.width, pageSize.height)
                    image.setAbsolutePosition(0f, 0f)

                    overContent.addImage(image)
                } finally {
                    stamper.close()
                }
                bufferedOut.flush()
            } finally {
                reader.close()
            }
        }
    }

    /**
     * Reads the visible page box and rotation using zero-based page indexing, matching PdfRenderer.
     */
    fun getPdfPageGeometry(context: Context, pdfUri: Uri, pageIndex: Int): PdfPageGeometry {
        val stream = context.contentResolver.openInputStream(pdfUri)
            ?: throw Exception("Failed to open input stream")
        return stream.use { input ->
            val reader = PdfReader(input)
            try {
                require(pageIndex in 0 until reader.numberOfPages) { "PDF page index is out of range" }
                val pageNumber = pageIndex + 1
                val pageBox = reader.getCropBox(pageNumber) ?: reader.getPageSize(pageNumber)
                PdfPageGeometry(
                    left = pageBox.left,
                    bottom = pageBox.bottom,
                    width = pageBox.width,
                    height = pageBox.height,
                    rotation = reader.getPageRotation(pageNumber)
                )
            } finally {
                reader.close()
            }
        }
    }

    /**
     * Adds page-relative vector annotations to their one-based PDF pages while leaving existing page content intact.
     * Empty annotation maps copy the source bytes unchanged.
     */
    fun stampAnnotationsOnPdfPages(
        context: Context,
        pdfUri: Uri,
        annotationsByPage: Map<Int, PageAnnotationSet>,
        outputStream: OutputStream
    ) {
        val nonEmptyPages = annotationsByPage.filterValues { annotations -> !annotations.isEmpty }
        if (nonEmptyPages.isEmpty()) {
            val input = context.contentResolver.openInputStream(pdfUri)
                ?: throw Exception("Failed to open input stream")
            input.use { it.copyTo(outputStream) }
            return
        }

        val stream = context.contentResolver.openInputStream(pdfUri)
            ?: throw Exception("Failed to open input stream")
        stream.use { input ->
            val reader = PdfReader(input)
            try {
                require(nonEmptyPages.keys.all { it in 1..reader.numberOfPages }) {
                    "Annotation page is out of range"
                }
                val stamper = PdfStamper(reader, outputStream)
                // Coordinates are mapped explicitly into raw PDF user space via PdfPageGeometry.
                stamper.isRotateContents = false
                try {
                    val boldFont = BaseFont.createFont(
                        BaseFont.HELVETICA_BOLD,
                        BaseFont.WINANSI,
                        BaseFont.NOT_EMBEDDED
                    )
                    for ((pageNumber, annotations) in nonEmptyPages) {
                        val pageBox = reader.getCropBox(pageNumber) ?: reader.getPageSize(pageNumber)
                        val geometry = PdfPageGeometry(
                            left = pageBox.left,
                            bottom = pageBox.bottom,
                            width = pageBox.width,
                            height = pageBox.height,
                            rotation = reader.getPageRotation(pageNumber)
                        )
                        val content = stamper.getOverContent(pageNumber)
                        content.saveState()
                        content.rectangle(pageBox.left, pageBox.bottom, pageBox.width, pageBox.height)
                        content.clip()
                        content.newPath()

                        annotations.strokes.forEach { stroke ->
                            drawPdfStroke(content, geometry, stroke)
                        }
                        annotations.shapes.forEach { shape ->
                            drawPdfShape(content, geometry, shape)
                        }
                        annotations.text?.takeIf { it.text.isNotBlank() }?.let { text ->
                            drawPdfText(content, geometry, boldFont, text)
                        }

                        content.restoreState()
                    }
                } finally {
                    stamper.close()
                }
            } finally {
                reader.close()
            }
        }
    }

    private fun drawPdfStroke(content: PdfContentByte, geometry: PdfPageGeometry, stroke: PdfStroke) {
        if (stroke.points.isEmpty()) return
        val color = stroke.colorArgb
        val baseColor = colorFromArgb(color)
        val width = (stroke.width * geometry.displayWidth).coerceAtLeast(0.1f)
        val opacity = (Color.alpha(color) / 255f).coerceIn(0f, 1f)
        val graphicsState = PdfGState().apply { setStrokeOpacity(opacity) }
        content.saveState()
        content.setGState(graphicsState)
        content.setColorStroke(baseColor)
        content.setLineWidth(width)
        content.setLineCap(PdfContentByte.LINE_CAP_ROUND)
        content.setLineJoin(PdfContentByte.LINE_JOIN_ROUND)

        if (stroke.points.size == 1) {
            val point = geometry.toPdfPoint(stroke.points.first())
            content.setGState(PdfGState().apply { setFillOpacity(opacity) })
            content.setColorFill(baseColor)
            content.circle(point.x, point.y, width / 2f)
            content.fill()
        } else {
            val firstPoint = geometry.toPdfPoint(stroke.points.first())
            content.moveTo(firstPoint.x, firstPoint.y)
            stroke.points.drop(1).forEach { pagePoint ->
                val point = geometry.toPdfPoint(pagePoint)
                content.lineTo(point.x, point.y)
            }
            content.stroke()
        }
        content.restoreState()
    }

    private fun drawPdfShape(content: PdfContentByte, geometry: PdfPageGeometry, shape: PdfShapeAnnotation) {
        val color = shape.colorArgb
        val baseColor = colorFromArgb(color)
        val width = (shape.strokeWidth * geometry.displayWidth).coerceAtLeast(0.5f)
        val opacity = (Color.alpha(color) / 255f).coerceIn(0f, 1f)
        content.saveState()
        content.setGState(PdfGState().apply { setStrokeOpacity(opacity) })
        content.setColorStroke(baseColor)
        content.setLineWidth(width)
        content.setLineCap(PdfContentByte.LINE_CAP_ROUND)
        content.setLineJoin(PdfContentByte.LINE_JOIN_ROUND)

        when (shape.kind) {
            PdfShapeKind.LINE -> {
                val p1 = geometry.toPdfPoint(shape.start)
                val p2 = geometry.toPdfPoint(shape.end)
                content.moveTo(p1.x, p1.y)
                content.lineTo(p2.x, p2.y)
                content.stroke()
            }
            PdfShapeKind.RECTANGLE -> {
                val minX = minOf(shape.start.x, shape.end.x)
                val maxX = maxOf(shape.start.x, shape.end.x)
                val minY = minOf(shape.start.y, shape.end.y)
                val maxY = maxOf(shape.start.y, shape.end.y)
                val c1 = geometry.toPdfPoint(PagePoint(minX, minY))
                val c2 = geometry.toPdfPoint(PagePoint(maxX, minY))
                val c3 = geometry.toPdfPoint(PagePoint(maxX, maxY))
                val c4 = geometry.toPdfPoint(PagePoint(minX, maxY))
                content.moveTo(c1.x, c1.y)
                content.lineTo(c2.x, c2.y)
                content.lineTo(c3.x, c3.y)
                content.lineTo(c4.x, c4.y)
                content.closePathStroke()
            }
            PdfShapeKind.OVAL -> {
                val cx = (shape.start.x + shape.end.x) / 2f
                val cy = (shape.start.y + shape.end.y) / 2f
                val rx = kotlin.math.abs(shape.end.x - shape.start.x) / 2f
                val ry = kotlin.math.abs(shape.end.y - shape.start.y) / 2f
                if (rx > 0.001f && ry > 0.001f) {
                    val segments = 36
                    for (i in 0..segments) {
                        val theta = (2.0 * Math.PI * i / segments)
                        val pt = geometry.toPdfPoint(
                            PagePoint(
                                x = (cx + rx * kotlin.math.cos(theta).toFloat()).coerceIn(0f, 1f),
                                y = (cy + ry * kotlin.math.sin(theta).toFloat()).coerceIn(0f, 1f)
                            )
                        )
                        if (i == 0) content.moveTo(pt.x, pt.y) else content.lineTo(pt.x, pt.y)
                    }
                    content.closePathStroke()
                }
            }
        }
        content.restoreState()
    }

    private fun drawPdfText(
        content: PdfContentByte,
        geometry: PdfPageGeometry,
        font: BaseFont,
        annotation: PdfTextAnnotation
    ) {
        val fontSize = (annotation.fontSize * geometry.displayWidth).coerceAtLeast(0.1f)
        val baseline = PagePoint(
            x = annotation.position.x,
            y = annotation.position.y + fontSize / geometry.displayHeight
        )
        val matrix = geometry.textMatrixFor(baseline)
        val color = annotation.colorArgb
        content.saveState()
        content.setGState(PdfGState().apply { setFillOpacity((Color.alpha(color) / 255f).coerceIn(0f, 1f)) })
        content.beginText()
        content.setFontAndSize(font, fontSize)
        content.setColorFill(colorFromArgb(color))
        content.setTextMatrix(matrix.a, matrix.b, matrix.c, matrix.d, matrix.x, matrix.y)
        content.showText(annotation.text)
        content.endText()
        content.restoreState()
    }

    private fun colorFromArgb(color: Int) = BaseColor(
        Color.red(color),
        Color.green(color),
        Color.blue(color)
    )
}
