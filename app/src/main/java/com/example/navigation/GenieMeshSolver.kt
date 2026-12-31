package com.example.navigation

import android.graphics.Color as AndroidColor
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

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

    fun vertexCount(cols: Int = DEFAULT_COLS, rows: Int = DEFAULT_ROWS): Int =
        (cols + 1) * (rows + 1)

    fun vertexFloatCount(cols: Int = DEFAULT_COLS, rows: Int = DEFAULT_ROWS): Int =
        vertexCount(cols, rows) * 2

    fun triangleIndexCount(cols: Int = DEFAULT_COLS, rows: Int = DEFAULT_ROWS): Int =
        cols * rows * 6

    /**
     * Generates static triangle index topology for a [cols] × [rows] grid so
     * `Canvas.drawVertices` can render continuous fold shading directly over [outVerts].
     */
    fun computeTriangleIndices(
        cols: Int = DEFAULT_COLS,
        rows: Int = DEFAULT_ROWS
    ): ShortArray {
        val indices = ShortArray(triangleIndexCount(cols, rows))
        val rowStride = cols + 1
        var idx = 0
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val topLeft = (r * rowStride + c).toShort()
                val topRight = (topLeft + 1).toShort()
                val bottomLeft = ((r + 1) * rowStride + c).toShort()
                val bottomRight = (bottomLeft + 1).toShort()

                indices[idx++] = topLeft
                indices[idx++] = bottomLeft
                indices[idx++] = topRight

                indices[idx++] = topRight
                indices[idx++] = bottomLeft
                indices[idx++] = bottomRight
            }
        }
        return indices
    }

    /**
     * Computes soft atmospheric fold shading ARGB vertex colors aligned 1:1 with [verts].
     *
     * Edges curving inward through the pinch funnel receive subtle translucent concavity depth,
     * while the center ridge receives a restrained lifted specular sheen—fading smoothly to
     * zero alpha whenever the surface lies flat (`rawProgress == 0f` on exit or `1f` on enter).
     */
    fun computeFoldShadingColors(
        verts: FloatArray,
        viewportWidth: Float,
        rawProgress: Float,
        direction: GenieDirection,
        isDarkTheme: Boolean,
        overallAlpha: Float = 1f,
        cols: Int = DEFAULT_COLS,
        rows: Int = DEFAULT_ROWS,
        outColors: IntArray = IntArray(vertexCount(cols, rows))
    ): IntArray {
        val safeW = viewportWidth.coerceAtLeast(1f)
        val requiredVerts = vertexCount(cols, rows)
        require(verts.size >= requiredVerts * 2) {
            "Expected vertex buffer size >= ${requiredVerts * 2}, got ${verts.size}"
        }
        require(outColors.size >= requiredVerts) {
            "Expected color buffer size >= $requiredVerts, got ${outColors.size}"
        }

        val p = rawProgress.coerceIn(0f, 1f)
        // Fade shading smoothly in as deformation builds and vanish when flat
        val envelope = when (direction) {
            GenieDirection.SUCTION_TO_BACK_BUTTON -> sin(PI.toFloat() * p.pow(0.75f)).coerceIn(0f, 1f)
            GenieDirection.EMERGE_FROM_CARD -> sin(PI.toFloat() * p.pow(0.85f)).coerceIn(0f, 1f)
        } * overallAlpha.coerceIn(0f, 1f)

        if (envelope <= 0.005f) {
            outColors.fill(AndroidColor.TRANSPARENT, 0, requiredVerts)
            return outColors
        }

        val maxEdgeShadowAlpha = if (isDarkTheme) 0.22f else 0.16f
        val maxThroatShadowAlpha = if (isDarkTheme) 0.11f else 0.08f
        val maxHighlightAlpha = if (isDarkTheme) 0.08f else 0.06f
        val strideFloats = (cols + 1) * 2
        var colorIdx = 0

        for (r in 0..rows) {
            val rowOffset = r * strideFloats
            val rowLeftX = verts[rowOffset]
            val rowRightX = verts[rowOffset + cols * 2]
            val rowWidth = (rowRightX - rowLeftX).coerceAtLeast(0f)
            val pinchAmount = (1f - (rowWidth / safeW)).coerceIn(0f, 1f)

            // Peak fold shadow along pinched funnel sides and tightening throat
            val sideDepthStrength = (0.28f + 0.72f * pinchAmount) * envelope
            val throatAmbient = (pinchAmount * pinchAmount) * maxThroatShadowAlpha * envelope

            for (c in 0..cols) {
                val uCol = c.toFloat() / cols.toFloat()
                val edgeDist = abs(uCol * 2f - 1f) // 0 at spine, 1 at left/right rims
                val rimFactor = edgeDist * edgeDist * edgeDist
                val spineFactor = (1f - edgeDist * edgeDist).coerceIn(0f, 1f) * (1f - pinchAmount * 0.65f)

                val darkAlpha = (rimFactor * maxEdgeShadowAlpha * sideDepthStrength + throatAmbient)
                    .coerceIn(0f, 0.34f)
                val lightAlpha = (spineFactor * maxHighlightAlpha * envelope)
                    .coerceIn(0f, 0.14f)

                outColors[colorIdx++] = if (darkAlpha >= lightAlpha) {
                    val a = (darkAlpha * 255f).toInt().coerceIn(0, 255)
                    if (isDarkTheme) {
                        AndroidColor.argb(a, 6, 6, 10)
                    } else {
                        AndroidColor.argb(a, 18, 18, 24)
                    }
                } else {
                    val a = (lightAlpha * 255f).toInt().coerceIn(0, 255)
                    AndroidColor.argb(a, 255, 255, 255)
                }
            }
        }
        return outColors
    }

    /**
     * Computes matched outer envelope corner radius in pixels so deformed silhouettes transition
     * cleanly between `16dp` rounded launcher cards, crisp full-screen edges, and the circular
     * back-button nozzle.
     */
    fun computeEnvelopeCornerRadiusPx(
        direction: GenieDirection,
        rawProgress: Float,
        anchorRect: GenieRect,
        cardCornerRadiusPx: Float
    ): Float {
        val p = rawProgress.coerceIn(0f, 1f)
        val nozzleRadius = (minOf(anchorRect.width, anchorRect.height) * 0.5f).coerceAtLeast(cardCornerRadiusPx)
        return when (direction) {
            GenieDirection.SUCTION_TO_BACK_BUTTON -> {
                val t = ((p - 0.05f) / 0.55f).coerceIn(0f, 1f)
                val smooth = t * t * (3f - 2f * t)
                lerp(0f, nozzleRadius, smooth)
            }
            GenieDirection.EMERGE_FROM_CARD -> {
                val relax = ((p - 0.15f) / 0.85f).coerceIn(0f, 1f)
                val smooth = 1f - (1f - relax) * (1f - relax)
                lerp(cardCornerRadiusPx, 0f, smooth)
            }
        }
    }

    /**
     * Smoothly tightens the upper circular nozzle throat aperture during Forward Genie exit
     * (`0f` = full viewport top unobstructed; `1f` = locked to the circular Back button dome).
     */
    fun computeNozzleThroatBlend(rawProgress: Float): Float {
        val p = rawProgress.coerceIn(0f, 1f)
        val normalized = ((p - 0.14f) / 0.36f).coerceIn(0f, 1f)
        return normalized * normalized * (3f - 2f * normalized)
    }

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

        val nozzleX = nozzleRect.centerX.coerceIn(0f, safeW)
        val nozzleY = nozzleRect.centerY.coerceIn(0f, safeH)
        val nozzleHalfW = ((nozzleRect.width * 0.40f).coerceAtLeast(12f)).coerceAtMost(safeW * 0.25f)
        val nozzleLeft = (nozzleX - nozzleHalfW).coerceIn(0f, (safeW - nozzleHalfW * 2f).coerceAtLeast(0f))
        val nozzleRight = (nozzleLeft + nozzleHalfW * 2f).coerceAtMost(safeW)
        val maxLateralSpan = maxOf(nozzleX, safeW - nozzleX).coerceAtLeast(1f)
        val bowStrength = 0.18f * sin(PI.toFloat() * p) * (0.14f + 0.86f * slideT)

        val bodySpanDown = (safeH - nozzleY).coerceAtLeast(1f)
        val bodySpanUp = nozzleY.coerceAtLeast(1f)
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
                val colX = lerp(leftX, rightX, uCol)
                // Nozzle-side lead/lag: columns horizontally aligned with the nozzle advance slightly ahead
                val lateralNorm = (abs(colX - nozzleX) / maxLateralSpan).coerceIn(0f, 1f)
                val alignment = (1f - lateralNorm).pow(1.35f)
                val yBowed = if (yMoved <= nozzleY) {
                    val distUp = nozzleY - yMoved
                    val uUp = (distUp / bodySpanUp).coerceIn(0f, 1f)
                    val pull = (bowStrength * alignment * (1f - 0.35f * uUp)).coerceIn(0f, 0.22f)
                    nozzleY - distUp * (1f - pull)
                } else {
                    val distDown = yMoved - nozzleY
                    val pull = (bowStrength * alignment * (1f - 0.35f * u)).coerceIn(0f, 0.22f)
                    nozzleY + distDown * (1f - pull)
                }
                outVerts[outIdx++] = colX
                outVerts[outIdx++] = yBowed.coerceIn(0f, safeH)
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

        val anchorX = originCardRect.centerX.coerceIn(0f, safeW)
        val anchorY = originCardRect.centerY.coerceIn(1f, (safeH - 1f).coerceAtLeast(1f))
        val cardHalfW = ((originCardRect.width * 0.45f).coerceAtLeast(16f)).coerceAtMost(safeW * 0.48f)
        val cardLeft = (anchorX - cardHalfW).coerceIn(0f, (safeW - cardHalfW * 2f).coerceAtLeast(0f))
        val cardRight = (cardLeft + cardHalfW * 2f).coerceAtMost(safeW)
        val maxLateralSpan = maxOf(anchorX, safeW - anchorX).coerceAtLeast(1f)
        val bowStrength = 0.16f * sin(PI.toFloat() * p) * (0.25f + 0.75f * (1f - uncurledT))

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
                val colX = lerp(leftX, rightX, uCol)
                // Columns directly over/under the card nozzle lead outward while far lateral wings lag slightly
                val wingDistanceNorm = (abs(colX - anchorX) / maxLateralSpan).coerceIn(0f, 1f)
                val wingLag = wingDistanceNorm.pow(1.25f)
                val lagPull = (bowStrength * wingLag * (1f - 0.35f * u)).coerceIn(0f, 0.20f)
                val yBowed = if (yMoved < anchorY) {
                    anchorY - (anchorY - yMoved) * (1f - lagPull)
                } else {
                    anchorY + (yMoved - anchorY) * (1f - lagPull)
                }
                outVerts[outIdx++] = colX
                outVerts[outIdx++] = yBowed.coerceIn(0f, safeH)
            }
        }
        return outVerts
    }

    private fun lerp(start: Float, stop: Float, fraction: Float): Float =
        start + (stop - start) * fraction
}
