package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BricolageGrotesqueFontFamily
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippMotion
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import com.example.ui.theme.ShadowPinkColor
import com.example.ui.theme.ToolIconBadgeBg
import com.example.ui.theme.ToolIconBadgeBorder
import com.example.ui.theme.rememberPrefersReducedMotion

/**
 * Core Candy Brutalism surface with crisp 2dp #111111 border, zero-blur hard-offset solid shadow
 * (supporting symmetric and asymmetric X/Y offsets for ink, pink, and lavender shadow tokens),
 * reduced-motion-aware keycap press-snap (`100ms`, `2dp` shift), and disabled state.
 */
@Composable
fun CandyShadowSurface(
    modifier: Modifier = Modifier,
    containerColor: Color = FlippTheme.colors.surfaceContainerLowest,
    borderColor: Color = MaterialTheme.colorScheme.outline,
    shadowColor: Color = FlippTheme.colors.shadow,
    shadowOffset: Dp = FlippShadow.Md,
    shadowOffsetX: Dp = shadowOffset,
    shadowOffsetY: Dp = shadowOffset,
    borderWidth: Dp = FlippBorders.Ui,
    shape: Shape = RoundedCornerShape(FlippRadius.Md),
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    testTag: String? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val reducedMotion = rememberPrefersReducedMotion()
    val effectiveBaseX = if (enabled) shadowOffsetX else FlippShadow.None
    val effectiveBaseY = if (enabled) shadowOffsetY else FlippShadow.None

    if (onClick != null) {
        val resolvedInteractionSource = interactionSource ?: remember { MutableInteractionSource() }
        val isPressed by resolvedInteractionSource.collectIsPressedAsState()
        val maxShift = maxOf(effectiveBaseX, effectiveBaseY)
        val pressShiftState = animateDpAsState(
            targetValue = if (enabled && isPressed) {
                FlippMotion.PressTranslation.coerceAtMost(maxShift)
            } else {
                0.dp
            },
            animationSpec = FlippMotion.pressSnapDpSpec(reducedMotion),
            label = "candyPressShift"
        )

        Box(
            modifier = modifier
                .alpha(if (enabled) 1f else 0.5f)
                .padding(end = shadowOffsetX, bottom = shadowOffsetY),
            propagateMinConstraints = true
        ) {
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        val shift = pressShiftState.value
                        translationX = shift.coerceAtMost(effectiveBaseX).toPx()
                        translationY = shift.coerceAtMost(effectiveBaseY).toPx()
                    }
                    .candyHardShadow(
                        shape = shape,
                        shadowColor = shadowColor,
                        baseOffsetX = effectiveBaseX,
                        baseOffsetY = effectiveBaseY,
                        enabled = enabled,
                        pressShiftState = pressShiftState
                    )
                    .then(if (!testTag.isNullOrEmpty()) Modifier.testTag(testTag) else Modifier)
                    .sizeIn(minWidth = FlippSpacing.MinTouchTarget, minHeight = FlippSpacing.MinTouchTarget)
                    .clip(shape)
                    .background(containerColor, shape)
                    .border(borderWidth, borderColor, shape)
                    .clickable(
                        enabled = enabled,
                        interactionSource = resolvedInteractionSource,
                        indication = null,
                        role = Role.Button,
                        onClickLabel = onClickLabel,
                        onClick = {
                            try {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            } catch (_: Exception) {
                            }
                            onClick()
                        }
                    ),
                propagateMinConstraints = true,
                content = content
            )
        }
    } else {
        Box(
            modifier = modifier
                .alpha(if (enabled) 1f else 0.5f)
                .padding(end = shadowOffsetX, bottom = shadowOffsetY),
            propagateMinConstraints = true
        ) {
            Box(
                modifier = Modifier
                    .candyHardShadow(
                        shape = shape,
                        shadowColor = shadowColor,
                        baseOffsetX = effectiveBaseX,
                        baseOffsetY = effectiveBaseY,
                        enabled = enabled,
                        pressShiftState = null
                    )
                    .then(if (!testTag.isNullOrEmpty()) Modifier.testTag(testTag) else Modifier)
                    .clip(shape)
                    .background(containerColor, shape)
                    .border(borderWidth, borderColor, shape),
                propagateMinConstraints = true,
                content = content
            )
        }
    }
}

internal fun Modifier.candyHardShadow(
    shape: Shape,
    shadowColor: Color,
    baseOffsetX: Dp,
    baseOffsetY: Dp,
    enabled: Boolean = true,
    pressShiftState: State<Dp>? = null
): Modifier = this.then(
    CandyHardShadowElement(
        shape = shape,
        shadowColor = shadowColor,
        baseOffsetX = baseOffsetX,
        baseOffsetY = baseOffsetY,
        enabled = enabled,
        pressShiftState = pressShiftState
    )
)

private data class CandyHardShadowElement(
    val shape: Shape,
    val shadowColor: Color,
    val baseOffsetX: Dp,
    val baseOffsetY: Dp,
    val enabled: Boolean,
    val pressShiftState: State<Dp>?
) : ModifierNodeElement<CandyHardShadowNode>() {
    override fun create(): CandyHardShadowNode = CandyHardShadowNode(
        shape = shape,
        shadowColor = shadowColor,
        baseOffsetX = baseOffsetX,
        baseOffsetY = baseOffsetY,
        enabled = enabled,
        pressShiftState = pressShiftState
    )

    override fun update(node: CandyHardShadowNode) {
        val changed = node.shape != shape ||
            node.shadowColor != shadowColor ||
            node.baseOffsetX != baseOffsetX ||
            node.baseOffsetY != baseOffsetY ||
            node.enabled != enabled ||
            node.pressShiftState !== pressShiftState
        node.shape = shape
        node.shadowColor = shadowColor
        node.baseOffsetX = baseOffsetX
        node.baseOffsetY = baseOffsetY
        node.enabled = enabled
        node.pressShiftState = pressShiftState
        if (changed) {
            node.invalidateDraw()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "candyHardShadow"
        properties["baseOffsetX"] = baseOffsetX
        properties["baseOffsetY"] = baseOffsetY
        properties["enabled"] = enabled
    }
}

private class CandyHardShadowNode(
    var shape: Shape,
    var shadowColor: Color,
    var baseOffsetX: Dp,
    var baseOffsetY: Dp,
    var enabled: Boolean,
    var pressShiftState: State<Dp>?
) : Modifier.Node(), DrawModifierNode {

    private var cachedOutline: Outline? = null
    private var lastSize: Size = Size.Unspecified
    private var lastLayoutDirection: LayoutDirection? = null
    private var lastDensity: Float = Float.NaN
    private var lastFontScale: Float = Float.NaN
    private var lastShape: Shape? = null

    private fun resolveOutline(scope: ContentDrawScope): Outline {
        val cached = cachedOutline
        if (cached != null &&
            lastSize == scope.size &&
            lastLayoutDirection == scope.layoutDirection &&
            lastDensity == scope.density &&
            lastFontScale == scope.fontScale &&
            lastShape == shape
        ) {
            return cached
        }
        return shape.createOutline(scope.size, scope.layoutDirection, scope).also { created ->
            cachedOutline = created
            lastSize = scope.size
            lastLayoutDirection = scope.layoutDirection
            lastDensity = scope.density
            lastFontScale = scope.fontScale
            lastShape = shape
        }
    }

    override fun ContentDrawScope.draw() {
        if (enabled && (baseOffsetX > 0.dp || baseOffsetY > 0.dp)) {
            val shift = pressShiftState?.value ?: 0.dp
            val residualX = if (baseOffsetX > 0.dp) {
                val pressX = shift.coerceAtMost(baseOffsetX)
                (baseOffsetX - pressX).coerceAtLeast(FlippShadow.PressedResidual.coerceAtMost(baseOffsetX))
            } else {
                FlippShadow.None
            }
            val residualY = if (baseOffsetY > 0.dp) {
                val pressY = shift.coerceAtMost(baseOffsetY)
                (baseOffsetY - pressY).coerceAtLeast(FlippShadow.PressedResidual.coerceAtMost(baseOffsetY))
            } else {
                FlippShadow.None
            }
            if (residualX > 0.dp || residualY > 0.dp) {
                val outline = resolveOutline(this)
                translate(left = residualX.toPx(), top = residualY.toPx()) {
                    drawOutline(outline = outline, color = shadowColor)
                }
            }
        }
        drawContent()
    }
}

/**
 * Circular Candy Brutalism icon button (`44dp` visual inside a guaranteed >= `48dp` clickable
 * touch target), adhering to Stitch rounded-full button geometry and `cb-shadow-sm` (3dp).
 */
@Composable
fun CandyIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = FlippTheme.colors.surfaceContainerLowest,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    shadowColor: Color = FlippTheme.colors.shadow,
    shadowOffset: Dp = FlippShadow.Sm,
    visualSize: Dp = 44.dp,
    shape: Shape = CircleShape,
    enabled: Boolean = true,
    testTag: String? = null
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = rememberPrefersReducedMotion()
    val pressShift by animateDpAsState(
        targetValue = if (enabled && isPressed) {
            FlippMotion.PressTranslation.coerceAtMost(shadowOffset)
        } else {
            0.dp
        },
        animationSpec = FlippMotion.pressSnapDpSpec(reducedMotion),
        label = "candyIconPress"
    )

    Box(
        modifier = modifier
            .sizeIn(minWidth = FlippSpacing.MinTouchTarget, minHeight = FlippSpacing.MinTouchTarget)
            .then(if (!testTag.isNullOrEmpty()) Modifier.testTag(testTag) else Modifier)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = {
                    try {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    } catch (_: Exception) {
                    }
                    onClick()
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        CandyShadowSurface(
            modifier = Modifier.graphicsLayer {
                translationX = pressShift.toPx()
                translationY = pressShift.toPx()
            },
            containerColor = containerColor,
            shadowColor = shadowColor,
            shadowOffset = (shadowOffset - pressShift).coerceAtLeast(0.dp),
            shape = shape,
            enabled = enabled
        ) {
            Box(
                modifier = Modifier.size(visualSize),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = contentColor,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

/**
 * Pill Candy Brutalism button (`rounded-full` / `CircleShape`), enforcing a true >= 48dp clickable
 * touch target while maintaining crisp visual pill proportions.
 */
@Composable
fun CandyPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    shadowColor: Color = FlippTheme.colors.shadow,
    shadowOffset: Dp = FlippShadow.Sm,
    visualHeight: Dp = 44.dp,
    enabled: Boolean = true,
    testTag: String? = null
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = rememberPrefersReducedMotion()
    val pressShift by animateDpAsState(
        targetValue = if (enabled && isPressed) {
            FlippMotion.PressTranslation.coerceAtMost(shadowOffset)
        } else {
            0.dp
        },
        animationSpec = FlippMotion.pressSnapDpSpec(reducedMotion),
        label = "candyPillPress"
    )

    Box(
        modifier = modifier
            .sizeIn(minHeight = FlippSpacing.MinTouchTarget)
            .then(if (!testTag.isNullOrEmpty()) Modifier.testTag(testTag) else Modifier)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = text,
                onClick = {
                    try {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    } catch (_: Exception) {
                    }
                    onClick()
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        CandyShadowSurface(
            modifier = Modifier.graphicsLayer {
                translationX = pressShift.toPx()
                translationY = pressShift.toPx()
            },
            containerColor = containerColor,
            shadowColor = shadowColor,
            shadowOffset = (shadowOffset - pressShift).coerceAtLeast(0.dp),
            shape = CircleShape,
            enabled = enabled
        ) {
            Row(
                modifier = Modifier
                    .sizeIn(minHeight = visualHeight)
                    .padding(horizontal = FlippSpacing.GutterMd, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXs, Alignment.CenterHorizontally)
            ) {
                if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = text,
                    style = if (visualHeight >= 40.dp) FlippTheme.typography.labelLg else FlippTheme.typography.labelMd,
                    color = contentColor,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                if (trailingIcon != null) {
                    Icon(
                        imageVector = trailingIcon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

/**
 * Candy Brutalism loading indicator: crisp #111111 ink ring with Candy Pink & Mint rotating arcs
 * and reduced-motion static fallback.
 */
@Composable
fun CandyLoadingSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp
) {
    val colors = FlippTheme.colors
    val reducedMotion = rememberPrefersReducedMotion()
    val angle = if (reducedMotion) {
        0f
    } else {
        val transition = rememberInfiniteTransition(label = "candySpinner")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "candySpinnerAngle"
        ).value
    }

    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = "Processing" }
    ) {
        val strokePx = 4.dp.toPx()
        val inset = strokePx / 2f
        val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
        val topLeft = Offset(inset, inset)

        drawArc(
            color = colors.outlineVariant,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx)
        )
        drawArc(
            color = colors.ink,
            startAngle = angle,
            sweepAngle = 120f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )
        drawArc(
            color = colors.candyPink,
            startAngle = angle + 145f,
            sweepAngle = 80f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )
        drawArc(
            color = colors.candyMint,
            startAngle = angle + 250f,
            sweepAngle = 80f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )
    }
}

/**
 * Signature 3-stroke pink comic spark accent (`16dp x 16dp`) used beside the Flipp wordmark.
 */
@Composable
fun CandyComicSpark(
    modifier: Modifier = Modifier,
    color: Color = FlippTheme.colors.shadowPink
) {
    Canvas(modifier = modifier.size(16.dp)) {
        val sx = size.width / 16f
        val sy = size.height / 16f
        val strokePx = 2f * sx
        drawLine(
            color = color,
            start = Offset(2f * sx, 5f * sy),
            end = Offset(7f * sx, 2f * sy),
            strokeWidth = strokePx,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(3f * sx, 9f * sy),
            end = Offset(10f * sx, 8f * sy),
            strokeWidth = strokePx,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(4f * sx, 13f * sy),
            end = Offset(9f * sx, 14f * sy),
            strokeWidth = strokePx,
            cap = StrokeCap.Round
        )
    }
}

/**
 * Flipp wordmark with 4dp #FF4D94 pink underline + comic spark accent.
 */
@Composable
fun FlippWordmark(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .then(
                if (onClick != null) {
                    Modifier
                        .sizeIn(minHeight = FlippSpacing.MinTouchTarget)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClickLabel = "Go to Home screen",
                            onClick = onClick
                        )
                } else {
                    Modifier
                }
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXs)
    ) {
        Column(modifier = Modifier.width(IntrinsicSize.Max)) {
            Text(
                text = "Flipp",
                style = FlippTheme.typography.headlineLg,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(FlippTheme.colors.shadowPink, CircleShape)
            )
        }
        CandyComicSpark(
            modifier = Modifier.offset(y = (-8).dp)
        )
    }
}

/**
 * Exact Stitch Candy Brutalism PDF Hero Illustration (`156dp x 156dp` reference viewport)
 * rendered natively in Compose Canvas with folded corner, motion marks, pink PDF badge, and cursor.
 */
@Composable
fun HeroPdfIllustration(
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    val strokeInk = InkColor

    Box(
        modifier = modifier
            .size(148.dp)
            .semantics { contentDescription = "PDF document illustration" },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val s = size.width / 156f

            // 1. Pink starburst behind top-left
            val starburst = Path().apply {
                moveTo(20f * s, 52f * s)
                lineTo(4f * s, 34f * s)
                lineTo(26f * s, 39f * s)
                lineTo(20f * s, 14f * s)
                lineTo(40f * s, 31f * s)
                lineTo(54f * s, 12f * s)
                lineTo(54f * s, 38f * s)
                close()
            }
            drawPath(path = starburst, color = colors.candyPink)

            // 2. Yellow 4-point sparkle top-right with ink outline
            val sparkle = Path().apply {
                moveTo(134f * s, 14f * s)
                lineTo(137.5f * s, 24.5f * s)
                lineTo(148f * s, 28f * s)
                lineTo(137.5f * s, 31.5f * s)
                lineTo(134f * s, 42f * s)
                lineTo(130.5f * s, 31.5f * s)
                lineTo(120f * s, 28f * s)
                lineTo(130.5f * s, 24.5f * s)
                close()
            }
            drawPath(path = sparkle, color = colors.candyYellow)
            drawPath(
                path = sparkle,
                color = strokeInk,
                style = Stroke(width = 2.4f * s, join = StrokeJoin.Round)
            )

            // 3. Black motion marks (right and bottom-left)
            drawLine(strokeInk, Offset(138f * s, 66f * s), Offset(150f * s, 61f * s), 2.8f * s, StrokeCap.Round)
            drawLine(strokeInk, Offset(140f * s, 76f * s), Offset(152f * s, 75f * s), 2.8f * s, StrokeCap.Round)
            drawLine(strokeInk, Offset(14f * s, 118f * s), Offset(24f * s, 113f * s), 2.8f * s, StrokeCap.Round)
            drawLine(strokeInk, Offset(18f * s, 128f * s), Offset(28f * s, 122f * s), 2.8f * s, StrokeCap.Round)

            // 4. Lavender backing sheet rotated -8 deg around (28, 34)
            rotate(degrees = -8f, pivot = Offset(28f * s, 34f * s)) {
                drawRoundRect(
                    color = colors.candyLavender,
                    topLeft = Offset(28f * s, 34f * s),
                    size = Size(80f * s, 100f * s),
                    cornerRadius = CornerRadius(12f * s, 12f * s)
                )
                drawRoundRect(
                    color = strokeInk,
                    topLeft = Offset(28f * s, 34f * s),
                    size = Size(80f * s, 100f * s),
                    cornerRadius = CornerRadius(12f * s, 12f * s),
                    style = Stroke(width = 3f * s)
                )
            }

            // 5. Main white PDF sheet with folded top-right corner rotated -8 deg
            rotate(degrees = -8f, pivot = Offset(40f * s, 24f * s)) {
                val sheetPath = Path().apply {
                    moveTo(50f * s, 24f * s)
                    lineTo(100f * s, 24f * s)
                    lineTo(120f * s, 44f * s)
                    lineTo(120f * s, 114f * s)
                    cubicTo(120f * s, 120.6f * s, 114.6f * s, 126f * s, 108f * s, 126f * s)
                    lineTo(50f * s, 126f * s)
                    cubicTo(43.4f * s, 126f * s, 38f * s, 120.6f * s, 38f * s, 114f * s)
                    lineTo(38f * s, 36f * s)
                    cubicTo(38f * s, 29.4f * s, 43.4f * s, 24f * s, 50f * s, 24f * s)
                    close()
                }
                drawPath(path = sheetPath, color = Color.White)
                drawPath(
                    path = sheetPath,
                    color = strokeInk,
                    style = Stroke(width = 3f * s, join = StrokeJoin.Round)
                )

                // Folded top-right corner flap (#EFE9D8)
                val flapPath = Path().apply {
                    moveTo(100f * s, 24f * s)
                    lineTo(100f * s, 38f * s)
                    cubicTo(100f * s, 41.3f * s, 102.7f * s, 44f * s, 106f * s, 44f * s)
                    lineTo(120f * s, 44f * s)
                    close()
                }
                drawPath(path = flapPath, color = colors.surfaceContainer)
                drawPath(
                    path = flapPath,
                    color = strokeInk,
                    style = Stroke(width = 3f * s, join = StrokeJoin.Round)
                )

                // Pink PDF pill (#FF4D94) inside sheet
                drawRoundRect(
                    color = colors.shadowPink,
                    topLeft = Offset(52f * s, 54f * s),
                    size = Size(54f * s, 24f * s),
                    cornerRadius = CornerRadius(7f * s, 7f * s)
                )
                // Document lines (#C9C2B0)
                drawRoundRect(
                    color = colors.outlineVariant,
                    topLeft = Offset(55f * s, 90f * s),
                    size = Size(44f * s, 6f * s),
                    cornerRadius = CornerRadius(3f * s, 3f * s)
                )
                drawRoundRect(
                    color = colors.outlineVariant,
                    topLeft = Offset(55f * s, 102f * s),
                    size = Size(30f * s, 6f * s),
                    cornerRadius = CornerRadius(3f * s, 3f * s)
                )
            }

            // 6. Large Sky Blue Cursor overlapping bottom-right
            val cursor = Path().apply {
                moveTo(102f * s, 96f * s)
                lineTo(144f * s, 114f * s)
                lineTo(126f * s, 122f * s)
                lineTo(118f * s, 142f * s)
                close()
            }
            drawPath(path = cursor, color = colors.candyBlue)
            drawPath(
                path = cursor,
                color = strokeInk,
                style = Stroke(width = 3f * s, join = StrokeJoin.Round)
            )
            drawLine(strokeInk, Offset(124f * s, 122f * s), Offset(136f * s, 134f * s), 4f * s, StrokeCap.Round)
        }

        // Crisp "PDF" badge typography aligned over the rotated pink pill
        Text(
            text = "PDF",
            fontFamily = BricolageGrotesqueFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 13.sp,
            color = Color.White,
            modifier = Modifier
                .offset(x = 3.dp, y = (-12).dp)
                .graphicsLayer { rotationZ = -8f }
        )
    }
}

/**
 * Filter / category chip (`rounded-full`) with >= 48dp accessible touch height
 * and Stitch Candy Brutalism `cb-shadow-sm` when selected.
 */
@Composable
fun CandyFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedColor: Color = MaterialTheme.colorScheme.primary,
    testTag: String? = null
) {
    val colors = FlippTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = rememberPrefersReducedMotion()
    val baseShadow = if (selected) FlippShadow.Sm else FlippShadow.None
    val pressShift by animateDpAsState(
        targetValue = if (isPressed && baseShadow > 0.dp) {
            FlippMotion.PressTranslation.coerceAtMost(baseShadow)
        } else {
            0.dp
        },
        animationSpec = FlippMotion.pressSnapDpSpec(reducedMotion),
        label = "candyFilterChipPress"
    )
    val bgColor = if (selected) selectedColor else colors.surfaceContainerLowest
    val textColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val borderColor = MaterialTheme.colorScheme.outline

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
        CandyShadowSurface(
            modifier = Modifier.graphicsLayer {
                val px = pressShift.toPx()
                translationX = px
                translationY = px
            },
            containerColor = bgColor,
            borderColor = borderColor,
            shadowColor = colors.shadow,
            shadowOffset = (baseShadow - pressShift).coerceAtLeast(0.dp),
            shape = CircleShape
        ) {
            Text(
                text = label,
                style = FlippTheme.typography.labelMd,
                color = textColor,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
            )
        }
    }
}

/**
 * Stitch Candy Brutalism search input (`rounded-full`, `52dp` height, `cb-shadow-sm`,
 * `2dp` `#111111` border) with clear button and >= 48dp touch height.
 */
@Composable
fun CandySearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    testTag: String = "tools_search_input"
) {
    val colors = FlippTheme.colors
    var isFocused by remember { mutableStateOf(false) }

    CandyShadowSurface(
        modifier = modifier.fillMaxWidth(),
        containerColor = colors.surfaceContainerLowest,
        borderColor = MaterialTheme.colorScheme.outline,
        shadowColor = colors.shadow,
        shadowOffset = if (isFocused) FlippShadow.Md else FlippShadow.Sm,
        shape = CircleShape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .sizeIn(minHeight = 52.dp)
                .padding(horizontal = FlippSpacing.GutterLg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp)
            )
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = FlippTheme.typography.bodyLg,
                        color = colors.onSurfaceVariant
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = FlippTheme.typography.bodyLg.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(ShadowPinkColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isFocused = it.isFocused }
                        .testTag(testTag)
                        .semantics { contentDescription = placeholder }
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("clear_search_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/**
 * Dark rounded feature icon badge container (`45dp x 45dp`, `10dp` radius, `#0D0D0D` fill,
 * `1dp` `#1AFFFFFF` inner border, soft ambient/spot elevation shadow) displaying a `26dp x 26dp`
 * un-tinted PNG icon centered cleanly. When [isActivated] is true (card pressed or focused),
 * only the inner `26dp` image subtly scales to `1.05f` and rotates `+2f` degrees over `200ms`.
 */
@Composable
fun ToolIconBadge(
    @DrawableRes iconRes: Int,
    modifier: Modifier = Modifier,
    isActivated: Boolean = false,
    testTag: String? = null
) {
    val reducedMotion = rememberPrefersReducedMotion()
    val badgeShape = RoundedCornerShape(10.dp)
    val iconScale by animateFloatAsState(
        targetValue = if (isActivated && !reducedMotion) 1.05f else 1f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            tween(durationMillis = 200, easing = FastOutSlowInEasing)
        },
        label = "toolBadgeIconScale"
    )
    val iconRotation by animateFloatAsState(
        targetValue = if (isActivated && !reducedMotion) 2f else 0f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            tween(durationMillis = 200, easing = FastOutSlowInEasing)
        },
        label = "toolBadgeIconRotation"
    )

    Box(
        modifier = modifier
            .requiredSize(45.dp)
            .shadow(
                elevation = 4.dp,
                shape = badgeShape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.24f),
                spotColor = Color.Black.copy(alpha = 0.34f)
            )
            .background(ToolIconBadgeBg, badgeShape)
            .border(1.dp, ToolIconBadgeBorder, badgeShape)
            .then(if (!testTag.isNullOrEmpty()) Modifier.testTag(testTag) else Modifier)
            .padding(9.5.dp),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(26.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                    rotationZ = iconRotation
                }
        )
    }
}

