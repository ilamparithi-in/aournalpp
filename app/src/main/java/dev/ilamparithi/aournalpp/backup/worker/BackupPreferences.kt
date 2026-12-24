package dev.ilamparithi.aournalpp.backup.worker

import android.content.Context
import android.content.SharedPreferences
import dev.ilamparithi.aournalpp.backup.model.ConflictResolutionPolicy
import dev.ilamparithi.aournalpp.backup.model.LocalDeletionPolicy
import dev.ilamparithi.aournalpp.backup.model.RemoteDeletionPolicy
import dev.ilamparithi.aournalpp.backup.queue.FileTransferQueueManager

/**
 * Storage and configuration for background automation preferences, sync constraints,
 * and default deletion policies.
 */
class BackupPreferences(context: Context) {

    companion object {
        private const val PREFS_NAME = "aournal_cloud_backup_prefs"
        private const val KEY_AUTO_BACKUP_ON_EXIT = "auto_backup_on_exit"
        private const val KEY_CHECK_REMOTE_CHANGES_ON_LAUNCH = "check_remote_changes_on_launch"
        private const val KEY_PERIODIC_SYNC_INTERVAL_MINUTES = "periodic_sync_interval_minutes"
        private const val KEY_DAILY_SCHEDULED_SYNC = "daily_scheduled_sync"
        private const val KEY_DAILY_SCHEDULED_HOUR = "daily_scheduled_hour"
        private const val KEY_DAILY_SCHEDULED_MINUTE = "daily_scheduled_minute"
        private const val KEY_WIFI_ONLY = "wifi_only"
        private const val KEY_CONCURRENCY_WORKERS = "concurrency_workers"
        private const val KEY_CONFLICT_POLICY = "conflict_policy"
        private const val KEY_SYNC_TRASH = "sync_trash"
        private const val KEY_REMOTE_DELETION_POLICY = "remote_deletion_policy"
        private const val KEY_LOCAL_DELETION_POLICY = "local_deletion_policy"
        private const val KEY_MAX_DELETION_COUNT = "max_deletion_count"
        private const val KEY_MAX_DELETION_PERCENTAGE = "max_deletion_percentage"
        private const val KEY_APP_DATA_BACKUP_REMINDER_OPEN_COUNT = "app_data_backup_reminder_open_count"
        private const val KEY_APP_DATA_BACKUP_REMINDER_NEVER = "app_data_backup_reminder_never"

        val CIRCUIT_BREAKER_MAX_FILES_RANGE = 1..25
        val CIRCUIT_BREAKER_MAX_PERCENTAGE_RANGE = 5..50
        const val MIN_PERIODIC_SYNC_INTERVAL_MINUTES = 15
        const val MAX_PERIODIC_SYNC_INTERVAL_MINUTES = 1440
        val PERIODIC_SYNC_INTERVAL_OPTIONS = listOf(0, 15, 30, 60, 1440)

        /**
         * Normalizes saved sync intervals so legacy sub-15-minute values (such as 5 minutes)
         * migrate cleanly to Android WorkManager's 15-minute minimum while preserving 0 (Manual Only).
         */
        fun normalizePeriodicSyncIntervalMinutes(minutes: Int): Int {
            return when {
                minutes <= 0 -> 0
                minutes < MIN_PERIODIC_SYNC_INTERVAL_MINUTES -> MIN_PERIODIC_SYNC_INTERVAL_MINUTES
                minutes > MAX_PERIODIC_SYNC_INTERVAL_MINUTES -> MAX_PERIODIC_SYNC_INTERVAL_MINUTES
                else -> minutes
            }
        }

        fun isScheduledBackgroundInterval(minutes: Int): Boolean =
            minutes in MIN_PERIODIC_SYNC_INTERVAL_MINUTES..MAX_PERIODIC_SYNC_INTERVAL_MINUTES

        fun isValidMaxDeletionCount(count: Int): Boolean = count in CIRCUIT_BREAKER_MAX_FILES_RANGE
        fun isValidMaxDeletionPercentage(percentage: Int): Boolean = percentage in CIRCUIT_BREAKER_MAX_PERCENTAGE_RANGE
    }

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        FileTransferQueueManager.setConcurrencyWorkers(concurrencyWorkers)
    }

    var isAutoBackupOnExitEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_BACKUP_ON_EXIT, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_BACKUP_ON_EXIT, value).apply()

    var isCheckRemoteChangesOnLaunchEnabled: Boolean
        get() = prefs.getBoolean(KEY_CHECK_REMOTE_CHANGES_ON_LAUNCH, true)
        set(value) = prefs.edit().putBoolean(KEY_CHECK_REMOTE_CHANGES_ON_LAUNCH, value).apply()

    var periodicSyncIntervalMinutes: Int
        get() {
            val raw = prefs.getInt(KEY_PERIODIC_SYNC_INTERVAL_MINUTES, MIN_PERIODIC_SYNC_INTERVAL_MINUTES) // 0 = Manual, 15, 30, 60, 1440
            val normalized = normalizePeriodicSyncIntervalMinutes(raw)
            if (normalized != raw && prefs.contains(KEY_PERIODIC_SYNC_INTERVAL_MINUTES)) {
                prefs.edit().putInt(KEY_PERIODIC_SYNC_INTERVAL_MINUTES, normalized).apply()
            }
            return normalized
        }
        set(value) = prefs.edit().putInt(
            KEY_PERIODIC_SYNC_INTERVAL_MINUTES,
            normalizePeriodicSyncIntervalMinutes(value)
        ).apply()

    var isDailyScheduledSyncEnabled: Boolean
        get() = prefs.getBoolean(KEY_DAILY_SCHEDULED_SYNC, false)
        set(value) = prefs.edit().putBoolean(KEY_DAILY_SCHEDULED_SYNC, value).apply()

    var dailyScheduledHour: Int
        get() = prefs.getInt(KEY_DAILY_SCHEDULED_HOUR, 2) // Default 02:00 AM
        set(value) = prefs.edit().putInt(KEY_DAILY_SCHEDULED_HOUR, value).apply()

    var dailyScheduledMinute: Int
        get() = prefs.getInt(KEY_DAILY_SCHEDULED_MINUTE, 0)
        set(value) = prefs.edit().putInt(KEY_DAILY_SCHEDULED_MINUTE, value).apply()

    var isWifiOnlyEnabled: Boolean
        get() = prefs.getBoolean(KEY_WIFI_ONLY, true)
        set(value) = prefs.edit().putBoolean(KEY_WIFI_ONLY, value).apply()

    var concurrencyWorkers: Int
        get() = prefs.getInt(KEY_CONCURRENCY_WORKERS, 2).coerceIn(1, 4)
        set(value) {
            val clamped = value.coerceIn(1, 4)
            prefs.edit().putInt(KEY_CONCURRENCY_WORKERS, clamped).apply()
            FileTransferQueueManager.setConcurrencyWorkers(clamped)
        }

    var defaultConflictPolicy: ConflictResolutionPolicy
        get() {
            val id = prefs.getString(KEY_CONFLICT_POLICY, ConflictResolutionPolicy.ASK_USER.id) ?: ConflictResolutionPolicy.ASK_USER.id
            return ConflictResolutionPolicy.fromId(id)
        }
        set(value) = prefs.edit().putString(KEY_CONFLICT_POLICY, value.id).apply()

    var isSyncTrashEnabled: Boolean
        get() = prefs.getBoolean(KEY_SYNC_TRASH, false)
        set(value) = prefs.edit().putBoolean(KEY_SYNC_TRASH, value).apply()

    var defaultRemoteDeletionPolicy: RemoteDeletionPolicy
        get() {
            val id = prefs.getString(KEY_REMOTE_DELETION_POLICY, RemoteDeletionPolicy.MOVE_TO_REMOTE_TRASH.id)
                ?: RemoteDeletionPolicy.MOVE_TO_REMOTE_TRASH.id
            return RemoteDeletionPolicy.fromId(id)
        }
        set(value) = prefs.edit().putString(KEY_REMOTE_DELETION_POLICY, value.id).apply()

    var defaultLocalDeletionPolicy: LocalDeletionPolicy
        get() {
            val id = prefs.getString(KEY_LOCAL_DELETION_POLICY, LocalDeletionPolicy.MOVE_TO_LOCAL_TRASH.id)
                ?: LocalDeletionPolicy.MOVE_TO_LOCAL_TRASH.id
            return LocalDeletionPolicy.fromId(id)
        }
        set(value) = prefs.edit().putString(KEY_LOCAL_DELETION_POLICY, value.id).apply()

    var defaultMaxDeletionCount: Int
        get() = prefs.getInt(KEY_MAX_DELETION_COUNT, 5)
        set(value) = prefs.edit().putInt(KEY_MAX_DELETION_COUNT, value).apply()

    var defaultMaxDeletionPercentage: Int
        get() = prefs.getInt(KEY_MAX_DELETION_PERCENTAGE, 25)
        set(value) = prefs.edit().putInt(KEY_MAX_DELETION_PERCENTAGE, value).apply()

    var appDataBackupReminderOpenCount: Int
        get() = prefs.getInt(KEY_APP_DATA_BACKUP_REMINDER_OPEN_COUNT, 0)
        set(value) = prefs.edit().putInt(KEY_APP_DATA_BACKUP_REMINDER_OPEN_COUNT, value.coerceAtLeast(0)).apply()

    var isAppDataBackupReminderNever: Boolean
        get() = prefs.getBoolean(KEY_APP_DATA_BACKUP_REMINDER_NEVER, false)
        set(value) = prefs.edit().putBoolean(KEY_APP_DATA_BACKUP_REMINDER_NEVER, value).apply()

    fun resetAppDataBackupReminderCount() {
        appDataBackupReminderOpenCount = 0
    }
}
