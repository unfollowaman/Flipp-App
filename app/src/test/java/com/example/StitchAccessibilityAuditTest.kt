package com.example

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.ui.components.CandyIcons
import com.example.ui.components.StitchCompletionCard
import com.example.ui.components.StitchInlineProgressCard
import com.example.ui.components.StitchOptionCard
import com.example.ui.components.StitchStickyActionFooter
import com.example.ui.components.StitchToolScaffold
import com.example.ui.theme.CandyBlue
import com.example.ui.theme.CandyCoral
import com.example.ui.theme.CandyCyan
import com.example.ui.theme.CandyLavender
import com.example.ui.theme.CandyMint
import com.example.ui.theme.CandyPink
import com.example.ui.theme.CandyYellow
import com.example.ui.theme.DarkBackground
import com.example.ui.theme.DarkCandyBlue
import com.example.ui.theme.DarkCandyCoral
import com.example.ui.theme.DarkCandyCyan
import com.example.ui.theme.DarkCandyLavender
import com.example.ui.theme.DarkCandyMint
import com.example.ui.theme.DarkCandyPink
import com.example.ui.theme.DarkCandyYellow
import com.example.ui.theme.DarkOnSurface
import com.example.ui.theme.DarkOnSurfaceVariant
import com.example.ui.theme.DarkOutline
import com.example.ui.theme.DarkShadow
import com.example.ui.theme.DarkSurfaceContainerLow
import com.example.ui.theme.DarkSurfaceContainerLowest
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import com.example.ui.theme.LightBackground
import com.example.ui.theme.LightOnSurfaceVariant
import com.example.ui.theme.LightSurfaceContainerLowest
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.OnDarkCandyBlue
import com.example.ui.theme.OnDarkCandyCoral
import com.example.ui.theme.OnDarkCandyCyan
import com.example.ui.theme.OnDarkCandyLavender
import com.example.ui.theme.OnDarkCandyMint
import com.example.ui.theme.OnDarkCandyPink
import com.example.ui.theme.OnDarkCandyYellow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.max
import kotlin.math.min

/**
 * Phase 9 Accessibility Verification (Correction #6):
 * Verifies Compose touch targets (>=48dp), WCAG contrast ratios for Candy Brutalism color pairings,
 * heading/radio/progress semantics, TalkBack content descriptions, and 1.5x text scaling.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
class StitchAccessibilityAuditTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun contrastRatio(foreground: Color, background: Color): Double {
        val l1 = foreground.luminance().toDouble()
        val l2 = background.luminance().toDouble()
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    @Test
    fun candyBrutalismColorPairingsMeetHighContrastReadability() {
        val candyFills = mapOf(
            "CandyYellow" to CandyYellow,
            "CandyPink" to CandyPink,
            "CandyBlue" to CandyBlue,
            "CandyMint" to CandyMint,
            "CandyLavender" to CandyLavender,
            "CandyCyan" to CandyCyan,
            "CandyCoral" to CandyCoral,
            "LightBackground" to LightBackground,
            "LightSurfaceContainerLowest" to LightSurfaceContainerLowest
        )

        candyFills.forEach { (name, bg) ->
            val ratio = contrastRatio(InkColor, bg)
            assertTrue(
                "InkColor on $name must meet >= 4.5:1 contrast (actual=${"%.2f".format(ratio)}:1)",
                ratio >= 4.5
            )
        }

        val mutedOnCream = contrastRatio(LightOnSurfaceVariant, LightBackground)
        assertTrue(
            "LightOnSurfaceVariant on LightBackground must meet >= 4.5:1 (actual=${"%.2f".format(mutedOnCream)}:1)",
            mutedOnCream >= 4.5
        )
        val mutedOnWhite = contrastRatio(LightOnSurfaceVariant, LightSurfaceContainerLowest)
        assertTrue(
            "LightOnSurfaceVariant on White must meet >= 4.5:1 (actual=${"%.2f".format(mutedOnWhite)}:1)",
            mutedOnWhite >= 4.5
        )
    }

    @Test
    fun darkModeCandyBrutalismPairingsMeetContrastAndLiftedShadowSeparation() {
        val darkCandyPairs = listOf(
            Triple("DarkCandyYellow", DarkCandyYellow, OnDarkCandyYellow),
            Triple("DarkCandyPink", DarkCandyPink, OnDarkCandyPink),
            Triple("DarkCandyBlue", DarkCandyBlue, OnDarkCandyBlue),
            Triple("DarkCandyMint", DarkCandyMint, OnDarkCandyMint),
            Triple("DarkCandyLavender", DarkCandyLavender, OnDarkCandyLavender),
            Triple("DarkCandyCyan", DarkCandyCyan, OnDarkCandyCyan),
            Triple("DarkCandyCoral", DarkCandyCoral, OnDarkCandyCoral)
        )
        darkCandyPairs.forEach { (name, bg, fg) ->
            val ratio = contrastRatio(fg, bg)
            assertTrue(
                "$name foreground must meet >= 4.5:1 contrast (actual=${"%.2f".format(ratio)}:1)",
                ratio >= 4.5
            )
        }

        val darkTextSurfaces = listOf(
            "DarkBackground" to DarkBackground,
            "DarkSurfaceContainerLowest" to DarkSurfaceContainerLowest,
            "DarkSurfaceContainerLow" to DarkSurfaceContainerLow
        )
        darkTextSurfaces.forEach { (name, surface) ->
            val primaryRatio = contrastRatio(DarkOnSurface, surface)
            val secondaryRatio = contrastRatio(DarkOnSurfaceVariant, surface)
            val outlineRatio = contrastRatio(DarkOutline, surface)
            assertTrue("DarkOnSurface on $name >= 4.5:1 ($primaryRatio)", primaryRatio >= 4.5)
            assertTrue("DarkOnSurfaceVariant on $name >= 4.5:1 ($secondaryRatio)", secondaryRatio >= 4.5)
            assertTrue("DarkOutline on $name >= 4.5:1 ($outlineRatio)", outlineRatio >= 4.5)
        }

        val shadowSeparation = contrastRatio(DarkShadow, DarkBackground)
        assertTrue(
            "DarkShadow must be visibly lifted from DarkBackground (>= 2.0:1, actual=${"%.2f".format(shadowSeparation)}:1)",
            shadowSeparation >= 2.0
        )

        var resolvedYellow = Color.Unspecified
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                resolvedYellow = FlippTheme.colors.resolveCandyColor(CandyYellow)
            }
        }
        composeTestRule.waitForIdle()
        assertTrue("Dark mode resolveCandyColor should soften CandyYellow to DarkCandyYellow", resolvedYellow == DarkCandyYellow)
    }

    @Test
    fun stitchToolScaffoldMeetsTouchTargetsAndHeadingSemantics() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                StitchToolScaffold(
                    title = "Protect PDF",
                    onBack = {},
                    onReset = {},
                    bottomBar = {
                        StitchStickyActionFooter(
                            text = "Encrypt PDF",
                            onClick = {},
                            testTag = "audit_primary_cta"
                        )
                    }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        StitchOptionCard(
                            title = "Diagonal",
                            icon = CandyIcons.WaterDrop,
                            selected = true,
                            onClick = {},
                            modifier = Modifier.weight(1f),
                            testTag = "audit_radio_diagonal"
                        )
                        StitchOptionCard(
                            title = "Center",
                            icon = CandyIcons.WaterDrop,
                            selected = false,
                            onClick = {},
                            modifier = Modifier.weight(1f),
                            testTag = "audit_radio_center"
                        )
                    }
                    StitchInlineProgressCard(
                        label = "Encrypting pages...",
                        progress = 0.6f
                    )
                }
            }
        }

        // Heading semantics for TalkBack navigation
        composeTestRule.onNodeWithText("Protect PDF")
            .assert(isHeading())

        // >= 48dp touch targets on app bar icon buttons + sticky CTA
        composeTestRule.onNodeWithTag("tool_back_button")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeTestRule.onNode(hasContentDescription("Go back"))
            .assertExists()

        composeTestRule.onNodeWithTag("tool_overflow_button")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeTestRule.onNode(hasContentDescription("More options"))
            .assertExists()

        composeTestRule.onNodeWithTag("audit_primary_cta")
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))

        // RadioButton semantics on StitchOptionCard
        composeTestRule.onNodeWithTag("audit_radio_diagonal")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .assert(isSelected())
            .assertHeightIsAtLeast(48.dp)

        // ProgressBarRangeInfo semantics on StitchInlineProgressCard
        composeTestRule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.6f, 0f..1f)))
            .assertExists()
    }

    @Test
    fun stitchCompletionCardExposesAccessibleSaveShareResetActions() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                Column(modifier = Modifier.padding(16.dp)) {
                    StitchCompletionCard(
                        title = "PDF Protected!",
                        metadata = "AES-256 • 128 KB",
                        onSaveClick = {},
                        onShareClick = {},
                        onResetClick = {}
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("completion_save_button")
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        composeTestRule.onNodeWithTag("completion_share_button")
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        composeTestRule.onNodeWithTag("completion_reset_button")
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
    }

    @Test
    fun homeAndToolScreensRenderCleanlyAt150PercentFontScale() {
        composeTestRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 1.5f)
            ) {
                MyApplicationTheme(darkTheme = false) {
                    MainApp()
                }
            }
        }

        composeTestRule.onNodeWithTag("bottom_nav_home")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeTestRule.onNodeWithTag("bottom_nav_tools")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeTestRule.onNodeWithTag("bottom_nav_files")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeTestRule.onNodeWithTag("bottom_nav_settings")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
    }
}
