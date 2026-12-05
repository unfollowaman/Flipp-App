package com.example

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.MyApplicationTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CandyBrutalismHomeShellTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun homeScreenRendersCandyBrutalismHeroScannerQuickAccessPreviewAndPrivacyBanner() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp()
            }
        }
        composeTestRule.waitForIdle()

        // Top shell header
        composeTestRule.onNodeWithTag("header_menu_button").assertExists()
        composeTestRule.onNodeWithText("Flipp").assertExists()
        composeTestRule.onNodeWithTag("header_search_button").assertExists()
        composeTestRule.onNodeWithTag("header_pro_pill").assertExists()

        // Hero section
        composeTestRule.onNodeWithText("All Your PDF Tools in").assertExists()
        composeTestRule.onNodeWithText("One App.").assertExists()
        composeTestRule.onNode(hasContentDescription("PDF document illustration")).assertExists()

        // Featured Offline PDF Scanner CTA
        composeTestRule.onNodeWithTag("tool_card_pdf_scanner").assertExists()

        // 2x2 Quick-Access Grid
        composeTestRule.onNodeWithTag("tool_card_compress_pdf").assertExists()
        composeTestRule.onNodeWithTag("tool_card_pdf_png").assertExists()
        composeTestRule.onNodeWithTag("tool_card_pdf_word").assertExists()
        composeTestRule.onNodeWithTag("tool_card_merge_pdf").assertExists()

        // All Tools 4x2 Preview Grid
        composeTestRule.onNodeWithText("All Tools").assertExists()
        composeTestRule.onNodeWithTag("home_view_all_button").assertExists()
        composeTestRule.onNodeWithTag("tool_card_pdf_text").assertExists()
        composeTestRule.onNodeWithTag("tool_card_split_pdf").assertExists()
        composeTestRule.onNodeWithTag("tool_card_protect_pdf").assertExists()
        composeTestRule.onNodeWithTag("tool_card_add_watermark").assertExists()
        composeTestRule.onNodeWithTag("tool_card_rearrange_pdf").assertExists()
        composeTestRule.onNodeWithTag("tool_card_delete_pdf").assertExists()
        composeTestRule.onNodeWithTag("tool_card_edit_pdf").assertExists()
        composeTestRule.onNodeWithTag("tool_card_sign_pdf").assertExists()

        // Privacy Guarantee Banner
        composeTestRule.onNodeWithTag("home_privacy_banner")
            .performScrollTo()
            .assertExists()
        composeTestRule.onNodeWithText("Your Files Stay on Your Device.").assertExists()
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
        composeTestRule.onNodeWithTag("directory_tool_pdf_scanner").assertExists()
        composeTestRule.onNodeWithTag("tools_search_input").performTextInput("Unlock")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("directory_tool_unlock_pdf").assertExists()

        // Switch to Files tab
        composeTestRule.onNodeWithTag("bottom_nav_files").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("files_open_saf_button").assertExists()
        composeTestRule.onNodeWithTag("files_clear_cache_button").assertExists()

        // Switch to Settings tab (light-only, no dark mode toggle)
        composeTestRule.onNodeWithTag("bottom_nav_settings").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Settings & Privacy").assertExists()
        composeTestRule.onNodeWithTag("settings_clear_cache_button").assertExists()
        composeTestRule.onNodeWithTag("settings_theme_dark").assertDoesNotExist()
    }

    @Test
    fun homeScannerCardNavigatesToPdfScannerAndBack() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp(themeMode = AppThemeMode.LIGHT)
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("tool_card_pdf_scanner").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("pdf_scanner_root").assertExists()
        composeTestRule.onNodeWithTag("scanner_back_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("One App.").assertExists()
    }

    @Test
    fun proPillAndMenuButtonOpenFunctionalBottomSheets() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp()
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("header_pro_pill").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("All Pro Tools Unlocked").assertExists()
        composeTestRule.onNodeWithTag("pro_sheet_close_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("header_menu_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Quick Jump").assertExists()
        composeTestRule.onNodeWithText("All 17 PDF & Image Tools").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("All 17 Tools").assertExists()
    }
}
