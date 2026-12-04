package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class YuzinWindowSize {
    COMPACT,
    MEDIUM,
    EXPANDED
}

@Immutable
data class YuzinSpacingTokens(
    val xxs: Dp = 4.dp,
    val xs: Dp = 8.dp,
    val sm: Dp = 12.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 24.dp,
    val xl: Dp = 32.dp,
    val xxl: Dp = 48.dp,
    val screenHorizontalCompact: Dp = 16.dp,
    val screenHorizontalExpanded: Dp = 24.dp,
    val componentSpacing: Dp = 12.dp,
    val sectionSpacing: Dp = 24.dp,
    val cardPadding: Dp = 16.dp,
    val compactCardPadding: Dp = 12.dp,
    val buttonHeight: Dp = 48.dp,
    val compactButtonHeight: Dp = 40.dp,
    val inputMinHeight: Dp = 48.dp,
    val minTouchTarget: Dp = 48.dp,
    val topBarHeight: Dp = 56.dp,
    val navBarHeight: Dp = 80.dp,
    val navRailWidth: Dp = 72.dp,
    val dialogPadding: Dp = 24.dp,
    val dialogSpacing: Dp = 16.dp,
    val dialogContentMaxHeight: Dp = 420.dp,
    val mediumReadingMaxWidth: Dp = 640.dp,
    val expandedReadingMaxWidth: Dp = 720.dp
) {
    fun screenHorizontalPadding(windowSize: YuzinWindowSize): Dp = when (windowSize) {
        YuzinWindowSize.COMPACT -> screenHorizontalCompact
        YuzinWindowSize.MEDIUM, YuzinWindowSize.EXPANDED -> screenHorizontalExpanded
    }

    fun readingMaxWidth(windowSize: YuzinWindowSize): Dp = when (windowSize) {
        YuzinWindowSize.COMPACT -> Dp.Unspecified
        YuzinWindowSize.MEDIUM -> mediumReadingMaxWidth
        YuzinWindowSize.EXPANDED -> expandedReadingMaxWidth
    }
}

val YuzinSpacing = YuzinSpacingTokens()

val LocalYuzinSpacing = staticCompositionLocalOf { YuzinSpacing }

fun resolveYuzinWindowSize(maxWidth: Dp): YuzinWindowSize = when {
    maxWidth < 600.dp -> YuzinWindowSize.COMPACT
    maxWidth < 840.dp -> YuzinWindowSize.MEDIUM
    else -> YuzinWindowSize.EXPANDED
}
