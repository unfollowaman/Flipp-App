package com.example

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.ui.components.CandyIcons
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
import com.example.ui.components.shareScratchArtifact
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import kotlinx.coroutines.Dispatchers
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

    // 1: Idle, 2: Configured, 3: Processing, 4: Completed, 5: Error
    var stage by rememberSaveable { mutableIntStateOf(if (initialUri != null) 2 else 1) }
    var selectedPdfUri by rememberSaveable { mutableStateOf(initialUri) }
    var fileName by rememberSaveable { mutableStateOf("") }
    var fileSizeStr by rememberSaveable { mutableStateOf<String?>(null) }
    var totalPages by rememberSaveable { mutableIntStateOf(1) }

    var splitMode by rememberSaveable { mutableStateOf("RANGE") } // "RANGE" or "INDIVIDUAL"
    var startPageStr by rememberSaveable { mutableStateOf("1") }
    var endPageStr by rememberSaveable { mutableStateOf("1") }
    val selectedIndividualPages = remember { mutableStateListOf<Int>() }

    var progressVal by remember { mutableFloatStateOf(0f) }
    var errorMessage by remember { mutableStateOf("") }
    var savedNotice by remember { mutableStateOf<String?>(null) }
    var completionSummary by rememberSaveable { mutableStateOf("") }

    val tempPdfFileState = rememberScratchArtifactState()
    var tempPdfFile by tempPdfFileState

    LaunchedEffect(initialUri) {
        if (initialUri != null && fileName.isEmpty()) {
            fileName = FileUtils.getFileName(context, initialUri)
            fileSizeStr = FileUtils.getFileSizeString(context, initialUri)
            val count = withContext(Dispatchers.IO) {
                try {
                    PdfUtils.getPdfPageCount(context, initialUri).coerceAtLeast(1)
                } catch (_: Exception) {
                    1
                }
            }
            totalPages = count
            endPageStr = count.toString()
        }
    }

    LaunchedEffect(stage, tempPdfFile) {
        if (stage == 4 && !tempPdfFileState.isAvailable) {
            stage = if (selectedPdfUri != null) 2 else 1
        }
    }

    fun resetAll() {
        selectedPdfUri = null
        fileName = ""
        fileSizeStr = null
        totalPages = 1
        splitMode = "RANGE"
        startPageStr = "1"
        endPageStr = "1"
        selectedIndividualPages.clear()
        tempPdfFile = null
        progressVal = 0f
        errorMessage = ""
        savedNotice = null
        completionSummary = ""
        stage = 1
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                selectedPdfUri = uri
                fileName = FileUtils.getFileName(context, uri)
                fileSizeStr = FileUtils.getFileSizeString(context, uri)
                savedNotice = null
                tempPdfFile = null

                coroutineScope.launch(Dispatchers.IO) {
                    try {
                        val pages = PdfUtils.getPdfPageCount(context, uri)
                        withContext(Dispatchers.Main) {
                            totalPages = pages
                            startPageStr = "1"
                            endPageStr = pages.toString()
                            selectedIndividualPages.clear()
                            if (pages >= 1) selectedIndividualPages.add(1)
                            stage = 2
                        }
                    } catch (e: Exception) {
                        AppLogger.e("SplitPdfScreen", "Failed to load PDF", e)
                        withContext(Dispatchers.Main) {
                            errorMessage = "Failed to load PDF. Is it a valid, unencrypted document?"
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
            val scratchArtifact = tempPdfFile
            if (uri != null && scratchArtifact != null && tempPdfFileState.isAvailable) {
                coroutineScope.launch(Dispatchers.IO) {
                    try {
                        scratchArtifact.copyTo(context, uri)
                        withContext(Dispatchers.Main) {
                            savedNotice = "Saved via Android Files. You can save again or share."
                            Toast.makeText(context, "Split PDF saved!", Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: Exception) {
                        AppLogger.e("SplitPdfScreen", "Error saving split PDF", e)
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "Error saving PDF: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
    )

    fun startSplit() {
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
            progressVal = 0.45f
            coroutineScope.launch(Dispatchers.IO) {
                try {
                    val artifact = ScratchFileManager.createArtifact(context.cacheDir, "split_", ".pdf") { fos ->
                        PdfUtils.splitPdf(
                            context = context,
                            pdfUri = uri,
                            startPage = start,
                            endPage = end,
                            outputStream = fos
                        )
                    }
                    tempPdfFileState.publish(artifact)
                    withContext(Dispatchers.Main) {
                        progressVal = 1f
                        completionSummary = "Pages $start–$end extracted • ${formatByteSize(artifact.length())}"
                        stage = 4
                    }
                } catch (e: Exception) {
                    AppLogger.e("SplitPdfScreen", "Split range failed", e)
                    withContext(Dispatchers.Main) {
                        tempPdfFile = null
                        errorMessage = "Could not extract pages $start–$end."
                        stage = 5
                    }
                }
            }
        } else {
            val pages = selectedIndividualPages.filter { it in 1..totalPages }.distinct().sorted()
            if (pages.isEmpty()) {
                Toast.makeText(context, "Select at least one page to extract.", Toast.LENGTH_SHORT).show()
                return
            }
            stage = 3
            progressVal = 0.45f
            coroutineScope.launch(Dispatchers.IO) {
                try {
                    val artifact = ScratchFileManager.createArtifact(context.cacheDir, "split_pages_", ".pdf") { fos ->
                        PdfUtils.reorderPdfPages(
                            context = context,
                            pdfUri = uri,
                            newOrder = pages,
                            outputStream = fos
                        )
                    }
                    tempPdfFileState.publish(artifact)
                    withContext(Dispatchers.Main) {
                        progressVal = 1f
                        completionSummary = "${pages.size} page(s) extracted • ${formatByteSize(artifact.length())}"
                        stage = 4
                    }
                } catch (e: Exception) {
                    AppLogger.e("SplitPdfScreen", "Extract individual pages failed", e)
                    withContext(Dispatchers.Main) {
                        tempPdfFile = null
                        errorMessage = "Could not extract selected pages."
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
                    color = InkColor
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
                                color = InkColor
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "From",
                                        style = FlippTheme.typography.labelMd,
                                        color = colors.onSurfaceVariant,
                                        modifier = Modifier.padding(bottom = 4.dp)
                                    )
                                    OutlinedTextField(
                                        value = startPageStr,
                                        onValueChange = { if (it.all { ch -> ch.isDigit() }) startPageStr = it },
                                        singleLine = true,
                                        shape = CircleShape,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        textStyle = FlippTheme.typography.monoSm.copy(color = InkColor),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = InkColor,
                                            unfocusedBorderColor = InkColor,
                                            focusedContainerColor = colors.surfaceContainerLowest,
                                            unfocusedContainerColor = colors.surfaceContainerLowest
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("split_from_input")
                                            .semantics { contentDescription = "From page" }
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "To",
                                        style = FlippTheme.typography.labelMd,
                                        color = colors.onSurfaceVariant,
                                        modifier = Modifier.padding(bottom = 4.dp)
                                    )
                                    OutlinedTextField(
                                        value = endPageStr,
                                        onValueChange = { if (it.all { ch -> ch.isDigit() }) endPageStr = it },
                                        singleLine = true,
                                        shape = CircleShape,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        textStyle = FlippTheme.typography.monoSm.copy(color = InkColor),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = InkColor,
                                            unfocusedBorderColor = InkColor,
                                            focusedContainerColor = colors.surfaceContainerLowest,
                                            unfocusedContainerColor = colors.surfaceContainerLowest
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("split_to_input")
                                            .semantics { contentDescription = "To page" }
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
                                    color = InkColor
                                )
                                Text(
                                    text = "${selectedIndividualPages.size} selected",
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
                                    val isSelected = selectedIndividualPages.contains(page)
                                    Box(
                                        modifier = Modifier
                                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                            .testTag("split_page_chip_$page")
                                            .toggleable(
                                                value = isSelected,
                                                role = Role.Checkbox,
                                                onValueChange = { checked ->
                                                    if (checked) {
                                                        if (!selectedIndividualPages.contains(page)) {
                                                            selectedIndividualPages.add(page)
                                                        }
                                                    } else {
                                                        selectedIndividualPages.remove(page)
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
                                                    CircleShape
                                                )
                                                .border(FlippBorders.Ui, InkColor, CircleShape)
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "$page",
                                                style = FlippTheme.typography.monoSm,
                                                color = InkColor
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
                    label = "Splitting pages on device...",
                    progress = progressVal,
                    detail = "Extracting selected pages locally with zero uploads"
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
