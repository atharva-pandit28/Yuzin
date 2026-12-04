package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Calm Companion Canvas — Base Palette Tokens
// Light Palette
val LightCanvas = Color(0xFFF8FAFC)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFF1F5F9)
val LightSurfaceElevated = Color(0xFFE2E8F0)
val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
val LightSurfaceContainerLow = Color(0xFFF1F5F9)
val LightSurfaceContainer = Color(0xFFE2E8F0)
val LightSurfaceContainerHigh = Color(0xFFDAE2EC)
val LightSurfaceContainerHighest = Color(0xFFCBD5E1)
val LightSurfaceBorder = Color(0xFFCBD5E1)
val LightDivider = Color(0xFFE2E8F0)

val LightPrimary = Color(0xFF4F46E5)          // Indigo 600
val LightPrimaryGlow = Color(0xFF6366F1)
val LightPrimaryContainer = Color(0xFFEEF2FF)
val LightOnPrimaryContainer = Color(0xFF1E1B4B)

val LightSecondary = Color(0xFF0D9488)        // Teal 600
val LightSecondaryContainer = Color(0xFFCCFBF1)
val LightOnSecondaryContainer = Color(0xFF0F3D39)

val LightTertiary = Color(0xFFD97706)         // Warm Amber
val LightTertiaryContainer = Color(0xFFFEF3C7)
val LightOnTertiaryContainer = Color(0xFF78350F)

val LightTextPrimary = Color(0xFF0F172A)
val LightTextSecondary = Color(0xFF475569)
val LightTextMuted = Color(0xFF64748B)

// Dark Palette
val DarkCanvas = Color(0xFF0B0F17)
val DarkSurface = Color(0xFF131A26)
val DarkSurfaceVariant = Color(0xFF1C2536)
val DarkSurfaceElevated = Color(0xFF243045)
val DarkSurfaceContainerLowest = Color(0xFF080B11)
val DarkSurfaceContainerLow = Color(0xFF101622)
val DarkSurfaceContainer = Color(0xFF182030)
val DarkSurfaceContainerHigh = Color(0xFF202B3E)
val DarkSurfaceContainerHighest = Color(0xFF29374E)
val DarkSurfaceBorder = Color(0xFF313F57)
val DarkDivider = Color(0xFF1F2937)

val DarkPrimary = Color(0xFF818CF8)           // Soft Indigo 400
val DarkPrimaryGlow = Color(0xFFA5B4FC)
val DarkPrimaryContainer = Color(0xFF262D59)
val DarkOnPrimaryContainer = Color(0xFFE0E7FF)

val DarkSecondary = Color(0xFF2DD4BF)         // Luminous Teal 400
val DarkSecondaryContainer = Color(0xFF113A3B)
val DarkOnSecondaryContainer = Color(0xFFCCFBF1)

val DarkTertiary = Color(0xFFFBBF24)          // Warm Amber 400
val DarkTertiaryContainer = Color(0xFF451A03)
val DarkOnTertiaryContainer = Color(0xFFFDE68A)

val DarkTextPrimary = Color(0xFFF8FAFC)
val DarkTextSecondary = Color(0xFF94A3B8)
val DarkTextMuted = Color(0xFF64748B)

// Functional Semantic State Colors
val LightSuccess = Color(0xFF047857)
val LightSuccessContainer = Color(0xFFD1FAE5)
val LightOnSuccessContainer = Color(0xFF064E3B)
val DarkSuccess = Color(0xFF34D399)
val DarkSuccessContainer = Color(0xFF064E3B)
val DarkOnSuccessContainer = Color(0xFFA7F3D0)

val LightWarning = Color(0xFFB45309)
val LightWarningContainer = Color(0xFFFEF3C7)
val LightOnWarningContainer = Color(0xFF78350F)
val DarkWarning = Color(0xFFFBBF24)
val DarkWarningContainer = Color(0xFF451A03)
val DarkOnWarningContainer = Color(0xFFFDE68A)

val LightError = Color(0xFFDC2626)
val LightErrorContainer = Color(0xFFFEE2E2)
val LightOnErrorContainer = Color(0xFF7F1D1D)
val DarkError = Color(0xFFF87171)
val DarkErrorContainer = Color(0xFF450A0A)
val DarkOnErrorContainer = Color(0xFFFECACA)

val LightInfo = Color(0xFF0284C7)
val LightInfoContainer = Color(0xFFE0F2FE)
val LightOnInfoContainer = Color(0xFF0C4A6E)
val DarkInfo = Color(0xFF38BDF8)
val DarkInfoContainer = Color(0xFF0C4A6E)
val DarkOnInfoContainer = Color(0xFFBAE6FD)

// Backwards-compatible tokens kept for existing callers not yet migrated to YuzinTheme.colors
val DarkBackground = DarkCanvas
val LightBackground = LightCanvas
val StateSuccess = LightSuccess
val StateWarning = LightWarning
val StateError = LightError

val YuzinVoid get() = DarkCanvas
val YuzinSurface get() = DarkSurface
val YuzinSurfaceVariant get() = DarkSurfaceVariant
val YuzinSurfaceElevated get() = DarkSurfaceElevated
val YuzinSurfaceBorder get() = DarkSurfaceBorder
val YuzinCyanPrimary get() = DarkPrimary
val YuzinCyanGlow get() = DarkPrimaryGlow
val YuzinVioletSecondary get() = DarkSecondary
val YuzinVioletGlow get() = DarkPrimaryGlow
val YuzinAmberAccent get() = DarkTertiary
val YuzinTextPrimary get() = DarkTextPrimary
val YuzinTextSecondary get() = DarkTextSecondary
val YuzinTextMuted get() = DarkTextMuted
val YuzinSuccess get() = DarkSuccess
val YuzinWarning get() = DarkWarning
val YuzinError get() = DarkError
val YuzinOrbCore get() = DarkPrimary
