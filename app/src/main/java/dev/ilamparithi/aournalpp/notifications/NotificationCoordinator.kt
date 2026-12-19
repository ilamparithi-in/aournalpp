package dev.ilamparithi.aournalpp.notifications

import android.app.PendingIntent
import android.content.Context
import dev.ilamparithi.aournalpp.backup.engine.ConflictPersistenceManager
import dev.ilamparithi.aournalpp.backup.queue.FileTransferQueueManager
import dev.ilamparithi.aournalpp.backup.security.CredentialsVault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * Single reactive coordinator keeping Android notifications strictly synchronized with
 * queue items, unresolved conflicts, enabled cloud services, and persistent sync alerts.
 *
 * Ensures notifications automatically clear or update whenever failures are retried,
 * items are dismissed/cleared, conflicts are resolved, services are deleted, or the user
 * visits the relevant screen.
 */
class NotificationCoordinator(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val manager = AppNotificationManager(context.applicationContext)
    private val alertStore = SyncAlertStore.getInstance(context.applicationContext)
    private val vault = CredentialsVault.getInstance(context.applicationContext)
    private val conflictManager = ConflictPersistenceManager.getInstance(context.applicationContext)

    private val lastProgressNotifyMs = AtomicLong(0L)
    private var activeCancelIntent: PendingIntent? = null

    @Volatile
    private var started = false

    companion object {
        private const val MIN_PROGRESS_UPDATE_INTERVAL_MS = 450L

        @android.annotation.SuppressLint("StaticFieldLeak") // Always stores applicationContext
        @Volatile
        private var INSTANCE: NotificationCoordinator? = null

        fun init(context: Context, scope: CoroutineScope): NotificationCoordinator {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: NotificationCoordinator(context.applicationContext, scope).also {
                    INSTANCE = it
                    it.start()
                }
            }
        }

        fun getInstance(context: Context): NotificationCoordinator {
            return INSTANCE ?: throw IllegalStateException("NotificationCoordinator not initialized")
        }

        fun currentInstance(): NotificationCoordinator? = INSTANCE
    }

    fun start() {
        if (started) return
        started = true

        scope.launch {
            combine(
                FileTransferQueueManager.items,
                FileTransferQueueManager.isSyncRunning,
                conflictManager.unresolvedConflicts,
                vault.servicesFlow,
                alertStore.state
            ) { items, isRunning, conflicts, services, alerts ->
                val enabledServices = services
                    .filter { it.isEnabled }
                    .associate { it.id to it.name }
                NotificationPolicy.ReconcileInput(
                    enabledServices = enabledServices,
                    queueItems = items,
                    unresolvedConflictCount = conflicts.size,
                    alerts = alerts,
                    isSyncRunning = isRunning,
                    nowMs = System.currentTimeMillis()
                )
            }.collect { input ->
                // Prune persisted alerts for deleted/disabled services automatically
                alertStore.pruneToEnabledServices(input.enabledServices.keys)
                applyReconcile(input)
            }
        }
    }

    fun setActiveCancelPendingIntent(intent: PendingIntent?) {
        activeCancelIntent = intent
    }

    fun reconcileNow() {
        val enabledServices = vault.getAllServices()
            .filter { it.isEnabled }
            .associate { it.id to it.name }
        val input = NotificationPolicy.ReconcileInput(
            enabledServices = enabledServices,
            queueItems = FileTransferQueueManager.items.value,
            unresolvedConflictCount = conflictManager.getConflicts().size,
            alerts = alertStore.state.value,
            isSyncRunning = FileTransferQueueManager.isSyncRunning.value,
            nowMs = System.currentTimeMillis()
        )
        applyReconcile(input, bypassProgressThrottle = true)
    }

    fun onSyncStarted(serviceId: String? = null) {
        alertStore.dismissCompletedSummary()
        if (serviceId != null) {
            alertStore.clearServiceError(serviceId)
            manager.cancelServiceError(serviceId)
        } else {
            alertStore.clearAllErrors()
            manager.activeTagsForId(NotificationIds.SYNC_ERROR_SERVICE_ID).forEach {
                manager.cancelServiceError(it)
            }
            manager.cancelErrorGroupSummary()
        }
        manager.cancelCompletedSummary()
    }

    fun onRetryRequested(serviceId: String?) {
        if (serviceId != null && serviceId != NotificationIds.TAG_GLOBAL) {
            alertStore.clearServiceError(serviceId)
            manager.cancelServiceError(serviceId)
        } else {
            alertStore.clearAllErrors()
            manager.activeTagsForId(NotificationIds.SYNC_ERROR_SERVICE_ID).forEach {
                manager.cancelServiceError(it)
            }
            manager.cancelErrorGroupSummary()
        }
        reconcileNow()
    }

    fun onErrorDismissedByUser(serviceId: String, generation: Long) {
        alertStore.acknowledgeServiceError(serviceId, generation)
        manager.cancelServiceError(serviceId)
        reconcileNow()
    }

    fun onSyncServiceSucceeded(serviceId: String, uploadedCount: Int) {
        alertStore.clearServiceError(serviceId)
        alertStore.clearMassDeletionHold(serviceId)
        if (uploadedCount > 0) {
            alertStore.recordCompletedSummary(uploadedCount)
        }
        reconcileNow()
    }

    fun onSyncServiceFailed(
        serviceId: String,
        serviceName: String,
        summary: String,
        details: List<String>
    ) {
        alertStore.recordServiceError(serviceId, serviceName, summary, details)
        reconcileNow()
    }

    fun onMassDeletionHalted(
        serviceId: String,
        serviceName: String,
        pendingCount: Int,
        candidates: List<MassDeletionCandidate> = emptyList()
    ) {
        alertStore.recordMassDeletionHold(serviceId, serviceName, pendingCount, candidates)
        reconcileNow()
    }

    fun onMassDeletionResolved(serviceId: String) {
        alertStore.clearMassDeletionHold(serviceId)
        manager.cancelMassDeletionHold(serviceId)
        reconcileNow()
    }

    fun onTransferQueueOpened() {
        alertStore.dismissCompletedSummary()
        manager.cancelCompletedSummary()
    }

    fun onCanvasForegrounded() {
        manager.cancelCanvasAlert()
    }

    fun onMainAppOpened() {
        manager.cancelCanvasAlert()
    }

    fun onSyncFinished(totalUploaded: Int, totalFailed: Int, hadConflicts: Boolean) {
        activeCancelIntent = null
        val activeProgressTags = manager.activeTagsForId(NotificationIds.SYNC_PROGRESS_SERVICE_ID)
        manager.cancelAllProgress(activeProgressTags)
        if (totalFailed == 0 && totalUploaded > 0 && !hadConflicts) {
            alertStore.recordCompletedSummary(totalUploaded)
        } else if (totalFailed == 0 && totalUploaded == 0) {
            alertStore.dismissCompletedSummary()
        }
        reconcileNow()
    }

    private fun applyReconcile(
        input: NotificationPolicy.ReconcileInput,
        bypassProgressThrottle: Boolean = false
    ) {
        val desired = NotificationPolicy.computeDesiredState(input)

        // 1. Per-service Progress notifications
        val currentProgressTags = manager.activeTagsForId(NotificationIds.SYNC_PROGRESS_SERVICE_ID)
        val desiredProgressTags = desired.progressByService.keys
        NotificationPolicy.tagsToCancel(currentProgressTags, desiredProgressTags)
            .forEach { manager.cancelServiceProgress(it) }

        if (desired.progressByService.isNotEmpty()) {
            val now = System.currentTimeMillis()
            val prev = lastProgressNotifyMs.get()
            if (bypassProgressThrottle || prev == 0L || (now - prev) >= MIN_PROGRESS_UPDATE_INTERVAL_MS) {
                lastProgressNotifyMs.set(now)
                desired.progressByService.values.forEach { state ->
                    manager.postServiceProgress(state, activeCancelIntent)
                }
                if (desired.showProgressSummary) {
                    manager.postProgressGroupSummary(desired.progressByService.size)
                } else {
                    manager.cancelProgressGroupSummary()
                }
            }
        } else {
            manager.cancelProgressGroupSummary()
            lastProgressNotifyMs.set(0L)
        }

        // 2. Per-service Error notifications
        val currentErrorTags = manager.activeTagsForId(NotificationIds.SYNC_ERROR_SERVICE_ID)
        val desiredErrorTags = desired.errorsByService.keys
        NotificationPolicy.tagsToCancel(currentErrorTags, desiredErrorTags)
            .forEach { manager.cancelServiceError(it) }

        desired.errorsByService.values.forEach { err ->
            manager.postServiceError(err)
        }
        if (desired.showErrorSummary) {
            manager.postErrorGroupSummary(desired.errorsByService.size)
        } else {
            manager.cancelErrorGroupSummary()
        }

        // 3. Conflicts notification
        if (desired.conflictCount > 0) {
            manager.postConflicts(desired.conflictCount)
        } else {
            manager.cancelConflicts()
        }

        // 4. Per-service Mass Deletion holds
        val currentHoldTags = manager.activeTagsForId(NotificationIds.SYNC_MASS_DELETION_ID)
        val desiredHoldTags = desired.massDeletionByService.keys
        NotificationPolicy.tagsToCancel(currentHoldTags, desiredHoldTags)
            .forEach { manager.cancelMassDeletionHold(it) }
        desired.massDeletionByService.values.forEach { hold ->
            manager.postMassDeletionHold(hold)
        }

        // 5. Transient completion card
        val completedCount = desired.completedUploadedCount
        if (completedCount != null && completedCount > 0) {
            manager.postCompletedSummary(completedCount)
        } else {
            manager.cancelCompletedSummary()
        }
    }
}
