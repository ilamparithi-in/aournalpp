package dev.ilamparithi.aournalpp.ui.animation

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Pure math helpers for Android Predictive Back visual preview transforms.
 * Extracted for Host JVM unit testing per ADR 0018.
 */
object PredictiveBackMath {
    const val MIN_SCALE = 0.94f
    const val MAX_TRANSLATION_DP = 28f
    const val MAX_CORNER_RADIUS_DP = 24f
    const val REDUCED_MIN_ALPHA = 0.72f

    /** Computes preview scale (1f -> 0.94f). Remains 1f under reduced motion. */
    fun calculateScale(progress: Float, reduceAnimations: Boolean): Float {
        if (reduceAnimations) return 1f
        val p = progress.coerceIn(0f, 1f)
        return 1f - (1f - MIN_SCALE) * p
    }

    /**
     * Computes signed horizontal translation in pixels following the swipe edge:
     * - Left edge swipe shifts slightly right (+).
     * - Right edge swipe shifts slightly left (-).
     * Remains 0f under reduced motion.
     */
    fun calculateTranslationXPx(
        progress: Float,
        swipeEdge: Int,
        maxTranslationPx: Float,
        reduceAnimations: Boolean
    ): Float {
        if (reduceAnimations) return 0f
        val p = progress.coerceIn(0f, 1f)
        val direction = if (swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
        return direction * maxTranslationPx * p
    }

    /** Computes rounded corner radius in dp (0f -> 24f). Remains 0f under reduced motion. */
    fun calculateCornerRadiusDp(progress: Float, reduceAnimations: Boolean): Float {
        if (reduceAnimations) return 0f
        return MAX_CORNER_RADIUS_DP * progress.coerceIn(0f, 1f)
    }

    /** Computes gentle alpha cue used under reduced motion (1f -> 0.72f). */
    fun calculateAlpha(progress: Float, reduceAnimations: Boolean): Float {
        if (!reduceAnimations) return 1f
        val p = progress.coerceIn(0f, 1f)
        return 1f - (1f - REDUCED_MIN_ALPHA) * p
    }
}

/**
 * Reusable Compose wrapper around [PredictiveBackHandler] applying hardware-accelerated
 * `graphicsLayer` transforms (scale, edge shift, rounded corner clip) with zero per-frame
 * recomposition. Falls back to a gentle non-spatial alpha cue under reduced motion.
 */
@Composable
fun PredictiveBackContainer(
    enabled: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val reduceMotion = LocalMotionPreferences.current.reduceAnimations
    val density = LocalDensity.current
    val maxTranslationPx = with(density) { PredictiveBackMath.MAX_TRANSLATION_DP.dp.toPx() }
    val progress = remember { Animatable(0f) }
    var swipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    val scope = rememberCoroutineScope()

    PredictiveBackHandler(enabled = enabled) { backEvents ->
        try {
            backEvents.collect { event ->
                swipeEdge = event.swipeEdge
                progress.snapTo(event.progress.coerceIn(0f, 1f))
            }
            // Gesture committed: reset preview state before/as caller pops
            progress.snapTo(0f)
            onBack()
        } catch (_: CancellationException) {
            // Gesture cancelled: smoothly spring back (or snap under reduced motion)
            scope.launch {
                if (reduceMotion) {
                    progress.snapTo(0f)
                } else {
                    progress.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = AppAnimationSpecs.STANDARD_DEFAULT_SPATIAL_DAMPING,
                            stiffness = AppAnimationSpecs.STANDARD_DEFAULT_SPATIAL_STIFFNESS
                        )
                    )
                }
            }
        }
    }

    Box(
        modifier = modifier.graphicsLayer {
            val p = progress.value
            if (p > 0f) {
                val s = PredictiveBackMath.calculateScale(p, reduceMotion)
                scaleX = s
                scaleY = s
                translationX = PredictiveBackMath.calculateTranslationXPx(
                    progress = p,
                    swipeEdge = swipeEdge,
                    maxTranslationPx = maxTranslationPx,
                    reduceAnimations = reduceMotion
                )
                alpha = PredictiveBackMath.calculateAlpha(p, reduceMotion)
                val cornerDp = PredictiveBackMath.calculateCornerRadiusDp(p, reduceMotion)
                if (cornerDp > 0f) {
                    shape = RoundedCornerShape(cornerDp.dp)
                    clip = true
                }
            }
        }
    ) {
        content()
    }
}
