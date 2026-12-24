package dev.ilamparithi.aournalpp.ui.settings.screens

import android.Manifest
import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HeadsetMic
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import dev.ilamparithi.aournalpp.ui.common.AppDropdownMenuItem
import dev.ilamparithi.aournalpp.ui.common.AppExposedDropdownMenu
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsIconBadge
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.ilamparithi.aournalpp.runtime.DocumentTreePathResolver
import dev.ilamparithi.aournalpp.ui.AppDialogDefaults
import dev.ilamparithi.aournalpp.ui.promptWidth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.data.AppPreferences
import dev.ilamparithi.aournalpp.data.X11Preferences
import dev.ilamparithi.aournalpp.runtime.AudioBridgePolicy
import dev.ilamparithi.aournalpp.runtime.AudioDeviceCapabilityHelper
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import dev.ilamparithi.aournalpp.ui.onboarding.checkMicPermissionGranted
import dev.ilamparithi.aournalpp.ui.onboarding.findActivity
import dev.ilamparithi.aournalpp.ui.onboarding.launchAppSettings
import dev.ilamparithi.aournalpp.ui.settings.components.ConnectedButtonGroup
import dev.ilamparithi.aournalpp.ui.settings.components.ConnectedButtonItem
import dev.ilamparithi.aournalpp.ui.settings.components.ExpressiveSlider
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsSwitchListItem
import dev.ilamparithi.aournalpp.ui.settings.components.ValueEditPill
import dev.ilamparithi.aournalpp.utils.a11yHeading
import dev.ilamparithi.aournalpp.utils.minTouchTarget
import kotlin.math.roundToInt

/**
 * Section 4: Stylus & Input Settings Screen.
 *
 * Implements Material 3 Expressive guidelines for:
 * 1. Touch Mode (ConnectedButtonGroup: Direct 1:1, Trackpad, Simulated)
 * 2. Finger-as-Stylus Behavior (Auto-disable on hover, state persistence)
 * 3. Hardware Stylus & Hover (Mouse mode, contact modifier, hover expand)
 * 4. External Pointer (Speed ExpressiveSlider with editable pill & reset, Rotation)
 * 5. OEM-Specific Pen Settings (Sub-pages for OEM pens: Lenovo Precision Pen / Pen Plus)
 */
@Composable
fun InputSettingsScreen(
    showTopBar: Boolean = true,
    onNavigateToLenovoPen: () -> Unit,
    onNavigateToToolbar: () -> Unit = {},
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val x11Prefs = remember { X11Preferences.getPrefs(context) }
    val generalPrefs = remember { AppPreferences.getGeneralPrefs(context) }
    val runtimePrefs = remember { dev.ilamparithi.aournalpp.runtime.AppPreferences(context) }
    val linuxEnv = remember { LinuxEnvironment(context) }
    val scope = rememberCoroutineScope()
    var audioFolderPath by remember { mutableStateOf(linuxEnv.getAudioDirectory().absolutePath) }
    var pendingAudioFolderPath by remember { mutableStateOf<String?>(null) }
    var pendingAudioStats by remember { mutableStateOf(dev.ilamparithi.aournalpp.runtime.FolderMigrationStats(0, 0L)) }
    var isMovingAudioFiles by remember { mutableStateOf(false) }
    var audioMoveProcessed by remember { mutableIntStateOf(0) }
    var audioMoveTotal by remember { mutableIntStateOf(0) }
    var audioMoveCurrentFile by remember { mutableStateOf("") }
    var showAudioStoragePermDialog by remember { mutableStateOf(false) }

    val audioFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val resolved = DocumentTreePathResolver.resolveTreeUri(context, uri)
            if (resolved == null) {
                Toast.makeText(
                    context,
                    context.getString(R.string.pref_audio_folder_invalid),
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                val targetFile = File(resolved)
                if (!dev.ilamparithi.aournalpp.ui.onboarding.hasStorageAccessForPath(context, targetFile, linuxEnv)) {
                    showAudioStoragePermDialog = true
                    return@rememberLauncherForActivityResult
                }
                val oldCanonical = try { File(audioFolderPath).canonicalPath } catch (_: Exception) { audioFolderPath }
                val newCanonical = try { targetFile.canonicalPath } catch (_: Exception) { resolved }
                if (newCanonical != oldCanonical) {
                    scope.launch {
                        val stats = withContext(Dispatchers.IO) {
                            dev.ilamparithi.aournalpp.runtime.FolderMigrator.inspect(
                                sourceDir = File(audioFolderPath),
                                scope = dev.ilamparithi.aournalpp.runtime.FolderMigrationScope.DirectFiles(
                                    AudioBridgePolicy.MOVABLE_AUDIO_EXTENSIONS
                                ),
                                targetDir = targetFile
                            )
                        }
                        pendingAudioStats = stats
                        pendingAudioFolderPath = resolved
                    }
                }
            }
        }
    }

    var hasMicPermission by remember { mutableStateOf(checkMicPermissionGranted(context)) }
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        hasMicPermission = checkMicPermissionGranted(context)
    }

    var audioInputDeviceMode by remember { mutableStateOf(runtimePrefs.getAudioInputDeviceMode()) }
    var audioInputChannels by remember { mutableIntStateOf(runtimePrefs.getAudioInputChannels()) }
    var resolvedInputDevice by remember {
        mutableStateOf(
            AudioDeviceCapabilityHelper.resolveInputDevice(
                context = context,
                preference = audioInputDeviceMode,
                requestedChannels = audioInputChannels
            )
        )
    }

    // Sync sample rate, gain, and default seek time from Xournal++ settings.xml on entry
    val initialXoppAudio = remember { linuxEnv.syncAudioSettingsFromXml() }
    var audioEnabled by remember {
        mutableStateOf(initialXoppAudio.audioEnabled ?: runtimePrefs.isAudioEnabled())
    }
    var audioSampleRateHz by remember {
        mutableIntStateOf(initialXoppAudio.sampleRateHz ?: runtimePrefs.getAudioSampleRateHz())
    }
    var audioGain by remember {
        mutableDoubleStateOf(initialXoppAudio.gain ?: runtimePrefs.getAudioGain())
    }
    var audioSeekTimeSeconds by remember {
        mutableIntStateOf(initialXoppAudio.seekTimeSeconds ?: runtimePrefs.getAudioSeekTimeSeconds())
    }
    var audioBitrateKbps by remember {
        mutableIntStateOf(AudioBridgePolicy.snapBitrateToStep(runtimePrefs.getAudioBitrateKbps()))
    }

    var sampleRateMenuExpanded by remember { mutableStateOf(false) }

    fun applyAudioFolderChange(newPath: String, mode: dev.ilamparithi.aournalpp.runtime.FolderMigrationMode) {
        scope.launch {
            isMovingAudioFiles = true
            audioMoveProcessed = 0
            audioMoveTotal = pendingAudioStats.fileCount
            audioMoveCurrentFile = ""
            val oldDir = File(audioFolderPath)
            val newDir = File(newPath)
            val moveResult = withContext(Dispatchers.IO) {
                if (!newDir.exists()) newDir.mkdirs()
                val res = dev.ilamparithi.aournalpp.runtime.FolderMigrator.migrate(
                    sourceDir = oldDir,
                    targetDir = newDir,
                    scope = dev.ilamparithi.aournalpp.runtime.FolderMigrationScope.DirectFiles(
                        AudioBridgePolicy.MOVABLE_AUDIO_EXTENSIONS
                    ),
                    mode = mode,
                    overwrite = false,
                    onProgress = { done, total, name ->
                        audioMoveProcessed = done
                        audioMoveTotal = total
                        audioMoveCurrentFile = name
                    }
                )
                linuxEnv.setSpecialDirectoryPath("audio", newDir.absolutePath)
                linuxEnv.applyAudioSettingsToXournalXml()
                dev.ilamparithi.aournalpp.data.DocumentRepository.invalidateAllCaches()
                res
            }
            audioFolderPath = newDir.absolutePath
            pendingAudioFolderPath = null
            isMovingAudioFiles = false
            AppPreferences.notifyChanged(
                context,
                LinuxEnvironment.PREF_KEY_AUDIO_DIR
            )
            if (mode != dev.ilamparithi.aournalpp.runtime.FolderMigrationMode.NONE &&
                (moveResult.processedCount > 0 || moveResult.skippedCount > 0 || moveResult.failedCount > 0)
            ) {
                val msg = when (mode) {
                    dev.ilamparithi.aournalpp.runtime.FolderMigrationMode.MOVE -> {
                        if (moveResult.skippedCount == 0 && moveResult.failedCount == 0) {
                            context.getString(R.string.folder_migration_summary_moved, moveResult.processedCount, newDir.name)
                        } else {
                            context.getString(
                                R.string.folder_migration_summary_partial_moved,
                                moveResult.processedCount,
                                moveResult.skippedCount,
                                moveResult.failedCount
                            )
                        }
                    }
                    dev.ilamparithi.aournalpp.runtime.FolderMigrationMode.COPY -> {
                        if (moveResult.skippedCount == 0 && moveResult.failedCount == 0) {
                            context.getString(R.string.folder_migration_summary_copied, moveResult.processedCount, newDir.name)
                        } else {
                            context.getString(
                                R.string.folder_migration_summary_partial_copied,
                                moveResult.processedCount,
                                moveResult.skippedCount,
                                moveResult.failedCount
                            )
                        }
                    }
                    dev.ilamparithi.aournalpp.runtime.FolderMigrationMode.NONE -> ""
                }
                if (msg.isNotEmpty()) {
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    if (showAudioStoragePermDialog) {
        AlertDialog(
            onDismissRequest = { showAudioStoragePermDialog = false },
            properties = AppDialogDefaults.Properties,
            modifier = Modifier.promptWidth(),
            icon = {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.folder_migration_perm_required_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(stringResource(R.string.folder_migration_perm_required_desc))
            },
            confirmButton = {
                Button(
                    onClick = {
                        showAudioStoragePermDialog = false
                        dev.ilamparithi.aournalpp.ui.onboarding.launchStoragePermissionSettings(context)
                    }
                ) {
                    Text(stringResource(R.string.action_open_settings))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAudioStoragePermDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    pendingAudioFolderPath?.let { targetPath ->
        dev.ilamparithi.aournalpp.ui.settings.components.FolderMigrationDialog(
            title = stringResource(R.string.folder_migration_audio_title),
            targetPath = targetPath,
            stats = pendingAudioStats,
            isMigrating = isMovingAudioFiles,
            progressProcessed = audioMoveProcessed,
            progressTotal = audioMoveTotal,
            progressCurrentFile = audioMoveCurrentFile,
            onSelectMode = { mode -> applyAudioFolderChange(targetPath, mode) },
            onDismiss = { pendingAudioFolderPath = null }
        )
    }

    fun refreshAudioDeviceState(pref: String = audioInputDeviceMode, channels: Int = audioInputChannels) {
        resolvedInputDevice = AudioDeviceCapabilityHelper.resolveInputDevice(
            context = context,
            preference = pref,
            requestedChannels = channels
        )
    }

    fun requestMicPermission() {
        val granted = checkMicPermissionGranted(context)
        val shouldShowRationale = context.findActivity()
            ?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) == true
        when (
            AudioBridgePolicy.decideMicPermissionAction(
                hasPermission = granted,
                wasRequestedBefore = runtimePrefs.wasMicPermissionRequested(),
                shouldShowRationale = shouldShowRationale
            )
        ) {
            AudioBridgePolicy.MicPermissionAction.ALLOW -> hasMicPermission = true
            AudioBridgePolicy.MicPermissionAction.REQUEST_RUNTIME -> {
                runtimePrefs.setMicPermissionRequested(true)
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
            AudioBridgePolicy.MicPermissionAction.OPEN_APP_SETTINGS -> launchAppSettings(context)
        }
    }

    // Live-update active mic info & stereo support when headphones plug/unplug
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(context, lifecycleOwner, audioInputDeviceMode, audioInputChannels) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                refreshAudioDeviceState()
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                refreshAudioDeviceState()
            }
        }
        try {
            audioManager?.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        } catch (_: Exception) {}

        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasMicPermission = checkMicPermissionGranted(context)
                val synced = linuxEnv.syncAudioSettingsFromXml()
                synced.audioEnabled?.let { audioEnabled = it }
                synced.sampleRateHz?.let { audioSampleRateHz = it }
                synced.gain?.let { audioGain = it }
                synced.seekTimeSeconds?.let { audioSeekTimeSeconds = it }
                refreshAudioDeviceState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            try {
                audioManager?.unregisterAudioDeviceCallback(callback)
            } catch (_: Exception) {}
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    fun saveBooleanPref(key: String, value: Boolean) {
        x11Prefs.edit { putBoolean(key, value) }
        X11Preferences.notifyChanged(context, key)
    }

    fun saveStringPref(key: String, value: String) {
        x11Prefs.edit { putString(key, value) }
        X11Preferences.notifyChanged(context, key)
    }

    fun saveIntPref(key: String, value: Int) {
        x11Prefs.edit { putInt(key, value) }
        X11Preferences.notifyChanged(context, key)
    }

    // 1. Touch Mode State
    var touchMode by remember {
        mutableStateOf(x11Prefs.getString(X11Preferences.KEY_TOUCH_MODE, "3") ?: "3")
    }

    // 2. Finger as Stylus State
    var showTouchStylus by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_TOUCH_STYLUS, true))
    }
    var disableTouchStylusOnStylusHover by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_DISABLE_TOUCH_STYLUS_ON_STYLUS_HOVER, true))
    }
    var rememberFingerAsStylusState by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_REMEMBER_FINGER_AS_STYLUS_STATE, false))
    }

    // 3. Hardware Stylus & Hover State
    var showStylusClickOverride by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_SHOW_STYLUS_CLICK_OVERRIDE, false))
    }
    var stylusHoverExpands by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_STYLUS_HOVER_EXPANDS, true))
    }
    var stylusIsMouse by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_STYLUS_IS_MOUSE, false))
    }
    var stylusButtonContactModifier by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_STYLUS_BUTTON_CONTACT_MODIFIER, false))
    }
    var showMouseHelper by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_SHOW_MOUSE_HELPER, false))
    }
    var scaleTouchpad by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_SCALE_TOUCHPAD, true))
    }
    var tapToMove by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TAP_TO_MOVE, false))
    }
    var ignoreGamepad by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_IGNORE_GAMEPAD_EVENTS, false))
    }

    // 4. External Pointer State
    val initialSpeed = x11Prefs.getInt(X11Preferences.KEY_CAPTURED_POINTER_SPEED, 100)
    var capturedSpeed by remember {
        mutableFloatStateOf(initialSpeed.toFloat())
    }
    var transformCaptured by remember {
        mutableStateOf(x11Prefs.getString(X11Preferences.KEY_TRANSFORM_CAPTURED_POINTER, "no") ?: "no")
    }

    Scaffold(
        topBar = {
            if (showTopBar) {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.pref_cat_input_stylus),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.a11yHeading()
                        )
                    },
                    navigationIcon = {
                        if (onBack != null) {
                            IconButton(onClick = onBack, modifier = Modifier.minTouchTarget()) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.action_back)
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // =================================================================
            // 1. Touch Mode Group
            // =================================================================
            Text(
                text = stringResource(R.string.pref_input_touch_mode_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingsIconBadge(
                            imageVector = Icons.Default.TouchApp,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.pref_input_touch_mode_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.pref_input_touch_mode_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    val touchOptions = listOf(
                        ConnectedButtonItem("3", stringResource(R.string.pref_input_touch_mode_direct)),
                        ConnectedButtonItem("1", stringResource(R.string.pref_input_touch_mode_trackpad)),
                        ConnectedButtonItem("2", stringResource(R.string.pref_input_touch_mode_simulated))
                    )
                    ConnectedButtonGroup(
                        items = touchOptions,
                        selectedItem = touchMode,
                        onItemSelected = { value ->
                            touchMode = value
                            saveStringPref(X11Preferences.KEY_TOUCH_MODE, value)
                        },
                        showCheckmark = true
                    )
                }
            }

            // =================================================================
            // 2. Finger-as-Stylus Behavior Group
            // =================================================================
            Text(
                text = stringResource(R.string.pref_input_finger_stylus_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp)),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    SettingsSwitchListItem(
                        headline = stringResource(R.string.pref_input_show_finger_stylus),
                        supporting = stringResource(R.string.pref_input_show_finger_stylus_desc),
                        checked = showTouchStylus,
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                        leadingContent = {
                            SettingsIconBadge(
                                imageVector = Icons.Default.Draw,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        },
                        onCheckedChange = {
                            showTouchStylus = it
                            saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_TOUCH_STYLUS, it)
                        }
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    SettingsSwitchListItem(
                        headline = stringResource(R.string.pref_input_disable_touch_hover),
                        supporting = stringResource(R.string.pref_input_disable_touch_hover_desc),
                        checked = disableTouchStylusOnStylusHover,
                        shape = RectangleShape,
                        onCheckedChange = {
                            disableTouchStylusOnStylusHover = it
                            saveBooleanPref(X11Preferences.KEY_DISABLE_TOUCH_STYLUS_ON_STYLUS_HOVER, it)
                        }
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    SettingsSwitchListItem(
                        headline = stringResource(R.string.pref_input_remember_finger_state),
                        supporting = stringResource(R.string.pref_input_remember_finger_state_desc),
                        checked = rememberFingerAsStylusState,
                        shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp),
                        onCheckedChange = {
                            rememberFingerAsStylusState = it
                            saveBooleanPref(X11Preferences.KEY_REMEMBER_FINGER_AS_STYLUS_STATE, it)
                        }
                    )
                }
            }

            // =================================================================
            // 3. Hardware Stylus & Hover Group
            // =================================================================
            Text(
                text = stringResource(R.string.pref_input_hardware_stylus_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp)),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    SettingsSwitchListItem(
                        headline = stringResource(R.string.pref_input_show_stylus_click),
                        supporting = stringResource(R.string.pref_input_show_stylus_click_desc),
                        checked = showStylusClickOverride,
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                        leadingContent = {
                            SettingsIconBadge(
                                imageVector = Icons.Default.Edit,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        },
                        onCheckedChange = {
                            showStylusClickOverride = it
                            saveBooleanPref(X11Preferences.KEY_SHOW_STYLUS_CLICK_OVERRIDE, it)
                        }
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    SettingsSwitchListItem(
                        headline = stringResource(R.string.pref_input_hover_expand),
                        supporting = stringResource(R.string.pref_input_hover_expand_desc),
                        checked = stylusHoverExpands,
                        shape = RectangleShape,
                        onCheckedChange = {
                            stylusHoverExpands = it
                            saveBooleanPref(X11Preferences.KEY_TOOLBAR_STYLUS_HOVER_EXPANDS, it)
                        }
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    SettingsSwitchListItem(
                        headline = stringResource(R.string.pref_input_stylus_is_mouse),
                        supporting = stringResource(R.string.pref_input_stylus_is_mouse_desc),
                        checked = stylusIsMouse,
                        shape = RectangleShape,
                        leadingContent = {
                            SettingsIconBadge(
                                imageVector = Icons.Default.Mouse,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                iconTint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        onCheckedChange = {
                            stylusIsMouse = it
                            saveBooleanPref(X11Preferences.KEY_STYLUS_IS_MOUSE, it)
                        }
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    SettingsSwitchListItem(
                        headline = stringResource(R.string.pref_input_contact_modifier),
                        supporting = stringResource(R.string.pref_input_contact_modifier_desc),
                        checked = stylusButtonContactModifier,
                        shape = RectangleShape,
                        onCheckedChange = {
                            stylusButtonContactModifier = it
                            saveBooleanPref(X11Preferences.KEY_STYLUS_BUTTON_CONTACT_MODIFIER, it)
                        }
                    )

                    if (touchMode == "1") {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                        )

                        SettingsSwitchListItem(
                            headline = stringResource(R.string.pref_input_mouse_helper),
                            supporting = stringResource(R.string.pref_input_mouse_helper_desc),
                            checked = showMouseHelper,
                            shape = RectangleShape,
                            onCheckedChange = {
                                showMouseHelper = it
                                saveBooleanPref(X11Preferences.KEY_SHOW_MOUSE_HELPER, it)
                            }
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                        )

                        SettingsSwitchListItem(
                            headline = stringResource(R.string.pref_input_scale_trackpad),
                            supporting = stringResource(R.string.pref_input_scale_trackpad_desc),
                            checked = scaleTouchpad,
                            shape = RectangleShape,
                            onCheckedChange = {
                                scaleTouchpad = it
                                saveBooleanPref(X11Preferences.KEY_SCALE_TOUCHPAD, it)
                            }
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                        )

                        SettingsSwitchListItem(
                            headline = stringResource(R.string.pref_input_tap_to_move),
                            supporting = stringResource(R.string.pref_input_tap_to_move_desc),
                            checked = tapToMove,
                            shape = RectangleShape,
                            onCheckedChange = {
                                tapToMove = it
                                saveBooleanPref(X11Preferences.KEY_TAP_TO_MOVE, it)
                            }
                        )
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    SettingsSwitchListItem(
                        headline = stringResource(R.string.pref_input_ignore_gamepad),
                        supporting = stringResource(R.string.pref_input_ignore_gamepad_desc),
                        checked = ignoreGamepad,
                        shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp),
                        onCheckedChange = {
                            ignoreGamepad = it
                            saveBooleanPref(X11Preferences.KEY_IGNORE_GAMEPAD_EVENTS, it)
                        }
                    )
                }
            }

            // =================================================================
            // 4. External Pointer Group (Speed WavySlider & Rotation)
            // =================================================================
            Text(
                text = stringResource(R.string.pref_input_external_pointer_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.NearMe,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .size(24.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.pref_input_pointer_speed_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.pref_input_pointer_speed_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val isDefault = capturedSpeed.roundToInt() == 100
                            val haptic = LocalHapticFeedback.current
                            val resetPrompt = stringResource(R.string.toast_long_press_to_reset)

                            AnimatedVisibility(
                                visible = !isDefault,
                                enter = fadeIn() + expandHorizontally(),
                                exit = fadeOut() + shrinkHorizontally()
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .pointerInput(Unit) {
                                            detectTapGestures(
                                                onTap = {
                                                    Toast.makeText(
                                                        context,
                                                        resetPrompt,
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                },
                                                onLongPress = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    capturedSpeed = 100f
                                                    saveIntPref(X11Preferences.KEY_CAPTURED_POINTER_SPEED, 100)
                                                }
                                            )
                                        }
                                        .semantics {
                                            role = Role.Button
                                        },
                                    tonalElevation = 1.dp
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.RestartAlt,
                                            contentDescription = stringResource(R.string.pref_input_pointer_speed_reset_desc),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }

                            ValueEditPill(
                                value = capturedSpeed.roundToInt(),
                                onValueChange = { newSpeed ->
                                    capturedSpeed = newSpeed.toFloat()
                                    saveIntPref(X11Preferences.KEY_CAPTURED_POINTER_SPEED, newSpeed)
                                },
                                valueRange = 1..300,
                                unitSuffix = stringResource(R.string.unit_percent),
                                limitToastMessage = stringResource(R.string.toast_pointer_speed_limit)
                            )
                        }
                    }

                    // Material 3 Expressive Standard Slider for Pointer Speed
                    ExpressiveSlider(
                        value = capturedSpeed,
                        onValueChange = {
                            capturedSpeed = it
                        },
                        onValueChangeFinished = {
                            saveIntPref(X11Preferences.KEY_CAPTURED_POINTER_SPEED, capturedSpeed.roundToInt())
                        },
                        valueRange = 1f..300f,
                        modifier = Modifier.fillMaxWidth()
                    )

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    val transformOptions = listOf(
                        "no" to stringResource(R.string.pref_input_rotation_none),
                        "c" to stringResource(R.string.pref_input_rotation_cw90),
                        "cc" to stringResource(R.string.pref_input_rotation_ccw90),
                        "ud" to stringResource(R.string.pref_input_rotation_ud180),
                        "at" to stringResource(R.string.pref_input_rotation_touchpad)
                    )
                    var transformExpanded by remember { mutableStateOf(false) }
                    val currentTransformLabel = transformOptions.firstOrNull { it.first == transformCaptured }?.second
                        ?: stringResource(R.string.pref_input_rotation_none)

                    Text(
                        text = stringResource(R.string.pref_input_pointer_rotation_title),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    ExposedDropdownMenuBox(
                        expanded = transformExpanded,
                        onExpandedChange = { transformExpanded = !transformExpanded },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = currentTransformLabel,
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = transformExpanded) },
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp)
                        )
                        AppExposedDropdownMenu(
                            expanded = transformExpanded,
                            onDismissRequest = { transformExpanded = false }
                        ) {
                            transformOptions.forEach { (value, label) ->
                                AppDropdownMenuItem(
                                    text = { Text(label) },
                                    selected = value == transformCaptured,
                                    onClick = {
                                        transformCaptured = value
                                        transformExpanded = false
                                        saveStringPref(X11Preferences.KEY_TRANSFORM_CAPTURED_POINTER, value)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // =================================================================
            // 5. OEM-Specific Pen Settings Group (Sub-pages for OEM Pens)
            // =================================================================
            Text(
                text = stringResource(R.string.pref_input_oem_pens_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp)),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Lenovo Precision Pen / Pen Plus Sub-page
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onNavigateToLenovoPen)
                            .semantics { role = Role.Button },
                        shape = RoundedCornerShape(24.dp),
                        color = Color.Transparent
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SettingsIconBadge(
                                imageVector = Icons.Default.Gesture,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.primary
                            )

                            Spacer(modifier = Modifier.width(14.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.pref_input_lenovo_pen_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.pref_input_lenovo_pen_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // =================================================================
            // 6. Audio Recording Settings Group (ADR 0023)
            // =================================================================
            Text(
                text = stringResource(R.string.pref_audio_section_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.a11yHeading()
            )

            // 6a. Microphone Permission Banner (only shown when audio is enabled and permission is missing)
            if (audioEnabled && !hasMicPermission) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp)),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SettingsIconBadge(
                            imageVector = Icons.Default.MicOff,
                            containerColor = MaterialTheme.colorScheme.tertiary,
                            iconTint = MaterialTheme.colorScheme.onTertiary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.audio_permission_missing_banner_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                text = stringResource(R.string.audio_permission_missing_banner_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        Button(
                            onClick = { requestMicPermission() },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.action_grant_mic_permission),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp)),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Enable Audio master toggle (synced bidirectionally with Xournal++ disableAudio)
                    SettingsSwitchListItem(
                        headline = stringResource(R.string.pref_audio_enabled_title),
                        supporting = stringResource(R.string.pref_audio_enabled_desc),
                        checked = audioEnabled,
                        onCheckedChange = { enabled ->
                            val wasDisabled = !audioEnabled
                            audioEnabled = enabled
                            linuxEnv.applyAudioSettingsToXournalXml(audioEnabled = enabled)
                            AppPreferences.notifyChanged(
                                context,
                                dev.ilamparithi.aournalpp.runtime.AppPreferences.PREF_KEY_AUDIO_ENABLED
                            )
                            if (wasDisabled && enabled && !hasMicPermission) {
                                requestMicPermission()
                            }
                        },
                        leadingContent = {
                            SettingsIconBadge(
                                imageVector = if (audioEnabled) Icons.Default.Mic else Icons.Default.MicOff,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.primary
                            )
                        }
                    )

                    // Note when audio is disabled while mic permission remains granted
                    AnimatedVisibility(
                        visible = !audioEnabled && hasMicPermission,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.pref_audio_disabled_mic_still_granted),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Show/hide the entire audio recording configuration section based on Enable Audio
                    AnimatedVisibility(
                        visible = audioEnabled,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                            // Input Device Preference (Headset Preferred vs Built-in Device Mic Only)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingsIconBadge(
                            imageVector = Icons.Default.HeadsetMic,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            iconTint = MaterialTheme.colorScheme.primary
                        )

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.pref_audio_device_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.pref_audio_device_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    val deviceModeOptions = listOf(
                        ConnectedButtonItem(
                            AudioBridgePolicy.INPUT_DEVICE_HEADSET_PREFERRED,
                            stringResource(R.string.pref_audio_device_headset)
                        ),
                        ConnectedButtonItem(
                            AudioBridgePolicy.INPUT_DEVICE_BUILTIN_ONLY,
                            stringResource(R.string.pref_audio_device_builtin)
                        )
                    )
                    ConnectedButtonGroup(
                        items = deviceModeOptions,
                        selectedItem = audioInputDeviceMode,
                        onItemSelected = { mode ->
                            val normalized = AudioBridgePolicy.normalizeInputDevicePreference(mode)
                            audioInputDeviceMode = normalized
                            runtimePrefs.setAudioInputDeviceMode(normalized)
                            refreshAudioDeviceState(pref = normalized, channels = audioInputChannels)
                            AppPreferences.notifyChanged(
                                context,
                                dev.ilamparithi.aournalpp.runtime.AppPreferences.PREF_KEY_AUDIO_INPUT_DEVICE_MODE
                            )
                        },
                        showCheckmark = true
                    )

                    Text(
                        text = stringResource(R.string.pref_audio_active_device, resolvedInputDevice.deviceName),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    // Recording Channels (Mono / Stereo with mono-only enforcement)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingsIconBadge(
                            imageVector = Icons.Default.Mic,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            iconTint = MaterialTheme.colorScheme.primary
                        )

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.pref_audio_channels_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.pref_audio_channels_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    val supportsStereo = resolvedInputDevice.supportsStereo
                    val effectiveSelectedChannels = AudioBridgePolicy.resolveEffectiveInputChannels(
                        requestedChannels = audioInputChannels,
                        supportsStereo = supportsStereo
                    )
                    val channelOptions = listOf(
                        ConnectedButtonItem(1, stringResource(R.string.pref_audio_channels_mono), enabled = true),
                        ConnectedButtonItem(2, stringResource(R.string.pref_audio_channels_stereo), enabled = supportsStereo)
                    )
                    ConnectedButtonGroup(
                        items = channelOptions,
                        selectedItem = effectiveSelectedChannels,
                        onItemSelected = { channels ->
                            if (channels == 2 && !supportsStereo) {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.pref_audio_stereo_unsupported, resolvedInputDevice.deviceName),
                                    Toast.LENGTH_SHORT
                                ).show()
                                return@ConnectedButtonGroup
                            }
                            val clamped = AudioBridgePolicy.clampInputChannels(channels)
                            audioInputChannels = clamped
                            runtimePrefs.setAudioInputChannels(clamped)
                            refreshAudioDeviceState(pref = audioInputDeviceMode, channels = clamped)
                            AppPreferences.notifyChanged(
                                context,
                                dev.ilamparithi.aournalpp.runtime.AppPreferences.PREF_KEY_AUDIO_INPUT_CHANNELS
                            )
                        },
                        showCheckmark = true
                    )

                    if (!supportsStereo) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.pref_audio_stereo_unsupported, resolvedInputDevice.deviceName),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    val resetPrompt = stringResource(R.string.toast_long_press_to_reset)

                    @Composable
                    fun HoldToResetChip(
                        visible: Boolean,
                        contentDescription: String,
                        onReset: () -> Unit
                    ) {
                        AnimatedVisibility(
                            visible = visible,
                            enter = fadeIn() + expandHorizontally(),
                            exit = fadeOut() + shrinkHorizontally()
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .size(28.dp)
                                    .pointerInput(Unit) {
                                        detectTapGestures(
                                            onTap = {
                                                Toast.makeText(
                                                    context,
                                                    resetPrompt,
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            },
                                            onLongPress = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onReset()
                                            }
                                        )
                                    }
                                    .semantics {
                                        role = Role.Button
                                    },
                                tonalElevation = 1.dp
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.RestartAlt,
                                        contentDescription = contentDescription,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Sample Rate (Synced with Xournal++ settings.xml)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingsIconBadge(
                            imageVector = Icons.Default.GraphicEq,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            iconTint = MaterialTheme.colorScheme.primary
                        )

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.pref_audio_sample_rate_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.pref_audio_sample_rate_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        HoldToResetChip(
                            visible = audioSampleRateHz != AudioBridgePolicy.DEFAULT_SAMPLE_RATE_HZ,
                            contentDescription = stringResource(R.string.pref_audio_reset_default),
                            onReset = {
                                val def = AudioBridgePolicy.DEFAULT_SAMPLE_RATE_HZ
                                audioSampleRateHz = def
                                linuxEnv.applyAudioSettingsToXournalXml(sampleRateHz = def)
                                AppPreferences.notifyChanged(
                                    context,
                                    dev.ilamparithi.aournalpp.runtime.AppPreferences.PREF_KEY_AUDIO_SAMPLE_RATE
                                )
                            }
                        )
                    }

                    @OptIn(ExperimentalMaterial3Api::class)
                    ExposedDropdownMenuBox(
                        expanded = sampleRateMenuExpanded,
                        onExpandedChange = { sampleRateMenuExpanded = it }
                    ) {
                        val rateOptions = remember(audioSampleRateHz) {
                            (AudioBridgePolicy.SUPPORTED_SAMPLE_RATES_HZ + audioSampleRateHz)
                                .distinct()
                                .sorted()
                        }
                        OutlinedTextField(
                            value = "$audioSampleRateHz Hz",
                            onValueChange = {},
                            readOnly = true,
                            singleLine = true,
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = sampleRateMenuExpanded)
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                        )
                        AppExposedDropdownMenu(
                            expanded = sampleRateMenuExpanded,
                            onDismissRequest = { sampleRateMenuExpanded = false }
                        ) {
                            rateOptions.forEach { rate ->
                                val label = if (rate == AudioBridgePolicy.DEFAULT_SAMPLE_RATE_HZ) {
                                    "$rate Hz (Recommended)"
                                } else {
                                    "$rate Hz"
                                }
                                AppDropdownMenuItem(
                                    text = { Text(label) },
                                    selected = rate == audioSampleRateHz,
                                    onClick = {
                                        sampleRateMenuExpanded = false
                                        val valid = AudioBridgePolicy.validateSampleRate(rate)
                                        if (valid != null) {
                                            audioSampleRateHz = valid
                                            linuxEnv.applyAudioSettingsToXournalXml(sampleRateHz = valid)
                                            AppPreferences.notifyChanged(
                                                context,
                                                dev.ilamparithi.aournalpp.runtime.AppPreferences.PREF_KEY_AUDIO_SAMPLE_RATE
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }

                    Text(
                        text = stringResource(R.string.pref_audio_sample_rate_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    // Bitrate (Stepped Material 3 Expressive slider: 64..256 kbps in steps of 16)
                    val bitrateLimitMsg = stringResource(R.string.pref_audio_bitrate_limit)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SettingsIconBadge(
                                imageVector = Icons.Default.Speed,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.primary
                            )

                            Spacer(modifier = Modifier.width(14.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.pref_audio_bitrate_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.pref_audio_bitrate_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            HoldToResetChip(
                                visible = audioBitrateKbps != AudioBridgePolicy.DEFAULT_AUDIO_BITRATE_KBPS,
                                contentDescription = stringResource(R.string.pref_audio_reset_default),
                                onReset = {
                                    val def = AudioBridgePolicy.DEFAULT_AUDIO_BITRATE_KBPS
                                    audioBitrateKbps = def
                                    runtimePrefs.setAudioBitrateKbps(def)
                                    dev.ilamparithi.aournalpp.runtime.AudioBridgeServer.writeAudioQuality(context, def)
                                    AppPreferences.notifyChanged(
                                        context,
                                        dev.ilamparithi.aournalpp.runtime.AppPreferences.PREF_KEY_AUDIO_BITRATE_KBPS
                                    )
                                }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ExpressiveSlider(
                                value = audioBitrateKbps.toFloat(),
                                onValueChange = { raw ->
                                    audioBitrateKbps = AudioBridgePolicy.snapBitrateToStep(raw.roundToInt())
                                },
                                onValueChangeFinished = {
                                    val snapped = AudioBridgePolicy.snapBitrateToStep(audioBitrateKbps)
                                    audioBitrateKbps = snapped
                                    runtimePrefs.setAudioBitrateKbps(snapped)
                                    dev.ilamparithi.aournalpp.runtime.AudioBridgeServer.writeAudioQuality(context, snapped)
                                    AppPreferences.notifyChanged(
                                        context,
                                        dev.ilamparithi.aournalpp.runtime.AppPreferences.PREF_KEY_AUDIO_BITRATE_KBPS
                                    )
                                },
                                valueRange = AudioBridgePolicy.MIN_AUDIO_BITRATE_KBPS.toFloat()..AudioBridgePolicy.MAX_AUDIO_BITRATE_KBPS.toFloat(),
                                steps = AudioBridgePolicy.BITRATE_SLIDER_STEPS,
                                modifier = Modifier.weight(1f)
                            )
                            ValueEditPill(
                                value = audioBitrateKbps,
                                onValueChange = { submitted ->
                                    val snapped = AudioBridgePolicy.snapBitrateToStep(submitted)
                                    audioBitrateKbps = snapped
                                    runtimePrefs.setAudioBitrateKbps(snapped)
                                    dev.ilamparithi.aournalpp.runtime.AudioBridgeServer.writeAudioQuality(context, snapped)
                                    AppPreferences.notifyChanged(
                                        context,
                                        dev.ilamparithi.aournalpp.runtime.AppPreferences.PREF_KEY_AUDIO_BITRATE_KBPS
                                    )
                                },
                                valueRange = AudioBridgePolicy.MIN_AUDIO_BITRATE_KBPS..AudioBridgePolicy.MAX_AUDIO_BITRATE_KBPS,
                                unitSuffix = " kbps",
                                limitToastMessage = bitrateLimitMsg
                            )
                        }

                        Text(
                            text = stringResource(R.string.pref_audio_bitrate_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    // Recording Gain (0.00..10.00x, synced with Xournal++ settings.xml)
                    val gainErrorMsg = stringResource(R.string.pref_audio_gain_error)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SettingsIconBadge(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.pref_audio_gain_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.pref_audio_gain_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            HoldToResetChip(
                                visible = kotlin.math.abs(audioGain - AudioBridgePolicy.DEFAULT_AUDIO_GAIN) > 0.001,
                                contentDescription = stringResource(R.string.pref_audio_reset_default),
                                onReset = {
                                    audioGain = AudioBridgePolicy.DEFAULT_AUDIO_GAIN
                                    linuxEnv.applyAudioSettingsToXournalXml(gain = AudioBridgePolicy.DEFAULT_AUDIO_GAIN)
                                    AppPreferences.notifyChanged(
                                        context,
                                        dev.ilamparithi.aournalpp.runtime.AppPreferences.PREF_KEY_AUDIO_GAIN
                                    )
                                }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ExpressiveSlider(
                                value = audioGain.toFloat(),
                                onValueChange = { raw ->
                                    audioGain = AudioBridgePolicy.clampGain(raw.toDouble())
                                },
                                onValueChangeFinished = {
                                    val valid = AudioBridgePolicy.validateGain(audioGain)
                                    if (valid != null) {
                                        audioGain = valid
                                        linuxEnv.applyAudioSettingsToXournalXml(gain = valid)
                                        AppPreferences.notifyChanged(
                                            context,
                                            dev.ilamparithi.aournalpp.runtime.AppPreferences.PREF_KEY_AUDIO_GAIN
                                        )
                                    }
                                },
                                valueRange = AudioBridgePolicy.MIN_AUDIO_GAIN.toFloat()..AudioBridgePolicy.MAX_AUDIO_GAIN.toFloat(),
                                modifier = Modifier.weight(1f)
                            )
                            ValueEditPill(
                                value = audioGain.toFloat(),
                                onValueChange = { submitted ->
                                    val clamped = AudioBridgePolicy.clampGain(submitted.toDouble())
                                    audioGain = clamped
                                    linuxEnv.applyAudioSettingsToXournalXml(gain = clamped)
                                    AppPreferences.notifyChanged(
                                        context,
                                        dev.ilamparithi.aournalpp.runtime.AppPreferences.PREF_KEY_AUDIO_GAIN
                                    )
                                },
                                valueRange = AudioBridgePolicy.MIN_AUDIO_GAIN.toFloat()..AudioBridgePolicy.MAX_AUDIO_GAIN.toFloat(),
                                unitSuffix = "×",
                                limitToastMessage = gainErrorMsg,
                                decimalPlaces = 2
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    // Default Seek Time (1..90 s, synced with Xournal++ settings.xml)
                    val seekErrorMsg = stringResource(R.string.pref_audio_seek_time_error)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SettingsIconBadge(
                                imageVector = Icons.Default.FastForward,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.pref_audio_seek_time_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.pref_audio_seek_time_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            HoldToResetChip(
                                visible = audioSeekTimeSeconds != AudioBridgePolicy.DEFAULT_SEEK_TIME_SECONDS,
                                contentDescription = stringResource(R.string.pref_audio_reset_default),
                                onReset = {
                                    audioSeekTimeSeconds = AudioBridgePolicy.DEFAULT_SEEK_TIME_SECONDS
                                    linuxEnv.applyAudioSettingsToXournalXml(
                                        seekTimeSeconds = AudioBridgePolicy.DEFAULT_SEEK_TIME_SECONDS
                                    )
                                    AppPreferences.notifyChanged(
                                        context,
                                        dev.ilamparithi.aournalpp.runtime.AppPreferences.PREF_KEY_AUDIO_SEEK_TIME
                                    )
                                }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ExpressiveSlider(
                                value = audioSeekTimeSeconds.toFloat(),
                                onValueChange = { raw ->
                                    audioSeekTimeSeconds = AudioBridgePolicy.clampSeekTimeSeconds(raw.roundToInt())
                                },
                                onValueChangeFinished = {
                                    val valid = AudioBridgePolicy.validateSeekTimeSeconds(audioSeekTimeSeconds)
                                    if (valid != null) {
                                        audioSeekTimeSeconds = valid
                                        linuxEnv.applyAudioSettingsToXournalXml(seekTimeSeconds = valid)
                                        AppPreferences.notifyChanged(
                                            context,
                                            dev.ilamparithi.aournalpp.runtime.AppPreferences.PREF_KEY_AUDIO_SEEK_TIME
                                        )
                                    }
                                },
                                valueRange = AudioBridgePolicy.MIN_SEEK_TIME_SECONDS.toFloat()..AudioBridgePolicy.MAX_SEEK_TIME_SECONDS.toFloat(),
                                modifier = Modifier.weight(1f)
                            )
                            ValueEditPill(
                                value = audioSeekTimeSeconds,
                                onValueChange = { submitted ->
                                    val clamped = AudioBridgePolicy.clampSeekTimeSeconds(submitted)
                                    audioSeekTimeSeconds = clamped
                                    linuxEnv.applyAudioSettingsToXournalXml(seekTimeSeconds = clamped)
                                    AppPreferences.notifyChanged(
                                        context,
                                        dev.ilamparithi.aournalpp.runtime.AppPreferences.PREF_KEY_AUDIO_SEEK_TIME
                                    )
                                },
                                valueRange = AudioBridgePolicy.MIN_SEEK_TIME_SECONDS..AudioBridgePolicy.MAX_SEEK_TIME_SECONDS,
                                unitSuffix = "s",
                                limitToastMessage = seekErrorMsg
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    // Selectable Audio Storage Folder (offers to move existing audio files on change)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SettingsIconBadge(
                                imageVector = Icons.Default.Folder,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.pref_audio_folder_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = audioFolderPath,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = { audioFolderPickerLauncher.launch(null) },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(stringResource(R.string.pref_audio_folder_change_action))
                            }
                        }
                        Text(
                            text = stringResource(R.string.pref_audio_sync_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
