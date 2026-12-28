package com.example

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.components.CandyIconButton
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyShadowSurface
import com.example.ui.components.StitchCompletionCard
import com.example.ui.components.StitchConfigCard
import com.example.ui.components.StitchErrorCard
import com.example.ui.components.StitchInfoCallout
import com.example.ui.components.StitchInlineProgressCard
import com.example.ui.components.StitchStickyActionFooter
import com.example.ui.components.StitchToolEmptyState
import com.example.ui.components.StitchToolScaffold
import com.example.ui.components.ToolFeatureHighlight
import com.example.ui.components.ToolHeroKind
import com.example.ui.components.formatByteSize
import com.example.ui.components.rememberToolProgressController
import com.example.ui.components.saveScratchArtifactToUri
import com.example.ui.components.shareScratchArtifact
import com.example.ui.theme.CandyBlue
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
import com.example.ui.theme.LightSurfaceContainerLow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class EditToolMode(
    val label: String,
    val icon: ImageVector,
    val badgeColor: Color
) {
    EDIT_CONTENT("Edit Text", CandyIcons.TextSnippet, CandyMint),
    REDACT("Redact", CandyIcons.VisibilityOff, CandyCoral),
    TEXT("Text", CandyIcons.TextFields, CandyYellow),
    HIGHLIGHT("Highlight", CandyIcons.Highlight, CandyPink),
    DRAW("Draw", CandyIcons.Draw, CandyBlue),
    SHAPE("Shape", CandyIcons.Shapes, CandyMint)
}

@Composable
fun EditPdfScreen(
    onBack: () -> Unit,
    initialUri: Uri? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    // 1: Idle, 2: Editor, 3: Exporting, 4: Completed, 5: Error
    var stage by rememberSaveable { mutableIntStateOf(if (initialUri != null) 2 else 1) }
    var selectedPdfUriString by rememberSaveable { mutableStateOf(initialUri?.toString()) }
    val selectedPdfUri = remember(selectedPdfUriString) { selectedPdfUriString?.let(Uri::parse) }
    var pdfFileName by rememberSaveable { mutableStateOf("") }
    var totalPages by rememberSaveable { mutableIntStateOf(1) }
    var currentPageIndex by rememberSaveable { mutableIntStateOf(1) }
    var currentPageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var viewportMaxEdgePx by remember { mutableIntStateOf(0) }
    var savedNotice by rememberSaveable { mutableStateOf<String?>(null) }
    var errorMessage by rememberSaveable { mutableStateOf("") }
    var lastExportResult by remember { mutableStateOf<PdfEditExportResult?>(null) }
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
    var selectedTextBlockId by remember(currentPageIndex) { mutableStateOf<String?>(null) }
    var editingBlockText by remember(currentPageIndex) { mutableStateOf("") }
    var insertNativeMode by rememberSaveable { mutableStateOf(false) }
    var insertPosition by remember(currentPageIndex) { mutableStateOf<PagePoint?>(null) }
    var insertTextValue by remember { mutableStateOf("") }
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

    val progressController = rememberToolProgressController()
    var activeRunToken by remember { mutableIntStateOf(0) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    val tempEditedFileState = rememberToolScratchArtifactState("edit_pdf")
    var tempEditedFile by tempEditedFileState

    LaunchedEffect(initialUri) {
        if (initialUri != null && pdfFileName.isEmpty()) {
            val (resolvedName, count) = withContext(Dispatchers.IO) {
                val name = FileUtils.getFileName(context, initialUri)
                val pages = try {
                    PdfUtils.getPdfPageCount(context, initialUri).coerceAtLeast(1)
                } catch (_: Exception) {
                    1
                }
                name to pages
            }
            pdfFileName = resolvedName
            totalPages = count
        }
    }

    LaunchedEffect(stage, tempEditedFile) {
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
        activeRunToken += 1
        activeJob?.cancel()
        activeJob = null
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
        savedNotice = null
        errorMessage = ""
        progressController.reset()
        stage = 1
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
                val pickToken = ++activeRunToken
                activeJob?.cancel()
                activeJob = coroutineScope.launch(Dispatchers.IO) {
                    try {
                        val selectedName = FileUtils.getFileName(context, uri)
                        val count = PdfUtils.getPdfPageCount(context, uri).coerceAtLeast(1)
                        withContext(Dispatchers.Main) {
                            if (pickToken != activeRunToken) return@withContext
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
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLogger.e("EditPdfScreen", "Error opening PDF", e)
                        val pdfError = PdfErrorMapper.fromThrowable(e)
                        withContext(Dispatchers.Main) {
                            if (pickToken != activeRunToken) return@withContext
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
                onSuccess = { savedNotice = "Saved via Android Files. You can save another copy or share anytime." },
                onMissingArtifact = { stage = if (selectedPdfUri != null) 2 else 1 }
            )
        }
    )

    fun startExport() {
        if (stage == 3) return
        val uri = selectedPdfUri ?: return
        val runToken = ++activeRunToken
        activeJob?.cancel()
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
        val reportProgress = progressController.createThrottledDispatcher(
            scope = coroutineScope,
            isStillActive = { runToken == activeRunToken && stage == 3 }
        )

        activeJob = coroutineScope.launch(Dispatchers.IO) {
            try {
                lateinit var exportResult: PdfEditExportResult
                val artifact = ScratchFileManager.createArtifact(context.cacheDir, "edited_document_", ".pdf") { fos ->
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
                if (runToken != activeRunToken) {
                    artifact.close()
                    return@launch
                }
                tempEditedFileState.publish(artifact)
                withContext(Dispatchers.Main) {
                    if (runToken != activeRunToken) return@withContext
                    lastExportResult = exportResult
                    if (hadRedactions) {
                        annotationState.clearRedactionHistoryAfterPermanentExport()
                    }
                    annotationState.inspectedPages.clear()
                    progressController.finishCleanly(
                        finalLabel = "Complete!",
                        finalDetail = if (hadRedactions) "Permanent redaction & edits complete" else "Saved edits cleanly"
                    )
                    if (runToken != activeRunToken) return@withContext
                    stage = 4
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("EditPdfScreen", "Failed exporting edited PDF", e)
                val pdfError = PdfErrorMapper.fromThrowable(e)
                withContext(Dispatchers.Main) {
                    if (runToken != activeRunToken) return@withContext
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
                            color = InkColor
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

                StitchConfigCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterMd),
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "LIVE CANVAS",
                                style = FlippTheme.typography.labelMd,
                                color = FlippTheme.colors.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                CandyIconButton(
                                    icon = CandyIcons.Undo,
                                    contentDescription = "Undo edit",
                                    onClick = { annotationState.undo() },
                                    enabled = annotationState.canUndo,
                                    containerColor = LightSurfaceContainerLow,
                                    visualSize = 38.dp,
                                    testTag = "edit_pdf_undo_button"
                                )
                                CandyIconButton(
                                    icon = CandyIcons.Redo,
                                    contentDescription = "Redo edit",
                                    onClick = { annotationState.redo() },
                                    enabled = annotationState.canRedo,
                                    containerColor = LightSurfaceContainerLow,
                                    visualSize = 38.dp,
                                    testTag = "edit_pdf_redo_button"
                                )
                            }
                        }

                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.75f)
                                .clip(RoundedCornerShape(FlippRadius.Default))
                                .background(MaterialTheme.colorScheme.background)
                                .border(FlippBorders.Ui, InkColor, RoundedCornerShape(FlippRadius.Default))
                                .testTag("edit_pdf_canvas_container")
                        ) {
                            val density = LocalDensity.current
                            val adaptiveEdge = PdfBitmapCache.computeAdaptivePageMaxEdge(
                                viewportWidthPx = with(density) { maxWidth.toPx() }.roundToInt(),
                                viewportHeightPx = with(density) { maxHeight.toPx() }.roundToInt()
                            )
                            SideEffect {
                                if (adaptiveEdge != viewportMaxEdgePx) {
                                    viewportMaxEdgePx = adaptiveEdge
                                }
                            }
                            val bitmap = currentPageBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
                            val pageViewport = bitmap?.let {
                                PageViewport.fit(
                                    containerWidth = with(density) { maxWidth.toPx() },
                                    containerHeight = with(density) { maxHeight.toPx() },
                                    pageWidth = it.width.toFloat(),
                                    pageHeight = it.height.toFloat()
                                )
                            }

                            if (bitmap != null && pageViewport != null) {
                                Image(
                                    bitmap = bitmap.asImageBitmap(),
                                    contentDescription = "Page $currentPageIndex preview",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )

                                Canvas(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .pointerInput(
                                            editorMode,
                                            currentPageIndex,
                                            bitmap.width,
                                            bitmap.height,
                                            insertNativeMode,
                                            currentInspection?.textBlocks?.size ?: 0,
                                            currentPageRedactions.size
                                        ) {
                                            if (editorMode != EditToolMode.EDIT_CONTENT && editorMode != EditToolMode.REDACT) {
                                                return@pointerInput
                                            }
                                            val viewport = PageViewport.fit(
                                                containerWidth = size.width.toFloat(),
                                                containerHeight = size.height.toFloat(),
                                                pageWidth = bitmap.width.toFloat(),
                                                pageHeight = bitmap.height.toFloat()
                                            )
                                            detectTapGestures { offset ->
                                                val pagePt = viewport.screenToPage(offset.x, offset.y) ?: return@detectTapGestures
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
                                                    else -> Unit
                                                }
                                            }
                                        }
                                        .pointerInput(
                                            editorMode,
                                            selectedShapeKind,
                                            currentPageIndex,
                                            bitmap.width,
                                            bitmap.height,
                                            drawColorArgb,
                                            highlightColorArgb,
                                            shapeColorArgb,
                                            strokeTier
                                        ) {
                                            val viewport = PageViewport.fit(
                                                containerWidth = size.width.toFloat(),
                                                containerHeight = size.height.toFloat(),
                                                pageWidth = bitmap.width.toFloat(),
                                                pageHeight = bitmap.height.toFloat()
                                            )
                                            when (editorMode) {
                                                EditToolMode.DRAW, EditToolMode.HIGHLIGHT -> {
                                                    val isHighlight = editorMode == EditToolMode.HIGHLIGHT
                                                    val strokeArgb = if (isHighlight) highlightColorArgb else drawColorArgb
                                                    val strokePx = if (isHighlight) highlightStrokePx else drawStrokePx
                                                    detectDragGestures(
                                                        onDragStart = { offset ->
                                                            currentStrokePoints.clear()
                                                            activeStrokePage = 0
                                                            viewport.screenToPage(offset.x, offset.y)?.let { start ->
                                                                activeStrokePage = currentPageIndex
                                                                activeStrokeColor = strokeArgb
                                                                activeStrokeWidth = viewport.normalizedStrokeWidth(strokePx)
                                                                currentStrokePoints.add(start)
                                                            }
                                                        },
                                                        onDrag = { change, _ ->
                                                            if (activeStrokePage == currentPageIndex) {
                                                                change.consume()
                                                                viewport.screenToPage(change.position.x, change.position.y)?.let {
                                                                    currentStrokePoints.add(it)
                                                                }
                                                            }
                                                        },
                                                        onDragEnd = {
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
                                                        onDragCancel = { clearTransientGesture() }
                                                    )
                                                }
                                                EditToolMode.SHAPE -> {
                                                    detectDragGestures(
                                                        onDragStart = { offset ->
                                                            viewport.screenToPage(offset.x, offset.y)?.let { start ->
                                                                activeShapeStart = start
                                                                activeShapeEnd = start
                                                            }
                                                        },
                                                        onDrag = { change, _ ->
                                                            if (activeShapeStart != null) {
                                                                change.consume()
                                                                viewport.screenToPageClamped(change.position.x, change.position.y)?.let { end ->
                                                                    activeShapeEnd = end
                                                                }
                                                            }
                                                        },
                                                        onDragEnd = {
                                                            val s = activeShapeStart
                                                            val e = activeShapeEnd
                                                            if (s != null && e != null) {
                                                                val shape = PdfShapeAnnotation(
                                                                    kind = selectedShapeKind,
                                                                    start = s,
                                                                    end = e,
                                                                    colorArgb = shapeColorArgb,
                                                                    strokeWidth = viewport.normalizedStrokeWidth(shapeStrokePx)
                                                                )
                                                                annotationState.updatePage(currentPageIndex, recordHistory = true) { page ->
                                                                    page.copy(shapes = page.shapes + shape)
                                                                }
                                                            }
                                                            clearTransientGesture()
                                                        },
                                                        onDragCancel = { clearTransientGesture() }
                                                    )
                                                }
                                                EditToolMode.REDACT -> {
                                                    detectDragGestures(
                                                        onDragStart = { offset ->
                                                            viewport.screenToPage(offset.x, offset.y)?.let { start ->
                                                                activeRedactStart = start
                                                                activeRedactEnd = start
                                                            }
                                                        },
                                                        onDrag = { change, _ ->
                                                            if (activeRedactStart != null) {
                                                                change.consume()
                                                                viewport.screenToPageClamped(change.position.x, change.position.y)?.let { end ->
                                                                    activeRedactEnd = end
                                                                }
                                                            }
                                                        },
                                                        onDragEnd = {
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
                                                        onDragCancel = { clearTransientGesture() }
                                                    )
                                                }
                                                EditToolMode.TEXT, EditToolMode.EDIT_CONTENT -> Unit
                                            }
                                        }
                                ) {
                                    val viewport = PageViewport.fit(
                                        containerWidth = size.width,
                                        containerHeight = size.height,
                                        pageWidth = bitmap.width.toFloat(),
                                        pageHeight = bitmap.height.toFloat()
                                    )
                                    clipRect(viewport.left, viewport.top, viewport.right, viewport.bottom) {
                                        drawEditableContentOverlays(
                                            viewport = viewport,
                                            textBlocks = currentInspection?.textBlocks.orEmpty(),
                                            contentOps = currentPageContentOps,
                                            selectedBlockId = selectedTextBlockId,
                                            insertPosition = if (editorMode == EditToolMode.EDIT_CONTENT && insertNativeMode) insertPosition else null,
                                            highlightDetectedBlocks = editorMode == EditToolMode.EDIT_CONTENT && !insertNativeMode
                                        )
                                        strokes.forEach { drawNormalizedStroke(it, viewport) }
                                        if (activeStrokePage == currentPageIndex && currentStrokePoints.isNotEmpty()) {
                                            drawNormalizedStroke(
                                                PdfStroke(
                                                    points = currentStrokePoints.toList(),
                                                    colorArgb = activeStrokeColor,
                                                    width = activeStrokeWidth
                                                ),
                                                viewport
                                            )
                                        }
                                        shapes.forEach { drawNormalizedShape(it, viewport) }
                                        val s = activeShapeStart
                                        val e = activeShapeEnd
                                        if (s != null && e != null) {
                                            drawNormalizedShape(
                                                PdfShapeAnnotation(
                                                    kind = selectedShapeKind,
                                                    start = s,
                                                    end = e,
                                                    colorArgb = shapeColorArgb,
                                                    strokeWidth = viewport.normalizedStrokeWidth(shapeStrokePx)
                                                ),
                                                viewport
                                            )
                                        }
                                        drawRedactionPreviewBoxes(
                                            viewport = viewport,
                                            redactions = currentPageRedactions,
                                            activeStart = activeRedactStart,
                                            activeEnd = activeRedactEnd
                                        )
                                    }
                                }

                                if (currentTextAnnotation != null) {
                                    DraggableTextNoteOverlay(
                                        pageIndex = currentPageIndex,
                                        viewport = pageViewport,
                                        annotation = currentTextAnnotation,
                                        onDragStarted = { annotationState.snapshotForUndo() },
                                        onPositionChanged = { newPos ->
                                            annotationState.updatePage(currentPageIndex, recordHistory = false) { page ->
                                                page.copy(text = page.text?.copy(position = newPos))
                                            }
                                        }
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Rendering page $currentPageIndex...",
                                        style = FlippTheme.typography.bodyMd,
                                        color = FlippTheme.colors.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // 2x3 Tools Selector preserving original testTags + adding Edit Text & Redact
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Tools",
                        style = FlippTheme.typography.titleLg,
                        color = InkColor
                    )
                    EditToolMode.entries.chunked(3).forEach { rowModes ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowModes.forEach { mode ->
                                val selected = editorMode == mode
                                CandyShadowSurface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("edit_tool_${mode.name.lowercase()}")
                                        .selectable(
                                            selected = selected,
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            role = Role.RadioButton,
                                            onClick = { editorModeName = mode.name }
                                        ),
                                    containerColor = if (selected) CandyYellow else FlippTheme.colors.surfaceContainerLowest,
                                    shadowOffset = FlippShadow.Sm,
                                    shape = RoundedCornerShape(FlippRadius.Xl)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 70.dp)
                                            .padding(vertical = 8.dp, horizontal = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .background(
                                                    if (selected) FlippTheme.colors.surfaceContainerLowest else mode.badgeColor,
                                                    CircleShape
                                                )
                                                .border(FlippBorders.Ui, InkColor, CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = mode.icon,
                                                contentDescription = null,
                                                tint = InkColor,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Text(
                                            text = mode.label,
                                            style = FlippTheme.typography.labelSm,
                                            color = InkColor,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Contextual Tool Options Card
                StitchConfigCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterMd),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when (editorMode) {
                            EditToolMode.EDIT_CONTENT -> {
                                val selectedBlock = currentInspection?.textBlocks
                                    ?.firstOrNull { it.id == selectedTextBlockId }
                                val hasBlockOp = selectedBlock != null && currentPageContentOps.any {
                                    (it is PdfContentOperation.ReplaceText && it.blockId == selectedBlock.id) ||
                                        (it is PdfContentOperation.DeleteText && it.blockId == selectedBlock.id)
                                }
                                EditContentOptionsPanel(
                                    inspection = currentInspection,
                                    isInspecting = isInspectingPage,
                                    selectedBlock = selectedBlock,
                                    editingText = editingBlockText,
                                    onEditingTextChange = { editingBlockText = it },
                                    onApplyReplace = { block, newText ->
                                        annotationState.upsertContentOperation(
                                            currentPageIndex,
                                            PdfContentOperation.ReplaceText(
                                                pageNumber = currentPageIndex,
                                                blockId = block.id,
                                                originalBounds = block.bounds,
                                                baselineNormY = block.baselineNormY,
                                                originalText = block.text,
                                                newText = newText.trim(),
                                                fontSizePt = block.fontSizePt,
                                                isBold = block.isBold,
                                                isItalic = block.isItalic,
                                                colorArgb = block.colorArgb
                                            )
                                        )
                                    },
                                    onDeleteBlock = { block ->
                                        annotationState.upsertContentOperation(
                                            currentPageIndex,
                                            PdfContentOperation.DeleteText(
                                                pageNumber = currentPageIndex,
                                                blockId = block.id,
                                                originalBounds = block.bounds,
                                                originalText = block.text
                                            )
                                        )
                                    },
                                    onRevertBlock = { block ->
                                        annotationState.revertBlockContentOp(currentPageIndex, block.id)
                                        editingBlockText = block.text
                                    },
                                    hasPendingBlockOp = hasBlockOp,
                                    insertMode = insertNativeMode,
                                    onToggleInsertMode = { insertNativeMode = it },
                                    insertPosition = insertPosition,
                                    insertTextValue = insertTextValue,
                                    onInsertTextValueChange = { insertTextValue = it },
                                    insertFontSizePt = insertFontSizePt,
                                    onInsertFontSizeChange = { insertFontSizePt = it },
                                    insertBold = insertBold,
                                    onToggleInsertBold = { insertBold = !insertBold },
                                    onConfirmInsertText = {
                                        val clean = insertTextValue.trim()
                                        if (clean.isNotEmpty()) {
                                            val pos = insertPosition ?: PagePoint(0.10f, 0.14f)
                                            annotationState.upsertContentOperation(
                                                currentPageIndex,
                                                PdfContentOperation.InsertText(
                                                    pageNumber = currentPageIndex,
                                                    position = pos,
                                                    text = clean,
                                                    fontSizePt = insertFontSizePt,
                                                    isBold = insertBold,
                                                    isItalic = false,
                                                    colorArgb = InkColor.toArgb()
                                                )
                                            )
                                            insertTextValue = ""
                                            insertPosition = null
                                        }
                                    }
                                )
                            }

                            EditToolMode.REDACT -> {
                                RedactOptionsPanel(
                                    pageRedactionCount = currentPageRedactions.size,
                                    totalRedactionCount = annotationState.totalRedactionCount,
                                    onClearPageRedactions = { annotationState.clearPageRedactions(currentPageIndex) }
                                )
                            }

                            EditToolMode.TEXT -> {
                                Text(
                                    text = "Text note (drag on page to position)",
                                    style = FlippTheme.typography.labelMd,
                                    color = InkColor
                                )
                                OutlinedTextField(
                                    value = currentTextAnnotation?.text.orEmpty(),
                                    onValueChange = { value ->
                                        annotationState.updatePage(currentPageIndex, recordHistory = true) { page ->
                                            val updatedText = if (value.isBlank()) {
                                                null
                                            } else {
                                                page.text?.copy(text = value) ?: PdfTextAnnotation(
                                                    text = value,
                                                    position = PagePoint(0.10f, 0.12f),
                                                    colorArgb = textNoteColorArgb,
                                                    fontSize = DEFAULT_TEXT_FONT_SIZE_RATIO
                                                )
                                            }
                                            page.copy(text = updatedText)
                                        }
                                    },
                                    placeholder = {
                                        Text(
                                            text = "Check Clause 4...",
                                            style = FlippTheme.typography.bodyLg
                                        )
                                    },
                                    singleLine = false,
                                    maxLines = 4,
                                    shape = RoundedCornerShape(FlippRadius.Xl),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("edit_pdf_text_note_input")
                                        .semantics { contentDescription = "Annotation text" },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = LightSurfaceContainerLow,
                                        unfocusedContainerColor = LightSurfaceContainerLow,
                                        focusedBorderColor = InkColor,
                                        unfocusedBorderColor = InkColor,
                                        focusedTextColor = InkColor,
                                        unfocusedTextColor = InkColor
                                    )
                                )
                                SwatchPickerRow(
                                    label = "Text color",
                                    swatches = listOf(
                                        "Red" to Color(0xFFD92D20),
                                        "Ink" to InkColor,
                                        "Blue" to Color(0xFF1D4ED8),
                                        "Green" to Color(0xFF128047)
                                    ),
                                    selectedArgb = textNoteColorArgb,
                                    onSelect = { argb ->
                                        textNoteColorArgb = argb
                                        if (currentTextAnnotation != null) {
                                            annotationState.updatePage(currentPageIndex, recordHistory = true) { page ->
                                                page.copy(text = page.text?.copy(colorArgb = argb))
                                            }
                                        }
                                    }
                                )
                            }

                            EditToolMode.HIGHLIGHT -> {
                                SwatchPickerRow(
                                    label = "Highlighter ink",
                                    swatches = listOf(
                                        "Yellow" to Color(0x73FFE01B),
                                        "Pink" to Color(0x73FF7DB1),
                                        "Mint" to Color(0x736BE689),
                                        "Blue" to Color(0x7385C7F2)
                                    ),
                                    selectedArgb = highlightColorArgb,
                                    onSelect = { highlightColorArgb = it }
                                )
                                StrokeWidthSelectorRow(
                                    selectedTier = strokeTier,
                                    onSelectTier = { strokeTier = it }
                                )
                            }

                            EditToolMode.DRAW -> {
                                SwatchPickerRow(
                                    label = "Pen ink",
                                    swatches = listOf(
                                        "Ink" to InkColor,
                                        "Red" to Color(0xFFD92D20),
                                        "Blue" to Color(0xFF1D4ED8),
                                        "Green" to Color(0xFF128047)
                                    ),
                                    selectedArgb = drawColorArgb,
                                    onSelect = { drawColorArgb = it }
                                )
                                StrokeWidthSelectorRow(
                                    selectedTier = strokeTier,
                                    onSelectTier = { strokeTier = it }
                                )
                            }

                            EditToolMode.SHAPE -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    PdfShapeKind.entries.forEach { kind ->
                                        val selected = selectedShapeKind == kind
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .defaultMinSize(minHeight = 48.dp)
                                                .clip(CircleShape)
                                                .background(if (selected) CandyMint else LightSurfaceContainerLow)
                                                .border(FlippBorders.Ui, InkColor, CircleShape)
                                                .selectable(
                                                    selected = selected,
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null,
                                                    role = Role.RadioButton,
                                                    onClick = { selectedShapeKindName = kind.name }
                                                )
                                                .testTag("edit_shape_${kind.name.lowercase()}"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = kind.label,
                                                style = FlippTheme.typography.labelMd,
                                                color = InkColor
                                            )
                                        }
                                    }
                                }
                                SwatchPickerRow(
                                    label = "Shape color",
                                    swatches = listOf(
                                        "Red" to Color(0xFFD92D20),
                                        "Ink" to InkColor,
                                        "Blue" to Color(0xFF1D4ED8),
                                        "Green" to Color(0xFF128047)
                                    ),
                                    selectedArgb = shapeColorArgb,
                                    onSelect = { shapeColorArgb = it }
                                )
                                StrokeWidthSelectorRow(
                                    selectedTier = strokeTier,
                                    onSelectTier = { strokeTier = it }
                                )
                            }
                        }
                    }
                }
            }

            3 -> {
                StitchInlineProgressCard(
                    label = progressController.statusLabel.ifBlank { "Saving edits..." },
                    progress = progressController.progress,
                    detail = progressController.detail.ifBlank {
                        "Rewriting content streams, redactions, and vector annotations locally"
                    }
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

@Composable
internal fun DraggableTextNoteOverlay(
    pageIndex: Int,
    viewport: PageViewport,
    annotation: PdfTextAnnotation,
    onDragStarted: () -> Unit,
    onPositionChanged: (PagePoint) -> Unit
) {
    val density = LocalDensity.current
    val currentPos by rememberUpdatedState(annotation.position)
    val latestOnDragStarted by rememberUpdatedState(onDragStarted)
    val latestOnPositionChanged by rememberUpdatedState(onPositionChanged)
    val pageWidthDp = with(density) { viewport.width.toDp() }
    val pageHeightDp = with(density) { viewport.height.toDp() }

    Box(
        modifier = Modifier
            .offset { IntOffset(viewport.left.roundToInt(), viewport.top.roundToInt()) }
            .size(pageWidthDp, pageHeightDp)
            .clipToBounds()
    ) {
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        (annotation.position.x * viewport.width).roundToInt(),
                        (annotation.position.y * viewport.height).roundToInt()
                    )
                }
                .background(CandyPink.copy(alpha = 0.92f), RoundedCornerShape(999.dp))
                .border(FlippBorders.Ui, InkColor, RoundedCornerShape(999.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("draggable_text_note")
                .semantics { contentDescription = "Draggable text note: ${annotation.text}" }
                .pointerInput(pageIndex, viewport) {
                    var dragOrigin = currentPos
                    var totalDx = 0f
                    var totalDy = 0f
                    detectDragGestures(
                        onDragStart = {
                            dragOrigin = currentPos
                            totalDx = 0f
                            totalDy = 0f
                            latestOnDragStarted()
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            totalDx += dragAmount.x
                            totalDy += dragAmount.y
                            val updated = PagePoint(
                                x = (dragOrigin.x + totalDx / viewport.width).coerceIn(0f, 0.92f),
                                y = (dragOrigin.y + totalDy / viewport.height).coerceIn(0f, 0.92f)
                            )
                            latestOnPositionChanged(updated)
                        }
                    )
                }
        ) {
            val baseSp = (annotation.fontSize * viewport.width / density.density).coerceIn(11f, 24f)
            Text(
                text = annotation.text,
                fontSize = (baseSp / density.fontScale.coerceAtLeast(0.5f)).sp,
                fontWeight = FontWeight.Bold,
                color = Color(annotation.colorArgb)
            )
        }
    }
}

@Composable
internal fun SwatchPickerRow(
    label: String,
    swatches: List<Pair<String, Color>>,
    selectedArgb: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = FlippTheme.typography.labelMd,
            color = InkColor
        )
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            swatches.forEach { (name, color) ->
                val argb = color.toArgb()
                val isSelected = selectedArgb == argb
                Box(
                    modifier = Modifier
                        .sizeIn(
                            minWidth = FlippSpacing.MinTouchTarget,
                            minHeight = FlippSpacing.MinTouchTarget
                        )
                        .clip(CircleShape)
                        .testTag("edit_swatch_${name.lowercase()}")
                        .selectable(
                            selected = isSelected,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.RadioButton,
                            onClick = { onSelect(argb) }
                        )
                        .semantics { contentDescription = "$label $name" },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(color, CircleShape)
                            .border(
                                width = if (isSelected) 3.dp else 1.5.dp,
                                color = InkColor,
                                shape = CircleShape
                            )
                    )
                }
            }
        }
    }
}

@Composable
internal fun StrokeWidthSelectorRow(
    selectedTier: Int,
    onSelectTier: (Int) -> Unit
) {
    val tiers = listOf("Fine", "Medium", "Bold")
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Stroke",
            style = FlippTheme.typography.labelMd,
            color = InkColor
        )
        tiers.forEachIndexed { tier, label ->
            val selected = selectedTier == tier
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = FlippSpacing.MinTouchTarget)
                    .clip(CircleShape)
                    .background(if (selected) CandyYellow else LightSurfaceContainerLow)
                    .border(FlippBorders.Ui, InkColor, CircleShape)
                    .selectable(
                        selected = selected,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.RadioButton,
                        onClick = { onSelectTier(tier) }
                    )
                    .testTag("edit_stroke_${label.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = FlippTheme.typography.labelSm,
                    color = InkColor
                )
            }
        }
    }
}

private fun DrawScope.drawNormalizedStroke(stroke: PdfStroke, viewport: PageViewport) {
    if (stroke.points.isEmpty()) return
    val color = Color(stroke.colorArgb)
    val width = viewport.screenStrokeWidth(stroke.width).coerceAtLeast(1f)
    if (stroke.points.size == 1) {
        val point = viewport.pageToScreen(stroke.points.first())
        drawCircle(color = color, radius = width / 2f, center = Offset(point.x, point.y))
        return
    }
    val path = Path().apply {
        val first = viewport.pageToScreen(stroke.points.first())
        moveTo(first.x, first.y)
        stroke.points.drop(1).forEach { pagePoint ->
            val point = viewport.pageToScreen(pagePoint)
            lineTo(point.x, point.y)
        }
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun DrawScope.drawNormalizedShape(shape: PdfShapeAnnotation, viewport: PageViewport) {
    val color = Color(shape.colorArgb)
    val width = viewport.screenStrokeWidth(shape.strokeWidth).coerceAtLeast(2f)
    val p1 = viewport.pageToScreen(shape.start)
    val p2 = viewport.pageToScreen(shape.end)
    when (shape.kind) {
        PdfShapeKind.LINE -> {
            drawLine(
                color = color,
                start = Offset(p1.x, p1.y),
                end = Offset(p2.x, p2.y),
                strokeWidth = width,
                cap = StrokeCap.Round
            )
        }
        PdfShapeKind.RECTANGLE -> {
            val left = minOf(p1.x, p2.x)
            val top = minOf(p1.y, p2.y)
            drawRect(
                color = color,
                topLeft = Offset(left, top),
                size = Size(abs(p2.x - p1.x), abs(p2.y - p1.y)),
                style = Stroke(width = width, join = StrokeJoin.Round)
            )
        }
        PdfShapeKind.OVAL -> {
            val left = minOf(p1.x, p2.x)
            val top = minOf(p1.y, p2.y)
            drawOval(
                color = color,
                topLeft = Offset(left, top),
                size = Size(abs(p2.x - p1.x), abs(p2.y - p1.y)),
                style = Stroke(width = width)
            )
        }
    }
}
