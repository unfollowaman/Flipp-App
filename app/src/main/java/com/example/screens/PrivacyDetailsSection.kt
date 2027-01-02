package com.example.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyPillButton
import com.example.ui.components.CandyShadowSurface
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippMotion
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import com.example.ui.theme.rememberPrefersReducedMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class PrivacySafeguardItem(
    val title: String,
    val body: String,
    val accentProvider: @Composable () -> Color
)

@Composable
fun CandyPrivacyDetailsSection() {
    val context = LocalContext.current
    val colors = FlippTheme.colors
    val privacyPolicyUrl = stringResource(R.string.flipp_privacy_policy_url)
    var safeguardsExpanded by rememberSaveable { mutableStateOf(false) }
    var showPrivacyDialog by rememberSaveable { mutableStateOf(false) }
    var privacyPolicyChunks by remember { mutableStateOf<List<String>?>(null) }

    val safeguards = remember {
        listOf(
            PrivacySafeguardItem(
                title = "Zero Network Traffic",
                body = "Flipp declares zero network permissions in its manifest. It cannot communicate with any server.",
                accentProvider = { FlippTheme.colors.candyYellow }
            ),
            PrivacySafeguardItem(
                title = "Optional Camera Permission (Scanner Only)",
                body = "Camera access is requested only when you tap to enable it inside PDF Scanner. You can also import images or PDFs via Android's document picker without granting camera access.",
                accentProvider = { FlippTheme.colors.candyCyan }
            ),
            PrivacySafeguardItem(
                title = "Temporary Private Cache",
                body = "Working outputs stay in Flipp's private cache while you review them and are cleaned up on save, discard, or next launch.",
                accentProvider = { FlippTheme.colors.candyBlue }
            ),
            PrivacySafeguardItem(
                title = "Client-Side AES-256 Encryption",
                body = "Password protection and unlocking execute locally on your processor. Your passwords never leave your device.",
                accentProvider = { FlippTheme.colors.candyPink }
            ),
            PrivacySafeguardItem(
                title = "No Analytics or Telemetry",
                body = "No ads, no analytics SDKs, and no accounts. Flipp is free software licensed under GNU AGPL-3.0 so you can verify every line of code.",
                accentProvider = { FlippTheme.colors.candyMint }
            )
        )
    }

    LaunchedEffect(Unit) {
        if (privacyPolicyChunks == null) {
            privacyPolicyChunks = withContext(Dispatchers.IO) {
                loadRawTextChunks(context, R.raw.privacy_policy)
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)) {
        CandyShadowSurface(
            modifier = Modifier.fillMaxWidth(),
            containerColor = colors.candyLavender,
            borderColor = MaterialTheme.colorScheme.outline,
            shadowColor = colors.shadow,
            shadowOffset = FlippShadow.Md,
            shape = RoundedCornerShape(FlippRadius.Xl)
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
                    CandyYellowShieldIcon(modifier = Modifier.size(28.dp))
                    Text(
                        text = "ON-DEVICE FILE PROCESSING",
                        style = FlippTheme.typography.monoSm,
                        color = InkColor
                    )
                }
                Text(
                    text = "Files Are Processed On Your Device.",
                    style = FlippTheme.typography.headlineMd,
                    color = InkColor,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = "Flipp processes selected files locally and does not upload them. Temporary results stay in Flipp's private cache until you save or discard them.",
                    style = FlippTheme.typography.bodyMd,
                    color = InkColor
                )
            }
        }

        PrivacySafeguardsFoldableSection(
            items = safeguards,
            expanded = safeguardsExpanded,
            onToggle = { safeguardsExpanded = !safeguardsExpanded }
        )

        CandyShadowSurface(
            modifier = Modifier.fillMaxWidth(),
            containerColor = colors.surfaceContainerLowest,
            borderColor = MaterialTheme.colorScheme.outline,
            shadowColor = colors.shadow,
            shadowOffset = FlippShadow.Md,
            shape = RoundedCornerShape(FlippRadius.Xl)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FlippSpacing.GutterLg),
                verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXs)) {
                    Text(
                        text = "Privacy Policy",
                        style = FlippTheme.typography.titleLg,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Read the complete privacy policy offline in-app or open the hosted HTTPS link in your browser.",
                        style = FlippTheme.typography.bodyMd,
                        color = colors.onSurfaceVariant
                    )
                }

                SettingsUrlChip(url = privacyPolicyUrl)

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                ) {
                    CandyPillButton(
                        text = "Read Full Privacy Policy",
                        leadingIcon = CandyIcons.Description,
                        onClick = { showPrivacyDialog = true },
                        containerColor = colors.candyLavender,
                        contentColor = InkColor,
                        shadowOffset = FlippShadow.Sm,
                        visualHeight = 46.dp,
                        fillWidth = true,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "settings_read_privacy_policy_button"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                    ) {
                        CandyPillButton(
                            text = "Open Link",
                            leadingIcon = CandyIcons.OpenInNew,
                            onClick = {
                                openExternalRepositoryUrl(
                                    context = context,
                                    url = privacyPolicyUrl,
                                    clipboardLabel = "Flipp Privacy Policy URL",
                                    fallbackToast = "No browser found. Privacy Policy URL copied."
                                )
                            },
                            containerColor = colors.surfaceContainerLow,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            shadowOffset = FlippShadow.Sm,
                            visualHeight = 42.dp,
                            fillWidth = true,
                            modifier = Modifier.weight(1f),
                            testTag = "settings_privacy_policy_url_button"
                        )
                        CandyPillButton(
                            text = "Copy URL",
                            leadingIcon = CandyIcons.ContentCopy,
                            onClick = {
                                copyPlainText(
                                    context = context,
                                    label = "Flipp Privacy Policy URL",
                                    text = privacyPolicyUrl,
                                    toastMessage = "Privacy Policy URL copied"
                                )
                            },
                            containerColor = colors.candyBlue,
                            contentColor = InkColor,
                            shadowOffset = FlippShadow.Sm,
                            visualHeight = 42.dp,
                            fillWidth = true,
                            modifier = Modifier.weight(1f),
                            testTag = "settings_copy_privacy_url_button"
                        )
                    }
                }
            }
        }
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            containerColor = colors.surfaceContainerLowest,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag("privacy_policy_dialog"),
            title = {
                Text(
                    text = "Flipp Privacy Policy",
                    style = FlippTheme.typography.headlineMd,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                val chunks = privacyPolicyChunks
                if (chunks == null) {
                    Text(
                        text = "Loading privacy policy...",
                        style = FlippTheme.typography.bodyMd,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp)
                            .testTag("privacy_policy_dialog_list"),
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                    ) {
                        itemsIndexed(
                            items = chunks,
                            key = { index, _ -> index }
                        ) { _, block ->
                            Text(
                                text = block,
                                style = FlippTheme.typography.bodyMd,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                CandyPillButton(
                    text = "Close",
                    onClick = { showPrivacyDialog = false },
                    containerColor = colors.candyYellow,
                    contentColor = InkColor,
                    shadowOffset = FlippShadow.Sm,
                    visualHeight = 40.dp,
                    testTag = "privacy_policy_dialog_close_button"
                )
            },
            dismissButton = {
                CandyPillButton(
                    text = "Copy Policy",
                    leadingIcon = CandyIcons.ContentCopy,
                    onClick = {
                        val content = privacyPolicyChunks?.joinToString("\n\n").orEmpty()
                        if (content.isNotBlank()) {
                            copyPlainText(
                                context = context,
                                label = "Flipp Privacy Policy",
                                text = content,
                                toastMessage = "Privacy Policy copied"
                            )
                        }
                    },
                    containerColor = colors.candyBlue,
                    contentColor = InkColor,
                    shadowOffset = FlippShadow.Sm,
                    visualHeight = 40.dp,
                    testTag = "privacy_policy_dialog_copy_button"
                )
            }
        )
    }
}

@Composable
private fun PrivacySafeguardsFoldableSection(
    items: List<PrivacySafeguardItem>,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val colors = FlippTheme.colors
    val reducedMotion = rememberPrefersReducedMotion()
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            tween(durationMillis = FlippMotion.SheetEnterDurationMs, easing = FlippMotion.PressSnapEasing)
        },
        label = "privacySafeguardsChevron"
    )
    val sectionShape = RoundedCornerShape(FlippRadius.Xl)

    CandyShadowSurface(
        modifier = Modifier.fillMaxWidth(),
        containerColor = colors.surfaceContainerLowest,
        borderColor = MaterialTheme.colorScheme.outline,
        shadowColor = colors.shadow,
        shadowOffset = FlippShadow.Md,
        shape = sectionShape
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clip(sectionShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = true, color = MaterialTheme.colorScheme.onSurface),
                        role = Role.Button,
                        onClickLabel = if (expanded) {
                            "Collapse privacy safeguards"
                        } else {
                            "Expand privacy safeguards"
                        },
                        onClick = onToggle
                    )
                    .semantics {
                        stateDescription = if (expanded) "Expanded" else "Collapsed"
                    }
                    .padding(horizontal = FlippSpacing.GutterLg, vertical = FlippSpacing.GutterMd)
                    .testTag("settings_privacy_safeguards_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.candyMint)
                        .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = CandyIcons.ShieldCheck,
                        contentDescription = null,
                        tint = colors.onCandyMint,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXs)
                    ) {
                        Text(
                            text = "Privacy Safeguards",
                            style = FlippTheme.typography.titleMd,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.candyYellow)
                                .border(FlippBorders.Hairline, MaterialTheme.colorScheme.outline, CircleShape)
                                .padding(horizontal = 7.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "${items.size}",
                                style = FlippTheme.typography.labelSm.copy(fontWeight = FontWeight.ExtraBold),
                                color = colors.onCandyYellow
                            )
                        }
                    }
                    Text(
                        text = if (expanded) {
                            "Tap to fold offline privacy details"
                        } else {
                            "Tap to read zero-network, encryption, and cache guarantees"
                        },
                        style = FlippTheme.typography.bodyMd,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .size(24.dp)
                        .graphicsLayer { rotationZ = chevronRotation }
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = if (reducedMotion) {
                    EnterTransition.None
                } else {
                    expandVertically(
                        animationSpec = tween(
                            durationMillis = FlippMotion.SheetEnterDurationMs,
                            easing = FlippMotion.PressSnapEasing
                        )
                    ) + fadeIn(animationSpec = tween(durationMillis = 180))
                },
                exit = if (reducedMotion) {
                    ExitTransition.None
                } else {
                    shrinkVertically(
                        animationSpec = tween(
                            durationMillis = FlippMotion.SheetExitDurationMs,
                            easing = FlippMotion.SheetExitEasing
                        )
                    ) + fadeOut(animationSpec = tween(durationMillis = 120))
                }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_privacy_safeguards_content")
                ) {
                    items.forEach { item ->
                        HorizontalDivider(
                            thickness = 1.5.dp,
                            color = colors.surfaceContainerHigh
                        )
                        PrivacyDetailRow(
                            title = item.title,
                            body = item.body,
                            accent = item.accentProvider()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PrivacyDetailRow(
    title: String,
    body: String,
    accent: Color
) {
    val colors = FlippTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(FlippSpacing.GutterLg),
        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd),
        verticalAlignment = Alignment.Top
    ) {
        val resolvedAccent = colors.resolveCandyColor(accent)
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(resolvedAccent)
                .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = colors.onCandyColor(resolvedAccent),
                modifier = Modifier.size(16.dp)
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

@Composable
internal fun SettingsUrlChip(url: String) {
    val colors = FlippTheme.colors
    val chipShape = RoundedCornerShape(FlippRadius.Xs)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(chipShape)
            .background(colors.surfaceContainerLow)
            .border(FlippBorders.Hairline, colors.surfaceContainerHigh, chipShape)
            .padding(horizontal = FlippSpacing.GutterMd, vertical = FlippSpacing.GutterSm)
    ) {
        Text(
            text = url,
            style = FlippTheme.typography.monoSm,
            color = colors.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
