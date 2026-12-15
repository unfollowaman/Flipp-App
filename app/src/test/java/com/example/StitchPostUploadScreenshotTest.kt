package com.example

import android.net.Uri
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.example.ui.theme.MyApplicationTheme
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.itextpdf.text.Document
import com.itextpdf.text.Paragraph
import com.itextpdf.text.pdf.PdfWriter
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Captures real post-upload (State B) PNG screenshots for all 12 Stitch tool references
 * (g02, g04, g06, g08, g10, g12, g14, g16, g18, g20, g22, g24) using actual multi-page PDFs
 * so all 28/28 Stitch HTML references have individual rendered PNG traceability.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
class StitchPostUploadScreenshotTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun createSamplePdf(name: String, pages: Int = 3): Uri {
        val dir = File("build/tmp/stitch_sample_pdfs").apply { mkdirs() }
        val file = File(dir, name)
        val doc = Document()
        FileOutputStream(file).use { fos ->
            PdfWriter.getInstance(doc, fos)
            doc.open()
            for (i in 1..pages) {
                if (i > 1) doc.newPage()
                doc.add(Paragraph("Flipp Offline Document — Page $i of $pages"))
            }
            doc.close()
        }
        return Uri.fromFile(file)
    }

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
    fun capture_g02_merge_post_upload() {
        val pdf1 = createSamplePdf("quarterly_report.pdf", pages = 4)
        val pdf2 = createSamplePdf("appendix_notes.pdf", pages = 2)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MergePdfScreen(onBack = {}, initialUris = listOf(pdf1, pdf2))
            }
        }
        captureAndAssertPng("g02_merge_post_upload.png")
    }

    @Test
    fun capture_g04_split_post_upload() {
        val pdf = createSamplePdf("handbook_2026.pdf", pages = 6)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                SplitPdfScreen(onBack = {}, initialUri = pdf)
            }
        }
        captureAndAssertPng("g04_split_post_upload.png")
    }

    @Test
    fun capture_g06_compress_post_upload() {
        val pdf = createSamplePdf("presentation_deck.pdf", pages = 4)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                CompressPdfScreen(onBack = {}, initialUri = pdf)
            }
        }
        captureAndAssertPng("g06_compress_post_upload.png")
    }

    @Test
    fun capture_g08_pdf_to_images_post_upload() {
        val pdf = createSamplePdf("product_brochure.pdf", pages = 3)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                PdfToPngScreen(onBack = {}, initialUri = pdf)
            }
        }
        captureAndAssertPng("g08_pdf_to_images_post_upload.png")
    }

    @Test
    fun capture_g10_pdf_to_word_post_upload() {
        val pdf = createSamplePdf("service_agreement.pdf", pages = 4)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                PdfToWordScreen(onBack = {}, initialUri = pdf)
            }
        }
        captureAndAssertPng("g10_pdf_to_word_post_upload.png")
    }

    @Test
    fun capture_g12_pdf_to_text_post_upload() {
        val pdf = createSamplePdf("meeting_transcript.pdf", pages = 3)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                PdfToTextScreen(onBack = {}, initialUri = pdf)
            }
        }
        captureAndAssertPng("g12_pdf_to_text_post_upload.png")
    }

    @Test
    fun capture_g14_protect_post_upload() {
        val pdf = createSamplePdf("tax_return_2026.pdf", pages = 3)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                ProtectPdfScreen(onBack = {}, initialUri = pdf)
            }
        }
        captureAndAssertPng("g14_protect_post_upload.png")
    }

    @Test
    fun capture_g16_watermark_post_upload() {
        val pdf = createSamplePdf("design_proposal.pdf", pages = 4)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                AddWatermarkScreen(onBack = {}, initialUri = pdf)
            }
        }
        captureAndAssertPng("g16_watermark_post_upload.png")
    }

    @Test
    fun capture_g18_rearrange_post_upload() {
        val pdf = createSamplePdf("chapter_draft.pdf", pages = 4)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                RearrangePdfScreen(onBack = {}, initialUri = pdf)
            }
        }
        captureAndAssertPng("g18_rearrange_post_upload.png")
    }

    @Test
    fun capture_g20_delete_pages_post_upload() {
        val pdf = createSamplePdf("scanned_packet.pdf", pages = 4)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                DeletePdfPagesScreen(onBack = {}, initialUri = pdf)
            }
        }
        captureAndAssertPng("g20_delete_pages_post_upload.png")
    }

    @Test
    fun capture_g22_edit_pdf_post_upload() {
        val pdf = createSamplePdf("contract_review.pdf", pages = 2)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                EditPdfScreen(onBack = {}, initialUri = pdf)
            }
        }
        captureAndAssertPng("g22_edit_pdf_post_upload.png")
    }

    @Test
    fun capture_g24_sign_pdf_post_upload() {
        val pdf = createSamplePdf("nda_signature.pdf", pages = 2)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                SignPdfScreen(onBack = {}, initialUri = pdf)
            }
        }
        captureAndAssertPng("g24_sign_pdf_post_upload.png")
    }
}
