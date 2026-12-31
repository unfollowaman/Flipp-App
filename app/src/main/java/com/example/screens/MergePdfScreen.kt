package com.example

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyPillButton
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
import com.example.ui.components.rememberToolProgressController
import com.example.ui.components.saveScratchArtifactToUri
import com.example.ui.components.shareScratchArtifact
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippMotion
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.rememberPrefersReducedMotion
import com.example.PdfErrorMapper
import com.example.toUserMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private data class MergeFileMeta(
    val name: String,
    val sizeStr: String?,
    val pageCount: Int
)

@Composable
fun MergePdfScreen(
    onBack: () -> Unit,
    initialUris: List<Uri> = emptyList()
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    val colors = FlippTheme.colors
    val reducedMotion = rememberPrefersReducedMotion()
    val recordSessionFile = LocalRecordSessionFile.current

    val workflow = rememberToolWorkflowHost(
        toolKey = "merge_pdf",
        initialStage = if (initialUris.isNotEmpty()) 2 else 1
    )
    // 1: Idle, 2: Files Selected & Queue, 3: Processing, 4: Completed, 5: Error
    var stage by workflow.stageState
    var selectedPdfUriStrings by rememberSaveable { mutableStateOf(initialUris.map(Uri::toString)) }
    var nextQueueItemId by rememberSaveable { mutableLongStateOf(initialUris.size.toLong() + 1L) }
    var queueItemIds by rememberSaveable {
        mutableStateOf(List(initialUris.size) { index -> index.toLong() + 1L })
    }
    val selectedPdfUris = remember(selectedPdfUriStrings) { selectedPdfUriStrings.map(Uri::parse) }
    val fileMetaMap = remember { mutableStateMapOf<String, MergeFileMeta>() }

    // Interactive lift-and-drag reorder state (cleared on reset/add/remove/merge)
    var liftedItemId by remember { mutableStateOf<Long?>(null) }
    var draggingItemId by remember { mutableStateOf<Long?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val itemHeights = remember { mutableStateMapOf<Int, Int>() }
    val rowGapPx = with(density) { FlippSpacing.GutterSm.toPx() }

    // Ensure queueItemIds always stays in strict 1:1 sync with selectedPdfUriStrings
    LaunchedEffect(selectedPdfUriStrings.size) {
        if (queueItemIds.size != selectedPdfUriStrings.size) {
            val repaired = selectedPdfUriStrings.indices.map { idx ->
                queueItemIds.getOrNull(idx) ?: nextQueueItemId++
            }
            queueItemIds = repaired
        }
        if (liftedItemId != null && liftedItemId !in queueItemIds) {
            liftedItemId = null
        }
        if (draggingItemId != null && draggingItemId !in queueItemIds) {
            draggingItemId = null
            dragOffsetY = 0f
        }
    }

    val progressController = workflow.progressController
    var errorMessage by workflow.errorMessageState
    var savedNotice by workflow.savedNoticeState

    val tempPdfFileState = rememberToolScratchArtifactState("merge_pdf")
    var tempPdfFile by tempPdfFileState

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        if (fromIndex == toIndex) return
        if (fromIndex !in selectedPdfUriStrings.indices || toIndex !in selectedPdfUriStrings.indices) return
        val updatedUris = selectedPdfUriStrings.toMutableList()
        val movedUri = updatedUris.removeAt(fromIndex)
        updatedUris.add(toIndex, movedUri)
        selectedPdfUriStrings = updatedUris

        if (queueItemIds.size == updatedUris.size) {
            val updatedIds = queueItemIds.toMutableList()
            val movedId = updatedIds.removeAt(fromIndex)
            updatedIds.add(toIndex, movedId)
            queueItemIds = updatedIds
        }
    }

    fun triggerReorderHaptic(isLift: Boolean = false) {
        try {
            haptic.performHapticFeedback(
                if (isLift) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
            )
        } catch (_: Exception) {
        }
    }

    LaunchedEffect(initialUris) {
        if (initialUris.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                initialUris.forEach { FileUtils.tryTakePersistableReadPermission(context, it) }
            }
            initialUris.forEach { recordSessionFile(it, null) }
        }
    }

    LaunchedEffect(selectedPdfUriStrings) {
        val missingUris = selectedPdfUriStrings.filterNot { fileMetaMap.containsKey(it) }
        if (missingUris.isNotEmpty()) {
            val loaded = withContext(Dispatchers.IO) {
                missingUris.associateWith { uriStr ->
                    val uri = Uri.parse(uriStr)
                    FileUtils.tryTakePersistableReadPermission(context, uri)
                    val name = FileUtils.getFileName(context, uri)
                    val size = FileUtils.getFileSizeString(context, uri)
                    val count = try {
                        PdfUtils.getPdfPageCount(context, uri)
                    } catch (_: Exception) {
                        0
                    }
                    MergeFileMeta(name = name, sizeStr = size, pageCount = count)
                }
            }
            fileMetaMap.putAll(loaded)
        }
    }

    // Recover cleanly after configuration changes if a completed scratch artifact was disposed
    LaunchedEffect(stage, tempPdfFile) {
        workflow.reconcileAfterRestore(hasSelectedInput = selectedPdfUris.isNotEmpty())
        if (stage == 4 && !tempPdfFileState.isAvailable) {
            stage = if (selectedPdfUris.isNotEmpty()) 2 else 1
        }
    }

    fun resetAll() {
        workflow.reset(targetStage = 1)
        liftedItemId = null
        draggingItemId = null
        dragOffsetY = 0f
        itemHeights.clear()
        selectedPdfUriStrings = emptyList()
        queueItemIds = emptyList()
        fileMetaMap.clear()
        tempPdfFileState.clear()
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                val addedStrings = uris.map(Uri::toString)
                val addedIds = addedStrings.map { nextQueueItemId++ }
                selectedPdfUriStrings = selectedPdfUriStrings + addedStrings
                queueItemIds = queueItemIds + addedIds
                liftedItemId = null
                draggingItemId = null
                dragOffsetY = 0f
                tempPdfFileState.clear()
                savedNotice = null
                stage = 2
                coroutineScope.launch(Dispatchers.IO) {
                    uris.forEach { uri ->
                        FileUtils.tryTakePersistableReadPermission(context, uri)
                    }
                    withContext(Dispatchers.Main) {
                        uris.forEach { recordSessionFile(it, null) }
                    }
                }
            } else if (selectedPdfUriStrings.isEmpty()) {
                Toast.makeText(context, "Please select at least two PDF files.", Toast.LENGTH_SHORT).show()
            }
        }
    )

    val pdfSaver = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
        onResult = { uri ->
            saveScratchArtifactToUri(
                context = context,
                scope = coroutineScope,
                artifactState = tempPdfFileState,
                destinationUri = uri,
                successToast = "Merged PDF saved!",
                failureToastPrefix = "Error saving PDF",
                onSavedUri = { savedUri -> recordSessionFile(savedUri, null) },
                onSuccess = { savedNotice = "Saved via Android Files. You can save another copy or share." },
                onMissingArtifact = { stage = if (selectedPdfUris.isNotEmpty()) 2 else 1 }
            )
        }
    )

    fun startMerge() {
        if (stage == 3) return
        if (selectedPdfUris.size < 2) {
            Toast.makeText(context, "Please select at least 2 PDFs to merge.", Toast.LENGTH_SHORT).show()
            return
        }
        liftedItemId = null
        draggingItemId = null
        dragOffsetY = 0f
        val urisToMerge = selectedPdfUris.toList()
        stage = 3
        progressController.begin(
            initialFraction = 0.05f,
            label = "Merging ${urisToMerge.size} PDF files...",
            detail = "Preparing merge stream..."
        )
        savedNotice = null

        workflow.launchWork { runToken ->
            val reportProgress = progressController.createThrottledDispatcher(workflow.scope) {
                workflow.isCurrentRun(runToken) && stage == 3
            }
            try {
                val artifact = workflow.runInterruptibleIo {
                    ScratchFileManager.createArtifact(context.cacheDir, "merged_pdf_", ".pdf") { fos ->
                        PdfUtils.mergePdfs(
                            context = context,
                            pdfUris = urisToMerge,
                            outputStream = fos,
                            onStageProgress = reportProgress
                        )
                    }
                }
                if (!workflow.isCurrentRun(runToken)) {
                    artifact.close()
                    return@launchWork
                }
                tempPdfFileState.publish(artifact)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    progressController.finishCleanly(
                        finalLabel = "Complete!",
                        finalDetail = "Combined ${urisToMerge.size} PDF files"
                    )
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    stage = 4
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("MergePdfScreen", "Merge failed", e)
                val pdfError = PdfErrorMapper.fromThrowable(e)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    tempPdfFileState.clear()
                    errorMessage = pdfError.toUserMessage(
                        passwordLockedMessage = "One or more selected PDFs are password-protected. Unlock them first before merging.",
                        fallbackMessage = "Merge failed. Check that all selected files are valid and not password-protected."
                    )
                    stage = 5
                }
            }
        }
    }

    val badgePalette = listOf(colors.candyYellow, colors.candyPink, colors.candyBlue, colors.candyMint, colors.candyLavender)

    StitchToolScaffold(
        title = "Merge PDFs",
        onBack = onBack,
        onReset = if (stage != 1) ({ resetAll() }) else null,
        resetLabel = "Reset Merge PDFs",
        scrollable = stage != 2,
        bottomBar = if (stage == 2) {
            {
                StitchStickyActionFooter(
                    text = "Merge ${selectedPdfUris.size} PDFs",
                    icon = CandyIcons.Layers,
                    onClick = { startMerge() },
                    containerColor = colors.candyCoral,
                    shadowColor = colors.shadowLavender,
                    enabled = selectedPdfUris.size >= 2,
                    testTag = "merge_action_button"
                )
            }
        } else {
            null
        }
    ) {
        when (stage) {
            1 -> {
                StitchToolEmptyState(
                    heroKind = ToolHeroKind.MERGE,
                    title = "Merge PDFs",
                    subtitle = "Combine multiple PDF documents into one clean file in your exact order.",
                    primaryButtonText = "Choose PDFs",
                    primaryButtonIcon = CandyIcons.Layers,
                    onPrimaryClick = { filePicker.launch(arrayOf("application/pdf")) },
                    featureRows = listOf(
                        ToolFeatureHighlight(
                            icon = CandyIcons.Layers,
                            badgeColor = colors.candyMint,
                            title = "Combine multiple files",
                            description = "Pick two or more PDFs directly from your device."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.SwapVert,
                            badgeColor = colors.candyYellow,
                            title = "Arrange your sequence",
                            description = "Tap to lift or drag tiles into any order before merging."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.ShieldCheck,
                            badgeColor = colors.candyLavender,
                            title = "100% private & local",
                            description = "Streams merge on-device with zero uploads."
                        )
                    )
                )
            }

            2 -> {
                val activeLiftedId = liftedItemId ?: draggingItemId
                val liftedIndex = activeLiftedId?.let { id -> queueItemIds.indexOf(id).takeIf { it >= 0 } }
                val canReorder = selectedPdfUriStrings.size > 1

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = FlippSpacing.GutterMd),
                    verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                ) {
                    item(key = "merge_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = FlippSpacing.GutterXs),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Document order",
                                style = FlippTheme.typography.titleLg,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Box(
                                modifier = Modifier
                                    .background(colors.candyMint, CircleShape)
                                    .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape)
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "${selectedPdfUris.size} FILES",
                                    style = FlippTheme.typography.labelSm,
                                    color = colors.onCandyMint
                                )
                            }
                        }
                    }

                    if (canReorder) {
                        item(key = "merge_hint") {
                            val hintBg = if (liftedIndex != null) colors.candyYellow else colors.surfaceContainerLow
                            val hintBorder = if (liftedIndex != null) MaterialTheme.colorScheme.outline else colors.border
                            val hintTextColor = if (liftedIndex != null) colors.onCandyYellow else MaterialTheme.colorScheme.onSurface
                            val hintText = if (liftedIndex != null) {
                                val liftedNum = String.format(Locale.US, "%02d", liftedIndex + 1)
                                "Moving #$liftedNum — drag or tap any position to place"
                            } else {
                                "Tap any tile to lift & move, or drag the handle to reorder"
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = FlippSpacing.GutterXs)
                                    .background(hintBg, RoundedCornerShape(FlippRadius.Default))
                                    .border(FlippBorders.Ui, hintBorder, RoundedCornerShape(FlippRadius.Default))
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                    .testTag("merge_reorder_hint"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = CandyIcons.SwapVert,
                                        contentDescription = null,
                                        tint = hintTextColor,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = hintText,
                                        style = FlippTheme.typography.labelMd,
                                        color = hintTextColor
                                    )
                                }
                                if (liftedIndex != null && draggingItemId == null) {
                                    Text(
                                        text = "Tap tile to drop",
                                        style = FlippTheme.typography.labelSm,
                                        color = colors.onCandyYellow,
                                        modifier = Modifier.padding(start = 8.dp)
                                    )
                                }
                            }
                        }
                    }

                    itemsIndexed(
                        items = selectedPdfUriStrings,
                        key = { index, _ -> queueItemIds.getOrNull(index) ?: -(index.toLong() + 1L) }
                    ) { index, uriStr ->
                        val itemId = queueItemIds.getOrNull(index) ?: -(index.toLong() + 1L)
                        val currentIndex by rememberUpdatedState(index)
                        val currentSize by rememberUpdatedState(selectedPdfUriStrings.size)
                        val currentLiftedId by rememberUpdatedState(liftedItemId)
                        val isLifted = liftedItemId == itemId || draggingItemId == itemId
                        val isTargetSlot = liftedItemId != null && !isLifted
                        val isActivelyDragging = draggingItemId == itemId

                        val meta = fileMetaMap[uriStr]
                        val pages = meta?.pageCount
                        val pageStr = if (pages != null && pages > 0) "$pages pages" else "Reading..."
                        val sizeStr = meta?.sizeStr
                        val metaStr = if (sizeStr != null) "$pageStr • $sizeStr" else pageStr
                        val displayName = meta?.name ?: Uri.parse(uriStr).lastPathSegment ?: "document.pdf"
                        val numberLabel = String.format(Locale.US, "%02d", index + 1)

                        var wasLifted by remember { mutableStateOf(isLifted) }
                        if (isLifted) wasLifted = true
                        val liftProgress = if (wasLifted) {
                            animateFloatAsState(
                                targetValue = if (isLifted) 1f else 0f,
                                animationSpec = if (reducedMotion) {
                                    snap()
                                } else {
                                    tween(
                                        durationMillis = FlippMotion.PressSnapDurationMs,
                                        easing = FlippMotion.PressSnapEasing
                                    )
                                },
                                label = "mergeCardLiftProgress"
                            ).value
                        } else {
                            0f
                        }
                        val liftScale = 1f + 0.025f * liftProgress
                        val liftOffsetDp = (-4).dp * liftProgress
                        val animatedShadow = FlippShadow.Sm + (FlippShadow.Lg - FlippShadow.Sm) * liftProgress

                        fun handleDragStep(dragAmountY: Float) {
                            dragOffsetY += dragAmountY
                            var idx = queueItemIds.indexOf(itemId).takeIf { it >= 0 } ?: currentIndex
                            val count = selectedPdfUriStrings.size
                            while (idx < count - 1) {
                                val nextH = itemHeights[idx + 1] ?: itemHeights[idx] ?: 0
                                if (nextH <= 0) break
                                val threshold = nextH * 0.55f + rowGapPx
                                if (dragOffsetY > threshold) {
                                    moveQueueItem(idx, idx + 1)
                                    dragOffsetY -= (nextH + rowGapPx)
                                    idx += 1
                                    triggerReorderHaptic(isLift = false)
                                } else {
                                    break
                                }
                            }
                            while (idx > 0) {
                                val prevH = itemHeights[idx - 1] ?: itemHeights[idx] ?: 0
                                if (prevH <= 0) break
                                val threshold = prevH * 0.55f + rowGapPx
                                if (dragOffsetY < -threshold) {
                                    moveQueueItem(idx, idx - 1)
                                    dragOffsetY += (prevH + rowGapPx)
                                    idx -= 1
                                    triggerReorderHaptic(isLift = false)
                                } else {
                                    break
                                }
                            }
                        }

                        val cardContentColor = if (isLifted) colors.onCandyYellow else MaterialTheme.colorScheme.onSurface
                        val cardBg = when {
                            isLifted -> colors.candyYellow
                            isTargetSlot -> colors.surfaceContainerLow
                            else -> colors.surfaceContainerLowest
                        }
                        val cardClickLabel = when {
                            !canReorder -> null
                            isLifted -> "Drop document $displayName at position ${index + 1}"
                            isTargetSlot -> "Move lifted document to position ${index + 1}"
                            else -> "Lift document $displayName to reorder"
                        }
                        val cardInteraction = remember { MutableInteractionSource() }

                        CandyShadowSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .zIndex(if (isLifted) 10f else 0f)
                                .onSizeChanged { size ->
                                    itemHeights[currentIndex] = size.height
                                }
                                .graphicsLayer {
                                    scaleX = liftScale
                                    scaleY = liftScale
                                    translationY = liftOffsetDp.toPx() + (if (isActivelyDragging) dragOffsetY else 0f)
                                }
                                .then(
                                    if (canReorder) {
                                        Modifier
                                            .clickable(
                                                interactionSource = cardInteraction,
                                                indication = null,
                                                role = Role.Button,
                                                onClickLabel = cardClickLabel,
                                                onClick = {
                                                    val liftedId = currentLiftedId
                                                    when {
                                                        liftedId == null -> {
                                                            liftedItemId = itemId
                                                            triggerReorderHaptic(isLift = true)
                                                        }
                                                        liftedId == itemId -> {
                                                            liftedItemId = null
                                                            triggerReorderHaptic(isLift = false)
                                                        }
                                                        else -> {
                                                            val fromIdx = queueItemIds.indexOf(liftedId)
                                                            if (fromIdx >= 0) {
                                                                moveQueueItem(fromIdx, currentIndex)
                                                                triggerReorderHaptic(isLift = false)
                                                            }
                                                            liftedItemId = null
                                                        }
                                                    }
                                                }
                                            )
                                            .pointerInput(itemId, canReorder) {
                                                detectDragGesturesAfterLongPress(
                                                    onDragStart = {
                                                        liftedItemId = itemId
                                                        draggingItemId = itemId
                                                        dragOffsetY = 0f
                                                        triggerReorderHaptic(isLift = true)
                                                    },
                                                    onDrag = { change, dragAmount ->
                                                        change.consume()
                                                        handleDragStep(dragAmount.y)
                                                    },
                                                    onDragEnd = {
                                                        draggingItemId = null
                                                        dragOffsetY = 0f
                                                        liftedItemId = null
                                                    },
                                                    onDragCancel = {
                                                        draggingItemId = null
                                                        dragOffsetY = 0f
                                                        liftedItemId = null
                                                    }
                                                )
                                            }
                                    } else {
                                        Modifier
                                    }
                                )
                                .then(
                                    if (canReorder && liftedItemId == itemId) {
                                        Modifier.pointerInput(itemId, "lifted_drag") {
                                            detectVerticalDragGestures(
                                                onDragStart = {
                                                    draggingItemId = itemId
                                                    dragOffsetY = 0f
                                                },
                                                onVerticalDrag = { change, dragAmount ->
                                                    change.consume()
                                                    handleDragStep(dragAmount)
                                                },
                                                onDragEnd = {
                                                    draggingItemId = null
                                                    dragOffsetY = 0f
                                                    liftedItemId = null
                                                    triggerReorderHaptic(isLift = false)
                                                },
                                                onDragCancel = {
                                                    draggingItemId = null
                                                    dragOffsetY = 0f
                                                }
                                            )
                                        }
                                    } else {
                                        Modifier
                                    }
                                )
                                .semantics {
                                    if (canReorder) {
                                        stateDescription = if (isLifted) {
                                            "Lifted for reordering at position ${index + 1}"
                                        } else {
                                            "Position ${index + 1} of $currentSize"
                                        }
                                    }
                                }
                                .testTag("merge_queue_item_$index"),
                            containerColor = cardBg,
                            shadowOffset = animatedShadow,
                            shape = RoundedCornerShape(FlippRadius.Xl),
                            pressIndicationSource = if (canReorder) cardInteraction else null
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    val badgeBg = badgePalette[index % badgePalette.size]
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .background(
                                                if (isLifted) colors.surfaceContainerLowest else badgeBg,
                                                CircleShape
                                            )
                                            .border(
                                                FlippBorders.Ui,
                                                MaterialTheme.colorScheme.outline,
                                                CircleShape
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = numberLabel,
                                            style = FlippTheme.typography.monoSm,
                                            color = if (isLifted) MaterialTheme.colorScheme.onSurface else colors.onCandyColor(badgeBg)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = displayName,
                                            style = FlippTheme.typography.titleMd,
                                            color = cardContentColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (isLifted) "Lifted • Drag or tap destination" else metaStr,
                                            style = FlippTheme.typography.monoSm,
                                            color = if (isLifted) colors.onCandyYellow else colors.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (canReorder) {
                                        if (isTargetSlot) {
                                            Box(
                                                modifier = Modifier
                                                    .background(colors.candyMint, CircleShape)
                                                    .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape)
                                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                                                    .testTag("merge_place_badge_$index")
                                            ) {
                                                Text(
                                                    text = "Place",
                                                    style = FlippTheme.typography.labelSm,
                                                    color = colors.onCandyMint
                                                )
                                            }
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                                    .pointerInput(itemId, canReorder) {
                                                        detectVerticalDragGestures(
                                                            onDragStart = {
                                                                liftedItemId = itemId
                                                                draggingItemId = itemId
                                                                dragOffsetY = 0f
                                                                triggerReorderHaptic(isLift = true)
                                                            },
                                                            onVerticalDrag = { change, dragAmount ->
                                                                change.consume()
                                                                handleDragStep(dragAmount)
                                                            },
                                                            onDragEnd = {
                                                                draggingItemId = null
                                                                dragOffsetY = 0f
                                                                liftedItemId = null
                                                                triggerReorderHaptic(isLift = false)
                                                            },
                                                            onDragCancel = {
                                                                draggingItemId = null
                                                                dragOffsetY = 0f
                                                                liftedItemId = null
                                                            }
                                                        )
                                                    }
                                                    .semantics {
                                                        contentDescription = "Drag to reorder $displayName"
                                                    }
                                                    .testTag("merge_drag_handle_$index"),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = CandyIcons.DragHandle,
                                                    contentDescription = null,
                                                    tint = cardContentColor,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            liftedItemId = null
                                            draggingItemId = null
                                            dragOffsetY = 0f
                                            val updatedUris = selectedPdfUriStrings.toMutableList()
                                            updatedUris.removeAt(index)
                                            selectedPdfUriStrings = updatedUris
                                            if (index < queueItemIds.size) {
                                                val updatedIds = queueItemIds.toMutableList()
                                                updatedIds.removeAt(index)
                                                queueItemIds = updatedIds
                                            }
                                            if (updatedUris.isEmpty()) stage = 1
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("merge_remove_item_$index")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Remove file ${index + 1}",
                                            tint = cardContentColor
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item(key = "add_more") {
                        CandyPillButton(
                            text = "Add More PDFs",
                            leadingIcon = Icons.Rounded.Add,
                            onClick = { filePicker.launch(arrayOf("application/pdf")) },
                            containerColor = colors.surfaceContainerLowest,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = FlippSpacing.GutterXs),
                            testTag = "add_more_pdfs_button"
                        )
                    }

                    if (selectedPdfUris.size < 2) {
                        item(key = "need_more_info") {
                            StitchInfoCallout(
                                text = "Add at least one more PDF to merge documents together."
                            )
                        }
                    }
                }
            }

            3 -> {
                StitchInlineProgressCard(
                    label = progressController.statusLabel.ifEmpty { "Merging PDF files..." },
                    progress = progressController.progress,
                    detail = progressController.detail.ifEmpty { "Combining document streams locally on your device" },
                    operationKey = "merge_${workflow.currentRunToken}",
                    onCancel = { workflow.cancelProcessing(hasSelectedInput = selectedPdfUris.isNotEmpty()) }
                )
            }

            4 -> {
                val outputSize = tempPdfFile?.length()?.let { formatByteSize(it) } ?: "Ready"
                StitchCompletionCard(
                    title = "Merge Complete!",
                    metadata = "${selectedPdfUris.size} PDFs combined • $outputSize",
                    saveLabel = "Save Merged PDF",
                    onSaveClick = { pdfSaver.launch("merged_document.pdf") },
                    onShareClick = {
                        shareScratchArtifact(context, tempPdfFile, "application/pdf", "Share merged PDF")
                    },
                    resetLabel = "Merge Another",
                    onResetClick = { resetAll() },
                    savedNotice = savedNotice
                )
            }

            5 -> {
                StitchErrorCard(
                    message = errorMessage.ifEmpty { "Failed to merge selected PDF files." },
                    retryLabel = "Review Queue",
                    onRetry = { stage = if (selectedPdfUris.isNotEmpty()) 2 else 1 }
                )
            }
        }
    }
}
