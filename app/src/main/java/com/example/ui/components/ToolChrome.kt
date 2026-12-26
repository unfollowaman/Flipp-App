package com.example.ui.components

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.AppLogger
import com.example.ScratchArtifact
import com.example.ScratchArtifactState
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippMotion
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import com.example.ui.theme.rememberPrefersReducedMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val stitchDashedBorderEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 12f), 0f)

/**
 * Feature explanation row item shown in Stitch State A (empty tool state).
 */
data class ToolFeatureHighlight(
    val icon: ImageVector,
    val badgeColor: Color,
    val title: String,
    val description: String
)

/**
 * Authoritative Stitch Candy Brutalism Tool Scaffold:
 * - Sticky cream `#FAF8F2` top bar with `44dp` circular `#D9BFFF` Candy Lavender back button
 *   (`48dp` touch target), `headlineLg` title, and `44dp` circular `#FFFFFF` overflow button.
 * - Centered `widthIn(max = 600.dp)` column for tablets/foldables.
 * - Optional sticky bottom action bar with `navigationBarsPadding()`.
 * - Built-in `BackHandler` wiring to `onBack`.
 */
@Composable
fun StitchToolScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onReset: (() -> Unit)? = null,
    resetLabel: String = "Reset tool",
    scrollable: Boolean = true,
    bottomBar: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = FlippTheme.colors
    var menuExpanded by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .statusBarsPadding(),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .padding(
                            horizontal = FlippSpacing.PageMargin,
                            vertical = FlippSpacing.GutterMd
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                    ) {
                        CandyIconButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Go back",
                            onClick = onBack,
                            containerColor = colors.candyLavender,
                            contentColor = InkColor,
                            shadowOffset = FlippShadow.Sm,
                            visualSize = 44.dp,
                            testTag = "tool_back_button"
                        )
                        Text(
                            text = title,
                            style = FlippTheme.typography.headlineLg,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { heading() }
                        )
                    }

                    Box {
                        CandyIconButton(
                            icon = Icons.Rounded.MoreVert,
                            contentDescription = "More options",
                            onClick = { menuExpanded = true },
                            containerColor = colors.surfaceContainerLowest,
                            contentColor = InkColor,
                            shadowOffset = FlippShadow.Sm,
                            visualSize = 44.dp,
                            testTag = "tool_overflow_button"
                        )
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            modifier = Modifier
                                .background(colors.surfaceContainerLowest)
                                .border(FlippBorders.Ui, InkColor, RoundedCornerShape(16.dp))
                        ) {
                            if (onReset != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = resetLabel,
                                            style = FlippTheme.typography.labelLg,
                                            color = InkColor
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            tint = InkColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onReset()
                                    },
                                    modifier = Modifier.testTag("tool_overflow_reset")
                                )
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "100% Offline • On-Device",
                                        style = FlippTheme.typography.labelMd,
                                        color = colors.onSurfaceVariant
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = CandyIcons.ShieldCheck,
                                        contentDescription = null,
                                        tint = colors.success,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = { menuExpanded = false }
                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            if (bottomBar != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .navigationBarsPadding(),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 600.dp)
                            .padding(
                                start = FlippSpacing.PageMargin,
                                end = FlippSpacing.PageMargin,
                                top = FlippSpacing.GutterSm,
                                bottom = FlippSpacing.GutterLg
                            )
                    ) {
                        bottomBar()
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            val columnModifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .then(
                    if (scrollable) {
                        Modifier
                            .fillMaxHeight()
                            .elasticVerticalScroll(rememberScrollState())
                    } else {
                        Modifier.fillMaxSize()
                    }
                )
                .padding(
                    start = FlippSpacing.PageMargin,
                    end = FlippSpacing.PageMargin,
                    top = FlippSpacing.GutterXs,
                    bottom = if (bottomBar != null) FlippSpacing.GutterLg else FlippSpacing.Section
                )

            Column(
                modifier = columnModifier,
                verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterLg),
                content = content
            )
        }
    }
}

/**
 * Authoritative Stitch State A (Initial / Empty Tool State):
 * - Centered native Canvas hero illustration.
 * - `displayLgMobile` title with `12dp` Candy Yellow highlighter bar behind the lower baseline.
 * - Muted `bodyLg` subtitle.
 * - Optional dashed Candy Brutalism upload zone + full-width `56dp` circular `#FFE01B` primary CTA.
 * - 3-row feature explanation list with `44dp` circular candy icon badges (`cb-shadow-sm`).
 */
@Composable
fun StitchToolEmptyState(
    heroKind: ToolHeroKind,
    title: String,
    subtitle: String,
    primaryButtonText: String,
    primaryButtonIcon: ImageVector,
    onPrimaryClick: () -> Unit,
    featureRows: List<ToolFeatureHighlight>,
    modifier: Modifier = Modifier,
    showDashedDropZone: Boolean = false,
    dropZoneTitle: String = "Tap to choose a PDF",
    dropZoneSubtitle: String = "100% offline • Zero uploads",
    primaryButtonTestTag: String = "choose_file_button"
) {
    val colors = FlippTheme.colors

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXl)
    ) {
        // Hero Illustration + Highlighted Title + Subtitle
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = FlippSpacing.GutterXs),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
        ) {
            ToolHeroIllustration(kind = heroKind)

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
            ) {
                Box(
                    modifier = Modifier.width(IntrinsicSize.Max),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 3.dp)
                            .height(12.dp)
                            .background(colors.candyYellow, CircleShape)
                    )
                    Text(
                        text = title,
                        style = FlippTheme.typography.displayLgMobile,
                        color = InkColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = FlippSpacing.GutterXs)
                    )
                }

                Text(
                    text = subtitle,
                    style = FlippTheme.typography.bodyLg,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 280.dp)
                )
            }
        }

        // Upload dropzone (optional) + Primary 56dp rounded-full yellow CTA
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
        ) {
            if (showDashedDropZone) {
                StitchDashedUploadCard(
                    title = dropZoneTitle,
                    subtitle = dropZoneSubtitle,
                    onClick = onPrimaryClick
                )
            }

            StitchStickyActionFooter(
                text = primaryButtonText,
                icon = primaryButtonIcon,
                onClick = onPrimaryClick,
                containerColor = colors.candyYellow,
                contentColor = InkColor,
                shadowColor = colors.shadow,
                testTag = primaryButtonTestTag
            )
        }

        // 3-Row Feature Explanation List
        if (featureRows.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = FlippSpacing.GutterXs),
                verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
            ) {
                featureRows.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                    ) {
                        CandyShadowSurface(
                            containerColor = row.badgeColor,
                            shadowOffset = FlippShadow.Sm,
                            shape = CircleShape
                        ) {
                            Box(
                                modifier = Modifier.size(44.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = row.icon,
                                    contentDescription = null,
                                    tint = InkColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = row.title,
                                style = FlippTheme.typography.titleMd,
                                color = InkColor
                            )
                            Text(
                                text = row.description,
                                style = FlippTheme.typography.bodyMd,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dashed Candy Brutalism upload box used on State A screens (e.g. Compress PDF, Rearrange, Sign).
 */
@Composable
fun StitchDashedUploadCard(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeColor: Color = FlippTheme.colors.candyYellow,
    testTag: String = "dashed_upload_card"
) {
    val colors = FlippTheme.colors
    val shape = RoundedCornerShape(FlippRadius.Xl)
    val shadowOffset = FlippShadow.Sm

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(end = shadowOffset, bottom = shadowOffset)
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .offset(x = shadowOffset, y = shadowOffset)
                .background(colors.shadow, shape)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surfaceContainerLowest, shape)
                .drawBehind {
                    val strokePx = FlippBorders.Ui.toPx()
                    val half = strokePx / 2f
                    drawRoundRect(
                        color = InkColor,
                        topLeft = Offset(half, half),
                        size = Size(size.width - strokePx, size.height - strokePx),
                        cornerRadius = CornerRadius(FlippRadius.Xl.toPx()),
                        style = Stroke(width = strokePx, pathEffect = stitchDashedBorderEffect)
                    )
                }
                .testTag(testTag)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClickLabel = title,
                    onClick = onClick
                )
                .padding(FlippSpacing.GutterLg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
        ) {
            CandyShadowSurface(
                containerColor = badgeColor,
                shadowOffset = FlippShadow.Sm,
                shape = CircleShape
            ) {
                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = CandyIcons.UploadFile,
                        contentDescription = null,
                        tint = InkColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Text(
                text = title,
                style = FlippTheme.typography.titleMd,
                color = InkColor,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitle,
                style = FlippTheme.typography.bodyMd,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Stitch State B Selected Document Card (`24dp` radius, `cb-shadow-md`, circular icon badge,
 * truncated filename, `monoSm` metadata, circular `"Change"` button with >= 48dp touch height).
 */
@Composable
fun StitchSelectedDocumentCard(
    fileName: String,
    metadata: String,
    onChangeClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeIcon: ImageVector = CandyIcons.Description,
    badgeColor: Color = FlippTheme.colors.candyPink,
    containerColor: Color = FlippTheme.colors.surfaceContainerLowest,
    changeLabel: String = "Change"
) {
    val colors = FlippTheme.colors

    CandyShadowSurface(
        modifier = modifier.fillMaxWidth(),
        containerColor = containerColor,
        shadowOffset = FlippShadow.Md,
        shape = RoundedCornerShape(FlippRadius.Xl),
        testTag = "selected_document_card"
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(FlippSpacing.GutterMd),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = FlippSpacing.GutterSm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(badgeColor, CircleShape)
                        .border(FlippBorders.Ui, InkColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = badgeIcon,
                        contentDescription = null,
                        tint = InkColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = fileName.ifBlank { "document.pdf" },
                        style = FlippTheme.typography.titleLg,
                        color = InkColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = metadata,
                        style = FlippTheme.typography.monoSm,
                        color = if (containerColor == colors.candyLavender) InkColor.copy(alpha = 0.78f) else colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val changeInteractionSource = remember { MutableInteractionSource() }
            val changePressed by changeInteractionSource.collectIsPressedAsState()
            Box(
                modifier = Modifier
                    .sizeIn(minHeight = FlippSpacing.MinTouchTarget)
                    .clickable(
                        interactionSource = changeInteractionSource,
                        indication = null,
                        role = Role.Button,
                        onClickLabel = "Change selected document",
                        onClick = onChangeClick
                    )
                    .testTag("change_document_button"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .background(
                            if (changePressed) colors.candyYellow else colors.surfaceContainerLow,
                            CircleShape
                        )
                        .border(FlippBorders.Ui, InkColor, CircleShape)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = changeLabel,
                        style = FlippTheme.typography.labelMd,
                        color = InkColor
                    )
                }
            }
        }
    }
}

/**
 * Stitch selectable option card with circular Candy Lavender corner checkmark badge
 * and proper `Role.RadioButton` accessibility semantics.
 */
@Composable
fun StitchOptionCard(
    title: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    selectedColor: Color = FlippTheme.colors.candyYellow,
    testTag: String? = null
) {
    val colors = FlippTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = rememberPrefersReducedMotion()
    val pressShift by animateDpAsState(
        targetValue = if (isPressed) FlippMotion.PressTranslation.coerceAtMost(FlippShadow.Md) else 0.dp,
        animationSpec = FlippMotion.pressSnapDpSpec(reducedMotion),
        label = "stitchOptionPress"
    )
    val bgColor = if (selected) selectedColor else colors.surfaceContainerLowest

    Box(
        modifier = modifier
            .padding(top = 6.dp, end = 6.dp)
            .then(if (!testTag.isNullOrEmpty()) Modifier.testTag(testTag) else Modifier)
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick
            )
    ) {
        CandyShadowSurface(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val px = pressShift.toPx()
                    translationX = px
                    translationY = px
                },
            containerColor = bgColor,
            shadowOffset = (FlippShadow.Md - pressShift).coerceAtLeast(0.dp),
            shape = RoundedCornerShape(FlippRadius.Xl)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 104.dp)
                    .padding(FlippSpacing.GutterMd),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = InkColor,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(modifier = Modifier.height(FlippSpacing.GutterSm))
                Text(
                    text = title,
                    style = FlippTheme.typography.titleMd,
                    color = InkColor,
                    textAlign = TextAlign.Center
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = FlippTheme.typography.labelSm,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 6.dp, y = (-6).dp)
            ) {
                CandyShadowSurface(
                    containerColor = colors.candyLavender,
                    shadowOffset = FlippShadow.Sm,
                    shape = CircleShape
                ) {
                    Box(
                        modifier = Modifier.size(26.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = InkColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Full-width `56dp` circular (`CircleShape`) Stitch primary CTA button used on State A & State B footers.
 */
@Composable
fun StitchStickyActionFooter(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    containerColor: Color = FlippTheme.colors.candyCoral,
    contentColor: Color = InkColor,
    shadowColor: Color = FlippTheme.colors.shadow,
    enabled: Boolean = true,
    testTag: String = "primary_tool_action_button"
) {
    CandyShadowSurface(
        modifier = modifier.fillMaxWidth(),
        containerColor = containerColor,
        shadowColor = shadowColor,
        shadowOffset = FlippShadow.Md,
        shape = CircleShape,
        enabled = enabled,
        onClick = onClick,
        onClickLabel = text,
        testTag = testTag
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = FlippSpacing.GutterXl, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(FlippSpacing.GutterSm))
            }
            Text(
                text = text,
                style = FlippTheme.typography.titleLg,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Stitch inline progress card (`24dp` radius, `#FFFFFF` card, `cb-shadow-sm`):
 * - Strictly monotonic target guard (never decreases mid-task).
 * - Short easing interpolation on BOTH bar fill and percentage text counter.
 * - Live active sweep shimmer while working (`0 < p < 1`) so users see continuous motion.
 * - Crisp Candy Mint + checkmark finish at `100%`.
 */
@Composable
fun StitchInlineProgressCard(
    label: String,
    progress: Float,
    modifier: Modifier = Modifier,
    detail: String? = null
) {
    val colors = FlippTheme.colors
    val reducedMotion = rememberPrefersReducedMotion()
    val clamped = progress.coerceIn(0f, 1f)

    // Strict monotonic forward-only guard across active task updates
    var monotonicTarget by remember { mutableFloatStateOf(clamped) }
    monotonicTarget = if (monotonicTarget >= 0.995f && clamped <= 0.05f) {
        clamped
    } else {
        maxOf(monotonicTarget, clamped)
    }

    val animatedProgress by animateFloatAsState(
        targetValue = monotonicTarget,
        animationSpec = FlippMotion.progressFloatSpec(reducedMotion),
        label = "stitchProgress"
    )

    val displayPct = kotlin.math.round(animatedProgress * 100f).toInt().coerceIn(0, 100)
    val isComplete = monotonicTarget >= 0.995f && displayPct == 100
    val barFillColor by animateColorAsState(
        targetValue = if (isComplete) colors.candyMint else colors.candyYellow,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 180),
        label = "stitchProgressColor"
    )

    val shimmerOffset = if (!reducedMotion && !isComplete && animatedProgress > 0f) {
        val infiniteTransition = rememberInfiniteTransition(label = "progressShimmer")
        infiniteTransition.animateFloat(
            initialValue = -0.35f,
            targetValue = 1.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "shimmerOffset"
        ).value
    } else {
        -1f
    }

    CandyShadowSurface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("tool_progress_card")
            .semantics {
                contentDescription = "$label $displayPct percent"
                progressBarRangeInfo = ProgressBarRangeInfo(monotonicTarget, 0f..1f)
            },
        containerColor = colors.surfaceContainerLowest,
        shadowOffset = FlippShadow.Sm,
        shape = RoundedCornerShape(FlippRadius.Xl)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(FlippSpacing.GutterLg),
            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = FlippTheme.typography.labelLg,
                    color = InkColor,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isComplete) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Complete",
                            tint = colors.success,
                            modifier = Modifier
                                .size(16.dp)
                                .testTag("tool_progress_complete_icon")
                        )
                    }
                    Text(
                        text = "$displayPct%",
                        style = FlippTheme.typography.monoSm,
                        color = if (isComplete) colors.success else InkColor
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceContainerLow, CircleShape)
                    .border(FlippBorders.Ui, InkColor, CircleShape)
            ) {
                val fillFraction = animatedProgress.coerceAtLeast(0.03f)
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fillFraction)
                        .fillMaxHeight()
                        .background(barFillColor, CircleShape)
                ) {
                    if (shimmerOffset >= -0.35f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        colorStops = arrayOf(
                                            (shimmerOffset - 0.25f).coerceIn(0f, 1f) to Color.Transparent,
                                            shimmerOffset.coerceIn(0f, 1f) to Color.White.copy(alpha = 0.42f),
                                            (shimmerOffset + 0.25f).coerceIn(0f, 1f) to Color.Transparent
                                        )
                                    ),
                                    CircleShape
                                )
                        )
                    }
                }
            }
            if (!detail.isNullOrBlank()) {
                Text(
                    text = detail,
                    style = FlippTheme.typography.bodyMd,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Stitch Candy Mint (`#6BE689`) completion card with SAF Save CTA (supports repeated saves!),
 * optional Share CTA via FileProvider, and Reset/Process Another button.
 */
@Composable
fun StitchCompletionCard(
    title: String,
    metadata: String,
    onSaveClick: () -> Unit,
    onResetClick: () -> Unit,
    modifier: Modifier = Modifier,
    saveLabel: String = "Save File",
    resetLabel: String = "Process Another",
    onShareClick: (() -> Unit)? = null,
    savedNotice: String? = null
) {
    val colors = FlippTheme.colors

    CandyShadowSurface(
        modifier = modifier.fillMaxWidth(),
        containerColor = colors.candyMint,
        shadowOffset = FlippShadow.Md,
        shape = RoundedCornerShape(FlippRadius.Xl),
        testTag = "tool_completion_card"
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(FlippSpacing.GutterLg),
            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(colors.candyYellow, CircleShape)
                        .border(FlippBorders.Ui, InkColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Complete",
                        tint = InkColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = title,
                        style = FlippTheme.typography.titleLg,
                        color = InkColor
                    )
                    Text(
                        text = metadata,
                        style = FlippTheme.typography.monoSm,
                        color = InkColor.copy(alpha = 0.85f)
                    )
                }
            }

            if (!savedNotice.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surfaceContainerLowest, RoundedCornerShape(14.dp))
                        .border(FlippBorders.Ui, InkColor, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = savedNotice,
                        style = FlippTheme.typography.labelMd,
                        color = colors.success
                    )
                }
            }

            StitchStickyActionFooter(
                text = saveLabel,
                icon = CandyIcons.Download,
                onClick = onSaveClick,
                containerColor = colors.candyYellow,
                contentColor = InkColor,
                testTag = "completion_save_button"
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
            ) {
                if (onShareClick != null) {
                    CandyPillButton(
                        text = "Share",
                        leadingIcon = Icons.Rounded.Share,
                        onClick = onShareClick,
                        containerColor = colors.surfaceContainerLowest,
                        contentColor = InkColor,
                        modifier = Modifier.weight(0.8f),
                        testTag = "completion_share_button"
                    )
                }
                CandyPillButton(
                    text = resetLabel,
                    leadingIcon = Icons.Rounded.Refresh,
                    onClick = onResetClick,
                    containerColor = colors.surfaceContainerLowest,
                    contentColor = InkColor,
                    modifier = Modifier.weight(1.2f),
                    testTag = "completion_reset_button"
                )
            }
        }
    }
}

/**
 * Stitch Error Card (`#FFDAD6` container, `#93000A` high-contrast text, retry pill).
 */
@Composable
fun StitchErrorCard(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    retryLabel: String = "Try Again"
) {
    val colors = FlippTheme.colors
    CandyShadowSurface(
        modifier = modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.errorContainer,
        shadowOffset = FlippShadow.Md,
        shape = RoundedCornerShape(FlippRadius.Xl),
        testTag = "tool_error_card"
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(FlippSpacing.GutterLg),
            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
        ) {
            Text(
                text = "Something went wrong",
                style = FlippTheme.typography.titleLg,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Text(
                text = message,
                style = FlippTheme.typography.bodyLg,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            CandyPillButton(
                text = retryLabel,
                leadingIcon = Icons.Rounded.Refresh,
                onClick = onRetry,
                containerColor = colors.surfaceContainerLowest,
                contentColor = InkColor,
                testTag = "tool_error_retry_button"
            )
        }
    }
}

/**
 * Compact honest info notice card (e.g., Android SAF save notice, lossless compression note,
 * embedded-text extraction note).
 */
@Composable
fun StitchInfoCallout(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = CandyIcons.ShieldCheck,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer
) {
    CandyShadowSurface(
        modifier = modifier.fillMaxWidth(),
        containerColor = containerColor,
        shadowOffset = FlippShadow.Sm,
        shape = RoundedCornerShape(FlippRadius.Default)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = InkColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = text,
                style = FlippTheme.typography.bodyMd,
                color = InkColor,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * Consistent Candy Brutalism section container (`24dp` radius, `2dp` `#111111` border, `cb-shadow-md`).
 */
@Composable
fun StitchConfigCard(
    modifier: Modifier = Modifier,
    containerColor: Color = FlippTheme.colors.surfaceContainerLowest,
    shadowColor: Color = FlippTheme.colors.shadow,
    content: @Composable BoxScope.() -> Unit
) {
    CandyShadowSurface(
        modifier = modifier.fillMaxWidth(),
        containerColor = containerColor,
        shadowColor = shadowColor,
        shadowOffset = FlippShadow.Md,
        shape = RoundedCornerShape(FlippRadius.Xl),
        content = content
    )
}

/**
 * Shares a live [ScratchArtifact] through Android's [FileProvider] without persisting user files
 * outside app cache or logging paths.
 */
fun shareScratchArtifact(
    context: Context,
    artifact: ScratchArtifact?,
    mimeType: String,
    chooserTitle: String = "Share file"
) {
    if (artifact == null || artifact.isClosed || !artifact.file.isFile || artifact.file.length() <= 0L) {
        Toast.makeText(context, "Processed file is no longer available. Please process again.", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            artifact.file
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, contentUri)
            clipData = ClipData.newUri(context.contentResolver, artifact.file.name, contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(chooser)
    } catch (e: Exception) {
        AppLogger.e("ToolChrome", "Unable to share processed artifact", e)
        Toast.makeText(context, "Unable to open share sheet.", Toast.LENGTH_SHORT).show()
    }
}

/**
 * Copies a live [ScratchArtifact] to a user-selected SAF destination on [Dispatchers.IO].
 * Preserves the scratch artifact so the user can save again or share from Stage 4 Completed.
 */
fun saveScratchArtifactToUri(
    context: Context,
    scope: CoroutineScope,
    artifactState: ScratchArtifactState,
    destinationUri: Uri?,
    successToast: String = "Saved successfully!",
    failureToastPrefix: String = "Failed to save",
    onSuccess: () -> Unit = {},
    onMissingArtifact: () -> Unit = {},
    onFailure: (String) -> Unit = {}
) {
    if (destinationUri == null) return
    val artifact = artifactState.value
    if (!artifactState.isAvailable || artifact == null) {
        Toast.makeText(context, "Temporary result expired. Please process the file again.", Toast.LENGTH_SHORT).show()
        onMissingArtifact()
        return
    }
    scope.launch {
        try {
            withContext(Dispatchers.IO) {
                artifact.copyTo(context, destinationUri)
            }
            Toast.makeText(context, successToast, Toast.LENGTH_SHORT).show()
            onSuccess()
        } catch (e: Exception) {
            AppLogger.e("ToolChrome", "Unable to export scratch artifact", e)
            val detail = "Check available storage or write permissions and retry."
            Toast.makeText(context, "$failureToastPrefix. $detail", Toast.LENGTH_SHORT).show()
            onFailure(detail)
        }
    }
}

fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024f)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024f * 1024f))
    }
}
