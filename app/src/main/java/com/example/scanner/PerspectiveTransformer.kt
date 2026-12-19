package com.example.scanner

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin projective homography perspective corrector and rotation transformer.
 * Unwarps an arbitrary quadrilateral document region into a clean, aspect-preserving rectangle
 * using inverse projective mapping with bilinear interpolation.
 */
object PerspectiveTransformer {

    /**
     * Computes target rectangle dimensions (width, height) from the four corners in pixel space,
     * preserving natural document aspect ratio and bounding output to [maxOutputDimension].
     */
    fun computeOutputDimensions(
        sourceWidth: Int,
        sourceHeight: Int,
        quad: DocumentQuad,
        maxOutputDimension: Int = 2200
    ): Pair<Int, Int> {
        val safeMax = maxOutputDimension.coerceAtLeast(64)
        val tlX = quad.topLeft.x * sourceWidth
        val tlY = quad.topLeft.y * sourceHeight
        val trX = quad.topRight.x * sourceWidth
        val trY = quad.topRight.y * sourceHeight
        val brX = quad.bottomRight.x * sourceWidth
        val brY = quad.bottomRight.y * sourceHeight
        val blX = quad.bottomLeft.x * sourceWidth
        val blY = quad.bottomLeft.y * sourceHeight

        val topWidth = hypot(trX - tlX, trY - tlY)
        val bottomWidth = hypot(brX - blX, brY - blY)
        val leftHeight = hypot(blX - tlX, blY - tlY)
        val rightHeight = hypot(brX - trX, brY - trY)

        val naturalWidth = max(topWidth, bottomWidth).coerceAtLeast(16f)
        val naturalHeight = max(leftHeight, rightHeight).coerceAtLeast(16f)

        val longest = max(naturalWidth, naturalHeight)
        val scale = if (longest > safeMax) safeMax.toFloat() / longest else 1f

        val outW = (naturalWidth * scale).roundToInt().coerceIn(16, safeMax)
        val outH = (naturalHeight * scale).roundToInt().coerceIn(16, safeMax)
        return outW to outH
    }

    /**
     * Solves the 3x3 projective homography matrix H mapping 4 source points -> 4 destination points:
     *   [x', y', w']^T = H * [x, y, 1]^T
     * Returns a 9-element DoubleArray [h0..h7, 1.0], or null if degenerate.
     */
    fun computeHomography(
        src: List<Pair<Double, Double>>,
        dst: List<Pair<Double, Double>>
    ): DoubleArray? {
        if (src.size != 4 || dst.size != 4) return null

        // Build 8x9 augmented matrix for A * h = b
        val matrix = Array(8) { DoubleArray(9) }
        for (i in 0 until 4) {
            val (x, y) = src[i]
            val (u, v) = dst[i]
            val r1 = i * 2
            val r2 = r1 + 1

            matrix[r1][0] = x
            matrix[r1][1] = y
            matrix[r1][2] = 1.0
            matrix[r1][3] = 0.0
            matrix[r1][4] = 0.0
            matrix[r1][5] = 0.0
            matrix[r1][6] = -u * x
            matrix[r1][7] = -u * y
            matrix[r1][8] = u

            matrix[r2][0] = 0.0
            matrix[r2][1] = 0.0
            matrix[r2][2] = 0.0
            matrix[r2][3] = x
            matrix[r2][4] = y
            matrix[r2][5] = 1.0
            matrix[r2][6] = -v * x
            matrix[r2][7] = -v * y
            matrix[r2][8] = v
        }

        // Gaussian elimination with partial pivoting
        for (col in 0 until 8) {
            var pivotRow = col
            var maxVal = abs(matrix[col][col])
            for (row in col + 1 until 8) {
                val candidate = abs(matrix[row][col])
                if (candidate > maxVal) {
                    maxVal = candidate
                    pivotRow = row
                }
            }
            if (maxVal < 1e-10) return null

            if (pivotRow != col) {
                val tmp = matrix[col]
                matrix[col] = matrix[pivotRow]
                matrix[pivotRow] = tmp
            }

            val pivot = matrix[col][col]
            for (j in col until 9) {
                matrix[col][j] /= pivot
            }

            for (row in 0 until 8) {
                if (row == col) continue
                val factor = matrix[row][col]
                if (abs(factor) < 1e-12) continue
                for (j in col until 9) {
                    matrix[row][j] -= factor * matrix[col][j]
                }
            }
        }

        return doubleArrayOf(
            matrix[0][8], matrix[1][8], matrix[2][8],
            matrix[3][8], matrix[4][8], matrix[5][8],
            matrix[6][8], matrix[7][8], 1.0
        )
    }

    /**
     * Applies a 3x3 homography to a 2D point.
     */
    fun projectPoint(h: DoubleArray, x: Double, y: Double): Pair<Double, Double> {
        val w = h[6] * x + h[7] * y + h[8]
        if (abs(w) < 1e-12) return 0.0 to 0.0
        val u = (h[0] * x + h[1] * y + h[2]) / w
        val v = (h[3] * x + h[4] * y + h[5]) / w
        return u to v
    }

    /**
     * Extracts and perspective-corrects the region defined by [quad] from [source].
     * Always returns a newly allocated [Bitmap] (caller owns and should recycle when done).
     */
    fun warpPerspective(
        source: Bitmap,
        quad: DocumentQuad,
        maxOutputDimension: Int = 2200
    ): Bitmap {
        require(!source.isRecycled && source.width > 0 && source.height > 0) {
            "Source bitmap is recycled or empty"
        }
        val srcW = source.width
        val srcH = source.height
        val clamped = quad.clamped()

        // Fast path for full-frame without perspective distortion
        if (clamped.isFullFrame()) {
            val scale = min(1f, maxOutputDimension.toFloat() / max(srcW, srcH).toFloat())
            val outW = max(1, (srcW * scale).roundToInt())
            val outH = max(1, (srcH * scale).roundToInt())
            val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(output)
            val matrix = Matrix().apply {
                setScale(outW.toFloat() / srcW.toFloat(), outH.toFloat() / srcH.toFloat())
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(source, matrix, paint)
            return output
        }

        val (outW, outH) = computeOutputDimensions(srcW, srcH, clamped, maxOutputDimension)

        // Inverse homography: maps destination rectangle pixel (u, v) -> source image pixel (x, y)
        val dstPoints = listOf(
            0.0 to 0.0,
            (outW - 1).toDouble() to 0.0,
            (outW - 1).toDouble() to (outH - 1).toDouble(),
            0.0 to (outH - 1).toDouble()
        )
        val srcPoints = listOf(
            (clamped.topLeft.x * (srcW - 1)).toDouble() to (clamped.topLeft.y * (srcH - 1)).toDouble(),
            (clamped.topRight.x * (srcW - 1)).toDouble() to (clamped.topRight.y * (srcH - 1)).toDouble(),
            (clamped.bottomRight.x * (srcW - 1)).toDouble() to (clamped.bottomRight.y * (srcH - 1)).toDouble(),
            (clamped.bottomLeft.x * (srcW - 1)).toDouble() to (clamped.bottomLeft.y * (srcH - 1)).toDouble()
        )

        val hInv = computeHomography(dstPoints, srcPoints)
            ?: return warpPerspective(source, DocumentQuad.FULL_FRAME, maxOutputDimension)

        val srcPixels = IntArray(srcW * srcH)
        source.getPixels(srcPixels, 0, srcW, 0, 0, srcW, srcH)
        val dstPixels = IntArray(outW * outH)

        val h0 = hInv[0]
        val h1 = hInv[1]
        val h2 = hInv[2]
        val h3 = hInv[3]
        val h4 = hInv[4]
        val h5 = hInv[5]
        val h6 = hInv[6]
        val h7 = hInv[7]
        val h8 = hInv[8]

        val maxSrcX = srcW - 1
        val maxSrcY = srcH - 1

        for (y in 0 until outH) {
            val rowOffset = y * outW
            val yd = y.toDouble()
            val numXBase = h1 * yd + h2
            val numYBase = h4 * yd + h5
            val denBase = h7 * yd + h8

            for (x in 0 until outW) {
                val xd = x.toDouble()
                val denom = h6 * xd + denBase
                if (abs(denom) < 1e-10) {
                    dstPixels[rowOffset + x] = Color.WHITE
                    continue
                }
                val sx = ((h0 * xd + numXBase) / denom).toFloat()
                val sy = ((h3 * xd + numYBase) / denom).toFloat()

                val x0 = sx.toInt().coerceIn(0, maxSrcX)
                val y0 = sy.toInt().coerceIn(0, maxSrcY)
                val x1 = min(x0 + 1, maxSrcX)
                val y1 = min(y0 + 1, maxSrcY)
                val fx = (sx - x0).coerceIn(0f, 1f)
                val fy = (sy - y0).coerceIn(0f, 1f)

                val c00 = srcPixels[y0 * srcW + x0]
                val c10 = srcPixels[y0 * srcW + x1]
                val c01 = srcPixels[y1 * srcW + x0]
                val c11 = srcPixels[y1 * srcW + x1]

                dstPixels[rowOffset + x] = bilinearColor(c00, c10, c01, c11, fx, fy)
            }
        }

        val result = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        result.setPixels(dstPixels, 0, outW, 0, 0, outW, outH)
        return result
    }

    /**
     * Rotates [source] by multiples of 90 degrees clockwise using Matrix directly on Canvas
     * without unnecessary intermediate allocations.
     */
    fun rotateBitmap(source: Bitmap, rotationDegrees: Int): Bitmap {
        require(!source.isRecycled && source.width > 0 && source.height > 0) {
            "Source bitmap is recycled or empty"
        }
        val rot = ((rotationDegrees % 360) + 360) % 360
        if (rot == 0) return source

        val swap = rot == 90 || rot == 270
        val outW = if (swap) source.height else source.width
        val outH = if (swap) source.width else source.height
        val rotated = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(rotated)
        val matrix = Matrix().apply {
            postTranslate(-source.width / 2f, -source.height / 2f)
            postRotate(rot.toFloat())
            postTranslate(outW / 2f, outH / 2f)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        return rotated
    }

    private fun bilinearColor(c00: Int, c10: Int, c01: Int, c11: Int, fx: Float, fy: Float): Int {
        val invFx = 1f - fx
        val invFy = 1f - fy
        val w00 = invFx * invFy
        val w10 = fx * invFy
        val w01 = invFx * fy
        val w11 = fx * fy

        val r = (Color.red(c00) * w00 + Color.red(c10) * w10 + Color.red(c01) * w01 + Color.red(c11) * w11).roundToInt()
        val g = (Color.green(c00) * w00 + Color.green(c10) * w10 + Color.green(c01) * w01 + Color.green(c11) * w11).roundToInt()
        val b = (Color.blue(c00) * w00 + Color.blue(c10) * w10 + Color.blue(c01) * w01 + Color.blue(c11) * w11).roundToInt()
        return Color.argb(255, r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
    }
}
