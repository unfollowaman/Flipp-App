package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippMotion
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.rememberPrefersReducedMotion
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Snapshot of the fluid navigation pill's physical edge coordinates and velocities.
 */
internal data class FluidPillFrame(
    val leftPx: Float,
    val rightPx: Float,
    val leftVelocityPx: Float,
    val rightVelocityPx: Float,
    val topPx: Float,
    val bottomPx: Float,
    val restWidthPx: Float,
    val isSettled: Boolean
)

/**
 * Pure second-order damped spring-damper & fluid capsule geometry engine for the bottom
 * navigation active pill.
 *
 * Uses asymmetric leading/trailing spring frequencies (`omegaLead > omegaTrail`) with
 * near-critical damping (`zeta ~ 0.98`) so:
 * - Leaving a tab stretches the leading edge ahead while the trailing side compresses inward.
 * - Arriving at the destination expands the leading head back to full dimensions while the
 *   trailing edge smoothly catches up and releases compression with zero cartoon bounce.
 * - Rapid mid-flight target switches retain current positions and velocities seamlessly (C1 continuity).
 */
@Stable
internal class FluidNavPillSimulator(
    var omegaLead: Float = 23.5f,
    var zetaLead: Float = 0.99f,
    var omegaTrail: Float = 14.8f,
    var zetaTrail: Float = 0.97f
) {
    var leftPx by mutableFloatStateOf(0f)
        private set
    var rightPx by mutableFloatStateOf(0f)
        private set
    var leftVel by mutableFloatStateOf(0f)
        private set
    var rightVel by mutableFloatStateOf(0f)
        private set

    var topPx by mutableFloatStateOf(0f)
        private set
    var bottomPx by mutableFloatStateOf(0f)
        private set
    var restWidthPx by mutableFloatStateOf(0f)
        private set

    var targetLeftPx by mutableFloatStateOf(0f)
        private set
    var targetRightPx by mutableFloatStateOf(0f)
        private set

    var initialized by mutableStateOf(false)
        private set

    /** Tracks travel direction (+1 moving right, -1 moving left, 0 at rest). */
    private var travelDir: Int = 0

    fun snapTo(bounds: Rect) {
        leftPx = bounds.left
        rightPx = bounds.right
        leftVel = 0f
        rightVel = 0f
        topPx = bounds.top
        bottomPx = bounds.bottom
        restWidthPx = bounds.width.coerceAtLeast(1f)
        targetLeftPx = bounds.left
        targetRightPx = bounds.right
        travelDir = 0
        initialized = true
    }

    fun setTarget(bounds: Rect, immediate: Boolean = false) {
        if (!initialized || immediate || bounds.width <= 1f) {
            snapTo(bounds)
            return
        }
        topPx = bounds.top
        bottomPx = bounds.bottom
        restWidthPx = bounds.width.coerceAtLeast(1f)

        val currentCenter = (leftPx + rightPx) * 0.5f
        val nextCenter = (bounds.left + bounds.right) * 0.5f
        if (abs(nextCenter - currentCenter) > 0.5f) {
            travelDir = if (nextCenter > currentCenter) 1 else -1
        }

        targetLeftPx = bounds.left
        targetRightPx = bounds.right
    }

    fun isSettled(
        posEpsPx: Float = 0.25f,
        velEpsPx: Float = 2.0f
    ): Boolean {
        if (!initialized) return true
        return abs(leftPx - targetLeftPx) <= posEpsPx &&
            abs(rightPx - targetRightPx) <= posEpsPx &&
            abs(leftVel) <= velEpsPx &&
            abs(rightVel) <= velEpsPx
    }

    /**
     * Advances the coupled edge physics by [dtSeconds] using fixed 240Hz sub-steps for
     * frame-rate independence across 60Hz, 90Hz, and 120Hz displays.
     * Returns true if still in motion, false if settled at target.
     */
    fun step(dtSeconds: Float): Boolean {
        if (!initialized) return false
        val clampedDt = dtSeconds.coerceIn(0f, 0.05f)
        if (clampedDt <= 0f) return !isSettled()

        val currentCenter = (leftPx + rightPx) * 0.5f
        val targetCenter = (targetLeftPx + targetRightPx) * 0.5f
        val dir = when {
            abs(targetCenter - currentCenter) > 0.5f -> if (targetCenter > currentCenter) 1 else -1
            travelDir != 0 -> travelDir
            else -> 1
        }
        travelDir = dir

        val leftIsLead = dir < 0
        val omegaL = if (leftIsLead) omegaLead else omegaTrail
        val zetaL = if (leftIsLead) zetaLead else zetaTrail
        val omegaR = if (leftIsLead) omegaTrail else omegaLead
        val zetaR = if (leftIsLead) zetaTrail else zetaLead

        val kL = omegaL * omegaL
        val cL = 2f * zetaL * omegaL
        val kR = omegaR * omegaR
        val cR = 2f * zetaR * omegaR

        val targetWidth = (targetRightPx - targetLeftPx).coerceAtLeast(1f)
        val effectiveRestWidth = min(restWidthPx, targetWidth).coerceAtLeast(1f)
        val minWidth = min(
            effectiveRestWidth * 0.85f,
            max((bottomPx - topPx) * 1.04f, effectiveRestWidth * 0.52f)
        )

        val fixedStep = 1f / 240f
        var remaining = clampedDt
        var xL = leftPx
        var vL = leftVel
        var xR = rightPx
        var vR = rightVel

        while (remaining > 0f) {
            val h = min(remaining, fixedStep)
            val aL = kL * (targetLeftPx - xL) - cL * vL
            val aR = kR * (targetRightPx - xR) - cR * vR
            vL += aL * h
            vR += aR * h
            xL += vL * h
            xR += vR * h

            // Prevent core collapse / edge crossing under rapid opposite-direction reversals
            if (xR - xL < minWidth) {
                val mid = (xL + xR) * 0.5f
                xL = mid - minWidth * 0.5f
                xR = mid + minWidth * 0.5f
                val avgVel = (vL + vR) * 0.5f
                if (vL > vR) {
                    vL = avgVel
                    vR = avgVel
                }
            }
            remaining -= h
        }

        leftPx = xL
        leftVel = vL
        rightPx = xR
        rightVel = vR

        if (isSettled()) {
            leftPx = targetLeftPx
            rightPx = targetRightPx
            leftVel = 0f
            rightVel = 0f
            travelDir = 0
            return false
        }
        return true
    }

    fun snapshot(): FluidPillFrame = FluidPillFrame(
        leftPx = leftPx,
        rightPx = rightPx,
        leftVelocityPx = leftVel,
        rightVelocityPx = rightVel,
        topPx = topPx,
        bottomPx = bottomPx,
        restWidthPx = restWidthPx,
        isSettled = isSettled()
    )
}

/**
 * Geometric silhouette parameters derived purely from live physical state for drawing
 * the deformed fluid pill on Canvas.
 */
internal data class FluidPillGeometry(
    val leftPx: Float,
    val rightPx: Float,
    val centerY: Float,
    val leftRadiusPx: Float,
    val rightRadiusPx: Float,
    val waistPinchPx: Float
)

internal object FluidPillShapeSolver {
    // Circular quadrant cubic Bezier magic constant (4/3 * tan(pi/8))
    private const val KAPPA = 0.55228475f

    fun solveGeometry(
        frame: FluidPillFrame,
        velocityReferencePx: Float
    ): FluidPillGeometry {
        val restHeight = (frame.bottomPx - frame.topPx).coerceAtLeast(2f)
        val restRadius = restHeight * 0.5f
        val centerY = (frame.topPx + frame.bottomPx) * 0.5f
        val currentWidth = (frame.rightPx - frame.leftPx).coerceAtLeast(restHeight)

        if (frame.isSettled) {
            return FluidPillGeometry(
                leftPx = frame.leftPx,
                rightPx = frame.rightPx,
                centerY = centerY,
                leftRadiusPx = restRadius,
                rightRadiusPx = restRadius,
                waistPinchPx = 0f
            )
        }

        val refVel = velocityReferencePx.coerceAtLeast(200f)
        val centerVel = (frame.leftVelocityPx + frame.rightVelocityPx) * 0.5f
        val normVel = tanh((centerVel / refVel).toDouble()).toFloat() // in [-1, 1]
        val speedMag = abs(normVel)

        // Volume-conserving cross-section thinning during horizontal elongation
        val widthRatio = (currentWidth / frame.restWidthPx.coerceAtLeast(1f)).coerceIn(0.6f, 2.5f)
        val stretchExcess = (widthRatio - 1f).coerceIn(0f, 1.3f)
        val volumeScale = (1f / sqrt(1f + stretchExcess * 0.52f)).coerceIn(0.83f, 1.0f)

        val movingRight = when {
            abs(centerVel) > 4f -> centerVel > 0f
            else -> abs(frame.leftVelocityPx) >= abs(frame.rightVelocityPx)
        }

        val leftMotion = abs(tanh((frame.leftVelocityPx / refVel).toDouble()).toFloat())
        val rightMotion = abs(tanh((frame.rightVelocityPx / refVel).toDouble()).toFloat())

        // Trailing edge compresses inward vertically while moving & stretched,
        // then releases compression as it catches up and stretch resolves.
        val trailVelMag = if (movingRight) leftMotion else rightMotion
        val leadVelMag = if (movingRight) rightMotion else leftMotion

        val trailingSqueeze = (stretchExcess * 0.14f + trailVelMag * 0.10f + speedMag * 0.04f)
            .coerceIn(0f, 0.22f)
        // Leading edge stays fuller and recovers immediately as lead velocity drops at destination
        val leadingScale = (volumeScale + (1f - volumeScale) * (1f - leadVelMag) * 0.55f)
            .coerceIn(0.86f, 1.0f)
        val trailingScale = (volumeScale * (1f - trailingSqueeze)).coerceIn(0.75f, 1.0f)

        val leftScale = if (movingRight) trailingScale else leadingScale
        val rightScale = if (movingRight) leadingScale else trailingScale

        val leftRadius = (restRadius * leftScale).coerceIn(restRadius * 0.72f, restRadius)
        val rightRadius = (restRadius * rightScale).coerceIn(restRadius * 0.72f, restRadius)

        // Subtle fluid waist pinch along the stretched middle body
        val waistPinch = restRadius * 0.075f * stretchExcess

        return FluidPillGeometry(
            leftPx = frame.leftPx,
            rightPx = frame.rightPx,
            centerY = centerY,
            leftRadiusPx = leftRadius,
            rightRadiusPx = rightRadius,
            waistPinchPx = waistPinch
        )
    }

    /**
     * Populates [outPath] with a G1-continuous closed fluid capsule matching [geom].
     */
    fun buildFluidPath(geom: FluidPillGeometry, outPath: Path) {
        outPath.reset()

        val xL = geom.leftPx
        val xR = geom.rightPx
        val cy = geom.centerY
        val maxEndCapSum = (xR - xL) * 0.48f
        val rL = min(geom.leftRadiusPx, maxEndCapSum).coerceAtLeast(1f)
        val rR = min(geom.rightRadiusPx, maxEndCapSum).coerceAtLeast(1f)

        val cxL = xL + rL
        val cxR = xR - rR
        val span = (cxR - cxL).coerceAtLeast(0f)

        val topL = cy - rL
        val botL = cy + rL
        val topR = cy - rR
        val botR = cy + rR

        val kL = rL * KAPPA
        val kR = rR * KAPPA

        // Start at leftmost apex (xL, cy)
        outPath.moveTo(xL, cy)

        // Left-top quadrant to (cxL, topL) with horizontal exit tangent
        outPath.cubicTo(
            xL, cy - kL,
            cxL - kL, topL,
            cxL, topL
        )

        // Top fluid contour from left cap to right cap
        if (span > 0.5f) {
            if (geom.waistPinchPx > 0.25f) {
                val midX = (cxL + cxR) * 0.5f
                val midTopY = cy - (rL + rR) * 0.5f + geom.waistPinchPx
                val halfSpan = span * 0.5f
                outPath.cubicTo(
                    cxL + halfSpan * 0.52f, topL,
                    midX - halfSpan * 0.48f, midTopY,
                    midX, midTopY
                )
                outPath.cubicTo(
                    midX + halfSpan * 0.48f, midTopY,
                    cxR - halfSpan * 0.52f, topR,
                    cxR, topR
                )
            } else {
                outPath.cubicTo(
                    cxL + span * 0.45f, topL,
                    cxR - span * 0.45f, topR,
                    cxR, topR
                )
            }
        } else {
            outPath.lineTo(cxR, topR)
        }

        // Right-top quadrant to rightmost apex (xR, cy)
        outPath.cubicTo(
            cxR + kR, topR,
            xR, cy - kR,
            xR, cy
        )

        // Right-bottom quadrant to (cxR, botR)
        outPath.cubicTo(
            xR, cy + kR,
            cxR + kR, botR,
            cxR, botR
        )

        // Bottom fluid contour from right cap back to left cap
        if (span > 0.5f) {
            if (geom.waistPinchPx > 0.25f) {
                val midX = (cxL + cxR) * 0.5f
                val midBotY = cy + (rL + rR) * 0.5f - geom.waistPinchPx
                val halfSpan = span * 0.5f
                outPath.cubicTo(
                    cxR - halfSpan * 0.52f, botR,
                    midX + halfSpan * 0.48f, midBotY,
                    midX, midBotY
                )
                outPath.cubicTo(
                    midX - halfSpan * 0.48f, midBotY,
                    cxL + halfSpan * 0.52f, botL,
                    cxL, botL
                )
            } else {
                outPath.cubicTo(
                    cxR - span * 0.45f, botR,
                    cxL + span * 0.45f, botL,
                    cxL, botL
                )
            }
        } else {
            outPath.lineTo(cxL, botL)
        }

        // Left-bottom quadrant closing back to (xL, cy)
        outPath.cubicTo(
            cxL - kL, botL,
            xL, cy + kL,
            xL, cy
        )

        outPath.close()
    }
}

@Composable
internal fun rememberFluidNavPillState(
    selectedIndex: Int,
    targetRect: Rect?,
    reducedMotion: Boolean
): FluidNavPillSimulator {
    val simulator = remember { FluidNavPillSimulator() }
    var simulationEpoch by remember { mutableIntStateOf(0) }
    var lastTargetIndex by remember { mutableIntStateOf(selectedIndex) }

    LaunchedEffect(selectedIndex, targetRect, reducedMotion) {
        if (targetRect == null || targetRect.width <= 1f || targetRect.height <= 1f) {
            return@LaunchedEffect
        }
        val wasInitialized = simulator.initialized
        val tabChanged = selectedIndex != lastTargetIndex
        lastTargetIndex = selectedIndex

        // Snap immediately on first layout, reduced-motion mode, or non-tab relayouts when already settled
        val shouldSnap = !wasInitialized || reducedMotion || (!tabChanged && simulator.isSettled())
        simulator.setTarget(targetRect, immediate = shouldSnap)
        if (shouldSnap || simulator.isSettled()) {
            return@LaunchedEffect
        }
        val myEpoch = ++simulationEpoch
        var lastNanos = 0L
        while (myEpoch == simulationEpoch) {
            val keepRunning = withFrameNanos { frameNanos ->
                if (lastNanos == 0L) {
                    lastNanos = frameNanos
                    true
                } else {
                    val dt = (frameNanos - lastNanos) / 1_000_000_000f
                    lastNanos = frameNanos
                    simulator.step(dt)
                }
            }
            if (!keepRunning) break
        }
    }

    return simulator
}

internal fun DrawScope.drawFluidNavPill(
    simulator: FluidNavPillSimulator,
    fillColor: Color,
    borderColor: Color,
    shadowColor: Color,
    borderWidthPx: Float,
    shadowOffsetPx: Float,
    pressShiftPx: Float,
    velocityReferencePx: Float,
    reusablePath: Path
) {
    if (!simulator.initialized) return
    val frame = simulator.snapshot()
    val rawGeom = FluidPillShapeSolver.solveGeometry(frame, velocityReferencePx)

    // Inset by half the border stroke so the outer border edge aligns flush with the pill slot,
    // matching CandyShadowSurface's Modifier.border() geometry down to the sub-pixel.
    val halfBorder = borderWidthPx * 0.5f
    val residualShadow = if (shadowOffsetPx > 0f) {
        (shadowOffsetPx - pressShiftPx).coerceAtLeast(min(1f, shadowOffsetPx))
    } else {
        0f
    }
    val adjustedGeom = rawGeom.copy(
        leftPx = rawGeom.leftPx + halfBorder + pressShiftPx,
        rightPx = rawGeom.rightPx - halfBorder + pressShiftPx,
        centerY = rawGeom.centerY + pressShiftPx,
        leftRadiusPx = (rawGeom.leftRadiusPx - halfBorder).coerceAtLeast(1f),
        rightRadiusPx = (rawGeom.rightRadiusPx - halfBorder).coerceAtLeast(1f)
    )

    FluidPillShapeSolver.buildFluidPath(adjustedGeom, reusablePath)

    // 1. Neo-Brutalist hard-offset solid shadow matching the exact outer silhouette
    if (residualShadow > 0f) {
        translate(left = residualShadow, top = residualShadow) {
            drawPath(
                path = reusablePath,
                color = shadowColor,
                style = Fill
            )
            drawPath(
                path = reusablePath,
                color = shadowColor,
                style = Stroke(
                    width = borderWidthPx,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }

    // 2. Signature Candy Yellow fill
    drawPath(
        path = reusablePath,
        color = fillColor,
        style = Fill
    )

    // 3. Crisp 2dp #111111 border stroke
    drawPath(
        path = reusablePath,
        color = borderColor,
        style = Stroke(
            width = borderWidthPx,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    )
}

/**
 * Descriptor for a single pill inside [CandyFluidChipRow].
 */
data class CandyFluidChipItem(
    val label: String,
    val selectedColor: Color? = null,
    val selectedContentColor: Color? = null,
    val testTag: String? = null
)

/**
 * Computes auto-scroll target offset in pixels so [chipLeft..chipRight] plus [edgeMarginPx]
 * and [shadowPx] stays comfortably inside `[scrollValue..scrollValue + viewportWidth]`,
 * returning `null` if the chip is already clearly visible.
 */
internal fun computeChipAutoScrollTargetPx(
    chipLeft: Float,
    chipRight: Float,
    viewportWidth: Float,
    scrollValue: Float,
    maxScrollValue: Int,
    edgeMarginPx: Float,
    shadowPx: Float
): Int? {
    if (viewportWidth <= 0f || maxScrollValue <= 0) return null
    val chipWidth = (chipRight - chipLeft).coerceAtLeast(0f)
    val desiredLeft = (chipLeft - edgeMarginPx).coerceAtLeast(0f)
    val desiredRight = chipRight + shadowPx + edgeMarginPx
    val viewLeft = scrollValue
    val viewRight = scrollValue + viewportWidth

    val rawTarget = when {
        chipWidth + edgeMarginPx * 2f >= viewportWidth -> {
            ((chipLeft + chipRight) * 0.5f - viewportWidth * 0.5f)
        }
        desiredLeft < viewLeft -> desiredLeft
        desiredRight > viewRight -> desiredRight - viewportWidth
        else -> return null
    }
    val clamped = rawTarget.roundToInt().coerceIn(0, maxScrollValue)
    return if (clamped != scrollValue.roundToInt()) clamped else null
}

/**
 * Horizontal selector pill row driven by the same asymmetric spring-damper [FluidNavPillSimulator]
 * and liquid capsule deformation solver as Flipp's bottom navigation bar.
 *
 * Layering order:
 * 1. Outlined white inactive capsules (`surfaceContainerLowest` + 2dp outline)
 * 2. Sliding Candy fluid capsule (`drawFluidNavPill` + hard-offset Candy shadow)
 * 3. Foreground >= 48dp accessible RadioButton touch targets & crisp contrast-blended labels
 */
@Composable
fun CandyFluidChipRow(
    items: List<CandyFluidChipItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = false,
    equalWidth: Boolean = !scrollable,
    horizontalSpacing: Dp = FlippSpacing.GutterSm,
    chipHorizontalPadding: Dp = if (equalWidth) 10.dp else 16.dp,
    chipVerticalPadding: Dp = 9.dp,
    shadowOffset: Dp = FlippShadow.Sm,
    defaultSelectedColor: Color = MaterialTheme.colorScheme.primary,
    defaultSelectedContentColor: Color = MaterialTheme.colorScheme.onPrimary,
    scrollState: ScrollState? = null,
    rowTestTag: String? = null
) {
    if (items.isEmpty()) return

    val colors = FlippTheme.colors
    val outlineColor = MaterialTheme.colorScheme.outline
    val inactiveFillColor = colors.surfaceContainerLowest
    val unselectedContentColor = MaterialTheme.colorScheme.onSurface
    val density = LocalDensity.current
    val reducedMotion = rememberPrefersReducedMotion()

    val safeSelectedIndex = selectedIndex.coerceIn(0, items.lastIndex)
    val selectedItem = items[safeSelectedIndex]

    val borderPx = with(density) { FlippBorders.Ui.toPx() }
    val shadowPx = with(density) { shadowOffset.toPx() }
    val velocityRefPx = with(density) { 420.dp.toPx() }
    val edgeMarginPx = with(density) { 20.dp.toPx() }

    val resolvedScrollState = if (scrollable) scrollState ?: rememberScrollState() else null
    var viewportWidthPx by remember { mutableIntStateOf(0) }

    var rowCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val chipCoordsMap = remember { mutableStateMapOf<Int, LayoutCoordinates>() }
    val chipBounds = remember { mutableStateMapOf<Int, Rect>() }
    val chipPressScales = remember { mutableStateMapOf<Int, Float>() }

    fun updateChipBound(index: Int, parent: LayoutCoordinates?, child: LayoutCoordinates?) {
        if (parent != null && parent.isAttached && child != null && child.isAttached) {
            val rect = parent.localBoundingBoxOf(child, clipBounds = false)
            if (rect.width > 1f && rect.height > 1f && chipBounds[index] != rect) {
                chipBounds[index] = rect
            }
        }
    }

    LaunchedEffect(items.size) {
        val staleKeys = chipBounds.keys.filter { it >= items.size }
        staleKeys.forEach {
            chipBounds.remove(it)
            chipCoordsMap.remove(it)
            chipPressScales.remove(it)
        }
    }

    val targetRect = chipBounds[safeSelectedIndex]
    val fluidPillSimulator = rememberFluidNavPillState(
        selectedIndex = safeSelectedIndex,
        targetRect = targetRect,
        reducedMotion = reducedMotion
    )
    val reusablePillPath = remember { Path() }

    val targetFillColor = selectedItem.selectedColor ?: defaultSelectedColor
    val animatedFillColor by animateColorAsState(
        targetValue = targetFillColor,
        animationSpec = if (reducedMotion) {
            androidx.compose.animation.core.snap()
        } else {
            tween(durationMillis = FlippMotion.CardHoverDurationMs)
        },
        label = "fluidChipFillColor"
    )

    var selectedPressed by remember { mutableStateOf(false) }
    LaunchedEffect(safeSelectedIndex) {
        selectedPressed = false
    }
    val selectedPressShift by animateDpAsState(
        targetValue = if (selectedPressed && shadowOffset > 0.dp) {
            FlippMotion.PressTranslation.coerceAtMost(shadowOffset)
        } else {
            0.dp
        },
        animationSpec = FlippMotion.pressSnapDpSpec(reducedMotion),
        label = "fluidChipSelectedPress"
    )
    val selectedPressShiftPx = with(density) { selectedPressShift.toPx() }

    if (scrollable && resolvedScrollState != null) {
        val hasTargetBounds = targetRect != null
        val canScroll = resolvedScrollState.maxValue > 0
        var lastAutoScrolledIndex by remember { mutableIntStateOf(safeSelectedIndex) }
        LaunchedEffect(safeSelectedIndex, hasTargetBounds, viewportWidthPx, canScroll) {
            val target = chipBounds[safeSelectedIndex] ?: return@LaunchedEffect
            if (viewportWidthPx <= 0 || !canScroll) return@LaunchedEffect
            val selectionChanged = safeSelectedIndex != lastAutoScrolledIndex
            lastAutoScrolledIndex = safeSelectedIndex
            if (!selectionChanged && safeSelectedIndex == 0 && resolvedScrollState.value == 0) {
                return@LaunchedEffect
            }
            val scrollTarget = computeChipAutoScrollTargetPx(
                chipLeft = target.left,
                chipRight = target.right,
                viewportWidth = viewportWidthPx.toFloat(),
                scrollValue = resolvedScrollState.value.toFloat(),
                maxScrollValue = resolvedScrollState.maxValue,
                edgeMarginPx = edgeMarginPx,
                shadowPx = shadowPx
            )
            if (scrollTarget != null) {
                if (reducedMotion) {
                    resolvedScrollState.scrollTo(scrollTarget)
                } else {
                    resolvedScrollState.animateScrollTo(
                        value = scrollTarget,
                        animationSpec = tween(
                            durationMillis = 300,
                            easing = FastOutSlowInEasing
                        )
                    )
                }
            }
        }
    }

    val containerModifier = modifier
        .fillMaxWidth()
        .then(
            if (scrollable && resolvedScrollState != null) {
                Modifier
                    .onSizeChanged { if (viewportWidthPx != it.width) viewportWidthPx = it.width }
                    .elasticHorizontalScroll(resolvedScrollState)
            } else {
                Modifier
            }
        )

    Box(modifier = containerModifier) {
        Row(
            modifier = Modifier
                .then(if (equalWidth && !scrollable) Modifier.fillMaxWidth() else Modifier)
                .then(if (!rowTestTag.isNullOrEmpty()) Modifier.testTag(rowTestTag) else Modifier)
                .padding(end = shadowOffset, bottom = shadowOffset)
                .onGloballyPositioned { coords ->
                    rowCoords = coords
                    chipCoordsMap.forEach { (idx, child) ->
                        updateChipBound(idx, coords, child)
                    }
                }
                .drawBehind {
                    val halfBorder = borderPx * 0.5f

                    // 1. Outlined white inactive pill capsules
                    chipBounds.forEach { (idx, rect) ->
                        if (idx < items.size) {
                            val drawWidth = (rect.width - borderPx).coerceAtLeast(1f)
                            val drawHeight = (rect.height - borderPx).coerceAtLeast(1f)
                            val cornerRadius = CornerRadius(drawHeight * 0.5f)
                            val chipScale = if (idx == safeSelectedIndex) 1f else (chipPressScales[idx] ?: 1f)
                            val pivot = Offset((rect.left + rect.right) * 0.5f, (rect.top + rect.bottom) * 0.5f)

                            scale(scaleX = chipScale, scaleY = chipScale, pivot = pivot) {
                                drawRoundRect(
                                    color = inactiveFillColor,
                                    topLeft = Offset(rect.left + halfBorder, rect.top + halfBorder),
                                    size = Size(drawWidth, drawHeight),
                                    cornerRadius = cornerRadius,
                                    style = Fill
                                )
                                drawRoundRect(
                                    color = outlineColor,
                                    topLeft = Offset(rect.left + halfBorder, rect.top + halfBorder),
                                    size = Size(drawWidth, drawHeight),
                                    cornerRadius = cornerRadius,
                                    style = Stroke(
                                        width = borderPx,
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round
                                    )
                                )
                            }
                        }
                    }

                    // 2. Sliding Candy fluid capsule + Neo-Brutalist hard shadow
                    drawFluidNavPill(
                        simulator = fluidPillSimulator,
                        fillColor = animatedFillColor,
                        borderColor = outlineColor,
                        shadowColor = colors.shadow,
                        borderWidthPx = borderPx,
                        shadowOffsetPx = shadowPx,
                        pressShiftPx = selectedPressShiftPx,
                        velocityReferencePx = velocityRefPx,
                        reusablePath = reusablePillPath
                    )
                },
            horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEachIndexed { index, item ->
                val isSelected = index == safeSelectedIndex
                val itemBounds = chipBounds[index]
                val coverage = when {
                    !fluidPillSimulator.initialized || itemBounds == null -> if (isSelected) 1f else 0f
                    itemBounds.width <= 1f -> if (isSelected) 1f else 0f
                    else -> {
                        val overlap = (
                            min(fluidPillSimulator.rightPx, itemBounds.right) -
                                max(fluidPillSimulator.leftPx, itemBounds.left)
                            ).coerceAtLeast(0f)
                        (overlap / itemBounds.width).coerceIn(0f, 1f)
                    }
                }
                val activeTextColor = selectedItem.selectedContentColor ?: defaultSelectedContentColor
                val textColor = lerp(unselectedContentColor, activeTextColor, coverage)

                FluidChipSlot(
                    label = item.label,
                    selected = isSelected,
                    textColor = textColor,
                    equalWidth = equalWidth && !scrollable,
                    chipHorizontalPadding = chipHorizontalPadding,
                    chipVerticalPadding = chipVerticalPadding,
                    pressShiftDp = if (isSelected) selectedPressShift else 0.dp,
                    reducedMotion = reducedMotion,
                    testTag = item.testTag,
                    onSelectedPressedChange = { pressed ->
                        if (isSelected) {
                            selectedPressed = pressed
                        }
                    },
                    onFlatScaleChange = { scale ->
                        chipPressScales[index] = scale
                    },
                    onVisualBoxPositioned = { child ->
                        chipCoordsMap[index] = child
                        updateChipBound(index, rowCoords, child)
                    },
                    onClick = { onSelect(index) },
                    modifier = if (equalWidth && !scrollable) Modifier.weight(1f) else Modifier
                )
            }
        }
    }
}

@Composable
private fun FluidChipSlot(
    label: String,
    selected: Boolean,
    textColor: Color,
    equalWidth: Boolean,
    chipHorizontalPadding: Dp,
    chipVerticalPadding: Dp,
    pressShiftDp: Dp,
    reducedMotion: Boolean,
    testTag: String?,
    onSelectedPressedChange: (Boolean) -> Unit,
    onFlatScaleChange: (Float) -> Unit,
    onVisualBoxPositioned: (LayoutCoordinates) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    LaunchedEffect(isPressed, selected) {
        if (selected) {
            onSelectedPressedChange(isPressed)
        } else {
            onSelectedPressedChange(false)
        }
    }

    var everPressed by remember { mutableStateOf(false) }
    if (isPressed) everPressed = true
    val flatScale by if (everPressed && !selected && !reducedMotion) {
        animateFloatAsState(
            targetValue = if (isPressed) 0.96f else 1f,
            animationSpec = FlippMotion.progressFloatSpec(reducedMotion = false),
            label = "fluidChipFlatScale"
        )
    } else {
        remember { mutableFloatStateOf(1f) }
    }
    LaunchedEffect(flatScale, selected) {
        onFlatScaleChange(if (selected) 1f else flatScale)
    }

    Box(
        modifier = modifier
            .sizeIn(minHeight = FlippSpacing.MinTouchTarget)
            .then(if (!testTag.isNullOrEmpty()) Modifier.testTag(testTag) else Modifier)
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .then(if (equalWidth) Modifier.fillMaxWidth() else Modifier)
                .clip(CircleShape)
                .onGloballyPositioned(onVisualBoxPositioned)
                .graphicsLayer {
                    val shiftPx = pressShiftDp.toPx()
                    translationX = shiftPx
                    translationY = shiftPx
                    val scale = if (selected) 1f else flatScale
                    scaleX = scale
                    scaleY = scale
                }
                .padding(horizontal = chipHorizontalPadding, vertical = chipVerticalPadding),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = FlippTheme.typography.labelMd,
                color = textColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

