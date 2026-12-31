package com.example

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ui.components.CandyIcons
import com.example.ui.components.StitchCompletionCard
import com.example.ui.components.StitchConfigCard
import com.example.ui.components.StitchErrorCard
import com.example.ui.components.StitchInfoCallout
import com.example.ui.components.StitchInlineProgressCard
import com.example.ui.components.StitchSelectedDocumentCard
import com.example.ui.components.StitchStickyActionFooter
import com.example.ui.components.StitchToolEmptyState
import com.example.ui.components.StitchToolScaffold
import com.example.ui.components.ToolFeatureHighlight
import com.example.ui.components.ToolHeroKind
import com.example.ui.components.formatByteSize
import com.example.ui.components.rememberToolProgressController
import com.example.ui.components.saveScratchArtifactToUri
import com.example.ui.components.shareScratchArtifact
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import com.example.PdfErrorMapper
import com.example.PdfOperationError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val UNLOCK_PDF_TAG = "UnlockPdfScreen"

internal data class UnlockFailureClassification(
    val isPasswordError: Boolean,
    val message: String
)

/**
 * Classifies decryption exceptions so password errors surface inline on the input field
 * while invalid/corrupt PDF errors surface on the dedicated error card.
 */
internal fun classifyUnlockFailure(
    throwable: Throwable,
    passwordWasBlank: Boolean
): UnlockFailureClassification = when (
    PdfErrorMapper.fromThrowable(throwable, passwordWasProvided = !passwordWasBlank)
) {
    PdfOperationError.MissingPassword -> UnlockFailureClassification(
        isPasswordError = true,
        message = "This PDF requires an open password. Enter the password to unlock it."
    )
    PdfOperationError.InvalidPassword -> UnlockFailureClassification(
        isPasswordError = true,
        message = "Incorrect password. Check the password and try again."
    )
    PdfOperationError.UnsupportedEncryption -> UnlockFailureClassification(
        isPasswordError = false,
        message = "This PDF uses a newer encryption format (such as AES-256 R=6) that Flipp does not support yet."
    )
    PdfOperationError.PermissionDenied -> UnlockFailureClassification(
        isPasswordError = false,
        message = "Access to this PDF was denied. Please select the file again."
    )
    PdfOperationError.CorruptedDocument,
    is PdfOperationError.ProcessingFailure -> UnlockFailureClassification(
        isPasswordError = false,
        message = "Could not read this PDF. Check that the file is a valid PDF document."
    )
}

@Composable
fun UnlockPdfScreen(
    onBack: () -> Unit,
    initialUri: Uri? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val colors = FlippTheme.colors
    val recordSessionFile = LocalRecordSessionFile.current

    val workflow = rememberToolWorkflowHost(
        toolKey = "unlock_pdf",
        initialStage = if (initialUri != null) 2 else 1
    )
    // 1: Idle, 2: Password Setup, 3: Processing, 4: Completed, 5: Error
    var stage by workflow.stageState
    var selectedPdfUriString by rememberSaveable { mutableStateOf(initialUri?.toString()) }
    val selectedPdfUri = remember(selectedPdfUriString) { selectedPdfUriString?.let(Uri::parse) }
    var pdfFileName by rememberToolTextState("unlock_pdf", "pdfFileName", "encrypted.pdf")
    var pdfFileSizeStr by rememberToolSessionValueState<String?>("unlock_pdf", "pdfFileSizeStr", null)
    var detectedEncrypted by rememberToolSessionValueState<Boolean?>("unlock_pdf", "detectedEncrypted", null)

    // Keep sensitive PDF passwords strictly in volatile heap memory (never in savedInstanceState)
    var password by remember { mutableStateOf("") }
    var isPasswordVisible by remember { mutableStateOf(false) }
    var inlinePasswordError by rememberToolSessionValueState<String?>("unlock_pdf", "inlinePasswordError", null)

    val progressController = workflow.progressController
    var errorMessage by workflow.errorMessageState
    var outputSizeBytes by rememberToolSessionValueState("unlock_pdf", "outputSizeBytes", 0L)
    var savedCount by rememberToolSessionValueState("unlock_pdf", "savedCount", 0)

    val tempUnlockedFileState = rememberToolScratchArtifactState("unlock_pdf")
    val tempUnlockedFile by tempUnlockedFileState

    LaunchedEffect(initialUri) {
        if (initialUri != null && pdfFileSizeStr == null) {
            selectedPdfUriString = initialUri.toString()
            withContext(Dispatchers.IO) {
                try {
                    FileUtils.tryTakePersistableReadPermission(context, initialUri)
                    val name = FileUtils.getFileName(context, initialUri)
                    val size = FileUtils.getFileSizeString(context, initialUri)
                    val encrypted = PdfUtils.isPdfEncrypted(context, initialUri)
                    withContext(Dispatchers.Main) {
                        pdfFileName = name
                        pdfFileSizeStr = size
                        detectedEncrypted = encrypted
                        recordSessionFile(initialUri, null)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLogger.w(UNLOCK_PDF_TAG, "Unable to inspect initial PDF: ${e.javaClass.simpleName}")
                }
            }
        }
    }

    LaunchedEffect(stage, tempUnlockedFile) {
        workflow.reconcileAfterRestore(hasSelectedInput = selectedPdfUri != null)
        if (stage == 4 && !tempUnlockedFileState.isAvailable) {
            stage = if (selectedPdfUri != null) 2 else 1
        }
    }

    fun resetTool() {
        workflow.reset(targetStage = 1)
        selectedPdfUriString = null
        pdfFileName = "encrypted.pdf"
        pdfFileSizeStr = null
        detectedEncrypted = null
        password = ""
        isPasswordVisible = false
        inlinePasswordError = null
        outputSizeBytes = 0L
        savedCount = 0
        tempUnlockedFileState.clear()
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                tempUnlockedFileState.clear()
                selectedPdfUriString = uri.toString()
                password = ""
                isPasswordVisible = false
                inlinePasswordError = null
                savedCount = 0
                detectedEncrypted = null
                stage = 2
                workflow.launchWork { pickToken ->
                    try {
                        val (name, size, encrypted) = workflow.runInterruptibleIo {
                            FileUtils.tryTakePersistableReadPermission(context, uri)
                            val n = FileUtils.getFileName(context, uri)
                            val s = FileUtils.getFileSizeString(context, uri)
                            val enc = PdfUtils.isPdfEncrypted(context, uri)
                            Triple(n, s, enc)
                        }
                        withContext(Dispatchers.Main) {
                            if (workflow.isCurrentRun(pickToken)) {
                                pdfFileName = name
                                pdfFileSizeStr = size
                                detectedEncrypted = encrypted
                                recordSessionFile(uri, null)
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLogger.w(UNLOCK_PDF_TAG, "Unable to inspect selected PDF: ${e.javaClass.simpleName}")
                    }
                }
            }
        }
    )

    val pdfSaver = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
        onResult = { uri ->
            saveScratchArtifactToUri(
                context = context,
                scope = coroutineScope,
                artifactState = tempUnlockedFileState,
                destinationUri = uri,
                successToast = "Unlocked PDF saved successfully!",
                failureToastPrefix = "Error saving PDF",
                onSavedUri = { savedUri -> recordSessionFile(savedUri, null) },
                onSuccess = { savedCount += 1 },
                onMissingArtifact = { stage = if (selectedPdfUri != null) 2 else 1 }
            )
        }
    )

    fun startUnlock() {
        if (stage == 3) return
        val uri = selectedPdfUri ?: return
        inlinePasswordError = null
        stage = 3
        progressController.begin(
            initialFraction = 0.08f,
            label = "Decrypting PDF document...",
            detail = "Opening encrypted PDF..."
        )
        savedCount = 0
        val currentPassword = password
        workflow.launchWork { runToken ->
            val reportProgress = progressController.createThrottledDispatcher(workflow.scope) {
                workflow.isCurrentRun(runToken) && stage == 3
            }
            try {
                val artifact = workflow.runInterruptibleIo {
                    ScratchFileManager.createArtifact(context.cacheDir, "unlocked_", ".pdf") { fos ->
                        PdfUtils.unlockPdf(context, uri, currentPassword, fos, onProgress = reportProgress)
                    }
                }
                val bytes = artifact.file.length()
                if (!workflow.isCurrentRun(runToken)) {
                    artifact.close()
                    return@launchWork
                }
                tempUnlockedFileState.publish(artifact)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    password = ""
                    isPasswordVisible = false
                    outputSizeBytes = bytes
                    progressController.finishCleanly(
                        finalLabel = "Complete!",
                        finalDetail = "Unrestricted PDF ready"
                    )
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    stage = 4
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Never log passwords or file paths
                AppLogger.e(UNLOCK_PDF_TAG, "PDF unlock failed: ${e.javaClass.simpleName}")
                val classified = classifyUnlockFailure(e, passwordWasBlank = currentPassword.isEmpty())
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    tempUnlockedFileState.clear()
                    if (classified.isPasswordError) {
                        inlinePasswordError = classified.message
                        stage = 2
                    } else {
                        errorMessage = classified.message
                        stage = 5
                    }
                }
            }
        }
    }

    val stickyFooter: (@Composable () -> Unit)? = if (stage == 2 && selectedPdfUri != null) {
        {
            StitchStickyActionFooter(
                text = "Unlock PDF",
                icon = CandyIcons.LockOpen,
                onClick = ::startUnlock,
                containerColor = colors.candyMint,
                contentColor = InkColor,
                testTag = "unlock_pdf_action_button"
            )
        }
    } else {
        null
    }

    StitchToolScaffold(
        title = "Unlock PDF",
        onBack = onBack,
        onReset = if (stage > 1) ::resetTool else null,
        resetLabel = "Clear document",
        bottomBar = stickyFooter
    ) {
        when (stage) {
            1 -> {
                StitchToolEmptyState(
                    heroKind = ToolHeroKind.UNLOCK,
                    title = "Unlock PDF",
                    subtitle = "Remove password encryption or permission restrictions from a PDF completely offline.",
                    primaryButtonText = "Choose Locked PDF",
                    primaryButtonIcon = CandyIcons.LockOpen,
                    onPrimaryClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                    showDashedDropZone = true,
                    dropZoneTitle = "Tap to choose a PDF",
                    dropZoneSubtitle = "Decrypted locally • Passwords stay on device",
                    primaryButtonTestTag = "unlock_pdf_choose_button",
                    featureRows = listOf(
                        ToolFeatureHighlight(
                            icon = CandyIcons.LockOpen,
                            badgeColor = colors.candyMint,
                            title = "Open & permission unlocks",
                            description = "Enter the open password, or leave blank to strip owner-only restrictions."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.ShieldCheck,
                            badgeColor = colors.candyLavender,
                            title = "Zero cloud exposure",
                            description = "Neither your PDF nor your password ever leaves this device."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.Download,
                            badgeColor = colors.candyYellow,
                            title = "Clean unrestricted copy",
                            description = "Save a brand-new unlocked PDF via Android Files while keeping the original."
                        )
                    )
                )
            }

            2 -> {
                val statusSummary = when (detectedEncrypted) {
                    true -> "Encrypted PDF"
                    false -> "No open lock detected"
                    null -> "Checking protection..."
                }
                val meta = listOfNotNull(pdfFileSizeStr, statusSummary).joinToString(" • ")

                StitchSelectedDocumentCard(
                    fileName = pdfFileName,
                    metadata = meta,
                    badgeIcon = CandyIcons.LockOpen,
                    badgeColor = colors.candyMint,
                    onChangeClick = { pdfPicker.launch(arrayOf("application/pdf")) }
                )

                StitchConfigCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterLg),
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                    ) {
                        Text(
                            text = "DOCUMENT PASSWORD",
                            style = FlippTheme.typography.labelLg,
                            color = colors.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = password,
                            onValueChange = {
                                password = it
                                if (inlinePasswordError != null) inlinePasswordError = null
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("unlock_password_input")
                                .semantics { contentDescription = "Password input field" },
                            singleLine = true,
                            isError = inlinePasswordError != null,
                            placeholder = {
                                Text(
                                    text = "Enter open password (optional for restrictions)",
                                    style = FlippTheme.typography.bodyMd,
                                    color = colors.onSurfaceVariant
                                )
                            },
                            visualTransformation = if (isPasswordVisible) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            trailingIcon = {
                                IconButton(
                                    onClick = { isPasswordVisible = !isPasswordVisible },
                                    modifier = Modifier
                                        .size(FlippSpacing.MinTouchTarget)
                                        .testTag("unlock_password_visibility_toggle")
                                ) {
                                    Icon(
                                        imageVector = if (isPasswordVisible) {
                                            CandyIcons.VisibilityOff
                                        } else {
                                            CandyIcons.Visibility
                                        },
                                        contentDescription = if (isPasswordVisible) {
                                            "Hide password"
                                        } else {
                                            "Show password"
                                        },
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            },
                            shape = RoundedCornerShape(FlippRadius.Default),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.outline,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                errorBorderColor = MaterialTheme.colorScheme.error,
                                focusedContainerColor = colors.surfaceContainerLow,
                                unfocusedContainerColor = colors.surfaceContainerLow,
                                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                cursorColor = MaterialTheme.colorScheme.primary
                            )
                        )

                        if (inlinePasswordError != null) {
                            Text(
                                text = inlinePasswordError!!,
                                style = FlippTheme.typography.labelMd,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("unlock_password_error")
                            )
                        } else {
                            Text(
                                text = "Leave blank to attempt removing owner-only printing or copying restrictions.",
                                style = FlippTheme.typography.bodyMd,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                }

                StitchInfoCallout(
                    text = "Decryption happens locally in memory. Your password is cleared when you reset or leave."
                )
            }

            3 -> {
                StitchInlineProgressCard(
                    label = progressController.statusLabel.ifEmpty { "Decrypting PDF document..." },
                    progress = progressController.progress,
                    detail = progressController.detail.ifEmpty { "Removing encryption and writing an unrestricted copy locally" },
                    operationKey = workflow.currentRunToken,
                    onCancel = { workflow.cancelProcessing(selectedPdfUri != null) }
                )
            }

            4 -> {
                StitchCompletionCard(
                    title = "PDF Unlocked!",
                    metadata = "Unrestricted copy • ${formatByteSize(outputSizeBytes)}",
                    saveLabel = "Save Unlocked PDF",
                    resetLabel = "Unlock Another",
                    savedNotice = if (savedCount > 0) "Saved to your chosen folder ($savedCount×). You can save another copy or share." else null,
                    onSaveClick = { pdfSaver.launch("unlocked_$pdfFileName") },
                    onShareClick = {
                        shareScratchArtifact(
                            context = context,
                            artifact = tempUnlockedFile,
                            mimeType = "application/pdf",
                            chooserTitle = "Share Unlocked PDF"
                        )
                    },
                    onResetClick = ::resetTool
                )
            }

            5 -> {
                StitchErrorCard(
                    message = errorMessage.ifBlank { "Unable to unlock the selected PDF." },
                    onRetry = { stage = if (selectedPdfUri != null) 2 else 1 },
                    retryLabel = "Try Again"
                )
            }
        }
    }
}
