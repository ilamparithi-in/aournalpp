package dev.ilamparithi.aournalpp.ui.settings.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.ilamparithi.aournalpp.data.AppPreferences
import dev.ilamparithi.aournalpp.logging.CrashLogStorage
import dev.ilamparithi.aournalpp.logging.CrashReport
import dev.ilamparithi.aournalpp.logging.CrashReportUploadQueue
import dev.ilamparithi.aournalpp.logging.CrashReportingConfig
import dev.ilamparithi.aournalpp.logging.CrashUploadRecord
import dev.ilamparithi.aournalpp.logging.CrashUploadStatus
import dev.ilamparithi.aournalpp.logging.CrashUploadWorker
import dev.ilamparithi.aournalpp.logging.DiagnosticBundleExporter
import dev.ilamparithi.aournalpp.logging.DsnSource
import dev.ilamparithi.aournalpp.logging.LogEntry
import dev.ilamparithi.aournalpp.logging.LogLevel
import dev.ilamparithi.aournalpp.logging.LogcatReader
import dev.ilamparithi.aournalpp.logging.SentryDsn
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class LogTab {
    CRASHES,
    LIVE_LOGS
}

val DEFAULT_LOG_LEVELS: Set<LogLevel> = setOf(
    LogLevel.DEBUG,
    LogLevel.INFO,
    LogLevel.WARN,
    LogLevel.ERROR
)

data class LogManagerUiState(
    val activeTab: LogTab = LogTab.CRASHES,
    val crashReports: List<CrashReport> = emptyList(),
    val selectedCrashReport: CrashReport? = null,
    val liveLogs: List<LogEntry> = emptyList(),
    val filteredLogs: List<LogEntry> = emptyList(),
    val selectedLogLevels: Set<LogLevel> = DEFAULT_LOG_LEVELS,
    val selectedLogLevel: LogLevel? = null,
    val searchQuery: String = "",
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isAutoRefreshEnabled: Boolean = true,
    val feedbackMessage: String? = null,
    val isExportingBundle: Boolean = false,
    val isCrashReportingEnabled: Boolean = false,
    val customDsn: String = "",
    val dsnSource: DsnSource = DsnSource.NONE,
    val uploadStates: Map<String, CrashUploadRecord> = emptyMap(),
    val pendingUploadCount: Int = 0
)

class LogManagerViewModel @JvmOverloads constructor(
    application: Application,
    private val storage: CrashLogStorage = CrashLogStorage(application),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
    private val logReader: (maxLines: Int) -> List<LogEntry> = { LogcatReader.readLogcat(it) },
    private val logClearer: () -> Unit = { LogcatReader.clearLogcat() },
    private val uploadQueue: CrashReportUploadQueue = CrashReportUploadQueue(application),
    private val crashReportingEnabledReader: () -> Boolean = { CrashReportingConfig.isEnabled(application) },
    private val crashReportingEnabledWriter: (Boolean) -> Unit = { AppPreferences.setCrashReportingEnabled(application, it) },
    private val customDsnReader: () -> String = { CrashReportingConfig.getCustomDsn(application) },
    private val customDsnWriter: (String) -> Unit = { AppPreferences.setCustomGlitchTipDsn(application, it) },
    private val uploadScheduler: () -> Unit = { CrashUploadWorker.scheduleImmediate(application) }
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(LogManagerUiState(isLoading = true))
    val uiState: StateFlow<LogManagerUiState> = _uiState.asStateFlow()

    private var lastKnownLogTail: String? = null
    private var isFirstLoad = true

    init {
        loadData(silent = false)
    }

    fun loadData(silent: Boolean = false) {
        viewModelScope.launch(ioDispatcher) {
            val crashes = storage.getAllCrashReports()
            val uploadStates = uploadQueue.getAllStates()
            val pendingCount = crashes.count { report ->
                val state = uploadStates[report.id]
                state == null || state.status == CrashUploadStatus.PENDING ||
                    (state.status == CrashUploadStatus.FAILED && state.attempts < CrashReportUploadQueue.MAX_ATTEMPTS)
            }
            val reportingEnabled = try { crashReportingEnabledReader() } catch (_: Exception) { false }
            val customDsn = try { customDsnReader() } catch (_: Exception) { "" }
            val dsnSource = CrashReportingConfig.resolveDsnSource(customDsn)
            val rawLogs = logReader(1000)

            val markedLogs = if (isFirstLoad) {
                isFirstLoad = false
                lastKnownLogTail = rawLogs.lastOrNull()?.raw
                rawLogs
            } else {
                val previousTail = lastKnownLogTail
                val lastIdx = if (previousTail != null) {
                    rawLogs.indexOfLast { it.raw == previousTail }
                } else -1

                lastKnownLogTail = rawLogs.lastOrNull()?.raw

                if (lastIdx in 0 until rawLogs.lastIndex) {
                    rawLogs.mapIndexed { index, entry ->
                        if (index > lastIdx) entry.copy(isNew = true) else entry
                    }
                } else {
                    rawLogs
                }
            }

            val current = _uiState.value
            val filtered = withContext(defaultDispatcher) {
                LogcatReader.filterLogsByLevels(
                    entries = markedLogs,
                    levels = current.selectedLogLevels,
                    query = current.searchQuery
                )
            }

            withContext(mainDispatcher) {
                _uiState.update { state ->
                    state.copy(
                        crashReports = crashes,
                        liveLogs = markedLogs,
                        filteredLogs = filtered,
                        isLoading = false,
                        isRefreshing = false,
                        isCrashReportingEnabled = reportingEnabled,
                        customDsn = customDsn,
                        dsnSource = dsnSource,
                        uploadStates = uploadStates,
                        pendingUploadCount = pendingCount
                    )
                }
            }
        }
    }

    fun refresh(silent: Boolean = false) {
        if (!silent) {
            _uiState.update { it.copy(isRefreshing = true) }
        }
        loadData(silent)
    }

    fun switchTab(tab: LogTab) {
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == LogTab.LIVE_LOGS && _uiState.value.liveLogs.isEmpty()) {
            refresh()
        }
    }

    fun toggleLogLevel(level: LogLevel) {
        _uiState.update { current ->
            val newLevels = if (level in current.selectedLogLevels) {
                current.selectedLogLevels - level
            } else {
                current.selectedLogLevels + level
            }
            val filtered = LogcatReader.filterLogsByLevels(
                entries = current.liveLogs,
                levels = newLevels,
                query = current.searchQuery
            )
            current.copy(
                selectedLogLevels = newLevels,
                filteredLogs = filtered
            )
        }
    }

    fun setLogLevel(level: LogLevel?) {
        _uiState.update { current ->
            val newLevel = if (current.selectedLogLevel == level) null else level
            val newLevels = if (newLevel != null) setOf(newLevel) else DEFAULT_LOG_LEVELS
            val filtered = LogcatReader.filterLogsByLevels(
                entries = current.liveLogs,
                levels = newLevels,
                query = current.searchQuery
            )
            current.copy(
                selectedLogLevel = newLevel,
                selectedLogLevels = newLevels,
                filteredLogs = filtered
            )
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { current ->
            val filtered = LogcatReader.filterLogsByLevels(
                entries = current.liveLogs,
                levels = current.selectedLogLevels,
                query = query
            )
            current.copy(searchQuery = query, filteredLogs = filtered)
        }
    }

    fun toggleAutoRefresh() {
        _uiState.update { it.copy(isAutoRefreshEnabled = !it.isAutoRefreshEnabled) }
    }

    fun setAutoRefreshEnabled(enabled: Boolean) {
        _uiState.update { it.copy(isAutoRefreshEnabled = enabled) }
    }

    fun clearLiveLogs() {
        viewModelScope.launch(ioDispatcher) {
            logClearer()
            lastKnownLogTail = null
            withContext(mainDispatcher) {
                _uiState.update { current ->
                    current.copy(
                        liveLogs = emptyList(),
                        filteredLogs = emptyList(),
                        feedbackMessage = "Logs cleared"
                    )
                }
            }
        }
    }

    fun selectCrashReport(report: CrashReport?) {
        _uiState.update { it.copy(selectedCrashReport = report) }
    }

    fun deleteCrashReport(reportId: String) {
        viewModelScope.launch(ioDispatcher) {
            storage.deleteCrashReport(reportId)
            uploadQueue.remove(reportId)
            val updated = storage.getAllCrashReports()
            val states = uploadQueue.getAllStates()
            val pendingCount = updated.count { report ->
                val s = states[report.id]
                s == null || s.status == CrashUploadStatus.PENDING ||
                    (s.status == CrashUploadStatus.FAILED && s.attempts < CrashReportUploadQueue.MAX_ATTEMPTS)
            }
            withContext(mainDispatcher) {
                _uiState.update { current ->
                    current.copy(
                        crashReports = updated,
                        uploadStates = states,
                        pendingUploadCount = pendingCount,
                        selectedCrashReport = if (current.selectedCrashReport?.id == reportId) null else current.selectedCrashReport,
                        feedbackMessage = "Crash report deleted"
                    )
                }
            }
        }
    }

    fun clearAllCrashReports() {
        viewModelScope.launch(ioDispatcher) {
            val count = storage.clearAllCrashReports()
            uploadQueue.clear()
            withContext(mainDispatcher) {
                _uiState.update { current ->
                    current.copy(
                        crashReports = emptyList(),
                        uploadStates = emptyMap(),
                        pendingUploadCount = 0,
                        selectedCrashReport = null,
                        feedbackMessage = "Cleared $count crash report(s)"
                    )
                }
            }
        }
    }

    fun setCrashReportingEnabled(enabled: Boolean) {
        crashReportingEnabledWriter(enabled)
        _uiState.update { it.copy(isCrashReportingEnabled = enabled) }
        if (enabled && _uiState.value.dsnSource != DsnSource.NONE) {
            uploadScheduler()
        }
    }

    fun setCustomDsn(rawDsn: String): Boolean {
        val trimmed = rawDsn.trim()
        if (trimmed.isNotEmpty() && SentryDsn.parse(trimmed) == null) {
            return false
        }
        customDsnWriter(trimmed)
        val source = CrashReportingConfig.resolveDsnSource(trimmed)
        _uiState.update { it.copy(customDsn = trimmed, dsnSource = source) }
        if (_uiState.value.isCrashReportingEnabled && source != DsnSource.NONE) {
            uploadScheduler()
        }
        return true
    }

    fun triggerPendingUploads() {
        if (!_uiState.value.isCrashReportingEnabled || _uiState.value.dsnSource == DsnSource.NONE) return
        uploadScheduler()
        _uiState.update { it.copy(feedbackMessage = "Scheduled crash report upload") }
    }

    fun exportDiagnosticBundleToCache(onReady: (File) -> Unit, onError: (Throwable) -> Unit) {
        _uiState.update { it.copy(isExportingBundle = true) }
        viewModelScope.launch(ioDispatcher) {
            val result = runCatching {
                DiagnosticBundleExporter.exportToCache(
                    context = getApplication(),
                    storage = storage,
                    logReader = logReader
                )
            }
            withContext(mainDispatcher) {
                _uiState.update { it.copy(isExportingBundle = false) }
                result.onSuccess(onReady).onFailure(onError)
            }
        }
    }

    fun exportDiagnosticBundleToUri(uri: Uri, successMessage: String, errorMessageProvider: (String) -> String) {
        _uiState.update { it.copy(isExportingBundle = true) }
        viewModelScope.launch(ioDispatcher) {
            val result = DiagnosticBundleExporter.exportToUri(
                context = getApplication(),
                uri = uri,
                storage = storage,
                logReader = logReader
            )
            withContext(mainDispatcher) {
                _uiState.update { state ->
                    state.copy(
                        isExportingBundle = false,
                        feedbackMessage = if (result.isSuccess) {
                            successMessage
                        } else {
                            errorMessageProvider(result.exceptionOrNull()?.localizedMessage ?: "Unknown error")
                        }
                    )
                }
            }
        }
    }

    fun clearFeedbackMessage() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }
}
