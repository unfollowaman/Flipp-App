package com.example

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class QuickMenuSheetGestureAndAccessibilityTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun quickMenuAnimatesUpFromBottomWhenOpened() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp()
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithTag("header_menu_button").performClick()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(32)

        val earlyTop = composeTestRule
            .onNodeWithTag("quick_menu_sheet")
            .fetchSemanticsNode()
            .boundsInRoot
            .top

        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        val settledTop = composeTestRule
            .onNodeWithTag("quick_menu_sheet")
            .fetchSemanticsNode()
            .boundsInRoot
            .top

        assertTrue(
            "Expected quick menu sheet to animate up from below (earlyTop=$earlyTop, settledTop=$settledTop)",
            earlyTop > settledTop + 10f
        )
    }

    @Test
    fun swipingDownOnSheetClosesQuickMenu() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp()
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("header_menu_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("quick_menu_sheet").assertExists()

        composeTestRule.onNodeWithTag("quick_menu_sheet").performTouchInput {
            swipeDown(startY = top + 16f, endY = bottom, durationMillis = 220)
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("quick_menu_sheet").assertDoesNotExist()
    }

    @Test
    fun swipingDownOnActionRowClosesQuickMenuWithoutTriggeringClick() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp()
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("header_menu_button").performClick()
        composeTestRule.waitForIdle()

        val sheetNode = composeTestRule.onNodeWithTag("quick_menu_sheet").fetchSemanticsNode()
        val rowNode = composeTestRule.onNodeWithTag("quick_menu_pdf_scanner").fetchSemanticsNode()
        val dragStartY = rowNode.boundsInRoot.center.y
        val dragEndY = sheetNode.boundsInRoot.bottom

        composeTestRule.onNodeWithTag("quick_menu_sheet").performTouchInput {
            val localStartY = dragStartY - sheetNode.boundsInRoot.top
            val localEndY = dragEndY - sheetNode.boundsInRoot.top
            swipeDown(
                startY = localStartY,
                endY = localEndY,
                durationMillis = 180
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("quick_menu_sheet").assertDoesNotExist()
        composeTestRule.onNodeWithTag("pdf_scanner_root").assertDoesNotExist()
    }

    @Test
    fun smallDragBelowThresholdSpringsBackOpen() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp()
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("header_menu_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("quick_menu_sheet").performTouchInput {
            swipe(
                start = Offset(centerX, top + 20f),
                end = Offset(centerX, top + 55f),
                durationMillis = 400
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("quick_menu_sheet").assertExists()
    }

    @Test
    fun quickMenuPreservesAndEnhancesAccessibilitySemantics() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp()
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("header_menu_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("quick_menu_sheet")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Quick menu"))
            .assert(
                SemanticsMatcher("Has Close menu custom accessibility action") { node ->
                    node.config.getOrElse(SemanticsActions.CustomActions) { emptyList() }
                        .any { it.label == "Close menu" }
                }
            )

        composeTestRule.onNodeWithTag("quick_menu_drag_handle")
            .assert(hasContentDescription("Sheet drag handle, swipe down to close"))

        composeTestRule.onNodeWithText("Quick Jump")
            .assert(isHeading())

        listOf(
            "quick_menu_pdf_scanner",
            "quick_menu_all_tools",
            "quick_menu_files",
            "quick_menu_images_pdf",
            "quick_menu_settings"
        ).forEach { tag ->
            composeTestRule.onNodeWithTag(tag)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
                .assertHeightIsAtLeast(48.dp)
        }

        // Tapping outside on scrim continues to dismiss
        composeTestRule.onNodeWithTag("quick_menu_sheet_scrim").performTouchInput {
            down(Offset(centerX, 24f))
            up()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("quick_menu_sheet").assertDoesNotExist()
    }

    @Test
    fun tappingWhitespaceInsideSheetDoesNotDismissAndReopeningAfterSwipeAnimatesCleanly() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp()
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("header_menu_button").performClick()
        composeTestRule.waitForIdle()

        // Tap near top-center of sheet (non-interactive whitespace next to drag handle)
        composeTestRule.onNodeWithTag("quick_menu_sheet").performTouchInput {
            down(Offset(centerX, 20f))
            up()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("quick_menu_sheet").assertExists()

        // Dismiss via swipe-down on the menu
        composeTestRule.onNodeWithTag("quick_menu_sheet").performTouchInput {
            swipeDown(startY = top + 20f, endY = bottom, durationMillis = 160)
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("quick_menu_sheet").assertDoesNotExist()

        // Re-open and verify upward animation still plays cleanly from below
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithTag("header_menu_button").performClick()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(32)

        val reopenEarlyTop = composeTestRule
            .onNodeWithTag("quick_menu_sheet")
            .fetchSemanticsNode()
            .boundsInRoot
            .top

        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        val reopenSettledTop = composeTestRule
            .onNodeWithTag("quick_menu_sheet")
            .fetchSemanticsNode()
            .boundsInRoot
            .top

        assertTrue(
            "Expected re-opened quick menu sheet to animate up from below (earlyTop=$reopenEarlyTop, settledTop=$reopenSettledTop)",
            reopenEarlyTop > reopenSettledTop + 10f
        )
    }
}
