package dev.ilamparithi.aournalpp.model

import androidx.compose.runtime.Immutable
import dev.ilamparithi.aournalpp.utils.FormatUtils
import java.io.File

enum class NoteFileType(val extension: String, val displayName: String, val a11yLabel: String) {
    XOPP("xopp", "XOPP", "Xournal++ note"),
    XOJ("xoj", "XOJ", "Legacy XOJ note"),
    PDF("pdf", "PDF", "PDF document"),
    OGG("ogg", "AUDIO", "Audio recording")
}

/**
 * Domain model representing a note document in the Document Hub.
 */
@Immutable
data class NoteDocument(
    val file: File,
    val title: String = file.nameWithoutExtension,
    val path: String = file.absolutePath,
    val lastModifiedMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val autosaveInfo: AutosaveInfo? = null,
    val isHidden: Boolean = false,
    val isEmergencyRecovery: Boolean = false,
    val isPinned: Boolean = false,
    val folder: String = "",
    val folderColorHex: String? = null,
    val folderIconEmoji: String? = null,
    val folderIconType: String? = null,
    val tags: List<String> = emptyList(),
    val lastOpenedMs: Long? = null,
    val audioCount: Int = 0,
    val missingAudioCount: Int = 0,
    val firstAudioFileName: String? = null,
    val isEmpty: Boolean = false,
    private val explicitLastModifiedFormatted: String? = null,
    private val explicitSizeFormatted: String? = null,
    private val explicitFuzzyLastModified: String? = null
) {
    constructor(
        file: File,
        title: String = file.nameWithoutExtension,
        path: String = file.absolutePath,
        lastModifiedMs: Long = 0L,
        sizeBytes: Long = 0L,
        lastModifiedFormatted: String,
        sizeFormatted: String,
        autosaveInfo: AutosaveInfo? = null,
        isHidden: Boolean = false,
        isEmergencyRecovery: Boolean = false,
        isPinned: Boolean = false,
        folder: String = "",
        folderColorHex: String? = null,
        folderIconEmoji: String? = null,
        folderIconType: String? = null,
        tags: List<String> = emptyList(),
        lastOpenedMs: Long? = null,
        fuzzyLastModified: String? = null
    ) : this(
        file = file,
        title = title,
        path = path,
        lastModifiedMs = lastModifiedMs,
        sizeBytes = sizeBytes,
        autosaveInfo = autosaveInfo,
        isHidden = isHidden,
        isEmergencyRecovery = isEmergencyRecovery,
        isPinned = isPinned,
        folder = folder,
        folderColorHex = folderColorHex,
        folderIconEmoji = folderIconEmoji,
        folderIconType = folderIconType,
        tags = tags,
        lastOpenedMs = lastOpenedMs,
        explicitLastModifiedFormatted = lastModifiedFormatted,
        explicitSizeFormatted = sizeFormatted,
        explicitFuzzyLastModified = fuzzyLastModified
    )

    val fileType: NoteFileType = resolveFileType(file)

    val hasAudio: Boolean
        get() = fileType != NoteFileType.PDF && fileType != NoteFileType.OGG && audioCount > 0

    val lastModifiedFormatted: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        explicitLastModifiedFormatted ?: if (lastModifiedMs > 0L) FormatUtils.formatDateTimeMedium(lastModifiedMs) else ""
    }

    val sizeFormatted: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        explicitSizeFormatted ?: if (sizeBytes > 0L) FormatUtils.formatFileSize(sizeBytes) else ""
    }

    val fuzzyLastModified: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        explicitFuzzyLastModified ?: if (lastModifiedMs > 0L) formatFuzzyTime(lastModifiedMs, lastModifiedFormatted) else ""
    }

    val fuzzyLastOpened: String? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        lastOpenedMs?.let { formatFuzzyTime(it, null) }
    }

    val fullFormattedDateTime: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        if (lastModifiedMs > 0L) {
            try {
                FormatUtils.formatDateTimeMedium(lastModifiedMs)
            } catch (_: Exception) {
                lastModifiedFormatted
            }
        } else {
            ""
        }
    }

    val fullFormattedOpenedDateTime: String? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        lastOpenedMs?.let { opened ->
            try {
                FormatUtils.formatDateTimeMedium(opened)
            } catch (_: Exception) {
                null
            }
        }
    }

    companion object {
        fun resolveFileType(file: File): NoteFileType {
            val name = file.name
            return when {
                name.endsWith(".xoj", ignoreCase = true) -> NoteFileType.XOJ
                name.endsWith(".pdf", ignoreCase = true) -> NoteFileType.PDF
                name.endsWith(".ogg", ignoreCase = true) -> NoteFileType.OGG
                else -> NoteFileType.XOPP
            }
        }

        fun formatFuzzyTime(timestampMs: Long, fallback: String?, nowMs: Long = System.currentTimeMillis()): String {
            return try {
                val diff = nowMs - timestampMs
                if (diff in 0L..59_999L) {
                    "Just now"
                } else {
                    android.text.format.DateUtils.getRelativeTimeSpanString(
                        timestampMs,
                        nowMs,
                        android.text.format.DateUtils.MINUTE_IN_MILLIS,
                        android.text.format.DateUtils.FORMAT_ABBREV_RELATIVE
                    ).toString()
                }
            } catch (_: Exception) {
                fallback ?: ""
            }
        }
    }
}

