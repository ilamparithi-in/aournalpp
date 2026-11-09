package dev.ilamparithi.aournalpp.backup

import dev.ilamparithi.aournalpp.backup.db.SyncMetadataEntity
import dev.ilamparithi.aournalpp.backup.engine.LocalFileState
import dev.ilamparithi.aournalpp.backup.engine.ThreeWayReconciler
import dev.ilamparithi.aournalpp.backup.model.ReconciliationClassification
import dev.ilamparithi.aournalpp.backup.model.RemoteFileMetadata
import dev.ilamparithi.aournalpp.backup.model.ServiceConfig
import dev.ilamparithi.aournalpp.backup.model.StorageProviderType
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TombstoneLifecycleTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var reconciler: ThreeWayReconciler
    private lateinit var serviceConfig: ServiceConfig
    private lateinit var testFile: File

    @Before
    fun setUp() {
        reconciler = ThreeWayReconciler()
        serviceConfig = ServiceConfig(
            id = "test_tombstone_srv",
            name = "Nextcloud",
            providerType = StorageProviderType.NEXTCLOUD
        )
        testFile = tempFolder.newFile("sample.xopp").apply { writeText("Sample Content") }
    }

    @Test
    fun testLocalTombstone_PreventsResurrectionAsNewFile() {
        // Base metadata record exists with active local tombstone
        val baseTombstone = SyncMetadataEntity(
            serviceId = serviceConfig.id,
            relativePath = "Notes/deleted_note.xopp",
            scope = "notes",
            localSha256 = null, // null because deleted locally
            remoteHash = "hash123",
            localLastModified = 1000L,
            remoteLastModified = 1000L,
            sizeBytes = 100L,
            lastSyncedAt = 1000L,
            isDeletedLocally = true,
            tombstoneEpochMs = 2000L
        )

        // Remote file still exists on cloud (unchanged)
        val remoteFile = RemoteFileMetadata(
            remotePath = "Aournalpp/Notes/deleted_note.xopp",
            isDirectory = false,
            sizeBytes = 100L,
            lastModifiedEpochMs = 1000L,
            contentHash = "hash123"
        )

        // Evaluate: Local file is null (absent from disk)
        val classification = reconciler.classify(
            local = null,
            base = baseTombstone,
            remote = remoteFile
        )

        // Must classify as LOCAL_DELETION (propagate delete to cloud), NOT as NEW_REMOTE_FILE (resurrecting note)!
        assertEquals(ReconciliationClassification.LOCAL_DELETION, classification)
    }

    @Test
    fun testLocalTombstone_RemoteModifiedSinceDeletion_TriggersConflict() {
        // Base metadata record exists with local tombstone
        val baseTombstone = SyncMetadataEntity(
            serviceId = serviceConfig.id,
            relativePath = "Notes/deleted_note.xopp",
            scope = "notes",
            localSha256 = null,
            remoteHash = "hash123",
            localLastModified = 1000L,
            remoteLastModified = 1000L,
            sizeBytes = 100L,
            lastSyncedAt = 1000L,
            isDeletedLocally = true,
            tombstoneEpochMs = 2000L
        )

        // Remote file was modified by collaborator after deletion
        val remoteModified = RemoteFileMetadata(
            remotePath = "Aournalpp/Notes/deleted_note.xopp",
            isDirectory = false,
            sizeBytes = 250L,
            lastModifiedEpochMs = 5000L,
            contentHash = "hashNewEdit"
        )

        val classification = reconciler.classify(
            local = null,
            base = baseTombstone,
            remote = remoteModified
        )

        assertEquals(ReconciliationClassification.DELETE_MOD_CONFLICT, classification)
    }

    @Test
    fun testRemoteTombstone_PreventsResurrectionUpload() {
        val baseTombstone = SyncMetadataEntity(
            serviceId = serviceConfig.id,
            relativePath = "Notes/note.xopp",
            scope = "notes",
            localSha256 = "hash123",
            remoteHash = null, // null because deleted remotely
            localLastModified = 1000L,
            sizeBytes = 100L,
            lastSyncedAt = 1000L,
            isDeletedRemotely = true,
            tombstoneEpochMs = 2000L
        )

        val local = LocalFileState(
            relativePath = "Notes/note.xopp",
            file = testFile,
            sizeBytes = 100L,
            lastModifiedEpochMs = 1000L,
            sha256 = "hash123"
        )

        val classification = reconciler.classify(
            local = local,
            base = baseTombstone,
            remote = null
        )

        // Must classify as REMOTE_DELETION, not NEW_LOCAL_FILE
        assertEquals(ReconciliationClassification.REMOTE_DELETION, classification)
    }

    @Test
    fun testDualDeletion_PurgesTombstone() {
        val baseTombstone = SyncMetadataEntity(
            serviceId = serviceConfig.id,
            relativePath = "Notes/note.xopp",
            scope = "notes",
            localSha256 = null,
            remoteHash = null,
            localLastModified = 1000L,
            sizeBytes = 100L,
            lastSyncedAt = 1000L,
            isDeletedLocally = true,
            isDeletedRemotely = true,
            tombstoneEpochMs = 2000L
        )

        val classification = reconciler.classify(
            local = null,
            base = baseTombstone,
            remote = null
        )

        assertEquals(ReconciliationClassification.DUAL_DELETION, classification)
    }
}
