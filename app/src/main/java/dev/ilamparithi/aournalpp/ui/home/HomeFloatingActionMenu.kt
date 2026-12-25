package dev.ilamparithi.aournalpp.ui.home

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.ui.common.AppFabContainerMenu
import dev.ilamparithi.aournalpp.ui.common.FabMenuAction

/**
 * Persistent container-transform Floating Action Menu for the Home screen.
 * The primary Edit FAB morphs horizontally into the "New Note" pill while the action sheet
 * expands upward to reveal Create Folder and Open File (matching M3 transition patterns).
 */
@Composable
fun HomeFloatingActionMenu(
    isExpanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onCreateFolderClick: () -> Unit,
    onOpenFileClick: () -> Unit,
    onCreateNoteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AppFabContainerMenu(
        isExpanded = isExpanded,
        onExpandedChange = onExpandedChange,
        primaryIcon = Icons.Default.Edit,
        primaryLabel = stringResource(R.string.hub_create_note),
        primaryContentDescription = stringResource(R.string.cd_expand_doc_actions),
        onPrimaryAction = onCreateNoteClick,
        secondaryActions = listOf(
            FabMenuAction(
                icon = Icons.Default.CreateNewFolder,
                label = stringResource(R.string.hub_create_folder),
                onClick = onCreateFolderClick
            ),
            FabMenuAction(
                icon = Icons.Default.FileOpen,
                label = stringResource(R.string.action_open),
                onClick = onOpenFileClick
            )
        ),
        scrimColor = Color.Black,
        modifier = modifier
    )
}
