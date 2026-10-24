package dev.ilamparithi.aournalpp.ui.hub

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.model.NoteDocument
import dev.ilamparithi.aournalpp.model.NoteFileType
import dev.ilamparithi.aournalpp.runtime.PdfExportManager
import dev.ilamparithi.aournalpp.ui.FileTypePill
import dev.ilamparithi.aournalpp.ui.InteractiveMarqueeText
import dev.ilamparithi.aournalpp.ui.common.AppIconButton
import dev.ilamparithi.aournalpp.utils.AccessibilityUtils

@Composable
fun ExpressiveNoteCard(
    note: NoteDocument,
    isGridView: Boolean,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    isTrashMode: Boolean,
    pdfExportManager: PdfExportManager,
    onNoteClick: (NoteDocument) -> Unit,
    onNoteLongClick: (NoteDocument) -> Unit,
    onOpenAs: ((NoteDocument) -> Unit)? = null,
    onTogglePin: (NoteDocument) -> Unit = {},
    onShareExport: ((NoteDocument) -> Unit)? = null,
    onExportPdf: ((NoteDocument) -> Unit)? = null,
    onSharePdf: ((NoteDocument) -> Unit)? = null,
    onShareXopp: ((NoteDocument) -> Unit)? = null,
    onRename: (NoteDocument) -> Unit = {},
    onDuplicate: (NoteDocument) -> Unit = {},
    onCopyMove: ((NoteDocument) -> Unit)? = null,
    onDelete: (NoteDocument) -> Unit = {},
    onRestore: ((NoteDocument) -> Unit)? = null,
    thumbnailManager: dev.ilamparithi.aournalpp.utils.IThumbnailManager = dev.ilamparithi.aournalpp.utils.LocalThumbnailManager.current
) {
    val context = LocalContext.current
    var showMenu by remember { mutableStateOf(false) }
    val onOpenMenu = remember { { showMenu = true } }
    val onDismissMenu = remember { { showMenu = false } }

    val thumbnailImage by produceState<ImageBitmap?>(
        initialValue = if (isGridView) (thumbnailManager.getCachedThumbnail(note.file, note.lastModifiedMs)
            ?: thumbnailManager.getCachedEmbeddedPreview(note.file, note.lastModifiedMs))
        else (thumbnailManager.getCachedEmbeddedPreview(note.file, note.lastModifiedMs)
            ?: thumbnailManager.getCachedThumbnail(note.file, note.lastModifiedMs)),
        key1 = note.path,
        key2 = note.lastModifiedMs,
        key3 = isGridView
    ) {
        val cached = if (isGridView) (thumbnailManager.getCachedThumbnail(note.file, note.lastModifiedMs)
            ?: thumbnailManager.getCachedEmbeddedPreview(note.file, note.lastModifiedMs))
        else (thumbnailManager.getCachedEmbeddedPreview(note.file, note.lastModifiedMs)
            ?: thumbnailManager.getCachedThumbnail(note.file, note.lastModifiedMs))
        if (cached != null) {
            value = cached
            return@produceState
        }
        if (note.fileType == NoteFileType.XOPP || note.fileType == NoteFileType.XOJ) {
            val emb = thumbnailManager.getOrCreateEmbeddedPreviewBitmap(note.file, note.lastModifiedMs)
            if (emb != null) {
                value = emb
                if (!isGridView) return@produceState
            }
        }
        if (isGridView) {
            val loaded = thumbnailManager.getOrCreateThumbnailBitmap(context, note.file, pdfExportManager, note.lastModifiedMs)
            if (loaded != null) {
                value = loaded
            }
        }
    }

    val cardShape = RoundedCornerShape(16.dp)

    val handleCardClick = remember(note, onNoteClick) { { onNoteClick(note) } }
    val handleCardLongClick = remember(note, onNoteLongClick) { { onNoteLongClick(note) } }
    val handleOpenAs = remember(note, onOpenAs) { onOpenAs?.let { action -> { action(note) } } }
    val handleTogglePin = remember(note, onTogglePin) { { onTogglePin(note) } }
    val handleShareExport = remember(note, onShareExport) { onShareExport?.let { action -> { action(note) } } }
    val handleExportPdf = remember(note, onExportPdf) { onExportPdf?.let { action -> { action(note) } } }
    val handleSharePdf = remember(note, onSharePdf) { onSharePdf?.let { action -> { action(note) } } }
    val handleShareXopp = remember(note, onShareXopp) { onShareXopp?.let { action -> { action(note) } } }
    val handleRename = remember(note, onRename) { { onRename(note) } }
    val handleDuplicate = remember(note, onDuplicate) { { onDuplicate(note) } }
    val handleCopyMove = remember(note, onCopyMove) { onCopyMove?.let { action -> { action(note) } } }
    val handleDelete = remember(note, onDelete) { { onDelete(note) } }
    val handleRestore = remember(note, onRestore) { onRestore?.let { action -> { action(note) } } }

    val callbacks = remember(
        handleCardClick, handleCardLongClick, handleOpenAs, handleTogglePin, handleShareExport, handleExportPdf,
        handleSharePdf, handleShareXopp, handleRename, handleDuplicate, handleCopyMove, handleDelete, handleRestore
    ) {
        NoteCardCallbacks(
            onClick = handleCardClick,
            onLongClick = handleCardLongClick,
            onOpenAs = handleOpenAs,
            onTogglePin = handleTogglePin,
            onShareExport = handleShareExport,
            onExportPdf = handleExportPdf,
            onSharePdf = handleSharePdf,
            onShareXopp = handleShareXopp,
            onRename = handleRename,
            onDuplicate = handleDuplicate,
            onCopyMove = handleCopyMove,
            onDelete = handleDelete,
            onRestore = handleRestore
        )
    }

    val customActionsList = rememberNoteAccessibilityActions(
        note = note,
        isTrashMode = isTrashMode,
        isSelectionMode = isSelectionMode,
        callbacks = callbacks
    )

    val a11yNoteDescription = remember(note, isSelected, isSelectionMode) {
        AccessibilityUtils.buildNoteCardA11yDescription(
            title = note.title,
            fileType = note.fileType,
            folderName = note.folder,
            lastModified = note.fuzzyLastModified,
            isPinned = note.isPinned,
            isSelected = if (isSelectionMode) isSelected else null
        )
    }

    val borderModifier = if (isSelected) {
        Modifier.border(width = 2.5.dp, color = MaterialTheme.colorScheme.primary, shape = cardShape)
    } else {
        Modifier
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                this.contentDescription = a11yNoteDescription
                customActions = customActionsList
            }
            .combinedClickable(
                onClick = handleCardClick,
                onLongClick = handleCardLongClick
            )
            .then(borderModifier),
        shape = cardShape,
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                .compositeOver(MaterialTheme.colorScheme.surface)
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                .compositeOver(MaterialTheme.colorScheme.surface)
        )
    ) {
        if (isGridView) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Thumbnail Preview Header (4:3 aspect ratio)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.35f)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (thumbnailImage != null) {
                        Image(
                            bitmap = thumbnailImage!!,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = when (note.fileType) {
                                NoteFileType.PDF -> Icons.Default.PictureAsPdf
                                NoteFileType.XOJ -> Icons.Default.History
                                else -> Icons.Default.Edit
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(40.dp)
                        )
                    }

                    // Format Badge Overlay
                    FileTypePill(
                        fileType = note.fileType,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                    )

                    // Pinned Badge Overlay (Top Right, when not selecting)
                    if (note.isPinned && !isSelectionMode) {
                        PinnedBadge(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp),
                            size = 26.dp
                        )
                    }

                    // Selection Checkbox Badge Overlay
                    if (isSelectionMode) {
                        SelectionCheckboxBadge(
                            isSelected = isSelected,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp),
                            size = 26.dp
                        )
                    }

                    // Autosave Available Badge (Bottom of Thumbnail, above Info section)
                    if (note.autosaveInfo != null) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(8.dp)
                                .background(
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f),
                                    RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.History,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "Autosave Available",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                // Card Body
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        InteractiveMarqueeText(
                            text = note.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )

                        if (!isSelectionMode && !isTrashMode) {
                            Box {
                                val moreOptionsLabel = stringResource(R.string.action_details)
                                AppIconButton(
                                    onClick = onOpenMenu,
                                    tooltip = moreOptionsLabel,
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(Icons.Default.MoreVert, contentDescription = moreOptionsLabel, modifier = Modifier.size(18.dp))
                                }
                                NoteActionDropdown(
                                    expanded = showMenu,
                                    isPinned = note.isPinned,
                                    onDismiss = onDismissMenu,
                                    onOpenAs = handleOpenAs,
                                    onTogglePin = handleTogglePin,
                                    onShareExport = handleShareExport,
                                    onExportPdf = handleExportPdf,
                                    onSharePdf = handleSharePdf,
                                    onShareXopp = handleShareXopp,
                                    onRename = handleRename,
                                    onDuplicate = handleDuplicate,
                                    onCopyMove = handleCopyMove,
                                    onDelete = handleDelete
                                )
                            }
                        } else if (isTrashMode && onRestore != null) {
                            val restoreLabel = stringResource(R.string.action_restore)
                            AppIconButton(
                                onClick = handleRestore ?: {},
                                tooltip = restoreLabel,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Default.Restore, contentDescription = restoreLabel, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = note.lastModifiedFormatted,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Text("•", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                        Text(
                            text = note.sizeFormatted,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        } else {
            // Horizontal List Mode
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val listDisplayImage = thumbnailImage
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (listDisplayImage != null) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            else MaterialTheme.colorScheme.primaryContainer
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (listDisplayImage != null) {
                        Image(
                            bitmap = listDisplayImage,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = when (note.fileType) {
                                NoteFileType.PDF -> Icons.Default.PictureAsPdf
                                NoteFileType.XOJ -> Icons.Default.History
                                else -> Icons.Default.Edit
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InteractiveMarqueeText(
                            text = note.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        FileTypePill(
                            fileType = note.fileType,
                            cornerRadius = 4.dp,
                            fontSize = 9f
                        )
                        if (note.isPinned) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(Icons.Default.PushPin, contentDescription = "Pinned", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = note.lastModifiedFormatted,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Text("·", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                        Text(
                            text = note.sizeFormatted,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }

                if (isSelectionMode) {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        SelectionCheckboxBadge(
                            isSelected = isSelected,
                            size = 26.dp
                        )
                    }
                } else if (isTrashMode && onRestore != null) {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val restoreLabel = stringResource(R.string.action_restore)
                        AppIconButton(
                            onClick = handleRestore ?: {},
                            tooltip = restoreLabel,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Default.Restore, contentDescription = restoreLabel, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                } else if (!isTrashMode) {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val moreOptionsLabel = stringResource(R.string.action_details)
                        AppIconButton(
                            onClick = onOpenMenu,
                            tooltip = moreOptionsLabel
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = moreOptionsLabel)
                        }
                        NoteActionDropdown(
                            expanded = showMenu,
                            isPinned = note.isPinned,
                            onDismiss = onDismissMenu,
                            onOpenAs = handleOpenAs,
                            onTogglePin = handleTogglePin,
                            onShareExport = handleShareExport,
                            onExportPdf = handleExportPdf,
                            onSharePdf = handleSharePdf,
                            onShareXopp = handleShareXopp,
                            onRename = handleRename,
                            onDuplicate = handleDuplicate,
                            onCopyMove = handleCopyMove,
                            onDelete = handleDelete
                        )
                    }
                }
            }
        }
    }
}

/**
 * Backward-compatible parameterless callback overload for callers outside DocumentHubScreen.
 */
@Composable
fun ExpressiveNoteCard(
    note: NoteDocument,
    isGridView: Boolean,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    isTrashMode: Boolean,
    pdfExportManager: PdfExportManager,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onOpenAs: (() -> Unit)? = null,
    onTogglePin: () -> Unit = {},
    onShareExport: (() -> Unit)? = null,
    onExportPdf: (() -> Unit)? = null,
    onSharePdf: (() -> Unit)? = null,
    onShareXopp: (() -> Unit)? = null,
    onRename: () -> Unit = {},
    onDuplicate: () -> Unit = {},
    onCopyMove: (() -> Unit)? = null,
    onDelete: () -> Unit = {},
    onRestore: (() -> Unit)? = null,
    thumbnailManager: dev.ilamparithi.aournalpp.utils.IThumbnailManager = dev.ilamparithi.aournalpp.utils.LocalThumbnailManager.current
) {
    ExpressiveNoteCard(
        note = note,
        isGridView = isGridView,
        isSelected = isSelected,
        isSelectionMode = isSelectionMode,
        isTrashMode = isTrashMode,
        pdfExportManager = pdfExportManager,
        onNoteClick = { onClick() },
        onNoteLongClick = { onLongClick() },
        onOpenAs = onOpenAs?.let { action -> { action() } },
        onTogglePin = { onTogglePin() },
        onShareExport = onShareExport?.let { action -> { action() } },
        onExportPdf = onExportPdf?.let { action -> { action() } },
        onSharePdf = onSharePdf?.let { action -> { action() } },
        onShareXopp = onShareXopp?.let { action -> { action() } },
        onRename = { onRename() },
        onDuplicate = { onDuplicate() },
        onCopyMove = onCopyMove?.let { action -> { action() } },
        onDelete = { onDelete() },
        onRestore = onRestore?.let { action -> { action() } },
        thumbnailManager = thumbnailManager
    )
}
