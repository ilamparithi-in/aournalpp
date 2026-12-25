package dev.ilamparithi.aournalpp.ui.hub

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.ui.common.AppFabContainerMenu
import dev.ilamparithi.aournalpp.ui.common.FabMenuAction

/**
 * Persistent container-transform Floating Action Menu for the Document Hub screen.
 * Reuses [AppFabContainerMenu] so Home, Document Hub, and Cloud share identical M3 motion
 * and reduced-motion behavior.
 */
@Composable
fun DocumentHubFab(
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    onCreateFolderClick: () -> Unit,
    onOpenFileClick: () -> Unit,
    onCreateNoteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AppFabContainerMenu(
        isExpanded = isExpanded,
        onExpandedChange = { next ->
            if (next != isExpanded) {
                onToggleExpanded()
            }
        },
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
        modifier = modifier
    )
}
