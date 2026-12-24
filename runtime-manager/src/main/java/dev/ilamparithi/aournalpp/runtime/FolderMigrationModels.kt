package dev.ilamparithi.aournalpp.runtime

/**
 * Action to take on existing files when switching a managed folder (e.g. Notes Home or Audio).
 */
enum class FolderMigrationMode {
    MOVE,
    COPY,
    NONE
}

/**
 * Summary of eligible files discovered inside a source folder prior to migration.
 */
data class FolderMigrationStats(
    val fileCount: Int,
    val totalBytes: Long
)

/**
 * Result of executing a [FolderMigrator.migrate] operation.
 */
data class FolderMigrationResult(
    val mode: FolderMigrationMode,
    val processedCount: Int,
    val skippedCount: Int,
    val failedCount: Int
)

/**
 * Defines which files inside a source directory participate in a folder migration.
 */
sealed interface FolderMigrationScope {
    /**
     * Only direct child files inside the source directory (optionally filtered by lowercase
     * extensions). Used for dedicated single-level folders like Audio recordings.
     */
    data class DirectFiles(val extensions: Set<String>? = null) : FolderMigrationScope

    /**
     * All files recursively within the source directory, preserving relative folder structure.
     * Excludes top-level directories listed in [excludedTopLevelDirs] (for example `.config`,
     * which is owned by [NotesHomeConfigManager]).
     */
    data class RecursiveWorkspace(
        val excludedTopLevelDirs: Set<String> = setOf(".config")
    ) : FolderMigrationScope
}
