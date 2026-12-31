package com.example.scanner.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.PageViewport
import com.example.scanner.DocumentQuad
import com.example.scanner.EnhancementPreset
import com.example.scanner.ImageAdjustments
import com.example.scanner.NormalizedPoint
import com.example.scanner.ScannedPage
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
import com.example.ui.theme.InkColor
import kotlin.math.hypot
import kotlin.math.roundToInt

private enum class PageEditTab(val label: String) {
    CROP("Crop & Perspective"),
    ENHANCE("Enhance & Tune")
}

/**
 * Stage A: Individual Page Editing screen.
 * Allows interactive 4-corner manual perspective/crop adjustment, rotation, enhancement presets
 * (Original, Document, Grayscale, B&W), brightness/contrast/sharpness/threshold sliders, and revert.
 */
@Composable
fun PageEditView(
    page: ScannedPage,
    originalBitmap: Bitmap?,
    previewBitmap: Bitmap?,
    onBack: () -> Unit,
    onCornerChanged: (Int, NormalizedPoint) -> Unit,
    onAutoQuad: () -> Unit,
    onFullFrameQuad: () -> Unit,
    onRotateClockwise: () -> Unit,
    onPresetSelected: (EnhancementPreset) -> Unit,
    onAdjustmentsChanged: ((ImageAdjustments) -> ImageAdjustments) -> Unit,
    onRevertOriginal: () -> Unit,
    onKeepPage: () -> Unit,
    previewAppliedAdjustments: ImageAdjustments = ImageAdjustments()
) {
    val colors = FlippTheme.colors
    var activeTab by rememberSaveable { mutableStateOf(PageEditTab.CROP) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("scanner_page_edit_screen")
    ) {
        // Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = FlippSpacing.PageMargin, vertical = FlippSpacing.GutterSm),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CandyIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
                testTag = "page_edit_back_button"
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Adjust Page",
                    style = FlippTheme.typography.titleLg,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = page.sourceLabel,
                    style = FlippTheme.typography.monoSm,
                    color = colors.onSurfaceVariant
                )
            }
            CandyIconButton(
                icon = CandyIcons.RotateRight,
                contentDescription = "Rotate page 90 degrees",
                onClick = onRotateClockwise,
                containerColor = colors.candyYellow,
                contentColor = colors.onCandyYellow,
                testTag = "page_edit_rotate_button"
            )
        }

        // Mode Tabs (Crop vs Enhance)
        val editTabItems = remember {
            PageEditTab.entries.map { tab ->
                CandyFluidChipItem(
                    label = tab.label,
                    testTag = "page_edit_tab_${tab.name.lowercase()}"
                )
            }
        }
        CandyFluidChipRow(
            items = editTabItems,
            selectedIndex = PageEditTab.entries.indexOf(activeTab).coerceAtLeast(0),
            onSelect = { index -> activeTab = PageEditTab.entries[index] },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = FlippSpacing.PageMargin, vertical = FlippSpacing.GutterXs),
            equalWidth = true,
            rowTestTag = "page_edit_tab_fluid_row"
        )

        // Responsive body (side-by-side on tablets/foldables, vertical on phones)
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = FlippSpacing.PageMargin, vertical = FlippSpacing.GutterSm)
        ) {
            val isWide = maxWidth >= 600.dp
            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterLg)
                ) {
                    Box(modifier = Modifier.weight(1.2f).fillMaxHeight()) {
                        PagePreviewCanvasPane(
                            activeTab = activeTab,
                            page = page,
                            originalBitmap = originalBitmap,
                            previewBitmap = previewBitmap,
                            previewAppliedAdjustments = previewAppliedAdjustments,
                            onCornerChanged = onCornerChanged
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .elasticVerticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                    ) {
                        PageEditControlsPane(
                            activeTab = activeTab,
                            page = page,
                            onAutoQuad = onAutoQuad,
                            onFullFrameQuad = onFullFrameQuad,
                            onPresetSelected = onPresetSelected,
                            onAdjustmentsChanged = onAdjustmentsChanged,
                            onRevertOriginal = onRevertOriginal
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        PagePreviewCanvasPane(
                            activeTab = activeTab,
                            page = page,
                            originalBitmap = originalBitmap,
                            previewBitmap = previewBitmap,
                            previewAppliedAdjustments = previewAppliedAdjustments,
                            onCornerChanged = onCornerChanged
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .elasticVerticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                    ) {
                        PageEditControlsPane(
                            activeTab = activeTab,
                            page = page,
                            onAutoQuad = onAutoQuad,
                            onFullFrameQuad = onFullFrameQuad,
                            onPresetSelected = onPresetSelected,
                            onAdjustmentsChanged = onAdjustmentsChanged,
                            onRevertOriginal = onRevertOriginal
                        )
                    }
                }
            }
        }

        // Bottom Confirmation Dock
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = FlippSpacing.PageMargin, vertical = FlippSpacing.GutterSm),
            horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CandyPillButton(
                text = "Revert",
                leadingIcon = Icons.Rounded.Refresh,
                onClick = onRevertOriginal,
                containerColor = colors.surfaceContainerLow,
                contentColor = MaterialTheme.colorScheme.onSurface,
                testTag = "page_edit_revert_button"
            )
            CandyPillButton(
                text = "Keep Page ➔",
                onClick = onKeepPage,
                containerColor = colors.candyYellow,
                contentColor = colors.onCandyYellow,
                modifier = Modifier.weight(1f),
                testTag = "page_edit_keep_button"
            )
        }
    }
}

@Composable
private fun PagePreviewCanvasPane(
    activeTab: PageEditTab,
    page: ScannedPage,
    originalBitmap: Bitmap?,
    previewBitmap: Bitmap?,
    previewAppliedAdjustments: ImageAdjustments,
    onCornerChanged: (Int, NormalizedPoint) -> Unit
) {
    val colors = FlippTheme.colors
    CandyShadowSurface(
        modifier = Modifier.fillMaxSize(),
        containerColor = colors.surfaceContainerLow,
        borderColor = MaterialTheme.colorScheme.outline,
        shadowColor = colors.shadow,
        shadowOffset = FlippShadow.Sm,
        shape = RoundedCornerShape(FlippRadius.Lg)
    ) {
        if (activeTab == PageEditTab.CROP) {
            val cropBitmap = originalBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
                ?: previewBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
            InteractiveCropQuadCanvas(
                bitmap = cropBitmap,
                quad = page.cropQuad,
                onCornerChanged = onCornerChanged
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(FlippSpacing.GutterSm),
                contentAlignment = Alignment.Center
            ) {
                val bmp = previewBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
                    ?: originalBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
                if (bmp != null) {
                    val liveColorFilter = remember(page.adjustments, previewAppliedAdjustments) {
                        buildLivePreviewColorFilter(
                            target = page.adjustments,
                            baked = previewAppliedAdjustments
                        )
                    }
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Enhanced document page preview",
                        contentScale = ContentScale.Fit,
                        colorFilter = liveColorFilter,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = "Rendering preview...",
                        style = FlippTheme.typography.bodyMd,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}

internal fun buildLivePreviewColorMatrix(
    target: ImageAdjustments,
    baked: ImageAdjustments
): ColorMatrix? {
    val normTarget = target.normalized()
    val normBaked = baked.normalized()
    if (!normBaked.isDefault) return null
    if (normTarget.isDefault) return null
    if (normTarget.preset != EnhancementPreset.ORIGINAL && normTarget.preset != EnhancementPreset.GRAYSCALE) {
        return null
    }
    val c = normTarget.contrast
    val t = 128f * (1f - c) + normTarget.brightness * 110f
    return if (normTarget.preset == EnhancementPreset.GRAYSCALE) {
        val rw = 0.299f * c
        val gw = 0.587f * c
        val bw = 0.114f * c
        ColorMatrix(
            floatArrayOf(
                rw, gw, bw, 0f, t,
                rw, gw, bw, 0f, t,
                rw, gw, bw, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        )
    } else {
        ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, t,
                0f, c, 0f, 0f, t,
                0f, 0f, c, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }
}

private fun buildLivePreviewColorFilter(
    target: ImageAdjustments,
    baked: ImageAdjustments
): ColorFilter? = buildLivePreviewColorMatrix(target, baked)?.let { ColorFilter.colorMatrix(it) }

@Composable
private fun InteractiveCropQuadCanvas(
    bitmap: Bitmap?,
    quad: DocumentQuad,
    onCornerChanged: (Int, NormalizedPoint) -> Unit
) {
    val colors = FlippTheme.colors
    val latestQuad by rememberUpdatedState(quad)
    val latestOnCornerChanged by rememberUpdatedState(onCornerChanged)
    var draggingCorner by remember { mutableIntStateOf(-1) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(FlippSpacing.GutterMd)
            .testTag("crop_quad_canvas"),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            Text(
                text = "Loading original page...",
                style = FlippTheme.typography.bodyMd,
                color = colors.onSurfaceVariant
            )
            return@BoxWithConstraints
        }

        val viewport = remember(constraints.maxWidth, constraints.maxHeight, bitmap.width, bitmap.height) {
            PageViewport.fit(
                containerWidth = constraints.maxWidth.toFloat(),
                containerHeight = constraints.maxHeight.toFloat(),
                pageWidth = bitmap.width.toFloat(),
                pageHeight = bitmap.height.toFloat()
            )
        }

        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Original page for corner boundary adjustment",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .semantics { contentDescription = "Drag the four corner handles to adjust document crop and perspective" }
                .pointerInput(viewport) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            val pts = latestQuad.corners.map { c ->
                                Offset(viewport.left + c.x * viewport.width, viewport.top + c.y * viewport.height)
                            }
                            var closestIdx = -1
                            var closestDist = Float.MAX_VALUE
                            pts.forEachIndexed { idx, pt ->
                                val dist = hypot(offset.x - pt.x, offset.y - pt.y)
                                if (dist < closestDist) {
                                    closestDist = dist
                                    closestIdx = idx
                                }
                            }
                            draggingCorner = if (closestDist <= 96.dp.toPx()) closestIdx else -1
                        },
                        onDragEnd = { draggingCorner = -1 },
                        onDragCancel = { draggingCorner = -1 },
                        onDrag = { change, _ ->
                            val idx = draggingCorner
                            if (idx in 0..3 && viewport.width > 0f && viewport.height > 0f) {
                                change.consume()
                                val nx = ((change.position.x - viewport.left) / viewport.width).coerceIn(0f, 1f)
                                val ny = ((change.position.y - viewport.top) / viewport.height).coerceIn(0f, 1f)
                                latestOnCornerChanged(idx, NormalizedPoint(nx, ny))
                            }
                        }
                    )
                }
        ) {
            val screenCorners = quad.corners.map { c ->
                Offset(viewport.left + c.x * viewport.width, viewport.top + c.y * viewport.height)
            }
            val quadPath = Path().apply {
                moveTo(screenCorners[0].x, screenCorners[0].y)
                lineTo(screenCorners[1].x, screenCorners[1].y)
                lineTo(screenCorners[2].x, screenCorners[2].y)
                lineTo(screenCorners[3].x, screenCorners[3].y)
                close()
            }
            drawPath(path = quadPath, color = colors.candyYellow.copy(alpha = 0.14f))
            drawPath(
                path = quadPath,
                color = colors.shadowPink,
                style = Stroke(width = 3.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round)
            )
            screenCorners.forEachIndexed { idx, center ->
                val isSelected = idx == draggingCorner
                val outerRadius = if (isSelected) 16.dp.toPx() else 13.dp.toPx()
                val innerRadius = if (isSelected) 11.dp.toPx() else 9.dp.toPx()
                drawCircle(color = InkColor, radius = outerRadius, center = center)
                drawCircle(
                    color = if (isSelected) colors.shadowPink else colors.candyYellow,
                    radius = innerRadius,
                    center = center
                )
            }
        }
    }
}

@Composable
private fun PageEditControlsPane(
    activeTab: PageEditTab,
    page: ScannedPage,
    onAutoQuad: () -> Unit,
    onFullFrameQuad: () -> Unit,
    onPresetSelected: (EnhancementPreset) -> Unit,
    onAdjustmentsChanged: ((ImageAdjustments) -> ImageAdjustments) -> Unit,
    onRevertOriginal: () -> Unit
) {
    val colors = FlippTheme.colors
    if (activeTab == PageEditTab.CROP) {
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
                    text = "Drag any corner handle to straighten perspective & crop margins.",
                    style = FlippTheme.typography.bodyMd,
                    color = colors.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                ) {
                    CandyPillButton(
                        text = "Auto Edges",
                        leadingIcon = CandyIcons.Crop,
                        onClick = onAutoQuad,
                        containerColor = colors.candyMint,
                        contentColor = colors.onCandyMint,
                        visualHeight = 40.dp,
                        modifier = Modifier.weight(1f),
                        testTag = "crop_auto_edges_button"
                    )
                    CandyPillButton(
                        text = "Full Frame",
                        onClick = onFullFrameQuad,
                        containerColor = colors.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        visualHeight = 40.dp,
                        modifier = Modifier.weight(1f),
                        testTag = "crop_full_frame_button"
                    )
                }
            }
        }
    } else {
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
                    text = "Enhancement Preset",
                    style = FlippTheme.typography.labelLg,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val presetItems = remember {
                    EnhancementPreset.entries.map { preset ->
                        CandyFluidChipItem(
                            label = preset.label,
                            testTag = "enhance_preset_${preset.name.lowercase()}"
                        )
                    }
                }
                CandyFluidChipRow(
                    items = presetItems,
                    selectedIndex = EnhancementPreset.entries.indexOf(page.adjustments.preset).coerceAtLeast(0),
                    onSelect = { index -> onPresetSelected(EnhancementPreset.entries[index]) },
                    equalWidth = true,
                    horizontalSpacing = FlippSpacing.GutterXs,
                    chipHorizontalPadding = 6.dp,
                    rowTestTag = "enhance_preset_fluid_row"
                )

                AdjustmentSliderRow(
                    label = "Brightness",
                    valueText = "${(page.adjustments.brightness * 100).roundToInt()}%",
                    value = page.adjustments.brightness,
                    valueRange = -1f..1f,
                    onValueChange = { v -> onAdjustmentsChanged { it.copy(brightness = v) } },
                    testTag = "slider_brightness"
                )
                AdjustmentSliderRow(
                    label = "Contrast",
                    valueText = "${(page.adjustments.contrast * 100).roundToInt()}%",
                    value = page.adjustments.contrast,
                    valueRange = 0.5f..2.0f,
                    onValueChange = { v -> onAdjustmentsChanged { it.copy(contrast = v) } },
                    testTag = "slider_contrast"
                )
                if (page.adjustments.preset == EnhancementPreset.BLACK_WHITE) {
                    AdjustmentSliderRow(
                        label = "Threshold",
                        valueText = "${(page.adjustments.threshold * 100).roundToInt()}%",
                        value = page.adjustments.threshold,
                        valueRange = 0.1f..0.9f,
                        onValueChange = { v -> onAdjustmentsChanged { it.copy(threshold = v) } },
                        testTag = "slider_threshold"
                    )
                } else {
                    AdjustmentSliderRow(
                        label = "Sharpness",
                        valueText = "${(page.adjustments.sharpness * 100).roundToInt()}%",
                        value = page.adjustments.sharpness,
                        valueRange = 0f..1f,
                        onValueChange = { v -> onAdjustmentsChanged { it.copy(sharpness = v) } },
                        testTag = "slider_sharpness"
                    )
                }
            }
        }
    }
}

@Composable
private fun AdjustmentSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    val colors = FlippTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, style = FlippTheme.typography.labelMd, color = MaterialTheme.colorScheme.onSurface)
            Text(text = valueText, style = FlippTheme.typography.monoSm, color = colors.onSurfaceVariant)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.onSurface,
                activeTrackColor = colors.shadowPink,
                inactiveTrackColor = colors.surfaceContainer
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .testTag(testTag)
                .semantics { contentDescription = "$label adjustment" }
        )
    }
}
