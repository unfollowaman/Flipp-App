package com.example.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// -----------------------------------------------------------------------------
// Spacing Grid (8dp Base, 4dp Half-Step)
// -----------------------------------------------------------------------------
object FlippSpacing {
    val GutterXs: Dp = 4.dp
    val GutterSm: Dp = 8.dp
    val GutterMd: Dp = 12.dp
    val GutterLg: Dp = 16.dp
    val GutterXl: Dp = 24.dp
    val Section: Dp = 28.dp
    val PageMargin: Dp = 16.dp
    val MinTouchTarget: Dp = 48.dp
}

// -----------------------------------------------------------------------------
// Corner Radii & Material 3 Shapes
// -----------------------------------------------------------------------------
object FlippRadius {
    val Sm: Dp = 8.dp
    val Default: Dp = 12.dp
    val Md: Dp = 16.dp
    val Lg: Dp = 20.dp
    val Xl: Dp = 24.dp
    val Full: Dp = 9999.dp
}

val FlippShapes = Shapes(
    extraSmall = RoundedCornerShape(FlippRadius.Sm),
    small = RoundedCornerShape(FlippRadius.Default),
    medium = RoundedCornerShape(FlippRadius.Md),
    large = RoundedCornerShape(FlippRadius.Lg),
    extraLarge = RoundedCornerShape(FlippRadius.Xl)
)

// -----------------------------------------------------------------------------
// Structural Borders & Hard-Offset Solid Shadows (Zero Blur)
// -----------------------------------------------------------------------------
object FlippBorders {
    val Ui: Dp = 2.dp
    val Illustration: Dp = 2.5.dp
}

object FlippShadow {
    val Sm: Dp = 3.dp
    val Md: Dp = 4.dp
    val Pink: Dp = 3.dp
    val PressedResidual: Dp = 1.dp
}

// -----------------------------------------------------------------------------
// Motion Curves & Timings (Mechanical Keycap Press-Snap + Crisp Sheets)
// -----------------------------------------------------------------------------
object FlippMotion {
    const val PressSnapDurationMs: Int = 100
    const val SheetEnterDurationMs: Int = 240
    const val SheetExitDurationMs: Int = 160

    val PressSnapEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val SheetEnterEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val SheetExitEasing: Easing = CubicBezierEasing(0.4f, 0f, 1f, 1f)

    val PressTranslation: Dp = 2.dp

    fun pressSnapDpSpec() = tween<Dp>(
        durationMillis = PressSnapDurationMs,
        delayMillis = 0,
        easing = PressSnapEasing
    )
}
