package com.example

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.ui.components.CandyIcons
import com.example.ui.components.StitchCompletionCard
import com.example.ui.components.StitchErrorCard
import com.example.ui.components.StitchInlineProgressCard
import com.example.ui.components.StitchOptionCard
import com.example.ui.components.StitchSelectedDocumentCard
import com.example.ui.components.StitchStickyActionFooter
import com.example.ui.components.StitchToolScaffold
import com.example.ui.theme.FlippTheme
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
 * Generates actual rendered PNG screenshots via Robolectric Native Graphics + Roborazzi
 * (`RoborazziTaskType.Record`) for direct visual inspection against the Stitch references.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StitchScreenshotCaptureTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @OptIn(ExperimentalRoborazziApi::class)
    private fun captureAndAssertPng(fileName: String) {
        val outDir = File("build/outputs/stitch_screenshots").apply { mkdirs() }
        val outFile = File(outDir, fileName)
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(
            file = outFile,
            roborazziOptions = RoborazziOptions(
                taskType = RoborazziTaskType.Record,
                recordOptions = RoborazziOptions.RecordOptions(resizeScale = 1.0)
            )
        )
        assertTrue(
            "Expected non-empty PNG screenshot at ${outFile.absolutePath} (size=${outFile.length()})",
            outFile.exists() && outFile.length() > 1024L
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun captureShell_home_tools_files_settings_390dp() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp()
            }
        }
        captureAndAssertPng("03_home_390dp.png")

        composeTestRule.onNodeWithTag("bottom_nav_tools").performClick()
        captureAndAssertPng("04_tools_390dp.png")

        composeTestRule.onNodeWithTag("bottom_nav_files").performClick()
        captureAndAssertPng("05_files_390dp.png")

        composeTestRule.onNodeWithTag("bottom_nav_settings").performClick()
        captureAndAssertPng("06_settings_390dp.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w800dp-h1280dp-xhdpi")
    fun captureShell_home_tablet_800dp() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp()
            }
        }
        captureAndAssertPng("03_home_tablet_800dp.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
    fun captureShell_home_compact_360dp_and_largeFont() {
        composeTestRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = base.density, fontScale = 1.5f)
            ) {
                MyApplicationTheme(darkTheme = false) {
                    MainApp()
                }
            }
        }
        captureAndAssertPng("03_home_360dp_font150.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun captureTools_organization_merge_split_rearrange_delete() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) { MergePdfScreen(onBack = {}) }
        }
        captureAndAssertPng("07_merge_empty.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun captureTools_split_empty() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) { SplitPdfScreen(onBack = {}) }
        }
        captureAndAssertPng("08_split_empty.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun captureTools_compress_empty() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) { CompressPdfScreen(onBack = {}) }
        }
        captureAndAssertPng("09_compress_empty.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun captureTools_pdfToImages_empty() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) { PdfToPngScreen(onBack = {}) }
        }
        captureAndAssertPng("10_pdf_to_images_empty.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun captureTools_pdfToWord_empty() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) { PdfToWordScreen(onBack = {}) }
        }
        captureAndAssertPng("11_pdf_to_word_empty.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun captureTools_pdfToText_empty() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) { PdfToTextScreen(onBack = {}) }
        }
        captureAndAssertPng("12_pdf_to_text_empty.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun captureTools_protect_empty() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) { ProtectPdfScreen(onBack = {}) }
        }
        captureAndAssertPng("13_protect_empty.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun captureTools_watermark_empty() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) { AddWatermarkScreen(onBack = {}) }
        }
        captureAndAssertPng("15_watermark_empty.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun captureTools_rearrange_empty() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) { RearrangePdfScreen(onBack = {}) }
        }
        captureAndAssertPng("17_rearrange_empty.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun captureTools_deletePages_empty() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) { DeletePdfPagesScreen(onBack = {}) }
        }
        captureAndAssertPng("19_delete_pages_empty.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun captureTools_editPdf_empty() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) { EditPdfScreen(onBack = {}) }
        }
        captureAndAssertPng("21_edit_pdf_empty.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun captureTools_signPdf_empty() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) { SignPdfScreen(onBack = {}) }
        }
        captureAndAssertPng("23_sign_pdf_empty.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun captureCompanion_imagesToPdf_empty() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) { ImagesToPdfScreen(onBack = {}) }
        }
        captureAndAssertPng("25_images_to_pdf_empty.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun captureCompanion_unlockPdf_empty() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) { UnlockPdfScreen(onBack = {}) }
        }
        captureAndAssertPng("26_unlock_pdf_empty.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun captureCompanion_addPageNum_empty() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) { AddPageNumScreen(onBack = {}) }
        }
        captureAndAssertPng("27_add_page_num_empty.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun captureCompanion_textToPdf_input() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) { TextToPdfScreen(onBack = {}) }
        }
        captureAndAssertPng("28_text_to_pdf_input.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun captureShared_postUpload_and_completion_states() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                val colors = FlippTheme.colors
                StitchToolScaffold(
                    title = "Tool States Preview",
                    onBack = {},
                    onReset = {},
                    bottomBar = {
                        StitchStickyActionFooter(
                            text = "Process Document",
                            icon = CandyIcons.ShieldCheck,
                            onClick = {},
                            containerColor = colors.candyCoral
                        )
                    }
                ) {
                    StitchSelectedDocumentCard(
                        fileName = "quarterly_report_2026.pdf",
                        metadata = "2.4 MB • 12 pages",
                        onChangeClick = {}
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        StitchOptionCard(
                            title = "PNG",
                            subtitle = "Lossless",
                            icon = CandyIcons.Image,
                            selected = true,
                            onClick = {},
                            modifier = Modifier.weight(1f)
                        )
                        StitchOptionCard(
                            title = "JPG",
                            subtitle = "Compact",
                            icon = CandyIcons.Image,
                            selected = false,
                            onClick = {},
                            modifier = Modifier.weight(1f)
                        )
                    }
                    StitchInlineProgressCard(
                        label = "Converting page 4 of 12...",
                        progress = 0.65f,
                        detail = "Rendering at 2× resolution locally"
                    )
                    StitchCompletionCard(
                        title = "Document Ready!",
                        metadata = "12 pages • 1.82 MB",
                        onSaveClick = {},
                        onShareClick = {},
                        onResetClick = {}
                    )
                    StitchErrorCard(
                        message = "Incorrect password. Check the password and try again.",
                        onRetry = {}
                    )
                }
            }
        }
        captureAndAssertPng("29_shared_tool_states.png")
    }
}
