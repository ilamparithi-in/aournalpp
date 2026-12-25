package dev.ilamparithi.aournalpp.notifications

import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.content.Context
import dev.ilamparithi.aournalpp.R

/**
 * Registers notification channel groups and semantic channels eagerly at application startup,
 * and deletes retired legacy channels so System Settings remains uncluttered.
 */
object NotificationChannels {
    const val GROUP_CLOUD_SYNC = "group_cloud_sync"
    const val GROUP_CANVAS_SESSION = "group_canvas_session"

    const val CHANNEL_SYNC_PROGRESS = "channel_sync_progress"
    const val CHANNEL_SYNC_COMPLETED = "channel_sync_completed"
    const val CHANNEL_SYNC_ERRORS = "channel_sync_errors"
    const val CHANNEL_SYNC_ACTION_REQUIRED = "channel_sync_action_required"
    const val CHANNEL_CANVAS_ACTIVE = "channel_canvas_active"
    const val CHANNEL_CANVAS_ALERTS = "channel_canvas_alerts"
    const val CHANNEL_AUDIO_PLAYBACK = "channel_audio_playback"

    val RETIRED_CHANNEL_IDS = listOf(
        "aournal_cloud_backup_channel",
        "aournal_cloud_conflicts_channel",
        "canvas_session_channel",
        "canvas_quota_alert_channel"
    )

    fun ensureAll(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        RETIRED_CHANNEL_IDS.forEach { legacyId ->
            try {
                nm.deleteNotificationChannel(legacyId)
            } catch (_: Exception) {
            }
        }

        nm.createNotificationChannelGroups(
            listOf(
                NotificationChannelGroup(
                    GROUP_CLOUD_SYNC,
                    context.getString(R.string.notification_channel_group_cloud)
                ),
                NotificationChannelGroup(
                    GROUP_CANVAS_SESSION,
                    context.getString(R.string.notification_channel_group_canvas)
                )
            )
        )

        val channels = listOf(
            NotificationChannel(
                CHANNEL_SYNC_PROGRESS,
                context.getString(R.string.notification_channel_sync_progress_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                group = GROUP_CLOUD_SYNC
                description = context.getString(R.string.notification_channel_sync_progress_desc)
                setShowBadge(false)
            },
            NotificationChannel(
                CHANNEL_SYNC_COMPLETED,
                context.getString(R.string.notification_channel_sync_completed_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                group = GROUP_CLOUD_SYNC
                description = context.getString(R.string.notification_channel_sync_completed_desc)
                setShowBadge(false)
            },
            NotificationChannel(
                CHANNEL_SYNC_ERRORS,
                context.getString(R.string.notification_channel_sync_errors_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                group = GROUP_CLOUD_SYNC
                description = context.getString(R.string.notification_channel_sync_errors_desc)
                setShowBadge(true)
            },
            NotificationChannel(
                CHANNEL_SYNC_ACTION_REQUIRED,
                context.getString(R.string.notification_channel_sync_action_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                group = GROUP_CLOUD_SYNC
                description = context.getString(R.string.notification_channel_sync_action_desc)
                setShowBadge(true)
            },
            NotificationChannel(
                CHANNEL_CANVAS_ACTIVE,
                context.getString(R.string.notification_channel_canvas_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                group = GROUP_CANVAS_SESSION
                description = context.getString(R.string.notification_channel_canvas_desc)
                setShowBadge(false)
            },
            NotificationChannel(
                CHANNEL_CANVAS_ALERTS,
                context.getString(R.string.notification_channel_canvas_alert_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                group = GROUP_CANVAS_SESSION
                description = context.getString(R.string.notification_channel_canvas_alert_desc)
                setShowBadge(true)
            },
            NotificationChannel(
                CHANNEL_AUDIO_PLAYBACK,
                context.getString(R.string.notification_channel_audio_playback_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notification_channel_audio_playback_desc)
                setShowBadge(false)
            }
        )
        nm.createNotificationChannels(channels)
    }
}
