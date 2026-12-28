package com.example

import com.example.ocr.OcrException
import com.example.pdfengine.PdfPasswordException
import com.example.pdfengine.PdfUnsupportedEncryptionException
import com.tom_roush.pdfbox.filter.MissingImageReaderException
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import kotlinx.coroutines.CancellationException
import java.io.EOFException
import java.io.FileNotFoundException
import java.io.IOException

/**
 * Translates backend-specific PDF exceptions (PdfBox-Android + Android PdfRenderer)
 * into backend-independent [PdfOperationError] values.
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

        if (chain.any { it is PdfUnsupportedEncryptionException || isUnsupportedEncryptionException(it) }) {
            return PdfOperationError.UnsupportedEncryption
        }

        if (chain.any {
                it is InvalidPasswordException ||
                    it is PdfPasswordException ||
                    it is OcrException.EncryptedDocumentException
            }
        ) {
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

        if (chain.any { it is FileNotFoundException || it is MissingImageReaderException }) {
            return PdfOperationError.ProcessingFailure(cause = throwable)
        }

        if (chain.any { it is EOFException || it is OcrException.UnreadableDocumentException }) {
            return PdfOperationError.CorruptedDocument
        }

        val ioEx = chain.firstOrNull { it is IOException }
        if (ioEx != null && isCorruptedPdfIoMessage(ioEx.message)) {
            return PdfOperationError.CorruptedDocument
        }

        // Defensive fallback for PdfRenderer/platform wrappers that embed password wording
        // without preserving InvalidPasswordException or SecurityException in the cause chain.
        if (chain.any { isPasswordHintMessage(it.message) }) {
            return if (passwordWasProvided) {
                PdfOperationError.InvalidPassword
            } else {
                PdfOperationError.MissingPassword
            }
        }

        return PdfOperationError.ProcessingFailure(cause = throwable)
    }

    private fun isCorruptedPdfIoMessage(message: String?): Boolean {
        val msg = message?.lowercase() ?: return false
        if (msg.contains("no space") || msg.contains("enospc") || msg.contains("disk full")) return false
        return msg.contains("missing") ||
            msg.contains("end-of-file") ||
            msg.contains("eof") ||
            msg.contains("header") ||
            msg.contains("corrupt") ||
            msg.contains("invalid") ||
            msg.contains("expected") ||
            msg.contains("trailer") ||
            msg.contains("xref") ||
            msg.contains("object") ||
            msg.contains("stream") ||
            msg.contains("parse") ||
            msg.contains("flate") ||
            msg.contains("page tree") ||
            msg.contains("dictionary") ||
            msg.contains("catalog")
    }

    private fun isUnsupportedEncryptionException(t: Throwable): Boolean {
        val msg = t.message?.lowercase() ?: return false
        return msg.contains("unknown encryption") ||
            msg.contains("unsupported encryption") ||
            msg.contains("unsupported security") ||
            msg.contains("while creating security handler for decryption") ||
            msg.contains("decryption material is not compatible") ||
            msg.contains("unknown revision") ||
            msg.contains("unsupported revision") ||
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
