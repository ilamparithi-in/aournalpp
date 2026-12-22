package dev.ilamparithi.aournalpp.runtime

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import dev.ilamparithi.aournalpp.CanvasActivity
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.notifications.AppNotificationManager
import dev.ilamparithi.aournalpp.notifications.NotificationChannels
import dev.ilamparithi.aournalpp.notifications.NotificationIds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground Service running in the isolated `:canvas` process.
 *
 * Keeps the Linux environment (`libXlorie.so`, Openbox, and Xournal++) alive in RAM
 * with an `oom_score_adj <= 200` (FOREGROUND_SERVICE) priority when the user temporarily
 * switches apps or turns off the screen.
 *
 * Prevents Android's Low Memory Killer (LMK) and Phantom Process Killer from terminating
 * the X11 and Xournal++ processes while a note session is active.
 */
class CanvasSessionService : Service() {

    data class BackgroundInterval(val startMs: Long, val endMs: Long)

    enum class QuotaAction {
        NONE,
        SEND_REMINDER,
        AUTO_SAVE_AND_CLOSE
    }

    companion object {
        private const val TAG = "CanvasSessionService"
        const val CHANNEL_ID = NotificationChannels.CHANNEL_CANVAS_ACTIVE
        const val ALERT_CHANNEL_ID = NotificationChannels.CHANNEL_CANVAS_ALERTS
        const val NOTIFICATION_ID = NotificationIds.CANVAS_SESSION_ID
        const val NOTIFICATION_ALERT_ID = NotificationIds.CANVAS_ALERT_ID

        const val ACTION_START = "dev.ilamparithi.aournalpp.action.START_CANVAS_SESSION"
        const val ACTION_UPDATE_TITLE = "dev.ilamparithi.aournalpp.action.UPDATE_CANVAS_SESSION_TITLE"
        const val ACTION_UPDATE_SYNC_PROGRESS = "dev.ilamparithi.aournalpp.action.UPDATE_CANVAS_SYNC_PROGRESS"
        const val ACTION_SET_FOREGROUND_STATE = "dev.ilamparithi.aournalpp.action.SET_CANVAS_FOREGROUND_STATE"
        const val ACTION_SET_RECORDING_STATE = "dev.ilamparithi.aournalpp.action.SET_CANVAS_RECORDING_STATE"
        const val ACTION_STOP = "dev.ilamparithi.aournalpp.action.STOP_CANVAS_SESSION"

        const val EXTRA_NOTE_TITLE = "extra_note_title"
        const val EXTRA_NOTE_COUNT = "extra_note_count"
        const val EXTRA_IS_SYNCING = "extra_is_syncing"
        const val EXTRA_SYNC_SERVICE_NAME = "extra_sync_service_name"
        const val EXTRA_SYNC_CURRENT_INDEX = "extra_sync_current_index"
        const val EXTRA_SYNC_TOTAL_COUNT = "extra_sync_total_count"
        const val EXTRA_IS_FOREGROUND = "extra_is_foreground"
        const val EXTRA_IS_RECORDING = "extra_is_recording"

        private const val QUOTA_PREFS_NAME = "canvas_quota_prefs"
        private const val KEY_BG_INTERVALS = "bg_intervals"
        private const val KEY_LAST_REMINDER_MS = "last_reminder_ms"

        const val QUOTA_WINDOW_MS = 24L * 60L * 60L * 1000L
        const val REMINDER_THRESHOLD_MS = 5L * 60L * 60L * 1000L
        const val AUTO_CLOSE_THRESHOLD_MS = (5L * 60L + 45L) * 60L * 1000L
        private const val QUOTA_POLL_INTERVAL_MS = 60_000L

        /**
         * Parses serialized `"start:end,..."` intervals, discarding any entries that ended
         * completely before `[nowMs - windowMs]`.
         */
        fun parseIntervals(
            raw: String?,
            nowMs: Long,
            windowMs: Long = QUOTA_WINDOW_MS
        ): List<BackgroundInterval> {
            if (raw.isNullOrBlank()) return emptyList()
            val windowStart = nowMs - windowMs
            return raw.split(",")
                .mapNotNull { token ->
                    val parts = token.split(":")
                    if (parts.size != 2) return@mapNotNull null
                    val start = parts[0].toLongOrNull() ?: return@mapNotNull null
                    val end = parts[1].toLongOrNull() ?: return@mapNotNull null
                    if (end <= start || end <= windowStart || start >= nowMs) return@mapNotNull null
                    BackgroundInterval(maxOf(start, windowStart), minOf(end, nowMs))
                }
        }

        /**
         * Serializes pruned background intervals falling inside `[nowMs - windowMs, nowMs]`.
         */
        fun serializeIntervals(
            intervals: List<BackgroundInterval>,
            nowMs: Long,
            windowMs: Long = QUOTA_WINDOW_MS
        ): String {
            val windowStart = nowMs - windowMs
            return intervals
                .mapNotNull { interval ->
                    val s = maxOf(interval.startMs, windowStart)
                    val e = minOf(interval.endMs, nowMs)
                    if (e > s) BackgroundInterval(s, e) else null
                }
                .joinToString(",") { "${it.startMs}:${it.endMs}" }
        }

        /**
         * Computes cumulative milliseconds spent in the background within the rolling `[nowMs - windowMs, nowMs]` window.
         */
        fun pruneAndComputeUsedMs(
            intervals: List<BackgroundInterval>,
            activeSegmentStartMs: Long?,
            nowMs: Long,
            windowMs: Long = QUOTA_WINDOW_MS
        ): Long {
            val windowStart = nowMs - windowMs
            var total = 0L
            for (interval in intervals) {
                val start = maxOf(interval.startMs, windowStart)
                val end = minOf(interval.endMs, nowMs)
                if (end > start) {
                    total += (end - start)
                }
            }
            if (activeSegmentStartMs != null) {
                val start = maxOf(activeSegmentStartMs, windowStart)
                if (nowMs > start) {
                    total += (nowMs - start)
                }
            }
            return total
        }

        /**
         * Evaluates which quota protection action to trigger given cumulative background duration.
         */
        fun evaluateQuotaAction(
            usedMs: Long,
            reminderSent: Boolean,
            autoCloseTriggered: Boolean,
            reminderThresholdMs: Long = REMINDER_THRESHOLD_MS,
            autoCloseThresholdMs: Long = AUTO_CLOSE_THRESHOLD_MS
        ): QuotaAction {
            if (!autoCloseTriggered && usedMs >= autoCloseThresholdMs) {
                return QuotaAction.AUTO_SAVE_AND_CLOSE
            }
            if (!reminderSent && usedMs >= reminderThresholdMs) {
                return QuotaAction.SEND_REMINDER
            }
            return QuotaAction.NONE
        }

        @Volatile
        private var isRunning: Boolean = false

        fun isSessionActive(): Boolean = isRunning

        /**
         * Pure helper to format human-readable notification text.
         */
        fun formatNotificationText(noteTitle: String?, noteCount: Int = 1): String {
            val title = noteTitle?.trim()
            if (title.isNullOrBlank()) {
                return if (noteCount > 1) "Note session active +${noteCount - 1}" else "Note session active"
            }
            val formattedTitle = if (noteCount > 1) "$title +${noteCount - 1}" else title
            return "Editing: $formattedTitle"
        }

        fun formatNotificationText(context: Context, noteTitle: String?, noteCount: Int = 1): String {
            val title = noteTitle?.trim()
            if (title.isNullOrBlank()) {
                val base = context.getString(R.string.notification_canvas_active)
                return if (noteCount > 1) "$base +${noteCount - 1}" else base
            }
            val formattedTitle = if (noteCount > 1) "$title +${noteCount - 1}" else title
            return context.getString(R.string.notification_canvas_editing, formattedTitle)
        }

        /**
         * Pure helper to format sync subtext for the persistent canvas card.
         */
        fun formatSyncSubText(serviceName: String?, current: Int, total: Int): String? {
            if (total <= 0) return null
            val srv = serviceName?.trim()?.takeIf { it.isNotEmpty() }
            return if (srv != null) {
                "Syncing $srv ($current/$total)"
            } else {
                "Syncing ($current/$total)"
            }
        }

        fun formatSyncSubText(context: Context, serviceName: String?, current: Int, total: Int): String? {
            if (total <= 0) return null
            val srv = serviceName?.trim()?.takeIf { it.isNotEmpty() }
            return if (srv != null) {
                context.getString(R.string.notification_sync_subtext_service, srv, current, total)
            } else {
                context.getString(R.string.notification_sync_subtext, current, total)
            }
        }

        /**
         * Helper to start the foreground canvas session.
         */
        fun startSession(context: Context, noteTitle: String? = null, noteCount: Int = 1) {
            val intent = Intent(context, CanvasSessionService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_NOTE_TITLE, noteTitle)
                putExtra(EXTRA_NOTE_COUNT, noteCount)
            }
            try {
                context.startForegroundService(intent)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to start CanvasSessionService", e)
            }
        }

        /**
         * Helper to update the displayed note title and active note count in the active notification.
         */
        fun updateTitle(context: Context, noteTitle: String?, noteCount: Int = 1) {
            if (!isRunning) return
            val intent = Intent(context, CanvasSessionService::class.java).apply {
                action = ACTION_UPDATE_TITLE
                putExtra(EXTRA_NOTE_TITLE, noteTitle)
                putExtra(EXTRA_NOTE_COUNT, noteCount)
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to send title update to CanvasSessionService", e)
            }
        }

        /**
         * Helper to update sync progress displayed on the persistent notification card.
         */
        fun updateSyncProgress(
            context: Context,
            isSyncing: Boolean,
            serviceName: String? = null,
            currentIndex: Int = 0,
            totalCount: Int = 0
        ) {
            if (!isRunning) return
            val intent = Intent(context, CanvasSessionService::class.java).apply {
                action = ACTION_UPDATE_SYNC_PROGRESS
                putExtra(EXTRA_IS_SYNCING, isSyncing)
                putExtra(EXTRA_SYNC_SERVICE_NAME, serviceName)
                putExtra(EXTRA_SYNC_CURRENT_INDEX, currentIndex)
                putExtra(EXTRA_SYNC_TOTAL_COUNT, totalCount)
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to send sync progress to CanvasSessionService", e)
            }
        }

        /**
         * Reports whether CanvasActivity is currently visible in the foreground so Android 15+
         * rolling background quota tracking counts only background duration.
         */
        fun setForegroundState(context: Context, isInForeground: Boolean) {
            if (!isRunning) return
            val intent = Intent(context, CanvasSessionService::class.java).apply {
                action = ACTION_SET_FOREGROUND_STATE
                putExtra(EXTRA_IS_FOREGROUND, isInForeground)
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to update foreground state in CanvasSessionService", e)
            }
        }

        /**
         * Reports whether audio recording via the AAudio bridge is active so the service
         * upgrades/downgrades its foreground service type to include `microphone` (ADR 0023).
         */
        fun setRecordingState(context: Context, isRecording: Boolean) {
            if (!isRunning) return
            val intent = Intent(context, CanvasSessionService::class.java).apply {
                action = ACTION_SET_RECORDING_STATE
                putExtra(EXTRA_IS_RECORDING, isRecording)
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to update recording state in CanvasSessionService", e)
            }
        }

        /**
         * Helper to stop the foreground canvas session.
         */
        fun stopSession(context: Context) {
            val intent = Intent(context, CanvasSessionService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to stop CanvasSessionService", e)
            }
        }
    }

    private var currentNoteTitle: String? = null
    private var currentNoteCount: Int = 1
    private var isSyncingState: Boolean = false
    private var isRecordingState: Boolean = false
    private var syncServiceName: String? = null
    private var syncCurrentIndex: Int = 0
    private var syncTotalCount: Int = 0

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var quotaMonitorJob: Job? = null
    private var isCanvasInForeground: Boolean = true
    private var activeBackgroundStartMs: Long? = null
    @Volatile
    private var autoCloseTriggered: Boolean = false
    @Volatile
    private var autoCloseCompletedCleanly: Boolean = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var appNotificationManager: AppNotificationManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        appNotificationManager = AppNotificationManager(this)
        NotificationChannels.ensureAll(this)
    }

    override fun onDestroy() {
        commitActiveBackgroundSegment(System.currentTimeMillis())
        quotaMonitorJob?.cancel()
        quotaMonitorJob = null
        serviceScope.cancel()
        isRunning = false
        super.onDestroy()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            super.onTimeout(startId, fgsType)
        }
        Log.w(TAG, "dataSync FGS timeout invoked (startId=$startId, fgsType=$fgsType). Stopping immediately.")
        commitActiveBackgroundSegment(System.currentTimeMillis())
        quotaMonitorJob?.cancel()
        if (!autoCloseCompletedCleanly) {
            postQuotaAlertNotification(
                title = getString(R.string.notification_canvas_quota_timeout_title),
                message = getString(R.string.notification_canvas_quota_timeout_text),
                openMainApp = true
            )
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
        mainHandler.post {
            CanvasActivity.currentInstance()?.handleQuotaTimeoutShutdown()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                Log.i(TAG, "Stopping canvas session foreground service")
                commitActiveBackgroundSegment(System.currentTimeMillis())
                quotaMonitorJob?.cancel()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE_TITLE -> {
                if (!isRunning) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val newTitle = intent.getStringExtra(EXTRA_NOTE_TITLE)
                val newCount = intent.getIntExtra(EXTRA_NOTE_COUNT, currentNoteCount)
                if ((!newTitle.isNullOrBlank() && newTitle != currentNoteTitle) || newCount != currentNoteCount) {
                    currentNoteTitle = newTitle ?: currentNoteTitle
                    currentNoteCount = newCount
                    val notification = buildNotification(currentNoteTitle, currentNoteCount)
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.notify(NOTIFICATION_ID, notification)
                }
                return START_NOT_STICKY
            }
            ACTION_UPDATE_SYNC_PROGRESS -> {
                if (!isRunning) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                isSyncingState = intent.getBooleanExtra(EXTRA_IS_SYNCING, false)
                syncServiceName = intent.getStringExtra(EXTRA_SYNC_SERVICE_NAME)
                syncCurrentIndex = intent.getIntExtra(EXTRA_SYNC_CURRENT_INDEX, 0)
                syncTotalCount = intent.getIntExtra(EXTRA_SYNC_TOTAL_COUNT, 0)
                val notification = buildNotification(currentNoteTitle, currentNoteCount)
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.notify(NOTIFICATION_ID, notification)
                return START_NOT_STICKY
            }
            ACTION_SET_FOREGROUND_STATE -> {
                if (!isRunning) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val foreground = intent.getBooleanExtra(EXTRA_IS_FOREGROUND, true)
                onCanvasForegroundStateChanged(foreground)
                return START_NOT_STICKY
            }
            ACTION_SET_RECORDING_STATE -> {
                if (!isRunning) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                isRecordingState = intent.getBooleanExtra(EXTRA_IS_RECORDING, false)
                updateForegroundServiceType()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val title = intent.getStringExtra(EXTRA_NOTE_TITLE) ?: currentNoteTitle
                val count = intent.getIntExtra(EXTRA_NOTE_COUNT, currentNoteCount)
                currentNoteTitle = title
                currentNoteCount = count
                val notification = buildNotification(title, count)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(
                            NOTIFICATION_ID,
                            notification,
                            resolveForegroundServiceType()
                        )
                    } else {
                        startForeground(NOTIFICATION_ID, notification)
                    }
                    Log.i(TAG, "CanvasSessionService started in foreground for: $title (count=$count)")
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to startForeground CanvasSessionService", e)
                    isRunning = false
                    stopSelf()
                }
                return START_NOT_STICKY
            }
            else -> {
                if (!isRunning) {
                    stopSelf()
                }
                return START_NOT_STICKY
            }
        }
    }

    private fun resolveForegroundServiceType(): Int {
        val base = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return base
        }
        val hasMicPerm = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        return if (AudioBridgePolicy.shouldEnableMicrophoneForegroundType(isRecordingState, hasMicPerm)) {
            base or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            base
        }
    }

    private fun updateForegroundServiceType() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val notification = buildNotification(currentNoteTitle, currentNoteCount)
        try {
            startForeground(NOTIFICATION_ID, notification, resolveForegroundServiceType())
            Log.i(TAG, "Updated CanvasSessionService FGS type (recording=$isRecordingState)")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to update CanvasSessionService FGS type", e)
        }
    }

    private fun onCanvasForegroundStateChanged(foreground: Boolean) {
        if (foreground) {
            appNotificationManager.cancelCanvasAlert()
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            isCanvasInForeground = foreground
            return
        }
        val nowMs = System.currentTimeMillis()
        isCanvasInForeground = foreground
        if (foreground) {
            commitActiveBackgroundSegment(nowMs)
            quotaMonitorJob?.cancel()
            quotaMonitorJob = null
        } else {
            if (activeBackgroundStartMs == null) {
                activeBackgroundStartMs = nowMs
            }
            ensureQuotaMonitorRunning()
        }
    }

    private fun commitActiveBackgroundSegment(nowMs: Long) {
        val segStart = activeBackgroundStartMs ?: return
        activeBackgroundStartMs = null
        if (nowMs <= segStart) return
        val prefs = getSharedPreferences(QUOTA_PREFS_NAME, Context.MODE_PRIVATE)
        val existing = parseIntervals(prefs.getString(KEY_BG_INTERVALS, null), nowMs)
        val updated = existing + BackgroundInterval(segStart, nowMs)
        prefs.edit().putString(KEY_BG_INTERVALS, serializeIntervals(updated, nowMs)).apply()
    }

    private fun ensureQuotaMonitorRunning() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        if (quotaMonitorJob?.isActive == true) return
        quotaMonitorJob = serviceScope.launch {
            while (isActive && !isCanvasInForeground && isRunning) {
                evaluateBackgroundQuotaTick()
                delay(QUOTA_POLL_INTERVAL_MS)
            }
        }
    }

    private fun evaluateBackgroundQuotaTick() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        val nowMs = System.currentTimeMillis()
        val prefs = getSharedPreferences(QUOTA_PREFS_NAME, Context.MODE_PRIVATE)
        val intervals = parseIntervals(prefs.getString(KEY_BG_INTERVALS, null), nowMs)
        val usedMs = pruneAndComputeUsedMs(intervals, activeBackgroundStartMs, nowMs)
        val lastReminderMs = prefs.getLong(KEY_LAST_REMINDER_MS, 0L)
        val reminderRecentlySent = lastReminderMs > 0L && (nowMs - lastReminderMs) < (QUOTA_WINDOW_MS - REMINDER_THRESHOLD_MS)

        when (evaluateQuotaAction(usedMs, reminderRecentlySent, autoCloseTriggered)) {
            QuotaAction.SEND_REMINDER -> {
                prefs.edit().putLong(KEY_LAST_REMINDER_MS, nowMs).apply()
                postQuotaAlertNotification(
                    title = getString(R.string.notification_canvas_quota_reminder_title),
                    message = getString(R.string.notification_canvas_quota_reminder_text),
                    openMainApp = false
                )
            }
            QuotaAction.AUTO_SAVE_AND_CLOSE -> {
                autoCloseTriggered = true
                commitActiveBackgroundSegment(nowMs)
                quotaMonitorJob?.cancel()
                mainHandler.post {
                    val activity = CanvasActivity.currentInstance()
                    if (activity == null) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        return@post
                    }
                    activity.performQuotaAutoSaveAndClose { closedCleanly, _ ->
                        if (closedCleanly) {
                            autoCloseCompletedCleanly = true
                            postQuotaAlertNotification(
                                title = getString(R.string.notification_canvas_quota_autoclosed_title),
                                message = getString(R.string.notification_canvas_quota_autoclosed_text),
                                openMainApp = true
                            )
                            stopForeground(STOP_FOREGROUND_REMOVE)
                            stopSelf()
                        } else {
                            postQuotaAlertNotification(
                                title = getString(R.string.notification_canvas_quota_blocked_title),
                                message = getString(R.string.notification_canvas_quota_blocked_text),
                                openMainApp = false
                            )
                        }
                    }
                }
            }
            QuotaAction.NONE -> Unit
        }
    }

    private fun postQuotaAlertNotification(title: String, message: String, openMainApp: Boolean) {
        appNotificationManager.postCanvasAlert(title, message, openMainApp)
    }

    private fun buildNotification(noteTitle: String?, noteCount: Int = currentNoteCount): Notification {
        val contentText = formatNotificationText(this, noteTitle, noteCount)
        val subText = if (isSyncingState) formatSyncSubText(this, syncServiceName, syncCurrentIndex, syncTotalCount) else null
        return appNotificationManager.buildCanvasSessionNotification(
            contentText = contentText,
            subText = subText,
            syncCurrent = syncCurrentIndex,
            syncTotal = syncTotalCount
        )
    }
}
