package com.example.pdfprototype

import android.graphics.Bitmap
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer

/**
 * Identifiers for candidate PDF engines evaluated in Phase 3.
 * Isolated from production `:app` code.
 */
enum class PdfEngineId(val displayName: String) {
    PDF_RENDERER("Android PdfRenderer"),
    ITEXTG("iTextG 5.5.10"),
    PDFBOX_ANDROID("PdfBox-Android 2.0.27.0"),
    QPDF("QPDF 12.x (Native JNI)")
}

enum class PdfOperation {
    INSPECT,
    RENDER_PAGE,
    EXTRACT_TEXT,
    MERGE,
    SPLIT,
    DELETE_PAGES,
    REORDER_PAGES,
    PROTECT_AES256,
    UNLOCK,
    COMPRESS_LOSSLESS
}

enum class CapabilitySupport {
    FULLY_SUPPORTED,
    PARTIALLY_SUPPORTED,
    UNSUPPORTED,
    REQUIRES_IMPLEMENTATION,
    NOT_VERIFIED
}

data class PdfPageInfo(
    val zeroBasedIndex: Int,
    val mediaWidthPt: Float,
    val mediaHeightPt: Float,
    val cropWidthPt: Float,
    val cropHeightPt: Float,
    val rotationDegrees: Int
)

data class PdfDocumentMetadata(
    val engineId: PdfEngineId,
    val pageCount: Int,
    val pdfVersion: String?,
    val isEncrypted: Boolean,
    val encryptionRevision: Int?,
    val encryptionVersion: Int?,
    val title: String?,
    val producer: String?,
    val pages: List<PdfPageInfo>
)

sealed class PdfEngineResult<out T> {
    data class Success<T>(val value: T) : PdfEngineResult<T>()

    sealed class Failure : PdfEngineResult<Nothing>()

    data class WrongPassword(val engineId: PdfEngineId) : Failure()
    data class EncryptedInputRequired(val engineId: PdfEngineId, val detail: String) : Failure()
    data class UnsupportedOperation(
        val engineId: PdfEngineId,
        val operation: PdfOperation,
        val reason: String
    ) : Failure()
    data class BackendUnavailable(
        val engineId: PdfEngineId,
        val reason: String
    ) : Failure()
    data class InvalidDocument(
        val engineId: PdfEngineId,
        val detail: String
    ) : Failure()
    data class IoFailure(
        val engineId: PdfEngineId,
        val detail: String
    ) : Failure()
}

/**
 * Ephemeral password wrapper that encodes UTF-8 bytes without creating long-lived Strings
 * and zeroes buffers immediately after use. Never override toString() to emit contents.
 */
class PasswordCredential(rawChars: CharArray) : Closeable {
    private val chars: CharArray = rawChars.copyOf()
    @Volatile
    private var cleared = false

    fun <R> useUtf8Bytes(block: (ByteArray) -> R): R {
        check(!cleared) { "PasswordCredential has already been cleared" }
        val byteBuffer: ByteBuffer = Charsets.UTF_8.encode(CharBuffer.wrap(chars))
        val bytes = ByteArray(byteBuffer.remaining())
        byteBuffer.get(bytes)
        if (byteBuffer.hasArray()) {
            byteBuffer.array().fill(0)
        }
        return try {
            block(bytes)
        } finally {
            bytes.fill(0)
        }
    }

    fun <R> useChars(block: (CharArray) -> R): R {
        check(!cleared) { "PasswordCredential has already been cleared" }
        val copy = chars.copyOf()
        return try {
            block(copy)
        } finally {
            copy.fill('\u0000')
        }
    }

    override fun close() {
        if (!cleared) {
            chars.fill('\u0000')
            cleared = true
        }
    }

    override fun toString(): String = "PasswordCredential(***)"

    companion object {
        fun fromTempString(value: String): PasswordCredential {
            val buffer = value.toCharArray()
            return try {
                PasswordCredential(buffer)
            } finally {
                buffer.fill('\u0000')
            }
        }
    }
}

/**
 * SAF-compatible document input abstraction.
 * Keeps engine implementations agnostic of Uri vs scratch File vs ContentResolver details.
 */
sealed class PdfInput {
    data class LocalFile(val file: File) : PdfInput()
}

/**
 * SAF-compatible document output target abstraction.
 */
fun interface PdfOutputSink {
    fun openOutputStream(): OutputStream
}

/**
 * Unified isolated contract implemented by each candidate backend in Phase 3.
 * Backends must report honest capability support and never silently substitute another engine.
 */
interface PdfEngineAdapter {
    val engineId: PdfEngineId
    val capabilities: Map<PdfOperation, CapabilitySupport>

    fun inspect(
        input: PdfInput,
        password: PasswordCredential? = null
    ): PdfEngineResult<PdfDocumentMetadata>

    fun renderPage(
        input: PdfInput,
        pageIndex: Int,
        maxEdgePx: Int = 1024,
        password: PasswordCredential? = null
    ): PdfEngineResult<Bitmap>

    fun extractText(
        input: PdfInput,
        password: PasswordCredential? = null
    ): PdfEngineResult<String>

    fun merge(
        inputs: List<PdfInput>,
        output: PdfOutputSink
    ): PdfEngineResult<Long>

    fun split(
        input: PdfInput,
        startPageOneBased: Int,
        endPageOneBased: Int,
        output: PdfOutputSink
    ): PdfEngineResult<Long>

    fun deletePages(
        input: PdfInput,
        pagesToDeleteOneBased: Set<Int>,
        output: PdfOutputSink
    ): PdfEngineResult<Long>

    fun protectAes256(
        input: PdfInput,
        password: PasswordCredential,
        output: PdfOutputSink
    ): PdfEngineResult<Long>

    fun unlock(
        input: PdfInput,
        password: PasswordCredential,
        output: PdfOutputSink
    ): PdfEngineResult<Long>

    fun compressLossless(
        input: PdfInput,
        output: PdfOutputSink
    ): PdfEngineResult<Long>
}

internal fun PdfInput.requireExistingFile(): File? = when (this) {
    is PdfInput.LocalFile -> file.takeIf { it.isFile && it.length() > 0L }
}

internal fun computeBoundedDimensions(
    rawWidth: Float,
    rawHeight: Float,
    maxEdgePx: Int
): Pair<Int, Int> {
    val safeW = rawWidth.coerceAtLeast(1f)
    val safeH = rawHeight.coerceAtLeast(1f)
    val longest = maxOf(safeW, safeH)
    val factor = if (longest > maxEdgePx) maxEdgePx.toFloat() / longest else 1f
    val outW = (safeW * factor).toInt().coerceAtLeast(1)
    val outH = (safeH * factor).toInt().coerceAtLeast(1)
    return outW to outH
}

internal fun copyCountingBytes(input: InputStream, output: OutputStream): Long {
    val buffered = output.buffered()
    val copied = input.copyTo(buffered)
    buffered.flush()
    return copied
}
