package dev.ilamparithi.aournalpp.data

import dev.ilamparithi.aournalpp.model.FolderItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FolderColorInheritanceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `own color overrides ancestor color`() {
        val root = tempFolder.newFolder("Notes")
        val parent = File(root, "School").apply { mkdirs() }
        val child = File(parent, "Math").apply { mkdirs() }

        val colors = mapOf(
            parent.canonicalPath to "#3F51B5",
            child.canonicalPath to "#E91E63"
        )

        assertEquals(
            "#3F51B5",
            FolderMetadataManager.resolveInheritedColorHex(child, root) { colors[it.canonicalPath] }
        )
        assertEquals(
            "#E91E63",
            FolderMetadataManager.resolveEffectiveColorHex(child, root) { colors[it.canonicalPath] }
        )
    }

    @Test
    fun `grandchild skips uncolored parent and inherits nearest colored ancestor`() {
        val root = tempFolder.newFolder("Notes")
        val grandparent = File(root, "University").apply { mkdirs() }
        val parent = File(grandparent, "Fall").apply { mkdirs() }
        val child = File(parent, "Physics").apply { mkdirs() }

        val colors = mapOf(
            grandparent.canonicalPath to "#009688",
            parent.canonicalPath to "   "
        )

        assertEquals(
            "#009688",
            FolderMetadataManager.resolveInheritedColorHex(child, root) { colors[it.canonicalPath] }
        )
        assertEquals(
            "#009688",
            FolderMetadataManager.resolveEffectiveColorHex(child, root) { colors[it.canonicalPath] }
        )
    }

    @Test
    fun `inheritance stops strictly at notes root and never reads outside root`() {
        val outside = tempFolder.newFolder("Outside")
        val root = File(outside, "Notes").apply { mkdirs() }
        val child = File(root, "Personal").apply { mkdirs() }

        val colors = mapOf(
            outside.canonicalPath to "#FF9800",
            root.canonicalPath to "#9C27B0"
        )

        assertNull(FolderMetadataManager.resolveInheritedColorHex(child, root) { colors[it.canonicalPath] })
        assertNull(FolderMetadataManager.resolveEffectiveColorHex(child, root) { colors[it.canonicalPath] })
        assertNull(FolderMetadataManager.resolveEffectiveColorHex(root, root) { colors[it.canonicalPath] })
    }

    @Test
    fun `folder outside notes root returns null`() {
        val root = tempFolder.newFolder("Notes")
        val sibling = tempFolder.newFolder("Other")

        val colors = mapOf(sibling.canonicalPath to "#4CAF50")
        assertNull(FolderMetadataManager.resolveInheritedColorHex(sibling, root) { colors[it.canonicalPath] })
        assertNull(FolderMetadataManager.resolveEffectiveColorHex(sibling, root) { colors[it.canonicalPath] })
    }

    @Test
    fun `FolderItem effectiveColorHex prefers own color over inherited`() {
        val dir = tempFolder.newFolder("Algebra")
        val withOwn = FolderItem(file = dir, name = "Algebra", colorHex = "#E91E63", inheritedColorHex = "#3F51B5")
        val withInherited = FolderItem(file = dir, name = "Algebra", colorHex = null, inheritedColorHex = "#3F51B5")
        val withBlankOwn = FolderItem(file = dir, name = "Algebra", colorHex = " ", inheritedColorHex = "#3F51B5")
        val uncolored = FolderItem(file = dir, name = "Algebra")

        assertEquals("#E91E63", withOwn.effectiveColorHex)
        assertEquals("#3F51B5", withInherited.effectiveColorHex)
        assertEquals("#3F51B5", withBlankOwn.effectiveColorHex)
        assertNull(uncolored.effectiveColorHex)
    }
}
