package com.example

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.components.CandyIcons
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
import com.example.ui.components.formatByteSize
import com.example.ui.components.saveScratchArtifactToUri
import com.example.ui.components.shareScratchArtifact
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

private const val MAX_CACHED_PREVIEW_PAGES = 28
private const val PREVIEW_BATCH_SIZE = 8

@Composable
fun CompressPdfScreen(
    onBack: () -> Unit,
    initialUri: Uri? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val colors = FlippTheme.colors

    // 1: Idle, 2: Ready, 3: Processing, 4: Completed, 5: Error
    var stage by rememberSaveable { mutableIntStateOf(if (initialUri != null) 2 else 1) }
    var selectedPdfUri by rememberSaveable { mutableStateOf(initialUri) }
    var pdfFileName by rememberSaveable { mutableStateOf("") }
    var originalSizeBytes by rememberSaveable { mutableLongStateOf(0L) }
    var compressedSizeBytes by rememberSaveable { mutableLongStateOf(0L) }
    var totalPages by rememberSaveable { mutableIntStateOf(1) }
    var selectedPresetName by rememberSaveable { mutableStateOf(PdfCompressionPreset.RECOMMENDED.apiLevel) }
    var optimizedImageCount by rememberSaveable { mutableIntStateOf(0) }

    // Bounded lazy page thumbnail cache keyed by 0-based page index (never capped to 4 pages)
    val pageThumbnails = remember { mutableStateMapOf<Int, ImageBitmap>() }
    val previewListState = rememberLazyListState()

    var progressVal by remember { mutableFloatStateOf(0f) }
    var progressDetail by remember { mutableStateOf("Preparing document optimization...") }
    var errorMessage by rememberSaveable { mutableStateOf("") }
    var savedNotice by rememberSaveable { mutableStateOf<String?>(null) }
    var activeRunToken by remember { mutableIntStateOf(0) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    val tempCompressedFileState = rememberToolScratchArtifactState("compress_pdf")
    var tempCompressedFile by tempCompressedFileState

    val selectedPreset = remember(selectedPresetName) {
        PdfCompressionPreset.fromLevelString(selectedPresetName)
    }

    LaunchedEffect(initialUri) {
        if (initialUri != null && pdfFileName.isEmpty()) {
            val (resolvedName, sizeBytes, count) = withContext(Dispatchers.IO) {
                val name = FileUtils.getFileName(context, initialUri)
                val sz = try {
                    context.contentResolver.openAssetFileDescriptor(initialUri, "r")?.use { it.length.coerceAtLeast(0L) } ?: 0L
                } catch (_: Exception) {
                    0L
                }
                val pages = try {
                    PdfUtils.getPdfPageCount(context, initialUri).coerceAtLeast(1)
                } catch (_: Exception) {
                    1
                }
                Triple(name, sz, pages)
            }
            pdfFileName = resolvedName
            originalSizeBytes = sizeBytes
            totalPages = count
        }
    }

    // Stream thumbnails on demand as the user scrolls through all pages in the PDF.
    LaunchedEffect(stage, selectedPdfUri, totalPages) {
        val uri = selectedPdfUri
        if (stage != 2 || uri == null || totalPages <= 0) return@LaunchedEffect

        snapshotFlow {
            val visible = previewListState.layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) {
                0 to minOf(totalPages - 1, PREVIEW_BATCH_SIZE - 1)
            } else {
                visible.first().index to visible.last().index
            }
        }
            .distinctUntilChanged()
            .collectLatest { (firstVisible, lastVisible) ->
                val windowStart = (firstVisible - 2).coerceAtLeast(0)
                val windowEnd = (lastVisible + PREVIEW_BATCH_SIZE).coerceAtMost(totalPages - 1)
                val missingIndices = (windowStart..windowEnd).filter { idx -> !pageThumbnails.containsKey(idx) }
                if (missingIndices.isEmpty()) return@collectLatest

                val batchStart = missingIndices.first()
                val batchEnd = (missingIndices.last()).coerceAtMost(batchStart + PREVIEW_BATCH_SIZE - 1)
                val batchCount = (batchEnd - batchStart + 1).coerceAtLeast(1)

                val rendered = withContext(Dispatchers.IO) {
                    loadPdfThumbnailRange(
                        context = context,
                        pdfUri = uri,
                        startPage = batchStart,
                        count = batchCount,
                        maxThumbEdge = 360
                    )
                }
                if (rendered.isNotEmpty() && selectedPdfUri == uri) {
                    rendered.forEach { (idx, bmp) ->
                        pageThumbnails[idx] = bmp.asImageBitmap()
                    }
                    if (pageThumbnails.size > MAX_CACHED_PREVIEW_PAGES) {
                        val anchor = (firstVisible + lastVisible) / 2
                        val toRemove = pageThumbnails.keys
                            .sortedByDescending { abs(it - anchor) }
                            .take(pageThumbnails.size - MAX_CACHED_PREVIEW_PAGES)
                        toRemove.forEach { pageThumbnails.remove(it) }
                    }
                }
            }
    }

    DisposableEffect(Unit) {
        onDispose {
            pageThumbnails.clear()
        }
    }

    LaunchedEffect(stage, tempCompressedFile) {
        if (stage == 4 && !tempCompressedFileState.isAvailable) {
            stage = if (selectedPdfUri != null) 2 else 1
        }
    }

    fun resetState() {
        activeRunToken += 1
        activeJob?.cancel()
        activeJob = null
        pageThumbnails.clear()
        tempCompressedFileState.clear()
        selectedPdfUri = null
        pdfFileName = ""
        originalSizeBytes = 0L
        compressedSizeBytes = 0L
        optimizedImageCount = 0
        totalPages = 1
        progressVal = 0f
        progressDetail = "Preparing document optimization..."
        errorMessage = ""
        savedNotice = null
        stage = 1
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                val pickToken = ++activeRunToken
                activeJob?.cancel()
                pageThumbnails.clear()
                selectedPdfUri = uri
                savedNotice = null
                tempCompressedFileState.clear()
                activeJob = coroutineScope.launch(Dispatchers.IO) {
                    var resolvedName = FileUtils.getFileName(context, uri)
                    var resolvedSize = 0L
                    try {
                        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) {
                                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                                if (nameIdx != -1) resolvedName = cursor.getString(nameIdx) ?: resolvedName
                                if (sizeIdx != -1) resolvedSize = cursor.getLong(sizeIdx)
                            }
                        }
                    } catch (_: Exception) {
                    }
                    if (resolvedSize <= 0L) {
                        resolvedSize = try {
                            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length.coerceAtLeast(0L) } ?: 0L
                        } catch (_: Exception) {
                            0L
                        }
                    }

                    try {
                        val count = PdfUtils.getPdfPageCount(context, uri).coerceAtLeast(1)
                        withContext(Dispatchers.Main) {
                            if (pickToken != activeRunToken) return@withContext
                            pdfFileName = resolvedName
                            originalSizeBytes = resolvedSize
                            totalPages = count
                            stage = 2
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLogger.e("CompressPdfScreen", "Error opening PDF", e)
                        val pdfError = PdfErrorMapper.fromThrowable(e)
                        withContext(Dispatchers.Main) {
                            if (pickToken != activeRunToken) return@withContext
                            errorMessage = pdfError.toUserMessage(
                                passwordLockedMessage = "This PDF is password-protected. Unlock it first before compressing.",
                                fallbackMessage = "Could not open this PDF. Check that it is valid and not password-protected."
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
                artifactState = tempCompressedFileState,
                destinationUri = uri,
                successToast = "Optimized PDF saved!",
                failureToastPrefix = "Error saving",
                onSuccess = { savedNotice = "Saved via Android Files. You can save again or share." },
                onMissingArtifact = { stage = if (selectedPdfUri != null) 2 else 1 }
            )
        }
    )

    fun startCompression() {
        if (stage == 3) return
        val uri = selectedPdfUri ?: return
        val runToken = ++activeRunToken
        activeJob?.cancel()
        stage = 3
        progressVal = 0.08f
        progressDetail = "Reading PDF structure..."
        savedNotice = null
        optimizedImageCount = 0

        activeJob = coroutineScope.launch(Dispatchers.IO) {
            var lastPostedProgress = 0.08f
            try {
                var metrics: PdfCompressionMetrics? = null
                val artifact = ScratchFileManager.createArtifact(context.cacheDir, "compressed_document_", ".pdf") { fos ->
                    metrics = PdfUtils.compressPdfWithMetrics(
                        context = context,
                        pdfUri = uri,
                        level = selectedPreset.apiLevel,
                        outputStream = fos,
                        onProgress = { prog, msg ->
                            val delta = prog - lastPostedProgress
                            if (delta >= 0.04f || prog >= 0.99f) {
                                lastPostedProgress = prog
                                coroutineScope.launch(Dispatchers.Main) {
                                    if (runToken == activeRunToken && stage == 3) {
                                        progressVal = prog
                                        progressDetail = msg
                                    }
                                }
                            }
                        }
                    )
                }
                if (runToken != activeRunToken) {
                    artifact.close()
                    return@launch
                }
                val newSize = artifact.length()
                tempCompressedFileState.publish(artifact)
                withContext(Dispatchers.Main) {
                    if (runToken != activeRunToken) return@withContext
                    if (originalSizeBytes <= 0L && metrics != null) {
                        originalSizeBytes = metrics!!.originalBytes
                    }
                    compressedSizeBytes = newSize
                    optimizedImageCount = metrics?.imagesOptimized ?: 0
                    progressVal = 1f
                    progressDetail = "Optimization complete"
                    stage = 4
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("CompressPdfScreen", "Compression failed", e)
                val pdfError = PdfErrorMapper.fromThrowable(e)
                withContext(Dispatchers.Main) {
                    if (runToken != activeRunToken) return@withContext
                    tempCompressedFileState.clear()
                    errorMessage = pdfError.toUserMessage(
                        passwordLockedMessage = "This PDF is password-protected. Unlock it first before compressing.",
                        fallbackMessage = "Compression failed. Unable to optimize this PDF."
                    )
                    stage = 5
                }
            }
        }
    }

    val measuredSavingsPercent: Int = if (originalSizeBytes > 0L && compressedSizeBytes > 0L && compressedSizeBytes < originalSizeBytes) {
        (((originalSizeBytes - compressedSizeBytes).toDouble() / originalSizeBytes.toDouble()) * 100.0).toInt()
    } else {
        0
    }

    StitchToolScaffold(
        title = "Compress PDF",
        onBack = onBack,
        onReset = if (stage != 1) ({ resetState() }) else null,
        resetLabel = "Reset Compress PDF",
        bottomBar = if (stage == 2) {
            {
                StitchStickyActionFooter(
                    text = "Compress PDF",
                    icon = CandyIcons.Compress,
                    onClick = { startCompression() },
                    containerColor = colors.candyYellow,
                    shadowColor = colors.shadow,
                    testTag = "compress_action_button"
                )
            }
        } else {
            null
        }
    ) {
        when (stage) {
            1 -> {
                StitchToolEmptyState(
                    heroKind = ToolHeroKind.COMPRESS,
                    title = "Compress PDF",
                    subtitle = "Shrink oversized PDFs by optimizing embedded images and internal streams right on your device.",
                    primaryButtonText = "Choose PDF",
                    primaryButtonIcon = CandyIcons.Compress,
                    onPrimaryClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                    showDashedDropZone = true,
                    dropZoneTitle = "Tap to choose a PDF",
                    dropZoneSubtitle = "100% offline • Balanced, Maximum, or Lossless",
                    featureRows = listOf(
                        ToolFeatureHighlight(
                            icon = CandyIcons.Compress,
                            badgeColor = colors.candyYellow,
                            title = "Smart image & stream compression",
                            description = "Re-encodes heavy embedded images and packs PDF object streams rapidly."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.Description,
                            badgeColor = colors.candyMint,
                            title = "Full page gallery & exact metrics",
                            description = "Browse every page before optimizing and inspect real byte savings."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.ShieldCheck,
                            badgeColor = colors.candyLavender,
                            title = "100% private & offline",
                            description = "Documents stay on your device with zero uploads."
                        )
                    )
                )
            }

            2 -> {
                val meta = if (originalSizeBytes > 0L) {
                    "$totalPages pages • ${formatByteSize(originalSizeBytes)}"
                } else {
                    "$totalPages pages"
                }
                StitchSelectedDocumentCard(
                    fileName = pdfFileName.ifEmpty { "document.pdf" },
                    metadata = meta,
                    badgeIcon = CandyIcons.Compress,
                    badgeColor = colors.candyYellow,
                    containerColor = colors.candyLavender,
                    onChangeClick = { pdfPicker.launch(arrayOf("application/pdf")) }
                )

                StitchConfigCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterLg),
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                    ) {
                        Text(
                            text = "Compression Level",
                            style = FlippTheme.typography.titleLg,
                            color = InkColor
                        )
                        Text(
                            text = "Choose how aggressively embedded images and internal streams are compressed.",
                            style = FlippTheme.typography.bodyMd,
                            color = colors.onSurfaceVariant
                        )

                        PdfCompressionPreset.entries.forEach { preset ->
                            val isSelected = selectedPreset == preset
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .clip(RoundedCornerShape(FlippRadius.Md))
                                    .background(
                                        if (isSelected) colors.candyYellow.copy(alpha = 0.28f) else colors.surfaceContainerLow,
                                        RoundedCornerShape(FlippRadius.Md)
                                    )
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) InkColor else colors.outlineVariant,
                                        shape = RoundedCornerShape(FlippRadius.Md)
                                    )
                                    .selectable(
                                        selected = isSelected,
                                        role = Role.RadioButton,
                                        onClick = { selectedPresetName = preset.apiLevel }
                                    )
                                    .testTag("compress_preset_${preset.apiLevel}")
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .border(2.dp, InkColor, CircleShape)
                                        .padding(4.dp)
                                ) {
                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(InkColor, CircleShape)
                                        )
                                    }
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = preset.title,
                                            style = FlippTheme.typography.titleMd,
                                            color = InkColor
                                        )
                                        if (preset == PdfCompressionPreset.RECOMMENDED) {
                                            Box(
                                                modifier = Modifier
                                                    .background(colors.candyMint, CircleShape)
                                                    .border(1.dp, InkColor, CircleShape)
                                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = "Default",
                                                    style = FlippTheme.typography.labelSm,
                                                    color = InkColor
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = preset.subtitle,
                                        style = FlippTheme.typography.bodyMd,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Page preview",
                        style = FlippTheme.typography.titleMd,
                        color = InkColor
                    )
                    Box(
                        modifier = Modifier
                            .background(colors.surfaceContainerLowest, CircleShape)
                            .border(FlippBorders.Ui, InkColor, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (totalPages == 1) "1 page" else "All $totalPages pages",
                            style = FlippTheme.typography.labelSm,
                            color = InkColor
                        )
                    }
                }

                LazyRow(
                    state = previewListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("compress_pages_preview_list"),
                    contentPadding = PaddingValues(end = FlippSpacing.GutterSm),
                    horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                ) {
                    items(count = totalPages, key = { idx -> idx }) { pageIndex ->
                        val pageNumber = pageIndex + 1
                        val thumb = pageThumbnails[pageIndex]
                        Box(
                            modifier = Modifier
                                .width(92.dp)
                                .height(124.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceContainerLowest)
                                .border(FlippBorders.Ui, InkColor, RoundedCornerShape(14.dp))
                                .testTag("compress_page_preview_$pageNumber")
                                .semantics {
                                    contentDescription = "Page $pageNumber preview"
                                }
                        ) {
                            if (thumb != null) {
                                Image(
                                    bitmap = thumb,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(colors.surfaceContainerLow),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "P$pageNumber",
                                        style = FlippTheme.typography.labelMd,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Clip
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(6.dp)
                                    .background(colors.candyYellow, CircleShape)
                                    .border(1.dp, InkColor, CircleShape)
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "$pageNumber",
                                    style = FlippTheme.typography.labelSm,
                                    color = InkColor
                                )
                            }
                        }
                    }
                }
            }

            3 -> {
                StitchInlineProgressCard(
                    label = "Compressing PDF...",
                    progress = progressVal,
                    detail = progressDetail
                )
            }

            4 -> {
                val baseName = pdfFileName.substringBeforeLast(".").ifBlank { "document" }
                val summaryLine = if (originalSizeBytes > 0L && measuredSavingsPercent > 0) {
                    "Reduced $measuredSavingsPercent% • ${formatByteSize(originalSizeBytes)} → ${formatByteSize(compressedSizeBytes)}"
                } else {
                    "Optimized size: ${formatByteSize(compressedSizeBytes)}"
                }

                StitchCompletionCard(
                    title = "Optimization Complete!",
                    metadata = summaryLine,
                    saveLabel = "Save Optimized PDF",
                    onSaveClick = { pdfSaver.launch("${baseName}_compressed.pdf") },
                    onShareClick = {
                        shareScratchArtifact(context, tempCompressedFile, "application/pdf", "Share optimized PDF")
                    },
                    resetLabel = "New File",
                    onResetClick = { resetState() },
                    savedNotice = savedNotice
                )

                StitchConfigCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterLg),
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                    ) {
                        Text(
                            text = "MEASURED FILE SIZE",
                            style = FlippTheme.typography.labelSm,
                            color = colors.onSurfaceVariant
                        )

                        if (originalSizeBytes > 0L) {
                            val ratio = (compressedSizeBytes.toFloat() / originalSizeBytes.toFloat()).coerceIn(0.06f, 1f)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(14.dp)
                                    .clip(CircleShape)
                                    .background(colors.surfaceContainerLow, CircleShape)
                                    .border(FlippBorders.Ui, InkColor, CircleShape)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(ratio)
                                        .fillMaxHeight()
                                        .background(colors.candyMint, CircleShape)
                                )
                            }
                        }

                        if (originalSizeBytes > 0L) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Original Size", style = FlippTheme.typography.bodyMd, color = colors.onSurfaceVariant)
                                Text(formatByteSize(originalSizeBytes), style = FlippTheme.typography.monoSm, color = InkColor)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Optimized Size", style = FlippTheme.typography.bodyMd, color = colors.onSurfaceVariant)
                            Text(formatByteSize(compressedSizeBytes), style = FlippTheme.typography.monoSm, color = colors.success)
                        }
                        if (originalSizeBytes > 0L) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Measured Change", style = FlippTheme.typography.bodyMd, color = colors.onSurfaceVariant)
                                Text(
                                    text = if (measuredSavingsPercent > 0) {
                                        "-$measuredSavingsPercent% smaller"
                                    } else {
                                        "Already compact"
                                    },
                                    style = FlippTheme.typography.labelMd,
                                    color = if (measuredSavingsPercent > 0) colors.success else colors.onSurfaceVariant
                                )
                            }
                        }
                        if (optimizedImageCount > 0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Images Optimized", style = FlippTheme.typography.bodyMd, color = colors.onSurfaceVariant)
                                Text("$optimizedImageCount", style = FlippTheme.typography.monoSm, color = InkColor)
                            }
                        }
                    }
                }

                if (originalSizeBytes > 0L && measuredSavingsPercent == 0) {
                    val hint = if (selectedPreset == PdfCompressionPreset.LOSSLESS) {
                        "Lossless optimization preserves all pixels identically. Switch to Balanced or Maximum to compress embedded images."
                    } else {
                        "This PDF's embedded images and streams are already compact, so further lossy re-encoding was skipped to preserve clarity."
                    }
                    StitchInfoCallout(text = hint)
                }
            }

            5 -> {
                StitchErrorCard(
                    message = errorMessage.ifEmpty { "Failed to compress this PDF." },
                    retryLabel = "Try Again",
                    onRetry = { stage = if (selectedPdfUri != null) 2 else 1 }
                )
            }
        }
    }
}
