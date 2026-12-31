package com.example

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.unit.dp
import com.example.screens.FlippToolCatalog
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CandyBrutalismHomeShellTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun homeScreenRendersStitchCandyBrutalismHeroQuickAccessPreviewAndPrivacyBanner() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp()
            }
        }
        composeTestRule.waitForIdle()

        // Top shell header (Stitch Files 03–06: Menu + Flipp + Search, no Pro pill)
        composeTestRule.onNodeWithTag("header_menu_button").assertExists()
        composeTestRule.onNodeWithText("Flipp").assertExists()
        composeTestRule.onNodeWithTag("header_search_button").assertExists()

        // Hero section
        composeTestRule.onNodeWithText("All Your\nPDF Tools").assertExists()
        composeTestRule.onNodeWithText("One App.").assertExists()
        composeTestRule.onNode(hasContentDescription("PDF document illustration")).assertExists()

        // 2x2 Quick-Access Grid (including fixed 45x45dp dark tool icon badges)
        FlippToolCatalog.quickAccessTools.forEach { tool ->
            composeTestRule.onNodeWithTag("tool_card_${tool.screenKey}").assertExists()
            composeTestRule.onNodeWithTag("tool_icon_badge_${tool.screenKey}", useUnmergedTree = true)
                .assertExists()
                .assertWidthIsEqualTo(45.dp)
                .assertHeightIsEqualTo(45.dp)
        }

        // All Tools 4x2 Preview Grid (scroll LazyColumn into view on compact test viewport)
        composeTestRule.onNodeWithTag("home_lazy_column")
            .performScrollToNode(hasText("All Tools"))
        composeTestRule.onNodeWithText("All Tools").assertExists()
        composeTestRule.onNodeWithTag("home_view_all_button").assertExists()
        FlippToolCatalog.homePreviewTools.forEach { tool ->
            composeTestRule.onNodeWithTag("home_lazy_column")
                .performScrollToNode(hasTestTag("tool_card_${tool.screenKey}"))
            composeTestRule.onNodeWithTag("tool_card_${tool.screenKey}").assertExists()
            composeTestRule.onNodeWithTag("tool_icon_badge_${tool.screenKey}", useUnmergedTree = true)
                .assertExists()
                .assertWidthIsEqualTo(45.dp)
                .assertHeightIsEqualTo(45.dp)
        }

        // All 4 icon badges in each 4x2 preview row share an identical top baseline
        FlippToolCatalog.homePreviewTools.chunked(4).forEach { rowTools ->
            val tops = rowTools.map { tool ->
                composeTestRule
                    .onNodeWithTag("tool_icon_badge_${tool.screenKey}", useUnmergedTree = true)
                    .fetchSemanticsNode()
                    .boundsInRoot
                    .top
            }
            val referenceTop = tops.first()
            tops.forEach { top ->
                assertTrue(
                    "Expected preview badges in row to share top baseline (tops=$tops)",
                    abs(top - referenceTop) < 1f
                )
            }
        }
        assertNotEquals(FlippToolCatalog.editPdf.iconRes, FlippToolCatalog.signPdf.iconRes)

        // Privacy Guarantee Banner navigates to Settings when tapped
        composeTestRule.onNodeWithTag("home_lazy_column")
            .performScrollToNode(hasTestTag("home_privacy_banner"))
        composeTestRule.onNodeWithTag("home_privacy_banner").assertExists()
        composeTestRule.onNodeWithText("Your Files Stay on Your Device.").assertExists()
        composeTestRule.onNodeWithTag("home_privacy_banner").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Settings & Privacy").assertExists()
    }

    @Test
    fun bottomNavigationBarSwitchesBetweenHomeToolsFilesAndSettings() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp()
            }
        }
        composeTestRule.waitForIdle()

        // Home is selected initially
        composeTestRule.onNodeWithTag("bottom_nav_home")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
            .assert(isSelected())

        // Switch to Tools tab and search for PDF Scanner & Unlock PDF
        composeTestRule.onNodeWithTag("bottom_nav_tools").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("All 17 Tools").assertExists()
        composeTestRule.onNodeWithTag("tools_search_input").performTextInput("Unlock")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("directory_tool_unlock_pdf").assertExists()
        composeTestRule.onNodeWithTag("directory_tool_icon_badge_unlock_pdf", useUnmergedTree = true)
            .assertExists()
            .assertWidthIsEqualTo(45.dp)
            .assertHeightIsEqualTo(45.dp)

        // Switch to Files tab (Stitch My Files)
        composeTestRule.onNodeWithTag("bottom_nav_files").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("My Files").assertExists()
        composeTestRule.onNodeWithTag("files_open_saf_button").assertExists()
        composeTestRule.onNodeWithTag("files_hub_list")
            .performScrollToNode(hasTestTag("files_clear_cache_button"))
        composeTestRule.onNodeWithTag("files_clear_cache_button").assertExists()

        // Switch to Settings tab and verify System / Light / Dark appearance chips
        composeTestRule.onNodeWithTag("bottom_nav_settings").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Settings & Privacy").assertExists()
        composeTestRule.onNodeWithTag("settings_clear_cache_button").assertExists()
        composeTestRule.onNodeWithTag("settings_theme_system").assertExists().assertIsSelected()
        composeTestRule.onNodeWithTag("settings_theme_light").assertExists()
        composeTestRule.onNodeWithTag("settings_theme_dark").assertExists().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_theme_dark").assertIsSelected()
        composeTestRule.onNodeWithTag("settings_theme_system").performClick()
        composeTestRule.waitForIdle()
    }

    @Test
    fun quickMenuNavigatesToPdfScannerAndBack() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp()
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("header_menu_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Quick Jump").assertExists()
        composeTestRule.onNodeWithTag("quick_menu_pdf_scanner").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("pdf_scanner_root").assertExists()
        composeTestRule.onNodeWithTag("scanner_back_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("One App.").assertExists()
    }

    @Test
    fun quickMenuJumpsToToolsDirectory() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp()
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("header_menu_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("quick_menu_all_tools").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("All 17 Tools").assertExists()
    }

    @Test
    fun filesHubRendersSessionBadgeAndForwardsFileUriToQuickActionTools() {
        val sampleUri = android.net.Uri.parse("content://com.example.test/sample.pdf")
        val sampleFile = com.example.screens.SessionInspectedFile(
            uri = sampleUri,
            name = "invoice_q4.pdf",
            sizeBytes = 1024L,
            mimeType = "application/pdf",
            pageCount = 4,
            thumbnail = null
        )
        var launchedTool: Pair<String, android.net.Uri>? = null

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                com.example.screens.FilesHubScreen(
                    sessionFiles = listOf(sampleFile),
                    onFileInspected = {},
                    onRemoveFile = {},
                    onToolClick = {},
                    onToolWithFileClick = { toolKey, uri -> launchedTool = toolKey to uri }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("files_session_count_badge").assertExists()
        composeTestRule.onNodeWithTag("files_filter_device").assertDoesNotExist()
        composeTestRule.onNodeWithText("invoice_q4.pdf").assertExists()
        composeTestRule.onNodeWithTag("session_file_action_compress").performClick()
        composeTestRule.waitForIdle()

        org.junit.Assert.assertEquals("compress_pdf" to sampleUri, launchedTool)
    }

    @Test
    fun editPdfStrokeSelectorMeetsMinimum48dpAndUpdatesSelection() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                var tier by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(1) }
                StrokeWidthSelectorRow(selectedTier = tier, onSelectTier = { tier = it })
            }
        }
        composeTestRule.onNodeWithTag("edit_stroke_medium").assertIsSelected().assertHeightIsAtLeast(48.dp)
        composeTestRule.onNodeWithTag("edit_stroke_bold").assertHeightIsAtLeast(48.dp).performClick()
        composeTestRule.onNodeWithTag("edit_stroke_bold").assertIsSelected()
        composeTestRule.onNodeWithTag("edit_stroke_medium").assertIsNotSelected()
    }
}
