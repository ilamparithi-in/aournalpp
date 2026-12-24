package dev.ilamparithi.aournalpp.backup

import dev.ilamparithi.aournalpp.backup.engine.BackupEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemoteDeviceConfigSelectionTest {

    @Test
    fun returnsNullWhenNoProfilesExist() {
        assertNull(BackupEngine.pickDefaultDeviceConfigProfile(emptyList(), "current-device"))
    }

    @Test
    fun prefersMatchingCurrentDeviceOverNewerRemoteDevice() {
        val current = BackupEngine.RemoteDeviceConfigProfile(
            deviceId = "dev-current",
            deviceName = "My Tablet",
            lastSyncedAtEpochMs = 100L,
            isCurrentDevice = true,
            configRemotePath = "Aournalpp/.devices/dev-current/.config"
        )
        val newerOther = BackupEngine.RemoteDeviceConfigProfile(
            deviceId = "dev-other",
            deviceName = "Other Phone",
            lastSyncedAtEpochMs = 500L,
            isCurrentDevice = false,
            configRemotePath = "Aournalpp/.devices/dev-other/.config"
        )

        val picked = BackupEngine.pickDefaultDeviceConfigProfile(
            profiles = listOf(newerOther, current),
            currentDeviceId = "dev-current"
        )
        assertEquals("dev-current", picked?.deviceId)
    }

    @Test
    fun fallsBackToMostRecentlySyncedDeviceWhenCurrentDeviceAbsent() {
        val older = BackupEngine.RemoteDeviceConfigProfile(
            deviceId = "dev-old",
            deviceName = "Old Tablet",
            lastSyncedAtEpochMs = 100L,
            configRemotePath = "Aournalpp/.devices/dev-old/.config"
        )
        val newest = BackupEngine.RemoteDeviceConfigProfile(
            deviceId = "dev-new",
            deviceName = "Work Tablet",
            lastSyncedAtEpochMs = 900L,
            configRemotePath = "Aournalpp/.devices/dev-new/.config"
        )

        val picked = BackupEngine.pickDefaultDeviceConfigProfile(
            profiles = listOf(older, newest),
            currentDeviceId = "fresh-install-id"
        )
        assertEquals("dev-new", picked?.deviceId)
    }
}
