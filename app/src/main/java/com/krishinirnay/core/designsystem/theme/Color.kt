package com.krishinirnay.core.designsystem.theme

import androidx.compose.ui.graphics.Color

// "Fresh Field" tokens — see docs/superpowers/specs/2026-10-08-ui-redesign-design.md.
// Composables read these through MaterialTheme.colorScheme / KrishiTheme.colors only.

// ---- Light ----
val Primary = Color(0xFF0E5A34)
val PrimaryDark = Color(0xFF0A4427)
val PrimaryContainer = Color(0xFFDDF1E3)
val HeroStart = Color(0xFF0E5A34)
val HeroEnd = Color(0xFF1D8448)
val Lime = Color(0xFFC6F36B)
val OnLime = Color(0xFF0E3B22)
val Secondary = Color(0xFF30774C)
val SecondaryContainer = Color(0xFFE2F2E6)
val Accent = Color(0xFF8C600D)
val AccentContainer = Color(0xFFFAEBCB)
val Info = Color(0xFF296CAB)
val InfoContainer = Color(0xFFE1EDF9)
val Background = Color(0xFFF6F8F3)
val Surface = Color(0xFFFFFFFF)
val SurfaceAlt = Color(0xFFEDF2E8)
val TextPrimary = Color(0xFF0F2A1C)
val TextSecondary = Color(0xFF4E6357)
val BorderColor = Color(0xFFDDE5D7)
/** Edge of things to touch (text fields, switches): at least 3:1 on the surface, unlike the decorative [BorderColor]. */
val ControlBorder = Color(0xFF74867A)
val RiskLow = Color(0xFF187B44)
val RiskLowContainer = Color(0xFFE1F4E8)
val RiskMedium = Color(0xFF906107)
val RiskMediumContainer = Color(0xFFFBEED5)
val RiskHigh = Color(0xFFCB1D22)
val RiskHighContainer = Color(0xFFFCE4E4)
val RiskUnknown = Color(0xFF626D65)
val RiskUnknownContainer = Color(0xFFECEFEA)

// ---- Dark ----
val DarkPrimary = Color(0xFF5FD08B)
val DarkOnPrimary = Color(0xFF062213)
val DarkPrimaryContainer = Color(0xFF14402A)
val DarkHeroStart = Color(0xFF0E5A34)
val DarkHeroEnd = Color(0xFF14703F)
val DarkSecondary = Color(0xFF7FD6A0)
val DarkSecondaryContainer = Color(0xFF173A28)
val DarkAccent = Color(0xFFF2B84B)
val DarkAccentContainer = Color(0xFF3A2C10)
val DarkInfo = Color(0xFF6AB0F3)
val DarkInfoContainer = Color(0xFF14283C)
val DarkBackground = Color(0xFF0B1410)
val DarkSurface = Color(0xFF13201A)
val DarkSurfaceAlt = Color(0xFF1A2A22)
val DarkTextPrimary = Color(0xFFE6F0E9)
val DarkTextSecondary = Color(0xFF9FB3A6)
val DarkBorderColor = Color(0xFF24362C)
val DarkControlBorder = Color(0xFF6B8376)
val DarkRiskLow = Color(0xFF4ADE80)
val DarkRiskLowContainer = Color(0xFF16351F)
val DarkRiskMedium = Color(0xFFFBBF24)
val DarkRiskMediumContainer = Color(0xFF3A2E0E)
val DarkRiskHigh = Color(0xFFFF6B6B)
val DarkRiskHighContainer = Color(0xFF3D1A1A)
val DarkRiskUnknown = Color(0xFF97A69D)
val DarkRiskUnknownContainer = Color(0xFF1F2924)

// Floating bottom bar — fixed dark ink in both modes so the lime selection always has contrast.
val NavBarInk = Color(0xFF0F2A1C)
val NavBarMuted = Color(0xFF9FB3A6)
