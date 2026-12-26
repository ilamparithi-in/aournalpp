package dev.ilamparithi.aournalpp

import android.app.Activity
import android.content.Context
import android.content.Intent
import dev.ilamparithi.aournalpp.R
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import dev.ilamparithi.aournalpp.runtime.ActiveWorkspaceTracker
import dev.ilamparithi.aournalpp.utils.WindowPreviewManager
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.DragEvent
import android.view.KeyEvent
import android.view.PixelCopy
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.layout.fillMaxSize
import androidx.lifecycle.lifecycleScope
import com.termux.x11.LorieView
import com.termux.x11.input.InputEventSender
import com.termux.x11.input.LenovoPenButtonMapper
import com.termux.x11.input.TouchInputHandler
import android.annotation.SuppressLint
import dev.ilamparithi.aournalpp.data.AppPreferences
import dev.ilamparithi.aournalpp.data.DocumentRepository
import dev.ilamparithi.aournalpp.data.X11Preferences
import dev.ilamparithi.aournalpp.runtime.CanvasSessionManager
import dev.ilamparithi.aournalpp.runtime.CanvasSessionService
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import dev.ilamparithi.aournalpp.runtime.MainProcessBridgeService
import dev.ilamparithi.aournalpp.runtime.ProcessSupervisor
import dev.ilamparithi.aournalpp.ui.canvas.CanvasScreen
import dev.ilamparithi.aournalpp.ui.theme.AournalTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds
import java.io.ByteArrayOutputStream
import java.io.File

class CanvasActivity : ComponentActivity() {

    companion object {
        const val EXTRA_NOTE_PATH = "dev.ilamparithi.aournalpp.extra.NOTE_PATH"
        const val EXTRA_OPEN_PREFERENCES = "dev.ilamparithi.aournalpp.extra.OPEN_PREFERENCES"
        const val EXTRA_OPEN_PREFS_ALIAS = "EXTRA_OPEN_PREFERENCES"
        const val EXTRA_TRIGGER_APP_EXIT = "dev.ilamparithi.aournalpp.extra.TRIGGER_APP_EXIT"
        const val EXTRA_TARGET_WINDOW_ID = "dev.ilamparithi.aournalpp.extra.TARGET_WINDOW_ID"
        const val EXTRA_ENTRY_SNAPSHOT_PATH = "dev.ilamparithi.aournalpp.extra.ENTRY_SNAPSHOT_PATH"

        @Volatile
        private var instance: CanvasActivity? = null

        internal fun currentInstance(): CanvasActivity? = instance

        fun handleBackgroundCloseRequest() {
            instance?.requestBackgroundClose()
        }

        fun executeParallelCloseFromReceiver(context: Context) {
            val inst = instance
            if (inst != null) {
                inst.sessionManager.initiateParallelClose(
                    onAllClosed = {
                        val broadcastSent = inst.sessionManager.stopSession()
                        inst.runOnUiThread {
                            if (!broadcastSent) {
                                inst.sendBroadcast(Intent("dev.ilamparithi.aournalpp.ACTION_SESSION_CLOSED").setPackage(inst.packageName))
                            }
                            inst.finish()
                        }
                    },
                    onConflictDetected = { noteName, targetWid ->
                        inst.runOnUiThread {
                            val bringToFront = Intent(inst, CanvasActivity::class.java).apply {
                                putExtra(EXTRA_TARGET_WINDOW_ID, targetWid)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                            }
                            inst.startActivity(bringToFront)
                        }
                        val conflictBroadcast = Intent(CanvasCommandReceiver.ACTION_PARALLEL_CLOSE_CONFLICT).apply {
                            setPackage(inst.packageName)
                            putExtra("conflicting_note", noteName)
                            putExtra("target_wid", targetWid)
                        }
                        inst.sendBroadcast(conflictBroadcast)
                    },
                    onPromptBlocking = {
                        inst.runOnUiThread {
                            val bringToFront = Intent(inst, CanvasActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                            }
                            inst.startActivity(bringToFront)
                        }
                        val blockingBroadcast = Intent(CanvasCommandReceiver.ACTION_PARALLEL_CLOSE_BLOCKING).apply {
                            setPackage(inst.packageName)
                        }
                        inst.sendBroadcast(blockingBroadcast)
                    }
                )
            } else {
                context.sendBroadcast(Intent("dev.ilamparithi.aournalpp.ACTION_SESSION_CLOSED").setPackage(context.packageName))
            }
        }

        fun executeSaveWindowFromReceiver(context: Context, targetWindowId: String) {
            val inst = instance
            if (inst != null && inst.isSupervisorInitialized() && inst.sessionManager.isSessionRunning) {
                inst.saveWindowForShare(targetWindowId)
            } else {
                val failedBroadcast = Intent(CanvasCommandReceiver.ACTION_SAVE_WINDOW_UNABLE_TO_SEND).apply {
                    setPackage(context.packageName)
                    putExtra("target_window_id", targetWindowId)
                    putExtra("reason", "Canvas session not running")
                }
                context.sendBroadcast(failedBroadcast)
            }
        }

        fun executeCloseWindowFromReceiver(context: Context, targetWindowId: String) {
            val inst = instance
            if (inst != null && inst.isSupervisorInitialized() && inst.sessionManager.isSessionRunning) {
                inst.lifecycleScope.launch(Dispatchers.IO) {
                    inst.sessionManager.closeSpecificWindow(targetWindowId)
                    delay(350.milliseconds)
                    if (inst.sessionManager.isModalOrDialogOpen()) {
                        inst.runOnUiThread {
                            val bringToFront = Intent(inst, CanvasActivity::class.java).apply {
                                putExtra(EXTRA_TARGET_WINDOW_ID, targetWindowId)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                            }
                            inst.startActivity(bringToFront)
                            dev.ilamparithi.aournalpp.ui.common.AppToastController.show("Save or discard changes to exit")
                        }
                    }
                }
            }
        }

        fun executeForceCloseFromReceiver(context: Context) {
            val inst = instance
            if (inst != null) {
                inst.sessionManager.stopSession()
                inst.runOnUiThread {
                    try {
                        inst.sendBroadcast(Intent("dev.ilamparithi.aournalpp.ACTION_SESSION_CLOSED").setPackage(inst.packageName))
                    } catch (e: Exception) {
                        Log.w("CanvasActivity", "Failed to send ACTION_SESSION_CLOSED broadcast", e)
                    }
                    inst.finish()
                }
            } else {
                try {
                    context.sendBroadcast(Intent("dev.ilamparithi.aournalpp.ACTION_SESSION_CLOSED").setPackage(context.packageName))
                } catch (e: Exception) {
                    Log.w("CanvasActivity", "Failed to send ACTION_SESSION_CLOSED broadcast", e)
                }
            }
        }

        fun notifyPreferenceChanged(key: String) {
            instance?.onPreferenceChanged(key)
        }

        fun notifyFolderMetaChanged() {
            instance?.let { act ->
                act.runOnUiThread {
                    act.folderMetaVersionState.intValue++
                }
            }
        }

        fun notifySyncStateChanged(isSyncing: Boolean) {
            instance?.let { act ->
                act.runOnUiThread {
                    act.isSyncRunningState.value = isSyncing
                }
            }
        }
    }

    internal val preferenceUpdateVersionState = mutableIntStateOf(0)
    internal val folderMetaVersionState = mutableIntStateOf(0)
    internal val isSyncRunningState = mutableStateOf(false)

    @Volatile
    private var lastMicPermissionPromptMs = 0L
    internal val showMicSettingsDialogState = mutableStateOf(false)

    private val recordAudioPermissionLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            val shouldShowRationale = shouldShowRequestPermissionRationale(android.Manifest.permission.RECORD_AUDIO)
            if (!shouldShowRationale) {
                showMicPermissionSettingsDialog()
            } else {
                dev.ilamparithi.aournalpp.ui.common.AppToastController.show(this.getString(R.string.audio_permission_denied_toast))
            }
        }
    }

    private fun handleAudioPermissionRequired() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (showMicSettingsDialogState.value || now - lastMicPermissionPromptMs < 1500L) return
        lastMicPermissionPromptMs = now

        val hasPerm = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        val appPrefs = dev.ilamparithi.aournalpp.runtime.AppPreferences(this)
        val wasRequested = appPrefs.wasMicPermissionRequested()
        val shouldShowRationale = shouldShowRequestPermissionRationale(android.Manifest.permission.RECORD_AUDIO)

        when (
            dev.ilamparithi.aournalpp.runtime.AudioBridgePolicy.decideMicPermissionAction(
                hasPermission = hasPerm,
                wasRequestedBefore = wasRequested,
                shouldShowRationale = shouldShowRationale
            )
        ) {
            dev.ilamparithi.aournalpp.runtime.AudioBridgePolicy.MicPermissionAction.ALLOW -> Unit
            dev.ilamparithi.aournalpp.runtime.AudioBridgePolicy.MicPermissionAction.REQUEST_RUNTIME -> {
                appPrefs.setMicPermissionRequested(true)
                recordAudioPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
            }
            dev.ilamparithi.aournalpp.runtime.AudioBridgePolicy.MicPermissionAction.OPEN_APP_SETTINGS -> {
                showMicPermissionSettingsDialog()
            }
        }
    }

    private fun showMicPermissionSettingsDialog() {
        if (isFinishing || isDestroyed || showMicSettingsDialogState.value) return
        showMicSettingsDialogState.value = true
    }

    fun applyFullscreenMode(isFullscreen: Boolean) {
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        if (isFullscreen) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                window.attributes.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                window.attributes.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
            }
            insetsController.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    fun applyScreenIdleTimeout(idleTimeoutMode: String) {
        when (idleTimeoutMode) {
            "never" -> window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            "system" -> window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else -> window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    fun onPreferenceChanged(key: String) {
        runOnUiThread {
            preferenceUpdateVersionState.intValue++
            val prefs = X11Preferences.createLoriePrefs(this)
            val x11Prefs = X11Preferences.getPrefs(this)

            when (key) {
                X11Preferences.KEY_FULLSCREEN -> {
                    applyFullscreenMode(x11Prefs.getBoolean(X11Preferences.KEY_FULLSCREEN, false))
                }
                X11Preferences.KEY_SCREEN_IDLE_TIMEOUT -> {
                    applyScreenIdleTimeout(x11Prefs.getString(X11Preferences.KEY_SCREEN_IDLE_TIMEOUT, "system") ?: "system")
                }
                "displayResolutionMode", "displayScale", "displayStretch", "adjustResolution" -> {
                    activeLorieView?.reloadPreferences(prefs)
                    activeLorieView?.requestLayout()
                }
                "displayFilteringMode", "clipboardEnable", "zoomFollowsCursor" -> {
                    activeLorieView?.reloadPreferences(prefs)
                }
                "touchMode", "capturedPointerSpeedFactor", "transformCapturedPointer",
                "tapToMove", "invertScrolling", "scaleTouchpad", "stylusIsMouse", "stylusButtonContactModifierMode" -> {
                    inputHandler?.reloadPreferences(prefs)
                }
                dev.ilamparithi.aournalpp.runtime.AppPreferences.PREF_KEY_AUDIO_INPUT_CHANNELS,
                dev.ilamparithi.aournalpp.runtime.AppPreferences.PREF_KEY_AUDIO_INPUT_DEVICE_MODE -> {
                    sessionManager.refreshAudioInputRouting()
                }
                dev.ilamparithi.aournalpp.runtime.AppPreferences.PREF_KEY_AUDIO_BITRATE_KBPS -> {
                    val kbps = dev.ilamparithi.aournalpp.runtime.AppPreferences(this).getAudioBitrateKbps()
                    dev.ilamparithi.aournalpp.runtime.AudioBridgeServer.writeAudioQuality(this, kbps)
                }
                else -> {
                    if (key.startsWith("lenovo_pen_") || key.startsWith("pref_lenovo_pen_")) {
                        penMapper?.reloadPreferences(prefs)
                    }
                }
            }
        }
    }

    fun triggerCloudSync() {
        isSyncRunningState.value = true
        val backupPrefs = dev.ilamparithi.aournalpp.backup.worker.BackupPreferences(this)
        val intent = Intent(this, dev.ilamparithi.aournalpp.backup.worker.BackupRetryReceiver::class.java).apply {
            action = dev.ilamparithi.aournalpp.backup.worker.BackupRetryReceiver.ACTION_TRIGGER_SYNC
            putExtra(dev.ilamparithi.aournalpp.backup.worker.BackupRetryReceiver.EXTRA_WIFI_ONLY, backupPrefs.isWifiOnlyEnabled)
            setPackage(packageName)
        }
        sendBroadcast(intent)
    }

    override fun onStart() {
        super.onStart()
        CanvasSessionService.setForegroundState(this, true)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !isFinishing) {
            CanvasSessionService.setForegroundState(this, false)
        }
    }

    override fun onResume() {
        super.onResume()
        preferenceUpdateVersionState.intValue++
        folderMetaVersionState.intValue++
        isSyncRunningState.value = File(cacheDir, "sync_active.flag").exists()
    }

    override fun onPause() {
        super.onPause()
        activeLorieView?.let { view ->
            val surfaceView = view.pictureView
            if (surfaceView.width > 0 && surfaceView.height > 0 && surfaceView.holder.surface?.isValid == true) {
                try {
                    val bmp = createBitmap(surfaceView.width, surfaceView.height)
                    PixelCopy.request(surfaceView, bmp, { res ->
                        if (res == PixelCopy.SUCCESS) {
                            lifecycleScope.launch(Dispatchers.IO) {
                                val openWins = supervisor.queryOpenWindows()
                                val activeWin = openWins.firstOrNull { it.isActive } ?: openWins.firstOrNull()
                                if (activeWin != null) {
                                    WindowPreviewManager.savePreview(env.tmpDir, activeWin.id, bmp)
                                }
                                for ((winId) in openWins) {
                                    if (openWins.size == 1) {
                                        WindowPreviewManager.savePreview(env.tmpDir, winId, bmp)
                                    }
                                }
                                WindowPreviewManager.saveStageComposite(env.tmpDir, bmp)
                                ActiveWorkspaceTracker.getWorkspaceState(env.tmpDir)?.let { state ->
                                    ActiveWorkspaceTracker.setWorkspaceState(env.tmpDir, state.copy(previewTimestamp = System.currentTimeMillis()))
                                }
                            }
                        }
                    }, Handler(Looper.getMainLooper()))
                } catch (e: Exception) {
                    Log.w("CanvasActivity", "Failed to capture preview in onPause", e)
                }
            }
        }
    }

    internal lateinit var env: LinuxEnvironment
    internal lateinit var supervisor: ProcessSupervisor
    fun isSupervisorInitialized(): Boolean = ::supervisor.isInitialized
    internal lateinit var sessionManager: CanvasSessionManager
    internal var inputHandler: TouchInputHandler? = null
    internal var inputSender: InputEventSender? = null
    internal var penMapper: LenovoPenButtonMapper? = null
    internal var activeLorieView: LorieView? = null
    internal var hardwareAltTabHandler: ((forward: Boolean, hasWindowFocus: Boolean) -> Unit)? = null
    internal var targetWindowRequestHandler: ((windowId: String) -> Unit)? = null
    internal var canCaptureSingleFullViewportPreview: (() -> String?)? = null
    private var consumingAltTabUp = false

    internal val showEmergencyForceCloseDialogState = mutableStateOf(false)
    internal val isKeyboardOpenState = mutableStateOf(false)
    internal val entrySnapshotPathState = mutableStateOf<String?>(null)
    private val closePressTimestamps = mutableListOf<Long>()

    private var cameraTempFile: File? = null
    private val cameraLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val file = cameraTempFile
        if (success && file != null && file.exists() && file.length() > 0L) {
            processAndPasteCameraImage(file)
        } else if (file != null && file.exists() && file.length() == 0L) {
            runCatching { file.delete() }
        }
    }

    private val galleryLauncher = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            processAndPasteImageUri(uri)
        }
    }

    private val fileLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            processAndPasteImageUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        instance = this
        bindMainProcessBridge()
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleSmartBackPress()
            }
        })

        // Initialize X11 preferences with defaults (e.g. Direct Touch)
        X11Preferences.initDefaults(this)
        val x11Prefs = X11Preferences.getPrefs(this)

        applyFullscreenMode(x11Prefs.getBoolean(X11Preferences.KEY_FULLSCREEN, false))

        // Ensure window manager does not pan or push the activity when keyboard appears
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)

        // Screen idle timeout configuration
        applyScreenIdleTimeout(x11Prefs.getString(X11Preferences.KEY_SCREEN_IDLE_TIMEOUT, "system") ?: "system")

        // High-performance debounce-aware soft keyboard Reseed and state listener
        var lastImeHeight = -1
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { _, insets ->
            val imeInsets = insets.getInsets(WindowInsetsCompat.Type.ime())
            val imeHeight = imeInsets.bottom
            val isImeOpen = imeHeight > 0 || insets.isVisible(WindowInsetsCompat.Type.ime())
            isKeyboardOpenState.value = isImeOpen

            if (imeHeight != lastImeHeight) {
                lastImeHeight = imeHeight
                val currentReseed = X11Preferences.getPrefs(this).getBoolean(X11Preferences.KEY_RESEED, false)
                activeLorieView?.let { view ->
                    if (currentReseed) {
                        view.setContentInsets(0, 0, 0, imeHeight)
                        view.setObscuredBottom(0)
                    } else {
                        view.setContentInsets(0, 0, 0, 0)
                        view.setObscuredBottom(imeHeight)
                    }
                    if (!isImeOpen) {
                        view.isKeyboardVisible = false
                    }
                }
            }
            insets
        }

        env = LinuxEnvironment(this)
        env.checkAndQuarantineEmergencySave()
        supervisor = ProcessSupervisor(env).apply {
            onOutputLineListener = { tag, line ->
                dev.ilamparithi.aournalpp.logging.NativeLogTailStore.append(
                    this@CanvasActivity,
                    tag,
                    line
                )
            }
            onNativeProcessCrashListener = { binaryName, exitCode, outputTail ->
                dev.ilamparithi.aournalpp.logging.NativeLogTailStore.flush(this@CanvasActivity)
                dev.ilamparithi.aournalpp.logging.CrashHandler.recordNativeCrash(
                    this@CanvasActivity,
                    binaryName,
                    exitCode,
                    outputTail
                )
            }
        }
        dev.ilamparithi.aournalpp.logging.BreadcrumbRecorder.record(
            context = this,
            category = "canvas",
            message = "CanvasActivity initialized"
        )
        sessionManager = CanvasSessionManager(
            context = this,
            env = env,
            supervisor = supervisor,
            scope = lifecycleScope
        )
        sessionManager.onAudioPermissionRequired = {
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    handleAudioPermissionRequired()
                }
            }
        }
        sessionManager.onAudioRecordingStateChanged = { isRecording ->
            CanvasSessionService.setRecordingState(this, isRecording)
        }
        sessionManager.emptyNoteAutoCleanupHandler = { notesDir, snapshots ->
            val deleted = mutableListOf<String>()
            for ((path, snapshot) in snapshots) {
                val file = File(path)
                val shouldDelete = dev.ilamparithi.aournalpp.data.XoppEmptyNoteDetector.shouldAutoDeleteOnClose(
                    file = file,
                    initialLastModifiedMs = snapshot.lastModifiedMs,
                    initialSizeBytes = snapshot.sizeBytes,
                    notesDir = notesDir
                )
                if (shouldDelete) {
                    val res = dev.ilamparithi.aournalpp.data.TrashRepository.moveFileToTrashSafe(notesDir, file)
                    if (res.isSuccess) {
                        deleted.add(path)
                        Log.i("CanvasActivity", "Auto-moved unmodified empty note to Trash: ${file.name}")
                    }
                }
            }
            deleted
        }
        sessionManager.shortcutInjector = { shortcut ->
            when (shortcut) {
                "ctrl+q" -> injectCtrlQDirect()
                "ctrl+s" -> injectKeyboardShortcut(KeyEvent.KEYCODE_S, "ctrl+s")
                "ctrl+v" -> injectKeyboardShortcut(KeyEvent.KEYCODE_V, "ctrl+v")
                "ctrl+comma" -> injectKeyboardShortcut(KeyEvent.KEYCODE_COMMA, "ctrl+comma")
            }
        }

        // Automatically finish session and return to MainActivity when Xournal++ terminates
        sessionManager.setOnProcessExitListener {
            runOnUiThread {
                if (!isFinishing) {
                    Log.i("CanvasActivity", "X11 / Xournal++ session terminated. isAppExitInProgress=$isAppExitInProgress")
                    sessionManager.stopSession()
                    try {
                        sendBroadcast(Intent("dev.ilamparithi.aournalpp.ACTION_SESSION_CLOSED").setPackage(packageName))
                    } catch (e: Exception) {
                        Log.w("CanvasActivity", "Failed to send ACTION_SESSION_CLOSED broadcast", e)
                    }
                    if (!isAppExitInProgress) {
                        navigateBackToHome()
                    }
                    finish()
                }
            }
        }

        val openPreferences = intent.getBooleanExtra(EXTRA_OPEN_PREFERENCES, false)
            || intent.getBooleanExtra(EXTRA_OPEN_PREFS_ALIAS, false)
            || intent.getBooleanExtra("EXTRA_OPEN_PREFS", false)

        val targetPath = intent.getStringExtra(EXTRA_NOTE_PATH)
        val prefs = AppPreferences.getGeneral(this)
        if (targetPath != null) {
            prefs.edit().putString("pref_last_opened_note_path", targetPath).apply()
            lifecycleScope.launch(Dispatchers.IO) {
                DocumentRepository.getInstance(this@CanvasActivity).recordNoteOpened(targetPath)
            }
        } else {
            prefs.edit().remove("pref_last_opened_note_path").apply()
        }

        val initialTitle = when {
            targetPath != null -> File(targetPath).name
            openPreferences -> "Preferences"
            else -> "New Note"
        }

        val initialCount = if (isSupervisorInitialized()) supervisor.openWindows.value.size.coerceAtLeast(1) else 1
        CanvasSessionService.startSession(this, initialTitle, initialCount)

        lifecycleScope.launch {
            supervisor.documentTitle.collect { title ->
                if (!title.isNullOrBlank()) {
                    val count = supervisor.openWindows.value.size.coerceAtLeast(1)
                    CanvasSessionService.updateTitle(this@CanvasActivity, title, count)
                }
            }
        }

        lifecycleScope.launch {
            supervisor.openWindows.collect { windows ->
                if (windows.isNotEmpty()) {
                    val activeWin = windows.find { it.isActive }
                    val activeTitle = activeWin?.title?.takeIf { it.isNotBlank() } ?: supervisor.documentTitle.value ?: initialTitle
                    val count = windows.size
                    CanvasSessionService.updateTitle(this@CanvasActivity, activeTitle, count)
                }
            }
        }

        if (intent.getBooleanExtra(EXTRA_TRIGGER_APP_EXIT, false)) {
            handleExitRequest()
        }

        entrySnapshotPathState.value = intent.getStringExtra(EXTRA_ENTRY_SNAPSHOT_PATH)

        setContent {
            AournalTheme {
                androidx.compose.foundation.layout.Box(
                    modifier = androidx.compose.ui.Modifier.fillMaxSize()
                ) {
                    CanvasScreen(
                        activity = this@CanvasActivity,
                        targetPath = targetPath,
                        initialTitle = initialTitle,
                        openPreferences = openPreferences
                    )
                    dev.ilamparithi.aournalpp.ui.common.AppToastHost()
                }
            }
        }
    }

    internal fun navigateBackToHome() {
        val homeIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        }
        startActivity(homeIntent)
    }

    private var isAppExitInProgress = false

    private fun handleExitRequest() {
        requestBackgroundClose()
    }

    fun requestBackgroundClose() {
        isAppExitInProgress = true
        Log.i("CanvasActivity", "Executing focus-aware sequential close for app exit...")
        sessionManager.initiateFocusAwareSequentialClose(
            onAllClosed = {
                runOnUiThread {
                    Log.i("CanvasActivity", "All Xournal++ windows closed. Finishing CanvasActivity cleanly.")
                    sessionManager.stopSession()
                    try {
                        sendBroadcast(Intent("dev.ilamparithi.aournalpp.ACTION_SESSION_CLOSED").setPackage(packageName))
                    } catch (e: Exception) {
                        Log.w("CanvasActivity", "Failed to send ACTION_SESSION_CLOSED broadcast", e)
                    }
                    finish()
                }
            },
            onAborted = {
                runOnUiThread {
                    isAppExitInProgress = false
                    Log.i("CanvasActivity", "Sequential exit aborted by user.")
                    dev.ilamparithi.aournalpp.ui.common.AppToastController.show("Exit aborted")
                }
            },
            onPromptBlocking = {
                runOnUiThread {
                    Log.i("CanvasActivity", "Prompt blocking exit detected! Bringing CanvasActivity to foreground...")
                    val bringToFrontIntent = Intent(this@CanvasActivity, CanvasActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    }
                    startActivity(bringToFrontIntent)
                    dev.ilamparithi.aournalpp.ui.common.AppToastController.show("Save or discard changes to exit")
                }
            }
        )
    }

    internal fun performQuotaAutoSaveAndClose(onResult: (closedCleanly: Boolean, blockReason: String?) -> Unit) {
        if (isAppExitInProgress || !::sessionManager.isInitialized) {
            onResult(false, "Session busy or not initialized")
            return
        }
        isAppExitInProgress = true
        Log.i("CanvasActivity", "Executing background quota auto-save-and-close...")
        sessionManager.initiateAutoSaveAndClose(
            onAllClosed = {
                runOnUiThread {
                    Log.i("CanvasActivity", "Quota auto-save-and-close succeeded. Finalizing session.")
                    sessionManager.stopSession()
                    try {
                        sendBroadcast(Intent("dev.ilamparithi.aournalpp.ACTION_SESSION_CLOSED").setPackage(packageName))
                    } catch (e: Exception) {
                        Log.w("CanvasActivity", "Failed to send ACTION_SESSION_CLOSED broadcast", e)
                    }
                    onResult(true, null)
                    finishAndRemoveTask()
                }
            },
            onBlocked = { reason ->
                runOnUiThread {
                    isAppExitInProgress = false
                    Log.w("CanvasActivity", "Quota auto-save-and-close blocked: $reason")
                    onResult(false, reason)
                }
            }
        )
    }

    internal fun handleQuotaTimeoutShutdown() {
        if (isFinishing || isDestroyed) return
        Log.w("CanvasActivity", "Shutting down CanvasActivity after dataSync FGS timeout.")
        if (::sessionManager.isInitialized) {
            sessionManager.stopSession()
        }
        try {
            sendBroadcast(Intent("dev.ilamparithi.aournalpp.ACTION_SESSION_CLOSED").setPackage(packageName))
        } catch (_: Exception) {}
        finishAndRemoveTask()
    }

    internal fun handleSmartBackPress() {
        // If force close dialog is already active, ignore back press to avoid accidental dismissal
        if (showEmergencyForceCloseDialogState.value) {
            return
        }

        lifecycleScope.launch {
            if (sessionManager.isModalOrDialogOpen()) {
                sessionManager.dismissTopDialogOrModal()
            } else {
                navigateBackToHome()
            }
        }
    }

    internal fun handleCloseWindow() {
        if (showEmergencyForceCloseDialogState.value) {
            return
        }

        val now = System.currentTimeMillis()
        closePressTimestamps.add(now)
        closePressTimestamps.removeAll { now - it > 2000 }

        val prefs = dev.ilamparithi.aournalpp.data.AppPreferences.getGeneral(this)
        val tripleTapEnabled = prefs.getBoolean("pref_triple_back_force_close", true)

        if (tripleTapEnabled && closePressTimestamps.size >= 3) {
            closePressTimestamps.clear()
            showEmergencyForceCloseDialogState.value = true
            return
        }

        lifecycleScope.launch {
            if (sessionManager.isModalOrDialogOpen()) {
                sessionManager.dismissTopDialogOrModal()
                dev.ilamparithi.aournalpp.ui.common.AppToastController.show("Close the open prompt to exit")
            } else {
                val prefs = X11Preferences.getPrefs(this@CanvasActivity)
                val behavior = prefs.getString(
                    X11Preferences.KEY_CLOSE_BUTTON_BEHAVIOR,
                    X11Preferences.CLOSE_BEHAVIOR_FOREGROUND
                )
                if (dev.ilamparithi.aournalpp.ui.canvas.FloatingToolbarUtils.shouldPerformSequentialClose(behavior)) {
                    sessionManager.initiateParallelClose(
                        onAllClosed = {
                            runOnUiThread {
                                sessionManager.stopSession()
                                try {
                                    sendBroadcast(Intent("dev.ilamparithi.aournalpp.ACTION_SESSION_CLOSED").setPackage(packageName))
                                } catch (e: Exception) {
                                    Log.w("CanvasActivity", "Failed to send ACTION_SESSION_CLOSED broadcast", e)
                                }
                                navigateBackToHome()
                                finish()
                            }
                        },
                        onConflictDetected = { noteName, targetWid ->
                            dev.ilamparithi.aournalpp.ui.common.AppToastController.show(getString(R.string.toast_conflict_detected, noteName), dev.ilamparithi.aournalpp.ui.common.ToastDuration.LONG)
                            supervisor.activateWindow(targetWid)
                        },
                        onPromptBlocking = {
                            dev.ilamparithi.aournalpp.ui.common.AppToastController.show("Save or discard changes to exit")
                        }
                    )
                } else {
                    val openWins = supervisor.queryOpenWindows()
                    val activeWin = openWins.find { it.isActive } ?: openWins.firstOrNull()
                    if (activeWin != null) {
                        supervisor.closeWindow(activeWin.id)
                    } else {
                        injectKeyboardShortcut(KeyEvent.KEYCODE_W, "ctrl+w")
                    }
                    delay(350.milliseconds)
                    if (sessionManager.isModalOrDialogOpen()) {
                        dev.ilamparithi.aournalpp.ui.common.AppToastController.show("Save or discard changes to exit")
                    }
                }
            }
        }
    }

    internal fun injectKeyboardShortcut(keyCode: Int, shortcutStr: String) {
        val lorieView = activeLorieView
        if (lorieView != null) {
            lorieView.requestFocus()
            lorieView.post {
                lorieView.sendKeyEvent(0, KeyEvent.KEYCODE_CTRL_LEFT, true)
                lorieView.postDelayed({
                    lorieView.sendKeyEvent(0, keyCode, true)
                    lorieView.sendKeyEvent(0, keyCode, false)
                    lorieView.sendKeyEvent(0, KeyEvent.KEYCODE_CTRL_LEFT, false)
                }, 30)
            }
        } else {
            sessionManager.injectShortcut(shortcutStr)
        }
    }

    internal fun injectCtrlQDirect() {
        injectKeyboardShortcut(KeyEvent.KEYCODE_Q, "ctrl+q")
    }

    fun saveWindowForShare(targetWindowId: String) {
        val lorie = activeLorieView
        if (lorie == null || !sessionManager.isSessionRunning) {
            Log.w("CanvasActivity", "Cannot save window: lorieView is null or session not running")
            dispatchSaveUnableToSend(targetWindowId, "Canvas session unavailable")
            return
        }

        lifecycleScope.launch(Dispatchers.IO) {
            // 1. Remember the currently active window before attempting to save
            val currentWins = supervisor.queryOpenWindows()
            val originalActiveWindow = currentWins.find { it.isActive } ?: currentWins.firstOrNull()
            val originalActiveWid = originalActiveWindow?.id

            // 2. Locate target window
            var targetWin = currentWins.find { it.id == targetWindowId }
            if (targetWin == null) {
                delay(100.milliseconds)
                targetWin = supervisor.queryOpenWindows().find { it.id == targetWindowId }
            }
            if (targetWin == null) {
                Log.w("CanvasActivity", "Target window $targetWindowId not found")
                dispatchSaveUnableToSend(targetWindowId, "Window not found")
                return@launch
            }

            // If it's an unnamed new note, it will pop up a GTK "Save As" file chooser dialog
            val cleanTitle = ProcessSupervisor.cleanNoteTitle(targetWin.title)
            val cleanNoExt = cleanTitle.removeSuffix(".xopp").removeSuffix(".pdf").removeSuffix(".xoj").trim()
            if (cleanTitle.isBlank() || cleanNoExt.equals("New Note", ignoreCase = true) ||
                cleanNoExt.equals("Unsaved Document", ignoreCase = true) ||
                cleanNoExt.equals("Untitled", ignoreCase = true)) {
                Log.i("CanvasActivity", "Window $targetWindowId is an unsaved new note; requires manual save")
                dispatchSaveUnableToSend(targetWindowId, "New note requires saving location")
                return@launch
            }

            // Check if any modal dialog is already open on the screen
            val existingDialogs = supervisor.getVisibleXournalDialogWindowIds()
            if (existingDialogs.isNotEmpty()) {
                Log.i("CanvasActivity", "Dialog already blocking on screen")
                dispatchSaveUnableToSend(targetWindowId, "Dialog is blocking")
                return@launch
            }

            // 3. Temporarily focus the target window to receive input
            val activated = supervisor.activateWindow(targetWindowId)
            if (!activated) {
                Log.w("CanvasActivity", "Failed to activate window $targetWindowId for save")
                dispatchSaveUnableToSend(targetWindowId, "Failed to focus window")
                return@launch
            }

            delay(100.milliseconds)

            val state = ActiveWorkspaceTracker.getWorkspaceState(env.tmpDir)
            val entry = state?.windows?.find { it.id == targetWindowId }
            val entryPath = entry?.filePath
            var targetFile: File? = if (!entryPath.isNullOrBlank() && File(entryPath).exists()) {
                File(entryPath)
            } else {
                ProcessSupervisor.resolveNoteFile(env.getNotesDirectory(), targetWin.title)
            }
            val prevModTime = targetFile?.lastModified() ?: 0L
            val prevLength = targetFile?.length() ?: 0L

            // 4. Inject Ctrl+S using the floating toolbar pattern (direct LorieView input)
            try {
                withContext(Dispatchers.Main) {
                    lorie.requestFocus()
                    lorie.sendKeyEvent(0, KeyEvent.KEYCODE_CTRL_LEFT, true)
                }
                delay(40.milliseconds)
                withContext(Dispatchers.Main) {
                    lorie.sendKeyEvent(0, KeyEvent.KEYCODE_S, true)
                    lorie.sendKeyEvent(0, KeyEvent.KEYCODE_S, false)
                }
                delay(40.milliseconds)
            } finally {
                withContext(Dispatchers.Main) {
                    lorie.sendKeyEvent(0, KeyEvent.KEYCODE_CTRL_LEFT, false)
                }
            }

            // 5. Poll up to 2.5 seconds (in 80ms intervals) to verify save completion or dialog popup
            var saveConfirmed = false
            var dialogBlocked = false
            for (attempt in 1..30) {
                delay(80.milliseconds)

                val dialogsAfter = supervisor.getVisibleXournalDialogWindowIds()
                if (dialogsAfter.isNotEmpty()) {
                    Log.w("CanvasActivity", "Dialog popped up after saving window $targetWindowId: $dialogsAfter")
                    dialogBlocked = true
                    break
                }

                if (targetFile == null || !targetFile.exists()) {
                    targetFile = ProcessSupervisor.resolveNoteFile(env.getNotesDirectory(), targetWin.title)
                }

                val currentModTime = targetFile?.lastModified() ?: 0L
                val currentLength = targetFile?.length() ?: 0L
                val fileUpdated = targetFile != null && targetFile.exists() &&
                        (currentModTime > prevModTime || (prevModTime == 0L && currentLength > 0L))

                if (fileUpdated) {
                    saveConfirmed = true
                    break
                }

                val directTitle = supervisor.getWindowName(targetWindowId, forceRefresh = true)
                val isTitleClean = directTitle.isNotBlank() && !directTitle.startsWith("*") && !directTitle.contains("*")
                if (isTitleClean) {
                    saveConfirmed = true
                    break
                }
            }

            if (dialogBlocked) {
                dispatchSaveUnableToSend(targetWindowId, "Confirmation dialog requires user attention")
                return@launch
            }

            if (!saveConfirmed) {
                Log.w("CanvasActivity", "Window $targetWindowId is still dirty after save attempt")
                dispatchSaveUnableToSend(targetWindowId, "Save could not be verified")
                return@launch
            }

            // 6. Restore original active window configuration if it differed
            if (originalActiveWid != null && originalActiveWid != targetWindowId) {
                Log.i("CanvasActivity", "Restoring original active window configuration: $originalActiveWid")
                supervisor.activateWindow(originalActiveWid)
                delay(50.milliseconds)
            }

            // 7. Update ActiveWorkspaceTracker state
            val finalResolvedPath = targetFile?.absolutePath ?: entry?.filePath
            ActiveWorkspaceTracker.getWorkspaceState(env.tmpDir)?.let { curState ->
                val updatedWins = curState.windows.map { w ->
                    if (w.id == targetWindowId) {
                        w.copy(
                            isDirty = false,
                            filePath = finalResolvedPath ?: w.filePath,
                            cleanTitle = cleanTitle.ifBlank { w.cleanTitle }
                        )
                    } else w
                }
                ActiveWorkspaceTracker.setWorkspaceState(
                    env.tmpDir,
                    curState.copy(windows = updatedWins, previewTimestamp = System.currentTimeMillis())
                )
            }

            // 8. Dispatch success broadcast
            dispatchSaveSuccess(targetWindowId, originalActiveWid, finalResolvedPath)
        }
    }

    private fun dispatchSaveUnableToSend(targetWid: String, reason: String) {
        runOnUiThread {
            val bringToFront = Intent(this, CanvasActivity::class.java).apply {
                putExtra(EXTRA_TARGET_WINDOW_ID, targetWid)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            }
            startActivity(bringToFront)
        }
        val failedBroadcast = Intent(CanvasCommandReceiver.ACTION_SAVE_WINDOW_UNABLE_TO_SEND).apply {
            setPackage(packageName)
            putExtra("target_window_id", targetWid)
            putExtra("reason", reason)
        }
        sendBroadcast(failedBroadcast)
    }

    private fun dispatchSaveSuccess(targetWid: String, originalFocusWid: String?, filePath: String?) {
        val successBroadcast = Intent(CanvasCommandReceiver.ACTION_SAVE_WINDOW_SUCCESS).apply {
            setPackage(packageName)
            putExtra("target_window_id", targetWid)
            if (originalFocusWid != null) putExtra("original_focus_wid", originalFocusWid)
            if (!filePath.isNullOrBlank()) putExtra("file_path", filePath)
        }
        sendBroadcast(successBroadcast)
    }

    internal fun setupDragAndDropListener(view: LorieView) {
        view.setOnDragListener { _, event ->
            when (event.action) {
                DragEvent.ACTION_DRAG_STARTED -> {
                    val desc = event.clipDescription
                    desc != null && (
                        desc.hasMimeType("image/*") ||
                        desc.hasMimeType("image/png") ||
                        desc.hasMimeType("image/jpeg") ||
                        desc.hasMimeType("image/webp") ||
                        desc.hasMimeType("image/bmp") ||
                        desc.hasMimeType("text/plain") ||
                        desc.hasMimeType("text/html")
                    )
                }
                DragEvent.ACTION_DRAG_ENTERED -> true
                DragEvent.ACTION_DRAG_LOCATION -> true
                DragEvent.ACTION_DROP -> {
                    try {
                        requestDragAndDropPermissions(event)
                    } catch (e: Exception) {
                        Log.w("CanvasActivity", "Could not request drag and drop permissions", e)
                    }
                    val clipData = event.clipData
                    if (clipData != null && clipData.itemCount > 0) {
                        val item = clipData.getItemAt(0)
                        val uri = item.uri
                        val text = item.text ?: item.htmlText
                        if (uri != null) {
                            processAndPasteImageUri(uri)
                        } else if (text != null) {
                            activeLorieView?.stageClipboardText(text.toString())
                            injectKeyboardShortcut(KeyEvent.KEYCODE_V, "ctrl+v")
                            dev.ilamparithi.aournalpp.ui.common.AppToastController.show("Text pasted")
                        }
                    }
                    true
                }
                DragEvent.ACTION_DRAG_ENDED -> true
                else -> false
            }
        }
    }

    internal fun launchCameraCapture() {
        try {
            val cameraDir = File(cacheDir, "camera_captures").apply {
                if (!exists()) mkdirs()
            }
            val tempFile = File(cameraDir, "capture_${System.currentTimeMillis()}.jpg")
            cameraTempFile = tempFile
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", tempFile)
            cameraLauncher.launch(uri)
        } catch (e: Exception) {
            Log.e("CanvasActivity", "Error launching camera", e)
            dev.ilamparithi.aournalpp.ui.common.AppToastController.show("Could not open camera: ${e.message}")
        }
    }

    internal fun launchGalleryPicker() {
        try {
            galleryLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        } catch (e: Exception) {
            Log.w("CanvasActivity", "PhotoPicker unavailable, falling back to file picker", e)
            launchFilePicker()
        }
    }

    internal fun launchFilePicker() {
        try {
            fileLauncher.launch(arrayOf("image/*"))
        } catch (e: Exception) {
            Log.e("CanvasActivity", "Error launching file picker", e)
            dev.ilamparithi.aournalpp.ui.common.AppToastController.show("Could not open file picker: ${e.message}")
        }
    }

    private fun processAndPasteImageUri(uri: Uri) {
        processAndPasteImage(
            logErrorMsg = "Failed to process image URI",
            successToast = "Image inserted",
            errorToastPrefix = "Failed to insert image",
            emptyToast = "Failed to read image data",
            readExifOrientation = {
                contentResolver.openInputStream(uri)?.use { exifStream ->
                    ExifInterface(exifStream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL
            },
            decodeBounds = { options ->
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            },
            decodeBitmap = { options ->
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            },
            readRawBytes = {
                contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
            }
        )
    }

    internal fun processAndPasteCameraImage(file: File) {
        processAndPasteImage(
            logErrorMsg = "Failed to process captured camera photo",
            successToast = "Photo inserted",
            errorToastPrefix = "Failed to insert photo",
            emptyToast = null,
            readExifOrientation = {
                ExifInterface(file.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            },
            decodeBounds = { options -> BitmapFactory.decodeFile(file.absolutePath, options) },
            decodeBitmap = { options -> BitmapFactory.decodeFile(file.absolutePath, options) },
            readRawBytes = null
        )
    }

    private fun processAndPasteImage(
        logErrorMsg: String,
        successToast: String,
        errorToastPrefix: String,
        emptyToast: String?,
        readExifOrientation: () -> Int,
        decodeBounds: (BitmapFactory.Options) -> Unit,
        decodeBitmap: (BitmapFactory.Options) -> Bitmap?,
        readRawBytes: (() -> ByteArray)?
    ) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                if (sessionManager.isModalOrDialogOpen()) {
                    withContext(Dispatchers.Main.immediate) {
                        dev.ilamparithi.aournalpp.ui.common.AppToastController.show("Close open dialogs before inserting image")
                    }
                    return@launch
                }

                val rotationDegrees = try {
                    when (readExifOrientation()) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } catch (e: Exception) {
                    Log.w("CanvasActivity", "Could not parse EXIF from image", e)
                    0f
                }

                val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                decodeBounds(boundsOptions)

                val maxDim = 2560
                var sampleSize = 1
                while (boundsOptions.outWidth / sampleSize > maxDim || boundsOptions.outHeight / sampleSize > maxDim) {
                    sampleSize *= 2
                }

                val isPng = boundsOptions.outMimeType?.equals("image/png", ignoreCase = true) == true
                val pngBytes: ByteArray = if (readRawBytes != null && isPng && sampleSize == 1 && rotationDegrees == 0f) {
                    readRawBytes()
                } else {
                    val originalBitmap = decodeBitmap(BitmapFactory.Options().apply { inSampleSize = sampleSize })
                    if (originalBitmap != null) {
                        val finalBitmap = if (rotationDegrees != 0f) {
                            val matrix = Matrix().apply { postRotate(rotationDegrees) }
                            Bitmap.createBitmap(originalBitmap, 0, 0, originalBitmap.width, originalBitmap.height, matrix, true).also {
                                if (it != originalBitmap) originalBitmap.recycle()
                            }
                        } else {
                            originalBitmap
                        }
                        val baos = ByteArrayOutputStream()
                        finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
                        val bytes = baos.toByteArray()
                        finalBitmap.recycle()
                        bytes
                    } else {
                        readRawBytes?.invoke() ?: ByteArray(0)
                    }
                }

                if (pngBytes.isNotEmpty()) {
                    withContext(Dispatchers.Main.immediate) {
                        // Isolated in-memory X11 clipboard push: does NOT touch host Android clipboard!
                        activeLorieView?.stageClipboardImage(pngBytes)
                        injectKeyboardShortcut(KeyEvent.KEYCODE_V, "ctrl+v")
                        dev.ilamparithi.aournalpp.ui.common.AppToastController.show(successToast)
                    }
                } else if (emptyToast != null) {
                    withContext(Dispatchers.Main.immediate) {
                        dev.ilamparithi.aournalpp.ui.common.AppToastController.show(emptyToast)
                    }
                }
            } catch (e: Exception) {
                Log.e("CanvasActivity", logErrorMsg, e)
                withContext(Dispatchers.Main.immediate) {
                    dev.ilamparithi.aournalpp.ui.common.AppToastController.show("$errorToastPrefix: ${e.message}")
                }
            }
        }
    }

    @SuppressLint("RestrictedApi", "GestureBackNavigation")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            return super.dispatchKeyEvent(event)
        }
        // Intercept hardware Alt+Tab / Alt+Shift+Tab only while this CanvasActivity holds focus
        if (event.keyCode == KeyEvent.KEYCODE_TAB) {
            if (event.action == KeyEvent.ACTION_DOWN && event.isAltPressed && hasWindowFocus()) {
                val handler = hardwareAltTabHandler
                if (handler != null) {
                    if (event.repeatCount == 0) {
                        consumingAltTabUp = true
                        // Release any in-flight Alt key-down sent to X11 so GTK mnemonics never stick
                        inputSender?.let { sender ->
                            sender.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ALT_LEFT))
                            sender.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ALT_RIGHT))
                        }
                        handler(!event.isShiftPressed, true)
                    }
                    return true
                }
            } else if (event.action == KeyEvent.ACTION_UP && consumingAltTabUp) {
                consumingAltTabUp = false
                return true
            }
        }
        val mapper = penMapper
        if (mapper != null && mapper.onKeyEvent(event)) {
            return true
        }
        val sender = inputSender
        if (sender != null && sender.sendKeyEvent(event)) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)

        val triggerExit = intent.getBooleanExtra(EXTRA_TRIGGER_APP_EXIT, false)
        if (triggerExit) {
            handleExitRequest()
            return
        }

        val openPrefs = intent.getBooleanExtra(EXTRA_OPEN_PREFERENCES, false) ||
                intent.getBooleanExtra(EXTRA_OPEN_PREFS_ALIAS, false)
        if (openPrefs) {
            injectKeyboardShortcut(KeyEvent.KEYCODE_COMMA, "ctrl+comma")
            return
        }

        val targetPath = intent.getStringExtra(EXTRA_NOTE_PATH)
        if (!targetPath.isNullOrBlank()) {
            val prefs = AppPreferences.getGeneral(this)
            prefs.edit().putString("pref_last_opened_note_path", targetPath).apply()
            lifecycleScope.launch(Dispatchers.IO) {
                DocumentRepository.getInstance(this@CanvasActivity).recordNoteOpened(targetPath)
            }
            val captureTargetId = canCaptureSingleFullViewportPreview?.invoke()
            activeLorieView?.let { view ->
                val surfaceView = view.pictureView
                if (captureTargetId != null && surfaceView.width > 0 && surfaceView.height > 0 && surfaceView.holder.surface?.isValid == true) {
                    try {
                        val bmp = createBitmap(surfaceView.width, surfaceView.height)
                        PixelCopy.request(surfaceView, bmp, { res ->
                            if (res == PixelCopy.SUCCESS) {
                                lifecycleScope.launch(Dispatchers.IO) {
                                    WindowPreviewManager.savePreview(env.tmpDir, captureTargetId, bmp)
                                }
                            } else if (!bmp.isRecycled) {
                                bmp.recycle()
                            }
                        }, Handler(Looper.getMainLooper()))
                    } catch (e: Exception) {
                        Log.w("CanvasActivity", "Failed to capture window preview snapshot", e)
                    }
                }
            }
            val currentCount = supervisor.openWindows.value.size + 1
            CanvasSessionService.updateTitle(this, File(targetPath).name, currentCount)
            sessionManager.openNoteInNewWindow(targetPath)
        }

        val targetWindowId = intent.getStringExtra(EXTRA_TARGET_WINDOW_ID)
        if (!targetWindowId.isNullOrBlank()) {
            val handler = targetWindowRequestHandler
            if (handler != null) {
                handler(targetWindowId)
            } else {
                lifecycleScope.launch(Dispatchers.IO) {
                    supervisor.activateWindow(targetWindowId)
                }
            }
        }

        val newSnapshot = intent.getStringExtra(EXTRA_ENTRY_SNAPSHOT_PATH)
        if (!newSnapshot.isNullOrBlank()) {
            entrySnapshotPathState.value = newSnapshot
        }
    }

    private var bridgeServiceConnection: android.content.ServiceConnection? = null

    private fun bindMainProcessBridge() {
        if (bridgeServiceConnection != null) return
        val connection = object : android.content.ServiceConnection {
            override fun onServiceConnected(name: android.content.ComponentName?, service: android.os.IBinder?) {
                Log.d("CanvasActivity", "Connected to MainProcessBridgeService (main process protected)")
            }

            override fun onServiceDisconnected(name: android.content.ComponentName?) {
                Log.d("CanvasActivity", "Disconnected from MainProcessBridgeService")
            }
        }
        val intent = Intent(this, MainProcessBridgeService::class.java)
        try {
            if (bindService(intent, connection, Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT)) {
                bridgeServiceConnection = connection
            }
        } catch (e: Exception) {
            Log.w("CanvasActivity", "Failed to bind to MainProcessBridgeService", e)
        }
    }

    private fun unbindMainProcessBridge() {
        bridgeServiceConnection?.let {
            try {
                unbindService(it)
            } catch (e: Exception) {
                Log.w("CanvasActivity", "Failed to unbind MainProcessBridgeService", e)
            }
            bridgeServiceConnection = null
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        dev.ilamparithi.aournalpp.logging.NativeLogTailStore.flush(this)
        dev.ilamparithi.aournalpp.logging.BreadcrumbRecorder.record(
            context = this,
            category = "canvas",
            message = "CanvasActivity destroyed (finishing=$isFinishing)"
        )
        unbindMainProcessBridge()
        CanvasSessionService.stopSession(this)
        if (instance == this) {
            instance = null
        }
        if (isFinishing) {
            dev.ilamparithi.aournalpp.data.CanvasRestartNoticeManager.clearPendingNotice(this)
            sessionManager.stopSession()
            // Terminate isolated :canvas process so the next launch initializes a fresh native X11 instance
            android.os.Process.killProcess(android.os.Process.myPid())
        }
    }
}
