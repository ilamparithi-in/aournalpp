package dev.ilamparithi.aournalpp.backup

import dev.ilamparithi.aournalpp.backup.db.SyncMetadataEntity
import dev.ilamparithi.aournalpp.backup.engine.BackupEngine
import dev.ilamparithi.aournalpp.backup.model.BackupScope
import dev.ilamparithi.aournalpp.backup.model.RemoteFileMetadata
import dev.ilamparithi.aournalpp.backup.model.ServiceConfig
import dev.ilamparithi.aournalpp.backup.model.StorageProviderType
import dev.ilamparithi.aournalpp.backup.provider.CloudPathUtils
import dev.ilamparithi.aournalpp.backup.provider.StorageProviderFactory
import dev.ilamparithi.aournalpp.backup.security.GoogleOAuthManager
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import java.net.UnknownServiceException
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

    @Test
    fun `httpClientForConfig isolates self-signed TLS opt-in per service without mutating shared client`() {
        val strictConfig = ServiceConfig(
            id = "strict-webdav",
            name = "Strict WebDAV",
            providerType = StorageProviderType.WEBDAV,
            serverUrl = "https://cloud.example.com/dav",
            trustSelfSignedCerts = false
        )
        val selfSignedConfig = strictConfig.copy(
            id = "lan-webdav",
            name = "LAN WebDAV",
            serverUrl = "https://nas.local/dav",
            trustSelfSignedCerts = true
        )

        val shared = StorageProviderFactory.sharedHttpClient
        val defaultVerifier = shared.hostnameVerifier
        val defaultSocketFactory = shared.sslSocketFactory

        val strictClient = StorageProviderFactory.httpClientForConfig(strictConfig)
        val selfSignedClient = StorageProviderFactory.httpClientForConfig(selfSignedConfig)

        assertSame(shared, strictClient)
        assertNotSame(shared, selfSignedClient)
        assertNotSame(defaultSocketFactory, selfSignedClient.sslSocketFactory)
        assertNotSame(defaultVerifier, selfSignedClient.hostnameVerifier)
        assertSame(defaultSocketFactory, shared.sslSocketFactory)
        assertSame(defaultVerifier, shared.hostnameVerifier)
        assertTrue(shared.interceptors.contains(StorageProviderFactory.LanOnlyCleartextInterceptor))
        assertTrue(shared.networkInterceptors.contains(StorageProviderFactory.LanOnlyCleartextInterceptor))
        assertTrue(selfSignedClient.interceptors.contains(StorageProviderFactory.LanOnlyCleartextInterceptor))
        assertTrue(selfSignedClient.networkInterceptors.contains(StorageProviderFactory.LanOnlyCleartextInterceptor))
        assertTrue(GoogleOAuthManager.httpClient.interceptors.contains(StorageProviderFactory.LanOnlyCleartextInterceptor))
        assertTrue(GoogleOAuthManager.httpClient.networkInterceptors.contains(StorageProviderFactory.LanOnlyCleartextInterceptor))
    }

    @Test
    fun `LanOnlyCleartextInterceptor allows private LAN HTTP and public HTTPS but blocks public HTTP`() {
        val interceptor = StorageProviderFactory.LanOnlyCleartextInterceptor
        val okClient = okhttp3.OkHttpClient.Builder()
            .addInterceptor(interceptor)
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("ok".toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()

        val allowedUrls = listOf(
            "https://cloud.example.com/dav",
            "http://192.168.1.50:8080/dav",
            "http://10.0.0.5/dav",
            "http://172.16.0.10/dav",
            "http://nas.local/dav",
            "http://localhost:8080/dav",
            "http://127.0.0.1:8080/dav"
        )
        for (url in allowedUrls) {
            val response = okClient.newCall(Request.Builder().url(url).build()).execute()
            response.use { assertEquals("Expected allowed URL: $url", 200, it.code) }
        }

        val blockedUrls = listOf(
            "http://cloud.example.com/dav",
            "http://8.8.8.8/dav",
            "http://172.32.0.1/dav"
        )
        for (url in blockedUrls) {
            var threw = false
            try {
                okClient.newCall(Request.Builder().url(url).build()).execute().close()
            } catch (_: UnknownServiceException) {
                threw = true
            }
            assertTrue("Expected UnknownServiceException for public cleartext URL: $url", threw)
        }
    }
}
