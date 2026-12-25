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
import android.widget.Toast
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
                val folderMetaVersion by activity.folderMetaVersionState
                val trackedWindowPaths = remember { mutableStateMapOf<String, String>() }
                var activeWindowFolderColorHex by remember { mutableStateOf<String?>(null) }
                val isModalOrDialogOpen by activity.sessionManager.isModalOrDialogOpenFlow.collectAsState()
                val openWindows by activity.sessionManager.openWindows.collectAsState(initial = emptyList())
                val windowPreviewCache = viewModel.windowPreviewCache
                var transitionOutgoingBitmap by viewModel.transitionOutgoingBitmap
                var transitionIncomingBitmap by viewModel.transitionIncomingBitmap
                var transitionTargetWindow by viewModel.transitionTargetWindow
                var isTransitionForward by viewModel.isTransitionForward
                var isSwitchTransitionActive by viewModel.isSwitchTransitionActive
                var transitionSequence by viewModel.transitionSequence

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

                DisposableEffect(Unit) {
                    onDispose {
                        for (bmp in windowPreviewCache.values) {
                            if (!bmp.isRecycled) {
                                bmp.recycle()
                            }
                        }
                        windowPreviewCache.clear()
                        transitionOutgoingBitmap = null
                        transitionIncomingBitmap = null
                    }
                }


                val activeWindow by remember {
                    derivedStateOf { openWindows.find { it.isActive } }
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
                val snapLayoutManager = remember { SnapLayoutManager(activity) }
                var activeSnapMode by viewModel.activeSnapMode
                var isSnapMirrored by viewModel.isSnapMirrored
                var showSnapAssistHost by viewModel.showSnapAssistHost
                var activeConfiguringSlot by viewModel.activeConfiguringSlot
                var snapSlotAssignments by viewModel.snapSlotAssignments
                var snapDividers by viewModel.snapDividers
                var snapGeometries by viewModel.snapGeometries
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
                var showWindowSwitcherGallery by viewModel.showWindowSwitcherGallery
                var stylusHoverExpands by remember {
                    mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_STYLUS_HOVER_EXPANDS, true))
                }

                DisposableEffect(x11Prefs) {
                    val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
                        when (key) {
                            X11Preferences.KEY_TOOLBAR_ENABLED -> {
                                val enabled = prefs.getBoolean(key, true)
                                toolbarEnabled = enabled
                                if (activeSnapMode == SnapLayoutMode.SINGLE && activity.isSupervisorInitialized()) {
                                    activity.lifecycleScope.launch(Dispatchers.IO) {
                                        activity.supervisor.updateOpenboxSnapMode(snapLayoutActive = false, toolbarEnabled = enabled)
                                    }
                                    val wins = openWindows.ifEmpty { activity.supervisor.queryOpenWindows() }
                                    wins.forEach { win ->
                                        activity.supervisor.setWindowDecorations(win.id, decorated = !enabled)
                                    }
                                }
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
                            if (activeSnapMode == SnapLayoutMode.SINGLE && activity.isSupervisorInitialized()) {
                                activity.lifecycleScope.launch(Dispatchers.IO) {
                                    activity.supervisor.updateOpenboxSnapMode(snapLayoutActive = false, toolbarEnabled = newToolbarEnabled)
                                }
                                val wins = openWindows.ifEmpty { activity.supervisor.queryOpenWindows() }
                                wins.forEach { win ->
                                    activity.supervisor.setWindowDecorations(win.id, decorated = !newToolbarEnabled)
                                }
                            }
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
                            }
                        }, Handler(Looper.getMainLooper()))
                    } catch (e: Exception) {
                        Log.w("CanvasActivity", "PixelCopy capture failed", e)
                    }
                }

                fun syncWorkspaceState(previewTimestamp: Long = System.currentTimeMillis()) {
                    val session = ActiveSessionTracker.getActiveSession(activity.env.tmpDir) ?: return
                    val wins = openWindows.ifEmpty { activity.sessionManager.queryOpenWindows() }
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
                            isActive = win.isActive,
                            isDirty = isDirty,
                            hasConflict = false,
                            isAudioRecording = isAudioRecording && win.isActive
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

                    val state = ActiveWorkspaceState(
                        sessionInfo = session,
                        windows = finalEntries,
                        snapMode = activeSnapMode.id,
                        slotAssignments = snapLayoutManager.slotAssignments.toMap(),
                        dividerRatios = snapLayoutManager.dividerRatios.toMap(),
                        previewTimestamp = previewTimestamp
                    )

                    ActiveWorkspaceTracker.setWorkspaceState(activity.env.tmpDir, state)
                }

                fun updateSlotPreviewsFromScreen(bmp: Bitmap) {
                    val tmpDir = activity.env.tmpDir
                    if (activeSnapMode == SnapLayoutMode.SINGLE || activeSnapMode == SnapLayoutMode.UNLOCKED || snapGeometries.isEmpty()) {
                        val activeWin = openWindows.find { it.isActive }
                        if (activeWin != null) {
                            windowPreviewCache[activeWin.id] = bmp
                            activity.lifecycleScope.launch(Dispatchers.IO) {
                                WindowPreviewManager.savePreview(tmpDir, activeWin.id, bmp)
                                WindowPreviewManager.saveStageComposite(tmpDir, bmp)
                                syncWorkspaceState()
                            }
                        }
                    } else {
                        activity.lifecycleScope.launch(Dispatchers.IO) {
                            WindowPreviewManager.saveStageComposite(tmpDir, bmp)
                        }
                        for ((slotIndex, x, y, width, height) in snapGeometries) {
                            val winId = snapLayoutManager.slotAssignments[slotIndex]
                            if (winId != null) {
                                val cropX = x.coerceIn(0, bmp.width - 1)
                                val cropY = y.coerceIn(0, bmp.height - 1)
                                val cropW = width.coerceAtMost(bmp.width - cropX)
                                val cropH = height.coerceAtMost(bmp.height - cropY)
                                if (cropW > 20 && cropH > 20) {
                                    try {
                                        val cropped = Bitmap.createBitmap(bmp, cropX, cropY, cropW, cropH)
                                        windowPreviewCache[winId] = cropped
                                        activity.lifecycleScope.launch(Dispatchers.IO) {
                                            WindowPreviewManager.savePreview(tmpDir, winId, cropped)
                                        }
                                    } catch (e: Exception) {
                                        Log.w("CanvasActivity", "Failed to crop slot thumbnail", e)
                                    }
                                }
                            }
                        }
                        activity.lifecycleScope.launch(Dispatchers.IO) {
                            syncWorkspaceState()
                        }
                    }
                }

                fun applySnapLayout(
                    mode: SnapLayoutMode,
                    mirrored: Boolean = snapLayoutManager.isMirrored,
                    configureSlotsIfMultiWindow: Boolean = false
                ) {
                    val currentSupervisor = if (activity.isSupervisorInitialized()) activity.supervisor else return
                    val lorie = activity.activeLorieView
                    val vpW = lorie?.width?.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
                    val vpH = lorie?.height?.takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels

                    activeSnapMode = mode
                    isSnapMirrored = mirrored
                    snapLayoutManager.setMode(mode, mirrored)
                    x11Prefs.edit {putString(X11Preferences.KEY_ACTIVE_SNAP_LAYOUT, mode.id)}

                    val isSnapActive = (mode != SnapLayoutMode.SINGLE)
                    activity.lifecycleScope.launch(Dispatchers.IO) {
                        currentSupervisor.updateOpenboxSnapMode(
                            snapLayoutActive = isSnapActive,
                            toolbarEnabled = toolbarEnabled,
                            viewportWidth = vpW,
                            viewportHeight = vpH
                        )
                    }

                    when (mode) {
                        SnapLayoutMode.UNLOCKED -> {
                            showSnapAssistHost = false
                            snapSlotAssignments = emptyMap()
                            snapLayoutManager.clearAssignments()
                            snapDividers = emptyList()
                            snapGeometries = emptyList()
                            openWindows.forEach {
                                currentSupervisor.setWindowMaximized(it.id, false)
                                currentSupervisor.setWindowDecorations(it.id, decorated = true)
                            }
                        }
                        SnapLayoutMode.SINGLE -> {
                            showSnapAssistHost = false
                            snapSlotAssignments = emptyMap()
                            snapLayoutManager.clearAssignments()
                            snapDividers = emptyList()
                            snapGeometries = emptyList()
                            val wins = openWindows.ifEmpty { currentSupervisor.queryOpenWindows() }
                            wins.forEach { win ->
                                currentSupervisor.setWindowDecorations(win.id, decorated = !toolbarEnabled)
                                currentSupervisor.setWindowMaximized(win.id, true)
                            }
                            val activeWin = wins.find { it.isActive } ?: wins.firstOrNull()
                            if (activeWin != null) {
                                currentSupervisor.activateWindow(activeWin.id)
                            }
                        }
                        SnapLayoutMode.SPLIT_TWO, SnapLayoutMode.SPLIT_THREE, SnapLayoutMode.GRID_FOUR -> {
                            openWindows.forEach { currentSupervisor.setWindowDecorations(it.id, decorated = false) }
                            if (vpW > 0 && vpH > 0) {
                                val geometries = snapLayoutManager.calculateGeometries(vpW, vpH)
                                val dividers = snapLayoutManager.calculateDividerGeometries(vpW, vpH)
                                snapGeometries = geometries
                                snapDividers = dividers
                            }

                            if (configureSlotsIfMultiWindow && openWindows.size >= mode.minWindows) {
                                snapLayoutManager.clearAssignments()
                                snapSlotAssignments = emptyMap()
                                showSnapAssistHost = true
                                activeConfiguringSlot = null
                            } else {
                                if (vpW > 0 && vpH > 0) {
                                    val assignments = snapLayoutManager.buildSnapAssignments(vpW, vpH, openWindows)
                                    snapSlotAssignments = snapLayoutManager.slotAssignments.toMap()
                                    if (assignments.isNotEmpty()) {
                                        currentSupervisor.snapWindowsBatch(assignments)
                                        val activeId = openWindows.find { it.isActive }?.id
                                        val targetToActivate = if (activeId != null && assignments.any { it.windowId == activeId }) {
                                            activeId
                                        } else {
                                            assignments.firstOrNull()?.windowId
                                        }
                                        if (targetToActivate != null) {
                                            currentSupervisor.activateWindow(targetToActivate)
                                        }
                                    }
                                }
                                showSnapAssistHost = false
                            }
                        }
                    }
                }

                fun performWindowSwitch(targetWindow: dev.ilamparithi.aournalpp.runtime.ProcessSupervisor.X11WindowInfo, isForward: Boolean) {
                    val activeWin = openWindows.find { it.isActive }
                    val view = activity.activeLorieView
                    val currentW = view?.width ?: 0
                    val currentH = view?.height ?: 0

                    if (activeSnapMode != SnapLayoutMode.SINGLE && activeSnapMode != SnapLayoutMode.UNLOCKED) {
                        val isSlotWindow = snapLayoutManager.slotAssignments.values.contains(targetWindow.id)
                        val lorie = activity.activeLorieView
                        val vpW = lorie?.width?.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
                        val vpH = lorie?.height?.takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels
                        if (!isSlotWindow && vpW > 0 && vpH > 0 && activity.isSupervisorInitialized()) {
                            activity.supervisor.setWindowDecorations(targetWindow.id, false)
                            activity.supervisor.snapWindowsBatch(listOf(
                                dev.ilamparithi.aournalpp.runtime.ProcessSupervisor.WindowSnapAssignment(
                                    windowId = targetWindow.id,
                                    x = 0,
                                    y = 0,
                                    width = vpW,
                                    height = vpH
                                )
                            ))
                            activity.supervisor.setWindowMaximized(targetWindow.id, true)
                        } else if (isSlotWindow && vpW > 0 && vpH > 0 && activity.isSupervisorInitialized()) {
                            val assignments = snapLayoutManager.buildSnapAssignments(vpW, vpH, openWindows)
                            if (assignments.isNotEmpty()) {
                                activity.supervisor.snapWindowsBatch(assignments)
                            }
                        }
                        activity.lifecycleScope.launch(Dispatchers.IO) {
                            activity.sessionManager.switchToWindow(targetWindow.id)
                        }
                        return
                    }

                    if (isSwitchTransitionActive) {
                        // Rapid switching / spamming: advance immediately to the next target
                        transitionOutgoingBitmap = transitionIncomingBitmap
                            ?: transitionTargetWindow?.let { windowPreviewCache[it.id] }
                            ?: activeWin?.let { windowPreviewCache[it.id] }
                        transitionIncomingBitmap = windowPreviewCache[targetWindow.id]
                        transitionTargetWindow = targetWindow
                        isTransitionForward = isForward
                        transitionSequence++
                        activity.lifecycleScope.launch(Dispatchers.IO) {
                            activity.sessionManager.switchToWindow(targetWindow.id)
                        }
                        return
                    }

                    val cachedCurrent = activeWin?.let { windowPreviewCache[it.id] }

                    fun startSwitchWithBitmap(currentBmp: Bitmap?) {
                        if (activeWin != null && currentBmp != null) {
                            windowPreviewCache[activeWin.id] = currentBmp
                            activity.lifecycleScope.launch(Dispatchers.IO) {
                                WindowPreviewManager.savePreview(activity.env.tmpDir, activeWin.id, currentBmp)
                            }
                        }
                        transitionOutgoingBitmap = currentBmp ?: activeWin?.let { windowPreviewCache[it.id] }
                        transitionIncomingBitmap = windowPreviewCache[targetWindow.id]
                        transitionTargetWindow = targetWindow
                        isTransitionForward = isForward
                        transitionSequence++
                        isSwitchTransitionActive = true
                    }

                    if (WindowPreviewUtils.isFreezeFrameDimensionMatching(cachedCurrent, currentW, currentH)) {
                        startSwitchWithBitmap(cachedCurrent)
                        captureCurrentWindowPreview { freshBmp ->
                            if (activeWin != null) {
                                windowPreviewCache[activeWin.id] = freshBmp
                                activity.lifecycleScope.launch(Dispatchers.IO) {
                                    WindowPreviewManager.savePreview(activity.env.tmpDir, activeWin.id, freshBmp)
                                }
                            }
                        }
                    } else {
                        // Dimension mismatch (e.g. window was resized) or cache miss:
                        // capture fresh freeze frame at current size so the transition never stretches
                        captureCurrentWindowPreview { currentBmp ->
                            startSwitchWithBitmap(currentBmp)
                        }
                    }
                }

                fun performQuickSwitch() {
                    val wins = openWindows.ifEmpty { activity.sessionManager.queryOpenWindows() }
                    val transitionId = if (isSwitchTransitionActive) transitionTargetWindow?.id else null
                    val target = FloatingToolbarUtils.calculateNextWindow(wins, transitionId) ?: return
                    performWindowSwitch(target, isForward = true)
                }

                fun performOpenNewWindowInstant() {
                    val isDialogActive = activity.sessionManager.isModalOrDialogOpenFlow.value
                    if (!FloatingToolbarUtils.canTriggerNewWindow(isSpawningNewWindow, isDialogActive)) {
                        if (isDialogActive) {
                            Toast.makeText(activity, "Close open dialogs before opening a new window", Toast.LENGTH_SHORT).show()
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
                                    Toast.makeText(activity, "Opening ${newFile.name}...", Toast.LENGTH_SHORT).show()
                                }
                                activity.sessionManager.openNoteInNewWindow(newFile.absolutePath)
                            } else {
                                withContext(Dispatchers.Main) {
                                    Toast.makeText(activity, "Failed to create note: ${result.exceptionOrNull()?.message}", Toast.LENGTH_SHORT).show()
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
                        Toast.makeText(activity, "Close open dialogs before opening a new window", Toast.LENGTH_SHORT).show()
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
                        showSnapAssistHost = false
                    } else if (showWindowSwitcherGallery) {
                        showWindowSwitcherGallery = false
                    } else {
                        activity.handleSmartBackPress()
                    }
                }

                // Track previous window IDs and MRU order for immediate background replacement
                var previousWindowIds by remember { mutableStateOf(openWindows.map { it.id }.toSet()) }
                val windowMruList = remember { mutableStateListOf<String>() }

                LaunchedEffect(activeWindow?.id) {
                    val id = activeWindow?.id ?: return@LaunchedEffect
                    windowMruList.remove(id)
                    windowMruList.add(0, id)

                    if (activeSnapMode != SnapLayoutMode.SINGLE && activeSnapMode != SnapLayoutMode.UNLOCKED && activity.isSupervisorInitialized()) {
                        val isSlotWindow = snapLayoutManager.slotAssignments.values.contains(id)
                        val lorie = activity.activeLorieView
                        val vpW = lorie?.width?.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
                        val vpH = lorie?.height?.takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels
                        if (!isSlotWindow && vpW > 0 && vpH > 0) {
                            activity.supervisor.setWindowDecorations(id, false)
                            activity.supervisor.snapWindowsBatch(listOf(
                                dev.ilamparithi.aournalpp.runtime.ProcessSupervisor.WindowSnapAssignment(
                                    windowId = id,
                                    x = 0,
                                    y = 0,
                                    width = vpW,
                                    height = vpH
                                )
                            ))
                            activity.supervisor.setWindowMaximized(id, true)
                        } else if (isSlotWindow && vpW > 0 && vpH > 0) {
                            val assignments = snapLayoutManager.buildSnapAssignments(vpW, vpH, openWindows)
                            if (assignments.isNotEmpty()) {
                                activity.supervisor.snapWindowsBatch(assignments)
                            }
                        }
                    }
                }

                // Dynamic window replacement & step-down degradation when a window is closed in snap layouts
                LaunchedEffect(openWindows) {
                    val currentIds = openWindows.map { it.id }.toSet()
                    val closedIds = previousWindowIds.minus(currentIds)
                    val newIds = currentIds.minus(previousWindowIds)
                    val wasNonEmpty = previousWindowIds.isNotEmpty()
                    previousWindowIds = currentIds
                    windowMruList.removeAll { it !in currentIds }
                    for ((id) in openWindows) {
                        if (id !in windowMruList) {
                            windowMruList.add(id)
                        }
                    }

                    // Ensure newly opened windows are borderless (or decorated if toolbar is disabled) and opened in fullscreen if in single mode or background/unassigned in split mode
                    if (newIds.isNotEmpty() && activity.isSupervisorInitialized()) {
                        val lorie = activity.activeLorieView
                        val vpW = lorie?.width?.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
                        val vpH = lorie?.height?.takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels
                        for (newId in newIds) {
                            val decorated = !toolbarEnabled && (activeSnapMode == SnapLayoutMode.SINGLE)
                            activity.supervisor.setWindowDecorations(newId, decorated)
                            if (activeSnapMode == SnapLayoutMode.SINGLE ||
                                (activeSnapMode != SnapLayoutMode.UNLOCKED && newId !in snapLayoutManager.slotAssignments.values)
                            ) {
                                if (vpW > 0 && vpH > 0) {
                                    activity.supervisor.snapWindowsBatch(listOf(
                                        dev.ilamparithi.aournalpp.runtime.ProcessSupervisor.WindowSnapAssignment(
                                            windowId = newId,
                                            x = 0,
                                            y = 0,
                                            width = vpW,
                                            height = vpH
                                        )
                                    ))
                                }
                                activity.supervisor.setWindowMaximized(newId, true)
                            }
                        }
                        val latestNewId = newIds.lastOrNull()
                        if (latestNewId != null) {
                            activity.supervisor.activateWindow(latestNewId)
                        }
                    }

                    // Evict and recycle previews for closed windows
                    for (closedId in closedIds) {
                        val bmp = windowPreviewCache.remove(closedId)
                        if (bmp != null && !bmp.isRecycled) {
                            bmp.recycle()
                        }
                    }

                    // Cap preview cache to 8 entries
                    while (windowPreviewCache.size > 8) {
                        val oldest = windowMruList.lastOrNull { it in windowPreviewCache.keys }
                            ?: windowPreviewCache.keys.firstOrNull()
                        if (oldest != null) {
                            val bmp = windowPreviewCache.remove(oldest)
                            if (bmp != null && !bmp.isRecycled) {
                                bmp.recycle()
                            }
                        } else {
                            break
                        }
                    }

                    val needsDegradation = openWindows.isNotEmpty() &&
                        activeSnapMode != SnapLayoutMode.SINGLE &&
                        activeSnapMode != SnapLayoutMode.UNLOCKED &&
                        openWindows.size < activeSnapMode.minWindows

                    if ((closedIds.isNotEmpty() || needsDegradation) && activeSnapMode != SnapLayoutMode.UNLOCKED) {
                        val resolution = snapLayoutManager.handleWindowClosed(
                            currentOpenWindows = openWindows,
                            mruOrder = windowMruList.toList()
                        )

                        if (resolution.modeChanged) {
                            // Window count dropped below n: drop to n-1 snap layout
                            applySnapLayout(
                                mode = resolution.newMode,
                                mirrored = snapLayoutManager.isMirrored,
                                configureSlotsIfMultiWindow = false
                            )
                        } else if (resolution.replacedSlotIndex != null) {
                            // Window count >= n: replace closed window with immediate background window
                            snapSlotAssignments = snapLayoutManager.slotAssignments.toMap()
                            val lorie = activity.activeLorieView
                            val vpW = lorie?.width?.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
                            val vpH = lorie?.height?.takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels
                            if (vpW > 0 && vpH > 0 && activity.isSupervisorInitialized()) {
                                val assignments = snapLayoutManager.buildSnapAssignments(vpW, vpH, openWindows)
                                if (assignments.isNotEmpty()) {
                                    activity.supervisor.snapWindowsBatch(assignments)
                                    val activeId = openWindows.find { it.isActive }?.id
                                    val targetToActivate = if (activeId != null && assignments.any { it.windowId == activeId }) {
                                        activeId
                                    } else {
                                        assignments.firstOrNull()?.windowId
                                    }
                                    if (targetToActivate != null) {
                                        activity.supervisor.activateWindow(targetToActivate)
                                    }
                                }
                            }
                        } else {
                            snapSlotAssignments = snapLayoutManager.slotAssignments.toMap()
                        }
                    }
                    activity.lifecycleScope.launch(Dispatchers.IO) {
                        syncWorkspaceState()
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

                        // Automatically re-adapt active snap layout on orientation/viewport dimension changes
                        LaunchedEffect(canvasWidthPx, canvasHeightPx, activeSnapMode, isSnapMirrored, showSnapAssistHost) {
                            if (activeSnapMode != SnapLayoutMode.SINGLE && activeSnapMode != SnapLayoutMode.UNLOCKED) {
                                val vpW = canvasWidthPx.toInt()
                                val vpH = canvasHeightPx.toInt()
                                if (vpW > 0 && vpH > 0) {
                                    snapGeometries = snapLayoutManager.calculateGeometries(vpW, vpH)
                                    snapDividers = snapLayoutManager.calculateDividerGeometries(vpW, vpH)
                                    // Never pre-assign windows or snap batch while user is configuring slots in SnapAssistHost!
                                    if (!showSnapAssistHost && snapLayoutManager.slotAssignments.isNotEmpty()) {
                                        val assignments = snapLayoutManager.buildSnapAssignments(vpW, vpH, openWindows)
                                        snapSlotAssignments = snapLayoutManager.slotAssignments.toMap()
                                        if (assignments.isNotEmpty() && activity.isSupervisorInitialized()) {
                                            activity.supervisor.snapWindowsBatch(assignments)
                                            val activeId = openWindows.find { it.isActive }?.id
                                            val targetToActivate = if (activeId != null && assignments.any { it.windowId == activeId }) {
                                                activeId
                                            } else {
                                                assignments.firstOrNull()?.windowId
                                            }
                                            if (targetToActivate != null) {
                                                activity.supervisor.activateWindow(targetToActivate)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        var lastToastedCandidate by remember { mutableStateOf<String?>(null) }
                        var lastToastedOrientation by remember { mutableIntStateOf(-1) }

                        val currentOrientation = if (canvasWidthPx > canvasHeightPx) {
                            Configuration.ORIENTATION_LANDSCAPE
                        } else {
                            Configuration.ORIENTATION_PORTRAIT
                        }

                        // 1. Re-generate rc.xml and reconfigure Openbox only when viewport/mode/toolbar changes
                        LaunchedEffect(canvasWidthPx, canvasHeightPx, activeSnapMode, toolbarEnabled) {
                            val vpW = canvasWidthPx.toInt()
                            val vpH = canvasHeightPx.toInt()
                            if (vpW > 0 && vpH > 0 && activity.isSupervisorInitialized()) {
                                val currentSupervisor = activity.supervisor
                                val isSnapActive = (activeSnapMode != SnapLayoutMode.SINGLE)
                                withContext(Dispatchers.IO) {
                                    currentSupervisor.updateOpenboxSnapMode(
                                        snapLayoutActive = isSnapActive,
                                        toolbarEnabled = toolbarEnabled,
                                        viewportWidth = vpW,
                                        viewportHeight = vpH
                                    )
                                }
                            }
                        }

                        // 2. Dynamically flip open dialogs (e.g. Preferences) between windowed and fullscreen
                        LaunchedEffect(canvasWidthPx, canvasHeightPx, uiScaleFloat, activeSnapMode, openWindows, activePromptTitle, activeWindowId) {
                            val vpW = canvasWidthPx.toInt()
                            val vpH = canvasHeightPx.toInt()
                            if (vpW > 0 && vpH > 0 && activity.isSupervisorInitialized() && activeSnapMode == SnapLayoutMode.SINGLE) {
                                val currentSupervisor = activity.supervisor
                                withContext(Dispatchers.IO) {
                                    // In single-window mode, all main document windows MUST ALWAYS be borderless fullscreen
                                    openWindows.forEach { doc ->
                                        currentSupervisor.setWindowMaximized(doc.id, true)
                                        currentSupervisor.setWindowDecorations(doc.id, false)
                                    }

                                    val customizeTitles = DesktopConfigGenerator.resolveCustomizeToolbarTitles()

                                    fun adaptDialog(title: String, wid: String) {
                                        val req = WindowOrientationAdvisor.getWindowMinimumRequisition(title) ?: return
                                        val (reqW, reqH) = req
                                        val fits = WindowOrientationAdvisor.canFitFullscreen(vpW, vpH, reqW, reqH, uiScaleFloat)
                                        val isCustomizeToolbar = customizeTitles.any { title.contains(it, ignoreCase = true) }
                                        // Customize Toolbar must ALWAYS remain windowed.
                                        if (!isCustomizeToolbar) {
                                            if (!fits) {
                                                currentSupervisor.setWindowMaximized(wid, false)
                                                currentSupervisor.setWindowDecorations(wid, true)
                                            } else {
                                                currentSupervisor.setWindowMaximized(wid, true)
                                                currentSupervisor.setWindowDecorations(wid, false)
                                            }
                                        }
                                    }

                                    // Check activePromptTitle ONLY if activeWindowId is NOT one of the main document windows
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
                                    Toast.makeText(
                                        activity,
                                        activity.getString(R.string.dialog_best_viewed_in_landscape),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }

                        // Periodic live window snapshot synchronization to guarantee fresh portal previews on disk
                        LaunchedEffect(Unit) {
                            while (isActive) {
                                delay(5000.milliseconds)
                                if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                                    continue
                                }
                                val view = activity.activeLorieView
                                if (view != null && view.width > 0 && view.height > 0 && !isSwitchTransitionActive && !showSnapAssistHost) {
                                    captureCurrentWindowPreview { freshBmp ->
                                        val activeId = activeWindow?.id ?: openWindows.firstOrNull()?.id
                                        if (activeId != null) {
                                            windowPreviewCache[activeId] = freshBmp
                                        }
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
                                    frameLayout.setOnTouchListener { _, event ->
                                        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                                            frameLayout.requestUnbufferedDispatch(event)
                                            val currentMode = snapLayoutManager.activeMode.takeIf { it != SnapLayoutMode.SINGLE }
                                                ?: viewModel.activeSnapMode.value
                                            val currentWindows = activity.sessionManager.openWindows.value
                                            val isTransition = viewModel.isSwitchTransitionActive.value
                                            val isSnapAssist = viewModel.showSnapAssistHost.value
                                            val isSwitcher = viewModel.showWindowSwitcherGallery.value
                                            val isDialog = activity.sessionManager.isModalOrDialogOpenFlow.value
                                            val isPrompt = activity.sessionManager.activePromptTitle.value != null
                                            if (currentMode != SnapLayoutMode.SINGLE &&
                                                currentMode != SnapLayoutMode.UNLOCKED &&
                                                currentWindows.size > 1 &&
                                                !isTransition &&
                                                !isSnapAssist &&
                                                !isSwitcher &&
                                                !isDialog &&
                                                !isPrompt &&
                                                activity.isSupervisorInitialized()
                                            ) {
                                                val vpW = lorieView.width.takeIf { it > 0 } ?: frameLayout.width
                                                val vpH = lorieView.height.takeIf { it > 0 } ?: frameLayout.height
                                                if (vpW > 0 && vpH > 0) {
                                                    val assignments = snapLayoutManager.buildSnapAssignments(vpW, vpH, currentWindows)
                                                    val hit = assignments.find { a ->
                                                        event.x >= a.x.toFloat() && event.x < (a.x + a.width).toFloat() &&
                                                        event.y >= a.y.toFloat() && event.y < (a.y + a.height).toFloat()
                                                    }
                                                    val currentActiveId = currentWindows.find { it.isActive }?.id
                                                    if (hit != null && hit.windowId != currentActiveId) {
                                                        activity.lifecycleScope.launch(Dispatchers.IO) {
                                                            activity.sessionManager.switchToWindow(hit.windowId)
                                                        }
                                                    }
                                                }
                                            }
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

                        // Experimental Spring Slide Window Switch Transition Overlay (directly over viewport)
                        if (isSwitchTransitionActive && transitionTargetWindow != null) {
                            val targetWin = transitionTargetWindow!!
                            val targetTitle = targetWin.title.ifBlank { "Note" }
                            val targetIcon = remember(targetTitle) { WindowTitleHelper.resolveWindowIcon(targetTitle) }
                            val isTargetActive = remember(targetWin.id, openWindows) {
                                openWindows.any { it.id == targetWin.id && it.isActive }
                            }

                            Box(
                                modifier = viewportModifier
                                    .zIndex(10f)
                            ) {
                                androidx.compose.runtime.key(transitionSequence) {
                                    WindowSwitchTransitionOverlay(
                                        outgoingBitmap = transitionOutgoingBitmap,
                                        incomingBitmap = transitionIncomingBitmap,
                                        targetTitle = targetTitle,
                                        targetIcon = targetIcon,
                                        wallpaperBitmap = wallpaperBitmap,
                                        isForward = isTransitionForward,
                                        onStarted = {
                                            activity.lifecycleScope.launch(Dispatchers.IO) {
                                                activity.sessionManager.switchToWindow(targetWin.id)
                                            }
                                        },
                                        onTransitionFinished = {
                                            isSwitchTransitionActive = false
                                            transitionTargetWindow = null
                                            transitionOutgoingBitmap = null
                                            transitionIncomingBitmap = null
                                            activity.lifecycleScope.launch {
                                                delay(150.milliseconds)
                                                captureCurrentWindowPreview { bmp ->
                                                    windowPreviewCache[targetWin.id] = bmp
                                                    activity.lifecycleScope.launch(Dispatchers.IO) {
                                                        WindowPreviewManager.savePreview(activity.env.tmpDir, targetWin.id, bmp)
                                                        WindowPreviewManager.saveStageComposite(activity.env.tmpDir, bmp)
                                                        syncWorkspaceState()
                                                    }
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        // Snap Divider Overlay (Real-time draggable resize handlebars along snap borders)
                        val isOverlayOrDialogBlocking = FloatingToolbarUtils.isSnapOverlayBlocked(
                            isModalOrDialogOpen = isModalOrDialogOpen,
                            activePromptTitle = activePromptTitle,
                            showEmergencyForceCloseDialog = showEmergencyForceCloseDialog,
                            showImageSourceDialog = showImageSourceDialog,
                            showNewNoteDialogInCanvas = showNewNoteDialogInCanvas,
                            showWindowSwitcherGallery = showWindowSwitcherGallery,
                            showSnapAssistHost = showSnapAssistHost,
                            isSwitchTransitionActive = isSwitchTransitionActive
                        )

                        if (activeSnapMode != SnapLayoutMode.SINGLE && activeSnapMode != SnapLayoutMode.UNLOCKED && !isOverlayOrDialogBlocking) {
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
                                        snapLayoutManager.updateDividerRatio(id, ratio)
                                        val w = activity.activeLorieView?.width?.takeIf { it > 0 } ?: canvasWidthPx.toInt()
                                        val h = activity.activeLorieView?.height?.takeIf { it > 0 } ?: canvasHeightPx.toInt()
                                        snapDividers = snapLayoutManager.calculateDividerGeometries(w, h)
                                        snapGeometries = snapLayoutManager.calculateGeometries(w, h)
                                        val assignments = snapLayoutManager.buildSnapAssignments(w, h, openWindows)
                                        if (assignments.isNotEmpty() && activity.isSupervisorInitialized()) {
                                            activity.supervisor.snapWindowsBatch(assignments)
                                        }
                                    },
                                    onResetRatio = { id ->
                                        snapLayoutManager.resetDividerRatios()
                                        val w = activity.activeLorieView?.width?.takeIf { it > 0 } ?: canvasWidthPx.toInt()
                                        val h = activity.activeLorieView?.height?.takeIf { it > 0 } ?: canvasHeightPx.toInt()
                                        snapDividers = snapLayoutManager.calculateDividerGeometries(w, h)
                                        snapGeometries = snapLayoutManager.calculateGeometries(w, h)
                                        val assignments = snapLayoutManager.buildSnapAssignments(w, h, openWindows)
                                        if (assignments.isNotEmpty() && activity.isSupervisorInitialized()) {
                                            activity.supervisor.snapWindowsBatch(assignments)
                                        }
                                    },
                                    onDragEnd = {
                                        activity.lifecycleScope.launch {
                                            delay(150.milliseconds)
                                            captureCurrentWindowPreview { freshBmp ->
                                                updateSlotPreviewsFromScreen(freshBmp)
                                            }
                                        }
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
                                    val totalSlots = snapGeometries.size
                                    val allSlotsAssigned = snapLayoutManager.assignSlotAndAutoFillNthIfExact(
                                        slotIndex = slotIdx,
                                        windowId = selectedWin.id,
                                        totalSlots = totalSlots,
                                        allOpenWindows = openWindows
                                    )
                                    snapSlotAssignments = snapLayoutManager.slotAssignments.toMap()

                                    val vpW = activity.activeLorieView?.width?.takeIf { it > 0 } ?: canvasWidthPx.toInt()
                                    val vpH = activity.activeLorieView?.height?.takeIf { it > 0 } ?: canvasHeightPx.toInt()

                                    if (allSlotsAssigned) {
                                        val assignments = snapLayoutManager.buildSnapAssignments(vpW, vpH, openWindows)
                                        if (assignments.isNotEmpty() && activity.isSupervisorInitialized()) {
                                            activity.supervisor.snapWindowsBatch(assignments)
                                            val activeId = openWindows.find { it.isActive }?.id
                                            val targetToActivate = if (activeId != null && assignments.any { it.windowId == activeId }) {
                                                activeId
                                            } else {
                                                assignments.firstOrNull()?.windowId
                                            }
                                            if (targetToActivate != null) {
                                                activity.supervisor.activateWindow(targetToActivate)
                                            }
                                        }
                                        showSnapAssistHost = false
                                        activeConfiguringSlot = null
                                        activity.lifecycleScope.launch {
                                            delay(250.milliseconds)
                                            captureCurrentWindowPreview { freshBmp ->
                                                updateSlotPreviewsFromScreen(freshBmp)
                                            }
                                        }
                                    }
                                },
                                onSlotClicked = { slotIdx ->
                                    activeConfiguringSlot = slotIdx
                                },
                                onDismiss = {
                                    showSnapAssistHost = false
                                    activeConfiguringSlot = null
                                    snapLayoutManager.clearAssignments()
                                    snapSlotAssignments = emptyMap()
                                    applySnapLayout(SnapLayoutMode.SINGLE, configureSlotsIfMultiWindow = false)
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
                                showWindowSwitcher = showWindowSwitcher && (openWindows.size > 1),
                                showSnapLayouts = showSnapLayouts && (openWindows.size > 1),
                                showNewWindow = FloatingToolbarUtils.isNewWindowButtonVisible(showNewWindow),
                                onOpenNewWindow = { performOpenNewWindowInstant() },
                                onOpenNewWindowDialog = { performOpenNewWindowDialog() },
                                activeSnapMode = activeSnapMode,
                                isSnapMirrored = isSnapMirrored,
                                onSelectSnapMode = { mode, mirrored ->
                                    applySnapLayout(mode, mirrored, configureSlotsIfMultiWindow = true)
                                },
                                onToggleSnapMirror = {
                                    snapLayoutManager.toggleMirrored()
                                    applySnapLayout(activeSnapMode, snapLayoutManager.isMirrored, configureSlotsIfMultiWindow = false)
                                },
                                openWindowCount = openWindows.size.coerceAtLeast(1),
                                onQuickSwitchWindow = { performQuickSwitch() },
                                onOpenWindowGallery = {
                                    val currentActiveId = openWindows.find { it.isActive }?.id
                                    captureCurrentWindowPreview { bmp ->
                                        if (currentActiveId != null) {
                                            windowPreviewCache[currentActiveId] = bmp
                                        }
                                        showWindowSwitcherGallery = true
                                    }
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
                                        Toast.makeText(
                                            activity,
                                            activity.getString(R.string.toast_no_cloud_configured),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        val backupPrefs = dev.ilamparithi.aournalpp.backup.worker.BackupPreferences(activity)
                                        val netCheck = dev.ilamparithi.aournalpp.utils.NetworkUtils.checkSyncNetworkPreconditions(
                                            activity,
                                            wifiOnly = backupPrefs.isWifiOnlyEnabled
                                        )
                                        if (!netCheck.canSync) {
                                            Toast.makeText(activity, netCheck.errorMessage ?: "Network not available", Toast.LENGTH_SHORT).show()
                                        } else {
                                            activity.triggerCloudSync()
                                        }
                                    }
                                },
                                onOpenImageSelector = {
                                    activity.lifecycleScope.launch {
                                        if (activity.sessionManager.isModalOrDialogOpen()) {
                                            Toast.makeText(activity, "Close open dialogs before inserting image", Toast.LENGTH_SHORT).show()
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
                                    showWindowSwitcherGallery = false
                                    val currentWin = openWindows.find { it.isActive }
                                    if (!FloatingToolbarUtils.shouldPlaySlideAnimation(selectedWin.id, currentWin?.id) || selectedWin.isActive) {
                                        // Already focused window, do not play slide animation
                                        return@WindowSwitcherGallery
                                    }
                                    val currentIdx = openWindows.indexOfFirst { it.isActive }
                                    val targetIdx = openWindows.indexOfFirst { it.id == selectedWin.id }
                                    performWindowSwitch(selectedWin, isForward = targetIdx >= currentIdx)
                                },
                                onCloseWindow = { winToClose ->
                                    activity.lifecycleScope.launch(Dispatchers.IO) {
                                        activity.sessionManager.closeSpecificWindow(winToClose.id)
                                    }
                                },
                                onDismiss = {
                                    showWindowSwitcherGallery = false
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
                                                Toast.makeText(activity, "Opening ${newFile.name}...", Toast.LENGTH_SHORT).show()
                                            }
                                            activity.sessionManager.openNoteInNewWindow(newFile.absolutePath)
                                        } else {
                                            withContext(Dispatchers.Main) {
                                                Toast.makeText(activity, "Failed to create note: ${result.exceptionOrNull()?.message}", Toast.LENGTH_SHORT).show()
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
