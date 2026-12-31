package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.unit.dp
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.rememberPrefersReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
                        .border(FlippBorders.Compact, MaterialTheme.colorScheme.outline, CircleShape)
                } else {
                    Modifier
                }
            )
            .testTag(testTag)
            .selectable(
                selected = selected,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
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
                tint = if (selected) colors.onCandyYellow else colors.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = FlippTheme.typography.labelSm,
                color = if (selected) colors.onCandyYellow else colors.onSurfaceVariant,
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
internal fun rememberStaggeredEntranceProgress(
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
internal fun ProgressivePageThumbnailBox(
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
        mutableStateOf(if (hasValidBitmap) bitmap else null)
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
            .border(1.5.dp, MaterialTheme.colorScheme.outline, cornerShape)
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
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f), CircleShape)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.84f)
                                    .height(3.dp)
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f), CircleShape)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.55f)
                                    .height(3.dp)
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f), CircleShape)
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
                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), CircleShape)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.88f)
                                    .height(6.dp)
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f), CircleShape)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.74f)
                                    .height(6.dp)
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f), CircleShape)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.82f)
                                    .height(6.dp)
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.11f), CircleShape)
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
