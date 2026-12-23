package com.example.pdfengine

import android.content.Context
import android.provider.DocumentsContract
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.PdfOperationError
import com.example.PdfUtils
import com.itextpdf.text.Document
import com.itextpdf.text.PageSize
import com.itextpdf.text.Paragraph
import com.itextpdf.text.pdf.PdfArray
import com.itextpdf.text.pdf.PdfDictionary
import com.itextpdf.text.pdf.PdfName
import com.itextpdf.text.pdf.PdfNumber
import com.itextpdf.text.pdf.PdfReader
import com.itextpdf.text.pdf.PdfStamper
import com.itextpdf.text.pdf.PdfStream
import com.itextpdf.text.pdf.PdfWriter
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.filter.MissingImageReaderException
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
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
 * Phase 4B.6 Workstream D: Android ART & SAF instrumentation test suite for the PdfBox pilot.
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
    private val itext = ItextGProductionAdapter()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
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
        FileOutputStream(target).use { out ->
            val doc = Document(PageSize.A4)
            PdfWriter.getInstance(doc, out)
            doc.open()
            doc.add(Paragraph(text))
            doc.close()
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
        val src = createPlainPdf("src_$name", marker)
        val target = File(workDir, name)
        val reader = PdfReader(src.readBytes())
        try {
            FileOutputStream(target).use { out ->
                val stamper = PdfStamper(reader, out)
                val stream = PdfStream(sampleJpxBytes()).apply {
                    put(PdfName.TYPE, PdfName.XOBJECT)
                    put(PdfName.SUBTYPE, PdfName.IMAGE)
                    put(PdfName.WIDTH, PdfNumber(4))
                    put(PdfName.HEIGHT, PdfNumber(4))
                    put(PdfName.COLORSPACE, PdfName.DEVICERGB)
                    put(PdfName.BITSPERCOMPONENT, PdfNumber(8))
                    put(PdfName.FILTER, PdfName.JPXDECODE)
                }
                val ref = stamper.writer.addToBody(stream).indirectReference
                val pageDict = reader.getPageN(1)
                val res = pageDict.getAsDict(PdfName.RESOURCES) ?: PdfDictionary().also {
                    pageDict.put(PdfName.RESOURCES, it)
                }
                val xObj = res.getAsDict(PdfName.XOBJECT) ?: PdfDictionary().also {
                    res.put(PdfName.XOBJECT, it)
                }
                xObj.put(PdfName("ImJpx"), ref)
                stamper.close()
            }
        } finally {
            reader.close()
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

    private fun encryptR6(source: File, name: String, userPw: String, ownerPw: String): File {
        val target = File(workDir, name)
        PDFBoxResourceLoader.init(context.applicationContext)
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
    fun safR5AndR6UnlockJpxPreservationAndPilotFlagDefaults() {
        assertFalse(PdfEnginePilotFlags.DEFAULT_PDFBOX_PILOT_ENABLED)
        assertFalse(PdfEnginePilotFlags.DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED)

        val plainJpx = createJpxPdf("art_jpx_base.pdf", "ART_SAF_JPX_MARKER")
        val r5Single = File(workDir, "art_r5_single.pdf").also { out ->
            FileOutputStream(out).use { PdfUtils.protectPdf(context, android.net.Uri.fromFile(plainJpx), "ArtSingle#5", it) }
        }
        val r6Single = encryptR6(plainJpx, "art_r6_single.pdf", "ArtSingle#6", "ArtSingle#6")
        val r6Split = encryptR6(plainJpx, "art_r6_split.pdf", "ArtUser6", "ArtOwner6")

        val uriR5 = InProcessSafDocumentsProvider.register(
            InProcessSafDocumentsProvider.Entry("doc_r5", "single_r5.pdf", "application/pdf", r5Single)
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

        // 1. Persisted-grant / R=5 & R=6 single-password unlock via SAF URIs -> writable SAF destination
        PilotPasswordCredential.fromTempString("ArtSingle#5").use { pw5 ->
            val out5 = ByteArrayOutputStream()
            val res5 = pdfBox.unlockPdf(context, uriR5, pw5, out5)
            assertTrue("ART R=5 unlock failed: $res5", res5 is ProductionPdfResult.Success && out5.size() > 0)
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

        // 3. Default router stays on iTextG (never silent-switches to PdfBox)
        val defaultRouter = ProductionPdfEngineRouter()
        val itextRes = PilotPasswordCredential.fromTempString("ArtSingle#6").use { pw6 ->
            defaultRouter.unlockPdf(context, uriR6, pw6, ByteArrayOutputStream())
        }
        assertTrue(itextRes is ProductionPdfResult.Failure && itextRes.backend == ProductionPdfBackend.ITEXTG && itextRes.error == PdfOperationError.UnsupportedEncryption)
        val itextMetaRes = PilotPasswordCredential.fromTempString("ArtSingle#5").use { pw5 ->
            itext.inspectMetadata(context, uriR5, pw5)
        }
        assertTrue("Expected iTextG metadata Success on R=5, got $itextMetaRes", itextMetaRes is ProductionPdfResult.Success && itextMetaRes.backend == ProductionPdfBackend.ITEXTG)
        assertTrue(InProcessSafDocumentsProvider.isPersisted("doc_r5"))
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
