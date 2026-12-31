package com.example.screens

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.example.ui.components.CandyShadowSurface
import com.example.ui.components.FlippWordmark
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippMotion
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import com.example.ui.theme.rememberPrefersReducedMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private class SheetAnimationJobHolder {
    var job: Job? = null
}

/**
 * Candy Brutalism bottom sheet overlay with spring-driven upward reveal,
 * accelerated slide-down exit, Predictive Back slide-down preview, and
 * interactive swipe-down dismissal anywhere on the sheet.
 */
@Composable
fun CandyBottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    paneTitle: String = "Quick menu",
    sheetTestTag: String = "candy_bottom_sheet",
    dragHandleTestTag: String = "candy_bottom_sheet_drag_handle",
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = FlippTheme.colors
    val outline = MaterialTheme.colorScheme.outline
    val reducedMotion = rememberPrefersReducedMotion()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val onDismissState = rememberUpdatedState(onDismiss)
    val sheetShape = RoundedCornerShape(topStart = FlippRadius.Xl, topEnd = FlippRadius.Xl)

    var openProgress by remember { mutableFloatStateOf(if (visible) 1f else 0f) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var predictiveBackFraction by remember { mutableFloatStateOf(0f) }
    var sheetHeightPx by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var isDismissing by remember { mutableStateOf(false) }
    var isAnimating by remember { mutableStateOf(false) }
    var isPointerDown by remember { mutableStateOf(false) }
    val jobHolder = remember { SheetAnimationJobHolder() }

    val fallbackOffscreenPx = with(density) { 480.dp.toPx() }
    val dismissVelocityPx = with(density) { 550.dp.toPx() }
    val maxDismissDistancePx = with(density) { 104.dp.toPx() }

    val shouldRender = visible || openProgress > 0.001f || dragOffsetPx > 0.5f || isAnimating

    fun catchOpeningIfNeeded() {
        jobHolder.job?.cancel()
        jobHolder.job = null
        isAnimating = false
        if (openProgress < 1f) {
            val h = if (sheetHeightPx > 0f) sheetHeightPx else fallbackOffscreenPx
            dragOffsetPx = (dragOffsetPx + (1f - openProgress) * h).coerceAtLeast(0f)
            openProgress = 1f
        }
    }

    fun applyDragDelta(deltaY: Float): Float {
        if (isDismissing) return 0f
        catchOpeningIfNeeded()
        val previous = dragOffsetPx
        val next = (previous + deltaY).coerceAtLeast(0f)
        dragOffsetPx = next
        if (next > 0f) {
            isDragging = true
        }
        return next - previous
    }

    fun settleOrDismiss(velocityY: Float) {
        isDragging = false
        if (isDismissing) return
        val h = if (sheetHeightPx > 0f) sheetHeightPx else fallbackOffscreenPx
        val dismissThresholdPx = minOf(maxDismissDistancePx, h * 0.28f)
        val current = dragOffsetPx
        val shouldDismiss = velocityY >= dismissVelocityPx ||
            (current >= dismissThresholdPx && velocityY > -dismissVelocityPx)

        jobHolder.job?.cancel()
        jobHolder.job = scope.launch {
            isAnimating = true
            try {
                if (shouldDismiss) {
                    isDismissing = true
                    if (!reducedMotion && h > current) {
                        val anim = Animatable(current)
                        anim.animateTo(
                            targetValue = h,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = 620f
                            ),
                            initialVelocity = velocityY.coerceAtLeast(0f)
                        ) {
                            dragOffsetPx = value.coerceAtLeast(0f)
                        }
                    }
                    openProgress = 0f
                    dragOffsetPx = 0f
                    isDismissing = false
                    isAnimating = false
                    onDismissState.value()
                } else {
                    if (!reducedMotion && current > 0.5f) {
                        val anim = Animatable(current)
                        anim.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = 500f
                            ),
                            initialVelocity = velocityY
                        ) {
                            dragOffsetPx = value.coerceAtLeast(0f)
                        }
                    }
                    dragOffsetPx = 0f
                }
            } finally {
                if (jobHolder.job === coroutineContext[Job]) {
                    jobHolder.job = null
                    isAnimating = false
                }
            }
        }
    }

    LaunchedEffect(visible, reducedMotion) {
        if (visible) {
            jobHolder.job?.cancel()
            jobHolder.job = null
            isDismissing = false
            isDragging = false
            dragOffsetPx = 0f
            predictiveBackFraction = 0f
            if (reducedMotion) {
                openProgress = 1f
                isAnimating = false
            } else if (openProgress < 0.999f) {
                isAnimating = true
                try {
                    val anim = Animatable(openProgress)
                    anim.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = 440f
                        )
                    ) {
                        openProgress = value.coerceIn(0f, 1f)
                    }
                    openProgress = 1f
                } finally {
                    isAnimating = false
                }
            } else {
                openProgress = 1f
            }
        } else {
            jobHolder.job?.cancel()
            jobHolder.job = null
            isDragging = false
            predictiveBackFraction = 0f
            if (openProgress <= 0.001f && dragOffsetPx <= 0.5f) {
                openProgress = 0f
                dragOffsetPx = 0f
                isDismissing = false
                isAnimating = false
            } else if (reducedMotion) {
                openProgress = 0f
                dragOffsetPx = 0f
                isDismissing = false
                isAnimating = false
            } else {
                isAnimating = true
                try {
                    val anim = Animatable(openProgress)
                    anim.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(
                            durationMillis = FlippMotion.SheetExitDurationMs,
                            easing = FlippMotion.SheetExitEasing
                        )
                    ) {
                        openProgress = value.coerceIn(0f, 1f)
                    }
                } finally {
                    openProgress = 0f
                    dragOffsetPx = 0f
                    isDismissing = false
                    isAnimating = false
                }
            }
        }
    }

    PredictiveBackHandler(enabled = visible) { progressFlow ->
        try {
            progressFlow.collect { backEvent ->
                predictiveBackFraction = backEvent.progress.coerceIn(0f, 1f)
            }
            predictiveBackFraction = 0f
            onDismissState.value()
        } catch (_: CancellationException) {
            predictiveBackFraction = 0f
        }
    }

    if (!shouldRender) return

    val resolvedHeightPx = if (sheetHeightPx > 0f) sheetHeightPx else fallbackOffscreenPx
    val predictiveOffsetPx = if (reducedMotion) 0f else (predictiveBackFraction * resolvedHeightPx * 0.42f)
    val totalDragPx = (dragOffsetPx + predictiveOffsetPx).coerceAtLeast(0f)
    val dragDismissFraction = (totalDragPx / resolvedHeightPx).coerceIn(0f, 1f)
    val effectiveVisibleFraction = (openProgress * (1f - dragDismissFraction)).coerceIn(0f, 1f)
    val scrimAlpha = 0.50f * effectiveVisibleFraction

    val contentScrollState = rememberScrollState()
    val draggableState = rememberDraggableState { delta ->
        applyDragDelta(delta)
    }
    val sheetNestedScrollConnection = remember(contentScrollState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                if (dragOffsetPx > 0f && available.y < 0f) {
                    val consumedY = applyDragDelta(available.y)
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                if (available.y > 0f) {
                    val consumedY = applyDragDelta(available.y)
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (dragOffsetPx > 0f) {
                    settleOrDismiss(available.y)
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (dragOffsetPx > 0f) {
                    settleOrDismiss(available.y)
                    return available
                }
                if (available.y >= dismissVelocityPx && contentScrollState.value == 0 && consumed.y == 0f) {
                    settleOrDismiss(available.y)
                    return available
                }
                isDragging = false
                return Velocity.Zero
            }
        }
    }

    val handleWidth by animateDpAsState(
        targetValue = if (isDragging || predictiveBackFraction > 0.05f) 56.dp else 42.dp,
        animationSpec = FlippMotion.pressSnapDpSpec(reducedMotion),
        label = "sheetHandleWidth"
    )
    val handleAlpha by animateFloatAsState(
        targetValue = if (isDragging || predictiveBackFraction > 0.05f) 0.70f else 0.35f,
        animationSpec = FlippMotion.progressFloatSpec(reducedMotion),
        label = "sheetHandleAlpha"
    )
    val innerRevealOffsetPx = with(density) { 14.dp.toPx() } * (1f - openProgress)
    val innerRevealAlpha = (0.45f + 0.55f * openProgress).coerceIn(0f, 1f)

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(InkColor.copy(alpha = scrimAlpha))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "Dismiss menu",
                    onClick = onDismiss
                )
                .testTag("${sheetTestTag}_scrim")
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = FlippSpacing.ContentMaxWidth)
                .onSizeChanged { size ->
                    sheetHeightPx = size.height.toFloat()
                }
                .graphicsLayer {
                    val h = if (size.height > 0f) size.height else fallbackOffscreenPx
                    val closeOffset = (1f - openProgress) * h
                    translationY = (closeOffset + totalDragPx).coerceAtLeast(0f)
                }
                .clip(sheetShape)
                .background(colors.surfaceContainerLowest, sheetShape)
                .border(FlippBorders.Ui, outline, sheetShape)
                .semantics {
                    this.paneTitle = paneTitle
                    customActions = listOf(
                        CustomAccessibilityAction(label = "Close menu") {
                            onDismissState.value()
                            true
                        }
                    )
                }
                .testTag(sheetTestTag)
                .nestedScroll(sheetNestedScrollConnection)
                .draggable(
                    orientation = Orientation.Vertical,
                    state = draggableState,
                    enabled = !isDismissing,
                    onDragStarted = {
                        isDragging = true
                        catchOpeningIfNeeded()
                    },
                    onDragStopped = { velocity ->
                        settleOrDismiss(velocity)
                    }
                )
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        isPointerDown = true
                        do {
                            val event = awaitPointerEvent(pass = PointerEventPass.Final)
                        } while (event.changes.any { it.pressed })
                        isPointerDown = false
                        scope.launch {
                            withFrameNanos { }
                            if (!isPointerDown && !isAnimating && !isDismissing && dragOffsetPx > 0f) {
                                settleOrDismiss(0f)
                            }
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures {
                        // Consume non-interactive taps on the sheet surface so the scrim doesn't dismiss.
                    }
                }
                .navigationBarsPadding()
                .padding(horizontal = FlippSpacing.GutterLg, vertical = FlippSpacing.GutterMd),
            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(handleWidth)
                    .height(4.dp)
                    .background(outline.copy(alpha = handleAlpha), CircleShape)
                    .semantics {
                        contentDescription = "Sheet drag handle, swipe down to close"
                    }
                    .testTag(dragHandleTestTag)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .graphicsLayer {
                        translationY = innerRevealOffsetPx
                        alpha = innerRevealAlpha
                    }
                    .verticalScroll(contentScrollState),
                verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd),
                content = content
            )
        }
    }
}

/**
 * Functional Quick Menu Bottom Sheet opened by the top-left yellow circular Menu button.
 */
@Composable
fun FlippQuickMenuSheet(
    visible: Boolean,
    onNavigateTab: (RootTab) -> Unit,
    onOpenTool: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = FlippTheme.colors
    CandyBottomSheet(
        visible = visible,
        onDismiss = onDismiss,
        paneTitle = "Quick menu",
        sheetTestTag = "quick_menu_sheet",
        dragHandleTestTag = "quick_menu_drag_handle"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FlippWordmark()
            Text(
                text = "${FlippToolCatalog.allTools.size} OFFLINE TOOLS",
                style = FlippTheme.typography.monoSm,
                color = colors.onSurfaceVariant
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)) {
            Text(
                text = "Quick Jump",
                style = FlippTheme.typography.labelLg,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() }
            )
            QuickMenuActionRow("PDF Scanner (Camera)", colors.candyYellow, "quick_menu_pdf_scanner") {
                onDismiss()
                onOpenTool("pdf_scanner")
            }
            QuickMenuActionRow("All ${FlippToolCatalog.allTools.size} PDF & Image Tools", colors.candyPink, "quick_menu_all_tools") {
                onDismiss()
                onNavigateTab(RootTab.TOOLS)
            }
            QuickMenuActionRow("My Files (Session SAF)", colors.candyBlue, "quick_menu_files") {
                onDismiss()
                onNavigateTab(RootTab.FILES)
            }
            QuickMenuActionRow("Images to PDF", colors.candyMint, "quick_menu_images_pdf") {
                onDismiss()
                onOpenTool("image_pdf")
            }
            QuickMenuActionRow("Privacy & Settings", colors.candyLavender, "quick_menu_settings") {
                onDismiss()
                onNavigateTab(RootTab.SETTINGS)
            }
        }

        Spacer(modifier = Modifier.height(FlippSpacing.GutterXs))
    }
}

@Composable
private fun QuickMenuActionRow(
    label: String,
    accent: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val colors = FlippTheme.colors
    CandyShadowSurface(
        modifier = Modifier.fillMaxWidth(),
        containerColor = colors.surfaceContainerLow,
        borderColor = MaterialTheme.colorScheme.outline,
        shadowColor = colors.shadow,
        shadowOffset = FlippShadow.Sm,
        shape = CircleShape,
        onClick = onClick,
        onClickLabel = label,
        testTag = testTag
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = FlippSpacing.MinTouchTarget)
                .padding(horizontal = FlippSpacing.GutterLg, vertical = FlippSpacing.GutterSm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(accent)
                        .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                )
                Text(
                    text = label,
                    style = FlippTheme.typography.titleMd,
                    color = MaterialTheme.colorScheme.onSurface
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
