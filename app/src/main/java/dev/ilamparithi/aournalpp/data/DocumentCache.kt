package dev.ilamparithi.aournalpp.data

import dev.ilamparithi.aournalpp.model.FolderItem
import dev.ilamparithi.aournalpp.model.NoteDocument
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Thread-safe in-memory cache layer for DocumentRepository.
 * Manages directory listings, note lists, metadata caches, and cache invalidation.
 */
class DocumentCache {
    val directoryCache = ConcurrentHashMap<String, Pair<List<FolderItem>, List<NoteDocument>>>()
    val homeNotesCache = ConcurrentHashMap<Int, List<NoteDocument>>()
    val recentNotesCache = ConcurrentHashMap<Int, List<NoteDocument>>()
    val folderMetaCache = ConcurrentHashMap<String, Pair<Long, FolderMetaData>>()

    private val revisionCounter = AtomicLong(0L)
    val revision: Long
        get() = revisionCounter.get()

    @Volatile var cachedContinueNote: NoteDocument? = null
    @Volatile var cachedTotalNotesCount: Int? = null
    @Volatile var cachedTotalFoldersCount: Int? = null
    @Volatile var cachedPinnedNotes: List<String>? = null
    @Volatile var cachedPinnedNotesSet: Set<String>? = null
    @Volatile var cachedPinnedNotesWithinRoot: List<String>? = null
    @Volatile var cachedPinnedNotesWithinRootSet: Set<String>? = null
    @Volatile var cachedPinnedFolders: List<String>? = null
    @Volatile var cachedOpenedNotesHistory: List<String>? = null
    @Volatile var cachedOpenedNotesTimestamps: Map<String, Long>? = null

    fun invalidateAll() {
        directoryCache.clear()
        homeNotesCache.clear()
        recentNotesCache.clear()
        folderMetaCache.clear()
        cachedContinueNote = null
        cachedTotalNotesCount = null
        cachedTotalFoldersCount = null
        cachedPinnedNotes = null
        cachedPinnedNotesSet = null
        cachedPinnedNotesWithinRoot = null
        cachedPinnedNotesWithinRootSet = null
        cachedPinnedFolders = null
        cachedOpenedNotesHistory = null
        cachedOpenedNotesTimestamps = null
        revisionCounter.incrementAndGet()
    }

    fun getDirectory(
        targetDir: File,
        query: String = "",
        showHidden: Boolean = false,
        enabledExtensions: Set<String> = DocumentRepository.SUPPORTED_EXTENSIONS
    ): Pair<List<FolderItem>, List<NoteDocument>>? {
        val extKey = enabledExtensions.sorted().joinToString(",")
        val keyWithExt = "${targetDir.absolutePath}_${query.trim()}_${showHidden}_$extKey"
        val fallbackKey = "${targetDir.absolutePath}_${query.trim()}_$showHidden"
        return directoryCache[keyWithExt] ?: directoryCache[fallbackKey]
    }

    fun putDirectory(
        targetDir: File,
        query: String = "",
        showHidden: Boolean = false,
        enabledExtensions: Set<String> = DocumentRepository.SUPPORTED_EXTENSIONS,
        data: Pair<List<FolderItem>, List<NoteDocument>>
    ) {
        val extKey = enabledExtensions.sorted().joinToString(",")
        val key = "${targetDir.absolutePath}_${query.trim()}_${showHidden}_$extKey"
        directoryCache[key] = data
    }
}
