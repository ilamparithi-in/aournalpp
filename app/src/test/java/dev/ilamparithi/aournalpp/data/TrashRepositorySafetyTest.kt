package dev.ilamparithi.aournalpp.data

import dev.ilamparithi.aournalpp.backup.engine.BackupEngine
import dev.ilamparithi.aournalpp.model.NoteDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TrashRepositorySafetyTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `resolveSafeChild and resolveSafeRestoreDestination block path traversal`() {
        val notesDir = tempFolder.newFolder("notes")
        val inside = File(notesDir, "Math/lecture.xopp")

        assertEquals(inside.canonicalFile, TrashRepository.resolveSafeChild(notesDir, "Math/lecture.xopp"))
        assertEquals(inside.canonicalFile, TrashRepository.resolveSafeRestoreDestination(notesDir, inside.absolutePath, "lecture.xopp"))

        var childBlocked = false
        try {
            TrashRepository.resolveSafeChild(notesDir, "../../etc/passwd")
        } catch (_: SecurityException) {
            childBlocked = true
        }
        assertTrue(childBlocked)

        var restoreBlocked = false
        try {
            TrashRepository.resolveSafeRestoreDestination(notesDir, "/etc/passwd", "passwd")
        } catch (_: SecurityException) {
            restoreBlocked = true
        }
        assertTrue(restoreBlocked)
    }

    @Test
    fun `uniqueTrashName prevents collisions inside batch moves`() {
        val trashDir = tempFolder.newFolder("trash")
        val first = TrashRepository.uniqueTrashName(trashDir, "note.xopp", 12345L)
        assertEquals("12345_note.xopp", first)
        File(trashDir, first).writeText("existing")

        val second = TrashRepository.uniqueTrashName(trashDir, "note.xopp", 12345L)
        assertEquals("12345_1_note.xopp", second)
    }

    @Test
    fun `moveFileToTrashSafe uses capital Trash dir, writes manifest, and never deletes source on failure`() {
        val notesDir = tempFolder.newFolder("notes")
        val note = File(notesDir, "important.xopp").apply { writeText("vector-ink") }

        val res = TrashRepository.moveFileToTrashSafe(notesDir, note)
        assertTrue(res.isSuccess)
        val trashed = res.getOrThrow()
        assertTrue(trashed.parentFile?.name == TrashRepository.TRASH_DIR_NAME)
        assertTrue(trashed.exists())
        assertEquals("vector-ink", trashed.readText())
        assertFalse(note.exists())

        val manifestFile = File(trashed.parentFile, TrashRepository.TRASH_MANIFEST_FILE)
        assertTrue(manifestFile.exists())
        assertTrue(manifestFile.readText().contains(note.absolutePath))

        // Destination collision must return false without deleting source
        val src = File(notesDir, "keepme.xopp").apply { writeText("keep") }
        val existingDest = File(notesDir, "occupied.xopp").apply { writeText("occupied") }
        assertFalse(TrashRepository.moveFilePreservingData(src, existingDest))
        assertTrue(src.exists())
        assertEquals("keep", src.readText())
        assertEquals("occupied", existingDest.readText())
    }

    @Test
    fun `validateConflictTargetPath allows notes and custom mapping roots and blocks escapes`() {
        val notesDir = tempFolder.newFolder("notes")
        val customDir = tempFolder.newFolder("custom_sync")
        val validNote = File(notesDir, "a.xopp")
        val validCustom = File(customDir, "b.xopp")
        val outside = File(tempFolder.root, "outside/secret.xml")

        assertEquals(
            validNote.canonicalFile,
            BackupEngine.validateConflictTargetPath(notesDir, listOf(customDir), validNote.absolutePath)
        )
        assertEquals(
            validCustom.canonicalFile,
            BackupEngine.validateConflictTargetPath(notesDir, listOf(customDir), validCustom.absolutePath)
        )

        var blocked = false
        try {
            BackupEngine.validateConflictTargetPath(notesDir, listOf(customDir), outside.absolutePath)
        } catch (_: SecurityException) {
            blocked = true
        }
        assertTrue(blocked)
    }

    @Test
    fun `findTrashedNoteForRestore matches manifest originalPath when titles collide`() = kotlinx.coroutines.runBlocking {
        val notesDir = tempFolder.newFolder("notes")
        val mathDir = File(notesDir, "Math").apply { mkdirs() }
        val physicsDir = File(notesDir, "Physics").apply { mkdirs() }
        val mathNote = File(mathDir, "Lecture1.xopp").apply { writeText("math") }
        val physicsNote = File(physicsDir, "Lecture1.xopp").apply { writeText("physics") }

        val trashedMath = TrashRepository.moveFileToTrashSafe(notesDir, mathNote).getOrThrow()
        val trashedPhysics = TrashRepository.moveFileToTrashSafe(notesDir, physicsNote).getOrThrow()

        val repo = TrashRepository(
            notesDirectoryProvider = { notesDir },
            isOpenableFile = { true },
            onInvalidateCaches = {}
        )

        val mathDoc = NoteDocument(
            file = mathNote,
            title = "Lecture1",
            path = mathNote.absolutePath,
            lastModifiedMs = 0L,
            sizeBytes = 0L,
            folder = "Math"
        )
        val physicsDoc = NoteDocument(
            file = physicsNote,
            title = "Lecture1",
            path = physicsNote.absolutePath,
            lastModifiedMs = 0L,
            sizeBytes = 0L,
            folder = "Physics"
        )

        assertEquals(trashedMath.canonicalPath, repo.findTrashedNoteForRestore(mathDoc)?.file?.canonicalPath)
        assertEquals(trashedPhysics.canonicalPath, repo.findTrashedNoteForRestore(physicsDoc)?.file?.canonicalPath)
    }

    @Test
    fun `resolveDisplayName preserves names on collision suffixes and digit-prefixed filenames`() {
        assertEquals(
            "note.xopp",
            TrashRepository.resolveDisplayName("1766150000000_1_note.xopp", "/notes/Math/note.xopp")
        )
        assertEquals(
            "2026_notes.xopp",
            TrashRepository.resolveDisplayName("1766150000000_2026_notes.xopp", null)
        )
        assertEquals(
            "plain.xopp",
            TrashRepository.resolveDisplayName("1766150000000_plain.xopp", null)
        )
    }
}
