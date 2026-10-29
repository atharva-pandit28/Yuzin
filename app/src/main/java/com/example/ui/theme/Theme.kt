package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val YuzinColorScheme = darkColorScheme(
    primary = YuzinCyanPrimary,
    onPrimary = Color(0xFF001F29),
    primaryContainer = Color(0xFF004D5A),
    onPrimaryContainer = Color(0xFF99F6FF),
    
    secondary = YuzinVioletSecondary,
    onSecondary = Color(0xFF380062),
    secondaryContainer = Color(0xFF5A1A8B),
    onSecondaryContainer = Color(0xFFE9D5FF),
    
    tertiary = YuzinAmberAccent,
    onTertiary = Color(0xFF3D2800),
    tertiaryContainer = Color(0xFF5E3F00),
    onTertiaryContainer = Color(0xFFFFDF9E),
    
    background = YuzinVoid,
    onBackground = YuzinTextPrimary,
    
    surface = YuzinSurface,
    onSurface = YuzinTextPrimary,
    
    surfaceVariant = YuzinSurfaceVariant,
    onSurfaceVariant = YuzinTextSecondary,
    
    outline = YuzinSurfaceBorder,
    outlineVariant = Color(0xFF1E2840),
    
    error = YuzinError,
    onError = Color.White
)

@Composable
fun MyApplicationTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = YuzinColorScheme,
        typography = Typography,
        content = content
    )
}
