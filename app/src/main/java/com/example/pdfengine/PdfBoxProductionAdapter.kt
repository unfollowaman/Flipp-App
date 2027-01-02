package com.example.pdfengine

import android.content.Context
import android.net.Uri
import com.example.PdfOperationError
import com.example.ScratchFileManager
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.CancellationException
import java.io.BufferedOutputStream
import java.io.EOFException
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream

/**
 * Production inspection, text extraction, and decryption adapter for
 * `com.tom-roush:pdfbox-android:2.0.27.0` (Apache-2.0) and Bouncy Castle 1.87.
 *
 * Delegates initialization, JPX codec error translation, scratch directory ownership,
 * and encryption metadata classification directly to [PdfBoxEngineRuntime],
 * [ScratchFileManager], and [PdfBoxSecurityAndInspection].
 */
class PdfBoxProductionAdapter(
    private val scratchSubdirName: String = DEFAULT_SCRATCH_SUBDIR
) : PilotPdfEngineAdapter {

    override val backend: ProductionPdfBackend = ProductionPdfBackend.PDFBOX_ANDROID

    /** Exposed for tests verifying lazy zero-overhead startup before first PDFBox call. */
    internal val isInitialized: Boolean
        get() = PdfBoxEngineRuntime.isInitialized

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
        val operation = try {
            ScratchFileManager.beginOperation(context.cacheDir, scratchSubdirName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return ProductionPdfResult.Failure(
                PdfBoxEngineRuntime.translatePdfBoxThrowable(e, passwordWasProvided = passwordProvided),
                backend
            )
        }
        return try {
            PdfBoxEngineRuntime.checkNotInterrupted("PDF operation interrupted before staging input")
            val inputFile = try {
                val inputStream = context.contentResolver.openInputStream(pdfUri)
                    ?: throw EOFException("PDF input stream unavailable")
                val target = operation.createTempFile("pilot_in_", ".pdf")
                val copied = inputStream.use { input ->
                    operation.openOutputStream(target).use { out ->
                        PdfBoxEngineRuntime.copyStreamInterruptibly(input, out)
                    }
                }
                if (copied <= 0L) throw EOFException("PDF input is empty")
                target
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

            PdfBoxEngineRuntime.ensureInitialized(context)
            val scratchDir = operation.createSubdirectory("pages")
            val usage = PdfBoxEngineRuntime.tempFileUsage(scratchDir)

            val doc = PdfBoxEngineRuntime.runWithJpxCodecGuard {
                if (password != null && !password.isEmpty) {
                    password.useChars { pwChars ->
                        PDDocument.load(inputFile, String(pwChars), usage)
                    }
                } else {
                    PDDocument.load(inputFile, usage)
                }
            }
            doc.use { loaded ->
                val result = PdfBoxEngineRuntime.runWithJpxCodecGuard { block(loaded) }
                ProductionPdfResult.Success(result, backend)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ProductionPdfResult.Failure(
                error = PdfBoxEngineRuntime.translatePdfBoxThrowable(e, passwordWasProvided = passwordProvided),
                backend = backend
            )
        } finally {
            operation.close()
        }
    }

    internal fun <T> runWithJpxCodecGuard(block: () -> T): T =
        PdfBoxEngineRuntime.runWithJpxCodecGuard(block)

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

    override fun inspectEncryption(
        context: Context,
        pdfUri: Uri,
        password: PilotPasswordCredential?
    ): ProductionPdfResult<PdfEncryptionInfo> =
        withLoadedDocument(context, pdfUri, password) { doc ->
            PdfBoxSecurityAndInspection.inspectEncryption(doc)
        }

    override fun unlockPdf(
        context: Context,
        pdfUri: Uri,
        password: PilotPasswordCredential?,
        outputStream: OutputStream
    ): ProductionPdfResult<PdfUnlockReport> {
        val passwordProvided = password != null && !password.isEmpty
        var unlockReport: PdfUnlockReport? = null
        val loadResult = withLoadedDocument(context, pdfUri, password) { loaded ->
            PdfBoxEngineRuntime.checkNotInterrupted("PDF unlock interrupted before saving")
            val info = PdfBoxSecurityAndInspection.inspectEncryption(loaded)
            if (loaded.isEncrypted && info.permissions?.isOwnerAuthenticated != true) {
                throw PdfPasswordException(
                    if (passwordProvided) "Owner password required to unlock PDF" else "Password required"
                )
            }
            val operation = ScratchFileManager.beginOperation(context.cacheDir, scratchSubdirName)
            try {
                val outFile = operation.createTempFile("unlocked_", ".pdf")
                PdfBoxEngineRuntime.runWithJpxCodecGuard {
                    loaded.isAllSecurityToBeRemoved = true
                    loaded.save(outFile)
                }
                PdfBoxEngineRuntime.checkNotInterrupted("PDF unlock interrupted before writing output")
                if (!outFile.isFile || outFile.length() <= 0L) {
                    throw IllegalStateException("Unlocked PDF staging file is missing or empty")
                }
                val bytesWritten = operation.openInputStream(outFile).use { input ->
                    val bufferedOut = BufferedOutputStream(outputStream, COPY_BUFFER_BYTES)
                    val written = PdfBoxEngineRuntime.copyStreamInterruptibly(input, bufferedOut)
                    bufferedOut.flush()
                    written
                }
                if (bytesWritten <= 0L) {
                    throw IllegalStateException("Zero bytes written for unlocked PDF")
                }
                unlockReport = PdfUnlockReport(
                    backend = backend,
                    bytesWritten = bytesWritten,
                    sourceScheme = info.scheme,
                    authenticatedAsOwner = info.permissions?.isOwnerAuthenticated,
                    sourcePermissions = info.permissions
                )
            } finally {
                operation.close()
            }
        }
        return when (loadResult) {
            is ProductionPdfResult.Success -> ProductionPdfResult.Success(unlockReport!!, backend)
            is ProductionPdfResult.Failure -> loadResult
            is ProductionPdfResult.UnsupportedOperation -> loadResult
        }
    }

    companion object {
        const val DEFAULT_SCRATCH_SUBDIR = "pdfbox_pilot"
        private const val COPY_BUFFER_BYTES = 16 * 1024
    }
}
