package dev.ilamparithi.aournalpp.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ActiveSessionTrackerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `setActiveSession and getActiveSession round-trip quotes, backslashes, and newlines via JSONObject`() {
        val baseDir = tempFolder.newFolder("tmp")
        val selfPid = ProcessHandle.current().pid().toInt()
        val info = ActiveSessionInfo(
            isRunning = true,
            pid = selfPid,
            activeNotePath = "/notes/folder\"with\"quotes/my\\note.xopp",
            documentTitle = "Title \"Quoted\" \\ Line1\nLine2",
            openWindowCount = 2,
            lastTimestamp = 1_700_000_000_000L,
            baseUiScale = "1.5",
            baseLocale = "en_US",
            baseGtkTheme = "Adwaita:dark",
            baseNotesDir = "/notes"
        )

        ActiveSessionTracker.setActiveSession(baseDir, info)
        val restored = ActiveSessionTracker.getActiveSession(baseDir)

        assertNotNull(restored)
        assertEquals(info.activeNotePath, restored?.activeNotePath)
        assertEquals(info.documentTitle, restored?.documentTitle)
        assertEquals(info.openWindowCount, restored?.openWindowCount)
        assertEquals(info.lastTimestamp, restored?.lastTimestamp)
        assertEquals(info.baseUiScale, restored?.baseUiScale)
        assertEquals(info.baseLocale, restored?.baseLocale)
        assertEquals(info.baseGtkTheme, restored?.baseGtkTheme)
        assertEquals(info.baseNotesDir, restored?.baseNotesDir)
    }
}
