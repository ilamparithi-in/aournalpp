package dev.ilamparithi.aournalpp.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Persistent Room cache entry for an `.ogg` recording inside the designated
 * Xournal++ `audioFolder` (ADR 0023 § 6).
 */
@Entity(
    tableName = "indexed_audio",
    indices = [
        Index(value = ["fileName"]),
        Index(value = ["lastModifiedMs"])
    ]
)
data class IndexedAudioEntity(
    @PrimaryKey
    val path: String,
    val fileName: String,
    val lastModifiedMs: Long,
    val sizeBytes: Long,
    val durationMs: Long = 0L,
    val sampleRateHz: Int = 0,
    val channels: Int = 0,
    val vorbisNoteRelPath: String? = null
)
