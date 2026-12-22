package com.example.pdfengine

import android.content.Context
import android.net.Uri
import com.example.PdfErrorMapper
import com.example.PdfOperationError
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.filter.MissingImageReaderException
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.PDEncryption
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.CancellationException
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.UUID

/**
 * Phase 4B.1–4B.3 production pilot adapter for `com.tom-roush:pdfbox-android:2.0.27.0` (Apache-2.0).
 *
 * Scope is strictly limited to:
 * - Read-only [PilotPdfOperation.INSPECT_METADATA] and [PilotPdfOperation.EXTRACT_TEXT]
 *   (gated by `PdfEnginePilotFlags.pdfBoxPilotEnabled`, default `false`).
 * - Dictionary-driven encryption inspection (`inspectEncryption`, gated by the read-only flag).
 * - Controlled AES-256 R=5/R=6 PDF unlocking (`unlockPdf`, gated independently by
 *   `PdfEnginePilotFlags.pdfBoxR6UnlockPilotEnabled`, default `false`).
 *
 * Compression, structural edits, signing, stamping, and authoring remain excluded.
 *
 * Safety & known-limitation notes:
 * - Lazy initialization: `PDFBoxResourceLoader.init()` is never called unless invoked.
 * - Temp-file-backed scratch paging (`MemoryUsageSetting.setupTempFileOnly`) and staged output
 *   in UUID-isolated cache directories cleaned unconditionally in `finally`.
 * - Zero global `Security.removeProvider("BC")` mutation.
 * - Never logs document contents, filenames, URIs, or passwords.
 * - Always rethrows [CancellationException].
 * - Password limitation: `PDDocument.load` accepts only immutable `java.lang.String`; while
 *   [PilotPasswordCredential] zeros its own buffers, complete JVM memory zeroisation of the
 *   temporary `String` cannot be guaranteed.
 * - Encrypted inspection limitation: `PDDocument.load` rejects encrypted PDFs without a valid
 *   password (`InvalidPasswordException`), so unauthenticated `inspectEncryption` returns
 *   [PdfOperationError.MissingPassword].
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
                    if (Thread.currentThread().isInterrupted) {
                        throw CancellationException("PDF input copy interrupted")
                    }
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
        // Check SecurityException before generic IOException so wrapped SAF permission denials
        // map to PermissionDenied instead of CorruptedDocument.
        val securityEx = chain.filterIsInstance<SecurityException>().firstOrNull()
        if (securityEx != null) {
            return PdfErrorMapper.fromThrowable(securityEx, passwordWasProvided = passwordWasProvided)
        }
        // Missing files or unavailable URIs are I/O failures, not corrupted PDF payloads.
        if (chain.any { it is FileNotFoundException }) {
            return PdfOperationError.ProcessingFailure(cause = throwable)
        }
        // Check missing image/JPX codec before CorruptedDocument keyword heuristics (e.g. "missing").
        if (chain.any { it is MissingImageReaderException }) {
            return PdfOperationError.ProcessingFailure(cause = throwable)
        }
        val ioEx = chain.firstOrNull { it is IOException && it !is EOFException }
        if (ioEx != null) {
            val msg = ioEx.message?.lowercase() ?: ""
            if (msg.contains("unknown encryption") ||
                msg.contains("unsupported encryption") ||
                msg.contains("unsupported security") ||
                msg.contains("while creating security handler for decryption") ||
                msg.contains("decryption material is not compatible") ||
                msg.contains("unknown revision") ||
                msg.contains("unsupported revision")
            ) {
                return PdfOperationError.UnsupportedEncryption
            }
            if (msg.contains("failed to create pdfbox scratch") ||
                msg.contains("no space") ||
                msg.contains("enospc") ||
                msg.contains("disk full") ||
                msg.contains("read-only file system")
            ) {
                return PdfOperationError.ProcessingFailure(cause = throwable)
            }
            if (msg.contains("missing") ||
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
                msg.contains("pdf") ||
                msg.contains("parse") ||
                msg.contains("flate") ||
                msg.contains("page tree") ||
                msg.contains("dictionary") ||
                msg.contains("catalog")
            ) {
                return PdfOperationError.CorruptedDocument
            }
            return PdfErrorMapper.fromThrowable(throwable, passwordWasProvided = passwordWasProvided)
        }
        return PdfErrorMapper.fromThrowable(throwable, passwordWasProvided = passwordWasProvided)
    }

    private fun safeMetadataField(getter: () -> String?): String? = try {
        getter()?.trim()?.takeIf { it.isNotEmpty() }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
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
            // Separate SAF URI / source stream failures from PDF parsing failures so ContentResolver
            // SecurityException maps to PermissionDenied and provider IOExceptions map to ProcessingFailure.
            val inputFile = try {
                copyUriToTempFile(context, pdfUri, opDir)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                return ProductionPdfResult.Failure(PdfOperationError.PermissionDenied, backend)
            } catch (e: FileNotFoundException) {
                return ProductionPdfResult.Failure(PdfOperationError.ProcessingFailure(cause = e), backend)
            } catch (e: EOFException) {
                return ProductionPdfResult.Failure(PdfOperationError.CorruptedDocument, backend)
            } catch (e: IOException) {
                return ProductionPdfResult.Failure(PdfOperationError.ProcessingFailure(cause = e), backend)
            }
            ensureInitialized(context)
            val scratchDir = File(opDir, "pages").apply { mkdirs() }
            val usage = MemoryUsageSetting.setupTempFileOnly().setTempDir(scratchDir)

            val doc = runWithJpxCodecGuard {
                if (password != null && !password.isEmpty) {
                    password.useChars { pwChars ->
                        PDDocument.load(inputFile, String(pwChars), usage)
                    }
                } else {
                    PDDocument.load(inputFile, usage)
                }
            }
            doc.use { loaded ->
                val result = runWithJpxCodecGuard { block(loaded) }
                ProductionPdfResult.Success(result, backend)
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

    private fun isJpxMissingClassError(error: NoClassDefFoundError): Boolean {
        val msg = error.message.orEmpty()
        if (msg.contains("com/gemalto/jp2/JP2Decoder") ||
            msg.contains("com.gemalto.jp2.JP2Decoder") ||
            msg.contains("com/gemalto/jp2/JP2Encoder") ||
            msg.contains("com.gemalto.jp2.JP2Encoder") ||
            msg.contains("com/tom_roush/pdfbox/filter/JPXFilter") ||
            msg.contains("com.tom_roush.pdfbox.filter.JPXFilter")
        ) {
            return true
        }
        return error.stackTrace.any { frame ->
            frame.className == "com.tom_roush.pdfbox.filter.JPXFilter"
        }
    }

    internal fun <T> runWithJpxCodecGuard(block: () -> T): T = try {
        block()
    } catch (e: NoClassDefFoundError) {
        if (isJpxMissingClassError(e)) {
            val translated = MissingImageReaderException(
                "JPEG 2000 (JPXDecode) codec is unavailable in this build."
            )
            translated.initCause(e)
            throw translated
        }
        throw e
    }

    override fun inspectMetadata(
        context: Context,
        pdfUri: Uri,
        password: PilotPasswordCredential?
    ): ProductionPdfResult<PdfInspectionMetadata> =
        withLoadedDocument(context, pdfUri, password) { doc ->
            val enc = try {
                doc.encryption
            } catch (_: Exception) {
                null
            }
            val info = try {
                doc.documentInformation
            } catch (_: Exception) {
                null
            }
            val hasSignatures = try {
                doc.signatureDictionaries.isNotEmpty()
            } catch (_: Exception) {
                false
            }
            val pages = (0 until doc.numberOfPages).map { idx ->
                val page = doc.getPage(idx)
                val media = page.mediaBox
                val crop = page.cropBox ?: media
                PdfPageMetadata(
                    zeroBasedIndex = idx,
                    mediaWidthPt = media?.width ?: 0f,
                    mediaHeightPt = media?.height ?: 0f,
                    cropWidthPt = crop?.width ?: 0f,
                    cropHeightPt = crop?.height ?: 0f,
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
                title = safeMetadataField { info?.title },
                author = safeMetadataField { info?.author },
                subject = safeMetadataField { info?.subject },
                creator = safeMetadataField { info?.creator },
                producer = safeMetadataField { info?.producer },
                hasDigitalSignatures = hasSignatures,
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

    private fun resolveCryptFilterMethod(enc: PDEncryption, filterName: COSName?): String? {
        if (filterName == null) return null
        return try {
            enc.getCryptFilterDictionary(filterName)?.cryptFilterMethod?.name
        } catch (_: Exception) {
            null
        }
    }

    private fun readEncryptionInfo(doc: PDDocument): PdfEncryptionInfo {
        val isEncrypted = doc.isEncrypted
        val enc = if (isEncrypted) {
            try {
                doc.encryption
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
        val filter = enc?.filter
        val version = enc?.version
        val revision = enc?.revision
        val keyLengthBits = enc?.length?.takeIf { it > 0 } ?: when (version) {
            1 -> 40
            2 -> 128
            5 -> 256
            else -> null
        }
        val streamCryptoFilter = enc?.let { resolveCryptFilterMethod(it, it.streamFilterName) }
        val stringCryptoFilter = enc?.let { resolveCryptFilterMethod(it, it.stringFilterName) }
        val scheme = classifyEncryptionScheme(
            isEncrypted = isEncrypted,
            filter = filter,
            version = version,
            revision = revision,
            keyLengthBits = keyLengthBits,
            streamCryptoFilter = streamCryptoFilter,
            stringCryptoFilter = stringCryptoFilter
        )
        val permissions = if (isEncrypted) {
            val access = doc.currentAccessPermission
            if (access != null) {
                PdfPermissionSnapshot(
                    isOwnerAuthenticated = access.isOwnerPermission,
                    canPrint = access.canPrint(),
                    canExtractContent = access.canExtractContent(),
                    canExtractForAccessibility = access.canExtractForAccessibility(),
                    canModify = access.canModify(),
                    canModifyAnnotations = access.canModifyAnnotations()
                )
            } else {
                null
            }
        } else {
            null
        }
        return PdfEncryptionInfo(
            backend = backend,
            isEncrypted = isEncrypted,
            scheme = scheme,
            filter = filter,
            version = version,
            revision = revision,
            keyLengthBits = keyLengthBits,
            streamCryptoFilter = streamCryptoFilter,
            stringCryptoFilter = stringCryptoFilter,
            permissions = permissions
        )
    }

    override fun inspectEncryption(
        context: Context,
        pdfUri: Uri,
        password: PilotPasswordCredential?
    ): ProductionPdfResult<PdfEncryptionInfo> =
        withLoadedDocument(context, pdfUri, password) { doc ->
            readEncryptionInfo(doc)
        }

    override fun unlockPdf(
        context: Context,
        pdfUri: Uri,
        password: PilotPasswordCredential?,
        outputStream: OutputStream
    ): ProductionPdfResult<PdfUnlockReport> {
        val passwordProvided = password != null && !password.isEmpty
        var opDir: File? = null
        return try {
            if (Thread.currentThread().isInterrupted) {
                throw CancellationException("PDF unlock interrupted before staging input")
            }
            opDir = createOperationDir(context)
            val inputFile = try {
                copyUriToTempFile(context, pdfUri, opDir)
            } catch (e: CancellationException) {
                throw e
            } catch (_: SecurityException) {
                return ProductionPdfResult.Failure(PdfOperationError.PermissionDenied, backend)
            } catch (e: FileNotFoundException) {
                return ProductionPdfResult.Failure(PdfOperationError.ProcessingFailure(cause = e), backend)
            } catch (_: EOFException) {
                return ProductionPdfResult.Failure(PdfOperationError.CorruptedDocument, backend)
            } catch (e: IOException) {
                return ProductionPdfResult.Failure(PdfOperationError.ProcessingFailure(cause = e), backend)
            }

            if (Thread.currentThread().isInterrupted) {
                throw CancellationException("PDF unlock interrupted before loading PDF")
            }
            ensureInitialized(context)
            val scratchDir = File(opDir, "pages").apply { mkdirs() }
            val usage = MemoryUsageSetting.setupTempFileOnly().setTempDir(scratchDir)

            val doc = runWithJpxCodecGuard {
                if (password != null && !password.isEmpty) {
                    password.useChars { pwChars ->
                        // PdfBox 2.0.27 requires immutable java.lang.String; lifetime is minimized here.
                        PDDocument.load(inputFile, String(pwChars), usage)
                    }
                } else {
                    PDDocument.load(inputFile, usage)
                }
            }

            val outFile = File(opDir, "unlocked.pdf")
            val encryptionInfo = doc.use { loaded ->
                if (Thread.currentThread().isInterrupted) {
                    throw CancellationException("PDF unlock interrupted before saving")
                }
                val info = readEncryptionInfo(loaded)
                // Match iTextG (unethicalreading == false): reject unlocking when authenticated
                // only with a user or empty-user password while an owner lock is present.
                if (loaded.isEncrypted && info.permissions?.isOwnerAuthenticated != true) {
                    return ProductionPdfResult.Failure(
                        error = if (passwordProvided) {
                            PdfOperationError.InvalidPassword
                        } else {
                            PdfOperationError.MissingPassword
                        },
                        backend = backend
                    )
                }
                runWithJpxCodecGuard {
                    loaded.isAllSecurityToBeRemoved = true
                    loaded.save(outFile)
                }
                info
            }

            if (Thread.currentThread().isInterrupted) {
                throw CancellationException("PDF unlock interrupted before writing output")
            }
            if (!outFile.isFile || outFile.length() <= 0L) {
                return ProductionPdfResult.Failure(
                    error = PdfOperationError.ProcessingFailure(
                        cause = IllegalStateException("Unlocked PDF staging file is missing or empty")
                    ),
                    backend = backend
                )
            }

            var bytesWritten = 0L
            try {
                FileInputStream(outFile).buffered().use { input ->
                    val bufferedOut = outputStream.buffered()
                    val buffer = ByteArray(COPY_BUFFER_BYTES)
                    while (true) {
                        if (Thread.currentThread().isInterrupted) {
                            throw CancellationException("PDF unlock interrupted during output write")
                        }
                        val read = input.read(buffer)
                        if (read <= 0) break
                        bufferedOut.write(buffer, 0, read)
                        bytesWritten += read
                    }
                    bufferedOut.flush()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return ProductionPdfResult.Failure(
                    error = PdfOperationError.ProcessingFailure(cause = e),
                    backend = backend
                )
            }

            if (bytesWritten <= 0L) {
                return ProductionPdfResult.Failure(
                    error = PdfOperationError.ProcessingFailure(
                        cause = IllegalStateException("Zero bytes written for unlocked PDF")
                    ),
                    backend = backend
                )
            }

            ProductionPdfResult.Success(
                value = PdfUnlockReport(
                    backend = backend,
                    bytesWritten = bytesWritten,
                    sourceScheme = encryptionInfo.scheme,
                    authenticatedAsOwner = encryptionInfo.permissions?.isOwnerAuthenticated,
                    sourcePermissions = encryptionInfo.permissions
                ),
                backend = backend
            )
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

    companion object {
        const val DEFAULT_SCRATCH_SUBDIR = "pdfbox_pilot"
        private const val COPY_BUFFER_BYTES = 16 * 1024
    }
}
