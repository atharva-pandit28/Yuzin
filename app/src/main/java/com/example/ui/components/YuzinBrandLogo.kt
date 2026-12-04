package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.YuzinTheme

/**
 * Displays the approved official Yuzin waveform mark, automatically choosing the
 * original dark-ink variant for light backgrounds or the high-contrast light-ink
 * derivative for dark backgrounds, while preserving exact aspect ratio (no distortion).
 */
@Composable
fun YuzinBrandLogo(
    modifier: Modifier = Modifier,
    height: Dp = 32.dp,
    contentDescription: String? = "Yuzin logo",
    forceDarkSurface: Boolean? = null
) {
    val useDarkVariant = forceDarkSurface ?: YuzinTheme.colors.isDark
    val drawableId = if (useDarkVariant) {
        R.drawable.yuzin_logo_dark
    } else {
        R.drawable.yuzin_logo_light
    }

    Image(
        painter = painterResource(id = drawableId),
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        modifier = modifier
            .height(height)
            .aspectRatio(1.43f)
    )
}
