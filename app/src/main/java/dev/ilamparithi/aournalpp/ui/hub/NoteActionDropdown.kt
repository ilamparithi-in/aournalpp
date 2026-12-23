package dev.ilamparithi.aournalpp.ui.hub

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.PushPin
import dev.ilamparithi.aournalpp.ui.common.AppDropdownMenu
import dev.ilamparithi.aournalpp.ui.common.AppDropdownMenuItem
import dev.ilamparithi.aournalpp.ui.common.AppMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.ilamparithi.aournalpp.R

/**
 * Standard context action dropdown menu for Note cards and items.
 */
@Composable
fun NoteActionDropdown(
    expanded: Boolean,
    isPinned: Boolean = false,
    onDismiss: () -> Unit,
    onOpenAs: (() -> Unit)? = null,
    onTogglePin: (() -> Unit)? = null,
    onShareExport: (() -> Unit)? = null,
    onExportPdf: (() -> Unit)? = null,
    onSharePdf: (() -> Unit)? = null,
    onShareXopp: (() -> Unit)? = null,
    onGoToAudio: (() -> Unit)? = null,
    onViewRecordings: (() -> Unit)? = null,
    onShareWithAudio: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onDuplicate: (() -> Unit)? = null,
    onCopyMove: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    AppDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (onOpenAs != null) {
            AppDropdownMenuItem(
                text = { Text(stringResource(R.string.action_open_as)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.FileOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                onClick = { onDismiss(); onOpenAs() }
            )
            AppMenuDefaults.InsetDivider()
        }
        if (onTogglePin != null) {
            AppDropdownMenuItem(
                text = {
                    Text(
                        if (isPinned) stringResource(R.string.action_unpin_note)
                        else stringResource(R.string.action_pin_note)
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (isPinned) Icons.Outlined.PushPin else Icons.Default.PushPin,
                        contentDescription = null,
                        tint = if (isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                onClick = { onDismiss(); onTogglePin() }
            )
            AppMenuDefaults.InsetDivider()
        }
        if (onShareExport != null) {
            AppDropdownMenuItem(
                text = { Text(stringResource(R.string.action_share_export)) },
                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                onClick = { onDismiss(); onShareExport() }
            )
        } else {
            if (onExportPdf != null) {
                AppDropdownMenuItem(
                    text = { Text(stringResource(R.string.action_export_pdf)) },
                    leadingIcon = { Icon(Icons.Default.FileDownload, contentDescription = null) },
                    onClick = { onDismiss(); onExportPdf() }
                )
            }
            if (onSharePdf != null) {
                AppDropdownMenuItem(
                    text = { Text(stringResource(R.string.action_share)) },
                    leadingIcon = { Icon(Icons.Default.PictureAsPdf, contentDescription = null) },
                    onClick = { onDismiss(); onSharePdf() }
                )
            }
            if (onShareXopp != null) {
                AppDropdownMenuItem(
                    text = { Text(stringResource(R.string.action_share_note)) },
                    leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                    onClick = { onDismiss(); onShareXopp() }
                )
            }
        }
        if (onGoToAudio != null || onViewRecordings != null || onShareWithAudio != null) {
            AppMenuDefaults.InsetDivider()
            if (onGoToAudio != null) {
                AppDropdownMenuItem(
                    text = { Text(stringResource(R.string.action_go_to_audio)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Headphones,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    onClick = { onDismiss(); onGoToAudio() }
                )
            }
            if (onViewRecordings != null) {
                AppDropdownMenuItem(
                    text = { Text(stringResource(R.string.action_view_recordings)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.GraphicEq,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    onClick = { onDismiss(); onViewRecordings() }
                )
            }
            if (onShareWithAudio != null) {
                AppDropdownMenuItem(
                    text = { Text(stringResource(R.string.action_share_note_with_audio)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.FolderZip,
                            contentDescription = null
                        )
                    },
                    onClick = { onDismiss(); onShareWithAudio() }
                )
            }
        }
        if (onRename != null) {
            AppMenuDefaults.InsetDivider()
            AppDropdownMenuItem(
                text = { Text(stringResource(R.string.action_rename)) },
                leadingIcon = { Icon(Icons.Default.DriveFileRenameOutline, contentDescription = null) },
                onClick = { onDismiss(); onRename() }
            )
        }
        if (onDuplicate != null) {
            AppDropdownMenuItem(
                text = { Text(stringResource(R.string.action_duplicate)) },
                leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                onClick = { onDismiss(); onDuplicate() }
            )
        }
        if (onCopyMove != null) {
            AppDropdownMenuItem(
                text = { Text(stringResource(R.string.action_copy_move)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null) },
                onClick = { onDismiss(); onCopyMove() }
            )
        }
        if (onDelete != null) {
            AppMenuDefaults.InsetDivider()
            AppDropdownMenuItem(
                text = { Text(stringResource(R.string.action_move_to_trash), color = MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                onClick = { onDismiss(); onDelete() }
            )
        }
    }
}

/**
 * Backwards compatibility alias for NoteActionDropdown.
 */
@Composable
fun StandardNoteActionDropdown(
    expanded: Boolean,
    isPinned: Boolean = false,
    onDismiss: () -> Unit,
    onOpenAs: (() -> Unit)? = null,
    onTogglePin: (() -> Unit)? = null,
    onShareExport: (() -> Unit)? = null,
    onExportPdf: (() -> Unit)? = null,
    onSharePdf: (() -> Unit)? = null,
    onShareXopp: (() -> Unit)? = null,
    onGoToAudio: (() -> Unit)? = null,
    onViewRecordings: (() -> Unit)? = null,
    onShareWithAudio: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onDuplicate: (() -> Unit)? = null,
    onCopyMove: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) = NoteActionDropdown(
    expanded = expanded,
    isPinned = isPinned,
    onDismiss = onDismiss,
    onOpenAs = onOpenAs,
    onTogglePin = onTogglePin,
    onShareExport = onShareExport,
    onExportPdf = onExportPdf,
    onSharePdf = onSharePdf,
    onShareXopp = onShareXopp,
    onGoToAudio = onGoToAudio,
    onViewRecordings = onViewRecordings,
    onShareWithAudio = onShareWithAudio,
    onRename = onRename,
    onDuplicate = onDuplicate,
    onCopyMove = onCopyMove,
    onDelete = onDelete
)
