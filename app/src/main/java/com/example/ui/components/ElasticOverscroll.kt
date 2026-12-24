package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.example.ui.theme.rememberPrefersReducedMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

private val OvershootOutEasing = CubicBezierEasing(0.05f, 0.7f, 0.25f, 1f)
private val MaxCrossAxisShadowSlack = 32.dp

/**
 * Clips strictly along the vertical scroll bounds `[0, size.height]` while leaving generous
 * horizontal slack so Flipp's Neo-Brutalist borders and hard drop shadows never clip.
 */
val VerticalViewportClipShape: Shape = object : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val slackPx = with(density) { MaxCrossAxisShadowSlack.toPx() }
        return Outline.Rectangle(
            Rect(
                left = -slackPx,
                top = 0f,
                right = size.width + slackPx,
                bottom = size.height
            )
        )
    }
}

/**
 * Clips strictly along the horizontal scroll bounds `[0, size.width]` while leaving generous
 * vertical slack so Neo-Brutalist borders and hard drop shadows never clip.
 */
val HorizontalViewportClipShape: Shape = object : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val slackPx = with(density) { MaxCrossAxisShadowSlack.toPx() }
        return Outline.Rectangle(
            Rect(
                left = 0f,
                top = -slackPx,
                right = size.width,
                bottom = size.height + slackPx
            )
        )
    }
}

/**
 * Pure physics helpers for asymptotic rubber-band resistance and velocity-scaled fling overshoot.
 */
internal object ElasticOverscrollPhysics {
    const val DefaultInitialDragFactor = 0.52f
    const val DefaultOvershootVelocityScale = 0.036f
    const val MaxFlingOvershootRatio = 0.92f
    const val RestEpsilonPx = 0.35f

    /**
     * Maps a signed current offset + additional same-direction pull [delta] using an exact
     * asymptotic hyperbolic curve `M * (c * raw) / (c * raw + M)` so resistance increases
     * progressively and the offset stays strictly bounded within `[-maxOverscrollPx, maxOverscrollPx]`.
     */
    fun applyProgressiveDrag(
        currentOffset: Float,
        delta: Float,
        maxOverscrollPx: Float,
        initialDragFactor: Float = DefaultInitialDragFactor
    ): Float {
        if (maxOverscrollPx <= 0f || delta == 0f) return currentOffset
        val c = initialDragFactor.coerceIn(0.05f, 1f)
        val direction = sign(delta)

        // If offset is currently opposite to pull direction, caller should absorb first via onPreScroll,
        // but clamp gracefully if invoked directly.
        if (currentOffset != 0f && sign(currentOffset) != direction) {
            val reduced = currentOffset + delta
            if (sign(reduced) == sign(currentOffset) || reduced == 0f) {
                return reduced
            }
            return applyProgressiveDrag(
                currentOffset = 0f,
                delta = reduced,
                maxOverscrollPx = maxOverscrollPx,
                initialDragFactor = c
            )
        }

        val currentAbs = abs(currentOffset).coerceAtMost(maxOverscrollPx * 0.998f)
        val rawCurrent = (maxOverscrollPx * currentAbs) / (c * (maxOverscrollPx - currentAbs))
        val rawNext = rawCurrent + abs(delta)
        val nextAbs = (maxOverscrollPx * (c * rawNext)) / (c * rawNext + maxOverscrollPx)
        return direction * nextAbs.coerceIn(0f, maxOverscrollPx)
    }

    /**
     * Computes a bounded peak overshoot target for an unconsumed boundary fling velocity.
     */
    fun computeFlingOvershootTarget(
        currentOffset: Float,
        velocityPxPerSec: Float,
        maxOverscrollPx: Float,
        initialDragFactor: Float = DefaultInitialDragFactor,
        velocityScale: Float = DefaultOvershootVelocityScale
    ): Float {
        if (maxOverscrollPx <= 0f || velocityPxPerSec == 0f) return currentOffset
        val impulsePx = velocityPxPerSec * velocityScale
        val rawCombined = applyProgressiveDrag(
            currentOffset = currentOffset,
            delta = impulsePx,
            maxOverscrollPx = maxOverscrollPx,
            initialDragFactor = initialDragFactor
        )
        val peakCap = maxOverscrollPx * MaxFlingOvershootRatio
        return rawCombined.coerceIn(-peakCap, peakCap)
    }
}

@Stable
class ElasticOverscrollState(
    private val orientation: Orientation,
    private val scope: CoroutineScope,
    val maxOverscrollPx: Float,
    val minFlingOvershootVelocityPx: Float,
    var enabled: Boolean = true,
    var allowStartEdge: Boolean = true,
    var allowEndEdge: Boolean = true
) {
    var offsetPx by mutableFloatStateOf(0f)
        private set

    internal var isPointerDown: Boolean = false
        private set

    private var activeAnimationJob: Job? = null

    val isAnimating: Boolean
        get() = activeAnimationJob?.isActive == true

    private fun isDirectionAllowed(deltaOrVel: Float): Boolean {
        if (deltaOrVel > 0f) return allowStartEdge
        if (deltaOrVel < 0f) return allowEndEdge
        return false
    }

    internal fun cancelAnimation() {
        activeAnimationJob?.cancel()
        activeAnimationJob = null
    }

    /**
     * Called immediately when a pointer touches down so any active spring/overshoot bounce
     * is "caught" smoothly right at its current visual offset.
     */
    fun onTouchDown() {
        isPointerDown = true
        cancelAnimation()
    }

    /**
     * Called when all pointers release. Ensures any stretched offset returns smoothly to rest
     * even if the child scrollable doesn't trigger a fling callback.
     */
    fun onTouchRelease() {
        isPointerDown = false
        if (!enabled) {
            snapToZero()
            return
        }
        if (abs(offsetPx) > ElasticOverscrollPhysics.RestEpsilonPx && activeAnimationJob == null) {
            launchSpringToRest()
        } else if (abs(offsetPx) <= ElasticOverscrollPhysics.RestEpsilonPx) {
            snapToZero()
        }
    }

    fun snapToZero() {
        cancelAnimation()
        offsetPx = 0f
    }

    private fun launchSpringToRest() {
        val start = offsetPx
        if (abs(start) <= ElasticOverscrollPhysics.RestEpsilonPx) {
            snapToZero()
            return
        }
        cancelAnimation()
        activeAnimationJob = scope.launch {
            try {
                val anim = Animatable(start)
                anim.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = 0.88f,
                        stiffness = 380f
                    )
                ) {
                    offsetPx = value
                }
                offsetPx = 0f
            } catch (e: CancellationException) {
                throw e
            } finally {
                if (activeAnimationJob === coroutineContext[Job]) {
                    activeAnimationJob = null
                }
            }
        }
    }

    private fun launchFlingOvershoot(remainingVelocity: Float) {
        val start = offsetPx
        val peak = ElasticOverscrollPhysics.computeFlingOvershootTarget(
            currentOffset = start,
            velocityPxPerSec = remainingVelocity,
            maxOverscrollPx = maxOverscrollPx
        )
        if (abs(peak) <= ElasticOverscrollPhysics.RestEpsilonPx) {
            launchSpringToRest()
            return
        }
        val overshootDistance = abs(peak - start)
        val outDurationMs = ((overshootDistance / maxOverscrollPx.coerceAtLeast(1f)) * 55f + 55f)
            .roundToInt()
            .coerceIn(55, 110)

        cancelAnimation()
        activeAnimationJob = scope.launch {
            try {
                val anim = Animatable(start)
                if (overshootDistance > 1f) {
                    anim.animateTo(
                        targetValue = peak,
                        animationSpec = tween(
                            durationMillis = outDurationMs,
                            easing = OvershootOutEasing
                        )
                    ) {
                        offsetPx = value
                    }
                }
                anim.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = 0.88f,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) {
                    offsetPx = value
                }
                offsetPx = 0f
            } catch (e: CancellationException) {
                throw e
            } finally {
                if (activeAnimationJob === coroutineContext[Job]) {
                    activeAnimationJob = null
                }
            }
        }
    }

    private fun extractAxis(offset: Offset): Float =
        if (orientation == Orientation.Vertical) offset.y else offset.x

    private fun packAxis(value: Float): Offset =
        if (orientation == Orientation.Vertical) Offset(0f, value) else Offset(value, 0f)

    private fun extractAxis(velocity: Velocity): Float =
        if (orientation == Orientation.Vertical) velocity.y else velocity.x

    private fun packVelocity(value: Float): Velocity =
        if (orientation == Orientation.Vertical) Velocity(0f, value) else Velocity(value, 0f)

    val nestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (!enabled) {
                if (offsetPx != 0f) snapToZero()
                return Offset.Zero
            }
            if (source != NestedScrollSource.UserInput) return Offset.Zero

            val delta = extractAxis(available)
            if (delta == 0f || offsetPx == 0f) return Offset.Zero

            // Opposite-direction drag absorbs current elastic stretch 1:1 before normal scrolling resumes.
            val current = offsetPx
            if ((current > 0f && delta < 0f) || (current < 0f && delta > 0f)) {
                cancelAnimation()
                val consumedAxis = if (current > 0f) {
                    maxOf(delta, -current)
                } else {
                    minOf(delta, -current)
                }
                val next = current + consumedAxis
                offsetPx = if (abs(next) <= ElasticOverscrollPhysics.RestEpsilonPx) 0f else next
                return packAxis(consumedAxis)
            }
            return Offset.Zero
        }

        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource
        ): Offset {
            if (!enabled) return Offset.Zero
            if (source != NestedScrollSource.UserInput) return Offset.Zero

            val remaining = extractAxis(available)
            if (remaining == 0f) return Offset.Zero
            if (offsetPx == 0f && !isDirectionAllowed(remaining)) return Offset.Zero
            if (offsetPx > 0f && !allowStartEdge && remaining > 0f) return Offset.Zero
            if (offsetPx < 0f && !allowEndEdge && remaining < 0f) return Offset.Zero

            cancelAnimation()
            offsetPx = ElasticOverscrollPhysics.applyProgressiveDrag(
                currentOffset = offsetPx,
                delta = remaining,
                maxOverscrollPx = maxOverscrollPx
            )
            return packAxis(remaining)
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            if (!enabled) {
                if (offsetPx != 0f) snapToZero()
                return Velocity.Zero
            }

            val remainingVel = extractAxis(available)
            val current = offsetPx
            val sameDirectionAsStretch = current == 0f || sign(remainingVel) == sign(current)
            val edgeAllowed = (current != 0f) || isDirectionAllowed(remainingVel)

            return if (abs(remainingVel) >= minFlingOvershootVelocityPx && sameDirectionAsStretch && edgeAllowed) {
                launchFlingOvershoot(remainingVel)
                packVelocity(remainingVel)
            } else if (abs(current) > ElasticOverscrollPhysics.RestEpsilonPx) {
                if (!isAnimating) {
                    launchSpringToRest()
                }
                Velocity.Zero
            } else {
                snapToZero()
                Velocity.Zero
            }
        }
    }
}

@Composable
fun rememberElasticOverscrollState(
    orientation: Orientation,
    maxOverscroll: Dp = if (orientation == Orientation.Vertical) 52.dp else 32.dp,
    minFlingOvershootVelocity: Dp = 180.dp,
    enabled: Boolean = !rememberPrefersReducedMotion(),
    allowStartEdge: Boolean = true,
    allowEndEdge: Boolean = true
): ElasticOverscrollState {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val maxPx = with(density) { maxOverscroll.toPx() }
    val minVelPx = with(density) { minFlingOvershootVelocity.toPx() }

    val state = remember(orientation, scope, maxPx, minVelPx) {
        ElasticOverscrollState(
            orientation = orientation,
            scope = scope,
            maxOverscrollPx = maxPx,
            minFlingOvershootVelocityPx = minVelPx,
            enabled = enabled,
            allowStartEdge = allowStartEdge,
            allowEndEdge = allowEndEdge
        )
    }
    state.enabled = enabled
    state.allowStartEdge = allowStartEdge
    state.allowEndEdge = allowEndEdge

    DisposableEffect(state) {
        onDispose { state.cancelAnimation() }
    }
    return state
}

/**
 * Adds elastic touch interruption + nested scroll wiring + GPU `graphicsLayer` translation
 * directly to a `LazyColumn`, `LazyRow`, or `LazyVerticalGrid`.
 * Pair its immediate parent viewport with [Modifier.clipVerticalViewport] or [Modifier.clipHorizontalViewport]
 * so stretched items stay bounded without clipping Neo-Brutalist shadows.
 */
fun Modifier.elasticOverscroll(
    orientation: Orientation,
    maxOverscroll: Dp = if (orientation == Orientation.Vertical) 52.dp else 32.dp,
    enabled: Boolean? = null
): Modifier = composed {
    val resolvedEnabled = enabled ?: !rememberPrefersReducedMotion()
    val state = rememberElasticOverscrollState(
        orientation = orientation,
        maxOverscroll = maxOverscroll,
        enabled = resolvedEnabled
    )
    this
        .elasticOverscrollConnection(state)
        .elasticOverscrollLayer(state, orientation)
}

/**
 * Drop-in replacement for `Modifier.verticalScroll(scrollState)` with elastic rubber-band overscroll.
 * Applies `nestedScroll` + touch-catch outside `.verticalScroll` and applies `graphicsLayer` inside
 * `.verticalScroll` so Compose's scrollable container bounds clip cleanly without cutting card shadows.
 */
fun Modifier.elasticVerticalScroll(
    state: ScrollState,
    maxOverscroll: Dp = 52.dp,
    enabled: Boolean? = null
): Modifier = composed {
    val resolvedEnabled = enabled ?: !rememberPrefersReducedMotion()
    val overscrollState = rememberElasticOverscrollState(
        orientation = Orientation.Vertical,
        maxOverscroll = maxOverscroll,
        enabled = resolvedEnabled
    )
    this
        .elasticOverscrollConnection(overscrollState)
        .verticalScroll(state)
        .elasticOverscrollLayer(overscrollState, Orientation.Vertical)
}

/**
 * Drop-in replacement for `Modifier.horizontalScroll(scrollState)` with elastic rubber-band overscroll.
 */
fun Modifier.elasticHorizontalScroll(
    state: ScrollState,
    maxOverscroll: Dp = 32.dp,
    enabled: Boolean? = null
): Modifier = composed {
    val resolvedEnabled = enabled ?: !rememberPrefersReducedMotion()
    val overscrollState = rememberElasticOverscrollState(
        orientation = Orientation.Horizontal,
        maxOverscroll = maxOverscroll,
        enabled = resolvedEnabled
    )
    this
        .elasticOverscrollConnection(overscrollState)
        .horizontalScroll(state)
        .elasticOverscrollLayer(overscrollState, Orientation.Horizontal)
}

fun Modifier.elasticOverscrollConnection(state: ElasticOverscrollState): Modifier =
    this
        .nestedScroll(state.nestedScrollConnection)
        .pointerInput(state) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                state.onTouchDown()
                do {
                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                } while (event.changes.any { it.pressed })
                state.onTouchRelease()
            }
        }

fun Modifier.elasticOverscrollLayer(
    state: ElasticOverscrollState,
    orientation: Orientation
): Modifier = this.graphicsLayer {
    if (orientation == Orientation.Vertical) {
        translationY = state.offsetPx
    } else {
        translationX = state.offsetPx
    }
}

fun Modifier.clipVerticalViewport(): Modifier = clip(VerticalViewportClipShape)

fun Modifier.clipHorizontalViewport(): Modifier = clip(HorizontalViewportClipShape)
