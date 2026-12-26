package dev.ilamparithi.aournalpp.ui.settings

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DisplaySettings
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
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
    val icon: ImageVector,
    val searchKeywords: List<String> = emptyList()
) {
    FILES_STORAGE(
        titleRes = R.string.pref_cat_files_storage,
        descriptionRes = R.string.pref_cat_files_storage_desc,
        icon = Icons.Default.Folder,
        searchKeywords = listOf("folder", "directory", "path", "template", "filename", "pdf", "hidden", "backup", "recovery", "trash", "empty", "notes")
    ),
    CLOUD_BACKUP_SYNC(
        titleRes = R.string.pref_cat_cloud_backup_sync,
        descriptionRes = R.string.pref_cat_cloud_backup_sync_desc,
        icon = Icons.Default.CloudSync,
        searchKeywords = listOf("sync", "cloud", "deletion", "circuit breaker", "schedule", "daily", "wifi", "battery", "filter", "exclusion", "whitelist", "uuid", "device", "threads")
    ),
    APPEARANCE_CANVAS(
        titleRes = R.string.pref_cat_appearance_canvas,
        descriptionRes = R.string.pref_cat_appearance_canvas_desc,
        icon = Icons.Default.Palette,
        searchKeywords = listOf("theme", "dark", "light", "material", "accent", "color", "palette", "gtk", "adwaita", "wallpaper", "backdrop", "animation", "motion", "thumbnail", "preview", "config")
    ),
    TOOLBAR(
        titleRes = R.string.pref_cat_toolbar,
        descriptionRes = R.string.pref_cat_toolbar_desc,
        icon = Icons.Default.Tune,
        searchKeywords = listOf("toolbar", "anchor", "position", "collapse", "pin", "timeout", "hover", "close", "switcher", "snap", "keyboard", "drag", "cut", "copy", "paste", "image", "sync", "lmr")
    ),
    INPUT_STYLUS(
        titleRes = R.string.pref_cat_input_stylus,
        descriptionRes = R.string.pref_cat_input_stylus_desc,
        icon = Icons.Default.TouchApp,
        searchKeywords = listOf("touch", "trackpad", "stylus", "pen", "finger", "hover", "mouse", "pointer", "speed", "rotation", "lenovo", "moto", "barrel", "gesture")
    ),
    AUDIO_RECORDING(
        titleRes = R.string.pref_cat_audio_recording,
        descriptionRes = R.string.pref_cat_audio_recording_desc,
        icon = Icons.Default.Mic,
        searchKeywords = listOf("audio", "mic", "microphone", "headset", "mono", "stereo", "sample rate", "bitrate", "vorbis", "gain", "seek", "recording")
    ),
    DISPLAY_KEYBOARD(
        titleRes = R.string.pref_cat_display_keyboard,
        descriptionRes = R.string.pref_cat_display_keyboard_desc,
        icon = Icons.Default.DisplaySettings,
        searchKeywords = listOf("scale", "gtk", "dpi", "resolution", "native", "scaled", "exact", "custom", "nearest", "bilinear", "filter", "safe area", "cutout", "idle", "timeout", "fullscreen", "orientation", "stretch", "keyboard", "ime", "unicode", "reseed", "triple")
    ),
    SYSTEM_MAINTENANCE(
        titleRes = R.string.pref_cat_system_maintenance,
        descriptionRes = R.string.pref_cat_system_maintenance_desc,
        icon = Icons.Default.Settings,
        searchKeywords = listOf("language", "locale", "translation", "zip", "backup", "restore", "export", "import", "logs", "crash", "diagnostics")
    ),
    ABOUT(
        titleRes = R.string.pref_cat_about,
        descriptionRes = R.string.pref_cat_about_desc,
        icon = Icons.Default.Info,
        searchKeywords = listOf("about", "version", "license", "open source", "gpl", "environment", "bootstrap", "manifest", "packages", "sha")
    )
}
