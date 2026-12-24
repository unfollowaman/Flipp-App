package com.example

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.example.screens.ToolsDirectoryScreen
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class ToolsSearchUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun toolsDirectory_typoAndIntentQueries_showMatchedToolsAndBanner() {
        var clickedToolKey: String? = null

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                ToolsDirectoryScreen(onToolClick = { clickedToolKey = it })
            }
        }
        composeTestRule.waitForIdle()

        // Typo query: "mereg" -> surfaces Merge PDFs + suggestion banner
        composeTestRule.onNodeWithTag("tools_search_input").performTextInput("mereg")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("tools_search_suggestion_banner").assertExists()
        composeTestRule.onNodeWithTag("directory_tool_merge_pdf").assertExists()

        // Clear search and test intent query: "shrink pdf" -> Compress PDF
        composeTestRule.onNodeWithTag("clear_search_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("tools_search_input").performTextInput("shrink pdf")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("directory_tool_compress_pdf").assertExists()
        composeTestRule.onNodeWithTag("directory_tool_compress_pdf").performClick()
        assertEquals("compress_pdf", clickedToolKey)
    }

    @Test
    fun toolsDirectory_crossCategoryRescue_switchesToAllToolsAndShowsMatch() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                ToolsDirectoryScreen(onToolClick = {})
            }
        }
        composeTestRule.waitForIdle()

        // Filter to Convert category, then search "lock pdf" (which lives in Security)
        composeTestRule.onNodeWithTag("tools_filter_convert").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tools_search_input").performTextInput("lock pdf")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("None in Convert").assertExists()
        composeTestRule.onNodeWithTag("tools_cross_category_rescue_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("tools_filter_all").assertIsSelected()
        composeTestRule.onNodeWithTag("directory_tool_protect_pdf").assertExists()
    }
}
