package com.example.scanner.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.PagePoint
import com.example.PageViewport
import com.example.PdfStroke
import com.example.scanner.AnnotationTool
import com.example.scanner.ScannedPage
import com.example.scanner.ScannerPenPalette
import com.example.ui.components.CandyFluidChipItem
import com.example.ui.components.CandyFluidChipRow
import com.example.ui.components.CandyIconButton
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyPillButton
import com.example.ui.components.CandyShadowSurface
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import kotlin.math.roundToInt

/**
 * Freehand PDF & Scanned Page Annotation Canvas.
 * Scope strictly matches specification: Freehand Pen, Adjustable Stroke Size, Adjustable Pen Color,
 * Eraser, Undo, Redo — with exact page-relative coordinates matching A4 PDF export.
 */
@Composable
fun PageAnnotateView(
    page: ScannedPage,
    pageBitmap: Bitmap?,
    activeTool: AnnotationTool,
    activeColorArgb: Int,
    activeWidthRatio: Float,
    onBack: () -> Unit,
    onToolSelected: (AnnotationTool) -> Unit,
    onColorSelected: (Int) -> Unit,
    onWidthRatioChanged: (Float) -> Unit,
    onStrokeCompleted: (PdfStroke) -> Unit,
    onEraseAt: (PagePoint) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onClearAll: () -> Unit,
    onDone: () -> Unit
) {
    val colors = FlippTheme.colors
    val activeStrokePoints = remember(page.id) { mutableStateListOf<PagePoint>() }
    val latestTool by rememberUpdatedState(activeTool)
    val latestColor by rememberUpdatedState(activeColorArgb)
    val latestWidth by rememberUpdatedState(activeWidthRatio)
    val latestOnStrokeCompleted by rememberUpdatedState(onStrokeCompleted)
    val latestOnEraseAt by rememberUpdatedState(onEraseAt)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("scanner_annotate_screen")
    ) {
        // Header with Undo / Redo / Done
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
                testTag = "annotate_back_button"
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onUndo,
                    enabled = page.annotations.canUndo,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("annotate_undo_button")
                ) {
                    Icon(
                        imageVector = CandyIcons.Undo,
                        contentDescription = "Undo annotation",
                        tint = if (page.annotations.canUndo) MaterialTheme.colorScheme.onSurface else colors.outlineVariant
                    )
                }
                IconButton(
                    onClick = onRedo,
                    enabled = page.annotations.canRedo,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("annotate_redo_button")
                ) {
                    Icon(
                        imageVector = CandyIcons.Redo,
                        contentDescription = "Redo annotation",
                        tint = if (page.annotations.canRedo) MaterialTheme.colorScheme.onSurface else colors.outlineVariant
                    )
                }
                IconButton(
                    onClick = onClearAll,
                    enabled = page.annotations.hasAnnotations,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("annotate_clear_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Clear all annotations on page",
                        tint = if (page.annotations.hasAnnotations) MaterialTheme.colorScheme.error else colors.outlineVariant
                    )
                }
            }

            CandyPillButton(
                text = "Done",
                onClick = onDone,
                containerColor = colors.candyYellow,
                contentColor = colors.onCandyYellow,
                visualHeight = 40.dp,
                testTag = "annotate_done_button"
            )
        }

        // Interactive Page Surface
        CandyShadowSurface(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = FlippSpacing.PageMargin),
            containerColor = colors.surfaceContainerLow,
            borderColor = MaterialTheme.colorScheme.outline,
            shadowColor = colors.shadow,
            shadowOffset = FlippShadow.Sm,
            shape = RoundedCornerShape(FlippRadius.Lg)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(FlippSpacing.GutterSm)
                    .testTag("annotate_canvas_container"),
                contentAlignment = Alignment.Center
            ) {
                val bmp = pageBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
                if (bmp == null) {
                    Text(
                        text = "Loading page for annotation...",
                        style = FlippTheme.typography.bodyMd,
                        color = colors.onSurfaceVariant
                    )
                } else {
                    val viewport = remember(constraints.maxWidth, constraints.maxHeight, bmp.width, bmp.height) {
                        PageViewport.fit(
                            containerWidth = constraints.maxWidth.toFloat(),
                            containerHeight = constraints.maxHeight.toFloat(),
                            pageWidth = bmp.width.toFloat(),
                            pageHeight = bmp.height.toFloat()
                        )
                    }

                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Page to annotate",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )

                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("annotate_drawing_canvas")
                            .semantics {
                                contentDescription = if (activeTool == AnnotationTool.PEN) {
                                    "Freehand drawing canvas"
                                } else {
                                    "Eraser canvas — tap or drag over strokes to erase"
                                }
                            }
                            .pointerInput(viewport) {
                                detectTapGestures { offset ->
                                    val pt = viewport.screenToPage(offset.x, offset.y) ?: return@detectTapGestures
                                    if (latestTool == AnnotationTool.ERASER) {
                                        latestOnEraseAt(pt)
                                    } else {
                                        latestOnStrokeCompleted(
                                            PdfStroke(
                                                points = listOf(pt),
                                                colorArgb = latestColor,
                                                width = latestWidth
                                            )
                                        )
                                    }
                                }
                            }
                            .pointerInput(viewport) {
                                detectDragGestures(
                                    onDragStart = { offset ->
                                        val pt = viewport.screenToPage(offset.x, offset.y) ?: return@detectDragGestures
                                        if (latestTool == AnnotationTool.ERASER) {
                                            latestOnEraseAt(pt)
                                        } else {
                                            activeStrokePoints.clear()
                                            activeStrokePoints.add(pt)
                                        }
                                    },
                                    onDragEnd = {
                                        if (latestTool == AnnotationTool.PEN && activeStrokePoints.isNotEmpty()) {
                                            latestOnStrokeCompleted(
                                                PdfStroke(
                                                    points = activeStrokePoints.toList(),
                                                    colorArgb = latestColor,
                                                    width = latestWidth
                                                )
                                            )
                                        }
                                        activeStrokePoints.clear()
                                    },
                                    onDragCancel = { activeStrokePoints.clear() },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val pt = viewport.screenToPage(change.position.x, change.position.y)
                                            ?: return@detectDragGestures
                                        if (latestTool == AnnotationTool.ERASER) {
                                            latestOnEraseAt(pt)
                                        } else {
                                            activeStrokePoints.add(pt)
                                        }
                                    }
                                )
                            }
                    ) {
                        clipRect(
                            left = viewport.left,
                            top = viewport.top,
                            right = viewport.right,
                            bottom = viewport.bottom
                        ) {
                            page.annotations.strokes.forEach { stroke ->
                                drawPageStroke(viewport, stroke)
                            }
                            if (activeStrokePoints.isNotEmpty()) {
                                drawPageStroke(
                                    viewport = viewport,
                                    stroke = PdfStroke(
                                        points = activeStrokePoints.toList(),
                                        colorArgb = activeColorArgb,
                                        width = activeWidthRatio
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        // Annotation Toolbar Card
        CandyShadowSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(FlippSpacing.PageMargin),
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
                // Pen vs Eraser toggle
                val annotateToolItems = listOf(
                    CandyFluidChipItem(
                        label = "Pen",
                        selectedColor = colors.candyYellow,
                        selectedContentColor = colors.onCandyYellow,
                        testTag = "annotate_tool_pen"
                    ),
                    CandyFluidChipItem(
                        label = "Eraser",
                        selectedColor = colors.candyCoral,
                        selectedContentColor = colors.onCandyCoral,
                        testTag = "annotate_tool_eraser"
                    )
                )
                CandyFluidChipRow(
                    items = annotateToolItems,
                    selectedIndex = if (activeTool == AnnotationTool.PEN) 0 else 1,
                    onSelect = { index ->
                        onToolSelected(if (index == 0) AnnotationTool.PEN else AnnotationTool.ERASER)
                    },
                    equalWidth = true,
                    rowTestTag = "annotate_tool_fluid_row"
                )

                // Color Swatches
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ScannerPenPalette.colors.forEach { (label, colorArgb) ->
                        val isSelected = activeTool == AnnotationTool.PEN && activeColorArgb == colorArgb
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("annotate_color_${label.lowercase()}")
                                .selectable(
                                    selected = isSelected,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(bounded = false, radius = 24.dp),
                                    role = Role.RadioButton,
                                    onClick = { onColorSelected(colorArgb) }
                                )
                                .semantics { contentDescription = "$label pen color" },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(if (isSelected) 34.dp else 28.dp)
                                    .clip(CircleShape)
                                    .background(Color(colorArgb))
                                    .border(
                                        width = if (isSelected) 3.dp else FlippBorders.Ui,
                                        color = if (isSelected) colors.shadowPink else MaterialTheme.colorScheme.outline,
                                        shape = CircleShape
                                    )
                            )
                        }
                    }
                }

                // Stroke size slider
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                ) {
                    Text(
                        text = "Size",
                        style = FlippTheme.typography.labelMd,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Slider(
                        value = activeWidthRatio.coerceIn(0.004f, 0.045f),
                        onValueChange = onWidthRatioChanged,
                        valueRange = 0.004f..0.045f,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.onSurface,
                            activeTrackColor = colors.shadowPink,
                            inactiveTrackColor = colors.surfaceContainer
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .testTag("annotate_stroke_size_slider")
                            .semantics { contentDescription = "Pen stroke thickness" }
                    )
                    Text(
                        text = "${(activeWidthRatio * 1000).roundToInt()}pt",
                        style = FlippTheme.typography.monoSm,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawPageStroke(viewport: PageViewport, stroke: PdfStroke) {
    if (stroke.points.isEmpty()) return
    val color = Color(stroke.colorArgb)
    val widthPx = viewport.screenStrokeWidth(stroke.width).coerceAtLeast(1.5f)
    if (stroke.points.size == 1) {
        val p = viewport.pageToScreen(stroke.points.first())
        drawCircle(
            color = color,
            radius = widthPx / 2f,
            center = Offset(p.x, p.y)
        )
    } else {
        val path = Path()
        val first = viewport.pageToScreen(stroke.points.first())
        path.moveTo(first.x, first.y)
        for (i in 1 until stroke.points.size) {
            val pt = viewport.pageToScreen(stroke.points[i])
            path.lineTo(pt.x, pt.y)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(
                width = widthPx,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}
