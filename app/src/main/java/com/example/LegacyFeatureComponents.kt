package com.example

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.components.CandyLoadingSpinner
import com.example.ui.components.elasticVerticalScroll
import com.example.ui.theme.CandyMint
import com.example.ui.theme.CandyYellow
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor

@Composable
fun ToolScreenTemplate(
    title: String,
    desc: String,
    badgeLabel: String,
    onBack: () -> Unit,
    badgeColor: Color,
    content: @Composable () -> Unit
) {
    val colors = FlippTheme.colors
    val outline = MaterialTheme.colorScheme.outline
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceContainerLowest)
                .statusBarsPadding()
                .height(FlippSpacing.NavbarHeight)
                .bottomBorder(FlippBorders.Ui, outline)
                .padding(horizontal = FlippSpacing.GutterLg)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(FlippSpacing.MinTouchTarget)
                    .testTag("back_button")
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(colors.surfaceContainerLowest, RoundedCornerShape(FlippRadius.Default))
                        .border(FlippBorders.Ui, outline, RoundedCornerShape(FlippRadius.Default)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Navigate back",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Text(
                text = title,
                style = FlippTheme.typography.titleLg,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            ToolBadge(text = badgeLabel, backgroundColor = badgeColor)
        }
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = FlippSpacing.ContentMaxWidth)
                    .fillMaxSize()
                    .elasticVerticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = FlippSpacing.PageMargin, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterLg)
            ) {
                val resolvedCardBg = resolveAdaptiveSurface(badgeColor)
                val onCard = resolveOnSurfaceColor(resolvedCardBg)
                BrutalistShadowBox(
                    modifier = Modifier.fillMaxWidth(),
                    backgroundColor = resolvedCardBg,
                    cornerRadius = FlippRadius.Lg
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterLg)
                    ) {
                        Text(
                            text = title,
                            style = FlippTheme.typography.headlineMd,
                            color = onCard,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                        Text(
                            text = desc,
                            style = FlippTheme.typography.bodyMd,
                            color = onCard.copy(alpha = 0.85f)
                        )
                    }
                }
                content()
            }
        }
    }
}

@Composable
fun FeaturePageScaffold(
    title: String,
    desc: String,
    badgeLabel: String,
    onBack: () -> Unit,
    badgeColor: Color = CandyYellow,
    privacyReassurance: String = "100% on-device • Never leaves your phone",
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = FlippTheme.colors
    val outline = MaterialTheme.colorScheme.outline

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceContainerLowest)
                .statusBarsPadding()
                .height(FlippSpacing.NavbarHeight)
                .bottomBorder(FlippBorders.Ui, outline)
                .padding(horizontal = FlippSpacing.GutterLg)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(FlippSpacing.MinTouchTarget)
                    .testTag("back_button")
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(colors.surfaceContainerLowest, RoundedCornerShape(FlippRadius.Default))
                        .border(FlippBorders.Ui, outline, RoundedCornerShape(FlippRadius.Default)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Navigate back",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Text(
                text = title,
                style = FlippTheme.typography.titleLg,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            ToolBadge(text = badgeLabel, backgroundColor = badgeColor)
        }

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = FlippSpacing.ContentMaxWidth)
                    .fillMaxSize()
                    .elasticVerticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = FlippSpacing.PageMargin, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterLg)
            ) {
                BrutalistShadowBox(
                    modifier = Modifier.fillMaxWidth(),
                    backgroundColor = colors.surfaceContainerLowest,
                    cornerRadius = FlippRadius.Md
                ) {
                    Column(modifier = Modifier.padding(FlippSpacing.GutterLg)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = title,
                                style = FlippTheme.typography.headlineMd,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            ToolBadge(text = badgeLabel, backgroundColor = badgeColor)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = desc,
                            style = FlippTheme.typography.bodyMd,
                            color = colors.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .background(colors.candyLavender, CircleShape)
                                .border(1.5.dp, InkColor, CircleShape)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "Privacy guaranteed",
                                tint = InkColor,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = privacyReassurance,
                                style = FlippTheme.typography.labelSm,
                                color = InkColor
                            )
                        }
                    }
                }

                content()
            }
        }
    }
}

@Composable
fun SelectedFileCard(
    fileName: String,
    modifier: Modifier = Modifier,
    fileSizeStr: String? = null,
    pageCount: Int? = null,
    fileTypeBadge: String = "PDF",
    badgeColor: Color = CandyYellow,
    previewBitmap: Bitmap? = null,
    onChangeFile: (() -> Unit)? = null
) {
    val colors = FlippTheme.colors
    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = colors.surfaceContainerLow,
        cornerRadius = FlippRadius.Default
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (previewBitmap != null && !previewBitmap.isRecycled) {
                Image(
                    bitmap = previewBitmap.asImageBitmap(),
                    contentDescription = "Document thumbnail preview",
                    modifier = Modifier
                        .size(48.dp)
                        .background(colors.surfaceContainerLowest, RoundedCornerShape(6.dp))
                        .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(colors.surfaceContainerLowest, RoundedCornerShape(FlippRadius.Sm))
                        .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(FlippRadius.Sm)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = fileTypeBadge,
                        style = FlippTheme.typography.monoSm,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = fileName,
                    style = FlippTheme.typography.titleMd,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ToolBadge(text = fileTypeBadge, backgroundColor = badgeColor)
                    if (pageCount != null && pageCount > 0) {
                        Text(
                            text = "$pageCount pages",
                            style = FlippTheme.typography.monoSm,
                            color = colors.onSurfaceVariant
                        )
                    }
                    if (fileSizeStr != null) {
                        Text(
                            text = "• $fileSizeStr",
                            style = FlippTheme.typography.monoSm,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            }

            if (onChangeFile != null) {
                Spacer(modifier = Modifier.width(4.dp))
                IconButton(
                    onClick = onChangeFile,
                    modifier = Modifier
                        .size(FlippSpacing.MinTouchTarget)
                        .testTag("change_file_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(colors.surfaceContainerLowest, RoundedCornerShape(FlippRadius.Sm))
                            .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(FlippRadius.Sm)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Change file",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CollapsibleSettingsCard(
    modifier: Modifier = Modifier,
    title: String = "Settings & Options",
    initiallyExpanded: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    var isExpanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val colors = FlippTheme.colors

    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = colors.surfaceContainerLowest,
        cornerRadius = FlippRadius.Default
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = FlippSpacing.MinTouchTarget)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClickLabel = if (isExpanded) "Collapse settings" else "Expand settings",
                        onClick = { isExpanded = !isExpanded }
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    style = FlippTheme.typography.titleMd,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Icon(
                    imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (isExpanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            if (isExpanded) {
                Spacer(modifier = Modifier.height(10.dp))
                content()
            }
        }
    }
}

@Composable
fun FeatureHowItWorksCard(
    modifier: Modifier = Modifier,
    step1: String = "Select your file from device",
    step2: String = "Customize processing options",
    step3: String = "Export and save locally"
) {
    val colors = FlippTheme.colors
    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = colors.surfaceContainerLow,
        cornerRadius = FlippRadius.Default
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Text(
                text = "HOW IT WORKS",
                style = FlippTheme.typography.monoSm,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(10.dp))
            listOf("1" to step1, "2" to step2, "3" to step3).forEach { (num, text) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .background(colors.candyYellow, CircleShape)
                            .border(FlippBorders.Ui, InkColor, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = num,
                            style = FlippTheme.typography.monoSm,
                            color = InkColor
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = text,
                        style = FlippTheme.typography.bodyMd,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
fun ProcessingStageCard(
    progress: Float,
    statusText: String,
    modifier: Modifier = Modifier,
    stepDetails: String? = null
) {
    val colors = FlippTheme.colors
    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = colors.surfaceContainerLowest,
        cornerRadius = FlippRadius.Md
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CandyLoadingSpinner(size = 40.dp)
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = statusText,
                style = FlippTheme.typography.titleLg,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            if (stepDetails != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stepDetails,
                    style = FlippTheme.typography.bodyMd,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            StageProgressBar(progress = progress, label = statusText)
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "On-device processing",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Processing locally on your device",
                    style = FlippTheme.typography.bodyMd,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun CompletedHeroCard(
    modifier: Modifier = Modifier,
    title: String = "✓ Conversion complete!",
    subtitle: String = "Your output is ready to download.",
    primaryButtonText: String = "Download Output 📁",
    onPrimaryClick: () -> Unit,
    secondaryButtonText: String = "Convert Another ↺",
    onSecondaryClick: () -> Unit,
    accentColor: Color = CandyMint
) {
    val resolvedBg = resolveAdaptiveSurface(accentColor)
    val onBg = resolveOnSurfaceColor(resolvedBg)
    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = resolvedBg,
        cornerRadius = FlippRadius.Md
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                style = FlippTheme.typography.headlineMd,
                color = onBg,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = FlippTheme.typography.bodyMd,
                color = onBg.copy(alpha = 0.85f),
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(20.dp))
            BrutalistButton(
                text = primaryButtonText,
                onClick = onPrimaryClick,
                backgroundColor = CandyYellow,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(10.dp))
            BrutalistButton(
                text = secondaryButtonText,
                onClick = onSecondaryClick,
                backgroundColor = FlippTheme.colors.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun IndividualOutputCard(
    title: String,
    bitmap: Bitmap?,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = colors.surfaceContainerLowest,
        cornerRadius = FlippRadius.Default
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (bitmap != null && !bitmap.isRecycled) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Page thumbnail for $title",
                    modifier = Modifier
                        .size(56.dp)
                        .background(colors.surfaceContainerLow, RoundedCornerShape(6.dp))
                        .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                style = FlippTheme.typography.titleMd,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(8.dp))
            BrutalistButton(
                text = "Save",
                onClick = onSave,
                backgroundColor = CandyYellow,
                modifier = Modifier.widthIn(min = 90.dp)
            )
        }
    }
}

@Composable
fun ErrorCard(
    errorMessage: String,
    modifier: Modifier = Modifier,
    onDismissOrRetry: (() -> Unit)? = null,
    retryButtonText: String = "Try Again"
) {
    val colors = FlippTheme.colors
    val container = MaterialTheme.colorScheme.errorContainer
    val onContainer = MaterialTheme.colorScheme.onErrorContainer
    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = container,
        cornerRadius = FlippRadius.Default
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.error)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(FlippSpacing.GutterLg)
            ) {
                Text(
                    text = "⚠️ Operation Failed",
                    style = FlippTheme.typography.titleMd,
                    color = onContainer
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = errorMessage,
                    style = FlippTheme.typography.bodyMd,
                    color = onContainer
                )
                if (onDismissOrRetry != null) {
                    Spacer(modifier = Modifier.height(14.dp))
                    BrutalistButton(
                        text = retryButtonText,
                        onClick = onDismissOrRetry,
                        backgroundColor = colors.surfaceContainerLowest
                    )
                }
            }
        }
    }
}

@Composable
fun MultiFileQueueCard(
    index: Int,
    fileName: String,
    modifier: Modifier = Modifier,
    fileSizeStr: String? = null,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    canMoveUp: Boolean = true,
    canMoveDown: Boolean = true
) {
    val colors = FlippTheme.colors
    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = colors.surfaceContainerLowest,
        cornerRadius = FlippRadius.Default
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .background(colors.candyYellow, RoundedCornerShape(6.dp))
                    .border(1.5.dp, InkColor, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${index + 1}",
                    style = FlippTheme.typography.monoSm,
                    color = InkColor
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = fileName,
                    style = FlippTheme.typography.titleMd,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (fileSizeStr != null) {
                    Text(
                        text = fileSizeStr,
                        style = FlippTheme.typography.monoSm,
                        color = colors.onSurfaceVariant
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onMoveUp != null) {
                    IconButton(
                        onClick = onMoveUp,
                        enabled = canMoveUp,
                        modifier = Modifier.size(FlippSpacing.MinTouchTarget)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = "Move item ${index + 1} up",
                            tint = if (canMoveUp) MaterialTheme.colorScheme.onSurface else colors.outlineVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                if (onMoveDown != null) {
                    IconButton(
                        onClick = onMoveDown,
                        enabled = canMoveDown,
                        modifier = Modifier.size(FlippSpacing.MinTouchTarget)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Move item ${index + 1} down",
                            tint = if (canMoveDown) MaterialTheme.colorScheme.onSurface else colors.outlineVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                if (onRemove != null) {
                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier.size(FlippSpacing.MinTouchTarget)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Remove item ${index + 1}",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun InteractivePageThumbnailCard(
    pageIndex: Int,
    bitmap: Bitmap?,
    modifier: Modifier = Modifier,
    isMarkedForDeletion: Boolean = false,
    onDeleteToggle: (() -> Unit)? = null
) {
    val colors = FlippTheme.colors
    val backgroundColor = if (isMarkedForDeletion) MaterialTheme.colorScheme.errorContainer else colors.surfaceContainerLowest
    val onBg = resolveOnSurfaceColor(backgroundColor)
    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = backgroundColor,
        cornerRadius = FlippRadius.Default
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp)
                    .background(colors.surfaceContainerLow, RoundedCornerShape(6.dp))
                    .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (bitmap != null && !bitmap.isRecycled) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Thumbnail for page ${pageIndex + 1}",
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = "Page ${pageIndex + 1}",
                        style = FlippTheme.typography.monoSm,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (isMarkedForDeletion) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Red.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "✕ DELETED",
                            style = FlippTheme.typography.labelLg,
                            color = Color.White
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Page ${pageIndex + 1}",
                    style = FlippTheme.typography.monoSm,
                    color = onBg
                )
                if (onDeleteToggle != null) {
                    IconButton(
                        onClick = onDeleteToggle,
                        modifier = Modifier.size(FlippSpacing.MinTouchTarget)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = if (isMarkedForDeletion) "Restore page ${pageIndex + 1}" else "Delete page ${pageIndex + 1}",
                            tint = if (isMarkedForDeletion) colors.onSurfaceVariant else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StepItem(number: String, title: String, desc: String, accentColor: Color) {
    val colors = FlippTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(accentColor, CircleShape)
                .border(FlippBorders.Ui, InkColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
                style = FlippTheme.typography.monoSm,
                color = InkColor
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = FlippTheme.typography.titleMd,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 2.dp)
            )
            Text(
                text = desc,
                style = FlippTheme.typography.bodyMd,
                color = colors.onSurfaceVariant
            )
        }
    }
}
