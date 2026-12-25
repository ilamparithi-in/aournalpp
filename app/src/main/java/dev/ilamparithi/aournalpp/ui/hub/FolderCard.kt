package dev.ilamparithi.aournalpp.ui.hub

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Emergency
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import dev.ilamparithi.aournalpp.ui.common.AppDropdownMenu
import dev.ilamparithi.aournalpp.ui.common.AppDropdownMenuItem
import dev.ilamparithi.aournalpp.ui.common.AppMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.model.FolderItem
import dev.ilamparithi.aournalpp.ui.InteractiveMarqueeText
import dev.ilamparithi.aournalpp.utils.AccessibilityUtils
import dev.ilamparithi.aournalpp.utils.minTouchTarget

@Composable
fun FolderCard(
    folder: FolderItem,
    isGridView: Boolean = true,
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    showActionsMenu: Boolean = true,
    onFolderClick: (FolderItem) -> Unit,
    onFolderLongClick: (FolderItem) -> Unit = {},
    onTogglePin: (FolderItem) -> Unit = {},
    onToggleExcludeRecents: (FolderItem) -> Unit = {},
    onRename: (FolderItem) -> Unit = {},
    onCopyMove: ((FolderItem) -> Unit)? = null,
    onMapToCloud: (FolderItem) -> Unit = {},
    onCustomize: (FolderItem) -> Unit = {},
    onShare: (FolderItem) -> Unit = {},
    onDelete: (FolderItem) -> Unit = {},
    modifier: Modifier = Modifier,
    actionLabels: FolderActionLabels = rememberFolderActionLabels()
) {
    var showFolderMenu by remember { mutableStateOf(false) }
    val effectiveColorHex = folder.effectiveColorHex

    val a11yFolderDescription = remember(folder) {
        AccessibilityUtils.buildFolderCardA11yDescription(
            folderName = folder.name,
            noteCount = folder.itemCount,
            isPinned = folder.isPinned,
            isExcludedFromRecents = folder.isExcludedFromRecents,
            role = folder.role ?: folder.iconType,
            audioCount = folder.audioFileCount
        )
    }

    val openFolderActionLabel = actionLabels.open
    val pinFolderActionLabel = if (folder.isPinned) actionLabels.unpin else actionLabels.pin
    val renameFolderActionLabel = actionLabels.rename
    val copyMoveFolderActionLabel = actionLabels.copyMove
    val customizeFolderActionLabel = actionLabels.customize
    val deleteFolderActionLabel = actionLabels.delete

    val handleFolderClick = remember(folder, onFolderClick) { { onFolderClick(folder) } }
    val handleFolderLongClick = remember(folder, onFolderLongClick) { { onFolderLongClick(folder) } }
    val handleTogglePin = remember(folder, onTogglePin) { { onTogglePin(folder) } }
    val handleToggleExcludeRecents = remember(folder, onToggleExcludeRecents) { { onToggleExcludeRecents(folder) } }
    val handleRename = remember(folder, onRename) { { onRename(folder) } }
    val handleCopyMove = remember(folder, onCopyMove) { onCopyMove?.let { action -> { action(folder) } } }
    val handleMapToCloud = remember(folder, onMapToCloud) { { onMapToCloud(folder) } }
    val handleCustomize = remember(folder, onCustomize) { { onCustomize(folder) } }
    val handleShare = remember(folder, onShare) { { onShare(folder) } }
    val handleDelete = remember(folder, onDelete) { { onDelete(folder) } }

    val customActionsList = remember(
        folder, showActionsMenu, handleFolderClick, handleTogglePin,
        handleRename, handleCopyMove, handleCustomize, handleDelete
    ) {
        buildList {
            add(CustomAccessibilityAction(openFolderActionLabel) {
                handleFolderClick()
                true
            })
            if (showActionsMenu) {
                add(CustomAccessibilityAction(pinFolderActionLabel) {
                    handleTogglePin()
                    true
                })
                add(CustomAccessibilityAction(renameFolderActionLabel) {
                    handleRename()
                    true
                })
                handleCopyMove?.let { copyMove ->
                    add(CustomAccessibilityAction(copyMoveFolderActionLabel) {
                        copyMove()
                        true
                    })
                }
                add(CustomAccessibilityAction(customizeFolderActionLabel) {
                    handleCustomize()
                    true
                })
                add(CustomAccessibilityAction(deleteFolderActionLabel) {
                    handleDelete()
                    true
                })
            }
        }
    }

    dev.ilamparithi.aournalpp.ui.theme.FolderAccentTheme(
        colorHex = effectiveColorHex
    ) {
        val accentColor = MaterialTheme.colorScheme.primary
        Card(
            modifier = modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    this.contentDescription = a11yFolderDescription
                    customActions = customActionsList
                }
                .combinedClickable(
                    onClick = handleFolderClick,
                    onLongClick = handleFolderLongClick
                ),
            shape = RoundedCornerShape(if (isGridView) 16.dp else 12.dp),
            colors = CardDefaults.cardColors(
                containerColor = when {
                    isSelectionMode && isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
                    !effectiveColorHex.isNullOrBlank() && dev.ilamparithi.aournalpp.ui.theme.LocalFolderAccentThemeActive.current ->
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                            .compositeOver(MaterialTheme.colorScheme.surfaceContainer)
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                }
            ),
            border = if (isSelectionMode && isSelected) {
                BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
            } else if (!effectiveColorHex.isNullOrBlank() && dev.ilamparithi.aournalpp.ui.theme.LocalFolderAccentThemeActive.current) {
                BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
            } else {
                null
            }
        ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(if (isGridView) 12.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier.size(if (isGridView) 36.dp else 40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (!folder.iconEmoji.isNullOrBlank()) {
                        Text(
                            text = folder.iconEmoji,
                            fontSize = if (isGridView) 24.sp else 28.sp,
                            textAlign = TextAlign.Center
                        )
                    } else if (folder.iconType == "emergency" || folder.isEmergencyFolder) {
                        Icon(
                            imageVector = Icons.Default.Emergency,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(if (isGridView) 28.dp else 32.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(if (isGridView) 28.dp else 32.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InteractiveMarqueeText(
                            text = folder.name,
                            style = if (isGridView) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (folder.isPinned) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Default.PushPin,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    val subtitleText = if (folder.role == "audio" || folder.iconType == "audio") {
                        when {
                            folder.itemCount > 0 && folder.audioFileCount > 0 ->
                                "${pluralStringResource(R.plurals.hub_folder_notes_count, folder.itemCount, folder.itemCount)} · ${pluralStringResource(R.plurals.hub_folder_audio_files_count, folder.audioFileCount, folder.audioFileCount)}"
                            folder.itemCount > 0 ->
                                pluralStringResource(R.plurals.hub_folder_notes_count, folder.itemCount, folder.itemCount)
                            else ->
                                pluralStringResource(R.plurals.hub_folder_audio_files_count, folder.audioFileCount, folder.audioFileCount)
                        }
                    } else {
                        pluralStringResource(
                            R.plurals.hub_folder_notes_count,
                            folder.itemCount,
                            folder.itemCount
                        )
                    }
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (isSelectionMode && !isGridView) {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        SelectionCheckboxBadge(
                            isSelected = isSelected,
                            size = 26.dp
                        )
                    }
                } else if (showActionsMenu && !isSelectionMode) {
                    Box(
                        modifier = Modifier.size(if (isGridView) 24.dp else 40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        IconButton(
                            onClick = { showFolderMenu = true },
                            modifier = Modifier.size(if (isGridView) 24.dp else 32.dp).minTouchTarget()
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = actionLabels.details,
                                modifier = Modifier.size(if (isGridView) 18.dp else 20.dp)
                            )
                        }
                        AppDropdownMenu(
                            expanded = showFolderMenu,
                            onDismissRequest = { showFolderMenu = false }
                        ) {
                            AppDropdownMenuItem(
                                text = { Text(if (folder.isPinned) "Unpin from Top" else "Pin to Top") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.PushPin,
                                        contentDescription = null,
                                        tint = if (folder.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    showFolderMenu = false
                                    handleTogglePin()
                                }
                            )
                            AppDropdownMenuItem(
                                text = { Text(if (folder.isExcludedFromRecents) "Show in Recent Notes" else "Hide from Recent Notes") },
                                leadingIcon = {
                                    Icon(
                                        if (folder.isExcludedFromRecents) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showFolderMenu = false
                                    handleToggleExcludeRecents()
                                }
                            )
                            AppDropdownMenuItem(
                                text = { Text("Rename Folder...") },
                                leadingIcon = { Icon(Icons.Default.DriveFileRenameOutline, contentDescription = null) },
                                onClick = {
                                    showFolderMenu = false
                                    handleRename()
                                }
                            )
                            if (handleCopyMove != null) {
                                AppDropdownMenuItem(
                                    text = { Text("Copy / Move...") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null) },
                                    onClick = {
                                        showFolderMenu = false
                                        handleCopyMove()
                                    }
                                )
                            }
                            AppDropdownMenuItem(
                                text = { Text("Map to Cloud...") },
                                leadingIcon = { Icon(Icons.Default.CloudSync, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    showFolderMenu = false
                                    handleMapToCloud()
                                }
                            )
                            AppDropdownMenuItem(
                                text = { Text("Customize Icon & Color") },
                                leadingIcon = { Icon(Icons.Default.ColorLens, contentDescription = null) },
                                onClick = {
                                    showFolderMenu = false
                                    handleCustomize()
                                }
                            )
                            AppDropdownMenuItem(
                                text = { Text("Share / Export...") },
                                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                                onClick = {
                                    showFolderMenu = false
                                    handleShare()
                                }
                            )
                            AppMenuDefaults.InsetDivider()
                            AppDropdownMenuItem(
                                text = { Text(stringResource(R.string.action_move_to_trash), color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    showFolderMenu = false
                                    handleDelete()
                                }
                            )
                        }
                    }
                } else if (!isSelectionMode && !isGridView) {
                    Box(
                        modifier = Modifier.size(40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.size(if (isGridView) 4.dp else 24.dp))
                }
            }
            
            if (isSelectionMode && isGridView) {
                SelectionCheckboxBadge(
                    isSelected = isSelected,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                    size = 26.dp
                )
            }
        }
    }
    }
}

/**
 * Backward-compatible parameterless callback overload for callers outside DocumentHubScreen.
 */
@Composable
fun FolderCard(
    folder: FolderItem,
    isGridView: Boolean = true,
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    showActionsMenu: Boolean = true,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onTogglePin: () -> Unit = {},
    onToggleExcludeRecents: () -> Unit = {},
    onRename: () -> Unit = {},
    onCopyMove: (() -> Unit)? = null,
    onMapToCloud: () -> Unit = {},
    onCustomize: () -> Unit = {},
    onShare: () -> Unit = {},
    onDelete: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    FolderCard(
        folder = folder,
        isGridView = isGridView,
        isSelected = isSelected,
        isSelectionMode = isSelectionMode,
        showActionsMenu = showActionsMenu,
        onFolderClick = { onClick() },
        onFolderLongClick = { onLongClick() },
        onTogglePin = { onTogglePin() },
        onToggleExcludeRecents = { onToggleExcludeRecents() },
        onRename = { onRename() },
        onCopyMove = onCopyMove?.let { action -> { action() } },
        onMapToCloud = { onMapToCloud() },
        onCustomize = { onCustomize() },
        onShare = { onShare() },
        onDelete = { onDelete() },
        modifier = modifier
    )
}
