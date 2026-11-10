package dev.ilamparithi.aournalpp.ui.cloud

import androidx.compose.runtime.Composable
import dev.ilamparithi.aournalpp.backup.model.ExclusionFilterConfig
import dev.ilamparithi.aournalpp.backup.model.LocalDeletionPolicy
import dev.ilamparithi.aournalpp.backup.model.RemoteDeletionPolicy
import dev.ilamparithi.aournalpp.ui.settings.screens.CloudBackupSettingsScreen

/**
 * Cloud Settings Subpage.
 * Delegates to the unified Material 3 Expressive [CloudBackupSettingsScreen]
 * which resides under the Settings section "Cloud Backup & Sync".
 */
@Composable
fun CloudSettingsSubpage(
    onNavigateBack: () -> Unit,
    selectedRemotePolicy: RemoteDeletionPolicy = RemoteDeletionPolicy.MOVE_TO_REMOTE_TRASH,
    onRemotePolicySelected: (RemoteDeletionPolicy) -> Unit = {},
    selectedLocalPolicy: LocalDeletionPolicy = LocalDeletionPolicy.MOVE_TO_LOCAL_TRASH,
    onLocalPolicySelected: (LocalDeletionPolicy) -> Unit = {},
    maxDeletionCount: Int = 10,
    onMaxDeletionCountChange: (Int) -> Unit = {},
    maxDeletionPercentage: Int = 20,
    onMaxDeletionPercentageChange: (Int) -> Unit = {},
    isAutoBackupOnExit: Boolean = false,
    onAutoBackupOnExitChange: (Boolean) -> Unit = {},
    isCheckRemoteOnLaunch: Boolean = true,
    onCheckRemoteOnLaunchChange: (Boolean) -> Unit = {},
    periodicIntervalMinutes: Int = 15,
    onPeriodicIntervalChange: (Int) -> Unit = {},
    isDailyScheduledSync: Boolean = false,
    onDailyScheduledSyncChange: (Boolean) -> Unit = {},
    dailyHour: Int = 2,
    dailyMinute: Int = 0,
    onTimePickerClick: () -> Unit = {},
    isWifiOnly: Boolean = true,
    onWifiOnlyChange: (Boolean) -> Unit = {},
    concurrency: Int = 2,
    onConcurrencyChange: (Int) -> Unit = {},
    isBatteryOptimizationsIgnored: Boolean = true,
    onRequestIgnoreBatteryOptimization: () -> Unit = {},
    onOpenDontKillMyApp: () -> Unit = {},
    exclusionFilter: ExclusionFilterConfig = ExclusionFilterConfig.DEFAULT,
    onFilterUpdated: (ExclusionFilterConfig) -> Unit = {},
    onConfigureFilters: () -> Unit = {},
    deviceName: String = "",
    deviceId: String = "",
    onRenameDevice: () -> Unit = {}
) {
    CloudBackupSettingsScreen(
        showTopBar = true,
        onBack = onNavigateBack
    )
}
