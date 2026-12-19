package dev.ilamparithi.aournalpp.notifications

import dev.ilamparithi.aournalpp.backup.model.TransferDirection
import dev.ilamparithi.aournalpp.backup.model.TransferItem
import dev.ilamparithi.aournalpp.backup.model.TransferStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPolicyTest {

    private fun transferItem(
        id: String,
        serviceId: String,
        serviceName: String,
        fileName: String,
        status: TransferStatus,
        transferredBytes: Long = 0L,
        totalBytes: Long = 100L,
        errorMessage: String? = null
    ) = TransferItem(
        id = id,
        serviceId = serviceId,
        serviceName = serviceName,
        localFilePath = "/tmp/$fileName",
        remotePath = "/$fileName",
        fileName = fileName,
        direction = TransferDirection.UPLOAD,
        status = status,
        transferredBytes = transferredBytes,
        totalBytes = totalBytes,
        errorMessage = errorMessage
    )

    @Test
    fun `aggregateServiceProgress groups transfers per service and never per file`() {
        val items = listOf(
            transferItem("1", "svcA", "Nextcloud", "a1.xopp", TransferStatus.COMPLETED, 100, 100),
            transferItem("2", "svcA", "Nextcloud", "a2.xopp", TransferStatus.IN_PROGRESS, 50, 100),
            transferItem("3", "svcA", "Nextcloud", "a3.xopp", TransferStatus.QUEUED, 0, 100),
            transferItem("4", "svcB", "Google Drive", "b1.xopp", TransferStatus.IN_PROGRESS, 200, 400)
        )

        val progress = NotificationPolicy.aggregateServiceProgress(items)
        assertEquals(2, progress.size)

        val svcA = progress["svcA"]!!
        assertEquals("Nextcloud", svcA.serviceName)
        assertEquals(1, svcA.completedCount)
        assertEquals(3, svcA.totalCount)
        assertEquals(150L, svcA.transferredBytes)
        assertEquals(300L, svcA.totalBytes)
        assertEquals(50, svcA.progressPercent)
        assertEquals("a2.xopp", svcA.currentFileName)

        val svcB = progress["svcB"]!!
        assertEquals(50, svcB.progressPercent)
        assertEquals("b1.xopp", svcB.currentFileName)
    }

    @Test
    fun `computeDesiredState produces per-service errors and summary when multiple services fail`() {
        val store = SyncAlertStore.createInMemoryForTesting()
        store.recordServiceError("svcA", "Nextcloud", "1 failed", listOf("note1.xopp: Timeout"), nowMs = 1000L)
        store.recordServiceError("svcB", "Drive", "2 failed", listOf("note2.xopp: 500"), nowMs = 1000L)

        val state = NotificationPolicy.computeDesiredState(
            NotificationPolicy.ReconcileInput(
                enabledServices = mapOf("svcA" to "Nextcloud", "svcB" to "Drive"),
                queueItems = emptyList(),
                unresolvedConflictCount = 0,
                alerts = store.state.value,
                isSyncRunning = false,
                nowMs = 2000L
            )
        )

        assertEquals(setOf("svcA", "svcB"), state.errorsByService.keys)
        assertTrue(state.showErrorSummary)
        assertNull(state.completedUploadedCount)
    }

    @Test
    fun `retrying or acknowledging one service clears only that service error notification`() {
        val store = SyncAlertStore.createInMemoryForTesting()
        store.recordServiceError("svcA", "Nextcloud", "Timeout", nowMs = 1000L)
        store.recordServiceError("svcB", "Drive", "Auth expired", nowMs = 1000L)

        store.acknowledgeServiceError("svcA")

        val state = NotificationPolicy.computeDesiredState(
            NotificationPolicy.ReconcileInput(
                enabledServices = mapOf("svcA" to "Nextcloud", "svcB" to "Drive"),
                queueItems = emptyList(),
                unresolvedConflictCount = 0,
                alerts = store.state.value,
                isSyncRunning = false,
                nowMs = 2000L
            )
        )

        assertEquals(setOf("svcB"), state.errorsByService.keys)
        assertFalse(state.showErrorSummary)
        assertEquals(setOf("svcA"), NotificationPolicy.tagsToCancel(setOf("svcA", "svcB"), state.errorsByService.keys))
    }

    @Test
    fun `new failure generation after user dismissal re-surfaces notification`() {
        val store = SyncAlertStore.createInMemoryForTesting()
        store.recordServiceError("svcA", "Nextcloud", "First error", nowMs = 1000L)
        val gen1 = store.state.value.serviceErrors["svcA"]!!.generation
        store.acknowledgeServiceError("svcA", gen1)

        // Same generation stays suppressed
        assertTrue(store.state.value.serviceErrors["svcA"]!!.isAcknowledged)

        // New error bumps generation and becomes visible again
        store.recordServiceError("svcA", "Nextcloud", "Second error", nowMs = 5000L)
        assertFalse(store.state.value.serviceErrors["svcA"]!!.isAcknowledged)
        assertTrue(store.state.value.serviceErrors["svcA"]!!.generation > gen1)
    }

    @Test
    fun `disabling all services clears every cloud notification immediately`() {
        val store = SyncAlertStore.createInMemoryForTesting()
        store.recordServiceError("svcA", "Nextcloud", "Failed")
        store.recordMassDeletionHold("svcA", "Nextcloud", 12)
        store.recordCompletedSummary(5)

        val state = NotificationPolicy.computeDesiredState(
            NotificationPolicy.ReconcileInput(
                enabledServices = emptyMap(),
                queueItems = listOf(
                    transferItem("1", "svcA", "Nextcloud", "a.xopp", TransferStatus.FAILED, errorMessage = "err")
                ),
                unresolvedConflictCount = 3,
                alerts = store.state.value,
                isSyncRunning = true,
                nowMs = 1000L
            )
        )

        assertTrue(state.progressByService.isEmpty())
        assertTrue(state.errorsByService.isEmpty())
        assertTrue(state.massDeletionByService.isEmpty())
        assertEquals(0, state.conflictCount)
        assertNull(state.completedUploadedCount)
    }

    @Test
    fun `completed summary expires after timeout and hides while sync or errors exist`() {
        val store = SyncAlertStore.createInMemoryForTesting()
        store.recordCompletedSummary(uploadedCount = 4, nowMs = 1000L)

        val fresh = NotificationPolicy.computeDesiredState(
            NotificationPolicy.ReconcileInput(
                enabledServices = mapOf("svcA" to "Nextcloud"),
                queueItems = emptyList(),
                unresolvedConflictCount = 0,
                alerts = store.state.value,
                isSyncRunning = false,
                nowMs = 1000L + 5_000L
            )
        )
        assertEquals(4, fresh.completedUploadedCount)

        val expired = NotificationPolicy.computeDesiredState(
            NotificationPolicy.ReconcileInput(
                enabledServices = mapOf("svcA" to "Nextcloud"),
                queueItems = emptyList(),
                unresolvedConflictCount = 0,
                alerts = store.state.value,
                isSyncRunning = false,
                nowMs = 1000L + NotificationIds.COMPLETION_TIMEOUT_MS
            )
        )
        assertNull(expired.completedUploadedCount)
    }

    @Test
    fun `stableRequestCode isolates concurrent services without collisions`() {
        val codeA = NotificationIds.stableRequestCode(13, "svc_nextcloud_1")
        val codeB = NotificationIds.stableRequestCode(13, "svc_gdrive_2")
        val dismissA = NotificationIds.stableRequestCode(14, "svc_nextcloud_1")
        assertNotEquals(codeA, codeB)
        assertNotEquals(codeA, dismissA)
        assertTrue(codeA >= 0 && codeB >= 0 && dismissA >= 0)
    }
}
