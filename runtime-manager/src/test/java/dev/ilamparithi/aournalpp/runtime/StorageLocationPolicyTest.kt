package dev.ilamparithi.aournalpp.runtime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StorageLocationPolicyTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun internalAndExternalAppDirsDoNotRequireStoragePermission() {
        val filesDir = tempFolder.newFolder("files")
        val extAppDir = tempFolder.newFolder("android_data_files")
        val internalNotes = File(filesDir, "home/Notes")
        val externalAppNotes = File(extAppDir, "Notes")

        assertTrue(StorageLocationPolicy.isAppDataDirectory(internalNotes, filesDir, extAppDir))
        assertFalse(StorageLocationPolicy.requiresStoragePermission(internalNotes, filesDir, extAppDir))
        assertTrue(StorageLocationPolicy.isAppDataDirectory(externalAppNotes, filesDir, extAppDir))
        assertFalse(StorageLocationPolicy.requiresStoragePermission(externalAppNotes, filesDir, extAppDir))
    }

    @Test
    fun sharedStorageRequiresPermissionAndBlocksTraversal() {
        val filesDir = tempFolder.newFolder("files")
        val sharedDir = tempFolder.newFolder("shared_documents")
        val traversalDir = File(filesDir, "../shared_documents/Notes")

        assertFalse(StorageLocationPolicy.isAppDataDirectory(sharedDir, filesDir))
        assertTrue(StorageLocationPolicy.requiresStoragePermission(sharedDir, filesDir))
        assertFalse(StorageLocationPolicy.isAppDataDirectory(traversalDir, filesDir))
        assertTrue(StorageLocationPolicy.requiresStoragePermission(traversalDir, filesDir))
    }

    @Test
    fun isSameDirectoryNormalizesRelativeSegments() {
        val dir = tempFolder.newFolder("notes")
        val alias = File(dir, "sub/..")
        assertTrue(StorageLocationPolicy.isSameDirectory(dir, alias))
    }
}
