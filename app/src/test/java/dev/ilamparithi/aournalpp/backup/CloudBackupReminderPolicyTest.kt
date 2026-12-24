package dev.ilamparithi.aournalpp.backup

import dev.ilamparithi.aournalpp.backup.worker.CloudBackupReminderPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudBackupReminderPolicyTest {

    @Test
    fun triggersOnEveryThirdEligibleAppOpen() {
        val open1 = CloudBackupReminderPolicy.evaluateOnAppOpen(
            isOnboardingCompleted = true,
            isUsingAppDataFolder = true,
            hasCloudBackupConfigured = false,
            isNeverRemind = false,
            currentOpenCount = 0
        )
        assertFalse(open1.shouldShow)
        assertEquals(1, open1.nextOpenCount)

        val open2 = CloudBackupReminderPolicy.evaluateOnAppOpen(
            isOnboardingCompleted = true,
            isUsingAppDataFolder = true,
            hasCloudBackupConfigured = false,
            isNeverRemind = false,
            currentOpenCount = open1.nextOpenCount
        )
        assertFalse(open2.shouldShow)
        assertEquals(2, open2.nextOpenCount)

        val open3 = CloudBackupReminderPolicy.evaluateOnAppOpen(
            isOnboardingCompleted = true,
            isUsingAppDataFolder = true,
            hasCloudBackupConfigured = false,
            isNeverRemind = false,
            currentOpenCount = open2.nextOpenCount
        )
        assertTrue(open3.shouldShow)
        assertEquals(0, open3.nextOpenCount)
    }

    @Test
    fun suppressesAndResetsWhenIneligible() {
        val notAppData = CloudBackupReminderPolicy.evaluateOnAppOpen(
            isOnboardingCompleted = true,
            isUsingAppDataFolder = false,
            hasCloudBackupConfigured = false,
            isNeverRemind = false,
            currentOpenCount = 2
        )
        assertFalse(notAppData.shouldShow)
        assertEquals(0, notAppData.nextOpenCount)

        val hasBackup = CloudBackupReminderPolicy.evaluateOnAppOpen(
            isOnboardingCompleted = true,
            isUsingAppDataFolder = true,
            hasCloudBackupConfigured = true,
            isNeverRemind = false,
            currentOpenCount = 2
        )
        assertFalse(hasBackup.shouldShow)
        assertEquals(0, hasBackup.nextOpenCount)

        val neverRemind = CloudBackupReminderPolicy.evaluateOnAppOpen(
            isOnboardingCompleted = true,
            isUsingAppDataFolder = true,
            hasCloudBackupConfigured = false,
            isNeverRemind = true,
            currentOpenCount = 2
        )
        assertFalse(neverRemind.shouldShow)
        assertEquals(0, neverRemind.nextOpenCount)

        val onboardingIncomplete = CloudBackupReminderPolicy.evaluateOnAppOpen(
            isOnboardingCompleted = false,
            isUsingAppDataFolder = true,
            hasCloudBackupConfigured = false,
            isNeverRemind = false,
            currentOpenCount = 2
        )
        assertFalse(onboardingIncomplete.shouldShow)
        assertEquals(0, onboardingIncomplete.nextOpenCount)
    }
}
