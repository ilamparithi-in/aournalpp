package dev.ilamparithi.aournalpp.ui.animation

import androidx.activity.BackEventCompat
import org.junit.Assert.assertEquals
import org.junit.Test

class PredictiveBackMathTest {

    @Test
    fun scale_clampsProgressAndLocksToOneUnderReducedMotion() {
        assertEquals(1f, PredictiveBackMath.calculateScale(0f, reduceAnimations = false), 0.0001f)
        assertEquals(PredictiveBackMath.MIN_SCALE, PredictiveBackMath.calculateScale(1f, reduceAnimations = false), 0.0001f)
        assertEquals(PredictiveBackMath.MIN_SCALE, PredictiveBackMath.calculateScale(1.8f, reduceAnimations = false), 0.0001f)
        assertEquals(1f, PredictiveBackMath.calculateScale(-0.5f, reduceAnimations = false), 0.0001f)

        assertEquals(1f, PredictiveBackMath.calculateScale(0.7f, reduceAnimations = true), 0.0001f)
    }

    @Test
    fun translationX_followsSwipeEdgeAndDisablesUnderReducedMotion() {
        assertEquals(
            42f,
            PredictiveBackMath.calculateTranslationXPx(
                progress = 0.5f,
                swipeEdge = BackEventCompat.EDGE_LEFT,
                maxTranslationPx = 84f,
                reduceAnimations = false
            ),
            0.0001f
        )
        assertEquals(
            -42f,
            PredictiveBackMath.calculateTranslationXPx(
                progress = 0.5f,
                swipeEdge = BackEventCompat.EDGE_RIGHT,
                maxTranslationPx = 84f,
                reduceAnimations = false
            ),
            0.0001f
        )
        assertEquals(
            0f,
            PredictiveBackMath.calculateTranslationXPx(
                progress = 1f,
                swipeEdge = BackEventCompat.EDGE_LEFT,
                maxTranslationPx = 84f,
                reduceAnimations = true
            ),
            0.0001f
        )
    }

    @Test
    fun cornerRadius_interpolatesAndDisablesUnderReducedMotion() {
        assertEquals(0f, PredictiveBackMath.calculateCornerRadiusDp(0f, reduceAnimations = false), 0.0001f)
        assertEquals(
            PredictiveBackMath.MAX_CORNER_RADIUS_DP / 2f,
            PredictiveBackMath.calculateCornerRadiusDp(0.5f, reduceAnimations = false),
            0.0001f
        )
        assertEquals(
            PredictiveBackMath.MAX_CORNER_RADIUS_DP,
            PredictiveBackMath.calculateCornerRadiusDp(1f, reduceAnimations = false),
            0.0001f
        )
        assertEquals(0f, PredictiveBackMath.calculateCornerRadiusDp(1f, reduceAnimations = true), 0.0001f)
    }

    @Test
    fun alpha_onlyDimsUnderReducedMotion() {
        assertEquals(1f, PredictiveBackMath.calculateAlpha(0.8f, reduceAnimations = false), 0.0001f)
        assertEquals(1f, PredictiveBackMath.calculateAlpha(0f, reduceAnimations = true), 0.0001f)
        assertEquals(
            PredictiveBackMath.REDUCED_MIN_ALPHA,
            PredictiveBackMath.calculateAlpha(1f, reduceAnimations = true),
            0.0001f
        )
    }
}
