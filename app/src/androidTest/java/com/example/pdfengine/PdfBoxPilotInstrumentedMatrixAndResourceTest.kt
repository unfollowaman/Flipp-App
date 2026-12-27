package com.example.pdfengine

import android.content.Context
import android.net.Uri
import android.os.Debug
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.PdfOperationError
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.filter.FilterFactory
import com.tom_roush.pdfbox.filter.MissingImageReaderException
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.CancellationException
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.util.zip.DeflaterOutputStream
import kotlin.system.measureNanoTime

/**
 * Android ART instrumentation suite covering full D1-D4 PDF compatibility matrix
 * (split-password RC4/AES-128/AES-256 R=6, multi-filter JPX, JPX decode boundaries,
 * malformed inputs) and runtime resource/FD/heap repeat-loop telemetry.
 */
@RunWith(AndroidJUnit4::class)
class PdfBoxPilotInstrumentedMatrixAndResourceTest {

    private lateinit var context: Context
    private lateinit var workDir: File
    private val pdfBox = PdfBoxProductionAdapter()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context.applicationContext)
        workDir = Files.createTempDirectory("flipp_art_matrix_").toFile()
        InProcessSafDocumentsProvider.clearAll()
    }

    @After
    fun tearDown() {
        Thread.interrupted()
        InProcessSafDocumentsProvider.clearAll()
        workDir.deleteRecursively()
        File(context.cacheDir, PdfBoxProductionAdapter.DEFAULT_SCRATCH_SUBDIR).deleteRecursively()
    }

    private fun assertZeroScratchLeftovers() {
        val root = File(context.cacheDir, PdfBoxProductionAdapter.DEFAULT_SCRATCH_SUBDIR)
        val remaining = root.listFiles()?.toList().orEmpty()
        assertTrue("Expected zero leftover PdfBox scratch dirs, found $remaining", remaining.isEmpty())
    }

    private fun sampleJpxBytes(): ByteArray = byteArrayOf(
        0x00, 0x00, 0x00, 0x0C, 0x6A, 0x50, 0x20, 0x20,
        0x0D, 0x0A, 0x87.toByte(), 0x0A,
        0xFF.toByte(), 0x4F, 0xFF.toByte(), 0x51,
        0x00, 0x29, 0x00, 0x00
    )

    private fun createBasePdf(name: String, marker: String): File {
        val target = File(workDir, name)
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(50f, 750f)
                cs.showText(marker)
                cs.endText()
            }
            doc.save(target)
        }
        return target
    }

    private fun encryptWithPolicy(
        source: File,
        name: String,
        userPw: String,
        ownerPw: String,
        keyBits: Int,
        preferAes: Boolean = false
    ): File {
        val target = File(workDir, name)
        PDDocument.load(source).use { doc ->
            val policy = StandardProtectionPolicy(ownerPw, userPw, AccessPermission().apply {
                setCanPrint(false)
                setCanExtractContent(false)
                setCanModify(false)
            }).apply {
                encryptionKeyLength = keyBits
                isPreferAES = preferAes
            }
            doc.protect(policy)
            doc.save(target)
        }
        return target
    }

    private fun createJpxPdf(name: String, marker: String, flateWrapped: Boolean = false): File {
        val target = File(workDir, name)
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(50f, 750f)
                cs.showText(marker)
                cs.endText()
            }
            val body = if (flateWrapped) {
                ByteArrayOutputStream().also { baos ->
                    DeflaterOutputStream(baos).use { it.write(sampleJpxBytes()) }
                }.toByteArray()
            } else {
                sampleJpxBytes()
            }
            val jpxStream = COSStream().apply {
                setItem(COSName.TYPE, COSName.XOBJECT)
                setItem(COSName.SUBTYPE, COSName.IMAGE)
                setInt(COSName.WIDTH, 4)
                setInt(COSName.HEIGHT, 4)
                setItem(COSName.COLORSPACE, COSName.DEVICERGB)
                setInt(COSName.BITS_PER_COMPONENT, 8)
                if (flateWrapped) {
                    setItem(COSName.FILTER, COSArray().apply { add(COSName.FLATE_DECODE); add(COSName.JPX_DECODE) })
                } else {
                    setItem(COSName.FILTER, COSName.JPX_DECODE)
                }
                createRawOutputStream().use { it.write(body) }
            }
            val res = page.resources ?: PDResources().also { page.resources = it }
            val xObj = res.cosObject.getCOSDictionary(COSName.XOBJECT)
                ?: COSDictionary().also { res.cosObject.setItem(COSName.XOBJECT, it) }
            xObj.setItem(COSName.getPDFName("ImJpx"), jpxStream)
            doc.save(target)
        }
        return target
    }

    @Test
    fun artD1_splitPasswordEmptyUserUnencryptedAndReopenMatrix() {
        val marker = "ART_D1_MATRIX_MARKER"
        val base = createBasePdf("art_d1_base.pdf", marker)
        val rc440 = encryptWithPolicy(base, "art_rc4_40.pdf", "User40", "Owner40", keyBits = 40, preferAes = false)
        val rc4128 = encryptWithPolicy(base, "art_rc4_128.pdf", "User128", "Owner128", keyBits = 128, preferAes = false)
        val aes128 = encryptWithPolicy(base, "art_aes_128.pdf", "User128A", "Owner128A", keyBits = 128, preferAes = true)
        val aesR6 = encryptWithPolicy(base, "art_r6.pdf", "UserR6", "OwnerR6", keyBits = 256, preferAes = true)

        data class SplitSpec(val file: File, val u: String, val o: String, val scheme: PdfEncryptionScheme)
        val cases = listOf(
            SplitSpec(rc440, "User40", "Owner40", PdfEncryptionScheme.RC4_40_OR_128),
            SplitSpec(rc4128, "User128", "Owner128", PdfEncryptionScheme.RC4_40_OR_128),
            SplitSpec(aes128, "User128A", "Owner128A", PdfEncryptionScheme.AES_128),
            SplitSpec(aesR6, "UserR6", "OwnerR6", PdfEncryptionScheme.AES_256_R6)
        )

        for ((idx, spec) in cases.withIndex()) {
            val uri = Uri.fromFile(spec.file)
            PilotPasswordCredential.fromTempString(spec.u).use { uCred ->
                val enc = pdfBox.inspectEncryption(context, uri, uCred)
                assertTrue(enc is ProductionPdfResult.Success && enc.value.scheme == spec.scheme)
                val info = (enc as ProductionPdfResult.Success).value
                assertEquals(false, info.permissions?.isOwnerAuthenticated)
                assertEquals(false, info.permissions?.canPrint)

                val failOut = File(workDir, "fail_user_$idx.pdf")
                val rej = FileOutputStream(failOut).use { out -> pdfBox.unlockPdf(context, uri, uCred, out) }
                assertTrue(rej is ProductionPdfResult.Failure && rej.error == PdfOperationError.InvalidPassword)
                assertEquals(0L, failOut.length())
            }
            PilotPasswordCredential.fromTempString(spec.o).use { oCred ->
                val okFile = File(workDir, "ok_owner_$idx.pdf")
                val res = FileOutputStream(okFile).use { out -> pdfBox.unlockPdf(context, uri, oCred, out) }
                assertTrue(res is ProductionPdfResult.Success && res.value.authenticatedAsOwner == true && okFile.length() > 0L)

                val reopen = pdfBox.inspectEncryption(context, Uri.fromFile(okFile))
                assertTrue(reopen is ProductionPdfResult.Success && !reopen.value.isEncrypted)
                val txt = pdfBox.extractText(context, Uri.fromFile(okFile))
                assertTrue(txt is ProductionPdfResult.Success && txt.value.contains(marker))
            }
            PilotPasswordCredential.fromTempString("").use { empty ->
                val eRes = pdfBox.unlockPdf(context, uri, empty, ByteArrayOutputStream())
                assertTrue(eRes is ProductionPdfResult.Failure && eRes.error == PdfOperationError.MissingPassword)
            }
            val nRes = pdfBox.unlockPdf(context, uri, null, ByteArrayOutputStream())
            assertTrue(nRes is ProductionPdfResult.Failure && nRes.error == PdfOperationError.MissingPassword)
        }

        val emptyUserR6 = encryptWithPolicy(base, "art_eu_r6.pdf", "", "OwnerEuR6", keyBits = 256, preferAes = true)
        PilotPasswordCredential.fromTempString("").use { empty ->
            val euFail = pdfBox.unlockPdf(context, Uri.fromFile(emptyUserR6), empty, ByteArrayOutputStream())
            assertTrue(euFail is ProductionPdfResult.Failure && euFail.error == PdfOperationError.MissingPassword)
        }
        PilotPasswordCredential.fromTempString("OwnerEuR6").use { owner ->
            val euOk = ByteArrayOutputStream()
            val res = pdfBox.unlockPdf(context, Uri.fromFile(emptyUserR6), owner, euOk)
            assertTrue(res is ProductionPdfResult.Success && euOk.size() > 0)
        }

        val plainOut = File(workDir, "plain_unlocked.pdf")
        val plainRes = FileOutputStream(plainOut).use { out -> pdfBox.unlockPdf(context, Uri.fromFile(base), null, out) }
        assertTrue(plainRes is ProductionPdfResult.Success && plainRes.value.sourceScheme == PdfEncryptionScheme.UNENCRYPTED)
        assertZeroScratchLeftovers()
    }

    @Test
    fun artD2ToD4_jpxMultiFilterBoundariesMalformedAndLargePdf() {
        val multiJpx = createJpxPdf("art_multi_jpx.pdf", "ART_MULTI_JPX", flateWrapped = true)
        val plainJpx = createJpxPdf("art_plain_jpx.pdf", "ART_PLAIN_JPX", flateWrapped = false)
        val aes128Jpx = encryptWithPolicy(plainJpx, "art_aes128_jpx.pdf", "JpxPw", "JpxPw", keyBits = 128, preferAes = true)
        val r6Jpx = encryptWithPolicy(plainJpx, "art_r6_jpx.pdf", "JpxPw", "JpxPw", keyBits = 256, preferAes = true)

        PilotPasswordCredential.fromTempString("JpxPw").use { pw ->
            for ((label, f, c) in listOf(
                Triple("multi", multiJpx, null),
                Triple("aes128", aes128Jpx, pw),
                Triple("r6", r6Jpx, pw)
            )) {
                val out = ByteArrayOutputStream()
                val res = pdfBox.unlockPdf(context, Uri.fromFile(f), c, out)
                assertTrue("$label JPX unlock failed: $res", res is ProductionPdfResult.Success && out.size() > 0)
                PDDocument.load(out.toByteArray()).use { pd ->
                    val xObj = pd.getPage(0).resources.cosObject.getCOSDictionary(COSName.XOBJECT)
                    val im = xObj?.getCOSStream(COSName.getPDFName("ImJpx"))
                    assertNotNull(im)
                    val filter = im!!.getDictionaryObject(COSName.FILTER)
                    if (label == "multi") {
                        val arr = filter as COSArray
                        assertEquals(COSName.FLATE_DECODE, arr.getObject(0))
                        assertEquals(COSName.JPX_DECODE, arr.getObject(1))
                    } else {
                        assertEquals(COSName.JPX_DECODE, filter)
                        assertArrayEquals(sampleJpxBytes(), im.createRawInputStream().use { it.readBytes() })
                    }
                }
            }
        }

        // D3: Decode/encode failures & unrelated LinkageError propagation on ART
        val decodeErr = runCatching {
            pdfBox.runWithJpxCodecGuard {
                FilterFactory.INSTANCE.getFilter(COSName.JPX_DECODE)
                    .decode(ByteArrayInputStream(sampleJpxBytes()), ByteArrayOutputStream(), COSDictionary(), 0)
            }
        }.exceptionOrNull()
        assertTrue(decodeErr is MissingImageReaderException)

        val encodeErr = runCatching {
            pdfBox.runWithJpxCodecGuard {
                COSStream().createOutputStream(COSName.JPX_DECODE).use { it.write(sampleJpxBytes()) }
            }
        }.exceptionOrNull()
        assertTrue(encodeErr is IOException)

        val unrelated = UnsatisfiedLinkError("art_native_boom")
        try {
            pdfBox.runWithJpxCodecGuard<Unit> { throw unrelated }
            fail("Unrelated LinkageError must not be suppressed")
        } catch (t: Throwable) {
            assertTrue(t === unrelated)
        }

        // D4: Malformed inputs & unsupported security handler + bounded 40-page R=6 PDF
        val malformed = listOf(
            "empty.pdf" to ByteArray(0),
            "trunc.pdf" to "%PDF-".toByteArray(),
            "badroot.pdf" to "%PDF-1.4\n1 0 obj\n42\nendobj\nxref\n0 2\n0000000000 65535 f \n0000000009 00000 n \ntrailer\n<< /Size 2 /Root 1 0 R >>\nstartxref\n32\n%%EOF".toByteArray()
        )
        for ((name, bytes) in malformed) {
            val f = File(workDir, name).apply { writeBytes(bytes) }
            val r = pdfBox.inspectMetadata(context, Uri.fromFile(f))
            assertTrue("$name expected CorruptedDocument, got $r", r is ProductionPdfResult.Failure && r.error == PdfOperationError.CorruptedDocument)
        }

        val pubSecPdf = File(workDir, "pubsec.pdf").apply {
            val body = "%PDF-1.7\n1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n" +
                "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n" +
                "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] >>\nendobj\n" +
                "4 0 obj\n<< /Filter /Adobe.PubSec /V 4 /R 4 >>\nendobj\n" +
                "xref\n0 5\n0000000000 65535 f \n0000000009 00000 n \n0000000058 00000 n \n0000000115 00000 n \n0000000180 00000 n \n" +
                "trailer\n<< /Size 5 /Root 1 0 R /Encrypt 4 0 R >>\nstartxref\n250\n%%EOF"
            writeBytes(body.toByteArray(Charsets.ISO_8859_1))
        }
        val pubRes = pdfBox.inspectMetadata(context, Uri.fromFile(pubSecPdf))
        assertTrue("Expected UnsupportedEncryption on PubSec, got $pubRes", pubRes is ProductionPdfResult.Failure && pubRes.error == PdfOperationError.UnsupportedEncryption)

        val large40p = File(workDir, "art_40p.pdf")
        PDDocument().use { doc ->
            repeat(40) { idx ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 11f)
                    cs.newLineAtOffset(40f, 740f)
                    cs.showText("ART page ${idx + 1}")
                    cs.endText()
                }
            }
            doc.save(large40p)
        }
        val large40pR6 = encryptWithPolicy(large40p, "art_40p_r6.pdf", "LargeArt#6", "LargeArt#6", keyBits = 256, preferAes = true)
        val largeOut = File(workDir, "art_40p_unlocked.pdf")
        PilotPasswordCredential.fromTempString("LargeArt#6").use { pw ->
            val u = FileOutputStream(largeOut).use { out -> pdfBox.unlockPdf(context, Uri.fromFile(large40pR6), pw, out) }
            assertTrue(u is ProductionPdfResult.Success && largeOut.length() > 0L)
        }
        val meta40 = pdfBox.inspectMetadata(context, Uri.fromFile(largeOut))
        assertTrue(meta40 is ProductionPdfResult.Success && !meta40.value.isEncrypted && meta40.value.pageCount == 40)
        assertZeroScratchLeftovers()
    }

    @Test
    fun artF_boundedRepeatLoopsFdCountNativeAndJavaHeapStability() {
        val baseJpx = createJpxPdf("art_f_jpx.pdf", "ART_F_RESOURCE_MARKER")
        val aes128 = encryptWithPolicy(baseJpx, "art_f_aes128.pdf", "ResPw#7", "ResPw#7", keyBits = 128, preferAes = true)
        val r6 = encryptWithPolicy(baseJpx, "art_f_r6.pdf", "ResPw#7", "ResPw#7", keyBits = 256, preferAes = true)
        val safR6 = InProcessSafDocumentsProvider.register(
            InProcessSafDocumentsProvider.Entry("res_r6", "res_r6.pdf", "application/pdf", r6)
        )

        val fdBefore = File("/proc/self/fd").listFiles()?.size ?: -1
        val rt = Runtime.getRuntime()
        System.gc()
        val javaBeforeKb = (rt.totalMemory() - rt.freeMemory()) / 1024L
        val nativeBeforeKb = Debug.getNativeHeapAllocatedSize() / 1024L

        val elapsedMs = measureNanoTime {
            PilotPasswordCredential.fromTempString("ResPw#7").use { pw ->
                PilotPasswordCredential.fromTempString("WrongResPw").use { wrong ->
                    repeat(10) {
                        val outAes = ByteArrayOutputStream()
                        assertTrue(pdfBox.unlockPdf(context, Uri.fromFile(aes128), pw, outAes) is ProductionPdfResult.Success)
                        val out6 = ByteArrayOutputStream()
                        assertTrue(pdfBox.unlockPdf(context, safR6, pw, out6) is ProductionPdfResult.Success)
                        assertTrue(pdfBox.inspectMetadata(context, safR6, pw) is ProductionPdfResult.Success)
                        assertTrue(pdfBox.extractText(context, safR6, pw) is ProductionPdfResult.Success)
                        val wOut = ByteArrayOutputStream()
                        assertTrue(pdfBox.unlockPdf(context, safR6, wrong, wOut) is ProductionPdfResult.Failure)
                        assertEquals(0, wOut.size())
                    }
                }
            }
            repeat(5) { idx ->
                Thread.currentThread().interrupt()
                try {
                    pdfBox.unlockPdf(context, safR6, null, ByteArrayOutputStream())
                    fail("Expected CancellationException at iter $idx")
                } catch (_: CancellationException) {
                    // Expected
                } finally {
                    Thread.interrupted()
                }
            }
        } / 1_000_000L

        System.gc()
        val fdAfter = File("/proc/self/fd").listFiles()?.size ?: -1
        val javaAfterKb = (rt.totalMemory() - rt.freeMemory()) / 1024L
        val nativeAfterKb = Debug.getNativeHeapAllocatedSize() / 1024L
        val pssKb = Debug.getPss()

        Log.i(
            "FlippArtResource",
            "[4B7_ART_RESOURCE] elapsedMs=$elapsedMs fdBefore=$fdBefore fdAfter=$fdAfter " +
                "javaBeforeKb=$javaBeforeKb javaAfterKb=$javaAfterKb nativeBeforeKb=$nativeBeforeKb nativeAfterKb=$nativeAfterKb pssKb=$pssKb"
        )
        if (fdBefore >= 0 && fdAfter >= 0) {
            assertTrue("FD count grew excessively: before=$fdBefore after=$fdAfter", (fdAfter - fdBefore) <= 4)
        }
        assertZeroScratchLeftovers()
    }
}
