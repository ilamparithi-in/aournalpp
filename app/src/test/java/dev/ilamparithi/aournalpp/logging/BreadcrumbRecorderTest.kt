package dev.ilamparithi.aournalpp.logging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BreadcrumbRecorderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun appendAndTrimEnforcesRingBufferCap() {
        val entries = (1..5).map { i ->
            Breadcrumb(timestamp = i.toLong(), category = "test", message = "msg $i")
        }
        val trimmed = BreadcrumbRecorder.appendAndTrim(
            existing = entries,
            newEntry = Breadcrumb(timestamp = 6L, category = "test", message = "msg 6"),
            maxEntries = 3
        )
        assertEquals(3, trimmed.size)
        assertEquals("msg 4", trimmed[0].message)
        assertEquals("msg 6", trimmed[2].message)
    }

    @Test
    fun persistsRedactsAndReadsTail() {
        val file = tempFolder.newFile("breadcrumbs.json")
        val recorder = BreadcrumbRecorder(storageFile = file, maxEntries = 3)

        recorder.record("lifecycle", "Process started", processName = "dev.ilamparithi.aournalpp:canvas", timestamp = 1000L)
        recorder.record("sync", "Authorization: Bearer secret_token_xyz", timestamp = 2000L)
        recorder.record("canvas", "X11 started", timestamp = 3000L)
        recorder.record("audio", "Bridge ready", timestamp = 4000L)

        val all = recorder.readAll()
        assertEquals(3, all.size)
        assertEquals("sync", all[0].category)
        assertFalse(all[0].message.contains("secret_token_xyz"))
        assertTrue(all[0].message.contains("[REDACTED]"))
        assertEquals("audio", all[2].category)

        val tail = recorder.readTail(2)
        assertEquals(2, tail.size)
        assertEquals("canvas", tail[0].category)
        assertEquals("audio", tail[1].category)

        recorder.clear()
        assertTrue(recorder.readAll().isEmpty())
    }
}
