package dev.ilamparithi.aournalpp.ui

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.core.graphics.toColorInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Emergency
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ilamparithi.aournalpp.model.NoteDocument
import dev.ilamparithi.aournalpp.model.NoteFileType
import dev.ilamparithi.aournalpp.ui.hub.NoteActionDropdown
import dev.ilamparithi.aournalpp.ui.hub.NoteActionLabels
import dev.ilamparithi.aournalpp.ui.hub.NoteCardCallbacks
import dev.ilamparithi.aournalpp.ui.hub.PinnedBadge
import dev.ilamparithi.aournalpp.ui.hub.SelectionCheckboxBadge
import dev.ilamparithi.aournalpp.ui.hub.rememberNoteActionLabels
import dev.ilamparithi.aournalpp.ui.hub.rememberNoteCardSemantics
import dev.ilamparithi.aournalpp.ui.hub.rememberNoteThumbnail
import dev.ilamparithi.aournalpp.runtime.PdfExportManager
import dev.ilamparithi.aournalpp.ui.preview.floatingPreviewLongPress
import dev.ilamparithi.aournalpp.utils.ThumbnailManager

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import dev.ilamparithi.aournalpp.utils.AccessibilityUtils
import dev.ilamparithi.aournalpp.utils.minTouchTarget

/**
 * Standardized Note Card Composable.
 * Unifies the visual design across Collage, Gallery, Recents Carousel, and Files Hub Grid:
 * - Full-card high-quality thumbnail preview with folder accent border & shadow
 * - Top-Left: Standardized [FileTypePill] (.xopp / .xoj / .pdf)
 * - Top-Right: Leveled Action Bar containing Pinned PushPin indicator, Selection Checkbox, and 3-dot Options button
 * - Bottom: Floating folder-palette details pill ([FloatingDetailsPill]) with folder icon/emoji, folder name, and modification timestamp
 * - Long press: Radial sweep & persistent turbulence floating preview
 */
/**
 * Standardized Note Card Composable accepting stable `(NoteDocument) -> Unit` callbacks
 * so parent grids/collages never allocate fresh per-card lambdas on recomposition.
 */
@Composable
fun StandardNoteCard(
    note: NoteDocument,
    modifier: Modifier = Modifier,
    pdfExportManager: PdfExportManager,
    shape: Shape = RoundedCornerShape(18.dp),
    initialCornerRadiusDp: Float = 18f,
    onNoteClick: (NoteDocument) -> Unit,
    onNoteLongClick: ((NoteDocument) -> Unit)? = null,
    // Context Action Handlers
    onOpenAs: ((NoteDocument) -> Unit)? = null,
    onTogglePin: ((NoteDocument) -> Unit)? = null,
    onShareExport: ((NoteDocument) -> Unit)? = null,
    onExportPdf: ((NoteDocument) -> Unit)? = null,
    onSharePdf: ((NoteDocument) -> Unit)? = null,
    onShareXopp: ((NoteDocument) -> Unit)? = null,
    onGoToAudio: ((NoteDocument) -> Unit)? = null,
    onViewRecordings: ((NoteDocument) -> Unit)? = null,
    onShareWithAudio: ((NoteDocument) -> Unit)? = null,
    onRename: ((NoteDocument) -> Unit)? = null,
    onDuplicate: ((NoteDocument) -> Unit)? = null,
    onCopyMove: ((NoteDocument) -> Unit)? = null,
    onDelete: ((NoteDocument) -> Unit)? = null,
    onRestore: ((NoteDocument) -> Unit)? = null,
    // State Flags
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    isTrashMode: Boolean = false,
    enableFloatingPreview: Boolean = true,
    highQualityThumbnail: Boolean = false,
    showLastPage: Boolean? = null,
    enableOuterShadow: Boolean = true,
    applyOuterClip: Boolean = true,
    thumbnailManager: dev.ilamparithi.aournalpp.utils.IThumbnailManager = dev.ilamparithi.aournalpp.utils.LocalThumbnailManager.current,
    actionLabels: NoteActionLabels = rememberNoteActionLabels()
) {
    val handleClick = remember(note, onNoteClick) { { onNoteClick(note) } }
    val handleLongClick = remember(note, onNoteLongClick) { onNoteLongClick?.let { action -> { action(note) } } }
    val handleOpenAs = remember(note, onOpenAs) { onOpenAs?.let { action -> { action(note) } } }
    val handleTogglePin = remember(note, onTogglePin) { onTogglePin?.let { action -> { action(note) } } }
    val handleShareExport = remember(note, onShareExport) { onShareExport?.let { action -> { action(note) } } }
    val handleExportPdf = remember(note, onExportPdf) { onExportPdf?.let { action -> { action(note) } } }
    val handleSharePdf = remember(note, onSharePdf) { onSharePdf?.let { action -> { action(note) } } }
    val handleShareXopp = remember(note, onShareXopp) { onShareXopp?.let { action -> { action(note) } } }
    val handleGoToAudio = remember(note, onGoToAudio) { onGoToAudio?.let { action -> { action(note) } } }
    val handleViewRecordings = remember(note, onViewRecordings) { onViewRecordings?.let { action -> { action(note) } } }
    val handleShareWithAudio = remember(note, onShareWithAudio) { onShareWithAudio?.let { action -> { action(note) } } }
    val handleRename = remember(note, onRename) { onRename?.let { action -> { action(note) } } }
    val handleDuplicate = remember(note, onDuplicate) { onDuplicate?.let { action -> { action(note) } } }
    val handleCopyMove = remember(note, onCopyMove) { onCopyMove?.let { action -> { action(note) } } }
    val handleDelete = remember(note, onDelete) { onDelete?.let { action -> { action(note) } } }
    val handleRestore = remember(note, onRestore) { onRestore?.let { action -> { action(note) } } }

    StandardNoteCardInternal(
        note = note,
        modifier = modifier,
        pdfExportManager = pdfExportManager,
        shape = shape,
        initialCornerRadiusDp = initialCornerRadiusDp,
        onClick = handleClick,
        onLongClick = handleLongClick,
        onOpenAs = handleOpenAs,
        onTogglePin = handleTogglePin,
        onShareExport = handleShareExport,
        onExportPdf = handleExportPdf,
        onSharePdf = handleSharePdf,
        onShareXopp = handleShareXopp,
        onGoToAudio = handleGoToAudio,
        onViewRecordings = handleViewRecordings,
        onShareWithAudio = handleShareWithAudio,
        onRename = handleRename,
        onDuplicate = handleDuplicate,
        onCopyMove = handleCopyMove,
        onDelete = handleDelete,
        onRestore = handleRestore,
        isSelected = isSelected,
        isSelectionMode = isSelectionMode,
        isTrashMode = isTrashMode,
        enableFloatingPreview = enableFloatingPreview,
        highQualityThumbnail = highQualityThumbnail,
        showLastPage = showLastPage,
        enableOuterShadow = enableOuterShadow,
        applyOuterClip = applyOuterClip,
        thumbnailManager = thumbnailManager,
        actionLabels = actionLabels
    )
}

@Composable
fun StandardNoteCard(
    note: NoteDocument,
    modifier: Modifier = Modifier,
    pdfExportManager: PdfExportManager,
    shape: Shape = RoundedCornerShape(18.dp),
    initialCornerRadiusDp: Float = 18f,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    // Context Action Handlers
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
    onDelete: (() -> Unit)? = null,
    onRestore: (() -> Unit)? = null,
    // State Flags
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    isTrashMode: Boolean = false,
    enableFloatingPreview: Boolean = true,
    highQualityThumbnail: Boolean = false,
    showLastPage: Boolean? = null,
    enableOuterShadow: Boolean = true,
    applyOuterClip: Boolean = true,
    thumbnailManager: dev.ilamparithi.aournalpp.utils.IThumbnailManager = dev.ilamparithi.aournalpp.utils.LocalThumbnailManager.current,
    actionLabels: NoteActionLabels = rememberNoteActionLabels()
) {
    StandardNoteCardInternal(
        note = note,
        modifier = modifier,
        pdfExportManager = pdfExportManager,
        shape = shape,
        initialCornerRadiusDp = initialCornerRadiusDp,
        onClick = onClick,
        onLongClick = onLongClick,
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
        onDelete = onDelete,
        onRestore = onRestore,
        isSelected = isSelected,
        isSelectionMode = isSelectionMode,
        isTrashMode = isTrashMode,
        enableFloatingPreview = enableFloatingPreview,
        highQualityThumbnail = highQualityThumbnail,
        showLastPage = showLastPage,
        enableOuterShadow = enableOuterShadow,
        applyOuterClip = applyOuterClip,
        thumbnailManager = thumbnailManager,
        actionLabels = actionLabels
    )
}

@Composable
private fun StandardNoteCardInternal(
    note: NoteDocument,
    modifier: Modifier,
    pdfExportManager: PdfExportManager,
    shape: Shape,
    initialCornerRadiusDp: Float,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onOpenAs: (() -> Unit)?,
    onTogglePin: (() -> Unit)?,
    onShareExport: (() -> Unit)?,
    onExportPdf: (() -> Unit)?,
    onSharePdf: (() -> Unit)?,
    onShareXopp: (() -> Unit)?,
    onGoToAudio: (() -> Unit)?,
    onViewRecordings: (() -> Unit)?,
    onShareWithAudio: (() -> Unit)?,
    onRename: (() -> Unit)?,
    onDuplicate: (() -> Unit)?,
    onCopyMove: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    onRestore: (() -> Unit)?,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    isTrashMode: Boolean,
    enableFloatingPreview: Boolean,
    highQualityThumbnail: Boolean,
    showLastPage: Boolean?,
    enableOuterShadow: Boolean,
    applyOuterClip: Boolean,
    thumbnailManager: dev.ilamparithi.aournalpp.utils.IThumbnailManager,
    actionLabels: NoteActionLabels
) {
    var showMenu by remember { mutableStateOf(false) }
    val onOpenMenu = remember { { showMenu = true } }
    val onDismissMenu = remember { { showMenu = false } }
    val effectiveShowLastPage = showLastPage ?: thumbnailManager.showLastPageFlow.collectAsState().value

    val thumbnailImage by rememberNoteThumbnail(
        note = note,
        pdfExportManager = pdfExportManager,
        thumbnailManager = thumbnailManager,
        showLastPage = effectiveShowLastPage,
        preferEmbeddedOnly = false,
        highQuality = highQualityThumbnail
    )
    val thumbnailFile = remember(thumbnailImage, highQualityThumbnail, effectiveShowLastPage) {
        thumbnailManager.getCachedThumbnailFile(
            noteFile = note.file,
            lastModifiedMs = note.lastModifiedMs,
            highQuality = highQualityThumbnail,
            lastPage = effectiveShowLastPage
        )
    }

    val hasActions = onOpenAs != null || onTogglePin != null || onShareExport != null || onExportPdf != null || onSharePdf != null ||
            onShareXopp != null || onRename != null || onDuplicate != null || onCopyMove != null || onDelete != null

    val callbacks = remember(
        onClick, onLongClick, onOpenAs, onTogglePin, onShareExport, onExportPdf,
        onSharePdf, onShareXopp, onGoToAudio, onViewRecordings, onShareWithAudio,
        onRename, onDuplicate, onCopyMove, onDelete, onRestore, note.hasAudio
    ) {
        NoteCardCallbacks(
            onClick = onClick,
            onLongClick = onLongClick,
            onOpenAs = onOpenAs,
            onTogglePin = onTogglePin,
            onShareExport = onShareExport,
            onExportPdf = onExportPdf,
            onSharePdf = onSharePdf,
            onShareXopp = onShareXopp,
            onGoToAudio = onGoToAudio.takeIf { note.hasAudio },
            onViewRecordings = onViewRecordings.takeIf { note.hasAudio },
            onShareWithAudio = onShareWithAudio.takeIf { note.hasAudio },
            onRename = onRename,
            onDuplicate = onDuplicate,
            onCopyMove = onCopyMove,
            onDelete = onDelete,
            onRestore = onRestore
        )
    }

    val semanticsState = rememberNoteCardSemantics(
        note = note,
        isSelected = isSelected,
        isSelectionMode = isSelectionMode,
        isTrashMode = isTrashMode,
        callbacks = callbacks,
        labels = actionLabels
    )

    dev.ilamparithi.aournalpp.ui.theme.FolderAccentTheme(
        colorHex = note.folderColorHex
    ) {
        val folderAccentColor = MaterialTheme.colorScheme.primary
        val isFolderThemed = dev.ilamparithi.aournalpp.ui.theme.LocalFolderAccentThemeActive.current

        val baseModifier = modifier
            .then(if (enableOuterShadow) Modifier.shadow(elevation = 2.dp, shape = shape) else Modifier)
            .then(if (applyOuterClip) Modifier.clip(shape) else Modifier)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(
                width = if (isSelected) 2.5.dp else 1.dp,
                color = when {
                    isSelected -> MaterialTheme.colorScheme.primary
                    isFolderThemed -> MaterialTheme.colorScheme.primary.copy(alpha = 0.32f)
                    else -> folderAccentColor.copy(alpha = 0.25f)
                },
                shape = shape
            )
            .semantics(mergeDescendants = true) {
                role = Role.Button
                this.contentDescription = semanticsState.contentDescription
                customActions = semanticsState.customActions
            }

        val interactiveModifier = if (enableFloatingPreview && !isSelectionMode && !isTrashMode) {
            baseModifier.floatingPreviewLongPress(
                note = note,
                thumbnailFile = thumbnailFile,
                folderColor = folderAccentColor,
                initialCornerRadiusDp = initialCornerRadiusDp,
                onClick = onClick,
                onLongPressFallback = onLongClick
            )
        } else {
            baseModifier.combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
        }

        Box(modifier = interactiveModifier) {
        // 1. Thumbnail Image or Placeholder
        if (thumbnailImage != null) {
            Image(
                bitmap = thumbnailImage!!,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(folderAccentColor.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when (note.fileType) {
                        NoteFileType.PDF -> Icons.Default.PictureAsPdf
                        NoteFileType.XOJ -> Icons.Default.History
                        NoteFileType.OGG -> Icons.Default.Headphones
                        else -> Icons.Default.Description
                    },
                    contentDescription = null,
                    tint = folderAccentColor.copy(alpha = 0.6f),
                    modifier = Modifier.size(48.dp)
                )
            }
        }

        // Selection overlay tint if selected
        if (isSelected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f))
            )
        }

        // 2. Top-Left: Standardized File Type Pill + Optional Audio Badge
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FileTypePill(fileType = note.fileType)
            if (note.isEmpty) {
                NoteEmptyBadge()
            }
            if (note.hasAudio) {
                NoteAudioBadge(
                    audioCount = note.audioCount,
                    missingAudioCount = note.missingAudioCount
                )
            }
        }

        // 3. Top-Right: Leveled Action Bar (Pinned indicator, Selection badge, 3-dot options menu)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Pinned indicator badge (leveled to the left of the 3-dot button)
            if (note.isPinned && !isSelectionMode) {
                PinnedBadge()
            }

            // Selection Checkbox Badge
            if (isSelectionMode) {
                SelectionCheckboxBadge(isSelected = isSelected)
            }

            // 3-dot Options Menu Button
            if (hasActions && !isSelectionMode && !isTrashMode) {
                Box {
                    val moreOptionsLabel = androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.action_details)
                    IconButton(
                        onClick = onOpenMenu,
                        modifier = Modifier.size(28.dp).minTouchTarget()
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.45f),
                            modifier = Modifier.size(28.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = moreOptionsLabel,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    NoteActionDropdown(
                        expanded = showMenu,
                        isPinned = note.isPinned,
                        onDismiss = onDismissMenu,
                        onOpenAs = onOpenAs,
                        onTogglePin = onTogglePin,
                        onShareExport = onShareExport,
                        onExportPdf = onExportPdf,
                        onSharePdf = onSharePdf,
                        onShareXopp = onShareXopp,
                        onGoToAudio = onGoToAudio.takeIf { note.hasAudio },
                        onViewRecordings = onViewRecordings.takeIf { note.hasAudio },
                        onShareWithAudio = onShareWithAudio.takeIf { note.hasAudio },
                        onRename = onRename,
                        onDuplicate = onDuplicate,
                        onCopyMove = onCopyMove,
                        onDelete = onDelete
                    )
                }
            } else if (isTrashMode && onRestore != null) {
                IconButton(
                    onClick = onRestore,
                    modifier = Modifier.size(28.dp).minTouchTarget()
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        modifier = Modifier.size(28.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Restore,
                                contentDescription = androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.action_restore_autosave),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        // 4. Bottom: Floating Folder-Palette Details Pill
        FloatingDetailsPill(
            note = note,
            folderColor = folderAccentColor,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(8.dp)
        )
    }
    }
}

/**
 * Floating Details Pill using a MaterialKolor tonal container derived from the folder color.
 */
@Composable
fun FloatingDetailsPill(
    note: NoteDocument,
    folderColor: Color,
    externalTrigger: Any? = null,
    modifier: Modifier = Modifier
) {
    val isFolderThemed = dev.ilamparithi.aournalpp.ui.theme.LocalFolderAccentThemeActive.current
    val pillBgColor = if (isFolderThemed) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f)
            .compositeOver(MaterialTheme.colorScheme.surface)
    } else {
        folderColor.copy(alpha = 0.22f)
            .compositeOver(MaterialTheme.colorScheme.surface)
    }
    val pillTitleColor = if (isFolderThemed) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val pillAccentColor = if (isFolderThemed) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        folderColor
    }
    val pillMetaColor = if (isFolderThemed) {
        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.80f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = pillBgColor,
        shadowElevation = 0.dp,
        border = BorderStroke(
            1.dp,
            if (isFolderThemed) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else folderColor.copy(alpha = 0.45f)
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            // Title
            InteractiveMarqueeText(
                text = note.title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Black,
                color = pillTitleColor,
                externalTrigger = externalTrigger,
                modifier = Modifier.fillMaxWidth()
            )

            // Bottom Row: Folder & Timestamp
            val defaultHomeFolder = androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.hub_root_folder_name)
            val folderDisplayName = note.folder.ifBlank { defaultHomeFolder }
            val isHome = note.folder.isBlank() || note.folder == "Notes Home" || note.folder == defaultHomeFolder
            val isEmergency = note.folderIconType == "emergency" || note.folder.equals("Emergency Saves", ignoreCase = true)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier.size(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (!note.folderIconEmoji.isNullOrBlank()) {
                        Text(
                            text = note.folderIconEmoji,
                            fontSize = 10.sp,
                            lineHeight = 10.sp
                        )
                    } else {
                        Icon(
                            imageVector = when {
                                isHome -> Icons.Default.Home
                                isEmergency -> Icons.Default.Emergency
                                else -> Icons.Default.Folder
                            },
                            contentDescription = null,
                            tint = pillAccentColor,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }

                InteractiveMarqueeText(
                    text = folderDisplayName,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = pillAccentColor,
                    externalTrigger = externalTrigger,
                    modifier = Modifier.weight(1f, fill = false)
                )

                Text(
                    text = "•",
                    style = MaterialTheme.typography.labelSmall,
                    color = pillMetaColor
                )

                Text(
                    text = note.fuzzyLastModified,
                    style = MaterialTheme.typography.labelSmall,
                    color = pillMetaColor,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
        }
    }
}


