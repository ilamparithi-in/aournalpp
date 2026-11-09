package dev.ilamparithi.aournalpp.backup.db

import androidx.room.Entity
import androidx.room.Index

/**
 * Room database entity storing file synchronization hashes, timestamps, and tombstones
 * to facilitate deterministic 3-way reconciliation and prevent zombie file resurrection.
 */
@Entity(
    tableName = "sync_metadata",
    primaryKeys = ["serviceId", "scope", "relativePath"],
    indices = [
        Index(value = ["serviceId", "scope"], name = "idx_sync_metadata_service_scope"),
        Index(value = ["serviceId", "isDeletedLocally", "isDeletedRemotely"], name = "idx_sync_metadata_tombstone")
    ]
)
data class SyncMetadataEntity(
    val serviceId: String,
    val relativePath: String,
    val scope: String,
    val localSha256: String?, // NULL if deleted locally (tombstone active)
    val remoteHash: String?, // ETag, MD5, or SHA-256 (NULL if deleted remotely)
    val localLastModified: Long,
    val remoteLastModified: Long = 0L,
    val sizeBytes: Long,
    val lastSyncedAt: Long,
    val deviceId: String = "",
    val isDeletedLocally: Boolean = false,
    val isDeletedRemotely: Boolean = false,
    val tombstoneEpochMs: Long = 0L,
    val syncStatus: String = "IN_SYNC" // IN_SYNC, CONFLICT, PENDING_UPLOAD, PENDING_DOWNLOAD
)
