package com.example.scanner.ui

import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.navigation.LocalGenieAnchorRegistry
import com.example.navigation.trackGenieBackButtonBounds
import com.example.scanner.ScannedPage
import com.example.scanner.ScannedPageSource
import com.example.ui.components.CandyComicSpark
import com.example.ui.components.CandyIconButton
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyPillButton
import com.example.ui.components.CandyShadowSurface
import com.example.ui.components.clipVerticalViewport
import com.example.ui.components.elasticOverscroll
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme

/**
 * Stage B: Multi-Page Document Review & Management screen.
 * Supports thumbnails, reordering, rotation, duplication, replacement, deletion,
 * adding scanned pages, importing PDFs/images, per-page editing/annotation, and exporting.
 */
@Composable
fun DocumentReviewView(
    pages: List<ScannedPage>,
    thumbnails: Map<String, Bitmap>,
    onBack: () -> Unit,
    onAddScan: () -> Unit,
    onImportFiles: () -> Unit,
    onMovePage: (Int, Int) -> Unit,
    onRotatePage: (String) -> Unit,
    onEditPage: (String) -> Unit,
    onAnnotatePage: (String) -> Unit,
    onDuplicatePage: (String) -> Unit,
    onReplaceWithCamera: (String) -> Unit,
    onReplaceWithImport: (String) -> Unit,
    onShareSinglePage: (String) -> Unit,
    onRequestDeletePage: (String) -> Unit,
    onProceedToExport: () -> Unit
) {
    val colors = FlippTheme.colors
    val genieRegistry = LocalGenieAnchorRegistry.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("scanner_document_review_screen")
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
                contentDescription = "Back",
                onClick = {
                    genieRegistry?.armBackButtonExit()
                    onBack()
                },
                modifier = Modifier.trackGenieBackButtonBounds(),
                testTag = "review_back_button"
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXs)
            ) {
                Text(
                    text = "Document (${pages.size})",
                    style = FlippTheme.typography.headlineMd,
                    color = MaterialTheme.colorScheme.onSurface
                )
                CandyComicSpark()
            }
            CandyPillButton(
                text = "Export",
                onClick = onProceedToExport,
                containerColor = if (pages.isNotEmpty()) colors.candyYellow else colors.surfaceContainerLow,
                contentColor = if (pages.isNotEmpty()) colors.onCandyYellow else MaterialTheme.colorScheme.onSurface,
                visualHeight = 40.dp,
                testTag = "review_export_button"
            )
        }

        if (pages.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(FlippSpacing.PageMargin),
                contentAlignment = Alignment.Center
            ) {
                CandyShadowSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 440.dp)
                        .testTag("review_empty_state"),
                    containerColor = colors.surfaceContainerLowest,
                    borderColor = MaterialTheme.colorScheme.outline,
                    shadowColor = colors.shadow,
                    shadowOffset = FlippShadow.Md,
                    shape = RoundedCornerShape(FlippRadius.Lg)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterXl),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                    ) {
                        Text(
                            text = "No Pages Yet",
                            style = FlippTheme.typography.headlineMd,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Scan a paper document with your camera or import existing PDFs and photos to build your document.",
                            style = FlippTheme.typography.bodyMd,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        CandyPillButton(
                            text = "Scan with Camera",
                            leadingIcon = CandyIcons.CameraAlt,
                            onClick = onAddScan,
                            containerColor = colors.candyYellow,
                            contentColor = colors.onCandyYellow,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "empty_scan_button"
                        )
                        CandyPillButton(
                            text = "Import PDF / Images",
                            leadingIcon = CandyIcons.Image,
                            onClick = onImportFiles,
                            containerColor = colors.candyBlue,
                            contentColor = colors.onCandyBlue,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "empty_import_button"
                        )
                    }
                }
            }
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipVerticalViewport()
            ) {
                val columns = when {
                    maxWidth >= 840.dp -> 3
                    maxWidth >= 540.dp -> 2
                    else -> 1
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier
                        .fillMaxSize()
                        .elasticOverscroll(Orientation.Vertical)
                        .testTag("review_pages_grid"),
                    contentPadding = PaddingValues(
                        horizontal = FlippSpacing.PageMargin,
                        vertical = FlippSpacing.GutterSm
                    ),
                    horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd),
                    verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                ) {
                    itemsIndexed(pages, key = { _, page -> page.id }) { index, page ->
                        ReviewPageCard(
                            page = page,
                            pageIndex = index,
                            totalPages = pages.size,
                            thumbnail = thumbnails[page.id],
                            onMoveEarlier = { onMovePage(index, index - 1) },
                            onMoveLater = { onMovePage(index, index + 1) },
                            onRotate = { onRotatePage(page.id) },
                            onEdit = { onEditPage(page.id) },
                            onAnnotate = { onAnnotatePage(page.id) },
                            onDuplicate = { onDuplicatePage(page.id) },
                            onReplaceCamera = { onReplaceWithCamera(page.id) },
                            onReplaceImport = { onReplaceWithImport(page.id) },
                            onShareSingle = { onShareSinglePage(page.id) },
                            onDelete = { onRequestDeletePage(page.id) }
                        )
                    }
                }
            }
        }

        // Persistent Bottom Action Dock
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = FlippSpacing.PageMargin, vertical = FlippSpacing.GutterSm),
            horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CandyPillButton(
                text = "Add Scan",
                leadingIcon = CandyIcons.CameraAlt,
                onClick = onAddScan,
                containerColor = colors.candyMint,
                contentColor = colors.onCandyMint,
                modifier = Modifier.weight(1f),
                testTag = "review_add_scan_button"
            )
            CandyPillButton(
                text = "Import",
                leadingIcon = Icons.Rounded.Add,
                onClick = onImportFiles,
                containerColor = colors.candyBlue,
                contentColor = colors.onCandyBlue,
                modifier = Modifier.weight(1f),
                testTag = "review_import_button"
            )
        }
    }
}

@Composable
private fun ReviewPageCard(
    page: ScannedPage,
    pageIndex: Int,
    totalPages: Int,
    thumbnail: Bitmap?,
    onMoveEarlier: () -> Unit,
    onMoveLater: () -> Unit,
    onRotate: () -> Unit,
    onEdit: () -> Unit,
    onAnnotate: () -> Unit,
    onDuplicate: () -> Unit,
    onReplaceCamera: () -> Unit,
    onReplaceImport: () -> Unit,
    onShareSingle: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = FlippTheme.colors
    CandyShadowSurface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("review_page_card_${pageIndex + 1}"),
        containerColor = colors.surfaceContainerLowest,
        borderColor = MaterialTheme.colorScheme.outline,
        shadowColor = colors.shadow,
        shadowOffset = FlippShadow.DropZone,
        shape = RoundedCornerShape(FlippRadius.Md)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(FlippSpacing.GutterMd),
            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXs)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Page Thumbnail
                Box(
                    modifier = Modifier
                        .size(width = 76.dp, height = 104.dp)
                        .clip(RoundedCornerShape(FlippRadius.Default))
                        .background(colors.surfaceContainerLow)
                        .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(FlippRadius.Default)),
                    contentAlignment = Alignment.Center
                ) {
                    val validThumbnail = thumbnail?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
                    if (validThumbnail != null) {
                        Image(
                            bitmap = validThumbnail.asImageBitmap(),
                            contentDescription = "Page ${pageIndex + 1} preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .aspectRatio(validThumbnail.width.toFloat() / validThumbnail.height.coerceAtLeast(1).toFloat(), matchHeightConstraintsFirst = false)
                        )
                    } else {
                        Icon(
                            imageVector = CandyIcons.Description,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    // Page number chip
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(4.dp)
                            .clip(CircleShape)
                            .background(colors.candyYellow)
                            .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "${pageIndex + 1}",
                            style = FlippTheme.typography.monoSm,
                            color = colors.onCandyYellow
                        )
                    }
                }

                // Page Metadata
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = page.sourceLabel,
                        style = FlippTheme.typography.titleMd,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val tagText = buildString {
                        append(if (page.source is ScannedPageSource.ImportedPdfPage) "PDF" else "SCAN")
                        append(" • ${page.adjustments.preset.label}")
                        if (page.annotations.hasAnnotations) {
                            append(" • Ink")
                        }
                    }
                    Text(
                        text = tagText,
                        style = FlippTheme.typography.monoSm,
                        color = colors.onSurfaceVariant
                    )
                }
            }

            // Reorder, Rotate & Delete Icon Row (full width so all 4x48dp targets fit on 320dp screens)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onMoveEarlier,
                    enabled = pageIndex > 0,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("page_move_up_${pageIndex + 1}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = "Move page ${pageIndex + 1} earlier",
                        tint = if (pageIndex > 0) MaterialTheme.colorScheme.onSurface else colors.outlineVariant
                    )
                }
                IconButton(
                    onClick = onMoveLater,
                    enabled = pageIndex < totalPages - 1,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("page_move_down_${pageIndex + 1}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Move page ${pageIndex + 1} later",
                        tint = if (pageIndex < totalPages - 1) MaterialTheme.colorScheme.onSurface else colors.outlineVariant
                    )
                }
                IconButton(
                    onClick = onRotate,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("page_rotate_${pageIndex + 1}")
                ) {
                    Icon(
                        imageVector = CandyIcons.RotateRight,
                        contentDescription = "Rotate page ${pageIndex + 1}",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("page_delete_${pageIndex + 1}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Delete page ${pageIndex + 1}",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            // Secondary Action Strip: Crop/Enhance, Annotate, Duplicate, Replace, Share
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXs)
            ) {
                CandyPillButton(
                    text = "Adjust",
                    leadingIcon = CandyIcons.Crop,
                    onClick = onEdit,
                    containerColor = colors.candyYellow,
                    contentColor = colors.onCandyYellow,
                    visualHeight = 36.dp,
                    modifier = Modifier.weight(1f),
                    testTag = "page_adjust_${pageIndex + 1}"
                )
                CandyPillButton(
                    text = "Annotate",
                    leadingIcon = Icons.Rounded.Edit,
                    onClick = onAnnotate,
                    containerColor = colors.candyLavender,
                    contentColor = colors.onCandyLavender,
                    visualHeight = 36.dp,
                    modifier = Modifier.weight(1f),
                    testTag = "page_annotate_${pageIndex + 1}"
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXs)
            ) {
                CandyPillButton(
                    text = "Duplicate",
                    leadingIcon = CandyIcons.ContentCopy,
                    onClick = onDuplicate,
                    containerColor = colors.surfaceContainerLow,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    visualHeight = 34.dp,
                    modifier = Modifier.weight(1f),
                    testTag = "page_duplicate_${pageIndex + 1}"
                )
                CandyPillButton(
                    text = "Replace",
                    leadingIcon = CandyIcons.CameraAlt,
                    onClick = onReplaceCamera,
                    containerColor = colors.surfaceContainerLow,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    visualHeight = 34.dp,
                    modifier = Modifier.weight(1f),
                    testTag = "page_replace_${pageIndex + 1}"
                )
                CandyIconButton(
                    icon = CandyIcons.Image,
                    contentDescription = "Replace page ${pageIndex + 1} from files",
                    onClick = onReplaceImport,
                    containerColor = colors.surfaceContainerLow,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    visualSize = 36.dp,
                    testTag = "page_replace_import_${pageIndex + 1}"
                )
                CandyIconButton(
                    icon = Icons.Rounded.Share,
                    contentDescription = "Share page ${pageIndex + 1} as image",
                    onClick = onShareSingle,
                    containerColor = colors.candyPink,
                    contentColor = colors.onCandyPink,
                    visualSize = 36.dp,
                    testTag = "page_share_${pageIndex + 1}"
                )
            }
        }
    }
}
