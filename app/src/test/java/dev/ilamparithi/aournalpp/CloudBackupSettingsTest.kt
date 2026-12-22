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
        assertEquals(R.string.pref_cat_cloud_backup_sync, category.titleRes)
        assertEquals(R.string.pref_cat_cloud_backup_sync_desc, category.descriptionRes)
        assertNotNull(category.icon)
    }

    @Test
    fun testAllSettingsCategoriesHaveUniqueNonZeroStringResources() {
        val entries = SettingsCategory.entries
        assertTrue(entries.all { it.titleRes != 0 && it.descriptionRes != 0 })
        assertEquals(entries.size, entries.map { it.titleRes }.toSet().size)
        assertEquals(entries.size, entries.map { it.descriptionRes }.toSet().size)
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

    @Test
    fun testPeriodicSyncIntervalsExcludeSubMinimumAndSupportOnceDaily() {
        assertFalse(5 in BackupPreferences.PERIODIC_SYNC_INTERVAL_OPTIONS)
        assertEquals(listOf(0, 15, 30, 60, 1440), BackupPreferences.PERIODIC_SYNC_INTERVAL_OPTIONS)

        // Legacy 5-minute setting migrates safely to 15-minute WorkManager floor
        assertEquals(15, BackupPreferences.normalizePeriodicSyncIntervalMinutes(5))
        assertEquals(0, BackupPreferences.normalizePeriodicSyncIntervalMinutes(0))
        assertEquals(0, BackupPreferences.normalizePeriodicSyncIntervalMinutes(-1))
        assertEquals(15, BackupPreferences.normalizePeriodicSyncIntervalMinutes(1))
        assertEquals(1440, BackupPreferences.normalizePeriodicSyncIntervalMinutes(1440))
        assertEquals(1440, BackupPreferences.normalizePeriodicSyncIntervalMinutes(2880))

        // WorkManager schedule check: Manual (0) & invalid (5) excluded, 15..1440 (including Once Daily) enabled
        assertFalse(BackupPreferences.isScheduledBackgroundInterval(0))
        assertFalse(BackupPreferences.isScheduledBackgroundInterval(5))
        assertTrue(BackupPreferences.isScheduledBackgroundInterval(15))
        assertTrue(BackupPreferences.isScheduledBackgroundInterval(60))
        assertTrue(BackupPreferences.isScheduledBackgroundInterval(1440))
    }
}
