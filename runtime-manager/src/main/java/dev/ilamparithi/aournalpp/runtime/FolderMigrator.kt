package dev.ilamparithi.aournalpp.runtime

import java.io.File
import java.nio.file.Files
import java.util.Locale

/**
 * Reusable filesystem migrator shared by Notes Home and Audio folder changes.
 *
 * Enforces canonical bounds checks, skips symlinks, and protects against infinite recursion
 * when a target directory sits inside the source directory. Supports [FolderMigrationMode.COPY],
 * [FolderMigrationMode.MOVE] (with cross-filesystem copy + verify + delete fallback), and
 * [FolderMigrationMode.NONE].
 */
object FolderMigrator {

    private data class CandidateFile(
        val sourceFile: File,
        val relativePath: String,
        val sizeBytes: Long
    )

    /**
     * Counts eligible files and total bytes inside [sourceDir] for the given [scope].
     * When [targetDir] is provided and resides inside [sourceDir], that subtree is excluded
     * so files are never copied or moved into themselves.
     */
    fun inspect(
        sourceDir: File,
        scope: FolderMigrationScope,
        targetDir: File? = null
    ): FolderMigrationStats {
        val candidates = collectCandidates(sourceDir, targetDir, scope)
        var totalBytes = 0L
        for (candidate in candidates) {
            totalBytes += candidate.sizeBytes
        }
        return FolderMigrationStats(
            fileCount = candidates.size,
            totalBytes = totalBytes
        )
    }

    /**
     * Migrates files from [sourceDir] to [targetDir] using [mode] and [scope].
     *
     * Existing destination files are skipped when [overwrite] is `false` (default).
     */
    fun migrate(
        sourceDir: File,
        targetDir: File,
        scope: FolderMigrationScope,
        mode: FolderMigrationMode,
        overwrite: Boolean = false,
        onProgress: ((processed: Int, total: Int, currentName: String) -> Unit)? = null
    ): FolderMigrationResult {
        if (mode == FolderMigrationMode.NONE) {
            return FolderMigrationResult(mode = mode, processedCount = 0, skippedCount = 0, failedCount = 0)
        }
        if (!sourceDir.isDirectory) {
            return FolderMigrationResult(mode = mode, processedCount = 0, skippedCount = 0, failedCount = 0)
        }

        val srcCanonical = canonicalOf(sourceDir)
            ?: return FolderMigrationResult(mode = mode, processedCount = 0, skippedCount = 0, failedCount = 0)
        val dstCanonical = canonicalOf(targetDir)
            ?: return FolderMigrationResult(mode = mode, processedCount = 0, skippedCount = 0, failedCount = 0)

        if (srcCanonical.path == dstCanonical.path) {
            return FolderMigrationResult(mode = mode, processedCount = 0, skippedCount = 0, failedCount = 0)
        }

        val candidates = collectCandidates(srcCanonical, dstCanonical, scope)
        if (candidates.isEmpty()) {
            return FolderMigrationResult(mode = mode, processedCount = 0, skippedCount = 0, failedCount = 0)
        }

        if (!dstCanonical.exists() && !dstCanonical.mkdirs()) {
            return FolderMigrationResult(
                mode = mode,
                processedCount = 0,
                skippedCount = 0,
                failedCount = candidates.size
            )
        }

        var processed = 0
        var skipped = 0
        var failed = 0
        val total = candidates.size
        val dstRootPrefix = dirPrefix(dstCanonical.path)

        for ((index, candidate) in candidates.withIndex()) {
            onProgress?.invoke(index, total, candidate.sourceFile.name)

            val dstFile = File(dstCanonical, candidate.relativePath)
            val dstFileCanonical = canonicalOf(dstFile)
            if (dstFileCanonical == null || !dstFileCanonical.path.startsWith(dstRootPrefix)) {
                failed++
                continue
            }

            if (dstFile.exists() && !overwrite) {
                skipped++
                continue
            }

            val parent = dstFile.parentFile
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                failed++
                continue
            }

            val ok = when (mode) {
                FolderMigrationMode.COPY -> copyFileVerified(candidate.sourceFile, dstFile, overwrite)
                FolderMigrationMode.MOVE -> moveFileVerified(candidate.sourceFile, dstFile, overwrite)
                FolderMigrationMode.NONE -> true
            }

            if (ok) {
                processed++
            } else {
                failed++
            }
        }

        if (mode == FolderMigrationMode.MOVE && scope is FolderMigrationScope.RecursiveWorkspace) {
            cleanupEmptyDirectories(srcCanonical, dstCanonical, scope.excludedTopLevelDirs)
        }

        onProgress?.invoke(total, total, "")
        return FolderMigrationResult(
            mode = mode,
            processedCount = processed,
            skippedCount = skipped,
            failedCount = failed
        )
    }

    private fun collectCandidates(
        sourceDir: File,
        targetDir: File?,
        scope: FolderMigrationScope
    ): List<CandidateFile> {
        if (!sourceDir.isDirectory) return emptyList()
        val srcCanonical = canonicalOf(sourceDir) ?: return emptyList()
        val dstCanonical = targetDir?.let { canonicalOf(it) }
        if (dstCanonical != null && srcCanonical.path == dstCanonical.path) {
            return emptyList()
        }

        val srcPrefix = dirPrefix(srcCanonical.path)
        val dstPrefix = dstCanonical?.let { dirPrefix(it.path) }

        return when (scope) {
            is FolderMigrationScope.DirectFiles -> {
                val allowedExts = scope.extensions?.map { it.lowercase(Locale.US) }?.toSet()
                srcCanonical.listFiles()
                    .orEmpty()
                    .filter { file ->
                        if (isSymlink(file) || !file.isFile) return@filter false
                        if (allowedExts != null && file.extension.lowercase(Locale.US) !in allowedExts) {
                            return@filter false
                        }
                        val canon = canonicalOf(file) ?: return@filter false
                        canon.path.startsWith(srcPrefix)
                    }
                    .map { file ->
                        CandidateFile(
                            sourceFile = file,
                            relativePath = file.name,
                            sizeBytes = file.length().coerceAtLeast(0L)
                        )
                    }
            }

            is FolderMigrationScope.RecursiveWorkspace -> {
                val excluded = scope.excludedTopLevelDirs
                val results = mutableListOf<CandidateFile>()

                fun walk(dir: File, isTopLevel: Boolean) {
                    val entries = dir.listFiles() ?: return
                    for (entry in entries) {
                        if (isSymlink(entry)) continue
                        if (isTopLevel && entry.isDirectory && entry.name in excluded) continue

                        val entryCanonical = canonicalOf(entry) ?: continue
                        if (!entryCanonical.path.startsWith(srcPrefix)) continue

                        // Guard against descending into targetDir when targetDir is nested inside sourceDir
                        if (dstCanonical != null && dstPrefix != null &&
                            (entryCanonical.path == dstCanonical.path || entryCanonical.path.startsWith(dstPrefix))
                        ) {
                            continue
                        }

                        if (entry.isDirectory) {
                            walk(entry, isTopLevel = false)
                        } else if (entry.isFile) {
                            val rel = entryCanonical.relativeTo(srcCanonical).path
                            results.add(
                                CandidateFile(
                                    sourceFile = entry,
                                    relativePath = rel,
                                    sizeBytes = entry.length().coerceAtLeast(0L)
                                )
                            )
                        }
                    }
                }

                walk(srcCanonical, isTopLevel = true)
                results
            }
        }
    }

    private fun copyFileVerified(src: File, dst: File, overwrite: Boolean): Boolean {
        return try {
            src.copyTo(dst, overwrite = overwrite)
            val ok = dst.exists() && dst.length() == src.length()
            if (!ok) {
                dst.delete()
            }
            ok
        } catch (_: Exception) {
            if (!overwrite && dst.exists() && dst.length() != src.length()) {
                dst.delete()
            }
            false
        }
    }

    private fun moveFileVerified(src: File, dst: File, overwrite: Boolean): Boolean {
        if (overwrite && dst.exists()) {
            // Preserve rollback safety by falling through to copy+verify+delete when overwriting
        } else {
            val renamed = try {
                src.renameTo(dst)
            } catch (_: Exception) {
                false
            }
            if (renamed) return true
        }

        // Fallback for cross-filesystem move: copy, verify byte length, then delete source
        return try {
            src.copyTo(dst, overwrite = overwrite)
            if (dst.exists() && dst.length() == src.length()) {
                src.delete()
            } else {
                dst.delete()
                false
            }
        } catch (_: Exception) {
            if (!overwrite && dst.exists() && dst.length() != src.length()) {
                dst.delete()
            }
            false
        }
    }

    /**
     * Removes now-empty subdirectories left behind inside [sourceDir] after a recursive move,
     * never deleting [sourceDir] itself, excluded top-level folders, or [targetDir].
     */
    private fun cleanupEmptyDirectories(
        sourceDir: File,
        targetDir: File,
        excludedTopLevelDirs: Set<String>
    ) {
        val targetPrefix = dirPrefix(targetDir.path)

        fun clean(dir: File, isTopLevel: Boolean) {
            val entries = dir.listFiles() ?: return
            for (entry in entries) {
                if (isSymlink(entry) || !entry.isDirectory) continue
                if (isTopLevel && entry.name in excludedTopLevelDirs) continue
                val canon = canonicalOf(entry) ?: continue
                if (canon.path == targetDir.path || canon.path.startsWith(targetPrefix)) continue
                clean(entry, isTopLevel = false)
                if (entry.list()?.isEmpty() == true) {
                    entry.delete()
                }
            }
        }

        clean(sourceDir, isTopLevel = true)
    }

    private fun isSymlink(file: File): Boolean = try {
        Files.isSymbolicLink(file.toPath())
    } catch (_: Exception) {
        false
    }

    private fun canonicalOf(file: File): File? = try {
        file.canonicalFile
    } catch (_: Exception) {
        null
    }

    private fun dirPrefix(path: String): String =
        if (path.endsWith(File.separator)) path else path + File.separator
}
