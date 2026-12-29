package com.example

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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.example.ui.theme.withTabularNums

/**
 * Maps legacy literal light colors to semantic Candy Brutalism Light/Dark surfaces
 * while preserving vibrant Candy solid fills in both themes.
 */
@Composable
internal fun resolveAdaptiveSurface(requested: Color): Color {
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
internal fun resolveOnSurfaceColor(surface: Color): Color {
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
