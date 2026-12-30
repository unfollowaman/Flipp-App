package com.example

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.components.StitchInfoCallout
import com.example.ui.theme.CandyCoral
import com.example.ui.theme.CandyMint
import com.example.ui.theme.CandyPink
import com.example.ui.theme.CandyYellow
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import com.example.ui.theme.LightSurfaceContainerLow

internal fun DrawScope.drawEditableContentOverlays(
    viewport: PageViewport,
    textBlocks: List<PdfEditableTextBlock>,
    contentOps: List<PdfContentOperation>,
    selectedBlockId: String?,
    insertPosition: PagePoint?,
    highlightDetectedBlocks: Boolean
) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
    if (highlightDetectedBlocks) {
        for (block in textBlocks) {
            val tl = viewport.pageToScreen(PagePoint(block.bounds.left, block.bounds.top))
            val br = viewport.pageToScreen(PagePoint(block.bounds.right, block.bounds.bottom))
            val isSelected = block.id == selectedBlockId
            val borderColor = if (isSelected) Color(0xFF1D4ED8) else Color(0xFF1D4ED8).copy(alpha = 0.42f)
            drawRect(
                color = if (isSelected) Color(0x221D4ED8) else Color.Transparent,
                topLeft = Offset(tl.x, tl.y),
                size = Size((br.x - tl.x).coerceAtLeast(4f), (br.y - tl.y).coerceAtLeast(4f))
            )
            drawRect(
                color = borderColor,
                topLeft = Offset(tl.x, tl.y),
                size = Size((br.x - tl.x).coerceAtLeast(4f), (br.y - tl.y).coerceAtLeast(4f)),
                style = Stroke(width = if (isSelected) 3f else 1.5f, pathEffect = if (isSelected) null else dash)
            )
        }
    }

    for (op in contentOps) {
        when (op) {
            is PdfContentOperation.DeleteText -> {
                val tl = viewport.pageToScreen(PagePoint(op.originalBounds.left, op.originalBounds.top))
                val br = viewport.pageToScreen(PagePoint(op.originalBounds.right, op.originalBounds.bottom))
                drawRect(
                    color = Color(0x44D92D20),
                    topLeft = Offset(tl.x, tl.y),
                    size = Size((br.x - tl.x).coerceAtLeast(4f), (br.y - tl.y).coerceAtLeast(4f))
                )
                val midY = (tl.y + br.y) * 0.5f
                drawLine(Color(0xFFD92D20), Offset(tl.x, midY), Offset(br.x, midY), strokeWidth = 3f)
            }
            is PdfContentOperation.ReplaceText -> {
                val tl = viewport.pageToScreen(PagePoint(op.originalBounds.left, op.originalBounds.top))
                val br = viewport.pageToScreen(PagePoint(op.originalBounds.right, op.originalBounds.bottom))
                drawRect(
                    color = Color(0x40FFE01B),
                    topLeft = Offset(tl.x, tl.y),
                    size = Size((br.x - tl.x).coerceAtLeast(4f), (br.y - tl.y).coerceAtLeast(4f))
                )
                drawRect(
                    color = Color(0xFFB45309),
                    topLeft = Offset(tl.x, tl.y),
                    size = Size((br.x - tl.x).coerceAtLeast(4f), (br.y - tl.y).coerceAtLeast(4f)),
                    style = Stroke(width = 2.5f)
                )
            }
            is PdfContentOperation.InsertText -> {
                val pt = viewport.pageToScreen(op.position)
                drawCircle(color = Color(0xFF128047), radius = 7f, center = Offset(pt.x, pt.y))
                drawRect(
                    color = Color(0x336BE689),
                    topLeft = Offset(pt.x, pt.y),
                    size = Size(viewport.width * 0.28f, (op.fontSizePt * 1.4f).coerceAtLeast(18f)),
                    style = Stroke(width = 2f)
                )
            }
        }
    }

    if (insertPosition != null) {
        val pt = viewport.pageToScreen(insertPosition)
        drawCircle(color = Color(0xFF1D4ED8), radius = 9f, center = Offset(pt.x, pt.y))
        drawCircle(color = Color.White, radius = 4f, center = Offset(pt.x, pt.y))
    }
}

internal fun DrawScope.drawRedactionPreviewBoxes(
    viewport: PageViewport,
    redactions: List<PdfRedactionRegion>,
    activeStart: PagePoint?,
    activeEnd: PagePoint?
) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f)
    fun drawBox(rect: PdfNormalizedRect, active: Boolean) {
        val n = rect.normalized()
        val tl = viewport.pageToScreen(PagePoint(n.left, n.top))
        val br = viewport.pageToScreen(PagePoint(n.right, n.bottom))
        val w = (br.x - tl.x).coerceAtLeast(2f)
        val h = (br.y - tl.y).coerceAtLeast(2f)
        drawRect(
            color = Color(0x88111111),
            topLeft = Offset(tl.x, tl.y),
            size = Size(w, h)
        )
        drawRect(
            color = if (active) CandyCoral else Color(0xFFD92D20),
            topLeft = Offset(tl.x, tl.y),
            size = Size(w, h),
            style = Stroke(width = 3f, pathEffect = dash)
        )
    }

    redactions.forEach { drawBox(it.bounds, active = false) }
    if (activeStart != null && activeEnd != null) {
        drawBox(
            PdfNormalizedRect(activeStart.x, activeStart.y, activeEnd.x, activeEnd.y),
            active = true
        )
    }
}

@Composable
internal fun EditContentOptionsPanel(
    inspection: PdfPageInspectionResult?,
    isInspecting: Boolean,
    selectedBlock: PdfEditableTextBlock?,
    editingText: String,
    onEditingTextChange: (String) -> Unit,
    onApplyReplace: (PdfEditableTextBlock, String) -> Unit,
    onDeleteBlock: (PdfEditableTextBlock) -> Unit,
    onRevertBlock: (PdfEditableTextBlock) -> Unit,
    hasPendingBlockOp: Boolean,
    insertMode: Boolean,
    onToggleInsertMode: (Boolean) -> Unit,
    insertPosition: PagePoint?,
    insertTextValue: String,
    onInsertTextValueChange: (String) -> Unit,
    insertFontSizePt: Float,
    onInsertFontSizeChange: (Float) -> Unit,
    insertBold: Boolean,
    onToggleInsertBold: () -> Unit,
    onConfirmInsertText: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = FlippSpacing.MinTouchTarget)
                    .clip(CircleShape)
                    .background(if (!insertMode) CandyYellow else FlippTheme.colors.surfaceContainerLow)
                    .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable(role = Role.Button) { onToggleInsertMode(false) }
                    .testTag("edit_pdf_select_existing_text_toggle"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Edit Existing Text",
                    style = FlippTheme.typography.labelMd,
                    color = if (!insertMode) InkColor else MaterialTheme.colorScheme.onSurface
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = FlippSpacing.MinTouchTarget)
                    .clip(CircleShape)
                    .background(if (insertMode) CandyMint else FlippTheme.colors.surfaceContainerLow)
                    .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable(role = Role.Button) { onToggleInsertMode(true) }
                    .testTag("edit_pdf_add_native_text_toggle"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Insert New Text",
                    style = FlippTheme.typography.labelMd,
                    color = if (insertMode) InkColor else MaterialTheme.colorScheme.onSurface
                )
            }
        }

        if (!insertMode) {
            when {
                isInspecting -> {
                    Text(
                        text = "Inspecting existing PDF text blocks on this page...",
                        style = FlippTheme.typography.bodyMd,
                        color = FlippTheme.colors.onSurfaceVariant
                    )
                }
                inspection?.isLikelyScannedOrVectorOnly == true -> {
                    StitchInfoCallout(
                        text = inspection.limitationNotice
                            ?: "No selectable native PDF text detected on this page."
                    )
                }
                selectedBlock == null -> {
                    val count = inspection?.textBlocks?.size ?: 0
                    Text(
                        text = if (count > 0) {
                            "Tap any blue-outlined text block on the page ($count detected) to modify or delete it."
                        } else {
                            "Tap a text block on the page to edit or delete existing PDF content."
                        },
                        style = FlippTheme.typography.bodyMd,
                        color = FlippTheme.colors.onSurfaceVariant
                    )
                }
                else -> {
                    Text(
                        text = "Selected text (${selectedBlock.fontSizePt.toInt()}pt${if (selectedBlock.isBold) " Bold" else ""})",
                        style = FlippTheme.typography.labelMd,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (selectedBlock.editability == PdfTextBlockEditability.LIMITED_FONT_ENCODING) {
                        Text(
                            text = "Subset font detected (${selectedBlock.fontName}); replacement will use embedded offline Unicode typography.",
                            style = FlippTheme.typography.bodyMd,
                            color = FlippTheme.colors.onSurfaceVariant
                        )
                    }
                    OutlinedTextField(
                        value = editingText,
                        onValueChange = onEditingTextChange,
                        singleLine = false,
                        maxLines = 3,
                        shape = RoundedCornerShape(FlippRadius.Xl),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_pdf_content_text_input")
                            .semantics { contentDescription = "Replacement PDF text" },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = FlippTheme.colors.surfaceContainerLow,
                            unfocusedContainerColor = FlippTheme.colors.surfaceContainerLow,
                            focusedBorderColor = MaterialTheme.colorScheme.outline,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                        )
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onApplyReplace(selectedBlock, editingText) },
                            enabled = editingText.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = FlippSpacing.MinTouchTarget)
                                .testTag("edit_pdf_apply_text_edit"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CandyYellow,
                                contentColor = InkColor
                            )
                        ) {
                            Text("Replace", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = { onDeleteBlock(selectedBlock) },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = FlippSpacing.MinTouchTarget)
                                .testTag("edit_pdf_delete_text_block")
                        ) {
                            Text("Delete", color = Color(0xFFD92D20), fontWeight = FontWeight.Bold)
                        }
                    }
                    if (hasPendingBlockOp) {
                        OutlinedButton(
                            onClick = { onRevertBlock(selectedBlock) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = FlippSpacing.MinTouchTarget)
                                .testTag("edit_pdf_revert_text_block")
                        ) {
                            Text("Restore Original Block")
                        }
                    }
                }
            }
        } else {
            Text(
                text = if (insertPosition == null) {
                    "Tap anywhere on the page to set insertion position, or insert near top-left."
                } else {
                    "Tap point selected — type text to embed directly into the PDF."
                },
                style = FlippTheme.typography.bodyMd,
                color = FlippTheme.colors.onSurfaceVariant
            )
            OutlinedTextField(
                value = insertTextValue,
                onValueChange = onInsertTextValueChange,
                placeholder = { Text("Enter native PDF text...") },
                singleLine = false,
                maxLines = 3,
                shape = RoundedCornerShape(FlippRadius.Xl),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_pdf_insert_text_input")
                    .semantics { contentDescription = "New native PDF text" },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = FlippTheme.colors.surfaceContainerLow,
                    unfocusedContainerColor = FlippTheme.colors.surfaceContainerLow,
                    focusedBorderColor = MaterialTheme.colorScheme.outline,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                )
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(11f to "11pt", 14f to "14pt", 18f to "18pt").forEach { (sz, label) ->
                    val active = insertFontSizePt == sz
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = FlippSpacing.MinTouchTarget)
                            .clip(CircleShape)
                            .background(if (active) CandyYellow else FlippTheme.colors.surfaceContainerLow)
                            .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape)
                            .clickable(role = Role.RadioButton) { onInsertFontSizeChange(sz) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(label, style = FlippTheme.typography.labelSm, color = if (active) InkColor else MaterialTheme.colorScheme.onSurface)
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = FlippSpacing.MinTouchTarget)
                        .clip(CircleShape)
                        .background(if (insertBold) CandyPink else FlippTheme.colors.surfaceContainerLow)
                        .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape)
                        .clickable(role = Role.Checkbox) { onToggleInsertBold() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Bold", style = FlippTheme.typography.labelSm, color = if (insertBold) InkColor else MaterialTheme.colorScheme.onSurface)
                }
            }
            Button(
                onClick = onConfirmInsertText,
                enabled = insertTextValue.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = FlippSpacing.MinTouchTarget)
                    .testTag("edit_pdf_insert_text_apply"),
                colors = ButtonDefaults.buttonColors(containerColor = CandyMint, contentColor = InkColor)
            ) {
                Text("Add Text to Page", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun RedactOptionsPanel(
    pageRedactionCount: Int,
    totalRedactionCount: Int,
    onClearPageRedactions: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "Permanent Redaction ($pageRedactionCount on page • $totalRedactionCount total)",
            style = FlippTheme.typography.labelMd,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "Drag across sensitive text, numbers, or images to mark temporary redaction previews. Tap any marked box to remove it before exporting.",
            style = FlippTheme.typography.bodyMd,
            color = FlippTheme.colors.onSurfaceVariant
        )
        StitchInfoCallout(
            text = "Previews stay reversible until export. Applying permanent redaction strips underlying PDF text glyphs, zeros image pixels, removes overlapping annotations, and cleans document metadata into a new PDF."
        )
        if (pageRedactionCount > 0) {
            OutlinedButton(
                onClick = onClearPageRedactions,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = FlippSpacing.MinTouchTarget)
                    .testTag("edit_pdf_clear_page_redactions")
            ) {
                Text("Clear Redactions on This Page", color = Color(0xFFD92D20), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun PermanentRedactionConfirmationDialog(
    totalRedactionCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("edit_pdf_redact_confirm_dialog"),
        title = {
            Text(
                text = "Apply Permanent Redaction?",
                style = FlippTheme.typography.titleLg,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Text(
                text = "You are about to permanently redact $totalRedactionCount region(s). Underlying PDF text characters, raster image pixels, overlapping annotations, and identifying metadata will be permanently erased in the new exported PDF. Your original file will not be modified, and exported redactions cannot be reversed.",
                style = FlippTheme.typography.bodyMd,
                color = FlippTheme.colors.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier
                    .defaultMinSize(minHeight = FlippSpacing.MinTouchTarget)
                    .testTag("edit_pdf_redact_confirm_apply"),
                colors = ButtonDefaults.buttonColors(containerColor = CandyCoral, contentColor = Color.White)
            ) {
                Text("Redact & Export PDF", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier
                    .defaultMinSize(minHeight = FlippSpacing.MinTouchTarget)
                    .testTag("edit_pdf_redact_confirm_cancel")
            ) {
                Text("Cancel")
            }
        }
    )
}
