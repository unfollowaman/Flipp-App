package com.example

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import java.util.concurrent.ConcurrentHashMap

/**
 * Bounded, memory-aware LRU cache and adaptive renderer for PDF full-page views and lazy thumbnails.
 *
 * Ownership rule: cached Bitmaps may be referenced briefly by Compose `ImageBitmap` during
 * recomposition, so eviction removes entries from the cache without calling `Bitmap.recycle()`
 * manually; ART reclaims unreferenced native pixels safely via GC.
 */
object PdfBitmapCache {

    const val MIN_ADAPTIVE_PAGE_EDGE = 1600
    const val DEFAULT_ADAPTIVE_PAGE_EDGE = 1800
    const val MAX_ADAPTIVE_PAGE_EDGE = 2000
    const val COMPACT_HUB_THUMB_EDGE = 260
    const val GRID_THUMB_EDGE = 320

    private data class CacheKey(
        val uriString: String,
        val pageIndex: Int,
        val targetMaxEdge: Int
    )

    private val pageRenderLocks = ConcurrentHashMap<CacheKey, Any>()
    private val thumbnailRenderLocks = ConcurrentHashMap<CacheKey, Any>()

    private fun computeBudgetKb(fraction: Float, minKb: Int, maxKb: Int): Int {
        val maxHeapKb = (Runtime.getRuntime().maxMemory() / 1024L)
            .coerceAtLeast(32L * 1024L)
        return (maxHeapKb * fraction).toInt().coerceIn(minKb, maxKb)
    }

    private fun createBitmapLruCache(budgetKb: Int): LruCache<CacheKey, Bitmap> {
        return object : LruCache<CacheKey, Bitmap>(budgetKb) {
            override fun sizeOf(key: CacheKey, value: Bitmap): Int {
                if (value.isRecycled) return 1
                return (value.allocationByteCount / 1024).coerceAtLeast(1)
            }
        }
    }

    private val pageCache: LruCache<CacheKey, Bitmap> by lazy {
        createBitmapLruCache(computeBudgetKb(fraction = 0.11f, minKb = 8 * 1024, maxKb = 28 * 1024))
    }

    private val thumbnailCache: LruCache<CacheKey, Bitmap> by lazy {
        createBitmapLruCache(computeBudgetKb(fraction = 0.06f, minKb = 6 * 1024, maxKb = 16 * 1024))
    }

    /**
     * Computes an adaptive longest-edge pixel budget from viewport bounds, clamped to 1600–2000 px
     * so PDF text and annotations remain crisp without allocating unbounded multi-megapixel bitmaps.
     */
    fun computeAdaptivePageMaxEdge(viewportWidthPx: Int, viewportHeightPx: Int): Int {
        val longestViewport = maxOf(viewportWidthPx, viewportHeightPx)
        if (longestViewport <= 0) return DEFAULT_ADAPTIVE_PAGE_EDGE
        return (longestViewport * 1.15f).toInt().coerceIn(MIN_ADAPTIVE_PAGE_EDGE, MAX_ADAPTIVE_PAGE_EDGE)
    }

    fun getCachedPageBitmap(pdfUri: Uri, pageIndex: Int, maxEdge: Int): Bitmap? {
        val key = CacheKey(pdfUri.toString(), pageIndex, maxEdge)
        return pageCache.get(key)?.takeUnless { it.isRecycled }
    }

    fun getCachedThumbnailBitmap(pdfUri: Uri, pageIndex: Int, maxThumbEdge: Int): Bitmap? {
        val key = CacheKey(pdfUri.toString(), pageIndex, maxThumbEdge)
        return thumbnailCache.get(key)?.takeUnless { it.isRecycled }
    }

    fun putThumbnailBitmap(uri: Uri, pageIndex: Int, maxThumbEdge: Int, bitmap: Bitmap) {
        if (bitmap.isRecycled) return
        val key = CacheKey(uri.toString(), pageIndex, maxThumbEdge)
        thumbnailCache.put(key, bitmap)
    }

    fun getOrRenderThumbnailBitmap(
        context: Context,
        pdfUri: Uri,
        pageIndex: Int = 0,
        maxThumbEdge: Int = COMPACT_HUB_THUMB_EDGE
    ): Bitmap? {
        if (pageIndex < 0) return null
        val boundedEdge = maxThumbEdge.coerceIn(64, 720)
        val key = CacheKey(pdfUri.toString(), pageIndex, boundedEdge)
        thumbnailCache.get(key)?.takeUnless { it.isRecycled }?.let { return it }

        val keyLock = thumbnailRenderLocks.computeIfAbsent(key) { Any() }
        return synchronized(keyLock) {
            try {
                thumbnailCache.get(key)?.takeUnless { it.isRecycled }?.let { return@synchronized it }
                val rendered = renderSinglePageDirect(context, pdfUri, pageIndex, boundedEdge)
                if (rendered != null && !rendered.isRecycled) {
                    thumbnailCache.put(key, rendered)
                }
                rendered
            } finally {
                thumbnailRenderLocks.remove(key, keyLock)
            }
        }
    }

    fun getOrRenderImageThumbnailBitmap(
        context: Context,
        imageUri: Uri,
        maxThumbEdge: Int = COMPACT_HUB_THUMB_EDGE
    ): Bitmap? {
        val boundedEdge = maxThumbEdge.coerceIn(64, 720)
        val key = CacheKey(imageUri.toString(), 0, boundedEdge)
        thumbnailCache.get(key)?.takeUnless { it.isRecycled }?.let { return it }

        val keyLock = thumbnailRenderLocks.computeIfAbsent(key) { Any() }
        return synchronized(keyLock) {
            try {
                thumbnailCache.get(key)?.takeUnless { it.isRecycled }?.let { return@synchronized it }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(imageUri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, bounds)
                }
                val origW = bounds.outWidth
                val origH = bounds.outHeight
                if (origW <= 0 || origH <= 0) return@synchronized null

                var sample = 1
                while ((origW / sample) > boundedEdge * 2 || (origH / sample) > boundedEdge * 2) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                val decoded = context.contentResolver.openInputStream(imageUri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, opts)
                }
                if (decoded != null && !decoded.isRecycled) {
                    thumbnailCache.put(key, decoded)
                }
                decoded
            } catch (_: Throwable) {
                null
            } finally {
                thumbnailRenderLocks.remove(key, keyLock)
            }
        }
    }

    fun getOrRenderPageBitmap(
        context: Context,
        pdfUri: Uri,
        pageIndex: Int,
        maxEdge: Int = DEFAULT_ADAPTIVE_PAGE_EDGE
    ): Bitmap? {
        if (pageIndex < 0) return null
        val boundedMaxEdge = maxEdge.coerceIn(64, MAX_ADAPTIVE_PAGE_EDGE)
        val key = CacheKey(pdfUri.toString(), pageIndex, boundedMaxEdge)
        pageCache.get(key)?.takeUnless { it.isRecycled }?.let { return it }

        val keyLock = pageRenderLocks.computeIfAbsent(key) { Any() }
        return synchronized(keyLock) {
            try {
                pageCache.get(key)?.takeUnless { it.isRecycled }?.let { return@synchronized it }
                val rendered = renderSinglePageDirect(context, pdfUri, pageIndex, boundedMaxEdge)
                if (rendered != null && !rendered.isRecycled) {
                    pageCache.put(key, rendered)
                }
                rendered
            } finally {
                pageRenderLocks.remove(key, keyLock)
            }
        }
    }

    /**
     * Fetches cached thumbnails immediately and renders only uncached indices from [pageIndices]
     * inside a single `PdfRenderer` session, caching each rendered bitmap cleanly.
     */
    suspend fun getOrRenderThumbnailBatch(
        context: Context,
        pdfUri: Uri,
        pageIndices: List<Int>,
        maxThumbEdge: Int = GRID_THUMB_EDGE
    ): Map<Int, Bitmap> {
        if (pageIndices.isEmpty()) return emptyMap()
        val boundedEdge = maxThumbEdge.coerceIn(64, 720)
        val uriStr = pdfUri.toString()
        val result = LinkedHashMap<Int, Bitmap>(pageIndices.size)
        val missing = ArrayList<Int>(pageIndices.size)

        for (index in pageIndices) {
            if (index < 0) continue
            val key = CacheKey(uriStr, index, boundedEdge)
            val cached = thumbnailCache.get(key)?.takeUnless { it.isRecycled }
            if (cached != null) {
                result[index] = cached
            } else {
                missing.add(index)
            }
        }

        if (missing.isEmpty()) return result

        try {
            context.contentResolver.openFileDescriptor(pdfUri, "r")?.use { pfd ->
                val renderer = try {
                    PdfRenderer(pfd)
                } catch (_: SecurityException) {
                    return result
                }
                try {
                    val pageCount = renderer.pageCount
                    for (pageIndex in missing) {
                        if (!currentCoroutineContext().isActive || Thread.currentThread().isInterrupted) {
                            throw CancellationException("Thumbnail batch cancelled")
                        }
                        if (pageIndex !in 0 until pageCount) continue
                        val key = CacheKey(uriStr, pageIndex, boundedEdge)
                        val already = thumbnailCache.get(key)?.takeUnless { it.isRecycled }
                        if (already != null) {
                            result[pageIndex] = already
                            continue
                        }
                        val page = renderer.openPage(pageIndex)
                        val bitmap = try {
                            renderPdfPageToBitmap(page, boundedEdge)
                        } finally {
                            page.close()
                        }
                        thumbnailCache.put(key, bitmap)
                        result[pageIndex] = bitmap
                    }
                } finally {
                    renderer.close()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            AppLogger.e("PdfBitmapCache", "Error rendering thumbnail batch", t)
        }
        return result
    }

    internal fun renderSinglePageDirect(
        context: Context,
        pdfUri: Uri,
        pageIndex: Int,
        targetMaxEdge: Int
    ): Bitmap? {
        return try {
            context.contentResolver.openFileDescriptor(pdfUri, "r")?.use { pfd ->
                val renderer = try {
                    PdfRenderer(pfd)
                } catch (_: SecurityException) {
                    return null
                }
                try {
                    if (pageIndex !in 0 until renderer.pageCount) return null
                    val page = renderer.openPage(pageIndex)
                    try {
                        renderPdfPageToBitmap(page, targetMaxEdge)
                    } finally {
                        page.close()
                    }
                } finally {
                    renderer.close()
                }
            }
        } catch (e: Exception) {
            AppLogger.e("PdfBitmapCache", "Error rendering PDF page $pageIndex", e)
            null
        }
    }

    internal fun renderPdfPageToBitmap(page: PdfRenderer.Page, targetMaxEdge: Int): Bitmap {
        val pageW = page.width.coerceAtLeast(1)
        val pageH = page.height.coerceAtLeast(1)
        val longest = maxOf(pageW, pageH)
        val scale = targetMaxEdge.toFloat() / longest.toFloat()
        val width = (pageW * scale).toInt().coerceAtLeast(1)
        val height = (pageH * scale).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            return bitmap
        } catch (t: Throwable) {
            if (!bitmap.isRecycled) bitmap.recycle()
            throw t
        }
    }

    @Suppress("DEPRECATION")
    fun onTrimMemory(level: Int) {
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                clearAll()
            }
            level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                pageCache.trimToSize((pageCache.maxSize() / 4).coerceAtLeast(0))
                thumbnailCache.trimToSize((thumbnailCache.maxSize() / 2).coerceAtLeast(0))
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> {
                pageCache.trimToSize((pageCache.maxSize() / 2).coerceAtLeast(0))
                thumbnailCache.trimToSize((thumbnailCache.maxSize() / 2).coerceAtLeast(0))
            }
        }
    }

    fun clearAll() {
        pageCache.evictAll()
        thumbnailCache.evictAll()
    }

    fun pageCacheMaxKb(): Int = pageCache.maxSize()
    fun pageCacheSizeKb(): Int = pageCache.size()
    fun thumbnailCacheMaxKb(): Int = thumbnailCache.maxSize()
    fun thumbnailCacheSizeKb(): Int = thumbnailCache.size()
}
