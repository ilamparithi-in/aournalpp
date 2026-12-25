package dev.ilamparithi.aournalpp.ui.canvas

import dev.ilamparithi.aournalpp.runtime.ProcessSupervisor
import dev.ilamparithi.aournalpp.ui.snap.ForegroundPresentation
import dev.ilamparithi.aournalpp.ui.snap.SnapLayoutMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceWindowCoordinatorTest {

    private var fakeTimeMs = 1_000L

    private fun newCoordinator(toolbarEnabled: Boolean = true): WorkspaceWindowCoordinator {
        fakeTimeMs = 1_000L
        return WorkspaceWindowCoordinator(
            initialToolbarEnabled = toolbarEnabled,
            clockMs = { fakeTimeMs }
        )
    }

    private fun win(id: String, title: String, active: Boolean = false) =
        ProcessSupervisor.X11WindowInfo(id = id, title = title, isActive = active)

    private fun setupSplitTwoWithOverlayWin3(coord: WorkspaceWindowCoordinator) {
        coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.ViewportChanged(2000, 1200))
        coord.dispatch(
            WorkspaceWindowCoordinator.WorkspaceIntent.WindowsSnapshotChanged(
                windows = listOf(win("win1", "Note 1", true), win("win2", "Note 2", false)),
                activeWindowId = "win1",
                lastActiveDocumentId = "win1",
                isModalOrDialogOpen = false,
                activePromptTitle = null
            )
        )
        coord.dispatch(
            WorkspaceWindowCoordinator.WorkspaceIntent.SelectSnapMode(
                mode = SnapLayoutMode.SPLIT_TWO,
                configureIfMultiWindow = true
            )
        )
        coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.SelectSlotWindow(0, "win1"))
        assertEquals(ForegroundPresentation.SplitStage, coord.state.value.presentation)

        // Open 3rd note -> must become FullscreenOverlay("win3")
        coord.dispatch(
            WorkspaceWindowCoordinator.WorkspaceIntent.WindowsSnapshotChanged(
                windows = listOf(win("win1", "Note 1"), win("win2", "Note 2"), win("win3", "Note 3", true)),
                activeWindowId = "win3",
                lastActiveDocumentId = "win3",
                isModalOrDialogOpen = false,
                activePromptTitle = null
            )
        )
    }

    @Test
    fun reproCase_fullscreenThirdWindowOverSplitTwoRemainsFullyInteractive() {
        val coord = newCoordinator()
        setupSplitTwoWithOverlayWin3(coord)

        assertEquals(ForegroundPresentation.FullscreenOverlay("win3"), coord.state.value.presentation)

        // Both finger AND stylus touches anywhere on win3 MUST forward to X11 (never raise split windows!)
        assertEquals(
            WorkspaceWindowCoordinator.TouchAction.ForwardToX11,
            coord.onTouchDownInViewport(250f, 500f, isStylusOrEraser = false)
        )
        assertEquals(
            WorkspaceWindowCoordinator.TouchAction.ForwardToX11,
            coord.onTouchDownInViewport(1500f, 500f, isStylusOrEraser = true)
        )

        // Divider overlay MUST be blocked over FullscreenOverlay
        assertTrue(
            FloatingToolbarUtils.isSnapOverlayBlocked(
                isModalOrDialogOpen = false,
                activePromptTitle = null,
                showEmergencyForceCloseDialog = false,
                showImageSourceDialog = false,
                showNewNoteDialogInCanvas = false,
                showWindowSwitcherGallery = false,
                showSnapAssistHost = false,
                isSwitchTransitionActive = false,
                presentation = coord.state.value.presentation
            )
        )

        // Preview capture MUST save ONLY win3 (never crop win1/win2 split slots!)
        assertEquals(
            WindowPreviewStore.CapturePlan.SingleFullViewport("win3"),
            WindowPreviewStore.resolveCapturePlan(
                presentation = coord.state.value.presentation,
                activeWindowId = "win3",
                isOverlayOrDialogVisible = false
            )
        )

        // Rotating/resizing while win3 is active MUST NOT raise or focus background split windows
        val resizeEffects = coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.ViewportChanged(1200, 2000))
        val batchEffect = resizeEffects.filterIsInstance<WorkspaceWindowCoordinator.WorkspaceEffect.ApplyBatch>().single()
        assertFalse(batchEffect.raise)
        assertNull(batchEffect.focusWindowId)
        assertEquals(ForegroundPresentation.FullscreenOverlay("win3"), coord.state.value.presentation)
    }

    @Test
    fun splitStageTouchConsumesFingerTapButForwardsStylusWrite() {
        val coord = newCoordinator()
        coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.ViewportChanged(2000, 1200))
        coord.dispatch(
            WorkspaceWindowCoordinator.WorkspaceIntent.WindowsSnapshotChanged(
                windows = listOf(win("win1", "Note 1", true), win("win2", "Note 2", false)),
                activeWindowId = "win1",
                lastActiveDocumentId = "win1",
                isModalOrDialogOpen = false,
                activePromptTitle = null
            )
        )
        coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.SelectSnapMode(SnapLayoutMode.SPLIT_TWO))
        coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.SelectSlotWindow(0, "win1"))

        // Finger tap on inactive win2 consumes focus tap
        assertEquals(
            WorkspaceWindowCoordinator.TouchAction.SwitchAndConsume("win2"),
            coord.onTouchDownInViewport(1500f, 600f, isStylusOrEraser = false)
        )
        assertEquals("win2", coord.state.value.activeWindowId)

        // Stylus write on now-inactive win1 activates win1 AND passes stroke through
        assertEquals(
            WorkspaceWindowCoordinator.TouchAction.SwitchAndForward("win1"),
            coord.onTouchDownInViewport(300f, 600f, isStylusOrEraser = true)
        )
        assertEquals("win1", coord.state.value.activeWindowId)
    }

    @Test
    fun switchingFromFullscreenOverlayBackToSlottedWindowRestoresSplitStageAtomically() {
        val coord = newCoordinator()
        setupSplitTwoWithOverlayWin3(coord)

        val effects = coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.SelectWindow("win1"))
        assertEquals(ForegroundPresentation.SplitStage, coord.state.value.presentation)
        val batch = effects.filterIsInstance<WorkspaceWindowCoordinator.WorkspaceEffect.ApplyBatch>().single()
        assertTrue(batch.raise)
        assertEquals("win1", batch.focusWindowId)
    }

    @Test
    fun rapidAltTabAndShiftAltTabAdvanceDeterministicallyWithMatchingDirection() {
        val coord = newCoordinator()
        coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.ViewportChanged(2000, 1200))
        coord.dispatch(
            WorkspaceWindowCoordinator.WorkspaceIntent.WindowsSnapshotChanged(
                windows = listOf(win("win1", "1", true), win("win2", "2"), win("win3", "3")),
                activeWindowId = "win1",
                lastActiveDocumentId = "win1",
                isModalOrDialogOpen = false,
                activePromptTitle = null
            )
        )

        // Rapid forward Alt+Tab: win1 -> win2 -> win3 -> win1 (even without watcher ack)
        coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.QuickSwitch(forward = true))
        assertEquals("win2", coord.state.value.pendingSwitchTargetId)
        assertTrue(coord.state.value.lastSwitchDirectionForward)

        fakeTimeMs += 50L
        coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.QuickSwitch(forward = true))
        assertEquals("win3", coord.state.value.pendingSwitchTargetId)
        assertTrue(coord.state.value.lastSwitchDirectionForward)

        fakeTimeMs += 50L
        coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.QuickSwitch(forward = true))
        assertEquals("win1", coord.state.value.pendingSwitchTargetId)
        assertTrue(coord.state.value.lastSwitchDirectionForward)

        // Backward Alt+Shift+Tab gated by hasWindowFocus
        coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.HardwareAltTab(forward = false, hasWindowFocus = false))
        assertEquals("win1", coord.state.value.pendingSwitchTargetId)

        coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.HardwareAltTab(forward = false, hasWindowFocus = true))
        assertEquals("win3", coord.state.value.pendingSwitchTargetId)
        assertFalse(coord.state.value.lastSwitchDirectionForward)
    }

    @Test
    fun dialogOpenUsesLastActiveDocumentIdForAltTab() {
        val coord = newCoordinator()
        coord.dispatch(
            WorkspaceWindowCoordinator.WorkspaceIntent.WindowsSnapshotChanged(
                windows = listOf(win("win1", "1"), win("win2", "2"), win("win3", "3")),
                activeWindowId = null, // dialog currently focused
                lastActiveDocumentId = "win2",
                isModalOrDialogOpen = true,
                activePromptTitle = "Preferences"
            )
        )
        coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.QuickSwitch(forward = true))
        assertEquals("win3", coord.state.value.pendingSwitchTargetId)
    }

    @Test
    fun newWindowWhilePickerOpenDoesNotActivateBehindPickerAndCancelKeepsDecorations() {
        val coord = newCoordinator(toolbarEnabled = false)
        coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.ViewportChanged(2000, 1200))
        coord.dispatch(
            WorkspaceWindowCoordinator.WorkspaceIntent.WindowsSnapshotChanged(
                windows = listOf(win("win1", "1", true), win("win2", "2")),
                activeWindowId = "win1",
                lastActiveDocumentId = "win1",
                isModalOrDialogOpen = false,
                activePromptTitle = null
            )
        )
        val openPickerEffects = coord.dispatch(
            WorkspaceWindowCoordinator.WorkspaceIntent.SelectSnapMode(SnapLayoutMode.SPLIT_TWO, configureIfMultiWindow = true)
        )
        assertTrue(coord.state.value.showSnapAssistHost)
        // Must NOT strip decorations before slot selection is confirmed!
        assertTrue(openPickerEffects.none { it is WorkspaceWindowCoordinator.WorkspaceEffect.ApplyWindowState })

        // New window opens while picker is open -> no maximize/activate behind picker
        val newWinEffects = coord.dispatch(
            WorkspaceWindowCoordinator.WorkspaceIntent.WindowsSnapshotChanged(
                windows = listOf(win("win1", "1", true), win("win2", "2"), win("win3", "3")),
                activeWindowId = "win1",
                lastActiveDocumentId = "win1",
                isModalOrDialogOpen = false,
                activePromptTitle = null
            )
        )
        assertTrue(newWinEffects.none { it is WorkspaceWindowCoordinator.WorkspaceEffect.ApplyWindowState })
        assertTrue(newWinEffects.none { it is WorkspaceWindowCoordinator.WorkspaceEffect.ActivateWindow })

        // Dismiss picker -> returns to SINGLE respecting toolbarEnabled=false (decorated=true)
        val dismissEffects = coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.DismissSnapAssist)
        val windowStates = dismissEffects.filterIsInstance<WorkspaceWindowCoordinator.WorkspaceEffect.ApplyWindowState>()
        assertTrue(windowStates.isNotEmpty() && windowStates.all { it.decorated && it.maximized })
    }

    @Test
    fun resetDividerResetsOnlyTappedDivider() {
        val coord = newCoordinator()
        coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.ViewportChanged(2000, 1200))
        coord.dispatch(
            WorkspaceWindowCoordinator.WorkspaceIntent.WindowsSnapshotChanged(
                windows = listOf(win("win1", "1", true), win("win2", "2"), win("win3", "3")),
                activeWindowId = "win1",
                lastActiveDocumentId = "win1",
                isModalOrDialogOpen = false,
                activePromptTitle = null
            )
        )
        coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.SelectSnapMode(SnapLayoutMode.SPLIT_THREE, configureIfMultiWindow = false))
        coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.DividerDragged("v1", 0.3f))
        coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.DividerDragged("h1", 0.7f))

        coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.ResetDivider("v1"))
        assertEquals(0.5f, coord.state.value.dividerRatios["v1"]!!, 0.0001f)
        assertEquals(0.7f, coord.state.value.dividerRatios["h1"]!!, 0.0001f)
    }

    @Test
    fun unlockedModeKeepsNewWindowsDecorated() {
        val coord = newCoordinator(toolbarEnabled = true)
        coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.ViewportChanged(2000, 1200))
        coord.dispatch(
            WorkspaceWindowCoordinator.WorkspaceIntent.WindowsSnapshotChanged(
                windows = listOf(win("win1", "1", true)),
                activeWindowId = "win1",
                lastActiveDocumentId = "win1",
                isModalOrDialogOpen = false,
                activePromptTitle = null
            )
        )
        coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.SelectSnapMode(SnapLayoutMode.UNLOCKED))
        val effects = coord.dispatch(
            WorkspaceWindowCoordinator.WorkspaceIntent.WindowsSnapshotChanged(
                windows = listOf(win("win1", "1"), win("win2", "2", true)),
                activeWindowId = "win2",
                lastActiveDocumentId = "win2",
                isModalOrDialogOpen = false,
                activePromptTitle = null
            )
        )
        val win2State = effects.filterIsInstance<WorkspaceWindowCoordinator.WorkspaceEffect.ApplyWindowState>()
            .single { it.windowId == "win2" }
        assertTrue(win2State.decorated)
        assertFalse(win2State.maximized)
    }

    @Test
    fun silentFocusChangeTriggersZeroLayoutEffects() {
        val coord = newCoordinator()
        setupSplitTwoWithOverlayWin3(coord)
        // Simulate saveWindowForShare briefly flipping focus to win1 and back
        val effects = coord.dispatch(
            WorkspaceWindowCoordinator.WorkspaceIntent.WindowsSnapshotChanged(
                windows = listOf(win("win1", "Note 1", true), win("win2", "Note 2"), win("win3", "Note 3")),
                activeWindowId = "win1",
                lastActiveDocumentId = "win1",
                isModalOrDialogOpen = false,
                activePromptTitle = null
            )
        )
        assertTrue(effects.none { it is WorkspaceWindowCoordinator.WorkspaceEffect.ApplyBatch })
        assertTrue(effects.none { it is WorkspaceWindowCoordinator.WorkspaceEffect.ApplyWindowState })
    }

    @Test
    fun transitionCompletedIsIdempotent() {
        val coord = newCoordinator()
        coord.dispatch(
            WorkspaceWindowCoordinator.WorkspaceIntent.WindowsSnapshotChanged(
                windows = listOf(win("win1", "1", true), win("win2", "2")),
                activeWindowId = "win1",
                lastActiveDocumentId = "win1",
                isModalOrDialogOpen = false,
                activePromptTitle = null
            )
        )
        coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.QuickSwitch(forward = true))
        val seq = coord.state.value.transition.sequence
        assertTrue(coord.state.value.transition.isActive)

        val first = coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.TransitionCompleted(seq))
        assertFalse(coord.state.value.transition.isActive)
        assertTrue(first.any { it is WorkspaceWindowCoordinator.WorkspaceEffect.CapturePreview })

        val duplicate = coord.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.TransitionCompleted(seq))
        assertTrue(duplicate.isEmpty())
    }
}
