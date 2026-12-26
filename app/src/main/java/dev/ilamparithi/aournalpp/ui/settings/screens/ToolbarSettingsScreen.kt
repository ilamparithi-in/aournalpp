package dev.ilamparithi.aournalpp.ui.settings.screens

import androidx.compose.ui.res.pluralStringResource

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DisplaySettings
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.data.X11Preferences
import dev.ilamparithi.aournalpp.ui.FloatingToolbarBar
import dev.ilamparithi.aournalpp.ui.settings.components.ConnectedButtonItem
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsActionRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsButtonGroupRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsDivider
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsIconBadge
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsIntSliderRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsLazyPage
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsSection
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsSwitchRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsTokens
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsTopAppBar
import dev.ilamparithi.aournalpp.ui.snap.SnapLayoutMode
import dev.ilamparithi.aournalpp.ui.snap.SnapLayoutPreviewIcon
import dev.ilamparithi.aournalpp.ui.snap.WindowSwitcherIcon
import kotlin.math.roundToInt

internal val TOOLBAR_AUTO_COLLAPSE_TIMEOUT_RANGE = 500..60000

internal fun isValidAutoCollapseTimeout(input: String): Boolean {
    val parsed = input.toIntOrNull() ?: return false
    return parsed in TOOLBAR_AUTO_COLLAPSE_TIMEOUT_RANGE
}

/**
 * Floating Toolbar settings screen.
 *
 * Exception per design decision: retains individual item icons inside Toolbar cards
 * (since they visually identify each toolbar button). Every icon-less row inside an icon
 * card sets `reserveIconSpace = true` and uses `SettingsDivider(indented = true)` so all
 * text edges align razor-straight.
 *
 * Uses [SettingsIntSliderRow] (`ExpressiveSlider`) instead of the legacy raw M3 `Slider`.
 * Anchor position editor opens fullscreen via [onNavigateToPositionEditor].
 */
@Composable
fun ToolbarSettingsScreen(
    showTopBar: Boolean = true,
    onNavigateToPositionEditor: () -> Unit,
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val x11Prefs = remember { X11Preferences.getPrefs(context) }

    fun saveBooleanPref(key: String, value: Boolean) {
        x11Prefs.edit().putBoolean(key, value).apply()
        X11Preferences.notifyChanged(context, key)
    }

    fun saveStringPref(key: String, value: String) {
        x11Prefs.edit().putString(key, value).apply()
        X11Preferences.notifyChanged(context, key)
    }

    fun saveIntPref(key: String, value: Int) {
        x11Prefs.edit().putInt(key, value).apply()
        X11Preferences.notifyChanged(context, key)
    }

    var toolbarEnabled by remember { mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_ENABLED, true)) }
    val presetId = x11Prefs.getString(X11Preferences.KEY_TOOLBAR_POSITION_PRESET, "top_center") ?: "top_center"
    val normX = remember { mutableFloatStateOf(x11Prefs.getFloat(X11Preferences.KEY_TOOLBAR_POS_X_RATIO, 0.5f)) }
    val normY = remember { mutableFloatStateOf(x11Prefs.getFloat(X11Preferences.KEY_TOOLBAR_POS_Y_RATIO, 0.0f)) }

    var startCollapsed by remember { mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_START_COLLAPSED, false)) }
    var alwaysShowFileName by remember { mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_ALWAYS_SHOW_FILE_NAME, false)) }
    var pinButtonMode by remember { mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_PIN_BUTTON_MODE, true)) }
    var autoCollapseTimeoutMs by remember { mutableIntStateOf(x11Prefs.getInt(X11Preferences.KEY_TOOLBAR_AUTO_COLLAPSE_TIMEOUT_MS, 5000)) }
    var stylusHoverExpands by remember { mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_STYLUS_HOVER_EXPANDS, true)) }

    var showTitle by remember { mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_TITLE, true)) }
    var showBack by remember { mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_BACK, true)) }
    var showClose by remember { mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_CLOSE, true)) }
    var closeButtonBehavior by remember {
        mutableStateOf(
            x11Prefs.getString(X11Preferences.KEY_CLOSE_BUTTON_BEHAVIOR, X11Preferences.CLOSE_BEHAVIOR_FOREGROUND)
                ?: X11Preferences.CLOSE_BEHAVIOR_FOREGROUND
        )
    }
    var showWindowSwitcher by remember { mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_WINDOW_SWITCHER, true)) }
    var showSnapLayouts by remember { mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_SNAP_LAYOUTS, true)) }
    var showNewWindow by remember { mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_NEW_WINDOW, true)) }
    var showKeyboard by remember { mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_KEYBOARD, true)) }
    var showDragHandle by remember { mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_DRAG_HANDLE, true)) }

    // Stylus items (kept on both Toolbar and Input per design decision)
    var showStylusMode by remember { mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_SHOW_STYLUS_CLICK_OVERRIDE, false)) }
    var showTouchStylus by remember { mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_TOUCH_STYLUS, true)) }
    var disableTouchStylusOnStylusHover by remember { mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_DISABLE_TOUCH_STYLUS_ON_STYLUS_HOVER, true)) }
    var rememberFingerAsStylusState by remember { mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_REMEMBER_FINGER_AS_STYLUS_STATE, false)) }

    var showCut by remember { mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_CUT, true)) }
    var showCopy by remember { mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_COPY, true)) }
    var showPaste by remember { mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_PASTE, true)) }
    var showImage by remember { mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_IMAGE, true)) }
    var showSync by remember { mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_SYNC, true)) }

    val totalItems = 14
    val enabledItemsCount = listOf(
        showTitle, showBack, showClose, showWindowSwitcher, showSnapLayouts,
        showKeyboard, showDragHandle, showStylusMode, showTouchStylus,
        showCut, showCopy, showPaste, showImage, showSync
    ).count { it }

    fun setAllItems(enableStylusMode: Boolean) {
        showTitle = true; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_TITLE, true)
        showBack = true; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_BACK, true)
        showClose = true; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_CLOSE, true)
        showWindowSwitcher = true; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_WINDOW_SWITCHER, true)
        showSnapLayouts = true; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_SNAP_LAYOUTS, true)
        showNewWindow = true; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_NEW_WINDOW, true)
        showKeyboard = true; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_KEYBOARD, true)
        showDragHandle = true; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_DRAG_HANDLE, true)
        showStylusMode = enableStylusMode; saveBooleanPref(X11Preferences.KEY_SHOW_STYLUS_CLICK_OVERRIDE, enableStylusMode)
        showTouchStylus = true; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_TOUCH_STYLUS, true)
        showCut = true; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_CUT, true)
        showCopy = true; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_COPY, true)
        showPaste = true; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_PASTE, true)
        showImage = true; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_IMAGE, true)
        showSync = true; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_SYNC, true)
    }

    Scaffold(
        topBar = {
            if (showTopBar) {
                SettingsTopAppBar(
                    title = stringResource(R.string.pref_cat_toolbar),
                    onBack = onBack
                )
            }
        }
    ) { padding ->
        SettingsLazyPage(modifier = Modifier.padding(padding)) {
            item(key = "general") {
                SettingsSection(
                    title = stringResource(R.string.pref_cat_general),
                    icon = Icons.Default.Tune,
                    footer = stringResource(R.string.pref_toolbar_disabled_notice)
                ) {
                    SettingsSwitchRow(
                        headline = stringResource(R.string.pref_toolbar_enable_title),
                        supporting = stringResource(R.string.pref_toolbar_enable_desc),
                        checked = toolbarEnabled,
                        icon = Icons.Default.Tune,
                        onCheckedChange = {
                            toolbarEnabled = it
                            saveBooleanPref(X11Preferences.KEY_TOOLBAR_ENABLED, it)
                        }
                    )
                }
            }

            if (toolbarEnabled) {
                item(key = "placement") {
                    val presetLabel = if (presetId == "custom") {
                        stringResource(
                            R.string.pref_toolbar_anchor_custom,
                            (normX.floatValue * 100).roundToInt(),
                            (normY.floatValue * 100).roundToInt()
                        )
                    } else {
                        when (presetId) {
                            "top_left" -> stringResource(R.string.pref_toolbar_anchor_top_left)
                            "top_right" -> stringResource(R.string.pref_toolbar_anchor_top_right)
                            "bottom_left" -> stringResource(R.string.pref_toolbar_anchor_bottom_left)
                            "bottom_center" -> stringResource(R.string.pref_toolbar_anchor_bottom_center)
                            "bottom_right" -> stringResource(R.string.pref_toolbar_anchor_bottom_right)
                            else -> stringResource(R.string.pref_toolbar_anchor_top_center)
                        }
                    }

                    SettingsSection(
                        title = stringResource(R.string.pref_toolbar_placement_title),
                        icon = Icons.Default.AspectRatio
                    ) {
                        SettingsActionRow(
                            title = stringResource(R.string.pref_toolbar_preset_title),
                            supporting = stringResource(R.string.pref_toolbar_preset_desc, presetLabel),
                            buttonLabel = stringResource(R.string.pref_toolbar_configure),
                            buttonIcon = Icons.Default.AspectRatio,
                            icon = Icons.Default.AspectRatio,
                            onClick = onNavigateToPositionEditor
                        )
                    }
                }

                item(key = "collapse_pin") {
                    SettingsSection(
                        title = stringResource(R.string.pref_toolbar_collapse_title),
                        icon = Icons.Default.PushPin
                    ) {
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_toolbar_start_collapsed),
                            supporting = stringResource(R.string.pref_toolbar_start_collapsed_desc),
                            checked = startCollapsed,
                            reserveIconSpace = true,
                            onCheckedChange = {
                                startCollapsed = it
                                saveBooleanPref(X11Preferences.KEY_TOOLBAR_START_COLLAPSED, it)
                            }
                        )
                        SettingsDivider(indented = true)
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_toolbar_always_show_filename),
                            supporting = stringResource(R.string.pref_toolbar_always_show_filename_desc),
                            checked = alwaysShowFileName,
                            reserveIconSpace = true,
                            onCheckedChange = {
                                alwaysShowFileName = it
                                saveBooleanPref(X11Preferences.KEY_TOOLBAR_ALWAYS_SHOW_FILE_NAME, it)
                            }
                        )
                        SettingsDivider(indented = true)
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_toolbar_pin_mode),
                            supporting = stringResource(R.string.pref_toolbar_pin_mode_desc),
                            checked = pinButtonMode,
                            icon = Icons.Default.PushPin,
                            onCheckedChange = {
                                pinButtonMode = it
                                saveBooleanPref(X11Preferences.KEY_TOOLBAR_PIN_BUTTON_MODE, it)
                            }
                        )
                        AnimatedVisibility(
                            visible = pinButtonMode,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                SettingsDivider(indented = true)
                                SettingsIntSliderRow(
                                    title = stringResource(R.string.pref_toolbar_timeout_title),
                                    supporting = stringResource(R.string.pref_toolbar_timeout_desc),
                                    value = autoCollapseTimeoutMs,
                                    onValueChange = { newMs -> autoCollapseTimeoutMs = newMs },
                                    onValueChangeFinished = {
                                        saveIntPref(X11Preferences.KEY_TOOLBAR_AUTO_COLLAPSE_TIMEOUT_MS, autoCollapseTimeoutMs)
                                    },
                                    valueRange = TOOLBAR_AUTO_COLLAPSE_TIMEOUT_RANGE,
                                    unitSuffix = stringResource(R.string.unit_milliseconds),
                                    limitToastMessage = stringResource(R.string.toast_toolbar_timeout_limit),
                                    defaultValue = 5000,
                                    reserveIconSpace = true,
                                    resetContentDescription = stringResource(R.string.pref_toolbar_timeout_reset_desc)
                                )
                            }
                        }
                        SettingsDivider(indented = true)
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_toolbar_hover_expand),
                            supporting = stringResource(R.string.pref_toolbar_hover_expand_desc),
                            checked = stylusHoverExpands,
                            icon = Icons.Default.Edit,
                            onCheckedChange = {
                                stylusHoverExpands = it
                                saveBooleanPref(X11Preferences.KEY_TOOLBAR_STYLUS_HOVER_EXPANDS, it)
                            }
                        )
                    }
                }

                item(key = "preview_chips") {
                    SettingsSection(
                        title = stringResource(R.string.pref_toolbar_items_title),
                        icon = Icons.Default.Visibility
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = SettingsTokens.RowHorizontalPadding,
                                    vertical = SettingsTokens.RowVerticalPadding
                                ),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Preview",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = pluralStringResource(R.plurals.pref_toolbar_active_items_count, totalItems, enabledItemsCount, totalItems),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(onClick = { setAllItems(enableStylusMode = false) }) {
                                        Text(stringResource(R.string.pref_toolbar_reset_items), style = MaterialTheme.typography.labelSmall)
                                    }
                                    TextButton(onClick = { setAllItems(enableStylusMode = true) }) {
                                        Text(stringResource(R.string.pref_toolbar_enable_all), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }

                            FloatingToolbarPreview(
                                showBack = showBack,
                                showClose = showClose,
                                showWindowSwitcher = showWindowSwitcher,
                                showSnapLayouts = showSnapLayouts,
                                showNewWindow = showNewWindow,
                                showTitle = showTitle,
                                showStylusMode = showStylusMode,
                                showTouchStylus = showTouchStylus,
                                showCut = showCut,
                                showCopy = showCopy,
                                showPaste = showPaste,
                                showImage = showImage,
                                showSync = showSync,
                                showKeyboard = showKeyboard,
                                pinButtonMode = pinButtonMode,
                                showDragHandle = showDragHandle
                            )

                            @OptIn(ExperimentalLayoutApi::class)
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = showTitle,
                                    onClick = { showTitle = !showTitle; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_TITLE, showTitle) },
                                    label = { Text(stringResource(R.string.pref_toolbar_chip_title)) },
                                    leadingIcon = { Icon(Icons.Default.Description, null, Modifier.size(16.dp)) }
                                )
                                FilterChip(
                                    selected = showBack,
                                    onClick = { showBack = !showBack; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_BACK, showBack) },
                                    label = { Text(stringResource(R.string.action_back)) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(16.dp)) }
                                )
                                FilterChip(
                                    selected = showClose,
                                    onClick = { showClose = !showClose; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_CLOSE, showClose) },
                                    label = { Text(stringResource(R.string.action_close)) },
                                    leadingIcon = { Icon(Icons.Default.Close, null, Modifier.size(16.dp)) }
                                )
                                FilterChip(
                                    selected = showWindowSwitcher,
                                    onClick = { showWindowSwitcher = !showWindowSwitcher; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_WINDOW_SWITCHER, showWindowSwitcher) },
                                    label = { Text(stringResource(R.string.pref_toolbar_chip_switcher)) },
                                    leadingIcon = { WindowSwitcherIcon(color = LocalContentColor.current, modifier = Modifier.size(16.dp)) }
                                )
                                FilterChip(
                                    selected = showSnapLayouts,
                                    onClick = { showSnapLayouts = !showSnapLayouts; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_SNAP_LAYOUTS, showSnapLayouts) },
                                    label = { Text(stringResource(R.string.pref_toolbar_chip_snap)) },
                                    leadingIcon = { SnapLayoutPreviewIcon(SnapLayoutMode.SPLIT_TWO, LocalContentColor.current, Modifier.size(16.dp)) }
                                )
                                FilterChip(
                                    selected = showKeyboard,
                                    onClick = { showKeyboard = !showKeyboard; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_KEYBOARD, showKeyboard) },
                                    label = { Text(stringResource(R.string.pref_toolbar_chip_keyboard)) },
                                    leadingIcon = { Icon(Icons.Default.Keyboard, null, Modifier.size(16.dp)) }
                                )
                                FilterChip(
                                    selected = showDragHandle,
                                    onClick = { showDragHandle = !showDragHandle; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_DRAG_HANDLE, showDragHandle) },
                                    label = { Text(stringResource(R.string.pref_toolbar_chip_drag)) },
                                    leadingIcon = { Icon(Icons.Default.DragIndicator, null, Modifier.size(16.dp)) }
                                )
                                FilterChip(
                                    selected = showTouchStylus,
                                    onClick = { showTouchStylus = !showTouchStylus; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_TOUCH_STYLUS, showTouchStylus) },
                                    label = { Text(stringResource(R.string.pref_toolbar_chip_finger_stylus)) },
                                    leadingIcon = { Icon(Icons.Default.Draw, null, Modifier.size(16.dp)) }
                                )
                                FilterChip(
                                    selected = showStylusMode,
                                    onClick = { showStylusMode = !showStylusMode; saveBooleanPref(X11Preferences.KEY_SHOW_STYLUS_CLICK_OVERRIDE, showStylusMode) },
                                    label = { Text(stringResource(R.string.pref_toolbar_chip_stylus_click)) },
                                    leadingIcon = { Icon(Icons.Default.TouchApp, null, Modifier.size(16.dp)) }
                                )
                                FilterChip(
                                    selected = showCut,
                                    onClick = { showCut = !showCut; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_CUT, showCut) },
                                    label = { Text(stringResource(R.string.pref_toolbar_chip_cut)) },
                                    leadingIcon = { Icon(Icons.Default.ContentCut, null, Modifier.size(16.dp)) }
                                )
                                FilterChip(
                                    selected = showCopy,
                                    onClick = { showCopy = !showCopy; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_COPY, showCopy) },
                                    label = { Text(stringResource(R.string.folder_migration_action_copy)) },
                                    leadingIcon = { Icon(Icons.Default.ContentCopy, null, Modifier.size(16.dp)) }
                                )
                                FilterChip(
                                    selected = showPaste,
                                    onClick = { showPaste = !showPaste; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_PASTE, showPaste) },
                                    label = { Text(stringResource(R.string.pref_toolbar_chip_paste)) },
                                    leadingIcon = { Icon(Icons.Default.ContentPaste, null, Modifier.size(16.dp)) }
                                )
                                FilterChip(
                                    selected = showImage,
                                    onClick = { showImage = !showImage; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_IMAGE, showImage) },
                                    label = { Text(stringResource(R.string.pref_toolbar_chip_image)) },
                                    leadingIcon = { Icon(Icons.Default.Image, null, Modifier.size(16.dp)) }
                                )
                                FilterChip(
                                    selected = showSync,
                                    onClick = { showSync = !showSync; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_SYNC, showSync) },
                                    label = { Text(stringResource(R.string.pref_toolbar_chip_sync)) },
                                    leadingIcon = { Icon(Icons.Default.Sync, null, Modifier.size(16.dp)) }
                                )
                            }
                        }
                    }
                }

                item(key = "window_controls") {
                    SettingsSection(
                        title = stringResource(R.string.pref_toolbar_group_window),
                        icon = Icons.Default.DisplaySettings
                    ) {
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_toolbar_item_title),
                            supporting = stringResource(R.string.pref_toolbar_item_title_desc),
                            checked = showTitle,
                            icon = Icons.Default.Description,
                            onCheckedChange = { showTitle = it; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_TITLE, it) }
                        )
                        SettingsDivider(indented = true)
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_toolbar_item_back),
                            supporting = stringResource(R.string.pref_toolbar_item_back_desc),
                            checked = showBack,
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            onCheckedChange = { showBack = it; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_BACK, it) }
                        )
                        SettingsDivider(indented = true)
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_toolbar_item_close),
                            supporting = stringResource(R.string.pref_toolbar_item_close_desc),
                            checked = showClose,
                            icon = Icons.Default.Close,
                            isDestructive = true,
                            onCheckedChange = { showClose = it; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_CLOSE, it) }
                        )
                        SettingsDivider(indented = true)
                        SettingsButtonGroupRow(
                            title = stringResource(R.string.pref_toolbar_close_action),
                            supporting = if (closeButtonBehavior == X11Preferences.CLOSE_BEHAVIOR_ALL_SEQUENTIAL) {
                                stringResource(R.string.pref_toolbar_close_all_desc)
                            } else {
                                stringResource(R.string.pref_toolbar_close_foreground_desc)
                            },
                            items = listOf(
                                ConnectedButtonItem(X11Preferences.CLOSE_BEHAVIOR_FOREGROUND, stringResource(R.string.pref_toolbar_close_foreground)),
                                ConnectedButtonItem(X11Preferences.CLOSE_BEHAVIOR_ALL_SEQUENTIAL, stringResource(R.string.pref_toolbar_close_all))
                            ),
                            selectedItem = closeButtonBehavior,
                            reserveIconSpace = true,
                            onItemSelected = { value ->
                                closeButtonBehavior = value
                                saveStringPref(X11Preferences.KEY_CLOSE_BUTTON_BEHAVIOR, value)
                            }
                        )
                        SettingsDivider(indented = true)
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_toolbar_item_switcher),
                            supporting = stringResource(R.string.pref_toolbar_item_switcher_desc),
                            checked = showWindowSwitcher,
                            leadingBadge = {
                                SettingsIconBadge(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                                    WindowSwitcherIcon(
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            },
                            onCheckedChange = { showWindowSwitcher = it; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_WINDOW_SWITCHER, it) }
                        )
                        SettingsDivider(indented = true)
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_toolbar_item_snap),
                            supporting = stringResource(R.string.pref_toolbar_item_snap_desc),
                            checked = showSnapLayouts,
                            leadingBadge = {
                                SettingsIconBadge(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                                    SnapLayoutPreviewIcon(
                                        mode = SnapLayoutMode.SPLIT_TWO,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            },
                            onCheckedChange = { showSnapLayouts = it; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_SNAP_LAYOUTS, it) }
                        )
                        SettingsDivider(indented = true)
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_toolbar_item_new_window),
                            supporting = stringResource(R.string.pref_toolbar_item_new_window_desc),
                            checked = showNewWindow,
                            icon = Icons.AutoMirrored.Filled.NoteAdd,
                            onCheckedChange = { showNewWindow = it; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_NEW_WINDOW, it) }
                        )
                        SettingsDivider(indented = true)
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_toolbar_item_keyboard),
                            supporting = stringResource(R.string.pref_toolbar_item_keyboard_desc),
                            checked = showKeyboard,
                            icon = Icons.Default.Keyboard,
                            onCheckedChange = { showKeyboard = it; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_KEYBOARD, it) }
                        )
                        SettingsDivider(indented = true)
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_toolbar_item_drag),
                            supporting = stringResource(R.string.pref_toolbar_item_drag_desc),
                            checked = showDragHandle,
                            icon = Icons.Default.DragIndicator,
                            onCheckedChange = { showDragHandle = it; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_DRAG_HANDLE, it) }
                        )
                    }
                }

                item(key = "stylus_controls") {
                    SettingsSection(
                        title = stringResource(R.string.pref_toolbar_group_stylus),
                        icon = Icons.Default.Draw
                    ) {
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_toolbar_item_stylus_click),
                            supporting = stringResource(R.string.pref_toolbar_item_stylus_click_desc),
                            checked = showStylusMode,
                            leadingBadge = {
                                SettingsIconBadge(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.alpha(if (showStylusMode) 1f else 0.5f)
                                ) {
                                    Text(
                                        text = "LMR",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = androidx.compose.ui.unit.TextUnit(10f, androidx.compose.ui.unit.TextUnitType.Sp)
                                        ),
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            },
                            onCheckedChange = { showStylusMode = it; saveBooleanPref(X11Preferences.KEY_SHOW_STYLUS_CLICK_OVERRIDE, it) }
                        )
                        SettingsDivider(indented = true)
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_toolbar_item_touch_stylus),
                            supporting = stringResource(R.string.pref_toolbar_item_touch_stylus_desc),
                            checked = showTouchStylus,
                            icon = Icons.Default.Draw,
                            onCheckedChange = { showTouchStylus = it; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_TOUCH_STYLUS, it) }
                        )
                        SettingsDivider(indented = true)
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_input_disable_touch_hover),
                            supporting = stringResource(R.string.pref_toolbar_item_disable_touch_on_hover_desc),
                            checked = disableTouchStylusOnStylusHover,
                            reserveIconSpace = true,
                            onCheckedChange = {
                                disableTouchStylusOnStylusHover = it
                                saveBooleanPref(X11Preferences.KEY_DISABLE_TOUCH_STYLUS_ON_STYLUS_HOVER, it)
                            }
                        )
                        SettingsDivider(indented = true)
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_input_remember_finger_state),
                            supporting = stringResource(R.string.pref_toolbar_item_remember_finger_state_desc),
                            checked = rememberFingerAsStylusState,
                            reserveIconSpace = true,
                            onCheckedChange = {
                                rememberFingerAsStylusState = it
                                saveBooleanPref(X11Preferences.KEY_REMEMBER_FINGER_AS_STYLUS_STATE, it)
                            }
                        )
                    }
                }

                item(key = "tools_clipboard") {
                    SettingsSection(
                        title = stringResource(R.string.pref_toolbar_group_tools),
                        icon = Icons.Default.ContentCopy
                    ) {
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_toolbar_item_cut),
                            supporting = stringResource(R.string.pref_toolbar_item_cut_desc),
                            checked = showCut,
                            icon = Icons.Default.ContentCut,
                            onCheckedChange = { showCut = it; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_CUT, it) }
                        )
                        SettingsDivider(indented = true)
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_toolbar_item_copy),
                            supporting = stringResource(R.string.pref_toolbar_item_copy_desc),
                            checked = showCopy,
                            icon = Icons.Default.ContentCopy,
                            onCheckedChange = { showCopy = it; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_COPY, it) }
                        )
                        SettingsDivider(indented = true)
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_toolbar_item_paste),
                            supporting = stringResource(R.string.pref_toolbar_item_paste_desc),
                            checked = showPaste,
                            icon = Icons.Default.ContentPaste,
                            onCheckedChange = { showPaste = it; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_PASTE, it) }
                        )
                        SettingsDivider(indented = true)
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_toolbar_item_image),
                            supporting = stringResource(R.string.pref_toolbar_item_image_desc),
                            checked = showImage,
                            icon = Icons.Default.Image,
                            onCheckedChange = { showImage = it; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_IMAGE, it) }
                        )
                        SettingsDivider(indented = true)
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_toolbar_item_sync),
                            supporting = stringResource(R.string.pref_toolbar_item_sync_desc),
                            checked = showSync,
                            icon = Icons.Default.Sync,
                            onCheckedChange = { showSync = it; saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_SYNC, it) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingToolbarPreview(
    showBack: Boolean,
    showClose: Boolean,
    showWindowSwitcher: Boolean,
    showSnapLayouts: Boolean,
    showNewWindow: Boolean,
    showTitle: Boolean,
    showStylusMode: Boolean,
    showTouchStylus: Boolean,
    showCut: Boolean,
    showCopy: Boolean,
    showPaste: Boolean,
    showImage: Boolean,
    showSync: Boolean,
    showKeyboard: Boolean,
    pinButtonMode: Boolean,
    showDragHandle: Boolean
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.35f))
            .padding(horizontal = 8.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        FloatingToolbarBar(
            showBack = showBack,
            showClose = showClose,
            showWindowSwitcher = showWindowSwitcher,
            showSnapLayouts = showSnapLayouts,
            showNewWindow = showNewWindow,
            showTitle = showTitle,
            showStylusClickOverride = showStylusMode,
            showTouchStylus = showTouchStylus,
            showCut = showCut,
            showCopy = showCopy,
            showPaste = showPaste,
            showImage = showImage,
            showSync = showSync,
            showKeyboard = showKeyboard,
            pinButtonMode = pinButtonMode,
            showDragHandle = showDragHandle
        )
    }
}
