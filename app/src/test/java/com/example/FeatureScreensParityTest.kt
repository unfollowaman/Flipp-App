package com.example

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.ui.theme.MyApplicationTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FeatureScreensParityTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun pdfToPngScreenRendersIdleStateCorrectly() {
        composeTestRule.setContent {
            MyApplicationTheme { PdfToPngScreen(onBack = {}) }
        }

        composeTestRule.onAllNodesWithText("PDF to Images")
            .assertCountEquals(2)
        composeTestRule.onNodeWithText("Choose PDF")
            .assertExists()
    }

    @Test
    fun imagesToPdfScreenRendersIdleStateCorrectly() {
        composeTestRule.setContent {
            MyApplicationTheme { ImagesToPdfScreen(onBack = {}) }
        }

        composeTestRule.onAllNodesWithText("Images to PDF")
            .assertCountEquals(2)
        composeTestRule.onNodeWithText("Choose Images")
            .assertExists()
        composeTestRule.onNodeWithTag("images_to_pdf_choose_button")
            .assertExists()
    }

    @Test
    fun mergePdfScreenRendersIdleStateCorrectly() {
        composeTestRule.setContent {
            MyApplicationTheme { MergePdfScreen(onBack = {}) }
        }

        composeTestRule.onAllNodesWithText("Merge PDFs")
            .assertCountEquals(2)
        composeTestRule.onNodeWithText("Choose PDFs")
            .assertExists()
    }

    @Test
    fun splitPdfScreenRendersIdleStateCorrectly() {
        composeTestRule.setContent {
            MyApplicationTheme { SplitPdfScreen(onBack = {}) }
        }

        composeTestRule.onNodeWithText("Split PDF")
            .assertExists()
        composeTestRule.onNodeWithText("Split a PDF")
            .assertExists()
        composeTestRule.onNodeWithText("Choose PDF")
            .assertExists()
    }

    @Test
    fun compressPdfScreenRendersIdleStateCorrectly() {
        composeTestRule.setContent {
            MyApplicationTheme { CompressPdfScreen(onBack = {}) }
        }

        composeTestRule.onAllNodesWithText("Compress PDF")
            .assertCountEquals(2)
        composeTestRule.onNodeWithText("Choose PDF")
            .assertExists()
    }

    @Test
    fun pdfToWordScreenRendersIdleStateCorrectly() {
        composeTestRule.setContent {
            MyApplicationTheme { PdfToWordScreen(onBack = {}) }
        }

        composeTestRule.onAllNodesWithText("PDF to Word")
            .assertCountEquals(2)
        composeTestRule.onNodeWithText("Choose PDF")
            .assertExists()
    }

    @Test
    fun protectPdfScreenRendersIdleStateCorrectly() {
        composeTestRule.setContent {
            MyApplicationTheme { ProtectPdfScreen(onBack = {}) }
        }

        composeTestRule.onAllNodesWithText("Protect PDF")
            .assertCountEquals(2)
        composeTestRule.onNodeWithText("Set Password")
            .assertExists()
    }

    @Test
    fun unlockPdfScreenRendersIdleStateCorrectly() {
        composeTestRule.setContent {
            MyApplicationTheme { UnlockPdfScreen(onBack = {}) }
        }

        composeTestRule.onAllNodesWithText("Unlock PDF")
            .assertCountEquals(2)
        composeTestRule.onNodeWithText("Choose Locked PDF")
            .assertExists()
        composeTestRule.onNodeWithTag("unlock_pdf_choose_button")
            .assertExists()
    }

    @Test
    fun addPageNumScreenRendersIdleStateCorrectly() {
        composeTestRule.setContent {
            MyApplicationTheme { AddPageNumScreen(onBack = {}) }
        }

        composeTestRule.onAllNodesWithText("Add Page Numbers")
            .assertCountEquals(2)
        composeTestRule.onNodeWithText("Choose PDF")
            .assertExists()
        composeTestRule.onNodeWithTag("add_page_num_choose_button")
            .assertExists()
    }

    @Test
    fun addWatermarkScreenRendersIdleStateCorrectly() {
        composeTestRule.setContent {
            MyApplicationTheme { AddWatermarkScreen(onBack = {}) }
        }

        composeTestRule.onAllNodesWithText("Add Watermark")
            .assertCountEquals(2)
        composeTestRule.onNodeWithText("Create Watermark")
            .assertExists()
    }

    @Test
    fun textToPdfScreenRendersInputStateCorrectly() {
        composeTestRule.setContent {
            MyApplicationTheme { TextToPdfScreen(onBack = {}) }
        }

        composeTestRule.onAllNodesWithText("Text to PDF")
            .assertCountEquals(2)
        composeTestRule.onNode(hasContentDescription("Text content for PDF"))
            .assertExists()
        composeTestRule.onNodeWithText("Configure Formatting")
            .assertExists()
    }

    @Test
    fun pdfToTextScreenRendersIdleStateCorrectly() {
        composeTestRule.setContent {
            MyApplicationTheme { PdfToTextScreen(onBack = {}) }
        }

        composeTestRule.onAllNodesWithText("PDF to Text")
            .assertCountEquals(2)
        composeTestRule.onNodeWithText("Choose PDF")
            .assertExists()
    }

    @Test
    fun rearrangePdfScreenRendersIdleStateCorrectly() {
        composeTestRule.setContent {
            MyApplicationTheme { RearrangePdfScreen(onBack = {}) }
        }

        composeTestRule.onAllNodesWithText("Rearrange PDF")
            .assertCountEquals(2)
        composeTestRule.onNodeWithText("Select PDF to Reorder")
            .assertExists()
    }

    @Test
    fun deletePdfPagesScreenRendersIdleStateCorrectly() {
        composeTestRule.setContent {
            MyApplicationTheme { DeletePdfPagesScreen(onBack = {}) }
        }

        composeTestRule.onAllNodesWithText("Delete Pages")
            .assertCountEquals(2)
        composeTestRule.onNodeWithText("Choose PDF")
            .assertExists()
    }

    @Test
    fun editPdfScreenRendersIdleStateCorrectly() {
        composeTestRule.setContent {
            MyApplicationTheme { EditPdfScreen(onBack = {}) }
        }

        composeTestRule.onAllNodesWithText("Edit PDF")
            .assertCountEquals(2)
        composeTestRule.onNodeWithText("Open PDF Editor")
            .assertExists()
    }

    @Test
    fun signPdfScreenRendersIdleStateCorrectly() {
        composeTestRule.setContent {
            MyApplicationTheme { SignPdfScreen(onBack = {}) }
        }

        composeTestRule.onAllNodesWithText("Sign PDF")
            .assertCountEquals(2)
        composeTestRule.onNodeWithText("Sign a Document")
            .assertExists()
    }
}
