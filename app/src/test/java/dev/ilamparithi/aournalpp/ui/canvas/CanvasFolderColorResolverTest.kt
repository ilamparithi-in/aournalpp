package dev.ilamparithi.aournalpp.ui.canvas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CanvasFolderColorResolverTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `isUntitledOrDialogTitle detects shell and unsaved titles`() {
        assertTrue(CanvasFolderColorResolver.isUntitledOrDialogTitle(null))
        assertTrue(CanvasFolderColorResolver.isUntitledOrDialogTitle(""))
        assertTrue(CanvasFolderColorResolver.isUntitledOrDialogTitle("Xournal++"))
        assertTrue(CanvasFolderColorResolver.isUntitledOrDialogTitle("New Note"))
        assertTrue(CanvasFolderColorResolver.isUntitledOrDialogTitle("*Unsaved Document - Xournal++"))
        assertTrue(CanvasFolderColorResolver.isUntitledOrDialogTitle("Preferences"))
        assertFalse(CanvasFolderColorResolver.isUntitledOrDialogTitle("*Lecture1.xopp - Xournal++"))
    }

    @Test
    fun `tracked window path wins over duplicate filename in another folder`() {
        val notesDir = tempFolder.newFolder("Notes")
        val mathDir = File(notesDir, "Math").apply { mkdirs() }
        val physicsDir = File(notesDir, "Physics").apply { mkdirs() }
        val mathNote = File(mathDir, "Summary.xopp").apply { writeText("math") }
        val physicsNote = File(physicsDir, "Summary.xopp").apply { writeText("physics") }

        var fallbackCalled = false
        val resolved = CanvasFolderColorResolver.resolveWindowNoteFile(
            windowId = "0x101",
            windowTitle = "*Summary.xopp - Xournal++",
            trackedWindowPaths = mapOf("0x101" to physicsNote.absolutePath),
            launchTargetPath = mathNote.absolutePath,
            notesDir = notesDir,
            fallbackResolver = { _, _ ->
                fallbackCalled = true
                mathNote
            }
        )

        assertEquals(physicsNote.absolutePath, resolved?.absolutePath)
        assertFalse(fallbackCalled)
    }

    @Test
    fun `launch target path is used when tracked map misses`() {
        val notesDir = tempFolder.newFolder("Notes")
        val bioDir = File(notesDir, "Biology").apply { mkdirs() }
        val bioNote = File(bioDir, "Cells.xopp").apply { writeText("bio") }

        val resolved = CanvasFolderColorResolver.resolveWindowNoteFile(
            windowId = "0x202",
            windowTitle = "Cells",
            trackedWindowPaths = emptyMap(),
            launchTargetPath = bioNote.absolutePath,
            notesDir = notesDir,
            fallbackResolver = { _, _ -> null }
        )

        assertEquals(bioNote.absolutePath, resolved?.absolutePath)
    }

    @Test
    fun `paths outside notes root are rejected`() {
        val notesDir = tempFolder.newFolder("Notes")
        val outside = tempFolder.newFile("Secret.xopp").apply { writeText("outside") }

        val resolved = CanvasFolderColorResolver.resolveWindowNoteFile(
            windowId = "0x303",
            windowTitle = "Secret.xopp",
            trackedWindowPaths = mapOf("0x303" to outside.absolutePath),
            launchTargetPath = outside.absolutePath,
            notesDir = notesDir,
            fallbackResolver = { _, _ -> outside }
        )

        assertNull(resolved)
    }

    @Test
    fun `untitled title returns null without invoking fallback`() {
        val notesDir = tempFolder.newFolder("Notes")
        var fallbackCalled = false

        val resolved = CanvasFolderColorResolver.resolveWindowNoteFile(
            windowId = "0x404",
            windowTitle = "New Note",
            trackedWindowPaths = emptyMap(),
            launchTargetPath = null,
            notesDir = notesDir,
            fallbackResolver = { _, _ ->
                fallbackCalled = true
                null
            }
        )

        assertNull(resolved)
        assertFalse(fallbackCalled)
    }
}
