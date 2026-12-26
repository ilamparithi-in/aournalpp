package dev.ilamparithi.aournalpp.ui.settings.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.backup.model.DeviceIdentity
import dev.ilamparithi.aournalpp.backup.model.LocalDeletionPolicy
import dev.ilamparithi.aournalpp.backup.model.RemoteDeletionPolicy
import dev.ilamparithi.aournalpp.backup.queue.FileTransferQueueManager
import dev.ilamparithi.aournalpp.backup.security.CredentialsVault
import dev.ilamparithi.aournalpp.backup.util.BatteryOptimizationHelper
import dev.ilamparithi.aournalpp.backup.worker.BackupPreferences
import dev.ilamparithi.aournalpp.backup.worker.BackupScheduler
import dev.ilamparithi.aournalpp.ui.AppDialogDefaults
import dev.ilamparithi.aournalpp.ui.cloud.DeviceRenameDialog
import dev.ilamparithi.aournalpp.ui.cloud.ExclusionFilterDialog
import dev.ilamparithi.aournalpp.ui.common.AppAlertDialog
import dev.ilamparithi.aournalpp.ui.common.AppSnackbarHost
import dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss
import dev.ilamparithi.aournalpp.ui.promptWidth
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsActionRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsDivider
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsDropdownRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsIntSliderRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsLazyPage
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsSection
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsSwitchRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsTopAppBar
import dev.ilamparithi.aournalpp.utils.FormatUtils
import kotlinx.coroutines.launch

/**
 * Cloud Backup & Sync Settings Screen.
 * Refactored onto the unified Material 3 Expressive design system with section-header icons,
 * flush-aligned rows, consistent FilledTonalButton actions, and inline slider reset buttons.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudBackupSettingsScreen(
    showTopBar: Boolean = true,
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val vault = remember { CredentialsVault.getInstance(context) }
    val backupPrefs = remember { BackupPreferences(context) }

    var remotePolicy by remember { mutableStateOf(backupPrefs.defaultRemoteDeletionPolicy) }
    var localPolicy by remember { mutableStateOf(backupPrefs.defaultLocalDeletionPolicy) }
    var maxDeletionCount by remember { mutableIntStateOf(backupPrefs.defaultMaxDeletionCount) }
    var maxDeletionPercentage by remember { mutableIntStateOf(backupPrefs.defaultMaxDeletionPercentage) }

    var isAutoBackupOnExit by remember { mutableStateOf(backupPrefs.isAutoBackupOnExitEnabled) }
    var isCheckRemoteOnLaunch by remember { mutableStateOf(backupPrefs.isCheckRemoteChangesOnLaunchEnabled) }
    var periodicIntervalMinutes by remember { mutableIntStateOf(backupPrefs.periodicSyncIntervalMinutes) }
    var isDailyScheduledSync by remember { mutableStateOf(backupPrefs.isDailyScheduledSyncEnabled) }
    var dailyHour by remember { mutableIntStateOf(backupPrefs.dailyScheduledHour) }
    var dailyMinute by remember { mutableIntStateOf(backupPrefs.dailyScheduledMinute) }

    var isWifiOnly by remember { mutableStateOf(backupPrefs.isWifiOnlyEnabled) }
    var concurrency by remember { mutableIntStateOf(backupPrefs.concurrencyWorkers) }
    var isBatteryOptimizationsIgnored by remember {
        mutableStateOf(BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context))
    }

    var exclusionFilter by remember { mutableStateOf(vault.getExclusionFilter()) }
    var deviceName by remember { mutableStateOf(DeviceIdentity.getEffectiveDeviceName(context)) }
    val deviceId = remember { DeviceIdentity.getDeviceId(context) }

    var showTimePickerDialog by remember { mutableStateOf(false) }
    var showExclusionDialog by remember { mutableStateOf(false) }
    var showDeviceRenameDialog by remember { mutableStateOf(false) }

    var remoteExpanded by remember { mutableStateOf(false) }
    var localExpanded by remember { mutableStateOf(false) }
    var periodicDropdownExpanded by remember { mutableStateOf(false) }

    val intervalOptions = listOf(
        0 to "Manual Only",
        15 to "Every 15 Minutes",
        30 to "Every 30 Minutes",
        60 to "Every 1 Hour",
        1440 to "Once Daily"
    )

    Scaffold(
        snackbarHost = { AppSnackbarHost(snackbarHostState) },
        topBar = {
            if (showTopBar) {
                SettingsTopAppBar(
                    title = stringResource(R.string.pref_cat_cloud_backup_sync),
                    onBack = onBack
                )
            }
        }
    ) { padding ->
        SettingsLazyPage(modifier = Modifier.padding(padding)) {
            item(key = "deletion_safeguards") {
                SettingsSection(
                    title = "Deletion Safeguards & Circuit Breakers",
                    icon = Icons.Default.Security
                ) {
                    SettingsDropdownRow(
                        title = "When Note is Deleted Locally",
                        supporting = "Propagation rule for remote cloud endpoints",
                        helperText = remotePolicy.description,
                        selectedLabel = remotePolicy.displayName,
                        options = RemoteDeletionPolicy.entries.map { it to it.displayName },
                        expanded = remoteExpanded,
                        onExpandedChange = { remoteExpanded = it },
                        onOptionSelected = { policy ->
                            remotePolicy = policy
                            backupPrefs.defaultRemoteDeletionPolicy = policy
                        }
                    )
                    SettingsDivider()
                    SettingsDropdownRow(
                        title = "When Note is Deleted Remotely",
                        supporting = "Action when remote copy is removed from cloud",
                        helperText = localPolicy.description,
                        selectedLabel = localPolicy.displayName,
                        options = LocalDeletionPolicy.entries.map { it to it.displayName },
                        expanded = localExpanded,
                        onExpandedChange = { localExpanded = it },
                        onOptionSelected = { policy ->
                            localPolicy = policy
                            backupPrefs.defaultLocalDeletionPolicy = policy
                        }
                    )
                    SettingsDivider()
                    SettingsIntSliderRow(
                        title = "Max Files Threshold",
                        supporting = "Pauses sync if candidate deletions exceed this count",
                        value = maxDeletionCount,
                        onValueChange = { maxDeletionCount = it },
                        onValueChangeFinished = { backupPrefs.defaultMaxDeletionCount = maxDeletionCount },
                        valueRange = BackupPreferences.CIRCUIT_BREAKER_MAX_FILES_RANGE,
                        steps = 23,
                        unitSuffix = "files",
                        limitToastMessage = "Threshold must be between 1 and 25 files",
                        defaultValue = 5
                    )
                    SettingsDivider()
                    SettingsIntSliderRow(
                        title = "Max Repository Percentage",
                        supporting = "Pauses sync if deletions exceed this share of notes",
                        value = maxDeletionPercentage,
                        onValueChange = { maxDeletionPercentage = it },
                        onValueChangeFinished = { backupPrefs.defaultMaxDeletionPercentage = maxDeletionPercentage },
                        valueRange = BackupPreferences.CIRCUIT_BREAKER_MAX_PERCENTAGE_RANGE,
                        steps = 8,
                        unitSuffix = "%",
                        limitToastMessage = "Percentage must be between 5% and 50%",
                        defaultValue = 10
                    )
                }
            }

            item(key = "automation") {
                val timeFormatted = FormatUtils.formatTime(dailyHour, dailyMinute)
                SettingsSection(
                    title = "Automation & Scheduling",
                    icon = Icons.Default.Schedule
                ) {
                    SettingsSwitchRow(
                        headline = "Check for Remote Updates on Launch",
                        supporting = "Pulls cloud changes automatically shortly after opening app",
                        checked = isCheckRemoteOnLaunch,
                        onCheckedChange = { updated ->
                            isCheckRemoteOnLaunch = updated
                            backupPrefs.isCheckRemoteChangesOnLaunchEnabled = updated
                        }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        headline = "Auto-Sync on App Close",
                        supporting = "Queues a clean sync whenever Aournal++ is closed",
                        checked = isAutoBackupOnExit,
                        onCheckedChange = { updated ->
                            isAutoBackupOnExit = updated
                            backupPrefs.isAutoBackupOnExitEnabled = updated
                        }
                    )
                    SettingsDivider()
                    SettingsDropdownRow(
                        title = "Background Periodic Sync",
                        supporting = "Interval for background sync cycles",
                        selectedLabel = intervalOptions.firstOrNull { it.first == periodicIntervalMinutes }?.second
                            ?: "Every 15 Minutes",
                        options = intervalOptions,
                        expanded = periodicDropdownExpanded,
                        onExpandedChange = { periodicDropdownExpanded = it },
                        onOptionSelected = { mins ->
                            periodicIntervalMinutes = mins
                            backupPrefs.periodicSyncIntervalMinutes = mins
                            BackupScheduler.updateSchedules(context)
                        }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        headline = stringResource(R.string.cloud_daily_sync_title),
                        supporting = "Runs once every 24 hours at $timeFormatted",
                        checked = isDailyScheduledSync,
                        onCheckedChange = { updated ->
                            isDailyScheduledSync = updated
                            backupPrefs.isDailyScheduledSyncEnabled = updated
                            BackupScheduler.updateSchedules(context)
                        }
                    )
                    if (isDailyScheduledSync) {
                        SettingsDivider()
                        SettingsActionRow(
                            title = "Scheduled Time",
                            supporting = timeFormatted,
                            buttonLabel = "Change Time",
                            onClick = { showTimePickerDialog = true }
                        )
                    }
                }
            }

            item(key = "network") {
                SettingsSection(
                    title = "Network & Execution",
                    icon = Icons.Default.Wifi
                ) {
                    SettingsSwitchRow(
                        headline = stringResource(R.string.pref_sync_wifi_only_title),
                        supporting = "Avoids using mobile or metered data connections",
                        checked = isWifiOnly,
                        onCheckedChange = { updated ->
                            isWifiOnly = updated
                            backupPrefs.isWifiOnlyEnabled = updated
                            BackupScheduler.updateSchedules(context)
                        }
                    )
                    SettingsDivider()
                    SettingsIntSliderRow(
                        title = "Concurrent Worker Threads",
                        supporting = "Simultaneous upload and download transfers",
                        value = concurrency,
                        onValueChange = { concurrency = it },
                        onValueChangeFinished = {
                            backupPrefs.concurrencyWorkers = concurrency
                            FileTransferQueueManager.setConcurrencyWorkers(concurrency)
                        },
                        valueRange = 1..4,
                        steps = 2,
                        unitSuffix = "threads",
                        limitToastMessage = "Concurrency must be between 1 and 4 threads",
                        defaultValue = 2
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        title = "Battery Optimization",
                        supporting = if (isBatteryOptimizationsIgnored) {
                            "Unrestricted — Android allows reliable background backups"
                        } else {
                            "Restricted — Android may pause socket sync while idle"
                        },
                        buttonLabel = if (isBatteryOptimizationsIgnored) "OEM Guide" else "Unrestrict",
                        trailingButtonIcon = if (isBatteryOptimizationsIgnored) Icons.AutoMirrored.Filled.OpenInNew else null,
                        onClick = {
                            if (isBatteryOptimizationsIgnored) {
                                BatteryOptimizationHelper.openDontKillMyApp(context)
                            } else {
                                BatteryOptimizationHelper.requestIgnoreBatteryOptimization(context)
                                isBatteryOptimizationsIgnored =
                                    BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)
                            }
                        }
                    )
                }
            }

            item(key = "exclusions") {
                val transientPrefix = if (exclusionFilter.skipDefaultTransient) "Transient & lock files ignored • " else ""
                val regexPluralRes = if (exclusionFilter.isWhitelistMode) {
                    R.plurals.cloud_inclusion_regex_patterns_count
                } else {
                    R.plurals.cloud_exclusion_regex_patterns_count
                }
                val extPluralRes = if (exclusionFilter.isWhitelistMode) {
                    R.plurals.cloud_inclusion_extensions_count
                } else {
                    R.plurals.cloud_exclusion_extensions_count
                }
                val regexFormatted = pluralStringResource(regexPluralRes, exclusionFilter.regexPatterns.size, exclusionFilter.regexPatterns.size)
                val extFormatted = pluralStringResource(extPluralRes, exclusionFilter.excludedExtensions.size, exclusionFilter.excludedExtensions.size)
                val summary = stringResource(R.string.cloud_exclusion_card_summary, transientPrefix, regexFormatted, extFormatted)

                SettingsSection(
                    title = "File Filtering & Exclusions",
                    icon = Icons.Default.FilterList,
                    footer = summary
                ) {
                    SettingsActionRow(
                        title = "Filter Rules & Exclusions",
                        supporting = if (exclusionFilter.isWhitelistMode) {
                            "Mode: Whitelist (Include only matches)"
                        } else {
                            "Mode: Blacklist (Exclude matches)"
                        },
                        buttonLabel = "Configure",
                        onClick = { showExclusionDialog = true }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        headline = "Whitelist Mode",
                        supporting = if (exclusionFilter.isWhitelistMode) {
                            "Only notes matching configured extensions or folders will sync"
                        } else {
                            "Notes matching configured extensions or folders are skipped"
                        },
                        checked = exclusionFilter.isWhitelistMode,
                        onCheckedChange = { checked ->
                            val updated = exclusionFilter.copy(isWhitelistMode = checked)
                            exclusionFilter = updated
                            vault.saveExclusionFilter(updated)
                        }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        headline = "Sync Trash Directory (.trash/)",
                        supporting = if (exclusionFilter.syncTrash) {
                            "Deleted notes in .trash/ are backed up to cloud"
                        } else {
                            "Deleted notes in .trash/ are excluded from cloud sync"
                        },
                        checked = exclusionFilter.syncTrash,
                        onCheckedChange = { checked ->
                            val updated = exclusionFilter.copy(syncTrash = checked)
                            exclusionFilter = updated
                            vault.saveExclusionFilter(updated)
                            backupPrefs.isSyncTrashEnabled = checked
                        }
                    )
                }
            }

            item(key = "device_identity") {
                SettingsSection(
                    title = stringResource(R.string.cloud_device_identity_title),
                    icon = Icons.Default.Devices
                ) {
                    SettingsActionRow(
                        title = deviceName,
                        supporting = "Config domain: .devices/$deviceId/",
                        buttonLabel = "Rename",
                        onClick = { showDeviceRenameDialog = true }
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        title = "Stable Device UUID",
                        supporting = deviceId,
                        buttonLabel = "Copy",
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText("Device UUID", deviceId))
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar("Copied Device UUID")
                            }
                        }
                    )
                }
            }
        }
    }

    if (showExclusionDialog) {
        ExclusionFilterDialog(
            initialConfig = exclusionFilter,
            onDismissRequest = { showExclusionDialog = false },
            onSaveFilter = { updated ->
                vault.saveExclusionFilter(updated)
                backupPrefs.isSyncTrashEnabled = updated.syncTrash
                exclusionFilter = updated
                showExclusionDialog = false
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Exclusion filters updated")
                }
            }
        )
    }

    if (showTimePickerDialog) {
        val timePickerState = rememberTimePickerState(
            initialHour = dailyHour,
            initialMinute = dailyMinute,
            is24Hour = false
        )
        AppAlertDialog(
            onDismissRequest = { showTimePickerDialog = false },
            properties = AppDialogDefaults.Properties,
            modifier = Modifier.promptWidth(),
            title = {
                Text(
                    text = "Daily Scheduled Sync Time",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    TimePicker(state = timePickerState)
                }
            },
            confirmButton = {
                val dismissDialog = LocalDialogDismiss.current
                Button(
                    onClick = {
                        dismissDialog {
                            dailyHour = timePickerState.hour
                            dailyMinute = timePickerState.minute
                            backupPrefs.dailyScheduledHour = timePickerState.hour
                            backupPrefs.dailyScheduledMinute = timePickerState.minute
                            BackupScheduler.updateSchedules(context)
                            showTimePickerDialog = false
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(
                                    "Daily sync scheduled for ${FormatUtils.formatTime(dailyHour, dailyMinute)}"
                                )
                            }
                        }
                    }
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                val dismissDialog = LocalDialogDismiss.current
                TextButton(onClick = { dismissDialog { showTimePickerDialog = false } }) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        )
    }

    if (showDeviceRenameDialog) {
        DeviceRenameDialog(
            initialName = DeviceIdentity.getCustomDeviceName(context) ?: DeviceIdentity.getDeviceName(),
            onDismiss = { showDeviceRenameDialog = false },
            onSave = { name ->
                DeviceIdentity.setCustomDeviceName(context, name)
                deviceName = DeviceIdentity.getEffectiveDeviceName(context)
                showDeviceRenameDialog = false
            },
            onResetDefault = {
                DeviceIdentity.setCustomDeviceName(context, null)
                deviceName = DeviceIdentity.getEffectiveDeviceName(context)
                showDeviceRenameDialog = false
            }
        )
    }
}
