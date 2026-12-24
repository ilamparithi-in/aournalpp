package dev.ilamparithi.aournalpp.backup.worker

import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.ilamparithi.aournalpp.CanvasCommandReceiver
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.backup.engine.BackupEngine
import dev.ilamparithi.aournalpp.backup.engine.ConflictPersistenceManager
import dev.ilamparithi.aournalpp.backup.model.BackupResult
import dev.ilamparithi.aournalpp.backup.queue.FileTransferQueueManager
import dev.ilamparithi.aournalpp.backup.security.CredentialsVault
import dev.ilamparithi.aournalpp.notifications.AppNotificationManager
import dev.ilamparithi.aournalpp.notifications.NotificationChannels
import dev.ilamparithi.aournalpp.notifications.NotificationCoordinator
import dev.ilamparithi.aournalpp.notifications.NotificationIds
import dev.ilamparithi.aournalpp.notifications.SyncAlertStore
import dev.ilamparithi.aournalpp.util.AppForegroundTracker
import dev.ilamparithi.aournalpp.utils.NetworkUtils
import java.io.File

/**
 * Background WorkManager worker executing automated or on-demand multi-service sync.
 *
 * Delegates all notification rendering, per-service progress aggregation, grouping, and
 * auto-clearing to [NotificationCoordinator] and [AppNotificationManager].
 */
class BackupWorker(
    private val appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val TAG = "BackupWorker"
        const val KEY_TARGET_SERVICE_ID = "target_service_id"
        const val MIN_GLOBAL_PROGRESS_NOTIFY_INTERVAL_MS = 400L
        const val MIN_SLOT_PROGRESS_NOTIFY_INTERVAL_MS = 800L

        /**
         * Pure rate-limit gate keeping progress notification emissions safely bounded.
         */
        fun shouldEmitProgressNotification(
            nowMs: Long,
            lastGlobalNotifyMs: Long,
            lastTargetNotifyMs: Long,
            minGlobalIntervalMs: Long = MIN_GLOBAL_PROGRESS_NOTIFY_INTERVAL_MS,
            minTargetIntervalMs: Long = MIN_SLOT_PROGRESS_NOTIFY_INTERVAL_MS
        ): Boolean {
            if (lastGlobalNotifyMs != 0L && (nowMs - lastGlobalNotifyMs) < minGlobalIntervalMs) {
                return false
            }
            if (lastTargetNotifyMs != 0L && (nowMs - lastTargetNotifyMs) < minTargetIntervalMs) {
                return false
            }
            return true
        }
    }

    private val notifManager = AppNotificationManager(appContext)
    private val alertStore = SyncAlertStore.getInstance(appContext)

    override suspend fun getForegroundInfo(): ForegroundInfo {
        NotificationChannels.ensureAll(appContext)
        val cancelIntent = WorkManager.getInstance(appContext).createCancelPendingIntent(id)
        val notification = notifManager.buildPreparingSyncNotification(cancelIntent)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NotificationIds.SYNC_FOREGROUND_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NotificationIds.SYNC_FOREGROUND_ID, notification)
        }
    }

    override suspend fun doWork(): Result {
        NotificationChannels.ensureAll(appContext)
        Log.i(TAG, "Starting background cloud backup worker...")

        val vault = CredentialsVault.getInstance(appContext)
        val coordinator = NotificationCoordinator.currentInstance()
        val targetServiceId = inputData.getString(KEY_TARGET_SERVICE_ID)

        if (!vault.hasActiveEnabledServices()) {
            Log.i(TAG, "No enabled cloud services configured. Exiting background worker immediately.")
            alertStore.pruneToEnabledServices(emptySet())
            coordinator?.reconcileNow()
            BackupScheduler.updateSchedules(appContext)
            return Result.success()
        }

        if (!dev.ilamparithi.aournalpp.ui.onboarding.hasActiveStorageAccess(appContext)) {
            Log.w(TAG, "Storage access required for configured notes folder is revoked. Skipping background sync.")
            broadcastSyncProgress(null, 0, 0, false)
            return Result.success()
        }

        val prefs = BackupPreferences(appContext)
        val isOnboardingDone = dev.ilamparithi.aournalpp.runtime.AppPreferences(appContext).isOnboardingCompleted()
        val netCheck = NetworkUtils.checkSyncNetworkPreconditions(
            appContext,
            wifiOnly = if (isOnboardingDone) prefs.isWifiOnlyEnabled else false
        )
        if (!netCheck.canSync) {
            Log.i(TAG, "Network preconditions not met: ${netCheck.errorMessage}. Retrying later.")
            broadcastSyncProgress(null, 0, 0, false)
            return Result.retry()
        }

        val cancelIntent = WorkManager.getInstance(appContext).createCancelPendingIntent(id)
        coordinator?.setActiveCancelPendingIntent(cancelIntent)
        coordinator?.onSyncStarted(targetServiceId)
            ?: run {
                if (targetServiceId != null) {
                    alertStore.clearServiceError(targetServiceId)
                    notifManager.cancelServiceError(targetServiceId)
                } else {
                    alertStore.clearAllErrors()
                }
                alertStore.dismissCompletedSummary()
                notifManager.cancelCompletedSummary()
            }

        FileTransferQueueManager.setSyncActive(true)
        broadcastSyncProgress(null, 0, 0, true)

        try {
            if (AppForegroundTracker.isAppInForeground) {
                try {
                    setForeground(getForegroundInfo())
                } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                    Log.w(TAG, "Unable to promote BackupWorker to foreground; continuing normally", e)
                }
            }

            val engine = BackupEngine(appContext)
            val results: List<BackupResult> = try {
                if (targetServiceId != null) {
                    val service = vault.getAllServices().firstOrNull { it.id == targetServiceId }
                    if (service != null && service.isEnabled) {
                        listOf(
                            engine.performSync(
                                serviceConfig = service,
                                concurrency = prefs.concurrencyWorkers,
                                onProgress = { current, total, _ ->
                                    broadcastSyncProgress(service.name, current, total, true)
                                }
                            )
                        )
                    } else {
                        emptyList()
                    }
                } else {
                    engine.performMultiServiceSync(
                        concurrency = prefs.concurrencyWorkers,
                        onProgress = { current, total, currentFile ->
                            val srvName = currentFile.substringAfter("[")
                                .substringBefore("]")
                                .takeIf { currentFile.startsWith("[") }
                            broadcastSyncProgress(srvName, current, total, true)
                        }
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error executing background backup", e)
                val isTransient = NetworkUtils.isTransientNetworkException(e) ||
                    NetworkUtils.isTransientNetworkErrorMessage(e.message)
                val errKey = NotificationIds.serviceTag(targetServiceId)
                val errName = targetServiceId
                    ?.let { id -> vault.getAllServices().firstOrNull { it.id == id }?.name }
                    ?: appContext.getString(R.string.notification_sync_title)
                val summary = e.message ?: appContext.getString(R.string.notification_unexpected_error)
                coordinator?.onSyncServiceFailed(errKey, errName, summary, emptyList())
                    ?: alertStore.recordServiceError(errKey, errName, summary, emptyList())
                return if (isTransient || runAttemptCount < 3) Result.retry() else Result.failure()
            }

            // Persist detected conflicts so NotificationCoordinator updates or clears the alert cleanly
            val persistedConflicts = ConflictPersistenceManager.getInstance(appContext).getConflicts()
            val allConflicts = (results.flatMap { it.detectedConflicts } + persistedConflicts).distinctBy { it.id }
            if (allConflicts.isNotEmpty()) {
                ConflictPersistenceManager.getInstance(appContext).addConflicts(allConflicts)
            }

            // Reconcile per-service error & mass-deletion alerts from each service result
            var totalUploaded = 0
            var totalFailed = 0
            for (result in results) {
                totalUploaded += result.filesUploaded
                totalFailed += result.filesFailed

                if (result.massDeletionHalted) {
                    coordinator?.onMassDeletionHalted(
                        result.serviceId,
                        result.serviceName,
                        result.massDeletionPendingCount
                    ) ?: alertStore.recordMassDeletionHold(
                        result.serviceId,
                        result.serviceName,
                        result.massDeletionPendingCount
                    )
                } else {
                    coordinator?.onMassDeletionResolved(result.serviceId)
                        ?: alertStore.clearMassDeletionHold(result.serviceId)
                }

                if (result.filesFailed > 0 || result.errors.isNotEmpty()) {
                    val summary = appContext.getString(
                        R.string.notification_issues_failed_count,
                        maxOf(result.filesFailed, result.errors.size)
                    )
                    coordinator?.onSyncServiceFailed(
                        result.serviceId,
                        result.serviceName,
                        summary,
                        result.errors.take(5)
                    ) ?: alertStore.recordServiceError(
                        result.serviceId,
                        result.serviceName,
                        summary,
                        result.errors.take(5)
                    )
                } else {
                    alertStore.clearServiceError(result.serviceId)
                }
            }

            coordinator?.onSyncFinished(totalUploaded, totalFailed, allConflicts.isNotEmpty())
                ?: run {
                    notifManager.cancelAllProgress()
                    if (totalFailed == 0 && totalUploaded > 0 && allConflicts.isEmpty()) {
                        alertStore.recordCompletedSummary(totalUploaded)
                        notifManager.postCompletedSummary(totalUploaded)
                    }
                }

            return Result.success()
        } finally {
            coordinator?.setActiveCancelPendingIntent(null)
            FileTransferQueueManager.setSyncActive(false)
            broadcastSyncProgress(null, 0, 0, false)
        }
    }

    private fun broadcastSyncProgress(serviceName: String?, current: Int, total: Int, isSyncing: Boolean) {
        try {
            val flagFile = File(appContext.cacheDir, "sync_active.flag")
            if (isSyncing) {
                flagFile.createNewFile()
            } else {
                flagFile.delete()
            }
        } catch (_: Exception) {
        }

        try {
            val intent = Intent(CanvasCommandReceiver.ACTION_SYNC_STATE_CHANGED).apply {
                setPackage(appContext.packageName)
                putExtra(CanvasCommandReceiver.EXTRA_IS_SYNCING, isSyncing)
                putExtra(CanvasCommandReceiver.EXTRA_SERVICE_NAME, serviceName)
                putExtra(CanvasCommandReceiver.EXTRA_CURRENT_INDEX, current)
                putExtra(CanvasCommandReceiver.EXTRA_TOTAL_COUNT, total)
            }
            appContext.sendBroadcast(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to broadcast sync progress: isSyncing=$isSyncing", e)
        }
    }
}
