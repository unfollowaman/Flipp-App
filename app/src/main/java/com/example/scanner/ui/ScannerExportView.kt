package com.example.scanner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.FileUtils
import com.example.R
import com.example.scanner.PreparedExportResult
import com.example.scanner.ScannedPage
import com.example.scanner.ScannerExportFormat
import com.example.scanner.ScannerPdfEngine
import com.example.ui.components.CandyComicSpark
import com.example.ui.components.CandyFluidChipItem
import com.example.ui.components.CandyFluidChipRow
import com.example.ui.components.CandyIconButton
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyPillButton
import com.example.ui.components.CandyShadowSurface
import com.example.ui.components.elasticVerticalScroll
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.ShadowPinkColor

/**
 * Stage D: Export, Rename, Save to Device (SAF), and Native Android Share Sheet screen.
 * Supports fixed-A4 PDF, JPG, and PNG exports (both complete documents and individual pages).
 */
@Composable
fun ScannerExportView(
    pages: List<ScannedPage>,
    documentName: String,
    exportFormat: ScannerExportFormat,
    makeSearchablePdf: Boolean = false,
    preparedExport: PreparedExportResult?,
    statusMessage: String?,
    onBack: () -> Unit,
    onDocumentNameChange: (String) -> Unit,
    onExportFormatChange: (ScannerExportFormat) -> Unit,
    onMakeSearchablePdfChange: (Boolean) -> Unit = {},
    onSaveToDevice: () -> Unit,
    onShareDocument: () -> Unit,
    onShareIndividualPage: (String) -> Unit,
    onStartNewScan: () -> Unit
) {
    val colors = FlippTheme.colors
    val previewExtension = when {
        exportFormat == ScannerExportFormat.PDF -> "pdf"
        pages.size > 1 -> "zip"
        else -> exportFormat.extension
    }
    val previewFileName = ScannerPdfEngine.buildExportFileName(documentName, previewExtension)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .testTag("scanner_export_screen")
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = FlippSpacing.PageMargin, vertical = FlippSpacing.GutterSm),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CandyIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back to document review",
                onClick = onBack,
                testTag = "export_back_button"
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXs)
            ) {
                Text(
                    text = "Export & Share",
                    style = FlippTheme.typography.headlineMd,
                    color = MaterialTheme.colorScheme.onSurface
                )
                CandyComicSpark()
            }
            Spacer(modifier = Modifier.size(48.dp))
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .elasticVerticalScroll(rememberScrollState())
                    .padding(horizontal = FlippSpacing.PageMargin, vertical = FlippSpacing.GutterSm),
                verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterLg)
            ) {
                // Document Summary Card
                CandyShadowSurface(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = colors.candyLavender,
                    borderColor = MaterialTheme.colorScheme.outline,
                    shadowColor = colors.shadow,
                    shadowOffset = FlippShadow.Md,
                    shape = RoundedCornerShape(FlippRadius.Lg)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterLg),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(FlippRadius.Default))
                                .background(colors.candyYellow)
                                .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(FlippRadius.Default)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = CandyIcons.DocumentScanner,
                                contentDescription = null,
                                tint = colors.onCandyYellow,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = previewFileName,
                                style = FlippTheme.typography.titleLg,
                                color = colors.onCandyLavender
                            )
                            val detail = buildString {
                                append("${pages.size} ${if (pages.size == 1) "page" else "pages"}")
                                if (exportFormat == ScannerExportFormat.PDF) {
                                    append(" • Fixed A4 • Aspect Preserved")
                                    if (makeSearchablePdf) {
                                        append(" • Searchable OCR")
                                    }
                                } else if (pages.size > 1) {
                                    append(" • Individual ${exportFormat.extension.uppercase()} files")
                                }
                                preparedExport?.takeIf { it.primaryFile.isFile && it.primaryFile.length() > 0L }?.let {
                                    append(" • ${FileUtils.formatFileSize(it.primaryFile.length())}")
                                }
                            }
                            Text(
                                text = detail,
                                style = FlippTheme.typography.monoSm,
                                color = colors.onCandyLavender
                            )
                        }
                    }
                }

                // Filename Input Card
                CandyShadowSurface(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = colors.surfaceContainerLowest,
                    borderColor = MaterialTheme.colorScheme.outline,
                    shadowColor = colors.shadow,
                    shadowOffset = FlippShadow.Sm,
                    shape = RoundedCornerShape(FlippRadius.Md)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterMd),
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                    ) {
                        Text(
                            text = "File Name",
                            style = FlippTheme.typography.labelLg,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .sizeIn(minHeight = 48.dp)
                                .clip(RoundedCornerShape(FlippRadius.Default))
                                .background(colors.surfaceContainerLow)
                                .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(FlippRadius.Default))
                                .padding(horizontal = FlippSpacing.GutterMd, vertical = 12.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            BasicTextField(
                                value = documentName,
                                onValueChange = onDocumentNameChange,
                                singleLine = true,
                                textStyle = FlippTheme.typography.bodyLg.copy(color = MaterialTheme.colorScheme.onSurface),
                                cursorBrush = SolidColor(ShadowPinkColor),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("export_filename_input")
                                    .semantics { contentDescription = "Document export filename" }
                            )
                        }
                    }
                }

                // Format Picker Card
                CandyShadowSurface(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = colors.surfaceContainerLowest,
                    borderColor = MaterialTheme.colorScheme.outline,
                    shadowColor = colors.shadow,
                    shadowOffset = FlippShadow.Sm,
                    shape = RoundedCornerShape(FlippRadius.Md)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterMd),
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                    ) {
                        Text(
                            text = "Export Format",
                            style = FlippTheme.typography.labelLg,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val formatItems = ScannerExportFormat.entries.map { format ->
                            CandyFluidChipItem(
                                label = format.label,
                                testTag = "export_format_${format.name.lowercase()}"
                            )
                        }
                        CandyFluidChipRow(
                            items = formatItems,
                            selectedIndex = ScannerExportFormat.entries.indexOf(exportFormat).coerceAtLeast(0),
                            onSelect = { index -> onExportFormatChange(ScannerExportFormat.entries[index]) },
                            equalWidth = true,
                            rowTestTag = "export_format_fluid_row"
                        )
                        Text(
                            text = when (exportFormat) {
                                ScannerExportFormat.PDF ->
                                    "Combines all pages onto standard A4 sheets while preserving each page's exact proportions and freehand annotations."
                                ScannerExportFormat.JPG ->
                                    "Exports crisp compressed JPG images. Sharing sends every page directly; saving packages multi-page sets as a ZIP."
                                ScannerExportFormat.PNG ->
                                    "Exports lossless PNG images. Sharing sends every page directly; saving packages multi-page sets as a ZIP."
                            },
                            style = FlippTheme.typography.bodyMd,
                            color = colors.onSurfaceVariant
                        )

                        if (exportFormat == ScannerExportFormat.PDF) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(FlippRadius.Default))
                                    .background(colors.surfaceContainerLow)
                                    .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(FlippRadius.Default))
                                    .padding(horizontal = FlippSpacing.GutterMd, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.scanner_searchable_ocr_title),
                                        style = FlippTheme.typography.titleMd,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = stringResource(R.string.scanner_searchable_ocr_subtitle),
                                        style = FlippTheme.typography.bodyMd,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = makeSearchablePdf,
                                    onCheckedChange = onMakeSearchablePdfChange,
                                    modifier = Modifier
                                        .testTag("scanner_searchable_pdf_toggle")
                                        .semantics { contentDescription = "Make PDF searchable with offline OCR" },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = colors.onCandyMint,
                                        checkedTrackColor = colors.candyMint,
                                        checkedBorderColor = MaterialTheme.colorScheme.outline,
                                        uncheckedThumbColor = MaterialTheme.colorScheme.onSurface,
                                        uncheckedTrackColor = colors.surfaceContainer,
                                        uncheckedBorderColor = MaterialTheme.colorScheme.outline
                                    )
                                )
                            }
                        }
                    }
                }

                if (!statusMessage.isNullOrBlank()) {
                    CandyShadowSurface(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = colors.candyMint,
                        borderColor = MaterialTheme.colorScheme.outline,
                        shadowColor = colors.shadow,
                        shadowOffset = FlippShadow.Sm,
                        shape = RoundedCornerShape(FlippRadius.Md)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(FlippSpacing.GutterMd),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = colors.onCandyMint
                            )
                            Text(
                                text = statusMessage,
                                style = FlippTheme.typography.titleMd,
                                color = colors.onCandyMint
                            )
                        }
                    }
                }

                // Primary Save & Share CTAs
                Column(verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)) {
                    CandyPillButton(
                        text = if (exportFormat == ScannerExportFormat.PDF) {
                            "Save PDF to Device"
                        } else if (pages.size > 1) {
                            "Save Images (ZIP) to Device"
                        } else {
                            "Save Image to Device"
                        },
                        onClick = onSaveToDevice,
                        containerColor = colors.candyYellow,
                        contentColor = colors.onCandyYellow,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "export_save_device_button"
                    )

                    CandyPillButton(
                        text = if (exportFormat == ScannerExportFormat.PDF) {
                            "Share PDF"
                        } else {
                            "Share ${pages.size} ${if (pages.size == 1) "Image" else "Images"}"
                        },
                        leadingIcon = Icons.Rounded.Share,
                        onClick = onShareDocument,
                        containerColor = colors.candyPink,
                        contentColor = colors.onCandyPink,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "export_share_button"
                    )
                }

                // Individual Page Quick Share
                if (pages.size > 1) {
                    CandyShadowSurface(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = colors.surfaceContainerLow,
                        borderColor = MaterialTheme.colorScheme.outline,
                        shadowColor = colors.shadow,
                        shadowOffset = FlippShadow.Sm,
                        shape = RoundedCornerShape(FlippRadius.Md)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(FlippSpacing.GutterMd),
                            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                        ) {
                            Text(
                                text = "Share Individual Pages",
                                style = FlippTheme.typography.labelLg,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            pages.forEachIndexed { idx, page ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Page ${idx + 1} • ${page.sourceLabel}",
                                        style = FlippTheme.typography.bodyMd,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    CandyPillButton(
                                        text = "Share",
                                        leadingIcon = Icons.Rounded.Share,
                                        onClick = { onShareIndividualPage(page.id) },
                                        containerColor = colors.surfaceContainerLowest,
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                        visualHeight = 36.dp,
                                        testTag = "export_share_single_page_${idx + 1}"
                                    )
                                }
                            }
                        }
                    }
                }

                CandyPillButton(
                    text = "Start New Scan Session",
                    leadingIcon = CandyIcons.CameraAlt,
                    onClick = onStartNewScan,
                    containerColor = colors.surfaceContainerLow,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "export_new_session_button"
                )

                Spacer(modifier = Modifier.height(FlippSpacing.GutterMd))
            }
        }
    }
}
