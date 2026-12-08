package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// -----------------------------------------------------------------------------
// Flipp — Candy Brutalism Color Tokens (Canonical Spec — Docs 01–04)
// -----------------------------------------------------------------------------

// Structural Ink & Hard-Offset Shadow Black (--black: #0d0d0d)
val InkColor = Color(0xFF0D0D0D)

// Signature 4-Color Candy Accent Palette (Doc 01 :root tokens)
val CandyYellow = Color(0xFFF5E642)       // --yellow
val OnCandyYellow = InkColor
val CandyPink = Color(0xFFF075C2)         // --pink
val OnCandyPink = InkColor
val CandyMint = Color(0xFF3DD68C)         // --mint
val OnCandyMint = InkColor
val CandyBlue = Color(0xFF6DC8F3)         // --sky-blue
val OnCandyBlue = InkColor

// Accent Pink for comic sparks, wordmark underline & cursor (shadows use InkColor per Option A)
val ShadowPinkColor = CandyPink

// Retained Secondary Pastels (Option B) + Doc 01 Accents
val CandyLavender = Color(0xFFD9BFFF)
val OnCandyLavender = InkColor
val CandyCyan = Color(0xFF9BEBF5)
val OnCandyCyan = InkColor
val CandyCoral = Color(0xFFFF6B6B)
val OnCandyCoral = InkColor
val BlushPink = Color(0xFFF5C8E8)         // --blush-pink
val AmberAccent = Color(0xFFF5A623)       // --amber
val RedError = Color(0xFFE8302A)          // --red

// Paper Surfaces & Structural Dividers (Doc 01 :root tokens)
val PureWhite = Color(0xFFFFFFFF)         // --white
val CreamSurface = Color(0xFFFAFAE8)      // --cream
val HairlineDivider = Color(0xFFDCDCD4)   // --line
val EditorStageBg = Color(0xFFECEFF4)     // PDF studio canvas surface

// Semantic Status & Editor Selection Colors (Doc 01)
val SuccessColor = Color(0xFF0E5C37)      // Savings / verified dark green text
val OnSuccessColor = PureWhite
val SuccessSurface = Color(0xFFE8FBF1)    // Pale mint confirmation tint
val WarningColor = Color(0xFF856404)      // Warning body text
val OnWarningColor = InkColor
val WarningSurface = Color(0xFFFFF4D9)    // Warm warning callout background
val SelectionBlue = Color(0xFF2563EB)     // Active object selection handle

// Neutral Text Hierarchy (Doc 01)
val NeutralTextSecondary = Color(0xFF444444)
val NeutralTextSubtle = Color(0xFF555555)
val NeutralTextMuted = Color(0xFF666666)

// Light Theme Material 3 Palette (Light-Only Candy Brutalism)
val LightPrimary = CandyYellow
val LightOnPrimary = InkColor
val LightPrimaryContainer = Color(0xFFFDF6AE)
val LightOnPrimaryContainer = InkColor
val LightSecondary = CandyPink
val LightOnSecondary = InkColor
val LightSecondaryContainer = BlushPink
val LightOnSecondaryContainer = InkColor
val LightTertiary = CandyBlue
val LightOnTertiary = InkColor
val LightError = RedError
val LightOnError = PureWhite
val LightErrorContainer = BlushPink
val LightOnErrorContainer = InkColor
val LightBackground = CreamSurface
val LightOnBackground = InkColor
val LightSurface = CreamSurface
val LightSurfaceContainerLowest = PureWhite
val LightSurfaceContainerLow = CreamSurface
val LightSurfaceContainer = Color(0xFFF2F2DC)
val LightSurfaceContainerHigh = Color(0xFFE9E9D0)
val LightOnSurface = InkColor
val LightOnSurfaceVariant = NeutralTextSecondary
val LightOutline = InkColor
val LightOutlineVariant = HairlineDivider
val LightShadow = InkColor

// Dark Theme Material 3 Palette (Preserved for compatibility)
val DarkPrimary = CandyYellow
val DarkOnPrimary = InkColor
val DarkPrimaryContainer = Color(0xFF383000)
val DarkOnPrimaryContainer = CandyYellow
val DarkSecondary = CandyPink
val DarkOnSecondary = InkColor
val DarkSecondaryContainer = Color(0xFF4D172E)
val DarkOnSecondaryContainer = BlushPink
val DarkTertiary = CandyBlue
val DarkOnTertiary = InkColor
val DarkError = Color(0xFFFFB4AB)
val DarkOnError = Color(0xFF690005)
val DarkErrorContainer = Color(0xFF93000A)
val DarkOnErrorContainer = Color(0xFFFFDAD6)
val DarkBackground = Color(0xFF161511)
val DarkOnBackground = CreamSurface
val DarkSurface = Color(0xFF161511)
val DarkSurfaceContainerLowest = Color(0xFF1F1D18)
val DarkSurfaceContainerLow = Color(0xFF26241D)
val DarkSurfaceContainer = Color(0xFF2E2B23)
val DarkSurfaceContainerHigh = Color(0xFF38352B)
val DarkOnSurface = CreamSurface
val DarkOnSurfaceVariant = Color(0xFFCEC6B4)
val DarkOutline = CreamSurface
val DarkOutlineVariant = Color(0xFF4C4739)
val DarkShadow = Color(0xFF000000)

// -----------------------------------------------------------------------------
// Legacy Token Aliases (Unified onto Canonical Candy Brutalism Tokens)
// -----------------------------------------------------------------------------
val BackgroundColor = LightSurface
val YellowColor = CandyYellow
val FlippYellow = CandyYellow
val SkyBlueColor = CandyBlue
val PinkColor = CandyPink
val MintColor = CandyMint
val RedColor = RedError
val AmberColor = AmberAccent
val CreamColor = CreamSurface
val BlackColor = InkColor
val WhiteColor = PureWhite

val DropZoneSurface = PureWhite
val MutedTextColor = NeutralTextMuted
val SubduedTextColor = NeutralTextSubtle
val CardBorderColor = InkColor
val SuccessBannerBackground = CandyMint
val ErrorBannerBackground = BlushPink
val ErrorTextColor = RedError
