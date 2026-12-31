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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.example.FileUtils
import com.example.PdfBitmapCache
import com.example.PdfUtils
import com.example.R
import com.example.ScratchFileManager
import com.example.loadImageThumbnail
import com.example.ui.components.CandyIconButton
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyPillButton
import com.example.ui.components.CandyShadowSurface
import com.example.ui.components.clipVerticalViewport
import com.example.ui.components.elasticHorizontalScroll
import com.example.ui.components.elasticOverscroll
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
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
    onClearSessionFiles: () -> Unit = {},
    onToolClick: (String) -> Unit = {},
    onToolWithFileClick: (String, Uri) -> Unit = { key, _ -> onToolClick(key) },
    onOpenFileActions: ((SessionInspectedFile) -> Unit)? = null,
    onThumbnailLoaded: (Uri, Bitmap) -> Unit = { _, _ -> },
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val context = LocalContext.current
    val colors = FlippTheme.colors
    val scope = rememberCoroutineScope()
    var scratchBytes by remember { mutableLongStateOf(0L) }
    var isInspecting by remember { mutableStateOf(false) }
    var sortOrder by rememberSaveable { mutableStateOf(FilesSortOrder.NEWEST) }
    var showConfirmClearHistory by remember { mutableStateOf(false) }
    var showConfirmClearCache by remember { mutableStateOf(false) }

    fun clearAndRefreshScratch() {
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                ScratchFileManager.clearStaleScratchFiles(context.cacheDir)
                PdfBitmapCache.clearAll()
                calculateScratchBytes(context.cacheDir)
            }
            scratchBytes = bytes
            Toast.makeText(context, "Temporary cache cleared", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(Unit) {
        val bytes = withContext(Dispatchers.IO) {
            calculateScratchBytes(context.cacheDir)
        }
        scratchBytes = bytes
    }

    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isInspecting = true
        scope.launch {
            val inspected = withContext(Dispatchers.IO) {
                FileUtils.tryTakePersistableReadPermission(context, uri)
                val entry = FileUtils.inspectSessionFile(context, uri)
                val isPdf = entry.mimeType == "application/pdf" || entry.name.endsWith(".pdf", ignoreCase = true)
                if (isPdf) {
                    PdfBitmapCache.getOrRenderThumbnailBitmap(
                        context = context,
                        pdfUri = uri,
                        pageIndex = 0,
                        maxThumbEdge = PdfBitmapCache.COMPACT_HUB_THUMB_EDGE
                    )
                } else if (entry.mimeType.startsWith("image/")) {
                    PdfBitmapCache.getOrRenderImageThumbnailBitmap(
                        context = context,
                        imageUri = uri,
                        maxThumbEdge = PdfBitmapCache.COMPACT_HUB_THUMB_EDGE
                    )
                }
                entry
            }
            onFileInspected(inspected)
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
            .padding(contentPadding)
            .clipVerticalViewport(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = FlippSpacing.ContentMaxWidth)
                .elasticOverscroll(Orientation.Vertical)
                .testTag("files_hub_list"),
            contentPadding = PaddingValues(
                start = FlippSpacing.PageMargin,
                end = FlippSpacing.PageMargin,
                top = FlippSpacing.GutterSm,
                bottom = 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterLg)
        ) {
            item(key = "files_header") {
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
                        text = if (isInspecting) "Reading..." else "Import File",
                        leadingIcon = Icons.Rounded.Add,
                        onClick = { pickerLauncher.launch(arrayOf("application/pdf", "image/*")) },
                        containerColor = colors.candyMint,
                        contentColor = colors.onCandyMint,
                        shadowOffset = FlippShadow.Sm,
                        visualHeight = 40.dp,
                        testTag = "files_open_saf_button"
                    )
                }
            }

            item(key = "files_status_and_sort") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CandyShadowSurface(
                        modifier = Modifier.testTag("files_session_count_badge"),
                        containerColor = colors.candyYellow,
                        borderColor = MaterialTheme.colorScheme.outline,
                        shadowColor = colors.shadow,
                        shadowOffset = FlippShadow.Sm,
                        shape = CircleShape
                    ) {
                        Text(
                            text = "This Session (${sessionFiles.size})",
                            style = FlippTheme.typography.labelMd,
                            color = colors.onCandyYellow,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (sessionFiles.isNotEmpty()) {
                            CandyPillButton(
                                text = stringResource(R.string.files_clear_history),
                                leadingIcon = Icons.Rounded.Delete,
                                onClick = { showConfirmClearHistory = true },
                                containerColor = colors.candyCoral,
                                contentColor = colors.onCandyCoral,
                                shadowOffset = FlippShadow.None,
                                visualHeight = 36.dp,
                                testTag = "files_clear_history_button"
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
                }
            }

            if (displayedFiles.isEmpty()) {
                item(key = "files_empty_state") {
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
                                    .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = CandyIcons.FolderFilled,
                                    contentDescription = null,
                                    tint = colors.onCandyYellow,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Text(
                                text = "No session files yet",
                                style = FlippTheme.typography.titleLg,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Flipp never stores a persistent document database. Tap Import File to inspect a local PDF or image via Android's private picker.",
                                style = FlippTheme.typography.bodyMd,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(
                    items = displayedFiles,
                    key = { it.uri.toString() }
                ) { file ->
                    val openExternalAction: () -> Unit = {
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
                    }
                    SessionFileCard(
                        file = file,
                        onThumbnailLoaded = onThumbnailLoaded,
                        onCardClick = {
                            if (onOpenFileActions != null) {
                                onOpenFileActions(file)
                            } else {
                                openExternalAction()
                            }
                        },
                        onOpenExternal = openExternalAction,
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
                        onToolWithFileClick = onToolWithFileClick
                    )
                }
            }

            item(key = "files_scratch_cache_card") {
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
                                tint = MaterialTheme.colorScheme.onSurface,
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
                            text = stringResource(R.string.files_clear_cache),
                            leadingIcon = Icons.Rounded.Delete,
                            onClick = { showConfirmClearCache = true },
                            containerColor = colors.candyCoral,
                            contentColor = colors.onCandyCoral,
                            visualHeight = 40.dp,
                            testTag = "files_clear_cache_button"
                        )
                    }
                }
            }
        }

        if (showConfirmClearHistory) {
            AlertDialog(
                onDismissRequest = { showConfirmClearHistory = false },
                modifier = Modifier.testTag("confirm_clear_history_dialog"),
                containerColor = colors.surfaceContainerLowest,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                textContentColor = colors.onSurfaceVariant,
                title = {
                    Text(
                        text = stringResource(R.string.files_clear_history_title),
                        style = FlippTheme.typography.titleLg
                    )
                },
                text = {
                    Text(
                        text = stringResource(R.string.files_clear_history_message),
                        style = FlippTheme.typography.bodyMd
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showConfirmClearHistory = false
                            onClearSessionFiles()
                        },
                        modifier = Modifier.testTag("confirm_clear_history_button")
                    ) {
                        Text(
                            text = stringResource(R.string.files_clear_history_confirm),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showConfirmClearHistory = false },
                        modifier = Modifier.testTag("dismiss_clear_history_button")
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        if (showConfirmClearCache) {
            AlertDialog(
                onDismissRequest = { showConfirmClearCache = false },
                modifier = Modifier.testTag("confirm_clear_cache_dialog"),
                containerColor = colors.surfaceContainerLowest,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                textContentColor = colors.onSurfaceVariant,
                title = {
                    Text(
                        text = stringResource(R.string.clear_cache_title),
                        style = FlippTheme.typography.titleLg
                    )
                },
                text = {
                    Text(
                        text = stringResource(R.string.clear_cache_message),
                        style = FlippTheme.typography.bodyMd
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showConfirmClearCache = false
                            clearAndRefreshScratch()
                        },
                        modifier = Modifier.testTag("confirm_clear_cache_button")
                    ) {
                        Text(
                            text = stringResource(R.string.clear_cache_confirm),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showConfirmClearCache = false },
                        modifier = Modifier.testTag("dismiss_clear_cache_button")
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }
    }
}

@Composable
private fun SessionFileCard(
    file: SessionInspectedFile,
    onThumbnailLoaded: (Uri, Bitmap) -> Unit,
    onCardClick: () -> Unit,
    onOpenExternal: () -> Unit,
    onShareExternal: () -> Unit,
    onRemove: () -> Unit,
    onToolWithFileClick: (String, Uri) -> Unit
) {
    val context = LocalContext.current
    val colors = FlippTheme.colors
    val isPdf = file.mimeType == "application/pdf" || file.name.endsWith(".pdf", ignoreCase = true)
    val cachedThumb = remember(file.uri) {
        PdfBitmapCache.getCachedThumbnailBitmap(file.uri, 0, PdfBitmapCache.COMPACT_HUB_THUMB_EDGE)
            ?: file.thumbnail?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
    }
    var hydratedThumb by remember(file.uri) { mutableStateOf(cachedThumb) }

    LaunchedEffect(file.uri) {
        val current = PdfBitmapCache.getCachedThumbnailBitmap(file.uri, 0, PdfBitmapCache.COMPACT_HUB_THUMB_EDGE)
        if (current != null && !current.isRecycled) {
            hydratedThumb = current
            return@LaunchedEffect
        }
        val rendered = withContext(Dispatchers.IO) {
            runCatching {
                if (isPdf) {
                    PdfBitmapCache.getOrRenderThumbnailBitmap(
                        context = context,
                        pdfUri = file.uri,
                        pageIndex = 0,
                        maxThumbEdge = PdfBitmapCache.COMPACT_HUB_THUMB_EDGE
                    )
                } else if (file.mimeType.startsWith("image/")) {
                    PdfBitmapCache.getOrRenderImageThumbnailBitmap(
                        context = context,
                        imageUri = file.uri,
                        maxThumbEdge = PdfBitmapCache.COMPACT_HUB_THUMB_EDGE
                    ) ?: loadImageThumbnail(context, file.uri)
                } else {
                    null
                }
            }.getOrNull()
        }
        if (rendered != null && !rendered.isRecycled) {
            hydratedThumb = rendered
            onThumbnailLoaded(file.uri, rendered)
        }
    }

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
            val headerInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(FlippRadius.Md))
                    .clickable(
                        interactionSource = headerInteraction,
                        indication = ripple(bounded = true, color = MaterialTheme.colorScheme.onSurface),
                        role = Role.Button,
                        onClickLabel = "Choose tool for ${file.name}",
                        onClick = onCardClick
                    )
                    .padding(vertical = 2.dp)
                    .testTag("session_file_card_${file.name}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
            ) {
                val thumbShape = RoundedCornerShape(FlippRadius.Xs)
                Box(
                    modifier = Modifier
                        .width(48.dp)
                        .height(64.dp)
                        .clip(thumbShape)
                        .background(if (isPdf) colors.candyYellow else colors.candyPink)
                        .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, thumbShape)
                        .testTag("session_file_thumb_${file.name}"),
                    contentAlignment = Alignment.Center
                ) {
                    val thumb = hydratedThumb?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
                    if (thumb != null) {
                        Image(
                            bitmap = thumb.asImageBitmap(),
                            contentDescription = "Preview of ${file.name}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(thumbShape)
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
                        append(" • Choose tool")
                    }
                    Text(
                        text = meta,
                        style = FlippTheme.typography.monoSm,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }

            HorizontalDivider(thickness = 2.dp, color = colors.surfaceContainerHigh)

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
                    contentColor = colors.onCandyCoral,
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
                    CandyPillButton(
                        text = "Compress",
                        onClick = { onToolWithFileClick("compress_pdf", file.uri) },
                        containerColor = colors.candyYellow,
                        contentColor = colors.onCandyYellow,
                        shadowOffset = FlippShadow.None,
                        visualHeight = 36.dp,
                        testTag = "session_file_action_compress"
                    )
                    CandyPillButton(
                        text = "Split",
                        onClick = { onToolWithFileClick("split_pdf", file.uri) },
                        containerColor = colors.candyBlue,
                        contentColor = colors.onCandyBlue,
                        shadowOffset = FlippShadow.None,
                        visualHeight = 36.dp,
                        testTag = "session_file_action_split"
                    )
                    CandyPillButton(
                        text = "Protect",
                        onClick = { onToolWithFileClick("protect_pdf", file.uri) },
                        containerColor = colors.candyPink,
                        contentColor = colors.onCandyPink,
                        shadowOffset = FlippShadow.None,
                        visualHeight = 36.dp,
                        testTag = "session_file_action_protect"
                    )
                    CandyPillButton(
                        text = "Edit",
                        onClick = { onToolWithFileClick("edit_pdf", file.uri) },
                        containerColor = colors.candyLavender,
                        contentColor = colors.onCandyLavender,
                        shadowOffset = FlippShadow.None,
                        visualHeight = 36.dp,
                        testTag = "session_file_action_edit"
                    )
                } else {
                    CandyPillButton(
                        text = "Images to PDF",
                        onClick = { onToolWithFileClick("image_pdf", file.uri) },
                        containerColor = colors.candyBlue,
                        contentColor = colors.onCandyBlue,
                        shadowOffset = FlippShadow.None,
                        visualHeight = 36.dp,
                        testTag = "session_file_action_image_pdf"
                    )
                    CandyPillButton(
                        text = "Add Watermark",
                        onClick = { onToolWithFileClick("add_watermark", file.uri) },
                        containerColor = colors.candyPink,
                        contentColor = colors.onCandyPink,
                        shadowOffset = FlippShadow.None,
                        visualHeight = 36.dp,
                        testTag = "session_file_action_watermark"
                    )
                }
            }
        }
    }
}
