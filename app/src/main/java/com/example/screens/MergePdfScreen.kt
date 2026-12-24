package com.example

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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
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
    val coroutineScope = rememberCoroutineScope()
    val colors = FlippTheme.colors

    // 1: Idle, 2: Files Selected & Queue, 3: Processing, 4: Completed, 5: Error
    var stage by rememberSaveable { mutableIntStateOf(if (initialUris.isNotEmpty()) 2 else 1) }
    var selectedPdfUriStrings by rememberSaveable { mutableStateOf(initialUris.map(Uri::toString)) }
    val selectedPdfUris = remember(selectedPdfUriStrings) { selectedPdfUriStrings.map(Uri::parse) }
    val fileMetaMap = remember { mutableStateMapOf<String, MergeFileMeta>() }

    val progressController = rememberToolProgressController()
    var errorMessage by rememberSaveable { mutableStateOf("") }
    var savedNotice by rememberSaveable { mutableStateOf<String?>(null) }
    var activeRunToken by remember { mutableIntStateOf(0) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    val tempPdfFileState = rememberToolScratchArtifactState("merge_pdf")
    var tempPdfFile by tempPdfFileState

    LaunchedEffect(selectedPdfUriStrings) {
        val missingUris = selectedPdfUriStrings.filterNot { fileMetaMap.containsKey(it) }
        if (missingUris.isNotEmpty()) {
            val loaded = withContext(Dispatchers.IO) {
                missingUris.associateWith { uriStr ->
                    val uri = Uri.parse(uriStr)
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
        if (stage == 4 && !tempPdfFileState.isAvailable) {
            stage = if (selectedPdfUris.isNotEmpty()) 2 else 1
        }
    }

    fun resetAll() {
        activeRunToken += 1
        activeJob?.cancel()
        activeJob = null
        selectedPdfUriStrings = emptyList()
        fileMetaMap.clear()
        tempPdfFileState.clear()
        progressController.reset()
        errorMessage = ""
        savedNotice = null
        stage = 1
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                selectedPdfUriStrings = selectedPdfUriStrings + uris.map(Uri::toString)
                tempPdfFileState.clear()
                savedNotice = null
                stage = 2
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
        val runToken = ++activeRunToken
        activeJob?.cancel()
        val urisToMerge = selectedPdfUris.toList()
        stage = 3
        progressController.begin(
            initialFraction = 0.05f,
            label = "Merging ${urisToMerge.size} PDF files...",
            detail = "Preparing merge stream..."
        )
        savedNotice = null
        val reportProgress = progressController.createThrottledDispatcher(coroutineScope) {
            runToken == activeRunToken && stage == 3
        }

        activeJob = coroutineScope.launch(Dispatchers.IO) {
            try {
                val artifact = ScratchFileManager.createArtifact(context.cacheDir, "merged_pdf_", ".pdf") { fos ->
                    PdfUtils.mergePdfs(
                        context = context,
                        pdfUris = urisToMerge,
                        outputStream = fos,
                        onStageProgress = reportProgress
                    )
                }
                if (runToken != activeRunToken) {
                    artifact.close()
                    return@launch
                }
                tempPdfFileState.publish(artifact)
                withContext(Dispatchers.Main) {
                    if (runToken != activeRunToken) return@withContext
                    progressController.finishCleanly(
                        finalLabel = "Complete!",
                        finalDetail = "Combined ${urisToMerge.size} PDF files"
                    )
                    if (runToken != activeRunToken) return@withContext
                    stage = 4
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("MergePdfScreen", "Merge failed", e)
                val pdfError = PdfErrorMapper.fromThrowable(e)
                withContext(Dispatchers.Main) {
                    if (runToken != activeRunToken) return@withContext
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
                    showDashedDropZone = true,
                    dropZoneTitle = "Tap to select PDFs",
                    dropZoneSubtitle = "Select 2 or more files • 100% offline",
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
                            description = "Move documents up or down before merging."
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Document order",
                        style = FlippTheme.typography.titleLg,
                        color = InkColor
                    )
                    Box(
                        modifier = Modifier
                            .background(colors.candyMint, CircleShape)
                            .border(FlippBorders.Ui, InkColor, CircleShape)
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "${selectedPdfUris.size} FILES",
                            style = FlippTheme.typography.labelSm,
                            color = InkColor
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)) {
                    selectedPdfUriStrings.forEachIndexed { index, uriStr ->
                        val meta = fileMetaMap[uriStr]
                        val pages = meta?.pageCount
                        val pageStr = if (pages != null && pages > 0) "$pages pages" else "Reading..."
                        val sizeStr = meta?.sizeStr
                        val metaStr = if (sizeStr != null) "$pageStr • $sizeStr" else pageStr
                        val displayName = meta?.name ?: Uri.parse(uriStr).lastPathSegment ?: "document.pdf"
                        val numberLabel = String.format(Locale.US, "%02d", index + 1)

                        CandyShadowSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("merge_queue_item_$index"),
                            containerColor = colors.surfaceContainerLowest,
                            shadowOffset = FlippShadow.Sm,
                            shape = RoundedCornerShape(FlippRadius.Xl)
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
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .background(badgePalette[index % badgePalette.size], CircleShape)
                                            .border(FlippBorders.Ui, InkColor, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = numberLabel,
                                            style = FlippTheme.typography.monoSm,
                                            color = InkColor
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = displayName,
                                            style = FlippTheme.typography.titleMd,
                                            color = InkColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = metaStr,
                                            style = FlippTheme.typography.monoSm,
                                            color = colors.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            if (index > 0) {
                                                val updated = selectedPdfUriStrings.toMutableList()
                                                val item = updated.removeAt(index)
                                                updated.add(index - 1, item)
                                                selectedPdfUriStrings = updated
                                            }
                                        },
                                        enabled = index > 0,
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowUp,
                                            contentDescription = "Move file ${index + 1} up",
                                            tint = if (index > 0) InkColor else colors.outlineVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (index < selectedPdfUriStrings.lastIndex) {
                                                val updated = selectedPdfUriStrings.toMutableList()
                                                val item = updated.removeAt(index)
                                                updated.add(index + 1, item)
                                                selectedPdfUriStrings = updated
                                            }
                                        },
                                        enabled = index < selectedPdfUriStrings.lastIndex,
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "Move file ${index + 1} down",
                                            tint = if (index < selectedPdfUriStrings.lastIndex) InkColor else colors.outlineVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            val updated = selectedPdfUriStrings.toMutableList()
                                            updated.removeAt(index)
                                            selectedPdfUriStrings = updated
                                            if (updated.isEmpty()) stage = 1
                                        },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Remove file ${index + 1}",
                                            tint = InkColor
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                CandyPillButton(
                    text = "Add More PDFs",
                    leadingIcon = Icons.Rounded.Add,
                    onClick = { filePicker.launch(arrayOf("application/pdf")) },
                    containerColor = colors.surfaceContainerLowest,
                    contentColor = InkColor,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "add_more_pdfs_button"
                )

                if (selectedPdfUris.size < 2) {
                    StitchInfoCallout(
                        text = "Add at least one more PDF to merge documents together."
                    )
                }
            }

            3 -> {
                StitchInlineProgressCard(
                    label = progressController.statusLabel.ifEmpty { "Merging PDF files..." },
                    progress = progressController.progress,
                    detail = progressController.detail.ifEmpty { "Combining document streams locally on your device" }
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
