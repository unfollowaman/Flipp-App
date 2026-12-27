package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.pdfengine.PdfBoxDocumentEngine
import com.example.pdfengine.PdfPasswordException
import com.example.pdfengine.PdfUnsupportedEncryptionException
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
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
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase4APreparationTest {

    private lateinit var context: Context
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PdfBoxDocumentEngine.ensureInitialized(context)
        tempDir = Files.createTempDirectory("flipp_phase4a_").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    private fun createSimplePdf(name: String, text: String): File {
        val file = File(tempDir, name)
        PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(50f, 750f)
                cs.showText(text)
                cs.endText()
            }
            doc.save(file)
        }
        return file
    }

    private fun createEncryptedPdf(name: String, text: String, password: String): File {
        val file = File(tempDir, name)
        PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(50f, 750f)
                cs.showText(text)
                cs.endText()
            }
            val ap = AccessPermission().apply {
                setCanPrint(true)
                setCanExtractContent(true)
            }
            val policy = StandardProtectionPolicy(password, password, ap).apply {
                encryptionKeyLength = 256
            }
            doc.protect(policy)
            doc.save(file)
        }
        return file
    }

    @Test
    fun errorMapper_mapsInvalidAndMissingPasswordsDistinguishably() {
        PDFBoxResourceLoader.init(context)
        val encrypted = createEncryptedPdf("err_locked.pdf", "locked", "Secret#1")
        val realInvalidPasswordEx = runCatching {
            PDDocument.load(encrypted).close()
        }.exceptionOrNull()!!
        assertTrue(realInvalidPasswordEx is InvalidPasswordException)

        val missing = PdfErrorMapper.fromThrowable(
            throwable = realInvalidPasswordEx,
            passwordWasProvided = false
        )
        assertEquals(PdfOperationError.MissingPassword, missing)

        val invalid = PdfErrorMapper.fromThrowable(
            throwable = PdfPasswordException("Bad user password"),
            passwordWasProvided = true
        )
        assertEquals(PdfOperationError.InvalidPassword, invalid)

        val wrappedInvalid = PdfErrorMapper.fromThrowable(
            throwable = RuntimeException("Open failed", PdfPasswordException("Wrong")),
            passwordWasProvided = true
        )
        assertEquals(PdfOperationError.InvalidPassword, wrappedInvalid)
    }

    @Test
    fun errorMapper_mapsUnsupportedEncryptionWithoutConfusingWithCorruption() {
        val r7Error = PdfErrorMapper.fromThrowable(
            throwable = PdfUnsupportedEncryptionException("Unsupported encryption R = 7"),
            passwordWasProvided = true
        )
        assertEquals(PdfOperationError.UnsupportedEncryption, r7Error)

        val wrappedUnsupported = PdfErrorMapper.fromThrowable(
            throwable = IllegalStateException(
                "Decrypt failed",
                IOException("Unknown encryption algorithm while creating security handler")
            ),
            passwordWasProvided = false
        )
        assertEquals(PdfOperationError.UnsupportedEncryption, wrappedUnsupported)

        val msg = r7Error.toUserMessage(
            passwordLockedMessage = "Locked",
            fallbackMessage = "Fallback"
        )
        assertTrue(msg.contains("newer encryption", ignoreCase = true))
        assertFalse(msg.contains("Unknown encryption type R = 6"))
    }

    @Test
    fun errorMapper_mapsCorruptedDocumentsAndPermissionDenied() {
        assertEquals(
            PdfOperationError.CorruptedDocument,
            PdfErrorMapper.fromThrowable(IOException("Error: Header doesn't contain versioninfo"))
        )
        assertEquals(
            PdfOperationError.CorruptedDocument,
            PdfErrorMapper.fromThrowable(IOException("Missing root object specification in trailer"))
        )
        assertEquals(
            PdfOperationError.CorruptedDocument,
            PdfErrorMapper.fromThrowable(EOFException("Unexpected EOF"))
        )

        val uriDenied = PdfErrorMapper.fromThrowable(
            SecurityException("Permission Denial: reading content://com.example/doc.pdf")
        )
        assertEquals(PdfOperationError.PermissionDenied, uriDenied)

        val rendererLocked = PdfErrorMapper.fromThrowable(
            SecurityException("password required or incorrect password"),
            passwordWasProvided = false
        )
        assertEquals(PdfOperationError.MissingPassword, rendererLocked)
    }

    @Test
    fun errorMapper_mapsUnexpectedErrorsAndNeverLeaksSensitiveDetailsToUserMessage() {
        val secretDetail = "/data/user/0/secret_tax_return_pw123.pdf"
        val err = PdfErrorMapper.fromThrowable(IOException("Failed reading $secretDetail"))
        assertTrue(err is PdfOperationError.ProcessingFailure)
        assertNotNull((err as PdfOperationError.ProcessingFailure).cause)

        val userMessage = err.toUserMessage(
            passwordLockedMessage = "Unlock first",
            fallbackMessage = "Could not process this PDF."
        )
        assertEquals("Could not process this PDF.", userMessage)
        assertFalse(userMessage.contains(secretDetail))
    }

    @Test
    fun errorMapper_alwaysRethrowsCancellationExceptions() {
        try {
            PdfErrorMapper.fromThrowable(CancellationException("User cancelled"))
            fail("Direct CancellationException must be rethrown")
        } catch (_: CancellationException) {
            // Expected
        }

        try {
            PdfErrorMapper.fromThrowable(
                RuntimeException("Wrapped cancellation", CancellationException("Cancelled"))
            )
            fail("Wrapped CancellationException must be rethrown")
        } catch (_: CancellationException) {
            // Expected
        }
    }

    @Test
    fun unlockClassifier_distinguishesUnsupportedEncryptionAndPermissionDenied() {
        val unsupported = classifyUnlockFailure(
            throwable = PdfUnsupportedEncryptionException("Unsupported public-key encryption"),
            passwordWasBlank = false
        )
        assertFalse(unsupported.isPasswordError)
        assertTrue(unsupported.message.contains("encryption", ignoreCase = true))

        val denied = classifyUnlockFailure(
            throwable = SecurityException("Permission Denial: URI grant revoked"),
            passwordWasBlank = true
        )
        assertFalse(denied.isPasswordError)
        assertTrue(denied.message.contains("denied", ignoreCase = true))
    }

    @Test
    fun concurrentPdfOperations_remainSafeAndRejectEncryptedPdfs() {
        runBlocking {
        val plainFiles = (1..4).map { idx ->
            createSimplePdf("plain_$idx.pdf", "PHASE4A_CONCURRENT_MARKER_$idx")
        }
        val encrypted = createEncryptedPdf("enc.pdf", "SECRET_PAYLOAD", "SecretPass99")

        val jobs = (0 until 8).map { worker ->
            async(Dispatchers.Default) {
                when (worker % 4) {
                    0 -> {
                        val file = plainFiles[worker % plainFiles.size]
                        val text = PdfUtils.extractTextFromPdf(context, Uri.fromFile(file)) { _, _ -> }
                        assertTrue(text.contains("PHASE4A_CONCURRENT_MARKER_"))
                    }
                    1 -> {
                        val out = ByteArrayOutputStream()
                        PdfUtils.mergePdfs(context, plainFiles.map(Uri::fromFile), out) { _, _ -> }
                        assertTrue(out.size() > 0)
                        val count = PDDocument.load(out.toByteArray()).use { it.numberOfPages }
                        assertEquals(4, count)
                    }
                    2 -> {
                        val out = ByteArrayOutputStream()
                        PdfUtils.protectPdf(context, Uri.fromFile(plainFiles[0]), "WorkerPw$worker", out)
                        assertTrue(out.size() > 0)
                        try {
                            PDDocument.load(out.toByteArray()).close()
                            fail("Expected encrypted PDF to reject opening without password")
                        } catch (e: Exception) {
                            assertEquals(PdfOperationError.MissingPassword, PdfErrorMapper.fromThrowable(e, false))
                        }
                    }
                    else -> {
                        val unlockOut = ByteArrayOutputStream()
                        PdfUtils.unlockPdf(context, Uri.fromFile(encrypted), "SecretPass99", unlockOut)
                        val unlockedText = PDDocument.load(unlockOut.toByteArray()).use { doc ->
                            PDFTextStripper().getText(doc)
                        }
                        assertTrue(unlockedText.contains("SECRET_PAYLOAD"))

                        // Attempting without password must fail with MissingPassword
                        try {
                            PdfUtils.compressPdf(context, Uri.fromFile(encrypted), "RECOMMENDED", ByteArrayOutputStream())
                            fail("Expected encrypted PDF rejection")
                        } catch (e: Exception) {
                            assertEquals(PdfOperationError.MissingPassword, PdfErrorMapper.fromThrowable(e, false))
                        }
                    }
                }
            }
        }
            jobs.awaitAll()
        }
    }
}
