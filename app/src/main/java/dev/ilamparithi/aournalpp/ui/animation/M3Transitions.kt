package dev.ilamparithi.aournalpp.ui.animation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure Material 3 screen & component transition specifications.
 *
 * Currently backed by M3's legacy Easing & Duration system per:
 * - https://m3.material.io/styles/motion/transitions/applying-transitions
 * - https://m3.material.io/styles/motion/transitions/transition-patterns
 * - https://m3.material.io/styles/motion/easing-and-duration/applying-easing-duration
 *
 * Centralizing all screen transitions behind this single abstraction ensures a clean,
 * one-file swap if/when M3 finishes migrating screen transitions to motion physics.
 */
object M3Transitions {

    // -------------------------------------------------------------------------
    // M3 Easing Sets
    // -------------------------------------------------------------------------

    /**
     * M3 Emphasized easing (begin and end on screen, default 500ms).
     * Exact Android PathInterpolator two-segment curve:
     * M 0,0 C 0.05,0 0.133333,0.06 0.166666,0.4 C 0.208333,0.82 0.25,1 1,1
     */
    val EmphasizedEasing: Easing = Easing { fraction ->
        evaluateEmphasizedEasing(fraction)
    }

    /** M3 Emphasized Decelerate (enter the screen, default 400ms). */
    val EmphasizedDecelerateEasing: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)

    /** M3 Emphasized Accelerate (exit the screen, default 200ms). */
    val EmphasizedAccelerateEasing: Easing = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)

    /** M3 Standard easing (begin and end on screen, default 300ms). */
    val StandardEasing: Easing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)

    /** M3 Standard Decelerate (enter the screen, default 250ms). */
    val StandardDecelerateEasing: Easing = CubicBezierEasing(0.0f, 0.0f, 0.0f, 1.0f)

    /** M3 Standard Accelerate (exit the screen, default 200ms). */
    val StandardAccelerateEasing: Easing = CubicBezierEasing(0.3f, 0.0f, 1.0f, 1.0f)

    // -------------------------------------------------------------------------
    // M3 Duration Tiers (ms)
    // -------------------------------------------------------------------------
    const val SHORT_1_MS = 50
    const val SHORT_2_MS = 100
    const val SHORT_3_MS = 150
    const val SHORT_4_MS = 200

    const val MEDIUM_1_MS = 250
    const val MEDIUM_2_MS = 300
    const val MEDIUM_3_MS = 350
    const val MEDIUM_4_MS = 400

    const val LONG_1_MS = 450
    const val LONG_2_MS = 500
    const val LONG_3_MS = 550
    const val LONG_4_MS = 600

    const val EXTRA_LONG_1_MS = 700
    const val EXTRA_LONG_2_MS = 800
    const val EXTRA_LONG_3_MS = 900
    const val EXTRA_LONG_4_MS = 1000

    // -------------------------------------------------------------------------
    // Pattern Timing & Distance Constants
    // -------------------------------------------------------------------------

    /** Android M3 Shared-Axis X / Forward-Backward short horizontal slide distance. */
    val FORWARD_BACKWARD_OFFSET_DP: Dp = 30.dp
    const val FORWARD_BACKWARD_OFFSET_VALUE_DP: Float = 30f

    // Clean sequential fade timings (outgoing fully exits before incoming enters)
    const val TOP_LEVEL_EXIT_MS = 90
    const val TOP_LEVEL_ENTER_DELAY_MS = 90
    const val TOP_LEVEL_ENTER_MS = 210

    const val FORWARD_BACKWARD_SLIDE_MS = MEDIUM_2_MS // 300ms
    const val FORWARD_BACKWARD_EXIT_MS = 90
    const val FORWARD_BACKWARD_ENTER_DELAY_MS = 90
    const val FORWARD_BACKWARD_ENTER_MS = 210

    const val LATERAL_SLIDE_MS = MEDIUM_2_MS // 300ms
    const val LATERAL_EXIT_MS = 90
    const val LATERAL_ENTER_DELAY_MS = 90
    const val LATERAL_ENTER_MS = 210

    const val SUBTLE_FADE_EXIT_MS = 90
    const val SUBTLE_FADE_ENTER_DELAY_MS = 90
    const val SUBTLE_FADE_ENTER_MS = 150

    const val SKELETON_CONTENT_ENTER_MS = SHORT_4_MS // 200ms

    // Reduced motion: subtle fade only, no slide/scale/bounce
    const val REDUCED_EXIT_MS = 90
    const val REDUCED_ENTER_MS = 120

    // -------------------------------------------------------------------------
    // Pure Math Helpers (Host JVM testable per ADR 0018)
    // -------------------------------------------------------------------------

    private val emphasizedSegment1 = CubicBezierEasing(
        0.05f / 0.166666f,
        0.0f / 0.4f,
        0.133333f / 0.166666f,
        0.06f / 0.4f
    )
    private val emphasizedSegment2 = CubicBezierEasing(
        (0.208333f - 0.166666f) / (1f - 0.166666f),
        (0.82f - 0.4f) / (1f - 0.4f),
        (0.25f - 0.166666f) / (1f - 0.166666f),
        (1.0f - 0.4f) / (1f - 0.4f)
    )

    internal fun evaluateEmphasizedEasing(fraction: Float): Float {
        if (fraction <= 0f) return 0f
        if (fraction >= 1f) return 1f
        val splitX = 0.166666f
        val splitY = 0.4f
        return if (fraction <= splitX) {
            emphasizedSegment1.transform(fraction / splitX) * splitY
        } else {
            splitY + emphasizedSegment2.transform((fraction - splitX) / (1f - splitX)) * (1f - splitY)
        }
    }

    /** Computes signed horizontal enter offset in pixels for forward/backward or lateral motion. */
    fun calculateEnterOffsetPx(slideOffsetPx: Int, isForward: Boolean): Int {
        val distance = abs(slideOffsetPx)
        return if (isForward) distance else -distance
    }

    /** Computes signed horizontal exit offset in pixels for forward/backward or lateral motion. */
    fun calculateExitOffsetPx(slideOffsetPx: Int, isForward: Boolean): Int {
        val distance = abs(slideOffsetPx)
        return if (isForward) -distance else distance
    }

    /** Converts [dpValue] to pixels for a given [density] without Compose runtime. */
    fun dpToPx(dpValue: Float, density: Float): Int = (dpValue * density).roundToInt()

    /**
     * Resolves whether a folder navigation transition should use [topLevel] (trash toggle)
     * or [forwardBackward] (directory depth/path change).
     */
    fun isTopLevelFolderTransition(initialIsTrash: Boolean, targetIsTrash: Boolean): Boolean =
        initialIsTrash != targetIsTrash

    /** Determines forward vs backward direction between two normalized relative/canonical paths. */
    fun isForwardFolderNavigation(initialPath: String, targetPath: String): Boolean {
        val initialDepth = if (initialPath.isEmpty()) 0 else initialPath.trim('/').split('/').size
        val targetDepth = if (targetPath.isEmpty()) 0 else targetPath.trim('/').split('/').size
        return when {
            targetDepth != initialDepth -> targetDepth > initialDepth
            targetPath.startsWith(initialPath) -> targetPath != initialPath
            initialPath.startsWith(targetPath) -> false
            else -> targetPath > initialPath
        }
    }

    @Composable
    fun rememberSharedAxisOffsetPx(dp: Dp = FORWARD_BACKWARD_OFFSET_DP): Int {
        val density = LocalDensity.current
        return with(density) { dp.roundToPx() }
    }

    // -------------------------------------------------------------------------
    // Transition Spec Builders
    // -------------------------------------------------------------------------

    /** Reduced-motion fallback: clean, short, non-spatial fade. */
    fun <T> reducedFade(): AnimatedContentTransitionScope<T>.() -> ContentTransform = {
        fadeIn(
            animationSpec = tween(
                durationMillis = REDUCED_ENTER_MS,
                easing = StandardDecelerateEasing
            )
        ) togetherWith fadeOut(
            animationSpec = tween(
                durationMillis = REDUCED_EXIT_MS,
                easing = StandardAccelerateEasing
            )
        )
    }

    /**
     * **Top level** pattern (NavigationBar / NavigationRail / Drawer / unrelated sidebar categories / Trash toggle).
     * Clean sequential fade: outgoing fades out completely before incoming fades in. Zero slide, zero scale.
     */
    fun <T> topLevel(
        reduceAnimations: Boolean = false
    ): AnimatedContentTransitionScope<T>.() -> ContentTransform {
        if (reduceAnimations) return reducedFade()
        return {
            fadeIn(
                animationSpec = tween(
                    durationMillis = TOP_LEVEL_ENTER_MS,
                    delayMillis = TOP_LEVEL_ENTER_DELAY_MS,
                    easing = StandardDecelerateEasing
                )
            ) togetherWith fadeOut(
                animationSpec = tween(
                    durationMillis = TOP_LEVEL_EXIT_MS,
                    easing = StandardAccelerateEasing
                )
            )
        }
    }

    /**
     * **Forward and backward** pattern (Android default Shared-Axis X style).
     * Short `30dp` horizontal slide with Standard easing & duration (zero spring bounce)
     * paired with a clean sequential fade so semi-transparent layers never overlap muddily.
     */
    fun <T> forwardBackward(
        isForward: Boolean,
        slideOffsetPx: Int,
        reduceAnimations: Boolean = false
    ): AnimatedContentTransitionScope<T>.() -> ContentTransform {
        if (reduceAnimations) return reducedFade()
        val enterOffset = calculateEnterOffsetPx(slideOffsetPx, isForward)
        val exitOffset = calculateExitOffsetPx(slideOffsetPx, isForward)
        return {
            (slideInHorizontally(
                animationSpec = tween(
                    durationMillis = FORWARD_BACKWARD_SLIDE_MS,
                    easing = StandardEasing
                ),
                initialOffsetX = { enterOffset }
            ) + fadeIn(
                animationSpec = tween(
                    durationMillis = FORWARD_BACKWARD_ENTER_MS,
                    delayMillis = FORWARD_BACKWARD_ENTER_DELAY_MS,
                    easing = StandardDecelerateEasing
                )
            )) togetherWith (slideOutHorizontally(
                animationSpec = tween(
                    durationMillis = FORWARD_BACKWARD_SLIDE_MS,
                    easing = StandardEasing
                ),
                targetOffsetX = { exitOffset }
            ) + fadeOut(
                animationSpec = tween(
                    durationMillis = FORWARD_BACKWARD_EXIT_MS,
                    easing = StandardAccelerateEasing
                )
            ))
        }
    }

    /**
     * **Lateral** pattern for peer/sibling content (e.g., canvas window switching + toolbar titles).
     * Uses pure M3 easing & duration (zero spring bounce) with clean sequential fade.
     */
    fun <T> lateral(
        isForward: Boolean,
        slideOffsetPx: Int,
        reduceAnimations: Boolean = false
    ): AnimatedContentTransitionScope<T>.() -> ContentTransform {
        if (reduceAnimations) return reducedFade()
        val enterOffset = calculateEnterOffsetPx(slideOffsetPx, isForward)
        val exitOffset = calculateExitOffsetPx(slideOffsetPx, isForward)
        return {
            (slideInHorizontally(
                animationSpec = tween(
                    durationMillis = LATERAL_SLIDE_MS,
                    easing = StandardEasing
                ),
                initialOffsetX = { enterOffset }
            ) + fadeIn(
                animationSpec = tween(
                    durationMillis = LATERAL_ENTER_MS,
                    delayMillis = LATERAL_ENTER_DELAY_MS,
                    easing = StandardDecelerateEasing
                )
            )) togetherWith (slideOutHorizontally(
                animationSpec = tween(
                    durationMillis = LATERAL_SLIDE_MS,
                    easing = StandardEasing
                ),
                targetOffsetX = { exitOffset }
            ) + fadeOut(
                animationSpec = tween(
                    durationMillis = LATERAL_EXIT_MS,
                    easing = StandardAccelerateEasing
                )
            ))
        }
    }

    /**
     * Convenience full-width lateral slide for wallpaper-backed X11 window card transitions
     * (Option A: pure M3 easing & duration, zero spring bounce).
     */
    fun <T> lateralFullWidth(
        isForward: Boolean,
        reduceAnimations: Boolean = false
    ): AnimatedContentTransitionScope<T>.() -> ContentTransform {
        if (reduceAnimations) return reducedFade()
        return {
            val dir = if (isForward) 1 else -1
            (slideInHorizontally(
                animationSpec = tween(
                    durationMillis = LATERAL_SLIDE_MS,
                    easing = StandardEasing
                ),
                initialOffsetX = { width -> width * dir }
            ) + fadeIn(
                animationSpec = tween(
                    durationMillis = LATERAL_ENTER_MS,
                    delayMillis = LATERAL_ENTER_DELAY_MS,
                    easing = StandardDecelerateEasing
                )
            )) togetherWith (slideOutHorizontally(
                animationSpec = tween(
                    durationMillis = LATERAL_SLIDE_MS,
                    easing = StandardEasing
                ),
                targetOffsetX = { width -> -width * dir }
            ) + fadeOut(
                animationSpec = tween(
                    durationMillis = LATERAL_EXIT_MS,
                    easing = StandardAccelerateEasing
                )
            ))
        }
    }

    /**
     * Folder navigation transition: uses [topLevel] when switching Trash mode,
     * otherwise [forwardBackward] (`30dp` shared-axis X slide + clean sequential fade).
     */
    fun <T> folderNavigation(
        initialPath: String,
        targetPath: String,
        initialIsTrash: Boolean = false,
        targetIsTrash: Boolean = false,
        slideOffsetPx: Int,
        reduceAnimations: Boolean = false
    ): AnimatedContentTransitionScope<T>.() -> ContentTransform {
        if (isTopLevelFolderTransition(initialIsTrash, targetIsTrash)) {
            return topLevel(reduceAnimations)
        }
        val isForward = isForwardFolderNavigation(initialPath, targetPath)
        return forwardBackward(
            isForward = isForward,
            slideOffsetPx = slideOffsetPx,
            reduceAnimations = reduceAnimations
        )
    }

    /** Clean, fast sequential fade for small inline swaps (icons, sync badges, toolbar labels). */
    fun <T> subtleFade(
        reduceAnimations: Boolean = false
    ): AnimatedContentTransitionScope<T>.() -> ContentTransform {
        if (reduceAnimations) return reducedFade()
        return {
            fadeIn(
                animationSpec = tween(
                    durationMillis = SUBTLE_FADE_ENTER_MS,
                    delayMillis = SUBTLE_FADE_ENTER_DELAY_MS,
                    easing = StandardDecelerateEasing
                )
            ) togetherWith fadeOut(
                animationSpec = tween(
                    durationMillis = SUBTLE_FADE_EXIT_MS,
                    easing = StandardAccelerateEasing
                )
            )
        }
    }

    /** In-bounds enter/exit axis enum — avoids scale/z-axis on Android per M3 tonal elevation guidance. */
    enum class Axis { HORIZONTAL, VERTICAL }

    fun inBoundsEnter(axis: Axis, reduceAnimations: Boolean = false): EnterTransition {
        if (reduceAnimations) return EnterTransition.None
        val expand = when (axis) {
            Axis.HORIZONTAL -> expandHorizontally(
                animationSpec = tween(durationMillis = MEDIUM_1_MS, easing = StandardDecelerateEasing)
            )
            Axis.VERTICAL -> expandVertically(
                animationSpec = tween(durationMillis = MEDIUM_1_MS, easing = StandardDecelerateEasing)
            )
        }
        return expand + fadeIn(
            animationSpec = tween(
                durationMillis = SHORT_4_MS,
                delayMillis = SHORT_1_MS,
                easing = StandardDecelerateEasing
            )
        )
    }

    fun inBoundsExit(axis: Axis, reduceAnimations: Boolean = false): ExitTransition {
        if (reduceAnimations) return ExitTransition.None
        val shrink = when (axis) {
            Axis.HORIZONTAL -> shrinkHorizontally(
                animationSpec = tween(durationMillis = SHORT_4_MS, easing = StandardAccelerateEasing)
            )
            Axis.VERTICAL -> shrinkVertically(
                animationSpec = tween(durationMillis = SHORT_4_MS, easing = StandardAccelerateEasing)
            )
        }
        return fadeOut(
            animationSpec = tween(durationMillis = TOP_LEVEL_EXIT_MS, easing = StandardAccelerateEasing)
        ) + shrink
    }
}
