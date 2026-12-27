package com.example

import android.content.ContentResolver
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
import kotlinx.coroutines.CancellationException
import java.io.BufferedOutputStream
import java.io.BufferedWriter
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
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
    private const val IO_COPY_BUFFER_BYTES = 64 * 1024
    private const val LIBERATION_SANS_ASSET = "com/tom_roush/pdfbox/resources/ttf/LiberationSans-Regular.ttf"

    private fun checkNotInterrupted() {
        if (Thread.currentThread().isInterrupted) {
            throw CancellationException("PDF operation interrupted")
        }
    }

    private fun copyStreamInterruptibly(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(IO_COPY_BUFFER_BYTES)
        while (true) {
            checkNotInterrupted()
            val read = input.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
        }
        output.flush()
    }

    /**
     * Provides a seekable [File] backed either by a local `file://` path directly or by a temporary
     * scratch file inside [ScratchFileManager], guaranteeing deterministic cleanup on exit/failure.
     */
    internal inline fun <T> withSeekablePdfFile(
        context: Context,
        pdfUri: Uri,
        block: (File) -> T
    ): T {
        checkNotInterrupted()
        if (ContentResolver.SCHEME_FILE.equals(pdfUri.scheme, ignoreCase = true)) {
            val path = pdfUri.path
            if (!path.isNullOrBlank()) {
                val localFile = File(path)
                if (localFile.isFile) {
                    return block(localFile)
                }
            }
        }
        val inputStream = context.contentResolver.openInputStream(pdfUri)
            ?: throw FileNotFoundException("Failed to open input stream: $pdfUri")
        val operation = ScratchFileManager.beginOperation(context.cacheDir)
        try {
            val staged = operation.createTempFile("pdf_stage_", ".pdf")
            inputStream.use { input ->
                operation.openOutputStream(staged).use { output ->
                    copyStreamInterruptibly(input, output)
                }
            }
            return block(staged)
        } finally {
            operation.close()
        }
    }

    private data class FontCandidate(
        val cacheName: String,
        val bytes: ByteArray
    )

    private val fontBytesCache = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()

    private fun readFontBytes(cacheKey: String, loader: () -> ByteArray?): ByteArray? {
        fontBytesCache[cacheKey]?.let { return it }
        val loaded = runCatching(loader).getOrNull() ?: return null
        fontBytesCache.putIfAbsent(cacheKey, loaded)
        return fontBytesCache[cacheKey] ?: loaded
    }

    @android.annotation.SuppressLint("ResourceType") // openRawResource supports font TTFs at runtime, though its SDK annotation only lists @RawRes
    private fun openFontResourceBytes(context: Context, @androidx.annotation.FontRes fontRes: Int): ByteArray =
        context.resources.openRawResource(fontRes).use { it.readBytes() }

    internal fun resolvePdfBaseFont(
        context: Context,
        textSample: String,
        bold: Boolean
    ): BaseFont {
        val needsUnicode = textSample.any { ch ->
            ch.code > 0x7E && ch != '\n' && ch != '\r' && ch != '\t'
        }
        if (needsUnicode) {
            val candidates = buildList {
                val bricolageRes = if (bold) R.font.bricolage_grotesque_bold else R.font.bricolage_grotesque_regular
                val bricolageKey = if (bold) "flipp_bricolage_bold.ttf" else "flipp_bricolage_reg.ttf"
                readFontBytes(bricolageKey) {
                    openFontResourceBytes(context, bricolageRes)
                }?.let { add(FontCandidate(bricolageKey, it)) }

                readFontBytes("flipp_liberation_sans.ttf") {
                    context.assets.open(LIBERATION_SANS_ASSET).use { it.readBytes() }
                }?.let { add(FontCandidate("flipp_liberation_sans.ttf", it)) }
            }

            val nonWhitespace = textSample.filterNot { it.isWhitespace() }
            var bestFont: BaseFont? = null
            var bestSupported = -1
            for (candidate in candidates) {
                val font = runCatching {
                    BaseFont.createFont(
                        candidate.cacheName,
                        BaseFont.IDENTITY_H,
                        BaseFont.EMBEDDED,
                        true,
                        candidate.bytes,
                        null
                    )
                }.getOrNull() ?: continue
                if (nonWhitespace.isEmpty()) {
                    bestFont = font
                    break
                }
                val supported = nonWhitespace.count { ch -> font.charExists(ch.code) }
                if (supported == nonWhitespace.length) {
                    bestFont = font
                    break
                }
                if (supported > bestSupported) {
                    bestSupported = supported
                    bestFont = font
                }
            }
            if (bestFont != null) return bestFont
        }
        val builtInName = if (bold) BaseFont.HELVETICA_BOLD else BaseFont.HELVETICA
        return BaseFont.createFont(builtInName, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED)
    }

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
     * Renders all pages of a PDF to a ZIP output stream using pipelined rendering + encoding.
     */
    fun convertPdfToPngZip(
        context: Context,
        pdfUri: Uri,
        scale: Int,
        outputStream: OutputStream,
        onProgress: (Int, Int) -> Unit
    ) {
        PdfFastImageExporter.exportToZipStream(
            context = context,
            pdfUri = pdfUri,
            format = "PNG",
            scale = scale,
            pageRange = null,
            outputStream = outputStream,
            entryNameProvider = { pageIndex -> "page_${pageIndex + 1}.png" },
            allowEmptyDocument = true,
            onProgress = onProgress
        )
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
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        onStageProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        if (pdfUris.isEmpty()) throw IllegalArgumentException("No PDF files selected to merge")
        onStageProgress(0.06f, "Preparing ${pdfUris.size} PDF files...")
        val bufferedOut = outputStream.buffered()
        val doc = Document()
        val copy = PdfCopy(doc, bufferedOut)
        doc.open()

        var importedPages = 0
        try {
            val total = pdfUris.size
            for ((index, uri) in pdfUris.withIndex()) {
                checkNotInterrupted()
                val fileStart = 0.08f + 0.84f * (index.toFloat() / total.toFloat())
                val fileEnd = 0.08f + 0.84f * ((index + 1).toFloat() / total.toFloat())
                onStageProgress(fileStart, "Reading PDF ${index + 1} of $total...")
                withSeekablePdfFile(context, uri) { stagedFile ->
                    val reader = PdfReader(stagedFile.absolutePath)
                    try {
                        val numPages = reader.numberOfPages
                        val safePages = numPages.coerceAtLeast(1)
                        for (p in 1..numPages) {
                            checkNotInterrupted()
                            copy.addPage(copy.getImportedPage(reader, p))
                            importedPages++
                            val pageRatio = p.toFloat() / safePages.toFloat()
                            val stageProg = fileStart + (fileEnd - fileStart) * pageRatio
                            onStageProgress(stageProg, "Merging PDF ${index + 1} of $total (page $p/$numPages)...")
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
            onStageProgress(0.95f, "Finalizing merged PDF...")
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
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        onProgress(0.08f, "Opening PDF...")
        withSeekablePdfFile(context, pdfUri) { stagedFile ->
            val reader = PdfReader(stagedFile.absolutePath)
            try {
                val numPages = reader.numberOfPages
                if (startPage < 1 || endPage > numPages || startPage > endPage) {
                    throw IllegalArgumentException("No valid pages in range.")
                }

                val totalSelected = (endPage - startPage + 1).coerceAtLeast(1)
                val bufferedOut = outputStream.buffered()
                val doc = Document()
                val copy = PdfCopy(doc, bufferedOut)
                doc.open()
                try {
                    for ((idx, p) in (startPage..endPage).withIndex()) {
                        checkNotInterrupted()
                        copy.addPage(copy.getImportedPage(reader, p))
                        val frac = 0.14f + 0.78f * ((idx + 1).toFloat() / totalSelected.toFloat())
                        onProgress(frac, "Extracting page ${idx + 1} of $totalSelected...")
                    }
                    copy.freeReader(reader)
                    onProgress(0.95f, "Finalizing split PDF...")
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
     * Encrypts a PDF file using AES-256 password encryption.
     */
    fun protectPdf(
        context: Context,
        pdfUri: Uri,
        password: String,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        require(password.isNotEmpty()) { "Password cannot be empty" }
        onProgress(0.14f, "Opening PDF...")
        withSeekablePdfFile(context, pdfUri) { stagedFile ->
            val reader = PdfReader(stagedFile.absolutePath)
            try {
                checkNotInterrupted()
                onProgress(0.42f, "Applying AES-256 encryption...")
                val bufferedOut = outputStream.buffered()
                val stamper = PdfStamper(reader, bufferedOut)
                try {
                    stamper.setEncryption(
                        password.toByteArray(),
                        password.toByteArray(),
                        PdfWriter.ALLOW_PRINTING or PdfWriter.ALLOW_COPY,
                        PdfWriter.ENCRYPTION_AES_256
                    )
                    onProgress(0.68f, "Encrypting document streams...")
                } finally {
                    stamper.close()
                }
                onProgress(0.94f, "Finalizing protected PDF...")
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
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        onProgress(0.08f, "Opening PDF...")
        withSeekablePdfFile(context, pdfUri) { stagedFile ->
            val reader = PdfReader(stagedFile.absolutePath)
            try {
                val totalPages = reader.numberOfPages
                val safeTotal = totalPages.coerceAtLeast(1)
                val bufferedOut = outputStream.buffered()
                val stamper = PdfStamper(reader, bufferedOut)
                try {
                    val baseFont = resolvePdfBaseFont(context, startNumber.toString(), bold = true)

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
                        checkNotInterrupted()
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

                        val frac = 0.14f + 0.74f * (i.toFloat() / safeTotal.toFloat())
                        onProgress(frac, "Numbering page $i of $totalPages...")
                    }
                    onProgress(0.92f, "Finalizing numbered PDF...")
                } finally {
                    stamper.close()
                }
                bufferedOut.flush()
                onProgress(0.96f, "Numbering complete")
            } finally {
                reader.close()
            }
        }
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
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        onProgress(0.12f, "Preparing page layout...")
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
            val baseFont = resolvePdfBaseFont(context, text, bold = false)
            val font = Font(baseFont, fontSize)
            val resolvedAlign = when (alignment.lowercase()) {
                "left" -> Element.ALIGN_LEFT
                "center" -> Element.ALIGN_CENTER
                "right" -> Element.ALIGN_RIGHT
                "justified" -> Element.ALIGN_JUSTIFIED
                else -> Element.ALIGN_LEFT
            }

            if (text.length <= 800) {
                onProgress(0.45f, "Typesetting text...")
                val paragraph = Paragraph(text.ifEmpty { " " }, font)
                paragraph.alignment = resolvedAlign
                doc.add(paragraph)
                onProgress(0.84f, "Generating PDF pages...")
            } else {
                val lines = text.split('\n')
                val chunks = lines.chunked(25)
                val totalChunks = chunks.size.coerceAtLeast(1)
                for ((idx, chunk) in chunks.withIndex()) {
                    val paragraph = Paragraph(chunk.joinToString("\n").ifEmpty { " " }, font)
                    paragraph.alignment = resolvedAlign
                    doc.add(paragraph)
                    val frac = 0.22f + 0.66f * ((idx + 1).toFloat() / totalChunks.toFloat())
                    onProgress(frac, "Formatting block ${idx + 1} of $totalChunks...")
                }
            }

            onProgress(0.93f, "Finalizing PDF...")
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
        return withSeekablePdfFile(context, pdfUri) { stagedFile ->
            val reader = PdfReader(stagedFile.absolutePath)
            try {
                val numPages = reader.numberOfPages
                val stringBuilder = StringBuilder()
                for (i in 1..numPages) {
                    checkNotInterrupted()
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
     * Streams rendered PDF pages (`PNG`/`JPG`) directly into a ZIP archive without writing per-page
     * scratch files or rendering extra thumbnail bitmaps.
     */
    fun exportPdfToImagesZip(
        context: Context,
        pdfUri: Uri,
        format: String = "PNG",
        scale: Int = 2,
        outputStream: OutputStream,
        pageRange: IntRange? = null,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ) {
        val ext = if (format.equals("JPG", ignoreCase = true) || format.equals("JPEG", ignoreCase = true)) {
            "jpg"
        } else {
            "png"
        }
        PdfFastImageExporter.exportToZipStream(
            context = context,
            pdfUri = pdfUri,
            format = format,
            scale = scale,
            pageRange = pageRange,
            outputStream = outputStream,
            entryNameProvider = { pageIndex ->
                String.format(java.util.Locale.US, "page-%03d.%s", pageIndex + 1, ext)
            },
            allowEmptyDocument = false,
            onProgress = onProgress
        )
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
        return PdfFastImageExporter.exportConversionResult(
            context = context,
            pdfUri = pdfUri,
            format = format,
            scale = scale,
            pageRange = pageRange,
            includePageArtifacts = true,
            onProgress = onProgress
        )
    }

    /**
     * Splits a PDF into multiple documents of N pages each, bundled into a ZIP file.
     */
    fun splitPdfEveryNPages(
        context: Context,
        pdfUri: Uri,
        n: Int,
        outputStream: OutputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        onStageProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        onStageProgress(0.08f, "Opening PDF...")
        withSeekablePdfFile(context, pdfUri) { stagedFile ->
            val reader = PdfReader(stagedFile.absolutePath)
            try {
                val numPages = reader.numberOfPages
                if (n < 1 || numPages == 0) {
                    throw IllegalArgumentException("Invalid split configuration")
                }

                val chunks = (1..numPages).chunked(n)
                var processedPages = 0
                val safeTotalPages = numPages.coerceAtLeast(1)
                ZipOutputStream(BufferedOutputStream(outputStream, IO_COPY_BUFFER_BYTES)).use { zipOut ->
                    // PDF streams are already Flate/DCT compressed; skip re-deflation overhead.
                    zipOut.setLevel(Deflater.NO_COMPRESSION)
                    for ((index, chunk) in chunks.withIndex()) {
                        checkNotInterrupted()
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
                                checkNotInterrupted()
                                copy.addPage(copy.getImportedPage(reader, p))
                                processedPages++
                                val frac = 0.14f + 0.78f * (processedPages.toFloat() / safeTotalPages.toFloat())
                                onStageProgress(frac, "Splitting part ${index + 1} of ${chunks.size} (page $p/$numPages)...")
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
                    onStageProgress(0.95f, "Packaging split ZIP...")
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
            withSeekablePdfFile(context, pdfUri) { stagedFile ->
                val reader = PdfReader(stagedFile.absolutePath)
                try {
                    reader.isEncrypted
                } finally {
                    reader.close()
                }
            }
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
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        onProgress(0.14f, "Opening encrypted PDF...")
        withSeekablePdfFile(context, pdfUri) { stagedFile ->
            val reader = PdfReader(stagedFile.absolutePath, password.toByteArray())
            try {
                checkNotInterrupted()
                onProgress(0.50f, "Decrypting pages & removing lock...")
                val bufferedOut = outputStream.buffered()
                val stamper = PdfStamper(reader, bufferedOut)
                stamper.close()
                bufferedOut.flush()
                onProgress(0.94f, "Finalizing unlocked PDF...")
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
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        require(!signatureBitmap.isRecycled && signatureBitmap.width > 0 && signatureBitmap.height > 0) {
            "Signature image is missing or invalid"
        }
        onProgress(0.12f, "Opening PDF...")
        withSeekablePdfFile(context, pdfUri) { stagedFile ->
            val reader = PdfReader(stagedFile.absolutePath)
            try {
                val bufferedOut = outputStream.buffered()
                val stamper = PdfStamper(reader, bufferedOut)
                stamper.isRotateContents = false
                try {
                    val targetPage = if (pageIndex in 1..reader.numberOfPages) pageIndex else 1
                    val overContent = stamper.getOverContent(targetPage)
                    val pageBox = reader.getCropBox(targetPage) ?: reader.getPageSize(targetPage)
                    val geometry = PdfPageGeometry(
                        left = pageBox.left,
                        bottom = pageBox.bottom,
                        width = pageBox.width,
                        height = pageBox.height,
                        rotation = reader.getPageRotation(targetPage)
                    )

                    onProgress(0.38f, "Encoding signature...")
                    val streamBytes = ByteArrayOutputStream()
                    signatureBitmap.compress(Bitmap.CompressFormat.PNG, 100, streamBytes)
                    val image = Image.getInstance(streamBytes.toByteArray())

                    val targetWidth = geometry.displayWidth * widthRatio.coerceIn(0.1f, 0.9f)
                    val targetHeight = (targetWidth / signatureBitmap.width) * signatureBitmap.height

                    val clampedLeft = (geometry.displayWidth * xRatio.coerceIn(0f, 1f))
                        .coerceIn(0f, (geometry.displayWidth - targetWidth).coerceAtLeast(0f))
                    val clampedTop = (geometry.displayHeight * yRatio.coerceIn(0f, 1f))
                        .coerceIn(0f, (geometry.displayHeight - targetHeight).coerceAtLeast(0f))

                    val u0 = (clampedLeft / geometry.displayWidth.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    val u1 = ((clampedLeft + targetWidth) / geometry.displayWidth.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    val vTop = (clampedTop / geometry.displayHeight.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    val vBottom = ((clampedTop + targetHeight) / geometry.displayHeight.coerceAtLeast(1f)).coerceIn(0f, 1f)

                    val pOrigin = geometry.toPdfPoint(PagePoint(u0, vBottom))
                    val pRight = geometry.toPdfPoint(PagePoint(u1, vBottom))
                    val pTop = geometry.toPdfPoint(PagePoint(u0, vTop))

                    onProgress(0.68f, "Applying signature to page $targetPage...")
                    overContent.saveState()
                    overContent.rectangle(pageBox.left, pageBox.bottom, pageBox.width, pageBox.height)
                    overContent.clip()
                    overContent.newPath()
                    overContent.addImage(
                        image,
                        pRight.x - pOrigin.x,
                        pRight.y - pOrigin.y,
                        pTop.x - pOrigin.x,
                        pTop.y - pOrigin.y,
                        pOrigin.x,
                        pOrigin.y
                    )
                    overContent.restoreState()
                } finally {
                    stamper.close()
                }
                onProgress(0.94f, "Finalizing signed PDF...")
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
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        onProgress(0.10f, "Opening PDF...")
        withSeekablePdfFile(context, pdfUri) { stagedFile ->
            val reader = PdfReader(stagedFile.absolutePath)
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
                    val keepTotal = remainingPages.size.coerceAtLeast(1)
                    for ((idx, p) in remainingPages.withIndex()) {
                        checkNotInterrupted()
                        copy.addPage(copy.getImportedPage(reader, p))
                        val frac = 0.14f + 0.78f * ((idx + 1).toFloat() / keepTotal.toFloat())
                        onProgress(frac, "Keeping page ${idx + 1} of $keepTotal...")
                    }
                    copy.freeReader(reader)
                    onProgress(0.95f, "Finalizing updated PDF...")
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
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        onProgress(0.10f, "Opening PDF...")
        withSeekablePdfFile(context, pdfUri) { stagedFile ->
            val reader = PdfReader(stagedFile.absolutePath)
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
                    val orderTotal = validOrder.size.coerceAtLeast(1)
                    for ((idx, p) in validOrder.withIndex()) {
                        checkNotInterrupted()
                        copy.addPage(copy.getImportedPage(reader, p))
                        val frac = 0.14f + 0.78f * ((idx + 1).toFloat() / orderTotal.toFloat())
                        onProgress(frac, "Reordering page ${idx + 1} of $orderTotal...")
                    }
                    copy.freeReader(reader)
                    onProgress(0.95f, "Finalizing reordered PDF...")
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
     * Compresses a PDF file using image XObject optimization (downscaling/JPEG re-encoding for
     * RECOMMENDED/MAXIMUM) plus full object stream compression (or strict pixel-identical LOSSLESS).
     * Note: Rejects password-protected PDFs rather than bypassing owner permissions with global static flags.
     */
    fun compressPdf(
        context: Context,
        pdfUri: Uri,
        level: String = "RECOMMENDED", // "LOSSLESS", "RECOMMENDED", "MAXIMUM"
        outputStream: OutputStream
    ) {
        PdfCompressionEngine.compress(
            context = context,
            pdfUri = pdfUri,
            level = level,
            outputStream = outputStream
        )
    }

    fun compressPdfWithMetrics(
        context: Context,
        pdfUri: Uri,
        level: String = "RECOMMENDED",
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): PdfCompressionMetrics = PdfCompressionEngine.compress(
        context = context,
        pdfUri = pdfUri,
        level = level,
        outputStream = outputStream,
        onProgress = onProgress
    )

    /**
     * Converts a PDF to an offline-compatible Word .docx document by streaming page XML directly
     * into the ZIP entry to avoid retaining giant whole-document strings in memory.
     */
    fun convertPdfToWordDocx(
        context: Context,
        pdfUri: Uri,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        onProgress(0.06f, "Opening PDF...")
        withSeekablePdfFile(context, pdfUri) { stagedFile ->
            val reader = PdfReader(stagedFile.absolutePath)
            try {
                val totalPages = reader.numberOfPages
                val safeTotal = totalPages.coerceAtLeast(1)

                ZipOutputStream(BufferedOutputStream(outputStream, IO_COPY_BUFFER_BYTES)).use { zipOut ->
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

                    // 3. word/document.xml — streamed page-by-page directly into ZIP stream
                    zipOut.putNextEntry(ZipEntry("word/document.xml"))
                    val writer = BufferedWriter(OutputStreamWriter(zipOut, Charsets.UTF_8), 32 * 1024)
                    writer.write(
                        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>
"""
                    )
                    for (page in 1..totalPages) {
                        checkNotInterrupted()
                        val rawPageText = PdfTextExtractor.getTextFromPage(reader, page)
                        if (!rawPageText.isNullOrBlank()) {
                            writeParagraphsForTextBlock(writer, rawPageText.trim())
                        }
                        val frac = 0.10f + 0.80f * (page.toFloat() / safeTotal.toFloat())
                        onProgress(frac, "Converting page $page of $totalPages...")
                    }
                    onProgress(0.94f, "Packaging .docx archive...")
                    writer.write("    <w:sectPr/>\n  </w:body>\n</w:document>")
                    writer.flush()
                    zipOut.closeEntry()

                    zipOut.finish()
                    onProgress(0.97f, "Finalizing Word document...")
                }
            } finally {
                reader.close()
            }
        }
    }

    private fun writeParagraphsForTextBlock(writer: BufferedWriter, pageText: String) {
        var start = 0
        val len = pageText.length
        while (start < len) {
            val sep = pageText.indexOf("\n\n", startIndex = start)
            val end = if (sep >= 0) sep else len
            var hasVisible = false
            for (i in start until end) {
                if (!pageText[i].isWhitespace()) {
                    hasVisible = true
                    break
                }
            }
            if (hasVisible) {
                writer.write("    <w:p><w:r><w:t>")
                writeEscapedXmlRange(writer, pageText, start, end)
                writer.write("</w:t></w:r></w:p>\n")
            }
            start = if (sep >= 0) sep + 2 else len
        }
    }

    private fun writeEscapedXmlRange(writer: BufferedWriter, raw: String, start: Int, end: Int) {
        for (i in start until end) {
            val ch = raw[i]
            val code = ch.code
            val validXmlChar = code == 0x9 || code == 0xA || code == 0xD ||
                (code in 0x20..0xD7FF) || (code in 0xE000..0xFFFD)
            if (!validXmlChar) continue
            when (ch) {
                '&' -> writer.write("&amp;")
                '<' -> writer.write("&lt;")
                '>' -> writer.write("&gt;")
                '"' -> writer.write("&quot;")
                '\'' -> writer.write("&apos;")
                else -> writer.write(ch.code)
            }
        }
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
        tiled: Boolean = false,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        onProgress(0.10f, "Opening PDF...")
        withSeekablePdfFile(context, pdfUri) { stagedFile ->
            val reader = PdfReader(stagedFile.absolutePath)
            try {
                val totalPages = reader.numberOfPages
                val safeTotal = totalPages.coerceAtLeast(1)
                val bufferedOut = outputStream.buffered()
                val stamper = PdfStamper(reader, bufferedOut)
                try {
                    val baseFont = resolvePdfBaseFont(context, watermarkText, bold = true)
                    val gState = com.itextpdf.text.pdf.PdfGState()
                    gState.setFillOpacity(opacity.coerceIn(0.05f, 1f))

                    for (i in 1..totalPages) {
                        checkNotInterrupted()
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

                        val frac = 0.14f + 0.74f * (i.toFloat() / safeTotal.toFloat())
                        onProgress(frac, "Watermarking page $i of $totalPages...")
                    }
                    onProgress(0.94f, "Finalizing watermarked PDF...")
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
        withSeekablePdfFile(context, pdfUri) { stagedFile ->
            val reader = PdfReader(stagedFile.absolutePath)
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
        return withSeekablePdfFile(context, pdfUri) { stagedFile ->
            val reader = PdfReader(stagedFile.absolutePath)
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
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        val nonEmptyPages = annotationsByPage.filterValues { annotations -> !annotations.isEmpty }
        if (nonEmptyPages.isEmpty()) {
            onProgress(0.45f, "Copying PDF...")
            val input = context.contentResolver.openInputStream(pdfUri)
                ?: throw Exception("Failed to open input stream")
            input.use { copyStreamInterruptibly(it, outputStream) }
            onProgress(0.95f, "Finalizing PDF...")
            return
        }

        onProgress(0.12f, "Opening PDF...")
        withSeekablePdfFile(context, pdfUri) { stagedFile ->
            val reader = PdfReader(stagedFile.absolutePath)
            try {
                require(nonEmptyPages.keys.all { it in 1..reader.numberOfPages }) {
                    "Annotation page is out of range"
                }
                val bufferedOut = outputStream.buffered()
                val stamper = PdfStamper(reader, bufferedOut)
                // Coordinates are mapped explicitly into raw PDF user space via PdfPageGeometry.
                stamper.isRotateContents = false
                try {
                    val totalAnnotated = nonEmptyPages.size.coerceAtLeast(1)
                    var processed = 0
                    for ((pageNumber, annotations) in nonEmptyPages) {
                        checkNotInterrupted()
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
                            val textFont = resolvePdfBaseFont(context, text.text, bold = true)
                            drawPdfText(content, geometry, textFont, text)
                        }

                        content.restoreState()
                        processed++
                        val frac = 0.16f + 0.74f * (processed.toFloat() / totalAnnotated.toFloat())
                        onProgress(frac, "Applying annotations ($processed/$totalAnnotated)...")
                    }
                    onProgress(0.95f, "Finalizing annotated PDF...")
                } finally {
                    stamper.close()
                }
                bufferedOut.flush()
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
        val safeDisplayHeight = geometry.displayHeight.coerceAtLeast(1f)
        val lineStepNorm = (fontSize * 1.25f) / safeDisplayHeight
        val lines = annotation.text.split(Regex("\\r\\n|\\n|\\r"))
        val color = annotation.colorArgb
        content.saveState()
        content.setGState(PdfGState().apply { setFillOpacity((Color.alpha(color) / 255f).coerceIn(0f, 1f)) })
        content.beginText()
        content.setFontAndSize(font, fontSize)
        content.setColorFill(colorFromArgb(color))
        lines.forEachIndexed { lineIndex, line ->
            val baseline = PagePoint(
                x = annotation.position.x,
                y = (annotation.position.y + fontSize / safeDisplayHeight + lineIndex * lineStepNorm).coerceIn(0f, 1f)
            )
            val matrix = geometry.textMatrixFor(baseline)
            content.setTextMatrix(matrix.a, matrix.b, matrix.c, matrix.d, matrix.x, matrix.y)
            if (line.isNotEmpty()) {
                content.showText(line)
            }
        }
        content.endText()
        content.restoreState()
    }

    private fun colorFromArgb(color: Int) = BaseColor(
        Color.red(color),
        Color.green(color),
        Color.blue(color)
    )
}
