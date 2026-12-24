package dev.ilamparithi.aournalpp.backup

import dev.ilamparithi.aournalpp.backup.engine.BackupEngine
import dev.ilamparithi.aournalpp.backup.engine.ConfigDiffSyncEngine
import dev.ilamparithi.aournalpp.backup.queue.FileTransferQueueManager
import dev.ilamparithi.aournalpp.ui.BootstrapState
import dev.ilamparithi.aournalpp.ui.onboarding.OnboardingPillMode
import dev.ilamparithi.aournalpp.ui.onboarding.selectOnboardingPillMode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingCloudRestoreFixesTest {

    @After
    fun tearDown() {
        FileTransferQueueManager.resetForTesting()
    }

    @Test
    fun `shouldIncludeInRestoreScope includes aoppfolder metadata with notes restore`() {
        assertTrue(BackupEngine.shouldIncludeInRestoreScope("Notes/Math/.aoppfolder", restoreNotes = true, restoreConfigs = false))
        assertTrue(BackupEngine.shouldIncludeInRestoreScope(".aoppfolder", restoreNotes = true, restoreConfigs = false))
        assertTrue(BackupEngine.shouldIncludeInRestoreScope("Notes/Math/lecture.xopp", restoreNotes = true, restoreConfigs = false))
        assertFalse(BackupEngine.shouldIncludeInRestoreScope(".config/app_settings.json", restoreNotes = true, restoreConfigs = false))
        assertTrue(BackupEngine.shouldIncludeInRestoreScope(".config/app_settings.json", restoreNotes = false, restoreConfigs = true))
        assertFalse(BackupEngine.shouldIncludeInRestoreScope("Notes/Math/lecture.xopp", restoreNotes = false, restoreConfigs = true))
    }

    @Test
    fun `isRemoteNotFoundError distinguishes missing folders from real failures`() {
        assertTrue(BackupEngine.isRemoteNotFoundError(IllegalStateException("PROPFIND failed with HTTP 404: Not Found")))
        assertTrue(BackupEngine.isRemoteNotFoundError(IllegalStateException("No such file or directory")))
        assertTrue(BackupEngine.isRemoteNotFoundError(IllegalStateException("Folder does not exist")))
        assertTrue(BackupEngine.isRemoteNotFoundError(IllegalStateException("FTP 550 Failed to open")))

        assertFalse(BackupEngine.isRemoteNotFoundError(IllegalStateException("PROPFIND failed with HTTP 401: Unauthorized")))
        assertFalse(BackupEngine.isRemoteNotFoundError(IllegalStateException("PROPFIND failed with HTTP 500: Internal Server Error")))
        assertFalse(BackupEngine.isRemoteNotFoundError(IllegalStateException("SocketTimeoutException: timed out")))
        assertFalse(BackupEngine.isRemoteNotFoundError(null))
    }

    @Test
    fun `ConfigDiffSyncEngine allows new preference JSON files and canonical gtk3 and openbox paths`() {
        assertTrue(ConfigDiffSyncEngine.isAllowedConfigRelativePath(".config/backup_prefs.json"))
        assertTrue(ConfigDiffSyncEngine.isAllowedConfigRelativePath(".config/document_hub_prefs.json"))
        assertTrue(ConfigDiffSyncEngine.isAllowedConfigRelativePath(".config/exclusion_filter.json"))
        assertTrue(ConfigDiffSyncEngine.isAllowedConfigRelativePath(".config/gtk-3.0/settings.ini"))
        assertTrue(ConfigDiffSyncEngine.isAllowedConfigRelativePath(".config/openbox/rc.xml"))

        assertTrue(ConfigDiffSyncEngine.isConfigFile("backup_prefs.json"))
        assertTrue(ConfigDiffSyncEngine.isConfigFile("document_hub_prefs.json"))
        assertTrue(ConfigDiffSyncEngine.isConfigFile("exclusion_filter.json"))
    }

    @Test
    fun `FileTransferQueueManager clears syncStatusMessage when sync stops`() {
        FileTransferQueueManager.setSyncActive(true)
        FileTransferQueueManager.setSyncStatusMessage("Discovering files on Nextcloud…")
        assertEquals("Discovering files on Nextcloud…", FileTransferQueueManager.syncStatusMessage.value)

        FileTransferQueueManager.setSyncStatusMessage("   ")
        assertNull(FileTransferQueueManager.syncStatusMessage.value)

        FileTransferQueueManager.setSyncStatusMessage("Restoring 10 file(s)…")
        FileTransferQueueManager.setSyncActive(false)
        assertNull(FileTransferQueueManager.syncStatusMessage.value)
    }

    @Test
    fun `selectOnboardingPillMode keeps linux extraction visible until Ready then switches to cloud sync`() {
        // Still installing Linux runtime -> keep Linux extraction pill even if cloud sync is active
        assertEquals(
            OnboardingPillMode.LINUX_EXTRACTION,
            selectOnboardingPillMode(
                bootstrapState = BootstrapState.Installing(message = "Extracting…"),
                isCloudSyncRunning = true,
                hasCloudSyncItems = true,
                isCloudSyncDismissed = false,
                isBootstrapReadyDismissed = false
            )
        )
        assertEquals(
            OnboardingPillMode.LINUX_EXTRACTION,
            selectOnboardingPillMode(
                bootstrapState = BootstrapState.Checking,
                isCloudSyncRunning = true,
                hasCloudSyncItems = false,
                isCloudSyncDismissed = false,
                isBootstrapReadyDismissed = false
            )
        )

        // Linux runtime Ready -> immediately switch to cloud sync when running or undismissed
        assertEquals(
            OnboardingPillMode.CLOUD_SYNC,
            selectOnboardingPillMode(
                bootstrapState = BootstrapState.Ready,
                isCloudSyncRunning = true,
                hasCloudSyncItems = false,
                isCloudSyncDismissed = false,
                isBootstrapReadyDismissed = false
            )
        )
        assertEquals(
            OnboardingPillMode.CLOUD_SYNC,
            selectOnboardingPillMode(
                bootstrapState = BootstrapState.Ready,
                isCloudSyncRunning = false,
                hasCloudSyncItems = true,
                isCloudSyncDismissed = false,
                isBootstrapReadyDismissed = true
            )
        )

        // Both complete and dismissed -> hidden
        assertEquals(
            OnboardingPillMode.HIDDEN,
            selectOnboardingPillMode(
                bootstrapState = BootstrapState.Ready,
                isCloudSyncRunning = false,
                hasCloudSyncItems = true,
                isCloudSyncDismissed = true,
                isBootstrapReadyDismissed = true
            )
        )
    }
}
