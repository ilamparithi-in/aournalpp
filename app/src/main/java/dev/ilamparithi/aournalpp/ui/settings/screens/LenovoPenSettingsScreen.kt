package dev.ilamparithi.aournalpp.ui.settings.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsIntSliderRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsLazyPage
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsSection
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsSwitchRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsTopAppBar

/**
 * OEM-Specific Sub-page: Lenovo Precision Pen / Pen Plus Gesture Mapping.
 * Renders inline inside the landscape detail pane with breadcrumb subtitle + back button.
 */
@Composable
fun LenovoPenSettingsScreen(onBack: () -> Unit) {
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

    var showDetections by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_LENOVO_PEN_SHOW_DETECTIONS, false))
    }
    var showToggleDebug by remember {
        mutableStateOf(x11Prefs.getBoolean(X11Preferences.KEY_LENOVO_PEN_DEBUG_TOGGLE_TOASTS, false))
    }

    val gestures = listOf(
        stringResource(R.string.pref_lenovo_pen_gesture_single) to (X11Preferences.KEY_LENOVO_PEN_SINGLE_ACTION to Triple(X11Preferences.KEY_LENOVO_PEN_SINGLE_TOGGLE, X11Preferences.KEY_LENOVO_PEN_SINGLE_OFF_ON_LIFT, X11Preferences.KEY_LENOVO_PEN_SINGLE_DURATION)),
        stringResource(R.string.pref_lenovo_pen_gesture_double) to (X11Preferences.KEY_LENOVO_PEN_DOUBLE_ACTION to Triple(X11Preferences.KEY_LENOVO_PEN_DOUBLE_TOGGLE, X11Preferences.KEY_LENOVO_PEN_DOUBLE_OFF_ON_LIFT, X11Preferences.KEY_LENOVO_PEN_DOUBLE_DURATION)),
        stringResource(R.string.pref_lenovo_pen_gesture_triple) to (X11Preferences.KEY_LENOVO_PEN_TRIPLE_ACTION to Triple(X11Preferences.KEY_LENOVO_PEN_TRIPLE_TOGGLE, X11Preferences.KEY_LENOVO_PEN_TRIPLE_OFF_ON_LIFT, X11Preferences.KEY_LENOVO_PEN_TRIPLE_DURATION)),
        stringResource(R.string.pref_lenovo_pen_gesture_long) to (X11Preferences.KEY_LENOVO_PEN_LONG_ACTION to Triple(X11Preferences.KEY_LENOVO_PEN_LONG_TOGGLE, X11Preferences.KEY_LENOVO_PEN_LONG_OFF_ON_LIFT, X11Preferences.KEY_LENOVO_PEN_LONG_DURATION)),
        stringResource(R.string.pref_lenovo_pen_gesture_long_click) to (X11Preferences.KEY_LENOVO_PEN_LONG_CLICK_ACTION to Triple(X11Preferences.KEY_LENOVO_PEN_LONG_CLICK_TOGGLE, X11Preferences.KEY_LENOVO_PEN_LONG_CLICK_OFF_ON_LIFT, X11Preferences.KEY_LENOVO_PEN_LONG_CLICK_DURATION))
    )

    Scaffold(
        topBar = {
            SettingsTopAppBar(
                title = stringResource(R.string.pref_input_lenovo_pen_title),
                subtitle = stringResource(R.string.pref_cat_input_stylus),
                onBack = onBack
            )
        }
    ) { padding ->
        SettingsLazyPage(modifier = Modifier.padding(padding)) {
            item(key = "diagnostics") {
                SettingsSection(
                    title = stringResource(R.string.pref_lenovo_pen_diagnostics_title),
                    icon = Icons.Default.BugReport
                ) {
                    SettingsSwitchRow(
                        headline = stringResource(R.string.pref_lenovo_pen_show_detections_title),
                        supporting = stringResource(R.string.pref_lenovo_pen_show_detections_desc),
                        checked = showDetections,
                        onCheckedChange = {
                            showDetections = it
                            saveBooleanPref(X11Preferences.KEY_LENOVO_PEN_SHOW_DETECTIONS, it)
                        }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        headline = stringResource(R.string.pref_lenovo_pen_debug_toggle_title),
                        supporting = stringResource(R.string.pref_lenovo_pen_debug_toggle_desc),
                        checked = showToggleDebug,
                        onCheckedChange = {
                            showToggleDebug = it
                            saveBooleanPref(X11Preferences.KEY_LENOVO_PEN_DEBUG_TOGGLE_TOASTS, it)
                        }
                    )
                }
            }

            gestures.forEach { (title, keys) ->
                val (actionKey, extraKeys) = keys
                val (toggleKey, offOnLiftKey, durationKey) = extraKeys

                item(key = actionKey) {
                    var actionVal by remember {
                        mutableStateOf(x11Prefs.getString(actionKey, "disabled") ?: "disabled")
                    }
                    var toggleVal by remember {
                        mutableStateOf(x11Prefs.getBoolean(toggleKey, false))
                    }
                    var offOnLiftVal by remember {
                        mutableStateOf(x11Prefs.getBoolean(offOnLiftKey, false))
                    }
                    var durationInt by remember {
                        val stored = x11Prefs.getString(durationKey, "150")?.toIntOrNull() ?: 150
                        mutableIntStateOf(stored.coerceIn(10, 8192))
                    }

                    val isActionEnabled = actionVal != "disabled"
                    val isHoldDurationEnabled = isActionEnabled && !toggleVal
                    val isOffOnLiftEnabled = isActionEnabled && toggleVal

                    SettingsSection(
                        title = title,
                        icon = Icons.Default.Gesture
                    ) {
                        SettingsButtonGroupRow(
                            title = stringResource(R.string.pref_lenovo_pen_map_action),
                            items = listOf(
                                ConnectedButtonItem("disabled", stringResource(R.string.pref_lenovo_pen_action_disabled)),
                                ConnectedButtonItem("2", stringResource(R.string.pref_lenovo_pen_action_btn2)),
                                ConnectedButtonItem("3", stringResource(R.string.pref_lenovo_pen_action_btn3))
                            ),
                            selectedItem = actionVal,
                            onItemSelected = { value ->
                                actionVal = value
                                saveStringPref(actionKey, value)
                            }
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_lenovo_pen_toggle_title),
                            supporting = if (toggleVal) {
                                stringResource(R.string.pref_lenovo_pen_toggle_on_desc)
                            } else {
                                stringResource(R.string.pref_lenovo_pen_toggle_off_desc)
                            },
                            checked = toggleVal,
                            enabled = isActionEnabled,
                            onCheckedChange = {
                                toggleVal = it
                                saveBooleanPref(toggleKey, it)
                            }
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            headline = stringResource(R.string.pref_lenovo_pen_off_on_lift_title),
                            supporting = stringResource(R.string.pref_lenovo_pen_off_on_lift_desc),
                            checked = offOnLiftVal,
                            enabled = isOffOnLiftEnabled,
                            onCheckedChange = {
                                offOnLiftVal = it
                                saveBooleanPref(offOnLiftKey, it)
                            }
                        )
                        SettingsDivider()
                        SettingsIntSliderRow(
                            title = stringResource(R.string.pref_lenovo_pen_duration_title),
                            supporting = stringResource(R.string.pref_lenovo_pen_duration_desc),
                            value = durationInt,
                            onValueChange = { durationInt = it },
                            onValueChangeFinished = { saveStringPref(durationKey, durationInt.toString()) },
                            valueRange = 10..8192,
                            unitSuffix = "ms",
                            limitToastMessage = "Hold duration must be between 10 and 8192 ms",
                            defaultValue = 150,
                            enabled = isHoldDurationEnabled
                        )
                    }
                }
            }
        }
    }
}
