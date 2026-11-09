package dev.ilamparithi.aournalpp.util

import android.app.Activity
import android.app.Application
import android.os.Bundle
import java.util.concurrent.atomic.AtomicInteger

/**
 * Tracks application foreground state across all activities to prevent illegal
 * foreground service starts when the app is running in the background on Android 14+ (API 34+).
 */
object AppForegroundTracker : Application.ActivityLifecycleCallbacks {
    private val startedActivities = AtomicInteger(0)

    val isAppInForeground: Boolean
        get() = startedActivities.get() > 0

    override fun onActivityStarted(activity: Activity) {
        startedActivities.incrementAndGet()
    }

    override fun onActivityStopped(activity: Activity) {
        startedActivities.updateAndGet { current -> (current - 1).coerceAtLeast(0) }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityResumed(activity: Activity) {}
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}

    fun resetForTesting() {
        startedActivities.set(0)
    }
}

