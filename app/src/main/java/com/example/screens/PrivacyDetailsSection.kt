package com.example.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyPillButton
import com.example.ui.components.CandyShadowSurface
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun CandyPrivacyDetailsSection() {
    val context = LocalContext.current
    val colors = FlippTheme.colors
    val privacyPolicyUrl = stringResource(R.string.flipp_privacy_policy_url)
    var showPrivacyDialog by rememberSaveable { mutableStateOf(false) }
    var privacyPolicyChunks by remember { mutableStateOf<List<String>?>(null) }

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

        PrivacyDetailCard(
            title = "Zero Network Traffic",
            body = "Flipp declares zero network permissions in its manifest. It cannot communicate with any server.",
            accent = colors.candyYellow
        )
        PrivacyDetailCard(
            title = "Optional Camera Permission (Scanner Only)",
            body = "Camera access is requested only when you tap to enable it inside PDF Scanner. You can also import images or PDFs via Android's document picker without granting camera access.",
            accent = colors.candyCyan
        )
        PrivacyDetailCard(
            title = "Temporary Private Cache",
            body = "Working outputs stay in Flipp's private cache while you review them and are cleaned up on save, discard, or next launch.",
            accent = colors.candyBlue
        )
        PrivacyDetailCard(
            title = "Client-Side AES-256 Encryption",
            body = "Password protection and unlocking execute locally on your processor. Your passwords never leave your device.",
            accent = colors.candyPink
        )
        PrivacyDetailCard(
            title = "No Analytics or Telemetry",
            body = "No ads, no analytics SDKs, and no accounts. Flipp is free software licensed under GNU AGPL-3.0 so you can verify every line of code.",
            accent = colors.candyMint
        )

        CandyShadowSurface(
            modifier = Modifier.fillMaxWidth(),
            containerColor = colors.surfaceContainerLowest,
            borderColor = MaterialTheme.colorScheme.outline,
            shadowColor = colors.shadow,
            shadowOffset = FlippShadow.Sm,
            shape = RoundedCornerShape(FlippRadius.Xl)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FlippSpacing.GutterLg),
                verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
            ) {
                Text(
                    text = "Privacy Policy",
                    style = FlippTheme.typography.titleMd,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Read the complete privacy policy offline in-app or open the hosted HTTPS link in your browser.",
                    style = FlippTheme.typography.bodyMd,
                    color = colors.onSurfaceVariant
                )
                Text(
                    text = privacyPolicyUrl,
                    style = FlippTheme.typography.monoSm,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                CandyPillButton(
                    text = "Read Full Privacy Policy",
                    leadingIcon = CandyIcons.Description,
                    onClick = { showPrivacyDialog = true },
                    containerColor = colors.candyLavender,
                    contentColor = InkColor,
                    shadowOffset = FlippShadow.Sm,
                    visualHeight = 44.dp,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "settings_read_privacy_policy_button"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                ) {
                    CandyPillButton(
                        text = "Privacy Policy URL",
                        leadingIcon = CandyIcons.ShieldCheck,
                        onClick = { openExternalRepositoryUrl(context, privacyPolicyUrl) },
                        containerColor = colors.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shadowOffset = FlippShadow.Sm,
                        visualHeight = 44.dp,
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
                        visualHeight = 44.dp,
                        testTag = "settings_copy_privacy_url_button"
                    )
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
private fun PrivacyDetailCard(
    title: String,
    body: String,
    accent: Color
) {
    val colors = FlippTheme.colors
    CandyShadowSurface(
        modifier = Modifier.fillMaxWidth(),
        containerColor = colors.surfaceContainerLowest,
        borderColor = MaterialTheme.colorScheme.outline,
        shadowColor = colors.shadow,
        shadowOffset = FlippShadow.Sm,
        shape = RoundedCornerShape(FlippRadius.Xl)
    ) {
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
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(resolvedAccent)
                    .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = colors.onCandyColor(resolvedAccent),
                    modifier = Modifier.size(18.dp)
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
}
