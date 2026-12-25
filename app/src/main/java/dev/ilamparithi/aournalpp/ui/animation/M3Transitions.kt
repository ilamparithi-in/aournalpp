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

    // -------------------------------------------------------------------------
    // M3 Vertical-Expand In-Bounds Specs (Menus, Snackbars/Toasts, Dialogs)
    // Measured frame-by-frame from m3.material.io 60 fps reference videos:
    // - Menus:    GM3-Transitions-TransitionPatterns-7-2-v01.mp4
    // - Snackbar: GM3-Transitions-TransitionPatterns-7-3-v01.mp4
    // - Dialogs:  GM3-Transitions-TransitionPatterns-7-1-v01.mp4 (Android)
    // -------------------------------------------------------------------------

    /** Anchored edge a vertically expanding surface grows away from. */
    enum class AnchorEdge { TOP, BOTTOM }

    /** Pure timing/easing/fade/glide specification for [M3VerticalExpandContainer]. */
    data class VerticalExpandSpec(
        val enterDurationMs: Int,
        val enterEasing: Easing,
        val exitDurationMs: Int,
        val exitEasing: Easing,
        val cardEnterFadeEndMs: Int,
        val cardExitFadeStartMs: Int,
        val contentEnterFadeStartMs: Int,
        val contentEnterFadeEndMs: Int,
        val contentEnterGlideDp: Float,
        val contentExitFadeStartMs: Int,
        val contentExitFadeEndMs: Int,
        val contentExitGlideDp: Float,
        val useLeadingEdgeFade: Boolean = false
    ) {
        fun durationMs(isEntering: Boolean, reduceAnimations: Boolean): Int =
            if (reduceAnimations) {
                if (isEntering) REDUCED_ENTER_MS else REDUCED_EXIT_MS
            } else {
                if (isEntering) enterDurationMs else exitDurationMs
            }
    }

    /** Evaluated frame state returned by [evaluateVerticalExpandFrame]. */
    data class VerticalExpandFrame(
        val heightFraction: Float,
        val cardAlpha: Float,
        val contentAlpha: Float,
        val contentOffsetDp: Float
    )

    val MenuVerticalExpand = VerticalExpandSpec(
        enterDurationMs = 400,
        enterEasing = StandardDecelerateEasing,
        exitDurationMs = 200,
        exitEasing = EmphasizedAccelerateEasing,
        cardEnterFadeEndMs = 45,
        cardExitFadeStartMs = 145,
        contentEnterFadeStartMs = 0,
        contentEnterFadeEndMs = 220,
        contentEnterGlideDp = 12f,
        contentExitFadeStartMs = 20,
        contentExitFadeEndMs = 140,
        contentExitGlideDp = 12f,
        useLeadingEdgeFade = true
    )

    val SnackbarVerticalExpand = VerticalExpandSpec(
        enterDurationMs = 400,
        enterEasing = EmphasizedDecelerateEasing,
        exitDurationMs = 150,
        exitEasing = EmphasizedAccelerateEasing,
        cardEnterFadeEndMs = 16,
        cardExitFadeStartMs = 100,
        contentEnterFadeStartMs = 55,
        contentEnterFadeEndMs = 180,
        contentEnterGlideDp = 9f,
        contentExitFadeStartMs = 15,
        contentExitFadeEndMs = 100,
        contentExitGlideDp = 8f,
        useLeadingEdgeFade = false
    )

    val DialogVerticalExpand = VerticalExpandSpec(
        enterDurationMs = 300,
        enterEasing = StandardDecelerateEasing,
        exitDurationMs = 220,
        exitEasing = EmphasizedEasing,
        cardEnterFadeEndMs = 60,
        cardExitFadeStartMs = 130,
        contentEnterFadeStartMs = 60,
        contentEnterFadeEndMs = 240,
        contentEnterGlideDp = 10f,
        contentExitFadeStartMs = 0,
        contentExitFadeEndMs = 110,
        contentExitGlideDp = 8f,
        useLeadingEdgeFade = false
    )

    private fun linearWindow(elapsedMs: Float, startMs: Int, endMs: Int): Float {
        if (endMs <= startMs) return if (elapsedMs >= endMs) 1f else 0f
        return ((elapsedMs - startMs) / (endMs - startMs).toFloat()).coerceIn(0f, 1f)
    }

    /**
     * Evaluates all decoupled visual properties for a single frame of a vertical-expand transition.
     * Under [reduceAnimations], returns full height and zero spatial glide with a short clean fade.
     */
    fun evaluateVerticalExpandFrame(
        spec: VerticalExpandSpec,
        isEntering: Boolean,
        elapsedMs: Float,
        anchorEdge: AnchorEdge,
        reduceAnimations: Boolean = false
    ): VerticalExpandFrame {
        val totalMs = spec.durationMs(isEntering, reduceAnimations)
        val t = elapsedMs.coerceIn(0f, totalMs.toFloat())
        if (reduceAnimations) {
            val u = if (totalMs > 0) (t / totalMs).coerceIn(0f, 1f) else 1f
            val alpha = if (isEntering) {
                StandardDecelerateEasing.transform(u)
            } else {
                1f - StandardAccelerateEasing.transform(u)
            }
            return VerticalExpandFrame(
                heightFraction = 1f,
                cardAlpha = alpha,
                contentAlpha = alpha,
                contentOffsetDp = 0f
            )
        }

        // Content starts shifted toward anchor edge and glides away from it on enter (reverse on exit).
        val sign = if (anchorEdge == AnchorEdge.TOP) -1f else 1f
        val u = if (totalMs > 0) (t / totalMs).coerceIn(0f, 1f) else 1f
        return if (isEntering) {
            val eased = spec.enterEasing.transform(u)
            VerticalExpandFrame(
                heightFraction = eased,
                cardAlpha = linearWindow(t, 0, spec.cardEnterFadeEndMs),
                contentAlpha = linearWindow(t, spec.contentEnterFadeStartMs, spec.contentEnterFadeEndMs),
                contentOffsetDp = sign * spec.contentEnterGlideDp * (1f - eased)
            )
        } else {
            val eased = spec.exitEasing.transform(u)
            VerticalExpandFrame(
                heightFraction = (1f - eased).coerceIn(0f, 1f),
                cardAlpha = 1f - linearWindow(t, spec.cardExitFadeStartMs, spec.exitDurationMs),
                contentAlpha = 1f - linearWindow(t, spec.contentExitFadeStartMs, spec.contentExitFadeEndMs),
                contentOffsetDp = sign * spec.contentExitGlideDp * eased
            )
        }
    }

    /**
     * Resolves whether a popup menu should expand downward ([AnchorEdge.TOP]) or upward
     * ([AnchorEdge.BOTTOM]) based on its vertical placement relative to its anchor.
     */
    fun resolveMenuAnchorEdge(
        anchorTop: Int,
        anchorBottom: Int,
        menuTop: Int,
        menuBottom: Int
    ): AnchorEdge = if (menuBottom <= anchorTop || (menuTop < anchorTop && menuBottom <= anchorBottom)) {
        AnchorEdge.BOTTOM
    } else {
        AnchorEdge.TOP
    }

    // -------------------------------------------------------------------------
    // Pull-to-Refresh (in-place scaling LoadingIndicator + content pull-down)
    // Measured from m0fcq8u9-Loading-Indicator-Overview-B.mp4
    // -------------------------------------------------------------------------

    data class PullToRefreshFrame(
        val contentOffsetDp: Float,
        val indicatorScale: Float,
        val indicatorAlpha: Float
    )

    const val PULL_TO_REFRESH_MAX_SHIFT_DP = 76f

    /**
     * Pure frame calculator for M3 pull-to-refresh: pulls content downward like a springy
     * edge limiter while growing the centered loading indicator in place (`0f -> 1f`).
     * Under [reduceAnimations], content stays stationary and the indicator simply toggles opacity.
     */
    fun evaluatePullToRefreshFrame(
        distanceFraction: Float,
        isRefreshing: Boolean,
        maxContentShiftDp: Float = PULL_TO_REFRESH_MAX_SHIFT_DP,
        reduceAnimations: Boolean = false
    ): PullToRefreshFrame {
        val raw = if (isRefreshing) maxOf(distanceFraction, 1f) else distanceFraction.coerceAtLeast(0f)
        if (reduceAnimations) {
            val visible = isRefreshing || raw > 0.1f
            return PullToRefreshFrame(
                contentOffsetDp = 0f,
                indicatorScale = 1f,
                indicatorAlpha = if (visible) 1f else 0f
            )
        }
        // Gentle asymptotic overshoot past 1.0 (feels like springy scroll-to-bottom limiter).
        val contentFraction = if (raw <= 1f) {
            raw
        } else {
            1f + (1f - 1f / (1f + (raw - 1f) * 0.45f)) * 0.38f
        }
        val clamped = raw.coerceIn(0f, 1f)
        val scale = StandardDecelerateEasing.transform(clamped)
        val alpha = (raw / 0.25f).coerceIn(0f, 1f)
        return PullToRefreshFrame(
            contentOffsetDp = maxContentShiftDp * contentFraction,
            indicatorScale = scale,
            indicatorAlpha = alpha
        )
    }

    // -------------------------------------------------------------------------
    // Persistent Container-Transform FAB Menu
    // Re-measured frame-by-frame from GM3-Transitions-TransitionPatterns-3-5-v01.mp4:
    // - Both enter & exit use the M3 Emphasized two-segment S-curve (NOT EmphasizedAccelerate).
    // - Enter (350 ms): width leads height by 50 ms (Emp 0..300 ms vs Emp 50..310 ms).
    // - Exit  (333 ms): height leads width by 33 ms (1-Emp 0..220 ms vs 1-Emp 33..333 ms).
    // -------------------------------------------------------------------------

    const val FAB_EXPAND_ENTER_MS = 350
    const val FAB_EXPAND_EXIT_MS = 333
    const val FAB_SCRIM_MAX_ALPHA = 0.36f

    data class FabTransformFrame(
        val widthProgress: Float,
        val heightProgress: Float,
        val scrimAlpha: Float,
        val pillLabelAlpha: Float,
        val itemsAlpha: Float,
        val radiusProgress: Float
    )

    /**
     * Pure frame calculator for the unified persistent container-transform FAB menu.
     * Takes elapsed milliseconds (`0f..FAB_EXPAND_ENTER_MS` when entering, `0f..FAB_EXPAND_EXIT_MS`
     * when exiting, or `0f..REDUCED_ENTER_MS/REDUCED_EXIT_MS` when [reduceAnimations] is true).
     */
    fun evaluateFabTransformFrame(
        elapsedMs: Float,
        isEntering: Boolean,
        reduceAnimations: Boolean = false
    ): FabTransformFrame {
        if (reduceAnimations) {
            val totalMs = if (isEntering) REDUCED_ENTER_MS else REDUCED_EXIT_MS
            val u = (elapsedMs / totalMs.toFloat()).coerceIn(0f, 1f)
            val alpha = if (isEntering) {
                StandardDecelerateEasing.transform(u)
            } else {
                1f - StandardAccelerateEasing.transform(u)
            }
            val expanded = if (alpha > 0.005f) 1f else 0f
            return FabTransformFrame(
                widthProgress = expanded,
                heightProgress = expanded,
                scrimAlpha = FAB_SCRIM_MAX_ALPHA * alpha,
                pillLabelAlpha = alpha,
                itemsAlpha = alpha,
                radiusProgress = expanded
            )
        }

        val totalMs = if (isEntering) FAB_EXPAND_ENTER_MS else FAB_EXPAND_EXIT_MS
        val t = elapsedMs.coerceIn(0f, totalMs.toFloat())
        return if (isEntering) {
            val w = EmphasizedEasing.transform((t / 300f).coerceIn(0f, 1f))
            val h = EmphasizedEasing.transform(((t - 50f) / 260f).coerceIn(0f, 1f))
            val scrimP = EmphasizedEasing.transform((t / 260f).coerceIn(0f, 1f))
            FabTransformFrame(
                widthProgress = w,
                heightProgress = h,
                scrimAlpha = FAB_SCRIM_MAX_ALPHA * scrimP,
                pillLabelAlpha = linearWindow(t, 85, 200),
                itemsAlpha = linearWindow(t, 115, 260),
                radiusProgress = (w * 0.6f + h * 0.4f).coerceIn(0f, 1f)
            )
        } else {
            val h = 1f - EmphasizedEasing.transform((t / 220f).coerceIn(0f, 1f))
            val w = 1f - EmphasizedEasing.transform(((t - 33f) / 300f).coerceIn(0f, 1f))
            val scrimP = 1f - EmphasizedEasing.transform((t / 260f).coerceIn(0f, 1f))
            FabTransformFrame(
                widthProgress = w,
                heightProgress = h,
                scrimAlpha = FAB_SCRIM_MAX_ALPHA * scrimP,
                pillLabelAlpha = 1f - linearWindow(t, 10, 75),
                itemsAlpha = 1f - linearWindow(t, 0, 55),
                radiusProgress = (w * 0.6f + h * 0.4f).coerceIn(0f, 1f)
            )
        }
    }
}
