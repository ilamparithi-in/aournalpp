package dev.ilamparithi.aournalpp.runtime

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration.Companion.milliseconds
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

class ProcessSupervisor(val env: LinuxEnvironment) : WindowManagerGateway {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val activeProcesses = CopyOnWriteArrayList<Process>()
    private val isTerminatingAll = java.util.concurrent.atomic.AtomicBoolean(false)
    private val recentOutputTail = java.util.concurrent.ConcurrentLinkedQueue<String>()

    var onNativeProcessCrashListener: ((binaryName: String, exitCode: Int, outputTail: List<String>) -> Unit)? = null
    var onOutputLineListener: ((tag: String, line: String) -> Unit)? = null

    fun startKioskWindowManager(): Process? {
        val openboxFile = env.resolveExecutable("openbox")
        val matchboxFile = env.resolveExecutable("matchbox-window-manager")
        val wmFile = when {
            openboxFile.exists() && openboxFile.canExecute() -> openboxFile
            matchboxFile.exists() && matchboxFile.canExecute() -> matchboxFile
            else -> null
        }
        if (wmFile == null) {
            Log.w("ProcessSupervisor", "No window manager found in ${env.nativeLibDir.absolutePath} or ${env.binDir.absolutePath}, skipping WM startup")
            return null
        }
        val command = if (wmFile.name.contains("openbox")) {
            listOf(wmFile.absolutePath, "--sm-disable")
        } else {
            listOf(wmFile.absolutePath, "-use_titlebar", "no", "-use_cursor", "no")
        }
        val tag = if (wmFile.name.contains("matchbox")) "NativeProcess:MatchboxWM" else "NativeProcess:WindowManager"
        Log.i("ProcessSupervisor", "Starting WM with command: $command (tag=$tag)")
        isTerminatingAll.set(false)
        val process = ProcessBuilder(command)
            .directory(env.homeDir)
            .redirectErrorStream(true)
            .apply { environment().putAll(env.getEnvMap()) }
            .start()
            
        activeProcesses.add(process)
        monitorProcessOutput(process, tag)
        return process
    }

    private val _documentTitle = MutableStateFlow<String?>(null)
    override val documentTitle: StateFlow<String?> = _documentTitle

    private val _isModalOrDialogOpen = MutableStateFlow(false)
    override val isModalOrDialogOpen: StateFlow<Boolean> = _isModalOrDialogOpen

    private val _activePromptTitle = MutableStateFlow<String?>(null)
    override val activePromptTitle: StateFlow<String?> = _activePromptTitle

    private val _activeWindowId = MutableStateFlow<String?>(null)
    override val activeWindowId: StateFlow<String?> = _activeWindowId

    private val _lastActiveDocumentId = MutableStateFlow<String?>(null)
    override val lastActiveDocumentId: StateFlow<String?> = _lastActiveDocumentId

    private val _openWindows = MutableStateFlow<List<X11WindowInfo>>(emptyList())
    override val openWindows: StateFlow<List<X11WindowInfo>> = _openWindows

    @Volatile
    private var titleWatcherJob: kotlinx.coroutines.Job? = null

    private data class PendingActivation(
        val windowId: String,
        val seq: Long,
        val deadlineMs: Long
    )

    private val activationSeq = AtomicLong(0L)
    private val pendingActivation = AtomicReference<PendingActivation?>(null)
    private val openboxConfigMutex = Mutex()
    private val watcherIoLock = Any()

    @Volatile
    private var watcherProtocolV2Active = false
    @Volatile
    private var watcherBinaryOut: BufferedOutputStream? = null
    @Volatile
    private var watcherProcessRef: Process? = null

    private val xournalProcesses = CopyOnWriteArrayList<Process>()
    private var onXournalExitListener: (() -> Unit)? = null
    private var onSingleProcessExitListener: ((remainingCount: Int) -> Unit)? = null

    fun setOnXournalExitListener(listener: (() -> Unit)?) {
        onXournalExitListener = listener
    }

    fun setOnSingleProcessExitListener(listener: ((remainingCount: Int) -> Unit)?) {
        onSingleProcessExitListener = listener
    }

    fun isXournalRunning(): Boolean {
        return xournalProcesses.any { it.isAlive }
    }

    fun getActiveXournalCount(): Int {
        return xournalProcesses.count { it.isAlive }
    }

    fun startXournal(targetFilePath: String? = null): Process? {
        val xournalFile = env.resolveExecutable("xournalpp")
        if (!xournalFile.exists() || !xournalFile.canExecute()) {
            Log.e("ProcessSupervisor", "xournalpp not found at ${xournalFile.absolutePath}")
            return null
        }
        val command = mutableListOf(xournalFile.absolutePath)
        if (targetFilePath != null) {
            command.add(targetFilePath)
        }
        
        isTerminatingAll.set(false)
        val process = ProcessBuilder(command)
            .directory(env.homeDir)
            .redirectErrorStream(true)
            .apply { environment().putAll(env.getEnvMap()) }
            .start()
            
        xournalProcesses.add(process)
        activeProcesses.add(process)
        monitorProcessOutput(process, "NativeProcess:Xournalpp")

        scope.launch {
            try {
                val exitCode = process.waitFor()
                val wasTerminatedIntentionally = isTerminatingAll.get()
                if (exitCode != 0 && !wasTerminatedIntentionally) {
                    Log.w("ProcessSupervisor", "A Xournal++ process instance terminated abnormally with exit code $exitCode")
                    onNativeProcessCrashListener?.invoke("xournalpp", exitCode, recentOutputTail.toList())
                } else {
                    Log.i("ProcessSupervisor", "A Xournal++ process instance terminated cleanly.")
                }
                xournalProcesses.remove(process)
                val remaining = xournalProcesses.count { it.isAlive }
                onSingleProcessExitListener?.invoke(remaining)
                if (remaining == 0) {
                    Log.i("ProcessSupervisor", "All Xournal++ process instances terminated.")
                    onXournalExitListener?.invoke()
                }
            } catch (e: Exception) {
                // Ignore
            }
        }

        return process
    }

    fun getVisibleXournalWindowIds(): List<String> {
        val watcherFile = env.resolveExecutable("xopp-title-watcher")
        if (watcherFile.exists() && watcherFile.canExecute()) {
            val (code, out) = runBinary(listOf(watcherFile.absolutePath, "--list-windows"))
            if (code == 0 && out.isNotBlank()) {
                return out.trim().lines().map { it.trim() }.filter { it.isNotEmpty() }
            }
        }
        val xdotoolBin = env.resolveExecutable("xdotool")
        if (!xdotoolBin.exists() || !xdotoolBin.canExecute()) return emptyList()

        val (code, out) = runBinary(listOf(xdotoolBin.absolutePath, "search", "--onlyvisible", "--class", "xournal"))
        if (code == 0 && out.isNotBlank()) {
            return out.trim().lines().map { it.trim() }.filter { it.isNotEmpty() }
        }
        return emptyList()
    }

    fun getVisibleXournalDialogWindowIds(): List<String> {
        val watcherFile = env.resolveExecutable("xopp-title-watcher")
        if (watcherFile.exists() && watcherFile.canExecute()) {
            val (code, out) = runBinary(listOf(watcherFile.absolutePath, "--list-dialogs"))
            if (code == 0 && out.isNotBlank()) {
                return out.trim().lines().map { it.trim() }.filter { it.isNotEmpty() }
            }
            if (code == 1) {
                // Exit code 1 indicates cleanly verified 0 dialogs
                return emptyList()
            }
        }
        // Fallback to xdotool if watcher binary is missing
        val xdotoolBin = env.resolveExecutable("xdotool")
        if (!xdotoolBin.exists() || !xdotoolBin.canExecute()) return emptyList()
        val (code, out) = runBinary(listOf(xdotoolBin.absolutePath, "search", "--onlyvisible", "--class", "xournal"))
        if (code == 0 && out.isNotBlank()) {
            val wins = out.trim().lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (wins.size > 1) {
                return wins.drop(1)
            }
        }
        return emptyList()
    }

    data class WindowSnapAssignment(
        val windowId: String,
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int
    ) : java.io.Serializable

    @Volatile
    private var watcherStdinWriter: java.io.BufferedWriter? = null

    private fun clearWatcherStreams(brokenProcess: Process? = null) {
        synchronized(watcherIoLock) {
            try { watcherStdinWriter?.close() } catch (_: Exception) {}
            try { watcherBinaryOut?.close() } catch (_: Exception) {}
            watcherStdinWriter = null
            watcherBinaryOut = null
            watcherProtocolV2Active = false
        }
        if (brokenProcess != null && brokenProcess === watcherProcessRef) {
            try { brokenProcess.destroy() } catch (_: Exception) {}
        }
    }

    private fun sendWatcherBinaryFrame(frame: ByteArray): Boolean {
        synchronized(watcherIoLock) {
            if (!watcherProtocolV2Active) return false
            val out = watcherBinaryOut ?: return false
            return try {
                out.write(frame)
                out.flush()
                true
            } catch (e: Exception) {
                Log.w("ProcessSupervisor", "Binary watcher pipe failed; clearing writer for restart", e)
                val proc = watcherProcessRef
                try { out.close() } catch (_: Exception) {}
                watcherBinaryOut = null
                watcherStdinWriter = null
                watcherProtocolV2Active = false
                try { proc?.destroy() } catch (_: Exception) {}
                false
            }
        }
    }

    fun sendWatcherCommand(command: String): Boolean {
        synchronized(watcherIoLock) {
            if (watcherProtocolV2Active) return false
            val writer = watcherStdinWriter
            if (writer != null) {
                try {
                    writer.write(command)
                    writer.newLine()
                    writer.flush()
                    return true
                } catch (e: Exception) {
                    Log.w("ProcessSupervisor", "Failed to send command to watcher; clearing writer for restart: $command", e)
                    val proc = watcherProcessRef
                    try { writer.close() } catch (_: Exception) {}
                    watcherStdinWriter = null
                    try { proc?.destroy() } catch (_: Exception) {}
                }
            }
        }
        return false
    }

    override fun applyBatch(
        batch: List<WindowSnapAssignment>,
        raise: Boolean,
        unmaximize: Boolean,
        focusWindowId: String?
    ): Boolean {
        if (batch.isEmpty()) return true
        if (watcherProtocolV2Active) {
            val frame = BinaryWindowWatcherCodec.encodeSnapBatch(
                batch = batch,
                raise = raise,
                unmaximize = unmaximize,
                focusWindowId = focusWindowId
            )
            if (sendWatcherBinaryFrame(frame)) {
                return true
            }
        }
        return snapWindowsBatch(batch).also { ok ->
            if (ok && !focusWindowId.isNullOrBlank()) {
                activateWindow(focusWindowId)
            }
        }
    }

    override fun applyWindowState(
        windowId: String,
        decorated: Boolean,
        maximized: Boolean,
        rect: WindowSnapAssignment?
    ): Boolean {
        if (watcherProtocolV2Active) {
            val mode = when {
                maximized -> BinaryWindowWatcherCodec.STATE_MODE_MAXIMIZED
                rect != null -> BinaryWindowWatcherCodec.STATE_MODE_RECT
                else -> BinaryWindowWatcherCodec.STATE_MODE_FREE
            }
            val frame = BinaryWindowWatcherCodec.encodeApplyWindowState(
                windowId = windowId,
                decorated = decorated,
                mode = mode,
                x = rect?.x ?: 0,
                y = rect?.y ?: 0,
                width = rect?.width ?: 0,
                height = rect?.height ?: 0
            )
            if (sendWatcherBinaryFrame(frame)) {
                return true
            }
        }
        val dOk = setWindowDecorations(windowId, decorated)
        val gOk = when {
            maximized -> setWindowMaximized(windowId, true)
            rect != null -> snapWindowsBatch(listOf(rect))
            else -> setWindowMaximized(windowId, false)
        }
        return dOk || gOk
    }

    fun snapWindowsBatch(batch: List<WindowSnapAssignment>): Boolean {
        if (batch.isEmpty()) return true
        if (watcherProtocolV2Active) {
            val frame = BinaryWindowWatcherCodec.encodeSnapBatch(
                batch = batch,
                raise = false,
                unmaximize = true,
                focusWindowId = null
            )
            if (sendWatcherBinaryFrame(frame)) return true
        }
        val batchStr = batch.joinToString("|") { "${it.windowId}:${it.x},${it.y},${it.width},${it.height}" }
        if (sendWatcherCommand("SNAP_BATCH $batchStr")) {
            return true
        }
        val watcherFile = env.resolveExecutable("xopp-title-watcher")
        if (watcherFile.exists() && watcherFile.canExecute()) {
            val (code, _) = runBinary(listOf(watcherFile.absolutePath, "--snap-batch", batchStr))
            return code == 0
        }
        return false
    }

    fun setWindowMaximized(windowId: String, maximize: Boolean): Boolean {
        if (watcherProtocolV2Active) {
            val currentDecor = _openWindows.value.find { it.id == windowId }?.isDecorated ?: false
            val mode = if (maximize) BinaryWindowWatcherCodec.STATE_MODE_MAXIMIZED else BinaryWindowWatcherCodec.STATE_MODE_FREE
            val frame = BinaryWindowWatcherCodec.encodeApplyWindowState(windowId, currentDecor, mode)
            if (sendWatcherBinaryFrame(frame)) return true
        }
        val cmd = if (maximize) "MAXIMIZE $windowId" else "UNMAXIMIZE $windowId"
        if (sendWatcherCommand(cmd)) return true
        val watcherFile = env.resolveExecutable("xopp-title-watcher")
        if (watcherFile.exists() && watcherFile.canExecute()) {
            val flag = if (maximize) "--maximize" else "--unmaximize"
            val (code, _) = runBinary(listOf(watcherFile.absolutePath, flag, windowId))
            return code == 0
        }
        return false
    }

    fun setWindowDecorations(windowId: String, decorated: Boolean): Boolean {
        if (watcherProtocolV2Active) {
            val currentMax = _openWindows.value.find { it.id == windowId }?.isMaximized ?: false
            val mode = if (currentMax) BinaryWindowWatcherCodec.STATE_MODE_MAXIMIZED else BinaryWindowWatcherCodec.STATE_MODE_FREE
            val frame = BinaryWindowWatcherCodec.encodeApplyWindowState(windowId, decorated, mode)
            if (sendWatcherBinaryFrame(frame)) return true
        }
        val flagVal = if (decorated) 1 else 0
        if (sendWatcherCommand("SET_DECOR $windowId $flagVal")) return true
        val watcherFile = env.resolveExecutable("xopp-title-watcher")
        if (watcherFile.exists() && watcherFile.canExecute()) {
            val (code, _) = runBinary(listOf(watcherFile.absolutePath, "--set-decor", windowId, flagVal.toString()))
            return code == 0
        }
        return false
    }

    fun reconfigureOpenbox(): Boolean {
        val openboxBin = env.resolveExecutable("openbox")
        if (openboxBin.exists() && openboxBin.canExecute()) {
            val (code, _) = runBinary(listOf(openboxBin.absolutePath, "--reconfigure"))
            return code == 0
        }
        return false
    }

    override suspend fun updateOpenboxConfig(
        snapLayoutActive: Boolean,
        toolbarEnabled: Boolean,
        viewportWidth: Int,
        viewportHeight: Int
    ) {
        openboxConfigMutex.withLock {
            env.updateOpenboxSnapMode(snapLayoutActive, toolbarEnabled, viewportWidth, viewportHeight)
            reconfigureOpenbox()
        }
    }

    fun updateOpenboxSnapMode(
        snapLayoutActive: Boolean,
        toolbarEnabled: Boolean = env.isToolbarEnabled(),
        viewportWidth: Int = 0,
        viewportHeight: Int = 0
    ) {
        synchronized(this) {
            env.updateOpenboxSnapMode(snapLayoutActive, toolbarEnabled, viewportWidth, viewportHeight)
            reconfigureOpenbox()
        }
    }

    override fun activateWindow(windowId: String, respectDialogs: Boolean): Boolean {
        val activated = when {
            watcherProtocolV2Active -> sendWatcherBinaryFrame(
                BinaryWindowWatcherCodec.encodeActivate(windowId, respectDialogs)
            )
            sendWatcherCommand("ACTIVATE $windowId") -> true
            else -> {
                val xdotoolBin = env.resolveExecutable("xdotool")
                if (xdotoolBin.exists() && xdotoolBin.canExecute()) {
                    val (code, _) = runBinary(listOf(xdotoolBin.absolutePath, "windowactivate", "--sync", windowId))
                    code == 0
                } else {
                    false
                }
            }
        }
        if (activated) {
            val seq = activationSeq.incrementAndGet()
            pendingActivation.set(PendingActivation(windowId, seq, System.currentTimeMillis() + 500L))
            _activeWindowId.value = windowId
            _lastActiveDocumentId.value = windowId
            _openWindows.update { current ->
                if (current.isEmpty()) current
                else {
                    val updated = current.map { it.copy(isActive = (it.id == windowId)) }
                    updated.find { it.isActive }?.let { active ->
                        if (active.title.isNotBlank() && active.title != "Xournal++") {
                            _documentTitle.value = active.title
                        }
                    }
                    updated
                }
            }
        }
        return activated
    }

    fun activateWindow(windowId: String): Boolean = activateWindow(windowId, respectDialogs = true)

    override fun closeWindow(windowId: String): Boolean {
        if (watcherProtocolV2Active && sendWatcherBinaryFrame(BinaryWindowWatcherCodec.encodeClose(windowId))) {
            return true
        }
        if (sendWatcherCommand("CLOSE $windowId")) return true
        val watcherFile = env.resolveExecutable("xopp-title-watcher")
        if (watcherFile.exists() && watcherFile.canExecute()) {
            val (code, _) = runBinary(listOf(watcherFile.absolutePath, "--close-window", windowId))
            if (code == 0) return true
        }
        val xdotoolBin = env.resolveExecutable("xdotool")
        if (xdotoolBin.exists() && xdotoolBin.canExecute()) {
            val (code, _) = runBinary(listOf(xdotoolBin.absolutePath, "windowclose", windowId))
            return code == 0
        }
        return false
    }

    fun getWindowName(windowId: String, forceRefresh: Boolean = false): String {
        if (!forceRefresh) {
            val current = _openWindows.value.find { it.id == windowId }
            if (current != null) return current.title
        }
        val xdotoolBin = env.resolveExecutable("xdotool")
        if (xdotoolBin.exists() && xdotoolBin.canExecute()) {
            val (code, out) = runBinary(listOf(xdotoolBin.absolutePath, "getwindowname", windowId))
            if (code == 0 && out.isNotBlank()) {
                val raw = out.trim()
                val clean = sanitizeWindowTitle(raw)
                val curWins = _openWindows.value
                if (curWins.any { it.id == windowId }) {
                    _openWindows.value = curWins.map { if (it.id == windowId) it.copy(title = clean) else it }
                }
                return raw
            }
        }
        return _openWindows.value.find { it.id == windowId }?.title ?: ""
    }

    /**
     * Automatically confirms a GTK "Save changes" confirmation dialog by activating
     * the dialog window and injecting the default save shortcuts (Alt+S and Return).
     * Returns true if the dialog is a confirmation dialog and was acted upon.
     */
    fun confirmSaveDialog(dialogWid: String): Boolean {
        val xdotoolBin = env.resolveExecutable("xdotool")
        if (!xdotoolBin.exists() || !xdotoolBin.canExecute()) return false

        val title = getWindowName(dialogWid).lowercase()
        // If it's a file chooser ("Save As" / "Save File"), we cannot auto-confirm without a path
        if (title.startsWith("save file") || title.startsWith("save as") || title.startsWith("choose folder")) {
            return false
        }

        Log.i("ProcessSupervisor", "Auto-confirming save dialog $dialogWid ('$title')...")
        runBinary(listOf(xdotoolBin.absolutePath, "windowactivate", "--sync", dialogWid))
        runBinary(listOf(xdotoolBin.absolutePath, "key", "--window", dialogWid, "--clearmodifiers", "alt+s"))
        runBinary(listOf(xdotoolBin.absolutePath, "key", "--window", dialogWid, "--clearmodifiers", "Return"))
        return true
    }

    /**
     * Checks if audio recording is currently active by inspecting recently written
     * audio files in the audio directory or temporary runtime directory.
     */
    fun isAudioRecordingActive(): Boolean {
        val audioDir = env.getAudioDirectory()
        val now = System.currentTimeMillis()
        if (audioDir.exists() && audioDir.isDirectory) {
            val recordingFile = audioDir.listFiles()?.find { file ->
                (file.name.endsWith(".wav") || file.name.endsWith(".ogg") || file.name.endsWith(".tmp")) &&
                        (now - file.lastModified() < 4000)
            }
            if (recordingFile != null) return true
        }
        val tmpDir = env.tmpDir
        if (tmpDir.exists() && tmpDir.isDirectory) {
            val recordingTmp = tmpDir.listFiles()?.find { file ->
                file.name.contains("audio", ignoreCase = true) && (now - file.lastModified() < 4000)
            }
            if (recordingTmp != null) return true
        }
        return false
    }

    fun queryOpenWindows(): List<X11WindowInfo> {
        val current = _openWindows.value
        if (current.isNotEmpty()) return current
        val ids = getVisibleXournalWindowIds()
        return ids.mapIndexed { idx, id ->
            X11WindowInfo(id = id, title = _documentTitle.value ?: "Note ${idx + 1}", isActive = idx == 0)
        }
    }

    private fun resolveEffectiveActiveId(
        reportedActiveId: String?,
        dialogOpen: Boolean
    ): String {
        val pending = pendingActivation.get()
        if (dialogOpen) {
            pendingActivation.set(null)
            return reportedActiveId ?: ""
        }
        val now = System.currentTimeMillis()
        val isPendingValid = pending != null && now < pending.deadlineMs
        return if (!reportedActiveId.isNullOrBlank() && reportedActiveId != "0" && reportedActiveId != "None") {
            if (isPendingValid) {
                if (reportedActiveId == pending.windowId) {
                    pendingActivation.compareAndSet(pending, null)
                    reportedActiveId
                } else {
                    pending.windowId
                }
            } else {
                if (pending != null) pendingActivation.compareAndSet(pending, null)
                reportedActiveId
            }
        } else {
            if (isPendingValid) pending.windowId else _activeWindowId.value ?: ""
        }
    }

    private fun applyBinaryEvent(event: BinaryWindowWatcherCodec.WatcherEvent) {
        when (event) {
            is BinaryWindowWatcherCodec.WatcherEvent.Hello -> {
                synchronized(watcherIoLock) {
                    watcherProtocolV2Active = event.protocolVersion >= 2
                }
                Log.i("ProcessSupervisor", "Watcher v${event.protocolVersion} connected (caps=0x${event.capabilities.toString(16)})")
            }
            is BinaryWindowWatcherCodec.WatcherEvent.DialogState -> {
                val open = event.dialogCount > 0
                _isModalOrDialogOpen.value = open
                _activePromptTitle.value = if (open) event.promptTitle else null
                if (open) {
                    pendingActivation.set(null)
                }
                Log.d("NativeProcess:TitleWatcher", "DIALOGS:${event.dialogCount} PROMPT:${event.promptTitle ?: ""}")
            }
            is BinaryWindowWatcherCodec.WatcherEvent.WindowsSnapshot -> {
                val dialogOpen = _isModalOrDialogOpen.value
                val effectiveActiveId = resolveEffectiveActiveId(event.activeWindowId, dialogOpen)
                _activeWindowId.value = effectiveActiveId.takeIf { it.isNotBlank() && it != "0" }
                if (!event.lastActiveDocumentId.isNullOrBlank() && event.lastActiveDocumentId != "0") {
                    _lastActiveDocumentId.value = event.lastActiveDocumentId
                }
                val windowList = event.windows.map { rec ->
                    val clean = sanitizeWindowTitle(rec.rawTitle).ifBlank {
                        rec.rawTitle.replace(APP_SUFFIX_REGEX, "").replace(AUTOSAVED_REGEX, "").trim()
                    }.ifBlank { "Untitled Note" }
                    X11WindowInfo(
                        id = rec.windowId,
                        title = clean,
                        isActive = (rec.windowId == effectiveActiveId),
                        isMaximized = rec.isMaximized,
                        isDecorated = rec.isDecorated
                    )
                }
                _openWindows.value = windowList
                val activeWin = windowList.find { it.isActive }
                if (activeWin != null && activeWin.title.isNotBlank() && activeWin.title != "Xournal++") {
                    _documentTitle.value = activeWin.title
                    _lastActiveDocumentId.value = activeWin.id
                } else if (windowList.isEmpty()) {
                    _documentTitle.value = null
                }
                Log.d("NativeProcess:TitleWatcher", "v2 snapshot: active=$effectiveActiveId lastDoc=${_lastActiveDocumentId.value} count=${windowList.size}")
            }
        }
    }

    private fun applyLegacyLine(line: String) {
        Log.d("NativeProcess:TitleWatcher", line)
        if (line.startsWith("TITLE:")) {
            val raw = line.removePrefix("TITLE:").trim()
            val clean = sanitizeWindowTitle(raw)
            if (clean.isNotBlank() && clean != "Xournal++") {
                _documentTitle.value = clean
                _openWindows.update { currentWins ->
                    if (currentWins.size == 1) listOf(currentWins[0].copy(title = clean)) else currentWins
                }
            }
        } else if (line.startsWith("DIALOGS:")) {
            val count = line.removePrefix("DIALOGS:").trim().toIntOrNull() ?: 0
            val open = count > 0
            _isModalOrDialogOpen.value = open
            if (!open) {
                _activePromptTitle.value = null
            } else {
                pendingActivation.set(null)
            }
        } else if (line.startsWith("PROMPT:")) {
            val prompt = line.removePrefix("PROMPT:").trim()
            _activePromptTitle.value = prompt.ifBlank { null }
        } else if (line.startsWith("WINDOWS:")) {
            val payload = line.removePrefix("WINDOWS:").trim()
            val parts = payload.split("|")
            val reportedActiveId = parts.firstOrNull() ?: ""
            val effectiveActiveId = resolveEffectiveActiveId(reportedActiveId, _isModalOrDialogOpen.value)
            _activeWindowId.value = effectiveActiveId.takeIf { it.isNotBlank() && it != "0" && it != "None" }
            val windowList = mutableListOf<X11WindowInfo>()
            for (i in 1 until parts.size) {
                val entry = parts[i]
                val sep = entry.indexOf(':')
                if (sep > 0) {
                    val wid = entry.substring(0, sep)
                    val rawTitle = entry.substring(sep + 1)
                    val clean = sanitizeWindowTitle(rawTitle).ifBlank {
                        rawTitle.replace(APP_SUFFIX_REGEX, "").replace(AUTOSAVED_REGEX, "").trim()
                    }.ifBlank { "Untitled Note" }
                    windowList.add(X11WindowInfo(id = wid, title = clean, isActive = (wid == effectiveActiveId)))
                }
            }
            val activeWin = windowList.find { it.isActive }
            if (activeWin != null && activeWin.title.isNotBlank() && activeWin.title != "Xournal++") {
                _documentTitle.value = activeWin.title
                _lastActiveDocumentId.value = activeWin.id
            } else if (windowList.isEmpty()) {
                _documentTitle.value = null
            }
            _openWindows.value = windowList
        }
    }

    fun startTitleWatcher() {
        val watcherFile = env.resolveExecutable("xopp-title-watcher")
        if (!watcherFile.exists() || !watcherFile.canExecute()) {
            Log.w("ProcessSupervisor", "xopp-title-watcher not found or not executable at ${watcherFile.absolutePath}")
            return
        }

        titleWatcherJob?.cancel()
        titleWatcherJob = scope.launch {
            var useBinaryV2 = true
            while (isActive) {
                var process: Process? = null
                var stderrJob: kotlinx.coroutines.Job? = null
                try {
                    val command = if (useBinaryV2) {
                        listOf(watcherFile.absolutePath, "--protocol=v2")
                    } else {
                        listOf(watcherFile.absolutePath)
                    }
                    Log.i("ProcessSupervisor", "Starting X11 title watcher: $command")
                    val proc = ProcessBuilder(command)
                        .directory(env.homeDir)
                        .redirectErrorStream(false) // Keep stderr separated from binary stdout frames!
                        .apply { environment().putAll(env.getEnvMap()) }
                        .start()
                    process = proc
                    watcherProcessRef = proc
                    activeProcesses.add(proc)

                    stderrJob = launch {
                        try {
                            BufferedReader(InputStreamReader(proc.errorStream)).use { errReader ->
                                var errLine = errReader.readLine()
                                while (errLine != null && isActive) {
                                    Log.w("NativeProcess:TitleWatcher:stderr", errLine)
                                    errLine = errReader.readLine()
                                }
                            }
                        } catch (_: Exception) {
                        }
                    }

                    val bufferedIn = BufferedInputStream(proc.inputStream, 8192)
                    var detectedLegacyFallback = false
                    if (useBinaryV2) {
                        bufferedIn.mark(4)
                        val firstByte = bufferedIn.read()
                        if (firstByte < 0) {
                            // EOF before any byte -> retry cleanly
                            detectedLegacyFallback = false
                        } else if (firstByte == (BinaryWindowWatcherCodec.MAGIC.toInt() and 0xFF)) {
                            bufferedIn.reset()
                            synchronized(watcherIoLock) {
                                watcherBinaryOut = BufferedOutputStream(proc.outputStream, 4096)
                                watcherStdinWriter = null
                                watcherProtocolV2Active = true
                            }
                            while (isActive) {
                                val frame = BinaryWindowWatcherCodec.readFrame(bufferedIn) ?: break
                                val event = BinaryWindowWatcherCodec.decodeEvent(frame)
                                if (event != null) {
                                    applyBinaryEvent(event)
                                }
                            }
                        } else {
                            // Older bootstrap binary ignored --protocol=v2 and emitted legacy text
                            Log.i("ProcessSupervisor", "Watcher does not support binary v2; falling back to legacy text protocol")
                            bufferedIn.reset()
                            useBinaryV2 = false
                            detectedLegacyFallback = true
                            synchronized(watcherIoLock) {
                                watcherStdinWriter = proc.outputStream.bufferedWriter()
                                watcherBinaryOut = null
                                watcherProtocolV2Active = false
                            }
                        }
                    }

                    if (!useBinaryV2 || detectedLegacyFallback) {
                        synchronized(watcherIoLock) {
                            if (watcherStdinWriter == null) {
                                watcherStdinWriter = proc.outputStream.bufferedWriter()
                                watcherBinaryOut = null
                                watcherProtocolV2Active = false
                            }
                        }
                        BufferedReader(InputStreamReader(bufferedIn)).use { reader ->
                            var line: String? = reader.readLine()
                            while (line != null && isActive) {
                                applyLegacyLine(line)
                                line = reader.readLine()
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e("NativeProcess:TitleWatcher", "Error in title watcher loop", e)
                } finally {
                    stderrJob?.cancel()
                    clearWatcherStreams(process)
                    process?.let { activeProcesses.remove(it) }
                    if (watcherProcessRef === process) {
                        watcherProcessRef = null
                    }
                }
                delay(1000.milliseconds)
            }
        }
    }

    fun setX11Wallpaper(ppmPath: String): Boolean {
        val wallpaperBin = env.resolveExecutable("xopp-wallpaper")
        if (!wallpaperBin.exists() || !wallpaperBin.canExecute()) {
            Log.w("ProcessSupervisor", "xopp-wallpaper not found or not executable at ${wallpaperBin.absolutePath}")
            return false
        }
        return try {
            val command = listOf(wallpaperBin.absolutePath, ppmPath)
            Log.i("ProcessSupervisor", "Setting X11 root wallpaper via $command")
            val process = ProcessBuilder(command)
                .directory(env.homeDir)
                .redirectErrorStream(true)
                .apply { environment().putAll(env.getEnvMap()) }
                .start()
            val code = process.waitFor()
            Log.i("ProcessSupervisor", "xopp-wallpaper finished with exit code $code")
            code == 0
        } catch (e: Exception) {
            Log.w("ProcessSupervisor", "Failed to set X11 wallpaper", e)
            false
        }
    }

    fun resetDocumentTitle(title: String? = null) {
        _documentTitle.value = title
        _activePromptTitle.value = null
        _activeWindowId.value = null
        _lastActiveDocumentId.value = null
        pendingActivation.set(null)
    }

    fun triggerXournalExit() {
        onXournalExitListener?.invoke()
    }

    data class X11WindowInfo(
        val id: String,
        val title: String,
        val isActive: Boolean,
        val isMaximized: Boolean = false,
        val isDecorated: Boolean = true
    )

    companion object {
        private const val MAX_OUTPUT_TAIL_SIZE = 100
        private val APP_SUFFIX_REGEX = Regex("\\s*-\\s*Xournal\\+\\+.*$", RegexOption.IGNORE_CASE)
        private val AUTOSAVED_REGEX = Regex("\\[autosaved\\]", RegexOption.IGNORE_CASE)

        val ignoredWindowTitles = setOf(
            "Openbox",
            "com.github.xournalpp.xournalpp",
            "Xournal++",
            "X11",
            "Desktop",
            "Save File",
            "Save As",
            "Save Document",
            "Save",
            "Open File",
            "Open Document",
            "Open",
            "Export as PDF",
            "Export PDF",
            "Export As...",
            "Export As",
            "Export",
            "Print",
            "Page Setup",
            "Preferences",
            "Xournal++ Preferences",
            "About Xournal++",
            "About",
            "Plugin Manager",
            "Manage Plugins",
            "Page Background",
            "Set Page Background",
            "Paper Format",
            "Select Font",
            "Font Selection",
            "Choose Font",
            "Font",
            "Select Color",
            "Color Selection",
            "Choose Color",
            "Color",
            "Custom Color",
            "Select Folder",
            "Choose Folder",
            "Select Destination Folder",
            "Question",
            "Warning",
            "Error",
            "Information",
            "Confirm",
            "LaTeX",
            "Insert Text",
            "Edit Text"
        )

        fun isIgnoredTitle(title: String): Boolean {
            val trimmed = title.trim()
            if (trimmed.isEmpty()) return true

            val lower = trimmed.lowercase()

            // Document windows and notes with file extensions are documents and must never be dropped as dialogs
            if (lower.endsWith(".xopp") || lower.endsWith(".xoj") || lower.endsWith(".pdf") ||
                ((lower.contains(".xopp") || lower.contains(".xoj") || lower.contains(".pdf")) && lower.contains("- xournal++"))
            ) {
                return false
            }

            // Exact match ignoring case
            if (ignoredWindowTitles.any { it.equals(trimmed, ignoreCase = true) }) {
                return true
            }

            // Substring checks for dialogs (unless it's an actual note with that name ending in .xopp)
            if (lower.contains("preferences") && !lower.contains(".xopp")) return true
            if (lower.contains("about xournal++")) return true
            if (lower.contains("plugin manager")) return true
            if (lower.contains("font selection")) return true
            if (lower.contains("color selection")) return true
            if (lower.contains("page background")) return true
            if (lower.contains("save changes")) return true
            if (lower.contains("error saving")) return true
            if (lower.contains("error loading")) return true

            // Prefix checks for common dialog types
            if (lower.startsWith("select font") ||
                lower.startsWith("select color") ||
                lower.startsWith("export as") ||
                lower.startsWith("save file") ||
                lower.startsWith("open file") ||
                lower.startsWith("choose folder") ||
                lower.startsWith("select folder")
            ) {
                return true
            }

            // Dialog titles starting with "Xournal++ " (e.g. "Xournal++ Preferences", "Xournal++ Warning")
            // Note: Document windows in Xournal++ format title as "<filename> - Xournal++" (ends with "- Xournal++")
            if (lower.startsWith("xournal++ ") && !lower.contains("- xournal++")) {
                return true
            }

            return false
        }

        fun sanitizeWindowTitle(raw: String): String {
            if (raw.isBlank() || isIgnoredTitle(raw)) {
                return ""
            }

            val withoutAppSuffix = raw.replace(APP_SUFFIX_REGEX, "")
                .replace(AUTOSAVED_REGEX, "")
                .trim()

            val isDirty = raw.trim().startsWith("*") ||
                    raw.trim().endsWith("*") ||
                    withoutAppSuffix.startsWith("*") ||
                    withoutAppSuffix.endsWith("*")

            val cleaned = withoutAppSuffix
                .removePrefix("*")
                .removeSuffix("*")
                .trim()

            if (cleaned.isBlank() || isIgnoredTitle(cleaned)) {
                return ""
            }

            val baseName = if (cleaned.equals("Unsaved Document", ignoreCase = true) ||
                cleaned.equals("Untitled", ignoreCase = true) ||
                cleaned.equals("Untitled Document", ignoreCase = true)
            ) {
                "New Note"
            } else {
                cleaned
            }

            return if (isDirty) "*$baseName" else baseName
        }

        fun cleanNoteTitle(title: String): String {
            return title.replace(APP_SUFFIX_REGEX, "")
                .replace(AUTOSAVED_REGEX, "")
                .removePrefix("*")
                .removeSuffix("*")
                .trim()
        }

        fun resolveNoteFile(notesDir: java.io.File, title: String): java.io.File? {
            val clean = cleanNoteTitle(title)
            if (clean.isBlank() || isIgnoredTitle(clean) ||
                clean.equals("New Note", ignoreCase = true) ||
                clean.equals("Unsaved Document", ignoreCase = true) ||
                clean.equals("Untitled", ignoreCase = true)
            ) {
                return null
            }
            val canonicalNotesRoot = try {
                notesDir.canonicalFile.toPath()
            } catch (_: Exception) {
                return null
            }
            val cleanNoExt = clean.removeSuffix(".xopp").removeSuffix(".pdf").removeSuffix(".xoj").trim()
            val candidates = listOf(
                java.io.File(notesDir, clean),
                java.io.File(notesDir, "$cleanNoExt.xopp"),
                java.io.File(notesDir, "$cleanNoExt.pdf"),
                java.io.File(notesDir, "$cleanNoExt.xoj")
            )
            for (cand in candidates) {
                val withinRoot = try {
                    cand.canonicalFile.toPath().startsWith(canonicalNotesRoot)
                } catch (_: Exception) {
                    false
                }
                if (withinRoot && cand.exists() && cand.isFile) return cand
            }
            return notesDir.walkTopDown().firstOrNull {
                val withinRoot = try {
                    it.canonicalFile.toPath().startsWith(canonicalNotesRoot)
                } catch (_: Exception) {
                    false
                }
                withinRoot && it.isFile && (it.name.equals(clean, ignoreCase = true) ||
                        it.name.equals("$cleanNoExt.xopp", ignoreCase = true) ||
                        it.nameWithoutExtension.equals(cleanNoExt, ignoreCase = true))
            }
        }
    }

    private fun monitorProcessOutput(process: Process, tag: String) {
        scope.launch {
            try {
                BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                    var line: String? = reader.readLine()
                    while (line != null) {
                        Log.d(tag, line)
                        onOutputLineListener?.invoke(tag, line)
                        recentOutputTail.add("[$tag] $line")
                        while (recentOutputTail.size > MAX_OUTPUT_TAIL_SIZE) {
                            recentOutputTail.poll()
                        }
                        line = reader.readLine()
                    }
                }
            } catch (e: Exception) {
                Log.e(tag, "Error reading process output", e)
            } finally {
                activeProcesses.remove(process)
            }
        }
    }

    fun runBinary(
        command: List<String>,
        timeoutMs: Long = 60_000L
    ): Pair<Int, String> {
        if (command.isEmpty()) return Pair(-1, "Empty command")
        val rawPath = command.first()
        val binFile = if (File(rawPath).isAbsolute) {
            val f = File(rawPath)
            if (f.exists() && f.canExecute()) f else env.resolveExecutable(f.name)
        } else {
            env.resolveExecutable(rawPath)
        }
        if (!binFile.exists() || !binFile.canExecute()) {
            Log.w("ProcessSupervisor", "Binary not found or not executable at ${binFile.absolutePath}")
            return Pair(-1, "Binary not found: ${binFile.absolutePath}")
        }
        val resolvedCommand = listOf(binFile.absolutePath) + command.drop(1)
        val workingDir = if (binFile.name.contains("xournalpp")) {
            File(env.shareDir, "xournalpp").takeIf { it.exists() } ?: env.homeDir
        } else {
            env.homeDir
        }
        return try {
            val process = ProcessBuilder(resolvedCommand)
                .directory(workingDir)
                .redirectErrorStream(true)
                .apply { environment().putAll(env.getEnvMap()) }
                .start()
            val outputBuilder = StringBuilder()
            val readerThread = Thread {
                try {
                    process.inputStream.bufferedReader().use { reader ->
                        val text = reader.readText()
                        synchronized(outputBuilder) {
                            outputBuilder.append(text)
                        }
                    }
                } catch (_: Exception) {
                }
            }.apply {
                isDaemon = true
                start()
            }
            val finished = process.waitFor(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                readerThread.join(1_000L)
                Log.w("ProcessSupervisor", "Binary timed out after ${timeoutMs}ms: $resolvedCommand")
                return Pair(-1, "Command timed out after ${timeoutMs}ms")
            }
            readerThread.join(2_000L)
            val output = synchronized(outputBuilder) { outputBuilder.toString() }
            Pair(process.exitValue(), output)
        } catch (e: Exception) {
            Log.e("ProcessSupervisor", "Error running binary: $resolvedCommand", e)
            Pair(-1, e.message ?: "Execution failed")
        }
    }

    fun terminateAll() {
        isTerminatingAll.set(true)
        titleWatcherJob?.cancel()
        titleWatcherJob = null
        val processesToKill = activeProcesses.toList()
        activeProcesses.clear()
        xournalProcesses.clear()
        _documentTitle.value = null

        for (process in processesToKill) {
            try {
                process.destroy()
            } catch (e: Exception) {
                // Ignore exceptions during initial SIGTERM
            }
        }

        // Force kill any remaining alive processes without blocking threads
        for (process in processesToKill) {
            try {
                if (process.isAlive) {
                    process.destroyForcibly()
                }
            } catch (e: Exception) {
                // Ignore
            }
        }
    }
}

