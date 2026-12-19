package dev.ilamparithi.aournalpp.backup.provider

import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Common path resolution, ETag normalization, and atomic download replacement utilities
 * shared across remote cloud storage providers.
 */
object CloudPathUtils {

    /**
     * Resolves a relative or absolute path against a base remote path,
     * ensuring proper Unix path separator normalization and avoiding path duplication.
     *
     * @param remoteBasePath The root directory configured on the remote server (e.g. "Notes" or "/Notes/").
     * @param path The relative or absolute file path to resolve (e.g. "Folder/note.xopp").
     * @return Normalized path without leading/trailing slashes (e.g. "Notes/Folder/note.xopp").
     */
    @JvmStatic
    fun resolveRemotePath(remoteBasePath: String, path: String): String {
        val base = remoteBasePath.trim().trim('/')
        val cleanPath = path.trim().trim('/').replace('\\', '/')
        if (base.isEmpty()) return cleanPath
        if (cleanPath.isEmpty()) return base
        if (cleanPath == base || cleanPath.startsWith("$base/")) {
            return cleanPath
        }
        return "$base/$cleanPath"
    }

    /**
     * Normalizes HTTP/WebDAV ETag values by removing optional weak prefixes (`W/`) and quotes.
     */
    @JvmStatic
    fun normalizeEtag(raw: String?): String? {
        val cleaned = raw?.trim()
            ?.removePrefix("W/")
            ?.removePrefix("w/")
            ?.trim()
            ?.removeSurrounding("\"")
            ?.trim()
        return cleaned?.takeIf { it.isNotEmpty() }
    }

    /**
     * Safely replaces [destinationFile] with [tempFile] without deleting the existing destination
     * before the replacement succeeds, and cleans up [tempFile] on failure.
     */
    @JvmStatic
    fun replaceDownloadedFileSafely(
        tempFile: File,
        destinationFile: File,
        lastModifiedMs: Long = 0L
    ) {
        if (!tempFile.exists()) {
            throw IOException("Downloaded temp file missing: ${tempFile.absolutePath}")
        }
        destinationFile.parentFile?.mkdirs()

        val moved = try {
            Files.move(
                tempFile.toPath(),
                destinationFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
            true
        } catch (_: AtomicMoveNotSupportedException) {
            try {
                Files.move(
                    tempFile.toPath(),
                    destinationFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
                true
            } catch (_: IOException) {
                false
            }
        } catch (_: IOException) {
            false
        }

        if (!moved) {
            // Fallback for filesystems where Files.move fails across rename semantics:
            // keep a backup of destinationFile so failure never causes permanent data loss.
            val backupFile = if (destinationFile.exists()) {
                File(destinationFile.parentFile, "${destinationFile.name}.bak.tmp")
            } else null

            try {
                if (backupFile != null) {
                    if (backupFile.exists()) backupFile.delete()
                    if (!destinationFile.renameTo(backupFile)) {
                        throw IOException("Failed to preserve existing destination file: ${destinationFile.absolutePath}")
                    }
                }
                if (!tempFile.renameTo(destinationFile)) {
                    if (backupFile != null && backupFile.exists()) {
                        backupFile.renameTo(destinationFile)
                    }
                    throw IOException("Failed to move downloaded file to ${destinationFile.absolutePath}")
                }
                backupFile?.delete()
            } finally {
                if (backupFile != null && backupFile.exists() && !destinationFile.exists()) {
                    backupFile.renameTo(destinationFile)
                }
                if (tempFile.exists()) {
                    tempFile.delete()
                }
            }
        }

        if (lastModifiedMs > 0L) {
            destinationFile.setLastModified(lastModifiedMs)
        }
    }
}
