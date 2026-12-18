package dev.ilamparithi.aournalpp

import dev.ilamparithi.aournalpp.runtime.ProcessSupervisor
import dev.ilamparithi.aournalpp.ui.canvas.FloatingToolbarUtils
import dev.ilamparithi.aournalpp.ui.snap.DividerGeometry
import dev.ilamparithi.aournalpp.ui.snap.DividerOrientation
import dev.ilamparithi.aournalpp.ui.snap.SnapLayoutManager
import dev.ilamparithi.aournalpp.ui.snap.SnapLayoutMode
import dev.ilamparithi.aournalpp.ui.snap.calculateDividerHitbox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapDividerHitboxAndDialogTest {

    @Test
    fun testVerticalDividerHitboxIsCenteredAndConstrained() {
        val div = DividerGeometry(
            id = "v1",
            orientation = DividerOrientation.VERTICAL,
            x = 960,
            y = 0,
            length = 1200,
            currentRatio = 0.5f,
            minRatio = 0.15f,
            maxRatio = 0.85f,
            defaultRatio = 0.5f
        )

        val bounds = calculateDividerHitbox(div, viewportWidth = 1920, viewportHeight = 1200, density = 2.0f)

        assertEquals(36, bounds.width)
        assertEquals(112, bounds.height)
        assertEquals(942, bounds.x)
        assertEquals(544, bounds.y)

        assertTrue("Top region should have zero hitbox overlap", 0 < bounds.y)
        assertTrue("Bottom region should have zero hitbox overlap", 1200 > bounds.y + bounds.height)
    }

    @Test
    fun testHorizontalDividerHitboxIsCenteredAndConstrained() {
        val div = DividerGeometry(
            id = "h1",
            orientation = DividerOrientation.HORIZONTAL,
            x = 0,
            y = 600,
            length = 1920,
            currentRatio = 0.5f,
            minRatio = 0.15f,
            maxRatio = 0.85f,
            defaultRatio = 0.5f
        )

        val bounds = calculateDividerHitbox(div, viewportWidth = 1920, viewportHeight = 1200, density = 2.0f)

        assertEquals(112, bounds.width)
        assertEquals(36, bounds.height)
        assertEquals(904, bounds.x)
        assertEquals(582, bounds.y)
    }

    @Test
    fun testShortDividerSegmentClampsLength() {
        val div = DividerGeometry(
            id = "v_short",
            orientation = DividerOrientation.VERTICAL,
            x = 500,
            y = 200,
            length = 60,
            currentRatio = 0.5f,
            minRatio = 0.15f,
            maxRatio = 0.85f,
            defaultRatio = 0.5f
        )

        val bounds = calculateDividerHitbox(div, viewportWidth = 1000, viewportHeight = 1000, density = 2.0f)

        assertEquals(60, bounds.height)
        assertEquals(200, bounds.y)
        assertTrue(bounds.y + bounds.height <= div.y + div.length)
    }

    @Test
    fun testDialogBlockingLogic() {
        assertFalse(FloatingToolbarUtils.isSnapOverlayBlocked(false, null, false, false, false, false, false, false))
        assertTrue(FloatingToolbarUtils.isSnapOverlayBlocked(true, null, false, false, false, false, false, false))
        assertTrue(FloatingToolbarUtils.isSnapOverlayBlocked(false, "Save changes?", false, false, false, false, false, false))
        assertTrue(FloatingToolbarUtils.isSnapOverlayBlocked(false, null, true, false, false, false, false, false))
        assertTrue(FloatingToolbarUtils.isSnapOverlayBlocked(false, null, false, true, false, false, false, false))
        assertTrue(FloatingToolbarUtils.isSnapOverlayBlocked(false, null, false, false, true, false, false, false))
        assertTrue(FloatingToolbarUtils.isSnapOverlayBlocked(false, null, false, false, false, true, false, false))
        assertTrue(FloatingToolbarUtils.isSnapOverlayBlocked(false, null, false, false, false, false, true, false))
        assertTrue(FloatingToolbarUtils.isSnapOverlayBlocked(false, null, false, false, false, false, false, true))
    }

    @Test
    fun testSplitScreenTouchActivationHitTesting() {
        val manager = SnapLayoutManager()
        manager.setMode(SnapLayoutMode.SPLIT_TWO)

        val windows = listOf(
            ProcessSupervisor.X11WindowInfo(id = "win1", title = "Note 1.xopp", isActive = true),
            ProcessSupervisor.X11WindowInfo(id = "win2", title = "Note 2.xopp", isActive = false)
        )

        val assignments = manager.buildSnapAssignments(2000, 1200, windows)
        assertEquals(2, assignments.size)

        fun findSwitchTarget(touchX: Float, touchY: Float): String? {
            val hit = assignments.find { a ->
                touchX >= a.x.toFloat() && touchX < (a.x + a.width).toFloat() &&
                    touchY >= a.y.toFloat() && touchY < (a.y + a.height).toFloat()
            }
            val currentActiveId = windows.find { it.isActive }?.id
            return if (hit != null && hit.windowId != currentActiveId) hit.windowId else null
        }

        assertNull(findSwitchTarget(250f, 600f))
        assertEquals("win2", findSwitchTarget(1500f, 600f))
    }
}
