package com.example

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.candyHardShadow
import com.example.ui.theme.BackgroundColor
import com.example.ui.theme.BlackColor
import com.example.ui.theme.BlushPink
import com.example.ui.theme.CandyYellow
import com.example.ui.theme.CreamColor
import com.example.ui.theme.DarkErrorContainer
import com.example.ui.theme.DarkOnSurface
import com.example.ui.theme.DropZoneSurface
import com.example.ui.theme.ErrorBannerBackground
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippMotion
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import com.example.ui.theme.WhiteColor
import com.example.ui.theme.rememberPrefersReducedMotion

@Composable
internal fun resolveAdaptiveSurface(requested: Color): Color {
    val colors = FlippTheme.colors
    if (!colors.isDark) return requested
    return when (requested) {
        WhiteColor, BackgroundColor -> colors.surfaceContainerLowest
        CreamColor, DropZoneSurface -> colors.surfaceContainerLow
        ErrorBannerBackground, BlushPink -> DarkErrorContainer
        else -> colors.resolveCandyColor(requested)
    }
}

internal fun resolveOnSurfaceColor(surface: Color): Color {
    return if (surface.luminance() > 0.42f) InkColor else DarkOnSurface
}

@Composable
fun OptionPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sublabel: String? = null,
    subtext: String? = null,
    badgeText: String? = null,
    activeColor: Color = CandyYellow,
    activeTextColor: Color = InkColor,
    inactiveColor: Color = WhiteColor,
    inactiveTextColor: Color = BlackColor,
    selectedColor: Color? = null,
    testTag: String? = null
) {
    val colors = FlippTheme.colors
    val reducedMotion = rememberPrefersReducedMotion()
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val shape = RoundedCornerShape(FlippRadius.Sm)

    val resolvedActiveColor = resolveAdaptiveSurface(selectedColor ?: activeColor)
    val resolvedInactiveColor = resolveAdaptiveSurface(inactiveColor)
    val currentBg = if (selected) resolvedActiveColor else resolvedInactiveColor
    val currentText = if (selected) {
        if (resolvedActiveColor == BlackColor) Color.White else resolveOnSurfaceColor(resolvedActiveColor)
    } else {
        resolveOnSurfaceColor(resolvedInactiveColor)
    }

    val pressShiftState = animateDpAsState(
        targetValue = if (isPressed) FlippMotion.PressTranslation else 0.dp,
        animationSpec = FlippMotion.pressSnapDpSpec(reducedMotion),
        label = "pillPress"
    )
    val shadowOffset = if (selected) FlippShadow.Sm else FlippShadow.None
    val flatScale = if (isPressed && !selected && !reducedMotion) 0.96f else 1f

    val effectiveSubtext = subtext ?: sublabel

    Box(
        modifier = modifier
            .padding(end = FlippShadow.Sm, bottom = FlippShadow.Sm)
            .graphicsLayer {
                val shift = pressShiftState.value
                translationX = shift.toPx()
                translationY = shift.toPx()
                scaleX = flatScale
                scaleY = flatScale
            }
            .candyHardShadow(
                shape = shape,
                shadowColor = colors.shadow,
                baseOffsetX = shadowOffset,
                baseOffsetY = shadowOffset,
                enabled = shadowOffset > 0.dp,
                pressShiftState = pressShiftState
            )
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .heightIn(min = FlippSpacing.MinTouchTarget)
            .clip(shape)
            .background(currentBg, shape)
            .border(
                FlippBorders.Ui,
                MaterialTheme.colorScheme.outline,
                shape
            )
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = currentText),
                onClick = {
                    try {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    } catch (_: Exception) {
                    }
                    onClick()
                }
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = label,
                        style = FlippTheme.typography.labelMd,
                        color = currentText,
                        textAlign = TextAlign.Center
                    )
                    if (!badgeText.isNullOrEmpty()) {
                        Box(
                            modifier = Modifier
                                .background(
                                    if (selected) colors.surfaceContainerLowest else colors.candyYellow,
                                    RoundedCornerShape(4.dp)
                                )
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp))
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = badgeText,
                                style = FlippTheme.typography.monoSm.copy(fontSize = 9.sp),
                                color = if (selected) MaterialTheme.colorScheme.onSurface else colors.onCandyYellow
                            )
                        }
                    }
                }
                if (!effectiveSubtext.isNullOrEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = effectiveSubtext,
                        style = FlippTheme.typography.labelSm,
                        color = currentText.copy(alpha = 0.8f),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
}

@Composable
fun <T> NeobrutalistPillSelector(
    options: List<T>,
    selectedOption: T,
    onOptionSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    labelProvider: (T) -> String = { it.toString() },
    sublabelProvider: ((T) -> String)? = null,
    badgeProvider: ((T) -> String)? = null,
    activeColor: Color = CandyYellow,
    activeTextColor: Color = InkColor,
    inactiveColor: Color = WhiteColor,
    inactiveTextColor: Color = BlackColor
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
    ) {
        options.forEach { option ->
            key(option) {
                val isSelected = option == selectedOption
                OptionPill(
                    label = labelProvider(option),
                    sublabel = sublabelProvider?.invoke(option),
                    badgeText = badgeProvider?.invoke(option),
                    selected = isSelected,
                    onClick = { onOptionSelected(option) },
                    activeColor = activeColor,
                    activeTextColor = activeTextColor,
                    inactiveColor = inactiveColor,
                    inactiveTextColor = inactiveTextColor,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun <T> NeobrutalistPillGroup(
    title: String,
    options: List<T>,
    selectedOption: T,
    onOptionSelected: (T) -> Unit,
    labelProvider: (T) -> String,
    modifier: Modifier = Modifier,
    subtextProvider: ((T) -> String?)? = null,
    selectedColor: Color = CandyYellow
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = FlippTheme.typography.labelMd,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 6.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
        ) {
            options.forEach { option ->
                key(option) {
                    val isSelected = option == selectedOption
                    OptionPill(
                        label = labelProvider(option),
                        subtext = subtextProvider?.invoke(option),
                        selected = isSelected,
                        selectedColor = selectedColor,
                        onClick = { onOptionSelected(option) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
fun PositionGridSelector(
    selectedPosition: String,
    onPositionSelected: (String) -> Unit,
    positions: List<Pair<String, String>>,
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "POSITION",
            style = FlippTheme.typography.labelMd,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        val chunked = positions.chunked(3)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            chunked.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEach { (itemKey, label) ->
                        key(itemKey) {
                            val isSelected = itemKey == selectedPosition
                            val cellBg = if (isSelected) colors.candyYellow else colors.surfaceContainerLowest
                            val cellText = resolveOnSurfaceColor(cellBg)
                            val cellShape = RoundedCornerShape(FlippRadius.Sm)
                            val cellShadow = if (isSelected) FlippShadow.Sm else FlippShadow.PressedResidual
                            val cellInteraction = remember { MutableInteractionSource() }
                            val cellPressed by cellInteraction.collectIsPressedAsState()
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = FlippShadow.Sm, bottom = FlippShadow.Sm)
                                    .graphicsLayer {
                                        if (cellPressed) {
                                            val shift = FlippMotion.PressTranslation.toPx() * 0.5f
                                            translationX = shift
                                            translationY = shift
                                        }
                                    }
                                    .candyHardShadow(
                                        shape = cellShape,
                                        shadowColor = colors.shadow,
                                        baseOffsetX = cellShadow,
                                        baseOffsetY = cellShadow,
                                        enabled = true,
                                        pressShiftState = null
                                    )
                                    .fillMaxWidth()
                                    .heightIn(min = FlippSpacing.MinTouchTarget)
                                    .clip(cellShape)
                                    .background(cellBg, cellShape)
                                    .border(
                                        FlippBorders.Ui,
                                        MaterialTheme.colorScheme.outline,
                                        cellShape
                                    )
                                    .selectable(
                                        selected = isSelected,
                                        interactionSource = cellInteraction,
                                        indication = ripple(bounded = true, color = cellText),
                                        role = Role.RadioButton,
                                        onClick = { onPositionSelected(itemKey) }
                                    )
                                    .padding(vertical = 12.dp, horizontal = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = FlippTheme.typography.labelSm,
                                    color = cellText,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
