package com.example.scanner

import android.graphics.Bitmap
import android.graphics.Color
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin, 100% offline document boundary detector.
 * Operates on downsampled luminance buffers (from Bitmaps or CameraX YUV_420_888 Y-planes)
 * so real-time preview analysis stays fast and low-memory on every Android device.
 */
object DocumentEdgeDetector {

    private const val ANALYSIS_MAX_DIM = 144
    private const val MAX_ANALYSIS_PIXELS = ANALYSIS_MAX_DIM * ANALYSIS_MAX_DIM

    private val analysisLock = Any()
    private val reusableLuma = ByteArray(MAX_ANALYSIS_PIXELS)
    private val reusableBlurred = IntArray(MAX_ANALYSIS_PIXELS)
    private val reusableMag = IntArray(MAX_ANALYSIS_PIXELS)
    private val reusableEdgeX = IntArray(MAX_ANALYSIS_PIXELS)
    private val reusableEdgeY = IntArray(MAX_ANALYSIS_PIXELS)

    /**
     * Detects the dominant document quadrilateral inside a [Bitmap].
     * Returns null when no sufficiently clear rectangular/quadrilateral document is present.
     */
    fun detectDocumentQuad(bitmap: Bitmap): DocumentQuad? {
        if (bitmap.isRecycled || bitmap.width < 16 || bitmap.height < 16) return null
        val scale = min(1f, ANALYSIS_MAX_DIM.toFloat() / max(bitmap.width, bitmap.height).toFloat())
        val w = max(16, (bitmap.width * scale).roundToInt())
        val h = max(16, (bitmap.height * scale).roundToInt())

        val pixels = IntArray(w * h)
        val scaled = if (w == bitmap.width && h == bitmap.height) {
            bitmap
        } else {
            val target = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(target)
            val matrix = android.graphics.Matrix().apply {
                postScale(w.toFloat() / bitmap.width.toFloat(), h.toFloat() / bitmap.height.toFloat())
            }
            val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(bitmap, matrix, paint)
            target
        }
        try {
            scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        } finally {
            if (scaled !== bitmap && !scaled.isRecycled) scaled.recycle()
        }

        synchronized(analysisLock) {
            for (i in pixels.indices) {
                val c = pixels[i]
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                reusableLuma[i] = ((77 * r + 150 * g + 29 * b) shr 8).toByte()
            }
            return detectFromLuminanceLocked(reusableLuma, w, h)
        }
    }

    /**
     * Zero-copy CameraX YUV_420_888 Y-plane detector reading directly from [yBuffer] into the
     * bounded reusable luminance workspace without allocating a full-frame ByteArray per frame.
     */
    fun detectFromYPlane(
        yBuffer: ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int,
        rotationDegrees: Int = 0
    ): DocumentQuad? {
        val basePos = yBuffer.position()
        val limit = yBuffer.limit()
        if (width < 16 || height < 16 || rowStride < width || basePos >= limit) return null

        val rot = ((rotationDegrees % 360) + 360) % 360
        val outSrcW = if (rot == 90 || rot == 270) height else width
        val outSrcH = if (rot == 90 || rot == 270) width else height
        val scale = min(1f, ANALYSIS_MAX_DIM.toFloat() / max(outSrcW, outSrcH).toFloat())
        val dw = max(16, (outSrcW * scale).roundToInt()).coerceAtMost(ANALYSIS_MAX_DIM)
        val dh = max(16, (outSrcH * scale).roundToInt()).coerceAtMost(ANALYSIS_MAX_DIM)

        synchronized(analysisLock) {
            for (y in 0 until dh) {
                val v = (y + 0.5f) / dh
                for (x in 0 until dw) {
                    val u = (x + 0.5f) / dw
                    val (su, sv) = when (rot) {
                        90 -> v to (1f - u)
                        180 -> (1f - u) to (1f - v)
                        270 -> (1f - v) to u
                        else -> u to v
                    }
                    val sx = (su * (width - 1)).roundToInt().coerceIn(0, width - 1)
                    val sy = (sv * (height - 1)).roundToInt().coerceIn(0, height - 1)
                    val idx = basePos + sy * rowStride + sx
                    reusableLuma[y * dw + x] = if (idx in basePos until limit) yBuffer.get(idx) else 0
                }
            }
            return detectFromLuminanceLocked(reusableLuma, dw, dh)
        }
    }

    /**
     * Detects a document quadrilateral from a CameraX YUV_420_888 Y-plane ByteArray.
     * Supports arbitrary rowStride and sensor rotationDegrees (0, 90, 180, 270) so
     * returned normalized coordinates align directly with the upright viewfinder.
     */
    fun detectFromYPlane(
        yPlane: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int,
        rotationDegrees: Int = 0
    ): DocumentQuad? {
        if (width < 16 || height < 16 || rowStride < width || yPlane.isEmpty()) return null

        val rot = ((rotationDegrees % 360) + 360) % 360
        val outSrcW = if (rot == 90 || rot == 270) height else width
        val outSrcH = if (rot == 90 || rot == 270) width else height
        val scale = min(1f, ANALYSIS_MAX_DIM.toFloat() / max(outSrcW, outSrcH).toFloat())
        val dw = max(16, (outSrcW * scale).roundToInt()).coerceAtMost(ANALYSIS_MAX_DIM)
        val dh = max(16, (outSrcH * scale).roundToInt()).coerceAtMost(ANALYSIS_MAX_DIM)

        synchronized(analysisLock) {
            for (y in 0 until dh) {
                val v = (y + 0.5f) / dh
                for (x in 0 until dw) {
                    val u = (x + 0.5f) / dw
                    val (su, sv) = when (rot) {
                        90 -> v to (1f - u)
                        180 -> (1f - u) to (1f - v)
                        270 -> (1f - v) to u
                        else -> u to v
                    }
                    val sx = (su * (width - 1)).roundToInt().coerceIn(0, width - 1)
                    val sy = (sv * (height - 1)).roundToInt().coerceIn(0, height - 1)
                    val idx = sy * rowStride + sx
                    reusableLuma[y * dw + x] = if (idx in yPlane.indices) yPlane[idx] else 0
                }
            }
            return detectFromLuminanceLocked(reusableLuma, dw, dh)
        }
    }

    /**
     * Core Sobel-gradient + extreme-corner document boundary detector on a downsampled grayscale grid.
     */
    internal fun detectFromLuminance(luma: ByteArray, width: Int, height: Int): DocumentQuad? {
        if (width < 16 || height < 16 || luma.size < width * height) return null
        return synchronized(analysisLock) {
            detectFromLuminanceLocked(luma, width, height)
        }
    }

    private fun detectFromLuminanceLocked(luma: ByteArray, width: Int, height: Int): DocumentQuad? {
        val totalPixels = width * height
        if (width < 16 || height < 16 || luma.size < totalPixels || totalPixels > MAX_ANALYSIS_PIXELS) return null

        // 1. 3x3 box blur to suppress sensor noise and paper grain
        val blurred = reusableBlurred
        for (y in 0 until height) {
            val y0 = max(0, y - 1)
            val y2 = min(height - 1, y + 1)
            for (x in 0 until width) {
                val x0 = max(0, x - 1)
                val x2 = min(width - 1, x + 1)
                var sum = 0
                for (ky in y0..y2) {
                    val row = ky * width
                    for (kx in x0..x2) {
                        sum += (luma[row + kx].toInt() and 0xFF)
                    }
                }
                blurred[y * width + x] = sum / ((y2 - y0 + 1) * (x2 - x0 + 1))
            }
        }

        // 2. Sobel edge magnitude inside 2px border margin
        val mag = reusableMag
        var maxMag = 0
        var sumMag = 0L
        var count = 0
        for (y in 2 until height - 2) {
            val rowAbove = (y - 1) * width
            val rowCurr = y * width
            val rowBelow = (y + 1) * width
            for (x in 2 until width - 2) {
                val gx = -blurred[rowAbove + x - 1] + blurred[rowAbove + x + 1] -
                    2 * blurred[rowCurr + x - 1] + 2 * blurred[rowCurr + x + 1] -
                    blurred[rowBelow + x - 1] + blurred[rowBelow + x + 1]
                val gy = -blurred[rowAbove + x - 1] - 2 * blurred[rowAbove + x] - blurred[rowAbove + x + 1] +
                    blurred[rowBelow + x - 1] + 2 * blurred[rowBelow + x] + blurred[rowBelow + x + 1]
                val m = abs(gx) + abs(gy)
                mag[rowCurr + x] = m
                if (m > maxMag) maxMag = m
                sumMag += m
                count++
            }
        }

        // Reject flat / blank frames with negligible edge energy
        if (count == 0 || maxMag < 90) return null
        val meanMag = sumMag.toFloat() / count.toFloat()
        val threshold = max(65f, max(meanMag * 2.6f, maxMag * 0.24f)).roundToInt()

        // 3. Collect strong edge pixels and filter isolated noise (requires at least 1 strong neighbor)
        var edgeCount = 0
        for (y in 2 until height - 2) {
            val row = y * width
            for (x in 2 until width - 2) {
                if (mag[row + x] >= threshold) {
                    var neighbors = 0
                    if (mag[row + x - 1] >= threshold) neighbors++
                    if (mag[row + x + 1] >= threshold) neighbors++
                    if (mag[row - width + x] >= threshold) neighbors++
                    if (mag[row + width + x] >= threshold) neighbors++
                    if (neighbors >= 1) {
                        reusableEdgeX[edgeCount] = x
                        reusableEdgeY[edgeCount] = y
                        edgeCount++
                    }
                }
            }
        }

        if (edgeCount < 20) return null

        // 4. Trim outer 2% outliers via extreme diagonal projections for TL, TR, BR, BL
        var tlIdx = 0
        var trIdx = 0
        var brIdx = 0
        var blIdx = 0
        var minSum = Int.MAX_VALUE
        var maxSum = Int.MIN_VALUE
        var maxDiff = Int.MIN_VALUE
        var minDiff = Int.MAX_VALUE

        for (i in 0 until edgeCount) {
            val x = reusableEdgeX[i]
            val y = reusableEdgeY[i]
            val sum = x + y
            val diff = x - y
            if (sum < minSum) {
                minSum = sum
                tlIdx = i
            }
            if (sum > maxSum) {
                maxSum = sum
                brIdx = i
            }
            if (diff > maxDiff) {
                maxDiff = diff
                trIdx = i
            }
            if (diff < minDiff) {
                minDiff = diff
                blIdx = i
            }
        }

        val invW = 1f / (width - 1).toFloat()
        val invH = 1f / (height - 1).toFloat()

        val quad = DocumentQuad(
            topLeft = NormalizedPoint(reusableEdgeX[tlIdx] * invW, reusableEdgeY[tlIdx] * invH),
            topRight = NormalizedPoint(reusableEdgeX[trIdx] * invW, reusableEdgeY[trIdx] * invH),
            bottomRight = NormalizedPoint(reusableEdgeX[brIdx] * invW, reusableEdgeY[brIdx] * invH),
            bottomLeft = NormalizedPoint(reusableEdgeX[blIdx] * invW, reusableEdgeY[blIdx] * invH)
        ).clamped()

        // 5. Sanity validate document area and convexity
        val area = quad.area()
        if (!quad.isValidDocumentRegion(minArea = 0.12f, minEdge = 0.18f)) return null
        if (area > 0.96f) return null

        return quad
    }
}

/**
 * Tracks detected document boundary stability across consecutive camera frames
 * to trigger hands-free automatic capture without ever interfering with manual shutter capture.
 */
class AutoCaptureStabilityTracker(
    private val requiredStableFrames: Int = 8,
    private val maxCornerDelta: Float = 0.032f,
    private val minDocumentArea: Float = 0.16f,
    private val cooldownMs: Long = 2200L
) {
    private var lastQuad: DocumentQuad? = null
    private var stableFrameCount: Int = 0
    private var lastTriggerTimeMs: Long = 0L

    data class UpdateResult(
        val smoothedQuad: DocumentQuad?,
        val stabilityProgress: Float,
        val shouldAutoCapture: Boolean
    )

    fun onFrame(detectedQuad: DocumentQuad?, nowMs: Long): UpdateResult {
        if (detectedQuad == null || detectedQuad.area() < minDocumentArea || !detectedQuad.isConvex()) {
            lastQuad = null
            stableFrameCount = 0
            return UpdateResult(null, 0f, false)
        }

        val previous = lastQuad
        val smoothed = if (previous == null) {
            detectedQuad
        } else {
            // Light exponential smoothing keeps the overlay crisp without jitter
            val alpha = 0.45f
            DocumentQuad(
                topLeft = lerp(previous.topLeft, detectedQuad.topLeft, alpha),
                topRight = lerp(previous.topRight, detectedQuad.topRight, alpha),
                bottomRight = lerp(previous.bottomRight, detectedQuad.bottomRight, alpha),
                bottomLeft = lerp(previous.bottomLeft, detectedQuad.bottomLeft, alpha)
            )
        }

        if (previous != null && detectedQuad.maxCornerDelta(previous) <= maxCornerDelta) {
            stableFrameCount += 1
        } else {
            stableFrameCount = 1
        }
        lastQuad = smoothed

        val progress = (stableFrameCount.toFloat() / requiredStableFrames.toFloat()).coerceIn(0f, 1f)
        val cooldownElapsed = lastTriggerTimeMs == 0L || (nowMs - lastTriggerTimeMs) >= cooldownMs
        val shouldCapture = stableFrameCount >= requiredStableFrames && cooldownElapsed

        if (shouldCapture) {
            lastTriggerTimeMs = nowMs
            stableFrameCount = 0
        }

        return UpdateResult(
            smoothedQuad = smoothed,
            stabilityProgress = progress,
            shouldAutoCapture = shouldCapture
        )
    }

    fun reset(cooldownAnchorMs: Long = 0L) {
        lastQuad = null
        stableFrameCount = 0
        if (cooldownAnchorMs > 0L) {
            lastTriggerTimeMs = cooldownAnchorMs
        }
    }

    private fun lerp(a: NormalizedPoint, b: NormalizedPoint, t: Float): NormalizedPoint =
        NormalizedPoint(
            x = a.x + (b.x - a.x) * t,
            y = a.y + (b.y - a.y) * t
        )
}
