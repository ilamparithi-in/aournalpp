package dev.ilamparithi.aournalpp.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "indexed_notes",
    indices = [
        Index(value = ["folderPath"]),
        Index(value = ["extension"]),
        Index(value = ["lastModifiedMs"]),
        Index(value = ["audioCount"])
    ]
)
data class IndexedNoteEntity(
    @PrimaryKey
    val path: String,
    val title: String,
    val folderPath: String,
    val extension: String,
    val lastModifiedMs: Long,
    val sizeBytes: Long,
    val tags: String = "",
    val audioFilesCsv: String = "",
    val audioCount: Int = 0,
    val missingAudioCount: Int = 0,
    val isEmpty: Boolean = false
)

data class PathTimestampTuple(
    val path: String,
    val lastModifiedMs: Long
)

data class NoteAudioMetaTuple(
    val path: String,
    val audioFilesCsv: String,
    val audioCount: Int,
    val missingAudioCount: Int
)

data class NoteIndexMetaTuple(
    val path: String,
    val lastModifiedMs: Long,
    val audioFilesCsv: String,
    val audioCount: Int,
    val missingAudioCount: Int,
    val isEmpty: Boolean
)
