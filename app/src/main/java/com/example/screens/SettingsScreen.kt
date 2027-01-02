package com.example.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.FileUtils
import com.example.PdfBitmapCache
import com.example.R
import com.example.ScratchFileManager
import com.example.ui.components.CandyComicSpark
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyPillButton
import com.example.ui.components.CandyShadowSurface
import com.example.ui.components.elasticVerticalScroll
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files

/**
 * Stitch Settings & Privacy Preferences Screen (`f._settings_privacy_preferences` — File 06).
 * Preserves Light-only Candy Brutalism (D1 Option A) and per-save SAF output (D3 Option A).
 */
@Composable
fun SettingsScreen(
    onOpenLicenses: () -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val context = LocalContext.current
    val colors = FlippTheme.colors
    val scope = rememberCoroutineScope()
    val licenseName = stringResource(R.string.flipp_license_name)
    val repoUrl = stringResource(R.string.flipp_source_repository_url)
    val creatorHandle = stringResource(R.string.creator_handle)
    val githubProfileUrl = stringResource(R.string.creator_github_url)
    val xProfileUrl = stringResource(R.string.creator_x_url)
    var scratchBytes by remember { mutableLongStateOf(0L) }
    var showConfirmClearCache by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val bytes = withContext(Dispatchers.IO) {
            calculateScratchBytes(context.cacheDir)
        }
        scratchBytes = bytes
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .padding(contentPadding),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = FlippSpacing.ContentMaxWidth)
                .elasticVerticalScroll(rememberScrollState())
                .padding(
                    start = FlippSpacing.PageMargin,
                    end = FlippSpacing.PageMargin,
                    top = FlippSpacing.GutterSm,
                    bottom = 28.dp
                ),
            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterLg)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXs)
            ) {
                Text(
                    text = "Settings & Privacy",
                    style = FlippTheme.typography.headlineLg,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() }
                )
                CandyComicSpark()
            }

            // Storage & SAF Output Card (Honest per D3 Option A)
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Output Save Behavior",
                                style = FlippTheme.typography.titleMd,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Choose destination via Android file picker (SAF) on every save.",
                                style = FlippTheme.typography.bodyMd,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider(thickness = 2.dp, color = colors.surfaceContainerHigh)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Temporary Cache",
                                style = FlippTheme.typography.titleMd,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "In use: ${FileUtils.formatFileSize(scratchBytes)}",
                                style = FlippTheme.typography.monoSm,
                                color = colors.onSurfaceVariant
                            )
                        }
                        CandyPillButton(
                            text = stringResource(R.string.files_clear_cache),
                            onClick = { showConfirmClearCache = true },
                            containerColor = colors.candyCoral,
                            contentColor = colors.onCandyCoral,
                            shadowOffset = FlippShadow.Sm,
                            visualHeight = 42.dp,
                            testTag = "settings_clear_cache_button"
                        )
                    }
                }
            }

            // Privacy Commitment Section
            CandyPrivacyDetailsSection()

            // Open-Source License, Repository Link & Third-Party Notices Card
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Open Source & Licensing",
                                style = FlippTheme.typography.titleLg,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.candyYellow)
                                    .border(FlippBorders.Compact, MaterialTheme.colorScheme.outline, CircleShape)
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                    .testTag("settings_license_badge")
                            ) {
                                Text(
                                    text = licenseName,
                                    style = FlippTheme.typography.labelSm.copy(fontWeight = FontWeight.ExtraBold),
                                    color = colors.onCandyYellow,
                                    maxLines = 1
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.flipp_license_summary),
                            style = FlippTheme.typography.bodyMd,
                            color = colors.onSurfaceVariant
                        )
                    }

                    SettingsUrlChip(url = repoUrl)

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                    ) {
                        CandyPillButton(
                            text = "Open-Source Licenses & Notices",
                            leadingIcon = CandyIcons.Description,
                            trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            onClick = onOpenLicenses,
                            containerColor = colors.candyYellow,
                            contentColor = colors.onCandyYellow,
                            shadowOffset = FlippShadow.Sm,
                            visualHeight = 46.dp,
                            fillWidth = true,
                            spreadContent = true,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "settings_open_source_licenses_button"
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                        ) {
                            CandyPillButton(
                                text = "Source Repo",
                                leadingIcon = CandyIcons.OpenInNew,
                                onClick = {
                                    openExternalRepositoryUrl(
                                        context = context,
                                        url = repoUrl,
                                        clipboardLabel = "Flipp Repository URL",
                                        fallbackToast = "No browser found. Repository URL copied."
                                    )
                                },
                                containerColor = colors.surfaceContainerLow,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                shadowOffset = FlippShadow.Sm,
                                visualHeight = 42.dp,
                                fillWidth = true,
                                modifier = Modifier.weight(1f),
                                testTag = "settings_source_repo_button"
                            )
                            CandyPillButton(
                                text = "Copy URL",
                                leadingIcon = CandyIcons.ContentCopy,
                                onClick = {
                                    copyPlainText(context, "Flipp Repository URL", repoUrl, "Repository URL copied")
                                },
                                containerColor = colors.candyBlue,
                                contentColor = colors.onCandyBlue,
                                shadowOffset = FlippShadow.Sm,
                                visualHeight = 42.dp,
                                fillWidth = true,
                                modifier = Modifier.weight(1f),
                                testTag = "settings_copy_repo_url_button"
                            )
                        }
                    }
                }
            }

            // Creator Social Links (GitHub & X @unfollowaman)
            CandyShadowSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_creator_links_card"),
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Creator & Links",
                                style = FlippTheme.typography.titleLg,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.candyLavender)
                                    .border(FlippBorders.Compact, MaterialTheme.colorScheme.outline, CircleShape)
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                    .testTag("settings_creator_handle_badge")
                            ) {
                                Text(
                                    text = creatorHandle,
                                    style = FlippTheme.typography.labelSm.copy(fontWeight = FontWeight.ExtraBold),
                                    color = colors.onCandyLavender,
                                    maxLines = 1
                                )
                            }
                        }
                        Text(
                            text = "Follow updates, report feedback, or check out other projects.",
                            style = FlippTheme.typography.bodyMd,
                            color = colors.onSurfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                    ) {
                        CandyPillButton(
                            text = "GitHub",
                            leadingIcon = CandyIcons.GitHub,
                            onClick = {
                                openExternalRepositoryUrl(
                                    context = context,
                                    url = githubProfileUrl,
                                    clipboardLabel = "GitHub Profile URL",
                                    fallbackToast = "No browser found. GitHub URL copied."
                                )
                            },
                            containerColor = colors.candyYellow,
                            contentColor = colors.onCandyYellow,
                            shadowOffset = FlippShadow.Sm,
                            visualHeight = 44.dp,
                            fillWidth = true,
                            modifier = Modifier.weight(1f),
                            testTag = "settings_creator_github_button"
                        )
                        CandyPillButton(
                            text = "X Profile",
                            leadingIcon = CandyIcons.XLogo,
                            onClick = {
                                openExternalRepositoryUrl(
                                    context = context,
                                    url = xProfileUrl,
                                    clipboardLabel = "X Profile URL",
                                    fallbackToast = "No browser found. X profile URL copied."
                                )
                            },
                            containerColor = colors.candyBlue,
                            contentColor = colors.onCandyBlue,
                            shadowOffset = FlippShadow.Sm,
                            visualHeight = 44.dp,
                            fillWidth = true,
                            modifier = Modifier.weight(1f),
                            testTag = "settings_creator_x_button"
                        )
                    }
                }
            }

            // App Metadata Footer
            CandyShadowSurface(
                modifier = Modifier.fillMaxWidth(),
                containerColor = colors.surfaceContainerLow,
                borderColor = MaterialTheme.colorScheme.outline,
                shadowColor = colors.shadow,
                shadowOffset = FlippShadow.Sm,
                shape = RoundedCornerShape(FlippRadius.Xl)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = FlippSpacing.GutterLg, vertical = FlippSpacing.GutterMd),
                    verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXs)
                ) {
                    Text(
                        text = "Flipp Android • v${BuildConfig.VERSION_NAME} • $licenseName",
                        style = FlippTheme.typography.monoSm,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "0 NETWORK PERMISSIONS",
                        style = FlippTheme.typography.monoSm.copy(fontWeight = FontWeight.Bold),
                        color = colors.success
                    )
                }
            }
        }

        if (showConfirmClearCache) {
            AlertDialog(
                onDismissRequest = { showConfirmClearCache = false },
                modifier = Modifier.testTag("settings_confirm_clear_cache_dialog"),
                containerColor = colors.surfaceContainerLowest,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                textContentColor = colors.onSurfaceVariant,
                title = {
                    Text(
                        text = stringResource(R.string.clear_cache_title),
                        style = FlippTheme.typography.titleLg
                    )
                },
                text = {
                    Text(
                        text = stringResource(R.string.clear_cache_message),
                        style = FlippTheme.typography.bodyMd
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showConfirmClearCache = false
                            scope.launch {
                                val bytes = withContext(Dispatchers.IO) {
                                    ScratchFileManager.clearStaleScratchFiles(context.cacheDir)
                                    PdfBitmapCache.clearAll()
                                    calculateScratchBytes(context.cacheDir)
                                }
                                scratchBytes = bytes
                                withContext(Dispatchers.Main) {
                                    Toast.makeText(context, "Temporary cache cleared", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        modifier = Modifier.testTag("settings_confirm_clear_cache_button")
                    ) {
                        Text(
                            text = stringResource(R.string.clear_cache_confirm),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showConfirmClearCache = false },
                        modifier = Modifier.testTag("settings_dismiss_clear_cache_button")
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }
    }
}

internal fun calculateScratchBytes(cacheDir: File): Long {
    if (!cacheDir.exists() || Files.isSymbolicLink(cacheDir.toPath())) return 0L
    var total = 0L
    val pending = ArrayDeque<File>()
    pending.add(cacheDir)
    while (pending.isNotEmpty()) {
        val current = pending.removeFirst()
        val children = current.listFiles() ?: continue
        for (child in children) {
            if (Files.isSymbolicLink(child.toPath())) continue
            if (child.isDirectory) {
                pending.add(child)
            } else if (child.isFile) {
                total += child.length()
            }
        }
    }
    return total
}
