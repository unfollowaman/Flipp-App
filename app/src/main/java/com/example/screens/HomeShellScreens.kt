package com.example.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.navigation.LocalGenieAnchorRegistry
import com.example.navigation.trackGenieCardBounds
import com.example.ui.components.CandyComicSpark
import com.example.ui.components.CandyPillButton
import com.example.ui.components.CandyShadowSurface
import com.example.ui.components.FlippPdfIllustration
import com.example.ui.components.ToolIconBadge
import com.example.ui.components.elasticOverscroll
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor

/**
 * Authoritative Stitch Flipp Home Screen (`a._home_quick_actions_tools/code.html`):
 * 1. Hero (7-col headline + "One App." pill + 5-col folded PDF illustration)
 * 2. Quick-Access 2x2 Featured Tool Cards (Yellow, Pink, Blue w/ "W", Mint)
 * 3. All Tools 4x2 Preview Grid with signature #FF4D94 pink shadows & circular pastel icons
 * 4. Candy-Lavender Privacy Guarantee Banner with yellow shield & spark accent
 */
@Composable
fun CandyHomeScreen(
    onToolClick: (String) -> Unit,
    onViewAllToolsClick: () -> Unit,
    onPrivacyBannerClick: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    isVisible: Boolean = true,
    hasPlayedHeroEntrance: Boolean = false,
    onHeroEntranceCompleted: () -> Unit = {}
) {
    val colors = FlippTheme.colors
    val quickRows = remember { FlippToolCatalog.quickAccessTools.chunked(2) }
    val previewRows = remember { FlippToolCatalog.homePreviewTools.chunked(4) }
    val homeListState = rememberLazyListState()
    val isHeroInViewport by remember {
        derivedStateOf { homeListState.firstVisibleItemIndex == 0 }
    }
    var localHeroEntrancePlayed by rememberSaveable { mutableStateOf(hasPlayedHeroEntrance) }
    if (hasPlayedHeroEntrance && !localHeroEntrancePlayed) {
        localHeroEntrancePlayed = true
    }
    val effectiveHeroEntrancePlayed = hasPlayedHeroEntrance || localHeroEntrancePlayed
    val handleHeroEntranceCompleted = remember(onHeroEntranceCompleted) {
        {
            localHeroEntrancePlayed = true
            onHeroEntranceCompleted()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .padding(contentPadding),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            state = homeListState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = FlippSpacing.ContentMaxWidth)
                .elasticOverscroll(Orientation.Vertical)
                .testTag("home_lazy_column"),
            contentPadding = PaddingValues(
                start = FlippSpacing.PageMargin,
                end = FlippSpacing.PageMargin,
                top = FlippSpacing.GutterXs,
                bottom = 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "hero") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXs)
                ) {
                    Column(
                        modifier = Modifier.weight(7f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = "All Your\nPDF Tools",
                                style = FlippTheme.typography.displayLgMobile,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "in",
                                    style = FlippTheme.typography.displayLgMobile,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                CandyShadowSurface(
                                    containerColor = colors.candyYellow,
                                    borderColor = MaterialTheme.colorScheme.outline,
                                    shadowColor = colors.shadow,
                                    shadowOffsetX = 2.dp,
                                    shadowOffsetY = 3.dp,
                                    shape = CircleShape
                                ) {
                                    Text(
                                        text = "One App.",
                                        style = FlippTheme.typography.displayLgMobile,
                                        color = colors.onCandyYellow,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = "Edit, convert, compress and manage PDFs — fast, private and offline.",
                            style = FlippTheme.typography.bodyMd,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Box(
                        modifier = Modifier.weight(5f),
                        contentAlignment = Alignment.Center
                    ) {
                        val playEntranceThisMount = remember { !effectiveHeroEntrancePlayed }
                        FlippPdfIllustration(
                            modifier = Modifier
                                .widthIn(min = 112.dp, max = 200.dp)
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .testTag("home_hero_illustration"),
                            size = Dp.Unspecified,
                            enableAnimation = true,
                            enableOrbit = true,
                            isVisible = isVisible && isHeroInViewport,
                            playEntranceOnStart = playEntranceThisMount,
                            onEntranceCompleted = handleHeroEntranceCompleted
                        )
                    }
                }
            }

            itemsIndexed(
                items = quickRows,
                key = { rowIndex, _ -> "quick_row_$rowIndex" }
            ) { _, rowTools ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowTools.forEach { tool ->
                        key(tool.screenKey) {
                            QuickAccessToolCard(
                                tool = tool,
                                onClick = { onToolClick(tool.screenKey) },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                    }
                }
            }

            item(key = "all_tools_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXs)
                    ) {
                        Text(
                            text = "All Tools",
                            style = FlippTheme.typography.headlineLg,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.semantics { heading() }
                        )
                        CandyComicSpark()
                    }
                    CandyPillButton(
                        text = "View All",
                        trailingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                        onClick = onViewAllToolsClick,
                        containerColor = colors.surfaceContainerLowest,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shadowColor = colors.shadowPink,
                        shadowOffset = FlippShadow.Pink,
                        visualHeight = 38.dp,
                        testTag = "home_view_all_button"
                    )
                }
            }

            itemsIndexed(
                items = previewRows,
                key = { rowIndex, _ -> "preview_row_$rowIndex" }
            ) { _, rowItems ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                ) {
                    rowItems.forEach { tool ->
                        key(tool.screenKey) {
                            PreviewToolTile(
                                tool = tool,
                                onClick = { onToolClick(tool.screenKey) },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                    }
                }
            }

            item(key = "privacy_banner") {
                CandyShadowSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    containerColor = colors.candyLavender,
                    borderColor = MaterialTheme.colorScheme.outline,
                    shadowColor = colors.shadow,
                    shadowOffset = FlippShadow.Md,
                    shape = RoundedCornerShape(FlippRadius.Xl),
                    onClick = onPrivacyBannerClick,
                    onClickLabel = "Open privacy and offline guarantee details",
                    testTag = "home_privacy_banner"
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = FlippSpacing.GutterLg, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                    ) {
                        CandyYellowShieldIcon(modifier = Modifier.size(40.dp))

                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .height(38.dp)
                                .background(colors.onCandyLavender)
                        )

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Your Files Stay on Your Device.",
                                style = FlippTheme.typography.titleMd.copy(fontWeight = FontWeight.ExtraBold),
                                color = colors.onCandyLavender
                            )
                            Text(
                                text = "No uploads • No account • 100% private",
                                style = FlippTheme.typography.bodyMd,
                                color = colors.onCandyLavender
                            )
                        }

                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = colors.onCandyLavender,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CandyYellowShieldIcon(modifier: Modifier = Modifier) {
    val colors = FlippTheme.colors
    Canvas(modifier = modifier) {
        val sx = size.width / 42f
        val sy = size.height / 44f
        val shield = Path().apply {
            moveTo(21f * sx, 3f * sy)
            lineTo(37f * sx, 9.5f * sy)
            lineTo(37f * sx, 21.5f * sy)
            cubicTo(37f * sx, 31.2f * sy, 29.8f * sx, 39f * sy, 21f * sx, 41.5f * sy)
            cubicTo(12.2f * sx, 39f * sy, 5f * sx, 31.2f * sy, 5f * sx, 21.5f * sy)
            lineTo(5f * sx, 9.5f * sy)
            close()
        }
        drawPath(shield, colors.candyYellow)
        drawPath(shield, InkColor, style = Stroke(width = 2.8f * sx, join = StrokeJoin.Round))
        val check = Path().apply {
            moveTo(14.5f * sx, 22f * sy)
            lineTo(19f * sx, 26.5f * sy)
            lineTo(28f * sx, 17.5f * sy)
        }
        drawPath(
            check,
            InkColor,
            style = Stroke(width = 3f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
private fun QuickAccessToolCard(
    tool: FlippToolEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    val genieRegistry = LocalGenieAnchorRegistry.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()

    val cardColor = colors.resolveCandyColor(tool.candyColor)
    val cardInk = colors.onCandyColor(cardColor)

    CandyShadowSurface(
        modifier = modifier.trackGenieCardBounds(tool.screenKey),
        containerColor = cardColor,
        borderColor = MaterialTheme.colorScheme.outline,
        shadowColor = colors.shadow,
        shadowOffsetX = 2.dp,
        shadowOffsetY = 4.dp,
        shape = RoundedCornerShape(FlippRadius.Sm),
        interactionSource = interactionSource,
        onClick = {
            genieRegistry?.armCardLaunch(tool.screenKey, cardColor)
            onClick()
        },
        onClickLabel = "Open ${tool.title} tool",
        testTag = "tool_card_${tool.screenKey}"
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 76.dp)
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolIconBadge(
                iconRes = tool.iconRes,
                isActivated = isPressed || isFocused,
                testTag = "tool_icon_badge_${tool.screenKey}"
            )
            Spacer(modifier = Modifier.width(16.dp))
            Text(
                text = tool.shortTitle,
                style = FlippTheme.typography.labelLg.copy(fontWeight = FontWeight.ExtraBold),
                color = cardInk,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = cardInk,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun PreviewToolTile(
    tool: FlippToolEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlippTheme.colors
    val genieRegistry = LocalGenieAnchorRegistry.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()

    val tileSeedColor = lerp(colors.surfaceContainerLowest, colors.resolveCandyColor(tool.candyColor), 0.36f)

    CandyShadowSurface(
        modifier = modifier.trackGenieCardBounds(tool.screenKey),
        containerColor = colors.surfaceContainerLowest,
        borderColor = MaterialTheme.colorScheme.outline,
        shadowColor = colors.shadowPink,
        shadowOffsetX = FlippShadow.PinkLgX,
        shadowOffsetY = FlippShadow.PinkLgY,
        shape = RoundedCornerShape(FlippRadius.Sm),
        interactionSource = interactionSource,
        onClick = {
            genieRegistry?.armCardLaunch(tool.screenKey, tileSeedColor)
            onClick()
        },
        onClickLabel = "Open ${tool.title} tool",
        testTag = "tool_card_${tool.screenKey}"
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 96.dp)
                .padding(horizontal = FlippSpacing.GutterSm, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Top
        ) {
            ToolIconBadge(
                iconRes = tool.iconRes,
                isActivated = isPressed || isFocused,
                testTag = "tool_icon_badge_${tool.screenKey}"
            )
            Spacer(modifier = Modifier.height(FlippSpacing.GutterSm))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = tool.shortTitle,
                    style = FlippTheme.typography.labelSm.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
