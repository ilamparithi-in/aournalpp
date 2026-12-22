package dev.ilamparithi.aournalpp.ui.settings

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DisplaySettings
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.ui.graphics.vector.ImageVector
import dev.ilamparithi.aournalpp.R

/**
 * Top-level settings categories for the 2-Pane Adaptive Settings Scaffold.
 */
enum class SettingsCategory(
    @param:StringRes val titleRes: Int,
    @param:StringRes val descriptionRes: Int,
    val icon: ImageVector
) {
    FILES_STORAGE(
        titleRes = R.string.pref_cat_files_storage,
        descriptionRes = R.string.pref_cat_files_storage_desc,
        icon = Icons.Default.Folder
    ),
    CLOUD_BACKUP_SYNC(
        titleRes = R.string.pref_cat_cloud_backup_sync,
        descriptionRes = R.string.pref_cat_cloud_backup_sync_desc,
        icon = Icons.Default.CloudSync
    ),
    APPEARANCE_CANVAS(
        titleRes = R.string.pref_cat_appearance_canvas,
        descriptionRes = R.string.pref_cat_appearance_canvas_desc,
        icon = Icons.Default.Palette
    ),
    TOOLBAR(
        titleRes = R.string.pref_cat_toolbar,
        descriptionRes = R.string.pref_cat_toolbar_desc,
        icon = Icons.Default.Tune
    ),
    INPUT_STYLUS(
        titleRes = R.string.pref_cat_input_stylus,
        descriptionRes = R.string.pref_cat_input_stylus_desc,
        icon = Icons.Default.TouchApp
    ),
    DISPLAY_KEYBOARD(
        titleRes = R.string.pref_cat_display_keyboard,
        descriptionRes = R.string.pref_cat_display_keyboard_desc,
        icon = Icons.Default.DisplaySettings
    ),
    SYSTEM_MAINTENANCE(
        titleRes = R.string.pref_cat_system_maintenance,
        descriptionRes = R.string.pref_cat_system_maintenance_desc,
        icon = Icons.Default.Settings
    ),
    ABOUT(
        titleRes = R.string.pref_cat_about,
        descriptionRes = R.string.pref_cat_about_desc,
        icon = Icons.Default.Info
    )
}
