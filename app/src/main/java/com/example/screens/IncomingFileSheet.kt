package com.example.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.FileUtils
import com.example.PdfBitmapCache
import com.example.intent.IncomingFileRequest
import com.example.intent.IncomingMediaKind
import com.example.intent.IntentIntakeParser
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyPillButton
import com.example.ui.components.CandyShadowSurface
import com.example.ui.components.ToolIconBadge
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Contextual Quick Tool-Picker bottom sheet shown when a PDF or image batch is opened/shared into
 * Flipp from another app, or when a user taps a file card in My Files.
 */
@Composable
fun IncomingFileActionSheet(
    request: IncomingFileRequest?,
    onSelectTool: (FlippToolEntry, List<Uri>) -> Unit,
    onOpenInFiles: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = FlippTheme.colors
    val context = LocalContext.current

    CandyBottomSheet(
        visible = request != null,
        onDismiss = onDismiss,
        paneTitle = "Choose a tool for this file",
        sheetTestTag = "incoming_file_action_sheet",
        dragHandleTestTag = "incoming_file_drag_handle"
    ) {
        if (request == null) return@CandyBottomSheet

        val primary = request.primaryFile
        var previewBitmap by remember(request.requestKey) { mutableStateOf<Bitmap?>(null) }

        LaunchedEffect(request.requestKey) {
            if (primary == null || request.kind == IncomingMediaKind.UNSUPPORTED) {
                previewBitmap = null
                return@LaunchedEffect
            }
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    when {
                        IntentIntakeParser.isPdf(primary.mimeType, primary.name) ->
                            PdfBitmapCache.getOrRenderThumbnailBitmap(
                                context = context,
                                pdfUri = primary.uri,
                                pageIndex = 0,
                                maxThumbEdge = PdfBitmapCache.COMPACT_HUB_THUMB_EDGE
                            )
                        IntentIntakeParser.isImage(primary.mimeType, primary.name) ->
                            PdfBitmapCache.getOrRenderImageThumbnailBitmap(
                                context = context,
                                imageUri = primary.uri,
                                maxThumbEdge = PdfBitmapCache.COMPACT_HUB_THUMB_EDGE
                            )
                        else -> null
                    }
                }.getOrNull()
            }
            if (loaded != null && !loaded.isRecycled) {
                previewBitmap = loaded
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = when (request.kind) {
                    IncomingMediaKind.SINGLE_PDF -> "Open PDF With"
                    IncomingMediaKind.MULTI_PDF -> "${request.uris.size} PDFs Ready"
                    IncomingMediaKind.SINGLE_IMAGE -> "Open Image With"
                    IncomingMediaKind.MULTI_IMAGE -> "${request.uris.size} Images Ready"
                    IncomingMediaKind.UNSUPPORTED -> "Unsupported File"
                },
                style = FlippTheme.typography.headlineLg,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() }
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.candyMint)
                    .border(FlippBorders.Compact, MaterialTheme.colorScheme.outline, CircleShape)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "OFFLINE",
                    style = FlippTheme.typography.monoSm,
                    color = colors.onCandyMint
                )
            }
        }

        if (request.errorMessage != null) {
            CandyShadowSurface(
                modifier = Modifier.fillMaxWidth(),
                containerColor = colors.surfaceContainerLow,
                borderColor = MaterialTheme.colorScheme.outline,
                shadowColor = colors.shadow,
                shadowOffset = FlippShadow.Sm,
                shape = RoundedCornerShape(FlippRadius.Xl),
                testTag = "incoming_file_error_card"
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
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(colors.candyCoral)
                            .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = colors.onCandyCoral,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Text(
                        text = request.errorMessage,
                        style = FlippTheme.typography.bodyMd,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            CandyPillButton(
                text = "Dismiss",
                onClick = onDismiss,
                containerColor = colors.candyYellow,
                contentColor = colors.onCandyYellow,
                shadowOffset = FlippShadow.Sm,
                modifier = Modifier.fillMaxWidth(),
                testTag = "incoming_file_dismiss_button"
            )
        } else {
            CandyShadowSurface(
                modifier = Modifier.fillMaxWidth(),
                containerColor = colors.surfaceContainerLow,
                borderColor = MaterialTheme.colorScheme.outline,
                shadowColor = colors.shadow,
                shadowOffset = FlippShadow.Sm,
                shape = RoundedCornerShape(FlippRadius.Xl),
                testTag = "incoming_file_header_card"
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(FlippSpacing.GutterMd),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                ) {
                    val isPdf = request.kind == IncomingMediaKind.SINGLE_PDF ||
                        request.kind == IncomingMediaKind.MULTI_PDF
                    val thumbShape = RoundedCornerShape(FlippRadius.Xs)
                    Box(
                        modifier = Modifier
                            .width(44.dp)
                            .height(58.dp)
                            .clip(thumbShape)
                            .background(if (isPdf) colors.candyYellow else colors.candyPink)
                            .border(FlippBorders.Compact, MaterialTheme.colorScheme.outline, thumbShape),
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = previewBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
                        if (bmp != null && request.uris.size == 1) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Preview of ${primary?.name ?: "file"}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(thumbShape)
                            )
                        } else if (request.uris.size > 1) {
                            Text(
                                text = "${request.uris.size}x",
                                style = FlippTheme.typography.titleLg,
                                color = if (isPdf) colors.onCandyYellow else colors.onCandyPink
                            )
                        } else {
                            Icon(
                                imageVector = if (isPdf) CandyIcons.Description else CandyIcons.Image,
                                contentDescription = null,
                                tint = if (isPdf) colors.onCandyYellow else colors.onCandyPink,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        val title = when {
                            request.uris.size > 1 && isPdf -> "${request.uris.size} PDF documents"
                            request.uris.size > 1 -> "${request.uris.size} images"
                            else -> primary?.name ?: "Document"
                        }
                        val meta = buildString {
                            if (request.totalSizeBytes > 0L) {
                                append(FileUtils.formatFileSize(request.totalSizeBytes))
                            }
                            if (request.uris.size == 1 && primary?.pageCount != null && primary.pageCount > 0) {
                                if (isNotEmpty()) append(" • ")
                                append("${primary.pageCount} ${if (primary.pageCount == 1) "page" else "pages"}")
                            } else if (request.uris.size > 1) {
                                if (isNotEmpty()) append(" • ")
                                append("Ready for batch processing")
                            }
                        }.ifBlank { "Ready on your device" }

                        Text(
                            text = title,
                            style = FlippTheme.typography.titleMd.copy(fontWeight = FontWeight.ExtraBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = meta,
                            style = FlippTheme.typography.monoSm,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)) {
                Text(
                    text = "Pick a Tool",
                    style = FlippTheme.typography.labelLg,
                    color = MaterialTheme.colorScheme.onSurface
                )
                request.compatibleTools.forEach { tool ->
                    CandyShadowSurface(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = colors.surfaceContainerLowest,
                        borderColor = MaterialTheme.colorScheme.outline,
                        shadowColor = colors.shadow,
                        shadowOffset = FlippShadow.Sm,
                        shape = RoundedCornerShape(FlippRadius.Default),
                        onClick = { onSelectTool(tool, request.uris) },
                        onClickLabel = "Open in ${tool.title}",
                        testTag = "incoming_tool_option_${tool.screenKey}"
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .padding(horizontal = FlippSpacing.GutterMd, vertical = FlippSpacing.GutterSm),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                        ) {
                            ToolIconBadge(
                                iconRes = tool.iconRes
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Text(
                                    text = tool.title,
                                    style = FlippTheme.typography.titleMd,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = tool.description,
                                    style = FlippTheme.typography.bodyMd,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            CandyPillButton(
                text = "View in My Files",
                leadingIcon = CandyIcons.FolderFilled,
                onClick = onOpenInFiles,
                containerColor = colors.surfaceContainerLow,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shadowOffset = FlippShadow.Sm,
                modifier = Modifier.fillMaxWidth(),
                testTag = "incoming_view_in_files_button"
            )
            Spacer(modifier = Modifier.height(FlippSpacing.GutterXs))
        }
    }
}
