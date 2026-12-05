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
import androidx.compose.foundation.verticalScroll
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
import com.example.screens.FlippProInfoSheet
import com.example.screens.FlippQuickMenuSheet
import com.example.screens.FlippTopShellHeader
import com.example.screens.RootTab
import com.example.screens.SessionInspectedFile
import com.example.screens.SettingsScreen
import com.example.screens.ToolsDirectoryScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.MyApplicationTheme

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
        clearStaleScratchFiles(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                lightScrim = AndroidColor.TRANSPARENT,
                darkScrim = AndroidColor.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.auto(
                lightScrim = AndroidColor.TRANSPARENT,
                darkScrim = AndroidColor.TRANSPARENT
            )
        )
        setContent {
            var themeMode by rememberSaveable { mutableStateOf(AppThemeMode.SYSTEM) }
            val systemDark = isSystemInDarkTheme()
            val isDark = when (themeMode) {
                AppThemeMode.SYSTEM -> systemDark
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }

            DisposableEffect(isDark) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (isDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                )
                onDispose {}
            }

            MyApplicationTheme(darkTheme = isDark) {
                MainApp(
                    themeMode = themeMode,
                    onThemeModeChange = { themeMode = it }
                )
            }
        }
    }
}

@Composable
fun MainApp(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    onThemeModeChange: (AppThemeMode) -> Unit = {}
) {
    var selectedTab by rememberSaveable { mutableStateOf(RootTab.HOME) }
    var activeToolScreen by rememberSaveable { mutableStateOf<String?>(null) }
    var showMenuSheet by rememberSaveable { mutableStateOf(false) }
    var showProSheet by rememberSaveable { mutableStateOf(false) }
    val sessionFiles = remember { mutableStateListOf<SessionInspectedFile>() }

    // Back press exits tool screens back to their parent tab, or returns to Home from non-Home tabs
    BackHandler(enabled = activeToolScreen != null || selectedTab != RootTab.HOME) {
        if (activeToolScreen != null) {
            activeToolScreen = null
        } else {
            selectedTab = RootTab.HOME
        }
    }

    val openTool: (String) -> Unit = { key ->
        if (key == "privacy") {
            activeToolScreen = null
            selectedTab = RootTab.SETTINGS
        } else {
            activeToolScreen = key
        }
    }

    if (activeToolScreen != null) {
        val onBackFromTool: () -> Unit = { activeToolScreen = null }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            when (activeToolScreen) {
                // Phase 1: High Traffic Conversion
                "pdf_png" -> PdfToPngScreen(onBack = onBackFromTool)
                "image_pdf" -> ImagesToPdfScreen(onBack = onBackFromTool)
                "merge_pdf" -> MergePdfScreen(onBack = onBackFromTool)
                "split_pdf" -> SplitPdfScreen(onBack = onBackFromTool)
                // Phase 2: Security & Stamping
                "protect_pdf" -> ProtectPdfScreen(onBack = onBackFromTool)
                "unlock_pdf" -> UnlockPdfScreen(onBack = onBackFromTool)
                "add_page_num" -> AddPageNumScreen(onBack = onBackFromTool)
                "add_watermark" -> AddWatermarkScreen(onBack = onBackFromTool)
                "sign_pdf" -> SignPdfScreen(onBack = onBackFromTool)
                // Phase 3: Content Extraction & Text Conversion
                "pdf_text" -> PdfToTextScreen(onBack = onBackFromTool)
                "text_pdf" -> TextToPdfScreen(onBack = onBackFromTool)
                "pdf_word" -> PdfToWordScreen(onBack = onBackFromTool)
                // Phase 4: Page Management & Optimization
                "compress_pdf" -> CompressPdfScreen(onBack = onBackFromTool)
                "delete_pdf" -> DeletePdfPagesScreen(onBack = onBackFromTool)
                "rearrange_pdf" -> RearrangePdfScreen(onBack = onBackFromTool)
                // Phase 5: Interactive Editor
                "edit_pdf" -> EditPdfScreen(onBack = onBackFromTool)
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
                        onSearchClick = { selectedTab = RootTab.TOOLS },
                        onProClick = { showProSheet = true }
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
                        onToolClick = openTool,
                        contentPadding = innerPadding
                    )
                    RootTab.SETTINGS -> SettingsScreen(
                        themeMode = themeMode,
                        onThemeModeChange = onThemeModeChange,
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

        FlippProInfoSheet(
            visible = showProSheet,
            onOpenSettings = { selectedTab = RootTab.SETTINGS },
            onDismiss = { showProSheet = false }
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
            .verticalScroll(rememberScrollState())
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
