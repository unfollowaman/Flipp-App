package com.example.ui.components

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.AppLogger
import com.example.FileUtils
import com.example.ScratchArtifact
import com.example.ScratchArtifactState
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippMotion
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import com.example.ui.theme.contentColorForCandyOrSurface
import com.example.ui.theme.rememberPrefersReducedMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Stitch selectable option card with circular Candy Lavender corner checkmark badge
 * and proper `Role.RadioButton` accessibility semantics.
 */
@Composable
fun StitchOptionCard(
    title: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    selectedColor: Color = FlippTheme.colors.candyYellow,
    testTag: String? = null
) {
    val colors = FlippTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = rememberPrefersReducedMotion()
    val pressShift by animateDpAsState(
        targetValue = if (isPressed) FlippMotion.PressTranslation.coerceAtMost(FlippShadow.Md) else 0.dp,
        animationSpec = FlippMotion.pressSnapDpSpec(reducedMotion),
        label = "stitchOptionPress"
    )
    val resolvedSelectedColor = colors.resolveCandyColor(selectedColor)
    val bgColor = if (selected) resolvedSelectedColor else colors.surfaceContainerLowest

    Box(
        modifier = modifier
            .padding(top = 6.dp, end = 6.dp)
            .then(if (!testTag.isNullOrEmpty()) Modifier.testTag(testTag) else Modifier)
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick
            )
    ) {
        CandyShadowSurface(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val px = pressShift.toPx()
                    translationX = px
                    translationY = px
                },
            containerColor = bgColor,
            shadowOffset = (FlippShadow.Md - pressShift).coerceAtLeast(0.dp),
            shape = RoundedCornerShape(FlippRadius.Xl),
            pressIndicationSource = interactionSource
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 104.dp)
                    .padding(FlippSpacing.GutterMd),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                val contentInk = if (selected) colors.onCandyColor(resolvedSelectedColor) else MaterialTheme.colorScheme.onSurface
                val subtitleInk = if (selected) contentInk.copy(alpha = 0.78f) else colors.onSurfaceVariant
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentInk,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(modifier = Modifier.height(FlippSpacing.GutterSm))
                Text(
                    text = title,
                    style = FlippTheme.typography.titleMd,
                    color = contentInk,
                    textAlign = TextAlign.Center
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = FlippTheme.typography.labelSm,
                        color = subtitleInk,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 6.dp, y = (-6).dp)
            ) {
                CandyShadowSurface(
                    containerColor = colors.candyLavender,
                    shadowOffset = FlippShadow.Sm,
                    shape = CircleShape
                ) {
                    Box(
                        modifier = Modifier.size(26.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = colors.onCandyLavender,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Full-width `56dp` circular (`CircleShape`) Stitch primary CTA button used on State A & State B footers.
 */
@Composable
fun StitchStickyActionFooter(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    containerColor: Color = FlippTheme.colors.candyCoral,
    contentColor: Color = InkColor,
    shadowColor: Color = FlippTheme.colors.shadow,
    enabled: Boolean = true,
    testTag: String = "primary_tool_action_button"
) {
    CandyShadowSurface(
        modifier = modifier.fillMaxWidth(),
        containerColor = containerColor,
        shadowColor = shadowColor,
        shadowOffset = FlippShadow.Md,
        shape = CircleShape,
        enabled = enabled,
        onClick = onClick,
        onClickLabel = text,
        testTag = testTag
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = FlippSpacing.GutterXl, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(FlippSpacing.GutterSm))
            }
            Text(
                text = text,
                style = FlippTheme.typography.titleLg,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Stitch inline progress card (`24dp` radius, `#FFFFFF` card, `cb-shadow-sm`):
 * - Strictly monotonic target guard (never decreases mid-task).
 * - Short easing interpolation on BOTH bar fill and percentage text counter.
 * - Live active sweep shimmer while working (`0 < p < 1`) so users see continuous motion.
 * - Crisp Candy Mint + checkmark finish at `100%`.
 */
@Composable
fun StitchInlineProgressCard(
    label: String,
    progress: Float,
    modifier: Modifier = Modifier,
    detail: String? = null,
    operationKey: Any? = Unit,
    cancelLabel: String? = null,
    cancelTestTag: String = "tool_cancel_button",
    onCancel: (() -> Unit)? = null
) {
    val colors = FlippTheme.colors
    val reducedMotion = rememberPrefersReducedMotion()
    val clamped = progress.coerceIn(0f, 1f)

    key(operationKey) {
        var monotonicTarget by remember { mutableFloatStateOf(clamped) }
        monotonicTarget = if (monotonicTarget >= 0.995f && clamped <= 0.05f) {
            clamped
        } else {
            maxOf(monotonicTarget, clamped)
        }

        val animatedProgress by animateFloatAsState(
            targetValue = monotonicTarget,
            animationSpec = FlippMotion.progressFloatSpec(reducedMotion),
            label = "stitchProgress"
        )

        val displayPct = kotlin.math.round(animatedProgress * 100f).toInt().coerceIn(0, 100)
        val isComplete = monotonicTarget >= 0.995f && displayPct == 100
        val barFillColor by animateColorAsState(
            targetValue = if (isComplete) colors.candyMint else colors.candyYellow,
            animationSpec = tween(durationMillis = if (reducedMotion) 0 else 180),
            label = "stitchProgressColor"
        )

        val shimmerOffset = if (!reducedMotion && !isComplete && animatedProgress > 0f) {
            val infiniteTransition = rememberInfiniteTransition(label = "progressShimmer")
            infiniteTransition.animateFloat(
                initialValue = -0.35f,
                targetValue = 1.35f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1050, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "shimmerOffset"
            ).value
        } else {
            -1f
        }

        CandyShadowSurface(
            modifier = modifier
                .fillMaxWidth()
                .testTag("tool_progress_card")
                .semantics {
                    contentDescription = "$label $displayPct percent"
                    progressBarRangeInfo = ProgressBarRangeInfo(monotonicTarget, 0f..1f)
                },
            containerColor = colors.surfaceContainerLowest,
            shadowOffset = FlippShadow.Sm,
            shape = RoundedCornerShape(FlippRadius.Xl)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FlippSpacing.GutterLg),
                verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = label,
                        style = FlippTheme.typography.labelLg,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isComplete) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Complete",
                                tint = colors.success,
                                modifier = Modifier
                                    .size(16.dp)
                                    .testTag("tool_progress_complete_icon")
                            )
                        }
                        Text(
                            text = "$displayPct%",
                            style = FlippTheme.typography.monoSm,
                            color = if (isComplete) colors.success else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceContainerLow, CircleShape)
                        .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape)
                ) {
                    val fillFraction = animatedProgress.coerceAtLeast(0.03f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fillFraction)
                            .fillMaxHeight()
                            .background(barFillColor, CircleShape)
                    ) {
                        if (shimmerOffset >= -0.35f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.horizontalGradient(
                                            colorStops = arrayOf(
                                                (shimmerOffset - 0.25f).coerceIn(0f, 1f) to Color.Transparent,
                                                shimmerOffset.coerceIn(0f, 1f) to Color.White.copy(alpha = 0.42f),
                                                (shimmerOffset + 0.25f).coerceIn(0f, 1f) to Color.Transparent
                                            )
                                        ),
                                        CircleShape
                                    )
                            )
                        }
                    }
                }
                if (!detail.isNullOrBlank()) {
                    Text(
                        text = detail,
                        style = FlippTheme.typography.bodyMd,
                        color = colors.onSurfaceVariant
                    )
                }
                if (onCancel != null && !isComplete) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        CandyPillButton(
                            text = cancelLabel ?: "Cancel",
                            leadingIcon = Icons.Rounded.Close,
                            onClick = onCancel,
                            containerColor = colors.surfaceContainerLow,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            shadowOffset = FlippShadow.Sm,
                            visualHeight = 40.dp,
                            testTag = cancelTestTag
                        )
                    }
                }
            }
        }
    }
}

/**
 * Stitch Candy Mint (`#6BE689`) completion card with SAF Save CTA (supports repeated saves!),
 * optional Share CTA via FileProvider, and Reset/Process Another button.
 */
@Composable
fun StitchCompletionCard(
    title: String,
    metadata: String,
    onSaveClick: () -> Unit,
    onResetClick: () -> Unit,
    modifier: Modifier = Modifier,
    saveLabel: String = "Save File",
    resetLabel: String = "Process Another",
    onShareClick: (() -> Unit)? = null,
    savedNotice: String? = null
) {
    val colors = FlippTheme.colors

    CandyShadowSurface(
        modifier = modifier.fillMaxWidth(),
        containerColor = colors.candyMint,
        shadowOffset = FlippShadow.Md,
        shape = RoundedCornerShape(FlippRadius.Xl),
        testTag = "tool_completion_card"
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
                        .size(44.dp)
                        .background(colors.candyYellow, CircleShape)
                        .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Complete",
                        tint = colors.onCandyYellow,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = title,
                        style = FlippTheme.typography.titleLg,
                        color = colors.onCandyMint
                    )
                    Text(
                        text = metadata,
                        style = FlippTheme.typography.monoSm,
                        color = colors.onCandyMint.copy(alpha = 0.85f)
                    )
                }
            }

            if (!savedNotice.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surfaceContainerLowest, RoundedCornerShape(14.dp))
                        .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = savedNotice,
                        style = FlippTheme.typography.labelMd,
                        color = colors.success
                    )
                }
            }

            StitchStickyActionFooter(
                text = saveLabel,
                icon = CandyIcons.Download,
                onClick = onSaveClick,
                containerColor = colors.candyYellow,
                contentColor = InkColor,
                testTag = "completion_save_button"
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
            ) {
                if (onShareClick != null) {
                    CandyPillButton(
                        text = "Share",
                        leadingIcon = Icons.Rounded.Share,
                        onClick = onShareClick,
                        containerColor = colors.surfaceContainerLowest,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(0.8f),
                        testTag = "completion_share_button"
                    )
                }
                CandyPillButton(
                    text = resetLabel,
                    leadingIcon = Icons.Rounded.Refresh,
                    onClick = onResetClick,
                    containerColor = colors.surfaceContainerLowest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1.2f),
                    testTag = "completion_reset_button"
                )
            }
        }
    }
}

/**
 * Stitch Error Card (`#FFDAD6` container, `#93000A` high-contrast text, retry pill).
 */
@Composable
fun StitchErrorCard(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    retryLabel: String = "Try Again"
) {
    val colors = FlippTheme.colors
    CandyShadowSurface(
        modifier = modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.errorContainer,
        shadowOffset = FlippShadow.Md,
        shape = RoundedCornerShape(FlippRadius.Xl),
        testTag = "tool_error_card"
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(FlippSpacing.GutterLg),
            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
        ) {
            Text(
                text = "Something went wrong",
                style = FlippTheme.typography.titleLg,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Text(
                text = message,
                style = FlippTheme.typography.bodyLg,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            CandyPillButton(
                text = retryLabel,
                leadingIcon = Icons.Rounded.Refresh,
                onClick = onRetry,
                containerColor = colors.surfaceContainerLowest,
                contentColor = MaterialTheme.colorScheme.onSurface,
                testTag = "tool_error_retry_button"
            )
        }
    }
}

/**
 * Compact honest info notice card (e.g., Android SAF save notice, lossless compression note,
 * embedded-text extraction note).
 */
@Composable
fun StitchInfoCallout(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = CandyIcons.ShieldCheck,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer
) {
    val contentInk = contentColorForCandyOrSurface(containerColor)
    CandyShadowSurface(
        modifier = modifier.fillMaxWidth(),
        containerColor = containerColor,
        shadowOffset = FlippShadow.Sm,
        shape = RoundedCornerShape(FlippRadius.Default)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentInk,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = text,
                style = FlippTheme.typography.bodyMd,
                color = contentInk,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * Consistent Candy Brutalism section container (`24dp` radius, `2dp` `#111111` border, `cb-shadow-md`).
 */
@Composable
fun StitchConfigCard(
    modifier: Modifier = Modifier,
    containerColor: Color = FlippTheme.colors.surfaceContainerLowest,
    shadowColor: Color = FlippTheme.colors.shadow,
    content: @Composable BoxScope.() -> Unit
) {
    CandyShadowSurface(
        modifier = modifier.fillMaxWidth(),
        containerColor = containerColor,
        shadowColor = shadowColor,
        shadowOffset = FlippShadow.Md,
        shape = RoundedCornerShape(FlippRadius.Xl),
        content = content
    )
}

/**
 * Shares a live [ScratchArtifact] through Android's [FileProvider] without persisting user files
 * outside app cache or logging paths.
 */
fun shareScratchArtifact(
    context: Context,
    artifact: ScratchArtifact?,
    mimeType: String,
    chooserTitle: String = "Share file"
) {
    if (artifact == null || artifact.isClosed || !artifact.file.isFile || artifact.file.length() <= 0L) {
        Toast.makeText(context, "Processed file is no longer available. Please process again.", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            artifact.file
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, contentUri)
            clipData = ClipData.newUri(context.contentResolver, artifact.file.name, contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(chooser)
    } catch (e: Exception) {
        AppLogger.e("ToolChrome", "Unable to share processed artifact", e)
        Toast.makeText(context, "Unable to open share sheet.", Toast.LENGTH_SHORT).show()
    }
}

/**
 * Copies a live [ScratchArtifact] to a user-selected SAF destination on [Dispatchers.IO].
 * Preserves the scratch artifact so the user can save again or share from Stage 4 Completed.
 */
fun saveScratchArtifactToUri(
    context: Context,
    scope: CoroutineScope,
    artifactState: ScratchArtifactState,
    destinationUri: Uri?,
    successToast: String = "Saved successfully!",
    failureToastPrefix: String = "Failed to save",
    onSuccess: () -> Unit = {},
    onSavedUri: ((Uri) -> Unit)? = null,
    onMissingArtifact: () -> Unit = {},
    onFailure: (String) -> Unit = {}
) {
    if (destinationUri == null) return
    val artifact = artifactState.value
    if (!artifactState.isAvailable || artifact == null) {
        Toast.makeText(context, "Temporary result expired. Please process the file again.", Toast.LENGTH_SHORT).show()
        onMissingArtifact()
        return
    }
    scope.launch {
        try {
            withContext(Dispatchers.IO) {
                artifact.copyTo(context, destinationUri)
                FileUtils.tryTakePersistableReadWritePermission(context, destinationUri)
            }
            Toast.makeText(context, successToast, Toast.LENGTH_SHORT).show()
            onSavedUri?.invoke(destinationUri)
            onSuccess()
        } catch (e: Exception) {
            AppLogger.e("ToolChrome", "Unable to export scratch artifact", e)
            val detail = "Check available storage or write permissions and retry."
            Toast.makeText(context, "$failureToastPrefix. $detail", Toast.LENGTH_SHORT).show()
            onFailure(detail)
        }
    }
}

fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024f)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024f * 1024f))
    }
}
