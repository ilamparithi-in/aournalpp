package dev.ilamparithi.aournalpp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.ilamparithi.aournalpp.data.X11Preferences
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import dev.ilamparithi.aournalpp.runtime.NotesHomeConfigManager
import dev.ilamparithi.aournalpp.ui.settings.SettingsNavigationHost
import dev.ilamparithi.aournalpp.ui.theme.AournalppTheme

class SettingsActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        X11Preferences.initDefaults(this)

        setContent {
            AournalppTheme {
                SettingsNavigationHost(onFinish = { finish() })
            }
        }
    }

    override fun onPause() {
        super.onPause()
        val env = LinuxEnvironment(this)
        NotesHomeConfigManager.sync(this, env)
    }
}
