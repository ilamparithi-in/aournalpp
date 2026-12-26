package dev.ilamparithi.aournalpp.logging

import android.content.Context
import dev.ilamparithi.aournalpp.backup.engine.BackupEngine
import java.io.File

/**
 * Rolling, bounded log tail store for native child processes (X11/Openbox/Xournal++/TitleWatcher).
 *
 * Written by the `:canvas` process and read by `:main` when building diagnostic bundles
 * or inspecting native crashes.
 */
class NativeLogTailStore(
    private val tailFile: File,
    private val maxLines: Int = MAX_LINES,
    private val maxBytes: Int = MAX_BYTES
) {
    constructor(context: Context) : this(
        tailFile = BackupEngine.resolveSafeChild(File(context.filesDir, "logs"), FILE_NAME)
    )

    private val pendingLines = ArrayDeque<String>()
    private var lastFlushMs: Long = 0L

    init {
        tailFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
    }

    @Synchronized
    fun append(tag: String, line: String, forceFlush: Boolean = false, nowMs: Long = System.currentTimeMillis()) {
        val clean = DiagnosticRedactor.redactText("[$tag] $line").take(500)
        pendingLines.addLast(clean)
        while (pendingLines.size > maxLines) {
            pendingLines.removeFirst()
        }
        if (forceFlush || nowMs - lastFlushMs >= FLUSH_INTERVAL_MS || pendingLines.size >= FLUSH_BATCH_SIZE) {
            flushInternal(nowMs)
        }
    }

    @Synchronized
    fun flush() {
        flushInternal(System.currentTimeMillis())
    }

    @Synchronized
    fun readLines(limit: Int = maxLines): List<String> {
        if (!tailFile.exists()) return emptyList()
        return try {
            val all = tailFile.readLines(Charsets.UTF_8)
            if (all.size > limit) all.subList(all.size - limit, all.size) else all
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun clear() {
        pendingLines.clear()
        try {
            if (tailFile.exists()) tailFile.delete()
        } catch (_: Exception) {}
    }

    private fun flushInternal(nowMs: Long) {
        if (pendingLines.isEmpty()) return
        try {
            tailFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
            val existing = if (tailFile.exists()) {
                try { tailFile.readLines(Charsets.UTF_8) } catch (_: Exception) { emptyList() }
            } else {
                emptyList()
            }
            val merged = (existing + pendingLines).takeLast(maxLines)
            pendingLines.clear()

            val sb = StringBuilder()
            // Keep the newest lines within maxBytes budget
            val kept = ArrayDeque<String>()
            var byteCount = 0
            for (i in merged.lastIndex downTo 0) {
                val entry = merged[i]
                val size = entry.toByteArray(Charsets.UTF_8).size + 1
                if (byteCount + size > maxBytes && kept.isNotEmpty()) break
                kept.addFirst(entry)
                byteCount += size
            }
            for (entry in kept) {
                sb.appendLine(entry)
            }
            tailFile.writeText(sb.toString(), Charsets.UTF_8)
            lastFlushMs = nowMs
        } catch (_: Exception) {
            pendingLines.clear()
        }
    }

    companion object {
        const val FILE_NAME = "native_tail.log"
        const val MAX_LINES = 250
        const val MAX_BYTES = 64 * 1024
        private const val FLUSH_INTERVAL_MS = 2_000L
        private const val FLUSH_BATCH_SIZE = 20

        @Volatile
        private var sharedInstance: NativeLogTailStore? = null

        private fun get(context: Context): NativeLogTailStore {
            return sharedInstance ?: synchronized(this) {
                sharedInstance ?: NativeLogTailStore(context.applicationContext).also {
                    sharedInstance = it
                }
            }
        }

        @JvmStatic
        fun append(context: Context, tag: String, line: String) = get(context).append(tag, line)

        @JvmStatic
        fun flush(context: Context) = get(context).flush()

        @JvmStatic
        fun readLines(context: Context, limit: Int = MAX_LINES): List<String> = get(context).readLines(limit)

        @JvmStatic
        fun clear(context: Context) = get(context).clear()
    }
}
