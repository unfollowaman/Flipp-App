package com.example.pdfprototype

import android.graphics.Bitmap
import com.itextpdf.text.Document
import com.itextpdf.text.exceptions.BadPasswordException
import com.itextpdf.text.exceptions.InvalidPdfException
import com.itextpdf.text.pdf.PdfCopy
import com.itextpdf.text.pdf.PdfDictionary
import com.itextpdf.text.pdf.PdfName
import com.itextpdf.text.pdf.PdfReader
import com.itextpdf.text.pdf.PdfStamper
import com.itextpdf.text.pdf.PdfWriter
import com.itextpdf.text.pdf.parser.PdfTextExtractor
import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import java.io.OutputStream

/**
 * Isolated baseline adapter wrapping `com.itextpdf:itextg:5.5.10` for fair side-by-side
 * Phase 3 benchmarking against PdfBox-Android and Android PdfRenderer.
 *
 * Intentionally avoids mutating global static `PdfReader.unethicalreading`.
 */
class ItextGPrototypeAdapter : PdfEngineAdapter {

    override val engineId: PdfEngineId = PdfEngineId.ITEXTG

    override val capabilities: Map<PdfOperation, CapabilitySupport> = mapOf(
        PdfOperation.INSPECT to CapabilitySupport.FULLY_SUPPORTED,
        PdfOperation.RENDER_PAGE to CapabilitySupport.UNSUPPORTED,
        PdfOperation.EXTRACT_TEXT to CapabilitySupport.FULLY_SUPPORTED,
        PdfOperation.MERGE to CapabilitySupport.FULLY_SUPPORTED,
        PdfOperation.SPLIT to CapabilitySupport.FULLY_SUPPORTED,
        PdfOperation.DELETE_PAGES to CapabilitySupport.FULLY_SUPPORTED,
        PdfOperation.REORDER_PAGES to CapabilitySupport.FULLY_SUPPORTED,
        PdfOperation.PROTECT_AES256 to CapabilitySupport.PARTIALLY_SUPPORTED, // Emits AES-256 R=5 only; cannot read R=6
        PdfOperation.UNLOCK to CapabilitySupport.PARTIALLY_SUPPORTED,         // Cannot unlock R=6 PDFs
        PdfOperation.COMPRESS_LOSSLESS to CapabilitySupport.FULLY_SUPPORTED
    )

    private fun openReader(
        input: PdfInput,
        password: PasswordCredential?
    ): PdfEngineResult<PdfReader> {
        val file = input.requireExistingFile()
            ?: return PdfEngineResult.InvalidDocument(engineId, "Input file is missing or empty.")
        return try {
            val reader = FileInputStream(file).use { stream ->
                if (password != null) {
                    password.useUtf8Bytes { pwBytes -> PdfReader(stream, pwBytes) }
                } else {
                    PdfReader(stream)
                }
            }
            PdfEngineResult.Success(reader)
        } catch (_: BadPasswordException) {
            if (password == null) {
                PdfEngineResult.EncryptedInputRequired(engineId, "PDF requires a password.")
            } else {
                PdfEngineResult.WrongPassword(engineId)
            }
        } catch (e: InvalidPdfException) {
            PdfEngineResult.InvalidDocument(engineId, e.message ?: "Invalid or unsupported PDF (e.g., R=6).")
        } catch (e: Exception) {
            PdfEngineResult.IoFailure(engineId, "iTextG open failed: ${e.javaClass.simpleName}")
        }
    }

    override fun inspect(
        input: PdfInput,
        password: PasswordCredential?
    ): PdfEngineResult<PdfDocumentMetadata> {
        val readerResult = openReader(input, password)
        if (readerResult is PdfEngineResult.Failure) return readerResult
        val reader = (readerResult as PdfEngineResult.Success).value
        return try {
            val encryptDict: PdfDictionary? = PdfReader.getPdfObject(reader.trailer.get(PdfName.ENCRYPT)) as? PdfDictionary
            val encVersion = encryptDict?.getAsNumber(PdfName.V)?.intValue()
                ?: if (reader.isEncrypted && reader.cryptoMode == PdfWriter.ENCRYPTION_AES_256) 5 else null
            val encRevision = encryptDict?.getAsNumber(PdfName.R)?.intValue()
                ?: if (reader.isEncrypted && reader.cryptoMode == PdfWriter.ENCRYPTION_AES_256) 5 else null
            val info = reader.info
            val pages = (1..reader.numberOfPages).map { p ->
                val media = reader.getPageSize(p)
                val crop = reader.getCropBox(p) ?: media
                PdfPageInfo(
                    zeroBasedIndex = p - 1,
                    mediaWidthPt = media.width,
                    mediaHeightPt = media.height,
                    cropWidthPt = crop.width,
                    cropHeightPt = crop.height,
                    rotationDegrees = reader.getPageRotation(p)
                )
            }
            PdfEngineResult.Success(
                PdfDocumentMetadata(
                    engineId = engineId,
                    pageCount = reader.numberOfPages,
                    pdfVersion = "1.${reader.pdfVersion}",
                    isEncrypted = reader.isEncrypted,
                    encryptionRevision = encRevision,
                    encryptionVersion = encVersion,
                    title = info["Title"],
                    producer = info["Producer"],
                    pages = pages
                )
            )
        } finally {
            reader.close()
        }
    }

    override fun renderPage(
        input: PdfInput,
        pageIndex: Int,
        maxEdgePx: Int,
        password: PasswordCredential?
    ): PdfEngineResult<Bitmap> =
        PdfEngineResult.UnsupportedOperation(
            engineId,
            PdfOperation.RENDER_PAGE,
            "iTextG has no PDF page rasterizer."
        )

    override fun extractText(
        input: PdfInput,
        password: PasswordCredential?
    ): PdfEngineResult<String> {
        val readerResult = openReader(input, password)
        if (readerResult is PdfEngineResult.Failure) return readerResult
        val reader = (readerResult as PdfEngineResult.Success).value
        return try {
            val sb = StringBuilder()
            for (p in 1..reader.numberOfPages) {
                val pageText = PdfTextExtractor.getTextFromPage(reader, p)
                if (!pageText.isNullOrBlank()) {
                    if (sb.isNotEmpty()) sb.append("\n\n")
                    sb.append(pageText.trim())
                }
            }
            PdfEngineResult.Success(sb.toString())
        } catch (e: Exception) {
            PdfEngineResult.InvalidDocument(engineId, "Text extraction failed: ${e.javaClass.simpleName}")
        } finally {
            reader.close()
        }
    }

    override fun merge(inputs: List<PdfInput>, output: PdfOutputSink): PdfEngineResult<Long> {
        if (inputs.isEmpty()) {
            return PdfEngineResult.InvalidDocument(engineId, "No inputs provided for merge.")
        }
        return try {
            val counter = CountingOutputStream(output.openOutputStream().buffered())
            val doc = Document()
            val copy = PdfCopy(doc, counter)
            doc.open()
            try {
                for (inp in inputs) {
                    val rr = openReader(inp, null)
                    if (rr is PdfEngineResult.Failure) {
                        return rr
                    }
                    val reader = (rr as PdfEngineResult.Success).value
                    try {
                        for (p in 1..reader.numberOfPages) {
                            copy.addPage(copy.getImportedPage(reader, p))
                        }
                        copy.freeReader(reader)
                    } finally {
                        reader.close()
                    }
                }
                doc.close()
                copy.close()
                counter.flush()
                PdfEngineResult.Success(counter.count)
            } finally {
                runCatching { if (doc.isOpen) doc.close() }
                runCatching { copy.close() }
                runCatching { counter.close() }
            }
        } catch (e: Exception) {
            PdfEngineResult.IoFailure(engineId, "Merge failed: ${e.javaClass.simpleName}")
        }
    }

    override fun split(
        input: PdfInput,
        startPageOneBased: Int,
        endPageOneBased: Int,
        output: PdfOutputSink
    ): PdfEngineResult<Long> {
        val rr = openReader(input, null)
        if (rr is PdfEngineResult.Failure) return rr
        val reader = (rr as PdfEngineResult.Success).value
        return try {
            if (startPageOneBased < 1 || endPageOneBased > reader.numberOfPages || startPageOneBased > endPageOneBased) {
                return PdfEngineResult.InvalidDocument(engineId, "Invalid split range $startPageOneBased..$endPageOneBased.")
            }
            val counter = CountingOutputStream(output.openOutputStream().buffered())
            val doc = Document()
            val copy = PdfCopy(doc, counter)
            doc.open()
            try {
                for (p in startPageOneBased..endPageOneBased) {
                    copy.addPage(copy.getImportedPage(reader, p))
                }
                doc.close()
                copy.close()
                counter.flush()
                PdfEngineResult.Success(counter.count)
            } finally {
                runCatching { if (doc.isOpen) doc.close() }
                runCatching { copy.close() }
                runCatching { counter.close() }
            }
        } finally {
            reader.close()
        }
    }

    override fun deletePages(
        input: PdfInput,
        pagesToDeleteOneBased: Set<Int>,
        output: PdfOutputSink
    ): PdfEngineResult<Long> {
        val rr = openReader(input, null)
        if (rr is PdfEngineResult.Failure) return rr
        val reader = (rr as PdfEngineResult.Success).value
        return try {
            val keep = (1..reader.numberOfPages).filter { it !in pagesToDeleteOneBased }
            if (keep.isEmpty()) {
                return PdfEngineResult.InvalidDocument(engineId, "Cannot delete all pages.")
            }
            val counter = CountingOutputStream(output.openOutputStream().buffered())
            val doc = Document()
            val copy = PdfCopy(doc, counter)
            doc.open()
            try {
                for (p in keep) {
                    copy.addPage(copy.getImportedPage(reader, p))
                }
                doc.close()
                copy.close()
                counter.flush()
                PdfEngineResult.Success(counter.count)
            } finally {
                runCatching { if (doc.isOpen) doc.close() }
                runCatching { copy.close() }
                runCatching { counter.close() }
            }
        } finally {
            reader.close()
        }
    }

    override fun protectAes256(
        input: PdfInput,
        password: PasswordCredential,
        output: PdfOutputSink
    ): PdfEngineResult<Long> {
        val rr = openReader(input, null)
        if (rr is PdfEngineResult.Failure) return rr
        val reader = (rr as PdfEngineResult.Success).value
        return try {
            val counter = CountingOutputStream(output.openOutputStream().buffered())
            val stamper = PdfStamper(reader, counter)
            try {
                password.useUtf8Bytes { pwBytes ->
                    stamper.setEncryption(
                        pwBytes,
                        pwBytes,
                        PdfWriter.ALLOW_PRINTING or PdfWriter.ALLOW_COPY,
                        PdfWriter.ENCRYPTION_AES_256
                    )
                }
                stamper.close()
                counter.flush()
                PdfEngineResult.Success(counter.count)
            } finally {
                runCatching { stamper.close() }
                runCatching { counter.close() }
            }
        } catch (e: Exception) {
            PdfEngineResult.IoFailure(engineId, "Protect failed: ${e.javaClass.simpleName}")
        } finally {
            reader.close()
        }
    }

    override fun unlock(
        input: PdfInput,
        password: PasswordCredential,
        output: PdfOutputSink
    ): PdfEngineResult<Long> {
        val rr = openReader(input, password)
        if (rr is PdfEngineResult.Failure) return rr
        val reader = (rr as PdfEngineResult.Success).value
        return try {
            val counter = CountingOutputStream(output.openOutputStream().buffered())
            val stamper = PdfStamper(reader, counter)
            try {
                stamper.close()
                counter.flush()
                PdfEngineResult.Success(counter.count)
            } finally {
                runCatching { stamper.close() }
                runCatching { counter.close() }
            }
        } catch (e: Exception) {
            PdfEngineResult.IoFailure(engineId, "Unlock failed: ${e.javaClass.simpleName}")
        } finally {
            reader.close()
        }
    }

    override fun compressLossless(
        input: PdfInput,
        output: PdfOutputSink
    ): PdfEngineResult<Long> {
        val rr = openReader(input, null)
        if (rr is PdfEngineResult.Failure) return rr
        val reader = (rr as PdfEngineResult.Success).value
        return try {
            val counter = CountingOutputStream(output.openOutputStream().buffered())
            val stamper = PdfStamper(reader, counter)
            try {
                stamper.setFullCompression()
                stamper.writer.compressionLevel = 9
                stamper.close()
                counter.flush()
                PdfEngineResult.Success(counter.count)
            } finally {
                runCatching { stamper.close() }
                runCatching { counter.close() }
            }
        } catch (e: Exception) {
            PdfEngineResult.IoFailure(engineId, "Compress failed: ${e.javaClass.simpleName}")
        } finally {
            reader.close()
        }
    }
}

internal class CountingOutputStream(private val delegate: OutputStream) : OutputStream() {
    var count: Long = 0L
        private set

    override fun write(b: Int) {
        delegate.write(b)
        count++
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        delegate.write(b, off, len)
        count += len.toLong()
    }

    override fun flush() = delegate.flush()
    override fun close() = delegate.close()
}
