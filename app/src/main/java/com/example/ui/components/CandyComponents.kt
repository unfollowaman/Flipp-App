package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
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
import com.example.ui.theme.rememberPrefersReducedMotion

/**
 * Core Candy Brutalism surface with crisp 2dp #0D0D0D border, hard-offset solid #0D0D0D shadow
 * (zero blur), reduced-motion-aware keycap press-snap, and standardized disabled state (0.5 alpha,
 * zero shadow).
 */
@Composable
fun CandyShadowSurface(
    modifier: Modifier = Modifier,
    containerColor: Color = FlippTheme.colors.surfaceContainerLowest,
    borderColor: Color = MaterialTheme.colorScheme.outline,
    shadowColor: Color = FlippTheme.colors.shadow,
    shadowOffset: Dp = FlippShadow.Md,
    borderWidth: Dp = FlippBorders.Ui,
    shape: Shape = RoundedCornerShape(FlippRadius.Md),
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    testTag: String? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val reducedMotion = rememberPrefersReducedMotion()
    val effectiveBaseShadow = if (enabled) shadowOffset else FlippShadow.None

    if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        val isPressed by interactionSource.collectIsPressedAsState()
        val pressShift by animateDpAsState(
            targetValue = if (enabled && isPressed) {
                FlippMotion.PressTranslation.coerceAtMost(effectiveBaseShadow)
            } else {
                0.dp
            },
            animationSpec = FlippMotion.pressSnapDpSpec(reducedMotion),
            label = "candyPressShift"
        )
        val effectiveShadow = if (enabled) {
            (effectiveBaseShadow - pressShift).coerceAtLeast(FlippShadow.PressedResidual.coerceAtMost(effectiveBaseShadow))
        } else {
            FlippShadow.None
        }

        Box(
            modifier = modifier
                .alpha(if (enabled) 1f else 0.5f)
                .padding(end = shadowOffset, bottom = shadowOffset),
            propagateMinConstraints = true
        ) {
            if (effectiveShadow > 0.dp) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            val sx = (pressShift + effectiveShadow).toPx()
                            translationX = sx
                            translationY = sx
                        }
                        .background(shadowColor, shape)
                )
            }
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        val px = pressShift.toPx()
                        translationX = px
                        translationY = px
                    }
                    .then(if (!testTag.isNullOrEmpty()) Modifier.testTag(testTag) else Modifier)
                    .clip(shape)
                    .background(containerColor, shape)
                    .border(borderWidth, borderColor, shape)
                    .clickable(
                        enabled = enabled,
                        interactionSource = interactionSource,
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
                .padding(end = shadowOffset, bottom = shadowOffset),
            propagateMinConstraints = true
        ) {
            if (effectiveBaseShadow > 0.dp) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .offset(x = effectiveBaseShadow, y = effectiveBaseShadow)
                        .background(shadowColor, shape)
                )
            }
            Box(
                modifier = Modifier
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

/**
 * Square Candy Brutalism icon button (`44dp` visual inside a guaranteed >= `48dp` touch target).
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
    visualSize: Dp = 44.dp,
    enabled: Boolean = true,
    testTag: String? = null
) {
    Box(
        modifier = modifier
            .sizeIn(minWidth = FlippSpacing.MinTouchTarget, minHeight = FlippSpacing.MinTouchTarget),
        contentAlignment = Alignment.Center
    ) {
        CandyShadowSurface(
            containerColor = containerColor,
            shadowColor = shadowColor,
            shadowOffset = FlippShadow.Sm,
            shape = RoundedCornerShape(FlippRadius.Default),
            enabled = enabled,
            onClick = onClick,
            onClickLabel = contentDescription,
            testTag = testTag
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
 * Pill Candy Brutalism button (`Pro`, `View All`, or compact action pill).
 * Enforces >= 48dp touch height with crisp #0D0D0D hard-offset shadow (Option A).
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
    visualHeight: Dp = 44.dp,
    enabled: Boolean = true,
    testTag: String? = null
) {
    Box(
        modifier = modifier.sizeIn(minHeight = FlippSpacing.MinTouchTarget),
        contentAlignment = Alignment.Center
    ) {
        CandyShadowSurface(
            containerColor = containerColor,
            shadowColor = shadowColor,
            shadowOffset = FlippShadow.Sm,
            shape = CircleShape,
            enabled = enabled,
            onClick = onClick,
            onClickLabel = text,
            testTag = testTag
        ) {
            Row(
                modifier = Modifier
                    .height(visualHeight)
                    .padding(horizontal = FlippSpacing.GutterMd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXs)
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
                    color = contentColor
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
 * Candy Brutalism loading indicator (Doc 04 Critical #1):
 * Crisp #0D0D0D ink ring with Candy Pink & Mint rotating arcs and reduced-motion static fallback.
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
            color = colors.line,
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
 * Signature 3-stroke pink comic spark accent (`16dp x 16dp`) used beside the Flipp wordmark
 * and section headers.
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
 * Flipp wordmark with 4dp Candy Pink rounded underline + offset comic spark.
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
 * Exact Candy Brutalism PDF Hero Illustration (`136dp x 136dp` reference viewport)
 * rendered natively in Compose Canvas with zero external assets.
 */
@Composable
fun HeroPdfIllustration(
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    val strokeInk = InkColor

    Box(
        modifier = modifier
            .size(136.dp)
            .semantics { contentDescription = "PDF document illustration" },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val s = size.width / 136f

            // 1. Pink starburst behind document
            val starburst = Path().apply {
                moveTo(22f * s, 44f * s)
                lineTo(10f * s, 26f * s)
                lineTo(30f * s, 32f * s)
                lineTo(28f * s, 12f * s)
                lineTo(44f * s, 26f * s)
                lineTo(56f * s, 14f * s)
                lineTo(54f * s, 34f * s)
                close()
            }
            drawPath(path = starburst, color = colors.candyPink)

            // 2. Yellow 4-point sparkle with 2dp ink outline
            val sparkle = Path().apply {
                moveTo(116f * s, 14f * s)
                lineTo(119f * s, 23f * s)
                lineTo(128f * s, 26f * s)
                lineTo(119f * s, 29f * s)
                lineTo(116f * s, 38f * s)
                lineTo(113f * s, 29f * s)
                lineTo(104f * s, 26f * s)
                lineTo(113f * s, 23f * s)
                close()
            }
            drawPath(path = sparkle, color = colors.candyYellow)
            drawPath(
                path = sparkle,
                color = strokeInk,
                style = Stroke(width = 2f * s, join = StrokeJoin.Round)
            )

            // 3. Lavender backing sheet rotated -7 deg around (28, 34)
            rotate(degrees = -7f, pivot = Offset(28f * s, 34f * s)) {
                drawRoundRect(
                    color = colors.candyLavender,
                    topLeft = Offset(28f * s, 34f * s),
                    size = Size(66f * s, 84f * s),
                    cornerRadius = CornerRadius(10f * s, 10f * s)
                )
                drawRoundRect(
                    color = strokeInk,
                    topLeft = Offset(28f * s, 34f * s),
                    size = Size(66f * s, 84f * s),
                    cornerRadius = CornerRadius(10f * s, 10f * s),
                    style = Stroke(width = 2.5f * s)
                )
            }

            // 4. Main crisp white PDF sheet rotated -7 deg around (36, 26)
            rotate(degrees = -7f, pivot = Offset(36f * s, 26f * s)) {
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(36f * s, 26f * s),
                    size = Size(68f * s, 86f * s),
                    cornerRadius = CornerRadius(10f * s, 10f * s)
                )
                drawRoundRect(
                    color = strokeInk,
                    topLeft = Offset(36f * s, 26f * s),
                    size = Size(68f * s, 86f * s),
                    cornerRadius = CornerRadius(10f * s, 10f * s),
                    style = Stroke(width = 2.5f * s)
                )
                // Pink PDF pill inside sheet
                drawRoundRect(
                    color = colors.candyPink,
                    topLeft = Offset(47f * s, 45f * s),
                    size = Size(46f * s, 22f * s),
                    cornerRadius = CornerRadius(6f * s, 6f * s)
                )
                // Document lines (--line #DCDCD4)
                drawRoundRect(
                    color = colors.line,
                    topLeft = Offset(50f * s, 77f * s),
                    size = Size(38f * s, 5f * s),
                    cornerRadius = CornerRadius(2.5f * s, 2.5f * s)
                )
                drawRoundRect(
                    color = colors.line,
                    topLeft = Offset(50f * s, 87f * s),
                    size = Size(26f * s, 5f * s),
                    cornerRadius = CornerRadius(2.5f * s, 2.5f * s)
                )
            }

            // 5. Sky-blue pointer cursor with 2.5dp ink outline
            val cursor = Path().apply {
                moveTo(88f * s, 82f * s)
                lineTo(116f * s, 96f * s)
                lineTo(103f * s, 102f * s)
                lineTo(97f * s, 115f * s)
                close()
            }
            drawPath(path = cursor, color = colors.candyBlue)
            drawPath(
                path = cursor,
                color = strokeInk,
                style = Stroke(width = 2.5f * s, join = StrokeJoin.Round)
            )
        }

        // Crisp "PDF" badge typography aligned over the rotated pink pill
        Text(
            text = "PDF",
            fontFamily = BricolageGrotesqueFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 12.sp,
            color = Color.White,
            modifier = Modifier
                .offset(x = 3.dp, y = (-12).dp)
                .graphicsLayer { rotationZ = -7f }
        )
    }
}

/**
 * Filter / category chip (`chip-action`) with >= 48dp accessible touch height
 * and canonical #0D0D0D hard-offset shadows (Option A).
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
    val bgColor = if (selected) selectedColor else colors.surfaceContainerLowest
    val textColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val borderColor = MaterialTheme.colorScheme.outline

    Box(
        modifier = modifier
            .sizeIn(minHeight = FlippSpacing.MinTouchTarget)
            .then(if (!testTag.isNullOrEmpty()) Modifier.testTag(testTag) else Modifier)
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        CandyShadowSurface(
            containerColor = bgColor,
            borderColor = borderColor,
            shadowColor = colors.shadow,
            shadowOffset = if (selected) FlippShadow.Sm else FlippShadow.PressedResidual,
            shape = CircleShape
        ) {
            Text(
                text = label,
                style = FlippTheme.typography.labelMd,
                color = textColor,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
    }
}

/**
 * Candy Brutalism search input (`input-field-icon`) with 3dp hard focus shadow (Doc 02/03),
 * clear button, and >= 48dp height.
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
        shadowOffset = if (isFocused) FlippShadow.DropZone else FlippShadow.Sm,
        shape = RoundedCornerShape(FlippRadius.Default)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .sizeIn(minHeight = 52.dp)
                .padding(horizontal = FlippSpacing.GutterMd),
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
                        color = colors.mutedText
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
