package com.example.scanner

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Non-destructive, memory-safe document image processing pipeline.
 * Always reads from the original immutable source file (image or imported PDF page),
 * downsampling safely via inJustDecodeBounds + inSampleSize before perspective warp,
 * rotation, enhancement presets, brightness, contrast, sharpness, and threshold adjustments.
 */
object DocumentImageProcessor {

    const val PREVIEW_MAX_DIMENSION = 960
    const val THUMBNAIL_MAX_DIMENSION = 320
    const val EXPORT_MAX_DIMENSION = 2200

    /**
     * Decodes a source image file safely bounded to [maxDimension], applying EXIF orientation so
     * camera photos and gallery imports always appear upright.
     */
    fun decodeBoundedImageFile(file: File, maxDimension: Int): Bitmap? {
        if (!file.isFile || file.length() <= 0L) return null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val origW = bounds.outWidth
        val origH = bounds.outHeight
        if (origW <= 0 || origH <= 0) return null

        val sampleSize = computeInSampleSize(origW, origH, maxDimension)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null

        val orientation = readExifOrientation(file)
        if (orientation == ExifInterface.ORIENTATION_NORMAL || orientation == ExifInterface.ORIENTATION_UNDEFINED) {
            return decoded
        }

        val swap = orientationSwapsAxes(orientation)
        val outW = if (swap) decoded.height else decoded.width
        val outH = if (swap) decoded.width else decoded.height
        val transformed = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        try {
            val canvas = android.graphics.Canvas(transformed)
            val matrix = android.graphics.Matrix().apply {
                postTranslate(-decoded.width / 2f, -decoded.height / 2f)
                postConcat(com.example.ImageUtils.exifMatrix(orientation))
                postTranslate(outW / 2f, outH / 2f)
            }
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(decoded, matrix, paint)
            return transformed
        } catch (t: Throwable) {
            if (!transformed.isRecycled) transformed.recycle()
            throw t
        } finally {
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    /**
     * Renders a single page of an imported PDF file into a bounded [Bitmap] on a white page background.
     */
    fun renderPdfPageBitmap(pdfFile: File, pageIndex: Int, maxDimension: Int): Bitmap? {
        if (!pdfFile.isFile || pdfFile.length() <= 0L || pageIndex < 0) return null
        val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
        return pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                if (pageIndex >= renderer.pageCount) return null
                renderer.openPage(pageIndex).use { page ->
                    val pageW = page.width.coerceAtLeast(1)
                    val pageH = page.height.coerceAtLeast(1)
                    val scale = maxDimension.toFloat() / max(pageW, pageH).toFloat()
                    val targetW = max(16, (pageW * scale).roundToInt())
                    val targetH = max(16, (pageH * scale).roundToInt())
                    val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        }
    }

    /**
     * Decodes the unmodified original source bitmap for crop-quad editing (before perspective warp).
     */
    fun loadOriginalSourceBitmap(page: ScannedPage, maxDimension: Int = PREVIEW_MAX_DIMENSION): Bitmap? {
        return when (val src = page.source) {
            is ScannedPageSource.ImageFile -> decodeBoundedImageFile(src.file, maxDimension)
            is ScannedPageSource.ImportedPdfPage -> renderPdfPageBitmap(src.pdfFile, src.pageIndex, maxDimension)
        }
    }

    /**
     * Reusable pixel workspace owned by interactive preview sessions to avoid reallocating
     * megapixel IntArray buffers on every enhancement or sharpening slider update.
     */
    class PreviewWorkspace {
        private var pixelBuffer: IntArray = IntArray(0)
        private var sharpenBuffer: IntArray = IntArray(0)

        fun acquirePixels(size: Int): IntArray {
            if (pixelBuffer.size < size) {
                pixelBuffer = IntArray(size)
            }
            return pixelBuffer
        }

        fun acquireSharpenBuffer(size: Int): IntArray {
            if (sharpenBuffer.size < size) {
                sharpenBuffer = IntArray(size)
            }
            return sharpenBuffer
        }

        fun release() {
            pixelBuffer = IntArray(0)
            sharpenBuffer = IntArray(0)
        }
    }

    /**
     * Produces the perspective-warped and rotated preview bitmap directly from an already-decoded
     * [sourceBitmap] so crop/rotation/enhancement changes avoid re-reading disk files.
     */
    fun warpAndRotateFromSource(
        sourceBitmap: Bitmap,
        cropQuad: DocumentQuad,
        normalizedRotation: Int,
        maxDimension: Int = PREVIEW_MAX_DIMENSION
    ): Bitmap {
        val warped = PerspectiveTransformer.warpPerspective(sourceBitmap, cropQuad, maxDimension)
        return if (normalizedRotation != 0) {
            try {
                PerspectiveTransformer.rotateBitmap(warped, normalizedRotation)
            } finally {
                if (!warped.isRecycled) warped.recycle()
            }
        } else {
            warped
        }
    }

    /**
     * Runs the complete non-destructive pipeline for a [ScannedPage]:
     * Source decode -> Perspective warp / crop -> Rotation -> Enhancement & manual tuning.
     */
    fun renderProcessedPage(
        page: ScannedPage,
        maxDimension: Int = PREVIEW_MAX_DIMENSION
    ): Bitmap? {
        val raw = loadOriginalSourceBitmap(page, maxDimension = (maxDimension * 1.25f).roundToInt())
            ?: return null

        val rotated = try {
            warpAndRotateFromSource(raw, page.cropQuad, page.normalizedRotation, maxDimension)
        } finally {
            raw.recycle()
        }

        val enhanced = try {
            applyEnhancements(rotated, page.adjustments)
        } finally {
            if (!page.adjustments.isDefault) {
                rotated.recycle()
            }
        }
        return enhanced
    }

    /**
     * Applies enhancement preset + manual brightness, contrast, sharpness, and threshold adjustments
     * to [source]. Returns [source] directly when [adjustments.isDefault] is true, or a newly allocated
     * processed Bitmap otherwise.
     */
    fun applyEnhancements(
        source: Bitmap,
        adjustments: ImageAdjustments,
        workspace: PreviewWorkspace? = null
    ): Bitmap {
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return source
        val adj = adjustments.normalized()
        if (adj.isDefault) return source

        val w = source.width
        val h = source.height
        val pixelCount = w * h
        val pixels = workspace?.acquirePixels(pixelCount) ?: IntArray(pixelCount)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val brightnessOffset = adj.brightness * 110f
        val contrastFactor = adj.contrast

        // For DOCUMENT enhancement, estimate upper paper white point (92nd percentile luminance)
        // so shaded paper backgrounds become crisp clean white without clipping dark ink.
        var docWhitePoint = 240f
        var docBlackPoint = 24f
        if (adj.preset == EnhancementPreset.DOCUMENT) {
            val hist = IntArray(256)
            val step = max(1, pixelCount / 4096)
            var samples = 0
            var i = 0
            while (i < pixelCount) {
                val c = pixels[i]
                val lum = (77 * Color.red(c) + 150 * Color.green(c) + 29 * Color.blue(c)) shr 8
                hist[lum]++
                samples++
                i += step
            }
            if (samples > 0) {
                docBlackPoint = percentileFromHistogram(hist, samples, 0.05f).toFloat().coerceIn(5f, 95f)
                docWhitePoint = percentileFromHistogram(hist, samples, 0.90f).toFloat().coerceIn(145f, 252f)
                if (docWhitePoint - docBlackPoint < 40f) {
                    docWhitePoint = min(255f, docBlackPoint + 40f)
                }
            }
        }

        val bwCutoff = (adj.threshold * 255f).roundToInt().coerceIn(10, 245)

        for (i in 0 until pixelCount) {
            val c = pixels[i]
            var r = Color.red(c).toFloat()
            var g = Color.green(c).toFloat()
            var b = Color.blue(c).toFloat()

            when (adj.preset) {
                EnhancementPreset.ORIGINAL -> {
                    // Keep natural color balance before manual sliders
                }
                EnhancementPreset.DOCUMENT -> {
                    // Stretch tonal range to crisp paper white while boosting ink contrast slightly
                    val span = docWhitePoint - docBlackPoint
                    r = ((r - docBlackPoint) / span * 255f).coerceIn(0f, 255f)
                    g = ((g - docBlackPoint) / span * 255f).coerceIn(0f, 255f)
                    b = ((b - docBlackPoint) / span * 255f).coerceIn(0f, 255f)
                    // Gently lift near-white paper regions and crisp up dark text
                    val lum = 0.299f * r + 0.587f * g + 0.114f * b
                    if (lum > 185f) {
                        val lift = ((lum - 185f) / 70f) * 28f
                        r += lift
                        g += lift
                        b += lift
                    }
                    r = (r - 128f) * 1.15f + 128f
                    g = (g - 128f) * 1.15f + 128f
                    b = (b - 128f) * 1.15f + 128f
                }
                EnhancementPreset.GRAYSCALE -> {
                    val lum = 0.299f * r + 0.587f * g + 0.114f * b
                    r = lum
                    g = lum
                    b = lum
                }
                EnhancementPreset.BLACK_WHITE -> {
                    val lum = 0.299f * r + 0.587f * g + 0.114f * b
                    r = lum
                    g = lum
                    b = lum
                }
            }

            // Apply user brightness & contrast
            r = ((r - 128f) * contrastFactor + 128f + brightnessOffset).coerceIn(0f, 255f)
            g = ((g - 128f) * contrastFactor + 128f + brightnessOffset).coerceIn(0f, 255f)
            b = ((b - 128f) * contrastFactor + 128f + brightnessOffset).coerceIn(0f, 255f)

            if (adj.preset == EnhancementPreset.BLACK_WHITE) {
                val lum = (0.299f * r + 0.587f * g + 0.114f * b).roundToInt()
                val bin = if (lum >= bwCutoff) 255 else 0
                pixels[i] = Color.argb(255, bin, bin, bin)
            } else {
                pixels[i] = Color.argb(255, r.roundToInt(), g.roundToInt(), b.roundToInt())
            }
        }

        val finalPixels = if (adj.sharpness > 0.01f && w >= 3 && h >= 3 && adj.preset != EnhancementPreset.BLACK_WHITE) {
            applyUnsharpMask(pixels, w, h, adj.sharpness * 1.35f, workspace)
        } else {
            pixels
        }

        val output = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        output.setPixels(finalPixels, 0, w, 0, 0, w, h)
        return output
    }

    internal fun computeInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
        var inSampleSize = 1
        val longest = max(width, height)
        if (longest > maxDimension) {
            val halfLongest = longest / 2
            while ((halfLongest / inSampleSize) >= maxDimension) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun readExifOrientation(file: File): Int {
        return try {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    private fun orientationSwapsAxes(orientation: Int): Boolean =
        com.example.ImageUtils.orientationSwapsAxes(orientation)

    private fun percentileFromHistogram(hist: IntArray, total: Int, fraction: Float): Int {
        val target = (total * fraction).roundToInt().coerceIn(1, total)
        var acc = 0
        for (i in hist.indices) {
            acc += hist[i]
            if (acc >= target) return i
        }
        return 255
    }

    private fun applyUnsharpMask(
        src: IntArray,
        width: Int,
        height: Int,
        amount: Float,
        workspace: PreviewWorkspace? = null
    ): IntArray {
        val count = width * height
        val out = workspace?.acquireSharpenBuffer(count) ?: IntArray(count)
        System.arraycopy(src, 0, out, 0, count)
        for (y in 1 until height - 1) {
            val rowAbove = (y - 1) * width
            val rowCurr = y * width
            val rowBelow = (y + 1) * width
            for (x in 1 until width - 1) {
                val center = src[rowCurr + x]
                val n1 = src[rowAbove + x]
                val n2 = src[rowBelow + x]
                val n3 = src[rowCurr + x - 1]
                val n4 = src[rowCurr + x + 1]

                val blurR = (Color.red(n1) + Color.red(n2) + Color.red(n3) + Color.red(n4)) * 0.25f
                val blurG = (Color.green(n1) + Color.green(n2) + Color.green(n3) + Color.green(n4)) * 0.25f
                val blurB = (Color.blue(n1) + Color.blue(n2) + Color.blue(n3) + Color.blue(n4)) * 0.25f

                val cr = Color.red(center)
                val cg = Color.green(center)
                val cb = Color.blue(center)

                val nr = (cr + amount * (cr - blurR)).roundToInt().coerceIn(0, 255)
                val ng = (cg + amount * (cg - blurG)).roundToInt().coerceIn(0, 255)
                val nb = (cb + amount * (cb - blurB)).roundToInt().coerceIn(0, 255)
                out[rowCurr + x] = Color.argb(255, nr, ng, nb)
            }
        }
        return out
    }
}
