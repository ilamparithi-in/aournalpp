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

class MultiServiceSymmetryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var reconciler: ThreeWayReconciler
    private lateinit var nextcloudService: ServiceConfig
    private lateinit var gdriveService: ServiceConfig
    private lateinit var testFile: File

    @Before
    fun setUp() {
        reconciler = ThreeWayReconciler()
        nextcloudService = ServiceConfig(
            id = "srv_nextcloud",
            name = "Personal Nextcloud",
            providerType = StorageProviderType.NEXTCLOUD
        )
        gdriveService = ServiceConfig(
            id = "srv_gdrive",
            name = "Work Google Drive",
            providerType = StorageProviderType.GOOGLE_DRIVE
        )
        testFile = tempFolder.newFile("shared.xopp").apply { writeText("Collaborative Document") }
    }

    @Test
    fun testCrossServicePropagation_ThroughLocalRepository() {
        // Scenario: A new note appeared on Nextcloud.
        // Step 1: Sync with Nextcloud pulls it locally.
        val nextcloudRemote = RemoteFileMetadata(
            remotePath = "Aournalpp/Notes/shared.xopp",
            isDirectory = false,
            sizeBytes = 200L,
            lastModifiedEpochMs = 5000L,
            contentHash = "hashNC"
        )

        // Local does not have it yet, base for Nextcloud is empty
        val ncClassification = reconciler.classify(
            local = null,
            base = null,
            remote = nextcloudRemote
        )
        assertEquals(ReconciliationClassification.NEW_REMOTE_FILE, ncClassification)

        // Now local has pulled the file
        val localState = LocalFileState(
            relativePath = "Notes/shared.xopp",
            file = testFile,
            sizeBytes = 200L,
            lastModifiedEpochMs = 5000L,
            sha256 = "hashNC"
        )

        // Step 2: Next, sync with Google Drive evaluates local vs GDrive base vs GDrive remote
        // GDrive has no base record yet, and no remote file yet
        val gdClassification = reconciler.classify(
            local = localState,
            base = null,
            remote = null
        )

        // Local storage naturally federates the change to Google Drive as a clean upload!
        assertEquals(ReconciliationClassification.NEW_LOCAL_FILE, gdClassification)
    }

    @Test
    fun testMultiRemoteDivergence_DetectsConflictWithoutPrimaryCloudBias() {
        // Tablet was offline. Note was updated on Nextcloud (hashNC) and also on GDrive (hashGD)
        val baseForNC = SyncMetadataEntity(
            serviceId = nextcloudService.id,
            relativePath = "Notes/shared.xopp",
            scope = "notes",
            localSha256 = "hashOriginal",
            remoteHash = "hashOriginal",
            localLastModified = 1000L,
            sizeBytes = 100L,
            lastSyncedAt = 1000L
        )

        val baseForGD = SyncMetadataEntity(
            serviceId = gdriveService.id,
            relativePath = "Notes/shared.xopp",
            scope = "notes",
            localSha256 = "hashOriginal",
            remoteHash = "hashOriginal",
            localLastModified = 1000L,
            sizeBytes = 100L,
            lastSyncedAt = 1000L
        )

        // Local was also modified
        val localState = LocalFileState(
            relativePath = "Notes/shared.xopp",
            file = testFile,
            sizeBytes = 150L,
            lastModifiedEpochMs = 4000L,
            sha256 = "hashLocal"
        )

        val ncRemote = RemoteFileMetadata("Aournalpp/Notes/shared.xopp", false, 160L, 5000L, "hashNC")
        val gdRemote = RemoteFileMetadata("Aournalpp/Notes/shared.xopp", false, 170L, 6000L, "hashGD")

        // Reconcile with Nextcloud:
        val planNC = reconciler.reconcile(
            serviceConfig = nextcloudService,
            scope = "notes",
            localFiles = mapOf("Notes/shared.xopp" to localState),
            baseMetadata = mapOf("Notes/shared.xopp" to baseForNC),
            remoteFiles = mapOf("Notes/shared.xopp" to ncRemote),
            resolveRemotePath = { "Aournalpp/$it" }
        )
        // Nextcloud does NOT overwrite blindly: flags TRUE_CONFLICT
        assertEquals(1, planNC.conflicts.size)
        assertEquals(0, planNC.cleanDownloads.size)

        // Reconcile with Google Drive:
        val planGD = reconciler.reconcile(
            serviceConfig = gdriveService,
            scope = "notes",
            localFiles = mapOf("Notes/shared.xopp" to localState),
            baseMetadata = mapOf("Notes/shared.xopp" to baseForGD),
            remoteFiles = mapOf("Notes/shared.xopp" to gdRemote),
            resolveRemotePath = { "Aournalpp/$it" }
        )
        // Google Drive also flags TRUE_CONFLICT symmetrically
        assertEquals(1, planGD.conflicts.size)
        assertEquals(0, planGD.cleanDownloads.size)
    }
}

