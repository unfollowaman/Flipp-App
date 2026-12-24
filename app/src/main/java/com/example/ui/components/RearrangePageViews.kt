package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
                tint = InkColor,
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

@Composable
fun RearrangePageListView(
    pageOrderList: List<Int>,
    thumbnails: List<Bitmap>,
    totalPages: Int,
    activeLiftedIndex: Int?,
    canReorder: Boolean,
    badgePalette: List<Color>,
    onCardTap: (Int) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    val reducedMotion = rememberPrefersReducedMotion()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("rearrange_list_container"),
        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
    ) {
        pageOrderList.forEachIndexed { positionIndex, originalPageNum ->
            val bitmap = thumbnails.getOrNull(originalPageNum - 1)
            val posLabel = String.format(Locale.US, "%02d", positionIndex + 1)
            val isLifted = activeLiftedIndex == positionIndex
            val isTargetSlot = activeLiftedIndex != null && !isLifted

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
                        scaleX = liftScale
                        scaleY = liftScale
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

                        if (bitmap != null && !bitmap.isRecycled && bitmap.width > 0 && bitmap.height > 0) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "Preview of original page $originalPageNum",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 34.dp, height = 44.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.5.dp, InkColor, RoundedCornerShape(8.dp))
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Page $originalPageNum",
                                style = FlippTheme.typography.titleMd,
                                color = InkColor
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
                                        .border(FlippBorders.Ui, InkColor, CircleShape),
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
                                        .border(FlippBorders.Ui, InkColor, CircleShape),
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
    thumbnails: List<Bitmap>,
    totalPages: Int,
    activeLiftedIndex: Int?,
    canReorder: Boolean,
    badgePalette: List<Color>,
    onCardTap: (Int) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    val reducedMotion = rememberPrefersReducedMotion()
    val indexedEntries = remember(pageOrderList) {
        pageOrderList.mapIndexed { idx, originalPageNum -> idx to originalPageNum }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("rearrange_grid_container"),
        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
    ) {
        indexedEntries.chunked(2).forEach { rowEntries ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
            ) {
                rowEntries.forEach { (positionIndex, originalPageNum) ->
                    val bitmap = thumbnails.getOrNull(originalPageNum - 1)
                    val posLabel = String.format(Locale.US, "%02d", positionIndex + 1)
                    val isLifted = activeLiftedIndex == positionIndex
                    val isTargetSlot = activeLiftedIndex != null && !isLifted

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
                            .weight(1f)
                            .zIndex(if (isLifted) 4f else 0f)
                            .graphicsLayer {
                                scaleX = liftScale
                                scaleY = liftScale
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
                                            .border(FlippBorders.Compact, InkColor, CircleShape)
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = "Lifted",
                                            style = FlippTheme.typography.monoSm,
                                            color = InkColor
                                        )
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .background(colors.surfaceContainerLow, CircleShape)
                                            .border(FlippBorders.Compact, InkColor, CircleShape)
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = "p.$originalPageNum",
                                            style = FlippTheme.typography.monoSm,
                                            color = InkColor
                                        )
                                    }
                                }
                            }

                            if (bitmap != null && !bitmap.isRecycled && bitmap.width > 0 && bitmap.height > 0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(104.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White)
                                        .border(1.5.dp, InkColor, RoundedCornerShape(10.dp))
                                        .padding(4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(
                                        bitmap = bitmap.asImageBitmap(),
                                        contentDescription = "Preview of original page $originalPageNum",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(104.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.surfaceContainerLow)
                                        .border(1.5.dp, InkColor, RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = CandyIcons.Description,
                                            contentDescription = null,
                                            tint = InkColor,
                                            modifier = Modifier.size(24.dp)
                                        )
                                        Text(
                                            text = "Page $originalPageNum",
                                            style = FlippTheme.typography.labelSm,
                                            color = InkColor
                                        )
                                    }
                                }
                            }

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "Page $originalPageNum",
                                    style = FlippTheme.typography.titleMd,
                                    color = InkColor,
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
                                                    .border(FlippBorders.Ui, InkColor, CircleShape),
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
                                                    .border(FlippBorders.Ui, InkColor, CircleShape),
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
                if (rowEntries.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
