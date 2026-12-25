package dev.ilamparithi.aournalpp.ui.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.SettingsBackupRestore
import dev.ilamparithi.aournalpp.ui.common.AppAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.backup.engine.BackupEngine
import dev.ilamparithi.aournalpp.ui.AppDialogDefaults
import dev.ilamparithi.aournalpp.ui.promptWidth
import dev.ilamparithi.aournalpp.utils.a11yHeading
import java.text.DateFormat
import java.util.Date

/**
 * Dialog shown immediately after adding a cloud service during onboarding while notes
 * download in the background. Allows restoring settings from the current device (default
 * when present) or switching to any other device's config stored in the cloud backup.
 */
@Composable
fun OnboardingRestoreSettingsDialog(
    profiles: List<BackupEngine.RemoteDeviceConfigProfile>,
    currentDeviceId: String,
    isLoading: Boolean,
    isApplying: Boolean,
    errorMessage: String?,
    onRestoreSelected: (BackupEngine.RemoteDeviceConfigProfile) -> Unit,
    onSkip: () -> Unit
) {
    var selectedDeviceId by remember(profiles) {
        mutableStateOf(
            BackupEngine.pickDefaultDeviceConfigProfile(profiles, currentDeviceId)?.deviceId
        )
    }
    LaunchedEffect(profiles) {
        if (selectedDeviceId == null || profiles.none { it.deviceId == selectedDeviceId }) {
            selectedDeviceId = BackupEngine.pickDefaultDeviceConfigProfile(profiles, currentDeviceId)?.deviceId
        }
    }

    val dateFormatter = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    val selectedProfile = profiles.firstOrNull { it.deviceId == selectedDeviceId }

    AppAlertDialog(
        onDismissRequest = { if (!isApplying) onSkip() },
        properties = AppDialogDefaults.properties(
            dismissOnBackPress = !isApplying,
            dismissOnClickOutside = false
        ),
        modifier = Modifier.promptWidth(),
        icon = {
            Icon(
                imageVector = Icons.Default.SettingsBackupRestore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = stringResource(R.string.onboarding_restore_settings_title),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.a11yHeading()
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Background notes download notice
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudDownload,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.onboarding_restore_settings_bg_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }

                when {
                    isLoading -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = stringResource(R.string.onboarding_restore_settings_loading),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    isApplying -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = stringResource(R.string.onboarding_restore_settings_applying),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    errorMessage != null -> {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    profiles.isEmpty() -> {
                        Text(
                            text = stringResource(R.string.onboarding_restore_settings_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    else -> {
                        Text(
                            text = stringResource(R.string.onboarding_restore_settings_select_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            profiles.forEach { profile ->
                                val isSelected = profile.deviceId == selectedDeviceId
                                val shape = RoundedCornerShape(14.dp)
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(shape)
                                        .clickable(role = Role.RadioButton) {
                                            selectedDeviceId = profile.deviceId
                                        },
                                    shape = shape,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    border = BorderStroke(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        }
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Devices,
                                            contentDescription = null,
                                            tint = if (isSelected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = profile.deviceName,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                when {
                                                    profile.isCurrentDevice -> {
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = MaterialTheme.colorScheme.primary
                                                        ) {
                                                            Text(
                                                                text = stringResource(R.string.onboarding_restore_settings_this_device),
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onPrimary
                                                            )
                                                        }
                                                    }
                                                    profile.isLegacyConfig -> {
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = MaterialTheme.colorScheme.surfaceContainerHighest
                                                        ) {
                                                            Text(
                                                                text = stringResource(R.string.onboarding_restore_settings_legacy),
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            val subtitle = buildString {
                                                if (profile.model.isNotBlank() && !profile.deviceName.contains(profile.model, ignoreCase = true)) {
                                                    append(profile.model)
                                                }
                                                if (profile.lastSyncedAtEpochMs > 0L) {
                                                    if (isNotEmpty()) append(" · ")
                                                    append(dateFormatter.format(Date(profile.lastSyncedAtEpochMs)))
                                                }
                                            }
                                            if (subtitle.isNotBlank()) {
                                                Text(
                                                    text = subtitle,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        RadioButton(
                                            selected = isSelected,
                                            onClick = { selectedDeviceId = profile.deviceId }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
            if (!isLoading && !isApplying && selectedProfile != null) {
                Button(
                    onClick = { dismissDialog { onRestoreSelected(selectedProfile) } }
                ) {
                    Text(stringResource(R.string.onboarding_restore_settings_action))
                }
            }
        },
        dismissButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
            if (!isApplying) {
                TextButton(onClick = { dismissDialog { onSkip() } }) {
                    Text(
                        text = if (profiles.isEmpty() && !isLoading) {
                            stringResource(R.string.action_continue)
                        } else {
                            stringResource(R.string.onboarding_restore_settings_skip)
                        }
                    )
                }
            }
        }
    )
}
