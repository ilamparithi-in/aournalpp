package dev.ilamparithi.aournalpp.runtime

import java.io.File

/**
 * Pure, platform-independent helpers for the AAudio bridge configuration,
 * Xournal++ `settings.xml` audio provisioning, socket path validation, and
 * foreground service microphone type policy (ADR 0018, ADR 0019, ADR 0023).
 */
object AudioBridgePolicy {
    const val DEFAULT_SAMPLE_RATE = "48000.0"
    const val DEFAULT_INPUT_CHANNELS = 1
    const val DEFAULT_OUTPUT_CHANNELS = 2
    const val DEFAULT_DEVICE_INDEX = "-1"
    const val SOCKET_DIR_NAME = "a_ipc"
    const val SOCKET_FILE_NAME = "a.sock"
    const val ACTIVE_NOTE_TAG_FILE_NAME = "active_note_rel.txt"
    const val MAX_UNIX_SOCKET_PATH_BYTES = 107

    private val GENERIC_UNTITLED_NAMES = setOf(
        "new note",
        "unsaved document",
        "untitled",
        "untitled note",
        "preferences",
        "xournal++"
    )

    /**
     * Computes a normalized forward-slash path of [noteFile] relative to [notesDir]
     * if [noteFile] resides strictly inside [notesDir], or `null` otherwise.
     */
    fun computeNotesRelativePath(notesDir: File, noteFile: File): String? {
        val baseCanonical = try { notesDir.canonicalFile } catch (_: Exception) { return null }
        val fileCanonical = try { noteFile.canonicalFile } catch (_: Exception) { return null }
        val basePath = baseCanonical.path
        val filePath = fileCanonical.path
        val prefix = if (basePath.endsWith(File.separator)) basePath else "$basePath${File.separator}"
        if (!filePath.startsWith(prefix)) return null
        val rel = filePath.removePrefix(prefix).replace(File.separatorChar, '/')
        return rel.takeIf { it.isNotBlank() }
    }

    /**
     * Strips dirty markers (`*`) and surrounding whitespace from a Xournal++ window title.
     */
    fun normalizeWindowTitle(rawTitle: String?): String? {
        val cleaned = rawTitle?.trim()?.removePrefix("*")?.removeSuffix("*")?.trim()
        if (cleaned.isNullOrBlank()) return null
        if (cleaned.lowercase() in GENERIC_UNTITLED_NAMES) return null
        return cleaned
    }

    /**
     * Resolves the active `.xopp` / `.xoj` path relative to [notesDir] for embedding as
     * Vorbis comments when Xournal++ creates a new `.ogg` recording via `sf_open` (ADR 0023).
     *
     * Resolution order:
     * 1. Exact match in [knownNotePaths] against [documentTitle].
     * 2. Unique matching file inside [notesDir] (skipping hidden/autosave/temp entries).
     * 3. `null` for untitled/unsaved windows or files outside [notesDir].
     */
    fun resolveActiveNoteTag(
        notesDir: File,
        knownNotePaths: Collection<String>,
        documentTitle: String?
    ): String? {
        val normalizedTitle = normalizeWindowTitle(documentTitle) ?: return null
        val candidates = candidateFileNames(normalizedTitle)

        // 1. Check known opened note paths first (zero disk scan)
        for (path in knownNotePaths) {
            if (path.isBlank()) continue
            val file = File(path)
            if (file.name.lowercase() in candidates) {
                computeNotesRelativePath(notesDir, file)?.let { return it }
            }
        }

        // 2. Fallback: look for a unique match in notesDir (bounded for large libraries)
        if (!notesDir.isDirectory) return null
        val matches = mutableListOf<String>()
        var visited = 0
        val maxVisited = 4000
        fun walk(dir: File, depth: Int) {
            if (depth > 8 || visited >= maxVisited || matches.size > 1) return
            val children = dir.listFiles() ?: return
            for (child in children) {
                if (visited >= maxVisited || matches.size > 1) return
                val name = child.name
                if (child.isDirectory) {
                    if (name == ".config" || name.startsWith(".")) continue
                    walk(child, depth + 1)
                } else {
                    visited++
                    if (name.endsWith(".autosave.xopp", ignoreCase = true) ||
                        name.endsWith(".xopp~", ignoreCase = true)
                    ) {
                        continue
                    }
                    if (name.lowercase() in candidates) {
                        computeNotesRelativePath(notesDir, child)?.let { matches.add(it) }
                    }
                }
            }
        }
        walk(notesDir, 0)
        return if (matches.size == 1) matches[0] else null
    }

    private fun candidateFileNames(title: String): Set<String> {
        val lower = title.lowercase()
        return if (lower.endsWith(".xopp") || lower.endsWith(".xoj")) {
            setOf(lower)
        } else {
            setOf(lower, "$lower.xopp", "$lower.xoj")
        }
    }

    /**
     * Clamps configured audio capture channels to mono (1) or stereo (2).
     */
    fun clampInputChannels(channels: Int): Int = if (channels == 2) 2 else DEFAULT_INPUT_CHANNELS

    /**
     * Determines whether `CanvasSessionService` should include
     * `FOREGROUND_SERVICE_TYPE_MICROPHONE` in its active foreground service type.
     */
    fun shouldEnableMicrophoneForegroundType(
        isRecording: Boolean,
        hasRecordAudioPermission: Boolean
    ): Boolean = isRecording && hasRecordAudioPermission

    /**
     * Resolves a Unix domain socket path strictly inside [baseDir] using canonical
     * bounds validation (SEC-03) and enforces the Linux `sun_path` length limit.
     *
     * @throws SecurityException if [socketFileName] escapes [baseDir].
     * @throws IllegalArgumentException if the resolved path exceeds `sun_path` limits.
     */
    fun resolveSafeAudioSocketFile(
        baseDir: File,
        socketFileName: String = SOCKET_FILE_NAME
    ): File {
        if (socketFileName.isBlank() || socketFileName.contains('/') || socketFileName.contains('\\')) {
            throw SecurityException("Invalid audio socket filename: $socketFileName")
        }
        val baseCanonical = baseDir.canonicalFile
        val candidateCanonical = File(baseCanonical, socketFileName).canonicalFile
        val basePath = baseCanonical.path
        val candidatePath = candidateCanonical.path
        val prefix = if (basePath.endsWith(File.separator)) basePath else "$basePath${File.separator}"
        if (!candidatePath.startsWith(prefix)) {
            throw SecurityException("Audio socket path escapes sandbox directory: $candidatePath")
        }
        if (candidatePath.toByteArray(Charsets.UTF_8).size > MAX_UNIX_SOCKET_PATH_BYTES) {
            throw IllegalArgumentException("Audio socket path exceeds Unix sun_path limit: $candidatePath")
        }
        return candidateCanonical
    }

    /**
     * Escapes XML attribute special characters so directory paths cannot break `settings.xml`.
     */
    fun escapeXmlAttribute(value: String): String =
        value
            .replace("&", "&amp;")
            .replace("\"", "&quot;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")

    /**
     * Ensures Xournal++ `settings.xml` contains valid audio recording defaults per ADR 0023:
     * - `audioFolder`: set to [audioFolderPath] if missing, blank, or rejected by [isValidFolder].
     * - `audioInputDevice` / `audioOutputDevice`: defaulted to `-1` (system default) only if missing.
     * - `audioSampleRate`: defaulted to [defaultSampleRate] (`48000.0`) only if missing.
     *
     * Existing user-customized device indices or sample rates are preserved.
     */
    fun ensureAudioSettingsInXml(
        xml: String,
        audioFolderPath: String,
        defaultSampleRate: String = DEFAULT_SAMPLE_RATE,
        isValidFolder: (String) -> Boolean = { it.isNotBlank() }
    ): String {
        if (!xml.contains("</settings>")) return xml

        val escapedFolder = escapeXmlAttribute(audioFolderPath)
        var content = xml

        val audioFolderRegex = Regex(
            """<property\b(?=[^>]*\bname\s*=\s*["']audioFolder["'])(?=[^>]*\bvalue\s*=\s*["']([^"']*)["'])[^>]*/>"""
        )
        val folderMatch = audioFolderRegex.find(content)
        content = if (folderMatch != null) {
            val currentFolder = folderMatch.groupValues[1].trim()
            if (currentFolder.isBlank() || !isValidFolder(currentFolder)) {
                content.replace(
                    folderMatch.value,
                    """<property name="audioFolder" value="$escapedFolder"/>"""
                )
            } else {
                content
            }
        } else {
            content.replace(
                "</settings>",
                """  <property name="audioFolder" value="$escapedFolder"/>""" + "\n</settings>"
            )
        }

        content = insertPropertyIfMissing(content, "audioInputDevice", DEFAULT_DEVICE_INDEX)
        content = insertPropertyIfMissing(content, "audioOutputDevice", DEFAULT_DEVICE_INDEX)
        content = insertPropertyIfMissing(content, "audioSampleRate", defaultSampleRate)
        return content
    }

    private fun insertPropertyIfMissing(xml: String, name: String, value: String): String {
        val propRegex = Regex("""<property\b[^>]*\bname\s*=\s*["']${Regex.escape(name)}["'][^>]*/>""")
        if (propRegex.containsMatchIn(xml)) return xml
        return xml.replace(
            "</settings>",
            """  <property name="$name" value="$value"/>""" + "\n</settings>"
        )
    }
}
