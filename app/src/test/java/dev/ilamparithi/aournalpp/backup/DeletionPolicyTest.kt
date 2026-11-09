package dev.ilamparithi.aournalpp.backup

import dev.ilamparithi.aournalpp.backup.db.SyncMetadataEntity
import dev.ilamparithi.aournalpp.backup.engine.LocalFileState
import dev.ilamparithi.aournalpp.backup.engine.ThreeWayReconciler
import dev.ilamparithi.aournalpp.backup.model.LocalDeletionPolicy
import dev.ilamparithi.aournalpp.backup.model.RemoteDeletionPolicy
import dev.ilamparithi.aournalpp.backup.model.RemoteFileMetadata
import dev.ilamparithi.aournalpp.backup.model.ServiceConfig
import dev.ilamparithi.aournalpp.backup.model.StorageProviderType
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DeletionPolicyTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var reconciler: ThreeWayReconciler
    private lateinit var testFile: File

    @Before
    fun setUp() {
        reconciler = ThreeWayReconciler()
        testFile = tempFolder.newFile("sample.xopp").apply { writeText("Sample Content") }
    }

    @Test
    fun testRemoteDeletionPolicy_MoveToTrash() {
        val service = ServiceConfig(
            id = "srv_trash",
            name = "Nextcloud",
            providerType = StorageProviderType.NEXTCLOUD,
            remoteDeletionPolicy = RemoteDeletionPolicy.MOVE_TO_REMOTE_TRASH
        )

        val base = SyncMetadataEntity(
            serviceId = service.id,
            relativePath = "Notes/sample.xopp",
            scope = "notes",
            localSha256 = "hash1",
            remoteHash = "hash1",
            localLastModified = 1000L,
            sizeBytes = 50L,
            lastSyncedAt = 1000L
        )
        val remote = RemoteFileMetadata("Aournalpp/Notes/sample.xopp", false, 50L, 1000L, "hash1")

        // Local file is deleted
        val plan = reconciler.reconcile(
            serviceConfig = service,
            scope = "notes",
            localFiles = emptyMap(),
            baseMetadata = mapOf("Notes/sample.xopp" to base),
            remoteFiles = mapOf("Notes/sample.xopp" to remote),
            resolveRemotePath = { "Aournalpp/$it" }
        )

        assertEquals("Should queue remote deletion for trash", 1, plan.remoteDeletions.size)
        assertEquals(0, plan.tombstonesToPurge.size)
    }

    @Test
    fun testRemoteDeletionPolicy_DetachAndKeepRemote() {
        val service = ServiceConfig(
            id = "srv_detach",
            name = "Nextcloud",
            providerType = StorageProviderType.NEXTCLOUD,
            remoteDeletionPolicy = RemoteDeletionPolicy.DETACH_AND_KEEP_REMOTE
        )

        val base = SyncMetadataEntity(
            serviceId = service.id,
            relativePath = "Notes/sample.xopp",
            scope = "notes",
            localSha256 = "hash1",
            remoteHash = "hash1",
            localLastModified = 1000L,
            sizeBytes = 50L,
            lastSyncedAt = 1000L
        )
        val remote = RemoteFileMetadata("Aournalpp/Notes/sample.xopp", false, 50L, 1000L, "hash1")

        // Local file is deleted, but user chose DETACH_AND_KEEP_REMOTE
        val plan = reconciler.reconcile(
            serviceConfig = service,
            scope = "notes",
            localFiles = emptyMap(),
            baseMetadata = mapOf("Notes/sample.xopp" to base),
            remoteFiles = mapOf("Notes/sample.xopp" to remote),
            resolveRemotePath = { "Aournalpp/$it" }
        )

        assertEquals("Remote should NOT be deleted", 0, plan.remoteDeletions.size)
        assertEquals("Local tombstone/base record should be purged", 1, plan.tombstonesToPurge.size)
    }

    @Test
    fun testLocalDeletionPolicy_KeepLocalAndDetach() {
        val service = ServiceConfig(
            id = "srv_local_detach",
            name = "Nextcloud",
            providerType = StorageProviderType.NEXTCLOUD,
            localDeletionPolicy = LocalDeletionPolicy.KEEP_LOCAL_AND_DETACH
        )

        val local = LocalFileState(
            relativePath = "Notes/sample.xopp",
            file = testFile,
            sizeBytes = 50L,
            lastModifiedEpochMs = 1000L,
            sha256 = "hash1"
        )
        val base = SyncMetadataEntity(
            serviceId = service.id,
            relativePath = "Notes/sample.xopp",
            scope = "notes",
            localSha256 = "hash1",
            remoteHash = "hash1",
            localLastModified = 1000L,
            sizeBytes = 50L,
            lastSyncedAt = 1000L
        )

        // Remote file is missing (deleted on cloud), but user chose KEEP_LOCAL_AND_DETACH
        val plan = reconciler.reconcile(
            serviceConfig = service,
            scope = "notes",
            localFiles = mapOf("Notes/sample.xopp" to local),
            baseMetadata = mapOf("Notes/sample.xopp" to base),
            remoteFiles = emptyMap(),
            resolveRemotePath = { "Aournalpp/$it" }
        )

        assertEquals("Local file should NOT be deleted", 0, plan.localDeletions.size)
        assertEquals("Sync association should be cleared", 1, plan.tombstonesToPurge.size)
    }
}

