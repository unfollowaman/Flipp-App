package com.example.scanner

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * Builds Android native Share Sheet intents backed by Flipp's FileProvider
 * with temporary read-only URI grants (zero broad storage permissions).
 */
object ScannerShareHelper {

    fun getShareUri(context: Context, file: File): Uri {
        val authority = "${context.packageName}.fileprovider"
        return FileProvider.getUriForFile(context, authority, file)
    }

    fun buildShareSingleFileIntent(
        context: Context,
        file: File,
        mimeType: String,
        title: String = "Share Document"
    ): Intent {
        val uri = getShareUri(context, file)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, file.name)
            clipData = ClipData.newUri(context.contentResolver, file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, title).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun buildShareMultipleImagesIntent(
        context: Context,
        files: List<File>,
        mimeType: String,
        title: String = "Share Scanned Pages"
    ): Intent {
        require(files.isNotEmpty()) { "At least one file is required to share." }
        if (files.size == 1) {
            return buildShareSingleFileIntent(context, files.first(), mimeType, title)
        }
        val uris = ArrayList<Uri>(files.size)
        var clip: ClipData? = null
        files.forEach { file ->
            val uri = getShareUri(context, file)
            uris.add(uri)
            val existingClip = clip
            if (existingClip == null) {
                clip = ClipData.newUri(context.contentResolver, file.name, uri)
            } else {
                existingClip.addItem(ClipData.Item(uri))
            }
        }
        val sendIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = mimeType
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            clipData = clip
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, title).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
