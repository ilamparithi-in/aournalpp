package dev.ilamparithi.aournalpp.backup

import android.content.Context
import android.os.PowerManager
import dev.ilamparithi.aournalpp.backup.util.BatteryOptimizationHelper
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class BatteryOptimizationHelperTest {

    private lateinit var mockContext: Context
    private lateinit var mockPowerManager: PowerManager

    @Before
    fun setUp() {
        mockContext = mockk<Context>(relaxed = true)
        mockPowerManager = mockk<PowerManager>(relaxed = true)
        every { mockContext.packageName } returns "dev.ilamparithi.aournalpp.test"
        every { mockContext.getSystemService(Context.POWER_SERVICE) } returns mockPowerManager
    }

    @Test
    fun testIsIgnoringBatteryOptimizationsReflectsPowerManager() {
        every { mockPowerManager.isIgnoringBatteryOptimizations("dev.ilamparithi.aournalpp.test") } returns true
        assertTrue(BatteryOptimizationHelper.isIgnoringBatteryOptimizations(mockContext))

        every { mockPowerManager.isIgnoringBatteryOptimizations("dev.ilamparithi.aournalpp.test") } returns false
        assertFalse(BatteryOptimizationHelper.isIgnoringBatteryOptimizations(mockContext))
    }

    @Test
    fun testIsIgnoringBatteryOptimizationsHandlesNullPowerManager() {
        every { mockContext.getSystemService(Context.POWER_SERVICE) } returns null
        assertFalse(BatteryOptimizationHelper.isIgnoringBatteryOptimizations(mockContext))
    }

    @Test
    fun testResolveDontKillMyAppUrlRecognizesOems() {
        assertEquals("https://dontkillmyapp.com/samsung", BatteryOptimizationHelper.resolveDontKillMyAppUrl("Samsung"))
        assertEquals("https://dontkillmyapp.com/xiaomi", BatteryOptimizationHelper.resolveDontKillMyAppUrl("Xiaomi"))
        assertEquals("https://dontkillmyapp.com/huawei", BatteryOptimizationHelper.resolveDontKillMyAppUrl("HUAWEI"))
        assertEquals("https://dontkillmyapp.com/oneplus", BatteryOptimizationHelper.resolveDontKillMyAppUrl("OnePlus"))
        assertEquals("https://dontkillmyapp.com/lenovo", BatteryOptimizationHelper.resolveDontKillMyAppUrl("lenovo"))
        assertEquals("https://dontkillmyapp.com/google", BatteryOptimizationHelper.resolveDontKillMyAppUrl("Google"))
    }

    @Test
    fun testResolveDontKillMyAppUrlFallsBackForUnknownOem() {
        assertEquals("https://dontkillmyapp.com", BatteryOptimizationHelper.resolveDontKillMyAppUrl("CustomBrandX"))
        assertEquals("https://dontkillmyapp.com", BatteryOptimizationHelper.resolveDontKillMyAppUrl(""))
    }
}
