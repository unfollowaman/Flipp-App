package com.example

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class MainActivityLaunchTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun mainActivityLaunchesAndRendersHomeScreenWithNativeGraphics() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Flipp").assertExists()
        composeTestRule.onNodeWithText("All Your PDF Tools in").assertExists()
        composeTestRule.onNodeWithText("One App.").assertExists()
        composeTestRule.onNodeWithTag("tool_card_pdf_scanner").assertExists()
        composeTestRule.onNodeWithTag("bottom_navigation_bar").assertExists()
        // Trigger full native Skia draw pass including Bricolage Grotesque fonts & Canvas drawings
        composeTestRule.onRoot().captureRoboImage()
    }
}
