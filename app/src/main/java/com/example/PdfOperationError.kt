package com.example

/**
 * Backend-independent PDF operation error representation consumed by UI screens and ViewModels.
 *
 * Keeps presentation code decoupled from concrete PDF engine exceptions (iTextG today;
 * PdfBox-Android and QPDF in future phases) while preserving actionable error semantics
 * and preventing sensitive backend exception details from leaking to users.
 */
sealed interface PdfOperationError {
    /** A password was supplied, but the PDF rejected it. */
    data object InvalidPassword : PdfOperationError

    /** The PDF is encrypted and requires a password before opening or modifying it. */
    data object MissingPassword : PdfOperationError

    /**
     * The PDF uses an encryption scheme or revision not supported by the active backend
     * (for example, AES-256 Revision 6 on legacy iTextG 5.5.10).
     */
    data object UnsupportedEncryption : PdfOperationError

    /** The input is empty, truncated, malformed, or not a valid PDF document. */
    data object CorruptedDocument : PdfOperationError

    /** The platform or security handler denied access to the document or URI. */
    data object PermissionDenied : PdfOperationError

    /** Any unexpected I/O or processing failure. Never expose [cause] details directly in UI. */
    data class ProcessingFailure(
        val cause: Throwable? = null
    ) : PdfOperationError
}

/**
 * Maps a backend-independent [PdfOperationError] to a safe, user-facing message that never
 * leaks raw exception text, file paths, or plaintext secrets.
 */
fun PdfOperationError.toUserMessage(
    passwordLockedMessage: String,
    fallbackMessage: String,
    unsupportedEncryptionMessage: String =
        "This PDF uses a newer encryption format (such as AES-256 R=6) that Flipp does not support yet.",
    corruptedMessage: String =
        "Could not read this PDF. Check that the file is a valid PDF document.",
    permissionDeniedMessage: String =
        "Access to this file was denied. Please select it again."
): String = when (this) {
    PdfOperationError.InvalidPassword,
    PdfOperationError.MissingPassword -> passwordLockedMessage
    PdfOperationError.UnsupportedEncryption -> unsupportedEncryptionMessage
    PdfOperationError.CorruptedDocument -> corruptedMessage
    PdfOperationError.PermissionDenied -> permissionDeniedMessage
    is PdfOperationError.ProcessingFailure -> fallbackMessage
}
