package com.example

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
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
import com.example.ui.components.CandyPillButton
import com.example.ui.components.CandyShadowSurface
import com.example.ui.components.StitchCompletionCard
import com.example.ui.components.StitchConfigCard
import com.example.ui.components.StitchErrorCard
import com.example.ui.components.StitchInfoCallout
import com.example.ui.components.StitchInlineProgressCard
import com.example.ui.components.StitchSelectedDocumentCard
import com.example.ui.components.StitchStickyActionFooter
import com.example.ui.components.StitchToolScaffold
import com.example.ui.components.formatByteSize
import com.example.ui.components.rememberToolProgressController
import com.example.ui.components.saveScratchArtifactToUri
import com.example.ui.components.shareScratchArtifact
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TEXT_TO_PDF_TAG = "TextToPdfScreen"

@Composable
fun TextToPdfScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val colors = FlippTheme.colors
    val recordSessionFile = LocalRecordSessionFile.current

    val workflow = rememberToolWorkflowHost(
        toolKey = "text_pdf",
        initialStage = 1
    )
    // 1: Composer, 2: Formatting Options, 3: Processing, 4: Completed, 5: Error
    var stage by workflow.stageState
    var textInput by rememberToolTextState("text_pdf", "input")

    var pageSizeSelection by rememberSaveable { mutableStateOf("A4") }
    var marginOption by rememberSaveable { mutableStateOf("normal") } // small, normal, large
    var fontSizeStr by rememberSaveable { mutableStateOf("12") }
    var alignment by rememberSaveable { mutableStateOf("left") } // left, center, right, justified

    val progressController = workflow.progressController
    var errorMessage by workflow.errorMessageState
    var outputSizeBytes by rememberToolSessionValueState("text_pdf", "outputSizeBytes", 0L)
    var savedCount by rememberToolSessionValueState("text_pdf", "savedCount", 0)

    val tempPdfFileState = rememberToolScratchArtifactState("text_pdf")
    val tempPdfFile by tempPdfFileState

    LaunchedEffect(stage, tempPdfFile) {
        workflow.reconcileAfterRestore(hasSelectedInput = textInput.isNotBlank())
        if (stage == 4 && !tempPdfFileState.isAvailable) {
            stage = if (textInput.isNotBlank()) 2 else 1
        }
    }

    fun resetTool() {
        workflow.reset(targetStage = 1)
        textInput = ""
        pageSizeSelection = "A4"
        marginOption = "normal"
        fontSizeStr = "12"
        alignment = "left"
        outputSizeBytes = 0L
        savedCount = 0
        tempPdfFileState.clear()
    }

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
                onSavedUri = { savedUri -> recordSessionFile(savedUri, null) },
                onSuccess = { savedCount += 1 },
                onMissingArtifact = { stage = if (textInput.isNotBlank()) 2 else 1 }
            )
        }
    )

    val wordCount = remember(textInput) {
        textInput.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
    }
    val parsedFontSize = fontSizeStr.toFloatOrNull()
    val fontSizeValid = parsedFontSize != null && parsedFontSize in 6f..72f

    fun startGeneration() {
        if (stage == 3) return
        val size = parsedFontSize?.takeIf { it in 6f..72f } ?: return
        val currentText = textInput
        if (currentText.isBlank()) return
        stage = 3
        progressController.begin(
            initialFraction = 0.06f,
            label = "Generating PDF...",
            detail = "Preparing page layout..."
        )
        savedCount = 0
        workflow.launchWork { runToken ->
            val reportProgress = progressController.createThrottledDispatcher(workflow.scope) {
                workflow.isCurrentRun(runToken) && stage == 3
            }
            try {
                val marginFloat = when (marginOption) {
                    "small" -> 18f
                    "normal" -> 36f
                    "large" -> 72f
                    else -> 36f
                }

                val artifact = workflow.runInterruptibleIo {
                    ScratchFileManager.createArtifact(context.cacheDir, "text_gen_", ".pdf") { fileOut ->
                        PdfUtils.textToPdf(
                            context = context,
                            text = currentText,
                            pageSizeOption = pageSizeSelection,
                            fontSize = size,
                            margin = marginFloat,
                            alignment = alignment,
                            outputStream = fileOut,
                            onProgress = reportProgress
                        )
                    }
                }
                val bytes = artifact.file.length()
                if (!workflow.isCurrentRun(runToken)) {
                    artifact.close()
                    return@launchWork
                }
                tempPdfFileState.publish(artifact)

                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    outputSizeBytes = bytes
                    progressController.finishCleanly(
                        finalLabel = "Complete!",
                        finalDetail = "Ready (${formatByteSize(bytes)})"
                    )
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    stage = 4
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e(TEXT_TO_PDF_TAG, "Text to PDF generation failed", e)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    tempPdfFileState.clear()
                    errorMessage = "Could not generate PDF from this text. Check formatting values and try again."
                    stage = 5
                }
            }
        }
    }

    val stickyFooter: (@Composable () -> Unit)? = when (stage) {
        1 -> {
            {
                StitchStickyActionFooter(
                    text = "Configure Formatting",
                    icon = Icons.AutoMirrored.Rounded.ArrowForward,
                    onClick = {
                        if (textInput.isNotBlank()) {
                            stage = 2
                        } else {
                            Toast.makeText(context, "Please enter some text first.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    containerColor = colors.candyYellow,
                    contentColor = colors.onCandyYellow,
                    enabled = textInput.isNotBlank(),
                    testTag = "text_to_pdf_next_button"
                )
            }
        }

        2 -> {
            {
                StitchStickyActionFooter(
                    text = "Generate PDF",
                    icon = CandyIcons.TextSnippet,
                    onClick = ::startGeneration,
                    containerColor = colors.candyCoral,
                    contentColor = colors.onCandyCoral,
                    enabled = fontSizeValid && textInput.isNotBlank(),
                    testTag = "text_to_pdf_generate_button"
                )
            }
        }

        else -> null
    }

    StitchToolScaffold(
        title = "Text to PDF",
        onBack = onBack,
        onReset = if (textInput.isNotEmpty() || stage > 1) ::resetTool else null,
        resetLabel = "Clear text",
        bottomBar = stickyFooter
    ) {
        when (stage) {
            1 -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                ) {
                    Box(
                        modifier = Modifier.width(IntrinsicSize.Max),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 3.dp)
                                .height(12.dp)
                                .background(colors.candyPink, CircleShape)
                        )
                        Text(
                            text = "Text to PDF",
                            style = FlippTheme.typography.displayLgMobile,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = FlippSpacing.GutterXs)
                        )
                    }
                    Text(
                        text = "Type or paste plain text and export a clean, print-ready PDF offline.",
                        style = FlippTheme.typography.bodyLg,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }

                StitchConfigCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterLg),
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "DOCUMENT CONTENT",
                                style = FlippTheme.typography.labelLg,
                                color = colors.onSurfaceVariant
                            )
                            Text(
                                text = "$wordCount words • ${textInput.length} chars",
                                style = FlippTheme.typography.monoSm,
                                color = colors.onSurfaceVariant
                            )
                        }

                        OutlinedTextField(
                            value = textInput,
                            onValueChange = { textInput = it },
                            placeholder = {
                                Text(
                                    text = "Type or paste text here...",
                                    style = FlippTheme.typography.bodyMd,
                                    color = colors.onSurfaceVariant
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 210.dp)
                                .testTag("text_to_pdf_content_input")
                                .semantics { contentDescription = "Text content for PDF" },
                            shape = RoundedCornerShape(FlippRadius.Default),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.border,
                                unfocusedBorderColor = colors.border,
                                focusedContainerColor = colors.surfaceContainerLow,
                                unfocusedContainerColor = colors.surfaceContainerLow,
                                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                cursorColor = MaterialTheme.colorScheme.primary
                            )
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            CandyPillButton(
                                text = "Clear Text",
                                leadingIcon = Icons.Rounded.Close,
                                onClick = { textInput = "" },
                                containerColor = colors.candyPink,
                                contentColor = colors.onCandyPink,
                                enabled = textInput.isNotEmpty(),
                                testTag = "text_to_pdf_clear_button"
                            )
                        }
                    }
                }

                StitchInfoCallout(
                    text = "Next you can choose page size, margins, alignment, and font size before saving."
                )
            }

            2 -> {
                StitchSelectedDocumentCard(
                    fileName = "text_document.pdf",
                    metadata = "$wordCount words • ${textInput.length} characters",
                    badgeIcon = CandyIcons.TextSnippet,
                    badgeColor = colors.candyPink,
                    changeLabel = "Edit Text",
                    onChangeClick = { stage = 1 }
                )

                StitchConfigCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterLg),
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterLg)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)) {
                            Text(
                                text = "PAGE SIZE",
                                style = FlippTheme.typography.labelLg,
                                color = colors.onSurfaceVariant
                            )
                            TextOptionPillRow(
                                options = listOf("A4" to "A4", "LETTER" to "Letter", "LEGAL" to "Legal"),
                                selectedKey = pageSizeSelection,
                                onSelect = { pageSizeSelection = it },
                                testTagPrefix = "text_page_size_"
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)) {
                            Text(
                                text = "MARGINS",
                                style = FlippTheme.typography.labelLg,
                                color = colors.onSurfaceVariant
                            )
                            TextOptionPillRow(
                                options = listOf(
                                    "small" to "Small\n18pt",
                                    "normal" to "Normal\n36pt",
                                    "large" to "Large\n72pt"
                                ),
                                selectedKey = marginOption,
                                onSelect = { marginOption = it },
                                testTagPrefix = "text_margin_"
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)) {
                            Text(
                                text = "TEXT ALIGNMENT",
                                style = FlippTheme.typography.labelLg,
                                color = colors.onSurfaceVariant
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)) {
                                TextOptionPillRow(
                                    options = listOf("left" to "Left", "center" to "Center"),
                                    selectedKey = alignment,
                                    onSelect = { alignment = it },
                                    testTagPrefix = "text_align_"
                                )
                                TextOptionPillRow(
                                    options = listOf("right" to "Right", "justified" to "Justified"),
                                    selectedKey = alignment,
                                    onSelect = { alignment = it },
                                    testTagPrefix = "text_align_"
                                )
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)) {
                            Text(
                                text = "FONT SIZE (6–72 PT)",
                                style = FlippTheme.typography.labelLg,
                                color = colors.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = fontSizeStr,
                                onValueChange = { input ->
                                    if (input.length <= 5 && input.all { it.isDigit() || it == '.' }) {
                                        fontSizeStr = input
                                    }
                                },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                isError = !fontSizeValid,
                                singleLine = true,
                                shape = RoundedCornerShape(FlippRadius.Default),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = colors.border,
                                    unfocusedBorderColor = colors.border,
                                    errorBorderColor = MaterialTheme.colorScheme.error,
                                    focusedContainerColor = colors.surfaceContainerLow,
                                    unfocusedContainerColor = colors.surfaceContainerLow,
                                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                    cursorColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("text_font_size_input")
                                    .semantics { contentDescription = "Font size in points" }
                            )
                            if (!fontSizeValid) {
                                Text(
                                    text = "Enter a font size between 6 and 72 points.",
                                    style = FlippTheme.typography.labelMd,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }

            3 -> {
                StitchInlineProgressCard(
                    label = progressController.statusLabel.ifEmpty { "Generating PDF..." },
                    progress = progressController.progress,
                    detail = progressController.detail.ifEmpty { "Formatting typography and pagination locally on your device" },
                    operationKey = workflow.currentRunToken,
                    onCancel = { workflow.cancelProcessing(hasSelectedInput = textInput.isNotBlank()) }
                )
            }

            4 -> {
                StitchCompletionCard(
                    title = "PDF Generated!",
                    metadata = "$pageSizeSelection • ${fontSizeStr}pt • ${formatByteSize(outputSizeBytes)}",
                    saveLabel = "Save Generated PDF",
                    resetLabel = "Create Another",
                    savedNotice = if (savedCount > 0) "Saved to your chosen folder ($savedCount×). You can save another copy or share." else null,
                    onSaveClick = { pdfSaver.launch("text_generated.pdf") },
                    onShareClick = {
                        shareScratchArtifact(
                            context = context,
                            artifact = tempPdfFile,
                            mimeType = "application/pdf",
                            chooserTitle = "Share Generated PDF"
                        )
                    },
                    onResetClick = ::resetTool
                )
            }

            5 -> {
                StitchErrorCard(
                    message = errorMessage.ifBlank { "Failed to generate PDF from your text." },
                    onRetry = { stage = 2 },
                    retryLabel = "Review Formatting"
                )
            }
        }
    }
}

@Composable
private fun TextOptionPillRow(
    options: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    testTagPrefix: String
) {
    val colors = FlippTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
    ) {
        options.forEach { (key, label) ->
            val selected = selectedKey == key
            val pillInteraction = remember { MutableInteractionSource() }
            CandyShadowSurface(
                modifier = Modifier
                    .weight(1f)
                    .testTag("$testTagPrefix$key")
                    .selectable(
                        selected = selected,
                        interactionSource = pillInteraction,
                        indication = null,
                        role = Role.RadioButton,
                        onClick = { onSelect(key) }
                    ),
                containerColor = if (selected) colors.candyYellow else colors.surfaceContainerLow,
                shadowOffset = if (selected) FlippShadow.Sm else 0.dp,
                shape = RoundedCornerShape(FlippRadius.Default),
                pressIndicationSource = pillInteraction
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = FlippSpacing.MinTouchTarget)
                        .padding(horizontal = 8.dp, vertical = 10.dp),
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
