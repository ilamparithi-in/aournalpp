package dev.ilamparithi.aournalpp.ui.settings.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.data.AppPreferences
import dev.ilamparithi.aournalpp.data.X11Preferences
import dev.ilamparithi.aournalpp.ui.animation.AppAnimatedContent
import dev.ilamparithi.aournalpp.ui.animation.M3Transitions
import dev.ilamparithi.aournalpp.ui.settings.components.ConnectedButtonGroup
import dev.ilamparithi.aournalpp.ui.settings.components.ConnectedButtonItem
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsActionRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsButtonGroupRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsDivider
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsDropdownRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsFloatSliderRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsIntSliderRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsLazyPage
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsSection
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsSwitchRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsTokens
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsTopAppBar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Display & Keyboard Settings Screen.
 * Refactored onto the unified Material 3 Expressive design system with section-header icons,
 * flush-aligned rows, and lazy scrolling. Safe Area Calibration remains a fullscreen modal editor.
 */
@Composable
fun DisplaySettingsScreen(
    showTopBar: Boolean = true,
    onNavigateToSafeAreaEditor: () -> Unit,
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val x11Prefs = remember { X11Preferences.getPrefs(context) }
    val aournalPrefs = remember { AppPreferences.getGeneralPrefs(context) }

    fun saveX11Boolean(key: String, value: Boolean) {
        x11Prefs.edit { putBoolean(key, value) }
        X11Preferences.notifyChanged(context, key)
    }

    fun saveX11String(key: String, value: String) {
        x11Prefs.edit { putString(key, value) }
        X11Preferences.notifyChanged(context, key)
    }

    fun saveX11Int(key: String, value: Int) {
        x11Prefs.edit { putInt(key, value) }
        X11Preferences.notifyChanged(context, key)
    }

    fun saveAournalString(key: String, value: String) {
        aournalPrefs.edit { putString(key, value) }
        AppPreferences.notifyChanged(context, key)
    }

    fun saveAournalBoolean(key: String, value: Boolean) {
        aournalPrefs.edit { putBoolean(key, value) }
        AppPreferences.notifyChanged(context, key)
    }

    var selectedUiScale by remember {
        mutableStateOf(aournalPrefs.getString("pref_ui_scale", "1.0") ?: "1.0")
    }
    var uiScaleFloat by remember {
        mutableFloatStateOf((selectedUiScale.toFloatOrNull() ?: 1.0f).coerceIn(0.5f, 3.0f))
    }

    var resMode by remember {
        mutableStateOf(x11Prefs.getString(X11Preferences.KEY_DISPLAY_RES_MODE, "native") ?: "native")
    }
    var displayScale by remember {
        mutableFloatStateOf(x11Prefs.getInt(X11Preferences.KEY_DISPLAY_SCALE, 100).toFloat())
    }
    var exactRes by remember {
        mutableStateOf(x11Prefs.getString(X11Preferences.KEY_DISPLAY_RES_EXACT, "1280x1024") ?: "1280x1024")
    }
    var customRes by remember {
        mutableStateOf(x11Prefs.getString(X11Preferences.KEY_DISPLAY_RES_CUSTOM, "1280x1024") ?: "1280x1024")
    }
    var filteringMode by remember {
        mutableStateOf(x11Prefs.getString(X11Preferences.KEY_DISPLAY_FILTERING, "nearest") ?: "nearest")
    }
    var exactExpanded by remember { mutableStateOf(false) }

    var adjustRes by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_ADJUST_RESOLUTION, false))
    }
    var displayStretch by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_DISPLAY_STRETCH, false))
    }
    var fullscreenCanvas by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_FULLSCREEN, false))
    }
    var idleTimeout by remember {
        mutableStateOf(x11Prefs.getString(X11Preferences.KEY_SCREEN_IDLE_TIMEOUT, "system") ?: "system")
    }
    var timeoutExpanded by remember { mutableStateOf(false) }

    var autoShowIme by remember {
        mutableStateOf(aournalPrefs.getBoolean("pref_auto_show_ime_on_focus", true))
    }
    var enforceCharBasedInput by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_ENFORCE_CHAR_BASED_INPUT, false))
    }
    var reseedIme by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_RESEED, false))
    }
    var tripleBackForceClose by remember {
        mutableStateOf(aournalPrefs.getBoolean("pref_triple_back_force_close", true))
    }

    Scaffold(
        topBar = {
            if (showTopBar) {
                SettingsTopAppBar(
                    title = stringResource(R.string.pref_cat_display_keyboard),
                    onBack = onBack
                )
            }
        }
    ) { padding ->
        SettingsLazyPage(modifier = Modifier.padding(padding)) {
            item(key = "ui_scale") {
                val scalePresets: List<ConnectedButtonItem<String?>> = listOf(
                    ConnectedButtonItem("1.0", "1.0x"),
                    ConnectedButtonItem("1.25", "1.25x"),
                    ConnectedButtonItem("1.5", "1.5x"),
                    ConnectedButtonItem("1.75", "1.75x"),
                    ConnectedButtonItem("2.0", "2.0x"),
                    ConnectedButtonItem("2.5", "2.5x")
                )
                val matchedPreset = scalePresets.firstOrNull { presetItem ->
                    presetItem.value?.toFloatOrNull()?.let { abs(uiScaleFloat - it) < 0.01f } == true
                }?.value

                SettingsSection(
                    title = stringResource(R.string.pref_display_ui_scale_section),
                    icon = Icons.Default.FormatSize
                ) {
                    SettingsFloatSliderRow(
                        title = stringResource(R.string.pref_display_gtk_scale_title),
                        supporting = stringResource(R.string.pref_display_gtk_scale_desc),
                        value = uiScaleFloat,
                        onValueChange = { newVal ->
                            val rounded = (newVal * 20).roundToInt() / 20f
                            uiScaleFloat = rounded
                            val str = String.format(Locale.US, "%.2f", rounded).trimEnd('0').trimEnd('.')
                            selectedUiScale = if (str.contains('.')) str else "$str.0"
                        },
                        onValueChangeFinished = {
                            saveAournalString("pref_ui_scale", selectedUiScale)
                        },
                        valueRange = 0.5f..3.0f,
                        unitSuffix = "x",
                        decimalPlaces = 2,
                        limitToastMessage = stringResource(R.string.toast_ui_scale_limit),
                        defaultValue = 1.0f,
                        resetContentDescription = stringResource(R.string.pref_ui_scale_reset_desc)
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = SettingsTokens.RowHorizontalPadding,
                                end = SettingsTokens.RowHorizontalPadding,
                                bottom = SettingsTokens.RowVerticalPadding
                            )
                    ) {
                        ConnectedButtonGroup(
                            items = scalePresets,
                            selectedItem = matchedPreset,
                            onItemSelected = { preset ->
                                if (preset != null) {
                                    uiScaleFloat = preset.toFloat()
                                    selectedUiScale = preset
                                    saveAournalString("pref_ui_scale", preset)
                                }
                            },
                            showCheckmark = false,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item(key = "resolution") {
                SettingsSection(
                    title = stringResource(R.string.pref_display_res_mode_section),
                    icon = Icons.Default.AspectRatio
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
                        Column {
                            Text(
                                text = stringResource(R.string.pref_display_res_mode_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.pref_display_res_mode_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            AppAnimatedContent(
                                targetState = resMode,
                                transitionSpec = {
                                    (fadeIn(
                                        tween(
                                            durationMillis = M3Transitions.TOP_LEVEL_ENTER_MS,
                                            delayMillis = M3Transitions.TOP_LEVEL_ENTER_DELAY_MS,
                                            easing = M3Transitions.StandardDecelerateEasing
                                        )
                                    ) + slideInVertically(
                                        tween(M3Transitions.MEDIUM_2_MS, easing = M3Transitions.StandardEasing)
                                    ) { it / 3 }).togetherWith(
                                        fadeOut(
                                            tween(M3Transitions.TOP_LEVEL_EXIT_MS, easing = M3Transitions.StandardAccelerateEasing)
                                        ) + slideOutVertically(
                                            tween(M3Transitions.MEDIUM_2_MS, easing = M3Transitions.StandardEasing)
                                        ) { -it / 3 }
                                    )
                                },
                                label = "ResModeExplanation"
                            ) { mode ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = when (mode) {
                                            "native" -> Icons.Default.HighQuality
                                            "scaled" -> Icons.Default.Speed
                                            "exact" -> Icons.Default.AspectRatio
                                            "custom" -> Icons.Default.Tune
                                            else -> Icons.Default.Info
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = when (mode) {
                                            "native" -> stringResource(R.string.pref_display_res_mode_native_desc)
                                            "scaled" -> stringResource(R.string.pref_display_res_mode_scaled_desc)
                                            "exact" -> stringResource(R.string.pref_display_res_mode_exact_desc)
                                            "custom" -> stringResource(R.string.pref_display_res_mode_custom_desc)
                                            else -> stringResource(R.string.pref_display_res_mode_default_desc)
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        ConnectedButtonGroup(
                            items = listOf(
                                ConnectedButtonItem("native", stringResource(R.string.pref_display_res_native)),
                                ConnectedButtonItem("scaled", stringResource(R.string.pref_display_res_scaled)),
                                ConnectedButtonItem("exact", stringResource(R.string.pref_display_res_exact)),
                                ConnectedButtonItem("custom", stringResource(R.string.pref_display_res_custom))
                            ),
                            selectedItem = resMode,
                            onItemSelected = { value ->
                                resMode = value
                                saveX11String(X11Preferences.KEY_DISPLAY_RES_MODE, value)
                            },
                            showCheckmark = false
                        )
                    }

                    AnimatedVisibility(
                        visible = resMode == "scaled",
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            SettingsDivider()
                            SettingsIntSliderRow(
                                title = stringResource(R.string.pref_display_scale_factor_title),
                                supporting = stringResource(R.string.pref_display_scale_factor_desc),
                                value = displayScale.roundToInt(),
                                onValueChange = { displayScale = it.toFloat() },
                                onValueChangeFinished = {
                                    val rounded = (displayScale / 10).roundToInt() * 10
                                    displayScale = rounded.toFloat()
                                    saveX11Int(X11Preferences.KEY_DISPLAY_SCALE, rounded)
                                },
                                valueRange = 30..300,
                                unitSuffix = stringResource(R.string.unit_percent),
                                limitToastMessage = stringResource(R.string.toast_display_scale_limit),
                                defaultValue = 100,
                                resetContentDescription = stringResource(R.string.pref_display_scale_reset_desc)
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = resMode == "exact",
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        val exactOptions = listOf(
                            "1280x720", "1280x800", "1280x1024", "1366x768",
                            "1600x900", "1600x1200", "1920x1080", "1920x1200",
                            "2048x1536", "2560x1440", "2560x1600", "3840x2160"
                        ).map { it to it }
                        Column(modifier = Modifier.fillMaxWidth()) {
                            SettingsDivider()
                            SettingsDropdownRow(
                                title = stringResource(R.string.pref_display_exact_preset_title),
                                selectedLabel = exactRes,
                                options = exactOptions,
                                expanded = exactExpanded,
                                onExpandedChange = { exactExpanded = it },
                                onOptionSelected = { option ->
                                    exactRes = option
                                    saveX11String(X11Preferences.KEY_DISPLAY_RES_EXACT, option)
                                }
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = resMode == "custom",
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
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
                                text = stringResource(R.string.pref_display_custom_res_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            OutlinedTextField(
                                value = customRes,
                                onValueChange = {
                                    customRes = it
                                    if (it.matches(Regex("^[0-9]+x[0-9]+$"))) {
                                        saveX11String(X11Preferences.KEY_DISPLAY_RES_CUSTOM, it)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Ascii,
                                    autoCorrectEnabled = false,
                                    imeAction = ImeAction.Done
                                ),
                                shape = RoundedCornerShape(12.dp),
                                placeholder = { Text(stringResource(R.string.pref_display_custom_res_placeholder)) }
                            )
                        }
                    }

                    SettingsDivider()
                    SettingsButtonGroupRow(
                        title = stringResource(R.string.pref_display_filtering_title),
                        supporting = stringResource(R.string.pref_display_filtering_desc),
                        items = listOf(
                            ConnectedButtonItem("nearest", stringResource(R.string.pref_display_filtering_nearest)),
                            ConnectedButtonItem("bilinear", stringResource(R.string.pref_display_filtering_bilinear))
                        ),
                        selectedItem = filteringMode,
                        onItemSelected = { value ->
                            filteringMode = value
                            saveX11String(X11Preferences.KEY_DISPLAY_FILTERING, value)
                        }
                    )
                }
            }

            item(key = "safe_area") {
                val safeCustom = x11Prefs.getBoolean(X11Preferences.KEY_SAFE_AREA_CUSTOM_EDGES, false)
                val safeAll = x11Prefs.getInt(X11Preferences.KEY_SAFE_AREA_MARGIN_ALL, 0)
                val safeLeft = if (safeCustom) x11Prefs.getInt(X11Preferences.KEY_SAFE_AREA_LEFT, 0) else safeAll
                val safeTop = if (safeCustom) x11Prefs.getInt(X11Preferences.KEY_SAFE_AREA_TOP, 0) else safeAll
                val safeRight = if (safeCustom) x11Prefs.getInt(X11Preferences.KEY_SAFE_AREA_RIGHT, 0) else safeAll
                val safeBottom = if (safeCustom) x11Prefs.getInt(X11Preferences.KEY_SAFE_AREA_BOTTOM, 0) else safeAll
                val summaryText = when {
                    safeCustom -> stringResource(R.string.pref_display_safe_area_custom_summary, safeLeft, safeTop, safeRight, safeBottom)
                    safeAll > 0 -> stringResource(R.string.pref_display_safe_area_uniform_summary, safeAll)
                    else -> stringResource(R.string.pref_display_safe_area_fullscreen_summary)
                }

                SettingsSection(
                    title = stringResource(R.string.pref_display_safe_area_section),
                    icon = Icons.Default.AspectRatio
                ) {
                    SettingsActionRow(
                        title = stringResource(R.string.pref_display_safe_area_title),
                        supporting = stringResource(R.string.pref_display_safe_area_desc, summaryText),
                        buttonLabel = stringResource(R.string.pref_display_safe_area_calibrate_btn),
                        buttonIcon = Icons.Default.AspectRatio,
                        onClick = onNavigateToSafeAreaEditor
                    )
                }
            }

            item(key = "screen_layout") {
                val timeoutOptions = listOf(
                    "never" to stringResource(R.string.pref_display_timeout_never),
                    "1" to stringResource(R.string.pref_display_timeout_1m),
                    "5" to stringResource(R.string.pref_display_timeout_5m),
                    "10" to stringResource(R.string.pref_display_timeout_10m),
                    "20" to stringResource(R.string.pref_display_timeout_20m),
                    "60" to stringResource(R.string.pref_display_timeout_1h),
                    "system" to stringResource(R.string.pref_display_timeout_system)
                )
                val currentTimeoutLabel = timeoutOptions.firstOrNull { it.first == idleTimeout }?.second
                    ?: stringResource(R.string.pref_display_timeout_system)

                SettingsSection(
                    title = stringResource(R.string.pref_display_idle_fullscreen_section),
                    icon = Icons.Default.Timer
                ) {
                    SettingsDropdownRow(
                        title = stringResource(R.string.pref_display_idle_timeout_title),
                        supporting = stringResource(R.string.pref_display_idle_timeout_desc),
                        selectedLabel = currentTimeoutLabel,
                        options = timeoutOptions,
                        expanded = timeoutExpanded,
                        onExpandedChange = { timeoutExpanded = it },
                        onOptionSelected = { value ->
                            idleTimeout = value
                            saveX11String(X11Preferences.KEY_SCREEN_IDLE_TIMEOUT, value)
                        }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        headline = stringResource(R.string.pref_display_fullscreen_title),
                        supporting = stringResource(R.string.pref_display_fullscreen_desc),
                        checked = fullscreenCanvas,
                        onCheckedChange = {
                            fullscreenCanvas = it
                            saveX11Boolean(X11Preferences.KEY_FULLSCREEN, it)
                        }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        headline = stringResource(R.string.pref_display_adjust_res_title),
                        supporting = stringResource(R.string.pref_display_adjust_res_desc),
                        checked = adjustRes,
                        onCheckedChange = {
                            adjustRes = it
                            saveX11Boolean(X11Preferences.KEY_ADJUST_RESOLUTION, it)
                        }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        headline = stringResource(R.string.pref_display_stretch_title),
                        supporting = stringResource(R.string.pref_display_stretch_desc),
                        checked = displayStretch,
                        onCheckedChange = {
                            displayStretch = it
                            saveX11Boolean(X11Preferences.KEY_DISPLAY_STRETCH, it)
                        }
                    )
                }
            }

            item(key = "keyboard_ime") {
                SettingsSection(
                    title = stringResource(R.string.pref_display_keyboard_ime_section),
                    icon = Icons.Default.Keyboard
                ) {
                    SettingsSwitchRow(
                        headline = stringResource(R.string.pref_keyboard_auto_show_title),
                        supporting = stringResource(R.string.pref_keyboard_auto_show_desc),
                        checked = autoShowIme,
                        onCheckedChange = {
                            autoShowIme = it
                            saveAournalBoolean("pref_auto_show_ime_on_focus", it)
                        }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        headline = stringResource(R.string.pref_keyboard_char_input_title),
                        supporting = stringResource(R.string.pref_keyboard_char_input_desc),
                        checked = enforceCharBasedInput,
                        onCheckedChange = {
                            enforceCharBasedInput = it
                            saveX11Boolean(X11Preferences.KEY_ENFORCE_CHAR_BASED_INPUT, it)
                        }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        headline = stringResource(R.string.pref_keyboard_reseed_title),
                        supporting = stringResource(R.string.pref_keyboard_reseed_desc),
                        checked = reseedIme,
                        onCheckedChange = {
                            reseedIme = it
                            saveX11Boolean(X11Preferences.KEY_RESEED, it)
                        }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        headline = stringResource(R.string.pref_keyboard_triple_close_title),
                        supporting = stringResource(R.string.pref_keyboard_triple_close_desc),
                        checked = tripleBackForceClose,
                        isDestructive = true,
                        onCheckedChange = {
                            tripleBackForceClose = it
                            saveAournalBoolean("pref_triple_back_force_close", it)
                        }
                    )
                }
            }
        }
    }
}
