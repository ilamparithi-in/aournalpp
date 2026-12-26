package dev.ilamparithi.aournalpp.ui.settings.screens

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.data.AppPreferences
import dev.ilamparithi.aournalpp.logging.CrashLogStorage
import dev.ilamparithi.aournalpp.runtime.ConfigFileType
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import dev.ilamparithi.aournalpp.runtime.LinuxLocaleManager
import dev.ilamparithi.aournalpp.runtime.XournalConfigManager
import dev.ilamparithi.aournalpp.ui.AppDialogDefaults
import dev.ilamparithi.aournalpp.ui.common.AppAlertDialog
import dev.ilamparithi.aournalpp.ui.common.AppSnackbarHost
import dev.ilamparithi.aournalpp.ui.common.AppToastController
import dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss
import dev.ilamparithi.aournalpp.ui.common.ToastDuration
import dev.ilamparithi.aournalpp.ui.promptWidth
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsDivider
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsIconBadge
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsLazyPage
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsNavRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsSection
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsTopAppBar
import dev.ilamparithi.aournalpp.ui.settings.dialogs.AppLanguagePickerDialog
import dev.ilamparithi.aournalpp.ui.settings.dialogs.XournalppLanguagePickerDialog
import dev.ilamparithi.aournalpp.utils.AppLocaleHelper
import kotlinx.coroutines.launch

/**
 * System & Maintenance Settings Screen.
 * Note: Environment Info now lives under About & Licenses per approved redesign.
 */
@Composable
fun SystemMaintenanceSettingsScreen(
    showTopBar: Boolean = true,
    onBack: (() -> Unit)? = null,
    onNavigateToLogManager: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val env = remember { LinuxEnvironment(context) }
    val configManager = remember { XournalConfigManager(env) }
    val crashStorage = remember { CrashLogStorage(context) }
    var crashCount by remember { mutableIntStateOf(crashStorage.getCrashCount()) }

    var showAppLanguageDialog by remember { mutableStateOf(false) }
    var showLinuxLanguageDialog by remember { mutableStateOf(false) }
    var currentLinuxLocaleTag by remember { mutableStateOf(LinuxLocaleManager.getSavedLocale(context)) }
    var appLanguageDisplayName by remember { mutableStateOf(AppLocaleHelper.getCurrentAppLanguageDisplayName()) }

    var showAdvancedExportDialog by remember { mutableStateOf(false) }
    var exportTargetType by remember { mutableStateOf(ConfigFileType.SETTINGS_XML) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                currentLinuxLocaleTag = LinuxLocaleManager.getSavedLocale(context)
                appLanguageDisplayName = AppLocaleHelper.getCurrentAppLanguageDisplayName()
                crashCount = crashStorage.getCrashCount()
                if (env.checkAndOverrideAutoloadPreference() || env.hasPendingAutoloadOverrideNotification()) {
                    env.clearPendingAutoloadOverrideNotification()
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            context.getString(R.string.msg_autoload_override_cleared)
                        )
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val exportZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            val result = configManager.exportFullBackupZip(context, uri)
            scope.launch {
                if (result.isSuccess) {
                    val count = result.getOrNull() ?: 0
                    snackbarHostState.showSnackbar(
                        context.resources.getQuantityString(R.plurals.msg_backup_exported_configs, count, count)
                    )
                } else {
                    snackbarHostState.showSnackbar("ZIP export failed: ${result.exceptionOrNull()?.message}")
                }
            }
        }
    }

    val exportFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            val result = configManager.exportConfigFile(context, exportTargetType, uri)
            scope.launch {
                if (result.isSuccess) {
                    snackbarHostState.showSnackbar("Successfully exported ${exportTargetType.fileName}")
                } else {
                    snackbarHostState.showSnackbar("Export failed: ${result.exceptionOrNull()?.message}")
                }
            }
        }
    }

    val importFileOrZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val uriString = uri.toString().lowercase()
            scope.launch {
                if (uriString.endsWith(".zip") || context.contentResolver.getType(uri)?.contains("zip") == true) {
                    val result = configManager.importFullBackupZip(context, uri)
                    if (result.isSuccess) {
                        val count = result.getOrNull() ?: 0
                        snackbarHostState.showSnackbar(
                            context.resources.getQuantityString(R.plurals.msg_backup_restored_configs, count, count)
                        )
                    } else {
                        snackbarHostState.showSnackbar("ZIP restore failed: ${result.exceptionOrNull()?.message}")
                    }
                } else {
                    val result = configManager.importConfigFile(context, uri)
                    if (result.isSuccess) {
                        val type = result.getOrNull()
                        snackbarHostState.showSnackbar("Successfully imported ${type?.fileName ?: "configuration"}")
                    } else {
                        snackbarHostState.showSnackbar("Import failed: ${result.exceptionOrNull()?.message}")
                    }
                }
            }
        }
    }

    if (showAppLanguageDialog) {
        AppLanguagePickerDialog(
            onDismissRequest = { showAppLanguageDialog = false },
            onLanguageSelected = { tag ->
                AppLocaleHelper.setAppLanguage(tag)
                appLanguageDisplayName = AppLocaleHelper.getCurrentAppLanguageDisplayName()
                showAppLanguageDialog = false
            }
        )
    }

    if (showLinuxLanguageDialog) {
        XournalppLanguagePickerDialog(
            context = context,
            onDismissRequest = { showLinuxLanguageDialog = false },
            onLanguageSelected = { info ->
                LinuxLocaleManager.setSavedLocale(context, info.tag)
                AppPreferences.notifyChanged(context, LinuxLocaleManager.PREF_KEY_LINUX_LOCALE)
                currentLinuxLocaleTag = info.tag
                env.ensureXournalppSettings()
                showLinuxLanguageDialog = false
                AppToastController.show(
                    context.getString(R.string.msg_linux_language_updated, info.displayName),
                    ToastDuration.LONG
                )
            }
        )
    }

    if (showAdvancedExportDialog) {
        AppAlertDialog(
            onDismissRequest = { showAdvancedExportDialog = false },
            properties = AppDialogDefaults.Properties,
            modifier = Modifier.promptWidth(),
            icon = { SettingsIconBadge(icon = Icons.Default.FileDownload) },
            title = {
                Text(
                    text = stringResource(R.string.pref_dialog_export_specific_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                val dismissDialog = LocalDialogDismiss.current
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.pref_dialog_export_specific_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ConfigFileType.entries.forEach { type ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    dismissDialog {
                                        exportTargetType = type
                                        showAdvancedExportDialog = false
                                        exportFileLauncher.launch(type.fileName)
                                    }
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SettingsIconBadge(icon = Icons.Default.FileDownload)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = type.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = type.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                val dismissDialog = LocalDialogDismiss.current
                TextButton(onClick = { dismissDialog { showAdvancedExportDialog = false } }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    Scaffold(
        snackbarHost = { AppSnackbarHost(snackbarHostState) },
        topBar = {
            if (showTopBar) {
                SettingsTopAppBar(
                    title = stringResource(R.string.pref_cat_system_maintenance),
                    onBack = onBack
                )
            }
        }
    ) { padding ->
        SettingsLazyPage(modifier = Modifier.padding(padding)) {
            item(key = "language") {
                SettingsSection(
                    title = stringResource(R.string.pref_cat_language),
                    icon = Icons.Default.Language,
                    footer = stringResource(R.string.pref_language_footnote)
                ) {
                    SettingsNavRow(
                        title = stringResource(R.string.pref_app_language_title),
                        supporting = stringResource(R.string.pref_app_language_desc),
                        badgeText = appLanguageDisplayName,
                        onClick = {
                            (context as? Activity)?.let { act ->
                                AppLocaleHelper.openAppLanguageSettings(act) {
                                    showAppLanguageDialog = true
                                }
                            } ?: run { showAppLanguageDialog = true }
                        }
                    )
                    SettingsDivider()
                    SettingsNavRow(
                        title = stringResource(R.string.pref_linux_language_title),
                        supporting = stringResource(R.string.pref_linux_language_desc),
                        badgeText = LinuxLocaleManager.getLocaleDisplayName(context, currentLinuxLocaleTag),
                        onClick = { showLinuxLanguageDialog = true }
                    )
                }
            }

            item(key = "config_backup") {
                SettingsSection(
                    title = stringResource(R.string.pref_cat_config_backup),
                    icon = Icons.Default.Archive,
                    footer = "Backups include settings.xml, toolbar.ini, palette.gpl, colornames.ini, and print-settings.ini."
                ) {
                    SettingsNavRow(
                        title = stringResource(R.string.pref_btn_create_full_backup),
                        supporting = stringResource(R.string.pref_btn_create_full_backup_desc),
                        onClick = { exportZipLauncher.launch("xournalpp_config_backup.zip") }
                    )
                    SettingsDivider()
                    SettingsNavRow(
                        title = stringResource(R.string.pref_btn_restore_backup),
                        supporting = stringResource(R.string.pref_btn_restore_backup_desc),
                        onClick = {
                            importFileOrZipLauncher.launch(
                                arrayOf(
                                    "*/*",
                                    "application/zip",
                                    "text/xml",
                                    "application/x-zip-compressed"
                                )
                            )
                        }
                    )
                    SettingsDivider()
                    SettingsNavRow(
                        title = stringResource(R.string.pref_btn_export_specific),
                        supporting = stringResource(R.string.pref_btn_export_specific_desc),
                        onClick = { showAdvancedExportDialog = true }
                    )
                }
            }

            item(key = "diagnostics") {
                SettingsSection(
                    title = stringResource(R.string.pref_cat_advanced_diagnostics),
                    icon = Icons.Default.Terminal
                ) {
                    SettingsNavRow(
                        title = stringResource(R.string.pref_log_manager_title),
                        supporting = stringResource(R.string.pref_log_manager_desc),
                        badgeText = if (crashCount > 0) {
                            "$crashCount"
                        } else {
                            stringResource(R.string.log_manager_badge_healthy)
                        },
                        onClick = onNavigateToLogManager
                    )
                }
            }
        }
    }
}
