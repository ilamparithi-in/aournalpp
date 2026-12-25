package dev.ilamparithi.aournalpp.ui.hub.dialog

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import dev.ilamparithi.aournalpp.ui.common.AppAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.model.NoteDocument
import dev.ilamparithi.aournalpp.ui.AppDialogDefaults
import dev.ilamparithi.aournalpp.ui.promptWidth
import dev.ilamparithi.aournalpp.utils.FormatUtils
import dev.ilamparithi.aournalpp.utils.minTouchTarget

@Composable
fun DeleteNoteDialog(
    note: NoteDocument,
    isViewingTrash: Boolean,
    onDismiss: () -> Unit,
    onConfirmDelete: (doNotAskAgain: Boolean) -> Unit
) {
    var doNotAskAgain by remember(note, isViewingTrash) { mutableStateOf(false) }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        properties = AppDialogDefaults.Properties,
        modifier = Modifier.promptWidth(),
        icon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = {
            Text(
                if (isViewingTrash) stringResource(R.string.dialog_delete_permanent_title)
                else stringResource(R.string.dialog_delete_note_title),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            if (isViewingTrash) {
                Text("Permanently delete \"${note.title}\"? This action cannot be undone.")
            } else {
                val stateSelected = stringResource(R.string.state_selected)
                val stateNotSelected = stringResource(R.string.state_not_selected)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(stringResource(R.string.dialog_delete_note_body, note.title))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .minTouchTarget()
                            .semantics(mergeDescendants = true) {
                                role = Role.Checkbox
                                stateDescription = if (doNotAskAgain) stateSelected else stateNotSelected
                            }
                            .clickable { doNotAskAgain = !doNotAskAgain }
                            .padding(vertical = 4.dp, horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = doNotAskAgain,
                            onCheckedChange = null,
                            colors = CheckboxDefaults.colors(
                                checkedColor = MaterialTheme.colorScheme.primary
                            )
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.dialog_do_not_ask_again),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        },
        confirmButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                onClick = { dismissDialog { onConfirmDelete(!isViewingTrash && doNotAskAgain) } }
            ) {
                Text(
                    if (isViewingTrash) stringResource(R.string.action_delete_permanent)
                    else stringResource(R.string.action_move_to_trash)
                )
            }
        },
        dismissButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current

            TextButton(onClick = { dismissDialog { onDismiss() } }) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun BatchDeletePermanentDialog(
    selectedCount: Int,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    AppAlertDialog(
        onDismissRequest = onDismiss,
        properties = AppDialogDefaults.Properties,
        modifier = Modifier.promptWidth(),
        icon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(stringResource(R.string.dialog_delete_permanent_title), fontWeight = FontWeight.Bold) },
        text = {
            Text(
                pluralStringResource(
                    R.plurals.dialog_delete_multi_body,
                    selectedCount,
                    selectedCount
                )
            )
        },
        confirmButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                onClick = { dismissDialog { onConfirmDelete() } }
            ) {
                Text(stringResource(R.string.action_delete_permanent))
            }
        },
        dismissButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current

            TextButton(onClick = { dismissDialog { onDismiss() } }) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun EmptyTrashConfirmDialog(
    onDismiss: () -> Unit,
    onConfirmEmpty: () -> Unit
) {
    AppAlertDialog(
        onDismissRequest = onDismiss,
        properties = AppDialogDefaults.Properties,
        modifier = Modifier.promptWidth(),
        icon = { Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(stringResource(R.string.dialog_empty_trash_title), fontWeight = FontWeight.Bold) },
        text = {
            Text(stringResource(R.string.dialog_empty_trash_body))
        },
        confirmButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                onClick = { dismissDialog { onConfirmEmpty() } }
            ) {
                Text(stringResource(R.string.hub_menu_empty_trash))
            }
        },
        dismissButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current

            TextButton(onClick = { dismissDialog { onDismiss() } }) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun RenameNoteDialog(
    note: NoteDocument,
    onDismiss: () -> Unit,
    onRename: (newTitle: String) -> Unit
) {
    var renameInputText by remember(note) { mutableStateOf(note.title) }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        properties = AppDialogDefaults.Properties,
        modifier = Modifier.promptWidth(),
        title = { Text(stringResource(R.string.dialog_rename_title), fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = renameInputText,
                onValueChange = { renameInputText = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    autoCorrectEnabled = true,
                    imeAction = ImeAction.Done
                ),
                label = { Text(stringResource(R.string.dialog_note_name_hint)) },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
            Button(onClick = {
                val trimmed = renameInputText.trim()
                if (trimmed.isNotBlank()) {
                    dismissDialog { onRename(trimmed) }
                }
            }) {
                Text(stringResource(R.string.action_rename))
            }
        },
        dismissButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current

            TextButton(onClick = { dismissDialog { onDismiss() } }) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

/**
 * Confirmation dialog for cleaning up unmodified empty notes (either moving them to Trash
 * from Document Hub / Settings, or permanently deleting them when [isPermanentDelete] is true
 * inside the Trash view). Notes are pre-selected.
 */
@Composable
fun EmptyNotesCleanupDialog(
    emptyNotes: List<NoteDocument>,
    isPermanentDelete: Boolean = false,
    onDismiss: () -> Unit,
    onConfirmCleanup: (selectedNotes: List<NoteDocument>) -> Unit
) {
    val selectedPaths = remember(emptyNotes) {
        mutableStateListOf<String>().apply {
            addAll(emptyNotes.map { it.path })
        }
    }
    val selectedNotes = remember(emptyNotes, selectedPaths.size) {
        emptyNotes.filter { it.path in selectedPaths }
    }
    val totalSizeFormatted = remember(emptyNotes) {
        FormatUtils.formatFileSize(emptyNotes.sumOf { it.sizeBytes })
    }
    val stateSelected = stringResource(R.string.state_selected)
    val stateNotSelected = stringResource(R.string.state_not_selected)

    AppAlertDialog(
        onDismissRequest = onDismiss,
        properties = AppDialogDefaults.Properties,
        modifier = Modifier.promptWidth(),
        icon = {
            Icon(
                imageVector = Icons.Default.DeleteSweep,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = {
            Text(
                text = stringResource(
                    if (isPermanentDelete) R.string.dialog_cleanup_empty_notes_trash_title
                    else R.string.dialog_cleanup_empty_notes_title
                ),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = pluralStringResource(
                        if (isPermanentDelete) R.plurals.dialog_cleanup_empty_notes_trash_summary
                        else R.plurals.dialog_cleanup_empty_notes_summary,
                        emptyNotes.size,
                        emptyNotes.size,
                        totalSizeFormatted
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = stringResource(
                        if (isPermanentDelete) R.string.dialog_cleanup_empty_notes_trash_hint
                        else R.string.dialog_cleanup_empty_notes_hint
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                ) {
                    items(emptyNotes, key = { it.path }) { note ->
                        val isChecked = note.path in selectedPaths
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .minTouchTarget()
                                .semantics(mergeDescendants = true) {
                                    role = Role.Checkbox
                                    stateDescription = if (isChecked) stateSelected else stateNotSelected
                                }
                                .clickable {
                                    if (isChecked) selectedPaths.remove(note.path)
                                    else selectedPaths.add(note.path)
                                }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = null,
                                colors = CheckboxDefaults.colors(
                                    checkedColor = MaterialTheme.colorScheme.primary
                                )
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = note.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isPermanentDelete) {
                                        "${note.lastModifiedFormatted} • ${note.sizeFormatted}"
                                    } else {
                                        "${note.folder} • ${note.sizeFormatted}"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                }
            }
        },
        confirmButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
            Button(
                enabled = selectedNotes.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                onClick = { dismissDialog { onConfirmCleanup(selectedNotes) } }
            ) {
                Text(
                    stringResource(
                        if (isPermanentDelete) R.string.action_delete_selected_permanently
                        else R.string.action_move_selected_to_trash,
                        selectedNotes.size
                    )
                )
            }
        },
        dismissButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current

            TextButton(onClick = { dismissDialog { onDismiss() } }) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
