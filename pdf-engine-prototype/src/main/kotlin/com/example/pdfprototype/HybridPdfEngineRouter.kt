package com.example.pdfprototype

import android.graphics.Bitmap

/**
 * Deterministic, explicit capability-based router for the Phase 3 Hybrid PDF Architecture.
 *
 * Design guarantees:
 * - Zero silent fallback to a different engine when an assigned backend fails or is unavailable.
 * - Explicit routing policy table per [PdfOperation] so routing behavior is inspectable & testable.
 * - Every error surfaces the exact [PdfEngineId] responsible.
 */
class HybridPdfEngineRouter(
    private val engines: Map<PdfEngineId, PdfEngineAdapter>,
    val routingPolicy: Map<PdfOperation, PdfEngineId>
) {
    fun resolveEngine(operation: PdfOperation): PdfEngineResult<PdfEngineAdapter> {
        val selectedId = routingPolicy[operation]
            ?: return PdfEngineResult.UnsupportedOperation(
                engineId = PdfEngineId.ITEXTG,
                operation = operation,
                reason = "No routing policy registered for $operation."
            )
        val adapter = engines[selectedId]
            ?: return PdfEngineResult.BackendUnavailable(
                engineId = selectedId,
                reason = "Engine $selectedId is not registered in router."
            )
        val support = adapter.capabilities[operation] ?: CapabilitySupport.UNSUPPORTED
        if (support == CapabilitySupport.UNSUPPORTED) {
            return PdfEngineResult.UnsupportedOperation(
                engineId = selectedId,
                operation = operation,
                reason = "Engine $selectedId declares $operation UNSUPPORTED."
            )
        }
        return PdfEngineResult.Success(adapter)
    }

    fun inspect(input: PdfInput, password: PasswordCredential? = null): PdfEngineResult<PdfDocumentMetadata> =
        when (val resolved = resolveEngine(PdfOperation.INSPECT)) {
            is PdfEngineResult.Success -> resolved.value.inspect(input, password)
            is PdfEngineResult.UnsupportedOperation -> resolved
            is PdfEngineResult.BackendUnavailable -> resolved
            else -> error("Unexpected resolve result")
        }

    fun renderPage(
        input: PdfInput,
        pageIndex: Int,
        maxEdgePx: Int = 1024,
        password: PasswordCredential? = null
    ): PdfEngineResult<Bitmap> =
        when (val resolved = resolveEngine(PdfOperation.RENDER_PAGE)) {
            is PdfEngineResult.Success -> resolved.value.renderPage(input, pageIndex, maxEdgePx, password)
            is PdfEngineResult.UnsupportedOperation -> resolved
            is PdfEngineResult.BackendUnavailable -> resolved
            else -> error("Unexpected resolve result")
        }

    fun extractText(input: PdfInput, password: PasswordCredential? = null): PdfEngineResult<String> =
        when (val resolved = resolveEngine(PdfOperation.EXTRACT_TEXT)) {
            is PdfEngineResult.Success -> resolved.value.extractText(input, password)
            is PdfEngineResult.UnsupportedOperation -> resolved
            is PdfEngineResult.BackendUnavailable -> resolved
            else -> error("Unexpected resolve result")
        }

    fun merge(inputs: List<PdfInput>, output: PdfOutputSink): PdfEngineResult<Long> =
        when (val resolved = resolveEngine(PdfOperation.MERGE)) {
            is PdfEngineResult.Success -> resolved.value.merge(inputs, output)
            is PdfEngineResult.UnsupportedOperation -> resolved
            is PdfEngineResult.BackendUnavailable -> resolved
            else -> error("Unexpected resolve result")
        }

    fun split(
        input: PdfInput,
        startPageOneBased: Int,
        endPageOneBased: Int,
        output: PdfOutputSink
    ): PdfEngineResult<Long> =
        when (val resolved = resolveEngine(PdfOperation.SPLIT)) {
            is PdfEngineResult.Success -> resolved.value.split(input, startPageOneBased, endPageOneBased, output)
            is PdfEngineResult.UnsupportedOperation -> resolved
            is PdfEngineResult.BackendUnavailable -> resolved
            else -> error("Unexpected resolve result")
        }

    fun deletePages(
        input: PdfInput,
        pagesToDeleteOneBased: Set<Int>,
        output: PdfOutputSink
    ): PdfEngineResult<Long> =
        when (val resolved = resolveEngine(PdfOperation.DELETE_PAGES)) {
            is PdfEngineResult.Success -> resolved.value.deletePages(input, pagesToDeleteOneBased, output)
            is PdfEngineResult.UnsupportedOperation -> resolved
            is PdfEngineResult.BackendUnavailable -> resolved
            else -> error("Unexpected resolve result")
        }

    fun protectAes256(
        input: PdfInput,
        password: PasswordCredential,
        output: PdfOutputSink
    ): PdfEngineResult<Long> =
        when (val resolved = resolveEngine(PdfOperation.PROTECT_AES256)) {
            is PdfEngineResult.Success -> resolved.value.protectAes256(input, password, output)
            is PdfEngineResult.UnsupportedOperation -> resolved
            is PdfEngineResult.BackendUnavailable -> resolved
            else -> error("Unexpected resolve result")
        }

    fun unlock(
        input: PdfInput,
        password: PasswordCredential,
        output: PdfOutputSink
    ): PdfEngineResult<Long> =
        when (val resolved = resolveEngine(PdfOperation.UNLOCK)) {
            is PdfEngineResult.Success -> resolved.value.unlock(input, password, output)
            is PdfEngineResult.UnsupportedOperation -> resolved
            is PdfEngineResult.BackendUnavailable -> resolved
            else -> error("Unexpected resolve result")
        }

    fun compressLossless(input: PdfInput, output: PdfOutputSink): PdfEngineResult<Long> =
        when (val resolved = resolveEngine(PdfOperation.COMPRESS_LOSSLESS)) {
            is PdfEngineResult.Success -> resolved.value.compressLossless(input, output)
            is PdfEngineResult.UnsupportedOperation -> resolved
            is PdfEngineResult.BackendUnavailable -> resolved
            else -> error("Unexpected resolve result")
        }

    companion object {
        /**
         * Recommended long-term hybrid routing once QPDF native runtime passes Phase 4 device gates.
         */
        val TARGET_HYBRID_POLICY: Map<PdfOperation, PdfEngineId> = mapOf(
            PdfOperation.RENDER_PAGE to PdfEngineId.PDF_RENDERER,
            PdfOperation.INSPECT to PdfEngineId.PDFBOX_ANDROID,
            PdfOperation.EXTRACT_TEXT to PdfEngineId.PDFBOX_ANDROID,
            PdfOperation.MERGE to PdfEngineId.QPDF,
            PdfOperation.SPLIT to PdfEngineId.QPDF,
            PdfOperation.DELETE_PAGES to PdfEngineId.QPDF,
            PdfOperation.REORDER_PAGES to PdfEngineId.QPDF,
            PdfOperation.PROTECT_AES256 to PdfEngineId.QPDF,
            PdfOperation.UNLOCK to PdfEngineId.QPDF,
            PdfOperation.COMPRESS_LOSSLESS to PdfEngineId.QPDF
        )

        /**
         * Interim pure-JVM/ART policy available today without NDK packaging (retains iTextG only for lossless ObjStm compression).
         */
        val INTERIM_NO_NDK_POLICY: Map<PdfOperation, PdfEngineId> = mapOf(
            PdfOperation.RENDER_PAGE to PdfEngineId.PDF_RENDERER,
            PdfOperation.INSPECT to PdfEngineId.PDFBOX_ANDROID,
            PdfOperation.EXTRACT_TEXT to PdfEngineId.PDFBOX_ANDROID,
            PdfOperation.MERGE to PdfEngineId.PDFBOX_ANDROID,
            PdfOperation.SPLIT to PdfEngineId.PDFBOX_ANDROID,
            PdfOperation.DELETE_PAGES to PdfEngineId.PDFBOX_ANDROID,
            PdfOperation.REORDER_PAGES to PdfEngineId.PDFBOX_ANDROID,
            PdfOperation.PROTECT_AES256 to PdfEngineId.PDFBOX_ANDROID,
            PdfOperation.UNLOCK to PdfEngineId.PDFBOX_ANDROID,
            PdfOperation.COMPRESS_LOSSLESS to PdfEngineId.ITEXTG
        )
    }
}
