package dev.ilamparithi.aournalpp.data.audio

import dev.ilamparithi.aournalpp.data.db.IndexedAudioEntity
import dev.ilamparithi.aournalpp.data.db.IndexedNoteEntity
import java.io.File

/**
 * Resolution result pairing cached `.ogg` recordings with their source `.xopp`/`.xoj` note.
 */
data class AudioLinkResolution(
    /** Ordered map of note relative/canonical path -> list of linked audio entities. */
    val linkedByNotePath: Map<String, List<IndexedAudioEntity>>,
    /** Audio entities not referenced by any indexed note and without a matching note tag. */
    val untagged: List<IndexedAudioEntity>,
    /** Optional fallback metadata for Vorbis-tagged recordings whose note file is not in Room. */
    val unresolvedNoteRelPathByAudioPath: Map<String, String>
)

/**
 * Pure domain policy governing audio folder recognition, note–audio linking,
 * missing-audio counting, and PDF exclusion (ADR 0023 § 6).
 */
object AudioFolderPolicy {

    /**
     * Checks whether [candidateDir] is the designated Xournal++ `audioFolder`
     * using canonical path comparison.
     */
    fun isDesignatedAudioFolder(candidateDir: File, designatedAudioDir: File): Boolean {
        val candidateCanonical = try { candidateDir.canonicalPath } catch (_: Exception) { candidateDir.absolutePath }
        val audioCanonical = try { designatedAudioDir.canonicalPath } catch (_: Exception) { designatedAudioDir.absolutePath }
        return candidateCanonical == audioCanonical
    }

    /**
     * Lists lowercase filenames of all `.ogg` recordings currently present in [audioDir].
     */
    fun listAudioFileNamesLower(audioDir: File): Set<String> {
        if (!audioDir.exists() || !audioDir.isDirectory) return emptySet()
        return audioDir.listFiles { f ->
            f.isFile && f.extension.equals("ogg", ignoreCase = true)
        }?.map { it.name.lowercase() }?.toSet() ?: emptySet()
    }

    /**
     * Computes how many unique referenced audio filenames from a `.xopp`/`.xoj` note
     * are missing from [existingAudioFileNamesLower]. Always returns `0` for PDFs.
     */
    fun computeMissingAudioCount(
        extension: String,
        referencedFileNames: List<String>,
        existingAudioFileNamesLower: Set<String>
    ): Int {
        if (!XoppAudioRefParser.supportsExtension(extension) || referencedFileNames.isEmpty()) {
            return 0
        }
        return referencedFileNames.count { ref ->
            ref.lowercase() !in existingAudioFileNamesLower
        }
    }

    /**
     * Resolves cached audio files to their source notes:
     * 1. Reverse lookup from cached `.xopp`/`.xoj` `audioFilesCsv` (authoritative).
     * 2. Fallback to cached `.ogg` Vorbis comment (`vorbisNoteRelPath`) resolved against
     *    [notesRootCanonical].
     *
     * PDFs are strictly excluded from linked audio resolution.
     */
    fun resolveAudioLinks(
        notesRootCanonical: String,
        indexedNotes: List<IndexedNoteEntity>,
        indexedAudio: List<IndexedAudioEntity>
    ): AudioLinkResolution {
        val nonPdfNotes = indexedNotes.filter { XoppAudioRefParser.supportsExtension(it.extension) }

        val notesByRelLower = HashMap<String, IndexedNoteEntity>(nonPdfNotes.size)
        val rootPrefix = if (notesRootCanonical.endsWith(File.separator)) {
            notesRootCanonical
        } else {
            "$notesRootCanonical${File.separator}"
        }
        for (note in nonPdfNotes) {
            if (note.path.startsWith(rootPrefix)) {
                val rel = note.path.removePrefix(rootPrefix).replace(File.separatorChar, '/').lowercase()
                notesByRelLower[rel] = note
            }
        }

        // Build authoritative reverse map: audioFileName (lowercase) -> note
        val noteByAudioFileName = HashMap<String, IndexedNoteEntity>()
        for (note in nonPdfNotes) {
            val refs = XoppAudioRefParser.decodeAudioFiles(note.audioFilesCsv)
            for (ref in refs) {
                noteByAudioFileName.putIfAbsent(ref.lowercase(), note)
            }
        }

        val linked = LinkedHashMap<String, MutableList<IndexedAudioEntity>>()
        val untagged = mutableListOf<IndexedAudioEntity>()
        val unresolvedNoteTags = HashMap<String, String>()

        val sortedAudio = indexedAudio.sortedByDescending { it.lastModifiedMs }
        for (audio in sortedAudio) {
            val authorMatch = noteByAudioFileName[audio.fileName.lowercase()]
            if (authorMatch != null) {
                linked.getOrPut(authorMatch.path) { mutableListOf() }.add(audio)
                continue
            }

            val tagRel = audio.vorbisNoteRelPath?.trim()?.replace('\\', '/')?.takeIf { it.isNotBlank() }
            if (tagRel != null) {
                val tagMatch = notesByRelLower[tagRel.lowercase()]
                if (tagMatch != null) {
                    linked.getOrPut(tagMatch.path) { mutableListOf() }.add(audio)
                } else {
                    unresolvedNoteTags[audio.path] = tagRel
                    linked.getOrPut(tagRel) { mutableListOf() }.add(audio)
                }
            } else {
                untagged.add(audio)
            }
        }

        return AudioLinkResolution(
            linkedByNotePath = linked,
            untagged = untagged,
            unresolvedNoteRelPathByAudioPath = unresolvedNoteTags
        )
    }
}
