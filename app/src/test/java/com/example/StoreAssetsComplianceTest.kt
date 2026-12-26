package com.example

import com.example.screens.FlippToolCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO

class StoreAssetsComplianceTest {

    private fun resolveRepoFile(relativePath: String): File {
        return listOf(File(relativePath), File("..").resolve(relativePath))
            .firstOrNull { it.exists() }
            ?: error("Missing repository asset: $relativePath")
    }

    @Test
    fun storeDescriptionsMeetLengthAccuracyAndPolicyRules() {
        val shortDesc = resolveRepoFile("store-assets/short-description.txt").readText(Charsets.UTF_8).trim()
        assertTrue("Short description must be non-empty", shortDesc.isNotEmpty())
        assertTrue("Short description exceeds 80 chars (${shortDesc.length})", shortDesc.length <= 80)

        val fullDesc = resolveRepoFile("store-assets/full-description.txt").readText(Charsets.UTF_8).trim()
        assertTrue("Full description exceeds 4000 chars (${fullDesc.length})", fullDesc.length <= 4000)

        val expectedToolCount = FlippToolCatalog.allTools.size
        assertTrue("Expected tool count $expectedToolCount in full description", fullDesc.contains("$expectedToolCount tools"))
        assertTrue("Full description must disclose PDF Scanner", fullDesc.contains("PDF Scanner"))
        assertTrue("Full description must disclose optional camera permission", fullDesc.contains("Optional camera permission", ignoreCase = true))
        assertTrue("Full description must state PDF text watermarks accurately", fullDesc.contains("text watermarks", ignoreCase = true))
        assertTrue("Full description must disclose image logo watermarks", fullDesc.contains("image logo watermarks", ignoreCase = true))
        assertTrue("Full description must disclose draw, type, and upload signature modes", fullDesc.contains("uploading a signature image", ignoreCase = true))
        assertTrue("Full description must disclose Balanced, Maximum, and Lossless compression", fullDesc.contains("Balanced", ignoreCase = false) && fullDesc.contains("Maximum", ignoreCase = false) && fullDesc.contains("Lossless", ignoreCase = false))
        assertTrue("Full description must disclose overlay annotations accurately", fullDesc.contains("overlay annotations", ignoreCase = true))
        assertFalse("Full description must not claim lossless-only PDF compression", fullDesc.contains("Optimize PDF streams losslessly", ignoreCase = true))
        assertFalse("Full description must not contain banned buzzwords", Regex("\\b(#1|best app|top rated)\\b", RegexOption.IGNORE_CASE).containsMatchIn(fullDesc))
    }

    @Test
    fun phoneScreenshotsAndGraphicAssetsMeetPlayStoreSpecs() {
        val icon = ImageIO.read(resolveRepoFile("store-assets/play-store-icon-512.png"))
        assertNotNull(icon)
        assertEquals(512, icon.width)
        assertEquals(512, icon.height)
        assertTrue(resolveRepoFile("store-assets/play-store-icon-512.png").length() <= 1024L * 1024L)

        val feature = ImageIO.read(resolveRepoFile("store-assets/feature-graphic-1024x500.png"))
        assertNotNull(feature)
        assertEquals(1024, feature.width)
        assertEquals(500, feature.height)
        assertFalse("Feature graphic must not carry an alpha channel", feature.colorModel.hasAlpha())

        val screenshotFiles = listOf(
            "store-assets/phone-screenshots/01_home.png",
            "store-assets/phone-screenshots/02_tools.png",
            "store-assets/phone-screenshots/03_protect_pdf.png",
            "store-assets/phone-screenshots/04_edit_pdf.png",
            "store-assets/phone-screenshots/05_settings_privacy.png"
        ).map(::resolveRepoFile)

        assertTrue("Expected 2..8 phone screenshots", screenshotFiles.size in 2..8)
        screenshotFiles.forEach { file ->
            assertTrue("Screenshot ${file.name} exceeds 8 MB", file.length() <= 8L * 1024L * 1024L)
            val img = ImageIO.read(file)
            assertNotNull("Failed to decode ${file.name}", img)
            val shortest = minOf(img.width, img.height)
            val longest = maxOf(img.width, img.height)
            assertTrue("${file.name} shortest side < 320 px (${img.width}x${img.height})", shortest >= 320)
            assertTrue("${file.name} longest side > 3840 px (${img.width}x${img.height})", longest <= 3840)
            assertTrue(
                "${file.name} aspect ratio exceeds 2:1 (${img.width}x${img.height})",
                longest <= shortest * 2
            )
            assertFalse("${file.name} must be opaque 24-bit RGB without alpha", img.colorModel.hasAlpha())
        }
    }
}
