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
    const val MAX_UNIX_SOCKET_PATH_BYTES = 107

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
