package com.example.pdfprototype

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.IOException

/**
 * Isolated prototype adapter for Android's built-in [PdfRenderer] (Apache-2.0 AOSP / PDFium).
 * Demonstrates native rendering strengths and explicitly reports unsupported editing/crypto ops.
 */
class PdfRendererAdapter : PdfEngineAdapter {

    override val engineId: PdfEngineId = PdfEngineId.PDF_RENDERER

    override val capabilities: Map<PdfOperation, CapabilitySupport> = mapOf(
        PdfOperation.INSPECT to CapabilitySupport.PARTIALLY_SUPPORTED,
        PdfOperation.RENDER_PAGE to CapabilitySupport.FULLY_SUPPORTED,
        PdfOperation.EXTRACT_TEXT to CapabilitySupport.UNSUPPORTED,
        PdfOperation.MERGE to CapabilitySupport.UNSUPPORTED,
        PdfOperation.SPLIT to CapabilitySupport.UNSUPPORTED,
        PdfOperation.DELETE_PAGES to CapabilitySupport.UNSUPPORTED,
        PdfOperation.REORDER_PAGES to CapabilitySupport.UNSUPPORTED,
        PdfOperation.PROTECT_AES256 to CapabilitySupport.UNSUPPORTED,
        PdfOperation.UNLOCK to CapabilitySupport.UNSUPPORTED,
        PdfOperation.COMPRESS_LOSSLESS to CapabilitySupport.UNSUPPORTED
    )

    override fun inspect(
        input: PdfInput,
        password: PasswordCredential?
    ): PdfEngineResult<PdfDocumentMetadata> {
        val file = input.requireExistingFile()
            ?: return PdfEngineResult.InvalidDocument(engineId, "Input file is missing or empty.")

        return try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val pages = (0 until renderer.pageCount).map { idx ->
                        renderer.openPage(idx).use { page ->
                            PdfPageInfo(
                                zeroBasedIndex = idx,
                                mediaWidthPt = page.width.toFloat(),
                                mediaHeightPt = page.height.toFloat(),
                                cropWidthPt = page.width.toFloat(),
                                cropHeightPt = page.height.toFloat(),
                                // Platform PdfRenderer pre-applies /Rotate into width/height and exposes no raw rotation value on API 26-34.
                                rotationDegrees = 0
                            )
                        }
                    }
                    PdfEngineResult.Success(
                        PdfDocumentMetadata(
                            engineId = engineId,
                            pageCount = renderer.pageCount,
                            pdfVersion = null,
                            isEncrypted = false,
                            encryptionRevision = null,
                            encryptionVersion = null,
                            title = null,
                            producer = null,
                            pages = pages
                        )
                    )
                }
            }
        } catch (_: SecurityException) {
            PdfEngineResult.EncryptedInputRequired(
                engineId,
                "Android PdfRenderer (API 26+) cannot decrypt password-protected PDFs."
            )
        } catch (e: IOException) {
            PdfEngineResult.InvalidDocument(engineId, "PdfRenderer failed: ${e.javaClass.simpleName}")
        } catch (e: Exception) {
            PdfEngineResult.IoFailure(engineId, "PdfRenderer error: ${e.javaClass.simpleName}")
        }
    }

    override fun renderPage(
        input: PdfInput,
        pageIndex: Int,
        maxEdgePx: Int,
        password: PasswordCredential?
    ): PdfEngineResult<Bitmap> {
        val file = input.requireExistingFile()
            ?: return PdfEngineResult.InvalidDocument(engineId, "Input file is missing or empty.")

        return try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (pageIndex !in 0 until renderer.pageCount) {
                        return PdfEngineResult.InvalidDocument(
                            engineId,
                            "Page index $pageIndex out of bounds (0 until ${renderer.pageCount})."
                        )
                    }
                    renderer.openPage(pageIndex).use { page ->
                        val (w, h) = computeBoundedDimensions(
                            page.width.toFloat(),
                            page.height.toFloat(),
                            maxEdgePx.coerceIn(64, 4096)
                        )
                        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        try {
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            PdfEngineResult.Success(bitmap)
                        } catch (t: Throwable) {
                            if (!bitmap.isRecycled) bitmap.recycle()
                            throw t
                        }
                    }
                }
            }
        } catch (_: SecurityException) {
            PdfEngineResult.EncryptedInputRequired(
                engineId,
                "PdfRenderer cannot render password-protected PDFs without prior decryption."
            )
        } catch (e: Exception) {
            PdfEngineResult.InvalidDocument(engineId, "Render failed: ${e.javaClass.simpleName}")
        }
    }

    override fun extractText(input: PdfInput, password: PasswordCredential?): PdfEngineResult<String> =
        PdfEngineResult.UnsupportedOperation(
            engineId,
            PdfOperation.EXTRACT_TEXT,
            "PdfRenderer has no text extraction API on minSdk 26."
        )

    override fun merge(inputs: List<PdfInput>, output: PdfOutputSink): PdfEngineResult<Long> =
        PdfEngineResult.UnsupportedOperation(
            engineId,
            PdfOperation.MERGE,
            "PdfRenderer is rendering-only."
        )

    override fun split(
        input: PdfInput,
        startPageOneBased: Int,
        endPageOneBased: Int,
        output: PdfOutputSink
    ): PdfEngineResult<Long> =
        PdfEngineResult.UnsupportedOperation(
            engineId,
            PdfOperation.SPLIT,
            "PdfRenderer is rendering-only."
        )

    override fun deletePages(
        input: PdfInput,
        pagesToDeleteOneBased: Set<Int>,
        output: PdfOutputSink
    ): PdfEngineResult<Long> =
        PdfEngineResult.UnsupportedOperation(
            engineId,
            PdfOperation.DELETE_PAGES,
            "PdfRenderer is rendering-only."
        )

    override fun protectAes256(
        input: PdfInput,
        password: PasswordCredential,
        output: PdfOutputSink
    ): PdfEngineResult<Long> =
        PdfEngineResult.UnsupportedOperation(
            engineId,
            PdfOperation.PROTECT_AES256,
            "PdfRenderer cannot write or encrypt PDFs."
        )

    override fun unlock(
        input: PdfInput,
        password: PasswordCredential,
        output: PdfOutputSink
    ): PdfEngineResult<Long> =
        PdfEngineResult.UnsupportedOperation(
            engineId,
            PdfOperation.UNLOCK,
            "PdfRenderer cannot decrypt or rewrite PDFs."
        )

    override fun compressLossless(input: PdfInput, output: PdfOutputSink): PdfEngineResult<Long> =
        PdfEngineResult.UnsupportedOperation(
            engineId,
            PdfOperation.COMPRESS_LOSSLESS,
            "PdfRenderer cannot rewrite or compress PDFs."
        )
}
