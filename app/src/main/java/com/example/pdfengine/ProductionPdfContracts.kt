package com.example.pdfengine

import android.content.Context
import android.net.Uri
import com.example.PdfOperationError
import java.io.Closeable
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.util.Arrays

/**
 * PDF backend identifiers currently available inside `:app` for the Phase 4B pilot seam.
 *
 * QPDF is intentionally absent until native NDK and 16 KB page-alignment gates pass (Phase 5).
 */
enum class ProductionPdfBackend {
    ITEXTG,
    PDFBOX_ANDROID
}

/**
 * Narrow set of read-only operations approved for Phase 4B.1 pilot evaluation.
 *
 * Production decryption/unlocking (Phase 4B.3), compression, structural edits,
 * signing, stamping, and authoring are explicitly excluded from Phase 4B.1.
 */
enum class PilotPdfOperation {
    INSPECT_METADATA,
    EXTRACT_TEXT
}

/**
 * Volatile password container that zeros backing character and UTF-8 buffers on close
 * and always redacts its string representation.
 */
class PilotPasswordCredential private constructor(
    private var chars: CharArray
) : Closeable {
    private var closed = false

    val isEmpty: Boolean
        get() = closed || chars.isEmpty()

    inline fun <R> useChars(block: (CharArray) -> R): R {
        val snapshot = copyChars()
        return try {
            block(snapshot)
        } finally {
            Arrays.fill(snapshot, '\u0000')
        }
    }

    inline fun <R> useUtf8Bytes(block: (ByteArray) -> R): R {
        val snapshot = copyChars()
        var bytes: ByteArray? = null
        return try {
            val byteBuffer: ByteBuffer = StandardCharsets.UTF_8.encode(CharBuffer.wrap(snapshot))
            val encoded = ByteArray(byteBuffer.remaining())
            byteBuffer.get(encoded)
            if (byteBuffer.hasArray()) {
                Arrays.fill(byteBuffer.array(), 0.toByte())
            }
            bytes = encoded
            block(encoded)
        } finally {
            Arrays.fill(snapshot, '\u0000')
            bytes?.let { Arrays.fill(it, 0.toByte()) }
        }
    }

    @Synchronized
    fun copyChars(): CharArray {
        check(!closed) { "PilotPasswordCredential has already been closed." }
        return chars.copyOf()
    }

    @Synchronized
    override fun close() {
        if (!closed) {
            Arrays.fill(chars, '\u0000')
            chars = CharArray(0)
            closed = true
        }
    }

    override fun toString(): String = "PilotPasswordCredential(***)"

    companion object {
        fun fromCharArray(source: CharArray): PilotPasswordCredential =
            PilotPasswordCredential(source.copyOf())

        fun fromTempString(value: String): PilotPasswordCredential =
            PilotPasswordCredential(value.toCharArray())
    }
}

data class PdfPageMetadata(
    val zeroBasedIndex: Int,
    val mediaWidthPt: Float,
    val mediaHeightPt: Float,
    val cropWidthPt: Float,
    val cropHeightPt: Float,
    val rotationDegrees: Int
)

data class PdfInspectionMetadata(
    val backend: ProductionPdfBackend,
    val pageCount: Int,
    val pdfVersion: String?,
    val isEncrypted: Boolean,
    val encryptionVersion: Int?,
    val encryptionRevision: Int?,
    val title: String?,
    val author: String? = null,
    val subject: String? = null,
    val creator: String? = null,
    val producer: String?,
    val hasDigitalSignatures: Boolean,
    val pages: List<PdfPageMetadata>
)

/**
 * Dictionary-derived PDF encryption scheme classifications (never inferred from raw byte scans
 * and never equating AES-256 alone with Revision 6).
 */
enum class PdfEncryptionScheme {
    UNENCRYPTED,
    RC4_40_OR_128,
    AES_128,
    AES_256_R5,
    AES_256_R6,
    UNSUPPORTED
}

/**
 * Document permission snapshot observed after authenticating an encrypted PDF.
 * Note: Once encryption is removed during unlocking, the resulting unencrypted PDF
 * no longer enforces these restrictions.
 */
data class PdfPermissionSnapshot(
    val isOwnerAuthenticated: Boolean,
    val canPrint: Boolean,
    val canExtractContent: Boolean,
    val canExtractForAccessibility: Boolean,
    val canModify: Boolean,
    val canModifyAnnotations: Boolean
)

/**
 * Library-level encryption dictionary summary.
 */
data class PdfEncryptionInfo(
    val backend: ProductionPdfBackend,
    val isEncrypted: Boolean,
    val scheme: PdfEncryptionScheme,
    val filter: String?,
    val version: Int?,
    val revision: Int?,
    val keyLengthBits: Int?,
    val streamCryptoFilter: String?,
    val stringCryptoFilter: String?,
    val permissions: PdfPermissionSnapshot?
)

/**
 * Summary returned after successfully removing encryption and writing a non-empty unlocked PDF.
 */
data class PdfUnlockReport(
    val backend: ProductionPdfBackend,
    val bytesWritten: Long,
    val sourceScheme: PdfEncryptionScheme,
    val authenticatedAsOwner: Boolean?,
    val sourcePermissions: PdfPermissionSnapshot?
)

/**
 * Classifies encryption strictly from parsed PDF `/Encrypt` dictionary metadata.
 */
fun classifyEncryptionScheme(
    isEncrypted: Boolean,
    filter: String?,
    version: Int?,
    revision: Int?,
    keyLengthBits: Int?,
    streamCryptoFilter: String? = null,
    stringCryptoFilter: String? = null
): PdfEncryptionScheme {
    if (!isEncrypted) return PdfEncryptionScheme.UNENCRYPTED
    if (filter != null && filter != "Standard") return PdfEncryptionScheme.UNSUPPORTED

    val stm = streamCryptoFilter?.uppercase()
    val str = stringCryptoFilter?.uppercase()
    return when (version) {
        1, 2 -> PdfEncryptionScheme.RC4_40_OR_128
        4 -> when {
            stm == "AESV2" || str == "AESV2" -> PdfEncryptionScheme.AES_128
            stm == "V2" || str == "V2" -> PdfEncryptionScheme.RC4_40_OR_128
            stm == null && str == null && keyLengthBits == 128 -> PdfEncryptionScheme.AES_128
            else -> PdfEncryptionScheme.UNSUPPORTED
        }
        5 -> when (revision) {
            5 -> PdfEncryptionScheme.AES_256_R5
            6 -> PdfEncryptionScheme.AES_256_R6
            else -> PdfEncryptionScheme.UNSUPPORTED
        }
        else -> PdfEncryptionScheme.UNSUPPORTED
    }
}

sealed interface ProductionPdfResult<out T> {
    data class Success<T>(
        val value: T,
        val backend: ProductionPdfBackend
    ) : ProductionPdfResult<T>

    data class Failure(
        val error: PdfOperationError,
        val backend: ProductionPdfBackend
    ) : ProductionPdfResult<Nothing>

    data class UnsupportedOperation(
        val backend: ProductionPdfBackend,
        val operationName: String
    ) : ProductionPdfResult<Nothing>
}

/**
 * Backend-agnostic contract for Phase 4B pilot operations using Android SAF [Uri]s.
 */
interface PilotPdfEngineAdapter {
    val backend: ProductionPdfBackend

    fun inspectMetadata(
        context: Context,
        pdfUri: Uri,
        password: PilotPasswordCredential? = null
    ): ProductionPdfResult<PdfInspectionMetadata>

    fun extractText(
        context: Context,
        pdfUri: Uri,
        password: PilotPasswordCredential? = null
    ): ProductionPdfResult<String>

    fun inspectEncryption(
        context: Context,
        pdfUri: Uri,
        password: PilotPasswordCredential? = null
    ): ProductionPdfResult<PdfEncryptionInfo> = unsupported("INSPECT_ENCRYPTION")

    fun unlockPdf(
        context: Context,
        pdfUri: Uri,
        password: PilotPasswordCredential?,
        outputStream: OutputStream
    ): ProductionPdfResult<PdfUnlockReport> = unsupported("UNLOCK_PDF")

    fun unsupported(operationName: String): ProductionPdfResult.UnsupportedOperation =
        ProductionPdfResult.UnsupportedOperation(backend = backend, operationName = operationName)
}
