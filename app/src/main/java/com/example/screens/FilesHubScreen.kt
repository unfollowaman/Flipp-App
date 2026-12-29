package com.example.screens

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.FileUtils
import com.example.PdfBitmapCache
import com.example.PdfUtils
import com.example.ScratchFileManager
import com.example.loadImageThumbnail
import com.example.ui.components.CandyFilterChip
import com.example.ui.components.CandyIconButton
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyPillButton
import com.example.ui.components.CandyShadowSurface
import com.example.ui.components.elasticHorizontalScroll
import com.example.ui.components.elasticVerticalScroll
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * In-memory SAF session file entry (never persisted to any database — Decision D2 Option A).
 */
data class SessionInspectedFile(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val pageCount: Int?,
    val thumbnail: Bitmap?,
    val addedAtMillis: Long = System.currentTimeMillis()
)

private enum class FilesFilterTab { SESSION, ON_DEVICE }
private enum class FilesSortOrder(val label: String) { NEWEST("Newest"), NAME("A–Z") }

/**
 * Stitch Files Screen (`e._files_processed_local_pdfs` — File 05), adhering strictly to
 * Decision D2 Option A (session-only, zero persistent database, SAF-only file access).
 */
@Composable
fun FilesHubScreen(
    sessionFiles: List<SessionInspectedFile>,
    onFileInspected: (SessionInspectedFile) -> Unit,
    onRemoveFile: (Uri) -> Unit = {},
    onToolClick: (String) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val context = LocalContext.current
    val colors = FlippTheme.colors
    val scope = rememberCoroutineScope()
    var scratchBytes by remember { mutableLongStateOf(0L) }
    var isInspecting by remember { mutableStateOf(false) }
    var activeFilter by rememberSaveable { mutableStateOf(FilesFilterTab.SESSION) }
    var sortOrder by rememberSaveable { mutableStateOf(FilesSortOrder.NEWEST) }

    fun clearAndRefreshScratch() {
        scope.launch(Dispatchers.IO) {
            ScratchFileManager.clearStaleScratchFiles(context.cacheDir)
            val bytes = calculateScratchBytes(context.cacheDir)
            withContext(Dispatchers.Main) {
                scratchBytes = bytes
                Toast.makeText(context, "Temporary cache cleared", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val bytes = calculateScratchBytes(context.cacheDir)
            withContext(Dispatchers.Main) {
                scratchBytes = bytes
            }
        }
    }

    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) {
            activeFilter = FilesFilterTab.SESSION
            return@rememberLauncherForActivityResult
        }
        isInspecting = true
        scope.launch {
            val inspected = withContext(Dispatchers.IO) {
                val name = FileUtils.getFileName(context, uri)
                val size = FileUtils.getFileSize(context, uri)
                val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                val isPdf = mime == "application/pdf" || name.endsWith(".pdf", ignoreCase = true)
                val pageCount = if (isPdf) {
                    runCatching { PdfUtils.getPdfPageCount(context, uri) }.getOrNull()
                } else {
                    null
                }
                val thumb = if (isPdf) {
                    PdfBitmapCache.renderSinglePageDirect(
                        context = context,
                        pdfUri = uri,
                        pageIndex = 0,
                        targetMaxEdge = PdfBitmapCache.COMPACT_HUB_THUMB_EDGE
                    )
                } else if (mime.startsWith("image/")) {
                    loadImageThumbnail(context, uri)
                } else {
                    null
                }
                SessionInspectedFile(
                    uri = uri,
                    name = name,
                    sizeBytes = size,
                    mimeType = mime,
                    pageCount = pageCount,
                    thumbnail = thumb
                )
            }
            onFileInspected(inspected)
            activeFilter = FilesFilterTab.SESSION
            isInspecting = false
        }
    }

    val displayedFiles = remember(sessionFiles, sortOrder) {
        when (sortOrder) {
            FilesSortOrder.NEWEST -> sessionFiles.sortedByDescending { it.addedAtMillis }
            FilesSortOrder.NAME -> sessionFiles.sortedBy { it.name.lowercase() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .padding(contentPadding),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = FlippSpacing.ContentMaxWidth)
                .elasticVerticalScroll(rememberScrollState())
                .padding(
                    start = FlippSpacing.PageMargin,
                    end = FlippSpacing.PageMargin,
                    top = FlippSpacing.GutterSm,
                    bottom = 28.dp
                ),
            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterLg)
        ) {
            // Stitch My Files Header Row + Mint Import PDF Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "My Files",
                    style = FlippTheme.typography.headlineLg,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() }
                )
                CandyPillButton(
                    text = if (isInspecting) "Reading..." else "Import PDF",
                    leadingIcon = Icons.Rounded.Add,
                    onClick = { pickerLauncher.launch(arrayOf("application/pdf", "image/*")) },
                    containerColor = colors.candyMint,
                    contentColor = colors.onCandyMint,
                    shadowOffset = FlippShadow.Sm,
                    visualHeight = 40.dp,
                    testTag = "files_open_saf_button"
                )
            }

            // Stitch Filter & Sort Pill Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)) {
                    CandyFilterChip(
                        label = "This Session (${sessionFiles.size})",
                        selected = activeFilter == FilesFilterTab.SESSION,
                        onClick = { activeFilter = FilesFilterTab.SESSION },
                        testTag = "files_filter_session"
                    )
                    CandyFilterChip(
                        label = "On Device",
                        selected = activeFilter == FilesFilterTab.ON_DEVICE,
                        onClick = {
                            pickerLauncher.launch(arrayOf("application/pdf", "image/*"))
                        },
                        testTag = "files_filter_device"
                    )
                }

                CandyPillButton(
                    text = sortOrder.label,
                    leadingIcon = CandyIcons.SwapVert,
                    onClick = {
                        sortOrder = if (sortOrder == FilesSortOrder.NEWEST) {
                            FilesSortOrder.NAME
                        } else {
                            FilesSortOrder.NEWEST
                        }
                    },
                    containerColor = colors.surfaceContainerLowest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shadowOffset = FlippShadow.None,
                    visualHeight = 36.dp,
                    testTag = "files_sort_button"
                )
            }

            // Session Files List (Zero-Database, In-Memory Only per D2 Option A)
            if (displayedFiles.isEmpty()) {
                CandyShadowSurface(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = colors.surfaceContainerLowest,
                    borderColor = MaterialTheme.colorScheme.outline,
                    shadowColor = colors.shadow,
                    shadowOffset = FlippShadow.Md,
                    shape = RoundedCornerShape(FlippRadius.Xl)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterXl),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(colors.candyYellow)
                                .border(FlippBorders.Ui, InkColor, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = CandyIcons.FolderFilled,
                                contentDescription = null,
                                tint = InkColor,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Text(
                            text = "No session files yet",
                            style = FlippTheme.typography.titleLg,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Flipp never stores a persistent document database. Tap Import PDF to inspect a local file via Android's private picker.",
                            style = FlippTheme.typography.bodyMd,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)) {
                    displayedFiles.forEach { file ->
                        key(file.uri.toString()) {
                            SessionFileCard(
                                file = file,
                                onOpenExternal = {
                                    runCatching {
                                        val intent = Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(file.uri, file.mimeType)
                                            clipData = ClipData.newUri(context.contentResolver, file.name, file.uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        val chooser = Intent.createChooser(intent, "Open ${file.name}").apply {
                                            if (context !is Activity) {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                        }
                                        context.startActivity(chooser)
                                    }.onFailure {
                                        Toast.makeText(context, "No viewer found for this file", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onShareExternal = {
                                    runCatching {
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = file.mimeType
                                            putExtra(Intent.EXTRA_STREAM, file.uri)
                                            clipData = ClipData.newUri(context.contentResolver, file.name, file.uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        val chooser = Intent.createChooser(shareIntent, "Share ${file.name}").apply {
                                            if (context !is Activity) {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                        }
                                        context.startActivity(chooser)
                                    }.onFailure {
                                        Toast.makeText(context, "Unable to share this file", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onRemove = { onRemoveFile(file.uri) },
                                onToolClick = onToolClick
                            )
                        }
                    }
                }
            }

            // Storage & Scratch Cache Info Card (Stitch surface-container-low rounded-xl)
            CandyShadowSurface(
                modifier = Modifier.fillMaxWidth(),
                containerColor = colors.surfaceContainerLow,
                borderColor = MaterialTheme.colorScheme.outline,
                shadowColor = colors.shadow,
                shadowOffset = FlippShadow.Sm,
                shape = RoundedCornerShape(FlippRadius.Xl)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(FlippSpacing.GutterLg),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                    ) {
                        Icon(
                            imageVector = CandyIcons.Folder,
                            contentDescription = null,
                            tint = InkColor,
                            modifier = Modifier.size(24.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Private Scratch Cache",
                                style = FlippTheme.typography.labelLg,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${FileUtils.formatFileSize(scratchBytes)} • Saved via Android SAF",
                                style = FlippTheme.typography.monoSm,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    CandyPillButton(
                        text = "Clear",
                        leadingIcon = Icons.Rounded.Delete,
                        onClick = { clearAndRefreshScratch() },
                        containerColor = colors.candyCoral,
                        contentColor = InkColor,
                        visualHeight = 40.dp,
                        testTag = "files_clear_cache_button"
                    )
                }
            }
        }
    }
}

@Composable
private fun SessionFileCard(
    file: SessionInspectedFile,
    onOpenExternal: () -> Unit,
    onShareExternal: () -> Unit,
    onRemove: () -> Unit,
    onToolClick: (String) -> Unit
) {
    val colors = FlippTheme.colors
    val isPdf = file.mimeType == "application/pdf" || file.name.endsWith(".pdf", ignoreCase = true)

    CandyShadowSurface(
        modifier = Modifier.fillMaxWidth(),
        containerColor = colors.surfaceContainerLowest,
        borderColor = MaterialTheme.colorScheme.outline,
        shadowColor = colors.shadow,
        shadowOffset = FlippShadow.Md,
        shape = RoundedCornerShape(FlippRadius.Xl)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(FlippSpacing.GutterLg),
            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (isPdf) colors.candyYellow else colors.candyPink)
                        .border(FlippBorders.Ui, InkColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    val thumb = file.thumbnail?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
                    if (thumb != null) {
                        Image(
                            bitmap = thumb.asImageBitmap(),
                            contentDescription = "Preview of ${file.name}",
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                        )
                    } else {
                        Icon(
                            imageVector = if (isPdf) CandyIcons.Description else CandyIcons.Image,
                            contentDescription = null,
                            tint = InkColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = file.name,
                        style = FlippTheme.typography.titleMd,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = buildString {
                        append(FileUtils.formatFileSize(file.sizeBytes))
                        if (file.pageCount != null && file.pageCount > 0) {
                            append(" • ${file.pageCount} ${if (file.pageCount == 1) "page" else "pages"}")
                        }
                        append(" • This session")
                    }
                    Text(
                        text = meta,
                        style = FlippTheme.typography.monoSm,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(thickness = 2.dp, color = colors.surfaceContainerHigh)

            // Stitch Action Footer: Open (yellow pill), Share (white pill), Remove (coral circle)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CandyPillButton(
                    text = "Open",
                    onClick = onOpenExternal,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shadowOffset = FlippShadow.None,
                    visualHeight = 40.dp,
                    modifier = Modifier.weight(1f)
                )
                CandyPillButton(
                    text = "Share",
                    leadingIcon = Icons.Rounded.Share,
                    onClick = onShareExternal,
                    containerColor = colors.surfaceContainerLowest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shadowOffset = FlippShadow.None,
                    visualHeight = 40.dp,
                    modifier = Modifier.weight(1f)
                )
                CandyIconButton(
                    icon = Icons.Rounded.Delete,
                    contentDescription = "Remove ${file.name} from session list",
                    onClick = onRemove,
                    containerColor = colors.candyCoral,
                    contentColor = InkColor,
                    shadowOffset = FlippShadow.None,
                    visualSize = 40.dp,
                    shape = CircleShape
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .elasticHorizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
            ) {
                if (isPdf) {
                    CandyPillButton("Compress", onClick = { onToolClick("compress_pdf") }, containerColor = colors.candyYellow, contentColor = InkColor, shadowOffset = FlippShadow.None, visualHeight = 36.dp)
                    CandyPillButton("Split", onClick = { onToolClick("split_pdf") }, containerColor = colors.candyBlue, contentColor = InkColor, shadowOffset = FlippShadow.None, visualHeight = 36.dp)
                    CandyPillButton("Protect", onClick = { onToolClick("protect_pdf") }, containerColor = colors.candyPink, contentColor = InkColor, shadowOffset = FlippShadow.None, visualHeight = 36.dp)
                    CandyPillButton("Edit", onClick = { onToolClick("edit_pdf") }, containerColor = colors.candyLavender, contentColor = InkColor, shadowOffset = FlippShadow.None, visualHeight = 36.dp)
                } else {
                    CandyPillButton("Images to PDF", onClick = { onToolClick("image_pdf") }, containerColor = colors.candyBlue, contentColor = InkColor, shadowOffset = FlippShadow.None, visualHeight = 36.dp)
                    CandyPillButton("Add Watermark", onClick = { onToolClick("add_watermark") }, containerColor = colors.candyPink, contentColor = InkColor, shadowOffset = FlippShadow.None, visualHeight = 36.dp)
                }
            }
        }
    }
}
