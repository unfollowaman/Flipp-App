package com.example.navigation

import android.graphics.Bitmap
import android.graphics.Paint
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.FlippMotion
import com.example.ui.theme.InkColor

/**
 * Tracks live root-window coordinates (`boundsInRoot`) for:
 * 1) Feature cards on Home / Tools so taps can launch Reverse Genie from the exact card origin.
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

    private var armedCardOrigin: Pair<String, GenieRect>? = null
    private var armedBackButtonExit: Boolean = false

    fun updateCardBounds(screenKey: String, rect: GenieRect) {
        if (rect.width > 1f && rect.height > 1f) {
            cardBoundsMap[screenKey] = rect
        }
    }

    fun cardBounds(screenKey: String): GenieRect? = cardBoundsMap[screenKey]

    fun armCardLaunch(screenKey: String) {
        val rect = cardBoundsMap[screenKey]
        armedCardOrigin = if (rect != null && rect.width > 1f && rect.height > 1f) {
            screenKey to rect
        } else {
            null
        }
    }

    fun consumeArmedCardOrigin(screenKey: String): GenieRect? {
        val armed = armedCardOrigin
        armedCardOrigin = null
        return if (armed != null && armed.first == screenKey) armed.second else null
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

val LocalGenieAnchorRegistry = staticCompositionLocalOf<GenieAnchorRegistry?> { null }

/**
 * Records root-window bounds of a Home/Tools feature card so clicking it can launch a
 * Reverse Genie expansion from its exact geometry.
 */
fun Modifier.trackGenieCardBounds(screenKey: String): Modifier = composed {
    val registry = LocalGenieAnchorRegistry.current ?: return@composed this
    onGloballyPositioned { coords ->
        if (coords.isAttached) {
            registry.updateCardBounds(screenKey, GenieRect.fromComposeRect(coords.boundsInRoot()))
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
    val fallbackBorderColor: Color = InkColor
)

@Immutable
data class ReverseGeniePending(
    val token: Int,
    val screenKey: String,
    val anchorRect: GenieRect
)

/**
 * Full-screen hardware-accelerated (`drawBitmapMesh`) overlay driving both:
 * - [GenieDirection.SUCTION_TO_BACK_BUTTON]: 380ms two-stage S-curve pinch + vacuum suction
 * - [GenieDirection.EMERGE_FROM_CARD]: 380ms two-stage upward shoot + S-curve uncurl
 *
 * When a snapshot bitmap is unavailable (for example, under headless Robolectric unit tests),
 * falls back cleanly to drawing the exact deformed S-curve Candy surface outline through the
 * same [GenieMeshSolver] coordinates so the physics loop remains deterministic everywhere.
 */
@Composable
fun GenieMeshCanvasOverlay(
    transition: ActiveGenieTransition,
    onCompleted: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val progress = remember(transition.token) { Animatable(0f) }
    val latestOnCompleted by rememberUpdatedState(onCompleted)
    val verts = remember(transition.token) {
        FloatArray(GenieMeshSolver.vertexFloatCount())
    }
    val meshPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    }
    val fallbackPath = remember { Path() }

    LaunchedEffect(transition.token) {
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = FlippMotion.GenieDurationMs,
                easing = LinearEasing
            )
        )
        latestOnCompleted(transition.token)
    }

    val testTagName = when (transition.direction) {
        GenieDirection.SUCTION_TO_BACK_BUTTON -> "genie_suction_overlay"
        GenieDirection.EMERGE_FROM_CARD -> "genie_reverse_overlay"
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

        val alpha = when (transition.direction) {
            GenieDirection.SUCTION_TO_BACK_BUTTON -> {
                if (p <= 0.90f) 1f else ((1f - p) / 0.10f).coerceIn(0f, 1f)
            }
            GenieDirection.EMERGE_FROM_CARD -> {
                if (p >= 0.08f) 1f else (0.35f + 0.65f * (p / 0.08f)).coerceIn(0f, 1f)
            }
        }

        var drewBitmapMesh = false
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

        if (drewBitmapMesh) {
            traceEnvelopePath(
                verts = verts,
                cols = GenieMeshSolver.DEFAULT_COLS,
                rows = GenieMeshSolver.DEFAULT_ROWS,
                outPath = fallbackPath
            )
            drawPath(
                path = fallbackPath,
                color = transition.fallbackBorderColor.copy(alpha = 0.24f * alpha),
                style = Stroke(width = 1.5.dp.toPx())
            )
        } else {
            traceEnvelopePath(
                verts = verts,
                cols = GenieMeshSolver.DEFAULT_COLS,
                rows = GenieMeshSolver.DEFAULT_ROWS,
                outPath = fallbackPath
            )
            drawPath(
                path = fallbackPath,
                color = transition.fallbackSurfaceColor.copy(alpha = alpha)
            )
            drawPath(
                path = fallbackPath,
                color = transition.fallbackBorderColor.copy(alpha = 0.85f * alpha),
                style = Stroke(width = 2.dp.toPx())
            )
        }
    }
}

private fun traceEnvelopePath(
    verts: FloatArray,
    cols: Int,
    rows: Int,
    outPath: Path
) {
    outPath.reset()
    val stride = (cols + 1) * 2
    // Top edge: left -> right
    outPath.moveTo(verts[0], verts[1])
    for (c in 1..cols) {
        val idx = c * 2
        outPath.lineTo(verts[idx], verts[idx + 1])
    }
    // Right edge: top -> bottom
    for (r in 1..rows) {
        val idx = r * stride + cols * 2
        outPath.lineTo(verts[idx], verts[idx + 1])
    }
    // Bottom edge: right -> left
    for (c in (cols - 1) downTo 0) {
        val idx = rows * stride + c * 2
        outPath.lineTo(verts[idx], verts[idx + 1])
    }
    // Left edge: bottom -> top
    for (r in (rows - 1) downTo 1) {
        val idx = r * stride
        outPath.lineTo(verts[idx], verts[idx + 1])
    }
    outPath.close()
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
