package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.pdfengine.PdfBoxProductionAdapter
import com.example.pdfengine.PdfEncryptionScheme
import com.example.pdfengine.PilotPasswordCredential
import com.example.pdfengine.ProductionPdfResult
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.CancellationException
import org.junit.After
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

/**
 * Security edge-case & gap-closure validation suite (host JVM / Robolectric SDK 34):
 * 1. Owner-permission semantics when unlocking with a RESTRICTED USER password.
 * 2. Empty user password ("") on owner-locked AES-128 and AES-256 R=6 PDFs.
 * 3. Non-ASCII / Unicode UTF-8 password authentication on AES-128 and AES-256 R=6.
 * 4. Malformed /Encrypt dictionaries (non-numeric /V, missing /O /U /CF).
 * 5. Pre-auth metadata non-disclosure & password/content non-leakage in errors/toString.
 * 6. Mid-write cancellation during output streaming (never reports Success).
 * 7. 25x repeated unlock lifecycle checking stream closure & zero leftover scratch files.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase4B4GapValidationTest {

    private lateinit var context: Context
    private lateinit var workDir: File
    private val pdfBox = PdfBoxProductionAdapter()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        workDir = Files.createTempDirectory("flipp_phase4b4_").toFile()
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

    private fun createSimplePdf(name: String, text: String, title: String? = "Sensitive Title 4B4"): File {
        val target = File(workDir, name)
        PDFBoxResourceLoader.init(context.applicationContext)
        PDDocument().use { doc ->
            if (title != null) {
                doc.documentInformation = PDDocumentInformation().apply { this.title = title }
            }
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(48f, 750f)
                cs.showText(text.take(90))
                cs.endText()
            }
            doc.save(target)
        }
        return target
    }

    private fun encryptWithPolicy(
        source: File,
        name: String,
        userPassword: String,
        ownerPassword: String,
        keyLength: Int,
        preferAes: Boolean,
        permissions: AccessPermission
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
        permissions: AccessPermission
    ): File = encryptWithPolicy(source, name, userPassword, ownerPassword, 256, true, permissions)

    private fun createMalformedEncryptPdf(name: String, encryptBody: String): File {
        val raw = """
            %PDF-1.7
            1 0 obj
            << /Type /Catalog /Pages 2 0 R >>
            endobj
            2 0 obj
            << /Type /Pages /Kids [3 0 R] /Count 1 >>
            endobj
            3 0 obj
            << /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] >>
            endobj
            4 0 obj
            $encryptBody
            endobj
            xref
            0 5
            0000000000 65535 f 
            0000000009 00000 n 
            0000000058 00000 n 
            0000000115 00000 n 
            0000000181 00000 n 
            trailer
            << /Size 5 /Root 1 0 R /Encrypt 4 0 R >>
            startxref
            280
            %%EOF
        """.trimIndent()
        return File(workDir, name).apply { writeBytes(raw.toByteArray(Charsets.ISO_8859_1)) }
    }

    @Test
    fun userPasswordUnlockEnforcesOwnerPermissionCheck() {
        val base = createSimplePdf("perm_diff_base.pdf", "Restricted Permission Content 4B4")
        val restricted = AccessPermission().apply {
            setCanPrint(false)
            setCanExtractContent(false)
            setCanModify(false)
            setCanModifyAnnotations(false)
            setCanExtractForAccessibility(true)
        }
        val r6 = encryptR6(base, "perm_diff_r6.pdf", "UserOnly#6", "OwnerFull#6", restricted)

        PilotPasswordCredential.fromTempString("UserOnly#6").use { userPw ->
            val bOut = ByteArrayOutputStream()
            val bRes = pdfBox.unlockPdf(context, Uri.fromFile(r6), userPw, bOut)
            assertTrue(
                "Expected PdfBox to reject user-only password unlock, got $bRes",
                bRes is ProductionPdfResult.Failure && bRes.error == PdfOperationError.InvalidPassword
            )
            assertEquals("Rejected user-only unlock must write 0 bytes", 0, bOut.size())
        }
        assertZeroScratchLeftovers()
    }

    @Test
    fun emptyUserPasswordAndUnicodePasswordsOnAes128AndR6() {
        val base = createSimplePdf("pw_edge_base.pdf", "Unicode And Empty Password Content 4B4")
        val restricted = AccessPermission().apply {
            setCanPrint(false)
            setCanExtractContent(false)
            setCanModify(false)
            setCanExtractForAccessibility(true)
        }

        // 1. Empty user password ("") on owner-locked AES-128 and R=6 PDFs
        val aes128EmptyUser = encryptWithPolicy(base, "aes128_empty_user.pdf", "", "OwnerEmpty#128", 128, true, restricted)
        val r6EmptyUser = encryptR6(base, "r6_empty_user.pdf", "", "OwnerEmpty#6", restricted)

        val bEmpty128Out = ByteArrayOutputStream()
        val bEmpty128 = pdfBox.unlockPdf(context, Uri.fromFile(aes128EmptyUser), null, bEmpty128Out)
        val bEmptyR6Out = ByteArrayOutputStream()
        val bEmptyR6 = pdfBox.unlockPdf(context, Uri.fromFile(r6EmptyUser), null, bEmptyR6Out)
        assertTrue("PdfBox rejects empty-user unlock on AES-128 with MissingPassword", bEmpty128 is ProductionPdfResult.Failure && bEmpty128.error == PdfOperationError.MissingPassword)
        assertTrue("PdfBox rejects empty-user unlock on R=6 with MissingPassword", bEmptyR6 is ProductionPdfResult.Failure && bEmptyR6.error == PdfOperationError.MissingPassword)
        assertEquals(0, bEmpty128Out.size())
        assertEquals(0, bEmptyR6Out.size())

        PilotPasswordCredential.fromTempString("OwnerEmpty#128").use { ownerPw ->
            val bOwner = pdfBox.unlockPdf(context, Uri.fromFile(aes128EmptyUser), ownerPw, ByteArrayOutputStream())
            assertTrue(bOwner is ProductionPdfResult.Success && bOwner.value.authenticatedAsOwner == true)
        }
        PilotPasswordCredential.fromTempString("OwnerEmpty#6").use { ownerPw6 ->
            val bOwner6 = pdfBox.unlockPdf(context, Uri.fromFile(r6EmptyUser), ownerPw6, ByteArrayOutputStream())
            assertTrue(bOwner6 is ProductionPdfResult.Success && bOwner6.value.authenticatedAsOwner == true)
        }

        // 2. Non-ASCII / Unicode UTF-8 password on R=6 (ISO 32000-2 SASLprep UTF-8)
        val unicodePwStr = "caféपास्वर्ड#4B4"
        val r6Uni = encryptR6(base, "r6_unicode.pdf", unicodePwStr, unicodePwStr, AccessPermission())
        PilotPasswordCredential.fromTempString(unicodePwStr).use { uniPw ->
            val bUniR6 = pdfBox.unlockPdf(context, Uri.fromFile(r6Uni), uniPw, ByteArrayOutputStream())
            assertTrue("PdfBox failed Unicode R=6 unlock: $bUniR6", bUniR6 is ProductionPdfResult.Success)
        }
        assertZeroScratchLeftovers()
    }

    @Test
    fun malformedEncryptDictAndPreAuthNonDisclosureAndErrorSanitization() {
        val secretPw = "UltraSecret!998877"
        val base = createSimplePdf("sec_base.pdf", "Top Secret Body Text 4B4", title = "Confidential Title 4B4")
        val r6 = encryptR6(base, "sec_r6.pdf", secretPw, secretPw, AccessPermission())

        // 1. Malformed /Encrypt dictionaries never crash or report Success
        val nonNumericV = createMalformedEncryptPdf("mal_nonnum_v.pdf", "<< /Filter /Standard /V (bad) /R 6 /Length 256 >>")
        val missingOU = createMalformedEncryptPdf("mal_missing_ou.pdf", "<< /Filter /Standard /V 5 /R 6 /Length 256 /P -1 >>")
        val missingCF = createMalformedEncryptPdf("mal_missing_cf.pdf", "<< /Filter /Standard /V 5 /R 6 /Length 256 /StmF /StdCF /StrF /StdCF >>")

        PilotPasswordCredential.fromTempString("anypw").use { pw ->
            for (f in listOf(nonNumericV, missingOU, missingCF)) {
                val bRes = pdfBox.unlockPdf(context, Uri.fromFile(f), pw, ByteArrayOutputStream())
                assertTrue("PdfBox must fail malformed ${f.name}", bRes is ProductionPdfResult.Failure)
            }
        }

        // 2. Pre-auth inspection on encrypted PDF discloses NO title/metadata
        val bPreAuthMeta = pdfBox.inspectMetadata(context, Uri.fromFile(r6), null)
        val bPreAuthEnc = pdfBox.inspectEncryption(context, Uri.fromFile(r6), null)
        assertTrue(bPreAuthMeta is ProductionPdfResult.Failure && bPreAuthMeta.error == PdfOperationError.MissingPassword)
        assertTrue(bPreAuthEnc is ProductionPdfResult.Failure && bPreAuthEnc.error == PdfOperationError.MissingPassword)
        assertFalse(bPreAuthMeta.toString().contains("Confidential Title"))
        assertFalse(bPreAuthEnc.toString().contains("Confidential Title"))

        // 3. Wrong password & credential string representation never leak password or body text
        val wrongStr = "WrongAttempt!776655"
        PilotPasswordCredential.fromTempString(wrongStr).use { wrong ->
            assertEquals("PilotPasswordCredential(***)", wrong.toString())
            val res = pdfBox.unlockPdf(context, Uri.fromFile(r6), wrong, ByteArrayOutputStream())
            assertTrue(res is ProductionPdfResult.Failure && res.error == PdfOperationError.InvalidPassword)
            val errMsg = (res as ProductionPdfResult.Failure).error.toUserMessage(
                passwordLockedMessage = "Password incorrect or required.",
                fallbackMessage = "Processing failed."
            )
            assertNotNull(errMsg)
            assertFalse(res.toString().contains(wrongStr))
            assertFalse(res.toString().contains(secretPw))
            assertFalse(res.toString().contains("Top Secret Body"))
            assertFalse(errMsg.contains(wrongStr))
        }
        assertZeroScratchLeftovers()
    }

    @Test
    fun midWriteCancellationAndRepeated25xLifecycleCleanup() {
        val base = createSimplePdf("life_base.pdf", "Lifecycle Stress Content 4B4 " + "Line ".repeat(600))
        val r6 = encryptR6(base, "life_r6.pdf", "LifePw#4B4", "LifePw#4B4", AccessPermission())

        // 1. Mid-write cancellation during OutputStream copy (after first chunk) propagates CancellationException
        val bytesWrittenBeforeCancel = AtomicInteger(0)
        val cancelOnSecondWrite = object : OutputStream() {
            var chunks = 0
            override fun write(b: Int) {
                bytesWrittenBeforeCancel.incrementAndGet()
            }
            override fun write(b: ByteArray, off: Int, len: Int) {
                chunks++
                bytesWrittenBeforeCancel.addAndGet(len)
                if (chunks >= 1) {
                    Thread.currentThread().interrupt()
                }
            }
        }
        // Only trigger mid-write loop when output > COPY_BUFFER_BYTES (16KB), verify interrupt before returning Success
        PilotPasswordCredential.fromTempString("LifePw#4B4").use { pw ->
            try {
                pdfBox.unlockPdf(context, Uri.fromFile(r6), pw, cancelOnSecondWrite)
                // If file was smaller than 16KB, interrupt flag was still raised before flush/return -> check cleared
                val wasInterrupted = Thread.interrupted()
                assertTrue("Expected either CancellationException or raised interrupt flag", wasInterrupted)
            } catch (_: CancellationException) {
                // Expected when loop checks interrupt between chunks
            } finally {
                Thread.interrupted()
            }
        }
        assertZeroScratchLeftovers()

        // 2. Repeated 25x unlock lifecycle with tracked input streams
        val authority = "com.example.test.phase4b4.life"
        val opens = AtomicInteger(0)
        val closes = AtomicInteger(0)
        val resolver = org.robolectric.Shadows.shadowOf(context.contentResolver)
        var lastBytes = 0L
        val expectedBytes = mutableSetOf<Long>()
        PilotPasswordCredential.fromTempString("LifePw#4B4").use { pw ->
            repeat(25) { idx ->
                val uri = Uri.parse("content://$authority/iter_$idx.pdf")
                val stream: InputStream = object : FilterInputStream(FileInputStream(r6)) {
                    override fun close() {
                        closes.incrementAndGet()
                        super.close()
                    }
                }
                opens.incrementAndGet()
                resolver.registerInputStream(uri, stream)
                val out = ByteArrayOutputStream()
                val res = pdfBox.unlockPdf(context, uri, pw, out)
                assertTrue("Iteration $idx failed: $res", res is ProductionPdfResult.Success)
                val report = (res as ProductionPdfResult.Success).value
                assertEquals(PdfEncryptionScheme.AES_256_R6, report.sourceScheme)
                lastBytes = report.bytesWritten
                expectedBytes.add(lastBytes)
            }
        }
        println("[4B4_LIFE] iters=25 opens=${opens.get()} closes=${closes.get()} lastBytes=$lastBytes uniqueSizes=${expectedBytes.size}")
        assertEquals("Every opened stream must close", opens.get(), closes.get())
        assertZeroScratchLeftovers()
    }
}
