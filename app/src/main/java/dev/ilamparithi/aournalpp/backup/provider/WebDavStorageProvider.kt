package dev.ilamparithi.aournalpp.backup.provider

import android.util.Log
import android.util.Xml
import dev.ilamparithi.aournalpp.backup.model.RemoteFileMetadata
import dev.ilamparithi.aournalpp.backup.model.ServiceConfig
import dev.ilamparithi.aournalpp.backup.model.StorageProviderType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.buffer
import okio.sink
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Storage provider for Nextcloud and Generic WebDAV servers using HTTP WebDAV extensions over OkHttp.
 */
class WebDavStorageProvider(
    private val config: ServiceConfig,
    private val httpClient: OkHttpClient = StorageProviderFactory.sharedHttpClient
) : CloudStorageProvider {

    companion object {
        private const val TAG = "WebDavStorageProvider"
        private val HTTP_DATE_FORMAT = object : ThreadLocal<SimpleDateFormat>() {
            override fun initialValue(): SimpleDateFormat {
                return SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("GMT")
                }
            }
        }

        fun isLocalOrPrivateHost(host: String): Boolean {
            val h = host.lowercase().trim().removePrefix("[").removeSuffix("]").trimEnd('.')
            if (h == "localhost" || h == "127.0.0.1" || h == "10.0.2.2" || h == "::1") return true
            if (h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".home.arpa")) return true

            // IPv4 RFC 1918 and loopback/link-local checks
            val parts = h.split('.')
            if (parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }) {
                val b0 = parts[0].toInt()
                val b1 = parts[1].toInt()
                // 10.0.0.0/8
                if (b0 == 10) return true
                // 172.16.0.0/12
                if (b0 == 172 && b1 in 16..31) return true
                // 192.168.0.0/16
                if (b0 == 192 && b1 == 168) return true
                // 169.254.0.0/16 (link-local)
                if (b0 == 169 && b1 == 254) return true
                // 127.0.0.0/8
                if (b0 == 127) return true
            }
            return false
        }
    }

    override val providerType: StorageProviderType = config.providerType

    internal val baseUrl: String = buildBaseUrl()

    private fun buildBaseUrl(): String {
        var url = config.serverUrl.trim()
        if (url.isEmpty()) {
            val scheme = if (config.port == 80) "http" else "https"
            url = "$scheme://${config.host}:${config.port}"
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://$url"
        }
        if (url.startsWith("http://")) {
            val hostLower = config.host.lowercase().trim()
            val isLocal = isLocalOrPrivateHost(hostLower)
            if (!isLocal) {
                Log.w(TAG, "Security: Cleartext HTTP is configured for remote host '$hostLower'. Basic authentication credentials and notes will be sent without transit encryption.")
            }
        }
        if (providerType == StorageProviderType.NEXTCLOUD && !url.contains("/remote.php/dav/files/")) {
            val cleanBase = url.trimEnd('/')
            val user = config.username.trim()
            if (user.isNotEmpty() && !cleanBase.endsWith("/remote.php/webdav")) {
                url = "$cleanBase/remote.php/dav/files/$user"
            }
        }
        return url.trimEnd('/') + "/"
    }

    private fun addAuth(builder: Request.Builder): Request.Builder {
        if (config.authToken.isNotBlank()) {
            builder.header("Authorization", "Bearer ${config.authToken.trim()}")
        } else if (config.username.isNotBlank()) {
            builder.header("Authorization", Credentials.basic(config.username.trim(), config.passwordOrSecret))
        }
        return builder
    }

    override suspend fun testConnection(): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val request = addAuth(
                Request.Builder()
                    .url(baseUrl)
                    .method("PROPFIND", "".toRequestBody("text/xml".toMediaTypeOrNull()))
                    .header("Depth", "0")
            ).build()

            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful || response.code == 207 || response.code == 404) {
                    true
                } else {
                    error("Connection failed with HTTP ${response.code}: ${response.message}")
                }
            }
        }
    }

    override suspend fun listFiles(remoteDirectory: String): Result<List<RemoteFileMetadata>> = withContext(Dispatchers.IO) {
        runCatching {
            val targetUrl = resolveUrl(remoteDirectory)
            val propfindXml = """
                <?xml version="1.0" encoding="utf-8" ?>
                <d:propfind xmlns:d="DAV:">
                  <d:prop>
                    <d:displayname/>
                    <d:getcontentlength/>
                    <d:getlastmodified/>
                    <d:resourcetype/>
                    <d:getetag/>
                  </d:prop>
                </d:propfind>
            """.trimIndent()

            val request = addAuth(
                Request.Builder()
                    .url(targetUrl)
                    .method("PROPFIND", propfindXml.toRequestBody("application/xml; charset=utf-8".toMediaTypeOrNull()))
                    .header("Depth", "1")
            ).build()

            httpClient.newCall(request).execute().use { response ->
                if (response.code == 404) {
                    return@runCatching emptyList()
                }
                if (!response.isSuccessful && response.code != 207) {
                    error("PROPFIND failed with HTTP ${response.code}: ${response.message}")
                }
                val stream = response.body?.byteStream() ?: return@runCatching emptyList()
                parseWebDavMultiStatus(stream, targetUrl)
            }
        }
    }

    override suspend fun createDirectory(remoteDirectory: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanDir = remoteDirectory.trim('/').replace('\\', '/')
            if (cleanDir.isEmpty()) return@runCatching

            val parts = cleanDir.split('/')
            var currentPath = ""
            for (part in parts) {
                if (part.isEmpty()) continue
                currentPath = if (currentPath.isEmpty()) part else "$currentPath/$part"
                val dirUrl = resolveUrl(currentPath).trimEnd('/') + "/"

                val mkcolRequest = addAuth(
                    Request.Builder()
                        .url(dirUrl)
                        .method("MKCOL", null)
                ).build()

                httpClient.newCall(mkcolRequest).execute().use { response ->
                    if (response.isSuccessful || response.code == 201 || response.code == 405 || response.code == 409) {
                        // 201 Created, 405 Method Not Allowed (already exists), 409 already exists
                    } else {
                        error("WebDAV MKCOL failed for $dirUrl: HTTP ${response.code}")
                    }
                }
            }
        }
    }

    override suspend fun uploadFile(
        localFile: File,
        remotePath: String,
        onProgress: (bytesTransferred: Long, totalBytes: Long) -> Unit
    ): Result<String?> = withContext(Dispatchers.IO) {
        runCatching {
            val parentDir = File(remotePath).parent?.replace('\\', '/')
            if (!parentDir.isNullOrEmpty()) {
                createDirectory(parentDir).getOrThrow()
            }

            val targetUrl = resolveUrl(remotePath)
            val totalBytes = localFile.length()
            val requestBody = object : RequestBody() {
                override fun contentType() = "application/octet-stream".toMediaTypeOrNull()
                override fun contentLength() = totalBytes

                override fun writeTo(sink: BufferedSink) {
                    localFile.inputStream().use { source ->
                        val buffer = ByteArray(16384)
                        var bytesRead: Int
                        var uploaded = 0L
                        while (source.read(buffer).also { bytesRead = it } != -1) {
                            sink.write(buffer, 0, bytesRead)
                            uploaded += bytesRead
                            onProgress(uploaded, totalBytes)
                        }
                    }
                }
            }

            val mtimeSeconds = (localFile.lastModified() / 1000L).coerceAtLeast(0L)
            val request = addAuth(
                Request.Builder()
                    .url(targetUrl)
                    .header("X-OC-Mtime", mtimeSeconds.toString())
                    .put(requestBody)
            ).build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful && response.code != 200 && response.code != 201 && response.code != 204) {
                    error("Upload failed with HTTP ${response.code}: ${response.message}")
                }
                CloudPathUtils.normalizeEtag(response.header("ETag"))
            }
        }
    }

    override suspend fun downloadFile(
        remotePath: String,
        destinationFile: File,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            destinationFile.parentFile?.mkdirs()
            val targetUrl = resolveUrl(remotePath)
            val request = addAuth(
                Request.Builder()
                    .url(targetUrl)
                    .get()
            ).build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Download failed with HTTP ${response.code}: ${response.message}")
                }
                val body = response.body ?: error("Empty response body")
                val totalBytes = body.contentLength()
                val tempFile = File(destinationFile.parentFile, "${destinationFile.name}.download.tmp")

                try {
                    body.byteStream().use { input ->
                        tempFile.outputStream().use { output ->
                            val buffer = ByteArray(16384)
                            var bytesRead: Int
                            var downloaded = 0L
                            while (input.read(buffer).also { bytesRead = it } != -1) {
                                output.write(buffer, 0, bytesRead)
                                downloaded += bytesRead
                                onProgress(downloaded, if (totalBytes > 0) totalBytes else downloaded)
                            }
                        }
                    }

                    // Preserve remote timestamp if Last-Modified header is present
                    val lastModHeader = response.header("Last-Modified")
                    var parsedTime = 0L
                    if (!lastModHeader.isNullOrBlank()) {
                        try {
                            val dateFormat = HTTP_DATE_FORMAT.get() ?: SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).apply {
                                timeZone = TimeZone.getTimeZone("GMT")
                            }
                            parsedTime = dateFormat.parse(lastModHeader.trim())?.time ?: 0L
                        } catch (_: Exception) {}
                    }
                    CloudPathUtils.replaceDownloadedFileSafely(tempFile, destinationFile, parsedTime)
                } finally {
                    if (tempFile.exists()) tempFile.delete()
                }
                Unit
            }
        }
    }

    override suspend fun deleteFile(remotePath: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val targetUrl = resolveUrl(remotePath)
            val request = addAuth(
                Request.Builder()
                    .url(targetUrl)
                    .delete()
            ).build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful && response.code != 404 && response.code != 204) {
                    error("Delete failed with HTTP ${response.code}: ${response.message}")
                }
            }
        }
    }

    override suspend fun renameOrMove(srcPath: String, destPath: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val srcUrl = resolveUrl(srcPath)
            val destUrl = resolveUrl(destPath)
            val request = addAuth(
                Request.Builder()
                    .url(srcUrl)
                    .method("MOVE", null)
                    .header("Destination", destUrl)
                    .header("Overwrite", "T")
            ).build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful && response.code != 201 && response.code != 204) {
                    error("Move failed with HTTP ${response.code}: ${response.message}")
                }
            }
        }
    }

    override suspend fun peekFileFingerprint(remotePath: String): Pair<String?, String?> = withContext(Dispatchers.IO) {
        if (!remotePath.endsWith(".xopp", ignoreCase = true)) return@withContext null to null
        try {
            val targetUrl = resolveUrl(remotePath)
            val request = addAuth(
                Request.Builder()
                    .url(targetUrl)
                    .header("Range", "bytes=0-2047")
                    .get()
            ).build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful && response.code != 206) return@withContext null to null
                val bytes = response.body?.bytes() ?: return@withContext null to null
                dev.ilamparithi.aournalpp.backup.engine.FingerprintParser.extractFingerprintFromGzipBytes(bytes)
            }
        } catch (_: Exception) {
            null to null
        }
    }

    override suspend fun disconnect() {
        // OkHttp handles connection pool eviction automatically
    }

    private fun resolveUrl(relativePath: String): String {
        val cleanPath = relativePath.trim().trim('/').replace('\\', '/')
        if (cleanPath.isEmpty()) return baseUrl
        val encodedSegments = cleanPath.split('/').map { segment ->
            try {
                java.net.URLEncoder.encode(segment, java.nio.charset.StandardCharsets.UTF_8.name())
                    .replace("+", "%20")
            } catch (_: Exception) {
                segment
            }
        }
        return "$baseUrl${encodedSegments.joinToString("/")}"
    }

    private fun extractRelativePath(href: String, baseUrl: String): String {
        val decodedHref = try {
            java.net.URLDecoder.decode(href, java.nio.charset.StandardCharsets.UTF_8.name())
        } catch (_: Exception) {
            href
        }
        val decodedBase = try {
            java.net.URLDecoder.decode(baseUrl, java.nio.charset.StandardCharsets.UTF_8.name())
        } catch (_: Exception) {
            baseUrl
        }

        // 1. Extract path component of baseUrl (e.g. "/remote.php/dav/files/ilam")
        val basePath = try {
            val uri = java.net.URI(decodedBase)
            uri.path?.trimEnd('/') ?: ""
        } catch (_: Exception) {
            decodedBase.substringAfter("://").substringAfter('/', "").let { if (it.isNotEmpty()) "/$it" else "" }.trimEnd('/')
        }

        // 2. Extract path component of href (e.g. "/remote.php/dav/files/ilam/Notes")
        val hrefPath = try {
            if (decodedHref.startsWith("http://", ignoreCase = true) || decodedHref.startsWith("https://", ignoreCase = true)) {
                java.net.URI(decodedHref).path?.trimEnd('/') ?: ""
            } else {
                decodedHref.trimEnd('/')
            }
        } catch (_: Exception) {
            decodedHref.removePrefix("http://").removePrefix("https://").substringAfter('/', "").let { if (it.isNotEmpty()) "/$it" else "" }.trimEnd('/')
        }

        // 3. Strip basePath prefix from hrefPath
        return if (basePath.isNotEmpty() && hrefPath.startsWith(basePath)) {
            hrefPath.removePrefix(basePath).trim('/')
        } else {
            val fallbackIndex = hrefPath.indexOf("/remote.php/")
            if (fallbackIndex != -1) {
                val afterRemote = hrefPath.substring(fallbackIndex)
                if (basePath.isNotEmpty() && afterRemote.startsWith(basePath)) {
                    afterRemote.removePrefix(basePath).trim('/')
                } else {
                    val userFilesPrefix = basePath.ifEmpty { "/remote.php/dav/files/${config.username.trim()}" }
                    if (afterRemote.startsWith(userFilesPrefix)) {
                        afterRemote.removePrefix(userFilesPrefix).trim('/')
                    } else {
                        hrefPath.trim('/')
                    }
                }
            } else {
                hrefPath.trim('/')
            }
        }
    }

    internal fun parseWebDavMultiStatus(xmlContent: String, requestUrl: String): List<RemoteFileMetadata> {
        if (xmlContent.isBlank()) return emptyList()
        return parseWebDavMultiStatus(xmlContent.byteInputStream(Charsets.UTF_8), requestUrl)
    }

    private fun parseWebDavMultiStatus(inputStream: java.io.InputStream, requestUrl: String): List<RemoteFileMetadata> {
        val results = mutableListOf<RemoteFileMetadata>()
        try {
            val parser = Xml.newPullParser()
            try {
                parser.setFeature("http://xmlpull.org/v1/doc/features.html#process-docdecl", false)
            } catch (e: Exception) {
                Log.w(TAG, "XML parser rejected process-docdecl feature toggle", e)
            }
            parser.setInput(inputStream, "UTF-8")

            var eventType = parser.eventType
            var inResponse = false
            var currentHref = ""
            var contentLength = 0L
            var lastModifiedEpoch = 0L
            var isDirectory = false
            var etag: String? = null

            val dateFormat = HTTP_DATE_FORMAT.get() ?: SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("GMT")
            }

            val reqRelative = extractRelativePath(requestUrl, baseUrl)

            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.DOCDECL) {
                    throw SecurityException("DOCTYPE declarations are forbidden in WebDAV responses")
                }
                val tag = parser.name?.lowercase() ?: ""
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        when (tag) {
                            "response" -> {
                                inResponse = true
                                currentHref = ""
                                contentLength = 0L
                                lastModifiedEpoch = 0L
                                isDirectory = false
                                etag = null
                            }
                            "href" -> if (inResponse) currentHref = parser.nextText().trim()
                            "getcontentlength" -> if (inResponse) contentLength = parser.nextText().toLongOrNull() ?: 0L
                            "getlastmodified" -> if (inResponse) {
                                val text = parser.nextText().trim()
                                lastModifiedEpoch = try {
                                    dateFormat.parse(text)?.time ?: 0L
                                } catch (e: Exception) { 0L }
                            }
                            "collection" -> if (inResponse) isDirectory = true
                            "getetag" -> if (inResponse) etag = CloudPathUtils.normalizeEtag(parser.nextText())
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (tag == "response" && inResponse) {
                            inResponse = false
                            if (currentHref.isNotEmpty()) {
                                val pathSegment = extractRelativePath(currentHref, baseUrl)
                                val isSelf = pathSegment.isEmpty() || pathSegment.equals(reqRelative, ignoreCase = true)

                                if (!isSelf) {
                                    results.add(
                                        RemoteFileMetadata(
                                            remotePath = pathSegment,
                                            isDirectory = isDirectory || currentHref.endsWith("/"),
                                            sizeBytes = contentLength,
                                            lastModifiedEpochMs = lastModifiedEpoch,
                                            contentHash = etag
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
                eventType = parser.next()
            }
        } catch (e: SecurityException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse WebDAV multi-status XML", e)
            throw IllegalStateException("Failed to parse WebDAV multi-status XML: ${e.message}", e)
        }
        return results
    }
}
