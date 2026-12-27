package dev.ilamparithi.aournalpp.data

import dev.ilamparithi.aournalpp.model.NoteDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Receipt returned after moving notes or items into the Trash bin.
 */
data class TrashReceipt(
    val movedCount: Int,
    val trashFileNames: List<String>
)

/**
 * Dedicated repository for managing the application's Trash bin (.Trash),
 * handling item lifecycle, manifest tracking (.trash_manifest.json), restoration,
 * and permanent deletion.
 */
class TrashRepository(
    private val notesDirectoryProvider: () -> File,
    private val findAssociatedFiles: (File) -> List<File> = { emptyList() },
    private val onRemoveOpenedNoteHistory: (String) -> Unit = {},
    private val onInvalidateCaches: () -> Unit = {},
    private val isOpenableFile: (File) -> Boolean = { true },
    private val isEmptyNoteCheck: (File) -> Boolean = {
        XoppEmptyNoteDetector.isFileEmpty(it, checkAutosave = false)
    }
) {
    companion object {
        const val TRASH_DIR_NAME = ".Trash"
        const val TRASH_MANIFEST_FILE = ".trash_manifest.json"
        val TRASH_AUDIO_EXTENSIONS = setOf("ogg")
        private val manifestLock = Any()

        private val WINDOWS_DRIVE_PREFIX_REGEX = Regex("^[a-zA-Z]:(/|$)")

        /**
         * Canonical bounds check ensuring [subPath] stays strictly inside [baseDir] (ADR 0019 SEC-03).
         * Rejects empty/whitespace paths, null bytes, leading slashes, Windows drive-letter
         * absolute paths, `.`, `..` traversal, and escaping symlinks.
         */
        fun resolveSafeChild(baseDir: File, subPath: String): File {
            if (subPath.contains('\u0000')) {
                throw SecurityException("Null byte detected in subpath")
            }
            val normalized = subPath.trim().replace('\\', '/')
            if (normalized.isEmpty()) {
                throw SecurityException("Empty subpath provided")
            }
            if (normalized.startsWith("/") || WINDOWS_DRIVE_PREFIX_REGEX.containsMatchIn(normalized)) {
                throw SecurityException("Absolute path rejected: $subPath")
            }
            val cleaned = normalized.trimEnd('/')
            if (cleaned.isEmpty()) {
                throw SecurityException("Empty subpath provided")
            }
            val canonicalBase = baseDir.canonicalFile
            val candidate = try {
                File(canonicalBase, cleaned).canonicalFile
            } catch (e: java.io.IOException) {
                throw SecurityException("Invalid subpath: $subPath", e)
            }
            val basePrefix = canonicalBase.path.trimEnd(File.separatorChar) + File.separatorChar
            if (!candidate.path.startsWith(basePrefix)) {
                throw SecurityException("Path traversal detected: $subPath escapes ${canonicalBase.path}")
            }
            return candidate
        }

        /**
         * Resolves a restore destination strictly within [notesDir], rejecting tampered manifest paths.
         */
        fun resolveSafeRestoreDestination(
            notesDir: File,
            originalPath: String?,
            fallbackName: String
        ): File {
            val canonicalNotes = notesDir.canonicalFile
            val basePrefix = canonicalNotes.path.trimEnd(File.separatorChar) + File.separatorChar
            if (!originalPath.isNullOrBlank()) {
                val candidate = File(originalPath).canonicalFile
                if (!candidate.path.startsWith(basePrefix)) {
                    throw SecurityException("Restore target escapes notes directory: $originalPath")
                }
                return candidate
            }
            return resolveSafeChild(canonicalNotes, fallbackName)
        }

        private val TIMESTAMP_PREFIX_REGEX = Regex("^\\d{10,}_")

        /**
         * Resolves the original display filename for a trashed entry, preferring the manifest's
         * `originalPath` (preserves names on collision suffixes like `<ts>_1_note.xopp`).
         */
        internal fun resolveDisplayName(trashEntryName: String, originalPath: String?): String {
            if (!originalPath.isNullOrBlank()) {
                val manifestName = File(originalPath).name
                if (manifestName.isNotBlank()) return manifestName
            }
            return trashEntryName.replaceFirst(TIMESTAMP_PREFIX_REGEX, "").ifBlank {
                trashEntryName.substringAfter("_")
            }
        }

        /**
         * Allocates a unique trash entry name inside [trashDir] so batch moves with matching
         * basenames never overwrite one another.
         */
        fun uniqueTrashName(trashDir: File, originalName: String, baseTimestamp: Long): String {
            val safeName = File(originalName).name.ifBlank { "item" }
            var candidate = "${baseTimestamp}_$safeName"
            var counter = 1
            while (File(trashDir, candidate).exists()) {
                candidate = "${baseTimestamp}_${counter}_$safeName"
                counter++
            }
            return candidate
        }

        /**
         * Moves [source] to [destination] without risking permanent data loss:
         * tries atomic rename first, then falls back to copy-verify-delete across filesystems.
         * Never deletes [source] unless [destination] exists with matching byte length.
         */
        fun moveFilePreservingData(source: File, destination: File): Boolean {
            if (!source.exists()) return false
            if (destination.exists()) return false
            destination.parentFile?.mkdirs()

            if (source.renameTo(destination)) {
                return true
            }

            if (source.isDirectory) {
                return false
            }

            val expectedBytes = source.length()
            val expectedMtime = source.lastModified()
            return try {
                source.inputStream().use { input ->
                    destination.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                if (destination.exists() && destination.length() == expectedBytes) {
                    if (expectedMtime > 0L) {
                        try { destination.setLastModified(expectedMtime) } catch (_: Exception) {}
                    }
                    source.delete()
                    true
                } else {
                    destination.delete()
                    false
                }
            } catch (_: Exception) {
                if (destination.exists()) {
                    destination.delete()
                }
                false
            }
        }

        private fun writeManifestAtomic(manifestFile: File, manifest: JSONObject) {
            val tempFile = File(manifestFile.parentFile, "${manifestFile.name}.tmp")
            tempFile.writeText(manifest.toString(2))
            if (!tempFile.renameTo(manifestFile)) {
                tempFile.copyTo(manifestFile, overwrite = true)
                tempFile.delete()
            }
        }

        /**
         * Moves a single file into `<notesDir>/.Trash` and records it in `.trash_manifest.json`.
         * Used by cloud sync deletion paths so trashed items are visible and restorable in Trash UI.
         */
        fun moveFileToTrashSafe(notesDir: File, source: File): Result<File> = runCatching {
            if (!source.exists()) {
                error("Source file does not exist: ${source.absolutePath}")
            }
            val trashDir = File(notesDir, TRASH_DIR_NAME).apply {
                if (!exists()) mkdirs()
            }
            val manifestFile = File(trashDir, TRASH_MANIFEST_FILE)
            val originalMtime = source.lastModified()
            synchronized(manifestLock) {
                val manifest = if (manifestFile.exists()) {
                    try { JSONObject(manifestFile.readText()) } catch (_: Exception) { JSONObject() }
                } else {
                    JSONObject()
                }
                val trashName = uniqueTrashName(trashDir, source.name, System.currentTimeMillis())
                val dest = resolveSafeChild(trashDir, trashName)
                if (!moveFilePreservingData(source, dest)) {
                    error("Failed to move file safely to Trash: ${source.name}")
                }
                val metaObj = JSONObject().apply {
                    put("path", source.absolutePath)
                    put("lastModified", originalMtime)
                }
                manifest.put(trashName, metaObj)
                writeManifestAtomic(manifestFile, manifest)
                dest
            }
        }
    }

    fun getTrashDirectory(): File = File(notesDirectoryProvider(), TRASH_DIR_NAME).apply {
        if (!exists()) mkdirs()
    }

    private fun readManifest(manifestFile: File): JSONObject = synchronized(manifestLock) {
        if (manifestFile.exists()) {
            try {
                JSONObject(manifestFile.readText())
            } catch (_: Exception) {
                JSONObject()
            }
        } else {
            JSONObject()
        }
    }

    private fun extractManifestEntry(manifest: JSONObject, key: String): Pair<String?, Long?> {
        if (!manifest.has(key)) return Pair(null, null)
        val obj = manifest.optJSONObject(key)
        if (obj != null) {
            val path = obj.optString("path").takeIf { it.isNotBlank() }
            val mtime = obj.optLong("lastModified", 0L).takeIf { it > 0L }
            return Pair(path, mtime)
        }
        val plainStr = manifest.optString(key).takeIf { it.isNotBlank() }
        return Pair(plainStr, null)
    }

    suspend fun moveToTrash(notes: List<NoteDocument>): Result<TrashReceipt> = withContext(Dispatchers.IO) {
        runCatching {
            val trashDir = getTrashDirectory()
            val manifestFile = File(trashDir, TRASH_MANIFEST_FILE)
            val manifest = readManifest(manifestFile)

            var movedCount = 0
            val timestamp = System.currentTimeMillis()
            val trashFileNames = mutableListOf<String>()

            for ((file) in notes) {
                if (!file.exists()) continue
                val originalMtime = file.lastModified()
                val trashFileName = uniqueTrashName(trashDir, file.name, timestamp)
                val targetTrashFile = resolveSafeChild(trashDir, trashFileName)
                val srcAssociated = findAssociatedFiles(file)

                if (moveFilePreservingData(file, targetTrashFile)) {
                    val metaObj = JSONObject().apply {
                        put("path", file.absolutePath)
                        put("lastModified", originalMtime)
                    }
                    manifest.put(trashFileName, metaObj)
                    onRemoveOpenedNoteHistory(file.absolutePath)
                    movedCount++
                    trashFileNames.add(trashFileName)

                    // Move all associated autosave and backup files to Trash
                    for (assoc in srcAssociated) {
                        if (assoc.exists()) {
                            val assocMtime = assoc.lastModified()
                            val autoTrashName = uniqueTrashName(trashDir, assoc.name, timestamp)
                            val autoTrashFile = resolveSafeChild(trashDir, autoTrashName)
                            if (moveFilePreservingData(assoc, autoTrashFile)) {
                                val assocObj = JSONObject().apply {
                                    put("path", assoc.absolutePath)
                                    put("lastModified", assocMtime)
                                }
                                manifest.put(autoTrashName, assocObj)
                                trashFileNames.add(autoTrashName)
                            }
                        }
                    }
                }
            }

            writeManifestAtomic(manifestFile, manifest)
            TrashReceipt(movedCount, trashFileNames).also { onInvalidateCaches() }
        }
    }

    suspend fun moveFolderToTrash(folder: File): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val trashDir = getTrashDirectory()
            val manifestFile = File(trashDir, TRASH_MANIFEST_FILE)
            val manifest = readManifest(manifestFile)

            val timestamp = System.currentTimeMillis()
            val folderMtime = folder.lastModified()
            val trashFolderName = uniqueTrashName(trashDir, folder.name, timestamp)
            val targetTrashFolder = resolveSafeChild(trashDir, trashFolderName)

            if (folder.renameTo(targetTrashFolder)) {
                val folderObj = JSONObject().apply {
                    put("path", folder.absolutePath)
                    put("lastModified", folderMtime)
                }
                manifest.put(trashFolderName, folderObj)
                writeManifestAtomic(manifestFile, manifest)
                onInvalidateCaches()
                trashFolderName
            } else {
                error("Failed to move folder to trash")
            }
        }
    }

    suspend fun restoreTrashItems(trashFileNames: List<String>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val trashDir = getTrashDirectory()
            val manifestFile = File(trashDir, TRASH_MANIFEST_FILE)
            val manifest = readManifest(manifestFile)

            var count = 0
            for (name in trashFileNames) {
                val trashFile = resolveSafeChild(trashDir, name)
                if (!trashFile.exists()) continue
                val (originalPath, savedMtime) = extractManifestEntry(manifest, name)
                val destFile = resolveSafeRestoreDestination(
                    notesDirectoryProvider(),
                    originalPath,
                    resolveDisplayName(name, originalPath)
                )
                val mtimeToRestore = savedMtime ?: trashFile.lastModified()
                destFile.parentFile?.mkdirs()
                if (moveFilePreservingData(trashFile, destFile)) {
                    if (mtimeToRestore > 0L) {
                        try { destFile.setLastModified(mtimeToRestore) } catch (_: Exception) {}
                    }
                    manifest.remove(name)
                    count++
                }
            }
            writeManifestAtomic(manifestFile, manifest)
            count.also { onInvalidateCaches() }
        }
    }

    suspend fun restoreFolderFromTrash(trashFolderName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val trashDir = getTrashDirectory()
            val manifestFile = File(trashDir, TRASH_MANIFEST_FILE)
            val manifest = readManifest(manifestFile)

            val (originalPath, savedMtime) = extractManifestEntry(manifest, trashFolderName)
            val targetTrashFolder = resolveSafeChild(trashDir, trashFolderName)
            if (!targetTrashFolder.exists()) error("Trash folder does not exist")

            val destDir = resolveSafeRestoreDestination(
                notesDirectoryProvider(),
                originalPath,
                resolveDisplayName(trashFolderName, originalPath)
            )
            val mtimeToRestore = savedMtime ?: targetTrashFolder.lastModified()

            destDir.parentFile?.mkdirs()
            if (targetTrashFolder.renameTo(destDir)) {
                if (mtimeToRestore > 0L) {
                    try { destDir.setLastModified(mtimeToRestore) } catch (_: Exception) {}
                }
                manifest.remove(trashFolderName)
                writeManifestAtomic(manifestFile, manifest)
                onInvalidateCaches()
                destDir
            } else {
                error("Failed to restore folder from trash")
            }
        }
    }

    suspend fun scanTrash(): List<NoteDocument> = withContext(Dispatchers.IO) {
        val trashDir = getTrashDirectory()
        val allFiles = trashDir.listFiles() ?: return@withContext emptyList()
        val manifest = readManifest(File(trashDir, TRASH_MANIFEST_FILE))
        val trashedAutosavePaths = buildSet {
            val keys = manifest.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val (origPath, _) = extractManifestEntry(manifest, key)
                if (!origPath.isNullOrBlank() && File(trashDir, key).isFile) {
                    val origName = File(origPath).name
                    if (XoppEmptyNoteDetector.isHiddenOrBackupName(origName)) {
                        add(origPath)
                    }
                }
            }
        }
        val nowMs = System.currentTimeMillis()
        allFiles.filter { it.isFile && (isOpenableFile(it) || it.extension.lowercase() in TRASH_AUDIO_EXTENSIONS) }
            .map { file ->
                val isAudio = file.extension.lowercase() in TRASH_AUDIO_EXTENSIONS
                val (originalPath, _) = extractManifestEntry(manifest, file.name)
                val lastModMs = file.lastModified()
                val sizeBytes = file.length()
                val lastModFormatted = if (lastModMs > 0L) dev.ilamparithi.aournalpp.utils.FormatUtils.formatDateTimeMedium(lastModMs) else ""
                val sizeFormatted = if (sizeBytes > 0L) dev.ilamparithi.aournalpp.utils.FormatUtils.formatFileSize(sizeBytes) else ""
                val fuzzyFormatted = if (lastModMs > 0L) NoteDocument.formatFuzzyTime(lastModMs, lastModFormatted, nowMs) else ""
                val hasTrashedAutosave = !isAudio && !originalPath.isNullOrBlank() && run {
                    val origFile = File(originalPath)
                    val parent = origFile.parent ?: return@run false
                    val base = origFile.nameWithoutExtension
                    val ext = origFile.extension
                    listOf(
                        "$parent/.${origFile.name}.autosave.$ext",
                        "$parent/.$base.autosave.$ext",
                        "$parent/.${origFile.name}~",
                        "$parent/${origFile.name}~",
                        "$parent/.$base.$ext~"
                    ).any { it in trashedAutosavePaths }
                }
                val isEmpty = !isAudio && !hasTrashedAutosave && isEmptyNoteCheck(file)
                NoteDocument(
                    file = file,
                    title = resolveDisplayName(file.name, originalPath),
                    path = file.absolutePath,
                    lastModifiedMs = lastModMs,
                    sizeBytes = sizeBytes,
                    autosaveInfo = null,
                    folder = "Trash",
                    isEmpty = isEmpty,
                    explicitLastModifiedFormatted = lastModFormatted,
                    explicitSizeFormatted = sizeFormatted,
                    explicitFuzzyLastModified = fuzzyFormatted
                )
            }.sortedByDescending { it.lastModifiedMs }
    }

    suspend fun findTrashedNoteForRestore(note: NoteDocument): NoteDocument? = withContext(Dispatchers.IO) {
        val trashed = scanTrash()
        if (trashed.isEmpty()) return@withContext null
        val manifest = readManifest(File(getTrashDirectory(), TRASH_MANIFEST_FILE))
        val targetCanonical = runCatching { File(note.path).canonicalPath }.getOrDefault(note.path)
        trashed.firstOrNull { item ->
            val (origPath, _) = extractManifestEntry(manifest, item.file.name)
            origPath != null && runCatching { File(origPath).canonicalPath }.getOrDefault(origPath) == targetCanonical
        } ?: trashed.firstOrNull { it.title == note.title }
    }

    suspend fun restoreFromTrash(note: NoteDocument): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val trashDir = getTrashDirectory()
            val manifestFile = File(trashDir, TRASH_MANIFEST_FILE)
            val manifest = readManifest(manifestFile)

            val (originalPath, savedMtime) = extractManifestEntry(manifest, note.file.name)
            val safeTrashFile = resolveSafeChild(trashDir, note.file.name)
            val destFile = resolveSafeRestoreDestination(
                notesDirectoryProvider(),
                originalPath,
                note.title
            )
            val mtimeToRestore = savedMtime ?: safeTrashFile.lastModified()

            destFile.parentFile?.mkdirs()
            if (moveFilePreservingData(safeTrashFile, destFile)) {
                if (mtimeToRestore > 0L) {
                    try { destFile.setLastModified(mtimeToRestore) } catch (_: Exception) {}
                }
                manifest.remove(note.file.name)
                writeManifestAtomic(manifestFile, manifest)
                onInvalidateCaches()
                destFile
            } else {
                error("Failed to restore ${note.title}")
            }
        }
    }

    suspend fun restoreMultipleFromTrash(notes: List<NoteDocument>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val trashDir = getTrashDirectory()
            val manifestFile = File(trashDir, TRASH_MANIFEST_FILE)
            val manifest = readManifest(manifestFile)

            var count = 0
            for ((file, title) in notes) {
                val (originalPath, savedMtime) = extractManifestEntry(manifest, file.name)
                val safeTrashFile = resolveSafeChild(trashDir, file.name)
                val destFile = resolveSafeRestoreDestination(
                    notesDirectoryProvider(),
                    originalPath,
                    title
                )
                val mtimeToRestore = savedMtime ?: safeTrashFile.lastModified()

                destFile.parentFile?.mkdirs()
                if (moveFilePreservingData(safeTrashFile, destFile)) {
                    if (mtimeToRestore > 0L) {
                        try { destFile.setLastModified(mtimeToRestore) } catch (_: Exception) {}
                    }
                    manifest.remove(file.name)
                    count++
                }
            }

            writeManifestAtomic(manifestFile, manifest)
            count.also { onInvalidateCaches() }
        }
    }

    suspend fun deletePermanently(notes: List<NoteDocument>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val trashDir = getTrashDirectory()
            val manifestFile = File(trashDir, TRASH_MANIFEST_FILE)
            val manifest = readManifest(manifestFile)

            var count = 0
            for ((file) in notes) {
                val safeTrashFile = resolveSafeChild(trashDir, file.name)
                if (safeTrashFile.deleteRecursively()) {
                    manifest.remove(safeTrashFile.name)
                    count++
                }
            }

            writeManifestAtomic(manifestFile, manifest)
            count.also { onInvalidateCaches() }
        }
    }

    suspend fun emptyTrash(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            synchronized(manifestLock) {
                val trashDir = getTrashDirectory()
                trashDir.listFiles()?.forEach { it.deleteRecursively() }
            }
            onInvalidateCaches()
        }
    }
}
