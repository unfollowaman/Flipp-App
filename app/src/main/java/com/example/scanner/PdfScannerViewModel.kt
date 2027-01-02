package com.example.scanner

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.AppLogger
import com.example.FileUtils
import com.example.PagePoint
import com.example.PdfStroke
import com.example.ScratchFileManager
import com.example.ScratchOperation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

data class PreparedExportResult(
    val format: ScannerExportFormat,
    val displayFileName: String,
    val primaryFile: File,
    val primaryMimeType: String,
    val individualImages: List<ExportedImagePage> = emptyList(),
    val pageCount: Int,
    val isSearchable: Boolean = false
)

data class PdfScannerUiState(
    val step: ScannerStep = ScannerStep.CAMERA,
    val pages: List<ScannedPage> = emptyList(),
    val activePageId: String? = null,
    val replacingPageId: String? = null,
    val flashMode: ScannerFlashMode = ScannerFlashMode.OFF,
    val autoCaptureEnabled: Boolean = true,
    val liveDetectedQuad: DocumentQuad? = null,
    val autoCaptureProgress: Float = 0f,
    val documentName: String = ScannerPdfEngine.defaultBaseName(1),
    val exportFormat: ScannerExportFormat = ScannerExportFormat.PDF,
    val makeSearchablePdf: Boolean = false,
    val isBusy: Boolean = false,
    val busyMessage: String = "",
    val progressFraction: Float? = null,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val preparedExport: PreparedExportResult? = null,
    val activeAnnotationTool: AnnotationTool = AnnotationTool.PEN,
    val activePenColor: Int = ScannerPenPalette.INK_BLACK,
    val activePenWidthRatio: Float = 0.012f,
    val showDiscardDialog: Boolean = false,
    val pendingDeletePageId: String? = null,
    val editOriginalBitmap: Bitmap? = null,
    val editPreviewBitmap: Bitmap? = null,
    val previewAppliedAdjustments: ImageAdjustments = ImageAdjustments(),
    val thumbnails: Map<String, Bitmap> = emptyMap()
) {
    val activePage: ScannedPage?
        get() = pages.firstOrNull { it.id == activePageId } ?: pages.lastOrNull()

    val hasUnsavedPages: Boolean
        get() = pages.isNotEmpty()
}

/**
 * MVVM ViewModel coordinating Flipp's offline PDF Scanner workflow:
 * Camera Capture -> Stage A Page Edit -> Stage B Multi-Page Review -> Annotate -> Export & Share.
 * Survives configuration changes and owns all session scratch files for automatic privacy cleanup.
 */
class PdfScannerViewModel @JvmOverloads constructor(
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val previewDebounceMs: Long = 100L
) : ViewModel() {

    private data class OriginalSourceKey(
        val pageId: String,
        val source: ScannedPageSource
    )

    private data class WarpedBaseKey(
        val pageId: String,
        val source: ScannedPageSource,
        val cropQuad: DocumentQuad,
        val rotationDegrees: Int
    )

    private var sequenceCounter: Int =
        (savedStateHandle.get<Int>(KEY_SEQUENCE_COUNTER) ?: 1).coerceAtLeast(1)

    private val _uiState = MutableStateFlow(restoreInitialState())
    val uiState: StateFlow<PdfScannerUiState> = _uiState.asStateFlow()

    private var applicationContext: Context? = null
    private var sessionOperation: ScratchOperation? = null
    private var previewRenderJob: Job? = null
    private val thumbnailJobs = mutableMapOf<String, Job>()
    private var importJob: Job? = null
    private var captureJob: Job? = null
    private var exportJob: Job? = null
    private var lastRetryAction: (() -> Unit)? = null

    private fun restoreInitialState(): PdfScannerUiState {
        val stepName = savedStateHandle.get<String>(KEY_STEP)
        val restoredStep = ScannerStep.entries.firstOrNull { it.name == stepName } ?: ScannerStep.CAMERA
        val flashName = savedStateHandle.get<String>(KEY_FLASH_MODE)
        val restoredFlash = ScannerFlashMode.entries.firstOrNull { it.name == flashName } ?: ScannerFlashMode.OFF
        val formatName = savedStateHandle.get<String>(KEY_EXPORT_FORMAT)
        val restoredFormat = ScannerExportFormat.entries.firstOrNull { it.name == formatName } ?: ScannerExportFormat.PDF
        val toolName = savedStateHandle.get<String>(KEY_ANNOTATION_TOOL)
        val restoredTool = AnnotationTool.entries.firstOrNull { it.name == toolName } ?: AnnotationTool.PEN
        val restoredDocName = savedStateHandle.get<String>(KEY_DOCUMENT_NAME)
            ?.takeIf { it.isNotBlank() }
            ?: ScannerPdfEngine.defaultBaseName(sequenceCounter)
        return PdfScannerUiState(
            step = restoredStep,
            activePageId = savedStateHandle.get<String>(KEY_ACTIVE_PAGE_ID),
            replacingPageId = savedStateHandle.get<String>(KEY_REPLACING_PAGE_ID),
            flashMode = restoredFlash,
            autoCaptureEnabled = savedStateHandle.get<Boolean>(KEY_AUTO_CAPTURE) ?: true,
            documentName = restoredDocName,
            exportFormat = restoredFormat,
            makeSearchablePdf = savedStateHandle.get<Boolean>(KEY_MAKE_SEARCHABLE) ?: false,
            activeAnnotationTool = restoredTool,
            activePenColor = savedStateHandle.get<Int>(KEY_PEN_COLOR) ?: ScannerPenPalette.INK_BLACK,
            activePenWidthRatio = (savedStateHandle.get<Float>(KEY_PEN_WIDTH_RATIO) ?: 0.012f)
                .coerceIn(0.004f, 0.05f)
        )
    }

    private fun persistState(state: PdfScannerUiState) {
        savedStateHandle[KEY_STEP] = state.step.name
        savedStateHandle[KEY_ACTIVE_PAGE_ID] = state.activePageId
        savedStateHandle[KEY_REPLACING_PAGE_ID] = state.replacingPageId
        savedStateHandle[KEY_FLASH_MODE] = state.flashMode.name
        savedStateHandle[KEY_AUTO_CAPTURE] = state.autoCaptureEnabled
        savedStateHandle[KEY_DOCUMENT_NAME] = state.documentName
        savedStateHandle[KEY_EXPORT_FORMAT] = state.exportFormat.name
        savedStateHandle[KEY_MAKE_SEARCHABLE] = state.makeSearchablePdf
        savedStateHandle[KEY_ANNOTATION_TOOL] = state.activeAnnotationTool.name
        savedStateHandle[KEY_PEN_COLOR] = state.activePenColor
        savedStateHandle[KEY_PEN_WIDTH_RATIO] = state.activePenWidthRatio
        savedStateHandle[KEY_SEQUENCE_COUNTER] = sequenceCounter
    }

    private inline fun updatePersistedState(transform: (PdfScannerUiState) -> PdfScannerUiState) {
        _uiState.update { prev ->
            transform(prev).also(::persistState)
        }
    }

    private var cachedOriginalKey: OriginalSourceKey? = null
    private var cachedOriginalBitmap: Bitmap? = null
    private var cachedWarpedKey: WarpedBaseKey? = null
    private var cachedWarpedBitmap: Bitmap? = null
    private val previewWorkspace = DocumentImageProcessor.PreviewWorkspace()

    internal var previewDiskDecodeCount: Int = 0
        private set
    internal var previewWarpCount: Int = 0
        private set
    internal var previewCpuEnhanceCount: Int = 0
        private set

    private val lock = Any()

    fun attachApplicationContext(context: Context) {
        if (applicationContext == null) {
            applicationContext = context.applicationContext
        }
    }

    fun cancelActiveWork() {
        importJob?.cancel()
        captureJob?.cancel()
        exportJob?.cancel()
        importJob = null
        captureJob = null
        exportJob = null
        _uiState.update {
            it.copy(
                isBusy = false,
                busyMessage = "",
                progressFraction = null,
                replacingPageId = if (it.step == ScannerStep.DOCUMENT_REVIEW) null else it.replacingPageId,
                statusMessage = "Operation cancelled."
            )
        }
    }

    fun ensureSessionOperation(cacheDir: File): ScratchOperation = synchronized(lock) {
        sessionOperation ?: ScratchFileManager.beginOperation(cacheDir).also {
            sessionOperation = it
        }
    }

    /**
     * Allocates a private temporary file inside the active scanner session for CameraX capture output.
     */
    fun createCameraCaptureFile(cacheDir: File): File {
        val op = ensureSessionOperation(cacheDir)
        return op.createTempFile("scan_cap_", ".jpg")
    }

    fun toggleFlashMode() {
        updatePersistedState { it.copy(flashMode = it.flashMode.next()) }
    }

    fun setAutoCaptureEnabled(enabled: Boolean) {
        updatePersistedState {
            it.copy(
                autoCaptureEnabled = enabled,
                autoCaptureProgress = if (enabled) it.autoCaptureProgress else 0f
            )
        }
    }

    fun updateLiveDetection(quad: DocumentQuad?, stabilityProgress: Float) {
        _uiState.update { state ->
            if (state.step != ScannerStep.CAMERA) return@update state
            state.copy(
                liveDetectedQuad = quad,
                autoCaptureProgress = if (state.autoCaptureEnabled) stabilityProgress else 0f
            )
        }
    }

    fun navigateToStep(step: ScannerStep, pageId: String? = null) {
        val current = _uiState.value
        val resolvedPageId = pageId ?: current.activePageId ?: current.pages.firstOrNull()?.id
        if (current.step == ScannerStep.PAGE_EDIT && step != ScannerStep.PAGE_EDIT) {
            current.activePage?.let { generateThumbnailAsync(it) }
        }
        updatePersistedState {
            it.copy(
                step = step,
                activePageId = resolvedPageId,
                errorMessage = null,
                statusMessage = null,
                preparedExport = if (step == ScannerStep.EXPORT) it.preparedExport else null
            )
        }
        if (step == ScannerStep.PAGE_EDIT || step == ScannerStep.PAGE_ANNOTATE) {
            val target = _uiState.value.pages.firstOrNull { it.id == resolvedPageId }
            if (target != null) {
                refreshActivePageBitmaps(target, reloadOriginal = (step == ScannerStep.PAGE_EDIT), debounceMs = 0L)
            }
        }
    }

    /**
     * Ingests a newly captured photo file from CameraX, runs automatic document boundary detection
     * off the main thread, and opens Stage A (Page Edit) so the user can verify/adjust boundaries.
     */
    fun onCameraPhotoCaptured(photoFile: File, initialQuadHint: DocumentQuad? = null) {
        val retry = { onCameraPhotoCaptured(photoFile, initialQuadHint) }
        lastRetryAction = retry
        captureJob?.cancel()
        captureJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    busyMessage = "Detecting document edges...",
                    errorMessage = null,
                    autoCaptureProgress = 0f
                )
            }
            try {
                if (!photoFile.isFile || photoFile.length() <= 0L) {
                    photoFile.delete()
                    throw IOException("Captured photo file is empty or missing.")
                }
                val detected = runInterruptible(computeDispatcher) {
                    val sample = DocumentImageProcessor.decodeBoundedImageFile(photoFile, 480)
                    try {
                        val found = if (sample != null) {
                            DocumentEdgeDetector.detectDocumentQuad(sample)
                        } else {
                            null
                        }
                        found ?: initialQuadHint ?: DocumentQuad.DEFAULT_INSET
                    } finally {
                        sample?.let { if (!it.isRecycled) it.recycle() }
                    }
                }
                val replacingId = _uiState.value.replacingPageId
                val pageNumber = _uiState.value.pages.size + 1
                val newPage = ScannedPage(
                    source = ScannedPageSource.ImageFile(photoFile),
                    detectedQuad = detected,
                    cropQuad = detected,
                    sourceLabel = "Scan $pageNumber"
                )
                insertOrReplacePage(newPage, replacingId, openEdit = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e(TAG, "Failed to process captured photo", e)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = "",
                        errorMessage = "Unable to process captured photo. Please try again."
                    )
                }
            }
        }
    }

    /**
     * Imports one or more user-selected PDFs or images via SAF / Photo Picker, copying them into the
     * private session scratch directory so original user files are never modified.
     */
    fun importDocuments(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val appContext = context.applicationContext
        attachApplicationContext(appContext)
        val retry = { importDocuments(appContext, uris) }
        lastRetryAction = retry

        importJob?.cancel()
        importJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    busyMessage = "Importing ${uris.size} ${if (uris.size == 1) "file" else "files"}...",
                    progressFraction = 0f,
                    errorMessage = null
                )
            }
            try {
                val op = ensureSessionOperation(appContext.cacheDir)
                val importedPages = mutableListOf<ScannedPage>()
                val warnings = mutableListOf<String>()

                runInterruptible(ioDispatcher) {
                    uris.forEachIndexed { idx, uri ->
                        if (Thread.currentThread().isInterrupted) {
                            throw CancellationException("Import cancelled")
                        }
                        val displayName = FileUtils.getFileName(appContext, uri)
                        val mime = appContext.contentResolver.getType(uri).orEmpty().lowercase()
                        val isPdf = mime == "application/pdf" || displayName.endsWith(".pdf", ignoreCase = true)

                        try {
                            if (isPdf) {
                                val copiedPdf = ScannerPdfEngine.copyUriToScratchFile(
                                    context = appContext,
                                    uri = uri,
                                    operation = op,
                                    prefix = "imp_pdf_",
                                    suffix = ".pdf"
                                )
                                val count = ScannerPdfEngine.validateAndCountPdfPages(copiedPdf)
                                for (p in 0 until count) {
                                    importedPages.add(
                                        ScannedPage(
                                            source = ScannedPageSource.ImportedPdfPage(
                                                pdfFile = copiedPdf,
                                                pageIndex = p,
                                                sourceName = displayName
                                            ),
                                            detectedQuad = DocumentQuad.FULL_FRAME,
                                            cropQuad = DocumentQuad.FULL_FRAME,
                                            sourceLabel = "$displayName (p.${p + 1})"
                                        )
                                    )
                                }
                            } else {
                                val ext = when {
                                    mime.contains("png") || displayName.endsWith(".png", true) -> ".png"
                                    mime.contains("webp") || displayName.endsWith(".webp", true) -> ".webp"
                                    else -> ".jpg"
                                }
                                val copiedImg = ScannerPdfEngine.copyUriToScratchFile(
                                    context = appContext,
                                    uri = uri,
                                    operation = op,
                                    prefix = "imp_img_",
                                    suffix = ext
                                )
                                val testBitmap = DocumentImageProcessor.decodeBoundedImageFile(copiedImg, 480)
                                    ?: throw IllegalArgumentException("'$displayName' could not be decoded as an image.")
                                val detected = try {
                                    DocumentEdgeDetector.detectDocumentQuad(testBitmap) ?: DocumentQuad.FULL_FRAME
                                } finally {
                                    testBitmap.recycle()
                                }
                                importedPages.add(
                                    ScannedPage(
                                        source = ScannedPageSource.ImageFile(copiedImg),
                                        detectedQuad = detected,
                                        cropQuad = DocumentQuad.FULL_FRAME,
                                        sourceLabel = displayName
                                    )
                                )
                            }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (itemError: Exception) {
                            AppLogger.w(TAG, "Skipped unreadable imported file", itemError)
                            warnings.add("Could not import '$displayName'.")
                        }

                        val ratio = ((idx + 1).toFloat() / uris.size.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                        _uiState.update { s ->
                            s.copy(progressFraction = maxOf(s.progressFraction ?: 0f, ratio))
                        }
                    }
                }

                if (importedPages.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyMessage = "",
                            progressFraction = null,
                            errorMessage = warnings.firstOrNull()
                                ?: "None of the selected files could be imported."
                        )
                    }
                    return@launch
                }

                val replacingId = _uiState.value.replacingPageId
                if (replacingId != null) {
                    val replacement = importedPages.first()
                    val extras = importedPages.drop(1)
                    _uiState.update { state ->
                        val idx = state.pages.indexOfFirst { it.id == replacingId }
                        val updatedList = if (idx >= 0) {
                            state.pages.toMutableList().apply {
                                set(idx, replacement)
                                if (extras.isNotEmpty()) addAll(idx + 1, extras)
                            }
                        } else {
                            state.pages + importedPages
                        }
                        state.copy(
                            pages = updatedList,
                            activePageId = replacement.id,
                            replacingPageId = null,
                            step = if (importedPages.size == 1 && replacement.source is ScannedPageSource.ImageFile) {
                                ScannerStep.PAGE_EDIT
                            } else {
                                ScannerStep.DOCUMENT_REVIEW
                            },
                            isBusy = false,
                            busyMessage = "",
                            progressFraction = null,
                            statusMessage = "Replaced page with ${importedPages.size} imported ${if (importedPages.size == 1) "page" else "pages"}.",
                            errorMessage = warnings.firstOrNull()
                        )
                    }
                    importedPages.forEach { generateThumbnailAsync(it) }
                    if (_uiState.value.step == ScannerStep.PAGE_EDIT) {
                        refreshActivePageBitmaps(replacement, reloadOriginal = true)
                    }
                } else {
                    val openSingleEdit = importedPages.size == 1 &&
                        importedPages.first().source is ScannedPageSource.ImageFile
                    _uiState.update { state ->
                        val updatedPages = state.pages + importedPages
                        state.copy(
                            pages = updatedPages,
                            activePageId = importedPages.first().id,
                            step = if (openSingleEdit) ScannerStep.PAGE_EDIT else ScannerStep.DOCUMENT_REVIEW,
                            isBusy = false,
                            busyMessage = "",
                            progressFraction = null,
                            statusMessage = "Imported ${importedPages.size} ${if (importedPages.size == 1) "page" else "pages"}.",
                            errorMessage = warnings.firstOrNull()
                        )
                    }
                    importedPages.forEach { generateThumbnailAsync(it) }
                    if (openSingleEdit) {
                        refreshActivePageBitmaps(importedPages.first(), reloadOriginal = true)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e(TAG, "Import failed", e)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = "",
                        progressFraction = null,
                        errorMessage = "Import failed. Check that the selected files are readable images or PDFs."
                    )
                }
            }
        }
    }

    /**
     * Direct page insertion helper used internally and by tests.
     */
    internal fun insertOrReplacePage(
        page: ScannedPage,
        replacingId: String?,
        openEdit: Boolean
    ) {
        updatePersistedState { state ->
            val updated = if (replacingId != null) {
                val idx = state.pages.indexOfFirst { it.id == replacingId }
                if (idx >= 0) {
                    state.pages.toMutableList().apply { set(idx, page) }
                } else {
                    state.pages + page
                }
            } else {
                state.pages + page
            }
            state.copy(
                pages = updated,
                activePageId = page.id,
                replacingPageId = null,
                step = if (openEdit) ScannerStep.PAGE_EDIT else ScannerStep.DOCUMENT_REVIEW,
                isBusy = false,
                busyMessage = "",
                progressFraction = null,
                preparedExport = null
            )
        }
        generateThumbnailAsync(page)
        if (openEdit) {
            refreshActivePageBitmaps(page, reloadOriginal = true)
        }
    }

    // --- Stage A: Individual Page Editing ---

    fun updateActivePageCropQuad(quad: DocumentQuad) {
        updateActivePage { it.copy(cropQuad = quad.clamped()) }
    }

    fun updateActivePageCorner(cornerIndex: Int, normalizedPoint: NormalizedPoint) {
        val current = _uiState.value.activePage ?: return
        val updatedQuad = current.cropQuad.withCornerUpdated(cornerIndex, normalizedPoint)
        if (updatedQuad != current.cropQuad) {
            updateActivePage { it.copy(cropQuad = updatedQuad) }
        }
    }

    fun applyAutoDetectedQuad() {
        val current = _uiState.value.activePage ?: return
        updateActivePage { it.copy(cropQuad = it.detectedQuad) }
    }

    fun applyFullFrameQuad() {
        updateActivePage { it.copy(cropQuad = DocumentQuad.FULL_FRAME) }
    }

    fun rotateActivePageClockwise() {
        updateActivePage { it.rotatedClockwise() }
    }

    fun updateActivePagePreset(preset: EnhancementPreset) {
        updateActivePage { page ->
            page.copy(adjustments = page.adjustments.copy(preset = preset))
        }
    }

    fun updateActivePageAdjustments(transform: (ImageAdjustments) -> ImageAdjustments) {
        updateActivePage { page ->
            page.copy(adjustments = transform(page.adjustments).normalized())
        }
    }

    fun revertActivePageToOriginal() {
        updateActivePage { it.revertedToOriginal() }
    }

    fun finishPageEditAndOpenReview() {
        val active = _uiState.value.activePage
        if (active != null) {
            generateThumbnailAsync(active)
        }
        _uiState.update {
            it.copy(
                step = ScannerStep.DOCUMENT_REVIEW,
                preparedExport = null
            )
        }
    }

    private fun updateActivePage(transform: (ScannedPage) -> ScannedPage) {
        val targetId = _uiState.value.activePageId ?: _uiState.value.pages.lastOrNull()?.id ?: return
        var beforePage: ScannedPage? = null
        var updatedPage: ScannedPage? = null
        _uiState.update { state ->
            val newPages = state.pages.map { page ->
                if (page.id == targetId) {
                    beforePage = page
                    transform(page).also { updatedPage = it }
                } else {
                    page
                }
            }
            state.copy(pages = newPages, preparedExport = null)
        }
        val prev = beforePage
        val next = updatedPage ?: return
        val geometryChanged = prev == null ||
            prev.cropQuad != next.cropQuad ||
            prev.normalizedRotation != next.normalizedRotation
        val presetOrResetChanged = prev == null ||
            prev.adjustments.preset != next.adjustments.preset ||
            next.adjustments.isDefault
        val debounceMs = if (geometryChanged || presetOrResetChanged) 0L else previewDebounceMs
        refreshActivePageBitmaps(next, reloadOriginal = false, debounceMs = debounceMs)
        if (_uiState.value.step != ScannerStep.PAGE_EDIT) {
            generateThumbnailAsync(next)
        }
    }

    // --- Stage B: Multi-Page Document Management ---

    fun movePage(fromIndex: Int, toIndex: Int) {
        _uiState.update { state ->
            if (fromIndex !in state.pages.indices || toIndex !in state.pages.indices || fromIndex == toIndex) {
                return@update state
            }
            val list = state.pages.toMutableList()
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)
            state.copy(pages = list, preparedExport = null)
        }
    }

    fun rotatePage(pageId: String) {
        var updated: ScannedPage? = null
        _uiState.update { state ->
            val list = state.pages.map { page ->
                if (page.id == pageId) {
                    page.rotatedClockwise().also { updated = it }
                } else {
                    page
                }
            }
            state.copy(pages = list, preparedExport = null)
        }
        updated?.let { generateThumbnailAsync(it) }
    }

    fun duplicatePage(pageId: String) {
        var duplicated: ScannedPage? = null
        _uiState.update { state ->
            val idx = state.pages.indexOfFirst { it.id == pageId }
            if (idx < 0) return@update state
            val original = state.pages[idx]
            val copyPage = original.copy(
                id = java.util.UUID.randomUUID().toString(),
                sourceLabel = "${original.sourceLabel} (Copy)"
            )
            duplicated = copyPage
            val list = state.pages.toMutableList().apply { add(idx + 1, copyPage) }
            state.copy(
                pages = list,
                activePageId = copyPage.id,
                preparedExport = null,
                statusMessage = "Page duplicated."
            )
        }
        duplicated?.let { generateThumbnailAsync(it) }
    }

    fun requestDeletePage(pageId: String) {
        _uiState.update { it.copy(pendingDeletePageId = pageId) }
    }

    fun dismissDeletePageDialog() {
        _uiState.update { it.copy(pendingDeletePageId = null) }
    }

    fun confirmDeletePage() {
        val pageId = _uiState.value.pendingDeletePageId ?: return
        deletePage(pageId)
    }

    fun deletePage(pageId: String) {
        synchronized(lock) {
            thumbnailJobs.remove(pageId)?.cancel()
        }
        _uiState.update { state ->
            val updated = state.pages.filterNot { it.id == pageId }
            val nextThumbnails = state.thumbnails - pageId
            val nextActive = when {
                updated.isEmpty() -> null
                state.activePageId == pageId -> updated.first().id
                else -> state.activePageId
            }
            state.copy(
                pages = updated,
                activePageId = nextActive,
                pendingDeletePageId = null,
                thumbnails = nextThumbnails,
                preparedExport = null,
                step = if (updated.isEmpty() && state.step != ScannerStep.CAMERA) {
                    ScannerStep.DOCUMENT_REVIEW
                } else {
                    state.step
                }
            )
        }
    }

    fun startReplacePageWithCamera(pageId: String) {
        _uiState.update {
            it.copy(
                replacingPageId = pageId,
                step = ScannerStep.CAMERA,
                errorMessage = null
            )
        }
    }

    fun setPendingReplacePageForImport(pageId: String?) {
        _uiState.update { it.copy(replacingPageId = pageId) }
    }

    fun openPageEditor(pageId: String) {
        navigateToStep(ScannerStep.PAGE_EDIT, pageId)
    }

    fun openPageAnnotator(pageId: String) {
        navigateToStep(ScannerStep.PAGE_ANNOTATE, pageId)
    }

    // --- Stage C: Freehand PDF / Page Annotation ---

    fun setAnnotationTool(tool: AnnotationTool) {
        updatePersistedState { it.copy(activeAnnotationTool = tool) }
    }

    fun setAnnotationColor(colorArgb: Int) {
        updatePersistedState {
            it.copy(
                activeAnnotationTool = AnnotationTool.PEN,
                activePenColor = colorArgb
            )
        }
    }

    fun setAnnotationWidthRatio(widthRatio: Float) {
        updatePersistedState { it.copy(activePenWidthRatio = widthRatio.coerceIn(0.004f, 0.05f)) }
    }

    fun addAnnotationStroke(stroke: PdfStroke) {
        updateActivePageAnnotations { it.addStroke(stroke) }
    }

    fun eraseAnnotationAt(point: PagePoint) {
        updateActivePageAnnotations { it.eraseNear(point) }
    }

    fun undoAnnotation() {
        updateActivePageAnnotations { it.undo() }
    }

    fun redoAnnotation() {
        updateActivePageAnnotations { it.redo() }
    }

    fun clearActivePageAnnotations() {
        updateActivePageAnnotations { it.clearAll() }
    }

    private fun updateActivePageAnnotations(transform: (ScannerPageAnnotations) -> ScannerPageAnnotations) {
        val targetId = _uiState.value.activePageId ?: return
        _uiState.update { state ->
            val updatedPages = state.pages.map { page ->
                if (page.id == targetId) {
                    page.copy(annotations = transform(page.annotations))
                } else {
                    page
                }
            }
            state.copy(pages = updatedPages, preparedExport = null)
        }
    }

    // --- Stage D: Export & Native Sharing ---

    fun updateDocumentName(name: String) {
        updatePersistedState { it.copy(documentName = name, preparedExport = null) }
    }

    fun setExportFormat(format: ScannerExportFormat) {
        updatePersistedState { it.copy(exportFormat = format, preparedExport = null) }
    }

    fun setMakeSearchablePdf(enabled: Boolean) {
        updatePersistedState { it.copy(makeSearchablePdf = enabled, preparedExport = null) }
    }

    fun prepareExport(cacheDir: File, onReady: ((PreparedExportResult) -> Unit)? = null) {
        val snapshot = _uiState.value
        if (snapshot.pages.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Add at least one scanned or imported page first.") }
            return
        }
        val expectedExtension = when {
            snapshot.exportFormat == ScannerExportFormat.PDF -> "pdf"
            snapshot.pages.size > 1 -> "zip"
            else -> snapshot.exportFormat.extension
        }
        val expectedName = ScannerPdfEngine.buildExportFileName(snapshot.documentName, expectedExtension)
        val cached = snapshot.preparedExport
        if (cached != null &&
            cached.format == snapshot.exportFormat &&
            cached.displayFileName == expectedName &&
            cached.pageCount == snapshot.pages.size &&
            cached.isSearchable == (snapshot.exportFormat == ScannerExportFormat.PDF && snapshot.makeSearchablePdf) &&
            cached.primaryFile.isFile &&
            cached.primaryFile.length() > 0L
        ) {
            onReady?.invoke(cached)
            return
        }

        val retry = { prepareExport(cacheDir, onReady) }
        lastRetryAction = retry
        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    busyMessage = "Preparing ${snapshot.exportFormat.label}...",
                    progressFraction = 0f,
                    errorMessage = null
                )
            }
            try {
                val op = ensureSessionOperation(cacheDir)
                val result = when (snapshot.exportFormat) {
                    ScannerExportFormat.PDF -> {
                        val displayName = ScannerPdfEngine.buildExportFileName(snapshot.documentName, "pdf")
                        val rawPdfFile = op.createTempFile("scan_export_", ".pdf")
                        val wantSearchable = snapshot.makeSearchablePdf
                        runInterruptible(ioDispatcher) {
                            op.openOutputStream(rawPdfFile).use { out ->
                                ScannerPdfEngine.exportToA4Pdf(
                                    pages = snapshot.pages,
                                    outputStream = out,
                                    onProgress = { done, total ->
                                        val maxWeight = if (wantSearchable) 0.50f else 1f
                                        val ratio = ((done.toFloat() / total.coerceAtLeast(1).toFloat()) * maxWeight)
                                            .coerceIn(0f, 1f)
                                        _uiState.update { s ->
                                            s.copy(progressFraction = maxOf(s.progressFraction ?: 0f, ratio))
                                        }
                                    }
                                )
                            }
                            if (!rawPdfFile.isFile || rawPdfFile.length() <= 0L) {
                                throw IOException("Generated PDF file is empty.")
                            }
                        }

                        var producedSearchable = false
                        val finalPdfFile = if (wantSearchable) {
                            val ocrContext = applicationContext
                            if (ocrContext != null) {
                                coroutineContext.ensureActive()
                                _uiState.update {
                                    it.copy(
                                        busyMessage = "Running offline OCR...",
                                        progressFraction = maxOf(it.progressFraction ?: 0f, 0.52f)
                                    )
                                }
                                val layers = ScannerPdfEngine.buildSearchableTextLayers(
                                    context = ocrContext,
                                    pages = snapshot.pages,
                                    computeDispatcher = computeDispatcher,
                                    onProgress = { done, total ->
                                        val ocrFraction = 0.52f + 0.38f * (done.toFloat() / total.coerceAtLeast(1).toFloat())
                                        _uiState.update { s ->
                                            s.copy(progressFraction = maxOf(s.progressFraction ?: 0f, ocrFraction.coerceIn(0f, 0.90f)))
                                        }
                                    }
                                )
                                val searchableFile = op.createTempFile("scan_searchable_", ".pdf")
                                runInterruptible(ioDispatcher) {
                                    ScannerPdfEngine.applySearchableTextLayersToPdf(
                                        sourcePdf = rawPdfFile,
                                        destinationPdf = searchableFile,
                                        layers = layers
                                    )
                                    if (!searchableFile.isFile || searchableFile.length() <= 0L) {
                                        throw IOException("Searchable PDF file is empty.")
                                    }
                                }
                                producedSearchable = true
                                searchableFile
                            } else {
                                rawPdfFile
                            }
                        } else {
                            rawPdfFile
                        }

                        PreparedExportResult(
                            format = ScannerExportFormat.PDF,
                            displayFileName = displayName,
                            primaryFile = finalPdfFile,
                            primaryMimeType = "application/pdf",
                            pageCount = snapshot.pages.size,
                            isSearchable = producedSearchable
                        )
                    }
                    ScannerExportFormat.JPG, ScannerExportFormat.PNG -> {
                        runInterruptible(ioDispatcher) {
                            val exportedImages = ScannerPdfEngine.exportPagesToImageFiles(
                                pages = snapshot.pages,
                                baseName = snapshot.documentName,
                                format = snapshot.exportFormat,
                                operation = op,
                                onProgress = { done, total ->
                                    val ratio = (done.toFloat() / total.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                                    _uiState.update { s ->
                                        s.copy(progressFraction = maxOf(s.progressFraction ?: 0f, ratio))
                                    }
                                }
                            )
                            if (exportedImages.size == 1) {
                                val single = exportedImages.first()
                                if (!single.file.isFile || single.file.length() <= 0L) {
                                    throw IOException("Generated image file is empty.")
                                }
                                PreparedExportResult(
                                    format = snapshot.exportFormat,
                                    displayFileName = single.fileName,
                                    primaryFile = single.file,
                                    primaryMimeType = single.mimeType,
                                    individualImages = exportedImages,
                                    pageCount = 1
                                )
                            } else {
                                val zipName = ScannerPdfEngine.buildExportFileName(snapshot.documentName, "zip")
                                val zipFile = op.createTempFile("scan_images_", ".zip")
                                op.openOutputStream(zipFile).use { out ->
                                    ScannerPdfEngine.packageImagesToZip(exportedImages, out)
                                }
                                if (!zipFile.isFile || zipFile.length() <= 0L) {
                                    throw IOException("Generated image ZIP archive is empty.")
                                }
                                PreparedExportResult(
                                    format = snapshot.exportFormat,
                                    displayFileName = zipName,
                                    primaryFile = zipFile,
                                    primaryMimeType = "application/zip",
                                    individualImages = exportedImages,
                                    pageCount = exportedImages.size
                                )
                            }
                        }
                    }
                }
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = "",
                        progressFraction = null,
                        preparedExport = result,
                        statusMessage = "Ready: ${result.displayFileName}"
                    )
                }
                onReady?.invoke(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: OutOfMemoryError) {
                AppLogger.e(TAG, "Low memory during scanner export", e)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = "",
                        progressFraction = null,
                        errorMessage = "Device memory is low. Try exporting fewer pages or JPG format."
                    )
                }
            } catch (e: Exception) {
                AppLogger.e(TAG, "Scanner export failed", e)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = "",
                        progressFraction = null,
                        errorMessage = "Export failed. Check available storage and retry."
                    )
                }
            }
        }
    }

    /**
     * Exports a single scanned page as an image file for immediate native Share Sheet sharing.
     */
    fun exportSinglePageToFile(
        cacheDir: File,
        pageId: String,
        format: ScannerExportFormat = ScannerExportFormat.JPG,
        onReady: (File, String) -> Unit
    ) {
        val page = _uiState.value.pages.firstOrNull { it.id == pageId } ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(isBusy = true, busyMessage = "Preparing page image...", errorMessage = null)
            }
            try {
                val op = ensureSessionOperation(cacheDir)
                val outFile = runInterruptible(ioDispatcher) {
                    val file = op.createTempFile("scan_single_", ".${format.extension}")
                    op.openOutputStream(file).use { out ->
                        ScannerPdfEngine.exportSinglePageImage(page, format, out)
                    }
                    if (!file.isFile || file.length() <= 0L) {
                        throw IOException("Generated page image is empty.")
                    }
                    file
                }
                _uiState.update { it.copy(isBusy = false, busyMessage = "") }
                onReady(outFile, format.mimeType)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e(TAG, "Single-page export failed", e)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = "",
                        errorMessage = "Could not prepare page image. Please try again."
                    )
                }
            }
        }
    }

    /**
     * Copies a prepared local export artifact to the SAF Uri chosen by the user.
     */
    fun saveExportToUri(context: Context, destinationUri: Uri, fileToCopy: File) {
        val appContext = context.applicationContext
        attachApplicationContext(appContext)
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyMessage = "Saving to device...", errorMessage = null) }
            try {
                if (!fileToCopy.isFile || fileToCopy.length() <= 0L) {
                    throw IOException("Prepared export file is no longer available. Please tap Save again.")
                }
                runInterruptible(ioDispatcher) {
                    val out = appContext.contentResolver.openOutputStream(destinationUri)
                        ?: throw IOException("Unable to open the selected save location.")
                    out.use { dst ->
                        val copied = fileToCopy.inputStream().use { src ->
                            src.copyTo(dst)
                        }
                        dst.flush()
                        if (copied <= 0L) {
                            throw IOException("No bytes were written to the selected save location.")
                        }
                    }
                }
                sequenceCounter += 1
                updatePersistedState {
                    it.copy(
                        isBusy = false,
                        busyMessage = "",
                        statusMessage = "Saved successfully to your device."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e(TAG, "Failed saving scanner export to SAF destination", e)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = "",
                        errorMessage = "Could not save file. Check storage space and retry."
                    )
                }
            }
        }
    }

    fun retryLastAction() {
        _uiState.update { it.copy(errorMessage = null) }
        lastRetryAction?.invoke()
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun requestDiscardConfirmation() {
        _uiState.update { it.copy(showDiscardDialog = true) }
    }

    fun dismissDiscardConfirmation() {
        _uiState.update { it.copy(showDiscardDialog = false) }
    }

    /**
     * Purges all temporary scratch files and resets the scanner session cleanly.
     */
    fun resetSession() {
        previewRenderJob?.cancel()
        importJob?.cancel()
        captureJob?.cancel()
        exportJob?.cancel()
        synchronized(lock) {
            thumbnailJobs.values.forEach { it.cancel() }
            thumbnailJobs.clear()
        }
        val resetUi = PdfScannerUiState(
            documentName = ScannerPdfEngine.defaultBaseName(sequenceCounter)
        )
        _uiState.value = resetUi
        persistState(resetUi)
        cachedOriginalKey = null
        cachedOriginalBitmap = null
        cachedWarpedKey = null
        cachedWarpedBitmap = null
        previewWorkspace.release()
        synchronized(lock) {
            sessionOperation?.close()
            sessionOperation = null
        }
    }

    private fun requiresCpuEnhancement(adjustments: ImageAdjustments): Boolean {
        val norm = adjustments.normalized()
        return norm.preset == EnhancementPreset.DOCUMENT ||
            norm.preset == EnhancementPreset.BLACK_WHITE ||
            norm.sharpness > 0.01f
    }

    private fun refreshActivePageBitmaps(
        page: ScannedPage,
        reloadOriginal: Boolean,
        debounceMs: Long = 0L
    ) {
        val origKey = OriginalSourceKey(page.id, page.source)
        val warpedKey = WarpedBaseKey(page.id, page.source, page.cropQuad, page.normalizedRotation)
        val existingOrig = cachedOriginalBitmap?.takeIf {
            !it.isRecycled && cachedOriginalKey == origKey && !reloadOriginal
        }
        val existingWarped = cachedWarpedBitmap?.takeIf {
            !it.isRecycled && cachedWarpedKey == warpedKey && !reloadOriginal
        }

        // Fast GPU-only preview path: reuse cached warped bitmap synchronously with 0 disk decodes,
        // 0 perspective warps, and 0 CPU pixel loops when ColorMatrix covers preset/sliders.
        if (existingOrig != null && existingWarped != null && !requiresCpuEnhancement(page.adjustments)) {
            previewRenderJob?.cancel()
            _uiState.update { state ->
                state.copy(
                    editOriginalBitmap = existingOrig,
                    editPreviewBitmap = existingWarped,
                    previewAppliedAdjustments = ImageAdjustments()
                )
            }
            return
        }

        previewRenderJob?.cancel()
        previewRenderJob = viewModelScope.launch {
            try {
                if (debounceMs > 0L) {
                    delay(debounceMs)
                }

                val targetAdj = _uiState.value.pages.firstOrNull { it.id == page.id }?.adjustments ?: page.adjustments
                val needCpu = requiresCpuEnhancement(targetAdj)

                val result = withContext(computeDispatcher) {
                    val orig = existingOrig ?: run {
                        previewDiskDecodeCount += 1
                        DocumentImageProcessor.loadOriginalSourceBitmap(
                            page,
                            DocumentImageProcessor.PREVIEW_MAX_DIMENSION
                        )
                    }
                    val warped = existingWarped ?: if (orig != null) {
                        previewWarpCount += 1
                        DocumentImageProcessor.warpAndRotateFromSource(
                            sourceBitmap = orig,
                            cropQuad = page.cropQuad,
                            normalizedRotation = page.normalizedRotation,
                            maxDimension = DocumentImageProcessor.PREVIEW_MAX_DIMENSION
                        )
                    } else {
                        null
                    }
                    val (preview, appliedAdj) = if (warped != null && needCpu) {
                        previewCpuEnhanceCount += 1
                        val enhanced = DocumentImageProcessor.applyEnhancements(
                            source = warped,
                            adjustments = targetAdj,
                            workspace = previewWorkspace
                        )
                        enhanced to targetAdj.normalized()
                    } else {
                        warped to ImageAdjustments()
                    }
                    Triple(orig, warped, preview to appliedAdj)
                }

                val newOrig = result.first
                val newWarped = result.second
                val newPreview = result.third.first
                val appliedAdj = result.third.second

                cachedOriginalKey = if (newOrig != null) origKey else null
                cachedOriginalBitmap = newOrig
                cachedWarpedKey = if (newWarped != null) warpedKey else null
                cachedWarpedBitmap = newWarped

                _uiState.update { state ->
                    state.copy(
                        editOriginalBitmap = newOrig ?: state.editOriginalBitmap,
                        editPreviewBitmap = newPreview,
                        previewAppliedAdjustments = appliedAdj
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e(TAG, "Error rendering page preview", e)
            }
        }
    }

    private fun generateThumbnailAsync(page: ScannedPage) {
        val job = viewModelScope.launch {
            try {
                val thumb = withContext(computeDispatcher) {
                    DocumentImageProcessor.renderProcessedPage(page, DocumentImageProcessor.THUMBNAIL_MAX_DIMENSION)
                } ?: return@launch
                _uiState.update { state ->
                    if (state.pages.none { it.id == page.id }) {
                        if (!thumb.isRecycled) thumb.recycle()
                        return@update state
                    }
                    state.copy(thumbnails = state.thumbnails + (page.id to thumb))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.w(TAG, "Thumbnail generation skipped", e)
            }
        }
        synchronized(lock) {
            thumbnailJobs.put(page.id, job)?.cancel()
        }
    }

    override fun onCleared() {
        super.onCleared()
        resetSession()
    }

    companion object {
        private const val TAG = "PdfScannerViewModel"
        private const val KEY_STEP = "scanner_step"
        private const val KEY_ACTIVE_PAGE_ID = "scanner_active_page_id"
        private const val KEY_REPLACING_PAGE_ID = "scanner_replacing_page_id"
        private const val KEY_FLASH_MODE = "scanner_flash_mode"
        private const val KEY_AUTO_CAPTURE = "scanner_auto_capture"
        private const val KEY_DOCUMENT_NAME = "scanner_document_name"
        private const val KEY_EXPORT_FORMAT = "scanner_export_format"
        private const val KEY_MAKE_SEARCHABLE = "scanner_make_searchable"
        private const val KEY_ANNOTATION_TOOL = "scanner_annotation_tool"
        private const val KEY_PEN_COLOR = "scanner_pen_color"
        private const val KEY_PEN_WIDTH_RATIO = "scanner_pen_width_ratio"
        private const val KEY_SEQUENCE_COUNTER = "scanner_sequence_counter"
    }
}
