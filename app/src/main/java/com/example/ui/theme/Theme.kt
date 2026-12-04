package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class YuzinThemeMode {
    SYSTEM,
    DARK,
    LIGHT;

    companion object {
        fun fromStored(raw: String?): YuzinThemeMode {
            val normalized = raw?.trim()?.uppercase().orEmpty()
            return entries.firstOrNull { it.name == normalized } ?: SYSTEM
        }
    }
}

@Immutable
data class YuzinSemanticColors(
    val canvas: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val surfaceElevated: Color,
    val surfaceContainerLowest: Color,
    val surfaceContainerLow: Color,
    val surfaceContainer: Color,
    val border: Color,
    val divider: Color,
    val primary: Color,
    val primaryGlow: Color,
    val onPrimary: Color,
    val secondary: Color,
    val tertiary: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val error: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val info: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    val voiceListening: Color,
    val voiceListeningContainer: Color,
    val voiceProcessing: Color,
    val voiceProcessingContainer: Color,
    val voiceSpeaking: Color,
    val voiceSpeakingContainer: Color,
    val disabledContainer: Color,
    val disabledContent: Color,
    val selectedContainer: Color,
    val selectedContent: Color,
    val orbCore: Color,
    val orbSecondary: Color,
    val orbGlow: Color,
    val isDark: Boolean
)

val LightSemanticColors = YuzinSemanticColors(
    canvas = LightCanvas,
    surface = LightSurface,
    surfaceVariant = LightSurfaceVariant,
    surfaceElevated = LightSurfaceElevated,
    surfaceContainerLowest = LightSurfaceContainerLowest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    border = LightSurfaceBorder,
    divider = LightDivider,
    primary = LightPrimary,
    primaryGlow = LightPrimaryGlow,
    onPrimary = Color.White,
    secondary = LightSecondary,
    tertiary = LightTertiary,
    textPrimary = LightTextPrimary,
    textSecondary = LightTextSecondary,
    textMuted = LightTextMuted,
    success = LightSuccess,
    successContainer = LightSuccessContainer,
    onSuccessContainer = LightOnSuccessContainer,
    warning = LightWarning,
    warningContainer = LightWarningContainer,
    onWarningContainer = LightOnWarningContainer,
    error = LightError,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer,
    info = LightInfo,
    infoContainer = LightInfoContainer,
    onInfoContainer = LightOnInfoContainer,
    voiceListening = LightSecondary,
    voiceListeningContainer = LightSecondaryContainer,
    voiceProcessing = LightTertiary,
    voiceProcessingContainer = LightTertiaryContainer,
    voiceSpeaking = LightPrimary,
    voiceSpeakingContainer = LightPrimaryContainer,
    disabledContainer = LightSurfaceContainerLow,
    disabledContent = LightTextMuted,
    selectedContainer = LightPrimaryContainer,
    selectedContent = LightOnPrimaryContainer,
    orbCore = LightPrimary,
    orbSecondary = LightSecondary,
    orbGlow = LightPrimaryGlow,
    isDark = false
)

val DarkSemanticColors = YuzinSemanticColors(
    canvas = DarkCanvas,
    surface = DarkSurface,
    surfaceVariant = DarkSurfaceVariant,
    surfaceElevated = DarkSurfaceElevated,
    surfaceContainerLowest = DarkSurfaceContainerLowest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    border = DarkSurfaceBorder,
    divider = DarkDivider,
    primary = DarkPrimary,
    primaryGlow = DarkPrimaryGlow,
    onPrimary = Color(0xFF13163B),
    secondary = DarkSecondary,
    tertiary = DarkTertiary,
    textPrimary = DarkTextPrimary,
    textSecondary = DarkTextSecondary,
    textMuted = DarkTextMuted,
    success = DarkSuccess,
    successContainer = DarkSuccessContainer,
    onSuccessContainer = DarkOnSuccessContainer,
    warning = DarkWarning,
    warningContainer = DarkWarningContainer,
    onWarningContainer = DarkOnWarningContainer,
    error = DarkError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer,
    info = DarkInfo,
    infoContainer = DarkInfoContainer,
    onInfoContainer = DarkOnInfoContainer,
    voiceListening = DarkSecondary,
    voiceListeningContainer = DarkSecondaryContainer,
    voiceProcessing = DarkTertiary,
    voiceProcessingContainer = DarkTertiaryContainer,
    voiceSpeaking = DarkPrimary,
    voiceSpeakingContainer = DarkPrimaryContainer,
    disabledContainer = DarkSurfaceContainerLow,
    disabledContent = DarkTextMuted,
    selectedContainer = DarkPrimaryContainer,
    selectedContent = DarkOnPrimaryContainer,
    orbCore = DarkPrimary,
    orbSecondary = DarkSecondary,
    orbGlow = DarkPrimaryGlow,
    isDark = true
)

val LocalYuzinSemanticColors = staticCompositionLocalOf { LightSemanticColors }

// Compatibility wrapper preserving existing LocalYuzinColors consumers incrementally
@Immutable
data class YuzinExtendedColors(
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val surfaceElevated: Color,
    val outline: Color,
    val primary: Color,
    val primaryGlow: Color,
    val secondary: Color,
    val tertiary: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val isDark: Boolean
)

val DarkExtendedColors = YuzinExtendedColors(
    background = DarkCanvas,
    surface = DarkSurface,
    surfaceVariant = DarkSurfaceVariant,
    surfaceElevated = DarkSurfaceElevated,
    outline = DarkSurfaceBorder,
    primary = DarkPrimary,
    primaryGlow = DarkPrimaryGlow,
    secondary = DarkSecondary,
    tertiary = DarkTertiary,
    textPrimary = DarkTextPrimary,
    textSecondary = DarkTextSecondary,
    textMuted = DarkTextMuted,
    isDark = true
)

val LightExtendedColors = YuzinExtendedColors(
    background = LightCanvas,
    surface = LightSurface,
    surfaceVariant = LightSurfaceVariant,
    surfaceElevated = LightSurfaceElevated,
    outline = LightSurfaceBorder,
    primary = LightPrimary,
    primaryGlow = LightPrimaryGlow,
    secondary = LightSecondary,
    tertiary = LightTertiary,
    textPrimary = LightTextPrimary,
    textSecondary = LightTextSecondary,
    textMuted = LightTextMuted,
    isDark = false
)

val LocalYuzinColors = staticCompositionLocalOf { DarkExtendedColors }

private val DarkM3ColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = Color(0xFF13163B),
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = Color(0xFF042F2E),
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = Color(0xFF422006),
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnTertiaryContainer,
    background = DarkCanvas,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainerLowest = DarkSurfaceContainerLowest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceContainerHighest,
    outline = DarkSurfaceBorder,
    outlineVariant = DarkDivider,
    error = DarkError,
    onError = Color(0xFF450A0A),
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer
)

private val LightM3ColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = Color.White,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = Color.White,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = Color.White,
    tertiaryContainer = LightTertiaryContainer,
    onTertiaryContainer = LightOnTertiaryContainer,
    background = LightCanvas,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainerLowest = LightSurfaceContainerLowest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = LightSurfaceContainerHighest,
    outline = LightSurfaceBorder,
    outlineVariant = LightDivider,
    error = LightError,
    onError = Color.White,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer
)

object YuzinTheme {
    val colors: YuzinSemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalYuzinSemanticColors.current

    val typography: YuzinExtendedTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalYuzinTypography.current

    val spacing: YuzinSpacingTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalYuzinSpacing.current

    val motion: YuzinMotionConfig
        @Composable
        @ReadOnlyComposable
        get() = LocalYuzinMotion.current
}

fun resolveIsDarkTheme(themeMode: String?, systemInDark: Boolean): Boolean =
    when (YuzinThemeMode.fromStored(themeMode)) {
        YuzinThemeMode.DARK -> true
        YuzinThemeMode.LIGHT -> false
        YuzinThemeMode.SYSTEM -> systemInDark
    }

@Composable
fun MyApplicationTheme(
    themeMode: String = YuzinThemeMode.SYSTEM.name,
    reducedMotionOverride: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val systemInDark = isSystemInDarkTheme()
    val isDark = resolveIsDarkTheme(themeMode = themeMode, systemInDark = systemInDark)
    val systemReducedMotion = rememberReducedMotionEnabled()
    val reducedMotion = reducedMotionOverride ?: systemReducedMotion

    val colorScheme = if (isDark) DarkM3ColorScheme else LightM3ColorScheme
    val semanticColors = if (isDark) DarkSemanticColors else LightSemanticColors
    val extendedColors = if (isDark) DarkExtendedColors else LightExtendedColors
    val motionConfig = remember(reducedMotion) {
        YuzinMotionConfig(reducedMotion = reducedMotion)
    }

    CompositionLocalProvider(
        LocalYuzinSemanticColors provides semanticColors,
        LocalYuzinColors provides extendedColors,
        LocalYuzinTypography provides DefaultYuzinExtendedTypography,
        LocalYuzinSpacing provides YuzinSpacing,
        LocalYuzinMotion provides motionConfig
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = YuzinShapes,
            content = content
        )
    }
}
