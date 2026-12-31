package com.example

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyShadowSurface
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
import com.example.ui.components.rememberToolProgressController
import com.example.ui.components.saveScratchArtifactToUri
import com.example.ui.components.shareScratchArtifact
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

private const val ADD_PAGE_NUM_TAG = "AddPageNumScreen"

@Composable
fun AddPageNumScreen(
    onBack: () -> Unit,
    initialUri: Uri? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val colors = FlippTheme.colors
    val recordSessionFile = LocalRecordSessionFile.current

    val workflow = rememberToolWorkflowHost(
        toolKey = "add_page_num",
        initialStage = if (initialUri != null) 2 else 1
    )
    // 1: Idle, 2: File Selected & Settings, 3: Processing, 4: Completed, 5: Error
    var stage by workflow.stageState
    var selectedPdfUriString by rememberSaveable { mutableStateOf(initialUri?.toString()) }
    val selectedPdfUri = remember(selectedPdfUriString) { selectedPdfUriString?.let(Uri::parse) }
    var fileName by rememberToolTextState("add_page_num", "fileName", "")
    var fileSizeStr by rememberToolSessionValueState<String?>("add_page_num", "fileSizeStr", null)
    var totalPages by rememberToolSessionValueState("add_page_num", "totalPages", 1)

    var position by rememberSaveable { mutableStateOf("bottom-center") }
    var startNumStr by rememberSaveable { mutableStateOf("1") }

    val progressController = workflow.progressController
    var errorMessage by workflow.errorMessageState
    var outputSizeBytes by rememberToolSessionValueState("add_page_num", "outputSizeBytes", 0L)
    var savedCount by rememberToolSessionValueState("add_page_num", "savedCount", 0)

    val tempPdfFileState = rememberToolScratchArtifactState("add_page_num")
    val tempPdfFile by tempPdfFileState

    LaunchedEffect(initialUri) {
        if (initialUri != null && fileName.isEmpty()) {
            selectedPdfUriString = initialUri.toString()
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
                AppLogger.e(ADD_PAGE_NUM_TAG, "Error opening initial PDF", e)
                errorMessage = PdfErrorMapper.fromThrowable(e).toUserMessage(
                    passwordLockedMessage = "This PDF is password-protected. Unlock it first before adding page numbers.",
                    fallbackMessage = "Could not open this PDF. Check that it is valid and unlocked."
                )
                stage = 5
            }
        }
    }

    LaunchedEffect(stage, tempPdfFile) {
        workflow.reconcileAfterRestore(hasSelectedInput = selectedPdfUri != null)
        if (stage == 4 && !tempPdfFileState.isAvailable) {
            stage = if (selectedPdfUri != null) 2 else 1
        }
    }

    fun resetTool() {
        workflow.reset(targetStage = 1)
        selectedPdfUriString = null
        fileName = ""
        fileSizeStr = null
        totalPages = 1
        position = "bottom-center"
        startNumStr = "1"
        outputSizeBytes = 0L
        savedCount = 0
        tempPdfFileState.clear()
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                tempPdfFileState.clear()
                selectedPdfUriString = uri.toString()
                savedCount = 0
                workflow.launchWork { pickToken ->
                    try {
                        val (resolvedName, resolvedSize, pages) = workflow.runInterruptibleIo {
                            FileUtils.tryTakePersistableReadPermission(context, uri)
                            val name = FileUtils.getFileName(context, uri)
                            val size = FileUtils.getFileSizeString(context, uri)
                            val count = PdfUtils.getPdfPageCount(context, uri).coerceAtLeast(1)
                            Triple(name, size, count)
                        }
                        withContext(Dispatchers.Main) {
                            if (!workflow.isCurrentRun(pickToken)) return@withContext
                            fileName = resolvedName
                            fileSizeStr = resolvedSize
                            totalPages = pages
                            recordSessionFile(uri, pages)
                            stage = 2
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLogger.e(ADD_PAGE_NUM_TAG, "Error opening PDF", e)
                        val mapped = PdfErrorMapper.fromThrowable(e).toUserMessage(
                            passwordLockedMessage = "This PDF is password-protected. Unlock it first before adding page numbers.",
                            fallbackMessage = "Could not open this PDF. Check that it is valid and unlocked."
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

    val pdfSaver = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
        onResult = { uri ->
            saveScratchArtifactToUri(
                context = context,
                scope = coroutineScope,
                artifactState = tempPdfFileState,
                destinationUri = uri,
                successToast = "Numbered PDF saved successfully!",
                failureToastPrefix = "Error saving PDF",
                onSavedUri = { savedUri -> recordSessionFile(savedUri, totalPages) },
                onSuccess = { savedCount += 1 },
                onMissingArtifact = { stage = if (selectedPdfUri != null) 2 else 1 }
            )
        }
    )

    val parsedStartNum = startNumStr.toIntOrNull()
    val startNumValid = parsedStartNum != null && parsedStartNum >= 1

    fun startStamping() {
        if (stage == 3) return
        val uri = selectedPdfUri ?: return
        val startNum = parsedStartNum?.takeIf { it >= 1 } ?: return
        val positionSnapshot = position
        stage = 3
        progressController.begin(
            initialFraction = 0.06f,
            label = "Stamping page numbers...",
            detail = "Opening PDF..."
        )
        savedCount = 0
        workflow.launchWork { runToken ->
            val reportProgress = progressController.createThrottledDispatcher(workflow.scope) {
                workflow.isCurrentRun(runToken) && stage == 3
            }
            try {
                val artifact = workflow.runInterruptibleIo {
                    ScratchFileManager.createArtifact(context.cacheDir, "numbered_", ".pdf") { fos ->
                        PdfUtils.addPageNumbers(
                            context = context,
                            pdfUri = uri,
                            position = positionSnapshot,
                            startNumber = startNum,
                            outputStream = fos,
                            onProgress = reportProgress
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
                        finalDetail = "Stamped $totalPages page(s)"
                    )
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    stage = 4
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e(ADD_PAGE_NUM_TAG, "Page numbering failed", e)
                val pdfError = PdfErrorMapper.fromThrowable(e)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    tempPdfFileState.clear()
                    errorMessage = pdfError.toUserMessage(
                        passwordLockedMessage = "This PDF is password-protected. Unlock it first before adding page numbers.",
                        fallbackMessage = "Could not stamp page numbers. Check that the PDF is valid and not password-protected."
                    )
                    stage = 5
                }
            }
        }
    }

    val stickyFooter: (@Composable () -> Unit)? = if (stage == 2 && selectedPdfUri != null) {
        {
            StitchStickyActionFooter(
                text = "Stamp Page Numbers",
                icon = CandyIcons.Numbers,
                onClick = ::startStamping,
                containerColor = colors.candyYellow,
                contentColor = colors.onCandyYellow,
                enabled = startNumValid,
                testTag = "add_page_num_stamp_button"
            )
        }
    } else {
        null
    }

    StitchToolScaffold(
        title = "Add Page Numbers",
        onBack = onBack,
        onReset = if (stage > 1) ::resetTool else null,
        resetLabel = "Reset tool",
        bottomBar = stickyFooter
    ) {
        when (stage) {
            1 -> {
                StitchToolEmptyState(
                    heroKind = ToolHeroKind.PAGE_NUMBERS,
                    title = "Add Page Numbers",
                    subtitle = "Stamp sequential page numbers with customizable anchor position and starting offset.",
                    primaryButtonText = "Choose PDF",
                    primaryButtonIcon = CandyIcons.Numbers,
                    onPrimaryClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                    primaryButtonTestTag = "add_page_num_choose_button",
                    featureRows = listOf(
                        ToolFeatureHighlight(
                            icon = CandyIcons.GridView,
                            badgeColor = colors.candyYellow,
                            title = "Six anchor positions",
                            description = "Place numbers cleanly at top or bottom left, center, or right."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.Numbers,
                            badgeColor = colors.candyBlue,
                            title = "Custom start offset",
                            description = "Start numbering from 1 or match an existing chapter sequence."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.ShieldCheck,
                            badgeColor = colors.candyMint,
                            title = "Original pages intact",
                            description = "Stamps vector numbers directly onto a new local copy of your PDF."
                        )
                    )
                )
            }

            2 -> {
                val pageWord = if (totalPages == 1) "page" else "pages"
                val meta = listOfNotNull(fileSizeStr, "$totalPages $pageWord").joinToString(" • ")

                StitchSelectedDocumentCard(
                    fileName = fileName.ifBlank { "document.pdf" },
                    metadata = meta,
                    badgeIcon = CandyIcons.Numbers,
                    badgeColor = colors.candyYellow,
                    onChangeClick = { pdfPicker.launch(arrayOf("application/pdf")) }
                )

                StitchConfigCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterLg),
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                    ) {
                        Text(
                            text = "STARTING NUMBER",
                            style = FlippTheme.typography.labelLg,
                            color = colors.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = startNumStr,
                            onValueChange = { input ->
                                if (input.length <= 6 && input.all(Char::isDigit)) {
                                    startNumStr = input
                                }
                            },
                            placeholder = { Text("1") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            isError = !startNumValid,
                            singleLine = true,
                            shape = RoundedCornerShape(FlippRadius.Default),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.outline,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                errorBorderColor = MaterialTheme.colorScheme.error,
                                focusedContainerColor = colors.surfaceContainerLow,
                                unfocusedContainerColor = colors.surfaceContainerLow,
                                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                cursorColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("page_num_start_offset_input")
                                .semantics { contentDescription = "Page number start offset" }
                        )

                        Text(
                            text = if (parsedStartNum != null && parsedStartNum >= 1) {
                                val lastNumber = parsedStartNum + totalPages - 1
                                "Pages will be stamped $parsedStartNum through $lastNumber."
                            } else {
                                "Enter a starting page number of 1 or greater."
                            },
                            style = FlippTheme.typography.bodyMd,
                            color = if (startNumValid) colors.onSurfaceVariant else MaterialTheme.colorScheme.error
                        )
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
                            text = "POSITION ANCHOR",
                            style = FlippTheme.typography.labelLg,
                            color = colors.onSurfaceVariant
                        )

                        val rows = PAGE_NUM_POSITIONS_LIST.chunked(3)
                        Column(verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)) {
                            rows.forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                                ) {
                                    rowItems.forEach { (key, label) ->
                                        val selected = position == key
                                        val posInteraction = remember { MutableInteractionSource() }
                                        CandyShadowSurface(
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("page_num_pos_${key.replace('-', '_')}")
                                                .selectable(
                                                    selected = selected,
                                                    interactionSource = posInteraction,
                                                    indication = null,
                                                    role = Role.RadioButton,
                                                    onClick = { position = key }
                                                ),
                                            containerColor = if (selected) colors.candyYellow else colors.surfaceContainerLow,
                                            shadowOffset = if (selected) FlippShadow.Sm else 0.dp,
                                            shape = RoundedCornerShape(FlippRadius.Default),
                                            pressIndicationSource = posInteraction
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = FlippSpacing.MinTouchTarget)
                                                    .padding(horizontal = 6.dp, vertical = 10.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = label,
                                                    style = FlippTheme.typography.labelMd,
                                                    color = if (selected) colors.onCandyYellow else MaterialTheme.colorScheme.onSurface,
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                StitchInfoCallout(
                    text = "Numbers are stamped cleanly onto every page offline and saved via Android Files."
                )
            }

            3 -> {
                StitchInlineProgressCard(
                    label = progressController.statusLabel.ifEmpty { "Stamping page numbers..." },
                    progress = progressController.progress,
                    detail = progressController.detail.ifEmpty { "Writing sequential page labels locally on your device" },
                    operationKey = workflow.currentRunToken,
                    onCancel = { workflow.cancelProcessing(hasSelectedInput = selectedPdfUri != null) }
                )
            }

            4 -> {
                val startNum = parsedStartNum ?: 1
                StitchCompletionCard(
                    title = "Page Numbers Added!",
                    metadata = "$totalPages pages • Starts at $startNum • ${formatByteSize(outputSizeBytes)}",
                    saveLabel = "Save Numbered PDF",
                    resetLabel = "Number Another",
                    savedNotice = if (savedCount > 0) "Saved to your chosen folder ($savedCount×). You can save another copy or share." else null,
                    onSaveClick = { pdfSaver.launch("numbered_${fileName.ifBlank { "document.pdf" }}") },
                    onShareClick = {
                        shareScratchArtifact(
                            context = context,
                            artifact = tempPdfFile,
                            mimeType = "application/pdf",
                            chooserTitle = "Share Numbered PDF"
                        )
                    },
                    onResetClick = ::resetTool
                )
            }

            5 -> {
                StitchErrorCard(
                    message = errorMessage.ifBlank { "Failed to stamp page numbers on this PDF." },
                    onRetry = { stage = if (selectedPdfUri != null) 2 else 1 },
                    retryLabel = "Try Again"
                )
            }
        }
    }
}
