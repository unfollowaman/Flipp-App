package com.example.ocr

import android.content.Context

/**
 * Central catalog and validator for offline OCR trained language models.
 *
 * Strict rule: only languages whose `.traineddata` asset is physically bundled in APK assets and
 * verified offline are marked [OcrLanguageSpec.isBundled] = true.
 */
object OcrLanguageCatalog {

    val ENGLISH = OcrLanguageSpec(
        code = "eng",
        displayName = "English",
        scriptName = "Latin",
        assetPath = "tessdata/eng.traineddata",
        approxSizeBytes = 4_113_088L,
        isBundled = true
    )

    /** Unbundled optional languages listed explicitly so requests fail clearly without network calls. */
    val KNOWN_UNBUNDLED_LANGUAGES: List<OcrLanguageSpec> = listOf(
        OcrLanguageSpec("spa", "Spanish", "Latin", null, 2_200_000L, isBundled = false),
        OcrLanguageSpec("fra", "French", "Latin", null, 2_100_000L, isBundled = false),
        OcrLanguageSpec("deu", "German", "Latin", null, 2_400_000L, isBundled = false),
        OcrLanguageSpec("ita", "Italian", "Latin", null, 2_100_000L, isBundled = false),
        OcrLanguageSpec("por", "Portuguese", "Latin", null, 2_000_000L, isBundled = false),
        OcrLanguageSpec("hin", "Hindi", "Devanagari", null, 2_500_000L, isBundled = false),
        OcrLanguageSpec("ara", "Arabic", "Arabic", null, 2_400_000L, isBundled = false),
        OcrLanguageSpec("jpn", "Japanese", "Japanese", null, 4_200_000L, isBundled = false),
        OcrLanguageSpec("kor", "Korean", "Hangul", null, 3_600_000L, isBundled = false),
        OcrLanguageSpec("chi_sim", "Chinese (Simplified)", "Han", null, 4_400_000L, isBundled = false)
    )

    val bundledLanguages: List<OcrLanguageSpec> = listOf(ENGLISH)

    private val byCode: Map<String, OcrLanguageSpec> =
        (bundledLanguages + KNOWN_UNBUNDLED_LANGUAGES).associateBy { it.code }

    fun findByCode(code: String): OcrLanguageSpec? =
        byCode[code.trim().lowercase()]

    /**
     * Parses single (`"eng"`) or combined (`"eng+spa"`) Tesseract language specs and verifies every
     * requested component is bundled offline. Throws [OcrException.UnsupportedLanguageException]
     * for any blank, unknown, or unbundled language.
     */
    fun validateRequestedLanguages(rawLanguageSpec: String): List<OcrLanguageSpec> {
        val tokens = rawLanguageSpec
            .split('+')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()

        if (tokens.isEmpty()) {
            throw OcrException.UnsupportedLanguageException(rawLanguageSpec)
        }

        return tokens.map { code ->
            val spec = byCode[code]
            if (spec == null || !spec.isBundled || spec.assetPath == null) {
                throw OcrException.UnsupportedLanguageException(code)
            }
            spec
        }
    }

    /**
     * Verifies at runtime that the APK/test context actually bundles the expected traineddata asset.
     */
    fun isAssetPresent(context: Context, spec: OcrLanguageSpec): Boolean {
        val path = spec.assetPath ?: return false
        return try {
            context.assets.open(path).use { stream ->
                val buffer = ByteArray(1024)
                stream.read(buffer) > 0
            }
        } catch (_: Throwable) {
            false
        }
    }
}
