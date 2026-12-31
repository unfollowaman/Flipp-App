package com.example

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyPillButton
import com.example.ui.components.CandyShadowSurface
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
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.PdfErrorMapper
import com.example.toUserMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun DeletePdfPagesScreen(
    onBack: () -> Unit,
    initialUri: Uri? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val colors = FlippTheme.colors
    val recordSessionFile = LocalRecordSessionFile.current

    val workflow = rememberToolWorkflowHost(
        toolKey = "delete_pdf",
        initialStage = if (initialUri != null) 2 else 1
    )
    // 1: Idle, 2: Select Pages, 3: Processing, 4: Completed, 5: Error
    var stage by workflow.stageState
    var selectedPdfUri by rememberSaveable { mutableStateOf(initialUri) }
    var pdfFileName by rememberToolTextState("delete_pdf", "pdfFileName")
    var totalPages by rememberToolSessionValueState("delete_pdf", "totalPages", 1)
    val thumbnails = remember { mutableStateMapOf<Int, Bitmap>() }
    val gridState = rememberLazyGridState()
    var markedPagesList by rememberSaveable { mutableStateOf<List<Int>>(emptyList()) }

    val progressController = workflow.progressController
    var errorMessage by workflow.errorMessageState
    var savedNotice by workflow.savedNoticeState

    val tempPrunedFileState = rememberToolScratchArtifactState("delete_pdf")
    var tempPrunedFile by tempPrunedFileState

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
                AppLogger.e("DeletePdfPagesScreen", "Error opening initial PDF", e)
                errorMessage = PdfErrorMapper.fromThrowable(e).toUserMessage(
                    passwordLockedMessage = "This PDF is password protected. Unlock it first before removing pages.",
                    fallbackMessage = "Could not open this PDF. It may be invalid, damaged, or unreadable."
                )
                stage = 5
            }
        }
    }

    LaunchedEffect(stage, selectedPdfUri, totalPages, gridState) {
        val uri = selectedPdfUri ?: return@LaunchedEffect
        if (stage != 2 || totalPages <= 0) return@LaunchedEffect
        snapshotFlow {
            val visiblePageNums = gridState.layoutInfo.visibleItemsInfo
                .mapNotNull { it.key as? Int }
            if (visiblePageNums.isEmpty()) {
                0 until minOf(totalPages, 12)
            } else {
                val minZeroIdx = (visiblePageNums.min() - 1 - 6).coerceAtLeast(0)
                val maxZeroIdx = (visiblePageNums.max() - 1 + 6).coerceAtMost(totalPages - 1)
                minZeroIdx..maxZeroIdx
            }
        }
            .distinctUntilChanged()
            .collectLatest { windowRange ->
                val needed = windowRange.filter { idx ->
                    val bmp = thumbnails[idx]
                    bmp == null || bmp.isRecycled
                }
                if (needed.isNotEmpty()) {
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
                        val retainMin = (windowRange.first - 12).coerceAtLeast(0)
                        val retainMax = (windowRange.last + 12).coerceAtMost(totalPages - 1)
                        val toRemove = thumbnails.keys.filter { it < retainMin || it > retainMax }
                        toRemove.forEach { thumbnails.remove(it) }
                    }
                }
            }
    }

    DisposableEffect(Unit) {
        onDispose {
            thumbnails.clear()
        }
    }

    LaunchedEffect(stage, tempPrunedFile) {
        workflow.reconcileAfterRestore(hasSelectedInput = selectedPdfUri != null)
        if (stage == 4 && !tempPrunedFileState.isAvailable) {
            stage = if (selectedPdfUri != null) 2 else 1
        }
    }

    fun resetState() {
        workflow.reset(targetStage = 1)
        thumbnails.clear()
        markedPagesList = emptyList()
        tempPrunedFileState.clear()
        selectedPdfUri = null
        pdfFileName = ""
        totalPages = 1
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                thumbnails.clear()
                selectedPdfUri = uri
                savedNotice = null
                tempPrunedFileState.clear()

                workflow.launchWork { pickToken ->
                    try {
                        val (resolvedName, count) = workflow.runInterruptibleIo {
                            FileUtils.tryTakePersistableReadPermission(context, uri)
                            val name = FileUtils.getFileName(context, uri)
                            val pages = PdfUtils.getPdfPageCount(context, uri).coerceAtLeast(1)
                            name to pages
                        }
                        withContext(Dispatchers.Main) {
                            if (!workflow.isCurrentRun(pickToken)) return@withContext
                            pdfFileName = resolvedName
                            totalPages = count
                            markedPagesList = emptyList()
                            recordSessionFile(uri, count)
                            stage = 2
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLogger.e("DeletePdfPagesScreen", "Error opening PDF", e)
                        val mapped = PdfErrorMapper.fromThrowable(e).toUserMessage(
                            passwordLockedMessage = "This PDF is password protected. Unlock it first before removing pages.",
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
                artifactState = tempPrunedFileState,
                destinationUri = uri,
                successToast = "Updated PDF saved!",
                failureToastPrefix = "Error saving",
                onSavedUri = { savedUri -> recordSessionFile(savedUri, (totalPages - markedPagesList.size).coerceAtLeast(1)) },
                onSuccess = { savedNotice = "Saved via Android Files. You can save again or share." },
                onMissingArtifact = { stage = if (selectedPdfUri != null) 2 else 1 }
            )
        }
    )

    fun startDeletion() {
        if (stage == 3) return
        val uri = selectedPdfUri ?: return
        if (markedPagesList.isEmpty()) {
            Toast.makeText(context, "Select at least one page to remove.", Toast.LENGTH_SHORT).show()
            return
        }
        if (markedPagesList.size >= totalPages) {
            Toast.makeText(context, "At least 1 page must remain in the PDF.", Toast.LENGTH_LONG).show()
            return
        }

        val pagesSnapshot = markedPagesList.toSet()
        stage = 3
        progressController.begin(
            initialFraction = 0.06f,
            label = "Removing selected pages...",
            detail = "Opening PDF..."
        )
        savedNotice = null
        workflow.launchWork { runToken ->
            val reportProgress = progressController.createThrottledDispatcher(workflow.scope) {
                workflow.isCurrentRun(runToken) && stage == 3
            }
            try {
                val artifact = workflow.runInterruptibleIo {
                    ScratchFileManager.createArtifact(context.cacheDir, "pruned_document_", ".pdf") { fos ->
                        PdfUtils.deletePdfPages(
                            context = context,
                            pdfUri = uri,
                            pagesToDelete = pagesSnapshot,
                            outputStream = fos,
                            onProgress = reportProgress
                        )
                    }
                }
                if (!workflow.isCurrentRun(runToken)) {
                    artifact.close()
                    return@launchWork
                }
                tempPrunedFileState.publish(artifact)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    progressController.finishCleanly(
                        finalLabel = "Complete!",
                        finalDetail = "Updated PDF ready"
                    )
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    stage = 4
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("DeletePdfPagesScreen", "Deletion failed", e)
                val pdfError = PdfErrorMapper.fromThrowable(e)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    tempPrunedFileState.clear()
                    errorMessage = pdfError.toUserMessage(
                        passwordLockedMessage = "This PDF is password-protected. Unlock it first before removing pages.",
                        fallbackMessage = "Deletion failed. Unable to modify this PDF."
                    )
                    stage = 5
                }
            }
        }
    }

    StitchToolScaffold(
        title = "Delete Pages",
        onBack = onBack,
        onReset = if (stage != 1) ({ resetState() }) else null,
        resetLabel = "Reset Delete Pages",
        scrollable = stage != 2,
        bottomBar = if (stage == 2) {
            {
                val label = if (markedPagesList.isEmpty()) {
                    "Select Pages to Delete"
                } else {
                    "Delete ${markedPagesList.size} Page${if (markedPagesList.size == 1) "" else "s"} & Save"
                }
                StitchStickyActionFooter(
                    text = label,
                    icon = Icons.Rounded.Delete,
                    onClick = { startDeletion() },
                    containerColor = colors.candyCoral,
                    shadowColor = colors.shadowLavender,
                    enabled = markedPagesList.isNotEmpty() && markedPagesList.size < totalPages,
                    testTag = "delete_pages_action_button"
                )
            }
        } else {
            null
        }
    ) {
        when (stage) {
            1 -> {
                StitchToolEmptyState(
                    heroKind = ToolHeroKind.DELETE_PAGES,
                    title = "Delete Pages",
                    subtitle = "Tap unwanted pages to remove them cleanly without re-uploading.",
                    primaryButtonText = "Choose PDF",
                    primaryButtonIcon = Icons.Rounded.Delete,
                    onPrimaryClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                    featureRows = listOf(
                        ToolFeatureHighlight(
                            icon = CandyIcons.DeleteSweep,
                            badgeColor = colors.candyCoral,
                            title = "Tap pages to mark",
                            description = "Select blank, duplicate, or unwanted pages."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.ShieldCheck,
                            badgeColor = colors.candyMint,
                            title = "Non-destructive edit",
                            description = "Saves a fresh PDF while keeping your original safe."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.Download,
                            badgeColor = colors.candyYellow,
                            title = "Instant local export",
                            description = "Save or share right away with zero cloud transfer."
                        )
                    )
                )
            }

            2 -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    state = gridState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("delete_pages_grid"),
                    verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd),
                    horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd),
                    contentPadding = PaddingValues(bottom = FlippSpacing.GutterMd)
                ) {
                    item(key = "doc_header", span = { GridItemSpan(maxLineSpan) }) {
                        StitchSelectedDocumentCard(
                            fileName = pdfFileName.ifEmpty { "document.pdf" },
                            metadata = "$totalPages pages • ${markedPagesList.size} selected to delete",
                            badgeIcon = CandyIcons.Description,
                            badgeColor = colors.candyCoral,
                            containerColor = colors.candyLavender,
                            onChangeClick = { pdfPicker.launch(arrayOf("application/pdf")) }
                        )
                    }

                    item(key = "actions_header", span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Tap pages to remove",
                                style = FlippTheme.typography.titleLg,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.semantics { heading() }
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val hasMarked = markedPagesList.isNotEmpty()
                                Box(
                                    modifier = Modifier
                                        .background(
                                            if (!hasMarked) colors.surfaceContainerLow else colors.candyCoral,
                                            CircleShape
                                        )
                                        .border(
                                        FlippBorders.Ui,
                                        if (!hasMarked) colors.border else MaterialTheme.colorScheme.outline,
                                        CircleShape
                                    )
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "${markedPagesList.size} MARKED",
                                        style = FlippTheme.typography.labelSm,
                                        color = if (!hasMarked) MaterialTheme.colorScheme.onSurface else colors.onCandyCoral
                                    )
                                }
                                if (hasMarked) {
                                    CandyPillButton(
                                        text = "Clear",
                                        onClick = { markedPagesList = emptyList() },
                                        containerColor = colors.surfaceContainerLowest,
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                        visualHeight = 34.dp,
                                        testTag = "delete_clear_selection"
                                    )
                                }
                            }
                        }
                    }

                    items(count = totalPages, key = { it + 1 }) { zeroIdx ->
                        val pageNum = zeroIdx + 1
                        val isDeleted = markedPagesList.contains(pageNum)
                        val bitmap = thumbnails[zeroIdx]
                        val numLabel = String.format(Locale.US, "%02d", pageNum)
                        val cardInteraction = remember { MutableInteractionSource() }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, end = 6.dp)
                                .testTag("delete_page_card_$pageNum")
                                .toggleable(
                                    value = isDeleted,
                                    interactionSource = cardInteraction,
                                    indication = null,
                                    role = Role.Checkbox,
                                    onValueChange = { marked ->
                                        markedPagesList = if (marked) {
                                            if (markedPagesList.contains(pageNum)) markedPagesList else markedPagesList + pageNum
                                        } else {
                                            markedPagesList.filterNot { it == pageNum }
                                        }
                                    }
                                )
                        ) {
                            CandyShadowSurface(
                                modifier = Modifier.fillMaxWidth(),
                                containerColor = if (isDeleted) colors.candyCoral else colors.surfaceContainerLowest,
                                shadowOffset = if (isDeleted) FlippShadow.Md else FlippShadow.Sm,
                                shape = RoundedCornerShape(FlippRadius.Xl),
                                pressIndicationSource = cardInteraction
                            ) {
                                val cardTextColor = if (isDeleted) colors.onCandyCoral else MaterialTheme.colorScheme.onSurface
                                val cardBorderColor = if (isDeleted) MaterialTheme.colorScheme.outline else colors.border
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 128.dp)
                                        .padding(FlippSpacing.GutterMd),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    if (bitmap != null && !bitmap.isRecycled && bitmap.width > 0 && bitmap.height > 0) {
                                        Image(
                                            bitmap = bitmap.asImageBitmap(),
                                            contentDescription = "Page $pageNum preview",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .height(68.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .border(1.5.dp, cardBorderColor, RoundedCornerShape(8.dp))
                                                .alpha(if (isDeleted) 0.45f else 1f)
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .background(
                                                    if (isDeleted) colors.surfaceContainerLowest else colors.candyMint,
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
                                                text = numLabel,
                                                style = FlippTheme.typography.monoSm,
                                                color = if (isDeleted) MaterialTheme.colorScheme.onSurface else colors.onCandyMint
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                    }

                                    Text(
                                        text = "Page $pageNum",
                                        style = FlippTheme.typography.titleMd,
                                        color = cardTextColor
                                    )
                                    Text(
                                        text = if (isDeleted) "Delete" else "Keep",
                                        style = FlippTheme.typography.bodyMd,
                                        color = if (isDeleted) colors.onCandyCoral else colors.onSurfaceVariant
                                    )
                                }
                            }

                            if (isDeleted) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 6.dp, y = (-6).dp)
                                ) {
                                    CandyShadowSurface(
                                        containerColor = colors.candyYellow,
                                        shadowOffset = FlippShadow.Sm,
                                        shape = CircleShape
                                    ) {
                                        Box(
                                            modifier = Modifier.size(26.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Marked for deletion",
                                                tint = colors.onCandyYellow,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            3 -> {
                StitchInlineProgressCard(
                    label = progressController.statusLabel.ifEmpty { "Removing selected pages..." },
                    progress = progressController.progress,
                    detail = progressController.detail.ifEmpty { "Building trimmed PDF locally on device" },
                    operationKey = workflow.currentRunToken,
                    onCancel = { workflow.cancelProcessing(hasSelectedInput = selectedPdfUri != null) }
                )
            }

            4 -> {
                val remaining = (totalPages - markedPagesList.size).coerceAtLeast(1)
                val baseName = pdfFileName.substringBeforeLast(".").ifBlank { "document" }
                val outSize = tempPrunedFile?.length()?.let { formatByteSize(it) } ?: "Ready"
                StitchCompletionCard(
                    title = "Pages Removed!",
                    metadata = "Deleted ${markedPagesList.size} • $remaining remaining • $outSize",
                    saveLabel = "Save Updated PDF",
                    onSaveClick = { pdfSaver.launch("${baseName}_pruned.pdf") },
                    onShareClick = {
                        shareScratchArtifact(context, tempPrunedFile, "application/pdf", "Share updated PDF")
                    },
                    resetLabel = "Edit Another",
                    onResetClick = { resetState() },
                    savedNotice = savedNotice
                )
            }

            5 -> {
                StitchErrorCard(
                    message = errorMessage.ifEmpty { "Failed to delete selected pages." },
                    retryLabel = "Try Again",
                    onRetry = { stage = if (selectedPdfUri != null) 2 else 1 }
                )
            }
        }
    }
}
