package dev.ilamparithi.aournalpp.runtime

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure JVM encoder/decoder for the `xopp-title-watcher` v2 length-prefixed binary protocol.
 *
 * Frame layout (8-byte big-endian header):
 * ```
 * offset 0: magic       (u8 = 0xA0)
 * offset 1: version     (u8 = 0x02)
 * offset 2: msgType     (u8)
 * offset 3: flags       (u8)
 * offset 4: payloadLen  (u32 BE, <= 8192)
 * ```
 * Strings are encoded as `u16 byteLen` + raw UTF-8 bytes (zero escaping, zero delimiter collision).
 */
object BinaryWindowWatcherCodec {
    const val MAGIC: Byte = 0xA0.toByte()
    const val PROTOCOL_VERSION: Byte = 0x02
    const val HEADER_SIZE = 8
    const val MAX_FRAME_PAYLOAD_BYTES = 8192

    // Watcher -> Kotlin message types
    const val MSG_HELLO: Byte = 0x01
    const val MSG_WINDOWS_SNAPSHOT: Byte = 0x02
    const val MSG_DIALOG_STATE: Byte = 0x03

    // Kotlin -> Watcher command types
    const val CMD_SNAP_BATCH: Byte = 0x10
    const val CMD_APPLY_WINDOW_STATE: Byte = 0x11
    const val CMD_ACTIVATE: Byte = 0x12
    const val CMD_CLOSE: Byte = 0x13

    // Capability bits in HELLO
    const val CAP_NON_STEALING_BATCH = 0x01
    const val CAP_UNMAXIMIZE_WAIT = 0x02
    const val CAP_LAST_DOC_ID = 0x04
    const val CAP_STACKING_LIST = 0x08

    // Window state bits in WINDOWS_SNAPSHOT
    const val WIN_FLAG_MAXIMIZED = 0x01
    const val WIN_FLAG_DECORATED = 0x02
    const val WIN_FLAG_IS_ACTIVE = 0x04

    // SNAP_BATCH flags
    const val BATCH_FLAG_RAISE = 0x01
    const val BATCH_FLAG_UNMAXIMIZE = 0x02

    // ACTIVATE flags
    const val ACTIVATE_FLAG_RESPECT_DIALOGS = 0x01

    // APPLY_WINDOW_STATE modes
    const val STATE_MODE_FREE: Byte = 0x00
    const val STATE_MODE_MAXIMIZED: Byte = 0x01
    const val STATE_MODE_RECT: Byte = 0x02

    data class Frame(
        val msgType: Byte,
        val flags: Byte,
        val payload: ByteArray
    )

    sealed interface WatcherEvent {
        data class Hello(val protocolVersion: Int, val capabilities: Int) : WatcherEvent

        data class WindowRecord(
            val windowId: String,
            val rawTitle: String,
            val isMaximized: Boolean,
            val isDecorated: Boolean,
            val isActive: Boolean
        )

        data class WindowsSnapshot(
            val activeWindowId: String?,
            val lastActiveDocumentId: String?,
            val stackingOrder: List<String>,
            val windows: List<WindowRecord>
        ) : WatcherEvent

        data class DialogState(
            val dialogCount: Int,
            val topTransientForId: String?,
            val promptTitle: String?
        ) : WatcherEvent
    }

    /**
     * Reads one complete binary frame from [input]. Returns `null` on clean EOF.
     * Throws [IllegalStateException] on corrupt magic/version/oversized payload.
     */
    fun readFrame(input: InputStream): Frame? {
        val header = ByteArray(HEADER_SIZE)
        var read = 0
        while (read < HEADER_SIZE) {
            val n = input.read(header, read, HEADER_SIZE - read)
            if (n < 0) {
                if (read == 0) return null
                throw EOFException("Truncated binary watcher frame header ($read/$HEADER_SIZE bytes)")
            }
            read += n
        }

        val magic = header[0]
        val version = header[1]
        if (magic != MAGIC) {
            throw IllegalStateException("Invalid watcher frame magic: 0x${(magic.toInt() and 0xFF).toString(16)}")
        }
        if (version != PROTOCOL_VERSION) {
            throw IllegalStateException("Unsupported watcher protocol version: ${version.toInt() and 0xFF}")
        }

        val msgType = header[2]
        val flags = header[3]
        val payloadLen = ByteBuffer.wrap(header, 4, 4).order(ByteOrder.BIG_ENDIAN).int
        if (payloadLen < 0 || payloadLen > MAX_FRAME_PAYLOAD_BYTES) {
            throw IllegalStateException("Invalid watcher frame payload length: $payloadLen")
        }

        val payload = ByteArray(payloadLen)
        var pRead = 0
        while (pRead < payloadLen) {
            val n = input.read(payload, pRead, payloadLen - pRead)
            if (n < 0) {
                throw EOFException("Truncated binary watcher frame payload ($pRead/$payloadLen bytes)")
            }
            pRead += n
        }

        return Frame(msgType = msgType, flags = flags, payload = payload)
    }

    /**
     * Decodes a validated [Frame] into a typed [WatcherEvent], or `null` if the payload
     * is malformed or the message type is unknown.
     */
    fun decodeEvent(frame: Frame): WatcherEvent? = try {
        val buf = ByteBuffer.wrap(frame.payload).order(ByteOrder.BIG_ENDIAN)
        when (frame.msgType) {
            MSG_HELLO -> {
                if (buf.remaining() < 6) return null
                val protoVer = buf.short.toInt() and 0xFFFF
                val caps = buf.int
                WatcherEvent.Hello(protoVer, caps)
            }
            MSG_WINDOWS_SNAPSHOT -> {
                if (buf.remaining() < 18) return null
                val activeWid = buf.long
                val lastDocWid = buf.long
                val stackCount = buf.short.toInt() and 0xFFFF
                if (stackCount > 256 || buf.remaining() < stackCount * 8 + 2) return null
                val stack = ArrayList<String>(stackCount)
                for (i in 0 until stackCount) {
                    val wid = buf.long
                    if (wid != 0L) stack.add(formatWindowId(wid))
                }
                val winCount = buf.short.toInt() and 0xFFFF
                if (winCount > 256) return null
                val windows = ArrayList<WatcherEvent.WindowRecord>(winCount)
                for (i in 0 until winCount) {
                    if (buf.remaining() < 11) return null
                    val wid = buf.long
                    val stateFlags = buf.get().toInt() and 0xFF
                    val titleLen = buf.short.toInt() and 0xFFFF
                    if (buf.remaining() < titleLen) return null
                    val titleBytes = ByteArray(titleLen)
                    buf.get(titleBytes)
                    val title = String(titleBytes, Charsets.UTF_8)
                    windows.add(
                        WatcherEvent.WindowRecord(
                            windowId = formatWindowId(wid),
                            rawTitle = title,
                            isMaximized = (stateFlags and WIN_FLAG_MAXIMIZED) != 0,
                            isDecorated = (stateFlags and WIN_FLAG_DECORATED) != 0,
                            isActive = (stateFlags and WIN_FLAG_IS_ACTIVE) != 0
                        )
                    )
                }
                WatcherEvent.WindowsSnapshot(
                    activeWindowId = activeWid.takeIf { it != 0L }?.let(::formatWindowId),
                    lastActiveDocumentId = lastDocWid.takeIf { it != 0L }?.let(::formatWindowId),
                    stackingOrder = stack,
                    windows = windows
                )
            }
            MSG_DIALOG_STATE -> {
                if (buf.remaining() < 12) return null
                val count = buf.short.toInt() and 0xFFFF
                val transientFor = buf.long
                val promptLen = buf.short.toInt() and 0xFFFF
                if (buf.remaining() < promptLen) return null
                val promptBytes = ByteArray(promptLen)
                buf.get(promptBytes)
                val prompt = String(promptBytes, Charsets.UTF_8).ifBlank { null }
                WatcherEvent.DialogState(
                    dialogCount = count,
                    topTransientForId = transientFor.takeIf { it != 0L }?.let(::formatWindowId),
                    promptTitle = prompt
                )
            }
            else -> null
        }
    } catch (_: Exception) {
        null
    }

    fun encodeFrame(msgType: Byte, flags: Byte, payload: ByteArray): ByteArray {
        require(payload.size <= MAX_FRAME_PAYLOAD_BYTES) {
            "Binary watcher command payload exceeds max size (${payload.size} > $MAX_FRAME_PAYLOAD_BYTES)"
        }
        val buf = ByteBuffer.allocate(HEADER_SIZE + payload.size).order(ByteOrder.BIG_ENDIAN)
        buf.put(MAGIC)
        buf.put(PROTOCOL_VERSION)
        buf.put(msgType)
        buf.put(flags)
        buf.putInt(payload.size)
        buf.put(payload)
        return buf.array()
    }

    fun encodeSnapBatch(
        batch: List<ProcessSupervisor.WindowSnapAssignment>,
        raise: Boolean,
        unmaximize: Boolean,
        focusWindowId: String?
    ): ByteArray {
        var flags = 0
        if (raise) flags = flags or BATCH_FLAG_RAISE
        if (unmaximize) flags = flags or BATCH_FLAG_UNMAXIMIZE
        val focusWid = parseWindowId(focusWindowId)
        val count = batch.size.coerceAtMost(32)
        val buf = ByteBuffer.allocate(11 + count * 24).order(ByteOrder.BIG_ENDIAN)
        buf.put(flags.toByte())
        buf.putLong(focusWid)
        buf.putShort(count.toShort())
        for (i in 0 until count) {
            val item = batch[i]
            buf.putLong(parseWindowId(item.windowId))
            buf.putInt(item.x)
            buf.putInt(item.y)
            buf.putInt(item.width)
            buf.putInt(item.height)
        }
        return encodeFrame(CMD_SNAP_BATCH, 0, buf.array())
    }

    fun encodeApplyWindowState(
        windowId: String,
        decorated: Boolean,
        mode: Byte,
        x: Int = 0,
        y: Int = 0,
        width: Int = 0,
        height: Int = 0
    ): ByteArray {
        val hasRect = mode == STATE_MODE_RECT
        val buf = ByteBuffer.allocate(10 + if (hasRect) 16 else 0).order(ByteOrder.BIG_ENDIAN)
        buf.putLong(parseWindowId(windowId))
        buf.put(if (decorated) 1 else 0)
        buf.put(mode)
        if (hasRect) {
            buf.putInt(x)
            buf.putInt(y)
            buf.putInt(width)
            buf.putInt(height)
        }
        return encodeFrame(CMD_APPLY_WINDOW_STATE, 0, buf.array())
    }

    fun encodeActivate(windowId: String, respectDialogs: Boolean = true): ByteArray {
        val buf = ByteBuffer.allocate(9).order(ByteOrder.BIG_ENDIAN)
        buf.putLong(parseWindowId(windowId))
        buf.put(if (respectDialogs) ACTIVATE_FLAG_RESPECT_DIALOGS.toByte() else 0)
        return encodeFrame(CMD_ACTIVATE, 0, buf.array())
    }

    fun encodeClose(windowId: String): ByteArray {
        val buf = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN)
        buf.putLong(parseWindowId(windowId))
        return encodeFrame(CMD_CLOSE, 0, buf.array())
    }

    fun encodeHelloEvent(protocolVersion: Int = 2, capabilities: Int = CAP_NON_STEALING_BATCH or CAP_UNMAXIMIZE_WAIT or CAP_LAST_DOC_ID or CAP_STACKING_LIST): ByteArray {
        val buf = ByteBuffer.allocate(6).order(ByteOrder.BIG_ENDIAN)
        buf.putShort(protocolVersion.toShort())
        buf.putInt(capabilities)
        return encodeFrame(MSG_HELLO, 0, buf.array())
    }

    fun encodeWindowsSnapshotEvent(event: WatcherEvent.WindowsSnapshot): ByteArray {
        val baos = ByteArrayOutputStream()
        val header = ByteBuffer.allocate(18 + event.stackingOrder.size * 8 + 2).order(ByteOrder.BIG_ENDIAN)
        header.putLong(parseWindowId(event.activeWindowId))
        header.putLong(parseWindowId(event.lastActiveDocumentId))
        header.putShort(event.stackingOrder.size.toShort())
        event.stackingOrder.forEach { header.putLong(parseWindowId(it)) }
        header.putShort(event.windows.size.toShort())
        baos.write(header.array())

        for (win in event.windows) {
            val titleBytes = win.rawTitle.toByteArray(Charsets.UTF_8)
            var stateFlags = 0
            if (win.isMaximized) stateFlags = stateFlags or WIN_FLAG_MAXIMIZED
            if (win.isDecorated) stateFlags = stateFlags or WIN_FLAG_DECORATED
            if (win.isActive) stateFlags = stateFlags or WIN_FLAG_IS_ACTIVE
            val entryHeader = ByteBuffer.allocate(11).order(ByteOrder.BIG_ENDIAN)
            entryHeader.putLong(parseWindowId(win.windowId))
            entryHeader.put(stateFlags.toByte())
            entryHeader.putShort(titleBytes.size.toShort())
            baos.write(entryHeader.array())
            baos.write(titleBytes)
        }
        return encodeFrame(MSG_WINDOWS_SNAPSHOT, 0, baos.toByteArray())
    }

    fun encodeDialogStateEvent(event: WatcherEvent.DialogState): ByteArray {
        val promptBytes = (event.promptTitle ?: "").toByteArray(Charsets.UTF_8)
        val buf = ByteBuffer.allocate(12 + promptBytes.size).order(ByteOrder.BIG_ENDIAN)
        buf.putShort(event.dialogCount.toShort())
        buf.putLong(parseWindowId(event.topTransientForId))
        buf.putShort(promptBytes.size.toShort())
        buf.put(promptBytes)
        return encodeFrame(MSG_DIALOG_STATE, 0, buf.array())
    }

    fun parseWindowId(id: String?): Long {
        if (id.isNullOrBlank()) return 0L
        val trimmed = id.trim()
        return try {
            if (trimmed.startsWith("0x", ignoreCase = true)) {
                java.lang.Long.parseUnsignedLong(trimmed.substring(2), 16)
            } else {
                java.lang.Long.parseUnsignedLong(trimmed, 10)
            }
        } catch (_: Exception) {
            0L
        }
    }

    fun formatWindowId(wid: Long): String = java.lang.Long.toUnsignedString(wid)
}
