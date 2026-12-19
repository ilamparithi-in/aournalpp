package dev.ilamparithi.aournalpp.runtime

import android.content.Context
import android.system.ErrnoException
import android.system.Os
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlin.time.Duration.Companion.milliseconds
import org.json.JSONObject
import java.io.File

/**
 * Metadata representing an active background or foreground canvas session.
 */
data class ActiveSessionInfo(
    val isRunning: Boolean,
    val pid: Int,
    val activeNotePath: String?,
    val documentTitle: String?,
    val openWindowCount: Int = 1,
    val lastTimestamp: Long = System.currentTimeMillis(),
    val baseUiScale: String? = null,
    val baseLocale: String? = null,
    val baseGtkTheme: String? = null,
    val baseNotesDir: String? = null
)

/**
 * Multi-process safe tracker for the active X11/Canvas session.
 * Stores session metadata in a temporary file and verifies PID liveness
 * to prevent stale or ghost sessions across app restarts or crashes.
 */
object ActiveSessionTracker {
    private const val TAG = "ActiveSessionTracker"
    private const val SESSION_FILE_NAME = ".active_canvas_session.json"

    private fun getSessionFile(baseDir: File): File {
        return File(baseDir, SESSION_FILE_NAME)
    }

    private fun getSessionFile(env: LinuxEnvironment): File {
        return getSessionFile(env.tmpDir)
    }

    private fun getSessionFile(context: Context): File {
        val env = LinuxEnvironment(context)
        return getSessionFile(env)
    }

    fun isPidAlive(pid: Int): Boolean {
        if (pid <= 0) return false
        val procFile = File("/proc/$pid")
        if (procFile.exists()) return true
        return try {
            Os.kill(pid, 0)
            true
        } catch (e: ErrnoException) {
            false
        } catch (_: Throwable) {
            false
        }
    }

    private fun logDebug(message: String) {
        try {
            Log.d(TAG, message)
        } catch (_: Throwable) {}
    }

    private fun logError(message: String, throwable: Throwable? = null) {
        try {
            Log.e(TAG, message, throwable)
        } catch (_: Throwable) {}
    }

    private fun logWarn(message: String) {
        try {
            Log.w(TAG, message)
        } catch (_: Throwable) {}
    }

    private val sessionEventTrigger = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    fun notifySessionChanged() {
        sessionEventTrigger.tryEmit(Unit)
    }

    @Synchronized
    fun setActiveSession(
        baseDir: File,
        info: ActiveSessionInfo
    ) {
        try {
            val file = getSessionFile(baseDir)
            if (!baseDir.exists()) baseDir.mkdirs()
            val obj = JSONObject().apply {
                put("isRunning", info.isRunning)
                put("pid", info.pid)
                put("activeNotePath", info.activeNotePath ?: "")
                put("documentTitle", info.documentTitle ?: "")
                put("openWindowCount", info.openWindowCount)
                put("lastTimestamp", info.lastTimestamp)
                put("baseUiScale", info.baseUiScale ?: "")
                put("baseLocale", info.baseLocale ?: "")
                put("baseGtkTheme", info.baseGtkTheme ?: "")
                put("baseNotesDir", info.baseNotesDir ?: "")
            }
            file.writeText(obj.toString(2))
            logDebug("Active session recorded: pid=${info.pid}, title=${info.documentTitle}, windows=${info.openWindowCount}")
            notifySessionChanged()
        } catch (e: Exception) {
            logError("Failed to write active session state", e)
        }
    }

    @Synchronized
    fun setActiveSession(
        context: Context,
        env: LinuxEnvironment,
        info: ActiveSessionInfo
    ) = setActiveSession(env.tmpDir, info)

    @Synchronized
    fun updateTitle(
        baseDir: File,
        title: String?
    ) {
        val current = getActiveSession(baseDir) ?: return
        setActiveSession(baseDir, current.copy(documentTitle = title, lastTimestamp = System.currentTimeMillis()))
    }

    @Synchronized
    fun updateTitle(
        context: Context,
        env: LinuxEnvironment,
        title: String?
    ) = updateTitle(env.tmpDir, title)

    @Synchronized
    fun updateWindowCount(
        baseDir: File,
        count: Int
    ) {
        if (count <= 0) {
            clearActiveSession(baseDir)
            return
        }
        val current = getActiveSession(baseDir) ?: return
        setActiveSession(baseDir, current.copy(openWindowCount = count, lastTimestamp = System.currentTimeMillis()))
    }

    @Synchronized
    fun updateWindowCount(
        context: Context,
        env: LinuxEnvironment,
        count: Int
    ) = updateWindowCount(env.tmpDir, count)

    @Synchronized
    fun clearActiveSession(baseDir: File) {
        try {
            val file = getSessionFile(baseDir)
            if (file.exists()) {
                file.delete()
            }
            logDebug("Active session cleared.")
            notifySessionChanged()
        } catch (e: Exception) {
            logWarn("Failed to clear active session file")
        }
    }

    @Synchronized
    fun clearActiveSession(context: Context, env: LinuxEnvironment) = clearActiveSession(env.tmpDir)

    @Synchronized
    fun getActiveSession(baseDir: File): ActiveSessionInfo? {
        val file = getSessionFile(baseDir)
        if (!file.exists() || !file.canRead()) return null

        return try {
            val text = file.readText().trim()
            if (text.isEmpty()) return null

            val obj = JSONObject(text)
            val isRunning = obj.optBoolean("isRunning", false)
            val pid = obj.optInt("pid", -1)
            val notePath = obj.optString("activeNotePath", "").takeIf { it.isNotEmpty() }
            val title = obj.optString("documentTitle", "").takeIf { it.isNotEmpty() }
            val windowCount = obj.optInt("openWindowCount", 1)
            val timestamp = obj.optLong("lastTimestamp", System.currentTimeMillis())
            val baseUiScale = obj.optString("baseUiScale", "").takeIf { it.isNotEmpty() }
            val baseLocale = obj.optString("baseLocale", "").takeIf { it.isNotEmpty() }
            val baseGtkTheme = obj.optString("baseGtkTheme", "").takeIf { it.isNotEmpty() }
            val baseNotesDir = obj.optString("baseNotesDir", "").takeIf { it.isNotEmpty() }

            if (isRunning && pid > 0 && windowCount > 0) {
                if (isPidAlive(pid)) {
                    ActiveSessionInfo(
                        isRunning = true,
                        pid = pid,
                        activeNotePath = notePath,
                        documentTitle = title,
                        openWindowCount = windowCount,
                        lastTimestamp = timestamp,
                        baseUiScale = baseUiScale,
                        baseLocale = baseLocale,
                        baseGtkTheme = baseGtkTheme,
                        baseNotesDir = baseNotesDir
                    )
                } else {
                    logWarn("Active session PID $pid is dead. Cleaning up stale session file.")
                    file.delete()
                    null
                }
            } else {
                if (windowCount <= 0) {
                    file.delete()
                }
                null
            }
        } catch (e: Exception) {
            logWarn("Failed to read active session file")
            null
        }
    }

    @Synchronized
    fun getActiveSession(context: Context, env: LinuxEnvironment = LinuxEnvironment(context)): ActiveSessionInfo? {
        return getActiveSession(env.tmpDir)
    }

    fun isSessionActive(baseDir: File): Boolean {
        return getActiveSession(baseDir)?.isRunning == true
    }

    fun isSessionActive(context: Context, env: LinuxEnvironment = LinuxEnvironment(context)): Boolean {
        return getActiveSession(env.tmpDir)?.isRunning == true
    }

    fun activeSessionFlow(
        baseDir: File,
        pollIntervalMs: Long = 1000L
    ): Flow<ActiveSessionInfo?> = kotlinx.coroutines.flow.channelFlow {
        // Send initial state immediately to any new subscriber
        send(getActiveSession(baseDir))

        val triggerJob = launch {
            sessionEventTrigger.collect {
                send(getActiveSession(baseDir))
            }
        }

        while (isActive) {
            delay(pollIntervalMs.milliseconds)
            send(getActiveSession(baseDir))
        }
        triggerJob.cancel()
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    fun activeSessionFlow(
        context: Context,
        env: LinuxEnvironment = LinuxEnvironment(context),
        pollIntervalMs: Long = 1000L
    ): Flow<ActiveSessionInfo?> = activeSessionFlow(env.tmpDir, pollIntervalMs)
}
