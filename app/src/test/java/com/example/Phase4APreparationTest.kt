package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.itextpdf.text.Document
import com.itextpdf.text.Paragraph
import com.itextpdf.text.exceptions.BadPasswordException
import com.itextpdf.text.exceptions.IllegalPdfSyntaxException
import com.itextpdf.text.exceptions.InvalidPdfException
import com.itextpdf.text.exceptions.UnsupportedPdfException
import com.itextpdf.text.pdf.PdfReader
import com.itextpdf.text.pdf.PdfWriter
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
import java.io.FileOutputStream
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
        tempDir = Files.createTempDirectory("flipp_phase4a_").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    private fun createSimplePdf(name: String, text: String): File {
        val file = File(tempDir, name)
        FileOutputStream(file).use { out ->
            val doc = Document()
            PdfWriter.getInstance(doc, out)
            doc.open()
            doc.add(Paragraph(text))
            doc.close()
        }
        return file
    }

    private fun createEncryptedPdf(name: String, text: String, password: String): File {
        val file = File(tempDir, name)
        FileOutputStream(file).use { out ->
            val doc = Document()
            val writer = PdfWriter.getInstance(doc, out)
            writer.setEncryption(
                password.toByteArray(),
                password.toByteArray(),
                PdfWriter.ALLOW_PRINTING or PdfWriter.ALLOW_COPY,
                PdfWriter.ENCRYPTION_AES_256
            )
            doc.open()
            doc.add(Paragraph(text))
            doc.close()
        }
        return file
    }

    @Test
    fun errorMapper_mapsInvalidAndMissingPasswordsDistinguishably() {
        val missing = PdfErrorMapper.fromThrowable(
            throwable = BadPasswordException("Bad user password"),
            passwordWasProvided = false
        )
        assertEquals(PdfOperationError.MissingPassword, missing)

        val invalid = PdfErrorMapper.fromThrowable(
            throwable = BadPasswordException("Bad user password"),
            passwordWasProvided = true
        )
        assertEquals(PdfOperationError.InvalidPassword, invalid)

        val wrappedInvalid = PdfErrorMapper.fromThrowable(
            throwable = RuntimeException("Open failed", BadPasswordException("Wrong")),
            passwordWasProvided = true
        )
        assertEquals(PdfOperationError.InvalidPassword, wrappedInvalid)
    }

    @Test
    fun errorMapper_mapsUnsupportedEncryptionWithoutConfusingWithCorruption() {
        val r6Error = PdfErrorMapper.fromThrowable(
            throwable = InvalidPdfException("Unknown encryption type R = 6"),
            passwordWasProvided = true
        )
        assertEquals(PdfOperationError.UnsupportedEncryption, r6Error)

        val wrappedUnsupported = PdfErrorMapper.fromThrowable(
            throwable = IllegalStateException(
                "Decrypt failed",
                UnsupportedPdfException("Unsupported encryption algorithm")
            ),
            passwordWasProvided = false
        )
        assertEquals(PdfOperationError.UnsupportedEncryption, wrappedUnsupported)

        val msg = r6Error.toUserMessage(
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
            PdfErrorMapper.fromThrowable(InvalidPdfException("PDF header signature not found."))
        )
        assertEquals(
            PdfOperationError.CorruptedDocument,
            PdfErrorMapper.fromThrowable(IllegalPdfSyntaxException("Malformed xref"))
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
            throwable = InvalidPdfException("Unknown encryption type R = 6"),
            passwordWasBlank = false
        )
        assertFalse(unsupported.isPasswordError)
        assertTrue(unsupported.message.contains("R=6", ignoreCase = true))

        val denied = classifyUnlockFailure(
            throwable = SecurityException("Permission Denial: URI grant revoked"),
            passwordWasBlank = true
        )
        assertFalse(denied.isPasswordError)
        assertTrue(denied.message.contains("denied", ignoreCase = true))
    }

    @Test
    fun concurrentPdfOperations_remainSafeAndRejectEncryptedPdfsWithoutGlobalMutation() = runBlocking {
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
                        val count = PdfReader(out.toByteArray()).use { it.numberOfPages }
                        assertEquals(4, count)
                    }
                    2 -> {
                        val out = ByteArrayOutputStream()
                        PdfUtils.protectPdf(context, Uri.fromFile(plainFiles[0]), "WorkerPw$worker", out)
                        assertTrue(out.size() > 0)
                        try {
                            PdfReader(out.toByteArray()).close()
                            fail("Expected encrypted PDF to reject opening without password")
                        } catch (e: Exception) {
                            assertEquals(PdfOperationError.MissingPassword, PdfErrorMapper.fromThrowable(e, false))
                        }
                    }
                    else -> {
                        val unlockOut = ByteArrayOutputStream()
                        PdfUtils.unlockPdf(context, Uri.fromFile(encrypted), "SecretPass99", unlockOut)
                        val unlockedText = PdfReader(unlockOut.toByteArray()).let { r ->
                            try {
                                com.itextpdf.text.pdf.parser.PdfTextExtractor.getTextFromPage(r, 1)
                            } finally {
                                r.close()
                            }
                        }
                        assertTrue(unlockedText.contains("SECRET_PAYLOAD"))

                        // Attempting without password must fail with MissingPassword and never mutate global flag
                        try {
                            PdfUtils.compressPdf(context, Uri.fromFile(encrypted), "RECOMMENDED", ByteArrayOutputStream())
                            fail("Expected encrypted PDF rejection")
                        } catch (e: Exception) {
                            assertEquals(PdfOperationError.MissingPassword, PdfErrorMapper.fromThrowable(e, false))
                        }
                        assertFalse(PdfReader.unethicalreading)
                    }
                }
            }
        }
        jobs.awaitAll()
        assertFalse("PdfReader.unethicalreading must remain false", PdfReader.unethicalreading)
    }

    private inline fun <R> PdfReader.use(block: (PdfReader) -> R): R = try {
        block(this)
    } finally {
        close()
    }
}
