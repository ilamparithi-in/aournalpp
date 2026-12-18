package dev.ilamparithi.aournalpp.ui.cloud

import androidx.compose.runtime.Composable
import dev.ilamparithi.aournalpp.ui.settings.screens.CloudBackupSettingsScreen

/**
 * Cloud Settings Subpage.
 * Delegates to the unified Material 3 Expressive [CloudBackupSettingsScreen]
 * which resides under the Settings section "Cloud Backup & Sync".
 */
@Composable
fun CloudSettingsSubpage(
    onNavigateBack: () -> Unit
) {
    CloudBackupSettingsScreen(
        showTopBar = true,
        onBack = onNavigateBack
    )
}
