package dev.ilamparithi.aournalpp.notifications

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persistent store tracking per-service sync errors (beyond transient in-memory queue failures),
 * mass-deletion circuit-breaker holds, and user swipe-dismissal acknowledgments across restarts.
 */
data class ServiceErrorAlert(
    val serviceId: String,
    val serviceName: String,
    val summary: String,
    val details: List<String> = emptyList(),
    val generation: Long = 1L,
    val acknowledgedGeneration: Long = 0L,
    val updatedAtMs: Long = 0L
) {
    val isAcknowledged: Boolean get() = acknowledgedGeneration >= generation
}

data class MassDeletionCandidate(
    val relativePath: String,
    val scope: String,
    val resolvedRemotePath: String,
    val classificationName: String
)

data class MassDeletionHold(
    val serviceId: String,
    val serviceName: String,
    val pendingCount: Int,
    val updatedAtMs: Long = 0L,
    val candidates: List<MassDeletionCandidate> = emptyList()
)

data class SyncAlertSnapshot(
    val serviceErrors: Map<String, ServiceErrorAlert> = emptyMap(),
    val massDeletionHolds: Map<String, MassDeletionHold> = emptyMap(),
    val lastCompletedUploadedCount: Int = 0,
    val lastCompletedAtMs: Long = 0L,
    val completedDismissed: Boolean = true
)

class SyncAlertStore internal constructor(
    private val loadRaw: () -> String?,
    private val saveRaw: (String) -> Unit
) {
    companion object {
        private const val PREFS_NAME = "aournal_sync_alerts_store"
        private const val KEY_JSON = "sync_alerts_json"

        @Volatile
        private var INSTANCE: SyncAlertStore? = null

        fun getInstance(context: Context): SyncAlertStore {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: createFromPrefs(
                    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                ).also { INSTANCE = it }
            }
        }

        private fun createFromPrefs(prefs: SharedPreferences): SyncAlertStore {
            return SyncAlertStore(
                loadRaw = { prefs.getString(KEY_JSON, null) },
                saveRaw = { json -> prefs.edit().putString(KEY_JSON, json).apply() }
            )
        }

        fun createInMemoryForTesting(): SyncAlertStore {
            var backing: String? = null
            return SyncAlertStore(loadRaw = { backing }, saveRaw = { backing = it })
        }

        fun resetInstanceForTesting() {
            INSTANCE = null
        }
    }

    private val _state = MutableStateFlow(loadSnapshot())
    val state: StateFlow<SyncAlertSnapshot> = _state.asStateFlow()

    @Synchronized
    fun recordServiceError(
        serviceId: String,
        serviceName: String,
        summary: String,
        details: List<String> = emptyList(),
        nowMs: Long = System.currentTimeMillis()
    ) {
        val current = _state.value
        val existing = current.serviceErrors[serviceId]
        val nextGen = (existing?.generation ?: 0L) + 1L
        val updated = current.serviceErrors + (
            serviceId to ServiceErrorAlert(
                serviceId = serviceId,
                serviceName = serviceName,
                summary = summary,
                details = details.take(6),
                generation = nextGen,
                acknowledgedGeneration = existing?.acknowledgedGeneration ?: 0L,
                updatedAtMs = nowMs
            )
        )
        persist(current.copy(serviceErrors = updated))
    }

    @Synchronized
    fun acknowledgeServiceError(serviceId: String, generation: Long? = null) {
        val current = _state.value
        val existing = current.serviceErrors[serviceId] ?: return
        val ackGen = maxOf(existing.acknowledgedGeneration, generation ?: existing.generation)
        if (ackGen == existing.acknowledgedGeneration) return
        val updated = current.serviceErrors + (serviceId to existing.copy(acknowledgedGeneration = ackGen))
        persist(current.copy(serviceErrors = updated))
    }

    @Synchronized
    fun clearServiceError(serviceId: String) {
        val current = _state.value
        if (serviceId !in current.serviceErrors) return
        persist(current.copy(serviceErrors = current.serviceErrors - serviceId))
    }

    @Synchronized
    fun clearAllErrors() {
        val current = _state.value
        if (current.serviceErrors.isEmpty()) return
        persist(current.copy(serviceErrors = emptyMap()))
    }

    @Synchronized
    fun recordMassDeletionHold(
        serviceId: String,
        serviceName: String,
        pendingCount: Int,
        candidates: List<MassDeletionCandidate> = emptyList(),
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (pendingCount <= 0) {
            clearMassDeletionHold(serviceId)
            return
        }
        val current = _state.value
        val existingCandidates = current.massDeletionHolds[serviceId]?.candidates.orEmpty()
        val effectiveCandidates = if (candidates.isNotEmpty()) candidates else existingCandidates
        val updated = current.massDeletionHolds + (
            serviceId to MassDeletionHold(
                serviceId = serviceId,
                serviceName = serviceName,
                pendingCount = pendingCount,
                updatedAtMs = nowMs,
                candidates = effectiveCandidates
            )
        )
        persist(current.copy(massDeletionHolds = updated))
    }

    @Synchronized
    fun clearMassDeletionHold(serviceId: String) {
        val current = _state.value
        if (serviceId !in current.massDeletionHolds) return
        persist(current.copy(massDeletionHolds = current.massDeletionHolds - serviceId))
    }

    @Synchronized
    fun recordCompletedSummary(uploadedCount: Int, nowMs: Long = System.currentTimeMillis()) {
        if (uploadedCount <= 0) {
            dismissCompletedSummary()
            return
        }
        val current = _state.value
        persist(
            current.copy(
                lastCompletedUploadedCount = uploadedCount,
                lastCompletedAtMs = nowMs,
                completedDismissed = false
            )
        )
    }

    @Synchronized
    fun dismissCompletedSummary() {
        val current = _state.value
        if (current.completedDismissed && current.lastCompletedUploadedCount == 0) return
        persist(current.copy(lastCompletedUploadedCount = 0, completedDismissed = true))
    }

    @Synchronized
    fun removeService(serviceId: String) {
        val current = _state.value
        val newErrors = current.serviceErrors - serviceId
        val newHolds = current.massDeletionHolds - serviceId
        if (newErrors.size == current.serviceErrors.size && newHolds.size == current.massDeletionHolds.size) return
        persist(current.copy(serviceErrors = newErrors, massDeletionHolds = newHolds))
    }

    @Synchronized
    fun pruneToEnabledServices(enabledServiceIds: Set<String>) {
        val current = _state.value
        val newErrors = current.serviceErrors.filterKeys { it in enabledServiceIds || it == NotificationIds.TAG_GLOBAL }
        val newHolds = current.massDeletionHolds.filterKeys { it in enabledServiceIds }
        if (enabledServiceIds.isEmpty()) {
            persist(SyncAlertSnapshot())
            return
        }
        if (newErrors.size == current.serviceErrors.size && newHolds.size == current.massDeletionHolds.size) return
        persist(current.copy(serviceErrors = newErrors, massDeletionHolds = newHolds))
    }

    private fun persist(snapshot: SyncAlertSnapshot) {
        _state.value = snapshot
        val root = JSONObject()
        val errorsArr = JSONArray()
        snapshot.serviceErrors.values.forEach { err ->
            errorsArr.put(
                JSONObject().apply {
                    put("serviceId", err.serviceId)
                    put("serviceName", err.serviceName)
                    put("summary", err.summary)
                    put("generation", err.generation)
                    put("acknowledgedGeneration", err.acknowledgedGeneration)
                    put("updatedAtMs", err.updatedAtMs)
                    put("details", JSONArray(err.details))
                }
            )
        }
        root.put("errors", errorsArr)

        val holdsArr = JSONArray()
        snapshot.massDeletionHolds.values.forEach { hold ->
            holdsArr.put(
                JSONObject().apply {
                    put("serviceId", hold.serviceId)
                    put("serviceName", hold.serviceName)
                    put("pendingCount", hold.pendingCount)
                    put("updatedAtMs", hold.updatedAtMs)
                    val candArr = JSONArray()
                    hold.candidates.forEach { c ->
                        candArr.put(
                            JSONObject().apply {
                                put("relativePath", c.relativePath)
                                put("scope", c.scope)
                                put("resolvedRemotePath", c.resolvedRemotePath)
                                put("classificationName", c.classificationName)
                            }
                        )
                    }
                    put("candidates", candArr)
                }
            )
        }
        root.put("holds", holdsArr)
        root.put("lastCompletedUploadedCount", snapshot.lastCompletedUploadedCount)
        root.put("lastCompletedAtMs", snapshot.lastCompletedAtMs)
        root.put("completedDismissed", snapshot.completedDismissed)
        saveRaw(root.toString())
    }

    private fun loadSnapshot(): SyncAlertSnapshot {
        val raw = loadRaw() ?: return SyncAlertSnapshot()
        return try {
            val root = JSONObject(raw)
            val errors = linkedMapOf<String, ServiceErrorAlert>()
            val errArr = root.optJSONArray("errors") ?: JSONArray()
            for (i in 0 until errArr.length()) {
                val obj = errArr.optJSONObject(i) ?: continue
                val detailsArr = obj.optJSONArray("details") ?: JSONArray()
                val details = buildList {
                    for (j in 0 until detailsArr.length()) {
                        detailsArr.optString(j).takeIf { it.isNotBlank() }?.let(::add)
                    }
                }
                val serviceId = obj.optString("serviceId").takeIf { it.isNotBlank() } ?: continue
                errors[serviceId] = ServiceErrorAlert(
                    serviceId = serviceId,
                    serviceName = obj.optString("serviceName", serviceId),
                    summary = obj.optString("summary"),
                    details = details,
                    generation = obj.optLong("generation", 1L),
                    acknowledgedGeneration = obj.optLong("acknowledgedGeneration", 0L),
                    updatedAtMs = obj.optLong("updatedAtMs", 0L)
                )
            }

            val holds = linkedMapOf<String, MassDeletionHold>()
            val holdsArr = root.optJSONArray("holds") ?: JSONArray()
            for (i in 0 until holdsArr.length()) {
                val obj = holdsArr.optJSONObject(i) ?: continue
                val serviceId = obj.optString("serviceId").takeIf { it.isNotBlank() } ?: continue
                val count = obj.optInt("pendingCount", 0)
                if (count > 0) {
                    val candArr = obj.optJSONArray("candidates") ?: JSONArray()
                    val candidates = buildList {
                        for (j in 0 until candArr.length()) {
                            val c = candArr.optJSONObject(j) ?: continue
                            val rel = c.optString("relativePath").takeIf { it.isNotBlank() } ?: continue
                            add(
                                MassDeletionCandidate(
                                    relativePath = rel,
                                    scope = c.optString("scope", "notes"),
                                    resolvedRemotePath = c.optString("resolvedRemotePath"),
                                    classificationName = c.optString("classificationName", "REMOTE_DELETION")
                                )
                            )
                        }
                    }
                    holds[serviceId] = MassDeletionHold(
                        serviceId = serviceId,
                        serviceName = obj.optString("serviceName", serviceId),
                        pendingCount = count,
                        updatedAtMs = obj.optLong("updatedAtMs", 0L),
                        candidates = candidates
                    )
                }
            }

            SyncAlertSnapshot(
                serviceErrors = errors,
                massDeletionHolds = holds,
                lastCompletedUploadedCount = root.optInt("lastCompletedUploadedCount", 0),
                lastCompletedAtMs = root.optLong("lastCompletedAtMs", 0L),
                completedDismissed = root.optBoolean("completedDismissed", true)
            )
        } catch (_: Exception) {
            SyncAlertSnapshot()
        }
    }
}
