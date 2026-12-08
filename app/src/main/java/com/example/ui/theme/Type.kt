package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

// -----------------------------------------------------------------------------
// Bundled Local Font Family: Bricolage Grotesque (100% Offline, Static Weights)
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

// -----------------------------------------------------------------------------
// Candy Brutalism Type Scale (Bricolage Grotesque — Doc 01 Display Authority)
// Tight display tracking (-0.03em to -0.04em), bold 700 CTAs, +0.05em badges.
// -----------------------------------------------------------------------------

data class FlippTypographyTokens(
    val displayLg: TextStyle = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.Black,
        fontSize = 36.sp,
        lineHeight = 38.sp,
        letterSpacing = (-1.2).sp
    ),
    val displayLgMobile: TextStyle = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.Black,
        fontSize = 30.sp,
        lineHeight = 32.sp,
        letterSpacing = (-1.0).sp
    ),
    val headlineLg: TextStyle = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.Black,
        fontSize = 24.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.75).sp
    ),
    val headlineMd: TextStyle = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 20.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.5).sp
    ),
    val titleLg: TextStyle = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.25).sp
    ),
    val titleMd: TextStyle = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.1).sp
    ),
    val ctaLabel: TextStyle = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.Bold,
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
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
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
        fontSize = 12.5.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.1.sp
    ),
    val labelSm: TextStyle = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.35.sp
    ),
    val monoSm: TextStyle = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.55.sp,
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
