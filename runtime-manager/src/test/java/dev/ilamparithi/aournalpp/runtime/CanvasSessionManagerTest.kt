package dev.ilamparithi.aournalpp.runtime

import android.content.Context
import android.util.Log
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class CanvasSessionManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var mockContext: Context
    private lateinit var mockEnv: LinuxEnvironment
    private lateinit var mockSupervisor: ProcessSupervisor

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.i(any(), any()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
        every { Log.w(any(), any<String>(), any()) } returns 0

        mockContext = mockk<Context>(relaxed = true)
        mockEnv = mockk<LinuxEnvironment>(relaxed = true)
        every { mockEnv.tmpDir } returns tempFolder.newFolder("tmp")
        mockSupervisor = mockk<ProcessSupervisor>(relaxed = true)
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    @Test
    fun `initiateAutoSaveAndClose confirms save dialogs and closes all windows sequentially`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(dispatcher)
        val manager = CanvasSessionManager(
            context = mockContext,
            env = mockEnv,
            supervisor = mockSupervisor,
            scope = scope,
            ioDispatcher = dispatcher,
            mainDispatcher = dispatcher
        )
        manager.isSessionRunning = true

        every { mockSupervisor.isXournalRunning() } returns true
        every { mockSupervisor.getVisibleXournalDialogWindowIds() } returnsMany listOf(
            emptyList(),      // pre-check: no blocking dialogs
            listOf("0xD1"),   // save prompt appears after closing 0xW1
            emptyList(),      // second poll for 0xW1 closed
            emptyList()       // no pre-existing dialogs before 0xW2 (if polled)
        )
        every { mockSupervisor.getVisibleXournalWindowIds() } returnsMany listOf(
            listOf("0xW1", "0xW2"), // outer loop iteration 1
            listOf("0xW1", "0xW2"), // poll 1: 0xW1 waiting on save dialog
            listOf("0xW2"),         // poll 2: 0xW1 closed after Save confirmation
            listOf("0xW2"),         // outer loop iteration 2
            emptyList()             // 0xW2 closed cleanly without dialog
        )
        every { mockSupervisor.confirmSaveDialog("0xD1") } returns true

        var closedCleanly = false
        var blockReason: String? = null
        manager.initiateAutoSaveAndClose(
            onAllClosed = { closedCleanly = true },
            onBlocked = { blockReason = it }
        )

        scope.advanceUntilIdle()
        advanceUntilIdle()

        assertTrue(closedCleanly)
        assertNull(blockReason)
        verify(exactly = 1) { mockSupervisor.closeWindow("0xW1") }
        verify(exactly = 1) { mockSupervisor.confirmSaveDialog("0xD1") }
        verify(exactly = 1) { mockSupervisor.closeWindow("0xW2") }
    }

    @Test
    fun `initiateAutoSaveAndClose aborts safely when non-confirmation or pre-existing dialog blocks`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(dispatcher)
        val manager = CanvasSessionManager(
            context = mockContext,
            env = mockEnv,
            supervisor = mockSupervisor,
            scope = scope,
            ioDispatcher = dispatcher,
            mainDispatcher = dispatcher
        )
        manager.isSessionRunning = true

        every { mockSupervisor.isXournalRunning() } returns true
        every { mockSupervisor.getVisibleXournalDialogWindowIds() } returns listOf("0xPRE")

        var closedCleanly = false
        var blockReason: String? = null
        manager.initiateAutoSaveAndClose(
            onAllClosed = { closedCleanly = true },
            onBlocked = { blockReason = it }
        )

        scope.advanceUntilIdle()
        advanceUntilIdle()

        assertEquals(false, closedCleanly)
        assertEquals("An open dialog requires user attention", blockReason)
        verify(exactly = 0) { mockSupervisor.closeWindow(any()) }
    }
}
