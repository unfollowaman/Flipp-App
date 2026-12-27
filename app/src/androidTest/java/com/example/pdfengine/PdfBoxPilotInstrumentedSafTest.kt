package com.example.pdfengine

import android.content.Context
import android.provider.DocumentsContract
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.PdfOperationError
import com.example.PdfUtils
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files

/**
 * Android ART & SAF instrumentation test suite for the PdfBox production adapter.
 *
 * NOTE: Compiles cleanly into `:app:assembleDebugAndroidTest`; requires an Android device or
 * emulator (Android ART) to execute. Does not run on the offline host container where ADB devices
 * are absent.
 */
@RunWith(AndroidJUnit4::class)
class PdfBoxPilotInstrumentedSafTest {

    private lateinit var context: Context
    private lateinit var workDir: File
    private val pdfBox = PdfBoxProductionAdapter()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context.applicationContext)
        workDir = Files.createTempDirectory("flipp_art_saf_").toFile()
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

    private fun createPlainPdf(name: String, text: String): File {
        val target = File(workDir, name)
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(50f, 750f)
                cs.showText(text)
                cs.endText()
            }
            doc.save(target)
        }
        return target
    }

    private fun sampleJpxBytes(): ByteArray = byteArrayOf(
        0x00, 0x00, 0x00, 0x0C, 0x6A, 0x50, 0x20, 0x20,
        0x0D, 0x0A, 0x87.toByte(), 0x0A,
        0xFF.toByte(), 0x4F, 0xFF.toByte(), 0x51,
        0x00, 0x29, 0x00, 0x00
    )

    private fun createJpxPdf(name: String, marker: String): File {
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
            val jpxStream = COSStream().apply {
                setItem(COSName.TYPE, COSName.XOBJECT)
                setItem(COSName.SUBTYPE, COSName.IMAGE)
                setInt(COSName.WIDTH, 4)
                setInt(COSName.HEIGHT, 4)
                setItem(COSName.COLORSPACE, COSName.DEVICERGB)
                setInt(COSName.BITS_PER_COMPONENT, 8)
                setItem(COSName.FILTER, COSName.JPX_DECODE)
                createRawOutputStream().use { it.write(sampleJpxBytes()) }
            }
            val res = page.resources ?: PDResources().also { page.resources = it }
            val xObj = res.cosObject.getCOSDictionary(COSName.XOBJECT)
                ?: COSDictionary().also { res.cosObject.setItem(COSName.XOBJECT, it) }
            xObj.setItem(COSName.getPDFName("ImJpx"), jpxStream)
            doc.save(target)
        }
        return target
    }

    private fun createJpxContentPdf(name: String): File {
        val body = sampleJpxBytes()
        val head = buildString {
            append("%PDF-1.7\n")
            append("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
            append("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n")
            append("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R >>\nendobj\n")
            append("4 0 obj\n<< /Length ${body.size} /Filter /JPXDecode >>\nstream\n")
        }
        val tail = "\nendstream\nendobj\n" +
            "xref\n0 5\n0000000000 65535 f \n0000000009 00000 n \n0000000058 00000 n \n" +
            "0000000115 00000 n \n0000000196 00000 n \n" +
            "trailer\n<< /Size 5 /Root 1 0 R >>\nstartxref\n290\n%%EOF"
        return File(workDir, name).apply {
            FileOutputStream(this).use { out ->
                out.write(head.toByteArray(Charsets.ISO_8859_1))
                out.write(body)
                out.write(tail.toByteArray(Charsets.ISO_8859_1))
            }
        }
    }

    private fun encryptWithAes128(source: File, name: String, userPw: String, ownerPw: String): File {
        val target = File(workDir, name)
        PDDocument.load(source).use { doc ->
            val policy = StandardProtectionPolicy(ownerPw, userPw, AccessPermission().apply {
                setCanPrint(false)
                setCanExtractContent(false)
                setCanModify(false)
            }).apply {
                encryptionKeyLength = 128
                isPreferAES = true
            }
            doc.protect(policy)
            doc.save(target)
        }
        return target
    }

    private fun encryptR6(source: File, name: String, userPw: String, ownerPw: String): File {
        val target = File(workDir, name)
        PDDocument.load(source).use { doc ->
            val policy = StandardProtectionPolicy(ownerPw, userPw, AccessPermission().apply {
                setCanPrint(false)
                setCanExtractContent(false)
                setCanModify(false)
            }).apply { encryptionKeyLength = 256 }
            doc.protect(policy)
            doc.save(target)
        }
        return target
    }

    @Test
    fun safAes128AndR6UnlockJpxPreservationAndSafPersistence() {
        val plainJpx = createJpxPdf("art_jpx_base.pdf", "ART_SAF_JPX_MARKER")
        val aes128Single = encryptWithAes128(plainJpx, "art_aes128_single.pdf", "ArtSingle#4", "ArtSingle#4")
        val r6Single = File(workDir, "art_r6_single.pdf").also { out ->
            FileOutputStream(out).use { PdfUtils.protectPdf(context, android.net.Uri.fromFile(plainJpx), "ArtSingle#6", it) }
        }
        val r6Split = encryptR6(plainJpx, "art_r6_split.pdf", "ArtUser6", "ArtOwner6")

        val uriAes128 = InProcessSafDocumentsProvider.register(
            InProcessSafDocumentsProvider.Entry("doc_aes128", "single_aes128.pdf", "application/pdf", aes128Single)
        )
        val uriR6 = InProcessSafDocumentsProvider.register(
            InProcessSafDocumentsProvider.Entry("doc_r6", "single_r6.pdf", "application/pdf", r6Single)
        )
        val uriR6Split = InProcessSafDocumentsProvider.register(
            InProcessSafDocumentsProvider.Entry("doc_r6_split", "split_r6.pdf", "application/pdf", r6Split)
        )
        val destFile = File(workDir, "art_dest_r6.pdf")
        val destUri = InProcessSafDocumentsProvider.register(
            InProcessSafDocumentsProvider.Entry("doc_dest", "unlocked.pdf", "application/pdf", destFile, writeGranted = true)
        )

        // 1. Persisted-grant / AES-128 & R=6 single-password unlock via SAF URIs -> writable SAF destination
        PilotPasswordCredential.fromTempString("ArtSingle#4").use { pw4 ->
            val out4 = ByteArrayOutputStream()
            val res4 = pdfBox.unlockPdf(context, uriAes128, pw4, out4)
            assertTrue("ART AES-128 unlock failed: $res4", res4 is ProductionPdfResult.Success && out4.size() > 0)
        }

        PilotPasswordCredential.fromTempString("ArtSingle#6").use { pw6 ->
            context.contentResolver.openOutputStream(destUri, "wt")!!.use { out ->
                val res6 = pdfBox.unlockPdf(context, uriR6, pw6, out)
                assertTrue("ART R=6 SAF export failed: $res6", res6 is ProductionPdfResult.Success)
            }
            assertTrue(destFile.length() > 0L)
            PDDocument.load(destFile).use { doc ->
                assertFalse(doc.isEncrypted)
                val xObj = doc.getPage(0).resources.cosObject.getCOSDictionary(COSName.XOBJECT)
                val imJpx = xObj?.getCOSStream(COSName.getPDFName("ImJpx"))
                assertNotNull(imJpx)
                assertEquals(COSName.JPX_DECODE, imJpx!!.getItem(COSName.FILTER))
                assertArrayEquals(sampleJpxBytes(), imJpx.createRawInputStream().use { it.readBytes() })
            }
        }

        // 2. Wrong password & user-only owner-permission rejection leave 0 output bytes
        PilotPasswordCredential.fromTempString("WrongArtPw").use { wrong ->
            val outWrong = ByteArrayOutputStream()
            val res = pdfBox.unlockPdf(context, uriR6, wrong, outWrong)
            assertTrue(res is ProductionPdfResult.Failure && res.error == PdfOperationError.InvalidPassword)
            assertEquals(0, outWrong.size())
        }
        PilotPasswordCredential.fromTempString("ArtUser6").use { userOnly ->
            val outUser = ByteArrayOutputStream()
            val res = pdfBox.unlockPdf(context, uriR6Split, userOnly, outUser)
            assertTrue(res is ProductionPdfResult.Failure && res.error == PdfOperationError.InvalidPassword)
            assertEquals(0, outUser.size())
        }

        // 3. Metadata inspection & persisted SAF grants remain active on PDFBOX_ANDROID
        val metaRes = PilotPasswordCredential.fromTempString("ArtSingle#4").use { pw4 ->
            pdfBox.inspectMetadata(context, uriAes128, pw4)
        }
        assertTrue(
            "Expected PDFBOX_ANDROID metadata Success, got $metaRes",
            metaRes is ProductionPdfResult.Success && metaRes.backend == ProductionPdfBackend.PDFBOX_ANDROID
        )
        assertTrue(InProcessSafDocumentsProvider.isPersisted("doc_aes128"))
        assertTrue(InProcessSafDocumentsProvider.isPersisted("doc_r6"))
        assertZeroScratchLeftovers()
    }

    @Test
    fun safRevokedPermissionMissingSourceIoFailureReadOnlyDestDuplicateNamesAndCancel() {
        val docA = createPlainPdf("dup_a.pdf", "UNIQUE_CONTENT_ALPHA")
        val docB = createPlainPdf("dup_b.pdf", "UNIQUE_CONTENT_BETA")
        val jpxContent = createJpxContentPdf("art_jpx_decode.pdf")

        // Duplicate display names ("statement.pdf") must preserve distinct URI identities
        val uriDupA = InProcessSafDocumentsProvider.register(
            InProcessSafDocumentsProvider.Entry("doc_dup_a", "statement.pdf", "application/pdf", docA)
        )
        val uriDupB = InProcessSafDocumentsProvider.register(
            InProcessSafDocumentsProvider.Entry("doc_dup_b", "statement.pdf", "application/pdf", docB)
        )
        assertNotEquals(uriDupA, uriDupB)
        context.contentResolver.query(uriDupA, null, null, null, null)!!.use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("statement.pdf", c.getString(c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)))
        }
        val textA = pdfBox.extractText(context, uriDupA)
        val textB = pdfBox.extractText(context, uriDupB)
        assertTrue(textA is ProductionPdfResult.Success && textA.value.contains("UNIQUE_CONTENT_ALPHA"))
        assertTrue(textB is ProductionPdfResult.Success && textB.value.contains("UNIQUE_CONTENT_BETA"))

        // Persisted grant verification before and after revocation -> PermissionDenied
        assertTrue(InProcessSafDocumentsProvider.isPersisted("doc_dup_a"))
        InProcessSafDocumentsProvider.revokeRead("doc_dup_a")
        assertFalse(InProcessSafDocumentsProvider.isPersisted("doc_dup_a"))
        val revokedRes = pdfBox.inspectMetadata(context, uriDupA)
        assertTrue(revokedRes is ProductionPdfResult.Failure && revokedRes.error == PdfOperationError.PermissionDenied)

        // Missing/deleted source -> ProcessingFailure
        val missingUri = InProcessSafDocumentsProvider.register(
            InProcessSafDocumentsProvider.Entry("doc_deleted", "gone.pdf", "application/pdf", docB, deleted = true)
        )
        val missingRes = pdfBox.inspectMetadata(context, missingUri)
        assertTrue(missingRes is ProductionPdfResult.Failure && missingRes.error is PdfOperationError.ProcessingFailure)

        // Provider broken pipe read stream -> exact CorruptedDocument or ProcessingFailure (never crash)
        val pipeUri = InProcessSafDocumentsProvider.register(
            InProcessSafDocumentsProvider.Entry("doc_pipe_err", "broken.pdf", "application/pdf", null, simulateIoErrorOnRead = true)
        )
        val pipeRes = pdfBox.inspectMetadata(context, pipeUri)
        assertTrue(
            "Broken pipe expected CorruptedDocument or ProcessingFailure, got $pipeRes",
            pipeRes is ProductionPdfResult.Failure &&
                (pipeRes.error == PdfOperationError.CorruptedDocument || pipeRes.error is PdfOperationError.ProcessingFailure)
        )

        // Read-only destination SecurityException on SAF output open
        val roFile = File(workDir, "ro_dest.pdf")
        val roDestUri = InProcessSafDocumentsProvider.register(
            InProcessSafDocumentsProvider.Entry("doc_ro_dest", "ro.pdf", "application/pdf", roFile, writeGranted = false)
        )
        try {
            context.contentResolver.openOutputStream(roDestUri, "w")?.use { }
            fail("Expected SecurityException for read-only destination")
        } catch (_: SecurityException) {
            // Expected SAF provider denial
        }
        assertFalse(roFile.exists())

        // OutputStream write failure leaves zero partial files in PdfBox scratch
        val failOut = object : OutputStream() {
            override fun write(b: Int) = throw IOException("ART write fail")
            override fun write(b: ByteArray, off: Int, len: Int) = throw IOException("ART write fail")
        }
        val outFailRes = pdfBox.unlockPdf(context, uriDupB, null, failOut)
        assertTrue(outFailRes is ProductionPdfResult.Failure && outFailRes.error is PdfOperationError.ProcessingFailure)

        // JPX decode boundary without jp2-android returns controlled ProcessingFailure(MissingImageReaderException)
        val uriJpxDecode = InProcessSafDocumentsProvider.register(
            InProcessSafDocumentsProvider.Entry("doc_jpx_decode", "jpx.pdf", "application/pdf", jpxContent)
        )
        val jpxDecodeRes = pdfBox.extractText(context, uriJpxDecode)
        assertTrue(
            jpxDecodeRes is ProductionPdfResult.Failure &&
                jpxDecodeRes.error is PdfOperationError.ProcessingFailure &&
                jpxDecodeRes.error.cause is MissingImageReaderException
        )

        // Deterministic mid-pipe SAF cooperative interruption throws CancellationException & cleans scratch
        val readerThread = Thread.currentThread()
        val slowPipeUri = InProcessSafDocumentsProvider.register(
            InProcessSafDocumentsProvider.Entry(
                documentId = "doc_slow_cancel",
                displayName = "slow.pdf",
                mimeType = "application/pdf",
                file = null,
                simulateSlowPipeForCancel = true,
                onFirstBytesFlushed = Runnable { readerThread.interrupt() }
            )
        )
        val cancelOut = ByteArrayOutputStream()
        try {
            pdfBox.unlockPdf(context, slowPipeUri, null, cancelOut)
            fail("Interrupted mid-pipe unlock must throw CancellationException")
        } catch (_: CancellationException) {
            // Expected cooperative cancellation during SAF stream copy
        } finally {
            Thread.interrupted()
        }
        assertEquals(0, cancelOut.size())
        assertZeroScratchLeftovers()
    }
}
