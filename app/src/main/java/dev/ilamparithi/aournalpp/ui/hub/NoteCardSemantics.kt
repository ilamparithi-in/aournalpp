package dev.ilamparithi.aournalpp.ui.hub

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.model.NoteDocument
import dev.ilamparithi.aournalpp.model.NoteFileType
import dev.ilamparithi.aournalpp.runtime.PdfExportManager
import dev.ilamparithi.aournalpp.utils.AccessibilityUtils
import dev.ilamparithi.aournalpp.utils.IThumbnailManager
import dev.ilamparithi.aournalpp.utils.NoteCardA11yLabels

/**
 * Shared asynchronous thumbnail loader for note cards.
 * - Avoids double GZIP decompression & double recomposition in Grid View by checking memory/disk
 *   cache directly and rendering at most once.
 * - When [preferEmbeddedOnly] is true (compact list rows) and showing the first page, uses the
 *   fast embedded preview header.
 * - When [highQuality] is true (Home screen recent notes), loads/renders high-resolution ARGB_8888 previews.
 */
@Composable
fun rememberNoteThumbnail(
    note: NoteDocument,
    pdfExportManager: PdfExportManager,
    thumbnailManager: IThumbnailManager,
    preferEmbeddedOnly: Boolean = false,
    highQuality: Boolean = false
): State<ImageBitmap?> {
    val showLastPage by thumbnailManager.showLastPageFlow.collectAsState()
    return rememberNoteThumbnail(
        note = note,
        pdfExportManager = pdfExportManager,
        thumbnailManager = thumbnailManager,
        showLastPage = showLastPage,
        preferEmbeddedOnly = preferEmbeddedOnly,
        highQuality = highQuality
    )
}

/**
 * Overload accepting an already-collected [showLastPage] flag to avoid duplicate Flow collectors
 * across screens that render many note cards simultaneously.
 */
@Composable
fun rememberNoteThumbnail(
    note: NoteDocument,
    pdfExportManager: PdfExportManager,
    thumbnailManager: IThumbnailManager,
    showLastPage: Boolean,
    preferEmbeddedOnly: Boolean = false,
    highQuality: Boolean = false
): State<ImageBitmap?> {
    val context = LocalContext.current
    val useEmbedded = preferEmbeddedOnly && !showLastPage
    val initialCached = remember(note.path, note.lastModifiedMs, note.fileType, useEmbedded, highQuality, showLastPage, thumbnailManager) {
        if (note.fileType == NoteFileType.OGG) {
            null
        } else if (useEmbedded) {
            thumbnailManager.getCachedEmbeddedPreview(note.file, note.lastModifiedMs)
                ?: thumbnailManager.getCachedThumbnail(note.file, note.lastModifiedMs, highQuality = false, lastPage = false)
        } else {
            thumbnailManager.getCachedThumbnail(note.file, note.lastModifiedMs, highQuality = highQuality, lastPage = showLastPage)
                ?: if (!showLastPage && !highQuality) thumbnailManager.getCachedEmbeddedPreview(note.file, note.lastModifiedMs) else null
        }
    }
    return produceState<ImageBitmap?>(
        initialValue = initialCached,
        key1 = "${note.path}_${note.lastModifiedMs}_${note.fileType}_${showLastPage}_${highQuality}_$useEmbedded"
    ) {
        if (note.fileType == NoteFileType.OGG) {
            value = null
            return@produceState
        }
        if (initialCached != null) {
            value = initialCached
            return@produceState
        }
        if (useEmbedded && (note.fileType == NoteFileType.XOPP || note.fileType == NoteFileType.XOJ)) {
            val emb = thumbnailManager.getOrCreateEmbeddedPreviewBitmap(note.file, note.lastModifiedMs)
            if (emb != null) {
                value = emb
                return@produceState
            }
        }
        val loaded = thumbnailManager.getOrCreateThumbnailBitmap(
            context = context,
            noteFile = note.file,
            pdfExportManager = pdfExportManager,
            lastModifiedMs = note.lastModifiedMs,
            highQuality = highQuality,
            lastPage = showLastPage
        )
        if (loaded != null) {
            value = loaded
        }
    }
}

@Immutable
data class NoteActionLabels(
    val open: String,
    val openAs: String,
    val pin: String,
    val unpin: String,
    val shareExport: String,
    val exportPdf: String,
    val share: String,
    val rename: String,
    val duplicate: String,
    val copyMove: String,
    val moveToTrash: String,
    val deletePermanent: String,
    val restore: String,
    val details: String,
    val restoreShort: String,
    val goToAudio: String,
    val viewRecordings: String,
    val shareWithAudio: String
)

@Composable
fun rememberNoteActionLabels(): NoteActionLabels {
    val open = stringResource(R.string.action_open_note)
    val openAs = stringResource(R.string.action_open_as)
    val pin = stringResource(R.string.action_pin_note)
    val unpin = stringResource(R.string.action_unpin_note)
    val shareExport = stringResource(R.string.action_share_export)
    val exportPdf = stringResource(R.string.action_export_pdf)
    val share = stringResource(R.string.action_share_note)
    val rename = stringResource(R.string.action_rename)
    val duplicate = stringResource(R.string.action_duplicate)
    val copyMove = stringResource(R.string.action_copy_move)
    val moveToTrash = stringResource(R.string.action_move_to_trash)
    val deletePermanent = stringResource(R.string.action_delete_permanent)
    val restore = stringResource(R.string.action_restore_note)
    val details = stringResource(R.string.action_details)
    val restoreShort = stringResource(R.string.action_restore)
    val goToAudio = stringResource(R.string.action_go_to_audio)
    val viewRecordings = stringResource(R.string.action_view_recordings)
    val shareWithAudio = stringResource(R.string.action_share_note_with_audio)
    return remember(
        open, openAs, pin, unpin, shareExport, exportPdf, share,
        rename, duplicate, copyMove, moveToTrash, deletePermanent, restore, details, restoreShort,
        goToAudio, viewRecordings, shareWithAudio
    ) {
        NoteActionLabels(
            open = open,
            openAs = openAs,
            pin = pin,
            unpin = unpin,
            shareExport = shareExport,
            exportPdf = exportPdf,
            share = share,
            rename = rename,
            duplicate = duplicate,
            copyMove = copyMove,
            moveToTrash = moveToTrash,
            deletePermanent = deletePermanent,
            restore = restore,
            details = details,
            restoreShort = restoreShort,
            goToAudio = goToAudio,
            viewRecordings = viewRecordings,
            shareWithAudio = shareWithAudio
        )
    }
}

@Immutable
data class FolderActionLabels(
    val open: String,
    val pin: String,
    val unpin: String,
    val rename: String,
    val copyMove: String,
    val customize: String,
    val delete: String,
    val details: String
)

@Composable
fun rememberFolderActionLabels(): FolderActionLabels {
    val open = stringResource(R.string.action_open_folder)
    val pin = stringResource(R.string.action_pin_folder)
    val unpin = stringResource(R.string.action_unpin_folder)
    val rename = stringResource(R.string.action_rename_folder)
    val copyMove = stringResource(R.string.action_copy_move)
    val customize = stringResource(R.string.action_customize_folder)
    val delete = stringResource(R.string.action_move_to_trash)
    val details = stringResource(R.string.action_details)
    return remember(open, pin, unpin, rename, copyMove, customize, delete, details) {
        FolderActionLabels(
            open = open,
            pin = pin,
            unpin = unpin,
            rename = rename,
            copyMove = copyMove,
            customize = customize,
            delete = delete,
            details = details
        )
    }
}

@Immutable
data class NoteCardSemanticsState(
    val contentDescription: String,
    val customActions: List<CustomAccessibilityAction>
)

@Composable
fun rememberNoteCardA11yLabels(): NoteCardA11yLabels {
    val context = LocalContext.current
    val resources = context.resources
    val rootFolderName = stringResource(R.string.hub_root_folder_name)
    val selected = stringResource(R.string.state_selected)
    val pinned = stringResource(R.string.cd_note_state_pinned)
    val empty = stringResource(R.string.cd_note_state_empty)
    val typeXopp = stringResource(R.string.cd_note_type_xopp)
    val typeXoj = stringResource(R.string.cd_note_type_xoj)
    val typePdf = stringResource(R.string.cd_note_type_pdf)
    val typeOgg = stringResource(R.string.cd_note_type_ogg)
    return remember(resources, rootFolderName, selected, pinned, empty, typeXopp, typeXoj, typePdf, typeOgg) {
        NoteCardA11yLabels(
            rootFolderName = rootFolderName,
            selected = selected,
            pinned = pinned,
            empty = empty,
            typeLabelProvider = { type ->
                when (type) {
                    NoteFileType.XOPP -> typeXopp
                    NoteFileType.XOJ -> typeXoj
                    NoteFileType.PDF -> typePdf
                    NoteFileType.OGG -> typeOgg
                }
            },
            audioCountProvider = { count ->
                resources.getQuantityString(R.plurals.cd_note_has_audio, count, count)
            },
            audioWithMissingProvider = { count, missing ->
                resources.getQuantityString(R.plurals.cd_note_missing_audio, count, count, missing)
            },
            inFolderProvider = { folder ->
                resources.getString(R.string.cd_note_in_folder, folder)
            },
            modifiedProvider = { modified ->
                resources.getString(R.string.cd_note_modified, modified)
            }
        )
    }
}

@Composable
fun rememberNoteCardSemantics(
    note: NoteDocument,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    isTrashMode: Boolean,
    callbacks: NoteCardCallbacks,
    labels: NoteActionLabels = rememberNoteActionLabels()
): NoteCardSemanticsState {
    val customActionsList = rememberNoteAccessibilityActions(
        note = note,
        isTrashMode = isTrashMode,
        isSelectionMode = isSelectionMode,
        callbacks = callbacks,
        labels = labels
    )
    val a11yLabels = rememberNoteCardA11yLabels()
    val a11yDescription = remember(note, isSelected, isSelectionMode, a11yLabels) {
        AccessibilityUtils.buildNoteCardA11yDescription(
            title = note.title,
            fileType = note.fileType,
            folderName = note.folder,
            lastModified = note.fuzzyLastModified,
            isPinned = note.isPinned,
            isSelected = if (isSelectionMode) isSelected else null,
            audioCount = note.audioCount,
            missingAudioCount = note.missingAudioCount,
            isEmpty = note.isEmpty,
            labels = a11yLabels
        )
    }
    return remember(a11yDescription, customActionsList) {
        NoteCardSemanticsState(a11yDescription, customActionsList)
    }
}

/**
 * Standard callback action set for Note card interactions.
 */
@Immutable
data class NoteCardCallbacks(
    val onClick: () -> Unit,
    val onLongClick: (() -> Unit)? = null,
    val onOpenAs: (() -> Unit)? = null,
    val onTogglePin: (() -> Unit)? = null,
    val onShareExport: (() -> Unit)? = null,
    val onExportPdf: (() -> Unit)? = null,
    val onSharePdf: (() -> Unit)? = null,
    val onShareXopp: (() -> Unit)? = null,
    val onGoToAudio: (() -> Unit)? = null,
    val onViewRecordings: (() -> Unit)? = null,
    val onShareWithAudio: (() -> Unit)? = null,
    val onRename: (() -> Unit)? = null,
    val onDuplicate: (() -> Unit)? = null,
    val onCopyMove: (() -> Unit)? = null,
    val onDelete: (() -> Unit)? = null,
    val onRestore: (() -> Unit)? = null
)

/**
 * Builds reusable custom accessibility actions for TalkBack and assistive technologies.
 */
@Composable
fun rememberNoteAccessibilityActions(
    note: NoteDocument,
    isTrashMode: Boolean,
    isSelectionMode: Boolean,
    callbacks: NoteCardCallbacks,
    labels: NoteActionLabels = rememberNoteActionLabels()
): List<CustomAccessibilityAction> {
    val pinActionLabel = if (note.isPinned) labels.unpin else labels.pin
    val deleteActionLabel = if (isTrashMode) labels.deletePermanent else labels.moveToTrash

    return remember(
        note.isPinned, isTrashMode, isSelectionMode, labels,
        callbacks
    ) {
        buildList {
            add(CustomAccessibilityAction(labels.open) { callbacks.onClick(); true })
            if (!isSelectionMode) {
                callbacks.onOpenAs?.let { openAs ->
                    add(CustomAccessibilityAction(labels.openAs) { openAs(); true })
                }
                callbacks.onTogglePin?.let { pin ->
                    add(CustomAccessibilityAction(pinActionLabel) { pin(); true })
                }
                if (callbacks.onShareExport != null) {
                    add(CustomAccessibilityAction(labels.shareExport) { callbacks.onShareExport.invoke(); true })
                } else {
                    callbacks.onExportPdf?.let { exportPdf ->
                        add(CustomAccessibilityAction(labels.exportPdf) { exportPdf(); true })
                    }
                    callbacks.onShareXopp?.let { shareXopp ->
                        add(CustomAccessibilityAction(labels.share) { shareXopp(); true })
                    }
                }
                callbacks.onGoToAudio?.let { goToAudio ->
                    add(CustomAccessibilityAction(labels.goToAudio) { goToAudio(); true })
                }
                callbacks.onViewRecordings?.let { viewRec ->
                    add(CustomAccessibilityAction(labels.viewRecordings) { viewRec(); true })
                }
                callbacks.onShareWithAudio?.let { shareZip ->
                    add(CustomAccessibilityAction(labels.shareWithAudio) { shareZip(); true })
                }
                callbacks.onRename?.let { rename ->
                    add(CustomAccessibilityAction(labels.rename) { rename(); true })
                }
                callbacks.onDuplicate?.let { duplicate ->
                    add(CustomAccessibilityAction(labels.duplicate) { duplicate(); true })
                }
                callbacks.onCopyMove?.let { copyMove ->
                    add(CustomAccessibilityAction(labels.copyMove) { copyMove(); true })
                }
                callbacks.onDelete?.let { delete ->
                    add(CustomAccessibilityAction(deleteActionLabel) { delete(); true })
                }
            }
            if (isTrashMode && callbacks.onRestore != null) {
                add(CustomAccessibilityAction(labels.restore) { callbacks.onRestore.invoke(); true })
            }
        }
    }
}
