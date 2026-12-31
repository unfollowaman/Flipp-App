package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import com.example.ui.components.CandyIcons
import com.example.ui.components.StitchCompletionCard
import com.example.ui.components.StitchErrorCard
import com.example.ui.components.StitchInfoCallout
import com.example.ui.components.StitchInlineProgressCard
import com.example.ui.components.StitchSelectedDocumentCard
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
import com.example.ui.theme.CandyYellow
import com.example.ui.theme.InkColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SignPdfScreen(
    onBack: () -> Unit,
    initialUri: Uri? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val recordSessionFile = LocalRecordSessionFile.current

    val workflow = rememberToolWorkflowHost(
        toolKey = "sign_pdf",
        initialStage = if (initialUri != null) 2 else 1
    )
    // 1: Idle, 2: Workspace, 3: Processing, 4: Completed, 5: Error
    var stage by workflow.stageState
    var selectedPdfUriString by rememberSaveable { mutableStateOf(initialUri?.toString()) }
    val selectedPdfUri = remember(selectedPdfUriString) { selectedPdfUriString?.let(Uri::parse) }
    var pdfFileName by rememberToolTextState("sign_pdf", "pdfFileName", "document.pdf")
    var fileSizeStr by rememberToolSessionValueState<String?>("sign_pdf", "fileSizeStr", null)
    var totalPages by rememberToolSessionValueState("sign_pdf", "totalPages", 1)
    var currentPageIndex by rememberSaveable { mutableIntStateOf(1) }
    var pageThumb by remember { mutableStateOf<Bitmap?>(null) }
    var viewportMaxEdgePx by remember { mutableIntStateOf(0) }
    var savedNotice by workflow.savedNoticeState
    var errorMessage by workflow.errorMessageState

    // Sign Mode: "DRAW", "TYPE", "UPLOAD"
    var signMode by rememberSaveable { mutableStateOf("DRAW") }
    var signColorName by rememberSaveable { mutableStateOf("Black") }
    val activeInkColor = when (signColorName) {
        "Blue" -> Color(0xFF1E40AF)
        "Red" -> Color(0xFFDC2626)
        "Green" -> Color(0xFF15803D)
        else -> InkColor
    }

    // Type signature mode
    var typedName by rememberSaveable { mutableStateOf("Alex Morgan") }

    // Draw signature pad (backed by ToolSessionViewModel to survive rotation)
    var persistedDrawPaths by rememberToolStrokesState("sign_pdf", "drawn_strokes")
    val drawPaths = remember { mutableStateListOf<List<Offset>>().apply { addAll(persistedDrawPaths) } }
    val currentPath = remember { mutableStateListOf<Offset>() }
    var drawPadSize by remember { mutableStateOf(IntSize(400, 160)) }
    var strokeSourceWidth by rememberToolSessionValueState("sign_pdf", "stroke_src_w", 0f)
    var strokeSourceHeight by rememberToolSessionValueState("sign_pdf", "stroke_src_h", 0f)

    // Upload mode (owned by ToolSessionViewModel across configuration changes)
    var uploadedSignatureBitmap by rememberToolBitmapState("sign_pdf", "uploaded_sig")

    // Session-only saved signatures (owned by ToolSessionViewModel across rotation — zero DB)
    val sessionSignatures by rememberToolSessionValueState(
        toolKey = "sign_pdf",
        fieldKey = "session_signatures",
        initialValue = mutableStateListOf(
            SessionSignaturePreset(id = "full_name", label = "Full Name", mode = "TYPE", typedText = "Alex Morgan"),
            SessionSignaturePreset(id = "initials", label = "Initials", mode = "TYPE", typedText = "A.M.")
        )
    )
    var selectedPresetId by rememberSaveable { mutableStateOf<String?>(null) }

    // Draggable placement in normalized [0..1] page coordinates
    var sigPosX by rememberSaveable { mutableFloatStateOf(0.50f) }
    var sigPosY by rememberSaveable { mutableFloatStateOf(0.72f) }

    val progressController = workflow.progressController
    val tempSignedFileState = rememberToolScratchArtifactState("sign_pdf")
    var tempSignedFile by tempSignedFileState

    LaunchedEffect(initialUri) {
        if (initialUri != null && fileSizeStr == null) {
            try {
                val (resolvedName, resolvedSize, count) = withContext(Dispatchers.IO) {
                    FileUtils.tryTakePersistableReadPermission(context, initialUri)
                    val name = FileUtils.getFileName(context, initialUri)
                    val size = FileUtils.getFileSizeString(context, initialUri)
                    val pages = PdfUtils.getPdfPageCount(context, initialUri).coerceAtLeast(1)
                    Triple(name, size, pages)
                }
                pdfFileName = resolvedName
                fileSizeStr = resolvedSize
                totalPages = count
                recordSessionFile(initialUri, count)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("SignPdfScreen", "Error opening initial PDF", e)
                val pdfError = PdfErrorMapper.fromThrowable(e)
                errorMessage = pdfError.toUserMessage(
                    passwordLockedMessage = "This PDF is password-protected. Unlock it first before signing.",
                    fallbackMessage = "Could not open this PDF file."
                )
                stage = 5
            }
        }
    }

    // Recover gracefully if configuration change or process death disposed scratch artifact or interrupted processing
    LaunchedEffect(stage, tempSignedFile) {
        workflow.reconcileAfterRestore(hasSelectedInput = selectedPdfUri != null)
        if (stage == 4 && !tempSignedFileState.isAvailable) {
            stage = if (selectedPdfUri != null) 2 else 1
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            // Cached page bitmaps belong to PdfBitmapCache; uploadedSignatureBitmap lives in ToolSessionViewModel.
            pageThumb = null
        }
    }

    // Load page preview cleanly when page changes and prefetch +/-1 neighbor pages
    LaunchedEffect(stage, selectedPdfUri, currentPageIndex, viewportMaxEdgePx, totalPages) {
        val uri = selectedPdfUri
        if (stage != 2 || uri == null || viewportMaxEdgePx <= 0) return@LaunchedEffect
        val targetMaxEdge = viewportMaxEdgePx
        PdfBitmapCache.getCachedPageBitmap(uri, currentPageIndex - 1, targetMaxEdge)?.let { cached ->
            pageThumb = cached
        }
        try {
            val bmp = withContext(Dispatchers.IO) {
                loadPdfPageBitmap(context, uri, currentPageIndex - 1, maxPageEdge = targetMaxEdge)
            }
            pageThumb = bmp
            withContext(Dispatchers.IO) {
                for (neighborZeroIdx in listOf(currentPageIndex - 2, currentPageIndex)) {
                    if (neighborZeroIdx in 0 until totalPages &&
                        PdfBitmapCache.getCachedPageBitmap(uri, neighborZeroIdx, targetMaxEdge) == null
                    ) {
                        PdfBitmapCache.getOrRenderPageBitmap(context, uri, neighborZeroIdx, targetMaxEdge)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.w("SignPdfScreen", "Could not render page preview", e)
        }
    }

    fun resetAll() {
        workflow.reset(targetStage = 1)
        selectedPdfUriString = null
        pdfFileName = "document.pdf"
        fileSizeStr = null
        totalPages = 1
        currentPageIndex = 1
        pageThumb = null
        drawPaths.clear()
        currentPath.clear()
        persistedDrawPaths = emptyList()
        strokeSourceWidth = 0f
        strokeSourceHeight = 0f
        uploadedSignatureBitmap = null
        selectedPresetId = null
        tempSignedFileState.clear()
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                tempSignedFileState.clear()
                savedNotice = null
                selectedPdfUriString = uri.toString()
                workflow.launchWork { pickToken ->
                    try {
                        val (resolvedName, resolvedSize, pages) = workflow.runInterruptibleIo {
                            FileUtils.tryTakePersistableReadPermission(context, uri)
                            val name = FileUtils.getFileName(context, uri)
                            val size = FileUtils.getFileSizeString(context, uri)
                            val count = PdfUtils.getPdfPageCount(context, uri).coerceAtLeast(1)
                            Triple(name, size, count)
                        }
                        withContext(Dispatchers.Main) {
                            if (!workflow.isCurrentRun(pickToken)) return@withContext
                            pdfFileName = resolvedName
                            fileSizeStr = resolvedSize
                            totalPages = pages
                            currentPageIndex = 1
                            recordSessionFile(uri, pages)
                            stage = 2
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLogger.e("SignPdfScreen", "Failed opening PDF", e)
                        val pdfError = PdfErrorMapper.fromThrowable(e)
                        withContext(Dispatchers.Main) {
                            if (!workflow.isCurrentRun(pickToken)) return@withContext
                            errorMessage = pdfError.toUserMessage(
                                passwordLockedMessage = "This PDF is password-protected. Unlock it first before signing.",
                                fallbackMessage = "Could not open this PDF file."
                            )
                            stage = 5
                        }
                    }
                }
            }
        }
    )

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                coroutineScope.launch(Dispatchers.IO) {
                    val bmp = ImageUtils.decodeNormalizedBitmap(context, uri, 800)
                    withContext(Dispatchers.Main) {
                        if (bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
                            uploadedSignatureBitmap = bmp
                            selectedPresetId = null
                        } else {
                            Toast.makeText(context, "Could not decode signature image.", Toast.LENGTH_SHORT).show()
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
                artifactState = tempSignedFileState,
                destinationUri = uri,
                successToast = "Signed PDF saved!",
                failureToastPrefix = "Error saving PDF",
                onSavedUri = { savedUri -> recordSessionFile(savedUri, totalPages) },
                onSuccess = { savedNotice = "Saved via Android Files. You can save another copy or share anytime." },
                onMissingArtifact = { stage = if (selectedPdfUri != null) 2 else 1 }
            )
        }
    )

    fun createSignatureBitmap(): Bitmap {
        val width = 480
        val height = 180
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val androidInk = when (signColorName) {
            "Blue" -> android.graphics.Color.rgb(30, 64, 175)
            "Red" -> android.graphics.Color.rgb(220, 38, 38)
            "Green" -> android.graphics.Color.rgb(21, 128, 61)
            else -> android.graphics.Color.rgb(17, 17, 17)
        }

        if (signMode == "DRAW") {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = androidInk
                strokeWidth = 7f
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            val srcW = (if (strokeSourceWidth > 0f) strokeSourceWidth else drawPadSize.width.toFloat()).coerceAtLeast(1f)
            val srcH = (if (strokeSourceHeight > 0f) strokeSourceHeight else drawPadSize.height.toFloat()).coerceAtLeast(1f)
            val uniformScale = minOf(width / srcW, height / srcH)
            val offsetX = (width - srcW * uniformScale) / 2f
            val offsetY = (height - srcH * uniformScale) / 2f
            drawPaths.forEach { stroke ->
                if (stroke.size == 1) {
                    canvas.drawCircle(stroke[0].x * uniformScale + offsetX, stroke[0].y * uniformScale + offsetY, 3.5f, paint)
                } else {
                    for (i in 0 until stroke.size - 1) {
                        canvas.drawLine(
                            stroke[i].x * uniformScale + offsetX,
                            stroke[i].y * uniformScale + offsetY,
                            stroke[i + 1].x * uniformScale + offsetX,
                            stroke[i + 1].y * uniformScale + offsetY,
                            paint
                        )
                    }
                }
            }
        } else if (signMode == "UPLOAD") {
            val existing = uploadedSignatureBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
            if (existing != null) {
                bitmap.recycle()
                return existing
            }
        } else {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = androidInk
                textSize = 58f
                typeface = android.graphics.Typeface.create(
                    android.graphics.Typeface.SERIF,
                    android.graphics.Typeface.ITALIC
                )
            }
            canvas.drawText(typedName.ifBlank { "Alex Morgan" }, 24f, 118f, paint)
        }
        return bitmap
    }

    fun saveCurrentSignatureToSession() {
        val nextIndex = sessionSignatures.size + 1
        val preset = if (signMode == "DRAW" && drawPaths.isNotEmpty()) {
            SessionSignaturePreset(
                id = "drawn_$nextIndex",
                label = "Drawn #$nextIndex",
                mode = "DRAW",
                strokes = drawPaths.map { it.toList() },
                padWidth = drawPadSize.width.coerceAtLeast(1).toFloat(),
                padHeight = drawPadSize.height.coerceAtLeast(1).toFloat(),
                inkColorName = signColorName
            )
        } else {
            val clean = typedName.trim().ifBlank { "Signature #$nextIndex" }
            SessionSignaturePreset(
                id = "typed_$nextIndex",
                label = clean.take(16),
                mode = "TYPE",
                typedText = clean,
                inkColorName = signColorName
            )
        }
        sessionSignatures.add(preset)
        selectedPresetId = preset.id
        Toast.makeText(context, "Saved '${preset.label}' for this session", Toast.LENGTH_SHORT).show()
    }

    fun applySignature() {
        if (stage == 3) return
        val uri = selectedPdfUri ?: return
        if (signMode == "DRAW" && drawPaths.isEmpty()) {
            Toast.makeText(context, "Draw your signature or pick a saved signature first.", Toast.LENGTH_SHORT).show()
            return
        }
        val activeUploaded = uploadedSignatureBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
        if (signMode == "UPLOAD" && activeUploaded == null) {
            Toast.makeText(context, "Choose a signature image first.", Toast.LENGTH_SHORT).show()
            return
        }
        if (signMode == "TYPE" && typedName.isBlank()) {
            Toast.makeText(context, "Type your signature name first.", Toast.LENGTH_SHORT).show()
            return
        }

        savedNotice = null
        stage = 3
        progressController.begin(
            initialFraction = 0.06f,
            label = "Stamping signature...",
            detail = "Preparing signature overlay..."
        )

        val ownsBitmap = signMode != "UPLOAD"
        val sigBmp = createSignatureBitmap()
        val pageSnapshot = currentPageIndex
        val posXSnapshot = sigPosX.coerceIn(0.05f, 0.65f)
        val posYSnapshot = sigPosY.coerceIn(0.05f, 0.85f)

        workflow.launchWork { runToken ->
            val reportProgress = progressController.createThrottledDispatcher(workflow.scope) {
                workflow.isCurrentRun(runToken) && stage == 3
            }
            try {
                val artifact = workflow.runInterruptibleIo {
                    ScratchFileManager.createArtifact(context.cacheDir, "signed_", ".pdf") { fos ->
                        PdfUtils.signPdf(
                            context = context,
                            pdfUri = uri,
                            signatureBitmap = sigBmp,
                            pageIndex = pageSnapshot,
                            xRatio = posXSnapshot,
                            yRatio = posYSnapshot,
                            widthRatio = 0.34f,
                            heightRatio = 0.14f,
                            outputStream = fos,
                            onProgress = reportProgress
                        )
                    }
                }
                if (!workflow.isCurrentRun(runToken)) {
                    artifact.close()
                    return@launchWork
                }
                tempSignedFileState.publish(artifact)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    progressController.finishCleanly(
                        finalLabel = "Complete!",
                        finalDetail = "Embedded signature on page $pageSnapshot"
                    )
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    stage = 4
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("SignPdfScreen", "Signing PDF failed", e)
                val pdfError = PdfErrorMapper.fromThrowable(e)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    tempSignedFileState.clear()
                    errorMessage = pdfError.toUserMessage(
                        passwordLockedMessage = "This PDF is password-protected. Unlock it first before signing.",
                        fallbackMessage = "Signing failed. Unable to stamp signature."
                    )
                    stage = 5
                }
            } finally {
                if (ownsBitmap && !sigBmp.isRecycled) {
                    sigBmp.recycle()
                }
            }
        }
    }

    val suggestedOutputName = remember(pdfFileName) {
        val stem = pdfFileName.substringBeforeLast(".").ifBlank { "document" }
        "${stem}_signed.pdf"
    }

    StitchToolScaffold(
        title = "Sign PDF",
        onBack = onBack,
        onReset = if (stage != 1) ::resetAll else null,
        bottomBar = {
            if (stage == 2) {
                StitchStickyActionFooter(
                    text = "Sign & Save PDF",
                    onClick = ::applySignature,
                    containerColor = CandyCoral,
                    shadowColor = CandyLavender,
                    testTag = "sign_pdf_save_button"
                )
            }
        }
    ) {
        when (stage) {
            1 -> {
                StitchToolEmptyState(
                    heroKind = ToolHeroKind.SIGN_PDF,
                    title = "Sign PDF",
                    subtitle = "Draw or reuse your signature and place it anywhere on the page.",
                    primaryButtonText = "Sign a Document",
                    primaryButtonIcon = CandyIcons.Draw,
                    onPrimaryClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                    showDashedDropZone = true,
                    dropZoneTitle = "Tap to choose a PDF",
                    dropZoneSubtitle = "100% offline • Stored only on device",
                    primaryButtonTestTag = "sign_pdf_choose_button",
                    featureRows = listOf(
                        ToolFeatureHighlight(
                            icon = CandyIcons.Draw,
                            badgeColor = CandyMint,
                            title = "Smooth ink pad",
                            description = "Draw with your finger or stylus, type, or upload."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.WorkspacePremium,
                            badgeColor = CandyLavender,
                            title = "Session signature reuse",
                            description = "Reuse your name or initials in one tap during this session."
                        )
                    )
                )
            }

            2 -> {
                val metaText = buildString {
                    append("Page $currentPageIndex of $totalPages")
                    if (!fileSizeStr.isNullOrBlank()) {
                        append(" • ")
                        append(fileSizeStr)
                    }
                }
                StitchSelectedDocumentCard(
                    fileName = pdfFileName.ifBlank { "document.pdf" },
                    metadata = metaText,
                    onChangeClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                    badgeIcon = CandyIcons.Description,
                    badgeColor = CandyYellow,
                    containerColor = CandyLavender
                )

                SignModeSelectorRow(
                    signMode = signMode,
                    onSelectMode = { signMode = it }
                )

                SignatureWorkspaceCard(
                    signMode = signMode,
                    signColorName = signColorName,
                    activeInkColor = activeInkColor,
                    typedName = typedName,
                    onTypedNameChange = {
                        typedName = it
                        selectedPresetId = null
                    },
                    drawPaths = drawPaths,
                    currentPath = currentPath,
                    uploadedSignatureBitmap = uploadedSignatureBitmap,
                    onDrawPadSizeChanged = { newSize ->
                        if (newSize.width > 0 && newSize.height > 0) {
                            if (drawPaths.isNotEmpty() && strokeSourceWidth > 0f && strokeSourceHeight > 0f &&
                                (kotlin.math.abs(strokeSourceWidth - newSize.width.toFloat()) > 1f ||
                                    kotlin.math.abs(strokeSourceHeight - newSize.height.toFloat()) > 1f)
                            ) {
                                val normalized = normalizeSignatureStrokes(
                                    strokes = drawPaths.toList(),
                                    sourceWidth = strokeSourceWidth,
                                    sourceHeight = strokeSourceHeight,
                                    targetWidth = newSize.width.toFloat(),
                                    targetHeight = newSize.height.toFloat()
                                )
                                drawPaths.clear()
                                drawPaths.addAll(normalized)
                                persistedDrawPaths = drawPaths.map { it.toList() }
                                strokeSourceWidth = newSize.width.toFloat()
                                strokeSourceHeight = newSize.height.toFloat()
                            } else if (strokeSourceWidth <= 0f || strokeSourceHeight <= 0f) {
                                strokeSourceWidth = newSize.width.toFloat()
                                strokeSourceHeight = newSize.height.toFloat()
                            }
                            drawPadSize = newSize
                        }
                    },
                    onStrokeStart = { offset ->
                        currentPath.clear()
                        currentPath.add(offset)
                        if (drawPadSize.width > 0 && drawPadSize.height > 0) {
                            strokeSourceWidth = drawPadSize.width.toFloat()
                            strokeSourceHeight = drawPadSize.height.toFloat()
                        }
                        selectedPresetId = null
                    },
                    onStrokeDrag = { pt -> currentPath.add(pt) },
                    onStrokeEnd = {
                        if (currentPath.isNotEmpty()) {
                            drawPaths.add(currentPath.toList())
                            currentPath.clear()
                            persistedDrawPaths = drawPaths.map { it.toList() }
                        }
                    },
                    onStrokeCancel = { currentPath.clear() },
                    onClearDrawPad = {
                        drawPaths.clear()
                        currentPath.clear()
                        persistedDrawPaths = emptyList()
                        strokeSourceWidth = 0f
                        strokeSourceHeight = 0f
                        selectedPresetId = null
                    },
                    onSaveToSession = ::saveCurrentSignatureToSession,
                    onPickUploadImage = { imagePicker.launch(arrayOf("image/*")) },
                    onSelectInkColor = { signColorName = it }
                )

                SavedSessionSignaturesStrip(
                    sessionSignatures = sessionSignatures,
                    selectedPresetId = selectedPresetId,
                    onSelectPreset = { preset ->
                        selectedPresetId = preset.id
                        signColorName = preset.inkColorName
                        if (preset.mode == "DRAW") {
                            signMode = "DRAW"
                            drawPaths.clear()
                            val targetW = drawPadSize.width.coerceAtLeast(1).toFloat()
                            val targetH = drawPadSize.height.coerceAtLeast(1).toFloat()
                            val normalized = normalizeSignatureStrokes(
                                strokes = preset.strokes,
                                sourceWidth = preset.padWidth,
                                sourceHeight = preset.padHeight,
                                targetWidth = targetW,
                                targetHeight = targetH
                            )
                            drawPaths.addAll(normalized)
                            persistedDrawPaths = drawPaths.map { it.toList() }
                            strokeSourceWidth = targetW
                            strokeSourceHeight = targetH
                        } else {
                            signMode = "TYPE"
                            typedName = preset.typedText
                        }
                    }
                )

                SignaturePlacementPreviewSection(
                    currentPageIndex = currentPageIndex,
                    totalPages = totalPages,
                    onPreviousPage = { if (currentPageIndex > 1) currentPageIndex-- },
                    onNextPage = { if (currentPageIndex < totalPages) currentPageIndex++ },
                    viewportMaxEdgePx = viewportMaxEdgePx,
                    onViewportMaxEdgeChanged = { viewportMaxEdgePx = it },
                    pageThumb = pageThumb,
                    sigPosX = sigPosX,
                    sigPosY = sigPosY,
                    onPositionChanged = { newX, newY ->
                        sigPosX = newX
                        sigPosY = newY
                    },
                    signMode = signMode,
                    drawPaths = drawPaths,
                    drawPadSize = drawPadSize,
                    uploadedSignatureBitmap = uploadedSignatureBitmap,
                    typedName = typedName,
                    activeInkColor = activeInkColor
                )

                StitchInfoCallout(
                    text = "Drag the signature box to position it. You will choose the save folder with Android Files when exporting.",
                    icon = CandyIcons.Folder
                )
            }

            3 -> {
                StitchInlineProgressCard(
                    label = progressController.statusLabel.ifEmpty { "Stamping signature..." },
                    progress = progressController.progress,
                    detail = progressController.detail.ifEmpty { "Embedding signature onto page $currentPageIndex locally on your device" },
                    operationKey = workflow.currentRunToken,
                    onCancel = { workflow.cancelProcessing(hasSelectedInput = selectedPdfUri != null) }
                )
            }

            4 -> {
                val outSize = tempSignedFile?.file?.takeIf { it.exists() }?.length()?.let(::formatByteSize)
                val completeMeta = buildString {
                    append("Signed page $currentPageIndex")
                    if (!outSize.isNullOrBlank()) {
                        append(" • ")
                        append(outSize)
                    }
                }
                StitchCompletionCard(
                    title = "PDF Signed Successfully!",
                    metadata = completeMeta,
                    saveLabel = "Save Signed PDF",
                    resetLabel = "Sign Another",
                    onSaveClick = { pdfSaver.launch(suggestedOutputName) },
                    onShareClick = {
                        shareScratchArtifact(
                            context = context,
                            artifact = tempSignedFile,
                            mimeType = "application/pdf",
                            chooserTitle = "Share Signed PDF"
                        )
                    },
                    onResetClick = ::resetAll,
                    savedNotice = savedNotice
                )
            }

            5 -> {
                StitchErrorCard(
                    message = errorMessage.ifEmpty { "Failed to sign the selected PDF document." },
                    onRetry = { stage = if (selectedPdfUri != null) 2 else 1 },
                    retryLabel = "Try Again"
                )
            }
        }
    }
}
