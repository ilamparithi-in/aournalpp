package dev.ilamparithi.aournalpp.runtime

import java.io.File

/**
 * Pure policy determining whether a filesystem directory resides inside app-private
 * storage (exempt from Android Scoped Storage / `MANAGE_EXTERNAL_STORAGE` requirements).
 */
object StorageLocationPolicy {
    /**
     * Returns `true` when [candidate] resolves to [root] or a descendant of [root]
     * using canonical paths so `..` segments or symlinks cannot escape bounds.
     */
    fun isWithinDirectory(candidate: File, root: File): Boolean {
        val candidateCanonical = canonicalPathOf(candidate)
        val rootCanonical = canonicalPathOf(root)
        if (candidateCanonical == rootCanonical) return true
        val prefix = if (rootCanonical.endsWith(File.separator)) rootCanonical else rootCanonical + File.separator
        return candidateCanonical.startsWith(prefix)
    }

    /**
     * Returns `true` when [dir] resides inside the app's internal files directory ([appFilesDir])
     * or app-specific external files directory ([appExternalFilesDir], if provided).
     */
    fun isAppDataDirectory(
        dir: File,
        appFilesDir: File,
        appExternalFilesDir: File? = null
    ): Boolean {
        if (isWithinDirectory(dir, appFilesDir)) return true
        if (appExternalFilesDir != null && isWithinDirectory(dir, appExternalFilesDir)) return true
        return false
    }

    /**
     * Returns `true` when reading/writing [dir] requires Android shared-storage permission
     * (`MANAGE_EXTERNAL_STORAGE` on Android 11+ or legacy read/write permissions on Android 10-).
     */
    fun requiresStoragePermission(
        dir: File,
        appFilesDir: File,
        appExternalFilesDir: File? = null
    ): Boolean = !isAppDataDirectory(dir, appFilesDir, appExternalFilesDir)

    /**
     * Returns `true` when [target] is strictly the same directory as [dir] after canonicalization.
     */
    fun isSameDirectory(dir: File, target: File): Boolean =
        canonicalPathOf(dir) == canonicalPathOf(target)

    private fun canonicalPathOf(file: File): String = try {
        file.canonicalPath
    } catch (_: Exception) {
        file.absolutePath
    }
}
