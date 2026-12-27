package com.example

import android.content.Context
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
class PrivacySettingsComplianceTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun settingsExposesAccessiblePrivacyPolicyReaderAndHttpsLink() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repoUrl = context.getString(R.string.flipp_source_repository_url)
        val policyUrl = context.getString(R.string.flipp_privacy_policy_url)
        assertEquals("https://github.com/unfollowaman/Flipp-App", repoUrl)
        assertEquals("https://unfollowaman.github.io/Flipp-App/privacy-policy.html", policyUrl)
        assertTrue("Privacy policy URL must use HTTPS", policyUrl.startsWith("https://"))
        assertFalse("Privacy policy URL must not serve raw GitHub blob HTML", policyUrl.contains("/blob/"))
        assertFalse("URLs must not keep placeholder flipp-app domain", policyUrl.contains("flipp-app"))

        val pagesWorkflow = listOf(
            File(".github/workflows/pages.yml"),
            File("../.github/workflows/pages.yml")
        ).firstOrNull { it.exists() }
        assertTrue("GitHub Pages deployment workflow must exist", pagesWorkflow != null)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp()
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("bottom_nav_settings").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("settings_read_privacy_policy_button")
            .performScrollTo()
            .assertExists()
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))

        composeTestRule.onNodeWithTag("settings_privacy_policy_url_button")
            .performScrollTo()
            .assertExists()
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))

        composeTestRule.onNodeWithTag("settings_copy_privacy_url_button")
            .performScrollTo()
            .assertExists()
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))

        composeTestRule.onNodeWithTag("settings_read_privacy_policy_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithTag("privacy_policy_dialog_list").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("privacy_policy_dialog_list").assertExists()
        composeTestRule.onNodeWithText("FLIPP ANDROID PRIVACY POLICY", substring = true).assertExists()

        composeTestRule.onNodeWithTag("privacy_policy_dialog_copy_button")
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))

        composeTestRule.onNodeWithTag("privacy_policy_dialog_close_button")
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()
        composeTestRule.waitForIdle()

        assertTrue(
            "Privacy policy dialog should close cleanly",
            composeTestRule.onAllNodesWithTag("privacy_policy_dialog").fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun rawAndHtmlPrivacyPoliciesAccuratelyDiscloseCameraAndLocalSdks() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val rawPolicy = context.resources.openRawResource(R.raw.privacy_policy)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }

        assertTrue(rawPolicy.contains("CAMERA permission", ignoreCase = true))
        assertTrue(rawPolicy.contains("PDF Scanner", ignoreCase = true))
        assertTrue(rawPolicy.contains("Storage Access Framework", ignoreCase = true))
        assertTrue(rawPolicy.contains("PdfBox-Android"))
        assertTrue(rawPolicy.contains("CameraX"))
        assertTrue(rawPolicy.contains("Bouncy Castle"))
        assertFalse(rawPolicy.contains("iTextG"))
        assertFalse(rawPolicy.contains("SpongyCastle"))
        assertTrue(rawPolicy.contains("zero network permissions", ignoreCase = true))

        val repoHtml = listOf(
            File("store-assets/privacy-policy.html"),
            File("../store-assets/privacy-policy.html")
        ).firstOrNull { it.exists() }
        assertTrue("store-assets/privacy-policy.html must exist in repository", repoHtml != null)
        val htmlText = repoHtml!!.readText(Charsets.UTF_8)
        assertTrue(htmlText.contains("Camera permission (optional, PDF Scanner only)"))
        assertTrue(htmlText.contains("PdfBox-Android (2.0.27.0)"))
        assertTrue(htmlText.contains("CameraX (1.4.2)"))
        assertTrue(htmlText.contains("Bouncy Castle (1.87)"))
        assertFalse(htmlText.contains("iTextG"))
        assertFalse(htmlText.contains("SpongyCastle"))
    }
}
