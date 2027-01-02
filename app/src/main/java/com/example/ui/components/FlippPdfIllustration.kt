package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint as ComposePaint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.rememberPrefersReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

// =================================================================================================
// 1. ANIMATION STATE MACHINE (SEPARATED FROM DRAWING LOGIC)
// =================================================================================================

@Stable
private class FlippPdfAnimationState(
    cardCount: Int,
    sparkleCount: Int
) {
    val centralScale = Animatable(1f)
    val cardProgress: List<Animatable<Float, *>> = List(cardCount) { Animatable(1f) }
    val sparkleProgress: List<Animatable<Float, *>> = List(sparkleCount) { Animatable(1f) }
    val orbitMorph = Animatable(0f)
    val orbitAngleDeg = Animatable(0f)
    var entranceCompleted by mutableStateOf(false)
}

@Composable
private fun rememberFlippPdfAnimationState(
    enableAnimation: Boolean,
    enableOrbit: Boolean,
    isVisible: Boolean,
    playEntranceOnStart: Boolean,
    replayKey: Any,
    onEntranceCompleted: () -> Unit
): FlippPdfAnimationState {
    val isInspection = LocalInspectionMode.current
    val systemReducedMotion = rememberPrefersReducedMotion()
    val reducedMotion = !isInspection && systemReducedMotion

    val lifecycleOwner = LocalLifecycleOwner.current
    var isLifecycleStarted by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> isLifecycleStarted = true
                Lifecycle.Event.ON_STOP -> isLifecycleStarted = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val effectiveVisible = isVisible && isLifecycleStarted
    val latestOnEntranceCompleted by rememberUpdatedState(onEntranceCompleted)
    val shouldPlayEntrance = remember(replayKey) { playEntranceOnStart }

    val state = remember {
        FlippPdfAnimationState(
            cardCount = TOOL_CARD_SPECS.size,
            sparkleCount = SPARKLE_SPECS.size
        )
    }

    LaunchedEffect(replayKey, shouldPlayEntrance, enableAnimation, reducedMotion) {
        if (!enableAnimation || reducedMotion || !shouldPlayEntrance) {
            state.centralScale.snapTo(1f)
            state.cardProgress.forEach { it.snapTo(1f) }
            state.sparkleProgress.forEach { it.snapTo(1f) }
            state.orbitMorph.snapTo(0f)
            state.orbitAngleDeg.snapTo(0f)
            state.entranceCompleted = true
            if (shouldPlayEntrance) {
                latestOnEntranceCompleted()
            }
            return@LaunchedEffect
        }

        state.entranceCompleted = false
        state.orbitMorph.snapTo(0f)
        state.orbitAngleDeg.snapTo(0f)
        state.cardProgress.forEach { it.snapTo(0f) }
        state.sparkleProgress.forEach { it.snapTo(0f) }
        state.centralScale.snapTo(FlippPdfMetrics.INITIAL_CENTRAL_SCALE)

        delay(FlippPdfMetrics.PHASE_1_HOLD_MS)

        state.centralScale.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = FlippPdfMetrics.PHASE_2_ZOOM_OUT_MS,
                easing = FlippPdfMetrics.ZoomOutEasing
            )
        )

        val cardJobs = state.cardProgress.mapIndexed { index, animatable ->
            launch {
                delay(index * FlippPdfMetrics.PHASE_3_STAGGER_MS)
                animatable.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = FlippPdfMetrics.PHASE_3_CARD_DURATION_MS,
                        easing = FlippPdfMetrics.CardEmergeEasing
                    )
                )
            }
        }

        val sparkleJobs = state.sparkleProgress.mapIndexed { index, animatable ->
            launch {
                delay((TOOL_CARD_SPECS.size * FlippPdfMetrics.PHASE_3_STAGGER_MS) / 2 + index * 110L)
                animatable.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = FlippPdfMetrics.PHASE_3_SPARKLE_DURATION_MS,
                        easing = FlippPdfMetrics.CardEmergeEasing
                    )
                )
            }
        }

        cardJobs.forEach { it.join() }
        sparkleJobs.forEach { it.join() }
        state.entranceCompleted = true
        latestOnEntranceCompleted()
    }

    LaunchedEffect(
        state.entranceCompleted,
        enableAnimation,
        enableOrbit,
        effectiveVisible,
        reducedMotion,
        replayKey
    ) {
        if (!state.entranceCompleted) return@LaunchedEffect

        if (reducedMotion || !enableAnimation) {
            state.orbitMorph.snapTo(0f)
            return@LaunchedEffect
        }

        if (!effectiveVisible) {
            return@LaunchedEffect
        }

        if (enableOrbit) {
            if (state.orbitMorph.value < 0.999f) {
                launch {
                    state.orbitMorph.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = FlippPdfMetrics.PHASE_4_ORBIT_BLEND_MS,
                            easing = FastOutSlowInEasing
                        )
                    )
                }
            }

            val startAngle = state.orbitAngleDeg.value % 360f
            state.orbitAngleDeg.snapTo(startAngle)
            state.orbitAngleDeg.animateTo(
                targetValue = startAngle + 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = FlippPdfMetrics.PHASE_4_ORBIT_PERIOD_MS,
                        easing = LinearEasing
                    ),
                    repeatMode = RepeatMode.Restart
                )
            )
        } else if (state.orbitMorph.value > 0.001f) {
            state.orbitMorph.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing)
            )
        }
    }

    return state
}

// =================================================================================================
// 2. PUBLIC REUSABLE JETPACK COMPOSE COMPONENT
// =================================================================================================

/**
 * Native Jetpack Compose recreation of the Flipp PDF neo-brutalist illustration with its
 * four-phase choreography:
 * 1. Enlarged central PDF document (surrounding cards hidden).
 * 2. Smooth central PDF zoom-out to reference scale.
 * 3. Staggered emergence of all eight surrounding tool cards from behind the central document.
 * 4. Continuous, slow circular orbit around the stationary central PDF with upright cards.
 */
@Composable
fun FlippPdfIllustration(
    modifier: Modifier = Modifier,
    size: Dp = 320.dp,
    enableAnimation: Boolean = true,
    enableOrbit: Boolean = true,
    isVisible: Boolean = true,
    playEntranceOnStart: Boolean = true,
    replayKey: Any = Unit,
    onEntranceCompleted: () -> Unit = {}
) {
    val drawingCache = remember { FlippPdfDrawingCache() }
    val atlasCache = remember { FlippPdfSpriteAtlasCache() }
    val animState = rememberFlippPdfAnimationState(
        enableAnimation = enableAnimation,
        enableOrbit = enableOrbit,
        isVisible = isVisible,
        playEntranceOnStart = playEntranceOnStart,
        replayKey = replayKey,
        onEntranceCompleted = onEntranceCompleted
    )

    val resolvedSizeModifier = if (size.isSpecified) {
        modifier.then(Modifier.size(size))
    } else {
        modifier
    }

    Box(
        modifier = resolvedSizeModifier
            .semantics {
                contentDescription =
                    "Flipp PDF tools illustration with central PDF document and eight surrounding tool icons"
            }
    ) {
        // Layer 1 & 2: Animated surrounding 8 tool cards and 2 sparkles.
        Canvas(modifier = Modifier.matchParentSize()) {
            withIllustrationViewport(atlasCache, drawingCache) { atlas, uniformScale, originX, originY ->
                val orbitBlend = animState.orbitMorph.value
                val orbitDeltaDeg = animState.orbitAngleDeg.value
                val scaleRatio = uniformScale / atlas.exactScale

                for (index in TOOL_CARD_SPECS.indices) {
                    val spec = TOOL_CARD_SPECS[index]
                    val progress = animState.cardProgress[index].value
                    if (progress <= 0.001f) continue

                    val activeRadius = lerpFloat(spec.refRadius, FlippPdfMetrics.ORBIT_RADIUS, orbitBlend)
                    val baseAngleDeg = lerpAngleDeg(spec.refAngleDeg, spec.orbitAngleDeg, orbitBlend)
                    val currentAngleRad = ((baseAngleDeg + orbitDeltaDeg) * PI / 180.0)

                    val targetX = FlippPdfMetrics.CENTER + (activeRadius * cos(currentAngleRad)).toFloat()
                    val targetY = FlippPdfMetrics.CENTER + (activeRadius * sin(currentAngleRad)).toFloat()

                    val startX = FlippPdfMetrics.CENTER + spec.refOffsetX * 0.08f
                    val startY = FlippPdfMetrics.CENTER + spec.refOffsetY * 0.08f + FlippPdfMetrics.EMERGE_VERTICAL_DROP

                    val currentX = lerpFloat(startX, targetX, progress)
                    val currentY = lerpFloat(startY, targetY, progress)
                    val cardScale = lerpFloat(FlippPdfMetrics.EMERGE_START_SCALE, 1f, progress)

                    drawSpriteQuad(
                        image = atlas.cardSprites[index],
                        drawLeft = originX + (currentX + FlippPdfSpriteBounds.CARD_LEFT * cardScale) * uniformScale,
                        drawTop = originY + (currentY + FlippPdfSpriteBounds.CARD_TOP * cardScale) * uniformScale,
                        quadScale = cardScale * scaleRatio,
                        paint = drawingCache.spritePaint
                    )
                }

                for (index in SPARKLE_SPECS.indices) {
                    val spec = SPARKLE_SPECS[index]
                    val progress = animState.sparkleProgress[index].value
                    if (progress <= 0.001f) continue

                    val activeRadius = lerpFloat(spec.refRadius, spec.orbitRadius, orbitBlend)
                    val baseAngleDeg = lerpAngleDeg(spec.refAngleDeg, spec.orbitAngleDeg, orbitBlend)
                    val currentAngleRad = ((baseAngleDeg + orbitDeltaDeg) * PI / 180.0)

                    val sx = FlippPdfMetrics.CENTER + (activeRadius * cos(currentAngleRad)).toFloat()
                    val sy = FlippPdfMetrics.CENTER + (activeRadius * sin(currentAngleRad)).toFloat() +
                        lerpFloat(24f, 0f, progress)

                    drawSpriteQuad(
                        image = atlas.sparkleSprites[index],
                        drawLeft = originX + (sx - FlippPdfSpriteBounds.SPARKLE_HALF * progress) * uniformScale,
                        drawTop = originY + (sy - FlippPdfSpriteBounds.SPARKLE_HALF * progress) * uniformScale,
                        quadScale = progress * scaleRatio,
                        paint = drawingCache.spritePaint
                    )
                }
            }
        }

        // Layer 3: Stationary dominant central PDF document in an independent RenderNode/Draw scope.
        Canvas(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer()
        ) {
            withIllustrationViewport(atlasCache, drawingCache) { atlas, uniformScale, originX, originY ->
                val centralDocScale = animState.centralScale.value
                drawSpriteQuad(
                    image = atlas.centralPdfSprite,
                    drawLeft = originX + (FlippPdfMetrics.CENTER + FlippPdfSpriteBounds.CENTRAL_LEFT * centralDocScale) * uniformScale,
                    drawTop = originY + (FlippPdfMetrics.CENTER + FlippPdfSpriteBounds.CENTRAL_TOP * centralDocScale) * uniformScale,
                    quadScale = centralDocScale * (uniformScale / atlas.exactScale),
                    paint = drawingCache.spritePaint
                )
            }
        }
    }
}

private inline fun DrawScope.withIllustrationViewport(
    atlasCache: FlippPdfSpriteAtlasCache,
    drawingCache: FlippPdfDrawingCache,
    block: DrawScope.(
        atlas: FlippPdfSpriteAtlas,
        uniformScale: Float,
        originX: Float,
        originY: Float
    ) -> Unit
) {
    val minDimension = min(size.width, size.height)
    if (minDimension <= 1f) return
    val uniformScale = minDimension / FlippPdfMetrics.VIRTUAL_SIZE
    val originX = (size.width - FlippPdfMetrics.VIRTUAL_SIZE * uniformScale) / 2f
    val originY = (size.height - FlippPdfMetrics.VIRTUAL_SIZE * uniformScale) / 2f
    val atlas = atlasCache.obtain(
        minDimensionPx = minDimension,
        uniformScale = uniformScale,
        drawingCache = drawingCache,
        density = this,
        layoutDirection = layoutDirection
    )
    block(atlas, uniformScale, originX, originY)
}

private fun DrawScope.drawSpriteQuad(
    image: ImageBitmap,
    drawLeft: Float,
    drawTop: Float,
    quadScale: Float,
    paint: ComposePaint
) {
    if (quadScale in 0.999f..1.001f) {
        drawContext.canvas.drawImage(
            image = image,
            topLeftOffset = Offset(drawLeft, drawTop),
            paint = paint
        )
    } else {
        translate(left = drawLeft, top = drawTop) {
            scale(scale = quadScale, pivot = Offset.Zero) {
                drawContext.canvas.drawImage(
                    image = image,
                    topLeftOffset = Offset.Zero,
                    paint = paint
                )
            }
        }
    }
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

private fun lerpAngleDeg(startDeg: Float, targetDeg: Float, fraction: Float): Float {
    var delta = (targetDeg - startDeg) % 360f
    if (delta > 180f) delta -= 360f
    if (delta <= -180f) delta += 360f
    return startDeg + delta * fraction
}
