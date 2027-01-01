package com.example.ui.theme

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle

@Immutable
data class FlippExtendedColors(
    val ink: Color,
    val border: Color,
    val shadow: Color,
    val shadowPink: Color,
    val shadowLavender: Color,
    val candyYellow: Color,
    val onCandyYellow: Color,
    val candyPink: Color,
    val onCandyPink: Color,
    val candyBlue: Color,
    val onCandyBlue: Color,
    val candyMint: Color,
    val onCandyMint: Color,
    val candyLavender: Color,
    val onCandyLavender: Color,
    val candyCyan: Color,
    val onCandyCyan: Color,
    val candyCoral: Color,
    val onCandyCoral: Color,
    val blushPink: Color,
    val amber: Color,
    val cream: Color,
    val line: Color,
    val editorStageBg: Color,
    val selectionBlue: Color,
    val mutedText: Color,
    val success: Color,
    val onSuccess: Color,
    val successSurface: Color,
    val warning: Color,
    val onWarning: Color,
    val warningSurface: Color,
    val surfaceContainerLowest: Color,
    val surfaceContainerLow: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val onSurfaceVariant: Color,
    val outlineVariant: Color
) {
    fun resolveCandyColor(lightToken: Color): Color = lightToken

    fun onCandyColor(candyColor: Color): Color = when (candyColor) {
        candyYellow, CandyYellow -> onCandyYellow
        candyPink, CandyPink -> onCandyPink
        candyBlue, CandyBlue -> onCandyBlue
        candyMint, CandyMint -> onCandyMint
        candyLavender, CandyLavender -> onCandyLavender
        candyCyan, CandyCyan -> onCandyCyan
        candyCoral, CandyCoral -> onCandyCoral
        else -> if (candyColor.luminance() > 0.42f) InkColor else PureWhite
    }
}

private val LightFlippExtendedColors = FlippExtendedColors(
    ink = InkColor,
    border = LightOutline,
    shadow = LightShadow,
    shadowPink = ShadowPinkColor,
    shadowLavender = CandyLavender,
    candyYellow = CandyYellow,
    onCandyYellow = OnCandyYellow,
    candyPink = CandyPink,
    onCandyPink = OnCandyPink,
    candyBlue = CandyBlue,
    onCandyBlue = OnCandyBlue,
    candyMint = CandyMint,
    onCandyMint = OnCandyMint,
    candyLavender = CandyLavender,
    onCandyLavender = OnCandyLavender,
    candyCyan = CandyCyan,
    onCandyCyan = OnCandyCyan,
    candyCoral = CandyCoral,
    onCandyCoral = OnCandyCoral,
    blushPink = BlushPink,
    amber = AmberAccent,
    cream = CreamSurface,
    line = HairlineDivider,
    editorStageBg = EditorStageBg,
    selectionBlue = SelectionBlue,
    mutedText = NeutralTextMuted,
    success = SuccessColor,
    onSuccess = OnSuccessColor,
    successSurface = SuccessSurface,
    warning = WarningColor,
    onWarning = OnWarningColor,
    warningSurface = WarningSurface,
    surfaceContainerLowest = LightSurfaceContainerLowest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    onSurfaceVariant = LightOnSurfaceVariant,
    outlineVariant = LightOutlineVariant
)

val FlippLightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = LightOnTertiary,
    error = LightError,
    onError = LightOnError,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceContainerLow,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurfaceContainerLowest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant
)

val LocalFlippColors = staticCompositionLocalOf { LightFlippExtendedColors }
val LocalFlippTypography = staticCompositionLocalOf { DefaultFlippTypography }

object FlippTheme {
    val colors: FlippExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalFlippColors.current

    val typography: FlippTypographyTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalFlippTypography.current
}

@Composable
@ReadOnlyComposable
fun contentColorForCandyOrSurface(containerColor: Color): Color {
    val scheme = MaterialTheme.colorScheme
    return when (containerColor) {
        scheme.primary -> scheme.onPrimary
        scheme.primaryContainer -> scheme.onPrimaryContainer
        scheme.secondary -> scheme.onSecondary
        scheme.secondaryContainer -> scheme.onSecondaryContainer
        scheme.tertiary -> scheme.onTertiary
        scheme.errorContainer -> scheme.onErrorContainer
        scheme.surface,
        scheme.surfaceVariant,
        scheme.surfaceContainerLowest,
        scheme.surfaceContainerLow,
        scheme.surfaceContainer,
        scheme.surfaceContainerHigh,
        scheme.background -> scheme.onSurface
        else -> if (containerColor.luminance() > 0.42f) InkColor else PureWhite
    }
}

/**
 * Light-only Candy Brutalism Material 3 theme.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MyApplicationTheme(
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalFlippColors provides LightFlippExtendedColors,
        LocalFlippTypography provides DefaultFlippTypography,
        LocalOverscrollConfiguration provides null
    ) {
        MaterialTheme(
            colorScheme = FlippLightColorScheme,
            shapes = FlippShapes,
            typography = Typography
        ) {
            CompositionLocalProvider(
                LocalTextStyle provides TextStyle(
                    fontFamily = BricolageGrotesqueFontFamily,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                content = content
            )
        }
    }
}

