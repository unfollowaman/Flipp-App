package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.screens.FlippBottomNavBar
import com.example.screens.RootTab
import com.example.ui.components.FluidNavPillSimulator
import com.example.ui.components.FluidPillShapeSolver
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class FluidNavPillTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun sampleTabBounds(index: Int): Rect {
        val left = 36f + index * 276f
        return Rect(left = left, top = 16f, right = left + 252f, bottom = 160f)
    }

    @Test
    fun forwardTransition_homeToTools_leadingStretchesAndTrailingCompressesInward() {
        val sim = FluidNavPillSimulator()
        val home = sampleTabBounds(0)
        val tools = sampleTabBounds(1)

        sim.snapTo(home)
        sim.setTarget(tools)

        var maxStretchWidth = 0f
        var sawTrailingCompression = false
        var sawWaistPinch = false
        var maxRightObserved = sim.rightPx

        val path = Path()
        repeat(60) {
            sim.step(1f / 60f)
            val frame = sim.snapshot()
            val width = frame.rightPx - frame.leftPx
            if (width > maxStretchWidth) maxStretchWidth = width
            if (frame.rightPx > maxRightObserved) maxRightObserved = frame.rightPx

            val geom = FluidPillShapeSolver.solveGeometry(frame, velocityReferencePx = 1200f)
            if (!frame.isSettled) {
                if (geom.leftRadiusPx < geom.rightRadiusPx - 0.5f) {
                    sawTrailingCompression = true
                }
                if (geom.waistPinchPx > 0.2f) {
                    sawWaistPinch = true
                }
                FluidPillShapeSolver.buildFluidPath(geom, path)
                assertFalse("Fluid path should remain valid during travel", path.isEmpty)
            }
        }

        assertTrue("Pill must stretch horizontally while moving Home -> Tools (max=$maxStretchWidth, rest=${home.width})", maxStretchWidth > home.width * 1.12f)
        assertTrue("Trailing (left) edge should compress inward more than leading (right) head", sawTrailingCompression)
        assertTrue("Stretched fluid body should develop subtle waist pinch", sawWaistPinch)
        assertTrue("Leading edge should not overshoot target Tools right edge (max=$maxRightObserved, target=${tools.right})", maxRightObserved <= tools.right + 1.5f)

        assertTrue("Pill should settle cleanly within 1s", sim.isSettled())
        val settledGeom = FluidPillShapeSolver.solveGeometry(sim.snapshot(), velocityReferencePx = 1200f)
        assertEquals(tools.left, settledGeom.leftPx, 0.5f)
        assertEquals(tools.right, settledGeom.rightPx, 0.5f)
        assertEquals(settledGeom.leftRadiusPx, settledGeom.rightRadiusPx, 0.01f)
        assertEquals(0f, settledGeom.waistPinchPx, 0.01f)
    }

    @Test
    fun reverseTransition_toolsToHome_mirrorsAsymmetricCompression() {
        val sim = FluidNavPillSimulator()
        val home = sampleTabBounds(0)
        val tools = sampleTabBounds(1)

        sim.snapTo(tools)
        sim.setTarget(home)

        var maxStretchWidth = 0f
        var sawRightTrailingCompression = false
        var minLeftObserved = sim.leftPx

        repeat(60) {
            sim.step(1f / 60f)
            val frame = sim.snapshot()
            val width = frame.rightPx - frame.leftPx
            if (width > maxStretchWidth) maxStretchWidth = width
            if (frame.leftPx < minLeftObserved) minLeftObserved = frame.leftPx

            val geom = FluidPillShapeSolver.solveGeometry(frame, velocityReferencePx = 1200f)
            if (!frame.isSettled && geom.rightRadiusPx < geom.leftRadiusPx - 0.5f) {
                sawRightTrailingCompression = true
            }
        }

        assertTrue("Reverse pill transition must stretch horizontally", maxStretchWidth > tools.width * 1.12f)
        assertTrue("Reverse transition trailing (right) edge must compress inward", sawRightTrailingCompression)
        assertTrue("Reverse leading (left) edge should not overshoot Home left edge", minLeftObserved >= home.left - 1.5f)
        assertTrue("Pill should settle cleanly at Home", sim.isSettled())
        assertEquals(home.left, sim.leftPx, 0.5f)
        assertEquals(home.right, sim.rightPx, 0.5f)
    }

    @Test
    fun longJump_homeToSettings_travelsSmoothlyAndSettlesWithoutWobble() {
        val sim = FluidNavPillSimulator()
        val home = sampleTabBounds(0)
        val settings = sampleTabBounds(3)

        sim.snapTo(home)
        sim.setTarget(settings)

        var prevRight = sim.rightPx
        var peakStretch = 0f
        repeat(60) {
            sim.step(1f / 60f)
            // Monotonic leading edge arrival (zero bouncing back)
            assertTrue("Leading edge should move monotonically toward Settings", sim.rightPx >= prevRight - 0.1f)
            prevRight = sim.rightPx
            val w = sim.rightPx - sim.leftPx
            if (w > peakStretch) peakStretch = w
        }

        assertTrue("Long jump should produce strong continuous fluid elongation (peak=$peakStretch)", peakStretch > home.width * 1.40f)
        assertTrue("Long jump should settle cleanly at Settings", sim.isSettled())
        assertEquals(settings.left, sim.leftPx, 0.5f)
        assertEquals(settings.right, sim.rightPx, 0.5f)
    }

    @Test
    fun rapidSuccessiveTaps_retargetMidFlightWithoutGlitchOrInversion() {
        val sim = FluidNavPillSimulator()
        val home = sampleTabBounds(0)
        val tools = sampleTabBounds(1)
        val files = sampleTabBounds(2)
        val settings = sampleTabBounds(3)

        sim.snapTo(home)
        sim.setTarget(settings)

        // Advance 3 frames (~50ms) mid-flight toward Settings, then tap Tools (reverse!)
        repeat(3) { sim.step(1f / 60f) }
        val leftBeforeSwitch = sim.leftPx
        val rightBeforeSwitch = sim.rightPx
        val vLeftBefore = sim.leftVel
        val vRightBefore = sim.rightVel
        sim.setTarget(tools)

        // Immediate next frame must preserve momentum smoothly (no teleport/snap) and never invert edges
        val dt = 1f / 60f
        sim.step(dt)
        assertTrue("Pill width must never collapse or invert", sim.rightPx - sim.leftPx >= home.height * 0.9f)
        assertTrue(
            "Mid-flight retarget must continue smoothly with current left momentum",
            kotlin.math.abs((sim.leftPx - leftBeforeSwitch) - vLeftBefore * dt) < 40f
        )
        assertTrue(
            "Mid-flight retarget must decelerate smoothly from current right momentum (delta=${sim.rightPx - rightBeforeSwitch}, vDt=${vRightBefore * dt})",
            kotlin.math.abs(sim.rightPx - rightBeforeSwitch) <= kotlin.math.abs(vRightBefore * dt) + 5f &&
                kotlin.math.abs(sim.rightPx - rightBeforeSwitch) < 120f
        )

        // Tap Home 2 frames later, then Files 2 frames later
        repeat(2) {
            sim.step(1f / 60f)
            assertTrue("Edges must stay ordered during rapid reversals", sim.rightPx > sim.leftPx)
        }
        sim.setTarget(home)
        repeat(2) {
            sim.step(1f / 60f)
            assertTrue("Edges must stay ordered during second reversal", sim.rightPx > sim.leftPx)
        }
        sim.setTarget(files)

        // Let physics finish settling to Files
        repeat(60) {
            sim.step(1f / 60f)
            assertTrue("Width stays healthy throughout settle", sim.rightPx - sim.leftPx >= home.height * 0.9f)
        }

        assertTrue("Pill must settle accurately at final tapped tab (Files)", sim.isSettled())
        assertEquals(files.left, sim.leftPx, 0.5f)
        assertEquals(files.right, sim.rightPx, 0.5f)
    }

    @Test
    fun bottomNavBar_uiIntegration_handlesRapidTapsAndPreservesSemantics() {
        var selectedTab by mutableStateOf(RootTab.HOME)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                FlippBottomNavBar(
                    selectedTab = selectedTab,
                    onTabSelected = { selectedTab = it }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("bottom_nav_fluid_pill_layer").assertExists()

        // Verify 48dp minimum touch targets and tab role semantics on all 4 buttons
        RootTab.entries.forEach { tab ->
            composeTestRule.onNodeWithTag("bottom_nav_${tab.route}")
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
                .assertHeightIsAtLeast(48.dp)
        }

        // Perform rapid jumps across adjacent and non-adjacent tabs
        composeTestRule.onNodeWithTag("bottom_nav_settings").performClick()
        composeTestRule.mainClock.advanceTimeBy(32L)
        composeTestRule.onNodeWithTag("bottom_nav_tools").performClick()
        composeTestRule.mainClock.advanceTimeBy(32L)
        composeTestRule.onNodeWithTag("bottom_nav_files").performClick()
        composeTestRule.waitForIdle()

        assertEquals(RootTab.FILES, selectedTab)
        composeTestRule.onNodeWithTag("bottom_nav_files").assert(isSelected())

        composeTestRule.onNodeWithTag("bottom_nav_home").performClick()
        composeTestRule.waitForIdle()

        assertEquals(RootTab.HOME, selectedTab)
        composeTestRule.onNodeWithTag("bottom_nav_home").assert(isSelected())
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h470dp-mdpi")
    fun bottomNavBar_320dpMdpi_homeToTools_settlesWithoutHang() {
        var selectedTab by mutableStateOf(RootTab.HOME)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                FlippBottomNavBar(
                    selectedTab = selectedTab,
                    onTabSelected = { selectedTab = it }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("bottom_nav_tools").performClick()
        composeTestRule.waitForIdle()

        assertEquals(RootTab.TOOLS, selectedTab)
        composeTestRule.onNodeWithTag("bottom_nav_tools").assert(isSelected())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.LEGACY)
    @Config(sdk = [34], qualifiers = "w320dp-h470dp-mdpi")
    fun bottomNavBar_320dpLegacy_homeToTools_settlesWithoutHang() {
        var selectedTab by mutableStateOf(RootTab.HOME)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                FlippBottomNavBar(selectedTab = selectedTab, onTabSelected = { selectedTab = it })
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("bottom_nav_tools").performClick()
        composeTestRule.waitForIdle()

        assertEquals(RootTab.TOOLS, selectedTab)
        composeTestRule.onNodeWithTag("bottom_nav_tools").assert(isSelected())
    }

    @Test
    fun narrowCompactPill_heightLargerThanWidth_settlesCleanlyWithoutDeadlock() {
        val sim = FluidNavPillSimulator()
        // Simulate narrow 320dp / large-font pill where height (69px) > width (66px)
        val slot0 = Rect(left = 0f, top = 0f, right = 66f, bottom = 69f)
        val slot1 = Rect(left = 76f, top = 0f, right = 142f, bottom = 69f)

        sim.snapTo(slot0)
        sim.setTarget(slot1)

        repeat(60) {
            sim.step(1f / 60f)
        }

        assertTrue("Narrow pill with height > width must settle without minWidth deadlock", sim.isSettled())
        assertEquals(slot1.left, sim.leftPx, 0.25f)
        assertEquals(slot1.right, sim.rightPx, 0.25f)
    }
}
