package dev.ilamparithi.aournalpp.runtime

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import java.io.File
import java.net.URLDecoder

/**
 * Resolves Android Storage Access Framework (SAF) document tree URIs to local POSIX filesystem
 * paths required by Xournal++ and the embedded GTK file chooser.
 */
object DocumentTreePathResolver {
    /**
     * Resolves a SAF document tree [uri] to an absolute POSIX directory path,
     * or returns `null` if the URI cannot be mapped to a local filesystem path.
     */
    fun resolveTreeUri(context: Context, uri: Uri): String? {
        val treeDocId = try {
            DocumentsContract.getTreeDocumentId(uri)
        } catch (_: Exception) {
            uri.path?.substringAfter("/tree/", "")?.takeIf { it.isNotEmpty() }
                ?.let { raw ->
                    try {
                        URLDecoder.decode(raw, Charsets.UTF_8.name())
                    } catch (_: Exception) {
                        raw
                    }
                }
        }

        val volumeDirs = getMountedVolumeDirs(context)
        return resolveDocumentId(
            treeDocId = treeDocId,
            primaryExternalDir = Environment.getExternalStorageDirectory(),
            authority = uri.authority,
            mountedVolumes = volumeDirs
        )
    }

    /**
     * Pure resolver mapping a decoded SAF document ID (e.g. `primary:Documents/Notes`,
     * `home:Notes`, `1234-5678:MyNotes`, or `raw:/storage/emulated/0/Notes`) to a POSIX path.
     *
     * Enforces canonical bounds checks so `..` segments cannot escape the volume root.
     */
    fun resolveDocumentId(
        treeDocId: String?,
        primaryExternalDir: File,
        authority: String? = null,
        mountedVolumes: Map<String, File> = emptyMap(),
        storageRoot: File = File("/storage")
    ): String? {
        if (treeDocId.isNullOrBlank()) return null

        // Only externalstorage providers (or raw local paths) map reliably to POSIX paths.
        if (authority != null &&
            !authority.contains("externalstorage", ignoreCase = true) &&
            !treeDocId.startsWith("raw:")
        ) {
            return null
        }

        if (treeDocId.startsWith("raw:")) {
            val rawPath = treeDocId.removePrefix("raw:").trim()
            if (!rawPath.startsWith("/")) return null
            val candidate = normalizePath(File(rawPath))
            val allowedRoots = buildList {
                add(normalizePath(primaryExternalDir))
                add(normalizePath(storageRoot))
                mountedVolumes.values.forEach { add(normalizePath(it)) }
            }
            return if (allowedRoots.any { isWithinRoot(candidate, it) }) candidate else null
        }

        val colonIndex = treeDocId.indexOf(':')
        if (colonIndex <= 0) return null

        val volumeId = treeDocId.substring(0, colonIndex)
        val relativePath = treeDocId.substring(colonIndex + 1).trim('/')

        val baseDir: File = when {
            volumeId.equals("primary", ignoreCase = true) -> primaryExternalDir
            volumeId.equals("home", ignoreCase = true) -> File(primaryExternalDir, "Documents")
            mountedVolumes.containsKey(volumeId) -> mountedVolumes.getValue(volumeId)
            else -> {
                val matchingEntry = mountedVolumes.entries.firstOrNull { (k, _) ->
                    k.equals(volumeId, ignoreCase = true)
                }
                if (matchingEntry != null) {
                    matchingEntry.value
                } else if (isValidVolumeId(volumeId)) {
                    File(storageRoot, volumeId)
                } else {
                    return null
                }
            }
        }

        if (relativePath.isEmpty()) {
            return normalizePath(baseDir)
        }

        val baseCanonical = normalizePath(baseDir)
        val candidateCanonical = normalizePath(File(baseDir, relativePath))
        return if (isWithinRoot(candidateCanonical, baseCanonical)) candidateCanonical else null
    }

    private fun isValidVolumeId(volumeId: String): Boolean {
        return volumeId != "." &&
            volumeId != ".." &&
            !volumeId.contains('/') &&
            !volumeId.contains('\\') &&
            volumeId.all { it.isLetterOrDigit() || it == '-' || it == '_' }
    }

    private fun isWithinRoot(candidateCanonical: String, rootCanonical: String): Boolean {
        val rootPrefix = if (rootCanonical.endsWith(File.separator)) rootCanonical else rootCanonical + File.separator
        return candidateCanonical == rootCanonical || candidateCanonical.startsWith(rootPrefix)
    }

    private fun normalizePath(file: File): String {
        return try {
            file.canonicalPath
        } catch (_: Exception) {
            file.absolutePath
        }
    }

    private fun getMountedVolumeDirs(context: Context): Map<String, File> {
        val result = mutableMapOf<String, File>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
                storageManager?.storageVolumes?.forEach { volume ->
                    val dir = volume.directory ?: return@forEach
                    val uuid = volume.uuid
                    if (volume.isPrimary) {
                        result["primary"] = dir
                    } else if (!uuid.isNullOrBlank()) {
                        result[uuid] = dir
                    }
                }
            } catch (_: Exception) {
                // Fall back to /storage/<uuid>
            }
        }
        return result
    }
}
