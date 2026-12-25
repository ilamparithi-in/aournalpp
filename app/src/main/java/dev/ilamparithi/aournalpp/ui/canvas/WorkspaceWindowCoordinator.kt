package dev.ilamparithi.aournalpp.ui.canvas

import dev.ilamparithi.aournalpp.runtime.ProcessSupervisor
import dev.ilamparithi.aournalpp.ui.snap.DividerGeometry
import dev.ilamparithi.aournalpp.ui.snap.ForegroundPresentation
import dev.ilamparithi.aournalpp.ui.snap.SnapGeometryEngine
import dev.ilamparithi.aournalpp.ui.snap.SnapLayoutConfig
import dev.ilamparithi.aournalpp.ui.snap.SnapLayoutConfigFile
import dev.ilamparithi.aournalpp.ui.snap.SnapLayoutMode
import dev.ilamparithi.aournalpp.ui.snap.SnapLayoutState
import dev.ilamparithi.aournalpp.ui.snap.WindowSlotGeometry
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Single source of truth for Canvas multi-window orchestration, snap layouts, Alt+Tab cycling,
 * touch-to-focus routing, and transition state (ADR 0016 / ADR 0017 / ADR 0018).
 *
 * Pure state-reducer + effect-planner design:
 * - Zero direct Android or X11 calls inside state transitions.
 * - Zero layout side effects triggered merely by X11 focus changes (so background
 *   `saveWindowForShare` never re-snaps or steals focus).
 * - Host-JVM unit-testable with `StandardTestDispatcher` and `Turbine`.
 */
class WorkspaceWindowCoordinator @JvmOverloads constructor(
    initialConfigs: List<SnapLayoutConfig> = SnapLayoutConfigFile.createDefaultConfigurations(),
    initialToolbarEnabled: Boolean = true,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    data class TransitionState(
        val isActive: Boolean = false,
        val sequence: Int = 0,
        val completedSequence: Int = 0,
        val outgoingWindowId: String? = null,
        val incomingWindowId: String? = null,
        val isForward: Boolean = true
    )

    data class WorkspaceUiState(
        val snapState: SnapLayoutState,
        val openWindows: List<ProcessSupervisor.X11WindowInfo> = emptyList(),
        val activeWindowId: String? = null,
        val lastActiveDocumentId: String? = null,
        val mruOrder: List<String> = emptyList(),
        val viewportWidth: Int = 0,
        val viewportHeight: Int = 0,
        val toolbarEnabled: Boolean = true,
        val isModalOrDialogOpen: Boolean = false,
        val activePromptTitle: String? = null,
        val showSnapAssistHost: Boolean = false,
        val activeConfiguringSlot: Int? = null,
        val showWindowSwitcherGallery: Boolean = false,
        val pendingSwitchTargetId: String? = null,
        val pendingSwitchExpiresAtMs: Long = 0L,
        val lastSwitchDirectionForward: Boolean = true,
        val transition: TransitionState = TransitionState(),
        val snapGeometries: List<WindowSlotGeometry> = emptyList(),
        val snapDividers: List<DividerGeometry> = emptyList(),
        val knownWindowIds: Set<String> = emptySet(),
        val isRapidTitleSwitch: Boolean = false,
        val lastTitleSwitchMs: Long = 0L
    ) {
        val activeMode: SnapLayoutMode get() = snapState.activeMode
        val activeLayoutId: String get() = snapState.activeLayoutId
        val isMirrored: Boolean get() = snapState.isMirrored
        val presentation: ForegroundPresentation get() = snapState.presentation
        val slotAssignments: Map<Int, String> get() = snapState.slotAssignments
        val dividerRatios: Map<String, Float> get() = snapState.dividerRatios
        val isSplitStageVisible: Boolean get() = snapState.isSplitStageVisible
    }

    sealed interface TouchAction {
        data object ForwardToX11 : TouchAction
        data class SwitchAndConsume(val targetWindowId: String) : TouchAction
        data class SwitchAndForward(val targetWindowId: String) : TouchAction
    }

    sealed interface WorkspaceIntent {
        data class WindowsSnapshotChanged(
            val windows: List<ProcessSupervisor.X11WindowInfo>,
            val activeWindowId: String?,
            val lastActiveDocumentId: String?,
            val isModalOrDialogOpen: Boolean,
            val activePromptTitle: String?
        ) : WorkspaceIntent

        data class ViewportChanged(val width: Int, val height: Int) : WorkspaceIntent
        data class ToolbarEnabledChanged(val enabled: Boolean) : WorkspaceIntent

        data class SelectSnapMode(
            val mode: SnapLayoutMode,
            val mirrored: Boolean? = null,
            val layoutId: String = mode.id,
            val configureIfMultiWindow: Boolean = true
        ) : WorkspaceIntent

        data object ToggleMirror : WorkspaceIntent
        data class SelectSlotWindow(val slotIndex: Int, val windowId: String) : WorkspaceIntent
        data class SetConfiguringSlot(val slotIndex: Int?) : WorkspaceIntent
        data object DismissSnapAssist : WorkspaceIntent

        data class DividerDragged(val dividerId: String, val ratio: Float) : WorkspaceIntent
        data object DividerDragEnded : WorkspaceIntent
        data class ResetDivider(val dividerId: String) : WorkspaceIntent

        data class QuickSwitch(val forward: Boolean = true) : WorkspaceIntent
        data class HardwareAltTab(val forward: Boolean, val hasWindowFocus: Boolean) : WorkspaceIntent
        data class SelectWindow(val windowId: String, val allowTransition: Boolean = true) : WorkspaceIntent
        data object OpenWindowGallery : WorkspaceIntent
        data object DismissWindowGallery : WorkspaceIntent
        data class CloseWindow(val windowId: String) : WorkspaceIntent
        data class TransitionCompleted(val sequence: Int) : WorkspaceIntent
        data class ReplaceConfigs(val configs: List<SnapLayoutConfig>) : WorkspaceIntent
    }

    sealed interface WorkspaceEffect {
        data class ApplyOpenboxConfig(
            val snapLayoutActive: Boolean,
            val toolbarEnabled: Boolean,
            val viewportWidth: Int,
            val viewportHeight: Int
        ) : WorkspaceEffect

        data class ApplyBatch(
            val assignments: List<ProcessSupervisor.WindowSnapAssignment>,
            val raise: Boolean,
            val unmaximize: Boolean,
            val focusWindowId: String?,
            val coalesceKey: String? = null
        ) : WorkspaceEffect

        data class ApplyWindowState(
            val windowId: String,
            val decorated: Boolean,
            val maximized: Boolean,
            val rect: ProcessSupervisor.WindowSnapAssignment? = null
        ) : WorkspaceEffect

        data class ActivateWindow(
            val windowId: String,
            val respectDialogs: Boolean = true
        ) : WorkspaceEffect

        data class CloseWindow(val windowId: String) : WorkspaceEffect
        data class CapturePreview(val windowId: String?, val isSplitStage: Boolean) : WorkspaceEffect
        data object PersistWorkspaceState : WorkspaceEffect
    }

    private val _state = MutableStateFlow(
        WorkspaceUiState(
            snapState = SnapLayoutState(configs = initialConfigs),
            toolbarEnabled = initialToolbarEnabled
        )
    )
    val state: StateFlow<WorkspaceUiState> = _state.asStateFlow()

    private val _effects = MutableSharedFlow<WorkspaceEffect>(extraBufferCapacity = 64)
    val effects: SharedFlow<WorkspaceEffect> = _effects.asSharedFlow()

    /**
     * Pure synchronous touch-to-focus evaluator used by `FrameLayout.OnTouchListener`.
     * - Returns [TouchAction.ForwardToX11] whenever `presentation != SplitStage` (including
     *   fullscreen unassigned notes like `win3` over `SPLIT_TWO`), or when a dialog/gallery/
     *   picker/transition blocks split interaction, or when tapping the already-active slot.
     * - For inactive split panes:
     *   - Finger / mouse (`isStylusOrEraser == false`) -> [TouchAction.SwitchAndConsume]
     *   - Stylus / eraser (`isStylusOrEraser == true`) -> [TouchAction.SwitchAndForward]
     */
    fun onTouchDownInViewport(x: Float, y: Float, isStylusOrEraser: Boolean): TouchAction {
        val cur = _state.value
        if (cur.presentation != ForegroundPresentation.SplitStage) return TouchAction.ForwardToX11
        if (cur.openWindows.size <= 1) return TouchAction.ForwardToX11
        if (cur.isModalOrDialogOpen || cur.activePromptTitle != null ||
            cur.showSnapAssistHost || cur.showWindowSwitcherGallery || cur.transition.isActive
        ) {
            return TouchAction.ForwardToX11
        }
        if (cur.viewportWidth <= 0 || cur.viewportHeight <= 0) return TouchAction.ForwardToX11

        val config = cur.snapState.activeConfig() ?: return TouchAction.ForwardToX11
        val variant = SnapGeometryEngine.getActiveVariant(config, cur.isMirrored, cur.viewportWidth, cur.viewportHeight)
        val geometries = cur.snapGeometries.ifEmpty {
            SnapGeometryEngine.calculateGeometries(variant, cur.dividerRatios, cur.viewportWidth, cur.viewportHeight)
        }
        val assignments = geometries.mapNotNull { geo ->
            val wid = cur.slotAssignments[geo.slotIndex] ?: return@mapNotNull null
            ProcessSupervisor.WindowSnapAssignment(wid, geo.x, geo.y, geo.width, geo.height)
        }
        val targetId = SnapGeometryEngine.findSwitchTarget(
            presentation = cur.presentation,
            assignments = assignments,
            activeWindowId = cur.activeWindowId ?: cur.openWindows.find { it.isActive }?.id,
            touchX = x,
            touchY = y
        ) ?: return TouchAction.ForwardToX11

        val effects = mutableListOf<WorkspaceEffect>()
        val now = clockMs()
        _state.value = cur.copy(
            activeWindowId = targetId,
            lastActiveDocumentId = targetId,
            pendingSwitchTargetId = targetId,
            pendingSwitchExpiresAtMs = now + PENDING_SWITCH_TTL_MS,
            mruOrder = moveToFront(cur.mruOrder, targetId)
        )
        effects.add(WorkspaceEffect.ActivateWindow(targetId, respectDialogs = true))
        effects.add(WorkspaceEffect.PersistWorkspaceState)
        emitAll(effects)

        return if (isStylusOrEraser) {
            TouchAction.SwitchAndForward(targetId)
        } else {
            TouchAction.SwitchAndConsume(targetId)
        }
    }

    /**
     * Dispatches [intent], synchronously updates [state], and returns the planned [WorkspaceEffect]s
     * (also emitted on [effects] for [X11CommandExecutor]).
     */
    fun dispatch(intent: WorkspaceIntent): List<WorkspaceEffect> {
        val effects = mutableListOf<WorkspaceEffect>()
        val cur = _state.value
        val next = reduce(cur, intent, effects)
        _state.value = next
        emitAll(effects)
        return effects
    }

    private fun emitAll(effects: List<WorkspaceEffect>) {
        for (effect in effects) {
            _effects.tryEmit(effect)
        }
    }

    private fun reduce(
        cur: WorkspaceUiState,
        intent: WorkspaceIntent,
        effects: MutableList<WorkspaceEffect>
    ): WorkspaceUiState = when (intent) {
        is WorkspaceIntent.ReplaceConfigs -> {
            val nextSnap = cur.snapState.copy(configs = intent.configs)
            recomputeGeometries(cur.copy(snapState = nextSnap))
        }

        is WorkspaceIntent.ViewportChanged -> {
            if (intent.width <= 0 || intent.height <= 0) return cur
            val sizeChanged = intent.width != cur.viewportWidth || intent.height != cur.viewportHeight
            if (!sizeChanged) return cur

            val base = cur.copy(viewportWidth = intent.width, viewportHeight = intent.height)
            val updated = recomputeGeometries(base)

            effects.add(
                WorkspaceEffect.ApplyOpenboxConfig(
                    snapLayoutActive = updated.activeMode != SnapLayoutMode.SINGLE,
                    toolbarEnabled = updated.toolbarEnabled,
                    viewportWidth = updated.viewportWidth,
                    viewportHeight = updated.viewportHeight
                )
            )

            if (updated.snapState.isSplitModeConfigured && !updated.showSnapAssistHost && updated.slotAssignments.isNotEmpty()) {
                val assignmentResult = computeCurrentAssignments(updated)
                val isSplitInFront = updated.presentation == ForegroundPresentation.SplitStage
                if (assignmentResult.snapAssignments.isNotEmpty()) {
                    // CRITICAL (B5/B6): When viewing a fullscreen unassigned window, resize background
                    // split slots with raise=false and focusWindowId=null so focus is never stolen!
                    effects.add(
                        WorkspaceEffect.ApplyBatch(
                            assignments = assignmentResult.snapAssignments,
                            raise = isSplitInFront,
                            unmaximize = true,
                            focusWindowId = if (isSplitInFront) {
                                resolvePreferredFocusInBatch(updated, assignmentResult.snapAssignments)
                            } else {
                                null
                            }
                        )
                    )
                }
                val overlayPres = updated.presentation as? ForegroundPresentation.FullscreenOverlay
                if (overlayPres != null) {
                    val overlayId = overlayPres.windowId
                    effects.add(
                        WorkspaceEffect.ApplyWindowState(
                            windowId = overlayId,
                            decorated = !updated.toolbarEnabled,
                            maximized = true
                        )
                    )
                }
            }
            updated
        }

        is WorkspaceIntent.ToolbarEnabledChanged -> {
            if (intent.enabled == cur.toolbarEnabled) return cur
            val updated = cur.copy(toolbarEnabled = intent.enabled)
            effects.add(
                WorkspaceEffect.ApplyOpenboxConfig(
                    snapLayoutActive = updated.activeMode != SnapLayoutMode.SINGLE,
                    toolbarEnabled = updated.toolbarEnabled,
                    viewportWidth = updated.viewportWidth,
                    viewportHeight = updated.viewportHeight
                )
            )
            when (val pres = updated.presentation) {
                ForegroundPresentation.Single -> {
                    updated.openWindows.forEach { win ->
                        effects.add(
                            WorkspaceEffect.ApplyWindowState(
                                windowId = win.id,
                                decorated = !updated.toolbarEnabled,
                                maximized = true
                            )
                        )
                    }
                }
                is ForegroundPresentation.FullscreenOverlay -> {
                    effects.add(
                        WorkspaceEffect.ApplyWindowState(
                            windowId = pres.windowId,
                            decorated = !updated.toolbarEnabled,
                            maximized = true
                        )
                    )
                }
                ForegroundPresentation.SplitStage,
                ForegroundPresentation.UnlockedDesktop -> Unit
            }
            updated
        }

        is WorkspaceIntent.WindowsSnapshotChanged -> handleWindowsSnapshot(cur, intent, effects)

        is WorkspaceIntent.SelectSnapMode -> handleSelectSnapMode(cur, intent, effects)

        WorkspaceIntent.ToggleMirror -> {
            if (!cur.snapState.isSplitModeConfigured) return cur
            val nextMirrored = !cur.isMirrored
            val nextSnap = cur.snapState.copy(isMirrored = nextMirrored)
            val updated = recomputeGeometries(cur.copy(snapState = nextSnap))
            if (!updated.showSnapAssistHost && updated.slotAssignments.isNotEmpty()) {
                val res = computeCurrentAssignments(updated)
                val isSplitInFront = updated.presentation == ForegroundPresentation.SplitStage
                if (res.snapAssignments.isNotEmpty()) {
                    effects.add(
                        WorkspaceEffect.ApplyBatch(
                            assignments = res.snapAssignments,
                            raise = isSplitInFront,
                            unmaximize = true,
                            focusWindowId = if (isSplitInFront) resolvePreferredFocusInBatch(updated, res.snapAssignments) else null
                        )
                    )
                }
            }
            effects.add(WorkspaceEffect.PersistWorkspaceState)
            updated
        }

        is WorkspaceIntent.SelectSlotWindow -> handleSelectSlotWindow(cur, intent.slotIndex, intent.windowId, effects)

        is WorkspaceIntent.SetConfiguringSlot -> cur.copy(activeConfiguringSlot = intent.slotIndex)

        WorkspaceIntent.DismissSnapAssist -> {
            // Cancel picker cleanly and return to SINGLE (decorations were NOT stripped early — B20)
            val cleared = cur.copy(
                showSnapAssistHost = false,
                activeConfiguringSlot = null
            )
            handleSelectSnapMode(
                cleared,
                WorkspaceIntent.SelectSnapMode(SnapLayoutMode.SINGLE, mirrored = false, configureIfMultiWindow = false),
                effects
            )
        }

        is WorkspaceIntent.DividerDragged -> {
            if (cur.presentation != ForegroundPresentation.SplitStage) return cur
            val config = cur.snapState.activeConfig() ?: return cur
            val clamped = SnapGeometryEngine.clampDividerRatio(config, intent.dividerId, intent.ratio)
            val nextRatios = cur.dividerRatios + (intent.dividerId to clamped)
            val updated = recomputeGeometries(cur.copy(snapState = cur.snapState.copy(dividerRatios = nextRatios)))
            val res = computeCurrentAssignments(updated)
            if (res.snapAssignments.isNotEmpty()) {
                effects.add(
                    WorkspaceEffect.ApplyBatch(
                        assignments = res.snapAssignments,
                        raise = false,
                        unmaximize = false,
                        focusWindowId = null,
                        coalesceKey = "divider_drag"
                    )
                )
            }
            updated
        }

        WorkspaceIntent.DividerDragEnded -> {
            if (cur.presentation == ForegroundPresentation.SplitStage) {
                effects.add(WorkspaceEffect.CapturePreview(windowId = null, isSplitStage = true))
                effects.add(WorkspaceEffect.PersistWorkspaceState)
            }
            cur
        }

        is WorkspaceIntent.ResetDivider -> {
            // Locked-in decision: double-tap resets ONLY the tapped divider to its defaultRatio
            if (cur.presentation != ForegroundPresentation.SplitStage) return cur
            val config = cur.snapState.activeConfig() ?: return cur
            val defaultRatio = SnapGeometryEngine.defaultDividerRatio(config, intent.dividerId)
            val nextRatios = cur.dividerRatios + (intent.dividerId to defaultRatio)
            val updated = recomputeGeometries(cur.copy(snapState = cur.snapState.copy(dividerRatios = nextRatios)))
            val res = computeCurrentAssignments(updated)
            if (res.snapAssignments.isNotEmpty()) {
                effects.add(
                    WorkspaceEffect.ApplyBatch(
                        assignments = res.snapAssignments,
                        raise = false,
                        unmaximize = false,
                        focusWindowId = null
                    )
                )
            }
            effects.add(WorkspaceEffect.CapturePreview(windowId = null, isSplitStage = true))
            effects.add(WorkspaceEffect.PersistWorkspaceState)
            updated
        }

        is WorkspaceIntent.HardwareAltTab -> {
            if (!intent.hasWindowFocus) return cur
            reduce(cur, WorkspaceIntent.QuickSwitch(forward = intent.forward), effects)
        }

        is WorkspaceIntent.QuickSwitch -> handleQuickSwitch(cur, intent.forward, effects)

        is WorkspaceIntent.SelectWindow -> handleSelectWindow(
            cur = cur,
            targetWindowId = intent.windowId,
            allowTransition = intent.allowTransition,
            explicitForward = null,
            effects = effects
        )

        WorkspaceIntent.OpenWindowGallery -> {
            if (cur.openWindows.size <= 1) return cur
            cur.copy(showWindowSwitcherGallery = true)
        }

        WorkspaceIntent.DismissWindowGallery -> cur.copy(showWindowSwitcherGallery = false)

        is WorkspaceIntent.CloseWindow -> {
            effects.add(WorkspaceEffect.CloseWindow(intent.windowId))
            cur
        }

        is WorkspaceIntent.TransitionCompleted -> {
            // Idempotent completion guard (B27d): ignore stale or duplicate callbacks
            if (!cur.transition.isActive ||
                intent.sequence <= cur.transition.completedSequence ||
                intent.sequence != cur.transition.sequence
            ) {
                return cur
            }
            val incomingId = cur.transition.incomingWindowId
            if (!incomingId.isNullOrBlank()) {
                effects.add(
                    WorkspaceEffect.CapturePreview(
                        windowId = incomingId,
                        isSplitStage = (cur.presentation == ForegroundPresentation.SplitStage)
                    )
                )
            }
            effects.add(WorkspaceEffect.PersistWorkspaceState)
            cur.copy(
                transition = cur.transition.copy(
                    isActive = false,
                    completedSequence = intent.sequence,
                    outgoingWindowId = null,
                    incomingWindowId = null
                )
            )
        }
    }

    private fun handleWindowsSnapshot(
        cur: WorkspaceUiState,
        intent: WorkspaceIntent.WindowsSnapshotChanged,
        effects: MutableList<WorkspaceEffect>
    ): WorkspaceUiState {
        val windows = intent.windows
        val currentIds = windows.map { it.id }.toSet()
        val newIds = currentIds - cur.knownWindowIds
        val closedIds = cur.knownWindowIds - currentIds

        val now = clockMs()
        val activePendingId = cur.pendingSwitchTargetId?.takeIf { now < cur.pendingSwitchExpiresAtMs }
        val reportedActiveId = intent.activeWindowId?.takeIf { it in currentIds }
        val effectivePendingId = if (reportedActiveId != null && reportedActiveId == activePendingId) {
            null
        } else {
            activePendingId
        }

        // Track last active document ID separately from dialogs (B21)
        val nextLastDocId = when {
            intent.lastActiveDocumentId != null && intent.lastActiveDocumentId in currentIds -> intent.lastActiveDocumentId
            reportedActiveId != null -> reportedActiveId
            cur.lastActiveDocumentId != null && cur.lastActiveDocumentId in currentIds -> cur.lastActiveDocumentId
            else -> windows.firstOrNull()?.id
        }

        val updatedMru = buildList {
            if (reportedActiveId != null) add(reportedActiveId)
            for (id in cur.mruOrder) {
                if (id in currentIds && id != reportedActiveId) add(id)
            }
            for (win in windows) {
                if (win.id !in this) add(win.id)
            }
        }

        val isRapid = cur.activeWindowId != null && reportedActiveId != null &&
            reportedActiveId != cur.activeWindowId &&
            cur.lastTitleSwitchMs > 0L && (now - cur.lastTitleSwitchMs) < RAPID_SWITCH_THRESHOLD_MS

        var nextState = cur.copy(
            openWindows = windows,
            activeWindowId = reportedActiveId ?: cur.activeWindowId?.takeIf { it in currentIds },
            lastActiveDocumentId = nextLastDocId,
            mruOrder = updatedMru,
            isModalOrDialogOpen = intent.isModalOrDialogOpen,
            activePromptTitle = intent.activePromptTitle,
            knownWindowIds = currentIds,
            pendingSwitchTargetId = effectivePendingId,
            pendingSwitchExpiresAtMs = if (effectivePendingId != null) cur.pendingSwitchExpiresAtMs else 0L,
            isRapidTitleSwitch = isRapid,
            lastTitleSwitchMs = if (reportedActiveId != null && reportedActiveId != cur.activeWindowId) now else cur.lastTitleSwitchMs
        )

        // Newly opened windows:
        // - Only auto-activate/maximize as "newly opened" after initial snapshot is established
        //   (so initial startup with multiple windows or a dialog preserves reported activeId & lastActiveDocumentId).
        // - NEVER fight an open SnapLayoutSegmentHost picker (B19)!
        if (newIds.isNotEmpty() && cur.knownWindowIds.isNotEmpty()) {
            val latestNewId = newIds.last()
            when {
                nextState.showSnapAssistHost -> {
                    // Leave picker undisturbed; user can assign the newly opened window immediately
                }
                nextState.activeMode == SnapLayoutMode.UNLOCKED -> {
                    // UNLOCKED desktop mode always keeps decorations ON (B18)
                    val rect = cascadeRect(nextState.viewportWidth, nextState.viewportHeight, windows.size - 1)
                    for (newId in newIds) {
                        effects.add(
                            WorkspaceEffect.ApplyWindowState(
                                windowId = newId,
                                decorated = true,
                                maximized = false,
                                rect = rect?.let { ProcessSupervisor.WindowSnapAssignment(newId, it.x, it.y, it.width, it.height) }
                            )
                        )
                    }
                    effects.add(WorkspaceEffect.ActivateWindow(latestNewId, respectDialogs = true))
                    nextState = nextState.copy(
                        activeWindowId = latestNewId,
                        lastActiveDocumentId = latestNewId,
                        mruOrder = moveToFront(nextState.mruOrder, latestNewId),
                        snapState = nextState.snapState.copy(presentation = ForegroundPresentation.UnlockedDesktop)
                    )
                }
                nextState.activeMode == SnapLayoutMode.SINGLE -> {
                    for (newId in newIds) {
                        effects.add(
                            WorkspaceEffect.ApplyWindowState(
                                windowId = newId,
                                decorated = !nextState.toolbarEnabled,
                                maximized = true
                            )
                        )
                    }
                    effects.add(WorkspaceEffect.ActivateWindow(latestNewId, respectDialogs = true))
                    nextState = nextState.copy(
                        activeWindowId = latestNewId,
                        lastActiveDocumentId = latestNewId,
                        mruOrder = moveToFront(nextState.mruOrder, latestNewId),
                        snapState = nextState.snapState.copy(presentation = ForegroundPresentation.Single)
                    )
                }
                nextState.snapState.isSplitModeConfigured -> {
                    // Open unassigned (n+1)th note in FullscreenOverlay without touching split slots!
                    val unassignedNew = newIds.filter { it !in nextState.slotAssignments.values }
                    if (unassignedNew.isNotEmpty()) {
                        val topNew = unassignedNew.last()
                        for (newId in unassignedNew) {
                            effects.add(
                                WorkspaceEffect.ApplyWindowState(
                                    windowId = newId,
                                    decorated = !nextState.toolbarEnabled,
                                    maximized = true
                                )
                            )
                        }
                        effects.add(WorkspaceEffect.ActivateWindow(topNew, respectDialogs = true))
                        nextState = nextState.copy(
                            activeWindowId = topNew,
                            lastActiveDocumentId = topNew,
                            mruOrder = moveToFront(nextState.mruOrder, topNew),
                            snapState = nextState.snapState.copy(
                                presentation = ForegroundPresentation.FullscreenOverlay(topNew)
                            )
                        )
                    }
                }
            }
        }

        // Closed windows: MRU replacement or graceful degradation
        if (closedIds.isNotEmpty() && nextState.snapState.isSplitModeConfigured && !nextState.showSnapAssistHost) {
            nextState = handleSplitWindowClosures(nextState, closedIds, effects)
        } else if (closedIds.isNotEmpty() && nextState.activeMode == SnapLayoutMode.SINGLE && windows.size == 1) {
            val sole = windows.first().id
            nextState = nextState.copy(
                activeWindowId = sole,
                lastActiveDocumentId = sole,
                snapState = nextState.snapState.copy(
                    slotAssignments = mapOf(0 to sole),
                    presentation = ForegroundPresentation.Single
                )
            )
        }

        // Keep presentation consistent if an external focus event (e.g. from Portal intent)
        // settled onto a slotted vs unassigned window (NO re-snap side effects for silent saves — B16!)
        if (newIds.isEmpty() && closedIds.isEmpty() &&
            reportedActiveId != null && nextState.snapState.isSplitModeConfigured && !nextState.showSnapAssistHost
        ) {
            val nextPresentation = if (reportedActiveId in nextState.slotAssignments.values) {
                ForegroundPresentation.SplitStage
            } else {
                ForegroundPresentation.FullscreenOverlay(reportedActiveId)
            }
            if (nextPresentation != nextState.presentation) {
                nextState = nextState.copy(snapState = nextState.snapState.copy(presentation = nextPresentation))
            }
        }

        if (newIds.isNotEmpty() || closedIds.isNotEmpty() ||
            reportedActiveId != cur.activeWindowId ||
            intent.isModalOrDialogOpen != cur.isModalOrDialogOpen
        ) {
            effects.add(WorkspaceEffect.PersistWorkspaceState)
        }

        return nextState
    }

    private fun handleSplitWindowClosures(
        cur: WorkspaceUiState,
        closedIds: Set<String>,
        effects: MutableList<WorkspaceEffect>
    ): WorkspaceUiState {
        val windows = cur.openWindows
        val currentIds = windows.map { it.id }.toSet()
        if (windows.isEmpty()) {
            return cur.copy(
                showSnapAssistHost = false,
                snapGeometries = emptyList(),
                snapDividers = emptyList(),
                snapState = cur.snapState.copy(
                    activeMode = SnapLayoutMode.SINGLE,
                    activeLayoutId = SnapLayoutMode.SINGLE.id,
                    slotAssignments = emptyMap(),
                    presentation = ForegroundPresentation.Single
                )
            )
        }

        val wasOverlayClosed = (cur.presentation as? ForegroundPresentation.FullscreenOverlay)?.windowId in closedIds
        val config = cur.snapState.activeConfig()
        val requiredSlots = config?.minWindows ?: cur.activeMode.minWindows
        val survivingSlots = cur.slotAssignments.filter { it.value in currentIds }
        val closedSlotIndices = cur.slotAssignments.keys.filter { it !in survivingSlots.keys }.sorted()

        if (windows.size < requiredSlots) {
            val fallbackMode = when {
                windows.size >= 4 && cur.snapState.configs.any { it.id == SnapLayoutMode.GRID_FOUR.id && it.enabled } -> SnapLayoutMode.GRID_FOUR
                windows.size >= 3 && cur.snapState.configs.any { it.id == SnapLayoutMode.SPLIT_THREE.id && it.enabled } -> SnapLayoutMode.SPLIT_THREE
                windows.size >= 2 && cur.snapState.configs.any { it.id == SnapLayoutMode.SPLIT_TWO.id && it.enabled } -> SnapLayoutMode.SPLIT_TWO
                else -> SnapLayoutMode.SINGLE
            }
            val orderedSurviving = survivingSlots.entries.sortedBy { it.key }.map { it.value }.toMutableList()
            for (win in windows) {
                if (win.id !in orderedSurviving) orderedSurviving.add(win.id)
            }
            val newSlots = if (fallbackMode == SnapLayoutMode.SINGLE) {
                mapOf(0 to orderedSurviving.first())
            } else {
                orderedSurviving.take(fallbackMode.minWindows).mapIndexed { idx, id -> idx to id }.toMap()
            }
            val updated = recomputeGeometries(
                cur.copy(
                    snapState = cur.snapState.copy(
                        activeMode = fallbackMode,
                        activeLayoutId = fallbackMode.id,
                        slotAssignments = newSlots,
                        presentation = if (fallbackMode == SnapLayoutMode.SINGLE) {
                            ForegroundPresentation.Single
                        } else {
                            ForegroundPresentation.SplitStage
                        }
                    )
                )
            )
            effects.add(
                WorkspaceEffect.ApplyOpenboxConfig(
                    snapLayoutActive = fallbackMode != SnapLayoutMode.SINGLE,
                    toolbarEnabled = updated.toolbarEnabled,
                    viewportWidth = updated.viewportWidth,
                    viewportHeight = updated.viewportHeight
                )
            )
            if (fallbackMode == SnapLayoutMode.SINGLE) {
                val target = updated.activeWindowId?.takeIf { it in currentIds } ?: orderedSurviving.first()
                for (w in windows) {
                    effects.add(WorkspaceEffect.ApplyWindowState(w.id, decorated = !updated.toolbarEnabled, maximized = true))
                }
                effects.add(WorkspaceEffect.ActivateWindow(target, respectDialogs = true))
            } else {
                val res = computeCurrentAssignments(updated)
                for (a in res.snapAssignments) {
                    effects.add(WorkspaceEffect.ApplyWindowState(a.windowId, decorated = false, maximized = false, rect = a))
                }
                if (res.snapAssignments.isNotEmpty()) {
                    effects.add(
                        WorkspaceEffect.ApplyBatch(
                            assignments = res.snapAssignments,
                            raise = true,
                            unmaximize = true,
                            focusWindowId = resolvePreferredFocusInBatch(updated, res.snapAssignments)
                        )
                    )
                }
            }
            return updated
        }

        // Case 2: Enough windows remain -> if a slotted window closed, replace with MRU unassigned window
        if (closedSlotIndices.isNotEmpty()) {
            val assignedIds = survivingSlots.values.toMutableSet()
            val candidates = windows
                .filter { it.id !in assignedIds }
                .sortedBy { w ->
                    val idx = cur.mruOrder.indexOf(w.id)
                    if (idx >= 0) idx else Int.MAX_VALUE
                }
            val nextSlots = survivingSlots.toMutableMap()
            var candidateIdx = 0
            val promotedIds = mutableSetOf<String>()
            for (slotIdx in closedSlotIndices) {
                if (candidateIdx < candidates.size) {
                    val replacement = candidates[candidateIdx++]
                    nextSlots[slotIdx] = replacement.id
                    assignedIds.add(replacement.id)
                    promotedIds.add(replacement.id)
                }
            }
            val curOverlay = cur.presentation as? ForegroundPresentation.FullscreenOverlay
            val overlayStillActive = curOverlay != null &&
                curOverlay.windowId in currentIds &&
                curOverlay.windowId !in promotedIds
            val nextPresentation = if (overlayStillActive) {
                curOverlay
            } else {
                ForegroundPresentation.SplitStage
            }
            val updated = recomputeGeometries(
                cur.copy(
                    snapState = cur.snapState.copy(
                        slotAssignments = nextSlots,
                        presentation = nextPresentation
                    )
                )
            )
            val res = computeCurrentAssignments(updated)
            for (promoted in promotedIds) {
                val rect = res.snapAssignments.find { it.windowId == promoted }
                effects.add(WorkspaceEffect.ApplyWindowState(promoted, decorated = false, maximized = false, rect = rect))
            }
            if (res.snapAssignments.isNotEmpty()) {
                val raiseBatch = nextPresentation == ForegroundPresentation.SplitStage
                effects.add(
                    WorkspaceEffect.ApplyBatch(
                        assignments = res.snapAssignments,
                        raise = raiseBatch,
                        unmaximize = true,
                        focusWindowId = if (raiseBatch) resolvePreferredFocusInBatch(updated, res.snapAssignments) else null
                    )
                )
            }
            return updated
        }

        // Case 3: An unassigned overlay window closed -> reveal SplitStage intact
        if (wasOverlayClosed) {
            val updated = cur.copy(
                snapState = cur.snapState.copy(presentation = ForegroundPresentation.SplitStage)
            )
            val res = computeCurrentAssignments(updated)
            if (res.snapAssignments.isNotEmpty()) {
                effects.add(
                    WorkspaceEffect.ApplyBatch(
                        assignments = res.snapAssignments,
                        raise = true,
                        unmaximize = true,
                        focusWindowId = resolvePreferredFocusInBatch(updated, res.snapAssignments)
                    )
                )
            }
            return updated
        }

        return cur
    }

    private fun handleSelectSnapMode(
        cur: WorkspaceUiState,
        intent: WorkspaceIntent.SelectSnapMode,
        effects: MutableList<WorkspaceEffect>
    ): WorkspaceUiState {
        val mode = intent.mode
        val mirrored = intent.mirrored ?: cur.isMirrored
        val layoutId = if (mode == SnapLayoutMode.SINGLE || mode == SnapLayoutMode.UNLOCKED) {
            mode.id
        } else {
            intent.layoutId
        }

        val isSnapActive = mode != SnapLayoutMode.SINGLE
        effects.add(
            WorkspaceEffect.ApplyOpenboxConfig(
                snapLayoutActive = isSnapActive,
                toolbarEnabled = cur.toolbarEnabled,
                viewportWidth = cur.viewportWidth,
                viewportHeight = cur.viewportHeight
            )
        )

        return when (mode) {
            SnapLayoutMode.UNLOCKED -> {
                val updated = cur.copy(
                    showSnapAssistHost = false,
                    activeConfiguringSlot = null,
                    snapGeometries = emptyList(),
                    snapDividers = emptyList(),
                    snapState = cur.snapState.copy(
                        activeMode = SnapLayoutMode.UNLOCKED,
                        activeLayoutId = SnapLayoutMode.UNLOCKED.id,
                        isMirrored = false,
                        slotAssignments = emptyMap(),
                        presentation = ForegroundPresentation.UnlockedDesktop
                    )
                )
                updated.openWindows.forEachIndexed { idx, win ->
                    val rect = cascadeRect(updated.viewportWidth, updated.viewportHeight, idx)
                    effects.add(
                        WorkspaceEffect.ApplyWindowState(
                            windowId = win.id,
                            decorated = true,
                            maximized = false,
                            rect = rect?.let { ProcessSupervisor.WindowSnapAssignment(win.id, it.x, it.y, it.width, it.height) }
                        )
                    )
                }
                effects.add(WorkspaceEffect.PersistWorkspaceState)
                updated
            }

            SnapLayoutMode.SINGLE -> {
                val activeId = cur.activeWindowId?.takeIf { id -> cur.openWindows.any { it.id == id } }
                    ?: cur.openWindows.find { it.isActive }?.id
                    ?: cur.openWindows.firstOrNull()?.id
                val updated = cur.copy(
                    showSnapAssistHost = false,
                    activeConfiguringSlot = null,
                    snapGeometries = emptyList(),
                    snapDividers = emptyList(),
                    snapState = cur.snapState.copy(
                        activeMode = SnapLayoutMode.SINGLE,
                        activeLayoutId = SnapLayoutMode.SINGLE.id,
                        isMirrored = false,
                        slotAssignments = if (activeId != null) mapOf(0 to activeId) else emptyMap(),
                        presentation = ForegroundPresentation.Single
                    )
                )
                updated.openWindows.forEach { win ->
                    effects.add(
                        WorkspaceEffect.ApplyWindowState(
                            windowId = win.id,
                            decorated = !updated.toolbarEnabled,
                            maximized = true
                        )
                    )
                }
                if (activeId != null) {
                    effects.add(WorkspaceEffect.ActivateWindow(activeId, respectDialogs = true))
                }
                effects.add(WorkspaceEffect.PersistWorkspaceState)
                updated
            }

            SnapLayoutMode.SPLIT_TWO,
            SnapLayoutMode.SPLIT_THREE,
            SnapLayoutMode.GRID_FOUR -> {
                val config = cur.snapState.configs.find { it.id == layoutId }
                    ?: cur.snapState.configs.find { it.id == mode.id }
                val minWins = config?.minWindows ?: mode.minWindows
                val showPicker = intent.configureIfMultiWindow && cur.openWindows.size >= minWins

                // Defer stripping window decorations until user confirms slot selection (B20)!
                val nextSnap = cur.snapState.copy(
                    activeMode = mode,
                    activeLayoutId = config?.id ?: mode.id,
                    isMirrored = mirrored,
                    slotAssignments = if (showPicker) emptyMap() else cur.slotAssignments,
                    presentation = if (showPicker) cur.presentation else ForegroundPresentation.SplitStage
                )
                val updated = recomputeGeometries(
                    cur.copy(
                        showSnapAssistHost = showPicker,
                        activeConfiguringSlot = null,
                        snapState = nextSnap
                    )
                )

                if (!showPicker && updated.viewportWidth > 0 && updated.viewportHeight > 0) {
                    val res = computeCurrentAssignments(updated)
                    val finalized = updated.copy(
                        snapState = updated.snapState.copy(
                            slotAssignments = res.slotAssignments,
                            presentation = ForegroundPresentation.SplitStage
                        )
                    )
                    for (a in res.snapAssignments) {
                        effects.add(WorkspaceEffect.ApplyWindowState(a.windowId, decorated = false, maximized = false, rect = a))
                    }
                    if (res.snapAssignments.isNotEmpty()) {
                        effects.add(
                            WorkspaceEffect.ApplyBatch(
                                assignments = res.snapAssignments,
                                raise = true,
                                unmaximize = true,
                                focusWindowId = resolvePreferredFocusInBatch(finalized, res.snapAssignments)
                            )
                        )
                    }
                    effects.add(WorkspaceEffect.PersistWorkspaceState)
                    finalized
                } else {
                    updated
                }
            }
        }
    }

    private fun handleSelectSlotWindow(
        cur: WorkspaceUiState,
        slotIndex: Int,
        windowId: String,
        effects: MutableList<WorkspaceEffect>
    ): WorkspaceUiState {
        val totalSlots = cur.snapGeometries.size.takeIf { it > 0 } ?: cur.activeMode.minWindows
        val nextSlots = cur.slotAssignments.filterValues { it != windowId }.toMutableMap()
        nextSlots[slotIndex] = windowId

        if (cur.openWindows.size == totalSlots) {
            val unassignedSlots = (0 until totalSlots).filter { nextSlots[it].isNullOrBlank() }
            if (unassignedSlots.size == 1) {
                val assignedIds = nextSlots.values.toSet()
                val remaining = cur.openWindows.firstOrNull { it.id !in assignedIds }
                if (remaining != null) {
                    nextSlots[unassignedSlots.first()] = remaining.id
                }
            }
        }

        val allAssigned = (0 until totalSlots).all { !nextSlots[it].isNullOrBlank() }
        if (!allAssigned) {
            return cur.copy(
                snapState = cur.snapState.copy(slotAssignments = nextSlots)
            )
        }

        val finalized = recomputeGeometries(
            cur.copy(
                showSnapAssistHost = false,
                activeConfiguringSlot = null,
                snapState = cur.snapState.copy(
                    slotAssignments = nextSlots,
                    presentation = ForegroundPresentation.SplitStage
                )
            )
        )
        val res = computeCurrentAssignments(finalized)
        for (a in res.snapAssignments) {
            effects.add(WorkspaceEffect.ApplyWindowState(a.windowId, decorated = false, maximized = false, rect = a))
        }
        if (res.snapAssignments.isNotEmpty()) {
            effects.add(
                WorkspaceEffect.ApplyBatch(
                    assignments = res.snapAssignments,
                    raise = true,
                    unmaximize = true,
                    focusWindowId = resolvePreferredFocusInBatch(finalized, res.snapAssignments)
                )
            )
        }
        effects.add(WorkspaceEffect.CapturePreview(windowId = null, isSplitStage = true))
        effects.add(WorkspaceEffect.PersistWorkspaceState)
        return finalized
    }

    private fun handleQuickSwitch(
        cur: WorkspaceUiState,
        forward: Boolean,
        effects: MutableList<WorkspaceEffect>
    ): WorkspaceUiState {
        val windows = cur.openWindows
        if (windows.size <= 1) return cur

        val now = clockMs()
        val pendingId = cur.pendingSwitchTargetId?.takeIf { now < cur.pendingSwitchExpiresAtMs }
        // Preserve last active document window when a dialog is open (B21)
        val anchorId = pendingId
            ?: cur.lastActiveDocumentId?.takeIf { id -> windows.any { it.id == id } }
            ?: windows.find { it.isActive }?.id
            ?: windows.first().id

        val currentIdx = windows.indexOfFirst { it.id == anchorId }.coerceAtLeast(0)
        val delta = if (forward) 1 else -1
        val nextIdx = ((currentIdx + delta) % windows.size + windows.size) % windows.size
        val targetWin = windows[nextIdx]
        if (targetWin.id == anchorId) return cur

        return handleSelectWindow(
            cur = cur,
            targetWindowId = targetWin.id,
            allowTransition = true,
            explicitForward = forward,
            effects = effects
        )
    }

    private fun handleSelectWindow(
        cur: WorkspaceUiState,
        targetWindowId: String,
        allowTransition: Boolean,
        explicitForward: Boolean?,
        effects: MutableList<WorkspaceEffect>
    ): WorkspaceUiState {
        val windows = cur.openWindows
        val targetWin = windows.find { it.id == targetWindowId } ?: return cur
        val now = clockMs()
        val anchorId = cur.pendingSwitchTargetId?.takeIf { now < cur.pendingSwitchExpiresAtMs }
            ?: cur.activeWindowId?.takeIf { id -> windows.any { it.id == id } }
            ?: cur.lastActiveDocumentId?.takeIf { id -> windows.any { it.id == id } }

        if (targetWin.id == anchorId && !cur.showWindowSwitcherGallery) {
            return cur
        }

        val currentIdx = windows.indexOfFirst { it.id == anchorId }.coerceAtLeast(0)
        val targetIdx = windows.indexOfFirst { it.id == targetWin.id }.coerceAtLeast(0)
        val isForward = explicitForward ?: (targetIdx >= currentIdx)
        val isRapid = cur.lastTitleSwitchMs > 0L && (now - cur.lastTitleSwitchMs) < RAPID_SWITCH_THRESHOLD_MS

        val baseUpdated = cur.copy(
            showWindowSwitcherGallery = false,
            activeWindowId = targetWin.id,
            lastActiveDocumentId = targetWin.id,
            pendingSwitchTargetId = targetWin.id,
            pendingSwitchExpiresAtMs = now + PENDING_SWITCH_TTL_MS,
            lastSwitchDirectionForward = isForward,
            isRapidTitleSwitch = isRapid,
            lastTitleSwitchMs = now,
            mruOrder = moveToFront(cur.mruOrder, targetWin.id)
        )

        if (cur.snapState.isSplitModeConfigured) {
            val isTargetSlotted = targetWin.id in cur.slotAssignments.values
            val wasSplitStage = cur.presentation == ForegroundPresentation.SplitStage

            return if (isTargetSlotted) {
                val updated = baseUpdated.copy(
                    snapState = baseUpdated.snapState.copy(presentation = ForegroundPresentation.SplitStage)
                )
                if (!wasSplitStage) {
                    // Coming back from FullscreenOverlay -> restore entire SplitStage in one atomic batch!
                    val res = computeCurrentAssignments(updated)
                    if (res.snapAssignments.isNotEmpty()) {
                        effects.add(
                            WorkspaceEffect.ApplyBatch(
                                assignments = res.snapAssignments,
                                raise = true,
                                unmaximize = true,
                                focusWindowId = targetWin.id
                            )
                        )
                    } else {
                        effects.add(WorkspaceEffect.ActivateWindow(targetWin.id, respectDialogs = true))
                    }
                } else {
                    // Already inside SplitStage -> just focus without redundant re-snap (B11)!
                    effects.add(WorkspaceEffect.ActivateWindow(targetWin.id, respectDialogs = true))
                }
                effects.add(WorkspaceEffect.PersistWorkspaceState)
                updated
            } else {
                // Switching to an unassigned window -> FullscreenOverlay
                val nextSeq = cur.transition.sequence + 1
                val shouldAnimate = allowTransition && targetWin.id != anchorId
                effects.add(
                    WorkspaceEffect.ApplyWindowState(
                        windowId = targetWin.id,
                        decorated = !updatedToolbarEnabled(cur),
                        maximized = true
                    )
                )
                effects.add(WorkspaceEffect.ActivateWindow(targetWin.id, respectDialogs = true))
                effects.add(WorkspaceEffect.PersistWorkspaceState)
                baseUpdated.copy(
                    snapState = baseUpdated.snapState.copy(
                        presentation = ForegroundPresentation.FullscreenOverlay(targetWin.id)
                    ),
                    transition = if (shouldAnimate) {
                        TransitionState(
                            isActive = true,
                            sequence = nextSeq,
                            completedSequence = cur.transition.completedSequence,
                            outgoingWindowId = cur.transition.incomingWindowId ?: anchorId,
                            incomingWindowId = targetWin.id,
                            isForward = isForward
                        )
                    } else {
                        cur.transition
                    }
                )
            }
        }

        // SINGLE or UNLOCKED mode
        val shouldAnimate = allowTransition &&
            cur.activeMode == SnapLayoutMode.SINGLE &&
            FloatingToolbarUtils.shouldPlaySlideAnimation(targetWin.id, anchorId)
        val nextSeq = if (shouldAnimate) cur.transition.sequence + 1 else cur.transition.sequence

        effects.add(WorkspaceEffect.ActivateWindow(targetWin.id, respectDialogs = true))
        effects.add(WorkspaceEffect.PersistWorkspaceState)

        return baseUpdated.copy(
            transition = if (shouldAnimate) {
                TransitionState(
                    isActive = true,
                    sequence = nextSeq,
                    completedSequence = cur.transition.completedSequence,
                    outgoingWindowId = cur.transition.incomingWindowId ?: anchorId,
                    incomingWindowId = targetWin.id,
                    isForward = isForward
                )
            } else {
                cur.transition
            }
        )
    }

    private fun updatedToolbarEnabled(cur: WorkspaceUiState): Boolean = cur.toolbarEnabled

    private fun recomputeGeometries(cur: WorkspaceUiState): WorkspaceUiState {
        if (!cur.snapState.isSplitModeConfigured || cur.viewportWidth <= 0 || cur.viewportHeight <= 0) {
            return cur.copy(snapGeometries = emptyList(), snapDividers = emptyList())
        }
        val config = cur.snapState.activeConfig() ?: return cur
        val variant = SnapGeometryEngine.getActiveVariant(config, cur.isMirrored, cur.viewportWidth, cur.viewportHeight)
        return cur.copy(
            snapGeometries = SnapGeometryEngine.calculateGeometries(variant, cur.dividerRatios, cur.viewportWidth, cur.viewportHeight),
            snapDividers = SnapGeometryEngine.calculateDividerGeometries(variant, cur.dividerRatios, cur.viewportWidth, cur.viewportHeight)
        )
    }

    private fun computeCurrentAssignments(cur: WorkspaceUiState): SnapGeometryEngine.PureAssignmentResult {
        return SnapGeometryEngine.computeAssignmentsPure(
            mode = cur.activeMode,
            config = cur.snapState.activeConfig(),
            isMirrored = cur.isMirrored,
            dividerRatios = cur.dividerRatios,
            existingAssignments = cur.slotAssignments,
            viewportWidth = cur.viewportWidth,
            viewportHeight = cur.viewportHeight,
            openWindows = cur.openWindows
        )
    }

    private fun resolvePreferredFocusInBatch(
        state: WorkspaceUiState,
        batch: List<ProcessSupervisor.WindowSnapAssignment>
    ): String? {
        val active = state.activeWindowId
        return if (active != null && batch.any { it.windowId == active }) {
            active
        } else {
            batch.firstOrNull()?.windowId
        }
    }

    private fun moveToFront(list: List<String>, id: String): List<String> =
        listOf(id) + list.filterNot { it == id }

    /**
     * Computes a safe cascaded free-floating rectangle inside the viewport for `UNLOCKED` mode
     * so window titlebars are never pushed off-screen (B20).
     */
    private fun cascadeRect(vpW: Int, vpH: Int, index: Int): WindowSlotGeometry? {
        if (vpW <= 0 || vpH <= 0) return null
        val w = (vpW * 0.72f).toInt().coerceAtLeast(320.coerceAtMost(vpW))
        val h = (vpH * 0.72f).toInt().coerceAtLeast(240.coerceAtMost(vpH))
        val step = (index % 5) * 40
        val maxOffsetX = (vpW - w).coerceAtLeast(0)
        val maxOffsetY = (vpH - h).coerceAtLeast(0)
        val x = (24 + step).coerceIn(0, maxOffsetX)
        val y = (48 + step).coerceIn(0, maxOffsetY)
        return WindowSlotGeometry(slotIndex = 0, x = x, y = y, width = w, height = h)
    }

    companion object {
        const val PENDING_SWITCH_TTL_MS = 600L
        const val RAPID_SWITCH_THRESHOLD_MS = 320L
    }
}
