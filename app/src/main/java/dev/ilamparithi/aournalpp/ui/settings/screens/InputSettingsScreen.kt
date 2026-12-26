package dev.ilamparithi.aournalpp.ui.settings.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.data.X11Preferences
import dev.ilamparithi.aournalpp.ui.settings.components.ConnectedButtonItem
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsButtonGroupRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsDivider
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsDropdownRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsIntSliderRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsLazyPage
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsNavRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsSection
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsSwitchRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsTopAppBar
import kotlin.math.roundToInt

/**
 * Input & Stylus Settings Screen.
 *
 * Uses the unified Material 3 Expressive settings design system:
 * - Icons live in section headers (clean, flush left edge on every card row).
 * - Audio Recording lives in its own dedicated [AudioRecordingSettingsScreen].
 * - Finger-as-Stylus & hover toggles remain synced with Floating Toolbar settings.
 */
@Composable
fun InputSettingsScreen(
    showTopBar: Boolean = true,
    onNavigateToLenovoPen: () -> Unit,
    onNavigateToToolbar: () -> Unit = {},
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val x11Prefs = remember { X11Preferences.getPrefs(context) }

    fun saveBooleanPref(key: String, value: Boolean) {
        x11Prefs.edit { putBoolean(key, value) }
        X11Preferences.notifyChanged(context, key)
    }

    fun saveStringPref(key: String, value: String) {
        x11Prefs.edit { putString(key, value) }
        X11Preferences.notifyChanged(context, key)
    }

    fun saveIntPref(key: String, value: Int) {
        x11Prefs.edit { putInt(key, value) }
        X11Preferences.notifyChanged(context, key)
    }

    var touchMode by remember {
        mutableStateOf(x11Prefs.getString(X11Preferences.KEY_TOUCH_MODE, "3") ?: "3")
    }
    var showTouchStylus by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_SHOW_TOUCH_STYLUS, true))
    }
    var disableTouchStylusOnStylusHover by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_DISABLE_TOUCH_STYLUS_ON_STYLUS_HOVER, true))
    }
    var rememberFingerAsStylusState by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_REMEMBER_FINGER_AS_STYLUS_STATE, false))
    }
    var showStylusClickOverride by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_SHOW_STYLUS_CLICK_OVERRIDE, false))
    }
    var stylusHoverExpands by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TOOLBAR_STYLUS_HOVER_EXPANDS, true))
    }
    var stylusIsMouse by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_STYLUS_IS_MOUSE, false))
    }
    var stylusButtonContactModifier by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_STYLUS_BUTTON_CONTACT_MODIFIER, false))
    }
    var showMouseHelper by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_SHOW_MOUSE_HELPER, false))
    }
    var scaleTouchpad by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_SCALE_TOUCHPAD, true))
    }
    var tapToMove by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_TAP_TO_MOVE, false))
    }
    var ignoreGamepad by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_IGNORE_GAMEPAD_EVENTS, false))
    }
    var capturedSpeed by remember {
        mutableFloatStateOf(x11Prefs.getInt(X11Preferences.KEY_CAPTURED_POINTER_SPEED, 100).toFloat())
    }
    var transformCaptured by remember {
        mutableStateOf(x11Prefs.getString(X11Preferences.KEY_TRANSFORM_CAPTURED_POINTER, "no") ?: "no")
    }
    var transformExpanded by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            if (showTopBar) {
                SettingsTopAppBar(
                    title = stringResource(R.string.pref_cat_input_stylus),
                    onBack = onBack
                )
            }
        }
    ) { padding ->
        SettingsLazyPage(modifier = Modifier.padding(padding)) {
            item(key = "touch_mode") {
                SettingsSection(
                    title = stringResource(R.string.pref_input_touch_mode_title),
                    icon = Icons.Default.TouchApp
                ) {
                    SettingsButtonGroupRow(
                        supporting = stringResource(R.string.pref_input_touch_mode_desc),
                        title = stringResource(R.string.pref_input_touch_mode_title),
                        items = listOf(
                            ConnectedButtonItem("3", stringResource(R.string.pref_input_touch_mode_direct)),
                            ConnectedButtonItem("1", stringResource(R.string.pref_input_touch_mode_trackpad)),
                            ConnectedButtonItem("2", stringResource(R.string.pref_input_touch_mode_simulated))
                        ),
                        selectedItem = touchMode,
                        onItemSelected = { value ->
                            touchMode = value
                            saveStringPref(X11Preferences.KEY_TOUCH_MODE, value)
                        }
                    )
                }
            }

            item(key = "finger_as_stylus") {
                SettingsSection(
                    title = stringResource(R.string.pref_input_finger_stylus_title),
                    icon = Icons.Default.Draw
                ) {
                    SettingsSwitchRow(
                        headline = stringResource(R.string.pref_input_show_finger_stylus),
                        supporting = stringResource(R.string.pref_input_show_finger_stylus_desc),
                        checked = showTouchStylus,
                        onCheckedChange = {
                            showTouchStylus = it
                            saveBooleanPref(X11Preferences.KEY_TOOLBAR_SHOW_TOUCH_STYLUS, it)
                        }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        headline = stringResource(R.string.pref_input_disable_touch_hover),
                        supporting = stringResource(R.string.pref_input_disable_touch_hover_desc),
                        checked = disableTouchStylusOnStylusHover,
                        onCheckedChange = {
                            disableTouchStylusOnStylusHover = it
                            saveBooleanPref(X11Preferences.KEY_DISABLE_TOUCH_STYLUS_ON_STYLUS_HOVER, it)
                        }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        headline = stringResource(R.string.pref_input_remember_finger_state),
                        supporting = stringResource(R.string.pref_input_remember_finger_state_desc),
                        checked = rememberFingerAsStylusState,
                        onCheckedChange = {
                            rememberFingerAsStylusState = it
                            saveBooleanPref(X11Preferences.KEY_REMEMBER_FINGER_AS_STYLUS_STATE, it)
                        }
                    )
                }
            }

            item(key = "hardware_stylus") {
                SettingsSection(
                    title = stringResource(R.string.pref_input_hardware_stylus_title),
                    icon = Icons.Default.Edit
                ) {
                    SettingsSwitchRow(
                        headline = stringResource(R.string.pref_input_show_stylus_click),
                        supporting = stringResource(R.string.pref_input_show_stylus_click_desc),
                        checked = showStylusClickOverride,
                        onCheckedChange = {
                            showStylusClickOverride = it
                            saveBooleanPref(X11Preferences.KEY_SHOW_STYLUS_CLICK_OVERRIDE, it)
                        }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        headline = stringResource(R.string.pref_input_hover_expand),
                        supporting = stringResource(R.string.pref_input_hover_expand_desc),
                        checked = stylusHoverExpands,
                        onCheckedChange = {
                            stylusHoverExpands = it
                            saveBooleanPref(X11Preferences.KEY_TOOLBAR_STYLUS_HOVER_EXPANDS, it)
                        }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        headline = stringResource(R.string.pref_input_stylus_is_mouse),
                        supporting = stringResource(R.string.pref_input_stylus_is_mouse_desc),
                        checked = stylusIsMouse,
                        onCheckedChange = {
                            stylusIsMouse = it
                            saveBooleanPref(X11Preferences.KEY_STYLUS_IS_MOUSE, it)
                        }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        headline = stringResource(R.string.pref_input_contact_modifier),
                        supporting = stringResource(R.string.pref_input_contact_modifier_desc),
                        checked = stylusButtonContactModifier,
                        onCheckedChange = {
                            stylusButtonContactModifier = it
                            saveBooleanPref(X11Preferences.KEY_STYLUS_BUTTON_CONTACT_MODIFIER, it)
                        }
                    )
                    if (touchMode == "1") {
                        SettingsDivider()
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_input_mouse_helper),
                            supporting = stringResource(R.string.pref_input_mouse_helper_desc),
                            checked = showMouseHelper,
                            onCheckedChange = {
                                showMouseHelper = it
                                saveBooleanPref(X11Preferences.KEY_SHOW_MOUSE_HELPER, it)
                            }
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_input_scale_trackpad),
                            supporting = stringResource(R.string.pref_input_scale_trackpad_desc),
                            checked = scaleTouchpad,
                            onCheckedChange = {
                                scaleTouchpad = it
                                saveBooleanPref(X11Preferences.KEY_SCALE_TOUCHPAD, it)
                            }
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_input_tap_to_move),
                            supporting = stringResource(R.string.pref_input_tap_to_move_desc),
                            checked = tapToMove,
                            onCheckedChange = {
                                tapToMove = it
                                saveBooleanPref(X11Preferences.KEY_TAP_TO_MOVE, it)
                            }
                        )
                    }
                    SettingsDivider()
                    SettingsSwitchRow(
                        headline = stringResource(R.string.pref_input_ignore_gamepad),
                        supporting = stringResource(R.string.pref_input_ignore_gamepad_desc),
                        checked = ignoreGamepad,
                        onCheckedChange = {
                            ignoreGamepad = it
                            saveBooleanPref(X11Preferences.KEY_IGNORE_GAMEPAD_EVENTS, it)
                        }
                    )
                }
            }

            item(key = "external_pointer") {
                val transformOptions = listOf(
                    "no" to stringResource(R.string.pref_input_rotation_none),
                    "c" to stringResource(R.string.pref_input_rotation_cw90),
                    "cc" to stringResource(R.string.pref_input_rotation_ccw90),
                    "ud" to stringResource(R.string.pref_input_rotation_ud180),
                    "at" to stringResource(R.string.pref_input_rotation_touchpad)
                )
                val currentTransformLabel = transformOptions.firstOrNull { it.first == transformCaptured }?.second
                    ?: stringResource(R.string.pref_input_rotation_none)

                SettingsSection(
                    title = stringResource(R.string.pref_input_external_pointer_title),
                    icon = Icons.Default.NearMe
                ) {
                    SettingsIntSliderRow(
                        title = stringResource(R.string.pref_input_pointer_speed_title),
                        supporting = stringResource(R.string.pref_input_pointer_speed_desc),
                        value = capturedSpeed.roundToInt(),
                        onValueChange = { capturedSpeed = it.toFloat() },
                        onValueChangeFinished = {
                            saveIntPref(X11Preferences.KEY_CAPTURED_POINTER_SPEED, capturedSpeed.roundToInt())
                        },
                        valueRange = 1..300,
                        unitSuffix = stringResource(R.string.unit_percent),
                        limitToastMessage = stringResource(R.string.toast_pointer_speed_limit),
                        defaultValue = 100,
                        resetContentDescription = stringResource(R.string.pref_input_pointer_speed_reset_desc)
                    )
                    SettingsDivider()
                    SettingsDropdownRow(
                        title = stringResource(R.string.pref_input_pointer_rotation_title),
                        selectedLabel = currentTransformLabel,
                        options = transformOptions,
                        expanded = transformExpanded,
                        onExpandedChange = { transformExpanded = it },
                        onOptionSelected = { value ->
                            transformCaptured = value
                            saveStringPref(X11Preferences.KEY_TRANSFORM_CAPTURED_POINTER, value)
                        }
                    )
                }
            }

            item(key = "oem_pens") {
                SettingsSection(
                    title = stringResource(R.string.pref_input_oem_pens_title),
                    icon = Icons.Default.Gesture
                ) {
                    SettingsNavRow(
                        title = stringResource(R.string.pref_input_lenovo_pen_title),
                        supporting = stringResource(R.string.pref_input_lenovo_pen_desc),
                        onClick = onNavigateToLenovoPen
                    )
                }
            }
        }
    }
}
