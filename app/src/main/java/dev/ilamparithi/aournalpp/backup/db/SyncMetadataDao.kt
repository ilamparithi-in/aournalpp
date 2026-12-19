package dev.ilamparithi.aournalpp.backup.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface SyncMetadataDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(entity: SyncMetadataEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateAll(entities: List<SyncMetadataEntity>)

    @Query("SELECT * FROM sync_metadata WHERE serviceId = :serviceId AND scope = :scope AND relativePath = :relativePath LIMIT 1")
    suspend fun getByServiceScopeAndPath(serviceId: String, scope: String, relativePath: String): SyncMetadataEntity?

    @Query("SELECT * FROM sync_metadata WHERE serviceId = :serviceId AND relativePath = :relativePath LIMIT 1")
    suspend fun getByServiceAndPath(serviceId: String, relativePath: String): SyncMetadataEntity?

    @Query("SELECT * FROM sync_metadata WHERE serviceId = :serviceId")
    suspend fun getAllForService(serviceId: String): List<SyncMetadataEntity>

    @Query("SELECT * FROM sync_metadata WHERE serviceId = :serviceId AND scope = :scope")
    suspend fun getForServiceAndScope(serviceId: String, scope: String): List<SyncMetadataEntity>

    @Query("SELECT * FROM sync_metadata WHERE serviceId = :serviceId AND isDeletedLocally = 0 AND isDeletedRemotely = 0")
    suspend fun getActiveForService(serviceId: String): List<SyncMetadataEntity>

    @Query("SELECT * FROM sync_metadata WHERE serviceId = :serviceId AND (isDeletedLocally = 1 OR isDeletedRemotely = 1)")
    suspend fun getTombstonesForService(serviceId: String): List<SyncMetadataEntity>

    @Query("UPDATE sync_metadata SET isDeletedLocally = 1, tombstoneEpochMs = :timestamp, localSha256 = NULL WHERE serviceId = :serviceId AND scope = :scope AND relativePath = :relativePath")
    suspend fun markDeletedLocally(serviceId: String, scope: String, relativePath: String, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE sync_metadata SET isDeletedRemotely = 1, tombstoneEpochMs = :timestamp, remoteHash = NULL WHERE serviceId = :serviceId AND scope = :scope AND relativePath = :relativePath")
    suspend fun markDeletedRemotely(serviceId: String, scope: String, relativePath: String, timestamp: Long = System.currentTimeMillis())

    @Query("DELETE FROM sync_metadata WHERE serviceId = :serviceId AND scope = :scope AND relativePath = :relativePath")
    suspend fun delete(serviceId: String, scope: String, relativePath: String)

    @Query("DELETE FROM sync_metadata WHERE serviceId = :serviceId AND relativePath = :relativePath")
    suspend fun delete(serviceId: String, relativePath: String)

    @Query("DELETE FROM sync_metadata WHERE serviceId = :serviceId")
    suspend fun deleteAllForService(serviceId: String)

    @Query("DELETE FROM sync_metadata WHERE (isDeletedLocally = 1 AND isDeletedRemotely = 1) OR (tombstoneEpochMs > 0 AND tombstoneEpochMs < :cutoffTimestamp)")
    suspend fun purgeExpiredTombstones(cutoffTimestamp: Long)

    @Query(
        "UPDATE OR REPLACE sync_metadata SET scope = 'config' " +
            "WHERE scope = 'notes' AND (relativePath LIKE '.config/%' OR relativePath = '.aoppfolder' OR relativePath LIKE '%/.aoppfolder')"
    )
    suspend fun migrateConfigScopes()

    @Query("DELETE FROM sync_metadata")
    suspend fun clearAll()
}
