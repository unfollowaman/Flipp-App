package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScrollModifierNode
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.modifier.ModifierLocalMap
import androidx.compose.ui.modifier.ModifierLocalModifierNode
import androidx.compose.ui.modifier.modifierLocalMapOf
import androidx.compose.ui.modifier.modifierLocalOf
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.example.ui.theme.prefersReducedMotion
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
private val DefaultMinFlingVelocity = 180.dp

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
    orientation: Orientation,
    private val scope: CoroutineScope,
    maxOverscrollPx: Float,
    minFlingOvershootVelocityPx: Float,
    var enabled: Boolean = true,
    var allowStartEdge: Boolean = true,
    var allowEndEdge: Boolean = true
) {
    internal var orientation: Orientation = orientation
    var maxOverscrollPx: Float = maxOverscrollPx
        internal set
    var minFlingOvershootVelocityPx: Float = minFlingOvershootVelocityPx
        internal set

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

private class ElasticOverscrollStateHolder {
    var state: ElasticOverscrollState? = null
}

private val ModifierLocalElasticOverscrollHolder = modifierLocalOf { ElasticOverscrollStateHolder() }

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
 * Adds elastic touch interruption + nested scroll wiring + GPU layer translation
 * directly to a `LazyColumn`, `LazyRow`, or `LazyVerticalGrid` via a zero-overhead `Modifier.Node`.
 */
fun Modifier.elasticOverscroll(
    orientation: Orientation,
    maxOverscroll: Dp = if (orientation == Orientation.Vertical) 52.dp else 32.dp,
    enabled: Boolean? = null
): Modifier = this.then(ElasticOverscrollElement(orientation, maxOverscroll, enabled))

/**
 * Drop-in replacement for `Modifier.verticalScroll(scrollState)` with elastic rubber-band overscroll.
 * Applies nested scroll + touch-catch outside `.verticalScroll` and translates inside `.verticalScroll`
 * using `ModifierLocalModifierNode` with zero `Modifier.composed` allocations.
 */
fun Modifier.elasticVerticalScroll(
    state: ScrollState,
    maxOverscroll: Dp = 52.dp,
    enabled: Boolean? = null
): Modifier = this
    .then(ElasticConnectionElement(Orientation.Vertical, maxOverscroll, enabled))
    .verticalScroll(state)
    .then(ElasticProvidedLayerElement(Orientation.Vertical))

/**
 * Drop-in replacement for `Modifier.horizontalScroll(scrollState)` with elastic rubber-band overscroll.
 */
fun Modifier.elasticHorizontalScroll(
    state: ScrollState,
    maxOverscroll: Dp = 32.dp,
    enabled: Boolean? = null
): Modifier = this
    .then(ElasticConnectionElement(Orientation.Horizontal, maxOverscroll, enabled))
    .horizontalScroll(state)
    .then(ElasticProvidedLayerElement(Orientation.Horizontal))

fun Modifier.elasticOverscrollConnection(state: ElasticOverscrollState): Modifier =
    this.then(ExplicitElasticConnectionElement(state))

fun Modifier.elasticOverscrollLayer(
    state: ElasticOverscrollState,
    orientation: Orientation
): Modifier = this.then(ExplicitElasticLayerElement(state, orientation))

fun Modifier.clipVerticalViewport(): Modifier = clip(VerticalViewportClipShape)

fun Modifier.clipHorizontalViewport(): Modifier = clip(HorizontalViewportClipShape)

// -----------------------------------------------------------------------------
// Modifier.Node Implementations
// -----------------------------------------------------------------------------

private data class ElasticOverscrollElement(
    val orientation: Orientation,
    val maxOverscroll: Dp,
    val enabled: Boolean?
) : ModifierNodeElement<ElasticOverscrollNode>() {
    override fun create(): ElasticOverscrollNode = ElasticOverscrollNode(orientation, maxOverscroll, enabled)

    override fun update(node: ElasticOverscrollNode) {
        node.updateParams(orientation, maxOverscroll, enabled)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "elasticOverscroll"
        properties["orientation"] = orientation
        properties["maxOverscroll"] = maxOverscroll
        properties["enabled"] = enabled
    }
}

private class ElasticOverscrollNode(
    private var orientation: Orientation,
    private var maxOverscroll: Dp,
    private var enabledOverride: Boolean?
) : DelegatingNode(),
    CompositionLocalConsumerModifierNode,
    LayoutModifierNode,
    PointerInputModifierNode {

    private var state: ElasticOverscrollState? = null
    private var nestedScrollDelegate: DelegatableNode? = null
    private var isTouching: Boolean = false

    override fun onAttach() {
        val density = currentValueOf(LocalDensity)
        val context = currentValueOf(LocalContext)
        val maxPx = with(density) { maxOverscroll.toPx() }
        val minVelPx = with(density) { DefaultMinFlingVelocity.toPx() }
        val resolvedEnabled = enabledOverride ?: !prefersReducedMotion(context)
        val created = ElasticOverscrollState(
            orientation = orientation,
            scope = coroutineScope,
            maxOverscrollPx = maxPx,
            minFlingOvershootVelocityPx = minVelPx,
            enabled = resolvedEnabled
        )
        state = created
        nestedScrollDelegate = delegate(nestedScrollModifierNode(created.nestedScrollConnection, dispatcher = null))
    }

    fun updateParams(orientation: Orientation, maxOverscroll: Dp, enabledOverride: Boolean?) {
        this.orientation = orientation
        this.maxOverscroll = maxOverscroll
        this.enabledOverride = enabledOverride
        val activeState = state ?: return
        if (!isAttached) return
        val density = currentValueOf(LocalDensity)
        val context = currentValueOf(LocalContext)
        activeState.orientation = orientation
        activeState.maxOverscrollPx = with(density) { maxOverscroll.toPx() }
        activeState.minFlingOvershootVelocityPx = with(density) { DefaultMinFlingVelocity.toPx() }
        val resolvedEnabled = enabledOverride ?: !prefersReducedMotion(context)
        activeState.enabled = resolvedEnabled
        if (!resolvedEnabled && activeState.offsetPx != 0f) {
            activeState.snapToZero()
        }
    }

    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize
    ) {
        if (pass != PointerEventPass.Initial) return
        val anyPressed = pointerEvent.changes.any { it.pressed }
        if (!isTouching && anyPressed) {
            isTouching = true
            state?.onTouchDown()
        } else if (isTouching && !anyPressed) {
            isTouching = false
            state?.onTouchRelease()
        }
    }

    override fun onCancelPointerInput() {
        if (isTouching) {
            isTouching = false
            state?.onTouchRelease()
        }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            val activeState = state
            val activeOrientation = orientation
            placeable.placeRelativeWithLayer(0, 0) {
                val offset = activeState?.offsetPx ?: 0f
                if (activeOrientation == Orientation.Vertical) {
                    translationY = offset
                } else {
                    translationX = offset
                }
            }
        }
    }

    override fun onDetach() {
        isTouching = false
        state?.cancelAnimation()
        nestedScrollDelegate?.let { undelegate(it) }
        nestedScrollDelegate = null
        state = null
    }
}

private data class ElasticConnectionElement(
    val orientation: Orientation,
    val maxOverscroll: Dp,
    val enabled: Boolean?
) : ModifierNodeElement<ElasticConnectionNode>() {
    override fun create(): ElasticConnectionNode = ElasticConnectionNode(orientation, maxOverscroll, enabled)

    override fun update(node: ElasticConnectionNode) {
        node.updateParams(orientation, maxOverscroll, enabled)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "elasticOverscrollConnection"
        properties["orientation"] = orientation
        properties["maxOverscroll"] = maxOverscroll
        properties["enabled"] = enabled
    }
}

private class ElasticConnectionNode(
    private var orientation: Orientation,
    private var maxOverscroll: Dp,
    private var enabledOverride: Boolean?
) : DelegatingNode(),
    CompositionLocalConsumerModifierNode,
    PointerInputModifierNode,
    ModifierLocalModifierNode {

    private val holder = ElasticOverscrollStateHolder()
    override val providedValues: ModifierLocalMap = modifierLocalMapOf(
        ModifierLocalElasticOverscrollHolder to holder
    )

    private var nestedScrollDelegate: DelegatableNode? = null
    private var isTouching: Boolean = false

    override fun onAttach() {
        val density = currentValueOf(LocalDensity)
        val context = currentValueOf(LocalContext)
        val maxPx = with(density) { maxOverscroll.toPx() }
        val minVelPx = with(density) { DefaultMinFlingVelocity.toPx() }
        val resolvedEnabled = enabledOverride ?: !prefersReducedMotion(context)
        val created = ElasticOverscrollState(
            orientation = orientation,
            scope = coroutineScope,
            maxOverscrollPx = maxPx,
            minFlingOvershootVelocityPx = minVelPx,
            enabled = resolvedEnabled
        )
        holder.state = created
        nestedScrollDelegate = delegate(nestedScrollModifierNode(created.nestedScrollConnection, dispatcher = null))
    }

    fun updateParams(orientation: Orientation, maxOverscroll: Dp, enabledOverride: Boolean?) {
        this.orientation = orientation
        this.maxOverscroll = maxOverscroll
        this.enabledOverride = enabledOverride
        val activeState = holder.state ?: return
        if (!isAttached) return
        val density = currentValueOf(LocalDensity)
        val context = currentValueOf(LocalContext)
        activeState.orientation = orientation
        activeState.maxOverscrollPx = with(density) { maxOverscroll.toPx() }
        activeState.minFlingOvershootVelocityPx = with(density) { DefaultMinFlingVelocity.toPx() }
        val resolvedEnabled = enabledOverride ?: !prefersReducedMotion(context)
        activeState.enabled = resolvedEnabled
        if (!resolvedEnabled && activeState.offsetPx != 0f) {
            activeState.snapToZero()
        }
    }

    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize
    ) {
        if (pass != PointerEventPass.Initial) return
        val anyPressed = pointerEvent.changes.any { it.pressed }
        if (!isTouching && anyPressed) {
            isTouching = true
            holder.state?.onTouchDown()
        } else if (isTouching && !anyPressed) {
            isTouching = false
            holder.state?.onTouchRelease()
        }
    }

    override fun onCancelPointerInput() {
        if (isTouching) {
            isTouching = false
            holder.state?.onTouchRelease()
        }
    }

    override fun onDetach() {
        isTouching = false
        holder.state?.cancelAnimation()
        nestedScrollDelegate?.let { undelegate(it) }
        nestedScrollDelegate = null
        holder.state = null
    }
}

private data class ElasticProvidedLayerElement(
    val orientation: Orientation
) : ModifierNodeElement<ElasticProvidedLayerNode>() {
    override fun create(): ElasticProvidedLayerNode = ElasticProvidedLayerNode(orientation)

    override fun update(node: ElasticProvidedLayerNode) {
        node.orientation = orientation
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "elasticProvidedLayer"
        properties["orientation"] = orientation
    }
}

private class ElasticProvidedLayerNode(
    var orientation: Orientation
) : Modifier.Node(), LayoutModifierNode, ModifierLocalModifierNode {
    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints
    ): MeasureResult {
        val holder = ModifierLocalElasticOverscrollHolder.current
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            val activeOrientation = orientation
            placeable.placeRelativeWithLayer(0, 0) {
                val offset = holder.state?.offsetPx ?: 0f
                if (activeOrientation == Orientation.Vertical) {
                    translationY = offset
                } else {
                    translationX = offset
                }
            }
        }
    }
}

private data class ExplicitElasticConnectionElement(
    val state: ElasticOverscrollState
) : ModifierNodeElement<ExplicitElasticConnectionNode>() {
    override fun create(): ExplicitElasticConnectionNode = ExplicitElasticConnectionNode(state)

    override fun update(node: ExplicitElasticConnectionNode) {
        node.updateState(state)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "elasticOverscrollConnection"
    }
}

private class ExplicitElasticConnectionNode(
    private var state: ElasticOverscrollState
) : DelegatingNode(), PointerInputModifierNode {
    private var nestedScrollDelegate: DelegatableNode? = null
    private var isTouching: Boolean = false

    override fun onAttach() {
        nestedScrollDelegate = delegate(nestedScrollModifierNode(state.nestedScrollConnection, dispatcher = null))
    }

    fun updateState(newState: ElasticOverscrollState) {
        if (state === newState) return
        isTouching = false
        state = newState
        if (isAttached) {
            nestedScrollDelegate?.let { undelegate(it) }
            nestedScrollDelegate = delegate(nestedScrollModifierNode(newState.nestedScrollConnection, dispatcher = null))
        }
    }

    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize
    ) {
        if (pass != PointerEventPass.Initial) return
        val anyPressed = pointerEvent.changes.any { it.pressed }
        if (!isTouching && anyPressed) {
            isTouching = true
            state.onTouchDown()
        } else if (isTouching && !anyPressed) {
            isTouching = false
            state.onTouchRelease()
        }
    }

    override fun onCancelPointerInput() {
        if (isTouching) {
            isTouching = false
            state.onTouchRelease()
        }
    }

    override fun onDetach() {
        isTouching = false
        nestedScrollDelegate?.let { undelegate(it) }
        nestedScrollDelegate = null
    }
}

private data class ExplicitElasticLayerElement(
    val state: ElasticOverscrollState,
    val orientation: Orientation
) : ModifierNodeElement<ExplicitElasticLayerNode>() {
    override fun create(): ExplicitElasticLayerNode = ExplicitElasticLayerNode(state, orientation)

    override fun update(node: ExplicitElasticLayerNode) {
        node.state = state
        node.orientation = orientation
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "elasticOverscrollLayer"
        properties["orientation"] = orientation
    }
}

private class ExplicitElasticLayerNode(
    var state: ElasticOverscrollState,
    var orientation: Orientation
) : Modifier.Node(), LayoutModifierNode {
    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            val activeState = state
            val activeOrientation = orientation
            placeable.placeRelativeWithLayer(0, 0) {
                val offset = activeState.offsetPx
                if (activeOrientation == Orientation.Vertical) {
                    translationY = offset
                } else {
                    translationX = offset
                }
            }
        }
    }
}
