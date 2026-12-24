package dev.ilamparithi.aournalpp.ui.cloud

import dev.ilamparithi.aournalpp.backup.model.TransferDirection
import dev.ilamparithi.aournalpp.backup.model.TransferItem
import dev.ilamparithi.aournalpp.backup.model.TransferStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class QuickSyncActionTest {

    @Test
    fun `when syncing is active, tap opens active transfers`() {
        assertEquals(QuickSyncAction.OPEN_ACTIVE_TRANSFERS, resolveQuickSyncAction(isSyncing = true))
    }

    @Test
    fun `when idle, tap triggers sync`() {
        assertEquals(QuickSyncAction.TRIGGER_SYNC, resolveQuickSyncAction(isSyncing = false))
    }

    @Test
    fun `countActiveTransfers counts only in-progress and queued items`() {
        val items = listOf(
            sampleTransfer("1", TransferStatus.IN_PROGRESS),
            sampleTransfer("2", TransferStatus.QUEUED),
            sampleTransfer("3", TransferStatus.COMPLETED),
            sampleTransfer("4", TransferStatus.FAILED),
            sampleTransfer("5", TransferStatus.PAUSED),
            sampleTransfer("6", TransferStatus.CANCELLED),
            sampleTransfer("7", TransferStatus.SKIPPED)
        )
        assertEquals(2, countActiveTransfers(items))
        assertEquals(0, countActiveTransfers(emptyList()))
    }

    private fun sampleTransfer(id: String, status: TransferStatus) = TransferItem(
        id = id,
        serviceId = "svc",
        serviceName = "Service",
        localFilePath = "/tmp/note.xopp",
        remotePath = "/note.xopp",
        fileName = "note.xopp",
        direction = TransferDirection.UPLOAD,
        totalBytes = 100L,
        status = status,
        relativePath = "note.xopp"
    )
}
