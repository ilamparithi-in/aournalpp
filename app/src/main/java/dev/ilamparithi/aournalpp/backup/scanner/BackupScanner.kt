package dev.ilamparithi.aournalpp.backup.scanner

import android.util.Log
import dev.ilamparithi.aournalpp.backup.db.SyncMetadataEntity
import dev.ilamparithi.aournalpp.backup.model.BackupScope
import dev.ilamparithi.aournalpp.backup.model.CustomFolderMapping
import dev.ilamparithi.aournalpp.backup.model.ExclusionFilterConfig
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import java.io.File
import java.security.MessageDigest
import java.util.regex.Pattern

data class ScannedLocalFile(
    val file: File,
    val scope: String,
    val relativePath: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val sha256: String
)

/**
 * High-performance local file scanner that traverses target backup directories,
 * enforces exclusion filters, and computes SHA-256 metadata checksums.
 */
class BackupScanner(
    private val env: LinuxEnvironment? = null,
    private val exclusionFilter: ExclusionFilterConfig = ExclusionFilterConfig.DEFAULT
) {
    companion object {
        private const val TAG = "BackupScanner"
        private val DEFAULT_NOTES_EXTENSIONS = setOf("xopp", "xoj", "pdf", "aoppfolder", "ogg")
        private val DEFAULT_CONFIG_EXTENSIONS = setOf("xml", "ini", "gpl", "lua", "json")

        fun calculateSha256(file: File): String {
            return try {
                val digest = MessageDigest.getInstance("SHA-256")
                file.inputStream().use { input ->
                    val buffer = ByteArray(8192)
                    var bytesRead: Int
                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        digest.update(buffer, 0, bytesRead)
                    }
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to compute SHA-256 for ${file.absolutePath}", e)
                ""
            }
        }
    }

    private val compiledRegexes = exclusionFilter.regexPatterns.mapNotNull {
        try {
            Pattern.compile(it, Pattern.CASE_INSENSITIVE)
        } catch (e: Exception) {
            Log.w(TAG, "Invalid regex pattern in exclusion filter: $it", e)
            null
        }
    }

    /**
     * Scans complete backup domains: Notes (including in-situ Emergency Saves) and .config.
     */
    fun scanCompleteBackup(cachedMetadata: Map<String, SyncMetadataEntity>? = null): List<ScannedLocalFile> {
        val environment = env ?: return emptyList()
        val results = mutableListOf<ScannedLocalFile>()
        val seenRelativePaths = mutableSetOf<String>()

        // 1. Scan Notes Directory (~/Notes)
        val notesDir = environment.getNotesDirectory()
        if (notesDir.exists() && notesDir.isDirectory) {
            scanDirectoryRecursively(
                rootDir = notesDir,
                prefix = "Notes",
                scope = BackupScope.NOTES.id,
                allowedExtensions = exclusionFilter.includedExtensions ?: DEFAULT_NOTES_EXTENSIONS,
                results = results,
                cachedMetadata = cachedMetadata,
                seenRelativePaths = seenRelativePaths,
                skipSubdirName = ".config"
            )
        }

        // 2. Scan Config Directory from Notes Home (~/.config)
        val notesConfigDir = File(notesDir, ".config")
        if (notesConfigDir.exists() && notesConfigDir.isDirectory) {
            scanDirectoryRecursively(
                rootDir = notesConfigDir,
                prefix = ".config",
                scope = BackupScope.CONFIG.id,
                allowedExtensions = exclusionFilter.includedExtensions ?: DEFAULT_CONFIG_EXTENSIONS,
                results = results,
                cachedMetadata = cachedMetadata,
                seenRelativePaths = seenRelativePaths
            )
        }

        // 3. Scan Xournalpp Config Directory (~/.config/xournalpp) if separate
        val configDir = environment.xournalConfigDir
        if (configDir.exists() && configDir.isDirectory && !configDir.absolutePath.startsWith(notesConfigDir.absolutePath)) {
            scanDirectoryRecursively(
                rootDir = configDir,
                prefix = ".config/xournalpp",
                scope = BackupScope.CONFIG.id,
                allowedExtensions = exclusionFilter.includedExtensions ?: DEFAULT_CONFIG_EXTENSIONS,
                results = results,
                cachedMetadata = cachedMetadata,
                seenRelativePaths = seenRelativePaths
            )
        }

        return results
    }

    /**
     * Scans a custom mapped local folder.
     */
    fun scanCustomMapping(
        mapping: CustomFolderMapping,
        cachedMetadata: Map<String, SyncMetadataEntity>? = null
    ): List<ScannedLocalFile> {
        val results = mutableListOf<ScannedLocalFile>()
        val localDir = File(mapping.localFolderPath)
        val seenRelativePaths = mutableSetOf<String>()
        if (localDir.exists() && localDir.isDirectory) {
            scanDirectoryRecursively(
                rootDir = localDir,
                prefix = "",
                scope = "custom_${mapping.id}",
                allowedExtensions = exclusionFilter.includedExtensions, // null means allow all valid non-excluded
                results = results,
                cachedMetadata = cachedMetadata,
                seenRelativePaths = seenRelativePaths
            )
        }
        return results
    }

    private fun scanDirectoryRecursively(
        rootDir: File,
        prefix: String,
        scope: String,
        allowedExtensions: Set<String>?,
        results: MutableList<ScannedLocalFile>,
        cachedMetadata: Map<String, SyncMetadataEntity>? = null,
        seenRelativePaths: MutableSet<String>? = null,
        skipSubdirName: String? = null
    ) {
        val files = rootDir.walkTopDown()
            .onEnter { dir ->
                (skipSubdirName == null || dir.name != skipSubdirName) &&
                (exclusionFilter.syncTrash || !dir.name.equals(".Trash", ignoreCase = true))
            }
            .filter { it.isFile }
            .toList()
        for (file in files) {
            if (shouldExcludeFile(file, rootDir)) {
                continue
            }

            val relFromRoot = file.relativeTo(rootDir).path.replace('\\', '/')
            val relativePath = if (prefix.isNotEmpty()) "$prefix/$relFromRoot" else relFromRoot
            if (scope == BackupScope.CONFIG.id &&
                !dev.ilamparithi.aournalpp.backup.engine.ConfigDiffSyncEngine.isAllowedConfigRelativePath(relativePath)
            ) {
                continue
            }

            val isMetadataFile = file.name == ".aoppfolder"
            val isBookmarksFile = scope == BackupScope.CONFIG.id && relativePath == ".config/gtk-3.0/bookmarks"
            val extension = file.extension.lowercase()
            if (!isMetadataFile &&
                !(isBookmarksFile && exclusionFilter.includedExtensions == null) &&
                allowedExtensions != null &&
                extension !in allowedExtensions
            ) {
                continue
            }
            if (seenRelativePaths != null && !seenRelativePaths.add(relativePath)) {
                continue
            }
            val size = file.length()
            val lastModified = file.lastModified()

            val cached = cachedMetadata?.get(relativePath)
            val isConfigFile = dev.ilamparithi.aournalpp.backup.engine.ConfigDiffSyncEngine.isConfigFile(relativePath)
            val hash = if (!isConfigFile && cached != null && cached.sizeBytes == size && cached.localLastModified == lastModified && !cached.localSha256.isNullOrEmpty()) {
                cached.localSha256
            } else {
                calculateSha256(file)
            }

            if (hash.isNotEmpty()) {
                results.add(
                    ScannedLocalFile(
                        file = file,
                        scope = scope,
                        relativePath = relativePath,
                        sizeBytes = size,
                        lastModified = lastModified,
                        sha256 = hash
                    )
                )
            }
        }
    }

    /**
     * Evaluates file against exclusion filters, whitelist rules, and transient patterns.
     */
    fun shouldExcludeFile(file: File, rootDir: File): Boolean {
        val name = file.name
        val extension = file.extension.lowercase()
        val path = file.absolutePath

        // 1. Transient and lock files (always excluded to protect data integrity)
        if (exclusionFilter.skipDefaultTransient) {
            val lowerName = name.lowercase()
            if (lowerName.endsWith(".autosave.xopp") || lowerName.endsWith(".xopp~") || lowerName.endsWith(".tmp") || lowerName.endsWith(".swp") || lowerName.endsWith(".sock")) {
                return true
            }
            if (name == ".X0-lock" || name == ".X11-unix" || name == "bootstrap_installed.ver" || lowerName.startsWith("quarantined_emergencysave.xopp")) {
                return true
            }
            // Skip hidden dot-files in notes unless exact .aoppfolder
            if (name.startsWith(".") && name != ".aoppfolder") {
                return true
            }
        }

        // 2. Trash directory exclusion if syncTrash is disabled
        if (!exclusionFilter.syncTrash) {
            val segments = path.replace('\\', '/').split('/')
            if (segments.any { it.equals(".Trash", ignoreCase = true) }) {
                return true
            }
        }

        // 3. Whitelist vs Blacklist Mode
        if (exclusionFilter.isWhitelistMode) {
            val hasExtensionFilter = exclusionFilter.excludedExtensions.isNotEmpty()
            val hasFolderFilter = exclusionFilter.excludedFolderPaths.isNotEmpty()
            val hasRegexFilter = compiledRegexes.isNotEmpty()

            // If no whitelist filters are defined at all, everything non-transient is allowed by default
            if (!hasExtensionFilter && !hasFolderFilter && !hasRegexFilter) {
                return false
            }

            val matchesExt = hasExtensionFilter && extension in exclusionFilter.excludedExtensions
            val matchesFolder = hasFolderFilter && exclusionFilter.excludedFolderPaths.any { path.startsWith(it) }
            val matchesRegex = hasRegexFilter && compiledRegexes.any { it.matcher(name).find() || it.matcher(path).find() }

            val isWhitelisted = matchesExt || matchesFolder || matchesRegex
            return !isWhitelisted // Exclude if not matching the whitelist
        } else {
            // Blacklist Mode: Exclude matching items
            if (extension in exclusionFilter.excludedExtensions) {
                return true
            }

            for (excludedFolder in exclusionFilter.excludedFolderPaths) {
                if (path.startsWith(excludedFolder)) {
                    return true
                }
            }

            for (pattern in compiledRegexes) {
                if (pattern.matcher(name).find() || pattern.matcher(path).find()) {
                    return true
                }
            }

            return false
        }
    }

    private fun calculateSha256(file: File): String = BackupScanner.calculateSha256(file)
}
