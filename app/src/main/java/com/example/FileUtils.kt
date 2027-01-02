package com.example

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.example.screens.SessionInspectedFile
import java.io.File
import java.io.FileNotFoundException
import java.util.Locale

object FileUtils {

    /**
     * Attempts to persist read access for a SAF document URI across process death and device reboots.
     * Providers that issue ephemeral grants throw SecurityException/UnsupportedOperationException;
     * we swallow cleanly and return false without disrupting the active session.
     */
    fun tryTakePersistableReadPermission(context: Context, uri: Uri): Boolean {
        if (!ContentResolver.SCHEME_CONTENT.equals(uri.scheme, ignoreCase = true)) {
            return true
        }
        return try {
            val resolver = context.contentResolver
            val alreadyPersisted = resolver.persistedUriPermissions.any {
                it.uri == uri && it.isReadPermission
            }
            if (alreadyPersisted) {
                true
            } else {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                true
            }
        } catch (_: SecurityException) {
            false
        } catch (_: UnsupportedOperationException) {
            false
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Attempts to persist read+write (falling back to read-only) permissions on an exported SAF URI.
     */
    fun tryTakePersistableReadWritePermission(context: Context, uri: Uri): Boolean {
        if (!ContentResolver.SCHEME_CONTENT.equals(uri.scheme, ignoreCase = true)) {
            return true
        }
        return try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            true
        } catch (_: Throwable) {
            tryTakePersistableReadPermission(context, uri)
        }
    }

    enum class UriAccessStatus {
        ACCESSIBLE,
        INACCESSIBLE
    }

    fun checkUriAccess(context: Context, uri: Uri): UriAccessStatus {
        if (ContentResolver.SCHEME_FILE.equals(uri.scheme, ignoreCase = true)) {
            val path = uri.path
            val readable = !path.isNullOrBlank() && File(path).let { it.isFile && it.canRead() }
            return if (readable) UriAccessStatus.ACCESSIBLE else UriAccessStatus.INACCESSIBLE
        }
        if (!ContentResolver.SCHEME_CONTENT.equals(uri.scheme, ignoreCase = true)) {
            return UriAccessStatus.INACCESSIBLE
        }
        val resolver = context.contentResolver
        return try {
            val openedAfd = resolver.openAssetFileDescriptor(uri, "r")?.use { true }
            if (openedAfd == true) {
                UriAccessStatus.ACCESSIBLE
            } else {
                val queried = resolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor -> cursor.moveToFirst() } == true
                if (queried) UriAccessStatus.ACCESSIBLE else UriAccessStatus.INACCESSIBLE
            }
        } catch (_: SecurityException) {
            UriAccessStatus.INACCESSIBLE
        } catch (_: FileNotFoundException) {
            UriAccessStatus.INACCESSIBLE
        } catch (e: Exception) {
            AppLogger.w("FileUtils", "URI accessibility probe failed closed", e)
            UriAccessStatus.INACCESSIBLE
        }
    }

    /**
     * Checks whether a persisted SAF or file URI is still readable after process restoration.
     * Fails closed whenever access is denied, missing, or an unknown scheme/provider is encountered.
     */
    fun isUriStillAccessible(context: Context, uri: Uri): Boolean =
        checkUriAccess(context, uri) == UriAccessStatus.ACCESSIBLE

    /**
     * Safely resolve the display name for a Uri via SAF ContentResolver.
     */
    fun getFileName(context: Context, uri: Uri): String {
        var name: String? = null
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex != -1 && cursor.moveToFirst()) {
                    val displayName = cursor.getString(nameIndex)
                    if (!displayName.isNullOrBlank()) {
                        name = displayName
                    }
                }
            }
        } catch (_: Exception) {
        }
        if (name.isNullOrBlank()) {
            val lastSegment = uri.lastPathSegment ?: uri.path?.substringAfterLast("/")
            if (!lastSegment.isNullOrBlank()) {
                name = lastSegment
            }
        }
        return name ?: "Document"
    }

    /**
     * Safely resolve the file size in bytes for a Uri via SAF ContentResolver.
     */
    fun getFileSize(context: Context, uri: Uri): Long {
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIndex != -1 && cursor.moveToFirst()) {
                    val sizeBytes = cursor.getLong(sizeIndex)
                    if (sizeBytes >= 0L) return sizeBytes
                }
            }
        } catch (_: Exception) {}
        try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                if (afd.length >= 0L) return afd.length
            }
        } catch (_: Exception) {}
        return 0L
    }

    /**
     * Formats a byte count into a human-readable file size string.
     */
    fun formatFileSize(sizeBytes: Long): String {
        val safe = sizeBytes.coerceAtLeast(0L)
        return when {
            safe >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", safe / (1024f * 1024f))
            safe >= 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024f)
            else -> "$safe B"
        }
    }

    /**
     * Safely resolve the human-readable file size string for a Uri.
     */
    fun getFileSizeString(context: Context, uri: Uri): String? {
        val sizeBytes = getFileSize(context, uri)
        return if (sizeBytes > 0L) formatFileSize(sizeBytes) else null
    }

    /**
     * Collects lightweight metadata for the My Files hub without retaining heavy Bitmaps.
     */
    fun inspectSessionFile(
        context: Context,
        uri: Uri,
        precomputedPageCount: Int? = null,
        fallbackName: String? = null,
        forcedMime: String? = null
    ): SessionInspectedFile {
        val name = getFileName(context, uri).ifBlank { fallbackName ?: "Document" }
        val sizeBytes = getFileSize(context, uri)
        val mime = forcedMime
            ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
            ?: inferMimeFromName(name)
        val isPdf = mime.equals("application/pdf", ignoreCase = true) || name.endsWith(".pdf", ignoreCase = true)
        val pageCount = when {
            precomputedPageCount != null && precomputedPageCount > 0 -> precomputedPageCount
            isPdf -> runCatching { PdfUtils.getPdfPageCount(context, uri).takeIf { it > 0 } }.getOrNull()
            else -> null
        }
        return SessionInspectedFile(
            uri = uri,
            name = name,
            sizeBytes = sizeBytes,
            mimeType = mime,
            pageCount = pageCount,
            thumbnail = null
        )
    }

    private fun inferMimeFromName(name: String): String {
        val lower = name.lowercase(Locale.US)
        return when {
            lower.endsWith(".pdf") -> "application/pdf"
            lower.endsWith(".docx") -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            lower.endsWith(".txt") -> "text/plain"
            lower.endsWith(".zip") -> "application/zip"
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
            else -> "application/octet-stream"
        }
    }
}

