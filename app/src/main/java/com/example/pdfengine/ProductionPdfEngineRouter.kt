package com.example.pdfengine

import android.content.Context
import android.net.Uri

/**
 * Explicit, observable router enforcing Phase 4B.1 pilot gating with zero silent fallback.
 *
 * When [flags].pdfBoxPilotEnabled is `false` (the production default), every approved operation
 * executes on [ItextGProductionAdapter] and [PdfBoxProductionAdapter] is never initialized.
 * When explicitly enabled, only operations listed in [PdfEnginePilotFlags.allowedPilotOperations]
 * run on [PdfBoxProductionAdapter]. Failures are returned directly with the originating backend ID.
 */
class ProductionPdfEngineRouter(
    val flags: PdfEnginePilotFlags = PdfEnginePilotFlags.PRODUCTION_DEFAULT,
    private val itextAdapter: PilotPdfEngineAdapter = ItextGProductionAdapter(),
    private val pdfBoxAdapter: PilotPdfEngineAdapter = PdfBoxProductionAdapter()
) {
    fun resolveBackend(operation: PilotPdfOperation): ProductionPdfBackend =
        PdfEnginePilotSelector.selectBackend(operation, flags)

    fun resolveUnlockBackend(): ProductionPdfBackend =
        PdfEnginePilotSelector.selectUnlockBackend(flags)

    private fun adapterFor(operation: PilotPdfOperation): PilotPdfEngineAdapter =
        when (resolveBackend(operation)) {
            ProductionPdfBackend.ITEXTG -> itextAdapter
            ProductionPdfBackend.PDFBOX_ANDROID -> pdfBoxAdapter
        }

    private fun unlockAdapter(): PilotPdfEngineAdapter =
        when (resolveUnlockBackend()) {
            ProductionPdfBackend.ITEXTG -> itextAdapter
            ProductionPdfBackend.PDFBOX_ANDROID -> pdfBoxAdapter
        }

    fun inspectMetadata(
        context: Context,
        pdfUri: Uri,
        password: PilotPasswordCredential? = null
    ): ProductionPdfResult<PdfInspectionMetadata> =
        adapterFor(PilotPdfOperation.INSPECT_METADATA).inspectMetadata(context, pdfUri, password)

    fun extractText(
        context: Context,
        pdfUri: Uri,
        password: PilotPasswordCredential? = null
    ): ProductionPdfResult<String> =
        adapterFor(PilotPdfOperation.EXTRACT_TEXT).extractText(context, pdfUri, password)

    fun inspectEncryption(
        context: Context,
        pdfUri: Uri,
        password: PilotPasswordCredential? = null
    ): ProductionPdfResult<PdfEncryptionInfo> =
        adapterFor(PilotPdfOperation.INSPECT_METADATA).inspectEncryption(context, pdfUri, password)

    /**
     * Routes unlocking exclusively via [PdfEnginePilotFlags.pdfBoxR6UnlockPilotEnabled]
     * (completely independent of metadata/text pilot flags), with zero silent fallback.
     */
    fun unlockPdf(
        context: Context,
        pdfUri: Uri,
        password: PilotPasswordCredential?,
        outputStream: java.io.OutputStream
    ): ProductionPdfResult<PdfUnlockReport> =
        unlockAdapter().unlockPdf(context, pdfUri, password, outputStream)

    /**
     * Explicitly rejects non-pilot operations (compression, merge, split, delete, reorder,
     * protect, signing, stamping, authoring) without silent backend fallback.
     */
    fun rejectUnsupportedOperation(operationName: String): ProductionPdfResult.UnsupportedOperation {
        val activeBackend = if (flags.pdfBoxPilotEnabled) {
            ProductionPdfBackend.PDFBOX_ANDROID
        } else {
            ProductionPdfBackend.ITEXTG
        }
        return ProductionPdfResult.UnsupportedOperation(
            backend = activeBackend,
            operationName = operationName
        )
    }
}
