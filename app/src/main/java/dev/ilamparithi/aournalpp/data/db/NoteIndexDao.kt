package dev.ilamparithi.aournalpp.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteIndexDao {

    @Query("""
        SELECT * FROM indexed_notes
        WHERE (folderPath = :folderPath OR folderPath LIKE :folderPathPrefix || '%' ESCAPE '\')
          AND extension IN (:allowedExtensions)
          AND (title LIKE '%' || :query || '%' ESCAPE '\' OR tags LIKE '%' || :query || '%' ESCAPE '\')
        ORDER BY lastModifiedMs DESC
    """)
    suspend fun searchNotesLike(
        folderPath: String,
        folderPathPrefix: String,
        query: String,
        allowedExtensions: Set<String>
    ): List<IndexedNoteEntity>

    @Upsert
    suspend fun upsertNotes(notes: List<IndexedNoteEntity>)

    @Query("DELETE FROM indexed_notes WHERE path = :path")
    suspend fun deleteByPath(path: String)

    @Query("DELETE FROM indexed_notes WHERE folderPath = :folderPath OR folderPath LIKE :folderPathPrefix || '%' ESCAPE '\\'")
    suspend fun deleteByFolderPath(folderPath: String, folderPathPrefix: String)

    @Query("SELECT path, lastModifiedMs FROM indexed_notes WHERE folderPath = :folderPath")
    suspend fun getFolderTimestamps(folderPath: String): List<PathTimestampTuple>

    @Query("""
        SELECT path, lastModifiedMs FROM indexed_notes
        WHERE folderPath = :folderPath OR folderPath LIKE :folderPathPrefix || '%' ESCAPE '\'
    """)
    suspend fun getSubtreeTimestamps(folderPath: String, folderPathPrefix: String): List<PathTimestampTuple>

    @Query("SELECT COUNT(*) FROM indexed_notes")
    suspend fun getCount(): Int

    @Query("SELECT * FROM indexed_notes WHERE audioCount > 0 AND extension IN ('xopp', 'xoj') ORDER BY lastModifiedMs DESC")
    suspend fun getNotesWithAudio(): List<IndexedNoteEntity>

    @Query("SELECT * FROM indexed_notes WHERE audioCount > 0 AND extension IN ('xopp', 'xoj') ORDER BY lastModifiedMs DESC")
    fun observeNotesWithAudio(): Flow<List<IndexedNoteEntity>>

    @Query("SELECT * FROM indexed_notes WHERE extension IN ('xopp', 'xoj') ORDER BY lastModifiedMs DESC")
    suspend fun getAllNonPdfNotes(): List<IndexedNoteEntity>

    @Query("SELECT path, audioFilesCsv, audioCount, missingAudioCount FROM indexed_notes WHERE path IN (:paths)")
    suspend fun getAudioMetaForPaths(paths: List<String>): List<NoteAudioMetaTuple>

    @Query("SELECT path, lastModifiedMs, audioFilesCsv, audioCount, missingAudioCount, isEmpty FROM indexed_notes WHERE path IN (:paths)")
    suspend fun getIndexMetaForPaths(paths: List<String>): List<NoteIndexMetaTuple>

    @Query("UPDATE indexed_notes SET missingAudioCount = :missingCount WHERE path = :path")
    suspend fun updateMissingAudioCount(path: String, missingCount: Int)

    @Query("DELETE FROM indexed_notes")
    suspend fun clearAll()
}
