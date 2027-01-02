package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.example.AppLogger
import com.example.FileUtils
import com.example.PdfErrorMapper
import com.example.PdfUtils
import com.example.ScratchArtifactState
import com.example.ToolWorkflowHost
import com.example.toUserMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Metadata resolved off the UI thread after a user picks a PDF document via SAF.
 */
data class PickedPdfMetadata(
    val uri: Uri,
    val fileName: String,
    val fileSizeStr: String?,
    val fileSizeBytes: Long,
    val pageCount: Int
)

/**
 * Shared SAF `CreateDocument` launcher that streams a processed [ScratchArtifactState]
 * to the chosen user destination via [saveScratchArtifactToUri].
 */
@Composable
fun rememberArtifactSaverLauncher(
    artifactState: ScratchArtifactState,
    mimeType: String = "application/pdf",
    successToast: String = "Saved successfully!",
    failureToastPrefix: String = "Error saving",
    onSavedUri: ((Uri) -> Unit)? = null,
    onSuccess: () -> Unit = {},
    onMissingArtifact: () -> Unit = {},
    onFailure: (String) -> Unit = {}
): ManagedActivityResultLauncher<String, Uri?> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestOnSavedUri by rememberUpdatedState(onSavedUri)
    val latestOnSuccess by rememberUpdatedState(onSuccess)
    val latestOnMissing by rememberUpdatedState(onMissingArtifact)
    val latestOnFailure by rememberUpdatedState(onFailure)

    return rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(mimeType),
        onResult = { uri ->
            saveScratchArtifactToUri(
                context = context,
                scope = scope,
                artifactState = artifactState,
                destinationUri = uri,
                successToast = successToast,
                failureToastPrefix = failureToastPrefix,
                onSavedUri = latestOnSavedUri,
                onSuccess = { latestOnSuccess() },
                onMissingArtifact = { latestOnMissing() },
                onFailure = { msg -> latestOnFailure(msg) }
            )
        }
    )
}

/**
 * Shared SAF `OpenDocument` PDF picker launcher that acquires persistable read permissions,
 * resolves file name/size and page count on [Dispatchers.IO] guarded by [ToolWorkflowHost] run tokens,
 * and maps exceptions consistently via [PdfErrorMapper].
 */
@Composable
fun rememberPdfPickerLauncher(
    workflow: ToolWorkflowHost,
    logTag: String,
    strictUnencryptedCheck: Boolean = false,
    passwordLockedMessage: String,
    fallbackMessage: String,
    onPickStart: (Uri) -> Unit = {},
    onPdfLoaded: (PickedPdfMetadata) -> Unit,
    onError: (String) -> Unit
): ManagedActivityResultLauncher<Array<String>, Uri?> {
    val context = LocalContext.current
    val latestOnPickStart by rememberUpdatedState(onPickStart)
    val latestOnPdfLoaded by rememberUpdatedState(onPdfLoaded)
    val latestOnError by rememberUpdatedState(onError)

    return rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            latestOnPickStart(uri)
            workflow.launchWork { pickToken ->
                try {
                    val metadata = workflow.runInterruptibleIo {
                        FileUtils.tryTakePersistableReadPermission(context, uri)
                        val name = FileUtils.getFileName(context, uri)
                        val sizeBytes = FileUtils.getFileSize(context, uri)
                        val sizeStr = FileUtils.getFileSizeString(context, uri)
                        val pages = if (strictUnencryptedCheck) {
                            PdfUtils.validateUnencryptedPdfAndCountPages(context, uri)
                        } else {
                            PdfUtils.getPdfPageCount(context, uri).coerceAtLeast(1)
                        }
                        PickedPdfMetadata(
                            uri = uri,
                            fileName = name,
                            fileSizeStr = sizeStr,
                            fileSizeBytes = sizeBytes,
                            pageCount = pages
                        )
                    }
                    withContext(Dispatchers.Main) {
                        if (!workflow.isCurrentRun(pickToken)) return@withContext
                        latestOnPdfLoaded(metadata)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLogger.e(logTag, "Error opening PDF", e)
                    val mapped = PdfErrorMapper.fromThrowable(e).toUserMessage(
                        passwordLockedMessage = passwordLockedMessage,
                        fallbackMessage = fallbackMessage
                    )
                    withContext(Dispatchers.Main) {
                        if (!workflow.isCurrentRun(pickToken)) return@withContext
                        latestOnError(mapped)
                    }
                }
            }
        }
    )
}
