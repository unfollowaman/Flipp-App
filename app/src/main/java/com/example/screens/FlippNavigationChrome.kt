package com.example.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.navigation.NavigationDirection
import com.example.navigation.flippDestinationTransform
import com.example.ui.components.CandyIconButton
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyShadowSurface
import com.example.ui.components.FlippWordmark
import com.example.ui.components.drawFluidNavPill
import com.example.ui.components.rememberFluidNavPillState
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippMotion
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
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
 * Stable, immutable action bundle passed from [com.example.MainApp] to [FlippShellContent].
 */
@Immutable
data class FlippShellActions(
    val onMenuClick: () -> Unit,
    val onTabSelected: (RootTab) -> Unit,
    val onOpenTool: (String) -> Unit,
    val onOpenToolForFile: (String, Uri) -> Unit,
    val onOpenFileActions: (SessionInspectedFile) -> Unit = {},
    val onFileInspected: (SessionInspectedFile) -> Unit,
    val onRemoveFile: (Uri) -> Unit,
    val onClearFiles: () -> Unit,
    val onThumbnailLoaded: (Uri, Bitmap) -> Unit,
    val onOpenLicenses: () -> Unit,
    val onHeroEntranceCompleted: () -> Unit
)

@Composable
internal fun FlippShellContent(
    selectedTab: RootTab,
    isHomeVisible: Boolean,
    hasPlayedHeroEntrance: Boolean,
    tabStateHolder: SaveableStateHolder,
    reducedMotion: Boolean,
    sessionFiles: List<SessionInspectedFile>,
    actions: FlippShellActions
) {
    var pendingSearchFocus by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        val useNavigationRail = maxWidth >= 600.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (useNavigationRail) {
                FlippNavigationRail(
                    selectedTab = selectedTab,
                    onTabSelected = actions.onTabSelected
                )
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.surface,
                topBar = {
                    FlippTopShellHeader(
                        onMenuClick = actions.onMenuClick,
                        onLogoClick = { actions.onTabSelected(RootTab.HOME) },
                        onSearchClick = {
                            pendingSearchFocus = true
                            actions.onTabSelected(RootTab.TOOLS)
                        }
                    )
                },
                bottomBar = {
                    if (!useNavigationRail) {
                        FlippBottomNavBar(
                            selectedTab = selectedTab,
                            onTabSelected = actions.onTabSelected
                        )
                    }
                }
            ) { innerPadding ->
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        flippDestinationTransform(NavigationDirection.TAB_SWITCH, reducedMotion)
                    },
                    label = "flippShellTab"
                ) { currentTab ->
                    tabStateHolder.SaveableStateProvider(currentTab.route) {
                        when (currentTab) {
                            RootTab.HOME -> CandyHomeScreen(
                                onToolClick = actions.onOpenTool,
                                onViewAllToolsClick = { actions.onTabSelected(RootTab.TOOLS) },
                                onPrivacyBannerClick = { actions.onTabSelected(RootTab.SETTINGS) },
                                contentPadding = innerPadding,
                                isVisible = isHomeVisible,
                                hasPlayedHeroEntrance = hasPlayedHeroEntrance,
                                onHeroEntranceCompleted = actions.onHeroEntranceCompleted
                            )
                            RootTab.TOOLS -> ToolsDirectoryScreen(
                                onToolClick = actions.onOpenTool,
                                pendingSearchFocus = pendingSearchFocus,
                                onConsumeSearchFocus = { pendingSearchFocus = false },
                                contentPadding = innerPadding
                            )
                            RootTab.FILES -> FilesHubScreen(
                                sessionFiles = sessionFiles,
                                onFileInspected = actions.onFileInspected,
                                onRemoveFile = actions.onRemoveFile,
                                onClearSessionFiles = actions.onClearFiles,
                                onToolClick = actions.onOpenTool,
                                onToolWithFileClick = actions.onOpenToolForFile,
                                onOpenFileActions = actions.onOpenFileActions,
                                onThumbnailLoaded = actions.onThumbnailLoaded,
                                contentPadding = innerPadding
                            )
                            RootTab.SETTINGS -> SettingsScreen(
                                onOpenLicenses = actions.onOpenLicenses,
                                contentPadding = innerPadding
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Sticky Stitch Candy Brutalism top app shell header.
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
 * Persistent 4-tab Stitch Candy Brutalism Bottom Navigation Bar with fluid active pill.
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
            .clip(CircleShape)
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = contentColor),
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
            .clip(CircleShape)
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = contentColor),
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
