package com.example

import android.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EditPdfDragRegressionTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun draggingTextNoteContinuesUninterruptedAcrossMultipleSteps() {
        val viewport = PageViewport(left = 0f, top = 0f, width = 300f, height = 400f)
        var note by mutableStateOf(
            PdfTextAnnotation(
                text = "Check Clause 4",
                position = PagePoint(0.10f, 0.10f),
                colorArgb = Color.RED,
                fontSize = 0.05f
            )
        )
        var dragStarts = 0
        var positionUpdates = 0

        composeTestRule.setContent {
            Box(modifier = Modifier.size(300.dp, 400.dp)) {
                DraggableTextNoteOverlay(
                    pageIndex = 1,
                    viewport = viewport,
                    annotation = note,
                    onDragStarted = { dragStarts++ },
                    onPositionChanged = { newPos ->
                        positionUpdates++
                        note = note.copy(position = newPos)
                    }
                )
            }
        }

        composeTestRule.onNodeWithTag("draggable_text_note").performTouchInput {
            down(center)
            // Move in multiple incremental steps to prove pointerInput is NOT restarted mid-drag
            moveBy(Offset(30f, 20f))
            moveBy(Offset(30f, 20f))
            moveBy(Offset(30f, 20f))
            moveBy(Offset(30f, 20f))
            up()
        }
        composeTestRule.waitForIdle()

        assertEquals("Continuous drag should only trigger one drag start", 1, dragStarts)
        assertTrue("Continuous drag should emit multiple updates, got $positionUpdates", positionUpdates >= 3)
        assertTrue("X position should have moved significantly right, got ${note.position.x}", note.position.x > 0.35f)
        assertTrue("Y position should have moved significantly down, got ${note.position.y}", note.position.y > 0.22f)
    }

    @Test
    fun swatchPickerRowMeetsMinimum48dpTouchTargetsAndRadioSemantics() {
        var selectedColor = Color.RED
        composeTestRule.setContent {
            com.example.ui.theme.MyApplicationTheme(darkTheme = false) {
                SwatchPickerRow(
                    label = "Pen ink",
                    swatches = listOf(
                        "Ink" to com.example.ui.theme.InkColor,
                        "Red" to androidx.compose.ui.graphics.Color(0xFFD92D20)
                    ),
                    selectedArgb = selectedColor,
                    onSelect = { selectedColor = it }
                )
            }
        }

        composeTestRule.onNodeWithTag("edit_swatch_ink")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        composeTestRule.onNodeWithTag("edit_swatch_red")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
    }

    @Test
    fun draggableTextNoteNormalizesSizeUnderElevatedFontScale() {
        val viewport = PageViewport(left = 0f, top = 0f, width = 300f, height = 400f)
        val note = PdfTextAnnotation(
            text = "Scale Safe",
            position = PagePoint(0.10f, 0.10f),
            colorArgb = Color.BLACK,
            fontSize = 0.05f
        )

        var measuredWidthAt2x = 0
        composeTestRule.setContent {
            val baseDensity = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(
                    density = baseDensity.density,
                    fontScale = 2.0f
                )
            ) {
                Box(modifier = Modifier.size(300.dp, 400.dp)) {
                    DraggableTextNoteOverlay(
                        pageIndex = 1,
                        viewport = viewport,
                        annotation = note,
                        onDragStarted = {},
                        onPositionChanged = {}
                    )
                }
            }
        }
        val bounds = composeTestRule.onNodeWithTag("draggable_text_note").fetchSemanticsNode().boundsInRoot
        measuredWidthAt2x = kotlin.math.round(bounds.width).toInt()
        assertTrue("Expected text note badge to stay compact under 2x fontScale, got width=$measuredWidthAt2x", measuredWidthAt2x < 220)
    }
}
