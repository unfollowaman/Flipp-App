package com.example

import android.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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
}
