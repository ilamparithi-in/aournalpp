package dev.ilamparithi.aournalpp.notifications

import kotlin.math.abs

/**
 * Central registry of notification IDs, tags, group keys, and deterministic
 * PendingIntent request codes.
 *
 * Uses per-service notification tags so errors, progress, conflicts, and mass-deletion
 * holds for each cloud service update and clear independently without colliding.
 */
object NotificationIds {
    // Cloud Sync IDs
    const val SYNC_FOREGROUND_ID = 4096
    const val SYNC_PROGRESS_SERVICE_ID = 4100
    const val SYNC_PROGRESS_SUMMARY_ID = 4101
    const val SYNC_ERROR_SERVICE_ID = 4200
    const val SYNC_ERROR_SUMMARY_ID = 4201
    const val SYNC_COMPLETED_ID = 4300
    const val SYNC_CONFLICT_ID = 4400
    const val SYNC_MASS_DELETION_ID = 4500

    // Canvas Session IDs
    const val CANVAS_SESSION_ID = 2001
    const val CANVAS_ALERT_ID = 2002

    // Audio Playback MediaSession ID
    const val AUDIO_PLAYBACK_ID = 2100

    // Tags
    const val TAG_GLOBAL = "global"

    // Group Keys
    const val GROUP_SYNC_PROGRESS = "dev.ilamparithi.aournalpp.group.SYNC_PROGRESS"
    const val GROUP_SYNC_ERRORS = "dev.ilamparithi.aournalpp.group.SYNC_ERRORS"
    const val GROUP_SYNC_ACTIONS = "dev.ilamparithi.aournalpp.group.SYNC_ACTIONS"

    // Auto-expiration for transient completed sync cards
    const val COMPLETION_TIMEOUT_MS = 30L * 60L * 1000L

    fun serviceTag(serviceId: String?): String = serviceId?.takeIf { it.isNotBlank() } ?: TAG_GLOBAL

    /**
     * Generates a deterministic, collision-resistant PendingIntent request code scoped
     * by action/notification [kind] and optional [tag].
     */
    fun stableRequestCode(kind: Int, tag: String? = null): Int {
        val normalized = serviceTag(tag)
        val raw = (kind * 31) + normalized.hashCode()
        return abs(raw and 0x7FFFFFFF)
    }
}
