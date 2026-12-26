package dev.ilamparithi.aournalpp.ui.settings.screens

import android.Manifest
import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.data.AppPreferences
import dev.ilamparithi.aournalpp.data.DocumentRepository
import dev.ilamparithi.aournalpp.runtime.AudioBridgePolicy
import dev.ilamparithi.aournalpp.runtime.AudioBridgeServer
import dev.ilamparithi.aournalpp.runtime.AudioDeviceCapabilityHelper
import dev.ilamparithi.aournalpp.runtime.DocumentTreePathResolver
import dev.ilamparithi.aournalpp.runtime.FolderMigrationMode
import dev.ilamparithi.aournalpp.runtime.FolderMigrationScope
import dev.ilamparithi.aournalpp.runtime.FolderMigrationStats
import dev.ilamparithi.aournalpp.runtime.FolderMigrator
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import dev.ilamparithi.aournalpp.ui.AppDialogDefaults
import dev.ilamparithi.aournalpp.ui.common.AppAlertDialog
import dev.ilamparithi.aournalpp.ui.common.AppToastController
import dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss
import dev.ilamparithi.aournalpp.ui.common.ResponsiveActionRow
import dev.ilamparithi.aournalpp.ui.common.ToastDuration
import dev.ilamparithi.aournalpp.ui.onboarding.checkMicPermissionGranted
import dev.ilamparithi.aournalpp.ui.onboarding.findActivity
import dev.ilamparithi.aournalpp.ui.onboarding.hasStorageAccessForPath
import dev.ilamparithi.aournalpp.ui.onboarding.launchAppSettings
import dev.ilamparithi.aournalpp.ui.onboarding.launchStoragePermissionSettings
import dev.ilamparithi.aournalpp.ui.promptWidth
import dev.ilamparithi.aournalpp.ui.settings.components.ConnectedButtonItem
import dev.ilamparithi.aournalpp.ui.settings.components.FolderMigrationDialog
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsActionRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsButtonGroupRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsDivider
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsDropdownRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsFloatSliderRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsIconBadge
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsIntSliderRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsLazyPage
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsSection
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsSwitchRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsTokens
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsTopAppBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Dedicated Audio Recording settings screen (split out of Input & Stylus).
 *
 * Uses the unified Material 3 Expressive settings components with section-header icons,
 * flush-aligned rows, and lazy scrolling for smooth 120Hz category switching.
 */
@Composable
fun AudioRecordingSettingsScreen(
    showTopBar: Boolean = true,
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val runtimePrefs = remember { dev.ilamparithi.aournalpp.runtime.AppPreferences(context) }
    val linuxEnv = remember { LinuxEnvironment(context) }

    var audioFolderPath by remember { mutableStateOf(linuxEnv.getAudioDirectory().absolutePath) }
    var pendingAudioFolderPath by remember { mutableStateOf<String?>(null) }
    var pendingAudioStats by remember { mutableStateOf(FolderMigrationStats(0, 0L)) }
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
                AppToastController.show(context.getString(R.string.pref_audio_folder_invalid))
            } else {
                val targetFile = File(resolved)
                if (!hasStorageAccessForPath(context, targetFile, linuxEnv)) {
                    showAudioStoragePermDialog = true
                    return@rememberLauncherForActivityResult
                }
                val oldCanonical = try { File(audioFolderPath).canonicalPath } catch (_: Exception) { audioFolderPath }
                val newCanonical = try { targetFile.canonicalPath } catch (_: Exception) { resolved }
                if (newCanonical != oldCanonical) {
                    scope.launch {
                        val stats = withContext(Dispatchers.IO) {
                            FolderMigrator.inspect(
                                sourceDir = File(audioFolderPath),
                                scope = FolderMigrationScope.DirectFiles(AudioBridgePolicy.MOVABLE_AUDIO_EXTENSIONS),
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

    fun applyAudioFolderChange(newPath: String, mode: FolderMigrationMode) {
        scope.launch {
            isMovingAudioFiles = true
            audioMoveProcessed = 0
            audioMoveTotal = pendingAudioStats.fileCount
            audioMoveCurrentFile = ""
            val oldDir = File(audioFolderPath)
            val newDir = File(newPath)
            val moveResult = withContext(Dispatchers.IO) {
                if (!newDir.exists()) newDir.mkdirs()
                val res = FolderMigrator.migrate(
                    sourceDir = oldDir,
                    targetDir = newDir,
                    scope = FolderMigrationScope.DirectFiles(AudioBridgePolicy.MOVABLE_AUDIO_EXTENSIONS),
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
                DocumentRepository.invalidateAllCaches()
                res
            }
            audioFolderPath = newDir.absolutePath
            pendingAudioFolderPath = null
            isMovingAudioFiles = false
            AppPreferences.notifyChanged(context, LinuxEnvironment.PREF_KEY_AUDIO_DIR)
            if (mode != FolderMigrationMode.NONE &&
                (moveResult.processedCount > 0 || moveResult.skippedCount > 0 || moveResult.failedCount > 0)
            ) {
                val msg = when (mode) {
                    FolderMigrationMode.MOVE -> {
                        if (moveResult.skippedCount == 0 && moveResult.failedCount == 0) {
                            context.resources.getQuantityString(R.plurals.folder_migration_summary_moved, moveResult.processedCount, moveResult.processedCount, newDir.name)
                        } else {
                            context.getString(
                                R.string.folder_migration_summary_partial_moved,
                                moveResult.processedCount,
                                moveResult.skippedCount,
                                moveResult.failedCount
                            )
                        }
                    }
                    FolderMigrationMode.COPY -> {
                        if (moveResult.skippedCount == 0 && moveResult.failedCount == 0) {
                            context.resources.getQuantityString(R.plurals.folder_migration_summary_copied, moveResult.processedCount, moveResult.processedCount, newDir.name)
                        } else {
                            context.getString(
                                R.string.folder_migration_summary_partial_copied,
                                moveResult.processedCount,
                                moveResult.skippedCount,
                                moveResult.failedCount
                            )
                        }
                    }
                    FolderMigrationMode.NONE -> ""
                }
                if (msg.isNotEmpty()) {
                    AppToastController.show(msg, ToastDuration.LONG)
                }
            }
        }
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

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(context, lifecycleOwner, audioInputDeviceMode, audioInputChannels) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = refreshAudioDeviceState()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = refreshAudioDeviceState()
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
            try { audioManager?.unregisterAudioDeviceCallback(callback) } catch (_: Exception) {}
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    if (showAudioStoragePermDialog) {
        AppAlertDialog(
            onDismissRequest = { showAudioStoragePermDialog = false },
            properties = AppDialogDefaults.Properties,
            modifier = Modifier.promptWidth(),
            icon = { Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text(stringResource(R.string.folder_migration_perm_required_title), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.folder_migration_perm_required_desc)) },
            confirmButton = {
                val dismissDialog = LocalDialogDismiss.current
                Button(onClick = {
                    dismissDialog {
                        showAudioStoragePermDialog = false
                        launchStoragePermissionSettings(context)
                    }
                }) { Text(stringResource(R.string.action_open_settings)) }
            },
            dismissButton = {
                val dismissDialog = LocalDialogDismiss.current
                TextButton(onClick = { dismissDialog { showAudioStoragePermDialog = false } }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    pendingAudioFolderPath?.let { targetPath ->
        FolderMigrationDialog(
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

    Scaffold(
        topBar = {
            if (showTopBar) {
                SettingsTopAppBar(
                    title = stringResource(R.string.pref_cat_audio_recording),
                    onBack = onBack
                )
            }
        }
    ) { padding ->
        SettingsLazyPage(modifier = Modifier.padding(padding)) {
            if (audioEnabled && !hasMicPermission) {
                item(key = "mic_permission_banner") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(SettingsTokens.CardCornerRadius)),
                        shape = RoundedCornerShape(SettingsTokens.CardCornerRadius),
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        ResponsiveActionRow(
                            modifier = Modifier.padding(16.dp),
                            stackThreshold = 520.dp,
                            leadingIcon = {
                                SettingsIconBadge(
                                    imageVector = Icons.Default.MicOff,
                                    containerColor = MaterialTheme.colorScheme.tertiary,
                                    iconTint = MaterialTheme.colorScheme.onTertiary
                                )
                            },
                            content = {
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
                            },
                            action = {
                                Button(
                                    onClick = { requestMicPermission() },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(stringResource(R.string.action_grant_mic_permission))
                                }
                            }
                        )
                    }
                }
            }

            item(key = "recording_controls") {
                SettingsSection(
                    title = stringResource(R.string.pref_cat_audio_recording),
                    icon = if (audioEnabled) Icons.Default.Mic else Icons.Default.MicOff,
                    footer = if (audioEnabled) stringResource(R.string.pref_audio_sync_note) else null
                ) {
                    SettingsSwitchRow(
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
                        }
                    )

                    AnimatedVisibility(
                        visible = !audioEnabled && hasMicPermission,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            SettingsDivider()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = SettingsTokens.RowHorizontalPadding, vertical = 12.dp),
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
                    }

                    AnimatedVisibility(
                        visible = audioEnabled,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            SettingsDivider()
                            SettingsButtonGroupRow(
                                title = stringResource(R.string.pref_audio_device_title),
                                supporting = stringResource(R.string.pref_audio_active_device, resolvedInputDevice.deviceName),
                                items = listOf(
                                    ConnectedButtonItem(
                                        AudioBridgePolicy.INPUT_DEVICE_HEADSET_PREFERRED,
                                        stringResource(R.string.pref_audio_device_headset)
                                    ),
                                    ConnectedButtonItem(
                                        AudioBridgePolicy.INPUT_DEVICE_BUILTIN_ONLY,
                                        stringResource(R.string.pref_audio_device_builtin)
                                    )
                                ),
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
                                }
                            )

                            SettingsDivider()
                            val supportsStereo = resolvedInputDevice.supportsStereo
                            val effectiveChannels = AudioBridgePolicy.resolveEffectiveInputChannels(
                                requestedChannels = audioInputChannels,
                                supportsStereo = supportsStereo
                            )
                            SettingsButtonGroupRow(
                                title = stringResource(R.string.pref_audio_channels_title),
                                supporting = stringResource(R.string.pref_audio_channels_desc),
                                items = listOf(
                                    ConnectedButtonItem(1, stringResource(R.string.pref_audio_channels_mono), enabled = true),
                                    ConnectedButtonItem(2, stringResource(R.string.pref_audio_channels_stereo), enabled = supportsStereo)
                                ),
                                selectedItem = effectiveChannels,
                                onItemSelected = { channels ->
                                    if (channels == 2 && !supportsStereo) {
                                        AppToastController.show(
                                            context.getString(R.string.pref_audio_stereo_unsupported, resolvedInputDevice.deviceName)
                                        )
                                        return@SettingsButtonGroupRow
                                    }
                                    val clamped = AudioBridgePolicy.clampInputChannels(channels)
                                    audioInputChannels = clamped
                                    runtimePrefs.setAudioInputChannels(clamped)
                                    refreshAudioDeviceState(pref = audioInputDeviceMode, channels = clamped)
                                    AppPreferences.notifyChanged(
                                        context,
                                        dev.ilamparithi.aournalpp.runtime.AppPreferences.PREF_KEY_AUDIO_INPUT_CHANNELS
                                    )
                                }
                            )

                            if (!supportsStereo) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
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

                            SettingsDivider()
                            val rateOptions = remember(audioSampleRateHz) {
                                (AudioBridgePolicy.SUPPORTED_SAMPLE_RATES_HZ + audioSampleRateHz)
                                    .distinct()
                                    .sorted()
                                    .map { rate ->
                                        rate to if (rate == AudioBridgePolicy.DEFAULT_SAMPLE_RATE_HZ) {
                                            "$rate Hz (Recommended)"
                                        } else {
                                            "$rate Hz"
                                        }
                                    }
                            }
                            SettingsDropdownRow(
                                title = stringResource(R.string.pref_audio_sample_rate_title),
                                supporting = stringResource(R.string.pref_audio_sample_rate_desc),
                                helperText = stringResource(R.string.pref_audio_sample_rate_note),
                                selectedLabel = "$audioSampleRateHz Hz",
                                options = rateOptions,
                                expanded = sampleRateMenuExpanded,
                                onExpandedChange = { sampleRateMenuExpanded = it },
                                onOptionSelected = { rate ->
                                    val valid = AudioBridgePolicy.validateSampleRate(rate)
                                    if (valid != null) {
                                        audioSampleRateHz = valid
                                        linuxEnv.applyAudioSettingsToXournalXml(sampleRateHz = valid)
                                        AppPreferences.notifyChanged(
                                            context,
                                            dev.ilamparithi.aournalpp.runtime.AppPreferences.PREF_KEY_AUDIO_SAMPLE_RATE
                                        )
                                    }
                                },
                                isAtDefault = audioSampleRateHz == AudioBridgePolicy.DEFAULT_SAMPLE_RATE_HZ,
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
                    }
                }
            }

            if (audioEnabled) {
                item(key = "encoding_playback") {
                    SettingsSection(
                        title = "Encoding & Playback",
                        icon = Icons.Default.GraphicEq
                    ) {
                        SettingsIntSliderRow(
                            title = stringResource(R.string.pref_audio_bitrate_title),
                            supporting = stringResource(R.string.pref_audio_bitrate_desc),
                            value = audioBitrateKbps,
                            onValueChange = { raw ->
                                audioBitrateKbps = AudioBridgePolicy.snapBitrateToStep(raw)
                            },
                            onValueChangeFinished = {
                                val snapped = AudioBridgePolicy.snapBitrateToStep(audioBitrateKbps)
                                audioBitrateKbps = snapped
                                runtimePrefs.setAudioBitrateKbps(snapped)
                                AudioBridgeServer.writeAudioQuality(context, snapped)
                                AppPreferences.notifyChanged(
                                    context,
                                    dev.ilamparithi.aournalpp.runtime.AppPreferences.PREF_KEY_AUDIO_BITRATE_KBPS
                                )
                            },
                            valueRange = AudioBridgePolicy.MIN_AUDIO_BITRATE_KBPS..AudioBridgePolicy.MAX_AUDIO_BITRATE_KBPS,
                            steps = AudioBridgePolicy.BITRATE_SLIDER_STEPS,
                            unitSuffix = "kbps",
                            limitToastMessage = stringResource(R.string.pref_audio_bitrate_limit),
                            defaultValue = AudioBridgePolicy.DEFAULT_AUDIO_BITRATE_KBPS
                        )
                        SettingsDivider()
                        SettingsFloatSliderRow(
                            title = stringResource(R.string.pref_audio_gain_title),
                            supporting = stringResource(R.string.pref_audio_gain_desc),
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
                            unitSuffix = "×",
                            decimalPlaces = 2,
                            limitToastMessage = stringResource(R.string.pref_audio_gain_error),
                            defaultValue = AudioBridgePolicy.DEFAULT_AUDIO_GAIN.toFloat()
                        )
                        SettingsDivider()
                        SettingsIntSliderRow(
                            title = stringResource(R.string.pref_audio_seek_time_title),
                            supporting = stringResource(R.string.pref_audio_seek_time_desc),
                            value = audioSeekTimeSeconds,
                            onValueChange = { raw ->
                                audioSeekTimeSeconds = AudioBridgePolicy.clampSeekTimeSeconds(raw)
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
                            valueRange = AudioBridgePolicy.MIN_SEEK_TIME_SECONDS..AudioBridgePolicy.MAX_SEEK_TIME_SECONDS,
                            unitSuffix = "s",
                            limitToastMessage = stringResource(R.string.pref_audio_seek_time_error),
                            defaultValue = AudioBridgePolicy.DEFAULT_SEEK_TIME_SECONDS
                        )
                    }
                }

                item(key = "audio_storage") {
                    SettingsSection(
                        title = "Audio Storage",
                        icon = Icons.Default.Folder
                    ) {
                        SettingsActionRow(
                            title = stringResource(R.string.pref_audio_folder_title),
                            supporting = audioFolderPath,
                            buttonLabel = stringResource(R.string.pref_audio_folder_change_action),
                            onClick = { audioFolderPickerLauncher.launch(null) }
                        )
                    }
                }
            }
        }
    }
}
