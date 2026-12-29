package com.example

import android.content.Context
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.navigation.FlippDestination
import com.example.navigation.FlippNavigationViewModel
import com.example.navigation.LocalHostedInFlippNav
import com.example.navigation.NavigationDirection
import com.example.navigation.PredictiveBackBackdropScrim
import com.example.navigation.flippDestinationTransform
import com.example.navigation.predictiveBackPreviewTransform
import com.example.scanner.ui.PdfScannerScreen
import com.example.screens.CandyHomeScreen
import com.example.screens.CandyPrivacyDetailsSection
import com.example.screens.FilesHubScreen
import com.example.screens.FlippBottomNavBar
import com.example.screens.FlippNavigationRail
import com.example.screens.FlippQuickMenuSheet
import com.example.screens.FlippTopShellHeader
import com.example.screens.OpenSourceLicensesScreen
import com.example.screens.RootTab
import com.example.screens.SettingsScreen
import com.example.screens.ToolsDirectoryScreen
import com.example.ui.components.elasticVerticalScroll
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.rememberPrefersReducedMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

val PAGE_NUM_POSITIONS_LIST = listOf(
    Pair("top-left", "Top Left"),
    Pair("top-center", "Top Center"),
    Pair("top-right", "Top Right"),
    Pair("bottom-left", "Bottom Left"),
    Pair("bottom-center", "Bottom Center"),
    Pair("bottom-right", "Bottom Right")
)

val WATERMARK_POSITIONS_LIST = listOf(
    Pair("top-left", "Top Left"),
    Pair("top-center", "Top Center"),
    Pair("top-right", "Top Right"),
    Pair("center", "Center"),
    Pair("bottom-left", "Bottom Left"),
    Pair("bottom-center", "Bottom Center"),
    Pair("bottom-right", "Bottom Right")
)

val WATERMARK_COLORS_LIST = listOf(
    Pair("#000000", "Black"),
    Pair("#FFFFFF", "White"),
    Pair("#FF0000", "Red"),
    Pair("#0000FF", "Blue")
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch(Dispatchers.IO) {
            clearStaleScratchFiles(applicationContext)
            com.example.ocr.FlippOcrSubsystem.initialize(applicationContext)
        }
        // Flipp is light-only Candy Brutalism: enforce dark icons on light system bars regardless of OS theme.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                scrim = AndroidColor.TRANSPARENT,
                darkScrim = AndroidColor.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                scrim = AndroidColor.TRANSPARENT,
                darkScrim = AndroidColor.TRANSPARENT
            )
        )
        setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp()
            }
        }
    }
}

@Composable
fun MainApp(
    navViewModel: FlippNavigationViewModel = viewModel(),
    toolSessionViewModel: ToolSessionViewModel = viewModel()
) {
    val navState by navViewModel.uiState.collectAsStateWithLifecycle()
    val sessionFiles by toolSessionViewModel.sessionFiles.collectAsStateWithLifecycle()
    val reducedMotion = rememberPrefersReducedMotion()
    val tabStateHolder = rememberSaveableStateHolder()

    var predictiveBackProgress by remember { mutableFloatStateOf(0f) }
    var predictiveSwipeEdgeLeft by remember { mutableStateOf(true) }

    val closeTopDetail: () -> Unit = remember(navViewModel, toolSessionViewModel) {
        {
            navViewModel.navigateBack { closedKey ->
                toolSessionViewModel.clearTool(closedKey)
            }
        }
    }

    val openTool: (String) -> Unit = remember(navViewModel, toolSessionViewModel) {
        { key ->
            navViewModel.openTool(key) { clearedKeys ->
                clearedKeys.forEach(toolSessionViewModel::clearTool)
            }
        }
    }

    val selectTab: (RootTab) -> Unit = remember(navViewModel, toolSessionViewModel) {
        { tab ->
            navViewModel.selectTab(tab) { clearedKeys ->
                clearedKeys.forEach(toolSessionViewModel::clearTool)
            }
        }
    }

    // Coordinated Predictive Back for top-level tool screens (Scanner owns its own internal steps & discard dialog).
    PredictiveBackHandler(
        enabled = navState.detailStack.isNotEmpty() &&
            !navState.isQuickMenuVisible &&
            navState.currentToolKey != "pdf_scanner"
    ) { progressFlow ->
        try {
            progressFlow.collect { backEvent ->
                predictiveSwipeEdgeLeft = backEvent.swipeEdge == BackEventCompat.EDGE_LEFT
                predictiveBackProgress = backEvent.progress
            }
            predictiveBackProgress = 0f
            closeTopDetail()
        } catch (_: CancellationException) {
            predictiveBackProgress = 0f
        }
    }

    // Return from secondary shell tabs (Tools / Files / Settings) back to Home on Back.
    PredictiveBackHandler(
        enabled = navState.detailStack.isEmpty() &&
            !navState.isQuickMenuVisible &&
            navState.selectedTab != RootTab.HOME
    ) { progressFlow ->
        try {
            progressFlow.collect { backEvent ->
                predictiveSwipeEdgeLeft = backEvent.swipeEdge == BackEventCompat.EDGE_LEFT
                predictiveBackProgress = backEvent.progress
            }
            predictiveBackProgress = 0f
            navViewModel.navigateBack()
        } catch (_: CancellationException) {
            predictiveBackProgress = 0f
        }
    }

    AnimatedContent(
        targetState = navState.currentDetail,
        transitionSpec = {
            flippDestinationTransform(navState.lastDirection, reducedMotion)
        },
        label = "flippRootNavigator"
    ) { activeDetail ->
        if (activeDetail != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                // Only render the underlying shell surface while the user is actively dragging Predictive Back
                // so resting screens keep a clean single-screen semantics tree.
                if (predictiveBackProgress > 0.001f) {
                    FlippShellContent(
                        selectedTab = navState.selectedTab,
                        tabStateHolder = tabStateHolder,
                        reducedMotion = reducedMotion,
                        sessionFiles = sessionFiles,
                        onMenuClick = {},
                        onTabSelected = {},
                        onOpenTool = {},
                        onFileInspected = {},
                        onRemoveFile = {},
                        onOpenLicenses = {}
                    )
                    PredictiveBackBackdropScrim(progress = predictiveBackProgress)
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface)
                        .predictiveBackPreviewTransform(
                            progress = predictiveBackProgress,
                            swipeEdgeLeft = predictiveSwipeEdgeLeft,
                            reducedMotion = reducedMotion
                        )
                ) {
                    CompositionLocalProvider(LocalHostedInFlippNav provides true) {
                        DetailDestinationContent(
                            destination = activeDetail,
                            onBack = closeTopDetail
                        )
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface)
                    .predictiveBackPreviewTransform(
                        progress = if (navState.selectedTab != RootTab.HOME) predictiveBackProgress else 0f,
                        swipeEdgeLeft = predictiveSwipeEdgeLeft,
                        reducedMotion = reducedMotion
                    )
            ) {
                FlippShellContent(
                    selectedTab = navState.selectedTab,
                    tabStateHolder = tabStateHolder,
                    reducedMotion = reducedMotion,
                    sessionFiles = sessionFiles,
                    onMenuClick = navViewModel::openQuickMenu,
                    onTabSelected = selectTab,
                    onOpenTool = openTool,
                    onFileInspected = toolSessionViewModel::addSessionFile,
                    onRemoveFile = { uri -> toolSessionViewModel.removeSessionFile(uri) },
                    onOpenLicenses = { openTool(FlippDestination.KEY_OPEN_SOURCE_LICENSES) }
                )

                FlippQuickMenuSheet(
                    visible = navState.isQuickMenuVisible,
                    onNavigateTab = selectTab,
                    onOpenTool = openTool,
                    onDismiss = navViewModel::dismissQuickMenu
                )
            }
        }
    }
}

@Composable
private fun FlippShellContent(
    selectedTab: RootTab,
    tabStateHolder: androidx.compose.runtime.saveable.SaveableStateHolder,
    reducedMotion: Boolean,
    sessionFiles: List<com.example.screens.SessionInspectedFile>,
    onMenuClick: () -> Unit,
    onTabSelected: (RootTab) -> Unit,
    onOpenTool: (String) -> Unit,
    onFileInspected: (com.example.screens.SessionInspectedFile) -> Unit,
    onRemoveFile: (android.net.Uri) -> Unit,
    onOpenLicenses: () -> Unit
) {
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
                    onTabSelected = onTabSelected
                )
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.surface,
                topBar = {
                    FlippTopShellHeader(
                        onMenuClick = onMenuClick,
                        onLogoClick = { onTabSelected(RootTab.HOME) },
                        onSearchClick = { onTabSelected(RootTab.TOOLS) }
                    )
                },
                bottomBar = {
                    if (!useNavigationRail) {
                        FlippBottomNavBar(
                            selectedTab = selectedTab,
                            onTabSelected = onTabSelected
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
                                onToolClick = onOpenTool,
                                onViewAllToolsClick = { onTabSelected(RootTab.TOOLS) },
                                onPrivacyBannerClick = { onTabSelected(RootTab.SETTINGS) },
                                contentPadding = innerPadding
                            )
                            RootTab.TOOLS -> ToolsDirectoryScreen(
                                onToolClick = onOpenTool,
                                contentPadding = innerPadding
                            )
                            RootTab.FILES -> FilesHubScreen(
                                sessionFiles = sessionFiles,
                                onFileInspected = onFileInspected,
                                onRemoveFile = onRemoveFile,
                                onToolClick = onOpenTool,
                                contentPadding = innerPadding
                            )
                            RootTab.SETTINGS -> SettingsScreen(
                                onOpenLicenses = onOpenLicenses,
                                contentPadding = innerPadding
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailDestinationContent(
    destination: FlippDestination,
    onBack: () -> Unit
) {
    val screenKey = FlippDestination.routeKeyOf(destination) ?: return
    when (screenKey) {
        "pdf_png" -> PdfToPngScreen(onBack = onBack)
        "image_pdf" -> ImagesToPdfScreen(onBack = onBack)
        "merge_pdf" -> MergePdfScreen(onBack = onBack)
        "split_pdf" -> SplitPdfScreen(onBack = onBack)
        "protect_pdf" -> ProtectPdfScreen(onBack = onBack)
        "unlock_pdf" -> UnlockPdfScreen(onBack = onBack)
        "add_page_num" -> AddPageNumScreen(onBack = onBack)
        "add_watermark" -> AddWatermarkScreen(onBack = onBack)
        "sign_pdf" -> SignPdfScreen(onBack = onBack)
        "pdf_text" -> PdfToTextScreen(onBack = onBack)
        "text_pdf" -> TextToPdfScreen(onBack = onBack)
        "pdf_word" -> PdfToWordScreen(onBack = onBack)
        "compress_pdf" -> CompressPdfScreen(onBack = onBack)
        "delete_pdf" -> DeletePdfPagesScreen(onBack = onBack)
        "rearrange_pdf" -> RearrangePdfScreen(onBack = onBack)
        "edit_pdf" -> EditPdfScreen(onBack = onBack)
        "pdf_scanner" -> PdfScannerScreen(onBack = onBack)
        FlippDestination.KEY_OPEN_SOURCE_LICENSES -> OpenSourceLicensesScreen(onBack = onBack)
        else -> onBack()
    }
}

// Backward-compatible entry points delegating to the Candy Brutalism screens
@Composable
fun HomeScreen(onScreenNavigate: (String) -> Unit) {
    CandyHomeScreen(
        onToolClick = onScreenNavigate,
        onViewAllToolsClick = {},
        onPrivacyBannerClick = { onScreenNavigate("privacy") },
        contentPadding = PaddingValues(0.dp)
    )
}

@Composable
fun PrivacyScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .elasticVerticalScroll(rememberScrollState())
            .padding(FlippSpacing.PageMargin)
    ) {
        CandyPrivacyDetailsSection()
    }
}

data class ToolItem(
    val badge: String,
    val title: String,
    val desc: String,
    val screenKey: String,
    val badgeColor: Color,
    val icon: String,
    val badgeBgColor: Color? = null
)

/**
 * Sweeps cache directory on app launch to purge any orphaned scratch files from previous runs.
 */
fun clearStaleScratchFiles(context: Context) {
    ScratchFileManager.clearStaleScratchFiles(context.cacheDir)
}
