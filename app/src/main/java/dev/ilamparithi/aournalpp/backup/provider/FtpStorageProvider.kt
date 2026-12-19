package dev.ilamparithi.aournalpp.backup.provider

import android.util.Log
import dev.ilamparithi.aournalpp.backup.model.RemoteFileMetadata
import dev.ilamparithi.aournalpp.backup.model.ServiceConfig
import dev.ilamparithi.aournalpp.backup.model.StorageProviderType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPReply
import org.apache.commons.net.ftp.FTPSClient
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * Storage provider for Generic FTP and FTPS (Explicit/Implicit TLS) servers using Apache Commons Net.
 */
class FtpStorageProvider(
    private val config: ServiceConfig
) : CloudStorageProvider {

    companion object {
        private const val TAG = "FtpStorageProvider"
    }

    override val providerType: StorageProviderType = StorageProviderType.FTP

    private var ftpClient: FTPClient? = null
    private val transferMutex = Mutex()

    @Synchronized
    private fun getOrConnectFtp(): FTPClient {
        val current = ftpClient
        if (current != null && current.isConnected && current.isAvailable) {
            return current
        }

        disconnectInternal()

        val host = config.host.ifBlank { config.serverUrl.removePrefix("ftp://").removePrefix("ftps://").substringBefore(':').substringBefore('/') }.trim()
        val port = if (config.port > 0) config.port else 21

        val client: FTPClient = if (config.isFtpsImplicit || config.isFtpsExplicit) {
            FTPSClient(config.isFtpsImplicit).apply {
                if (config.trustSelfSignedCerts) {
                    Log.w(TAG, "Security Warning: Accepting self-signed FTPS certificate for host '$host' by explicit service setting.")
                    trustManager = StorageProviderFactory.createTrustAllManager()
                    setEndpointCheckingEnabled(false)
                } else {
                    setEndpointCheckingEnabled(true)
                }
            }
        } else {
            Log.w(TAG, "Security Warning: Cleartext FTP is configured for host '$host'. Credentials and notes will be sent across the network without encryption.")
            FTPClient()
        }

        client.connectTimeout = 30000
        client.defaultTimeout = 30000
        client.dataTimeout = java.time.Duration.ofSeconds(60)
        client.controlEncoding = "UTF-8"

        client.connect(host, port)
        val reply = client.replyCode
        if (!FTPReply.isPositiveCompletion(reply)) {
            client.disconnect()
            error("FTP server refused connection with reply code: $reply")
        }

        val user = config.username.ifBlank { "anonymous" }
        val pass = config.passwordOrSecret
        if (!client.login(user, pass)) {
            client.disconnect()
            error("FTP login failed for user: $user")
        }

        client.enterLocalPassiveMode()
        client.setFileType(FTP.BINARY_FILE_TYPE)

        this.ftpClient = client
        return client
    }

    @Synchronized
    private fun disconnectInternal() {
        try {
            ftpClient?.logout()
        } catch (e: Exception) {
            Log.d(TAG, "Error logging out from FTP", e)
        }
        try {
            ftpClient?.disconnect()
        } catch (e: Exception) {
            Log.d(TAG, "Error disconnecting FTP", e)
        }
        ftpClient = null
    }

    internal fun resolveRemotePath(path: String): String {
        return CloudPathUtils.resolveRemotePath(config.remoteBasePath, path)
    }

    override suspend fun testConnection(): Result<Boolean> = withContext(Dispatchers.IO) {
        transferMutex.withLock {
            runCatching {
                val client = getOrConnectFtp()
                client.sendNoOp()
            }
        }
    }

    override suspend fun listFiles(remoteDirectory: String): Result<List<RemoteFileMetadata>> = withContext(Dispatchers.IO) {
        transferMutex.withLock {
            runCatching {
                val client = getOrConnectFtp()
                val targetPath = resolveRemotePath(remoteDirectory)
                val files = client.listFiles(targetPath) ?: emptyArray()

                val list = mutableListOf<RemoteFileMetadata>()
                val cleanRelDir = remoteDirectory.trim('/').replace('\\', '/')

                for (file in files) {
                    val name = file.name
                    if (name == "." || name == "..") continue

                    val isDir = file.isDirectory
                    val size = file.size
                    val mtimeEpoch = file.timestamp?.timeInMillis ?: 0L
                    val itemRelPath = if (cleanRelDir.isEmpty()) name else "$cleanRelDir/$name"

                    list.add(
                        RemoteFileMetadata(
                            remotePath = itemRelPath,
                            isDirectory = isDir,
                            sizeBytes = size,
                            lastModifiedEpochMs = mtimeEpoch,
                            contentHash = null
                        )
                    )
                }
                list
            }
        }
    }

    private fun ensureDirectoryInternal(client: FTPClient, remoteDirectory: String) {
        val targetPath = resolveRemotePath(remoteDirectory)
        if (targetPath.isEmpty()) return

        val parts = targetPath.split('/')
        var currentPath = ""
        for (part in parts) {
            if (part.isEmpty()) continue
            currentPath = if (currentPath.isEmpty()) part else "$currentPath/$part"
            client.makeDirectory(currentPath)
        }
    }

    override suspend fun createDirectory(remoteDirectory: String): Result<Unit> = withContext(Dispatchers.IO) {
        transferMutex.withLock {
            runCatching {
                val client = getOrConnectFtp()
                ensureDirectoryInternal(client, remoteDirectory)
            }
        }
    }

    override suspend fun uploadFile(
        localFile: File,
        remotePath: String,
        onProgress: (bytesTransferred: Long, totalBytes: Long) -> Unit
    ): Result<String?> = withContext(Dispatchers.IO) {
        transferMutex.withLock {
            runCatching {
                val client = getOrConnectFtp()
                val targetPath = resolveRemotePath(remotePath)
                val parentDir = File(targetPath).parent?.replace('\\', '/')
                if (!parentDir.isNullOrEmpty()) {
                    ensureDirectoryInternal(client, parentDir)
                }

                val totalBytes = localFile.length()
                val countingInput = CountingInputStream(localFile.inputStream()) { transferred ->
                    onProgress(transferred, totalBytes)
                }

                countingInput.use { input ->
                    val success = client.storeFile(targetPath, input)
                    if (!success) {
                        error("FTP upload failed for $targetPath: ${client.replyString}")
                    }
                }
                null
            }
        }
    }

    override suspend fun downloadFile(
        remotePath: String,
        destinationFile: File,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        transferMutex.withLock {
            runCatching {
                val client = getOrConnectFtp()
                val targetPath = resolveRemotePath(remotePath)
                val ftpFile = client.mlistFile(targetPath)
                val totalBytes = ftpFile?.size ?: -1L

                destinationFile.parentFile?.mkdirs()
                val tempFile = File(destinationFile.parentFile, "${destinationFile.name}.download.tmp")

                try {
                    val countingOutput = CountingOutputStream(tempFile.outputStream()) { downloaded ->
                        onProgress(downloaded, if (totalBytes > 0) totalBytes else downloaded)
                    }

                    countingOutput.use { out ->
                        val success = client.retrieveFile(targetPath, out)
                        if (!success) {
                            error("FTP download failed for $targetPath: ${client.replyString}")
                        }
                    }

                    val mtime = ftpFile?.timestamp?.timeInMillis ?: 0L
                    CloudPathUtils.replaceDownloadedFileSafely(tempFile, destinationFile, mtime)
                } finally {
                    if (tempFile.exists()) tempFile.delete()
                }
                Unit
            }
        }
    }

    override suspend fun deleteFile(remotePath: String): Result<Unit> = withContext(Dispatchers.IO) {
        transferMutex.withLock {
            runCatching {
                val client = getOrConnectFtp()
                val targetPath = resolveRemotePath(remotePath)
                val deleted = client.deleteFile(targetPath)
                if (!deleted) {
                    val dirRemoved = client.removeDirectory(targetPath)
                    if (!dirRemoved) {
                        error("FTP delete failed for $targetPath (reply: ${client.replyString?.trim()})")
                    }
                }
                Unit
            }
        }
    }

    override suspend fun renameOrMove(srcPath: String, destPath: String): Result<Unit> = withContext(Dispatchers.IO) {
        transferMutex.withLock {
            runCatching {
                val client = getOrConnectFtp()
                val targetSrc = resolveRemotePath(srcPath)
                val targetDest = resolveRemotePath(destPath)
                val destParent = File(targetDest).parent?.replace('\\', '/')
                if (!destParent.isNullOrEmpty() && destParent != "/") {
                    createDirectory(destParent.removePrefix(config.remoteBasePath.trim().trimEnd('/'))).getOrThrow()
                }
                if (!client.rename(targetSrc, targetDest)) {
                    error("FTP rename failed from $targetSrc to $targetDest (reply: ${client.replyString?.trim()})")
                }
                Unit
            }
        }
    }

    override suspend fun disconnect() = withContext(Dispatchers.IO) {
        disconnectInternal()
    }
}
