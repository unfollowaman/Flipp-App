package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippMotion
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import com.example.ui.theme.rememberPrefersReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

enum class RearrangeLayoutMode {
    LIST,
    GRID
}

@Composable
fun RearrangeLayoutToggle(
    selectedMode: RearrangeLayoutMode,
    onModeSelected: (RearrangeLayoutMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    CandyShadowSurface(
        modifier = modifier.testTag("rearrange_layout_toggle"),
        containerColor = colors.surfaceContainerLowest,
        shadowOffset = FlippShadow.Sm,
        shape = CircleShape
    ) {
        Row(
            modifier = Modifier
                .selectableGroup()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RearrangeLayoutToggleOption(
                label = "List",
                icon = CandyIcons.ViewList,
                selected = selectedMode == RearrangeLayoutMode.LIST,
                contentDesc = "List arrangement",
                testTag = "rearrange_view_list",
                onClick = { onModeSelected(RearrangeLayoutMode.LIST) }
            )
            RearrangeLayoutToggleOption(
                label = "Grid",
                icon = CandyIcons.GridView,
                selected = selectedMode == RearrangeLayoutMode.GRID,
                contentDesc = "Grid arrangement",
                testTag = "rearrange_view_grid",
                onClick = { onModeSelected(RearrangeLayoutMode.GRID) }
            )
        }
    }
}

@Composable
private fun RearrangeLayoutToggleOption(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    contentDesc: String,
    testTag: String,
    onClick: () -> Unit
) {
    val colors = FlippTheme.colors
    Box(
        modifier = Modifier
            .sizeIn(minWidth = FlippSpacing.MinTouchTarget, minHeight = FlippSpacing.MinTouchTarget)
            .clip(CircleShape)
            .then(
                if (selected) {
                    Modifier
                        .background(colors.candyYellow, CircleShape)
                        .border(FlippBorders.Compact, InkColor, CircleShape)
                } else {
                    Modifier
                }
            )
            .testTag(testTag)
            .selectable(
                selected = selected,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = onClick
            )
            .semantics { contentDescription = contentDesc }
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) InkColor else colors.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = FlippTheme.typography.labelSm,
                color = if (selected) InkColor else colors.onSurfaceVariant,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/**
 * Staggered spring entrance cascade keyed on `(revealToken, originalPageNum)` so the initial
 * viewport cards glide in seamlessly on PDF open (or layout mode switch) while subsequent
 * drag/tap reorders never replay entrance transitions.
 */
@Composable
private fun rememberStaggeredEntranceProgress(
    revealToken: Int,
    originalPageNum: Int,
    positionIndex: Int,
    reducedMotion: Boolean
): Float {
    val shouldStagger = !reducedMotion && positionIndex in 0..7
    val anim = remember(revealToken, originalPageNum) {
        Animatable(if (shouldStagger) 0f else 1f)
    }
    LaunchedEffect(revealToken, originalPageNum, reducedMotion) {
        if (reducedMotion || positionIndex > 7) {
            anim.snapTo(1f)
            return@LaunchedEffect
        }
        if (anim.value >= 1f) return@LaunchedEffect
        val staggerDelayMs = positionIndex * 34L
        if (staggerDelayMs > 0L) {
            delay(staggerDelayMs)
        }
        anim.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = 0.82f,
                stiffness = 430f
            )
        )
    }
    return anim.value
}

/**
 * Fixed-bounds preview container that shows a diagonal Candy-Brutalist paper shimmer while
 * rendering in the background and performs a crisp spring + highlight sheen reveal as soon as
 * each page bitmap lands.
 */
@Composable
private fun ProgressivePageThumbnailBox(
    bitmap: Bitmap?,
    originalPageNum: Int,
    isLoadingPreviews: Boolean,
    reducedMotion: Boolean,
    compactListMode: Boolean,
    loadingTestTag: String,
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    val hasValidBitmap = bitmap != null && !bitmap.isRecycled && bitmap.width > 0 && bitmap.height > 0
    val cornerShape = RoundedCornerShape(if (compactListMode) 8.dp else 10.dp)

    val revealScale = remember(originalPageNum) {
        Animatable(if (hasValidBitmap || reducedMotion) 1f else 0.90f)
    }
    val revealAlpha = remember(originalPageNum) {
        Animatable(if (hasValidBitmap || reducedMotion) 1f else 0f)
    }
    val sheenProgress = remember(originalPageNum) {
        Animatable(if (hasValidBitmap || reducedMotion) 1f else 0f)
    }
    val lastRevealedBitmap = remember(originalPageNum) {
        androidx.compose.runtime.mutableStateOf(if (hasValidBitmap) bitmap else null)
    }

    LaunchedEffect(hasValidBitmap, bitmap, reducedMotion) {
        if (!hasValidBitmap) {
            lastRevealedBitmap.value = null
            revealAlpha.snapTo(0f)
            revealScale.snapTo(if (reducedMotion) 1f else 0.90f)
            sheenProgress.snapTo(0f)
            return@LaunchedEffect
        }
        if (reducedMotion) {
            lastRevealedBitmap.value = bitmap
            revealAlpha.snapTo(1f)
            revealScale.snapTo(1f)
            sheenProgress.snapTo(1f)
            return@LaunchedEffect
        }
        if (lastRevealedBitmap.value !== bitmap) {
            lastRevealedBitmap.value = bitmap
            revealAlpha.snapTo(0f)
            revealScale.snapTo(0.90f)
            sheenProgress.snapTo(0f)
            launch {
                revealAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                )
            }
            launch {
                revealScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f)
                )
            }
            launch {
                sheenProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing)
                )
            }
        }
    }

    val shimmerPhase = if (!hasValidBitmap && isLoadingPreviews && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "rearrangePreviewShimmer")
        transition.animateFloat(
            initialValue = -0.5f,
            targetValue = 1.5f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "rearrangePreviewShimmerPhase"
        ).value
    } else {
        -1f
    }

    Box(
        modifier = modifier
            .clip(cornerShape)
            .background(if (hasValidBitmap) Color.White else colors.surfaceContainerLow)
            .border(1.5.dp, if (hasValidBitmap) InkColor else MaterialTheme.colorScheme.outline, cornerShape)
            .drawWithContent {
                drawContent()
                if (!hasValidBitmap && isLoadingPreviews && shimmerPhase >= -0.5f) {
                    val bandWidth = size.width * 0.55f
                    val startX = shimmerPhase * (size.width + bandWidth) - bandWidth
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                colors.candyYellow.copy(alpha = 0.34f),
                                Color.White.copy(alpha = 0.55f),
                                Color.Transparent
                            ),
                            start = Offset(startX, 0f),
                            end = Offset(startX + bandWidth, size.height)
                        )
                    )
                } else if (hasValidBitmap && sheenProgress.value in 0.01f..0.99f) {
                    val flashAlpha = (1f - sheenProgress.value) * 0.42f
                    val sweepX = sheenProgress.value * size.width * 1.4f - size.width * 0.2f
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                colors.candyYellow.copy(alpha = flashAlpha),
                                Color.White.copy(alpha = flashAlpha * 0.9f),
                                Color.Transparent
                            ),
                            start = Offset(sweepX - size.width * 0.25f, 0f),
                            end = Offset(sweepX + size.width * 0.25f, size.height)
                        )
                    )
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (!hasValidBitmap || revealAlpha.value < 0.99f) {
            if (isLoadingPreviews) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag(loadingTestTag)
                        .padding(if (compactListMode) 5.dp else 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (compactListMode) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.72f)
                                    .height(4.dp)
                                    .background(colors.candyYellow.copy(alpha = 0.7f), CircleShape)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .background(InkColor.copy(alpha = 0.14f), CircleShape)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.84f)
                                    .height(3.dp)
                                    .background(InkColor.copy(alpha = 0.14f), CircleShape)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.55f)
                                    .height(3.dp)
                                    .background(InkColor.copy(alpha = 0.10f), CircleShape)
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.42f)
                                    .height(8.dp)
                                    .background(colors.candyYellow.copy(alpha = 0.75f), CircleShape)
                                    .border(1.dp, InkColor.copy(alpha = 0.35f), CircleShape)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.88f)
                                    .height(6.dp)
                                    .background(InkColor.copy(alpha = 0.15f), CircleShape)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.74f)
                                    .height(6.dp)
                                    .background(InkColor.copy(alpha = 0.15f), CircleShape)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.82f)
                                    .height(6.dp)
                                    .background(InkColor.copy(alpha = 0.11f), CircleShape)
                            )
                            Text(
                                text = "Rendering p.$originalPageNum",
                                style = FlippTheme.typography.labelSm,
                                color = colors.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            } else {
                if (compactListMode) {
                    Icon(
                        imageVector = CandyIcons.Description,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = CandyIcons.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = "Page $originalPageNum",
                            style = FlippTheme.typography.labelSm,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        if (hasValidBitmap) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Preview of original page $originalPageNum",
                contentScale = if (compactListMode) ContentScale.Crop else ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (compactListMode) Modifier else Modifier.padding(4.dp))
                    .graphicsLayer {
                        alpha = revealAlpha.value.coerceIn(0f, 1f)
                        val s = revealScale.value
                        scaleX = s
                        scaleY = s
                    }
            )
        }
    }
}

@Composable
fun RearrangePageListView(
    pageOrderList: List<Int>,
    thumbnails: Map<Int, Bitmap>,
    totalPages: Int,
    activeLiftedIndex: Int?,
    canReorder: Boolean,
    badgePalette: List<Color>,
    onCardTap: (Int) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
    isLoadingPreviews: Boolean = false,
    revealToken: Int = 0,
    listState: LazyListState = rememberLazyListState()
) {
    val colors = FlippTheme.colors
    val reducedMotion = rememberPrefersReducedMotion()

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxWidth()
            .testTag("rearrange_list_container"),
        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
    ) {
        itemsIndexed(
            items = pageOrderList,
            key = { _, originalPageNum -> originalPageNum }
        ) { positionIndex, originalPageNum ->
            val bitmap = thumbnails[originalPageNum - 1]
            val posLabel = String.format(Locale.US, "%02d", positionIndex + 1)
            val isLifted = activeLiftedIndex == positionIndex
            val isTargetSlot = activeLiftedIndex != null && !isLifted

            val entranceProgress = rememberStaggeredEntranceProgress(
                revealToken = revealToken,
                originalPageNum = originalPageNum,
                positionIndex = positionIndex,
                reducedMotion = reducedMotion
            )

            val liftScale by animateFloatAsState(
                targetValue = if (isLifted) 1.02f else 1f,
                animationSpec = if (reducedMotion) {
                    snap()
                } else {
                    tween(
                        durationMillis = FlippMotion.PressSnapDurationMs,
                        easing = FlippMotion.PressSnapEasing
                    )
                },
                label = "rearrangeListLiftScale"
            )
            val animatedShadow by animateDpAsState(
                targetValue = if (isLifted) FlippShadow.Lg else FlippShadow.Sm,
                animationSpec = FlippMotion.pressSnapDpSpec(reducedMotion),
                label = "rearrangeListShadow"
            )

            CandyShadowSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(if (isLifted) 4f else 0f)
                    .graphicsLayer {
                        val entranceClamped = entranceProgress.coerceIn(0f, 1.05f)
                        alpha = entranceClamped.coerceIn(0f, 1f)
                        translationY = (1f - entranceClamped) * 16.dp.toPx()
                        val entranceScale = 0.94f + 0.06f * entranceClamped
                        scaleX = liftScale * entranceScale
                        scaleY = liftScale * entranceScale
                    }
                    .then(
                        if (canReorder) {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClickLabel = when {
                                    isLifted -> "Drop page $originalPageNum at position ${positionIndex + 1}"
                                    isTargetSlot -> "Place lifted page at position ${positionIndex + 1}"
                                    else -> "Lift page $originalPageNum to reorder"
                                },
                                onClick = { onCardTap(positionIndex) }
                            )
                        } else {
                            Modifier
                        }
                    )
                    .semantics {
                        if (canReorder) {
                            stateDescription = if (isLifted) {
                                "Lifted for reordering at position ${positionIndex + 1}"
                            } else {
                                "Position ${positionIndex + 1} of $totalPages"
                            }
                        }
                    }
                    .testTag("rearrange_page_row_$positionIndex"),
                containerColor = when {
                    isLifted -> colors.candyYellow
                    isTargetSlot -> colors.surfaceContainerLow
                    else -> colors.surfaceContainerLowest
                },
                shadowOffset = animatedShadow,
                shape = RoundedCornerShape(FlippRadius.Xl)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .background(
                                    if (isLifted) colors.surfaceContainerLowest else badgePalette[positionIndex % badgePalette.size],
                                    CircleShape
                                )
                                .border(FlippBorders.Ui, InkColor, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = posLabel,
                                style = FlippTheme.typography.monoSm,
                                color = InkColor
                            )
                        }

                        ProgressivePageThumbnailBox(
                            bitmap = bitmap,
                            originalPageNum = originalPageNum,
                            isLoadingPreviews = isLoadingPreviews,
                            reducedMotion = reducedMotion,
                            compactListMode = true,
                            loadingTestTag = "rearrange_list_preview_loading_$positionIndex",
                            modifier = Modifier.size(width = 34.dp, height = 44.dp)
                        )

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Page $originalPageNum",
                                style = FlippTheme.typography.titleMd,
                                color = if (isLifted) InkColor else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = when {
                                    isLifted -> "Lifted • Tap slot to drop"
                                    positionIndex + 1 == originalPageNum -> "Position ${positionIndex + 1} of $totalPages"
                                    else -> "Moved from p.$originalPageNum → #${positionIndex + 1}"
                                },
                                style = FlippTheme.typography.bodyMd,
                                color = if (isLifted) InkColor else colors.onSurfaceVariant
                            )
                        }
                    }

                    if (isTargetSlot) {
                        Box(
                            modifier = Modifier
                                .background(colors.candyMint, CircleShape)
                                .border(FlippBorders.Ui, InkColor, CircleShape)
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag("rearrange_place_badge_$positionIndex")
                        ) {
                            Text(
                                text = "Place",
                                style = FlippTheme.typography.labelSm,
                                color = InkColor
                            )
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(
                                onClick = {
                                    if (positionIndex > 0) {
                                        onMovePage(positionIndex, positionIndex - 1)
                                    }
                                },
                                enabled = positionIndex > 0,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("rearrange_list_up_$positionIndex")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .background(
                                            if (positionIndex > 0) colors.candyMint else colors.surfaceContainerLow,
                                            CircleShape
                                        )
                                        .border(
                                            FlippBorders.Ui,
                                            if (positionIndex > 0) InkColor else MaterialTheme.colorScheme.outline,
                                            CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowUp,
                                        contentDescription = "Move page $originalPageNum up",
                                        tint = if (positionIndex > 0) InkColor else colors.outlineVariant
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    if (positionIndex < pageOrderList.lastIndex) {
                                        onMovePage(positionIndex, positionIndex + 1)
                                    }
                                },
                                enabled = positionIndex < pageOrderList.lastIndex,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("rearrange_list_down_$positionIndex")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .background(
                                            if (positionIndex < pageOrderList.lastIndex) colors.candyMint else colors.surfaceContainerLow,
                                            CircleShape
                                        )
                                        .border(
                                            FlippBorders.Ui,
                                            if (positionIndex < pageOrderList.lastIndex) InkColor else MaterialTheme.colorScheme.outline,
                                            CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "Move page $originalPageNum down",
                                        tint = if (positionIndex < pageOrderList.lastIndex) InkColor else colors.outlineVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RearrangePageGridView(
    pageOrderList: List<Int>,
    thumbnails: Map<Int, Bitmap>,
    totalPages: Int,
    activeLiftedIndex: Int?,
    canReorder: Boolean,
    badgePalette: List<Color>,
    onCardTap: (Int) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
    isLoadingPreviews: Boolean = false,
    revealToken: Int = 0,
    gridState: LazyGridState = rememberLazyGridState()
) {
    val colors = FlippTheme.colors
    val reducedMotion = rememberPrefersReducedMotion()

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        state = gridState,
        modifier = modifier
            .fillMaxWidth()
            .testTag("rearrange_grid_container"),
        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd),
        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
    ) {
        gridItemsIndexed(
            items = pageOrderList,
            key = { _, originalPageNum -> originalPageNum }
        ) { positionIndex, originalPageNum ->
            val bitmap = thumbnails[originalPageNum - 1]
            val posLabel = String.format(Locale.US, "%02d", positionIndex + 1)
            val isLifted = activeLiftedIndex == positionIndex
            val isTargetSlot = activeLiftedIndex != null && !isLifted

                    val entranceProgress = rememberStaggeredEntranceProgress(
                        revealToken = revealToken,
                        originalPageNum = originalPageNum,
                        positionIndex = positionIndex,
                        reducedMotion = reducedMotion
                    )

                    val liftScale by animateFloatAsState(
                        targetValue = if (isLifted) 1.03f else 1f,
                        animationSpec = if (reducedMotion) {
                            snap()
                        } else {
                            tween(
                                durationMillis = FlippMotion.PressSnapDurationMs,
                                easing = FlippMotion.PressSnapEasing
                            )
                        },
                        label = "rearrangeGridLiftScale"
                    )
                    val animatedShadow by animateDpAsState(
                        targetValue = if (isLifted) FlippShadow.Lg else FlippShadow.Sm,
                        animationSpec = FlippMotion.pressSnapDpSpec(reducedMotion),
                        label = "rearrangeGridShadow"
                    )

                    CandyShadowSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (isLifted) 4f else 0f)
                            .graphicsLayer {
                                val entranceClamped = entranceProgress.coerceIn(0f, 1.05f)
                                alpha = entranceClamped.coerceIn(0f, 1f)
                                translationY = (1f - entranceClamped) * 18.dp.toPx()
                                val entranceScale = 0.94f + 0.06f * entranceClamped
                                scaleX = liftScale * entranceScale
                                scaleY = liftScale * entranceScale
                            }
                            .then(
                                if (canReorder) {
                                    Modifier.clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Button,
                                        onClickLabel = when {
                                            isLifted -> "Drop page $originalPageNum at position ${positionIndex + 1}"
                                            isTargetSlot -> "Place lifted page at position ${positionIndex + 1}"
                                            else -> "Lift page $originalPageNum to reorder"
                                        },
                                        onClick = { onCardTap(positionIndex) }
                                    )
                                } else {
                                    Modifier
                                }
                            )
                            .semantics {
                                if (canReorder) {
                                    stateDescription = if (isLifted) {
                                        "Lifted for reordering at position ${positionIndex + 1}"
                                    } else {
                                        "Position ${positionIndex + 1} of $totalPages"
                                    }
                                }
                            }
                            .testTag("rearrange_grid_item_$positionIndex"),
                        containerColor = when {
                            isLifted -> colors.candyYellow
                            isTargetSlot -> colors.surfaceContainerLow
                            else -> colors.surfaceContainerLowest
                        },
                        shadowOffset = animatedShadow,
                        shape = RoundedCornerShape(FlippRadius.Xl)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .background(
                                            if (isLifted) colors.surfaceContainerLowest else badgePalette[positionIndex % badgePalette.size],
                                            CircleShape
                                        )
                                        .border(FlippBorders.Ui, InkColor, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = posLabel,
                                        style = FlippTheme.typography.monoSm,
                                        color = InkColor
                                    )
                                }

                                if (isLifted) {
                                    Box(
                                        modifier = Modifier
                                            .background(colors.surfaceContainerLowest, CircleShape)
                                            .border(FlippBorders.Compact, MaterialTheme.colorScheme.outline, CircleShape)
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = "Lifted",
                                            style = FlippTheme.typography.monoSm,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .background(colors.surfaceContainerLow, CircleShape)
                                            .border(FlippBorders.Compact, MaterialTheme.colorScheme.outline, CircleShape)
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = "p.$originalPageNum",
                                            style = FlippTheme.typography.monoSm,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            ProgressivePageThumbnailBox(
                                bitmap = bitmap,
                                originalPageNum = originalPageNum,
                                isLoadingPreviews = isLoadingPreviews,
                                reducedMotion = reducedMotion,
                                compactListMode = false,
                                loadingTestTag = "rearrange_grid_preview_loading_$positionIndex",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(104.dp)
                            )

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "Page $originalPageNum",
                                    style = FlippTheme.typography.titleMd,
                                    color = if (isLifted) InkColor else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = when {
                                        isLifted -> "Tap destination"
                                        positionIndex + 1 == originalPageNum -> "Slot ${positionIndex + 1} of $totalPages"
                                        else -> "Moved to #${positionIndex + 1}"
                                    },
                                    style = FlippTheme.typography.labelSm,
                                    color = if (isLifted) InkColor else colors.onSurfaceVariant,
                                    maxLines = 1,
                                    textAlign = TextAlign.Center
                                )
                            }

                            if (canReorder) {
                                if (isTargetSlot) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .background(colors.candyMint, CircleShape)
                                                .border(FlippBorders.Ui, InkColor, CircleShape)
                                                .padding(horizontal = 14.dp, vertical = 6.dp)
                                                .testTag("rearrange_place_badge_$positionIndex")
                                        ) {
                                            Text(
                                                text = "Place",
                                                style = FlippTheme.typography.labelSm,
                                                color = InkColor
                                            )
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceEvenly,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(
                                            onClick = {
                                                if (positionIndex > 0) {
                                                    onMovePage(positionIndex, positionIndex - 1)
                                                }
                                            },
                                            enabled = positionIndex > 0,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("rearrange_grid_prev_$positionIndex")
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .background(
                                                        if (positionIndex > 0) colors.candyMint else colors.surfaceContainerLow,
                                                        CircleShape
                                                    )
                                                    .border(
                                                        FlippBorders.Ui,
                                                        if (positionIndex > 0) InkColor else MaterialTheme.colorScheme.outline,
                                                        CircleShape
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                                    contentDescription = "Move page $originalPageNum earlier",
                                                    tint = if (positionIndex > 0) InkColor else colors.outlineVariant
                                                )
                                            }
                                        }

                                        IconButton(
                                            onClick = {
                                                if (positionIndex < pageOrderList.lastIndex) {
                                                    onMovePage(positionIndex, positionIndex + 1)
                                                }
                                            },
                                            enabled = positionIndex < pageOrderList.lastIndex,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("rearrange_grid_next_$positionIndex")
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .background(
                                                        if (positionIndex < pageOrderList.lastIndex) colors.candyMint else colors.surfaceContainerLow,
                                                        CircleShape
                                                    )
                                                    .border(
                                                        FlippBorders.Ui,
                                                        if (positionIndex < pageOrderList.lastIndex) InkColor else MaterialTheme.colorScheme.outline,
                                                        CircleShape
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                    contentDescription = "Move page $originalPageNum later",
                                                    tint = if (positionIndex < pageOrderList.lastIndex) InkColor else colors.outlineVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
        }
    }
}
