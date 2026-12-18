package dev.ilamparithi.aournalpp

import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import dev.ilamparithi.aournalpp.runtime.WallpaperHelper
import dev.ilamparithi.aournalpp.ui.animation.AppAnimationSpecs
import dev.ilamparithi.aournalpp.ui.settings.SettingsCategory
import dev.ilamparithi.aournalpp.ui.theme.resolveAppDarkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceCanvasSettingsTest {

    @Test
    fun testSettingsCategoryAppearanceCanvas() {
        val category = SettingsCategory.APPEARANCE_CANVAS
        assertEquals("Appearance & Canvas", category.title)
        assertTrue(category.description.contains("App theme"))
        assertTrue(category.description.contains("GTK canvas theme"))
        assertTrue(category.description.contains("wallpaper"))
        assertTrue(category.description.contains("animations"))
    }

    @Test
    fun testAppThemePreferenceKeysAndValues() {
        assertEquals("pref_app_theme", LinuxEnvironment.PREF_KEY_APP_THEME)

        assertFalse(resolveAppDarkTheme("light", systemInDark = true))
        assertTrue(resolveAppDarkTheme("dark", systemInDark = false))
        assertTrue(resolveAppDarkTheme("system", systemInDark = true))
        assertFalse(resolveAppDarkTheme("system", systemInDark = false))
    }

    @Test
    fun testGtkThemePreferenceKeysAndValues() {
        assertEquals("pref_gtk_theme", LinuxEnvironment.PREF_KEY_GTK_THEME)

        assertFalse(LinuxEnvironment.resolveGtkDarkTheme("light", systemInDark = true))
        assertTrue(LinuxEnvironment.resolveGtkDarkTheme("dark", systemInDark = false))
        assertTrue(LinuxEnvironment.resolveGtkDarkTheme("system", systemInDark = true))
        assertFalse(LinuxEnvironment.resolveGtkDarkTheme("system", systemInDark = false))
    }

    @Test
    fun testWallpaperBackdropModes() {
        assertEquals("pref_canvas_wallpaper_mode", WallpaperHelper.PREF_KEY_WALLPAPER_MODE)
        assertEquals("system", WallpaperHelper.MODE_SYSTEM)
        assertEquals("custom", WallpaperHelper.MODE_CUSTOM)
        assertEquals("theme", WallpaperHelper.MODE_THEME)

        val supportedModes = listOf(
            WallpaperHelper.MODE_SYSTEM,
            WallpaperHelper.MODE_CUSTOM,
            WallpaperHelper.MODE_THEME
        )
        assertEquals(3, supportedModes.size)
    }

    @Test
    fun testMotionPreferencesMode() {
        assertEquals("pref_reduce_animations", LinuxEnvironment.PREF_KEY_REDUCE_ANIMATIONS)

        assertFalse(AppAnimationSpecs.shouldUseSnapAnimation(reduceAnimations = false))
        assertTrue(AppAnimationSpecs.shouldUseSnapAnimation(reduceAnimations = true))
        assertEquals(0.8f, AppAnimationSpecs.DEFAULT_SPATIAL_DAMPING, 0.001f)
        assertEquals(380f, AppAnimationSpecs.DEFAULT_SPATIAL_STIFFNESS, 0.001f)
    }
}
