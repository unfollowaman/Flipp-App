package com.example.scanner.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.AppLogger
import com.example.navigation.LocalGenieAnchorRegistry
import com.example.navigation.trackGenieBackButtonBounds
import com.example.scanner.AutoCaptureStabilityTracker
import com.example.scanner.DocumentEdgeDetector
import com.example.scanner.DocumentQuad
import com.example.scanner.ScannerFlashMode
import com.example.ui.components.CandyIconButton
import com.example.ui.components.CandyIcons
import com.example.ui.components.CandyPillButton
import com.example.ui.components.CandyShadowSurface
import com.example.ui.theme.FlippBorders
import com.example.ui.theme.FlippRadius
import com.example.ui.theme.FlippShadow
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Minimal, focused offline CameraX scanning experience with:
 * - Live document boundary detection & visual quad overlay
 * - Optional hands-free auto-capture that never blocks manual shutter capture
 * - Flash toggle, gallery/PDF import, and quick jump to multi-page review
 * - Graceful CAMERA permission rationale, denied, and settings fallback states
 */
@Composable
fun ScannerCameraView(
    pageCount: Int,
    isReplacingPage: Boolean,
    flashMode: ScannerFlashMode,
    autoCaptureEnabled: Boolean,
    liveQuad: DocumentQuad?,
    autoCaptureProgress: Float,
    isBusy: Boolean,
    onBack: () -> Unit,
    onToggleFlash: () -> Unit,
    onToggleAutoCapture: (Boolean) -> Unit,
    onLiveDetection: (DocumentQuad?, Float) -> Unit,
    onCreateCaptureFile: () -> File,
    onPhotoCaptured: (File, DocumentQuad?) -> Unit,
    onCaptureError: (String) -> Unit,
    onImportClick: () -> Unit,
    onOpenReview: () -> Unit,
    permissionGrantedOverride: Boolean? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasCameraPermission by remember {
        mutableStateOf(
            permissionGrantedOverride ?: (
                ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
                )
        )
    }
    var permissionRequestedOnce by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionRequestedOnce = true
        hasCameraPermission = granted
    }

    LaunchedEffect(permissionGrantedOverride) {
        if (permissionGrantedOverride != null) {
            hasCameraPermission = permissionGrantedOverride
        }
    }

    DisposableEffect(lifecycleOwner, permissionGrantedOverride) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && permissionGrantedOverride == null) {
                hasCameraPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    if (!hasCameraPermission) {
        CameraPermissionGate(
            permissionDenied = permissionRequestedOnce,
            pageCount = pageCount,
            onBack = onBack,
            onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
            onOpenSettings = { openAppSettings(context) },
            onImportClick = onImportClick,
            onOpenReview = onOpenReview
        )
        return
    }

    ScannerCameraActiveViewport(
        pageCount = pageCount,
        isReplacingPage = isReplacingPage,
        flashMode = flashMode,
        autoCaptureEnabled = autoCaptureEnabled,
        liveQuad = liveQuad,
        autoCaptureProgress = autoCaptureProgress,
        isBusy = isBusy,
        onBack = onBack,
        onToggleFlash = onToggleFlash,
        onToggleAutoCapture = onToggleAutoCapture,
        onLiveDetection = onLiveDetection,
        onCreateCaptureFile = onCreateCaptureFile,
        onPhotoCaptured = onPhotoCaptured,
        onCaptureError = onCaptureError,
        onImportClick = onImportClick,
        onOpenReview = onOpenReview
    )
}

@Composable
private fun CameraPermissionGate(
    permissionDenied: Boolean,
    pageCount: Int,
    onBack: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onImportClick: () -> Unit,
    onOpenReview: () -> Unit
) {
    val colors = FlippTheme.colors
    val genieRegistry = LocalGenieAnchorRegistry.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(FlippSpacing.PageMargin),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CandyIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                onClick = {
                    genieRegistry?.armBackButtonExit()
                    onBack()
                },
                modifier = Modifier.trackGenieBackButtonBounds(),
                testTag = "scanner_back_button"
            )
            if (pageCount > 0) {
                CandyPillButton(
                    text = "$pageCount ${if (pageCount == 1) "Page" else "Pages"}",
                    onClick = onOpenReview,
                    containerColor = colors.candyMint,
                    contentColor = colors.onCandyMint,
                    visualHeight = 40.dp,
                    testTag = "scanner_review_pages_pill"
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        CandyShadowSurface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .testTag("camera_permission_card"),
            containerColor = colors.surfaceContainerLowest,
            borderColor = MaterialTheme.colorScheme.outline,
            shadowColor = colors.shadow,
            shadowOffset = FlippShadow.Md,
            shape = RoundedCornerShape(FlippRadius.Lg)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FlippSpacing.GutterXl),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(FlippSpacing.GutterMd)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(FlippRadius.Md))
                        .background(colors.candyYellow)
                        .border(FlippBorders.Ui, MaterialTheme.colorScheme.outline, RoundedCornerShape(FlippRadius.Md)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = CandyIcons.DocumentScanner,
                        contentDescription = null,
                        tint = colors.onCandyYellow,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Text(
                    text = if (permissionDenied) "Camera Permission Needed" else "Scan Documents Offline",
                    style = FlippTheme.typography.headlineMd,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = if (permissionDenied) {
                        "Camera access is currently disabled. Grant camera permission to scan paper pages, or import existing PDFs and photos right away."
                    } else {
                        "Flipp uses your camera strictly on-device to detect page edges and create A4 PDFs. Photos are never uploaded."
                    },
                    style = FlippTheme.typography.bodyMd,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                CandyPillButton(
                    text = "Allow Camera Access",
                    leadingIcon = CandyIcons.CameraAlt,
                    onClick = onRequestPermission,
                    containerColor = colors.candyYellow,
                    contentColor = colors.onCandyYellow,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "grant_camera_permission_button"
                )

                if (permissionDenied) {
                    CandyPillButton(
                        text = "Open App Settings",
                        onClick = onOpenSettings,
                        containerColor = colors.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "open_camera_settings_button"
                    )
                }

                CandyPillButton(
                    text = "Import PDF or Images Instead",
                    leadingIcon = CandyIcons.Image,
                    onClick = onImportClick,
                    containerColor = colors.candyBlue,
                    contentColor = colors.onCandyBlue,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "permission_import_fallback_button"
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ScannerCameraActiveViewport(
    pageCount: Int,
    isReplacingPage: Boolean,
    flashMode: ScannerFlashMode,
    autoCaptureEnabled: Boolean,
    liveQuad: DocumentQuad?,
    autoCaptureProgress: Float,
    isBusy: Boolean,
    onBack: () -> Unit,
    onToggleFlash: () -> Unit,
    onToggleAutoCapture: (Boolean) -> Unit,
    onLiveDetection: (DocumentQuad?, Float) -> Unit,
    onCreateCaptureFile: () -> File,
    onPhotoCaptured: (File, DocumentQuad?) -> Unit,
    onCaptureError: (String) -> Unit,
    onImportClick: () -> Unit,
    onOpenReview: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = FlippTheme.colors
    val genieRegistry = LocalGenieAnchorRegistry.current

    var cameraUnavailableMessage by remember { mutableStateOf<String?>(null) }
    val imageCaptureRef = remember { mutableStateOf<ImageCapture?>(null) }
    val cameraProviderRef = remember { mutableStateOf<ProcessCameraProvider?>(null) }
    val isDisposed = remember { AtomicBoolean(false) }
    val captureInFlight = remember { AtomicBoolean(false) }
    val stabilityTracker = remember { AutoCaptureStabilityTracker() }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    val latestAutoEnabled by rememberUpdatedState(autoCaptureEnabled)
    val latestIsBusy by rememberUpdatedState(isBusy)
    val latestLiveQuad by rememberUpdatedState(liveQuad)
    val latestOnLiveDetection by rememberUpdatedState(onLiveDetection)
    val latestOnPhotoCaptured by rememberUpdatedState(onPhotoCaptured)
    val latestOnCaptureError by rememberUpdatedState(onCaptureError)

    fun triggerShutterCapture() {
        if (isDisposed.get()) return
        val capture = imageCaptureRef.value
        if (capture == null) {
            latestOnCaptureError("Camera is still initializing. Please try again.")
            return
        }
        if (!captureInFlight.compareAndSet(false, true)) return

        val outputFile = try {
            onCreateCaptureFile()
        } catch (e: Exception) {
            captureInFlight.set(false)
            AppLogger.e("ScannerCameraView", "Failed creating capture file", e)
            latestOnCaptureError("Unable to prepare temporary file for capture.")
            return
        }

        val hintQuad = latestLiveQuad
        val outputOptions = ImageCapture.OutputFileOptions.Builder(outputFile).build()
        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    captureInFlight.set(false)
                    if (!outputFile.isFile || outputFile.length() <= 0L) {
                        outputFile.delete()
                        latestOnCaptureError("Captured photo was empty. Please try again.")
                        return
                    }
                    stabilityTracker.reset(System.currentTimeMillis())
                    latestOnPhotoCaptured(outputFile, hintQuad)
                }

                override fun onError(exception: ImageCaptureException) {
                    captureInFlight.set(false)
                    outputFile.delete()
                    AppLogger.e("ScannerCameraView", "Photo capture failed", exception)
                    latestOnCaptureError("Capture failed. Please hold steady and try again.")
                }
            }
        )
    }

    LaunchedEffect(flashMode) {
        imageCaptureRef.value?.flashMode = when (flashMode) {
            ScannerFlashMode.OFF -> ImageCapture.FLASH_MODE_OFF
            ScannerFlashMode.ON -> ImageCapture.FLASH_MODE_ON
            ScannerFlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
        }
    }

    DisposableEffect(lifecycleOwner) {
        onDispose {
            isDisposed.set(true)
            imageCaptureRef.value = null
            try {
                cameraProviderRef.value?.unbindAll()
            } catch (_: Exception) {
            }
            cameraProviderRef.value = null
            try {
                analysisExecutor.shutdownNow()
            } catch (_: Exception) {
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(InkColor)
            .testTag("scanner_camera_viewport")
    ) {
        if (cameraUnavailableMessage == null) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { viewContext ->
                    val previewView = PreviewView(viewContext).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        implementationMode = PreviewView.ImplementationMode.PERFORMANCE
                    }
                    val providerFuture = ProcessCameraProvider.getInstance(viewContext)
                    providerFuture.addListener(
                        {
                            if (isDisposed.get() || analysisExecutor.isShutdown) return@addListener
                            try {
                                val cameraProvider = providerFuture.get()
                                if (isDisposed.get() || analysisExecutor.isShutdown) return@addListener
                                cameraProviderRef.value = cameraProvider
                                val preview = Preview.Builder().build().also {
                                    it.surfaceProvider = previewView.surfaceProvider
                                }
                                val capture = ImageCapture.Builder()
                                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                                    .setFlashMode(
                                        when (flashMode) {
                                            ScannerFlashMode.OFF -> ImageCapture.FLASH_MODE_OFF
                                            ScannerFlashMode.ON -> ImageCapture.FLASH_MODE_ON
                                            ScannerFlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
                                        }
                                    )
                                    .build()
                                imageCaptureRef.value = capture

                                val analysis = ImageAnalysis.Builder()
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()
                                analysis.setAnalyzer(analysisExecutor) { proxy ->
                                    if (isDisposed.get() || analysisExecutor.isShutdown) {
                                        proxy.close()
                                        return@setAnalyzer
                                    }
                                    analyzeFrameForEdges(
                                        proxy = proxy,
                                        tracker = stabilityTracker,
                                        isBusy = latestIsBusy || captureInFlight.get(),
                                        autoEnabled = latestAutoEnabled,
                                        onResult = { quad, progress, shouldCapture ->
                                            ContextCompat.getMainExecutor(viewContext).execute {
                                                if (isDisposed.get() || analysisExecutor.isShutdown) return@execute
                                                latestOnLiveDetection(quad, progress)
                                                if (shouldCapture && !latestIsBusy && !captureInFlight.get()) {
                                                    triggerShutterCapture()
                                                }
                                            }
                                        }
                                    )
                                }

                                cameraProvider.unbindAll()
                                val selector = if (cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                                    CameraSelector.DEFAULT_BACK_CAMERA
                                } else {
                                    CameraSelector.DEFAULT_FRONT_CAMERA
                                }
                                cameraProvider.bindToLifecycle(
                                    lifecycleOwner,
                                    selector,
                                    preview,
                                    capture,
                                    analysis
                                )
                            } catch (e: Exception) {
                                if (!isDisposed.get()) {
                                    AppLogger.e("ScannerCameraView", "Failed to bind CameraX", e)
                                    cameraUnavailableMessage = "Camera preview is unavailable on this device. You can still import PDFs or images."
                                }
                            }
                        },
                        ContextCompat.getMainExecutor(viewContext)
                    )
                    previewView
                }
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(FlippSpacing.GutterXl),
                contentAlignment = Alignment.Center
            ) {
                CandyShadowSurface(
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
                        Text(
                            text = "Camera Unavailable",
                            style = FlippTheme.typography.headlineMd,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = cameraUnavailableMessage.orEmpty(),
                            style = FlippTheme.typography.bodyMd,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        CandyPillButton(
                            text = "Import PDF or Images",
                            leadingIcon = CandyIcons.Image,
                            onClick = onImportClick,
                            containerColor = colors.candyYellow,
                            contentColor = colors.onCandyYellow
                        )
                    }
                }
            }
        }

        // Live document edge overlay on Canvas (non-intrusive, crisp Candy Yellow + Pink)
        if (liveQuad != null && cameraUnavailableMessage == null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val tl = Offset(liveQuad.topLeft.x * size.width, liveQuad.topLeft.y * size.height)
                val tr = Offset(liveQuad.topRight.x * size.width, liveQuad.topRight.y * size.height)
                val br = Offset(liveQuad.bottomRight.x * size.width, liveQuad.bottomRight.y * size.height)
                val bl = Offset(liveQuad.bottomLeft.x * size.width, liveQuad.bottomLeft.y * size.height)

                val path = Path().apply {
                    moveTo(tl.x, tl.y)
                    lineTo(tr.x, tr.y)
                    lineTo(br.x, br.y)
                    lineTo(bl.x, bl.y)
                    close()
                }
                drawPath(path = path, color = colors.candyYellow.copy(alpha = 0.16f))
                drawPath(
                    path = path,
                    color = colors.candyYellow,
                    style = Stroke(width = 3.5.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round)
                )
                listOf(tl, tr, br, bl).forEach { corner ->
                    drawCircle(color = InkColor, radius = 8.dp.toPx(), center = corner)
                    drawCircle(color = colors.candyYellow, radius = 5.5.dp.toPx(), center = corner)
                }
            }
        }

        // Minimal Top Overlay Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = FlippSpacing.GutterLg, vertical = FlippSpacing.GutterMd),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CandyIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Exit scanner",
                onClick = {
                    genieRegistry?.armBackButtonExit()
                    onBack()
                },
                modifier = Modifier.trackGenieBackButtonBounds(),
                containerColor = colors.surfaceContainerLowest,
                contentColor = MaterialTheme.colorScheme.onSurface,
                testTag = "scanner_back_button"
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterSm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Auto / Manual capture pill
                CandyPillButton(
                    text = if (autoCaptureEnabled) "Auto" else "Manual",
                    onClick = { onToggleAutoCapture(!autoCaptureEnabled) },
                    containerColor = if (autoCaptureEnabled) colors.candyMint else colors.surfaceContainerLowest,
                    contentColor = if (autoCaptureEnabled) colors.onCandyMint else MaterialTheme.colorScheme.onSurface,
                    visualHeight = 40.dp,
                    testTag = "scanner_auto_capture_toggle"
                )

                // Flash toggle
                CandyIconButton(
                    icon = if (flashMode == ScannerFlashMode.OFF) CandyIcons.FlashOff else CandyIcons.FlashOn,
                    contentDescription = "Flash ${flashMode.label}",
                    onClick = onToggleFlash,
                    containerColor = if (flashMode == ScannerFlashMode.OFF) colors.surfaceContainerLowest else colors.candyYellow,
                    contentColor = if (flashMode == ScannerFlashMode.OFF) MaterialTheme.colorScheme.onSurface else colors.onCandyYellow,
                    testTag = "scanner_flash_toggle"
                )
            }
        }

        // Subtle live guidance pill
        val hintText = when {
            isReplacingPage -> "Scan replacement page"
            liveQuad != null && autoCaptureEnabled && autoCaptureProgress > 0.25f -> "Hold steady — capturing..."
            liveQuad != null -> "Document detected — tap shutter or hold steady"
            else -> "Position document inside frame"
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 128.dp)
                .clip(CircleShape)
                .background(InkColor.copy(alpha = 0.78f))
                .border(1.5.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            Text(
                text = hintText,
                style = FlippTheme.typography.labelMd,
                color = Color.White
            )
        }

        // Minimal Bottom Camera Dock (Import | Shutter | Pages Review)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(InkColor.copy(alpha = 0.65f))
                .navigationBarsPadding()
                .padding(horizontal = FlippSpacing.GutterXl, vertical = FlippSpacing.GutterLg),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Gallery / PDF Import button
            CandyIconButton(
                icon = CandyIcons.Image,
                contentDescription = "Import PDF or images",
                onClick = onImportClick,
                containerColor = colors.candyBlue,
                contentColor = colors.onCandyBlue,
                testTag = "scanner_import_button"
            )

            // Tactile Candy Brutalism Shutter Button with auto-capture stability arc
            val shutterInteraction = remember { MutableInteractionSource() }
            val shutterPressed by shutterInteraction.collectIsPressedAsState()
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .semantics { contentDescription = "Capture document photo" }
                    .testTag("scanner_shutter_button")
                    .clickable(
                        enabled = !isBusy && cameraUnavailableMessage == null,
                        interactionSource = shutterInteraction,
                        indication = ripple(bounded = false, radius = 38.dp),
                        role = Role.Button,
                        onClickLabel = "Capture document",
                        onClick = { triggerShutterCapture() }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        color = if (shutterPressed) colors.candyYellow else Color.White,
                        radius = size.minDimension / 2f
                    )
                    drawCircle(
                        color = InkColor,
                        radius = size.minDimension / 2f - 2.dp.toPx(),
                        style = Stroke(width = 3.dp.toPx())
                    )
                    if (autoCaptureEnabled && autoCaptureProgress > 0f) {
                        drawArc(
                            color = colors.shadowPink,
                            startAngle = -90f,
                            sweepAngle = 360f * autoCaptureProgress.coerceIn(0f, 1f),
                            useCenter = false,
                            style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(colors.candyYellow)
                        .border(FlippBorders.Ui, InkColor, CircleShape)
                )
            }

            // Page counter / Done pill
            if (pageCount > 0) {
                CandyPillButton(
                    text = "$pageCount ➔",
                    onClick = onOpenReview,
                    containerColor = colors.candyMint,
                    contentColor = colors.onCandyMint,
                    visualHeight = 44.dp,
                    testTag = "scanner_review_pages_pill"
                )
            } else {
                Spacer(modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp))
            }
        }
    }
}

private fun analyzeFrameForEdges(
    proxy: ImageProxy,
    tracker: AutoCaptureStabilityTracker,
    isBusy: Boolean,
    autoEnabled: Boolean,
    onResult: (DocumentQuad?, Float, Boolean) -> Unit
) {
    try {
        if (isBusy) return
        val yPlane = proxy.planes.firstOrNull() ?: return
        val detected = DocumentEdgeDetector.detectFromYPlane(
            yBuffer = yPlane.buffer,
            width = proxy.width,
            height = proxy.height,
            rowStride = yPlane.rowStride,
            rotationDegrees = proxy.imageInfo.rotationDegrees
        )
        val update = tracker.onFrame(detected, System.currentTimeMillis())
        onResult(
            update.smoothedQuad,
            update.stabilityProgress,
            autoEnabled && update.shouldAutoCapture
        )
    } catch (_: Exception) {
        // Ignore transient camera frame conversion errors
    } finally {
        proxy.close()
    }
}

private fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
    }
}
