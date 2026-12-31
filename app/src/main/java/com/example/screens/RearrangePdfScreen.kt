package com.example

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyPillButton
import com.example.ui.components.RearrangeLayoutMode
import com.example.ui.components.RearrangeLayoutToggle
import com.example.ui.components.RearrangePageGridView
import com.example.ui.components.RearrangePageListView
import com.example.ui.components.StitchCompletionCard
import com.example.ui.components.StitchErrorCard
import com.example.ui.components.StitchInlineProgressCard
import com.example.ui.components.StitchSelectedDocumentCard
import com.example.ui.components.StitchStickyActionFooter
import com.example.ui.components.StitchToolEmptyState
import com.example.ui.components.StitchToolScaffold
import com.example.ui.components.ToolFeatureHighlight
import com.example.ui.components.ToolHeroKind
import com.example.ui.components.formatByteSize
import com.example.ui.components.rememberToolProgressController
import com.example.ui.components.saveScratchArtifactToUri
import com.example.ui.components.shareScratchArtifact
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippMotion
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import com.example.ui.theme.rememberPrefersReducedMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

@Composable
fun RearrangePdfScreen(
    onBack: () -> Unit,
    initialUri: Uri? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val colors = FlippTheme.colors
    val haptic = LocalHapticFeedback.current
    val recordSessionFile = LocalRecordSessionFile.current

    val workflow = rememberToolWorkflowHost(
        toolKey = "rearrange_pdf",
        initialStage = if (initialUri != null) 2 else 1
    )
    // 1: Idle, 2: Reorder, 3: Processing, 4: Completed, 5: Error
    var stage by workflow.stageState
    var selectedPdfUri by rememberSaveable { mutableStateOf(initialUri) }
    var pdfFileName by rememberToolTextState("rearrange_pdf", "pdfFileName")
    var pdfFileSize by rememberToolTextState("rearrange_pdf", "pdfFileSize")
    var totalPages by rememberToolSessionValueState("rearrange_pdf", "totalPages", 1)
    val thumbnails = remember { mutableStateMapOf<Int, Bitmap>() }
    var isLoadingPreviews by remember { mutableStateOf(false) }
    var previewLoadTarget by remember { mutableIntStateOf(0) }
    var previewRevealToken by rememberSaveable { mutableIntStateOf(0) }
    var pageOrderList by rememberSaveable { mutableStateOf<List<Int>>(emptyList()) }
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    var layoutMode by rememberSaveable { mutableStateOf(RearrangeLayoutMode.LIST) }
    var liftedPositionIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    val reducedMotion = rememberPrefersReducedMotion()

    val progressController = workflow.progressController
    var errorMessage by workflow.errorMessageState
    var savedNotice by workflow.savedNoticeState

    val tempReorderedFileState = rememberToolScratchArtifactState("rearrange_pdf")
    var tempReorderedFile by tempReorderedFileState

    fun clearThumbnailsSafely() {
        thumbnails.clear()
        isLoadingPreviews = false
        previewLoadTarget = 0
    }

    LaunchedEffect(initialUri) {
        if (initialUri != null && pageOrderList.isEmpty()) {
            try {
                val (resolvedName, resolvedSize, count) = withContext(Dispatchers.IO) {
                    FileUtils.tryTakePersistableReadPermission(context, initialUri)
                    val name = FileUtils.getFileName(context, initialUri)
                    val size = FileUtils.getFileSizeString(context, initialUri) ?: ""
                    val pages = PdfUtils.getPdfPageCount(context, initialUri).coerceAtLeast(1)
                    Triple(name, size, pages)
                }
                pdfFileName = resolvedName
                pdfFileSize = resolvedSize
                totalPages = count
                pageOrderList = (1..count).toList()
                previewRevealToken += 1
                recordSessionFile(initialUri, count)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("RearrangePdfScreen", "Error opening initial PDF for rearrange", e)
                errorMessage = PdfErrorMapper.fromThrowable(e).toUserMessage(
                    passwordLockedMessage = "This PDF is password protected. Unlock it first before rearranging pages.",
                    fallbackMessage = "Could not open this PDF. It may be invalid, damaged, or unreadable."
                )
                stage = 5
            }
        }
    }

    val hasOrderPages = pageOrderList.isNotEmpty()
    LaunchedEffect(stage, selectedPdfUri, hasOrderPages, layoutMode, previewRevealToken, listState, gridState) {
        val uri = selectedPdfUri
        if (stage != 2 || uri == null || !hasOrderPages) return@LaunchedEffect

        snapshotFlow {
            val orderSnapshot = pageOrderList
            val visibleIndices = if (layoutMode == RearrangeLayoutMode.LIST) {
                listState.layoutInfo.visibleItemsInfo.map { it.index }
            } else {
                gridState.layoutInfo.visibleItemsInfo.map { it.index }
            }
            val startPos = if (visibleIndices.isEmpty()) 0 else (visibleIndices.min() - 6).coerceAtLeast(0)
            val endPos = if (visibleIndices.isEmpty()) {
                (orderSnapshot.lastIndex).coerceAtMost(11)
            } else {
                (visibleIndices.max() + 6).coerceAtMost(orderSnapshot.lastIndex)
            }
            if (orderSnapshot.isEmpty() || startPos > endPos) {
                emptyList()
            } else {
                (startPos..endPos).mapNotNull { pos ->
                    orderSnapshot.getOrNull(pos)?.let { pageNum -> (pageNum - 1).coerceAtLeast(0) }
                }.distinct()
            }
        }
            .distinctUntilChanged()
            .collectLatest { windowZeroIndices ->
                if (windowZeroIndices.isEmpty()) return@collectLatest
                val needed = windowZeroIndices.filter { idx ->
                    val bmp = thumbnails[idx]
                    bmp == null || bmp.isRecycled
                }
                if (needed.isNotEmpty()) {
                    previewLoadTarget = windowZeroIndices.size
                    isLoadingPreviews = true
                    try {
                        val rendered = withContext(Dispatchers.IO) {
                            PdfBitmapCache.getOrRenderThumbnailBatch(
                                context = context,
                                pdfUri = uri,
                                pageIndices = needed,
                                maxThumbEdge = PdfBitmapCache.GRID_THUMB_EDGE
                            )
                        }
                        thumbnails.putAll(rendered)
                        if (thumbnails.size > 36) {
                            val keepSet = windowZeroIndices.toHashSet()
                            val toRemove = thumbnails.keys.filter { it !in keepSet }
                            var excess = thumbnails.size - 36
                            for (key in toRemove) {
                                if (excess <= 0) break
                                thumbnails.remove(key)
                                excess -= 1
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    } finally {
                        isLoadingPreviews = false
                    }
                } else {
                    isLoadingPreviews = false
                }
            }
    }

    DisposableEffect(Unit) {
        onDispose {
            clearThumbnailsSafely()
        }
    }

    LaunchedEffect(stage, tempReorderedFile) {
        workflow.reconcileAfterRestore(hasSelectedInput = selectedPdfUri != null && pageOrderList.isNotEmpty())
        if (stage == 4 && !tempReorderedFileState.isAvailable) {
            stage = if (selectedPdfUri != null && pageOrderList.isNotEmpty()) 2 else 1
        }
    }

    fun triggerMoveHaptic() {
        try {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        } catch (_: Exception) {
        }
    }

    fun movePage(fromIndex: Int, toIndex: Int) {
        if (fromIndex == toIndex || fromIndex !in pageOrderList.indices || toIndex !in pageOrderList.indices) return
        val updated = pageOrderList.toMutableList()
        val item = updated.removeAt(fromIndex)
        updated.add(toIndex, item)
        pageOrderList = updated
        liftedPositionIndex = null
        triggerMoveHaptic()
    }

    fun handleCardTap(positionIndex: Int) {
        if (pageOrderList.size <= 1) return
        val lifted = liftedPositionIndex?.takeIf { it in pageOrderList.indices }
        when {
            lifted == null -> {
                liftedPositionIndex = positionIndex
                triggerMoveHaptic()
            }
            lifted == positionIndex -> {
                liftedPositionIndex = null
                triggerMoveHaptic()
            }
            else -> {
                movePage(lifted, positionIndex)
            }
        }
    }

    fun resetState() {
        workflow.reset(targetStage = 1)
        clearThumbnailsSafely()
        pageOrderList = emptyList()
        liftedPositionIndex = null
        tempReorderedFileState.clear()
        selectedPdfUri = null
        pdfFileName = ""
        pdfFileSize = ""
        totalPages = 1
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                clearThumbnailsSafely()
                selectedPdfUri = uri
                liftedPositionIndex = null
                savedNotice = null
                tempReorderedFileState.clear()

                workflow.launchWork { pickToken ->
                    try {
                        val (resolvedName, resolvedSize, count) = workflow.runInterruptibleIo {
                            FileUtils.tryTakePersistableReadPermission(context, uri)
                            val name = FileUtils.getFileName(context, uri)
                            val size = FileUtils.getFileSizeString(context, uri) ?: ""
                            val pages = PdfUtils.getPdfPageCount(context, uri).coerceAtLeast(1)
                            Triple(name, size, pages)
                        }
                        withContext(Dispatchers.Main) {
                            if (!workflow.isCurrentRun(pickToken)) return@withContext
                            pdfFileName = resolvedName
                            pdfFileSize = resolvedSize
                            totalPages = count
                            pageOrderList = (1..count).toList()
                            liftedPositionIndex = null
                            previewRevealToken += 1
                            recordSessionFile(uri, count)
                            stage = 2
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLogger.e("RearrangePdfScreen", "Error opening PDF for rearrange", e)
                        val mapped = PdfErrorMapper.fromThrowable(e).toUserMessage(
                            passwordLockedMessage = "This PDF is password protected. Unlock it first before rearranging pages.",
                            fallbackMessage = "Could not open this PDF. It may be invalid, damaged, or unreadable."
                        )
                        withContext(Dispatchers.Main) {
                            if (!workflow.isCurrentRun(pickToken)) return@withContext
                            errorMessage = mapped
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
                artifactState = tempReorderedFileState,
                destinationUri = uri,
                successToast = "Reordered PDF saved!",
                failureToastPrefix = "Error saving",
                onSavedUri = { savedUri -> recordSessionFile(savedUri, totalPages) },
                onSuccess = { savedNotice = "Saved via Android Files. You can save again or share." },
                onMissingArtifact = { stage = if (selectedPdfUri != null && pageOrderList.isNotEmpty()) 2 else 1 }
            )
        }
    )

    fun startReorder() {
        if (stage == 3) return
        val uri = selectedPdfUri ?: return
        if (pageOrderList.isEmpty()) return
        liftedPositionIndex = null
        val orderSnapshot = pageOrderList.toList()
        stage = 3
        progressController.begin(
            initialFraction = 0.06f,
            label = "Rebuilding PDF page sequence...",
            detail = "Opening PDF..."
        )
        savedNotice = null
        workflow.launchWork { runToken ->
            val reportProgress = progressController.createThrottledDispatcher(workflow.scope) {
                workflow.isCurrentRun(runToken) && stage == 3
            }
            try {
                val artifact = workflow.runInterruptibleIo {
                    ScratchFileManager.createArtifact(context.cacheDir, "reordered_document_", ".pdf") { fos ->
                        PdfUtils.reorderPdfPages(
                            context = context,
                            pdfUri = uri,
                            newOrder = orderSnapshot,
                            outputStream = fos,
                            onProgress = reportProgress
                        )
                    }
                }
                if (!workflow.isCurrentRun(runToken)) {
                    artifact.close()
                    return@launchWork
                }
                tempReorderedFileState.publish(artifact)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    progressController.finishCleanly(
                        finalLabel = "Complete!",
                        finalDetail = "$totalPages pages ordered"
                    )
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    stage = 4
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("RearrangePdfScreen", "Reordering failed", e)
                val pdfError = PdfErrorMapper.fromThrowable(e)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    tempReorderedFileState.clear()
                    errorMessage = pdfError.toUserMessage(
                        passwordLockedMessage = "This PDF is password-protected. Unlock it first before rearranging pages.",
                        fallbackMessage = "Reordering failed. Unable to write PDF."
                    )
                    stage = 5
                }
            }
        }
    }

    val badgePalette = listOf(colors.candyYellow, colors.candyPink, colors.candyBlue, colors.candyMint, colors.candyLavender)

    StitchToolScaffold(
        title = "Rearrange PDF",
        onBack = onBack,
        onReset = if (stage != 1) ({ resetState() }) else null,
        resetLabel = "Reset Rearrange PDF",
        scrollable = stage != 2,
        bottomBar = if (stage == 2) {
            {
                StitchStickyActionFooter(
                    text = "Save New Order",
                    icon = CandyIcons.SwapVert,
                    onClick = { startReorder() },
                    containerColor = colors.candyCoral,
                    shadowColor = colors.shadowLavender,
                    testTag = "rearrange_save_button"
                )
            }
        } else {
            null
        }
    ) {
        when (stage) {
            1 -> {
                StitchToolEmptyState(
                    heroKind = ToolHeroKind.REARRANGE,
                    title = "Rearrange PDF",
                    subtitle = "Reorder pages in any sequence before saving your updated PDF.",
                    primaryButtonText = "Select PDF to Reorder",
                    primaryButtonIcon = CandyIcons.SwapVert,
                    onPrimaryClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                    showDashedDropZone = true,
                    dropZoneTitle = "Tap to choose a PDF",
                    dropZoneSubtitle = "100% offline • Instant page preview",
                    featureRows = listOf(
                        ToolFeatureHighlight(
                            icon = CandyIcons.SwapVert,
                            badgeColor = colors.candyYellow,
                            title = "Move pages freely",
                            description = "Shift pages in list or grid view in one tap."
                        ),
                        ToolFeatureHighlight(
                            icon = Icons.Rounded.Refresh,
                            badgeColor = colors.candyMint,
                            title = "Reverse or reset anytime",
                            description = "Flip the whole sequence or restore original order."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.ShieldCheck,
                            badgeColor = colors.candyLavender,
                            title = "Zero quality loss",
                            description = "Rebuilds page order cleanly on your device."
                        )
                    )
                )
            }

            2 -> {
                val activeLiftedIndex = liftedPositionIndex?.takeIf { it in pageOrderList.indices }
                val canReorder = pageOrderList.size > 1
                val showPreviewProgress = isLoadingPreviews && previewLoadTarget > 0 && thumbnails.size < previewLoadTarget
                val previewFraction by animateFloatAsState(
                    targetValue = if (previewLoadTarget > 0) {
                        (thumbnails.size.toFloat() / previewLoadTarget.toFloat()).coerceIn(0f, 1f)
                    } else {
                        1f
                    },
                    animationSpec = if (reducedMotion) {
                        snap()
                    } else {
                        tween(durationMillis = FlippMotion.InteractiveDurationMs)
                    },
                    label = "rearrangePreviewProgress"
                )

                StitchSelectedDocumentCard(
                    fileName = pdfFileName.ifEmpty { "document.pdf" },
                    metadata = if (showPreviewProgress) {
                        "$totalPages pages • Rendering previews (${thumbnails.size}/$previewLoadTarget)..."
                    } else {
                        "$totalPages pages • Switch List or Grid to reorder"
                    },
                    badgeIcon = CandyIcons.Description,
                    badgeColor = colors.candyMint,
                    containerColor = colors.candyLavender,
                    onChangeClick = { pdfPicker.launch(arrayOf("application/pdf")) }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Page order",
                            style = FlippTheme.typography.titleLg,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (showPreviewProgress) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color.White, CircleShape)
                                    .drawBehind {
                                        drawRect(
                                            color = colors.candyMint,
                                            size = Size(size.width * previewFraction, size.height)
                                        )
                                    }
                                    .border(FlippBorders.Ui, InkColor, CircleShape)
                                    .testTag("rearrange_preview_status_pill")
                            ) {
                                Text(
                                    text = "${thumbnails.size}/$previewLoadTarget PREVIEWS",
                                    style = FlippTheme.typography.labelSm,
                                    color = InkColor,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .background(colors.candyYellow, CircleShape)
                                    .border(FlippBorders.Ui, InkColor, CircleShape)
                                    .padding(horizontal = 10.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "$totalPages PAGES",
                                    style = FlippTheme.typography.labelSm,
                                    color = InkColor,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    RearrangeLayoutToggle(
                        selectedMode = layoutMode,
                        onModeSelected = { layoutMode = it }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val hintText = when {
                        activeLiftedIndex != null -> {
                            val liftedPage = pageOrderList[activeLiftedIndex]
                            "Moving p.$liftedPage — tap a slot"
                        }
                        canReorder -> "Tap card or arrows to move"
                        else -> "Single page document"
                    }
                    val isLifted = activeLiftedIndex != null
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                            .background(
                                if (isLifted) colors.candyYellow else colors.surfaceContainerLow,
                                RoundedCornerShape(FlippRadius.Default)
                            )
                            .border(
                                FlippBorders.Ui,
                                if (isLifted) InkColor else colors.border,
                                RoundedCornerShape(FlippRadius.Default)
                            )
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = hintText,
                            style = FlippTheme.typography.labelSm,
                            color = if (isLifted) InkColor else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CandyPillButton(
                            text = "Reverse",
                            onClick = {
                                liftedPositionIndex = null
                                pageOrderList = pageOrderList.reversed()
                                triggerMoveHaptic()
                            },
                            containerColor = colors.surfaceContainerLow,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            visualHeight = 36.dp,
                            testTag = "rearrange_reverse_button"
                        )
                        CandyPillButton(
                            text = "Reset",
                            onClick = {
                                liftedPositionIndex = null
                                pageOrderList = (1..totalPages).toList()
                                triggerMoveHaptic()
                            },
                            containerColor = colors.surfaceContainerLowest,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            visualHeight = 36.dp,
                            testTag = "rearrange_reset_order_button"
                        )
                    }
                }

                if (layoutMode == RearrangeLayoutMode.LIST) {
                    RearrangePageListView(
                        pageOrderList = pageOrderList,
                        thumbnails = thumbnails,
                        totalPages = totalPages,
                        activeLiftedIndex = activeLiftedIndex,
                        canReorder = canReorder,
                        badgePalette = badgePalette,
                        onCardTap = ::handleCardTap,
                        onMovePage = ::movePage,
                        isLoadingPreviews = isLoadingPreviews,
                        revealToken = previewRevealToken,
                        listState = listState,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    RearrangePageGridView(
                        pageOrderList = pageOrderList,
                        thumbnails = thumbnails,
                        totalPages = totalPages,
                        activeLiftedIndex = activeLiftedIndex,
                        canReorder = canReorder,
                        badgePalette = badgePalette,
                        onCardTap = ::handleCardTap,
                        onMovePage = ::movePage,
                        isLoadingPreviews = isLoadingPreviews,
                        revealToken = previewRevealToken,
                        gridState = gridState,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            3 -> {
                StitchInlineProgressCard(
                    label = progressController.statusLabel.ifEmpty { "Rebuilding PDF page sequence..." },
                    progress = progressController.progress,
                    detail = progressController.detail.ifEmpty { "Writing your custom page order locally on device" },
                    operationKey = workflow.currentRunToken,
                    onCancel = { workflow.cancelProcessing(hasSelectedInput = selectedPdfUri != null && pageOrderList.isNotEmpty()) }
                )
            }

            4 -> {
                val baseName = pdfFileName.substringBeforeLast(".").ifBlank { "document" }
                val outSize = tempReorderedFile?.length()?.let { formatByteSize(it) } ?: "Ready"
                StitchCompletionCard(
                    title = "Pages Reordered!",
                    metadata = "$totalPages pages updated • $outSize",
                    saveLabel = "Save Reordered PDF",
                    onSaveClick = { pdfSaver.launch("${baseName}_reordered.pdf") },
                    onShareClick = {
                        shareScratchArtifact(context, tempReorderedFile, "application/pdf", "Share reordered PDF")
                    },
                    resetLabel = "Rearrange Another",
                    onResetClick = { resetState() },
                    savedNotice = savedNotice
                )
            }

            5 -> {
                StitchErrorCard(
                    message = errorMessage.ifEmpty { "Could not rearrange this PDF." },
                    retryLabel = "Try Again",
                    onRetry = { stage = if (selectedPdfUri != null && pageOrderList.isNotEmpty()) 2 else 1 }
                )
            }
        }
    }
}
