package com.example

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import com.example.pdfengine.PdfBoxProductionAdapter
import com.example.pdfengine.PdfEncryptionScheme
import com.example.pdfengine.PilotPasswordCredential
import com.example.pdfengine.ProductionPdfResult
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.DeflaterOutputStream

/**
 * Compatibility & edge-case verification suite (host JVM / Robolectric SDK 34):
 * - Workstream A: `/JPXDecode` preservation during unlock/metadata/text vs controlled error when
 *   actual JPEG 2000 decoding is required, plus narrow `NoClassDefFoundError` boundary checks.
 * - Workstream B: Single-password and split-password (`AES-128` / `AES-256 R=6`) unlock &
 *   owner-permission verification rejecting user-only and empty-user unlocks cleanly.
 * - Workstream E: SAF error paths, output failures, cooperative cancellation, and resource cleanup.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase4B5CompatibilityTest {

    private lateinit var context: Context
    private lateinit var workDir: File
    private val pdfBox = PdfBoxProductionAdapter()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        workDir = Files.createTempDirectory("flipp_phase4b5_").toFile()
    }

    @After
    fun tearDown() {
        Thread.interrupted()
        workDir.deleteRecursively()
        File(context.cacheDir, PdfBoxProductionAdapter.DEFAULT_SCRATCH_SUBDIR).deleteRecursively()
    }

    private fun assertZeroScratchLeftovers() {
        val root = File(context.cacheDir, PdfBoxProductionAdapter.DEFAULT_SCRATCH_SUBDIR)
        val remaining = root.listFiles()?.toList().orEmpty()
        assertTrue("Expected zero leftover PdfBox scratch dirs, found $remaining", remaining.isEmpty())
    }

    private fun createPlainTextPdf(name: String, text: String): File {
        val target = File(workDir, name)
        PDFBoxResourceLoader.init(context.applicationContext)
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(48f, 750f)
                cs.showText(text)
                cs.endText()
            }
            doc.save(target)
        }
        return target
    }

    /**
     * Minimal valid JP2 box header + codestream SOC/SIZ prefix for structural stream-preservation tests.
     */
    private fun sampleJpxBytes(): ByteArray = byteArrayOf(
        0x00, 0x00, 0x00, 0x0C, 0x6A, 0x50, 0x20, 0x20,
        0x0D, 0x0A, 0x87.toByte(), 0x0A,
        0xFF.toByte(), 0x4F, 0xFF.toByte(), 0x51,
        0x00, 0x29, 0x00, 0x00
    )

    private fun createPdfWithJpxImage(
        name: String,
        markerText: String,
        payload: ByteArray = sampleJpxBytes(),
        multiFilterFlatePlusJpx: Boolean = false,
        includeExtraOrdinaryImage: Boolean = false
    ): File {
        val target = File(workDir, name)
        PDFBoxResourceLoader.init(context.applicationContext)
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(48f, 750f)
                cs.showText(markerText)
                cs.endText()
            }
            val encodedPayload = if (multiFilterFlatePlusJpx) {
                ByteArrayOutputStream().also { baos ->
                    DeflaterOutputStream(baos).use { it.write(payload) }
                }.toByteArray()
            } else {
                payload
            }
            val jpxStream = COSStream().apply {
                setItem(COSName.TYPE, COSName.XOBJECT)
                setItem(COSName.SUBTYPE, COSName.IMAGE)
                setInt(COSName.WIDTH, 4)
                setInt(COSName.HEIGHT, 4)
                setItem(COSName.COLORSPACE, COSName.DEVICERGB)
                setInt(COSName.BITS_PER_COMPONENT, 8)
                if (multiFilterFlatePlusJpx) {
                    setItem(
                        COSName.FILTER,
                        COSArray().apply {
                            add(COSName.FLATE_DECODE)
                            add(COSName.JPX_DECODE)
                        }
                    )
                } else {
                    setItem(COSName.FILTER, COSName.JPX_DECODE)
                }
                createRawOutputStream().use { it.write(encodedPayload) }
            }
            val resources = page.resources ?: PDResources().also { page.resources = it }
            val xObjects = resources.cosObject.getCOSDictionary(COSName.XOBJECT) ?: COSDictionary().also {
                resources.cosObject.setItem(COSName.XOBJECT, it)
            }
            xObjects.setItem(COSName.getPDFName("ImJpx"), jpxStream)

            if (includeExtraOrdinaryImage) {
                val ordStream = COSStream().apply {
                    setItem(COSName.TYPE, COSName.XOBJECT)
                    setItem(COSName.SUBTYPE, COSName.IMAGE)
                    setInt(COSName.WIDTH, 4)
                    setInt(COSName.HEIGHT, 4)
                    setItem(COSName.COLORSPACE, COSName.DEVICERGB)
                    setInt(COSName.BITS_PER_COMPONENT, 8)
                    createRawOutputStream().use { it.write(ByteArray(4 * 4 * 3) { 0x42 }) }
                }
                xObjects.setItem(COSName.getPDFName("ImOrd"), ordStream)
            }
            doc.save(target)
        }
        return target
    }

    /**
     * Builds a minimal valid PDF whose page content stream declares `/Filter /JPXDecode`, forcing
     * `PDFTextStripper.getText(doc)` -> `COSStream.createInputStream()` -> `JPXFilter.decode(...)`.
     */
    private fun createPdfWithJpxFilteredContentStream(name: String): File {
        val streamBody = sampleJpxBytes()
        val raw = buildString {
            append("%PDF-1.7\n")
            append("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
            append("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n")
            append("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R >>\nendobj\n")
            append("4 0 obj\n<< /Length ${streamBody.size} /Filter /JPXDecode >>\nstream\n")
        }
        val tail = "\nendstream\nendobj\n" +
            "xref\n0 5\n0000000000 65535 f \n0000000009 00000 n \n0000000058 00000 n \n" +
            "0000000115 00000 n \n0000000196 00000 n \n" +
            "trailer\n<< /Size 5 /Root 1 0 R >>\nstartxref\n290\n%%EOF"
        return File(workDir, name).apply {
            FileOutputStream(this).use { out ->
                out.write(raw.toByteArray(Charsets.ISO_8859_1))
                out.write(streamBody)
                out.write(tail.toByteArray(Charsets.ISO_8859_1))
            }
        }
    }

    private fun encryptWithPolicy(
        source: File,
        name: String,
        userPassword: String,
        ownerPassword: String,
        keyLength: Int,
        preferAes: Boolean,
        permissions: AccessPermission = AccessPermission().apply {
            setCanPrint(true)
            setCanExtractContent(true)
        }
    ): File {
        val target = File(workDir, name)
        PDFBoxResourceLoader.init(context.applicationContext)
        PDDocument.load(source).use { doc ->
            val policy = StandardProtectionPolicy(ownerPassword, userPassword, permissions).apply {
                encryptionKeyLength = keyLength
                isPreferAES = preferAes
            }
            doc.protect(policy)
            doc.save(target)
        }
        return target
    }

    private fun encryptR6(
        source: File,
        name: String,
        userPassword: String,
        ownerPassword: String,
        permissions: AccessPermission = AccessPermission().apply {
            setCanPrint(true)
            setCanExtractContent(true)
        }
    ): File = encryptWithPolicy(source, name, userPassword, ownerPassword, 256, true, permissions)

    @Test
    fun workstreamA_jpxPreservedOnUnlockAndGuardedOnDecode() {
        val ordinary = createPlainTextPdf("ord_4b5.pdf", "ORDINARY_PDF_4B5")
        val jpxSingle = createPdfWithJpxImage("jpx_single_4b5.pdf", "JPX_SINGLE_TEXT")
        val jpxMalformed = createPdfWithJpxImage(
            "jpx_malformed_4b5.pdf",
            "JPX_MALFORMED_TEXT",
            payload = byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x7F.toByte())
        )
        val jpxMultiFilter = createPdfWithJpxImage(
            "jpx_multi_4b5.pdf",
            "JPX_MULTI_FILTER_TEXT",
            multiFilterFlatePlusJpx = true
        )
        val jpxMixed = createPdfWithJpxImage(
            "jpx_mixed_4b5.pdf",
            "JPX_MIXED_TEXT",
            includeExtraOrdinaryImage = true
        )

        // 1. Ordinary, JPX image, malformed JPX image, multi-filter JPX, and mixed JPX+ordinary PDFs
        // MUST NOT be rejected merely for containing /JPXDecode image XObjects.
        for ((label, file, expectedMarker) in listOf(
            Triple("ordinary", ordinary, "ORDINARY_PDF_4B5"),
            Triple("jpx_single", jpxSingle, "JPX_SINGLE_TEXT"),
            Triple("jpx_malformed_img", jpxMalformed, "JPX_MALFORMED_TEXT"),
            Triple("jpx_multi_filter", jpxMultiFilter, "JPX_MULTI_FILTER_TEXT"),
            Triple("jpx_mixed", jpxMixed, "JPX_MIXED_TEXT")
        )) {
            val uri = Uri.fromFile(file)
            val meta = pdfBox.inspectMetadata(context, uri)
            val text = pdfBox.extractText(context, uri)
            val unlockOut = ByteArrayOutputStream()
            val unlock = pdfBox.unlockPdf(context, uri, null, unlockOut)

            assertTrue("$label inspectMetadata failed: $meta", meta is ProductionPdfResult.Success)
            assertTrue("$label extractText failed: $text", text is ProductionPdfResult.Success && text.value.contains(expectedMarker))
            assertTrue("$label unlockPdf failed: $unlock", unlock is ProductionPdfResult.Success)
            assertTrue("$label unlock produced empty output", unlockOut.size() > 0)
        }

        // Verify multi-filter /JPXDecode XObject structure & payload stay preserved after PdfBox unlock/save
        val multiOut = ByteArrayOutputStream()
        assertTrue(pdfBox.unlockPdf(context, Uri.fromFile(jpxMultiFilter), null, multiOut) is ProductionPdfResult.Success)
        PDDocument.load(multiOut.toByteArray()).use { doc ->
            val xObjDict = doc.getPage(0).resources.cosObject.getCOSDictionary(COSName.XOBJECT)
            val imJpx = xObjDict?.getCOSStream(COSName.getPDFName("ImJpx"))
            assertNotNull("Expected ImJpx stream preserved in unlocked PDF", imJpx)
            val filters = imJpx!!.getDictionaryObject(COSName.FILTER) as? COSArray
            assertNotNull(filters)
            assertEquals(COSName.FLATE_DECODE, filters!!.getObject(0))
            assertEquals(COSName.JPX_DECODE, filters.getObject(1))
        }

        // 2. AES-128 and AES-256 R=6 PDFs containing /JPXDecode image XObjects:
        // inspect & extract succeed before unlock, and unlock removes encryption while preserving JPX stream.
        val pw = "JpxCrypto#4B5"
        val aes128Jpx = encryptWithPolicy(jpxSingle, "jpx_aes128_4b5.pdf", pw, pw, 128, true)
        val r6Jpx = encryptR6(jpxSingle, "jpx_r6_4b5.pdf", pw, pw)

        PilotPasswordCredential.fromTempString(pw).use { cred ->
            for ((label, file, expectedScheme) in listOf(
                Triple("aes128_jpx", aes128Jpx, PdfEncryptionScheme.AES_128),
                Triple("r6_jpx", r6Jpx, PdfEncryptionScheme.AES_256_R6)
            )) {
                val uri = Uri.fromFile(file)
                val encInfo = pdfBox.inspectEncryption(context, uri, cred)
                val textBefore = pdfBox.extractText(context, uri, cred)
                assertTrue("$label inspectEncryption failed: $encInfo", encInfo is ProductionPdfResult.Success && encInfo.value.scheme == expectedScheme)
                assertTrue("$label extractText before unlock failed: $textBefore", textBefore is ProductionPdfResult.Success && textBefore.value.contains("JPX_SINGLE_TEXT"))

                val unlockedOut = ByteArrayOutputStream()
                val unlockRes = pdfBox.unlockPdf(context, uri, cred, unlockedOut)
                assertTrue("$label unlock failed: $unlockRes", unlockRes is ProductionPdfResult.Success)
                val unlockedFile = File(workDir, "unlk_$label.pdf").apply { writeBytes(unlockedOut.toByteArray()) }

                val reopenMetaB = pdfBox.inspectMetadata(context, Uri.fromFile(unlockedFile))
                val reopenTextB = pdfBox.extractText(context, Uri.fromFile(unlockedFile))
                assertTrue(reopenMetaB is ProductionPdfResult.Success && !reopenMetaB.value.isEncrypted)
                assertTrue(reopenTextB is ProductionPdfResult.Success && reopenTextB.value.contains("JPX_SINGLE_TEXT"))

                PDDocument.load(unlockedFile).use { pd ->
                    val xObjDict = pd.getPage(0).resources.cosObject.getCOSDictionary(COSName.XOBJECT)
                    val imJpx = xObjDict?.getCOSStream(COSName.getPDFName("ImJpx"))
                    assertNotNull("$label ImJpx stream missing after unlock", imJpx)
                    assertEquals(COSName.JPX_DECODE, imJpx!!.getItem(COSName.FILTER))
                    val rawJpx = imJpx.createRawInputStream().use { it.readBytes() }
                    assertArrayEquals("$label JPX raw bytes must be preserved untouched", sampleJpxBytes(), rawJpx)
                }
            }
        }

        // 3. When an operation GENUINELY invokes JPEG 2000 decoding (e.g. a /JPXDecode content stream
        // decoded by PDFTextStripper), it fails cleanly with ProcessingFailure(MissingImageReaderException)
        // and never throws an uncaught NoClassDefFoundError.
        val jpxDecodeRequired = createPdfWithJpxFilteredContentStream("jpx_content_stream_4b5.pdf")
        val decodeRes = pdfBox.extractText(context, Uri.fromFile(jpxDecodeRequired))
        assertTrue("Expected controlled Failure on JPX decode, got $decodeRes", decodeRes is ProductionPdfResult.Failure)
        val failure = decodeRes as ProductionPdfResult.Failure
        val err = failure.error
        assertTrue(
            "Expected ProcessingFailure(MissingImageReaderException), got $err",
            err is PdfOperationError.ProcessingFailure &&
                err.cause is MissingImageReaderException
        )
        val userMsg = failure.error.toUserMessage(
            passwordLockedMessage = "Password needed",
            fallbackMessage = "Could not process this PDF."
        )
        assertEquals("Could not process this PDF.", userMsg)

        // 4. Narrow NoClassDefFoundError guard proof
        try {
            pdfBox.runWithJpxCodecGuard<Unit> {
                throw NoClassDefFoundError("com/gemalto/jp2/JP2Decoder")
            }
            fail("Expected MissingImageReaderException for missing JP2Decoder")
        } catch (expected: MissingImageReaderException) {
            assertTrue(expected.cause is NoClassDefFoundError)
        }
        try {
            pdfBox.runWithJpxCodecGuard<Unit> {
                throw NoClassDefFoundError("com/gemalto/jp2/JP2Encoder")
            }
            fail("Expected MissingImageReaderException for missing JP2Encoder")
        } catch (expected: MissingImageReaderException) {
            assertTrue(expected.cause is NoClassDefFoundError)
        }
        try {
            pdfBox.runWithJpxCodecGuard<Unit> {
                throw NoClassDefFoundError("com/example/UnrelatedClass")
            }
            fail("Unrelated NoClassDefFoundError must not be suppressed")
        } catch (expected: NoClassDefFoundError) {
            assertEquals("com/example/UnrelatedClass", expected.message)
        }
        try {
            pdfBox.runWithJpxCodecGuard<Unit> {
                throw UnsatisfiedLinkError("libunrelated.so not found")
            }
            fail("Unrelated LinkageError must not be suppressed")
        } catch (expected: UnsatisfiedLinkError) {
            assertEquals("libunrelated.so not found", expected.message)
        }

        assertZeroScratchLeftovers()
    }

    @Test
    fun workstreamB_flippSinglePasswordUnlocksAndSplitPasswordOwnerParity() {
        val base = createPlainTextPdf("wsb_base.pdf", "Workstream B Parity Marker")

        // 1. Flipp-created single-password R=6 (via production PdfUtils.protectPdf)
        val flippR6 = File(workDir, "flipp_single_r6.pdf").also { outFile ->
            FileOutputStream(outFile).use { fos ->
                PdfUtils.protectPdf(context, Uri.fromFile(base), "FlippSingle#4B5", fos)
            }
        }

        PilotPasswordCredential.fromTempString("FlippSingle#4B5").use { cred ->
            val r6BoxOut = ByteArrayOutputStream()
            val r6BRes = pdfBox.unlockPdf(context, Uri.fromFile(flippR6), cred, r6BoxOut)

            assertTrue("Flipp R=6 PdfBox unlock must succeed: $r6BRes", r6BRes is ProductionPdfResult.Success)
            assertEquals(true, (r6BRes as ProductionPdfResult.Success).value.authenticatedAsOwner)

            val r6Unlocked = File(workDir, "flipp_r6_unlk.pdf").apply { writeBytes(r6BoxOut.toByteArray()) }
            val r6Text = pdfBox.extractText(context, Uri.fromFile(r6Unlocked))
            assertTrue(r6Text is ProductionPdfResult.Success && r6Text.value.contains("Workstream B Parity Marker"))
        }

        // 2. Externally created split-password AES-128 & R=6 (distinct user vs owner password + restrictions)
        val restricted = AccessPermission().apply {
            setCanPrint(false)
            setCanExtractContent(false)
            setCanModify(false)
            setCanModifyAnnotations(false)
        }
        val aesSplit = encryptWithPolicy(base, "ext_split_aes128.pdf", "ExtUser128", "ExtOwner128", 128, true, restricted)
        val r6Split = encryptR6(base, "ext_split_r6.pdf", "ExtUser6", "ExtOwner6", restricted)
        val aesEmptyUser = encryptWithPolicy(base, "ext_empty_user_128.pdf", "", "ExtOwnerEmpty128", 128, true, restricted)
        val r6EmptyUser = encryptR6(base, "ext_empty_user_r6.pdf", "", "ExtOwnerEmpty6", restricted)

        // User-only unlock is rejected with InvalidPassword and 0 bytes written
        PilotPasswordCredential.fromTempString("ExtUser128").use { u128 ->
            val bOut = ByteArrayOutputStream()
            val bRes = pdfBox.unlockPdf(context, Uri.fromFile(aesSplit), u128, bOut)
            assertTrue(bRes is ProductionPdfResult.Failure && bRes.error == PdfOperationError.InvalidPassword)
            assertEquals(0, bOut.size())
        }
        PilotPasswordCredential.fromTempString("ExtUser6").use { u6 ->
            val bOut = ByteArrayOutputStream()
            val bRes = pdfBox.unlockPdf(context, Uri.fromFile(r6Split), u6, bOut)
            assertTrue(bRes is ProductionPdfResult.Failure && bRes.error == PdfOperationError.InvalidPassword)
            assertEquals(0, bOut.size())
        }

        // Empty-user unlock (null and explicit empty credential) is rejected with MissingPassword and 0 bytes written
        for (cred in listOf(null, PilotPasswordCredential.fromTempString(""))) {
            try {
                val b128Out = ByteArrayOutputStream()
                val b6Out = ByteArrayOutputStream()
                val b128Res = pdfBox.unlockPdf(context, Uri.fromFile(aesEmptyUser), cred, b128Out)
                val b6Res = pdfBox.unlockPdf(context, Uri.fromFile(r6EmptyUser), cred, b6Out)
                assertTrue("PdfBox AES-128 empty-user mismatch: $b128Res", b128Res is ProductionPdfResult.Failure && b128Res.error == PdfOperationError.MissingPassword)
                assertTrue("PdfBox R=6 empty-user mismatch: $b6Res", b6Res is ProductionPdfResult.Failure && b6Res.error == PdfOperationError.MissingPassword)
                assertEquals(0, b128Out.size())
                assertEquals(0, b6Out.size())
            } finally {
                cred?.close()
            }
        }

        // Owner password unlocks cleanly
        PilotPasswordCredential.fromTempString("ExtOwner6").use { o6 ->
            val out = ByteArrayOutputStream()
            val res = pdfBox.unlockPdf(context, Uri.fromFile(r6Split), o6, out)
            assertTrue(res is ProductionPdfResult.Success && res.value.authenticatedAsOwner == true)
            assertTrue(out.size() > 0)
        }
        assertZeroScratchLeftovers()
    }

    @Test
    fun workstreamE_safEdgeCasesAndLargeJpxResourceCleanup() {
        val plain = createPdfWithJpxImage("wse_large_base.pdf", "Large SAF 4B5")
        val encR6 = encryptR6(plain, "wse_large_r6.pdf", "SafPw#4B5", "SafPw#4B5")

        val authority = "com.example.test.phase4b5.saf"
        val opens = AtomicInteger(0)
        val closes = AtomicInteger(0)
        val provider = object : ContentProvider() {
            override fun onCreate(): Boolean = true
            override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? = when (uri.lastPathSegment) {
                "ok" -> ParcelFileDescriptor.open(encR6, ParcelFileDescriptor.MODE_READ_ONLY)
                "missing" -> throw FileNotFoundException("SAF item removed")
                "revoked" -> throw SecurityException("Permission Denial: reading provider revoked")
                else -> null
            }
            override fun query(uri: Uri, p: Array<out String>?, s: String?, sa: Array<out String>?, so: String?): Cursor? = null
            override fun getType(uri: Uri): String? = "application/pdf"
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
            override fun delete(uri: Uri, s: String?, sa: Array<out String>?): Int = 0
            override fun update(uri: Uri, values: ContentValues?, s: String?, sa: Array<out String>?): Int = 0
        }
        provider.attachInfo(
            context,
            android.content.pm.ProviderInfo().apply {
                this.authority = authority
                exported = true
            }
        )
        ShadowContentResolver.registerProviderInternal(authority, provider)
        val resolver = org.robolectric.Shadows.shadowOf(context.contentResolver)

        // Confirm ContentProvider.openFile is genuinely reachable on /ok, then verify /revoked & /missing
        PilotPasswordCredential.fromTempString("SafPw#4B5").use { pwOk ->
            val okOut = ByteArrayOutputStream()
            val okRes = pdfBox.unlockPdf(context, Uri.parse("content://$authority/ok"), pwOk, okOut)
            assertTrue("Expected /ok ContentProvider read to succeed, got $okRes", okRes is ProductionPdfResult.Success && okOut.size() > 0)
        }
        val revokedRes = pdfBox.unlockPdf(context, Uri.parse("content://$authority/revoked"), null, ByteArrayOutputStream())
        val missingSafRes = pdfBox.unlockPdf(context, Uri.parse("content://$authority/missing"), null, ByteArrayOutputStream())
        val missingFileRes = pdfBox.unlockPdf(context, Uri.fromFile(File(workDir, "absent_4b5.pdf")), null, ByteArrayOutputStream())
        assertTrue("Expected PermissionDenied on revoked SAF URI, got $revokedRes", revokedRes is ProductionPdfResult.Failure && revokedRes.error == PdfOperationError.PermissionDenied)
        assertTrue("Expected ProcessingFailure on missing SAF URI, got $missingSafRes", missingSafRes is ProductionPdfResult.Failure && missingSafRes.error is PdfOperationError.ProcessingFailure)
        assertTrue("Expected ProcessingFailure on missing file URI, got $missingFileRes", missingFileRes is ProductionPdfResult.Failure && missingFileRes.error is PdfOperationError.ProcessingFailure)

        // Output write error leaves no scratch files behind
        val writeFail = object : OutputStream() {
            override fun write(b: Int) = throw IOException("Disk full")
            override fun write(b: ByteArray, off: Int, len: Int) = throw IOException("Disk full")
        }
        PilotPasswordCredential.fromTempString("SafPw#4B5").use { pw ->
            val outErr = pdfBox.unlockPdf(context, Uri.fromFile(encR6), pw, writeFail)
            assertTrue(outErr is ProductionPdfResult.Failure && outErr.error is PdfOperationError.ProcessingFailure)

            // Large 40-page + JPX repeated SAF lifecycle closes every stream and cleans all scratch dirs
            val bigPdf = File(workDir, "wse_40p.pdf")
            PDFBoxResourceLoader.init(context.applicationContext)
            PDDocument().use { doc ->
                repeat(40) { idx ->
                    val page = PDPage(PDRectangle.A4)
                    doc.addPage(page)
                    PDPageContentStream(doc, page).use { cs ->
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA, 12f)
                        cs.newLineAtOffset(48f, 750f)
                        cs.showText("Large 4B5 Page ${idx + 1}")
                        cs.endText()
                    }
                }
                doc.save(bigPdf)
            }
            val bigR6 = encryptR6(bigPdf, "wse_40p_r6.pdf", "SafPw#4B5", "SafPw#4B5")

            repeat(5) { idx ->
                val uri = Uri.parse("content://$authority/big_$idx.pdf")
                opens.incrementAndGet()
                resolver.registerInputStream(
                    uri,
                    object : FilterInputStream(FileInputStream(bigR6)) {
                        override fun close() {
                            closes.incrementAndGet()
                            super.close()
                        }
                    }
                )
                val out = ByteArrayOutputStream()
                val res = pdfBox.unlockPdf(context, uri, pw, out)
                assertTrue("40p unlock iter $idx failed: $res", res is ProductionPdfResult.Success && out.size() > 0)
            }
        }
        assertEquals(opens.get(), closes.get())
        assertZeroScratchLeftovers()
    }
}
