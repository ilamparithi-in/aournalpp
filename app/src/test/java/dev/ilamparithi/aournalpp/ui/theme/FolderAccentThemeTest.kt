package dev.ilamparithi.aournalpp.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import dev.ilamparithi.aournalpp.ui.common.AccessibleColorUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderAccentThemeTest {

    @Test
    fun `parseFolderColorHex parses valid formats and rejects invalid input`() {
        assertEquals(Color(0xFF3F51B5.toInt()), parseFolderColorHex("#3F51B5"))
        assertEquals(Color(0xFF009688.toInt()), parseFolderColorHex("009688"))
        assertEquals(Color(0x80E91E63.toInt()), parseFolderColorHex("#80e91e63"))
        assertNull(parseFolderColorHex(null))
        assertNull(parseFolderColorHex(""))
        assertNull(parseFolderColorHex("   "))
        assertNull(parseFolderColorHex("#12345"))
        assertNull(parseFolderColorHex("#ZZZZZZ"))
    }

    @Test
    fun `resolveFolderColorScheme returns base scheme when disabled or uncolored`() {
        val base = lightColorScheme()
        assertEquals(base, resolveFolderColorScheme("#3F51B5", enabled = false, isDark = false, baseScheme = base))
        assertEquals(base, resolveFolderColorScheme(null, enabled = true, isDark = false, baseScheme = base))
        assertEquals(base, resolveFolderColorScheme("invalid", enabled = true, isDark = false, baseScheme = base))
    }

    @Test
    fun `deriveFolderColorScheme generates distinct light and dark schemes and preserves error roles`() {
        val baseLight = lightColorScheme(
            error = Color(0xFFBA1A1A),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002)
        )
        val baseDark = darkColorScheme(
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6)
        )

        val tealSeed = Color(0xFF009688)
        val lightScheme = deriveFolderColorScheme(tealSeed, isDark = false, baseScheme = baseLight)
        val darkScheme = deriveFolderColorScheme(tealSeed, isDark = true, baseScheme = baseDark)

        assertNotEquals(lightScheme.primary, darkScheme.primary)
        assertNotEquals(lightScheme.surfaceContainerHigh, darkScheme.surfaceContainerHigh)
        assertNotEquals(baseLight.primaryContainer, lightScheme.primaryContainer)
        assertEquals(baseLight.error, lightScheme.error)
        assertEquals(baseLight.errorContainer, lightScheme.errorContainer)
        assertEquals(baseDark.error, darkScheme.error)
        assertEquals(baseDark.errorContainer, darkScheme.errorContainer)

        // Repeated lookups with the same seed and error roles must return the exact same instance
        assertSame(lightScheme, deriveFolderColorScheme(tealSeed, isDark = false, baseScheme = baseLight))
    }

    @Test
    fun `FolderPaletteStyle resolves preference values and defaults to EXPRESSIVE`() {
        assertEquals(FolderPaletteStyle.EXPRESSIVE, FolderPaletteStyle.fromPrefValue(null))
        assertEquals(FolderPaletteStyle.EXPRESSIVE, FolderPaletteStyle.fromPrefValue("unknown"))
        assertEquals(FolderPaletteStyle.TONAL_SPOT, FolderPaletteStyle.fromPrefValue("tonal_spot"))
        assertEquals(FolderPaletteStyle.FIDELITY, FolderPaletteStyle.fromPrefValue("fidelity"))
        assertEquals(FolderPaletteStyle.VIBRANT, FolderPaletteStyle.fromPrefValue("VIBRANT"))
        assertEquals(FolderPaletteStyle.EXPRESSIVE, FolderPaletteStyle.fromPrefValue("expressive"))
        assertEquals(FolderPaletteStyle.CONTENT, FolderPaletteStyle.fromPrefValue("content"))
        assertEquals(FolderPaletteStyle.RAINBOW, FolderPaletteStyle.fromPrefValue("rainbow"))
    }

    @Test
    fun `all exposed FolderPaletteStyles maintain readable onPrimaryContainer contrast`() {
        val hexes = listOf("#F44336", "#3F51B5", "#4CAF50", "#9C27B0", "#E91E63", "#FF9800")
        for (option in FolderPaletteStyle.entries) {
            for (hex in hexes) {
                val seed = parseFolderColorHex(hex)!!
                for (isDark in listOf(false, true)) {
                    val scheme = deriveFolderColorScheme(seed, isDark = isDark, style = option.paletteStyle)
                    val opcContrast = AccessibleColorUtils.calculateContrastRatio(
                        scheme.onPrimaryContainer,
                        scheme.primaryContainer
                    )
                    assertTrue(
                        "onPrimaryContainer/primaryContainer contrast too low for ${option.name} $hex (isDark=$isDark): $opcContrast",
                        opcContrast >= 4.5f
                    )
                }
            }
        }
    }

    @Test
    fun `deriveFolderColorScheme produces distinct hues for different folder colors`() {
        val hexes = listOf("#F44336", "#3F51B5", "#4CAF50", "#9C27B0", "#E91E63", "#607D8B")
        val containers = hexes.associateWith { hex ->
            val scheme = deriveFolderColorScheme(parseFolderColorHex(hex)!!, isDark = true)
            val c = scheme.surfaceContainerHigh
            val p = scheme.primaryContainer
            val pr = scheme.primary
            fun Color.toHex() = "#%02X%02X%02X".format((red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt())
            "primary=${pr.toHex()} primaryContainer=${p.toHex()} surfaceContainerHigh=${c.toHex()}"
        }
        println("GENERATED DARK SCHEMES:\n" + containers.entries.joinToString("\n") { "${it.key} -> ${it.value}" })
        assertTrue(containers.values.toSet().size == hexes.size)
        // Verify primary accent stays readable inside primaryContainer in both modes
        for (hex in hexes) {
            for (isDark in listOf(false, true)) {
                val scheme = deriveFolderColorScheme(parseFolderColorHex(hex)!!, isDark = isDark)
                val accentInContainer = AccessibleColorUtils.calculateContrastRatio(
                    scheme.primary,
                    scheme.primaryContainer
                )
                assertTrue(
                    "primary/primaryContainer contrast too low for $hex (isDark=$isDark): $accentInContainer",
                    accentInContainer >= 3.0f
                )
            }
        }
    }

    @Test
    fun `deriveFolderColorScheme maintains readable contrast for extreme custom colors`() {
        val extremes = listOf("#FFFFFF", "#000000", "#FFFF00", "#00FF00")
        for (hex in extremes) {
            val seed = parseFolderColorHex(hex)
            assertNotNull("Expected valid seed for $hex", seed)
            for (isDark in listOf(false, true)) {
                val scheme = deriveFolderColorScheme(seed!!, isDark = isDark)
                val primaryContrast = AccessibleColorUtils.calculateContrastRatio(scheme.onPrimary, scheme.primary)
                val containerContrast = AccessibleColorUtils.calculateContrastRatio(
                    scheme.onPrimaryContainer,
                    scheme.primaryContainer
                )
                assertTrue(
                    "onPrimary/primary contrast too low for $hex (isDark=$isDark): $primaryContrast",
                    primaryContrast >= 3.0f
                )
                assertTrue(
                    "onPrimaryContainer/primaryContainer contrast too low for $hex (isDark=$isDark): $containerContrast",
                    containerContrast >= 3.0f
                )
            }
        }
    }
}
