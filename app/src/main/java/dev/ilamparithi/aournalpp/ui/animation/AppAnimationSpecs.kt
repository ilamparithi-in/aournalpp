package dev.ilamparithi.aournalpp.ui.animation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp

/**
 * Component-level M3 Expressive & Standard motion physics tokens (springs for interactive
 * controls, layout width/dp adjustments, and micro-interactions).
 *
 * For screen-to-screen transitions (Top Level, Forward/Backward, Lateral), use [M3Transitions]
 * which applies M3's easing & duration transition specs.
 */
object AppAnimationSpecs {
    // -------------------------------------------------------------------------
    // Google Material 3 Expressive Motion Physics Tokens (components/gestures)
    // -------------------------------------------------------------------------
    // Fast Spatial: Component expansions, context menus, popups, chips, action items
    const val FAST_SPATIAL_DAMPING = 0.6f
    const val FAST_SPATIAL_STIFFNESS = 800f

    // Default Spatial: Partial-screen component moves (sheets, menus, FABs)
    const val DEFAULT_SPATIAL_DAMPING = 0.8f
    const val DEFAULT_SPATIAL_STIFFNESS = 380f

    // Slow Spatial: Large spatial component moves
    const val SLOW_SPATIAL_DAMPING = 0.8f
    const val SLOW_SPATIAL_STIFFNESS = 200f

    // Standard Motion Scheme Spatial Tokens (minimal/no bounce)
    const val STANDARD_FAST_SPATIAL_DAMPING = 0.9f
    const val STANDARD_FAST_SPATIAL_STIFFNESS = 1400f
    const val STANDARD_DEFAULT_SPATIAL_DAMPING = 0.9f
    const val STANDARD_DEFAULT_SPATIAL_STIFFNESS = 700f
    const val STANDARD_SLOW_SPATIAL_DAMPING = 0.9f
    const val STANDARD_SLOW_SPATIAL_STIFFNESS = 300f

    // Effects Tokens (critically damped — identical across Expressive & Standard)
    const val FAST_EFFECTS_DAMPING = 1.0f
    const val FAST_EFFECTS_STIFFNESS = 3800f

    const val DEFAULT_EFFECTS_DAMPING = 1.0f
    const val DEFAULT_EFFECTS_STIFFNESS = 1600f

    const val SLOW_EFFECTS_DAMPING = 1.0f
    const val SLOW_EFFECTS_STIFFNESS = 800f

    internal fun shouldUseSnapAnimation(reduceAnimations: Boolean): Boolean = reduceAnimations

    @Composable
    fun springDp(
        dampingRatio: Float = DEFAULT_SPATIAL_DAMPING,
        stiffness: Float = DEFAULT_SPATIAL_STIFFNESS,
        label: String = "dp"
    ): FiniteAnimationSpec<Dp> =
        if (LocalMotionPreferences.current.reduceAnimations) snap()
        else spring(dampingRatio = dampingRatio, stiffness = stiffness)

    @Composable
    fun springFloat(
        dampingRatio: Float = DEFAULT_SPATIAL_DAMPING,
        stiffness: Float = DEFAULT_SPATIAL_STIFFNESS,
        label: String = "float"
    ): FiniteAnimationSpec<Float> =
        if (LocalMotionPreferences.current.reduceAnimations) snap()
        else spring(dampingRatio = dampingRatio, stiffness = stiffness)

    @Composable
    fun fastSpatialSpring(): FiniteAnimationSpec<Float> =
        if (LocalMotionPreferences.current.reduceAnimations) snap()
        else spring(dampingRatio = FAST_SPATIAL_DAMPING, stiffness = FAST_SPATIAL_STIFFNESS)

    @Composable
    fun defaultSpatialSpring(): FiniteAnimationSpec<Float> =
        if (LocalMotionPreferences.current.reduceAnimations) snap()
        else spring(dampingRatio = DEFAULT_SPATIAL_DAMPING, stiffness = DEFAULT_SPATIAL_STIFFNESS)

    @Composable
    fun fastEffectsSpring(): FiniteAnimationSpec<Float> =
        if (LocalMotionPreferences.current.reduceAnimations) snap()
        else spring(dampingRatio = FAST_EFFECTS_DAMPING, stiffness = FAST_EFFECTS_STIFFNESS)

    @Composable
    fun defaultEffectsSpring(): FiniteAnimationSpec<Float> =
        if (LocalMotionPreferences.current.reduceAnimations) snap()
        else spring(dampingRatio = DEFAULT_EFFECTS_DAMPING, stiffness = DEFAULT_EFFECTS_STIFFNESS)

    @Composable
    fun springColor(
        durationMillis: Int = M3Transitions.SHORT_3_MS
    ): FiniteAnimationSpec<Color> =
        if (LocalMotionPreferences.current.reduceAnimations) snap()
        else tween(durationMillis = durationMillis, easing = M3Transitions.StandardEasing)

    @Composable
    fun fadeSpec(): FiniteAnimationSpec<Float> =
        if (LocalMotionPreferences.current.reduceAnimations) snap()
        else tween(durationMillis = M3Transitions.SHORT_4_MS, easing = M3Transitions.StandardEasing)

    @Composable
    fun enterFade(
        durationMillis: Int = M3Transitions.MEDIUM_1_MS,
        delayMillis: Int = 0
    ): EnterTransition =
        if (LocalMotionPreferences.current.reduceAnimations) {
            fadeIn(
                animationSpec = tween(
                    durationMillis = M3Transitions.REDUCED_ENTER_MS,
                    easing = M3Transitions.StandardDecelerateEasing
                )
            )
        } else {
            fadeIn(
                animationSpec = tween(
                    durationMillis = durationMillis,
                    delayMillis = delayMillis,
                    easing = M3Transitions.StandardDecelerateEasing
                )
            )
        }

    @Composable
    fun exitFade(
        durationMillis: Int = M3Transitions.SHORT_4_MS
    ): ExitTransition =
        if (LocalMotionPreferences.current.reduceAnimations) {
            fadeOut(
                animationSpec = tween(
                    durationMillis = M3Transitions.REDUCED_EXIT_MS,
                    easing = M3Transitions.StandardAccelerateEasing
                )
            )
        } else {
            fadeOut(
                animationSpec = tween(
                    durationMillis = durationMillis,
                    easing = M3Transitions.StandardAccelerateEasing
                )
            )
        }

    @Deprecated(
        message = "Use M3Transitions.forwardBackward() or M3Transitions.topLevel() for screen transitions.",
        replaceWith = ReplaceWith(
            "M3Transitions.forwardBackward(isForward = isForward, slideOffsetPx = offsetFraction)"
        )
    )
    @Composable
    fun <T> contentTransformSpec(
        isForward: Boolean,
        offsetFraction: Int = SpringSlideTransition.DEFAULT_OFFSET_FRACTION
    ): AnimatedContentTransitionScope<T>.() -> ContentTransform =
        M3Transitions.forwardBackward(
            isForward = isForward,
            slideOffsetPx = M3Transitions.rememberSharedAxisOffsetPx(),
            reduceAnimations = LocalMotionPreferences.current.reduceAnimations
        )
}
