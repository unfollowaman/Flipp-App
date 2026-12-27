package com.example

import android.content.Context
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.screens.OpenSourceLicensesScreen
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
class OpenSourceLicensesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun settingsShowsAgplLicenseRepoLinkAndNavigatesToOpenSourceScreen() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp()
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("bottom_nav_settings").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("settings_license_badge")
            .performScrollTo()
            .assertExists()
        composeTestRule.onNodeWithTag("settings_open_source_licenses_button")
            .performScrollTo()
            .assertExists()
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        composeTestRule.onNodeWithTag("settings_source_repo_button")
            .performScrollTo()
            .assertExists()
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        composeTestRule.onNodeWithTag("settings_copy_repo_url_button")
            .performScrollTo()
            .assertExists()
            .assertHeightIsAtLeast(48.dp)

        composeTestRule.onNodeWithTag("settings_open_source_licenses_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Open-Source Licenses")
            .assert(isHeading())
        composeTestRule.onNodeWithText("Free Software Under GNU AGPL-3.0")
            .assertExists()

        // Navigate back to Settings
        composeTestRule.onNodeWithTag("tool_back_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Settings & Privacy").assertExists()
    }

    @Test
    fun openSourceLicensesScreenTabsExposeAccessibilityAndLoadBundledTexts() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                OpenSourceLicensesScreen(onBack = {})
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("licenses_tab_overview")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
            .assert(isSelected())
            .assertHeightIsAtLeast(48.dp)

        composeTestRule.onNodeWithTag("licenses_tab_agpl")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithTag("licenses_agpl_list").fetchSemanticsNodes().isNotEmpty()
        }

        composeTestRule.onNodeWithTag("licenses_agpl_list").assertExists()
        composeTestRule.onNodeWithText("GNU Affero General Public License v3.0").assertExists()

        composeTestRule.onNodeWithTag("licenses_tab_notices")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithTag("licenses_notices_list").fetchSemanticsNodes().isNotEmpty()
        }

        composeTestRule.onNodeWithTag("licenses_notices_list").assertExists()
        composeTestRule.onNodeWithText("Third-Party Notices & License Texts").assertExists()
    }

    @Test
    fun bundledRawResourcesContainCompleteAgpl3AndThirdPartyNotices() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val agpl = context.resources.openRawResource(R.raw.agpl_3_0)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        assertTrue(agpl.contains("GNU AFFERO GENERAL PUBLIC LICENSE"))
        assertTrue(agpl.contains("Version 3, 19 November 2007"))
        assertTrue(agpl.contains("END OF TERMS AND CONDITIONS"))

        val notices = context.resources.openRawResource(R.raw.third_party_notices)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        assertTrue(notices.contains("com.tom-roush:pdfbox-android:2.0.27.0"))
        assertTrue(notices.contains("org.bouncycastle:bcprov-jdk15to18:1.87"))
        assertFalse(notices.contains("itextg"))
        assertFalse(notices.contains("scprov-jdk15on"))
        assertTrue(notices.contains("androidx.camera:camera-core"))
        assertTrue(notices.contains("Bricolage Grotesque"))
        assertTrue(notices.contains("Red Hat Mono"))
        assertTrue(notices.contains("Apache License, Version 2.0"))
        assertTrue(notices.contains("SIL OPEN FONT LICENSE"))
    }
}
