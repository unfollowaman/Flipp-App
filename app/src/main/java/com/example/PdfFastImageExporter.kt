package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import kotlinx.coroutines.CancellationException
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.ArrayDeque
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.Semaphore
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * High-throughput, bounded-memory PDF-to-image ZIP pipeline.
 *
 * Fixes key performance bottlenecks from the legacy sequential loop:
 * 1. Overlaps single-threaded `PdfRenderer` page rasterization with parallel multi-core `PNG`/`JPG`
 *    compression across a bounded sliding window so rendering and encoding run simultaneously.
 * 2. Eliminates double flash I/O (previously compressed every page to a scratch file and read it back
 *    into the ZIP even when callers only exported the ZIP).
 * 3. Reuses pooled `ARGB_8888` bitmaps via a `Semaphore`-bounded pool to stop GC pauses on 20–100p PDFs.
 * 4. Sets `Deflater.NO_COMPRESSION` for BOTH PNG and JPG inside the ZIP (previously wasted CPU
 *    re-deflating already JPEG-compressed bytes).
 * 5. Skips unneeded `300px` thumbnail Canvas downscaling when callers only export the archive.
 */
internal object PdfFastImageExporter {

    private const val ZIP_BUFFER_BYTES = 64 * 1024

    private fun computeTargetSize(pageWidth: Int, pageHeight: Int, clampedScale: Int): Pair<Int, Int> {
        // Guard oversized PDF page boxes (e.g. phone scans saved at pixel dimensions) cleanly per tier
        val maxEdge = when (clampedScale) {
            1 -> 1800
            2 -> 2800
            3 -> 3800
            else -> 4096
        }
        val rawW = (pageWidth * clampedScale).coerceAtLeast(1)
        val rawH = (pageHeight * clampedScale).coerceAtLeast(1)
        val longest = maxOf(rawW, rawH)
        return if (longest > maxEdge) {
            val factor = maxEdge.toFloat() / longest.toFloat()
            Pair(
                (rawW * factor).toInt().coerceAtLeast(1),
                (rawH * factor).toInt().coerceAtLeast(1)
            )
        } else {
            Pair(rawW, rawH)
        }
    }

    private data class EncodedPageData(
        val pageIndex: Int,
        val filename: String,
        val encodedBytes: ByteArray,
        val width: Int,
        val height: Int,
        val thumbBitmap: Bitmap?
    )

    private class BoundedBitmapPool {
        private val pool = ArrayDeque<Bitmap>(6)

        @Synchronized
        fun acquire(width: Int, height: Int, backgroundColor: Int): Bitmap {
            val iter = pool.iterator()
            while (iter.hasNext()) {
                val candidate = iter.next()
                if (!candidate.isRecycled && candidate.width == width && candidate.height == height) {
                    iter.remove()
                    candidate.eraseColor(backgroundColor)
                    return candidate
                }
            }
            return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bmp ->
                if (backgroundColor != Color.TRANSPARENT) {
                    bmp.eraseColor(backgroundColor)
                }
            }
        }

        @Synchronized
        fun release(bitmap: Bitmap) {
            if (bitmap.isRecycled) return
            if (pool.size < 4) {
                pool.addLast(bitmap)
            } else {
                bitmap.recycle()
            }
        }

        @Synchronized
        fun clear() {
            while (pool.isNotEmpty()) {
                val bmp = pool.removeFirst()
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
    }

    fun exportToZipStream(
        context: Context,
        pdfUri: Uri,
        format: String,
        scale: Int,
        pageRange: IntRange?,
        outputStream: OutputStream,
        entryNameProvider: (Int) -> String,
        allowEmptyDocument: Boolean = false,
        onProgress: (Int, Int) -> Unit
    ) {
        exportInternal(
            context = context,
            pdfUri = pdfUri,
            format = format,
            scale = scale,
            pageRange = pageRange,
            directZipOutputStream = outputStream,
            includePageArtifacts = false,
            entryNameProvider = entryNameProvider,
            allowEmptyDocument = allowEmptyDocument,
            onProgress = onProgress
        )
    }

    fun exportConversionResult(
        context: Context,
        pdfUri: Uri,
        format: String,
        scale: Int,
        pageRange: IntRange?,
        includePageArtifacts: Boolean,
        onProgress: (Int, Int) -> Unit
    ): ConversionResult {
        return exportInternal(
            context = context,
            pdfUri = pdfUri,
            format = format,
            scale = scale,
            pageRange = pageRange,
            directZipOutputStream = null,
            includePageArtifacts = includePageArtifacts,
            entryNameProvider = { pageIdx ->
                val ext = if (isJpgFormat(format)) "jpg" else "png"
                String.format(Locale.US, "page-%03d.%s", pageIdx + 1, ext)
            },
            allowEmptyDocument = false,
            onProgress = onProgress
        )!!
    }

    private fun isJpgFormat(format: String): Boolean {
        val upper = format.uppercase(Locale.US)
        return upper == "JPG" || upper == "JPEG"
    }

    private fun exportInternal(
        context: Context,
        pdfUri: Uri,
        format: String,
        scale: Int,
        pageRange: IntRange?,
        directZipOutputStream: OutputStream?,
        includePageArtifacts: Boolean,
        entryNameProvider: (Int) -> String,
        allowEmptyDocument: Boolean,
        onProgress: (Int, Int) -> Unit
    ): ConversionResult? {
        checkNotInterrupted()
        val isJpg = isJpgFormat(format)
        val clampedScale = scale.coerceIn(1, 4)
        val extension = if (isJpg) "jpg" else "png"
        val compressFormat = if (isJpg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG
        val compressQuality = if (isJpg) 85 else 100
        val backgroundColor = if (isJpg) Color.WHITE else Color.TRANSPARENT

        val operation = if (directZipOutputStream == null) {
            ScratchFileManager.beginOperation(context.cacheDir)
        } else {
            null
        }
        val pageResults = mutableListOf<ConvertedPageResult>()
        val bitmapPool = BoundedBitmapPool()

        val pfd = context.contentResolver.openFileDescriptor(pdfUri, "r")
            ?: run {
                operation?.close()
                throw Exception("Failed to open file descriptor")
            }

        val workerCount = minOf(3, Runtime.getRuntime().availableProcessors().coerceAtLeast(2))
        val inFlightLimit = Semaphore(workerCount + 1)
        val encoderPool = Executors.newFixedThreadPool(workerCount)
        val pendingFutures = ArrayDeque<Future<EncodedPageData>>(workerCount + 2)

        try {
            val zipScratchFile = operation?.createTempFile("converted_images_", ".zip")
            val rawZipTarget = directZipOutputStream ?: operation!!.openOutputStream(zipScratchFile!!)

            pfd.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    checkNotInterrupted()
                    val totalPages = renderer.pageCount
                    val range = pageRange ?: (0 until totalPages)
                    val validRange = range.filter { it in 0 until totalPages }
                    val totalToConvert = validRange.size

                    if (totalToConvert == 0 && !allowEmptyDocument) {
                        throw IllegalArgumentException("No valid pages selected to convert")
                    }

                    ZipOutputStream(BufferedOutputStream(rawZipTarget, ZIP_BUFFER_BYTES)).use { zipOut ->
                        // Both PNG (deflated internally) and JPEG are already compressed; skip redundant ZIP deflation
                        zipOut.setLevel(Deflater.NO_COMPRESSION)

                        var writtenCount = 0

                        fun flushOneEncodedPage(encoded: EncodedPageData) {
                            zipOut.putNextEntry(ZipEntry(encoded.filename))
                            zipOut.write(encoded.encodedBytes)
                            zipOut.closeEntry()

                            if (includePageArtifacts && operation != null) {
                                val pageFile = operation.createTempFile("page_${encoded.pageIndex + 1}_", ".$extension")
                                operation.openOutputStream(pageFile).use { fos ->
                                    fos.write(encoded.encodedBytes)
                                    fos.flush()
                                }
                                val pageArtifact = operation.retain(pageFile)
                                try {
                                    pageResults.add(
                                        ConvertedPageResult(
                                            pageIndex = encoded.pageIndex,
                                            filename = encoded.filename,
                                            file = pageArtifact,
                                            bitmap = encoded.thumbBitmap
                                        )
                                    )
                                } catch (t: Throwable) {
                                    pageArtifact.close()
                                    encoded.thumbBitmap?.let { if (!it.isRecycled) it.recycle() }
                                    throw t
                                }
                            } else {
                                encoded.thumbBitmap?.let { if (!it.isRecycled) it.recycle() }
                            }

                            writtenCount += 1
                            onProgress(writtenCount, totalToConvert)
                        }

                        for (pageIndex in validRange) {
                            checkNotInterrupted()

                            // Drain completed head items while keeping the encoder queue saturated
                            while (pendingFutures.size >= workerCount + 1) {
                                checkNotInterrupted()
                                flushOneEncodedPage(awaitEncodedPage(pendingFutures.removeFirst()))
                            }

                            inFlightLimit.acquire()
                            var handedOff = false
                            val renderedBitmap: Bitmap
                            val targetW: Int
                            val targetH: Int
                            try {
                                val page = renderer.openPage(pageIndex)
                                try {
                                    val size = computeTargetSize(page.width, page.height, clampedScale)
                                    targetW = size.first
                                    targetH = size.second
                                    renderedBitmap = bitmapPool.acquire(targetW, targetH, backgroundColor)
                                    try {
                                        page.render(renderedBitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    } catch (t: Throwable) {
                                        bitmapPool.release(renderedBitmap)
                                        throw t
                                    }
                                } finally {
                                    page.close()
                                }

                                val entryName = entryNameProvider(pageIndex)
                                val future = encoderPool.submit(Callable {
                                    try {
                                        checkNotInterrupted()
                                        val baos = ByteArrayOutputStream(if (isJpg) 96 * 1024 else 256 * 1024)
                                        renderedBitmap.compress(compressFormat, compressQuality, baos)

                                        val thumb = if (includePageArtifacts) {
                                            createPageThumbnail(renderedBitmap, targetW, targetH)
                                        } else {
                                            null
                                        }
                                        EncodedPageData(
                                            pageIndex = pageIndex,
                                            filename = entryName,
                                            encodedBytes = baos.toByteArray(),
                                            width = targetW,
                                            height = targetH,
                                            thumbBitmap = thumb
                                        )
                                    } finally {
                                        bitmapPool.release(renderedBitmap)
                                        inFlightLimit.release()
                                    }
                                })
                                handedOff = true
                                pendingFutures.addLast(future)
                            } finally {
                                if (!handedOff) {
                                    inFlightLimit.release()
                                }
                            }
                        }

                        while (pendingFutures.isNotEmpty()) {
                            checkNotInterrupted()
                            flushOneEncodedPage(awaitEncodedPage(pendingFutures.removeFirst()))
                        }

                        zipOut.finish()
                        zipOut.flush()
                    }
                }
            }

            if (operation == null || zipScratchFile == null) {
                return null
            }

            if (!zipScratchFile.isFile || zipScratchFile.length() <= 0L) {
                throw IllegalStateException("Generated image archive is empty")
            }
            val zipArtifact = operation.retain(zipScratchFile)
            return try {
                ConversionResult(pages = pageResults, zipFile = zipArtifact)
            } catch (t: Throwable) {
                zipArtifact.close()
                throw t
            }
        } catch (t: Throwable) {
            pendingFutures.forEach { it.cancel(true) }
            pageResults.forEach { page ->
                page.file.close()
                page.bitmap?.let { if (!it.isRecycled) it.recycle() }
            }
            throw t
        } finally {
            encoderPool.shutdownNow()
            try {
                encoderPool.awaitTermination(1, java.util.concurrent.TimeUnit.SECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            bitmapPool.clear()
            operation?.close()
        }
    }

    private fun createPageThumbnail(source: Bitmap, width: Int, height: Int): Bitmap {
        val thumbScale = 300f / maxOf(width, height).coerceAtLeast(1)
        val thumbW = maxOf(1, (width * thumbScale).toInt())
        val thumbH = maxOf(1, (height * thumbScale).toInt())
        return Bitmap.createBitmap(thumbW, thumbH, Bitmap.Config.ARGB_8888).also { target ->
            val canvas = Canvas(target)
            val matrix = Matrix().apply {
                postScale(thumbW.toFloat() / width.toFloat(), thumbH.toFloat() / height.toFloat())
            }
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(source, matrix, paint)
        }
    }

    private fun awaitEncodedPage(future: Future<EncodedPageData>): EncodedPageData {
        return try {
            future.get()
        } catch (e: InterruptedException) {
            future.cancel(true)
            Thread.currentThread().interrupt()
            throw CancellationException("PDF image export interrupted", e)
        } catch (e: java.util.concurrent.ExecutionException) {
            future.cancel(true)
            val cause = e.cause
            if (cause is CancellationException) throw cause
            if (cause is InterruptedException) {
                Thread.currentThread().interrupt()
                throw CancellationException("PDF image export interrupted", cause)
            }
            throw e
        }
    }

    private fun checkNotInterrupted() {
        if (Thread.currentThread().isInterrupted) {
            throw CancellationException("PDF image export interrupted")
        }
    }
}
