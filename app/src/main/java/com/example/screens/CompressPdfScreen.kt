package com.example

import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
fun CompressPdfScreen(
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
    var originalSizeBytes by rememberSaveable { mutableLongStateOf(0L) }
    var compressedSizeBytes by rememberSaveable { mutableLongStateOf(0L) }
    var totalPages by rememberSaveable { mutableIntStateOf(1) }
    val thumbnails = remember { mutableStateListOf<Bitmap>() }

    var progressVal by remember { mutableFloatStateOf(0f) }
    var errorMessage by rememberSaveable { mutableStateOf("") }
    var savedNotice by rememberSaveable { mutableStateOf<String?>(null) }
    var activeRunToken by remember { mutableIntStateOf(0) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    val tempCompressedFileState = rememberToolScratchArtifactState("compress_pdf")
    var tempCompressedFile by tempCompressedFileState

    LaunchedEffect(initialUri) {
        if (initialUri != null && pdfFileName.isEmpty()) {
            val (resolvedName, sizeBytes, count) = withContext(Dispatchers.IO) {
                val name = FileUtils.getFileName(context, initialUri)
                val sz = try {
                    context.contentResolver.openAssetFileDescriptor(initialUri, "r")?.use { it.length.coerceAtLeast(0L) } ?: 0L
                } catch (_: Exception) {
                    0L
                }
                val pages = try {
                    PdfUtils.getPdfPageCount(context, initialUri).coerceAtLeast(1)
                } catch (_: Exception) {
                    1
                }
                Triple(name, sz, pages)
            }
            pdfFileName = resolvedName
            originalSizeBytes = sizeBytes
            totalPages = count
        }
    }

    LaunchedEffect(stage, selectedPdfUri) {
        val uri = selectedPdfUri
        if (stage == 2 && uri != null && thumbnails.isEmpty()) {
            try {
                val thumbs = withContext(Dispatchers.IO) {
                    loadPdfThumbnails(context, uri, maxPages = 4)
                }
                thumbnails.forEach { if (!it.isRecycled) it.recycle() }
                thumbnails.clear()
                thumbnails.addAll(thumbs)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            thumbnails.forEach { if (!it.isRecycled) it.recycle() }
            thumbnails.clear()
        }
    }

    LaunchedEffect(stage, tempCompressedFile) {
        if (stage == 4 && !tempCompressedFileState.isAvailable) {
            stage = if (selectedPdfUri != null) 2 else 1
        }
    }

    fun resetState() {
        activeRunToken += 1
        activeJob?.cancel()
        activeJob = null
        thumbnails.forEach { if (!it.isRecycled) it.recycle() }
        thumbnails.clear()
        tempCompressedFileState.clear()
        selectedPdfUri = null
        pdfFileName = ""
        originalSizeBytes = 0L
        compressedSizeBytes = 0L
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
                val pickToken = ++activeRunToken
                activeJob?.cancel()
                selectedPdfUri = uri
                savedNotice = null
                tempCompressedFileState.clear()
                activeJob = coroutineScope.launch(Dispatchers.IO) {
                    var resolvedName = FileUtils.getFileName(context, uri)
                    var resolvedSize = 0L
                    try {
                        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) {
                                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                                if (nameIdx != -1) resolvedName = cursor.getString(nameIdx) ?: resolvedName
                                if (sizeIdx != -1) resolvedSize = cursor.getLong(sizeIdx)
                            }
                        }
                    } catch (_: Exception) {
                    }

                    try {
                        val count = PdfUtils.getPdfPageCount(context, uri)
                        val thumbs = loadPdfThumbnails(context, uri, maxPages = 4)
                        withContext(Dispatchers.Main) {
                            if (pickToken != activeRunToken) {
                                thumbs.forEach { if (!it.isRecycled) it.recycle() }
                                return@withContext
                            }
                            thumbnails.forEach { if (!it.isRecycled) it.recycle() }
                            thumbnails.clear()
                            thumbnails.addAll(thumbs)
                            pdfFileName = resolvedName
                            originalSizeBytes = resolvedSize
                            totalPages = count
                            stage = 2
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLogger.e("CompressPdfScreen", "Error opening PDF", e)
                        val isPasswordProtected = generateSequence<Throwable>(e) { it.cause }
                            .any { it is BadPasswordException || it is SecurityException }
                        withContext(Dispatchers.Main) {
                            if (pickToken != activeRunToken) return@withContext
                            errorMessage = if (isPasswordProtected) {
                                "This PDF is password-protected. Unlock it first before compressing."
                            } else {
                                "Could not open PDF: ${e.message ?: "Invalid or protected document"}"
                            }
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
                onSuccess = { savedNotice = "Saved via Android Files. You can save again or share." },
                onMissingArtifact = { stage = if (selectedPdfUri != null) 2 else 1 }
            )
        }
    )

    fun startCompression() {
        if (stage == 3) return
        val uri = selectedPdfUri ?: return
        val runToken = ++activeRunToken
        activeJob?.cancel()
        stage = 3
        progressVal = 0.35f
        savedNotice = null

        activeJob = coroutineScope.launch(Dispatchers.IO) {
            try {
                val artifact = ScratchFileManager.createArtifact(context.cacheDir, "compressed_document_", ".pdf") { fos ->
                    PdfUtils.compressPdf(
                        context = context,
                        pdfUri = uri,
                        outputStream = fos
                    )
                }
                if (runToken != activeRunToken) {
                    artifact.close()
                    return@launch
                }
                val newSize = artifact.length()
                tempCompressedFileState.publish(artifact)
                withContext(Dispatchers.Main) {
                    if (runToken != activeRunToken) return@withContext
                    compressedSizeBytes = newSize
                    progressVal = 1f
                    stage = 4
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("CompressPdfScreen", "Compression failed", e)
                val isPasswordProtected = generateSequence<Throwable>(e) { it.cause }
                    .any { it is BadPasswordException || it is SecurityException }
                withContext(Dispatchers.Main) {
                    if (runToken != activeRunToken) return@withContext
                    tempCompressedFileState.clear()
                    errorMessage = if (isPasswordProtected) {
                        "This PDF is password-protected. Unlock it first before compressing."
                    } else {
                        "Compression failed: ${e.message ?: "Unable to optimize PDF"}"
                    }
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
                    subtitle = "Optimize PDF object streams right on your device without losing visual clarity.",
                    primaryButtonText = "Choose PDF",
                    primaryButtonIcon = CandyIcons.Compress,
                    onPrimaryClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                    showDashedDropZone = true,
                    dropZoneTitle = "Tap to choose a PDF",
                    dropZoneSubtitle = "100% offline • Lossless stream compression",
                    featureRows = listOf(
                        ToolFeatureHighlight(
                            icon = CandyIcons.Compress,
                            badgeColor = colors.candyYellow,
                            title = "Lossless stream optimization",
                            description = "Applies full PDF object-stream compression without blurring pages."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.Description,
                            badgeColor = colors.candyMint,
                            title = "Exact size measurements",
                            description = "See actual before and after file sizes once compression completes."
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
                            text = "Lossless On-Device Optimization",
                            style = FlippTheme.typography.titleLg,
                            color = InkColor
                        )
                        Text(
                            text = "Re-packs internal PDF streams at maximum lossless deflate compression. Actual size reduction depends on how much uncompressed data the source PDF contains.",
                            style = FlippTheme.typography.bodyMd,
                            color = colors.onSurfaceVariant
                        )
                    }
                }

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
                    label = "Optimizing PDF streams...",
                    progress = progressVal,
                    detail = "Applying lossless full stream compression on device"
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
                    resetLabel = "Compress Another",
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
                                    .border(FlippBorders.Ui, InkColor, CircleShape)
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
                                Text(formatByteSize(originalSizeBytes), style = FlippTheme.typography.monoSm, color = InkColor)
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
                                        "Already tightly compressed"
                                    },
                                    style = FlippTheme.typography.labelMd,
                                    color = if (measuredSavingsPercent > 0) colors.success else colors.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (originalSizeBytes > 0L && measuredSavingsPercent == 0) {
                    StitchInfoCallout(
                        text = "This PDF's streams were already compressed, so lossless optimization produced minimal size change."
                    )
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
