package com.example

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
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
import com.example.ui.components.shareScratchArtifact
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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

    // 1: Idle, 2: Select Pages, 3: Processing, 4: Completed, 5: Error
    var stage by rememberSaveable { mutableIntStateOf(if (initialUri != null) 2 else 1) }
    var selectedPdfUri by rememberSaveable { mutableStateOf(initialUri) }
    var pdfFileName by rememberSaveable { mutableStateOf("") }
    var totalPages by rememberSaveable { mutableIntStateOf(1) }
    val thumbnails = remember { mutableStateListOf<Bitmap>() }
    val markedForDeletion = remember { mutableStateListOf<Int>() }

    var progressVal by remember { mutableFloatStateOf(0f) }
    var errorMessage by remember { mutableStateOf("") }
    var savedNotice by remember { mutableStateOf<String?>(null) }

    val tempPrunedFileState = rememberScratchArtifactState()
    var tempPrunedFile by tempPrunedFileState

    LaunchedEffect(initialUri) {
        if (initialUri != null && pdfFileName.isEmpty()) {
            pdfFileName = FileUtils.getFileName(context, initialUri)
            totalPages = withContext(Dispatchers.IO) {
                try {
                    PdfUtils.getPdfPageCount(context, initialUri).coerceAtLeast(1)
                } catch (_: Exception) {
                    1
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            thumbnails.forEach { if (!it.isRecycled) it.recycle() }
            thumbnails.clear()
        }
    }

    LaunchedEffect(stage, tempPrunedFile) {
        if (stage == 4 && !tempPrunedFileState.isAvailable) {
            stage = if (selectedPdfUri != null) 2 else 1
        }
    }

    fun resetState() {
        thumbnails.forEach { if (!it.isRecycled) it.recycle() }
        thumbnails.clear()
        markedForDeletion.clear()
        tempPrunedFile = null
        selectedPdfUri = null
        pdfFileName = ""
        totalPages = 1
        progressVal = 0f
        errorMessage = ""
        savedNotice = null
        stage = 1
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                selectedPdfUri = uri
                pdfFileName = FileUtils.getFileName(context, uri)
                savedNotice = null
                tempPrunedFile = null

                coroutineScope.launch(Dispatchers.IO) {
                    try {
                        val count = PdfUtils.getPdfPageCount(context, uri)
                        val thumbs = loadPdfThumbnails(context, uri, maxPages = 50)
                        withContext(Dispatchers.Main) {
                            thumbnails.forEach { if (!it.isRecycled) it.recycle() }
                            thumbnails.clear()
                            thumbnails.addAll(thumbs)
                            totalPages = count
                            markedForDeletion.clear()
                            stage = 2
                        }
                    } catch (e: Exception) {
                        AppLogger.e("DeletePdfPagesScreen", "Error opening PDF", e)
                        withContext(Dispatchers.Main) {
                            errorMessage = "Could not open PDF: ${e.message ?: "Invalid or protected file"}"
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
            val scratchArtifact = tempPrunedFile
            if (uri != null && scratchArtifact != null && tempPrunedFileState.isAvailable) {
                coroutineScope.launch(Dispatchers.IO) {
                    try {
                        scratchArtifact.copyTo(context, uri)
                        withContext(Dispatchers.Main) {
                            savedNotice = "Saved via Android Files. You can save again or share."
                            Toast.makeText(context, "Updated PDF saved!", Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: Exception) {
                        AppLogger.e("DeletePdfPagesScreen", "Error saving pruned PDF", e)
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "Error saving: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
    )

    fun startDeletion() {
        val uri = selectedPdfUri ?: return
        if (markedForDeletion.isEmpty()) {
            Toast.makeText(context, "Select at least one page to remove.", Toast.LENGTH_SHORT).show()
            return
        }
        if (markedForDeletion.size >= totalPages) {
            Toast.makeText(context, "At least 1 page must remain in the PDF.", Toast.LENGTH_LONG).show()
            return
        }

        stage = 3
        progressVal = 0.35f
        savedNotice = null

        coroutineScope.launch(Dispatchers.IO) {
            try {
                val artifact = ScratchFileManager.createArtifact(context.cacheDir, "pruned_document_", ".pdf") { fos ->
                    PdfUtils.deletePdfPages(
                        context = context,
                        pdfUri = uri,
                        pagesToDelete = markedForDeletion.toSet(),
                        outputStream = fos
                    )
                }
                tempPrunedFileState.publish(artifact)
                withContext(Dispatchers.Main) {
                    progressVal = 1f
                    stage = 4
                }
            } catch (e: Exception) {
                AppLogger.e("DeletePdfPagesScreen", "Deletion failed", e)
                withContext(Dispatchers.Main) {
                    tempPrunedFile = null
                    errorMessage = "Deletion failed: ${e.message ?: "Unable to modify PDF"}"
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
        bottomBar = if (stage == 2) {
            {
                val label = if (markedForDeletion.isEmpty()) {
                    "Select Pages to Delete"
                } else {
                    "Delete ${markedForDeletion.size} Page${if (markedForDeletion.size == 1) "" else "s"} & Save"
                }
                StitchStickyActionFooter(
                    text = label,
                    icon = Icons.Rounded.Delete,
                    onClick = { startDeletion() },
                    containerColor = colors.candyCoral,
                    shadowColor = colors.shadowLavender,
                    enabled = markedForDeletion.isNotEmpty() && markedForDeletion.size < totalPages,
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
                    showDashedDropZone = true,
                    dropZoneTitle = "Tap to choose a PDF",
                    dropZoneSubtitle = "100% offline • Keep remaining pages sharp",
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
                StitchSelectedDocumentCard(
                    fileName = pdfFileName.ifEmpty { "document.pdf" },
                    metadata = "$totalPages pages • ${markedForDeletion.size} selected to delete",
                    badgeIcon = CandyIcons.Description,
                    badgeColor = colors.candyCoral,
                    containerColor = colors.candyLavender,
                    onChangeClick = { pdfPicker.launch(arrayOf("application/pdf")) }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Tap pages to remove",
                        style = FlippTheme.typography.titleLg,
                        color = InkColor
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .background(
                                    if (markedForDeletion.isEmpty()) colors.surfaceContainerLow else colors.candyCoral,
                                    CircleShape
                                )
                                .border(FlippBorders.Ui, InkColor, CircleShape)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "${markedForDeletion.size} MARKED",
                                style = FlippTheme.typography.labelSm,
                                color = InkColor
                            )
                        }
                        if (markedForDeletion.isNotEmpty()) {
                            CandyPillButton(
                                text = "Clear",
                                onClick = { markedForDeletion.clear() },
                                containerColor = colors.surfaceContainerLowest,
                                contentColor = InkColor,
                                visualHeight = 34.dp,
                                testTag = "delete_clear_selection"
                            )
                        }
                    }
                }

                val pageIndices = (1..totalPages).toList()
                Column(verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)) {
                    pageIndices.chunked(2).forEach { rowPages ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                        ) {
                            rowPages.forEach { pageNum ->
                                val isDeleted = markedForDeletion.contains(pageNum)
                                val bitmap = thumbnails.getOrNull(pageNum - 1)
                                val numLabel = String.format(Locale.US, "%02d", pageNum)

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(top = 6.dp, end = 6.dp)
                                        .testTag("delete_page_card_$pageNum")
                                        .toggleable(
                                            value = isDeleted,
                                            role = Role.Checkbox,
                                            onValueChange = { marked ->
                                                if (marked) {
                                                    if (!markedForDeletion.contains(pageNum)) {
                                                        markedForDeletion.add(pageNum)
                                                    }
                                                } else {
                                                    markedForDeletion.remove(pageNum)
                                                }
                                            }
                                        )
                                ) {
                                    CandyShadowSurface(
                                        modifier = Modifier.fillMaxWidth(),
                                        containerColor = if (isDeleted) colors.candyCoral else colors.surfaceContainerLowest,
                                        shadowOffset = if (isDeleted) FlippShadow.Md else FlippShadow.Sm,
                                        shape = RoundedCornerShape(FlippRadius.Xl)
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 128.dp)
                                                .padding(FlippSpacing.GutterMd),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            if (bitmap != null && !bitmap.isRecycled) {
                                                Image(
                                                    bitmap = bitmap.asImageBitmap(),
                                                    contentDescription = "Page $pageNum preview",
                                                    contentScale = ContentScale.Fit,
                                                    modifier = Modifier
                                                        .height(68.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .border(1.5.dp, InkColor, RoundedCornerShape(8.dp))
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
                                                        .border(FlippBorders.Ui, InkColor, CircleShape),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = numLabel,
                                                        style = FlippTheme.typography.monoSm,
                                                        color = InkColor
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(6.dp))
                                            }

                                            Text(
                                                text = "Page $pageNum",
                                                style = FlippTheme.typography.titleMd,
                                                color = InkColor
                                            )
                                            Text(
                                                text = if (isDeleted) "Delete" else "Keep",
                                                style = FlippTheme.typography.bodyMd,
                                                color = if (isDeleted) InkColor else colors.onSurfaceVariant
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
                                                        tint = InkColor,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            if (rowPages.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            3 -> {
                StitchInlineProgressCard(
                    label = "Removing selected pages...",
                    progress = progressVal,
                    detail = "Building trimmed PDF locally on device"
                )
            }

            4 -> {
                val remaining = (totalPages - markedForDeletion.size).coerceAtLeast(1)
                val baseName = pdfFileName.substringBeforeLast(".").ifBlank { "document" }
                val outSize = tempPrunedFile?.length()?.let { formatByteSize(it) } ?: "Ready"
                StitchCompletionCard(
                    title = "Pages Removed!",
                    metadata = "Deleted ${markedForDeletion.size} • $remaining remaining • $outSize",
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
