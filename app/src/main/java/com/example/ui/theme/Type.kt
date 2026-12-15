package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

// -----------------------------------------------------------------------------
// Bundled Local Font Families (100% Offline, Verified Static Weights & SIL OFL)
//
// Decision D10 Verification Notes:
// - The local font-util CLI provides only single-weight (400) static TTFs for
//   Plus Jakarta Sans (Regular 400) and Rubik (Light/400), without multi-weight
//   600/700/800 files or variable font fvar tables.
// - Per D10 Option A, display/headline/title/label/body roles use the authentic
//   6-weight bundled Bricolage Grotesque family (300/400/500/600/700/800, SIL OFL)
//   so ExtraBold (800), Bold (700), SemiBold (600), and Regular (400) render
//   genuinely without synthetic weight simulation or runtime downloads.
// - Monospace tabular metadata (`monoSm`) uses the genuine bundled Red Hat Mono
//   Regular (400, SIL OFL) font with `tnum` tabular figures.
// -----------------------------------------------------------------------------

val BricolageGrotesqueFontFamily = FontFamily(
    Font(resId = R.font.bricolage_grotesque_light, weight = FontWeight.Light),
    Font(resId = R.font.bricolage_grotesque_regular, weight = FontWeight.Normal),
    Font(resId = R.font.bricolage_grotesque_medium, weight = FontWeight.Medium),
    Font(resId = R.font.bricolage_grotesque_semibold, weight = FontWeight.SemiBold),
    Font(resId = R.font.bricolage_grotesque_bold, weight = FontWeight.Bold),
    Font(resId = R.font.bricolage_grotesque_extrabold, weight = FontWeight.ExtraBold),
    Font(resId = R.font.bricolage_grotesque_extrabold, weight = FontWeight.Black)
)

val RedHatMonoFontFamily = FontFamily(
    Font(resId = R.font.red_hat_mono, weight = FontWeight.Normal)
)

// -----------------------------------------------------------------------------
// Candy Brutalism 12-Role Type Scale (Exact Stitch Sizes, Line Heights & Tracking)
// Source: flipp_candy_brutalism_design_system.md
// -----------------------------------------------------------------------------

data class FlippTypographyTokens(
    val displayLg: TextStyle = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 36.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.75).sp
    ),
    val displayLgMobile: TextStyle = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 30.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.5).sp
    ),
    val headlineLg: TextStyle = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.35).sp
    ),
    val headlineMd: TextStyle = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.25).sp
    ),
    val titleLg: TextStyle = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.1).sp
    ),
    val titleMd: TextStyle = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp
    ),
    val ctaLabel: TextStyle = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp
    ),
    val bodyLg: TextStyle = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    ),
    val bodyMd: TextStyle = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp
    ),
    val labelLg: TextStyle = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp
    ),
    val labelMd: TextStyle = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.1.sp
    ),
    val labelSm: TextStyle = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp
    ),
    val monoSm: TextStyle = TextStyle(
        fontFamily = RedHatMonoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum"
    )
)

fun TextStyle.withTabularNums(): TextStyle = copy(fontFeatureSettings = "tnum")

val DefaultFlippTypography = FlippTypographyTokens()

val Typography = Typography(
    displayLarge = DefaultFlippTypography.displayLg,
    displayMedium = DefaultFlippTypography.displayLgMobile,
    displaySmall = DefaultFlippTypography.headlineLg,
    headlineLarge = DefaultFlippTypography.headlineLg,
    headlineMedium = DefaultFlippTypography.headlineMd,
    headlineSmall = DefaultFlippTypography.titleLg,
    titleLarge = DefaultFlippTypography.titleLg,
    titleMedium = DefaultFlippTypography.titleMd,
    titleSmall = DefaultFlippTypography.labelLg,
    bodyLarge = DefaultFlippTypography.bodyLg,
    bodyMedium = DefaultFlippTypography.bodyMd,
    bodySmall = DefaultFlippTypography.monoSm,
    labelLarge = DefaultFlippTypography.labelLg,
    labelMedium = DefaultFlippTypography.labelMd,
    labelSmall = DefaultFlippTypography.labelSm
)
