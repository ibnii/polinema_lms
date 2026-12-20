package id.polinema.lms.core.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import id.polinema.lms.core.ui.theme.LocalReducedMotion
import id.polinema.lms.core.ui.theme.PolinemaMotion

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }
val LocalNavAnimatedVisibilityScope = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * Transformasi kontainer kartu tugas → detail tugas: kartu dan header detail berbagi batas
 * dengan kunci `task-<cmid>`. Tanpa scope (pratinjau, tes) atau animasi mati → no-op.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedTaskBounds(cmid: String): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    val visibility = LocalNavAnimatedVisibilityScope.current ?: return this
    if (LocalReducedMotion.current) return this
    return with(shared) {
        this@sharedTaskBounds.sharedBounds(
            sharedContentState = rememberSharedContentState(key = "task-$cmid"),
            animatedVisibilityScope = visibility,
            boundsTransform = { _, _ -> tween(PolinemaMotion.LONG, easing = PolinemaMotion.EaseOut) },
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
        )
    }
}
