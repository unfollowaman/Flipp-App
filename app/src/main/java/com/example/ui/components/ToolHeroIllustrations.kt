package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BricolageGrotesqueFontFamily
import com.example.ui.theme.CandyBlue
import com.example.ui.theme.CandyCoral
import com.example.ui.theme.CandyCyan
import com.example.ui.theme.CandyLavender
import com.example.ui.theme.CandyMint
import com.example.ui.theme.CandyPink
import com.example.ui.theme.CandyYellow
import com.example.ui.theme.InkColor
import com.example.ui.theme.LightOutlineVariant
import com.example.ui.theme.LightSurfaceContainer

enum class ToolHeroKind(val accessibilityLabel: String) {
    MERGE("Two PDF documents merging into one"),
    SPLIT("PDF document with dashed cut line and scissors"),
    COMPRESS("PDF document being compressed smaller"),
    PDF_TO_IMAGES("PDF document converting to image frames"),
    PDF_TO_WORD("PDF document converting to Word DOCX"),
    PDF_TO_TEXT("PDF document extracting plain text"),
    PROTECT("PDF document protected with a padlock"),
    WATERMARK("PDF document with diagonal watermark stamp"),
    REARRANGE("PDF pages being reordered"),
    DELETE_PAGES("PDF page being removed into a trash badge"),
    EDIT_PDF("PDF document with annotation pencil"),
    SIGN_PDF("PDF document with signature line and pen"),
    IMAGES_TO_PDF("Photo frames combining into a PDF document"),
    UNLOCK("Locked PDF document opening with unlocked padlock"),
    PAGE_NUMBERS("PDF pages with numbered corner badge"),
    TEXT_TO_PDF("Plain text lines converting into a PDF document"),
    SCANNER("Document inside a camera viewfinder")
}

/**
 * Authoritative Stitch Candy Brutalism native Canvas hero illustrations (`164dp x 152dp`)
 * featuring yellow sparkle rays, tilted `-7°` lavender backing sheet, crisp white folded-corner
 * PDF document (`#EFE9D8` flap, `#111111` 3px stroke), pink `"PDF"` badge, and tool-specific motif.
 */
@Composable
fun ToolHeroIllustration(
    kind: ToolHeroKind,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(width = 164.dp, height = 152.dp)
            .semantics { contentDescription = kind.accessibilityLabel },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val s = size.width / 164f

            // Signature yellow sparkle rays
            drawLine(CandyYellow, Offset(16f * s, 42f * s), Offset(28f * s, 48f * s), 5f * s, StrokeCap.Round)
            drawLine(CandyYellow, Offset(24f * s, 24f * s), Offset(34f * s, 36f * s), 5f * s, StrokeCap.Round)
            drawLine(CandyYellow, Offset(140f * s, 34f * s), Offset(152f * s, 28f * s), 5f * s, StrokeCap.Round)

            // Tilted lavender backing sheet
            rotate(degrees = -7f, pivot = Offset(34f * s, 26f * s)) {
                val backingColor = when (kind) {
                    ToolHeroKind.MERGE -> CandyMint
                    ToolHeroKind.IMAGES_TO_PDF -> CandyYellow
                    ToolHeroKind.UNLOCK -> CandyMint
                    else -> CandyLavender
                }
                drawRoundRect(
                    color = backingColor,
                    topLeft = Offset(34f * s, 26f * s),
                    size = Size(82f * s, 102f * s),
                    cornerRadius = CornerRadius(14f * s, 14f * s)
                )
                drawRoundRect(
                    color = InkColor,
                    topLeft = Offset(34f * s, 26f * s),
                    size = Size(82f * s, 102f * s),
                    cornerRadius = CornerRadius(14f * s, 14f * s),
                    style = Stroke(width = 3f * s)
                )
            }

            // Main white folded-corner PDF sheet
            drawFoldedPdfSheet(s = s)

            // Pink PDF pill badge
            drawRoundRect(
                color = CandyPink,
                topLeft = Offset(62f * s, 44f * s),
                size = Size(44f * s, 22f * s),
                cornerRadius = CornerRadius(8f * s, 8f * s)
            )
            drawRoundRect(
                color = InkColor,
                topLeft = Offset(62f * s, 44f * s),
                size = Size(44f * s, 22f * s),
                cornerRadius = CornerRadius(8f * s, 8f * s),
                style = Stroke(width = 2.4f * s)
            )

            // Tool-specific lower / overlay graphic
            when (kind) {
                ToolHeroKind.MERGE -> {
                    drawBadgeCircle(s, 118f, 114f, 20f, CandyMint)
                    drawLine(InkColor, Offset(118f * s, 105f * s), Offset(118f * s, 123f * s), 3.2f * s, StrokeCap.Round)
                    drawLine(InkColor, Offset(109f * s, 114f * s), Offset(127f * s, 114f * s), 3.2f * s, StrokeCap.Round)
                    drawDocLines(s, 84f)
                }

                ToolHeroKind.SPLIT -> {
                    drawLine(
                        color = InkColor,
                        start = Offset(38f * s, 84f * s),
                        end = Offset(132f * s, 84f * s),
                        strokeWidth = 3f * s,
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f * s, 6f * s), 0f)
                    )
                    drawCircle(CandyYellow, 5.5f * s, Offset(76f * s, 116f * s))
                    drawCircle(InkColor, 5.5f * s, Offset(76f * s, 116f * s), style = Stroke(2.4f * s))
                    drawCircle(CandyYellow, 5.5f * s, Offset(94f * s, 116f * s))
                    drawCircle(InkColor, 5.5f * s, Offset(94f * s, 116f * s), style = Stroke(2.4f * s))
                    drawLine(InkColor, Offset(79f * s, 111f * s), Offset(93f * s, 94f * s), 2.8f * s, StrokeCap.Round)
                    drawLine(InkColor, Offset(91f * s, 111f * s), Offset(77f * s, 94f * s), 2.8f * s, StrokeCap.Round)
                }

                ToolHeroKind.COMPRESS -> {
                    drawBadgeCircle(s, 84f, 100f, 20f, CandyYellow)
                    drawLine(InkColor, Offset(84f * s, 85f * s), Offset(84f * s, 96f * s), 2.6f * s, StrokeCap.Round)
                    drawLine(InkColor, Offset(79f * s, 91f * s), Offset(84f * s, 96f * s), 2.6f * s, StrokeCap.Round)
                    drawLine(InkColor, Offset(89f * s, 91f * s), Offset(84f * s, 96f * s), 2.6f * s, StrokeCap.Round)
                    drawLine(InkColor, Offset(84f * s, 115f * s), Offset(84f * s, 104f * s), 2.6f * s, StrokeCap.Round)
                    drawLine(InkColor, Offset(79f * s, 109f * s), Offset(84f * s, 104f * s), 2.6f * s, StrokeCap.Round)
                    drawLine(InkColor, Offset(89f * s, 109f * s), Offset(84f * s, 104f * s), 2.6f * s, StrokeCap.Round)
                }

                ToolHeroKind.PDF_TO_IMAGES, ToolHeroKind.IMAGES_TO_PDF -> {
                    drawRoundRect(
                        color = CandyBlue,
                        topLeft = Offset(86f * s, 84f * s),
                        size = Size(54f * s, 44f * s),
                        cornerRadius = CornerRadius(10f * s, 10f * s)
                    )
                    drawRoundRect(
                        color = InkColor,
                        topLeft = Offset(86f * s, 84f * s),
                        size = Size(54f * s, 44f * s),
                        cornerRadius = CornerRadius(10f * s, 10f * s),
                        style = Stroke(width = 2.8f * s)
                    )
                    drawCircle(CandyYellow, 5f * s, Offset(100f * s, 97f * s))
                    val mountain = Path().apply {
                        moveTo(91f * s, 122f * s)
                        lineTo(106f * s, 106f * s)
                        lineTo(116f * s, 115f * s)
                        lineTo(124f * s, 108f * s)
                        lineTo(135f * s, 122f * s)
                        close()
                    }
                    drawPath(mountain, CandyMint)
                    drawPath(mountain, InkColor, style = Stroke(2.2f * s, join = StrokeJoin.Round))
                }

                ToolHeroKind.PDF_TO_WORD -> {
                    drawDocLines(s, 84f)
                    drawBadgeCircle(s, 120f, 112f, 20f, CandyBlue)
                    val wPath = Path().apply {
                        moveTo(110f * s, 105f * s)
                        lineTo(114f * s, 119f * s)
                        lineTo(120f * s, 109f * s)
                        lineTo(126f * s, 119f * s)
                        lineTo(130f * s, 105f * s)
                    }
                    drawPath(wPath, InkColor, style = Stroke(2.8f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }

                ToolHeroKind.PDF_TO_TEXT, ToolHeroKind.TEXT_TO_PDF -> {
                    drawRoundRect(CandyMint, Offset(54f * s, 80f * s), Size(60f * s, 9f * s), CornerRadius(4f * s, 4f * s))
                    drawRoundRect(LightOutlineVariant, Offset(54f * s, 96f * s), Size(54f * s, 7f * s), CornerRadius(3.5f * s, 3.5f * s))
                    drawRoundRect(LightOutlineVariant, Offset(54f * s, 109f * s), Size(42f * s, 7f * s), CornerRadius(3.5f * s, 3.5f * s))
                }

                ToolHeroKind.PROTECT -> {
                    drawDocLines(s, 82f)
                    drawArc(
                        color = InkColor,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = Offset(107f * s, 88f * s),
                        size = Size(22f * s, 22f * s),
                        style = Stroke(width = 3.2f * s, cap = StrokeCap.Round)
                    )
                    drawRoundRect(CandyYellow, Offset(102f * s, 100f * s), Size(32f * s, 26f * s), CornerRadius(7f * s, 7f * s))
                    drawRoundRect(InkColor, Offset(102f * s, 100f * s), Size(32f * s, 26f * s), CornerRadius(7f * s, 7f * s), style = Stroke(2.8f * s))
                    drawCircle(InkColor, 3.2f * s, Offset(118f * s, 112f * s))
                }

                ToolHeroKind.UNLOCK -> {
                    drawDocLines(s, 82f)
                    drawArc(
                        color = InkColor,
                        startAngle = 180f,
                        sweepAngle = 155f,
                        useCenter = false,
                        topLeft = Offset(113f * s, 84f * s),
                        size = Size(22f * s, 22f * s),
                        style = Stroke(width = 3.2f * s, cap = StrokeCap.Round)
                    )
                    drawRoundRect(CandyMint, Offset(102f * s, 100f * s), Size(32f * s, 26f * s), CornerRadius(7f * s, 7f * s))
                    drawRoundRect(InkColor, Offset(102f * s, 100f * s), Size(32f * s, 26f * s), CornerRadius(7f * s, 7f * s), style = Stroke(2.8f * s))
                    drawCircle(InkColor, 3.2f * s, Offset(118f * s, 112f * s))
                }

                ToolHeroKind.WATERMARK -> {
                    rotate(degrees = -18f, pivot = Offset(86f * s, 100f * s)) {
                        drawRoundRect(
                            color = CandyPink.copy(alpha = 0.85f),
                            topLeft = Offset(44f * s, 90f * s),
                            size = Size(84f * s, 22f * s),
                            cornerRadius = CornerRadius(8f * s, 8f * s)
                        )
                        drawRoundRect(
                            color = InkColor,
                            topLeft = Offset(44f * s, 90f * s),
                            size = Size(84f * s, 22f * s),
                            cornerRadius = CornerRadius(8f * s, 8f * s),
                            style = Stroke(width = 2.4f * s)
                        )
                    }
                }

                ToolHeroKind.REARRANGE -> {
                    drawBadgeCircle(s, 85f, 102f, 20f, CandyMint)
                    drawLine(InkColor, Offset(79f * s, 94f * s), Offset(79f * s, 110f * s), 2.6f * s, StrokeCap.Round)
                    drawLine(InkColor, Offset(74f * s, 99f * s), Offset(79f * s, 94f * s), 2.6f * s, StrokeCap.Round)
                    drawLine(InkColor, Offset(84f * s, 99f * s), Offset(79f * s, 94f * s), 2.6f * s, StrokeCap.Round)
                    drawLine(InkColor, Offset(91f * s, 94f * s), Offset(91f * s, 110f * s), 2.6f * s, StrokeCap.Round)
                    drawLine(InkColor, Offset(86f * s, 105f * s), Offset(91f * s, 110f * s), 2.6f * s, StrokeCap.Round)
                    drawLine(InkColor, Offset(96f * s, 105f * s), Offset(91f * s, 110f * s), 2.6f * s, StrokeCap.Round)
                }

                ToolHeroKind.DELETE_PAGES -> {
                    drawDocLines(s, 84f)
                    drawBadgeCircle(s, 118f, 112f, 20f, CandyCoral)
                    drawLine(InkColor, Offset(110f * s, 104f * s), Offset(126f * s, 120f * s), 3.2f * s, StrokeCap.Round)
                    drawLine(InkColor, Offset(126f * s, 104f * s), Offset(110f * s, 120f * s), 3.2f * s, StrokeCap.Round)
                }

                ToolHeroKind.EDIT_PDF -> {
                    drawRoundRect(CandyYellow, Offset(52f * s, 84f * s), Size(54f * s, 10f * s), CornerRadius(5f * s, 5f * s))
                    drawRoundRect(LightOutlineVariant, Offset(52f * s, 102f * s), Size(44f * s, 7f * s), CornerRadius(3.5f * s, 3.5f * s))
                    rotate(degrees = -35f, pivot = Offset(118f * s, 108f * s)) {
                        drawRoundRect(CandyLavender, Offset(108f * s, 86f * s), Size(16f * s, 44f * s), CornerRadius(5f * s, 5f * s))
                        drawRoundRect(InkColor, Offset(108f * s, 86f * s), Size(16f * s, 44f * s), CornerRadius(5f * s, 5f * s), style = Stroke(2.6f * s))
                    }
                }

                ToolHeroKind.SIGN_PDF -> {
                    val sigPath = Path().apply {
                        moveTo(52f * s, 108f * s)
                        cubicTo(62f * s, 88f * s, 74f * s, 118f * s, 86f * s, 96f * s)
                        cubicTo(94f * s, 84f * s, 98f * s, 112f * s, 114f * s, 102f * s)
                    }
                    drawPath(sigPath, InkColor, style = Stroke(3f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawLine(LightOutlineVariant, Offset(50f * s, 118f * s), Offset(118f * s, 118f * s), 2.5f * s, StrokeCap.Round)
                    drawBadgeCircle(s, 124f, 116f, 16f, CandyCyan)
                    drawLine(InkColor, Offset(118f * s, 122f * s), Offset(130f * s, 110f * s), 2.8f * s, StrokeCap.Round)
                }

                ToolHeroKind.PAGE_NUMBERS -> {
                    drawDocLines(s, 82f)
                    drawBadgeCircle(s, 118f, 112f, 19f, CandyCyan)
                    drawLine(InkColor, Offset(114f * s, 104f * s), Offset(112f * s, 120f * s), 2.4f * s, StrokeCap.Round)
                    drawLine(InkColor, Offset(124f * s, 104f * s), Offset(122f * s, 120f * s), 2.4f * s, StrokeCap.Round)
                    drawLine(InkColor, Offset(109f * s, 109f * s), Offset(127f * s, 109f * s), 2.4f * s, StrokeCap.Round)
                    drawLine(InkColor, Offset(108f * s, 115f * s), Offset(126f * s, 115f * s), 2.4f * s, StrokeCap.Round)
                }

                ToolHeroKind.SCANNER -> {
                    drawDocLines(s, 82f)
                    drawLine(CandyPink, Offset(30f * s, 26f * s), Offset(30f * s, 14f * s), 4f * s, StrokeCap.Round)
                    drawLine(CandyPink, Offset(30f * s, 14f * s), Offset(44f * s, 14f * s), 4f * s, StrokeCap.Round)
                    drawLine(CandyPink, Offset(140f * s, 122f * s), Offset(140f * s, 136f * s), 4f * s, StrokeCap.Round)
                    drawLine(CandyPink, Offset(140f * s, 136f * s), Offset(126f * s, 136f * s), 4f * s, StrokeCap.Round)
                }
            }
        }

        // Crisp "PDF" text centered inside the pink pill badge
        Text(
            text = "PDF",
            fontFamily = BricolageGrotesqueFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 11.sp,
            color = InkColor,
            modifier = Modifier.offset(x = 2.dp, y = (-20).dp)
        )
    }
}

private fun DrawScope.drawFoldedPdfSheet(s: Float) {
    val sheetPath = Path().apply {
        moveTo(52f * s, 16f * s)
        lineTo(110f * s, 16f * s)
        lineTo(132f * s, 38f * s)
        lineTo(132f * s, 124f * s)
        cubicTo(132f * s, 131.7f * s, 125.7f * s, 138f * s, 118f * s, 138f * s)
        lineTo(52f * s, 138f * s)
        cubicTo(44.3f * s, 138f * s, 38f * s, 131.7f * s, 38f * s, 124f * s)
        lineTo(38f * s, 30f * s)
        cubicTo(38f * s, 22.3f * s, 44.3f * s, 16f * s, 52f * s, 16f * s)
        close()
    }
    drawPath(path = sheetPath, color = Color.White)
    drawPath(path = sheetPath, color = InkColor, style = Stroke(width = 3f * s, join = StrokeJoin.Round))

    val flapPath = Path().apply {
        moveTo(110f * s, 16f * s)
        lineTo(110f * s, 32f * s)
        cubicTo(110f * s, 35.3f * s, 112.7f * s, 38f * s, 116f * s, 38f * s)
        lineTo(132f * s, 38f * s)
        close()
    }
    drawPath(path = flapPath, color = LightSurfaceContainer)
    drawPath(path = flapPath, color = InkColor, style = Stroke(width = 3f * s, join = StrokeJoin.Round))
}

private fun DrawScope.drawBadgeCircle(s: Float, cx: Float, cy: Float, r: Float, fill: Color) {
    drawCircle(color = fill, radius = r * s, center = Offset(cx * s, cy * s))
    drawCircle(color = InkColor, radius = r * s, center = Offset(cx * s, cy * s), style = Stroke(width = 2.8f * s))
}

private fun DrawScope.drawDocLines(s: Float, topY: Float) {
    drawRoundRect(
        color = LightOutlineVariant,
        topLeft = Offset(54f * s, topY * s),
        size = Size(56f * s, 7f * s),
        cornerRadius = CornerRadius(3.5f * s, 3.5f * s)
    )
    drawRoundRect(
        color = LightOutlineVariant,
        topLeft = Offset(54f * s, (topY + 14f) * s),
        size = Size(42f * s, 7f * s),
        cornerRadius = CornerRadius(3.5f * s, 3.5f * s)
    )
}
