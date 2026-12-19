package dev.ilamparithi.aournalpp.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import dev.ilamparithi.aournalpp.backup.worker.BackupScheduler

/**
 * Internal receiver handling notification actions (Retry, Dismiss Error) and swipe-to-dismiss
 * delete intents so error state clears and acknowledges immediately before background work starts.
 */
class NotificationActionReceiver : BroadcastReceiver() {
    companion object {
        private const val TAG = "NotificationActionRx"
        const val ACTION_RETRY_SYNC = "dev.ilamparithi.aournalpp.ACTION_NOTIF_RETRY_SYNC"
        const val ACTION_DISMISS_ERROR = "dev.ilamparithi.aournalpp.ACTION_NOTIF_DISMISS_ERROR"
        const val EXTRA_SERVICE_ID = "extra_service_id"
        const val EXTRA_ERROR_GENERATION = "extra_error_generation"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appContext = context.applicationContext
        val serviceId = intent.getStringExtra(EXTRA_SERVICE_ID)
        val coordinator = NotificationCoordinator.currentInstance()

        when (action) {
            ACTION_RETRY_SYNC -> {
                Log.i(TAG, "Retry action tapped for serviceId=$serviceId")
                coordinator?.onRetryRequested(serviceId)
                    ?: run {
                        SyncAlertStore.getInstance(appContext).let { store ->
                            if (serviceId != null) store.clearServiceError(serviceId) else store.clearAllErrors()
                        }
                        AppNotificationManager(appContext).cancelServiceError(NotificationIds.serviceTag(serviceId))
                    }
                val targetId = serviceId?.takeIf { it != NotificationIds.TAG_GLOBAL }
                BackupScheduler.triggerImmediateSync(
                    context = appContext,
                    wifiOnly = false,
                    targetServiceId = targetId
                )
            }
            ACTION_DISMISS_ERROR -> {
                val generation = intent.getLongExtra(EXTRA_ERROR_GENERATION, 0L)
                val normalizedId = NotificationIds.serviceTag(serviceId)
                Log.i(TAG, "Dismiss/swipe error notification for serviceId=$normalizedId gen=$generation")
                coordinator?.onErrorDismissedByUser(normalizedId, generation)
                    ?: run {
                        SyncAlertStore.getInstance(appContext).acknowledgeServiceError(normalizedId, generation)
                        AppNotificationManager(appContext).cancelServiceError(normalizedId)
                    }
            }
        }
    }
}
