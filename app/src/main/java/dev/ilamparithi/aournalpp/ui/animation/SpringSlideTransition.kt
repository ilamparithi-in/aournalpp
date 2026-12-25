package dev.ilamparithi.aournalpp.ui.animation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform

/**
 * @deprecated Use [M3Transitions] instead (pure M3 easing & duration transitions).
 * Retained temporarily as a non-bouncy shim for backwards compatibility with tests/callers.
 */
@Deprecated(
    message = "Use M3Transitions.forwardBackward(), M3Transitions.lateral(), or M3Transitions.topLevel() instead."
)
object SpringSlideTransition {
    const val DEFAULT_OFFSET_FRACTION = 3
    const val SLIDE_DAMPING = AppAnimationSpecs.STANDARD_DEFAULT_SPATIAL_DAMPING
    const val SLIDE_STIFFNESS = AppAnimationSpecs.DEFAULT_SPATIAL_STIFFNESS
    const val FADE_DAMPING = AppAnimationSpecs.DEFAULT_EFFECTS_DAMPING
    const val FADE_STIFFNESS = AppAnimationSpecs.DEFAULT_EFFECTS_STIFFNESS

    fun calculateInitialOffsetX(width: Int, isForward: Boolean, offsetFraction: Int = DEFAULT_OFFSET_FRACTION): Int {
        val enterOffset = if (isForward) 1 else -1
        return (width / offsetFraction) * enterOffset
    }

    fun calculateTargetOffsetX(width: Int, isForward: Boolean, offsetFraction: Int = DEFAULT_OFFSET_FRACTION): Int {
        val exitOffset = if (isForward) -1 else 1
        return (width / offsetFraction) * exitOffset
    }

    fun <T> createSpec(
        isForward: Boolean,
        reduceAnimations: Boolean = false,
        isRapid: Boolean = false,
        offsetFraction: Int = DEFAULT_OFFSET_FRACTION
    ): AnimatedContentTransitionScope<T>.() -> ContentTransform =
        M3Transitions.forwardBackward(
            isForward = isForward,
            slideOffsetPx = if (isRapid) 60 else 90,
            reduceAnimations = reduceAnimations
        )

    fun <T> folderNavigationTransitionSpec(
        initialPath: String,
        targetPath: String,
        reduceAnimations: Boolean = false
    ): AnimatedContentTransitionScope<T>.() -> ContentTransform =
        M3Transitions.folderNavigation(
            initialPath = initialPath,
            targetPath = targetPath,
            initialIsTrash = false,
            targetIsTrash = false,
            slideOffsetPx = 90,
            reduceAnimations = reduceAnimations
        )
}
