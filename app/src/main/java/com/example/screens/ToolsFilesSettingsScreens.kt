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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.FileUtils
import com.example.PdfBitmapCache
import com.example.PdfUtils
import com.example.R
import com.example.ScratchFileManager
import com.example.loadImageThumbnail
import com.example.ui.components.CandyComicSpark
import com.example.search.ToolSearchEngine
import com.example.ui.components.CandyFilterChip
import com.example.ui.components.CandyIconButton
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyPillButton
import com.example.ui.components.CandySearchBar
import com.example.ui.components.CandyShadowSurface
import com.example.ui.components.ToolIconBadge
import com.example.ui.components.elasticHorizontalScroll
import com.example.ui.components.elasticVerticalScroll
import com.example.ui.theme.AppThemeMode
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
 * Stitch Tools Searchable Directory Screen (`b._tools_searchable_directory` — File 04).
 */
@Composable
fun ToolsDirectoryScreen(
    onToolClick: (String) -> Unit,
    initialQuery: String = "",
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val colors = FlippTheme.colors
    var searchQuery by rememberSaveable { mutableStateOf(initialQuery) }
    var selectedCategory by rememberSaveable { mutableStateOf(ToolCategory.ALL) }

    val searchResponse = remember(searchQuery, selectedCategory) {
        ToolSearchEngine.search(
            query = searchQuery,
            selectedCategory = selectedCategory,
            catalog = FlippToolCatalog.allTools
        )
    }
    val filteredTools = searchResponse.tools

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXs)
                ) {
                    Text(
                        text = "All 17 Tools",
                        style = FlippTheme.typography.headlineLg,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    CandyComicSpark()
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.candyMint)
                        .border(FlippBorders.Ui, InkColor, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "100% OFFLINE",
                        style = FlippTheme.typography.monoSm,
                        color = InkColor
                    )
                }
            }

            CandySearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "Search PDF & image tools...",
                testTag = "tools_search_input"
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .elasticHorizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
            ) {
                ToolCategory.entries.forEach { category ->
                    CandyFilterChip(
                        label = category.label,
                        selected = selectedCategory == category,
                        onClick = { selectedCategory = category },
                        testTag = "tools_filter_${category.name.lowercase()}"
                    )
                }
            }

            if (filteredTools.isEmpty()) {
                val crossMatches = searchResponse.crossCategoryMatches
                CandyShadowSurface(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = colors.surfaceContainerLow,
                    borderColor = MaterialTheme.colorScheme.outline,
                    shadowColor = colors.shadow,
                    shadowOffset = FlippShadow.Sm,
                    shape = RoundedCornerShape(FlippRadius.Xl)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterXl),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                    ) {
                        if (crossMatches.isNotEmpty()) {
                            Text(
                                text = "None in ${selectedCategory.label}",
                                style = FlippTheme.typography.titleLg,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Found ${crossMatches.size} matching ${if (crossMatches.size == 1) "tool" else "tools"} in other categories (${crossMatches.first().tool.title}).",
                                style = FlippTheme.typography.bodyMd,
                                color = colors.onSurfaceVariant
                            )
                            CandyPillButton(
                                text = "Show in All Tools",
                                onClick = { selectedCategory = ToolCategory.ALL },
                                containerColor = colors.candyYellow,
                                contentColor = InkColor,
                                testTag = "tools_cross_category_rescue_button"
                            )
                        } else {
                            Text(
                                text = "No matching tools",
                                style = FlippTheme.typography.titleLg,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Try a task like \"shrink\", \"join\", \"lock\", or clear the filter.",
                                style = FlippTheme.typography.bodyMd,
                                color = colors.onSurfaceVariant
                            )
                            CandyPillButton(
                                text = "Reset Filters",
                                onClick = {
                                    searchQuery = ""
                                    selectedCategory = ToolCategory.ALL
                                },
                                testTag = "reset_tool_filters_button"
                            )
                        }
                    }
                }
            } else {
                val topReason = searchResponse.results.firstOrNull()?.matchReason
                if (searchQuery.isNotBlank() && topReason != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(FlippRadius.Default))
                            .background(colors.candyYellow)
                            .border(FlippBorders.Compact, InkColor, RoundedCornerShape(FlippRadius.Default))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("tools_search_suggestion_banner"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Best match: ${filteredTools.first().title} • $topReason",
                            style = FlippTheme.typography.labelSm,
                            color = InkColor
                        )
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                ) {
                    filteredTools.chunked(2).forEach { rowTools ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                        ) {
                            rowTools.forEach { tool ->
                                DirectoryToolCard(
                                    tool = tool,
                                    onClick = { onToolClick(tool.screenKey) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                            if (rowTools.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DirectoryToolCard(
    tool: FlippToolEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()

    CandyShadowSurface(
        modifier = modifier,
        containerColor = colors.surfaceContainerLowest,
        borderColor = MaterialTheme.colorScheme.outline,
        shadowColor = colors.shadowPink,
        shadowOffset = FlippShadow.Pink,
        shape = RoundedCornerShape(FlippRadius.Sm),
        interactionSource = interactionSource,
        onClick = onClick,
        onClickLabel = "Open ${tool.title} tool",
        testTag = "directory_tool_${tool.screenKey}"
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(FlippSpacing.GutterMd),
            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ToolIconBadge(
                    iconRes = tool.iconRes,
                    isActivated = isPressed || isFocused,
                    testTag = "directory_tool_icon_badge_${tool.screenKey}"
                )
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.surfaceContainerLow)
                            .border(FlippBorders.Compact, InkColor, CircleShape)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = tool.badge,
                            style = FlippTheme.typography.monoSm,
                            color = InkColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Text(
                text = tool.title,
                style = FlippTheme.typography.titleMd.copy(fontWeight = FontWeight.ExtraBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = tool.description,
                style = FlippTheme.typography.bodyMd,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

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
                    color = MaterialTheme.colorScheme.onSurface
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

/**
 * Stitch Settings & Privacy Preferences Screen (`f._settings_privacy_preferences` — File 06).
 * Preserves Light-only Candy Brutalism (D1 Option A) and per-save SAF output (D3 Option A).
 */
@Composable
fun SettingsScreen(
    onOpenLicenses: () -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val context = LocalContext.current
    val colors = FlippTheme.colors
    val scope = rememberCoroutineScope()
    val licenseName = stringResource(R.string.flipp_license_name)
    val repoUrl = stringResource(R.string.flipp_source_repository_url)
    var scratchBytes by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val bytes = calculateScratchBytes(context.cacheDir)
            withContext(Dispatchers.Main) {
                scratchBytes = bytes
            }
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXs)
            ) {
                Text(
                    text = "Settings & Privacy",
                    style = FlippTheme.typography.headlineLg,
                    color = MaterialTheme.colorScheme.onSurface
                )
                CandyComicSpark()
            }

            // Storage & SAF Output Card (Honest per D3 Option A)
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
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Output Save Behavior",
                                style = FlippTheme.typography.titleMd,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Choose destination via Android file picker (SAF) on every save.",
                                style = FlippTheme.typography.bodyMd,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider(thickness = 2.dp, color = colors.surfaceContainerHigh)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Temporary Cache",
                                style = FlippTheme.typography.titleMd,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "In use: ${FileUtils.formatFileSize(scratchBytes)}",
                                style = FlippTheme.typography.monoSm,
                                color = colors.onSurfaceVariant
                            )
                        }
                        CandyPillButton(
                            text = "Clear",
                            onClick = {
                                scope.launch(Dispatchers.IO) {
                                    ScratchFileManager.clearStaleScratchFiles(context.cacheDir)
                                    val bytes = calculateScratchBytes(context.cacheDir)
                                    withContext(Dispatchers.Main) {
                                        scratchBytes = bytes
                                        Toast.makeText(context, "Temporary cache cleared", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            containerColor = colors.candyCoral,
                            contentColor = InkColor,
                            shadowOffset = FlippShadow.Sm,
                            visualHeight = 40.dp,
                            testTag = "settings_clear_cache_button"
                        )
                    }
                }
            }

            // Privacy Commitment Section
            CandyPrivacyDetailsSection()

            // Open-Source License, Repository Link & Third-Party Notices Card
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
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Open Source & Licensing",
                                style = FlippTheme.typography.titleLg,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.flipp_license_summary),
                                style = FlippTheme.typography.bodyMd,
                                color = colors.onSurfaceVariant
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.candyYellow)
                                .border(FlippBorders.Compact, InkColor, CircleShape)
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                .testTag("settings_license_badge")
                        ) {
                            Text(
                                text = licenseName,
                                style = FlippTheme.typography.labelSm.copy(fontWeight = FontWeight.ExtraBold),
                                color = InkColor
                            )
                        }
                    }

                    Text(
                        text = repoUrl,
                        style = FlippTheme.typography.monoSm,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    CandyPillButton(
                        text = "Open-Source Licenses & Notices",
                        leadingIcon = CandyIcons.Description,
                        trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        onClick = onOpenLicenses,
                        containerColor = colors.candyYellow,
                        contentColor = InkColor,
                        shadowOffset = FlippShadow.Sm,
                        visualHeight = 44.dp,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "settings_open_source_licenses_button"
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                    ) {
                        CandyPillButton(
                            text = "Source Repository",
                            leadingIcon = CandyIcons.ShieldCheck,
                            onClick = { openExternalRepositoryUrl(context, repoUrl) },
                            containerColor = colors.surfaceContainerLow,
                            contentColor = InkColor,
                            shadowOffset = FlippShadow.Sm,
                            visualHeight = 44.dp,
                            modifier = Modifier.weight(1f),
                            testTag = "settings_source_repo_button"
                        )
                        CandyPillButton(
                            text = "Copy URL",
                            leadingIcon = CandyIcons.ContentCopy,
                            onClick = {
                                copyPlainText(context, "Flipp Repository URL", repoUrl, "Repository URL copied")
                            },
                            containerColor = colors.candyBlue,
                            contentColor = InkColor,
                            shadowOffset = FlippShadow.Sm,
                            visualHeight = 44.dp,
                            testTag = "settings_copy_repo_url_button"
                        )
                    }
                }
            }

            // App Metadata Footer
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
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Flipp Android • v${BuildConfig.VERSION_NAME} • $licenseName",
                        style = FlippTheme.typography.monoSm,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "0 NETWORK PERMISSIONS",
                        style = FlippTheme.typography.monoSm,
                        color = colors.success
                    )
                }
            }
        }
    }
}

@Composable
fun CandyPrivacyDetailsSection() {
    val context = LocalContext.current
    val colors = FlippTheme.colors
    val privacyPolicyUrl = stringResource(R.string.flipp_privacy_policy_url)
    var showPrivacyDialog by rememberSaveable { mutableStateOf(false) }
    var privacyPolicyChunks by remember { mutableStateOf<List<String>?>(null) }

    LaunchedEffect(Unit) {
        if (privacyPolicyChunks == null) {
            privacyPolicyChunks = withContext(Dispatchers.IO) {
                loadRawTextChunks(context, R.raw.privacy_policy)
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)) {
        CandyShadowSurface(
            modifier = Modifier.fillMaxWidth(),
            containerColor = colors.candyLavender,
            borderColor = InkColor,
            shadowColor = colors.shadow,
            shadowOffset = FlippShadow.Md,
            shape = RoundedCornerShape(FlippRadius.Xl)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FlippSpacing.GutterLg),
                verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                ) {
                    CandyYellowShieldIcon(modifier = Modifier.size(28.dp))
                    Text(
                        text = "ON-DEVICE FILE PROCESSING",
                        style = FlippTheme.typography.monoSm,
                        color = InkColor
                    )
                }
                Text(
                    text = "Files Are Processed On Your Device.",
                    style = FlippTheme.typography.headlineMd,
                    color = InkColor
                )
                Text(
                    text = "Flipp processes selected files locally and does not upload them. Temporary results stay in Flipp's private cache until you save or discard them.",
                    style = FlippTheme.typography.bodyMd,
                    color = InkColor
                )
            }
        }

        PrivacyDetailCard(
            title = "Zero Network Traffic",
            body = "Flipp declares zero network permissions in its manifest. It cannot communicate with any server.",
            accent = colors.candyYellow
        )
        PrivacyDetailCard(
            title = "Optional Camera Permission (Scanner Only)",
            body = "Camera access is requested only when you tap to enable it inside PDF Scanner. You can also import images or PDFs via Android's document picker without granting camera access.",
            accent = colors.candyCyan
        )
        PrivacyDetailCard(
            title = "Temporary Private Cache",
            body = "Working outputs stay in Flipp's private cache while you review them and are cleaned up on save, discard, or next launch.",
            accent = colors.candyBlue
        )
        PrivacyDetailCard(
            title = "Client-Side AES-256 Encryption",
            body = "Password protection and unlocking execute locally on your processor. Your passwords never leave your device.",
            accent = colors.candyPink
        )
        PrivacyDetailCard(
            title = "No Analytics or Telemetry",
            body = "No ads, no analytics SDKs, and no accounts. Flipp is free software licensed under GNU AGPL-3.0 so you can verify every line of code.",
            accent = colors.candyMint
        )

        CandyShadowSurface(
            modifier = Modifier.fillMaxWidth(),
            containerColor = colors.surfaceContainerLowest,
            borderColor = MaterialTheme.colorScheme.outline,
            shadowColor = colors.shadow,
            shadowOffset = FlippShadow.Sm,
            shape = RoundedCornerShape(FlippRadius.Xl)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FlippSpacing.GutterLg),
                verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
            ) {
                Text(
                    text = "Privacy Policy",
                    style = FlippTheme.typography.titleMd,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Read the complete privacy policy offline in-app or open the hosted HTTPS link in your browser.",
                    style = FlippTheme.typography.bodyMd,
                    color = colors.onSurfaceVariant
                )
                Text(
                    text = privacyPolicyUrl,
                    style = FlippTheme.typography.monoSm,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                CandyPillButton(
                    text = "Read Full Privacy Policy",
                    leadingIcon = CandyIcons.Description,
                    onClick = { showPrivacyDialog = true },
                    containerColor = colors.candyLavender,
                    contentColor = InkColor,
                    shadowOffset = FlippShadow.Sm,
                    visualHeight = 44.dp,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "settings_read_privacy_policy_button"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                ) {
                    CandyPillButton(
                        text = "Privacy Policy URL",
                        leadingIcon = CandyIcons.ShieldCheck,
                        onClick = { openExternalRepositoryUrl(context, privacyPolicyUrl) },
                        containerColor = colors.surfaceContainerLow,
                        contentColor = InkColor,
                        shadowOffset = FlippShadow.Sm,
                        visualHeight = 44.dp,
                        modifier = Modifier.weight(1f),
                        testTag = "settings_privacy_policy_url_button"
                    )
                    CandyPillButton(
                        text = "Copy URL",
                        leadingIcon = CandyIcons.ContentCopy,
                        onClick = {
                            copyPlainText(
                                context = context,
                                label = "Flipp Privacy Policy URL",
                                text = privacyPolicyUrl,
                                toastMessage = "Privacy Policy URL copied"
                            )
                        },
                        containerColor = colors.candyBlue,
                        contentColor = InkColor,
                        shadowOffset = FlippShadow.Sm,
                        visualHeight = 44.dp,
                        testTag = "settings_copy_privacy_url_button"
                    )
                }
            }
        }
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            containerColor = colors.surfaceContainerLowest,
            titleContentColor = InkColor,
            textContentColor = InkColor,
            modifier = Modifier.testTag("privacy_policy_dialog"),
            title = {
                Text(
                    text = "Flipp Privacy Policy",
                    style = FlippTheme.typography.headlineMd,
                    color = InkColor
                )
            },
            text = {
                val chunks = privacyPolicyChunks
                if (chunks == null) {
                    Text(
                        text = "Loading privacy policy...",
                        style = FlippTheme.typography.bodyMd,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp)
                            .testTag("privacy_policy_dialog_list"),
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                    ) {
                        itemsIndexed(chunks) { _, block ->
                            Text(
                                text = block,
                                style = FlippTheme.typography.bodyMd,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                CandyPillButton(
                    text = "Close",
                    onClick = { showPrivacyDialog = false },
                    containerColor = colors.candyYellow,
                    contentColor = InkColor,
                    shadowOffset = FlippShadow.Sm,
                    visualHeight = 40.dp,
                    testTag = "privacy_policy_dialog_close_button"
                )
            },
            dismissButton = {
                CandyPillButton(
                    text = "Copy Policy",
                    leadingIcon = CandyIcons.ContentCopy,
                    onClick = {
                        val content = privacyPolicyChunks?.joinToString("\n\n").orEmpty()
                        if (content.isNotBlank()) {
                            copyPlainText(
                                context = context,
                                label = "Flipp Privacy Policy",
                                text = content,
                                toastMessage = "Privacy Policy copied"
                            )
                        }
                    },
                    containerColor = colors.candyBlue,
                    contentColor = InkColor,
                    shadowOffset = FlippShadow.Sm,
                    visualHeight = 40.dp,
                    testTag = "privacy_policy_dialog_copy_button"
                )
            }
        )
    }
}

@Composable
private fun PrivacyDetailCard(
    title: String,
    body: String,
    accent: Color
) {
    val colors = FlippTheme.colors
    CandyShadowSurface(
        modifier = Modifier.fillMaxWidth(),
        containerColor = colors.surfaceContainerLowest,
        borderColor = MaterialTheme.colorScheme.outline,
        shadowColor = colors.shadow,
        shadowOffset = FlippShadow.Sm,
        shape = RoundedCornerShape(FlippRadius.Xl)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(FlippSpacing.GutterLg),
            horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accent)
                    .border(FlippBorders.Ui, InkColor, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = InkColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = FlippTheme.typography.titleMd,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = body,
                    style = FlippTheme.typography.bodyMd,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}

internal fun calculateScratchBytes(cacheDir: java.io.File): Long {
    if (!cacheDir.exists() || java.nio.file.Files.isSymbolicLink(cacheDir.toPath())) return 0L
    var total = 0L
    val pending = ArrayDeque<java.io.File>()
    pending.add(cacheDir)
    while (pending.isNotEmpty()) {
        val current = pending.removeFirst()
        val children = current.listFiles() ?: continue
        for (child in children) {
            if (java.nio.file.Files.isSymbolicLink(child.toPath())) continue
            if (child.isDirectory) {
                pending.add(child)
            } else if (child.isFile) {
                total += child.length()
            }
        }
    }
    return total
}
