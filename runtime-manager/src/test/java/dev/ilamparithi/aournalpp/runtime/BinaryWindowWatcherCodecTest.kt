package dev.ilamparithi.aournalpp.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class BinaryWindowWatcherCodecTest {

    @Test
    fun roundTripHelloEvent() {
        val raw = BinaryWindowWatcherCodec.encodeHelloEvent(
            protocolVersion = 2,
            capabilities = BinaryWindowWatcherCodec.CAP_NON_STEALING_BATCH or
                BinaryWindowWatcherCodec.CAP_UNMAXIMIZE_WAIT or
                BinaryWindowWatcherCodec.CAP_LAST_DOC_ID or
                BinaryWindowWatcherCodec.CAP_STACKING_LIST
        )
        val frame = BinaryWindowWatcherCodec.readFrame(ByteArrayInputStream(raw))
        assertNotNull(frame)
        val event = BinaryWindowWatcherCodec.decodeEvent(frame!!) as BinaryWindowWatcherCodec.WatcherEvent.Hello
        assertEquals(2, event.protocolVersion)
        assertTrue((event.capabilities and BinaryWindowWatcherCodec.CAP_NON_STEALING_BATCH) != 0)
        assertTrue((event.capabilities and BinaryWindowWatcherCodec.CAP_LAST_DOC_ID) != 0)
    }

    @Test
    fun roundTripWindowsSnapshotWithSpecialCharactersAndUnicode() {
        val trickyTitle = "*[autosaved] Notes | Ch:1 \"Intro\" \\ 日本語\nLine2 - Xournal++"
        val snapshot = BinaryWindowWatcherCodec.WatcherEvent.WindowsSnapshot(
            activeWindowId = "420001",
            lastActiveDocumentId = "420002",
            stackingOrder = listOf("420002", "420001"),
            windows = listOf(
                BinaryWindowWatcherCodec.WatcherEvent.WindowRecord(
                    windowId = "420001",
                    rawTitle = trickyTitle,
                    isMaximized = true,
                    isDecorated = false,
                    isActive = true
                ),
                BinaryWindowWatcherCodec.WatcherEvent.WindowRecord(
                    windowId = "420002",
                    rawTitle = "Lab:A|B.xopp - Xournal++",
                    isMaximized = false,
                    isDecorated = true,
                    isActive = false
                )
            )
        )
        val raw = BinaryWindowWatcherCodec.encodeWindowsSnapshotEvent(snapshot)
        // Simulate 1-byte-at-a-time chunked pipe reads
        val chunkedStream = object : FilterInputStream(ByteArrayInputStream(raw)) {
            override fun read(b: ByteArray, off: Int, len: Int): Int =
                super.read(b, off, minOf(len, 1))
        }
        val frame = BinaryWindowWatcherCodec.readFrame(chunkedStream)
        assertNotNull(frame)
        val decoded = BinaryWindowWatcherCodec.decodeEvent(frame!!) as BinaryWindowWatcherCodec.WatcherEvent.WindowsSnapshot
        assertEquals("420001", decoded.activeWindowId)
        assertEquals("420002", decoded.lastActiveDocumentId)
        assertEquals(listOf("420002", "420001"), decoded.stackingOrder)
        assertEquals(2, decoded.windows.size)
        assertEquals(trickyTitle, decoded.windows[0].rawTitle)
        assertTrue(decoded.windows[0].isMaximized)
        assertTrue(!decoded.windows[0].isDecorated)
        assertTrue(decoded.windows[0].isActive)
        assertEquals("Lab:A|B.xopp - Xournal++", decoded.windows[1].rawTitle)
        assertTrue(decoded.windows[1].isDecorated)
    }

    @Test
    fun roundTripDialogState() {
        val dialog = BinaryWindowWatcherCodec.WatcherEvent.DialogState(
            dialogCount = 1,
            topTransientForId = "123456",
            promptTitle = "Save changes? | Confirm"
        )
        val raw = BinaryWindowWatcherCodec.encodeDialogStateEvent(dialog)
        val frame = BinaryWindowWatcherCodec.readFrame(ByteArrayInputStream(raw))!!
        val decoded = BinaryWindowWatcherCodec.decodeEvent(frame) as BinaryWindowWatcherCodec.WatcherEvent.DialogState
        assertEquals(1, decoded.dialogCount)
        assertEquals("123456", decoded.topTransientForId)
        assertEquals("Save changes? | Confirm", decoded.promptTitle)
    }

    @Test
    fun cleanEofReturnsNull() {
        assertNull(BinaryWindowWatcherCodec.readFrame(ByteArrayInputStream(ByteArray(0))))
    }

    @Test
    fun rejectsBadMagicAndOversizedPayload() {
        val badMagic = byteArrayOf(0x55, 0x02, 0x01, 0x00, 0, 0, 0, 0)
        try {
            BinaryWindowWatcherCodec.readFrame(ByteArrayInputStream(badMagic))
            fail("Expected IllegalStateException for bad magic")
        } catch (_: IllegalStateException) {
            // expected
        }

        val oversized = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).apply {
            put(BinaryWindowWatcherCodec.MAGIC)
            put(BinaryWindowWatcherCodec.PROTOCOL_VERSION)
            put(BinaryWindowWatcherCodec.MSG_HELLO)
            put(0)
            putInt(BinaryWindowWatcherCodec.MAX_FRAME_PAYLOAD_BYTES + 1)
        }.array()
        try {
            BinaryWindowWatcherCodec.readFrame(ByteArrayInputStream(oversized))
            fail("Expected IllegalStateException for oversized frame")
        } catch (_: IllegalStateException) {
            // expected
        }
    }

    @Test
    fun encodesCommandsWithValidHeaders() {
        val batchFrame = BinaryWindowWatcherCodec.encodeSnapBatch(
            batch = listOf(ProcessSupervisor.WindowSnapAssignment("100", 0, 0, 960, 1200)),
            raise = true,
            unmaximize = true,
            focusWindowId = "100"
        )
        val parsedBatch = BinaryWindowWatcherCodec.readFrame(ByteArrayInputStream(batchFrame))!!
        assertEquals(BinaryWindowWatcherCodec.CMD_SNAP_BATCH, parsedBatch.msgType)

        val stateFrame = BinaryWindowWatcherCodec.encodeApplyWindowState(
            windowId = "200",
            decorated = true,
            mode = BinaryWindowWatcherCodec.STATE_MODE_RECT,
            x = 10,
            y = 20,
            width = 800,
            height = 600
        )
        val parsedState = BinaryWindowWatcherCodec.readFrame(ByteArrayInputStream(stateFrame))!!
        assertEquals(BinaryWindowWatcherCodec.CMD_APPLY_WINDOW_STATE, parsedState.msgType)
        assertEquals(26, parsedState.payload.size)

        val activateFrame = BinaryWindowWatcherCodec.encodeActivate("300", respectDialogs = true)
        val parsedAct = BinaryWindowWatcherCodec.readFrame(ByteArrayInputStream(activateFrame))!!
        assertEquals(BinaryWindowWatcherCodec.CMD_ACTIVATE, parsedAct.msgType)
        assertEquals(9, parsedAct.payload.size)

        val closeFrame = BinaryWindowWatcherCodec.encodeClose("400")
        val parsedClose = BinaryWindowWatcherCodec.readFrame(ByteArrayInputStream(closeFrame))!!
        assertEquals(BinaryWindowWatcherCodec.CMD_CLOSE, parsedClose.msgType)
        assertEquals(8, parsedClose.payload.size)
    }
}
