package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.CandyLoadingSpinner
import com.example.ui.components.elasticVerticalScroll
import com.example.ui.theme.*

/**
 * Maps legacy literal light colors to semantic Candy Brutalism Light/Dark surfaces
 * while preserving vibrant Candy solid fills in both themes.
 */
@Composable
private fun resolveAdaptiveSurface(requested: Color): Color {
    val colors = FlippTheme.colors
    if (!colors.isDark) return requested
    return when (requested) {
        WhiteColor, BackgroundColor -> colors.surfaceContainerLowest
        CreamColor, DropZoneSurface -> colors.surfaceContainerLow
        ErrorBannerBackground, BlushPink -> DarkErrorContainer
        else -> requested
    }
}

/**
 * Resolves a WCAG AA+ foreground color against any Candy Solid or adaptive surface.
 */
private fun resolveOnSurfaceColor(surface: Color): Color {
    return if (surface.luminance() > 0.42f) InkColor else DarkOnSurface
}

@Composable
fun BrutalistShadowBox(
    modifier: Modifier = Modifier,
    backgroundColor: Color = WhiteColor,
    shadowColor: Color = BlackColor,
    cornerRadius: Dp = FlippRadius.Md,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    testTag: String? = null,
    borderWidth: Dp = FlippBorders.Ui,
    shadowSize: Dp = FlippShadow.Md,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = FlippTheme.colors
    val reducedMotion = rememberPrefersReducedMotion()
    val shape = RoundedCornerShape(cornerRadius)
    val resolvedBg = resolveAdaptiveSurface(backgroundColor)
    val resolvedBorder = if (shadowColor == BlackColor) {
        if (resolvedBg.luminance() > 0.42f && colors.isDark) InkColor else MaterialTheme.colorScheme.outline
    } else {
        shadowColor
    }
    val resolvedShadow = if (shadowColor == BlackColor) colors.shadow else shadowColor
    val baseShadow = if (enabled) shadowSize else FlippShadow.None
    val haptic = LocalHapticFeedback.current

    if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        val isPressed by interactionSource.collectIsPressedAsState()
        val pressShift by animateDpAsState(
            targetValue = if (enabled && isPressed) {
                FlippMotion.PressTranslation.coerceAtMost(baseShadow)
            } else {
                0.dp
            },
            animationSpec = FlippMotion.pressSnapDpSpec(reducedMotion),
            label = "candyPressShift"
        )
        val effectiveShadow = if (enabled) {
            (baseShadow - pressShift).coerceAtLeast(FlippShadow.PressedResidual.coerceAtMost(baseShadow))
        } else {
            FlippShadow.None
        }

        Box(
            modifier = modifier
                .alpha(if (enabled) 1f else 0.5f)
                .padding(end = shadowSize, bottom = shadowSize),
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
                        .background(resolvedShadow, shape)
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
                    .background(resolvedBg, shape)
                    .border(borderWidth, resolvedBorder, shape)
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
                .padding(end = shadowSize, bottom = shadowSize),
            propagateMinConstraints = true
        ) {
            if (baseShadow > 0.dp) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .offset(baseShadow, baseShadow)
                        .background(resolvedShadow, shape)
                )
            }
            Box(
                modifier = Modifier
                    .then(if (!testTag.isNullOrEmpty()) Modifier.testTag(testTag) else Modifier)
                    .clip(shape)
                    .background(resolvedBg, shape)
                    .border(borderWidth, resolvedBorder, shape),
                propagateMinConstraints = true,
                content = content
            )
        }
    }
}

@Composable
fun BrutalistButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backgroundColor: Color = CandyYellow,
    enabled: Boolean = true,
    testTag: String? = null
) {
    val resolvedBg = resolveAdaptiveSurface(backgroundColor)
    val textColor = resolveOnSurfaceColor(resolvedBg)
    BrutalistShadowBox(
        modifier = modifier.heightIn(min = FlippSpacing.MinTouchTarget),
        backgroundColor = resolvedBg,
        cornerRadius = FlippRadius.Default,
        shadowSize = FlippShadow.Md,
        enabled = enabled,
        onClick = onClick,
        testTag = testTag
    ) {
        Text(
            text = text,
            style = FlippTheme.typography.ctaLabel,
            color = textColor,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp, horizontal = 24.dp),
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun TopNavbar(
    onPrivacyClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLogoClick: (() -> Unit)? = null
) {
    val colors = FlippTheme.colors
    val outline = MaterialTheme.colorScheme.outline
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surfaceContainerLowest)
            .statusBarsPadding()
            .height(FlippSpacing.NavbarHeight)
            .bottomBorder(FlippBorders.Ui, outline)
            .padding(horizontal = FlippSpacing.GutterLg),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = FlippSpacing.MinTouchTarget)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClickLabel = "Go to home screen",
                    onClick = { onLogoClick?.invoke() }
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(R.drawable.flipp_logo_small),
                contentDescription = "Flipp logo",
                modifier = Modifier.size(36.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Flipp",
                style = FlippTheme.typography.headlineLg,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "| file converter",
                style = FlippTheme.typography.bodyMd,
                color = colors.onSurfaceVariant
            )
        }

        IconButton(
            onClick = onPrivacyClick,
            modifier = Modifier
                .size(FlippSpacing.MinTouchTarget)
                .testTag("privacy_navbar_button")
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(colors.candyYellow, CircleShape)
                    .border(FlippBorders.Ui, InkColor, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Privacy Commitment",
                    tint = InkColor,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

fun Modifier.bottomBorder(bottom: Dp, color: Color): Modifier = this.drawBehind {
    val strokeWidth = bottom.toPx()
    val y = size.height - strokeWidth / 2
    drawLine(
        color = color,
        start = Offset(0f, y),
        end = Offset(size.width, y),
        strokeWidth = strokeWidth
    )
}

@Composable
fun BottomTrustBar() {
    val colors = FlippTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(InkColor)
                .padding(horizontal = 24.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "LOCAL ONLY",
                    style = FlippTheme.typography.monoSm,
                    color = colors.candyMint,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
                Text(
                    text = "100% Privacy-First",
                    style = FlippTheme.typography.labelLg,
                    color = Color.White
                )
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(colors.candyBlue, RoundedCornerShape(FlippRadius.Default))
                    .border(FlippBorders.Ui, Color.White, RoundedCornerShape(FlippRadius.Default)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Privacy protection",
                    tint = InkColor,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceContainerLow)
                .topBorder(FlippBorders.Ui, MaterialTheme.colorScheme.outline)
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "NO UPLOADS • NO ACCOUNTS • WORKS OFFLINE",
                style = FlippTheme.typography.monoSm,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
        }
    }
}

private fun Modifier.topBorder(top: Dp, color: Color): Modifier = this.drawBehind {
    val strokeWidth = top.toPx()
    val y = strokeWidth / 2
    drawLine(
        color = color,
        start = Offset(0f, y),
        end = Offset(size.width, y),
        strokeWidth = strokeWidth
    )
}

@Composable
fun ToolBadge(
    text: String,
    backgroundColor: Color
) {
    val resolvedBg = resolveAdaptiveSurface(backgroundColor)
    val textColor = resolveOnSurfaceColor(resolvedBg)
    Box(
        modifier = Modifier
            .background(resolvedBg, CircleShape)
            .border(1.5.dp, if (resolvedBg.luminance() > 0.42f) InkColor else MaterialTheme.colorScheme.outline, CircleShape)
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = FlippTheme.typography.monoSm.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
            color = textColor
        )
    }
}

private val dropZonePathEffect = PathEffect.dashPathEffect(floatArrayOf(15f, 15f), 0f)

@Composable
fun DropZone(
    onBrowseClick: () -> Unit,
    prompt: String = "Drag files here or",
    browseText: String = "Browse Files",
    errorText: String? = null,
    badgeColor: Color = WhiteColor
) {
    val colors = FlippTheme.colors
    val hasError = !errorText.isNullOrEmpty()
    val outline = if (hasError) colors.amber else MaterialTheme.colorScheme.outline
    val surfaceColor = if (hasError) colors.warningSurface else colors.surfaceContainerLowest
    val shape = RoundedCornerShape(FlippRadius.Lg)
    val shadowOffset = FlippShadow.DropZone

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = shadowOffset, bottom = shadowOffset)
    ) {
        // Hard-offset 3dp zero-blur shadow matching Doc 02/03 .drop-zone
        Box(
            modifier = Modifier
                .matchParentSize()
                .offset(x = shadowOffset, y = shadowOffset)
                .background(colors.shadow, shape)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 216.dp)
                .clip(shape)
                .background(surfaceColor, shape)
                .drawBehind {
                    val strokeWidth = FlippBorders.Illustration.toPx()
                    val half = strokeWidth / 2f
                    drawRoundRect(
                        color = outline,
                        topLeft = Offset(half, half),
                        size = androidx.compose.ui.geometry.Size(
                            size.width - strokeWidth,
                            size.height - strokeWidth
                        ),
                        style = Stroke(width = strokeWidth, pathEffect = dropZonePathEffect),
                        cornerRadius = CornerRadius(FlippRadius.Lg.toPx())
                    )
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClickLabel = "Select files",
                    onClick = onBrowseClick
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = FlippSpacing.GutterLg, vertical = FlippSpacing.GutterXl),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .padding(bottom = FlippSpacing.GutterMd)
                        .size(48.dp)
                        .background(colors.candyYellow, RoundedCornerShape(FlippRadius.Default))
                        .border(FlippBorders.Ui, InkColor, RoundedCornerShape(FlippRadius.Default)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Upload icon",
                        modifier = Modifier.size(26.dp),
                        tint = InkColor
                    )
                }

                Text(
                    text = prompt,
                    style = FlippTheme.typography.titleMd,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Accepts .pdf or images",
                    style = FlippTheme.typography.bodyMd,
                    color = colors.mutedText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = FlippSpacing.GutterMd, top = 4.dp)
                )

                BrutalistShadowBox(
                    backgroundColor = colors.candyYellow,
                    cornerRadius = FlippRadius.Default,
                    shadowSize = FlippShadow.Sm,
                    onClick = onBrowseClick,
                    testTag = "browse_files_button",
                    borderWidth = FlippBorders.Ui
                ) {
                    Text(
                        text = browseText,
                        style = FlippTheme.typography.labelLg,
                        color = InkColor,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp)
                    )
                }

                errorText?.let {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = it,
                        style = FlippTheme.typography.labelMd,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
fun SingleFileDropZone(
    onFileSelected: (Uri) -> Unit,
    mimeTypes: Array<String> = arrayOf("application/pdf"),
    prompt: String = "Please select a file.",
    badgeColor: Color = WhiteColor,
    onCancelledMessage: String = "Please select a file."
) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                onFileSelected(uri)
            } else if (onCancelledMessage.isNotEmpty()) {
                Toast.makeText(context, onCancelledMessage, Toast.LENGTH_SHORT).show()
            }
        }
    )

    DropZone(
        onBrowseClick = { launcher.launch(mimeTypes) },
        prompt = prompt,
        badgeColor = badgeColor
    )
}

@Composable
fun StageProgressBar(
    progress: Float,
    label: String
) {
    val colors = FlippTheme.colors
    val reducedMotion = rememberPrefersReducedMotion()
    val clamped = progress.coerceIn(0f, 1f)
    var monotonicTarget by remember { androidx.compose.runtime.mutableFloatStateOf(clamped) }
    monotonicTarget = if (monotonicTarget >= 0.995f && clamped <= 0.05f) {
        clamped
    } else {
        maxOf(monotonicTarget, clamped)
    }
    val animatedProgress by animateFloatAsState(
        targetValue = monotonicTarget,
        animationSpec = FlippMotion.progressFloatSpec(reducedMotion),
        label = "stageProgress"
    )
    val displayPct = kotlin.math.round(animatedProgress * 100f).toInt().coerceIn(0, 100)
    BrutalistShadowBox(
        modifier = Modifier.fillMaxWidth(),
        backgroundColor = colors.surfaceContainerLow,
        cornerRadius = FlippRadius.Default,
        shadowSize = FlippShadow.DropZone
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = FlippTheme.typography.labelMd,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "$displayPct%",
                    style = FlippTheme.typography.monoSm.withTabularNums(),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .progressSemantics(clamped)
                    .clip(CircleShape)
                    .background(colors.surfaceContainerLowest, CircleShape)
                    .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedProgress)
                        .fillMaxHeight()
                        .background(colors.candyMint, CircleShape)
                )
            }
        }
    }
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

    val pressShift by animateDpAsState(
        targetValue = if (isPressed) FlippMotion.PressTranslation else 0.dp,
        animationSpec = FlippMotion.pressSnapDpSpec(reducedMotion),
        label = "pillPress"
    )
    val shadowOffset = if (selected) FlippShadow.Sm else FlippShadow.None

    val effectiveSubtext = subtext ?: sublabel

    Box(
        modifier = modifier.padding(end = FlippShadow.Sm, bottom = FlippShadow.Sm),
        propagateMinConstraints = true
    ) {
        if (shadowOffset > 0.dp) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .offset(x = shadowOffset, y = shadowOffset)
                    .background(colors.shadow, shape)
            )
        }
        Box(
            modifier = Modifier
                .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
                .heightIn(min = FlippSpacing.MinTouchTarget)
                .selectable(
                    selected = selected,
                    role = Role.RadioButton,
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = {
                        try {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        } catch (_: Exception) {
                        }
                        onClick()
                    }
                )
                .graphicsLayer {
                    translationX = pressShift.toPx()
                    translationY = pressShift.toPx()
                }
                .clip(shape)
                .background(currentBg, shape)
                .border(
                    FlippBorders.Ui,
                    if (selected && currentBg.luminance() > 0.42f) InkColor else MaterialTheme.colorScheme.outline,
                    shape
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
                                if (selected) Color.White else colors.candyYellow,
                                RoundedCornerShape(4.dp)
                            )
                            .border(1.dp, InkColor, RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = badgeText,
                            style = FlippTheme.typography.monoSm.copy(fontSize = 9.sp),
                            color = InkColor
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

@Composable
fun DocumentSummaryHeader(
    filename: String,
    pageCount: Int,
    modifier: Modifier = Modifier,
    fileSizeString: String? = null,
    backgroundColor: Color = CreamColor,
    onRemoveClick: (() -> Unit)? = null
) {
    val colors = FlippTheme.colors
    val resolvedBg = resolveAdaptiveSurface(backgroundColor)
    val onBg = resolveOnSurfaceColor(resolvedBg)
    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = resolvedBg,
        cornerRadius = FlippRadius.Default
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(colors.candyYellow, RoundedCornerShape(FlippRadius.Sm))
                        .border(FlippBorders.Ui, InkColor, RoundedCornerShape(FlippRadius.Sm)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "PDF",
                        style = FlippTheme.typography.labelMd,
                        color = InkColor
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = filename,
                        style = FlippTheme.typography.titleMd,
                        color = onBg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ToolBadge(
                            text = if (pageCount == 1) "1 PAGE" else "$pageCount PAGES",
                            backgroundColor = colors.surfaceContainerLowest
                        )
                        if (!fileSizeString.isNullOrEmpty()) {
                            ToolBadge(
                                text = fileSizeString,
                                backgroundColor = colors.surfaceContainerLowest
                            )
                        }
                    }
                }
            }
            if (onRemoveClick != null) {
                IconButton(
                    onClick = onRemoveClick,
                    modifier = Modifier.size(FlippSpacing.MinTouchTarget)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(colors.surfaceContainerLowest, RoundedCornerShape(FlippRadius.Sm))
                            .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(FlippRadius.Sm)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Remove file",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DocumentSummaryHeader(
    fileName: String,
    pageCount: Int,
    fileSize: String? = null,
    accentColor: Color = CreamColor,
    modifier: Modifier = Modifier,
    onRemoveClick: (() -> Unit)? = null
) {
    DocumentSummaryHeader(
        filename = fileName,
        pageCount = pageCount,
        modifier = modifier,
        fileSizeString = fileSize,
        backgroundColor = accentColor,
        onRemoveClick = onRemoveClick
    )
}

@Composable
fun PageThumbnailGrid(
    thumbnails: List<Bitmap>,
    modifier: Modifier = Modifier,
    selectedPages: Set<Int>? = null,
    onPageClick: ((Int) -> Unit)? = null,
    onDeletePage: ((Int) -> Unit)? = null,
    pageLabelProvider: ((Int) -> String)? = null
) {
    if (thumbnails.isEmpty()) return

    Column(modifier = modifier.fillMaxWidth()) {
        val rows = (thumbnails.indices step 2).toList()
        for (startIndex in rows) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val index1 = startIndex
                val isSelected1 = selectedPages?.contains(index1) ?: false
                ThumbnailCard(
                    pageIndex = index1,
                    bitmap = thumbnails[index1],
                    label = pageLabelProvider?.invoke(index1) ?: "Page ${index1 + 1}",
                    isSelected = isSelected1,
                    onClick = onPageClick?.let { { it(index1) } },
                    onDelete = onDeletePage?.let { { it(index1) } },
                    modifier = Modifier.weight(1f)
                )

                if (startIndex + 1 < thumbnails.size) {
                    val index2 = startIndex + 1
                    val isSelected2 = selectedPages?.contains(index2) ?: false
                    ThumbnailCard(
                        pageIndex = index2,
                        bitmap = thumbnails[index2],
                        label = pageLabelProvider?.invoke(index2) ?: "Page ${index2 + 1}",
                        isSelected = isSelected2,
                        onClick = onPageClick?.let { { it(index2) } },
                        onDelete = onDeletePage?.let { { it(index2) } },
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun ThumbnailCard(
    pageIndex: Int,
    bitmap: Bitmap,
    label: String,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    onClick: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    val colors = FlippTheme.colors
    val cardBg = if (isSelected) MaterialTheme.colorScheme.primaryContainer else colors.surfaceContainerLowest
    val onCard = resolveOnSurfaceColor(cardBg)
    BrutalistShadowBox(
        modifier = modifier,
        backgroundColor = cardBg,
        cornerRadius = FlippRadius.Default,
        onClick = onClick,
        onClickLabel = "Select $label"
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp)
                    .background(colors.surfaceContainer, RoundedCornerShape(6.dp))
                    .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (!bitmap.isRecycled) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = label,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (onDelete != null) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(FlippSpacing.MinTouchTarget)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .background(colors.candyCoral, RoundedCornerShape(6.dp))
                                .border(1.5.dp, InkColor, RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete $label",
                                tint = InkColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = FlippTheme.typography.monoSm,
                    color = onCard
                )
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .background(colors.candyMint, CircleShape)
                            .border(1.5.dp, InkColor, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Selected",
                            tint = InkColor,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ResultsHeroBanner(
    title: String = "✓ Conversion complete!",
    subtitle: String? = "Your files are ready to download.",
    primaryButtonText: String = "Download All as ZIP 📦",
    onPrimaryClick: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryButtonText: String? = "Convert another file ↺",
    onSecondaryClick: (() -> Unit)? = null,
    bannerColor: Color = CandyMint
) {
    val resolvedBg = resolveAdaptiveSurface(bannerColor)
    val onBg = resolveOnSurfaceColor(resolvedBg)
    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = resolvedBg,
        cornerRadius = FlippRadius.Md
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                style = FlippTheme.typography.headlineMd,
                color = onBg,
                textAlign = TextAlign.Center
            )
            if (!subtitle.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = FlippTheme.typography.bodyMd,
                    color = onBg.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            BrutalistButton(
                text = primaryButtonText,
                onClick = onPrimaryClick,
                backgroundColor = CandyYellow,
                modifier = Modifier.fillMaxWidth()
            )
            if (!secondaryButtonText.isNullOrEmpty() && onSecondaryClick != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .heightIn(min = FlippSpacing.MinTouchTarget)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClickLabel = secondaryButtonText,
                            onClick = onSecondaryClick
                        )
                        .padding(vertical = 8.dp, horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = secondaryButtonText,
                        style = FlippTheme.typography.labelLg,
                        color = onBg,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
fun ResultsHeroBanner(
    title: String,
    subtitle: String?,
    primaryCtaText: String,
    onPrimaryCta: () -> Unit,
    onReset: () -> Unit,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    ResultsHeroBanner(
        title = title,
        subtitle = subtitle,
        primaryButtonText = primaryCtaText,
        onPrimaryClick = onPrimaryCta,
        secondaryButtonText = "Convert another file ↺",
        onSecondaryClick = onReset,
        bannerColor = accentColor,
        modifier = modifier
    )
}

@Composable
fun IndividualOutputCard(
    pageIndex: Int,
    bitmap: Bitmap?,
    label: String,
    onSaveClick: () -> Unit,
    modifier: Modifier = Modifier,
    onShareClick: (() -> Unit)? = null,
    buttonText: String = "Download"
) {
    val colors = FlippTheme.colors
    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = colors.surfaceContainerLowest,
        cornerRadius = FlippRadius.Default
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp, 70.dp)
                        .background(colors.surfaceContainer, RoundedCornerShape(6.dp))
                        .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (bitmap != null && !bitmap.isRecycled) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = label,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = "IMG",
                            style = FlippTheme.typography.monoSm,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = label,
                        style = FlippTheme.typography.titleMd,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Page ${pageIndex + 1}",
                        style = FlippTheme.typography.monoSm,
                        color = colors.onSurfaceVariant
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (onShareClick != null) {
                    IconButton(
                        onClick = onShareClick,
                        modifier = Modifier.size(FlippSpacing.MinTouchTarget)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .background(colors.surfaceContainerLow, RoundedCornerShape(FlippRadius.Sm))
                                .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(FlippRadius.Sm)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "Share $label",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                BrutalistShadowBox(
                    backgroundColor = colors.candyYellow,
                    cornerRadius = FlippRadius.Sm,
                    onClick = onSaveClick,
                    borderWidth = FlippBorders.Ui
                ) {
                    Text(
                        text = buttonText,
                        style = FlippTheme.typography.labelMd,
                        color = InkColor,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ToolScreenTemplate(
    title: String,
    desc: String,
    badgeLabel: String,
    onBack: () -> Unit,
    badgeColor: Color,
    content: @Composable () -> Unit
) {
    val colors = FlippTheme.colors
    val outline = MaterialTheme.colorScheme.outline
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceContainerLowest)
                .statusBarsPadding()
                .height(FlippSpacing.NavbarHeight)
                .bottomBorder(FlippBorders.Ui, outline)
                .padding(horizontal = FlippSpacing.GutterLg)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(FlippSpacing.MinTouchTarget)
                    .testTag("back_button")
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(colors.surfaceContainerLowest, RoundedCornerShape(FlippRadius.Default))
                        .border(FlippBorders.Ui, outline, RoundedCornerShape(FlippRadius.Default)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Navigate back",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Text(
                text = title,
                style = FlippTheme.typography.titleLg,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            ToolBadge(text = badgeLabel, backgroundColor = badgeColor)
        }
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = FlippSpacing.ContentMaxWidth)
                    .fillMaxSize()
                    .elasticVerticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = FlippSpacing.PageMargin, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterLg)
            ) {
                val resolvedCardBg = resolveAdaptiveSurface(badgeColor)
                val onCard = resolveOnSurfaceColor(resolvedCardBg)
                BrutalistShadowBox(
                    modifier = Modifier.fillMaxWidth(),
                    backgroundColor = resolvedCardBg,
                    cornerRadius = FlippRadius.Lg
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterLg)
                    ) {
                        Text(
                            text = title,
                            style = FlippTheme.typography.headlineMd,
                            color = onCard,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                        Text(
                            text = desc,
                            style = FlippTheme.typography.bodyMd,
                            color = onCard.copy(alpha = 0.85f)
                        )
                    }
                }
                content()
            }
        }
    }
}

// ---------------------- REUSABLE FEATURE-PAGE ARCHITECTURE ----------------------

@Composable
fun FeaturePageScaffold(
    title: String,
    desc: String,
    badgeLabel: String,
    onBack: () -> Unit,
    badgeColor: Color = CandyYellow,
    privacyReassurance: String = "100% on-device • Never leaves your phone",
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = FlippTheme.colors
    val outline = MaterialTheme.colorScheme.outline

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        // Candy Brutalism sticky #FFFFFF App Bar with 2dp bottom border (Doc 02/03)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceContainerLowest)
                .statusBarsPadding()
                .height(FlippSpacing.NavbarHeight)
                .bottomBorder(FlippBorders.Ui, outline)
                .padding(horizontal = FlippSpacing.GutterLg)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(FlippSpacing.MinTouchTarget)
                    .testTag("back_button")
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(colors.surfaceContainerLowest, RoundedCornerShape(FlippRadius.Default))
                        .border(FlippBorders.Ui, outline, RoundedCornerShape(FlippRadius.Default)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Navigate back",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Text(
                text = title,
                style = FlippTheme.typography.titleLg,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            ToolBadge(text = badgeLabel, backgroundColor = badgeColor)
        }

        // Scrollable content body with responsive max width and edge-to-edge bottom clearance
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = FlippSpacing.ContentMaxWidth)
                    .fillMaxSize()
                    .elasticVerticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = FlippSpacing.PageMargin, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterLg)
            ) {
                BrutalistShadowBox(
                    modifier = Modifier.fillMaxWidth(),
                    backgroundColor = colors.surfaceContainerLowest,
                    cornerRadius = FlippRadius.Md
                ) {
                    Column(modifier = Modifier.padding(FlippSpacing.GutterLg)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = title,
                                style = FlippTheme.typography.headlineMd,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            ToolBadge(text = badgeLabel, backgroundColor = badgeColor)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = desc,
                            style = FlippTheme.typography.bodyMd,
                            color = colors.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .background(colors.candyLavender, CircleShape)
                                .border(1.5.dp, InkColor, CircleShape)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "Privacy guaranteed",
                                tint = InkColor,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = privacyReassurance,
                                style = FlippTheme.typography.labelSm,
                                color = InkColor
                            )
                        }
                    }
                }

                content()
            }
        }
    }
}

@Composable
fun SelectedFileCard(
    fileName: String,
    modifier: Modifier = Modifier,
    fileSizeStr: String? = null,
    pageCount: Int? = null,
    fileTypeBadge: String = "PDF",
    badgeColor: Color = CandyYellow,
    previewBitmap: Bitmap? = null,
    onChangeFile: (() -> Unit)? = null
) {
    val colors = FlippTheme.colors
    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = colors.surfaceContainerLow,
        cornerRadius = FlippRadius.Default
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (previewBitmap != null && !previewBitmap.isRecycled) {
                Image(
                    bitmap = previewBitmap.asImageBitmap(),
                    contentDescription = "Document thumbnail preview",
                    modifier = Modifier
                        .size(48.dp)
                        .background(colors.surfaceContainerLowest, RoundedCornerShape(6.dp))
                        .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(colors.surfaceContainerLowest, RoundedCornerShape(FlippRadius.Sm))
                        .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(FlippRadius.Sm)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = fileTypeBadge,
                        style = FlippTheme.typography.monoSm,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = fileName,
                    style = FlippTheme.typography.titleMd,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ToolBadge(text = fileTypeBadge, backgroundColor = badgeColor)
                    if (pageCount != null && pageCount > 0) {
                        Text(
                            text = "$pageCount pages",
                            style = FlippTheme.typography.monoSm,
                            color = colors.onSurfaceVariant
                        )
                    }
                    if (fileSizeStr != null) {
                        Text(
                            text = "• $fileSizeStr",
                            style = FlippTheme.typography.monoSm,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            }

            if (onChangeFile != null) {
                Spacer(modifier = Modifier.width(4.dp))
                IconButton(
                    onClick = onChangeFile,
                    modifier = Modifier
                        .size(FlippSpacing.MinTouchTarget)
                        .testTag("change_file_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(colors.surfaceContainerLowest, RoundedCornerShape(FlippRadius.Sm))
                            .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(FlippRadius.Sm)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Change file",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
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

@Composable
fun CollapsibleSettingsCard(
    modifier: Modifier = Modifier,
    title: String = "Settings & Options",
    initiallyExpanded: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    var isExpanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val colors = FlippTheme.colors

    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = colors.surfaceContainerLowest,
        cornerRadius = FlippRadius.Default
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = FlippSpacing.MinTouchTarget)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClickLabel = if (isExpanded) "Collapse settings" else "Expand settings",
                        onClick = { isExpanded = !isExpanded }
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    style = FlippTheme.typography.titleMd,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Icon(
                    imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (isExpanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            if (isExpanded) {
                Spacer(modifier = Modifier.height(10.dp))
                content()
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
                    rowItems.forEach { (key, label) ->
                        val isSelected = key == selectedPosition
                        val cellBg = if (isSelected) colors.candyYellow else colors.surfaceContainerLowest
                        val cellText = resolveOnSurfaceColor(cellBg)
                        val cellShape = RoundedCornerShape(FlippRadius.Sm)
                        val cellShadow = if (isSelected) FlippShadow.Sm else FlippShadow.PressedResidual
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = FlippShadow.Sm, bottom = FlippShadow.Sm)
                        ) {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .offset(x = cellShadow, y = cellShadow)
                                    .background(colors.shadow, cellShape)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = FlippSpacing.MinTouchTarget)
                                    .selectable(
                                        selected = isSelected,
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.RadioButton,
                                        onClick = { onPositionSelected(key) }
                                    )
                                    .clip(cellShape)
                                    .background(cellBg, cellShape)
                                    .border(
                                        FlippBorders.Ui,
                                        if (isSelected) InkColor else MaterialTheme.colorScheme.outline,
                                        cellShape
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

@Composable
fun FeatureHowItWorksCard(
    modifier: Modifier = Modifier,
    step1: String = "Select your file from device",
    step2: String = "Customize processing options",
    step3: String = "Export and save locally"
) {
    val colors = FlippTheme.colors
    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = colors.surfaceContainerLow,
        cornerRadius = FlippRadius.Default
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Text(
                text = "HOW IT WORKS",
                style = FlippTheme.typography.monoSm,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(10.dp))
            listOf("1" to step1, "2" to step2, "3" to step3).forEach { (num, text) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .background(colors.candyYellow, CircleShape)
                            .border(FlippBorders.Ui, InkColor, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = num,
                            style = FlippTheme.typography.monoSm,
                            color = InkColor
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = text,
                        style = FlippTheme.typography.bodyMd,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
fun ProcessingStageCard(
    progress: Float,
    statusText: String,
    modifier: Modifier = Modifier,
    stepDetails: String? = null
) {
    val colors = FlippTheme.colors
    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = colors.surfaceContainerLowest,
        cornerRadius = FlippRadius.Md
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CandyLoadingSpinner(size = 40.dp)
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = statusText,
                style = FlippTheme.typography.titleLg,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            if (stepDetails != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stepDetails,
                    style = FlippTheme.typography.bodyMd,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            StageProgressBar(progress = progress, label = statusText)
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "On-device processing",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Processing locally on your device",
                    style = FlippTheme.typography.bodyMd,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun CompletedHeroCard(
    modifier: Modifier = Modifier,
    title: String = "✓ Conversion complete!",
    subtitle: String = "Your output is ready to download.",
    primaryButtonText: String = "Download Output 📁",
    onPrimaryClick: () -> Unit,
    secondaryButtonText: String = "Convert Another ↺",
    onSecondaryClick: () -> Unit,
    accentColor: Color = CandyMint
) {
    val resolvedBg = resolveAdaptiveSurface(accentColor)
    val onBg = resolveOnSurfaceColor(resolvedBg)
    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = resolvedBg,
        cornerRadius = FlippRadius.Md
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                style = FlippTheme.typography.headlineMd,
                color = onBg,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = FlippTheme.typography.bodyMd,
                color = onBg.copy(alpha = 0.85f),
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(20.dp))
            BrutalistButton(
                text = primaryButtonText,
                onClick = onPrimaryClick,
                backgroundColor = CandyYellow,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(10.dp))
            BrutalistButton(
                text = secondaryButtonText,
                onClick = onSecondaryClick,
                backgroundColor = FlippTheme.colors.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun IndividualOutputCard(
    title: String,
    bitmap: Bitmap?,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = colors.surfaceContainerLowest,
        cornerRadius = FlippRadius.Default
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (bitmap != null && !bitmap.isRecycled) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Page thumbnail for $title",
                    modifier = Modifier
                        .size(56.dp)
                        .background(colors.surfaceContainerLow, RoundedCornerShape(6.dp))
                        .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                style = FlippTheme.typography.titleMd,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(8.dp))
            BrutalistButton(
                text = "Save",
                onClick = onSave,
                backgroundColor = CandyYellow,
                modifier = Modifier.widthIn(min = 90.dp)
            )
        }
    }
}

@Composable
fun ErrorCard(
    errorMessage: String,
    modifier: Modifier = Modifier,
    onDismissOrRetry: (() -> Unit)? = null,
    retryButtonText: String = "Try Again"
) {
    val colors = FlippTheme.colors
    val container = MaterialTheme.colorScheme.errorContainer
    val onContainer = MaterialTheme.colorScheme.onErrorContainer
    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = container,
        cornerRadius = FlippRadius.Default
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            // 4dp semantic left stripe matching Doc 02/03 error callouts
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.error)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(FlippSpacing.GutterLg)
            ) {
                Text(
                    text = "⚠️ Operation Failed",
                    style = FlippTheme.typography.titleMd,
                    color = onContainer
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = errorMessage,
                    style = FlippTheme.typography.bodyMd,
                    color = onContainer
                )
                if (onDismissOrRetry != null) {
                    Spacer(modifier = Modifier.height(14.dp))
                    BrutalistButton(
                        text = retryButtonText,
                        onClick = onDismissOrRetry,
                        backgroundColor = colors.surfaceContainerLowest
                    )
                }
            }
        }
    }
}

@Composable
fun MultiFileQueueCard(
    index: Int,
    fileName: String,
    modifier: Modifier = Modifier,
    fileSizeStr: String? = null,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    canMoveUp: Boolean = true,
    canMoveDown: Boolean = true
) {
    val colors = FlippTheme.colors
    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = colors.surfaceContainerLowest,
        cornerRadius = FlippRadius.Default
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .background(colors.candyYellow, RoundedCornerShape(6.dp))
                    .border(1.5.dp, InkColor, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${index + 1}",
                    style = FlippTheme.typography.monoSm,
                    color = InkColor
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = fileName,
                    style = FlippTheme.typography.titleMd,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (fileSizeStr != null) {
                    Text(
                        text = fileSizeStr,
                        style = FlippTheme.typography.monoSm,
                        color = colors.onSurfaceVariant
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onMoveUp != null) {
                    IconButton(
                        onClick = onMoveUp,
                        enabled = canMoveUp,
                        modifier = Modifier.size(FlippSpacing.MinTouchTarget)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = "Move item ${index + 1} up",
                            tint = if (canMoveUp) MaterialTheme.colorScheme.onSurface else colors.outlineVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                if (onMoveDown != null) {
                    IconButton(
                        onClick = onMoveDown,
                        enabled = canMoveDown,
                        modifier = Modifier.size(FlippSpacing.MinTouchTarget)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Move item ${index + 1} down",
                            tint = if (canMoveDown) MaterialTheme.colorScheme.onSurface else colors.outlineVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                if (onRemove != null) {
                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier.size(FlippSpacing.MinTouchTarget)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Remove item ${index + 1}",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun InteractivePageThumbnailCard(
    pageIndex: Int,
    bitmap: Bitmap?,
    modifier: Modifier = Modifier,
    isMarkedForDeletion: Boolean = false,
    onDeleteToggle: (() -> Unit)? = null
) {
    val colors = FlippTheme.colors
    val backgroundColor = if (isMarkedForDeletion) MaterialTheme.colorScheme.errorContainer else colors.surfaceContainerLowest
    val onBg = resolveOnSurfaceColor(backgroundColor)
    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = backgroundColor,
        cornerRadius = FlippRadius.Default
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp)
                    .background(colors.surfaceContainerLow, RoundedCornerShape(6.dp))
                    .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (bitmap != null && !bitmap.isRecycled) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Thumbnail for page ${pageIndex + 1}",
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = "Page ${pageIndex + 1}",
                        style = FlippTheme.typography.monoSm,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (isMarkedForDeletion) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Red.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "✕ DELETED",
                            style = FlippTheme.typography.labelLg,
                            color = Color.White
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Page ${pageIndex + 1}",
                    style = FlippTheme.typography.monoSm,
                    color = onBg
                )
                if (onDeleteToggle != null) {
                    IconButton(
                        onClick = onDeleteToggle,
                        modifier = Modifier.size(FlippSpacing.MinTouchTarget)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = if (isMarkedForDeletion) "Restore page ${pageIndex + 1}" else "Delete page ${pageIndex + 1}",
                            tint = if (isMarkedForDeletion) colors.onSurfaceVariant else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StepItem(number: String, title: String, desc: String, accentColor: Color) {
    val colors = FlippTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(accentColor, CircleShape)
                .border(FlippBorders.Ui, InkColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
                style = FlippTheme.typography.monoSm,
                color = InkColor
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = FlippTheme.typography.titleMd,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 2.dp)
            )
            Text(
                text = desc,
                style = FlippTheme.typography.bodyMd,
                color = colors.onSurfaceVariant
            )
        }
    }
}

fun loadPdfThumbnails(context: Context, pdfUri: Uri, maxPages: Int = 4): List<Bitmap> {
    val bitmaps = mutableListOf<Bitmap>()
    val maxThumbEdge = 480
    try {
        context.contentResolver.openFileDescriptor(pdfUri, "r")?.use { pfd ->
            val renderer = try {
                PdfRenderer(pfd)
            } catch (e: SecurityException) {
                return emptyList()
            }
            try {
                val pagesToRender = minOf(renderer.pageCount, maxPages)
                for (i in 0 until pagesToRender) {
                    val page = renderer.openPage(i)
                    try {
                        val rawW = (page.width / 2).coerceAtLeast(1)
                        val rawH = (page.height / 2).coerceAtLeast(1)
                        val longest = maxOf(rawW, rawH)
                        val scale = if (longest > maxThumbEdge) maxThumbEdge.toFloat() / longest.toFloat() else 1f
                        val width = (rawW * scale).toInt().coerceAtLeast(1)
                        val height = (rawH * scale).toInt().coerceAtLeast(1)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        try {
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bitmaps.add(bitmap)
                        } catch (t: Throwable) {
                            if (!bitmap.isRecycled) bitmap.recycle()
                            throw t
                        }
                    } finally {
                        page.close()
                    }
                }
            } finally {
                renderer.close()
            }
        }
        return bitmaps
    } catch (e: Exception) {
        bitmaps.forEach { if (!it.isRecycled) it.recycle() }
        bitmaps.clear()
        AppLogger.e("UiComponents", "Error loading PDF thumbnails", e)
        return emptyList()
    }
}

/**
 * Renders a contiguous range `[startPage, startPage + count)` of zero-based PDF pages
 * into compact thumbnails without capping a document to its first 4 pages.
 */
fun loadPdfThumbnailRange(
    context: Context,
    pdfUri: Uri,
    startPage: Int,
    count: Int,
    maxThumbEdge: Int = 360
): Map<Int, Bitmap> {
    if (startPage < 0 || count <= 0) return emptyMap()
    val rendered = LinkedHashMap<Int, Bitmap>(count)
    try {
        context.contentResolver.openFileDescriptor(pdfUri, "r")?.use { pfd ->
            val renderer = try {
                PdfRenderer(pfd)
            } catch (_: SecurityException) {
                return emptyMap()
            }
            try {
                val endExclusive = minOf(renderer.pageCount, startPage + count)
                for (pageIndex in startPage until endExclusive) {
                    if (Thread.currentThread().isInterrupted) break
                    val page = renderer.openPage(pageIndex)
                    try {
                        val rawW = (page.width / 2).coerceAtLeast(1)
                        val rawH = (page.height / 2).coerceAtLeast(1)
                        val longest = maxOf(rawW, rawH)
                        val scale = if (longest > maxThumbEdge) maxThumbEdge.toFloat() / longest.toFloat() else 1f
                        val width = (rawW * scale).toInt().coerceAtLeast(1)
                        val height = (rawH * scale).toInt().coerceAtLeast(1)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        try {
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            rendered[pageIndex] = bitmap
                        } catch (t: Throwable) {
                            if (!bitmap.isRecycled) bitmap.recycle()
                            throw t
                        }
                    } finally {
                        page.close()
                    }
                }
            } finally {
                renderer.close()
            }
        }
        return rendered
    } catch (e: kotlinx.coroutines.CancellationException) {
        rendered.values.forEach { if (!it.isRecycled) it.recycle() }
        rendered.clear()
        throw e
    } catch (t: Throwable) {
        rendered.values.forEach { if (!it.isRecycled) it.recycle() }
        rendered.clear()
        AppLogger.e("UiComponents", "Error loading PDF thumbnail range", t)
        return emptyMap()
    }
}

/**
 * Streams PDF page thumbnails progressively from a single `PdfRenderer` session so the UI
 * can display the first 1–2 pages almost immediately while subsequent batches decode in the
 * background without reopening the PDF file descriptor.
 */
suspend fun streamPdfThumbnailsProgressive(
    context: Context,
    pdfUri: Uri,
    maxPages: Int = 60,
    firstBatchSize: Int = 2,
    batchSize: Int = 2,
    maxThumbEdge: Int = 300,
    skipPages: Set<Int> = emptySet(),
    onBatchRendered: suspend (batch: Map<Int, Bitmap>, totalCount: Int) -> Unit
) {
    if (maxPages <= 0) return
    val pendingBatch = LinkedHashMap<Int, Bitmap>()
    val callerContext = kotlin.coroutines.coroutineContext
    try {
        val totalCountAndStream = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            context.contentResolver.openFileDescriptor(pdfUri, "r")?.use { pfd ->
                val renderer = try {
                    PdfRenderer(pfd)
                } catch (_: SecurityException) {
                    return@withContext 0
                }
                try {
                    val totalCount = renderer.pageCount
                    val pagesToRender = minOf(totalCount, maxPages)
                    var emittedCount = 0
                    var currentBatchTarget = firstBatchSize.coerceAtLeast(1)

                    for (pageIndex in 0 until pagesToRender) {
                        kotlinx.coroutines.currentCoroutineContext().let { ctx ->
                            if (ctx[kotlinx.coroutines.Job]?.isActive != true) {
                                throw kotlinx.coroutines.CancellationException("Thumbnail stream cancelled")
                            }
                        }
                        if (pageIndex in skipPages) continue
                        val page = renderer.openPage(pageIndex)
                        try {
                            val rawW = (page.width / 2).coerceAtLeast(1)
                            val rawH = (page.height / 2).coerceAtLeast(1)
                            val longest = maxOf(rawW, rawH)
                            val scale = if (longest > maxThumbEdge) maxThumbEdge.toFloat() / longest.toFloat() else 1f
                            val width = (rawW * scale).toInt().coerceAtLeast(1)
                            val height = (rawH * scale).toInt().coerceAtLeast(1)
                            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            try {
                                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                pendingBatch[pageIndex] = bitmap
                                emittedCount++
                            } catch (t: Throwable) {
                                if (!bitmap.isRecycled) bitmap.recycle()
                                throw t
                            }
                        } finally {
                            page.close()
                        }

                        if (pendingBatch.size >= currentBatchTarget || pageIndex == pagesToRender - 1) {
                            val emitCopy = LinkedHashMap(pendingBatch)
                            pendingBatch.clear()
                            kotlinx.coroutines.withContext(callerContext) {
                                onBatchRendered(emitCopy, totalCount)
                            }
                            currentBatchTarget = batchSize.coerceAtLeast(1)
                        }
                    }
                    if (pendingBatch.isNotEmpty()) {
                        val emitCopy = LinkedHashMap(pendingBatch)
                        pendingBatch.clear()
                        kotlinx.coroutines.withContext(callerContext) {
                            onBatchRendered(emitCopy, totalCount)
                        }
                    }
                    totalCount
                } finally {
                    renderer.close()
                }
            } ?: 0
        }
        if (totalCountAndStream == 0 && pendingBatch.isNotEmpty()) {
            pendingBatch.values.forEach { if (!it.isRecycled) it.recycle() }
            pendingBatch.clear()
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        pendingBatch.values.forEach { if (!it.isRecycled) it.recycle() }
        pendingBatch.clear()
        throw e
    } catch (t: Throwable) {
        pendingBatch.values.forEach { if (!it.isRecycled) it.recycle() }
        pendingBatch.clear()
        AppLogger.e("UiComponents", "Error streaming PDF thumbnails progressively", t)
    }
}

fun loadPdfPageBitmap(context: Context, pdfUri: Uri, pageIndex: Int): Bitmap? {
    val maxPageEdge = 1600
    return try {
        context.contentResolver.openFileDescriptor(pdfUri, "r")?.use { pfd ->
            val renderer = try {
                PdfRenderer(pfd)
            } catch (e: SecurityException) {
                return null
            }
            try {
                if (pageIndex in 0 until renderer.pageCount) {
                    val page = renderer.openPage(pageIndex)
                    try {
                        val rawW = (page.width / 2).coerceAtLeast(1)
                        val rawH = (page.height / 2).coerceAtLeast(1)
                        val longest = maxOf(rawW, rawH)
                        val scale = if (longest > maxPageEdge) maxPageEdge.toFloat() / longest.toFloat() else 1f
                        val width = (rawW * scale).toInt().coerceAtLeast(1)
                        val height = (rawH * scale).toInt().coerceAtLeast(1)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        try {
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bitmap
                        } catch (t: Throwable) {
                            if (!bitmap.isRecycled) bitmap.recycle()
                            throw t
                        }
                    } finally {
                        page.close()
                    }
                } else {
                    null
                }
            } finally {
                renderer.close()
            }
        }
    } catch (e: Exception) {
        AppLogger.e("UiComponents", "Error rendering PDF page", e)
        null
    }
}

fun loadImageThumbnail(context: Context, uri: Uri): Bitmap? {
    return try {
        ImageUtils.decodeNormalizedBitmap(context, uri, maxDimension = 256)
    } catch (e: Exception) {
        AppLogger.e("UiComponents", "Error loading image thumbnail", e)
        null
    }
}
