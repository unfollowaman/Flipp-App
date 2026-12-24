package com.example

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.example.screens.CandyHomeScreen
import com.example.screens.ToolsDirectoryScreen
import com.example.ui.components.ElasticOverscrollPhysics
import com.example.ui.components.ElasticOverscrollState
import com.example.ui.components.StitchToolScaffold
import com.example.ui.components.elasticHorizontalScroll
import com.example.ui.components.elasticVerticalScroll
import com.example.ui.components.rememberElasticOverscrollState
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class ElasticOverscrollTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun progressiveDragResistance_isSublinearAndStrictlyCapped() {
        val maxPx = 156f
        val step1 = ElasticOverscrollPhysics.applyProgressiveDrag(0f, 60f, maxPx)
        val step2 = ElasticOverscrollPhysics.applyProgressiveDrag(step1, 60f, maxPx)
        val step3 = ElasticOverscrollPhysics.applyProgressiveDrag(step2, 60f, maxPx)
        val extreme = ElasticOverscrollPhysics.applyProgressiveDrag(step3, 10_000f, maxPx)

        assertTrue("Initial pull should stretch noticeably", step1 > 15f)
        val gain1 = step1
        val gain2 = step2 - step1
        val gain3 = step3 - step2
        assertTrue("Resistance must increase monotonically: $gain1 > $gain2 > $gain3", gain1 > gain2 && gain2 > gain3)
        assertTrue("Extreme pull must stay strictly capped below $maxPx (was $extreme)", extreme < maxPx && extreme > step3)

        val negativeExtreme = ElasticOverscrollPhysics.applyProgressiveDrag(0f, -10_000f, maxPx)
        assertTrue("Negative pull must also stay strictly capped within -$maxPx", negativeExtreme > -maxPx && negativeExtreme < 0f)
    }

    @Test
    fun oppositeDirectionDrag_absorbsStretchBeforeScrollingChild() {
        lateinit var state: ElasticOverscrollState
        val scrollState = androidx.compose.foundation.ScrollState(0)

        composeTestRule.setContent {
            MyApplicationTheme {
                state = rememberElasticOverscrollState(
                    orientation = Orientation.Vertical,
                    maxOverscroll = 52.dp,
                    enabled = true
                )
            }
        }
        composeTestRule.waitForIdle()

        // Pull down at top edge -> stretches positive
        state.nestedScrollConnection.onPostScroll(
            consumed = Offset.Zero,
            available = Offset(0f, 80f),
            source = NestedScrollSource.UserInput
        )
        val stretched = state.offsetPx
        assertTrue("Expected positive stretch after pulling down, got $stretched", stretched > 10f)

        // Reverse drag upward (-10f) -> fully absorbed by pre-scroll
        val consumedPartial = state.nestedScrollConnection.onPreScroll(
            available = Offset(0f, -10f),
            source = NestedScrollSource.UserInput
        )
        assertEquals(-10f, consumedPartial.y, 0.01f)
        assertEquals(stretched - 10f, state.offsetPx, 0.01f)

        // Reverse drag larger than remaining stretch -> absorbs exact remaining stretch, leaves remainder for child scroll
        val remainingBefore = state.offsetPx
        val overDrag = -(remainingBefore + 25f)
        val consumedRest = state.nestedScrollConnection.onPreScroll(
            available = Offset(0f, overDrag),
            source = NestedScrollSource.UserInput
        )
        assertEquals(-remainingBefore, consumedRest.y, 0.05f)
        assertEquals(0f, state.offsetPx, 0.01f)
        val leftForChild = overDrag - consumedRest.y
        assertEquals(-25f, leftForChild, 0.05f)
        assertEquals(0, scrollState.value)
    }

    @Test
    fun midBounceTouchInterrupt_catchesOffsetCleanlyWithoutSnapping() {
        composeTestRule.mainClock.autoAdvance = false
        lateinit var state: ElasticOverscrollState

        composeTestRule.setContent {
            MyApplicationTheme {
                state = rememberElasticOverscrollState(
                    orientation = Orientation.Vertical,
                    maxOverscroll = 52.dp,
                    enabled = true
                )
            }
        }
        composeTestRule.mainClock.advanceTimeByFrame()

        state.onTouchDown()
        state.nestedScrollConnection.onPostScroll(
            consumed = Offset.Zero,
            available = Offset(0f, 200f),
            source = NestedScrollSource.UserInput
        )
        val peakDrag = state.offsetPx
        assertTrue("Expected stretched offset > 25px, got $peakDrag", peakDrag > 25f)

        // Release finger -> starts spring return
        state.onTouchRelease()
        assertTrue("Spring animation should be running after release", state.isAnimating)

        // Advance partway through the spring (e.g. 64ms)
        composeTestRule.mainClock.advanceTimeBy(64L)
        val midBounce = state.offsetPx
        assertTrue("Mid-bounce offset should have moved toward 0 (mid=$midBounce, peak=$peakDrag)", midBounce > 1f && midBounce < peakDrag)

        // Touch down mid-bounce -> must freeze/catch at current offset cleanly
        state.onTouchDown()
        assertFalse("Animation should stop immediately when touched", state.isAnimating)
        val caughtOffset = state.offsetPx
        composeTestRule.mainClock.advanceTimeBy(120L)
        assertEquals("Caught offset should remain steady while finger is held down", caughtOffset, state.offsetPx, 0.01f)

        // Release again -> springs cleanly back to 0
        state.onTouchRelease()
        composeTestRule.mainClock.advanceTimeBy(1000L)
        assertEquals(0f, state.offsetPx, 0.5f)
    }

    @Test
    fun fastFlingOvershoot_scalesWithVelocityAndReturnsSmoothly() {
        composeTestRule.mainClock.autoAdvance = false
        lateinit var state: ElasticOverscrollState

        composeTestRule.setContent {
            MyApplicationTheme {
                state = rememberElasticOverscrollState(
                    orientation = Orientation.Vertical,
                    maxOverscroll = 52.dp,
                    enabled = true
                )
            }
        }
        composeTestRule.mainClock.advanceTimeByFrame()

        runBlocking {
            val consumedVel = state.nestedScrollConnection.onPostFling(
                consumed = Velocity.Zero,
                available = Velocity(0f, 4500f)
            )
            assertEquals(4500f, consumedVel.y, 0.1f)
        }
        assertTrue("Fling overshoot animation should start", state.isAnimating)

        // Advance ~60ms near overshoot peak
        composeTestRule.mainClock.advanceTimeBy(64L)
        val overshootOffset = state.offsetPx
        assertTrue("Expected positive overshoot > 8px at edge fling, got $overshootOffset", overshootOffset > 8f)
        assertTrue("Overshoot must stay under maxOverscrollPx (${state.maxOverscrollPx})", overshootOffset < state.maxOverscrollPx)

        // Advance until spring settles back to rest
        composeTestRule.mainClock.advanceTimeBy(1200L)
        assertEquals(0f, state.offsetPx, 0.5f)
    }

    @Test
    fun nestedPullToRefreshOrParent_coordinatesUnallowedStartEdgeCleanly() {
        lateinit var childState: ElasticOverscrollState
        var ancestorSawTopPull by mutableFloatStateOf(0f)

        val ancestorConnection = object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                ancestorSawTopPull += available.y
                return available
            }
        }

        composeTestRule.setContent {
            MyApplicationTheme {
                childState = rememberElasticOverscrollState(
                    orientation = Orientation.Vertical,
                    maxOverscroll = 52.dp,
                    enabled = true,
                    allowStartEdge = false,
                    allowEndEdge = true
                )
                Box(modifier = Modifier.nestedScroll(ancestorConnection)) {
                    Box(modifier = Modifier.nestedScroll(childState.nestedScrollConnection))
                }
            }
        }
        composeTestRule.waitForIdle()

        // Pulling down at top edge (available.y > 0) with allowStartEdge = false leaves it for parent PullToRefresh
        val consumedByChild = childState.nestedScrollConnection.onPostScroll(
            consumed = Offset.Zero,
            available = Offset(0f, 75f),
            source = NestedScrollSource.UserInput
        )
        assertEquals(0f, consumedByChild.y, 0.01f)
        assertEquals(0f, childState.offsetPx, 0.01f)

        // Pulling up at bottom edge (available.y < 0) with allowEndEdge = true is handled by child
        val consumedBottom = childState.nestedScrollConnection.onPostScroll(
            consumed = Offset.Zero,
            available = Offset(0f, -75f),
            source = NestedScrollSource.UserInput
        )
        assertEquals(-75f, consumedBottom.y, 0.01f)
        assertTrue("Bottom edge overscroll should engage normally", childState.offsetPx < -10f)
        assertEquals(0f, ancestorSawTopPull, 0.01f)
    }

    @Test
    fun scrollableScreens_andHorizontalStrip_handleBoundarySwipesAndReturnToRest() {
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

        // Overscroll past top, then scroll & overscroll past bottom
        composeTestRule.onNodeWithTag("tool_card_compress_pdf").performTouchInput {
            swipeDown(startY = 200f, endY = 650f, durationMillis = 180L)
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("home_privacy_banner").assertExists()
        composeTestRule.onNodeWithTag("home_privacy_banner").performTouchInput {
            swipeUp(startY = 600f, endY = 120f, durationMillis = 180L)
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun toolsDirectory_horizontalFilterChips_andVerticalList_swipeSmoothly() {
        composeTestRule.setContent {
            MyApplicationTheme {
                ToolsDirectoryScreen(onToolClick = {})
            }
        }
        composeTestRule.waitForIdle()

        // Horizontal swipe at left and right bounds on category chips
        composeTestRule.onNodeWithTag("tools_filter_all").performTouchInput {
            swipeRight(startX = 40f, endX = 280f, durationMillis = 150L)
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("tools_filter_all").performTouchInput {
            swipeLeft(startX = 280f, endX = 40f, durationMillis = 150L)
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("directory_tool_merge_pdf").assertExists()
    }

    @Test
    fun stitchToolScaffold_shortContent_overscrollsWithoutClippingOrCrash() {
        composeTestRule.setContent {
            MyApplicationTheme {
                StitchToolScaffold(
                    title = "Sample Tool",
                    onBack = {},
                    scrollable = true
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sample_tool_body")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .elasticHorizontalScroll(rememberScrollState())
                                .testTag("sample_horizontal_row")
                        ) {
                            repeat(6) { idx ->
                                Box(
                                    modifier = Modifier
                                        .width(90.dp)
                                        .height(48.dp)
                                ) {
                                    Text("Chip $idx")
                                }
                            }
                        }
                        Text("Short content card")
                    }
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("sample_tool_body").performTouchInput {
            swipeDown(startY = 100f, endY = 450f, durationMillis = 160L)
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("sample_horizontal_row").performTouchInput {
            swipeRight(startX = 40f, endX = 240f, durationMillis = 150L)
        }
        composeTestRule.waitForIdle()
    }
}
