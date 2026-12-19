package dev.ilamparithi.aournalpp.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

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

    @Query("DELETE FROM indexed_notes")
    suspend fun clearAll()
}
