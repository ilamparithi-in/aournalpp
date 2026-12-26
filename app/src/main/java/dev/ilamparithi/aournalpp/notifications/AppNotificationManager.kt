package dev.ilamparithi.aournalpp.notifications

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.NotificationCompat.ProgressStyle
import dev.ilamparithi.aournalpp.CanvasActivity
import dev.ilamparithi.aournalpp.MainActivity
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.ui.shell.AppTab

/**
 * Android notification adapter building and posting standard NotificationCompat templates
 * across Android 8–17 without custom RemoteViews.
 *
 * Uses per-service progress notifications (never per-file worker bars), per-service error
 * notifications with collision-free PendingIntents, private lock-screen variants, and
 * ProgressStyle / Live Update promotion where supported by AndroidX and the OS.
 */
class AppNotificationManager(private val context: Context) {

    private val nm: NotificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val nmCompat: NotificationManagerCompat = NotificationManagerCompat.from(context)

    companion object {
        private const val REQ_OPEN_QUEUE = 10
        private const val REQ_OPEN_CONFLICTS = 11
        private const val REQ_OPEN_MASS_DELETION = 12
        private const val REQ_RETRY_SYNC = 13
        private const val REQ_DISMISS_ERROR = 14
        private const val REQ_CANCEL_SYNC = 15
        private const val REQ_OPEN_CANVAS = 16
        private const val REQ_OPEN_MAIN = 17
    }

    fun buildPreparingSyncNotification(cancelPendingIntent: PendingIntent? = null): Notification {
        val openQueue = openQueuePendingIntent()
        val publicVersion = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_SYNC_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_sync)
            .setContentTitle(context.getString(R.string.notification_sync_public_title))
            .build()

        val builder = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_SYNC_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_sync)
            .setContentTitle(context.getString(R.string.notification_sync_title))
            .setContentText(context.getString(R.string.notification_sync_preparing))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setColorized(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openQueue)
            .setProgress(0, 0, true)

        if (cancelPendingIntent != null) {
            builder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                context.getString(R.string.notification_action_cancel_sync),
                cancelPendingIntent
            )
        }
        return builder.build()
    }

    fun postServiceProgress(
        progress: NotificationPolicy.ServiceProgressState,
        cancelPendingIntent: PendingIntent? = null
    ) {
        val tag = NotificationIds.serviceTag(progress.serviceId)
        val openQueue = openQueuePendingIntent(progress.serviceId)
        val percent = progress.progressPercent
        val summary = context.resources.getQuantityString(
            R.plurals.notification_syncing_service_summary,
            progress.totalCount,
            progress.completedCount,
            progress.totalCount
        )
        val contentText = progress.currentFileName?.takeIf { it.isNotBlank() }?.let { file ->
            "$summary • $file"
        } ?: summary

        val publicVersion = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_SYNC_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_sync)
            .setContentTitle(context.getString(R.string.notification_sync_public_title))
            .setContentText("$percent%")
            .build()

        val builder = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_SYNC_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_sync)
            .setContentTitle(context.getString(R.string.notification_syncing_service_title, progress.serviceName))
            .setContentText(contentText)
            .setSubText("$percent%")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setColorized(false)
            .setGroup(NotificationIds.GROUP_SYNC_PROGRESS)
            .setGroupSummary(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openQueue)

        if (canPromoteOngoing()) {
            builder.setRequestPromotedOngoing(true)
            builder.setShortCriticalText("$percent%")
            builder.setStyle(
                ProgressStyle()
                    .setProgress(percent)
                    .setStyledByProgress(true)
            )
        } else {
            val isIndeterminate = progress.totalBytes <= 0L && progress.totalCount <= 0
            builder.setProgress(100, percent, isIndeterminate)
        }

        if (cancelPendingIntent != null) {
            builder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                context.getString(R.string.notification_action_cancel_sync),
                cancelPendingIntent
            )
        }

        safeNotify(tag, NotificationIds.SYNC_PROGRESS_SERVICE_ID, builder.build())
    }

    fun postProgressGroupSummary(activeServiceCount: Int) {
        val summary = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_SYNC_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_sync)
            .setContentTitle(
                context.resources.getQuantityString(
                    R.plurals.notification_sync_group_progress_title,
                    activeServiceCount,
                    activeServiceCount
                )
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setGroup(NotificationIds.GROUP_SYNC_PROGRESS)
            .setGroupSummary(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openQueuePendingIntent())
            .build()
        safeNotify(NotificationIds.TAG_GLOBAL, NotificationIds.SYNC_PROGRESS_SUMMARY_ID, summary)
    }

    fun cancelServiceProgress(serviceId: String) {
        nm.cancel(NotificationIds.serviceTag(serviceId), NotificationIds.SYNC_PROGRESS_SERVICE_ID)
    }

    fun cancelProgressGroupSummary() {
        nm.cancel(NotificationIds.TAG_GLOBAL, NotificationIds.SYNC_PROGRESS_SUMMARY_ID)
    }

    fun cancelAllProgress(activeTags: Collection<String> = emptyList()) {
        activeTags.forEach { cancelServiceProgress(it) }
        cancelProgressGroupSummary()
        nm.cancel(NotificationIds.SYNC_FOREGROUND_ID)
    }

    fun postServiceError(error: NotificationPolicy.DesiredErrorNotification) {
        val tag = NotificationIds.serviceTag(error.serviceId)
        val openQueue = openQueuePendingIntent(error.serviceId.takeIf { it != NotificationIds.TAG_GLOBAL })
        val retryIntent = retryPendingIntent(error.serviceId.takeIf { it != NotificationIds.TAG_GLOBAL })
        val dismissIntent = dismissErrorPendingIntent(error.serviceId, error.generation)

        val summaryText = error.summary.ifBlank {
            context.getString(R.string.notification_issues_failed_count, error.failedCount.coerceAtLeast(1))
        }
        val title = if (error.serviceId == NotificationIds.TAG_GLOBAL) {
            context.getString(R.string.notification_sync_interrupted_title)
        } else {
            context.getString(R.string.notification_sync_service_error_title, error.serviceName)
        }

        val publicVersion = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_SYNC_ERRORS)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setContentTitle(context.getString(R.string.notification_sync_service_error_public))
            .build()

        val builder = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_SYNC_ERRORS)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setContentTitle(title)
            .setContentText(summaryText)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setGroup(NotificationIds.GROUP_SYNC_ERRORS)
            .setGroupSummary(false)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openQueue)
            .setDeleteIntent(dismissIntent)
            .addAction(
                android.R.drawable.ic_menu_rotate,
                context.getString(R.string.action_retry),
                retryIntent
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                context.getString(R.string.action_dismiss),
                dismissIntent
            )

        if (error.details.isNotEmpty()) {
            val inbox = NotificationCompat.InboxStyle().setSummaryText(summaryText)
            error.details.take(5).forEach { inbox.addLine(it) }
            builder.setStyle(inbox)
        } else {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(summaryText))
        }

        safeNotify(tag, NotificationIds.SYNC_ERROR_SERVICE_ID, builder.build())
    }

    fun postErrorGroupSummary(errorServiceCount: Int) {
        val publicVersion = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_SYNC_ERRORS)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setContentTitle(context.getString(R.string.notification_sync_group_errors_public))
            .build()

        val summary = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_SYNC_ERRORS)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setContentTitle(
                context.resources.getQuantityString(
                    R.plurals.notification_sync_group_errors_title,
                    errorServiceCount,
                    errorServiceCount
                )
            )
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setGroup(NotificationIds.GROUP_SYNC_ERRORS)
            .setGroupSummary(true)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openQueuePendingIntent())
            .build()
        safeNotify(NotificationIds.TAG_GLOBAL, NotificationIds.SYNC_ERROR_SUMMARY_ID, summary)
    }

    fun cancelServiceError(serviceId: String) {
        nm.cancel(NotificationIds.serviceTag(serviceId), NotificationIds.SYNC_ERROR_SERVICE_ID)
    }

    fun cancelErrorGroupSummary() {
        nm.cancel(NotificationIds.TAG_GLOBAL, NotificationIds.SYNC_ERROR_SUMMARY_ID)
    }

    fun postConflicts(count: Int) {
        if (count <= 0) {
            cancelConflicts()
            return
        }
        val openConflicts = openConflictsPendingIntent()
        val desc = context.resources.getQuantityString(R.plurals.notification_conflicts_desc, count, count)
        val publicVersion = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_SYNC_ACTION_REQUIRED)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setContentTitle(context.getString(R.string.notification_conflicts_title))
            .build()

        val notification = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_SYNC_ACTION_REQUIRED)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setContentTitle(context.getString(R.string.notification_conflicts_title))
            .setContentText(desc)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setGroup(NotificationIds.GROUP_SYNC_ACTIONS)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openConflicts)
            .addAction(
                android.R.drawable.ic_menu_edit,
                context.getString(R.string.cloud_action_resolve_conflicts),
                openConflicts
            )
            .build()

        safeNotify(NotificationIds.TAG_GLOBAL, NotificationIds.SYNC_CONFLICT_ID, notification)
    }

    fun cancelConflicts() {
        nm.cancel(NotificationIds.TAG_GLOBAL, NotificationIds.SYNC_CONFLICT_ID)
    }

    fun postMassDeletionHold(hold: MassDeletionHold) {
        val tag = NotificationIds.serviceTag(hold.serviceId)
        val reviewIntent = openMassDeletionPendingIntent(hold.serviceId)
        val desc = context.resources.getQuantityString(
            R.plurals.notification_sync_mass_deletion_desc,
            hold.pendingCount,
            hold.pendingCount,
            hold.serviceName
        )
        val publicVersion = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_SYNC_ACTION_REQUIRED)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setContentTitle(context.getString(R.string.notification_sync_mass_deletion_public))
            .build()

        val notification = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_SYNC_ACTION_REQUIRED)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setContentTitle(context.getString(R.string.notification_sync_mass_deletion_title, hold.serviceName))
            .setContentText(desc)
            .setStyle(NotificationCompat.BigTextStyle().bigText(desc))
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setGroup(NotificationIds.GROUP_SYNC_ACTIONS)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(reviewIntent)
            .addAction(
                android.R.drawable.ic_menu_view,
                context.getString(R.string.notification_action_review),
                reviewIntent
            )
            .build()

        safeNotify(tag, NotificationIds.SYNC_MASS_DELETION_ID, notification)
    }

    fun cancelMassDeletionHold(serviceId: String) {
        nm.cancel(NotificationIds.serviceTag(serviceId), NotificationIds.SYNC_MASS_DELETION_ID)
    }

    fun postCompletedSummary(uploadedCount: Int) {
        if (uploadedCount <= 0) {
            cancelCompletedSummary()
            return
        }
        val text = context.resources.getQuantityString(R.plurals.backup_worker_success_files, uploadedCount, uploadedCount)
        val notification = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_SYNC_COMPLETED)
            .setSmallIcon(R.drawable.ic_stat_done)
            .setContentTitle(context.getString(R.string.notification_sync_finished_title))
            .setContentText(text)
            .setAutoCancel(true)
            .setTimeoutAfter(NotificationIds.COMPLETION_TIMEOUT_MS)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openQueuePendingIntent())
            .build()

        safeNotify(NotificationIds.TAG_GLOBAL, NotificationIds.SYNC_COMPLETED_ID, notification)
    }

    fun cancelCompletedSummary() {
        nm.cancel(NotificationIds.TAG_GLOBAL, NotificationIds.SYNC_COMPLETED_ID)
    }

    fun buildCanvasSessionNotification(contentText: String, subText: String?, syncCurrent: Int, syncTotal: Int): Notification {
        val openCanvas = Intent(context, CanvasActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NotificationIds.stableRequestCode(REQ_OPEN_CANVAS),
            openCanvas,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val publicVersion = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_CANVAS_ACTIVE)
            .setSmallIcon(R.drawable.ic_stat_canvas)
            .setContentTitle(context.getString(R.string.notification_canvas_title))
            .build()

        val builder = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_CANVAS_ACTIVE)
            .setSmallIcon(R.drawable.ic_stat_canvas)
            .setContentTitle(context.getString(R.string.notification_canvas_title))
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(pendingIntent)

        if (subText != null) {
            builder.setSubText(subText)
            if (syncTotal > 0) {
                builder.setProgress(syncTotal, syncCurrent, false)
            }
        }
        return builder.build()
    }

    fun postCanvasAlert(title: String, message: String, openMainApp: Boolean) {
        val tapIntent = if (openMainApp) {
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        } else {
            Intent(context, CanvasActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
        }
        val reqKind = if (openMainApp) REQ_OPEN_MAIN else REQ_OPEN_CANVAS
        val pendingIntent = PendingIntent.getActivity(
            context,
            NotificationIds.stableRequestCode(reqKind, NotificationIds.CANVAS_ALERT_ID.toString()),
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alert = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_CANVAS_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_canvas)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        safeNotify(NotificationIds.TAG_GLOBAL, NotificationIds.CANVAS_ALERT_ID, alert)
    }

    fun cancelCanvasAlert() {
        nm.cancel(NotificationIds.TAG_GLOBAL, NotificationIds.CANVAS_ALERT_ID)
        nm.cancel(NotificationIds.CANVAS_ALERT_ID)
    }

    fun activeTagsForId(notificationId: Int): Set<String> {
        return try {
            nm.activeNotifications
                .filter { it.id == notificationId }
                .mapNotNull { it.tag }
                .toSet()
        } catch (_: Exception) {
            emptySet()
        }
    }

    private fun canPromoteOngoing(): Boolean {
        return try {
            nmCompat.canPostPromotedNotifications()
        } catch (_: Throwable) {
            false
        }
    }

    private fun safeNotify(tag: String, id: Int, notification: Notification) {
        try {
            nm.notify(tag, id, notification)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS not granted
        }
    }

    private fun openQueuePendingIntent(serviceId: String? = null): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = "dev.ilamparithi.aournalpp.ACTION_OPEN_TRANSFER_QUEUE"
            putExtra("EXTRA_OPEN_TAB", AppTab.CLOUD.id)
            putExtra("EXTRA_CLOUD_SUBPAGE", "TRANSFER_QUEUE")
            if (serviceId != null) {
                putExtra("EXTRA_TARGET_SERVICE_ID", serviceId)
            }
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            NotificationIds.stableRequestCode(REQ_OPEN_QUEUE, serviceId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun openConflictsPendingIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = "dev.ilamparithi.aournalpp.ACTION_OPEN_CONFLICTS"
            putExtra("EXTRA_OPEN_TAB", AppTab.CLOUD.id)
            putExtra("EXTRA_CLOUD_SUBPAGE", "CONFLICT_RESOLUTION")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            NotificationIds.stableRequestCode(REQ_OPEN_CONFLICTS),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun openMassDeletionPendingIntent(serviceId: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = "dev.ilamparithi.aournalpp.ACTION_OPEN_MASS_DELETION"
            putExtra("EXTRA_OPEN_TAB", AppTab.CLOUD.id)
            putExtra("EXTRA_MASS_DELETION_SERVICE_ID", serviceId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            NotificationIds.stableRequestCode(REQ_OPEN_MASS_DELETION, serviceId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun retryPendingIntent(serviceId: String?): PendingIntent {
        val intent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_RETRY_SYNC
            if (serviceId != null) {
                putExtra(NotificationActionReceiver.EXTRA_SERVICE_ID, serviceId)
            }
        }
        return PendingIntent.getBroadcast(
            context,
            NotificationIds.stableRequestCode(REQ_RETRY_SYNC, serviceId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun dismissErrorPendingIntent(serviceId: String, generation: Long): PendingIntent {
        val intent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_DISMISS_ERROR
            putExtra(NotificationActionReceiver.EXTRA_SERVICE_ID, serviceId)
            putExtra(NotificationActionReceiver.EXTRA_ERROR_GENERATION, generation)
        }
        return PendingIntent.getBroadcast(
            context,
            NotificationIds.stableRequestCode(REQ_DISMISS_ERROR, serviceId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
