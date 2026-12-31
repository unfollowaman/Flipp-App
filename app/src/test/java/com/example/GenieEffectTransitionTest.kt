package com.example

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import com.example.navigation.FlippNavigationViewModel
import com.example.navigation.GenieAnchorRegistry
import com.example.navigation.GenieMeshSolver
import com.example.navigation.GenieRect
import com.example.screens.RootTab
import com.example.ui.theme.CandyYellow
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class GenieEffectTransitionTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @After
    fun restoreAnimatorScale() {
        runCatching {
            Settings.Global.putFloat(
                composeTestRule.activity.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        }
    }

    // -------------------------------------------------------------------------
    // 1. Pure S-Curve Mesh Physics Solver Invariants
    // -------------------------------------------------------------------------

    @Test
    fun suctionMesh_atProgressZero_isExactFullViewportRectangle() {
        val w = 1080f
        val h = 2400f
        val nozzle = GenieRect(left = 44f, top = 110f, right = 160f, bottom = 226f)
        val verts = GenieMeshSolver.computeSuctionMesh(w, h, nozzle, rawProgress = 0f)
        val cols = GenieMeshSolver.DEFAULT_COLS
        val rows = GenieMeshSolver.DEFAULT_ROWS
        val stride = (cols + 1) * 2

        assertEquals(0f, verts[0], 0.01f)
        assertEquals(0f, verts[1], 0.01f)
        assertEquals(w, verts[cols * 2], 0.01f)
        assertEquals(0f, verts[cols * 2 + 1], 0.01f)
        assertEquals(0f, verts[rows * stride], 0.01f)
        assertEquals(h, verts[rows * stride + 1], 0.01f)
        assertEquals(w, verts[rows * stride + cols * 2], 0.01f)
        assertEquals(h, verts[rows * stride + cols * 2 + 1], 0.01f)
    }

    @Test
    fun suctionMesh_twoStageMotion_pinchesTopFunnelFirstThenAcceleratesDownwardSlide() {
        val w = 1080f
        val h = 2400f
        val nozzle = GenieRect(left = 44f, top = 110f, right = 160f, bottom = 226f)
        val cols = GenieMeshSolver.DEFAULT_COLS
        val rows = GenieMeshSolver.DEFAULT_ROWS
        val stride = (cols + 1) * 2

        // At p = 0.25 (Stage 1), trailing nozzle edge is heavily pinched while leading bottom stays nearly full width
        val stage1Verts = GenieMeshSolver.computeSuctionMesh(w, h, nozzle, rawProgress = 0.25f)
        val nozzleRow = (nozzle.centerY / h * rows).toInt().coerceIn(0, rows)
        val nozzleRowWidth = stage1Verts[nozzleRow * stride + cols * 2] - stage1Verts[nozzleRow * stride]
        val bottomRowWidth = stage1Verts[rows * stride + cols * 2] - stage1Verts[rows * stride]
        val bottomY = stage1Verts[rows * stride + 1]

        assertTrue(
            "Stage 1 must pinch nozzle row tightly (< 220px), was $nozzleRowWidth",
            nozzleRowWidth < 220f
        )
        assertTrue(
            "Stage 1 must keep leading bottom edge wide (> 1000px), was $bottomRowWidth",
            bottomRowWidth > 1000f
        )
        assertTrue(
            "Stage 1 bottom Y must stay near full screen height (> 95% of $h), was $bottomY",
            bottomY > h * 0.95f
        )

        // Verify funnel profile widens smoothly along vertical rows below nozzle (S-curve envelope)
        var prevWidth = nozzleRowWidth
        for (r in nozzleRow..rows) {
            val rowW = stage1Verts[r * stride + cols * 2] - stage1Verts[r * stride]
            assertTrue(
                "Cross-section width must expand smoothly below nozzle at row $r ($rowW < $prevWidth)",
                rowW + 0.01f >= prevWidth
            )
            prevWidth = rowW
        }

        // Stage 2 slide curve must exhibit vacuum acceleration (delta in second half > first half)
        val slideEarly = GenieMeshSolver.exitSlideFraction(0.35f) - GenieMeshSolver.exitSlideFraction(0.14f)
        val slideLate = GenieMeshSolver.exitSlideFraction(0.95f) - GenieMeshSolver.exitSlideFraction(0.74f)
        assertTrue(
            "Vacuum slide should accelerate toward nozzle (early=$slideEarly, late=$slideLate)",
            slideLate > slideEarly
        )
    }

    @Test
    fun suctionMesh_atProgressOne_convergesCleanlyIntoBackButtonNozzleWithoutFolding() {
        // Use centered tablet-like viewport where back button is inset far from left screen edge
        val w = 2200f
        val h = 1800f
        val centeredTabletNozzle = GenieRect(left = 540f, top = 80f, right = 656f, bottom = 196f)
        val cols = GenieMeshSolver.DEFAULT_COLS
        val rows = GenieMeshSolver.DEFAULT_ROWS
        val stride = (cols + 1) * 2

        listOf(0f, 0.12f, 0.28f, 0.48f, 0.68f, 0.85f, 1f).forEach { p ->
            val verts = GenieMeshSolver.computeSuctionMesh(w, h, centeredTabletNozzle, rawProgress = p)
            verts.forEach { value ->
                assertFalse("Vertex coordinate must be finite at p=$p", value.isNaN() || value.isInfinite())
            }
            for (c in 0..cols) {
                for (r in 0 until rows) {
                    val yCurr = verts[r * stride + c * 2 + 1]
                    val yNext = verts[(r + 1) * stride + c * 2 + 1]
                    assertTrue(
                        "Mesh Y must remain monotonic non-decreasing at p=$p, row=$r, col=$c ($yNext < $yCurr)",
                        yNext + 0.01f >= yCurr
                    )
                }
            }
        }

        val endVerts = GenieMeshSolver.computeSuctionMesh(w, h, centeredTabletNozzle, rawProgress = 1f)
        for (i in endVerts.indices step 2) {
            val x = endVerts[i]
            val y = endVerts[i + 1]
            assertTrue(
                "Final x=$x must converge inside nozzle bounds [${centeredTabletNozzle.left}, ${centeredTabletNozzle.right}]",
                x in centeredTabletNozzle.left..centeredTabletNozzle.right
            )
            assertEquals("Final y must settle at nozzle centerY", centeredTabletNozzle.centerY, y, 0.5f)
        }
    }

    @Test
    fun suctionMesh_crossRowBowing_pullsNozzleSideColumnsAheadOfFarEdge() {
        val w = 1080f
        val h = 2400f
        val topLeftNozzle = GenieRect(left = 44f, top = 110f, right = 160f, bottom = 226f)
        val cols = GenieMeshSolver.DEFAULT_COLS
        val rows = GenieMeshSolver.DEFAULT_ROWS
        val stride = (cols + 1) * 2

        val midVerts = GenieMeshSolver.computeSuctionMesh(w, h, topLeftNozzle, rawProgress = 0.55f)
        val sampleRow = (rows * 0.72f).toInt()
        val nozzleSideY = midVerts[sampleRow * stride + 1]
        val farSideY = midVerts[sampleRow * stride + cols * 2 + 1]

        assertTrue(
            "Nozzle-side column must lead upward ahead of far edge (nozzleY=$nozzleSideY, farY=$farSideY)",
            nozzleSideY < farSideY - 8f
        )
    }

    @Test
    fun reverseEmergenceMesh_shootsOutOfCardBoundsAndSettlesFlatAtProgressOne() {
        val w = 1080f
        val h = 2400f
        val cardOrigin = GenieRect(left = 556f, top = 820f, right = 1032f, bottom = 1020f)
        val cols = GenieMeshSolver.DEFAULT_COLS
        val rows = GenieMeshSolver.DEFAULT_ROWS
        val stride = (cols + 1) * 2

        val startVerts = GenieMeshSolver.computeReverseEmergenceMesh(w, h, cardOrigin, rawProgress = 0f)
        for (i in startVerts.indices step 2) {
            assertTrue(
                "Start x=${startVerts[i]} must originate inside card horizontal span",
                startVerts[i] in cardOrigin.left..cardOrigin.right
            )
            assertEquals(cardOrigin.centerY, startVerts[i + 1], 0.5f)
        }

        // Mid-emergence: vertical shoot outpaces width uncurl while maintaining monotonic rows in every column
        assertTrue(
            GenieMeshSolver.enterVerticalExpandFraction(0.35f) >
                GenieMeshSolver.enterWidthUncurlFraction(0.35f)
        )
        listOf(0.18f, 0.35f, 0.62f, 0.88f).forEach { p ->
            val midVerts = GenieMeshSolver.computeReverseEmergenceMesh(w, h, cardOrigin, rawProgress = p)
            for (c in 0..cols) {
                for (r in 0 until rows) {
                    assertTrue(
                        "Reverse Y must stay monotonic at p=$p row=$r col=$c",
                        midVerts[(r + 1) * stride + c * 2 + 1] + 0.01f >= midVerts[r * stride + c * 2 + 1]
                    )
                }
            }
        }

        // Completion: settles cleanly into flat full viewport rectangle
        val endVerts = GenieMeshSolver.computeReverseEmergenceMesh(w, h, cardOrigin, rawProgress = 1f)
        assertEquals(0f, endVerts[0], 0.01f)
        assertEquals(0f, endVerts[1], 0.01f)
        assertEquals(w, endVerts[cols * 2], 0.01f)
        assertEquals(0f, endVerts[cols * 2 + 1], 0.01f)
        assertEquals(0f, endVerts[rows * stride], 0.01f)
        assertEquals(h, endVerts[rows * stride + 1], 0.01f)
        assertEquals(w, endVerts[rows * stride + cols * 2], 0.01f)
        assertEquals(h, endVerts[rows * stride + cols * 2 + 1], 0.01f)
    }

    @Test
    fun foldShadingColors_transparentWhenFlat_andSoftlyDarkensPinchedEdgesMidWarp() {
        val w = 1080f
        val h = 2400f
        val nozzle = GenieRect(left = 44f, top = 110f, right = 160f, bottom = 226f)
        val cols = GenieMeshSolver.DEFAULT_COLS
        val rows = GenieMeshSolver.DEFAULT_ROWS
        val indices = GenieMeshSolver.computeTriangleIndices(cols, rows)
        assertEquals(cols * rows * 6, indices.size)
        val maxVertIndex = GenieMeshSolver.vertexCount(cols, rows) - 1
        assertTrue(indices.all { it.toInt() in 0..maxVertIndex })

        // Flat initial state -> shading colors stay completely transparent
        val flatVerts = GenieMeshSolver.computeSuctionMesh(w, h, nozzle, rawProgress = 0f)
        val flatColors = GenieMeshSolver.computeFoldShadingColors(
            verts = flatVerts,
            viewportWidth = w,
            rawProgress = 0f,
            direction = com.example.navigation.GenieDirection.SUCTION_TO_BACK_BUTTON,
            isDarkTheme = false
        )
        assertTrue(flatColors.all { android.graphics.Color.alpha(it) == 0 })

        // Mid-warp pinched funnel -> outer rim edge alpha > spine alpha, and capped softly
        val midVerts = GenieMeshSolver.computeSuctionMesh(w, h, nozzle, rawProgress = 0.42f)
        val midColorsLight = GenieMeshSolver.computeFoldShadingColors(
            verts = midVerts,
            viewportWidth = w,
            rawProgress = 0.42f,
            direction = com.example.navigation.GenieDirection.SUCTION_TO_BACK_BUTTON,
            isDarkTheme = false
        )
        val midRow = rows / 2
        val rowColorOffset = midRow * (cols + 1)
        val leftRimAlpha = android.graphics.Color.alpha(midColorsLight[rowColorOffset])
        val centerSpineColor = midColorsLight[rowColorOffset + cols / 2]
        val rightRimAlpha = android.graphics.Color.alpha(midColorsLight[rowColorOffset + cols])

        assertTrue("Left rim fold shading should be subtly darker than flat zero", leftRimAlpha in 8..90)
        assertEquals(leftRimAlpha, rightRimAlpha)
        assertTrue("Soft fold shading must stay subtle (< 100 alpha)", leftRimAlpha < 100)
        assertTrue(
            "Spine highlight should stay brighter or lighter than curved edge rim",
            android.graphics.Color.red(centerSpineColor) >= android.graphics.Color.red(midColorsLight[rowColorOffset])
        )
    }

    @Test
    fun matchedCornerAndThroatBlend_progressSmoothlyBetweenCardScreenAndCircularNozzle() {
        val cardRadiusPx = 48f
        val backNozzle = GenieRect(left = 44f, top = 110f, right = 176f, bottom = 242f) // radius = 66px

        // Reverse Genie starts at card's rounded-rect radius and settles at sharp full-bleed corners
        val enterStartCorner = GenieMeshSolver.computeEnvelopeCornerRadiusPx(
            direction = com.example.navigation.GenieDirection.EMERGE_FROM_CARD,
            rawProgress = 0f,
            anchorRect = backNozzle,
            cardCornerRadiusPx = cardRadiusPx
        )
        val enterEndCorner = GenieMeshSolver.computeEnvelopeCornerRadiusPx(
            direction = com.example.navigation.GenieDirection.EMERGE_FROM_CARD,
            rawProgress = 1f,
            anchorRect = backNozzle,
            cardCornerRadiusPx = cardRadiusPx
        )
        assertEquals(cardRadiusPx, enterStartCorner, 0.01f)
        assertEquals(0f, enterEndCorner, 0.01f)

        // Forward Genie starts flat (0) and converges smoothly to circular nozzle radius (width / 2 = 66)
        val exitStartCorner = GenieMeshSolver.computeEnvelopeCornerRadiusPx(
            direction = com.example.navigation.GenieDirection.SUCTION_TO_BACK_BUTTON,
            rawProgress = 0f,
            anchorRect = backNozzle,
            cardCornerRadiusPx = cardRadiusPx
        )
        val exitEndCorner = GenieMeshSolver.computeEnvelopeCornerRadiusPx(
            direction = com.example.navigation.GenieDirection.SUCTION_TO_BACK_BUTTON,
            rawProgress = 1f,
            anchorRect = backNozzle,
            cardCornerRadiusPx = cardRadiusPx
        )
        assertEquals(0f, exitStartCorner, 0.01f)
        assertEquals(66f, exitEndCorner, 0.01f)

        // Circular throat clip stays unobstructed early on (p <= 0.14) and locks firmly by Stage 2 (p >= 0.50)
        assertEquals(0f, GenieMeshSolver.computeNozzleThroatBlend(0.10f), 0.001f)
        assertTrue(GenieMeshSolver.computeNozzleThroatBlend(0.32f) in 0.25f..0.75f)
        assertEquals(1f, GenieMeshSolver.computeNozzleThroatBlend(0.55f), 0.001f)
    }


    // -------------------------------------------------------------------------
    // 2. Anchor Registry Lifecycle Tests
    // -------------------------------------------------------------------------

    @Test
    fun anchorRegistry_managesOneShotCardOriginsAndTokenScopedBackButtons() {
        val registry = GenieAnchorRegistry()
        val compressRect = GenieRect(40f, 500f, 500f, 700f)
        registry.updateCardBounds("compress_pdf", compressRect)
        registry.armCardLaunch("compress_pdf")
        assertEquals("compress_pdf", registry.popEvent?.first)
        val firstPopToken = registry.popEvent?.second ?: 0
        assertTrue(firstPopToken > 0)

        // Mismatched tool key returns null and clears the one-shot launch
        assertNull(registry.consumeArmedCardOrigin("merge_pdf"))
        assertNull(registry.consumeArmedCardOrigin("compress_pdf"))

        registry.armCardLaunch("compress_pdf", CandyYellow)
        assertTrue((registry.popEvent?.second ?: 0) > firstPopToken)
        val consumed = registry.consumeArmedCardLaunch("compress_pdf")
        assertNotNull(consumed)
        assertEquals(compressRect, consumed?.rect)
        assertEquals(CandyYellow, consumed?.seedSurfaceColor)
        assertNull(registry.consumeArmedCardOrigin("compress_pdf"))

        // Token-scoped back button tracking: disposing older owner must not clear newer owner's bounds
        val owner1 = registry.allocateBackOwnerId()
        val owner2 = registry.allocateBackOwnerId()
        val btn1 = GenieRect(20f, 40f, 108f, 128f)
        val btn2 = GenieRect(200f, 40f, 288f, 128f)

        registry.updateBackButtonBounds(owner1, btn1)
        registry.updateBackButtonBounds(owner2, btn2)
        registry.releaseBackButtonBounds(owner1)
        assertEquals(btn2, registry.backButtonBounds)

        registry.releaseBackButtonBounds(owner2)
        assertNull(registry.backButtonBounds)
    }

    // -------------------------------------------------------------------------
    // 3. End-to-End Compose UI Genie & Reverse Genie Integration Tests
    // -------------------------------------------------------------------------

    @Test
    fun tappingHomeCard_runsReverseGenieOverLiveHome_andBackButtonSucksIntoBackButton() {
        val navVm = FlippNavigationViewModel(SavedStateHandle())
        val sessionVm = ToolSessionViewModel(SavedStateHandle())

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp(
                    navViewModel = navVm,
                    toolSessionViewModel = sessionVm
                )
            }
        }
        composeTestRule.waitForIdle()

        // Pause autoAdvance to inspect mid-transition frames
        composeTestRule.mainClock.autoAdvance = false

        composeTestRule.onNodeWithTag("tool_card_compress_pdf").performClick()
        // Frame 1 captures DetailDestinationContent into GraphicsLayer; Frame 2 starts 380ms Animatable
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(140L)

        composeTestRule.onNodeWithTag("genie_reverse_overlay").assertExists()
        // Live Home backdrop must remain visible behind the warping Reverse Genie plume
        composeTestRule.onNodeWithText("One App.").assertExists()

        // Complete the 380ms Reverse Genie animation cleanly
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("genie_reverse_overlay").assertDoesNotExist()
        composeTestRule.onNodeWithTag("tool_back_button").assertExists()

        // Now exit via the top-left Back button -> Forward Genie suction over live Home screen
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithTag("tool_back_button").performClick()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(140L)

        composeTestRule.onNodeWithTag("genie_suction_overlay").assertExists()
        composeTestRule.onNodeWithText("One App.").assertExists()

        // Complete the 380ms Forward Genie animation and verify Candy Lavender nozzle gulp ripple fires
        composeTestRule.mainClock.advanceTimeBy(260L)
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.onNodeWithTag("genie_suction_overlay").assertDoesNotExist()
        composeTestRule.onNodeWithTag("genie_nozzle_gulp_overlay").assertExists()

        // Let the 230ms nozzle gulp ripple finish and self-clear
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("genie_nozzle_gulp_overlay").assertDoesNotExist()
        composeTestRule.onNodeWithTag("genie_suction_overlay").assertDoesNotExist()
        composeTestRule.onNodeWithText("One App.").assertExists()
        assertNull(navVm.uiState.value.currentDetail)
    }

    @Test
    fun activeWorkConfirmationGuard_waitsForConfirmBeforeLaunchingForwardGenie() {
        val navVm = FlippNavigationViewModel(SavedStateHandle())
        val sessionVm = ToolSessionViewModel(SavedStateHandle())
        val releaseWork = CompletableDeferred<Unit>()

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp(
                    navViewModel = navVm,
                    toolSessionViewModel = sessionVm
                )
            }
        }
        composeTestRule.waitForIdle()

        // Switch to Tools tab and tap Merge PDFs card
        composeTestRule.onNodeWithTag("bottom_nav_tools").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("directory_tool_merge_pdf").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tool_back_button").assertExists()

        val host = sessionVm.workflowHost("merge_pdf")
        host.stage = 3
        host.launchWork(Dispatchers.Default) {
            releaseWork.await()
        }

        // Tap top-left Back button while active work is running -> must prompt BEFORE suction starts
        composeTestRule.onNodeWithTag("tool_back_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("cancel_active_work_dialog").assertExists()
        composeTestRule.onNodeWithTag("genie_suction_overlay").assertDoesNotExist()

        // Confirming cancellation triggers Forward Genie suction cleanly back to Tools screen
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithTag("confirm_cancel_work_button").performClick()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(140L)

        composeTestRule.onNodeWithTag("genie_suction_overlay").assertExists()
        composeTestRule.onNodeWithText("All 17 Tools").assertExists()

        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()
        releaseWork.complete(Unit)

        composeTestRule.onNodeWithTag("genie_suction_overlay").assertDoesNotExist()
        composeTestRule.onNodeWithText("All 17 Tools").assertExists()
        assertEquals(RootTab.TOOLS, navVm.uiState.value.selectedTab)
        assertNull(navVm.uiState.value.currentDetail)
    }

    @Test
    fun reducedMotionPreference_skipsGenieMeshOverlayAndSnapsCleanly() {
        Settings.Global.putFloat(
            composeTestRule.activity.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f
        )

        val navVm = FlippNavigationViewModel(SavedStateHandle())
        val sessionVm = ToolSessionViewModel(SavedStateHandle())

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp(
                    navViewModel = navVm,
                    toolSessionViewModel = sessionVm
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithTag("tool_card_compress_pdf").performClick()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.onNodeWithTag("genie_reverse_overlay").assertDoesNotExist()

        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tool_back_button").assertExists()

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithTag("tool_back_button").performClick()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.onNodeWithTag("genie_suction_overlay").assertDoesNotExist()

        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()
        assertNotNull(composeTestRule.onNodeWithText("One App."))
        assertNull(navVm.uiState.value.currentDetail)
    }

    @Test
    @Config(qualifiers = "w840dp-h1000dp-xhdpi")
    fun tabletCenteredLayout_tracksInsetBackButtonCoordinates_andCompletesGenieCleanly() {
        val navVm = FlippNavigationViewModel(SavedStateHandle())
        val sessionVm = ToolSessionViewModel(SavedStateHandle())

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp(
                    navViewModel = navVm,
                    toolSessionViewModel = sessionVm
                )
            }
        }
        composeTestRule.waitForIdle()

        // Open Compress PDF from Home quick-access card on tablet width -> Reverse Genie
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithTag("tool_card_compress_pdf").performClick()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(120L)
        composeTestRule.onNodeWithTag("genie_reverse_overlay").assertExists()

        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        // Verify centered 600dp tool_back_button sits significantly inset from screen x = 0
        val backBounds = composeTestRule.onNodeWithTag("tool_back_button")
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(
            "On 840dp tablet, centered 600dp top-left back button must be inset from edge (left=${backBounds.left})",
            backBounds.left > 120f
        )

        // Exit via top-left Back button -> Forward Genie sucks into those centered coordinates
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithTag("tool_back_button").performClick()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(120L)
        composeTestRule.onNodeWithTag("genie_suction_overlay").assertExists()

        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("One App.").assertExists()
        assertNull(navVm.uiState.value.currentDetail)
    }

    @Test
    fun scannerBackButton_triggersForwardGenieExitWhenReturningToShell() {
        val navVm = FlippNavigationViewModel(SavedStateHandle())
        val sessionVm = ToolSessionViewModel(SavedStateHandle())

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp(
                    navViewModel = navVm,
                    toolSessionViewModel = sessionVm
                )
            }
        }
        composeTestRule.waitForIdle()

        // Navigate to Tools tab, surface PDF Scanner card, and tap it -> Reverse Genie
        composeTestRule.onNodeWithTag("bottom_nav_tools").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tools_search_input").performTextInput("scanner")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("directory_tool_pdf_scanner").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("scanner_back_button").assertExists()

        // Tapping top-left scanner_back_button exits scanner via Forward Genie over live Tools screen
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithTag("scanner_back_button").performClick()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(120L)

        composeTestRule.onNodeWithTag("genie_suction_overlay").assertExists()
        composeTestRule.onNodeWithText("All 17 Tools").assertExists()

        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("genie_suction_overlay").assertDoesNotExist()
        assertNull(navVm.uiState.value.currentDetail)
        assertEquals(RootTab.TOOLS, navVm.uiState.value.selectedTab)
    }

    @Test
    fun midFlightInterruption_reversesReverseGenieSmoothlyOnBack_andDrainsExitOnRapidCardTap() {
        val navVm = FlippNavigationViewModel(SavedStateHandle())
        val sessionVm = ToolSessionViewModel(SavedStateHandle())

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp(
                    navViewModel = navVm,
                    toolSessionViewModel = sessionVm
                )
            }
        }
        composeTestRule.waitForIdle()

        // 1. Interrupt Reverse Genie mid-flight via Back -> smoothly reverses into tapped card
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithTag("tool_card_compress_pdf").performClick()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(150L)

        composeTestRule.onNodeWithTag("genie_reverse_overlay").assertExists()

        composeTestRule.runOnUiThread {
            composeTestRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(40L)

        // Overlay seamlessly switched into smooth reversal while restoring Home shell immediately
        composeTestRule.onNodeWithTag("genie_reverse_overlay").assertDoesNotExist()
        composeTestRule.onNodeWithTag("genie_suction_overlay").assertExists()
        composeTestRule.onNodeWithText("One App.").assertExists()
        assertNull(navVm.uiState.value.currentDetail)

        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("genie_suction_overlay").assertDoesNotExist()

        // 2. Open Compress PDF cleanly, exit via Back, and tap Merge PDFs mid-exit
        composeTestRule.onNodeWithTag("tool_card_compress_pdf").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tool_back_button").assertExists()

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithTag("tool_back_button").performClick()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(110L)
        composeTestRule.onNodeWithTag("genie_suction_overlay").assertExists()

        // Rapidly tap another tool card while Forward Genie is still draining into top-left nozzle
        composeTestRule.onNodeWithTag("tool_card_merge_pdf").performClick()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(40L)

        // Both the fast-draining suction tail and the newly emerging card coexist without cutting off
        composeTestRule.onNodeWithTag("genie_draining_overlay").assertExists()
        composeTestRule.onNodeWithTag("genie_reverse_overlay").assertExists()

        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("genie_draining_overlay").assertDoesNotExist()
        composeTestRule.onNodeWithTag("genie_reverse_overlay").assertDoesNotExist()
        assertEquals("merge_pdf", navVm.uiState.value.currentToolKey)
    }
}
