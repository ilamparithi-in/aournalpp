package dev.ilamparithi.aournalpp.ui.canvas

import dev.ilamparithi.aournalpp.runtime.WindowManagerGateway
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/**
 * Single-lane IO executor for all X11 / Openbox window-management side effects.
 *
 * Guarantees:
 * - Zero X11 / Openbox / `rc.xml` calls ever execute on the Android Main thread (B28).
 * - Rapid divider drags are frame-coalesced (`<= 60 Hz`) with guaranteed final flush.
 * - Rapid Openbox config updates are latest-wins coalesced behind [WindowManagerGateway.updateOpenboxConfig].
 */
class X11CommandExecutor @JvmOverloads constructor(
    private val gateway: WindowManagerGateway,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val onCapturePreview: (windowId: String?, isSplitStage: Boolean) -> Unit = { _, _ -> },
    private val onPersistWorkspaceState: () -> Unit = {}
) {
    private val commandQueue = Channel<WorkspaceWindowCoordinator.WorkspaceEffect>(capacity = Channel.UNLIMITED)
    private val pendingOpenboxConfig = MutableStateFlow<WorkspaceWindowCoordinator.WorkspaceEffect.ApplyOpenboxConfig?>(null)
    private val pendingCoalescedBatch = MutableStateFlow<WorkspaceWindowCoordinator.WorkspaceEffect.ApplyBatch?>(null)

    private var commandJob: Job? = null
    private var openboxJob: Job? = null
    private var coalescedBatchJob: Job? = null

    fun start() {
        if (commandJob != null) return

        openboxJob = scope.launch(ioDispatcher) {
            pendingOpenboxConfig.collectLatest { cfg ->
                if (cfg != null) {
                    gateway.updateOpenboxConfig(
                        snapLayoutActive = cfg.snapLayoutActive,
                        toolbarEnabled = cfg.toolbarEnabled,
                        viewportWidth = cfg.viewportWidth,
                        viewportHeight = cfg.viewportHeight
                    )
                }
            }
        }

        coalescedBatchJob = scope.launch(ioDispatcher) {
            pendingCoalescedBatch.collectLatest { batch ->
                if (batch != null) {
                    gateway.applyBatch(
                        batch = batch.assignments,
                        raise = batch.raise,
                        unmaximize = batch.unmaximize,
                        focusWindowId = batch.focusWindowId
                    )
                    delay(16.milliseconds) // Cap continuous drag updates at ~60 Hz
                }
            }
        }

        commandJob = scope.launch(ioDispatcher) {
            for (effect in commandQueue) {
                executeEffect(effect)
            }
        }
    }

    fun submit(effects: List<WorkspaceWindowCoordinator.WorkspaceEffect>) {
        for (effect in effects) {
            submit(effect)
        }
    }

    fun submit(effect: WorkspaceWindowCoordinator.WorkspaceEffect) {
        when (effect) {
            is WorkspaceWindowCoordinator.WorkspaceEffect.ApplyOpenboxConfig -> {
                pendingOpenboxConfig.value = effect
            }
            is WorkspaceWindowCoordinator.WorkspaceEffect.ApplyBatch -> {
                if (effect.coalesceKey != null) {
                    pendingCoalescedBatch.value = effect
                } else {
                    // Flush any pending drag frame before executing an ordered non-coalesced command
                    pendingCoalescedBatch.value = null
                    commandQueue.trySend(effect)
                }
            }
            else -> commandQueue.trySend(effect)
        }
    }

    private fun executeEffect(effect: WorkspaceWindowCoordinator.WorkspaceEffect) {
        when (effect) {
            is WorkspaceWindowCoordinator.WorkspaceEffect.ApplyOpenboxConfig -> Unit
            is WorkspaceWindowCoordinator.WorkspaceEffect.ApplyBatch -> {
                gateway.applyBatch(
                    batch = effect.assignments,
                    raise = effect.raise,
                    unmaximize = effect.unmaximize,
                    focusWindowId = effect.focusWindowId
                )
            }
            is WorkspaceWindowCoordinator.WorkspaceEffect.ApplyWindowState -> {
                gateway.applyWindowState(
                    windowId = effect.windowId,
                    decorated = effect.decorated,
                    maximized = effect.maximized,
                    rect = effect.rect
                )
            }
            is WorkspaceWindowCoordinator.WorkspaceEffect.ActivateWindow -> {
                gateway.activateWindow(effect.windowId, respectDialogs = effect.respectDialogs)
            }
            is WorkspaceWindowCoordinator.WorkspaceEffect.CloseWindow -> {
                gateway.closeWindow(effect.windowId)
            }
            is WorkspaceWindowCoordinator.WorkspaceEffect.CapturePreview -> {
                onCapturePreview(effect.windowId, effect.isSplitStage)
            }
            WorkspaceWindowCoordinator.WorkspaceEffect.PersistWorkspaceState -> {
                onPersistWorkspaceState()
            }
        }
    }

    fun stop() {
        commandJob?.cancel()
        openboxJob?.cancel()
        coalescedBatchJob?.cancel()
        commandJob = null
        openboxJob = null
        coalescedBatchJob = null
    }
}
