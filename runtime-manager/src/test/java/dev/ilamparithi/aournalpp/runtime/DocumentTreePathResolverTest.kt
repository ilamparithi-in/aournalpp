package dev.ilamparithi.aournalpp.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DocumentTreePathResolverTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `resolves primary volume document ids`() {
        val primaryDir = tempFolder.newFolder("primary")
        val expected = File(primaryDir, "Documents/Notes").canonicalPath

        val resolved = DocumentTreePathResolver.resolveDocumentId(
            treeDocId = "primary:Documents/Notes",
            primaryExternalDir = primaryDir,
            authority = "com.android.externalstorage.documents"
        )

        assertEquals(expected, resolved)
    }

    @Test
    fun `resolves primary root document id`() {
        val primaryDir = tempFolder.newFolder("primary_root")

        val resolved = DocumentTreePathResolver.resolveDocumentId(
            treeDocId = "primary:",
            primaryExternalDir = primaryDir,
            authority = "com.android.externalstorage.documents"
        )

        assertEquals(primaryDir.canonicalPath, resolved)
    }

    @Test
    fun `resolves home document id under Documents`() {
        val primaryDir = tempFolder.newFolder("primary_home")
        val expected = File(primaryDir, "Documents/My Notes").canonicalPath

        val resolved = DocumentTreePathResolver.resolveDocumentId(
            treeDocId = "home:My Notes",
            primaryExternalDir = primaryDir,
            authority = "com.android.externalstorage.documents"
        )

        assertEquals(expected, resolved)
    }

    @Test
    fun `resolves secondary SD card volume from mountedVolumes map`() {
        val primaryDir = tempFolder.newFolder("primary_sd")
        val sdCardDir = tempFolder.newFolder("sd_1234")
        val expected = File(sdCardDir, "Work/Notebooks").canonicalPath

        val resolved = DocumentTreePathResolver.resolveDocumentId(
            treeDocId = "1234-5678:Work/Notebooks",
            primaryExternalDir = primaryDir,
            authority = "com.android.externalstorage.documents",
            mountedVolumes = mapOf("1234-5678" to sdCardDir)
        )

        assertEquals(expected, resolved)
    }

    @Test
    fun `falls back to storageRoot for unknown valid volume uuid`() {
        val primaryDir = tempFolder.newFolder("primary_fallback")
        val storageRoot = tempFolder.newFolder("storage")
        val expected = File(storageRoot, "ABCD-EF01/Notes").canonicalPath

        val resolved = DocumentTreePathResolver.resolveDocumentId(
            treeDocId = "ABCD-EF01:Notes",
            primaryExternalDir = primaryDir,
            authority = "com.android.externalstorage.documents",
            storageRoot = storageRoot
        )

        assertEquals(expected, resolved)
    }

    @Test
    fun `rejects non-externalstorage provider authorities`() {
        val primaryDir = tempFolder.newFolder("primary_cloud")

        val resolved = DocumentTreePathResolver.resolveDocumentId(
            treeDocId = "primary:Documents/Notes",
            primaryExternalDir = primaryDir,
            authority = "com.google.android.apps.docs.storage"
        )

        assertNull(resolved)
    }

    @Test
    fun `rejects path traversal escaping volume root`() {
        val primaryDir = tempFolder.newFolder("primary_traversal")

        val resolved = DocumentTreePathResolver.resolveDocumentId(
            treeDocId = "primary:../../etc",
            primaryExternalDir = primaryDir,
            authority = "com.android.externalstorage.documents"
        )

        assertNull(resolved)
    }

    @Test
    fun `rejects raw paths outside allowed storage roots`() {
        val primaryDir = tempFolder.newFolder("primary_raw")
        val storageRoot = tempFolder.newFolder("storage_raw")

        assertNull(
            DocumentTreePathResolver.resolveDocumentId(
                treeDocId = "raw:/data/data/other.app/files",
                primaryExternalDir = primaryDir,
                authority = "com.android.providers.downloads.documents",
                storageRoot = storageRoot
            )
        )

        val validRaw = File(primaryDir, "Notes").canonicalPath
        assertEquals(
            validRaw,
            DocumentTreePathResolver.resolveDocumentId(
                treeDocId = "raw:$validRaw",
                primaryExternalDir = primaryDir,
                authority = "com.android.providers.downloads.documents",
                storageRoot = storageRoot
            )
        )
    }

    @Test
    fun `rejects malformed volume identifiers`() {
        val primaryDir = tempFolder.newFolder("primary_bad")
        val storageRoot = tempFolder.newFolder("storage_bad")

        assertNull(
            DocumentTreePathResolver.resolveDocumentId(
                treeDocId = "..:Notes",
                primaryExternalDir = primaryDir,
                storageRoot = storageRoot
            )
        )
        assertNull(
            DocumentTreePathResolver.resolveDocumentId(
                treeDocId = "bad/vol:Notes",
                primaryExternalDir = primaryDir,
                storageRoot = storageRoot
            )
        )
        assertNull(
            DocumentTreePathResolver.resolveDocumentId(
                treeDocId = "no_colon_here",
                primaryExternalDir = primaryDir,
                storageRoot = storageRoot
            )
        )
    }
}
