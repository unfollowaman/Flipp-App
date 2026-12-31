package com.example.navigation

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.FlippMotion
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import com.example.ui.theme.rememberPrefersReducedMotion
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/**
 * Tracks live root-window coordinates (`boundsInRoot`) for:
 * 1) Feature cards on Home / Tools so taps can launch Reverse Genie from the exact card origin
 *    with a crisp spring pop reaction.
 * 2) The top-left back button of the active tool screen so back-taps can suck the entire screen
 *    snapshot cleanly into the button's exact coordinates (including centered tablet layouts).
 */
@Stable
class GenieAnchorRegistry {
    private val cardBoundsMap = HashMap<String, GenieRect>()
    private var activeBackButtonOwnerId: Int = 0
    private var nextBackOwnerId: Int = 1
    var backButtonBounds: GenieRect? = null
        private set

    private var armedCardOrigin: ArmedCardLaunch? = null
    private var armedBackButtonExit: Boolean = false
    private var nextPopToken: Int = 1
    var popEvent by mutableStateOf<Pair<String, Int>?>(null)
        private set

    fun updateCardBounds(screenKey: String, rect: GenieRect) {
        if (rect.width > 1f && rect.height > 1f) {
            cardBoundsMap[screenKey] = rect
        }
    }

    fun cardBounds(screenKey: String): GenieRect? = cardBoundsMap[screenKey]

    fun armCardLaunch(screenKey: String, seedSurfaceColor: Color? = null) {
        val rect = cardBoundsMap[screenKey]
        if (rect != null && rect.width > 1f && rect.height > 1f) {
            armedCardOrigin = ArmedCardLaunch(
                screenKey = screenKey,
                rect = rect,
                seedSurfaceColor = seedSurfaceColor
            )
            popEvent = screenKey to nextPopToken++
        } else {
            armedCardOrigin = null
        }
    }

    fun consumeArmedCardOrigin(screenKey: String): GenieRect? =
        consumeArmedCardLaunch(screenKey)?.rect

    fun consumeArmedCardLaunch(screenKey: String): ArmedCardLaunch? {
        val armed = armedCardOrigin
        armedCardOrigin = null
        return if (armed != null && armed.screenKey == screenKey) armed else null
    }

    fun allocateBackOwnerId(): Int = nextBackOwnerId++

    fun updateBackButtonBounds(ownerId: Int, rect: GenieRect) {
        if (rect.width > 1f && rect.height > 1f) {
            activeBackButtonOwnerId = ownerId
            backButtonBounds = rect
        }
    }

    fun releaseBackButtonBounds(ownerId: Int) {
        if (activeBackButtonOwnerId == ownerId) {
            activeBackButtonOwnerId = 0
            backButtonBounds = null
        }
    }

    fun armBackButtonExit() {
        armedBackButtonExit = true
    }

    fun clearBackButtonExit() {
        armedBackButtonExit = false
    }

    fun consumeBackButtonExit(): Boolean {
        val armed = armedBackButtonExit
        armedBackButtonExit = false
        return armed
    }

    fun clearAllArmed() {
        armedCardOrigin = null
        armedBackButtonExit = false
    }
}

@Immutable
data class ArmedCardLaunch(
    val screenKey: String,
    val rect: GenieRect,
    val seedSurfaceColor: Color? = null
)

@Stable
class GeniePlaybackTracker {
    var activeToken: Int = 0
    var currentProgress: Float = 0f

    fun record(token: Int, progress: Float) {
        activeToken = token
        currentProgress = progress.coerceIn(0f, 1f)
    }

    fun progressFor(token: Int): Float? =
        if (activeToken == token) currentProgress else null
}

val LocalGenieAnchorRegistry = staticCompositionLocalOf<GenieAnchorRegistry?> { null }

/**
 * Records root-window bounds of a Home/Tools feature card and plays a crisp spring pop recoil
 * impulse when tapped to launch a Reverse Genie expansion.
 */
fun Modifier.trackGenieCardBounds(screenKey: String): Modifier = composed {
    val registry = LocalGenieAnchorRegistry.current ?: return@composed this
    val reducedMotion = rememberPrefersReducedMotion()
    val activePop = registry.popEvent
    val popToken = if (activePop?.first == screenKey) activePop.second else null
    val popScale = remember { Animatable(1f) }

    LaunchedEffect(popToken, reducedMotion) {
        if (popToken != null && !reducedMotion) {
            popScale.snapTo(1f)
            popScale.animateTo(
                targetValue = 0.93f,
                animationSpec = tween(durationMillis = 55, easing = FastOutLinearInEasing)
            )
            popScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.50f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        } else {
            popScale.snapTo(1f)
        }
    }

    this
        .onGloballyPositioned { coords ->
            if (coords.isAttached) {
                registry.updateCardBounds(screenKey, GenieRect.fromComposeRect(coords.boundsInRoot()))
            }
        }
        .graphicsLayer {
            val s = popScale.value
            if (!reducedMotion && s != 1f) {
                scaleX = s
                scaleY = s
            }
        }
}

/**
 * Records root-window bounds of an exit-capable top-left Back button so clicking it can
 * funnel the entire active screen snapshot directly into its coordinates.
 */
fun Modifier.trackGenieBackButtonBounds(): Modifier = composed {
    val registry = LocalGenieAnchorRegistry.current ?: return@composed this
    val ownerId = remember(registry) { registry.allocateBackOwnerId() }
    DisposableEffect(registry, ownerId) {
        onDispose {
            registry.releaseBackButtonBounds(ownerId)
        }
    }
    onGloballyPositioned { coords ->
        if (coords.isAttached) {
            registry.updateBackButtonBounds(ownerId, GenieRect.fromComposeRect(coords.boundsInRoot()))
        }
    }
}

@Immutable
data class ActiveGenieTransition(
    val token: Int,
    val direction: GenieDirection,
    val anchorRect: GenieRect,
    val bitmap: Bitmap?,
    val fallbackSurfaceColor: Color,
    val fallbackBorderColor: Color = InkColor,
    val seedSurfaceColor: Color? = null,
    val screenKey: String? = null,
    val initialProgress: Float = 0f,
    val targetProgress: Float = 1f,
    val durationMs: Int = FlippMotion.GenieDurationMs
)

@Immutable
data class ReverseGeniePending(
    val token: Int,
    val screenKey: String,
    val anchorRect: GenieRect,
    val seedSurfaceColor: Color? = null
)

@Immutable
data class ActiveNozzleGulp(
    val token: Int,
    val anchorRect: GenieRect
)

/**
 * Full-screen hardware-accelerated (`drawBitmapMesh`) overlay driving both:
 * - [GenieDirection.SUCTION_TO_BACK_BUTTON]: 380ms two-stage S-curve pinch + vacuum suction
 * - [GenieDirection.EMERGE_FROM_CARD]: 380ms two-stage upward shoot + S-curve uncurl
 *   (and smooth mid-flight reversal `currentProgress -> 0f` when interrupted early)
 *
 * Renders a soft atmospheric cast shadow beneath the deformed plume over the live backdrop,
 * matched corner fillets across card/screen/nozzle boundaries, circular back-button throat
 * clipping, Candy-hue seeded Reverse Genie cross-blend, and continuous fold-curvature shading.
 */
@Composable
fun GenieMeshCanvasOverlay(
    transition: ActiveGenieTransition,
    onCompleted: (Int) -> Unit,
    modifier: Modifier = Modifier,
    playbackTracker: GeniePlaybackTracker? = null,
    testTagOverride: String? = null
) {
    val isDarkTheme = FlippTheme.colors.isDark
    val density = LocalDensity.current
    val shadowBlurPx = remember(density) { with(density) { 16.dp.toPx().coerceAtLeast(2f) } }
    val startProgress = transition.initialProgress.coerceIn(0f, 1f)
    val endProgress = transition.targetProgress.coerceIn(0f, 1f)
    val progress = remember(transition.token) { Animatable(startProgress) }
    val latestOnCompleted by rememberUpdatedState(onCompleted)
    val verts = remember(transition.token) {
        FloatArray(GenieMeshSolver.vertexFloatCount())
    }
    val foldColors = remember(transition.token) {
        IntArray(GenieMeshSolver.vertexCount())
    }
    val triangleIndices = remember {
        GenieMeshSolver.computeTriangleIndices()
    }
    val meshPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    }
    val shadingPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG)
    }
    val castShadowPaint = remember(shadowBlurPx) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            maskFilter = BlurMaskFilter(shadowBlurPx, BlurMaskFilter.Blur.NORMAL)
        }
    }
    val envelopePath = remember { Path() }
    val throatClipPath = remember { Path() }

    LaunchedEffect(transition.token) {
        playbackTracker?.record(transition.token, startProgress)
        progress.snapTo(startProgress)
        progress.animateTo(
            targetValue = endProgress,
            animationSpec = tween(
                durationMillis = transition.durationMs.coerceAtLeast(16),
                easing = LinearEasing
            )
        )
        playbackTracker?.record(transition.token, endProgress)
        latestOnCompleted(transition.token)
    }

    val testTagName = testTagOverride ?: when {
        transition.direction == GenieDirection.SUCTION_TO_BACK_BUTTON -> "genie_suction_overlay"
        transition.targetProgress < transition.initialProgress -> "genie_suction_overlay"
        else -> "genie_reverse_overlay"
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag(testTagName)
    ) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        val p = progress.value.coerceIn(0f, 1f)
        playbackTracker?.record(transition.token, p)
        when (transition.direction) {
            GenieDirection.SUCTION_TO_BACK_BUTTON -> {
                GenieMeshSolver.computeSuctionMesh(
                    viewportWidth = w,
                    viewportHeight = h,
                    nozzleRect = transition.anchorRect,
                    rawProgress = p,
                    outVerts = verts
                )
            }
            GenieDirection.EMERGE_FROM_CARD -> {
                GenieMeshSolver.computeReverseEmergenceMesh(
                    viewportWidth = w,
                    viewportHeight = h,
                    originCardRect = transition.anchorRect,
                    rawProgress = p,
                    outVerts = verts
                )
            }
        }

        val alpha = when {
            transition.direction == GenieDirection.SUCTION_TO_BACK_BUTTON -> {
                if (p <= 0.90f) 1f else ((1f - p) / 0.10f).coerceIn(0f, 1f)
            }
            transition.targetProgress < transition.initialProgress -> {
                // Smoothly melt reversed tail back into the tapped launcher card
                if (p >= 0.12f) 1f else (p / 0.12f).coerceIn(0f, 1f)
            }
            else -> {
                if (p >= 0.08f) 1f else (0.35f + 0.65f * (p / 0.08f)).coerceIn(0f, 1f)
            }
        }

        val matchedCornerPx = GenieMeshSolver.computeEnvelopeCornerRadiusPx(
            direction = transition.direction,
            rawProgress = p,
            anchorRect = transition.anchorRect,
            cardCornerRadiusPx = FlippRadius.Sm.toPx()
        )
        traceEnvelopePath(
            verts = verts,
            cols = GenieMeshSolver.DEFAULT_COLS,
            rows = GenieMeshSolver.DEFAULT_ROWS,
            cornerRadiusPx = matchedCornerPx,
            outPath = envelopePath
        )

        val throatBlend = if (transition.direction == GenieDirection.SUCTION_TO_BACK_BUTTON) {
            GenieMeshSolver.computeNozzleThroatBlend(p)
        } else {
            0f
        }
        val applyThroatClip = throatBlend > 0.01f
        if (applyThroatClip) {
            traceNozzleThroatClipPath(
                viewportWidth = w,
                viewportHeight = h,
                nozzleRect = transition.anchorRect,
                throatBlend = throatBlend,
                outPath = throatClipPath
            )
        }

        val seedTintStrength = if (
            transition.direction == GenieDirection.EMERGE_FROM_CARD &&
            transition.seedSurfaceColor != null
        ) {
            val raw = (1f - (p / 0.24f)).coerceIn(0f, 1f)
            raw * raw * (3f - 2f * raw)
        } else {
            0f
        }

        val drawPlumePasses: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit = {
            // 1. Soft atmospheric backdrop cast shadow separating the warping sheet from Home/Tools
            val altitudeEnvelope = when (transition.direction) {
                GenieDirection.SUCTION_TO_BACK_BUTTON -> sin(PI.toFloat() * p.pow(0.70f)).coerceIn(0f, 1f)
                GenieDirection.EMERGE_FROM_CARD -> sin(PI.toFloat() * p.pow(0.85f)).coerceIn(0f, 1f)
            } * alpha
            if (altitudeEnvelope > 0.01f) {
                val shadowShiftX = 4.dp.toPx() * altitudeEnvelope
                val shadowShiftY = 10.dp.toPx() * altitudeEnvelope
                val maxShadowAlpha = if (isDarkTheme) 0.42f else 0.24f
                castShadowPaint.color = android.graphics.Color.argb(
                    (maxShadowAlpha * altitudeEnvelope * 255f).toInt().coerceIn(0, 255),
                    if (isDarkTheme) 4 else 16,
                    if (isDarkTheme) 4 else 16,
                    if (isDarkTheme) 8 else 24
                )
                drawIntoCanvas { canvas ->
                    val nc = canvas.nativeCanvas
                    nc.save()
                    nc.translate(shadowShiftX, shadowShiftY)
                    nc.drawPath(envelopePath.asAndroidPath(), castShadowPaint)
                    nc.restore()
                }
            }

            // 2. Render deformed screen snapshot + Candy-hue seed handoff + fold shading clipped to rounded envelope
            var drewBitmapMesh = false
            clipPath(envelopePath) {
                val bmp = transition.bitmap?.takeIf { !it.isRecycled && it.width > 1 && it.height > 1 }
                if (bmp != null) {
                    meshPaint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
                    drawIntoCanvas { canvas ->
                        val nc = canvas.nativeCanvas
                        val isHardwareBmp = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                            bmp.config == Bitmap.Config.HARDWARE
                        if (!isHardwareBmp || nc.isHardwareAccelerated) {
                            nc.drawBitmapMesh(
                                bmp,
                                GenieMeshSolver.DEFAULT_COLS,
                                GenieMeshSolver.DEFAULT_ROWS,
                                verts,
                                0,
                                null,
                                0,
                                meshPaint
                            )
                            drewBitmapMesh = true
                        }
                    }
                }

                if (!drewBitmapMesh) {
                    drawPath(
                        path = envelopePath,
                        color = transition.fallbackSurfaceColor.copy(alpha = alpha)
                    )
                }

                // Cross-blend Candy hue seeded from the tapped card on Frame 0..24%
                val seedColor = transition.seedSurfaceColor
                if (seedColor != null && seedTintStrength > 0.01f) {
                    drawPath(
                        path = envelopePath,
                        color = seedColor.copy(alpha = seedTintStrength * alpha)
                    )
                }

                // 3. Overlay subtle fold curvature shading across the bent S-curve mesh
                GenieMeshSolver.computeFoldShadingColors(
                    verts = verts,
                    viewportWidth = w,
                    rawProgress = p,
                    direction = transition.direction,
                    isDarkTheme = isDarkTheme,
                    overallAlpha = alpha,
                    outColors = foldColors
                )
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawVertices(
                        android.graphics.Canvas.VertexMode.TRIANGLES,
                        verts.size,
                        verts,
                        0,
                        null,
                        0,
                        foldColors,
                        0,
                        triangleIndices,
                        0,
                        triangleIndices.size,
                        shadingPaint
                    )
                }
            }

            // 4. Delicate outer rim outline so silhouette edges stay crisp against Light & Dark backdrops
            val rimAlpha = if (drewBitmapMesh) (0.14f + 0.45f * seedTintStrength) else 0.72f
            drawPath(
                path = envelopePath,
                color = transition.fallbackBorderColor.copy(alpha = rimAlpha * alpha),
                style = Stroke(width = if (drewBitmapMesh) 1.25.dp.toPx() else 2.dp.toPx())
            )
        }

        if (applyThroatClip) {
            clipPath(throatClipPath) {
                drawPlumePasses()
            }
        } else {
            drawPlumePasses()
        }
    }
}

private fun traceEnvelopePath(
    verts: FloatArray,
    cols: Int,
    rows: Int,
    cornerRadiusPx: Float,
    outPath: Path
) {
    outPath.reset()
    val stride = (cols + 1) * 2
    if (cornerRadiusPx <= 1f || cols < 2 || rows < 2) {
        outPath.moveTo(verts[0], verts[1])
        for (c in 1..cols) {
            val idx = c * 2
            outPath.lineTo(verts[idx], verts[idx + 1])
        }
        for (r in 1..rows) {
            val idx = r * stride + cols * 2
            outPath.lineTo(verts[idx], verts[idx + 1])
        }
        for (c in (cols - 1) downTo 0) {
            val idx = rows * stride + c * 2
            outPath.lineTo(verts[idx], verts[idx + 1])
        }
        for (r in (rows - 1) downTo 1) {
            val idx = r * stride
            outPath.lineTo(verts[idx], verts[idx + 1])
        }
        outPath.close()
        return
    }

    val tlX = verts[0]
    val tlY = verts[1]
    val trIdx = cols * 2
    val trX = verts[trIdx]
    val trY = verts[trIdx + 1]
    val brIdx = rows * stride + cols * 2
    val brX = verts[brIdx]
    val brY = verts[brIdx + 1]
    val blIdx = rows * stride
    val blX = verts[blIdx]
    val blY = verts[blIdx + 1]

    val topLen = hypot(trX - tlX, trY - tlY).coerceAtLeast(1f)
    val rightLen = hypot(brX - trX, brY - trY).coerceAtLeast(1f)
    val botLen = hypot(brX - blX, brY - blY).coerceAtLeast(1f)
    val leftLen = hypot(blX - tlX, blY - tlY).coerceAtLeast(1f)

    val rTL = minOf(cornerRadiusPx, topLen * 0.42f, leftLen * 0.42f)
    val rTR = minOf(cornerRadiusPx, topLen * 0.42f, rightLen * 0.42f)
    val rBR = minOf(cornerRadiusPx, botLen * 0.42f, rightLen * 0.42f)
    val rBL = minOf(cornerRadiusPx, botLen * 0.42f, leftLen * 0.42f)

    val topTrimL = (rTL / topLen).coerceIn(0f, 0.42f)
    val topTrimR = 1f - (rTR / topLen).coerceIn(0f, 0.42f)
    val rightTrimT = (rTR / rightLen).coerceIn(0f, 0.42f)
    val rightTrimB = 1f - (rBR / rightLen).coerceIn(0f, 0.42f)
    val botTrimR = 1f - (rBR / botLen).coerceIn(0f, 0.42f)
    val botTrimL = (rBL / botLen).coerceIn(0f, 0.42f)
    val leftTrimB = 1f - (rBL / leftLen).coerceIn(0f, 0.42f)
    val leftTrimT = (rTL / leftLen).coerceIn(0f, 0.42f)

    val topStartX = sampleRowX(verts, 0, cols, topTrimL)
    val topStartY = sampleRowY(verts, 0, cols, topTrimL)
    val topEndX = sampleRowX(verts, 0, cols, topTrimR)
    val topEndY = sampleRowY(verts, 0, cols, topTrimR)

    val rightStartX = sampleColX(verts, stride, cols, rows, rightTrimT)
    val rightStartY = sampleColY(verts, stride, cols, rows, rightTrimT)
    val rightEndX = sampleColX(verts, stride, cols, rows, rightTrimB)
    val rightEndY = sampleColY(verts, stride, cols, rows, rightTrimB)

    val botStartX = sampleRowX(verts, rows * stride, cols, botTrimR)
    val botStartY = sampleRowY(verts, rows * stride, cols, botTrimR)
    val botEndX = sampleRowX(verts, rows * stride, cols, botTrimL)
    val botEndY = sampleRowY(verts, rows * stride, cols, botTrimL)

    val leftStartX = sampleColX(verts, stride, 0, rows, leftTrimB)
    val leftStartY = sampleColY(verts, stride, 0, rows, leftTrimB)
    val leftEndX = sampleColX(verts, stride, 0, rows, leftTrimT)
    val leftEndY = sampleColY(verts, stride, 0, rows, leftTrimT)

    // Top edge
    outPath.moveTo(topStartX, topStartY)
    for (c in 1 until cols) {
        val u = c.toFloat() / cols.toFloat()
        if (u > topTrimL && u < topTrimR) {
            outPath.lineTo(verts[c * 2], verts[c * 2 + 1])
        }
    }
    outPath.lineTo(topEndX, topEndY)
    // Top-right rounded corner
    outPath.quadraticTo(trX, trY, rightStartX, rightStartY)

    // Right edge
    for (r in 1 until rows) {
        val v = r.toFloat() / rows.toFloat()
        if (v > rightTrimT && v < rightTrimB) {
            val idx = r * stride + cols * 2
            outPath.lineTo(verts[idx], verts[idx + 1])
        }
    }
    outPath.lineTo(rightEndX, rightEndY)
    // Bottom-right rounded corner
    outPath.quadraticTo(brX, brY, botStartX, botStartY)

    // Bottom edge
    for (c in (cols - 1) downTo 1) {
        val u = c.toFloat() / cols.toFloat()
        if (u < botTrimR && u > botTrimL) {
            val idx = rows * stride + c * 2
            outPath.lineTo(verts[idx], verts[idx + 1])
        }
    }
    outPath.lineTo(botEndX, botEndY)
    // Bottom-left rounded corner
    outPath.quadraticTo(blX, blY, leftStartX, leftStartY)

    // Left edge
    for (r in (rows - 1) downTo 1) {
        val v = r.toFloat() / rows.toFloat()
        if (v < leftTrimB && v > leftTrimT) {
            val idx = r * stride
            outPath.lineTo(verts[idx], verts[idx + 1])
        }
    }
    outPath.lineTo(leftEndX, leftEndY)
    // Top-left rounded corner
    outPath.quadraticTo(tlX, tlY, topStartX, topStartY)
    outPath.close()
}

private fun sampleRowX(verts: FloatArray, rowOffset: Int, cols: Int, t: Float): Float {
    val scaled = (t.coerceIn(0f, 1f)) * cols.toFloat()
    val c0 = scaled.toInt().coerceIn(0, cols)
    val c1 = (c0 + 1).coerceIn(0, cols)
    val frac = scaled - c0
    val x0 = verts[rowOffset + c0 * 2]
    val x1 = verts[rowOffset + c1 * 2]
    return x0 + (x1 - x0) * frac
}

private fun sampleRowY(verts: FloatArray, rowOffset: Int, cols: Int, t: Float): Float {
    val scaled = (t.coerceIn(0f, 1f)) * cols.toFloat()
    val c0 = scaled.toInt().coerceIn(0, cols)
    val c1 = (c0 + 1).coerceIn(0, cols)
    val frac = scaled - c0
    val y0 = verts[rowOffset + c0 * 2 + 1]
    val y1 = verts[rowOffset + c1 * 2 + 1]
    return y0 + (y1 - y0) * frac
}

private fun sampleColX(verts: FloatArray, stride: Int, col: Int, rows: Int, t: Float): Float {
    val scaled = (t.coerceIn(0f, 1f)) * rows.toFloat()
    val r0 = scaled.toInt().coerceIn(0, rows)
    val r1 = (r0 + 1).coerceIn(0, rows)
    val frac = scaled - r0
    val x0 = verts[r0 * stride + col * 2]
    val x1 = verts[r1 * stride + col * 2]
    return x0 + (x1 - x0) * frac
}

private fun sampleColY(verts: FloatArray, stride: Int, col: Int, rows: Int, t: Float): Float {
    val scaled = (t.coerceIn(0f, 1f)) * rows.toFloat()
    val r0 = scaled.toInt().coerceIn(0, rows)
    val r1 = (r0 + 1).coerceIn(0, rows)
    val frac = scaled - r0
    val y0 = verts[r0 * stride + col * 2 + 1]
    val y1 = verts[r1 * stride + col * 2 + 1]
    return y0 + (y1 - y0) * frac
}

/**
 * Analytical upper-dome clip morphing smoothly from full viewport top bounds into the
 * exact `44dp` circular aperture of the top-left Back button so finishing suction tails
 * vanish cleanly inside the circular ring.
 */
private fun traceNozzleThroatClipPath(
    viewportWidth: Float,
    viewportHeight: Float,
    nozzleRect: GenieRect,
    throatBlend: Float,
    outPath: Path
) {
    outPath.reset()
    val b = throatBlend.coerceIn(0f, 1f)
    val cx = nozzleRect.centerX.coerceIn(0f, viewportWidth)
    val cy = nozzleRect.centerY.coerceIn(0f, viewportHeight)
    val r = (minOf(nozzleRect.width, nozzleRect.height) * 0.5f).coerceAtLeast(14f)

    val domeLeft = (0f + ((cx - r).coerceAtLeast(0f) - 0f) * b)
    val domeTop = (0f + ((cy - r).coerceAtLeast(0f) - 0f) * b)
    val domeRight = (viewportWidth + ((cx + r).coerceAtMost(viewportWidth) - viewportWidth) * b)
    val domeBottom = (0f + ((cy + r).coerceAtMost(viewportHeight) - 0f) * b)
    val midY = ((domeTop + domeBottom) * 0.5f).coerceIn(0f, viewportHeight)

    outPath.moveTo(0f, midY)
    outPath.lineTo(domeLeft, midY)
    if (domeRight > domeLeft + 1f && domeBottom > domeTop + 1f) {
        outPath.arcTo(
            rect = ComposeRect(
                left = domeLeft,
                top = domeTop,
                right = domeRight,
                bottom = domeBottom
            ),
            startAngleDegrees = 180f,
            sweepAngleDegrees = 180f,
            forceMoveTo = false
        )
    } else {
        outPath.lineTo(domeRight, midY)
    }
    outPath.lineTo(viewportWidth, midY)
    outPath.lineTo(viewportWidth, viewportHeight)
    outPath.lineTo(0f, viewportHeight)
    outPath.close()
}

/**
 * Brief Candy Lavender concentric ripple / micro "gulp" flash anchored at the top-left Back button
 * landing coordinates right as Forward Genie suction finishes over the live Home/Tools screen.
 */
@Composable
fun GenieNozzleGulpOverlay(
    gulp: ActiveNozzleGulp,
    onCompleted: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    val progress = remember(gulp.token) { Animatable(0f) }
    val latestOnCompleted by rememberUpdatedState(onCompleted)

    LaunchedEffect(gulp.token) {
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 230, easing = FastOutSlowInEasing)
        )
        latestOnCompleted(gulp.token)
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag("genie_nozzle_gulp_overlay")
    ) {
        val t = progress.value.coerceIn(0f, 1f)
        val fade = (1f - t) * (1f - t * 0.25f)
        if (fade <= 0.01f) return@Canvas

        val center = Offset(gulp.anchorRect.centerX, gulp.anchorRect.centerY)
        val baseR = (minOf(gulp.anchorRect.width, gulp.anchorRect.height) * 0.5f)
            .coerceAtLeast(18.dp.toPx())

        // Collapsing Candy Lavender core orb (the "gulp" swallow)
        val coreRadius = baseR * (0.95f - 0.72f * t)
        drawCircle(
            color = colors.candyLavender.copy(alpha = 0.52f * fade),
            radius = coreRadius.coerceAtLeast(2f),
            center = center
        )

        // Expanding Candy Lavender concentric ring
        val outerRingRadius = baseR * (0.88f + 0.96f * t)
        val ringStrokePx = (3.5.dp.toPx() * (1f - 0.65f * t)).coerceAtLeast(1f)
        drawCircle(
            color = colors.candyLavender.copy(alpha = 0.76f * fade),
            radius = outerRingRadius,
            center = center,
            style = Stroke(width = ringStrokePx)
        )

        // Crisp hairline Candy Brutalism accent ring
        drawCircle(
            color = colors.border.copy(alpha = 0.36f * fade),
            radius = outerRingRadius + ringStrokePx * 0.35f,
            center = center,
            style = Stroke(width = 1.25.dp.toPx())
        )
    }
}

internal fun GenieRect.padded(padPx: Float): GenieRect = GenieRect(
    left = left - padPx,
    top = top - padPx,
    right = right + padPx,
    bottom = bottom + padPx
)

internal fun defaultTopLeftBackFallbackRect(density: Float, topInsetPx: Float = 0f): GenieRect {
    val left = 16f * density
    val top = topInsetPx + 12f * density
    val size = 44f * density
    return GenieRect(left = left, top = top, right = left + size, bottom = top + size)
}
