package dev.ilamparithi.aournalpp.notifications

import dev.ilamparithi.aournalpp.backup.model.TransferItem
import dev.ilamparithi.aournalpp.backup.model.TransferStatus

/**
 * Pure Host-JVM notification state machine and reconciliation policy.
 *
 * Derives the exact set of per-service progress, per-service error, conflict, mass-deletion,
 * and completion notifications that should exist for the current application state.
 */
object NotificationPolicy {

    data class ServiceProgressState(
        val serviceId: String,
        val serviceName: String,
        val completedCount: Int,
        val totalCount: Int,
        val transferredBytes: Long,
        val totalBytes: Long,
        val currentFileName: String?
    ) {
        val progressPercent: Int
            get() = when {
                totalBytes > 0L -> ((transferredBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                totalCount > 0 -> ((completedCount * 100) / totalCount).coerceIn(0, 100)
                else -> 0
            }
    }

    data class DesiredErrorNotification(
        val serviceId: String,
        val serviceName: String,
        val failedCount: Int,
        val summary: String,
        val details: List<String>,
        val generation: Long
    )

    data class DesiredNotificationState(
        val progressByService: Map<String, ServiceProgressState> = emptyMap(),
        val showProgressSummary: Boolean = false,
        val errorsByService: Map<String, DesiredErrorNotification> = emptyMap(),
        val showErrorSummary: Boolean = false,
        val conflictCount: Int = 0,
        val massDeletionByService: Map<String, MassDeletionHold> = emptyMap(),
        val completedUploadedCount: Int? = null
    )

    data class ReconcileInput(
        val enabledServices: Map<String, String>, // serviceId -> displayName
        val queueItems: List<TransferItem>,
        val unresolvedConflictCount: Int,
        val alerts: SyncAlertSnapshot,
        val isSyncRunning: Boolean,
        val nowMs: Long,
        val completionTimeoutMs: Long = NotificationIds.COMPLETION_TIMEOUT_MS
    )

    /**
     * Aggregates active queue items into per-service progress snapshots (never per-file notifications).
     */
    fun aggregateServiceProgress(items: List<TransferItem>): Map<String, ServiceProgressState> {
        val activeServiceIds = items
            .filter { it.status == TransferStatus.IN_PROGRESS || it.status == TransferStatus.QUEUED }
            .map { it.serviceId }
            .toSet()

        if (activeServiceIds.isEmpty()) return emptyMap()

        val result = linkedMapOf<String, ServiceProgressState>()
        for (serviceId in activeServiceIds) {
            val serviceItems = items.filter { it.serviceId == serviceId }
            val activeItems = serviceItems.filter {
                it.status == TransferStatus.IN_PROGRESS || it.status == TransferStatus.QUEUED
            }
            val completedCount = serviceItems.count {
                it.status == TransferStatus.COMPLETED || it.status == TransferStatus.SKIPPED
            }
            val totalCount = (completedCount + activeItems.size).coerceAtLeast(1)
            val totalBytes = serviceItems.sumOf { it.totalBytes.coerceAtLeast(0L) }
            val transferredBytes = serviceItems.sumOf { item ->
                when (item.status) {
                    TransferStatus.COMPLETED, TransferStatus.SKIPPED -> item.totalBytes.coerceAtLeast(0L)
                    TransferStatus.IN_PROGRESS -> item.transferredBytes.coerceIn(0L, item.totalBytes.coerceAtLeast(item.transferredBytes))
                    else -> 0L
                }
            }
            val activeFile = activeItems.firstOrNull { it.status == TransferStatus.IN_PROGRESS }?.fileName
                ?: activeItems.firstOrNull()?.fileName
            val serviceName = serviceItems.firstOrNull()?.serviceName?.takeIf { it.isNotBlank() } ?: serviceId

            result[serviceId] = ServiceProgressState(
                serviceId = serviceId,
                serviceName = serviceName,
                completedCount = completedCount,
                totalCount = totalCount,
                transferredBytes = transferredBytes,
                totalBytes = totalBytes,
                currentFileName = activeFile
            )
        }
        return result
    }

    /**
     * Computes the exact desired notification set for all cloud backup notifications.
     * Any currently posted notification absent from the returned state must be cancelled.
     */
    fun computeDesiredState(input: ReconcileInput): DesiredNotificationState {
        if (input.enabledServices.isEmpty()) {
            return DesiredNotificationState()
        }

        val progressByService = if (input.isSyncRunning) {
            aggregateServiceProgress(input.queueItems)
                .filterKeys { it in input.enabledServices }
        } else {
            emptyMap()
        }

        // Build per-service errors combining persistent SyncAlertStore entries and FAILED queue items.
        val errors = linkedMapOf<String, DesiredErrorNotification>()
        val failedQueueByService = input.queueItems
            .filter { it.status == TransferStatus.FAILED && it.serviceId in input.enabledServices }
            .groupBy { it.serviceId }

        for ((serviceId, alert) in input.alerts.serviceErrors) {
            val isAllowed = serviceId == NotificationIds.TAG_GLOBAL || serviceId in input.enabledServices
            if (!isAllowed || alert.isAcknowledged) continue
            val queueFailures = failedQueueByService[serviceId].orEmpty()
            val mergedDetails = (alert.details + queueFailures.map { "${it.fileName}: ${it.errorMessage ?: "Failed"}" })
                .distinct()
                .take(6)
            errors[serviceId] = DesiredErrorNotification(
                serviceId = serviceId,
                serviceName = input.enabledServices[serviceId] ?: alert.serviceName,
                failedCount = maxOf(queueFailures.size, if (alert.summary.isNotBlank()) 1 else 0),
                summary = alert.summary,
                details = mergedDetails,
                generation = alert.generation
            )
        }

        for ((serviceId, failedItems) in failedQueueByService) {
            if (serviceId in errors) continue
            val serviceName = input.enabledServices[serviceId]
                ?: failedItems.firstOrNull()?.serviceName
                ?: serviceId
            errors[serviceId] = DesiredErrorNotification(
                serviceId = serviceId,
                serviceName = serviceName,
                failedCount = failedItems.size,
                summary = "",
                details = failedItems.take(6).map { "${it.fileName}: ${it.errorMessage ?: "Failed"}" },
                generation = 0L
            )
        }

        val activeHolds = input.alerts.massDeletionHolds.filterKeys { it in input.enabledServices }
        val completedFresh = !input.alerts.completedDismissed &&
            input.alerts.lastCompletedUploadedCount > 0 &&
            !input.isSyncRunning &&
            errors.isEmpty() &&
            (input.nowMs - input.alerts.lastCompletedAtMs) < input.completionTimeoutMs

        return DesiredNotificationState(
            progressByService = progressByService,
            showProgressSummary = progressByService.size >= 2,
            errorsByService = errors,
            showErrorSummary = errors.size >= 2,
            conflictCount = input.unresolvedConflictCount.coerceAtLeast(0),
            massDeletionByService = activeHolds,
            completedUploadedCount = if (completedFresh) input.alerts.lastCompletedUploadedCount else null
        )
    }

    /**
     * Computes which tags currently shown in a category should be cancelled so no stale
     * per-service notifications ever remain.
     */
    fun tagsToCancel(currentlyPostedTags: Set<String>, desiredTags: Set<String>): Set<String> {
        return currentlyPostedTags - desiredTags
    }
}
