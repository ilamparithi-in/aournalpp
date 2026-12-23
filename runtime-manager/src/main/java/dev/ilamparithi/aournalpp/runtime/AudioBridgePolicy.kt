package dev.ilamparithi.aournalpp.runtime

import java.io.File
import java.util.Locale
import kotlin.math.round

/**
 * Pure, platform-independent helpers for the AAudio bridge configuration,
 * Xournal++ `settings.xml` audio provisioning, socket path validation, input device routing,
 * permission recovery, and foreground service microphone type policy (ADR 0018, ADR 0019, ADR 0023).
 */
object AudioBridgePolicy {
    const val DEFAULT_AUDIO_ENABLED = true
    const val DEFAULT_SAMPLE_RATE_HZ = 48000
    const val MIN_SAMPLE_RATE_HZ = 8000
    const val MAX_SAMPLE_RATE_HZ = 192000
    const val DEFAULT_SAMPLE_RATE = "48000.0"

    /**
     * Common sample rates offered in Aournal++ settings UI.
     * Note: Xournal++'s GTK dropdown lists 16000/44100/96000/192000; 48000 is added
     * as the default because most Android AAudio hardware runs natively at 48 kHz.
     */
    val SUPPORTED_SAMPLE_RATES_HZ = listOf(16000, 44100, 48000, 96000, 192000)

    // Matches Xournal++ settings.glade adjustmentAudioGain (0.0..10.0, default 1.0, step 0.10)
    const val DEFAULT_AUDIO_GAIN = 1.0
    const val MIN_AUDIO_GAIN = 0.0
    const val MAX_AUDIO_GAIN = 10.0

    // Matches Xournal++ settings.glade adjustmentSeekTime (1..90 s, default 5, step 1)
    const val DEFAULT_SEEK_TIME_SECONDS = 5
    const val MIN_SEEK_TIME_SECONDS = 1
    const val MAX_SEEK_TIME_SECONDS = 90

    // Practical Ogg Vorbis VBR nominal bitrate bounds (stereo reference) achievable via
    // libsndfile's SFC_SET_VBR_ENCODING_QUALITY (0x1300) clamped range [0.0, 1.0].
    // Default 128 kbps maps to quality 0.40 (libsndfile's built-in Vorbis default).
    const val DEFAULT_AUDIO_BITRATE_KBPS = 128
    const val MIN_AUDIO_BITRATE_KBPS = 64
    const val MAX_AUDIO_BITRATE_KBPS = 256
    const val AUDIO_BITRATE_STEP_KBPS = 16
    const val BITRATE_SLIDER_STEPS = ((MAX_AUDIO_BITRATE_KBPS - MIN_AUDIO_BITRATE_KBPS) / AUDIO_BITRATE_STEP_KBPS) - 1
    val SUPPORTED_BITRATES_KBPS = (MIN_AUDIO_BITRATE_KBPS..MAX_AUDIO_BITRATE_KBPS step AUDIO_BITRATE_STEP_KBPS).toList()
    const val AUDIO_QUALITY_FILE_NAME = "audio_quality.txt"
    val MOVABLE_AUDIO_EXTENSIONS = setOf("ogg", "wav", "flac", "mp3", "m4a", "opus", "aac")

    data class AudioMoveResult(
        val movedCount: Int,
        val skippedCount: Int,
        val failedCount: Int
    )

    private val BITRATE_TO_VORBIS_QUALITY_TABLE = listOf(
        64 to 0.0,
        80 to 0.1,
        96 to 0.2,
        112 to 0.3,
        128 to 0.4,
        160 to 0.5,
        192 to 0.6,
        256 to 0.8
    )

    const val DEFAULT_INPUT_CHANNELS = 1
    const val DEFAULT_OUTPUT_CHANNELS = 2
    const val DEFAULT_DEVICE_INDEX = "-1"

    const val INPUT_DEVICE_HEADSET_PREFERRED = "headset_preferred"
    const val INPUT_DEVICE_BUILTIN_ONLY = "builtin_only"
    const val DEFAULT_INPUT_DEVICE_MODE = INPUT_DEVICE_HEADSET_PREFERRED

    // Android AudioDeviceInfo.TYPE_* numeric constants (kept pure for Host JVM testability)
    const val DEVICE_TYPE_BUILTIN_MIC = 15
    const val DEVICE_TYPE_WIRED_HEADSET = 3
    const val DEVICE_TYPE_BLUETOOTH_SCO = 7
    const val DEVICE_TYPE_USB_DEVICE = 11
    const val DEVICE_TYPE_USB_HEADSET = 22
    const val DEVICE_TYPE_BLE_HEADSET = 26

    const val SOCKET_DIR_NAME = "a_ipc"
    const val SOCKET_FILE_NAME = "a.sock"
    const val ACTIVE_NOTE_TAG_FILE_NAME = "active_note_rel.txt"
    const val MAX_UNIX_SOCKET_PATH_BYTES = 107

    private val HEADSET_TYPE_PRIORITY = listOf(
        DEVICE_TYPE_WIRED_HEADSET,
        DEVICE_TYPE_USB_HEADSET,
        DEVICE_TYPE_BLE_HEADSET,
        DEVICE_TYPE_BLUETOOTH_SCO,
        DEVICE_TYPE_USB_DEVICE
    )

    private val GENERIC_UNTITLED_NAMES = setOf(
        "new note",
        "unsaved document",
        "untitled",
        "untitled note",
        "preferences",
        "xournal++"
    )

    data class AudioInputDeviceCandidate(
        val id: Int,
        val type: Int,
        val productName: String,
        val channelCounts: IntArray
    ) {
        val isExternal: Boolean
            get() = type != DEVICE_TYPE_BUILTIN_MIC

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is AudioInputDeviceCandidate) return false
            return id == other.id &&
                type == other.type &&
                productName == other.productName &&
                channelCounts.contentEquals(other.channelCounts)
        }

        override fun hashCode(): Int {
            var result = id
            result = 31 * result + type
            result = 31 * result + productName.hashCode()
            result = 31 * result + channelCounts.contentHashCode()
            return result
        }
    }

    data class XournalAudioSettings(
        val audioEnabled: Boolean? = null,
        val sampleRateHz: Int? = null,
        val gain: Double? = null,
        val seekTimeSeconds: Int? = null
    )

    enum class MicPermissionAction {
        ALLOW,
        REQUEST_RUNTIME,
        OPEN_APP_SETTINGS
    }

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
     * Normalizes input device preference to either [INPUT_DEVICE_BUILTIN_ONLY] or
     * [INPUT_DEVICE_HEADSET_PREFERRED] (default).
     */
    fun normalizeInputDevicePreference(raw: String?): String =
        when (raw?.trim()?.lowercase(Locale.US)) {
            INPUT_DEVICE_BUILTIN_ONLY -> INPUT_DEVICE_BUILTIN_ONLY
            else -> INPUT_DEVICE_HEADSET_PREFERRED
        }

    /**
     * Returns `true` if a device reporting [channelCounts] supports stereo (2-channel) capture.
     * Per Android `AudioDeviceInfo.getChannelCounts()` docs, an empty array means arbitrary
     * channel counts are supported.
     */
    fun deviceSupportsStereo(channelCounts: IntArray): Boolean {
        if (channelCounts.isEmpty()) return true
        return channelCounts.any { it >= 2 }
    }

    /**
     * Returns the effective capture channel count so stereo is never attempted on mono-only mics.
     */
    fun resolveEffectiveInputChannels(requestedChannels: Int, supportsStereo: Boolean): Int {
        val clamped = clampInputChannels(requestedChannels)
        return if (clamped == 2 && !supportsStereo) DEFAULT_INPUT_CHANNELS else clamped
    }

    /**
     * Selects the preferred input device candidate according to [preference]:
     * - [INPUT_DEVICE_BUILTIN_ONLY]: always chooses built-in mic if present.
     * - [INPUT_DEVICE_HEADSET_PREFERRED]: prefers wired headset -> USB headset -> BLE headset ->
     *   Bluetooth SCO -> USB device, falling back to built-in mic.
     */
    fun selectPreferredInputDevice(
        devices: List<AudioInputDeviceCandidate>,
        preference: String
    ): AudioInputDeviceCandidate? {
        if (devices.isEmpty()) return null
        val mode = normalizeInputDevicePreference(preference)
        if (mode == INPUT_DEVICE_BUILTIN_ONLY) {
            return devices.firstOrNull { it.type == DEVICE_TYPE_BUILTIN_MIC }
        }
        for (preferredType in HEADSET_TYPE_PRIORITY) {
            devices.firstOrNull { it.type == preferredType }?.let { return it }
        }
        return devices.firstOrNull { it.type == DEVICE_TYPE_BUILTIN_MIC } ?: devices.firstOrNull()
    }

    /**
     * Validates a sample rate in Hz against the bridge's supported bounds (`8000..192000`).
     */
    fun validateSampleRate(rateHz: Int): Int? =
        if (rateHz in MIN_SAMPLE_RATE_HZ..MAX_SAMPLE_RATE_HZ) rateHz else null

    fun clampSampleRate(rateHz: Int): Int =
        rateHz.coerceIn(MIN_SAMPLE_RATE_HZ, MAX_SAMPLE_RATE_HZ)

    fun parseSampleRateString(raw: String?): Int? {
        val cleaned = raw?.trim()?.replace(',', '.') ?: return null
        val asDouble = cleaned.toDoubleOrNull() ?: return null
        if (!asDouble.isFinite()) return null
        val rounded = round(asDouble).toInt()
        return validateSampleRate(rounded)
    }

    fun formatSampleRateXml(rateHz: Int): String =
        String.format(Locale.US, "%.1f", clampSampleRate(rateHz).toDouble())

    /**
     * Validates Xournal++ recording gain (`0.0..10.0`, finite).
     */
    fun validateGain(gain: Double): Double? {
        if (!gain.isFinite() || gain < MIN_AUDIO_GAIN || gain > MAX_AUDIO_GAIN) return null
        return round(gain * 100.0) / 100.0
    }

    fun parseGainString(raw: String?): Double? {
        val cleaned = raw?.trim()?.replace(',', '.') ?: return null
        val asDouble = cleaned.toDoubleOrNull() ?: return null
        return validateGain(asDouble)
    }

    fun clampGain(gain: Double): Double {
        if (!gain.isFinite()) return DEFAULT_AUDIO_GAIN
        return round(gain.coerceIn(MIN_AUDIO_GAIN, MAX_AUDIO_GAIN) * 100.0) / 100.0
    }

    fun formatGainXml(gain: Double): String =
        String.format(Locale.US, "%.2f", clampGain(gain))

    /**
     * Validates Xournal++ default seek time (`1..90` seconds).
     */
    fun validateSeekTimeSeconds(seconds: Int): Int? =
        if (seconds in MIN_SEEK_TIME_SECONDS..MAX_SEEK_TIME_SECONDS) seconds else null

    fun parseSeekTimeString(raw: String?): Int? {
        val cleaned = raw?.trim()?.replace(',', '.') ?: return null
        val asDouble = cleaned.toDoubleOrNull() ?: return null
        if (!asDouble.isFinite()) return null
        return validateSeekTimeSeconds(round(asDouble).toInt())
    }

    fun clampSeekTimeSeconds(seconds: Int): Int =
        seconds.coerceIn(MIN_SEEK_TIME_SECONDS, MAX_SEEK_TIME_SECONDS)

    /**
     * Validates a nominal Ogg Vorbis VBR bitrate in kbps (`64..256`).
     */
    fun validateBitrateKbps(kbps: Int): Int? =
        if (kbps in MIN_AUDIO_BITRATE_KBPS..MAX_AUDIO_BITRATE_KBPS) kbps else null

    fun clampBitrateKbps(kbps: Int): Int =
        kbps.coerceIn(MIN_AUDIO_BITRATE_KBPS, MAX_AUDIO_BITRATE_KBPS)

    /**
     * Snaps a bitrate in kbps to the nearest 16 kbps step within `[64, 256]`.
     */
    fun snapBitrateToStep(kbps: Int): Int {
        val clamped = clampBitrateKbps(kbps)
        val offset = clamped - MIN_AUDIO_BITRATE_KBPS
        val stepped = round(offset.toDouble() / AUDIO_BITRATE_STEP_KBPS.toDouble()).toInt() * AUDIO_BITRATE_STEP_KBPS
        return clampBitrateKbps(MIN_AUDIO_BITRATE_KBPS + stepped)
    }

    fun isMovableAudioFile(file: File): Boolean =
        file.isFile && file.extension.lowercase(Locale.US) in MOVABLE_AUDIO_EXTENSIONS

    /**
     * Counts movable audio files residing directly inside [dir].
     */
    fun countMovableAudioFiles(dir: File): Int =
        if (!dir.isDirectory) 0 else dir.listFiles()?.count { isMovableAudioFile(it) } ?: 0

    /**
     * Moves all direct audio files from [sourceDir] to [targetDir] without overwriting
     * existing destination files. Handles cross-filesystem moves via copy + length check + delete.
     */
    fun moveAudioFiles(sourceDir: File, targetDir: File): AudioMoveResult {
        if (!sourceDir.isDirectory) return AudioMoveResult(0, 0, 0)
        val srcCanonical = try { sourceDir.canonicalFile } catch (_: Exception) { return AudioMoveResult(0, 0, 0) }
        val dstCanonical = try { targetDir.canonicalFile } catch (_: Exception) { return AudioMoveResult(0, 0, 0) }
        if (srcCanonical.path == dstCanonical.path) return AudioMoveResult(0, 0, 0)
        if (!dstCanonical.exists() && !dstCanonical.mkdirs()) {
            val count = countMovableAudioFiles(srcCanonical)
            return AudioMoveResult(0, 0, count)
        }

        var moved = 0
        var skipped = 0
        var failed = 0
        val files = srcCanonical.listFiles()?.filter { isMovableAudioFile(it) }.orEmpty()
        for (srcFile in files) {
            val dstFile = File(dstCanonical, srcFile.name)
            if (dstFile.exists()) {
                skipped++
                continue
            }
            val renamed = try {
                srcFile.renameTo(dstFile)
            } catch (_: Exception) {
                false
            }
            if (renamed) {
                moved++
                continue
            }
            // Fallback for cross-filesystem move: copy, verify byte length, then delete source
            try {
                srcFile.copyTo(dstFile, overwrite = false)
                if (dstFile.exists() && dstFile.length() == srcFile.length()) {
                    if (srcFile.delete()) {
                        moved++
                    } else {
                        failed++
                    }
                } else {
                    dstFile.delete()
                    failed++
                }
            } catch (_: Exception) {
                if (dstFile.exists() && dstFile.length() != srcFile.length()) {
                    dstFile.delete()
                }
                failed++
            }
        }
        return AudioMoveResult(movedCount = moved, skippedCount = skipped, failedCount = failed)
    }

    /**
     * Maps a practical nominal stereo Ogg Vorbis bitrate (`64..256` kbps) to libsndfile's
     * `SFC_SET_VBR_ENCODING_QUALITY` (`0x1300`) double parameter in `[0.0, 0.8]`.
     * Uses piecewise-linear interpolation between standard Xiph `libvorbis` quality steps.
     */
    fun bitrateKbpsToVorbisQuality(kbps: Int): Double {
        val clamped = clampBitrateKbps(kbps)
        for (i in 0 until BITRATE_TO_VORBIS_QUALITY_TABLE.lastIndex) {
            val (b0, q0) = BITRATE_TO_VORBIS_QUALITY_TABLE[i]
            val (b1, q1) = BITRATE_TO_VORBIS_QUALITY_TABLE[i + 1]
            if (clamped == b0) return q0
            if (clamped == b1) return q1
            if (clamped in b0..b1) {
                val t = (clamped - b0).toDouble() / (b1 - b0).toDouble()
                val q = q0 + t * (q1 - q0)
                return (round(q * 1000.0) / 1000.0).coerceIn(0.0, 1.0)
            }
        }
        return BITRATE_TO_VORBIS_QUALITY_TABLE.last().second
    }

    fun formatVorbisQualityEnv(kbps: Int): String =
        String.format(Locale.US, "%.3f", bitrateKbpsToVorbisQuality(kbps))

    /**
     * Decides whether to allow audio capture, trigger the runtime permission prompt, or
     * direct the user to Android App Settings (when permission is permanently denied across
     * API 26–36).
     */
    fun decideMicPermissionAction(
        hasPermission: Boolean,
        wasRequestedBefore: Boolean,
        shouldShowRationale: Boolean
    ): MicPermissionAction = when {
        hasPermission -> MicPermissionAction.ALLOW
        !wasRequestedBefore || shouldShowRationale -> MicPermissionAction.REQUEST_RUNTIME
        else -> MicPermissionAction.OPEN_APP_SETTINGS
    }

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

    private fun extractPropertyValue(xml: String, name: String): String? {
        val regex = Regex(
            """<property\b(?=[^>]*\bname\s*=\s*["']${Regex.escape(name)}["'])(?=[^>]*\bvalue\s*=\s*["']([^"']*)["'])[^>]*/>"""
        )
        return regex.find(xml)?.groupValues?.getOrNull(1)
    }

    /**
     * Parses Xournal++ `disableAudio` property value into `audioEnabled` (`true` when
     * `disableAudio="false"`, `false` when `disableAudio="true"`, or `null` if absent/invalid).
     */
    fun parseAudioEnabledFromDisableFlag(raw: String?): Boolean? =
        when (raw?.trim()?.lowercase(Locale.US)) {
            "true", "1" -> false
            "false", "0" -> true
            else -> null
        }

    /**
     * Extracts validated Xournal++ audio settings (`disableAudio`, `audioSampleRate`,
     * `audioGain`, `defaultSeekTime`) from `settings.xml` content. Missing or invalid fields
     * are returned as `null`.
     */
    fun parseAudioSettingsFromXml(xml: String): XournalAudioSettings {
        val audioEnabled = parseAudioEnabledFromDisableFlag(extractPropertyValue(xml, "disableAudio"))
        val sampleRate = parseSampleRateString(extractPropertyValue(xml, "audioSampleRate"))
        val gain = parseGainString(extractPropertyValue(xml, "audioGain"))
        val seekTime = parseSeekTimeString(extractPropertyValue(xml, "defaultSeekTime"))
        return XournalAudioSettings(
            audioEnabled = audioEnabled,
            sampleRateHz = sampleRate,
            gain = gain,
            seekTimeSeconds = seekTime
        )
    }

    /**
     * Replaces an existing `<property name="..." .../>` entry or inserts it before `</settings>`.
     */
    fun upsertPropertyInXml(xml: String, name: String, value: String): String {
        if (!xml.contains("</settings>")) return xml
        val escapedValue = escapeXmlAttribute(value)
        val propRegex = Regex(
            """<property\b(?=[^>]*\bname\s*=\s*["']${Regex.escape(name)}["'])[^>]*/>"""
        )
        val replacement = """<property name="$name" value="$escapedValue"/>"""
        val match = propRegex.find(xml)
        return if (match != null) {
            xml.replaceRange(match.range, replacement)
        } else {
            xml.replace("</settings>", "  $replacement\n</settings>")
        }
    }

    /**
     * Writes validated user edits for `disableAudio`, `audioSampleRate`, `audioGain`, and/or
     * `defaultSeekTime` into `settings.xml` content so Aournal++ and Xournal++ stay synchronized.
     */
    fun applyAudioSettingsToXml(
        xml: String,
        audioEnabled: Boolean? = null,
        sampleRateHz: Int? = null,
        gain: Double? = null,
        seekTimeSeconds: Int? = null
    ): String {
        if (!xml.contains("</settings>")) return xml
        var content = xml
        if (audioEnabled != null) {
            content = upsertPropertyInXml(content, "disableAudio", (!audioEnabled).toString())
        }
        if (sampleRateHz != null) {
            content = upsertPropertyInXml(content, "audioSampleRate", formatSampleRateXml(sampleRateHz))
        }
        if (gain != null) {
            content = upsertPropertyInXml(content, "audioGain", formatGainXml(gain))
        }
        if (seekTimeSeconds != null) {
            content = upsertPropertyInXml(
                content,
                "defaultSeekTime",
                clampSeekTimeSeconds(seekTimeSeconds).toString()
            )
        }
        return content
    }

    /**
     * Ensures Xournal++ `settings.xml` contains valid, authoritative audio settings:
     * - `audioFolder`: ALWAYS overridden to [audioFolderPath] (managed by Aournal++).
     * - `audioInputDevice` / `audioOutputDevice`: ALWAYS set to `"-1"` so PortAudio targets
     *   the AAudio bridge (which owns Android device routing).
     * - `disableAudio`, `audioSampleRate`, `audioGain`, `defaultSeekTime`: seeded with defaults
     *   only when missing or invalid, preserving valid user-configured values.
     */
    fun ensureAudioSettingsInXml(
        xml: String,
        audioFolderPath: String,
        defaultAudioEnabled: Boolean = DEFAULT_AUDIO_ENABLED,
        defaultSampleRate: String = DEFAULT_SAMPLE_RATE,
        defaultGain: Double = DEFAULT_AUDIO_GAIN,
        defaultSeekTimeSeconds: Int = DEFAULT_SEEK_TIME_SECONDS
    ): String {
        if (!xml.contains("</settings>")) return xml

        var content = xml
        // 1. Always keep audio folder and virtual bridge device indices managed by Aournal++
        content = upsertPropertyInXml(content, "audioFolder", audioFolderPath)
        content = upsertPropertyInXml(content, "audioInputDevice", DEFAULT_DEVICE_INDEX)
        content = upsertPropertyInXml(content, "audioOutputDevice", DEFAULT_DEVICE_INDEX)

        // 2. Seed missing/invalid tunable audio properties while preserving valid existing ones
        val existingEnabled = parseAudioEnabledFromDisableFlag(extractPropertyValue(content, "disableAudio"))
        if (existingEnabled == null) {
            content = upsertPropertyInXml(content, "disableAudio", (!defaultAudioEnabled).toString())
        }

        val existingRate = parseSampleRateString(extractPropertyValue(content, "audioSampleRate"))
        if (existingRate == null) {
            val fallbackRate = parseSampleRateString(defaultSampleRate) ?: DEFAULT_SAMPLE_RATE_HZ
            content = upsertPropertyInXml(content, "audioSampleRate", formatSampleRateXml(fallbackRate))
        }

        val existingGain = parseGainString(extractPropertyValue(content, "audioGain"))
        if (existingGain == null) {
            content = upsertPropertyInXml(content, "audioGain", formatGainXml(defaultGain))
        }

        val existingSeek = parseSeekTimeString(extractPropertyValue(content, "defaultSeekTime"))
        if (existingSeek == null) {
            content = upsertPropertyInXml(
                content,
                "defaultSeekTime",
                clampSeekTimeSeconds(defaultSeekTimeSeconds).toString()
            )
        }

        return content
    }
}
