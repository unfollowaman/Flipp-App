package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

private const val TAG = "PdfThumbnailLoaders"

fun loadPdfThumbnails(context: Context, pdfUri: Uri, maxPages: Int = 4): List<Bitmap> {
    val bitmaps = mutableListOf<Bitmap>()
    val maxThumbEdge = 480
    try {
        context.contentResolver.openFileDescriptor(pdfUri, "r")?.use { pfd ->
            val renderer = try {
                PdfRenderer(pfd)
            } catch (e: SecurityException) {
                return emptyList()
            }
            try {
                val pagesToRender = minOf(renderer.pageCount, maxPages)
                for (i in 0 until pagesToRender) {
                    val page = renderer.openPage(i)
                    try {
                        val rawW = (page.width / 2).coerceAtLeast(1)
                        val rawH = (page.height / 2).coerceAtLeast(1)
                        val longest = maxOf(rawW, rawH)
                        val scale = if (longest > maxThumbEdge) maxThumbEdge.toFloat() / longest.toFloat() else 1f
                        val width = (rawW * scale).toInt().coerceAtLeast(1)
                        val height = (rawH * scale).toInt().coerceAtLeast(1)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        try {
                            bitmap.eraseColor(android.graphics.Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bitmaps.add(bitmap)
                        } catch (t: Throwable) {
                            if (!bitmap.isRecycled) bitmap.recycle()
                            throw t
                        }
                    } finally {
                        page.close()
                    }
                }
            } finally {
                renderer.close()
            }
        }
        return bitmaps
    } catch (e: Exception) {
        bitmaps.forEach { if (!it.isRecycled) it.recycle() }
        bitmaps.clear()
        AppLogger.e(TAG, "Error loading PDF thumbnails", e)
        return emptyList()
    }
}

/**
 * Renders a contiguous range `[startPage, startPage + count)` of zero-based PDF pages
 * into compact white-filled thumbnails without capping a document to its first 4 pages.
 */
fun loadPdfThumbnailRange(
    context: Context,
    pdfUri: Uri,
    startPage: Int,
    count: Int,
    maxThumbEdge: Int = 360
): Map<Int, Bitmap> {
    if (startPage < 0 || count <= 0) return emptyMap()
    val rendered = LinkedHashMap<Int, Bitmap>(count)
    try {
        context.contentResolver.openFileDescriptor(pdfUri, "r")?.use { pfd ->
            val renderer = try {
                PdfRenderer(pfd)
            } catch (_: SecurityException) {
                return emptyMap()
            }
            try {
                val endExclusive = minOf(renderer.pageCount, startPage + count)
                for (pageIndex in startPage until endExclusive) {
                    if (Thread.currentThread().isInterrupted) break
                    val page = renderer.openPage(pageIndex)
                    try {
                        rendered[pageIndex] = PdfBitmapCache.renderPdfPageToBitmap(page, maxThumbEdge)
                    } finally {
                        page.close()
                    }
                }
            } finally {
                renderer.close()
            }
        }
        return rendered
    } catch (e: CancellationException) {
        rendered.values.forEach { if (!it.isRecycled) it.recycle() }
        rendered.clear()
        throw e
    } catch (t: Throwable) {
        rendered.values.forEach { if (!it.isRecycled) it.recycle() }
        rendered.clear()
        AppLogger.e(TAG, "Error loading PDF thumbnail range", t)
        return emptyMap()
    }
}

/**
 * Streams PDF page thumbnails progressively from a single `PdfRenderer` session so the UI
 * can display the first 1-2 pages almost immediately while subsequent batches decode in the
 * background without reopening the PDF file descriptor.
 */
suspend fun streamPdfThumbnailsProgressive(
    context: Context,
    pdfUri: Uri,
    maxPages: Int = 60,
    firstBatchSize: Int = 2,
    batchSize: Int = 2,
    maxThumbEdge: Int = 300,
    skipPages: Set<Int> = emptySet(),
    onBatchRendered: suspend (batch: Map<Int, Bitmap>, totalCount: Int) -> Unit
) {
    if (maxPages <= 0) return
    val pendingBatch = LinkedHashMap<Int, Bitmap>()
    val callerContext = coroutineContext
    try {
        val totalCountAndStream = withContext(Dispatchers.IO) {
            context.contentResolver.openFileDescriptor(pdfUri, "r")?.use { pfd ->
                val renderer = try {
                    PdfRenderer(pfd)
                } catch (_: SecurityException) {
                    return@withContext 0
                }
                try {
                    val totalCount = renderer.pageCount
                    val pagesToRender = minOf(totalCount, maxPages)
                    var emittedCount = 0
                    var currentBatchTarget = firstBatchSize.coerceAtLeast(1)

                    for (pageIndex in 0 until pagesToRender) {
                        currentCoroutineContext().let { ctx ->
                            if (ctx[Job]?.isActive != true) {
                                throw CancellationException("Thumbnail stream cancelled")
                            }
                        }
                        if (pageIndex in skipPages) continue
                        val page = renderer.openPage(pageIndex)
                        try {
                            pendingBatch[pageIndex] = PdfBitmapCache.renderPdfPageToBitmap(page, maxThumbEdge)
                            emittedCount++
                        } finally {
                            page.close()
                        }

                        if (pendingBatch.size >= currentBatchTarget || pageIndex == pagesToRender - 1) {
                            val emitCopy = LinkedHashMap(pendingBatch)
                            pendingBatch.clear()
                            withContext(callerContext) {
                                onBatchRendered(emitCopy, totalCount)
                            }
                            currentBatchTarget = batchSize.coerceAtLeast(1)
                        }
                    }
                    if (pendingBatch.isNotEmpty()) {
                        val emitCopy = LinkedHashMap(pendingBatch)
                        pendingBatch.clear()
                        withContext(callerContext) {
                            onBatchRendered(emitCopy, totalCount)
                        }
                    }
                    totalCount
                } finally {
                    renderer.close()
                }
            } ?: 0
        }
        if (totalCountAndStream == 0 && pendingBatch.isNotEmpty()) {
            pendingBatch.values.forEach { if (!it.isRecycled) it.recycle() }
            pendingBatch.clear()
        }
    } catch (e: CancellationException) {
        pendingBatch.values.forEach { if (!it.isRecycled) it.recycle() }
        pendingBatch.clear()
        throw e
    } catch (t: Throwable) {
        pendingBatch.values.forEach { if (!it.isRecycled) it.recycle() }
        pendingBatch.clear()
        AppLogger.e(TAG, "Error streaming PDF thumbnails progressively", t)
    }
}

@JvmOverloads
fun loadPdfPageBitmap(
    context: Context,
    pdfUri: Uri,
    pageIndex: Int,
    maxPageEdge: Int = PdfBitmapCache.DEFAULT_ADAPTIVE_PAGE_EDGE
): Bitmap? {
    return PdfBitmapCache.getOrRenderPageBitmap(
        context = context,
        pdfUri = pdfUri,
        pageIndex = pageIndex,
        maxEdge = maxPageEdge
    )
}

fun loadImageThumbnail(context: Context, uri: Uri): Bitmap? {
    return try {
        ImageUtils.decodeNormalizedBitmap(context, uri, maxDimension = 256)
    } catch (e: Exception) {
        AppLogger.e(TAG, "Error loading image thumbnail", e)
        null
    }
}
