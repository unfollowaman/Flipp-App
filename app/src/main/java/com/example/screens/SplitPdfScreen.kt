package com.example

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.CandyIcons
import com.example.ui.theme.withTabularNums
import com.example.ui.components.CandyShadowSurface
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
import com.example.ui.components.rememberToolProgressController
import com.example.ui.components.saveScratchArtifactToUri
import com.example.ui.components.shareScratchArtifact
import com.example.ui.theme.FlippBorders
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SplitPdfScreen(
    onBack: () -> Unit,
    initialUri: Uri? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val colors = FlippTheme.colors
    val recordSessionFile = LocalRecordSessionFile.current

    val workflow = rememberToolWorkflowHost(
        toolKey = "split_pdf",
        initialStage = if (initialUri != null) 2 else 1
    )
    // 1: Idle, 2: Configured, 3: Processing, 4: Completed, 5: Error
    var stage by workflow.stageState
    var selectedPdfUri by rememberSaveable { mutableStateOf(initialUri) }
    var fileName by rememberToolTextState("split_pdf", "fileName")
    var fileSizeStr by rememberToolSessionValueState<String?>("split_pdf", "fileSizeStr", null)
    var totalPages by rememberToolSessionValueState("split_pdf", "totalPages", 1)

    var splitMode by rememberSaveable { mutableStateOf("RANGE") } // "RANGE" or "INDIVIDUAL"
    var startPageStr by rememberSaveable { mutableStateOf("1") }
    var endPageStr by rememberSaveable { mutableStateOf("1") }
    var selectedPagesList by rememberSaveable { mutableStateOf<List<Int>>(emptyList()) }

    val progressController = workflow.progressController
    var errorMessage by workflow.errorMessageState
    var savedNotice by workflow.savedNoticeState
    var completionSummary by rememberToolTextState("split_pdf", "completionSummary")

    val tempPdfFileState = rememberToolScratchArtifactState("split_pdf")
    var tempPdfFile by tempPdfFileState

    LaunchedEffect(initialUri) {
        if (initialUri != null && fileName.isEmpty()) {
            try {
                val (resolvedName, resolvedSize, count) = withContext(Dispatchers.IO) {
                    FileUtils.tryTakePersistableReadPermission(context, initialUri)
                    val name = FileUtils.getFileName(context, initialUri)
                    val size = FileUtils.getFileSizeString(context, initialUri)
                    val pages = PdfUtils.validateUnencryptedPdfAndCountPages(context, initialUri)
                    Triple(name, size, pages)
                }
                fileName = resolvedName
                fileSizeStr = resolvedSize
                totalPages = count
                endPageStr = count.toString()
                if (selectedPagesList.isEmpty() && count >= 1) {
                    selectedPagesList = listOf(1)
                }
                recordSessionFile(initialUri, count)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("SplitPdfScreen", "Failed to load initial PDF", e)
                val pdfError = PdfErrorMapper.fromThrowable(e)
                errorMessage = pdfError.toUserMessage(
                    passwordLockedMessage = "This PDF is password-protected. Unlock it first before splitting.",
                    fallbackMessage = "Failed to load PDF. Is it a valid, unencrypted document?"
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

    fun resetAll() {
        workflow.reset(targetStage = 1)
        selectedPdfUri = null
        fileName = ""
        fileSizeStr = null
        totalPages = 1
        splitMode = "RANGE"
        startPageStr = "1"
        endPageStr = "1"
        selectedPagesList = emptyList()
        tempPdfFileState.clear()
        completionSummary = ""
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                selectedPdfUri = uri
                savedNotice = null
                tempPdfFileState.clear()

                workflow.launchWork { pickToken ->
                    try {
                        val (resolvedName, resolvedSize, pages) = workflow.runInterruptibleIo {
                            FileUtils.tryTakePersistableReadPermission(context, uri)
                            val name = FileUtils.getFileName(context, uri)
                            val size = FileUtils.getFileSizeString(context, uri)
                            val count = PdfUtils.validateUnencryptedPdfAndCountPages(context, uri)
                            Triple(name, size, count)
                        }
                        withContext(Dispatchers.Main) {
                            if (!workflow.isCurrentRun(pickToken)) return@withContext
                            fileName = resolvedName
                            fileSizeStr = resolvedSize
                            totalPages = pages
                            startPageStr = "1"
                            endPageStr = pages.toString()
                            selectedPagesList = if (pages >= 1) listOf(1) else emptyList()
                            recordSessionFile(uri, pages)
                            stage = 2
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLogger.e("SplitPdfScreen", "Failed to load PDF", e)
                        val pdfError = PdfErrorMapper.fromThrowable(e)
                        withContext(Dispatchers.Main) {
                            if (!workflow.isCurrentRun(pickToken)) return@withContext
                            errorMessage = pdfError.toUserMessage(
                                passwordLockedMessage = "This PDF is password-protected. Unlock it first before splitting.",
                                fallbackMessage = "Failed to load PDF. Is it a valid, unencrypted document?"
                            )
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
                successToast = "Split PDF saved!",
                failureToastPrefix = "Error saving PDF",
                onSavedUri = { savedUri -> recordSessionFile(savedUri, null) },
                onSuccess = { savedNotice = "Saved via Android Files. You can save again or share." },
                onMissingArtifact = { stage = if (selectedPdfUri != null) 2 else 1 }
            )
        }
    )

    fun startSplit() {
        if (stage == 3) return
        val uri = selectedPdfUri ?: return
        savedNotice = null

        if (splitMode == "RANGE") {
            val start = startPageStr.toIntOrNull()
            val end = endPageStr.toIntOrNull()
            if (start == null || end == null || start < 1 || end > totalPages || start > end) {
                Toast.makeText(context, "Enter a valid page range (1–$totalPages).", Toast.LENGTH_LONG).show()
                return
            }
            stage = 3
            progressController.begin(
                initialFraction = 0.06f,
                label = "Splitting pages on device...",
                detail = "Preparing pages $start–$end..."
            )
            workflow.launchWork { runToken ->
                val reportProgress = progressController.createThrottledDispatcher(workflow.scope) {
                    workflow.isCurrentRun(runToken) && stage == 3
                }
                try {
                    val artifact = workflow.runInterruptibleIo {
                        ScratchFileManager.createArtifact(context.cacheDir, "split_", ".pdf") { fos ->
                            PdfUtils.splitPdf(
                                context = context,
                                pdfUri = uri,
                                startPage = start,
                                endPage = end,
                                outputStream = fos,
                                onProgress = reportProgress
                            )
                        }
                    }
                    if (!workflow.isCurrentRun(runToken)) {
                        artifact.close()
                        return@launchWork
                    }
                    val bytes = artifact.length()
                    tempPdfFileState.publish(artifact)
                    withContext(Dispatchers.Main) {
                        if (!workflow.isCurrentRun(runToken)) return@withContext
                        progressController.finishCleanly(
                            finalLabel = "Complete!",
                            finalDetail = "Pages $start–$end extracted"
                        )
                        if (!workflow.isCurrentRun(runToken)) return@withContext
                        completionSummary = "Pages $start–$end extracted • ${formatByteSize(bytes)}"
                        stage = 4
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLogger.e("SplitPdfScreen", "Split range failed", e)
                    val pdfError = PdfErrorMapper.fromThrowable(e)
                    withContext(Dispatchers.Main) {
                        if (!workflow.isCurrentRun(runToken)) return@withContext
                        tempPdfFileState.clear()
                        errorMessage = pdfError.toUserMessage(
                            passwordLockedMessage = "This PDF is password-protected. Unlock it first before splitting.",
                            fallbackMessage = "Could not extract pages $start–$end."
                        )
                        stage = 5
                    }
                }
            }
        } else {
            val pages = selectedPagesList.filter { it in 1..totalPages }.distinct().sorted()
            if (pages.isEmpty()) {
                Toast.makeText(context, "Select at least one page to extract.", Toast.LENGTH_SHORT).show()
                return
            }
            stage = 3
            progressController.begin(
                initialFraction = 0.06f,
                label = "Splitting pages on device...",
                detail = "Preparing ${pages.size} selected page(s)..."
            )
            workflow.launchWork { runToken ->
                val reportProgress = progressController.createThrottledDispatcher(workflow.scope) {
                    workflow.isCurrentRun(runToken) && stage == 3
                }
                try {
                    val artifact = workflow.runInterruptibleIo {
                        ScratchFileManager.createArtifact(context.cacheDir, "split_pages_", ".pdf") { fos ->
                            PdfUtils.reorderPdfPages(
                                context = context,
                                pdfUri = uri,
                                newOrder = pages,
                                outputStream = fos,
                                onProgress = reportProgress
                            )
                        }
                    }
                    if (!workflow.isCurrentRun(runToken)) {
                        artifact.close()
                        return@launchWork
                    }
                    val bytes = artifact.length()
                    tempPdfFileState.publish(artifact)
                    withContext(Dispatchers.Main) {
                        if (!workflow.isCurrentRun(runToken)) return@withContext
                        progressController.finishCleanly(
                            finalLabel = "Complete!",
                            finalDetail = "${pages.size} page(s) extracted"
                        )
                        if (!workflow.isCurrentRun(runToken)) return@withContext
                        completionSummary = "${pages.size} page(s) extracted • ${formatByteSize(bytes)}"
                        stage = 4
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLogger.e("SplitPdfScreen", "Extract individual pages failed", e)
                    val pdfError = PdfErrorMapper.fromThrowable(e)
                    withContext(Dispatchers.Main) {
                        if (!workflow.isCurrentRun(runToken)) return@withContext
                        tempPdfFileState.clear()
                        errorMessage = pdfError.toUserMessage(
                            passwordLockedMessage = "This PDF is password-protected. Unlock it first before splitting.",
                            fallbackMessage = "Could not extract selected pages."
                        )
                        stage = 5
                    }
                }
            }
        }
    }

    StitchToolScaffold(
        title = "Split PDF",
        onBack = onBack,
        onReset = if (stage != 1) ({ resetAll() }) else null,
        resetLabel = "Reset Split PDF",
        bottomBar = if (stage == 2) {
            {
                StitchStickyActionFooter(
                    text = "Split PDF",
                    icon = CandyIcons.CallSplit,
                    onClick = { startSplit() },
                    containerColor = colors.candyCoral,
                    shadowColor = colors.shadow,
                    testTag = "split_action_button"
                )
            }
        } else {
            null
        }
    ) {
        when (stage) {
            1 -> {
                StitchToolEmptyState(
                    heroKind = ToolHeroKind.SPLIT,
                    title = "Split a PDF",
                    subtitle = "Choose a document to split into smaller files.",
                    primaryButtonText = "Choose PDF",
                    primaryButtonIcon = CandyIcons.Description,
                    onPrimaryClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                    featureRows = listOf(
                        ToolFeatureHighlight(
                            icon = CandyIcons.CallSplit,
                            badgeColor = colors.candyMint,
                            title = "Choose page range",
                            description = "Split specific pages as a new PDF."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.Layers,
                            badgeColor = colors.candyCoral,
                            title = "Extract individual pages",
                            description = "Pick exact pages into a clean file."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.Download,
                            badgeColor = colors.candyLavender,
                            title = "Save a new PDF",
                            description = "Get a clean, shareable output file."
                        )
                    )
                )
            }

            2 -> {
                val meta = listOfNotNull("$totalPages pages", fileSizeStr).joinToString(" • ")
                StitchSelectedDocumentCard(
                    fileName = fileName.ifEmpty { "document.pdf" },
                    metadata = meta,
                    badgeIcon = CandyIcons.Description,
                    badgeColor = colors.candyPink,
                    onChangeClick = { pdfPicker.launch(arrayOf("application/pdf")) }
                )

                Text(
                    text = "Split method",
                    style = FlippTheme.typography.titleLg,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                ) {
                    StitchOptionCard(
                        title = "Page range",
                        icon = CandyIcons.CallSplit,
                        selected = splitMode == "RANGE",
                        onClick = { splitMode = "RANGE" },
                        modifier = Modifier.weight(1f),
                        testTag = "split_mode_range"
                    )
                    StitchOptionCard(
                        title = "Individual pages",
                        icon = CandyIcons.Layers,
                        selected = splitMode == "INDIVIDUAL",
                        onClick = { splitMode = "INDIVIDUAL" },
                        modifier = Modifier.weight(1f),
                        testTag = "split_mode_individual"
                    )
                }

                if (splitMode == "RANGE") {
                    StitchConfigCard(containerColor = colors.surfaceContainerLow) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(FlippSpacing.GutterMd),
                            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                        ) {
                            Text(
                                text = "Select range (1 to $totalPages)",
                                style = FlippTheme.typography.labelLg,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.Bottom
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "From",
                                        style = FlippTheme.typography.labelMd,
                                        color = colors.onSurfaceVariant,
                                        modifier = Modifier.padding(bottom = 4.dp)
                                    )
                                    SplitRangeNumberPill(
                                        value = startPageStr,
                                        onValueChange = { if (it.all { ch -> ch.isDigit() }) startPageStr = it },
                                        placeholder = "1",
                                        contentDescriptionText = "From page",
                                        testTag = "split_from_input"
                                    )
                                }
                                Box(
                                    modifier = Modifier.height(FlippSpacing.MinTouchTarget),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "–",
                                        style = FlippTheme.typography.titleLg,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "To",
                                        style = FlippTheme.typography.labelMd,
                                        color = colors.onSurfaceVariant,
                                        modifier = Modifier.padding(bottom = 4.dp)
                                    )
                                    SplitRangeNumberPill(
                                        value = endPageStr,
                                        onValueChange = { if (it.all { ch -> ch.isDigit() }) endPageStr = it },
                                        placeholder = totalPages.toString(),
                                        contentDescriptionText = "To page",
                                        testTag = "split_to_input"
                                    )
                                }
                            }
                        }
                    }
                } else {
                    StitchConfigCard(containerColor = colors.surfaceContainerLow) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(FlippSpacing.GutterMd),
                            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Select pages to extract",
                                    style = FlippTheme.typography.labelLg,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${selectedPagesList.size} selected",
                                    style = FlippTheme.typography.monoSm,
                                    color = colors.onSurfaceVariant
                                )
                            }
                            val displayMax = totalPages.coerceAtMost(60)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                for (page in 1..displayMax) {
                                    val isSelected = selectedPagesList.contains(page)
                                    val chipShape = CircleShape
                                    Box(
                                        modifier = Modifier
                                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                            .clip(chipShape)
                                            .testTag("split_page_chip_$page")
                                            .toggleable(
                                                value = isSelected,
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = androidx.compose.material3.ripple(
                                                    bounded = true,
                                                    color = if (isSelected) colors.onCandyYellow else MaterialTheme.colorScheme.onSurface
                                                ),
                                                role = Role.Checkbox,
                                                onValueChange = { checked ->
                                                    selectedPagesList = if (checked) {
                                                        if (selectedPagesList.contains(page)) selectedPagesList else selectedPagesList + page
                                                    } else {
                                                        selectedPagesList.filterNot { it == page }
                                                    }
                                                }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .sizeIn(minWidth = 42.dp, minHeight = 36.dp)
                                                .background(
                                                    if (isSelected) colors.candyYellow else colors.surfaceContainerLowest,
                                                    chipShape
                                                )
                                                .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, chipShape)
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "$page",
                                                style = FlippTheme.typography.monoSm,
                                                color = if (isSelected) colors.onCandyYellow else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                            if (totalPages > 60) {
                                Text(
                                    text = "Showing first 60 of $totalPages pages. Use Page range for higher pages.",
                                    style = FlippTheme.typography.bodyMd,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            3 -> {
                StitchInlineProgressCard(
                    label = progressController.statusLabel.ifEmpty { "Splitting pages on device..." },
                    progress = progressController.progress,
                    detail = progressController.detail.ifEmpty { "Extracting selected pages locally with zero uploads" },
                    operationKey = workflow.currentRunToken,
                    onCancel = { workflow.cancelProcessing(selectedPdfUri != null) }
                )
            }

            4 -> {
                val baseName = fileName.substringBeforeLast(".").ifBlank { "document" }
                StitchCompletionCard(
                    title = "Split Complete!",
                    metadata = completionSummary.ifBlank { "Ready to save" },
                    saveLabel = "Save Split PDF",
                    onSaveClick = { pdfSaver.launch("${baseName}_split.pdf") },
                    onShareClick = {
                        shareScratchArtifact(context, tempPdfFile, "application/pdf", "Share split PDF")
                    },
                    resetLabel = "Split Another",
                    onResetClick = { resetAll() },
                    savedNotice = savedNotice
                )
            }

            5 -> {
                StitchErrorCard(
                    message = errorMessage.ifEmpty { "Failed to extract the requested pages." },
                    retryLabel = "Adjust Selection",
                    onRetry = { stage = if (selectedPdfUri != null) 2 else 1 }
                )
            }
        }
    }
}

@Composable
private fun SplitRangeNumberPill(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    contentDescriptionText: String,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    val focusRequester = remember { FocusRequester() }
    var isFocused by remember { mutableStateOf(false) }

    val fieldTextColor = MaterialTheme.colorScheme.onSurface
    val numberTextStyle = FlippTheme.typography.headlineMd.withTabularNums().copy(
        color = fieldTextColor,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 22.sp,
        textAlign = TextAlign.Center
    )

    Box(
        modifier = modifier
            .widthIn(min = 96.dp, max = 120.dp)
            .fillMaxWidth()
            .sizeIn(minHeight = FlippSpacing.MinTouchTarget)
            .pointerInput(focusRequester) {
                detectTapGestures { focusRequester.requestFocus() }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .background(
                    color = if (isFocused) colors.candyYellow.copy(alpha = 0.22f) else colors.surfaceContainerLowest,
                    shape = CircleShape
                )
                .border(
                    width = if (isFocused) 2.5.dp else FlippBorders.Ui,
                    color = colors.border,
                    shape = CircleShape
                )
                .padding(horizontal = 12.dp)
                .testTag("${testTag}_pill"),
            contentAlignment = Alignment.Center
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = numberTextStyle,
                cursorBrush = SolidColor(fieldTextColor),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { isFocused = it.isFocused }
                    .testTag(testTag)
                    .semantics { contentDescription = contentDescriptionText },
                decorationBox = { innerTextField ->
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (value.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = numberTextStyle.copy(color = colors.onSurfaceVariant.copy(alpha = 0.5f))
                            )
                        }
                        innerTextField()
                    }
                }
            )
        }
    }
}
