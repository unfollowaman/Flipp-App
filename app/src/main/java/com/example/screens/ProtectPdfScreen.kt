package com.example

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
import com.example.ui.theme.CandyCoral
import com.example.ui.theme.CandyLavender
import com.example.ui.theme.CandyMint
import com.example.ui.theme.CandyYellow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class PasswordStrengthLevel(
    val label: String,
    val badgeColor: Color?
) {
    EMPTY("Enter password", null),
    WEAK("Weak", CandyCoral),
    FAIR("Fair", CandyYellow),
    STRONG("Strong (AES-256)", CandyMint)
}

internal fun evaluatePasswordStrength(password: String): PasswordStrengthLevel {
    if (password.isEmpty()) return PasswordStrengthLevel.EMPTY
    val hasLower = password.any { it.isLowerCase() }
    val hasUpper = password.any { it.isUpperCase() }
    val hasDigit = password.any { it.isDigit() }
    val hasSymbol = password.any { !it.isLetterOrDigit() }
    val classes = listOf(hasLower, hasUpper, hasDigit, hasSymbol).count { it }
    return when {
        password.length >= 12 || (password.length >= 8 && classes >= 3) -> PasswordStrengthLevel.STRONG
        password.length >= 6 && classes >= 2 -> PasswordStrengthLevel.FAIR
        password.length >= 8 -> PasswordStrengthLevel.FAIR
        else -> PasswordStrengthLevel.WEAK
    }
}

internal fun validateProtectPasswords(password: String, confirmPassword: String): String? {
    if (password.isBlank()) return "Please enter a document password."
    if (confirmPassword.isBlank()) return "Please confirm your password."
    if (password != confirmPassword) return "Passwords do not match."
    return null
}

@Composable
fun ProtectPdfScreen(
    onBack: () -> Unit,
    initialUri: Uri? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val colors = FlippTheme.colors
    val recordSessionFile = LocalRecordSessionFile.current

    val workflow = rememberToolWorkflowHost(
        toolKey = "protect_pdf",
        initialStage = if (initialUri != null) 2 else 1
    )
    // 1: Idle, 2: File Selected & Settings, 3: Processing, 4: Completed, 5: Error
    var stage by workflow.stageState
    var selectedPdfUriString by rememberSaveable { mutableStateOf(initialUri?.toString()) }
    val selectedPdfUri = remember(selectedPdfUriString) { selectedPdfUriString?.let(Uri::parse) }
    var fileName by rememberToolTextState("protect_pdf", "fileName")
    var fileSizeStr by rememberToolSessionValueState<String?>("protect_pdf", "fileSizeStr", null)
    var totalPages by rememberToolSessionValueState("protect_pdf", "totalPages", 1)
    var savedNotice by workflow.savedNoticeState

    // Keep sensitive PDF passwords strictly volatile (never stored in SavedStateHandle or Bundle)
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var isPasswordVisible by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val progressController = workflow.progressController
    var errorMessage by workflow.errorMessageState
    val tempPdfFileState = rememberToolScratchArtifactState("protect_pdf")
    var tempPdfFile by tempPdfFileState

    LaunchedEffect(initialUri) {
        if (initialUri != null && fileName.isEmpty()) {
            try {
                val (resolvedName, resolvedSize, resolvedPages) = withContext(Dispatchers.IO) {
                    FileUtils.tryTakePersistableReadPermission(context, initialUri)
                    val name = FileUtils.getFileName(context, initialUri)
                    val size = FileUtils.getFileSizeString(context, initialUri)
                    val pages = PdfUtils.getPdfPageCount(context, initialUri).coerceAtLeast(1)
                    Triple(name, size, pages)
                }
                fileName = resolvedName
                fileSizeStr = resolvedSize
                totalPages = resolvedPages
                recordSessionFile(initialUri, resolvedPages)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("ProtectPdfScreen", "Error reading initial PDF", e)
                val pdfError = PdfErrorMapper.fromThrowable(e)
                errorMessage = pdfError.toUserMessage(
                    passwordLockedMessage = "This PDF is already encrypted. Unlock it first before setting a new password.",
                    fallbackMessage = "Could not open this PDF. Check that it is valid and unlocked."
                )
                stage = 5
            }
        }
    }

    // Recover gracefully if a configuration change disposed the in-memory scratch artifact
    LaunchedEffect(stage, tempPdfFile) {
        workflow.reconcileAfterRestore(hasSelectedInput = selectedPdfUri != null)
        if (stage == 4 && !tempPdfFileState.isAvailable) {
            stage = if (selectedPdfUri != null) 2 else 1
        }
    }

    fun resetAll() {
        workflow.reset(targetStage = 1)
        selectedPdfUriString = null
        fileName = ""
        fileSizeStr = null
        totalPages = 1
        password = ""
        confirmPassword = ""
        isPasswordVisible = false
        validationError = null
        tempPdfFile = null
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                tempPdfFile = null
                savedNotice = null
                selectedPdfUriString = uri.toString()
                validationError = null

                workflow.launchWork { pickToken ->
                    try {
                        val (resolvedName, resolvedSize, pages) = workflow.runInterruptibleIo {
                            FileUtils.tryTakePersistableReadPermission(context, uri)
                            val name = FileUtils.getFileName(context, uri)
                            val size = FileUtils.getFileSizeString(context, uri)
                            val count = PdfUtils.getPdfPageCount(context, uri).coerceAtLeast(1)
                            Triple(name, size, count)
                        }
                        withContext(Dispatchers.Main) {
                            if (workflow.isCurrentRun(pickToken)) {
                                fileName = resolvedName
                                fileSizeStr = resolvedSize
                                totalPages = pages
                                recordSessionFile(uri, pages)
                                stage = 2
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLogger.w("ProtectPdfScreen", "Error reading selected PDF", e)
                        val pdfError = PdfErrorMapper.fromThrowable(e)
                        withContext(Dispatchers.Main) {
                            if (!workflow.isCurrentRun(pickToken)) return@withContext
                            errorMessage = pdfError.toUserMessage(
                                passwordLockedMessage = "This PDF is already encrypted. Unlock it first before setting a new password.",
                                fallbackMessage = "Failed to open PDF. Make sure it is a valid, unlocked PDF."
                            )
                            stage = 5
                        }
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
                artifactState = tempPdfFileState,
                destinationUri = uri,
                successToast = "Protected PDF saved!",
                failureToastPrefix = "Error saving",
                onSavedUri = { savedUri -> recordSessionFile(savedUri, totalPages) },
                onSuccess = { savedNotice = "Saved via Android Files. You can save another copy or share anytime." },
                onMissingArtifact = { stage = if (selectedPdfUri != null) 2 else 1 }
            )
        }
    )

    fun startProtect() {
        if (stage == 3) return
        val uri = selectedPdfUri ?: return
        val currentPassword = password
        val error = validateProtectPasswords(currentPassword, confirmPassword)
        if (error != null) {
            validationError = error
            return
        }
        validationError = null
        savedNotice = null
        stage = 3
        progressController.begin(
            initialFraction = 0.08f,
            label = "Encrypting PDF...",
            detail = "Opening PDF..."
        )

        workflow.launchWork { runToken ->
            val reportProgress = progressController.createThrottledDispatcher(workflow.scope) {
                workflow.isCurrentRun(runToken) && stage == 3
            }
            try {
                val artifact = workflow.runInterruptibleIo {
                    ScratchFileManager.createArtifact(context.cacheDir, "protected_pdf_", ".pdf") { fos ->
                        PdfUtils.protectPdf(
                            context = context,
                            pdfUri = uri,
                            password = currentPassword,
                            outputStream = fos,
                            onProgress = reportProgress
                        )
                    }
                }
                if (!workflow.isCurrentRun(runToken)) {
                    artifact.close()
                    return@launchWork
                }
                tempPdfFileState.publish(artifact)
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    password = ""
                    confirmPassword = ""
                    isPasswordVisible = false
                    progressController.finishCleanly(
                        finalLabel = "Complete!",
                        finalDetail = "Applied 256-bit AES encryption"
                    )
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    stage = 4
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("ProtectPdfScreen", "PDF encryption failed: ${e.javaClass.simpleName}")
                withContext(Dispatchers.Main) {
                    if (!workflow.isCurrentRun(runToken)) return@withContext
                    tempPdfFile = null
                    errorMessage = if (e is SecurityException || e.message?.contains("password", ignoreCase = true) == true) {
                        "This PDF is already encrypted. Unlock it first before setting a new password."
                    } else {
                        "Failed to encrypt PDF. Make sure it is a valid, unlocked PDF document."
                    }
                    stage = 5
                }
            }
        }
    }

    val suggestedOutputName = remember(fileName) {
        val stem = fileName.substringBeforeLast(".").ifBlank { "document" }
        "${stem}_protected.pdf"
    }

    StitchToolScaffold(
        title = "Protect PDF",
        onBack = onBack,
        onReset = if (stage != 1) ::resetAll else null,
        bottomBar = {
            if (stage == 2) {
                StitchStickyActionFooter(
                    text = "Lock & Save PDF",
                    icon = Icons.Rounded.Lock,
                    onClick = ::startProtect,
                    containerColor = CandyCoral,
                    shadowColor = CandyLavender,
                    testTag = "protect_apply_button"
                )
            }
        }
    ) {
        when (stage) {
            1 -> {
                StitchToolEmptyState(
                    heroKind = ToolHeroKind.PROTECT,
                    title = "Protect PDF",
                    subtitle = "Lock sensitive PDFs with AES-256 password encryption on your device.",
                    primaryButtonText = "Set Password",
                    primaryButtonIcon = Icons.Rounded.Lock,
                    onPrimaryClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                    primaryButtonTestTag = "protect_choose_pdf_button",
                    featureRows = listOf(
                        ToolFeatureHighlight(
                            icon = Icons.Rounded.Lock,
                            badgeColor = CandyYellow,
                            title = "Strong encryption",
                            description = "Requires password before anyone can open."
                        ),
                        ToolFeatureHighlight(
                            icon = CandyIcons.VerifiedUserFilled,
                            badgeColor = CandyMint,
                            title = "Zero cloud exposure",
                            description = "Passwords never leave your device."
                        )
                    )
                )
            }

            2 -> {
                val strength = remember(password) { evaluatePasswordStrength(password) }
                val metaText = buildString {
                    append("$totalPages ${if (totalPages == 1) "page" else "pages"}")
                    if (!fileSizeStr.isNullOrBlank()) {
                        append(" • ")
                        append(fileSizeStr)
                    }
                }

                StitchSelectedDocumentCard(
                    fileName = fileName.ifEmpty { "document.pdf" },
                    metadata = metaText,
                    onChangeClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                    badgeIcon = CandyIcons.Description,
                    badgeColor = CandyYellow,
                    containerColor = CandyLavender
                )

                StitchConfigCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterLg),
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Document password",
                                style = FlippTheme.typography.labelLg,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            OutlinedTextField(
                                value = password,
                                onValueChange = {
                                    password = it
                                    if (validationError != null) validationError = null
                                },
                                placeholder = {
                                    Text(
                                        text = "Enter AES-256 password",
                                        style = FlippTheme.typography.bodyLg,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                visualTransformation = if (isPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                singleLine = true,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("protect_password_input")
                                    .semantics { contentDescription = "Encryption password" },
                                trailingIcon = {
                                    IconButton(
                                        onClick = { isPasswordVisible = !isPasswordVisible },
                                        modifier = Modifier.testTag("protect_toggle_password_visibility")
                                    ) {
                                        Icon(
                                            imageVector = if (isPasswordVisible) CandyIcons.VisibilityOff else CandyIcons.Visibility,
                                            contentDescription = if (isPasswordVisible) "Hide password" else "Show password",
                                            tint = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = colors.surfaceContainerLow,
                                    unfocusedContainerColor = colors.surfaceContainerLow,
                                    focusedBorderColor = colors.border,
                                    unfocusedBorderColor = colors.border,
                                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                    cursorColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Confirm password",
                                style = FlippTheme.typography.labelLg,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            OutlinedTextField(
                                value = confirmPassword,
                                onValueChange = {
                                    confirmPassword = it
                                    if (validationError != null) validationError = null
                                },
                                placeholder = {
                                    Text(
                                        text = "Re-enter password to confirm",
                                        style = FlippTheme.typography.bodyLg,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                visualTransformation = if (isPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                singleLine = true,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("protect_confirm_password_input")
                                    .semantics { contentDescription = "Confirm encryption password" },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = colors.surfaceContainerLow,
                                    unfocusedContainerColor = colors.surfaceContainerLow,
                                    focusedBorderColor = colors.border,
                                    unfocusedBorderColor = colors.border,
                                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                    cursorColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }

                        if (validationError != null) {
                            Text(
                                text = validationError!!,
                                style = FlippTheme.typography.labelMd,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("protect_validation_error")
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Strength",
                                style = FlippTheme.typography.labelMd,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val isStrengthEmpty = strength == PasswordStrengthLevel.EMPTY
                            val badgeBg = if (isStrengthEmpty) {
                                colors.surfaceContainerLow
                            } else {
                                colors.resolveCandyColor(strength.badgeColor ?: colors.surfaceContainerLow)
                            }
                            val badgeBorder = MaterialTheme.colorScheme.outline
                            val badgeText = if (isStrengthEmpty) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                colors.onCandyColor(badgeBg)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(badgeBg)
                                    .border(2.dp, badgeBorder, CircleShape)
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                                    .testTag("protect_strength_badge")
                            ) {
                                Text(
                                    text = strength.label,
                                    style = FlippTheme.typography.labelSm.copy(fontWeight = FontWeight.Bold),
                                    color = badgeText
                                )
                            }
                        }
                    }
                }

                StitchInfoCallout(
                    text = "You will pick a save location via Android Files after locking. Keep your password safe—Flipp never stores or recovers passwords.",
                    icon = CandyIcons.Folder
                )
            }

            3 -> {
                StitchInlineProgressCard(
                    label = progressController.statusLabel.ifEmpty { "Encrypting PDF..." },
                    progress = progressController.progress,
                    detail = progressController.detail.ifEmpty { "Applying 256-bit AES encryption locally on your device" },
                    operationKey = workflow.currentRunToken,
                    onCancel = { workflow.cancelProcessing(selectedPdfUri != null) }
                )
            }

            4 -> {
                val outSize = tempPdfFile?.file?.takeIf { it.exists() }?.length()?.let(::formatByteSize)
                val completeMeta = buildString {
                    append("256-bit AES encrypted")
                    if (!outSize.isNullOrBlank()) {
                        append(" • ")
                        append(outSize)
                    }
                }
                StitchCompletionCard(
                    title = "PDF Locked Successfully!",
                    metadata = completeMeta,
                    saveLabel = "Save Protected PDF",
                    resetLabel = "Protect Another",
                    onSaveClick = { pdfSaver.launch(suggestedOutputName) },
                    onShareClick = {
                        shareScratchArtifact(
                            context = context,
                            artifact = tempPdfFile,
                            mimeType = "application/pdf",
                            chooserTitle = "Share Protected PDF"
                        )
                    },
                    onResetClick = ::resetAll,
                    savedNotice = savedNotice
                )
            }

            5 -> {
                StitchErrorCard(
                    message = errorMessage.ifEmpty { "Failed to encrypt the selected PDF document." },
                    onRetry = { stage = if (selectedPdfUri != null) 2 else 1 },
                    retryLabel = "Try Again"
                )
            }
        }
    }
}
