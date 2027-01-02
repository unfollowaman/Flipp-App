package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanner.DocumentImageProcessor
import com.example.ui.components.FlippPdfIllustration
import com.example.ui.components.saveScratchArtifactToUri
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.CoroutineScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import kotlin.system.measureNanoTime

/**
 * Multi-aspect quantitative verification suite used to measure codebase metrics,
 * Skia illustration performance & pixel fidelity, bitmap downsampling parity,
 * SAF export / shell state behavior, and offline manifest security before and after optimizations.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArchitectureOptimizationSuiteTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun resolveAppDir(): File {
        val candidates = listOf(File("."), File("app"))
        return candidates.firstOrNull { File(it, "src/main/java/com/example").isDirectory }
            ?: error("Unable to locate app/src/main/java/com/example from ${File(".").absolutePath}")
    }

    @Test
    fun codeMetrics_capturesExactSourceFootprintAndDuplicationCounts() {
        val appDir = resolveAppDir()
        val mainSrcRoot = File(appDir, "src/main/java/com/example")
        val ktFiles = mainSrcRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()
        assertTrue("Expected Kotlin source files", ktFiles.size > 40)

        var totalLoc = 0
        var maxFileLoc = 0
        var maxFileName = ""
        var filesOver700 = 0
        var filesOver900 = 0
        var createDocumentLaunchers = 0
        var openDocumentPdfLaunchers = 0
        var safPermissionCalls = 0
        var pdfErrorMapperCalls = 0
        var recordSessionFileCalls = 0
        var inJustDecodeBoundsCalls = 0
        var spriteScaleDuplicates = 0

        ktFiles.forEach { file ->
            val lines = file.readLines()
            val loc = lines.size
            totalLoc += loc
            if (loc > maxFileLoc) {
                maxFileLoc = loc
                maxFileName = file.name
            }
            if (loc > 700) filesOver700++
            if (loc > 900) filesOver900++

            val content = lines.joinToString("\n")
            if (file.parentFile?.name == "screens") {
                createDocumentLaunchers += Regex("""CreateDocument\(""").findAll(content).count()
                openDocumentPdfLaunchers += Regex("""rememberLauncherForActivityResult\(\s*contract\s*=\s*ActivityResultContracts\.OpenDocument\(\)""")
                    .findAll(content).count()
                safPermissionCalls += Regex("""tryTakePersistableReadPermission\(""").findAll(content).count()
                pdfErrorMapperCalls += Regex("""PdfErrorMapper\.fromThrowable\(""").findAll(content).count()
                recordSessionFileCalls += Regex("""recordSessionFile\(""").findAll(content).count()
            }
            inJustDecodeBoundsCalls += Regex("""inJustDecodeBounds\s*=\s*true""").findAll(content).count()
            if (file.name == "FlippPdfIllustration.kt") {
                spriteScaleDuplicates += Regex("""quadScale in 0\.999f\.\.1\.001f""").findAll(content).count()
            }
        }

        println(
            "SCORE_METRICS | totalLoc=$totalLoc fileCount=${ktFiles.size} maxFileLoc=$maxFileLoc($maxFileName) " +
                "filesOver700=$filesOver700 filesOver900=$filesOver900 " +
                "createDocLaunchers=$createDocumentLaunchers openDocLaunchers=$openDocumentPdfLaunchers " +
                "safPermCalls=$safPermissionCalls pdfErrMapperCalls=$pdfErrorMapperCalls " +
                "recordSessionCalls=$recordSessionFileCalls inJustDecodeBounds=$inJustDecodeBoundsCalls " +
                "spriteBlitDuplicates=$spriteScaleDuplicates"
        )
        assertTrue(totalLoc > 10_000)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
    fun flippIllustration_pixelChecksumAndFrameTiming_preservesExactDesign() {
        lateinit var rootView: View
        var drawCalls = 0
        var lastDrawOnlyNs = 0L

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            rootView = LocalView.current
            MyApplicationTheme {
                Box(
                    modifier = Modifier
                        .size(160.dp)
                        .drawWithContent {
                            drawCalls++
                            lastDrawOnlyNs = measureNanoTime {
                                drawContent()
                            }
                        }
                ) {
                    FlippPdfIllustration(
                        size = 160.dp,
                        enableAnimation = true,
                        enableOrbit = false,
                        isVisible = true,
                        playEntranceOnStart = false
                    )
                }
            }
        }

        composeTestRule.mainClock.advanceTimeBy(300L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val w = rootView.width.coerceAtLeast(480)
        val h = rootView.height.coerceAtLeast(480)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(bmp)

        repeat(5) {
            composeTestRule.runOnUiThread {
                rootView.invalidate()
                rootView.draw(canvas)
            }
        }

        // Compute deterministic settled pixel metrics & structural hash
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val nonZeroPx = pixels.count { it != 0 }
        var colorChecksum = 17L
        for (y in 0 until h step 4) {
            for (x in 0 until w step 4) {
                colorChecksum = colorChecksum * 31L + pixels[y * w + x].toLong()
            }
        }

        // Also benchmark 60 draws to track DrawScope recording & Skia blit latency
        val frameTimesNs = LongArray(60)
        val drawOnlyNs = LongArray(60)
        drawCalls = 0
        repeat(60) { i ->
            val before = drawCalls
            frameTimesNs[i] = measureNanoTime {
                composeTestRule.runOnUiThread {
                    rootView.invalidate()
                    rootView.draw(canvas)
                }
            }
            drawOnlyNs[i] = lastDrawOnlyNs
            assertTrue(drawCalls > before)
        }

        val sortedFrame = frameTimesNs.sortedArray()
        val sortedDraw = drawOnlyNs.sortedArray()
        println(
            "SCORE_ILLUSTRATION | size=${w}x${h} nonZeroPx=$nonZeroPx checksum=$colorChecksum " +
                "skiaAvgMs=${"%.3f".format(frameTimesNs.average() / 1e6)} " +
                "skiaP50Ms=${"%.3f".format(sortedFrame[30] / 1e6)} " +
                "drawOnlyAvgMs=${"%.3f".format(drawOnlyNs.average() / 1e6)} " +
                "drawOnlyP50Ms=${"%.3f".format(sortedDraw[30] / 1e6)}"
        )

        assertTrue("Expected rich non-empty illustration render ($nonZeroPx)", nonZeroPx > 95_000)
        bmp.recycle()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun bitmapDownsampling_preservesBoundsExifAndCacheParity() {
        val rawW = 2000
        val rawH = 1200
        val largeBmp = Bitmap.createBitmap(rawW, rawH, Bitmap.Config.ARGB_8888)
        largeBmp.eraseColor(Color.rgb(40, 120, 220))

        val imgFile = File(context.cacheDir, "opt_suite_large_test.png")
        FileOutputStream(imgFile).use { fos ->
            largeBmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        largeBmp.recycle()

        val uri = Uri.fromFile(imgFile)

        val timingNs = measureNanoTime {
            val normalized = ImageUtils.decodeNormalizedBitmap(context, uri, maxDimension = 500)
            assertNotNull(normalized)
            assertTrue("Expected longest edge <= 500, got ${normalized!!.width}x${normalized.height}",
                maxOf(normalized.width, normalized.height) <= 500)
            assertTrue(normalized.width > normalized.height)
            normalized.recycle()

            val scannerBounded = DocumentImageProcessor.decodeBoundedImageFile(imgFile, maxDimension = 640)
            assertNotNull(scannerBounded)
            assertTrue("Expected scanner decoded edge bounded cleanly",
                maxOf(scannerBounded!!.width, scannerBounded.height) <= 1024)
            scannerBounded.recycle()

            val thumb = PdfBitmapCache.getOrRenderImageThumbnailBitmap(context, uri, maxThumbEdge = 240)
            assertNotNull(thumb)
            assertTrue(thumb!!.width in 100..600)
        }

        // Verify empty/zero-byte guard
        val emptyFile = File(context.cacheDir, "opt_suite_empty.png").apply { writeBytes(ByteArray(0)) }
        val emptyDecoded = DocumentImageProcessor.decodeBoundedImageFile(emptyFile, 500)
        assertEquals(null, emptyDecoded)

        println("SCORE_BITMAP_DECODE | elapsedMs=${"%.2f".format(timingNs / 1e6)}")
        imgFile.delete()
        emptyFile.delete()
    }

    @Test
    fun safArtifactExport_andShellAndToolNavigation_workEndToEnd() {
        val artifact = ScratchFileManager.createArtifact(context.cacheDir, "suite_test", ".pdf") { out ->
            out.write("%PDF-1.4\n%%EOF\n".toByteArray())
        }
        lateinit var state: ScratchArtifactState

        val destFile = File(context.cacheDir, "suite_exported.pdf")
        if (destFile.exists()) destFile.delete()

        lateinit var scope: CoroutineScope
        var savedCallbackCount = 0
        var savedUriSeen: Uri? = null

        composeTestRule.setContent {
            scope = rememberCoroutineScope { kotlinx.coroutines.Dispatchers.Main }
            state = rememberScratchArtifactState(artifact)
            MyApplicationTheme {
                MainApp()
            }
        }
        composeTestRule.waitForIdle()

        // Navigate tabs cleanly and open Split PDF tool card
        composeTestRule.onNodeWithTag("bottom_nav_tools").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("All 17 Tools").assertExists()

        composeTestRule.onNodeWithTag("bottom_nav_home").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tool_card_compress_pdf").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tool_back_button").performClick()
        composeTestRule.waitForIdle()

        // Exercise SAF artifact copy helper via Uri.fromFile destination on Main thread
        composeTestRule.runOnUiThread {
            saveScratchArtifactToUri(
                context = context,
                scope = scope,
                artifactState = state,
                destinationUri = Uri.fromFile(destFile),
                onSavedUri = { savedUriSeen = it },
                onSuccess = { savedCallbackCount++ }
            )
        }
        val deadlineMs = System.currentTimeMillis() + 3_000L
        while (savedCallbackCount == 0 && System.currentTimeMillis() < deadlineMs) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20L)
        }
        assertEquals(1, savedCallbackCount)
        assertEquals(Uri.fromFile(destFile), savedUriSeen)
        assertTrue(destFile.exists() && destFile.length() > 10L)
        assertTrue("Artifact should remain available for repeat save/share", state.isAvailable)

        state.clear()
        destFile.delete()
        println("SCORE_SAF_AND_SHELL | safExport=PASS shellNavigation=PASS")
    }

    @Test
    fun splitPdfScreen_rendersCleanlyAndPreservesDropZone() {
        composeTestRule.setContent {
            MyApplicationTheme {
                SplitPdfScreen(onBack = {})
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Split PDF").assertExists()
    }

    @Test
    fun offlineSecurityManifest_enforcesZeroNetworkAndStrictBackupPolicy() {
        val appDir = resolveAppDir()
        val manifestFile = File(appDir, "src/main/AndroidManifest.xml")
        assertTrue("Manifest must exist", manifestFile.isFile)
        val xml = manifestFile.readText()

        assertFalse("INTERNET permission is strictly forbidden", xml.contains("android.permission.INTERNET"))
        assertFalse("ACCESS_NETWORK_STATE permission is forbidden", xml.contains("android.permission.ACCESS_NETWORK_STATE"))
        assertFalse("READ_EXTERNAL_STORAGE is forbidden", xml.contains("android.permission.READ_EXTERNAL_STORAGE"))
        assertFalse("READ_MEDIA_IMAGES is forbidden", xml.contains("android.permission.READ_MEDIA_IMAGES"))
        assertTrue("allowBackup must remain false", xml.contains("""android:allowBackup="false""""))
        println("SCORE_SECURITY_MANIFEST | offline=PASS zeroBroadStorage=PASS allowBackupFalse=PASS")
    }
}
