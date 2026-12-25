package dev.ilamparithi.aournalpp.data

import dev.ilamparithi.aournalpp.model.NoteDocument
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TrashRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var notesDir: File
    private lateinit var repository: TrashRepository
    private var cacheInvalidated = false

    @Before
    fun setUp() {
        notesDir = tempFolder.newFolder("notes")
        cacheInvalidated = false
        repository = TrashRepository(
            notesDirectoryProvider = { notesDir },
            findAssociatedFiles = { emptyList() },
            onRemoveOpenedNoteHistory = {},
            onInvalidateCaches = { cacheInvalidated = true },
            isOpenableFile = { it.extension in setOf("xopp", "xoj", "pdf") }
        )
    }

    @Test
    fun testMoveToTrashAndRestore() = runBlocking {
        val noteFile = File(notesDir, "test_note.xopp").apply { writeText("sample content") }
        val noteDoc = NoteDocument(
            file = noteFile,
            title = "test_note.xopp",
            path = noteFile.absolutePath,
            lastModifiedMs = noteFile.lastModified(),
            sizeBytes = noteFile.length()
        )

        // Move to trash
        val result = repository.moveToTrash(listOf(noteDoc))
        assertTrue(result.isSuccess)
        val receipt = result.getOrThrow()
        assertEquals(1, receipt.movedCount)
        assertEquals(1, receipt.trashFileNames.size)
        assertTrue(cacheInvalidated)
        assertFalse(noteFile.exists())

        // Scan trash
        val trashedItems = repository.scanTrash()
        assertEquals(1, trashedItems.size)
        assertEquals("test_note.xopp", trashedItems[0].title)

        // Restore from trash
        cacheInvalidated = false
        val restoreResult = repository.restoreTrashItems(receipt.trashFileNames)
        assertTrue(restoreResult.isSuccess)
        assertEquals(1, restoreResult.getOrThrow())
        assertTrue(noteFile.exists())
        assertTrue(cacheInvalidated)

        // Trash is now empty
        assertEquals(0, repository.scanTrash().size)
    }

    @Test
    fun testEmptyTrash() = runBlocking {
        val noteFile = File(notesDir, "trash_me.xopp").apply { writeText("to be emptied") }
        val noteDoc = NoteDocument(
            file = noteFile,
            title = "trash_me.xopp",
            path = noteFile.absolutePath,
            lastModifiedMs = noteFile.lastModified(),
            sizeBytes = noteFile.length()
        )

        repository.moveToTrash(listOf(noteDoc))
        assertEquals(1, repository.scanTrash().size)

        val emptyResult = repository.emptyTrash()
        assertTrue(emptyResult.isSuccess)
        assertEquals(0, repository.scanTrash().size)
    }

    @Test
    fun testMoveToTrashAndRestorePreservesTimestamp() = runBlocking {
        val noteFile = File(notesDir, "timestamp_test.xopp").apply {
            writeText("mtime test content")
        }
        val targetMtime = 1680000000000L // arbitrary fixed past timestamp
        noteFile.setLastModified(targetMtime)
        assertEquals(targetMtime, noteFile.lastModified())

        val noteDoc = NoteDocument(
            file = noteFile,
            title = "timestamp_test.xopp",
            path = noteFile.absolutePath,
            lastModifiedMs = noteFile.lastModified(),
            sizeBytes = noteFile.length()
        )

        // Move to trash
        val result = repository.moveToTrash(listOf(noteDoc))
        assertTrue(result.isSuccess)
        val receipt = result.getOrThrow()

        // Restore from trash
        val restoreResult = repository.restoreTrashItems(receipt.trashFileNames)
        assertTrue(restoreResult.isSuccess)
        assertEquals(1, restoreResult.getOrThrow())
        assertTrue(noteFile.exists())
        assertEquals("File lastModified must be preserved across trash & restore", targetMtime, noteFile.lastModified())
    }

    @Test
    fun testLegacyManifestCompatibility() = runBlocking {
        val trashDir = File(notesDir, ".Trash").apply { mkdirs() }
        val trashedFile = File(trashDir, "legacy_note.xopp").apply {
            writeText("legacy content")
        }
        val targetMtime = 1670000000000L
        trashedFile.setLastModified(targetMtime)

        val restoredDest = File(notesDir, "legacy_note.xopp")
        // Write legacy manifest with raw string path
        val legacyJson = """{"legacy_note.xopp": "${restoredDest.absolutePath}"}"""
        File(trashDir, ".trash_manifest.json").writeText(legacyJson)

        val restoreResult = repository.restoreTrashItems(listOf("legacy_note.xopp"))
        assertTrue(restoreResult.isSuccess)
        assertEquals(1, restoreResult.getOrThrow())
        assertTrue(restoredDest.exists())
        assertEquals(targetMtime, restoredDest.lastModified())
    }

    @Test
    fun testScanTrashMarksEmptyNotesAndProtectsNotesWithTrashedAutosave() = runBlocking {
        val emptyFile = File(notesDir, "empty.xopp").apply { writeText("blank") }
        val nonEmptyFile = File(notesDir, "inked.xopp").apply { writeText("strokes") }
        val withAutosaveFile = File(notesDir, "with_auto.xopp").apply { writeText("blank") }
        val autosaveCompanion = File(notesDir, ".with_auto.autosave.xopp").apply { writeText("unsaved") }

        val repo = TrashRepository(
            notesDirectoryProvider = { notesDir },
            findAssociatedFiles = { f ->
                if (f == withAutosaveFile) listOf(autosaveCompanion) else emptyList()
            },
            isOpenableFile = { it.extension in setOf("xopp", "xoj", "pdf") },
            isEmptyNoteCheck = { it.readText() == "blank" }
        )

        repo.moveToTrash(
            listOf(
                NoteDocument(file = emptyFile, title = "empty", path = emptyFile.absolutePath, lastModifiedMs = emptyFile.lastModified(), sizeBytes = emptyFile.length()),
                NoteDocument(file = nonEmptyFile, title = "inked", path = nonEmptyFile.absolutePath, lastModifiedMs = nonEmptyFile.lastModified(), sizeBytes = nonEmptyFile.length()),
                NoteDocument(file = withAutosaveFile, title = "with_auto", path = withAutosaveFile.absolutePath, lastModifiedMs = withAutosaveFile.lastModified(), sizeBytes = withAutosaveFile.length())
            )
        )

        val trashed = repo.scanTrash().associateBy { it.title }
        assertTrue(trashed.getValue("empty.xopp").isEmpty)
        assertFalse(trashed.getValue("inked.xopp").isEmpty)
        assertFalse(trashed.getValue("with_auto.xopp").isEmpty)
    }

    @Test
    fun testScanTrashIncludesAudioFilesAsNonEmptyAndRestoresToAudioFolder() = runBlocking {
        val audioDir = File(notesDir, "Audio").apply { mkdirs() }
        val audioFile = File(audioDir, "2026-12-23_03-05-19.ogg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val originalMtime = 1797975328000L
        audioFile.setLastModified(originalMtime)

        val repo = TrashRepository(
            notesDirectoryProvider = { notesDir },
            isOpenableFile = { it.extension in setOf("xopp", "xoj", "pdf") },
            isEmptyNoteCheck = { true } // Even if predicate returns true, audio must never be flagged empty
        )

        val receipt = repo.moveToTrash(
            listOf(
                NoteDocument(
                    file = audioFile,
                    title = audioFile.name,
                    path = audioFile.absolutePath,
                    lastModifiedMs = audioFile.lastModified(),
                    sizeBytes = audioFile.length()
                )
            )
        ).getOrThrow()

        val trashed = repo.scanTrash()
        assertEquals(1, trashed.size)
        assertEquals("2026-12-23_03-05-19.ogg", trashed[0].title)
        assertEquals(dev.ilamparithi.aournalpp.model.NoteFileType.OGG, trashed[0].fileType)
        assertFalse(trashed[0].isEmpty)

        val restoreRes = repo.restoreTrashItems(receipt.trashFileNames)
        assertEquals(1, restoreRes.getOrThrow())
        assertTrue(audioFile.exists())
        assertEquals(originalMtime, audioFile.lastModified())
        assertTrue(repo.scanTrash().isEmpty())
    }
}
