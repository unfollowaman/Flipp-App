package com.example.pdfengine

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import com.example.PdfErrorMapper
import com.example.PdfOperationError
import com.example.ScratchFileManager
import com.example.ScratchOperation
import com.itextpdf.text.pdf.PdfDictionary
import com.itextpdf.text.pdf.PdfName
import com.itextpdf.text.pdf.PdfReader
import com.itextpdf.text.pdf.PdfStamper
import com.itextpdf.text.pdf.PdfWriter
import com.itextpdf.text.pdf.parser.PdfTextExtractor
import kotlinx.coroutines.CancellationException
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileNotFoundException
import java.io.OutputStream

/**
 * Thin read-only iTextG 5.5.10 adapter implementing [PilotPdfEngineAdapter] for
 * default-off routing and side-by-side Phase 4B baseline comparison.
 *
 * Does NOT replace or rewrite existing `PdfUtils` production methods.
 */
class ItextGProductionAdapter : PilotPdfEngineAdapter {

    override val backend: ProductionPdfBackend = ProductionPdfBackend.ITEXTG

    private class StagedPdfReader(
        val reader: PdfReader,
        private val stagingOperation: ScratchOperation?
    ) : Closeable {
        override fun close() {
            try {
                reader.close()
            } finally {
                stagingOperation?.close()
            }
        }
    }

    private fun openReader(
        context: Context,
        pdfUri: Uri,
        password: PilotPasswordCredential?
    ): ProductionPdfResult<StagedPdfReader> {
        if (Thread.currentThread().isInterrupted) {
            throw CancellationException("PDF read interrupted before opening input stream")
        }
        val localFile = if (ContentResolver.SCHEME_FILE.equals(pdfUri.scheme, ignoreCase = true)) {
            pdfUri.path?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.isFile }
        } else {
            null
        }
        if (localFile != null) {
            return try {
                val reader = if (password != null && !password.isEmpty) {
                    password.useUtf8Bytes { pwBytes -> PdfReader(localFile.absolutePath, pwBytes) }
                } else {
                    PdfReader(localFile.absolutePath)
                }
                ProductionPdfResult.Success(StagedPdfReader(reader, null), backend)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ProductionPdfResult.Failure(
                    error = PdfErrorMapper.fromThrowable(e, passwordWasProvided = password != null && !password.isEmpty),
                    backend = backend
                )
            }
        }

        val stream = try {
            context.contentResolver.openInputStream(pdfUri)
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            return ProductionPdfResult.Failure(PdfOperationError.PermissionDenied, backend)
        } catch (e: FileNotFoundException) {
            return ProductionPdfResult.Failure(PdfOperationError.ProcessingFailure(cause = e), backend)
        } catch (e: Exception) {
            return ProductionPdfResult.Failure(
                error = PdfErrorMapper.fromThrowable(e, passwordWasProvided = password != null && !password.isEmpty),
                backend = backend
            )
        } ?: return ProductionPdfResult.Failure(PdfOperationError.CorruptedDocument, backend)

        var stagingOperation: ScratchOperation? = null
        return try {
            stagingOperation = ScratchFileManager.beginOperation(context.cacheDir)
            val stagedFile = stagingOperation.createTempFile("pilot_in_", ".pdf")
            stream.use { input ->
                stagingOperation.openOutputStream(stagedFile).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (Thread.currentThread().isInterrupted) {
                            throw CancellationException("PDF read interrupted while staging")
                        }
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                    }
                    out.flush()
                }
            }
            if (Thread.currentThread().isInterrupted) {
                throw CancellationException("PDF read interrupted before parsing")
            }
            val reader = if (password != null && !password.isEmpty) {
                password.useUtf8Bytes { pwBytes -> PdfReader(stagedFile.absolutePath, pwBytes) }
            } else {
                PdfReader(stagedFile.absolutePath)
            }
            ProductionPdfResult.Success(StagedPdfReader(reader, stagingOperation), backend)
        } catch (e: CancellationException) {
            stagingOperation?.close()
            throw e
        } catch (e: Exception) {
            stagingOperation?.close()
            ProductionPdfResult.Failure(
                error = PdfErrorMapper.fromThrowable(e, passwordWasProvided = password != null && !password.isEmpty),
                backend = backend
            )
        }
    }

    override fun inspectMetadata(
        context: Context,
        pdfUri: Uri,
        password: PilotPasswordCredential?
    ): ProductionPdfResult<PdfInspectionMetadata> {
        val readerResult = openReader(context, pdfUri, password)
        if (readerResult is ProductionPdfResult.Failure) return readerResult
        if (readerResult is ProductionPdfResult.UnsupportedOperation) return readerResult

        val staged = (readerResult as ProductionPdfResult.Success).value
        val reader = staged.reader
        return try {
            val encryptDict = PdfReader.getPdfObject(reader.trailer.get(PdfName.ENCRYPT)) as? PdfDictionary
            val encVersion = encryptDict?.getAsNumber(PdfName.V)?.intValue()
                ?: if (reader.isEncrypted && reader.cryptoMode == PdfWriter.ENCRYPTION_AES_256) 5 else null
            val encRevision = encryptDict?.getAsNumber(PdfName.R)?.intValue()
                ?: if (reader.isEncrypted && reader.cryptoMode == PdfWriter.ENCRYPTION_AES_256) 5 else null
            val info: Map<String, String> = try {
                reader.info ?: emptyMap()
            } catch (_: Exception) {
                emptyMap()
            }
            val hasSignatures = try {
                reader.acroFields?.signatureNames?.isNotEmpty() == true
            } catch (_: Exception) {
                false
            }
            val pages = (1..reader.numberOfPages).map { p ->
                val media = reader.getPageSize(p)
                val crop = reader.getCropBox(p) ?: media
                PdfPageMetadata(
                    zeroBasedIndex = p - 1,
                    mediaWidthPt = media.width,
                    mediaHeightPt = media.height,
                    cropWidthPt = crop.width,
                    cropHeightPt = crop.height,
                    rotationDegrees = reader.getPageRotation(p)
                )
            }
            ProductionPdfResult.Success(
                value = PdfInspectionMetadata(
                    backend = backend,
                    pageCount = reader.numberOfPages,
                    pdfVersion = "1.${reader.pdfVersion}",
                    isEncrypted = reader.isEncrypted,
                    encryptionVersion = encVersion,
                    encryptionRevision = encRevision,
                    title = info["Title"]?.trim()?.takeIf { it.isNotEmpty() },
                    author = info["Author"]?.trim()?.takeIf { it.isNotEmpty() },
                    subject = info["Subject"]?.trim()?.takeIf { it.isNotEmpty() },
                    creator = info["Creator"]?.trim()?.takeIf { it.isNotEmpty() },
                    producer = info["Producer"]?.trim()?.takeIf { it.isNotEmpty() },
                    hasDigitalSignatures = hasSignatures,
                    pages = pages
                ),
                backend = backend
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ProductionPdfResult.Failure(
                error = PdfErrorMapper.fromThrowable(e, passwordWasProvided = password != null && !password.isEmpty),
                backend = backend
            )
        } finally {
            staged.close()
        }
    }

    override fun extractText(
        context: Context,
        pdfUri: Uri,
        password: PilotPasswordCredential?
    ): ProductionPdfResult<String> {
        val readerResult = openReader(context, pdfUri, password)
        if (readerResult is ProductionPdfResult.Failure) return readerResult
        if (readerResult is ProductionPdfResult.UnsupportedOperation) return readerResult

        val staged = (readerResult as ProductionPdfResult.Success).value
        val reader = staged.reader
        return try {
            val sb = StringBuilder()
            for (p in 1..reader.numberOfPages) {
                val pageText = PdfTextExtractor.getTextFromPage(reader, p)
                if (!pageText.isNullOrBlank()) {
                    if (sb.isNotEmpty()) sb.append("\n\n")
                    sb.append(pageText.trim())
                }
            }
            ProductionPdfResult.Success(sb.toString(), backend)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ProductionPdfResult.Failure(
                error = PdfErrorMapper.fromThrowable(e, passwordWasProvided = password != null && !password.isEmpty),
                backend = backend
            )
        } finally {
            staged.close()
        }
    }

    private fun resolveCryptFilterMethod(encryptDict: PdfDictionary?, filterRefName: PdfName?): String? {
        if (encryptDict == null || filterRefName == null) return null
        val cfDict = PdfReader.getPdfObject(encryptDict.get(PdfName.CF)) as? PdfDictionary ?: return null
        val entry = PdfReader.getPdfObject(cfDict.get(filterRefName)) as? PdfDictionary ?: return null
        val cfm = entry.getAsName(PdfName.CFM) ?: return null
        return PdfName.decodeName(cfm.toString())
    }

    private fun readEncryptionInfo(reader: PdfReader): PdfEncryptionInfo {
        val isEncrypted = reader.isEncrypted
        val encryptDict = if (isEncrypted) {
            PdfReader.getPdfObject(reader.trailer.get(PdfName.ENCRYPT)) as? PdfDictionary
        } else {
            null
        }
        val filter = encryptDict?.getAsName(PdfName.FILTER)?.let { PdfName.decodeName(it.toString()) }
            ?: if (isEncrypted && reader.cryptoMode >= 0) "Standard" else null
        // iTextG 5.5.10 removes /Encrypt from trailer after decrypting; fall back to cryptoMode
        // only when the dictionary is absent. iTextG 5.5.10 rejects R=6 during PdfReader init,
        // so cryptoMode == ENCRYPTION_AES_256 on an opened reader corresponds strictly to V=5/R=5.
        val encVersion = encryptDict?.getAsNumber(PdfName.V)?.intValue() ?: if (isEncrypted) {
            when (reader.cryptoMode) {
                PdfWriter.STANDARD_ENCRYPTION_40 -> 1
                PdfWriter.STANDARD_ENCRYPTION_128 -> 2
                PdfWriter.ENCRYPTION_AES_128 -> 4
                PdfWriter.ENCRYPTION_AES_256 -> 5
                else -> null
            }
        } else null
        val encRevision = encryptDict?.getAsNumber(PdfName.R)?.intValue() ?: if (isEncrypted) {
            when (reader.cryptoMode) {
                PdfWriter.STANDARD_ENCRYPTION_40 -> 2
                PdfWriter.STANDARD_ENCRYPTION_128 -> 3
                PdfWriter.ENCRYPTION_AES_128 -> 4
                PdfWriter.ENCRYPTION_AES_256 -> 5
                else -> null
            }
        } else null
        val keyLengthBits = encryptDict?.getAsNumber(PdfName.LENGTH)?.intValue() ?: when (encVersion) {
            1 -> 40
            2, 4 -> 128
            5 -> 256
            else -> null
        }
        val fallbackCfm = if (encryptDict == null && isEncrypted) {
            when (reader.cryptoMode) {
                PdfWriter.ENCRYPTION_AES_128 -> "AESV2"
                PdfWriter.ENCRYPTION_AES_256 -> "AESV3"
                else -> null
            }
        } else null
        val streamCryptoFilter = resolveCryptFilterMethod(encryptDict, encryptDict?.getAsName(PdfName.STMF)) ?: fallbackCfm
        val stringCryptoFilter = resolveCryptFilterMethod(encryptDict, encryptDict?.getAsName(PdfName.STRF)) ?: fallbackCfm

        val scheme = classifyEncryptionScheme(
            isEncrypted = isEncrypted,
            filter = filter,
            version = encVersion,
            revision = encRevision,
            keyLengthBits = keyLengthBits,
            streamCryptoFilter = streamCryptoFilter,
            stringCryptoFilter = stringCryptoFilter
        )
        val permissions = if (isEncrypted) {
            val isOwner = reader.isOpenedWithFullPermissions
            val perms = reader.permissions
            PdfPermissionSnapshot(
                isOwnerAuthenticated = isOwner,
                canPrint = isOwner || (perms and PdfWriter.ALLOW_PRINTING.toLong()) != 0L,
                canExtractContent = isOwner || (perms and PdfWriter.ALLOW_COPY.toLong()) != 0L,
                canExtractForAccessibility = isOwner || (perms and PdfWriter.ALLOW_SCREENREADERS.toLong()) != 0L,
                canModify = isOwner || (perms and PdfWriter.ALLOW_MODIFY_CONTENTS.toLong()) != 0L,
                canModifyAnnotations = isOwner || (perms and PdfWriter.ALLOW_MODIFY_ANNOTATIONS.toLong()) != 0L
            )
        } else {
            null
        }
        return PdfEncryptionInfo(
            backend = backend,
            isEncrypted = isEncrypted,
            scheme = scheme,
            filter = filter,
            version = encVersion,
            revision = encRevision,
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
    ): ProductionPdfResult<PdfEncryptionInfo> {
        val readerResult = openReader(context, pdfUri, password)
        if (readerResult is ProductionPdfResult.Failure) return readerResult
        if (readerResult is ProductionPdfResult.UnsupportedOperation) return readerResult

        val staged = (readerResult as ProductionPdfResult.Success).value
        val reader = staged.reader
        return try {
            ProductionPdfResult.Success(readEncryptionInfo(reader), backend)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ProductionPdfResult.Failure(
                error = PdfErrorMapper.fromThrowable(e, passwordWasProvided = password != null && !password.isEmpty),
                backend = backend
            )
        } finally {
            staged.close()
        }
    }

    override fun unlockPdf(
        context: Context,
        pdfUri: Uri,
        password: PilotPasswordCredential?,
        outputStream: OutputStream
    ): ProductionPdfResult<PdfUnlockReport> {
        val passwordProvided = password != null && !password.isEmpty
        if (Thread.currentThread().isInterrupted) {
            throw CancellationException("PDF unlock interrupted before opening source")
        }
        val readerResult = openReader(context, pdfUri, password)
        if (readerResult is ProductionPdfResult.Failure) return readerResult
        if (readerResult is ProductionPdfResult.UnsupportedOperation) return readerResult

        val staged = (readerResult as ProductionPdfResult.Success).value
        val reader = staged.reader
        val outOperation = ScratchFileManager.beginOperation(context.cacheDir)
        return try {
            if (Thread.currentThread().isInterrupted) {
                throw CancellationException("PDF unlock interrupted before decryption")
            }
            val encryptionInfo = readEncryptionInfo(reader)
            // Stage output to a scratch file first so failed/empty writes never corrupt caller OutputStream or spike heap.
            val stagedOutFile = outOperation.createTempFile("pilot_unlock_", ".pdf")
            outOperation.openOutputStream(stagedOutFile).use { rawOut ->
                val bufferedOut = BufferedOutputStream(rawOut, 64 * 1024)
                val stamper = PdfStamper(reader, bufferedOut)
                stamper.close()
                bufferedOut.flush()
            }
            if (Thread.currentThread().isInterrupted) {
                throw CancellationException("PDF unlock interrupted before writing output")
            }
            val writtenBytes = stagedOutFile.length()
            if (writtenBytes <= 0L) {
                return ProductionPdfResult.Failure(
                    error = PdfOperationError.ProcessingFailure(
                        cause = IllegalStateException("Unlocked PDF output file is empty")
                    ),
                    backend = backend
                )
            }
            try {
                val bufferedTarget = BufferedOutputStream(outputStream, 64 * 1024)
                outOperation.openInputStream(stagedOutFile).use { input ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (Thread.currentThread().isInterrupted) {
                            throw CancellationException("PDF unlock interrupted while streaming output")
                        }
                        val n = input.read(buf)
                        if (n <= 0) break
                        bufferedTarget.write(buf, 0, n)
                    }
                }
                bufferedTarget.flush()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return ProductionPdfResult.Failure(
                    error = PdfOperationError.ProcessingFailure(cause = e),
                    backend = backend
                )
            }
            ProductionPdfResult.Success(
                value = PdfUnlockReport(
                    backend = backend,
                    bytesWritten = writtenBytes,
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
                error = PdfErrorMapper.fromThrowable(e, passwordWasProvided = passwordProvided),
                backend = backend
            )
        } finally {
            outOperation.close()
            staged.close()
        }
    }
}
