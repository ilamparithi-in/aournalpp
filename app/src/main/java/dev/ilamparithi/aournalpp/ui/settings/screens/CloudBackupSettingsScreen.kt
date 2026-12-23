package dev.ilamparithi.aournalpp.ui.settings.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.TabletAndroid
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import dev.ilamparithi.aournalpp.ui.cloud.ExclusionFilterDialog
import dev.ilamparithi.aournalpp.ui.common.AppDropdownMenuItem
import dev.ilamparithi.aournalpp.ui.common.AppExposedDropdownMenu
import dev.ilamparithi.aournalpp.ui.common.AppMenuDefaults
import dev.ilamparithi.aournalpp.ui.promptWidth
import dev.ilamparithi.aournalpp.ui.settings.components.ExpressiveSlider
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsIconBadge
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsSwitchListItem
import dev.ilamparithi.aournalpp.ui.settings.components.ValueEditPill
import dev.ilamparithi.aournalpp.utils.FormatUtils
import dev.ilamparithi.aournalpp.utils.a11yHeading
import dev.ilamparithi.aournalpp.utils.minTouchTarget
import kotlinx.coroutines.launch

/**
 * Material 3 Expressive Cloud Backup & Sync Settings Screen.
 * Strictly adheres to the visual patterns and segmented container architecture of the settings UI:
 * - Top-level category title above each card in primary color
 * - Uniform Inset Group containers (24dp rounded corners, surfaceContainerLow)
 * - Flush vertical list layout with 16dp horizontal insets for dividers
 * - Contextual leading icon badges only on primary items; sub-options without icons
 * - Standardized ExpressiveSlider + ValueEditPill controls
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

    // Deletion Policies & Circuit Breaker
    var remotePolicy by remember { mutableStateOf(backupPrefs.defaultRemoteDeletionPolicy) }
    var localPolicy by remember { mutableStateOf(backupPrefs.defaultLocalDeletionPolicy) }
    var maxDeletionCount by remember { mutableIntStateOf(backupPrefs.defaultMaxDeletionCount) }
    var maxDeletionPercentage by remember { mutableIntStateOf(backupPrefs.defaultMaxDeletionPercentage) }

    // Automation & Scheduling
    var isAutoBackupOnExit by remember { mutableStateOf(backupPrefs.isAutoBackupOnExitEnabled) }
    var isCheckRemoteOnLaunch by remember { mutableStateOf(backupPrefs.isCheckRemoteChangesOnLaunchEnabled) }
    var periodicIntervalMinutes by remember { mutableIntStateOf(backupPrefs.periodicSyncIntervalMinutes) }
    var isDailyScheduledSync by remember { mutableStateOf(backupPrefs.isDailyScheduledSyncEnabled) }
    var dailyHour by remember { mutableIntStateOf(backupPrefs.dailyScheduledHour) }
    var dailyMinute by remember { mutableIntStateOf(backupPrefs.dailyScheduledMinute) }

    // Network & Execution
    var isWifiOnly by remember { mutableStateOf(backupPrefs.isWifiOnlyEnabled) }
    var concurrency by remember { mutableIntStateOf(backupPrefs.concurrencyWorkers) }
    var isBatteryOptimizationsIgnored by remember {
        mutableStateOf(BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context))
    }

    // Exclusion Filter
    var exclusionFilter by remember { mutableStateOf(vault.getExclusionFilter()) }

    // Device Identity
    var deviceName by remember { mutableStateOf(DeviceIdentity.getEffectiveDeviceName(context)) }
    val deviceId = remember { DeviceIdentity.getDeviceId(context) }

    // Dialog state
    var showTimePickerDialog by remember { mutableStateOf(false) }
    var showExclusionDialog by remember { mutableStateOf(false) }
    var showDeviceRenameDialog by remember { mutableStateOf(false) }

    // Dropdown expansion state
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
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (showTopBar) {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.pref_cat_cloud_backup_sync),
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
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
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
            // 1. Deletion Safeguards & Circuit Breakers Group
            // =================================================================
            Text(
                text = "Deletion Safeguards & Circuit Breakers",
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
                    // Option 1: Remote Deletion Policy (Has icon)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SettingsIconBadge(
                                imageVector = Icons.Default.Security,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "When Note is Deleted Locally",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Propagation rule for remote cloud endpoints",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        ExposedDropdownMenuBox(
                            expanded = remoteExpanded,
                            onExpandedChange = { remoteExpanded = !remoteExpanded }
                        ) {
                            OutlinedTextField(
                                value = remotePolicy.displayName,
                                onValueChange = {},
                                readOnly = true,
                                supportingText = { Text(remotePolicy.description) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = remoteExpanded) },
                                shape = AppMenuDefaults.anchorFieldShape,
                                modifier = Modifier
                                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                    .fillMaxWidth()
                            )
                            AppExposedDropdownMenu(
                                expanded = remoteExpanded,
                                onDismissRequest = { remoteExpanded = false }
                            ) {
                                RemoteDeletionPolicy.entries.forEach { policy ->
                                    AppDropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(policy.displayName, fontWeight = FontWeight.SemiBold)
                                                Text(policy.description, style = MaterialTheme.typography.bodySmall)
                                            }
                                        },
                                        selected = remotePolicy == policy,
                                        onClick = {
                                            remotePolicy = policy
                                            backupPrefs.defaultRemoteDeletionPolicy = policy
                                            remoteExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    // Option 2: Local Deletion Policy (NO ICON)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "When Note is Deleted Remotely",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Action when remote copy is removed from cloud",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        ExposedDropdownMenuBox(
                            expanded = localExpanded,
                            onExpandedChange = { localExpanded = !localExpanded }
                        ) {
                            OutlinedTextField(
                                value = localPolicy.displayName,
                                onValueChange = {},
                                readOnly = true,
                                supportingText = { Text(localPolicy.description) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = localExpanded) },
                                shape = AppMenuDefaults.anchorFieldShape,
                                modifier = Modifier
                                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                    .fillMaxWidth()
                            )
                            AppExposedDropdownMenu(
                                expanded = localExpanded,
                                onDismissRequest = { localExpanded = false }
                            ) {
                                LocalDeletionPolicy.entries.forEach { policy ->
                                    AppDropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(policy.displayName, fontWeight = FontWeight.SemiBold)
                                                Text(policy.description, style = MaterialTheme.typography.bodySmall)
                                            }
                                        },
                                        selected = localPolicy == policy,
                                        onClick = {
                                            localPolicy = policy
                                            backupPrefs.defaultLocalDeletionPolicy = policy
                                            localExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    // Option 3: Circuit Breaker Thresholds (NO ICON)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Mass-Deletion Circuit Breaker",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Pauses synchronization if candidate deletions exceed either threshold",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        // Max Files Threshold
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Max Files Threshold",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            ValueEditPill(
                                value = maxDeletionCount,
                                onValueChange = { count ->
                                    maxDeletionCount = count
                                    backupPrefs.defaultMaxDeletionCount = count
                                },
                                valueRange = BackupPreferences.CIRCUIT_BREAKER_MAX_FILES_RANGE,
                                unitSuffix = " files",
                                limitToastMessage = "Threshold must be between 1 and 25 files"
                            )
                        }
                        ExpressiveSlider(
                            value = maxDeletionCount.toFloat(),
                            onValueChange = {
                                maxDeletionCount = it.toInt()
                            },
                            onValueChangeFinished = {
                                backupPrefs.defaultMaxDeletionCount = maxDeletionCount
                            },
                            valueRange = BackupPreferences.CIRCUIT_BREAKER_MAX_FILES_RANGE.first.toFloat()..BackupPreferences.CIRCUIT_BREAKER_MAX_FILES_RANGE.last.toFloat(),
                            steps = 23,
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Max Repository Percentage
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Max Repository Percentage",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            ValueEditPill(
                                value = maxDeletionPercentage,
                                onValueChange = { pct ->
                                    maxDeletionPercentage = pct
                                    backupPrefs.defaultMaxDeletionPercentage = pct
                                },
                                valueRange = BackupPreferences.CIRCUIT_BREAKER_MAX_PERCENTAGE_RANGE,
                                unitSuffix = "%",
                                limitToastMessage = "Percentage must be between 5% and 50%"
                            )
                        }
                        ExpressiveSlider(
                            value = maxDeletionPercentage.toFloat(),
                            onValueChange = {
                                maxDeletionPercentage = it.toInt()
                            },
                            onValueChangeFinished = {
                                backupPrefs.defaultMaxDeletionPercentage = maxDeletionPercentage
                            },
                            valueRange = BackupPreferences.CIRCUIT_BREAKER_MAX_PERCENTAGE_RANGE.first.toFloat()..BackupPreferences.CIRCUIT_BREAKER_MAX_PERCENTAGE_RANGE.last.toFloat(),
                            steps = 8,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // =================================================================
            // 2. Automation & Scheduling Group
            // =================================================================
            Text(
                text = "Automation & Scheduling",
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
                    // Option 1: Check on Launch (Has icon)
                    SettingsSwitchListItem(
                        headline = "Check for Remote Updates on Launch",
                        supporting = "Pulls cloud changes automatically shortly after opening app",
                        checked = isCheckRemoteOnLaunch,
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                        leadingContent = {
                            SettingsIconBadge(
                                imageVector = Icons.Default.Schedule,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        },
                        onCheckedChange = { updated ->
                            isCheckRemoteOnLaunch = updated
                            backupPrefs.isCheckRemoteChangesOnLaunchEnabled = updated
                        }
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    // Option 2: Auto-Sync on App Close (NO ICON)
                    SettingsSwitchListItem(
                        headline = "Auto-Sync on App Close",
                        supporting = "Queues a clean sync whenever Aournal++ is closed",
                        checked = isAutoBackupOnExit,
                        shape = RectangleShape,
                        onCheckedChange = { updated ->
                            isAutoBackupOnExit = updated
                            backupPrefs.isAutoBackupOnExitEnabled = updated
                        }
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    // Option 3: Background Periodic Sync (Dropdown, NO ICON)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "Background Periodic Sync",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Interval for background sync cycles",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        ExposedDropdownMenuBox(
                            expanded = periodicDropdownExpanded,
                            onExpandedChange = { periodicDropdownExpanded = !periodicDropdownExpanded }
                        ) {
                            val currentLabel = intervalOptions.firstOrNull { it.first == periodicIntervalMinutes }?.second
                                ?: "Every 15 Minutes"
                            OutlinedTextField(
                                value = currentLabel,
                                onValueChange = {},
                                readOnly = true,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = periodicDropdownExpanded) },
                                shape = AppMenuDefaults.anchorFieldShape,
                                modifier = Modifier
                                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                    .fillMaxWidth()
                            )
                            AppExposedDropdownMenu(
                                expanded = periodicDropdownExpanded,
                                onDismissRequest = { periodicDropdownExpanded = false }
                            ) {
                                intervalOptions.forEach { (mins, label) ->
                                    AppDropdownMenuItem(
                                        text = { Text(label) },
                                        selected = periodicIntervalMinutes == mins,
                                        onClick = {
                                            periodicIntervalMinutes = mins
                                            backupPrefs.periodicSyncIntervalMinutes = mins
                                            BackupScheduler.updateSchedules(context)
                                            periodicDropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    // Option 4: Daily Scheduled Sync (Switch, NO ICON)
                    val timeFormatted = FormatUtils.formatTime(dailyHour, dailyMinute)
                    SettingsSwitchListItem(
                        headline = "Daily Scheduled Sync",
                        supporting = "Runs once every 24 hours at $timeFormatted",
                        checked = isDailyScheduledSync,
                        shape = if (isDailyScheduledSync) RectangleShape else RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp),
                        onCheckedChange = { updated ->
                            isDailyScheduledSync = updated
                            backupPrefs.isDailyScheduledSyncEnabled = updated
                            BackupScheduler.updateSchedules(context)
                        }
                    )

                    if (isDailyScheduledSync) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Scheduled Time: $timeFormatted",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FilledTonalButton(
                                onClick = { showTimePickerDialog = true },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Change Time")
                            }
                        }
                    }
                }
            }

            // =================================================================
            // 3. Network & Execution Group
            // =================================================================
            Text(
                text = "Network & Execution",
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
                    // Option 1: Wi-Fi Only (Has icon)
                    SettingsSwitchListItem(
                        headline = "Sync on Wi-Fi Only",
                        supporting = "Avoids using mobile or metered data connections",
                        checked = isWifiOnly,
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                        leadingContent = {
                            SettingsIconBadge(
                                imageVector = Icons.Default.Tune,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        },
                        onCheckedChange = { updated ->
                            isWifiOnly = updated
                            backupPrefs.isWifiOnlyEnabled = updated
                            BackupScheduler.updateSchedules(context)
                        }
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    // Option 2: Concurrency Workers (Slider, NO ICON)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Concurrent Worker Threads",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Simultaneous upload and download transfers",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            ValueEditPill(
                                value = concurrency,
                                onValueChange = { updated ->
                                    concurrency = updated
                                    backupPrefs.concurrencyWorkers = updated
                                    FileTransferQueueManager.setConcurrencyWorkers(updated)
                                },
                                valueRange = 1..4,
                                unitSuffix = " threads",
                                limitToastMessage = "Concurrency must be between 1 and 4 threads"
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        ExpressiveSlider(
                            value = concurrency.toFloat(),
                            onValueChange = {
                                concurrency = it.toInt()
                            },
                            onValueChangeFinished = {
                                backupPrefs.concurrencyWorkers = concurrency
                                FileTransferQueueManager.setConcurrencyWorkers(concurrency)
                            },
                            valueRange = 1f..4f,
                            steps = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    // Option 3: Battery Optimization (NO ICON)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Battery Optimization",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (isBatteryOptimizationsIgnored) {
                                        "Unrestricted — Android allows reliable background backups"
                                    } else {
                                        "Restricted — Android may pause socket sync while idle"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isBatteryOptimizationsIgnored) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    }
                                )
                            }
                            if (!isBatteryOptimizationsIgnored) {
                                Spacer(modifier = Modifier.width(8.dp))
                                FilledTonalButton(
                                    onClick = {
                                        BatteryOptimizationHelper.requestIgnoreBatteryOptimization(context)
                                        isBatteryOptimizationsIgnored = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Unrestrict")
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        TextButton(
                            onClick = { BatteryOptimizationHelper.openDontKillMyApp(context) },
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "OEM setup guide (dontkillmyapp.com) ↗",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                }
            }

            // =================================================================
            // 4. File Filtering & Exclusions Group
            // =================================================================
            Text(
                text = "File Filtering & Exclusions",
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
                    // Option 1: Configure Filter Rules (Has icon)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SettingsIconBadge(
                                imageVector = Icons.Default.FilterList,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Filter Rules & Exclusions",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (exclusionFilter.isWhitelistMode) "Mode: Whitelist (Include only matches)" else "Mode: Blacklist (Exclude matches)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = { showExclusionDialog = true },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Configure")
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    // Option 2: Whitelist Mode (Switch, NO ICON)
                    SettingsSwitchListItem(
                        headline = "Whitelist Mode",
                        supporting = if (exclusionFilter.isWhitelistMode) {
                            "Only notes matching configured extensions or folders will sync"
                        } else {
                            "Notes matching configured extensions or folders are skipped"
                        },
                        checked = exclusionFilter.isWhitelistMode,
                        shape = RectangleShape,
                        onCheckedChange = { checked ->
                            val updated = exclusionFilter.copy(isWhitelistMode = checked)
                            exclusionFilter = updated
                            vault.saveExclusionFilter(updated)
                        }
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    // Option 3: Sync Trash Directory (Switch, NO ICON)
                    SettingsSwitchListItem(
                        headline = "Sync Trash Directory (.trash/)",
                        supporting = if (exclusionFilter.syncTrash) {
                            "Deleted notes in .trash/ are backed up to cloud"
                        } else {
                            "Deleted notes in .trash/ are excluded from cloud sync"
                        },
                        checked = exclusionFilter.syncTrash,
                        shape = RectangleShape,
                        onCheckedChange = { checked ->
                            val updated = exclusionFilter.copy(syncTrash = checked)
                            exclusionFilter = updated
                            vault.saveExclusionFilter(updated)
                            backupPrefs.isSyncTrashEnabled = checked
                        }
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    // Summary note at bottom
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
                    Text(
                        text = stringResource(R.string.cloud_exclusion_card_summary, transientPrefix, regexFormatted, extFormatted),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            // =================================================================
            // 5. Device Identity & Domain Isolation Group
            // =================================================================
            Text(
                text = "Device Identity",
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SettingsIconBadge(
                                imageVector = Icons.Default.Devices,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = deviceName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Config domain: .devices/$deviceId/",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = { showDeviceRenameDialog = true },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Rename")
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    Text(
                        text = "Stable Device UUID: $deviceId",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }

    // Exclusion Filter Dialog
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

    // Time Picker Dialog
    if (showTimePickerDialog) {
        val timePickerState = rememberTimePickerState(
            initialHour = dailyHour,
            initialMinute = dailyMinute,
            is24Hour = false
        )
        AlertDialog(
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
                Button(
                    onClick = {
                        dailyHour = timePickerState.hour
                        dailyMinute = timePickerState.minute
                        backupPrefs.dailyScheduledHour = timePickerState.hour
                        backupPrefs.dailyScheduledMinute = timePickerState.minute
                        BackupScheduler.updateSchedules(context)
                        showTimePickerDialog = false
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar("Daily sync scheduled for ${FormatUtils.formatTime(dailyHour, dailyMinute)}")
                        }
                    }
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePickerDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        )
    }

    // Device Rename Dialog
    if (showDeviceRenameDialog) {
        var editName by remember {
            mutableStateOf(DeviceIdentity.getCustomDeviceName(context) ?: DeviceIdentity.getDeviceName())
        }
        AlertDialog(
            onDismissRequest = { showDeviceRenameDialog = false },
            properties = AppDialogDefaults.Properties,
            modifier = Modifier.promptWidth(),
            icon = {
                Icon(
                    imageVector = Icons.Default.TabletAndroid,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text(stringResource(R.string.cloud_device_rename_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.cloud_device_rename_dialog_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text(stringResource(R.string.cloud_device_rename_field_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        DeviceIdentity.setCustomDeviceName(context, editName.trim())
                        deviceName = DeviceIdentity.getEffectiveDeviceName(context)
                        showDeviceRenameDialog = false
                    }
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            DeviceIdentity.setCustomDeviceName(context, null)
                            deviceName = DeviceIdentity.getEffectiveDeviceName(context)
                            showDeviceRenameDialog = false
                        }
                    ) {
                        Text(stringResource(R.string.cloud_device_reset_default))
                    }
                    TextButton(onClick = { showDeviceRenameDialog = false }) {
                        Text(stringResource(android.R.string.cancel))
                    }
                }
            }
        )
    }
}
