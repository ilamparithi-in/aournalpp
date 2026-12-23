package dev.ilamparithi.aournalpp.ui.hub.audio

import dev.ilamparithi.aournalpp.data.db.IndexedAudioEntity
import dev.ilamparithi.aournalpp.data.db.IndexedNoteEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AudioFolderModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun viewModeCyclesGroupedGridListGrouped() {
        assertEquals(AudioFolderViewMode.GRID, AudioFolderViewMode.GROUPED.next())
        assertEquals(AudioFolderViewMode.LIST, AudioFolderViewMode.GRID.next())
        assertEquals(AudioFolderViewMode.GROUPED, AudioFolderViewMode.LIST.next())
    }

    @Test
    fun formatAudioDurationFormatsMinutesAndHours() {
        assertEquals("0:00", formatAudioDuration(0L))
        assertEquals("0:09", formatAudioDuration(9_000L))
        assertEquals("3:25", formatAudioDuration(205_000L))
        assertEquals("1:02:05", formatAudioDuration(3_725_000L))
    }

    @Test
    fun formatAudioMetadataLineIncludesDurationSizeSampleRateAndChannels() {
        val clip = IndexedAudioEntity(
            path = "/notes/Audio/rec.ogg",
            fileName = "rec.ogg",
            lastModifiedMs = 100L,
            sizeBytes = 2048L,
            durationMs = 125_000L,
            sampleRateHz = 48_000,
            channels = 1
        )
        val line = formatAudioMetadataLine(clip)
        assertTrue(line.contains("2:05"))
        assertTrue(line.contains("48 kHz"))
        assertTrue(line.contains("Mono"))

        val stereo44k = clip.copy(sampleRateHz = 44_100, channels = 2)
        val stereoLine = formatAudioMetadataLine(stereo44k)
        assertTrue(stereoLine.contains("44.1 kHz"))
        assertTrue(stereoLine.contains("Stereo"))
    }

    @Test
    fun relativeNotePathFormatsPosixPathUnderNotesRoot() {
        val root = tempFolder.newFolder("NotesRoot")
        val sub = File(root, "Physics/Sem 4").apply { mkdirs() }
        val file = File(sub, "Quantum 07.xopp").apply { writeText("xopp") }
        assertEquals("Physics/Sem 4/Quantum 07.xopp", relativeNotePath(root.canonicalPath, file))
    }

    @Test
    fun buildAudioFolderModelGroupsFiltersExcludesPdfAndComputesStats() {
        val root = tempFolder.newFolder("Notes")
        val physicsDir = File(root, "Physics").apply { mkdirs() }
        val physicsFile = File(physicsDir, "Lecture 4.xopp").apply { writeText("xopp") }
        val audioDir = File(root, "Audio").apply { mkdirs() }
        val clip1 = File(audioDir, "rec_1.ogg").apply { writeBytes(byteArrayOf(1, 2)) }
        val clip2 = File(audioDir, "rec_2.ogg").apply { writeBytes(byteArrayOf(3, 4)) }

        val noteEntity = IndexedNoteEntity(
            path = physicsFile.canonicalPath,
            title = "Lecture 4",
            folderPath = physicsDir.canonicalPath,
            extension = "xopp",
            lastModifiedMs = 100L,
            sizeBytes = 4L,
            audioFilesCsv = "rec_1.ogg",
            audioCount = 1
        )
        val pdfEntity = IndexedNoteEntity(
            path = File(physicsDir, "Slides.pdf").canonicalPath,
            title = "Slides",
            folderPath = physicsDir.canonicalPath,
            extension = "pdf",
            lastModifiedMs = 90L,
            sizeBytes = 10L,
            audioFilesCsv = "rec_2.ogg",
            audioCount = 1
        )
        val audio1 = IndexedAudioEntity(
            path = clip1.canonicalPath,
            fileName = "rec_1.ogg",
            lastModifiedMs = 500L,
            sizeBytes = 1000L,
            durationMs = 60_000L
        )
        val audio2 = IndexedAudioEntity(
            path = clip2.canonicalPath,
            fileName = "rec_2.ogg",
            lastModifiedMs = 400L,
            sizeBytes = 2000L,
            durationMs = 30_000L
        )

        val full = buildAudioFolderModel(
            notesRootDir = root,
            indexedNotes = listOf(noteEntity, pdfEntity),
            indexedAudio = listOf(audio1, audio2),
            query = "",
            folderMetaLookup = { Triple("#3F51B5", "⚡", null) }
        )

        assertEquals(1, full.groups.size)
        assertEquals("Lecture 4", full.groups[0].noteTitle)
        assertEquals("Physics/Lecture 4.xopp", full.groups[0].noteRelPath)
        assertEquals("Physics", full.groups[0].folderName)
        assertEquals("#3F51B5", full.groups[0].folderColorHex)
        assertTrue(full.groups[0].noteExistsOnDisk)
        assertEquals(1, full.allLinkedEntries.size)
        assertEquals("rec_1.ogg", full.allLinkedEntries[0].clip.fileName)
        assertEquals("Physics/Lecture 4.xopp", full.allLinkedEntries[0].group.noteRelPath)
        assertEquals(1, full.untagged.size)
        assertEquals("rec_2.ogg", full.untagged[0].fileName)
        assertEquals(2, full.stats.totalRecordings)
        assertEquals(1, full.stats.linkedNoteCount)
        assertEquals(1, full.stats.untaggedCount)
        assertEquals(90_000L, full.stats.totalDurationMs)
        assertEquals(3000L, full.stats.totalSizeBytes)

        // Search matches note title
        val byNote = buildAudioFolderModel(
            notesRootDir = root,
            indexedNotes = listOf(noteEntity, pdfEntity),
            indexedAudio = listOf(audio1, audio2),
            query = "lecture"
        )
        assertEquals(1, byNote.groups.size)
        assertTrue(byNote.untagged.isEmpty())

        // Search matches filename
        val byFile = buildAudioFolderModel(
            notesRootDir = root,
            indexedNotes = listOf(noteEntity, pdfEntity),
            indexedAudio = listOf(audio1, audio2),
            query = "rec_2"
        )
        assertTrue(byFile.groups.isEmpty())
        assertEquals(1, byFile.untagged.size)
        assertFalse(byFile.untagged.isEmpty())
    }
}
