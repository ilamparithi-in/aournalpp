package dev.ilamparithi.aournalpp.data.audio

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Result of exporting a Xournal++ note bundled with its linked `.ogg` audio files
 * and playback instructions (`README.md`).
 */
data class AudioBundleResult(
    val zipFile: File,
    val includedAudioFiles: List<String>,
    val missingAudioFiles: List<String>
)

/**
 * Pure, platform-independent exporter that bundles a `.xopp` / `.xoj` note together
 * with its referenced `.ogg` recordings inside `Audio/` and a generated `README.md`
 * explaining how to play the audio in Xournal++ (ADR 0023 § 6).
 *
 * All file resolution enforces canonical sandbox bounds checks (SEC-03).
 */
object NoteAudioBundleExporter {

    const val AUDIO_SUBDIR = "Audio"
    const val README_FILE_NAME = "README.md"
    const val SHARE_STAGING_SUBDIR = "shared_notes"
    private const val MAX_BUNDLE_NAME_LENGTH = 80
    private const val COPY_BUFFER_BYTES = 16 * 1024

    /**
     * Sanitizes a display title into a safe base filename for a `.zip` archive.
     */
    fun sanitizeZipFileName(rawTitle: String?): String {
        val cleaned = rawTitle
            ?.trim()
            ?.replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), "_")
            ?.trim(' ', '.')
            .orEmpty()
        val truncated = if (cleaned.length > MAX_BUNDLE_NAME_LENGTH) {
            cleaned.substring(0, MAX_BUNDLE_NAME_LENGTH).trim(' ', '.')
        } else {
            cleaned
        }
        return truncated.ifBlank { "note_with_audio" }
    }

    /**
     * Resolves an output archive filename strictly inside [outputDir] (SEC-03).
     *
     * @throws SecurityException if [fileName] contains path separators or escapes [outputDir].
     */
    fun resolveSafeOutputFile(outputDir: File, fileName: String): File {
        if (fileName.isBlank() || fileName.contains('/') || fileName.contains('\\') ||
            fileName == "." || fileName == ".."
        ) {
            throw SecurityException("Invalid bundle filename: $fileName")
        }
        val baseCanonical = outputDir.canonicalFile
        val candidateCanonical = File(baseCanonical, fileName).canonicalFile
        val prefix = if (baseCanonical.path.endsWith(File.separator)) {
            baseCanonical.path
        } else {
            "${baseCanonical.path}${File.separator}"
        }
        if (!candidateCanonical.path.startsWith(prefix)) {
            throw SecurityException("Bundle output path escapes staging directory: ${candidateCanonical.path}")
        }
        return candidateCanonical
    }

    /**
     * Resolves a referenced audio filename strictly inside [audioDir] (SEC-03).
     *
     * @throws SecurityException if [rawFileName] attempts path traversal or escapes [audioDir].
     */
    fun resolveSafeAudioFile(audioDir: File, rawFileName: String): File {
        if (rawFileName.contains("..") || rawFileName.contains('/') || rawFileName.contains('\\')) {
            throw SecurityException("Invalid audio filename: $rawFileName")
        }
        val normalized = XoppAudioRefParser.normalizeAudioFileName(rawFileName)
            ?: throw SecurityException("Blank or invalid audio filename: $rawFileName")
        val baseCanonical = audioDir.canonicalFile
        val candidateCanonical = File(baseCanonical, normalized).canonicalFile
        val prefix = if (baseCanonical.path.endsWith(File.separator)) {
            baseCanonical.path
        } else {
            "${baseCanonical.path}${File.separator}"
        }
        if (!candidateCanonical.path.startsWith(prefix)) {
            throw SecurityException("Audio file path escapes audio directory: ${candidateCanonical.path}")
        }
        return candidateCanonical
    }

    /**
     * Builds the `README.md` bundled inside every shared Note + Audio `.zip` archive.
     */
    fun buildReadmeContent(
        noteFileName: String,
        includedAudioFiles: List<String>,
        missingAudioFiles: List<String>
    ): String = buildString {
        appendLine("# How to play audio with `$noteFileName`")
        appendLine()
        appendLine("This archive contains a Xournal++ note and its linked audio recording(s).")
        appendLine()
        appendLine("## Contents")
        appendLine("- `$noteFileName` — Xournal++ note document")
        if (includedAudioFiles.isNotEmpty()) {
            appendLine("- `$AUDIO_SUBDIR/` — ${includedAudioFiles.size} Ogg Vorbis audio recording(s):")
            includedAudioFiles.forEach { clip ->
                appendLine("  - `$clip`")
            }
        } else {
            appendLine("- *(No audio files were found in the audio folder when this archive was created.)*")
        }
        appendLine()
        appendLine("## Playback Instructions")
        appendLine("1. Extract this ZIP archive.")
        appendLine("2. Copy the `.ogg` file(s) from `$AUDIO_SUBDIR/` into your Xournal++ audio folder:")
        appendLine("   - **Desktop (Linux / macOS / Windows):** Open Xournal++ → **Edit → Preferences → Audio Recording → Audio folder**, then copy the `.ogg` files into that directory.")
        appendLine("   - **Android (Aournal++):** Copy the `.ogg` files into your configured audio folder (**Settings → Stylus & Input → Audio Recording**, default `Notes/Audio/`).")
        appendLine("3. Open `$noteFileName` in Xournal++.")
        appendLine("4. Select the **Play Object** tool and tap/click any inked stroke recorded during the session to jump to that point in the audio.")
        appendLine()
        appendLine("Tip: You can also play the `.ogg` files directly in any standard media player (e.g., VLC).")

        if (missingAudioFiles.isNotEmpty()) {
            appendLine()
            appendLine("## Missing Audio Files")
            appendLine("The following file(s) are referenced by `$noteFileName` but were not found when exporting:")
            missingAudioFiles.forEach { clip ->
                appendLine("- `$clip`")
            }
        }
    }

    /**
     * Packages [noteFile], its linked `.ogg` recordings from [audioDir], and a generated
     * `README.md` into a `.zip` file inside [outputDir].
     *
     * Uses `NO_COMPRESSION` because `.xopp` (GZIP) and `.ogg` (Vorbis) payloads are
     * already compressed, keeping exports fast on mobile devices.
     *
     * @param audioFileNames Optional pre-resolved ordered audio filenames (e.g. from Room cache).
     *                       When `null`, references are parsed directly from [noteFile].
     * @throws IllegalArgumentException if [noteFile] is missing or is not a `.xopp`/`.xoj` note.
     * @throws SecurityException if any output or audio filename escapes its sandbox directory.
     */
    fun exportBundle(
        noteFile: File,
        audioDir: File,
        outputDir: File,
        audioFileNames: List<String>? = null,
        customBundleName: String? = null
    ): AudioBundleResult {
        require(noteFile.isFile) { "Note file does not exist: ${noteFile.absolutePath}" }
        require(XoppAudioRefParser.supportsExtension(noteFile.extension)) {
            "Only .xopp and .xoj notes can be bundled with audio: ${noteFile.name}"
        }

        if (!outputDir.exists()) {
            outputDir.mkdirs()
        }

        val requestedRefs = (audioFileNames ?: XoppAudioRefParser.parseFile(noteFile))
            .filter { it.isNotBlank() }
            .distinct()

        val includedFiles = mutableListOf<File>()
        val missingNames = mutableListOf<String>()
        for (rawName in requestedRefs) {
            val resolved = resolveSafeAudioFile(audioDir, rawName)
            if (resolved.isFile) {
                includedFiles.add(resolved)
            } else {
                missingNames.add(resolved.name)
            }
        }

        val includedNames = includedFiles.map { it.name }
        val baseName = sanitizeZipFileName(customBundleName ?: noteFile.nameWithoutExtension)
        val zipFileName = "$baseName.zip"
        val targetZip = resolveSafeOutputFile(outputDir, zipFileName)
        val tmpZip = resolveSafeOutputFile(outputDir, "$zipFileName.tmp")

        try {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(tmpZip), COPY_BUFFER_BYTES)).use { zos ->
                // .xopp and .ogg are already compressed; skip wasteful re-compression.
                zos.setLevel(Deflater.NO_COMPRESSION)

                // 1. Note document
                writeFileEntry(zos, noteFile.name, noteFile)

                // 2. README.md playback instructions
                val readmeBytes = buildReadmeContent(
                    noteFileName = noteFile.name,
                    includedAudioFiles = includedNames,
                    missingAudioFiles = missingNames
                ).toByteArray(Charsets.UTF_8)
                zos.putNextEntry(ZipEntry(README_FILE_NAME))
                zos.write(readmeBytes)
                zos.closeEntry()

                // 3. Audio recordings inside Audio/
                for (audioFile in includedFiles) {
                    writeFileEntry(zos, "$AUDIO_SUBDIR/${audioFile.name}", audioFile)
                }
            }

            if (targetZip.exists()) {
                targetZip.delete()
            }
            if (!tmpZip.renameTo(targetZip)) {
                tmpZip.copyTo(targetZip, overwrite = true)
                tmpZip.delete()
            }
        } catch (e: Exception) {
            tmpZip.delete()
            throw e
        }

        return AudioBundleResult(
            zipFile = targetZip,
            includedAudioFiles = includedNames,
            missingAudioFiles = missingNames
        )
    }

    private fun writeFileEntry(zos: ZipOutputStream, entryName: String, sourceFile: File) {
        val entry = ZipEntry(entryName).apply {
            time = sourceFile.lastModified()
        }
        zos.putNextEntry(entry)
        val buffer = ByteArray(COPY_BUFFER_BYTES)
        FileInputStream(sourceFile).use { fis ->
            while (true) {
                val read = fis.read(buffer)
                if (read <= 0) break
                zos.write(buffer, 0, read)
            }
        }
        zos.closeEntry()
    }
}
