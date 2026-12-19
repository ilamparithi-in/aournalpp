package dev.ilamparithi.aournalpp.runtime

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.CopyOnWriteArrayList

class ProcessSupervisor(val env: LinuxEnvironment) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val activeProcesses = CopyOnWriteArrayList<Process>()
    private val isTerminatingAll = java.util.concurrent.atomic.AtomicBoolean(false)
    private val recentOutputTail = java.util.concurrent.ConcurrentLinkedQueue<String>()

    var onNativeProcessCrashListener: ((binaryName: String, exitCode: Int, outputTail: List<String>) -> Unit)? = null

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

    private val _documentTitle = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val documentTitle: kotlinx.coroutines.flow.StateFlow<String?> = _documentTitle

    private val _isModalOrDialogOpen = kotlinx.coroutines.flow.MutableStateFlow(false)
    val isModalOrDialogOpen: kotlinx.coroutines.flow.StateFlow<Boolean> = _isModalOrDialogOpen

    private val _activePromptTitle = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val activePromptTitle: kotlinx.coroutines.flow.StateFlow<String?> = _activePromptTitle

    private val _activeWindowId = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val activeWindowId: kotlinx.coroutines.flow.StateFlow<String?> = _activeWindowId

    private val _openWindows = kotlinx.coroutines.flow.MutableStateFlow<List<X11WindowInfo>>(emptyList())
    val openWindows: kotlinx.coroutines.flow.StateFlow<List<X11WindowInfo>> = _openWindows

    @Volatile
    private var titleWatcherJob: kotlinx.coroutines.Job? = null

    @Volatile
    private var pendingActivationWindowId: String? = null
    @Volatile
    private var pendingActivationTime: Long = 0L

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

    fun sendWatcherCommand(command: String): Boolean {
        synchronized(this) {
            val writer = watcherStdinWriter
            if (writer != null) {
                try {
                    writer.write(command)
                    writer.newLine()
                    writer.flush()
                    return true
                } catch (e: Exception) {
                    Log.w("ProcessSupervisor", "Failed to send command to watcher: $command", e)
                }
            }
        }
        return false
    }

    fun snapWindowsBatch(batch: List<WindowSnapAssignment>): Boolean {
        if (batch.isEmpty()) return true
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

    fun updateOpenboxSnapMode(
        snapLayoutActive: Boolean,
        toolbarEnabled: Boolean = env.isToolbarEnabled(),
        viewportWidth: Int = 0,
        viewportHeight: Int = 0
    ) {
        env.updateOpenboxSnapMode(snapLayoutActive, toolbarEnabled, viewportWidth, viewportHeight)
        reconfigureOpenbox()
    }

    fun activateWindow(windowId: String): Boolean {
        pendingActivationWindowId = windowId
        pendingActivationTime = System.currentTimeMillis()
        val activated = if (sendWatcherCommand("ACTIVATE $windowId")) {
            true
        } else {
            val xdotoolBin = env.resolveExecutable("xdotool")
            if (xdotoolBin.exists() && xdotoolBin.canExecute()) {
                val (code, _) = runBinary(listOf(xdotoolBin.absolutePath, "windowactivate", "--sync", windowId))
                code == 0
            } else {
                false
            }
        }
        if (activated) {
            val current = _openWindows.value
            if (current.isNotEmpty()) {
                val updated = current.map { it.copy(isActive = (it.id == windowId)) }
                _openWindows.value = updated
                updated.find { it.isActive }?.let { active ->
                    if (active.title.isNotBlank() && active.title != "Xournal++") {
                        _documentTitle.value = active.title
                    }
                }
            }
        }
        return activated
    }

    fun closeWindow(windowId: String): Boolean {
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

    fun startTitleWatcher() {
        val watcherFile = env.resolveExecutable("xopp-title-watcher")
        if (!watcherFile.exists() || !watcherFile.canExecute()) {
            Log.w("ProcessSupervisor", "xopp-title-watcher not found or not executable at ${watcherFile.absolutePath}")
            return
        }

        titleWatcherJob?.cancel()
        titleWatcherJob = scope.launch {
            while (isActive) {
                var process: Process? = null
                try {
                    val command = listOf(watcherFile.absolutePath)
                    Log.i("ProcessSupervisor", "Starting X11 title watcher: $command")
                    val proc = ProcessBuilder(command)
                        .directory(env.homeDir)
                        .redirectErrorStream(true)
                        .apply { environment().putAll(env.getEnvMap()) }
                        .start()
                    process = proc
                    activeProcesses.add(proc)
                    synchronized(this@ProcessSupervisor) {
                        watcherStdinWriter = proc.outputStream.bufferedWriter()
                    }

                    BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                        var line: String? = reader.readLine()
                        while (line != null && isActive) {
                            Log.d("NativeProcess:TitleWatcher", line)
                            if (line.startsWith("TITLE:")) {
                                val raw = line.removePrefix("TITLE:").trim()
                                val clean = sanitizeWindowTitle(raw)
                                if (clean.isNotBlank() && clean != "Xournal++") {
                                    _documentTitle.value = clean
                                    val currentWins = _openWindows.value
                                    if (currentWins.size == 1) {
                                        _openWindows.value = listOf(currentWins[0].copy(title = clean))
                                    }
                                }
                            } else if (line.startsWith("DIALOGS:")) {
                                val count = line.removePrefix("DIALOGS:").trim().toIntOrNull() ?: 0
                                _isModalOrDialogOpen.value = count > 0
                                if (count == 0) {
                                    _activePromptTitle.value = null
                                }
                            } else if (line.startsWith("PROMPT:")) {
                                val prompt = line.removePrefix("PROMPT:").trim()
                                _activePromptTitle.value = prompt.ifBlank { null }
                            } else if (line.startsWith("WINDOWS:")) {
                                val payload = line.removePrefix("WINDOWS:").trim()
                                val parts = payload.split("|")
                                val reportedActiveId = parts.firstOrNull() ?: ""
                                val currentActiveId = _openWindows.value.find { it.isActive }?.id
                                val isPending = pendingActivationWindowId != null &&
                                    (System.currentTimeMillis() - pendingActivationTime < 500L)
                                val effectiveActiveId = if (reportedActiveId.isNotBlank() && reportedActiveId != "0" && reportedActiveId != "None") {
                                    if (isPending) {
                                        if (reportedActiveId == pendingActivationWindowId) {
                                            pendingActivationWindowId = null
                                            reportedActiveId
                                        } else {
                                            pendingActivationWindowId!!
                                        }
                                    } else {
                                        pendingActivationWindowId = null
                                        reportedActiveId
                                    }
                                } else {
                                    pendingActivationWindowId ?: currentActiveId ?: ""
                                }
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
                                } else if (windowList.isEmpty()) {
                                    _documentTitle.value = null
                                }
                                _openWindows.value = windowList
                            }
                            line = reader.readLine()
                        }
                    }
                } catch (e: Exception) {
                    Log.e("NativeProcess:TitleWatcher", "Error in title watcher loop", e)
                } finally {
                    synchronized(this@ProcessSupervisor) {
                        try { watcherStdinWriter?.close() } catch (_: Exception) {}
                        watcherStdinWriter = null
                    }
                    process?.let { activeProcesses.remove(it) }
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
    }

    fun triggerXournalExit() {
        onXournalExitListener?.invoke()
    }

    data class X11WindowInfo(
        val id: String,
        val title: String,
        val isActive: Boolean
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

