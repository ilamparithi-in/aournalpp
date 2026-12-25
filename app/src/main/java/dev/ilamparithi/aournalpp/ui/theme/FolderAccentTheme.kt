package dev.ilamparithi.aournalpp.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.PaletteStyle
import com.materialkolor.material3.dynamicColorScheme
import dev.ilamparithi.aournalpp.data.AppPreferences
import java.util.concurrent.ConcurrentHashMap

/**
 * Supported MaterialKolor palette generation styles exposed in Appearance settings.
 */
enum class FolderPaletteStyle(
    val prefValue: String,
    val label: String,
    val paletteStyle: PaletteStyle
) {
    TONAL_SPOT("tonal_spot", "Tonal Spot", PaletteStyle.TonalSpot),
    FIDELITY("fidelity", "Fidelity", PaletteStyle.Fidelity),
    VIBRANT("vibrant", "Vibrant", PaletteStyle.Vibrant),
    EXPRESSIVE("expressive", "Expressive", PaletteStyle.Expressive),
    CONTENT("content", "Content", PaletteStyle.Content),
    RAINBOW("rainbow", "Rainbow", PaletteStyle.Rainbow);

    companion object {
        fun fromPrefValue(value: String?): FolderPaletteStyle =
            entries.firstOrNull { it.prefValue.equals(value?.trim(), ignoreCase = true) }
                ?: EXPRESSIVE
    }
}

/**
 * Tracks whether the current composition subtree is using a folder-derived color scheme.
 */
val LocalFolderAccentThemeActive = compositionLocalOf { false }

/**
 * Tracks the active folder seed ARGB in the current composition subtree so nested cards
 * inside the same folder short-circuit without creating duplicate `MaterialTheme` scopes.
 */
val LocalFolderAccentSeedArgb = compositionLocalOf<Int?> { null }

private data class SchemeCacheKey(
    val argb: Int,
    val isDark: Boolean,
    val style: PaletteStyle,
    val contrastLevel: Double,
    val errorArgb: Int?,
    val onErrorArgb: Int?,
    val errorContainerArgb: Int?,
    val onErrorContainerArgb: Int?
)

private val derivedSchemeCache = ConcurrentHashMap<SchemeCacheKey, ColorScheme>()

/**
 * Pure Kotlin hex color parser supporting `#RRGGBB`, `#AARRGGBB`, and omitted `#`.
 * Avoids `android.graphics.Color.parseColor` so it is directly testable on the Host JVM (ADR 0018).
 */
fun parseFolderColorHex(colorHex: String?): Color? {
    val raw = colorHex?.trim()?.removePrefix("#")?.takeIf { it.isNotEmpty() } ?: return null
    val parsed = raw.toLongOrNull(16) ?: return null
    val argb = when (raw.length) {
        6 -> (0xFF000000L or parsed).toInt()
        8 -> parsed.toInt()
        else -> return null
    }
    return Color(argb)
}

/**
 * Generates a full Material 3 [ColorScheme] (including tinted surfaces, containers,
 * and WCAG-compliant on-colors) from [seedColor] using MaterialKolor.
 *
 * Results are memoized including semantic error roles so cache hits always return the
 * exact same [ColorScheme] reference (preserving Compose skipping).
 */
fun deriveFolderColorScheme(
    seedColor: Color,
    isDark: Boolean,
    baseScheme: ColorScheme? = null,
    style: PaletteStyle = PaletteStyle.Expressive,
    contrastLevel: Double = 0.0
): ColorScheme {
    val key = SchemeCacheKey(
        argb = seedColor.toArgb(),
        isDark = isDark,
        style = style,
        contrastLevel = contrastLevel,
        errorArgb = baseScheme?.error?.toArgb(),
        onErrorArgb = baseScheme?.onError?.toArgb(),
        errorContainerArgb = baseScheme?.errorContainer?.toArgb(),
        onErrorContainerArgb = baseScheme?.onErrorContainer?.toArgb()
    )
    return derivedSchemeCache.getOrPut(key) {
        val generated = dynamicColorScheme(
            seedColor = seedColor,
            isDark = isDark,
            style = style,
            isAmoled = false,
            contrastLevel = contrastLevel
        )
        if (baseScheme != null) {
            generated.copy(
                error = baseScheme.error,
                onError = baseScheme.onError,
                errorContainer = baseScheme.errorContainer,
                onErrorContainer = baseScheme.onErrorContainer
            )
        } else {
            generated
        }
    }
}

/**
 * Resolves the effective [ColorScheme] for a folder color hex. Returns [baseScheme]
 * unchanged when theming is disabled or [colorHex] is null/blank/invalid.
 */
fun resolveFolderColorScheme(
    colorHex: String?,
    enabled: Boolean,
    isDark: Boolean,
    baseScheme: ColorScheme,
    style: PaletteStyle = PaletteStyle.Expressive
): ColorScheme {
    if (!enabled) return baseScheme
    val seed = parseFolderColorHex(colorHex) ?: return baseScheme
    return deriveFolderColorScheme(
        seedColor = seed,
        isDark = isDark,
        baseScheme = baseScheme,
        style = style
    )
}

@Composable
private fun currentFolderAccentThemingEnabled(): Boolean =
    LocalFolderAccentThemingEnabled.current ?: AppPreferences.rememberFolderAccentThemingEnabled()

@Composable
private fun currentAppDarkTheme(): Boolean =
    LocalAppDarkTheme.current ?: rememberAppDarkTheme()

@Composable
private fun currentFolderPaletteStyle(): PaletteStyle =
    LocalFolderPaletteStyle.current ?: FolderPaletteStyle.EXPRESSIVE.paletteStyle

/**
 * Remembers a MaterialKolor-generated [ColorScheme] derived from [colorHex].
 * Switches instantaneously with zero frame-by-frame transition overhead.
 */
@Composable
fun rememberFolderColorScheme(
    colorHex: String?,
    enabled: Boolean = currentFolderAccentThemingEnabled(),
    useDarkTheme: Boolean = currentAppDarkTheme(),
    style: PaletteStyle = currentFolderPaletteStyle()
): ColorScheme {
    val baseScheme = MaterialTheme.colorScheme
    return remember(colorHex, enabled, useDarkTheme, baseScheme, style) {
        resolveFolderColorScheme(
            colorHex = colorHex,
            enabled = enabled,
            isDark = useDarkTheme,
            baseScheme = baseScheme,
            style = style
        )
    }
}

/**
 * Scoped Material 3 theme override powered by MaterialKolor that applies a folder's
 * full tonal palette (including tinted surfaces & containers) to [content].
 *
 * Always emits the same Compose tree structure regardless of whether [colorHex] is null,
 * disabled, or matches an ancestor so switching between colored and uncolored folders
 * never unmounts/remounts [content] or interrupts active `AnimatedContent` transitions.
 */
@Composable
fun FolderAccentTheme(
    colorHex: String?,
    enabled: Boolean = currentFolderAccentThemingEnabled(),
    useDarkTheme: Boolean = currentAppDarkTheme(),
    style: PaletteStyle = currentFolderPaletteStyle(),
    content: @Composable () -> Unit
) {
    val seed = remember(colorHex, enabled) {
        if (enabled) parseFolderColorHex(colorHex) else null
    }
    val seedArgb = seed?.toArgb()
    val parentActive = LocalFolderAccentThemeActive.current
    val parentSeedArgb = LocalFolderAccentSeedArgb.current
    val baseScheme = MaterialTheme.colorScheme

    val isActive = seedArgb != null
    val resolvedScheme = remember(seedArgb, useDarkTheme, baseScheme, style, parentActive, parentSeedArgb) {
        when {
            seedArgb == null -> baseScheme
            parentActive && parentSeedArgb == seedArgb -> baseScheme
            else -> deriveFolderColorScheme(
                seedColor = seed,
                isDark = useDarkTheme,
                baseScheme = baseScheme,
                style = style
            )
        }
    }

    CompositionLocalProvider(
        LocalFolderAccentThemeActive provides isActive,
        LocalFolderAccentSeedArgb provides seedArgb
    ) {
        MaterialTheme(
            colorScheme = resolvedScheme,
            motionScheme = MaterialTheme.motionScheme,
            typography = MaterialTheme.typography,
            shapes = MaterialTheme.shapes,
            content = content
        )
    }
}

/**
 * Convenience helper returning the MaterialKolor-resolved primary accent color
 * for [colorHex], or [fallback] when disabled or uncolored.
 */
@Composable
fun rememberFolderAccentColor(
    colorHex: String?,
    enabled: Boolean = currentFolderAccentThemingEnabled(),
    useDarkTheme: Boolean = currentAppDarkTheme(),
    style: PaletteStyle = currentFolderPaletteStyle(),
    fallback: Color = MaterialTheme.colorScheme.primary
): Color {
    if (!enabled) return fallback
    val seed = remember(colorHex) { parseFolderColorHex(colorHex) } ?: return fallback
    return remember(seed, useDarkTheme, style) {
        deriveFolderColorScheme(seedColor = seed, isDark = useDarkTheme, style = style).primary
    }
}
