package com.example.ui.theme

import android.provider.Settings
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// -----------------------------------------------------------------------------
// Spacing Grid (4dp Half-Step, 8dp Base — Doc 02)
// -----------------------------------------------------------------------------
object FlippSpacing {
    val GutterXs: Dp = 4.dp
    val GutterSm: Dp = 8.dp
    val GutterMd: Dp = 12.dp
    val GutterLg: Dp = 16.dp
    val GutterXl: Dp = 24.dp
    val Section: Dp = 28.dp
    val PageMargin: Dp = 16.dp
    val NavbarHeight: Dp = 64.dp
    val ContentMaxWidth: Dp = 680.dp
    val MinTouchTarget: Dp = 48.dp
}

// -----------------------------------------------------------------------------
// Corner Radii & Material 3 Shapes (Canonical 6 / 10 / 16 / 24dp — Doc 02)
// -----------------------------------------------------------------------------
object FlippRadius {
    val Xs: Dp = 6.dp         // --radius-sm (inputs, pills, badges, position cards)
    val Sm: Dp = 6.dp         // --radius-sm
    val Default: Dp = 10.dp   // --radius-md (CTAs, options bar, thumbs, result cards)
    val Md: Dp = 16.dp        // --radius-lg (tool cards, drop zones, modals, studio)
    val Lg: Dp = 16.dp        // --radius-lg
    val Xl: Dp = 24.dp        // --radius-xl (sheets, docked bar, step cards)
    val Full: Dp = 9999.dp    // pills, progress tracks, chips
}

val FlippShapes = Shapes(
    extraSmall = RoundedCornerShape(FlippRadius.Sm),
    small = RoundedCornerShape(FlippRadius.Default),
    medium = RoundedCornerShape(FlippRadius.Md),
    large = RoundedCornerShape(FlippRadius.Lg),
    extraLarge = RoundedCornerShape(FlippRadius.Xl)
)

// -----------------------------------------------------------------------------
// Structural Borders & Zero-Blur Hard-Offset Shadows (Doc 02 & Option A)
// -----------------------------------------------------------------------------
object FlippBorders {
    val Hairline: Dp = 1.dp        // internal dividers & footer rules
    val Compact: Dp = 1.5.dp       // compact badges, swatches, studio controls
    val Ui: Dp = 2.dp              // --border-std (2px solid #0d0d0d)
    val Illustration: Dp = 2.5.dp  // drop-zone dashed border & vector strokes
}

object FlippShadow {
    val None: Dp = 0.dp            // disabled / flat
    val PressedResidual: Dp = 1.dp // active pressed CTA / pill
    val Xs: Dp = 1.5.dp            // mode tabs, mini badges
    val Sm: Dp = 2.dp              // compact buttons, resting option cards, secondary tiles
    val DropZone: Dp = 3.dp        // resting drop zone, results header, focused input, floating pill
    val Md: Dp = 4.dp              // --shadow-hard (4px 4px 0px #0d0d0d)
    val Lg: Dp = 6.dp              // elevated drop zone
    val Pink: Dp = 3.dp            // kept for source compatibility; shadow color is #0D0D0D (Option A)
}

// -----------------------------------------------------------------------------
// Motion Curves, Timings & Reduced-Motion Support (Doc 04)
// -----------------------------------------------------------------------------
object FlippMotion {
    const val PressSnapDurationMs: Int = 100
    const val InteractiveDurationMs: Int = 120
    const val CardHoverDurationMs: Int = 150
    const val ProgressDurationMs: Int = 250
    const val SheetEnterDurationMs: Int = 240
    const val SheetExitDurationMs: Int = 160

    val PressSnapEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val SheetEnterEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val SheetExitEasing: Easing = CubicBezierEasing(0.4f, 0f, 1f, 1f)

    val PressTranslation: Dp = 2.dp

    fun pressSnapDpSpec(reducedMotion: Boolean = false): AnimationSpec<Dp> =
        if (reducedMotion) {
            snap()
        } else {
            tween(
                durationMillis = PressSnapDurationMs,
                delayMillis = 0,
                easing = PressSnapEasing
            )
        }

    fun progressFloatSpec(reducedMotion: Boolean = false): AnimationSpec<Float> =
        if (reducedMotion) {
            snap()
        } else {
            tween(
                durationMillis = ProgressDurationMs,
                easing = PressSnapEasing
            )
        }
}

/**
 * Checks Android's system reduced-motion setting (`ANIMATOR_DURATION_SCALE == 0f`)
 * so tactile press animations, sheets, and progress bars fall back cleanly.
 */
@Composable
fun rememberPrefersReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        try {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
            scale == 0f
        } catch (_: Exception) {
            false
        }
    }
}
