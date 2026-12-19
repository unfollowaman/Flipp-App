package com.example.pdfprototype

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import kotlin.system.measureNanoTime

/**
 * Isolated Phase 3 comparison & benchmark suite running under Robolectric (SDK 34, native graphics).
 *
 * IMPORTANT: These results measure JVM/Robolectric behavior ONLY and do NOT constitute
 * physical Android device or native QPDF ART runtime verification. Under Robolectric 4.16.1:
 * - SDK 34 ships a no-op ShadowPdfRenderer (returns pageCount=0, ignores PDF content/encryption).
 * - SDK 36 invokes real PdfProcessor which crashes on JVM with NoSuchMethodError: FileDescriptor.getOwnerId$().
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HybridPrototypeComparisonTest {

    private lateinit var context: Context
    private lateinit var workDir: File
    private lateinit var fixtures: PrototypeFixtures
    private lateinit var pdfRendererAdapter: PdfRendererAdapter
    private lateinit var itextAdapter: ItextGPrototypeAdapter
    private lateinit var pdfBoxAdapter: PdfBoxPrototypeAdapter
    private lateinit var qpdfAdapter: QpdfPrototypeAdapter

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        workDir = Files.createTempDirectory("flipp_phase3_proto_").toFile()
        fixtures = PdfFixtureFactory.createAll(context, File(workDir, "fixtures"))
        pdfRendererAdapter = PdfRendererAdapter()
        itextAdapter = ItextGPrototypeAdapter()
        pdfBoxAdapter = PdfBoxPrototypeAdapter(context, File(workDir, "scratch"))
        qpdfAdapter = QpdfPrototypeAdapter()
    }

    @After
    fun tearDown() {
        workDir.deleteRecursively()
    }

    private fun <T> measureOp(label: String, block: () -> T): Pair<T, Triple<Long, Long, Long>> {
        val rt = Runtime.getRuntime()
        System.gc()
        val beforeUsed = (rt.totalMemory() - rt.freeMemory()) / 1024L
        val result: T
        val elapsedNs = measureNanoTime {
            result = block()
        }
        val afterUsed = (rt.totalMemory() - rt.freeMemory()) / 1024L
        val elapsedMs = elapsedNs / 1_000_000L
        val deltaKb = afterUsed - beforeUsed
        println("[BENCH] $label | timeMs=$elapsedMs | heapDeltaKb=$deltaKb")
        return result to Triple(elapsedMs, deltaKb, afterUsed)
    }

    @Test
    fun inspectAndMetadata_acrossEngines_matchesCountsBoxesAndRotations() {
        val mixedInput = PdfInput.LocalFile(fixtures.mixedPageSizes)
        val rotInput = PdfInput.LocalFile(fixtures.rotatedAndCropped)

        val itextMixed = (itextAdapter.inspect(mixedInput) as PdfEngineResult.Success).value
        val boxMixed = (pdfBoxAdapter.inspect(mixedInput) as PdfEngineResult.Success).value
        val rendererMixed = (pdfRendererAdapter.inspect(mixedInput) as PdfEngineResult.Success).value

        assertEquals(4, itextMixed.pageCount)
        assertEquals(4, boxMixed.pageCount)
        // Robolectric 4.16.1 SDK 34 ShadowPdfRenderer returns 0 regardless of file content (matches :app tests).
        // Physical device / instrumentation testing is required to verify real Android PDFium pageCount.
        assertEquals(0, rendererMixed.pageCount)
        println("[SHADOW_LIMIT] PdfRenderer.pageCount under Robolectric SDK 34=${rendererMixed.pageCount} (expected 4 on real Android PDFium)")

        // Legal page (index 2) = 612 x 1008 pt
        assertEquals(612f, itextMixed.pages[2].mediaWidthPt, 1f)
        assertEquals(1008f, itextMixed.pages[2].mediaHeightPt, 1f)
        assertEquals(612f, boxMixed.pages[2].mediaWidthPt, 1f)
        assertEquals(1008f, boxMixed.pages[2].mediaHeightPt, 1f)

        // Rotated & cropped PDF: CropBox = 500x680, rotations = 0,90,180,270
        val itextRot = (itextAdapter.inspect(rotInput) as PdfEngineResult.Success).value
        val boxRot = (pdfBoxAdapter.inspect(rotInput) as PdfEngineResult.Success).value
        assertEquals(listOf(0, 90, 180, 270), itextRot.pages.map { it.rotationDegrees })
        assertEquals(listOf(0, 90, 180, 270), boxRot.pages.map { it.rotationDegrees })
        assertEquals(500f, itextRot.pages[0].cropWidthPt, 1f)
        assertEquals(500f, boxRot.pages[0].cropWidthPt, 1f)
        assertEquals(680f, boxRot.pages[0].cropHeightPt, 1f)

        // Corrupted & empty inputs fail cleanly without crashing
        assertTrue(itextAdapter.inspect(PdfInput.LocalFile(fixtures.corrupted)) is PdfEngineResult.InvalidDocument)
        assertTrue(pdfBoxAdapter.inspect(PdfInput.LocalFile(fixtures.corrupted)) is PdfEngineResult.InvalidDocument)
        val rendererCorrupt = pdfRendererAdapter.inspect(PdfInput.LocalFile(fixtures.corrupted))
        assertTrue(
            "Expected InvalidDocument on real PDFium or ShadowPdfRenderer pageCount=0, got $rendererCorrupt",
            rendererCorrupt is PdfEngineResult.InvalidDocument ||
                (rendererCorrupt is PdfEngineResult.Success && rendererCorrupt.value.pageCount == 0)
        )
        assertTrue(pdfBoxAdapter.inspect(PdfInput.LocalFile(fixtures.emptyFile)) is PdfEngineResult.InvalidDocument)

        // Existing digital signature detection in PdfBox-Android
        assertTrue(pdfBoxAdapter.hasExistingSignatures(PdfInput.LocalFile(fixtures.signedStub)))
        assertFalse(pdfBoxAdapter.hasExistingSignatures(PdfInput.LocalFile(fixtures.simpleText)))

        println("[INSPECT] mixedPages=${boxMixed.pageCount} itextProducer=${itextMixed.producer} signedStubDetected=true")
    }

    @Test
    fun renderPage_androidPdfRendererVsPdfBoxRenderer_outputsValidBitmaps() {
        val inputs = listOf(
            "simple_text" to fixtures.simpleText,
            "image_heavy_8" to fixtures.imageHeavy8,
            "scanned_10" to fixtures.scanned10,
            "large_50" to fixtures.largeDoc50
        )

        for ((name, file) in inputs) {
            val (nativeRes, nativeStats) = measureOp("RENDER PdfRenderer $name") {
                pdfRendererAdapter.renderPage(PdfInput.LocalFile(file), pageIndex = 0, maxEdgePx = 1024)
            }
            val (boxRes, boxStats) = measureOp("RENDER PdfBox $name") {
                pdfBoxAdapter.renderPage(PdfInput.LocalFile(file), pageIndex = 0, maxEdgePx = 1024)
            }

            // Under Robolectric 4.16.1 SDK 34, ShadowPdfRenderer is a no-op returning pageCount=0
            // (see PdfUtilsPageCountTest.kt). Verify adapter fails cleanly with InvalidDocument
            // rather than crashing, and do NOT claim JVM verified PDFium rasterization.
            if (nativeRes is PdfEngineResult.Success) {
                val nativeBmp: Bitmap = nativeRes.value
                assertTrue(nativeBmp.width > 0 && nativeBmp.height > 0)
                assertTrue(maxOf(nativeBmp.width, nativeBmp.height) <= 1024)
                nativeBmp.recycle()
            } else {
                assertTrue("Expected clean InvalidDocument from ShadowPdfRenderer on $name: $nativeRes", nativeRes is PdfEngineResult.InvalidDocument)
                assertEquals(PdfEngineId.PDF_RENDERER, (nativeRes as PdfEngineResult.InvalidDocument).engineId)
            }

            assertTrue("PdfBox render failed on $name: $boxRes", boxRes is PdfEngineResult.Success)
            val boxBmp: Bitmap = (boxRes as PdfEngineResult.Success).value
            assertTrue(boxBmp.width > 0 && boxBmp.height > 0)
            assertTrue(maxOf(boxBmp.width, boxBmp.height) <= 1024)
            boxBmp.recycle()

            println("[RENDER_SUMMARY] $name | nativeResult=${nativeRes::class.simpleName} (${nativeStats.first}ms) | pdfBoxMs=${boxStats.first}")
        }

        // iTextG explicitly unsupported for rendering
        assertTrue(
            itextAdapter.renderPage(PdfInput.LocalFile(fixtures.simpleText), 0)
                is PdfEngineResult.UnsupportedOperation
        )
    }

    @Test
    fun extractText_englishMultiPageAndHindiUnicode_comparesAccuracy() {
        val (itext20, _) = measureOp("EXTRACT iTextG multipage_20") {
            itextAdapter.extractText(PdfInput.LocalFile(fixtures.multiPage20))
        }
        val (box20, _) = measureOp("EXTRACT PdfBox multipage_20") {
            pdfBoxAdapter.extractText(PdfInput.LocalFile(fixtures.multiPage20))
        }
        val itextText = (itext20 as PdfEngineResult.Success).value
        val boxText = (box20 as PdfEngineResult.Success).value
        assertTrue(itextText.contains("PAGE_MARKER_01") && itextText.contains("PAGE_MARKER_20"))
        assertTrue(boxText.contains("PAGE_MARKER_01") && boxText.contains("PAGE_MARKER_20"))

        // PdfRenderer explicitly unsupported for text extraction on minSdk 26
        assertTrue(
            pdfRendererAdapter.extractText(PdfInput.LocalFile(fixtures.simpleText))
                is PdfEngineResult.UnsupportedOperation
        )

        // Hindi / Devanagari & Latin extended Unicode extraction
        println("[UNICODE] fontUsed=${fixtures.hindiFontUsed} filePresent=${fixtures.hindiUnicode != null}")
        val unicodeFile = fixtures.hindiUnicode
        if (unicodeFile != null) {
            val boxUnicode = (pdfBoxAdapter.extractText(PdfInput.LocalFile(unicodeFile)) as PdfEngineResult.Success).value
            val itextUnicode = (itextAdapter.extractText(PdfInput.LocalFile(unicodeFile)) as PdfEngineResult.Success).value
            val boxLatinOk = boxUnicode.contains("café") && boxUnicode.contains("€100")
            val itextLatinOk = itextUnicode.contains("café") && itextUnicode.contains("€100")
            val boxHindiExact = boxUnicode.contains("नमस्ते") && boxUnicode.contains("हिन्दी")
            val itextHindiExact = itextUnicode.contains("नमस्ते") && itextUnicode.contains("हिन्दी")
            println("[UNICODE_RESULT] boxLatin=$boxLatinOk itextLatin=$itextLatinOk boxHindi=$boxHindiExact itextHindi=$itextHindiExact")
            assertTrue("Expected PdfBox to extract Latin extended text", boxLatinOk)
        }
    }

    @Test
    fun mergeSplitAndDelete_acrossItextAndPdfBox_preservesPageCountsAndContent() {
        val mergeInputs = listOf(
            PdfInput.LocalFile(fixtures.simpleText),
            PdfInput.LocalFile(fixtures.mergeCompanion)
        )
        val itextMerged = File(workDir, "merged_itext.pdf")
        val boxMerged = File(workDir, "merged_pdfbox.pdf")

        val (iMergeRes, _) = measureOp("MERGE iTextG 1p+2p") {
            itextAdapter.merge(mergeInputs) { FileOutputStream(itextMerged) }
        }
        val (bMergeRes, _) = measureOp("MERGE PdfBox 1p+2p") {
            pdfBoxAdapter.merge(mergeInputs) { FileOutputStream(boxMerged) }
        }
        assertTrue(iMergeRes is PdfEngineResult.Success && bMergeRes is PdfEngineResult.Success)
        assertEquals(3, (pdfBoxAdapter.inspect(PdfInput.LocalFile(itextMerged)) as PdfEngineResult.Success).value.pageCount)
        assertEquals(3, (pdfBoxAdapter.inspect(PdfInput.LocalFile(boxMerged)) as PdfEngineResult.Success).value.pageCount)

        // Split pages 5..10 (6 pages) from 20-page PDF
        val itextSplit = File(workDir, "split_itext.pdf")
        val boxSplit = File(workDir, "split_pdfbox.pdf")
        val (iSplitRes, _) = measureOp("SPLIT iTextG 20p[5..10]") {
            itextAdapter.split(PdfInput.LocalFile(fixtures.multiPage20), 5, 10) { FileOutputStream(itextSplit) }
        }
        val (bSplitRes, _) = measureOp("SPLIT PdfBox 20p[5..10]") {
            pdfBoxAdapter.split(PdfInput.LocalFile(fixtures.multiPage20), 5, 10) { FileOutputStream(boxSplit) }
        }
        assertTrue(iSplitRes is PdfEngineResult.Success && bSplitRes is PdfEngineResult.Success)
        val bSplitMeta = (pdfBoxAdapter.inspect(PdfInput.LocalFile(boxSplit)) as PdfEngineResult.Success).value
        assertEquals(6, bSplitMeta.pageCount)
        val splitText = (pdfBoxAdapter.extractText(PdfInput.LocalFile(boxSplit)) as PdfEngineResult.Success).value
        assertTrue(splitText.contains("PAGE_MARKER_05") && splitText.contains("PAGE_MARKER_10"))
        assertFalse(splitText.contains("PAGE_MARKER_04"))

        // Delete pages {1, 2, 20} -> 17 pages remaining
        val itextDel = File(workDir, "del_itext.pdf")
        val boxDel = File(workDir, "del_pdfbox.pdf")
        val (iDelRes, _) = measureOp("DELETE iTextG 20p-{1,2,20}") {
            itextAdapter.deletePages(PdfInput.LocalFile(fixtures.multiPage20), setOf(1, 2, 20)) { FileOutputStream(itextDel) }
        }
        val (bDelRes, _) = measureOp("DELETE PdfBox 20p-{1,2,20}") {
            pdfBoxAdapter.deletePages(PdfInput.LocalFile(fixtures.multiPage20), setOf(1, 2, 20)) { FileOutputStream(boxDel) }
        }
        assertTrue(iDelRes is PdfEngineResult.Success && bDelRes is PdfEngineResult.Success)
        assertEquals(17, (pdfBoxAdapter.inspect(PdfInput.LocalFile(itextDel)) as PdfEngineResult.Success).value.pageCount)
        assertEquals(17, (pdfBoxAdapter.inspect(PdfInput.LocalFile(boxDel)) as PdfEngineResult.Success).value.pageCount)
        val delText = (pdfBoxAdapter.extractText(PdfInput.LocalFile(boxDel)) as PdfEngineResult.Success).value
        assertFalse(delText.contains("PAGE_MARKER_01"))
        assertFalse(delText.contains("PAGE_MARKER_20"))
        assertTrue(delText.contains("PAGE_MARKER_03") && delText.contains("PAGE_MARKER_19"))

        println("[STRUCTURAL_SIZES] merge(iText=${itextMerged.length()}B pdfBox=${boxMerged.length()}B) " +
            "split(iText=${itextSplit.length()}B pdfBox=${boxSplit.length()}B) " +
            "delete(iText=${itextDel.length()}B pdfBox=${boxDel.length()}B)")
    }

    @Test
    fun encryptionCrossMatrix_validatesR5vsR6AndWrongPasswordHandling() {
        val r5File = PdfInput.LocalFile(fixtures.encryptedR5Itext)
        val r6File = PdfInput.LocalFile(fixtures.encryptedR6PdfBox)
        val goodPw = PasswordCredential.fromTempString(PdfFixtureFactory.TEST_PASSWORD)
        val badPw = PasswordCredential.fromTempString(PdfFixtureFactory.WRONG_PASSWORD)

        try {
            // 1. Inspect encryption revision emitted by each engine
            val r5Meta = (itextAdapter.inspect(r5File, goodPw) as PdfEngineResult.Success).value
            val r6Meta = (pdfBoxAdapter.inspect(r6File, goodPw) as PdfEngineResult.Success).value
            assertEquals("iTextG 5.5.10 emits AES-256 Revision 5", 5, r5Meta.encryptionRevision)
            assertEquals("PdfBox-Android emits AES-256 Revision 6", 6, r6Meta.encryptionRevision)
            println("[CRYPTO] itextG_V=${r5Meta.encryptionVersion}_R=${r5Meta.encryptionRevision} | pdfBox_V=${r6Meta.encryptionVersion}_R=${r6Meta.encryptionRevision}")

            // 2. Android PdfRenderer refuses both encrypted PDFs on real Android (SecurityException);
            // under Robolectric 4.16.1 SDK 34 ShadowPdfRenderer returns pageCount=0 without checking /Encrypt.
            val r5RendererRes = pdfRendererAdapter.inspect(r5File)
            val r6RendererRes = pdfRendererAdapter.inspect(r6File)
            println("[CRYPTO] PdfRenderer inspect under Robolectric SDK 34: r5=$r5RendererRes r6=$r6RendererRes")
            assertTrue(
                r5RendererRes is PdfEngineResult.EncryptedInputRequired ||
                    (r5RendererRes is PdfEngineResult.Success && r5RendererRes.value.pageCount == 0)
            )
            assertTrue(
                r6RendererRes is PdfEngineResult.EncryptedInputRequired ||
                    (r6RendererRes is PdfEngineResult.Success && r6RendererRes.value.pageCount == 0)
            )

            // 3. PdfBox reads BOTH R=5 (from iTextG) and R=6 (from PdfBox), and confirms R=5/V=5 on disk
            val boxReadsR5 = pdfBoxAdapter.inspect(r5File, goodPw)
            assertTrue(boxReadsR5 is PdfEngineResult.Success)
            assertEquals(5, (boxReadsR5 as PdfEngineResult.Success).value.encryptionVersion)
            assertEquals(5, boxReadsR5.value.encryptionRevision)
            assertTrue(pdfBoxAdapter.inspect(r6File, goodPw) is PdfEngineResult.Success)

            // 4. iTextG reads R=5, but FAILS on modern AES-256 R=6
            val itextReadsR6 = itextAdapter.inspect(r6File, goodPw)
            println("[CRYPTO] itextG reading R=6 result: $itextReadsR6")
            assertTrue(itextReadsR6 is PdfEngineResult.InvalidDocument)

            // 5. Wrong password cleanly produces WrongPassword (never logs secret)
            assertTrue(itextAdapter.inspect(r5File, badPw) is PdfEngineResult.WrongPassword)
            assertTrue(pdfBoxAdapter.inspect(r5File, badPw) is PdfEngineResult.WrongPassword)
            assertTrue(pdfBoxAdapter.inspect(r6File, badPw) is PdfEngineResult.WrongPassword)
            assertEquals("PasswordCredential(***)", goodPw.toString())

            // 6. Unlock R=5 using PdfBox and R=6 using PdfBox -> verify plain & renderable by PdfRenderer
            val unlockedR5 = File(workDir, "unlocked_r5_by_pdfbox.pdf")
            val unlockedR6 = File(workDir, "unlocked_r6_by_pdfbox.pdf")
            assertTrue(pdfBoxAdapter.unlock(r5File, goodPw) { FileOutputStream(unlockedR5) } is PdfEngineResult.Success)
            assertTrue(pdfBoxAdapter.unlock(r6File, goodPw) { FileOutputStream(unlockedR6) } is PdfEngineResult.Success)

            assertFalse((pdfBoxAdapter.inspect(PdfInput.LocalFile(unlockedR5)) as PdfEngineResult.Success).value.isEncrypted)
            assertFalse((pdfBoxAdapter.inspect(PdfInput.LocalFile(unlockedR6)) as PdfEngineResult.Success).value.isEncrypted)
            assertTrue(pdfRendererAdapter.inspect(PdfInput.LocalFile(unlockedR5)) is PdfEngineResult.Success)
            assertTrue(pdfRendererAdapter.inspect(PdfInput.LocalFile(unlockedR6)) is PdfEngineResult.Success)

            // 7. PdfBox protectAes256 round-trip
            val newlyProtected = File(workDir, "newly_protected_r6.pdf")
            assertTrue(
                pdfBoxAdapter.protectAes256(PdfInput.LocalFile(fixtures.simpleText), goodPw) {
                    FileOutputStream(newlyProtected)
                } is PdfEngineResult.Success
            )
            val newMeta = (pdfBoxAdapter.inspect(PdfInput.LocalFile(newlyProtected), goodPw) as PdfEngineResult.Success).value
            assertEquals(6, newMeta.encryptionRevision)
        } finally {
            goodPw.close()
            badPw.close()
        }
    }

    @Test
    fun losslessCompression_measuresItextObjStmVsPdfBoxNoObjStm() {
        val targets = listOf(
            "multipage_20_uncompressed" to fixtures.multiPage20,
            "already_objstm" to fixtures.alreadyObjStm,
            "scanned_10" to fixtures.scanned10,
            "large_50" to fixtures.largeDoc50
        )

        for ((name, file) in targets) {
            val inBytes = file.length()
            val itextOut = File(workDir, "comp_itext_$name.pdf")
            val boxOut = File(workDir, "comp_pdfbox_$name.pdf")

            val (iRes, iStats) = measureOp("COMPRESS iTextG $name") {
                itextAdapter.compressLossless(PdfInput.LocalFile(file)) { FileOutputStream(itextOut) }
            }
            val (bRes, bStats) = measureOp("COMPRESS PdfBox $name") {
                pdfBoxAdapter.compressLossless(PdfInput.LocalFile(file)) { FileOutputStream(boxOut) }
            }

            assertTrue(iRes is PdfEngineResult.Success && bRes is PdfEngineResult.Success)
            val iBytes = itextOut.length()
            val bBytes = boxOut.length()
            val iDeltaPct = (iBytes - inBytes) * 100.0 / inBytes
            val bDeltaPct = (bBytes - inBytes) * 100.0 / inBytes
            println(
                "[COMPRESS] $name | in=${inBytes}B | " +
                    "iTextG=${iBytes}B (${String.format("%.2f", iDeltaPct)}%, ${iStats.first}ms) | " +
                    "PdfBox=${bBytes}B (${String.format("%.2f", bDeltaPct)}%, ${bStats.first}ms)"
            )
        }
    }

    @Test
    fun qpdfAdapterAndHybridRouter_enforcesHonestAvailabilityAndNoSilentFallback() {
        assertFalse("libflipp_qpdf_jni must not be loaded in Phase 3 JVM prototype", qpdfAdapter.isNativeLibraryLoaded)
        assertTrue(
            qpdfAdapter.compressLossless(PdfInput.LocalFile(fixtures.simpleText)) {
                FileOutputStream(File(workDir, "should_not_exist.pdf"))
            } is PdfEngineResult.BackendUnavailable
        )
        assertTrue(
            qpdfAdapter.extractText(PdfInput.LocalFile(fixtures.simpleText))
                is PdfEngineResult.UnsupportedOperation
        )

        val engineMap = mapOf(
            PdfEngineId.PDF_RENDERER to pdfRendererAdapter,
            PdfEngineId.ITEXTG to itextAdapter,
            PdfEngineId.PDFBOX_ANDROID to pdfBoxAdapter,
            PdfEngineId.QPDF to qpdfAdapter
        )

        // Target policy routes compression to QPDF and refuses silent fallback to iTextG/PdfBox
        val targetRouter = HybridPdfEngineRouter(engineMap, HybridPdfEngineRouter.TARGET_HYBRID_POLICY)
        val compressRes = targetRouter.compressLossless(PdfInput.LocalFile(fixtures.simpleText)) {
            FileOutputStream(File(workDir, "should_not_exist_2.pdf"))
        }
        assertTrue(compressRes is PdfEngineResult.BackendUnavailable)
        assertEquals(PdfEngineId.QPDF, (compressRes as PdfEngineResult.BackendUnavailable).engineId)

        // Interim no-NDK policy explicitly routes render->PdfRenderer, text->PdfBox, compress->iTextG
        val interimRouter = HybridPdfEngineRouter(engineMap, HybridPdfEngineRouter.INTERIM_NO_NDK_POLICY)
        val bmpRes = interimRouter.renderPage(PdfInput.LocalFile(fixtures.simpleText), 0, 512)
        // Confirm router strictly delegates to PDF_RENDERER (no silent fallback to PDFBOX_ANDROID)
        when (bmpRes) {
            is PdfEngineResult.Success -> bmpRes.value.recycle()
            is PdfEngineResult.InvalidDocument -> {
                assertEquals(PdfEngineId.PDF_RENDERER, bmpRes.engineId)
            }
            else -> throw AssertionError("Unexpected router renderPage result: $bmpRes")
        }

        val textRes = interimRouter.extractText(PdfInput.LocalFile(fixtures.simpleText))
        assertTrue(textRes is PdfEngineResult.Success)
        assertTrue((textRes as PdfEngineResult.Success).value.contains("Flipp Phase 3"))

        val interimCompOut = File(workDir, "interim_compressed.pdf")
        val interimCompRes = interimRouter.compressLossless(PdfInput.LocalFile(fixtures.multiPage20)) {
            FileOutputStream(interimCompOut)
        }
        assertTrue(interimCompRes is PdfEngineResult.Success)
        assertTrue(interimCompOut.length() < fixtures.multiPage20.length())
    }
}
