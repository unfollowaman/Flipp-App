package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import android.graphics.Bitmap as AndroidBitmap
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint as ComposePaint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.rememberPrefersReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// =================================================================================================
// 1. STRICT REFERENCE COLOUR PALETTE & VIRTUAL COORDINATE METRICS
// =================================================================================================

/**
 * Exact reference colour palette sampled from the Flipp PDF illustration.
 * No gradients, extra colours, or visual effects are introduced.
 */
private object FlippPdfColors {
    val Yellow = Color(0xFFFFE500)
    val Pink = Color(0xFFF53691)
    val Blue = Color(0xFF70C8F5)
    val MintGreen = Color(0xFF70EDB1)
    val Purple = Color(0xFFD38AF5)
    val Black = Color(0xFF050505)
    val White = Color(0xFFFFFFFF)
    val Grey = Color(0xFFA5A5A5)
}

/**
 * Unified neo-brutalist geometry and animation constants in a 1080x1080 virtual coordinate space.
 * Using a square virtual space scaled uniformly to available bounds guarantees exact 1:1
 * proportions and zero shape distortion across all screen sizes and densities.
 */
private object FlippPdfMetrics {
    const val VIRTUAL_SIZE = 1080f
    const val CENTER = VIRTUAL_SIZE / 2f // 540f

    // Unified surrounding tool card geometry
    const val CARD_WIDTH = 214f
    const val CARD_HEIGHT = 204f
    const val CARD_CORNER_RADIUS = 40f
    const val CARD_STROKE_WIDTH = 10.5f
    const val CARD_SHADOW_OFFSET_X = 11f
    const val CARD_SHADOW_OFFSET_Y = 15f

    // Controlled circular orbit geometry (guarantees zero overlap with central PDF or bounds)
    const val ORBIT_RADIUS = 358f
    const val INITIAL_CENTRAL_SCALE = 1.62f
    const val EMERGE_START_SCALE = 0.32f
    const val EMERGE_VERTICAL_DROP = 42f

    // Timing constants for Phases 1–4
    const val PHASE_1_HOLD_MS = 220L
    const val PHASE_2_ZOOM_OUT_MS = 680
    const val PHASE_3_STAGGER_MS = 55L
    const val PHASE_3_CARD_DURATION_MS = 480
    const val PHASE_3_SPARKLE_DURATION_MS = 380
    const val PHASE_4_ORBIT_BLEND_MS = 1100
    const val PHASE_4_ORBIT_PERIOD_MS = 28_000

    // Polished easing curves with zero bounce or overshoot
    val ZoomOutEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
    val CardEmergeEasing = CubicBezierEasing(0.16f, 1.0f, 0.30f, 1.0f)
}

// =================================================================================================
// 2. TOOL CARD & SPARKLE LAYOUT SPECIFICATIONS
// =================================================================================================

/**
 * The eight surrounding PDF tool cards in clockwise order starting from Top (12 o'clock).
 */
private enum class ToolCardType(val cardColor: Color) {
    SCANNING(FlippPdfColors.Blue),
    MERGING(FlippPdfColors.Yellow),
    SPLITTING(FlippPdfColors.Blue),
    PROTECTION(FlippPdfColors.Purple),
    SIGNATURE(FlippPdfColors.MintGreen),
    EDITING(FlippPdfColors.Yellow),
    COMPRESSION(FlippPdfColors.Pink),
    CONVERSION(FlippPdfColors.MintGreen)
}

/**
 * Holds both the exact reference coordinates (relative to the virtual centre) and the
 * harmonized circular-orbit polar coordinates used during Phase 4.
 */
private data class CardOrbitSpec(
    val type: ToolCardType,
    val refOffsetX: Float,
    val refOffsetY: Float,
    val orbitAngleDeg: Float
) {
    val refRadius: Float = hypot(refOffsetX, refOffsetY)
    val refAngleDeg: Float = (atan2(refOffsetY.toDouble(), refOffsetX.toDouble()) * 180.0 / PI).toFloat()
}

/**
 * Holds polar specifications for the two yellow decorative sparkles so they remain in their
 * exact negative-space pockets during both static rest and continuous orbital motion.
 */
private data class SparkleSpec(
    val refOffsetX: Float,
    val refOffsetY: Float,
    val orbitRadius: Float,
    val orbitAngleDeg: Float,
    val starRadius: Float
) {
    val refRadius: Float = hypot(refOffsetX, refOffsetY)
    val refAngleDeg: Float = (atan2(refOffsetY.toDouble(), refOffsetX.toDouble()) * 180.0 / PI).toFloat()
}

/**
 * Exact reference positions of all 8 cards around the central PDF document.
 * Clockwise ordering produces a natural staggered emergence sequence.
 */
private val TOOL_CARD_SPECS: List<CardOrbitSpec> = listOf(
    CardOrbitSpec(ToolCardType.SCANNING, refOffsetX = 0f, refOffsetY = -336f, orbitAngleDeg = -90f),
    CardOrbitSpec(ToolCardType.MERGING, refOffsetX = 262f, refOffsetY = -205f, orbitAngleDeg = -45f),
    CardOrbitSpec(ToolCardType.SPLITTING, refOffsetX = 316f, refOffsetY = 34f, orbitAngleDeg = 0f),
    CardOrbitSpec(ToolCardType.PROTECTION, refOffsetX = 256f, refOffsetY = 274f, orbitAngleDeg = 45f),
    CardOrbitSpec(ToolCardType.SIGNATURE, refOffsetX = 0f, refOffsetY = 334f, orbitAngleDeg = 90f),
    CardOrbitSpec(ToolCardType.EDITING, refOffsetX = -256f, refOffsetY = 274f, orbitAngleDeg = 135f),
    CardOrbitSpec(ToolCardType.COMPRESSION, refOffsetX = -316f, refOffsetY = 34f, orbitAngleDeg = 180f),
    CardOrbitSpec(ToolCardType.CONVERSION, refOffsetX = -262f, refOffsetY = -205f, orbitAngleDeg = -135f)
)

/**
 * Exact reference positions of the two yellow 4-point sparkles:
 * 1. Top-right pocket between Scanning and Merging.
 * 2. Bottom-left pocket between Compression and Editing.
 */
private val SPARKLE_SPECS: List<SparkleSpec> = listOf(
    SparkleSpec(
        refOffsetX = 192f,
        refOffsetY = -384f,
        orbitRadius = 442f,
        orbitAngleDeg = -67.5f,
        starRadius = 40f
    ),
    SparkleSpec(
        refOffsetX = -414f,
        refOffsetY = 218f,
        orbitRadius = 466f,
        orbitAngleDeg = 156f,
        starRadius = 33f
    )
)

// =================================================================================================
// 3. ANIMATION STATE MACHINE (SEPARATED FROM DRAWING LOGIC)
// =================================================================================================

/**
 * Encapsulates all animated scalar values for the 4-phase choreography.
 * Values are read exclusively inside the Canvas draw phase to prevent recompositions.
 */
@Stable
private class FlippPdfAnimationState(
    cardCount: Int,
    sparkleCount: Int
) {
    val centralScale = Animatable(1f)
    val cardProgress: List<Animatable<Float, *>> = List(cardCount) { Animatable(1f) }
    val sparkleProgress: List<Animatable<Float, *>> = List(sparkleCount) { Animatable(1f) }
    val orbitMorph = Animatable(0f)
    val orbitAngleDeg = Animatable(0f)
    var entranceCompleted by mutableStateOf(false)
}

/**
 * Orchestrates Phases 1–4 cleanly while respecting Compose lifecycle, host visibility,
 * one-time entrance gating, replay triggers, orbit toggles, and reduced-motion preferences.
 */
@Composable
private fun rememberFlippPdfAnimationState(
    enableAnimation: Boolean,
    enableOrbit: Boolean,
    isVisible: Boolean,
    playEntranceOnStart: Boolean,
    replayKey: Any,
    onEntranceCompleted: () -> Unit
): FlippPdfAnimationState {
    val isInspection = LocalInspectionMode.current
    val systemReducedMotion = rememberPrefersReducedMotion()
    val reducedMotion = !isInspection && systemReducedMotion

    val lifecycleOwner = LocalLifecycleOwner.current
    var isLifecycleStarted by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> isLifecycleStarted = true
                Lifecycle.Event.ON_STOP -> isLifecycleStarted = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val effectiveVisible = isVisible && isLifecycleStarted
    val latestOnEntranceCompleted by rememberUpdatedState(onEntranceCompleted)
    // Capture initial entrance gate per replayKey so completing the entrance and updating caller
    // state does not retrigger or interrupt the ongoing choreography.
    val shouldPlayEntrance = remember(replayKey) { playEntranceOnStart }

    val state = remember {
        FlippPdfAnimationState(
            cardCount = TOOL_CARD_SPECS.size,
            sparkleCount = SPARKLE_SPECS.size
        )
    }

    // Phases 1, 2, and 3: Entrance choreography
    LaunchedEffect(replayKey, shouldPlayEntrance, enableAnimation, reducedMotion) {
        if (!enableAnimation || reducedMotion || !shouldPlayEntrance) {
            // Immediately settle into the exact static reference composition
            state.centralScale.snapTo(1f)
            state.cardProgress.forEach { it.snapTo(1f) }
            state.sparkleProgress.forEach { it.snapTo(1f) }
            state.orbitMorph.snapTo(0f)
            state.orbitAngleDeg.snapTo(0f)
            state.entranceCompleted = true
            if (shouldPlayEntrance) {
                latestOnEntranceCompleted()
            }
            return@LaunchedEffect
        }

        // Phase 1: Initial enlarged central PDF, all surrounding cards hidden behind it
        state.entranceCompleted = false
        state.orbitMorph.snapTo(0f)
        state.orbitAngleDeg.snapTo(0f)
        state.cardProgress.forEach { it.snapTo(0f) }
        state.sparkleProgress.forEach { it.snapTo(0f) }
        state.centralScale.snapTo(FlippPdfMetrics.INITIAL_CENTRAL_SCALE)

        delay(FlippPdfMetrics.PHASE_1_HOLD_MS)

        // Phase 2: Smooth central PDF zoom-out to reference scale
        state.centralScale.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = FlippPdfMetrics.PHASE_2_ZOOM_OUT_MS,
                easing = FlippPdfMetrics.ZoomOutEasing
            )
        )

        // Phase 3: Staggered emergence of all eight surrounding cards from behind central PDF
        val cardJobs = state.cardProgress.mapIndexed { index, animatable ->
            launch {
                delay(index * FlippPdfMetrics.PHASE_3_STAGGER_MS)
                animatable.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = FlippPdfMetrics.PHASE_3_CARD_DURATION_MS,
                        easing = FlippPdfMetrics.CardEmergeEasing
                    )
                )
            }
        }

        // Reveal the two decorative yellow sparkles near the end of card emergence
        val sparkleJobs = state.sparkleProgress.mapIndexed { index, animatable ->
            launch {
                delay((TOOL_CARD_SPECS.size * FlippPdfMetrics.PHASE_3_STAGGER_MS) / 2 + index * 110L)
                animatable.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = FlippPdfMetrics.PHASE_3_SPARKLE_DURATION_MS,
                        easing = FlippPdfMetrics.CardEmergeEasing
                    )
                )
            }
        }

        cardJobs.forEach { it.join() }
        sparkleJobs.forEach { it.join() }
        state.entranceCompleted = true
        latestOnEntranceCompleted()
    }

    // Phase 4: Continuous, slow circular orbit once entrance finishes and view is visible
    LaunchedEffect(
        state.entranceCompleted,
        enableAnimation,
        enableOrbit,
        effectiveVisible,
        reducedMotion,
        replayKey
    ) {
        if (!state.entranceCompleted) return@LaunchedEffect

        if (reducedMotion || !enableAnimation) {
            state.orbitMorph.snapTo(0f)
            return@LaunchedEffect
        }

        if (!effectiveVisible) {
            // Pause immediately without running continuous frames or morphs offscreen
            return@LaunchedEffect
        }

        if (enableOrbit) {
            // Smoothly ease cards from exact reference offsets onto the collision-free circular ring
            if (state.orbitMorph.value < 0.999f) {
                launch {
                    state.orbitMorph.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = FlippPdfMetrics.PHASE_4_ORBIT_BLEND_MS,
                            easing = FastOutSlowInEasing
                        )
                    )
                }
            }

            // Continuous slow circular revolution around the central PDF document
            val startAngle = state.orbitAngleDeg.value % 360f
            state.orbitAngleDeg.snapTo(startAngle)
            state.orbitAngleDeg.animateTo(
                targetValue = startAngle + 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = FlippPdfMetrics.PHASE_4_ORBIT_PERIOD_MS,
                        easing = LinearEasing
                    ),
                    repeatMode = RepeatMode.Restart
                )
            )
        } else if (state.orbitMorph.value > 0.001f) {
            // Gracefully settle back if orbit is paused/disabled at runtime while visible
            state.orbitMorph.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing)
            )
        }
    }

    return state
}

// =================================================================================================
// 4. PRE-ALLOCATED VECTOR PATH & STROKE CACHE (ZERO ALLOCATIONS IN DRAW LOOP)
// =================================================================================================

/**
 * Holds all reusable custom [Path] and [Stroke] instances constructed once per composition.
 * Drawing inside Canvas only applies matrix transforms and draws cached GPU paths.
 */
private class FlippPdfDrawingCache {

    val spritePaint = ComposePaint().apply {
        filterQuality = FilterQuality.Low
        isAntiAlias = true
    }

    // Shared strokes
    val cardOutlineStroke = Stroke(
        width = FlippPdfMetrics.CARD_STROKE_WIDTH,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round
    )
    val centralOutlineStroke = Stroke(width = 12.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val centralFoldStroke = Stroke(width = 11.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val iconStrokeHeavy = Stroke(width = 8.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val iconStrokeMedium = Stroke(width = 7.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val iconStrokeLight = Stroke(width = 6.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val compressHaloStroke = Stroke(width = 13.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val sparkleStrokes: List<Stroke> = SPARKLE_SPECS.map { spec ->
        Stroke(
            width = 8.5f / spec.starRadius,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    }

    // Unified tool card body & offset shadow
    val cardFacePath: Path = Path().apply {
        addRoundRect(
            RoundRect(
                rect = Rect(
                    left = -FlippPdfMetrics.CARD_WIDTH / 2f,
                    top = -FlippPdfMetrics.CARD_HEIGHT / 2f,
                    right = FlippPdfMetrics.CARD_WIDTH / 2f,
                    bottom = FlippPdfMetrics.CARD_HEIGHT / 2f
                ),
                cornerRadius = CornerRadius(FlippPdfMetrics.CARD_CORNER_RADIUS)
            )
        )
    }

    val cardShadowPath: Path = Path().apply {
        val halfStroke = FlippPdfMetrics.CARD_STROKE_WIDTH / 2f
        addRoundRect(
            RoundRect(
                rect = Rect(
                    left = -FlippPdfMetrics.CARD_WIDTH / 2f + FlippPdfMetrics.CARD_SHADOW_OFFSET_X - halfStroke,
                    top = -FlippPdfMetrics.CARD_HEIGHT / 2f + FlippPdfMetrics.CARD_SHADOW_OFFSET_Y - halfStroke,
                    right = FlippPdfMetrics.CARD_WIDTH / 2f + FlippPdfMetrics.CARD_SHADOW_OFFSET_X + halfStroke,
                    bottom = FlippPdfMetrics.CARD_HEIGHT / 2f + FlippPdfMetrics.CARD_SHADOW_OFFSET_Y + halfStroke
                ),
                cornerRadius = CornerRadius(FlippPdfMetrics.CARD_CORNER_RADIUS + halfStroke)
            )
        )
    }

    // ---- Central PDF Document Paths ----
    val centralFrontSheetPath: Path = buildCentralSheetPath()
    val centralFrontShadowPath: Path = Path().apply {
        addPath(centralFrontSheetPath, Offset(21f, 16f))
    }
    val centralPurpleSheetPath: Path = buildCentralPurpleBackingPath()
    val centralPurpleShadowPath: Path = Path().apply {
        addPath(centralPurpleSheetPath, Offset(15f, 19f))
    }
    val centralDogEarPath: Path = Path().apply {
        moveTo(46f, -152f)
        lineTo(44f, -94f)
        quadraticTo(44f, -72f, 66f, -72f)
        lineTo(128f, -72f)
    }
    val pdfBadgePath: Path = Path().apply {
        addRoundRect(
            RoundRect(
                rect = Rect(-92f, -38f, 92f, 38f),
                cornerRadius = CornerRadius(22f)
            )
        )
    }
    val pdfLettersPath: Path = buildPdfTypographyPath()

    // ---- Card 1: Scanning (Top) ----
    val scanBracketTopLeftPath: Path = buildScanBracketTopLeftPath()
    val scanDocBodyPath: Path = buildFoldedDocumentBody(width = 84f, height = 98f, fold = 23f, radius = 12f)
    val scanDocFoldPath: Path = buildFoldedDocumentFlap(width = 84f, height = 98f, fold = 23f)

    // ---- Card 2: File Conversion (Upper-Left) ----
    val convertDocBodyPath: Path = buildFoldedDocumentBody(width = 76f, height = 96f, fold = 21f, radius = 11f)
    val convertDocFoldPath: Path = buildFoldedDocumentFlap(width = 76f, height = 96f, fold = 21f)
    val convertUpperPinkArrowPath: Path = buildConversionUpperArrowPath()
    val convertLowerBlueArrowPath: Path = buildConversionLowerArrowPath()

    // ---- Card 3: PDF Merging (Upper-Right) ----
    val mergeLeftDocBodyPath: Path = buildFoldedDocumentBody(width = 78f, height = 98f, fold = 21f, radius = 11f)
    val mergeLeftDocFoldPath: Path = buildFoldedDocumentFlap(width = 78f, height = 98f, fold = 21f)
    val mergeRightDocBodyPath: Path = buildFoldedDocumentBody(width = 72f, height = 90f, fold = 19f, radius = 10f)
    val mergeRightDocFoldPath: Path = buildFoldedDocumentFlap(width = 72f, height = 90f, fold = 19f)
    val mergeTripodPath: Path = buildMergeTripodPath()

    // ---- Card 4: Compression (Middle-Left) ----
    val compressDocBodyPath: Path = buildFoldedDocumentBody(width = 120f, height = 132f, fold = 30f, radius = 16f)
    val compressDocFoldPath: Path = buildFoldedDocumentFlap(width = 120f, height = 132f, fold = 30f)
    val compressArrowsPath: Path = buildCompressionArrowsPath()

    // ---- Card 5: PDF Splitting (Middle-Right) ----
    val splitLeftDocBodyPath: Path = buildFoldedDocumentBody(width = 64f, height = 86f, fold = 18f, radius = 10f)
    val splitLeftDocFoldPath: Path = buildFoldedDocumentFlap(width = 64f, height = 86f, fold = 18f)
    val splitSmallDocBodyPath: Path = buildFoldedDocumentBody(width = 44f, height = 54f, fold = 13f, radius = 7f)
    val splitSmallDocFoldPath: Path = buildFoldedDocumentFlap(width = 44f, height = 54f, fold = 13f)
    val splitBranchArrowPath: Path = buildSplitBranchArrowPath()

    // ---- Card 6: Editing (Bottom-Left) ----
    val editDocBodyPath: Path = buildFoldedDocumentBody(width = 104f, height = 124f, fold = 28f, radius = 15f)
    val editDocFoldPath: Path = buildFoldedDocumentFlap(width = 104f, height = 124f, fold = 28f)
    val pencilEraserPath: Path = buildPencilEraserPath()
    val pencilBodyPath: Path = buildPencilBodyPath()
    val pencilWoodPath: Path = buildPencilWoodPath()
    val pencilLeadPath: Path = buildPencilLeadPath()
    val pencilOuterContourPath: Path = buildPencilOuterContourPath()

    // ---- Card 7: Electronic Signature (Bottom-Centre) ----
    val signaturePadPath: Path = Path().apply {
        addRoundRect(
            RoundRect(
                rect = Rect(-74f, -58f, 74f, 58f),
                cornerRadius = CornerRadius(16f)
            )
        )
    }
    val cursiveSignaturePath: Path = buildCursiveSignaturePath()

    // ---- Card 8: PDF Protection (Bottom-Right) ----
    val shieldPath: Path = buildShieldPath()
    val lockShacklePath: Path = buildLockShacklePath()
    val lockBodyPath: Path = Path().apply {
        addRoundRect(
            RoundRect(
                rect = Rect(-27f, -4f, 27f, 40f),
                cornerRadius = CornerRadius(9f)
            )
        )
    }

    // ---- Decorative Sparkles ----
    val unitSparklePath: Path = buildUnitSparklePath()

    // ---------------------------------------------------------------------------------------------
    // Custom Path Builders
    // ---------------------------------------------------------------------------------------------

    /**
     * Builds the slightly organic, tilted front PDF sheet matching the central document silhouette.
     */
    private fun buildCentralSheetPath(): Path = Path().apply {
        // Start after top-left rounded corner, sloping gently upward to the dog-ear cut
        moveTo(-76f, -142f)
        lineTo(46f, -152f)
        // Diagonal dog-ear cut
        lineTo(128f, -72f)
        // Right side tapering subtly down to rounded bottom-right corner
        lineTo(116f, 112f)
        quadraticTo(114f, 146f, 80f, 146f)
        // Bottom edge to rounded bottom-left corner
        lineTo(-102f, 146f)
        quadraticTo(-136f, 146f, -133f, 112f)
        // Left edge rising gently outward to rounded top-left corner
        lineTo(-116f, -104f)
        quadraticTo(-113f, -140f, -76f, -142f)
        close()
    }

    /**
     * Builds the purple backing sheet peeking out cleanly along the left and bottom edges.
     */
    private fun buildCentralPurpleBackingPath(): Path = Path().apply {
        moveTo(-104f, -110f)
        lineTo(22f, -116f)
        lineTo(96f, 136f)
        quadraticTo(92f, 174f, 54f, 174f)
        lineTo(-124f, 174f)
        quadraticTo(-162f, 174f, -158f, 136f)
        lineTo(-142f, -74f)
        quadraticTo(-139f, -108f, -104f, -110f)
        close()
    }

    /**
     * Custom geometric vector typography for "PDF" so the badge renders identically on every
     * Android OEM without font drift. Uses EvenOdd fill for crisp P and D counters.
     */
    private fun buildPdfTypographyPath(): Path = Path().apply {
        fillType = PathFillType.EvenOdd

        // Letter 'P' (left: -64..-26, top/bottom: -23..+23)
        moveTo(-64f, -23f)
        lineTo(-42f, -23f)
        cubicTo(-25f, -23f, -22f, -12f, -22f, -5f)
        cubicTo(-22f, 4f, -26f, 11f, -42f, 11f)
        lineTo(-50f, 11f)
        lineTo(-50f, 23f)
        lineTo(-64f, 23f)
        close()
        // Inner counter of 'P'
        moveTo(-50f, -12f)
        lineTo(-50f, 0f)
        lineTo(-43f, 0f)
        cubicTo(-37f, 0f, -35f, -3f, -35f, -6f)
        cubicTo(-35f, -9f, -37f, -12f, -43f, -12f)
        close()

        // Letter 'D' (left: -13..+26, top/bottom: -23..+23)
        moveTo(-13f, -23f)
        lineTo(5f, -23f)
        cubicTo(22f, -23f, 28f, -12f, 28f, 0f)
        cubicTo(28f, 12f, 22f, 23f, 5f, 23f)
        lineTo(-13f, 23f)
        close()
        // Inner counter of 'D'
        moveTo(1f, -12f)
        lineTo(1f, 12f)
        lineTo(5f, 12f)
        cubicTo(12f, 12f, 15f, 7f, 15f, 0f)
        cubicTo(15f, -7f, 12f, -12f, 5f, -12f)
        close()

        // Letter 'F' (left: +36..+68, top/bottom: -23..+23)
        moveTo(36f, -23f)
        lineTo(68f, -23f)
        lineTo(68f, -12f)
        lineTo(50f, -12f)
        lineTo(50f, -4f)
        lineTo(65f, -4f)
        lineTo(65f, 7f)
        lineTo(50f, 7f)
        lineTo(50f, 23f)
        lineTo(36f, 23f)
        close()
    }

    /**
     * Reusable folded document outer silhouette centred around (0, 0).
     */
    private fun buildFoldedDocumentBody(
        width: Float,
        height: Float,
        fold: Float,
        radius: Float
    ): Path = Path().apply {
        val l = -width / 2f
        val r = width / 2f
        val t = -height / 2f
        val b = height / 2f

        moveTo(l + radius, t)
        lineTo(r - fold, t)
        lineTo(r, t + fold)
        lineTo(r, b - radius)
        quadraticTo(r, b, r - radius, b)
        lineTo(l + radius, b)
        quadraticTo(l, b, l, b - radius)
        lineTo(l, t + radius)
        quadraticTo(l, t, l + radius, t)
        close()
    }

    /**
     * Reusable top-right dog-ear inner crease matching [buildFoldedDocumentBody].
     */
    private fun buildFoldedDocumentFlap(width: Float, height: Float, fold: Float): Path = Path().apply {
        val r = width / 2f
        val t = -height / 2f
        val elbow = fold * 0.25f

        moveTo(r - fold, t)
        lineTo(r - fold, t + fold - elbow)
        quadraticTo(r - fold, t + fold, r - fold + elbow, t + fold)
        lineTo(r, t + fold)
    }

    /**
     * Builds the chunky rounded yellow top-left scanning bracket (mirrored for the other 3 corners).
     */
    private fun buildScanBracketTopLeftPath(): Path = Path().apply {
        val x0 = -70f
        val y0 = -66f
        val armX = -28f
        val armY = -24f
        val thick = 16.5f
        val capR = thick / 2f

        // Start at top-right pill tip of horizontal arm
        moveTo(armX, y0)
        // Rounded right cap of horizontal arm
        cubicTo(armX + capR, y0, armX + capR, y0 + thick, armX, y0 + thick)
        // Inner horizontal edge to inner elbow
        lineTo(x0 + thick + 6f, y0 + thick)
        quadraticTo(x0 + thick, y0 + thick, x0 + thick, y0 + thick + 6f)
        // Inner vertical edge down to bottom cap of vertical arm
        lineTo(x0 + thick, armY)
        // Rounded bottom cap of vertical arm
        cubicTo(x0 + thick, armY + capR, x0, armY + capR, x0, armY)
        // Outer vertical edge up to outer rounded corner
        lineTo(x0, y0 + 18f)
        quadraticTo(x0, y0, x0 + 18f, y0)
        close()
    }

    /**
     * Builds the upper curved Pink right-pointing conversion arrow as a single closed contour.
     */
    private fun buildConversionUpperArrowPath(): Path = Path().apply {
        // Tail left-bottom, arching upward to the right arrowhead
        moveTo(-26f, 12f)
        cubicTo(-16f, -12f, 10f, -16f, 28f, -12f)
        // Upper barb of arrowhead
        lineTo(26f, -22f)
        quadraticTo(26f, -27f, 32f, -24f)
        lineTo(54f, -6f)
        quadraticTo(58f, -2f, 54f, 2f)
        lineTo(31f, 18f)
        quadraticTo(25f, 21f, 26f, 14f)
        lineTo(28f, 6f)
        // Underside of curved shaft returning to rounded tail
        cubicTo(12f, 2f, -4f, 5f, -16f, 18f)
        cubicTo(-22f, 22f, -30f, 19f, -26f, 12f)
        close()
    }

    /**
     * Builds the lower curved Blue left-pointing conversion arrow as a single closed contour.
     */
    private fun buildConversionLowerArrowPath(): Path = Path().apply {
        // Tail right-top, arching downward to the left arrowhead
        moveTo(46f, 32f)
        cubicTo(36f, 56f, 8f, 60f, -12f, 56f)
        // Lower barb of arrowhead
        lineTo(-10f, 66f)
        quadraticTo(-10f, 71f, -16f, 68f)
        lineTo(-38f, 50f)
        quadraticTo(-42f, 46f, -38f, 42f)
        lineTo(-15f, 26f)
        quadraticTo(-9f, 23f, -10f, 30f)
        lineTo(-12f, 38f)
        // Top side of curved shaft returning to rounded tail
        cubicTo(4f, 42f, 22f, 39f, 36f, 26f)
        cubicTo(42f, 22f, 50f, 25f, 46f, 32f)
        close()
    }

    /**
     * Builds the foreground Pink inverted-Y (3-spoke merge hub) as one smooth closed path.
     */
    private fun buildMergeTripodPath(): Path = Path().apply {
        // Centred at local (0, 0): top arm (0, -34), bottom-left (-32, +22), bottom-right (+32, +22)
        // Start at top-left side of upper vertical arm
        moveTo(-11f, -26f)
        // Rounded top pill tip
        cubicTo(-11f, -40f, 11f, -40f, 11f, -26f)
        // Down right side of upper arm into smooth right crotch
        lineTo(11f, -8f)
        quadraticTo(11f, -1f, 18f, 3f)
        // Out along top edge of bottom-right leg
        lineTo(34f, 13f)
        // Rounded bottom-right pill tip
        cubicTo(46f, 20f, 34f, 39f, 22f, 32f)
        // Back along underside of bottom-right leg to centre arch
        lineTo(5f, 21f)
        quadraticTo(0f, 18f, -5f, 21f)
        // Out along underside of bottom-left leg
        lineTo(-22f, 32f)
        // Rounded bottom-left pill tip
        cubicTo(-34f, 39f, -46f, 20f, -34f, 13f)
        // Back along top edge of bottom-left leg to left crotch
        lineTo(-18f, 3f)
        quadraticTo(-11f, -1f, -11f, -8f)
        close()
    }

    /**
     * Builds the four inward-pointing diagonal compression arrows inside the white document.
     */
    private fun buildCompressionArrowsPath(): Path = Path().apply {
        val outer = 34f
        val inner = 11f
        val head = 13f
        val cy = 5f

        // Top-left arrow pointing down-right
        moveTo(-outer, cy - outer)
        lineTo(-inner, cy - inner)
        moveTo(-inner - head, cy - inner)
        lineTo(-inner, cy - inner)
        lineTo(-inner, cy - inner - head)

        // Top-right arrow pointing down-left
        moveTo(outer, cy - outer)
        lineTo(inner, cy - inner)
        moveTo(inner + head, cy - inner)
        lineTo(inner, cy - inner)
        lineTo(inner, cy - inner - head)

        // Bottom-left arrow pointing up-right
        moveTo(-outer, cy + outer)
        lineTo(-inner, cy + inner)
        moveTo(-inner - head, cy + inner)
        lineTo(-inner, cy + inner)
        lineTo(-inner, cy + inner + head)

        // Bottom-right arrow pointing up-left
        moveTo(outer, cy + outer)
        lineTo(inner, cy + inner)
        moveTo(inner + head, cy + inner)
        lineTo(inner, cy + inner)
        lineTo(inner, cy + inner + head)
    }

    /**
     * Builds the unified Pink branching split-arrow (single stem splitting cleanly into
     * upper and lower S-curved arrowheads).
     */
    private fun buildSplitBranchArrowPath(): Path = Path().apply {
        // Stem enters from left document at x = -14, y = 2
        moveTo(-14f, -6f)
        // Upper branch outer curve
        cubicTo(-1f, -6f, -3f, -38f, 15f, -38f)
        lineTo(15f, -47f)
        quadraticTo(15f, -51f, 19f, -48f)
        lineTo(35f, -34f)
        quadraticTo(38f, -31f, 35f, -28f)
        lineTo(19f, -15f)
        quadraticTo(15f, -12f, 15f, -17f)
        lineTo(15f, -23f)
        // Upper branch inner curve back to centre fork
        cubicTo(6f, -23f, 8f, -3f, 1f, 2f)
        // Lower branch inner curve from centre fork
        cubicTo(8f, 7f, 6f, 27f, 15f, 27f)
        lineTo(15f, 21f)
        quadraticTo(15f, 16f, 19f, 19f)
        lineTo(35f, 32f)
        quadraticTo(38f, 35f, 35f, 38f)
        lineTo(19f, 52f)
        quadraticTo(15f, 55f, 15f, 51f)
        lineTo(15f, 42f)
        // Lower branch outer curve back to stem bottom
        cubicTo(-3f, 42f, -1f, 10f, -14f, 10f)
        close()
    }

    // ---- Pencil Sub-Paths (defined upright in local space, rotated during draw) ----

    private fun buildPencilEraserPath(): Path = Path().apply {
        moveTo(-14f, -32f)
        lineTo(-14f, -42f)
        cubicTo(-14f, -53f, 14f, -53f, 14f, -42f)
        lineTo(14f, -32f)
        close()
    }

    private fun buildPencilBodyPath(): Path = Path().apply {
        addRect(Rect(-14f, -32f, 14f, 20f))
    }

    private fun buildPencilWoodPath(): Path = Path().apply {
        moveTo(-14f, 20f)
        lineTo(14f, 20f)
        lineTo(0f, 48f)
        close()
    }

    private fun buildPencilLeadPath(): Path = Path().apply {
        moveTo(-5.2f, 37.5f)
        lineTo(5.2f, 37.5f)
        lineTo(0f, 48f)
        close()
    }

    private fun buildPencilOuterContourPath(): Path = Path().apply {
        moveTo(-14f, -42f)
        cubicTo(-14f, -53f, 14f, -53f, 14f, -42f)
        lineTo(14f, 20f)
        lineTo(0f, 48f)
        lineTo(-14f, 20f)
        close()
    }

    /**
     * Builds the handwritten cursive signature path ("ln" loop & wave) inside the signature pad.
     */
    private fun buildCursiveSignaturePath(): Path = Path().apply {
        // Long upward diagonal lead-in into tall cursive loop
        moveTo(-54f, 28f)
        cubicTo(-32f, 10f, -2f, -18f, 2f, -32f)
        cubicTo(5f, -41f, -6f, -44f, -18f, -31f)
        cubicTo(-32f, -16f, -40f, 6f, -34f, 15f)
        // Loop base transitioning smoothly into the trailing waves
        cubicTo(-28f, 22f, -12f, 16f, 2f, 1f)
        cubicTo(6f, -3f, 8f, 2f, 6f, 10f)
        cubicTo(4f, 16f, 12f, 17f, 22f, 7f)
        cubicTo(27f, 2f, 32f, 5f, 34f, 11f)
        cubicTo(36f, 16f, 44f, 14f, 54f, 6f)
    }

    /**
     * Builds the bold heraldic protection shield centred at (0, 0).
     */
    private fun buildShieldPath(): Path = Path().apply {
        moveTo(0f, -70f)
        cubicTo(18f, -58f, 42f, -52f, 58f, -50f)
        quadraticTo(62f, -49f, 62f, -44f)
        lineTo(62f, -4f)
        cubicTo(62f, 34f, 34f, 56f, 3f, 70f)
        quadraticTo(0f, 71.5f, -3f, 70f)
        cubicTo(-34f, 56f, -62f, 34f, -62f, -4f)
        lineTo(-62f, -44f)
        quadraticTo(-62f, -49f, -58f, -50f)
        cubicTo(-42f, -52f, -18f, -58f, 0f, -70f)
        close()
    }

    /**
     * Builds the U-shaped padlock shackle seated on top of the white lock body.
     */
    private fun buildLockShacklePath(): Path = Path().apply {
        moveTo(-16f, -4f)
        lineTo(-16f, -17f)
        cubicTo(-16f, -36f, 16f, -36f, 16f, -17f)
        lineTo(16f, -4f)
    }

    /**
     * Builds a unit-radius 4-point concave diamond sparkle scaled per sparkle instance.
     */
    private fun buildUnitSparklePath(): Path = Path().apply {
        val rx = 0.84f
        val ry = 1.0f
        val pull = 0.16f

        moveTo(0f, -ry)
        quadraticTo(pull, -pull, rx, 0f)
        quadraticTo(pull, pull, 0f, ry)
        quadraticTo(-pull, pull, -rx, 0f)
        quadraticTo(-pull, -pull, 0f, -ry)
        close()
    }
}

// =================================================================================================
// 4B. SUPERSAMPLED OFFSCREEN SPRITE ATLAS (11 DRAW-IMAGE QUADS PER FRAME INSTEAD OF 129 VECTOR OPS)
// =================================================================================================

private object FlippPdfSpriteBounds {
    // Tight card sprite local virtual bounds (card 214x204 + 11/15 shadow + 10.5 stroke)
    const val CARD_LEFT = -114f
    const val CARD_TOP = -109f
    const val CARD_WIDTH = 239f
    const val CARD_HEIGHT = 233f

    // Tight central PDF sprite local virtual bounds (both sheets + shadows + 12.5 stroke)
    const val CENTRAL_LEFT = -166f
    const val CENTRAL_TOP = -160f
    const val CENTRAL_WIDTH = 317f
    const val CENTRAL_HEIGHT = 355f

    // Sparkle sprite local virtual bounds (scaled by spec.starRadius <= 40f + stroke 8.5f)
    const val SPARKLE_HALF = 46f
    const val SPARKLE_SIZE = 92f
}

private class FlippPdfSpriteAtlas(
    val scalePxKey: Int,
    val exactScale: Float,
    val cardSprites: List<ImageBitmap>,
    val centralPdfSprite: ImageBitmap,
    val sparkleSprites: List<ImageBitmap>
)

private class FlippPdfSpriteAtlasCache {
    private var cachedAtlas: FlippPdfSpriteAtlas? = null
    private val bakeDrawScope = CanvasDrawScope()

    fun obtain(
        minDimensionPx: Float,
        uniformScale: Float,
        drawingCache: FlippPdfDrawingCache,
        density: Density,
        layoutDirection: LayoutDirection
    ): FlippPdfSpriteAtlas {
        val scalePxKey = minDimensionPx.roundToInt().coerceAtLeast(1)
        val existing = cachedAtlas
        if (existing != null && existing.scalePxKey == scalePxKey) {
            return existing
        }

        // Bake sprites at exact 1:1 display pixel scale so Phase 4 orbit & rest use fast unscaled blits
        val exactScale = uniformScale
        val cardPxW = ceil(FlippPdfSpriteBounds.CARD_WIDTH * exactScale).toInt().coerceAtLeast(48)
        val cardPxH = ceil(FlippPdfSpriteBounds.CARD_HEIGHT * exactScale).toInt().coerceAtLeast(48)

        val cardSprites = TOOL_CARD_SPECS.map { spec ->
            bakeSprite(cardPxW, cardPxH, density, layoutDirection) {
                scale(scale = exactScale, pivot = Offset.Zero) {
                    translate(
                        left = -FlippPdfSpriteBounds.CARD_LEFT,
                        top = -FlippPdfSpriteBounds.CARD_TOP
                    ) {
                        drawToolCard(spec.type, drawingCache)
                    }
                }
            }
        }

        val centralPxW = ceil(FlippPdfSpriteBounds.CENTRAL_WIDTH * exactScale).toInt().coerceAtLeast(64)
        val centralPxH = ceil(FlippPdfSpriteBounds.CENTRAL_HEIGHT * exactScale).toInt().coerceAtLeast(64)
        val centralPdfSprite = bakeSprite(centralPxW, centralPxH, density, layoutDirection) {
            scale(scale = exactScale, pivot = Offset.Zero) {
                translate(
                    left = -FlippPdfSpriteBounds.CENTRAL_LEFT,
                    top = -FlippPdfSpriteBounds.CENTRAL_TOP
                ) {
                    drawCentralPdfDocument(drawingCache)
                }
            }
        }

        val sparklePx = ceil(FlippPdfSpriteBounds.SPARKLE_SIZE * exactScale).toInt().coerceAtLeast(32)
        val sparkleSprites = SPARKLE_SPECS.mapIndexed { index, spec ->
            bakeSprite(sparklePx, sparklePx, density, layoutDirection) {
                scale(scale = exactScale, pivot = Offset.Zero) {
                    translate(
                        left = FlippPdfSpriteBounds.SPARKLE_HALF,
                        top = FlippPdfSpriteBounds.SPARKLE_HALF
                    ) {
                        scale(scale = spec.starRadius, pivot = Offset.Zero) {
                            drawPath(
                                path = drawingCache.unitSparklePath,
                                color = FlippPdfColors.Yellow,
                                style = Fill
                            )
                            drawPath(
                                path = drawingCache.unitSparklePath,
                                color = FlippPdfColors.Black,
                                style = drawingCache.sparkleStrokes[index]
                            )
                        }
                    }
                }
            }
        }

        return FlippPdfSpriteAtlas(
            scalePxKey = scalePxKey,
            exactScale = exactScale,
            cardSprites = cardSprites,
            centralPdfSprite = centralPdfSprite,
            sparkleSprites = sparkleSprites
        ).also { cachedAtlas = it }
    }

    private inline fun bakeSprite(
        widthPx: Int,
        heightPx: Int,
        density: Density,
        layoutDirection: LayoutDirection,
        crossinline block: DrawScope.() -> Unit
    ): ImageBitmap {
        val imageBitmap = AndroidBitmap.createBitmap(
            widthPx,
            heightPx,
            AndroidBitmap.Config.ARGB_8888
        ).asImageBitmap()
        val canvas = ComposeCanvas(imageBitmap)
        bakeDrawScope.draw(
            density = density,
            layoutDirection = layoutDirection,
            canvas = canvas,
            size = Size(widthPx.toFloat(), heightPx.toFloat())
        ) {
            block()
        }
        return imageBitmap
    }
}

// =================================================================================================
// 5. PUBLIC REUSABLE JETPACK COMPOSE COMPONENT
// =================================================================================================

/**
 * Native Jetpack Compose recreation of the Flipp PDF neo-brutalist illustration with its
 * four-phase choreography:
 * 1. Enlarged central PDF document (surrounding cards hidden).
 * 2. Smooth central PDF zoom-out to reference scale.
 * 3. Staggered emergence of all eight surrounding tool cards from behind the central document.
 * 4. Continuous, slow circular orbit around the stationary central PDF with upright cards.
 */
@Composable
fun FlippPdfIllustration(
    modifier: Modifier = Modifier,
    size: Dp = 320.dp,
    enableAnimation: Boolean = true,
    enableOrbit: Boolean = true,
    isVisible: Boolean = true,
    playEntranceOnStart: Boolean = true,
    replayKey: Any = Unit,
    onEntranceCompleted: () -> Unit = {}
) {
    val drawingCache = remember { FlippPdfDrawingCache() }
    val atlasCache = remember { FlippPdfSpriteAtlasCache() }
    val animState = rememberFlippPdfAnimationState(
        enableAnimation = enableAnimation,
        enableOrbit = enableOrbit,
        isVisible = isVisible,
        playEntranceOnStart = playEntranceOnStart,
        replayKey = replayKey,
        onEntranceCompleted = onEntranceCompleted
    )

    val resolvedSizeModifier = if (size.isSpecified) {
        modifier.then(Modifier.size(size))
    } else {
        modifier
    }

    Box(
        modifier = resolvedSizeModifier
            .semantics {
                contentDescription =
                    "Flipp PDF tools illustration with central PDF document and eight surrounding tool icons"
            }
    ) {
        // Layer 1 & 2: Animated surrounding 8 tool cards and 2 sparkles.
        // Rendered behind the central PDF so cards emerge naturally during Phase 3.
        Canvas(modifier = Modifier.matchParentSize()) {
            val minDimension = min(this.size.width, this.size.height)
            if (minDimension <= 1f) return@Canvas

            val uniformScale = minDimension / FlippPdfMetrics.VIRTUAL_SIZE
            val originX = (this.size.width - FlippPdfMetrics.VIRTUAL_SIZE * uniformScale) / 2f
            val originY = (this.size.height - FlippPdfMetrics.VIRTUAL_SIZE * uniformScale) / 2f

            val atlas = atlasCache.obtain(
                minDimensionPx = minDimension,
                uniformScale = uniformScale,
                drawingCache = drawingCache,
                density = this,
                layoutDirection = this.layoutDirection
            )

            val orbitBlend = animState.orbitMorph.value
            val orbitDeltaDeg = animState.orbitAngleDeg.value
            val scaleRatio = uniformScale / atlas.exactScale

            // Layer 1: Surrounding 8 tool cards
            for (index in TOOL_CARD_SPECS.indices) {
                val spec = TOOL_CARD_SPECS[index]
                val progress = animState.cardProgress[index].value
                if (progress <= 0.001f) continue

                val activeRadius = lerpFloat(spec.refRadius, FlippPdfMetrics.ORBIT_RADIUS, orbitBlend)
                val baseAngleDeg = lerpAngleDeg(spec.refAngleDeg, spec.orbitAngleDeg, orbitBlend)
                val currentAngleRad = ((baseAngleDeg + orbitDeltaDeg) * PI / 180.0)

                val targetX = FlippPdfMetrics.CENTER + (activeRadius * cos(currentAngleRad)).toFloat()
                val targetY = FlippPdfMetrics.CENTER + (activeRadius * sin(currentAngleRad)).toFloat()

                val startX = FlippPdfMetrics.CENTER + spec.refOffsetX * 0.08f
                val startY = FlippPdfMetrics.CENTER + spec.refOffsetY * 0.08f + FlippPdfMetrics.EMERGE_VERTICAL_DROP

                val currentX = lerpFloat(startX, targetX, progress)
                val currentY = lerpFloat(startY, targetY, progress)
                val cardScale = lerpFloat(FlippPdfMetrics.EMERGE_START_SCALE, 1f, progress)

                val drawLeft = originX + (currentX + FlippPdfSpriteBounds.CARD_LEFT * cardScale) * uniformScale
                val drawTop = originY + (currentY + FlippPdfSpriteBounds.CARD_TOP * cardScale) * uniformScale
                val quadScale = cardScale * scaleRatio

                if (quadScale in 0.999f..1.001f) {
                    drawContext.canvas.drawImage(
                        image = atlas.cardSprites[index],
                        topLeftOffset = Offset(drawLeft, drawTop),
                        paint = drawingCache.spritePaint
                    )
                } else {
                    translate(left = drawLeft, top = drawTop) {
                        scale(scale = quadScale, pivot = Offset.Zero) {
                            drawContext.canvas.drawImage(
                                image = atlas.cardSprites[index],
                                topLeftOffset = Offset.Zero,
                                paint = drawingCache.spritePaint
                            )
                        }
                    }
                }
            }

            // Layer 2: Two decorative yellow sparkles nestled in negative-space pockets
            for (index in SPARKLE_SPECS.indices) {
                val spec = SPARKLE_SPECS[index]
                val progress = animState.sparkleProgress[index].value
                if (progress <= 0.001f) continue

                val activeRadius = lerpFloat(spec.refRadius, spec.orbitRadius, orbitBlend)
                val baseAngleDeg = lerpAngleDeg(spec.refAngleDeg, spec.orbitAngleDeg, orbitBlend)
                val currentAngleRad = ((baseAngleDeg + orbitDeltaDeg) * PI / 180.0)

                val sx = FlippPdfMetrics.CENTER + (activeRadius * cos(currentAngleRad)).toFloat()
                val sy = FlippPdfMetrics.CENTER + (activeRadius * sin(currentAngleRad)).toFloat() +
                    lerpFloat(24f, 0f, progress)

                val drawLeft = originX + (sx - FlippPdfSpriteBounds.SPARKLE_HALF * progress) * uniformScale
                val drawTop = originY + (sy - FlippPdfSpriteBounds.SPARKLE_HALF * progress) * uniformScale
                val quadScale = progress * scaleRatio

                if (quadScale in 0.999f..1.001f) {
                    drawContext.canvas.drawImage(
                        image = atlas.sparkleSprites[index],
                        topLeftOffset = Offset(drawLeft, drawTop),
                        paint = drawingCache.spritePaint
                    )
                } else {
                    translate(left = drawLeft, top = drawTop) {
                        scale(scale = quadScale, pivot = Offset.Zero) {
                            drawContext.canvas.drawImage(
                                image = atlas.sparkleSprites[index],
                                topLeftOffset = Offset.Zero,
                                paint = drawingCache.spritePaint
                            )
                        }
                    }
                }
            }
        }

        // Layer 3: Stationary dominant central PDF document in an independent RenderNode/Draw scope.
        // Because it only reads centralScale, Android HWUI caches it once settled after Phase 2
        // and skips re-recording/re-drawing it on every orbit frame.
        Canvas(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer()
        ) {
            val minDimension = min(this.size.width, this.size.height)
            if (minDimension <= 1f) return@Canvas

            val uniformScale = minDimension / FlippPdfMetrics.VIRTUAL_SIZE
            val originX = (this.size.width - FlippPdfMetrics.VIRTUAL_SIZE * uniformScale) / 2f
            val originY = (this.size.height - FlippPdfMetrics.VIRTUAL_SIZE * uniformScale) / 2f

            val atlas = atlasCache.obtain(
                minDimensionPx = minDimension,
                uniformScale = uniformScale,
                drawingCache = drawingCache,
                density = this,
                layoutDirection = this.layoutDirection
            )

            val centralDocScale = animState.centralScale.value
            val quadScale = centralDocScale * (uniformScale / atlas.exactScale)
            val drawLeft = originX + (FlippPdfMetrics.CENTER + FlippPdfSpriteBounds.CENTRAL_LEFT * centralDocScale) * uniformScale
            val drawTop = originY + (FlippPdfMetrics.CENTER + FlippPdfSpriteBounds.CENTRAL_TOP * centralDocScale) * uniformScale

            if (quadScale in 0.999f..1.001f) {
                drawContext.canvas.drawImage(
                    image = atlas.centralPdfSprite,
                    topLeftOffset = Offset(drawLeft, drawTop),
                    paint = drawingCache.spritePaint
                )
            } else {
                translate(left = drawLeft, top = drawTop) {
                    scale(scale = quadScale, pivot = Offset.Zero) {
                        drawContext.canvas.drawImage(
                            image = atlas.centralPdfSprite,
                            topLeftOffset = Offset.Zero,
                            paint = drawingCache.spritePaint
                        )
                    }
                }
            }
        }
    }
}

// =================================================================================================
// 6. MODULAR DRAWING FUNCTIONS (CENTRAL PDF & ALL EIGHT CUSTOM TOOL CARDS)
// =================================================================================================

/**
 * Draws the dominant central PDF document with its offset black shadow, purple backing sheet,
 * white dog-eared front page, tilted pink "PDF" badge, and two grey summary lines.
 */
private fun DrawScope.drawCentralPdfDocument(cache: FlippPdfDrawingCache) {
    // 1. Cohesive neo-brutalist offset black shadows for both sheets
    drawPath(cache.centralPurpleShadowPath, color = FlippPdfColors.Black, style = Fill)
    drawPath(cache.centralFrontShadowPath, color = FlippPdfColors.Black, style = Fill)

    // 2. Purple backing sheet with thick black outline
    drawPath(cache.centralPurpleSheetPath, color = FlippPdfColors.Purple, style = Fill)
    drawPath(cache.centralPurpleSheetPath, color = FlippPdfColors.Black, style = cache.centralOutlineStroke)

    // 3. White front PDF sheet with thick black outline and rounded dog-ear crease
    drawPath(cache.centralFrontSheetPath, color = FlippPdfColors.White, style = Fill)
    drawPath(cache.centralFrontSheetPath, color = FlippPdfColors.Black, style = cache.centralOutlineStroke)
    drawPath(cache.centralDogEarPath, color = FlippPdfColors.Black, style = cache.centralFoldStroke)

    // 4. Slightly tilted Pink "PDF" badge and custom vector typography
    translate(left = -8f, top = -18f) {
        rotate(degrees = -4.5f, pivot = Offset.Zero) {
            drawPath(cache.pdfBadgePath, color = FlippPdfColors.Pink, style = Fill)
            drawPath(cache.pdfLettersPath, color = FlippPdfColors.White, style = Fill)
        }
    }

    // 5. Two rounded grey document text bars below the badge
    translate(left = -8f, top = 74f) {
        rotate(degrees = -3.2f, pivot = Offset.Zero) {
            drawLine(
                color = FlippPdfColors.Grey,
                start = Offset(-82f, -14f),
                end = Offset(82f, -14f),
                strokeWidth = 20f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = FlippPdfColors.Grey,
                start = Offset(-82f, 22f),
                end = Offset(52f, 22f),
                strokeWidth = 20f,
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Draws a unified neo-brutalist card container and delegates its bespoke vector icon.
 */
private fun DrawScope.drawToolCard(type: ToolCardType, cache: FlippPdfDrawingCache) {
    // Unified offset black shadow + coloured face + thick black outline
    drawPath(cache.cardShadowPath, color = FlippPdfColors.Black, style = Fill)
    drawPath(cache.cardFacePath, color = type.cardColor, style = Fill)
    drawPath(cache.cardFacePath, color = FlippPdfColors.Black, style = cache.cardOutlineStroke)

    when (type) {
        ToolCardType.SCANNING -> drawScanningIcon(cache)
        ToolCardType.CONVERSION -> drawConversionIcon(cache)
        ToolCardType.MERGING -> drawMergingIcon(cache)
        ToolCardType.COMPRESSION -> drawCompressionIcon(cache)
        ToolCardType.SPLITTING -> drawSplittingIcon(cache)
        ToolCardType.EDITING -> drawEditingIcon(cache)
        ToolCardType.SIGNATURE -> drawSignatureIcon(cache)
        ToolCardType.PROTECTION -> drawProtectionIcon(cache)
    }
}

/** Card 1 (Top — Blue): Four chunky yellow scanning brackets framing a white document. */
private fun DrawScope.drawScanningIcon(cache: FlippPdfDrawingCache) {
    val signs = arrayOf(1f to 1f, -1f to 1f, 1f to -1f, -1f to -1f)
    for ((sx, sy) in signs) {
        scale(scaleX = sx, scaleY = sy, pivot = Offset.Zero) {
            drawPath(cache.scanBracketTopLeftPath, color = FlippPdfColors.Yellow, style = Fill)
            drawPath(cache.scanBracketTopLeftPath, color = FlippPdfColors.Black, style = cache.iconStrokeMedium)
        }
    }

    translate(left = 0f, top = 2f) {
        drawPath(cache.scanDocBodyPath, color = FlippPdfColors.White, style = Fill)
        drawPath(cache.scanDocBodyPath, color = FlippPdfColors.Black, style = cache.iconStrokeMedium)
        drawPath(cache.scanDocFoldPath, color = FlippPdfColors.Black, style = cache.iconStrokeMedium)

        drawLine(FlippPdfColors.Grey, Offset(-22f, -12f), Offset(18f, -12f), 8.5f, StrokeCap.Round)
        drawLine(FlippPdfColors.Grey, Offset(-22f, 6f), Offset(22f, 6f), 8.5f, StrokeCap.Round)
        drawLine(FlippPdfColors.Grey, Offset(-22f, 24f), Offset(10f, 24f), 8.5f, StrokeCap.Round)
    }
}

/** Card 2 (Upper-Left — Mint): Overlapping white & yellow documents with pink/blue curved arrows. */
private fun DrawScope.drawConversionIcon(cache: FlippPdfDrawingCache) {
    translate(left = 24f, top = 12f) {
        drawPath(cache.convertDocBodyPath, color = FlippPdfColors.Yellow, style = Fill)
        drawPath(cache.convertDocBodyPath, color = FlippPdfColors.Black, style = cache.iconStrokeMedium)
        drawPath(cache.convertDocFoldPath, color = FlippPdfColors.Black, style = cache.iconStrokeMedium)
    }

    translate(left = -24f, top = -10f) {
        drawPath(cache.convertDocBodyPath, color = FlippPdfColors.White, style = Fill)
        drawPath(cache.convertDocBodyPath, color = FlippPdfColors.Black, style = cache.iconStrokeMedium)
        drawPath(cache.convertDocFoldPath, color = FlippPdfColors.Black, style = cache.iconStrokeMedium)

        drawLine(FlippPdfColors.Grey, Offset(-20f, -18f), Offset(10f, -18f), 7.5f, StrokeCap.Round)
        drawLine(FlippPdfColors.Grey, Offset(-20f, -2f), Offset(14f, -2f), 7.5f, StrokeCap.Round)
        drawLine(FlippPdfColors.Grey, Offset(-20f, 14f), Offset(6f, 14f), 7.5f, StrokeCap.Round)
    }

    drawPath(cache.convertUpperPinkArrowPath, color = FlippPdfColors.Pink, style = Fill)
    drawPath(cache.convertUpperPinkArrowPath, color = FlippPdfColors.Black, style = cache.iconStrokeMedium)

    drawPath(cache.convertLowerBlueArrowPath, color = FlippPdfColors.Blue, style = Fill)
    drawPath(cache.convertLowerBlueArrowPath, color = FlippPdfColors.Black, style = cache.iconStrokeMedium)
}

/** Card 3 (Upper-Right — Yellow): Two white documents united by a foreground pink inverted-Y hub. */
private fun DrawScope.drawMergingIcon(cache: FlippPdfDrawingCache) {
    translate(left = 28f, top = 4f) {
        drawPath(cache.mergeRightDocBodyPath, color = FlippPdfColors.White, style = Fill)
        drawPath(cache.mergeRightDocBodyPath, color = FlippPdfColors.Black, style = cache.iconStrokeMedium)
        drawPath(cache.mergeRightDocFoldPath, color = FlippPdfColors.Black, style = cache.iconStrokeMedium)

        drawLine(FlippPdfColors.Grey, Offset(-12f, -10f), Offset(16f, -10f), 7.5f, StrokeCap.Round)
        drawLine(FlippPdfColors.Grey, Offset(-12f, 6f), Offset(18f, 6f), 7.5f, StrokeCap.Round)
        drawLine(FlippPdfColors.Grey, Offset(-12f, 22f), Offset(10f, 22f), 7.5f, StrokeCap.Round)
    }

    translate(left = -28f, top = -14f) {
        drawPath(cache.mergeLeftDocBodyPath, color = FlippPdfColors.White, style = Fill)
        drawPath(cache.mergeLeftDocBodyPath, color = FlippPdfColors.Black, style = cache.iconStrokeMedium)
        drawPath(cache.mergeLeftDocFoldPath, color = FlippPdfColors.Black, style = cache.iconStrokeMedium)

        drawLine(FlippPdfColors.Grey, Offset(-21f, -16f), Offset(12f, -16f), 7.5f, StrokeCap.Round)
        drawLine(FlippPdfColors.Grey, Offset(-21f, 0f), Offset(16f, 0f), 7.5f, StrokeCap.Round)
        drawLine(FlippPdfColors.Grey, Offset(-21f, 16f), Offset(6f, 16f), 7.5f, StrokeCap.Round)
    }

    translate(left = 6f, top = 34f) {
        drawPath(cache.mergeTripodPath, color = FlippPdfColors.Pink, style = Fill)
        drawPath(cache.mergeTripodPath, color = FlippPdfColors.Black, style = cache.iconStrokeMedium)
    }
}

/** Card 4 (Middle-Left — Pink): Large white document with four inward compression arrows. */
private fun DrawScope.drawCompressionIcon(cache: FlippPdfDrawingCache) {
    drawPath(cache.compressDocBodyPath, color = FlippPdfColors.White, style = Fill)
    drawPath(cache.compressDocBodyPath, color = FlippPdfColors.Black, style = cache.iconStrokeHeavy)
    drawPath(cache.compressDocFoldPath, color = FlippPdfColors.Black, style = cache.iconStrokeHeavy)

    drawPath(cache.compressArrowsPath, color = FlippPdfColors.Pink, style = cache.compressHaloStroke)
    drawPath(cache.compressArrowsPath, color = FlippPdfColors.Black, style = cache.iconStrokeHeavy)
}

/** Card 5 (Middle-Right — Blue): Source document splitting via a pink forked arrow into two docs. */
private fun DrawScope.drawSplittingIcon(cache: FlippPdfDrawingCache) {
    translate(left = -44f, top = 2f) {
        drawPath(cache.splitLeftDocBodyPath, color = FlippPdfColors.White, style = Fill)
        drawPath(cache.splitLeftDocBodyPath, color = FlippPdfColors.Black, style = cache.iconStrokeMedium)
        drawPath(cache.splitLeftDocFoldPath, color = FlippPdfColors.Black, style = cache.iconStrokeMedium)

        drawLine(FlippPdfColors.Grey, Offset(-16f, -12f), Offset(8f, -12f), 7f, StrokeCap.Round)
        drawLine(FlippPdfColors.Grey, Offset(-16f, 4f), Offset(14f, 4f), 7f, StrokeCap.Round)
        drawLine(FlippPdfColors.Grey, Offset(-16f, 20f), Offset(6f, 20f), 7f, StrokeCap.Round)
    }

    translate(left = 54f, top = -36f) {
        drawPath(cache.splitSmallDocBodyPath, color = FlippPdfColors.White, style = Fill)
        drawPath(cache.splitSmallDocBodyPath, color = FlippPdfColors.Black, style = cache.iconStrokeLight)
        drawPath(cache.splitSmallDocFoldPath, color = FlippPdfColors.Black, style = cache.iconStrokeLight)

        drawLine(FlippPdfColors.Grey, Offset(-10f, -2f), Offset(10f, -2f), 6f, StrokeCap.Round)
        drawLine(FlippPdfColors.Grey, Offset(-10f, 11f), Offset(4f, 11f), 6f, StrokeCap.Round)
    }

    translate(left = 54f, top = 38f) {
        drawPath(cache.splitSmallDocBodyPath, color = FlippPdfColors.White, style = Fill)
        drawPath(cache.splitSmallDocBodyPath, color = FlippPdfColors.Black, style = cache.iconStrokeLight)
        drawPath(cache.splitSmallDocFoldPath, color = FlippPdfColors.Black, style = cache.iconStrokeLight)

        drawLine(FlippPdfColors.Grey, Offset(-10f, -2f), Offset(10f, -2f), 6f, StrokeCap.Round)
        drawLine(FlippPdfColors.Grey, Offset(-10f, 11f), Offset(4f, 11f), 6f, StrokeCap.Round)
    }

    drawPath(cache.splitBranchArrowPath, color = FlippPdfColors.Pink, style = Fill)
    drawPath(cache.splitBranchArrowPath, color = FlippPdfColors.Black, style = cache.iconStrokeLight)
}

/** Card 6 (Bottom-Left — Yellow): White document with highlighted lines and diagonal pencil. */
private fun DrawScope.drawEditingIcon(cache: FlippPdfDrawingCache) {
    translate(left = -12f, top = -4f) {
        drawPath(cache.editDocBodyPath, color = FlippPdfColors.White, style = Fill)
        drawPath(cache.editDocBodyPath, color = FlippPdfColors.Black, style = cache.iconStrokeHeavy)
        drawPath(cache.editDocFoldPath, color = FlippPdfColors.Black, style = cache.iconStrokeHeavy)

        drawLine(FlippPdfColors.Grey, Offset(-34f, -32f), Offset(10f, -32f), 9f, StrokeCap.Round)
        drawLine(FlippPdfColors.Yellow, Offset(-34f, -10f), Offset(22f, -10f), 11.5f, StrokeCap.Round)
        drawLine(FlippPdfColors.Yellow, Offset(-34f, 12f), Offset(14f, 12f), 11.5f, StrokeCap.Round)
        drawLine(FlippPdfColors.Yellow, Offset(-34f, 34f), Offset(0f, 34f), 11.5f, StrokeCap.Round)
    }

    translate(left = 36f, top = 16f) {
        rotate(degrees = 38f, pivot = Offset.Zero) {
            drawPath(cache.pencilEraserPath, color = FlippPdfColors.Pink, style = Fill)
            drawPath(cache.pencilBodyPath, color = FlippPdfColors.Yellow, style = Fill)
            drawPath(cache.pencilWoodPath, color = FlippPdfColors.White, style = Fill)
            drawPath(cache.pencilLeadPath, color = FlippPdfColors.Black, style = Fill)

            drawLine(FlippPdfColors.Black, Offset(-14f, -32f), Offset(14f, -32f), 7.5f, StrokeCap.Round)
            drawLine(FlippPdfColors.Black, Offset(-14f, 20f), Offset(14f, 20f), 7.5f, StrokeCap.Round)
            drawPath(cache.pencilOuterContourPath, color = FlippPdfColors.Black, style = cache.iconStrokeMedium)
        }
    }
}

/** Card 7 (Bottom-Centre — Mint): White signature box with pink baseline and black cursive script. */
private fun DrawScope.drawSignatureIcon(cache: FlippPdfDrawingCache) {
    drawPath(cache.signaturePadPath, color = FlippPdfColors.White, style = Fill)
    drawPath(cache.signaturePadPath, color = FlippPdfColors.Black, style = cache.iconStrokeHeavy)

    drawLine(
        color = FlippPdfColors.Pink,
        start = Offset(-32f, 32f),
        end = Offset(48f, 32f),
        strokeWidth = 10f,
        cap = StrokeCap.Round
    )

    drawPath(cache.cursiveSignaturePath, color = FlippPdfColors.Black, style = cache.iconStrokeHeavy)
}

/** Card 8 (Bottom-Right — Purple): Yellow heraldic shield containing a white & black padlock. */
private fun DrawScope.drawProtectionIcon(cache: FlippPdfDrawingCache) {
    drawPath(cache.shieldPath, color = FlippPdfColors.Yellow, style = Fill)
    drawPath(cache.shieldPath, color = FlippPdfColors.Black, style = cache.iconStrokeHeavy)

    translate(left = 0f, top = 2f) {
        drawPath(cache.lockShacklePath, color = FlippPdfColors.Black, style = cache.iconStrokeHeavy)
        drawPath(cache.lockBodyPath, color = FlippPdfColors.White, style = Fill)
        drawPath(cache.lockBodyPath, color = FlippPdfColors.Black, style = cache.iconStrokeHeavy)

        drawCircle(color = FlippPdfColors.Black, radius = 6.5f, center = Offset(0f, 12f))
        drawLine(
            color = FlippPdfColors.Black,
            start = Offset(0f, 14f),
            end = Offset(0f, 26f),
            strokeWidth = 6.5f,
            cap = StrokeCap.Round
        )
    }
}

// =================================================================================================
// 7. MATH UTILITIES
// =================================================================================================

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

/**
 * Interpolates between two angles in degrees along the shortest angular arc.
 */
private fun lerpAngleDeg(startDeg: Float, targetDeg: Float, fraction: Float): Float {
    var delta = (targetDeg - startDeg) % 360f
    if (delta > 180f) delta -= 360f
    if (delta <= -180f) delta += 360f
    return startDeg + delta * fraction
}
