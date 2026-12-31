package com.example.intent

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import com.example.FileUtils
import com.example.screens.FlippToolCatalog
import com.example.screens.FlippToolEntry
import com.example.screens.SessionInspectedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

enum class IncomingMediaKind {
    SINGLE_PDF,
    MULTI_PDF,
    SINGLE_IMAGE,
    MULTI_IMAGE,
    UNSUPPORTED
}

data class IncomingFileRequest(
    val requestKey: String,
    val uris: List<Uri>,
    val kind: IncomingMediaKind,
    val primaryFile: SessionInspectedFile?,
    val totalSizeBytes: Long = primaryFile?.sizeBytes ?: 0L,
    val errorMessage: String? = null
) {
    val compatibleTools: List<FlippToolEntry>
        get() = IntentIntakeParser.compatibleToolsFor(kind)
}

object IntentIntakeParser {

    fun isIntakeAction(action: String?): Boolean =
        action == Intent.ACTION_VIEW ||
            action == Intent.ACTION_SEND ||
            action == Intent.ACTION_SEND_MULTIPLE

    fun signatureOf(intent: Intent?): String? {
        if (intent == null || !isIntakeAction(intent.action)) return null
        val uris = extractUris(intent)
        return buildString {
            append(intent.action.orEmpty())
            append('|')
            append(intent.type.orEmpty())
            append('|')
            append(uris.joinToString(",") { it.toString() })
        }
    }

    fun extractUris(intent: Intent?): List<Uri> {
        if (intent == null || !isIntakeAction(intent.action)) return emptyList()
        val seen = LinkedHashMap<String, Uri>()

        fun addIfPresent(uri: Uri?) {
            if (uri != null) {
                seen.putIfAbsent(uri.toString(), uri)
            }
        }

        addIfPresent(intent.data)
        intent.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                addIfPresent(clip.getItemAt(i)?.uri)
            }
        }
        IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let(::addIfPresent)
        IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            ?.forEach(::addIfPresent)

        return seen.values.toList()
    }

    fun compatibleToolsFor(kind: IncomingMediaKind): List<FlippToolEntry> = when (kind) {
        IncomingMediaKind.SINGLE_PDF -> listOf(
            FlippToolCatalog.editPdf,
            FlippToolCatalog.compressPdf,
            FlippToolCatalog.splitPdf,
            FlippToolCatalog.signPdf,
            FlippToolCatalog.protectPdf,
            FlippToolCatalog.unlockPdf,
            FlippToolCatalog.rearrangePdf,
            FlippToolCatalog.deletePages,
            FlippToolCatalog.addWatermark,
            FlippToolCatalog.addPageNumbers,
            FlippToolCatalog.pdfToImages,
            FlippToolCatalog.pdfToWord,
            FlippToolCatalog.pdfToText
        )
        IncomingMediaKind.MULTI_PDF -> listOf(
            FlippToolCatalog.mergePdf
        )
        IncomingMediaKind.SINGLE_IMAGE -> listOf(
            FlippToolCatalog.imagesToPdf,
            FlippToolCatalog.addWatermark,
            FlippToolCatalog.pdfToText
        )
        IncomingMediaKind.MULTI_IMAGE -> listOf(
            FlippToolCatalog.imagesToPdf
        )
        IncomingMediaKind.UNSUPPORTED -> emptyList()
    }

    fun requestFromSessionFile(file: SessionInspectedFile): IncomingFileRequest {
        val kind = classifySingleFile(file.mimeType, file.name)
        return IncomingFileRequest(
            requestKey = "session:${file.uri}:${file.addedAtMillis}",
            uris = listOf(file.uri),
            kind = kind,
            primaryFile = file,
            totalSizeBytes = file.sizeBytes,
            errorMessage = if (kind == IncomingMediaKind.UNSUPPORTED) {
                "Only PDF files and PNG/JPG images can be routed directly into tools."
            } else {
                null
            }
        )
    }

    suspend fun inspectIncomingIntent(
        context: Context,
        intent: Intent?
    ): IncomingFileRequest? = withContext(Dispatchers.IO) {
        if (intent == null || !isIntakeAction(intent.action)) return@withContext null
        val appContext = context.applicationContext
        val key = signatureOf(intent) ?: return@withContext null
        val candidateUris = extractUris(intent)
        if (candidateUris.isEmpty()) {
            return@withContext IncomingFileRequest(
                requestKey = key,
                uris = emptyList(),
                kind = IncomingMediaKind.UNSUPPORTED,
                primaryFile = null,
                errorMessage = "No readable file was attached to this request."
            )
        }

        val inspected = mutableListOf<SessionInspectedFile>()
        candidateUris.forEach { uri ->
            if (!FileUtils.isUriStillAccessible(appContext, uri)) return@forEach
            FileUtils.tryTakePersistableReadPermission(appContext, uri)
            val fallbackMime = intent.type
                ?.takeIf { it.isNotBlank() && !it.endsWith("/*") && it != "*/*" }
            val entry = FileUtils.inspectSessionFile(
                context = appContext,
                uri = uri,
                forcedMime = resolveEffectiveMime(appContext, uri, intent.type, fallbackMime)
            )
            inspected.add(entry)
        }

        if (inspected.isEmpty()) {
            return@withContext IncomingFileRequest(
                requestKey = key,
                uris = emptyList(),
                kind = IncomingMediaKind.UNSUPPORTED,
                primaryFile = null,
                errorMessage = "The selected file could not be read or permission expired."
            )
        }

        val allPdf = inspected.all { isPdf(it.mimeType, it.name) }
        val allImage = inspected.all { isImage(it.mimeType, it.name) }
        val totalBytes = inspected.sumOf { it.sizeBytes.coerceAtLeast(0L) }

        val kind = when {
            allPdf && inspected.size == 1 -> IncomingMediaKind.SINGLE_PDF
            allPdf && inspected.size > 1 -> IncomingMediaKind.MULTI_PDF
            allImage && inspected.size == 1 -> IncomingMediaKind.SINGLE_IMAGE
            allImage && inspected.size > 1 -> IncomingMediaKind.MULTI_IMAGE
            else -> IncomingMediaKind.UNSUPPORTED
        }

        val error = if (kind == IncomingMediaKind.UNSUPPORTED) {
            if (inspected.size > 1 && (!allPdf && !allImage)) {
                "Mixed file types cannot be opened together. Share PDFs or images separately."
            } else {
                "Only PDF files and PNG/JPG images are supported."
            }
        } else {
            null
        }

        IncomingFileRequest(
            requestKey = key,
            uris = inspected.map { it.uri },
            kind = kind,
            primaryFile = inspected.firstOrNull(),
            totalSizeBytes = totalBytes,
            errorMessage = error
        )
    }

    private fun classifySingleFile(mimeType: String, name: String): IncomingMediaKind = when {
        isPdf(mimeType, name) -> IncomingMediaKind.SINGLE_PDF
        isImage(mimeType, name) -> IncomingMediaKind.SINGLE_IMAGE
        else -> IncomingMediaKind.UNSUPPORTED
    }

    private fun resolveEffectiveMime(
        context: Context,
        uri: Uri,
        intentType: String?,
        specificFallback: String?
    ): String? {
        val resolverType = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        if (!resolverType.isNullOrBlank() && resolverType != "application/octet-stream") {
            return resolverType
        }
        val name = FileUtils.getFileName(context, uri)
        val lower = name.lowercase(Locale.US)
        return when {
            lower.endsWith(".pdf") -> "application/pdf"
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".webp") -> "image/jpeg"
            specificFallback != null -> specificFallback
            intentType?.equals("application/pdf", ignoreCase = true) == true -> "application/pdf"
            intentType?.startsWith("image/", ignoreCase = true) == true -> "image/jpeg"
            else -> resolverType
        }
    }

    fun isPdf(mimeType: String, name: String): Boolean =
        mimeType.equals("application/pdf", ignoreCase = true) ||
            name.endsWith(".pdf", ignoreCase = true)

    fun isImage(mimeType: String, name: String): Boolean {
        if (mimeType.startsWith("image/", ignoreCase = true)) return true
        val lower = name.lowercase(Locale.US)
        return lower.endsWith(".png") ||
            lower.endsWith(".jpg") ||
            lower.endsWith(".jpeg") ||
            lower.endsWith(".webp")
    }
}
