package com.example.screens

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.FileUtils
import com.example.PdfUtils
import com.example.ScratchFileManager
import com.example.loadImageThumbnail
import com.example.loadPdfPageBitmap
import com.example.ui.components.CandyComicSpark
import com.example.ui.components.CandyFilterChip
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyPillButton
import com.example.ui.components.CandySearchBar
import com.example.ui.components.CandyShadowSurface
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
 * In-memory SAF session file entry (never persisted to any database).
 */
data class SessionInspectedFile(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val pageCount: Int?,
    val thumbnail: Bitmap?
)

/**
 * Full 16-Tool Directory & Search screen (`Tools` tab / `View All` / `Search`).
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

    val filteredTools = remember(searchQuery, selectedCategory) {
        val q = searchQuery.trim().lowercase()
        FlippToolCatalog.allTools.filter { tool ->
            val matchesCategory = selectedCategory == ToolCategory.ALL || tool.category == selectedCategory
            val matchesQuery = q.isEmpty() ||
                tool.title.lowercase().contains(q) ||
                tool.description.lowercase().contains(q) ||
                tool.badge.lowercase().contains(q)
            matchesCategory && matchesQuery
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
                .widthIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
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
                    text = "All 16 Tools",
                    style = FlippTheme.typography.headlineLg,
                    color = MaterialTheme.colorScheme.onSurface
                )
                CandyComicSpark()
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
                    .horizontalScroll(rememberScrollState()),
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
                CandyShadowSurface(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = colors.surfaceContainerLow,
                    borderColor = MaterialTheme.colorScheme.outline,
                    shadowColor = colors.shadow,
                    shadowOffset = FlippShadow.Sm,
                    shape = RoundedCornerShape(FlippRadius.Lg)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterXl),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                    ) {
                        Text(
                            text = "No matching tools",
                            style = FlippTheme.typography.titleLg,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Try a different keyword or reset the category filter.",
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
            } else {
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
    CandyShadowSurface(
        modifier = modifier,
        containerColor = colors.surfaceContainerLowest,
        borderColor = MaterialTheme.colorScheme.outline,
        shadowColor = colors.shadowPink,
        shadowOffset = FlippShadow.Pink,
        shape = RoundedCornerShape(FlippRadius.Md),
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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(FlippRadius.Default))
                        .background(tool.candyColor)
                        .border(FlippBorders.Ui, InkColor, RoundedCornerShape(FlippRadius.Default)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = tool.icon,
                        contentDescription = null,
                        tint = InkColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.surfaceContainerLow)
                        .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = tool.badge,
                        style = FlippTheme.typography.monoSm,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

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
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * SAF-only, zero-database Files destination (`Files` tab).
 * Lets users inspect local PDFs/images via SAF, view session activity, and manage temporary scratch cache.
 */
@Composable
fun FilesHubScreen(
    sessionFiles: List<SessionInspectedFile>,
    onFileInspected: (SessionInspectedFile) -> Unit,
    onToolClick: (String) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val context = LocalContext.current
    val colors = FlippTheme.colors
    val scope = rememberCoroutineScope()
    var scratchBytes by remember { mutableLongStateOf(0L) }
    var isInspecting by remember { mutableStateOf(false) }

    fun refreshScratchSize() {
        scratchBytes = calculateScratchBytes(context.cacheDir)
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
        if (uri == null) return@rememberLauncherForActivityResult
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
                    loadPdfPageBitmap(context, uri, 0)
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
            isInspecting = false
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
                .widthIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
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
                    text = "Files",
                    style = FlippTheme.typography.headlineLg,
                    color = MaterialTheme.colorScheme.onSurface
                )
                CandyComicSpark()
            }

            // Primary SAF Document Inspector Card
            CandyShadowSurface(
                modifier = Modifier.fillMaxWidth(),
                containerColor = colors.candyYellow,
                borderColor = InkColor,
                shadowColor = colors.shadow,
                shadowOffset = FlippShadow.Md,
                shape = RoundedCornerShape(FlippRadius.Lg),
                onClick = { pickerLauncher.launch(arrayOf("application/pdf", "image/*")) },
                onClickLabel = "Select a PDF or image from your device",
                testTag = "files_open_saf_button"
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
                            .size(48.dp)
                            .clip(RoundedCornerShape(FlippRadius.Default))
                            .background(Color.White)
                            .border(FlippBorders.Ui, InkColor, RoundedCornerShape(FlippRadius.Default)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = CandyIcons.FolderFilled,
                            contentDescription = null,
                            tint = InkColor,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = if (isInspecting) "Reading Document..." else "Select File to Inspect",
                            style = FlippTheme.typography.titleLg,
                            color = InkColor
                        )
                        Text(
                            text = "Opens Android's private file picker — zero broad storage permissions.",
                            style = FlippTheme.typography.bodyMd,
                            color = InkColor
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = InkColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Session Inspected Files (Zero-Database, In-Memory Only)
            Column(verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)) {
                Text(
                    text = "This Session",
                    style = FlippTheme.typography.titleLg,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (sessionFiles.isEmpty()) {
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
                                .padding(FlippSpacing.GutterLg),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "No files inspected yet",
                                style = FlippTheme.typography.titleMd,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Flipp never builds a persistent library of your files. Pick any PDF or image above to inspect its metadata and launch a tool.",
                                style = FlippTheme.typography.bodyMd,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    sessionFiles.forEach { file ->
                        SessionFileCard(file = file, onToolClick = onToolClick)
                    }
                }
            }

            // Temporary Scratch Cache Card
            CandyShadowSurface(
                modifier = Modifier.fillMaxWidth(),
                containerColor = colors.surfaceContainerLow,
                borderColor = MaterialTheme.colorScheme.outline,
                shadowColor = colors.shadow,
                shadowOffset = FlippShadow.Sm,
                shape = RoundedCornerShape(FlippRadius.Lg)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(FlippSpacing.GutterLg),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Private Scratch Cache",
                            style = FlippTheme.typography.titleMd,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = FileUtils.formatFileSize(scratchBytes),
                            style = FlippTheme.typography.monoSm,
                            color = colors.onSurfaceVariant
                        )
                    }
                    CandyPillButton(
                        text = "Clear Cache",
                        leadingIcon = Icons.Rounded.Delete,
                        onClick = {
                            ScratchFileManager.clearStaleScratchFiles(context.cacheDir)
                            refreshScratchSize()
                            Toast.makeText(context, "Temporary cache cleared", Toast.LENGTH_SHORT).show()
                        },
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
    onToolClick: (String) -> Unit
) {
    val colors = FlippTheme.colors
    val isPdf = file.mimeType == "application/pdf" || file.name.endsWith(".pdf", ignoreCase = true)

    CandyShadowSurface(
        modifier = Modifier.fillMaxWidth(),
        containerColor = colors.surfaceContainerLowest,
        borderColor = MaterialTheme.colorScheme.outline,
        shadowColor = colors.shadowPink,
        shadowOffset = FlippShadow.Pink,
        shape = RoundedCornerShape(FlippRadius.Md)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(FlippSpacing.GutterMd),
            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(FlippRadius.Default))
                        .background(colors.surfaceContainerLow)
                        .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(FlippRadius.Default)),
                    contentAlignment = Alignment.Center
                ) {
                    if (file.thumbnail != null) {
                        Image(
                            bitmap = file.thumbnail.asImageBitmap(),
                            contentDescription = "Preview of ${file.name}",
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = if (isPdf) CandyIcons.Description else CandyIcons.Image,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(24.dp)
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
                    }
                    Text(
                        text = meta,
                        style = FlippTheme.typography.monoSm,
                        color = colors.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
            ) {
                if (isPdf) {
                    CandyPillButton("Compress", onClick = { onToolClick("compress_pdf") }, containerColor = colors.candyYellow, contentColor = InkColor, visualHeight = 36.dp)
                    CandyPillButton("Split", onClick = { onToolClick("split_pdf") }, containerColor = colors.candyBlue, contentColor = InkColor, visualHeight = 36.dp)
                    CandyPillButton("Protect", onClick = { onToolClick("protect_pdf") }, containerColor = colors.candyPink, contentColor = InkColor, visualHeight = 36.dp)
                    CandyPillButton("Edit", onClick = { onToolClick("edit_pdf") }, containerColor = colors.candyLavender, contentColor = InkColor, visualHeight = 36.dp)
                } else {
                    CandyPillButton("Images to PDF", onClick = { onToolClick("image_pdf") }, containerColor = colors.candyBlue, contentColor = InkColor, visualHeight = 36.dp)
                    CandyPillButton("Add Watermark", onClick = { onToolClick("add_watermark") }, containerColor = colors.candyPink, contentColor = InkColor, visualHeight = 36.dp)
                }
            }
        }
    }
}

/**
 * Settings & Privacy Commitment screen (`Settings` tab).
 * Exposes Light/Dark/System theme control, private scratch cache management, and verified offline privacy details.
 */
@Composable
fun SettingsScreen(
    themeMode: AppThemeMode,
    onThemeModeChange: (AppThemeMode) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val context = LocalContext.current
    val colors = FlippTheme.colors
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
                .widthIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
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

            // Theme Appearance Card
            CandyShadowSurface(
                modifier = Modifier.fillMaxWidth(),
                containerColor = colors.surfaceContainerLowest,
                borderColor = MaterialTheme.colorScheme.outline,
                shadowColor = colors.shadow,
                shadowOffset = FlippShadow.Md,
                shape = RoundedCornerShape(FlippRadius.Lg)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(FlippSpacing.GutterLg),
                    verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(FlippRadius.Default))
                                .background(colors.candyYellow)
                                .border(FlippBorders.Ui, InkColor, RoundedCornerShape(FlippRadius.Default)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (colors.isDark) CandyIcons.DarkMode else CandyIcons.LightMode,
                                contentDescription = null,
                                tint = InkColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Appearance",
                                style = FlippTheme.typography.titleLg,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Switch between Candy Brutalism Light and Dark themes.",
                                style = FlippTheme.typography.bodyMd,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                    ) {
                        AppThemeMode.entries.forEach { mode ->
                            CandyFilterChip(
                                label = when (mode) {
                                    AppThemeMode.SYSTEM -> "System"
                                    AppThemeMode.LIGHT -> "Light"
                                    AppThemeMode.DARK -> "Dark"
                                },
                                selected = themeMode == mode,
                                onClick = { onThemeModeChange(mode) },
                                modifier = Modifier.weight(1f),
                                testTag = "settings_theme_${mode.name.lowercase()}"
                            )
                        }
                    }
                }
            }

            // Storage & Scratch Cache Card
            CandyShadowSurface(
                modifier = Modifier.fillMaxWidth(),
                containerColor = colors.surfaceContainerLowest,
                borderColor = MaterialTheme.colorScheme.outline,
                shadowColor = colors.shadow,
                shadowOffset = FlippShadow.Sm,
                shape = RoundedCornerShape(FlippRadius.Lg)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(FlippSpacing.GutterLg),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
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
                            ScratchFileManager.clearStaleScratchFiles(context.cacheDir)
                            scratchBytes = calculateScratchBytes(context.cacheDir)
                            Toast.makeText(context, "Temporary cache cleared", Toast.LENGTH_SHORT).show()
                        },
                        containerColor = colors.candyCoral,
                        contentColor = InkColor,
                        visualHeight = 40.dp,
                        testTag = "settings_clear_cache_button"
                    )
                }
            }

            // Privacy Commitment Section
            CandyPrivacyDetailsSection()

            // App Metadata Footer
            CandyShadowSurface(
                modifier = Modifier.fillMaxWidth(),
                containerColor = colors.surfaceContainerLow,
                borderColor = MaterialTheme.colorScheme.outline,
                shadowColor = colors.shadow,
                shadowOffset = FlippShadow.Sm,
                shape = RoundedCornerShape(FlippRadius.Md)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(FlippSpacing.GutterMd),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Flipp Android • v${BuildConfig.VERSION_NAME}",
                        style = FlippTheme.typography.monoSm,
                        color = MaterialTheme.colorScheme.onSurface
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
    val colors = FlippTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)) {
        CandyShadowSurface(
            modifier = Modifier.fillMaxWidth(),
            containerColor = colors.candyLavender,
            borderColor = InkColor,
            shadowColor = colors.shadow,
            shadowOffset = FlippShadow.Md,
            shape = RoundedCornerShape(FlippRadius.Lg)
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
                    Icon(
                        imageVector = CandyIcons.VerifiedUserFilled,
                        contentDescription = null,
                        tint = InkColor,
                        modifier = Modifier.size(22.dp)
                    )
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
            body = "No ads, no analytics SDKs, and no accounts. Flipp is open source so you can verify every line of code.",
            accent = colors.candyMint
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
        shape = RoundedCornerShape(FlippRadius.Md)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(FlippSpacing.GutterMd),
            horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(FlippRadius.Default))
                    .background(accent)
                    .border(FlippBorders.Ui, InkColor, RoundedCornerShape(FlippRadius.Default)),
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

private fun calculateScratchBytes(cacheDir: java.io.File): Long {
    val files = cacheDir.listFiles() ?: return 0L
    return files.filter { it.isFile }.sumOf { it.length() }
}
