package com.example.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.navigation.LocalGenieAnchorRegistry
import com.example.navigation.trackGenieCardBounds
import com.example.search.ToolSearchEngine
import com.example.ui.components.CandyComicSpark
import com.example.ui.components.CandyFilterChip
import com.example.ui.components.CandyPillButton
import com.example.ui.components.CandySearchBar
import com.example.ui.components.CandyShadowSurface
import com.example.ui.components.ToolIconBadge
import com.example.ui.components.elasticHorizontalScroll
import com.example.ui.components.elasticOverscroll
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor

/**
 * Stitch Tools Searchable Directory Screen (`b._tools_searchable_directory` — File 04).
 */
@Composable
fun ToolsDirectoryScreen(
    onToolClick: (String) -> Unit,
    initialQuery: String = "",
    pendingSearchFocus: Boolean = false,
    onConsumeSearchFocus: () -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val colors = FlippTheme.colors
    var searchQuery by rememberSaveable { mutableStateOf(initialQuery) }
    var selectedCategory by rememberSaveable { mutableStateOf(ToolCategory.ALL) }
    val searchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(pendingSearchFocus) {
        if (pendingSearchFocus) {
            try {
                searchFocusRequester.requestFocus()
            } catch (_: Exception) {
            } finally {
                onConsumeSearchFocus()
            }
        }
    }

    val searchResponse = remember(searchQuery, selectedCategory) {
        ToolSearchEngine.search(
            query = searchQuery,
            selectedCategory = selectedCategory,
            catalog = FlippToolCatalog.allTools
        )
    }
    val filteredTools = searchResponse.tools
    val toolRows = remember(filteredTools) { filteredTools.chunked(2) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .padding(contentPadding),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = FlippSpacing.ContentMaxWidth)
                .elasticOverscroll(Orientation.Vertical),
            contentPadding = PaddingValues(
                start = FlippSpacing.PageMargin,
                end = FlippSpacing.PageMargin,
                top = FlippSpacing.GutterSm,
                bottom = 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
        ) {
            item(key = "header") {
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
                            text = "All ${FlippToolCatalog.allTools.size} Tools",
                            style = FlippTheme.typography.headlineLg,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.semantics { heading() }
                        )
                        CandyComicSpark()
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.candyMint)
                            .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "100% OFFLINE",
                            style = FlippTheme.typography.monoSm,
                            color = colors.onCandyMint
                        )
                    }
                }
            }

            item(key = "search_bar") {
                CandySearchBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    placeholder = "Search PDF & image tools...",
                    focusRequester = searchFocusRequester,
                    testTag = "tools_search_input"
                )
            }

            item(key = "filters") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .elasticHorizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                ) {
                    ToolCategory.entries.forEach { category ->
                        key(category.name) {
                            CandyFilterChip(
                                label = category.label,
                                selected = selectedCategory == category,
                                onClick = { selectedCategory = category },
                                testTag = "tools_filter_${category.name.lowercase()}"
                            )
                        }
                    }
                }
            }

            if (filteredTools.isEmpty()) {
                val crossMatches = searchResponse.crossCategoryMatches
                item(key = "empty_state") {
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
                                    contentColor = colors.onCandyYellow,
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
                }
            } else {
                val topReason = searchResponse.results.firstOrNull()?.matchReason
                if (searchQuery.isNotBlank() && topReason != null) {
                    item(key = "suggestion_banner") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(FlippRadius.Default))
                                .background(colors.candyYellow)
                                .border(FlippBorders.Compact, MaterialTheme.colorScheme.outline, RoundedCornerShape(FlippRadius.Default))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag("tools_search_suggestion_banner"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Best match: ${filteredTools.first().title} • $topReason",
                                style = FlippTheme.typography.labelSm,
                                color = colors.onCandyYellow
                            )
                        }
                    }
                }

                items(
                    items = toolRows,
                    key = { rowTools -> rowTools.joinToString(":") { it.screenKey } }
                ) { rowTools ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                    ) {
                        rowTools.forEach { tool ->
                            key(tool.screenKey) {
                                val handleClick = remember(tool.screenKey, onToolClick) {
                                    { onToolClick(tool.screenKey) }
                                }
                                DirectoryToolCard(
                                    tool = tool,
                                    onClick = handleClick,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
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

@Composable
private fun DirectoryToolCard(
    tool: FlippToolEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    val genieRegistry = LocalGenieAnchorRegistry.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()

    val cardSeedColor = lerp(colors.surfaceContainerLowest, colors.resolveCandyColor(tool.candyColor), 0.36f)

    CandyShadowSurface(
        modifier = modifier.trackGenieCardBounds(tool.screenKey),
        containerColor = colors.surfaceContainerLowest,
        borderColor = MaterialTheme.colorScheme.outline,
        shadowColor = colors.shadowPink,
        shadowOffset = FlippShadow.Pink,
        shape = RoundedCornerShape(FlippRadius.Sm),
        interactionSource = interactionSource,
        onClick = {
            genieRegistry?.armCardLaunch(tool.screenKey, cardSeedColor)
            onClick()
        },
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
                            .border(FlippBorders.Compact, MaterialTheme.colorScheme.outline, CircleShape)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = tool.badge,
                            style = FlippTheme.typography.monoSm,
                            color = MaterialTheme.colorScheme.onSurface,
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
