package com.example

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.intent.IncomingMediaKind
import com.example.intent.IntentIntakeParser
import com.example.navigation.FlippNavigationViewModel
import com.example.screens.FilesHubScreen
import com.example.screens.FlippToolCatalog
import com.example.screens.SessionInspectedFile
import com.example.screens.SettingsScreen
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
class CoreUxFixesVerificationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Before
    fun resetRobolectricFileProviderCache() {
        runCatching {
            val field = FileProvider::class.java.getDeclaredField("sCache")
            field.isAccessible = true
            @Suppress("UNCHECKED_CAST")
            (field.get(null) as? MutableMap<*, *>)?.clear()
        }
    }

    private fun createScratchPdf(context: Context, name: String): Uri {
        val dir = File(context.cacheDir, ScratchFileManager.SCRATCH_ROOT_NAME).apply { mkdirs() }
        val file = File(dir, name).apply {
            writeText("%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF\n")
        }
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    private fun createScratchPng(context: Context, name: String): Uri {
        val dir = File(context.cacheDir, ScratchFileManager.SCRATCH_ROOT_NAME).apply { mkdirs() }
        val file = File(dir, name)
        val bmp = Bitmap.createBitmap(24, 32, Bitmap.Config.ARGB_8888)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    @Test
    fun intentIntakeParser_extractsAndClassifiesSingleAndMultiplePdfsAndImages() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pdf1 = createScratchPdf(context, "intake_one.pdf")
        val pdf2 = createScratchPdf(context, "intake_two.pdf")
        val img1 = createScratchPng(context, "intake_photo_1.png")
        val img2 = createScratchPng(context, "intake_photo_2.png")

        val singlePdfIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(pdf1, "application/pdf")
        }
        val singlePdfRequest = runBlocking { IntentIntakeParser.inspectIncomingIntent(context, singlePdfIntent) }
        assertNotNull(singlePdfRequest)
        assertEquals(IncomingMediaKind.SINGLE_PDF, singlePdfRequest!!.kind)
        assertNull(singlePdfRequest.errorMessage)
        assertTrue(singlePdfRequest.compatibleTools.any { it.screenKey == "compress_pdf" })
        assertFalse(singlePdfRequest.compatibleTools.any { it.screenKey == "image_pdf" })

        val multiPdfIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "application/pdf"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(pdf1, pdf2))
            clipData = ClipData.newUri(context.contentResolver, "pdfs", pdf1).apply {
                addItem(ClipData.Item(pdf2))
            }
        }
        val multiPdfRequest = runBlocking { IntentIntakeParser.inspectIncomingIntent(context, multiPdfIntent) }
        assertNotNull(multiPdfRequest)
        assertEquals(2, multiPdfRequest!!.uris.size)
        assertEquals(IncomingMediaKind.MULTI_PDF, multiPdfRequest.kind)
        assertEquals(listOf("merge_pdf"), multiPdfRequest.compatibleTools.map { it.screenKey })

        val singleImgIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, img1)
        }
        val singleImgRequest = runBlocking { IntentIntakeParser.inspectIncomingIntent(context, singleImgIntent) }
        assertEquals(IncomingMediaKind.SINGLE_IMAGE, singleImgRequest?.kind)
        assertTrue(singleImgRequest!!.compatibleTools.any { it.screenKey == "image_pdf" })
        assertTrue(singleImgRequest.compatibleTools.any { it.screenKey == "add_watermark" })

        val multiImgIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(img1, img2))
        }
        val multiImgRequest = runBlocking { IntentIntakeParser.inspectIncomingIntent(context, multiImgIntent) }
        assertEquals(IncomingMediaKind.MULTI_IMAGE, multiImgRequest?.kind)
        assertEquals(listOf("image_pdf"), multiImgRequest!!.compatibleTools.map { it.screenKey })

        val mixedIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(pdf1, img1))
        }
        val mixedRequest = runBlocking { IntentIntakeParser.inspectIncomingIntent(context, mixedIntent) }
        assertEquals(IncomingMediaKind.UNSUPPORTED, mixedRequest?.kind)
        assertNotNull(mixedRequest?.errorMessage)
    }

    @Test
    fun mainApp_incomingPdfIntentOpensToolPickerSheetAndRoutesToSelectedTool() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pdfUri = createScratchPdf(context, "shared_contract.pdf")
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, pdfUri)
        }
        val navVm = FlippNavigationViewModel(SavedStateHandle())
        val sessionVm = ToolSessionViewModel(SavedStateHandle())

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp(
                    navViewModel = navVm,
                    toolSessionViewModel = sessionVm,
                    incomingIntent = shareIntent,
                    incomingIntentToken = 1
                )
            }
        }

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithTag("incoming_file_action_sheet")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("incoming_file_action_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithText("Open PDF With").assertExists()
        composeTestRule.onNodeWithTag("incoming_tool_option_compress_pdf").assertExists()
        assertTrue(
            composeTestRule.onAllNodesWithTag("incoming_tool_option_image_pdf")
                .fetchSemanticsNodes().isEmpty()
        )

        composeTestRule.onNodeWithTag("incoming_tool_option_compress_pdf").performClick()
        composeTestRule.waitForIdle()

        assertEquals("compress_pdf", navVm.uiState.value.currentToolKey)
        assertTrue(
            composeTestRule.onAllNodesWithTag("incoming_file_action_sheet")
                .fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun topLeftBackArrowGuardsActiveProcessingWorkJustLikeSystemBack() {
        val navVm = FlippNavigationViewModel(SavedStateHandle())
        val sessionVm = ToolSessionViewModel(SavedStateHandle())
        navVm.openTool("compress_pdf")
        val host = sessionVm.workflowHost("compress_pdf")
        host.stage = 3
        host.launchWork {
            delay(5_000)
        }

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp(
                    navViewModel = navVm,
                    toolSessionViewModel = sessionVm
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("tool_back_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("cancel_active_work_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dismiss_cancel_work_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals("compress_pdf", navVm.uiState.value.currentToolKey)

        composeTestRule.onNodeWithTag("tool_back_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_cancel_work_button").performClick()
        composeTestRule.waitForIdle()
        assertNull(navVm.uiState.value.currentToolKey)
        assertFalse(sessionVm.hasActiveProcessingWork())
    }

    @Test
    fun clearCacheDialogsRequireConfirmationInBothFilesHubAndSettings() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scratchDir = File(context.cacheDir, ScratchFileManager.SCRATCH_ROOT_NAME).apply { mkdirs() }
        val abandonedOpDir = File(scratchDir, "operation-${UUID.randomUUID()}").apply { mkdirs() }
        val tempArtifact = File(abandonedOpDir, "orphan_test_artifact.pdf").apply { writeText("temp") }

        val sessionVm = ToolSessionViewModel(SavedStateHandle())

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                FilesHubScreen(
                    sessionFiles = emptyList(),
                    onFileInspected = sessionVm::addSessionFile,
                    onRemoveFile = sessionVm::removeSessionFile,
                    onClearSessionFiles = sessionVm::clearSessionFiles
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Clear Cache").assertExists()
        composeTestRule.onNodeWithTag("files_clear_cache_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("confirm_clear_cache_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dismiss_clear_cache_button").performClick()
        composeTestRule.waitForIdle()
        assertTrue(tempArtifact.exists())

        composeTestRule.onNodeWithTag("files_clear_cache_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_clear_cache_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) { !tempArtifact.exists() }
        composeTestRule.waitForIdle()
        assertFalse(tempArtifact.exists())
    }

    @Test
    fun settingsClearCacheRequiresConfirmationDialog() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scratchDir = File(context.cacheDir, ScratchFileManager.SCRATCH_ROOT_NAME).apply { mkdirs() }
        val abandonedOpDir = File(scratchDir, "operation-${UUID.randomUUID()}").apply { mkdirs() }
        val tempArtifact = File(abandonedOpDir, "settings_orphan.pdf").apply { writeText("temp") }

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                SettingsScreen(onOpenLicenses = {})
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("settings_clear_cache_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_confirm_clear_cache_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_dismiss_clear_cache_button").performClick()
        composeTestRule.waitForIdle()
        assertTrue(tempArtifact.exists())

        composeTestRule.onNodeWithTag("settings_clear_cache_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_confirm_clear_cache_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) { !tempArtifact.exists() }
        composeTestRule.waitForIdle()
        assertFalse(tempArtifact.exists())
    }

    @Test
    fun emptyStatesShowSinglePrimaryYellowCtaWithoutRedundantDashedUploadCard() {
        val screens: List<Pair<String, @androidx.compose.runtime.Composable () -> Unit>> = listOf(
            "choose_file_button" to { CompressPdfScreen(onBack = {}) },
            "choose_file_button" to { MergePdfScreen(onBack = {}) },
            "images_to_pdf_choose_button" to { ImagesToPdfScreen(onBack = {}) },
            "watermark_choose_file_button" to { AddWatermarkScreen(onBack = {}) },
            "edit_pdf_choose_button" to { EditPdfScreen(onBack = {}) },
            "protect_choose_pdf_button" to { ProtectPdfScreen(onBack = {}) },
            "unlock_pdf_choose_button" to { UnlockPdfScreen(onBack = {}) },
            "sign_pdf_choose_button" to { SignPdfScreen(onBack = {}) },
            "choose_file_button" to { RearrangePdfScreen(onBack = {}) }
        )

        var activeIndex by androidx.compose.runtime.mutableIntStateOf(0)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                screens[activeIndex].second()
            }
        }

        screens.forEachIndexed { idx, (ctaTag, _) ->
            activeIndex = idx
            composeTestRule.waitForIdle()
            assertTrue(
                "Expected no dashed_upload_card on screen index $idx ($ctaTag)",
                composeTestRule.onAllNodesWithTag("dashed_upload_card").fetchSemanticsNodes().isEmpty()
            )
            composeTestRule.onNodeWithTag(ctaTag)
                .assertIsDisplayed()
                .assertHeightIsAtLeast(48.dp)
        }
    }

    @Test
    fun headerSearchAutoFocusesToolsSearchBarOnceAndDoesNotStealFocusOnLaterTabSwitch() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp()
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("header_search_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("All ${FlippToolCatalog.allTools.size} Tools").assertExists()
        composeTestRule.onNodeWithTag("tools_search_input").assertIsFocused()

        composeTestRule.onNodeWithTag("bottom_nav_files").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("bottom_nav_tools").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tools_search_input").assertIsNotFocused()
    }

    @Test
    fun filesHubRendersPortrait3By4ThumbnailAndOpensToolPickerOnCardTap() {
        val sampleFile = SessionInspectedFile(
            uri = Uri.parse("content://com.example.docs/proposal.pdf"),
            name = "proposal.pdf",
            sizeBytes = 2048L,
            mimeType = "application/pdf",
            pageCount = 4,
            thumbnail = null
        )
        var openedActionsFor: SessionInspectedFile? = null

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                FilesHubScreen(
                    sessionFiles = listOf(sampleFile),
                    onFileInspected = {},
                    onRemoveFile = {},
                    onClearSessionFiles = {},
                    onOpenFileActions = { openedActionsFor = it }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("files_hub_list")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("session_file_card_proposal.pdf"))
        composeTestRule.waitForIdle()

        val thumbNode = composeTestRule.onNodeWithTag("session_file_thumb_proposal.pdf", useUnmergedTree = true)
        val thumbBounds = thumbNode.fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Session thumbnail should use portrait 3:4 aspect and non-zero bounds (bounds=$thumbBounds)",
            thumbBounds.width > 0f && thumbBounds.height > thumbBounds.width
        )
        thumbNode.assertIsDisplayed()

        composeTestRule.onNodeWithTag("session_file_card_proposal.pdf").performClick()
        composeTestRule.waitForIdle()
        assertEquals(sampleFile.uri, openedActionsFor?.uri)
    }
}
