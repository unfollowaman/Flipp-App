package com.example.ui.components

import android.graphics.Bitmap as AndroidBitmap
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Exact reference colour palette sampled from the Flipp PDF illustration.
 */
internal object FlippPdfColors {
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
 */
internal object FlippPdfMetrics {
    const val VIRTUAL_SIZE = 1080f
    const val CENTER = VIRTUAL_SIZE / 2f

    const val CARD_WIDTH = 214f
    const val CARD_HEIGHT = 204f
    const val CARD_CORNER_RADIUS = 40f
    const val CARD_STROKE_WIDTH = 10.5f
    const val CARD_SHADOW_OFFSET_X = 11f
    const val CARD_SHADOW_OFFSET_Y = 15f

    const val ORBIT_RADIUS = 358f
    const val INITIAL_CENTRAL_SCALE = 1.62f
    const val EMERGE_START_SCALE = 0.32f
    const val EMERGE_VERTICAL_DROP = 42f

    const val PHASE_1_HOLD_MS = 220L
    const val PHASE_2_ZOOM_OUT_MS = 680
    const val PHASE_3_STAGGER_MS = 55L
    const val PHASE_3_CARD_DURATION_MS = 480
    const val PHASE_3_SPARKLE_DURATION_MS = 380
    const val PHASE_4_ORBIT_BLEND_MS = 1100
    const val PHASE_4_ORBIT_PERIOD_MS = 28_000

    val ZoomOutEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
    val CardEmergeEasing = CubicBezierEasing(0.16f, 1.0f, 0.30f, 1.0f)
}

internal enum class ToolCardType(val cardColor: Color) {
    SCANNING(FlippPdfColors.Blue),
    MERGING(FlippPdfColors.Yellow),
    SPLITTING(FlippPdfColors.Blue),
    PROTECTION(FlippPdfColors.Purple),
    SIGNATURE(FlippPdfColors.MintGreen),
    EDITING(FlippPdfColors.Yellow),
    COMPRESSION(FlippPdfColors.Pink),
    CONVERSION(FlippPdfColors.MintGreen)
}

internal data class CardOrbitSpec(
    val type: ToolCardType,
    val refOffsetX: Float,
    val refOffsetY: Float,
    val orbitAngleDeg: Float
) {
    val refRadius: Float = hypot(refOffsetX, refOffsetY)
    val refAngleDeg: Float = (atan2(refOffsetY.toDouble(), refOffsetX.toDouble()) * 180.0 / PI).toFloat()
}

internal data class SparkleSpec(
    val refOffsetX: Float,
    val refOffsetY: Float,
    val orbitRadius: Float,
    val orbitAngleDeg: Float,
    val starRadius: Float
) {
    val refRadius: Float = hypot(refOffsetX, refOffsetY)
    val refAngleDeg: Float = (atan2(refOffsetY.toDouble(), refOffsetX.toDouble()) * 180.0 / PI).toFloat()
}

internal val TOOL_CARD_SPECS: List<CardOrbitSpec> = listOf(
    CardOrbitSpec(ToolCardType.SCANNING, refOffsetX = 0f, refOffsetY = -336f, orbitAngleDeg = -90f),
    CardOrbitSpec(ToolCardType.MERGING, refOffsetX = 262f, refOffsetY = -205f, orbitAngleDeg = -45f),
    CardOrbitSpec(ToolCardType.SPLITTING, refOffsetX = 316f, refOffsetY = 34f, orbitAngleDeg = 0f),
    CardOrbitSpec(ToolCardType.PROTECTION, refOffsetX = 256f, refOffsetY = 274f, orbitAngleDeg = 45f),
    CardOrbitSpec(ToolCardType.SIGNATURE, refOffsetX = 0f, refOffsetY = 334f, orbitAngleDeg = 90f),
    CardOrbitSpec(ToolCardType.EDITING, refOffsetX = -256f, refOffsetY = 274f, orbitAngleDeg = 135f),
    CardOrbitSpec(ToolCardType.COMPRESSION, refOffsetX = -316f, refOffsetY = 34f, orbitAngleDeg = 180f),
    CardOrbitSpec(ToolCardType.CONVERSION, refOffsetX = -262f, refOffsetY = -205f, orbitAngleDeg = -135f)
)

internal val SPARKLE_SPECS: List<SparkleSpec> = listOf(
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

internal object FlippPdfSpriteBounds {
    const val CARD_LEFT = -114f
    const val CARD_TOP = -109f
    const val CARD_WIDTH = 239f
    const val CARD_HEIGHT = 233f

    const val CENTRAL_LEFT = -166f
    const val CENTRAL_TOP = -160f
    const val CENTRAL_WIDTH = 317f
    const val CENTRAL_HEIGHT = 355f

    const val SPARKLE_HALF = 46f
    const val SPARKLE_SIZE = 92f
}

/**
 * Holds all reusable custom [Path] and [Stroke] instances constructed once per composition.
 */
internal class FlippPdfDrawingCache {

    val spritePaint = ComposePaint().apply {
        filterQuality = FilterQuality.Low
        isAntiAlias = true
    }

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

    // ---- Card 1: Scanning ----
    val scanBracketTopLeftPath: Path = buildScanBracketTopLeftPath()
    val scanDocBodyPath: Path = buildFoldedDocumentBody(width = 84f, height = 98f, fold = 23f, radius = 12f)
    val scanDocFoldPath: Path = buildFoldedDocumentFlap(width = 84f, height = 98f, fold = 23f)

    // ---- Card 2: File Conversion ----
    val convertDocBodyPath: Path = buildFoldedDocumentBody(width = 76f, height = 96f, fold = 21f, radius = 11f)
    val convertDocFoldPath: Path = buildFoldedDocumentFlap(width = 76f, height = 96f, fold = 21f)
    val convertUpperPinkArrowPath: Path = buildConversionUpperArrowPath()
    val convertLowerBlueArrowPath: Path = buildConversionLowerArrowPath()

    // ---- Card 3: PDF Merging ----
    val mergeLeftDocBodyPath: Path = buildFoldedDocumentBody(width = 78f, height = 98f, fold = 21f, radius = 11f)
    val mergeLeftDocFoldPath: Path = buildFoldedDocumentFlap(width = 78f, height = 98f, fold = 21f)
    val mergeRightDocBodyPath: Path = buildFoldedDocumentBody(width = 72f, height = 90f, fold = 19f, radius = 10f)
    val mergeRightDocFoldPath: Path = buildFoldedDocumentFlap(width = 72f, height = 90f, fold = 19f)
    val mergeTripodPath: Path = buildMergeTripodPath()

    // ---- Card 4: Compression ----
    val compressDocBodyPath: Path = buildFoldedDocumentBody(width = 120f, height = 132f, fold = 30f, radius = 16f)
    val compressDocFoldPath: Path = buildFoldedDocumentFlap(width = 120f, height = 132f, fold = 30f)
    val compressArrowsPath: Path = buildCompressionArrowsPath()

    // ---- Card 5: PDF Splitting ----
    val splitLeftDocBodyPath: Path = buildFoldedDocumentBody(width = 64f, height = 86f, fold = 18f, radius = 10f)
    val splitLeftDocFoldPath: Path = buildFoldedDocumentFlap(width = 64f, height = 86f, fold = 18f)
    val splitSmallDocBodyPath: Path = buildFoldedDocumentBody(width = 44f, height = 54f, fold = 13f, radius = 7f)
    val splitSmallDocFoldPath: Path = buildFoldedDocumentFlap(width = 44f, height = 54f, fold = 13f)
    val splitBranchArrowPath: Path = buildSplitBranchArrowPath()

    // ---- Card 6: Editing ----
    val editDocBodyPath: Path = buildFoldedDocumentBody(width = 104f, height = 124f, fold = 28f, radius = 15f)
    val editDocFoldPath: Path = buildFoldedDocumentFlap(width = 104f, height = 124f, fold = 28f)
    val pencilEraserPath: Path = buildPencilEraserPath()
    val pencilBodyPath: Path = buildPencilBodyPath()
    val pencilWoodPath: Path = buildPencilWoodPath()
    val pencilLeadPath: Path = buildPencilLeadPath()
    val pencilOuterContourPath: Path = buildPencilOuterContourPath()

    // ---- Card 7: Electronic Signature ----
    val signaturePadPath: Path = Path().apply {
        addRoundRect(
            RoundRect(
                rect = Rect(-74f, -58f, 74f, 58f),
                cornerRadius = CornerRadius(16f)
            )
        )
    }
    val cursiveSignaturePath: Path = buildCursiveSignaturePath()

    // ---- Card 8: PDF Protection ----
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

    val unitSparklePath: Path = buildUnitSparklePath()

    private fun buildCentralSheetPath(): Path = Path().apply {
        moveTo(-76f, -142f)
        lineTo(46f, -152f)
        lineTo(128f, -72f)
        lineTo(116f, 112f)
        quadraticTo(114f, 146f, 80f, 146f)
        lineTo(-102f, 146f)
        quadraticTo(-136f, 146f, -133f, 112f)
        lineTo(-116f, -104f)
        quadraticTo(-113f, -140f, -76f, -142f)
        close()
    }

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

    private fun buildPdfTypographyPath(): Path = Path().apply {
        fillType = PathFillType.EvenOdd

        // Letter 'P'
        moveTo(-64f, -23f)
        lineTo(-42f, -23f)
        cubicTo(-25f, -23f, -22f, -12f, -22f, -5f)
        cubicTo(-22f, 4f, -26f, 11f, -42f, 11f)
        lineTo(-50f, 11f)
        lineTo(-50f, 23f)
        lineTo(-64f, 23f)
        close()
        moveTo(-50f, -12f)
        lineTo(-50f, 0f)
        lineTo(-43f, 0f)
        cubicTo(-37f, 0f, -35f, -3f, -35f, -6f)
        cubicTo(-35f, -9f, -37f, -12f, -43f, -12f)
        close()

        // Letter 'D'
        moveTo(-13f, -23f)
        lineTo(5f, -23f)
        cubicTo(22f, -23f, 28f, -12f, 28f, 0f)
        cubicTo(28f, 12f, 22f, 23f, 5f, 23f)
        lineTo(-13f, 23f)
        close()
        moveTo(1f, -12f)
        lineTo(1f, 12f)
        lineTo(5f, 12f)
        cubicTo(12f, 12f, 15f, 7f, 15f, 0f)
        cubicTo(15f, -7f, 12f, -12f, 5f, -12f)
        close()

        // Letter 'F'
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

    private fun buildFoldedDocumentFlap(width: Float, height: Float, fold: Float): Path = Path().apply {
        val r = width / 2f
        val t = -height / 2f
        val elbow = fold * 0.25f

        moveTo(r - fold, t)
        lineTo(r - fold, t + fold - elbow)
        quadraticTo(r - fold, t + fold, r - fold + elbow, t + fold)
        lineTo(r, t + fold)
    }

    private fun buildScanBracketTopLeftPath(): Path = Path().apply {
        val x0 = -70f
        val y0 = -66f
        val armX = -28f
        val armY = -24f
        val thick = 16.5f
        val capR = thick / 2f

        moveTo(armX, y0)
        cubicTo(armX + capR, y0, armX + capR, y0 + thick, armX, y0 + thick)
        lineTo(x0 + thick + 6f, y0 + thick)
        quadraticTo(x0 + thick, y0 + thick, x0 + thick, y0 + thick + 6f)
        lineTo(x0 + thick, armY)
        cubicTo(x0 + thick, armY + capR, x0, armY + capR, x0, armY)
        lineTo(x0, y0 + 18f)
        quadraticTo(x0, y0, x0 + 18f, y0)
        close()
    }

    private fun buildConversionUpperArrowPath(): Path = Path().apply {
        moveTo(-26f, 12f)
        cubicTo(-16f, -12f, 10f, -16f, 28f, -12f)
        lineTo(26f, -22f)
        quadraticTo(26f, -27f, 32f, -24f)
        lineTo(54f, -6f)
        quadraticTo(58f, -2f, 54f, 2f)
        lineTo(31f, 18f)
        quadraticTo(25f, 21f, 26f, 14f)
        lineTo(28f, 6f)
        cubicTo(12f, 2f, -4f, 5f, -16f, 18f)
        cubicTo(-22f, 22f, -30f, 19f, -26f, 12f)
        close()
    }

    private fun buildConversionLowerArrowPath(): Path = Path().apply {
        moveTo(46f, 32f)
        cubicTo(36f, 56f, 8f, 60f, -12f, 56f)
        lineTo(-10f, 66f)
        quadraticTo(-10f, 71f, -16f, 68f)
        lineTo(-38f, 50f)
        quadraticTo(-42f, 46f, -38f, 42f)
        lineTo(-15f, 26f)
        quadraticTo(-9f, 23f, -10f, 30f)
        lineTo(-12f, 38f)
        cubicTo(4f, 42f, 22f, 39f, 36f, 26f)
        cubicTo(42f, 22f, 50f, 25f, 46f, 32f)
        close()
    }

    private fun buildMergeTripodPath(): Path = Path().apply {
        moveTo(-11f, -26f)
        cubicTo(-11f, -40f, 11f, -40f, 11f, -26f)
        lineTo(11f, -8f)
        quadraticTo(11f, -1f, 18f, 3f)
        lineTo(34f, 13f)
        cubicTo(46f, 20f, 34f, 39f, 22f, 32f)
        lineTo(5f, 21f)
        quadraticTo(0f, 18f, -5f, 21f)
        lineTo(-22f, 32f)
        cubicTo(-34f, 39f, -46f, 20f, -34f, 13f)
        lineTo(-18f, 3f)
        quadraticTo(-11f, -1f, -11f, -8f)
        close()
    }

    private fun buildCompressionArrowsPath(): Path = Path().apply {
        val outer = 34f
        val inner = 11f
        val head = 13f
        val cy = 5f

        moveTo(-outer, cy - outer)
        lineTo(-inner, cy - inner)
        moveTo(-inner - head, cy - inner)
        lineTo(-inner, cy - inner)
        lineTo(-inner, cy - inner - head)

        moveTo(outer, cy - outer)
        lineTo(inner, cy - inner)
        moveTo(inner + head, cy - inner)
        lineTo(inner, cy - inner)
        lineTo(inner, cy - inner - head)

        moveTo(-outer, cy + outer)
        lineTo(-inner, cy + inner)
        moveTo(-inner - head, cy + inner)
        lineTo(-inner, cy + inner)
        lineTo(-inner, cy + inner + head)

        moveTo(outer, cy + outer)
        lineTo(inner, cy + inner)
        moveTo(inner + head, cy + inner)
        lineTo(inner, cy + inner)
        lineTo(inner, cy + inner + head)
    }

    private fun buildSplitBranchArrowPath(): Path = Path().apply {
        moveTo(-14f, -6f)
        cubicTo(-1f, -6f, -3f, -38f, 15f, -38f)
        lineTo(15f, -47f)
        quadraticTo(15f, -51f, 19f, -48f)
        lineTo(35f, -34f)
        quadraticTo(38f, -31f, 35f, -28f)
        lineTo(19f, -15f)
        quadraticTo(15f, -12f, 15f, -17f)
        lineTo(15f, -23f)
        cubicTo(6f, -23f, 8f, -3f, 1f, 2f)
        cubicTo(8f, 7f, 6f, 27f, 15f, 27f)
        lineTo(15f, 21f)
        quadraticTo(15f, 16f, 19f, 19f)
        lineTo(35f, 32f)
        quadraticTo(38f, 35f, 35f, 38f)
        lineTo(19f, 52f)
        quadraticTo(15f, 55f, 15f, 51f)
        lineTo(15f, 42f)
        cubicTo(-3f, 42f, -1f, 10f, -14f, 10f)
        close()
    }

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

    private fun buildCursiveSignaturePath(): Path = Path().apply {
        moveTo(-54f, 28f)
        cubicTo(-32f, 10f, -2f, -18f, 2f, -32f)
        cubicTo(5f, -41f, -6f, -44f, -18f, -31f)
        cubicTo(-32f, -16f, -40f, 6f, -34f, 15f)
        cubicTo(-28f, 22f, -12f, 16f, 2f, 1f)
        cubicTo(6f, -3f, 8f, 2f, 6f, 10f)
        cubicTo(4f, 16f, 12f, 17f, 22f, 7f)
        cubicTo(27f, 2f, 32f, 5f, 34f, 11f)
        cubicTo(36f, 16f, 44f, 14f, 54f, 6f)
    }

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

    private fun buildLockShacklePath(): Path = Path().apply {
        moveTo(-16f, -4f)
        lineTo(-16f, -17f)
        cubicTo(-16f, -36f, 16f, -36f, 16f, -17f)
        lineTo(16f, -4f)
    }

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

internal class FlippPdfSpriteAtlas(
    val scalePxKey: Int,
    val exactScale: Float,
    val cardSprites: List<ImageBitmap>,
    val centralPdfSprite: ImageBitmap,
    val sparkleSprites: List<ImageBitmap>
)

internal class FlippPdfSpriteAtlasCache {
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

        val cardPxW = ceil(FlippPdfSpriteBounds.CARD_WIDTH * uniformScale).toInt().coerceAtLeast(48)
        val cardPxH = ceil(FlippPdfSpriteBounds.CARD_HEIGHT * uniformScale).toInt().coerceAtLeast(48)

        val cardSprites = TOOL_CARD_SPECS.map { spec ->
            bakeSprite(cardPxW, cardPxH, density, layoutDirection) {
                scale(scale = uniformScale, pivot = Offset.Zero) {
                    translate(
                        left = -FlippPdfSpriteBounds.CARD_LEFT,
                        top = -FlippPdfSpriteBounds.CARD_TOP
                    ) {
                        drawToolCard(spec.type, drawingCache)
                    }
                }
            }
        }

        val centralPxW = ceil(FlippPdfSpriteBounds.CENTRAL_WIDTH * uniformScale).toInt().coerceAtLeast(64)
        val centralPxH = ceil(FlippPdfSpriteBounds.CENTRAL_HEIGHT * uniformScale).toInt().coerceAtLeast(64)
        val centralPdfSprite = bakeSprite(centralPxW, centralPxH, density, layoutDirection) {
            scale(scale = uniformScale, pivot = Offset.Zero) {
                translate(
                    left = -FlippPdfSpriteBounds.CENTRAL_LEFT,
                    top = -FlippPdfSpriteBounds.CENTRAL_TOP
                ) {
                    drawCentralPdfDocument(drawingCache)
                }
            }
        }

        val sparklePx = ceil(FlippPdfSpriteBounds.SPARKLE_SIZE * uniformScale).toInt().coerceAtLeast(32)
        val sparkleSprites = SPARKLE_SPECS.mapIndexed { index, spec ->
            bakeSprite(sparklePx, sparklePx, density, layoutDirection) {
                scale(scale = uniformScale, pivot = Offset.Zero) {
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
            exactScale = uniformScale,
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

private fun DrawScope.drawFoldedDoc(
    bodyPath: Path,
    foldPath: Path,
    fillColor: Color,
    stroke: Stroke
) {
    drawPath(bodyPath, color = fillColor, style = Fill)
    drawPath(bodyPath, color = FlippPdfColors.Black, style = stroke)
    drawPath(foldPath, color = FlippPdfColors.Black, style = stroke)
}

internal fun DrawScope.drawCentralPdfDocument(cache: FlippPdfDrawingCache) {
    drawPath(cache.centralPurpleShadowPath, color = FlippPdfColors.Black, style = Fill)
    drawPath(cache.centralFrontShadowPath, color = FlippPdfColors.Black, style = Fill)

    drawPath(cache.centralPurpleSheetPath, color = FlippPdfColors.Purple, style = Fill)
    drawPath(cache.centralPurpleSheetPath, color = FlippPdfColors.Black, style = cache.centralOutlineStroke)

    drawPath(cache.centralFrontSheetPath, color = FlippPdfColors.White, style = Fill)
    drawPath(cache.centralFrontSheetPath, color = FlippPdfColors.Black, style = cache.centralOutlineStroke)
    drawPath(cache.centralDogEarPath, color = FlippPdfColors.Black, style = cache.centralFoldStroke)

    translate(left = -8f, top = -18f) {
        rotate(degrees = -4.5f, pivot = Offset.Zero) {
            drawPath(cache.pdfBadgePath, color = FlippPdfColors.Pink, style = Fill)
            drawPath(cache.pdfLettersPath, color = FlippPdfColors.White, style = Fill)
        }
    }

    translate(left = -8f, top = 74f) {
        rotate(degrees = -3.2f, pivot = Offset.Zero) {
            drawLine(FlippPdfColors.Grey, Offset(-82f, -14f), Offset(82f, -14f), 20f, StrokeCap.Round)
            drawLine(FlippPdfColors.Grey, Offset(-82f, 22f), Offset(52f, 22f), 20f, StrokeCap.Round)
        }
    }
}

internal fun DrawScope.drawToolCard(type: ToolCardType, cache: FlippPdfDrawingCache) {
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

private fun DrawScope.drawScanningIcon(cache: FlippPdfDrawingCache) {
    val signs = arrayOf(1f to 1f, -1f to 1f, 1f to -1f, -1f to -1f)
    for ((sx, sy) in signs) {
        scale(scaleX = sx, scaleY = sy, pivot = Offset.Zero) {
            drawPath(cache.scanBracketTopLeftPath, color = FlippPdfColors.Yellow, style = Fill)
            drawPath(cache.scanBracketTopLeftPath, color = FlippPdfColors.Black, style = cache.iconStrokeMedium)
        }
    }

    translate(left = 0f, top = 2f) {
        drawFoldedDoc(cache.scanDocBodyPath, cache.scanDocFoldPath, FlippPdfColors.White, cache.iconStrokeMedium)
        drawLine(FlippPdfColors.Grey, Offset(-22f, -12f), Offset(18f, -12f), 8.5f, StrokeCap.Round)
        drawLine(FlippPdfColors.Grey, Offset(-22f, 6f), Offset(22f, 6f), 8.5f, StrokeCap.Round)
        drawLine(FlippPdfColors.Grey, Offset(-22f, 24f), Offset(10f, 24f), 8.5f, StrokeCap.Round)
    }
}

private fun DrawScope.drawConversionIcon(cache: FlippPdfDrawingCache) {
    translate(left = 24f, top = 12f) {
        drawFoldedDoc(cache.convertDocBodyPath, cache.convertDocFoldPath, FlippPdfColors.Yellow, cache.iconStrokeMedium)
    }

    translate(left = -24f, top = -10f) {
        drawFoldedDoc(cache.convertDocBodyPath, cache.convertDocFoldPath, FlippPdfColors.White, cache.iconStrokeMedium)
        drawLine(FlippPdfColors.Grey, Offset(-20f, -18f), Offset(10f, -18f), 7.5f, StrokeCap.Round)
        drawLine(FlippPdfColors.Grey, Offset(-20f, -2f), Offset(14f, -2f), 7.5f, StrokeCap.Round)
        drawLine(FlippPdfColors.Grey, Offset(-20f, 14f), Offset(6f, 14f), 7.5f, StrokeCap.Round)
    }

    drawPath(cache.convertUpperPinkArrowPath, color = FlippPdfColors.Pink, style = Fill)
    drawPath(cache.convertUpperPinkArrowPath, color = FlippPdfColors.Black, style = cache.iconStrokeMedium)

    drawPath(cache.convertLowerBlueArrowPath, color = FlippPdfColors.Blue, style = Fill)
    drawPath(cache.convertLowerBlueArrowPath, color = FlippPdfColors.Black, style = cache.iconStrokeMedium)
}

private fun DrawScope.drawMergingIcon(cache: FlippPdfDrawingCache) {
    translate(left = 28f, top = 4f) {
        drawFoldedDoc(cache.mergeRightDocBodyPath, cache.mergeRightDocFoldPath, FlippPdfColors.White, cache.iconStrokeMedium)
        drawLine(FlippPdfColors.Grey, Offset(-12f, -10f), Offset(16f, -10f), 7.5f, StrokeCap.Round)
        drawLine(FlippPdfColors.Grey, Offset(-12f, 6f), Offset(18f, 6f), 7.5f, StrokeCap.Round)
        drawLine(FlippPdfColors.Grey, Offset(-12f, 22f), Offset(10f, 22f), 7.5f, StrokeCap.Round)
    }

    translate(left = -28f, top = -14f) {
        drawFoldedDoc(cache.mergeLeftDocBodyPath, cache.mergeLeftDocFoldPath, FlippPdfColors.White, cache.iconStrokeMedium)
        drawLine(FlippPdfColors.Grey, Offset(-21f, -16f), Offset(12f, -16f), 7.5f, StrokeCap.Round)
        drawLine(FlippPdfColors.Grey, Offset(-21f, 0f), Offset(16f, 0f), 7.5f, StrokeCap.Round)
        drawLine(FlippPdfColors.Grey, Offset(-21f, 16f), Offset(6f, 16f), 7.5f, StrokeCap.Round)
    }

    translate(left = 6f, top = 34f) {
        drawPath(cache.mergeTripodPath, color = FlippPdfColors.Pink, style = Fill)
        drawPath(cache.mergeTripodPath, color = FlippPdfColors.Black, style = cache.iconStrokeMedium)
    }
}

private fun DrawScope.drawCompressionIcon(cache: FlippPdfDrawingCache) {
    drawFoldedDoc(cache.compressDocBodyPath, cache.compressDocFoldPath, FlippPdfColors.White, cache.iconStrokeHeavy)
    drawPath(cache.compressArrowsPath, color = FlippPdfColors.Pink, style = cache.compressHaloStroke)
    drawPath(cache.compressArrowsPath, color = FlippPdfColors.Black, style = cache.iconStrokeHeavy)
}

private fun DrawScope.drawSplittingIcon(cache: FlippPdfDrawingCache) {
    translate(left = -44f, top = 2f) {
        drawFoldedDoc(cache.splitLeftDocBodyPath, cache.splitLeftDocFoldPath, FlippPdfColors.White, cache.iconStrokeMedium)
        drawLine(FlippPdfColors.Grey, Offset(-16f, -12f), Offset(8f, -12f), 7f, StrokeCap.Round)
        drawLine(FlippPdfColors.Grey, Offset(-16f, 4f), Offset(14f, 4f), 7f, StrokeCap.Round)
        drawLine(FlippPdfColors.Grey, Offset(-16f, 20f), Offset(6f, 20f), 7f, StrokeCap.Round)
    }

    for (targetY in floatArrayOf(-36f, 38f)) {
        translate(left = 54f, top = targetY) {
            drawFoldedDoc(cache.splitSmallDocBodyPath, cache.splitSmallDocFoldPath, FlippPdfColors.White, cache.iconStrokeLight)
            drawLine(FlippPdfColors.Grey, Offset(-10f, -2f), Offset(10f, -2f), 6f, StrokeCap.Round)
            drawLine(FlippPdfColors.Grey, Offset(-10f, 11f), Offset(4f, 11f), 6f, StrokeCap.Round)
        }
    }

    drawPath(cache.splitBranchArrowPath, color = FlippPdfColors.Pink, style = Fill)
    drawPath(cache.splitBranchArrowPath, color = FlippPdfColors.Black, style = cache.iconStrokeLight)
}

private fun DrawScope.drawEditingIcon(cache: FlippPdfDrawingCache) {
    translate(left = -12f, top = -4f) {
        drawFoldedDoc(cache.editDocBodyPath, cache.editDocFoldPath, FlippPdfColors.White, cache.iconStrokeHeavy)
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

private fun DrawScope.drawSignatureIcon(cache: FlippPdfDrawingCache) {
    drawPath(cache.signaturePadPath, color = FlippPdfColors.White, style = Fill)
    drawPath(cache.signaturePadPath, color = FlippPdfColors.Black, style = cache.iconStrokeHeavy)
    drawLine(FlippPdfColors.Pink, Offset(-32f, 32f), Offset(48f, 32f), 10f, StrokeCap.Round)
    drawPath(cache.cursiveSignaturePath, color = FlippPdfColors.Black, style = cache.iconStrokeHeavy)
}

private fun DrawScope.drawProtectionIcon(cache: FlippPdfDrawingCache) {
    drawPath(cache.shieldPath, color = FlippPdfColors.Yellow, style = Fill)
    drawPath(cache.shieldPath, color = FlippPdfColors.Black, style = cache.iconStrokeHeavy)

    translate(left = 0f, top = 2f) {
        drawPath(cache.lockShacklePath, color = FlippPdfColors.Black, style = cache.iconStrokeHeavy)
        drawPath(cache.lockBodyPath, color = FlippPdfColors.White, style = Fill)
        drawPath(cache.lockBodyPath, color = FlippPdfColors.Black, style = cache.iconStrokeHeavy)
        drawCircle(color = FlippPdfColors.Black, radius = 6.5f, center = Offset(0f, 12f))
        drawLine(FlippPdfColors.Black, Offset(0f, 14f), Offset(0f, 26f), 6.5f, StrokeCap.Round)
    }
}
