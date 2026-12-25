package dev.ilamparithi.aournalpp.audio

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.ilamparithi.aournalpp.MainActivity
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.notifications.NotificationChannels
import dev.ilamparithi.aournalpp.notifications.NotificationIds

/**
 * Foreground [MediaSessionService] backing Aournal++ audio clip playback so Android's
 * system media controls (Quick Settings media player, lock screen controls, Bluetooth
 * / wired headset media buttons, and audio-becoming-noisy handling) stay synchronized
 * with the in-app audio player drawer.
 */
class AudioPlaybackSessionService : MediaSessionService() {

    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        NotificationChannels.ensureAll(this)

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(NotificationChannels.CHANNEL_AUDIO_PLAYBACK)
            .setChannelName(R.string.notification_channel_audio_playback_name)
            .setNotificationId(NotificationIds.AUDIO_PLAYBACK_ID)
            .build()
            .apply {
                setSmallIcon(R.drawable.ic_stat_audio)
            }
        setMediaNotificationProvider(notificationProvider)

        val exoPlayer = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(SEEK_STEP_MS)
            .setSeekForwardIncrementMs(SEEK_STEP_MS)
            .setMaxSeekToPreviousPositionMs(PREVIOUS_RESTART_THRESHOLD_MS)
            .build()
            .apply {
                pauseAtEndOfMediaItems = false
                repeatMode = Player.REPEAT_MODE_OFF
            }
        player = exoPlayer

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            NotificationIds.AUDIO_PLAYBACK_ID,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                val isOwnApp = controller.packageName == packageName
                val isAllowedController = isOwnApp ||
                    session.isMediaNotificationController(controller) ||
                    controller.isTrusted
                if (!isAllowedController) {
                    return MediaSession.ConnectionResult.reject()
                }
                val sessionCommands = if (isOwnApp) {
                    MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                        .buildUpon()
                        .add(COMMAND_SET_AUTOPLAY)
                        .build()
                } else {
                    MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                }
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(sessionCommands)
                    .setAvailablePlayerCommands(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS)
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle
            ): ListenableFuture<SessionResult> {
                if (customCommand.customAction == ACTION_SET_AUTOPLAY && controller.packageName == packageName) {
                    val autoPlayEnabled = args.getBoolean(EXTRA_AUTOPLAY_ENABLED, true)
                    session.player.let { p ->
                        if (p is ExoPlayer) {
                            p.pauseAtEndOfMediaItems = !autoPlayEnabled
                        }
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
        }

        mediaSession = MediaSession.Builder(this, exoPlayer)
            .setSessionActivity(sessionActivity)
            .setCallback(callback)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val currentPlayer = player
        if (currentPlayer == null ||
            !currentPlayer.playWhenReady ||
            currentPlayer.mediaItemCount == 0 ||
            currentPlayer.playbackState == Player.STATE_ENDED
        ) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.run {
            release()
        }
        mediaSession = null
        player?.release()
        player = null
        super.onDestroy()
    }

    companion object {
        const val SEEK_STEP_MS = 10_000L
        const val PREVIOUS_RESTART_THRESHOLD_MS = 4_000L
        const val ACTION_SET_AUTOPLAY = "dev.ilamparithi.aournalpp.audio.ACTION_SET_AUTOPLAY"
        const val EXTRA_AUTOPLAY_ENABLED = "extra_autoplay_enabled"
        val COMMAND_SET_AUTOPLAY = SessionCommand(ACTION_SET_AUTOPLAY, Bundle.EMPTY)
    }
}
