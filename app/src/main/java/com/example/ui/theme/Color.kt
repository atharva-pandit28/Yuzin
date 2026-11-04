package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Minimal Premium Color Palette

// Dark Theme (Deep Charcoal & Luminescent Accents)
val DarkBackground = Color(0xFF0A0D14)
val DarkSurface = Color(0xFF121722)
val DarkSurfaceVariant = Color(0xFF1A2130)
val DarkSurfaceElevated = Color(0xFF242D40)
val DarkSurfaceBorder = Color(0xFF2E3A52)

val DarkPrimary = Color(0xFF00E5FF)       // Luminescent Cyan
val DarkPrimaryGlow = Color(0xFF38BDF8)
val DarkSecondary = Color(0xFF14B8A6)     // Radiant Teal
val DarkTertiary = Color(0xFFF59E0B)      // Warm Amber
val DarkTextPrimary = Color(0xFFF8FAFC)
val DarkTextSecondary = Color(0xFF94A3B8)
val DarkTextMuted = Color(0xFF64748B)

// Light Theme (Clean Neutral & Crisp Accents)
val LightBackground = Color(0xFFF8FAFC)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFF1F5F9)
val LightSurfaceElevated = Color(0xFFE2E8F0)
val LightSurfaceBorder = Color(0xFFCBD5E1)

val LightPrimary = Color(0xFF0284C7)      // Deep Azure Cyan
val LightPrimaryGlow = Color(0xFF0EA5E9)
val LightSecondary = Color(0xFF0F766E)    // Deep Teal
val LightTertiary = Color(0xFFD97706)     // Warm Amber
val LightTextPrimary = Color(0xFF0F172A)
val LightTextSecondary = Color(0xFF475569)
val LightTextMuted = Color(0xFF94A3B8)

// Shared Functional States
val StateSuccess = Color(0xFF10B981)
val StateWarning = Color(0xFFF59E0B)
val StateError = Color(0xFFEF4444)

// Backwards-compatible aliases for existing screen references
val YuzinVoid get() = DarkBackground
val YuzinSurface get() = DarkSurface
val YuzinSurfaceVariant get() = DarkSurfaceVariant
val YuzinSurfaceElevated get() = DarkSurfaceElevated
val YuzinSurfaceBorder get() = DarkSurfaceBorder
val YuzinCyanPrimary get() = DarkPrimary
val YuzinCyanGlow get() = DarkPrimaryGlow
val YuzinVioletSecondary get() = DarkSecondary
val YuzinVioletGlow get() = Color(0xFFC084FC)
val YuzinAmberAccent get() = DarkTertiary
val YuzinTextPrimary get() = DarkTextPrimary
val YuzinTextSecondary get() = DarkTextSecondary
val YuzinTextMuted get() = DarkTextMuted
val YuzinSuccess get() = StateSuccess
val YuzinWarning get() = StateWarning
val YuzinError get() = StateError
val YuzinOrbCore get() = DarkPrimary
