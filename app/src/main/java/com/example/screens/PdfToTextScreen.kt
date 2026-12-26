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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

@Composable
fun PdfToTextScreen(
    onBack: () -> Unit,
    initialUri: Uri? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val colors = FlippTheme.colors

    // 1: Idle, 2: Ready, 3: Processing, 4: Completed, 5: Error
    var stage by rememberSaveable { mutableIntStateOf(if (initialUri != null) 2 else 1) }
    var selectedPdfUri by rememberSaveable { mutableStateOf(initialUri) }
    var fileName by rememberSaveable { mutableStateOf("") }
    var fileSizeStr by rememberSaveable { mutableStateOf<String?>(null) }
    var totalPages by rememberSaveable { mutableIntStateOf(1) }

    var extractedText by rememberToolTextState("pdf_text", "extracted")
    val progressController = rememberToolProgressController()
    var errorMessage by rememberSaveable { mutableStateOf("") }
    var savedNotice by rememberSaveable { mutableStateOf<String?>(null) }
    var activeRunToken by remember { mutableIntStateOf(0) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    androidx.compose.runtime.LaunchedEffect(initialUri) {
        if (initialUri != null && fileName.isEmpty()) {
            val (resolvedName, resolvedSize, resolvedPages) = withContext(Dispatchers.IO) {
                val name = FileUtils.getFileName(context, initialUri)
                val size = FileUtils.getFileSizeString(context, initialUri)
                val pages = try {
                    PdfUtils.getPdfPageCount(context, initialUri).coerceAtLeast(1)
                } catch (_: Exception) {
                    1
                }
                Triple(name, size, pages)
            }
            fileName = resolvedName
            fileSizeStr = resolvedSize
            totalPages = resolvedPages
        }
    }

    fun resetState() {
        activeRunToken += 1
        activeJob?.cancel()
        activeJob = null
        selectedPdfUri = null
        fileName = ""
        fileSizeStr = null
        totalPages = 1
        extractedText = ""
        progressController.reset()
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
                selectedPdfUri = uri
                extractedText = ""
                savedNotice = null

                activeJob = coroutineScope.launch(Dispatchers.IO) {
                    try {
                        val name = FileUtils.getFileName(context, uri)
                        val size = FileUtils.getFileSizeString(context, uri)
                        val pages = try {
                            PdfUtils.getPdfPageCount(context, uri).coerceAtLeast(1)
                        } catch (_: Exception) {
                            1
                        }
                        withContext(Dispatchers.Main) {
                            if (pickToken == activeRunToken) {
                                fileName = name
                                fileSizeStr = size
                                totalPages = pages
                                stage = 2
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLogger.w("PdfToTextScreen", "Error reading selected PDF", e)
                    }
                }
            }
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
                        withContext(Dispatchers.Main) {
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
        val uri = selectedPdfUri ?: return
        val runToken = ++activeRunToken
        activeJob?.cancel()
        stage = 3
        progressController.begin(
            initialFraction = 0.06f,
            label = "Extracting text from PDF...",
            detail = "Opening PDF..."
        )
        savedNotice = null
        val reportRange = progressController.createRangeThrottledDispatcher(
            scope = coroutineScope,
            startFraction = 0.08f,
            endFraction = 0.96f,
            detailFormatter = { current, total -> "Reading page $current of $total..." },
            isStillActive = { runToken == activeRunToken && stage == 3 }
        )

        activeJob = coroutineScope.launch(Dispatchers.IO) {
            try {
                val text = PdfUtils.extractTextFromPdf(context, uri, onProgress = reportRange)
                withContext(Dispatchers.Main) {
                    if (runToken != activeRunToken) return@withContext
                    extractedText = text
                    progressController.finishCleanly(
                        finalLabel = "Complete!",
                        finalDetail = "Processed $totalPages page(s)"
                    )
                    if (runToken != activeRunToken) return@withContext
                    stage = 4
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("PdfToTextScreen", "Text extraction failed", e)
                withContext(Dispatchers.Main) {
                    if (runToken != activeRunToken) return@withContext
                    errorMessage = "Failed to extract text. Is this a valid, unencrypted PDF?"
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
                    text = "Extract Text",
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
                    subtitle = "Extract selectable text from any unencrypted PDF directly on your device.",
                    primaryButtonText = "Choose PDF",
                    primaryButtonIcon = CandyIcons.TextSnippet,
                    onPrimaryClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                    showDashedDropZone = true,
                    dropZoneTitle = "Tap to choose a PDF",
                    dropZoneSubtitle = "100% offline • Copy or save as .txt",
                    featureRows = listOf(
                        ToolFeatureHighlight(
                            icon = CandyIcons.TextSnippet,
                            badgeColor = colors.candyLavender,
                            title = "Fast local text extraction",
                            description = "Reads embedded PDF text streams right on your phone."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.ContentCopy,
                            badgeColor = colors.candyYellow,
                            title = "Copy or edit in place",
                            description = "Review and tweak extracted text before exporting."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.Download,
                            badgeColor = colors.candyMint,
                            title = "Save clean .txt files",
                            description = "Export plain UTF-8 text via Android Files."
                        )
                    )
                )
            }

            2 -> {
                val meta = listOfNotNull("$totalPages pages", fileSizeStr).joinToString(" • ")
                StitchSelectedDocumentCard(
                    fileName = fileName.ifEmpty { "document.pdf" },
                    metadata = meta,
                    badgeIcon = CandyIcons.TextSnippet,
                    badgeColor = colors.candyLavender,
                    onChangeClick = { pdfPicker.launch(arrayOf("application/pdf")) }
                )

                StitchInfoCallout(
                    text = "Extracts embedded text streams offline. Image-only scanned PDFs require OCR and will return empty text."
                )
            }

            3 -> {
                StitchInlineProgressCard(
                    label = progressController.statusLabel.ifEmpty { "Extracting text from PDF..." },
                    progress = progressController.progress,
                    detail = progressController.detail.ifEmpty { "Parsing local text streams with zero cloud transfer" }
                )
            }

            4 -> {
                val baseName = fileName.substringBeforeLast(".").ifBlank { "extracted_text" }
                if (extractedText.isBlank()) {
                    StitchInfoCallout(
                        text = "No selectable text was found in this PDF. It is likely a scanned or image-only document (offline OCR is not included).",
                        containerColor = colors.warningSurface
                    )
                    CandyPillButton(
                        text = "Try Another PDF",
                        onClick = { resetState() },
                        containerColor = colors.candyYellow,
                        contentColor = InkColor,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    StitchCompletionCard(
                        title = "Text Extracted!",
                        metadata = "${extractedText.length} characters • $totalPages page(s)",
                        saveLabel = "Save as .TXT",
                        onSaveClick = { txtSaver.launch("$baseName.txt") },
                        resetLabel = "Extract Another",
                        onResetClick = { resetState() },
                        savedNotice = savedNotice
                    )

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
                            contentColor = InkColor,
                            modifier = Modifier.weight(1f),
                            testTag = "copy_extracted_text_button"
                        )
                    }

                    StitchConfigCard {
                        OutlinedTextField(
                            value = extractedText,
                            onValueChange = { extractedText = it },
                            textStyle = FlippTheme.typography.bodyMd.copy(color = InkColor),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent,
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent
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
                    message = errorMessage.ifEmpty { "Failed to extract text from the selected PDF." },
                    retryLabel = "Select Another PDF",
                    onRetry = { resetState() }
                )
            }
        }
    }
}
