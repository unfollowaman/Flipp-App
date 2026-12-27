package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.CandyIconButton
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyPillButton
import com.example.ui.components.StitchCompletionCard
import com.example.ui.components.StitchConfigCard
import com.example.ui.components.StitchErrorCard
import com.example.ui.components.StitchInfoCallout
import com.example.ui.components.StitchInlineProgressCard
import com.example.ui.components.StitchSelectedDocumentCard
import com.example.ui.components.StitchStickyActionFooter
import com.example.ui.components.StitchToolEmptyState
import com.example.ui.components.StitchToolScaffold
import com.example.ui.components.ToolFeatureHighlight
import com.example.ui.components.ToolHeroKind
import com.example.ui.components.clipHorizontalViewport
import com.example.ui.components.elasticOverscroll
import com.example.ui.components.formatByteSize
import com.example.ui.components.rememberToolProgressController
import com.example.ui.components.saveScratchArtifactToUri
import com.example.ui.components.shareScratchArtifact
import com.example.ui.theme.CandyCoral
import com.example.ui.theme.CandyLavender
import com.example.ui.theme.CandyMint
import com.example.ui.theme.CandyYellow
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import com.example.ui.theme.LightOutlineVariant
import com.example.ui.theme.LightSurfaceContainerLow
import com.example.PdfErrorMapper
import com.example.toUserMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private data class SessionSignaturePreset(
    val id: String,
    val label: String,
    val mode: String, // "DRAW" or "TYPE"
    val typedText: String = "",
    val strokes: List<List<Offset>> = emptyList(),
    val padWidth: Float = 400f,
    val padHeight: Float = 160f,
    val inkColorName: String = "Black"
)

@Composable
fun SignPdfScreen(
    onBack: () -> Unit,
    initialUri: Uri? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    // 1: Idle, 2: Workspace, 3: Processing, 4: Completed, 5: Error
    var stage by rememberSaveable { mutableIntStateOf(if (initialUri != null) 2 else 1) }
    var selectedPdfUriString by rememberSaveable { mutableStateOf(initialUri?.toString()) }
    val selectedPdfUri = remember(selectedPdfUriString) { selectedPdfUriString?.let(Uri::parse) }
    var pdfFileName by rememberSaveable { mutableStateOf("document.pdf") }
    var fileSizeStr by rememberSaveable { mutableStateOf<String?>(null) }
    var totalPages by rememberSaveable { mutableIntStateOf(1) }
    var currentPageIndex by rememberSaveable { mutableIntStateOf(1) }
    var pageThumb by remember { mutableStateOf<Bitmap?>(null) }
    var viewportMaxEdgePx by remember { mutableIntStateOf(0) }
    var savedNotice by rememberSaveable { mutableStateOf<String?>(null) }
    var errorMessage by rememberSaveable { mutableStateOf("") }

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

    // Upload mode (owned by ToolSessionViewModel across configuration changes)
    var uploadedSignatureBitmap by rememberToolBitmapState("sign_pdf", "uploaded_sig")

    // Session-only saved signatures (D8 Option A — in-memory only, zero DB)
    val sessionSignatures = remember {
        mutableStateListOf(
            SessionSignaturePreset(id = "full_name", label = "Full Name", mode = "TYPE", typedText = "Alex Morgan"),
            SessionSignaturePreset(id = "initials", label = "Initials", mode = "TYPE", typedText = "A.M.")
        )
    }
    var selectedPresetId by rememberSaveable { mutableStateOf<String?>(null) }

    // Draggable placement in normalized [0..1] page coordinates
    var sigPosX by rememberSaveable { mutableFloatStateOf(0.50f) }
    var sigPosY by rememberSaveable { mutableFloatStateOf(0.72f) }

    val progressController = rememberToolProgressController()
    var activeRunToken by remember { mutableIntStateOf(0) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    val tempSignedFileState = rememberToolScratchArtifactState("sign_pdf")
    var tempSignedFile by tempSignedFileState

    LaunchedEffect(initialUri) {
        if (initialUri != null && fileSizeStr == null) {
            val (resolvedName, resolvedSize, count) = withContext(Dispatchers.IO) {
                val name = FileUtils.getFileName(context, initialUri)
                val size = FileUtils.getFileSizeString(context, initialUri)
                val pages = try {
                    PdfUtils.getPdfPageCount(context, initialUri).coerceAtLeast(1)
                } catch (_: Exception) {
                    1
                }
                Triple(name, size, pages)
            }
            pdfFileName = resolvedName
            fileSizeStr = resolvedSize
            totalPages = count
        }
    }

    // Recover gracefully if configuration change disposed in-memory scratch artifact
    LaunchedEffect(stage, tempSignedFile) {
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
        activeRunToken += 1
        activeJob?.cancel()
        activeJob = null
        selectedPdfUriString = null
        pdfFileName = "document.pdf"
        fileSizeStr = null
        totalPages = 1
        currentPageIndex = 1
        pageThumb = null
        drawPaths.clear()
        currentPath.clear()
        persistedDrawPaths = emptyList()
        val oldUploaded = uploadedSignatureBitmap
        uploadedSignatureBitmap = null
        if (oldUploaded != null && !oldUploaded.isRecycled) {
            oldUploaded.recycle()
        }
        selectedPresetId = null
        savedNotice = null
        errorMessage = ""
        progressController.reset()
        tempSignedFileState.clear()
        stage = 1
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                val pickToken = ++activeRunToken
                activeJob?.cancel()
                tempSignedFileState.clear()
                savedNotice = null
                selectedPdfUriString = uri.toString()
                activeJob = coroutineScope.launch(Dispatchers.IO) {
                    try {
                        val resolvedName = FileUtils.getFileName(context, uri)
                        val resolvedSize = FileUtils.getFileSizeString(context, uri)
                        val pages = PdfUtils.getPdfPageCount(context, uri).coerceAtLeast(1)
                        withContext(Dispatchers.Main) {
                            if (pickToken != activeRunToken) return@withContext
                            pdfFileName = resolvedName
                            fileSizeStr = resolvedSize
                            totalPages = pages
                            currentPageIndex = 1
                            stage = 2
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLogger.e("SignPdfScreen", "Failed opening PDF", e)
                        val pdfError = PdfErrorMapper.fromThrowable(e)
                        withContext(Dispatchers.Main) {
                            if (pickToken != activeRunToken) return@withContext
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
                            val previous = uploadedSignatureBitmap
                            uploadedSignatureBitmap = bmp
                            if (previous != null && previous !== bmp && !previous.isRecycled) {
                                previous.recycle()
                            }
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
            val scaleX = width / drawPadSize.width.coerceAtLeast(1).toFloat()
            val scaleY = height / drawPadSize.height.coerceAtLeast(1).toFloat()
            drawPaths.forEach { stroke ->
                if (stroke.size == 1) {
                    canvas.drawCircle(stroke[0].x * scaleX, stroke[0].y * scaleY, 3.5f, paint)
                } else {
                    for (i in 0 until stroke.size - 1) {
                        canvas.drawLine(
                            stroke[i].x * scaleX,
                            stroke[i].y * scaleY,
                            stroke[i + 1].x * scaleX,
                            stroke[i + 1].y * scaleY,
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

        val runToken = ++activeRunToken
        activeJob?.cancel()
        savedNotice = null
        stage = 3
        progressController.begin(
            initialFraction = 0.06f,
            label = "Stamping signature...",
            detail = "Preparing signature overlay..."
        )
        val reportProgress = progressController.createThrottledDispatcher(coroutineScope) {
            runToken == activeRunToken && stage == 3
        }

        val ownsBitmap = signMode != "UPLOAD"
        val sigBmp = createSignatureBitmap()
        val pageSnapshot = currentPageIndex
        val posXSnapshot = sigPosX.coerceIn(0.05f, 0.65f)
        val posYSnapshot = sigPosY.coerceIn(0.05f, 0.85f)

        activeJob = coroutineScope.launch(Dispatchers.IO) {
            try {
                val artifact = ScratchFileManager.createArtifact(context.cacheDir, "signed_", ".pdf") { fos ->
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
                if (runToken != activeRunToken) {
                    artifact.close()
                    return@launch
                }
                tempSignedFileState.publish(artifact)
                withContext(Dispatchers.Main) {
                    if (runToken != activeRunToken) return@withContext
                    progressController.finishCleanly(
                        finalLabel = "Complete!",
                        finalDetail = "Embedded signature on page $pageSnapshot"
                    )
                    if (runToken != activeRunToken) return@withContext
                    stage = 4
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("SignPdfScreen", "Signing PDF failed", e)
                val pdfError = PdfErrorMapper.fromThrowable(e)
                withContext(Dispatchers.Main) {
                    if (runToken != activeRunToken) return@withContext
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

                // Signature creation mode tabs (Draw / Type / Upload)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("DRAW" to "Draw", "TYPE" to "Type", "UPLOAD" to "Upload").forEach { (mode, label) ->
                        val selected = signMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(CircleShape)
                                .background(if (selected) CandyYellow else LightSurfaceContainerLow)
                                .border(FlippBorders.Ui, InkColor, CircleShape)
                                .selectable(
                                    selected = selected,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.RadioButton,
                                    onClick = { signMode = mode }
                                )
                                .testTag("sign_mode_${mode.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = FlippTheme.typography.labelMd,
                                color = InkColor
                            )
                        }
                    }
                }

                // Draw / Type / Upload Workspace Card
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = when (signMode) {
                                "DRAW" -> "Draw signature"
                                "UPLOAD" -> "Upload signature"
                                else -> "Type signature"
                            },
                            style = FlippTheme.typography.titleLg,
                            color = InkColor
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (signMode == "DRAW") {
                                CandyPillButton(
                                    text = "Clear",
                                    onClick = {
                                        drawPaths.clear()
                                        currentPath.clear()
                                        persistedDrawPaths = emptyList()
                                        selectedPresetId = null
                                    },
                                    containerColor = FlippTheme.colors.surfaceContainerLowest,
                                    contentColor = InkColor,
                                    visualHeight = 36.dp,
                                    testTag = "sign_clear_button"
                                )
                            }
                            if (signMode != "UPLOAD") {
                                CandyPillButton(
                                    text = "Save",
                                    onClick = ::saveCurrentSignatureToSession,
                                    containerColor = CandyMint,
                                    contentColor = InkColor,
                                    visualHeight = 36.dp,
                                    testTag = "sign_save_session_button"
                                )
                            }
                        }
                    }

                    StitchConfigCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(FlippSpacing.GutterMd),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            when (signMode) {
                                "DRAW" -> {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(140.dp)
                                            .clip(RoundedCornerShape(FlippRadius.Default))
                                            .background(LightSurfaceContainerLow)
                                            .border(FlippBorders.Ui, InkColor, RoundedCornerShape(FlippRadius.Default))
                                            .onSizeChanged { drawPadSize = it }
                                            .testTag("sign_draw_pad")
                                            .pointerInput(Unit) {
                                                detectDragGestures(
                                                    onDragStart = { offset ->
                                                        currentPath.clear()
                                                        currentPath.add(offset)
                                                        selectedPresetId = null
                                                    },
                                                    onDrag = { change, _ ->
                                                        change.consume()
                                                        currentPath.add(change.position)
                                                    },
                                                    onDragEnd = {
                                                        if (currentPath.isNotEmpty()) {
                                                            drawPaths.add(currentPath.toList())
                                                            currentPath.clear()
                                                            persistedDrawPaths = drawPaths.map { it.toList() }
                                                        }
                                                    },
                                                    onDragCancel = { currentPath.clear() }
                                                )
                                            }
                                    ) {
                                        ComposeCanvas(modifier = Modifier.fillMaxSize()) {
                                            drawPaths.forEach { path ->
                                                for (i in 0 until path.size - 1) {
                                                    drawLine(
                                                        color = activeInkColor,
                                                        start = path[i],
                                                        end = path[i + 1],
                                                        strokeWidth = 6f,
                                                        cap = StrokeCap.Round
                                                    )
                                                }
                                            }
                                            for (i in 0 until currentPath.size - 1) {
                                                drawLine(
                                                    color = activeInkColor,
                                                    start = currentPath[i],
                                                    end = currentPath[i + 1],
                                                    strokeWidth = 6f,
                                                    cap = StrokeCap.Round
                                                )
                                            }
                                        }
                                    }
                                    HorizontalDivider(color = LightOutlineVariant, thickness = 1.5.dp)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "INK: ${signColorName.uppercase()}",
                                            style = FlippTheme.typography.labelSm,
                                            color = FlippTheme.colors.onSurfaceVariant
                                        )
                                        Text(
                                            text = "SIGN HERE",
                                            style = FlippTheme.typography.labelSm,
                                            color = FlippTheme.colors.onSurfaceVariant
                                        )
                                    }
                                }

                                "TYPE" -> {
                                    OutlinedTextField(
                                        value = typedName,
                                        onValueChange = {
                                            typedName = it
                                            selectedPresetId = null
                                        },
                                        singleLine = true,
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("sign_typed_input")
                                            .semantics { contentDescription = "Typed signature name" },
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = LightSurfaceContainerLow,
                                            unfocusedContainerColor = LightSurfaceContainerLow,
                                            focusedBorderColor = InkColor,
                                            unfocusedBorderColor = InkColor,
                                            focusedTextColor = InkColor,
                                            unfocusedTextColor = InkColor
                                        )
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(92.dp)
                                            .clip(RoundedCornerShape(FlippRadius.Default))
                                            .background(LightSurfaceContainerLow)
                                            .border(FlippBorders.Ui, InkColor, RoundedCornerShape(FlippRadius.Default)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = typedName.ifBlank { "Alex Morgan" },
                                            fontSize = 30.sp,
                                            fontStyle = FontStyle.Italic,
                                            fontWeight = FontWeight.Bold,
                                            color = activeInkColor
                                        )
                                    }
                                }

                                else -> {
                                    CandyPillButton(
                                        text = if (uploadedSignatureBitmap != null) "Signature Image Ready" else "Choose Signature Image",
                                        onClick = { imagePicker.launch(arrayOf("image/*")) },
                                        containerColor = if (uploadedSignatureBitmap != null) CandyMint else LightSurfaceContainerLow,
                                        contentColor = InkColor,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            // Ink color selector pills
                            if (signMode != "UPLOAD") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf("Black", "Blue", "Red", "Green").forEach { name ->
                                        val selected = signColorName == name
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .defaultMinSize(minHeight = 44.dp)
                                                .clip(CircleShape)
                                                .background(if (selected) CandyYellow else LightSurfaceContainerLow)
                                                .border(FlippBorders.Ui, InkColor, CircleShape)
                                                .selectable(
                                                    selected = selected,
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null,
                                                    role = Role.RadioButton,
                                                    onClick = { signColorName = name }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = name,
                                                style = FlippTheme.typography.labelSm,
                                                color = InkColor
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Session-only Saved Signatures (g24 + D8 Option A)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Saved signatures (session)",
                        style = FlippTheme.typography.titleLg,
                        color = InkColor
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clipHorizontalViewport()
                    ) {
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .elasticOverscroll(Orientation.Horizontal),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(sessionSignatures, key = { it.id }) { preset ->
                                val selected = selectedPresetId == preset.id
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clip(CircleShape)
                                        .background(if (selected) CandyYellow else FlippTheme.colors.surfaceContainerLowest)
                                        .border(FlippBorders.Ui, InkColor, CircleShape)
                                        .selectable(
                                            selected = selected,
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            role = Role.RadioButton,
                                            onClick = {
                                                selectedPresetId = preset.id
                                                signColorName = preset.inkColorName
                                                if (preset.mode == "DRAW") {
                                                    signMode = "DRAW"
                                                    drawPaths.clear()
                                                    drawPaths.addAll(preset.strokes)
                                                    persistedDrawPaths = drawPaths.map { it.toList() }
                                                } else {
                                                    signMode = "TYPE"
                                                    typedName = preset.typedText
                                                }
                                            }
                                        )
                                        .padding(horizontal = 16.dp, vertical = 10.dp)
                                        .testTag("sign_preset_${preset.id}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (selected) Icons.Rounded.Check else CandyIcons.Draw,
                                            contentDescription = null,
                                            tint = InkColor,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = preset.label,
                                            style = FlippTheme.typography.labelLg,
                                            color = InkColor
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Page switcher + Draggable Signature Placement Preview
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Place on page $currentPageIndex",
                            style = FlippTheme.typography.titleMd,
                            color = InkColor
                        )
                        if (totalPages > 1) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                CandyIconButton(
                                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Previous page",
                                    onClick = { if (currentPageIndex > 1) currentPageIndex-- },
                                    enabled = currentPageIndex > 1,
                                    visualSize = 36.dp
                                )
                                Text(
                                    text = "$currentPageIndex / $totalPages",
                                    style = FlippTheme.typography.monoSm,
                                    color = InkColor
                                )
                                CandyIconButton(
                                    icon = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = "Next page",
                                    onClick = { if (currentPageIndex < totalPages) currentPageIndex++ },
                                    enabled = currentPageIndex < totalPages,
                                    visualSize = 36.dp
                                )
                            }
                        }
                    }

                    StitchConfigCard {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(300.dp)
                                .padding(10.dp)
                                .clip(RoundedCornerShape(FlippRadius.Default))
                                .background(MaterialTheme.colorScheme.background)
                                .border(FlippBorders.Ui, InkColor, RoundedCornerShape(FlippRadius.Default))
                        ) {
                            val density = LocalDensity.current
                            val boxWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                            val boxHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
                            val adaptiveEdge = PdfBitmapCache.computeAdaptivePageMaxEdge(
                                viewportWidthPx = boxWidthPx.roundToInt(),
                                viewportHeightPx = boxHeightPx.roundToInt()
                            )
                            SideEffect {
                                if (adaptiveEdge != viewportMaxEdgePx) {
                                    viewportMaxEdgePx = adaptiveEdge
                                }
                            }
                            val latestX by rememberUpdatedState(sigPosX)
                            val latestY by rememberUpdatedState(sigPosY)

                            val bmp = pageThumb?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
                            val viewport = if (bmp != null) {
                                PageViewport.fit(
                                    containerWidth = boxWidthPx,
                                    containerHeight = boxHeightPx,
                                    pageWidth = bmp.width.toFloat(),
                                    pageHeight = bmp.height.toFloat()
                                )
                            } else {
                                PageViewport(0f, 0f, boxWidthPx, boxHeightPx)
                            }
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Page $currentPageIndex preview",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Fit
                                )
                            } else {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Page $currentPageIndex",
                                        style = FlippTheme.typography.labelLg,
                                        color = FlippTheme.colors.onSurfaceVariant
                                    )
                                }
                            }

                            val viewportWidthDp = with(density) { viewport.width.toDp() }
                            val viewportHeightDp = with(density) { viewport.height.toDp() }
                            val overlayWidthDp = with(density) { (viewport.width * 0.34f).coerceAtLeast(88f * density.density).toDp() }
                            val uploadedPreview = uploadedSignatureBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }

                            Box(
                                modifier = Modifier
                                    .offset {
                                        IntOffset(
                                            viewport.left.roundToInt(),
                                            viewport.top.roundToInt()
                                        )
                                    }
                                    .size(viewportWidthDp, viewportHeightDp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .offset {
                                            IntOffset(
                                                (sigPosX * viewport.width).roundToInt(),
                                                (sigPosY * viewport.height).roundToInt()
                                            )
                                        }
                                        .width(overlayWidthDp)
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(FlippTheme.colors.surfaceContainerLowest.copy(alpha = 0.92f))
                                        .border(2.dp, activeInkColor, RoundedCornerShape(12.dp))
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                        .testTag("sign_draggable_overlay")
                                        .semantics { contentDescription = "Draggable signature preview" }
                                        .pointerInput(viewport) {
                                            var startX = latestX
                                            var startY = latestY
                                            var accDx = 0f
                                            var accDy = 0f
                                            val pageW = viewport.width.coerceAtLeast(1f)
                                            val pageH = viewport.height.coerceAtLeast(1f)
                                            detectDragGestures(
                                                onDragStart = {
                                                    startX = latestX
                                                    startY = latestY
                                                    accDx = 0f
                                                    accDy = 0f
                                                },
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    accDx += dragAmount.x
                                                    accDy += dragAmount.y
                                                    sigPosX = (startX + accDx / pageW).coerceIn(0.05f, 0.65f)
                                                    sigPosY = (startY + accDy / pageH).coerceIn(0.05f, 0.82f)
                                                }
                                            )
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    when {
                                        signMode == "DRAW" && drawPaths.isNotEmpty() -> {
                                            val padW = drawPadSize.width.coerceAtLeast(1).toFloat()
                                            val padH = drawPadSize.height.coerceAtLeast(1).toFloat()
                                            ComposeCanvas(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(36.dp)
                                            ) {
                                                val scaleX = size.width / padW
                                                val scaleY = size.height / padH
                                                drawPaths.forEach { stroke ->
                                                    for (i in 0 until stroke.size - 1) {
                                                        drawLine(
                                                            color = activeInkColor,
                                                            start = Offset(stroke[i].x * scaleX, stroke[i].y * scaleY),
                                                            end = Offset(stroke[i + 1].x * scaleX, stroke[i + 1].y * scaleY),
                                                            strokeWidth = 3f,
                                                            cap = StrokeCap.Round
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        signMode == "UPLOAD" && uploadedPreview != null -> {
                                            Image(
                                                bitmap = uploadedPreview.asImageBitmap(),
                                                contentDescription = "Uploaded signature preview",
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(36.dp),
                                                contentScale = ContentScale.Fit
                                            )
                                        }
                                        signMode == "UPLOAD" -> {
                                            Text(
                                                text = "Upload sig",
                                                fontSize = 13.sp,
                                                fontStyle = FontStyle.Italic,
                                                fontWeight = FontWeight.Bold,
                                                color = activeInkColor
                                            )
                                        }
                                        signMode == "DRAW" -> {
                                            Text(
                                                text = "Draw above",
                                                fontSize = 13.sp,
                                                fontStyle = FontStyle.Italic,
                                                fontWeight = FontWeight.Bold,
                                                color = activeInkColor
                                            )
                                        }
                                        else -> {
                                            Text(
                                                text = typedName.ifBlank { "Alex Morgan" },
                                                fontSize = 16.sp,
                                                fontStyle = FontStyle.Italic,
                                                fontWeight = FontWeight.Bold,
                                                color = activeInkColor,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                StitchInfoCallout(
                    text = "Drag the signature box to position it. You will choose the save folder with Android Files when exporting.",
                    icon = CandyIcons.Folder
                )
            }

            3 -> {
                StitchInlineProgressCard(
                    label = progressController.statusLabel.ifEmpty { "Stamping signature..." },
                    progress = progressController.progress,
                    detail = progressController.detail.ifEmpty { "Embedding signature onto page $currentPageIndex locally on your device" }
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
