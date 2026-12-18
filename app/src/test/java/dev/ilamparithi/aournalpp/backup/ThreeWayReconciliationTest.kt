package dev.ilamparithi.aournalpp.backup

import dev.ilamparithi.aournalpp.backup.db.SyncMetadataEntity
import dev.ilamparithi.aournalpp.backup.engine.ConfigDiffSyncEngine
import dev.ilamparithi.aournalpp.backup.engine.LocalFileState
import dev.ilamparithi.aournalpp.backup.engine.ThreeWayReconciler
import dev.ilamparithi.aournalpp.backup.model.ReconciliationClassification
import dev.ilamparithi.aournalpp.backup.model.RemoteFileMetadata
import dev.ilamparithi.aournalpp.backup.model.ServiceConfig
import dev.ilamparithi.aournalpp.backup.model.StorageProviderType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ThreeWayReconciliationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var reconciler: ThreeWayReconciler
    private lateinit var serviceConfig: ServiceConfig
    private lateinit var testFile: File

    @Before
    fun setUp() {
        reconciler = ThreeWayReconciler(timestampDriftToleranceMs = 2000L)
        serviceConfig = ServiceConfig(
            id = "test_srv_1",
            name = "Nextcloud",
            providerType = StorageProviderType.NEXTCLOUD
        )
        testFile = tempFolder.newFile("test.xopp").apply {
            writeText("Test Note Content")
        }
    }

    private fun createLocal(hash: String = "hashA", mtime: Long = 10000L, size: Long = 100L) = LocalFileState(
        relativePath = "Notes/test.xopp",
        file = testFile,
        sizeBytes = size,
        lastModifiedEpochMs = mtime,
        sha256 = hash
    )

    private fun createBase(hash: String = "hashA", mtime: Long = 10000L, size: Long = 100L) = SyncMetadataEntity(
        serviceId = serviceConfig.id,
        relativePath = "Notes/test.xopp",
        scope = "notes",
        localSha256 = hash,
        remoteHash = hash,
        localLastModified = mtime,
        remoteLastModified = mtime,
        sizeBytes = size,
        lastSyncedAt = 9000L
    )

    private fun createRemote(hash: String = "hashA", mtime: Long = 10000L, size: Long = 100L) = RemoteFileMetadata(
        remotePath = "Aournalpp/Notes/test.xopp",
        isDirectory = false,
        sizeBytes = size,
        lastModifiedEpochMs = mtime,
        contentHash = hash
    )

    @Test
    fun testState01_InSync() {
        val local = createLocal("hashA", 10000L)
        val base = createBase("hashA", 10000L)
        val remote = createRemote("hashA", 10000L)

        val classification = reconciler.classify(local, base, remote)
        assertEquals(ReconciliationClassification.IN_SYNC, classification)
    }

    @Test
    fun testState02_CleanLocalModification_Upload() {
        val local = createLocal("hashB", 12000L)
        val base = createBase("hashA", 10000L)
        val remote = createRemote("hashA", 10000L)

        val classification = reconciler.classify(local, base, remote)
        assertEquals(ReconciliationClassification.CLEAN_LOCAL_MOD, classification)

        val plan = reconciler.reconcile(
            serviceConfig = serviceConfig,
            scope = "notes",
            localFiles = mapOf("Notes/test.xopp" to local),
            baseMetadata = mapOf("Notes/test.xopp" to base),
            remoteFiles = mapOf("Notes/test.xopp" to remote),
            resolveRemotePath = { "Aournalpp/$it" }
        )
        assertEquals(1, plan.cleanUploads.size)
        assertEquals(0, plan.cleanDownloads.size)
        assertEquals(0, plan.conflicts.size)
    }

    @Test
    fun testState03_CleanRemoteModification_Download() {
        // Local is untouched (matches base), remote updated on desktop
        val local = createLocal("hashA", 10000L)
        val base = createBase("hashA", 10000L)
        val remote = createRemote("hashC", 14000L)

        val classification = reconciler.classify(local, base, remote)
        assertEquals(ReconciliationClassification.CLEAN_REMOTE_MOD, classification)

        val plan = reconciler.reconcile(
            serviceConfig = serviceConfig,
            scope = "notes",
            localFiles = mapOf("Notes/test.xopp" to local),
            baseMetadata = mapOf("Notes/test.xopp" to base),
            remoteFiles = mapOf("Notes/test.xopp" to remote),
            resolveRemotePath = { "Aournalpp/$it" }
        )
        assertEquals(1, plan.cleanDownloads.size)
        assertEquals(0, plan.cleanUploads.size)
        assertEquals(0, plan.conflicts.size)
    }

    @Test
    fun testState04_LocalDeletion() {
        val local: LocalFileState? = null
        val base = createBase("hashA", 10000L)
        val remote = createRemote("hashA", 10000L)

        val classification = reconciler.classify(local, base, remote)
        assertEquals(ReconciliationClassification.LOCAL_DELETION, classification)
    }

    @Test
    fun testState05_RemoteDeletion() {
        val local = createLocal("hashA", 10000L)
        val base = createBase("hashA", 10000L)
        val remote: RemoteFileMetadata? = null

        val classification = reconciler.classify(local, base, remote)
        assertEquals(ReconciliationClassification.REMOTE_DELETION, classification)
    }

    @Test
    fun testState06_NewLocalFile() {
        val local = createLocal("hashNew", 15000L)
        val base: SyncMetadataEntity? = null
        val remote: RemoteFileMetadata? = null

        val classification = reconciler.classify(local, base, remote)
        assertEquals(ReconciliationClassification.NEW_LOCAL_FILE, classification)
    }

    @Test
    fun testState07_NewRemoteFile() {
        val local: LocalFileState? = null
        val base: SyncMetadataEntity? = null
        val remote = createRemote("hashNew", 15000L)

        val classification = reconciler.classify(local, base, remote)
        assertEquals(ReconciliationClassification.NEW_REMOTE_FILE, classification)
    }

    @Test
    fun testState08_TrueConcurrentConflict() {
        val local = createLocal("hashLocalMod", 15000L)
        val base = createBase("hashA", 10000L)
        val remote = createRemote("hashRemoteMod", 16000L)

        val classification = reconciler.classify(local, base, remote)
        assertEquals(ReconciliationClassification.TRUE_CONFLICT, classification)
    }

    @Test
    fun testState08_ConvergentEditIdenticalHash_NoConflict() {
        // Both local and remote changed, but user made the exact same edit (same content hash)
        val local = createLocal("hashConvergent", 15000L)
        val base = createBase("hashA", 10000L)
        val remote = createRemote("hashConvergent", 16000L)

        val classification = reconciler.classify(local, base, remote)
        assertEquals(ReconciliationClassification.TRUE_CONFLICT, classification)

        val plan = reconciler.reconcile(
            serviceConfig = serviceConfig,
            scope = "notes",
            localFiles = mapOf("Notes/test.xopp" to local),
            baseMetadata = mapOf("Notes/test.xopp" to base),
            remoteFiles = mapOf("Notes/test.xopp" to remote),
            resolveRemotePath = { "Aournalpp/$it" }
        )
        // Since hashes are identical, reconciler converges without transfer and flags 0 conflicts!
        assertEquals(0, plan.conflicts.size)
        assertEquals(1, plan.alignedWithoutTransfer.size)
    }

    @Test
    fun testState09_DeleteModConflict() {
        val local: LocalFileState? = null
        val base = createBase("hashA", 10000L)
        val remote = createRemote("hashRemoteEdit", 16000L)

        val classification = reconciler.classify(local, base, remote)
        assertEquals(ReconciliationClassification.DELETE_MOD_CONFLICT, classification)
    }

    @Test
    fun testState10_ModDeleteConflict() {
        val local = createLocal("hashLocalEdit", 15000L)
        val base = createBase("hashA", 10000L)
        val remote: RemoteFileMetadata? = null

        val classification = reconciler.classify(local, base, remote)
        assertEquals(ReconciliationClassification.MOD_DELETE_CONFLICT, classification)

        val plan = reconciler.reconcile(
            serviceConfig = serviceConfig,
            scope = "notes",
            localFiles = mapOf("Notes/test.xopp" to local),
            baseMetadata = mapOf("Notes/test.xopp" to base),
            remoteFiles = emptyMap(),
            resolveRemotePath = { "Aournalpp/$it" }
        )
        assertEquals(1, plan.conflicts.size)
        val conflict = plan.conflicts.first()
        assertEquals("Aournalpp/Notes/test.xopp", conflict.remoteFilePath)
        assertEquals("Aournalpp/Notes/test.xopp", conflict.remoteVersions.first().remotePath)
        assertTrue(conflict.remoteVersions.first().isDeleted)
    }

    @Test
    fun testState11_DualDeletion() {
        val local: LocalFileState? = null
        val base = createBase("hashA", 10000L)
        val remote: RemoteFileMetadata? = null

        val classification = reconciler.classify(local, base, remote)
        assertEquals(ReconciliationClassification.DUAL_DELETION, classification)
    }

    @Test
    fun testState12_InitialCollisionDifferingContent() {
        val local = createLocal("hashLocalInit", 15000L)
        val base: SyncMetadataEntity? = null
        val remote = createRemote("hashRemoteInit", 16000L)

        val classification = reconciler.classify(local, base, remote)
        assertEquals(ReconciliationClassification.INITIAL_COLLISION, classification)
    }

    @Test
    fun testTimestampDriftTolerance() {
        // FAT32 / HTTP 2-second timestamp drift without content change
        val local = createLocal("hashA", 10000L)
        val base = createBase("hashA", 10000L)
        // Remote has no hash, but mtime differs by only 1500ms (<= 2000ms drift)
        val remoteNoHash = RemoteFileMetadata(
            remotePath = "Aournalpp/Notes/test.xopp",
            isDirectory = false,
            sizeBytes = 100L,
            lastModifiedEpochMs = 11500L,
            contentHash = null
        )

        val classification = reconciler.classify(local, base, remoteNoHash)
        // Within drift tolerance window -> Unchanged
        assertEquals(ReconciliationClassification.IN_SYNC, classification)
    }

    @Test
    fun testAoppfolder_classifiedAsConfigFile_andUsesSemanticJsonComparison() {
        assertTrue(ConfigDiffSyncEngine.isConfigFile("Notes/Math/.aoppfolder"))
        assertTrue(ConfigDiffSyncEngine.isConfigFile(".aoppfolder"))

        val f1 = File(tempFolder.newFolder("dir1"), ".aoppfolder").apply {
            writeText("""{"color":"#FF0000","pinned":true}""")
        }
        val f2 = File(tempFolder.newFolder("dir2"), ".aoppfolder").apply {
            writeText("""{ "pinned": true, "color": "#FF0000" }""")
        }
        assertTrue(!ConfigDiffSyncEngine.hasContentChanges(f1, f2))
    }

    @Test
    fun testConfigFile_modDeleteConflict_reclassifiedAsCleanLocalMod() {
        val relPath = ".config/xournalpp/settings.xml"
        val local = createLocal("hashLocalEdit", 15000L).copy(relativePath = relPath)
        val base = createBase("hashA", 10000L).copy(relativePath = relPath)

        val plan = reconciler.reconcile(
            serviceConfig = serviceConfig,
            scope = "notes",
            localFiles = mapOf(relPath to local),
            baseMetadata = mapOf(relPath to base),
            remoteFiles = emptyMap(),
            resolveRemotePath = { "Aournalpp/.devices/dev1/$it" }
        )

        assertEquals(1, plan.cleanUploads.size)
        assertEquals(ReconciliationClassification.CLEAN_LOCAL_MOD, plan.cleanUploads.first().classification)
        assertEquals(0, plan.conflicts.size)
        assertEquals(0, plan.localDeletions.size)
    }

    @Test
    fun testConfigFile_remoteDeletion_reclassifiedAsCleanLocalMod() {
        val relPath = ".config/xournalpp/settings.xml"
        val local = createLocal("hashA", 10000L).copy(relativePath = relPath)
        val base = createBase("hashA", 10000L).copy(relativePath = relPath)

        val plan = reconciler.reconcile(
            serviceConfig = serviceConfig,
            scope = "notes",
            localFiles = mapOf(relPath to local),
            baseMetadata = mapOf(relPath to base),
            remoteFiles = emptyMap(),
            resolveRemotePath = { "Aournalpp/.devices/dev1/$it" }
        )

        assertEquals(1, plan.cleanUploads.size)
        assertEquals(ReconciliationClassification.CLEAN_LOCAL_MOD, plan.cleanUploads.first().classification)
        assertEquals(0, plan.localDeletions.size)
        assertEquals(0, plan.conflicts.size)
    }

    @Test
    fun testAoppfolder_modDeleteAndRemoteDeletion_reclassifiedAsCleanLocalMod() {
        val relPath = "Notes/Math/.aoppfolder"
        val localMod = createLocal("hashLocalEdit", 15000L).copy(relativePath = relPath)
        val localUnchanged = createLocal("hashA", 10000L).copy(relativePath = relPath)
        val base = createBase("hashA", 10000L).copy(relativePath = relPath)

        val planModDelete = reconciler.reconcile(
            serviceConfig = serviceConfig,
            scope = "notes",
            localFiles = mapOf(relPath to localMod),
            baseMetadata = mapOf(relPath to base),
            remoteFiles = emptyMap(),
            resolveRemotePath = { "Aournalpp/$it" }
        )
        assertEquals(1, planModDelete.cleanUploads.size)
        assertEquals(0, planModDelete.conflicts.size)

        val planRemoteDel = reconciler.reconcile(
            serviceConfig = serviceConfig,
            scope = "notes",
            localFiles = mapOf(relPath to localUnchanged),
            baseMetadata = mapOf(relPath to base),
            remoteFiles = emptyMap(),
            resolveRemotePath = { "Aournalpp/$it" }
        )
        assertEquals(1, planRemoteDel.cleanUploads.size)
        assertEquals(0, planRemoteDel.localDeletions.size)
    }

    @Test
    fun testConfigFile_trueConflict_stillTriggersConflict() {
        val relPath = ".config/xournalpp/settings.xml"
        val local = createLocal("hashLocalEdit", 15000L).copy(relativePath = relPath)
        val base = createBase("hashA", 10000L).copy(relativePath = relPath)
        val remote = createRemote("hashRemoteEdit", 20000L, size = 120L).copy(remotePath = "Aournalpp/.devices/dev1/$relPath")

        val plan = reconciler.reconcile(
            serviceConfig = serviceConfig,
            scope = "notes",
            localFiles = mapOf(relPath to local),
            baseMetadata = mapOf(relPath to base),
            remoteFiles = mapOf(relPath to remote),
            resolveRemotePath = { "Aournalpp/.devices/dev1/$it" }
        )

        assertEquals(1, plan.conflicts.size)
        assertEquals(ReconciliationClassification.TRUE_CONFLICT, plan.conflicts.first().classification)
        assertEquals(0, plan.cleanUploads.size)
    }
}

