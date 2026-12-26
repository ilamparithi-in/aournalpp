package dev.ilamparithi.aournalpp.ui.settings.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.ilamparithi.aournalpp.CanvasActivity
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.data.AppPreferences
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import dev.ilamparithi.aournalpp.runtime.WallpaperHelper
import dev.ilamparithi.aournalpp.runtime.XournalConfigManager
import dev.ilamparithi.aournalpp.ui.ConfigViewerDialog
import dev.ilamparithi.aournalpp.ui.common.AppSnackbarHost
import dev.ilamparithi.aournalpp.ui.settings.components.ConnectedButtonItem
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsButtonGroupRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsDivider
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsLazyPage
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsNavRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsSection
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsSwitchRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsTokens
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsTopAppBar
import dev.ilamparithi.aournalpp.ui.theme.FolderAccentTheme
import dev.ilamparithi.aournalpp.ui.theme.FolderPaletteStyle
import dev.ilamparithi.aournalpp.utils.ThumbnailManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Appearance & Canvas settings screen.
 * Refactored onto the unified Material 3 Expressive design system with section-header icons
 * (eliminating redundant double section/card headers) and lazy scrolling.
 */
@Composable
fun AppearanceCanvasSettingsScreen(
    showTopBar: Boolean = true,
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val generalPrefs = remember { AppPreferences.getGeneralPrefs(context) }
    val env = remember { LinuxEnvironment(context) }
    val configManager = remember { XournalConfigManager(env) }
    var showConfigViewerDialog by remember { mutableStateOf(false) }

    fun saveStringPref(key: String, value: String) {
        generalPrefs.edit().putString(key, value).apply()
        AppPreferences.notifyChanged(context, key)
    }

    fun saveBooleanPref(key: String, value: Boolean) {
        generalPrefs.edit().putBoolean(key, value).apply()
        AppPreferences.notifyChanged(context, key)
    }

    var appThemePref by remember {
        mutableStateOf(generalPrefs.getString(LinuxEnvironment.PREF_KEY_APP_THEME, "system") ?: "system")
    }
    var folderAccentThemingPref by remember {
        mutableStateOf(AppPreferences.isFolderAccentThemingEnabled(generalPrefs))
    }
    var folderPaletteStylePref by remember {
        mutableStateOf(AppPreferences.getFolderPaletteStyleKey(generalPrefs))
    }
    var gtkThemePref by remember {
        mutableStateOf(generalPrefs.getString(LinuxEnvironment.PREF_KEY_GTK_THEME, "system") ?: "system")
    }
    var wallpaperModePref by remember {
        mutableStateOf(WallpaperHelper.getWallpaperMode(context))
    }
    var customWallpaperVersion by remember { mutableIntStateOf(0) }
    var reduceAnimationsPref by remember {
        mutableStateOf(generalPrefs.getBoolean(LinuxEnvironment.PREF_KEY_REDUCE_ANIMATIONS, false))
    }
    var thumbnailPageModePref by remember {
        mutableStateOf(AppPreferences.getThumbnailPageMode(generalPrefs))
    }

    val wallpaperPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val res = WallpaperHelper.saveCustomWallpaper(context, uri)
            if (res.isSuccess) {
                wallpaperModePref = WallpaperHelper.MODE_CUSTOM
                saveStringPref(WallpaperHelper.PREF_KEY_WALLPAPER_MODE, WallpaperHelper.MODE_CUSTOM)
                customWallpaperVersion++
                scope.launch {
                    snackbarHostState.showSnackbar(context.getString(R.string.msg_custom_wallpaper_applied))
                }
            } else {
                val errorMsg = res.exceptionOrNull()?.message ?: ""
                scope.launch {
                    snackbarHostState.showSnackbar(context.getString(R.string.msg_wallpaper_error, errorMsg))
                }
            }
        }
    }

    if (showConfigViewerDialog) {
        ConfigViewerDialog(
            configManager = configManager,
            onDismiss = { showConfigViewerDialog = false }
        )
    }

    Scaffold(
        snackbarHost = { AppSnackbarHost(snackbarHostState) },
        topBar = {
            if (showTopBar) {
                SettingsTopAppBar(
                    title = stringResource(R.string.pref_cat_appearance_canvas),
                    onBack = onBack
                )
            }
        }
    ) { padding ->
        SettingsLazyPage(modifier = Modifier.padding(padding)) {
            item(key = "app_theme") {
                SettingsSection(
                    title = stringResource(R.string.pref_app_theme_title),
                    icon = Icons.Default.Palette
                ) {
                    SettingsButtonGroupRow(
                        title = "Theme Mode",
                        supporting = stringResource(R.string.pref_app_theme_desc),
                        items = listOf(
                            ConnectedButtonItem("system", stringResource(R.string.pref_theme_system)),
                            ConnectedButtonItem("light", stringResource(R.string.pref_theme_light)),
                            ConnectedButtonItem("dark", stringResource(R.string.pref_theme_dark))
                        ),
                        selectedItem = appThemePref,
                        onItemSelected = { value ->
                            appThemePref = value
                            saveStringPref(LinuxEnvironment.PREF_KEY_APP_THEME, value)
                        }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        headline = stringResource(R.string.pref_folder_accent_theming_title),
                        supporting = stringResource(R.string.pref_folder_accent_theming_desc),
                        checked = folderAccentThemingPref,
                        onCheckedChange = { isChecked ->
                            folderAccentThemingPref = isChecked
                            saveBooleanPref(AppPreferences.PREF_FOLDER_ACCENT_THEMING, isChecked)
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    context.getString(
                                        if (isChecked) R.string.msg_folder_accent_theming_enabled
                                        else R.string.msg_folder_accent_theming_disabled
                                    )
                                )
                            }
                        }
                    )
                    if (folderAccentThemingPref) {
                        val selectedPaletteStyle = remember(folderPaletteStylePref) {
                            FolderPaletteStyle.fromPrefValue(folderPaletteStylePref)
                        }
                        SettingsDivider()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = SettingsTokens.RowHorizontalPadding,
                                    vertical = SettingsTokens.RowVerticalPadding
                                ),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.pref_folder_palette_style_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.pref_folder_palette_style_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            @OptIn(ExperimentalLayoutApi::class)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FolderPaletteStyle.entries.forEach { option ->
                                    FilterChip(
                                        selected = option == selectedPaletteStyle,
                                        onClick = {
                                            folderPaletteStylePref = option.prefValue
                                            saveStringPref(AppPreferences.PREF_FOLDER_PALETTE_STYLE, option.prefValue)
                                            scope.launch {
                                                snackbarHostState.showSnackbar(
                                                    context.getString(R.string.msg_folder_palette_style_updated, option.label)
                                                )
                                            }
                                        },
                                        label = { Text(option.label) }
                                    )
                                }
                            }
                            @OptIn(ExperimentalLayoutApi::class)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                val samples = listOf(
                                    "#F44336" to "Red",
                                    "#3F51B5" to "Indigo",
                                    "#4CAF50" to "Green",
                                    "#9C27B0" to "Purple",
                                    "#E91E63" to "Pink",
                                    "#FF9800" to "Amber"
                                )
                                samples.forEach { (hex, label) ->
                                    FolderAccentTheme(
                                        colorHex = hex,
                                        enabled = true,
                                        style = selectedPaletteStyle.paletteStyle
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Folder,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "gtk_theme") {
                SettingsSection(
                    title = stringResource(R.string.pref_gtk_theme_title),
                    icon = Icons.Default.Brush
                ) {
                    SettingsButtonGroupRow(
                        title = "Canvas Style",
                        supporting = stringResource(R.string.pref_gtk_theme_desc),
                        items = listOf(
                            ConnectedButtonItem("system", stringResource(R.string.pref_theme_system)),
                            ConnectedButtonItem("light", stringResource(R.string.pref_gtk_theme_adwaita_light)),
                            ConnectedButtonItem("dark", stringResource(R.string.pref_gtk_theme_adwaita_dark))
                        ),
                        selectedItem = gtkThemePref,
                        onItemSelected = { value ->
                            gtkThemePref = value
                            saveStringPref(LinuxEnvironment.PREF_KEY_GTK_THEME, value)
                            env.writeGtkSettings()
                            val displayLabel = when (value) {
                                "light" -> context.getString(R.string.pref_gtk_theme_adwaita_light)
                                "dark" -> context.getString(R.string.pref_gtk_theme_adwaita_dark)
                                else -> context.getString(R.string.pref_theme_system)
                            }
                            scope.launch {
                                snackbarHostState.showSnackbar(context.getString(R.string.msg_gtk_theme_updated, displayLabel))
                            }
                        }
                    )
                }
            }

            item(key = "wallpaper") {
                SettingsSection(
                    title = stringResource(R.string.pref_wallpaper_title),
                    icon = Icons.Default.Wallpaper
                ) {
                    SettingsButtonGroupRow(
                        title = "Backdrop Mode",
                        supporting = stringResource(R.string.pref_wallpaper_desc),
                        items = listOf(
                            ConnectedButtonItem(WallpaperHelper.MODE_SYSTEM, stringResource(R.string.pref_theme_system)),
                            ConnectedButtonItem(WallpaperHelper.MODE_CUSTOM, stringResource(R.string.pref_wallpaper_custom)),
                            ConnectedButtonItem(WallpaperHelper.MODE_THEME, stringResource(R.string.pref_wallpaper_theme))
                        ),
                        selectedItem = wallpaperModePref,
                        onItemSelected = { value ->
                            scope.launch {
                                val customExists = if (value == WallpaperHelper.MODE_CUSTOM) {
                                    withContext(Dispatchers.IO) {
                                        WallpaperHelper.getCustomWallpaperFile(context).exists()
                                    }
                                } else true
                                if (value == WallpaperHelper.MODE_CUSTOM && !customExists) {
                                    wallpaperPickerLauncher.launch("image/*")
                                } else {
                                    wallpaperModePref = value
                                    WallpaperHelper.setWallpaperMode(context, value)
                                    saveStringPref(WallpaperHelper.PREF_KEY_WALLPAPER_MODE, value)
                                    val label = when (value) {
                                        WallpaperHelper.MODE_CUSTOM -> context.getString(R.string.pref_wallpaper_custom_label)
                                        WallpaperHelper.MODE_THEME -> context.getString(R.string.pref_wallpaper_theme_label)
                                        else -> context.getString(R.string.pref_wallpaper_system_label)
                                    }
                                    snackbarHostState.showSnackbar(context.getString(R.string.msg_wallpaper_set, label))
                                }
                            }
                        }
                    )
                    if (wallpaperModePref == WallpaperHelper.MODE_CUSTOM) {
                        val customFileExists by produceState(initialValue = false, customWallpaperVersion) {
                            value = withContext(Dispatchers.IO) {
                                WallpaperHelper.getCustomWallpaperFile(context).exists()
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { wallpaperPickerLauncher.launch("image/*") },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(
                                        if (customFileExists) R.string.pref_wallpaper_change_image
                                        else R.string.pref_wallpaper_select_image
                                    ),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                            if (customFileExists) {
                                TextButton(
                                    onClick = {
                                        WallpaperHelper.clearCustomWallpaper(context)
                                        wallpaperModePref = WallpaperHelper.MODE_SYSTEM
                                        saveStringPref(WallpaperHelper.PREF_KEY_WALLPAPER_MODE, WallpaperHelper.MODE_SYSTEM)
                                        customWallpaperVersion++
                                        scope.launch {
                                            snackbarHostState.showSnackbar(context.getString(R.string.msg_wallpaper_reset))
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.pref_wallpaper_reset))
                                }
                            }
                        }
                    }
                }
            }

            item(key = "motion") {
                SettingsSection(
                    title = stringResource(R.string.pref_motion_title),
                    icon = Icons.Default.Animation
                ) {
                    SettingsSwitchRow(
                        headline = stringResource(R.string.pref_reduce_animations_title),
                        supporting = stringResource(R.string.pref_reduce_animations_desc),
                        checked = reduceAnimationsPref,
                        onCheckedChange = { isChecked ->
                            reduceAnimationsPref = isChecked
                            saveBooleanPref(LinuxEnvironment.PREF_KEY_REDUCE_ANIMATIONS, isChecked)
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    context.getString(
                                        if (isChecked) R.string.msg_reduce_animations_enabled
                                        else R.string.msg_reduce_animations_disabled
                                    )
                                )
                            }
                        }
                    )
                }
            }

            item(key = "thumbnail_page") {
                SettingsSection(
                    title = stringResource(R.string.pref_thumbnail_page_title),
                    icon = Icons.Default.Image
                ) {
                    SettingsButtonGroupRow(
                        title = "Thumbnail Source",
                        supporting = stringResource(R.string.pref_thumbnail_page_desc),
                        items = listOf(
                            ConnectedButtonItem(AppPreferences.THUMBNAIL_PAGE_FIRST, stringResource(R.string.pref_thumbnail_page_first)),
                            ConnectedButtonItem(AppPreferences.THUMBNAIL_PAGE_LAST, stringResource(R.string.pref_thumbnail_page_last))
                        ),
                        selectedItem = thumbnailPageModePref,
                        onItemSelected = { value ->
                            thumbnailPageModePref = value
                            saveStringPref(AppPreferences.PREF_THUMBNAIL_PAGE_MODE, value)
                            ThumbnailManager.setShowLastPage(AppPreferences.isLastPageMode(value))
                            val label = context.getString(
                                if (AppPreferences.isLastPageMode(value)) R.string.pref_thumbnail_page_last
                                else R.string.pref_thumbnail_page_first
                            ).lowercase()
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    context.getString(R.string.msg_thumbnail_page_updated, label)
                                )
                            }
                        }
                    )
                }
            }

            item(key = "xournal_prefs") {
                SettingsSection(
                    title = stringResource(R.string.pref_cat_xournal_prefs),
                    icon = Icons.Default.Tune,
                    footer = stringResource(R.string.pref_autoload_safeguard_desc)
                ) {
                    SettingsNavRow(
                        title = stringResource(R.string.pref_inspect_settings_title),
                        supporting = stringResource(R.string.pref_inspect_settings_desc),
                        onClick = { showConfigViewerDialog = true }
                    )
                    SettingsDivider()
                    SettingsNavRow(
                        title = stringResource(R.string.pref_native_gtk_prefs_title),
                        supporting = stringResource(R.string.pref_native_gtk_prefs_desc),
                        onClick = {
                            val intent = Intent(context, CanvasActivity::class.java).apply {
                                putExtra(CanvasActivity.EXTRA_OPEN_PREFERENCES, true)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        }
                    )
                }
            }
        }
    }
}
