package dev.ilamparithi.aournalpp.ui.settings.screens

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.runtime.BootstrapInstaller
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import dev.ilamparithi.aournalpp.ui.BUNDLED_LIBRARIES
import dev.ilamparithi.aournalpp.ui.OpenSourceLibrary
import dev.ilamparithi.aournalpp.ui.common.AppAlertDialog
import dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsDivider
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsInfoRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsLazyPage
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsNavRow
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsSection
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsTokens
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsTopAppBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Unified About & Licenses screen:
 * - Shows app name & real [BuildConfig.VERSION_NAME].
 * - Links directly to [EnvironmentInfoScreen] (handles all runtime/manifest/package details).
 * - Renders Open Source Licenses in the unified [SettingsSection] card style.
 */
@Composable
fun AboutSettingsScreen(
    showTopBar: Boolean = true,
    onBack: (() -> Unit)? = null,
    onNavigateToEnvironmentInfo: () -> Unit = {}
) {
    val context = LocalContext.current
    val appVersionName = remember(context) {
        try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            info.versionName ?: "unknown"
        } catch (_: Exception) {
            "unknown"
        }
    }
    var installedPkgCount by remember { mutableStateOf<Int?>(null) }
    var selectedLibrary by remember { mutableStateOf<OpenSourceLibrary?>(null) }

    LaunchedEffect(Unit) {
        installedPkgCount = withContext(Dispatchers.IO) {
            val env = LinuxEnvironment(context)
            val installer = BootstrapInstaller(context, env)
            (installer.getInstalledManifest() ?: installer.getIncomingManifest())?.packages?.size
        }
    }

    selectedLibrary?.let { lib ->
        AppAlertDialog(
            onDismissRequest = { selectedLibrary = null },
            title = {
                Text(
                    text = lib.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${lib.licenseType} · ${lib.copyright}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = lib.licenseText,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            },
            confirmButton = {
                val dismiss = LocalDialogDismiss.current
                Button(onClick = { dismiss { selectedLibrary = null } }) {
                    Text(stringResource(android.R.string.ok))
                }
            }
        )
    }

    Scaffold(
        topBar = {
            if (showTopBar) {
                SettingsTopAppBar(
                    title = stringResource(R.string.pref_cat_about),
                    onBack = onBack
                )
            }
        }
    ) { padding ->
        SettingsLazyPage(modifier = Modifier.padding(padding)) {
            item(key = "application") {
                SettingsSection(
                    title = "Application",
                    icon = Icons.Default.Info
                ) {
                    SettingsInfoRow(
                        title = stringResource(R.string.app_name),
                        supporting = "Vector handwriting & PDF annotation powered by Xournal++",
                        badgeText = appVersionName
                    )
                    SettingsDivider()
                    SettingsNavRow(
                        title = "Environment Info",
                        supporting = "Installed bootstrap manifest, archive hash, and packages",
                        badgeText = installedPkgCount?.let { "$it pkg" },
                        onClick = onNavigateToEnvironmentInfo
                    )
                }
            }

            item(key = "licenses") {
                SettingsSection(
                    title = stringResource(R.string.licenses_title),
                    icon = Icons.Default.Gavel,
                    footer = stringResource(R.string.licenses_compliance_banner)
                ) {
                    BUNDLED_LIBRARIES.forEachIndexed { index, lib ->
                        if (index > 0) SettingsDivider()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = SettingsTokens.RowHorizontalPadding,
                                    vertical = SettingsTokens.RowVerticalPadding
                                ),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp)
                                ) {
                                    Text(
                                        text = lib.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = lib.copyright,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = lib.licenseType,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Text(
                                text = lib.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        try {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(lib.repositoryUrl)))
                                        } catch (_: Exception) {}
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Source", style = MaterialTheme.typography.labelMedium)
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                FilledTonalButton(
                                    onClick = { selectedLibrary = lib },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Description,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("License", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
