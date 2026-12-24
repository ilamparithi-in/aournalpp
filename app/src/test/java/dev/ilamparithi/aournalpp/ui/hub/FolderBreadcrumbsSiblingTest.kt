package dev.ilamparithi.aournalpp.ui.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FolderBreadcrumbsSiblingTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `loadSiblingFolders returns sorted visible siblings excluding trash and files`() {
        val root = tempFolder.newFolder("Notes")
        val parent = File(root, "Uni").apply { mkdirs() }
        val beta = File(parent, "beta").apply { mkdirs() }
        File(parent, "Alpha").mkdirs()
        File(parent, "gamma").mkdirs()
        File(parent, ".hidden").mkdirs()
        File(parent, ".trash").mkdirs()
        File(parent, "readme.xopp").createNewFile()

        val result = loadSiblingFolders(
            currentDirectory = beta,
            rootDirectory = root,
            showHiddenFiles = false
        )

        assertEquals(listOf("Alpha", "beta", "gamma"), result.map { it.name })
    }

    @Test
    fun `loadSiblingFolders includes hidden directories when enabled but always excludes trash`() {
        val root = tempFolder.newFolder("Notes")
        val current = File(root, "Audio").apply { mkdirs() }
        File(root, ".secret").mkdirs()
        File(root, ".trash").mkdirs()
        File(root, "Work").mkdirs()

        val result = loadSiblingFolders(
            currentDirectory = current,
            rootDirectory = root,
            showHiddenFiles = true
        )

        assertEquals(listOf(".secret", "Audio", "Work"), result.map { it.name })
    }

    @Test
    fun `loadSiblingFolders returns empty list at root or outside root`() {
        val root = tempFolder.newFolder("Notes")
        val outside = tempFolder.newFolder("Outside")

        assertTrue(loadSiblingFolders(root, root, showHiddenFiles = false).isEmpty())
        assertTrue(loadSiblingFolders(outside, root, showHiddenFiles = false).isEmpty())
    }

    @Test
    fun `filterAndSortSiblingFolders excludes directories escaping root`() {
        val root = tempFolder.newFolder("Notes")
        val inside = File(root, "Inside").apply { mkdirs() }
        val outside = tempFolder.newFolder("Outside")

        val result = filterAndSortSiblingFolders(
            entries = listOf(inside, outside),
            rootDirectory = root,
            showHiddenFiles = false
        )

        assertEquals(listOf("Inside"), result.map { it.name })
    }
}
