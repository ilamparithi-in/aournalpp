package dev.ilamparithi.aournalpp.logging

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import dev.ilamparithi.aournalpp.backup.engine.BackupEngine
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure, testable snapshot of an Android [ApplicationExitInfo] record.
 */
data class ExitReasonRecord(
    val pid: Int,
    val processName: String,
    val reasonCode: Int,
    val reasonName: String,
    val status: Int,
    val timestamp: Long,
    val importance: Int,
    val pssKb: Long,
    val rssKb: Long,
    val description: String,
    val traceSnippet: String = ""
) {
    val dedupKey: String
        get() = "$timestamp:$pid:$reasonCode"

    fun toJson(): JSONObject = JSONObject().apply {
        put("pid", pid)
        put("processName", processName)
        put("reasonCode", reasonCode)
        put("reasonName", reasonName)
        put("status", status)
        put("timestamp", timestamp)
        put("importance", importance)
        put("pssKb", pssKb)
        put("rssKb", rssKb)
        put("description", description)
        if (traceSnippet.isNotEmpty()) {
            put("traceSnippet", traceSnippet)
        }
    }

    companion object {
        fun fromJson(json: JSONObject): ExitReasonRecord = ExitReasonRecord(
            pid = json.optInt("pid", 0),
            processName = json.optString("processName", "unknown"),
            reasonCode = json.optInt("reasonCode", 0),
            reasonName = json.optString("reasonName", "UNKNOWN"),
            status = json.optInt("status", 0),
            timestamp = json.optLong("timestamp", 0L),
            importance = json.optInt("importance", 0),
            pssKb = json.optLong("pssKb", 0L),
            rssKb = json.optLong("rssKb", 0L),
            description = json.optString("description", ""),
            traceSnippet = json.optString("traceSnippet", "")
        )
    }
}

/**
 * Collects API 30+ `ActivityManager.getHistoricalProcessExitReasons` records across
 * `:main` and `:canvas` to capture ANRs, native crashes (SIGSEGV/SIGABRT), LMK kills,
 * and excessive-resource terminations that bypass JVM `UncaughtExceptionHandler`.
 */
object ProcessExitReasonCollector {

    private const val TAG = "ExitReasonCollector"
    private const val MAX_TRACE_BYTES = 32 * 1024
    private const val MAX_SEEN_KEYS = 200
    private const val MAX_HISTORY_RECORDS = 50
    private const val SEEN_FILE_NAME = "seen_exit_reasons.json"
    private const val HISTORY_FILE_NAME = "exit_reasons.json"

    // Numeric constants mirroring android.app.ApplicationExitInfo (stable API 30+ contract)
    // so pure JVM unit tests can exercise classification without Android stubs.
    const val REASON_UNKNOWN = 0
    const val REASON_EXIT_SELF = 1
    const val REASON_SIGNALED = 2
    const val REASON_LOW_MEMORY = 3
    const val REASON_CRASH = 4
    const val REASON_CRASH_NATIVE = 5
    const val REASON_ANR = 6
    const val REASON_INITIALIZATION_FAILURE = 7
    const val REASON_PERMISSION_CHANGE = 8
    const val REASON_EXCESSIVE_RESOURCE_USAGE = 9
    const val REASON_USER_REQUESTED = 10
    const val REASON_USER_STOPPED = 11
    const val REASON_DEPENDENCY_DIED = 12
    const val REASON_OTHER = 13
    const val REASON_FREEZER = 14
    const val REASON_PACKAGE_STATE_CHANGE = 15
    const val REASON_PACKAGE_UPDATED = 16

    fun reasonCodeToName(code: Int): String = when (code) {
        REASON_UNKNOWN -> "UNKNOWN"
        REASON_EXIT_SELF -> "EXIT_SELF"
        REASON_SIGNALED -> "SIGNALED"
        REASON_LOW_MEMORY -> "LOW_MEMORY"
        REASON_CRASH -> "CRASH"
        REASON_CRASH_NATIVE -> "CRASH_NATIVE"
        REASON_ANR -> "ANR"
        REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
        REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
        REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
        REASON_USER_REQUESTED -> "USER_REQUESTED"
        REASON_USER_STOPPED -> "USER_STOPPED"
        REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
        REASON_OTHER -> "OTHER"
        REASON_FREEZER -> "FREEZER"
        REASON_PACKAGE_STATE_CHANGE -> "PACKAGE_STATE_CHANGE"
        REASON_PACKAGE_UPDATED -> "PACKAGE_UPDATED"
        else -> "REASON_$code"
    }

    /**
     * Returns true only for abnormal exit reasons that warrant creating a [CrashReport].
     * Benign lifecycle exits (user swipe, update, self exit, permission change) are excluded.
     */
    fun shouldRecordAsCrashReport(reasonCode: Int): Boolean = when (reasonCode) {
        REASON_ANR,
        REASON_CRASH_NATIVE,
        REASON_LOW_MEMORY,
        REASON_EXCESSIVE_RESOURCE_USAGE,
        REASON_INITIALIZATION_FAILURE -> true
        else -> false
    }

    /**
     * Pure conversion from [ExitReasonRecord] to [CrashReport], applying standard redaction.
     */
    fun toCrashReport(
        record: ExitReasonRecord,
        deviceMetadata: DeviceMetadata,
        breadcrumbs: List<String> = emptyList()
    ): CrashReport {
        val timeFormatted = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(record.timestamp))
        val processSuffix = record.processName.substringAfterLast(":", "main").replace(Regex("[^a-zA-Z0-9]"), "")
        val reasonSlug = record.reasonName.lowercase(Locale.US)
        val reportId = "exit_${timeFormatted}_${processSuffix}_${reasonSlug}_${record.pid}"

        val crashType = when (record.reasonCode) {
            REASON_ANR -> CrashType.ANR
            REASON_CRASH_NATIVE -> CrashType.NATIVE_PROCESS
            else -> CrashType.PROCESS_EXIT
        }

        val errorClass = "ProcessExit (${record.reasonName})"
        val safeDescription = DiagnosticRedactor.redactText(
            record.description.ifBlank { "Process ${record.processName} exited with ${record.reasonName} (status=${record.status})" }
        )
        val detailLines = buildString {
            appendLine("Reason: ${record.reasonName} (${record.reasonCode})")
            appendLine("Process: ${record.processName} (pid=${record.pid})")
            appendLine("Status: ${record.status}")
            appendLine("Importance: ${record.importance}")
            if (record.pssKb > 0 || record.rssKb > 0) {
                appendLine("Memory: PSS=${record.pssKb / 1024} MB, RSS=${record.rssKb / 1024} MB")
            }
            if (record.description.isNotBlank()) {
                appendLine("Description: $safeDescription")
            }
            if (record.traceSnippet.isNotBlank()) {
                appendLine()
                appendLine("--- System Trace Snippet ---")
                append(DiagnosticRedactor.redactText(record.traceSnippet))
            }
        }.trimEnd()

        return CrashReport(
            id = reportId,
            timestamp = record.timestamp,
            type = crashType,
            processName = record.processName,
            threadName = null,
            errorClass = errorClass,
            errorMessage = safeDescription,
            stackTrace = detailLines,
            deviceMetadata = deviceMetadata,
            recentLogs = emptyList(),
            breadcrumbs = DiagnosticRedactor.redactLines(breadcrumbs),
            exitCode = record.status
        )
    }

    /**
     * Collects unseen exit reasons from the OS, saves history, and persists new fault reports
     * into [CrashLogStorage]. Safe to call on any API level (no-op below API 30).
     *
     * @return list of newly recorded [CrashReport]s.
     */
    fun collectNewExitReasons(
        context: Context,
        storage: CrashLogStorage = CrashLogStorage(context)
    ): List<CrashReport> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        return collectApi30(context, storage)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun collectApi30(context: Context, storage: CrashLogStorage): List<CrashReport> {
        val logsDir = File(context.filesDir, "logs").apply { mkdirs() }
        val seenFile = BackupEngine.resolveSafeChild(logsDir, SEEN_FILE_NAME)
        val historyFile = BackupEngine.resolveSafeChild(logsDir, HISTORY_FILE_NAME)

        val actManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return emptyList()

        val rawReasons: List<ApplicationExitInfo> = try {
            actManager.getHistoricalProcessExitReasons(context.packageName, 0, MAX_HISTORY_RECORDS)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to query historical process exit reasons", e)
            return emptyList()
        }

        val records = rawReasons.map { info ->
            val trace = if (shouldRecordAsCrashReport(info.reason)) {
                readTraceSnippet(info)
            } else {
                ""
            }
            ExitReasonRecord(
                pid = info.pid,
                processName = info.processName,
                reasonCode = info.reason,
                reasonName = reasonCodeToName(info.reason),
                status = info.status,
                timestamp = info.timestamp,
                importance = info.importance,
                pssKb = info.pss,
                rssKb = info.rss,
                description = DiagnosticRedactor.redactText(info.description ?: ""),
                traceSnippet = trace
            )
        }.sortedByDescending { it.timestamp }

        // Save full history snapshot for diagnostic bundle export
        writeHistory(historyFile, records)

        val seenKeys = readSeenKeys(seenFile).toMutableSet()
        val newlyRecorded = mutableListOf<CrashReport>()
        val deviceMetadata = CrashHandler.extractDeviceMetadata(context)
        val breadcrumbs = BreadcrumbRecorder.readTail(context, 40).map { it.toDisplayLine() }

        for (record in records) {
            if (record.dedupKey in seenKeys) continue
            seenKeys.add(record.dedupKey)
            if (shouldRecordAsCrashReport(record.reasonCode)) {
                try {
                    val report = toCrashReport(record, deviceMetadata, breadcrumbs)
                    storage.saveCrashReport(report)
                    newlyRecorded.add(report)
                    Log.i(TAG, "Captured exit reason crash report: ${report.id}")
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to save exit reason report for ${record.dedupKey}", e)
                }
            }
        }

        writeSeenKeys(seenFile, seenKeys)
        return newlyRecorded
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun readTraceSnippet(info: ApplicationExitInfo): String {
        return try {
            info.traceInputStream?.use { stream ->
                val buffer = ByteArray(MAX_TRACE_BYTES)
                var totalRead = 0
                while (totalRead < buffer.size) {
                    val read = stream.read(buffer, totalRead, buffer.size - totalRead)
                    if (read <= 0) break
                    totalRead += read
                }
                if (totalRead <= 0) "" else DiagnosticRedactor.redactText(String(buffer, 0, totalRead, Charsets.UTF_8))
            } ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    fun readStoredHistory(context: Context): List<ExitReasonRecord> {
        val logsDir = File(context.filesDir, "logs")
        val historyFile = BackupEngine.resolveSafeChild(logsDir, HISTORY_FILE_NAME)
        return readHistory(historyFile)
    }

    fun readHistory(historyFile: File): List<ExitReasonRecord> {
        if (!historyFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(historyFile.readText(Charsets.UTF_8))
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(ExitReasonRecord.fromJson(obj))
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun writeHistory(historyFile: File, records: List<ExitReasonRecord>) {
        try {
            historyFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
            val arr = JSONArray()
            for (record in records.take(MAX_HISTORY_RECORDS)) {
                arr.put(record.toJson())
            }
            historyFile.writeText(arr.toString(2), Charsets.UTF_8)
        } catch (_: Exception) {}
    }

    fun readSeenKeys(seenFile: File): Set<String> {
        if (!seenFile.exists()) return emptySet()
        return try {
            val arr = JSONArray(seenFile.readText(Charsets.UTF_8))
            buildSet {
                for (i in 0 until arr.length()) {
                    add(arr.optString(i))
                }
            }
        } catch (_: Exception) {
            emptySet()
        }
    }

    fun writeSeenKeys(seenFile: File, keys: Set<String>) {
        try {
            seenFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
            val trimmed = keys.toList().sortedDescending().take(MAX_SEEN_KEYS)
            seenFile.writeText(JSONArray(trimmed).toString(), Charsets.UTF_8)
        } catch (_: Exception) {}
    }
}
