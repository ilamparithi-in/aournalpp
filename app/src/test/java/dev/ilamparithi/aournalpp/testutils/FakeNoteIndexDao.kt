package dev.ilamparithi.aournalpp.testutils

import dev.ilamparithi.aournalpp.data.db.IndexedNoteEntity
import dev.ilamparithi.aournalpp.data.db.NoteAudioMetaTuple
import dev.ilamparithi.aournalpp.data.db.NoteIndexDao
import dev.ilamparithi.aournalpp.data.db.NoteIndexMetaTuple
import dev.ilamparithi.aournalpp.data.db.PathTimestampTuple
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.util.concurrent.ConcurrentHashMap

class FakeNoteIndexDao : NoteIndexDao {

    private val storage = ConcurrentHashMap<String, IndexedNoteEntity>()
    private val changes = MutableStateFlow(0)
    var upsertCallCount: Int = 0
        private set
    var likeCallCount: Int = 0
        private set

    override suspend fun searchNotesLike(
        folderPath: String,
        folderPathPrefix: String,
        query: String,
        allowedExtensions: Set<String>
    ): List<IndexedNoteEntity> {
        likeCallCount++
        val q = query.lowercase()
        return storage.values
            .filter { entity ->
                val inFolder = entity.folderPath == folderPath || entity.folderPath.startsWith(folderPathPrefix)
                val matchingExt = allowedExtensions.contains(entity.extension.lowercase())
                val matchesQuery = entity.title.lowercase().contains(q) || entity.tags.lowercase().contains(q)
                inFolder && matchingExt && matchesQuery
            }
            .sortedByDescending { it.lastModifiedMs }
    }

    override suspend fun upsertNotes(notes: List<IndexedNoteEntity>) {
        upsertCallCount++
        notes.forEach { storage[it.path] = it }
        changes.value++
    }

    override suspend fun deleteByPath(path: String) {
        storage.remove(path)
        changes.value++
    }

    override suspend fun deleteByFolderPath(folderPath: String, folderPathPrefix: String) {
        storage.keys.removeIf { path ->
            val entity = storage[path]
            entity != null && (entity.folderPath == folderPath || entity.folderPath.startsWith(folderPathPrefix))
        }
        changes.value++
    }

    override suspend fun getFolderTimestamps(folderPath: String): List<PathTimestampTuple> {
        return storage.values
            .filter { it.folderPath == folderPath }
            .map { PathTimestampTuple(it.path, it.lastModifiedMs) }
    }

    override suspend fun getSubtreeTimestamps(folderPath: String, folderPathPrefix: String): List<PathTimestampTuple> {
        return storage.values
            .filter { it.folderPath == folderPath || it.folderPath.startsWith(folderPathPrefix) }
            .map { PathTimestampTuple(it.path, it.lastModifiedMs) }
    }

    override suspend fun getCount(): Int {
        return storage.size
    }

    override suspend fun getNotesWithAudio(): List<IndexedNoteEntity> =
        storage.values
            .filter { it.audioCount > 0 && it.extension.lowercase() in setOf("xopp", "xoj") }
            .sortedByDescending { it.lastModifiedMs }

    override fun observeNotesWithAudio(): Flow<List<IndexedNoteEntity>> =
        changes.map { getNotesWithAudio() }

    override suspend fun getAllNonPdfNotes(): List<IndexedNoteEntity> =
        storage.values
            .filter { it.extension.lowercase() in setOf("xopp", "xoj") }
            .sortedByDescending { it.lastModifiedMs }

    override suspend fun getAudioMetaForPaths(paths: List<String>): List<NoteAudioMetaTuple> =
        paths.mapNotNull { storage[it] }.map {
            NoteAudioMetaTuple(it.path, it.audioFilesCsv, it.audioCount, it.missingAudioCount)
        }

    override suspend fun getIndexMetaForPaths(paths: List<String>): List<NoteIndexMetaTuple> =
        paths.mapNotNull { storage[it] }.map {
            NoteIndexMetaTuple(
                path = it.path,
                lastModifiedMs = it.lastModifiedMs,
                audioFilesCsv = it.audioFilesCsv,
                audioCount = it.audioCount,
                missingAudioCount = it.missingAudioCount,
                isEmpty = it.isEmpty
            )
        }

    override suspend fun updateMissingAudioCount(path: String, missingCount: Int) {
        storage[path]?.let {
            storage[path] = it.copy(missingAudioCount = missingCount)
            changes.value++
        }
    }

    override suspend fun clearAll() {
        storage.clear()
        changes.value++
    }
}
