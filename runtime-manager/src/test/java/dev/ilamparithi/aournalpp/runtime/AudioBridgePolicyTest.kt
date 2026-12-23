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

        assertTrue(updated.contains("""<property name="disableAudio" value="false"/>"""))
        assertTrue(updated.contains("""<property name="audioFolder" value="/notes/Audio"/>"""))
        assertTrue(updated.contains("""<property name="audioInputDevice" value="-1"/>"""))
        assertTrue(updated.contains("""<property name="audioOutputDevice" value="-1"/>"""))
        assertTrue(updated.contains("""<property name="audioSampleRate" value="48000.0"/>"""))
        assertTrue(updated.contains("""<property name="audioGain" value="1.00"/>"""))
        assertTrue(updated.contains("""<property name="defaultSeekTime" value="5"/>"""))
    }

    @Test
    fun ensureAudioSettingsInXmlOverridesFolderAndDevicesWhilePreservingDisableFlagAndTunables() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <settings>
              <property name="disableAudio" value="true"/>
              <property name="audioFolder" value="/custom/audio"/>
              <property name="audioInputDevice" value="2"/>
              <property name="audioOutputDevice" value="3"/>
              <property name="audioSampleRate" value="44100.0"/>
              <property name="audioGain" value="2.5"/>
              <property name="defaultSeekTime" value="12"/>
            </settings>
        """.trimIndent()

        val updated = AudioBridgePolicy.ensureAudioSettingsInXml(
            xml = xml,
            audioFolderPath = "/notes/Audio"
        )

        assertTrue(updated.contains("""<property name="disableAudio" value="true"/>"""))
        assertTrue(updated.contains("""<property name="audioFolder" value="/notes/Audio"/>"""))
        assertTrue(updated.contains("""<property name="audioInputDevice" value="-1"/>"""))
        assertTrue(updated.contains("""<property name="audioOutputDevice" value="-1"/>"""))
        assertTrue(updated.contains("""<property name="audioSampleRate" value="44100.0"/>"""))
        assertTrue(updated.contains("""<property name="audioGain" value="2.5"/>"""))
        assertTrue(updated.contains("""<property name="defaultSeekTime" value="12"/>"""))
    }

    @Test
    fun ensureAudioSettingsInXmlEscapesSpecialCharsAndReplacesInvalidTunables() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <settings>
              <property name="audioFolder" value="/missing/old/path"/>
              <property name="audioSampleRate" value="999999.0"/>
              <property name="audioGain" value="-5.0"/>
              <property name="defaultSeekTime" value="0"/>
            </settings>
        """.trimIndent()

        val updated = AudioBridgePolicy.ensureAudioSettingsInXml(
            xml = xml,
            audioFolderPath = "/notes/Audio & Voice"
        )

        assertTrue(updated.contains("""<property name="disableAudio" value="false"/>"""))
        assertTrue(updated.contains("""<property name="audioFolder" value="/notes/Audio &amp; Voice"/>"""))
        assertTrue(updated.contains("""<property name="audioSampleRate" value="48000.0"/>"""))
        assertTrue(updated.contains("""<property name="audioGain" value="1.00"/>"""))
        assertTrue(updated.contains("""<property name="defaultSeekTime" value="5"/>"""))
        assertTrue(updated.contains("""<property name="audioInputDevice" value="-1"/>"""))
    }

    @Test
    fun parseAndApplyAudioSettingsInXmlKeepValuesSynchronized() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <settings>
              <property name="disableAudio" value="true"/>
              <property name="audioSampleRate" value="44100,0"/>
              <property name="audioGain" value="1,75"/>
              <property name="defaultSeekTime" value="10"/>
            </settings>
        """.trimIndent()

        val parsed = AudioBridgePolicy.parseAudioSettingsFromXml(xml)
        assertEquals(false, parsed.audioEnabled)
        assertEquals(44100, parsed.sampleRateHz)
        assertEquals(1.75, parsed.gain!!, 0.001)
        assertEquals(10, parsed.seekTimeSeconds)

        val updated = AudioBridgePolicy.applyAudioSettingsToXml(
            xml = xml,
            audioEnabled = true,
            sampleRateHz = 48000,
            gain = 3.25,
            seekTimeSeconds = 15
        )
        assertTrue(updated.contains("""<property name="disableAudio" value="false"/>"""))
        assertTrue(updated.contains("""<property name="audioSampleRate" value="48000.0"/>"""))
        assertTrue(updated.contains("""<property name="audioGain" value="3.25"/>"""))
        assertTrue(updated.contains("""<property name="defaultSeekTime" value="15"/>"""))

        val disabled = AudioBridgePolicy.applyAudioSettingsToXml(xml = updated, audioEnabled = false)
        assertTrue(disabled.contains("""<property name="disableAudio" value="true"/>"""))
    }

    @Test
    fun audioValidatorsEnforceExactBounds() {
        assertEquals(null, AudioBridgePolicy.validateSampleRate(7999))
        assertEquals(8000, AudioBridgePolicy.validateSampleRate(8000))
        assertEquals(48000, AudioBridgePolicy.validateSampleRate(48000))
        assertEquals(192000, AudioBridgePolicy.validateSampleRate(192000))
        assertEquals(null, AudioBridgePolicy.validateSampleRate(192001))

        assertEquals(null, AudioBridgePolicy.validateGain(-0.01))
        assertEquals(0.0, AudioBridgePolicy.validateGain(0.0)!!, 0.001)
        assertEquals(10.0, AudioBridgePolicy.validateGain(10.0)!!, 0.001)
        assertEquals(null, AudioBridgePolicy.validateGain(10.01))
        assertEquals(null, AudioBridgePolicy.validateGain(Double.NaN))
        assertEquals(1.0, AudioBridgePolicy.clampGain(Double.POSITIVE_INFINITY), 0.001)

        assertEquals(null, AudioBridgePolicy.validateSeekTimeSeconds(0))
        assertEquals(1, AudioBridgePolicy.validateSeekTimeSeconds(1))
        assertEquals(90, AudioBridgePolicy.validateSeekTimeSeconds(90))
        assertEquals(null, AudioBridgePolicy.validateSeekTimeSeconds(91))
        assertEquals(90, AudioBridgePolicy.clampSeekTimeSeconds(120))
        assertEquals(1, AudioBridgePolicy.clampSeekTimeSeconds(-5))

        assertEquals(null, AudioBridgePolicy.validateBitrateKbps(63))
        assertEquals(64, AudioBridgePolicy.validateBitrateKbps(64))
        assertEquals(128, AudioBridgePolicy.validateBitrateKbps(128))
        assertEquals(256, AudioBridgePolicy.validateBitrateKbps(256))
        assertEquals(null, AudioBridgePolicy.validateBitrateKbps(257))
        assertEquals(64, AudioBridgePolicy.clampBitrateKbps(32))
        assertEquals(256, AudioBridgePolicy.clampBitrateKbps(500))
    }

    @Test
    fun bitrateMapsMonotonicallyToVorbisVbrQuality() {
        assertEquals(0.0, AudioBridgePolicy.bitrateKbpsToVorbisQuality(64), 0.001)
        assertEquals(0.4, AudioBridgePolicy.bitrateKbpsToVorbisQuality(128), 0.001)
        assertEquals(0.8, AudioBridgePolicy.bitrateKbpsToVorbisQuality(256), 0.001)
        assertEquals("0.400", AudioBridgePolicy.formatVorbisQualityEnv(128))

        val qualities = AudioBridgePolicy.SUPPORTED_BITRATES_KBPS.map {
            AudioBridgePolicy.bitrateKbpsToVorbisQuality(it)
        }
        for (i in 0 until qualities.lastIndex) {
            assertTrue(qualities[i] < qualities[i + 1])
        }
        // Intermediate value interpolates strictly between adjacent presets
        val mid = AudioBridgePolicy.bitrateKbpsToVorbisQuality(144)
        assertTrue(mid > 0.4 && mid < 0.5)

        // Stepped bitrate snapping (64..256 in steps of 16 -> 11 intermediate slider steps)
        assertEquals(11, AudioBridgePolicy.BITRATE_SLIDER_STEPS)
        assertEquals(13, AudioBridgePolicy.SUPPORTED_BITRATES_KBPS.size)
        assertEquals(64, AudioBridgePolicy.snapBitrateToStep(40))
        assertEquals(128, AudioBridgePolicy.snapBitrateToStep(125))
        assertEquals(144, AudioBridgePolicy.snapBitrateToStep(140))
        assertEquals(256, AudioBridgePolicy.snapBitrateToStep(300))
    }

    @Test
    fun moveAudioFilesMovesAudioOnlyAndSkipsExistingConflicts() {
        val src = tempFolder.newFolder("audio_src")
        val dst = tempFolder.newFolder("audio_dst")
        File(src, "lecture1.ogg").writeText("audio-data-1")
        File(src, "lecture2.ogg").writeText("audio-data-2")
        File(src, "notes.xopp").writeText("keep-me")
        File(dst, "lecture2.ogg").writeText("existing-dst")

        assertEquals(2, AudioBridgePolicy.countMovableAudioFiles(src))
        val result = AudioBridgePolicy.moveAudioFiles(src, dst)
        assertEquals(AudioBridgePolicy.AudioMoveResult(movedCount = 1, skippedCount = 1, failedCount = 0), result)
        assertFalse(File(src, "lecture1.ogg").exists())
        assertEquals("audio-data-1", File(dst, "lecture1.ogg").readText())
        assertTrue(File(src, "lecture2.ogg").exists())
        assertEquals("existing-dst", File(dst, "lecture2.ogg").readText())
        assertTrue(File(src, "notes.xopp").exists())
        assertFalse(File(dst, "notes.xopp").exists())
    }

    @Test
    fun deviceSelectionAndStereoCapabilityEnforceMonoOnlyFallback() {
        val builtinMono = AudioBridgePolicy.AudioInputDeviceCandidate(
            id = 1,
            type = AudioBridgePolicy.DEVICE_TYPE_BUILTIN_MIC,
            productName = "Built-in Mic",
            channelCounts = intArrayOf(1)
        )
        val wiredHeadsetMono = AudioBridgePolicy.AudioInputDeviceCandidate(
            id = 2,
            type = AudioBridgePolicy.DEVICE_TYPE_WIRED_HEADSET,
            productName = "Wired Headset",
            channelCounts = intArrayOf(1)
        )
        val btScoMono = AudioBridgePolicy.AudioInputDeviceCandidate(
            id = 3,
            type = AudioBridgePolicy.DEVICE_TYPE_BLUETOOTH_SCO,
            productName = "BT Headset",
            channelCounts = intArrayOf(1)
        )
        val usbStereo = AudioBridgePolicy.AudioInputDeviceCandidate(
            id = 4,
            type = AudioBridgePolicy.DEVICE_TYPE_USB_HEADSET,
            productName = "USB Mic",
            channelCounts = intArrayOf(1, 2)
        )

        val devices = listOf(builtinMono, btScoMono, usbStereo, wiredHeadsetMono)

        assertEquals(
            builtinMono,
            AudioBridgePolicy.selectPreferredInputDevice(devices, AudioBridgePolicy.INPUT_DEVICE_BUILTIN_ONLY)
        )
        assertEquals(
            wiredHeadsetMono,
            AudioBridgePolicy.selectPreferredInputDevice(devices, AudioBridgePolicy.INPUT_DEVICE_HEADSET_PREFERRED)
        )
        assertEquals(
            usbStereo,
            AudioBridgePolicy.selectPreferredInputDevice(
                listOf(builtinMono, btScoMono, usbStereo),
                AudioBridgePolicy.INPUT_DEVICE_HEADSET_PREFERRED
            )
        )

        assertFalse(AudioBridgePolicy.deviceSupportsStereo(intArrayOf(1)))
        assertTrue(AudioBridgePolicy.deviceSupportsStereo(intArrayOf(1, 2)))
        assertTrue(AudioBridgePolicy.deviceSupportsStereo(intArrayOf()))

        assertEquals(1, AudioBridgePolicy.resolveEffectiveInputChannels(requestedChannels = 2, supportsStereo = false))
        assertEquals(2, AudioBridgePolicy.resolveEffectiveInputChannels(requestedChannels = 2, supportsStereo = true))
        assertEquals(1, AudioBridgePolicy.resolveEffectiveInputChannels(requestedChannels = 1, supportsStereo = true))
    }

    @Test
    fun decideMicPermissionActionHandlesAllStates() {
        assertEquals(
            AudioBridgePolicy.MicPermissionAction.ALLOW,
            AudioBridgePolicy.decideMicPermissionAction(
                hasPermission = true,
                wasRequestedBefore = true,
                shouldShowRationale = false
            )
        )
        assertEquals(
            AudioBridgePolicy.MicPermissionAction.REQUEST_RUNTIME,
            AudioBridgePolicy.decideMicPermissionAction(
                hasPermission = false,
                wasRequestedBefore = false,
                shouldShowRationale = false
            )
        )
        assertEquals(
            AudioBridgePolicy.MicPermissionAction.REQUEST_RUNTIME,
            AudioBridgePolicy.decideMicPermissionAction(
                hasPermission = false,
                wasRequestedBefore = true,
                shouldShowRationale = true
            )
        )
        assertEquals(
            AudioBridgePolicy.MicPermissionAction.OPEN_APP_SETTINGS,
            AudioBridgePolicy.decideMicPermissionAction(
                hasPermission = false,
                wasRequestedBefore = true,
                shouldShowRationale = false
            )
        )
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
