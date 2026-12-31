package com.example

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyPillButton
import com.example.ui.components.CandyShadowSurface
import com.example.ui.components.StitchCompletionCard
import com.example.ui.components.StitchConfigCard
import com.example.ui.components.StitchErrorCard
import com.example.ui.components.StitchInfoCallout
import com.example.ui.components.StitchInlineProgressCard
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
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val IMAGES_TO_PDF_TAG = "ImagesToPdfScreen"

@Composable
fun ImagesToPdfScreen(
    onBack: () -> Unit,
    initialUris: List<Uri> = emptyList()
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val colors = FlippTheme.colors
    val recordSessionFile = LocalRecordSessionFile.current

    val workflow = rememberToolWorkflowHost(
        toolKey = "image_pdf",
        initialStage = if (initialUris.isNotEmpty()) 2 else 1
    )
    // 1: Idle, 2: Files Selected & Settings, 3: Processing, 4: Completed, 5: Error
    var stage by workflow.stageState
    var selectedImageUriStrings by rememberSaveable {
        mutableStateOf(initialUris.map(Uri::toString))
    }
    val selectedImageUris = remember(selectedImageUriStrings) {
        selectedImageUriStrings.map(Uri::parse)
    }

    var pageSizeSelection by rememberSaveable { mutableStateOf("AUTO") }
    val progressController = workflow.progressController
    var errorMessage by workflow.errorMessageState
    var outputSizeBytes by rememberToolSessionValueState("image_pdf", "outputSizeBytes", 0L)
    var savedCount by rememberToolSessionValueState("image_pdf", "savedCount", 0)
    val imageMetaMap = remember { mutableStateMapOf<String, Pair<String, String?>>() }

    val tempPdfFileState = rememberToolScratchArtifactState("image_pdf")
    val tempPdfFile by tempPdfFileState

    LaunchedEffect(initialUris) {
        if (initialUris.isNotEmpty() && selectedImageUriStrings.isEmpty()) {
            selectedImageUriStrings = initialUris.map(Uri::toString)
            stage = 2
        }
    }

    LaunchedEffect(selectedImageUriStrings) {
        val missing = selectedImageUriStrings.filterNot { imageMetaMap.containsKey(it) }
        if (missing.isNotEmpty()) {
            val loaded = withContext(Dispatchers.IO) {
                missing.associateWith { uriStr ->
                    val uri = Uri.parse(uriStr)
                    FileUtils.tryTakePersistableReadPermission(context, uri)
                    FileUtils.getFileName(context, uri) to FileUtils.getFileSizeString(context, uri)
                }
            }
            imageMetaMap.putAll(loaded)
        }
    }

    // Recover cleanly if activity recreated and transient scratch file was cleared
    LaunchedEffect(stage, tempPdfFile) {
        workflow.reconcileAfterRestore(hasSelectedInput = selectedImageUris.isNotEmpty())
        if (stage == 4 && !tempPdfFileState.isAvailable) {
            stage = if (selectedImageUris.isNotEmpty()) 2 else 1
        }
    }

    fun resetTool() {
        workflow.reset(targetStage = 1)
        selectedImageUriStrings = emptyList()
        imageMetaMap.clear()
        pageSizeSelection = "AUTO"
        outputSizeBytes = 0L
        savedCount = 0
        tempPdfFileState.clear()
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                tempPdfFileState.clear()
                savedCount = 0
                selectedImageUriStrings = selectedImageUriStrings + uris.map(Uri::toString)
                stage = 2
            } else if (selectedImageUriStrings.isEmpty()) {
                Toast.makeText(context, "No images selected.", Toast.LENGTH_SHORT).show()
            }
        }
    )

    val pdfSaver = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
        onResult = { uri ->
            saveScratchArtifactToUri(
                context = context,
                scope = coroutineScope,
                artifactState = tempPdfFileState,
                destinationUri = uri,
                successToast = "PDF saved successfully!",
                failureToastPrefix = "Error saving PDF",
                onSavedUri = { savedUri -> recordSessionFile(savedUri, selectedImageUris.size) },
                onSuccess = { savedCount += 1 },
                onMissingArtifact = { stage = if (selectedImageUris.isNotEmpty()) 2 else 1 }
            )
        }
    )

    fun startConversion() {
        if (stage == 3) return
        if (selectedImageUris.isEmpty()) return
        val urisSnapshot = selectedImageUris.toList()
        val sizeSnapshot = pageSizeSelection
        stage = 3
        progressController.begin(
            initialFraction = 0.06f,
            label = "Packing images into PDF...",
            detail = "Preparing ${urisSnapshot.size} image(s)..."
        )
        savedCount = 0
        workflow.launchWork { runToken ->
            val reportRange = progressController.createRangeThrottledDispatcher(
                scope = workflow.scope,
                startFraction = 0.08f,
                endFraction = 0.96f,
                detailFormatter = { current, total -> "Adding image $current of $total..." },
                isStillActive = { workflow.isCurrentRun(runToken) && stage == 3 }
            )
            try {
                val artifact = workflow.runInterruptibleIo {
                    ScratchFileManager.createArtifact(context.cacheDir, "combined_pdf_", ".pdf") { fos ->
                        PdfUtils.combineImagesToPdf(
                            context = context,
                            imageUris = urisSnapshot,
                            pageSizeOption = sizeSnapshot,
                            outputStream = fos,
                            onProgress = reportRange
                        )
                    }
                }
                if (!workflow.isCurrentRun(runToken)) {
                    artifact.close()
                    return@launchWork
                }
                val bytes = artifact.file.length()
                tempPdfFileState.publish(artifact)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    outputSizeBytes = bytes
                    progressController.finishCleanly(
                        finalLabel = "Complete!",
                        finalDetail = "Combined ${urisSnapshot.size} image(s)"
                    )
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    stage = 4
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e(IMAGES_TO_PDF_TAG, "Image to PDF conversion failed", e)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    tempPdfFileState.clear()
                    errorMessage = "Could not combine the selected images. Verify each file is a valid PNG or JPG."
                    stage = 5
                }
            }
        }
    }

    val stickyFooter: (@Composable () -> Unit)? = if (stage == 2 && selectedImageUris.isNotEmpty()) {
        {
            val label = if (selectedImageUris.size == 1) {
                "Convert 1 Image to PDF"
            } else {
                "Convert ${selectedImageUris.size} Images to PDF"
            }
            StitchStickyActionFooter(
                text = label,
                icon = CandyIcons.Image,
                onClick = ::startConversion,
                containerColor = colors.candyCoral,
                contentColor = colors.onCandyCoral,
                testTag = "images_to_pdf_convert_button"
            )
        }
    } else {
        null
    }

    StitchToolScaffold(
        title = "Images to PDF",
        onBack = onBack,
        onReset = if (stage > 1) ::resetTool else null,
        resetLabel = "Clear images",
        bottomBar = stickyFooter
    ) {
        when (stage) {
            1 -> {
                StitchToolEmptyState(
                    heroKind = ToolHeroKind.IMAGES_TO_PDF,
                    title = "Images to PDF",
                    subtitle = "Combine one or more PNG or JPG photos into a single PDF document offline.",
                    primaryButtonText = "Choose Images",
                    primaryButtonIcon = CandyIcons.UploadFile,
                    onPrimaryClick = { filePicker.launch(arrayOf("image/*")) },
                    primaryButtonTestTag = "images_to_pdf_choose_button",
                    featureRows = listOf(
                        ToolFeatureHighlight(
                            icon = CandyIcons.Image,
                            badgeColor = colors.candyBlue,
                            title = "Multi-image queue",
                            description = "Pick photos or scans and arrange them in the exact page order you need."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.Layers,
                            badgeColor = colors.candyYellow,
                            title = "Flexible page layout",
                            description = "Fit each image natively with AUTO, or standardize on A4 or US Letter."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.ShieldCheck,
                            badgeColor = colors.candyMint,
                            title = "Private on-device export",
                            description = "Images are embedded locally and saved directly through Android Files."
                        )
                    )
                )
            }

            2 -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "IMAGE QUEUE (${selectedImageUris.size})",
                        style = FlippTheme.typography.labelLg,
                        color = colors.onSurfaceVariant
                    )
                    CandyPillButton(
                        text = "Add More",
                        leadingIcon = Icons.Rounded.Add,
                        onClick = { filePicker.launch(arrayOf("image/*")) },
                        containerColor = colors.candyYellow,
                        contentColor = colors.onCandyYellow,
                        testTag = "images_to_pdf_add_more_button"
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)) {
                    selectedImageUriStrings.forEachIndexed { index, uriStr ->
                        val meta = imageMetaMap[uriStr]
                        val displayName = meta?.first ?: Uri.parse(uriStr).lastPathSegment ?: "Image"
                        val sizeText = meta?.second ?: "Image"

                        CandyShadowSurface(
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = colors.surfaceContainerLowest,
                            shadowOffset = FlippShadow.Sm,
                            shape = RoundedCornerShape(FlippRadius.Lg),
                            testTag = "image_queue_item_$index"
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = FlippSpacing.GutterMd, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .background(colors.candyBlue, CircleShape)
                                        .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${index + 1}",
                                        style = FlippTheme.typography.monoSm,
                                        color = colors.onCandyBlue
                                    )
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = displayName,
                                        style = FlippTheme.typography.titleMd,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = sizeText,
                                        style = FlippTheme.typography.monoSm,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            if (index > 0) {
                                                val updated = selectedImageUriStrings.toMutableList()
                                                val item = updated.removeAt(index)
                                                updated.add(index - 1, item)
                                                selectedImageUriStrings = updated
                                            }
                                        },
                                        enabled = index > 0,
                                        modifier = Modifier.size(FlippSpacing.MinTouchTarget)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowUp,
                                            contentDescription = "Move $displayName up",
                                            tint = if (index > 0) MaterialTheme.colorScheme.onSurface else colors.onSurfaceVariant.copy(alpha = 0.35f)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (index < selectedImageUriStrings.lastIndex) {
                                                val updated = selectedImageUriStrings.toMutableList()
                                                val item = updated.removeAt(index)
                                                updated.add(index + 1, item)
                                                selectedImageUriStrings = updated
                                            }
                                        },
                                        enabled = index < selectedImageUriStrings.lastIndex,
                                        modifier = Modifier.size(FlippSpacing.MinTouchTarget)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "Move $displayName down",
                                            tint = if (index < selectedImageUriStrings.lastIndex) MaterialTheme.colorScheme.onSurface else colors.onSurfaceVariant.copy(alpha = 0.35f)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            val updated = selectedImageUriStrings.toMutableList()
                                            updated.removeAt(index)
                                            selectedImageUriStrings = updated
                                            if (updated.isEmpty()) {
                                                stage = 1
                                            }
                                        },
                                        modifier = Modifier.size(FlippSpacing.MinTouchTarget)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Remove $displayName",
                                            tint = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                StitchConfigCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterLg),
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                    ) {
                        Text(
                            text = "PAGE LAYOUT SIZE",
                            style = FlippTheme.typography.labelLg,
                            color = colors.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                        ) {
                            listOf("AUTO" to "Fit Image", "A4" to "210×297 mm", "LETTER" to "8.5×11 in").forEach { (option, sub) ->
                                val selected = pageSizeSelection == option
                                val optionInteraction = remember { MutableInteractionSource() }
                                CandyShadowSurface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("images_page_size_${option.lowercase()}")
                                        .selectable(
                                            selected = selected,
                                            interactionSource = optionInteraction,
                                            indication = null,
                                            role = Role.RadioButton,
                                            onClick = { pageSizeSelection = option }
                                        ),
                                    containerColor = if (selected) colors.candyYellow else colors.surfaceContainerLow,
                                    shadowOffset = if (selected) FlippShadow.Sm else 0.dp,
                                    shape = RoundedCornerShape(FlippRadius.Default),
                                    pressIndicationSource = optionInteraction
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = FlippSpacing.MinTouchTarget)
                                            .padding(horizontal = 8.dp, vertical = 10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = option,
                                            style = FlippTheme.typography.labelLg,
                                            color = if (selected) colors.onCandyYellow else MaterialTheme.colorScheme.onSurface,
                                            textAlign = TextAlign.Center
                                        )
                                        Text(
                                            text = sub,
                                            style = FlippTheme.typography.labelSm,
                                            color = if (selected) colors.onCandyYellow.copy(alpha = 0.78f) else colors.onSurfaceVariant,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                StitchInfoCallout(
                    text = "Each image becomes one PDF page in the order listed above. Saved via Android Files."
                )
            }

            3 -> {
                StitchInlineProgressCard(
                    label = progressController.statusLabel.ifEmpty { "Packing images into PDF..." },
                    progress = progressController.progress,
                    detail = progressController.detail.ifEmpty { "Embedding images locally on your device" },
                    operationKey = workflow.currentRunToken,
                    onCancel = { workflow.cancelProcessing(hasSelectedInput = selectedImageUris.isNotEmpty()) }
                )
            }

            4 -> {
                val pageWord = if (selectedImageUris.size == 1) "page" else "pages"
                StitchCompletionCard(
                    title = "PDF Compiled!",
                    metadata = "${selectedImageUris.size} $pageWord • $pageSizeSelection • ${formatByteSize(outputSizeBytes)}",
                    saveLabel = "Save Combined PDF",
                    resetLabel = "Convert Another",
                    savedNotice = if (savedCount > 0) "Saved to your chosen folder ($savedCount×). You can save another copy or share." else null,
                    onSaveClick = { pdfSaver.launch("combined_document.pdf") },
                    onShareClick = {
                        shareScratchArtifact(
                            context = context,
                            artifact = tempPdfFile,
                            mimeType = "application/pdf",
                            chooserTitle = "Share Combined PDF"
                        )
                    },
                    onResetClick = ::resetTool
                )
            }

            5 -> {
                StitchErrorCard(
                    message = errorMessage.ifBlank { "Failed to create PDF from the selected images." },
                    onRetry = { stage = if (selectedImageUris.isNotEmpty()) 2 else 1 },
                    retryLabel = "Review Queue"
                )
            }
        }
    }
}
