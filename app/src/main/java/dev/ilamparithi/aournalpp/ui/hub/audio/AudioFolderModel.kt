package dev.ilamparithi.aournalpp.ui.hub.audio

import androidx.compose.runtime.Immutable
import dev.ilamparithi.aournalpp.data.audio.AudioFolderPolicy
import dev.ilamparithi.aournalpp.data.db.IndexedAudioEntity
import dev.ilamparithi.aournalpp.data.db.IndexedNoteEntity
import dev.ilamparithi.aournalpp.utils.FormatUtils
import java.io.File

/**
 * View mode sequence inside the designated Xournal++ `audioFolder`.
 * Extends the global view-cycle button with [GROUPED] strictly inside `audioFolder` (ADR 0023 § 6).
 */
enum class AudioFolderViewMode {
    GROUPED,
    GRID,
    LIST;

    fun next(): AudioFolderViewMode = when (this) {
        GROUPED -> GRID
        GRID -> LIST
        LIST -> GROUPED
    }
}

@Immutable
data class AudioNoteGroup(
    val key: String,
    val notePath: String?,
    val noteRelPath: String,
    val noteTitle: String,
    val noteExtension: String,
    val folderName: String,
    val folderColorHex: String?,
    val folderIconEmoji: String?,
    val folderIconType: String?,
    val noteExistsOnDisk: Boolean,
    val clips: List<IndexedAudioEntity>,
    val totalDurationMs: Long,
    val totalSizeBytes: Long
)

@Immutable
data class LinkedAudioClipEntry(
    val clip: IndexedAudioEntity,
    val group: AudioNoteGroup
)

@Immutable
data class AudioFolderStats(
    val totalRecordings: Int,
    val linkedNoteCount: Int,
    val untaggedCount: Int,
    val totalDurationMs: Long,
    val totalSizeBytes: Long
)

@Immutable
data class AudioFolderModel(
    val groups: List<AudioNoteGroup>,
    val untagged: List<IndexedAudioEntity>,
    val stats: AudioFolderStats
) {
    /**
     * Flat list of all linked recordings sorted most-recent-first for ungrouped **List view**.
     */
    val allLinkedEntries: List<LinkedAudioClipEntry>
        get() = groups
            .flatMap { group -> group.clips.map { clip -> LinkedAudioClipEntry(clip, group) } }
            .sortedByDescending { it.clip.lastModifiedMs }
}

/**
 * Pure builder producing grouped, filtered, and searched Audio folder sections
 * from cached Room entities (ADR 0023 § 6).
 */
fun buildAudioFolderModel(
    notesRootDir: File,
    indexedNotes: List<IndexedNoteEntity>,
    indexedAudio: List<IndexedAudioEntity>,
    query: String,
    folderMetaLookup: (File) -> Triple<String?, String?, String?> = { Triple(null, null, null) }
): AudioFolderModel {
    val notesRootCanonical = try { notesRootDir.canonicalPath } catch (_: Exception) { notesRootDir.absolutePath }
    val resolution = AudioFolderPolicy.resolveAudioLinks(
        notesRootCanonical = notesRootCanonical,
        indexedNotes = indexedNotes,
        indexedAudio = indexedAudio
    )

    val noteByPath = indexedNotes.associateBy { it.path }
    val trimmedQuery = query.trim().lowercase()

    fun matchesQuery(audio: IndexedAudioEntity, noteTitle: String, noteRelPath: String): Boolean {
        if (trimmedQuery.isEmpty()) return true
        return audio.fileName.lowercase().contains(trimmedQuery) ||
            noteTitle.lowercase().contains(trimmedQuery) ||
            noteRelPath.lowercase().contains(trimmedQuery)
    }

    val groups = mutableListOf<AudioNoteGroup>()
    for ((key, rawClips) in resolution.linkedByNotePath) {
        val indexedNote = noteByPath[key]
        val noteFile = if (indexedNote != null) {
            File(indexedNote.path)
        } else {
            File(notesRootCanonical, key)
        }
        val title = indexedNote?.title ?: noteFile.nameWithoutExtension.ifBlank { key }
        val ext = (indexedNote?.extension ?: noteFile.extension).lowercase().ifBlank { "xopp" }
        // PDFs can never have linked audio sections
        if (ext == "pdf") continue

        val relPath = relativeNotePath(notesRootCanonical, noteFile, fallbackKey = key)
        val filteredClips = rawClips.filter { matchesQuery(it, title, relPath) }
        if (filteredClips.isEmpty()) continue

        val parentDir = noteFile.parentFile ?: notesRootDir
        val parentCanonical = try { parentDir.canonicalPath } catch (_: Exception) { parentDir.absolutePath }
        val isRoot = parentCanonical == notesRootCanonical
        val folderName = if (isRoot) "Notes Home" else parentDir.name
        val (colorHex, iconEmoji, iconType) = if (isRoot) {
            Triple(null, null, null)
        } else {
            folderMetaLookup(parentDir)
        }

        groups.add(
            AudioNoteGroup(
                key = key,
                notePath = indexedNote?.path ?: noteFile.absolutePath,
                noteRelPath = relPath,
                noteTitle = title,
                noteExtension = ext,
                folderName = folderName,
                folderColorHex = colorHex,
                folderIconEmoji = iconEmoji,
                folderIconType = iconType,
                noteExistsOnDisk = noteFile.isFile,
                clips = filteredClips.sortedByDescending { it.lastModifiedMs },
                totalDurationMs = filteredClips.sumOf { it.durationMs.coerceAtLeast(0L) },
                totalSizeBytes = filteredClips.sumOf { it.sizeBytes.coerceAtLeast(0L) }
            )
        )
    }

    val sortedGroups = groups.sortedByDescending { g -> g.clips.maxOfOrNull { it.lastModifiedMs } ?: 0L }
    val filteredUntagged = resolution.untagged
        .filter { trimmedQuery.isEmpty() || it.fileName.lowercase().contains(trimmedQuery) }
        .sortedByDescending { it.lastModifiedMs }

    val stats = AudioFolderStats(
        totalRecordings = indexedAudio.size,
        linkedNoteCount = resolution.linkedByNotePath.keys.count { key ->
            val ext = (noteByPath[key]?.extension ?: File(key).extension).lowercase()
            ext != "pdf"
        },
        untaggedCount = resolution.untagged.size,
        totalDurationMs = indexedAudio.sumOf { it.durationMs.coerceAtLeast(0L) },
        totalSizeBytes = indexedAudio.sumOf { it.sizeBytes.coerceAtLeast(0L) }
    )

    return AudioFolderModel(
        groups = sortedGroups,
        untagged = filteredUntagged,
        stats = stats
    )
}

/**
 * Returns the POSIX-formatted path of [noteFile] relative to [notesRootCanonical].
 * Falls back to [fallbackKey] (normalized) or the file name when outside root.
 */
fun relativeNotePath(notesRootCanonical: String, noteFile: File, fallbackKey: String = ""): String {
    val noteCanonical = try { noteFile.canonicalPath } catch (_: Exception) { noteFile.absolutePath }
    val rootNormalized = notesRootCanonical.trimEnd(File.separatorChar, '/')
    val prefix = "$rootNormalized${File.separatorChar}"
    return if (noteCanonical.startsWith(prefix)) {
        noteCanonical.removePrefix(prefix).replace(File.separatorChar, '/')
    } else if (fallbackKey.isNotBlank() && !File(fallbackKey).isAbsolute) {
        fallbackKey.replace(File.separatorChar, '/')
    } else {
        noteFile.name.ifBlank { fallbackKey }
    }
}

/**
 * Formats millisecond durations concisely as `m:ss` or `h:mm:ss`.
 */
fun formatAudioDuration(durationMs: Long): String {
    if (durationMs <= 0L) return "0:00"
    val totalSec = durationMs / 1000L
    val hours = totalSec / 3600L
    val minutes = (totalSec % 3600L) / 60L
    val seconds = totalSec % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

/**
 * Formats the standard audio metadata line shown across Grouped, Grid, and List views:
 * `duration · size · sampleRate kHz · Mono/Stereo`.
 */
fun formatAudioMetadataLine(clip: IndexedAudioEntity): String = buildString {
    append(formatAudioDuration(clip.durationMs))
    append(" · ")
    append(FormatUtils.formatFileSize(clip.sizeBytes))
    if (clip.sampleRateHz > 0) {
        append(" · ")
        val khz = if (clip.sampleRateHz % 1000 == 0) {
            "${clip.sampleRateHz / 1000} kHz"
        } else {
            "%.1f kHz".format(clip.sampleRateHz / 1000f)
        }
        append(khz)
    }
    if (clip.channels == 1) append(" · Mono")
    else if (clip.channels == 2) append(" · Stereo")
}
