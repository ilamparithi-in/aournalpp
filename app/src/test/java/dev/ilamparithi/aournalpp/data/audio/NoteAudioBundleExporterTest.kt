package dev.ilamparithi.aournalpp.data.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipFile

class NoteAudioBundleExporterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun exportBundlePackagesNoteAudioAndReadme() {
        val notesDir = tempFolder.newFolder("Notes")
        val audioDir = tempFolder.newFolder("Audio")
        val outDir = tempFolder.newFolder("shared_notes")

        val noteBytes = "dummy-xopp-bytes".toByteArray(Charsets.UTF_8)
        val clip1Bytes = byteArrayOf(0x4F, 0x67, 0x67, 0x53, 1, 2, 3, 4)
        val clip2Bytes = byteArrayOf(0x4F, 0x67, 0x67, 0x53, 5, 6, 7, 8)

        val noteFile = File(notesDir, "Physics L04.xopp").apply { writeBytes(noteBytes) }
        File(audioDir, "2026-12-23_09-00-00.ogg").writeBytes(clip1Bytes)
        File(audioDir, "2026-12-23_09-30-00.ogg").writeBytes(clip2Bytes)

        val result = NoteAudioBundleExporter.exportBundle(
            noteFile = noteFile,
            audioDir = audioDir,
            outputDir = outDir,
            audioFileNames = listOf("2026-12-23_09-00-00.ogg", "2026-12-23_09-30-00.ogg")
        )

        assertTrue(result.zipFile.exists())
        assertEquals("Physics L04.zip", result.zipFile.name)
        assertEquals(listOf("2026-12-23_09-00-00.ogg", "2026-12-23_09-30-00.ogg"), result.includedAudioFiles)
        assertTrue(result.missingAudioFiles.isEmpty())

        ZipFile(result.zipFile).use { zip ->
            val entryNames = zip.entries().toList().map { it.name }.toSet()
            assertEquals(
                setOf(
                    "Physics L04.xopp",
                    "README.md",
                    "Audio/2026-12-23_09-00-00.ogg",
                    "Audio/2026-12-23_09-30-00.ogg"
                ),
                entryNames
            )
            assertArrayEquals(noteBytes, zip.getInputStream(zip.getEntry("Physics L04.xopp")).readBytes())
            assertArrayEquals(clip1Bytes, zip.getInputStream(zip.getEntry("Audio/2026-12-23_09-00-00.ogg")).readBytes())
            assertArrayEquals(clip2Bytes, zip.getInputStream(zip.getEntry("Audio/2026-12-23_09-30-00.ogg")).readBytes())

            val readme = zip.getInputStream(zip.getEntry("README.md")).bufferedReader().readText()
            assertTrue(readme.contains("Physics L04.xopp"))
            assertTrue(readme.contains("Play Object"))
            assertTrue(readme.contains("2026-12-23_09-00-00.ogg"))
            assertTrue(readme.contains("Edit → Preferences → Audio Recording → Audio folder"))
        }
    }

    @Test
    fun exportBundleRecordsMissingAudioFilesInResultAndReadme() {
        val notesDir = tempFolder.newFolder("Notes2")
        val audioDir = tempFolder.newFolder("Audio2")
        val outDir = tempFolder.newFolder("shared_notes2")

        val noteFile = File(notesDir, "Lecture.xoj").apply { writeText("xoj-data") }
        File(audioDir, "present.ogg").writeBytes(byteArrayOf(1, 2, 3))

        val result = NoteAudioBundleExporter.exportBundle(
            noteFile = noteFile,
            audioDir = audioDir,
            outputDir = outDir,
            audioFileNames = listOf("present.ogg", "missing.ogg")
        )

        assertEquals(listOf("present.ogg"), result.includedAudioFiles)
        assertEquals(listOf("missing.ogg"), result.missingAudioFiles)

        ZipFile(result.zipFile).use { zip ->
            val readme = zip.getInputStream(zip.getEntry("README.md")).bufferedReader().readText()
            assertTrue(readme.contains("Missing Audio Files"))
            assertTrue(readme.contains("missing.ogg"))
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun exportBundleRejectsPdfNotes() {
        val dir = tempFolder.newFolder("NotesPdf")
        val pdf = File(dir, "doc.pdf").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        NoteAudioBundleExporter.exportBundle(
            noteFile = pdf,
            audioDir = tempFolder.newFolder("AudioPdf"),
            outputDir = tempFolder.newFolder("OutPdf")
        )
    }

    @Test(expected = SecurityException::class)
    fun resolveSafeAudioFileRejectsTraversal() {
        val audioDir = tempFolder.newFolder("AudioSec")
        NoteAudioBundleExporter.resolveSafeAudioFile(audioDir, "../secret.ogg")
    }

    @Test(expected = SecurityException::class)
    fun resolveSafeOutputFileRejectsTraversal() {
        val outDir = tempFolder.newFolder("OutSec")
        NoteAudioBundleExporter.resolveSafeOutputFile(outDir, "../escape.zip")
    }

    @Test
    fun sanitizeZipFileNameHandlesSpecialCharsAndBlanks() {
        assertEquals("a_b_c", NoteAudioBundleExporter.sanitizeZipFileName("  a/b:c. "))
        assertEquals("note_with_audio", NoteAudioBundleExporter.sanitizeZipFileName("   ...  "))
    }
}
