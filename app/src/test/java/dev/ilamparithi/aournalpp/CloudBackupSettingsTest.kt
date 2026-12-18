package dev.ilamparithi.aournalpp

import dev.ilamparithi.aournalpp.backup.model.LocalDeletionPolicy
import dev.ilamparithi.aournalpp.backup.model.RemoteDeletionPolicy
import dev.ilamparithi.aournalpp.backup.worker.BackupPreferences
import dev.ilamparithi.aournalpp.ui.settings.SettingsCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudBackupSettingsTest {

    @Test
    fun testSettingsCategoryCloudBackupSync() {
        val category = SettingsCategory.CLOUD_BACKUP_SYNC
        assertEquals("Cloud Backup & Sync", category.title)
        assertTrue(category.description.contains("Safeguards"))
        assertTrue(category.description.contains("automation"))
        assertNotNull(category.icon)
    }

    @Test
    fun testCategoryOrder() {
        // Files & Storage should precede Cloud Backup & Sync, which should precede Appearance & Canvas
        assertTrue(SettingsCategory.FILES_STORAGE.ordinal < SettingsCategory.CLOUD_BACKUP_SYNC.ordinal)
        assertTrue(SettingsCategory.CLOUD_BACKUP_SYNC.ordinal < SettingsCategory.APPEARANCE_CANVAS.ordinal)
    }

    @Test
    fun testDefaultDeletionPolicies() {
        val defaultRemote = RemoteDeletionPolicy.MOVE_TO_REMOTE_TRASH
        val defaultLocal = LocalDeletionPolicy.MOVE_TO_LOCAL_TRASH

        assertEquals("move_to_remote_trash", defaultRemote.id)
        assertEquals("move_to_local_trash", defaultLocal.id)
        assertTrue(defaultRemote.displayName.isNotEmpty())
        assertTrue(defaultLocal.displayName.isNotEmpty())
    }

    @Test
    fun testCircuitBreakerValidationRanges() {
        assertEquals(1..25, BackupPreferences.CIRCUIT_BREAKER_MAX_FILES_RANGE)
        assertEquals(5..50, BackupPreferences.CIRCUIT_BREAKER_MAX_PERCENTAGE_RANGE)

        assertTrue(BackupPreferences.isValidMaxDeletionCount(1))
        assertTrue(BackupPreferences.isValidMaxDeletionCount(25))
        assertTrue(BackupPreferences.isValidMaxDeletionCount(10))
        assertFalse(BackupPreferences.isValidMaxDeletionCount(0))
        assertFalse(BackupPreferences.isValidMaxDeletionCount(26))

        assertTrue(BackupPreferences.isValidMaxDeletionPercentage(5))
        assertTrue(BackupPreferences.isValidMaxDeletionPercentage(50))
        assertTrue(BackupPreferences.isValidMaxDeletionPercentage(20))
        assertFalse(BackupPreferences.isValidMaxDeletionPercentage(4))
        assertFalse(BackupPreferences.isValidMaxDeletionPercentage(51))
    }
}
