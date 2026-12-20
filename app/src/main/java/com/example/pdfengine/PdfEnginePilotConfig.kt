package com.example.pdfengine

/**
 * Production pilot feature-flag configuration for Phase 4B.
 *
 * Both pilots MUST remain disabled by default:
 * - [DEFAULT_PDFBOX_PILOT_ENABLED] = `false` (Phase 4B.1/4B.2 read-only metadata & text extraction)
 * - [DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED] = `false` (Phase 4B.3 AES-256 R=5/R=6 unlocking)
 * with no user-facing experimental toggle exposed in normal UI screens.
 */
data class PdfEnginePilotFlags(
    val pdfBoxPilotEnabled: Boolean = DEFAULT_PDFBOX_PILOT_ENABLED,
    val allowedPilotOperations: Set<PilotPdfOperation> = APPROVED_PHASE_4B1_OPERATIONS,
    val pdfBoxR6UnlockPilotEnabled: Boolean = DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED
) {
    companion object {
        const val DEFAULT_PDFBOX_PILOT_ENABLED: Boolean = false
        const val DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED: Boolean = false

        val APPROVED_PHASE_4B1_OPERATIONS: Set<PilotPdfOperation> = setOf(
            PilotPdfOperation.INSPECT_METADATA,
            PilotPdfOperation.EXTRACT_TEXT
        )

        /** Default production flags: all pilots strictly disabled, routing exclusively to iTextG. */
        val PRODUCTION_DEFAULT = PdfEnginePilotFlags()
    }
}

/**
 * Explicit, observable backend selector enforcing independent Phase 4B pilot flags.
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

    /**
     * Independent selector for Phase 4B.3 AES-256 unlocking.
     * Deliberately ignores [PdfEnginePilotFlags.pdfBoxPilotEnabled] so read-only and unlock pilots
     * are gated separately with zero silent cross-coupling.
     */
    fun selectUnlockBackend(
        flags: PdfEnginePilotFlags = PdfEnginePilotFlags.PRODUCTION_DEFAULT
    ): ProductionPdfBackend = if (flags.pdfBoxR6UnlockPilotEnabled) {
        ProductionPdfBackend.PDFBOX_ANDROID
    } else {
        ProductionPdfBackend.ITEXTG
    }
}
