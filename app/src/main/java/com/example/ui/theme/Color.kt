package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// -----------------------------------------------------------------------------
// Flipp — Candy Brutalism Color Tokens (Authoritative Stitch Design System)
// Source: flipp_candy_brutalism_design_system.md
// -----------------------------------------------------------------------------

// Structural Ink & Signature Hard-Offset Shadow Colors
val InkColor = Color(0xFF111111)
val ShadowPinkColor = Color(0xFFFF4D94)
val ToolIconBadgeBg = Color(0xFF0D0D0D)
val ToolIconBadgeBorder = Color(0x1AFFFFFF)

// Candy Solids (Ungradiented, High-Contrast Fills)
val CandyYellow = Color(0xFFFFE01B)
val OnCandyYellow = InkColor
val CandyPink = Color(0xFFFF7DB1)
val OnCandyPink = InkColor
val CandyBlue = Color(0xFF85C7F2)
val OnCandyBlue = InkColor
val CandyMint = Color(0xFF6BE689)
val OnCandyMint = InkColor
val CandyLavender = Color(0xFFD9BFFF)
val OnCandyLavender = InkColor
val CandyCyan = Color(0xFF9BEBF5)
val OnCandyCyan = InkColor
val CandyCoral = Color(0xFFFF6B6B)
val OnCandyCoral = InkColor

// Light Surface Hierarchy (Warm Cream Canvas + Pure White Card Faces)
val PureWhite = Color(0xFFFFFFFF)
val CreamSurface = Color(0xFFFAF8F2)
val LightSurfaceContainerLowest = PureWhite
val LightSurfaceContainerLow = Color(0xFFF5F1E6)
val LightSurfaceContainer = Color(0xFFEFE9D8)
val LightSurfaceContainerHigh = Color(0xFFE6DFCB)
val LightOnSurface = InkColor
val LightOnSurfaceVariant = Color(0xFF4A463B)
val LightOutline = InkColor
val LightOutlineVariant = Color(0xFFC9C2B0)
val LightShadow = InkColor

// Semantic Status & Feedback Colors
val SuccessColor = Color(0xFF128047)
val OnSuccessColor = PureWhite
val SuccessSurface = Color(0xFFE8FBF1)
val WarningColor = Color(0xFFB45309)
val OnWarningColor = PureWhite
val WarningSurface = Color(0xFFFFF4D9)
val RedError = Color(0xFFD92D20)
val LightOnError = PureWhite
val LightErrorContainer = Color(0xFFFFDAD6)
val LightOnErrorContainer = Color(0xFF93000A)

// Light Theme Material 3 Containers
val LightPrimary = CandyYellow
val LightOnPrimary = InkColor
val LightPrimaryContainer = Color(0xFFFFF1B6)
val LightOnPrimaryContainer = InkColor
val LightSecondary = CandyPink
val LightOnSecondary = InkColor
val LightSecondaryContainer = Color(0xFFFFD9E8)
val LightOnSecondaryContainer = InkColor
val LightTertiary = CandyBlue
val LightOnTertiary = InkColor
val LightError = RedError
val LightBackground = CreamSurface
val LightOnBackground = InkColor
val LightSurface = CreamSurface

// Editor & Utility Accents
val EditorStageBg = LightSurfaceContainerLow
val SelectionBlue = Color(0xFF2563EB)
val BlushPink = LightSecondaryContainer
val AmberAccent = WarningColor
val HairlineDivider = LightOutlineVariant

// Neutral Text Hierarchy
val NeutralTextSecondary = LightOnSurfaceVariant
val NeutralTextSubtle = LightOnSurfaceVariant
val NeutralTextMuted = Color(0xFF5D584B)

// Dark Theme Palette Tokens (Cohesive Candy Brutalism: softened candy fills, unified cream outlines, lifted stone shadow)
val DarkCandyYellow = Color(0xFFE5C935)
val OnDarkCandyYellow = InkColor
val DarkCandyPink = Color(0xFFE6709E)
val OnDarkCandyPink = InkColor
val DarkCandyBlue = Color(0xFF72B4DE)
val OnDarkCandyBlue = InkColor
val DarkCandyMint = Color(0xFF5ECF7A)
val OnDarkCandyMint = InkColor
val DarkCandyLavender = Color(0xFFC4A7EC)
val OnDarkCandyLavender = InkColor
val DarkCandyCyan = Color(0xFF7FD1DC)
val OnDarkCandyCyan = InkColor
val DarkCandyCoral = Color(0xFFEB6B6B)
val OnDarkCandyCoral = InkColor

val DarkPrimary = DarkCandyYellow
val DarkOnPrimary = InkColor
val DarkPrimaryContainer = Color(0xFF383000)
val DarkOnPrimaryContainer = DarkCandyYellow
val DarkSecondary = DarkCandyPink
val DarkOnSecondary = InkColor
val DarkSecondaryContainer = Color(0xFF4D172E)
val DarkOnSecondaryContainer = LightSecondaryContainer
val DarkTertiary = DarkCandyBlue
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
val DarkOnSurface = Color(0xFFF6F2E6)
val DarkOnSurfaceVariant = Color(0xFFCEC6B4)
val DarkOutline = Color(0xFFE8E1CF)
val DarkOutlineVariant = Color(0xFF4C4739)
val DarkShadow = Color(0xFF5C5546)
val DarkShadowPink = Color(0xFFD64580)
val DarkShadowLavender = Color(0xFFA98CD4)

// -----------------------------------------------------------------------------
// Legacy Token Aliases (Unified onto Stitch Candy Brutalism Tokens)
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
val ErrorBannerBackground = LightErrorContainer
val ErrorTextColor = RedError
