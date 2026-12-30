package com.example

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.CandyIconButton
import com.example.ui.components.CandyIcons
import com.example.ui.components.StitchConfigCard
import com.example.ui.theme.CandyPink
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun EditPdfLiveCanvasCard(
    currentPageIndex: Int,
    currentPageBitmap: Bitmap?,
    viewportMaxEdgePx: Int,
    onViewportMaxEdgeChanged: (Int) -> Unit,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    editorMode: EditToolMode,
    selectedShapeKind: PdfShapeKind,
    insertNativeMode: Boolean,
    insertPosition: PagePoint?,
    currentInspection: PdfPageInspectionResult?,
    currentPageContentOps: List<PdfContentOperation>,
    currentPageRedactions: List<PdfRedactionRegion>,
    selectedTextBlockId: String?,
    strokes: List<PdfStroke>,
    shapes: List<PdfShapeAnnotation>,
    currentTextAnnotation: PdfTextAnnotation?,
    currentStrokePoints: List<PagePoint>,
    activeStrokePage: Int,
    activeStrokeColor: Int,
    activeStrokeWidth: Float,
    activeShapeStart: PagePoint?,
    activeShapeEnd: PagePoint?,
    activeRedactStart: PagePoint?,
    activeRedactEnd: PagePoint?,
    drawColorArgb: Int,
    highlightColorArgb: Int,
    shapeColorArgb: Int,
    drawStrokePx: Float,
    highlightStrokePx: Float,
    shapeStrokePx: Float,
    strokeTier: Int,
    onTapPagePoint: (PagePoint) -> Unit,
    onStartStroke: (PagePoint, Int, Float) -> Unit,
    onAppendStrokePoint: (PagePoint) -> Unit,
    onFinishStroke: () -> Unit,
    onStartShape: (PagePoint) -> Unit,
    onUpdateShapeEnd: (PagePoint) -> Unit,
    onFinishShape: (Float) -> Unit,
    onStartRedaction: (PagePoint) -> Unit,
    onUpdateRedactionEnd: (PagePoint) -> Unit,
    onFinishRedaction: () -> Unit,
    onClearTransientGesture: () -> Unit,
    onTextNoteDragStart: () -> Unit,
    onTextNotePositionChanged: (PagePoint) -> Unit
) {
    StitchConfigCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(FlippSpacing.GutterMd),
            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "LIVE CANVAS",
                    style = FlippTheme.typography.labelMd,
                    color = FlippTheme.colors.onSurfaceVariant,
                    modifier = Modifier.semantics { heading() }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CandyIconButton(
                        icon = CandyIcons.Undo,
                        contentDescription = "Undo edit",
                        onClick = onUndo,
                        enabled = canUndo,
                        containerColor = FlippTheme.colors.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        visualSize = 38.dp,
                        testTag = "edit_pdf_undo_button"
                    )
                    CandyIconButton(
                        icon = CandyIcons.Redo,
                        contentDescription = "Redo edit",
                        onClick = onRedo,
                        enabled = canRedo,
                        containerColor = FlippTheme.colors.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        visualSize = 38.dp,
                        testTag = "edit_pdf_redo_button"
                    )
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.75f)
                    .clip(RoundedCornerShape(FlippRadius.Default))
                    .background(MaterialTheme.colorScheme.background)
                    .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(FlippRadius.Default))
                    .testTag("edit_pdf_canvas_container")
            ) {
                val density = LocalDensity.current
                val adaptiveEdge = PdfBitmapCache.computeAdaptivePageMaxEdge(
                    viewportWidthPx = with(density) { maxWidth.toPx() }.roundToInt(),
                    viewportHeightPx = with(density) { maxHeight.toPx() }.roundToInt()
                )
                SideEffect {
                    if (adaptiveEdge != viewportMaxEdgePx) {
                        onViewportMaxEdgeChanged(adaptiveEdge)
                    }
                }
                val bitmap = currentPageBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
                val pageViewport = bitmap?.let {
                    PageViewport.fit(
                        containerWidth = with(density) { maxWidth.toPx() },
                        containerHeight = with(density) { maxHeight.toPx() },
                        pageWidth = it.width.toFloat(),
                        pageHeight = it.height.toFloat()
                    )
                }

                if (bitmap != null && pageViewport != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Page $currentPageIndex preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )

                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(
                                editorMode,
                                currentPageIndex,
                                bitmap.width,
                                bitmap.height,
                                insertNativeMode,
                                currentInspection?.textBlocks?.size ?: 0,
                                currentPageRedactions.size
                            ) {
                                if (editorMode != EditToolMode.EDIT_CONTENT && editorMode != EditToolMode.REDACT) {
                                    return@pointerInput
                                }
                                val viewport = PageViewport.fit(
                                    containerWidth = size.width.toFloat(),
                                    containerHeight = size.height.toFloat(),
                                    pageWidth = bitmap.width.toFloat(),
                                    pageHeight = bitmap.height.toFloat()
                                )
                                detectTapGestures { offset ->
                                    val pagePt = viewport.screenToPage(offset.x, offset.y) ?: return@detectTapGestures
                                    onTapPagePoint(pagePt)
                                }
                            }
                            .pointerInput(
                                editorMode,
                                selectedShapeKind,
                                currentPageIndex,
                                bitmap.width,
                                bitmap.height,
                                drawColorArgb,
                                highlightColorArgb,
                                shapeColorArgb,
                                strokeTier
                            ) {
                                val viewport = PageViewport.fit(
                                    containerWidth = size.width.toFloat(),
                                    containerHeight = size.height.toFloat(),
                                    pageWidth = bitmap.width.toFloat(),
                                    pageHeight = bitmap.height.toFloat()
                                )
                                when (editorMode) {
                                    EditToolMode.DRAW, EditToolMode.HIGHLIGHT -> {
                                        val isHighlight = editorMode == EditToolMode.HIGHLIGHT
                                        val strokeArgb = if (isHighlight) highlightColorArgb else drawColorArgb
                                        val strokePx = if (isHighlight) highlightStrokePx else drawStrokePx
                                        detectDragGestures(
                                            onDragStart = { offset ->
                                                viewport.screenToPage(offset.x, offset.y)?.let { start ->
                                                    onStartStroke(
                                                        start,
                                                        strokeArgb,
                                                        viewport.normalizedStrokeWidth(strokePx)
                                                    )
                                                }
                                            },
                                            onDrag = { change, _ ->
                                                change.consume()
                                                viewport.screenToPage(change.position.x, change.position.y)?.let { pt ->
                                                    onAppendStrokePoint(pt)
                                                }
                                            },
                                            onDragEnd = { onFinishStroke() },
                                            onDragCancel = { onClearTransientGesture() }
                                        )
                                    }

                                    EditToolMode.SHAPE -> {
                                        detectDragGestures(
                                            onDragStart = { offset ->
                                                viewport.screenToPage(offset.x, offset.y)?.let { start ->
                                                    onStartShape(start)
                                                }
                                            },
                                            onDrag = { change, _ ->
                                                change.consume()
                                                viewport.screenToPageClamped(change.position.x, change.position.y)?.let { end ->
                                                    onUpdateShapeEnd(end)
                                                }
                                            },
                                            onDragEnd = {
                                                onFinishShape(viewport.normalizedStrokeWidth(shapeStrokePx))
                                            },
                                            onDragCancel = { onClearTransientGesture() }
                                        )
                                    }

                                    EditToolMode.REDACT -> {
                                        detectDragGestures(
                                            onDragStart = { offset ->
                                                viewport.screenToPage(offset.x, offset.y)?.let { start ->
                                                    onStartRedaction(start)
                                                }
                                            },
                                            onDrag = { change, _ ->
                                                change.consume()
                                                viewport.screenToPageClamped(change.position.x, change.position.y)?.let { end ->
                                                    onUpdateRedactionEnd(end)
                                                }
                                            },
                                            onDragEnd = { onFinishRedaction() },
                                            onDragCancel = { onClearTransientGesture() }
                                        )
                                    }

                                    EditToolMode.TEXT, EditToolMode.EDIT_CONTENT -> Unit
                                }
                            }
                    ) {
                        val viewport = PageViewport.fit(
                            containerWidth = size.width,
                            containerHeight = size.height,
                            pageWidth = bitmap.width.toFloat(),
                            pageHeight = bitmap.height.toFloat()
                        )
                        clipRect(viewport.left, viewport.top, viewport.right, viewport.bottom) {
                            drawEditableContentOverlays(
                                viewport = viewport,
                                textBlocks = currentInspection?.textBlocks.orEmpty(),
                                contentOps = currentPageContentOps,
                                selectedBlockId = selectedTextBlockId,
                                insertPosition = if (editorMode == EditToolMode.EDIT_CONTENT && insertNativeMode) insertPosition else null,
                                highlightDetectedBlocks = editorMode == EditToolMode.EDIT_CONTENT && !insertNativeMode
                            )
                            strokes.forEach { drawNormalizedStroke(it, viewport) }
                            if (activeStrokePage == currentPageIndex && currentStrokePoints.isNotEmpty()) {
                                drawNormalizedStroke(
                                    PdfStroke(
                                        points = currentStrokePoints,
                                        colorArgb = activeStrokeColor,
                                        width = activeStrokeWidth
                                    ),
                                    viewport
                                )
                            }
                            shapes.forEach { drawNormalizedShape(it, viewport) }
                            val s = activeShapeStart
                            val e = activeShapeEnd
                            if (s != null && e != null) {
                                drawNormalizedShape(
                                    PdfShapeAnnotation(
                                        kind = selectedShapeKind,
                                        start = s,
                                        end = e,
                                        colorArgb = shapeColorArgb,
                                        strokeWidth = viewport.normalizedStrokeWidth(shapeStrokePx)
                                    ),
                                    viewport
                                )
                            }
                            drawRedactionPreviewBoxes(
                                viewport = viewport,
                                redactions = currentPageRedactions,
                                activeStart = activeRedactStart,
                                activeEnd = activeRedactEnd
                            )
                        }
                    }

                    if (currentTextAnnotation != null) {
                        DraggableTextNoteOverlay(
                            pageIndex = currentPageIndex,
                            viewport = pageViewport,
                            annotation = currentTextAnnotation,
                            onDragStarted = onTextNoteDragStart,
                            onPositionChanged = onTextNotePositionChanged
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Rendering page $currentPageIndex...",
                            style = FlippTheme.typography.bodyMd,
                            color = FlippTheme.colors.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DraggableTextNoteOverlay(
    pageIndex: Int,
    viewport: PageViewport,
    annotation: PdfTextAnnotation,
    onDragStarted: () -> Unit,
    onPositionChanged: (PagePoint) -> Unit
) {
    val density = LocalDensity.current
    val currentPos by rememberUpdatedState(annotation.position)
    val latestOnDragStarted by rememberUpdatedState(onDragStarted)
    val latestOnPositionChanged by rememberUpdatedState(onPositionChanged)
    val pageWidthDp = with(density) { viewport.width.toDp() }
    val pageHeightDp = with(density) { viewport.height.toDp() }

    Box(
        modifier = Modifier
            .offset { IntOffset(viewport.left.roundToInt(), viewport.top.roundToInt()) }
            .size(pageWidthDp, pageHeightDp)
            .clipToBounds()
    ) {
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        (annotation.position.x * viewport.width).roundToInt(),
                        (annotation.position.y * viewport.height).roundToInt()
                    )
                }
                .background(CandyPink.copy(alpha = 0.92f), RoundedCornerShape(999.dp))
                .border(FlippBorders.Ui, InkColor, RoundedCornerShape(999.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("draggable_text_note")
                .semantics { contentDescription = "Draggable text note: ${annotation.text}" }
                .pointerInput(pageIndex, viewport) {
                    var dragOrigin = currentPos
                    var totalDx = 0f
                    var totalDy = 0f
                    detectDragGestures(
                        onDragStart = {
                            dragOrigin = currentPos
                            totalDx = 0f
                            totalDy = 0f
                            latestOnDragStarted()
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            totalDx += dragAmount.x
                            totalDy += dragAmount.y
                            val updated = PagePoint(
                                x = (dragOrigin.x + totalDx / viewport.width).coerceIn(0f, 0.92f),
                                y = (dragOrigin.y + totalDy / viewport.height).coerceIn(0f, 0.92f)
                            )
                            latestOnPositionChanged(updated)
                        }
                    )
                }
        ) {
            val baseSp = (annotation.fontSize * viewport.width / density.density).coerceIn(11f, 24f)
            Text(
                text = annotation.text,
                fontSize = (baseSp / density.fontScale.coerceAtLeast(0.5f)).sp,
                fontWeight = FontWeight.Bold,
                color = Color(annotation.colorArgb)
            )
        }
    }
}

private fun DrawScope.drawNormalizedStroke(stroke: PdfStroke, viewport: PageViewport) {
    if (stroke.points.isEmpty()) return
    val color = Color(stroke.colorArgb)
    val width = viewport.screenStrokeWidth(stroke.width).coerceAtLeast(1f)
    if (stroke.points.size == 1) {
        val point = viewport.pageToScreen(stroke.points.first())
        drawCircle(color = color, radius = width / 2f, center = Offset(point.x, point.y))
        return
    }
    val path = Path().apply {
        val first = viewport.pageToScreen(stroke.points.first())
        moveTo(first.x, first.y)
        stroke.points.drop(1).forEach { pagePoint ->
            val point = viewport.pageToScreen(pagePoint)
            lineTo(point.x, point.y)
        }
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun DrawScope.drawNormalizedShape(shape: PdfShapeAnnotation, viewport: PageViewport) {
    val color = Color(shape.colorArgb)
    val width = viewport.screenStrokeWidth(shape.strokeWidth).coerceAtLeast(2f)
    val p1 = viewport.pageToScreen(shape.start)
    val p2 = viewport.pageToScreen(shape.end)
    when (shape.kind) {
        PdfShapeKind.LINE -> {
            drawLine(
                color = color,
                start = Offset(p1.x, p1.y),
                end = Offset(p2.x, p2.y),
                strokeWidth = width,
                cap = StrokeCap.Round
            )
        }

        PdfShapeKind.RECTANGLE -> {
            val left = minOf(p1.x, p2.x)
            val top = minOf(p1.y, p2.y)
            drawRect(
                color = color,
                topLeft = Offset(left, top),
                size = Size(abs(p2.x - p1.x), abs(p2.y - p1.y)),
                style = Stroke(width = width, join = StrokeJoin.Round)
            )
        }

        PdfShapeKind.OVAL -> {
            val left = minOf(p1.x, p2.x)
            val top = minOf(p1.y, p2.y)
            drawOval(
                color = color,
                topLeft = Offset(left, top),
                size = Size(abs(p2.x - p1.x), abs(p2.y - p1.y)),
                style = Stroke(width = width)
            )
        }
    }
}
