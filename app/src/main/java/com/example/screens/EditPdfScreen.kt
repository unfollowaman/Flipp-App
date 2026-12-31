package com.example

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.components.CandyIconButton
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyShadowSurface
import com.example.ui.components.StitchCompletionCard
import com.example.ui.components.StitchErrorCard
import com.example.ui.components.StitchInfoCallout
import com.example.ui.components.StitchInlineProgressCard
import com.example.ui.components.StitchStickyActionFooter
import com.example.ui.components.StitchToolEmptyState
import com.example.ui.components.StitchToolScaffold
import com.example.ui.components.ToolFeatureHighlight
import com.example.ui.components.ToolHeroKind
import com.example.ui.components.formatByteSize
import com.example.ui.components.saveScratchArtifactToUri
import com.example.ui.components.shareScratchArtifact
import com.example.ui.theme.CandyCoral
import com.example.ui.theme.CandyLavender
import com.example.ui.theme.CandyMint
import com.example.ui.theme.CandyPink
import com.example.ui.theme.CandyYellow
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun EditPdfScreen(
    onBack: () -> Unit,
    initialUri: Uri? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val recordSessionFile = LocalRecordSessionFile.current

    val workflow = rememberToolWorkflowHost(
        toolKey = "edit_pdf",
        initialStage = if (initialUri != null) 2 else 1
    )
    // 1: Idle, 2: Editor, 3: Exporting, 4: Completed, 5: Error
    var stage by workflow.stageState
    var selectedPdfUriString by rememberSaveable { mutableStateOf(initialUri?.toString()) }
    val selectedPdfUri = remember(selectedPdfUriString) { selectedPdfUriString?.let(Uri::parse) }
    var pdfFileName by rememberToolTextState("edit_pdf", "pdfFileName")
    var totalPages by rememberToolSessionValueState("edit_pdf", "totalPages", 1)
    var currentPageIndex by rememberSaveable { mutableIntStateOf(1) }
    var currentPageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var viewportMaxEdgePx by remember { mutableIntStateOf(0) }
    var savedNotice by workflow.savedNoticeState
    var errorMessage by workflow.errorMessageState
    var lastExportResult by rememberToolSessionValueState<PdfEditExportResult?>("edit_pdf", "export_result", null)
    var showRedactionConfirmDialog by remember { mutableStateOf(false) }

    var editorModeName by rememberSaveable { mutableStateOf(EditToolMode.DRAW.name) }
    val editorMode = remember(editorModeName) {
        EditToolMode.entries.firstOrNull { it.name == editorModeName } ?: EditToolMode.DRAW
    }
    var selectedShapeKindName by rememberSaveable { mutableStateOf(PdfShapeKind.RECTANGLE.name) }
    val selectedShapeKind = remember(selectedShapeKindName) {
        PdfShapeKind.entries.firstOrNull { it.name == selectedShapeKindName } ?: PdfShapeKind.RECTANGLE
    }

    val annotationState: EditPdfAnnotationViewModel = viewModel()
    RegisterToolCleanup("edit_pdf") {
        annotationState.clearAll()
    }
    val annotationsByPage = annotationState.annotationsByPage
    val currentPageAnnotations = annotationsByPage[currentPageIndex] ?: PageAnnotationSet()
    val strokes = currentPageAnnotations.strokes
    val shapes = currentPageAnnotations.shapes
    val currentTextAnnotation = currentPageAnnotations.text
    val currentPageContentOps = annotationState.contentOpsByPage[currentPageIndex].orEmpty()
    val currentPageRedactions = annotationState.redactionsByPage[currentPageIndex].orEmpty()
    val currentInspection = annotationState.inspectedPages[currentPageIndex]
    var isInspectingPage by remember { mutableStateOf(false) }

    val totalEdits = annotationState.totalEditCount
    val annotatedPageCount = remember(
        annotationsByPage.size,
        annotationState.totalContentOpCount,
        annotationState.totalRedactionCount
    ) {
        (annotationsByPage.keys + annotationState.contentOpsByPage.keys + annotationState.redactionsByPage.keys).distinct().size
    }

    // Selected native PDF text block editing states
    var selectedTextBlockId by rememberSaveable(currentPageIndex) { mutableStateOf<String?>(null) }
    var editingBlockText by rememberSaveable(currentPageIndex) { mutableStateOf("") }
    var insertNativeMode by rememberSaveable { mutableStateOf(false) }
    var insertPosition by rememberToolSessionValueState<PagePoint?>("edit_pdf", "insert_pos_$currentPageIndex", null)
    var insertTextValue by rememberToolTextState("edit_pdf", "insert_text_$currentPageIndex")
    var insertFontSizePt by rememberSaveable { mutableFloatStateOf(14f) }
    var insertBold by rememberSaveable { mutableStateOf(false) }

    // Transient draw / shape / redaction drag state
    val currentStrokePoints = remember { mutableStateListOf<PagePoint>() }
    var activeStrokePage by remember { mutableIntStateOf(0) }
    var activeStrokeColor by remember { mutableIntStateOf(InkColor.toArgb()) }
    var activeStrokeWidth by remember { mutableFloatStateOf(0f) }
    var activeShapeStart by remember { mutableStateOf<PagePoint?>(null) }
    var activeShapeEnd by remember { mutableStateOf<PagePoint?>(null) }
    var activeRedactStart by remember { mutableStateOf<PagePoint?>(null) }
    var activeRedactEnd by remember { mutableStateOf<PagePoint?>(null) }

    var drawColorArgb by rememberSaveable { mutableIntStateOf(InkColor.toArgb()) }
    var highlightColorArgb by rememberSaveable { mutableIntStateOf(Color(0x73FFE01B).toArgb()) }
    var shapeColorArgb by rememberSaveable { mutableIntStateOf(Color(0xFFD92D20).toArgb()) }
    var textNoteColorArgb by rememberSaveable { mutableIntStateOf(Color(0xFFD92D20).toArgb()) }
    var strokeTier by rememberSaveable { mutableIntStateOf(1) }
    val drawStrokePx = when (strokeTier) { 0 -> 4f; 2 -> 14f; else -> 8f }
    val highlightStrokePx = when (strokeTier) { 0 -> 16f; 2 -> 34f; else -> 24f }
    val shapeStrokePx = when (strokeTier) { 0 -> 3.5f; 2 -> 11f; else -> 6f }

    val progressController = workflow.progressController
    val tempEditedFileState = rememberToolScratchArtifactState("edit_pdf")
    var tempEditedFile by tempEditedFileState

    LaunchedEffect(initialUri) {
        if (initialUri != null && pdfFileName.isEmpty()) {
            try {
                val (resolvedName, count) = withContext(Dispatchers.IO) {
                    FileUtils.tryTakePersistableReadPermission(context, initialUri)
                    val name = FileUtils.getFileName(context, initialUri)
                    val pages = PdfUtils.getPdfPageCount(context, initialUri).coerceAtLeast(1)
                    name to pages
                }
                pdfFileName = resolvedName
                totalPages = count
                recordSessionFile(initialUri, count)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("EditPdfScreen", "Error opening initial PDF", e)
                val pdfError = PdfErrorMapper.fromThrowable(e)
                errorMessage = pdfError.toUserMessage(
                    passwordLockedMessage = "This PDF is password-protected. Unlock it first before editing.",
                    fallbackMessage = "Could not open this PDF file. Check that it is a valid PDF document."
                )
                stage = 5
            }
        }
    }

    LaunchedEffect(stage, tempEditedFile) {
        workflow.reconcileAfterRestore(hasSelectedInput = selectedPdfUri != null)
        if (stage == 4 && !tempEditedFileState.isAvailable) {
            stage = if (selectedPdfUri != null) 2 else 1
        }
    }

    // Lazily inspect current page native text blocks only when Edit Text mode is opened
    LaunchedEffect(stage, selectedPdfUri, currentPageIndex, editorMode) {
        val uri = selectedPdfUri
        if (stage == 2 && uri != null && editorMode == EditToolMode.EDIT_CONTENT &&
            annotationState.inspectedPages[currentPageIndex] == null
        ) {
            isInspectingPage = true
            try {
                val inspected = withContext(Dispatchers.IO) {
                    PdfUtils.inspectPageTextBlocks(context, uri, currentPageIndex)
                }
                annotationState.cacheInspection(currentPageIndex, inspected)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("EditPdfScreen", "Text block inspection failed", e)
            } finally {
                isInspectingPage = false
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            currentPageBitmap = null
        }
    }

    fun clearTransientGesture() {
        currentStrokePoints.clear()
        activeStrokePage = 0
        activeStrokeWidth = 0f
        activeShapeStart = null
        activeShapeEnd = null
        activeRedactStart = null
        activeRedactEnd = null
    }

    fun changePage(page: Int) {
        if (page !in 1..totalPages || page == currentPageIndex) return
        currentPageIndex = page
        clearTransientGesture()
        val uri = selectedPdfUri
        val targetMaxEdge = viewportMaxEdgePx
        currentPageBitmap = if (uri != null && targetMaxEdge > 0) {
            PdfBitmapCache.getCachedPageBitmap(uri, page - 1, targetMaxEdge)
        } else {
            null
        }
    }

    fun resetState() {
        workflow.reset(targetStage = 1)
        currentPageBitmap = null
        annotationState.clearAll()
        clearTransientGesture()
        tempEditedFileState.clear()
        selectedPdfUriString = null
        pdfFileName = ""
        totalPages = 1
        currentPageIndex = 1
        lastExportResult = null
        showRedactionConfirmDialog = false
    }

    LaunchedEffect(stage, selectedPdfUri, currentPageIndex, viewportMaxEdgePx, totalPages) {
        val uri = selectedPdfUri
        if (stage != 2 || uri == null || viewportMaxEdgePx <= 0) return@LaunchedEffect

        val targetMaxEdge = viewportMaxEdgePx
        val cached = PdfBitmapCache.getCachedPageBitmap(uri, currentPageIndex - 1, targetMaxEdge)
        if (cached != null) {
            currentPageBitmap = cached
        }
        try {
            val bitmap = withContext(Dispatchers.IO) {
                loadPdfPageBitmap(context, uri, currentPageIndex - 1, maxPageEdge = targetMaxEdge)
            }
            withContext(Dispatchers.Main) {
                currentPageBitmap = bitmap
            }
            withContext(Dispatchers.IO) {
                for (neighborZeroIdx in listOf(currentPageIndex - 2, currentPageIndex)) {
                    if (neighborZeroIdx in 0 until totalPages &&
                        PdfBitmapCache.getCachedPageBitmap(uri, neighborZeroIdx, targetMaxEdge) == null
                    ) {
                        PdfBitmapCache.getOrRenderPageBitmap(context, uri, neighborZeroIdx, targetMaxEdge)
                    }
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            AppLogger.e("EditPdfScreen", "Error rendering PDF page", error)
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    context,
                    "Could not render this PDF page. Please try another page or file.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                workflow.launchWork { pickToken ->
                    try {
                        val (selectedName, count) = workflow.runInterruptibleIo {
                            FileUtils.tryTakePersistableReadPermission(context, uri)
                            val name = FileUtils.getFileName(context, uri)
                            val pages = PdfUtils.getPdfPageCount(context, uri).coerceAtLeast(1)
                            name to pages
                        }
                        withContext(Dispatchers.Main) {
                            if (!workflow.isCurrentRun(pickToken)) return@withContext
                            currentPageBitmap = null
                            annotationState.clearAll()
                            clearTransientGesture()
                            tempEditedFileState.clear()
                            lastExportResult = null
                            savedNotice = null
                            selectedPdfUriString = uri.toString()
                            pdfFileName = selectedName
                            totalPages = count
                            currentPageIndex = 1
                            stage = 2
                            recordSessionFile(uri, count)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLogger.e("EditPdfScreen", "Error opening PDF", e)
                        val pdfError = PdfErrorMapper.fromThrowable(e)
                        withContext(Dispatchers.Main) {
                            if (!workflow.isCurrentRun(pickToken)) return@withContext
                            errorMessage = pdfError.toUserMessage(
                                passwordLockedMessage = "This PDF is password-protected. Unlock it first before editing.",
                                fallbackMessage = "Could not open this PDF file. Check that it is a valid PDF document."
                            )
                            stage = 5
                        }
                    }
                }
            }
        }
    )

    val pdfSaver = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
        onResult = { uri ->
            saveScratchArtifactToUri(
                context = context,
                scope = coroutineScope,
                artifactState = tempEditedFileState,
                destinationUri = uri,
                successToast = "Edited PDF saved!",
                failureToastPrefix = "Error saving",
                onSavedUri = { savedUri -> recordSessionFile(savedUri, totalPages) },
                onSuccess = { savedNotice = "Saved via Android Files. You can save another copy or share anytime." },
                onMissingArtifact = { stage = if (selectedPdfUri != null) 2 else 1 }
            )
        }
    )

    fun startExport() {
        if (stage == 3) return
        val uri = selectedPdfUri ?: return
        val annotations = annotationsByPage.toMap()
        val contentOps = annotationState.contentOpsByPage.values.flatten()
        val redactions = annotationState.redactionsByPage.values.flatten()
        val hadRedactions = redactions.isNotEmpty()
        savedNotice = null
        lastExportResult = null
        stage = 3
        progressController.begin(
            initialFraction = 0.05f,
            label = if (hadRedactions) "Applying permanent redactions & edits..." else "Applying edits & annotations...",
            detail = "Preparing PDF pages..."
        )

        workflow.launchWork { runToken ->
            val reportProgress = progressController.createThrottledDispatcher(
                scope = workflow.scope,
                isStillActive = { workflow.isCurrentRun(runToken) && stage == 3 }
            )
            try {
                lateinit var exportResult: PdfEditExportResult
                val artifact = workflow.runInterruptibleIo {
                    ScratchFileManager.createArtifact(context.cacheDir, "edited_document_", ".pdf") { fos ->
                        exportResult = PdfUtils.exportEditedPdf(
                            context = context,
                            pdfUri = uri,
                            contentOperations = contentOps,
                            redactions = redactions,
                            annotationsByPage = annotations,
                            outputStream = fos,
                            onProgress = reportProgress
                        )
                    }
                }
                if (!workflow.isCurrentRun(runToken)) {
                    artifact.close()
                    return@launchWork
                }
                tempEditedFileState.publish(artifact)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    lastExportResult = exportResult
                    if (hadRedactions) {
                        annotationState.clearRedactionHistoryAfterPermanentExport()
                    }
                    annotationState.inspectedPages.clear()
                    progressController.finishCleanly(
                        finalLabel = "Complete!",
                        finalDetail = if (hadRedactions) "Permanent redaction & edits complete" else "Saved edits cleanly"
                    )
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    stage = 4
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("EditPdfScreen", "Failed exporting edited PDF", e)
                val pdfError = PdfErrorMapper.fromThrowable(e)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    tempEditedFileState.clear()
                    errorMessage = pdfError.toUserMessage(
                        passwordLockedMessage = "This PDF is password-protected. Unlock it first before exporting edits.",
                        fallbackMessage = "Failed to export edited PDF. Please try again."
                    )
                    stage = 5
                }
            }
        }
    }

    fun requestExportWithRedactionCheck() {
        if (annotationState.totalRedactionCount > 0) {
            showRedactionConfirmDialog = true
        } else {
            startExport()
        }
    }

    val suggestedOutputName = remember(pdfFileName) {
        val stem = pdfFileName.substringBeforeLast(".").ifBlank { "document" }
        "${stem}_edited.pdf"
    }

    if (showRedactionConfirmDialog) {
        PermanentRedactionConfirmationDialog(
            totalRedactionCount = annotationState.totalRedactionCount,
            onConfirm = {
                showRedactionConfirmDialog = false
                startExport()
            },
            onDismiss = { showRedactionConfirmDialog = false }
        )
    }

    StitchToolScaffold(
        title = "Edit PDF",
        onBack = {
            annotationState.clearAll()
            clearTransientGesture()
            onBack()
        },
        onReset = if (stage != 1) ::resetState else null,
        bottomBar = {
            if (stage == 2) {
                StitchStickyActionFooter(
                    text = if (annotationState.totalRedactionCount > 0) "Apply Redactions & Save PDF" else "Save Edited PDF",
                    onClick = ::requestExportWithRedactionCheck,
                    containerColor = CandyCoral,
                    shadowColor = CandyLavender,
                    testTag = "edit_pdf_save_button"
                )
            }
        }
    ) {
        when (stage) {
            1 -> {
                StitchToolEmptyState(
                    heroKind = ToolHeroKind.EDIT_PDF,
                    title = "Edit PDF",
                    subtitle = "Edit existing PDF text, apply permanent redactions, or add notes, highlights, and shapes.",
                    primaryButtonText = "Open PDF Editor",
                    primaryButtonIcon = Icons.Rounded.Edit,
                    onPrimaryClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                    showDashedDropZone = true,
                    dropZoneTitle = "Tap to choose a PDF",
                    dropZoneSubtitle = "100% offline • Real text editing & redaction",
                    primaryButtonTestTag = "edit_pdf_choose_button",
                    featureRows = listOf(
                        ToolFeatureHighlight(
                            icon = CandyIcons.TextSnippet,
                            badgeColor = CandyMint,
                            title = "Edit or insert native PDF text",
                            description = "Select existing text blocks to replace or delete content, or insert new text."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.VisibilityOff,
                            badgeColor = CandyCoral,
                            title = "Permanent content redaction",
                            description = "Irreversibly strips underlying glyphs, raster pixels, and annotations on export."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.Highlight,
                            badgeColor = CandyYellow,
                            title = "Highlight, ink & vector notes",
                            description = "Mark up documents with translucent highlights, freehand strokes, and draggable notes."
                        )
                    )
                )
            }

            2 -> {
                CandyShadowSurface(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = CandyLavender,
                    shadowOffset = FlippShadow.Md,
                    shape = RoundedCornerShape(FlippRadius.Xl),
                    testTag = "edit_pdf_header_card"
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterMd),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .background(CandyPink, CircleShape)
                                    .border(FlippBorders.Ui, InkColor, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = null,
                                    tint = InkColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = pdfFileName.ifBlank { "document.pdf" },
                                    style = FlippTheme.typography.titleMd,
                                    color = InkColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Page $currentPageIndex of $totalPages",
                                    style = FlippTheme.typography.monoSm,
                                    color = InkColor
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(CandyYellow)
                                .border(FlippBorders.Ui, InkColor, CircleShape)
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                                .testTag("edit_pdf_edits_badge")
                        ) {
                            Text(
                                text = "$totalEdits ${if (totalEdits == 1) "EDIT" else "EDITS"}",
                                style = FlippTheme.typography.labelSm.copy(fontWeight = FontWeight.Bold),
                                color = InkColor
                            )
                        }
                    }
                }

                if (totalPages > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CandyIconButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Previous page",
                            onClick = { changePage(currentPageIndex - 1) },
                            enabled = currentPageIndex > 1,
                            testTag = "edit_pdf_prev_page"
                        )
                        Text(
                            text = "Page $currentPageIndex of $totalPages",
                            style = FlippTheme.typography.labelLg,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        CandyIconButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "Next page",
                            onClick = { changePage(currentPageIndex + 1) },
                            enabled = currentPageIndex < totalPages,
                            testTag = "edit_pdf_next_page"
                        )
                    }
                }

                EditPdfLiveCanvasCard(
                    currentPageIndex = currentPageIndex,
                    currentPageBitmap = currentPageBitmap,
                    viewportMaxEdgePx = viewportMaxEdgePx,
                    onViewportMaxEdgeChanged = { viewportMaxEdgePx = it },
                    canUndo = annotationState.canUndo,
                    canRedo = annotationState.canRedo,
                    onUndo = { annotationState.undo() },
                    onRedo = { annotationState.redo() },
                    editorMode = editorMode,
                    selectedShapeKind = selectedShapeKind,
                    insertNativeMode = insertNativeMode,
                    insertPosition = insertPosition,
                    currentInspection = currentInspection,
                    currentPageContentOps = currentPageContentOps,
                    currentPageRedactions = currentPageRedactions,
                    selectedTextBlockId = selectedTextBlockId,
                    strokes = strokes,
                    shapes = shapes,
                    currentTextAnnotation = currentTextAnnotation,
                    currentStrokePoints = currentStrokePoints.toList(),
                    activeStrokePage = activeStrokePage,
                    activeStrokeColor = activeStrokeColor,
                    activeStrokeWidth = activeStrokeWidth,
                    activeShapeStart = activeShapeStart,
                    activeShapeEnd = activeShapeEnd,
                    activeRedactStart = activeRedactStart,
                    activeRedactEnd = activeRedactEnd,
                    drawColorArgb = drawColorArgb,
                    highlightColorArgb = highlightColorArgb,
                    shapeColorArgb = shapeColorArgb,
                    drawStrokePx = drawStrokePx,
                    highlightStrokePx = highlightStrokePx,
                    shapeStrokePx = shapeStrokePx,
                    strokeTier = strokeTier,
                    onTapPagePoint = { pagePt ->
                        when (editorMode) {
                            EditToolMode.EDIT_CONTENT -> {
                                if (insertNativeMode) {
                                    insertPosition = pagePt
                                } else {
                                    val blocks = currentInspection?.textBlocks.orEmpty()
                                    val hit = blocks.firstOrNull { it.bounds.containsPoint(pagePt) }
                                    selectedTextBlockId = hit?.id
                                    if (hit != null) {
                                        val existingReplace = currentPageContentOps
                                            .filterIsInstance<PdfContentOperation.ReplaceText>()
                                            .firstOrNull { it.blockId == hit.id }
                                        editingBlockText = existingReplace?.newText ?: hit.text
                                    }
                                }
                            }

                            EditToolMode.REDACT -> {
                                val hitRedact = currentPageRedactions.lastOrNull {
                                    it.bounds.containsPoint(pagePt, padding = 0.004f)
                                }
                                if (hitRedact != null) {
                                    annotationState.removeRedactionRegion(currentPageIndex, hitRedact.id)
                                }
                            }

                            EditToolMode.TEXT,
                            EditToolMode.HIGHLIGHT,
                            EditToolMode.DRAW,
                            EditToolMode.SHAPE -> Unit
                        }
                    },
                    onStartStroke = { start, strokeArgb, strokeWidth ->
                        currentStrokePoints.clear()
                        activeStrokePage = currentPageIndex
                        activeStrokeColor = strokeArgb
                        activeStrokeWidth = strokeWidth
                        currentStrokePoints.add(start)
                    },
                    onAppendStrokePoint = { pt ->
                        if (activeStrokePage == currentPageIndex) {
                            currentStrokePoints.add(pt)
                        }
                    },
                    onFinishStroke = {
                        if (activeStrokePage == currentPageIndex && currentStrokePoints.isNotEmpty()) {
                            val completed = PdfStroke(
                                points = currentStrokePoints.toList(),
                                colorArgb = activeStrokeColor,
                                width = activeStrokeWidth
                            )
                            annotationState.updatePage(currentPageIndex, recordHistory = true) { page ->
                                page.copy(strokes = page.strokes + completed)
                            }
                        }
                        clearTransientGesture()
                    },
                    onStartShape = { start ->
                        activeShapeStart = start
                        activeShapeEnd = start
                    },
                    onUpdateShapeEnd = { end ->
                        if (activeShapeStart != null) {
                            activeShapeEnd = end
                        }
                    },
                    onFinishShape = { normalizedStrokeWidth ->
                        val s = activeShapeStart
                        val e = activeShapeEnd
                        if (s != null && e != null) {
                            val shape = PdfShapeAnnotation(
                                kind = selectedShapeKind,
                                start = s,
                                end = e,
                                colorArgb = shapeColorArgb,
                                strokeWidth = normalizedStrokeWidth
                            )
                            annotationState.updatePage(currentPageIndex, recordHistory = true) { page ->
                                page.copy(shapes = page.shapes + shape)
                            }
                        }
                        clearTransientGesture()
                    },
                    onStartRedaction = { start ->
                        activeRedactStart = start
                        activeRedactEnd = start
                    },
                    onUpdateRedactionEnd = { end ->
                        if (activeRedactStart != null) {
                            activeRedactEnd = end
                        }
                    },
                    onFinishRedaction = {
                        val s = activeRedactStart
                        val e = activeRedactEnd
                        if (s != null && e != null) {
                            val rect = PdfNormalizedRect(s.x, s.y, e.x, e.y).normalized()
                            if (rect.width >= 0.015f && rect.height >= 0.010f) {
                                annotationState.addRedactionRegion(
                                    PdfRedactionRegion(
                                        id = "red_${currentPageIndex}_${System.nanoTime()}",
                                        pageNumber = currentPageIndex,
                                        bounds = rect
                                    )
                                )
                            }
                        }
                        clearTransientGesture()
                    },
                    onClearTransientGesture = ::clearTransientGesture,
                    onTextNoteDragStart = { annotationState.snapshotForUndo() },
                    onTextNotePositionChanged = { newPos ->
                        annotationState.updatePage(currentPageIndex, recordHistory = false) { page ->
                            page.copy(text = page.text?.copy(position = newPos))
                        }
                    }
                )

                EditToolSelectorGrid(
                    editorMode = editorMode,
                    onSelectMode = { editorModeName = it.name }
                )

                EditPdfToolOptionsCard(
                    editorMode = editorMode,
                    currentPageIndex = currentPageIndex,
                    annotationState = annotationState,
                    currentInspection = currentInspection,
                    isInspectingPage = isInspectingPage,
                    selectedTextBlockId = selectedTextBlockId,
                    editingBlockText = editingBlockText,
                    onEditingBlockTextChange = { editingBlockText = it },
                    currentPageContentOps = currentPageContentOps,
                    currentPageRedactions = currentPageRedactions,
                    insertNativeMode = insertNativeMode,
                    onToggleInsertMode = { insertNativeMode = it },
                    insertPosition = insertPosition,
                    onClearInsertPosition = { insertPosition = null },
                    insertTextValue = insertTextValue,
                    onInsertTextValueChange = { insertTextValue = it },
                    insertFontSizePt = insertFontSizePt,
                    onInsertFontSizeChange = { insertFontSizePt = it },
                    insertBold = insertBold,
                    onToggleInsertBold = { insertBold = !insertBold },
                    currentTextAnnotation = currentTextAnnotation,
                    textNoteColorArgb = textNoteColorArgb,
                    onTextNoteColorSelect = { textNoteColorArgb = it },
                    highlightColorArgb = highlightColorArgb,
                    onHighlightColorSelect = { highlightColorArgb = it },
                    drawColorArgb = drawColorArgb,
                    onDrawColorSelect = { drawColorArgb = it },
                    selectedShapeKind = selectedShapeKind,
                    onSelectShapeKind = { selectedShapeKindName = it.name },
                    shapeColorArgb = shapeColorArgb,
                    onShapeColorSelect = { shapeColorArgb = it },
                    strokeTier = strokeTier,
                    onStrokeTierSelect = { strokeTier = it }
                )
            }

            3 -> {
                StitchInlineProgressCard(
                    label = progressController.statusLabel.ifBlank { "Saving edits..." },
                    progress = progressController.progress,
                    detail = progressController.detail.ifBlank {
                        "Rewriting content streams, redactions, and vector annotations locally"
                    },
                    operationKey = "edit_${workflow.currentRunToken}",
                    onCancel = { workflow.cancelProcessing(hasSelectedInput = selectedPdfUri != null) }
                )
            }

            4 -> {
                val outSize = tempEditedFile?.file?.takeIf { it.exists() }?.length()?.let(::formatByteSize)
                val res = lastExportResult
                val completeMeta = buildString {
                    append("${res?.pagesModified ?: annotatedPageCount} of $totalPages pages modified")
                    if (res != null && res.redactionsApplied > 0) {
                        append(" • ${res.redactionsApplied} permanent redaction(s)")
                    }
                    if (!outSize.isNullOrBlank()) {
                        append(" • ")
                        append(outSize)
                    }
                }
                StitchCompletionCard(
                    title = "Edited PDF Ready!",
                    metadata = completeMeta,
                    saveLabel = "Save Edited PDF",
                    resetLabel = "Edit Another",
                    onSaveClick = { pdfSaver.launch(suggestedOutputName) },
                    onShareClick = {
                        shareScratchArtifact(
                            context = context,
                            artifact = tempEditedFile,
                            mimeType = "application/pdf",
                            chooserTitle = "Share Edited PDF"
                        )
                    },
                    onResetClick = ::resetState,
                    savedNotice = savedNotice
                )
                if (res != null && res.warnings.isNotEmpty()) {
                    StitchInfoCallout(text = res.warnings.joinToString("\n"))
                }
            }

            5 -> {
                StitchErrorCard(
                    message = errorMessage.ifEmpty { "Failed to edit the selected PDF document." },
                    onRetry = { stage = if (selectedPdfUri != null) 2 else 1 },
                    retryLabel = "Try Again"
                )
            }
        }
    }
}
