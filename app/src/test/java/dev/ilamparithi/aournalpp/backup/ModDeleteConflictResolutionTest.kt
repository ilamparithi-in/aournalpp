package dev.ilamparithi.aournalpp.backup

import android.content.Context
import android.content.SharedPreferences
import dev.ilamparithi.aournalpp.backup.db.SyncDatabase
import dev.ilamparithi.aournalpp.backup.db.SyncMetadataDao
import dev.ilamparithi.aournalpp.backup.db.SyncMetadataEntity
import dev.ilamparithi.aournalpp.backup.engine.BackupEngine
import dev.ilamparithi.aournalpp.backup.engine.ConflictPersistenceManager
import dev.ilamparithi.aournalpp.backup.model.ConflictResolutionAction
import dev.ilamparithi.aournalpp.backup.model.FileConflictGroup
import dev.ilamparithi.aournalpp.backup.model.FileConflictResolution
import dev.ilamparithi.aournalpp.backup.model.FileVersionItem
import dev.ilamparithi.aournalpp.backup.model.FileVersionSource
import dev.ilamparithi.aournalpp.backup.model.ReconciliationClassification
import dev.ilamparithi.aournalpp.backup.model.ServiceConfig
import dev.ilamparithi.aournalpp.backup.model.StorageProviderType
import dev.ilamparithi.aournalpp.backup.provider.CloudStorageProvider
import dev.ilamparithi.aournalpp.backup.security.CredentialsVault
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ModDeleteConflictResolutionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var env: LinuxEnvironment
    private lateinit var vault: CredentialsVault
    private lateinit var syncDb: SyncDatabase
    private lateinit var syncDao: SyncMetadataDao
    private lateinit var conflictManager: ConflictPersistenceManager
    private lateinit var provider: CloudStorageProvider
    private lateinit var engine: BackupEngine

    private val deviceId = "08945358-73a2-46ae-a9bb-31016ba13d2c"
    private val serviceId = "fd896bbf-495d-4635-872c-b3d9c42ab50c"
    private val serviceConfig = ServiceConfig(
        id = serviceId,
        name = "Nextcloud",
        providerType = StorageProviderType.NEXTCLOUD,
        remoteBasePath = "Aournalpp"
    )

    @Before
    fun setUp() {
        val filesDir = tempFolder.newFolder("files")
        val notesDir = tempFolder.newFolder("Notes")

        val prefs = mockk<SharedPreferences>(relaxed = true)
        every { prefs.getString("stable_device_id", null) } returns deviceId

        context = mockk(relaxed = true)
        every { context.filesDir } returns filesDir
        every { context.getSharedPreferences("aournal_device_identity", Context.MODE_PRIVATE) } returns prefs

        env = mockk(relaxed = true)
        every { env.getNotesDirectory() } returns notesDir

        vault = mockk(relaxed = true)
        every { vault.getService(serviceId) } returns serviceConfig

        syncDao = mockk(relaxed = true)
        syncDb = mockk {
            every { syncMetadataDao() } returns syncDao
        }

        conflictManager = spyk(ConflictPersistenceManager(filesDir))
        provider = mockk(relaxed = true)

        engine = spyk(
            BackupEngine(
                context = context,
                env = env,
                vault = vault,
                syncDb = syncDb,
                sharedHttpClient = OkHttpClient(),
                conflictManager = conflictManager
            )
        )
        every { engine.getStorageProvider(serviceConfig) } returns provider
    }

    @Test
    fun modDeleteConflict_chooseLocal_withNullRemotePath_uploadsToCanonicalRemotePathAndUpdatesMetadata() = runTest {
        val localFile = File(tempFolder.root, "Notes/.config/xournalpp/settings.xml").apply {
            parentFile?.mkdirs()
            writeText("<settings>modified</settings>")
        }
        val relPath = ".config/xournalpp/settings.xml"
        val expectedRemotePath = "Aournalpp/.devices/$deviceId/.config/xournalpp/settings.xml"

        val localVersion = FileVersionItem(
            source = FileVersionSource.LOCAL,
            fileName = "settings.xml",
            relativePath = relPath,
            localFilePath = localFile.absolutePath,
            sizeBytes = localFile.length(),
            lastModifiedEpochMs = localFile.lastModified(),
            contentHash = "localsha",
            isDeleted = false
        )
        val remoteVersion = FileVersionItem(
            source = FileVersionSource.REMOTE(serviceId, "Nextcloud", StorageProviderType.NEXTCLOUD),
            fileName = "settings.xml",
            relativePath = relPath,
            localFilePath = localFile.absolutePath,
            sizeBytes = 15003L,
            lastModifiedEpochMs = 1794987775000L,
            contentHash = "oldhash",
            remotePath = null, // Simulates legacy persisted conflict with null remotePath
            isDeleted = true
        )
        val group = FileConflictGroup(
            id = "conflict-1",
            relativePath = relPath,
            localVersion = localVersion,
            remoteVersions = listOf(remoteVersion),
            localFilePath = localFile.absolutePath,
            scope = "notes",
            classification = ReconciliationClassification.MOD_DELETE_CONFLICT
        )
        conflictManager.addConflicts(listOf(group))

        coEvery { provider.uploadFile(localFile, expectedRemotePath, any()) } returns Result.success(Unit)

        val report = engine.executeConflictResolutions(
            listOf(
                FileConflictResolution(
                    conflictGroupId = group.id,
                    relativePath = relPath,
                    action = ConflictResolutionAction.ChoosePrimary(localVersion),
                    targetLocalPath = localFile.absolutePath
                )
            )
        )

        assertTrue(report.errors.isEmpty())
        assertEquals(1, report.filesUpdated)
        coVerify(exactly = 1) { provider.uploadFile(localFile, expectedRemotePath, any()) }
        coVerify(exactly = 1) {
            syncDao.insertOrUpdate(match<SyncMetadataEntity> {
                it.serviceId == serviceId && it.relativePath == relPath && it.syncStatus == "IN_SYNC"
            })
        }
        assertTrue(conflictManager.getConflicts().isEmpty())
    }

    @Test
    fun modDeleteConflict_chooseRemoteDeleted_deletesLocalFileAndPurgesMetadata() = runTest {
        val localFile = File(tempFolder.root, "Notes/.config/xournalpp/settings.xml").apply {
            parentFile?.mkdirs()
            writeText("<settings>modified</settings>")
        }
        val relPath = ".config/xournalpp/settings.xml"

        val localVersion = FileVersionItem(
            source = FileVersionSource.LOCAL,
            fileName = "settings.xml",
            relativePath = relPath,
            localFilePath = localFile.absolutePath,
            sizeBytes = localFile.length(),
            lastModifiedEpochMs = localFile.lastModified(),
            isDeleted = false
        )
        val remoteVersion = FileVersionItem(
            source = FileVersionSource.REMOTE(serviceId, "Nextcloud", StorageProviderType.NEXTCLOUD),
            fileName = "settings.xml",
            relativePath = relPath,
            localFilePath = localFile.absolutePath,
            sizeBytes = 15003L,
            lastModifiedEpochMs = 1794987775000L,
            remotePath = null,
            isDeleted = true
        )
        val group = FileConflictGroup(
            id = "conflict-2",
            relativePath = relPath,
            localVersion = localVersion,
            remoteVersions = listOf(remoteVersion),
            localFilePath = localFile.absolutePath,
            scope = "notes",
            classification = ReconciliationClassification.MOD_DELETE_CONFLICT
        )
        conflictManager.addConflicts(listOf(group))

        val report = engine.executeConflictResolutions(
            listOf(
                FileConflictResolution(
                    conflictGroupId = group.id,
                    relativePath = relPath,
                    action = ConflictResolutionAction.ChoosePrimary(remoteVersion),
                    targetLocalPath = localFile.absolutePath
                )
            )
        )

        assertTrue(report.errors.isEmpty())
        assertEquals(1, report.filesUpdated)
        assertFalse(localFile.exists())
        coVerify(exactly = 1) { syncDao.delete(serviceId, "notes", relPath) }
        verify(exactly = 1) { conflictManager.removeConflict(group.id) }
        assertTrue(conflictManager.getConflicts().isEmpty())
    }

    @Test
    fun deleteModConflict_chooseLocalDeleted_deletesRemoteFileAndPurgesMetadata() = runTest {
        val localFile = File(tempFolder.root, "Notes/deleted.xopp")
        val relPath = "Notes/deleted.xopp"
        val remotePath = "Aournalpp/Notes/deleted.xopp"

        val localVersion = FileVersionItem(
            source = FileVersionSource.LOCAL,
            fileName = "deleted.xopp",
            relativePath = relPath,
            localFilePath = localFile.absolutePath,
            sizeBytes = 100L,
            lastModifiedEpochMs = 1000L,
            isDeleted = true
        )
        val remoteVersion = FileVersionItem(
            source = FileVersionSource.REMOTE(serviceId, "Nextcloud", StorageProviderType.NEXTCLOUD),
            fileName = "deleted.xopp",
            relativePath = relPath,
            localFilePath = localFile.absolutePath,
            sizeBytes = 200L,
            lastModifiedEpochMs = 2000L,
            remotePath = remotePath,
            isDeleted = false
        )
        val group = FileConflictGroup(
            id = "conflict-3",
            relativePath = relPath,
            localVersion = localVersion,
            remoteVersions = listOf(remoteVersion),
            localFilePath = localFile.absolutePath,
            scope = "notes",
            classification = ReconciliationClassification.DELETE_MOD_CONFLICT
        )
        conflictManager.addConflicts(listOf(group))

        coEvery { provider.deleteFile(remotePath) } returns Result.success(Unit)

        val report = engine.executeConflictResolutions(
            listOf(
                FileConflictResolution(
                    conflictGroupId = group.id,
                    relativePath = relPath,
                    action = ConflictResolutionAction.ChoosePrimary(localVersion),
                    targetLocalPath = localFile.absolutePath
                )
            )
        )

        assertTrue(report.errors.isEmpty())
        assertEquals(1, report.filesUpdated)
        coVerify(exactly = 1) { provider.deleteFile(remotePath) }
        coVerify(exactly = 1) { syncDao.delete(serviceId, "notes", relPath) }
        assertTrue(conflictManager.getConflicts().isEmpty())
    }
}
