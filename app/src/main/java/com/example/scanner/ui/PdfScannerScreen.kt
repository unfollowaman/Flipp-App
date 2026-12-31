package com.example.scanner.ui

import android.content.Intent
import android.widget.Toast
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import java.io.File
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.FileUtils
import com.example.LocalRecordSessionFile
import com.example.R
import com.example.navigation.LocalGenieAnchorRegistry
import com.example.navigation.predictiveBackPreviewTransform
import com.example.scanner.PdfScannerViewModel
import com.example.scanner.PreparedExportResult
import com.example.scanner.ScannerExportFormat
import com.example.scanner.ScannerShareHelper
import com.example.scanner.ScannerStep
import com.example.ui.components.CandyLoadingSpinner
import com.example.ui.components.CandyPillButton
import com.example.ui.components.CandyShadowSurface
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippMotion
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import com.example.ui.theme.rememberPrefersReducedMotion
import kotlinx.coroutines.CancellationException

/**
 * Root coordinator for Flipp's offline PDF Scanner feature.
 * Manages stage navigation (Camera -> Page Edit -> Document Review -> Annotate -> Export),
 * SAF import & save launchers, native Android Share Sheet, confirmation dialogs, and error/retry UI.
 */
@Composable
fun PdfScannerScreen(
    onBack: () -> Unit,
    viewModel: PdfScannerViewModel = viewModel(),
    cameraPermissionOverride: Boolean? = null
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val recordSessionFile = LocalRecordSessionFile.current
    val genieRegistry = LocalGenieAnchorRegistry.current
    val colors = FlippTheme.colors

    LaunchedEffect(context) {
        viewModel.attachApplicationContext(context)
    }

    var pendingSaveFilePath by rememberSaveable { mutableStateOf<String?>(null) }

    // Multi-format SAF importer (PDFs + JPG/PNG/WEBP images, zero broad storage permissions)
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                FileUtils.tryTakePersistableReadPermission(context, uri)
                recordSessionFile(uri, null)
            }
            viewModel.importDocuments(context, uris)
        } else {
            viewModel.setPendingReplacePageForImport(null)
        }
    }

    // SAF CreateDocument saver (generic "*/*" so PDF, JPG, PNG, and ZIP all save with exact extension)
    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { destUri ->
        val savedPath = pendingSaveFilePath
        pendingSaveFilePath = null
        val targetFile = savedPath?.let(::File)?.takeIf { it.isFile && it.length() > 0L }
            ?: uiState.preparedExport?.primaryFile?.takeIf { it.isFile && it.length() > 0L }
        if (destUri != null) {
            if (targetFile != null) {
                FileUtils.tryTakePersistableReadWritePermission(context, destUri)
                recordSessionFile(destUri, null)
                viewModel.saveExportToUri(context, destUri, targetFile)
            } else {
                Toast.makeText(
                    context,
                    "Export file is no longer available. Please try saving again.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    fun launchShareIntent(intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "No compatible sharing app found.", Toast.LENGTH_SHORT).show()
        }
    }

    fun handleBackPress() {
        if (uiState.isBusy) {
            genieRegistry?.clearBackButtonExit()
            viewModel.cancelActiveWork()
            return
        }
        when (uiState.step) {
            ScannerStep.PAGE_ANNOTATE -> {
                genieRegistry?.clearBackButtonExit()
                viewModel.navigateToStep(ScannerStep.DOCUMENT_REVIEW)
            }
            ScannerStep.EXPORT -> {
                genieRegistry?.clearBackButtonExit()
                viewModel.navigateToStep(ScannerStep.DOCUMENT_REVIEW)
            }
            ScannerStep.PAGE_EDIT -> {
                genieRegistry?.clearBackButtonExit()
                if (uiState.pages.isNotEmpty()) {
                    viewModel.navigateToStep(ScannerStep.DOCUMENT_REVIEW)
                } else {
                    viewModel.navigateToStep(ScannerStep.CAMERA)
                }
            }
            ScannerStep.DOCUMENT_REVIEW -> {
                if (uiState.hasUnsavedPages) {
                    viewModel.requestDiscardConfirmation()
                } else {
                    viewModel.resetSession()
                    onBack()
                }
            }
            ScannerStep.CAMERA -> {
                if (uiState.replacingPageId != null) {
                    genieRegistry?.clearBackButtonExit()
                    viewModel.setPendingReplacePageForImport(null)
                    viewModel.navigateToStep(ScannerStep.DOCUMENT_REVIEW)
                } else if (uiState.hasUnsavedPages) {
                    genieRegistry?.clearBackButtonExit()
                    viewModel.navigateToStep(ScannerStep.DOCUMENT_REVIEW)
                } else {
                    viewModel.resetSession()
                    onBack()
                }
            }
        }
    }

    val reducedMotion = rememberPrefersReducedMotion()
    var predictiveBackProgress by remember { mutableFloatStateOf(0f) }
    var predictiveSwipeEdgeLeft by remember { mutableStateOf(true) }
    val handleBackState by rememberUpdatedState(::handleBackPress)

    PredictiveBackHandler(
        enabled = !uiState.showDiscardDialog && uiState.pendingDeletePageId == null
    ) { progressFlow ->
        try {
            progressFlow.collect { backEvent ->
                genieRegistry?.clearBackButtonExit()
                predictiveSwipeEdgeLeft = backEvent.swipeEdge == BackEventCompat.EDGE_LEFT
                predictiveBackProgress = backEvent.progress
            }
            predictiveBackProgress = 0f
            handleBackState()
        } catch (_: CancellationException) {
            predictiveBackProgress = 0f
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .predictiveBackPreviewTransform(
                progress = predictiveBackProgress,
                swipeEdgeLeft = predictiveSwipeEdgeLeft,
                reducedMotion = reducedMotion
            )
            .testTag("pdf_scanner_root")
    ) {
        when (uiState.step) {
            ScannerStep.CAMERA -> {
                ScannerCameraView(
                    pageCount = uiState.pages.size,
                    isReplacingPage = uiState.replacingPageId != null,
                    flashMode = uiState.flashMode,
                    autoCaptureEnabled = uiState.autoCaptureEnabled,
                    liveQuad = uiState.liveDetectedQuad,
                    autoCaptureProgress = uiState.autoCaptureProgress,
                    isBusy = uiState.isBusy,
                    onBack = ::handleBackPress,
                    onToggleFlash = viewModel::toggleFlashMode,
                    onToggleAutoCapture = viewModel::setAutoCaptureEnabled,
                    onLiveDetection = viewModel::updateLiveDetection,
                    onCreateCaptureFile = { viewModel.createCameraCaptureFile(context.cacheDir) },
                    onPhotoCaptured = viewModel::onCameraPhotoCaptured,
                    onCaptureError = { msg ->
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    },
                    onImportClick = {
                        importLauncher.launch(arrayOf("application/pdf", "image/*"))
                    },
                    onOpenReview = { viewModel.navigateToStep(ScannerStep.DOCUMENT_REVIEW) },
                    permissionGrantedOverride = cameraPermissionOverride
                )
            }

            ScannerStep.PAGE_EDIT -> {
                val activePage = uiState.activePage
                if (activePage != null) {
                    PageEditView(
                        page = activePage,
                        originalBitmap = uiState.editOriginalBitmap,
                        previewBitmap = uiState.editPreviewBitmap,
                        previewAppliedAdjustments = uiState.previewAppliedAdjustments,
                        onBack = ::handleBackPress,
                        onCornerChanged = viewModel::updateActivePageCorner,
                        onAutoQuad = viewModel::applyAutoDetectedQuad,
                        onFullFrameQuad = viewModel::applyFullFrameQuad,
                        onRotateClockwise = viewModel::rotateActivePageClockwise,
                        onPresetSelected = viewModel::updateActivePagePreset,
                        onAdjustmentsChanged = viewModel::updateActivePageAdjustments,
                        onRevertOriginal = viewModel::revertActivePageToOriginal,
                        onKeepPage = viewModel::finishPageEditAndOpenReview
                    )
                } else {
                    LaunchedEffect(uiState.step, activePage?.id) {
                        viewModel.navigateToStep(ScannerStep.CAMERA)
                    }
                }
            }

            ScannerStep.DOCUMENT_REVIEW -> {
                DocumentReviewView(
                    pages = uiState.pages,
                    thumbnails = uiState.thumbnails,
                    onBack = ::handleBackPress,
                    onAddScan = {
                        viewModel.setPendingReplacePageForImport(null)
                        viewModel.navigateToStep(ScannerStep.CAMERA)
                    },
                    onImportFiles = {
                        viewModel.setPendingReplacePageForImport(null)
                        importLauncher.launch(arrayOf("application/pdf", "image/*"))
                    },
                    onMovePage = viewModel::movePage,
                    onRotatePage = viewModel::rotatePage,
                    onEditPage = viewModel::openPageEditor,
                    onAnnotatePage = viewModel::openPageAnnotator,
                    onDuplicatePage = viewModel::duplicatePage,
                    onReplaceWithCamera = viewModel::startReplacePageWithCamera,
                    onReplaceWithImport = { pageId ->
                        viewModel.setPendingReplacePageForImport(pageId)
                        importLauncher.launch(arrayOf("application/pdf", "image/*"))
                    },
                    onShareSinglePage = { pageId ->
                        viewModel.exportSinglePageToFile(
                            cacheDir = context.cacheDir,
                            pageId = pageId,
                            format = ScannerExportFormat.JPG
                        ) { file, mime ->
                            launchShareIntent(
                                ScannerShareHelper.buildShareSingleFileIntent(
                                    context = context,
                                    file = file,
                                    mimeType = mime,
                                    title = "Share Scanned Page"
                                )
                            )
                        }
                    },
                    onRequestDeletePage = viewModel::requestDeletePage,
                    onProceedToExport = {
                        if (uiState.pages.isNotEmpty()) {
                            viewModel.navigateToStep(ScannerStep.EXPORT)
                        }
                    }
                )
            }

            ScannerStep.PAGE_ANNOTATE -> {
                val activePage = uiState.activePage
                if (activePage != null) {
                    PageAnnotateView(
                        page = activePage,
                        pageBitmap = uiState.editPreviewBitmap ?: uiState.thumbnails[activePage.id],
                        activeTool = uiState.activeAnnotationTool,
                        activeColorArgb = uiState.activePenColor,
                        activeWidthRatio = uiState.activePenWidthRatio,
                        onBack = { viewModel.navigateToStep(ScannerStep.DOCUMENT_REVIEW) },
                        onToolSelected = viewModel::setAnnotationTool,
                        onColorSelected = viewModel::setAnnotationColor,
                        onWidthRatioChanged = viewModel::setAnnotationWidthRatio,
                        onStrokeCompleted = viewModel::addAnnotationStroke,
                        onEraseAt = viewModel::eraseAnnotationAt,
                        onUndo = viewModel::undoAnnotation,
                        onRedo = viewModel::redoAnnotation,
                        onClearAll = viewModel::clearActivePageAnnotations,
                        onDone = { viewModel.navigateToStep(ScannerStep.DOCUMENT_REVIEW) }
                    )
                } else {
                    LaunchedEffect(uiState.step, activePage?.id) {
                        viewModel.navigateToStep(ScannerStep.DOCUMENT_REVIEW)
                    }
                }
            }

            ScannerStep.EXPORT -> {
                ScannerExportView(
                    pages = uiState.pages,
                    documentName = uiState.documentName,
                    exportFormat = uiState.exportFormat,
                    makeSearchablePdf = uiState.makeSearchablePdf,
                    preparedExport = uiState.preparedExport,
                    statusMessage = uiState.statusMessage,
                    onBack = { viewModel.navigateToStep(ScannerStep.DOCUMENT_REVIEW) },
                    onDocumentNameChange = viewModel::updateDocumentName,
                    onExportFormatChange = viewModel::setExportFormat,
                    onMakeSearchablePdfChange = viewModel::setMakeSearchablePdf,
                    onSaveToDevice = {
                        viewModel.prepareExport(context.cacheDir) { prepared ->
                            pendingSaveFilePath = prepared.primaryFile.absolutePath
                            saveDocumentLauncher.launch(prepared.displayFileName)
                        }
                    },
                    onShareDocument = {
                        viewModel.prepareExport(context.cacheDir) { prepared ->
                            val intent = if (
                                prepared.format != ScannerExportFormat.PDF &&
                                prepared.individualImages.isNotEmpty()
                            ) {
                                ScannerShareHelper.buildShareMultipleImagesIntent(
                                    context = context,
                                    files = prepared.individualImages.map { it.file },
                                    mimeType = prepared.format.mimeType,
                                    title = "Share Scanned Pages"
                                )
                            } else {
                                ScannerShareHelper.buildShareSingleFileIntent(
                                    context = context,
                                    file = prepared.primaryFile,
                                    mimeType = prepared.primaryMimeType,
                                    title = "Share Scanned PDF"
                                )
                            }
                            launchShareIntent(intent)
                        }
                    },
                    onShareIndividualPage = { pageId ->
                        val fmt = if (uiState.exportFormat == ScannerExportFormat.PNG) {
                            ScannerExportFormat.PNG
                        } else {
                            ScannerExportFormat.JPG
                        }
                        viewModel.exportSinglePageToFile(context.cacheDir, pageId, fmt) { file, mime ->
                            launchShareIntent(
                                ScannerShareHelper.buildShareSingleFileIntent(
                                    context = context,
                                    file = file,
                                    mimeType = mime,
                                    title = "Share Scanned Page"
                                )
                            )
                        }
                    },
                    onStartNewScan = {
                        viewModel.resetSession()
                    }
                )
            }
        }

        // Error & Retry Banner
        val errorMsg = uiState.errorMessage
        if (!errorMsg.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(FlippSpacing.PageMargin)
                    .padding(bottom = 72.dp)
            ) {
                CandyShadowSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp)
                        .testTag("scanner_error_banner"),
                    containerColor = colors.candyCoral,
                    borderColor = MaterialTheme.colorScheme.outline,
                    shadowColor = colors.shadow,
                    shadowOffset = FlippShadow.Md,
                    shape = RoundedCornerShape(FlippRadius.Md)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(FlippSpacing.GutterMd),
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)
                    ) {
                        Text(
                            text = errorMsg,
                            style = FlippTheme.typography.titleMd,
                            color = colors.onCandyCoral
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm)) {
                            CandyPillButton(
                                text = "Retry",
                                onClick = viewModel::retryLastAction,
                                containerColor = colors.candyYellow,
                                contentColor = colors.onCandyYellow,
                                visualHeight = 36.dp,
                                testTag = "scanner_error_retry_button"
                            )
                            CandyPillButton(
                                text = "Dismiss",
                                onClick = viewModel::clearError,
                                containerColor = colors.surfaceContainerLowest,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                visualHeight = 36.dp,
                                testTag = "scanner_error_dismiss_button"
                            )
                        }
                    }
                }
            }
        }

        // Processing Overlay
        if (uiState.isBusy) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(InkColor.copy(alpha = 0.45f))
                    .testTag("scanner_busy_overlay"),
                contentAlignment = Alignment.Center
            ) {
                CandyShadowSurface(
                    modifier = Modifier
                        .widthIn(max = 320.dp)
                        .padding(FlippSpacing.PageMargin),
                    containerColor = colors.surfaceContainerLowest,
                    borderColor = MaterialTheme.colorScheme.outline,
                    shadowColor = colors.shadow,
                    shadowOffset = FlippShadow.Md,
                    shape = RoundedCornerShape(FlippRadius.Lg)
                ) {
                    Column(
                        modifier = Modifier.padding(FlippSpacing.GutterLg),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
                    ) {
                        CandyLoadingSpinner(size = 40.dp)
                        Text(
                            text = uiState.busyMessage.ifBlank { "Processing..." },
                            style = FlippTheme.typography.titleMd,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val progress = uiState.progressFraction
                        if (progress != null) {
                            val reducedMotion = rememberPrefersReducedMotion()
                            val clamped = progress.coerceIn(0f, 1f)
                            var monotonicTarget by remember { mutableFloatStateOf(clamped) }
                            monotonicTarget = if (monotonicTarget >= 0.995f && clamped <= 0.05f) {
                                clamped
                            } else {
                                maxOf(monotonicTarget, clamped)
                            }
                            val animatedProgress by animateFloatAsState(
                                targetValue = monotonicTarget,
                                animationSpec = FlippMotion.progressFloatSpec(reducedMotion),
                                label = "scannerProgress"
                            )
                            val pct = kotlin.math.round(animatedProgress * 100f).toInt().coerceIn(0, 100)
                            LinearProgressIndicator(
                                progress = { animatedProgress },
                                color = colors.candyMint,
                                trackColor = colors.surfaceContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape)
                                    .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, CircleShape)
                            )
                            Text(
                                text = "$pct%",
                                style = FlippTheme.typography.monoSm,
                                color = colors.onSurfaceVariant
                            )
                        }
                        CandyPillButton(
                            text = stringResource(R.string.action_cancel),
                            onClick = viewModel::cancelActiveWork,
                            containerColor = colors.surfaceContainerLow,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            visualHeight = 38.dp,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "scanner_cancel_busy_button"
                        )
                    }
                }
            }
        }
    }

    // Confirm Discard Session Dialog
    if (uiState.showDiscardDialog) {
        AlertDialog(
            onDismissRequest = {
                genieRegistry?.clearBackButtonExit()
                viewModel.dismissDiscardConfirmation()
            },
            containerColor = colors.surfaceContainerLowest,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = colors.onSurfaceVariant,
            title = {
                Text(
                    text = "Discard scanned pages?",
                    style = FlippTheme.typography.headlineMd
                )
            },
            text = {
                Text(
                    text = "You have ${uiState.pages.size} ${if (uiState.pages.size == 1) "page" else "pages"} in this session. Leaving will clear temporary scan files.",
                    style = FlippTheme.typography.bodyMd
                )
            },
            confirmButton = {
                CandyPillButton(
                    text = "Discard",
                    onClick = {
                        viewModel.resetSession()
                        onBack()
                    },
                    containerColor = colors.candyCoral,
                    contentColor = colors.onCandyCoral,
                    visualHeight = 40.dp,
                    testTag = "discard_confirm_button"
                )
            },
            dismissButton = {
                CandyPillButton(
                    text = "Keep Editing",
                    onClick = {
                        genieRegistry?.clearBackButtonExit()
                        viewModel.dismissDiscardConfirmation()
                    },
                    containerColor = colors.surfaceContainerLow,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    visualHeight = 40.dp,
                    testTag = "discard_cancel_button"
                )
            }
        )
    }

    // Confirm Page Delete Dialog
    if (uiState.pendingDeletePageId != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDeletePageDialog,
            containerColor = colors.surfaceContainerLowest,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = colors.onSurfaceVariant,
            title = {
                Text(
                    text = "Delete this page?",
                    style = FlippTheme.typography.headlineMd
                )
            },
            text = {
                Text(
                    text = "This removes the page from your current document.",
                    style = FlippTheme.typography.bodyMd
                )
            },
            confirmButton = {
                CandyPillButton(
                    text = "Delete",
                    onClick = viewModel::confirmDeletePage,
                    containerColor = colors.candyCoral,
                    contentColor = colors.onCandyCoral,
                    visualHeight = 40.dp,
                    testTag = "delete_page_confirm_button"
                )
            },
            dismissButton = {
                CandyPillButton(
                    text = "Cancel",
                    onClick = viewModel::dismissDeletePageDialog,
                    containerColor = colors.surfaceContainerLow,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    visualHeight = 40.dp,
                    testTag = "delete_page_cancel_button"
                )
            }
        )
    }
}
