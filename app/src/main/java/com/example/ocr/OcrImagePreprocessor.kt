package com.example.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import com.example.ImageUtils
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Bounded, EXIF-aware image decoding and selective lightweight preprocessing for offline OCR.
 *
 * Avoids expensive pixel transforms on already sharp/high-contrast documents; applies mild
 * upscaling only for low-resolution inputs and contrast stretching only when sparse luminance
 * sampling indicates a muddy/low-contrast capture.
 */
internal object OcrImagePreprocessor {

    data class PreparedOcrBitmap(
        val bitmap: Bitmap,
        val ownsBitmap: Boolean,
        val isLikelyBlank: Boolean
    )

    fun decodeImageUri(
        context: Context,
        imageUri: Uri,
        maxDimension: Int
    ): Bitmap {
        val decoded = try {
            ImageUtils.decodeNormalizedBitmap(context, imageUri, maxDimension)
        } catch (oom: OutOfMemoryError) {
            throw OcrException.UnreadableDocumentException(
                "Image is too large to decode within device memory.",
                oom
            )
        } catch (e: IOException) {
            throw OcrException.UnreadableDocumentException(
                "Could not read the selected image file.",
                e
            )
        }
        return decoded ?: throw OcrException.UnreadableDocumentException(
            "Selected file is not a supported or readable image (JPEG, PNG, WEBP)."
        )
    }

    /**
     * Checks whether [bitmap] appears visually uniform / blank (e.g., all-white scan page) using
     * O(1) sparse grid sampling so redundant OCR runs can be skipped cleanly.
     */
    fun isLikelyBlankBitmap(bitmap: Bitmap): Boolean {
        if (bitmap.isRecycled || bitmap.width <= 4 || bitmap.height <= 4) return true
        val stepX = max(1, bitmap.width / 36)
        val stepY = max(1, bitmap.height / 48)
        var minLuma = 255
        var maxLuma = 0
        var y = stepY / 2
        while (y < bitmap.height) {
            var x = stepX / 2
            while (x < bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                val r = (pixel ushr 16) and 0xFF
                val g = (pixel ushr 8) and 0xFF
                val b = pixel and 0xFF
                val luma = (77 * r + 150 * g + 29 * b) ushr 8
                if (luma < minLuma) minLuma = luma
                if (luma > maxLuma) maxLuma = luma
                if ((maxLuma - minLuma) >= 24) return false
                x += stepX
            }
            y += stepY
        }
        return (maxLuma - minLuma) < 24
    }

    /**
     * Returns an OCR-ready [Bitmap] without mutating or recycling [source].
     * Callers must recycle `result.bitmap` ONLY if `result.ownsBitmap == true`.
     */
    fun prepareBitmapForOcr(
        source: Bitmap,
        config: OcrConfig
    ): PreparedOcrBitmap {
        if (source.isRecycled || source.width <= 0 || source.height <= 0) {
            throw OcrException.UnreadableDocumentException("Page image buffer is empty or invalid.")
        }

        if (isLikelyBlankBitmap(source)) {
            return PreparedOcrBitmap(bitmap = source, ownsBitmap = false, isLikelyBlank = true)
        }

        val srcW = source.width
        val srcH = source.height
        val longest = max(srcW, srcH)

        val needsScaleUp = config.preprocessImages && longest in 48 until config.minUpscaleEdge
        val needsScaleDown = longest > config.maxImageDimension
        val targetEdge = when {
            needsScaleDown -> config.maxImageDimension
            needsScaleUp -> min(config.maxImageDimension, max(longest * 2, 1300))
            else -> longest
        }

        val lumaStats = if (config.preprocessImages) sampleLumaStats(source) else null
        val needsContrastBoost = lumaStats != null && (lumaStats.maxLuma - lumaStats.minLuma) in 24..115

        val needsConfigConversion = source.config != Bitmap.Config.ARGB_8888
        if (!needsScaleUp && !needsScaleDown && !needsContrastBoost && !needsConfigConversion) {
            return PreparedOcrBitmap(bitmap = source, ownsBitmap = false, isLikelyBlank = false)
        }

        val scale = targetEdge.toFloat() / longest.toFloat()
        val outW = max(1, (srcW * scale).roundToInt())
        val outH = max(1, (srcH * scale).roundToInt())
        val outBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(outBitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            if (needsContrastBoost && lumaStats != null) {
                val range = (lumaStats.maxLuma - lumaStats.minLuma).coerceAtLeast(1)
                val contrastScale = (240f / range.toFloat()).coerceIn(1.1f, 3.2f)
                val translate = -lumaStats.minLuma * contrastScale + 6f
                // Convert to high-contrast grayscale cleanly via hardware/Skia ColorMatrix
                val grayMatrix = ColorMatrix().apply { setSaturation(0f) }
                val stretchMatrix = ColorMatrix(
                    floatArrayOf(
                        contrastScale, 0f, 0f, 0f, translate,
                        0f, contrastScale, 0f, 0f, translate,
                        0f, 0f, contrastScale, 0f, translate,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                grayMatrix.postConcat(stretchMatrix)
                paint.colorFilter = ColorMatrixColorFilter(grayMatrix)
            }
            val matrix = Matrix().apply {
                setScale(outW.toFloat() / srcW.toFloat(), outH.toFloat() / srcH.toFloat())
            }
            canvas.drawBitmap(source, matrix, paint)
            return PreparedOcrBitmap(bitmap = outBitmap, ownsBitmap = true, isLikelyBlank = false)
        } catch (t: Throwable) {
            if (!outBitmap.isRecycled) outBitmap.recycle()
            throw t
        }
    }

    private data class LumaStats(val minLuma: Int, val maxLuma: Int)

    private fun sampleLumaStats(bitmap: Bitmap): LumaStats {
        val stepX = max(1, bitmap.width / 40)
        val stepY = max(1, bitmap.height / 52)
        var minL = 255
        var maxL = 0
        var y = stepY / 2
        while (y < bitmap.height) {
            var x = stepX / 2
            while (x < bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                val r = (pixel ushr 16) and 0xFF
                val g = (pixel ushr 8) and 0xFF
                val b = pixel and 0xFF
                val luma = (77 * r + 150 * g + 29 * b) ushr 8
                if (luma < minL) minL = luma
                if (luma > maxL) maxL = luma
                x += stepX
            }
            y += stepY
        }
        return LumaStats(minL, maxL)
    }

    fun supportsMimeTypeOrExtension(mimeType: String?, fileName: String?): Boolean {
        val mime = mimeType?.lowercase().orEmpty()
        if (mime.startsWith("image/")) {
            return mime == "image/jpeg" ||
                mime == "image/jpg" ||
                mime == "image/png" ||
                mime == "image/webp" ||
                mime == "image/bmp"
        }
        val ext = fileName?.substringAfterLast('.', "")?.lowercase().orEmpty()
        return ext in setOf("jpg", "jpeg", "png", "webp", "bmp")
    }
}
