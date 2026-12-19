package com.example.pdfengine

/**
 * Production pilot feature-flag configuration for Phase 4B.1.
 *
 * The PdfBox-Android pilot MUST remain disabled by default ([DEFAULT_PDFBOX_PILOT_ENABLED] = false)
 * with no user-facing experimental toggle exposed in normal UI screens.
 */
data class PdfEnginePilotFlags(
    val pdfBoxPilotEnabled: Boolean = DEFAULT_PDFBOX_PILOT_ENABLED,
    val allowedPilotOperations: Set<PilotPdfOperation> = APPROVED_PHASE_4B1_OPERATIONS
) {
    companion object {
        const val DEFAULT_PDFBOX_PILOT_ENABLED: Boolean = false

        val APPROVED_PHASE_4B1_OPERATIONS: Set<PilotPdfOperation> = setOf(
            PilotPdfOperation.INSPECT_METADATA,
            PilotPdfOperation.EXTRACT_TEXT
        )

        /** Default production flags: pilot strictly disabled, routing exclusively to iTextG. */
        val PRODUCTION_DEFAULT = PdfEnginePilotFlags()
    }
}

/**
 * Explicit, observable backend selector enforcing the Phase 4B.1 pilot flag.
 */
object PdfEnginePilotSelector {
    fun selectBackend(
        operation: PilotPdfOperation,
        flags: PdfEnginePilotFlags = PdfEnginePilotFlags.PRODUCTION_DEFAULT
    ): ProductionPdfBackend = if (
        flags.pdfBoxPilotEnabled && operation in flags.allowedPilotOperations
    ) {
        ProductionPdfBackend.PDFBOX_ANDROID
    } else {
        ProductionPdfBackend.ITEXTG
    }
}
