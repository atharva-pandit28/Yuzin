package com.example.ui.theme

import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

object YuzinMotion {
    const val MICRO_DURATION_MS = 150
    const val STANDARD_DURATION_MS = 220
    const val NAVIGATION_DURATION_MS = 260

    fun <T> microSpring(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap()
        else spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium)

    fun <T> standardTween(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap()
        else tween(durationMillis = STANDARD_DURATION_MS, easing = FastOutSlowInEasing)

    fun <T> navigationTween(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap()
        else tween(durationMillis = NAVIGATION_DURATION_MS, easing = FastOutSlowInEasing)

    fun bannerEnter(reducedMotion: Boolean = false): EnterTransition =
        if (reducedMotion) fadeIn(snap())
        else fadeIn(tween(STANDARD_DURATION_MS, easing = FastOutSlowInEasing)) +
            expandVertically(tween(STANDARD_DURATION_MS, easing = FastOutSlowInEasing))

    fun bannerExit(reducedMotion: Boolean = false): ExitTransition =
        if (reducedMotion) fadeOut(snap())
        else fadeOut(tween(MICRO_DURATION_MS, easing = FastOutSlowInEasing)) +
            shrinkVertically(tween(MICRO_DURATION_MS, easing = FastOutSlowInEasing))
}

@Immutable
data class YuzinMotionConfig(
    val reducedMotion: Boolean = false,
    val microDurationMs: Int = YuzinMotion.MICRO_DURATION_MS,
    val standardDurationMs: Int = YuzinMotion.STANDARD_DURATION_MS,
    val navigationDurationMs: Int = YuzinMotion.NAVIGATION_DURATION_MS
)

val LocalYuzinMotion = staticCompositionLocalOf { YuzinMotionConfig() }

@Composable
fun rememberReducedMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        try {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
            scale == 0f
        } catch (_: Throwable) {
            false
        }
    }
}
