package dev.ilamparithi.aournalpp.logging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProcessExitReasonCollectorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val meta = DeviceMetadata(
        manufacturer = "Lenovo",
        model = "Tab P12",
        device = "p12",
        androidVersion = "14",
        sdkInt = 34,
        supportedAbis = listOf("arm64-v8a"),
        appVersionName = "1.0.0",
        appVersionCode = 10L
    )

    @Test
    fun classifiesAbnormalVsBenignExitReasons() {
        assertTrue(ProcessExitReasonCollector.shouldRecordAsCrashReport(ProcessExitReasonCollector.REASON_ANR))
        assertTrue(ProcessExitReasonCollector.shouldRecordAsCrashReport(ProcessExitReasonCollector.REASON_CRASH_NATIVE))
        assertTrue(ProcessExitReasonCollector.shouldRecordAsCrashReport(ProcessExitReasonCollector.REASON_LOW_MEMORY))
        assertTrue(ProcessExitReasonCollector.shouldRecordAsCrashReport(ProcessExitReasonCollector.REASON_EXCESSIVE_RESOURCE_USAGE))
        assertTrue(ProcessExitReasonCollector.shouldRecordAsCrashReport(ProcessExitReasonCollector.REASON_INITIALIZATION_FAILURE))

        assertFalse(ProcessExitReasonCollector.shouldRecordAsCrashReport(ProcessExitReasonCollector.REASON_USER_REQUESTED))
        assertFalse(ProcessExitReasonCollector.shouldRecordAsCrashReport(ProcessExitReasonCollector.REASON_EXIT_SELF))
        assertFalse(ProcessExitReasonCollector.shouldRecordAsCrashReport(ProcessExitReasonCollector.REASON_PACKAGE_UPDATED))
    }

    @Test
    fun mapsAnrAndNativeExitRecordsToCrashReports() {
        val anrRecord = ExitReasonRecord(
            pid = 4321,
            processName = "dev.ilamparithi.aournalpp:canvas",
            reasonCode = ProcessExitReasonCollector.REASON_ANR,
            reasonName = "ANR",
            status = 0,
            timestamp = 1700000000000L,
            importance = 100,
            pssKb = 512_000L,
            rssKb = 768_000L,
            description = "Input dispatching timed out",
            traceSnippet = "main tid=1 Blocked"
        )

        val report = ProcessExitReasonCollector.toCrashReport(
            record = anrRecord,
            deviceMetadata = meta,
            breadcrumbs = listOf("[12:00:00.000][canvas][info][canvas] CanvasActivity initialized")
        )

        assertEquals(CrashType.ANR, report.type)
        assertTrue(report.id.contains("canvas_anr_4321"))
        assertTrue(report.stackTrace.contains("PSS=500 MB"))
        assertTrue(report.stackTrace.contains("main tid=1 Blocked"))
        assertEquals(1, report.breadcrumbs.size)
    }

    @Test
    fun persistsAndReadsHistoryAndSeenKeys() {
        val historyFile = tempFolder.newFile("exit_reasons.json")
        val seenFile = tempFolder.newFile("seen_exit_reasons.json")

        val records = listOf(
            ExitReasonRecord(10, "pkg", 6, "ANR", 0, 1000L, 100, 1024L, 2048L, "anr desc"),
            ExitReasonRecord(11, "pkg:canvas", 5, "CRASH_NATIVE", 11, 2000L, 100, 4096L, 8192L, "SIGSEGV")
        )
        ProcessExitReasonCollector.writeHistory(historyFile, records)
        val loaded = ProcessExitReasonCollector.readHistory(historyFile)
        assertEquals(2, loaded.size)
        assertEquals("CRASH_NATIVE", loaded[1].reasonName)
        assertEquals(11, loaded[1].status)

        val keys = records.map { it.dedupKey }.toSet()
        ProcessExitReasonCollector.writeSeenKeys(seenFile, keys)
        assertEquals(keys, ProcessExitReasonCollector.readSeenKeys(seenFile))
    }
}
