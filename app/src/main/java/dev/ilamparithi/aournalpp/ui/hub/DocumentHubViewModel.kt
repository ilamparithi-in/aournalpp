package dev.ilamparithi.aournalpp.ui.hub

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.ilamparithi.aournalpp.data.AppPreferences
import dev.ilamparithi.aournalpp.data.DocumentRepository
import dev.ilamparithi.aournalpp.model.FolderItem
import dev.ilamparithi.aournalpp.model.NoteDocument
import dev.ilamparithi.aournalpp.model.NoteFileType
import dev.ilamparithi.aournalpp.runtime.PdfExportManager
import dev.ilamparithi.aournalpp.runtime.ProcessSupervisor
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import dev.ilamparithi.aournalpp.utils.ThumbnailManager
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class DocumentHubViewModel @JvmOverloads constructor(
    application: Application,
    val repository: DocumentRepository = DocumentRepository.getInstance(application),
    val env: LinuxEnvironment = repository.getLinuxEnvironment(),
    val supervisor: ProcessSupervisor = ProcessSupervisor(env),
    val pdfExportManager: PdfExportManager = PdfExportManager(env, supervisor),
    val prefs: SharedPreferences = AppPreferences.getGeneral(application),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : AndroidViewModel(application) {

    private val _currentDirectory = MutableStateFlow(repository.getRootNotesDirectory())
    val currentDirectory: StateFlow<File> = _currentDirectory.asStateFlow()

    private val initialRootCache = repository.getCachedDirectory(
        repository.getRootNotesDirectory(), "", false
    )

    private val _folders = MutableStateFlow<List<FolderItem>>(initialRootCache?.first ?: emptyList())
    val folders: StateFlow<List<FolderItem>> = _folders.asStateFlow()

    private val _siblingFolders = MutableStateFlow<List<File>>(emptyList())
    val siblingFolders: StateFlow<List<File>> = _siblingFolders.asStateFlow()

    private val _notes = MutableStateFlow<List<NoteDocument>>(initialRootCache?.second ?: emptyList())
    val notes: StateFlow<List<NoteDocument>> = _notes.asStateFlow()

    private val _trashedNotes = MutableStateFlow<List<NoteDocument>>(emptyList())
    val trashedNotes: StateFlow<List<NoteDocument>> = _trashedNotes.asStateFlow()

    private val _isDirectoryLoading = MutableStateFlow(initialRootCache == null)
    val isDirectoryLoading: StateFlow<Boolean> = _isDirectoryLoading.asStateFlow()

    private val _isTrashLoading = MutableStateFlow(false)
    val isTrashLoading: StateFlow<Boolean> = _isTrashLoading.asStateFlow()

    private var hasLoadedTrashOnce = false

    private val _recentNotes = MutableStateFlow<List<NoteDocument>>(
        repository.getCachedRecentNotes(10) ?: emptyList()
    )
    val recentNotes: StateFlow<List<NoteDocument>> = _recentNotes.asStateFlow()

    init {
        if (_recentNotes.value.isEmpty()) {
            viewModelScope.launch(ioDispatcher) {
                val recents = repository.getAllRecentNotes(10)
                if (recents.isNotEmpty() && _recentNotes.value.isEmpty()) {
                    _recentNotes.value = recents
                }
            }
        }
    }

    private val _isViewingTrash = MutableStateFlow(false)
    val isViewingTrash: StateFlow<Boolean> = _isViewingTrash.asStateFlow()

    private val _isGridView = MutableStateFlow(prefs.getBoolean("pref_is_grid_view", true))
    val isGridView: StateFlow<Boolean> = _isGridView.asStateFlow()

    private val _showHiddenFiles = MutableStateFlow(prefs.getBoolean("pref_show_hidden_files", false))
    val showHiddenFiles: StateFlow<Boolean> = _showHiddenFiles.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isSearchActive = MutableStateFlow(false)
    val isSearchActive: StateFlow<Boolean> = _isSearchActive.asStateFlow()

    private val _isSelectionMode = MutableStateFlow(false)
    val isSelectionMode: StateFlow<Boolean> = _isSelectionMode.asStateFlow()

    private val _selectedNotePaths = MutableStateFlow<Set<String>>(emptySet())
    val selectedNotePaths: StateFlow<Set<String>> = _selectedNotePaths.asStateFlow()

    private val _lastSelectedNotePath = MutableStateFlow<String?>(null)
    val lastSelectedNotePath: StateFlow<String?> = _lastSelectedNotePath.asStateFlow()

    private val _selectedFolderPaths = MutableStateFlow<Set<String>>(emptySet())
    val selectedFolderPaths: StateFlow<Set<String>> = _selectedFolderPaths.asStateFlow()

    private val _lastSelectedFolderPath = MutableStateFlow<String?>(null)
    val lastSelectedFolderPath: StateFlow<String?> = _lastSelectedFolderPath.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _isPdfConverting = MutableStateFlow(false)
    val isPdfConverting: StateFlow<Boolean> = _isPdfConverting.asStateFlow()

    private val _convertingMessage = MutableStateFlow("")
    val convertingMessage: StateFlow<String> = _convertingMessage.asStateFlow()

    private val _quarantinedEmergencySave = MutableStateFlow<File?>(null)
    val quarantinedEmergencySave: StateFlow<File?> = _quarantinedEmergencySave.asStateFlow()

    private val _showEmergencyDialog = MutableStateFlow(false)
    val showEmergencyDialog: StateFlow<Boolean> = _showEmergencyDialog.asStateFlow()

    private var loadContentJob: Job? = null

    private val _showAutoloadOverrideDialog = MutableStateFlow(false)
    val showAutoloadOverrideDialog: StateFlow<Boolean> = _showAutoloadOverrideDialog.asStateFlow()

    private val _pendingFocusAudioFileName = MutableStateFlow<String?>(null)
    val pendingFocusAudioFileName: StateFlow<String?> = _pendingFocusAudioFileName.asStateFlow()

    private val _audioFolderViewMode = MutableStateFlow(
        dev.ilamparithi.aournalpp.ui.hub.audio.AudioFolderViewMode.GROUPED
    )
    val audioFolderViewMode: StateFlow<dev.ilamparithi.aournalpp.ui.hub.audio.AudioFolderViewMode> =
        _audioFolderViewMode.asStateFlow()

    private val _hasAnyNotesInAudioFolder = MutableStateFlow(false)
    val hasAnyNotesInAudioFolder: StateFlow<Boolean> = _hasAnyNotesInAudioFolder.asStateFlow()

    private val _indexedAudio = MutableStateFlow<List<dev.ilamparithi.aournalpp.data.db.IndexedAudioEntity>>(emptyList())
    val indexedAudio: StateFlow<List<dev.ilamparithi.aournalpp.data.db.IndexedAudioEntity>> = _indexedAudio.asStateFlow()

    private val _allIndexedNonPdfNotes = MutableStateFlow<List<dev.ilamparithi.aournalpp.data.db.IndexedNoteEntity>>(emptyList())
    val allIndexedNonPdfNotes: StateFlow<List<dev.ilamparithi.aournalpp.data.db.IndexedNoteEntity>> =
        _allIndexedNonPdfNotes.asStateFlow()

    fun cycleViewMode(isAudioFolder: Boolean) {
        if (isAudioFolder) {
            _audioFolderViewMode.value = _audioFolderViewMode.value.next()
        } else {
            toggleGridView()
        }
    }

    fun navigateToAudioFolder(focusFileName: String? = null, filterQuery: String? = null) {
        val audioDir = env.getAudioDirectory()
        _isViewingTrash.value = false
        _currentDirectory.value = audioDir
        _pendingFocusAudioFileName.value = focusFileName
        if (filterQuery != null) {
            _searchQuery.value = filterQuery
            _isSearchActive.value = filterQuery.isNotBlank()
        } else {
            _searchQuery.value = ""
            _isSearchActive.value = false
        }
        loadContentNowAsync()
    }

    suspend fun deleteAudioFiles(audioItems: List<dev.ilamparithi.aournalpp.data.db.IndexedAudioEntity>): Int =
        withContext(ioDispatcher) {
            var deleted = 0
            val deletedPaths = mutableListOf<String>()
            for (item in audioItems) {
                val file = File(item.path)
                val ok = !file.exists() || file.delete()
                if (ok) {
                    deleted++
                    deletedPaths.add(item.path)
                }
            }
            if (deletedPaths.isNotEmpty()) {
                for (chunk in deletedPaths.chunked(500)) {
                    try {
                        repository.audioIndexDao.deleteByPaths(chunk)
                    } catch (_: Exception) {
                    }
                }
            }
            val synced = repository.syncAudioFolderIndex()
            _indexedAudio.value = synced
            _allIndexedNonPdfNotes.value = try {
                repository.noteIndexDao.getAllNonPdfNotes()
            } catch (_: Exception) {
                emptyList()
            }
            deleted
        }

    fun consumePendingFocusAudioFileName() {
        _pendingFocusAudioFileName.value = null
    }

    private fun loadContentNowAsync() {
        loadContent(delayMs = 0L)
    }

    private val _enabledFileTypes = MutableStateFlow<Set<NoteFileType>>(loadEnabledFileTypes())
    val enabledFileTypes: StateFlow<Set<NoteFileType>> = _enabledFileTypes.asStateFlow()

    private fun loadEnabledFileTypes(): Set<NoteFileType> = AppPreferences.loadEnabledFileTypes(prefs)

    fun toggleFileType(type: NoteFileType) {
        val current = _enabledFileTypes.value
        if (current.contains(type)) {
            // Invariant: allow unchecking at most 2 (at least 1 must remain checked)
            if (current.size > 1) {
                val updated = current - type
                _enabledFileTypes.value = updated
                AppPreferences.saveEnabledFileTypes(prefs, updated)
                loadContent()
            }
        } else {
            val updated = current + type
            _enabledFileTypes.value = updated
            AppPreferences.saveEnabledFileTypes(prefs, updated)
            loadContent()
        }
    }

    fun setCurrentDirectory(directory: File) {
        if (_isSelectionMode.value) return
        _currentDirectory.value = directory
        val cached = repository.getCachedDirectory(
            directory,
            _searchQuery.value,
            _showHiddenFiles.value,
            _enabledFileTypes.value.map { it.extension }.toSet()
        )
        _folders.value = cached?.first ?: emptyList()
        _notes.value = cached?.second ?: emptyList()
        _isDirectoryLoading.value = cached == null
        if (directory == repository.getRootNotesDirectory()) {
            _siblingFolders.value = emptyList()
        }
    }

    fun setViewingTrash(viewing: Boolean) {
        _isViewingTrash.value = viewing
        if (viewing && !hasLoadedTrashOnce) {
            _isTrashLoading.value = true
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSearchActive(active: Boolean) {
        _isSearchActive.value = active
    }

    fun setSelectionMode(enabled: Boolean) {
        _isSelectionMode.value = enabled
        if (!enabled) {
            _selectedNotePaths.value = emptySet()
            _lastSelectedNotePath.value = null
            _selectedFolderPaths.value = emptySet()
            _lastSelectedFolderPath.value = null
        }
    }

    fun setSelectedNotePaths(paths: Set<String>) {
        _selectedNotePaths.value = paths
    }

    fun setLastSelectedNotePath(path: String?) {
        _lastSelectedNotePath.value = path
    }

    fun setSelectedFolderPaths(paths: Set<String>) {
        _selectedFolderPaths.value = paths
    }

    fun setLastSelectedFolderPath(path: String?) {
        _lastSelectedFolderPath.value = path
    }

    fun toggleGridView() {
        val updated = !_isGridView.value
        _isGridView.value = updated
        prefs.edit().putBoolean("pref_is_grid_view", updated).apply()
    }

    fun toggleShowHiddenFiles() {
        val updated = !_showHiddenFiles.value
        _showHiddenFiles.value = updated
        prefs.edit().putBoolean("pref_show_hidden_files", updated).apply()
        loadContent()
    }

    fun setPdfConverting(converting: Boolean, message: String = "") {
        _isPdfConverting.value = converting
        _convertingMessage.value = message
    }

    fun dismissEmergencyDialog() {
        _showEmergencyDialog.value = false
    }

    fun clearQuarantinedEmergencySave() {
        _quarantinedEmergencySave.value = null
    }

    fun dismissAutoloadOverrideDialog() {
        _showAutoloadOverrideDialog.value = false
        env.clearPendingAutoloadOverrideNotification()
    }

    suspend fun loadContentNow() {
        if (!repository.isWithinRootDirectory(_currentDirectory.value)) {
            _currentDirectory.value = repository.getRootNotesDirectory()
        }
        if (_isViewingTrash.value) {
            if (!hasLoadedTrashOnce) {
                _isTrashLoading.value = true
            }
            try {
                _trashedNotes.value = repository.scanTrash()
                hasLoadedTrashOnce = true
            } finally {
                _isTrashLoading.value = false
            }
        } else {
            val isAudioDir = repository.isDesignatedAudioFolder(_currentDirectory.value)
            val activeExts = _enabledFileTypes.value.map { it.extension }.toSet()
            val hasCache = repository.getCachedDirectory(
                _currentDirectory.value,
                _searchQuery.value,
                _showHiddenFiles.value,
                activeExts
            ) != null
            if (!hasCache) {
                _isDirectoryLoading.value = true
            }
            try {
                val (fList, nList) = repository.scanDirectory(
                    targetDir = _currentDirectory.value,
                    query = _searchQuery.value,
                    showHidden = _showHiddenFiles.value,
                    enabledExtensions = activeExts
                )
                _folders.value = fList
                _notes.value = nList
            } finally {
                _isDirectoryLoading.value = false
            }

            val activeDir = _currentDirectory.value
            val rootDir = repository.getRootNotesDirectory()
            _siblingFolders.value = withContext(ioDispatcher) {
                loadSiblingFolders(
                    currentDirectory = activeDir,
                    rootDirectory = rootDir,
                    showHiddenFiles = _showHiddenFiles.value
                )
            }

            if (isAudioDir) {
                _hasAnyNotesInAudioFolder.value = withContext(ioDispatcher) {
                    val dir = _currentDirectory.value
                    dir.listFiles { f ->
                        f.isFile && !f.name.startsWith(".") &&
                            f.extension.lowercase() in DocumentRepository.SUPPORTED_EXTENSIONS
                    }?.isNotEmpty() == true
                }
                _indexedAudio.value = repository.syncAudioFolderIndex()
                _allIndexedNonPdfNotes.value = withContext(ioDispatcher) {
                    try {
                        repository.noteIndexDao.getAllNonPdfNotes()
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            } else {
                _hasAnyNotesInAudioFolder.value = false
            }

            if (repository.isRootNotesDirectory(_currentDirectory.value)) {
                val recents = repository.getAllRecentNotes(10)
                if (recents != _recentNotes.value) {
                    _recentNotes.value = recents
                }
            }

            val emergencyFile = withContext(ioDispatcher) {
                val f = env.checkAndQuarantineEmergencySave()
                if (f != null && f.exists() && f.length() > 0) f else null
            }
            if (emergencyFile != null) {
                if (_quarantinedEmergencySave.value == null) {
                    _quarantinedEmergencySave.value = emergencyFile
                    _showEmergencyDialog.value = true
                }
            }
        }

        val autoloadOverridden = withContext(ioDispatcher) { env.checkAndOverrideAutoloadPreference() }
        if (autoloadOverridden || env.hasPendingAutoloadOverrideNotification()) {
            _showAutoloadOverrideDialog.value = true
        }
    }

    fun loadContent(delayMs: Long = 0L) {
        loadContentJob?.cancel()
        loadContentJob = viewModelScope.launch {
            if (delayMs > 0L) delay(delayMs)
            loadContentNow()
        }
    }

    fun refresh() {
        loadContentJob?.cancel()
        loadContentJob = viewModelScope.launch {
            _isRefreshing.value = true
            try {
                loadContentNow()
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    companion object {
        /**
         * Pure helper deciding whether the empty state ("No files" / empty trash) may be shown.
         * Never returns true while a directory or trash scan is still loading.
         */
        fun shouldShowEmptyState(
            isLoading: Boolean,
            hasFolders: Boolean,
            hasNotes: Boolean,
            hasAudioItems: Boolean
        ): Boolean = !isLoading && !hasFolders && !hasNotes && !hasAudioItems
    }
}
