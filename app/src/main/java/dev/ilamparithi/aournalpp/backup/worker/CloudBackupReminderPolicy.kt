package dev.ilamparithi.aournalpp.backup.worker

/**
 * Pure policy controlling the cloud-backup reminder shown when notes are stored
 * in the app's private data folder (which is wiped on uninstall or data clear).
 */
object CloudBackupReminderPolicy {
    const val REMINDER_INTERVAL_OPENS = 3

    data class Evaluation(
        val shouldShow: Boolean,
        val nextOpenCount: Int
    )

    /**
     * Evaluates a cold app open and returns whether the reminder dialog should be shown
     * alongside the updated open counter to persist.
     *
     * The counter only increments when the user is eligible for reminders (onboarding complete,
     * using the app's private data folder, no enabled complete-backup cloud service, and has
     * not selected "Never").
     */
    fun evaluateOnAppOpen(
        isOnboardingCompleted: Boolean,
        isUsingAppDataFolder: Boolean,
        hasCloudBackupConfigured: Boolean,
        isNeverRemind: Boolean,
        currentOpenCount: Int,
        intervalOpens: Int = REMINDER_INTERVAL_OPENS
    ): Evaluation {
        val eligible = isOnboardingCompleted &&
            isUsingAppDataFolder &&
            !hasCloudBackupConfigured &&
            !isNeverRemind
        if (!eligible) {
            return Evaluation(shouldShow = false, nextOpenCount = 0)
        }

        val safeInterval = intervalOpens.coerceAtLeast(1)
        val incremented = currentOpenCount.coerceAtLeast(0) + 1
        return if (incremented >= safeInterval) {
            Evaluation(shouldShow = true, nextOpenCount = 0)
        } else {
            Evaluation(shouldShow = false, nextOpenCount = incremented)
        }
    }
}
