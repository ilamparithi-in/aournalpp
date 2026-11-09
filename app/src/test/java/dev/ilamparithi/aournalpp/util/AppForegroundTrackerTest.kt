package dev.ilamparithi.aournalpp.util

import android.app.Activity
import io.mockk.mockk
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AppForegroundTrackerTest {

    @Before
    fun setUp() {
        AppForegroundTracker.resetForTesting()
    }

    @After
    fun tearDown() {
        AppForegroundTracker.resetForTesting()
    }

    @Test
    fun testForegroundLifecycleTracking() {
        assertFalse("Initially should be in background", AppForegroundTracker.isAppInForeground)

        val activity1 = mockk<Activity>(relaxed = true)
        val activity2 = mockk<Activity>(relaxed = true)

        AppForegroundTracker.onActivityStarted(activity1)
        assertTrue("Should be in foreground after first activity starts", AppForegroundTracker.isAppInForeground)

        AppForegroundTracker.onActivityStarted(activity2)
        assertTrue("Should remain in foreground after second activity starts", AppForegroundTracker.isAppInForeground)

        AppForegroundTracker.onActivityStopped(activity1)
        assertTrue("Should remain in foreground while second activity is still started", AppForegroundTracker.isAppInForeground)

        AppForegroundTracker.onActivityStopped(activity2)
        assertFalse("Should be in background after all activities stop", AppForegroundTracker.isAppInForeground)
    }

    @Test
    fun testStoppedUnderflowProtection() {
        val activity = mockk<Activity>(relaxed = true)
        AppForegroundTracker.onActivityStopped(activity)
        assertFalse("Should remain false without underflowing negative", AppForegroundTracker.isAppInForeground)

        AppForegroundTracker.onActivityStarted(activity)
        assertTrue("Should become true on single start even after excess stops", AppForegroundTracker.isAppInForeground)
    }
}

