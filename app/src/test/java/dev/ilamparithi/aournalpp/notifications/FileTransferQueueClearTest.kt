package dev.ilamparithi.aournalpp.notifications

import dev.ilamparithi.aournalpp.backup.model.TransferDirection
import dev.ilamparithi.aournalpp.backup.model.TransferItem
import dev.ilamparithi.aournalpp.backup.model.TransferStatus
import dev.ilamparithi.aournalpp.backup.queue.FileTransferQueueManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class FileTransferQueueClearTest {

    @Before
    fun setUp() {
        FileTransferQueueManager.resetForTesting()
    }

    @After
    fun tearDown() {
        FileTransferQueueManager.resetForTesting()
    }

    private fun item(id: String, serviceId: String, status: TransferStatus) = TransferItem(
        id = id,
        serviceId = serviceId,
        serviceName = serviceId,
        localFilePath = "/tmp/$id.xopp",
        remotePath = "/$id.xopp",
        fileName = "$id.xopp",
        direction = TransferDirection.UPLOAD,
        status = status,
        totalBytes = 100L
    )

    @Test
    fun `clearFailed removes only failed items scoped to selected service`() {
        FileTransferQueueManager.enqueueAll(
            listOf(
                item("1", "svcA", TransferStatus.FAILED),
                item("2", "svcA", TransferStatus.COMPLETED),
                item("3", "svcA", TransferStatus.QUEUED),
                item("4", "svcB", TransferStatus.FAILED)
            )
        )

        FileTransferQueueManager.clearFailed("svcA")
        val remaining = FileTransferQueueManager.items.value.map { it.id }.toSet()
        assertEquals(setOf("2", "3", "4"), remaining)

        FileTransferQueueManager.clearFailed(null)
        assertEquals(setOf("2", "3"), FileTransferQueueManager.items.value.map { it.id }.toSet())
    }

    @Test
    fun `clearAll preserves in-flight transfers and supports service scoping`() {
        FileTransferQueueManager.enqueueAll(
            listOf(
                item("1", "svcA", TransferStatus.FAILED),
                item("2", "svcA", TransferStatus.IN_PROGRESS),
                item("3", "svcB", TransferStatus.COMPLETED),
                item("4", "svcB", TransferStatus.QUEUED)
            )
        )

        FileTransferQueueManager.clearAll("svcA")
        assertEquals(setOf("2", "3", "4"), FileTransferQueueManager.items.value.map { it.id }.toSet())

        FileTransferQueueManager.clearAll(null)
        assertEquals(setOf("2"), FileTransferQueueManager.items.value.map { it.id }.toSet())
    }
}
