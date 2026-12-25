package dev.ilamparithi.aournalpp.ui.canvas

import dev.ilamparithi.aournalpp.runtime.ProcessSupervisor
import java.io.File

/**
 * Pure helper for mapping an active X11 document window in `:canvas` back to its note file
 * so the correct folder color (including ancestor inheritance) can be applied to toolbar chrome.
 */
object CanvasFolderColorResolver {

    /**
     * Returns true when [rawTitle] represents an unsaved buffer, Xournal++ shell title,
     * or dialog window rather than a saved note file.
     */
    fun isUntitledOrDialogTitle(rawTitle: String?): Boolean {
        if (rawTitle.isNullOrBlank()) return true
        val clean = ProcessSupervisor.cleanNoteTitle(rawTitle)
        return clean.isBlank() ||
            ProcessSupervisor.isIgnoredTitle(clean) ||
            clean.equals("Xournal++", ignoreCase = true) ||
            clean.equals("New Note", ignoreCase = true) ||
            clean.equals("Unsaved Document", ignoreCase = true) ||
            clean.equals("Untitled", ignoreCase = true) ||
            clean.equals("Preferences", ignoreCase = true)
    }

    /**
     * Checks whether [file] matches the cleaned X11 window title by filename or stem.
     */
    fun fileMatchesTitle(file: File, cleanTitle: String): Boolean {
        val normalized = cleanTitle.trim()
        if (normalized.isEmpty()) return false
        return file.name.equals(normalized, ignoreCase = true) ||
            file.nameWithoutExtension.equals(normalized, ignoreCase = true)
    }

    /**
     * Checks canonical containment strictly inside [notesDir] (SEC-03).
     */
    fun isWithinNotesRoot(file: File, notesDir: File): Boolean {
        val rootCanonical = try { notesDir.canonicalPath } catch (_: Exception) { return false }
        val fileCanonical = try { file.canonicalPath } catch (_: Exception) { return false }
        return fileCanonical.startsWith("$rootCanonical${File.separator}")
    }

    /**
     * Resolves the note [File] corresponding to the given X11 window, preferring exact
     * tracked/launch paths over filename scanning to avoid collisions between identically
     * named notes in different folders.
     *
     * Must be called off the main thread when [fallbackResolver] may traverse disk.
     */
    fun resolveWindowNoteFile(
        windowId: String?,
        windowTitle: String?,
        trackedWindowPaths: Map<String, String>,
        launchTargetPath: String?,
        notesDir: File,
        fallbackResolver: (File, String) -> File? = ProcessSupervisor::resolveNoteFile
    ): File? {
        if (isUntitledOrDialogTitle(windowTitle)) return null
        val cleanTitle = ProcessSupervisor.cleanNoteTitle(windowTitle!!)

        // 1. Exact path previously associated with this X11 window ID
        if (!windowId.isNullOrBlank()) {
            val trackedPath = trackedWindowPaths[windowId]
            if (!trackedPath.isNullOrBlank()) {
                val trackedFile = File(trackedPath)
                if (trackedFile.isFile &&
                    isWithinNotesRoot(trackedFile, notesDir) &&
                    fileMatchesTitle(trackedFile, cleanTitle)
                ) {
                    return trackedFile
                }
            }
        }

        // 2. Launch target path passed via Intent extra
        if (!launchTargetPath.isNullOrBlank()) {
            val targetFile = File(launchTargetPath)
            if (targetFile.isFile &&
                isWithinNotesRoot(targetFile, notesDir) &&
                fileMatchesTitle(targetFile, cleanTitle)
            ) {
                return targetFile
            }
        }

        // 3. Fallback filename/stem lookup strictly within notesDir
        val resolved = fallbackResolver(notesDir, windowTitle) ?: return null
        return resolved.takeIf { it.isFile && isWithinNotesRoot(it, notesDir) }
    }
}
