package com.example.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.components.CandyComicSpark
import com.example.ui.components.CandyIconButton
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyPillButton
import com.example.ui.components.CandyShadowSurface
import com.example.ui.components.FlippWordmark
import com.example.ui.components.HeroPdfIllustration
import com.example.ui.components.drawFluidNavPill
import com.example.ui.components.elasticVerticalScroll
import com.example.ui.components.rememberFluidNavPillState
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
 * Sticky Stitch Candy Brutalism top app shell header (Files 03–06):
 * Warm cream `#FAF8F2` background, yellow circular Menu button, Flipp wordmark with pink underline
 * & spark, and circular white Search button on the right.
 */
@Composable
fun FlippTopShellHeader(
    onMenuClick: () -> Unit,
    onLogoClick: () -> Unit,
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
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
            horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
        ) {
            CandyIconButton(
                icon = Icons.Rounded.Menu,
                contentDescription = "Open menu",
                onClick = onMenuClick,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shadowOffset = FlippShadow.Sm,
                visualSize = 44.dp,
                shape = CircleShape,
                testTag = "header_menu_button"
            )
            FlippWordmark(
                onClick = onLogoClick,
                modifier = Modifier.testTag("header_flipp_wordmark")
            )
        }

        CandyIconButton(
            icon = Icons.Rounded.Search,
            contentDescription = "Search PDF tools",
            onClick = onSearchClick,
            containerColor = colors.surfaceContainerLowest,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowOffset = FlippShadow.Sm,
            visualSize = 44.dp,
            shape = CircleShape,
            testTag = "header_search_button"
        )
    }
}

/**
 * Persistent 4-tab Stitch Candy Brutalism Bottom Navigation Bar (`cb-shadow-nav: 0dp 5dp #FF4D94`,
 * rounded-t-xl 24dp corners, 2dp #111111 border, active #FFE01B yellow pill).
 */
@Composable
fun FlippBottomNavBar(
    selectedTab: RootTab,
    onTabSelected: (RootTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    val outlineColor = MaterialTheme.colorScheme.outline
    val primaryColor = MaterialTheme.colorScheme.primary
    val navShape = RoundedCornerShape(topStart = FlippRadius.Xl, topEnd = FlippRadius.Xl)
    val density = LocalDensity.current
    val reducedMotion = rememberPrefersReducedMotion()

    val shadowPx = with(density) { FlippShadow.Xs.toPx() }
    val borderPx = with(density) { FlippBorders.Ui.toPx() }
    val spacingPx = with(density) { FlippSpacing.GutterSm.toPx() }
    val velocityRefPx = with(density) { 420.dp.toPx() }

    val selectedIndex = RootTab.entries.indexOf(selectedTab).coerceAtLeast(0)
    var navRowSize by remember { mutableStateOf(IntSize.Zero) }

    val targetRect = remember(navRowSize, selectedIndex, spacingPx, shadowPx) {
        val tabCount = RootTab.entries.size
        if (navRowSize.width <= 0 || navRowSize.height <= 0 || tabCount <= 0) {
            null
        } else {
            val totalSpacing = spacingPx * (tabCount - 1)
            val slotWidth = ((navRowSize.width - totalSpacing) / tabCount).coerceAtLeast(1f)
            val left = selectedIndex * (slotWidth + spacingPx)
            Rect(
                left = left,
                top = 0f,
                right = (left + slotWidth - shadowPx).coerceAtLeast(left + 1f),
                bottom = (navRowSize.height.toFloat() - shadowPx).coerceAtLeast(1f)
            )
        }
    }

    val fluidPillSimulator = rememberFluidNavPillState(
        selectedIndex = selectedIndex,
        targetRect = targetRect,
        reducedMotion = reducedMotion
    )
    val reusablePillPath = remember { Path() }
    var selectedTabPressed by remember { mutableStateOf(false) }
    LaunchedEffect(selectedIndex) {
        selectedTabPressed = false
    }
    val selectedPressShift by animateDpAsState(
        targetValue = if (selectedTabPressed) {
            FlippMotion.PressTranslation.coerceAtMost(FlippShadow.Xs)
        } else {
            0.dp
        },
        animationSpec = FlippMotion.pressSnapDpSpec(reducedMotion),
        label = "bottomNavSelectedPress"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(top = 4.dp)
            .drawBehind {
                // Stitch signature pink offset accent behind top rounded edge (.cb-shadow-nav)
                drawRoundRect(
                    color = colors.shadowPink,
                    topLeft = Offset(0f, (-4).dp.toPx()),
                    size = size,
                    cornerRadius = CornerRadius(FlippRadius.Xl.toPx(), FlippRadius.Xl.toPx())
                )
            }
            .clip(navShape)
            .background(colors.surfaceContainerLowest, navShape)
            .border(FlippBorders.Ui, outlineColor, navShape)
            .navigationBarsPadding()
            .padding(horizontal = FlippSpacing.GutterMd, vertical = FlippSpacing.GutterSm)
            .testTag("bottom_navigation_bar")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { size ->
                    if (navRowSize != size) {
                        navRowSize = size
                    }
                }
                .drawBehind {
                    drawFluidNavPill(
                        simulator = fluidPillSimulator,
                        fillColor = primaryColor,
                        borderColor = outlineColor,
                        shadowColor = colors.shadow,
                        borderWidthPx = borderPx,
                        shadowOffsetPx = shadowPx,
                        pressShiftPx = selectedPressShift.toPx(),
                        velocityReferencePx = velocityRefPx,
                        reusablePath = reusablePillPath
                    )
                }
                .testTag("bottom_nav_fluid_pill_layer")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RootTab.entries.forEach { tab ->
                    val isSelected = tab == selectedTab
                    BottomNavBarTabSlot(
                        tab = tab,
                        selected = isSelected,
                        pressShiftDp = if (isSelected) selectedPressShift else 0.dp,
                        onPressedChange = { pressed ->
                            if (isSelected) {
                                selectedTabPressed = pressed
                            }
                        },
                        onClick = { onTabSelected(tab) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomNavBarTabSlot(
    tab: RootTab,
    selected: Boolean,
    pressShiftDp: Dp,
    onPressedChange: (Boolean) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    LaunchedEffect(isPressed, selected) {
        if (selected) {
            onPressedChange(isPressed)
        }
    }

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
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick
            )
            .testTag("bottom_nav_${tab.route}")
            .padding(end = FlippShadow.Xs, bottom = FlippShadow.Xs),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    if (selected && pressShiftDp.value != 0f) {
                        val px = pressShiftDp.toPx()
                        translationX = px
                        translationY = px
                    }
                }
                .padding(vertical = 6.dp, horizontal = FlippSpacing.GutterXs),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(
                imageVector = if (selected) tab.selectedIcon else tab.icon,
                contentDescription = tab.label,
                tint = contentColor,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = tab.label,
                style = if (selected) {
                    FlippTheme.typography.labelMd.copy(fontWeight = FontWeight.ExtraBold)
                } else {
                    FlippTheme.typography.labelMd
                },
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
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
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = rememberPrefersReducedMotion()
    val pressShift by animateDpAsState(
        targetValue = if (isPressed) FlippMotion.PressTranslation.coerceAtMost(FlippShadow.Xs) else 0.dp,
        animationSpec = FlippMotion.pressSnapDpSpec(reducedMotion),
        label = "bottomNavTabPress"
    )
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
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick
            )
            .testTag("bottom_nav_${tab.route}"),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            CandyShadowSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val px = pressShift.toPx()
                        translationX = px
                        translationY = px
                    },
                containerColor = MaterialTheme.colorScheme.primary,
                borderColor = MaterialTheme.colorScheme.outline,
                shadowColor = colors.shadow,
                shadowOffset = (FlippShadow.Xs - pressShift).coerceAtLeast(0.dp),
                shape = CircleShape
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp, horizontal = FlippSpacing.GutterXs),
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
                        style = FlippTheme.typography.labelMd.copy(fontWeight = FontWeight.ExtraBold),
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
                    .padding(vertical = 8.dp, horizontal = FlippSpacing.GutterXs),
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
                    style = FlippTheme.typography.labelMd,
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
 * Authoritative Stitch Flipp Home Screen (`a._home_quick_actions_tools/code.html`):
 * 1. Hero (7-col headline + "One App." pill + 5-col folded PDF illustration)
 * 2. Quick-Access 2x2 Featured Tool Cards (Yellow, Pink, Blue w/ "W", Mint)
 * 3. All Tools 4x2 Preview Grid with signature #FF4D94 pink shadows & circular pastel icons
 * 4. Candy-Lavender Privacy Guarantee Banner with yellow shield & spark accent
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
                .widthIn(max = FlippSpacing.ContentMaxWidth)
                .elasticVerticalScroll(scrollState)
                .padding(
                    start = FlippSpacing.PageMargin,
                    end = FlippSpacing.PageMargin,
                    top = FlippSpacing.GutterXs,
                    bottom = 24.dp
                ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Hero Section (7-col copy + 5-col vector PDF illustration)
            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXs)
            ) {
                Column(
                    modifier = Modifier.weight(7f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "All Your\nPDF Tools",
                            style = FlippTheme.typography.displayLgMobile,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "in",
                                style = FlippTheme.typography.displayLgMobile,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            CandyShadowSurface(
                                containerColor = colors.candyYellow,
                                borderColor = InkColor,
                                shadowColor = colors.shadow,
                                shadowOffsetX = 2.dp,
                                shadowOffsetY = 3.dp,
                                shape = CircleShape
                            ) {
                                Text(
                                    text = "One App.",
                                    style = FlippTheme.typography.displayLgMobile,
                                    color = colors.onCandyYellow,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = "Edit, convert, compress and manage PDFs — fast, private and offline.",
                        style = FlippTheme.typography.bodyMd,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Box(
                    modifier = Modifier.weight(5f),
                    contentAlignment = Alignment.Center
                ) {
                    HeroPdfIllustration(modifier = Modifier.size(136.dp))
                }
            }

            // 2. Quick-Access 2x2 Grid (Compress, PDF to Images, PDF to Word, Merge)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FlippToolCatalog.quickAccessTools.chunked(2).forEach { rowTools ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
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
                        shadowColor = colors.shadowPink,
                        shadowOffset = FlippShadow.Pink,
                        visualHeight = 38.dp,
                        testTag = "home_view_all_button"
                    )
                }

                // 4x2 Tile Grid with signature pink hard-offset shadows (cb-shadow-pink-lg: 2dp 4dp #FF4D94)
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
                shape = RoundedCornerShape(FlippRadius.Xl),
                onClick = onPrivacyBannerClick,
                onClickLabel = "Open privacy and offline guarantee details",
                testTag = "home_privacy_banner"
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = FlippSpacing.GutterLg, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                    ) {
                        CandyYellowShieldIcon(modifier = Modifier.size(40.dp))

                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .height(38.dp)
                                .background(InkColor)
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Your Files Stay on Your Device.",
                                style = FlippTheme.typography.titleMd.copy(fontWeight = FontWeight.ExtraBold),
                                color = colors.onCandyLavender
                            )
                            Text(
                                text = "No uploads • No account • 100% private",
                                style = FlippTheme.typography.bodyMd,
                                color = colors.onCandyLavender
                            )
                        }
                    }
                    CandyComicSpark(
                        color = InkColor,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 10.dp, end = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun CandyYellowShieldIcon(modifier: Modifier = Modifier) {
    val colors = FlippTheme.colors
    Canvas(modifier = modifier) {
        val sx = size.width / 42f
        val sy = size.height / 44f
        val shield = Path().apply {
            moveTo(21f * sx, 3f * sy)
            lineTo(37f * sx, 9.5f * sy)
            lineTo(37f * sx, 21.5f * sy)
            cubicTo(37f * sx, 31.2f * sy, 29.8f * sx, 39f * sy, 21f * sx, 41.5f * sy)
            cubicTo(12.2f * sx, 39f * sy, 5f * sx, 31.2f * sy, 5f * sx, 21.5f * sy)
            lineTo(5f * sx, 9.5f * sy)
            close()
        }
        drawPath(shield, colors.candyYellow)
        drawPath(shield, InkColor, style = Stroke(width = 2.8f * sx, join = StrokeJoin.Round))
        val check = Path().apply {
            moveTo(14.5f * sx, 22f * sy)
            lineTo(19f * sx, 26.5f * sy)
            lineTo(28f * sx, 17.5f * sy)
        }
        drawPath(
            check,
            InkColor,
            style = Stroke(width = 3f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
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
        shadowOffsetX = 2.dp,
        shadowOffsetY = 4.dp,
        shape = RoundedCornerShape(FlippRadius.Xl),
        onClick = onClick,
        onClickLabel = "Open ${tool.title} tool",
        testTag = "tool_card_${tool.screenKey}"
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 76.dp)
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .border(FlippBorders.Ui, InkColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (tool.monogram != null) {
                        Text(
                            text = tool.monogram,
                            style = FlippTheme.typography.titleMd.copy(fontWeight = FontWeight.ExtraBold),
                            color = InkColor
                        )
                    } else {
                        Icon(
                            imageVector = tool.icon,
                            contentDescription = null,
                            tint = InkColor,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                Text(
                    text = tool.shortTitle,
                    style = FlippTheme.typography.labelLg.copy(fontWeight = FontWeight.ExtraBold),
                    color = InkColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = InkColor,
                modifier = Modifier.size(18.dp)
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
        shadowColor = colors.shadowPink,
        shadowOffsetX = FlippShadow.PinkLgX,
        shadowOffsetY = FlippShadow.PinkLgY,
        shape = RoundedCornerShape(FlippRadius.Xl),
        onClick = onClick,
        onClickLabel = "Open ${tool.title} tool",
        testTag = "tool_card_${tool.screenKey}"
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 96.dp)
                .padding(FlippSpacing.GutterSm),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm, Alignment.CenterVertically)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(tool.candyColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = tool.icon,
                    contentDescription = null,
                    tint = InkColor,
                    modifier = Modifier.size(22.dp)
                )
            }
            Text(
                text = tool.shortTitle,
                style = FlippTheme.typography.labelSm.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Candy Brutalism bottom sheet overlay honoring exact Stitch motion specs:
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
                        .widthIn(max = FlippSpacing.ContentMaxWidth)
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
 * Functional Quick Menu Bottom Sheet opened by the top-left yellow circular Menu button.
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
            QuickMenuActionRow("PDF Scanner (Camera)", colors.candyYellow, "quick_menu_pdf_scanner") {
                onDismiss()
                onOpenTool("pdf_scanner")
            }
            QuickMenuActionRow("All 17 PDF & Image Tools", colors.candyPink, "quick_menu_all_tools") {
                onDismiss()
                onNavigateTab(RootTab.TOOLS)
            }
            QuickMenuActionRow("My Files (Session SAF)", colors.candyBlue, "quick_menu_files") {
                onDismiss()
                onNavigateTab(RootTab.FILES)
            }
            QuickMenuActionRow("Images to PDF", colors.candyMint, "quick_menu_images_pdf") {
                onDismiss()
                onOpenTool("image_pdf")
            }
            QuickMenuActionRow("Privacy & Settings", colors.candyLavender, "quick_menu_settings") {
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
    testTag: String,
    onClick: () -> Unit
) {
    val colors = FlippTheme.colors
    CandyShadowSurface(
        modifier = Modifier.fillMaxWidth(),
        containerColor = colors.surfaceContainerLow,
        borderColor = MaterialTheme.colorScheme.outline,
        shadowColor = colors.shadow,
        shadowOffset = FlippShadow.Sm,
        shape = CircleShape,
        onClick = onClick,
        onClickLabel = label,
        testTag = testTag
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = FlippSpacing.MinTouchTarget)
                .padding(horizontal = FlippSpacing.GutterLg, vertical = FlippSpacing.GutterSm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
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
