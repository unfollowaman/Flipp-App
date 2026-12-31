package com.example

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.AnnotatedString
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import com.example.ui.components.saveScratchArtifactToUri
import com.example.ui.theme.MyApplicationTheme
import com.example.pdfengine.PdfPasswordException
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowLooper
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase2StabilizationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private class TestStoreOwner : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore()
    }

    class NullStreamProvider : ContentProvider() {
        override fun onCreate(): Boolean = true
        override fun query(
            uri: Uri, projection: Array<out String>?, selection: String?,
            selectionArgs: Array<out String>?, sortOrder: String?
        ): Cursor? = null
        override fun getType(uri: Uri): String? = "application/octet-stream"
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? = null
    }

    private fun createSimplePdf(text: String = "Flipp sample page"): File {
        PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())
        val file = File.createTempFile("phase2_sample_", ".pdf")
        file.deleteOnExit()
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(48f, 750f)
                cs.showText(text.replace(Regex("[\\u0000-\\u001F]"), " "))
                cs.endText()
            }
            doc.save(file)
        }
        return file
    }

    private fun createEncryptedPdf(password: String): File {
        val plain = createSimplePdf("Encrypted secret payload")
        val encrypted = File.createTempFile("phase2_enc_", ".pdf")
        encrypted.deleteOnExit()
        val context = ApplicationProvider.getApplicationContext<Context>()
        FileOutputStream(encrypted).use { fos ->
            PdfUtils.protectPdf(context, Uri.fromFile(plain), password, fos)
        }
        return encrypted
    }

    private fun createJpegImage(width: Int, height: Int, exifOrientation: Int? = null): File {
        val file = File.createTempFile("phase2_img_", ".jpg")
        file.deleteOnExit()
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.CYAN)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        bmp.recycle()
        if (exifOrientation != null) {
            val exif = ExifInterface(file.absolutePath)
            exif.setAttribute(ExifInterface.TAG_ORIENTATION, exifOrientation.toString())
            exif.saveAttributes()
        }
        return file
    }

    @Test
    fun toolSessionViewModel_survivesRemountAndClearsOnlyTargetTool() {
        val cacheDir = File(System.getProperty("java.io.tmpdir"), "flipp-vm-${UUID.randomUUID()}")
            .apply { mkdirs() }
        val owner = TestStoreOwner()
        val showChild = mutableStateOf(true)

        val artifactA = ScratchFileManager.createArtifact(cacheDir, "toolA_", ".pdf") { _, f ->
            f.writeText("artifact-A")
        }
        val artifactB = ScratchFileManager.createArtifact(cacheDir, "toolB_", ".pdf") { _, f ->
            f.writeText("artifact-B")
        }
        val sigBmp = Bitmap.createBitmap(64, 32, Bitmap.Config.ARGB_8888)

        var readBackText = ""
        var readBackArtifactValid = false
        var readBackStrokeCount = 0
        var readBackBmpValid = false

        composeTestRule.setContent {
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                if (showChild.value) {
                    val stateA = rememberToolScratchArtifactState("sign_pdf")
                    val textA = rememberToolTextState("sign_pdf", "notes")
                    val bmpA = rememberToolBitmapState("sign_pdf", "uploaded_sig")
                    val strokesA = rememberToolStrokesState("sign_pdf", "drawn_strokes")
                    val stateB = rememberToolScratchArtifactState("compress_pdf")

                    if (stateA.value == null) stateA.value = artifactA
                    if (stateB.value == null) stateB.value = artifactB
                    if (textA.value.isEmpty()) textA.value = "Large draft note"
                    if (bmpA.value == null) bmpA.value = sigBmp
                    if (strokesA.value.isEmpty()) {
                        strokesA.value = listOf(listOf(Offset(0f, 0f), Offset(10f, 10f)))
                    }

                    readBackText = textA.value
                    readBackArtifactValid = stateA.isAvailable
                    readBackStrokeCount = strokesA.value.size
                    readBackBmpValid = bmpA.value?.let { !it.isRecycled && it.width == 64 } == true
                }
            }
        }
        composeTestRule.waitForIdle()

        // Unmount then remount child composable under same Activity ViewModelStoreOwner
        composeTestRule.runOnIdle { showChild.value = false }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { showChild.value = true }
        composeTestRule.waitForIdle()

        assertEquals("Large draft note", readBackText)
        assertTrue(readBackArtifactValid)
        assertEquals(1, readBackStrokeCount)
        assertTrue(readBackBmpValid)
        assertTrue(artifactA.file.exists())
        assertTrue(artifactB.file.exists())

        // Clearing sign_pdf disposes only sign_pdf resources and preserves compress_pdf
        val vm = androidx.lifecycle.ViewModelProvider(owner)[ToolSessionViewModel::class.java]
        vm.clearTool("sign_pdf")
        assertFalse(artifactA.file.exists())
        assertNull(vm.bitmapState("sign_pdf:uploaded_sig").value)
        assertTrue(artifactB.file.exists())
        assertEquals("", vm.textState("sign_pdf:notes").value)
        assertTrue(vm.strokesState("sign_pdf:drawn_strokes").value.isEmpty())

        // ViewModelStore.clear() triggers onCleared() and disposes remaining tools
        owner.viewModelStore.clear()
        assertFalse(artifactB.file.exists())
        cacheDir.deleteRecursively()
    }

    @Test
    fun saveScratchArtifactToUri_supportsRepeatedExportsAndHandlesMissingOrNullSaf() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cacheDir = File(context.cacheDir, "saf-test-${UUID.randomUUID()}").apply { mkdirs() }
        val state = ScratchArtifactState(null)
        val payload = "PDF-binary-payload-for-saf-export".toByteArray()
        val artifact = ScratchFileManager.createArtifact(cacheDir, "saf_", ".pdf") { _, f ->
            f.writeBytes(payload)
        }
        state.value = artifact

        val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        try {
            val dest1 = File(cacheDir, "export1.pdf")
            val dest2 = File(cacheDir, "export2.pdf")
            var successCount = 0

            // Null destination URI (user cancelled SAF picker): no callback and artifact remains available
            var missingCalls = 0
            var failureCalls = 0
            saveScratchArtifactToUri(
                context = context,
                scope = scope,
                artifactState = state,
                destinationUri = null,
                onSuccess = { successCount++ },
                onMissingArtifact = { missingCalls++ },
                onFailure = { failureCalls++ }
            )
            ShadowLooper.idleMainLooper()
            assertEquals(0, successCount)
            assertEquals(0, missingCalls)
            assertEquals(0, failureCalls)
            assertTrue(state.isAvailable)

            fun awaitCondition(condition: () -> Boolean) {
                val deadline = System.currentTimeMillis() + 3_000L
                while (!condition() && System.currentTimeMillis() < deadline) {
                    ShadowLooper.idleMainLooper()
                    Thread.sleep(20)
                }
                ShadowLooper.idleMainLooper()
            }

            // Export 1
            saveScratchArtifactToUri(
                context = context,
                scope = scope,
                artifactState = state,
                destinationUri = Uri.fromFile(dest1),
                onSuccess = { successCount++ },
                onMissingArtifact = { missingCalls++ },
                onFailure = { failureCalls++ }
            )
            awaitCondition { successCount >= 1 }

            // Export 2 from the exact same scratch artifact
            saveScratchArtifactToUri(
                context = context,
                scope = scope,
                artifactState = state,
                destinationUri = Uri.fromFile(dest2),
                onSuccess = { successCount++ },
                onMissingArtifact = { missingCalls++ },
                onFailure = { failureCalls++ }
            )
            awaitCondition { successCount >= 2 }

            assertEquals(2, successCount)
            assertArrayEquals(payload, dest1.readBytes())
            assertArrayEquals(payload, dest2.readBytes())

            // Null/unwritable content provider destination invokes onFailure safely
            val provider = NullStreamProvider()
            val info = ProviderInfo().apply { authority = "null.saf.provider" }
            provider.attachInfo(context, info)
            ShadowContentResolver.registerProviderInternal("null.saf.provider", provider)
            saveScratchArtifactToUri(
                context = context,
                scope = scope,
                artifactState = state,
                destinationUri = Uri.parse("content://null.saf.provider/broken"),
                onSuccess = { successCount++ },
                onMissingArtifact = { missingCalls++ },
                onFailure = { failureCalls++ }
            )
            awaitCondition { failureCalls >= 1 }
            assertEquals(1, failureCalls)

            // Missing/cleared artifact invokes onMissingArtifact cleanly
            state.clear()
            saveScratchArtifactToUri(
                context = context,
                scope = scope,
                artifactState = state,
                destinationUri = Uri.fromFile(dest1),
                onSuccess = { successCount++ },
                onMissingArtifact = { missingCalls++ },
                onFailure = { failureCalls++ }
            )
            ShadowLooper.idleMainLooper()
            assertEquals(1, missingCalls)
        } finally {
            scope.cancel()
            state.dispose()
            cacheDir.deleteRecursively()
        }
    }

    @Test
    fun protectPdfScreen_doesNotPersistPlaintextPasswordAcrossSavedInstanceStateRestore() {
        val samplePdf = createSimplePdf("Confidential")
        val restorationTester = StateRestorationTester(composeTestRule)
        restorationTester.setContent {
            MyApplicationTheme(darkTheme = false) {
                ProtectPdfScreen(onBack = {}, initialUri = Uri.fromFile(samplePdf))
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("protect_password_input").performTextInput("TopSecret#2026")
        composeTestRule.onNodeWithTag("protect_confirm_password_input").performTextInput("TopSecret#2026")
        composeTestRule.waitForIdle()

        // Emulate Bundle state save/restore (process death / savedInstanceState check)
        restorationTester.emulateSavedInstanceStateRestore()
        composeTestRule.waitForIdle()

        val emptyEditableMatcher = SemanticsMatcher.expectValue(
            SemanticsProperties.EditableText,
            AnnotatedString("")
        )
        composeTestRule.onNodeWithTag("protect_password_input").assert(emptyEditableMatcher)
        composeTestRule.onNodeWithTag("protect_confirm_password_input").assert(emptyEditableMatcher)
    }

    @Test
    fun textToPdfScreen_preservesTextViaViewModelWithoutSavedInstanceStateSerialization() {
        val owner = TestStoreOwner()
        val restorationTester = StateRestorationTester(composeTestRule)
        restorationTester.setContent {
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                MyApplicationTheme(darkTheme = false) {
                    TextToPdfScreen(onBack = {})
                }
            }
        }
        composeTestRule.waitForIdle()

        val draft = "Offline document body stored in ToolSessionViewModel"
        composeTestRule.onNodeWithTag("text_to_pdf_content_input").performTextInput(draft)
        composeTestRule.waitForIdle()

        restorationTester.emulateSavedInstanceStateRestore()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("text_to_pdf_content_input").assertTextEquals(draft)
        owner.viewModelStore.clear()
    }

    @Test
    fun pdfUtils_rejectsEncryptedPdfCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val encryptedPdf = createEncryptedPdf("LockPass123")

        assertThrows(PdfPasswordException::class.java) {
            PdfUtils.compressPdf(context, Uri.fromFile(encryptedPdf), "RECOMMENDED", ByteArrayOutputStream())
        }

        assertThrows(PdfPasswordException::class.java) {
            PdfUtils.addWatermarkToPdf(
                context = context,
                pdfUri = Uri.fromFile(encryptedPdf),
                watermarkText = "CONFIDENTIAL",
                opacity = 0.4f,
                rotation = 45f,
                fontSize = 36f,
                outputStream = ByteArrayOutputStream()
            )
        }
    }

    @Test
    fun pdfUtils_convertPdfToWordDocxSanitizesXmlControlCharsAndSignPdfRejectsRecycledBitmap() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // Create PDF containing XML special characters (sanitized in Word XML output)
        val pdfFile = createSimplePdf("Alpha & Beta <tag> Gamma")
        val docxOut = ByteArrayOutputStream()
        PdfUtils.convertPdfToWordDocx(context, Uri.fromFile(pdfFile), docxOut)

        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(docxOut.toByteArray())).use { zipIn ->
            var entry = zipIn.nextEntry
            while (entry != null) {
                entries[entry.name] = zipIn.readBytes().decodeToString()
                entry = zipIn.nextEntry
            }
        }
        val docXml = entries["word/document.xml"]
        assertNotNull(docXml)
        assertTrue(docXml!!.contains("&amp;"))
        assertTrue(docXml.contains("&lt;tag&gt;"))
        assertFalse(docXml.contains('\u0001'))
        assertFalse(docXml.contains('\u000B'))
        assertFalse(docXml.contains('\u001F'))

        val recycled = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply { recycle() }
        assertThrows(IllegalArgumentException::class.java) {
            PdfUtils.signPdf(
                context = context,
                pdfUri = Uri.fromFile(pdfFile),
                signatureBitmap = recycled,
                pageIndex = 1,
                xRatio = 0.5f,
                yRatio = 0.5f,
                widthRatio = 0.3f,
                heightRatio = 0.1f,
                outputStream = ByteArrayOutputStream()
            )
        }
    }

    @Test
    fun imageUtils_normalizesExifRotationBoundsLargeImagesAndRespectsOutputFormat() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. EXIF ROTATE_90 turns 200x100 landscape into 100x200 portrait
        val rotatedFile = createJpegImage(200, 100, ExifInterface.ORIENTATION_ROTATE_90)
        val decodedRotated = ImageUtils.decodeNormalizedBitmap(context, Uri.fromFile(rotatedFile), maxDimension = 2400)
        assertNotNull(decodedRotated)
        assertEquals(100, decodedRotated!!.width)
        assertEquals(200, decodedRotated.height)
        decodedRotated.recycle()

        // 2. Output dimensions strictly bounded to <= 2400px
        val hugeFile = createJpegImage(3200, 1600)
        val boundedOut = ByteArrayOutputStream()
        ImageUtils.addWatermark(
            context = context,
            baseImageUri = Uri.fromFile(hugeFile),
            watermarkType = "text",
            watermarkText = "BOUNDED",
            watermarkImageUri = null,
            position = "center",
            opacity = 0.5f,
            rotation = 0f,
            size = 1.0f,
            colorStr = "#000000",
            outputStream = boundedOut,
            outputFormat = Bitmap.CompressFormat.JPEG
        )
        val jpegBytes = boundedOut.toByteArray()
        assertTrue(jpegBytes.size > 4)
        // JPEG magic bytes FF D8 FF
        assertEquals(0xFF.toByte(), jpegBytes[0])
        assertEquals(0xD8.toByte(), jpegBytes[1])
        val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, opts)
        assertTrue("Longest edge should be <= 2400px, got ${opts.outWidth}x${opts.outHeight}", maxOf(opts.outWidth, opts.outHeight) <= 2400)

        // 3. Explicit PNG format encoding produces PNG magic header
        val pngOut = ByteArrayOutputStream()
        ImageUtils.addWatermark(
            context = context,
            baseImageUri = Uri.fromFile(rotatedFile),
            watermarkType = "text",
            watermarkText = "PNG",
            watermarkImageUri = null,
            position = "bottom-right",
            opacity = 0.7f,
            rotation = 0f,
            size = 1.0f,
            colorStr = "#111111",
            outputStream = pngOut,
            outputFormat = Bitmap.CompressFormat.PNG
        )
        val pngBytes = pngOut.toByteArray()
        assertTrue(pngBytes.size > 8)
        assertEquals(0x89.toByte(), pngBytes[0])
        assertEquals('P'.code.toByte(), pngBytes[1])
        assertEquals('N'.code.toByte(), pngBytes[2])
        assertEquals('G'.code.toByte(), pngBytes[3])
    }

    @Test
    fun uiComponents_thumbnailHelpersBoundImagesAndHandleInvalidInputsSafely() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val largeImg = createJpegImage(1024, 512)
        val thumb = loadImageThumbnail(context, Uri.fromFile(largeImg))
        assertNotNull(thumb)
        assertTrue(maxOf(thumb!!.width, thumb.height) <= 256)
        thumb.recycle()

        val missingThumb = loadImageThumbnail(context, Uri.parse("file:///nonexistent/missing_12345.jpg"))
        assertNull(missingThumb)

        val encrypted = createEncryptedPdf("Secret99")
        val pdfThumbs = loadPdfThumbnails(context, Uri.fromFile(encrypted), maxPages = 4)
        assertTrue(pdfThumbs.isEmpty())
    }
}
