package dev.ilamparithi.aournalpp.ui.canvas

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import dev.ilamparithi.aournalpp.R
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.PixelCopy
import android.view.Surface
import androidx.activity.compose.BackHandler
import androidx.core.content.edit
import androidx.core.graphics.createBitmap
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import android.view.MotionEvent
import android.widget.FrameLayout
import kotlinx.coroutines.isActive
import dev.ilamparithi.aournalpp.runtime.DesktopConfigGenerator
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import com.termux.x11.LorieView
import dev.ilamparithi.aournalpp.CanvasActivity
import dev.ilamparithi.aournalpp.data.DocumentRepository
import dev.ilamparithi.aournalpp.data.X11Preferences
import dev.ilamparithi.aournalpp.runtime.CanvasSessionManager
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import dev.ilamparithi.aournalpp.runtime.ProcessSupervisor
import dev.ilamparithi.aournalpp.runtime.WallpaperHelper
import dev.ilamparithi.aournalpp.runtime.WindowOrientationAdvisor
import dev.ilamparithi.aournalpp.model.FolderItem
import dev.ilamparithi.aournalpp.ui.AppDialogDefaults
import dev.ilamparithi.aournalpp.ui.SaveAsNoteDialog
import dev.ilamparithi.aournalpp.utils.FileNameTemplateEngine
import androidx.compose.ui.res.stringResource
import dev.ilamparithi.aournalpp.ui.InteractiveMarqueeText
import dev.ilamparithi.aournalpp.ui.SafeAreaInsets
import dev.ilamparithi.aournalpp.ui.animation.AppAnimatedVisibility
import dev.ilamparithi.aournalpp.ui.animation.SpringSlideTransition
import dev.ilamparithi.aournalpp.ui.getRotatedSafeAreaInsets
import dev.ilamparithi.aournalpp.ui.promptWidth
import dev.ilamparithi.aournalpp.ui.rememberCutoutPlacement
import dev.ilamparithi.aournalpp.ui.snap.*
import dev.ilamparithi.aournalpp.ui.theme.ExpressiveSprings
import dev.ilamparithi.aournalpp.ui.window.WindowSwitchTransitionOverlay
import dev.ilamparithi.aournalpp.ui.window.WindowSwitcherGallery
import dev.ilamparithi.aournalpp.runtime.ActiveSessionTracker
import dev.ilamparithi.aournalpp.runtime.ActiveWindowEntry
import dev.ilamparithi.aournalpp.runtime.ActiveWorkspaceState
import dev.ilamparithi.aournalpp.runtime.ActiveWorkspaceTracker
import dev.ilamparithi.aournalpp.utils.FormatUtils
import dev.ilamparithi.aournalpp.utils.WindowPreviewManager
import dev.ilamparithi.aournalpp.utils.WindowPreviewUtils
import dev.ilamparithi.aournalpp.utils.WindowTitleHelper
import dev.ilamparithi.aournalpp.x11.X11Viewport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CanvasScreen(
    activity: CanvasActivity,
    targetPath: String?,
    initialTitle: String?,
    openPreferences: Boolean,
    viewModel: CanvasViewModel = viewModel()
) {
    val x11Prefs = remember(activity) { X11Preferences.getPrefs(activity) }
    val aournalPrefs = remember(activity) { dev.ilamparithi.aournalpp.data.AppPreferences.getGeneral(activity) }
    var uiScaleFloat by remember {
        mutableFloatStateOf(
            (aournalPrefs.getString("pref_ui_scale", "1.0")?.toFloatOrNull() ?: 1.0f).coerceIn(0.5f, 4.0f)
        )
    }

    DisposableEffect(aournalPrefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == "pref_ui_scale") {
                uiScaleFloat = (prefs.getString("pref_ui_scale", "1.0")?.toFloatOrNull() ?: 1.0f).coerceIn(0.5f, 4.0f)
            }
        }
        aournalPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            aournalPrefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    var isFullscreen by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_FULLSCREEN, false))
    }
    val showEmergencyForceCloseDialog by remember { activity.showEmergencyForceCloseDialogState }
    val showMicSettingsDialog by remember { activity.showMicSettingsDialogState }
    val preferenceVersion by remember { activity.preferenceUpdateVersionState }

                var toolbarEnabled by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_ENABLED, true))
                }
                var alwaysShowFileName by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_ALWAYS_SHOW_FILE_NAME, false))
                }
                var startCollapsed by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_START_COLLAPSED, false))
                }
                var pinButtonMode by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_PIN_BUTTON_MODE, true))
                }
                var autoCollapseTimeoutMs by remember {
                    mutableIntStateOf(x11Prefs.getInt(X11Preferences.KEY_TOOLBAR_AUTO_COLLAPSE_TIMEOUT_MS, 5000))
                }

                val liveTitle by activity.sessionManager.documentTitle.collectAsState()
                val activePromptTitle by activity.sessionManager.activePromptTitle.collectAsState()
                val activeWindowId by activity.sessionManager.activeWindowId.collectAsState()
                val lastActiveDocumentId by activity.sessionManager.lastActiveDocumentId.collectAsState()
                val folderMetaVersion by activity.folderMetaVersionState
                val trackedWindowPaths = remember { mutableStateMapOf<String, String>() }
                var activeWindowFolderColorHex by remember { mutableStateOf<String?>(null) }
                val isModalOrDialogOpen by activity.sessionManager.isModalOrDialogOpenFlow.collectAsState()
                val openWindows by activity.sessionManager.openWindows.collectAsState(initial = emptyList())
                val previewStore = viewModel.previewStore
                val windowPreviewCache = previewStore.bitmaps

                val initialSnapConfigs = remember(activity) { SnapLayoutConfigFile.loadConfigurations(activity) }
                val coordinator = remember(viewModel) {
                    viewModel.getOrCreateCoordinator(
                        initialConfigs = initialSnapConfigs,
                        initialToolbarEnabled = toolbarEnabled
                    )
                }
                val uiState by coordinator.state.collectAsState()
                val activeSnapMode = uiState.activeMode
                val isSnapMirrored = uiState.isMirrored
                val showSnapAssistHost = uiState.showSnapAssistHost
                val activeConfiguringSlot = uiState.activeConfiguringSlot
                val snapSlotAssignments = uiState.slotAssignments
                val snapDividers = uiState.snapDividers
                val snapGeometries = uiState.snapGeometries
                val showWindowSwitcherGallery = uiState.showWindowSwitcherGallery
                val transitionState = uiState.transition
                val isSwitchTransitionActive = transitionState.isActive
                val transitionTargetWindow = remember(transitionState.incomingWindowId, openWindows) {
                    transitionState.incomingWindowId?.let { id -> openWindows.find { it.id == id } }
                }

                val entrySnapshotPath by activity.entrySnapshotPathState
                var entrySnapshotBitmap by remember(entrySnapshotPath) {
                    mutableStateOf(
                        if (!entrySnapshotPath.isNullOrBlank()) {
                            val f = File(entrySnapshotPath!!)
                            if (f.exists()) android.graphics.BitmapFactory.decodeFile(f.absolutePath) else null
                        } else null
                    )
                }
                val entrySnapshotAlpha = remember { Animatable(1f) }

                LaunchedEffect(Unit) {
                    entrySnapshotAlpha.snapTo(1f)
                    delay(120.milliseconds)
                    entrySnapshotAlpha.animateTo(
                        targetValue = 0f,
                        animationSpec = ExpressiveSprings.FastSpatial
                    )
                    entrySnapshotBitmap = null
                    activity.entrySnapshotPathState.value = null
                }

                // Preview bitmaps are owned by CanvasViewModel.windowPreviewStore; do NOT recycle on
                // composable teardown/rotation (fixes B23/B24).

                val activeWindow by remember(openWindows, uiState.activeWindowId) {
                    derivedStateOf {
                        uiState.activeWindowId?.let { id -> openWindows.find { it.id == id } }
                            ?: openWindows.find { it.isActive }
                    }
                }
                val currentDisplayWindow by remember {
                    derivedStateOf {
                        if (isSwitchTransitionActive && transitionTargetWindow != null) {
                            transitionTargetWindow
                        } else {
                            activeWindow
                        }
                    }
                }
                val activeWindowIndex by remember {
                    derivedStateOf {
                        currentDisplayWindow?.let { win ->
                            openWindows.indexOfFirst { it.id == win.id }.coerceAtLeast(0)
                        } ?: 0
                    }
                }

                // Resolve active window's folder color (with ancestor inheritance) off the main thread
                val activeWindowTitleForColor = currentDisplayWindow?.title?.takeIf { it.isNotBlank() && it != "Xournal++" }
                    ?: liveTitle
                    ?: initialTitle
                LaunchedEffect(currentDisplayWindow?.id, activeWindowTitleForColor, targetPath, folderMetaVersion) {
                    val resolvedColor = withContext(Dispatchers.IO) {
                        val repo = DocumentRepository.getInstance(activity)
                        val notesDir = repo.getRootNotesDirectory()
                        val resolvedFile = CanvasFolderColorResolver.resolveWindowNoteFile(
                            windowId = currentDisplayWindow?.id,
                            windowTitle = activeWindowTitleForColor,
                            trackedWindowPaths = trackedWindowPaths.toMap(),
                            launchTargetPath = targetPath,
                            notesDir = notesDir
                        )
                        if (resolvedFile != null) {
                            val wid = currentDisplayWindow?.id
                            if (!wid.isNullOrBlank()) {
                                withContext(Dispatchers.Main) {
                                    trackedWindowPaths[wid] = resolvedFile.absolutePath
                                }
                            }
                            resolvedFile.parentFile?.let { parentDir ->
                                repo.resolveEffectiveFolderColorHex(parentDir)
                            }
                        } else {
                            null
                        }
                    }
                    activeWindowFolderColorHex = resolvedColor
                }

                var hadWindowsOpen by remember { mutableStateOf(false) }
                LaunchedEffect(openWindows) {
                    if (openWindows.isNotEmpty()) {
                        hadWindowsOpen = true
                    } else if (hadWindowsOpen) {
                        delay(250.milliseconds)
                        if (openWindows.isEmpty() && !activity.sessionManager.isModalOrDialogOpen() && !activity.isFinishing) {
                            Log.i("CanvasActivity", "All Xournal++ windows closed. Finishing session cleanly.")
                            if (!activity.sessionManager.stopSession()) {
                                try {
                                    activity.sendBroadcast(Intent("dev.ilamparithi.aournalpp.ACTION_SESSION_CLOSED").setPackage(activity.packageName))
                                } catch (_: Exception) {}
                            }
                            activity.navigateBackToHome()
                            activity.finish()
                        }
                    }
                }

                androidx.compose.runtime.LaunchedEffect(liveTitle) {
                    val title = liveTitle?.removePrefix("*")?.removeSuffix("*")?.trim()
                    if (!title.isNullOrBlank() && title != "New Note" && title != "Unsaved Document" && title != "Preferences") {
                        withContext(Dispatchers.IO) {
                            if (targetPath != null) {
                                val currentFile = File(targetPath)
                                if (currentFile.name.equals(title, ignoreCase = true) || currentFile.nameWithoutExtension.equals(title, ignoreCase = true)) {
                                    dev.ilamparithi.aournalpp.data.DocumentRepository.getInstance(activity).recordNoteOpened(currentFile.absolutePath)
                                    return@withContext
                                }
                            }
                            val repo = dev.ilamparithi.aournalpp.data.DocumentRepository.getInstance(activity)
                            val root = repo.getRootNotesDirectory()
                            val directFile = File(root, if (title.endsWith(".xopp", ignoreCase = true) || title.endsWith(".pdf", ignoreCase = true) || title.endsWith(".xoj", ignoreCase = true)) title else "$title.xopp")
                            if (directFile.exists() && directFile.isFile) {
                                repo.recordNoteOpened(directFile.absolutePath)
                            }
                        }
                    }
                }

                val baseDocumentName = remember(targetPath, initialTitle) {
                    targetPath?.let { File(it).nameWithoutExtension } ?: (initialTitle ?: "New Note")
                }
                val displayTitle = remember(openWindows, currentDisplayWindow, liveTitle, activePromptTitle, alwaysShowFileName, openPreferences, baseDocumentName, initialTitle) {
                    val raw = currentDisplayWindow?.title?.takeIf { it.isNotBlank() && it != "Xournal++" }
                        ?: if (!liveTitle.isNullOrBlank() && liveTitle != "Xournal++") {
                            liveTitle!!
                        } else if (openPreferences && (liveTitle == null || liveTitle?.removePrefix("*")?.trim() == "New Note" || liveTitle?.removePrefix("*")?.trim() == "Unsaved Document")) {
                            "Preferences"
                        } else {
                            initialTitle ?: "New Note"
                        }

                    val fileName = if (alwaysShowFileName) {
                        val isDirty = raw.startsWith("*") || raw.endsWith("*")
                        val clean = raw.removePrefix("*").trim()
                        val base = if (clean.equals("New Note", ignoreCase = true) || clean.equals("Unsaved Document", ignoreCase = true) || clean.equals("Preferences", ignoreCase = true)) {
                            clean
                        } else {
                            File(clean).nameWithoutExtension.ifBlank { clean }
                        }
                        if (isDirty) "*$base" else base
                    } else {
                        raw
                    }

                    val prompt = activePromptTitle?.trim()
                    if (!prompt.isNullOrBlank()) {
                        "$fileName - $prompt"
                    } else {
                        fileName
                    }
                }

                val windowIcon = remember(displayTitle, activePromptTitle) {
                    WindowTitleHelper.resolveWindowIcon(displayTitle, activePromptTitle)
                }

                var defaultNormX by remember {
                    mutableFloatStateOf(x11Prefs.getFloat(X11Preferences.KEY_TOOLBAR_POS_X_RATIO, 0.5f))
                }
                var defaultNormY by remember {
                    mutableFloatStateOf(x11Prefs.getFloat(X11Preferences.KEY_TOOLBAR_POS_Y_RATIO, 0.0f))
                }
                var showStylusClickOverride by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_SHOW_STYLUS_CLICK_OVERRIDE, false))
                }
                var showTouchStylus by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_TOUCH_STYLUS, true))
                }
                var disableTouchStylusOnStylusHover by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_DISABLE_TOUCH_STYLUS_ON_STYLUS_HOVER, true))
                }
                var rememberFingerAsStylusState by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_REMEMBER_FINGER_AS_STYLUS_STATE, false))
                }
                var isFingerAsStylus by remember {
                    mutableStateOf(
                        if (rememberFingerAsStylusState) {
                            x11Prefs.getBoolean(X11Preferences.KEY_FINGER_AS_STYLUS_ENABLED, false)
                        } else {
                            false
                        }
                    )
                }
                var stylusClickMode by remember {
                    mutableIntStateOf(1)
                }
                var showTitle by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_TITLE, true))
                }
                var showBack by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_BACK, true))
                }
                var showClose by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_CLOSE, true))
                }
                var showWindowSwitcher by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_WINDOW_SWITCHER, true))
                }
                var showSnapLayouts by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_SNAP_LAYOUTS, true))
                }
                var showNewWindow by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_NEW_WINDOW, true))
                }
                var showNewNoteDialogInCanvas by remember { mutableStateOf(false) }
                var newNoteDefaultNameInCanvas by remember { mutableStateOf("") }
                var targetFolderForNewNoteInCanvas by remember { mutableStateOf<File?>(null) }
                var allFoldersForNewNoteInCanvas by remember { mutableStateOf<List<FolderItem>>(emptyList()) }
                var isSpawningNewWindow by remember { mutableStateOf(false) }
                var showKeyboard by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_KEYBOARD, true))
                }
                var showDragHandle by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_DRAG_HANDLE, true))
                }
                var showCut by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_CUT, true))
                }
                var showCopy by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_COPY, true))
                }
                var showPaste by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_PASTE, true))
                }
                var showImage by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_IMAGE, true))
                }
                var showSync by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_SYNC, true))
                }
                var showImageSourceDialog by viewModel.showImageSourceDialog
                var stylusHoverExpands by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_STYLUS_HOVER_EXPANDS, true))
                }

                DisposableEffect(x11Prefs, coordinator) {
                    val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
                        when (key) {
                            X11Preferences.KEY_TOOLBAR_ENABLED -> {
                                val enabled = prefs.getBoolean(key, true)
                                toolbarEnabled = enabled
                                coordinator.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.ToolbarEnabledChanged(enabled))
                            }
                            X11Preferences.KEY_TOOLBAR_PIN_BUTTON_MODE ->
                                pinButtonMode = prefs.getBoolean(key, true)
                            X11Preferences.KEY_TOOLBAR_AUTO_COLLAPSE_TIMEOUT_MS ->
                                autoCollapseTimeoutMs = prefs.getInt(key, 5000)
                            X11Preferences.KEY_TOOLBAR_ALWAYS_SHOW_FILE_NAME ->
                                alwaysShowFileName = prefs.getBoolean(key, false)
                            X11Preferences.KEY_TOOLBAR_START_COLLAPSED ->
                                startCollapsed = prefs.getBoolean(key, false)
                            X11Preferences.KEY_TOOLBAR_STYLUS_HOVER_EXPANDS ->
                                stylusHoverExpands = prefs.getBoolean(key, true)
                            X11Preferences.KEY_TOOLBAR_SHOW_TITLE ->
                                showTitle = prefs.getBoolean(key, true)
                            X11Preferences.KEY_TOOLBAR_SHOW_BACK ->
                                showBack = prefs.getBoolean(key, true)
                            X11Preferences.KEY_TOOLBAR_SHOW_CLOSE ->
                                showClose = prefs.getBoolean(key, true)
                            X11Preferences.KEY_TOOLBAR_SHOW_WINDOW_SWITCHER ->
                                showWindowSwitcher = prefs.getBoolean(key, true)
                            X11Preferences.KEY_TOOLBAR_SHOW_SNAP_LAYOUTS ->
                                showSnapLayouts = prefs.getBoolean(key, true)
                            X11Preferences.KEY_TOOLBAR_SHOW_NEW_WINDOW ->
                                showNewWindow = prefs.getBoolean(key, true)
                            X11Preferences.KEY_TOOLBAR_SHOW_KEYBOARD ->
                                showKeyboard = prefs.getBoolean(key, true)
                            X11Preferences.KEY_TOOLBAR_SHOW_DRAG_HANDLE ->
                                showDragHandle = prefs.getBoolean(key, true)
                            X11Preferences.KEY_TOOLBAR_SHOW_CUT ->
                                showCut = prefs.getBoolean(key, true)
                            X11Preferences.KEY_TOOLBAR_SHOW_COPY ->
                                showCopy = prefs.getBoolean(key, true)
                            X11Preferences.KEY_TOOLBAR_SHOW_PASTE ->
                                showPaste = prefs.getBoolean(key, true)
                            X11Preferences.KEY_TOOLBAR_SHOW_IMAGE ->
                                showImage = prefs.getBoolean(key, true)
                            X11Preferences.KEY_TOOLBAR_SHOW_SYNC ->
                                showSync = prefs.getBoolean(key, true)
                            X11Preferences.KEY_TOOLBAR_POS_X_RATIO ->
                                defaultNormX = prefs.getFloat(key, 0.5f)
                            X11Preferences.KEY_TOOLBAR_POS_Y_RATIO ->
                                defaultNormY = prefs.getFloat(key, 0.0f)
                            X11Preferences.KEY_SHOW_STYLUS_CLICK_OVERRIDE ->
                                showStylusClickOverride = prefs.getBoolean(key, false)
                            X11Preferences.KEY_TOOLBAR_SHOW_TOUCH_STYLUS ->
                                showTouchStylus = prefs.getBoolean(key, true)
                            X11Preferences.KEY_DISABLE_TOUCH_STYLUS_ON_STYLUS_HOVER ->
                                disableTouchStylusOnStylusHover = prefs.getBoolean(key, true)
                            X11Preferences.KEY_REMEMBER_FINGER_AS_STYLUS_STATE ->
                                rememberFingerAsStylusState = prefs.getBoolean(key, false)
                        }
                    }
                    x11Prefs.registerOnSharedPreferenceChangeListener(listener)
                    onDispose {
                        x11Prefs.unregisterOnSharedPreferenceChangeListener(listener)
                    }
                }

                LaunchedEffect(preferenceVersion) {
                    if (preferenceVersion > 0) {
                        val newToolbarEnabled = x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_ENABLED, true)
                        if (toolbarEnabled != newToolbarEnabled) {
                            toolbarEnabled = newToolbarEnabled
                            coordinator.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.ToolbarEnabledChanged(newToolbarEnabled))
                        }
                        pinButtonMode = x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_PIN_BUTTON_MODE, true)
                        autoCollapseTimeoutMs = x11Prefs.getInt(X11Preferences.KEY_TOOLBAR_AUTO_COLLAPSE_TIMEOUT_MS, 5000)
                        alwaysShowFileName = x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_ALWAYS_SHOW_FILE_NAME, false)
                        startCollapsed = x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_START_COLLAPSED, false)
                        stylusHoverExpands = x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_STYLUS_HOVER_EXPANDS, true)
                        showTitle = x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_TITLE, true)
                        showBack = x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_BACK, true)
                        showClose = x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_CLOSE, true)
                        showWindowSwitcher = x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_WINDOW_SWITCHER, true)
                        showSnapLayouts = x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_SNAP_LAYOUTS, true)
                        showNewWindow = x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_NEW_WINDOW, true)
                        showKeyboard = x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_KEYBOARD, true)
                        showDragHandle = x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_DRAG_HANDLE, true)
                        showCut = x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_CUT, true)
                        showCopy = x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_COPY, true)
                        showPaste = x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_PASTE, true)
                        showImage = x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_IMAGE, true)
                        showSync = x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_SYNC, true)
                        defaultNormX = x11Prefs.getFloat(X11Preferences.KEY_TOOLBAR_POS_X_RATIO, 0.5f)
                        defaultNormY = x11Prefs.getFloat(X11Preferences.KEY_TOOLBAR_POS_Y_RATIO, 0.0f)
                        showStylusClickOverride = x11Prefs.getBoolean(X11Preferences.KEY_SHOW_STYLUS_CLICK_OVERRIDE, false)
                        showTouchStylus = x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_TOUCH_STYLUS, true)
                        disableTouchStylusOnStylusHover = x11Prefs.getBoolean(X11Preferences.KEY_DISABLE_TOUCH_STYLUS_ON_STYLUS_HOVER, true)
                        rememberFingerAsStylusState = x11Prefs.getBoolean(X11Preferences.KEY_REMEMBER_FINGER_AS_STYLUS_STATE, false)
                        isFullscreen = x11Prefs.getBoolean(X11Preferences.KEY_FULLSCREEN, false)
                        activity.inputHandler?.let { handler ->
                            handler.isDisableTouchStylusOnStylusHover = disableTouchStylusOnStylusHover
                            handler.isFingerAsStylusEnabled = isFingerAsStylus
                        }
                    }
                }

                fun captureCurrentWindowPreview(onCaptured: ((Bitmap) -> Unit)? = null) {
                    val surfaceView = activity.activeLorieView?.pictureView ?: return
                    if (surfaceView.width <= 0 || surfaceView.height <= 0) return
                    val surface = surfaceView.holder.surface
                    if (surface == null || !surface.isValid) return
                    if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
                    try {
                        val bitmap = createBitmap(surfaceView.width, surfaceView.height)
                        PixelCopy.request(surfaceView, bitmap, { result ->
                            if (result == PixelCopy.SUCCESS) {
                                onCaptured?.invoke(bitmap)
                            } else if (!bitmap.isRecycled) {
                                // Recycle failed capture buffer immediately so it never leaks (B26)
                                bitmap.recycle()
                            }
                        }, Handler(Looper.getMainLooper()))
                    } catch (e: Exception) {
                        Log.w("CanvasActivity", "PixelCopy capture failed", e)
                    }
                }

                fun syncWorkspaceState(previewTimestamp: Long = System.currentTimeMillis()) {
                    val session = ActiveSessionTracker.getActiveSession(activity.env.tmpDir) ?: return
                    val cur = coordinator.state.value
                    val wins = cur.openWindows.ifEmpty { activity.sessionManager.queryOpenWindows() }
                    val isAudioRecording = if (activity.isSupervisorInitialized()) activity.supervisor.isAudioRecordingActive() else false

                    val winEntries = wins.map { win ->
                        val rawTitle = win.title
                        val clean = ProcessSupervisor.sanitizeWindowTitle(rawTitle)
                        val isDirty = rawTitle.startsWith("*") || rawTitle.contains("*") || clean.startsWith("*")
                        val cleanNoAsterisk = ProcessSupervisor.cleanNoteTitle(rawTitle)
                        val resolvedFile = ProcessSupervisor.resolveNoteFile(activity.env.getNotesDirectory(), rawTitle)
                        val matchedPath = when {
                            resolvedFile != null -> resolvedFile.absolutePath
                            targetPath != null && (File(targetPath).name.equals(cleanNoAsterisk, ignoreCase = true) ||
                                    File(targetPath).nameWithoutExtension.equals(cleanNoAsterisk, ignoreCase = true)) -> targetPath
                            cleanNoAsterisk == "New Note" || cleanNoAsterisk == "Unsaved Document" || cleanNoAsterisk == "Untitled" -> null
                            else -> targetPath
                        }

                        ActiveWindowEntry(
                            id = win.id,
                            title = rawTitle,
                            cleanTitle = cleanNoAsterisk.ifBlank { "New Note" },
                            filePath = matchedPath,
                            isActive = (win.id == cur.activeWindowId) || (cur.activeWindowId == null && win.isActive),
                            isDirty = isDirty,
                            hasConflict = false,
                            isAudioRecording = isAudioRecording && (win.id == cur.activeWindowId || win.isActive)
                        )
                    }

                    val filesGrouped = winEntries.filter { !it.filePath.isNullOrBlank() }.groupBy { it.filePath }
                    val conflictingPaths = filesGrouped.filter { it.value.size > 1 }.keys

                    val finalEntries = winEntries.map { entry ->
                        if (entry.filePath in conflictingPaths) {
                            entry.copy(hasConflict = true)
                        } else {
                            entry
                        }
                    }

                    val overlayWid = (cur.presentation as? ForegroundPresentation.FullscreenOverlay)?.windowId
                    val state = ActiveWorkspaceState(
                        sessionInfo = session,
                        windows = finalEntries,
                        snapMode = cur.activeMode.id,
                        activeLayoutId = cur.activeLayoutId,
                        isMirrored = cur.isMirrored,
                        foregroundPresentation = cur.presentation.id,
                        overlayWindowId = overlayWid,
                        slotAssignments = cur.slotAssignments.toMap(),
                        dividerRatios = cur.dividerRatios.toMap(),
                        previewTimestamp = previewTimestamp
                    )

                    ActiveWorkspaceTracker.setWorkspaceState(activity.env.tmpDir, state)
                }

                fun updateSlotPreviewsFromScreen(bmp: Bitmap, forcedWindowId: String? = null) {
                    val tmpDir = activity.env.tmpDir
                    val cur = coordinator.state.value
                    val isBlocked = isModalOrDialogOpen ||
                        (activePromptTitle != null) ||
                        showEmergencyForceCloseDialog ||
                        showImageSourceDialog ||
                        showNewNoteDialogInCanvas ||
                        cur.showWindowSwitcherGallery ||
                        cur.showSnapAssistHost ||
                        cur.transition.isActive

                    val plan = if (forcedWindowId != null && cur.presentation != ForegroundPresentation.SplitStage) {
                        WindowPreviewStore.CapturePlan.SingleFullViewport(forcedWindowId)
                    } else {
                        WindowPreviewStore.resolveCapturePlan(
                            presentation = cur.presentation,
                            activeWindowId = cur.activeWindowId ?: cur.openWindows.find { it.isActive }?.id,
                            isOverlayOrDialogVisible = isBlocked
                        )
                    }

                    when (plan) {
                        WindowPreviewStore.CapturePlan.Skip -> return
                        is WindowPreviewStore.CapturePlan.SingleFullViewport -> {
                            previewStore.put(plan.windowId, bmp, isFullViewport = true, mruOrder = cur.mruOrder)
                            activity.lifecycleScope.launch(Dispatchers.IO) {
                                WindowPreviewManager.savePreview(tmpDir, plan.windowId, bmp)
                                WindowPreviewManager.saveStageComposite(tmpDir, bmp)
                                syncWorkspaceState()
                            }
                        }
                        WindowPreviewStore.CapturePlan.CompositeOnly -> {
                            val activeId = cur.activeWindowId ?: cur.openWindows.find { it.isActive }?.id
                            if (activeId != null) {
                                previewStore.put(activeId, bmp, isFullViewport = true, mruOrder = cur.mruOrder)
                            }
                            activity.lifecycleScope.launch(Dispatchers.IO) {
                                WindowPreviewManager.saveStageComposite(tmpDir, bmp)
                                syncWorkspaceState()
                            }
                        }
                        WindowPreviewStore.CapturePlan.SplitCompositeAndCrop -> {
                            val geos = cur.snapGeometries.toList()
                            val slots = cur.slotAssignments.toMap()
                            val mru = cur.mruOrder.toList()
                            // Crop split-slot thumbnails off the Main thread (B26)
                            activity.lifecycleScope.launch(Dispatchers.Default) {
                                WindowPreviewManager.saveStageComposite(tmpDir, bmp)
                                for ((slotIndex, x, y, width, height) in geos) {
                                    val winId = slots[slotIndex] ?: continue
                                    val cropX = x.coerceIn(0, bmp.width - 1)
                                    val cropY = y.coerceIn(0, bmp.height - 1)
                                    val cropW = width.coerceAtMost(bmp.width - cropX)
                                    val cropH = height.coerceAtMost(bmp.height - cropY)
                                    if (cropW > 20 && cropH > 20) {
                                        try {
                                            val cropped = Bitmap.createBitmap(bmp, cropX, cropY, cropW, cropH)
                                            WindowPreviewManager.savePreview(tmpDir, winId, cropped)
                                            withContext(Dispatchers.Main) {
                                                previewStore.put(winId, cropped, isFullViewport = false, mruOrder = mru)
                                            }
                                        } catch (e: Exception) {
                                            Log.w("CanvasActivity", "Failed to crop slot thumbnail", e)
                                        }
                                    }
                                }
                                withContext(Dispatchers.IO) {
                                    syncWorkspaceState()
                                }
                            }
                        }
                    }
                }

                // Single-lane IO executor for ALL X11/Openbox side effects (zero Main-thread IPC — B28)
                val commandExecutor = remember(activity, coordinator) {
                    X11CommandExecutor(
                        gateway = activity.supervisor,
                        scope = activity.lifecycleScope,
                        ioDispatcher = Dispatchers.IO,
                        onCapturePreview = { winId, _ ->
                            activity.lifecycleScope.launch(Dispatchers.Main) {
                                delay(120.milliseconds)
                                captureCurrentWindowPreview { freshBmp ->
                                    updateSlotPreviewsFromScreen(freshBmp, forcedWindowId = winId)
                                }
                            }
                        },
                        onPersistWorkspaceState = {
                            activity.lifecycleScope.launch(Dispatchers.IO) {
                                syncWorkspaceState()
                            }
                        }
                    )
                }

                DisposableEffect(commandExecutor) {
                    commandExecutor.start()
                    onDispose { commandExecutor.stop() }
                }

                LaunchedEffect(coordinator, commandExecutor) {
                    coordinator.effects.collect { effect ->
                        commandExecutor.submit(effect)
                    }
                }

                DisposableEffect(activity, coordinator) {
                    activity.hardwareAltTabHandler = { forward, hasFocus ->
                        coordinator.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.HardwareAltTab(forward, hasFocus))
                    }
                    activity.targetWindowRequestHandler = { wid ->
                        coordinator.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.SelectWindow(wid, allowTransition = false))
                    }
                    activity.canCaptureSingleFullViewportPreview = {
                        val cur = coordinator.state.value
                        val plan = WindowPreviewStore.resolveCapturePlan(
                            presentation = cur.presentation,
                            activeWindowId = cur.activeWindowId ?: cur.openWindows.find { it.isActive }?.id,
                            isOverlayOrDialogVisible = cur.isModalOrDialogOpen || cur.showWindowSwitcherGallery || cur.showSnapAssistHost
                        )
                        (plan as? WindowPreviewStore.CapturePlan.SingleFullViewport)?.windowId
                    }
                    onDispose {
                        activity.hardwareAltTabHandler = null
                        activity.targetWindowRequestHandler = null
                        activity.canCaptureSingleFullViewportPreview = null
                    }
                }

                // Feed watcher snapshots into coordinator (no layout side effects on pure focus changes — B16!)
                LaunchedEffect(openWindows, activeWindowId, lastActiveDocumentId, isModalOrDialogOpen, activePromptTitle) {
                    val prevIds = coordinator.state.value.knownWindowIds
                    val newIds = openWindows.map { it.id }.toSet()
                    val closedIds = prevIds - newIds
                    if (closedIds.isNotEmpty()) {
                        previewStore.removeClosed(closedIds)
                    }
                    coordinator.dispatch(
                        WorkspaceWindowCoordinator.WorkspaceIntent.WindowsSnapshotChanged(
                            windows = openWindows,
                            activeWindowId = activeWindowId,
                            lastActiveDocumentId = lastActiveDocumentId,
                            isModalOrDialogOpen = isModalOrDialogOpen,
                            activePromptTitle = activePromptTitle
                        )
                    )
                }

                fun performQuickSwitch(forward: Boolean = true) {
                    coordinator.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.QuickSwitch(forward = forward))
                }

                fun performOpenNewWindowInstant() {
                    val isDialogActive = activity.sessionManager.isModalOrDialogOpenFlow.value
                    if (!FloatingToolbarUtils.canTriggerNewWindow(isSpawningNewWindow, isDialogActive)) {
                        if (isDialogActive) {
                            dev.ilamparithi.aournalpp.ui.common.AppToastController.show("Close open dialogs before opening a new window")
                        }
                        return
                    }
                    isSpawningNewWindow = true
                    activity.lifecycleScope.launch(Dispatchers.IO) {
                        try {
                            val repository = DocumentRepository.getInstance(activity)
                            val notesRoot = repository.getRootNotesDirectory()
                            val activeEntry = openWindows.find { it.isActive }
                            val currentFile = activeEntry?.let { ProcessSupervisor.resolveNoteFile(notesRoot, it.title) }
                                ?: (targetPath?.let { File(it) })
                            val targetDir = FloatingToolbarUtils.resolveTargetFolderForNewNote(currentFile, notesRoot)
                            val templatePattern = FileNameTemplateEngine.getNewFileTemplate(activity)
                            val defaultName = FileNameTemplateEngine.evaluate(templatePattern, activity)
                            val result = repository.createBlankNote(defaultName, targetDir)
                            if (result.isSuccess) {
                                val newFile = result.getOrThrow()
                                repository.recordNoteOpened(newFile.absolutePath)
                                withContext(Dispatchers.Main) {
                                    dev.ilamparithi.aournalpp.ui.common.AppToastController.show("Opening ${newFile.name}...")
                                }
                                activity.sessionManager.openNoteInNewWindow(newFile.absolutePath)
                            } else {
                                withContext(Dispatchers.Main) {
                                    dev.ilamparithi.aournalpp.ui.common.AppToastController.show("Failed to create note: ${result.exceptionOrNull()?.message}")
                                }
                            }
                        } catch (e: Exception) {
                            Log.e("CanvasScreen", "Failed to launch new window instant", e)
                        } finally {
                            delay(1000)
                            isSpawningNewWindow = false
                        }
                    }
                }

                fun performOpenNewWindowDialog() {
                    val isDialogActive = activity.sessionManager.isModalOrDialogOpenFlow.value
                    if (isDialogActive) {
                        dev.ilamparithi.aournalpp.ui.common.AppToastController.show("Close open dialogs before opening a new window")
                        return
                    }
                    activity.lifecycleScope.launch(Dispatchers.IO) {
                        val repository = DocumentRepository.getInstance(activity)
                        val notesRoot = repository.getRootNotesDirectory()
                        val activeEntry = openWindows.find { it.isActive }
                        val currentFile = activeEntry?.let { ProcessSupervisor.resolveNoteFile(notesRoot, it.title) }
                            ?: (targetPath?.let { File(it) })
                        val targetDir = FloatingToolbarUtils.resolveTargetFolderForNewNote(currentFile, notesRoot)
                        val templatePattern = FileNameTemplateEngine.getNewFileTemplate(activity)
                        val defaultName = FileNameTemplateEngine.evaluate(templatePattern, activity)
                        val allFolders = repository.getAllFolders()
                        withContext(Dispatchers.Main) {
                            targetFolderForNewNoteInCanvas = targetDir
                            newNoteDefaultNameInCanvas = defaultName
                            allFoldersForNewNoteInCanvas = allFolders
                            showNewNoteDialogInCanvas = true
                        }
                    }
                }

                BackHandler(enabled = true) {
                    if (showNewNoteDialogInCanvas) {
                        showNewNoteDialogInCanvas = false
                    } else if (showSnapAssistHost) {
                        coordinator.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.DismissSnapAssist)
                    } else if (showWindowSwitcherGallery) {
                        coordinator.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.DismissWindowGallery)
                    } else {
                        activity.handleSmartBackPress()
                    }
                }

                val wallpaperBitmap = remember(preferenceVersion) {
                    WallpaperHelper.resolveWallpaperBitmap(activity).asImageBitmap()
                }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    BoxWithConstraints(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        val canvasWidthPx = constraints.maxWidth.toFloat()
                        val canvasHeightPx = constraints.maxHeight.toFloat()

                        // Automatically re-adapt active snap layout & Openbox rules on viewport changes
                        LaunchedEffect(canvasWidthPx, canvasHeightPx) {
                            val vpW = canvasWidthPx.toInt()
                            val vpH = canvasHeightPx.toInt()
                            if (vpW > 0 && vpH > 0) {
                                coordinator.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.ViewportChanged(vpW, vpH))
                            }
                        }

                        var lastToastedCandidate by remember { mutableStateOf<String?>(null) }
                        var lastToastedOrientation by remember { mutableIntStateOf(-1) }

                        val currentOrientation = if (canvasWidthPx > canvasHeightPx) {
                            Configuration.ORIENTATION_LANDSCAPE
                        } else {
                            Configuration.ORIENTATION_PORTRAIT
                        }

                        // Dynamically flip open dialogs (e.g. Preferences) between windowed and fullscreen
                        // Respects toolbarEnabled for main document windows (B17) and passes localeDir (B17).
                        LaunchedEffect(canvasWidthPx, canvasHeightPx, uiScaleFloat, activeSnapMode, openWindows, activePromptTitle, activeWindowId, toolbarEnabled) {
                            val vpW = canvasWidthPx.toInt()
                            val vpH = canvasHeightPx.toInt()
                            if (vpW > 0 && vpH > 0 && activity.isSupervisorInitialized() && activeSnapMode == SnapLayoutMode.SINGLE) {
                                val currentSupervisor = activity.supervisor
                                val localeDir = File(activity.env.shareDir, "locale")
                                val activeLocale = dev.ilamparithi.aournalpp.runtime.LinuxLocaleManager.getSavedLocale(activity)
                                withContext(Dispatchers.IO) {
                                    val customizeTitles = DesktopConfigGenerator.resolveCustomizeToolbarTitles(
                                        localeDir = localeDir,
                                        activeLocale = activeLocale
                                    )

                                    fun adaptDialog(title: String, wid: String) {
                                        val req = WindowOrientationAdvisor.getWindowMinimumRequisition(title) ?: return
                                        val (reqW, reqH) = req
                                        val fits = WindowOrientationAdvisor.canFitFullscreen(vpW, vpH, reqW, reqH, uiScaleFloat)
                                        val isCustomizeToolbar = customizeTitles.any { title.contains(it, ignoreCase = true) }
                                        if (!isCustomizeToolbar) {
                                            commandExecutor.submit(
                                                WorkspaceWindowCoordinator.WorkspaceEffect.ApplyWindowState(
                                                    windowId = wid,
                                                    decorated = !fits,
                                                    maximized = fits
                                                )
                                            )
                                        }
                                    }

                                    // Adapt dialog ONLY if activeWindowId is NOT one of the main document windows
                                    val prompt = activePromptTitle?.trim()
                                    val promptWid = activeWindowId
                                    val isMainDoc = openWindows.any { it.id == promptWid }
                                    if (!prompt.isNullOrBlank() && !promptWid.isNullOrBlank() && !isMainDoc) {
                                        adaptDialog(prompt, promptWid)
                                    }
                                }
                            }
                        }

                        // Recommend landscape orientation toast when dialog cannot fit in current orientation but fits in landscape
                        LaunchedEffect(activePromptTitle, currentOrientation, canvasWidthPx, canvasHeightPx, uiScaleFloat) {
                            val vpW = canvasWidthPx.toInt()
                            val vpH = canvasHeightPx.toInt()
                            val dispW = activity.resources.displayMetrics.widthPixels
                            val dispH = activity.resources.displayMetrics.heightPixels

                            val candidateTitle = activePromptTitle?.trim()?.takeIf { it.isNotBlank() }

                            if (candidateTitle.isNullOrBlank()) {
                                lastToastedCandidate = null
                                lastToastedOrientation = -1
                            } else {
                                val shouldAdvise = WindowOrientationAdvisor.shouldRecommendLandscape(
                                    windowTitle = candidateTitle,
                                    currentWidth = vpW,
                                    currentHeight = vpH,
                                    displayWidth = dispW,
                                    displayHeight = dispH,
                                    uiScale = uiScaleFloat
                                )
                                if (shouldAdvise && (lastToastedCandidate != candidateTitle || lastToastedOrientation != currentOrientation)) {
                                    lastToastedCandidate = candidateTitle
                                    lastToastedOrientation = currentOrientation
                                    dev.ilamparithi.aournalpp.ui.common.AppToastController.show(activity.getString(R.string.dialog_best_viewed_in_landscape))
                                }
                            }
                        }

                        // Periodic live window snapshot synchronization (paused whenever any overlay/dialog covers canvas — B25)
                        LaunchedEffect(Unit) {
                            while (isActive) {
                                delay(5000.milliseconds)
                                if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                                    continue
                                }
                                val cur = coordinator.state.value
                                val isBlocked = isModalOrDialogOpen ||
                                    (activePromptTitle != null) ||
                                    showEmergencyForceCloseDialog ||
                                    showImageSourceDialog ||
                                    showNewNoteDialogInCanvas ||
                                    cur.showWindowSwitcherGallery ||
                                    cur.showSnapAssistHost ||
                                    cur.transition.isActive
                                val view = activity.activeLorieView
                                if (!isBlocked && view != null && view.width > 0 && view.height > 0) {
                                    captureCurrentWindowPreview { freshBmp ->
                                        updateSlotPreviewsFromScreen(freshBmp)
                                    }
                                }
                            }
                        }

                        // Wallpaper Backdrop Layer (covers edge-to-edge)
                        Image(
                            bitmap = wallpaperBitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )

                        val currentRotation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            activity.display?.rotation ?: Surface.ROTATION_0
                        } else {
                            @Suppress("DEPRECATION")
                            activity.windowManager.defaultDisplay.rotation
                        }

                        val safeCustom = remember(preferenceVersion) { x11Prefs.getBoolean(X11Preferences.KEY_SAFE_AREA_CUSTOM_EDGES, false) }
                        val safeAll = remember(preferenceVersion) { x11Prefs.getInt(X11Preferences.KEY_SAFE_AREA_MARGIN_ALL, 0) }
                        val rawLeft = remember(safeCustom, safeAll, preferenceVersion) { if (safeCustom) x11Prefs.getInt(X11Preferences.KEY_SAFE_AREA_LEFT, 0) else safeAll }
                        val rawTop = remember(safeCustom, safeAll, preferenceVersion) { if (safeCustom) x11Prefs.getInt(X11Preferences.KEY_SAFE_AREA_TOP, 0) else safeAll }
                        val rawRight = remember(safeCustom, safeAll, preferenceVersion) { if (safeCustom) x11Prefs.getInt(X11Preferences.KEY_SAFE_AREA_RIGHT, 0) else safeAll }
                        val rawBottom = remember(safeCustom, safeAll, preferenceVersion) { if (safeCustom) x11Prefs.getInt(X11Preferences.KEY_SAFE_AREA_BOTTOM, 0) else safeAll }
                        val refRotation = remember(preferenceVersion) { x11Prefs.getInt(X11Preferences.KEY_SAFE_AREA_REF_ROTATION, Surface.ROTATION_0) }
                        val disableInMulti = remember(preferenceVersion) { x11Prefs.getBoolean(X11Preferences.KEY_SAFE_AREA_DISABLE_IN_MULTIWINDOW, true) }
                        var centerTopBarWithinBounds by remember {
                            mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOP_BAR_CENTER_WITHIN_BOUNDS, false))
                        }

                        LaunchedEffect(preferenceVersion) {
                            if (preferenceVersion > 0) {
                                centerTopBarWithinBounds = x11Prefs.getBoolean(X11Preferences.KEY_TOP_BAR_CENTER_WITHIN_BOUNDS, false)
                            }
                        }

                        val isAndroidMultiWindow = activity.isInMultiWindowMode
                        val effectiveInsets = remember(disableInMulti, isAndroidMultiWindow, rawLeft, rawTop, rawRight, rawBottom, refRotation, currentRotation) {
                            if (disableInMulti && isAndroidMultiWindow) {
                                SafeAreaInsets(0, 0, 0, 0)
                            } else {
                                getRotatedSafeAreaInsets(
                                    calibrated = SafeAreaInsets(rawLeft, rawTop, rawRight, rawBottom),
                                    refRotation = refRotation,
                                    currentRotation = currentRotation
                                )
                            }
                        }

                        val systemBarPadding = if (isFullscreen) {
                            PaddingValues(0.dp)
                        } else {
                            WindowInsets.systemBars.asPaddingValues()
                        }

                        val viewportModifier = Modifier
                            .fillMaxSize()
                            .padding(
                                start = effectiveInsets.left.dp + systemBarPadding.calculateStartPadding(LayoutDirection.Ltr),
                                top = effectiveInsets.top.dp + systemBarPadding.calculateTopPadding(),
                                end = effectiveInsets.right.dp + systemBarPadding.calculateEndPadding(LayoutDirection.Ltr),
                                bottom = effectiveInsets.bottom.dp + systemBarPadding.calculateBottomPadding()
                            )

                        X11Viewport(
                            modifier = viewportModifier,
                            onLorieViewReady = { lorieView ->
                                activity.activeLorieView = lorieView
                                activity.setupDragAndDropListener(lorieView)
                                (lorieView.parent as? FrameLayout)?.let { frameLayout ->
                                    var consumingFocusGesture = false
                                    frameLayout.setOnTouchListener { _, event ->
                                        val action = event.actionMasked
                                        if (action == MotionEvent.ACTION_DOWN) {
                                            frameLayout.requestUnbufferedDispatch(event)
                                            val toolType = event.getToolType(0)
                                            val isStylusOrEraser =
                                                toolType == MotionEvent.TOOL_TYPE_STYLUS ||
                                                toolType == MotionEvent.TOOL_TYPE_ERASER
                                            when (coordinator.onTouchDownInViewport(event.x, event.y, isStylusOrEraser)) {
                                                is WorkspaceWindowCoordinator.TouchAction.SwitchAndConsume -> {
                                                    consumingFocusGesture = true
                                                    return@setOnTouchListener true
                                                }
                                                is WorkspaceWindowCoordinator.TouchAction.SwitchAndForward -> {
                                                    consumingFocusGesture = false
                                                }
                                                WorkspaceWindowCoordinator.TouchAction.ForwardToX11 -> {
                                                    consumingFocusGesture = false
                                                }
                                            }
                                        } else if (consumingFocusGesture) {
                                            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                                                consumingFocusGesture = false
                                            }
                                            return@setOnTouchListener true
                                        }
                                        activity.inputHandler?.handleTouchEvent(frameLayout, lorieView, event) ?: false
                                    }
                                }
                                activity.sessionManager.startSession(lorieView, targetPath, openPreferences)
                            },
                            onInputHandlerReady = { handler ->
                                activity.inputHandler = handler
                                handler.isDisableTouchStylusOnStylusHover = disableTouchStylusOnStylusHover
                                handler.setTouchStylusStateListener {
                                    activity.runOnUiThread {
                                        isFingerAsStylus = false
                                        if (rememberFingerAsStylusState) {
                                            x11Prefs.edit {putBoolean(X11Preferences.KEY_FINGER_AS_STYLUS_ENABLED, false)}
                                        }
                                    }
                                }
                                handler.isFingerAsStylusEnabled = isFingerAsStylus
                                handler.stylusInputHelperMode = stylusClickMode
                            },
                            onInputSenderReady = { sender ->
                                activity.inputSender = sender
                            },
                            onPenMapperReady = { mapper ->
                                activity.penMapper = mapper
                            }
                        )

                        // Seamless Entry Cover Overlay (eliminates X11 black frame / surface flicker on all launches)
                        if (entrySnapshotAlpha.value > 0f) {
                            Box(
                                modifier = viewportModifier
                                    .zIndex(12f)
                                    .graphicsLayer { alpha = entrySnapshotAlpha.value }
                                    .background(MaterialTheme.colorScheme.background)
                            ) {
                                if (entrySnapshotBitmap != null) {
                                    Image(
                                        bitmap = entrySnapshotBitmap!!.asImageBitmap(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }

                        // M3 Forward/Backward Window Switch Transition Overlay (directly over viewport)
                        if (isSwitchTransitionActive && transitionTargetWindow != null) {
                            val targetWin = transitionTargetWindow!!
                            val targetTitle = targetWin.title.ifBlank { "Note" }
                            val targetIcon = remember(targetTitle) { WindowTitleHelper.resolveWindowIcon(targetTitle) }
                            val outgoingEntry = transitionState.outgoingWindowId?.let { previewStore.getEntry(it) }
                            val incomingEntry = transitionState.incomingWindowId?.let { previewStore.getEntry(it) }

                            Box(
                                modifier = viewportModifier
                                    .zIndex(10f)
                            ) {
                                WindowSwitchTransitionOverlay(
                                    sequence = transitionState.sequence,
                                    outgoingBitmap = outgoingEntry?.bitmap,
                                    outgoingIsFullViewport = outgoingEntry?.isFullViewport ?: true,
                                    incomingBitmap = incomingEntry?.bitmap,
                                    incomingIsFullViewport = incomingEntry?.isFullViewport ?: true,
                                    targetTitle = targetTitle,
                                    targetIcon = targetIcon,
                                    wallpaperBitmap = wallpaperBitmap,
                                    isForward = transitionState.isForward,
                                    onTransitionFinished = { seq ->
                                        coordinator.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.TransitionCompleted(seq))
                                    }
                                )
                            }
                        }

                        // Snap Divider Overlay (strictly active ONLY in SplitStage — hidden over FullscreenOverlay/Single/Unlocked — B4)
                        val isOverlayOrDialogBlocking = FloatingToolbarUtils.isSnapOverlayBlocked(
                            isModalOrDialogOpen = isModalOrDialogOpen,
                            activePromptTitle = activePromptTitle,
                            showEmergencyForceCloseDialog = showEmergencyForceCloseDialog,
                            showImageSourceDialog = showImageSourceDialog,
                            showNewNoteDialogInCanvas = showNewNoteDialogInCanvas,
                            showWindowSwitcherGallery = showWindowSwitcherGallery,
                            showSnapAssistHost = showSnapAssistHost,
                            isSwitchTransitionActive = isSwitchTransitionActive,
                            presentation = uiState.presentation
                        )

                        if (!isOverlayOrDialogBlocking) {
                            val vpW = activity.activeLorieView?.width?.takeIf { it > 0 } ?: canvasWidthPx.toInt()
                            val vpH = activity.activeLorieView?.height?.takeIf { it > 0 } ?: canvasHeightPx.toInt()
                            Box(
                                modifier = viewportModifier
                                    .zIndex(15f)
                            ) {
                                SnapDividerOverlay(
                                    viewportWidth = vpW,
                                    viewportHeight = vpH,
                                    dividers = snapDividers,
                                    onUpdateRatio = { id, ratio ->
                                        coordinator.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.DividerDragged(id, ratio))
                                    },
                                    onResetDivider = { id ->
                                        coordinator.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.ResetDivider(id))
                                    },
                                    onDragEnd = {
                                        coordinator.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.DividerDragEnded)
                                    }
                                )
                            }
                        }

                        // Snap Assist Segment Host (In-segment Note Selection Gallery)
                        AppAnimatedVisibility(
                            visible = showSnapAssistHost && snapGeometries.isNotEmpty(),
                            enter = EnterTransition.None,
                            exit = fadeOut(tween(durationMillis = 200, easing = FastOutSlowInEasing)),
                            modifier = viewportModifier.zIndex(20f)
                        ) {
                            SnapLayoutSegmentHost(
                                geometries = snapGeometries,
                                openWindows = openWindows,
                                previewCache = windowPreviewCache,
                                assignedSlotMap = snapSlotAssignments,
                                activeConfiguringSlot = activeConfiguringSlot,
                                onSelectWindowForSlot = { slotIdx, selectedWin ->
                                    coordinator.dispatch(
                                        WorkspaceWindowCoordinator.WorkspaceIntent.SelectSlotWindow(slotIdx, selectedWin.id)
                                    )
                                },
                                onSlotClicked = { slotIdx ->
                                    coordinator.dispatch(
                                        WorkspaceWindowCoordinator.WorkspaceIntent.SetConfiguringSlot(slotIdx)
                                    )
                                },
                                onDismiss = {
                                    coordinator.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.DismissSnapAssist)
                                }
                            )
                        }

                        // Floating Toolbar Overlay with Isolated Recomposition Scope (stays on top of window animations)
                        if (toolbarEnabled) {
                            dev.ilamparithi.aournalpp.ui.theme.FolderAccentTheme(
                                colorHex = activeWindowFolderColorHex
                            ) {
                            FloatingToolbarOverlay(
                                canvasWidthPx = canvasWidthPx,
                                canvasHeightPx = canvasHeightPx,
                                defaultNormX = defaultNormX,
                                defaultNormY = defaultNormY,
                                centerTopBarWithinBounds = centerTopBarWithinBounds,
                                effectiveInsets = effectiveInsets,
                                systemBarPadding = systemBarPadding,
                                isFullscreen = isFullscreen,
                                displayTitle = displayTitle,
                                windowIcon = windowIcon,
                                windowIndex = activeWindowIndex,
                                windowId = currentDisplayWindow?.id ?: "",
                                startCollapsed = startCollapsed,
                                pinButtonMode = pinButtonMode,
                                autoCollapseTimeoutMs = autoCollapseTimeoutMs,
                                showStylusClickOverride = showStylusClickOverride,
                                showTouchStylus = showTouchStylus,
                                isFingerAsStylus = isFingerAsStylus,
                                onToggleFingerAsStylus = {
                                    val next = !isFingerAsStylus
                                    isFingerAsStylus = next
                                    activity.inputHandler?.isFingerAsStylusEnabled = next
                                    if (rememberFingerAsStylusState) {
                                        x11Prefs.edit {putBoolean(X11Preferences.KEY_FINGER_AS_STYLUS_ENABLED, next)}
                                    }
                                },
                                stylusClickMode = stylusClickMode,
                                onStylusClickModeChange = { mode ->
                                    stylusClickMode = mode
                                    activity.inputHandler?.stylusInputHelperMode = mode
                                },
                                showTitle = showTitle,
                                showBack = showBack,
                                showClose = showClose,
                                showWindowSwitcher = FloatingToolbarUtils.isWindowSwitcherVisibleInToolbar(showWindowSwitcher, openWindows.size),
                                showSnapLayouts = showSnapLayouts && (openWindows.size > 1),
                                showNewWindow = FloatingToolbarUtils.isNewWindowButtonVisible(showNewWindow),
                                onOpenNewWindow = { performOpenNewWindowInstant() },
                                onOpenNewWindowDialog = { performOpenNewWindowDialog() },
                                activeSnapMode = activeSnapMode,
                                activeSnapConfig = uiState.snapState.activeConfig(),
                                isSnapMirrored = isSnapMirrored,
                                isLandscape = canvasWidthPx >= canvasHeightPx,
                                dividerRatios = uiState.dividerRatios,
                                isForwardSwitch = uiState.lastSwitchDirectionForward,
                                isRapidTitleSwitchHint = uiState.isRapidTitleSwitch,
                                onSelectSnapMode = { mode, mirrored ->
                                    coordinator.dispatch(
                                        WorkspaceWindowCoordinator.WorkspaceIntent.SelectSnapMode(
                                            mode = mode,
                                            mirrored = mirrored,
                                            layoutId = mode.id,
                                            configureIfMultiWindow = true
                                        )
                                    )
                                },
                                onToggleSnapMirror = {
                                    coordinator.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.ToggleMirror)
                                },
                                openWindowCount = openWindows.size.coerceAtLeast(1),
                                onQuickSwitchWindow = { performQuickSwitch(forward = true) },
                                onOpenWindowGallery = {
                                    captureCurrentWindowPreview { bmp ->
                                        updateSlotPreviewsFromScreen(bmp)
                                    }
                                    coordinator.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.OpenWindowGallery)
                                },
                                showKeyboard = showKeyboard,
                                showDragHandle = showDragHandle,
                                showCut = showCut,
                                showCopy = showCopy,
                                showPaste = showPaste,
                                showImage = showImage,
                                showSync = showSync,
                                isSyncing = activity.isSyncRunningState.value,
                                onSyncNow = {
                                    val vault = dev.ilamparithi.aournalpp.backup.security.CredentialsVault.getInstance(activity)
                                    if (!vault.hasActiveEnabledServices()) {
                                        dev.ilamparithi.aournalpp.ui.common.AppToastController.show(activity.getString(R.string.toast_no_cloud_configured))
                                    } else {
                                        val backupPrefs = dev.ilamparithi.aournalpp.backup.worker.BackupPreferences(activity)
                                        val netCheck = dev.ilamparithi.aournalpp.utils.NetworkUtils.checkSyncNetworkPreconditions(
                                            activity,
                                            wifiOnly = backupPrefs.isWifiOnlyEnabled
                                        )
                                        if (!netCheck.canSync) {
                                            dev.ilamparithi.aournalpp.ui.common.AppToastController.show(netCheck.errorMessage ?: "Network not available")
                                        } else {
                                            activity.triggerCloudSync()
                                        }
                                    }
                                },
                                onOpenImageSelector = {
                                    activity.lifecycleScope.launch {
                                        if (activity.sessionManager.isModalOrDialogOpen()) {
                                            dev.ilamparithi.aournalpp.ui.common.AppToastController.show("Close open dialogs before inserting image")
                                        } else {
                                            showImageSourceDialog = true
                                        }
                                    }
                                },
                                stylusHoverExpands = stylusHoverExpands,
                                onSmartBackPress = { activity.handleSmartBackPress() },
                                onCloseWindow = { activity.handleCloseWindow() },
                                onToggleKeyboard = {
                                    activity.activeLorieView?.let { view ->
                                        val insetsCtrl = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                                        if (activity.isKeyboardOpenState.value) {
                                            view.isKeyboardVisible = false
                                            insetsCtrl.hide(WindowInsetsCompat.Type.ime())
                                        } else {
                                            view.requestFocus()
                                            view.isKeyboardVisible = true
                                            insetsCtrl.show(WindowInsetsCompat.Type.ime())
                                        }
                                    } ?: run {
                                        val insetsCtrl = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                                        if (activity.isKeyboardOpenState.value) {
                                            insetsCtrl.hide(WindowInsetsCompat.Type.ime())
                                        } else {
                                            insetsCtrl.show(WindowInsetsCompat.Type.ime())
                                        }
                                    }
                                },
                                onInjectShortcut = { keyCode, shortcutStr ->
                                    activity.injectKeyboardShortcut(keyCode, shortcutStr)
                                },
                                isKeyboardOpen = activity.isKeyboardOpenState.value
                            )
                            }
                        }

                        // Window Switcher Gallery Overlay (Long-press on Window Switcher)
                        AppAnimatedVisibility(
                            visible = showWindowSwitcherGallery,
                            enter = EnterTransition.None,
                            exit = fadeOut(tween(durationMillis = 200, easing = FastOutSlowInEasing)),
                            modifier = Modifier.fillMaxSize().zIndex(200f)
                        ) {
                            val displayWindows = openWindows.ifEmpty {
                                activity.sessionManager.queryOpenWindows()
                            }
                            WindowSwitcherGallery(
                                windows = displayWindows,
                                previewCache = windowPreviewCache,
                                onSelectWindow = { selectedWin ->
                                    coordinator.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.DismissWindowGallery)
                                    val currentActiveId = uiState.activeWindowId ?: displayWindows.find { it.isActive }?.id
                                    if (!FloatingToolbarUtils.shouldPlaySlideAnimation(selectedWin.id, currentActiveId)) {
                                        return@WindowSwitcherGallery
                                    }
                                    coordinator.dispatch(
                                        WorkspaceWindowCoordinator.WorkspaceIntent.SelectWindow(
                                            windowId = selectedWin.id,
                                            allowTransition = true
                                        )
                                    )
                                },
                                onCloseWindow = { winToClose ->
                                    coordinator.dispatch(
                                        WorkspaceWindowCoordinator.WorkspaceIntent.CloseWindow(winToClose.id)
                                    )
                                },
                                onDismiss = {
                                    coordinator.dispatch(WorkspaceWindowCoordinator.WorkspaceIntent.DismissWindowGallery)
                                }
                            )
                        }

                        // Onscreen Mouse Helper Overlay for Trackpad mode
                        val showMouseHelper = remember {
                            x11Prefs.getBoolean(dev.ilamparithi.aournalpp.data.X11Preferences.KEY_SHOW_MOUSE_HELPER, false)
                                && x11Prefs.getString(dev.ilamparithi.aournalpp.data.X11Preferences.KEY_TOUCH_MODE, "3") == "1"
                        }
                        if (showMouseHelper) {
                            Surface(
                                modifier = if (isFullscreen) {
                                    Modifier
                                        .align(Alignment.BottomEnd)
                                        .navigationBarsPadding()
                                        .padding(end = 16.dp, bottom = 24.dp)
                                } else {
                                    Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(end = 16.dp, bottom = 16.dp)
                                }
                                .shadow(elevation = 8.dp, shape = RoundedCornerShape(16.dp)),
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                tonalElevation = 6.dp
                            ) {
                                Row(
                                    modifier = Modifier.padding(6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Button(
                                        onClick = {
                                            activity.activeLorieView?.let { v ->
                                                v.sendMouseEvent(0f, 0f, 1, true, true)
                                                v.sendMouseEvent(0f, 0f, 1, false, true)
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("Left")
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            activity.activeLorieView?.let { v ->
                                                v.sendMouseEvent(0f, 0f, 2, true, true)
                                                v.sendMouseEvent(0f, 0f, 2, false, true)
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("Middle")
                                    }
                                    Button(
                                        onClick = {
                                            activity.activeLorieView?.let { v ->
                                                v.sendMouseEvent(0f, 0f, 3, true, true)
                                                v.sendMouseEvent(0f, 0f, 3, false, true)
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("Right")
                                    }
                                }
                            }
                        }

                        // Emergency Force Close Dialog (Non-dismissible by 4th+ back presses)
                        if (showEmergencyForceCloseDialog) {
                            CanvasEmergencyForceCloseDialog(
                                onConfirmForceClose = {
                                    activity.showEmergencyForceCloseDialogState.value = false
                                    activity.sessionManager.stopSession()
                                    activity.finish()
                                },
                                onCancel = {
                                    activity.showEmergencyForceCloseDialogState.value = false
                                }
                            )
                        }

                        // Microphone Permission Settings Dialog (M3 animated, replaces legacy OS AlertDialog)
                        if (showMicSettingsDialog) {
                            dev.ilamparithi.aournalpp.ui.common.AppAlertDialog(
                                onDismissRequest = { activity.showMicSettingsDialogState.value = false },
                                properties = dev.ilamparithi.aournalpp.ui.AppDialogDefaults.Properties,
                                modifier = Modifier.promptWidth(),
                                icon = {
                                    Icon(
                                        imageVector = Icons.Default.Mic,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                title = {
                                    Text(
                                        text = stringResource(R.string.audio_permission_settings_title),
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                text = {
                                    Text(text = stringResource(R.string.audio_permission_settings_desc))
                                },
                                confirmButton = {
                                    val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
                                    Button(
                                        onClick = {
                                            dismissDialog {
                                                activity.showMicSettingsDialogState.value = false
                                                try {
                                                    val intent = Intent(
                                                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                        android.net.Uri.parse("package:${activity.packageName}")
                                                    )
                                                    activity.startActivity(intent)
                                                } catch (_: Exception) {}
                                            }
                                        }
                                    ) {
                                        Text(stringResource(R.string.action_open_settings))
                                    }
                                },
                                dismissButton = {
                                    val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
                                    TextButton(
                                        onClick = { dismissDialog { activity.showMicSettingsDialogState.value = false } }
                                    ) {
                                        Text(stringResource(R.string.action_cancel))
                                    }
                                }
                            )
                        }

                        // Modern Image Source Selection Bottom Sheet
                        if (showImageSourceDialog) {
                            var tempFilesList by remember(showImageSourceDialog) {
                                val cameraDir = File(LinuxEnvironment(activity).getNotesDirectory(), ".temp/Camera")
                                val list = if (cameraDir.exists() && cameraDir.isDirectory) {
                                    cameraDir.listFiles { file ->
                                        file.isFile && file.extension.lowercase() in listOf("jpg", "jpeg", "png", "webp")
                                    }?.sortedByDescending { it.lastModified() }?.toList() ?: emptyList()
                                } else {
                                    emptyList()
                                }
                                mutableStateOf(list)
                            }

                            @Suppress("DEPRECATION")
                            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

                            ModalBottomSheet(
                                onDismissRequest = { showImageSourceDialog = false },
                                sheetState = sheetState,
                                containerColor = MaterialTheme.colorScheme.surface,
                                tonalElevation = 6.dp
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 8.dp)
                                        .navigationBarsPadding(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Insert Image",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(bottom = 8.dp)
                                    )

                                    // Option 1: Take Photo (Camera)
                                    ListItem(
                                        supportingContent = { Text("Capture directly using device camera") },
                                        leadingContent = {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Default.CameraAlt,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                                    )
                                                }
                                            }
                                        },
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable {
                                                showImageSourceDialog = false
                                                activity.launchCameraCapture()
                                            }
                                    ) {
                                        Text("Take Photo", fontWeight = FontWeight.Medium)
                                    }

                                    // Option 2: Choose from Photos / Gallery
                                    ListItem(
                                        supportingContent = { Text("Select pictures from your photo library") },
                                        leadingContent = {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Default.Image,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                                                    )
                                                }
                                            }
                                        },
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable {
                                                showImageSourceDialog = false
                                                activity.launchGalleryPicker()
                                            }
                                    ) {
                                        Text("Photo Gallery", fontWeight = FontWeight.Medium)
                                    }

                                    // Option 3: Browse Files
                                    ListItem(
                                        supportingContent = { Text("Pick image files from your storage or downloads") },
                                        leadingContent = {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Default.FolderOpen,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onTertiaryContainer
                                                    )
                                                }
                                            }
                                        },
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable {
                                                showImageSourceDialog = false
                                                activity.launchFilePicker()
                                            }
                                    ) {
                                        Text("Browse Files", fontWeight = FontWeight.Medium)
                                    }

                                    if (tempFilesList.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 4.dp, vertical = 2.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Temporary Saves",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = "${tempFilesList.size}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        Spacer(modifier = Modifier.height(2.dp))

                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            items(tempFilesList, key = { it.absolutePath }) { file ->
                                                TemporarySaveCard(
                                                    file = file,
                                                    onSelect = {
                                                        showImageSourceDialog = false
                                                        activity.processAndPasteCameraImage(file)
                                                    },
                                                    onDelete = {
                                                        try {
                                                            file.delete()
                                                        } catch (_: Exception) {}
                                                        val cameraDir = File(LinuxEnvironment(activity).getNotesDirectory(), ".temp/Camera")
                                                        tempFilesList = cameraDir.listFiles { f ->
                                                            f.isFile && f.extension.lowercase() in listOf("jpg", "jpeg", "png", "webp")
                                                        }?.sortedByDescending { it.lastModified() }?.toList() ?: emptyList()
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(16.dp))
                                }
                            }
                        }

                        if (showNewNoteDialogInCanvas) {
                            val repository = remember { DocumentRepository.getInstance(activity) }
                            SaveAsNoteDialog(
                                title = stringResource(R.string.dialog_new_note_title),
                                subtitle = stringResource(R.string.dialog_new_note_subtitle),
                                icon = Icons.Default.Add,
                                initialName = newNoteDefaultNameInCanvas,
                                initialFolder = targetFolderForNewNoteInCanvas,
                                availableFolders = allFoldersForNewNoteInCanvas,
                                rootFolder = repository.getRootNotesDirectory(),
                                confirmButtonLabel = stringResource(R.string.action_create_and_open),
                                onDismiss = { showNewNoteDialogInCanvas = false },
                                onSave = { name, chosenFolder ->
                                    showNewNoteDialogInCanvas = false
                                    activity.lifecycleScope.launch(Dispatchers.IO) {
                                        val result = repository.createBlankNote(name, chosenFolder)
                                        if (result.isSuccess) {
                                            val newFile = result.getOrThrow()
                                            repository.recordNoteOpened(newFile.absolutePath)
                                            withContext(Dispatchers.Main) {
                                                dev.ilamparithi.aournalpp.ui.common.AppToastController.show("Opening ${newFile.name}...")
                                            }
                                            activity.sessionManager.openNoteInNewWindow(newFile.absolutePath)
                                        } else {
                                            withContext(Dispatchers.Main) {
                                                dev.ilamparithi.aournalpp.ui.common.AppToastController.show("Failed to create note: ${result.exceptionOrNull()?.message}")
                                            }
                                        }
                                    }
                                },
                                onCreateFolder = { name, colorHex, iconEmoji, iconType ->
                                    repository.createFolder(
                                        parentDir = repository.getRootNotesDirectory(),
                                        name = name,
                                        colorHex = colorHex,
                                        iconEmoji = iconEmoji,
                                        iconType = iconType
                                    )
                                }
                            )
                        }
                    }
                }
            }
