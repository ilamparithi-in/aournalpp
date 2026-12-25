package dev.ilamparithi.aournalpp.ui.animation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReduceMotionProviderTest {

    @Test
    fun combineReduceMotion_respectsInAppAndBothSystemAccessibilityScales() {
        assertFalse(
            combineReduceMotion(
                inAppReducePref = false,
                systemAnimatorDurationScale = 1f,
                systemTransitionAnimationScale = 1f
            )
        )
        assertFalse(
            combineReduceMotion(
                inAppReducePref = false,
                systemAnimatorDurationScale = 0.5f,
                systemTransitionAnimationScale = 0.5f
            )
        )
        assertTrue(
            combineReduceMotion(
                inAppReducePref = true,
                systemAnimatorDurationScale = 1f,
                systemTransitionAnimationScale = 1f
            )
        )
        assertTrue(
            combineReduceMotion(
                inAppReducePref = false,
                systemAnimatorDurationScale = 0f,
                systemTransitionAnimationScale = 1f
            )
        )
        assertTrue(
            combineReduceMotion(
                inAppReducePref = false,
                systemAnimatorDurationScale = 1f,
                systemTransitionAnimationScale = 0f
            )
        )
        assertTrue(
            combineReduceMotion(
                inAppReducePref = true,
                systemAnimatorDurationScale = 0f,
                systemTransitionAnimationScale = 0f
            )
        )
    }
}
