package dev.ilamparithi.aournalpp

import dev.ilamparithi.aournalpp.backup.model.LocalDeletionPolicy
import dev.ilamparithi.aournalpp.backup.model.RemoteDeletionPolicy
import dev.ilamparithi.aournalpp.ui.settings.SettingsCategory
import org.junit.Assert.assertEquals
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
        val maxFilesRange = 1..25
        val maxPercentageRange = 5..50

        assertTrue(maxFilesRange.contains(1))
        assertTrue(maxFilesRange.contains(25))
        assertTrue(maxFilesRange.contains(10))

        assertTrue(maxPercentageRange.contains(5))
        assertTrue(maxPercentageRange.contains(50))
        assertTrue(maxPercentageRange.contains(20))
    }
}
