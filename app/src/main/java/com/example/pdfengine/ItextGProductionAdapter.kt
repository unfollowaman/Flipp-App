package com.example.pdfengine

import android.content.Context
import android.net.Uri
import com.example.PdfErrorMapper
import com.example.PdfOperationError
import com.itextpdf.text.pdf.PdfDictionary
import com.itextpdf.text.pdf.PdfName
import com.itextpdf.text.pdf.PdfReader
import com.itextpdf.text.pdf.PdfWriter
import com.itextpdf.text.pdf.parser.PdfTextExtractor
import kotlinx.coroutines.CancellationException

/**
 * Thin read-only iTextG 5.5.10 adapter implementing [PilotPdfEngineAdapter] for
 * default-off routing and side-by-side Phase 4B baseline comparison.
 *
 * Does NOT replace or rewrite existing `PdfUtils` production methods.
 */
class ItextGProductionAdapter : PilotPdfEngineAdapter {

    override val backend: ProductionPdfBackend = ProductionPdfBackend.ITEXTG

    private fun openReader(
        context: Context,
        pdfUri: Uri,
        password: PilotPasswordCredential?
    ): ProductionPdfResult<PdfReader> {
        val stream = try {
            context.contentResolver.openInputStream(pdfUri)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return ProductionPdfResult.Failure(
                error = PdfErrorMapper.fromThrowable(e, passwordWasProvided = password != null && !password.isEmpty),
                backend = backend
            )
        } ?: return ProductionPdfResult.Failure(PdfOperationError.CorruptedDocument, backend)

        return try {
            val reader = stream.use { input ->
                if (password != null && !password.isEmpty) {
                    password.useUtf8Bytes { pwBytes -> PdfReader(input, pwBytes) }
                } else {
                    PdfReader(input)
                }
            }
            ProductionPdfResult.Success(reader, backend)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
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

        val reader = (readerResult as ProductionPdfResult.Success).value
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
            reader.close()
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

        val reader = (readerResult as ProductionPdfResult.Success).value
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
            reader.close()
        }
    }
}
