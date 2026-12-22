package dev.ilamparithi.aournalpp.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AudioBridgePolicyTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun clampInputChannelsDefaultsToMonoExceptForStereo() {
        assertEquals(1, AudioBridgePolicy.clampInputChannels(1))
        assertEquals(2, AudioBridgePolicy.clampInputChannels(2))
        assertEquals(1, AudioBridgePolicy.clampInputChannels(0))
        assertEquals(1, AudioBridgePolicy.clampInputChannels(-1))
        assertEquals(1, AudioBridgePolicy.clampInputChannels(4))
    }

    @Test
    fun microphoneForegroundTypeRequiresBothRecordingAndPermission() {
        assertTrue(
            AudioBridgePolicy.shouldEnableMicrophoneForegroundType(
                isRecording = true,
                hasRecordAudioPermission = true
            )
        )
        assertFalse(
            AudioBridgePolicy.shouldEnableMicrophoneForegroundType(
                isRecording = true,
                hasRecordAudioPermission = false
            )
        )
        assertFalse(
            AudioBridgePolicy.shouldEnableMicrophoneForegroundType(
                isRecording = false,
                hasRecordAudioPermission = true
            )
        )
        assertFalse(
            AudioBridgePolicy.shouldEnableMicrophoneForegroundType(
                isRecording = false,
                hasRecordAudioPermission = false
            )
        )
    }

    @Test
    fun resolveSafeAudioSocketFileAcceptsValidChild() {
        val baseDir = tempFolder.newFolder("a_ipc")
        val sock = AudioBridgePolicy.resolveSafeAudioSocketFile(baseDir)
        assertEquals(File(baseDir.canonicalFile, "a.sock").path, sock.path)
    }

    @Test(expected = SecurityException::class)
    fun resolveSafeAudioSocketFileRejectsTraversal() {
        val baseDir = tempFolder.newFolder("a_ipc")
        AudioBridgePolicy.resolveSafeAudioSocketFile(baseDir, "../escape.sock")
    }

    @Test(expected = SecurityException::class)
    fun resolveSafeAudioSocketFileRejectsNestedPath() {
        val baseDir = tempFolder.newFolder("a_ipc")
        AudioBridgePolicy.resolveSafeAudioSocketFile(baseDir, "sub/a.sock")
    }

    @Test
    fun ensureAudioSettingsInXmlInsertsDefaultsWhenMissing() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <settings>
              <property name="defaultSaveDir" value="/notes"/>
            </settings>
        """.trimIndent()

        val updated = AudioBridgePolicy.ensureAudioSettingsInXml(
            xml = xml,
            audioFolderPath = "/notes/Audio"
        )

        assertTrue(updated.contains("""<property name="audioFolder" value="/notes/Audio"/>"""))
        assertTrue(updated.contains("""<property name="audioInputDevice" value="-1"/>"""))
        assertTrue(updated.contains("""<property name="audioOutputDevice" value="-1"/>"""))
        assertTrue(updated.contains("""<property name="audioSampleRate" value="48000.0"/>"""))
    }

    @Test
    fun ensureAudioSettingsInXmlPreservesValidCustomValues() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <settings>
              <property name="audioFolder" value="/custom/audio"/>
              <property name="audioInputDevice" value="2"/>
              <property name="audioOutputDevice" value="3"/>
              <property name="audioSampleRate" value="44100.0"/>
            </settings>
        """.trimIndent()

        val updated = AudioBridgePolicy.ensureAudioSettingsInXml(
            xml = xml,
            audioFolderPath = "/notes/Audio",
            isValidFolder = { it == "/custom/audio" }
        )

        assertTrue(updated.contains("""<property name="audioFolder" value="/custom/audio"/>"""))
        assertTrue(updated.contains("""<property name="audioInputDevice" value="2"/>"""))
        assertTrue(updated.contains("""<property name="audioOutputDevice" value="3"/>"""))
        assertTrue(updated.contains("""<property name="audioSampleRate" value="44100.0"/>"""))
    }

    @Test
    fun ensureAudioSettingsInXmlReplacesInvalidOrBlankAudioFolder() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <settings>
              <property name="audioFolder" value="/missing/old/path"/>
              <property name="audioSampleRate" value="44100.0"/>
            </settings>
        """.trimIndent()

        val updated = AudioBridgePolicy.ensureAudioSettingsInXml(
            xml = xml,
            audioFolderPath = "/notes/Audio & Voice",
            isValidFolder = { false }
        )

        assertTrue(updated.contains("""<property name="audioFolder" value="/notes/Audio &amp; Voice"/>"""))
        assertTrue(updated.contains("""<property name="audioSampleRate" value="44100.0"/>"""))
        assertTrue(updated.contains("""<property name="audioInputDevice" value="-1"/>"""))
    }

    @Test
    fun computeNotesRelativePathNormalizesAndRejectsOutsidePaths() {
        val notesDir = tempFolder.newFolder("Notes")
        val nested = File(notesDir, "Sem2/Physics.xopp").apply {
            parentFile?.mkdirs()
            writeText("note")
        }
        val rootNote = File(notesDir, "Quick.xopp").apply { writeText("note") }
        val outside = tempFolder.newFile("Outside.xopp")

        assertEquals("Sem2/Physics.xopp", AudioBridgePolicy.computeNotesRelativePath(notesDir, nested))
        assertEquals("Quick.xopp", AudioBridgePolicy.computeNotesRelativePath(notesDir, rootNote))
        assertEquals(null, AudioBridgePolicy.computeNotesRelativePath(notesDir, outside))
    }

    @Test
    fun resolveActiveNoteTagHandlesKnownSavedUntitledAndAutosave() {
        val notesDir = tempFolder.newFolder("Notes2")
        val physics = File(notesDir, "Sem2/Physics.xopp").apply {
            parentFile?.mkdirs()
            writeText("note")
        }
        val savedLater = File(notesDir, "Math/Calculus.xopp").apply {
            parentFile?.mkdirs()
            writeText("note")
        }
        File(notesDir, "Math/.Calculus.autosave.xopp").writeText("autosave")

        assertEquals(
            "Sem2/Physics.xopp",
            AudioBridgePolicy.resolveActiveNoteTag(notesDir, listOf(physics.absolutePath), "*Physics.xopp")
        )
        assertEquals(
            "Math/Calculus.xopp",
            AudioBridgePolicy.resolveActiveNoteTag(notesDir, emptyList(), savedLater.name)
        )
        assertEquals(
            null,
            AudioBridgePolicy.resolveActiveNoteTag(notesDir, listOf(physics.absolutePath), "Unsaved Document")
        )
        assertEquals(
            null,
            AudioBridgePolicy.resolveActiveNoteTag(notesDir, listOf(physics.absolutePath), "New Note")
        )
    }

    @Test
    fun resolveActiveNoteTagReturnsNullWhenBasenameIsAmbiguous() {
        val notesDir = tempFolder.newFolder("Notes3")
        File(notesDir, "Sem1/Lecture.xopp").apply {
            parentFile?.mkdirs()
            writeText("a")
        }
        File(notesDir, "Sem2/Lecture.xopp").apply {
            parentFile?.mkdirs()
            writeText("b")
        }

        assertEquals(
            null,
            AudioBridgePolicy.resolveActiveNoteTag(notesDir, emptyList(), "Lecture.xopp")
        )
    }
}
