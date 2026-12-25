package dev.ilamparithi.aournalpp.ui.settings.screens

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsIconBadge
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.produceState
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import dev.ilamparithi.aournalpp.ui.settings.components.ConnectedButtonGroup
import dev.ilamparithi.aournalpp.ui.settings.components.ConnectedButtonItem
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsSwitchListItem
import dev.ilamparithi.aournalpp.utils.a11yHeading
import dev.ilamparithi.aournalpp.utils.minTouchTarget
import kotlinx.coroutines.launch

/**
 * Section 2: Appearance & Canvas settings screen.
 * Provides localized Material 3 Expressive controls for:
 * 1. Android App UI Theme (System / Light / Dark)
 * 2. Xournal++ GTK Canvas Theme (System / Adwaita Light / Adwaita Dark)
 * 3. Canvas Backdrop & Wallpaper (System / Custom / Theme)
 * 4. Motion & Animations (Reduce Animations switch)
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

    // 1. Android App Theme State
    var appThemePref by remember {
        mutableStateOf(generalPrefs.getString(LinuxEnvironment.PREF_KEY_APP_THEME, "system") ?: "system")
    }

    // 1b. Folder Accent Colors State
    var folderAccentThemingPref by remember {
        mutableStateOf(AppPreferences.isFolderAccentThemingEnabled(generalPrefs))
    }
    var folderPaletteStylePref by remember {
        mutableStateOf(AppPreferences.getFolderPaletteStyleKey(generalPrefs))
    }

    // 2. GTK Canvas Theme State
    var gtkThemePref by remember {
        mutableStateOf(generalPrefs.getString(LinuxEnvironment.PREF_KEY_GTK_THEME, "system") ?: "system")
    }

    // 3. Canvas Wallpaper Mode State
    var wallpaperModePref by remember {
        mutableStateOf(WallpaperHelper.getWallpaperMode(context))
    }
    var customWallpaperVersion by remember { mutableIntStateOf(0) }

    // 4. Reduce Animations State
    var reduceAnimationsPref by remember {
        mutableStateOf(generalPrefs.getBoolean(LinuxEnvironment.PREF_KEY_REDUCE_ANIMATIONS, false))
    }

    // 5. Thumbnail & Preview Page Mode State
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
        snackbarHost = { dev.ilamparithi.aournalpp.ui.common.AppSnackbarHost(snackbarHostState) },
        topBar = {
            if (showTopBar) {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.pref_cat_appearance_canvas),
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
            // 1. Android App Theme Group
            // =================================================================
            Text(
                text = stringResource(R.string.pref_app_theme_title),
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
                            imageVector = Icons.Default.Palette,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.pref_app_theme_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.pref_app_theme_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    val appThemeButtons = listOf(
                        ConnectedButtonItem("system", stringResource(R.string.pref_theme_system)),
                        ConnectedButtonItem("light", stringResource(R.string.pref_theme_light)),
                        ConnectedButtonItem("dark", stringResource(R.string.pref_theme_dark))
                    )
                    ConnectedButtonGroup(
                        items = appThemeButtons,
                        selectedItem = appThemePref,
                        onItemSelected = { value ->
                            appThemePref = value
                            saveStringPref(LinuxEnvironment.PREF_KEY_APP_THEME, value)
                        },
                        showCheckmark = true
                    )

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )

                    SettingsSwitchListItem(
                        headline = stringResource(R.string.pref_folder_accent_theming_title),
                        supporting = stringResource(R.string.pref_folder_accent_theming_desc),
                        checked = folderAccentThemingPref,
                        shape = RoundedCornerShape(16.dp),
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
                            dev.ilamparithi.aournalpp.ui.theme.FolderPaletteStyle.fromPrefValue(folderPaletteStylePref)
                        }
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.pref_folder_palette_style_title),
                                style = MaterialTheme.typography.titleSmall,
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
                                dev.ilamparithi.aournalpp.ui.theme.FolderPaletteStyle.entries.forEach { option ->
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
                                    dev.ilamparithi.aournalpp.ui.theme.FolderAccentTheme(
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

            // =================================================================
            // 2. Xournal++ GTK Canvas Theme Group
            // =================================================================
            Text(
                text = stringResource(R.string.pref_gtk_theme_title),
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
                            imageVector = Icons.Default.Brush,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            iconTint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.pref_gtk_theme_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.pref_gtk_theme_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    val gtkThemeButtons = listOf(
                        ConnectedButtonItem("system", stringResource(R.string.pref_theme_system)),
                        ConnectedButtonItem("light", stringResource(R.string.pref_gtk_theme_adwaita_light)),
                        ConnectedButtonItem("dark", stringResource(R.string.pref_gtk_theme_adwaita_dark))
                    )
                    ConnectedButtonGroup(
                        items = gtkThemeButtons,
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
                        },
                        showCheckmark = true
                    )
                }
            }

            // =================================================================
            // 3. Canvas Backdrop & Wallpaper Group
            // =================================================================
            Text(
                text = stringResource(R.string.pref_wallpaper_title),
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
                            imageVector = Icons.Default.Wallpaper,
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            iconTint = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.pref_wallpaper_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.pref_wallpaper_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    val wallpaperButtons = listOf(
                        ConnectedButtonItem(WallpaperHelper.MODE_SYSTEM, stringResource(R.string.pref_theme_system)),
                        ConnectedButtonItem(WallpaperHelper.MODE_CUSTOM, stringResource(R.string.pref_wallpaper_custom)),
                        ConnectedButtonItem(WallpaperHelper.MODE_THEME, stringResource(R.string.pref_wallpaper_theme))
                    )
                    ConnectedButtonGroup(
                        items = wallpaperButtons,
                        selectedItem = wallpaperModePref,
                        onItemSelected = { value ->
                            scope.launch {
                                val customExists = if (value == WallpaperHelper.MODE_CUSTOM) {
                                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        WallpaperHelper.getCustomWallpaperFile(context).exists()
                                    }
                                } else {
                                    true
                                }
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
                        },
                        showCheckmark = true
                    )

                    if (wallpaperModePref == WallpaperHelper.MODE_CUSTOM) {
                        val customFileExists by produceState(initialValue = false, customWallpaperVersion) {
                            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                WallpaperHelper.getCustomWallpaperFile(context).exists()
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { wallpaperPickerLauncher.launch("image/*") },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(imageVector = Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(if (customFileExists) R.string.pref_wallpaper_change_image else R.string.pref_wallpaper_select_image),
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
                                    Icon(imageVector = Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.pref_wallpaper_reset))
                                }
                            }
                        }
                    }
                }
            }

            // =================================================================
            // 4. Motion & Animations Group (Reverted to Reduce Animations switch)
            // =================================================================
            Text(
                text = stringResource(R.string.pref_motion_title),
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
                    SettingsSwitchListItem(
                        headline = stringResource(R.string.pref_reduce_animations_title),
                        supporting = stringResource(R.string.pref_reduce_animations_desc),
                        checked = reduceAnimationsPref,
                        shape = RoundedCornerShape(24.dp),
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

            // =================================================================
            // 4b. Previews & Thumbnails Page Group
            // =================================================================
            Text(
                text = stringResource(R.string.pref_thumbnail_page_title),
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
                            imageVector = Icons.Default.Image,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.pref_thumbnail_page_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.pref_thumbnail_page_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    val pageModeButtons = listOf(
                        ConnectedButtonItem(AppPreferences.THUMBNAIL_PAGE_FIRST, stringResource(R.string.pref_thumbnail_page_first)),
                        ConnectedButtonItem(AppPreferences.THUMBNAIL_PAGE_LAST, stringResource(R.string.pref_thumbnail_page_last))
                    )
                    ConnectedButtonGroup(
                        items = pageModeButtons,
                        selectedItem = thumbnailPageModePref,
                        onItemSelected = { value ->
                            thumbnailPageModePref = value
                            saveStringPref(AppPreferences.PREF_THUMBNAIL_PAGE_MODE, value)
                            dev.ilamparithi.aournalpp.utils.ThumbnailManager.setShowLastPage(
                                AppPreferences.isLastPageMode(value)
                            )
                            val label = context.getString(
                                if (AppPreferences.isLastPageMode(value)) R.string.pref_thumbnail_page_last
                                else R.string.pref_thumbnail_page_first
                            ).lowercase()
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    context.getString(R.string.msg_thumbnail_page_updated, label)
                                )
                            }
                        },
                        showCheckmark = true
                    )
                }
            }

            // =================================================================
            // 5. Xournal++ Preferences Group
            // =================================================================
            Text(
                text = stringResource(R.string.pref_cat_xournal_prefs),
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
                    // Item 1: Configuration File Inspector
                    AppearanceActionRow(
                        icon = Icons.Default.Code,
                        title = stringResource(R.string.pref_inspect_settings_title),
                        description = stringResource(R.string.pref_inspect_settings_desc),
                        onClick = { showConfigViewerDialog = true }
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )

                    // Item 2: Open Xournal++ Preferences Page
                    AppearanceActionRow(
                        icon = Icons.Default.Tune,
                        title = stringResource(R.string.pref_native_gtk_prefs_title),
                        description = stringResource(R.string.pref_native_gtk_prefs_desc),
                        onClick = {
                            val intent = Intent(context, CanvasActivity::class.java).apply {
                                putExtra(CanvasActivity.EXTRA_OPEN_PREFERENCES, true)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        }
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )

                    // Footnote: Workspace Autoload Safeguard Message
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.pref_autoload_safeguard_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

/**
 * Reusable setting row for Appearance & Canvas subpage actions.
 */
@Composable
private fun AppearanceActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .semantics { role = Role.Button }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIconBadge(icon = icon)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

