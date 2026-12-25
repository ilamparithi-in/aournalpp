package dev.ilamparithi.aournalpp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.Modifier
import dev.ilamparithi.aournalpp.data.X11Preferences
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import dev.ilamparithi.aournalpp.runtime.NotesHomeConfigManager
import dev.ilamparithi.aournalpp.ui.common.AppToastHost
import dev.ilamparithi.aournalpp.ui.settings.SettingsNavigationHost
import dev.ilamparithi.aournalpp.ui.theme.AournalppTheme
import kotlinx.coroutines.launch

class SettingsActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        X11Preferences.initDefaults(this)

        setContent {
            AournalppTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                ) {
                    SettingsNavigationHost(onFinish = { finish() })
                    AppToastHost()
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        val appContext = applicationContext
        AournalppApplication.applicationScope.launch {
            val env = LinuxEnvironment(appContext)
            NotesHomeConfigManager.sync(appContext, env)
        }
    }
}
