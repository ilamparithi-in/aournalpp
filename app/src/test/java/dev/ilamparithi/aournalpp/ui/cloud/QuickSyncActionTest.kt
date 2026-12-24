package dev.ilamparithi.aournalpp.ui.cloud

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
}
