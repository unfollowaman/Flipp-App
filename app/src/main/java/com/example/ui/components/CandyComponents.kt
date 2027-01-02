package com.example.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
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
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Size
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippMotion
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import com.example.ui.theme.PureWhite
import com.example.ui.theme.ShadowPinkColor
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
    pressIndicationSource: MutableInteractionSource? = null,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    testTag: String? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val reducedMotion = rememberPrefersReducedMotion()
    val effectiveBaseX = if (enabled) shadowOffsetX else FlippShadow.None
    val effectiveBaseY = if (enabled) shadowOffsetY else FlippShadow.None
    val rippleColor = if (containerColor.luminance() > 0.42f) InkColor else PureWhite
    val candyRipple = ripple(bounded = true, color = rippleColor)

    if (onClick != null) {
        val resolvedInteractionSource = interactionSource ?: remember { MutableInteractionSource() }
        val isPressed by resolvedInteractionSource.collectIsPressedAsState()
        val maxShift = maxOf(effectiveBaseX, effectiveBaseY)
        var everPressed by remember { mutableStateOf(false) }
        if (enabled && isPressed) everPressed = true
        val pressShiftState = if (everPressed) {
            animateDpAsState(
                targetValue = if (enabled && isPressed) {
                    FlippMotion.PressTranslation.coerceAtMost(maxShift)
                } else {
                    0.dp
                },
                animationSpec = FlippMotion.pressSnapDpSpec(reducedMotion),
                label = "candyPressShift"
            )
        } else {
            remember { mutableStateOf(0.dp) }
        }
        val flatScaleState = if (everPressed && maxShift == 0.dp && !reducedMotion) {
            animateFloatAsState(
                targetValue = if (enabled && isPressed) 0.975f else 1f,
                animationSpec = FlippMotion.progressFloatSpec(reducedMotion = false),
                label = "candyFlatScale"
            )
        } else {
            remember { mutableFloatStateOf(1f) }
        }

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
                        val scale = flatScaleState.value
                        scaleX = scale
                        scaleY = scale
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
                        indication = candyRipple,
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
                    .then(
                        if (pressIndicationSource != null && enabled) {
                            Modifier.indication(pressIndicationSource, candyRipple)
                        } else {
                            Modifier
                        }
                    )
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
    var everPressed by remember { mutableStateOf(false) }
    if (enabled && isPressed) everPressed = true
    val pressShift by if (everPressed) {
        animateDpAsState(
            targetValue = if (enabled && isPressed) {
                FlippMotion.PressTranslation.coerceAtMost(shadowOffset)
            } else {
                0.dp
            },
            animationSpec = FlippMotion.pressSnapDpSpec(reducedMotion),
            label = "candyIconPress"
        )
    } else {
        remember { mutableStateOf(0.dp) }
    }
    val flatScale by if (everPressed && shadowOffset == FlippShadow.None && !reducedMotion) {
        animateFloatAsState(
            targetValue = if (enabled && isPressed) 0.94f else 1f,
            animationSpec = FlippMotion.progressFloatSpec(reducedMotion = false),
            label = "candyIconFlatScale"
        )
    } else {
        remember { mutableFloatStateOf(1f) }
    }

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
                scaleX = flatScale
                scaleY = flatScale
            },
            containerColor = containerColor,
            shadowColor = shadowColor,
            shadowOffset = (shadowOffset - pressShift).coerceAtLeast(0.dp),
            shape = shape,
            enabled = enabled,
            pressIndicationSource = interactionSource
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
    fillWidth: Boolean = false,
    spreadContent: Boolean = false,
    testTag: String? = null
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = rememberPrefersReducedMotion()
    var everPressed by remember { mutableStateOf(false) }
    if (enabled && isPressed) everPressed = true
    val pressShift by if (everPressed) {
        animateDpAsState(
            targetValue = if (enabled && isPressed) {
                FlippMotion.PressTranslation.coerceAtMost(shadowOffset)
            } else {
                0.dp
            },
            animationSpec = FlippMotion.pressSnapDpSpec(reducedMotion),
            label = "candyPillPress"
        )
    } else {
        remember { mutableStateOf(0.dp) }
    }
    val flatScale by if (everPressed && shadowOffset == FlippShadow.None && !reducedMotion) {
        animateFloatAsState(
            targetValue = if (enabled && isPressed) 0.96f else 1f,
            animationSpec = FlippMotion.progressFloatSpec(reducedMotion = false),
            label = "candyPillFlatScale"
        )
    } else {
        remember { mutableFloatStateOf(1f) }
    }
    val useSpreadLayout = fillWidth && spreadContent && trailingIcon != null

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
            modifier = Modifier
                .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                .graphicsLayer {
                    translationX = pressShift.toPx()
                    translationY = pressShift.toPx()
                    scaleX = flatScale
                    scaleY = flatScale
                },
            containerColor = containerColor,
            shadowColor = shadowColor,
            shadowOffset = (shadowOffset - pressShift).coerceAtLeast(0.dp),
            shape = CircleShape,
            enabled = enabled,
            pressIndicationSource = interactionSource
        ) {
            Row(
                modifier = Modifier
                    .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                    .sizeIn(minHeight = visualHeight)
                    .padding(horizontal = FlippSpacing.GutterMd, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (useSpreadLayout) {
                    Arrangement.spacedBy(FlippSpacing.GutterSm)
                } else {
                    Arrangement.spacedBy(FlippSpacing.GutterXs, Alignment.CenterHorizontally)
                }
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
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = if (useSpreadLayout) Modifier.weight(1f) else Modifier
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
    var everPressed by remember { mutableStateOf(false) }
    if (isPressed) everPressed = true
    val pressShift by if (everPressed) {
        animateDpAsState(
            targetValue = if (isPressed && baseShadow > 0.dp) {
                FlippMotion.PressTranslation.coerceAtMost(baseShadow)
            } else {
                0.dp
            },
            animationSpec = FlippMotion.pressSnapDpSpec(reducedMotion),
            label = "candyFilterChipPress"
        )
    } else {
        remember { mutableStateOf(0.dp) }
    }
    val flatScale by if (everPressed && baseShadow == 0.dp && !reducedMotion) {
        animateFloatAsState(
            targetValue = if (isPressed) 0.96f else 1f,
            animationSpec = FlippMotion.progressFloatSpec(reducedMotion = false),
            label = "candyChipFlatScale"
        )
    } else {
        remember { mutableFloatStateOf(1f) }
    }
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
                scaleX = flatScale
                scaleY = flatScale
            },
            containerColor = bgColor,
            borderColor = borderColor,
            shadowColor = colors.shadow,
            shadowOffset = (baseShadow - pressShift).coerceAtLeast(0.dp),
            shape = CircleShape,
            pressIndicationSource = interactionSource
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
 * `2dp` outline border) with clear button, focus support, and >= 48dp touch height.
 */
@Composable
fun CandySearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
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
                        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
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

