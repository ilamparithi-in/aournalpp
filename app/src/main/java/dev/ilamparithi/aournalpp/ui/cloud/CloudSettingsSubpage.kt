package dev.ilamparithi.aournalpp.ui.cloud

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.backup.model.ExclusionFilterConfig
import dev.ilamparithi.aournalpp.backup.model.LocalDeletionPolicy
import dev.ilamparithi.aournalpp.backup.model.RemoteDeletionPolicy
import dev.ilamparithi.aournalpp.ui.common.AppDropdownMenuItem
import dev.ilamparithi.aournalpp.ui.common.AppExposedDropdownMenu
import dev.ilamparithi.aournalpp.ui.common.AppMenuDefaults
import dev.ilamparithi.aournalpp.utils.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudSettingsSubpage(
    onNavigateBack: () -> Unit,
    // Deletion Policies
    selectedRemotePolicy: RemoteDeletionPolicy,
    onRemotePolicySelected: (RemoteDeletionPolicy) -> Unit,
    selectedLocalPolicy: LocalDeletionPolicy,
    onLocalPolicySelected: (LocalDeletionPolicy) -> Unit,
    maxDeletionCount: Int,
    onMaxDeletionCountChange: (Int) -> Unit,
    maxDeletionPercentage: Int,
    onMaxDeletionPercentageChange: (Int) -> Unit,
    // Automation
    isAutoBackupOnExit: Boolean,
    onAutoBackupOnExitChange: (Boolean) -> Unit,
    isCheckRemoteOnLaunch: Boolean,
    onCheckRemoteOnLaunchChange: (Boolean) -> Unit,
    periodicIntervalMinutes: Int,
    onPeriodicIntervalChange: (Int) -> Unit,
    isDailyScheduledSync: Boolean,
    onDailyScheduledSyncChange: (Boolean) -> Unit,
    dailyHour: Int,
    dailyMinute: Int,
    onTimePickerClick: () -> Unit,
    isWifiOnly: Boolean,
    onWifiOnlyChange: (Boolean) -> Unit,
    concurrency: Int,
    onConcurrencyChange: (Int) -> Unit,
    // Battery Optimization
    isBatteryOptimizationsIgnored: Boolean = true,
    onRequestIgnoreBatteryOptimization: () -> Unit = {},
    onOpenDontKillMyApp: () -> Unit = {},
    // Filters & Exclusions
    exclusionFilter: ExclusionFilterConfig,
    onFilterUpdated: (ExclusionFilterConfig) -> Unit,
    onConfigureFilters: () -> Unit,
    // Device Identity
    deviceName: String,
    deviceId: String,
    onRenameDevice: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Cloud Sync Settings",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Safeguards, automation, and synchronization rules",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Cloud Hub")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Category 1: Destructive Safety Controls & Circuit Breakers (Section 6)
            item {
                SafetyAndDeletionCard(
                    remotePolicy = selectedRemotePolicy,
                    onRemotePolicySelected = onRemotePolicySelected,
                    localPolicy = selectedLocalPolicy,
                    onLocalPolicySelected = onLocalPolicySelected,
                    maxDeletionCount = maxDeletionCount,
                    onMaxDeletionCountChange = onMaxDeletionCountChange,
                    maxDeletionPercentage = maxDeletionPercentage,
                    onMaxDeletionPercentageChange = onMaxDeletionPercentageChange
                )
            }

            // Category 2: Automation & Background Scheduling (Section 10)
            item {
                AutomationSettingsCard(
                    isAutoBackupOnExit = isAutoBackupOnExit,
                    onAutoBackupOnExitChange = onAutoBackupOnExitChange,
                    isCheckRemoteOnLaunch = isCheckRemoteOnLaunch,
                    onCheckRemoteOnLaunchChange = onCheckRemoteOnLaunchChange,
                    periodicIntervalMinutes = periodicIntervalMinutes,
                    onPeriodicIntervalChange = onPeriodicIntervalChange,
                    isDailyScheduledSync = isDailyScheduledSync,
                    onDailyScheduledSyncChange = onDailyScheduledSyncChange,
                    dailyHour = dailyHour,
                    dailyMinute = dailyMinute,
                    onTimePickerClick = onTimePickerClick,
                    isWifiOnly = isWifiOnly,
                    onWifiOnlyChange = onWifiOnlyChange,
                    concurrency = concurrency,
                    onConcurrencyChange = onConcurrencyChange,
                    isBatteryOptimizationsIgnored = isBatteryOptimizationsIgnored,
                    onRequestIgnoreBatteryOptimization = onRequestIgnoreBatteryOptimization,
                    onOpenDontKillMyApp = onOpenDontKillMyApp
                )
            }

            // Category 3: Exclusion & Sanitization Pipeline (Section 3.3)
            item {
                ExclusionFiltersSettingsCard(
                    filter = exclusionFilter,
                    onFilterUpdated = onFilterUpdated,
                    onConfigure = onConfigureFilters
                )
            }

            // Category 4: Device Identity & Isolated Configuration Domain (Section 3.1)
            item {
                DeviceIdentitySettingsCard(
                    deviceName = deviceName,
                    deviceId = deviceId,
                    onRenameDevice = onRenameDevice
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SafetyAndDeletionCard(
    remotePolicy: RemoteDeletionPolicy,
    onRemotePolicySelected: (RemoteDeletionPolicy) -> Unit,
    localPolicy: LocalDeletionPolicy,
    onLocalPolicySelected: (LocalDeletionPolicy) -> Unit,
    maxDeletionCount: Int,
    onMaxDeletionCountChange: (Int) -> Unit,
    maxDeletionPercentage: Int,
    onMaxDeletionPercentageChange: (Int) -> Unit
) {
    var remoteExpanded by remember { mutableStateOf(false) }
    var localExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Deletion Safety & Safeguards",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Configure deletion propagation and mass-erasure protection",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Remote Deletion Policy
            Text(
                "When note is deleted locally:",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(4.dp))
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
                    modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth()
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
                                onRemotePolicySelected(policy)
                                remoteExpanded = false
                            }
                        )
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            // Local Deletion Policy
            Text(
                "When note is deleted remotely:",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(4.dp))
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
                    modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth()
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
                                onLocalPolicySelected(policy)
                                localExpanded = false
                            }
                        )
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            // Circuit Breaker Thresholds
            Text(
                "Mass-Deletion Circuit Breaker",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Pauses synchronization if candidate deletions exceed either threshold:",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Max Files Threshold: $maxDeletionCount files",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
            }
            Slider(
                value = maxDeletionCount.toFloat(),
                onValueChange = { onMaxDeletionCountChange(it.toInt()) },
                valueRange = 1f..25f,
                steps = 23,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Max Repository Percentage: $maxDeletionPercentage%",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
            }
            Slider(
                value = maxDeletionPercentage.toFloat(),
                onValueChange = { onMaxDeletionPercentageChange(it.toInt()) },
                valueRange = 5f..50f,
                steps = 8,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AutomationSettingsCard(
    isAutoBackupOnExit: Boolean,
    onAutoBackupOnExitChange: (Boolean) -> Unit,
    isCheckRemoteOnLaunch: Boolean,
    onCheckRemoteOnLaunchChange: (Boolean) -> Unit,
    periodicIntervalMinutes: Int,
    onPeriodicIntervalChange: (Int) -> Unit,
    isDailyScheduledSync: Boolean,
    onDailyScheduledSyncChange: (Boolean) -> Unit,
    dailyHour: Int,
    dailyMinute: Int,
    onTimePickerClick: () -> Unit,
    isWifiOnly: Boolean,
    onWifiOnlyChange: (Boolean) -> Unit,
    concurrency: Int,
    onConcurrencyChange: (Int) -> Unit,
    isBatteryOptimizationsIgnored: Boolean,
    onRequestIgnoreBatteryOptimization: () -> Unit,
    onOpenDontKillMyApp: () -> Unit
) {
    var isFrequencyDropdownExpanded by remember { mutableStateOf(false) }
    val timeFormatted = FormatUtils.formatTime(dailyHour, dailyMinute)

    val intervalOptions = listOf(
        0 to "Manual Only",
        5 to "Every 5 Minutes",
        15 to "Every 15 Minutes",
        30 to "Every 30 Minutes",
        60 to "Every 1 Hour",
        1440 to "Once Daily"
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Automation & Scheduling",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Background synchronization rules and network constraints",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Check on launch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Check for Remote Updates on Launch", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Pulls cloud changes automatically shortly after opening app",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = isCheckRemoteOnLaunch, onCheckedChange = onCheckRemoteOnLaunchChange)
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            // Periodic sync interval
            Column {
                Text("Background Periodic Sync", fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(4.dp))
                ExposedDropdownMenuBox(
                    expanded = isFrequencyDropdownExpanded,
                    onExpandedChange = { isFrequencyDropdownExpanded = !isFrequencyDropdownExpanded }
                ) {
                    val currentLabel = intervalOptions.firstOrNull { it.first == periodicIntervalMinutes }?.second
                        ?: "Every 15 Minutes"
                    OutlinedTextField(
                        value = currentLabel,
                        onValueChange = {},
                        readOnly = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isFrequencyDropdownExpanded) },
                        shape = AppMenuDefaults.anchorFieldShape,
                        modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                    )
                    AppExposedDropdownMenu(
                        expanded = isFrequencyDropdownExpanded,
                        onDismissRequest = { isFrequencyDropdownExpanded = false }
                    ) {
                        intervalOptions.forEach { (mins, label) ->
                            AppDropdownMenuItem(
                                text = { Text(label) },
                                selected = periodicIntervalMinutes == mins,
                                onClick = {
                                    onPeriodicIntervalChange(mins)
                                    isFrequencyDropdownExpanded = false
                                }
                            )
                        }
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            // Auto-backup on exit
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto-Sync on App Close", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Queues a clean sync whenever Aournal++ is closed",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = isAutoBackupOnExit, onCheckedChange = onAutoBackupOnExitChange)
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            // Daily Scheduled Sync
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Daily Scheduled Sync", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Runs once every 24 hours at $timeFormatted",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isDailyScheduledSync) {
                        IconButton(onClick = onTimePickerClick) {
                            Icon(Icons.Default.Schedule, contentDescription = "Edit Time")
                        }
                    }
                    Switch(checked = isDailyScheduledSync, onCheckedChange = onDailyScheduledSyncChange)
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            // Wi-Fi Only
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Sync on Wi-Fi Only", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Avoids using mobile or metered data connections",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = isWifiOnly, onCheckedChange = onWifiOnlyChange)
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            // Concurrency
            Column {
                Text("Concurrent Worker Threads: $concurrency", fontWeight = FontWeight.SemiBold)
                Slider(
                    value = concurrency.toFloat(),
                    onValueChange = { onConcurrencyChange(it.toInt()) },
                    valueRange = 1f..4f,
                    steps = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            // Battery Optimization & OEM Background Protection
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Battery Optimization", fontWeight = FontWeight.SemiBold)
                    Text(
                        text = if (isBatteryOptimizationsIgnored) {
                            "Unrestricted — Android will not restrict background backups"
                        } else {
                            "Optimized — Android will block socket network/sync while idle in background"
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
                    Button(
                        onClick = onRequestIgnoreBatteryOptimization,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Unrestrict")
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onOpenDontKillMyApp,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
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
}

@Composable
private fun ExclusionFiltersSettingsCard(
    filter: ExclusionFilterConfig,
    onFilterUpdated: (ExclusionFilterConfig) -> Unit,
    onConfigure: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.FilterList, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            "Filters & Exclusions",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (filter.isWhitelistMode) "Mode: Whitelist (Include only matches)" else "Mode: Blacklist (Exclude matches)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(onClick = onConfigure) {
                    Text("Customize")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Sync Trash Directory (.trash/)", fontWeight = FontWeight.SemiBold)
                    Text(
                        "When enabled, deleted notes in .trash/ are backed up to cloud",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = filter.syncTrash,
                    onCheckedChange = { onFilterUpdated(filter.copy(syncTrash = it)) }
                )
            }
        }
    }
}

@Composable
private fun DeviceIdentitySettingsCard(
    deviceName: String,
    deviceId: String,
    onRenameDevice: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Devices, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            "Device Identity & Isolation",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Preferences isolated under .devices/$deviceId/",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(onClick = onRenameDevice) {
                    Text("Rename")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Device Name: $deviceName",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Stable Device UUID: $deviceId",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
        }
    }
}

