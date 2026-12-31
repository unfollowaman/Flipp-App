package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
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
import java.util.Locale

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

            var wasLifted by remember { mutableStateOf(isLifted) }
            if (isLifted) wasLifted = true
            val liftProgress by if (wasLifted) {
                animateFloatAsState(
                    targetValue = if (isLifted) 1f else 0f,
                    animationSpec = if (reducedMotion) {
                        snap()
                    } else {
                        tween(
                            durationMillis = FlippMotion.PressSnapDurationMs,
                            easing = FlippMotion.PressSnapEasing
                        )
                    },
                    label = "rearrangeListLift"
                )
            } else {
                remember { mutableFloatStateOf(0f) }
            }
            val liftScale = 1f + 0.02f * liftProgress
            val animatedShadow = FlippShadow.Sm + (FlippShadow.Lg - FlippShadow.Sm) * liftProgress

            val listCardInteraction = remember { MutableInteractionSource() }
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
                                interactionSource = listCardInteraction,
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
                shape = RoundedCornerShape(FlippRadius.Xl),
                pressIndicationSource = if (canReorder) listCardInteraction else null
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
                                .border(
                                    FlippBorders.Ui,
                                    MaterialTheme.colorScheme.outline,
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = posLabel,
                                style = FlippTheme.typography.monoSm,
                                color = if (isLifted) MaterialTheme.colorScheme.onSurface else colors.onCandyColor(badgePalette[positionIndex % badgePalette.size])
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
                                color = if (isLifted) colors.onCandyYellow else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = when {
                                    isLifted -> "Lifted • Tap slot to drop"
                                    positionIndex + 1 == originalPageNum -> "Position ${positionIndex + 1} of $totalPages"
                                    else -> "Moved from p.$originalPageNum → #${positionIndex + 1}"
                                },
                                style = FlippTheme.typography.bodyMd,
                                color = if (isLifted) colors.onCandyYellow else colors.onSurfaceVariant
                            )
                        }
                    }

                    if (isTargetSlot) {
                        Box(
                            modifier = Modifier
                                .background(colors.candyMint, CircleShape)
                                .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape)
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag("rearrange_place_badge_$positionIndex")
                        ) {
                            Text(
                                text = "Place",
                                style = FlippTheme.typography.labelSm,
                                color = colors.onCandyMint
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
                                            MaterialTheme.colorScheme.outline,
                                            CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowUp,
                                        contentDescription = "Move page $originalPageNum up",
                                        tint = if (positionIndex > 0) colors.onCandyMint else colors.outlineVariant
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
                                            MaterialTheme.colorScheme.outline,
                                            CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "Move page $originalPageNum down",
                                        tint = if (positionIndex < pageOrderList.lastIndex) colors.onCandyMint else colors.outlineVariant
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

                    var wasLifted by remember { mutableStateOf(isLifted) }
                    if (isLifted) wasLifted = true
                    val liftProgress by if (wasLifted) {
                        animateFloatAsState(
                            targetValue = if (isLifted) 1f else 0f,
                            animationSpec = if (reducedMotion) {
                                snap()
                            } else {
                                tween(
                                    durationMillis = FlippMotion.PressSnapDurationMs,
                                    easing = FlippMotion.PressSnapEasing
                                )
                            },
                            label = "rearrangeGridLift"
                        )
                    } else {
                        remember { mutableFloatStateOf(0f) }
                    }
                    val liftScale = 1f + 0.03f * liftProgress
                    val animatedShadow = FlippShadow.Sm + (FlippShadow.Lg - FlippShadow.Sm) * liftProgress

                    val gridCardInteraction = remember { MutableInteractionSource() }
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
                                        interactionSource = gridCardInteraction,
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
                        shape = RoundedCornerShape(FlippRadius.Xl),
                        pressIndicationSource = if (canReorder) gridCardInteraction else null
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
                                        .border(
                                            FlippBorders.Ui,
                                            MaterialTheme.colorScheme.outline,
                                            CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = posLabel,
                                        style = FlippTheme.typography.monoSm,
                                        color = if (isLifted) MaterialTheme.colorScheme.onSurface else colors.onCandyColor(badgePalette[positionIndex % badgePalette.size])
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
                                    color = if (isLifted) colors.onCandyYellow else MaterialTheme.colorScheme.onSurface,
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
                                    color = if (isLifted) colors.onCandyYellow else colors.onSurfaceVariant,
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
                                                .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape)
                                                .padding(horizontal = 14.dp, vertical = 6.dp)
                                                .testTag("rearrange_place_badge_$positionIndex")
                                        ) {
                                            Text(
                                                text = "Place",
                                                style = FlippTheme.typography.labelSm,
                                                color = colors.onCandyMint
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
                                                        MaterialTheme.colorScheme.outline,
                                                        CircleShape
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                                    contentDescription = "Move page $originalPageNum earlier",
                                                    tint = if (positionIndex > 0) colors.onCandyMint else colors.outlineVariant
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
                                                        MaterialTheme.colorScheme.outline,
                                                        CircleShape
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                    contentDescription = "Move page $originalPageNum later",
                                                    tint = if (positionIndex < pageOrderList.lastIndex) colors.onCandyMint else colors.outlineVariant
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
