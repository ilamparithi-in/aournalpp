package dev.ilamparithi.aournalpp.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface AudioIndexDao {

    @Query("SELECT * FROM indexed_audio ORDER BY lastModifiedMs DESC")
    fun observeAll(): Flow<List<IndexedAudioEntity>>

    @Query("SELECT * FROM indexed_audio ORDER BY lastModifiedMs DESC")
    suspend fun getAll(): List<IndexedAudioEntity>

    @Query("SELECT path, lastModifiedMs FROM indexed_audio")
    suspend fun getAllTimestamps(): List<PathTimestampTuple>

    @Query("SELECT fileName FROM indexed_audio")
    suspend fun getAllFileNames(): List<String>

    @Upsert
    suspend fun upsertAll(items: List<IndexedAudioEntity>)

    @Query("DELETE FROM indexed_audio WHERE path IN (:paths)")
    suspend fun deleteByPaths(paths: List<String>)

    @Query("DELETE FROM indexed_audio")
    suspend fun clearAll()
}
