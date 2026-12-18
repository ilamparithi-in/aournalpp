package dev.ilamparithi.aournalpp.runtime

import android.content.Context
import java.io.File

/**
 * Multi-process safe tracker for open note documents across the active canvas session.
 * Inspects [ActiveSessionTracker] and [ActiveWorkspaceTracker] to determine whether
 * a specific note file is currently open in any window of the active session.
 */
object ActiveNotesTracker {

    data class ActiveNoteMatch(
        val windowId: String?,
        val title: String,
        val filePath: String?
    )

    private val GENERIC_TITLES = setOf(
        "New Note",
        "Unsaved Document",
        "Untitled",
        "Untitled Note",
        "Xournal++"
    )

    fun isGenericTitle(title: String): Boolean {
        val trimmed = title.trim()
        if (trimmed.isBlank()) return true
        return GENERIC_TITLES.any { it.equals(trimmed, ignoreCase = true) }
    }

    fun cleanDisplayTitle(raw: String): String {
        return ProcessSupervisor.cleanNoteTitle(raw)
            .removeSuffix(".xopp")
            .removeSuffix(".pdf")
            .removeSuffix(".xoj")
            .trim()
    }

    /**
     * Checks whether the given note file is already open in the currently active canvas session.
     * Returns an [ActiveNoteMatch] containing the window ID (if known) and title if open, or null.
     */
    fun findActiveNote(context: Context, file: File): ActiveNoteMatch? {
        val env = LinuxEnvironment(context)
        return findActiveNote(env.tmpDir, file)
    }

    /**
     * Checks whether the given note file is already open in the currently active canvas session
     * using the specified base directory (typically `env.tmpDir`).
     */
    fun findActiveNote(baseDir: File, file: File): ActiveNoteMatch? {
        if (!ActiveSessionTracker.isSessionActive(baseDir)) {
            return null
        }

        val targetCanonical = try { file.canonicalPath } catch (_: Exception) { file.absolutePath }
        val targetAbsolute = file.absolutePath
        val targetName = file.name
        val targetNameNoExt = file.nameWithoutExtension

        // 1. Check workspace state for detailed multi-window records
        val workspaceState = ActiveWorkspaceTracker.getWorkspaceState(baseDir)
        if (workspaceState != null && workspaceState.windows.isNotEmpty()) {
            for ((winId, winTitle, winCleanTitle, winFilePath) in workspaceState.windows) {
                // Match by resolved filePath if available
                if (!winFilePath.isNullOrBlank()) {
                    val winCanonical = try { File(winFilePath).canonicalPath } catch (_: Exception) { winFilePath }
                    if (winCanonical.equals(targetCanonical, ignoreCase = true) ||
                        winFilePath.equals(targetAbsolute, ignoreCase = true)) {
                        return ActiveNoteMatch(
                            windowId = winId,
                            title = winCleanTitle.ifBlank { winTitle },
                            filePath = winFilePath
                        )
                    }
                }

                // Match by clean title against file name (with or without extension)
                val clean = cleanDisplayTitle(winCleanTitle)
                if (clean.isNotBlank() && !isGenericTitle(clean)) {
                    if (clean.equals(targetNameNoExt, ignoreCase = true) ||
                        clean.equals(targetName, ignoreCase = true)) {
                        return ActiveNoteMatch(
                            windowId = winId,
                            title = clean,
                            filePath = winFilePath ?: targetAbsolute
                        )
                    }
                }

                // Match sanitized raw title
                val sanitized = ProcessSupervisor.sanitizeWindowTitle(winTitle).trim()
                if (sanitized.isNotBlank() && !isGenericTitle(sanitized)) {
                    val cleanSanitized = cleanDisplayTitle(sanitized)
                    if (cleanSanitized.equals(targetNameNoExt, ignoreCase = true) ||
                        cleanSanitized.equals(targetName, ignoreCase = true) ||
                        sanitized.equals(targetName, ignoreCase = true)) {
                        return ActiveNoteMatch(
                            windowId = winId,
                            title = cleanSanitized.ifBlank { sanitized },
                            filePath = winFilePath ?: targetAbsolute
                        )
                    }
                }
            }
        }

        // 2. Fallback check active session info (e.g. single-window session before workspace state synced)
        val sessionInfo = ActiveSessionTracker.getActiveSession(baseDir)
        if (sessionInfo != null && sessionInfo.isRunning) {
            if (!sessionInfo.activeNotePath.isNullOrBlank()) {
                val sessionCanonical = try { File(sessionInfo.activeNotePath).canonicalPath } catch (_: Exception) { sessionInfo.activeNotePath }
                if (sessionCanonical.equals(targetCanonical, ignoreCase = true) ||
                    sessionInfo.activeNotePath.equals(targetAbsolute, ignoreCase = true)) {
                    return ActiveNoteMatch(
                        windowId = null,
                        title = sessionInfo.documentTitle ?: targetNameNoExt,
                        filePath = sessionInfo.activeNotePath
                    )
                }
            }

            if (!sessionInfo.documentTitle.isNullOrBlank()) {
                val docTitle = sessionInfo.documentTitle.trim()
                val cleanDocTitle = cleanDisplayTitle(docTitle)
                if (cleanDocTitle.isNotBlank() && !isGenericTitle(cleanDocTitle)) {
                    if (cleanDocTitle.equals(targetNameNoExt, ignoreCase = true) ||
                        cleanDocTitle.equals(targetName, ignoreCase = true) ||
                        docTitle.equals(targetName, ignoreCase = true)) {
                        return ActiveNoteMatch(
                            windowId = null,
                            title = cleanDocTitle,
                            filePath = targetAbsolute
                        )
                    }
                }
            }
        }

        return null
    }

    /**
     * Checks if a note file is open in the active session.
     */
    fun isNoteOpen(context: Context, file: File): Boolean {
        return findActiveNote(context, file) != null
    }

    /**
     * Checks if a note file is open in the active session given the base directory.
     */
    fun isNoteOpen(baseDir: File, file: File): Boolean {
        return findActiveNote(baseDir, file) != null
    }

    /**
     * Checks whether any note inside [folder] is currently open in the active canvas session.
     */
    fun findActiveNoteInFolder(context: Context, folder: File): ActiveNoteMatch? {
        val env = LinuxEnvironment(context)
        return findActiveNoteInFolder(env.tmpDir, folder)
    }

    /**
     * Checks whether any note inside [folder] is currently open in the active canvas session
     * using the specified [baseDir] (typically `env.tmpDir`).
     */
    fun findActiveNoteInFolder(baseDir: File, folder: File): ActiveNoteMatch? {
        if (!ActiveSessionTracker.isSessionActive(baseDir)) {
            return null
        }

        val folderCanonical = try { folder.canonicalPath } catch (_: Exception) { folder.absolutePath }
        val folderPrefix = if (folderCanonical.endsWith(File.separator)) {
            folderCanonical
        } else {
            "$folderCanonical${File.separator}"
        }

        fun isInsideFolder(path: String?): Boolean {
            if (path.isNullOrBlank()) return false
            val pCanonical = try { File(path).canonicalPath } catch (_: Exception) { path }
            return pCanonical.equals(folderCanonical, ignoreCase = true) ||
                pCanonical.startsWith(folderPrefix, ignoreCase = true)
        }

        val workspaceState = ActiveWorkspaceTracker.getWorkspaceState(baseDir)
        if (workspaceState != null && workspaceState.windows.isNotEmpty()) {
            for ((winId, winTitle, winCleanTitle, winFilePath) in workspaceState.windows) {
                if (isInsideFolder(winFilePath)) {
                    return ActiveNoteMatch(
                        windowId = winId,
                        title = winCleanTitle.ifBlank { winTitle },
                        filePath = winFilePath
                    )
                }
            }
        }

        val sessionInfo = ActiveSessionTracker.getActiveSession(baseDir)
        if (sessionInfo != null && sessionInfo.isRunning && isInsideFolder(sessionInfo.activeNotePath)) {
            val activePath = sessionInfo.activeNotePath!!
            return ActiveNoteMatch(
                windowId = null,
                title = sessionInfo.documentTitle ?: File(activePath).nameWithoutExtension,
                filePath = activePath
            )
        }

        return null
    }

    /**
     * Returns the first open note (and its [ActiveNoteMatch]) among [files] and [folders], or null.
     */
    fun findFirstActiveNote(
        context: Context,
        files: List<File>,
        folders: List<File> = emptyList()
    ): Pair<File, ActiveNoteMatch>? {
        val env = LinuxEnvironment(context)
        return findFirstActiveNote(env.tmpDir, files, folders)
    }

    /**
     * Returns the first open note (and its [ActiveNoteMatch]) among [files] and [folders]
     * using the specified [baseDir], or null.
     */
    fun findFirstActiveNote(
        baseDir: File,
        files: List<File>,
        folders: List<File> = emptyList()
    ): Pair<File, ActiveNoteMatch>? {
        for (file in files) {
            val match = findActiveNote(baseDir, file)
            if (match != null) {
                return file to match
            }
        }
        for (folder in folders) {
            val match = findActiveNoteInFolder(baseDir, folder)
            if (match != null) {
                val targetFile = match.filePath?.let { File(it) } ?: folder
                return targetFile to match
            }
        }
        return null
    }
}
