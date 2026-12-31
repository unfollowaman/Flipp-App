package com.example

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.ui.components.CandyFluidChipItem
import com.example.ui.components.CandyFluidChipRow
import com.example.ui.components.CandyIcons
import com.example.ui.components.StitchCompletionCard
import com.example.ui.components.StitchConfigCard
import com.example.ui.components.StitchErrorCard
import com.example.ui.components.StitchInlineProgressCard
import com.example.ui.components.StitchOptionCard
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
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PdfToPngScreen(
    onBack: () -> Unit,
    initialUri: Uri? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val colors = FlippTheme.colors
    val recordSessionFile = LocalRecordSessionFile.current

    val workflow = rememberToolWorkflowHost(
        toolKey = "pdf_png",
        initialStage = if (initialUri != null) 2 else 1
    )
    // 1: Idle, 2: Configured, 3: Processing, 4: Completed, 5: Error
    var stage by workflow.stageState
    var selectedPdfUri by rememberSaveable { mutableStateOf(initialUri) }
    var fileName by rememberToolTextState("pdf_png", "fileName")
    var fileSizeStr by rememberToolSessionValueState<String?>("pdf_png", "fileSizeStr", null)
    var totalPages by rememberToolSessionValueState("pdf_png", "totalPages", 0)

    var formatOption by rememberSaveable { mutableStateOf("PNG") } // "PNG" or "JPG"
    var scaleOption by rememberSaveable { mutableIntStateOf(2) } // 1, 2, 3

    val progressController = workflow.progressController
    var errorMessage by workflow.errorMessageState
    var savedNotice by workflow.savedNoticeState

    val tempZipFileState = rememberToolScratchArtifactState("pdf_png")
    var tempZipFile by tempZipFileState

    LaunchedEffect(initialUri) {
        if (initialUri != null && fileName.isEmpty()) {
            try {
                val (resolvedName, resolvedSize, pages) = withContext(Dispatchers.IO) {
                    FileUtils.tryTakePersistableReadPermission(context, initialUri)
                    val name = FileUtils.getFileName(context, initialUri)
                    val size = FileUtils.getFileSizeString(context, initialUri)
                    val count = PdfUtils.getPdfPageCount(context, initialUri).coerceAtLeast(1)
                    Triple(name, size, count)
                }
                fileName = resolvedName
                fileSizeStr = resolvedSize
                totalPages = pages
                recordSessionFile(initialUri, pages)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("PdfToPngScreen", "Failed to open initial PDF", e)
                val pdfError = PdfErrorMapper.fromThrowable(e)
                errorMessage = pdfError.toUserMessage(
                    passwordLockedMessage = "This PDF is password-protected. Unlock it first before converting.",
                    fallbackMessage = "Failed to load PDF. Is it a valid, unencrypted document?"
                )
                stage = 5
            }
        }
    }

    LaunchedEffect(stage, tempZipFile) {
        workflow.reconcileAfterRestore(hasSelectedInput = selectedPdfUri != null)
        if (stage == 4 && !tempZipFileState.isAvailable) {
            stage = if (selectedPdfUri != null) 2 else 1
        }
    }

    fun resetState() {
        workflow.reset(targetStage = 1)
        tempZipFileState.clear()
        selectedPdfUri = null
        fileName = ""
        fileSizeStr = null
        totalPages = 0
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                selectedPdfUri = uri
                savedNotice = null
                tempZipFileState.clear()

                // Open Stage 2 immediately once metadata & page count are known; previews stream lazily
                workflow.launchWork { pickToken ->
                    try {
                        val (resolvedName, resolvedSize, count) = workflow.runInterruptibleIo {
                            FileUtils.tryTakePersistableReadPermission(context, uri)
                            val name = FileUtils.getFileName(context, uri)
                            val size = FileUtils.getFileSizeString(context, uri)
                            val pages = PdfUtils.getPdfPageCount(context, uri).coerceAtLeast(1)
                            Triple(name, size, pages)
                        }
                        withContext(Dispatchers.Main) {
                            if (!workflow.isCurrentRun(pickToken)) return@withContext
                            fileName = resolvedName
                            fileSizeStr = resolvedSize
                            totalPages = count
                            recordSessionFile(uri, count)
                            stage = 2
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLogger.e("PdfToPngScreen", "Failed to open PDF", e)
                        val pdfError = PdfErrorMapper.fromThrowable(e)
                        withContext(Dispatchers.Main) {
                            if (!workflow.isCurrentRun(pickToken)) return@withContext
                            errorMessage = pdfError.toUserMessage(
                                passwordLockedMessage = "This PDF is password-protected. Unlock it first before converting.",
                                fallbackMessage = "Failed to load PDF. Is it a valid, unencrypted document?"
                            )
                            stage = 5
                        }
                    }
                }
            }
        }
    )

    val zipSaver = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
        onResult = { uri ->
            saveScratchArtifactToUri(
                context = context,
                scope = coroutineScope,
                artifactState = tempZipFileState,
                destinationUri = uri,
                successToast = "Image ZIP saved!",
                failureToastPrefix = "Error saving ZIP",
                onSavedUri = { savedUri -> recordSessionFile(savedUri, null) },
                onSuccess = { savedNotice = "ZIP saved via Android Files. You can save again or share." },
                onMissingArtifact = { stage = if (selectedPdfUri != null) 2 else 1 }
            )
        }
    )

    fun startConversion() {
        if (stage == 3) return
        val uri = selectedPdfUri ?: return
        stage = 3
        progressController.begin(
            initialFraction = 0.06f,
            label = "Rendering pages to $formatOption...",
            detail = "Preparing ${scaleOption}× renderer..."
        )
        savedNotice = null

        workflow.launchWork { runToken ->
            val reportRange = progressController.createRangeThrottledDispatcher(
                scope = workflow.scope,
                startFraction = 0.08f,
                endFraction = 0.96f,
                detailFormatter = { current, total -> "Exported page $current of $total ($formatOption)..." },
                isStillActive = { workflow.isCurrentRun(runToken) && stage == 3 }
            )
            try {
                val zipArtifact = workflow.runInterruptibleIo {
                    ScratchFileManager.createArtifact(context.cacheDir, "converted_images_", ".zip") { fos ->
                        PdfUtils.exportPdfToImagesZip(
                            context = context,
                            pdfUri = uri,
                            format = formatOption,
                            scale = scaleOption,
                            outputStream = fos,
                            onProgress = reportRange
                        )
                    }
                }
                if (!workflow.isCurrentRun(runToken)) {
                    zipArtifact.close()
                    return@launchWork
                }
                tempZipFileState.publish(zipArtifact)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    progressController.finishCleanly(
                        finalLabel = "Complete!",
                        finalDetail = "Packaged $totalPages $formatOption image(s) into ZIP"
                    )
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    stage = 4
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("PdfToPngScreen", "PDF to Images conversion failed", e)
                val pdfError = PdfErrorMapper.fromThrowable(e)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    tempZipFileState.clear()
                    errorMessage = pdfError.toUserMessage(
                        passwordLockedMessage = "This PDF is password-protected. Unlock it first before converting.",
                        fallbackMessage = "Conversion failed. Check that the file is a valid PDF and try again."
                    )
                    stage = 5
                }
            }
        }
    }

    StitchToolScaffold(
        title = "PDF to Images",
        onBack = onBack,
        onReset = if (stage != 1) ({ resetState() }) else null,
        resetLabel = "Reset PDF to Images",
        bottomBar = if (stage == 2) {
            {
                StitchStickyActionFooter(
                    text = "Convert to $formatOption (${scaleOption}×)",
                    icon = CandyIcons.Image,
                    onClick = { startConversion() },
                    containerColor = colors.candyCoral,
                    shadowColor = colors.shadowLavender,
                    testTag = "pdf_to_images_action_button"
                )
            }
        } else {
            null
        }
    ) {
        when (stage) {
            1 -> {
                StitchToolEmptyState(
                    heroKind = ToolHeroKind.PDF_TO_IMAGES,
                    title = "PDF to Images",
                    subtitle = "Turn PDF pages into crisp JPG or PNG images right on your device.",
                    primaryButtonText = "Choose PDF",
                    primaryButtonIcon = CandyIcons.Image,
                    onPrimaryClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                    featureRows = listOf(
                        ToolFeatureHighlight(
                            icon = CandyIcons.Image,
                            badgeColor = colors.candyPink,
                            title = "JPG or PNG export",
                            description = "Pick lossless PNG or lighter JPG output."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.Tune,
                            badgeColor = colors.candyYellow,
                            title = "1×, 2×, or 3× resolution",
                            description = "Choose standard, recommended, or ultra-sharp rendering."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.Download,
                            badgeColor = colors.candyMint,
                            title = "Packaged as a clean ZIP",
                            description = "Save every page together with zero cloud uploads."
                        )
                    )
                )
            }

            2 -> {
                val meta = listOfNotNull(
                    if (totalPages > 0) "$totalPages pages" else null,
                    fileSizeStr
                ).joinToString(" • ").ifBlank { "PDF ready" }

                StitchSelectedDocumentCard(
                    fileName = fileName.ifEmpty { "document.pdf" },
                    metadata = meta,
                    badgeIcon = CandyIcons.Image,
                    badgeColor = colors.candyPink,
                    onChangeClick = { pdfPicker.launch(arrayOf("application/pdf")) }
                )

                Text(
                    text = "Output format",
                    style = FlippTheme.typography.titleLg,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                ) {
                    StitchOptionCard(
                        title = "PNG",
                        subtitle = "Lossless quality",
                        icon = CandyIcons.Image,
                        selected = formatOption == "PNG",
                        onClick = { formatOption = "PNG" },
                        modifier = Modifier.weight(1f),
                        testTag = "format_option_png"
                    )
                    StitchOptionCard(
                        title = "JPG",
                        subtitle = "Smaller size",
                        icon = CandyIcons.Image,
                        selected = formatOption == "JPG",
                        onClick = { formatOption = "JPG" },
                        modifier = Modifier.weight(1f),
                        testTag = "format_option_jpg"
                    )
                }

                StitchConfigCard(containerColor = colors.surfaceContainerLow) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterMd),
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                    ) {
                        Text(
                            text = "Render scale",
                            style = FlippTheme.typography.titleMd,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val scaleOptions = remember {
                            listOf(1 to "1× Standard", 2 to "2× Sharp", 3 to "3× Ultra")
                        }
                        val scaleItems = remember {
                            scaleOptions.map { (scale, label) ->
                                CandyFluidChipItem(
                                    label = label,
                                    testTag = "scale_option_${scale}x"
                                )
                            }
                        }
                        CandyFluidChipRow(
                            items = scaleItems,
                            selectedIndex = scaleOptions.indexOfFirst { it.first == scaleOption }.coerceAtLeast(0),
                            onSelect = { index -> scaleOption = scaleOptions[index].first },
                            equalWidth = true,
                            chipHorizontalPadding = 8.dp,
                            rowTestTag = "scale_option_fluid_row"
                        )
                    }
                }

                StitchPdfPagePreviewStrip(
                    pdfUri = selectedPdfUri,
                    totalPages = totalPages,
                    testTagPrefix = "pdf_to_images"
                )
            }

            3 -> {
                StitchInlineProgressCard(
                    label = progressController.statusLabel.ifEmpty { "Rendering pages to $formatOption..." },
                    progress = progressController.progress,
                    detail = progressController.detail.ifEmpty { "Rendering at ${scaleOption}× scale locally on your device" },
                    operationKey = workflow.currentRunToken,
                    onCancel = { workflow.cancelProcessing(selectedPdfUri != null) }
                )
            }

            4 -> {
                val baseName = fileName.substringBeforeLast(".").ifBlank { "pages" }
                val zipSize = tempZipFile?.length()?.let { formatByteSize(it) } ?: "Ready"
                StitchCompletionCard(
                    title = "Images Ready!",
                    metadata = "$totalPages pages • $formatOption (${scaleOption}×) • $zipSize",
                    saveLabel = "Save ZIP Archive",
                    onSaveClick = { zipSaver.launch("${baseName}_${formatOption.lowercase()}.zip") },
                    onShareClick = {
                        shareScratchArtifact(context, tempZipFile, "application/zip", "Share image archive")
                    },
                    resetLabel = "New File",
                    onResetClick = { resetState() },
                    savedNotice = savedNotice
                )
            }

            5 -> {
                StitchErrorCard(
                    message = errorMessage.ifEmpty { "Could not convert PDF pages to images." },
                    retryLabel = "Try Again",
                    onRetry = { stage = if (selectedPdfUri != null) 2 else 1 }
                )
            }
        }
    }
}
