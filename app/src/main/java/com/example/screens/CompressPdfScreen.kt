package com.example

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.ui.components.CandyIcons
import com.example.ui.components.StitchCompletionCard
import com.example.ui.components.StitchConfigCard
import com.example.ui.components.StitchErrorCard
import com.example.ui.components.StitchInfoCallout
import com.example.ui.components.StitchInlineProgressCard
import com.example.ui.components.StitchPdfPagePreviewStrip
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
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CompressPdfScreen(
    onBack: () -> Unit,
    initialUri: Uri? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val colors = FlippTheme.colors
    val recordSessionFile = LocalRecordSessionFile.current

    val workflow = rememberToolWorkflowHost(
        toolKey = "compress_pdf",
        initialStage = if (initialUri != null) 2 else 1
    )
    // 1: Idle, 2: Ready, 3: Processing, 4: Completed, 5: Error
    var stage by workflow.stageState
    var selectedPdfUri by rememberSaveable { mutableStateOf(initialUri) }
    var pdfFileName by rememberToolTextState("compress_pdf", "pdfFileName")
    var originalSizeBytes by rememberToolSessionValueState("compress_pdf", "originalSizeBytes", 0L)
    var compressedSizeBytes by rememberToolSessionValueState("compress_pdf", "compressedSizeBytes", 0L)
    var totalPages by rememberToolSessionValueState("compress_pdf", "totalPages", 1)
    var selectedPresetName by rememberSaveable { mutableStateOf(PdfCompressionPreset.RECOMMENDED.apiLevel) }
    var optimizedImageCount by rememberToolSessionValueState("compress_pdf", "optimizedImageCount", 0)

    val progressController = workflow.progressController
    var errorMessage by workflow.errorMessageState
    var savedNotice by workflow.savedNoticeState

    val tempCompressedFileState = rememberToolScratchArtifactState("compress_pdf")
    var tempCompressedFile by tempCompressedFileState

    val selectedPreset = remember(selectedPresetName) {
        PdfCompressionPreset.fromLevelString(selectedPresetName)
    }

    LaunchedEffect(initialUri) {
        if (initialUri != null && pdfFileName.isEmpty()) {
            try {
                val (resolvedName, sizeBytes, count) = withContext(Dispatchers.IO) {
                    FileUtils.tryTakePersistableReadPermission(context, initialUri)
                    val name = FileUtils.getFileName(context, initialUri)
                    val sz = FileUtils.getFileSize(context, initialUri)
                    val pages = PdfUtils.validateUnencryptedPdfAndCountPages(context, initialUri)
                    Triple(name, sz, pages)
                }
                pdfFileName = resolvedName
                originalSizeBytes = sizeBytes
                totalPages = count
                recordSessionFile(initialUri, count)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("CompressPdfScreen", "Error opening initial PDF", e)
                val pdfError = PdfErrorMapper.fromThrowable(e)
                errorMessage = pdfError.toUserMessage(
                    passwordLockedMessage = "This PDF is password-protected. Unlock it first before compressing.",
                    fallbackMessage = "Could not open this PDF. Check that it is valid and not password-protected."
                )
                stage = 5
            }
        }
    }

    LaunchedEffect(stage, tempCompressedFile) {
        workflow.reconcileAfterRestore(hasSelectedInput = selectedPdfUri != null)
        if (stage == 4 && !tempCompressedFileState.isAvailable) {
            stage = if (selectedPdfUri != null) 2 else 1
        }
    }

    fun resetState() {
        workflow.reset(targetStage = 1)
        tempCompressedFileState.clear()
        selectedPdfUri = null
        pdfFileName = ""
        originalSizeBytes = 0L
        compressedSizeBytes = 0L
        optimizedImageCount = 0
        totalPages = 1
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                selectedPdfUri = uri
                savedNotice = null
                tempCompressedFileState.clear()
                workflow.launchWork { pickToken ->
                    try {
                        val (resolvedName, resolvedSize, count) = workflow.runInterruptibleIo {
                            FileUtils.tryTakePersistableReadPermission(context, uri)
                            val name = FileUtils.getFileName(context, uri)
                            val size = FileUtils.getFileSize(context, uri)
                            val pages = PdfUtils.validateUnencryptedPdfAndCountPages(context, uri)
                            Triple(name, size, pages)
                        }
                        withContext(Dispatchers.Main) {
                            if (!workflow.isCurrentRun(pickToken)) return@withContext
                            pdfFileName = resolvedName
                            originalSizeBytes = resolvedSize
                            totalPages = count
                            recordSessionFile(uri, count)
                            stage = 2
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLogger.e("CompressPdfScreen", "Error opening PDF", e)
                        val pdfError = PdfErrorMapper.fromThrowable(e)
                        withContext(Dispatchers.Main) {
                            if (!workflow.isCurrentRun(pickToken)) return@withContext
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
                onSavedUri = { savedUri -> recordSessionFile(savedUri, totalPages) },
                onSuccess = { savedNotice = "Saved via Android Files. You can save again or share." },
                onMissingArtifact = { stage = if (selectedPdfUri != null) 2 else 1 }
            )
        }
    )

    fun startCompression() {
        if (stage == 3) return
        val uri = selectedPdfUri ?: return
        stage = 3
        progressController.begin(
            initialFraction = 0.06f,
            label = "Compressing PDF...",
            detail = "Reading PDF structure..."
        )
        savedNotice = null
        optimizedImageCount = 0

        workflow.launchWork { runToken ->
            val reportProgress = progressController.createThrottledDispatcher(workflow.scope) {
                workflow.isCurrentRun(runToken) && stage == 3
            }
            try {
                var metrics: PdfCompressionMetrics? = null
                val artifact = workflow.runInterruptibleIo {
                    ScratchFileManager.createArtifact(context.cacheDir, "compressed_document_", ".pdf") { fos ->
                        metrics = PdfUtils.compressPdfWithMetrics(
                            context = context,
                            pdfUri = uri,
                            level = selectedPreset.apiLevel,
                            outputStream = fos,
                            onProgress = reportProgress
                        )
                    }
                }
                if (!workflow.isCurrentRun(runToken)) {
                    artifact.close()
                    return@launchWork
                }
                val newSize = artifact.length()
                tempCompressedFileState.publish(artifact)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    val resolvedMetrics = metrics
                    if (originalSizeBytes <= 0L && resolvedMetrics != null) {
                        originalSizeBytes = resolvedMetrics.originalBytes
                    }
                    compressedSizeBytes = newSize
                    optimizedImageCount = metrics?.imagesOptimized ?: 0
                    progressController.finishCleanly(
                        finalLabel = "Complete!",
                        finalDetail = "Optimized PDF ready (${formatByteSize(newSize)})"
                    )
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    stage = 4
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("CompressPdfScreen", "Compression failed", e)
                val pdfError = PdfErrorMapper.fromThrowable(e)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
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
                            color = MaterialTheme.colorScheme.onSurface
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
                                        color = if (isSelected) colors.border else colors.outlineVariant,
                                        shape = RoundedCornerShape(FlippRadius.Md)
                                    )
                                    .selectable(
                                        selected = isSelected,
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = androidx.compose.material3.ripple(
                                            bounded = true,
                                            color = MaterialTheme.colorScheme.onSurface
                                        ),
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
                                        .border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                        .padding(4.dp)
                                ) {
                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(MaterialTheme.colorScheme.onSurface, CircleShape)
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
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (preset == PdfCompressionPreset.RECOMMENDED) {
                                            Box(
                                                modifier = Modifier
                                                    .background(colors.candyMint, CircleShape)
                                                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = "Default",
                                                    style = FlippTheme.typography.labelSm,
                                                    color = colors.onCandyMint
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

                StitchPdfPagePreviewStrip(
                    pdfUri = selectedPdfUri,
                    totalPages = totalPages,
                    testTagPrefix = "compress"
                )
            }

            3 -> {
                StitchInlineProgressCard(
                    label = progressController.statusLabel.ifEmpty { "Compressing PDF..." },
                    progress = progressController.progress,
                    detail = progressController.detail.ifEmpty { "Preparing document optimization..." },
                    operationKey = workflow.currentRunToken,
                    onCancel = { workflow.cancelProcessing(selectedPdfUri != null) }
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
                                    .border(FlippBorders.Ui, colors.border, CircleShape)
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
                                Text(formatByteSize(originalSizeBytes), style = FlippTheme.typography.monoSm, color = MaterialTheme.colorScheme.onSurface)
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
                                Text("$optimizedImageCount", style = FlippTheme.typography.monoSm, color = MaterialTheme.colorScheme.onSurface)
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
