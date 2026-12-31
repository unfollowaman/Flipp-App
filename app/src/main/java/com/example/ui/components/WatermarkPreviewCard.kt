package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.AppLogger
import com.example.ImageUtils
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val DEFAULT_PREVIEW_PAGE_WIDTH_PT = 595f
private const val DEFAULT_PREVIEW_PAGE_HEIGHT_PT = 842f

private data class WatermarkPreviewSurfaceData(
    val imageBitmap: ImageBitmap?,
    val widthPt: Float,
    val heightPt: Float
) {
    val aspectRatio: Float
        get() = (widthPt / heightPt.coerceAtLeast(1f)).coerceIn(0.55f, 1.75f)
}

/**
 * Live WYSIWYG watermark preview card placed directly beneath the selected document card.
 *
 * Performance & visual accuracy design:
 * - Decodes/renders the base PDF page or image once per URI / page index on `Dispatchers.IO`.
 * - Renders the watermark overlay directly in Compose `Canvas` matching exact coordinate math from
 *   `PdfUtils.addWatermarkToPdf` (counter-clockwise PDF angles & 3x4 tiled grid) and
 *   `ImageUtils.addWatermark` (anchor positioning, rotation, font scale, logo bitmap, and opacity).
 * - Tapping the sheet opens an enlarged inspection dialog while preserving 60fps zero-flicker
 *   updates as the user types or drags sliders.
 */
@Composable
fun WatermarkLivePreviewCard(
    fileUri: Uri?,
    isPdfTarget: Boolean,
    totalPages: Int,
    previewPageIndex: Int,
    onPreviewPageChange: (Int) -> Unit,
    watermarkText: String,
    pdfPlacementLabel: String,
    pdfRotation: Float,
    pdfTiled: Boolean,
    fontSize: Float,
    opacity: Float,
    imageWatermarkType: String,
    watermarkImageUri: Uri?,
    textColorHex: String,
    imageRotation: Float,
    imagePosition: String,
    modifier: Modifier = Modifier
) {
    if (fileUri == null) return

    val context = LocalContext.current
    val colors = FlippTheme.colors
    val safePageCount = if (isPdfTarget) totalPages.coerceAtLeast(1) else 1
    val clampedPageIndex = previewPageIndex.coerceIn(0, safePageCount - 1)

    var baseSurface by remember(fileUri) { mutableStateOf<WatermarkPreviewSurfaceData?>(null) }
    var isLoadingBase by remember(fileUri) { mutableStateOf(true) }
    var logoBitmap by remember(watermarkImageUri) { mutableStateOf<Bitmap?>(null) }
    var showZoomDialog by remember { mutableStateOf(false) }

    LaunchedEffect(fileUri, isPdfTarget, clampedPageIndex) {
        isLoadingBase = true
        val loaded = withContext(Dispatchers.IO) {
            if (isPdfTarget) {
                loadPdfWatermarkPreviewSurface(
                    context = context,
                    pdfUri = fileUri,
                    pageIndex = clampedPageIndex,
                    maxEdge = 680
                )
            } else {
                loadImageWatermarkPreviewSurface(
                    context = context,
                    imageUri = fileUri,
                    maxEdge = 720
                )
            }
        }
        baseSurface = loaded
        isLoadingBase = false
    }

    LaunchedEffect(watermarkImageUri, isPdfTarget, imageWatermarkType) {
        if (!isPdfTarget && imageWatermarkType == "image" && watermarkImageUri != null) {
            logoBitmap = withContext(Dispatchers.IO) {
                try {
                    ImageUtils.decodeNormalizedBitmap(
                        context = context,
                        uri = watermarkImageUri,
                        maxDimension = 320
                    )
                } catch (e: Exception) {
                    AppLogger.w("WatermarkPreviewCard", "Failed to decode watermark logo preview", e)
                    null
                }
            }
        } else {
            logoBitmap = null
        }
    }

    DisposableEffect(fileUri) {
        onDispose {
            baseSurface = null
        }
    }

    DisposableEffect(watermarkImageUri) {
        onDispose {
            logoBitmap = null
        }
    }

    val effectiveSurface = baseSurface ?: WatermarkPreviewSurfaceData(
        imageBitmap = null,
        widthPt = DEFAULT_PREVIEW_PAGE_WIDTH_PT,
        heightPt = DEFAULT_PREVIEW_PAGE_HEIGHT_PT
    )
    val summaryText = remember(
        isPdfTarget,
        pdfPlacementLabel,
        fontSize,
        opacity,
        imageWatermarkType,
        imagePosition
    ) {
        val opacityPct = "${(opacity * 100).toInt()}%"
        if (isPdfTarget) {
            "$pdfPlacementLabel • ${fontSize.toInt()} pt • $opacityPct"
        } else if (imageWatermarkType == "text") {
            "Text • $opacityPct"
        } else {
            "Logo • $opacityPct"
        }
    }
    val hasWatermarkContent = if (isPdfTarget || imageWatermarkType == "text") {
        watermarkText.isNotBlank()
    } else {
        logoBitmap != null
    }
    val emptyWatermarkPrompt = when {
        isPdfTarget || imageWatermarkType == "text" ->
            if (watermarkText.isBlank()) "Type watermark text below to preview" else null
        watermarkImageUri == null -> "Choose a watermark logo below to preview"
        else -> null
    }

    StitchConfigCard(
        containerColor = colors.surfaceContainerLowest,
        modifier = modifier.testTag("watermark_preview_card")
    ) {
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
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Live preview",
                        style = FlippTheme.typography.titleMd,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = summaryText,
                        style = FlippTheme.typography.monoSm,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("watermark_preview_summary")
                    )
                }

                if (isPdfTarget && safePageCount > 1) {
                    WatermarkPageStepper(
                        currentPage = clampedPageIndex + 1,
                        totalPages = safePageCount,
                        onPrevious = { onPreviewPageChange((clampedPageIndex - 1).coerceAtLeast(0)) },
                        onNext = { onPreviewPageChange((clampedPageIndex + 1).coerceAtMost(safePageCount - 1)) }
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .background(colors.candyYellow, CircleShape)
                            .border(FlippBorders.Compact, MaterialTheme.colorScheme.outline, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (isPdfTarget) "Page 1" else "Preview",
                            style = FlippTheme.typography.labelSm,
                            color = colors.onCandyYellow
                        )
                    }
                }
            }

            // Crisp paper-mat stage framing the live watermarked sheet
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(198.dp)
                    .clip(RoundedCornerShape(FlippRadius.Default))
                    .background(colors.surfaceContainerLow)
                    .border(FlippBorders.Hairline, colors.outlineVariant, RoundedCornerShape(FlippRadius.Default))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                WatermarkPreviewSheet(
                    surfaceData = effectiveSurface,
                    isLoading = isLoadingBase,
                    isPdfTarget = isPdfTarget,
                    watermarkText = watermarkText,
                    pdfRotation = pdfRotation,
                    pdfTiled = pdfTiled,
                    fontSize = fontSize,
                    opacity = opacity,
                    imageWatermarkType = imageWatermarkType,
                    logoBitmap = logoBitmap,
                    textColorHex = textColorHex,
                    imageRotation = imageRotation,
                    imagePosition = imagePosition,
                    shadowOffset = FlippShadow.Sm,
                    onClick = { showZoomDialog = true },
                    sheetTestTag = "watermark_preview_sheet",
                    canvasTestTag = "watermark_preview_canvas"
                )

                if (emptyWatermarkPrompt != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .background(colors.candyYellow, CircleShape)
                            .border(FlippBorders.Compact, MaterialTheme.colorScheme.outline, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .testTag("watermark_preview_empty_notice")
                    ) {
                        Text(
                            text = emptyWatermarkPrompt,
                            style = FlippTheme.typography.labelSm,
                            color = colors.onCandyYellow
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (hasWatermarkContent) "Updates live as you edit" else "Preview ready",
                    style = FlippTheme.typography.bodyMd,
                    color = colors.onSurfaceVariant
                )
                Text(
                    text = "Tap sheet to enlarge",
                    style = FlippTheme.typography.labelSm,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }

    if (showZoomDialog) {
        Dialog(
            onDismissRequest = { showZoomDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .widthIn(max = 520.dp)
                    .testTag("watermark_preview_dialog")
            ) {
                CandyShadowSurface(
                    containerColor = colors.surfaceContainerLowest,
                    shadowOffset = FlippShadow.Lg,
                    shape = RoundedCornerShape(FlippRadius.Xl),
                    modifier = Modifier.fillMaxWidth()
                ) {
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Watermark preview",
                                    style = FlippTheme.typography.titleLg,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = summaryText,
                                    style = FlippTheme.typography.monoSm,
                                    color = colors.onSurfaceVariant
                                )
                            }
                            if (isPdfTarget && safePageCount > 1) {
                                WatermarkPageStepper(
                                    currentPage = clampedPageIndex + 1,
                                    totalPages = safePageCount,
                                    onPrevious = { onPreviewPageChange((clampedPageIndex - 1).coerceAtLeast(0)) },
                                    onNext = { onPreviewPageChange((clampedPageIndex + 1).coerceAtMost(safePageCount - 1)) },
                                    tagSuffix = "_dialog"
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(360.dp)
                                .clip(RoundedCornerShape(FlippRadius.Default))
                                .background(colors.surfaceContainerLow)
                                .border(FlippBorders.Hairline, colors.outlineVariant, RoundedCornerShape(FlippRadius.Default))
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            WatermarkPreviewSheet(
                                surfaceData = effectiveSurface,
                                isLoading = isLoadingBase,
                                isPdfTarget = isPdfTarget,
                                watermarkText = watermarkText,
                                pdfRotation = pdfRotation,
                                pdfTiled = pdfTiled,
                                fontSize = fontSize,
                                opacity = opacity,
                                imageWatermarkType = imageWatermarkType,
                                logoBitmap = logoBitmap,
                                textColorHex = textColorHex,
                                imageRotation = imageRotation,
                                imagePosition = imagePosition,
                                shadowOffset = FlippShadow.Md,
                                onClick = null,
                                sheetTestTag = "watermark_preview_dialog_sheet",
                                canvasTestTag = "watermark_preview_dialog_canvas"
                            )
                        }

                        CandyPillButton(
                            text = "Close Preview",
                            onClick = { showZoomDialog = false },
                            containerColor = colors.candyYellow,
                            contentColor = colors.onCandyYellow,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "watermark_preview_dialog_close"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WatermarkPageStepper(
    currentPage: Int,
    totalPages: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    tagSuffix: String = ""
) {
    val colors = FlippTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        CandyIconButton(
            icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
            contentDescription = "Previous preview page",
            onClick = onPrevious,
            enabled = currentPage > 1,
            visualSize = 32.dp,
            shadowOffset = FlippShadow.Xs,
            containerColor = colors.surfaceContainerLow,
            testTag = "watermark_preview_prev_page$tagSuffix"
        )
        Box(
            modifier = Modifier
                .background(colors.candyYellow, CircleShape)
                .border(FlippBorders.Compact, MaterialTheme.colorScheme.outline, CircleShape)
                .padding(horizontal = 10.dp, vertical = 4.dp)
                .semantics(mergeDescendants = true) {}
                .testTag("watermark_preview_page_indicator$tagSuffix")
        ) {
            Text(
                text = "$currentPage / $totalPages",
                style = FlippTheme.typography.monoSm,
                color = colors.onCandyYellow
            )
        }
        CandyIconButton(
            icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = "Next preview page",
            onClick = onNext,
            enabled = currentPage < totalPages,
            visualSize = 32.dp,
            shadowOffset = FlippShadow.Xs,
            containerColor = colors.surfaceContainerLow,
            testTag = "watermark_preview_next_page$tagSuffix"
        )
    }
}

@Composable
private fun WatermarkPreviewSheet(
    surfaceData: WatermarkPreviewSurfaceData,
    isLoading: Boolean,
    isPdfTarget: Boolean,
    watermarkText: String,
    pdfRotation: Float,
    pdfTiled: Boolean,
    fontSize: Float,
    opacity: Float,
    imageWatermarkType: String,
    logoBitmap: Bitmap?,
    textColorHex: String,
    imageRotation: Float,
    imagePosition: String,
    shadowOffset: Dp,
    onClick: (() -> Unit)?,
    sheetTestTag: String,
    canvasTestTag: String
) {
    val colors = FlippTheme.colors
    val textPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val imagePaint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    val boundsRect = remember { Rect() }
    val bitmapMatrix = remember { Matrix() }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val containerAspect = if (maxHeight > 0.dp) maxWidth / maxHeight else 1f
        val sheetModifier = if (surfaceData.aspectRatio >= containerAspect) {
            Modifier
                .fillMaxWidth()
                .aspectRatio(surfaceData.aspectRatio, matchHeightConstraintsFirst = false)
        } else {
            Modifier
                .fillMaxHeight()
                .aspectRatio(surfaceData.aspectRatio, matchHeightConstraintsFirst = true)
        }

        val interactiveModifier = if (onClick != null) {
            Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = androidx.compose.material3.ripple(bounded = true, color = InkColor),
                role = Role.Button,
                onClickLabel = "Enlarge watermark preview",
                onClick = onClick
            )
        } else {
            Modifier
        }

        Box(
            modifier = sheetModifier
                .then(interactiveModifier)
                .padding(end = shadowOffset, bottom = shadowOffset)
                .testTag(sheetTestTag)
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .offset(x = shadowOffset, y = shadowOffset)
                    .background(colors.shadow, RoundedCornerShape(10.dp))
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White)
                    .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
            ) {
                val bmp = surfaceData.imageBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = "Document page preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    // Clean paper skeleton lines while PDFRenderer/decoder finishes loading
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.55f)
                                .height(8.dp)
                                .background(colors.surfaceContainerLow, CircleShape)
                        )
                        repeat(5) { idx ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(if (idx == 4) 0.72f else 1f)
                                    .height(5.dp)
                                    .background(colors.surfaceContainerLow, CircleShape)
                            )
                        }
                        if (isLoading) {
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Rendering...",
                                    style = FlippTheme.typography.labelSm,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Canvas(
                    modifier = Modifier
                        .matchParentSize()
                        .clipToBounds()
                        .testTag(canvasTestTag)
                ) {
                    val width = size.width
                    val height = size.height
                    if (width <= 1f || height <= 1f) return@Canvas

                    val safeOpacity = opacity.coerceIn(0.05f, 1f)
                    val alphaInt = (safeOpacity * 255f).toInt().coerceIn(12, 255)
                    val trimmedText = watermarkText.trim()

                    drawIntoCanvas { composeCanvas ->
                        val nativeCanvas = composeCanvas.nativeCanvas
                        if (isPdfTarget) {
                            if (trimmedText.isEmpty()) return@drawIntoCanvas
                            val ptToPx = width / surfaceData.widthPt.coerceAtLeast(100f)
                            textPaint.color = AndroidColor.BLACK
                            textPaint.alpha = alphaInt
                            textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                            textPaint.textAlign = Paint.Align.CENTER

                            if (pdfTiled) {
                                val tileFontSizePt = (fontSize * 0.65f).coerceIn(14f, 44f)
                                textPaint.textSize = (tileFontSizePt * ptToPx).coerceAtLeast(4f)
                                val baselineOffset = -(textPaint.descent() + textPaint.ascent()) / 2f
                                val cols = 3
                                val rows = 4
                                val stepX = width / cols
                                val stepY = height / rows
                                for (row in 0 until rows) {
                                    for (col in 0 until cols) {
                                        val cx = (col + 0.5f) * stepX
                                        val cy = (row + 0.5f) * stepY
                                        nativeCanvas.save()
                                        nativeCanvas.rotate(-pdfRotation, cx, cy)
                                        nativeCanvas.drawText(trimmedText, cx, cy + baselineOffset, textPaint)
                                        nativeCanvas.restore()
                                    }
                                }
                            } else {
                                textPaint.textSize = (fontSize * ptToPx).coerceAtLeast(6f)
                                val baselineOffset = -(textPaint.descent() + textPaint.ascent()) / 2f
                                val cx = width / 2f
                                val cy = height / 2f
                                nativeCanvas.save()
                                nativeCanvas.rotate(-pdfRotation, cx, cy)
                                nativeCanvas.drawText(trimmedText, cx, cy + baselineOffset, textPaint)
                                nativeCanvas.restore()
                            }
                        } else {
                            val normalizedSize = (fontSize / 48f).coerceIn(0.35f, 2.5f)
                            val margin = (width * 0.05f).coerceAtLeast(4f)
                            if (imageWatermarkType == "text") {
                                if (trimmedText.isEmpty()) return@drawIntoCanvas
                                textPaint.color = try {
                                    AndroidColor.parseColor(textColorHex)
                                } catch (_: Exception) {
                                    AndroidColor.BLACK
                                }
                                textPaint.alpha = alphaInt
                                textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                                textPaint.textAlign = Paint.Align.LEFT
                                textPaint.textSize = (width * 0.05f * normalizedSize).coerceAtLeast(4f)

                                textPaint.getTextBounds(trimmedText, 0, trimmedText.length, boundsRect)
                                val textWidth = textPaint.measureText(trimmedText)
                                val textHeight = boundsRect.height().toFloat().coerceAtLeast(textPaint.textSize * 0.7f)

                                val x = when {
                                    imagePosition.contains("left") -> margin
                                    imagePosition.contains("right") -> width - textWidth - margin
                                    else -> (width - textWidth) / 2f
                                }
                                val y = when {
                                    imagePosition.contains("top") -> margin + textHeight
                                    imagePosition.contains("bottom") -> height - margin
                                    else -> (height + textHeight) / 2f
                                }

                                nativeCanvas.save()
                                nativeCanvas.rotate(imageRotation, x + textWidth / 2f, y - textHeight / 2f)
                                nativeCanvas.drawText(trimmedText, x, y, textPaint)
                                nativeCanvas.restore()
                            } else if (imageWatermarkType == "image" && logoBitmap != null && !logoBitmap.isRecycled) {
                                val targetWmWidth = (width * 0.2f * normalizedSize).coerceIn(8f, width)
                                val scale = targetWmWidth / logoBitmap.width.toFloat().coerceAtLeast(1f)
                                val targetWmHeight = (logoBitmap.height * scale).coerceAtLeast(4f)

                                val x = when {
                                    imagePosition.contains("left") -> margin
                                    imagePosition.contains("right") -> width - targetWmWidth - margin
                                    else -> (width - targetWmWidth) / 2f
                                }
                                val y = when {
                                    imagePosition.contains("top") -> margin
                                    imagePosition.contains("bottom") -> height - targetWmHeight - margin
                                    else -> (height - targetWmHeight) / 2f
                                }

                                val scaleX = targetWmWidth / logoBitmap.width.toFloat().coerceAtLeast(1f)
                                val scaleY = targetWmHeight / logoBitmap.height.toFloat().coerceAtLeast(1f)
                                bitmapMatrix.reset()
                                bitmapMatrix.postScale(scaleX, scaleY)
                                bitmapMatrix.postTranslate(x, y)
                                bitmapMatrix.postRotate(imageRotation, x + targetWmWidth / 2f, y + targetWmHeight / 2f)

                                imagePaint.alpha = alphaInt
                                nativeCanvas.drawBitmap(logoBitmap, bitmapMatrix, imagePaint)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun loadPdfWatermarkPreviewSurface(
    context: Context,
    pdfUri: Uri,
    pageIndex: Int,
    maxEdge: Int
): WatermarkPreviewSurfaceData? {
    return try {
        context.contentResolver.openFileDescriptor(pdfUri, "r")?.use { pfd ->
            val renderer = try {
                PdfRenderer(pfd)
            } catch (_: SecurityException) {
                return null
            }
            try {
                if (renderer.pageCount <= 0) return null
                val targetIndex = pageIndex.coerceIn(0, renderer.pageCount - 1)
                val page = renderer.openPage(targetIndex)
                try {
                    val pageWidthPt = page.width.toFloat().coerceAtLeast(100f)
                    val pageHeightPt = page.height.toFloat().coerceAtLeast(100f)
                    val longest = maxOf(pageWidthPt, pageHeightPt)
                    val scale = (maxEdge.toFloat() / longest).coerceAtMost(2f)
                    val bmpW = (pageWidthPt * scale).toInt().coerceAtLeast(1)
                    val bmpH = (pageHeightPt * scale).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(AndroidColor.WHITE)
                    try {
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        WatermarkPreviewSurfaceData(
                            imageBitmap = bitmap.asImageBitmap(),
                            widthPt = pageWidthPt,
                            heightPt = pageHeightPt
                        )
                    } catch (t: Throwable) {
                        if (!bitmap.isRecycled) bitmap.recycle()
                        throw t
                    }
                } finally {
                    page.close()
                }
            } finally {
                renderer.close()
            }
        }
    } catch (e: Exception) {
        AppLogger.w("WatermarkPreviewCard", "Failed rendering PDF watermark preview", e)
        null
    }
}

private fun loadImageWatermarkPreviewSurface(
    context: Context,
    imageUri: Uri,
    maxEdge: Int
): WatermarkPreviewSurfaceData? {
    return try {
        val bitmap = ImageUtils.decodeNormalizedBitmap(context, imageUri, maxEdge) ?: return null
        WatermarkPreviewSurfaceData(
            imageBitmap = bitmap.asImageBitmap(),
            widthPt = bitmap.width.toFloat().coerceAtLeast(100f),
            heightPt = bitmap.height.toFloat().coerceAtLeast(100f)
        )
    } catch (e: Exception) {
        AppLogger.w("WatermarkPreviewCard", "Failed decoding image watermark preview", e)
        null
    }
}
