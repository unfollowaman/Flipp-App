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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CandyMint
import com.example.ui.theme.CandyYellow
import com.example.ui.theme.CreamColor
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor

@Composable
fun DocumentSummaryHeader(
    filename: String,
    pageCount: Int,
    modifier: Modifier = Modifier,
    fileSizeString: String? = null,
    backgroundColor: Color = CreamColor,
    onRemoveClick: (() -> Unit)? = null
) {
    val colors = FlippTheme.colors
    val resolvedBg = resolveAdaptiveSurface(backgroundColor)
    val onBg = resolveOnSurfaceColor(resolvedBg)
    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = resolvedBg,
        cornerRadius = FlippRadius.Default
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(colors.candyYellow, RoundedCornerShape(FlippRadius.Sm))
                        .border(FlippBorders.Ui, InkColor, RoundedCornerShape(FlippRadius.Sm)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "PDF",
                        style = FlippTheme.typography.labelMd,
                        color = InkColor
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = filename,
                        style = FlippTheme.typography.titleMd,
                        color = onBg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ToolBadge(
                            text = if (pageCount == 1) "1 PAGE" else "$pageCount PAGES",
                            backgroundColor = colors.surfaceContainerLowest
                        )
                        if (!fileSizeString.isNullOrEmpty()) {
                            ToolBadge(
                                text = fileSizeString,
                                backgroundColor = colors.surfaceContainerLowest
                            )
                        }
                    }
                }
            }
            if (onRemoveClick != null) {
                IconButton(
                    onClick = onRemoveClick,
                    modifier = Modifier.size(FlippSpacing.MinTouchTarget)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(colors.surfaceContainerLowest, RoundedCornerShape(FlippRadius.Sm))
                            .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(FlippRadius.Sm)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Remove file",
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
fun DocumentSummaryHeader(
    fileName: String,
    pageCount: Int,
    fileSize: String? = null,
    accentColor: Color = CreamColor,
    modifier: Modifier = Modifier,
    onRemoveClick: (() -> Unit)? = null
) {
    DocumentSummaryHeader(
        filename = fileName,
        pageCount = pageCount,
        modifier = modifier,
        fileSizeString = fileSize,
        backgroundColor = accentColor,
        onRemoveClick = onRemoveClick
    )
}

@Composable
fun PageThumbnailGrid(
    thumbnails: List<Bitmap>,
    modifier: Modifier = Modifier,
    selectedPages: Set<Int>? = null,
    onPageClick: ((Int) -> Unit)? = null,
    onDeletePage: ((Int) -> Unit)? = null,
    pageLabelProvider: ((Int) -> String)? = null
) {
    if (thumbnails.isEmpty()) return

    Column(modifier = modifier.fillMaxWidth()) {
        val rows = (thumbnails.indices step 2).toList()
        for (startIndex in rows) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val index1 = startIndex
                val isSelected1 = selectedPages?.contains(index1) ?: false
                ThumbnailCard(
                    pageIndex = index1,
                    bitmap = thumbnails[index1],
                    label = pageLabelProvider?.invoke(index1) ?: "Page ${index1 + 1}",
                    isSelected = isSelected1,
                    onClick = onPageClick?.let { { it(index1) } },
                    onDelete = onDeletePage?.let { { it(index1) } },
                    modifier = Modifier.weight(1f)
                )

                if (startIndex + 1 < thumbnails.size) {
                    val index2 = startIndex + 1
                    val isSelected2 = selectedPages?.contains(index2) ?: false
                    ThumbnailCard(
                        pageIndex = index2,
                        bitmap = thumbnails[index2],
                        label = pageLabelProvider?.invoke(index2) ?: "Page ${index2 + 1}",
                        isSelected = isSelected2,
                        onClick = onPageClick?.let { { it(index2) } },
                        onDelete = onDeletePage?.let { { it(index2) } },
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun ThumbnailCard(
    pageIndex: Int,
    bitmap: Bitmap,
    label: String,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    onClick: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    val colors = FlippTheme.colors
    val cardBg = if (isSelected) MaterialTheme.colorScheme.primaryContainer else colors.surfaceContainerLowest
    val onCard = resolveOnSurfaceColor(cardBg)
    BrutalistShadowBox(
        modifier = modifier,
        backgroundColor = cardBg,
        cornerRadius = FlippRadius.Default,
        onClick = onClick,
        onClickLabel = "Select $label"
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
                    .background(colors.surfaceContainer, RoundedCornerShape(6.dp))
                    .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (!bitmap.isRecycled) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = label,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (onDelete != null) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(FlippSpacing.MinTouchTarget)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .background(colors.candyCoral, RoundedCornerShape(6.dp))
                                .border(1.5.dp, InkColor, RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete $label",
                                tint = InkColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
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
                    text = label,
                    style = FlippTheme.typography.monoSm,
                    color = onCard
                )
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .background(colors.candyMint, CircleShape)
                            .border(1.5.dp, InkColor, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Selected",
                            tint = InkColor,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ResultsHeroBanner(
    title: String = "✓ Conversion complete!",
    subtitle: String? = "Your files are ready to download.",
    primaryButtonText: String = "Download All as ZIP 📦",
    onPrimaryClick: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryButtonText: String? = "Convert another file ↺",
    onSecondaryClick: (() -> Unit)? = null,
    bannerColor: Color = CandyMint
) {
    val resolvedBg = resolveAdaptiveSurface(bannerColor)
    val onBg = resolveOnSurfaceColor(resolvedBg)
    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = resolvedBg,
        cornerRadius = FlippRadius.Md
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                style = FlippTheme.typography.headlineMd,
                color = onBg,
                textAlign = TextAlign.Center
            )
            if (!subtitle.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = FlippTheme.typography.bodyMd,
                    color = onBg.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            BrutalistButton(
                text = primaryButtonText,
                onClick = onPrimaryClick,
                backgroundColor = CandyYellow,
                modifier = Modifier.fillMaxWidth()
            )
            if (!secondaryButtonText.isNullOrEmpty() && onSecondaryClick != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .heightIn(min = FlippSpacing.MinTouchTarget)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClickLabel = secondaryButtonText,
                            onClick = onSecondaryClick
                        )
                        .padding(vertical = 8.dp, horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = secondaryButtonText,
                        style = FlippTheme.typography.labelLg,
                        color = onBg,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
fun ResultsHeroBanner(
    title: String,
    subtitle: String?,
    primaryCtaText: String,
    onPrimaryCta: () -> Unit,
    onReset: () -> Unit,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    ResultsHeroBanner(
        title = title,
        subtitle = subtitle,
        primaryButtonText = primaryCtaText,
        onPrimaryClick = onPrimaryCta,
        secondaryButtonText = "Convert another file ↺",
        onSecondaryClick = onReset,
        bannerColor = accentColor,
        modifier = modifier
    )
}

@Composable
fun IndividualOutputCard(
    pageIndex: Int,
    bitmap: Bitmap?,
    label: String,
    onSaveClick: () -> Unit,
    modifier: Modifier = Modifier,
    onShareClick: (() -> Unit)? = null,
    buttonText: String = "Download"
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
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp, 70.dp)
                        .background(colors.surfaceContainer, RoundedCornerShape(6.dp))
                        .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (bitmap != null && !bitmap.isRecycled) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = label,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = "IMG",
                            style = FlippTheme.typography.monoSm,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = label,
                        style = FlippTheme.typography.titleMd,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Page ${pageIndex + 1}",
                        style = FlippTheme.typography.monoSm,
                        color = colors.onSurfaceVariant
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (onShareClick != null) {
                    IconButton(
                        onClick = onShareClick,
                        modifier = Modifier.size(FlippSpacing.MinTouchTarget)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .background(colors.surfaceContainerLow, RoundedCornerShape(FlippRadius.Sm))
                                .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(FlippRadius.Sm)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "Share $label",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                BrutalistShadowBox(
                    backgroundColor = colors.candyYellow,
                    cornerRadius = FlippRadius.Sm,
                    onClick = onSaveClick,
                    borderWidth = FlippBorders.Ui
                ) {
                    Text(
                        text = buttonText,
                        style = FlippTheme.typography.labelMd,
                        color = InkColor,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}
