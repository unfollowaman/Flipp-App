package com.example.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.net.toUri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.AppLogger
import com.example.R
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyLoadingSpinner
import com.example.ui.components.CandyPillButton
import com.example.ui.components.CandyShadowSurface
import com.example.ui.components.clipVerticalViewport
import com.example.ui.components.elasticOverscroll
import com.example.ui.components.StitchToolScaffold
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class OpenSourceTab(
    val label: String,
    val testTag: String
) {
    OVERVIEW("Overview", "licenses_tab_overview"),
    AGPL("AGPL-3.0", "licenses_tab_agpl"),
    NOTICES("Notices", "licenses_tab_notices")
}

private data class LibraryAttributionSummary(
    val name: String,
    val coordinates: String,
    val license: String,
    val details: String,
    val accentColor: Color
)

/**
 * 100% offline Open-Source Licenses & Acknowledgements screen styled in Candy Brutalism.
 * Reads full GNU AGPL-3.0 and Third-Party Notices texts from bundled `res/raw` resources.
 */
@Composable
fun OpenSourceLicensesScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val colors = FlippTheme.colors
    val repoUrl = stringResource(R.string.flipp_source_repository_url)
    val licenseName = stringResource(R.string.flipp_license_name)

    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    val selectedTab = OpenSourceTab.entries.getOrElse(selectedTabIndex) { OpenSourceTab.OVERVIEW }

    var agplChunks by remember { mutableStateOf<List<String>?>(null) }
    var noticesChunks by remember { mutableStateOf<List<String>?>(null) }

    LaunchedEffect(selectedTabIndex) {
        if (selectedTab == OpenSourceTab.AGPL && agplChunks == null) {
            agplChunks = withContext(Dispatchers.IO) {
                loadRawTextChunks(context, R.raw.agpl_3_0)
            }
        } else if (selectedTab == OpenSourceTab.NOTICES && noticesChunks == null) {
            noticesChunks = withContext(Dispatchers.IO) {
                loadRawTextChunks(context, R.raw.third_party_notices)
            }
        }
    }

    val attributions = remember(colors) {
        listOf(
            LibraryAttributionSummary(
                name = "iTextG PDF Library",
                coordinates = "com.itextpdf:itextg:5.5.10",
                license = "GNU AGPL-3.0 (+ §7(a)/(b))",
                details = "Core PDF creation, manipulation, encryption, and stamping engine. Includes embedded NOTICE.txt attributions for Adobe XMP (BSD-3-Clause), Sun/JAI codecs (BSD-3-Clause), LIBTIFF, Unicode Data Files, and Deutsche Bahn (MIT-style).",
                accentColor = colors.candyYellow
            ),
            LibraryAttributionSummary(
                name = "SpongyCastle Crypto Providers",
                coordinates = "com.madgag:scprov-jdk15on, scpkix-jdk15on, sc-light-jdk15on:1.47.0.2",
                license = "MIT / Bouncy Castle License",
                details = "On-device JCE/PKIX cryptographic providers used for AES-256 PDF protection and unlocking.",
                accentColor = colors.candyPink
            ),
            LibraryAttributionSummary(
                name = "PdfBox-Android & Bouncy Castle (Pilot)",
                coordinates = "com.tom-roush:pdfbox-android:2.0.27.0, org.bouncycastle:bcprov/bcpkix/bcutil-jdk15to18:1.87",
                license = "Apache License 2.0 / MIT (Bouncy Castle)",
                details = "Included behind a disabled-by-default Phase 4B.1 pilot flag for metadata inspection and text extraction. Separate org.bouncycastle.* namespace from SpongyCastle.",
                accentColor = colors.candyMint
            ),
            LibraryAttributionSummary(
                name = "AndroidX, Compose, Material 3 & CameraX",
                coordinates = "Compose BOM 2024.09.00, CameraX 1.4.2, ExifInterface 1.3.7, Graphics-Path 1.0.1",
                license = "Apache License 2.0",
                details = "Jetpack Compose UI, Activity/Lifecycle integration, CameraX viewfinder/analysis, EXIF orientation support, and native JNI libs (libimage_processing_util_jni.so, libsurface_util_jni.so, libandroidx.graphics.path.so).",
                accentColor = colors.candyBlue
            ),
            LibraryAttributionSummary(
                name = "Kotlin Stdlib & Kotlinx Coroutines",
                coordinates = "org.jetbrains.kotlin:kotlin-stdlib:2.4.21, kotlinx-coroutines:1.10.2",
                license = "Apache License 2.0",
                details = "Kotlin runtime and structured concurrency for non-blocking off-main-thread file processing.",
                accentColor = colors.candyMint
            ),
            LibraryAttributionSummary(
                name = "Bricolage Grotesque & Red Hat Mono",
                coordinates = "app/src/main/res/font/*.ttf (7 static weights)",
                license = "SIL Open Font License 1.1",
                details = "Bricolage Grotesque (Copyright 2022 The Bricolage Grotesque Project Authors) and Red Hat Mono (Copyright 2024 The Red Hat Project Authors), bundled locally for zero-network typography.",
                accentColor = colors.candyLavender
            )
        )
    }

    StitchToolScaffold(
        title = "Open-Source Licenses",
        onBack = onBack,
        scrollable = false
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = FlippSpacing.ContentMaxWidth)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
        ) {
            // Accessible Candy Brutalism Tab Switcher
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
            ) {
                OpenSourceTab.entries.forEachIndexed { index, tab ->
                    val isSelected = selectedTabIndex == index
                    CandyShadowSurface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = FlippSpacing.MinTouchTarget)
                            .testTag(tab.testTag)
                            .selectable(
                                selected = isSelected,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                                onClick = { selectedTabIndex = index }
                            ),
                        containerColor = if (isSelected) colors.candyYellow else colors.surfaceContainerLowest,
                        borderColor = InkColor,
                        shadowColor = colors.shadow,
                        shadowOffset = if (isSelected) FlippShadow.Sm else FlippShadow.None,
                        shape = CircleShape
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = FlippSpacing.MinTouchTarget)
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tab.label,
                                style = FlippTheme.typography.labelMd.copy(fontWeight = FontWeight.ExtraBold),
                                color = InkColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            when (selectedTab) {
                OpenSourceTab.OVERVIEW -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clipVerticalViewport()
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .elasticOverscroll(Orientation.Vertical)
                                .testTag("licenses_overview_list"),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                        ) {
                        item {
                            CandyShadowSurface(
                                modifier = Modifier.fillMaxWidth(),
                                containerColor = colors.candyYellow,
                                borderColor = InkColor,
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
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(colors.surfaceContainerLowest)
                                                .border(FlippBorders.Ui, InkColor, CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = CandyIcons.ShieldCheck,
                                                contentDescription = null,
                                                tint = InkColor,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Text(
                                            text = licenseName.uppercase(),
                                            style = FlippTheme.typography.monoSm,
                                            color = InkColor
                                        )
                                    }
                                    Text(
                                        text = "Free Software Under GNU AGPL-3.0",
                                        style = FlippTheme.typography.headlineMd,
                                        color = InkColor
                                    )
                                    Text(
                                        text = "You can inspect, study, modify, and redistribute Flipp under the GNU Affero General Public License v3.0. Complete corresponding source code must remain available under GNU AGPL-3.0 alongside binary distributions.",
                                        style = FlippTheme.typography.bodyMd,
                                        color = InkColor
                                    )
                                    Text(
                                        text = repoUrl,
                                        style = FlippTheme.typography.monoSm,
                                        color = InkColor
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                                    ) {
                                        CandyPillButton(
                                            text = "Source Repo",
                                            trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            onClick = { openExternalRepositoryUrl(context, repoUrl) },
                                            containerColor = colors.surfaceContainerLowest,
                                            contentColor = InkColor,
                                            visualHeight = 44.dp,
                                            modifier = Modifier.weight(1f),
                                            testTag = "licenses_open_repo_button"
                                        )
                                        CandyPillButton(
                                            text = "Copy URL",
                                            leadingIcon = CandyIcons.ContentCopy,
                                            onClick = {
                                                copyPlainText(context, "Flipp Repository URL", repoUrl, "Repository URL copied")
                                            },
                                            containerColor = colors.candyBlue,
                                            contentColor = InkColor,
                                            visualHeight = 44.dp,
                                            testTag = "licenses_copy_repo_button"
                                        )
                                    }
                                }
                            }
                        }

                        itemsIndexed(attributions) { _, item ->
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
                                    verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXs)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = item.name,
                                            style = FlippTheme.typography.titleMd,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(item.accentColor)
                                                .border(FlippBorders.Compact, InkColor, CircleShape)
                                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = item.license,
                                                style = FlippTheme.typography.labelSm,
                                                color = InkColor
                                            )
                                        }
                                    }
                                    Text(
                                        text = item.coordinates,
                                        style = FlippTheme.typography.monoSm,
                                        color = colors.onSurfaceVariant
                                    )
                                    HorizontalDivider(
                                        modifier = Modifier.padding(vertical = 4.dp),
                                        thickness = 1.dp,
                                        color = colors.surfaceContainerHigh
                                    )
                                    Text(
                                        text = item.details,
                                        style = FlippTheme.typography.bodyMd,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    }
                }

                OpenSourceTab.AGPL -> {
                    RawDocumentViewer(
                        title = "GNU Affero General Public License v3.0",
                        chunks = agplChunks,
                        listTestTag = "licenses_agpl_list",
                        copyButtonText = "Copy AGPL-3.0",
                        onCopy = {
                            val full = agplChunks?.joinToString("\n\n").orEmpty()
                            if (full.isNotEmpty()) {
                                copyPlainText(context, "GNU AGPL-3.0", full, "AGPL-3.0 license copied")
                            }
                        }
                    )
                }

                OpenSourceTab.NOTICES -> {
                    RawDocumentViewer(
                        title = "Third-Party Notices & License Texts",
                        chunks = noticesChunks,
                        listTestTag = "licenses_notices_list",
                        copyButtonText = "Copy Notices",
                        onCopy = {
                            val full = noticesChunks?.joinToString("\n\n").orEmpty()
                            if (full.isNotEmpty()) {
                                copyPlainText(context, "Flipp Third-Party Notices", full, "Third-party notices copied")
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun RawDocumentViewer(
    title: String,
    chunks: List<String>?,
    listTestTag: String,
    copyButtonText: String,
    onCopy: () -> Unit
) {
    val colors = FlippTheme.colors
    CandyShadowSurface(
        modifier = Modifier.fillMaxSize(),
        containerColor = colors.surfaceContainerLowest,
        borderColor = MaterialTheme.colorScheme.outline,
        shadowColor = colors.shadow,
        shadowOffset = FlippShadow.Sm,
        shape = RoundedCornerShape(FlippRadius.Xl)
    ) {
        if (chunks == null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CandyLoadingSpinner()
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = FlippSpacing.GutterLg, vertical = FlippSpacing.GutterSm),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = FlippTheme.typography.titleMd,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    CandyPillButton(
                        text = copyButtonText,
                        leadingIcon = CandyIcons.ContentCopy,
                        onClick = onCopy,
                        containerColor = colors.candyLavender,
                        contentColor = InkColor,
                        visualHeight = 40.dp,
                        testTag = "${listTestTag}_copy_button"
                    )
                }
                HorizontalDivider(thickness = 2.dp, color = colors.surfaceContainerHigh)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipVerticalViewport()
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .elasticOverscroll(Orientation.Vertical)
                            .testTag(listTestTag),
                        contentPadding = PaddingValues(FlippSpacing.GutterLg),
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                    ) {
                        itemsIndexed(chunks) { _, block ->
                            Text(
                                text = block,
                                style = FlippTheme.typography.monoSm,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        item {
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }
                }
            }
        }
    }
}

internal fun loadRawTextChunks(context: Context, resId: Int): List<String> {
    return try {
        val text = context.resources.openRawResource(resId).bufferedReader(Charsets.UTF_8).use { it.readText() }
        text.split("\n\n")
            .map { it.trimEnd() }
            .filter { it.isNotBlank() }
    } catch (e: Exception) {
        AppLogger.e("OpenSourceLicenses", "Failed reading raw notice resource", e)
        listOf("Unable to load bundled license text.")
    }
}

internal fun openExternalRepositoryUrl(context: Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (e: Exception) {
        AppLogger.w("OpenSourceLicenses", "No external handler available for repository URL", e)
        copyPlainText(
            context = context,
            label = "Flipp Repository URL",
            text = url,
            toastMessage = "No browser found. Repository URL copied."
        )
    }
}

internal fun copyPlainText(
    context: Context,
    label: String,
    text: String,
    toastMessage: String
) {
    try {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
    } catch (e: Exception) {
        AppLogger.e("OpenSourceLicenses", "Clipboard copy failed", e)
    }
}
