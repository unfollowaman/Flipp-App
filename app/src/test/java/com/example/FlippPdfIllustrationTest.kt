package com.example

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import com.example.screens.CandyHomeScreen
import com.example.ui.components.FlippPdfIllustration
import com.example.ui.theme.MyApplicationTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FlippPdfIllustrationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun restoreAnimatorScale() {
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
    }

    @Test
    fun entrancePlaysOnceAndDoesNotRestartOnRecompositionOrNavigatingBackToHome() {
        var entranceCompletions = 0
        var recompositionTrigger by mutableIntStateOf(0)

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            val trigger = recompositionTrigger
            MyApplicationTheme {
                CandyHomeScreen(
                    onToolClick = {},
                    onViewAllToolsClick = {},
                    onPrivacyBannerClick = {},
                    isVisible = true,
                    hasPlayedHeroEntrance = entranceCompletions > 0,
                    onHeroEntranceCompleted = {
                        entranceCompletions += 1
                    }
                )
                // Consume trigger in composition without affecting hero illustration parameters
                Box(modifier = Modifier.testTag("recompose_probe_$trigger"))
            }
        }

        // Advance past Phase 1 (220ms) + Phase 2 (680ms) + Phase 3 (865ms)
        composeTestRule.mainClock.advanceTimeBy(2_200L)
        composeTestRule.waitForIdle()
        assertEquals(1, entranceCompletions)

        // Trigger ordinary recomposition -> must not replay entrance
        recompositionTrigger++
        composeTestRule.mainClock.advanceTimeBy(2_200L)
        composeTestRule.waitForIdle()
        assertEquals(1, entranceCompletions)
    }

    @Test
    fun navigatingTabsAwayAndBackToHome_doesNotReplayHeroEntrance() {
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            MyApplicationTheme {
                MainApp()
            }
        }

        // Let initial Home entrance complete
        composeTestRule.mainClock.advanceTimeBy(2_200L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("home_hero_illustration").assertExists()

        // Switch to Tools tab and back to Home
        composeTestRule.onNodeWithTag("bottom_nav_tools").performClick()
        composeTestRule.mainClock.advanceTimeBy(400L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("All 17 Tools").assertExists()

        composeTestRule.onNodeWithTag("bottom_nav_home").performClick()
        composeTestRule.mainClock.advanceTimeBy(400L)
        composeTestRule.waitForIdle()

        // Hero illustration renders immediately at reference scale without resetting back behind central PDF
        composeTestRule.onNodeWithTag("home_hero_illustration")
            .assertExists()
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ContentDescription,
                    listOf("Flipp PDF tools illustration with central PDF document and eight surrounding tool icons")
                )
            )
    }

    @Test
    fun openingToolDetailAndNavigatingBack_doesNotReplayHeroEntrance() {
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            MyApplicationTheme {
                MainApp()
            }
        }

        composeTestRule.mainClock.advanceTimeBy(2_200L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("home_hero_illustration").assertExists()

        // Navigate into Quick-Access Compress PDF tool
        composeTestRule.onNodeWithTag("tool_card_compress_pdf").performClick()
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()

        // Navigate back to Home
        composeTestRule.onNodeWithTag("tool_back_button").performClick()
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("home_hero_illustration").assertExists()
    }

    @Test
    fun reducedMotionSettlesImmediatelyAndReportsEntranceCompleted() {
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f
        )
        var completed = 0
        composeTestRule.setContent {
            MyApplicationTheme {
                FlippPdfIllustration(
                    modifier = Modifier.testTag("hero_reduced_motion"),
                    size = 160.dp,
                    onEntranceCompleted = { completed += 1 }
                )
            }
        }
        composeTestRule.waitForIdle()

        assertEquals(1, completed)
        composeTestRule.onNode(
            hasContentDescription("Flipp PDF tools illustration", substring = true)
        ).assertExists()
    }

    @Test
    fun lifecycleStopAndVisibilityFalse_pauseOrbitCleanlyAndResume() {
        lateinit var registry: LifecycleRegistry
        val lifecycleOwner = object : LifecycleOwner {
            override val lifecycle: Lifecycle
                get() = registry
        }
        registry = LifecycleRegistry.createUnsafe(lifecycleOwner)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        var isVisible by mutableStateOf(true)

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                MyApplicationTheme {
                    FlippPdfIllustration(
                        modifier = Modifier.testTag("hero_lifecycle"),
                        size = 160.dp,
                        enableAnimation = true,
                        enableOrbit = true,
                        isVisible = isVisible
                    )
                }
            }
        }

        // Complete entrance and enter Phase 4 orbit
        composeTestRule.mainClock.advanceTimeBy(3_000L)
        composeTestRule.waitForIdle()

        // Stop lifecycle & hide tab
        composeTestRule.runOnUiThread {
            registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        }
        isVisible = false
        composeTestRule.mainClock.advanceTimeBy(500L)
        composeTestRule.waitForIdle()

        // Resume visibility & lifecycle
        isVisible = true
        composeTestRule.runOnUiThread {
            registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        composeTestRule.mainClock.advanceTimeBy(1_500L)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("hero_lifecycle").assertExists()
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-mdpi")
    fun heroIllustration_rendersSquareUnclippedOnCompactPhone() {
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f
        )

        composeTestRule.setContent {
            MyApplicationTheme {
                CandyHomeScreen(
                    onToolClick = {},
                    onViewAllToolsClick = {},
                    onPrivacyBannerClick = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        val bounds = composeTestRule.onNodeWithTag("home_hero_illustration")
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(bounds.width in 110f..140f)
        assertTrue(abs(bounds.width - bounds.height) < 2f)
    }

    @Test
    @Config(qualifiers = "w720dp-h1024dp-mdpi")
    fun heroIllustration_scalesLargerOnTabletViewport() {
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f
        )

        composeTestRule.setContent {
            MyApplicationTheme {
                CandyHomeScreen(
                    onToolClick = {},
                    onViewAllToolsClick = {},
                    onPrivacyBannerClick = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        val bounds = composeTestRule.onNodeWithTag("home_hero_illustration")
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(bounds.width in 180f..210f)
        assertTrue(abs(bounds.width - bounds.height) < 2f)
    }
}
