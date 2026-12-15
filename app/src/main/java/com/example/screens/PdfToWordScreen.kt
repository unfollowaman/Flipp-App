package com.example

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.ui.components.CandyIcons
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
import com.example.ui.components.formatByteSize
import com.example.ui.components.shareScratchArtifact
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import kotlinx.coroutines.Dispatchers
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

    // 1: Idle, 2: Ready, 3: Processing, 4: Completed, 5: Error
    var stage by rememberSaveable { mutableIntStateOf(if (initialUri != null) 2 else 1) }
    var selectedPdfUri by rememberSaveable { mutableStateOf(initialUri) }
    var pdfFileName by rememberSaveable { mutableStateOf("") }
    var pdfFileSize by rememberSaveable { mutableStateOf("") }
    var totalPages by rememberSaveable { mutableIntStateOf(1) }
    val thumbnails = remember { mutableStateListOf<Bitmap>() }

    var progressVal by remember { mutableFloatStateOf(0f) }
    var errorMessage by remember { mutableStateOf("") }
    var savedNotice by remember { mutableStateOf<String?>(null) }

    val tempDocxFileState = rememberScratchArtifactState()
    var tempDocxFile by tempDocxFileState

    LaunchedEffect(initialUri) {
        if (initialUri != null && pdfFileName.isEmpty()) {
            pdfFileName = FileUtils.getFileName(context, initialUri)
            pdfFileSize = FileUtils.getFileSizeString(context, initialUri) ?: ""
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

    LaunchedEffect(stage, tempDocxFile) {
        if (stage == 4 && !tempDocxFileState.isAvailable) {
            stage = if (selectedPdfUri != null) 2 else 1
        }
    }

    fun resetState() {
        thumbnails.forEach { if (!it.isRecycled) it.recycle() }
        thumbnails.clear()
        tempDocxFile = null
        selectedPdfUri = null
        pdfFileName = ""
        pdfFileSize = ""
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
                pdfFileSize = FileUtils.getFileSizeString(context, uri) ?: ""
                savedNotice = null
                tempDocxFile = null

                coroutineScope.launch(Dispatchers.IO) {
                    try {
                        val count = PdfUtils.getPdfPageCount(context, uri)
                        val thumbs = loadPdfThumbnails(context, uri, maxPages = 4)
                        withContext(Dispatchers.Main) {
                            thumbnails.forEach { if (!it.isRecycled) it.recycle() }
                            thumbnails.clear()
                            thumbnails.addAll(thumbs)
                            totalPages = count
                            stage = 2
                        }
                    } catch (e: Exception) {
                        AppLogger.e("PdfToWordScreen", "Error opening PDF", e)
                        withContext(Dispatchers.Main) {
                            errorMessage = "Could not open PDF: ${e.message ?: "Invalid or protected document"}"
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
            val scratchArtifact = tempDocxFile
            if (uri != null && scratchArtifact != null && tempDocxFileState.isAvailable) {
                coroutineScope.launch(Dispatchers.IO) {
                    try {
                        scratchArtifact.copyTo(context, uri)
                        withContext(Dispatchers.Main) {
                            savedNotice = "DOCX saved via Android Files. You can save again or share."
                            Toast.makeText(context, "Word document saved!", Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: Exception) {
                        AppLogger.e("PdfToWordScreen", "Error saving DOCX", e)
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "Error saving: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
    )

    fun startConversion() {
        val uri = selectedPdfUri ?: return
        stage = 3
        progressVal = 0.35f
        savedNotice = null

        coroutineScope.launch(Dispatchers.IO) {
            try {
                val artifact = ScratchFileManager.createArtifact(context.cacheDir, "converted_document_", ".docx") { fos ->
                    PdfUtils.convertPdfToWordDocx(context, uri, fos)
                }
                tempDocxFileState.publish(artifact)
                withContext(Dispatchers.Main) {
                    progressVal = 1f
                    stage = 4
                }
            } catch (e: Exception) {
                AppLogger.e("PdfToWordScreen", "DOCX conversion failed", e)
                withContext(Dispatchers.Main) {
                    tempDocxFile = null
                    errorMessage = "Conversion failed: ${e.message ?: "Unable to extract text into DOCX"}"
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
                    subtitle = "Extract embedded text from a PDF into an editable Word (.docx) file.",
                    primaryButtonText = "Choose PDF",
                    primaryButtonIcon = CandyIcons.Description,
                    onPrimaryClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                    showDashedDropZone = true,
                    dropZoneTitle = "Tap to choose a PDF",
                    dropZoneSubtitle = "100% offline • Standard .docx output",
                    featureRows = listOf(
                        ToolFeatureHighlight(
                            icon = CandyIcons.Description,
                            badgeColor = colors.candyBlue,
                            title = "Editable .docx paragraphs",
                            description = "Extracts embedded text into OpenXML Word paragraphs."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.TextSnippet,
                            badgeColor = colors.candyYellow,
                            title = "Best for text-based PDFs",
                            description = "Works on selectable text (scanned image-only PDFs are not OCR'd)."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.ShieldCheck,
                            badgeColor = colors.candyMint,
                            title = "100% offline processing",
                            description = "Generates your .docx directly on-device with zero uploads."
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
                            text = "OpenXML Word (.docx) Export",
                            style = FlippTheme.typography.titleLg,
                            color = InkColor
                        )
                        Text(
                            text = "Extracts embedded text paragraphs into a standard .docx file compatible with Microsoft Word, Google Docs, and LibreOffice.",
                            style = FlippTheme.typography.bodyMd,
                            color = colors.onSurfaceVariant
                        )
                    }
                }

                StitchInfoCallout(
                    text = "Offline embedded-text conversion only: tables, images, and scanned-page OCR are not reconstructed."
                )

                if (thumbnails.isNotEmpty()) {
                    Text(
                        text = "Page preview",
                        style = FlippTheme.typography.titleMd,
                        color = InkColor
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                    ) {
                        thumbnails.take(4).forEachIndexed { idx, bmp ->
                            if (!bmp.isRecycled) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Page ${idx + 1} preview",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(92.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .border(FlippBorders.Ui, InkColor, RoundedCornerShape(14.dp))
                                )
                            }
                        }
                    }
                }
            }

            3 -> {
                StitchInlineProgressCard(
                    label = "Building Word (.docx) document...",
                    progress = progressVal,
                    detail = "Extracting embedded text streams locally on device"
                )
            }

            4 -> {
                val baseName = pdfFileName.substringBeforeLast(".").ifBlank { "document" }
                val outSize = tempDocxFile?.length()?.let { formatByteSize(it) } ?: "Ready"
                StitchCompletionCard(
                    title = "Word Document Ready!",
                    metadata = "$totalPages pages • .docx • $outSize",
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
