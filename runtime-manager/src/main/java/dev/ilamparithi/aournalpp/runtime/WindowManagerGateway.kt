package dev.ilamparithi.aournalpp.runtime

import kotlinx.coroutines.flow.StateFlow

/**
 * Decoupled window-management gateway interface (ADR 0018).
 *
 * Allows coordinator/executor logic to be tested deterministically on the Host JVM
 * without spawning X11, Openbox, or `xopp-title-watcher` processes.
 */
interface WindowManagerGateway {
    val openWindows: StateFlow<List<ProcessSupervisor.X11WindowInfo>>
    val activeWindowId: StateFlow<String?>
    val lastActiveDocumentId: StateFlow<String?>
    val isModalOrDialogOpen: StateFlow<Boolean>
    val activePromptTitle: StateFlow<String?>
    val documentTitle: StateFlow<String?>

    fun applyBatch(
        batch: List<ProcessSupervisor.WindowSnapAssignment>,
        raise: Boolean,
        unmaximize: Boolean,
        focusWindowId: String?
    ): Boolean

    fun applyWindowState(
        windowId: String,
        decorated: Boolean,
        maximized: Boolean,
        rect: ProcessSupervisor.WindowSnapAssignment? = null
    ): Boolean

    fun activateWindow(windowId: String, respectDialogs: Boolean = true): Boolean

    fun closeWindow(windowId: String): Boolean

    suspend fun updateOpenboxConfig(
        snapLayoutActive: Boolean,
        toolbarEnabled: Boolean,
        viewportWidth: Int,
        viewportHeight: Int
    )
}
