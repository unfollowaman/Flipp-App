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
// Spacing Grid (4dp Half-Step, 8dp Base — Stitch Design System)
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
    val ContentMaxWidth: Dp = 600.dp
    val MinTouchTarget: Dp = 48.dp
}

// -----------------------------------------------------------------------------
// Corner Radii & Material 3 Shapes (Authoritative Stitch Spec: 16 / 20 / 24 / 9999dp)
// All buttons, icon badges, chips, inputs, and pills use CircleShape (9999dp).
// All cards, containers, and dropzones use heavily rounded 24dp corners.
// -----------------------------------------------------------------------------
object FlippRadius {
    val Xs: Dp = 12.dp        // compact inner doc thumbnails / page previews
    val Sm: Dp = 16.dp        // rounded-sm (16px)
    val Default: Dp = 20.dp   // rounded-DEFAULT (20px)
    val Md: Dp = 24.dp        // rounded-md (24px)
    val Lg: Dp = 24.dp        // rounded-lg (24px)
    val Xl: Dp = 24.dp        // rounded-xl (24px)
    val Full: Dp = 9999.dp    // rounded-full (buttons, badges, chips, inputs, pills)
}

val FlippShapes = Shapes(
    extraSmall = RoundedCornerShape(FlippRadius.Sm),
    small = RoundedCornerShape(FlippRadius.Default),
    medium = RoundedCornerShape(FlippRadius.Md),
    large = RoundedCornerShape(FlippRadius.Lg),
    extraLarge = RoundedCornerShape(FlippRadius.Xl)
)

// -----------------------------------------------------------------------------
// Structural Borders & Zero-Blur Hard-Offset Shadows (Stitch CSS Tokens)
// -----------------------------------------------------------------------------
object FlippBorders {
    val Hairline: Dp = 1.dp        // internal dividers & subtle rules
    val Compact: Dp = 1.5.dp       // compact badges, swatches, studio controls
    val Ui: Dp = 2.dp              // .cb-border (2px solid #111111)
    val Illustration: Dp = 2.5.dp  // vector artwork & emphasized outlines
}

object FlippShadow {
    val None: Dp = 0.dp            // disabled / flat
    val PressedResidual: Dp = 1.dp // pressed keycap residual shadow
    val Xs: Dp = 2.dp              // compact badge / mini toggle shadow
    val Sm: Dp = 3.dp              // .cb-shadow-sm (3px 3px 0 #111111)
    val DropZone: Dp = 3.dp        // focused input & drop zone
    val Md: Dp = 4.dp              // .cb-shadow-md (4px 4px 0 #111111)
    val Lg: Dp = 5.dp              // prominent floating shell
    val Pink: Dp = 3.dp            // .cb-shadow-pink (3px 3px 0 #FF4D94)
    val PinkLgX: Dp = 2.dp         // .cb-shadow-pink-lg X (2px 4px 0 #FF4D94)
    val PinkLgY: Dp = 4.dp         // .cb-shadow-pink-lg Y (2px 4px 0 #FF4D94)
    val NavX: Dp = 0.dp            // .cb-shadow-nav X (0px 5px 0 #FF4D94)
    val NavY: Dp = 5.dp            // .cb-shadow-nav Y (0px 5px 0 #FF4D94)
    val Lavender: Dp = 4.dp        // .cb-shadow-lavender (4px 4px 0 #D9BFFF)
}

// -----------------------------------------------------------------------------
// Motion Curves, Timings & Reduced-Motion Support (Stitch Motion Spec)
// -----------------------------------------------------------------------------
object FlippMotion {
    const val PressSnapDurationMs: Int = 100
    const val InteractiveDurationMs: Int = 120
    const val CardHoverDurationMs: Int = 150
    const val ProgressDurationMs: Int = 250
    const val SheetEnterDurationMs: Int = 240
    const val SheetExitDurationMs: Int = 160
    const val GenieDurationMs: Int = 380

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

internal fun prefersReducedMotion(context: android.content.Context): Boolean = try {
    val scale = Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f
    )
    scale == 0f
} catch (_: Exception) {
    false
}

/**
 * Checks Android's system reduced-motion setting (`ANIMATOR_DURATION_SCALE == 0f`)
 * so tactile press animations, sheets, and progress bars fall back cleanly.
 */
@Composable
fun rememberPrefersReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) { prefersReducedMotion(context) }
}
