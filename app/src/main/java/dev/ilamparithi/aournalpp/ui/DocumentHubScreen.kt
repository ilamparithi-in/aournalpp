package dev.ilamparithi.aournalpp.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import dev.ilamparithi.aournalpp.ui.animation.M3Transitions
import dev.ilamparithi.aournalpp.ui.animation.PredictiveBackContainer
import dev.ilamparithi.aournalpp.ui.components.documentHubSkeletonItems
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Emergency
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.ilamparithi.aournalpp.CanvasActivity
import dev.ilamparithi.aournalpp.LicensesActivity
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.SettingsActivity
import dev.ilamparithi.aournalpp.data.AppPreferences
import dev.ilamparithi.aournalpp.data.DocumentRepository
import dev.ilamparithi.aournalpp.model.FolderItem
import dev.ilamparithi.aournalpp.model.NoteDocument
import dev.ilamparithi.aournalpp.ui.cloud.CustomMappingDialog
import dev.ilamparithi.aournalpp.ui.dialog.AutosaveResolutionDialog
import dev.ilamparithi.aournalpp.ui.dialog.EmergencySaveNameDialog
import dev.ilamparithi.aournalpp.ui.hub.DocumentHubFab
import dev.ilamparithi.aournalpp.ui.hub.DocumentHubSelectionBar
import dev.ilamparithi.aournalpp.ui.hub.DocumentHubTopBar
import dev.ilamparithi.aournalpp.ui.hub.DocumentHubViewModel
import dev.ilamparithi.aournalpp.ui.hub.DynamicRecentsCarousel
import dev.ilamparithi.aournalpp.ui.hub.ExpressiveNoteCard
import dev.ilamparithi.aournalpp.ui.hub.FolderCard
import dev.ilamparithi.aournalpp.ui.hub.rememberFolderActionLabels
import dev.ilamparithi.aournalpp.ui.hub.rememberNoteActionLabels
import dev.ilamparithi.aournalpp.ui.hub.dialog.AutoloadOverrideDialog
import dev.ilamparithi.aournalpp.ui.hub.dialog.BatchDeletePermanentDialog
import dev.ilamparithi.aournalpp.ui.hub.dialog.DeleteNoteDialog
import dev.ilamparithi.aournalpp.ui.hub.dialog.EditFolderAppearanceDialog
import dev.ilamparithi.aournalpp.ui.hub.dialog.EmptyNotesCleanupDialog
import dev.ilamparithi.aournalpp.ui.hub.dialog.EmptyTrashConfirmDialog
import dev.ilamparithi.aournalpp.ui.hub.dialog.MoveToFolderDialog
import dev.ilamparithi.aournalpp.ui.hub.dialog.RenameFolderDialog
import dev.ilamparithi.aournalpp.ui.hub.dialog.RenameNoteDialog
import dev.ilamparithi.aournalpp.ui.hub.dialog.StoragePermissionPromptDialog
import dev.ilamparithi.aournalpp.ui.hub.notesGridDragSelect
import dev.ilamparithi.aournalpp.runtime.ActiveNotesTracker
import dev.ilamparithi.aournalpp.utils.ExternalFileHandler
import dev.ilamparithi.aournalpp.utils.FileNameTemplateEngine
import dev.ilamparithi.aournalpp.utils.NoteOpenManager
import dev.ilamparithi.aournalpp.utils.a11yHeading
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

private val SEARCH_DEBOUNCE_DURATION = 250.milliseconds

private fun hasStoragePermission(context: Context): Boolean =
    dev.ilamparithi.aournalpp.ui.onboarding.hasActiveStorageAccess(context)

private fun requestStoragePermission(context: Context) {
    dev.ilamparithi.aournalpp.ui.onboarding.launchStoragePermissionSettings(context)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DocumentHubScreen(
    onNavigateToSettings: (() -> Unit)? = null,
    onNavigateToLicenses: (() -> Unit)? = null,
    onOpenActiveTransfers: () -> Unit = {},
    viewModel: DocumentHubViewModel = viewModel()
) {
    val context = LocalContext.current
    val generalPrefs = remember(context) { AppPreferences.getGeneralPrefs(context) }
    val scope = rememberCoroutineScope()
    val hapticFeedback = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val localView = LocalView.current

    val repository = viewModel.repository
    val pdfExportManager = viewModel.pdfExportManager

    // ViewModel states
    val currentDirectory by viewModel.currentDirectory.collectAsState()
    val folders by viewModel.folders.collectAsState()
    val siblingFolders by viewModel.siblingFolders.collectAsState()
    val notes by viewModel.notes.collectAsState()
    val trashedNotes by viewModel.trashedNotes.collectAsState()
    val recentNotes by viewModel.recentNotes.collectAsState()
    val isViewingTrash by viewModel.isViewingTrash.collectAsState()
    val isGridView by viewModel.isGridView.collectAsState()
    val audioViewMode by viewModel.audioFolderViewMode.collectAsState()
    val hasAnyNotesInAudioFolder by viewModel.hasAnyNotesInAudioFolder.collectAsState()
    val indexedAudio by viewModel.indexedAudio.collectAsState()
    val allIndexedNonPdfNotes by viewModel.allIndexedNonPdfNotes.collectAsState()
    val pendingFocusAudioFileName by viewModel.pendingFocusAudioFileName.collectAsState()
    val showHiddenFiles by viewModel.showHiddenFiles.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val isSearchActive by viewModel.isSearchActive.collectAsState()
    val isSelectionMode by viewModel.isSelectionMode.collectAsState()
    val selectedNotePaths by viewModel.selectedNotePaths.collectAsState()
    val lastSelectedNotePath by viewModel.lastSelectedNotePath.collectAsState()
    val selectedFolderPaths by viewModel.selectedFolderPaths.collectAsState()
    val lastSelectedFolderPath by viewModel.lastSelectedFolderPath.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val isDirectoryLoading by viewModel.isDirectoryLoading.collectAsState()
    val isTrashLoading by viewModel.isTrashLoading.collectAsState()
    val isPdfConverting by viewModel.isPdfConverting.collectAsState()
    val convertingMessage by viewModel.convertingMessage.collectAsState()
    val quarantinedEmergencySave by viewModel.quarantinedEmergencySave.collectAsState()
    val showEmergencyDialog by viewModel.showEmergencyDialog.collectAsState()
    val showAutoloadOverrideDialog by viewModel.showAutoloadOverrideDialog.collectAsState()
    val enabledFileTypes by viewModel.enabledFileTypes.collectAsState()

    var hasPermission by remember { mutableStateOf(hasStoragePermission(context)) }
    var showPermissionDialog by remember { mutableStateOf(!hasPermission) }

    // Dialog and UI interaction states
    var noteToRename by remember { mutableStateOf<NoteDocument?>(null) }
    var noteToDelete by remember { mutableStateOf<NoteDocument?>(null) }
    var noteToCopyMove by remember { mutableStateOf<NoteDocument?>(null) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var folderToEdit by remember { mutableStateOf<FolderItem?>(null) }
    var folderToRename by remember { mutableStateOf<FolderItem?>(null) }
    var folderToCopyMove by remember { mutableStateOf<FolderItem?>(null) }
    var showMoveToFolderDialog by remember { mutableStateOf(false) }
    var showEmptyTrashConfirmDialog by remember { mutableStateOf(false) }
    var emptyNotesToCleanup by remember { mutableStateOf<List<NoteDocument>?>(null) }
    var isCleanupPermanentDelete by remember { mutableStateOf(false) }
    var isScanningEmptyNotes by remember { mutableStateOf(false) }
    var showBatchDeletePermanentDialog by remember { mutableStateOf(false) }
    var folderToMapToCloud by remember { mutableStateOf<FolderItem?>(null) }
    var pendingAutosaveNote by remember { mutableStateOf<NoteDocument?>(null) }
    var pendingSaveAutosaveNote by remember { mutableStateOf<NoteDocument?>(null) }
    var noteForActionDialog by remember { mutableStateOf<File?>(null) }
    var noteForActiveSessionDialog by remember { mutableStateOf<Pair<File, ActiveNotesTracker.ActiveNoteMatch>?>(null) }
    var blockedActiveNoteDialog by remember { mutableStateOf<Triple<File, ActiveNotesTracker.ActiveNoteMatch, ActiveNoteBlockedOperation>?>(null) }

    fun guardNoteOperation(
        note: NoteDocument,
        operation: ActiveNoteBlockedOperation,
        onAllowed: () -> Unit
    ) {
        val activeMatch = ActiveNotesTracker.findActiveNote(context, note.file)
        if (activeMatch != null) {
            blockedActiveNoteDialog = Triple(note.file, activeMatch, operation)
        } else {
            onAllowed()
        }
    }

    fun guardItemsOperation(
        notes: List<NoteDocument>,
        foldersList: List<FolderItem> = emptyList(),
        operation: ActiveNoteBlockedOperation,
        onAllowed: () -> Unit
    ) {
        val active = ActiveNotesTracker.findFirstActiveNote(
            context = context,
            files = notes.map { it.file },
            folders = foldersList.map { it.file }
        )
        if (active != null) {
            blockedActiveNoteDialog = Triple(active.first, active.second, operation)
        } else {
            onAllowed()
        }
    }

    // Export states
    data class PendingSingleExport(
        val note: NoteDocument,
        val format: DocumentRepository.ShareExportFormat,
        val customName: String
    )
    var shareExportNote by remember { mutableStateOf<NoteDocument?>(null) }
    var pendingSingleExport by remember { mutableStateOf<PendingSingleExport?>(null) }
    var showBatchShareExportDialog by remember { mutableStateOf(false) }
    var batchShareExportNotes by remember { mutableStateOf<List<NoteDocument>>(emptyList()) }
    var pendingBatchExportFormat by remember { mutableStateOf<DocumentRepository.ShareExportFormat?>(null) }
    var pendingBatchExportDocs by remember { mutableStateOf<List<NoteDocument>>(emptyList()) }

    // Speed Dial FAB State
    var isFabExpanded by remember { mutableStateOf(false) }
    var showNewNoteDialog by remember { mutableStateOf(false) }
    var newNoteDefaultName by remember { mutableStateOf("") }
    var allFoldersForNewNote by remember { mutableStateOf<List<FolderItem>>(emptyList()) }

    // Drag-select states
    var isDragSelecting by remember { mutableStateOf(false) }
    var isInitialEntryDrag by remember { mutableStateOf(false) }
    var autoScrollSpeed by remember { mutableFloatStateOf(0f) }

    fun showUndoSnackbar(message: String, onUndo: suspend () -> Unit) {
        scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = "Undo",
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                try {
                    onUndo()
                    viewModel.loadContentNow()
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    snackbarHostState.showSnackbar("Failed to undo: ${e.message}")
                }
            }
        }
    }

    fun handleNoteOpen(noteFile: File) {
        NoteOpenManager.handleFileOpen(
            context = context,
            file = noteFile,
            pdfExportManager = pdfExportManager,
            scope = scope,
            repository = repository,
            localView = localView,
            onShowPrompt = { noteForActionDialog = it },
            onShowActiveNotePrompt = { targetFile, match ->
                noteForActiveSessionDialog = targetFile to match
            },
            onShowAutosavePrompt = { noteDoc, _ ->
                pendingAutosaveNote = noteDoc
            },
            onConvertingState = { isConverting ->
                viewModel.setPdfConverting(
                    isConverting,
                    if (isConverting) "Rendering PDF for \"${noteFile.nameWithoutExtension}\"..." else ""
                )
            },
            onError = { err -> scope.launch { snackbarHostState.showSnackbar(err) } }
        )
    }

    fun openNoteWithPrecedence(note: NoteDocument) {
        handleNoteOpen(note.file)
    }

    // Launchers
    val legacyPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasPermission = hasStoragePermission(context)
    }

    val singleSaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val pending = pendingSingleExport
        pendingSingleExport = null
        if (uri != null && pending != null) {
            viewModel.setPdfConverting(true, "Saving \"${pending.customName}\"...")
            scope.launch {
                val result = repository.exportDocumentToUri(
                    context = context,
                    doc = pending.note,
                    format = pending.format,
                    destUri = uri,
                    pdfExportManager = pdfExportManager
                )
                viewModel.setPdfConverting(false)
                if (result.isSuccess) {
                    val ext = if (pending.format == DocumentRepository.ShareExportFormat.PDF) "pdf" else "xopp"
                    snackbarHostState.showSnackbar(context.getString(R.string.msg_exported_success, "${pending.customName}.$ext"))
                } else {
                    snackbarHostState.showSnackbar("Export failed: ${result.exceptionOrNull()?.message}")
                }
            }
        }
    }

    val batchSaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        val format = pendingBatchExportFormat
        val docs = pendingBatchExportDocs
        pendingBatchExportFormat = null
        pendingBatchExportDocs = emptyList()

        if (uri != null && format != null && docs.isNotEmpty()) {
            viewModel.setPdfConverting(true, "Saving ${docs.size} files to folder...")
            scope.launch {
                val result = repository.exportDocumentsToDirectory(
                    context = context,
                    docs = docs,
                    format = format,
                    treeUri = uri,
                    pdfExportManager = pdfExportManager,
                    onProgress = { current, total, name ->
                        viewModel.setPdfConverting(true, context.getString(R.string.msg_batch_exporting_progress, current, total, name))
                    }
                )
                viewModel.setPdfConverting(false)
                if (result.isSuccess) {
                    val count = result.getOrThrow()
                    snackbarHostState.showSnackbar(context.resources.getQuantityString(R.plurals.msg_batch_exported_success, count, count))
                    viewModel.setSelectionMode(false)
                } else {
                    snackbarHostState.showSnackbar("Batch export failed: ${result.exceptionOrNull()?.message}")
                }
            }
        }
    }

    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val rootNotesDir = repository.getRootNotesDirectory()
                val existingNote = ExternalFileHandler.resolveIfInNotesDirectory(context, uri, rootNotesDir)
                if (existingNote != null) {
                    handleNoteOpen(existingNote)
                    return@launch
                }

                val result = ExternalFileHandler.stageExternalUri(context, uri, repository.getLinuxEnvironment())
                if (result.isSuccess) {
                    val staged = result.getOrThrow()
                    handleNoteOpen(staged)
                } else {
                    snackbarHostState.showSnackbar("Failed to import file: ${result.exceptionOrNull()?.message}")
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasPermission = hasStoragePermission(context)
                if (hasPermission) {
                    showPermissionDialog = false
                    viewModel.loadContent(delayMs = 250L)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var hasCompletedInitialHubLoad by remember { mutableStateOf(false) }
    LaunchedEffect(currentDirectory, showHiddenFiles, isViewingTrash, searchQuery, enabledFileTypes) {
        if (!hasPermission) {
            hasPermission = hasStoragePermission(context)
            if (!hasPermission) return@LaunchedEffect
        }
        val hasWarmDataOnEntry = !hasCompletedInitialHubLoad &&
            (folders.isNotEmpty() || notes.isNotEmpty() || recentNotes.isNotEmpty())
        if (searchQuery.isNotEmpty()) {
            delay(SEARCH_DEBOUNCE_DURATION)
        } else if (hasCompletedInitialHubLoad || hasWarmDataOnEntry) {
            // Wait past the 300ms M3 slide transition (both tab entry with warm cache and
            // folder navigation) before refreshing disk/recents to avoid first-frame jank.
            delay((dev.ilamparithi.aournalpp.ui.animation.M3Transitions.FORWARD_BACKWARD_SLIDE_MS + 60L).milliseconds)
        }
        hasCompletedInitialHubLoad = true
        viewModel.loadContent()
    }

    val rootDirectory = remember(repository) { repository.getRootNotesDirectory() }
    val rootCanonicalPath = remember(rootDirectory) { rootDirectory.canonicalPath }
    val currentDirCanonicalPath = remember(currentDirectory) { currentDirectory.canonicalPath }
    val isRootDirectory = remember(currentDirCanonicalPath, rootCanonicalPath) {
        currentDirCanonicalPath == rootCanonicalPath
    }
    val isAudioFolder = remember(currentDirCanonicalPath, isViewingTrash) {
        !isViewingTrash && repository.isDesignatedAudioFolder(currentDirectory)
    }
    var activeAudioClip by remember { mutableStateOf<dev.ilamparithi.aournalpp.data.db.IndexedAudioEntity?>(null) }
    var highlightedAudioFileName by remember { mutableStateOf<String?>(null) }
    var expandedAudioGroupKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var cleanupConfirmStep by remember { mutableIntStateOf(0) }
    var singleClipToDelete by remember { mutableStateOf<dev.ilamparithi.aournalpp.data.db.IndexedAudioEntity?>(null) }

    LaunchedEffect(isAudioFolder) {
        if (!isAudioFolder) {
            activeAudioClip = null
            highlightedAudioFileName = null
            expandedAudioGroupKeys = emptySet()
            cleanupConfirmStep = 0
        }
    }

    LaunchedEffect(isAudioFolder, activeAudioClip) {
        if (isAudioFolder && activeAudioClip != null && isFabExpanded) {
            isFabExpanded = false
        }
    }

    val audioModel = remember(isAudioFolder, allIndexedNonPdfNotes, indexedAudio, searchQuery, rootDirectory) {
        if (!isAudioFolder) {
            dev.ilamparithi.aournalpp.ui.hub.audio.AudioFolderModel(
                groups = emptyList(),
                untagged = emptyList(),
                stats = dev.ilamparithi.aournalpp.ui.hub.audio.AudioFolderStats(0, 0, 0, 0L, 0L)
            )
        } else {
            dev.ilamparithi.aournalpp.ui.hub.audio.buildAudioFolderModel(
                notesRootDir = rootDirectory,
                indexedNotes = allIndexedNonPdfNotes,
                indexedAudio = indexedAudio,
                query = searchQuery,
                folderMetaLookup = { dir ->
                    val meta = repository.getFolderItem(dir)
                    Triple(meta.effectiveColorHex, meta.iconEmoji, meta.iconType)
                }
            )
        }
    }

    val openLinkedGroup: (dev.ilamparithi.aournalpp.ui.hub.audio.AudioNoteGroup) -> Unit = { group ->
        val path = group.notePath
        val noteFile = path?.let { File(it) }
        if (noteFile != null && noteFile.isFile) {
            noteForActionDialog = noteFile
        } else {
            scope.launch {
                snackbarHostState.showSnackbar(
                    context.getString(R.string.audio_note_not_found, group.noteTitle)
                )
            }
        }
    }

    val shareLinkedGroupZip: (dev.ilamparithi.aournalpp.ui.hub.audio.AudioNoteGroup) -> Unit = { group ->
        val path = group.notePath
        val noteFile = path?.let { File(it) }
        if (noteFile != null && noteFile.isFile) {
            val doc = NoteDocument(file = noteFile, title = group.noteTitle)
            scope.launch {
                val res = repository.shareNoteWithAudioAsZip(context, doc)
                res.onSuccess { bundle ->
                    if (bundle.missingAudioFiles.isNotEmpty()) {
                        snackbarHostState.showSnackbar(
                            context.resources.getQuantityString(
                                R.plurals.msg_share_zip_missing_audio,
                                bundle.missingAudioFiles.size,
                                bundle.missingAudioFiles.size
                            )
                        )
                    }
                }.onFailure { err ->
                    snackbarHostState.showSnackbar("Failed to share audio bundle: ${err.message}")
                }
            }
        } else {
            scope.launch {
                snackbarHostState.showSnackbar(
                    context.getString(R.string.audio_note_not_found, group.noteTitle)
                )
            }
        }
    }

    val cacheRevision = repository.getCacheRevision()
    val currentFolderItem = remember(currentDirectory, isRootDirectory, cacheRevision) {
        if (!isRootDirectory) repository.getFolderItem(currentDirectory) else null
    }
    val noteActionLabels = rememberNoteActionLabels()
    val folderActionLabels = rememberFolderActionLabels()
    val onToggleFileTypeStable: (dev.ilamparithi.aournalpp.model.NoteFileType) -> Unit = remember(viewModel) {
        { viewModel.toggleFileType(it) }
    }

    BackHandler(enabled = isSelectionMode || isViewingTrash) {
        if (isSelectionMode) {
            viewModel.setSelectionMode(false)
        } else if (isViewingTrash) {
            viewModel.setViewingTrash(false)
        }
    }

    val pullRefreshState = rememberPullToRefreshState()
    val currentDisplayNotes = if (isViewingTrash) trashedNotes else notes

    val activeHubFolderColorHex = if (!isRootDirectory && !isViewingTrash) {
        currentFolderItem?.effectiveColorHex
    } else {
        null
    }

    dev.ilamparithi.aournalpp.ui.theme.FolderAccentTheme(
        colorHex = activeHubFolderColorHex
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { dev.ilamparithi.aournalpp.ui.common.AppSnackbarHost(snackbarHostState) },
        topBar = {
            DocumentHubTopBar(
                isSelectionMode = isSelectionMode,
                isSearchActive = isSearchActive,
                isViewingTrash = isViewingTrash,
                isSubfolder = !isRootDirectory,
                currentFolderItem = currentFolderItem,
                currentDisplayNotes = currentDisplayNotes,
                currentDisplayFolders = folders,
                selectedNotePaths = selectedNotePaths,
                selectedFolderPaths = selectedFolderPaths,
                searchQuery = searchQuery,
                isGridView = isGridView,
                showHiddenFiles = showHiddenFiles,
                isAudioFolder = isAudioFolder,
                audioViewMode = audioViewMode,
                enabledFileTypes = enabledFileTypes,
                onToggleFileType = onToggleFileTypeStable,
                currentDirectory = currentDirectory,
                rootDirectory = rootDirectory,
                siblingFolders = siblingFolders,
                onNavigateToFolder = { viewModel.setCurrentDirectory(it) },
                onSearchQueryChange = { viewModel.setSearchQuery(it) },
                onCloseSelection = { viewModel.setSelectionMode(false) },
                onSelectAllToggle = {
                    val allSelected = (selectedNotePaths.size == currentDisplayNotes.size && selectedFolderPaths.size == folders.size) && (currentDisplayNotes.isNotEmpty() || folders.isNotEmpty())
                    if (allSelected) {
                        viewModel.setSelectedNotePaths(emptySet())
                        viewModel.setSelectedFolderPaths(emptySet())
                    } else {
                        viewModel.setSelectedNotePaths(currentDisplayNotes.map { it.path }.toSet())
                        viewModel.setSelectedFolderPaths(folders.map { it.file.absolutePath }.toSet())
                    }
                },
                onInvertSelection = {
                    val allNotePaths = currentDisplayNotes.map { it.path }.toSet()
                    val allFolderPaths = folders.map { it.file.absolutePath }.toSet()
                    viewModel.setSelectedNotePaths(allNotePaths.minus(selectedNotePaths))
                    viewModel.setSelectedFolderPaths(allFolderPaths.minus(selectedFolderPaths))
                },
                onCloseSearch = {
                    viewModel.setSearchActive(false)
                    viewModel.setSearchQuery("")
                },
                onBackClick = {
                    if (isViewingTrash) {
                        viewModel.setViewingTrash(false)
                    } else if (!isRootDirectory) {
                        viewModel.setCurrentDirectory(currentDirectory.parentFile ?: repository.getRootNotesDirectory())
                    }
                },
                onOpenSearch = { viewModel.setSearchActive(true) },
                onToggleGridView = {
                    viewModel.cycleViewMode(isAudioFolder)
                },
                onOpenTrash = {
                    viewModel.setViewingTrash(true)
                },
                onQuickSyncMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                onOpenActiveTransfers = onOpenActiveTransfers,
                onStartSelectionMode = { viewModel.setSelectionMode(true) },
                onNewFolderClick = { showNewFolderDialog = true },
                onToggleShowHiddenFiles = { viewModel.toggleShowHiddenFiles() },
                onEmptyTrashClick = { showEmptyTrashConfirmDialog = true },
                onCleanupEmptyNotesClick = {
                    if (isScanningEmptyNotes) return@DocumentHubTopBar
                    isScanningEmptyNotes = true
                    scope.launch {
                        try {
                            val emptyList = repository.findEmptyNotesRecursively()
                            if (emptyList.isEmpty()) {
                                snackbarHostState.showSnackbar(
                                    context.getString(R.string.msg_no_empty_notes_found)
                                )
                            } else {
                                isCleanupPermanentDelete = false
                                emptyNotesToCleanup = emptyList
                            }
                        } finally {
                            isScanningEmptyNotes = false
                        }
                    }
                },
                onDeleteEmptyTrashNotesClick = {
                    val emptyInTrash = trashedNotes.filter { it.isEmpty }
                    if (emptyInTrash.isEmpty()) {
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                context.getString(R.string.msg_no_empty_notes_in_trash)
                            )
                        }
                    } else {
                        isCleanupPermanentDelete = true
                        emptyNotesToCleanup = emptyInTrash
                    }
                },
                onNavigateToSettings = {
                    if (onNavigateToSettings != null) onNavigateToSettings()
                    else context.startActivity(Intent(context, SettingsActivity::class.java))
                },
                onNavigateToLicenses = {
                    if (onNavigateToLicenses != null) onNavigateToLicenses()
                    else context.startActivity(Intent(context, LicensesActivity::class.java))
                },
                onTogglePinSubfolder = currentFolderItem?.let { folder ->
                    {
                        val nowPinned = repository.togglePinFolder(folder)
                        viewModel.loadContent()
                        showUndoSnackbar(if (nowPinned) "Pinned \"${folder.name}\"" else "Unpinned \"${folder.name}\"") {
                            repository.togglePinFolder(folder)
                        }
                    }
                },
                onToggleExcludeRecentsSubfolder = currentFolderItem?.let { folder ->
                    {
                        val newExcluded = !folder.isExcludedFromRecents
                        repository.setFolderExcludeFromRecents(folder.file, newExcluded)
                        viewModel.loadContent()
                        showUndoSnackbar(if (newExcluded) "Excluded \"${folder.name}\" from Recents" else "Included \"${folder.name}\" in Recents") {
                            repository.setFolderExcludeFromRecents(folder.file, !newExcluded)
                        }
                    }
                },
                onRenameSubfolder = currentFolderItem?.let { folder ->
                    {
                        guardItemsOperation(emptyList(), listOf(folder), ActiveNoteBlockedOperation.RENAME) {
                            folderToRename = folder
                        }
                    }
                },
                onCopyMoveSubfolder = currentFolderItem?.let { folder ->
                    {
                        guardItemsOperation(emptyList(), listOf(folder), ActiveNoteBlockedOperation.MOVE_COPY) {
                            folderToCopyMove = folder
                        }
                    }
                },
                onMapToCloudSubfolder = currentFolderItem?.let { folder ->
                    { folderToMapToCloud = folder }
                },
                onCustomizeSubfolder = currentFolderItem?.let { folder ->
                    { folderToEdit = folder }
                },
                onDeleteSubfolder = currentFolderItem?.let { folder ->
                    {
                        guardItemsOperation(emptyList(), listOf(folder), ActiveNoteBlockedOperation.DELETE) {
                            val parentDir = currentDirectory.parentFile ?: repository.getRootNotesDirectory()
                            viewModel.setCurrentDirectory(parentDir)
                            scope.launch {
                                val res = repository.moveFolderToTrash(folder.file)
                                viewModel.loadContentNow()
                                if (res.isSuccess) {
                                    val trashName = res.getOrNull()
                                    showUndoSnackbar("Moved folder \"${folder.name}\" to Trash") {
                                        trashName?.let {
                                            val restored = repository.restoreFolderFromTrash(it).getOrNull()
                                            if (restored != null) viewModel.setCurrentDirectory(restored)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            dev.ilamparithi.aournalpp.ui.common.AppPullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { viewModel.refresh() },
                state = pullRefreshState,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                indicatorColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    val reduceAnimations = dev.ilamparithi.aournalpp.ui.animation.LocalMotionPreferences.current.reduceAnimations
                    val sharedAxisOffsetPx = M3Transitions.rememberSharedAxisOffsetPx()
                    val rootGridState = rememberSaveable(rootCanonicalPath, saver = LazyGridState.Saver) { LazyGridState() }
                    val rootRecentsCarouselState = rememberCarouselState { recentNotes.size }
                    PredictiveBackContainer(
                        enabled = !isSelectionMode && !isViewingTrash && !isRootDirectory,
                        onBack = {
                            viewModel.setCurrentDirectory(currentDirectory.parentFile ?: repository.getRootNotesDirectory())
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                    AnimatedContent(
                        targetState = currentDirCanonicalPath to isViewingTrash,
                        transitionSpec = {
                            M3Transitions.folderNavigation<Pair<String, Boolean>>(
                                initialPath = initialState.first,
                                targetPath = targetState.first,
                                initialIsTrash = initialState.second,
                                targetIsTrash = targetState.second,
                                slideOffsetPx = sharedAxisOffsetPx,
                                reduceAnimations = reduceAnimations
                            )(this)
                        },
                        label = "folderNavigationTransition",
                        modifier = Modifier.fillMaxSize()
                    ) { (targetPath, targetIsTrash) ->
                        val cachedTarget = remember(targetPath, targetIsTrash, searchQuery, showHiddenFiles) {
                            if (targetIsTrash) null
                            else repository.getCachedDirectory(File(targetPath), searchQuery, showHiddenFiles)
                        }
                        val isTargetLoading = if (targetIsTrash) {
                            isTrashLoading
                        } else if (targetPath == currentDirCanonicalPath) {
                            isDirectoryLoading
                        } else {
                            cachedTarget == null
                        }
                        val displayFolders = remember(targetPath, targetIsTrash, folders, currentDirCanonicalPath, cachedTarget) {
                            if (targetIsTrash) emptyList()
                            else if (targetPath == currentDirCanonicalPath) folders
                            else cachedTarget?.first ?: emptyList()
                        }
                        val displayNotes = remember(targetPath, targetIsTrash, notes, trashedNotes, currentDirCanonicalPath, cachedTarget) {
                            if (targetIsTrash) trashedNotes
                            else if (targetPath == currentDirCanonicalPath) notes
                            else cachedTarget?.second ?: emptyList()
                        }

                        val isPageRoot = targetPath == rootCanonicalPath
                        val pageGridState = if (isPageRoot && !targetIsTrash) {
                            rootGridState
                        } else {
                            rememberSaveable(targetPath, saver = LazyGridState.Saver) { LazyGridState() }
                        }
                        val recentsCarouselState = rootRecentsCarouselState
                        val targetIsAudioFolder = remember(targetPath, targetIsTrash, repository) {
                            !targetIsTrash && repository.isDesignatedAudioFolder(File(targetPath))
                        }
                        val effectiveGridColumns = if (targetIsAudioFolder) {
                            audioViewMode == dev.ilamparithi.aournalpp.ui.hub.audio.AudioFolderViewMode.GRID
                        } else {
                            isGridView
                        }
                        val effectiveNoteGridCards = effectiveGridColumns

                        // Auto-expand owning group, scroll, and briefly highlight target .ogg clip via "Go to Audio"
                        LaunchedEffect(targetIsAudioFolder, pendingFocusAudioFileName, audioModel, audioViewMode) {
                            val targetFileName = pendingFocusAudioFileName ?: return@LaunchedEffect
                            if (!targetIsAudioFolder) return@LaunchedEffect
                            var flatIndex = if (displayFolders.isNotEmpty()) displayFolders.size + 1 else 0
                            var foundIndex = -1
                            var owningGroupKey: String? = null
                            when (audioViewMode) {
                                dev.ilamparithi.aournalpp.ui.hub.audio.AudioFolderViewMode.GROUPED -> {
                                    for (g in audioModel.groups) {
                                        if (g.clips.any { it.fileName.equals(targetFileName, ignoreCase = true) }) {
                                            owningGroupKey = g.key
                                            foundIndex = flatIndex
                                            break
                                        }
                                        flatIndex++
                                    }
                                }
                                dev.ilamparithi.aournalpp.ui.hub.audio.AudioFolderViewMode.GRID -> {
                                    for (g in audioModel.groups) {
                                        flatIndex++ // group header
                                        for (c in g.clips) {
                                            if (c.fileName.equals(targetFileName, ignoreCase = true)) {
                                                foundIndex = flatIndex
                                                break
                                            }
                                            flatIndex++
                                        }
                                        if (foundIndex >= 0) break
                                    }
                                }
                                dev.ilamparithi.aournalpp.ui.hub.audio.AudioFolderViewMode.LIST -> {
                                    val linkedEntries = audioModel.allLinkedEntries
                                    if (linkedEntries.isNotEmpty()) {
                                        flatIndex++ // "Linked Recordings" header
                                        val idx = linkedEntries.indexOfFirst {
                                            it.clip.fileName.equals(targetFileName, ignoreCase = true)
                                        }
                                        if (idx >= 0) {
                                            foundIndex = flatIndex + idx
                                        } else {
                                            flatIndex += linkedEntries.size
                                        }
                                    }
                                }
                            }
                            if (foundIndex < 0 && audioModel.untagged.isNotEmpty()) {
                                flatIndex++ // untagged header
                                for (c in audioModel.untagged) {
                                    if (c.fileName.equals(targetFileName, ignoreCase = true)) {
                                        foundIndex = flatIndex
                                        break
                                    }
                                    flatIndex++
                                }
                            }
                            if (owningGroupKey != null) {
                                expandedAudioGroupKeys = expandedAudioGroupKeys + owningGroupKey
                            }
                            if (foundIndex >= 0) {
                                pageGridState.animateScrollToItem(foundIndex)
                                highlightedAudioFileName = targetFileName
                                viewModel.consumePendingFocusAudioFileName()
                                delay(3200.milliseconds)
                                if (highlightedAudioFileName.equals(targetFileName, ignoreCase = true)) {
                                    highlightedAudioFileName = null
                                }
                            }
                        }

                        // Defer background thumbnail prefetching until scrolling stops so scroll frames stay uncontended
                        LaunchedEffect(pageGridState, displayNotes, displayFolders.size, targetIsTrash) {
                            if (targetIsTrash || displayNotes.isEmpty()) return@LaunchedEffect
                            val nonNoteItems = (if (isPageRoot && searchQuery.isBlank() && recentNotes.isNotEmpty()) 1 else 0) +
                                (if (displayFolders.isNotEmpty()) displayFolders.size + 2 else 0)
                            snapshotFlow { pageGridState.isScrollInProgress }
                                .collect { scrolling ->
                                    if (!scrolling) {
                                        val firstNoteIdx = (pageGridState.firstVisibleItemIndex - nonNoteItems).coerceAtLeast(0)
                                        val startIdx = (firstNoteIdx - 2).coerceAtLeast(0)
                                        val slice = displayNotes.drop(startIdx).take(16)
                                        dev.ilamparithi.aournalpp.utils.ThumbnailManager.prefetchThumbnails(
                                            context = context,
                                            notes = slice,
                                            pdfExportManager = pdfExportManager,
                                            scope = this
                                        )
                                    }
                                }
                        }

                        LaunchedEffect(autoScrollSpeed) {
                            if (autoScrollSpeed != 0f) {
                                while (isActive) {
                                    pageGridState.scrollBy(autoScrollSpeed)
                                    delay(10.milliseconds)
                                }
                            }
                        }

                        // Stable Note action callbacks for ExpressiveNoteCard
                        val handleNoteClick: (NoteDocument) -> Unit = remember(isSelectionMode, selectedNotePaths, isViewingTrash, hasPermission) {
                            { note ->
                                if (isSelectionMode) {
                                    val updated = if (selectedNotePaths.contains(note.path)) selectedNotePaths.minus(note.path) else selectedNotePaths.plus(note.path)
                                    viewModel.setSelectedNotePaths(updated)
                                    viewModel.setLastSelectedNotePath(note.path)
                                } else if (!isViewingTrash) {
                                    if (!hasPermission) showPermissionDialog = true
                                    else openNoteWithPrecedence(note)
                                }
                            }
                        }

                        val handleNoteLongClick: (NoteDocument) -> Unit = remember(isSelectionMode, selectedNotePaths, lastSelectedNotePath, displayNotes) {
                            { note ->
                                if (isSelectionMode && !selectedNotePaths.contains(note.path) && selectedNotePaths.isNotEmpty()) {
                                    val lastPath = lastSelectedNotePath ?: selectedNotePaths.lastOrNull()
                                    val currentList = displayNotes.map { it.path }
                                    val lastIdx = currentList.indexOf(lastPath)
                                    val currentIdx = currentList.indexOf(note.path)
                                    if (lastIdx >= 0 && currentIdx >= 0) {
                                        val start = minOf(lastIdx, currentIdx)
                                        val end = maxOf(lastIdx, currentIdx)
                                        val range = displayNotes.subList(start, end + 1).map { it.path }.toSet()
                                        viewModel.setSelectedNotePaths(selectedNotePaths + range)
                                    } else {
                                        viewModel.setSelectedNotePaths(selectedNotePaths + note.path)
                                    }
                                } else {
                                    viewModel.setSelectionMode(true)
                                    viewModel.setSelectedNotePaths(selectedNotePaths + note.path)
                                }
                                viewModel.setLastSelectedNotePath(note.path)
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        }

                        val handleOpenAsNote: (NoteDocument) -> Unit = remember { { note -> noteForActionDialog = note.file } }
                        val handleTogglePinNote: (NoteDocument) -> Unit = remember { { note ->
                            repository.togglePinNote(note.file.absolutePath)
                            viewModel.loadContent()
                        } }
                        val handleShareExportNote: (NoteDocument) -> Unit = remember { { note -> shareExportNote = note } }
                        val handleGoToAudioNote: (NoteDocument) -> Unit = remember(viewModel) {
                            { note ->
                                viewModel.navigateToAudioFolder(
                                    focusFileName = note.firstAudioFileName,
                                    filterQuery = null
                                )
                            }
                        }
                        val handleViewRecordingsNote: (NoteDocument) -> Unit = remember(viewModel) {
                            { note ->
                                viewModel.navigateToAudioFolder(
                                    focusFileName = null,
                                    filterQuery = note.title
                                )
                            }
                        }
                        val handleShareWithAudioNote: (NoteDocument) -> Unit = remember(context, repository) {
                            { note ->
                                scope.launch {
                                    val res = repository.shareNoteWithAudioAsZip(context, note)
                                    res.onSuccess { bundle ->
                                        if (bundle.missingAudioFiles.isNotEmpty()) {
                                            snackbarHostState.showSnackbar(
                                                context.resources.getQuantityString(
                                                    R.plurals.msg_share_zip_missing_audio,
                                                    bundle.missingAudioFiles.size,
                                                    bundle.missingAudioFiles.size
                                                )
                                            )
                                        }
                                    }.onFailure { err ->
                                        snackbarHostState.showSnackbar(
                                            "Failed to share audio bundle: ${err.message}"
                                        )
                                    }
                                }
                            }
                        }
                        val handleRenameNote: (NoteDocument) -> Unit = remember { { note ->
                            guardNoteOperation(note, ActiveNoteBlockedOperation.RENAME) {
                                noteToRename = note
                            }
                        } }
                        val handleDuplicateNote: (NoteDocument) -> Unit = remember { { note ->
                            scope.launch {
                                val result = repository.duplicateNote(note)
                                if (result.isSuccess) {
                                    val duplicated = result.getOrNull()
                                    viewModel.loadContentNow()
                                    showUndoSnackbar("Duplicated \"${note.title}\"") { duplicated?.delete() }
                                }
                            }
                        } }
                        val handleCopyMoveNote: (NoteDocument) -> Unit = remember { { note ->
                            guardNoteOperation(note, ActiveNoteBlockedOperation.MOVE_COPY) {
                                noteToCopyMove = note
                            }
                        } }
                        val handleDeleteNote: (NoteDocument) -> Unit = remember(isViewingTrash) { { note ->
                            guardNoteOperation(note, ActiveNoteBlockedOperation.DELETE) {
                                if (!isViewingTrash && !generalPrefs.getBoolean(AppPreferences.PREF_CONFIRM_MOVE_TO_TRASH, true)) {
                                    scope.launch {
                                        val result = repository.moveToTrash(listOf(note))
                                        viewModel.loadContentNow()
                                        if (result.isSuccess) {
                                            val receipt = result.getOrNull()
                                            showUndoSnackbar("Moved \"${note.title}\" to Trash") {
                                                receipt?.let { repository.restoreTrashItems(it.trashFileNames) }
                                            }
                                        }
                                    }
                                } else {
                                    noteToDelete = note
                                }
                            }
                        } }
                        val handleRestoreNote: (NoteDocument) -> Unit = remember { { note ->
                            scope.launch {
                                val res = repository.restoreFromTrash(note)
                                if (res.isSuccess) {
                                    viewModel.loadContentNow()
                                    snackbarHostState.showSnackbar("Restored \"${note.title}\"")
                                }
                            }
                        } }

                        // Stable Folder action callbacks for FolderCard
                        val handleFolderClick: (FolderItem) -> Unit = remember(isSelectionMode, selectedFolderPaths) {
                            { folder ->
                                if (isSelectionMode) {
                                    val isSelected = selectedFolderPaths.contains(folder.file.absolutePath)
                                    val newSelection = if (isSelected) selectedFolderPaths - folder.file.absolutePath else selectedFolderPaths + folder.file.absolutePath
                                    viewModel.setSelectedFolderPaths(newSelection)
                                } else {
                                    viewModel.setCurrentDirectory(folder.file)
                                }
                            }
                        }

                        val handleFolderLongClick: (FolderItem) -> Unit = remember(isSelectionMode, selectedFolderPaths) {
                            { folder ->
                                val isSelected = selectedFolderPaths.contains(folder.file.absolutePath)
                                if (!isSelectionMode) {
                                    viewModel.setSelectionMode(true)
                                    viewModel.setSelectedFolderPaths(selectedFolderPaths + folder.file.absolutePath)
                                } else {
                                    val newSelection = if (isSelected) selectedFolderPaths - folder.file.absolutePath else selectedFolderPaths + folder.file.absolutePath
                                    viewModel.setSelectedFolderPaths(newSelection)
                                }
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        }

                        val handleTogglePinFolder: (FolderItem) -> Unit = remember { { folder ->
                            val nowPinned = repository.togglePinFolder(folder)
                            viewModel.loadContent()
                            showUndoSnackbar(if (nowPinned) "Pinned \"${folder.name}\"" else "Unpinned \"${folder.name}\"") {
                                repository.togglePinFolder(folder)
                            }
                        } }

                        val handleToggleExcludeRecentsFolder: (FolderItem) -> Unit = remember { { folder ->
                            val newExcluded = !folder.isExcludedFromRecents
                            repository.setFolderExcludeFromRecents(folder.file, newExcluded)
                            viewModel.loadContent()
                            showUndoSnackbar(if (newExcluded) "Excluded \"${folder.name}\" from Recents" else "Included \"${folder.name}\" in Recents") {
                                repository.setFolderExcludeFromRecents(folder.file, !newExcluded)
                            }
                        } }

                        val handleRenameFolder: (FolderItem) -> Unit = remember { { folder ->
                            guardItemsOperation(emptyList(), listOf(folder), ActiveNoteBlockedOperation.RENAME) {
                                folderToRename = folder
                            }
                        } }
                        val handleCopyMoveFolder: (FolderItem) -> Unit = remember { { folder ->
                            guardItemsOperation(emptyList(), listOf(folder), ActiveNoteBlockedOperation.MOVE_COPY) {
                                folderToCopyMove = folder
                            }
                        } }
                        val handleMapToCloudFolder: (FolderItem) -> Unit = remember { { folder -> folderToMapToCloud = folder } }
                        val handleCustomizeFolder: (FolderItem) -> Unit = remember { { folder -> folderToEdit = folder } }
                        val handleShareFolder: (FolderItem) -> Unit = remember { { folder ->
                            scope.launch {
                                val notes = repository.getAllNotesInFolders(listOf(folder.file), showHidden = showHiddenFiles)
                                if (notes.isEmpty()) {
                                    snackbarHostState.showSnackbar("No notes found in \"${folder.name}\" to share")
                                } else if (notes.size == 1) {
                                    shareExportNote = notes.first()
                                } else {
                                    batchShareExportNotes = notes
                                    showBatchShareExportDialog = true
                                }
                            }
                        } }
                        val handleDeleteFolder: (FolderItem) -> Unit = remember { { folder ->
                            guardItemsOperation(emptyList(), listOf(folder), ActiveNoteBlockedOperation.DELETE) {
                                scope.launch {
                                    val res = repository.moveFolderToTrash(folder.file)
                                    viewModel.loadContentNow()
                                    if (res.isSuccess) {
                                        val trashName = res.getOrNull()
                                        showUndoSnackbar("Moved folder \"${folder.name}\" to Trash") {
                                            trashName?.let { repository.restoreFolderFromTrash(it) }
                                        }
                                    }
                                }
                            }
                        } }

                        val bottomListPadding = if (targetIsAudioFolder && activeAudioClip != null) 180.dp else 100.dp
                        LazyVerticalGrid(
                            state = pageGridState,
                            columns = if (effectiveGridColumns) GridCells.Adaptive(minSize = 200.dp) else GridCells.Fixed(1),
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = bottomListPadding),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .notesGridDragSelect(
                                    lazyGridState = pageGridState,
                                    notes = { displayNotes },
                                    selectedPaths = { selectedNotePaths },
                                    setSelectedPaths = { viewModel.setSelectedNotePaths(it) },
                                    lastSelectedPath = { lastSelectedNotePath },
                                    setLastSelectedPath = { viewModel.setLastSelectedNotePath(it) },
                                    isSelectionMode = { isSelectionMode },
                                    setIsSelectionMode = { viewModel.setSelectionMode(it) },
                                    setIsDragSelecting = { isDragSelecting = it },
                                    setIsInitialEntryDrag = { isInitialEntryDrag = it },
                                    hapticFeedback = hapticFeedback,
                                    autoScrollThreshold = with(LocalDensity.current) { 40.dp.toPx() },
                                    setAutoScrollSpeed = { autoScrollSpeed = it }
                                )
                        ) {
                            // Dynamic Recents Carousel
                            if (isPageRoot && !targetIsTrash && searchQuery.isBlank()) {
                                item(span = { GridItemSpan(maxLineSpan) }, key = "recents_carousel_section", contentType = "recents_carousel") {
                                    val reduceAnimations = dev.ilamparithi.aournalpp.ui.animation.LocalMotionPreferences.current.reduceAnimations
                                    dev.ilamparithi.aournalpp.ui.animation.AppAnimatedVisibility(
                                        visible = recentNotes.isNotEmpty() && !isSelectionMode,
                                        enter = M3Transitions.inBoundsEnter(
                                            axis = M3Transitions.Axis.VERTICAL,
                                            reduceAnimations = reduceAnimations
                                        ),
                                        exit = M3Transitions.inBoundsExit(
                                            axis = M3Transitions.Axis.VERTICAL,
                                            reduceAnimations = reduceAnimations
                                        )
                                    ) {
                                        DynamicRecentsCarousel(
                                            recentNotes = recentNotes,
                                            carouselState = recentsCarouselState,
                                            pdfExportManager = pdfExportManager,
                                            onOpenNote = { note -> openNoteWithPrecedence(note) },
                                            onOpenAsNote = { note ->
                                                noteForActionDialog = note.file
                                            },
                                            onTogglePin = { note ->
                                                repository.togglePinNote(note.file.absolutePath)
                                                viewModel.loadContent()
                                            },
                                            onShareExport = { note -> shareExportNote = note },
                                            onDuplicate = { note ->
                                                scope.launch {
                                                    val result = repository.duplicateNote(note)
                                                    if (result.isSuccess) {
                                                        val duplicated = result.getOrNull()
                                                        viewModel.loadContent()
                                                        showUndoSnackbar("Duplicated note \"${note.title}\"") { duplicated?.delete() }
                                                    } else {
                                                        snackbarHostState.showSnackbar("Failed to duplicate note: ${result.exceptionOrNull()?.message}")
                                                    }
                                                }
                                            },
                                            onDeleteNote = handleDeleteNote,
                                            onCopyMoveNote = handleCopyMoveNote,
                                            onRenameNote = handleRenameNote
                                        )
                                    }
                                }
                            }

                            // Skeleton placeholders while loading uncached directories or Trash
                            val showSkeleton = isTargetLoading &&
                                displayFolders.isEmpty() &&
                                displayNotes.isEmpty() &&
                                (!targetIsAudioFolder || (audioModel.groups.isEmpty() && audioModel.untagged.isEmpty()))
                            if (showSkeleton) {
                                documentHubSkeletonItems(
                                    isFolderGridView = isGridView,
                                    isNoteGridView = effectiveNoteGridCards,
                                    showFolderPlaceholders = !targetIsTrash
                                )
                            } else {
                            // Folders Section
                            if (displayFolders.isNotEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }, key = "folders_header_section", contentType = "section_header") {
                                    Text(
                                        text = pluralStringResource(R.plurals.hub_section_folders_count, displayFolders.size, displayFolders.size),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.a11yHeading()
                                    )
                                }

                                items(
                                    items = displayFolders,
                                    key = { it.file.absolutePath },
                                    contentType = { "folder_item" }
                                ) { folder ->
                                    val isSelected = selectedFolderPaths.contains(folder.file.absolutePath)
                                    FolderCard(
                                        folder = folder,
                                        isGridView = isGridView,
                                        isSelectionMode = isSelectionMode,
                                        isSelected = isSelected,
                                        onFolderClick = handleFolderClick,
                                        onFolderLongClick = handleFolderLongClick,
                                        onTogglePin = handleTogglePinFolder,
                                        onToggleExcludeRecents = handleToggleExcludeRecentsFolder,
                                        onRename = handleRenameFolder,
                                        onCopyMove = handleCopyMoveFolder,
                                        onMapToCloud = handleMapToCloudFolder,
                                        onCustomize = handleCustomizeFolder,
                                        onShare = handleShareFolder,
                                        onDelete = handleDeleteFolder,
                                        actionLabels = folderActionLabels
                                    )
                                }
                            }

                            // Audio Folder Cardless Sections (ADR 0023 § 6)
                            if (targetIsAudioFolder) {
                                val isClipGrid = audioViewMode == dev.ilamparithi.aournalpp.ui.hub.audio.AudioFolderViewMode.GRID

                                val shareSingleOgg: (dev.ilamparithi.aournalpp.data.db.IndexedAudioEntity) -> Unit = { clip ->
                                    try {
                                        val f = File(clip.path)
                                        if (f.isFile) {
                                            val uri = androidx.core.content.FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.fileprovider",
                                                f
                                            )
                                            val intent = Intent(Intent.ACTION_SEND).apply {
                                                type = "audio/ogg"
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                putExtra(Intent.EXTRA_SUBJECT, f.nameWithoutExtension)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(intent, clip.fileName))
                                        }
                                    } catch (e: Exception) {
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Failed to share audio: ${e.message}")
                                        }
                                    }
                                }

                                when (audioViewMode) {
                                    dev.ilamparithi.aournalpp.ui.hub.audio.AudioFolderViewMode.GROUPED -> {
                                        // Collapsible cardless groups (collapsed by default) with M3 Expressive spring animation
                                        audioModel.groups.forEach { group ->
                                            val isExpanded = expandedAudioGroupKeys.contains(group.key)
                                            item(
                                                span = { GridItemSpan(maxLineSpan) },
                                                key = "audio_group_${group.key}",
                                                contentType = "audio_group"
                                            ) {
                                                dev.ilamparithi.aournalpp.ui.hub.audio.AudioCollapsibleNoteGroup(
                                                    group = group,
                                                    isExpanded = isExpanded,
                                                    playingClipPath = activeAudioClip?.path,
                                                    highlightedFileName = highlightedAudioFileName,
                                                    onToggleExpand = {
                                                        expandedAudioGroupKeys = if (expandedAudioGroupKeys.contains(group.key)) {
                                                            expandedAudioGroupKeys - group.key
                                                        } else {
                                                            expandedAudioGroupKeys + group.key
                                                        }
                                                    },
                                                    onOpenNote = { openLinkedGroup(group) },
                                                    onShareZip = { shareLinkedGroupZip(group) },
                                                    onPlayClip = { activeAudioClip = it },
                                                    onShareOgg = shareSingleOgg,
                                                    onDeleteClip = { singleClipToDelete = it }
                                                )
                                            }
                                        }
                                    }

                                    dev.ilamparithi.aournalpp.ui.hub.audio.AudioFolderViewMode.GRID -> {
                                        // Section headers stay visible in Grid view with clips laid out in grid columns
                                        audioModel.groups.forEach { group ->
                                            item(
                                                span = { GridItemSpan(maxLineSpan) },
                                                key = "audio_group_${group.key}",
                                                contentType = "audio_group_header"
                                            ) {
                                                dev.ilamparithi.aournalpp.ui.hub.audio.AudioNoteGroupHeader(
                                                    group = group,
                                                    onOpenNote = { openLinkedGroup(group) },
                                                    onShareZip = { shareLinkedGroupZip(group) }
                                                )
                                            }

                                            items(
                                                items = group.clips,
                                                key = { "audio_clip_${it.path}" },
                                                contentType = { "audio_clip" }
                                            ) { clip ->
                                                dev.ilamparithi.aournalpp.ui.hub.audio.AudioClipItem(
                                                    clip = clip,
                                                    isGridMode = true,
                                                    isPlaying = activeAudioClip?.path == clip.path,
                                                    isHighlighted = highlightedAudioFileName.equals(clip.fileName, ignoreCase = true),
                                                    onPlayClick = { activeAudioClip = clip },
                                                    onOpenNoteClick = { openLinkedGroup(group) },
                                                    onShareZipClick = { shareLinkedGroupZip(group) },
                                                    onShareOggClick = { shareSingleOgg(clip) },
                                                    onDeleteClick = { singleClipToDelete = clip }
                                                )
                                            }
                                        }
                                    }

                                    dev.ilamparithi.aournalpp.ui.hub.audio.AudioFolderViewMode.LIST -> {
                                        // Ungrouped List view: each clip shows its linked note's relative path tinted by parent folder color
                                        val linkedEntries = audioModel.allLinkedEntries
                                        if (linkedEntries.isNotEmpty()) {
                                            item(
                                                span = { GridItemSpan(maxLineSpan) },
                                                key = "audio_linked_flat_header",
                                                contentType = "audio_section_header"
                                            ) {
                                                dev.ilamparithi.aournalpp.ui.hub.audio.AudioFlatSectionHeader(
                                                    title = stringResource(R.string.audio_section_linked)
                                                )
                                            }

                                            items(
                                                items = linkedEntries,
                                                key = { "audio_clip_${it.clip.path}" },
                                                contentType = { "audio_clip" }
                                            ) { entry ->
                                                dev.ilamparithi.aournalpp.ui.hub.audio.AudioClipItem(
                                                    clip = entry.clip,
                                                    isGridMode = false,
                                                    isPlaying = activeAudioClip?.path == entry.clip.path,
                                                    isHighlighted = highlightedAudioFileName.equals(entry.clip.fileName, ignoreCase = true),
                                                    linkedNoteRelPath = entry.group.noteRelPath,
                                                    linkedFolderColorHex = entry.group.folderColorHex,
                                                    onPlayClick = { activeAudioClip = entry.clip },
                                                    onOpenNoteClick = { openLinkedGroup(entry.group) },
                                                    onShareZipClick = { shareLinkedGroupZip(entry.group) },
                                                    onShareOggClick = { shareSingleOgg(entry.clip) },
                                                    onDeleteClick = { singleClipToDelete = entry.clip }
                                                )
                                            }
                                        }
                                    }
                                }

                                if (audioModel.untagged.isNotEmpty()) {
                                    item(
                                        span = { GridItemSpan(maxLineSpan) },
                                        key = "audio_untagged_header",
                                        contentType = "audio_section_header"
                                    ) {
                                        dev.ilamparithi.aournalpp.ui.hub.audio.AudioUntaggedSectionHeader(
                                            count = audioModel.untagged.size,
                                            totalBytes = audioModel.untagged.sumOf { it.sizeBytes },
                                            onCleanupClick = { cleanupConfirmStep = 1 }
                                        )
                                    }

                                    items(
                                        items = audioModel.untagged,
                                        key = { "audio_clip_${it.path}" },
                                        contentType = { "audio_clip" }
                                    ) { clip ->
                                        dev.ilamparithi.aournalpp.ui.hub.audio.AudioClipItem(
                                            clip = clip,
                                            isGridMode = isClipGrid,
                                            isPlaying = activeAudioClip?.path == clip.path,
                                            isHighlighted = highlightedAudioFileName.equals(clip.fileName, ignoreCase = true),
                                            onPlayClick = { activeAudioClip = clip },
                                            onOpenNoteClick = null,
                                            onShareZipClick = null,
                                            onShareOggClick = { shareSingleOgg(clip) },
                                            onDeleteClick = { singleClipToDelete = clip }
                                        )
                                    }
                                }

                                if (audioModel.stats.totalRecordings > 0 &&
                                    (audioModel.groups.isNotEmpty() || audioModel.untagged.isNotEmpty())
                                ) {
                                    item(
                                        span = { GridItemSpan(maxLineSpan) },
                                        key = "audio_stats_footer",
                                        contentType = "audio_stats_footer"
                                    ) {
                                        dev.ilamparithi.aournalpp.ui.hub.audio.AudioFolderStatsFooter(
                                            stats = audioModel.stats
                                        )
                                    }
                                }

                                // Standard 3-pill XOPP/XOJ/PDF filter row scoped ONLY to "Notes in Audio Folder",
                                // hidden completely when there are no .xopp/.xoj/.pdf files in the audio folder.
                                if (hasAnyNotesInAudioFolder) {
                                    item(
                                        span = { GridItemSpan(maxLineSpan) },
                                        key = "audio_notes_filter_row",
                                        contentType = "audio_filter_row"
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 12.dp, bottom = 4.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier.fillMaxWidth(),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                dev.ilamparithi.aournalpp.ui.common.NoteFileTypeFilterRow(
                                                    enabledFileTypes = enabledFileTypes,
                                                    onToggleFileType = onToggleFileTypeStable
                                                )
                                            }
                                            if (displayNotes.isNotEmpty()) {
                                                Text(
                                                    text = stringResource(R.string.audio_section_notes_in_folder),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.a11yHeading()
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Notes Section Header (regular folders only; Audio folder renders its own header above)
                            if (!targetIsAudioFolder && displayFolders.isNotEmpty() && !targetIsTrash) {
                                item(span = { GridItemSpan(maxLineSpan) }, key = "notes_header_section", contentType = "section_header") {
                                    Text(
                                        text = pluralStringResource(R.plurals.hub_section_notes_count, displayNotes.size, displayNotes.size),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.a11yHeading()
                                    )
                                }
                            }

                            // Note Cards
                            if (displayNotes.isNotEmpty()) {
                                items(
                                    items = displayNotes,
                                    key = { it.path },
                                    contentType = { "note_item" }
                                ) { note ->
                                    val isSelected = selectedNotePaths.contains(note.path)

                                    ExpressiveNoteCard(
                                        note = note,
                                        isGridView = effectiveNoteGridCards,
                                        isSelected = isSelected,
                                        isSelectionMode = isSelectionMode,
                                        isTrashMode = isViewingTrash,
                                        pdfExportManager = pdfExportManager,
                                        onNoteClick = handleNoteClick,
                                        onNoteLongClick = handleNoteLongClick,
                                        onOpenAs = handleOpenAsNote,
                                        onTogglePin = handleTogglePinNote,
                                        onShareExport = handleShareExportNote,
                                        onGoToAudio = handleGoToAudioNote,
                                        onViewRecordings = handleViewRecordingsNote,
                                        onShareWithAudio = handleShareWithAudioNote,
                                        onRename = handleRenameNote,
                                        onDuplicate = handleDuplicateNote,
                                        onCopyMove = handleCopyMoveNote,
                                        onDelete = handleDeleteNote,
                                        onRestore = handleRestoreNote,
                                        actionLabels = noteActionLabels
                                    )
                                }
                            } else if (
                                dev.ilamparithi.aournalpp.ui.hub.DocumentHubViewModel.shouldShowEmptyState(
                                    isLoading = isTargetLoading,
                                    hasFolders = displayFolders.isNotEmpty(),
                                    hasNotes = displayNotes.isNotEmpty(),
                                    hasAudioItems = targetIsAudioFolder && (audioModel.groups.isNotEmpty() || audioModel.untagged.isNotEmpty())
                                )
                            ) {
                                item(span = { GridItemSpan(maxLineSpan) }, key = "empty_state", contentType = "empty_state") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 48.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isViewingTrash) Icons.Default.DeleteSweep else Icons.Default.Description,
                                                contentDescription = null,
                                                modifier = Modifier.size(64.dp),
                                                tint = MaterialTheme.colorScheme.outline
                                            )
                                            Text(
                                                text = if (isViewingTrash) stringResource(R.string.hub_trash_empty_title)
                                                else stringResource(R.string.hub_empty_state_title),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = if (isViewingTrash) stringResource(R.string.hub_trash_empty_subtitle)
                                                else stringResource(R.string.hub_empty_state_subtitle),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                            }
                        }
                    }
                    }

                    // Pinned Material 3 Expressive Audio Player Drawer (inside Audio folder when a clip is selected)
                    val currentClip = activeAudioClip
                    if (isAudioFolder && currentClip != null && !isSelectionMode) {
                        val (linkedGroup, clipQueue) = remember(currentClip, audioModel) {
                            dev.ilamparithi.aournalpp.ui.hub.audio.resolveAudioQueueAndGroup(
                                activeClip = currentClip,
                                audioModel = audioModel
                            )
                        }
                        dev.ilamparithi.aournalpp.ui.hub.audio.AudioClipPlayerBar(
                            clip = currentClip,
                            queue = clipQueue,
                            linkedGroup = linkedGroup,
                            onSelectClip = { activeAudioClip = it },
                            onOpenNote = openLinkedGroup,
                            onShareZip = shareLinkedGroupZip,
                            onDismiss = { activeAudioClip = null }
                        )
                    }

                    // Selection Floating Bottom Bar
                    DocumentHubSelectionBar(
                        isVisible = isSelectionMode,
                        isViewingTrash = isViewingTrash,
                        selectedDocs = currentDisplayNotes.filter { selectedNotePaths.contains(it.path) },
                        selectedFolders = folders.filter { selectedFolderPaths.contains(it.file.absolutePath) },
                        onRestoreSelected = {
                            scope.launch {
                                val selectedNotes = currentDisplayNotes.filter { selectedNotePaths.contains(it.path) }
                                val count = repository.restoreMultipleFromTrash(selectedNotes).getOrDefault(0)
                                viewModel.setSelectionMode(false)
                                viewModel.loadContentNow()
                                snackbarHostState.showSnackbar(
                                    context.resources.getQuantityString(R.plurals.msg_restored_items_from_trash, count, count)
                                )
                            }
                        },
                        onDeletePermanentlySelected = {
                            val selectedDocs = currentDisplayNotes.filter { selectedNotePaths.contains(it.path) }
                            guardItemsOperation(selectedDocs, emptyList(), ActiveNoteBlockedOperation.DELETE) {
                                showBatchDeletePermanentDialog = true
                            }
                        },
                        onTogglePinSelected = {
                            val selectedNotes = currentDisplayNotes.filter { selectedNotePaths.contains(it.path) }
                            val selectedFolders = folders.filter { selectedFolderPaths.contains(it.file.absolutePath) }
                            val allSelectedPinned = (selectedNotes.isNotEmpty() || selectedFolders.isNotEmpty()) &&
                                    selectedNotes.all { it.isPinned } && selectedFolders.all { it.isPinned }
                            
                            val folderPaths = selectedFolders.map { it.file.absolutePath }
                            if (allSelectedPinned) {
                                selectedNotes.forEach { repository.unpinNote(it.file.absolutePath) }
                                repository.unpinFolders(folderPaths)
                            } else {
                                selectedNotes.forEach { repository.pinNote(it.file.absolutePath) }
                                repository.pinFolders(folderPaths)
                            }
                            viewModel.loadContent()
                            showUndoSnackbar(if (allSelectedPinned) "Unpinned selected items" else "Pinned selected items") {
                                if (allSelectedPinned) {
                                    selectedNotes.forEach { repository.pinNote(it.file.absolutePath) }
                                    repository.pinFolders(folderPaths)
                                } else {
                                    selectedNotes.forEach { repository.unpinNote(it.file.absolutePath) }
                                    repository.unpinFolders(folderPaths)
                                }
                            }
                        },
                        onMoveToFolderSelected = {
                            val selectedDocs = currentDisplayNotes.filter { selectedNotePaths.contains(it.path) }
                            val selectedFolderItems = folders.filter { selectedFolderPaths.contains(it.file.absolutePath) }
                            guardItemsOperation(selectedDocs, selectedFolderItems, ActiveNoteBlockedOperation.MOVE_COPY) {
                                showMoveToFolderDialog = true
                            }
                        },
                        onShareExportSelected = {
                            val selectedNotes = currentDisplayNotes.filter { selectedNotePaths.contains(it.path) }
                            val selectedFolders = folders.filter { selectedFolderPaths.contains(it.file.absolutePath) }
                            scope.launch {
                                val folderNotes = if (selectedFolders.isNotEmpty()) {
                                    repository.getAllNotesInFolders(selectedFolders.map { it.file }, showHidden = showHiddenFiles)
                                } else {
                                    emptyList()
                                }
                                val aggregated = (selectedNotes + folderNotes).distinctBy { it.path }
                                if (aggregated.isEmpty()) {
                                    snackbarHostState.showSnackbar("No notes found in the selected folder(s) to share")
                                } else if (aggregated.size == 1) {
                                    shareExportNote = aggregated.first()
                                } else {
                                    batchShareExportNotes = aggregated
                                    showBatchShareExportDialog = true
                                }
                            }
                        },
                        onMoveToTrashSelected = {
                            val selected = currentDisplayNotes.filter { selectedNotePaths.contains(it.path) }
                            guardItemsOperation(selected, emptyList(), ActiveNoteBlockedOperation.DELETE) {
                                scope.launch {
                                    val res = repository.moveToTrash(selected)
                                    viewModel.setSelectionMode(false)
                                    viewModel.loadContentNow()
                                    if (res.isSuccess) {
                                        val count = res.getOrNull()?.movedCount ?: 0
                                        val receipt = res.getOrNull()
                                        showUndoSnackbar(context.resources.getQuantityString(R.plurals.msg_moved_notes_to_trash, count, count)) {
                                            receipt?.let { repository.restoreTrashItems(it.trashFileNames) }
                                        }
                                    }
                                }
                            }
                        }
                    )
                }
            }
        }
    }

    // Speed Dial FAB
    val isAudioPlayerOpen = isAudioFolder && activeAudioClip != null
    if (!isViewingTrash && !isSelectionMode && !isAudioPlayerOpen) {
        DocumentHubFab(
            isExpanded = isFabExpanded,
            onToggleExpanded = { isFabExpanded = !isFabExpanded },
            onCreateFolderClick = {
                isFabExpanded = false
                showNewFolderDialog = true
            },
            onOpenFileClick = {
                isFabExpanded = false
                importFileLauncher.launch(arrayOf("*/*", "application/pdf", "application/x-xopp", "application/x-xoj", "application/octet-stream"))
            },
            onCreateNoteClick = {
                isFabExpanded = false
                if (!hasPermission) {
                    showPermissionDialog = true
                } else {
                    newNoteDefaultName = FileNameTemplateEngine.evaluate(
                        FileNameTemplateEngine.getNewFileTemplate(context),
                        context
                    )
                    scope.launch {
                        allFoldersForNewNote = withContext(Dispatchers.IO) { repository.getAllFolders() }
                    }
                    showNewNoteDialog = true
                }
            },
            modifier = Modifier.align(Alignment.BottomEnd)
        )
    }
}
    }

        // Dialogs
        if (showPermissionDialog && !hasPermission) {
            StoragePermissionPromptDialog(
                onDismiss = { showPermissionDialog = false },
                onRequestPermission = {
                    showPermissionDialog = false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        requestStoragePermission(context)
                    } else {
                        legacyPermissionLauncher.launch(
                            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        )
                    }
                }
            )
        }

        var lastConvertingMessage by remember { mutableStateOf(convertingMessage) }
        if (convertingMessage.isNotBlank()) {
            lastConvertingMessage = convertingMessage
        }
        PdfConversionProgressDialog(
            message = lastConvertingMessage,
            visible = isPdfConverting
        )

        if (showNewFolderDialog) {
            val isRoot = currentDirectory.canonicalPath == repository.getRootNotesDirectory().canonicalPath
            CreateFolderDialog(
                parentFolder = currentDirectory,
                title = if (isRoot) stringResource(R.string.dialog_new_folder_title) else "New Folder in \"${currentDirectory.name}\"",
                confirmButtonLabel = stringResource(R.string.dialog_create_button),
                onDismiss = { showNewFolderDialog = false },
                onCreate = { name, colorHex, iconEmoji, iconType ->
                    showNewFolderDialog = false
                    scope.launch {
                        val result = repository.createFolder(currentDirectory, name, colorHex, iconEmoji, iconType)
                        if (result.isSuccess) {
                            viewModel.loadContentNow()
                            snackbarHostState.showSnackbar("Created folder \"$name\"")
                        } else {
                            snackbarHostState.showSnackbar("Failed to create folder: ${result.exceptionOrNull()?.message}")
                        }
                    }
                }
            )
        }

        folderToEdit?.let { folder ->
            EditFolderAppearanceDialog(
                folder = folder,
                onDismiss = { folderToEdit = null },
                onSave = { color, emoji, iconType ->
                    folderToEdit = null
                    repository.updateFolderMeta(folder.file, color, emoji, iconType)
                    viewModel.loadContent()
                }
            )
        }

        folderToRename?.let { folder ->
            RenameFolderDialog(
                folder = folder,
                onDismiss = { folderToRename = null },
                onRename = { newName ->
                    folderToRename = null
                    val oldName = folder.name
                    val wasCurrentDir = currentDirectory.canonicalPath == folder.file.canonicalPath
                    scope.launch {
                        val result = repository.renameFolder(folder.file, newName)
                        if (result.isSuccess) {
                            val renamedDir = result.getOrNull()
                            if (wasCurrentDir && renamedDir != null) {
                                viewModel.setCurrentDirectory(renamedDir)
                            }
                            viewModel.loadContentNow()
                            showUndoSnackbar("Renamed folder to \"$newName\"") {
                                renamedDir?.let { dir ->
                                    val undoResult = repository.renameFolder(dir, oldName)
                                    if (wasCurrentDir && undoResult.isSuccess) {
                                        undoResult.getOrNull()?.let { restoredDir -> viewModel.setCurrentDirectory(restoredDir) }
                                    }
                                }
                            }
                        } else {
                            snackbarHostState.showSnackbar("Failed to rename: ${result.exceptionOrNull()?.message}")
                        }
                    }
                }
            )
        }

        folderToMapToCloud?.let { folder ->
            val vault = remember { dev.ilamparithi.aournalpp.backup.security.CredentialsVault.getInstance(context) }
            val services = remember { vault.getAllServices() }
            CustomMappingDialog(
                services = services,
                initialLocalPath = folder.file.absolutePath,
                onDismissRequest = { folderToMapToCloud = null },
                onSaveMapping = { targetServiceId, mapping ->
                    val srv = services.firstOrNull { it.id == targetServiceId }
                    if (srv != null) {
                        val updatedMappings = srv.customMappings.filterNot { it.id == mapping.id } + mapping
                        vault.saveService(srv.copy(customMappings = updatedMappings))
                        scope.launch {
                            snackbarHostState.showSnackbar("Mapped \"${folder.name}\" to \"${mapping.remoteFolderPath}\" on ${srv.name}")
                        }
                    }
                    folderToMapToCloud = null
                }
            )
        }

        if (showMoveToFolderDialog) {
            val selectedDocs = currentDisplayNotes.filter { selectedNotePaths.contains(it.path) }
            val selectedFolderItems = folders.filter { selectedFolderPaths.contains(it.file.absolutePath) }

            val totalItems = selectedDocs.size + selectedFolderItems.size
            val copiedItemName = if (totalItems == 1) {
                selectedDocs.firstOrNull()?.file?.name ?: selectedFolderItems.firstOrNull()?.name
            } else {
                "$totalItems items"
            }

            dev.ilamparithi.aournalpp.ui.cloud.FolderBrowserDialog(
                mode = dev.ilamparithi.aournalpp.ui.cloud.FolderBrowserMode.LOCAL,
                title = "Select Destination",
                itemBeingCopiedName = copiedItemName,
                rootDirectory = repository.getRootNotesDirectory(),
                pdfExportManager = pdfExportManager,
                showCopyMoveActions = true,
                onCopyAction = { destPath ->
                    val destFolder = File(destPath)
                    scope.launch {
                        val notesCount = repository.copyNotesToFolder(selectedDocs, destFolder).getOrDefault(0)
                        val foldersCount = repository.copyFoldersToFolder(selectedFolderItems.map { it.file }, destFolder).getOrDefault(0)
                        showMoveToFolderDialog = false
                        viewModel.setSelectionMode(false)
                        viewModel.loadContentNow()
                        showUndoSnackbar("Copied $notesCount notes and $foldersCount folders to ${destFolder.name}") {}
                    }
                },
                onMoveAction = { destPath ->
                    val destFolder = File(destPath)
                    val origFolders = selectedDocs.map { it.file.name to it.file.parentFile }
                    val origFolderDirs = selectedFolderItems.map { it.file.name to it.file.parentFile }
                    scope.launch {
                        val notesCount = repository.moveNotesToFolder(selectedDocs, destFolder).getOrDefault(0)
                        val foldersCount = repository.moveFoldersToFolder(selectedFolderItems.map { it.file }, destFolder).getOrDefault(0)
                        showMoveToFolderDialog = false
                        viewModel.setSelectionMode(false)
                        viewModel.loadContentNow()
                        showUndoSnackbar("Moved $notesCount notes and $foldersCount folders to ${destFolder.name}") {
                            for ((name, origDir) in origFolders) {
                                if (origDir != null) {
                                    val currentFile = File(destFolder, name)
                                    if (currentFile.exists()) currentFile.renameTo(File(origDir, name))
                                }
                            }
                            for ((name, origDir) in origFolderDirs) {
                                if (origDir != null) {
                                    val currentFile = File(destFolder, name)
                                    if (currentFile.exists()) currentFile.renameTo(File(origDir, name))
                                }
                            }
                        }
                    }
                },
                onDismissRequest = { showMoveToFolderDialog = false }
            )
        }

        noteToCopyMove?.let { doc ->
            dev.ilamparithi.aournalpp.ui.cloud.FolderBrowserDialog(
                mode = dev.ilamparithi.aournalpp.ui.cloud.FolderBrowserMode.LOCAL,
                title = stringResource(R.string.action_copy_move),
                subtitle = "Copy or move \"${doc.title}\"",
                itemBeingCopiedName = doc.file.name,
                rootDirectory = repository.getRootNotesDirectory(),
                pdfExportManager = pdfExportManager,
                showCopyMoveActions = true,
                onCopyAction = { destPath ->
                    val destFolder = File(destPath)
                    scope.launch {
                        val count = repository.copyNotesToFolder(listOf(doc), destFolder).getOrDefault(0)
                        noteToCopyMove = null
                        viewModel.loadContentNow()
                        showUndoSnackbar("Copied \"${doc.title}\" to ${destFolder.name}") {}
                    }
                },
                onMoveAction = { destPath ->
                    val destFolder = File(destPath)
                    val origFolder = doc.file.parentFile
                    val origName = doc.file.name
                    scope.launch {
                        val count = repository.moveNotesToFolder(listOf(doc), destFolder).getOrDefault(0)
                        noteToCopyMove = null
                        viewModel.loadContentNow()
                        showUndoSnackbar("Moved \"${doc.title}\" to ${destFolder.name}") {
                            if (origFolder != null) {
                                val currentFile = File(destFolder, origName)
                                if (currentFile.exists()) currentFile.renameTo(File(origFolder, origName))
                            }
                        }
                    }
                },
                onDismissRequest = { noteToCopyMove = null }
            )
        }

        folderToCopyMove?.let { folderItem ->
            dev.ilamparithi.aournalpp.ui.cloud.FolderBrowserDialog(
                mode = dev.ilamparithi.aournalpp.ui.cloud.FolderBrowserMode.LOCAL,
                title = stringResource(R.string.action_copy_move),
                subtitle = "Copy or move \"${folderItem.name}\"",
                itemBeingCopiedName = folderItem.name,
                rootDirectory = repository.getRootNotesDirectory(),
                pdfExportManager = pdfExportManager,
                showCopyMoveActions = true,
                onCopyAction = { destPath ->
                    val destFolder = File(destPath)
                    scope.launch {
                        val count = repository.copyFoldersToFolder(listOf(folderItem.file), destFolder).getOrDefault(0)
                        folderToCopyMove = null
                        viewModel.loadContentNow()
                        showUndoSnackbar("Copied \"${folderItem.name}\" to ${destFolder.name}") {}
                    }
                },
                onMoveAction = { destPath ->
                    val destFolder = File(destPath)
                    val origFolder = folderItem.file.parentFile
                    val origName = folderItem.file.name
                    scope.launch {
                        if (currentDirectory.canonicalPath == folderItem.file.canonicalPath) {
                            val parentDir = currentDirectory.parentFile ?: repository.getRootNotesDirectory()
                            viewModel.setCurrentDirectory(parentDir)
                        }
                        val count = repository.moveFoldersToFolder(listOf(folderItem.file), destFolder).getOrDefault(0)
                        folderToCopyMove = null
                        viewModel.loadContentNow()
                        showUndoSnackbar("Moved \"${folderItem.name}\" to ${destFolder.name}") {
                            if (origFolder != null) {
                                val currentFile = File(destFolder, origName)
                                if (currentFile.exists()) currentFile.renameTo(File(origFolder, origName))
                            }
                        }
                    }
                },
                onDismissRequest = { folderToCopyMove = null }
            )
        }

        noteToRename?.let { doc ->
            RenameNoteDialog(
                note = doc,
                onDismiss = { noteToRename = null },
                onRename = { newTitle ->
                    noteToRename = null
                    scope.launch {
                        val oldTitle = doc.title
                        val result = repository.renameNote(doc, newTitle)
                        if (result.isSuccess) {
                            val renamedFile = result.getOrNull()
                            viewModel.loadContentNow()
                            showUndoSnackbar("Renamed note successfully") {
                                renamedFile?.let {
                                    repository.renameNote(doc.copy(file = it, title = it.nameWithoutExtension), oldTitle)
                                }
                            }
                        } else {
                            snackbarHostState.showSnackbar("Rename failed: ${result.exceptionOrNull()?.message}")
                        }
                    }
                }
            )
        }

        noteToDelete?.let { doc ->
            DeleteNoteDialog(
                note = doc,
                isViewingTrash = isViewingTrash,
                onDismiss = { noteToDelete = null },
                onConfirmDelete = { doNotAskAgain ->
                    noteToDelete = null
                    if (!isViewingTrash && doNotAskAgain) {
                        generalPrefs.edit().putBoolean(AppPreferences.PREF_CONFIRM_MOVE_TO_TRASH, false).apply()
                        AppPreferences.notifyChanged(context, AppPreferences.PREF_CONFIRM_MOVE_TO_TRASH)
                    }
                    scope.launch {
                        if (isViewingTrash) {
                            repository.deletePermanently(listOf(doc))
                            viewModel.loadContentNow()
                            snackbarHostState.showSnackbar("Permanently deleted \"${doc.title}\"")
                        } else {
                            val result = repository.moveToTrash(listOf(doc))
                            viewModel.loadContentNow()
                            if (result.isSuccess) {
                                val receipt = result.getOrNull()
                                showUndoSnackbar("Moved \"${doc.title}\" to Trash") {
                                    receipt?.let { repository.restoreTrashItems(it.trashFileNames) }
                                }
                            }
                        }
                    }
                }
            )
        }

        if (showBatchDeletePermanentDialog) {
            val selectedDocs = currentDisplayNotes.filter { selectedNotePaths.contains(it.path) }
            BatchDeletePermanentDialog(
                selectedCount = selectedDocs.size,
                onDismiss = { showBatchDeletePermanentDialog = false },
                onConfirmDelete = {
                    showBatchDeletePermanentDialog = false
                    scope.launch {
                        val count = repository.deletePermanently(selectedDocs).getOrDefault(0)
                        viewModel.setSelectionMode(false)
                        viewModel.loadContentNow()
                        snackbarHostState.showSnackbar(
                            context.resources.getQuantityString(R.plurals.msg_permanently_deleted_items, count, count)
                        )
                    }
                }
            )
        }

        if (showEmptyTrashConfirmDialog) {
            EmptyTrashConfirmDialog(
                onDismiss = { showEmptyTrashConfirmDialog = false },
                onConfirmEmpty = {
                    showEmptyTrashConfirmDialog = false
                    scope.launch {
                        repository.emptyTrash()
                        viewModel.loadContentNow()
                        snackbarHostState.showSnackbar("Emptied Trash")
                    }
                }
            )
        }

        emptyNotesToCleanup?.let { notesToClean ->
            EmptyNotesCleanupDialog(
                emptyNotes = notesToClean,
                isPermanentDelete = isCleanupPermanentDelete,
                onDismiss = { emptyNotesToCleanup = null },
                onConfirmCleanup = { selected ->
                    val permanent = isCleanupPermanentDelete
                    emptyNotesToCleanup = null
                    scope.launch {
                        if (permanent) {
                            val res = repository.deletePermanently(selected)
                            viewModel.loadContentNow()
                            val deletedCount = res.getOrNull() ?: 0
                            if (deletedCount > 0) {
                                val msg = context.resources.getQuantityString(
                                    R.plurals.msg_deleted_empty_notes_permanently,
                                    deletedCount,
                                    deletedCount
                                )
                                snackbarHostState.showSnackbar(msg)
                            }
                        } else {
                            val res = repository.moveToTrash(selected)
                            viewModel.loadContentNow()
                            res.getOrNull()?.let { receipt ->
                                if (receipt.movedCount > 0) {
                                    val msg = context.resources.getQuantityString(
                                        R.plurals.msg_moved_empty_notes_to_trash,
                                        receipt.movedCount,
                                        receipt.movedCount
                                    )
                                    showUndoSnackbar(msg) {
                                        repository.restoreTrashItems(receipt.trashFileNames)
                                    }
                                }
                            }
                        }
                    }
                }
            )
        }

        if (showAutoloadOverrideDialog) {
            AutoloadOverrideDialog(onDismiss = { viewModel.dismissAutoloadOverrideDialog() })
        }

        pendingAutosaveNote?.let { note ->
            val autoInfo = note.autosaveInfo
            if (autoInfo != null) {
                AutosaveResolutionDialog(
                    note = note,
                    autosaveInfo = autoInfo,
                    onDismiss = { pendingAutosaveNote = null },
                    onReplaceWithAutosave = {
                        val target = repository.replaceWithAutosave(note)
                        pendingAutosaveNote = null
                        viewModel.loadContent()
                        handleNoteOpen(target)
                    },
                    onKeepBoth = {
                        pendingAutosaveNote = null
                        pendingSaveAutosaveNote = note
                    },
                    onKeepExisting = {
                        val target = repository.discardAutosave(note)
                        pendingAutosaveNote = null
                        viewModel.loadContent()
                        handleNoteOpen(target)
                    }
                )
            }
        }

        pendingSaveAutosaveNote?.let { note ->
            val autoInfo = note.autosaveInfo
            if (autoInfo != null) {
                val allAvailableFolders by produceState<List<FolderItem>>(emptyList(), pendingSaveAutosaveNote) {
                    value = repository.getAllFolders()
                }

                SaveAsNoteDialog(
                    title = "Save Autosave as Note",
                    subtitle = "Save a separate copy of the autosaved version with your chosen name and folder.",
                    icon = Icons.Default.Description,
                    initialName = "${note.title} (Autosave)",
                    initialFolder = note.file.parentFile ?: repository.getRootNotesDirectory(),
                    availableFolders = allAvailableFolders,
                    rootFolder = repository.getRootNotesDirectory(),
                    onDismiss = { pendingSaveAutosaveNote = null },
                    onSave = { name, targetFolder ->
                        val savedFile = repository.saveAutosaveAsNote(autoInfo, name, targetFolder)
                        pendingSaveAutosaveNote = null
                        viewModel.loadContent()
                        handleNoteOpen(note.file)
                        scope.launch { snackbarHostState.showSnackbar("Saved autosave copy as \"${savedFile.name}\"") }
                    },
                    onCreateFolder = { name, colorHex, iconEmoji, iconType ->
                        val result = repository.createFolder(
                            parentDir = repository.getRootNotesDirectory(),
                            name = name,
                            colorHex = colorHex,
                            iconEmoji = iconEmoji,
                            iconType = iconType
                        )
                        if (result.isSuccess) viewModel.loadContent()
                        result
                    }
                )
            }
        }

        noteForActionDialog?.let { file ->
            NoteOpenActionDialog(
                file = file,
                onDismiss = { noteForActionDialog = null },
                onViewAsPdf = {
                    noteForActionDialog = null
                    NoteOpenManager.openAsPdf(
                        context = context,
                        file = file,
                        pdfExportManager = pdfExportManager,
                        scope = scope,
                        repository = repository,
                        onConvertingState = { isConverting ->
                            viewModel.setPdfConverting(isConverting, if (isConverting) "Rendering PDF for \"${file.nameWithoutExtension}\"..." else "")
                        },
                        onError = { err -> scope.launch { snackbarHostState.showSnackbar(err) } }
                    )
                },
                onEditInCanvas = {
                    noteForActionDialog = null
                    val activeMatch = ActiveNotesTracker.findActiveNote(context, file)
                    if (activeMatch != null) {
                        noteForActiveSessionDialog = file to activeMatch
                    } else {
                        NoteOpenManager.openInCanvas(
                            context = context,
                            file = file,
                            repository = repository,
                            localView = localView
                        )
                    }
                }
            )
        }

        noteForActiveSessionDialog?.let { (file, match) ->
            ActiveNoteOpenPromptDialog(
                file = file,
                activeMatch = match,
                onDismiss = { noteForActiveSessionDialog = null },
                onViewExistingWindow = {
                    noteForActiveSessionDialog = null
                    NoteOpenManager.viewExistingWindow(context, match.windowId)
                },
                onOpenInNewWindow = {
                    noteForActiveSessionDialog = null
                    NoteOpenManager.openInCanvas(
                        context = context,
                        file = file,
                        repository = repository,
                        localView = localView
                    )
                }
            )
        }

        blockedActiveNoteDialog?.let { (file, match, operation) ->
            ActiveNoteBlockedDialog(
                file = file,
                activeMatch = match,
                operation = operation,
                onDismiss = { blockedActiveNoteDialog = null },
                onViewExistingWindow = {
                    blockedActiveNoteDialog = null
                    NoteOpenManager.viewExistingWindow(context, match.windowId)
                }
            )
        }

        if (showNewNoteDialog) {
            SaveAsNoteDialog(
                title = stringResource(R.string.dialog_new_note_title),
                subtitle = stringResource(R.string.dialog_new_note_subtitle),
                icon = Icons.Default.Add,
                initialName = newNoteDefaultName,
                initialFolder = currentDirectory,
                availableFolders = allFoldersForNewNote,
                rootFolder = repository.getRootNotesDirectory(),
                confirmButtonLabel = stringResource(R.string.action_create_and_open),
                onDismiss = { showNewNoteDialog = false },
                onSkip = {
                    showNewNoteDialog = false
                    val intent = Intent(context, CanvasActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                        if (context !is android.app.Activity) {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    }
                    val options = androidx.core.app.ActivityOptionsCompat.makeCustomAnimation(context, 0, 0).toBundle()
                    context.startActivity(intent, options)
                    val activity = context as? android.app.Activity
                    if (activity != null) {
                        if (android.os.Build.VERSION.SDK_INT >= 34) {
                            activity.overrideActivityTransition(android.app.Activity.OVERRIDE_TRANSITION_OPEN, 0, 0)
                        } else {
                            @Suppress("DEPRECATION")
                            activity.overridePendingTransition(0, 0)
                        }
                    }
                },
                onSave = { name, targetFolder ->
                    showNewNoteDialog = false
                    scope.launch {
                        val result = repository.createBlankNote(name, targetFolder)
                        if (result.isSuccess) {
                            val file = result.getOrThrow()
                            viewModel.loadContentNow()
                            NoteOpenManager.openInCanvas(
                                context = context,
                                file = file,
                                repository = repository,
                                localView = localView
                            )
                        } else {
                            snackbarHostState.showSnackbar("Failed to create note: ${result.exceptionOrNull()?.message}")
                        }
                    }
                },
                onCreateFolder = { name, colorHex, iconEmoji, iconType ->
                    val result = repository.createFolder(
                        parentDir = repository.getRootNotesDirectory(),
                        name = name,
                        colorHex = colorHex,
                        iconEmoji = iconEmoji,
                        iconType = iconType
                    )
                    if (result.isSuccess) {
                        val newFolder = result.getOrThrow()
                        allFoldersForNewNote = allFoldersForNewNote + FolderItem(
                            file = newFolder,
                            name = newFolder.name,
                            colorHex = colorHex,
                            iconEmoji = iconEmoji,
                            iconType = iconType,
                            isEmergencyFolder = false
                        )
                        viewModel.loadContent()
                    }
                    result
                }
            )
        }

        shareExportNote?.let { note ->
            val defaultName = remember(note.file.path) { note.file.nameWithoutExtension }
            SingleShareExportDialog(
                note = note,
                initialName = defaultName,
                onDismiss = { shareExportNote = null },
                onSave = { sanitizedName, format ->
                    shareExportNote = null
                    viewModel.setSelectionMode(false)
                    pendingSingleExport = PendingSingleExport(note, format, sanitizedName)
                    val ext = if (format == DocumentRepository.ShareExportFormat.PDF) "pdf" else "xopp"
                    singleSaveLauncher.launch("$sanitizedName.$ext")
                },
                onShare = { sanitizedName, format ->
                    shareExportNote = null
                    viewModel.setSelectionMode(false)
                    viewModel.setPdfConverting(true, "Preparing to share \"$sanitizedName\"...")
                    scope.launch {
                        val result = repository.shareUnifiedDocuments(
                            context = context,
                            docs = listOf(note),
                            format = format,
                            customNameForSingle = sanitizedName,
                            pdfExportManager = pdfExportManager
                        )
                        viewModel.setPdfConverting(false)
                        if (result.isFailure) {
                            snackbarHostState.showSnackbar("Failed to share: ${result.exceptionOrNull()?.message}")
                        }
                    }
                }
            )
        }

        if (showBatchShareExportDialog && batchShareExportNotes.isNotEmpty()) {
            val batchSelectedDocs = batchShareExportNotes
            if (batchSelectedDocs.size == 1) {
                showBatchShareExportDialog = false
                shareExportNote = batchSelectedDocs.first()
            } else if (batchSelectedDocs.isNotEmpty()) {
                BatchShareExportDialog(
                    selectedNotes = batchSelectedDocs,
                    onDismiss = {
                        showBatchShareExportDialog = false
                        batchShareExportNotes = emptyList()
                    },
                    onSaveBatch = { format ->
                        showBatchShareExportDialog = false
                        viewModel.setSelectionMode(false)
                        pendingBatchExportFormat = format
                        pendingBatchExportDocs = batchSelectedDocs
                        batchShareExportNotes = emptyList()
                        batchSaveLauncher.launch(null)
                    },
                    onShareBatch = { format ->
                        showBatchShareExportDialog = false
                        viewModel.setSelectionMode(false)
                        viewModel.setPdfConverting(true, "Preparing ${batchSelectedDocs.size} documents to share...")
                        batchShareExportNotes = emptyList()
                        scope.launch {
                            val result = repository.shareUnifiedDocuments(
                                context = context,
                                docs = batchSelectedDocs,
                                format = format,
                                pdfExportManager = pdfExportManager
                            )
                            viewModel.setPdfConverting(false)
                            if (result.isFailure) {
                                snackbarHostState.showSnackbar("Failed to share: ${result.exceptionOrNull()?.message}")
                            }
                        }
                    }
                )
            } else {
                showBatchShareExportDialog = false
            }
        }

        // Double-confirmation gate for cleaning up untagged recordings (ADR 0023 § 6)
        if (cleanupConfirmStep > 0 && audioModel.untagged.isNotEmpty()) {
            val targets = audioModel.untagged
            dev.ilamparithi.aournalpp.ui.hub.audio.UntaggedCleanupDoubleConfirmDialogs(
                step = cleanupConfirmStep,
                count = targets.size,
                totalBytes = targets.sumOf { it.sizeBytes },
                onDismiss = { cleanupConfirmStep = 0 },
                onProceedToStep2 = { cleanupConfirmStep = 2 },
                onConfirmDelete = {
                    cleanupConfirmStep = 0
                    if (activeAudioClip != null && targets.any { it.path == activeAudioClip?.path }) {
                        activeAudioClip = null
                    }
                    scope.launch {
                        val deleted = viewModel.deleteAudioFiles(targets)
                        snackbarHostState.showSnackbar("Deleted $deleted untagged recording(s)")
                    }
                }
            )
        }

        singleClipToDelete?.let { clip ->
            dev.ilamparithi.aournalpp.ui.common.AppAlertDialog(
                onDismissRequest = { singleClipToDelete = null },
                title = { Text(stringResource(R.string.audio_action_delete_clip)) },
                text = { Text("Delete \"${clip.fileName}\" permanently? This cannot be undone.") },
                confirmButton = {
                    val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
                    androidx.compose.material3.TextButton(
                        onClick = {
                            dismissDialog {
                                singleClipToDelete = null
                                if (activeAudioClip?.path == clip.path) {
                                    activeAudioClip = null
                                }
                                scope.launch {
                                    viewModel.deleteAudioFiles(listOf(clip))
                                    snackbarHostState.showSnackbar("Deleted \"${clip.fileName}\"")
                                }
                            }
                        }
                    ) {
                        Text(
                            text = stringResource(R.string.action_delete_permanent),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                },
                dismissButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current

                    androidx.compose.material3.TextButton(onClick = { dismissDialog { singleClipToDelete = null } }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }
    }
