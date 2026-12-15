package com.example

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScratchArtifactStateTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun leavingTheOwningCompositionClosesItsScratchArtifact() {
        val cacheDir = File(System.getProperty("java.io.tmpdir"), "flipp-dispose-${UUID.randomUUID()}")
            .apply { mkdirs() }
        val artifact = ScratchFileManager.createArtifact(cacheDir, "screen_", ".pdf") { _, file ->
            file.writeText("result")
        }
        val file = artifact.file
        val visible = mutableStateOf(true)

        composeTestRule.setContent {
            if (visible.value) {
                rememberScratchArtifactState(artifact)
            }
        }
        composeTestRule.runOnIdle { visible.value = false }
        composeTestRule.waitForIdle()

        assertFalse(file.exists())
    }

    @Test
    fun resultArrivingAfterCompositionDisposalIsClosedImmediately() {
        val cacheDir = File(System.getProperty("java.io.tmpdir"), "flipp-late-${UUID.randomUUID()}")
            .apply { mkdirs() }
        val state = ScratchArtifactState(null)
        state.dispose()
        val artifact = ScratchFileManager.createArtifact(cacheDir, "late_", ".pdf") { _, file ->
            file.writeText("late result")
        }

        state.value = artifact

        assertFalse(artifact.file.exists())
        assertFalse(state.isAvailable)
    }

    @Test
    fun artifactRemainsReadableAcrossRepeatedExportsUntilResetOrDisposed() {
        val cacheDir = File(System.getProperty("java.io.tmpdir"), "flipp-repeat-${UUID.randomUUID()}")
            .apply { mkdirs() }
        val state = ScratchArtifactState(null)
        val artifact = ScratchFileManager.createArtifact(cacheDir, "repeat_", ".pdf") { _, file ->
            file.writeText("export-payload")
        }

        state.value = artifact
        org.junit.Assert.assertTrue(state.isAvailable)

        val firstRead = state.value?.openInputStream()?.use { it.readBytes().decodeToString() }
        val secondRead = state.value?.openInputStream()?.use { it.readBytes().decodeToString() }
        org.junit.Assert.assertEquals("export-payload", firstRead)
        org.junit.Assert.assertEquals("export-payload", secondRead)

        state.value = null
        assertFalse(state.isAvailable)
        assertFalse(artifact.file.exists())
    }
}
