package com.example

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyShadowSurface
import com.example.ui.components.StitchConfigCard
import com.example.ui.theme.CandyBlue
import com.example.ui.theme.CandyCoral
import com.example.ui.theme.CandyMint
import com.example.ui.theme.CandyPink
import com.example.ui.theme.CandyYellow
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor

internal enum class EditToolMode(
    val label: String,
    val icon: ImageVector,
    val badgeColor: Color
) {
    EDIT_CONTENT("Edit Text", CandyIcons.TextSnippet, CandyMint),
    REDACT("Redact", CandyIcons.VisibilityOff, CandyCoral),
    TEXT("Text", CandyIcons.TextFields, CandyYellow),
    HIGHLIGHT("Highlight", CandyIcons.Highlight, CandyPink),
    DRAW("Draw", CandyIcons.Draw, CandyBlue),
    SHAPE("Shape", CandyIcons.Shapes, CandyMint)
}

@Composable
internal fun EditToolSelectorGrid(
    editorMode: EditToolMode,
    onSelectMode: (EditToolMode) -> Unit
) {
    val rows = remember { EditToolMode.entries.chunked(3) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Tools",
            style = FlippTheme.typography.titleLg,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() }
        )
        rows.forEach { rowModes ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowModes.forEach { mode ->
                    val colors = FlippTheme.colors
                    val selected = editorMode == mode
                    val resolvedBadge = colors.resolveCandyColor(mode.badgeColor)
                    val tileInteraction = remember { MutableInteractionSource() }
                    CandyShadowSurface(
                        modifier = Modifier
                            .weight(1f)
                            .testTag("edit_tool_${mode.name.lowercase()}")
                            .selectable(
                                selected = selected,
                                interactionSource = tileInteraction,
                                indication = null,
                                role = Role.RadioButton,
                                onClick = { onSelectMode(mode) }
                            ),
                        containerColor = if (selected) colors.candyYellow else colors.surfaceContainerLowest,
                        shadowOffset = FlippShadow.Sm,
                        shape = RoundedCornerShape(FlippRadius.Xl),
                        pressIndicationSource = tileInteraction
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 70.dp)
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .background(
                                        if (selected) colors.surfaceContainerLowest else resolvedBadge,
                                        CircleShape
                                    )
                                    .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = mode.icon,
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.onSurface else colors.onCandyColor(resolvedBadge),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = mode.label,
                                style = FlippTheme.typography.labelSm,
                                color = if (selected) colors.onCandyYellow else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun EditPdfToolOptionsCard(
    editorMode: EditToolMode,
    currentPageIndex: Int,
    annotationState: EditPdfAnnotationViewModel,
    currentInspection: PdfPageInspectionResult?,
    isInspectingPage: Boolean,
    selectedTextBlockId: String?,
    editingBlockText: String,
    onEditingBlockTextChange: (String) -> Unit,
    currentPageContentOps: List<PdfContentOperation>,
    currentPageRedactions: List<PdfRedactionRegion>,
    insertNativeMode: Boolean,
    onToggleInsertMode: (Boolean) -> Unit,
    insertPosition: PagePoint?,
    onClearInsertPosition: () -> Unit,
    insertTextValue: String,
    onInsertTextValueChange: (String) -> Unit,
    insertFontSizePt: Float,
    onInsertFontSizeChange: (Float) -> Unit,
    insertBold: Boolean,
    onToggleInsertBold: () -> Unit,
    currentTextAnnotation: PdfTextAnnotation?,
    textNoteColorArgb: Int,
    onTextNoteColorSelect: (Int) -> Unit,
    highlightColorArgb: Int,
    onHighlightColorSelect: (Int) -> Unit,
    drawColorArgb: Int,
    onDrawColorSelect: (Int) -> Unit,
    selectedShapeKind: PdfShapeKind,
    onSelectShapeKind: (PdfShapeKind) -> Unit,
    shapeColorArgb: Int,
    onShapeColorSelect: (Int) -> Unit,
    strokeTier: Int,
    onStrokeTierSelect: (Int) -> Unit
) {
    StitchConfigCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(FlippSpacing.GutterMd),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (editorMode) {
                EditToolMode.EDIT_CONTENT -> {
                    val selectedBlock = currentInspection?.textBlocks
                        ?.firstOrNull { it.id == selectedTextBlockId }
                    val hasBlockOp = selectedBlock != null && currentPageContentOps.any {
                        (it is PdfContentOperation.ReplaceText && it.blockId == selectedBlock.id) ||
                            (it is PdfContentOperation.DeleteText && it.blockId == selectedBlock.id)
                    }
                    EditContentOptionsPanel(
                        inspection = currentInspection,
                        isInspecting = isInspectingPage,
                        selectedBlock = selectedBlock,
                        editingText = editingBlockText,
                        onEditingTextChange = onEditingBlockTextChange,
                        onApplyReplace = { block, newText ->
                            annotationState.upsertContentOperation(
                                currentPageIndex,
                                PdfContentOperation.ReplaceText(
                                    pageNumber = currentPageIndex,
                                    blockId = block.id,
                                    originalBounds = block.bounds,
                                    baselineNormY = block.baselineNormY,
                                    originalText = block.text,
                                    newText = newText.trim(),
                                    fontSizePt = block.fontSizePt,
                                    isBold = block.isBold,
                                    isItalic = block.isItalic,
                                    colorArgb = block.colorArgb
                                )
                            )
                        },
                        onDeleteBlock = { block ->
                            annotationState.upsertContentOperation(
                                currentPageIndex,
                                PdfContentOperation.DeleteText(
                                    pageNumber = currentPageIndex,
                                    blockId = block.id,
                                    originalBounds = block.bounds,
                                    originalText = block.text
                                )
                            )
                        },
                        onRevertBlock = { block ->
                            annotationState.revertBlockContentOp(currentPageIndex, block.id)
                            onEditingBlockTextChange(block.text)
                        },
                        hasPendingBlockOp = hasBlockOp,
                        insertMode = insertNativeMode,
                        onToggleInsertMode = onToggleInsertMode,
                        insertPosition = insertPosition,
                        insertTextValue = insertTextValue,
                        onInsertTextValueChange = onInsertTextValueChange,
                        insertFontSizePt = insertFontSizePt,
                        onInsertFontSizeChange = onInsertFontSizeChange,
                        insertBold = insertBold,
                        onToggleInsertBold = onToggleInsertBold,
                        onConfirmInsertText = {
                            val clean = insertTextValue.trim()
                            if (clean.isNotEmpty()) {
                                val pos = insertPosition ?: PagePoint(0.10f, 0.14f)
                                annotationState.upsertContentOperation(
                                    currentPageIndex,
                                    PdfContentOperation.InsertText(
                                        pageNumber = currentPageIndex,
                                        position = pos,
                                        text = clean,
                                        fontSizePt = insertFontSizePt,
                                        isBold = insertBold,
                                        isItalic = false,
                                        colorArgb = InkColor.toArgb()
                                    )
                                )
                                onInsertTextValueChange("")
                                onClearInsertPosition()
                            }
                        }
                    )
                }

                EditToolMode.REDACT -> {
                    RedactOptionsPanel(
                        pageRedactionCount = currentPageRedactions.size,
                        totalRedactionCount = annotationState.totalRedactionCount,
                        onClearPageRedactions = { annotationState.clearPageRedactions(currentPageIndex) }
                    )
                }

                EditToolMode.TEXT -> {
                    Text(
                        text = "Text note (drag on page to position)",
                        style = FlippTheme.typography.labelMd,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedTextField(
                        value = currentTextAnnotation?.text.orEmpty(),
                        onValueChange = { value ->
                            annotationState.updatePage(currentPageIndex, recordHistory = true) { page ->
                                val updatedText = if (value.isBlank()) {
                                    null
                                } else {
                                    page.text?.copy(text = value) ?: PdfTextAnnotation(
                                        text = value,
                                        position = PagePoint(0.10f, 0.12f),
                                        colorArgb = textNoteColorArgb,
                                        fontSize = DEFAULT_TEXT_FONT_SIZE_RATIO
                                    )
                                }
                                page.copy(text = updatedText)
                            }
                        },
                        placeholder = {
                            Text(
                                text = "Check Clause 4...",
                                style = FlippTheme.typography.bodyLg
                            )
                        },
                        singleLine = false,
                        maxLines = 4,
                        shape = RoundedCornerShape(FlippRadius.Xl),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_pdf_text_note_input")
                            .semantics { contentDescription = "Annotation text" },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = FlippTheme.colors.surfaceContainerLow,
                            unfocusedContainerColor = FlippTheme.colors.surfaceContainerLow,
                            focusedBorderColor = MaterialTheme.colorScheme.outline,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                        )
                    )
                    SwatchPickerRow(
                        label = "Text color",
                        swatches = listOf(
                            "Red" to Color(0xFFD92D20),
                            "Ink" to InkColor,
                            "Blue" to Color(0xFF1D4ED8),
                            "Green" to Color(0xFF128047)
                        ),
                        selectedArgb = textNoteColorArgb,
                        onSelect = { argb ->
                            onTextNoteColorSelect(argb)
                            if (currentTextAnnotation != null) {
                                annotationState.updatePage(currentPageIndex, recordHistory = true) { page ->
                                    page.copy(text = page.text?.copy(colorArgb = argb))
                                }
                            }
                        }
                    )
                }

                EditToolMode.HIGHLIGHT -> {
                    SwatchPickerRow(
                        label = "Highlighter ink",
                        swatches = listOf(
                            "Yellow" to Color(0x73FFE01B),
                            "Pink" to Color(0x73FF7DB1),
                            "Mint" to Color(0x736BE689),
                            "Blue" to Color(0x7385C7F2)
                        ),
                        selectedArgb = highlightColorArgb,
                        onSelect = onHighlightColorSelect
                    )
                    StrokeWidthSelectorRow(
                        selectedTier = strokeTier,
                        onSelectTier = onStrokeTierSelect
                    )
                }

                EditToolMode.DRAW -> {
                    SwatchPickerRow(
                        label = "Pen ink",
                        swatches = listOf(
                            "Ink" to InkColor,
                            "Red" to Color(0xFFD92D20),
                            "Blue" to Color(0xFF1D4ED8),
                            "Green" to Color(0xFF128047)
                        ),
                        selectedArgb = drawColorArgb,
                        onSelect = onDrawColorSelect
                    )
                    StrokeWidthSelectorRow(
                        selectedTier = strokeTier,
                        onSelectTier = onStrokeTierSelect
                    )
                }

                EditToolMode.SHAPE -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val colors = FlippTheme.colors
                        PdfShapeKind.entries.forEach { kind ->
                            val selected = selectedShapeKind == kind
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = FlippSpacing.MinTouchTarget)
                                    .clip(CircleShape)
                                    .background(if (selected) colors.candyMint else colors.surfaceContainerLow)
                                    .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape)
                                    .selectable(
                                        selected = selected,
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = ripple(),
                                        role = Role.RadioButton,
                                        onClick = { onSelectShapeKind(kind) }
                                    )
                                    .testTag("edit_shape_${kind.name.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = kind.label,
                                    style = FlippTheme.typography.labelMd,
                                    color = if (selected) colors.onCandyMint else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    SwatchPickerRow(
                        label = "Shape color",
                        swatches = listOf(
                            "Red" to Color(0xFFD92D20),
                            "Ink" to InkColor,
                            "Blue" to Color(0xFF1D4ED8),
                            "Green" to Color(0xFF128047)
                        ),
                        selectedArgb = shapeColorArgb,
                        onSelect = onShapeColorSelect
                    )
                    StrokeWidthSelectorRow(
                        selectedTier = strokeTier,
                        onSelectTier = onStrokeTierSelect
                    )
                }
            }
        }
    }
}

@Composable
internal fun SwatchPickerRow(
    label: String,
    swatches: List<Pair<String, Color>>,
    selectedArgb: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = FlippTheme.typography.labelMd,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            swatches.forEach { (name, color) ->
                val argb = color.toArgb()
                val isSelected = selectedArgb == argb
                Box(
                    modifier = Modifier
                        .sizeIn(
                            minWidth = FlippSpacing.MinTouchTarget,
                            minHeight = FlippSpacing.MinTouchTarget
                        )
                        .clip(CircleShape)
                        .testTag("edit_swatch_${name.lowercase()}")
                        .selectable(
                            selected = isSelected,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(bounded = false, radius = 24.dp),
                            role = Role.RadioButton,
                            onClick = { onSelect(argb) }
                        )
                        .semantics { contentDescription = "$label $name" },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(color, CircleShape)
                            .border(
                                width = if (isSelected) 3.dp else 1.5.dp,
                                color = MaterialTheme.colorScheme.outline,
                                shape = CircleShape
                            )
                    )
                }
            }
        }
    }
}

@Composable
internal fun StrokeWidthSelectorRow(
    selectedTier: Int,
    onSelectTier: (Int) -> Unit
) {
    val tiers = listOf("Fine", "Medium", "Bold")
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Stroke",
            style = FlippTheme.typography.labelMd,
            color = MaterialTheme.colorScheme.onSurface
        )
        val colors = FlippTheme.colors
        tiers.forEachIndexed { tier, label ->
            val selected = selectedTier == tier
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = FlippSpacing.MinTouchTarget)
                    .clip(CircleShape)
                    .background(if (selected) colors.candyYellow else colors.surfaceContainerLow)
                    .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape)
                    .selectable(
                        selected = selected,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(),
                        role = Role.RadioButton,
                        onClick = { onSelectTier(tier) }
                    )
                    .testTag("edit_stroke_${label.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = FlippTheme.typography.labelSm,
                    color = if (selected) colors.onCandyYellow else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
