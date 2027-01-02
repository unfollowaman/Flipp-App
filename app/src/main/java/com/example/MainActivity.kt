package com.example

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.intent.IncomingFileRequest
import com.example.intent.IntentIntakeParser
import com.example.navigation.ActiveGenieTransition
import com.example.navigation.ActiveNozzleGulp
import com.example.navigation.FlippDestination
import com.example.navigation.FlippNavigationViewModel
import com.example.navigation.GenieAnchorRegistry
import com.example.navigation.GenieDirection
import com.example.navigation.GenieMeshCanvasOverlay
import com.example.navigation.GenieNozzleGulpOverlay
import com.example.navigation.GeniePlaybackTracker
import com.example.navigation.GenieRect
import com.example.navigation.LocalGenieAnchorRegistry
import com.example.navigation.LocalHostedInFlippNav
import com.example.navigation.NavigationDirection
import com.example.navigation.PredictiveBackBackdropScrim
import com.example.navigation.ReverseGeniePending
import com.example.navigation.defaultTopLeftBackFallbackRect
import com.example.navigation.flippDestinationTransform
import com.example.navigation.predictiveBackPreviewTransform
import com.example.scanner.ui.PdfScannerScreen
import com.example.screens.CandyHomeScreen
import com.example.screens.FilesHubScreen
import com.example.screens.FlippBottomNavBar
import com.example.screens.FlippNavigationRail
import com.example.screens.FlippQuickMenuSheet
import com.example.screens.FlippTopShellHeader
import com.example.screens.IncomingFileActionSheet
import com.example.screens.OpenSourceLicensesScreen
import com.example.screens.RootTab
import com.example.screens.SettingsScreen
import com.example.screens.ToolsDirectoryScreen
import com.example.ui.theme.FlippMotion
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.rememberPrefersReducedMotion
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

val PAGE_NUM_POSITIONS_LIST = listOf(
    Pair("top-left", "Top Left"),
    Pair("top-center", "Top Center"),
    Pair("top-right", "Top Right"),
    Pair("bottom-left", "Bottom Left"),
    Pair("bottom-center", "Bottom Center"),
    Pair("bottom-right", "Bottom Right")
)

val WATERMARK_POSITIONS_LIST = listOf(
    Pair("top-left", "Top Left"),
    Pair("top-center", "Top Center"),
    Pair("top-right", "Top Right"),
    Pair("center", "Center"),
    Pair("bottom-left", "Bottom Left"),
    Pair("bottom-center", "Bottom Center"),
    Pair("bottom-right", "Bottom Right")
)

val WATERMARK_COLORS_LIST = listOf(
    Pair("#000000", "Black"),
    Pair("#FFFFFF", "White"),
    Pair("#FF0000", "Red"),
    Pair("#0000FF", "Blue")
)

class MainActivity : ComponentActivity() {
    private var incomingIntentSignal by mutableStateOf<Pair<Int, Intent?>>(0 to null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch(Dispatchers.IO) {
            clearStaleScratchFiles(applicationContext)
        }
        if (savedInstanceState == null && IntentIntakeParser.isIntakeAction(intent?.action)) {
            incomingIntentSignal = 1 to intent
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                scrim = AndroidColor.TRANSPARENT,
                darkScrim = AndroidColor.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                scrim = AndroidColor.TRANSPARENT,
                darkScrim = AndroidColor.TRANSPARENT
            )
        )
        setContent {
            MyApplicationTheme {
                MainApp(
                    incomingIntent = incomingIntentSignal.second,
                    incomingIntentToken = incomingIntentSignal.first
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (IntentIntakeParser.isIntakeAction(intent.action)) {
            incomingIntentSignal = (incomingIntentSignal.first + 1) to intent
        }
    }
}

@Composable
fun MainApp(
    navViewModel: FlippNavigationViewModel = viewModel(),
    toolSessionViewModel: ToolSessionViewModel = viewModel(),
    incomingIntent: Intent? = null,
    incomingIntentToken: Int = 0
) {
    val navState by navViewModel.uiState.collectAsStateWithLifecycle()
    val sessionFiles by toolSessionViewModel.sessionFiles.collectAsStateWithLifecycle()
    val reducedMotion = rememberPrefersReducedMotion()
    val tabStateHolder = rememberSaveableStateHolder()
    val context = LocalContext.current
    val density = LocalDensity.current
    val hostView = LocalView.current
    val isHardwareAccelerated = hostView.isHardwareAccelerated
    val topStatusInsetPx = WindowInsets.statusBars.getTop(density).toFloat()
    val appContext = remember(context) { context.applicationContext }
    val coroutineScope = rememberCoroutineScope()
    val genieRegistry = remember { GenieAnchorRegistry() }
    val detailCaptureLayer = rememberGraphicsLayer()
    val detailSurfaceColor = MaterialTheme.colorScheme.background
    val detailBorderColor = MaterialTheme.colorScheme.outline

    var predictiveBackProgress by remember { mutableFloatStateOf(0f) }
    var predictiveSwipeEdgeLeft by remember { mutableStateOf(true) }
    var showCancelActiveWorkDialog by remember { mutableStateOf(false) }
    var pendingCancelWorkGenieNozzle by remember { mutableStateOf<GenieRect?>(null) }
    var activeIncomingRequest by remember { mutableStateOf<IncomingFileRequest?>(null) }
    var lastProcessedIntentToken by rememberSaveable { mutableIntStateOf(0) }
    var hasPlayedHeroEntrance by rememberSaveable { mutableStateOf(false) }

    var activeGenieTransition by remember { mutableStateOf<ActiveGenieTransition?>(null) }
    var drainingExitTransition by remember { mutableStateOf<ActiveGenieTransition?>(null) }
    var reverseGeniePending by remember { mutableStateOf<ReverseGeniePending?>(null) }
    var activeNozzleGulp by remember { mutableStateOf<ActiveNozzleGulp?>(null) }
    val geniePlaybackTracker = remember { GeniePlaybackTracker() }
    val drainingPlaybackTracker = remember { GeniePlaybackTracker() }
    var nextGenieToken by remember { mutableIntStateOf(1) }
    var nextGulpToken by remember { mutableIntStateOf(1) }
    var suppressRootNavTransition by remember { mutableStateOf(false) }
    var isExitCaptureInFlight by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            activeGenieTransition?.bitmap?.let { bmp ->
                if (!bmp.isRecycled) bmp.recycle()
            }
            activeGenieTransition = null
            drainingExitTransition?.bitmap?.let { bmp ->
                if (!bmp.isRecycled) bmp.recycle()
            }
            drainingExitTransition = null
        }
    }

    LaunchedEffect(incomingIntentToken, incomingIntent) {
        if (incomingIntentToken > lastProcessedIntentToken && incomingIntent != null) {
            lastProcessedIntentToken = incomingIntentToken
            val parsed = IntentIntakeParser.inspectIncomingIntent(appContext, incomingIntent)
            if (parsed != null) {
                if (parsed.errorMessage == null) {
                    parsed.uris.forEach { uri ->
                        val pageCount = if (uri == parsed.primaryFile?.uri) parsed.primaryFile.pageCount else null
                        toolSessionViewModel.recordSessionUri(appContext, uri, pageCount)
                    }
                }
                activeIncomingRequest = parsed
            }
        }
    }

    LaunchedEffect(appContext) {
        toolSessionViewModel.pruneInaccessibleSessionFiles(appContext)
    }

    LaunchedEffect(reverseGeniePending?.token) {
        val pending = reverseGeniePending ?: return@LaunchedEffect
        withFrameNanos { }
        val captured = captureLayerBitmapSafe(detailCaptureLayer, isHardwareAccelerated)
        activeGenieTransition?.bitmap?.let { old ->
            if (!old.isRecycled) old.recycle()
        }
        activeGenieTransition = ActiveGenieTransition(
            token = pending.token,
            direction = GenieDirection.EMERGE_FROM_CARD,
            anchorRect = pending.anchorRect,
            bitmap = captured,
            fallbackSurfaceColor = detailSurfaceColor,
            fallbackBorderColor = detailBorderColor,
            seedSurfaceColor = pending.seedSurfaceColor,
            screenKey = pending.screenKey,
            initialProgress = 0f,
            targetProgress = 1f,
            durationMs = FlippMotion.GenieDurationMs
        )
        reverseGeniePending = null
    }

    val recordSessionFile: (Uri, Int?) -> Unit = remember(toolSessionViewModel, appContext) {
        { uri, pageCount ->
            toolSessionViewModel.recordSessionUri(appContext, uri, pageCount)
        }
    }

    val closeTopDetail: () -> Unit = remember(navViewModel, toolSessionViewModel) {
        {
            navViewModel.navigateBack { closedKey ->
                toolSessionViewModel.clearTool(closedKey)
            }
        }
    }

    val commitDetailExit: (GenieRect?) -> Unit = { nozzleRect ->
        if (!reducedMotion && nozzleRect != null) {
            if (!isExitCaptureInFlight) {
                isExitCaptureInFlight = true
                val transitionToken = nextGenieToken++
                coroutineScope.launch {
                    try {
                        val captured = captureLayerBitmapSafe(detailCaptureLayer, isHardwareAccelerated)
                        activeGenieTransition?.bitmap?.let { old ->
                            if (!old.isRecycled) old.recycle()
                        }
                        suppressRootNavTransition = true
                        reverseGeniePending = null
                        activeGenieTransition = ActiveGenieTransition(
                            token = transitionToken,
                            direction = GenieDirection.SUCTION_TO_BACK_BUTTON,
                            anchorRect = nozzleRect,
                            bitmap = captured,
                            fallbackSurfaceColor = detailSurfaceColor,
                            fallbackBorderColor = detailBorderColor
                        )
                        closeTopDetail()
                    } finally {
                        isExitCaptureInFlight = false
                    }
                }
            }
        } else {
            suppressRootNavTransition = false
            closeTopDetail()
        }
    }

    val attemptCloseTopDetail: () -> Unit = {
        val inFlightReverse = activeGenieTransition?.takeIf {
            it.direction == GenieDirection.EMERGE_FROM_CARD &&
                it.targetProgress > it.initialProgress
        }
        val pendingReverse = reverseGeniePending
        if (!reducedMotion && inFlightReverse != null && !toolSessionViewModel.hasActiveProcessingWork()) {
            genieRegistry.clearBackButtonExit()
            val liveProgress = (geniePlaybackTracker.progressFor(inFlightReverse.token)
                ?: inFlightReverse.initialProgress).coerceIn(0.06f, 0.98f)
            val reverseMs = (FlippMotion.GenieDurationMs * liveProgress)
                .roundToInt()
                .coerceIn(95, FlippMotion.GenieDurationMs)
            reverseGeniePending = null
            suppressRootNavTransition = true
            // Keep existing bitmap alive and reverse smoothly back into the origin card
            activeGenieTransition = inFlightReverse.copy(
                token = nextGenieToken++,
                initialProgress = liveProgress,
                targetProgress = 0f,
                durationMs = reverseMs
            )
            closeTopDetail()
        } else if (pendingReverse != null && !toolSessionViewModel.hasActiveProcessingWork()) {
            genieRegistry.clearBackButtonExit()
            reverseGeniePending = null
            suppressRootNavTransition = true
            closeTopDetail()
        } else {
            val fromBackButton = genieRegistry.consumeBackButtonExit()
            val nozzleRect = if (fromBackButton) {
                genieRegistry.backButtonBounds ?: defaultTopLeftBackFallbackRect(
                    density = density.density,
                    topInsetPx = topStatusInsetPx
                )
            } else {
                null
            }
            if (toolSessionViewModel.hasActiveProcessingWork()) {
                pendingCancelWorkGenieNozzle = nozzleRect
                showCancelActiveWorkDialog = true
            } else {
                commitDetailExit(nozzleRect)
            }
        }
    }

    val openTool: (String) -> Unit = { key ->
        val armedLaunch = genieRegistry.consumeArmedCardLaunch(key)
        val cardOrigin = armedLaunch?.rect
        genieRegistry.clearBackButtonExit()
        activeNozzleGulp = null
        if (!reducedMotion && cardOrigin != null) {
            val active = activeGenieTransition
            if (active != null &&
                active.direction == GenieDirection.EMERGE_FROM_CARD &&
                active.targetProgress < active.initialProgress &&
                active.screenKey == key
            ) {
                // Smoothly resume forward emergence from live reversal progress for the same card
                val currentP = (geniePlaybackTracker.progressFor(active.token)
                    ?: active.initialProgress).coerceIn(0.04f, 0.95f)
                val resumeMs = (FlippMotion.GenieDurationMs * (1f - currentP))
                    .roundToInt()
                    .coerceIn(85, FlippMotion.GenieDurationMs)
                reverseGeniePending = null
                suppressRootNavTransition = true
                activeGenieTransition = active.copy(
                    token = nextGenieToken++,
                    initialProgress = currentP,
                    targetProgress = 1f,
                    durationMs = resumeMs
                )
            } else {
                if (active != null) {
                    // Drain any in-flight plume cleanly to its destination instead of cutting off mid-air
                    val liveP = (geniePlaybackTracker.progressFor(active.token)
                        ?: active.initialProgress).coerceIn(0f, 1f)
                    val targetP = active.targetProgress
                    val remainingFrac = kotlin.math.abs(targetP - liveP).coerceIn(0.08f, 1f)
                    val drainMs = (140f * remainingFrac).roundToInt().coerceIn(60, 140)
                    drainingExitTransition?.bitmap?.let { oldDrain ->
                        if (!oldDrain.isRecycled && oldDrain !== active.bitmap) oldDrain.recycle()
                    }
                    drainingExitTransition = active.copy(
                        token = nextGenieToken++,
                        initialProgress = liveP,
                        targetProgress = targetP,
                        durationMs = drainMs
                    )
                    activeGenieTransition = null
                }
                suppressRootNavTransition = true
                reverseGeniePending = ReverseGeniePending(
                    token = nextGenieToken++,
                    screenKey = key,
                    anchorRect = cardOrigin,
                    seedSurfaceColor = armedLaunch.seedSurfaceColor
                )
            }
        } else {
            suppressRootNavTransition = false
        }
        navViewModel.openTool(key) { clearedKeys ->
            clearedKeys.forEach(toolSessionViewModel::clearTool)
        }
    }

    val openToolForFile: (String, Uri) -> Unit = remember(navViewModel, toolSessionViewModel, genieRegistry) {
        { key, uri ->
            genieRegistry.clearAllArmed()
            suppressRootNavTransition = false
            navViewModel.openTool(key, uri.toString()) { clearedKeys ->
                clearedKeys.forEach(toolSessionViewModel::clearTool)
            }
        }
    }

    val openToolForUris: (String, List<Uri>) -> Unit = remember(navViewModel, toolSessionViewModel, genieRegistry) {
        { key, uris ->
            genieRegistry.clearAllArmed()
            suppressRootNavTransition = false
            navViewModel.openToolWithUris(key, uris.map(Uri::toString)) { clearedKeys ->
                clearedKeys.forEach(toolSessionViewModel::clearTool)
            }
        }
    }

    val selectTab: (RootTab) -> Unit = remember(navViewModel, toolSessionViewModel, genieRegistry) {
        { tab ->
            genieRegistry.clearAllArmed()
            suppressRootNavTransition = false
            navViewModel.selectTab(tab) { clearedKeys ->
                clearedKeys.forEach(toolSessionViewModel::clearTool)
            }
        }
    }

    // Coordinated Predictive Back for top-level tool screens (Scanner owns its own internal steps & discard dialog).
    PredictiveBackHandler(
        enabled = navState.detailStack.isNotEmpty() &&
            !navState.isQuickMenuVisible &&
            activeIncomingRequest == null &&
            navState.currentToolKey != "pdf_scanner"
    ) { progressFlow ->
        try {
            progressFlow.collect { backEvent ->
                genieRegistry.clearBackButtonExit()
                predictiveSwipeEdgeLeft = backEvent.swipeEdge == BackEventCompat.EDGE_LEFT
                predictiveBackProgress = backEvent.progress
            }
            predictiveBackProgress = 0f
            attemptCloseTopDetail()
        } catch (_: CancellationException) {
            predictiveBackProgress = 0f
        }
    }

    // Return from secondary shell tabs (Tools / Files / Settings) back to Home on Back.
    PredictiveBackHandler(
        enabled = navState.detailStack.isEmpty() &&
            !navState.isQuickMenuVisible &&
            activeIncomingRequest == null &&
            navState.selectedTab != RootTab.HOME
    ) { progressFlow ->
        try {
            progressFlow.collect { backEvent ->
                genieRegistry.clearBackButtonExit()
                predictiveSwipeEdgeLeft = backEvent.swipeEdge == BackEventCompat.EDGE_LEFT
                predictiveBackProgress = backEvent.progress
            }
            predictiveBackProgress = 0f
            navViewModel.navigateBack()
        } catch (_: CancellationException) {
            predictiveBackProgress = 0f
        }
    }

    CompositionLocalProvider(
        LocalRecordSessionFile provides recordSessionFile,
        LocalGenieAnchorRegistry provides genieRegistry
    ) {
        val detailTransition = updateTransition(
            targetState = navState.currentDetail,
            label = "flippRootNavigator"
        )
        LaunchedEffect(detailTransition.currentState, detailTransition.targetState) {
            if (detailTransition.currentState == detailTransition.targetState) {
                suppressRootNavTransition = false
            }
        }

        val isRootToOrFromDetailRunning =
            detailTransition.currentState == null || detailTransition.targetState == null
        val isReverseGenieCoveringDetail = reverseGeniePending != null ||
            (activeGenieTransition?.direction == GenieDirection.EMERGE_FROM_CARD &&
                activeGenieTransition?.let { it.targetProgress > it.initialProgress } == true)
        val showLiveShellBackdrop = navState.currentDetail == null ||
            isRootToOrFromDetailRunning ||
            predictiveBackProgress > 0.001f ||
            reverseGeniePending != null ||
            activeGenieTransition != null ||
            drainingExitTransition != null

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            if (showLiveShellBackdrop) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface)
                        .predictiveBackPreviewTransform(
                            progress = if (
                                navState.currentDetail == null && navState.selectedTab != RootTab.HOME
                            ) {
                                predictiveBackProgress
                            } else {
                                0f
                            },
                            swipeEdgeLeft = predictiveSwipeEdgeLeft,
                            reducedMotion = reducedMotion
                        )
                ) {
                val latestOpenTool by rememberUpdatedState(openTool)
                val stableOpenTool = remember<(String) -> Unit> {
                    { key -> latestOpenTool(key) }
                }
                val stableOnHeroEntranceCompleted = remember<() -> Unit> {
                    { hasPlayedHeroEntrance = true }
                }
                val stableOnOpenFileActions = remember<(com.example.screens.SessionInspectedFile) -> Unit> {
                    { file -> activeIncomingRequest = IntentIntakeParser.requestFromSessionFile(file) }
                }
                val stableOnRemoveFile = remember<(Uri) -> Unit>(toolSessionViewModel) {
                    { uri -> toolSessionViewModel.removeSessionFile(uri) }
                }
                val stableOnClearFiles = remember<() -> Unit>(toolSessionViewModel) {
                    { toolSessionViewModel.clearSessionFiles() }
                }
                val stableOnOpenLicenses = remember<() -> Unit> {
                    { latestOpenTool(FlippDestination.KEY_OPEN_SOURCE_LICENSES) }
                }
                val isHomeHeroVisible = navState.selectedTab == RootTab.HOME &&
                    navState.currentDetail == null &&
                    !navState.isQuickMenuVisible &&
                    activeIncomingRequest == null &&
                    !showCancelActiveWorkDialog &&
                    activeGenieTransition == null &&
                    drainingExitTransition == null &&
                    reverseGeniePending == null &&
                    activeNozzleGulp == null

                FlippShellContent(
                        selectedTab = navState.selectedTab,
                        isHomeVisible = isHomeHeroVisible,
                        hasPlayedHeroEntrance = hasPlayedHeroEntrance,
                        onHeroEntranceCompleted = stableOnHeroEntranceCompleted,
                        tabStateHolder = tabStateHolder,
                        reducedMotion = reducedMotion,
                        sessionFiles = sessionFiles,
                        onMenuClick = navViewModel::openQuickMenu,
                        onTabSelected = selectTab,
                        onOpenTool = stableOpenTool,
                        onOpenToolForFile = openToolForFile,
                        onOpenFileActions = stableOnOpenFileActions,
                        onFileInspected = toolSessionViewModel::addSessionFile,
                        onRemoveFile = stableOnRemoveFile,
                        onClearFiles = stableOnClearFiles,
                        onThumbnailLoaded = toolSessionViewModel::updateSessionFileThumbnail,
                        onOpenLicenses = stableOnOpenLicenses
                    )

                    if (navState.currentDetail == null) {
                        FlippQuickMenuSheet(
                            visible = navState.isQuickMenuVisible,
                            onNavigateTab = selectTab,
                            onOpenTool = openTool,
                            onDismiss = navViewModel::dismissQuickMenu
                        )
                    }
                }
            }

            if (navState.currentDetail != null && predictiveBackProgress > 0.001f) {
                PredictiveBackBackdropScrim(progress = predictiveBackProgress)
            }

            detailTransition.AnimatedContent(
                transitionSpec = {
                    flippDestinationTransform(
                        direction = navState.lastDirection,
                        reducedMotion = reducedMotion,
                        instantSnap = suppressRootNavTransition
                    )
                }
            ) { activeDetail ->
                if (activeDetail != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .predictiveBackPreviewTransform(
                                progress = predictiveBackProgress,
                                swipeEdgeLeft = predictiveSwipeEdgeLeft,
                                reducedMotion = reducedMotion
                            )
                            .drawWithContent {
                                detailCaptureLayer.record {
                                    this@drawWithContent.drawContent()
                                }
                                if (!isReverseGenieCoveringDetail) {
                                    drawLayer(detailCaptureLayer)
                                }
                            }
                            .then(
                                if (isReverseGenieCoveringDetail) {
                                    Modifier.pointerInput(activeDetail.routeId) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                awaitPointerEvent()
                                            }
                                        }
                                    }
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(detailSurfaceColor)
                        ) {
                            CompositionLocalProvider(LocalHostedInFlippNav provides true) {
                                DetailDestinationContent(
                                    destination = activeDetail,
                                    onBack = attemptCloseTopDetail
                                )
                            }
                        }
                    }
                }
            }

            val currentDraining = drainingExitTransition
            if (currentDraining != null) {
                GenieMeshCanvasOverlay(
                    transition = currentDraining,
                    playbackTracker = drainingPlaybackTracker,
                    testTagOverride = "genie_draining_overlay",
                    onCompleted = { completedToken ->
                        val draining = drainingExitTransition
                        if (draining?.token == completedToken) {
                            if (draining.direction == GenieDirection.SUCTION_TO_BACK_BUTTON && !reducedMotion) {
                                activeNozzleGulp = ActiveNozzleGulp(
                                    token = nextGulpToken++,
                                    anchorRect = draining.anchorRect
                                )
                            }
                            draining.bitmap?.let { bmp ->
                                if (!bmp.isRecycled && bmp !== activeGenieTransition?.bitmap) {
                                    bmp.recycle()
                                }
                            }
                            drainingExitTransition = null
                        }
                    }
                )
            }

            val currentGenie = activeGenieTransition
            if (currentGenie != null) {
                GenieMeshCanvasOverlay(
                    transition = currentGenie,
                    playbackTracker = geniePlaybackTracker,
                    onCompleted = { completedToken ->
                        val active = activeGenieTransition
                        if (active?.token == completedToken) {
                            if (active.direction == GenieDirection.SUCTION_TO_BACK_BUTTON && !reducedMotion) {
                                activeNozzleGulp = ActiveNozzleGulp(
                                    token = nextGulpToken++,
                                    anchorRect = active.anchorRect
                                )
                            }
                            active.bitmap?.let { bmp ->
                                if (!bmp.isRecycled && bmp !== drainingExitTransition?.bitmap) {
                                    bmp.recycle()
                                }
                            }
                            activeGenieTransition = null
                        }
                    }
                )
            }

            val currentGulp = activeNozzleGulp
            if (currentGulp != null) {
                GenieNozzleGulpOverlay(
                    gulp = currentGulp,
                    onCompleted = { completedToken ->
                        if (activeNozzleGulp?.token == completedToken) {
                            activeNozzleGulp = null
                        }
                    }
                )
            }
        }

        IncomingFileActionSheet(
            request = activeIncomingRequest,
            onSelectTool = { tool, uris ->
                activeIncomingRequest = null
                openToolForUris(tool.screenKey, uris)
            },
            onOpenInFiles = {
                activeIncomingRequest = null
                selectTab(RootTab.FILES)
            },
            onDismiss = { activeIncomingRequest = null }
        )

        if (showCancelActiveWorkDialog) {
            AlertDialog(
                onDismissRequest = {
                    pendingCancelWorkGenieNozzle = null
                    showCancelActiveWorkDialog = false
                },
                modifier = Modifier.testTag("cancel_active_work_dialog"),
                containerColor = FlippTheme.colors.surfaceContainerLowest,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                textContentColor = FlippTheme.colors.onSurfaceVariant,
                title = {
                    Text(
                        text = stringResource(R.string.cancel_active_work_title),
                        style = FlippTheme.typography.titleLg
                    )
                },
                text = {
                    Text(
                        text = stringResource(R.string.cancel_active_work_message),
                        style = FlippTheme.typography.bodyMd
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val nozzle = pendingCancelWorkGenieNozzle
                            pendingCancelWorkGenieNozzle = null
                            showCancelActiveWorkDialog = false
                            commitDetailExit(nozzle)
                        },
                        modifier = Modifier.testTag("confirm_cancel_work_button")
                    ) {
                        Text(
                            text = stringResource(R.string.cancel_active_work_confirm),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            pendingCancelWorkGenieNozzle = null
                            showCancelActiveWorkDialog = false
                        },
                        modifier = Modifier.testTag("dismiss_cancel_work_button")
                    ) {
                        Text(stringResource(R.string.cancel_active_work_dismiss))
                    }
                }
            )
        }
    }
}

private suspend fun captureLayerBitmapSafe(
    layer: GraphicsLayer,
    isHardwareAccelerated: Boolean
): Bitmap? {
    if (!isHardwareAccelerated) return null
    return runCatching {
        withTimeoutOrNull(64L) {
            val imageBitmap = layer.toImageBitmap()
            val androidBitmap = imageBitmap.asAndroidBitmap()
            if (!androidBitmap.isRecycled && androidBitmap.width > 1 && androidBitmap.height > 1) {
                androidBitmap
            } else {
                null
            }
        }
    }.getOrNull()
}

@Composable
private fun FlippShellContent(
    selectedTab: RootTab,
    isHomeVisible: Boolean,
    hasPlayedHeroEntrance: Boolean,
    onHeroEntranceCompleted: () -> Unit,
    tabStateHolder: androidx.compose.runtime.saveable.SaveableStateHolder,
    reducedMotion: Boolean,
    sessionFiles: List<com.example.screens.SessionInspectedFile>,
    onMenuClick: () -> Unit,
    onTabSelected: (RootTab) -> Unit,
    onOpenTool: (String) -> Unit,
    onOpenToolForFile: (String, Uri) -> Unit,
    onOpenFileActions: (com.example.screens.SessionInspectedFile) -> Unit = {},
    onFileInspected: (com.example.screens.SessionInspectedFile) -> Unit,
    onRemoveFile: (Uri) -> Unit,
    onClearFiles: () -> Unit,
    onThumbnailLoaded: (Uri, Bitmap) -> Unit,
    onOpenLicenses: () -> Unit
) {
    var pendingSearchFocus by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        val useNavigationRail = maxWidth >= 600.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (useNavigationRail) {
                FlippNavigationRail(
                    selectedTab = selectedTab,
                    onTabSelected = onTabSelected
                )
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.surface,
                topBar = {
                    FlippTopShellHeader(
                        onMenuClick = onMenuClick,
                        onLogoClick = { onTabSelected(RootTab.HOME) },
                        onSearchClick = {
                            pendingSearchFocus = true
                            onTabSelected(RootTab.TOOLS)
                        }
                    )
                },
                bottomBar = {
                    if (!useNavigationRail) {
                        FlippBottomNavBar(
                            selectedTab = selectedTab,
                            onTabSelected = onTabSelected
                        )
                    }
                }
            ) { innerPadding ->
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        flippDestinationTransform(NavigationDirection.TAB_SWITCH, reducedMotion)
                    },
                    label = "flippShellTab"
                ) { currentTab ->
                    tabStateHolder.SaveableStateProvider(currentTab.route) {
                        when (currentTab) {
                            RootTab.HOME -> CandyHomeScreen(
                                onToolClick = onOpenTool,
                                onViewAllToolsClick = { onTabSelected(RootTab.TOOLS) },
                                onPrivacyBannerClick = { onTabSelected(RootTab.SETTINGS) },
                                contentPadding = innerPadding,
                                isVisible = isHomeVisible,
                                hasPlayedHeroEntrance = hasPlayedHeroEntrance,
                                onHeroEntranceCompleted = onHeroEntranceCompleted
                            )
                            RootTab.TOOLS -> ToolsDirectoryScreen(
                                onToolClick = onOpenTool,
                                pendingSearchFocus = pendingSearchFocus,
                                onConsumeSearchFocus = { pendingSearchFocus = false },
                                contentPadding = innerPadding
                            )
                            RootTab.FILES -> FilesHubScreen(
                                sessionFiles = sessionFiles,
                                onFileInspected = onFileInspected,
                                onRemoveFile = onRemoveFile,
                                onClearSessionFiles = onClearFiles,
                                onToolClick = onOpenTool,
                                onToolWithFileClick = onOpenToolForFile,
                                onOpenFileActions = onOpenFileActions,
                                onThumbnailLoaded = onThumbnailLoaded,
                                contentPadding = innerPadding
                            )
                            RootTab.SETTINGS -> SettingsScreen(
                                onOpenLicenses = onOpenLicenses,
                                contentPadding = innerPadding
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailDestinationContent(
    destination: FlippDestination,
    onBack: () -> Unit
) {
    val screenKey = FlippDestination.routeKeyOf(destination) ?: return
    val toolDest = destination as? FlippDestination.Tool
    val initialUris = toolDest?.allInitialUriStrings
        ?.mapNotNull { raw -> runCatching { raw.toUri() }.getOrNull() }
        .orEmpty()
    val initialUri = initialUris.firstOrNull()

    when (screenKey) {
        "pdf_png" -> PdfToPngScreen(onBack = onBack, initialUri = initialUri)
        "image_pdf" -> ImagesToPdfScreen(onBack = onBack, initialUris = initialUris)
        "merge_pdf" -> MergePdfScreen(onBack = onBack, initialUris = initialUris)
        "split_pdf" -> SplitPdfScreen(onBack = onBack, initialUri = initialUri)
        "protect_pdf" -> ProtectPdfScreen(onBack = onBack, initialUri = initialUri)
        "unlock_pdf" -> UnlockPdfScreen(onBack = onBack, initialUri = initialUri)
        "add_page_num" -> AddPageNumScreen(onBack = onBack, initialUri = initialUri)
        "add_watermark" -> AddWatermarkScreen(onBack = onBack, initialUri = initialUri)
        "sign_pdf" -> SignPdfScreen(onBack = onBack, initialUri = initialUri)
        "pdf_text" -> PdfToTextScreen(onBack = onBack, initialUri = initialUri)
        "text_pdf" -> TextToPdfScreen(onBack = onBack)
        "pdf_word" -> PdfToWordScreen(onBack = onBack, initialUri = initialUri)
        "compress_pdf" -> CompressPdfScreen(onBack = onBack, initialUri = initialUri)
        "delete_pdf" -> DeletePdfPagesScreen(onBack = onBack, initialUri = initialUri)
        "rearrange_pdf" -> RearrangePdfScreen(onBack = onBack, initialUri = initialUri)
        "edit_pdf" -> EditPdfScreen(onBack = onBack, initialUri = initialUri)
        "pdf_scanner" -> PdfScannerScreen(onBack = onBack)
        FlippDestination.KEY_OPEN_SOURCE_LICENSES -> OpenSourceLicensesScreen(onBack = onBack)
        else -> onBack()
    }
}

/**
 * Sweeps cache directory on app launch to purge any orphaned scratch files from previous runs.
 */
fun clearStaleScratchFiles(context: Context) {
    ScratchFileManager.clearStaleScratchFiles(context.cacheDir)
}
