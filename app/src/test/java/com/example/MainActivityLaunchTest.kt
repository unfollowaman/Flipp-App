package com.example

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MainActivityLaunchTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
    fun mainActivityLaunchesAndRendersHomeScreenOnApi34() {
        verifyHomeLaunchAndTabNavigation()
        composeTestRule.onRoot().captureRoboImage()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
    fun mainActivityLaunchesAndRendersHomeScreenOnApi36() {
        verifyHomeLaunchAndTabNavigation()
    }

    private fun verifyHomeLaunchAndTabNavigation() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Flipp").assertExists()
        composeTestRule.onNodeWithText("All Your PDF Tools in").assertExists()
        composeTestRule.onNodeWithText("One App.").assertExists()
        composeTestRule.onNodeWithTag("tool_card_pdf_scanner").assertExists()
        composeTestRule.onNodeWithTag("bottom_navigation_bar").assertExists()

        // Verify navigation to Tools directory and back to Home works inside real MainActivity
        composeTestRule.onNodeWithTag("bottom_nav_tools").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("All 17 Tools").assertExists()

        composeTestRule.onNodeWithTag("bottom_nav_home").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("One App.").assertExists()
    }
}
