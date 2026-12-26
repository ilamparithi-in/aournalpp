package dev.ilamparithi.aournalpp

import android.app.Application
import dev.ilamparithi.aournalpp.backup.security.CredentialsVault
import dev.ilamparithi.aournalpp.data.DocumentRepository
import dev.ilamparithi.aournalpp.data.X11Preferences
import dev.ilamparithi.aournalpp.notifications.NotificationChannels
import dev.ilamparithi.aournalpp.notifications.NotificationCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AournalppApplication : Application() {

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        instance = this
        registerActivityLifecycleCallbacks(dev.ilamparithi.aournalpp.util.AppForegroundTracker)
        dev.ilamparithi.aournalpp.data.AppPreferences.migrateIfNeeded(this)
        dev.ilamparithi.aournalpp.utils.ThumbnailManager.setShowLastPage(
            dev.ilamparithi.aournalpp.data.AppPreferences.isLastPagePreviewEnabled(this)
        )
        X11Preferences.initDefaults(this)
        DocumentRepository.init(this)
        dev.ilamparithi.aournalpp.logging.CrashHandler.install(this)
        NotificationChannels.ensureAll(this)
        NotificationCoordinator.init(this, applicationScope)
        try {
            java.io.File(cacheDir, "sync_active.flag").delete()
        } catch (_: Exception) {}

        // Pre-warm encrypted credential vault, collect historical exit reasons, and run opt-in uploads on IO
        applicationScope.launch {
            val processName = dev.ilamparithi.aournalpp.logging.CrashHandler.getProcessName(this@AournalppApplication)
            dev.ilamparithi.aournalpp.logging.BreadcrumbRecorder.record(
                context = this@AournalppApplication,
                category = "lifecycle",
                message = "Process started ($processName)"
            )
            if (!processName.contains(":")) {
                dev.ilamparithi.aournalpp.logging.ProcessExitReasonCollector.collectNewExitReasons(
                    this@AournalppApplication
                )
                dev.ilamparithi.aournalpp.logging.CrashUploadWorker.scheduleImmediate(
                    this@AournalppApplication
                )
            }

            val vault = CredentialsVault.getInstance(this@AournalppApplication)
            vault.getAllServices()
            vault.getPendingDeletedServiceIds()
            vault.getExclusionFilter()
            vault.purgePendingDeletedServices(this@AournalppApplication)
        }
    }

    companion object {
        lateinit var instance: AournalppApplication
            private set

        val applicationScope: CoroutineScope
            get() = instance.applicationScope
    }
}
