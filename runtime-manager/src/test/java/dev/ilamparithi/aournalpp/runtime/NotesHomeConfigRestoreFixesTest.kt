package dev.ilamparithi.aournalpp.runtime

import android.util.Log
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class NotesHomeConfigRestoreFixesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.i(any(), any()) } returns 0
        every { Log.w(any(), any<String>(), any()) } returns 0
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    @Test
    fun `EXCLUDED_SHARED_PREFS_KEYS excludes device-specific paths and permission flags`() {
        val excluded = NotesHomeConfigManager.EXCLUDED_SHARED_PREFS_KEYS
        assertTrue(LinuxEnvironment.PREF_KEY_NOTES_DIR in excluded)
        assertTrue(LinuxEnvironment.PREF_KEY_ONBOARDING_COMPLETED in excluded)
        assertTrue(LinuxEnvironment.PREF_KEY_AUDIO_DIR in excluded)
        assertTrue(LinuxEnvironment.PREF_KEY_IMPORTED_DIR in excluded)
        assertTrue(LinuxEnvironment.PREF_KEY_EMERGENCY_DIR in excluded)
        assertTrue(AppPreferences.PREF_KEY_MIC_PERMISSION_REQUESTED in excluded)
        assertTrue(AppPreferences.PREF_KEY_NOTIFICATION_PERMISSION_REQUESTED in excluded)
        assertTrue(AppPreferences.PREF_KEY_PENDING_AUTOLOAD_NOTIFICATION in excluded)
        assertTrue("app_data_backup_reminder_open_count" in excluded)
        assertTrue("app_data_backup_reminder_never" in excluded)
    }

    @Test
    fun `writeGtkSettings with overwriteIfExists false preserves restored settings ini`() {
        val configDir = tempFolder.newFolder("config")
        val gtkDir = File(configDir, "gtk-3.0").apply { mkdirs() }
        val settingsFile = File(gtkDir, "settings.ini").apply {
            writeText("[Settings]\ngtk-font-name=CustomRestored 14\n")
        }

        DesktopConfigGenerator.writeGtkSettings(configDir, isDark = true, overwriteIfExists = false)
        assertEquals("[Settings]\ngtk-font-name=CustomRestored 14\n", settingsFile.readText())

        DesktopConfigGenerator.writeGtkSettings(configDir, isDark = true, overwriteIfExists = true)
        assertTrue(settingsFile.readText().contains("gtk-application-prefer-dark-theme"))
    }
}
