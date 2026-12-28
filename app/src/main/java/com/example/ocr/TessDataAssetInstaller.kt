package com.example.ocr

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Installs bundled `assets/tessdata/<lang>.traineddata` models into app-private storage
 * (`context.filesDir/flipp_ocr/tessdata/`) so Tesseract native C++ `fopen()` can read them
 * completely offline with zero runtime network downloads.
 */
internal object TessDataAssetInstaller {

    private const val ROOT_DIR_NAME = "flipp_ocr"
    private const val TESSDATA_DIR_NAME = "tessdata"
    private const val COPY_BUFFER_BYTES = 64 * 1024

    private val installLock = Any()

    /**
     * Ensures all requested bundled [languages] are unpacked into app-private storage and returns
     * the parent `flipp_ocr` data directory path required by Tesseract (`TessBaseAPI.init`).
     */
    fun ensureLanguagesInstalled(
        context: Context,
        languages: List<OcrLanguageSpec>
    ): File {
        if (languages.isEmpty()) {
            throw OcrException.UnsupportedLanguageException("")
        }
        synchronized(installLock) {
            val baseDir = File(context.applicationContext.filesDir, ROOT_DIR_NAME)
            val tessDir = File(baseDir, TESSDATA_DIR_NAME)
            if (!tessDir.exists() && !tessDir.mkdirs()) {
                throw OcrException.ModelUnavailableException(
                    "Unable to prepare offline OCR storage directory."
                )
            }

            for (spec in languages) {
                val assetPath = spec.assetPath
                    ?: throw OcrException.UnsupportedLanguageException(spec.code)
                val targetFile = File(tessDir, "${spec.code}.traineddata")
                val markerFile = File(tessDir, "${spec.code}.size")

                val expectedAssetLength = runCatching {
                    context.assets.openFd(assetPath).use { it.length }
                }.getOrElse { -1L }

                val alreadyValid = if (targetFile.isFile && targetFile.length() > 0L) {
                    if (expectedAssetLength > 0L) {
                        targetFile.length() == expectedAssetLength
                    } else {
                        val recorded = runCatching { markerFile.readText().trim().toLongOrNull() }.getOrNull()
                        recorded != null && recorded == targetFile.length()
                    }
                } else {
                    false
                }

                if (!alreadyValid) {
                    copyAssetAtomically(context, assetPath, targetFile, markerFile, spec.code)
                }
            }

            return baseDir
        }
    }

    private fun copyAssetAtomically(
        context: Context,
        assetPath: String,
        targetFile: File,
        markerFile: File,
        langCode: String
    ) {
        val tempFile = File(targetFile.parentFile, "${targetFile.name}.tmp.${System.nanoTime()}")
        try {
            val copiedBytes = try {
                context.assets.open(assetPath).use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(COPY_BUFFER_BYTES)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            total += read
                        }
                        output.fd.sync()
                        total
                    }
                }
            } catch (e: IOException) {
                throw OcrException.ModelUnavailableException(
                    "Bundled offline OCR model for '$langCode' is missing or unreadable.",
                    e
                )
            }

            if (copiedBytes <= 0L) {
                throw OcrException.ModelUnavailableException(
                    "Bundled offline OCR model for '$langCode' is empty."
                )
            }

            if (targetFile.exists() && !targetFile.delete()) {
                throw OcrException.ModelUnavailableException(
                    "Unable to refresh offline OCR model for '$langCode'."
                )
            }
            if (!tempFile.renameTo(targetFile)) {
                throw OcrException.ModelUnavailableException(
                    "Unable to finalize offline OCR model for '$langCode'."
                )
            }
            runCatching { markerFile.writeText(copiedBytes.toString()) }
        } finally {
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
    }
}
