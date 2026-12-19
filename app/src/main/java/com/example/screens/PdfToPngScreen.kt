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
import com.example.ui.components.CandyFilterChip
import com.example.ui.components.CandyIcons
import com.example.ui.components.StitchCompletionCard
import com.example.ui.components.StitchConfigCard
import com.example.ui.components.StitchErrorCard
import com.example.ui.components.StitchInlineProgressCard
import com.example.ui.components.StitchOptionCard
import com.example.ui.components.StitchSelectedDocumentCard
import com.example.ui.components.StitchStickyActionFooter
import com.example.ui.components.StitchToolEmptyState
import com.example.ui.components.StitchToolScaffold
import com.example.ui.components.ToolFeatureHighlight
import com.example.ui.components.ToolHeroKind
import com.example.ui.components.formatByteSize
import com.example.ui.components.saveScratchArtifactToUri
import com.example.ui.components.shareScratchArtifact
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import com.itextpdf.text.exceptions.BadPasswordException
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

    // 1: Idle, 2: Configured, 3: Processing, 4: Completed, 5: Error
    var stage by rememberSaveable { mutableIntStateOf(if (initialUri != null) 2 else 1) }
    var selectedPdfUri by rememberSaveable { mutableStateOf(initialUri) }
    var fileName by rememberSaveable { mutableStateOf("") }
    var fileSizeStr by rememberSaveable { mutableStateOf<String?>(null) }
    var totalPages by rememberSaveable { mutableIntStateOf(0) }

    var formatOption by rememberSaveable { mutableStateOf("PNG") } // "PNG" or "JPG"
    var scaleOption by rememberSaveable { mutableIntStateOf(2) } // 1, 2, 3

    var progressVal by remember { mutableFloatStateOf(0f) }
    var progressLabel by remember { mutableStateOf("") }
    var errorMessage by rememberSaveable { mutableStateOf("") }
    var savedNotice by rememberSaveable { mutableStateOf<String?>(null) }
    var activeRunToken by remember { mutableIntStateOf(0) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    val pdfThumbnails = remember { mutableStateListOf<Bitmap>() }
    val tempZipFileState = rememberToolScratchArtifactState("pdf_png")
    var tempZipFile by tempZipFileState

    LaunchedEffect(initialUri) {
        if (initialUri != null && fileName.isEmpty()) {
            val (resolvedName, resolvedSize, pages) = withContext(Dispatchers.IO) {
                val name = FileUtils.getFileName(context, initialUri)
                val size = FileUtils.getFileSizeString(context, initialUri)
                val count = try {
                    PdfUtils.getPdfPageCount(context, initialUri).coerceAtLeast(1)
                } catch (_: Exception) {
                    1
                }
                Triple(name, size, count)
            }
            fileName = resolvedName
            fileSizeStr = resolvedSize
            totalPages = pages
        }
    }

    LaunchedEffect(stage, selectedPdfUri) {
        val uri = selectedPdfUri
        if (stage == 2 && uri != null && pdfThumbnails.isEmpty()) {
            try {
                val thumbs = withContext(Dispatchers.IO) {
                    loadPdfThumbnails(context, uri, maxPages = 4)
                }
                pdfThumbnails.forEach { if (!it.isRecycled) it.recycle() }
                pdfThumbnails.clear()
                pdfThumbnails.addAll(thumbs)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            pdfThumbnails.forEach { if (!it.isRecycled) it.recycle() }
            pdfThumbnails.clear()
        }
    }

    LaunchedEffect(stage, tempZipFile) {
        if (stage == 4 && !tempZipFileState.isAvailable) {
            stage = if (selectedPdfUri != null) 2 else 1
        }
    }

    fun resetState() {
        activeRunToken += 1
        activeJob?.cancel()
        activeJob = null
        pdfThumbnails.forEach { if (!it.isRecycled) it.recycle() }
        pdfThumbnails.clear()
        tempZipFileState.clear()
        selectedPdfUri = null
        fileName = ""
        fileSizeStr = null
        totalPages = 0
        progressVal = 0f
        progressLabel = ""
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
                savedNotice = null
                tempZipFileState.clear()

                activeJob = coroutineScope.launch(Dispatchers.IO) {
                    try {
                        val resolvedName = FileUtils.getFileName(context, uri)
                        val resolvedSize = FileUtils.getFileSizeString(context, uri)
                        val count = PdfUtils.getPdfPageCount(context, uri)
                        val thumbs = loadPdfThumbnails(context, uri, maxPages = 4)
                        withContext(Dispatchers.Main) {
                            if (pickToken != activeRunToken) {
                                thumbs.forEach { if (!it.isRecycled) it.recycle() }
                                return@withContext
                            }
                            pdfThumbnails.forEach { if (!it.isRecycled) it.recycle() }
                            pdfThumbnails.clear()
                            pdfThumbnails.addAll(thumbs)
                            fileName = resolvedName
                            fileSizeStr = resolvedSize
                            totalPages = count
                            stage = 2
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLogger.e("PdfToPngScreen", "Failed to open PDF", e)
                        withContext(Dispatchers.Main) {
                            if (pickToken != activeRunToken) return@withContext
                            errorMessage = "Failed to load PDF. Is it a valid, unencrypted document?"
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
                onSuccess = { savedNotice = "ZIP saved via Android Files. You can save again or share." },
                onMissingArtifact = { stage = if (selectedPdfUri != null) 2 else 1 }
            )
        }
    )

    fun startConversion() {
        if (stage == 3) return
        val uri = selectedPdfUri ?: return
        val runToken = ++activeRunToken
        activeJob?.cancel()
        stage = 3
        progressVal = 0.1f
        progressLabel = "Rendering pages..."
        savedNotice = null

        activeJob = coroutineScope.launch(Dispatchers.IO) {
            var result: ConversionResult? = null
            try {
                result = PdfUtils.convertPdfToImages(
                    context = context,
                    pdfUri = uri,
                    format = formatOption,
                    scale = scaleOption
                ) { current, total ->
                    val ratio = if (total > 0) current.toFloat() / total else 0.5f
                    coroutineScope.launch(Dispatchers.Main) {
                        if (runToken == activeRunToken && stage == 3) {
                            progressVal = ratio
                            progressLabel = "Rendering page $current of $total ($formatOption)..."
                        }
                    }
                }
                if (runToken != activeRunToken) {
                    result.close()
                    return@launch
                }
                tempZipFileState.publish(result.zipFile)
                withContext(Dispatchers.Main) {
                    if (runToken != activeRunToken) return@withContext
                    progressVal = 1f
                    stage = 4
                }
            } catch (e: CancellationException) {
                result?.close()
                throw e
            } catch (e: Exception) {
                AppLogger.e("PdfToPngScreen", "PDF to Images conversion failed", e)
                val isPasswordProtected = generateSequence<Throwable>(e) { it.cause }
                    .any { it is BadPasswordException || it is SecurityException } ||
                    e.message?.contains("password", ignoreCase = true) == true
                withContext(Dispatchers.Main) {
                    if (runToken != activeRunToken) return@withContext
                    tempZipFileState.clear()
                    errorMessage = if (isPasswordProtected) {
                        "This PDF is password-protected. Unlock it first before converting."
                    } else {
                        "Conversion failed: ${e.message ?: "Invalid PDF file"}"
                    }
                    stage = 5
                }
            } finally {
                // Release per-page scratch files immediately since we export the bundled ZIP
                result?.pages?.forEach { page ->
                    page.file.close()
                    page.bitmap?.let { if (!it.isRecycled) it.recycle() }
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
                    showDashedDropZone = true,
                    dropZoneTitle = "Tap to choose a PDF",
                    dropZoneSubtitle = "100% offline • Export all pages as ZIP",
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
                    color = InkColor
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
                            color = InkColor
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                        ) {
                            listOf(1 to "1× Standard", 2 to "2× Sharp", 3 to "3× Ultra").forEach { (scale, label) ->
                                CandyFilterChip(
                                    label = label,
                                    selected = scaleOption == scale,
                                    onClick = { scaleOption = scale },
                                    modifier = Modifier.weight(1f),
                                    testTag = "scale_option_${scale}x"
                                )
                            }
                        }
                    }
                }

                if (pdfThumbnails.isNotEmpty()) {
                    Text(
                        text = "Page preview",
                        style = FlippTheme.typography.titleMd,
                        color = InkColor
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                    ) {
                        pdfThumbnails.take(4).forEachIndexed { idx, bmp ->
                            if (!bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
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
                    label = progressLabel.ifEmpty { "Rendering pages to $formatOption..." },
                    progress = progressVal,
                    detail = "Rendering at ${scaleOption}× scale locally on your device"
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
                    resetLabel = "Convert Another",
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
