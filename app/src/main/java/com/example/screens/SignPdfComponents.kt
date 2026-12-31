package com.example

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.CandyIconButton
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyPillButton
import com.example.ui.components.StitchConfigCard
import com.example.ui.components.clipHorizontalViewport
import com.example.ui.components.elasticOverscroll
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import com.example.ui.theme.LightSurfaceContainerLow
import kotlin.math.roundToInt

internal data class SessionSignaturePreset(
    val id: String,
    val label: String,
    val mode: String, // "DRAW" or "TYPE"
    val typedText: String = "",
    val strokes: List<List<Offset>> = emptyList(),
    val padWidth: Float = 400f,
    val padHeight: Float = 160f,
    val inkColorName: String = "Black"
)

internal fun normalizeSignatureStrokes(
    strokes: List<List<Offset>>,
    sourceWidth: Float,
    sourceHeight: Float,
    targetWidth: Float,
    targetHeight: Float
): List<List<Offset>> {
    if (strokes.isEmpty() || sourceWidth <= 0f || sourceHeight <= 0f || targetWidth <= 0f || targetHeight <= 0f) {
        return strokes
    }
    if (kotlin.math.abs(sourceWidth - targetWidth) <= 1f && kotlin.math.abs(sourceHeight - targetHeight) <= 1f) {
        return strokes
    }
    val uniformScale = minOf(targetWidth / sourceWidth, targetHeight / sourceHeight)
    val offsetX = (targetWidth - sourceWidth * uniformScale) / 2f
    val offsetY = (targetHeight - sourceHeight * uniformScale) / 2f
    return strokes.map { stroke ->
        stroke.map { pt ->
            Offset(
                x = pt.x * uniformScale + offsetX,
                y = pt.y * uniformScale + offsetY
            )
        }
    }
}

@Composable
internal fun SignModeSelectorRow(
    signMode: String,
    onSelectMode: (String) -> Unit
) {
    val colors = FlippTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf("DRAW" to "Draw", "TYPE" to "Type", "UPLOAD" to "Upload").forEach { (mode, label) ->
            val selected = signMode == mode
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
                        onClick = { onSelectMode(mode) }
                    )
                    .testTag("sign_mode_${mode.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = FlippTheme.typography.labelMd,
                    color = if (selected) colors.onCandyYellow else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
internal fun SignatureWorkspaceCard(
    signMode: String,
    signColorName: String,
    activeInkColor: Color,
    typedName: String,
    onTypedNameChange: (String) -> Unit,
    drawPaths: List<List<Offset>>,
    currentPath: List<Offset>,
    uploadedSignatureBitmap: Bitmap?,
    onDrawPadSizeChanged: (IntSize) -> Unit,
    onStrokeStart: (Offset) -> Unit,
    onStrokeDrag: (Offset) -> Unit,
    onStrokeEnd: () -> Unit,
    onStrokeCancel: () -> Unit,
    onClearDrawPad: () -> Unit,
    onSaveToSession: () -> Unit,
    onPickUploadImage: () -> Unit,
    onSelectInkColor: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = when (signMode) {
                    "DRAW" -> "Draw signature"
                    "UPLOAD" -> "Upload signature"
                    else -> "Type signature"
                },
                style = FlippTheme.typography.titleLg,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (signMode == "DRAW") {
                    CandyPillButton(
                        text = "Clear",
                        onClick = onClearDrawPad,
                        containerColor = FlippTheme.colors.surfaceContainerLowest,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        visualHeight = 36.dp,
                        testTag = "sign_clear_button"
                    )
                }
                if (signMode != "UPLOAD") {
                    CandyPillButton(
                        text = "Save",
                        onClick = onSaveToSession,
                        containerColor = FlippTheme.colors.candyMint,
                        contentColor = FlippTheme.colors.onCandyMint,
                        visualHeight = 36.dp,
                        testTag = "sign_save_session_button"
                    )
                }
            }
        }

        StitchConfigCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FlippSpacing.GutterMd),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (signMode) {
                    "DRAW" -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(140.dp)
                                .clip(RoundedCornerShape(FlippRadius.Default))
                                .background(LightSurfaceContainerLow)
                                .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(FlippRadius.Default))
                                .onSizeChanged(onDrawPadSizeChanged)
                                .semantics { contentDescription = "Signature drawing pad" }
                                .testTag("sign_draw_pad")
                                .pointerInput(Unit) {
                                    detectDragGestures(
                                        onDragStart = onStrokeStart,
                                        onDrag = { change, _ ->
                                            change.consume()
                                            onStrokeDrag(change.position)
                                        },
                                        onDragEnd = onStrokeEnd,
                                        onDragCancel = onStrokeCancel
                                    )
                                }
                        ) {
                            ComposeCanvas(modifier = Modifier.fillMaxSize()) {
                                drawPaths.forEach { path ->
                                    for (i in 0 until path.size - 1) {
                                        drawLine(
                                            color = activeInkColor,
                                            start = path[i],
                                            end = path[i + 1],
                                            strokeWidth = 6f,
                                            cap = StrokeCap.Round
                                        )
                                    }
                                }
                                for (i in 0 until currentPath.size - 1) {
                                    drawLine(
                                        color = activeInkColor,
                                        start = currentPath[i],
                                        end = currentPath[i + 1],
                                        strokeWidth = 6f,
                                        cap = StrokeCap.Round
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = FlippTheme.colors.outlineVariant, thickness = 1.5.dp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "INK: ${signColorName.uppercase()}",
                                style = FlippTheme.typography.labelSm,
                                color = FlippTheme.colors.onSurfaceVariant
                            )
                            Text(
                                text = "SIGN HERE",
                                style = FlippTheme.typography.labelSm,
                                color = FlippTheme.colors.onSurfaceVariant
                            )
                        }
                    }

                    "TYPE" -> {
                        OutlinedTextField(
                            value = typedName,
                            onValueChange = onTypedNameChange,
                            singleLine = true,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sign_typed_input")
                                .semantics { contentDescription = "Typed signature name" },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = FlippTheme.colors.surfaceContainerLow,
                                unfocusedContainerColor = FlippTheme.colors.surfaceContainerLow,
                                focusedBorderColor = MaterialTheme.colorScheme.outline,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                            )
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(92.dp)
                                .clip(RoundedCornerShape(FlippRadius.Default))
                                .background(LightSurfaceContainerLow)
                                .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(FlippRadius.Default)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = typedName.ifBlank { "Alex Morgan" },
                                fontSize = 30.sp,
                                fontStyle = FontStyle.Italic,
                                fontWeight = FontWeight.Bold,
                                color = activeInkColor
                            )
                        }
                    }

                    else -> {
                        CandyPillButton(
                            text = if (uploadedSignatureBitmap != null) "Signature Image Ready" else "Choose Signature Image",
                            onClick = onPickUploadImage,
                            containerColor = if (uploadedSignatureBitmap != null) FlippTheme.colors.candyMint else FlippTheme.colors.surfaceContainerLow,
                            contentColor = if (uploadedSignatureBitmap != null) FlippTheme.colors.onCandyMint else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Ink color selector pills (strict 48dp minimum touch target)
                if (signMode != "UPLOAD") {
                    val colors = FlippTheme.colors
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("Black", "Blue", "Red", "Green").forEach { name ->
                            val selected = signColorName == name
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
                                        onClick = { onSelectInkColor(name) }
                                    )
                                    .semantics { contentDescription = "$name ink" },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = name,
                                    style = FlippTheme.typography.labelSm,
                                    color = if (selected) colors.onCandyYellow else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SavedSessionSignaturesStrip(
    sessionSignatures: List<SessionSignaturePreset>,
    selectedPresetId: String?,
    onSelectPreset: (SessionSignaturePreset) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Saved signatures (session)",
            style = FlippTheme.typography.titleLg,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() }
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clipHorizontalViewport()
        ) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .elasticOverscroll(Orientation.Horizontal),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(sessionSignatures, key = { it.id }) { preset ->
                    val colors = FlippTheme.colors
                    val selected = selectedPresetId == preset.id
                    val chipInk = if (selected) colors.onCandyYellow else MaterialTheme.colorScheme.onSurface
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = FlippSpacing.MinTouchTarget)
                            .clip(CircleShape)
                            .background(if (selected) colors.candyYellow else colors.surfaceContainerLowest)
                            .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape)
                            .selectable(
                                selected = selected,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(),
                                role = Role.RadioButton,
                                onClick = { onSelectPreset(preset) }
                            )
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .testTag("sign_preset_${preset.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (selected) Icons.Rounded.Check else CandyIcons.Draw,
                                contentDescription = null,
                                tint = chipInk,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = preset.label,
                                style = FlippTheme.typography.labelLg,
                                color = chipInk
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SignaturePlacementPreviewSection(
    currentPageIndex: Int,
    totalPages: Int,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    viewportMaxEdgePx: Int,
    onViewportMaxEdgeChanged: (Int) -> Unit,
    pageThumb: Bitmap?,
    sigPosX: Float,
    sigPosY: Float,
    onPositionChanged: (Float, Float) -> Unit,
    signMode: String,
    drawPaths: List<List<Offset>>,
    drawPadSize: IntSize,
    uploadedSignatureBitmap: Bitmap?,
    typedName: String,
    activeInkColor: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Place on page $currentPageIndex",
                style = FlippTheme.typography.titleMd,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() }
            )
            if (totalPages > 1) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CandyIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Previous page",
                        onClick = onPreviousPage,
                        enabled = currentPageIndex > 1,
                        visualSize = 36.dp
                    )
                    Text(
                        text = "$currentPageIndex / $totalPages",
                        style = FlippTheme.typography.monoSm,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    CandyIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "Next page",
                        onClick = onNextPage,
                        enabled = currentPageIndex < totalPages,
                        visualSize = 36.dp
                    )
                }
            }
        }

        StitchConfigCard {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(300.dp)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(FlippRadius.Default))
                    .background(MaterialTheme.colorScheme.background)
                    .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(FlippRadius.Default))
            ) {
                val density = LocalDensity.current
                val boxWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                val boxHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
                val adaptiveEdge = PdfBitmapCache.computeAdaptivePageMaxEdge(
                    viewportWidthPx = boxWidthPx.roundToInt(),
                    viewportHeightPx = boxHeightPx.roundToInt()
                )
                SideEffect {
                    if (adaptiveEdge != viewportMaxEdgePx) {
                        onViewportMaxEdgeChanged(adaptiveEdge)
                    }
                }
                val latestX by rememberUpdatedState(sigPosX)
                val latestY by rememberUpdatedState(sigPosY)
                val latestOnPositionChanged by rememberUpdatedState(onPositionChanged)

                val bmp = pageThumb?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
                val viewport = if (bmp != null) {
                    PageViewport.fit(
                        containerWidth = boxWidthPx,
                        containerHeight = boxHeightPx,
                        pageWidth = bmp.width.toFloat(),
                        pageHeight = bmp.height.toFloat()
                    )
                } else {
                    PageViewport(0f, 0f, boxWidthPx, boxHeightPx)
                }
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Page $currentPageIndex preview",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Page $currentPageIndex",
                            style = FlippTheme.typography.labelLg,
                            color = FlippTheme.colors.onSurfaceVariant
                        )
                    }
                }

                val viewportWidthDp = with(density) { viewport.width.toDp() }
                val viewportHeightDp = with(density) { viewport.height.toDp() }
                val overlayWidthDp = with(density) { (viewport.width * 0.34f).coerceAtLeast(88f * density.density).toDp() }
                val uploadedPreview = uploadedSignatureBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }

                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                viewport.left.roundToInt(),
                                viewport.top.roundToInt()
                            )
                        }
                        .size(viewportWidthDp, viewportHeightDp)
                ) {
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    (sigPosX * viewport.width).roundToInt(),
                                    (sigPosY * viewport.height).roundToInt()
                                )
                            }
                            .width(overlayWidthDp)
                            .heightIn(min = FlippSpacing.MinTouchTarget)
                            .clip(RoundedCornerShape(12.dp))
                            .background(LightSurfaceContainerLow.copy(alpha = 0.92f))
                            .border(2.dp, activeInkColor, RoundedCornerShape(12.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("sign_draggable_overlay")
                            .semantics { contentDescription = "Draggable signature preview" }
                            .pointerInput(viewport) {
                                var startX = latestX
                                var startY = latestY
                                var accDx = 0f
                                var accDy = 0f
                                val pageW = viewport.width.coerceAtLeast(1f)
                                val pageH = viewport.height.coerceAtLeast(1f)
                                detectDragGestures(
                                    onDragStart = {
                                        startX = latestX
                                        startY = latestY
                                        accDx = 0f
                                        accDy = 0f
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        accDx += dragAmount.x
                                        accDy += dragAmount.y
                                        latestOnPositionChanged(
                                            (startX + accDx / pageW).coerceIn(0.05f, 0.65f),
                                            (startY + accDy / pageH).coerceIn(0.05f, 0.82f)
                                        )
                                    }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            signMode == "DRAW" && drawPaths.isNotEmpty() -> {
                                val padW = drawPadSize.width.coerceAtLeast(1).toFloat()
                                val padH = drawPadSize.height.coerceAtLeast(1).toFloat()
                                ComposeCanvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(36.dp)
                                ) {
                                    val uniformScale = minOf(size.width / padW, size.height / padH)
                                    val offsetX = (size.width - padW * uniformScale) / 2f
                                    val offsetY = (size.height - padH * uniformScale) / 2f
                                    drawPaths.forEach { stroke ->
                                        for (i in 0 until stroke.size - 1) {
                                            drawLine(
                                                color = activeInkColor,
                                                start = Offset(stroke[i].x * uniformScale + offsetX, stroke[i].y * uniformScale + offsetY),
                                                end = Offset(stroke[i + 1].x * uniformScale + offsetX, stroke[i + 1].y * uniformScale + offsetY),
                                                strokeWidth = 3f,
                                                cap = StrokeCap.Round
                                            )
                                        }
                                    }
                                }
                            }

                            signMode == "UPLOAD" && uploadedPreview != null -> {
                                Image(
                                    bitmap = uploadedPreview.asImageBitmap(),
                                    contentDescription = "Uploaded signature preview",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(36.dp),
                                    contentScale = ContentScale.Fit
                                )
                            }

                            signMode == "UPLOAD" -> {
                                Text(
                                    text = "Upload sig",
                                    fontSize = 13.sp,
                                    fontStyle = FontStyle.Italic,
                                    fontWeight = FontWeight.Bold,
                                    color = activeInkColor
                                )
                            }

                            signMode == "DRAW" -> {
                                Text(
                                    text = "Draw above",
                                    fontSize = 13.sp,
                                    fontStyle = FontStyle.Italic,
                                    fontWeight = FontWeight.Bold,
                                    color = activeInkColor
                                )
                            }

                            else -> {
                                Text(
                                    text = typedName.ifBlank { "Alex Morgan" },
                                    fontSize = 16.sp,
                                    fontStyle = FontStyle.Italic,
                                    fontWeight = FontWeight.Bold,
                                    color = activeInkColor,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
