package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.ocr.OcrConfig
import com.example.ocr.OcrException
import com.example.ocr.OcrProgress
import com.example.ocr.OcrRepository
import com.example.ocr.OcrSourceKind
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
import com.example.ui.components.rememberToolProgressController
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale

private val SUPPORTED_OCR_IMAGE_MIME_TYPES = arrayOf(
    "image/jpeg",
    "image/png",
    "image/webp",
    "image/bmp"
)

private fun isImageSourceUri(context: Context, uri: Uri, resolvedName: String): Boolean {
    val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()?.lowercase(Locale.US)
    if (mime != null && mime.startsWith("image/")) return true
    val lower = resolvedName.lowercase(Locale.US)
    return lower.endsWith(".jpg") ||
        lower.endsWith(".jpeg") ||
        lower.endsWith(".png") ||
        lower.endsWith(".webp") ||
        lower.endsWith(".bmp")
}

@Composable
fun PdfToTextScreen(
    onBack: () -> Unit,
    initialUri: Uri? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val colors = FlippTheme.colors
    val recordSessionFile = LocalRecordSessionFile.current

    val workflow = rememberToolWorkflowHost(
        toolKey = "pdf_text",
        initialStage = if (initialUri != null) 2 else 1
    )
    // 1: Idle, 2: Ready, 3: Processing, 4: Completed, 5: Error
    var stage by workflow.stageState
    var selectedUri by rememberSaveable { mutableStateOf(initialUri) }
    var isImageSource by rememberToolSessionValueState("pdf_text", "isImageSource", false)
    var fileName by rememberToolTextState("pdf_text", "fileName")
    var fileSizeStr by rememberToolSessionValueState<String?>("pdf_text", "fileSizeStr", null)
    var totalPages by rememberToolSessionValueState("pdf_text", "totalPages", 1)

    var extractedText by rememberToolTextState("pdf_text", "extracted")
    var ocrPagesCount by rememberToolSessionValueState("pdf_text", "ocrPagesCount", 0)
    var digitalPagesCount by rememberToolSessionValueState("pdf_text", "digitalPagesCount", 0)
    var averageConfidence by rememberToolSessionValueState<Int?>("pdf_text", "averageConfidence", null)
    var isLowConfidence by rememberToolSessionValueState("pdf_text", "isLowConfidence", false)
    var warningMessage by rememberToolSessionValueState<String?>("pdf_text", "warningMessage", null)

    val progressController = workflow.progressController
    var errorMessage by workflow.errorMessageState
    var savedNotice by workflow.savedNoticeState

    fun inspectPickedUri(uri: Uri, forcedImage: Boolean?) {
        selectedUri = uri
        extractedText = ""
        savedNotice = null
        ocrPagesCount = 0
        digitalPagesCount = 0
        averageConfidence = null
        isLowConfidence = false
        warningMessage = null
        errorMessage = ""

        workflow.launchWork { pickToken ->
            try {
                val (name, size, detectedImage, pages) = workflow.runInterruptibleIo {
                    FileUtils.tryTakePersistableReadPermission(context, uri)
                    val resolvedName = FileUtils.getFileName(context, uri)
                    val resolvedSize = FileUtils.getFileSizeString(context, uri)
                    val isImg = forcedImage ?: isImageSourceUri(context, uri, resolvedName)
                    val pageCount = if (isImg) {
                        1
                    } else {
                        PdfUtils.getPdfPageCount(context, uri).coerceAtLeast(1)
                    }
                    QuadruplePdfTextMeta(resolvedName, resolvedSize, isImg, pageCount)
                }
                withContext(Dispatchers.Main) {
                    if (workflow.isCurrentRun(pickToken)) {
                        fileName = name
                        fileSizeStr = size
                        isImageSource = detectedImage
                        totalPages = pages
                        recordSessionFile(uri, if (detectedImage) null else pages)
                        stage = 2
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.w("PdfToTextScreen", "Error reading selected file", e)
                val friendlyError = PdfErrorMapper.fromThrowable(e).toUserMessage(
                    passwordLockedMessage = "This PDF is password-protected. Unlock it first before extracting text.",
                    corruptedMessage = "This document appears corrupted or incomplete and cannot be opened.",
                    permissionDeniedMessage = "Storage permission to read this file was lost. Please re-select the file.",
                    fallbackMessage = "Could not open this file. Verify it is a valid PDF or image."
                )
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(pickToken)) return@withContext
                    errorMessage = friendlyError
                    stage = 5
                }
            }
        }
    }

    LaunchedEffect(initialUri) {
        if (initialUri != null && fileName.isEmpty()) {
            inspectPickedUri(initialUri, forcedImage = null)
        }
    }

    LaunchedEffect(Unit) {
        workflow.reconcileAfterRestore(hasSelectedInput = selectedUri != null)
    }

    fun resetState() {
        OcrRepository.cancelActive()
        workflow.reset(targetStage = 1)
        selectedUri = null
        isImageSource = false
        fileName = ""
        fileSizeStr = null
        totalPages = 1
        extractedText = ""
        ocrPagesCount = 0
        digitalPagesCount = 0
        averageConfidence = null
        isLowConfidence = false
        warningMessage = null
    }

    fun cancelActiveExtraction() {
        OcrRepository.cancelActive()
        workflow.cancelWorkOnly()
        progressController.reset()
        stage = if (selectedUri != null) 2 else 1
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) inspectPickedUri(uri, forcedImage = false)
        }
    )

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) inspectPickedUri(uri, forcedImage = true)
        }
    )

    val txtSaver = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
        onResult = { uri ->
            if (uri != null) {
                val contentToSave = extractedText
                if (contentToSave.isBlank()) {
                    Toast.makeText(context, "No text to save.", Toast.LENGTH_SHORT).show()
                    return@rememberLauncherForActivityResult
                }
                coroutineScope.launch(Dispatchers.IO) {
                    try {
                        val out = context.contentResolver.openOutputStream(uri)
                            ?: throw IOException("Unable to open the selected destination")
                        out.use { stream ->
                            stream.write(contentToSave.toByteArray(Charsets.UTF_8))
                            stream.flush()
                        }
                        FileUtils.tryTakePersistableReadWritePermission(context, uri)
                        withContext(Dispatchers.Main) {
                            recordSessionFile(uri, null)
                            savedNotice = "Saved .txt via Android Files."
                            Toast.makeText(context, "Text file saved!", Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: Exception) {
                        AppLogger.e("PdfToTextScreen", "Error saving extracted text", e)
                        withContext(Dispatchers.Main) {
                            Toast.makeText(
                                context,
                                "Could not save text file. Check available storage and retry.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            }
        }
    )

    fun startExtraction() {
        if (stage == 3) return
        val uri = selectedUri ?: return
        stage = 3
        savedNotice = null
        progressController.begin(
            initialFraction = 0.05f,
            label = if (isImageSource) "Running offline OCR..." else "Extracting text...",
            detail = if (isImageSource) {
                "Preparing image on device..."
            } else {
                "Checking embedded text and scanned pages..."
            }
        )

        var lastProgressEmitMs = 0L
        workflow.launchWork(
            onCancel = { OcrRepository.cancelActive() }
        ) { runToken ->
            fun handleOcrProgress(progress: OcrProgress) {
                val now = System.currentTimeMillis()
                if (now - lastProgressEmitMs < 80L && progress.fraction < 0.99f) return
                lastProgressEmitMs = now
                val pctFraction = (0.05f + progress.fraction * 0.92f).coerceIn(0.05f, 0.97f)
                val labelText = if (progress.isUsingOcr) {
                    "Running offline OCR (${progress.currentPage}/${progress.totalPages})..."
                } else {
                    "Extracting text (${progress.currentPage}/${progress.totalPages})..."
                }
                workflow.scope.launch(Dispatchers.Main) {
                    if (workflow.isCurrentRun(runToken) && stage == 3) {
                        progressController.advance(
                            fraction = pctFraction,
                            label = labelText,
                            detail = progress.message
                        )
                    }
                }
            }

            try {
                val config = OcrConfig()
                if (isImageSource) {
                    val pageResult = OcrRepository.recognizeImage(
                        context = context,
                        imageUri = uri,
                        config = config,
                        onProgress = ::handleOcrProgress
                    )
                    withContext(Dispatchers.Main) {
                        if (!workflow.isCurrentRun(runToken)) return@withContext
                        extractedText = pageResult.text
                        totalPages = 1
                        digitalPagesCount = 0
                        ocrPagesCount = if (pageResult.sourceKind == OcrSourceKind.IMAGE) 1 else 0
                        averageConfidence = pageResult.confidencePercent
                        isLowConfidence = pageResult.isLowConfidence
                        warningMessage = pageResult.warning
                        progressController.finishCleanly(
                            finalLabel = "Complete!",
                            finalDetail = "Processed image offline"
                        )
                        if (!workflow.isCurrentRun(runToken)) return@withContext
                        stage = 4
                    }
                } else {
                    val docResult = OcrRepository.extractPdfText(
                        context = context,
                        pdfUri = uri,
                        config = config,
                        onProgress = ::handleOcrProgress
                    )
                    withContext(Dispatchers.Main) {
                        if (!workflow.isCurrentRun(runToken)) return@withContext
                        extractedText = docResult.combinedText
                        totalPages = docResult.totalPages.coerceAtLeast(1)
                        digitalPagesCount = docResult.digitalPages
                        ocrPagesCount = docResult.ocrPages
                        averageConfidence = docResult.averageConfidencePercent
                        isLowConfidence = docResult.hasLowConfidencePages
                        warningMessage = docResult.warnings.takeIf { it.isNotEmpty() }?.joinToString("\n")
                        val summaryDetail = buildString {
                            append("Processed ${docResult.totalPages} page(s)")
                            if (docResult.ocrPages > 0) {
                                append(" (${docResult.ocrPages} via offline OCR)")
                            }
                        }
                        progressController.finishCleanly(
                            finalLabel = "Complete!",
                            finalDetail = summaryDetail
                        )
                        if (!workflow.isCurrentRun(runToken)) return@withContext
                        stage = 4
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("PdfToTextScreen", "Text extraction failed", e)
                val friendlyError = when (e) {
                    is OcrException.EncryptedDocumentException ->
                        e.message ?: "This PDF is password-protected. Unlock it first before extracting text."
                    is OcrException.UnsupportedLanguageException ->
                        e.message ?: "The requested OCR language pack is not bundled offline."
                    is OcrException.ModelUnavailableException ->
                        e.message ?: "Offline OCR model is unavailable on this device."
                    is OcrException.UnreadableDocumentException ->
                        e.message ?: "This document or image could not be read cleanly."
                    else -> PdfErrorMapper.fromThrowable(e).toUserMessage(
                        passwordLockedMessage = "This PDF is password-protected. Unlock it first before extracting text.",
                        corruptedMessage = "This document appears corrupted or incomplete and cannot be processed.",
                        permissionDeniedMessage = "Storage permission to read this file was lost. Please re-select the file.",
                        fallbackMessage = "Failed to extract text. Please verify the file is valid and try again."
                    )
                }
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    errorMessage = friendlyError
                    stage = 5
                }
            }
        }
    }

    StitchToolScaffold(
        title = "PDF to Text",
        onBack = onBack,
        onReset = if (stage != 1) ({ resetState() }) else null,
        resetLabel = "Reset PDF to Text",
        bottomBar = if (stage == 2) {
            {
                StitchStickyActionFooter(
                    text = if (isImageSource) "Recognize Text (OCR)" else "Extract Text",
                    icon = CandyIcons.TextSnippet,
                    onClick = { startExtraction() },
                    containerColor = colors.candyYellow,
                    shadowColor = colors.shadow,
                    testTag = "extract_text_action_button"
                )
            }
        } else {
            null
        }
    ) {
        when (stage) {
            1 -> {
                StitchToolEmptyState(
                    heroKind = ToolHeroKind.PDF_TO_TEXT,
                    title = "PDF to Text",
                    subtitle = "Extract digital PDF text or recognize scanned PDFs and photos offline.",
                    primaryButtonText = "Choose PDF",
                    primaryButtonIcon = CandyIcons.TextSnippet,
                    onPrimaryClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                    showDashedDropZone = true,
                    dropZoneTitle = "Tap to choose a PDF",
                    dropZoneSubtitle = "Digital PDFs + scanned PDF OCR • 100% offline",
                    featureRows = listOf(
                        ToolFeatureHighlight(
                            icon = CandyIcons.TextSnippet,
                            badgeColor = colors.candyLavender,
                            title = "Digital text + offline OCR",
                            description = "Reads selectable PDFs fast and runs on-device OCR on scanned pages and photos."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.ContentCopy,
                            badgeColor = colors.candyYellow,
                            title = "Copy or edit in place",
                            description = "Review confidence and tweak recognized text before saving."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.Download,
                            badgeColor = colors.candyMint,
                            title = "Zero cloud, zero telemetry",
                            description = "Tesseract English recognition runs completely offline and exports UTF-8 .txt."
                        )
                    )
                )

                CandyPillButton(
                    text = "Choose Image (JPG / PNG)",
                    leadingIcon = CandyIcons.Image,
                    onClick = { imagePicker.launch(SUPPORTED_OCR_IMAGE_MIME_TYPES) },
                    containerColor = colors.surfaceContainerLowest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "choose_image_ocr_button"
                )
            }

            2 -> {
                val meta = if (isImageSource) {
                    listOfNotNull("Image (Offline OCR)", fileSizeStr).joinToString(" • ")
                } else {
                    listOfNotNull("$totalPages pages", fileSizeStr).joinToString(" • ")
                }
                StitchSelectedDocumentCard(
                    fileName = fileName.ifEmpty { if (isImageSource) "image.jpg" else "document.pdf" },
                    metadata = meta,
                    badgeIcon = if (isImageSource) CandyIcons.Image else CandyIcons.TextSnippet,
                    badgeColor = colors.candyLavender,
                    onChangeClick = {
                        if (isImageSource) {
                            imagePicker.launch(SUPPORTED_OCR_IMAGE_MIME_TYPES)
                        } else {
                            pdfPicker.launch(arrayOf("application/pdf"))
                        }
                    }
                )

                StitchInfoCallout(
                    text = if (isImageSource) {
                        "Recognizes printed text in images 100% offline using bundled English OCR."
                    } else {
                        "Selectable pages extract instantly; scanned image-only pages automatically fall back to offline English OCR."
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                ) {
                    CandyPillButton(
                        text = if (isImageSource) "Switch to PDF" else "Pick Image Instead",
                        leadingIcon = if (isImageSource) CandyIcons.TextSnippet else CandyIcons.Image,
                        onClick = {
                            if (isImageSource) {
                                pdfPicker.launch(arrayOf("application/pdf"))
                            } else {
                                imagePicker.launch(SUPPORTED_OCR_IMAGE_MIME_TYPES)
                            }
                        },
                        containerColor = colors.surfaceContainerLowest,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                        testTag = "switch_ocr_input_type_button"
                    )
                }
            }

            3 -> {
                StitchInlineProgressCard(
                    label = progressController.statusLabel.ifEmpty { "Extracting text..." },
                    progress = progressController.progress,
                    detail = progressController.detail.ifEmpty { "Processing offline on your device" },
                    operationKey = workflow.currentRunToken,
                    cancelTestTag = "ocr_cancel_button",
                    onCancel = { cancelActiveExtraction() }
                )
            }

            4 -> {
                val baseName = fileName.substringBeforeLast(".").ifBlank { "extracted_text" }
                if (extractedText.isBlank()) {
                    StitchInfoCallout(
                        text = warningMessage
                            ?: "No readable text was found in this document or image. The pages may be blank, handwritten, or too blurry for offline OCR.",
                        containerColor = colors.warningSurface,
                        modifier = Modifier.testTag("ocr_empty_text_callout")
                    )
                    CandyPillButton(
                        text = "Try Another File",
                        onClick = { resetState() },
                        containerColor = colors.candyYellow,
                        contentColor = InkColor,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "try_another_ocr_file_button"
                    )
                } else {
                    val completionMeta = buildList {
                        add("${extractedText.length} characters")
                        add(if (isImageSource) "1 image" else "$totalPages page(s)")
                        if (ocrPagesCount > 0) {
                            add("$ocrPagesCount OCR")
                        }
                        if (averageConfidence != null) {
                            add("$averageConfidence% conf")
                        }
                    }.joinToString(" • ")

                    StitchCompletionCard(
                        title = if (ocrPagesCount > 0) "Text Recognized!" else "Text Extracted!",
                        metadata = completionMeta,
                        saveLabel = "Save as .TXT",
                        onSaveClick = { txtSaver.launch("$baseName.txt") },
                        resetLabel = "Extract Another",
                        onResetClick = { resetState() },
                        savedNotice = savedNotice
                    )

                    if (isLowConfidence) {
                        StitchInfoCallout(
                            text = "Some scanned areas had low OCR confidence (${averageConfidence ?: 0}%). Review the extracted text below before saving.",
                            containerColor = colors.warningSurface,
                            modifier = Modifier.testTag("ocr_low_confidence_callout")
                        )
                    }

                    val nonEmptyWarning = warningMessage?.takeIf { it.isNotBlank() && !isLowConfidence }
                    if (nonEmptyWarning != null) {
                        StitchInfoCallout(
                            text = nonEmptyWarning,
                            containerColor = colors.warningSurface,
                            modifier = Modifier.testTag("ocr_warnings_callout")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                    ) {
                        CandyPillButton(
                            text = "Copy Text",
                            leadingIcon = CandyIcons.ContentCopy,
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Extracted Text", extractedText))
                                Toast.makeText(context, "Text copied to clipboard!", Toast.LENGTH_SHORT).show()
                            },
                            containerColor = colors.surfaceContainerLowest,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                            testTag = "copy_extracted_text_button"
                        )
                    }

                    StitchConfigCard {
                        OutlinedTextField(
                            value = extractedText,
                            onValueChange = { extractedText = it },
                            textStyle = FlippTheme.typography.bodyMd.copy(color = MaterialTheme.colorScheme.onSurface),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent,
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                cursorColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(240.dp)
                                .padding(4.dp)
                                .testTag("extracted_text_field")
                                .semantics { contentDescription = "Extracted document text" }
                        )
                    }
                }
            }

            5 -> {
                StitchErrorCard(
                    message = errorMessage.ifEmpty { "Failed to extract text from the selected file." },
                    retryLabel = "Select Another File",
                    onRetry = { resetState() }
                )
            }
        }
    }
}

private data class QuadruplePdfTextMeta(
    val name: String,
    val size: String?,
    val isImage: Boolean,
    val pageCount: Int
)
