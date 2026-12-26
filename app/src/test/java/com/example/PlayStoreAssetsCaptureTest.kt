package com.example

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.example.ui.theme.MyApplicationTheme
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Generates raw 1215x2160 (w405dp-h720dp-xxhdpi, exact 9:16 = 1.778 <= 2.0) Compose renders
 * for conversion into opaque 24-bit RGB Play Store phone screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w405dp-h720dp-xxhdpi")
class PlayStoreAssetsCaptureTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capturePlayRaw(fileName: String) {
        val outDir = File("build/outputs/play_store_raw").apply { mkdirs() }
        val outFile = File(outDir, fileName)
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(
            file = outFile,
            roborazziOptions = RoborazziOptions(
                taskType = RoborazziTaskType.Record,
                recordOptions = RoborazziOptions.RecordOptions(resizeScale = 1.0)
            )
        )
        assertTrue("Expected raw capture at ${outFile.absolutePath}", outFile.exists() && outFile.length() > 1024L)
    }

    @Test
    fun capturePlayStoreShellScreenshotsRaw() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp()
            }
        }
        capturePlayRaw("01_home.png")

        composeTestRule.onNodeWithTag("bottom_nav_tools").performClick()
        capturePlayRaw("02_tools.png")

        composeTestRule.onNodeWithTag("bottom_nav_settings").performClick()
        capturePlayRaw("05_settings_privacy.png")
    }

    @Test
    fun capturePlayStoreProtectPdfScreenshotRaw() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                ProtectPdfScreen(onBack = {})
            }
        }
        capturePlayRaw("03_protect_pdf.png")
    }

    @Test
    fun capturePlayStoreEditPdfScreenshotRaw() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                EditPdfScreen(onBack = {})
            }
        }
        capturePlayRaw("04_edit_pdf.png")
    }
}
