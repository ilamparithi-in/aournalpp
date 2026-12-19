package dev.ilamparithi.aournalpp.backup

import dev.ilamparithi.aournalpp.backup.db.SyncMetadataEntity
import dev.ilamparithi.aournalpp.backup.engine.BackupEngine
import dev.ilamparithi.aournalpp.backup.model.BackupScope
import dev.ilamparithi.aournalpp.backup.model.RemoteFileMetadata
import dev.ilamparithi.aournalpp.backup.provider.CloudPathUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class CloudSyncCorrectnessTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `normalizeEtag strips weak prefix and surrounding quotes`() {
        assertEquals("abc123", CloudPathUtils.normalizeEtag("\"abc123\""))
        assertEquals("abc123", CloudPathUtils.normalizeEtag("W/\"abc123\""))
        assertEquals("abc123", CloudPathUtils.normalizeEtag("  w/\"abc123\"  "))
        assertNull(CloudPathUtils.normalizeEtag("\"\""))
        assertNull(CloudPathUtils.normalizeEtag("   "))
        assertNull(CloudPathUtils.normalizeEtag(null))
    }

    @Test
    fun `replaceDownloadedFileSafely replaces destination and preserves timestamp`() {
        val dest = File(tempFolder.root, "note.xopp").apply { writeText("old-content") }
        val temp = File(tempFolder.root, "note.xopp.download.tmp").apply { writeText("new-content") }
        val targetMtime = 1_700_000_000_000L

        CloudPathUtils.replaceDownloadedFileSafely(temp, dest, targetMtime)

        assertEquals("new-content", dest.readText())
        assertFalse(temp.exists())
        assertEquals(targetMtime / 1000L, dest.lastModified() / 1000L)
    }

    @Test
    fun `replaceDownloadedFileSafely preserves existing destination when temp is missing`() {
        val dest = File(tempFolder.root, "note.xopp").apply { writeText("important-note") }
        val missingTemp = File(tempFolder.root, "missing.tmp")

        var failed = false
        try {
            CloudPathUtils.replaceDownloadedFileSafely(missingTemp, dest, 0L)
        } catch (_: IOException) {
            failed = true
        }

        assertTrue(failed)
        assertEquals("important-note", dest.readText())
    }

    @Test
    fun `BackupScope resolveForPath routes config and nested aoppfolder files to config scope`() {
        assertEquals(BackupScope.CONFIG.id, BackupScope.resolveForPath(".config/xournalpp/settings.xml"))
        assertEquals(BackupScope.CONFIG.id, BackupScope.resolveForPath(".aoppfolder"))
        assertEquals(BackupScope.CONFIG.id, BackupScope.resolveForPath("Math/Algebra/.aoppfolder"))
        assertEquals(BackupScope.NOTES.id, BackupScope.resolveForPath("Math/Algebra/lecture1.xopp"))
        assertEquals("custom_map1", BackupScope.resolveForPath(".aoppfolder", "custom_map1"))
    }

    @Test
    fun `hasRemoteFileChanged compares hashes when present and falls back to size and mtime`() {
        val baseWithEtag = SyncMetadataEntity(
            serviceId = "s1",
            relativePath = "a.xopp",
            scope = "notes",
            localSha256 = "0".repeat(64),
            remoteHash = "etag-1",
            localLastModified = 10_000L,
            remoteLastModified = 10_000L,
            sizeBytes = 123L,
            lastSyncedAt = 10_000L,
            deviceId = "d1"
        )
        assertTrue(BackupEngine.hasRemoteFileChanged(null, RemoteFileMetadata("a.xopp", false, 123L, 10_000L, "etag-1")))
        assertFalse(BackupEngine.hasRemoteFileChanged(baseWithEtag, RemoteFileMetadata("a.xopp", false, 123L, 10_000L, "etag-1")))
        assertTrue(BackupEngine.hasRemoteFileChanged(baseWithEtag, RemoteFileMetadata("a.xopp", false, 123L, 10_000L, "etag-2")))

        // Null remoteHash (e.g., FTP/SFTP/SMB) falls back to size and mtime (±2s tolerance)
        val baseWithoutHash = baseWithEtag.copy(remoteHash = null)
        assertFalse(BackupEngine.hasRemoteFileChanged(baseWithoutHash, RemoteFileMetadata("a.xopp", false, 123L, 11_000L, null)))
        assertTrue(BackupEngine.hasRemoteFileChanged(baseWithoutHash, RemoteFileMetadata("a.xopp", false, 124L, 10_000L, null)))
        assertTrue(BackupEngine.hasRemoteFileChanged(baseWithoutHash, RemoteFileMetadata("a.xopp", false, 123L, 20_000L, null)))
    }
}
