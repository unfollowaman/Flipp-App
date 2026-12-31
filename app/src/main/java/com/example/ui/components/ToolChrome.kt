package com.example.ui.components

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.navigation.LocalGenieAnchorRegistry
import com.example.navigation.LocalHostedInFlippNav
import com.example.navigation.predictiveBackPreviewTransform
import com.example.navigation.trackGenieBackButtonBounds
import com.example.ui.theme.DarkOnSurface
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippMotion
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import com.example.ui.theme.contentColorForCandyOrSurface
import com.example.ui.theme.rememberPrefersReducedMotion
import kotlinx.coroutines.CancellationException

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
 * - Predictive Back support when rendered standalone (`!LocalHostedInFlippNav.current`), while
 *   deferring to `MainApp`'s coordinated shell reveal when hosted in Flipp's main navigator.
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
    val genieRegistry = LocalGenieAnchorRegistry.current
    val reducedMotion = rememberPrefersReducedMotion()
    val hostedInNav = LocalHostedInFlippNav.current
    val currentOnBack by rememberUpdatedState(onBack)
    var menuExpanded by remember { mutableStateOf(false) }
    var standalonePredictiveProgress by remember { mutableFloatStateOf(0f) }
    var standaloneSwipeLeft by remember { mutableStateOf(true) }

    PredictiveBackHandler(enabled = !hostedInNav) { progressFlow ->
        try {
            progressFlow.collect { backEvent ->
                genieRegistry?.clearBackButtonExit()
                standaloneSwipeLeft = backEvent.swipeEdge == BackEventCompat.EDGE_LEFT
                standalonePredictiveProgress = backEvent.progress
            }
            standalonePredictiveProgress = 0f
            currentOnBack()
        } catch (_: CancellationException) {
            standalonePredictiveProgress = 0f
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .predictiveBackPreviewTransform(
                progress = standalonePredictiveProgress,
                swipeEdgeLeft = standaloneSwipeLeft,
                reducedMotion = reducedMotion
            ),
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
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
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
                            onClick = {
                                genieRegistry?.armBackButtonExit()
                                onBack()
                            },
                            modifier = Modifier.trackGenieBackButtonBounds(),
                            containerColor = colors.candyLavender,
                            contentColor = colors.onCandyLavender,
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
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            shadowOffset = FlippShadow.Sm,
                            visualSize = 44.dp,
                            testTag = "tool_overflow_button"
                        )
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            modifier = Modifier
                                .background(colors.surfaceContainerLowest)
                                .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                        ) {
                            if (onReset != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = resetLabel,
                                            style = FlippTheme.typography.labelLg,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurface,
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
                            .widthIn(max = 600.dp)
                            .fillMaxWidth()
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
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            val columnModifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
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
                            .background(
                                colors.candyYellow.copy(alpha = if (colors.isDark) 0.28f else 1f),
                                CircleShape
                            )
                    )
                    Text(
                        text = title,
                        style = FlippTheme.typography.displayLgMobile,
                        color = MaterialTheme.colorScheme.onSurface,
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
                contentColor = colors.onCandyYellow,
                shadowColor = colors.shadow,
                testTag = primaryButtonTestTag
            )
        }

        if (featureRows.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = FlippSpacing.GutterXs),
                verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
            ) {
                featureRows.forEach { row ->
                    val resolvedBadge = colors.resolveCandyColor(row.badgeColor)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                    ) {
                        CandyShadowSurface(
                            containerColor = resolvedBadge,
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
                                    tint = colors.onCandyColor(resolvedBadge),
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
                                color = MaterialTheme.colorScheme.onSurface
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
    val reducedMotion = rememberPrefersReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val shape = RoundedCornerShape(FlippRadius.Xl)
    val shadowOffset = FlippShadow.Sm
    val pressShift by animateDpAsState(
        targetValue = if (isPressed) FlippMotion.PressTranslation.coerceAtMost(shadowOffset) else 0.dp,
        animationSpec = FlippMotion.pressSnapDpSpec(reducedMotion),
        label = "dashedUploadPress"
    )
    val resolvedBadge = colors.resolveCandyColor(badgeColor)
    val rippleColor = if (colors.surfaceContainerLowest.luminance() > 0.42f) InkColor else DarkOnSurface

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
        val dashedBorderColor = MaterialTheme.colorScheme.outline
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val px = pressShift.toPx()
                    translationX = px
                    translationY = px
                }
                .clip(shape)
                .background(colors.surfaceContainerLowest, shape)
                .drawBehind {
                    val strokePx = FlippBorders.Ui.toPx()
                    val half = strokePx / 2f
                    drawRoundRect(
                        color = dashedBorderColor,
                        topLeft = Offset(half, half),
                        size = Size(size.width - strokePx, size.height - strokePx),
                        cornerRadius = CornerRadius(FlippRadius.Xl.toPx()),
                        style = Stroke(width = strokePx, pathEffect = stitchDashedBorderEffect)
                    )
                }
                .testTag(testTag)
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(bounded = true, color = rippleColor),
                    role = Role.Button,
                    onClickLabel = title,
                    onClick = onClick
                )
                .padding(FlippSpacing.GutterLg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
        ) {
            CandyShadowSurface(
                containerColor = resolvedBadge,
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
                        tint = colors.onCandyColor(resolvedBadge),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Text(
                text = title,
                style = FlippTheme.typography.titleMd,
                color = MaterialTheme.colorScheme.onSurface,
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
    val resolvedContainer = colors.resolveCandyColor(containerColor)
    val resolvedBadge = colors.resolveCandyColor(badgeColor)
    val primaryTextColor = if (resolvedContainer == colors.candyLavender) {
        colors.onCandyLavender
    } else {
        contentColorForCandyOrSurface(resolvedContainer)
    }
    val secondaryTextColor = if (resolvedContainer == colors.candyLavender) {
        colors.onCandyLavender.copy(alpha = 0.78f)
    } else {
        colors.onSurfaceVariant
    }

    CandyShadowSurface(
        modifier = modifier.fillMaxWidth(),
        containerColor = resolvedContainer,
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
                        .background(resolvedBadge, CircleShape)
                        .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = badgeIcon,
                        contentDescription = null,
                        tint = colors.onCandyColor(resolvedBadge),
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
                        color = primaryTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = metadata,
                        style = FlippTheme.typography.monoSm,
                        color = secondaryTextColor,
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
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = changeInteractionSource,
                        indication = ripple(
                            bounded = true,
                            color = if (changePressed) colors.onCandyYellow else MaterialTheme.colorScheme.onSurface
                        ),
                        role = Role.Button,
                        onClickLabel = "Change selected document",
                        onClick = onChangeClick
                    )
                    .testTag("change_document_button"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            val s = if (changePressed) 0.96f else 1f
                            scaleX = s
                            scaleY = s
                        }
                        .background(
                            if (changePressed) colors.candyYellow else colors.surfaceContainerLow,
                            CircleShape
                        )
                        .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = changeLabel,
                        style = FlippTheme.typography.labelMd,
                        color = if (changePressed) colors.onCandyYellow else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
