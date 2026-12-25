package dev.ilamparithi.aournalpp.runtime

import android.content.Context
import android.os.ParcelFileDescriptor
import android.system.Os
import android.util.Log
import com.termux.x11.CmdEntryPoint
import com.termux.x11.LorieView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds
import java.io.File

class CanvasSessionManager @JvmOverloads constructor(
    private val context: Context,
    private val env: LinuxEnvironment,
    private val supervisor: ProcessSupervisor,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main
) {
    companion object {
        private const val TAG = "CanvasSessionManager"
        const val ACTION_SESSION_CLOSED = "dev.ilamparithi.aournalpp.ACTION_SESSION_CLOSED"
        const val EXTRA_AUTO_DELETED_EMPTY_PATHS = "extra_auto_deleted_empty_paths"
    }

    /**
     * Snapshot of a note's filesystem metadata taken when it was first opened during this session.
     */
    data class NoteSnapshot(
        val lastModifiedMs: Long,
        val sizeBytes: Long
    )

    var isSessionRunning = false
    private var isPreferencesSession = false
    private var cmdEntryPoint: CmdEntryPoint? = null
    private val sessionNoteSnapshots = java.util.concurrent.ConcurrentHashMap<String, NoteSnapshot>()

    /**
     * Optional callback invoked on session close when `pref_auto_delete_empty_notes_on_close`
     * is enabled. Receives the notes root directory and per-note snapshots captured at open time;
     * returns canonical paths of empty notes that were safely moved to Trash.
     */
    var emptyNoteAutoCleanupHandler: ((notesDir: File, snapshots: Map<String, NoteSnapshot>) -> List<String>)? = null

    private fun recordSessionNoteSnapshot(filePath: String?) {
        if (filePath.isNullOrBlank()) return
        try {
            val file = File(filePath)
            if (!file.exists() || !file.isFile) return
            val key = try { file.canonicalPath } catch (_: Exception) { file.absolutePath }
            sessionNoteSnapshots.putIfAbsent(
                key,
                NoteSnapshot(lastModifiedMs = file.lastModified(), sizeBytes = file.length())
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to snapshot opened note metadata for $filePath", e)
        }
    }

    fun startSession(
        lorieView: LorieView,
        targetFilePath: String? = null,
        openPreferencesOnLaunch: Boolean = false
    ) {
        if (isSessionRunning) return
        isSessionRunning = true
        isPreferencesSession = openPreferencesOnLaunch

        scope.launch(Dispatchers.IO) {
            try {
                Log.i(TAG, "Ensuring runtime environment tree, storage symlinks, bookmarks, and settings...")
                env.ensureDirectoryTree()

                Log.i(TAG, "Initializing X11 socket environment...")
                val x11UnixDir = File(env.tmpDir, ".X11-unix")
                x11UnixDir.mkdirs()
                try {
                    Os.chmod(env.tmpDir.absolutePath, 448) // 0700
                    Os.chmod(x11UnixDir.absolutePath, 448) // 0700
                } catch (_: Exception) {
                }
                File(env.tmpDir, ".X0-lock").delete()
                File(env.tmpDir, ".X11-unix/X0").delete()

                // Set environment for embedded X server
                try {
                    Os.setenv("TMPDIR", env.tmpDir.absolutePath, true)

                    val xkbDir = File(env.shareDir, "X11/xkb")
                    val xkbConfig2Dir = File(env.shareDir, "xkeyboard-config-2")
                    val effectiveXkbDir = if (xkbDir.exists() && xkbDir.isDirectory && xkbDir.canRead()) {
                        xkbDir
                    } else if (xkbConfig2Dir.exists() && xkbConfig2Dir.isDirectory) {
                        try {
                            if (xkbDir.exists() || !xkbDir.canRead()) {
                                xkbDir.delete()
                                Os.symlink(xkbConfig2Dir.absolutePath, xkbDir.absolutePath)
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "Failed to repair X11/xkb symlink", e)
                        }
                        xkbConfig2Dir
                    } else {
                        xkbDir
                    }

                    Log.i(TAG, "Configuring XKB_CONFIG_ROOT: ${effectiveXkbDir.absolutePath}")
                    Os.setenv("XKB_CONFIG_ROOT", effectiveXkbDir.absolutePath, true)
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to set environment variables", e)
                }

                // 1. Initialize and start embedded Xlorie server on Main thread for AChoreographer/Looper
                withContext(Dispatchers.Main) {
                    try {
                        System.loadLibrary("Xlorie")
                    } catch (e: UnsatisfiedLinkError) {
                        Log.w(TAG, "libXlorie.so already loaded or loading failed", e)
                    }

                    Log.i(TAG, "Starting Xlorie server on :0 via CmdEntryPoint...")
                    val entryPoint = CmdEntryPoint(context, arrayOf(":0", "-nolisten", "tcp", "-ac"))
                    cmdEntryPoint = entryPoint

                    lorieView.setSurfaceListener(object : LorieView.SurfaceListener {
                        override fun onWindowChanged(surface: android.view.Surface?) {
                            try {
                                entryPoint.windowChanged(surface)
                            } catch (e: Exception) {
                                Log.w(TAG, "Failed to update X11 window surface", e)
                            }
                        }

                        override fun onCursorWindowChanged(surface: android.view.Surface?) {
                            // TODO: Fix upstream termux-x11 deadlock in Renderer::setCursorWindow (stateChangeFinishCond)
                            // vs Renderer::threadLoop (stateCond) in submodules/termux-x11/lorie/src/main/cpp/lorie/renderer.cpp
                            // (lines 598-599 / 1048-1049) triggered when sendSurface() calls windowChanged and
                            // cursorWindowChanged back-to-back on the main thread. Re-enable once fixed upstream.
                        }
                    })

                    val pfd: ParcelFileDescriptor? = entryPoint.xConnection
                    if (pfd != null) {
                        val fd = pfd.detachFd()
                        Log.i(TAG, "Connecting LorieView to X server fd=$fd...")
                        lorieView.connect(fd)
                        lorieView.post {
                            lorieView.sendSurface()
                            lorieView.triggerCallback()
                            lorieView.requestLayout()
                        }
                    } else {
                        Log.e(TAG, "Failed to obtain X connection file descriptor")
                    }
                }

                delay(300.milliseconds) // Allow X server startup and connection settle

                // 2. Start Kiosk Window Manager (Openbox / Matchbox)
                Log.i(TAG, "Starting Kiosk Window Manager...")
                supervisor.startKioskWindowManager()
                delay(200.milliseconds) // Allow WM socket initialization

                // 3. Paint X11 Root Window Wallpaper (System, Custom, or Theme Backdrop)
                try {
                    val ppmFile = File(env.tmpDir, "wallpaper.ppm")
                    val wallpaperBitmap = WallpaperHelper.resolveWallpaperBitmap(context)
                    WallpaperHelper.exportBitmapToPpm(wallpaperBitmap, ppmFile)
                    if (ppmFile.exists()) {
                        supervisor.setX11Wallpaper(ppmFile.absolutePath)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to apply X11 root wallpaper", e)
                }

                // 4. Start GTK IME Focus Bridge server early so socket is ready on Xournal++ init
                startImeBridgeServer(lorieView)

                // 4b. Guarantee audio folder exists and Xournal++ settings.xml has audio enabled
                // with Aournal++'s authoritative audioFolder before launching Xournal++.
                env.ensureWorkspaceDirectories()
                env.ensureXournalppSettings()

                // 4c. Start Android AAudio bridge server so libportaudio.so.2 can connect immediately
                startAudioBridgeServer()

                // 4d. Seed active note tag file before Xournal++ launches so initial recordings are tagged
                val notesDir = env.getNotesDirectory()
                val knownNotePaths = java.util.Collections.synchronizedSet(mutableSetOf<String>())
                if (!targetFilePath.isNullOrBlank()) {
                    knownNotePaths.add(targetFilePath)
                }
                val initialRelTag = targetFilePath?.let {
                    AudioBridgePolicy.computeNotesRelativePath(notesDir, File(it))
                }
                AudioBridgeServer.writeActiveNoteTag(context, initialRelTag)

                // 5. Launch Xournal++ (passes targetFilePath if opening an existing file; launches blank if null)
                sessionNoteSnapshots.clear()
                recordSessionNoteSnapshot(targetFilePath)
                val initialDocTitle = if (targetFilePath != null) {
                    File(targetFilePath).name
                } else if (openPreferencesOnLaunch) {
                    "Preferences"
                } else {
                    "New Note"
                }
                supervisor.resetDocumentTitle(initialDocTitle)

                if (targetFilePath.isNullOrBlank()) {
                    Log.i(TAG, "Launching Xournal++ without arguments (blank canvas)...")
                    supervisor.startXournal()
                } else {
                    Log.i(TAG, "Launching Xournal++ with existing file: $targetFilePath")
                    supervisor.startXournal(targetFilePath)
                }

                val aournalPrefs = AppPreferences.getGeneralPrefs(context)
                val baseUiScale = aournalPrefs.getString("pref_ui_scale", "1.0") ?: "1.0"
                val baseLocale = LinuxLocaleManager.getSavedLocale(context)
                val baseGtkTheme = aournalPrefs.getString(LinuxEnvironment.PREF_KEY_GTK_THEME, "system") ?: "system"
                val baseNotesDir = env.getNotesDirectory().absolutePath

                // Clear any pending restart notice from a prior session
                aournalPrefs.edit().remove("pref_pending_canvas_restart_notice").apply()

                // Record active session in multi-process tracker
                ActiveSessionTracker.setActiveSession(
                    context = context,
                    env = env,
                    info = ActiveSessionInfo(
                        isRunning = true,
                        pid = android.os.Process.myPid(),
                        activeNotePath = targetFilePath,
                        documentTitle = initialDocTitle,
                        openWindowCount = supervisor.getActiveXournalCount().coerceAtLeast(1),
                        baseUiScale = baseUiScale,
                        baseLocale = baseLocale,
                        baseGtkTheme = baseGtkTheme,
                        baseNotesDir = baseNotesDir
                    )
                )

                // Keep ActiveSessionTracker and audio tag file in sync with title changes
                scope.launch {
                    supervisor.documentTitle.collect { title ->
                        ActiveSessionTracker.updateTitle(context, env, title)
                        val relTag = withContext(ioDispatcher) {
                            AudioBridgePolicy.resolveActiveNoteTag(
                                notesDir = notesDir,
                                knownNotePaths = knownNotePaths.toList(),
                                documentTitle = title
                            )?.also { resolved ->
                                knownNotePaths.add(File(notesDir, resolved).absolutePath)
                            }
                        }
                        AudioBridgeServer.writeActiveNoteTag(context, relTag)
                    }
                }

                // Keep ActiveSessionTracker in sync with open window count from title watcher
                scope.launch {
                    supervisor.openWindows.collect { wins ->
                        if (isSessionRunning) {
                            if (wins.isNotEmpty()) {
                                ActiveSessionTracker.updateWindowCount(context, env, wins.size)
                            }
                        }
                    }
                }

                supervisor.setOnSingleProcessExitListener { remaining ->
                    if (remaining <= 0) {
                        ActiveSessionTracker.clearActiveSession(context, env)
                    } else {
                        ActiveSessionTracker.updateWindowCount(context, env, remaining)
                    }
                }

                // 6. Start X11 Title Watcher to monitor document renames & saves
                supervisor.startTitleWatcher()

                // 6. Direct Preferences Launcher injection if requested
                if (openPreferencesOnLaunch) {
                    monitorAndInjectPreferencesShortcut()
                }

            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize canvas session", e)
            }
        }
    }

    private fun monitorAndInjectPreferencesShortcut() {
        scope.launch(Dispatchers.IO) {
            val xdotoolBin = env.resolveExecutable("xdotool")
            if (!xdotoolBin.exists() || !xdotoolBin.canExecute()) {
                Log.w(TAG, "xdotool not found at ${xdotoolBin.absolutePath}, cannot inject preferences shortcut")
                return@launch
            }

            fun isPreferencesWindowOpen(): Boolean {
                val (code, out) = supervisor.runBinary(
                    listOf(xdotoolBin.absolutePath, "search", "--onlyvisible", "--class", "xournalpp")
                )
                if (code == 0 && out.isNotBlank()) {
                    val windowIds = out.trim().lines().map { it.trim() }.filter { it.isNotEmpty() }
                    if (windowIds.size > 1) {
                        for (wid in windowIds) {
                            val (nameCode, nameOut) = supervisor.runBinary(
                                listOf(xdotoolBin.absolutePath, "getwindowname", wid)
                            )
                            if (nameCode == 0 && (nameOut.contains(
                                    "Preferences",
                                    ignoreCase = true
                                ) || nameOut.contains("Settings", ignoreCase = true))
                            ) {
                                return true
                            }
                        }
                    }
                }
                return false
            }

            // Phase 1: Wait for Xournal++ main window, then inject shortcut once
            delay(500.milliseconds)
            var attempts = 0
            val maxAttempts = 10
            var preferencesOpened = false
            var shortcutInjected = false

            while (isSessionRunning && attempts < maxAttempts) {
                attempts++
                try {
                    if (isPreferencesWindowOpen()) {
                        Log.i(TAG, "Preferences dialog detected on display (attempt $attempts). Injection complete.")
                        preferencesOpened = true
                        break
                    }

                    if (!shortcutInjected) {
                        // Check if main Xournal++ window is visible
                        val (winCode, winOut) = supervisor.runBinary(
                            listOf(xdotoolBin.absolutePath, "search", "--onlyvisible", "--class", "xournalpp")
                        )

                        if (winCode == 0 && winOut.trim().isNotEmpty()) {
                            val winId = winOut.lines().firstOrNull { it.isNotBlank() }?.trim()
                            if (winId != null) {
                                Log.i(TAG, "Xournal++ window visible. Injecting Ctrl+Comma shortcut...")
                                supervisor.runBinary(
                                    listOf(
                                        xdotoolBin.absolutePath,
                                        "windowactivate",
                                        "--sync",
                                        winId,
                                        "key",
                                        "--clearmodifiers",
                                        "ctrl+comma"
                                    )
                                )
                                shortcutInjected = true
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Exception during preferences shortcut check (attempt $attempts)", e)
                }
                delay(400.milliseconds)
            }

            if (!preferencesOpened) {
                delay(800.milliseconds)
                preferencesOpened = isPreferencesWindowOpen()
            }

            // Phase 2: Monitor for dismissal (OK / Cancel) and auto-exit if no note was opened
            if (preferencesOpened) {
                Log.i(TAG, "Monitoring Preferences dialog for OK / Cancel dismissal...")
                while (isSessionRunning) {
                    delay(800.milliseconds)
                    if (!isPreferencesWindowOpen()) {
                        Log.i(TAG, "Preferences dialog dismissed by user.")
                        env.checkAndOverrideAutoloadPreference()
                        val currentTitle = supervisor.documentTitle.value
                        val cleanTitle = currentTitle?.removePrefix("*")?.removeSuffix("*")?.trim()
                        val isDefaultUntitled = cleanTitle.isNullOrBlank() ||
                                cleanTitle.equals("New Note", ignoreCase = true) ||
                                cleanTitle.equals("Unsaved Document", ignoreCase = true) ||
                                cleanTitle.equals("Untitled", ignoreCase = true)

                        if (isDefaultUntitled) {
                            Log.i(TAG, "No active note in progress; auto-closing canvas session.")
                            requestCloseSession()
                            delay(500.milliseconds)
                            if (isSessionRunning) {
                                supervisor.triggerXournalExit()
                            }
                        } else {
                            Log.i(TAG, "Active note '$currentTitle' in progress; keeping canvas session open.")
                        }
                        break
                    }
                }
            }
        }
    }

    private var imeServer: android.net.LocalServerSocket? = null
    private var imeServerRunning = false

    private var audioBridgeServer: AudioBridgeServer? = null
    var onAudioPermissionRequired: (() -> Unit)? = null
    var onAudioRecordingStateChanged: ((Boolean) -> Unit)? = null

    private fun startAudioBridgeServer() {
        try {
            audioBridgeServer?.stop()
            val server = AudioBridgeServer(
                context = context,
                onPermissionRequired = { onAudioPermissionRequired?.invoke() },
                onRecordingStateCallback = { recording -> onAudioRecordingStateChanged?.invoke(recording) }
            )
            if (server.start()) {
                audioBridgeServer = server
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to start AAudio bridge server", e)
        }
    }

    fun updateAudioInputChannels(channels: Int) {
        audioBridgeServer?.updateInputChannels(channels)
    }

    fun refreshAudioInputRouting() {
        audioBridgeServer?.refreshInputRouting()
    }

    fun isAudioRecordingActive(): Boolean = audioBridgeServer?.isRecording?.value == true

    private fun startImeBridgeServer(lorieView: LorieView) {
        scope.launch(Dispatchers.IO) {
            try {
                imeServer?.close()
                val server = android.net.LocalServerSocket("aournal_ime_bridge")
                imeServer = server
                imeServerRunning = true
                Log.i(TAG, "IME focus bridge server listening on @aournal_ime_bridge")

                while (imeServerRunning && isSessionRunning) {
                    try {
                        val client = server.accept()
                        val peerUid = try {
                            client.peerCredentials.uid
                        } catch (_: Exception) {
                            -1
                        }
                        if (peerUid != android.os.Process.myUid()) {
                            Log.w(TAG, "Rejected IME bridge connection from unauthorized uid=$peerUid")
                            try { client.close() } catch (_: Exception) {}
                            continue
                        }
                        scope.launch(Dispatchers.IO) {
                            try {
                                client.inputStream.bufferedReader().use { reader ->
                                    var line: String? = reader.readLine()
                                    while (line != null && isSessionRunning) {
                                        val cmd = line.trim()
                                        Log.i(TAG, "IME focus bridge received: '$cmd'")
                                        val prefs = AppPreferences.getGeneralPrefs(context)
                                        val autoShowEnabled = prefs.getBoolean("pref_auto_show_ime_on_focus", true)

                                        if (autoShowEnabled) {
                                            if (cmd == "FOCUS_IN") {
                                                withContext(Dispatchers.Main) {
                                                    lorieView.requestFocus()
                                                    lorieView.isKeyboardVisible = true
                                                    (context as? android.app.Activity)?.let { act ->
                                                        androidx.core.view.WindowCompat.getInsetsController(
                                                            act.window,
                                                            act.window.decorView
                                                        )
                                                            .show(androidx.core.view.WindowInsetsCompat.Type.ime())
                                                    }
                                                }
                                            } else if (cmd == "FOCUS_OUT") {
                                                withContext(Dispatchers.Main) {
                                                    lorieView.isKeyboardVisible = false
                                                    (context as? android.app.Activity)?.let { act ->
                                                        androidx.core.view.WindowCompat.getInsetsController(
                                                            act.window,
                                                            act.window.decorView
                                                        )
                                                            .hide(androidx.core.view.WindowInsetsCompat.Type.ime())
                                                    }
                                                }
                                            }
                                        }
                                        line = reader.readLine()
                                    }
                                }
                            } catch (e: Exception) {
                                if (e is CancellationException) throw e
                                // Client socket closed
                            }
                        }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        break
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w(TAG, "Failed to start IME focus bridge server", e)
            }
        }
    }

    val documentTitle: kotlinx.coroutines.flow.StateFlow<String?>
        get() = supervisor.documentTitle

    val activePromptTitle: kotlinx.coroutines.flow.StateFlow<String?>
        get() = supervisor.activePromptTitle

    val activeWindowId: kotlinx.coroutines.flow.StateFlow<String?>
        get() = supervisor.activeWindowId

    val lastActiveDocumentId: kotlinx.coroutines.flow.StateFlow<String?>
        get() = supervisor.lastActiveDocumentId

    val openWindows: kotlinx.coroutines.flow.StateFlow<List<ProcessSupervisor.X11WindowInfo>>
        get() = supervisor.openWindows

    val isModalOrDialogOpenFlow: kotlinx.coroutines.flow.StateFlow<Boolean>
        get() = supervisor.isModalOrDialogOpen

    fun switchToWindow(windowId: String): Boolean {
        if (!isSessionRunning) return false
        val success = supervisor.activateWindow(windowId)
        if (success) {
            val wins = supervisor.openWindows.value
            wins.find { it.id == windowId }?.let { target ->
                ActiveSessionTracker.updateTitle(context, env, target.title)
            }
        }
        return success
    }

    fun queryOpenWindows(): List<ProcessSupervisor.X11WindowInfo> {
        return supervisor.queryOpenWindows()
    }

    fun closeSpecificWindow(windowId: String): Boolean {
        if (!isSessionRunning) return false
        return supervisor.closeWindow(windowId)
    }

    fun setOnProcessExitListener(listener: () -> Unit) {
        supervisor.setOnXournalExitListener(listener)
    }

    suspend fun isModalOrDialogOpen(): Boolean = withContext(Dispatchers.IO) {
        supervisor.getVisibleXournalDialogWindowIds().isNotEmpty()
    }

    fun dismissTopDialogOrModal() {
        if (!isSessionRunning) return
        scope.launch(Dispatchers.IO) {
            val dialogIds = supervisor.getVisibleXournalDialogWindowIds()
            val topWid = dialogIds.lastOrNull()
            val xdotoolBin = env.resolveExecutable("xdotool")
            if (topWid != null && xdotoolBin.exists() && xdotoolBin.canExecute()) {
                Log.i(TAG, "Dismissing top dialog window $topWid via Escape...")
                supervisor.runBinary(listOf(xdotoolBin.absolutePath, "windowactivate", "--sync", topWid))
                supervisor.runBinary(
                    listOf(xdotoolBin.absolutePath, "key", "--window", topWid, "--clearmodifiers", "Escape")
                )
            } else if (xdotoolBin.exists() && xdotoolBin.canExecute()) {
                supervisor.runBinary(
                    listOf(xdotoolBin.absolutePath, "key", "--clearmodifiers", "Escape")
                )
            }
        }
    }

    var shortcutInjector: ((String) -> Unit)? = null

    fun injectShortcut(shortcut: String) {
        if (!isSessionRunning) return
        val injector = shortcutInjector
        if (injector != null) {
            injector(shortcut)
            return
        }
        scope.launch(Dispatchers.IO) {
            val xdotoolBin = env.resolveExecutable("xdotool")
            if (!xdotoolBin.exists() || !xdotoolBin.canExecute()) {
                Log.w(TAG, "xdotool not available at ${xdotoolBin.absolutePath}, cannot send shortcut $shortcut")
                return@launch
            }

            Log.i(TAG, "Injecting shortcut '$shortcut' via xdotool...")

            val searchQueries = listOf(
                listOf("search", "--onlyvisible", "--class", "xournalpp"),
                listOf("search", "--onlyvisible", "--class", "xournal"),
                listOf("search", "--onlyvisible", "--name", "Xournal"),
                listOf("search", "--onlyvisible", "--classname", "xournalpp")
            )

            val windowIds = mutableListOf<String>()

            for (query in searchQueries) {
                val cmd = mutableListOf(xdotoolBin.absolutePath).apply { addAll(query) }
                val (code, out) = supervisor.runBinary(cmd)
                if (code == 0 && out.isNotBlank()) {
                    val ids = out.trim().lines().map { it.trim() }.filter { it.isNotEmpty() }
                    if (ids.isNotEmpty()) {
                        windowIds.addAll(ids)
                        break
                    }
                }
            }

            if (windowIds.isNotEmpty()) {
                val mainWid = windowIds.first()
                Log.i(TAG, "Activating window $mainWid for shortcut $shortcut...")
                supervisor.runBinary(listOf(xdotoolBin.absolutePath, "windowactivate", "--sync", mainWid))
                delay(50.milliseconds)
            }
            Log.i(TAG, "Sending shortcut $shortcut via XTEST...")
            supervisor.runBinary(
                listOf(xdotoolBin.absolutePath, "key", "--clearmodifiers", shortcut)
            )
        }
    }

    fun openNoteInNewWindow(filePath: String) {
        if (!isSessionRunning) return
        scope.launch(Dispatchers.IO) {
            Log.i(TAG, "Opening note in new window within existing session: $filePath")
            recordSessionNoteSnapshot(filePath)
            val proc = supervisor.startXournal(filePath)
            if (proc != null) {
                val newCount = supervisor.getActiveXournalCount()
                ActiveSessionTracker.updateWindowCount(context, env, newCount)
                ActiveSessionTracker.updateTitle(context, env, File(filePath).name)
            }
        }
    }



    /**
     * Attempts to close all open X11 windows in parallel.
     * If conflicting windows targeting the same file are detected, parallel close aborts immediately
     * and dispatches [onConflictDetected].
     * If a GTK "Save changes" confirmation appears, it automatically confirms the save.
     * If a blocking file chooser ("Save As") appears or cannot be auto-confirmed, dispatches [onPromptBlocking].
     */
    fun initiateParallelClose(
        onAllClosed: () -> Unit,
        onConflictDetected: (fileName: String, targetWindowId: String) -> Unit,
        onPromptBlocking: () -> Unit = {}
    ) {
        if (!isSessionRunning) {
            onAllClosed()
            return
        }

        scope.launch(ioDispatcher) {
            Log.i(TAG, "Starting parallel close evaluation...")
            // 1. Conflict Check across open windows
            val workspaceState = ActiveWorkspaceTracker.getWorkspaceState(env.tmpDir)
            if (workspaceState != null) {
                val windowsWithFiles = workspaceState.windows.filter { !it.filePath.isNullOrBlank() }
                val duplicatePath = windowsWithFiles
                    .groupBy { it.filePath }
                    .filter { it.value.size > 1 }
                    .entries.firstOrNull()

                if (duplicatePath != null) {
                    val conflictingName = File(duplicatePath.key ?: "").name
                    val targetWid = duplicatePath.value.first().id
                    Log.w(TAG, "Conflict detected: Multiple windows open for $conflictingName")
                    withContext(mainDispatcher) {
                        onConflictDetected(conflictingName, targetWid)
                    }
                    return@launch
                }
            }

            val windowIds = supervisor.getVisibleXournalWindowIds()
            if (windowIds.isEmpty()) {
                Log.i(TAG, "No visible Xournal++ windows to close.")
                withContext(mainDispatcher) {
                    onAllClosed()
                }
                return@launch
            }

            Log.i(TAG, "Dispatching parallel close signals to ${windowIds.size} windows: $windowIds")
            for (wid in windowIds) {
                supervisor.closeWindow(wid)
            }

            // Monitor parallel closing and handle any save confirmation dialogs automatically
            val pollStart = System.currentTimeMillis()

            while (isSessionRunning && supervisor.isXournalRunning()) {
                delay(50.milliseconds)
                val remainingWindows = supervisor.getVisibleXournalWindowIds()
                if (remainingWindows.isEmpty()) {
                    Log.i(TAG, "All windows successfully closed in parallel.")
                    break
                }

                val dialogs = supervisor.getVisibleXournalDialogWindowIds()
                if (dialogs.isNotEmpty()) {
                    var handledAny = false
                    for (diagWid in dialogs) {
                        if (supervisor.confirmSaveDialog(diagWid)) {
                            handledAny = true
                            delay(120.milliseconds)
                        }
                    }
                    if (!handledAny) {
                        Log.i(TAG, "Unconfirmed dialog detected during parallel close. Requesting user input.")
                        withContext(mainDispatcher) {
                            onPromptBlocking()
                        }
                        return@launch
                    }
                }

                if (System.currentTimeMillis() - pollStart > 3000) {
                    Log.w(TAG, "Parallel close timeout reached. Remaining: $remainingWindows")
                    withContext(mainDispatcher) {
                        onPromptBlocking()
                    }
                    return@launch
                }
            }

            Log.i(TAG, "Parallel close completed. Finalizing session exit.")
            withContext(mainDispatcher) {
                onAllClosed()
            }
        }
    }

    /**
     * Sequentially closes all open Xournal++ windows, automatically confirming GTK "Save changes"
     * prompts for modified documents. If any unexpected or blocking dialog (such as "Save As"
     * for an untitled document, Preferences, or duplicate-file conflict) prevents closing,
     * aborts immediately without force-killing unsaved work and invokes [onBlocked].
     */
    fun initiateAutoSaveAndClose(
        onAllClosed: () -> Unit,
        onBlocked: (reason: String) -> Unit
    ) {
        if (!isSessionRunning) {
            onAllClosed()
            return
        }

        scope.launch(ioDispatcher) {
            Log.i(TAG, "Starting sequential auto-save-and-close for quota protection...")
            if (!supervisor.isXournalRunning()) {
                withContext(mainDispatcher) {
                    onAllClosed()
                }
                return@launch
            }

            // Fail safely if multiple windows share the same document path
            val workspaceState = ActiveWorkspaceTracker.getWorkspaceState(env.tmpDir)
            if (workspaceState != null) {
                val duplicatePath = workspaceState.windows
                    .filter { !it.filePath.isNullOrBlank() }
                    .groupBy { it.filePath }
                    .any { it.value.size > 1 }
                if (duplicatePath) {
                    Log.w(TAG, "Auto-save-and-close blocked: duplicate open windows share the same file.")
                    withContext(mainDispatcher) {
                        onBlocked("Multiple open windows share the same file")
                    }
                    return@launch
                }
            }

            // Do not attempt closing if an unrelated dialog is already blocking Xournal++
            val preExistingDialogs = supervisor.getVisibleXournalDialogWindowIds()
            if (preExistingDialogs.isNotEmpty()) {
                Log.w(TAG, "Auto-save-and-close blocked: pre-existing dialog(s) $preExistingDialogs")
                withContext(mainDispatcher) {
                    onBlocked("An open dialog requires user attention")
                }
                return@launch
            }

            while (isSessionRunning && supervisor.isXournalRunning()) {
                val windowIds = supervisor.getVisibleXournalWindowIds()
                if (windowIds.isEmpty()) {
                    Log.i(TAG, "All Xournal++ windows auto-saved and closed.")
                    break
                }

                val targetWid = windowIds.first()
                Log.i(TAG, "Auto-closing window $targetWid...")
                supervisor.activateWindow(targetWid)
                delay(50.milliseconds)
                supervisor.closeWindow(targetWid)

                val pollStart = System.currentTimeMillis()
                val confirmedDialogs = mutableSetOf<String>()
                var blockReason: String? = null

                while (isSessionRunning && supervisor.isXournalRunning()) {
                    delay(50.milliseconds)
                    val remainingWindows = supervisor.getVisibleXournalWindowIds()
                    if (!remainingWindows.contains(targetWid)) {
                        Log.i(TAG, "Window $targetWid saved/closed cleanly.")
                        break
                    }

                    val dialogs = supervisor.getVisibleXournalDialogWindowIds()
                    if (dialogs.isNotEmpty()) {
                        for (diagWid in dialogs) {
                            if (diagWid in confirmedDialogs) {
                                // Previously confirmed dialog (or replacement) is still open after grace window
                                continue
                            }
                            if (supervisor.confirmSaveDialog(diagWid)) {
                                confirmedDialogs.add(diagWid)
                                delay(150.milliseconds)
                            } else {
                                blockReason = "A save-as or non-confirmation dialog requires user input"
                                break
                            }
                        }
                        if (blockReason != null) break
                    }

                    if (System.currentTimeMillis() - pollStart > 3000L) {
                        blockReason = if (dialogs.isNotEmpty()) {
                            "Save confirmation dialog did not close in time"
                        } else {
                            "Window $targetWid did not close in time"
                        }
                        break
                    }
                }

                if (blockReason != null) {
                    Log.w(TAG, "Auto-save-and-close aborted: $blockReason")
                    withContext(mainDispatcher) {
                        onBlocked(blockReason)
                    }
                    return@launch
                }

                delay(50.milliseconds)
            }

            withContext(mainDispatcher) {
                onAllClosed()
            }
        }
    }

    fun initiateFocusAwareSequentialClose(
        onAllClosed: () -> Unit,
        onAborted: () -> Unit,
        onPromptBlocking: () -> Unit = {}
    ) {
        if (!isSessionRunning) {
            onAllClosed()
            return
        }

        scope.launch(Dispatchers.IO) {
            Log.i(TAG, "Starting focus-aware sequential close...")
            val xdotoolBin = env.resolveExecutable("xdotool")
            if (!xdotoolBin.exists() || !xdotoolBin.canExecute()) {
                Log.w(TAG, "xdotool not available, falling back to soft exit")
                requestCloseSession()
                return@launch
            }

            while (isSessionRunning && supervisor.isXournalRunning()) {
                val windowIds = supervisor.getVisibleXournalWindowIds()
                if (windowIds.isEmpty()) {
                    Log.i(TAG, "No more visible Xournal++ windows detected.")
                    break
                }

                val targetWid = windowIds.first()
                Log.i(TAG, "Focusing window $targetWid for sequential close...")
                supervisor.activateWindow(targetWid)
                delay(40.milliseconds)

                // Inject Ctrl+Q ONCE to the focused window using XTEST (no --window)
                Log.i(TAG, "Sending Ctrl+Q once to active window $targetWid via XTEST...")
                supervisor.runBinary(
                    listOf(xdotoolBin.absolutePath, "key", "--clearmodifiers", "ctrl+q")
                )

                // Wait for the window to either close, or for a save prompt dialog to appear
                var userAborted = false
                var promptNotified = false
                val pollStart = System.currentTimeMillis()

                while (isSessionRunning) {
                    delay(50.milliseconds)
                    val currentWindows = supervisor.getVisibleXournalWindowIds()
                    if (!currentWindows.contains(targetWid)) {
                        Log.i(TAG, "Window $targetWid has closed.")
                        break
                    }

                    if (currentWindows.size > 1) {
                        // Dialog/prompt detected! Immediately notify
                        if (!promptNotified) {
                            promptNotified = true
                            withContext(Dispatchers.Main) {
                                onPromptBlocking()
                            }
                        }
                        delay(200.milliseconds)
                    } else if (promptNotified) {
                        // Prompt was open and was dismissed without window closing -> user cancelled exit
                        Log.i(TAG, "Prompt dismissed without closing window. Exit aborted.")
                        userAborted = true
                        break
                    } else if (System.currentTimeMillis() - pollStart > 900) {
                        // If no prompt appeared and window didn't close after grace period, abort
                        userAborted = true
                        break
                    }
                }

                if (userAborted) {
                    Log.i(TAG, "Sequential close aborted by user.")
                    withContext(Dispatchers.Main) {
                        onAborted()
                    }
                    return@launch
                }

                delay(50.milliseconds)
            }

            Log.i(TAG, "All windows closed. Finalizing session exit.")
            withContext(Dispatchers.Main) {
                onAllClosed()
            }
        }
    }

    fun requestCloseSession() {
        injectShortcut("ctrl+q")
    }

    fun stopSession(): Boolean {
        if (!isSessionRunning) return false
        Log.i(TAG, "Stopping canvas session...")
        imeServerRunning = false
        try {
            imeServer?.close()
            imeServer = null
        } catch (e: Exception) {
            // Ignore
        }
        try {
            audioBridgeServer?.stop()
            audioBridgeServer = null
        } catch (e: Exception) {
            // Ignore
        }
        AudioBridgeServer.writeActiveNoteTag(context, null)
        supervisor.terminateAll()
        File(env.tmpDir, ".X0-lock").delete()
        File(env.tmpDir, ".X11-unix/X0").delete()
        ActiveSessionTracker.clearActiveSession(context, env)
        ActiveWorkspaceTracker.clearWorkspaceState(context, env)

        val autoDeletedPaths = try {
            val autoDeleteEnabled = AppPreferences.getGeneralPrefs(context)
                .getBoolean(AppPreferences.PREF_KEY_AUTO_DELETE_EMPTY_NOTES_ON_CLOSE, false)
            if (autoDeleteEnabled && sessionNoteSnapshots.isNotEmpty()) {
                val snapshots = sessionNoteSnapshots.toMap()
                sessionNoteSnapshots.clear()
                emptyNoteAutoCleanupHandler?.invoke(env.getNotesDirectory(), snapshots).orEmpty()
            } else {
                sessionNoteSnapshots.clear()
                emptyList()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed during empty note auto-cleanup on session close", e)
            sessionNoteSnapshots.clear()
            emptyList()
        }

        try {
            val closedIntent = android.content.Intent(ACTION_SESSION_CLOSED)
                .setPackage(context.packageName)
            if (autoDeletedPaths.isNotEmpty()) {
                closedIntent.putStringArrayListExtra(
                    EXTRA_AUTO_DELETED_EMPTY_PATHS,
                    ArrayList(autoDeletedPaths)
                )
            }
            context.sendBroadcast(closedIntent)
        } catch (_: Exception) {
        }
        if (isPreferencesSession) {
            env.clearQuarantinedEmergencySave()
            val emergencyFile = File(env.xournalConfigDir, "emergencysave.xopp")
            if (emergencyFile.exists()) {
                emergencyFile.delete()
            }
        }
        env.checkAndOverrideAutoloadPreference()
        isSessionRunning = false
        NotesHomeConfigManager.sync(context, env)
        return true
    }
}

