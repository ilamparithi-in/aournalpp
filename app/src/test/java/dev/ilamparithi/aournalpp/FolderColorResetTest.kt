package dev.ilamparithi.aournalpp

import dev.ilamparithi.aournalpp.data.FolderMetadataManager
import dev.ilamparithi.aournalpp.ui.DEFAULT_PRESET_FOLDER_COLORS
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class FolderColorResetTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createManager(invalidations: MutableList<Unit> = mutableListOf()): FolderMetadataManager {
        return FolderMetadataManager(
            folderMetaCache = ConcurrentHashMap(),
            isEmergencySavesFolder = { false },
            getImportedCanonical = { "" },
            getAudioCanonical = { "" },
            onInvalidateCaches = { invalidations.add(Unit) }
        )
    }

    @Test
    fun `test resetting folder color removes color property from metadata JSON`() {
        val folderDir = tempFolder.newFolder("NotesFolder")
        val manager = createManager()
        manager.writeFolderMeta(folderDir, colorHex = "#4CAF50", iconEmoji = "📁").getOrThrow()

        manager.setFolderColor(folderDir, null).getOrThrow()

        val json = JSONObject(File(folderDir, FolderMetadataManager.FOLDER_META_FILE).readText())
        assertFalse(json.has("color"))
        assertTrue(json.has("emoji"))
        assertEquals("📁", json.getString("emoji"))
        assertNull(manager.readFolderMeta(folderDir).colorHex)
    }

    @Test
    fun `test blank folder color removes color property from metadata JSON`() {
        val folderDir = tempFolder.newFolder("BlankColorFolder")
        val manager = createManager()
        manager.writeFolderMeta(folderDir, colorHex = "#4CAF50", iconEmoji = null).getOrThrow()

        manager.setFolderColor(folderDir, "   ").getOrThrow()

        val json = JSONObject(File(folderDir, FolderMetadataManager.FOLDER_META_FILE).readText())
        assertFalse(json.has("color"))
        assertNull(manager.readFolderMeta(folderDir).colorHex)
    }

    @Test
    fun `test folder color picker selection logic for default, preset, and custom colors`() {
        val presets = DEFAULT_PRESET_FOLDER_COLORS

        val nullColor: String? = null
        assertTrue(nullColor.isNullOrBlank())
        assertFalse(!nullColor.isNullOrBlank() && presets.none { it.equals(nullColor, ignoreCase = true) })

        val blankColor = ""
        assertTrue(blankColor.isNullOrBlank())
        assertFalse(!blankColor.isNullOrBlank() && presets.none { it.equals(blankColor, ignoreCase = true) })

        val presetColor = presets.first()
        assertFalse(presetColor.isNullOrBlank())
        assertTrue(presets.any { it.equals(presetColor, ignoreCase = true) })

        val customHex = "#123456"
        assertTrue(presets.none { it.equals(customHex, ignoreCase = true) })
    }

    @Test
    fun `test reading cleared color falls back to null`() {
        val folderDir = tempFolder.newFolder("ClearedColorFolder")
        File(folderDir, FolderMetadataManager.FOLDER_META_FILE).writeText("""{"emoji":"📚"}""")
        val manager = createManager()

        val meta = manager.readFolderMeta(folderDir)
        assertNull(meta.colorHex)
        assertEquals("📚", meta.iconEmoji)
    }
}
