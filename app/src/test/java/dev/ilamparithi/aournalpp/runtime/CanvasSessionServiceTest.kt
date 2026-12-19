package dev.ilamparithi.aournalpp.runtime

import org.junit.Assert.assertEquals
import org.junit.Test

class CanvasSessionServiceTest {

    @Test
    fun `formatNotificationText returns default text when title is null`() {
        val result = CanvasSessionService.formatNotificationText(null)
        assertEquals("Note session active", result)
    }

    @Test
    fun `formatNotificationText returns default text when title is blank`() {
        val result = CanvasSessionService.formatNotificationText("   ")
        assertEquals("Note session active", result)
    }

    @Test
    fun `formatNotificationText formats note title correctly`() {
        val result = CanvasSessionService.formatNotificationText("Meeting_Notes.xopp")
        assertEquals("Editing: Meeting_Notes.xopp", result)
    }

    @Test
    fun `formatNotificationText trims surrounding whitespace from title`() {
        val result = CanvasSessionService.formatNotificationText("  Calculus_Homework.xopp  ")
        assertEquals("Editing: Calculus_Homework.xopp", result)
    }

    @Test
    fun `formatNotificationText formats multiple active notes with plus count`() {
        val single = CanvasSessionService.formatNotificationText("Meeting_Notes.xopp", 1)
        assertEquals("Editing: Meeting_Notes.xopp", single)

        val twoNotes = CanvasSessionService.formatNotificationText("Meeting_Notes.xopp", 2)
        assertEquals("Editing: Meeting_Notes.xopp +1", twoNotes)

        val threeNotes = CanvasSessionService.formatNotificationText("Meeting_Notes.xopp", 3)
        assertEquals("Editing: Meeting_Notes.xopp +2", threeNotes)

        val blankWithTwoNotes = CanvasSessionService.formatNotificationText(null, 2)
        assertEquals("Note session active +1", blankWithTwoNotes)
    }

    @Test
    fun `formatSyncSubText returns null when total is zero or negative`() {
        assertEquals(null, CanvasSessionService.formatSyncSubText("Nextcloud", 0, 0))
        assertEquals(null, CanvasSessionService.formatSyncSubText(null, -1, -1))
    }

    @Test
    fun `formatSyncSubText formats service name and progress numbers correctly`() {
        val withService = CanvasSessionService.formatSyncSubText("Nextcloud", 2, 5)
        assertEquals("Syncing Nextcloud (2/5)", withService)

        val withoutService = CanvasSessionService.formatSyncSubText(null, 2, 5)
        assertEquals("Syncing (2/5)", withoutService)

        val withBlankService = CanvasSessionService.formatSyncSubText("   ", 3, 10)
        assertEquals("Syncing (3/10)", withBlankService)
    }

    @Test
    fun `parseIntervals and serializeIntervals prune segments older than rolling 24h window`() {
        val windowMs = CanvasSessionService.QUOTA_WINDOW_MS
        val nowMs = windowMs * 2L
        val oldEndedSegment = "100:2000"
        val partialOverlapSegment = "${nowMs - windowMs - 5000L}:${nowMs - windowMs + 10_000L}"
        val recentSegment = "${nowMs - 60_000L}:${nowMs - 10_000L}"

        val parsed = CanvasSessionService.parseIntervals(
            "$oldEndedSegment,$partialOverlapSegment,$recentSegment,malformed",
            nowMs = nowMs
        )

        assertEquals(2, parsed.size)
        assertEquals(nowMs - windowMs, parsed[0].startMs)
        assertEquals(nowMs - windowMs + 10_000L, parsed[0].endMs)
        assertEquals(nowMs - 60_000L, parsed[1].startMs)
        assertEquals(nowMs - 10_000L, parsed[1].endMs)

        val reserialized = CanvasSessionService.serializeIntervals(parsed, nowMs = nowMs)
        val reparsed = CanvasSessionService.parseIntervals(reserialized, nowMs = nowMs)
        assertEquals(parsed, reparsed)
    }

    @Test
    fun `pruneAndComputeUsedMs combines closed intervals and active background segment`() {
        val nowMs = 100_000_000L
        val used = CanvasSessionService.pruneAndComputeUsedMs(
            intervals = listOf(
                CanvasSessionService.BackgroundInterval(nowMs - 5_000_000L, nowMs - 4_000_000L)
            ),
            activeSegmentStartMs = nowMs - 500_000L,
            nowMs = nowMs
        )
        assertEquals(1_500_000L, used)
    }

    @Test
    fun `evaluateQuotaAction transitions from NONE to SEND_REMINDER then AUTO_SAVE_AND_CLOSE`() {
        val fiveHours = CanvasSessionService.REMINDER_THRESHOLD_MS
        val fiveHours45 = CanvasSessionService.AUTO_CLOSE_THRESHOLD_MS

        assertEquals(
            CanvasSessionService.QuotaAction.NONE,
            CanvasSessionService.evaluateQuotaAction(fiveHours - 1L, reminderSent = false, autoCloseTriggered = false)
        )
        assertEquals(
            CanvasSessionService.QuotaAction.SEND_REMINDER,
            CanvasSessionService.evaluateQuotaAction(fiveHours, reminderSent = false, autoCloseTriggered = false)
        )
        assertEquals(
            CanvasSessionService.QuotaAction.NONE,
            CanvasSessionService.evaluateQuotaAction(fiveHours + 1000L, reminderSent = true, autoCloseTriggered = false)
        )
        assertEquals(
            CanvasSessionService.QuotaAction.AUTO_SAVE_AND_CLOSE,
            CanvasSessionService.evaluateQuotaAction(fiveHours45, reminderSent = true, autoCloseTriggered = false)
        )
        assertEquals(
            CanvasSessionService.QuotaAction.NONE,
            CanvasSessionService.evaluateQuotaAction(fiveHours45 + 1000L, reminderSent = true, autoCloseTriggered = true)
        )
    }
}
