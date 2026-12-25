package dev.ilamparithi.aournalpp.data.audio

import dev.ilamparithi.aournalpp.data.db.IndexedAudioEntity
import dev.ilamparithi.aournalpp.data.db.IndexedNoteEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AudioFolderPolicyTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun isDesignatedAudioFolderUsesCanonicalMatch() {
        val root = tempFolder.newFolder("Notes")
        val audio = File(root, "Audio").apply { mkdirs() }
        val other = File(root, "Other").apply { mkdirs() }
        val viaDotDot = File(other, "../Audio")

        assertTrue(AudioFolderPolicy.isDesignatedAudioFolder(audio, audio))
        assertTrue(AudioFolderPolicy.isDesignatedAudioFolder(viaDotDot, audio))
        assertFalse(AudioFolderPolicy.isDesignatedAudioFolder(other, audio))
    }

    @Test
    fun computeMissingAudioCountIgnoresPdfsAndMatchesCaseInsensitively() {
        val existing = setOf("a.ogg", "b.ogg")
        assertEquals(0, AudioFolderPolicy.computeMissingAudioCount("xopp", listOf("A.OGG", "b.ogg"), existing))
        assertEquals(1, AudioFolderPolicy.computeMissingAudioCount("xopp", listOf("a.ogg", "missing.ogg"), existing))
        assertEquals(0, AudioFolderPolicy.computeMissingAudioCount("pdf", listOf("missing.ogg"), existing))
    }

    @Test
    fun listAudioFileNamesLowerFiltersOggFilesAndHandlesMissingDirectory() {
        val missingDir = File(tempFolder.root, "does-not-exist")
        assertTrue(AudioFolderPolicy.listAudioFileNamesLower(missingDir).isEmpty())

        val audioDir = tempFolder.newFolder("Audio")
        File(audioDir, "Clip_A.OGG").writeBytes(byteArrayOf(1))
        File(audioDir, "clip_b.ogg").writeBytes(byteArrayOf(2))
        File(audioDir, ".aoppfolder").writeText("audio")
        File(audioDir, "notes.xopp").writeText("")
        File(audioDir, "nested.ogg").mkdirs()

        val found = AudioFolderPolicy.listAudioFileNamesLower(audioDir)
        assertEquals(setOf("clip_a.ogg", "clip_b.ogg"), found)
        assertEquals(
            0,
            AudioFolderPolicy.computeMissingAudioCount("xopp", listOf("clip_a.ogg", "CLIP_B.OGG"), found)
        )
        assertEquals(
            1,
            AudioFolderPolicy.computeMissingAudioCount("xopp", listOf("clip_a.ogg", "restored_later.ogg"), found)
        )
    }

    @Test
    fun resolveAudioLinksPrioritizesXoppRefsExcludesPdfAndUsesVorbisFallback() {
        val notesRoot = "/notes"
        val noteA = IndexedNoteEntity(
            path = "/notes/Sem2/Physics.xopp",
            title = "Physics",
            folderPath = "/notes/Sem2",
            extension = "xopp",
            lastModifiedMs = 100L,
            sizeBytes = 1000L,
            audioFilesCsv = "clip1.ogg",
            audioCount = 1
        )
        val notePdf = IndexedNoteEntity(
            path = "/notes/Sem2/Physics.pdf",
            title = "Physics",
            folderPath = "/notes/Sem2",
            extension = "pdf",
            lastModifiedMs = 100L,
            sizeBytes = 1000L,
            audioFilesCsv = "clip_pdf_ignored.ogg",
            audioCount = 1
        )
        val noteB = IndexedNoteEntity(
            path = "/notes/scratch/scribble.xopp",
            title = "scribble",
            folderPath = "/notes/scratch",
            extension = "xopp",
            lastModifiedMs = 90L,
            sizeBytes = 500L
        )

        val clip1 = IndexedAudioEntity(
            path = "/notes/Audio/clip1.ogg",
            fileName = "clip1.ogg",
            lastModifiedMs = 300L,
            sizeBytes = 100L,
            vorbisNoteRelPath = "scratch/scribble.xopp" // overridden by authoritative .xopp ref!
        )
        val clip2 = IndexedAudioEntity(
            path = "/notes/Audio/clip2.ogg",
            fileName = "clip2.ogg",
            lastModifiedMs = 200L,
            sizeBytes = 100L,
            vorbisNoteRelPath = "scratch/scribble.xopp" // fallback to Vorbis tag
        )
        val clipMissingNote = IndexedAudioEntity(
            path = "/notes/Audio/clip3.ogg",
            fileName = "clip3.ogg",
            lastModifiedMs = 150L,
            sizeBytes = 100L,
            vorbisNoteRelPath = "Deleted/Gone.xopp"
        )
        val clipPdfName = IndexedAudioEntity(
            path = "/notes/Audio/clip_pdf_ignored.ogg",
            fileName = "clip_pdf_ignored.ogg",
            lastModifiedMs = 100L,
            sizeBytes = 100L
        )
        val clipOrphan = IndexedAudioEntity(
            path = "/notes/Audio/orphan.ogg",
            fileName = "orphan.ogg",
            lastModifiedMs = 50L,
            sizeBytes = 100L
        )

        val res = AudioFolderPolicy.resolveAudioLinks(
            notesRootCanonical = notesRoot,
            indexedNotes = listOf(noteA, notePdf, noteB),
            indexedAudio = listOf(clip1, clip2, clipMissingNote, clipPdfName, clipOrphan)
        )

        // Authoritative .xopp ref wins over conflicting Vorbis tag
        assertEquals(listOf("clip1.ogg"), res.linkedByNotePath[noteA.path]?.map { it.fileName })
        // Fallback Vorbis tag resolves to noteB
        assertEquals(listOf("clip2.ogg"), res.linkedByNotePath[noteB.path]?.map { it.fileName })
        // Tag pointing to non-indexed note is tracked in unresolved map
        assertEquals("Deleted/Gone.xopp", res.unresolvedNoteRelPathByAudioPath[clipMissingNote.path])
        // PDF ref ignored -> clip lands in untagged alongside orphan
        assertEquals(
            setOf("clip_pdf_ignored.ogg", "orphan.ogg"),
            res.untagged.map { it.fileName }.toSet()
        )
    }
}
