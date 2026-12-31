package com.example

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.platform.testTag
import com.example.ocr.OcrRepository
import com.example.ocr.OfflineOcrRegistry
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
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PdfToWordScreen(
    onBack: () -> Unit,
    initialUri: Uri? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val colors = FlippTheme.colors
    val recordSessionFile = LocalRecordSessionFile.current
    var ocrAvailable by remember { mutableStateOf(OfflineOcrRegistry.get().isAvailable) }
    LaunchedEffect(context) {
        if (!ocrAvailable) {
            ocrAvailable = withContext(Dispatchers.IO) {
                OcrRepository.isOcrAvailable(context)
            }
        }
    }

    val workflow = rememberToolWorkflowHost(
        toolKey = "pdf_word",
        initialStage = if (initialUri != null) 2 else 1
    )
    // 1: Idle, 2: Ready, 3: Processing, 4: Completed, 5: Error
    var stage by workflow.stageState
    var selectedPdfUri by rememberSaveable { mutableStateOf(initialUri) }
    var pdfFileName by rememberToolTextState("pdf_word", "pdfFileName")
    var pdfFileSize by rememberToolTextState("pdf_word", "pdfFileSize")
    var totalPages by rememberToolSessionValueState("pdf_word", "totalPages", 1)
    val progressController = workflow.progressController
    var errorMessage by workflow.errorMessageState
    var savedNotice by workflow.savedNoticeState
    var conversionReport by rememberToolSessionValueState<PdfToWordConversionReport?>("pdf_word", "report", null)

    val tempDocxFileState = rememberToolScratchArtifactState("pdf_word")
    var tempDocxFile by tempDocxFileState

    LaunchedEffect(initialUri) {
        if (initialUri != null && pdfFileName.isEmpty()) {
            try {
                val (resolvedName, resolvedSize, pages) = withContext(Dispatchers.IO) {
                    FileUtils.tryTakePersistableReadPermission(context, initialUri)
                    val name = FileUtils.getFileName(context, initialUri)
                    val size = FileUtils.getFileSizeString(context, initialUri) ?: ""
                    val count = PdfUtils.getPdfPageCount(context, initialUri).coerceAtLeast(1)
                    Triple(name, size, count)
                }
                pdfFileName = resolvedName
                pdfFileSize = resolvedSize
                totalPages = pages
                recordSessionFile(initialUri, pages)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("PdfToWordScreen", "Error opening initial PDF", e)
                errorMessage = PdfErrorMapper.fromThrowable(e).toUserMessage(
                    passwordLockedMessage = "This PDF is password protected. Unlock it first, then try converting again.",
                    fallbackMessage = "Could not open this PDF. It may be invalid, damaged, or unreadable."
                )
                stage = 5
            }
        }
    }

    LaunchedEffect(stage, tempDocxFile) {
        workflow.reconcileAfterRestore(hasSelectedInput = selectedPdfUri != null)
        if (stage == 4 && !tempDocxFileState.isAvailable) {
            stage = if (selectedPdfUri != null) 2 else 1
        }
    }

    fun resetState() {
        workflow.reset(targetStage = 1)
        tempDocxFileState.clear()
        selectedPdfUri = null
        pdfFileName = ""
        pdfFileSize = ""
        totalPages = 1
        conversionReport = null
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                selectedPdfUri = uri
                savedNotice = null
                conversionReport = null
                tempDocxFileState.clear()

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
                            recordSessionFile(uri, count)
                            stage = 2
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLogger.e("PdfToWordScreen", "Error opening PDF", e)
                        val mapped = PdfErrorMapper.fromThrowable(e).toUserMessage(
                            passwordLockedMessage = "This PDF is password protected. Unlock it first, then try converting again.",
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

    val docxSaver = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        ),
        onResult = { uri ->
            saveScratchArtifactToUri(
                context = context,
                scope = coroutineScope,
                artifactState = tempDocxFileState,
                destinationUri = uri,
                successToast = "Word document saved!",
                failureToastPrefix = "Error saving",
                onSavedUri = { savedUri -> recordSessionFile(savedUri, null) },
                onSuccess = { savedNotice = "DOCX saved via Android Files. You can save again or share." },
                onMissingArtifact = { stage = if (selectedPdfUri != null) 2 else 1 }
            )
        }
    )

    fun startConversion() {
        if (stage == 3) return
        val uri = selectedPdfUri ?: return
        stage = 3
        conversionReport = null
        progressController.begin(
            initialFraction = 0.05f,
            label = "Analyzing layout & building Word (.docx)...",
            detail = "Opening PDF..."
        )
        savedNotice = null

        workflow.launchWork(
            onCancel = { OcrRepository.cancelActive() }
        ) { runToken ->
            val reportProgress = progressController.createThrottledDispatcher(workflow.scope) {
                workflow.isCurrentRun(runToken) && stage == 3
            }
            try {
                lateinit var report: PdfToWordConversionReport
                val artifact = workflow.runInterruptibleIo {
                    ScratchFileManager.createArtifact(context.cacheDir, "converted_document_", ".docx") { fos ->
                        report = PdfUtils.convertPdfToWordWithReport(
                            context = context,
                            pdfUri = uri,
                            outputStream = fos,
                            onProgress = reportProgress
                        )
                    }
                }
                if (!workflow.isCurrentRun(runToken)) {
                    artifact.close()
                    return@launchWork
                }
                tempDocxFileState.publish(artifact)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    conversionReport = report
                    progressController.finishCleanly(
                        finalLabel = "Complete!",
                        finalDetail = "Converted $totalPages page(s) to structural .docx"
                    )
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    stage = 4
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("PdfToWordScreen", "DOCX conversion failed", e)
                val pdfError = PdfErrorMapper.fromThrowable(e)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    tempDocxFileState.clear()
                    errorMessage = pdfError.toUserMessage(
                        passwordLockedMessage = "This PDF is password-protected. Unlock it first before converting.",
                        fallbackMessage = "Conversion failed. Unable to extract document structure into DOCX."
                    )
                    stage = 5
                }
            }
        }
    }

    StitchToolScaffold(
        title = "PDF to Word",
        onBack = onBack,
        onReset = if (stage != 1) ({ resetState() }) else null,
        resetLabel = "Reset PDF to Word",
        bottomBar = if (stage == 2) {
            {
                StitchStickyActionFooter(
                    text = "Convert to Word (.docx)",
                    icon = CandyIcons.Description,
                    onClick = { startConversion() },
                    containerColor = colors.candyYellow,
                    shadowColor = colors.shadow,
                    testTag = "pdf_to_word_action_button"
                )
            }
        } else {
            null
        }
    ) {
        when (stage) {
            1 -> {
                StitchToolEmptyState(
                    heroKind = ToolHeroKind.PDF_TO_WORD,
                    title = "PDF to Word",
                    subtitle = "Convert PDFs into structured Word (.docx) files preserving headings, tables, lists, columns, and embedded images.",
                    primaryButtonText = "Choose PDF",
                    primaryButtonIcon = CandyIcons.Description,
                    onPrimaryClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                    showDashedDropZone = true,
                    dropZoneTitle = "Tap to choose a PDF",
                    dropZoneSubtitle = "100% offline • Structural .docx output",
                    featureRows = listOf(
                        ToolFeatureHighlight(
                            icon = CandyIcons.Description,
                            badgeColor = colors.candyBlue,
                            title = "Tables, headings & styling",
                            description = "Reconstructs Word tables, bold/italic runs, headings, lists, and reading columns."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.Image,
                            badgeColor = colors.candyYellow,
                            title = "Embedded figures & layouts",
                            description = "Preserves page images and multi-column reading order cleanly."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.ShieldCheck,
                            badgeColor = colors.candyMint,
                            title = "100% offline • Scanned-page aware",
                            description = if (ocrAvailable) {
                                "Offline OCR is active for scanned pages, with zero uploads."
                            } else {
                                "Offline OCR module is not yet installed; scanned pages preserve images and report a notice."
                            }
                        )
                    )
                )
            }

            2 -> {
                val meta = listOfNotNull("$totalPages pages", pdfFileSize.takeIf { it.isNotBlank() }).joinToString(" • ")
                StitchSelectedDocumentCard(
                    fileName = pdfFileName.ifEmpty { "document.pdf" },
                    metadata = meta,
                    badgeIcon = CandyIcons.Description,
                    badgeColor = colors.candyBlue,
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
                            text = "Structural OpenXML (.docx) Export",
                            style = FlippTheme.typography.titleLg,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Reconstructs headings, styled runs (bold, italic, size), Word tables, bulleted/numbered lists, multi-column order, and embedded images directly on-device.",
                            style = FlippTheme.typography.bodyMd,
                            color = colors.onSurfaceVariant
                        )
                    }
                }

                StitchInfoCallout(
                    text = if (ocrAvailable) {
                        "Offline OCR is enabled: image-only scanned pages will automatically run local text recognition."
                    } else {
                        "Digital text, tables, formatting & images convert structurally. Offline OCR is not yet installed — image-only scanned pages retain their images and include a diagnostic notice."
                    }
                )

                StitchPdfPagePreviewStrip(
                    pdfUri = selectedPdfUri,
                    totalPages = totalPages,
                    testTagPrefix = "pdf_to_word"
                )
            }

            3 -> {
                StitchInlineProgressCard(
                    label = progressController.statusLabel.ifEmpty { "Analyzing layout & building Word (.docx)..." },
                    progress = progressController.progress,
                    detail = progressController.detail.ifEmpty { "Reconstructing tables, headings, styling, and embedded images locally" },
                    operationKey = workflow.currentRunToken,
                    onCancel = { workflow.cancelProcessing(selectedPdfUri != null) }
                )
            }

            4 -> {
                val baseName = pdfFileName.substringBeforeLast(".").ifBlank { "document" }
                val outSize = tempDocxFile?.length()?.let { formatByteSize(it) } ?: "Ready"
                val report = conversionReport
                val detailParts = buildList {
                    add("$totalPages pages")
                    add(".docx")
                    add(outSize)
                    if (report != null) {
                        if (report.tablesDetected > 0) add("${report.tablesDetected} table(s)")
                        if (report.imagesEmbedded > 0) add("${report.imagesEmbedded} image(s)")
                    }
                }
                StitchCompletionCard(
                    title = "Word Document Ready!",
                    metadata = detailParts.joinToString(" • "),
                    saveLabel = "Save Word (.docx)",
                    onSaveClick = { docxSaver.launch("$baseName.docx") },
                    onShareClick = {
                        shareScratchArtifact(
                            context,
                            tempDocxFile,
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                            "Share Word document"
                        )
                    },
                    resetLabel = "Convert Another",
                    onResetClick = { resetState() },
                    savedNotice = savedNotice
                )

                if (report != null && report.warnings.isNotEmpty()) {
                    Column(modifier = Modifier.testTag("pdf_to_word_warnings_callout")) {
                        StitchInfoCallout(
                            text = report.warnings.joinToString("\n")
                        )
                    }
                }
            }

            5 -> {
                StitchErrorCard(
                    message = errorMessage.ifEmpty { "Failed to convert PDF to Word." },
                    retryLabel = "Try Again",
                    onRetry = { stage = if (selectedPdfUri != null) 2 else 1 }
                )
            }
        }
    }
}
