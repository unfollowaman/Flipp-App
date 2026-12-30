package com.example

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.navigation.FlippDestination
import com.example.navigation.FlippNavigationViewModel
import com.example.pdfengine.PdfBoxDocumentEngine
import com.example.pdfengine.PdfBoxEngineRuntime
import com.example.pdfengine.PdfPasswordException
import com.example.screens.CandyHomeScreen
import com.example.screens.SessionInspectedFile
import com.example.screens.SettingsScreen
import com.example.ui.components.CandyShadowSurface
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.ThemePreferenceStore
import com.example.ui.theme.resolveIsDarkTheme
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
class FlippUpgradeVerificationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @After
    fun resetThemeMode() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ThemePreferenceStore.setThemeMode(context, AppThemeMode.SYSTEM)
    }

    @Test
    fun themePreferenceStore_persistsAndSwitchesSettingsAppearanceToDarkMode() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ThemePreferenceStore.setThemeMode(context, AppThemeMode.SYSTEM)

        var observedDark = false
        composeTestRule.setContent {
            val mode by ThemePreferenceStore.themeMode.collectAsStateWithLifecycle()
            val isDark = resolveIsDarkTheme(mode)
            observedDark = FlippTheme.colors.isDark
            MyApplicationTheme(darkTheme = isDark) {
                observedDark = FlippTheme.colors.isDark
                SettingsScreen()
            }
        }
        composeTestRule.waitForIdle()
        assertFalse(observedDark)
        composeTestRule.onNodeWithTag("settings_theme_system").assertIsSelected()

        composeTestRule.onNodeWithTag("settings_theme_dark").performClick()
        composeTestRule.waitForIdle()

        assertEquals(AppThemeMode.DARK, ThemePreferenceStore.themeMode.value)
        assertTrue("Dark theme tokens should become active immediately", observedDark)
        composeTestRule.onNodeWithTag("settings_theme_dark").assertIsSelected()

        composeTestRule.onNodeWithTag("settings_theme_light").performClick()
        composeTestRule.waitForIdle()
        assertEquals(AppThemeMode.LIGHT, ThemePreferenceStore.themeMode.value)
        assertFalse(observedDark)
    }

    @Test
    fun navigationViewModel_preservesToolInitialUriAcrossSavedStateRestoration() {
        val handle = SavedStateHandle()
        val firstVm = FlippNavigationViewModel(handle)
        val handoffUri = "content://com.example.docs/quarterly.pdf"

        firstVm.openTool("compress_pdf", handoffUri)
        val dest = firstVm.uiState.value.currentDetail as FlippDestination.Tool
        assertEquals("compress_pdf", dest.screenKey)
        assertEquals(handoffUri, dest.initialUriString)

        val restoredVm = FlippNavigationViewModel(handle)
        val restoredDest = restoredVm.uiState.value.currentDetail as FlippDestination.Tool
        assertEquals("compress_pdf", restoredDest.screenKey)
        assertEquals(handoffUri, restoredDest.initialUriString)
    }

    @Test
    fun toolSessionViewModel_persistsGenericMetricsAndRunsEditCleanupOnClear() {
        val vm = ToolSessionViewModel(SavedStateHandle())
        val compressedBytesState = vm.sessionValueState("compress_pdf:compressedBytes", 0L)
        compressedBytesState.value = 184_320L

        var editCleanupCalled = false
        vm.registerToolCleanup("edit_pdf") {
            editCleanupCalled = true
        }

        assertEquals(184_320L, vm.sessionValueState("compress_pdf:compressedBytes", 0L).value)
        vm.clearTool("edit_pdf")
        assertTrue("clearTool('edit_pdf') must invoke registered edit cleanup", editCleanupCalled)
    }

    @Test
    fun singlePassMerge_handlesZeroPageAndEncryptedPdfsCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PDFBoxResourceLoader.init(context)

        val zeroPagePdf = File.createTempFile("zero_page_", ".pdf").apply { deleteOnExit() }
        PDDocument().use { it.save(zeroPagePdf) }

        assertThrows(IllegalArgumentException::class.java) {
            PdfBoxDocumentEngine.mergePdfs(
                context = context,
                pdfUris = listOf(Uri.fromFile(zeroPagePdf)),
                outputStream = ByteArrayOutputStream()
            )
        }

        val encryptedPdf = File.createTempFile("encrypted_merge_", ".pdf").apply { deleteOnExit() }
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            val policy = StandardProtectionPolicy("owner123", "user123", AccessPermission()).apply {
                encryptionKeyLength = 128
            }
            doc.protect(policy)
            doc.save(encryptedPdf)
        }

        assertThrows(PdfPasswordException::class.java) {
            PdfBoxDocumentEngine.mergePdfs(
                context = context,
                pdfUris = listOf(Uri.fromFile(encryptedPdf)),
                outputStream = ByteArrayOutputStream()
            )
        }
    }

    @Test
    fun boundedCompression_streamsLargeUncompressedNonImageStreamWithoutOom() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PDFBoxResourceLoader.init(context)

        val srcFile = File.createTempFile("large_uncompressed_stream_", ".pdf").apply { deleteOnExit() }
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            val hugeCommentPayload = ("% Flipp compression padding line 1234567890\n".repeat(8000))
                .toByteArray(Charsets.US_ASCII)
            assertTrue("Expected > 256 KB uncompressed stream", hugeCommentPayload.size > 256 * 1024)
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.OVERWRITE, false).use { cs ->
                cs.appendRawCommands(hugeCommentPayload)
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(48f, 740f)
                cs.showText("Bounded stream check")
                cs.endText()
            }
            doc.save(srcFile)
        }

        val compressedFile = File.createTempFile("large_compressed_out_", ".pdf").apply { deleteOnExit() }
        val metrics = FileOutputStream(compressedFile).use { out ->
            PdfUtils.compressPdfWithMetrics(
                context = context,
                pdfUri = Uri.fromFile(srcFile),
                level = "RECOMMENDED",
                outputStream = out
            )
        }

        assertTrue(
            "Expected compressed PDF (${metrics.outputBytes}) < original (${metrics.originalBytes})",
            metrics.outputBytes < metrics.originalBytes
        )
        PDDocument.load(compressedFile).use { compressed ->
            assertEquals(1, compressed.numberOfPages)
            assertTrue(PDFTextStripper().getText(compressed).contains("Bounded stream check"))
            val pageStream = compressed.getPage(0).contentStreams.next()
            assertEquals(COSName.FLATE_DECODE, pageStream.cosObject.getCOSName(COSName.FILTER))
        }
    }

    @Test
    fun cachedFontGlyphChecks_filterRepeatedTextConsistentlyAndPreserveNewlinesInTextToPdf() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PDFBoxResourceLoader.init(context)

        val raw = "Hello\u00A0World\t😀 Repeated 😀 Hello"
        val first = PdfBoxEngineRuntime.filterEncodableText(PDType1Font.HELVETICA, raw)
        val second = PdfBoxEngineRuntime.filterEncodableText(PDType1Font.HELVETICA, raw)
        assertEquals("Hello\u00A0World ? Repeated ? Hello", first)
        assertEquals(first, second)
        assertFalse(PdfBoxEngineRuntime.canEncodeCodePoint(PDType1Font.HELVETICA, "😀".codePointAt(0)))
        assertTrue(PdfBoxEngineRuntime.canEncodeCodePoint(PDType1Font.HELVETICA, 'A'.code))

        val textPdfOut = ByteArrayOutputStream()
        PdfUtils.textToPdf(
            context = context,
            text = "Line A\nLine B\nLine C",
            pageSizeOption = "A4",
            fontSize = 12f,
            margin = 36f,
            alignment = "left",
            outputStream = textPdfOut
        )
        PDDocument.load(textPdfOut.toByteArray()).use { doc ->
            val extracted = PDFTextStripper().getText(doc)
            assertTrue(extracted.contains("Line A"))
            assertTrue(extracted.contains("Line B"))
            assertTrue(extracted.contains("Line C"))
            assertFalse(extracted.contains("Line A?Line B"))
        }
    }

    @Test
    fun candyShadowSurfaceAndOptionPill_preserveAccessibilitySemanticsInDarkMode() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                CandyHomeScreen(
                    onToolClick = {},
                    onViewAllToolsClick = {},
                    onPrivacyBannerClick = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tool_card_compress_pdf")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assertHeightIsAtLeast(48.dp)
        composeTestRule.onNodeWithText("One App.").assertExists()
    }

    @Test
    fun candyShadowSurface_rendersWithoutNestedShadowBoxesAndFiresClick() {
        var clicked = false
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                CandyShadowSurface(
                    onClick = { clicked = true },
                    testTag = "test_candy_surface"
                ) {
                    Text("Action Card", modifier = Modifier.padding(16.dp))
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("test_candy_surface")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(clicked)
    }

    @Test
    fun lazySessionFilesInspection_storesMetadataAndClearsCleanly() {
        val sampleUri = Uri.parse("content://com.example.docs/report.pdf")
        val vm = ToolSessionViewModel(SavedStateHandle())
        val entry = SessionInspectedFile(
            uri = sampleUri,
            name = "report.pdf",
            sizeBytes = 2048L,
            mimeType = "application/pdf",
            pageCount = 5,
            thumbnail = null
        )
        vm.addSessionFile(entry)
        assertEquals(1, vm.sessionFiles.value.size)
        vm.removeSessionFile(sampleUri)
        assertEquals(0, vm.sessionFiles.value.size)
    }
}
