package com.example.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.bottomBorder
import com.example.ui.components.CandyComicSpark
import com.example.ui.components.CandyFilterChip
import com.example.ui.components.CandyIconButton
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyPillButton
import com.example.ui.components.CandyShadowSurface
import com.example.ui.components.FlippWordmark
import com.example.ui.components.HeroPdfIllustration
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippMotion
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import com.example.ui.theme.rememberPrefersReducedMotion

enum class RootTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector
) {
    HOME("home", "Home", Icons.Rounded.Home, Icons.Rounded.Home),
    TOOLS("tools", "Tools", CandyIcons.GridView, CandyIcons.GridViewFilled),
    FILES("files", "Files", CandyIcons.Folder, CandyIcons.FolderFilled),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings, Icons.Rounded.Settings)
}

/**
 * Sticky Candy Brutalism top app shell header matching Document #2.
 */
@Composable
fun FlippTopShellHeader(
    onMenuClick: () -> Unit,
    onLogoClick: () -> Unit,
    onSearchClick: () -> Unit,
    onProClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surfaceContainerLowest)
            .statusBarsPadding()
            .bottomBorder(FlippBorders.Ui, MaterialTheme.colorScheme.outline)
            .padding(
                start = FlippSpacing.GutterLg,
                end = FlippSpacing.GutterLg,
                top = FlippSpacing.GutterSm,
                bottom = FlippSpacing.GutterSm
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
        ) {
            CandyIconButton(
                icon = Icons.Rounded.Menu,
                contentDescription = "Open menu",
                onClick = onMenuClick,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                testTag = "header_menu_button"
            )
            FlippWordmark(
                onClick = onLogoClick,
                modifier = Modifier.testTag("header_flipp_wordmark")
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXs)
        ) {
            CandyIconButton(
                icon = Icons.Rounded.Search,
                contentDescription = "Search PDF tools",
                onClick = onSearchClick,
                containerColor = colors.surfaceContainerLowest,
                contentColor = MaterialTheme.colorScheme.onSurface,
                testTag = "header_search_button"
            )
            CandyPillButton(
                text = "Pro",
                leadingIcon = CandyIcons.WorkspacePremium,
                onClick = onProClick,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                testTag = "header_pro_pill"
            )
        }
    }
}

/**
 * Persistent 4-tab Candy Brutalism Bottom Navigation Bar for compact phones.
 */
@Composable
fun FlippBottomNavBar(
    selectedTab: RootTab,
    onTabSelected: (RootTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    val outlineColor = MaterialTheme.colorScheme.outline
    val navShape = RoundedCornerShape(topStart = FlippRadius.Xl, topEnd = FlippRadius.Xl)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .drawBehind {
                // Canonical #0D0D0D top-offset accent behind docked bar (Option A)
                drawRoundRect(
                    color = colors.shadow,
                    topLeft = Offset(0f, (-3).dp.toPx()),
                    size = size,
                    cornerRadius = CornerRadius(FlippRadius.Xl.toPx(), FlippRadius.Xl.toPx())
                )
            }
            .clip(navShape)
            .background(colors.surfaceContainerLowest, navShape)
            .border(FlippBorders.Ui, outlineColor, navShape)
            .navigationBarsPadding()
            .padding(horizontal = FlippSpacing.GutterSm, vertical = FlippSpacing.GutterSm)
            .testTag("bottom_navigation_bar")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RootTab.entries.forEach { tab ->
                val isSelected = tab == selectedTab
                BottomNavTabItem(
                    tab = tab,
                    selected = isSelected,
                    onClick = { onTabSelected(tab) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun BottomNavTabItem(
    tab: RootTab,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Box(
        modifier = modifier
            .sizeIn(minHeight = FlippSpacing.MinTouchTarget)
            .selectable(
                selected = selected,
                role = Role.Tab,
                onClick = onClick
            )
            .testTag("bottom_nav_${tab.route}"),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            CandyShadowSurface(
                modifier = Modifier.fillMaxWidth(),
                containerColor = MaterialTheme.colorScheme.primary,
                borderColor = MaterialTheme.colorScheme.outline,
                shadowColor = colors.shadow,
                shadowOffset = FlippShadow.Sm,
                shape = CircleShape
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp, horizontal = FlippSpacing.GutterSm),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = tab.selectedIcon,
                        contentDescription = tab.label,
                        tint = contentColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = tab.label,
                        style = FlippTheme.typography.labelSm,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .padding(vertical = 8.dp, horizontal = FlippSpacing.GutterSm),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = tab.label,
                    tint = contentColor,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = tab.label,
                    style = FlippTheme.typography.labelSm,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Adaptive Candy Brutalism Navigation Rail for tablets & foldables (>= 600dp width).
 */
@Composable
fun FlippNavigationRail(
    selectedTab: RootTab,
    onTabSelected: (RootTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(96.dp)
            .background(colors.surfaceContainerLowest)
            .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = FlippSpacing.GutterSm, vertical = FlippSpacing.GutterLg)
            .testTag("navigation_rail"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
    ) {
        RootTab.entries.forEach { tab ->
            BottomNavTabItem(
                tab = tab,
                selected = tab == selectedTab,
                onClick = { onTabSelected(tab) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Redesigned Flipp Home Screen implementing Reference Document #2 verbatim
 * with semantic Light/Dark Candy Brutalism tokens and adaptive tablet width constraints.
 */
@Composable
fun CandyHomeScreen(
    onToolClick: (String) -> Unit,
    onViewAllToolsClick: () -> Unit,
    onPrivacyBannerClick: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val colors = FlippTheme.colors
    val scrollState = rememberScrollState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .padding(contentPadding),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .verticalScroll(scrollState)
                .padding(
                    start = FlippSpacing.PageMargin,
                    end = FlippSpacing.PageMargin,
                    top = FlippSpacing.GutterXs,
                    bottom = 28.dp
                ),
            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXl)
        ) {
            // 1. Hero Section (7-col copy + 5-col vector PDF illustration)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = FlippSpacing.GutterXs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
            ) {
                Column(
                    modifier = Modifier.weight(7f),
                    verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "All Your PDF Tools in",
                            style = FlippTheme.typography.displayLgMobile,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        CandyShadowSurface(
                            containerColor = colors.candyYellow,
                            borderColor = InkColor,
                            shadowColor = colors.shadow,
                            shadowOffset = FlippShadow.Sm,
                            shape = RoundedCornerShape(FlippRadius.Sm)
                        ) {
                            Text(
                                text = "One App.",
                                style = FlippTheme.typography.displayLgMobile,
                                color = colors.onCandyYellow,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = "Edit, convert, compress and manage PDFs — fast, private and offline.",
                        style = FlippTheme.typography.bodyMd,
                        color = colors.onSurfaceVariant
                    )
                }

                Box(
                    modifier = Modifier.weight(5f),
                    contentAlignment = Alignment.Center
                ) {
                    HeroPdfIllustration()
                }
            }

            // 1.5 Featured Offline PDF Scanner CTA Banner
            CandyShadowSurface(
                modifier = Modifier.fillMaxWidth(),
                containerColor = colors.candyYellow,
                borderColor = InkColor,
                shadowColor = colors.shadow,
                shadowOffset = FlippShadow.Md,
                shape = RoundedCornerShape(FlippRadius.Lg),
                onClick = { onToolClick("pdf_scanner") },
                onClickLabel = "Open PDF Scanner",
                testTag = "tool_card_pdf_scanner"
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(FlippSpacing.GutterMd),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(FlippRadius.Default))
                            .background(Color.White)
                            .border(FlippBorders.Ui, InkColor, RoundedCornerShape(FlippRadius.Default)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = CandyIcons.DocumentScanner,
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
                            text = "PDF Scanner",
                            style = FlippTheme.typography.titleLg,
                            color = InkColor
                        )
                        Text(
                            text = "Scan, auto-crop, enhance & annotate A4 PDFs offline.",
                            style = FlippTheme.typography.bodyMd,
                            color = InkColor
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = InkColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // 2. Quick-Access 2x2 Grid (Compress, PDF to Images, PDF to Word, Merge)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
            ) {
                FlippToolCatalog.quickAccessTools.chunked(2).forEach { rowTools ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                    ) {
                        rowTools.forEach { tool ->
                            QuickAccessToolCard(
                                tool = tool,
                                onClick = { onToolClick(tool.screenKey) },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                    }
                }
            }

            // 3. All Tools Preview Section (Header + 4x2 Pink-Shadow Grid)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXs)
                    ) {
                        Text(
                            text = "All Tools",
                            style = FlippTheme.typography.headlineLg,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        CandyComicSpark()
                    }
                    CandyPillButton(
                        text = "View All",
                        trailingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                        onClick = onViewAllToolsClick,
                        containerColor = colors.surfaceContainerLowest,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shadowColor = colors.shadow,
                        visualHeight = 36.dp,
                        testTag = "home_view_all_button"
                    )
                }

                // 4x2 Tile Grid
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                ) {
                    FlippToolCatalog.homePreviewTools.chunked(4).forEach { rowItems ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                        ) {
                            rowItems.forEach { tool ->
                                PreviewToolTile(
                                    tool = tool,
                                    onClick = { onToolClick(tool.screenKey) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                        }
                    }
                }
            }

            // 4. Privacy Guarantee Banner (candy-lavender card-elevated)
            CandyShadowSurface(
                modifier = Modifier.fillMaxWidth(),
                containerColor = colors.candyLavender,
                borderColor = InkColor,
                shadowColor = colors.shadow,
                shadowOffset = FlippShadow.Md,
                shape = RoundedCornerShape(FlippRadius.Lg),
                onClick = onPrivacyBannerClick,
                onClickLabel = "Open privacy and offline guarantee details",
                testTag = "home_privacy_banner"
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(FlippSpacing.GutterMd),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(FlippRadius.Default))
                            .background(colors.candyYellow)
                            .border(FlippBorders.Ui, InkColor, RoundedCornerShape(FlippRadius.Default)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = CandyIcons.VerifiedUserFilled,
                            contentDescription = "Verified offline privacy",
                            tint = InkColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(38.dp)
                            .background(InkColor.copy(alpha = 0.30f))
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Your Files Stay on Your Device.",
                            style = FlippTheme.typography.titleMd,
                            color = colors.onCandyLavender
                        )
                        Text(
                            text = "No uploads • No account • 100% private",
                            style = FlippTheme.typography.bodyMd,
                            color = colors.onCandyLavender
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickAccessToolCard(
    tool: FlippToolEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    CandyShadowSurface(
        modifier = modifier,
        containerColor = tool.candyColor,
        borderColor = InkColor,
        shadowColor = colors.shadow,
        shadowOffset = FlippShadow.Md,
        shape = RoundedCornerShape(FlippRadius.Md),
        onClick = onClick,
        onClickLabel = "Open ${tool.title} tool",
        testTag = "tool_card_${tool.screenKey}"
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .padding(FlippSpacing.GutterMd),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(FlippRadius.Default))
                        .background(Color.White)
                        .border(FlippBorders.Ui, InkColor, RoundedCornerShape(FlippRadius.Default)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = tool.icon,
                        contentDescription = null,
                        tint = InkColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = tool.shortTitle,
                    style = FlippTheme.typography.titleMd,
                    color = InkColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = InkColor,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun PreviewToolTile(
    tool: FlippToolEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    CandyShadowSurface(
        modifier = modifier,
        containerColor = colors.surfaceContainerLowest,
        borderColor = MaterialTheme.colorScheme.outline,
        shadowColor = colors.shadow,
        shadowOffset = FlippShadow.Sm,
        shape = RoundedCornerShape(FlippRadius.Md),
        onClick = onClick,
        onClickLabel = "Open ${tool.title} tool",
        testTag = "tool_card_${tool.screenKey}"
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 84.dp)
                .padding(FlippSpacing.GutterSm),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(FlippRadius.Default))
                    .background(tool.candyColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = tool.icon,
                    contentDescription = null,
                    tint = InkColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = tool.shortTitle,
                style = FlippTheme.typography.labelSm,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Candy Brutalism bottom sheet overlay honoring exact Document #1 motion specs:
 * sheet-enter (240ms, cubic-bezier(0.2, 0, 0, 1)) and sheet-exit (160ms, cubic-bezier(0.4, 0, 1, 1)).
 */
@Composable
fun CandyBottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = FlippTheme.colors
    val outline = MaterialTheme.colorScheme.outline
    val reducedMotion = rememberPrefersReducedMotion()
    val enterMs = if (reducedMotion) 0 else FlippMotion.SheetEnterDurationMs
    val exitMs = if (reducedMotion) 0 else FlippMotion.SheetExitDurationMs
    val sheetShape = RoundedCornerShape(topStart = FlippRadius.Xl, topEnd = FlippRadius.Xl)

    if (visible) {
        BackHandler(onBack = onDismiss)
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(
            animationSpec = tween(
                durationMillis = enterMs,
                easing = FlippMotion.SheetEnterEasing
            )
        ),
        exit = fadeOut(
            animationSpec = tween(
                durationMillis = exitMs,
                easing = FlippMotion.SheetExitEasing
            )
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(InkColor.copy(alpha = 0.50f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.BottomCenter
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = slideInVertically(
                    initialOffsetY = { it },
                    animationSpec = tween(
                        durationMillis = enterMs,
                        easing = FlippMotion.SheetEnterEasing
                    )
                ),
                exit = slideOutVertically(
                    targetOffsetY = { it },
                    animationSpec = tween(
                        durationMillis = exitMs,
                        easing = FlippMotion.SheetExitEasing
                    )
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .clip(sheetShape)
                        .background(colors.surfaceContainerLowest, sheetShape)
                        .border(FlippBorders.Ui, outline, sheetShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = FlippSpacing.GutterLg, vertical = FlippSpacing.GutterMd),
                    verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(42.dp)
                            .height(4.dp)
                            .background(outline.copy(alpha = 0.35f), CircleShape)
                    )
                    content()
                }
            }
        }
    }
}

/**
 * Functional Quick Menu Bottom Sheet opened by the top-left yellow Menu button.
 */
@Composable
fun FlippQuickMenuSheet(
    visible: Boolean,
    themeMode: AppThemeMode,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onNavigateTab: (RootTab) -> Unit,
    onOpenTool: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = FlippTheme.colors
    CandyBottomSheet(visible = visible, onDismiss = onDismiss) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FlippWordmark()
            Text(
                text = "17 OFFLINE TOOLS",
                style = FlippTheme.typography.monoSm,
                color = colors.onSurfaceVariant
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)) {
            Text(
                text = "Quick Jump",
                style = FlippTheme.typography.labelLg,
                color = MaterialTheme.colorScheme.onSurface
            )
            QuickMenuActionRow("PDF Scanner (Camera)", colors.candyYellow) {
                onDismiss()
                onOpenTool("pdf_scanner")
            }
            QuickMenuActionRow("All 17 PDF & Image Tools", colors.candyPink) {
                onDismiss()
                onNavigateTab(RootTab.TOOLS)
            }
            QuickMenuActionRow("Inspect a Document (SAF)", colors.candyBlue) {
                onDismiss()
                onNavigateTab(RootTab.FILES)
            }
            QuickMenuActionRow("Images to PDF", colors.candyMint) {
                onDismiss()
                onOpenTool("image_pdf")
            }
            QuickMenuActionRow("Privacy & Settings", colors.candyLavender) {
                onDismiss()
                onNavigateTab(RootTab.SETTINGS)
            }
        }

        Spacer(modifier = Modifier.height(FlippSpacing.GutterXs))
    }
}

@Composable
private fun QuickMenuActionRow(
    label: String,
    accent: Color,
    onClick: () -> Unit
) {
    val colors = FlippTheme.colors
    CandyShadowSurface(
        modifier = Modifier.fillMaxWidth(),
        containerColor = colors.surfaceContainerLow,
        borderColor = MaterialTheme.colorScheme.outline,
        shadowColor = colors.shadow,
        shadowOffset = FlippShadow.Sm,
        shape = RoundedCornerShape(FlippRadius.Default),
        onClick = onClick,
        onClickLabel = label
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = FlippSpacing.MinTouchTarget)
                .padding(horizontal = FlippSpacing.GutterMd, vertical = FlippSpacing.GutterSm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(accent)
                        .border(1.5.dp, InkColor, CircleShape)
                )
                Text(
                    text = label,
                    style = FlippTheme.typography.titleMd,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Transparent, honest "Pro — All 16 Tools Free Forever" sheet opened by the Pro pill.
 * Keeps the Document #2 header Pro pill meaningful with zero fake paywall or dead-end UI.
 */
@Composable
fun FlippProInfoSheet(
    visible: Boolean,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = FlippTheme.colors
    CandyBottomSheet(visible = visible, onDismiss = onDismiss) {
        CandyShadowSurface(
            modifier = Modifier.fillMaxWidth(),
            containerColor = colors.candyYellow,
            borderColor = InkColor,
            shadowColor = colors.shadow,
            shadowOffset = FlippShadow.Md,
            shape = RoundedCornerShape(FlippRadius.Lg)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FlippSpacing.GutterLg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(FlippRadius.Default))
                        .background(Color.White)
                        .border(FlippBorders.Ui, InkColor, RoundedCornerShape(FlippRadius.Default)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = CandyIcons.WorkspacePremium,
                        contentDescription = null,
                        tint = InkColor,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "All Pro Tools Unlocked",
                        style = FlippTheme.typography.headlineMd,
                        color = InkColor
                    )
                    Text(
                        text = "100% free, open-source, and offline — no subscription required.",
                        style = FlippTheme.typography.bodyMd,
                        color = InkColor
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)) {
            ProFeatureBullet("All 17 PDF, scanner & image utilities included with zero limits")
            ProFeatureBullet("Zero ads, zero trackers, and zero network permissions")
            ProFeatureBullet("AES-256 PDF protection & on-device processing")
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
        ) {
            CandyPillButton(
                text = "Privacy Details",
                onClick = {
                    onDismiss()
                    onOpenSettings()
                },
                containerColor = colors.surfaceContainerLow,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                testTag = "pro_sheet_privacy_button"
            )
            CandyPillButton(
                text = "Got It",
                onClick = onDismiss,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.weight(1f),
                testTag = "pro_sheet_close_button"
            )
        }
        Spacer(modifier = Modifier.height(FlippSpacing.GutterXs))
    }
}

@Composable
private fun ProFeatureBullet(text: String) {
    val colors = FlippTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(colors.candyMint)
                .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
        )
        Text(
            text = text,
            style = FlippTheme.typography.bodyMd,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
