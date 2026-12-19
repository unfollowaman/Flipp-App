package com.example.pdfengine

import android.content.Context
import android.net.Uri
import com.example.PdfErrorMapper
import com.example.PdfOperationError
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.CancellationException
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

/**
 * Phase 4B.1 production pilot adapter for `com.tom-roush:pdfbox-android:2.0.27.0` (Apache-2.0).
 *
 * Scope is strictly limited to read-only [PilotPdfOperation.INSPECT_METADATA] and
 * [PilotPdfOperation.EXTRACT_TEXT]. Production unlocking (Phase 4B.3), compression,
 * structural edits, stamping, and authoring explicitly return [ProductionPdfResult.UnsupportedOperation].
 *
 * Safety guarantees:
 * - Lazy initialization: `PDFBoxResourceLoader.init()` is never called unless invoked.
 * - Temp-file-backed scratch paging (`MemoryUsageSetting.setupTempFileOnly`) in UUID-isolated
 *   cache directories cleaned unconditionally in `finally`.
 * - Zero global `Security.removeProvider("BC")` mutation.
 * - Never logs document contents, filenames, URIs, or passwords.
 * - Always rethrows [CancellationException].
 */
class PdfBoxProductionAdapter(
    private val scratchSubdirName: String = DEFAULT_SCRATCH_SUBDIR
) : PilotPdfEngineAdapter {

    override val backend: ProductionPdfBackend = ProductionPdfBackend.PDFBOX_ANDROID

    @Volatile
    private var initialized = false

    /** Exposed for tests verifying lazy zero-overhead startup when the pilot flag is false. */
    internal val isInitialized: Boolean
        get() = initialized

    private fun ensureInitialized(context: Context) {
        if (!initialized) {
            synchronized(this) {
                if (!initialized) {
                    PDFBoxResourceLoader.init(context.applicationContext)
                    initialized = true
                }
            }
        }
    }

    private fun createOperationDir(context: Context): File {
        val root = File(context.cacheDir, scratchSubdirName)
        val dir = File(root, "op_${UUID.randomUUID()}")
        if (!dir.mkdirs() && !dir.isDirectory) {
            throw IOException("Failed to create PDFBox scratch directory")
        }
        return dir
    }

    private fun copyUriToTempFile(context: Context, pdfUri: Uri, opDir: File): File {
        val inputStream = context.contentResolver.openInputStream(pdfUri)
            ?: throw EOFException("PDF input stream unavailable")
        val target = File(opDir, "input.pdf")
        var totalBytes = 0L
        inputStream.use { input ->
            FileOutputStream(target).buffered().use { output ->
                val buffer = ByteArray(COPY_BUFFER_BYTES)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    totalBytes += read
                }
                output.flush()
            }
        }
        if (totalBytes <= 0L) {
            throw EOFException("PDF input is empty")
        }
        return target
    }

    private fun translatePdfBoxThrowable(
        throwable: Throwable,
        passwordWasProvided: Boolean
    ): PdfOperationError {
        if (throwable is CancellationException) throw throwable

        val chain = generateSequence(throwable) { it.cause }.toList()
        if (chain.any { it is CancellationException }) {
            throw chain.first { it is CancellationException }
        }
        if (chain.any { it is InvalidPasswordException }) {
            return if (passwordWasProvided) {
                PdfOperationError.InvalidPassword
            } else {
                PdfOperationError.MissingPassword
            }
        }
        if (chain.any { it is IOException && it !is EOFException }) {
            val msg = chain.firstOrNull { it is IOException }?.message?.lowercase() ?: ""
            if (msg.contains("unknown encryption") || msg.contains("unsupported encryption")) {
                return PdfOperationError.UnsupportedEncryption
            }
            if (msg.contains("missing") || msg.contains("end-of-file") || msg.contains("header") || msg.contains("corrupt")) {
                return PdfOperationError.CorruptedDocument
            }
            return PdfOperationError.CorruptedDocument
        }
        return PdfErrorMapper.fromThrowable(throwable, passwordWasProvided = passwordWasProvided)
    }

    private fun <T> withLoadedDocument(
        context: Context,
        pdfUri: Uri,
        password: PilotPasswordCredential?,
        block: (PDDocument) -> T
    ): ProductionPdfResult<T> {
        val passwordProvided = password != null && !password.isEmpty
        var opDir: File? = null
        return try {
            opDir = createOperationDir(context)
            val inputFile = copyUriToTempFile(context, pdfUri, opDir)
            ensureInitialized(context)
            val scratchDir = File(opDir, "pages").apply { mkdirs() }
            val usage = MemoryUsageSetting.setupTempFileOnly().setTempDir(scratchDir)

            val doc = if (password != null && !password.isEmpty) {
                password.useChars { pwChars ->
                    PDDocument.load(inputFile, String(pwChars), usage)
                }
            } else {
                PDDocument.load(inputFile, usage)
            }
            doc.use { loaded ->
                ProductionPdfResult.Success(block(loaded), backend)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ProductionPdfResult.Failure(
                error = translatePdfBoxThrowable(e, passwordWasProvided = passwordProvided),
                backend = backend
            )
        } finally {
            opDir?.deleteRecursively()
        }
    }

    override fun inspectMetadata(
        context: Context,
        pdfUri: Uri,
        password: PilotPasswordCredential?
    ): ProductionPdfResult<PdfInspectionMetadata> =
        withLoadedDocument(context, pdfUri, password) { doc ->
            val enc = doc.encryption
            val info = doc.documentInformation
            val pages = (0 until doc.numberOfPages).map { idx ->
                val page = doc.getPage(idx)
                val media = page.mediaBox
                val crop = page.cropBox ?: media
                PdfPageMetadata(
                    zeroBasedIndex = idx,
                    mediaWidthPt = media.width,
                    mediaHeightPt = media.height,
                    cropWidthPt = crop.width,
                    cropHeightPt = crop.height,
                    rotationDegrees = page.rotation
                )
            }
            PdfInspectionMetadata(
                backend = backend,
                pageCount = doc.numberOfPages,
                pdfVersion = doc.version.toString(),
                isEncrypted = doc.isEncrypted,
                encryptionVersion = enc?.version,
                encryptionRevision = enc?.revision,
                title = info?.title,
                producer = info?.producer,
                hasDigitalSignatures = doc.signatureDictionaries.isNotEmpty(),
                pages = pages
            )
        }

    override fun extractText(
        context: Context,
        pdfUri: Uri,
        password: PilotPasswordCredential?
    ): ProductionPdfResult<String> =
        withLoadedDocument(context, pdfUri, password) { doc ->
            PDFTextStripper().getText(doc).trim()
        }

    companion object {
        const val DEFAULT_SCRATCH_SUBDIR = "pdfbox_pilot"
        private const val COPY_BUFFER_BYTES = 16 * 1024
    }
}
