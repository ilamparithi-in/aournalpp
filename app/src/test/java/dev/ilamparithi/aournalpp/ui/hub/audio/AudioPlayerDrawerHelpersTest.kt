package dev.ilamparithi.aournalpp.ui.hub.audio

import dev.ilamparithi.aournalpp.data.db.IndexedAudioEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioPlayerDrawerHelpersTest {

    private fun clip(
        name: String,
        sizeBytes: Long = 1_500_000L,
        durationMs: Long = 120_000L,
        sampleRateHz: Int = 48_000,
        channels: Int = 1
    ) = IndexedAudioEntity(
        path = "/notes/Audio/$name",
        fileName = name,
        lastModifiedMs = 1_000L,
        sizeBytes = sizeBytes,
        durationMs = durationMs,
        sampleRateHz = sampleRateHz,
        channels = channels
    )

    @Test
    fun nextPlaybackSpeed_cyclesThroughSupportedSpeeds() {
        assertEquals(1.0f, nextPlaybackSpeed(0.75f), 0.001f)
        assertEquals(1.25f, nextPlaybackSpeed(1.0f), 0.001f)
        assertEquals(1.5f, nextPlaybackSpeed(1.25f), 0.001f)
        assertEquals(2.0f, nextPlaybackSpeed(1.5f), 0.001f)
        assertEquals(0.75f, nextPlaybackSpeed(2.0f), 0.001f)
        assertEquals(1.0f, nextPlaybackSpeed(3.5f), 0.001f)
    }

    @Test
    fun formatPlaybackSpeed_stripsTrailingZeros() {
        assertEquals("0.75", formatPlaybackSpeed(0.75f))
        assertEquals("1", formatPlaybackSpeed(1.0f))
        assertEquals("1.25", formatPlaybackSpeed(1.25f))
        assertEquals("1.5", formatPlaybackSpeed(1.5f))
        assertEquals("2", formatPlaybackSpeed(2.0f))
    }

    @Test
    fun formatAudioTechMeta_formatsKnownFieldsAndOmitsZeroes() {
        val full = clip("a.ogg", sizeBytes = 1024L * 1024L, sampleRateHz = 48_000, channels = 1)
        assertEquals("48 kHz · Mono · 1 MB", formatAudioTechMeta(full))

        val stereo = clip("b.ogg", sizeBytes = 512L * 1024L, sampleRateHz = 44_100, channels = 2)
        assertEquals("44.1 kHz · Stereo · 512 KB", formatAudioTechMeta(stereo))

        val minimal = clip("c.ogg", sizeBytes = 0L, sampleRateHz = 0, channels = 0)
        assertEquals("", formatAudioTechMeta(minimal))
    }

    @Test
    fun resolveSeekPositionMs_clampsToBounds() {
        assertEquals(0L, resolveSeekPositionMs(3_000L, -10_000L, 60_000L))
        assertEquals(60_000L, resolveSeekPositionMs(55_000L, 10_000L, 60_000L))
        assertEquals(25_000L, resolveSeekPositionMs(15_000L, 10_000L, 60_000L))
        assertEquals(0L, resolveSeekPositionMs(5_000L, 10_000L, 0L))
    }

    @Test
    fun resolvePreviousTrackAction_restartsPastThresholdElseWraps() {
        assertNull(resolvePreviousTrackAction(currentPositionMs = 4_500L, currentIndex = 2, queueSize = 3))
        assertEquals(1, resolvePreviousTrackAction(currentPositionMs = 2_000L, currentIndex = 2, queueSize = 3))
        assertEquals(2, resolvePreviousTrackAction(currentPositionMs = 0L, currentIndex = 0, queueSize = 3))
        assertNull(resolvePreviousTrackAction(currentPositionMs = 0L, currentIndex = 0, queueSize = 0))
    }

    @Test
    fun resolveAudioQueueAndGroup_matchesLinkedGroupOrUntaggedQueue() {
        val c1 = clip("1.ogg")
        val c2 = clip("2.ogg")
        val u1 = clip("u1.ogg")
        val group = AudioNoteGroup(
            key = "Physics/Lec1.xopp",
            notePath = "/notes/Physics/Lec1.xopp",
            noteRelPath = "Physics/Lec1.xopp",
            noteTitle = "Lec1",
            noteExtension = "xopp",
            folderName = "Physics",
            folderColorHex = "#3b82f6",
            folderIconEmoji = null,
            folderIconType = null,
            noteExistsOnDisk = true,
            clips = listOf(c1, c2),
            totalDurationMs = 240_000L,
            totalSizeBytes = 3_000_000L
        )
        val model = AudioFolderModel(
            groups = listOf(group),
            untagged = listOf(u1),
            stats = AudioFolderStats(3, 1, 1, 360_000L, 4_500_000L)
        )

        val (resolvedGroup, resolvedQueue) = resolveAudioQueueAndGroup(c2, model)
        assertEquals(group, resolvedGroup)
        assertEquals(listOf(c1, c2), resolvedQueue)

        val (untaggedGroup, untaggedQueue) = resolveAudioQueueAndGroup(u1, model)
        assertNull(untaggedGroup)
        assertEquals(listOf(u1), untaggedQueue)
    }

    @Test
    fun computeWavySeekbarLayout_keepsSymmetricalGapAroundThumb() {
        val layout = computeWavySeekbarLayout(
            widthPx = 300f,
            progress = 0.5f,
            thumbHalfWidthPx = 4f,
            gapPx = 8f,
            strokeCapPx = 3f
        )
        assertEquals(150f, layout.thumbCenterX, 0.001f)
        val leftGap = (layout.thumbCenterX - 4f) - (layout.activeTrackEndX + 3f)
        val rightGap = (layout.inactiveTrackStartX - 3f) - (layout.thumbCenterX + 4f)
        assertEquals(8f, leftGap, 0.001f)
        assertEquals(8f, rightGap, 0.001f)
        assertEquals(leftGap, rightGap, 0.001f)
    }

    @Test
    fun sampleContinuousPlaybackPositionMs_isConstantVelocityAndSnapsOnLargeDrift() {
        val anchorNs = 1_000_000_000L
        val frameNs1 = anchorNs + 16_000_000L
        val frameNs2 = anchorNs + 32_000_000L

        // Even while playerPosMs stays quantized at 1000ms, motion is exact constant velocity
        val s1 = sampleContinuousPlaybackPositionMs(
            anchorPosMs = 1000.0,
            anchorFrameNanos = anchorNs,
            frameNanos = frameNs1,
            playerPosMs = 1000L,
            playbackSpeed = 1.0f,
            durationMs = 10_000L
        )
        val s2 = sampleContinuousPlaybackPositionMs(
            anchorPosMs = 1000.0,
            anchorFrameNanos = anchorNs,
            frameNanos = frameNs2,
            playerPosMs = 1000L,
            playbackSpeed = 1.0f,
            durationMs = 10_000L
        )
        assertEquals(false, s1.reanchored)
        assertEquals(false, s2.reanchored)
        assertEquals(1016.0, s1.positionMs, 0.001)
        assertEquals(1032.0, s2.positionMs, 0.001)

        // Scales linearly with playback speed
        val fast = sampleContinuousPlaybackPositionMs(
            anchorPosMs = 1000.0,
            anchorFrameNanos = anchorNs,
            frameNanos = frameNs1,
            playerPosMs = 1000L,
            playbackSpeed = 2.0f,
            durationMs = 10_000L
        )
        assertEquals(1032.0, fast.positionMs, 0.001)

        // Snaps and requests re-anchor on genuine large drift (>500ms)
        val snapped = sampleContinuousPlaybackPositionMs(
            anchorPosMs = 1000.0,
            anchorFrameNanos = anchorNs,
            frameNanos = frameNs1,
            playerPosMs = 5000L,
            playbackSpeed = 1.0f,
            durationMs = 10_000L
        )
        assertEquals(true, snapped.reanchored)
        assertEquals(5000.0, snapped.positionMs, 0.001)
    }

    @Test
    fun resolveNextAutoplayClipIndex_advancesOnlyWhenEnabledAndNotAtEnd() {
        assertNull(resolveNextAutoplayClipIndex(currentIndex = 0, queueSize = 3, autoPlayEnabled = false))
        assertEquals(1, resolveNextAutoplayClipIndex(currentIndex = 0, queueSize = 3, autoPlayEnabled = true))
        assertEquals(2, resolveNextAutoplayClipIndex(currentIndex = 1, queueSize = 3, autoPlayEnabled = true))
        assertNull(resolveNextAutoplayClipIndex(currentIndex = 2, queueSize = 3, autoPlayEnabled = true))
        assertNull(resolveNextAutoplayClipIndex(currentIndex = 0, queueSize = 1, autoPlayEnabled = true))
    }

    @Test
    fun computeTransitionSeekProgress_blendsFromPreviousToLiveProgress() {
        // Start of rewind: holds previous clip's progress
        assertEquals(0.8f, computeTransitionSeekProgress(fromProgress = 0.8f, liveProgress = 0.0f, blendFactor = 1.0f), 0.0001f)
        // Midpoint of rewind toward a new clip already at 0.04
        assertEquals(0.42f, computeTransitionSeekProgress(fromProgress = 0.8f, liveProgress = 0.04f, blendFactor = 0.5f), 0.0001f)
        // End of rewind: hands off cleanly to live progress
        assertEquals(0.12f, computeTransitionSeekProgress(fromProgress = 0.8f, liveProgress = 0.12f, blendFactor = 0.0f), 0.0001f)
        // Clamps out-of-range inputs safely
        assertEquals(1.0f, computeTransitionSeekProgress(fromProgress = 1.5f, liveProgress = -0.2f, blendFactor = 1.2f), 0.0001f)
        assertEquals(0.0f, computeTransitionSeekProgress(fromProgress = 0.9f, liveProgress = -0.3f, blendFactor = -0.5f), 0.0001f)
    }

    @Test
    fun shouldReloadMediaQueue_detectsOrderAndMembershipChanges() {
        assertFalse(shouldReloadMediaQueue(listOf("/a.ogg", "/b.ogg"), listOf("/a.ogg", "/b.ogg")))
        assertTrue(shouldReloadMediaQueue(listOf("/a.ogg", "/b.ogg"), listOf("/b.ogg", "/a.ogg")))
        assertTrue(shouldReloadMediaQueue(listOf("/a.ogg"), listOf("/a.ogg", "/b.ogg")))
        assertTrue(shouldReloadMediaQueue(emptyList(), listOf("/a.ogg")))
    }

    @Test
    fun buildAudioMediaItemMetadata_mapsLinkedAndUntaggedClips() {
        val c1 = clip("2026-12-25.ogg", durationMs = 95_000L)
        val group = AudioNoteGroup(
            key = "Physics/Lec1.xopp",
            notePath = "/notes/Physics/Lec1.xopp",
            noteRelPath = "Physics/Lec1.xopp",
            noteTitle = "Quantum Lecture 1",
            noteExtension = "xopp",
            folderName = "Physics",
            folderColorHex = "#3b82f6",
            folderIconEmoji = null,
            folderIconType = null,
            noteExistsOnDisk = true,
            clips = listOf(c1),
            totalDurationMs = 95_000L,
            totalSizeBytes = 1_500_000L
        )
        val linked = buildAudioMediaItemMetadata(
            clip = c1,
            linkedGroup = group,
            untaggedArtistLabel = "Untagged",
            defaultAlbumLabel = "Audio"
        )
        assertEquals("/notes/Audio/2026-12-25.ogg", linked.mediaId)
        assertEquals("2026-12-25.ogg", linked.title)
        assertEquals("Quantum Lecture 1", linked.artist)
        assertEquals("Physics", linked.albumTitle)
        assertEquals("Quantum Lecture 1", linked.subtitle)
        assertEquals(95_000L, linked.durationMs)

        val unknownDurationClip = clip("raw.ogg", durationMs = 0L)
        val untagged = buildAudioMediaItemMetadata(
            clip = unknownDurationClip,
            linkedGroup = null,
            untaggedArtistLabel = "Untagged recording",
            defaultAlbumLabel = "Audio recordings"
        )
        assertEquals("Untagged recording", untagged.artist)
        assertEquals("Audio recordings", untagged.albumTitle)
        assertNull(untagged.durationMs)
    }

    @Test
    fun shouldAcceptControllerPosition_guardsAgainstStaleTrackAndPendingSeek() {
        // Rejects stale mediaId from previous track even with no pending seek or past timeout
        assertFalse(
            shouldAcceptControllerPosition(
                controllerMediaId = "/notes/Audio/a.ogg",
                activeClipPath = "/notes/Audio/b.ogg",
                controllerPosMs = 45_000L,
                pendingSeekTargetMs = -1L,
                elapsedSinceSeekNs = 900_000_000L
            )
        )
        // Accepts matching mediaId when no seek is pending
        assertTrue(
            shouldAcceptControllerPosition(
                controllerMediaId = "/notes/Audio/b.ogg",
                activeClipPath = "/notes/Audio/b.ogg",
                controllerPosMs = 1_200L,
                pendingSeekTargetMs = -1L,
                elapsedSinceSeekNs = 0L
            )
        )
        // Rejects unsettled position during pending seek before timeout
        assertFalse(
            shouldAcceptControllerPosition(
                controllerMediaId = "/notes/Audio/b.ogg",
                activeClipPath = "/notes/Audio/b.ogg",
                controllerPosMs = 45_000L,
                pendingSeekTargetMs = 0L,
                elapsedSinceSeekNs = 100_000_000L
            )
        )
        // Accepts once within tolerance
        assertTrue(
            shouldAcceptControllerPosition(
                controllerMediaId = "/notes/Audio/b.ogg",
                activeClipPath = "/notes/Audio/b.ogg",
                controllerPosMs = 120L,
                pendingSeekTargetMs = 0L,
                elapsedSinceSeekNs = 100_000_000L
            )
        )
    }

    @Test
    fun computeRewindBlendFactor_decreasesFromOneToZero() {
        assertEquals(1.0f, computeRewindBlendFactor(elapsedNanos = 0L, durationMs = 320), 0.0001f)
        assertEquals(0.5f, computeRewindBlendFactor(elapsedNanos = 160_000_000L, durationMs = 320), 0.0001f)
        assertEquals(0.0f, computeRewindBlendFactor(elapsedNanos = 320_000_000L, durationMs = 320), 0.0001f)
        assertEquals(0.0f, computeRewindBlendFactor(elapsedNanos = 500_000_000L, durationMs = 320), 0.0001f)
        assertEquals(0.0f, computeRewindBlendFactor(elapsedNanos = 50_000_000L, durationMs = 0), 0.0001f)
    }
}
