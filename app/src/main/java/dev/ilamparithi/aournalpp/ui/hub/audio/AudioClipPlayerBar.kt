package dev.ilamparithi.aournalpp.ui.hub.audio

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.toColorInt
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.audio.AudioPlaybackSessionService
import dev.ilamparithi.aournalpp.data.db.IndexedAudioEntity
import dev.ilamparithi.aournalpp.ui.animation.LocalMotionPreferences
import dev.ilamparithi.aournalpp.ui.animation.M3Transitions
import dev.ilamparithi.aournalpp.utils.FormatUtils
import dev.ilamparithi.aournalpp.utils.minTouchTarget
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Display modes for the Material 3 Expressive audio player drawer.
 */
enum class AudioPlayerDrawerMode {
    MINI,
    EXPANDED,
    QUEUE
}

val AUDIO_PLAYBACK_SPEEDS: List<Float> = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

private const val SEEK_STEP_MS = 10_000L
private const val PREVIOUS_RESTART_THRESHOLD_MS = 4_000L
private const val PENDING_SEEK_TOLERANCE_MS = 250L
private const val PENDING_SEEK_TIMEOUT_NS = 600_000_000L
const val SEEK_REWIND_ANIM_MS = 320

/**
 * Pure interpolation helper for animating the seekbar smoothly back from the previous
 * clip's progress (`blendFactor = 1f`) to the new clip's live progress (`blendFactor = 0f`).
 */
fun computeTransitionSeekProgress(
    fromProgress: Float,
    liveProgress: Float,
    blendFactor: Float
): Float {
    val t = blendFactor.coerceIn(0f, 1f)
    val from = fromProgress.coerceIn(0f, 1f)
    val live = liveProgress.coerceIn(0f, 1f)
    return (from * t + live * (1f - t)).coerceIn(0f, 1f)
}

/**
 * Returns `true` when the MediaController's current position belongs to [activeClipPath]
 * and has settled after any pending seek/track switch. Prevents Binder lag from snapping
 * elapsed time and the seekbar back to the previous clip's position.
 */
fun shouldAcceptControllerPosition(
    controllerMediaId: String?,
    activeClipPath: String,
    controllerPosMs: Long,
    pendingSeekTargetMs: Long,
    elapsedSinceSeekNs: Long,
    toleranceMs: Long = PENDING_SEEK_TOLERANCE_MS,
    timeoutNs: Long = PENDING_SEEK_TIMEOUT_NS
): Boolean {
    if (controllerMediaId != activeClipPath) return false
    if (pendingSeekTargetMs < 0L) return true
    return abs(controllerPosMs - pendingSeekTargetMs) <= toleranceMs || elapsedSinceSeekNs > timeoutNs
}

/**
 * Pure helper computing remaining rewind blend factor (`1f` at start -> `0f` at end)
 * given elapsed nanoseconds and duration in milliseconds.
 */
fun computeRewindBlendFactor(
    elapsedNanos: Long,
    durationMs: Int,
    easedProgress: (Float) -> Float = { it }
): Float {
    if (durationMs <= 0) return 0f
    val raw = (elapsedNanos.coerceAtLeast(0L).toDouble() / (durationMs.toDouble() * 1_000_000.0))
        .toFloat()
        .coerceIn(0f, 1f)
    return (1f - easedProgress(raw)).coerceIn(0f, 1f)
}

/**
 * Returns `true` when the MediaController's current queue differs from [desiredQueuePaths].
 */
fun shouldReloadMediaQueue(
    currentMediaIds: List<String>,
    desiredQueuePaths: List<String>
): Boolean = currentMediaIds != desiredQueuePaths

/**
 * Pure metadata model mapped onto AndroidX Media3 [MediaMetadata] for system media controls.
 */
data class AudioMediaItemMetadata(
    val mediaId: String,
    val title: String,
    val artist: String,
    val albumTitle: String,
    val subtitle: String,
    val durationMs: Long?
)

fun buildAudioMediaItemMetadata(
    clip: IndexedAudioEntity,
    linkedGroup: AudioNoteGroup?,
    untaggedArtistLabel: String = "Untagged recording",
    defaultAlbumLabel: String = "Audio recordings"
): AudioMediaItemMetadata {
    val artist = linkedGroup?.noteTitle?.takeIf { it.isNotBlank() } ?: untaggedArtistLabel
    val album = linkedGroup?.folderName?.takeIf { it.isNotBlank() } ?: defaultAlbumLabel
    return AudioMediaItemMetadata(
        mediaId = clip.path,
        title = clip.fileName,
        artist = artist,
        albumTitle = album,
        subtitle = artist,
        durationMs = clip.durationMs.takeIf { it > 0L }
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Pure constant-velocity playback clock helper anchored to `(anchorPosMs, anchorFrameNanos)`.
 * Avoids the sawtooth velocity jitter caused by blending toward quantized ExoPlayer
 * AudioTrack/OGG buffer positions every frame, while snapping on genuine stalls or seeks.
 */
data class PlaybackClockSample(
    val positionMs: Double,
    val reanchored: Boolean
)

fun sampleContinuousPlaybackPositionMs(
    anchorPosMs: Double,
    anchorFrameNanos: Long,
    frameNanos: Long,
    playerPosMs: Long,
    playbackSpeed: Float,
    durationMs: Long,
    snapThresholdMs: Double = 500.0
): PlaybackClockSample {
    val maxMs = durationMs.coerceAtLeast(0L).toDouble()
    if (maxMs <= 0.0) return PlaybackClockSample(0.0, false)
    val elapsedSec = ((frameNanos - anchorFrameNanos) / 1_000_000_000.0).coerceAtLeast(0.0)
    val projectedMs = (anchorPosMs + elapsedSec * 1000.0 * playbackSpeed.toDouble()).coerceIn(0.0, maxMs)
    val actualMs = playerPosMs.toDouble().coerceIn(0.0, maxMs)
    return if (abs(actualMs - projectedMs) > snapThresholdMs) {
        PlaybackClockSample(positionMs = actualMs, reanchored = true)
    } else {
        PlaybackClockSample(positionMs = projectedMs, reanchored = false)
    }
}

/**
 * Exact symmetrical geometry for the M3 Expressive wavy seekbar so the vertical
 * pill handle always sits centered inside the gap between the active wave and
 * the inactive track.
 */
data class WavySeekbarLayout(
    val thumbCenterX: Float,
    val activeTrackEndX: Float,
    val inactiveTrackStartX: Float
)

fun computeWavySeekbarLayout(
    widthPx: Float,
    progress: Float,
    thumbHalfWidthPx: Float,
    gapPx: Float,
    strokeCapPx: Float
): WavySeekbarLayout {
    val safeWidth = widthPx.coerceAtLeast(1f)
    val clampedProgress = progress.coerceIn(0f, 1f)
    val minCenterX = thumbHalfWidthPx.coerceAtMost(safeWidth / 2f)
    val maxCenterX = (safeWidth - thumbHalfWidthPx).coerceAtLeast(minCenterX)
    val thumbCenterX = (minCenterX + clampedProgress * (maxCenterX - minCenterX)).coerceIn(minCenterX, maxCenterX)
    val clearHalfSpan = thumbHalfWidthPx + gapPx + strokeCapPx
    val activeTrackEndX = (thumbCenterX - clearHalfSpan).coerceAtLeast(strokeCapPx)
    val inactiveTrackStartX = (thumbCenterX + clearHalfSpan).coerceAtMost(safeWidth - strokeCapPx)
    return WavySeekbarLayout(
        thumbCenterX = thumbCenterX,
        activeTrackEndX = activeTrackEndX,
        inactiveTrackStartX = inactiveTrackStartX
    )
}

/**
 * Cycles to the next supported playback speed in [AUDIO_PLAYBACK_SPEEDS].
 */
fun nextPlaybackSpeed(currentSpeed: Float): Float {
    val idx = AUDIO_PLAYBACK_SPEEDS.indexOfFirst { kotlin.math.abs(it - currentSpeed) < 0.01f }
    return if (idx == -1) {
        1.0f
    } else {
        AUDIO_PLAYBACK_SPEEDS[(idx + 1) % AUDIO_PLAYBACK_SPEEDS.size]
    }
}

/**
 * Formats a playback speed cleanly (e.g. `1`, `1.25`, `1.5`, `0.75`, `2`).
 */
fun formatPlaybackSpeed(speed: Float): String {
    val rounded = (speed * 100f).roundToInt() / 100f
    return when {
        kotlin.math.abs(rounded - rounded.toInt()) < 0.001f -> rounded.toInt().toString()
        kotlin.math.abs(rounded * 10f - (rounded * 10f).roundToInt()) < 0.001f -> "%.1f".format(rounded)
        else -> "%.2f".format(rounded)
    }
}

/**
 * Formats concise technical metadata for an audio clip (e.g. `48 kHz · Mono · 1.6 MB`).
 * Omits sample rate or channel count when unknown/zero.
 */
fun formatAudioTechMeta(
    clip: IndexedAudioEntity,
    monoLabel: String = "Mono",
    stereoLabel: String = "Stereo"
): String {
    val parts = mutableListOf<String>()
    if (clip.sampleRateHz > 0) {
        val khz = clip.sampleRateHz / 1000.0
        val khzText = if (clip.sampleRateHz % 1000 == 0) {
            "${clip.sampleRateHz / 1000} kHz"
        } else {
            "%.1f kHz".format(khz)
        }
        parts.add(khzText)
    }
    when (clip.channels) {
        1 -> parts.add(monoLabel)
        2 -> parts.add(stereoLabel)
        else -> if (clip.channels > 2) parts.add("${clip.channels} ch")
    }
    if (clip.sizeBytes > 0L) {
        parts.add(FormatUtils.formatFileSize(clip.sizeBytes))
    }
    return parts.joinToString(" · ")
}

/**
 * Resolves the linked note group (if any) and sibling queue for [activeClip]
 * from the current [AudioFolderModel].
 */
fun resolveAudioQueueAndGroup(
    activeClip: IndexedAudioEntity,
    audioModel: AudioFolderModel
): Pair<AudioNoteGroup?, List<IndexedAudioEntity>> {
    val matchedGroup = audioModel.groups.firstOrNull { group ->
        group.clips.any { it.path == activeClip.path }
    }
    if (matchedGroup != null) {
        return matchedGroup to matchedGroup.clips
    }
    val untaggedQueue = audioModel.untagged.ifEmpty { listOf(activeClip) }
    return null to untaggedQueue
}

/**
 * Computes a bounded seek position after applying [deltaMs].
 */
fun resolveSeekPositionMs(positionMs: Long, deltaMs: Long, durationMs: Long): Long {
    val maxDuration = durationMs.coerceAtLeast(0L)
    return (positionMs + deltaMs).coerceIn(0L, maxDuration)
}

/**
 * Returns the queue index to navigate to on Previous press, or `null` when the
 * current clip should restart from `0:00`.
 */
fun resolvePreviousTrackAction(
    currentPositionMs: Long,
    currentIndex: Int,
    queueSize: Int
): Int? {
    if (queueSize <= 0) return null
    if (currentPositionMs > PREVIOUS_RESTART_THRESHOLD_MS) return null
    val safeIndex = currentIndex.coerceIn(0, queueSize - 1)
    return (safeIndex - 1 + queueSize) % queueSize
}

/**
 * Returns the next queue index to autoplay when the current clip finishes, or
 * `null` when autoplay is disabled or playback has reached the end of the queue.
 */
fun resolveNextAutoplayClipIndex(
    currentIndex: Int,
    queueSize: Int,
    autoPlayEnabled: Boolean
): Int? {
    if (!autoPlayEnabled || queueSize <= 1) return null
    val nextIndex = currentIndex + 1
    return if (nextIndex in 0 until queueSize) nextIndex else null
}

/**
 * Material 3 Expressive audio player drawer backed by AndroidX Media3 [ExoPlayer].
 *
 * Supports three modes:
 * - [AudioPlayerDrawerMode.MINI]: compact mini bar with slim top progress bar
 * - [AudioPlayerDrawerMode.EXPANDED]: full sheet with M3 Expressive wavy seekbar, morphing
 *   play/pause shape, connected tonal transport pill clusters, speed pill, and linked note banner
 * - [AudioPlayerDrawerMode.QUEUE]: expanded sheet plus a scrollable queue of sibling clips
 */
@Composable
fun AudioClipPlayerBar(
    clip: IndexedAudioEntity,
    queue: List<IndexedAudioEntity> = listOf(clip),
    linkedGroup: AudioNoteGroup? = null,
    onSelectClip: (IndexedAudioEntity) -> Unit = {},
    onOpenNote: ((AudioNoteGroup) -> Unit)? = null,
    onShareZip: ((AudioNoteGroup) -> Unit)? = null,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reduceAnimations = LocalMotionPreferences.current.reduceAnimations

    val effectiveQueue = remember(clip, queue) {
        if (queue.any { it.path == clip.path }) queue else listOf(clip) + queue
    }
    val clipIndex = remember(clip.path, effectiveQueue) {
        effectiveQueue.indexOfFirst { it.path == clip.path }.coerceAtLeast(0)
    }
    val desiredQueuePaths = remember(effectiveQueue) {
        effectiveQueue.map { it.path }
    }

    var drawerMode by remember { mutableStateOf(AudioPlayerDrawerMode.MINI) }
    var isPlaying by remember { mutableStateOf(false) }
    // Snapshot state kept inside MutableDoubleState so draw-phase lambdas read continuous 60/120fps
    // updates without recomposing the whole drawer; timestamp text reads second-granular derivedStateOf.
    val positionMsState = remember { mutableDoubleStateOf(0.0) }
    var lastLoadedPath by remember { mutableStateOf(clip.path) }
    var lastLoadedDurationMs by remember { mutableLongStateOf(clip.durationMs.coerceAtLeast(0L)) }
    var durationMs by remember { mutableLongStateOf(clip.durationMs.coerceAtLeast(0L)) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var autoPlayEnabled by rememberSaveable { mutableStateOf(true) }
    var isSeeking by remember { mutableStateOf(false) }
    val dragPreviewMsState = remember { mutableDoubleStateOf(0.0) }
    val pendingSeekTargetMs = remember { mutableLongStateOf(-1L) }
    val pendingSeekSetAtNanos = remember { mutableLongStateOf(0L) }

    // Synchronous rewind animation state (zero coroutine races on start or cancel).
    // Blend factor goes 1f -> 0f in the draw phase via withFrameNanos.
    val rewindActive = remember { mutableStateOf(false) }
    val rewindFromProgressState = remember { mutableFloatStateOf(0f) }
    val rewindBlendFactorState = remember { mutableFloatStateOf(0f) }
    var rewindToken by remember { mutableIntStateOf(0) }

    val startRewindFrom: (Float) -> Unit = { fromProgress ->
        val clampedFrom = fromProgress.coerceIn(0f, 1f)
        if (clampedFrom > 0.001f && !reduceAnimations) {
            rewindFromProgressState.floatValue = clampedFrom
            rewindBlendFactorState.floatValue = 1f
            rewindActive.value = true
            rewindToken += 1
        } else {
            rewindActive.value = false
            rewindFromProgressState.floatValue = 0f
            rewindBlendFactorState.floatValue = 0f
        }
    }

    val cancelRewindAnimation: () -> Unit = {
        rewindActive.value = false
        rewindFromProgressState.floatValue = 0f
        rewindBlendFactorState.floatValue = 0f
    }

    LaunchedEffect(rewindToken, reduceAnimations) {
        if (!rewindActive.value || reduceAnimations) {
            rewindActive.value = false
            rewindBlendFactorState.floatValue = 0f
            return@LaunchedEffect
        }
        var startFrameNanos = 0L
        while (rewindActive.value) {
            withFrameNanos { frameNanos ->
                if (!rewindActive.value) return@withFrameNanos
                if (startFrameNanos == 0L) {
                    startFrameNanos = frameNanos
                }
                val blend = computeRewindBlendFactor(
                    elapsedNanos = frameNanos - startFrameNanos,
                    durationMs = SEEK_REWIND_ANIM_MS,
                    easedProgress = M3Transitions.EmphasizedDecelerateEasing::transform
                )
                rewindBlendFactorState.floatValue = blend
                if (blend <= 0f) {
                    rewindActive.value = false
                    rewindFromProgressState.floatValue = 0f
                }
            }
        }
    }

    val untaggedArtistLabel = stringResource(R.string.audio_player_untagged_artist)
    val defaultAlbumLabel = stringResource(R.string.audio_player_default_album)

    var mediaController by remember(context) { mutableStateOf<MediaController?>(null) }

    DisposableEffect(context) {
        var disposed = false
        val sessionToken = SessionToken(
            context,
            ComponentName(context, AudioPlaybackSessionService::class.java)
        )
        val controllerFuture = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture.addListener(
            {
                if (!disposed && !controllerFuture.isCancelled) {
                    try {
                        mediaController = controllerFuture.get()
                    } catch (_: Exception) {
                        mediaController = null
                    }
                }
            },
            ContextCompat.getMainExecutor(context)
        )
        onDispose {
            disposed = true
            val controller = mediaController
            val isConfigChange = context.findActivity()?.isChangingConfigurations == true
            if (controller != null && !isConfigChange) {
                controller.stop()
                controller.clearMediaItems()
            }
            mediaController = null
            MediaController.releaseFuture(controllerFuture)
        }
    }

    val latestSpeed by rememberUpdatedState(playbackSpeed)
    val latestClip by rememberUpdatedState(clip)
    val latestQueue by rememberUpdatedState(effectiveQueue)
    val latestOnSelectClip by rememberUpdatedState(onSelectClip)
    val latestIsSeeking by rememberUpdatedState(isSeeking)

    DisposableEffect(mediaController) {
        val controller = mediaController ?: return@DisposableEffect onDispose {}
        isPlaying = controller.isPlaying
        val initialDuration = controller.duration
        if (initialDuration > 0L && initialDuration != C.TIME_UNSET) {
            durationMs = initialDuration
            lastLoadedDurationMs = initialDuration
        }
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val playerDuration = controller.duration
                if (playerDuration > 0L && playerDuration != C.TIME_UNSET) {
                    durationMs = playerDuration
                    lastLoadedDurationMs = playerDuration
                }
                if (playbackState == Player.STATE_ENDED) {
                    isPlaying = false
                    pendingSeekTargetMs.longValue = -1L
                    val finalDur = durationMs.coerceAtLeast(latestClip.durationMs.coerceAtLeast(0L))
                    if (finalDur > 0L) {
                        positionMsState.doubleValue = finalDur.toDouble()
                    }
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val newPath = mediaItem?.mediaId ?: return
                if (newPath != latestClip.path) {
                    val matched = latestQueue.firstOrNull { it.path == newPath }
                    if (matched != null) {
                        latestOnSelectClip(matched)
                    }
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK && !latestIsSeeking) {
                    val pos = newPosition.positionMs.coerceAtLeast(0L)
                    if (newPosition.mediaItemIndex == oldPosition.mediaItemIndex &&
                        controller.currentMediaItem?.mediaId == latestClip.path
                    ) {
                        val pending = pendingSeekTargetMs.longValue
                        if (pending < 0L || abs(pos - pending) > PENDING_SEEK_TOLERANCE_MS) {
                            // External seek (e.g., from lock screen or Quick Settings media controls)
                            pendingSeekTargetMs.longValue = -1L
                            pendingSeekSetAtNanos.longValue = System.nanoTime()
                            positionMsState.doubleValue = pos.toDouble()
                            cancelRewindAnimation()
                        }
                    }
                }
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                val spd = playbackParameters.speed
                if (abs(spd - latestSpeed) > 0.01f) {
                    playbackSpeed = spd
                }
            }
        }
        controller.addListener(listener)
        onDispose {
            controller.removeListener(listener)
        }
    }

    // Track switch transition: capture current visual progress before resetting so both the mini
    // progress bar and expanded wavy seekbar glide smoothly back to start with zero flash.
    LaunchedEffect(clip.path) {
        if (lastLoadedPath != clip.path) {
            val prevLiveRatio = if (lastLoadedDurationMs <= 0L) {
                0f
            } else {
                (positionMsState.doubleValue / lastLoadedDurationMs.toDouble()).toFloat().coerceIn(0f, 1f)
            }
            val currentVisualRatio = if (rewindActive.value) {
                computeTransitionSeekProgress(
                    fromProgress = rewindFromProgressState.floatValue,
                    liveProgress = prevLiveRatio,
                    blendFactor = rewindBlendFactorState.floatValue
                )
            } else {
                prevLiveRatio
            }
            lastLoadedPath = clip.path
            lastLoadedDurationMs = clip.durationMs.coerceAtLeast(0L)
            durationMs = clip.durationMs.coerceAtLeast(0L)
            positionMsState.doubleValue = 0.0
            pendingSeekTargetMs.longValue = 0L
            pendingSeekSetAtNanos.longValue = System.nanoTime()
            isSeeking = false
            startRewindFrom(currentVisualRatio)
        }
    }

    // Push autoplay preference to AudioPlaybackSessionService
    LaunchedEffect(mediaController, autoPlayEnabled) {
        val controller = mediaController ?: return@LaunchedEffect
        val args = Bundle().apply {
            putBoolean(AudioPlaybackSessionService.EXTRA_AUTOPLAY_ENABLED, autoPlayEnabled)
        }
        controller.sendCustomCommand(AudioPlaybackSessionService.COMMAND_SET_AUTOPLAY, args)
    }

    // Sync active clip & queue into the system-wired MediaSession player without restarting
    // if ExoPlayer already transitioned to this item (autoplay, lockscreen, Bluetooth next/prev).
    LaunchedEffect(mediaController, clip.path, desiredQueuePaths) {
        val controller = mediaController ?: return@LaunchedEffect
        val currentIds = (0 until controller.mediaItemCount).map { idx ->
            controller.getMediaItemAt(idx).mediaId
        }
        val needsQueueReload = shouldReloadMediaQueue(currentIds, desiredQueuePaths)
        val alreadyOnTargetClip = controller.currentMediaItem?.mediaId == clip.path

        if (needsQueueReload) {
            val mediaItems = effectiveQueue.map { item ->
                val meta = buildAudioMediaItemMetadata(
                    clip = item,
                    linkedGroup = linkedGroup,
                    untaggedArtistLabel = untaggedArtistLabel,
                    defaultAlbumLabel = defaultAlbumLabel
                )
                MediaItem.Builder()
                    .setMediaId(meta.mediaId)
                    .setUri(Uri.fromFile(File(item.path)))
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(meta.title)
                            .setDisplayTitle(meta.title)
                            .setArtist(meta.artist)
                            .setAlbumTitle(meta.albumTitle)
                            .setSubtitle(meta.subtitle)
                            .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
                            .apply {
                                if (meta.durationMs != null) {
                                    setDurationMs(meta.durationMs)
                                }
                            }
                            .build()
                    )
                    .build()
            }
            if (alreadyOnTargetClip) {
                val preservedPos = controller.currentPosition.coerceAtLeast(0L)
                val wasPlaying = controller.playWhenReady
                controller.setMediaItems(mediaItems, clipIndex, preservedPos)
                controller.setPlaybackSpeed(latestSpeed)
                controller.prepare()
                controller.playWhenReady = wasPlaying
            } else {
                controller.setMediaItems(mediaItems, clipIndex, 0L)
                controller.setPlaybackSpeed(latestSpeed)
                controller.prepare()
                controller.playWhenReady = true
            }
        } else if (!alreadyOnTargetClip) {
            controller.seekTo(clipIndex, 0L)
            controller.setPlaybackSpeed(latestSpeed)
            if (controller.playbackState == Player.STATE_IDLE) {
                controller.prepare()
            }
            controller.playWhenReady = true
        } else if (controller.playbackState == Player.STATE_IDLE) {
            controller.setPlaybackSpeed(latestSpeed)
            controller.prepare()
            controller.playWhenReady = true
        }
    }

    LaunchedEffect(mediaController, playbackSpeed) {
        mediaController?.setPlaybackSpeed(playbackSpeed)
    }

    // Pure constant-velocity wall-clock anchor driven by withFrameNanos (zero per-frame wobble/jitter)
    LaunchedEffect(mediaController, clip.path, isPlaying, isSeeking, playbackSpeed) {
        val controller = mediaController ?: return@LaunchedEffect
        if (!isPlaying || isSeeking) return@LaunchedEffect
        var anchorPosMs = positionMsState.doubleValue
        var anchorFrameNanos = 0L
        var lastSeekToken = pendingSeekSetAtNanos.longValue
        while (true) {
            withFrameNanos { frameNanos ->
                val seekToken = pendingSeekSetAtNanos.longValue
                if (anchorFrameNanos == 0L || seekToken != lastSeekToken) {
                    anchorFrameNanos = frameNanos
                    anchorPosMs = positionMsState.doubleValue
                    lastSeekToken = seekToken
                }
                val controllerMediaId = controller.currentMediaItem?.mediaId
                if (controllerMediaId != clip.path) {
                    // Only pin at 0:00 once LaunchedEffect(clip.path) has started switching to this clip.
                    // If ExoPlayer auto-advanced or switched externally before Compose recomposed with
                    // the new clip.path, preserve positionMsState so the rewind captures the real position.
                    if (pendingSeekTargetMs.longValue == 0L) {
                        positionMsState.doubleValue = 0.0
                        anchorPosMs = 0.0
                        anchorFrameNanos = frameNanos
                    }
                    return@withFrameNanos
                }
                val d = controller.duration
                if (d > 0L && d != C.TIME_UNSET && d != durationMs) {
                    durationMs = d
                    lastLoadedDurationMs = d
                }
                val effectiveDuration = durationMs.coerceAtLeast(clip.durationMs.coerceAtLeast(0L))
                val rawPos = controller.currentPosition.coerceAtLeast(0L)
                val pending = pendingSeekTargetMs.longValue
                val elapsedSinceSeekNs = frameNanos - pendingSeekSetAtNanos.longValue
                if (pending >= 0L) {
                    if (shouldAcceptControllerPosition(
                            controllerMediaId = controllerMediaId,
                            activeClipPath = clip.path,
                            controllerPosMs = rawPos,
                            pendingSeekTargetMs = pending,
                            elapsedSinceSeekNs = elapsedSinceSeekNs
                        )
                    ) {
                        pendingSeekTargetMs.longValue = -1L
                        val sample = sampleContinuousPlaybackPositionMs(
                            anchorPosMs = anchorPosMs,
                            anchorFrameNanos = anchorFrameNanos,
                            frameNanos = frameNanos,
                            playerPosMs = rawPos,
                            playbackSpeed = playbackSpeed,
                            durationMs = effectiveDuration
                        )
                        positionMsState.doubleValue = sample.positionMs
                        if (sample.reanchored) {
                            anchorPosMs = sample.positionMs
                            anchorFrameNanos = frameNanos
                        }
                    } else {
                        val elapsedSec = ((frameNanos - anchorFrameNanos) / 1_000_000_000.0).coerceAtLeast(0.0)
                        positionMsState.doubleValue = (anchorPosMs + elapsedSec * 1000.0 * playbackSpeed.toDouble())
                            .coerceIn(0.0, effectiveDuration.toDouble())
                    }
                } else {
                    val sample = sampleContinuousPlaybackPositionMs(
                        anchorPosMs = anchorPosMs,
                        anchorFrameNanos = anchorFrameNanos,
                        frameNanos = frameNanos,
                        playerPosMs = rawPos,
                        playbackSpeed = playbackSpeed,
                        durationMs = effectiveDuration
                    )
                    positionMsState.doubleValue = sample.positionMs
                    if (sample.reanchored) {
                        anchorPosMs = sample.positionMs
                        anchorFrameNanos = frameNanos
                    }
                }
            }
        }
    }

    val safeDurationMs = durationMs.coerceAtLeast(clip.durationMs.coerceAtLeast(0L))
    val pendingTrackSwitch = lastLoadedPath != clip.path
    val progressProvider: () -> Float = remember(safeDurationMs, isSeeking, pendingTrackSwitch, lastLoadedDurationMs) {
        {
            when {
                isSeeking -> {
                    if (safeDurationMs <= 0L) 0f
                    else (dragPreviewMsState.doubleValue / safeDurationMs.toDouble()).toFloat().coerceIn(0f, 1f)
                }
                pendingTrackSwitch -> {
                    val prevLive = if (lastLoadedDurationMs <= 0L) 0f
                        else (positionMsState.doubleValue / lastLoadedDurationMs.toDouble()).toFloat().coerceIn(0f, 1f)
                    if (rewindActive.value) {
                        computeTransitionSeekProgress(
                            fromProgress = rewindFromProgressState.floatValue,
                            liveProgress = prevLive,
                            blendFactor = rewindBlendFactorState.floatValue
                        )
                    } else {
                        prevLive
                    }
                }
                else -> {
                    val liveProgress = if (safeDurationMs <= 0L) 0f
                        else (positionMsState.doubleValue / safeDurationMs.toDouble()).toFloat().coerceIn(0f, 1f)
                    if (rewindActive.value) {
                        computeTransitionSeekProgress(
                            fromProgress = rewindFromProgressState.floatValue,
                            liveProgress = liveProgress,
                            blendFactor = rewindBlendFactorState.floatValue
                        )
                    } else {
                        liveProgress
                    }
                }
            }
        }
    }
    val displaySeconds by remember(safeDurationMs, isSeeking, pendingTrackSwitch) {
        derivedStateOf {
            if (pendingTrackSwitch) {
                0L
            } else {
                val pos = if (isSeeking) dragPreviewMsState.doubleValue else positionMsState.doubleValue
                (pos / 1000.0).toLong().coerceAtLeast(0L)
            }
        }
    }

    val commitSeek: (Long, Boolean) -> Unit = { target, shouldCancelRewind ->
        if (shouldCancelRewind) {
            cancelRewindAnimation()
        }
        val clamped = target.coerceIn(0L, safeDurationMs)
        pendingSeekTargetMs.longValue = clamped
        pendingSeekSetAtNanos.longValue = System.nanoTime()
        positionMsState.doubleValue = clamped.toDouble()
        mediaController?.seekTo(clamped)
    }

    val restartCurrentClipWithAnimation = {
        val currentVisual = progressProvider()
        commitSeek(0L, false)
        startRewindFrom(currentVisual)
    }

    val togglePlayPause = {
        val controller = mediaController
        if (controller != null) {
            val atEnd = controller.playbackState == Player.STATE_ENDED ||
                (!controller.isPlaying && safeDurationMs > 0L && controller.currentPosition >= safeDurationMs - 200L)
            if (atEnd) {
                restartCurrentClipWithAnimation()
                controller.play()
            } else if (controller.isPlaying) {
                controller.pause()
            } else {
                controller.play()
            }
        }
    }

    val seekRelative: (Long) -> Unit = { delta ->
        val base = if (pendingSeekTargetMs.longValue >= 0L) {
            pendingSeekTargetMs.longValue
        } else {
            mediaController?.currentPosition?.coerceAtLeast(0L) ?: 0L
        }
        commitSeek(resolveSeekPositionMs(base, delta, safeDurationMs), true)
    }

    val handlePrevious = {
        val currentPos = mediaController?.currentPosition?.coerceAtLeast(0L) ?: 0L
        val targetIdx = resolvePreviousTrackAction(
            currentPositionMs = currentPos,
            currentIndex = clipIndex,
            queueSize = effectiveQueue.size
        )
        if (targetIdx == null) {
            restartCurrentClipWithAnimation()
        } else {
            onSelectClip(effectiveQueue[targetIdx])
        }
    }

    val handleNext = {
        if (effectiveQueue.size > 1) {
            val nextIdx = (clipIndex + 1) % effectiveQueue.size
            onSelectClip(effectiveQueue[nextIdx])
        }
    }

    val handleCycleSpeed = {
        val next = nextPlaybackSpeed(playbackSpeed)
        playbackSpeed = next
        Toast.makeText(
            context,
            "Playback speed: ${formatPlaybackSpeed(next)}×",
            Toast.LENGTH_SHORT
        ).show()
    }

    val handleDismiss = {
        mediaController?.stop()
        mediaController?.clearMediaItems()
        onDismiss()
    }

    val monoLabel = stringResource(R.string.audio_player_mono)
    val stereoLabel = stringResource(R.string.audio_player_stereo)
    val clipTechMeta = remember(clip, monoLabel, stereoLabel) {
        formatAudioTechMeta(clip, monoLabel = monoLabel, stereoLabel = stereoLabel)
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .padding(horizontal = 0.dp),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            )
        ) {
            AnimatedContent(
                targetState = drawerMode == AudioPlayerDrawerMode.MINI,
                transitionSpec = {
                    if (reduceAnimations) {
                        dev.ilamparithi.aournalpp.ui.animation.M3Transitions.reducedFade<Boolean>()(this)
                    } else {
                        (fadeIn(
                            animationSpec = tween(
                                durationMillis = dev.ilamparithi.aournalpp.ui.animation.M3Transitions.TOP_LEVEL_ENTER_MS,
                                delayMillis = dev.ilamparithi.aournalpp.ui.animation.M3Transitions.TOP_LEVEL_ENTER_DELAY_MS,
                                easing = dev.ilamparithi.aournalpp.ui.animation.M3Transitions.StandardDecelerateEasing
                            )
                        ) + expandVertically(
                            animationSpec = tween(
                                durationMillis = dev.ilamparithi.aournalpp.ui.animation.M3Transitions.MEDIUM_2_MS,
                                easing = dev.ilamparithi.aournalpp.ui.animation.M3Transitions.StandardEasing
                            ),
                            expandFrom = Alignment.Bottom
                        )) togetherWith (fadeOut(
                            animationSpec = tween(
                                durationMillis = dev.ilamparithi.aournalpp.ui.animation.M3Transitions.TOP_LEVEL_EXIT_MS,
                                easing = dev.ilamparithi.aournalpp.ui.animation.M3Transitions.StandardAccelerateEasing
                            )
                        ) + shrinkVertically(
                            animationSpec = tween(
                                durationMillis = dev.ilamparithi.aournalpp.ui.animation.M3Transitions.SHORT_4_MS,
                                easing = dev.ilamparithi.aournalpp.ui.animation.M3Transitions.StandardAccelerateEasing
                            ),
                            shrinkTowards = Alignment.Bottom
                        ))
                    }
                },
                label = "audioPlayerDrawerMode"
            ) { isMini ->
                if (isMini) {
                    MiniPlayerContent(
                        clip = clip,
                        queueSize = effectiveQueue.size,
                        clipIndex = clipIndex,
                        linkedGroup = linkedGroup,
                        isPlaying = isPlaying,
                        playbackSpeed = playbackSpeed,
                        progressProvider = progressProvider,
                        displaySeconds = displaySeconds,
                        durationMs = safeDurationMs,
                        reduceAnimations = reduceAnimations,
                        onTogglePlay = togglePlayPause,
                        onRewind10 = { seekRelative(-SEEK_STEP_MS) },
                        onForward10 = { seekRelative(SEEK_STEP_MS) },
                        onPrevious = handlePrevious,
                        onNext = handleNext,
                        onCycleSpeed = handleCycleSpeed,
                        onOpenQueue = { drawerMode = AudioPlayerDrawerMode.QUEUE },
                        onExpand = { drawerMode = AudioPlayerDrawerMode.EXPANDED },
                        onDismiss = handleDismiss
                    )
                } else {
                    ExpandedPlayerContent(
                        clip = clip,
                        queue = effectiveQueue,
                        clipIndex = clipIndex,
                        linkedGroup = linkedGroup,
                        clipTechMeta = clipTechMeta,
                        isPlaying = isPlaying,
                        isQueueVisible = drawerMode == AudioPlayerDrawerMode.QUEUE,
                        progressProvider = progressProvider,
                        displaySeconds = displaySeconds,
                        durationMs = safeDurationMs,
                        playbackSpeed = playbackSpeed,
                        autoPlayEnabled = autoPlayEnabled,
                        onToggleAutoPlay = { autoPlayEnabled = it },
                        reduceAnimations = reduceAnimations,
                        onTogglePlay = togglePlayPause,
                        onSeekPreview = { ratio ->
                            cancelRewindAnimation()
                            isSeeking = true
                            dragPreviewMsState.doubleValue = ratio.coerceIn(0f, 1f).toDouble() * safeDurationMs.toDouble()
                        },
                        onSeekCommit = { ratio ->
                            val target = (ratio.coerceIn(0f, 1f) * safeDurationMs).toLong()
                            isSeeking = false
                            commitSeek(target, true)
                        },
                        onSeekCancel = {
                            isSeeking = false
                        },
                        onRewind10 = { seekRelative(-SEEK_STEP_MS) },
                        onForward10 = { seekRelative(SEEK_STEP_MS) },
                        onPrevious = handlePrevious,
                        onNext = handleNext,
                        onCycleSpeed = handleCycleSpeed,
                        onToggleQueue = {
                            drawerMode = if (drawerMode == AudioPlayerDrawerMode.QUEUE) {
                                AudioPlayerDrawerMode.EXPANDED
                            } else {
                                AudioPlayerDrawerMode.QUEUE
                            }
                        },
                        onSelectClip = onSelectClip,
                        onOpenNote = onOpenNote,
                        onShareZip = onShareZip,
                        onMinimize = { drawerMode = AudioPlayerDrawerMode.MINI },
                        onDismiss = handleDismiss
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerContent(
    clip: IndexedAudioEntity,
    queueSize: Int,
    clipIndex: Int,
    linkedGroup: AudioNoteGroup?,
    isPlaying: Boolean,
    playbackSpeed: Float,
    progressProvider: () -> Float,
    displaySeconds: Long,
    durationMs: Long,
    reduceAnimations: Boolean,
    onTogglePlay: () -> Unit,
    onRewind10: () -> Unit,
    onForward10: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onCycleSpeed: () -> Unit,
    onOpenQueue: () -> Unit,
    onExpand: () -> Unit,
    onDismiss: () -> Unit
) {
    val playCornerRadius by animateDpAsState(
        targetValue = if (isPlaying) 12.dp else 21.dp,
        animationSpec = if (reduceAnimations) snap() else spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "miniPlayMorph"
    )
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val activeColor = MaterialTheme.colorScheme.primary
    val speedText = remember(playbackSpeed) { formatPlaybackSpeed(playbackSpeed) }
    val speedCd = stringResource(R.string.cd_audio_player_speed, speedText)
    val queueToggleCd = stringResource(R.string.cd_audio_player_toggle_queue)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                var dragged = 0f
                detectVerticalDragGestures(
                    onDragStart = { dragged = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        dragged += dragAmount
                        if (dragged < -42f) {
                            onExpand()
                        }
                    }
                )
            }
    ) {
        // Slim top progress bar drawn in draw phase (zero layout pass per frame)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
        ) {
            drawRect(color = trackColor)
            val fraction = progressProvider().coerceIn(0f, 1f)
            if (fraction > 0f) {
                drawRect(
                    color = activeColor,
                    size = Size(width = size.width * fraction, height = size.height)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Row 1: Track info + Queue / Expand / Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .clickable(onClick = onExpand),
                    shape = RoundedCornerShape(11.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Headphones,
                            contentDescription = stringResource(R.string.cd_expand_audio_player),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onExpand)
                ) {
                    Text(
                        text = clip.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val subtitle = if (linkedGroup != null) {
                        "${linkedGroup.noteTitle} · ${formatAudioDuration(displaySeconds * 1000L)} / ${formatAudioDuration(durationMs)}"
                    } else {
                        stringResource(
                            R.string.audio_player_untagged_subtitle,
                            formatAudioDuration(displaySeconds * 1000L),
                            formatAudioDuration(durationMs)
                        )
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onOpenQueue,
                        modifier = Modifier
                            .size(38.dp)
                            .semantics { contentDescription = "$queueToggleCd, $queueSize" }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onExpand,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = stringResource(R.string.cd_expand_audio_player),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.cd_close_audio_player),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Row 2: Full transport controls (Speed | Prev/-10s | Play/Pause | +10s/Next | Counter)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    onClick = onCycleSpeed,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .widthIn(min = 46.dp)
                        .height(34.dp)
                        .semantics { contentDescription = speedCd }
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${speedText}×",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onPrevious,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SkipPrevious,
                                    contentDescription = stringResource(R.string.cd_audio_player_prev),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            IconButton(
                                onClick = onRewind10,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Replay10,
                                    contentDescription = stringResource(R.string.cd_audio_player_rewind_10),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = onTogglePlay,
                        shape = RoundedCornerShape(playCornerRadius),
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .size(42.dp)
                            .semantics { role = Role.Button }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = stringResource(
                                    if (isPlaying) R.string.cd_audio_player_pause else R.string.cd_audio_player_play
                                ),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onForward10,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Forward10,
                                    contentDescription = stringResource(R.string.cd_audio_player_forward_10),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            IconButton(
                                onClick = onNext,
                                enabled = queueSize > 1,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SkipNext,
                                    contentDescription = stringResource(R.string.cd_audio_player_next),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(
                                        alpha = if (queueSize > 1) 1f else 0.38f
                                    ),
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier.widthIn(min = 46.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Text(
                        text = "${clipIndex + 1} / $queueSize",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpandedPlayerContent(
    clip: IndexedAudioEntity,
    queue: List<IndexedAudioEntity>,
    clipIndex: Int,
    linkedGroup: AudioNoteGroup?,
    clipTechMeta: String,
    isPlaying: Boolean,
    isQueueVisible: Boolean,
    progressProvider: () -> Float,
    displaySeconds: Long,
    durationMs: Long,
    playbackSpeed: Float,
    autoPlayEnabled: Boolean,
    onToggleAutoPlay: (Boolean) -> Unit,
    reduceAnimations: Boolean,
    onTogglePlay: () -> Unit,
    onSeekPreview: (Float) -> Unit,
    onSeekCommit: (Float) -> Unit,
    onSeekCancel: () -> Unit,
    onRewind10: () -> Unit,
    onForward10: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleQueue: () -> Unit,
    onSelectClip: (IndexedAudioEntity) -> Unit,
    onOpenNote: ((AudioNoteGroup) -> Unit)?,
    onShareZip: ((AudioNoteGroup) -> Unit)?,
    onMinimize: () -> Unit,
    onDismiss: () -> Unit
) {
    val playCornerRadius by animateDpAsState(
        targetValue = if (isPlaying) 18.dp else 29.dp,
        animationSpec = if (reduceAnimations) snap() else spring(dampingRatio = 0.7f, stiffness = 460f),
        label = "expandedPlayMorph"
    )
    val speedText = remember(playbackSpeed) { formatPlaybackSpeed(playbackSpeed) }
    val monoLabel = stringResource(R.string.audio_player_mono)
    val stereoLabel = stringResource(R.string.audio_player_stereo)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Drag handle (tap or swipe down to minimize)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 2.dp)
                .clickable(onClick = onMinimize)
                .pointerInput(Unit) {
                    var dragged = 0f
                    detectVerticalDragGestures(
                        onDragStart = { dragged = 0f },
                        onVerticalDrag = { _, dragAmount ->
                            dragged += dragAmount
                            if (dragged > 42f) {
                                onMinimize()
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(width = 40.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f))
            )
        }

        // Top action row: Minimize | Queue (N) | Close
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(
                onClick = onMinimize
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.audio_player_minimize),
                    style = MaterialTheme.typography.labelLarge
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val queueActive = isQueueVisible
                val queueToggleCd = stringResource(R.string.cd_audio_player_toggle_queue)
                Surface(
                    onClick = onToggleQueue,
                    shape = CircleShape,
                    color = if (queueActive) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        Color.Transparent
                    },
                    border = BorderStroke(
                        1.dp,
                        if (queueActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    ),
                    modifier = Modifier.semantics {
                        contentDescription = "$queueToggleCd, ${queue.size}"
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = if (queueActive) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                        Text(
                            text = stringResource(R.string.audio_player_queue_count, queue.size),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = if (queueActive) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.minTouchTarget()
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.cd_close_audio_player),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Linked note context chip OR dashed untagged banner (no OGG pill)
        if (linkedGroup != null) {
            LinkedNoteContextBanner(
                group = linkedGroup,
                onOpenNote = onOpenNote?.let { cb -> { cb(linkedGroup) } },
                onShareZip = onShareZip?.let { cb -> { cb(linkedGroup) } }
            )
        } else {
            UntaggedRecordingBanner()
        }

        // Current track identity
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                modifier = Modifier.size(48.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Headphones,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = clip.fileName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (clipTechMeta.isNotEmpty()) {
                    Text(
                        text = clipTechMeta,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // M3 Expressive Wavy Music Progress Bar with interactive vertical pill thumb
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ExpressiveWavySeekBar(
                progressProvider = progressProvider,
                isPlaying = isPlaying,
                playbackSpeed = playbackSpeed,
                reduceAnimations = reduceAnimations,
                onSeekPreview = onSeekPreview,
                onSeekCommit = onSeekCommit,
                onSeekCancel = onSeekCancel
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatAudioDuration(displaySeconds * 1000L),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = formatAudioDuration(durationMs),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // M3 Expressive Transport Controls (Speed Pill | Connected Clusters + Morphing Play | Counter)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Speed pill
            val speedCd = stringResource(R.string.cd_audio_player_speed, speedText)
            Surface(
                onClick = onCycleSpeed,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .widthIn(min = 52.dp)
                    .height(38.dp)
                    .semantics { contentDescription = speedCd }
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${speedText}×",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            // Center transport cluster
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Connected tonal pill: Prev + -10s
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onPrevious,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.SkipPrevious,
                                contentDescription = stringResource(R.string.cd_audio_player_prev),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        IconButton(
                            onClick = onRewind10,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Replay10,
                                contentDescription = stringResource(R.string.cd_audio_player_rewind_10),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                // Morphing Expressive Play/Pause primary button
                Surface(
                    onClick = onTogglePlay,
                    shape = RoundedCornerShape(playCornerRadius),
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .size(58.dp)
                        .semantics { role = Role.Button }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = stringResource(
                                if (isPlaying) R.string.cd_audio_player_pause else R.string.cd_audio_player_play
                            ),
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                // Connected tonal pill: +10s + Next
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onForward10,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Forward10,
                                contentDescription = stringResource(R.string.cd_audio_player_forward_10),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        IconButton(
                            onClick = onNext,
                            enabled = queue.size > 1,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.SkipNext,
                                contentDescription = stringResource(R.string.cd_audio_player_next),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(
                                    alpha = if (queue.size > 1) 1f else 0.38f
                                ),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }

            // Clip counter balancing the speed pill
            Box(
                modifier = Modifier.widthIn(min = 52.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text(
                    text = "${clipIndex + 1} / ${queue.size}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Autoplay switch row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { onToggleAutoPlay(!autoPlayEnabled) }
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.audio_player_autoplay_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Switch(
                checked = autoPlayEnabled,
                onCheckedChange = onToggleAutoPlay
            )
        }

        // Expandable clip queue
        AnimatedVisibility(
            visible = isQueueVisible,
            enter = if (reduceAnimations) fadeIn(snap()) else expandVertically(spring(dampingRatio = 0.85f, stiffness = 420f)) + fadeIn(),
            exit = if (reduceAnimations) fadeOut(snap()) else shrinkVertically(spring(dampingRatio = 0.85f, stiffness = 420f)) + fadeOut()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (linkedGroup != null) {
                            stringResource(R.string.audio_player_queue_linked_title, queue.size)
                        } else {
                            stringResource(R.string.audio_player_queue_untagged_title, queue.size)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    TextButton(onClick = onToggleQueue) {
                        Text(
                            text = stringResource(R.string.audio_player_hide_queue),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 196.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    itemsIndexed(
                        items = queue,
                        key = { _, item -> item.path }
                    ) { idx, item ->
                        val isActive = item.path == clip.path
                        val itemMeta = formatAudioTechMeta(item, monoLabel = monoLabel, stereoLabel = stereoLabel)
                        Surface(
                            onClick = { onSelectClip(item) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isActive) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                Color.Transparent
                            },
                            border = if (isActive) {
                                BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                            } else {
                                null
                            }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isActive) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.surfaceContainerHighest
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isActive && isPlaying) {
                                        Icon(
                                            imageVector = Icons.Default.MusicNote,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    } else {
                                        Text(
                                            text = "${idx + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isActive) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.fileName,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (isActive) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (itemMeta.isNotEmpty()) {
                                        Text(
                                            text = itemMeta,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Text(
                                    text = formatAudioDuration(item.durationMs),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkedNoteContextBanner(
    group: AudioNoteGroup,
    onOpenNote: (() -> Unit)?,
    onShareZip: (() -> Unit)?
) {
    val defaultAccent = MaterialTheme.colorScheme.primary
    val accent = remember(group.folderColorHex, defaultAccent) {
        if (!group.folderColorHex.isNullOrBlank()) {
            try { Color(group.folderColorHex.toColorInt()) } catch (_: Exception) { defaultAccent }
        } else {
            defaultAccent
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(accent.copy(alpha = 0.14f))
                    .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(9.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Description,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = group.noteTitle,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = group.noteRelPath,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onOpenNote != null) {
                IconButton(
                    onClick = onOpenNote,
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = stringResource(R.string.cd_open_linked_note),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (onShareZip != null) {
                IconButton(
                    onClick = onShareZip,
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = stringResource(R.string.cd_share_note_audio_zip),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun UntaggedRecordingBanner() {
    val outlineColor = MaterialTheme.colorScheme.outlineVariant
    val bgColor = MaterialTheme.colorScheme.surfaceContainerLowest
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(bgColor)
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            drawRoundRect(
                color = outlineColor,
                cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx()),
                style = Stroke(
                    width = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                )
            )
        }
        Text(
            text = stringResource(R.string.audio_player_untagged_banner),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun ExpressiveWavySeekBar(
    progressProvider: () -> Float,
    isPlaying: Boolean,
    playbackSpeed: Float,
    reduceAnimations: Boolean,
    onSeekPreview: (Float) -> Unit,
    onSeekCommit: (Float) -> Unit,
    onSeekCancel: () -> Unit
) {
    val density = LocalDensity.current
    val strokeWidthPx = with(density) { 4.dp.toPx() }
    val strokeCapPx = strokeWidthPx / 2f
    val gapPx = with(density) { 6.dp.toPx() }
    val thumbIdleHalfWidthPx = with(density) { 2.dp.toPx() }
    val thumbDragHalfWidthPx = with(density) { 3.dp.toPx() }
    val thumbHeightPx = with(density) { 22.dp.toPx() }
    val waveMaxAmplitudePx = with(density) { 4.dp.toPx() }
    val wavelengthPx = with(density) { 32.dp.toPx() }
    val stopDotRadiusPx = with(density) { 2.dp.toPx() }
    val waveStepPx = with(density) { 2.dp.toPx() }
    val edgeFadePx = with(density) { 12.dp.toPx() }

    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val seekCd = stringResource(R.string.cd_audio_player_seek)

    var isDragging by remember { mutableStateOf(false) }
    val animatedAmplitude by animateFloatAsState(
        targetValue = if (isPlaying && !reduceAnimations) 1f else 0f,
        animationSpec = if (reduceAnimations) snap() else tween(durationMillis = 220),
        label = "waveAmplitude"
    )
    val animatedThumbHalfWidthPx by animateFloatAsState(
        targetValue = if (isDragging && !reduceAnimations) thumbDragHalfWidthPx else thumbIdleHalfWidthPx,
        animationSpec = if (reduceAnimations) snap() else spring(dampingRatio = 0.65f, stiffness = 520f),
        label = "thumbWidthMorph"
    )

    // Draw-phase-only wave phase state (zero recompositions during playback)
    val wavePhaseRad = remember { mutableFloatStateOf(0f) }
    val latestSpeed by rememberUpdatedState(playbackSpeed)
    LaunchedEffect(isPlaying, reduceAnimations) {
        if (!isPlaying || reduceAnimations) return@LaunchedEffect
        var lastNanos = 0L
        val radiansPerSec = (2.0 * PI).toFloat()
        while (true) {
            withFrameNanos { nanos ->
                if (lastNanos != 0L) {
                    val dt = ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
                    wavePhaseRad.floatValue = (wavePhaseRad.floatValue + dt * radiansPerSec * latestSpeed.coerceIn(0.5f, 2.5f)) % radiansPerSec
                }
                lastNanos = nanos
            }
        }
    }

    val wavePath = remember { Path() }
    val waveStroke = remember(strokeWidthPx) {
        Stroke(width = strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
    }
    val latestOnSeekPreview by rememberUpdatedState(onSeekPreview)
    val latestOnSeekCommit by rememberUpdatedState(onSeekCommit)
    val latestOnSeekCancel by rememberUpdatedState(onSeekCancel)
    val latestProgressProvider by rememberUpdatedState(progressProvider)

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp)
            .semantics {
                contentDescription = seekCd
                progressBarRangeInfo = ProgressBarRangeInfo(latestProgressProvider().coerceIn(0f, 1f), 0f..1f)
                setProgress { target ->
                    latestOnSeekCommit(target.coerceIn(0f, 1f))
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val pad = thumbIdleHalfWidthPx.coerceAtMost(w / 2f)
                    val usable = (w - 2f * pad).coerceAtLeast(1f)
                    fun toRatio(x: Float): Float = ((x - pad) / usable).coerceIn(0f, 1f)

                    isDragging = true
                    var lastRatio = toRatio(down.position.x)
                    latestOnSeekPreview(lastRatio)
                    down.consume()

                    var completed = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            completed = true
                            break
                        }
                        if (change.position.x != change.previousPosition.x) {
                            lastRatio = toRatio(change.position.x)
                            latestOnSeekPreview(lastRatio)
                            change.consume()
                        }
                    }
                    isDragging = false
                    if (completed) {
                        latestOnSeekCommit(lastRatio)
                    } else {
                        latestOnSeekCancel()
                    }
                }
            }
    ) {
        val cy = size.height / 2f
        val layout = computeWavySeekbarLayout(
            widthPx = size.width,
            progress = latestProgressProvider(),
            thumbHalfWidthPx = animatedThumbHalfWidthPx,
            gapPx = gapPx,
            strokeCapPx = strokeCapPx
        )

        // 1. Inactive track (symmetrical gap to the right of the thumb)
        val trackRightX = size.width - strokeCapPx
        if (layout.inactiveTrackStartX < trackRightX) {
            drawLine(
                color = trackColor,
                start = Offset(layout.inactiveTrackStartX, cy),
                end = Offset(trackRightX, cy),
                strokeWidth = strokeWidthPx,
                cap = StrokeCap.Round
            )
            // Subtle M3 Expressive end stop indicator dot
            if (layout.inactiveTrackStartX < trackRightX - stopDotRadiusPx * 2f) {
                drawCircle(
                    color = primaryColor,
                    radius = stopDotRadiusPx,
                    center = Offset(trackRightX, cy)
                )
            }
        }

        // 2. Active track (smooth sine wave when playing, flat when paused; exact gap left of thumb)
        val activeStartX = strokeCapPx
        val activeEndX = layout.activeTrackEndX
        if (activeEndX > activeStartX) {
            val amp = waveMaxAmplitudePx * animatedAmplitude
            if (amp <= 0.1f) {
                drawLine(
                    color = primaryColor,
                    start = Offset(activeStartX, cy),
                    end = Offset(activeEndX, cy),
                    strokeWidth = strokeWidthPx,
                    cap = StrokeCap.Round
                )
            } else {
                val freq = ((2.0 * PI) / wavelengthPx).toFloat()
                val phase = wavePhaseRad.floatValue
                wavePath.rewind()
                var x = activeStartX
                val firstFade = ((activeEndX - x) / edgeFadePx).coerceIn(0f, 1f)
                wavePath.moveTo(x, cy + sin(x * freq - phase) * amp * firstFade)
                x += waveStepPx
                while (x < activeEndX) {
                    val fade = ((activeEndX - x) / edgeFadePx).coerceIn(0f, 1f)
                    wavePath.lineTo(x, cy + sin(x * freq - phase) * amp * fade)
                    x += waveStepPx
                }
                wavePath.lineTo(activeEndX, cy)
                drawPath(path = wavePath, color = primaryColor, style = waveStroke)
            }
        }

        // 3. Vertical pill thumb handle centered precisely inside the gap
        val thumbW = animatedThumbHalfWidthPx * 2f
        drawRoundRect(
            color = primaryColor,
            topLeft = Offset(layout.thumbCenterX - animatedThumbHalfWidthPx, cy - thumbHeightPx / 2f),
            size = Size(width = thumbW, height = thumbHeightPx),
            cornerRadius = CornerRadius(animatedThumbHalfWidthPx, animatedThumbHalfWidthPx)
        )
    }
}
