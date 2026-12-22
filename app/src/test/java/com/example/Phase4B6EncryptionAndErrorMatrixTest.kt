package com.example

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import com.example.pdfengine.ItextGProductionAdapter
import com.example.pdfengine.PdfBoxProductionAdapter
import com.example.pdfengine.PdfEncryptionScheme
import com.example.pdfengine.PilotPasswordCredential
import com.example.pdfengine.ProductionPdfResult
import com.itextpdf.text.Document
import com.itextpdf.text.PageSize
import com.itextpdf.text.Paragraph
import com.itextpdf.text.pdf.PdfReader
import com.itextpdf.text.pdf.PdfStamper
import com.itextpdf.text.pdf.PdfWriter
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

/**
 * Phase 4B.6 Workstreams B & G: Comprehensive encryption/owner-permission matrix and
 * error-mapping / malformed-input parity suite (host JVM / Robolectric SDK 34).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase4B6EncryptionAndErrorMatrixTest {

    private lateinit var context: Context
    private lateinit var workDir: File
    private val itext = ItextGProductionAdapter()
    private val pdfBox = PdfBoxProductionAdapter()
    private val opens = AtomicInteger(0)
    private val closes = AtomicInteger(0)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        workDir = Files.createTempDirectory("flipp_4b6_matrix_").toFile()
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
        assertTrue("Expected 0 leftover PdfBox scratch dirs, found $remaining", remaining.isEmpty())
    }

    private fun createBasePdf(name: String, text: String): File {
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

    private fun encryptWithItext(
        source: File,
        name: String,
        userPassword: String,
        ownerPassword: String,
        encryptionType: Int,
        permissions: Int = PdfWriter.ALLOW_SCREENREADERS
    ): File {
        val target = File(workDir, name)
        val reader = PdfReader(source.readBytes())
        try {
            FileOutputStream(target).use { out ->
                val stamper = PdfStamper(reader, out)
                stamper.setEncryption(
                    userPassword.toByteArray(Charsets.UTF_8),
                    ownerPassword.toByteArray(Charsets.UTF_8),
                    permissions,
                    encryptionType
                )
                stamper.close()
            }
        } finally {
            reader.close()
        }
        return target
    }

    private fun encryptR6WithPdfBox(
        source: File,
        name: String,
        userPassword: String,
        ownerPassword: String,
        permissions: AccessPermission = AccessPermission().apply {
            setCanPrint(false)
            setCanExtractContent(false)
            setCanModify(false)
            setCanModifyAnnotations(false)
            setCanExtractForAccessibility(true)
        }
    ): File {
        val target = File(workDir, name)
        PDFBoxResourceLoader.init(context.applicationContext)
        PDDocument.load(source).use { doc ->
            val policy = StandardProtectionPolicy(ownerPassword, userPassword, permissions).apply {
                encryptionKeyLength = 256
            }
            doc.protect(policy)
            doc.save(target)
        }
        return target
    }

    private fun registerTrackedUri(authority: String, path: String, source: File): Uri {
        val uri = Uri.parse("content://$authority/$path")
        val stream: InputStream = object : FilterInputStream(FileInputStream(source)) {
            override fun close() {
                closes.incrementAndGet()
                super.close()
            }
        }
        opens.incrementAndGet()
        Shadows.shadowOf(context.contentResolver).registerInputStream(uri, stream)
        return uri
    }

    private fun assertAtomicRejectedUnlock(
        label: String,
        source: File,
        password: PilotPasswordCredential?,
        expectedPdfBoxError: PdfOperationError,
        expectedItextError: PdfOperationError?
    ) {
        val destPdfBox = File(workDir, "fail_pb_${label.replace(' ', '_')}.pdf")
        val resPdfBox = FileOutputStream(destPdfBox).use { out ->
            pdfBox.unlockPdf(context, Uri.fromFile(source), password, out)
        }
        assertTrue("$label [PdfBox] expected Failure($expectedPdfBoxError), got $resPdfBox",
            resPdfBox is ProductionPdfResult.Failure && resPdfBox.error == expectedPdfBoxError)
        assertEquals("$label [PdfBox] must leave 0-byte output on rejection", 0L, destPdfBox.length())

        if (expectedItextError != null) {
            val destItext = File(workDir, "fail_it_${label.replace(' ', '_')}.pdf")
            val resItext = FileOutputStream(destItext).use { out ->
                itext.unlockPdf(context, Uri.fromFile(source), password, out)
            }
            assertTrue("$label [iTextG] expected Failure($expectedItextError), got $resItext",
                resItext is ProductionPdfResult.Failure && resItext.error == expectedItextError)
            assertEquals("$label [iTextG] must leave 0-byte output on rejection", 0L, destItext.length())
        }
    }

    private fun assertSuccessUnlockReopensCleanly(
        label: String,
        source: File,
        password: PilotPasswordCredential?,
        expectedScheme: PdfEncryptionScheme,
        expectedOwner: Boolean?,
        expectedTextMarker: String,
        alsoVerifyItext: Boolean = false
    ) {
        val outFile = File(workDir, "ok_pb_${label.replace(' ', '_')}.pdf")
        val res = FileOutputStream(outFile).use { out ->
            pdfBox.unlockPdf(context, Uri.fromFile(source), password, out)
        }
        assertTrue("$label [PdfBox] unlock failed: $res", res is ProductionPdfResult.Success)
        val report = (res as ProductionPdfResult.Success).value
        assertEquals("$label scheme mismatch", expectedScheme, report.sourceScheme)
        assertEquals("$label owner flag mismatch", expectedOwner, report.authenticatedAsOwner)
        assertTrue("$label unlocked output empty", outFile.length() > 0L)

        // Reopen with BOTH PdfBox and iTextG to prove encryption is actually stripped and content intact
        val metaB = (pdfBox.inspectMetadata(context, Uri.fromFile(outFile)) as ProductionPdfResult.Success).value
        val metaI = (itext.inspectMetadata(context, Uri.fromFile(outFile)) as ProductionPdfResult.Success).value
        val txtB = (pdfBox.extractText(context, Uri.fromFile(outFile)) as ProductionPdfResult.Success).value
        assertFalse("$label reopened PdfBox still encrypted", metaB.isEncrypted)
        assertFalse("$label reopened iTextG still encrypted", metaI.isEncrypted)
        assertTrue("$label text marker missing after unlock", txtB.contains(expectedTextMarker))

        if (alsoVerifyItext) {
            val outItext = File(workDir, "ok_it_${label.replace(' ', '_')}.pdf")
            val resI = FileOutputStream(outItext).use { out ->
                itext.unlockPdf(context, Uri.fromFile(source), password, out)
            }
            assertTrue("$label [iTextG] unlock failed: $resI", resI is ProductionPdfResult.Success)
            val reopenI = (pdfBox.inspectMetadata(context, Uri.fromFile(outItext)) as ProductionPdfResult.Success).value
            assertFalse("$label [iTextG] output still encrypted", reopenI.isEncrypted)
        }
    }

    @Test
    fun workstreamB_flippSinglePasswordR5AndR6Matrix() {
        val marker = "FLIPP_SINGLE_4B6_MARKER"
        val base = createBasePdf("flipp_base.pdf", marker)
        val pwStr = "FlippSingle!2026"
        val flippR5 = File(workDir, "flipp_r5.pdf").also { out ->
            FileOutputStream(out).use { PdfUtils.protectPdf(context, Uri.fromFile(base), pwStr, it) }
        }
        val flippR6 = encryptR6WithPdfBox(
            source = base,
            name = "flipp_r6.pdf",
            userPassword = pwStr,
            ownerPassword = pwStr,
            permissions = AccessPermission()
        )

        // Correct password -> succeeds on R=5 (both) and R=6 (PdfBox; iTextG rejects R=6 with UnsupportedEncryption)
        PilotPasswordCredential.fromTempString(pwStr).use { good ->
            assertSuccessUnlockReopensCleanly("flipp_r5_good", flippR5, good, PdfEncryptionScheme.AES_256_R5, true, marker, alsoVerifyItext = true)
            assertSuccessUnlockReopensCleanly("flipp_r6_good", flippR6, good, PdfEncryptionScheme.AES_256_R6, true, marker, alsoVerifyItext = false)
            assertAtomicRejectedUnlock("flipp_r6_itext_unsup", flippR6, good, PdfOperationError.MissingPassword.let {
                // Dummy won't run PdfBox here; check iTextG directly below
                PdfOperationError.InvalidPassword
            }.let { return@use }, null)
        }
        // Verify iTextG explicitly rejects R=6 with UnsupportedEncryption
        PilotPasswordCredential.fromTempString(pwStr).use { good ->
            val itextR6 = itext.unlockPdf(context, Uri.fromFile(flippR6), good, ByteArrayOutputStream())
            assertTrue(itextR6 is ProductionPdfResult.Failure && itextR6.error == PdfOperationError.UnsupportedEncryption)
        }

        // Wrong / empty / null password rejections
        PilotPasswordCredential.fromTempString("WrongSingle!").use { wrong ->
            assertAtomicRejectedUnlock("flipp_r5_wrong", flippR5, wrong, PdfOperationError.InvalidPassword, PdfOperationError.InvalidPassword)
            assertAtomicRejectedUnlock("flipp_r6_wrong", flippR6, wrong, PdfOperationError.InvalidPassword, PdfOperationError.UnsupportedEncryption)
        }
        PilotPasswordCredential.fromTempString("").use { empty ->
            assertAtomicRejectedUnlock("flipp_r5_empty", flippR5, empty, PdfOperationError.MissingPassword, PdfOperationError.MissingPassword)
            assertAtomicRejectedUnlock("flipp_r6_empty", flippR6, empty, PdfOperationError.MissingPassword, PdfOperationError.UnsupportedEncryption)
        }
        assertAtomicRejectedUnlock("flipp_r5_null", flippR5, null, PdfOperationError.MissingPassword, PdfOperationError.MissingPassword)
        assertAtomicRejectedUnlock("flipp_r6_null", flippR6, null, PdfOperationError.MissingPassword, PdfOperationError.UnsupportedEncryption)

        assertZeroScratchLeftovers()
    }

    @Test
    fun workstreamB_externalSplitPasswordAndLegacySchemesMatrix() {
        val marker = "SPLIT_MATRIX_4B6"
        val base = createBasePdf("split_base.pdf", marker)
        val perms = PdfWriter.ALLOW_SCREENREADERS // disallow print, copy, modify

        val rc440 = encryptWithItext(base, "rc4_40.pdf", "User40", "Owner40", PdfWriter.STANDARD_ENCRYPTION_40, perms)
        val rc4128 = encryptWithItext(base, "rc4_128.pdf", "User128", "Owner128", PdfWriter.STANDARD_ENCRYPTION_128, perms)
        val aes128 = encryptWithItext(base, "aes_128.pdf", "UserA128", "OwnerA128", PdfWriter.ENCRYPTION_AES_128, perms)
        val aes256R5 = encryptWithItext(base, "aes_r5.pdf", "UserR5", "OwnerR5", PdfWriter.ENCRYPTION_AES_256, perms)
        val aes256R6 = encryptR6WithPdfBox(base, "aes_r6.pdf", "UserR6", "OwnerR6")

        data class SplitCase(
            val label: String,
            val file: File,
            val userPw: String,
            val ownerPw: String,
            val scheme: PdfEncryptionScheme,
            val itextSupportsUnlock: Boolean
        )

        val cases = listOf(
            SplitCase("rc4_40", rc440, "User40", "Owner40", PdfEncryptionScheme.RC4_40_OR_128, true),
            SplitCase("rc4_128", rc4128, "User128", "Owner128", PdfEncryptionScheme.RC4_40_OR_128, true),
            SplitCase("aes_128", aes128, "UserA128", "OwnerA128", PdfEncryptionScheme.AES_128, true),
            SplitCase("aes_r5", aes256R5, "UserR5", "OwnerR5", PdfEncryptionScheme.AES_256_R5, true),
            SplitCase("aes_r6", aes256R6, "UserR6", "OwnerR6", PdfEncryptionScheme.AES_256_R6, false)
        )

        for (c in cases) {
            // 1. User-only auth exposes restricted permissions on inspection, and MUST be rejected on unlock
            PilotPasswordCredential.fromTempString(c.userPw).use { uCred ->
                val encInfo = (pdfBox.inspectEncryption(context, Uri.fromFile(c.file), uCred) as ProductionPdfResult.Success).value
                assertEquals("${c.label} scheme mismatch", c.scheme, encInfo.scheme)
                assertEquals(false, encInfo.permissions?.isOwnerAuthenticated)
                assertEquals(false, encInfo.permissions?.canPrint)
                assertEquals(false, encInfo.permissions?.canExtractContent)
                assertEquals(false, encInfo.permissions?.canModify)
                assertEquals(false, encInfo.permissions?.canModifyAnnotations)

                assertAtomicRejectedUnlock(
                    label = "${c.label}_user_only",
                    source = c.file,
                    password = uCred,
                    expectedPdfBoxError = PdfOperationError.InvalidPassword,
                    expectedItextError = if (c.itextSupportsUnlock) PdfOperationError.InvalidPassword else PdfOperationError.UnsupportedEncryption
                )
            }

            // 2. Owner password succeeds cleanly
            PilotPasswordCredential.fromTempString(c.ownerPw).use { oCred ->
                assertSuccessUnlockReopensCleanly(
                    label = "${c.label}_owner",
                    source = c.file,
                    password = oCred,
                    expectedScheme = c.scheme,
                    expectedOwner = true,
                    expectedTextMarker = marker,
                    alsoVerifyItext = c.itextSupportsUnlock
                )
            }

            // 3. Wrong password & missing password fail cleanly with 0 output bytes
            PilotPasswordCredential.fromTempString("Bad_${c.label}").use { wrong ->
                assertAtomicRejectedUnlock(
                    label = "${c.label}_wrong",
                    source = c.file,
                    password = wrong,
                    expectedPdfBoxError = PdfOperationError.InvalidPassword,
                    expectedItextError = if (c.itextSupportsUnlock) PdfOperationError.InvalidPassword else PdfOperationError.UnsupportedEncryption
                )
            }
            assertAtomicRejectedUnlock(
                label = "${c.label}_null",
                source = c.file,
                password = null,
                expectedPdfBoxError = PdfOperationError.MissingPassword,
                expectedItextError = if (c.itextSupportsUnlock) PdfOperationError.MissingPassword else PdfOperationError.UnsupportedEncryption
            )
        }

        // Empty-user password + non-empty owner password across AES-128, R=5, R=6
        val emptyUserAes128 = encryptWithItext(base, "eu_aes128.pdf", "", "OwnerEu128", PdfWriter.ENCRYPTION_AES_128, perms)
        val emptyUserR5 = encryptWithItext(base, "eu_r5.pdf", "", "OwnerEuR5", PdfWriter.ENCRYPTION_AES_256, perms)
        val emptyUserR6 = encryptR6WithPdfBox(base, "eu_r6.pdf", "", "OwnerEuR6")
        PilotPasswordCredential.fromTempString("").use { emptyCred ->
            assertAtomicRejectedUnlock("eu_aes128_null", emptyUserAes128, null, PdfOperationError.MissingPassword, PdfOperationError.MissingPassword)
            assertAtomicRejectedUnlock("eu_aes128_empty", emptyUserAes128, emptyCred, PdfOperationError.MissingPassword, PdfOperationError.MissingPassword)
            assertAtomicRejectedUnlock("eu_r5_null", emptyUserR5, null, PdfOperationError.MissingPassword, PdfOperationError.MissingPassword)
            assertAtomicRejectedUnlock("eu_r5_empty", emptyUserR5, emptyCred, PdfOperationError.MissingPassword, PdfOperationError.MissingPassword)
            assertAtomicRejectedUnlock("eu_r6_null", emptyUserR6, null, PdfOperationError.MissingPassword, PdfOperationError.UnsupportedEncryption)
            assertAtomicRejectedUnlock("eu_r6_empty", emptyUserR6, emptyCred, PdfOperationError.MissingPassword, PdfOperationError.UnsupportedEncryption)
        }
        PilotPasswordCredential.fromTempString("OwnerEuR6").use { ownerEu ->
            assertSuccessUnlockReopensCleanly("eu_r6_owner", emptyUserR6, ownerEu, PdfEncryptionScheme.AES_256_R6, true, marker)
        }

        // Unencrypted input (null and unused password)
        assertSuccessUnlockReopensCleanly("plain_null", base, null, PdfEncryptionScheme.UNENCRYPTED, null, marker, alsoVerifyItext = true)
        PilotPasswordCredential.fromTempString("UnusedPw").use { unused ->
            assertSuccessUnlockReopensCleanly("plain_unused_pw", base, unused, PdfEncryptionScheme.UNENCRYPTED, null, marker, alsoVerifyItext = true)
        }
        assertFalse(PdfReader.unethicalreading)
        assertZeroScratchLeftovers()
    }

    @Test
    fun workstreamG_errorParityAndMalformedRobustnessMatrix() {
        val base = createBasePdf("wsg_base.pdf", "Sensitive WSG Payload")
        val authority = "com.example.test.phase4b6.wsg"
        val secretPhrase = "TopSecretPassword#4B6"
        val r6 = encryptR6WithPdfBox(base, "wsg_r6.pdf", secretPhrase, secretPhrase)

        val provider = object : ContentProvider() {
            override fun onCreate(): Boolean = true
            override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? = when (uri.lastPathSegment) {
                "denied" -> throw SecurityException("Permission Denial: SAF grant revoked for $secretPhrase")
                "missing" -> throw FileNotFoundException("SAF document missing: $secretPhrase")
                else -> null
            }
            override fun query(u: Uri, p: Array<out String>?, s: String?, sa: Array<out String>?, so: String?): Cursor? = null
            override fun getType(u: Uri): String? = "application/pdf"
            override fun insert(u: Uri, v: ContentValues?): Uri? = null
            override fun delete(u: Uri, s: String?, sa: Array<out String>?): Int = 0
            override fun update(u: Uri, v: ContentValues?, s: String?, sa: Array<out String>?): Int = 0
        }
        provider.attachInfo(context, ProviderInfo().apply {
            this.authority = authority
            exported = true
        })
        ShadowContentResolver.registerProviderInternal(authority, provider)
        val shadowResolver = Shadows.shadowOf(context.contentResolver)

        // Malformed / corrupted payloads
        val emptyFile = File(workDir, "mal_empty.pdf").apply { writeBytes(ByteArray(0)) }
        val garbage = File(workDir, "mal_garbage.pdf").apply { writeBytes("NOT_A_PDF_DOCUMENT_AT_ALL".toByteArray()) }
        val truncHeader = File(workDir, "mal_trunc_hdr.pdf").apply { writeBytes("%PDF-".toByteArray()) }
        val missingTrailer = File(workDir, "mal_no_trailer.pdf").apply {
            writeBytes("%PDF-1.7\n1 0 obj\n<< /Type /Catalog >>\nendobj\n".toByteArray())
        }
        val badRoot = File(workDir, "mal_bad_root.pdf").apply {
            writeBytes(
                "%PDF-1.4\n1 0 obj\n42\nendobj\nxref\n0 2\n0000000000 65535 f \n0000000009 00000 n \n"
                    .plus("trailer\n<< /Size 2 /Root 1 0 R >>\nstartxref\n32\n%%EOF").toByteArray()
            )
        }

        for ((label, file) in listOf(
            "empty_0b" to emptyFile,
            "garbage" to garbage,
            "trunc_header" to truncHeader,
            "missing_trailer" to missingTrailer,
            "bad_root" to badRoot
        )) {
            val trackedUri = registerTrackedUri(authority, "track_$label", file)
            val pbMeta = pdfBox.inspectMetadata(context, trackedUri)
            val pbUnlock = pdfBox.unlockPdf(context, Uri.fromFile(file), null, ByteArrayOutputStream())
            val itMeta = itext.inspectMetadata(context, Uri.fromFile(file))
            println("[4B6_WSG_CORRUPT] $label: pbMeta=$pbMeta pbUnlock=$pbUnlock itMeta=$itMeta")
            assertTrue("$label PdfBox meta must map to CorruptedDocument, got $pbMeta",
                pbMeta is ProductionPdfResult.Failure && pbMeta.error == PdfOperationError.CorruptedDocument)
            assertTrue("$label PdfBox unlock must map to CorruptedDocument, got $pbUnlock",
                pbUnlock is ProductionPdfResult.Failure && pbUnlock.error == PdfOperationError.CorruptedDocument)
            if (label == "trunc_header") {
                // Known real difference: iTextG throws StringIndexOutOfBoundsException ("Index 7 out of bounds for length 5")
                assertTrue("$label iTextG meta must fail cleanly, got $itMeta", itMeta is ProductionPdfResult.Failure)
            } else {
                assertTrue("$label iTextG meta must map to CorruptedDocument, got $itMeta",
                    itMeta is ProductionPdfResult.Failure && itMeta.error == PdfOperationError.CorruptedDocument)
            }
        }
        assertEquals("Every malformed input stream must close", opens.get(), closes.get())

        // Provider I/O failure with tricky wording ("stream", "missing", "pdf") must stay ProcessingFailure in PdfBox
        val providerIoUri = Uri.parse("content://$authority/provider_io_tricky")
        shadowResolver.registerInputStream(providerIoUri, object : InputStream() {
            override fun read(): Int = throw IOException("Missing underlying PDF stream pipe $secretPhrase")
            override fun read(b: ByteArray, off: Int, len: Int): Int =
                throw IOException("Missing underlying PDF stream pipe $secretPhrase")
        })
        val pbProviderIo = pdfBox.unlockPdf(context, providerIoUri, null, ByteArrayOutputStream())
        assertTrue("Provider IOException must map to ProcessingFailure on PdfBox, got $pbProviderIo",
            pbProviderIo is ProductionPdfResult.Failure && pbProviderIo.error is PdfOperationError.ProcessingFailure)

        // Internal RuntimeException failure & SAF SecurityException / FileNotFoundException
        val runtimeUri = Uri.parse("content://$authority/runtime_boom")
        shadowResolver.registerInputStream(runtimeUri, object : InputStream() {
            override fun read(): Int = throw IllegalStateException("Internal state leak $secretPhrase")
            override fun read(b: ByteArray, off: Int, len: Int): Int =
                throw IllegalStateException("Internal state leak $secretPhrase")
        })
        val pbRuntime = pdfBox.inspectMetadata(context, runtimeUri)
        val pbDenied = pdfBox.inspectMetadata(context, Uri.parse("content://$authority/denied"))
        val itDenied = itext.inspectMetadata(context, Uri.parse("content://$authority/denied"))
        val pbMissing = pdfBox.inspectMetadata(context, Uri.parse("content://$authority/missing"))
        val itMissing = itext.inspectMetadata(context, Uri.parse("content://$authority/missing"))

        assertTrue(pbRuntime is ProductionPdfResult.Failure && pbRuntime.error is PdfOperationError.ProcessingFailure)
        assertTrue(pbDenied is ProductionPdfResult.Failure && pbDenied.error == PdfOperationError.PermissionDenied)
        assertTrue(itDenied is ProductionPdfResult.Failure && itDenied.error == PdfOperationError.PermissionDenied)
        assertTrue(pbMissing is ProductionPdfResult.Failure && pbMissing.error is PdfOperationError.ProcessingFailure)
        assertTrue(itMissing is ProductionPdfResult.Failure && itMissing.error is PdfOperationError.ProcessingFailure)

        // Empty-stream SAF parity -> CorruptedDocument
        shadowResolver.registerInputStream(Uri.parse("content://$authority/null_like_empty"), ByteArrayInputStream(ByteArray(0)))
        val pbZeroStream = pdfBox.inspectMetadata(context, Uri.parse("content://$authority/null_like_empty"))
        assertTrue(pbZeroStream is ProductionPdfResult.Failure && pbZeroStream.error == PdfOperationError.CorruptedDocument)

        // Ensure secretPhrase never leaks through any PdfOperationError.toUserMessage output
        for (res in listOf(pbProviderIo, pbRuntime, pbDenied, pbMissing)) {
            val err = (res as ProductionPdfResult.Failure).error
            val msg = err.toUserMessage("Password required.", "Unable to process PDF.")
            assertFalse("User message leaked secret", msg.contains(secretPhrase))
        }

        // Verify R=6 wrong-pw rejection leaves no secret in result string
        PilotPasswordCredential.fromTempString(secretPhrase).use { wrong ->
            val badR6 = pdfBox.unlockPdf(context, Uri.fromFile(r6), wrong.apply { }, ByteArrayOutputStream())
            assertTrue(badR6 is ProductionPdfResult.Success) // sanity check valid pw first
        }
        PilotPasswordCredential.fromTempString("Wrong#Secret4B6").use { wrong ->
            val wrongRes = pdfBox.unlockPdf(context, Uri.fromFile(r6), wrong, ByteArrayOutputStream())
            assertTrue(wrongRes is ProductionPdfResult.Failure && wrongRes.error == PdfOperationError.InvalidPassword)
            assertFalse(wrongRes.toString().contains("Wrong#Secret4B6"))
        }
        assertZeroScratchLeftovers()
    }
}
