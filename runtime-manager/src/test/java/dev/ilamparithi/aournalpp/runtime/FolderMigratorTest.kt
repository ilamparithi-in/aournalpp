package dev.ilamparithi.aournalpp.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FolderMigratorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun copyRecursiveWorkspacePreservesSubdirsSkipsConfigAndConflicts() {
        val src = tempFolder.newFolder("notes_src")
        val dst = tempFolder.newFolder("notes_dst")
        File(src, "root.xopp").writeText("root-note")
        File(src, "Math").mkdirs()
        File(src, "Math/algebra.xopp").writeText("algebra")
        File(src, "Math/existing.xopp").writeText("src-existing")
        File(src, ".config").mkdirs()
        File(src, ".config/app_settings.json").writeText("{}")
        File(dst, "Math").mkdirs()
        File(dst, "Math/existing.xopp").writeText("dst-existing")

        val stats = FolderMigrator.inspect(src, FolderMigrationScope.RecursiveWorkspace(), dst)
        assertEquals(3, stats.fileCount)
        assertTrue(stats.totalBytes > 0L)

        val progressCalls = mutableListOf<Pair<Int, Int>>()
        val result = FolderMigrator.migrate(
            sourceDir = src,
            targetDir = dst,
            scope = FolderMigrationScope.RecursiveWorkspace(),
            mode = FolderMigrationMode.COPY,
            overwrite = false,
            onProgress = { done, total, _ -> progressCalls.add(done to total) }
        )

        assertEquals(FolderMigrationResult(FolderMigrationMode.COPY, processedCount = 2, skippedCount = 1, failedCount = 0), result)
        assertTrue(File(src, "root.xopp").exists())
        assertEquals("root-note", File(dst, "root.xopp").readText())
        assertEquals("algebra", File(dst, "Math/algebra.xopp").readText())
        assertEquals("dst-existing", File(dst, "Math/existing.xopp").readText())
        assertFalse(File(dst, ".config/app_settings.json").exists())
        assertEquals(3 to 3, progressCalls.last())
    }

    @Test
    fun moveRecursiveWorkspaceRemovesEmptyDirsAndKeepsConfig() {
        val src = tempFolder.newFolder("move_src")
        val dst = tempFolder.newFolder("move_dst")
        File(src, "Physics").mkdirs()
        File(src, "Physics/optics.xopp").writeText("optics")
        File(src, ".config").mkdirs()
        File(src, ".config/settings.xml").writeText("<settings/>")

        val result = FolderMigrator.migrate(
            sourceDir = src,
            targetDir = dst,
            scope = FolderMigrationScope.RecursiveWorkspace(),
            mode = FolderMigrationMode.MOVE
        )

        assertEquals(FolderMigrationResult(FolderMigrationMode.MOVE, processedCount = 1, skippedCount = 0, failedCount = 0), result)
        assertEquals("optics", File(dst, "Physics/optics.xopp").readText())
        assertFalse(File(src, "Physics").exists())
        assertTrue(File(src, ".config/settings.xml").exists())
    }

    @Test
    fun modeNoneDoesNotTouchFiles() {
        val src = tempFolder.newFolder("none_src")
        val dst = tempFolder.newFolder("none_dst")
        File(src, "note.xopp").writeText("data")

        val result = FolderMigrator.migrate(
            sourceDir = src,
            targetDir = dst,
            scope = FolderMigrationScope.RecursiveWorkspace(),
            mode = FolderMigrationMode.NONE
        )

        assertEquals(FolderMigrationResult(FolderMigrationMode.NONE, processedCount = 0, skippedCount = 0, failedCount = 0), result)
        assertTrue(File(src, "note.xopp").exists())
        assertFalse(File(dst, "note.xopp").exists())
    }

    @Test
    fun nestedTargetInsideSourceIsExcludedFromMigration() {
        val src = tempFolder.newFolder("parent_notes")
        val nestedDst = File(src, "Subfolder").apply { mkdirs() }
        File(src, "top.xopp").writeText("top")
        File(nestedDst, "already_inside.xopp").writeText("inside")

        val stats = FolderMigrator.inspect(src, FolderMigrationScope.RecursiveWorkspace(), nestedDst)
        assertEquals(1, stats.fileCount)

        val result = FolderMigrator.migrate(
            sourceDir = src,
            targetDir = nestedDst,
            scope = FolderMigrationScope.RecursiveWorkspace(),
            mode = FolderMigrationMode.COPY
        )
        assertEquals(FolderMigrationResult(FolderMigrationMode.COPY, processedCount = 1, skippedCount = 0, failedCount = 0), result)
        assertEquals("top", File(nestedDst, "top.xopp").readText())
        assertEquals("inside", File(nestedDst, "already_inside.xopp").readText())
    }
}
