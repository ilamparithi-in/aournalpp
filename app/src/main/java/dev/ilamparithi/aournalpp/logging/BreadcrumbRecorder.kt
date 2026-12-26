package dev.ilamparithi.aournalpp.logging

import android.content.Context
import dev.ilamparithi.aournalpp.backup.engine.BackupEngine
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Lightweight, privacy-safe diagnostic breadcrumb representing a significant
 * lifecycle, runtime, audio, or sync transition. Never stores note titles or contents.
 */
data class Breadcrumb(
    val timestamp: Long,
    val category: String,
    val message: String,
    val level: String = "info",
    val processName: String = "main"
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("timestamp", timestamp)
        put("category", category)
        put("message", message)
        put("level", level)
        put("processName", processName)
    }

    fun toDisplayLine(): String {
        val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(timestamp))
        return "[$time][$processName][$level][$category] $message"
    }

    companion object {
        fun fromJson(json: JSONObject): Breadcrumb = Breadcrumb(
            timestamp = json.optLong("timestamp", 0L),
            category = json.optString("category", "app"),
            message = json.optString("message", ""),
            level = json.optString("level", "info"),
            processName = json.optString("processName", "main")
        )
    }
}

/**
 * Bounded ring-buffer breadcrumb store shared across `:main` and `:canvas`.
 *
 * Uses SEC-03 canonical path resolution and applies [DiagnosticRedactor] before persistence.
 */
class BreadcrumbRecorder(
    private val storageFile: File,
    private val maxEntries: Int = MAX_BREADCRUMBS
) {
    constructor(context: Context) : this(
        storageFile = BackupEngine.resolveSafeChild(File(context.filesDir, "logs"), FILE_NAME)
    )

    init {
        storageFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
    }

    @Synchronized
    fun record(
        category: String,
        message: String,
        level: String = "info",
        processName: String = "main",
        timestamp: Long = System.currentTimeMillis()
    ) {
        try {
            val existing = readAll()
            val clean = Breadcrumb(
                timestamp = timestamp,
                category = category.take(48),
                message = DiagnosticRedactor.redactText(message).take(240),
                level = level.lowercase(Locale.US),
                processName = processName.substringAfterLast(":", processName).take(24)
            )
            val updated = appendAndTrim(existing, clean, maxEntries)
            writeAll(updated)
        } catch (_: Exception) {
            // Never let breadcrumb persistence interrupt runtime or crash handling
        }
    }

    @Synchronized
    fun readAll(): List<Breadcrumb> {
        if (!storageFile.exists()) return emptyList()
        return try {
            val text = storageFile.readText(Charsets.UTF_8).trim()
            if (text.isEmpty()) return emptyList()
            val arr = JSONArray(text)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(Breadcrumb.fromJson(obj))
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun readTail(count: Int = 50): List<Breadcrumb> {
        val all = readAll()
        return if (all.size > count) all.subList(all.size - count, all.size) else all
    }

    @Synchronized
    fun clear() {
        try {
            if (storageFile.exists()) storageFile.delete()
        } catch (_: Exception) {}
    }

    private fun writeAll(entries: List<Breadcrumb>) {
        storageFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
        val arr = JSONArray()
        for (entry in entries) {
            arr.put(entry.toJson())
        }
        val tmp = File(storageFile.parentFile, "${storageFile.name}.tmp")
        tmp.writeText(arr.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(storageFile)) {
            storageFile.writeText(arr.toString(), Charsets.UTF_8)
            tmp.delete()
        }
    }

    companion object {
        const val MAX_BREADCRUMBS = 100
        const val FILE_NAME = "breadcrumbs.json"

        fun appendAndTrim(
            existing: List<Breadcrumb>,
            newEntry: Breadcrumb,
            maxEntries: Int
        ): List<Breadcrumb> {
            val limit = maxEntries.coerceAtLeast(1)
            val combined = existing + newEntry
            return if (combined.size > limit) {
                combined.subList(combined.size - limit, combined.size)
            } else {
                combined
            }
        }

        @Volatile
        private var sharedInstance: BreadcrumbRecorder? = null

        private fun get(context: Context): BreadcrumbRecorder {
            return sharedInstance ?: synchronized(this) {
                sharedInstance ?: BreadcrumbRecorder(context.applicationContext).also {
                    sharedInstance = it
                }
            }
        }

        @JvmStatic
        fun record(
            context: Context,
            category: String,
            message: String,
            level: String = "info"
        ) {
            try {
                val proc = CrashHandler.getProcessName(context)
                get(context).record(
                    category = category,
                    message = message,
                    level = level,
                    processName = proc
                )
            } catch (_: Exception) {}
        }

        @JvmStatic
        fun readTail(context: Context, count: Int = 50): List<Breadcrumb> =
            get(context).readTail(count)

        @JvmStatic
        fun readAll(context: Context): List<Breadcrumb> =
            get(context).readAll()

        @JvmStatic
        fun clear(context: Context) = get(context).clear()
    }
}
