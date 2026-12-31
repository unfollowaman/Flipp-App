package com.example.pdfengine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.example.ImageUtils
import com.example.PdfToWordConversionReport
import com.example.ScratchFileManager
import com.example.ocr.OcrConfig
import com.example.ocr.OcrDocumentResult
import com.example.ocr.OcrPageExtractionResult
import com.example.ocr.OcrProcessor
import com.example.ocr.OcrProgress
import com.example.ocr.OfflineOcrEngine
import com.example.ocr.OfflineOcrRegistry
import com.example.pdfengine.word.PdfBoxWordConverter
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.CancellationException
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FilterOutputStream
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Disk-backed PdfBox-Android implementation for authoring, merging, splitting, deleting,
 * reordering, text extraction, and Word (.docx) export tools.
 */
internal object PdfBoxManipulationAndAuthoring {

    private const val MAX_IMAGE_EMBED_EDGE = 2400
    private const val MAX_DIRECT_IMAGE_BYTES = 16 * 1024 * 1024
    private const val IO_COPY_BUFFER_BYTES = 64 * 1024
    private const val STANDARD_PAGE_MARGIN = 36f

    private fun readBytesBoundedInterruptibly(input: java.io.InputStream, maxBytes: Int): ByteArray? {
        val baos = ByteArrayOutputStream(minOf(maxBytes, 256 * 1024))
        val buffer = ByteArray(IO_COPY_BUFFER_BYTES)
        var total = 0
        while (true) {
            PdfBoxEngineRuntime.checkNotInterrupted()
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            baos.write(buffer, 0, read)
        }
        return baos.toByteArray()
    }

    private fun prepareNormalizedImageBytes(context: Context, uri: Uri): ByteArray? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            } ?: return null

            val origW = bounds.outWidth
            val origH = bounds.outHeight
            if (origW <= 0 || origH <= 0) return null

            val orientation = ImageUtils.readExifOrientation(context, uri)
            val needsOrientation = orientation != ExifInterface.ORIENTATION_NORMAL &&
                orientation != ExifInterface.ORIENTATION_UNDEFINED
            val needsDownscale = maxOf(origW, origH) > MAX_IMAGE_EMBED_EDGE

            if (!needsOrientation && !needsDownscale) {
                val direct = context.contentResolver.openInputStream(uri)?.use { input ->
                    readBytesBoundedInterruptibly(input, MAX_DIRECT_IMAGE_BYTES)
                }
                if (direct != null) return direct
            }

            val normalized = ImageUtils.decodeNormalizedBitmap(context, uri, MAX_IMAGE_EMBED_EDGE)
                ?: return null
            try {
                ByteArrayOutputStream().use { baos ->
                    normalized.compress(Bitmap.CompressFormat.JPEG, 92, baos)
                    baos.toByteArray()
                }
            } finally {
                if (!normalized.isRecycled) normalized.recycle()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun createPdImageForUri(
        context: Context,
        document: PDDocument,
        uri: Uri,
        index: Int
    ): PDImageXObject? {
        val rawBytes = prepareNormalizedImageBytes(context, uri)
        if (rawBytes != null && rawBytes.isNotEmpty()) {
            val direct = runCatching {
                PDImageXObject.createFromByteArray(document, rawBytes, "img_$index")
            }.getOrNull()
            if (direct != null) return direct
        }
        // Fallback for formats not accepted directly by PDImageXObject.createFromByteArray (e.g. WebP/HEIF)
        val bmp = try {
            ImageUtils.decodeNormalizedBitmap(context, uri, MAX_IMAGE_EMBED_EDGE)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return null
        return try {
            JPEGFactory.createFromImage(document, bmp, 0.92f)
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    fun combineImagesToPdf(
        context: Context,
        imageUris: List<Uri>,
        pageSizeOption: String,
        outputStream: OutputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        orientation: String = "PORTRAIT"
    ) {
        if (imageUris.isEmpty()) throw IllegalArgumentException("No images selected")
        val total = imageUris.size
        val optionUpper = pageSizeOption.uppercase()
        val isAuto = optionUpper == "AUTO"
        val isLandscape = orientation.uppercase() == "LANDSCAPE"

        val baseRect = when (optionUpper) {
            "A4" -> PDRectangle.A4
            "LETTER" -> PDRectangle.LETTER
            else -> PDRectangle.A4
        }
        val fixedRect = if (isLandscape && !isAuto) {
            PDRectangle(baseRect.height, baseRect.width)
        } else {
            baseRect
        }

        PdfBoxEngineRuntime.withScratchOutput(context, outputStream, prefix = "combined_pdf_") { stagedOut, scratchDir ->
            val usage = PdfBoxEngineRuntime.tempFileUsage(scratchDir)
            PDDocument(usage).use { doc ->
                var addedPages = 0
                for ((index, uri) in imageUris.withIndex()) {
                    PdfBoxEngineRuntime.checkNotInterrupted()
                    val pdImage = createPdImageForUri(context, doc, uri, index) ?: continue
                    val imgW = pdImage.width.toFloat().coerceAtLeast(1f)
                    val imgH = pdImage.height.toFloat().coerceAtLeast(1f)

                    if (isAuto) {
                        val pageRect = PDRectangle(imgW, imgH)
                        val page = PDPage(pageRect)
                        doc.addPage(page)
                        PDPageContentStream(doc, page).use { cs ->
                            cs.drawImage(pdImage, 0f, 0f, imgW, imgH)
                        }
                    } else {
                        val page = PDPage(fixedRect)
                        doc.addPage(page)
                        val availW = (fixedRect.width - STANDARD_PAGE_MARGIN * 2f).coerceAtLeast(1f)
                        val availH = (fixedRect.height - STANDARD_PAGE_MARGIN * 2f).coerceAtLeast(1f)
                        val scale = minOf(availW / imgW, availH / imgH)
                        val drawW = imgW * scale
                        val drawH = imgH * scale
                        val x = (fixedRect.width - drawW) / 2f
                        val y = (fixedRect.height - drawH) / 2f
                        PDPageContentStream(doc, page).use { cs ->
                            cs.drawImage(pdImage, x, y, drawW, drawH)
                        }
                    }
                    addedPages++
                    onProgress(index + 1, total)
                }
                if (addedPages == 0) {
                    throw IllegalArgumentException("None of the selected images could be read")
                }
                doc.save(stagedOut)
            }
        }
    }

    fun mergePdfs(
        context: Context,
        pdfUris: List<Uri>,
        outputStream: OutputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        onStageProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        if (pdfUris.isEmpty()) throw IllegalArgumentException("No PDF files selected to merge")
        onStageProgress(0.06f, "Preparing ${pdfUris.size} PDF files...")
        PdfBoxEngineRuntime.ensureInitialized(context)

        val operation = ScratchFileManager.beginOperation(context.cacheDir)
        try {
            val mergeScratchDir = operation.createSubdirectory("pdfbox_merge_scratch")
            val stagedOut = operation.createTempFile("merged_out_", ".pdf")
            val stagedSources = ArrayList<File>(pdfUris.size)
            val total = pdfUris.size

            for ((index, uri) in pdfUris.withIndex()) {
                PdfBoxEngineRuntime.checkNotInterrupted()
                val fileStart = 0.08f + 0.50f * (index.toFloat() / total.toFloat())
                onStageProgress(fileStart, "Reading PDF ${index + 1} of $total...")

                val local = PdfBoxEngineRuntime.resolveLocalFileOrNull(uri)
                val sourceFile = if (local != null) {
                    if (local.length() <= 0L) {
                        throw java.io.EOFException("PDF input is empty")
                    }
                    local
                } else {
                    val inputStream = context.contentResolver.openInputStream(uri)
                        ?: throw FileNotFoundException("Failed to open input stream: $uri")
                    val staged = operation.createTempFile("merge_in_${index}_", ".pdf")
                    val copied = inputStream.use { input ->
                        operation.openOutputStream(staged).use { out ->
                            PdfBoxEngineRuntime.copyStreamInterruptibly(input, out)
                        }
                    }
                    if (copied <= 0L) {
                        throw java.io.EOFException("PDF input is empty")
                    }
                    staged
                }
                stagedSources.add(sourceFile)
                onProgress(index + 1, total)
            }

            PdfBoxEngineRuntime.checkNotInterrupted()
            onStageProgress(0.65f, "Merging $total PDF files on disk...")

            val merger = PDFMergerUtility()
            merger.setDocumentMergeMode(PDFMergerUtility.DocumentMergeMode.OPTIMIZE_RESOURCES_MODE)
            stagedSources.forEach { merger.addSource(it) }
            merger.destinationFileName = stagedOut.absolutePath
            PdfBoxEngineRuntime.runWithJpxCodecGuard {
                try {
                    merger.mergeDocuments(PdfBoxEngineRuntime.tempFileUsage(mergeScratchDir))
                } catch (e: InvalidPasswordException) {
                    throw PdfPasswordException(e.message ?: "Cannot merge password-protected PDF", e)
                }
            }

            PdfBoxEngineRuntime.checkNotInterrupted()
            if (!stagedOut.isFile || stagedOut.length() <= 0L) {
                throw java.io.IOException("Merged PDF staging file is missing or empty")
            }
            if (stagedOut.length() < 64L * 1024L) {
                val emptyCheckDir = File(mergeScratchDir, "empty_check").apply { mkdirs() }
                val mergedPages = PDDocument.load(stagedOut, PdfBoxEngineRuntime.tempFileUsage(emptyCheckDir)).use { doc ->
                    doc.numberOfPages
                }
                emptyCheckDir.deleteRecursively()
                if (mergedPages == 0) {
                    throw IllegalArgumentException("Selected PDFs contain no pages")
                }
            }
            onStageProgress(0.95f, "Finalizing merged PDF...")
            val bufferedOut = BufferedOutputStream(outputStream, IO_COPY_BUFFER_BYTES)
            FileInputStream(stagedOut).use { input ->
                PdfBoxEngineRuntime.copyStreamInterruptibly(input, bufferedOut)
            }
            bufferedOut.flush()
        } finally {
            operation.close()
        }
    }

    fun splitPdf(
        context: Context,
        pdfUri: Uri,
        startPage: Int,
        endPage: Int,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        onProgress(0.08f, "Opening PDF...")
        PdfBoxEngineRuntime.withLoadedDocument(context, pdfUri) { srcDoc, srcScratch ->
            val numPages = srcDoc.numberOfPages
            if (startPage < 1 || endPage > numPages || startPage > endPage) {
                throw IllegalArgumentException("No valid pages in range.")
            }
            val totalSelected = (endPage - startPage + 1).coerceAtLeast(1)
            PdfBoxEngineRuntime.withScratchOutput(context, outputStream, prefix = "split_out_") { stagedOut, dstScratch ->
                PDDocument(PdfBoxEngineRuntime.tempFileUsage(dstScratch)).use { dstDoc ->
                    for ((idx, p) in (startPage..endPage).withIndex()) {
                        PdfBoxEngineRuntime.checkNotInterrupted()
                        dstDoc.importPage(srcDoc.getPage(p - 1))
                        val frac = 0.14f + 0.78f * ((idx + 1).toFloat() / totalSelected.toFloat())
                        onProgress(frac, "Extracting page ${idx + 1} of $totalSelected...")
                    }
                    onProgress(0.95f, "Finalizing split PDF...")
                    dstDoc.save(stagedOut)
                }
            }
        }
    }

    fun splitPdfEveryNPages(
        context: Context,
        pdfUri: Uri,
        n: Int,
        outputStream: OutputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        onStageProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        onStageProgress(0.08f, "Opening PDF...")
        PdfBoxEngineRuntime.withLoadedDocument(context, pdfUri) { srcDoc, srcScratch ->
            val numPages = srcDoc.numberOfPages
            if (n < 1 || numPages == 0) {
                throw IllegalArgumentException("Invalid split configuration")
            }

            val chunks = (1..numPages).chunked(n)
            var processedPages = 0
            val safeTotalPages = numPages.coerceAtLeast(1)
            ZipOutputStream(BufferedOutputStream(outputStream, IO_COPY_BUFFER_BYTES)).use { zipOut ->
                zipOut.setLevel(Deflater.NO_COMPRESSION)
                val nonClosingZipOut = object : FilterOutputStream(zipOut) {
                    override fun write(b: ByteArray, off: Int, len: Int) {
                        out.write(b, off, len)
                    }

                    override fun close() {
                        out.flush()
                    }
                }
                for ((index, chunk) in chunks.withIndex()) {
                    PdfBoxEngineRuntime.checkNotInterrupted()
                    val start = chunk.first()
                    val end = chunk.last()
                    val entryName = "split_part_${index + 1}_pages_${start}-${end}.pdf"
                    zipOut.putNextEntry(ZipEntry(entryName))

                    val chunkScratch = File(srcScratch, "chunk_$index").apply { mkdirs() }
                    try {
                        PDDocument(PdfBoxEngineRuntime.tempFileUsage(chunkScratch)).use { dstDoc ->
                            for (p in chunk) {
                                PdfBoxEngineRuntime.checkNotInterrupted()
                                dstDoc.importPage(srcDoc.getPage(p - 1))
                                processedPages++
                                val frac = 0.14f + 0.78f * (processedPages.toFloat() / safeTotalPages.toFloat())
                                onStageProgress(frac, "Splitting part ${index + 1} of ${chunks.size} (page $p/$numPages)...")
                            }
                            dstDoc.save(nonClosingZipOut)
                        }
                    } finally {
                        chunkScratch.deleteRecursively()
                    }
                    zipOut.closeEntry()
                    onProgress(index + 1, chunks.size)
                }
                onStageProgress(0.95f, "Packaging split ZIP...")
                zipOut.finish()
                zipOut.flush()
            }
        }
    }

    fun deletePdfPages(
        context: Context,
        pdfUri: Uri,
        pagesToDelete: Set<Int>,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        onProgress(0.10f, "Opening PDF...")
        PdfBoxEngineRuntime.withLoadedDocument(context, pdfUri) { srcDoc, _ ->
            val total = srcDoc.numberOfPages
            val remainingPages = (1..total).filter { it !in pagesToDelete }
            if (remainingPages.isEmpty()) {
                throw IllegalArgumentException("Cannot delete all pages from PDF")
            }

            PdfBoxEngineRuntime.withScratchOutput(context, outputStream, prefix = "pruned_out_") { stagedOut, dstScratch ->
                PDDocument(PdfBoxEngineRuntime.tempFileUsage(dstScratch)).use { dstDoc ->
                    val keepTotal = remainingPages.size.coerceAtLeast(1)
                    for ((idx, p) in remainingPages.withIndex()) {
                        PdfBoxEngineRuntime.checkNotInterrupted()
                        dstDoc.importPage(srcDoc.getPage(p - 1))
                        val frac = 0.14f + 0.78f * ((idx + 1).toFloat() / keepTotal.toFloat())
                        onProgress(frac, "Keeping page ${idx + 1} of $keepTotal...")
                    }
                    onProgress(0.95f, "Finalizing updated PDF...")
                    dstDoc.save(stagedOut)
                }
            }
        }
    }

    fun reorderPdfPages(
        context: Context,
        pdfUri: Uri,
        newOrder: List<Int>,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        onProgress(0.10f, "Opening PDF...")
        PdfBoxEngineRuntime.withLoadedDocument(context, pdfUri) { srcDoc, _ ->
            val total = srcDoc.numberOfPages
            val validOrder = newOrder.filter { it in 1..total }
            if (validOrder.isEmpty()) {
                throw IllegalArgumentException("Invalid reorder list")
            }

            PdfBoxEngineRuntime.withScratchOutput(context, outputStream, prefix = "reordered_out_") { stagedOut, dstScratch ->
                PDDocument(PdfBoxEngineRuntime.tempFileUsage(dstScratch)).use { dstDoc ->
                    val orderTotal = validOrder.size.coerceAtLeast(1)
                    for ((idx, p) in validOrder.withIndex()) {
                        PdfBoxEngineRuntime.checkNotInterrupted()
                        dstDoc.importPage(srcDoc.getPage(p - 1))
                        val frac = 0.14f + 0.78f * ((idx + 1).toFloat() / orderTotal.toFloat())
                        onProgress(frac, "Reordering page ${idx + 1} of $orderTotal...")
                    }
                    onProgress(0.95f, "Finalizing reordered PDF...")
                    dstDoc.save(stagedOut)
                }
            }
        }
    }

    fun textToPdf(
        context: Context,
        text: String,
        pageSizeOption: String,
        fontSize: Float,
        margin: Float,
        alignment: String,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        onProgress(0.12f, "Preparing page layout...")
        val pageSize = when (pageSizeOption.uppercase()) {
            "A4" -> PDRectangle.A4
            "LETTER" -> PDRectangle.LETTER
            else -> PDRectangle.A4
        }
        val clampedMargin = margin.coerceIn(12f, minOf(pageSize.width, pageSize.height) / 3f)
        val clampedFontSize = fontSize.coerceIn(6f, 72f)
        val lineLeading = clampedFontSize * 1.35f
        val contentWidth = (pageSize.width - clampedMargin * 2f).coerceAtLeast(24f)

        PdfBoxEngineRuntime.withScratchOutput(context, outputStream, prefix = "text_pdf_") { stagedOut, scratchDir ->
            PDDocument(PdfBoxEngineRuntime.tempFileUsage(scratchDir)).use { doc ->
                val font = PdfBoxEngineRuntime.resolvePdfFont(context, doc, text, bold = false)
                val safeText = text
                    .replace("\r\n", "\n")
                    .replace('\r', '\n')
                    .split('\n')
                    .joinToString("\n") { line -> PdfBoxEngineRuntime.filterEncodableText(font, line) }

                val wrappedLines = wrapParagraphLines(
                    text = safeText,
                    font = font,
                    fontSize = clampedFontSize,
                    maxWidth = contentWidth
                )

                val linesPerPage = ((pageSize.height - clampedMargin * 2f) / lineLeading).toInt().coerceAtLeast(1)
                val pageChunks = wrappedLines.chunked(linesPerPage).ifEmpty { listOf(emptyList()) }
                val totalPages = pageChunks.size

                for ((pageIndex, pageLines) in pageChunks.withIndex()) {
                    PdfBoxEngineRuntime.checkNotInterrupted()
                    val page = PDPage(pageSize)
                    doc.addPage(page)

                    PDPageContentStream(doc, page).use { cs ->
                        cs.setFont(font, clampedFontSize)
                        var cursorY = pageSize.height - clampedMargin - clampedFontSize

                        for ((lineIdx, lineSpec) in pageLines.withIndex()) {
                            val line = lineSpec.text
                            if (line.isNotEmpty()) {
                                val textWidth = PdfBoxEngineRuntime.safeStringWidth(font, line, clampedFontSize)
                                val startX = when (alignment.lowercase()) {
                                    "center" -> clampedMargin + (contentWidth - textWidth) / 2f
                                    "right" -> clampedMargin + (contentWidth - textWidth)
                                    else -> clampedMargin
                                }
                                val isLastInParagraph = lineSpec.isParagraphEnd || lineIdx == pageLines.lastIndex
                                if (alignment.equals("justified", ignoreCase = true) && !isLastInParagraph) {
                                    drawJustifiedLine(
                                        cs = cs,
                                        font = font,
                                        fontSize = clampedFontSize,
                                        line = line,
                                        startX = clampedMargin,
                                        baselineY = cursorY,
                                        targetWidth = contentWidth
                                    )
                                } else {
                                    cs.beginText()
                                    cs.newLineAtOffset(startX, cursorY)
                                    cs.showText(line)
                                    cs.endText()
                                }
                            }
                            cursorY -= lineLeading
                        }
                    }

                    val frac = 0.22f + 0.68f * ((pageIndex + 1).toFloat() / totalPages.toFloat())
                    onProgress(frac, "Formatting page ${pageIndex + 1} of $totalPages...")
                }

                onProgress(0.93f, "Finalizing PDF...")
                doc.save(stagedOut)
            }
        }
    }

    private data class WrappedLine(val text: String, val isParagraphEnd: Boolean)

    private fun wrapParagraphLines(
        text: String,
        font: PDFont,
        fontSize: Float,
        maxWidth: Float
    ): List<WrappedLine> {
        if (text.isEmpty()) return listOf(WrappedLine(" ", true))
        val result = ArrayList<WrappedLine>()
        val paragraphs = text.split('\n')
        for (paragraph in paragraphs) {
            if (paragraph.isEmpty()) {
                result.add(WrappedLine("", true))
                continue
            }
            val words = paragraph.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) {
                result.add(WrappedLine("", true))
                continue
            }
            var currentLine = StringBuilder()
            for (word in words) {
                val candidate = if (currentLine.isEmpty()) word else "$currentLine $word"
                val candidateWidth = PdfBoxEngineRuntime.safeStringWidth(font, candidate, fontSize)
                if (candidateWidth <= maxWidth) {
                    currentLine = StringBuilder(candidate)
                } else {
                    if (currentLine.isNotEmpty()) {
                        result.add(WrappedLine(currentLine.toString(), false))
                        currentLine = StringBuilder()
                    }
                    // Break any single ultra-long word across lines safely
                    if (PdfBoxEngineRuntime.safeStringWidth(font, word, fontSize) <= maxWidth) {
                        currentLine.append(word)
                    } else {
                        var slice = StringBuilder()
                        for (ch in word) {
                            val next = "$slice$ch"
                            if (slice.isNotEmpty() && PdfBoxEngineRuntime.safeStringWidth(font, next, fontSize) > maxWidth) {
                                result.add(WrappedLine(slice.toString(), false))
                                slice = StringBuilder(ch.toString())
                            } else {
                                slice.append(ch)
                            }
                        }
                        if (slice.isNotEmpty()) {
                            currentLine.append(slice)
                        }
                    }
                }
            }
            result.add(WrappedLine(currentLine.toString(), true))
        }
        return result
    }

    private fun drawJustifiedLine(
        cs: PDPageContentStream,
        font: PDFont,
        fontSize: Float,
        line: String,
        startX: Float,
        baselineY: Float,
        targetWidth: Float
    ) {
        val words = line.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size <= 1) {
            cs.beginText()
            cs.newLineAtOffset(startX, baselineY)
            cs.showText(line)
            cs.endText()
            return
        }
        val wordsWidth = words.sumOf { PdfBoxEngineRuntime.safeStringWidth(font, it, fontSize).toDouble() }.toFloat()
        val extraTotal = (targetWidth - wordsWidth).coerceAtLeast(0f)
        val gap = (extraTotal / (words.size - 1)).coerceAtMost(fontSize * 3f)
        var cursorX = startX
        for ((idx, word) in words.withIndex()) {
            cs.beginText()
            cs.newLineAtOffset(cursorX, baselineY)
            cs.showText(word)
            cs.endText()
            if (idx < words.lastIndex) {
                cursorX += PdfBoxEngineRuntime.safeStringWidth(font, word, fontSize) + gap
            }
        }
    }

    fun extractTextFromPdf(
        context: Context,
        pdfUri: Uri,
        onProgress: (Int, Int) -> Unit
    ): String {
        var lastReportedPage = 0
        val result = OcrProcessor.extractPdfText(
            context = context,
            pdfUri = pdfUri,
            config = OcrConfig(),
            ocrEngine = OfflineOcrRegistry.getOrInitialize(context),
            onProgress = { progress ->
                if (progress.currentPage > lastReportedPage && progress.totalPages > 0) {
                    lastReportedPage = progress.currentPage
                    onProgress(progress.currentPage, progress.totalPages)
                }
            }
        )
        return result.combinedText
    }

    fun extractTextFromPdfDetailed(
        context: Context,
        pdfUri: Uri,
        config: OcrConfig = OcrConfig(),
        ocrEngine: OfflineOcrEngine = OfflineOcrRegistry.getOrInitialize(context),
        isCancelled: () -> Boolean = { false },
        onProgress: (OcrProgress) -> Unit = {}
    ): OcrDocumentResult = OcrProcessor.extractPdfText(
        context = context,
        pdfUri = pdfUri,
        config = config,
        ocrEngine = ocrEngine,
        isCancelled = isCancelled,
        onProgress = onProgress
    )

    fun extractTextFromImage(
        context: Context,
        imageUri: Uri,
        config: OcrConfig = OcrConfig(),
        ocrEngine: OfflineOcrEngine = OfflineOcrRegistry.getOrInitialize(context),
        isCancelled: () -> Boolean = { false },
        onProgress: (OcrProgress) -> Unit = {}
    ): OcrPageExtractionResult = OcrProcessor.recognizeImageUri(
        context = context,
        imageUri = imageUri,
        config = config,
        ocrEngine = ocrEngine,
        isCancelled = isCancelled,
        onProgress = onProgress
    )

    fun convertPdfToWordDocx(
        context: Context,
        pdfUri: Uri,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        convertPdfToWordWithReport(
            context = context,
            pdfUri = pdfUri,
            outputStream = outputStream,
            ocrEngine = OfflineOcrRegistry.getOrInitialize(context),
            onProgress = onProgress
        )
    }

    fun convertPdfToWordWithReport(
        context: Context,
        pdfUri: Uri,
        outputStream: OutputStream,
        ocrEngine: OfflineOcrEngine = OfflineOcrRegistry.getOrInitialize(context),
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): PdfToWordConversionReport = PdfBoxWordConverter.convertPdfToWordDocx(
        context = context,
        pdfUri = pdfUri,
        outputStream = outputStream,
        ocrEngine = ocrEngine,
        onProgress = onProgress
    )
}
