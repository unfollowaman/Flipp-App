package com.example

import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import com.example.navigation.FlippDestination
import com.example.navigation.FlippNavigationViewModel
import com.example.navigation.NavigationDirection
import com.example.screens.RootTab
import com.example.screens.SessionInspectedFile
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class NavigationAndLifecycleArchitectureTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun navigationViewModel_managesStackDeduplicationBackOrderAndClearedTools() {
        val savedStateHandle = SavedStateHandle()
        val navVm = FlippNavigationViewModel(savedStateHandle)

        assertEquals(RootTab.HOME, navVm.uiState.value.selectedTab)
        assertFalse(navVm.uiState.value.canNavigateBack)

        navVm.selectTab(RootTab.TOOLS)
        assertEquals(RootTab.TOOLS, navVm.uiState.value.selectedTab)
        assertEquals(NavigationDirection.TAB_SWITCH, navVm.uiState.value.lastDirection)
        assertTrue(navVm.uiState.value.canNavigateBack)

        navVm.openTool("compress_pdf")
        navVm.openTool("compress_pdf") // rapid double-tap deduplication
        assertEquals(listOf(FlippDestination.Tool("compress_pdf")), navVm.uiState.value.detailStack)
        assertEquals("compress_pdf", navVm.uiState.value.currentToolKey)
        assertEquals(NavigationDirection.FORWARD, navVm.uiState.value.lastDirection)

        // Unknown keys are ignored without corrupting the stack
        navVm.openTool("nonexistent_tool_key")
        assertEquals(listOf(FlippDestination.Tool("compress_pdf")), navVm.uiState.value.detailStack)

        // Push a second destination and pop once -> receives popped tool key
        navVm.openTool(FlippDestination.KEY_OPEN_SOURCE_LICENSES)
        assertEquals(2, navVm.uiState.value.detailStack.size)

        val closedKeys = mutableListOf<String>()
        assertTrue(navVm.navigateBack { closedKeys += it })
        assertEquals(listOf(FlippDestination.KEY_OPEN_SOURCE_LICENSES), closedKeys)
        assertEquals("compress_pdf", navVm.uiState.value.currentToolKey)
        assertEquals(NavigationDirection.BACK, navVm.uiState.value.lastDirection)

        // Selecting another tab clears active detail stack tools cleanly
        val clearedByTabSwitch = mutableListOf<String>()
        navVm.selectTab(RootTab.SETTINGS) { clearedByTabSwitch += it }
        assertEquals(listOf("compress_pdf"), clearedByTabSwitch)
        assertTrue(navVm.uiState.value.detailStack.isEmpty())
        assertEquals(RootTab.SETTINGS, navVm.uiState.value.selectedTab)

        // Quick menu intercepts Back before returning from SETTINGS to HOME
        navVm.openQuickMenu()
        assertTrue(navVm.uiState.value.isQuickMenuVisible)
        assertTrue(navVm.navigateBack())
        assertFalse(navVm.uiState.value.isQuickMenuVisible)
        assertEquals(RootTab.SETTINGS, navVm.uiState.value.selectedTab)

        // Navigating back from non-HOME root tab returns to HOME
        assertTrue(navVm.navigateBack())
        assertEquals(RootTab.HOME, navVm.uiState.value.selectedTab)

        // Navigating back on HOME with empty stack returns false to allow system exit
        assertFalse(navVm.navigateBack())
    }

    @Test
    fun navigationViewModel_persistsAndRestoresStateViaSavedStateHandle() {
        val handle = SavedStateHandle()
        val firstVm = FlippNavigationViewModel(handle)
        firstVm.selectTab(RootTab.FILES)
        firstVm.openTool("merge_pdf")
        firstVm.openTool("pdf_scanner")

        val restoredVm = FlippNavigationViewModel(handle)
        assertEquals(RootTab.FILES, restoredVm.uiState.value.selectedTab)
        assertEquals(
            listOf(FlippDestination.Tool("merge_pdf"), FlippDestination.Tool("pdf_scanner")),
            restoredVm.uiState.value.detailStack
        )
        assertFalse(restoredVm.uiState.value.isQuickMenuVisible)
    }

    @Test
    fun toolSessionViewModel_persistsSessionFileMetadataOnly_andReconcilesInterruptedStage3() {
        val handle = SavedStateHandle()
        val initialVm = ToolSessionViewModel(handle)
        val dummyBitmap = android.graphics.Bitmap.createBitmap(16, 16, android.graphics.Bitmap.Config.ARGB_8888)
        val sampleUri = Uri.parse("content://com.example.docs/sample.pdf")

        initialVm.addSessionFile(
            SessionInspectedFile(
                uri = sampleUri,
                name = "sample.pdf",
                sizeBytes = 4096L,
                mimeType = "application/pdf",
                pageCount = 7,
                thumbnail = dummyBitmap,
                addedAtMillis = 123456789L
            )
        )

        val initialHost = initialVm.workflowHost("pdf_word", initialStage = 1)
        initialHost.stage = 3 // Simulate mid-processing right before OS process death
        dummyBitmap.recycle()

        // Simulate process death restoration into a fresh ViewModel backed by the same SavedStateHandle
        val restoredVm = ToolSessionViewModel(handle)
        val restoredFiles = restoredVm.sessionFiles.value
        assertEquals(1, restoredFiles.size)
        assertEquals(sampleUri, restoredFiles.first().uri)
        assertEquals("sample.pdf", restoredFiles.first().name)
        assertEquals(4096L, restoredFiles.first().sizeBytes)
        assertEquals(7, restoredFiles.first().pageCount)
        assertNull("Heavy bitmaps must never be serialized into SavedStateHandle", restoredFiles.first().thumbnail)

        val restoredHost = restoredVm.workflowHost("pdf_word", initialStage = 1)
        assertTrue(restoredHost.restoredInterruptedProcessing)
        assertFalse(restoredHost.hasActiveJob)

        restoredHost.reconcileAfterRestore(
            hasSelectedInput = true,
            onInterruptedMessage = "Previous export was interrupted by the system."
        )
        assertEquals(2, restoredHost.stage)
        assertEquals("Previous export was interrupted by the system.", restoredHost.savedNotice)

        // When no input URI is selected, reconciliation returns to stage 1 (Idle)
        val handleNoInput = SavedStateHandle()
        ToolSessionViewModel(handleNoInput).workflowHost("compress_pdf").stage = 3
        val restoredNoInput = ToolSessionViewModel(handleNoInput).workflowHost("compress_pdf")
        restoredNoInput.reconcileAfterRestore(hasSelectedInput = false)
        assertEquals(1, restoredNoInput.stage)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun toolWorkflowHost_keepsInFlightWorkAliveAcrossHostRebindsAndResetsOnClearTool() = runBlocking {
        val handle = SavedStateHandle()
        val vm = ToolSessionViewModel(handle)
        val host1 = vm.workflowHost("split_pdf")
        val started = CompletableDeferred<Unit>()
        val allowFinish = CompletableDeferred<Unit>()

        vm.textState("split_pdf:range", "1-3").value = "2-4"
        vm.strokesState("split_pdf:preview").value = listOf(listOf(Offset(1f, 2f)))

        val token = host1.launchWork(Dispatchers.Default) { runToken ->
            started.complete(Unit)
            allowFinish.await()
            if (host1.isCurrentRun(runToken)) {
                host1.stage = 4
            }
        }

        started.await()
        val host2 = vm.workflowHost("split_pdf")
        assertSame(host1, host2)
        assertTrue("Active job must remain alive when UI rebinds host", host2.hasActiveJob)
        assertEquals(token, host2.currentRunToken)

        allowFinish.complete(Unit)
        // Wait briefly for IO/Default coroutine completion
        val deadline = System.currentTimeMillis() + 2000L
        while (host2.hasActiveJob && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
        assertEquals(4, host2.stage)

        vm.clearTool("split_pdf")
        assertEquals("", vm.textState("split_pdf:range").value)
        assertTrue(vm.strokesState("split_pdf:preview").value.isEmpty())
        assertEquals(1, vm.workflowHost("split_pdf").stage)
    }

    @Test
    fun mainApp_supportsUiAndDispatcherBackFromToolToTabToHome_andExposesHeadings() {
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

        // Home section heading semantics for TalkBack navigation
        composeTestRule.onNodeWithText("All Tools")
            .assert(isHeading())

        // Switch tab to Tools -> open Compress PDF -> go back via top-bar back button
        composeTestRule.onNodeWithTag("bottom_nav_tools").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("All 17 Tools").assertExists()

        composeTestRule.onNodeWithTag("directory_tool_compress_pdf").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tool_back_button").assertExists()

        composeTestRule.onNodeWithTag("tool_back_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("All 17 Tools").assertExists()

        // System/dispatcher Back on non-HOME root tab returns to HOME
        composeTestRule.runOnUiThread {
            composeTestRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("One App.").assertExists()
    }

    @Test
    fun androidManifest_enablesPredictiveBackCallback() {
        val candidates = listOf(
            File("app/src/main/AndroidManifest.xml"),
            File("src/main/AndroidManifest.xml")
        )
        val manifestFile = candidates.firstOrNull { it.exists() }
        assertNotNull("Expected AndroidManifest.xml to exist", manifestFile)
        val xmlText = manifestFile!!.readText()
        assertTrue(
            "AndroidManifest.xml must set android:enableOnBackInvokedCallback=\"true\" for Android 13+ Predictive Back",
            xmlText.contains("android:enableOnBackInvokedCallback=\"true\"")
        )
    }
}
