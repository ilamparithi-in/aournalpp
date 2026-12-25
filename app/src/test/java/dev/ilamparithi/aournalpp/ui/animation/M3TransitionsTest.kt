package dev.ilamparithi.aournalpp.ui.animation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M3TransitionsTest {

    @Test
    fun sequentialFadeInvariant_exitFinishesBeforeEnterStarts() {
        assertTrue(M3Transitions.TOP_LEVEL_ENTER_DELAY_MS >= M3Transitions.TOP_LEVEL_EXIT_MS)
        assertTrue(M3Transitions.FORWARD_BACKWARD_ENTER_DELAY_MS >= M3Transitions.FORWARD_BACKWARD_EXIT_MS)
        assertTrue(M3Transitions.LATERAL_ENTER_DELAY_MS >= M3Transitions.LATERAL_EXIT_MS)
        assertTrue(M3Transitions.SUBTLE_FADE_ENTER_DELAY_MS >= M3Transitions.SUBTLE_FADE_EXIT_MS)
    }

    @Test
    fun asymmetricDuration_exitIsFasterThanEnter() {
        assertTrue(M3Transitions.TOP_LEVEL_EXIT_MS < M3Transitions.TOP_LEVEL_ENTER_MS)
        assertTrue(M3Transitions.FORWARD_BACKWARD_EXIT_MS < M3Transitions.FORWARD_BACKWARD_ENTER_MS)
        assertTrue(M3Transitions.LATERAL_EXIT_MS < M3Transitions.LATERAL_ENTER_MS)
        assertTrue(M3Transitions.REDUCED_EXIT_MS < M3Transitions.REDUCED_ENTER_MS)
    }

    @Test
    fun sharedAxisOffset_converts30dpAcrossDensities() {
        assertEquals(30, M3Transitions.dpToPx(M3Transitions.FORWARD_BACKWARD_OFFSET_VALUE_DP, density = 1.0f))
        assertEquals(60, M3Transitions.dpToPx(M3Transitions.FORWARD_BACKWARD_OFFSET_VALUE_DP, density = 2.0f))
        assertEquals(90, M3Transitions.dpToPx(M3Transitions.FORWARD_BACKWARD_OFFSET_VALUE_DP, density = 3.0f))
    }

    @Test
    fun offsetDirection_reversesCleanlyForForwardAndBackward() {
        assertEquals(60, M3Transitions.calculateEnterOffsetPx(slideOffsetPx = 60, isForward = true))
        assertEquals(-60, M3Transitions.calculateExitOffsetPx(slideOffsetPx = 60, isForward = true))

        assertEquals(-60, M3Transitions.calculateEnterOffsetPx(slideOffsetPx = 60, isForward = false))
        assertEquals(60, M3Transitions.calculateExitOffsetPx(slideOffsetPx = 60, isForward = false))

        // Negative input magnitudes are normalized safely
        assertEquals(60, M3Transitions.calculateEnterOffsetPx(slideOffsetPx = -60, isForward = true))
        assertEquals(-60, M3Transitions.calculateExitOffsetPx(slideOffsetPx = -60, isForward = true))
    }

    @Test
    fun folderNavigation_trashToggleUsesTopLevelFade() {
        assertTrue(M3Transitions.isTopLevelFolderTransition(initialIsTrash = false, targetIsTrash = true))
        assertTrue(M3Transitions.isTopLevelFolderTransition(initialIsTrash = true, targetIsTrash = false))
        assertFalse(M3Transitions.isTopLevelFolderTransition(initialIsTrash = false, targetIsTrash = false))
        assertFalse(M3Transitions.isTopLevelFolderTransition(initialIsTrash = true, targetIsTrash = true))
    }

    @Test
    fun folderNavigation_depthAndPathDetermineDirection() {
        assertTrue(M3Transitions.isForwardFolderNavigation("", "Work"))
        assertTrue(M3Transitions.isForwardFolderNavigation("Work", "Work/Projects"))
        assertFalse(M3Transitions.isForwardFolderNavigation("Work/Projects", "Work"))
        assertFalse(M3Transitions.isForwardFolderNavigation("Work", ""))
        assertTrue(M3Transitions.isForwardFolderNavigation("Alpha", "Beta"))
        assertFalse(M3Transitions.isForwardFolderNavigation("Beta", "Alpha"))
    }

    @Test
    fun emphasizedEasing_endpointsAndMonotonicSplit() {
        assertEquals(0f, M3Transitions.evaluateEmphasizedEasing(0f), 0.0001f)
        assertEquals(1f, M3Transitions.evaluateEmphasizedEasing(1f), 0.0001f)
        assertEquals(0.4f, M3Transitions.evaluateEmphasizedEasing(0.166666f), 0.005f)
        assertEquals(0f, M3Transitions.evaluateEmphasizedEasing(-0.2f), 0.0001f)
        assertEquals(1f, M3Transitions.evaluateEmphasizedEasing(1.4f), 0.0001f)

        // Ensure curve stays monotonically non-decreasing across sample points
        var previous = 0f
        for (i in 1..20) {
            val value = M3Transitions.evaluateEmphasizedEasing(i / 20f)
            assertTrue("Expected monotonic curve at step $i ($value >= $previous)", value >= previous)
            previous = value
        }
    }

    @Test
    fun specBuilders_instantiateForAllPatternsAndReducedMotion() {
        assertNotNull(M3Transitions.topLevel<Int>(reduceAnimations = false))
        assertNotNull(M3Transitions.topLevel<Int>(reduceAnimations = true))
        assertNotNull(M3Transitions.forwardBackward<String>(isForward = true, slideOffsetPx = 60, reduceAnimations = false))
        assertNotNull(M3Transitions.forwardBackward<String>(isForward = false, slideOffsetPx = 60, reduceAnimations = true))
        assertNotNull(M3Transitions.lateral<Int>(isForward = true, slideOffsetPx = 60, reduceAnimations = false))
        assertNotNull(M3Transitions.lateralFullWidth<Int>(isForward = false, reduceAnimations = false))
        assertNotNull(M3Transitions.subtleFade<Boolean>(reduceAnimations = false))
        assertNotNull(M3Transitions.reducedFade<Boolean>())
    }

    @Test
    fun verticalExpandSpecs_preserveAsymmetricAndChoreographyInvariants() {
        val menu = M3Transitions.MenuVerticalExpand
        val snackbar = M3Transitions.SnackbarVerticalExpand
        val dialog = M3Transitions.DialogVerticalExpand

        assertTrue(menu.exitDurationMs < menu.enterDurationMs)
        assertTrue(snackbar.exitDurationMs < snackbar.enterDurationMs)
        assertTrue(dialog.exitDurationMs < dialog.enterDurationMs)
        assertTrue("Dialog enter must be long enough to remain visible after DialogWindow attach", dialog.enterDurationMs >= 280)
        assertEquals(M3Transitions.EmphasizedEasing, dialog.exitEasing)
        assertTrue("Dialog card should remain opaque before fading out on exit", dialog.cardExitFadeStartMs >= 120)

        // Snackbar pill shoots up opaque before text enters, and text exits before pill finishes collapsing
        assertTrue(snackbar.contentEnterFadeStartMs > snackbar.cardEnterFadeEndMs)
        assertTrue(snackbar.contentExitFadeEndMs <= snackbar.cardExitFadeStartMs)
        assertTrue(menu.useLeadingEdgeFade)
        assertFalse(snackbar.useLeadingEdgeFade)
        assertFalse(dialog.useLeadingEdgeFade)
    }

    @Test
    fun evaluateVerticalExpandFrame_endpointsMonotonicAndAnchorSign() {
        val spec = M3Transitions.SnackbarVerticalExpand

        val startEnter = M3Transitions.evaluateVerticalExpandFrame(
            spec = spec,
            isEntering = true,
            elapsedMs = 0f,
            anchorEdge = M3Transitions.AnchorEdge.BOTTOM,
            reduceAnimations = false
        )
        assertEquals(0f, startEnter.heightFraction, 0.0001f)
        assertEquals(0f, startEnter.cardAlpha, 0.0001f)
        assertEquals(0f, startEnter.contentAlpha, 0.0001f)
        assertTrue(startEnter.contentOffsetDp > 0f)

        // Mid-enter: card is already solid opaque while content is still entering
        val earlyEnter = M3Transitions.evaluateVerticalExpandFrame(
            spec = spec,
            isEntering = true,
            elapsedMs = 30f,
            anchorEdge = M3Transitions.AnchorEdge.BOTTOM,
            reduceAnimations = false
        )
        assertEquals(1f, earlyEnter.cardAlpha, 0.0001f)
        assertEquals(0f, earlyEnter.contentAlpha, 0.0001f)
        assertTrue(earlyEnter.heightFraction > 0.4f)

        val endEnter = M3Transitions.evaluateVerticalExpandFrame(
            spec = spec,
            isEntering = true,
            elapsedMs = 9999f,
            anchorEdge = M3Transitions.AnchorEdge.BOTTOM,
            reduceAnimations = false
        )
        assertEquals(1f, endEnter.heightFraction, 0.0001f)
        assertEquals(1f, endEnter.cardAlpha, 0.0001f)
        assertEquals(1f, endEnter.contentAlpha, 0.0001f)
        assertEquals(0f, endEnter.contentOffsetDp, 0.0001f)

        // Top anchor reverses glide direction (starts above resting Y and glides downward)
        val topEnter = M3Transitions.evaluateVerticalExpandFrame(
            spec = M3Transitions.MenuVerticalExpand,
            isEntering = true,
            elapsedMs = 0f,
            anchorEdge = M3Transitions.AnchorEdge.TOP,
            reduceAnimations = false
        )
        assertTrue(topEnter.contentOffsetDp < 0f)

        // Exit collapses height monotonically and hides text before pill finishes
        val midExit = M3Transitions.evaluateVerticalExpandFrame(
            spec = spec,
            isEntering = false,
            elapsedMs = 100f,
            anchorEdge = M3Transitions.AnchorEdge.BOTTOM,
            reduceAnimations = false
        )
        assertEquals(0f, midExit.contentAlpha, 0.0001f)
        assertEquals(1f, midExit.cardAlpha, 0.0001f)
        assertTrue(midExit.heightFraction > 0.2f)

        val endExit = M3Transitions.evaluateVerticalExpandFrame(
            spec = spec,
            isEntering = false,
            elapsedMs = spec.exitDurationMs.toFloat(),
            anchorEdge = M3Transitions.AnchorEdge.BOTTOM,
            reduceAnimations = false
        )
        assertEquals(0f, endExit.heightFraction, 0.0001f)
        assertEquals(0f, endExit.cardAlpha, 0.0001f)
        assertEquals(0f, endExit.contentAlpha, 0.0001f)
    }

    @Test
    fun evaluateVerticalExpandFrame_reducedMotionUsesNonSpatialFade() {
        val midEnter = M3Transitions.evaluateVerticalExpandFrame(
            spec = M3Transitions.MenuVerticalExpand,
            isEntering = true,
            elapsedMs = M3Transitions.REDUCED_ENTER_MS / 2f,
            anchorEdge = M3Transitions.AnchorEdge.TOP,
            reduceAnimations = true
        )
        assertEquals(1f, midEnter.heightFraction, 0.0001f)
        assertEquals(0f, midEnter.contentOffsetDp, 0.0001f)
        assertTrue(midEnter.cardAlpha in 0.1f..0.99f)
        assertEquals(midEnter.cardAlpha, midEnter.contentAlpha, 0.0001f)

        val dialogReduced = M3Transitions.evaluateVerticalExpandFrame(
            spec = M3Transitions.DialogVerticalExpand,
            isEntering = true,
            elapsedMs = M3Transitions.REDUCED_ENTER_MS / 2f,
            anchorEdge = M3Transitions.AnchorEdge.TOP,
            reduceAnimations = true
        )
        assertEquals(1f, dialogReduced.heightFraction, 0.0001f)
        assertEquals(0f, dialogReduced.contentOffsetDp, 0.0001f)
        assertEquals(M3Transitions.REDUCED_ENTER_MS, M3Transitions.DialogVerticalExpand.durationMs(true, reduceAnimations = true))
        assertEquals(M3Transitions.REDUCED_EXIT_MS, M3Transitions.DialogVerticalExpand.durationMs(false, reduceAnimations = true))
    }

    @Test
    fun resolveMenuAnchorEdge_detectsTopAndBottomPlacement() {
        assertEquals(
            M3Transitions.AnchorEdge.TOP,
            M3Transitions.resolveMenuAnchorEdge(anchorTop = 40, anchorBottom = 88, menuTop = 92, menuBottom = 280)
        )
        assertEquals(
            M3Transitions.AnchorEdge.BOTTOM,
            M3Transitions.resolveMenuAnchorEdge(anchorTop = 600, anchorBottom = 648, menuTop = 400, menuBottom = 596)
        )
    }

    @Test
    fun pullToRefreshFrame_pullsContentAndRespectsReducedMotion() {
        val rest = M3Transitions.evaluatePullToRefreshFrame(distanceFraction = 0f, isRefreshing = false)
        assertEquals(0f, rest.contentOffsetDp, 0.0001f)
        assertEquals(0f, rest.indicatorScale, 0.0001f)
        assertEquals(0f, rest.indicatorAlpha, 0.0001f)

        val half = M3Transitions.evaluatePullToRefreshFrame(distanceFraction = 0.5f, isRefreshing = false)
        assertEquals(M3Transitions.PULL_TO_REFRESH_MAX_SHIFT_DP * 0.5f, half.contentOffsetDp, 0.01f)
        assertTrue(half.indicatorScale > 0.5f)
        assertEquals(1f, half.indicatorAlpha, 0.0001f)

        val overPull = M3Transitions.evaluatePullToRefreshFrame(distanceFraction = 2.0f, isRefreshing = false)
        assertTrue(overPull.contentOffsetDp > M3Transitions.PULL_TO_REFRESH_MAX_SHIFT_DP)
        assertTrue(overPull.contentOffsetDp < M3Transitions.PULL_TO_REFRESH_MAX_SHIFT_DP * 1.4f)
        assertEquals(1f, overPull.indicatorScale, 0.0001f)

        val reduced = M3Transitions.evaluatePullToRefreshFrame(
            distanceFraction = 0.8f,
            isRefreshing = true,
            reduceAnimations = true
        )
        assertEquals(0f, reduced.contentOffsetDp, 0.0001f)
        assertEquals(1f, reduced.indicatorScale, 0.0001f)
        assertEquals(1f, reduced.indicatorAlpha, 0.0001f)
    }

    @Test
    fun fabTransformFrame_usesEmphasizedSCurveWithMeasuredLeadLagAndReducedMotion() {
        val startEnter = M3Transitions.evaluateFabTransformFrame(0f, isEntering = true, reduceAnimations = false)
        assertEquals(0f, startEnter.widthProgress, 0.0001f)
        assertEquals(0f, startEnter.heightProgress, 0.0001f)
        assertEquals(0f, startEnter.pillLabelAlpha, 0.0001f)
        assertEquals(0f, startEnter.itemsAlpha, 0.0001f)

        // Enter: width leads height by 50ms (Emp 0..300 vs Emp 50..310)
        val enter83 = M3Transitions.evaluateFabTransformFrame(83f, isEntering = true, reduceAnimations = false)
        assertTrue("Width should lead height on enter (w=${enter83.widthProgress}, h=${enter83.heightProgress})", enter83.widthProgress > enter83.heightProgress)
        assertTrue(enter83.widthProgress > 0.7f)
        assertTrue(enter83.heightProgress < 0.35f)

        val endEnter = M3Transitions.evaluateFabTransformFrame(
            M3Transitions.FAB_EXPAND_ENTER_MS.toFloat(),
            isEntering = true,
            reduceAnimations = false
        )
        assertEquals(1f, endEnter.widthProgress, 0.0001f)
        assertEquals(1f, endEnter.heightProgress, 0.0001f)
        assertEquals(1f, endEnter.itemsAlpha, 0.0001f)

        // Exit: height leads width by 33ms (1-Emp 0..220 vs 1-Emp 33..333) with silky S-curve tail
        val exit67 = M3Transitions.evaluateFabTransformFrame(67f, isEntering = false, reduceAnimations = false)
        assertTrue("Height should collapse before width on exit (w=${exit67.widthProgress}, h=${exit67.heightProgress})", exit67.heightProgress < exit67.widthProgress)
        assertEquals(0f, exit67.itemsAlpha, 0.0001f)
        // Verify gentle S-curve tail (still > 0 at 200ms rather than slammed shut!)
        val exit200 = M3Transitions.evaluateFabTransformFrame(200f, isEntering = false, reduceAnimations = false)
        assertTrue("Exit should retain silky Emphasized tail at 200ms (w=${exit200.widthProgress})", exit200.widthProgress > 0.02f)

        val endExit = M3Transitions.evaluateFabTransformFrame(
            M3Transitions.FAB_EXPAND_EXIT_MS.toFloat(),
            isEntering = false,
            reduceAnimations = false
        )
        assertEquals(0f, endExit.widthProgress, 0.0001f)
        assertEquals(0f, endExit.heightProgress, 0.0001f)

        // Reduced motion: non-spatial fade only
        val reduced = M3Transitions.evaluateFabTransformFrame(
            M3Transitions.REDUCED_ENTER_MS / 2f,
            isEntering = true,
            reduceAnimations = true
        )
        assertEquals(1f, reduced.widthProgress, 0.0001f)
        assertEquals(1f, reduced.heightProgress, 0.0001f)
        assertTrue(reduced.pillLabelAlpha in 0.1f..0.99f)
        assertEquals(reduced.pillLabelAlpha, reduced.itemsAlpha, 0.0001f)
    }
}
