package com.example

import android.content.Context
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.screens.CandyHomeScreen
import com.example.screens.CandyPrivacyDetailsSection
import com.example.screens.FilesHubScreen
import com.example.screens.FlippBottomNavBar
import com.example.screens.FlippNavigationRail
import com.example.screens.FlippQuickMenuSheet
import com.example.screens.FlippTopShellHeader
import com.example.screens.RootTab
import com.example.screens.SessionInspectedFile
import com.example.screens.SettingsScreen
import com.example.screens.OpenSourceLicensesScreen
import com.example.scanner.ui.PdfScannerScreen
import com.example.screens.ToolsDirectoryScreen
import com.example.ui.components.elasticVerticalScroll
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.MyApplicationTheme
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
                MainApp(
                    themeMode = AppThemeMode.LIGHT,
                    onThemeModeChange = {}
                )
            }
        }
    }
}

@Composable
fun MainApp(
    themeMode: AppThemeMode = AppThemeMode.LIGHT,
    onThemeModeChange: (AppThemeMode) -> Unit = {}
) {
    var selectedTab by rememberSaveable { mutableStateOf(RootTab.HOME) }
    var activeToolScreen by rememberSaveable { mutableStateOf<String?>(null) }
    var showMenuSheet by rememberSaveable { mutableStateOf(false) }
    val sessionFiles = remember { mutableStateListOf<SessionInspectedFile>() }
    val toolSessionViewModel: ToolSessionViewModel = viewModel()

    val closeActiveTool: () -> Unit = {
        val current = activeToolScreen
        if (current != null) {
            toolSessionViewModel.clearTool(current)
            activeToolScreen = null
        }
    }

    // Back press exits tool screens back to their parent tab, or returns to Home from non-Home tabs
    BackHandler(enabled = activeToolScreen != null || selectedTab != RootTab.HOME) {
        if (activeToolScreen != null) {
            closeActiveTool()
        } else {
            selectedTab = RootTab.HOME
        }
    }

    val openTool: (String) -> Unit = { key ->
        if (key == "privacy") {
            closeActiveTool()
            selectedTab = RootTab.SETTINGS
        } else {
            activeToolScreen = key
        }
    }

    if (activeToolScreen != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            when (activeToolScreen) {
                "pdf_png" -> PdfToPngScreen(onBack = closeActiveTool)
                "image_pdf" -> ImagesToPdfScreen(onBack = closeActiveTool)
                "merge_pdf" -> MergePdfScreen(onBack = closeActiveTool)
                "split_pdf" -> SplitPdfScreen(onBack = closeActiveTool)
                "protect_pdf" -> ProtectPdfScreen(onBack = closeActiveTool)
                "unlock_pdf" -> UnlockPdfScreen(onBack = closeActiveTool)
                "add_page_num" -> AddPageNumScreen(onBack = closeActiveTool)
                "add_watermark" -> AddWatermarkScreen(onBack = closeActiveTool)
                "sign_pdf" -> SignPdfScreen(onBack = closeActiveTool)
                "pdf_text" -> PdfToTextScreen(onBack = closeActiveTool)
                "text_pdf" -> TextToPdfScreen(onBack = closeActiveTool)
                "pdf_word" -> PdfToWordScreen(onBack = closeActiveTool)
                "compress_pdf" -> CompressPdfScreen(onBack = closeActiveTool)
                "delete_pdf" -> DeletePdfPagesScreen(onBack = closeActiveTool)
                "rearrange_pdf" -> RearrangePdfScreen(onBack = closeActiveTool)
                "edit_pdf" -> EditPdfScreen(onBack = closeActiveTool)
                "pdf_scanner" -> PdfScannerScreen(onBack = closeActiveTool)
                "open_source_licenses" -> OpenSourceLicensesScreen(onBack = closeActiveTool)
                else -> activeToolScreen = null
            }
        }
        return
    }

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
                    onTabSelected = { selectedTab = it }
                )
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.surface,
                topBar = {
                    FlippTopShellHeader(
                        onMenuClick = { showMenuSheet = true },
                        onLogoClick = { selectedTab = RootTab.HOME },
                        onSearchClick = { selectedTab = RootTab.TOOLS }
                    )
                },
                bottomBar = {
                    if (!useNavigationRail) {
                        FlippBottomNavBar(
                            selectedTab = selectedTab,
                            onTabSelected = { selectedTab = it }
                        )
                    }
                }
            ) { innerPadding ->
                when (selectedTab) {
                    RootTab.HOME -> CandyHomeScreen(
                        onToolClick = openTool,
                        onViewAllToolsClick = { selectedTab = RootTab.TOOLS },
                        onPrivacyBannerClick = { selectedTab = RootTab.SETTINGS },
                        contentPadding = innerPadding
                    )
                    RootTab.TOOLS -> ToolsDirectoryScreen(
                        onToolClick = openTool,
                        contentPadding = innerPadding
                    )
                    RootTab.FILES -> FilesHubScreen(
                        sessionFiles = sessionFiles,
                        onFileInspected = { inspected ->
                            sessionFiles.removeAll { it.uri == inspected.uri }
                            sessionFiles.add(0, inspected)
                        },
                        onRemoveFile = { uri ->
                            sessionFiles.removeAll { it.uri == uri }
                        },
                        onToolClick = openTool,
                        contentPadding = innerPadding
                    )
                    RootTab.SETTINGS -> SettingsScreen(
                        themeMode = themeMode,
                        onThemeModeChange = onThemeModeChange,
                        onOpenLicenses = { activeToolScreen = "open_source_licenses" },
                        contentPadding = innerPadding
                    )
                }
            }
        }
        FlippQuickMenuSheet(
            visible = showMenuSheet,
            themeMode = themeMode,
            onThemeModeChange = onThemeModeChange,
            onNavigateTab = { selectedTab = it },
            onOpenTool = openTool,
            onDismiss = { showMenuSheet = false }
        )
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
