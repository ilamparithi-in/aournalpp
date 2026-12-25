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
}
