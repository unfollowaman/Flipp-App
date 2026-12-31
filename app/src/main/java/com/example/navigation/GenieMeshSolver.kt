package com.example.navigation

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow

/**
 * Axis-aligned rectangle in root window pixel coordinates used as the suction nozzle
 * (on top-left Back exit) or emergence bottle (on Home/Tools card launch).
 */
@Immutable
data class GenieRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f

    companion object {
        fun fromComposeRect(rect: Rect): GenieRect = GenieRect(
            left = rect.left,
            top = rect.top,
            right = rect.right,
            bottom = rect.bottom
        )
    }
}

enum class GenieDirection {
    SUCTION_TO_BACK_BUTTON,
    EMERGE_FROM_CARD
}

/**
 * Pure two-stage macOS Genie curved-mesh physics solver.
 *
 * Computes vertex coordinates for a [cols] × [rows] subdivided mesh rendered via
 * `Canvas.drawBitmapMesh`, preserving continuous interior texture warping with zero
 * rectangular clipping and zero per-frame allocations when supplied a reusable buffer.
 */
object GenieMeshSolver {
    const val DEFAULT_COLS: Int = 24
    const val DEFAULT_ROWS: Int = 40

    fun vertexFloatCount(cols: Int = DEFAULT_COLS, rows: Int = DEFAULT_ROWS): Int =
        (cols + 1) * (rows + 1) * 2

    /**
     * Stage 1 — Funnel Formation (Pinching): rapidly pinches the trailing edge into the nozzle
     * while forming symmetrical S-curves along the left/right edges (`0.00 -> 0.36` of timeline).
     */
    fun exitPinchFraction(rawProgress: Float): Float {
        val p = rawProgress.coerceIn(0f, 1f)
        val normalized = (p / 0.36f).coerceIn(0f, 1f)
        val inv = 1f - normalized
        return 1f - inv * inv * inv
    }

    /**
     * Stage 2 — Progressive Suction & Slide: overlaps gently as the funnel forms (`0.14 -> 1.00`)
     * and accelerates vertically into the nozzle with vacuum momentum.
     */
    fun exitSlideFraction(rawProgress: Float): Float {
        val p = rawProgress.coerceIn(0f, 1f)
        val normalized = ((p - 0.14f) / 0.86f).coerceIn(0f, 1f)
        return normalized * normalized * (0.40f + 0.60f * normalized)
    }

    /**
     * Reverse Genie vertical emergence (`0.00 -> 0.84` of timeline): shoots rapidly out of the
     * card bottle and decelerates smoothly toward the full viewport edges.
     */
    fun enterVerticalExpandFraction(rawProgress: Float): Float {
        val p = rawProgress.coerceIn(0f, 1f)
        val normalized = (p / 0.84f).coerceIn(0f, 1f)
        val inv = 1f - normalized
        return 1f - inv * inv * inv
    }

    /**
     * Reverse Genie width uncurling (`0.16 -> 1.00` of timeline): uncurls the S-curve waist
     * smoothly outward, settling into a crisp flat rectangle with ease-out deceleration.
     */
    fun enterWidthUncurlFraction(rawProgress: Float): Float {
        val p = rawProgress.coerceIn(0f, 1f)
        val normalized = ((p - 0.16f) / 0.84f).coerceIn(0f, 1f)
        val inv = 1f - normalized
        return 1f - inv * inv * inv
    }

    /**
     * Populates [outVerts] with interleaved `(x, y)` coordinates for forward suction into a
     * compact destination nozzle (typically the top-left Back button).
     */
    fun computeSuctionMesh(
        viewportWidth: Float,
        viewportHeight: Float,
        nozzleRect: GenieRect,
        rawProgress: Float,
        cols: Int = DEFAULT_COLS,
        rows: Int = DEFAULT_ROWS,
        outVerts: FloatArray = FloatArray(vertexFloatCount(cols, rows))
    ): FloatArray {
        val safeW = viewportWidth.coerceAtLeast(1f)
        val safeH = viewportHeight.coerceAtLeast(1f)
        val required = vertexFloatCount(cols, rows)
        require(outVerts.size >= required) {
            "Expected vertex buffer size >= $required, got ${outVerts.size}"
        }

        val p = rawProgress.coerceIn(0f, 1f)
        val pinchT = exitPinchFraction(p)
        val slideT = exitSlideFraction(p)
        val topCollapseRaw = ((p - 0.08f) / 0.42f).coerceIn(0f, 1f)
        val topCollapseT = topCollapseRaw * topCollapseRaw * (3f - 2f * topCollapseRaw)

        val nozzleY = nozzleRect.centerY.coerceIn(0f, safeH)
        val nozzleHalfW = ((nozzleRect.width * 0.40f).coerceAtLeast(12f)).coerceAtMost(safeW * 0.25f)
        val nozzleLeft = (nozzleRect.centerX - nozzleHalfW).coerceIn(0f, (safeW - nozzleHalfW * 2f).coerceAtLeast(0f))
        val nozzleRight = (nozzleLeft + nozzleHalfW * 2f).coerceAtMost(safeW)

        val bodySpanDown = (safeH - nozzleY).coerceAtLeast(1f)
        var outIdx = 0

        for (r in 0..rows) {
            val v = r.toFloat() / rows.toFloat()
            val yOrig = v * safeH
            val yMoved = if (yOrig <= nozzleY) {
                lerp(yOrig, nozzleY, topCollapseT)
            } else {
                (yOrig - slideT * (safeH - nozzleY)).coerceAtLeast(nozzleY)
            }

            val u = if (yMoved <= nozzleY) {
                0f
            } else {
                ((yMoved - nozzleY) / bodySpanDown).coerceIn(0f, 1f)
            }
            val sCurve = if (u <= 0f) {
                0f
            } else {
                (0.5f - 0.5f * cos(PI.toFloat() * u.pow(1.15f))).coerceIn(0f, 1f)
            }

            val pinchFactor = (1f - sCurve) * pinchT
            val leftX = lerp(0f, nozzleLeft, pinchFactor)
            val rightX = lerp(safeW, nozzleRight, pinchFactor)

            for (c in 0..cols) {
                val uCol = c.toFloat() / cols.toFloat()
                outVerts[outIdx++] = lerp(leftX, rightX, uCol)
                outVerts[outIdx++] = yMoved
            }
        }
        return outVerts
    }

    /**
     * Populates [outVerts] with interleaved `(x, y)` coordinates for Reverse Genie emergence
     * out of [originCardRect], settling smoothly at full screen bounds as [rawProgress] reaches `1f`.
     */
    fun computeReverseEmergenceMesh(
        viewportWidth: Float,
        viewportHeight: Float,
        originCardRect: GenieRect,
        rawProgress: Float,
        cols: Int = DEFAULT_COLS,
        rows: Int = DEFAULT_ROWS,
        outVerts: FloatArray = FloatArray(vertexFloatCount(cols, rows))
    ): FloatArray {
        val safeW = viewportWidth.coerceAtLeast(1f)
        val safeH = viewportHeight.coerceAtLeast(1f)
        val required = vertexFloatCount(cols, rows)
        require(outVerts.size >= required) {
            "Expected vertex buffer size >= $required, got ${outVerts.size}"
        }

        val p = rawProgress.coerceIn(0f, 1f)
        val expandT = enterVerticalExpandFraction(p)
        val slideBackT = 1f - expandT
        val uncurledT = enterWidthUncurlFraction(p)
        val pinchFactorBase = 1f - uncurledT

        val leadNorm = (p / 0.45f).coerceIn(0f, 1f)
        val leadFlare = 1f - (1f - leadNorm) * (1f - leadNorm)

        val anchorY = originCardRect.centerY.coerceIn(1f, (safeH - 1f).coerceAtLeast(1f))
        val cardHalfW = ((originCardRect.width * 0.45f).coerceAtLeast(16f)).coerceAtMost(safeW * 0.48f)
        val cardLeft = (originCardRect.centerX - cardHalfW).coerceIn(0f, (safeW - cardHalfW * 2f).coerceAtLeast(0f))
        val cardRight = (cardLeft + cardHalfW * 2f).coerceAtMost(safeW)

        val outerLeft = lerp(cardLeft, 0f, leadFlare)
        val outerRight = lerp(cardRight, safeW, leadFlare)

        val spanAbove = anchorY.coerceAtLeast(1f)
        val spanBelow = (safeH - anchorY).coerceAtLeast(1f)
        var outIdx = 0

        for (r in 0..rows) {
            val v = r.toFloat() / rows.toFloat()
            val yOrig = v * safeH
            val yMoved = if (yOrig < anchorY) {
                (yOrig + slideBackT * anchorY).coerceAtMost(anchorY)
            } else {
                (yOrig - slideBackT * (safeH - anchorY)).coerceAtLeast(anchorY)
            }

            val u = if (yMoved < anchorY) {
                ((anchorY - yMoved) / spanAbove).coerceIn(0f, 1f)
            } else {
                ((yMoved - anchorY) / spanBelow).coerceIn(0f, 1f)
            }
            val sCurve = if (u <= 0f) {
                0f
            } else {
                (0.5f - 0.5f * cos(PI.toFloat() * u.pow(1.10f))).coerceIn(0f, 1f)
            }

            val rowPinch = (1f - sCurve) * pinchFactorBase
            val leftX = lerp(outerLeft, cardLeft, rowPinch)
            val rightX = lerp(outerRight, cardRight, rowPinch)

            for (c in 0..cols) {
                val uCol = c.toFloat() / cols.toFloat()
                outVerts[outIdx++] = lerp(leftX, rightX, uCol)
                outVerts[outIdx++] = yMoved
            }
        }
        return outVerts
    }

    private fun lerp(start: Float, stop: Float, fraction: Float): Float =
        start + (stop - start) * fraction
}
