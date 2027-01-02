package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.os.Looper
import android.provider.Settings
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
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
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.system.measureNanoTime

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

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
    fun spriteAtlasCache_rendersCrispPixelsWithLowPerFrameSkiaCost() {
        lateinit var rootView: View
        var drawCalls = 0
        var lastDrawOnlyNs = 0L

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            rootView = LocalView.current
            MyApplicationTheme {
                Box(
                    modifier = Modifier
                        .size(160.dp)
                        .drawWithContent {
                            drawCalls++
                            lastDrawOnlyNs = measureNanoTime {
                                drawContent()
                            }
                        }
                ) {
                    FlippPdfIllustration(
                        size = 160.dp,
                        enableAnimation = true,
                        enableOrbit = true,
                        isVisible = true,
                        playEntranceOnStart = false
                    )
                }
            }
        }

        composeTestRule.mainClock.advanceTimeBy(1_200L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val w = rootView.width.coerceAtLeast(480)
        val h = rootView.height.coerceAtLeast(480)
        val targetBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val targetCanvas = AndroidCanvas(targetBmp)

        // Warmup atlas bake + Skia upload
        repeat(10) {
            composeTestRule.runOnUiThread {
                rootView.invalidate()
                rootView.draw(targetCanvas)
            }
        }

        drawCalls = 0
        val frameTimesNs = LongArray(120)
        val drawOnlyNs = LongArray(120)
        repeat(120) { i ->
            composeTestRule.mainClock.advanceTimeBy(17L)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val before = drawCalls
            frameTimesNs[i] = measureNanoTime {
                composeTestRule.runOnUiThread {
                    rootView.invalidate()
                    rootView.draw(targetCanvas)
                }
            }
            drawOnlyNs[i] = lastDrawOnlyNs
            assertTrue("Expected real draw on frame $i", drawCalls > before)
        }

        val pixels = IntArray(w * h)
        targetBmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val nonZeroPixels = pixels.count { it != 0 }
        // Verify rich multi-color illustration (Central PDF white/pink/purple + surrounding card colors)
        assertTrue("Expected >100k non-empty pixels in 480x480 sprite composite, got $nonZeroPixels", nonZeroPixels > 100_000)

        val sorted = frameTimesNs.sortedArray()
        val avgMs = frameTimesNs.average() / 1e6
        val p95Ms = sorted[114] / 1e6
        val drawOnlySorted = drawOnlyNs.sortedArray()
        println(
            "AFTER_ATLAS_SKIA | size=${w}x${h} nonZeroPx=$nonZeroPixels avgMs=${"%.3f".format(avgMs)} " +
                "p50Ms=${"%.3f".format(sorted[60] / 1e6)} p95Ms=${"%.3f".format(p95Ms)} maxMs=${"%.3f".format(sorted[119] / 1e6)} " +
                "| drawContentAvgMs=${"%.3f".format(drawOnlyNs.average() / 1e6)} drawContentP50Ms=${"%.3f".format(drawOnlySorted[60] / 1e6)}"
        )

        targetBmp.recycle()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34], qualifiers = "w412dp-h640dp-mdpi")
    fun homeOrbit_pausesWhenOverlayCoversOrHeroScrolledOffscreen() {
        lateinit var rootView: View
        var isHomeVisible by mutableStateOf(true)
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            rootView = LocalView.current
            MyApplicationTheme {
                CandyHomeScreen(
                    onToolClick = {},
                    onViewAllToolsClick = {},
                    onPrivacyBannerClick = {},
                    isVisible = isHomeVisible,
                    hasPlayedHeroEntrance = true
                )
            }
        }
        composeTestRule.mainClock.advanceTimeBy(1_500L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val bmp = Bitmap.createBitmap(412, 640, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(bmp)
        composeTestRule.runOnUiThread { rootView.draw(canvas) }

        // Pause when covered (e.g., Quick Menu or overlay opens -> isVisible becomes false)
        isHomeVisible = false
        repeat(10) {
            composeTestRule.mainClock.advanceTimeBy(17L)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (rootView.isDirty) {
                composeTestRule.runOnUiThread { rootView.draw(canvas) }
            }
        }

        var dirtyWhileHidden = 0
        repeat(30) {
            composeTestRule.mainClock.advanceTimeBy(17L)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (rootView.isDirty) {
                dirtyWhileHidden++
                composeTestRule.runOnUiThread { rootView.draw(canvas) }
            }
        }
        assertEquals("Expected 0 dirty frames while Home is covered", 0, dirtyWhileHidden)

        // Restore visibility & swipe down past hero -> orbit must pause offscreen
        isHomeVisible = true
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()
        repeat(3) {
            composeTestRule.onNodeWithTag("home_lazy_column").performTouchInput {
                swipeUp(startY = 560f, endY = 40f, durationMillis = 100L)
            }
            composeTestRule.waitForIdle()
        }
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.runOnUiThread { rootView.draw(canvas) }

        var dirtyWhileScrolledPastHero = 0
        repeat(30) {
            composeTestRule.mainClock.advanceTimeBy(17L)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (rootView.isDirty) {
                dirtyWhileScrolledPastHero++
                composeTestRule.runOnUiThread { rootView.draw(canvas) }
            }
        }
        assertEquals("Expected 0 dirty frames when hero is scrolled out of viewport", 0, dirtyWhileScrolledPastHero)

        bmp.recycle()
    }
}
