package com.example

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.util.Locale

object FileUtils {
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
}
