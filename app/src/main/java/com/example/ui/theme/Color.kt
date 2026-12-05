package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// -----------------------------------------------------------------------------
// Flipp — Candy Brutalism Color Tokens (Light & Dark Themes)
// -----------------------------------------------------------------------------

// Brand, Structural Ink & Signature Hard Shadow Accents
val InkColor = Color(0xFF111111)
val ShadowPinkColor = Color(0xFFFF4D94)

// Candy Solids (Theme-Shared vibrant fills paired with high-contrast dark ink)
val CandyYellow = Color(0xFFFFE01B)
val OnCandyYellow = Color(0xFF111111)
val CandyPink = Color(0xFFFF7DB1)
val OnCandyPink = Color(0xFF111111)
val CandyBlue = Color(0xFF85C7F2)
val OnCandyBlue = Color(0xFF111111)
val CandyMint = Color(0xFF6BE689)
val OnCandyMint = Color(0xFF111111)
val CandyLavender = Color(0xFFD9BFFF)
val OnCandyLavender = Color(0xFF111111)
val CandyCyan = Color(0xFF9BEBF5)
val OnCandyCyan = Color(0xFF111111)
val CandyCoral = Color(0xFFFF6B6B)
val OnCandyCoral = Color(0xFF111111)

// Semantic Status
val SuccessColor = Color(0xFF128047)
val OnSuccessColor = Color(0xFFFFFFFF)
val WarningColor = Color(0xFFB45309)
val OnWarningColor = Color(0xFFFFFFFF)

// Light Theme Material 3 Palette
val LightPrimary = Color(0xFFFFE01B)
val LightOnPrimary = Color(0xFF111111)
val LightPrimaryContainer = Color(0xFFFFF1B6)
val LightOnPrimaryContainer = Color(0xFF111111)
val LightSecondary = Color(0xFFFF7DB1)
val LightOnSecondary = Color(0xFF111111)
val LightSecondaryContainer = Color(0xFFFFD9E8)
val LightOnSecondaryContainer = Color(0xFF111111)
val LightTertiary = Color(0xFF85C7F2)
val LightOnTertiary = Color(0xFF111111)
val LightError = Color(0xFFD92D20)
val LightOnError = Color(0xFFFFFFFF)
val LightErrorContainer = Color(0xFFFFDAD6)
val LightOnErrorContainer = Color(0xFF93000A)
val LightBackground = Color(0xFFFAF8F2)
val LightOnBackground = Color(0xFF111111)
val LightSurface = Color(0xFFFAF8F2)
val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
val LightSurfaceContainerLow = Color(0xFFF5F1E6)
val LightSurfaceContainer = Color(0xFFEFE9D8)
val LightSurfaceContainerHigh = Color(0xFFE6DFCB)
val LightOnSurface = Color(0xFF111111)
val LightOnSurfaceVariant = Color(0xFF4A463B)
val LightOutline = Color(0xFF111111)
val LightOutlineVariant = Color(0xFFC9C2B0)
val LightShadow = Color(0xFF111111)

// Dark Theme Material 3 Palette
val DarkPrimary = Color(0xFFFFE01B)
val DarkOnPrimary = Color(0xFF111111)
val DarkPrimaryContainer = Color(0xFF383000)
val DarkOnPrimaryContainer = Color(0xFFFFE01B)
val DarkSecondary = Color(0xFFFF7DB1)
val DarkOnSecondary = Color(0xFF111111)
val DarkSecondaryContainer = Color(0xFF4D172E)
val DarkOnSecondaryContainer = Color(0xFFFFD9E8)
val DarkTertiary = Color(0xFF85C7F2)
val DarkOnTertiary = Color(0xFF111111)
val DarkError = Color(0xFFFFB4AB)
val DarkOnError = Color(0xFF690005)
val DarkErrorContainer = Color(0xFF93000A)
val DarkOnErrorContainer = Color(0xFFFFDAD6)
val DarkBackground = Color(0xFF161511)
val DarkOnBackground = Color(0xFFFAF8F2)
val DarkSurface = Color(0xFF161511)
val DarkSurfaceContainerLowest = Color(0xFF1F1D18)
val DarkSurfaceContainerLow = Color(0xFF26241D)
val DarkSurfaceContainer = Color(0xFF2E2B23)
val DarkSurfaceContainerHigh = Color(0xFF38352B)
val DarkOnSurface = Color(0xFFFAF8F2)
val DarkOnSurfaceVariant = Color(0xFFCEC6B4)
val DarkOutline = Color(0xFFFAF8F2)
val DarkOutlineVariant = Color(0xFF4C4739)
val DarkShadow = Color(0xFF000000)

// -----------------------------------------------------------------------------
// Legacy Token Aliases (Mapped to Candy Brutalism for Seamless Screen Migration)
// -----------------------------------------------------------------------------
val BackgroundColor = LightSurface
val YellowColor = CandyYellow
val FlippYellow = CandyYellow
val SkyBlueColor = CandyBlue
val PinkColor = CandyPink
val MintColor = CandyMint
val RedColor = LightError
val AmberColor = CandyYellow
val CreamColor = LightSurfaceContainerLow
val BlackColor = InkColor
val WhiteColor = LightSurfaceContainerLowest

val DropZoneSurface = LightSurfaceContainerLow
val MutedTextColor = LightOnSurfaceVariant
val SubduedTextColor = LightOnSurfaceVariant
val CardBorderColor = InkColor
val SuccessBannerBackground = CandyMint
val ErrorBannerBackground = LightErrorContainer
val ErrorTextColor = LightError
