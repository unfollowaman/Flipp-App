package com.example

import com.itextpdf.text.exceptions.BadPasswordException
import com.itextpdf.text.exceptions.IllegalPdfSyntaxException
import com.itextpdf.text.exceptions.InvalidPdfException
import com.itextpdf.text.exceptions.UnsupportedPdfException
import kotlinx.coroutines.CancellationException
import java.io.EOFException

/**
 * Translates backend-specific PDF exceptions (currently iTextG 5.5.10 + Android PdfRenderer)
 * into backend-independent [PdfOperationError] values.
 *
 * Future engine adapters (PdfBox-Android, QPDF) can add their own translators while keeping
 * presentation screens completely unchanged.
 */
object PdfErrorMapper {

    /**
     * Maps [throwable] (and its cause chain) into a [PdfOperationError].
     *
     * Coroutine [CancellationException] is always rethrown so structured concurrency is preserved.
     *
     * @param throwable The caught exception from a PDF operation or file descriptor open.
     * @param passwordWasProvided Whether the user explicitly supplied a non-blank password for this attempt.
     */
    fun fromThrowable(
        throwable: Throwable,
        passwordWasProvided: Boolean = false
    ): PdfOperationError {
        if (throwable is CancellationException) throw throwable

        val chain = generateSequence(throwable) { it.cause }.toList()
        if (chain.any { it is CancellationException }) {
            throw chain.first { it is CancellationException }
        }

        // Check unsupported encryption before generic password/corrupt PDF checks, because
        // iTextG 5.5.10 throws InvalidPdfException/UnsupportedPdfException("Unknown encryption type R = 6").
        if (chain.any(::isUnsupportedEncryptionException)) {
            return PdfOperationError.UnsupportedEncryption
        }

        if (chain.any { it is BadPasswordException }) {
            return if (passwordWasProvided) {
                PdfOperationError.InvalidPassword
            } else {
                PdfOperationError.MissingPassword
            }
        }

        val securityException = chain.filterIsInstance<SecurityException>().firstOrNull()
        if (securityException != null) {
            return if (isUriOrStoragePermissionDenial(securityException.message)) {
                PdfOperationError.PermissionDenied
            } else if (passwordWasProvided) {
                PdfOperationError.InvalidPassword
            } else {
                PdfOperationError.MissingPassword
            }
        }

        if (chain.any {
                it is InvalidPdfException ||
                    it is IllegalPdfSyntaxException ||
                    it is UnsupportedPdfException ||
                    it is EOFException
            }
        ) {
            return PdfOperationError.CorruptedDocument
        }

        // Defensive fallback for PdfRenderer/platform wrappers that embed password wording
        // without preserving BadPasswordException or SecurityException in the cause chain.
        if (chain.any { isPasswordHintMessage(it.message) }) {
            return if (passwordWasProvided) {
                PdfOperationError.InvalidPassword
            } else {
                PdfOperationError.MissingPassword
            }
        }

        return PdfOperationError.ProcessingFailure(cause = throwable)
    }

    private fun isUnsupportedEncryptionException(t: Throwable): Boolean {
        val msg = t.message?.lowercase() ?: return false
        return msg.contains("unknown encryption") ||
            msg.contains("unsupported encryption") ||
            msg.contains("unsupported security") ||
            (msg.contains("encryption") && (msg.contains("r = 6") || msg.contains("r=6")))
    }

    private fun isUriOrStoragePermissionDenial(message: String?): Boolean {
        val msg = message?.lowercase() ?: return false
        if (msg.contains("password")) return false
        return msg.contains("permission") ||
            msg.contains("denied") ||
            msg.contains("not allowed to access") ||
            msg.contains("uri")
    }

    private fun isPasswordHintMessage(message: String?): Boolean {
        val msg = message?.lowercase() ?: return false
        return msg.contains("password") &&
            (msg.contains("required") || msg.contains("protected") || msg.contains("incorrect") || msg.contains("bad"))
    }
}
