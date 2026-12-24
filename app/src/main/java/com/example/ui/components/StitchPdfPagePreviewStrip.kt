package com.example.ui.components

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.loadPdfThumbnailRange
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippExtendedColors
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import androidx.compose.material3.MaterialTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlin.math.abs

private const val MAX_CACHED_STRIP_THUMBNAILS = 28
private const val STRIP_THUMB_BATCH_SIZE = 8

/**
 * Standardized Flipp PDF Page Preview carousel shared across Stage 2 screens
 * (`PDF to Images`, `Compress PDF`, `PDF to Word`, etc.):
 * - Displays 3 crisp full page preview cards across the primary viewport and, whenever `totalPages > 3`,
 *   sizes a 4th peeking card cleanly at the right edge with progressive Gaussian/frosted blur so users
 *   immediately see there are more pages to browse by scrolling sideways.
 * - Lazily streams visible & lookahead page thumbnails via [loadPdfThumbnailRange] instead of blocking
 *   file-selection or capping previews at 4 pages.
 */
@Composable
fun StitchPdfPagePreviewStrip(
    pdfUri: Uri?,
    totalPages: Int,
    testTagPrefix: String,
    modifier: Modifier = Modifier
) {
    if (pdfUri == null || totalPages <= 0) return

    val context = LocalContext.current
    val colors = FlippTheme.colors
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    val pageThumbnails = remember(pdfUri) { mutableStateMapOf<Int, ImageBitmap>() }

    LaunchedEffect(pdfUri, totalPages) {
        snapshotFlow {
            val visible = listState.layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) {
                0 to minOf(totalPages - 1, STRIP_THUMB_BATCH_SIZE - 1)
            } else {
                visible.first().index to visible.last().index
            }
        }
            .distinctUntilChanged()
            .collectLatest { (firstVisible, lastVisible) ->
                val windowStart = (firstVisible - 2).coerceAtLeast(0)
                val windowEnd = (lastVisible + STRIP_THUMB_BATCH_SIZE).coerceAtMost(totalPages - 1)
                val missingIndices = (windowStart..windowEnd).filter { idx -> !pageThumbnails.containsKey(idx) }
                if (missingIndices.isEmpty()) return@collectLatest

                val batchStart = missingIndices.first()
                val batchEnd = missingIndices.last().coerceAtMost(batchStart + STRIP_THUMB_BATCH_SIZE - 1)
                val batchCount = (batchEnd - batchStart + 1).coerceAtLeast(1)

                val rendered = withContext(Dispatchers.IO) {
                    loadPdfThumbnailRange(
                        context = context,
                        pdfUri = pdfUri,
                        startPage = batchStart,
                        count = batchCount,
                        maxThumbEdge = 340
                    )
                }
                if (rendered.isNotEmpty()) {
                    rendered.forEach { (idx, bmp) ->
                        pageThumbnails[idx] = bmp.asImageBitmap()
                    }
                    if (pageThumbnails.size > MAX_CACHED_STRIP_THUMBNAILS) {
                        val anchor = (firstVisible + lastVisible) / 2
                        val toRemove = pageThumbnails.keys
                            .sortedByDescending { abs(it - anchor) }
                            .take(pageThumbnails.size - MAX_CACHED_STRIP_THUMBNAILS)
                        toRemove.forEach { pageThumbnails.remove(it) }
                    }
                }
            }
    }

    DisposableEffect(pdfUri) {
        onDispose {
            pageThumbnails.clear()
        }
    }

    val canScrollForward by remember(totalPages) {
        derivedStateOf {
            if (totalPages <= 3) {
                false
            } else if (listState.layoutInfo.visibleItemsInfo.isEmpty()) {
                true
            } else {
                listState.canScrollForward
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Page preview",
                style = FlippTheme.typography.titleMd,
                color = InkColor
            )
            Box(
                modifier = Modifier
                    .background(colors.surfaceContainerLowest, CircleShape)
                    .border(FlippBorders.Ui, InkColor, CircleShape)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (totalPages == 1) "1 page" else "All $totalPages pages",
                    style = FlippTheme.typography.labelSm,
                    color = InkColor
                )
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val gap = FlippSpacing.GutterSm
            // Exactly 3 full cards + ~42% of the 4th card peeking cleanly at the trailing edge
            val cardWidth = if (totalPages <= 3) {
                ((maxWidth - gap * 2) / 3f).coerceIn(76.dp, 128.dp)
            } else {
                ((maxWidth - gap * 3) / 3.42f).coerceIn(72.dp, 118.dp)
            }
            val cardHeight = (cardWidth * 1.32f).coerceIn(104.dp, 146.dp)
            val blurEdgeThresholdPx = with(density) { (cardWidth * 0.75f).toPx() }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(cardHeight)
                    .clipHorizontalViewport()
            ) {
                LazyRow(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .elasticOverscroll(Orientation.Horizontal)
                        .testTag("${testTagPrefix}_pages_preview_list"),
                    contentPadding = PaddingValues(end = if (totalPages > 3) gap else 0.dp),
                    horizontalArrangement = Arrangement.spacedBy(gap)
                ) {
                    items(count = totalPages, key = { idx -> idx }) { pageIndex ->
                        val pageNumber = pageIndex + 1
                        val thumb = pageThumbnails[pageIndex]

                        val isTrailingPeekBlurred by remember(pageIndex, totalPages, blurEdgeThresholdPx) {
                            derivedStateOf {
                                if (totalPages <= 3 || !canScrollForward) {
                                    false
                                } else {
                                    val visible = listState.layoutInfo.visibleItemsInfo
                                    if (visible.isEmpty()) {
                                        pageIndex == 3
                                    } else {
                                        val viewportEnd = listState.layoutInfo.viewportEndOffset
                                        val itemInfo = visible.firstOrNull { it.index == pageIndex }
                                        itemInfo != null && (itemInfo.offset + itemInfo.size) > (viewportEnd - blurEdgeThresholdPx)
                                    }
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .width(cardWidth)
                                .height(cardHeight)
                                .clip(RoundedCornerShape(14.dp))
                                .testTag("${testTagPrefix}_page_preview_$pageNumber")
                                .semantics {
                                    contentDescription = "Page $pageNumber preview"
                                }
                        ) {
                            PreviewPageCardBody(
                                pageNumber = pageNumber,
                                thumb = thumb,
                                colors = colors
                            )

                            // Progressive horizontal blur over the peeking 4th trailing card while scrollable
                            if (isTrailingPeekBlurred) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            compositingStrategy = CompositingStrategy.Offscreen
                                        }
                                        .drawWithContent {
                                            drawContent()
                                            drawRect(
                                                brush = Brush.horizontalGradient(
                                                    0.0f to Color.Transparent,
                                                    0.22f to Color.Black.copy(alpha = 0.6f),
                                                    0.70f to Color.Black,
                                                    1.0f to Color.Black
                                                ),
                                                blendMode = BlendMode.DstIn
                                            )
                                        }
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .blur(
                                                radius = 8.dp,
                                                edgeTreatment = BlurredEdgeTreatment.Rectangle
                                            )
                                    ) {
                                        PreviewPageCardBody(
                                            pageNumber = pageNumber,
                                            thumb = thumb,
                                            colors = colors
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Frosted cream progressive edge mist + directional cue while more pages remain ahead
                if (canScrollForward) {
                    val backdropMist = MaterialTheme.colorScheme.background
                    val veilWidth = (cardWidth * 0.62f).coerceIn(48.dp, 76.dp)
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .width(veilWidth)
                            .fillMaxHeight()
                            .background(
                                Brush.horizontalGradient(
                                    0.0f to Color.Transparent,
                                    0.45f to backdropMist.copy(alpha = 0.45f),
                                    1.0f to backdropMist.copy(alpha = 0.88f)
                                )
                            )
                            .testTag("${testTagPrefix}_scroll_blur_hint")
                            .semantics {
                                contentDescription = "Scroll right to preview all $totalPages pages"
                            },
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .size(28.dp)
                                .background(colors.candyYellow, CircleShape)
                                .border(FlippBorders.Ui, InkColor, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = InkColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewPageCardBody(
    pageNumber: Int,
    thumb: ImageBitmap?,
    colors: FlippExtendedColors
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceContainerLowest)
            .border(FlippBorders.Ui, InkColor, RoundedCornerShape(14.dp))
    ) {
        if (thumb != null) {
            Image(
                bitmap = thumb,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.surfaceContainerLow),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "P$pageNumber",
                    style = FlippTheme.typography.labelMd,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Clip
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp)
                .background(colors.candyYellow, CircleShape)
                .border(1.dp, InkColor, CircleShape)
                .padding(horizontal = 7.dp, vertical = 2.dp)
        ) {
            Text(
                text = "$pageNumber",
                style = FlippTheme.typography.labelSm,
                color = InkColor
            )
        }
    }
}
