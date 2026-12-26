package dev.ilamparithi.aournalpp.logging

import android.content.Context
import dev.ilamparithi.aournalpp.backup.engine.BackupEngine
import org.json.JSONObject
import java.io.File

enum class CrashUploadStatus {
    PENDING,
    UPLOADED,
    FAILED
}

data class CrashUploadRecord(
    val status: CrashUploadStatus,
    val attempts: Int = 0,
    val lastAttemptMs: Long = 0L,
    val lastError: String? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("status", status.name)
        put("attempts", attempts)
        put("lastAttemptMs", lastAttemptMs)
        if (!lastError.isNullOrBlank()) {
            put("lastError", lastError)
        }
    }

    companion object {
        fun fromJson(json: JSONObject): CrashUploadRecord {
            val status = try {
                CrashUploadStatus.valueOf(json.optString("status", CrashUploadStatus.PENDING.name))
            } catch (_: Exception) {
                CrashUploadStatus.PENDING
            }
            return CrashUploadRecord(
                status = status,
                attempts = json.optInt("attempts", 0),
                lastAttemptMs = json.optLong("lastAttemptMs", 0L),
                lastError = json.optString("lastError").takeIf { it.isNotBlank() }
            )
        }
    }
}

/**
 * Tracks opt-in upload state for locally stored crash reports so reports are never
 * double-uploaded and users can inspect pending/sent/failed statuses.
 */
class CrashReportUploadQueue(
    private val stateFile: File
) {
    constructor(context: Context) : this(
        stateFile = BackupEngine.resolveSafeChild(File(context.filesDir, "logs"), FILE_NAME)
    )

    init {
        stateFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
    }

    @Synchronized
    fun getAllStates(): Map<String, CrashUploadRecord> {
        if (!stateFile.exists()) return emptyMap()
        return try {
            val root = JSONObject(stateFile.readText(Charsets.UTF_8))
            buildMap {
                val keys = root.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val obj = root.optJSONObject(key) ?: continue
                    put(key, CrashUploadRecord.fromJson(obj))
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    @Synchronized
    fun getStatus(reportId: String): CrashUploadStatus =
        getAllStates()[reportId]?.status ?: CrashUploadStatus.PENDING

    @Synchronized
    fun getPendingReports(allReports: List<CrashReport>): List<CrashReport> {
        val states = getAllStates()
        return allReports.filter { report ->
            val record = states[report.id]
            record == null || (record.status == CrashUploadStatus.PENDING) ||
                (record.status == CrashUploadStatus.FAILED && record.attempts < MAX_ATTEMPTS)
        }
    }

    @Synchronized
    fun markUploaded(reportId: String, nowMs: Long = System.currentTimeMillis()) {
        val map = getAllStates().toMutableMap()
        val prev = map[reportId]
        map[reportId] = CrashUploadRecord(
            status = CrashUploadStatus.UPLOADED,
            attempts = (prev?.attempts ?: 0) + 1,
            lastAttemptMs = nowMs,
            lastError = null
        )
        writeAll(map)
    }

    @Synchronized
    fun markFailed(reportId: String, error: String, permanent: Boolean = false, nowMs: Long = System.currentTimeMillis()) {
        val map = getAllStates().toMutableMap()
        val prev = map[reportId]
        val nextAttempts = if (permanent) MAX_ATTEMPTS else (prev?.attempts ?: 0) + 1
        map[reportId] = CrashUploadRecord(
            status = CrashUploadStatus.FAILED,
            attempts = nextAttempts,
            lastAttemptMs = nowMs,
            lastError = DiagnosticRedactor.redactText(error).take(200)
        )
        writeAll(map)
    }

    @Synchronized
    fun remove(reportId: String) {
        val map = getAllStates().toMutableMap()
        if (map.remove(reportId) != null) {
            writeAll(map)
        }
    }

    @Synchronized
    fun pruneMissing(existingReportIds: Set<String>) {
        val map = getAllStates()
        val filtered = map.filterKeys { it in existingReportIds }
        if (filtered.size != map.size) {
            writeAll(filtered)
        }
    }

    @Synchronized
    fun clear() {
        try {
            if (stateFile.exists()) stateFile.delete()
        } catch (_: Exception) {}
    }

    private fun writeAll(states: Map<String, CrashUploadRecord>) {
        try {
            stateFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
            val root = JSONObject()
            for ((id, rec) in states) {
                root.put(id, rec.toJson())
            }
            stateFile.writeText(root.toString(2), Charsets.UTF_8)
        } catch (_: Exception) {}
    }

    companion object {
        const val FILE_NAME = "upload_state.json"
        const val MAX_ATTEMPTS = 5
    }
}
