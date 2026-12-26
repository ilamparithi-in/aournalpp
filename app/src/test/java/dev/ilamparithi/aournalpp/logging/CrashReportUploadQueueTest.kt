package dev.ilamparithi.aournalpp.logging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CrashReportUploadQueueTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val meta = DeviceMetadata("M", "Model", "dev", "14", 34, listOf("arm64-v8a"), "1.0", 1L)

    private fun report(id: String) = CrashReport(
        id = id,
        timestamp = 1000L,
        type = CrashType.JVM_EXCEPTION,
        processName = "main",
        errorClass = "E",
        errorMessage = "m",
        stackTrace = "s",
        deviceMetadata = meta
    )

    @Test
    fun tracksPendingUploadedAndFailedTransitions() {
        val queue = CrashReportUploadQueue(tempFolder.newFile("upload_state.json"))
        val r1 = report("c1")
        val r2 = report("c2")
        val r3 = report("c3")

        assertEquals(3, queue.getPendingReports(listOf(r1, r2, r3)).size)

        queue.markUploaded("c1")
        assertEquals(CrashUploadStatus.UPLOADED, queue.getStatus("c1"))

        queue.markFailed("c2", "HTTP 503", permanent = false)
        assertEquals(CrashUploadStatus.FAILED, queue.getStatus("c2"))

        queue.markFailed("c3", "HTTP 400", permanent = true)
        assertEquals(CrashUploadStatus.FAILED, queue.getStatus("c3"))

        val pending = queue.getPendingReports(listOf(r1, r2, r3))
        assertEquals(listOf("c2"), pending.map { it.id })

        queue.pruneMissing(setOf("c1", "c2"))
        assertTrue("c3" !in queue.getAllStates())
    }
}
