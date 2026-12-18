package dev.ilamparithi.aournalpp.ui.animation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp

object AppAnimationSpecs {
    // -------------------------------------------------------------------------
    // Google Material 3 Expressive Motion Physics Tokens
    // -------------------------------------------------------------------------
    // Fast Spatial: Component expansions, context menus, popups, chips, action items
    const val FAST_SPATIAL_DAMPING = 0.6f
    const val FAST_SPATIAL_STIFFNESS = 800f

    // Default Spatial: Page slide transitions, broad container morphs (ADR 0017)
    const val DEFAULT_SPATIAL_DAMPING = 0.8f
    const val DEFAULT_SPATIAL_STIFFNESS = 380f

    // Fast Effects: Non-oscillating, snappy opacity / alpha fades for small components
    const val FAST_EFFECTS_DAMPING = 1.0f // Critical damping: zero alpha bounce
    const val FAST_EFFECTS_STIFFNESS = 3800f

    // Default Effects: Standard opacity / color fades
    const val DEFAULT_EFFECTS_DAMPING = 1.0f
    const val DEFAULT_EFFECTS_STIFFNESS = 1600f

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
    fun fastEffectsSpring(): FiniteAnimationSpec<Float> =
        if (LocalMotionPreferences.current.reduceAnimations) snap()
        else spring(dampingRatio = FAST_EFFECTS_DAMPING, stiffness = FAST_EFFECTS_STIFFNESS)

    @Composable
    fun springColor(
        durationMillis: Int = 150
    ): FiniteAnimationSpec<Color> =
        if (LocalMotionPreferences.current.reduceAnimations) snap()
        else tween(durationMillis = durationMillis)

    @Composable
    fun fadeSpec(): FiniteAnimationSpec<Float> =
        if (LocalMotionPreferences.current.reduceAnimations) snap()
        else tween(durationMillis = 220)

    @Composable
    fun enterFade(): EnterTransition =
        if (LocalMotionPreferences.current.reduceAnimations) EnterTransition.None
        else fadeIn(animationSpec = tween(durationMillis = 220))

    @Composable
    fun exitFade(): ExitTransition =
        if (LocalMotionPreferences.current.reduceAnimations) ExitTransition.None
        else fadeOut(animationSpec = tween(durationMillis = 220))

    @Composable
    fun <T> contentTransformSpec(
        isForward: Boolean,
        offsetFraction: Int = SpringSlideTransition.DEFAULT_OFFSET_FRACTION
    ): AnimatedContentTransitionScope<T>.() -> ContentTransform =
        SpringSlideTransition.createSpec(
            isForward = isForward,
            reduceAnimations = LocalMotionPreferences.current.reduceAnimations,
            offsetFraction = offsetFraction
        )
}
