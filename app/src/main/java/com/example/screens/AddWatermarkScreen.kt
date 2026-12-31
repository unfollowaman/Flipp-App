package com.example

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyPillButton
import com.example.ui.components.CandyShadowSurface
import com.example.ui.components.StitchCompletionCard
import com.example.ui.components.StitchConfigCard
import com.example.ui.components.StitchErrorCard
import com.example.ui.components.StitchInlineProgressCard
import com.example.ui.components.StitchSelectedDocumentCard
import com.example.ui.components.StitchStickyActionFooter
import com.example.ui.components.StitchToolEmptyState
import com.example.ui.components.StitchToolScaffold
import com.example.ui.components.ToolFeatureHighlight
import com.example.ui.components.ToolHeroKind
import com.example.ui.components.WatermarkLivePreviewCard
import com.example.ui.components.formatByteSize
import com.example.ui.components.rememberToolProgressController
import com.example.ui.components.saveScratchArtifactToUri
import com.example.ui.components.shareScratchArtifact
import com.example.ui.theme.CandyCoral
import com.example.ui.theme.CandyLavender
import com.example.ui.theme.CandyMint
import com.example.ui.theme.CandyPink
import com.example.ui.theme.CandyYellow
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

private enum class PdfWatermarkPlacement(val label: String, val rotation: Float, val tiled: Boolean) {
    DIAGONAL("Diagonal", 45f, false),
    CENTER("Center", 0f, false),
    TILED("Tiled", 35f, true)
}

@Composable
fun AddWatermarkScreen(
    onBack: () -> Unit,
    initialUri: Uri? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val colors = FlippTheme.colors
    val recordSessionFile = LocalRecordSessionFile.current

    val workflow = rememberToolWorkflowHost(
        toolKey = "add_watermark",
        initialStage = if (initialUri != null) 2 else 1
    )
    // 1: Idle, 2: File Selected & Settings, 3: Processing, 4: Completed, 5: Error
    var stage by workflow.stageState
    var selectedFileUriString by rememberSaveable { mutableStateOf(initialUri?.toString()) }
    val selectedFileUri = remember(selectedFileUriString) { selectedFileUriString?.let(Uri::parse) }
    var isPdfTarget by rememberToolSessionValueState("add_watermark", "isPdfTarget", true)
    var fileName by rememberToolTextState("add_watermark", "fileName", "")
    var fileSizeStr by rememberToolSessionValueState<String?>("add_watermark", "fileSizeStr", null)
    var totalPages by rememberToolSessionValueState("add_watermark", "totalPages", 1)
    var previewPageIndex by rememberSaveable { mutableIntStateOf(0) }
    var savedNotice by workflow.savedNoticeState

    // Shared & PDF watermark settings
    var watermarkText by rememberSaveable { mutableStateOf("CONFIDENTIAL") }
    var pdfPlacementName by rememberSaveable { mutableStateOf(PdfWatermarkPlacement.DIAGONAL.name) }
    val pdfPlacement = remember(pdfPlacementName) {
        PdfWatermarkPlacement.entries.firstOrNull { it.name == pdfPlacementName } ?: PdfWatermarkPlacement.DIAGONAL
    }
    var opacity by rememberSaveable { mutableFloatStateOf(0.35f) }
    var fontSize by rememberSaveable { mutableFloatStateOf(48f) }

    // Image-only watermark settings (preserved per D7 Option A + Correction #3)
    var imageWatermarkType by rememberSaveable { mutableStateOf("text") }
    var watermarkImageUriString by rememberSaveable { mutableStateOf<String?>(null) }
    val watermarkImageUri = remember(watermarkImageUriString) { watermarkImageUriString?.let(Uri::parse) }
    var textColorHex by rememberSaveable { mutableStateOf("#000000") }
    var imageRotation by rememberSaveable { mutableFloatStateOf(0f) }
    var imagePosition by rememberSaveable { mutableStateOf("center") }

    val progressController = workflow.progressController
    var errorMessage by workflow.errorMessageState
    val tempResultFileState = rememberToolScratchArtifactState("add_watermark")
    var tempResultFile by tempResultFileState

    LaunchedEffect(initialUri) {
        if (initialUri != null && fileName.isEmpty()) {
            try {
                val (detectedPdf, resolvedName, resolvedSize, pages) = withContext(Dispatchers.IO) {
                    FileUtils.tryTakePersistableReadPermission(context, initialUri)
                    val name = FileUtils.getFileName(context, initialUri)
                    val mimeType = context.contentResolver.getType(initialUri)
                    val pdf = mimeType?.contains("pdf", ignoreCase = true) == true ||
                        name.endsWith(".pdf", ignoreCase = true)
                    val size = FileUtils.getFileSizeString(context, initialUri)
                    val count = if (pdf) PdfUtils.getPdfPageCount(context, initialUri).coerceAtLeast(1) else 1
                    listOf(pdf, name, size, count)
                }
                val isPdf = detectedPdf as Boolean
                val pageCount = pages as Int
                isPdfTarget = isPdf
                fileName = resolvedName as String
                fileSizeStr = resolvedSize as String?
                totalPages = pageCount
                recordSessionFile(initialUri, if (isPdf) pageCount else null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("AddWatermarkScreen", "Failed reading initial file", e)
                errorMessage = PdfErrorMapper.fromThrowable(e).toUserMessage(
                    passwordLockedMessage = "This PDF is password-protected. Unlock it first before adding a watermark.",
                    fallbackMessage = "Could not open this file. Check that it is valid and unlocked."
                )
                stage = 5
            }
        }
    }

    // Recover gracefully if configuration change disposed in-memory scratch file
    LaunchedEffect(stage, tempResultFile) {
        workflow.reconcileAfterRestore(hasSelectedInput = selectedFileUri != null)
        if (stage == 4 && !tempResultFileState.isAvailable) {
            stage = if (selectedFileUri != null) 2 else 1
        }
    }

    fun resetAll() {
        workflow.reset(targetStage = 1)
        selectedFileUriString = null
        fileName = ""
        fileSizeStr = null
        totalPages = 1
        previewPageIndex = 0
        watermarkImageUriString = null
        tempResultFileState.clear()
    }

    val targetFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                tempResultFileState.clear()
                savedNotice = null
                selectedFileUriString = uri.toString()

                workflow.launchWork { pickToken ->
                    try {
                        val (resolvedName, detectedPdf, resolvedSize, pages) = workflow.runInterruptibleIo {
                            FileUtils.tryTakePersistableReadPermission(context, uri)
                            val name = FileUtils.getFileName(context, uri)
                            val mimeType = context.contentResolver.getType(uri)
                            val pdf = mimeType?.contains("pdf", ignoreCase = true) == true ||
                                name.endsWith(".pdf", ignoreCase = true)
                            val size = FileUtils.getFileSizeString(context, uri)
                            val count = if (pdf) PdfUtils.getPdfPageCount(context, uri).coerceAtLeast(1) else 1
                            listOf(name, pdf, size, count)
                        }
                        val isPdf = detectedPdf as Boolean
                        val pageCount = pages as Int
                        withContext(Dispatchers.Main) {
                            if (!workflow.isCurrentRun(pickToken)) return@withContext
                            isPdfTarget = isPdf
                            fileName = resolvedName as String
                            fileSizeStr = resolvedSize as String?
                            totalPages = pageCount
                            previewPageIndex = 0
                            recordSessionFile(uri, if (isPdf) pageCount else null)
                            stage = 2
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLogger.w("AddWatermarkScreen", "Failed reading file metadata", e)
                        val mapped = PdfErrorMapper.fromThrowable(e).toUserMessage(
                            passwordLockedMessage = "This PDF is password-protected. Unlock it first before adding a watermark.",
                            fallbackMessage = "Could not open this file. Check that it is valid and unlocked."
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

    val watermarkLogoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                watermarkImageUriString = uri.toString()
                Toast.makeText(context, "Watermark logo selected!", Toast.LENGTH_SHORT).show()
            }
        }
    )

    val pdfSaver = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
        onResult = { uri ->
            saveScratchArtifactToUri(
                context = context,
                scope = coroutineScope,
                artifactState = tempResultFileState,
                destinationUri = uri,
                successToast = "Watermarked PDF saved!",
                failureToastPrefix = "Error saving",
                onSavedUri = { savedUri -> recordSessionFile(savedUri, totalPages) },
                onSuccess = { savedNotice = "Saved via Android Files. You can save another copy or share anytime." },
                onMissingArtifact = { stage = if (selectedFileUri != null) 2 else 1 }
            )
        }
    )

    val imageSaver = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/jpeg"),
        onResult = { uri ->
            saveScratchArtifactToUri(
                context = context,
                scope = coroutineScope,
                artifactState = tempResultFileState,
                destinationUri = uri,
                successToast = "Watermarked image saved!",
                failureToastPrefix = "Error saving",
                onSavedUri = { savedUri -> recordSessionFile(savedUri, null) },
                onSuccess = { savedNotice = "Saved via Android Files. You can save another copy or share anytime." },
                onMissingArtifact = { stage = if (selectedFileUri != null) 2 else 1 }
            )
        }
    )

    fun applyWatermark() {
        if (stage == 3) return
        val uri = selectedFileUri ?: return
        if (isPdfTarget) {
            if (watermarkText.isBlank()) {
                Toast.makeText(context, "Please enter watermark text.", Toast.LENGTH_SHORT).show()
                return
            }
        } else {
            if (imageWatermarkType == "text" && watermarkText.isBlank()) {
                Toast.makeText(context, "Please enter watermark text.", Toast.LENGTH_SHORT).show()
                return
            }
            if (imageWatermarkType == "image" && watermarkImageUri == null) {
                Toast.makeText(context, "Please select a watermark logo first.", Toast.LENGTH_SHORT).show()
                return
            }
        }

        savedNotice = null
        stage = 3
        progressController.begin(
            initialFraction = 0.06f,
            label = "Applying watermark...",
            detail = if (isPdfTarget) "Opening PDF..." else "Loading image..."
        )

        val isPdfSnapshot = isPdfTarget
        val textSnapshot = watermarkText.trim()
        val opacitySnapshot = opacity
        val placementSnapshot = pdfPlacement
        val fontSizeSnapshot = fontSize
        val imageTypeSnapshot = imageWatermarkType
        val logoUriSnapshot = watermarkImageUri
        val imagePosSnapshot = imagePosition
        val imageRotSnapshot = imageRotation
        val colorHexSnapshot = textColorHex

        workflow.launchWork { runToken ->
            val reportProgress = progressController.createThrottledDispatcher(workflow.scope) {
                workflow.isCurrentRun(runToken) && stage == 3
            }
            try {
                val artifact = workflow.runInterruptibleIo {
                    if (isPdfSnapshot) {
                        ScratchFileManager.createArtifact(context.cacheDir, "watermarked_pdf_", ".pdf") { fos ->
                            PdfUtils.addWatermarkToPdf(
                                context = context,
                                pdfUri = uri,
                                watermarkText = textSnapshot,
                                opacity = opacitySnapshot,
                                rotation = placementSnapshot.rotation,
                                fontSize = fontSizeSnapshot,
                                outputStream = fos,
                                tiled = placementSnapshot.tiled,
                                onProgress = reportProgress
                            )
                        }
                    } else {
                        reportProgress(0.25f, "Decoding image...")
                        val normalizedSize = (fontSizeSnapshot / 48f).coerceIn(0.35f, 2.5f)
                        ScratchFileManager.createArtifact(context.cacheDir, "watermarked_img_", ".jpg") { fos ->
                            reportProgress(0.55f, "Rendering watermark onto image...")
                            ImageUtils.addWatermark(
                                context = context,
                                baseImageUri = uri,
                                watermarkType = imageTypeSnapshot,
                                watermarkText = textSnapshot,
                                watermarkImageUri = logoUriSnapshot,
                                position = imagePosSnapshot,
                                opacity = opacitySnapshot,
                                rotation = imageRotSnapshot,
                                size = normalizedSize,
                                colorStr = colorHexSnapshot,
                                outputStream = fos,
                                outputFormat = Bitmap.CompressFormat.JPEG
                            )
                            reportProgress(0.92f, "Finalizing watermarked image...")
                        }
                    }
                }
                if (!workflow.isCurrentRun(runToken)) {
                    artifact.close()
                    return@launchWork
                }
                tempResultFileState.publish(artifact)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    progressController.finishCleanly(
                        finalLabel = "Complete!",
                        finalDetail = "Saved watermarked output locally"
                    )
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    stage = 4
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("AddWatermarkScreen", "Watermarking failed", e)
                val pdfError = PdfErrorMapper.fromThrowable(e)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    tempResultFileState.clear()
                    errorMessage = pdfError.toUserMessage(
                        passwordLockedMessage = "This PDF is password-protected. Unlock it first before adding a watermark.",
                        fallbackMessage = "Watermarking failed. Check that the file is a valid PDF and try again."
                    )
                    stage = 5
                }
            }
        }
    }

    val suggestedOutputName = remember(fileName, isPdfTarget) {
        val stem = fileName.substringBeforeLast(".").ifBlank { if (isPdfTarget) "document" else "image" }
        if (isPdfTarget) "${stem}_watermarked.pdf" else "${stem}_watermarked.jpg"
    }

    StitchToolScaffold(
        title = "Add Watermark",
        onBack = onBack,
        onReset = if (stage != 1) ::resetAll else null,
        bottomBar = {
            if (stage == 2) {
                StitchStickyActionFooter(
                    text = "Apply Watermark",
                    icon = CandyIcons.Approval,
                    onClick = ::applyWatermark,
                    containerColor = CandyCoral,
                    shadowColor = CandyLavender,
                    testTag = "watermark_apply_button"
                )
            }
        }
    ) {
        when (stage) {
            1 -> {
                StitchToolEmptyState(
                    heroKind = ToolHeroKind.WATERMARK,
                    title = "Add Watermark",
                    subtitle = "Stamp custom text or badges across PDFs and images on your device.",
                    primaryButtonText = "Create Watermark",
                    primaryButtonIcon = CandyIcons.Approval,
                    onPrimaryClick = { targetFilePicker.launch(arrayOf("application/pdf", "image/*")) },
                    primaryButtonTestTag = "watermark_choose_file_button",
                    featureRows = listOf(
                        ToolFeatureHighlight(
                            icon = CandyIcons.RotateRight,
                            badgeColor = CandyPink,
                            title = "Diagonal or tiled",
                            description = "Stamp diagonally, centered, or tiled across pages."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.WaterDrop,
                            badgeColor = CandyYellow,
                            title = "Adjustable opacity",
                            description = "Keep underlying text crisp and readable."
                        )
                    )
                )
            }

            2 -> {
                val metaText = buildString {
                    if (isPdfTarget) {
                        append("$totalPages ${if (totalPages == 1) "page" else "pages"}")
                    } else {
                        append("Image")
                    }
                    if (!fileSizeStr.isNullOrBlank()) {
                        append(" • ")
                        append(fileSizeStr)
                    }
                }

                StitchSelectedDocumentCard(
                    fileName = fileName.ifEmpty { if (isPdfTarget) "document.pdf" else "image.jpg" },
                    metadata = metaText,
                    onChangeClick = { targetFilePicker.launch(arrayOf("application/pdf", "image/*")) },
                    badgeIcon = if (isPdfTarget) CandyIcons.Description else CandyIcons.Image,
                    badgeColor = CandyPink,
                    containerColor = CandyLavender
                )

                WatermarkLivePreviewCard(
                    fileUri = selectedFileUri,
                    isPdfTarget = isPdfTarget,
                    totalPages = totalPages,
                    previewPageIndex = previewPageIndex,
                    onPreviewPageChange = { previewPageIndex = it },
                    watermarkText = watermarkText,
                    pdfPlacementLabel = pdfPlacement.label,
                    pdfRotation = pdfPlacement.rotation,
                    pdfTiled = pdfPlacement.tiled,
                    fontSize = fontSize,
                    opacity = opacity,
                    imageWatermarkType = imageWatermarkType,
                    watermarkImageUri = watermarkImageUri,
                    textColorHex = textColorHex,
                    imageRotation = imageRotation,
                    imagePosition = imagePosition
                )

                StitchConfigCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterLg),
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                    ) {
                        if (!isPdfTarget) {
                            Text(
                                text = "Watermark mode",
                                style = FlippTheme.typography.labelLg,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf("text" to "Text stamp", "image" to "Image logo").forEach { (mode, label) ->
                                    val selected = imageWatermarkType == mode
                                    val colors = FlippTheme.colors
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp)
                                            .clip(CircleShape)
                                            .background(if (selected) colors.candyYellow else colors.surfaceContainerLow)
                                            .border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                            .selectable(
                                                selected = selected,
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = androidx.compose.material3.ripple(
                                                    bounded = true,
                                                    color = if (selected) colors.onCandyYellow else MaterialTheme.colorScheme.onSurface
                                                ),
                                                role = Role.RadioButton,
                                                onClick = { imageWatermarkType = mode }
                                            )
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            style = FlippTheme.typography.labelMd,
                                            color = if (selected) colors.onCandyYellow else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        if (isPdfTarget || imageWatermarkType == "text") {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Watermark text",
                                    style = FlippTheme.typography.labelLg,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                OutlinedTextField(
                                    value = watermarkText,
                                    onValueChange = { watermarkText = it },
                                    placeholder = {
                                        Text(
                                            text = "CONFIDENTIAL",
                                            style = FlippTheme.typography.bodyLg,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("watermark_text_input")
                                        .semantics { contentDescription = "Watermark text content" },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = FlippTheme.colors.surfaceContainerLow,
                                        unfocusedContainerColor = FlippTheme.colors.surfaceContainerLow,
                                        focusedBorderColor = MaterialTheme.colorScheme.outline,
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                        cursorColor = MaterialTheme.colorScheme.primary
                                    )
                                )
                            }
                        }

                        if (isPdfTarget) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PdfWatermarkPlacement.entries.forEach { placement ->
                                    val selected = pdfPlacement == placement
                                    val colors = FlippTheme.colors
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp)
                                            .clip(CircleShape)
                                            .background(if (selected) colors.candyYellow else colors.surfaceContainerLow)
                                            .border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                            .selectable(
                                                selected = selected,
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = androidx.compose.material3.ripple(
                                                    bounded = true,
                                                    color = if (selected) colors.onCandyYellow else MaterialTheme.colorScheme.onSurface
                                                ),
                                                role = Role.RadioButton,
                                                onClick = { pdfPlacementName = placement.name }
                                            )
                                            .testTag("watermark_placement_${placement.name.lowercase()}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = placement.label,
                                            style = FlippTheme.typography.labelMd,
                                            color = if (selected) colors.onCandyYellow else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Text size",
                                    style = FlippTheme.typography.labelMd,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${fontSize.toInt()} pt",
                                    style = FlippTheme.typography.monoSm,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Slider(
                                value = fontSize,
                                onValueChange = { fontSize = it },
                                valueRange = 20f..84f,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics { contentDescription = "Watermark font size" },
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.onSurface,
                                    activeTrackColor = FlippTheme.colors.shadowPink
                                )
                            )
                        } else {
                            if (imageWatermarkType == "text") {
                                Text(
                                    text = "Text color",
                                    style = FlippTheme.typography.labelMd,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    WATERMARK_COLORS_LIST.forEach { (colorHex, colorName) ->
                                        val selected = textColorHex == colorHex
                                        val colors = FlippTheme.colors
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .defaultMinSize(minHeight = 48.dp)
                                                .clip(CircleShape)
                                                .background(if (selected) colors.candyYellow else colors.surfaceContainerLow)
                                                .border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                                .selectable(
                                                    selected = selected,
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = androidx.compose.material3.ripple(
                                                        bounded = true,
                                                        color = if (selected) colors.onCandyYellow else MaterialTheme.colorScheme.onSurface
                                                    ),
                                                    role = Role.RadioButton,
                                                    onClick = { textColorHex = colorHex }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = colorName,
                                                style = FlippTheme.typography.labelSm.copy(
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                                                ),
                                                color = if (selected) colors.onCandyYellow else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Font size", style = FlippTheme.typography.labelMd, color = MaterialTheme.colorScheme.onSurface)
                                    Text("${fontSize.toInt()} pt", style = FlippTheme.typography.monoSm, color = MaterialTheme.colorScheme.onSurface)
                                }
                                Slider(
                                    value = fontSize,
                                    onValueChange = { fontSize = it },
                                    valueRange = 16f..120f,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .semantics { contentDescription = "Watermark font size" },
                                    colors = SliderDefaults.colors(
                                        thumbColor = MaterialTheme.colorScheme.onSurface,
                                        activeTrackColor = FlippTheme.colors.shadowPink
                                    )
                                )
                            } else {
                                CandyPillButton(
                                    text = if (watermarkImageUri != null) "Watermark Logo Selected" else "Choose Watermark Logo",
                                    onClick = { watermarkLogoPicker.launch(arrayOf("image/*")) },
                                    containerColor = if (watermarkImageUri != null) FlippTheme.colors.candyMint else FlippTheme.colors.surfaceContainerLow,
                                    contentColor = if (watermarkImageUri != null) FlippTheme.colors.onCandyMint else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            PositionGridSelector(
                                selectedPosition = imagePosition,
                                onPositionSelected = { imagePosition = it },
                                positions = WATERMARK_POSITIONS_LIST
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Rotation", style = FlippTheme.typography.labelMd, color = MaterialTheme.colorScheme.onSurface)
                                Text("${imageRotation.toInt()}°", style = FlippTheme.typography.monoSm, color = MaterialTheme.colorScheme.onSurface)
                            }
                            Slider(
                                value = imageRotation,
                                onValueChange = { imageRotation = it },
                                valueRange = 0f..360f,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics { contentDescription = "Watermark rotation" },
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.onSurface,
                                    activeTrackColor = FlippTheme.colors.shadowPink
                                )
                            )
                        }
                    }
                }

                // Stitch Mint Opacity card
                CandyShadowSurface(
                    containerColor = colors.candyMint,
                    shadowOffset = FlippShadow.Md,
                    shape = RoundedCornerShape(FlippRadius.Xl),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterLg),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Opacity",
                                style = FlippTheme.typography.titleMd,
                                color = colors.onCandyMint
                            )
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                    .border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "${(opacity * 100).toInt()}%",
                                    style = FlippTheme.typography.monoSm,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Slider(
                            value = opacity,
                            onValueChange = { opacity = it },
                            valueRange = 0.10f..1.0f,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("watermark_opacity_slider")
                                .semantics { contentDescription = "Watermark opacity" },
                            colors = SliderDefaults.colors(
                                thumbColor = colors.onCandyMint,
                                activeTrackColor = colors.onCandyMint,
                                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerLowest
                            )
                        )
                    }
                }
            }

            3 -> {
                StitchInlineProgressCard(
                    label = progressController.statusLabel.ifEmpty { "Applying watermark..." },
                    progress = progressController.progress,
                    detail = progressController.detail.ifEmpty {
                        if (isPdfTarget) {
                            "Stamping watermark across every PDF page locally"
                        } else {
                            "Rendering watermark onto image locally"
                        }
                    },
                    operationKey = workflow.currentRunToken,
                    onCancel = { workflow.cancelProcessing(hasSelectedInput = selectedFileUri != null) }
                )
            }

            4 -> {
                val outSize = tempResultFile?.file?.takeIf { it.exists() }?.length()?.let(::formatByteSize)
                val completeMeta = buildString {
                    append(if (isPdfTarget) "Watermarked PDF" else "Watermarked JPEG")
                    if (!outSize.isNullOrBlank()) {
                        append(" • ")
                        append(outSize)
                    }
                }
                StitchCompletionCard(
                    title = "Watermark Applied!",
                    metadata = completeMeta,
                    saveLabel = if (isPdfTarget) "Save Watermarked PDF" else "Save Watermarked Image",
                    resetLabel = "Watermark Another",
                    onSaveClick = {
                        if (isPdfTarget) {
                            pdfSaver.launch(suggestedOutputName)
                        } else {
                            imageSaver.launch(suggestedOutputName)
                        }
                    },
                    onShareClick = {
                        shareScratchArtifact(
                            context = context,
                            artifact = tempResultFile,
                            mimeType = if (isPdfTarget) "application/pdf" else "image/jpeg",
                            chooserTitle = if (isPdfTarget) "Share Watermarked PDF" else "Share Watermarked Image"
                        )
                    },
                    onResetClick = ::resetAll,
                    savedNotice = savedNotice
                )
            }

            5 -> {
                StitchErrorCard(
                    message = errorMessage.ifEmpty { "Failed to apply watermark to the selected file." },
                    onRetry = { stage = if (selectedFileUri != null) 2 else 1 },
                    retryLabel = "Adjust Settings"
                )
            }
        }
    }
}
