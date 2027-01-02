package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.OutputStream

internal data class ImageBounds(
    val width: Int,
    val height: Int
) {
    val longestEdge: Int get() = maxOf(width, height)
}

object ImageUtils {

    private const val MAX_WATERMARK_OUTPUT_EDGE = 2400

    fun addWatermark(
        context: Context,
        baseImageUri: Uri,
        watermarkType: String, // "text" or "image"
        watermarkText: String,
        watermarkImageUri: Uri?,
        position: String,
        opacity: Float, // 0.0 to 1.0
        rotation: Float,
        size: Float, // 0.1 to 2.5 multiplier for text, or proportion for image
        colorStr: String, // Hex color for text
        outputStream: OutputStream,
        outputFormat: Bitmap.CompressFormat? = null
    ) {
        val baseBitmap = decodeNormalizedMutableBitmap(context, baseImageUri, MAX_WATERMARK_OUTPUT_EDGE)
            ?: throw IllegalStateException("Failed to open or decode base image")

        try {
            val canvas = Canvas(baseBitmap)
            val safeOpacity = opacity.coerceIn(0f, 1f)
            val safeSize = size.coerceIn(0.1f, 5f)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.alpha = (safeOpacity * 255).toInt().coerceIn(0, 255)

            val width = baseBitmap.width
            val height = baseBitmap.height
            val margin = (width * 0.05f).coerceAtLeast(20f)

            var x = 0f
            var y = 0f

            if (watermarkType == "text") {
                paint.color = try {
                    android.graphics.Color.parseColor(colorStr)
                } catch (_: Exception) {
                    android.graphics.Color.BLACK
                }
                paint.alpha = (safeOpacity * 255).toInt().coerceIn(0, 255)

                val baseTextSize = width * 0.05f
                paint.textSize = (baseTextSize * safeSize).coerceAtLeast(8f)
                paint.typeface = android.graphics.Typeface.create(
                    android.graphics.Typeface.DEFAULT,
                    android.graphics.Typeface.BOLD
                )

                val bounds = android.graphics.Rect()
                paint.getTextBounds(watermarkText, 0, watermarkText.length, bounds)
                val textWidth = paint.measureText(watermarkText)
                val textHeight = bounds.height().toFloat().coerceAtLeast(paint.textSize * 0.7f)

                when {
                    position.contains("left") -> x = margin
                    position.contains("center") -> x = (width - textWidth) / 2f
                    position.contains("right") -> x = width - textWidth - margin
                    else -> x = (width - textWidth) / 2f
                }

                when {
                    position.contains("top") -> y = margin + textHeight
                    position.contains("bottom") -> y = height - margin
                    else -> y = (height + textHeight) / 2f
                }

                canvas.save()
                canvas.rotate(rotation, x + textWidth / 2f, y - textHeight / 2f)
                canvas.drawText(watermarkText, x, y, paint)
                canvas.restore()
            } else if (watermarkType == "image" && watermarkImageUri != null) {
                val targetWmWidth = (width * 0.2f * safeSize).coerceIn(16f, width.toFloat())
                val wmBitmap = decodeNormalizedBitmap(
                    context = context,
                    uri = watermarkImageUri,
                    maxDimension = targetWmWidth.toInt().coerceAtLeast(256)
                ) ?: throw IllegalStateException("Failed to decode watermark image")

                try {
                    val scale = targetWmWidth / wmBitmap.width.toFloat().coerceAtLeast(1f)
                    val targetWmHeight = (wmBitmap.height * scale).coerceAtLeast(1f)

                    when {
                        position.contains("left") -> x = margin
                        position.contains("center") -> x = (width - targetWmWidth) / 2f
                        position.contains("right") -> x = width - targetWmWidth - margin
                        else -> x = (width - targetWmWidth) / 2f
                    }

                    when {
                        position.contains("top") -> y = margin
                        position.contains("bottom") -> y = height - targetWmHeight - margin
                        else -> y = (height - targetWmHeight) / 2f
                    }

                    val scaleX = targetWmWidth / wmBitmap.width.toFloat()
                    val scaleY = targetWmHeight / wmBitmap.height.toFloat()

                    val matrix = Matrix().apply {
                        postScale(scaleX, scaleY)
                        postTranslate(x, y)
                        postRotate(rotation, x + targetWmWidth / 2f, y + targetWmHeight / 2f)
                    }

                    canvas.drawBitmap(wmBitmap, matrix, paint)
                } finally {
                    if (!wmBitmap.isRecycled) {
                        wmBitmap.recycle()
                    }
                }
            }

            val resolvedFormat = outputFormat ?: resolveFormat(context, baseImageUri)
            val quality = if (resolvedFormat == Bitmap.CompressFormat.PNG) 100 else 92
            val bufferedOut = outputStream.buffered()
            val encoded = baseBitmap.compress(resolvedFormat, quality, bufferedOut)
            if (!encoded) {
                throw IllegalStateException("Unable to encode watermarked image")
            }
            bufferedOut.flush()
        } finally {
            if (!baseBitmap.isRecycled) {
                baseBitmap.recycle()
            }
        }
    }

    private fun resolveFormat(context: Context, uri: Uri): Bitmap.CompressFormat {
        val mime = try {
            context.contentResolver.getType(uri)
        } catch (_: Exception) {
            null
        }?.lowercase()
        return if (mime == "image/png" || uri.toString().lowercase().endsWith("png")) {
            Bitmap.CompressFormat.PNG
        } else {
            Bitmap.CompressFormat.JPEG
        }
    }

    private fun decodeNormalizedMutableBitmap(
        context: Context,
        uri: Uri,
        maxDimension: Int
    ): Bitmap? {
        val decoded = decodeNormalizedBitmap(context, uri, maxDimension) ?: return null
        if (decoded.isMutable) {
            return decoded
        }
        return try {
            val mutableCopy = decoded.copy(Bitmap.Config.ARGB_8888, true)
                ?: throw OutOfMemoryError("Unable to create mutable bitmap copy")
            mutableCopy
        } finally {
            if (!decoded.isRecycled) {
                decoded.recycle()
            }
        }
    }

    internal fun decodeNormalizedBitmap(
        context: Context,
        uri: Uri,
        maxDimension: Int
    ): Bitmap? {
        val orientation = readExifOrientation(context, uri)
        val bounds = probeImageBounds(context, uri) ?: return null
        val inSampleSize = computeInSampleSize(
            width = bounds.width,
            height = bounds.height,
            maxDimension = maxDimension
        )

        val decodeOptions = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            this.inMutable = true
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: return null

        val longestEdge = maxOf(decoded.width, decoded.height)
        val needsDownscale = longestEdge > maxDimension
        val needsExifTransform = orientation != ExifInterface.ORIENTATION_NORMAL &&
            orientation != ExifInterface.ORIENTATION_UNDEFINED

        if (!needsDownscale && !needsExifTransform) {
            return decoded
        }

        return try {
            val scale = if (needsDownscale) maxDimension.toFloat() / longestEdge.toFloat() else 1f
            val matrix = exifMatrix(orientation)
            val preRotatedW = if (orientationSwapsAxes(orientation)) decoded.height else decoded.width
            val preRotatedH = if (orientationSwapsAxes(orientation)) decoded.width else decoded.height
            val targetW = (preRotatedW * scale).toInt().coerceAtLeast(1)
            val targetH = (preRotatedH * scale).toInt().coerceAtLeast(1)

            // Map center of source bitmap -> apply EXIF transform -> scale -> center in target canvas
            val drawMatrix = Matrix().apply {
                postTranslate(-decoded.width / 2f, -decoded.height / 2f)
                postConcat(matrix)
                postScale(scale, scale)
                postTranslate(targetW / 2f, targetH / 2f)
            }

            val normalized = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(normalized)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(decoded, drawMatrix, paint)
            normalized
        } finally {
            if (!decoded.isRecycled) {
                decoded.recycle()
            }
        }
    }

    internal fun readExifOrientation(context: Context, uri: Uri): Int {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    internal fun orientationSwapsAxes(orientation: Int): Boolean =
        orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            orientation == ExifInterface.ORIENTATION_TRANSVERSE

    internal fun exifMatrix(orientation: Int): Matrix = Matrix().apply {
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                postRotate(90f)
                postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                postRotate(270f)
                postScale(-1f, 1f)
            }
        }
    }

    internal fun probeImageBounds(context: Context, uri: Uri): ImageBounds? {
        val stream = context.contentResolver.openInputStream(uri) ?: return null
        return stream.use { input ->
            probeBounds { options -> BitmapFactory.decodeStream(input, null, options) }
        }
    }

    internal fun probeImageBounds(file: File): ImageBounds? =
        probeBounds { options -> BitmapFactory.decodeFile(file.absolutePath, options) }

    internal fun probeImageBounds(
        bytes: ByteArray,
        offset: Int = 0,
        length: Int = bytes.size
    ): ImageBounds? = probeBounds { options ->
        BitmapFactory.decodeByteArray(bytes, offset, length, options)
    }

    internal fun computeInSampleSize(
        width: Int,
        height: Int,
        maxDimension: Int,
        tightFloor: Boolean = false
    ): Int {
        if (width <= 0 || height <= 0 || maxDimension <= 0) return 1
        var sample = 1
        val longest = maxOf(width, height)
        if (tightFloor) {
            val halfLongest = longest / 2
            while ((halfLongest / sample) >= maxDimension) {
                sample *= 2
            }
        } else {
            while ((longest / sample) > maxDimension * 2) {
                sample *= 2
            }
        }
        return sample.coerceAtLeast(1)
    }

    private inline fun probeBounds(decode: (BitmapFactory.Options) -> Unit): ImageBounds? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        decode(options)
        return if (options.outWidth > 0 && options.outHeight > 0) {
            ImageBounds(options.outWidth, options.outHeight)
        } else {
            null
        }
    }
}

