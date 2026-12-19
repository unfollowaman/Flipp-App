package com.example.pdfprototype

import android.graphics.Bitmap

/**
 * Isolated JNI boundary contract & honest placeholder adapter for QPDF 12.x (Apache-2.0).
 *
 * IMPORTANT: No native `libflipp_qpdf_jni.so` binary is bundled in `:pdf-engine-prototype` or `:app`
 * during Phase 3, and Android NDK/CMake is absent in this container environment.
 * All operations therefore return [PdfEngineResult.BackendUnavailable] honestly instead of
 * fabricating simulated results.
 */
class QpdfPrototypeAdapter : PdfEngineAdapter {

    override val engineId: PdfEngineId = PdfEngineId.QPDF

    val isNativeLibraryLoaded: Boolean = tryLoadNativeLibrary()

    override val capabilities: Map<PdfOperation, CapabilitySupport> = mapOf(
        PdfOperation.INSPECT to CapabilitySupport.NOT_VERIFIED,
        PdfOperation.RENDER_PAGE to CapabilitySupport.UNSUPPORTED,
        PdfOperation.EXTRACT_TEXT to CapabilitySupport.UNSUPPORTED,
        PdfOperation.MERGE to CapabilitySupport.NOT_VERIFIED,
        PdfOperation.SPLIT to CapabilitySupport.NOT_VERIFIED,
        PdfOperation.DELETE_PAGES to CapabilitySupport.NOT_VERIFIED,
        PdfOperation.REORDER_PAGES to CapabilitySupport.NOT_VERIFIED,
        PdfOperation.PROTECT_AES256 to CapabilitySupport.NOT_VERIFIED,
        PdfOperation.UNLOCK to CapabilitySupport.NOT_VERIFIED,
        PdfOperation.COMPRESS_LOSSLESS to CapabilitySupport.NOT_VERIFIED
    )

    private fun unavailable(op: PdfOperation): PdfEngineResult.BackendUnavailable =
        PdfEngineResult.BackendUnavailable(
            engineId = engineId,
            reason = "Native library 'flipp_qpdf_jni' is not bundled or verified on Android ART " +
                "(operation=$op). NDK cross-compile and 16 KB device dlopen test are required before enabling."
        )

    override fun inspect(input: PdfInput, password: PasswordCredential?): PdfEngineResult<PdfDocumentMetadata> =
        unavailable(PdfOperation.INSPECT)

    override fun renderPage(
        input: PdfInput,
        pageIndex: Int,
        maxEdgePx: Int,
        password: PasswordCredential?
    ): PdfEngineResult<Bitmap> =
        PdfEngineResult.UnsupportedOperation(
            engineId,
            PdfOperation.RENDER_PAGE,
            "QPDF is a structural PDF engine and does not rasterize pages."
        )

    override fun extractText(input: PdfInput, password: PasswordCredential?): PdfEngineResult<String> =
        PdfEngineResult.UnsupportedOperation(
            engineId,
            PdfOperation.EXTRACT_TEXT,
            "QPDF does not provide a layout-aware text extraction engine."
        )

    override fun merge(inputs: List<PdfInput>, output: PdfOutputSink): PdfEngineResult<Long> =
        unavailable(PdfOperation.MERGE)

    override fun split(
        input: PdfInput,
        startPageOneBased: Int,
        endPageOneBased: Int,
        output: PdfOutputSink
    ): PdfEngineResult<Long> =
        unavailable(PdfOperation.SPLIT)

    override fun deletePages(
        input: PdfInput,
        pagesToDeleteOneBased: Set<Int>,
        output: PdfOutputSink
    ): PdfEngineResult<Long> =
        unavailable(PdfOperation.DELETE_PAGES)

    override fun protectAes256(
        input: PdfInput,
        password: PasswordCredential,
        output: PdfOutputSink
    ): PdfEngineResult<Long> =
        unavailable(PdfOperation.PROTECT_AES256)

    override fun unlock(
        input: PdfInput,
        password: PasswordCredential,
        output: PdfOutputSink
    ): PdfEngineResult<Long> =
        unavailable(PdfOperation.UNLOCK)

    override fun compressLossless(input: PdfInput, output: PdfOutputSink): PdfEngineResult<Long> =
        unavailable(PdfOperation.COMPRESS_LOSSLESS)

    companion object {
        private const val LIB_NAME = "flipp_qpdf_jni"

        private fun tryLoadNativeLibrary(): Boolean = try {
            System.loadLibrary(LIB_NAME)
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
