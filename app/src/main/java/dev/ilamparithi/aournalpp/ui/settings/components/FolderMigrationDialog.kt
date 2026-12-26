package dev.ilamparithi.aournalpp.ui.settings.components

import androidx.compose.ui.res.pluralStringResource

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import dev.ilamparithi.aournalpp.ui.common.AppAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.runtime.FolderMigrationMode
import dev.ilamparithi.aournalpp.runtime.FolderMigrationStats
import dev.ilamparithi.aournalpp.ui.AppDialogDefaults
import dev.ilamparithi.aournalpp.ui.promptWidth
import java.io.File

/**
 * Shared dialog presented when changing a managed folder (Notes Home or Audio).
 *
 * When existing files are found in the source folder, offers explicit **Move**, **Copy**,
 * **Do nothing** (switch only), and **Cancel** options, with inline progress feedback while
 * the transfer runs.
 */
@Composable
fun FolderMigrationDialog(
    title: String,
    targetPath: String,
    stats: FolderMigrationStats,
    isMigrating: Boolean,
    progressProcessed: Int = 0,
    progressTotal: Int = 0,
    progressCurrentFile: String = "",
    onSelectMode: (FolderMigrationMode) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val targetName = File(targetPath).name.ifBlank { targetPath }
    val sizeText = Formatter.formatShortFileSize(context, stats.totalBytes)

    AppAlertDialog(
        onDismissRequest = { if (!isMigrating) onDismiss() },
        properties = AppDialogDefaults.properties(
            dismissOnBackPress = !isMigrating,
            dismissOnClickOutside = !isMigrating
        ),
        modifier = Modifier.promptWidth(),
        icon = {
            Icon(
                imageVector = Icons.Default.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (stats.fileCount > 0) {
                        pluralStringResource(
                            R.plurals.folder_migration_files_desc,
                            stats.fileCount,
                            stats.fileCount,
                            sizeText,
                            targetName
                        )
                    } else {
                        stringResource(R.string.folder_migration_empty_desc, targetPath)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest
                ) {
                    Text(
                        text = targetPath,
                        modifier = Modifier.padding(10.dp),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (isMigrating) {
                    if (progressTotal > 0) {
                        LinearProgressIndicator(
                            progress = { (progressProcessed.toFloat() / progressTotal.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = stringResource(
                                R.string.folder_migration_progress,
                                progressProcessed,
                                progressTotal,
                                progressCurrentFile
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                } else if (stats.fileCount > 0) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onSelectMode(FolderMigrationMode.MOVE) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(stringResource(R.string.action_move))
                        }
                        OutlinedButton(
                            onClick = { onSelectMode(FolderMigrationMode.COPY) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(stringResource(R.string.folder_migration_action_copy))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TextButton(onClick = { onSelectMode(FolderMigrationMode.NONE) }) {
                                Text(stringResource(R.string.folder_migration_action_none))
                            }
                            TextButton(onClick = onDismiss) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
            if (!isMigrating && stats.fileCount == 0) {
                Button(onClick = { dismissDialog { onSelectMode(FolderMigrationMode.NONE) } }) {
                    Text(stringResource(R.string.folder_migration_switch_action))
                }
            }
        },
        dismissButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
            if (!isMigrating && stats.fileCount == 0) {
                TextButton(onClick = { dismissDialog { onDismiss() } }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    )
}
