package dev.ilamparithi.aournalpp.ui.theme

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import dev.ilamparithi.aournalpp.ui.animation.LocalMotionPreferences
import dev.ilamparithi.aournalpp.ui.animation.M3Transitions
import dev.ilamparithi.aournalpp.ui.animation.ProvideMotionPreferences
import dev.ilamparithi.aournalpp.ui.animation.rememberSpringOverscrollFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import dev.ilamparithi.aournalpp.data.AppPreferences

private val LightColors = lightColorScheme(
    primary = md_theme_light_primary,
    onPrimary = md_theme_light_onPrimary,
    primaryContainer = md_theme_light_primaryContainer,
    onPrimaryContainer = md_theme_light_onPrimaryContainer,
    secondary = md_theme_light_secondary,
    onSecondary = md_theme_light_onSecondary,
    secondaryContainer = md_theme_light_secondaryContainer,
    onSecondaryContainer = md_theme_light_onSecondaryContainer,
    tertiary = md_theme_light_tertiary,
    onTertiary = md_theme_light_onTertiary,
    tertiaryContainer = md_theme_light_tertiaryContainer,
    onTertiaryContainer = md_theme_light_onTertiaryContainer,
    error = md_theme_light_error,
    errorContainer = md_theme_light_errorContainer,
    onError = md_theme_light_onError,
    onErrorContainer = md_theme_light_onErrorContainer,
    background = md_theme_light_background,
    onBackground = md_theme_light_onBackground,
    surface = md_theme_light_surface,
    onSurface = md_theme_light_onSurface,
    surfaceVariant = md_theme_light_surfaceVariant,
    onSurfaceVariant = md_theme_light_onSurfaceVariant,
    outline = md_theme_light_outline,
    inverseOnSurface = md_theme_light_inverseOnSurface,
    inverseSurface = md_theme_light_inverseSurface,
    inversePrimary = md_theme_light_inversePrimary,
)

private val DarkColors = darkColorScheme(
    primary = md_theme_dark_primary,
    onPrimary = md_theme_dark_onPrimary,
    primaryContainer = md_theme_dark_primaryContainer,
    onPrimaryContainer = md_theme_dark_onPrimaryContainer,
    secondary = md_theme_dark_secondary,
    onSecondary = md_theme_dark_onSecondary,
    secondaryContainer = md_theme_dark_secondaryContainer,
    onSecondaryContainer = md_theme_dark_onSecondaryContainer,
    tertiary = md_theme_dark_tertiary,
    onTertiary = md_theme_dark_onTertiary,
    tertiaryContainer = md_theme_dark_tertiaryContainer,
    onTertiaryContainer = md_theme_dark_onTertiaryContainer,
    error = md_theme_dark_error,
    errorContainer = md_theme_dark_errorContainer,
    onError = md_theme_dark_onError,
    onErrorContainer = md_theme_dark_onErrorContainer,
    background = md_theme_dark_background,
    onBackground = md_theme_dark_onBackground,
    surface = md_theme_dark_surface,
    onSurface = md_theme_dark_onSurface,
    surfaceVariant = md_theme_dark_surfaceVariant,
    onSurfaceVariant = md_theme_dark_onSurfaceVariant,
    outline = md_theme_dark_outline,
    inverseOnSurface = md_theme_dark_inverseOnSurface,
    inverseSurface = md_theme_dark_inverseSurface,
    inversePrimary = md_theme_dark_inversePrimary,
)

/**
 * Provides the resolved app dark-theme boolean once at the theme root so nested composables
 * do not register duplicate `SharedPreferences` listeners.
 */
val LocalAppDarkTheme = compositionLocalOf<Boolean?> { null }

/**
 * Provides the folder accent theming toggle once at the theme root so scrolling cards
 * do not register duplicate `SharedPreferences` listeners.
 */
val LocalFolderAccentThemingEnabled = compositionLocalOf<Boolean?> { null }

/**
 * Provides the selected MaterialKolor [com.materialkolor.PaletteStyle] once at the theme root
 * so scrolling cards do not register duplicate `SharedPreferences` listeners.
 */
val LocalFolderPaletteStyle = compositionLocalOf<com.materialkolor.PaletteStyle?> { null }

@Composable
fun rememberAppDarkTheme(context: Context = LocalContext.current): Boolean {
    val systemInDark = isSystemInDarkTheme()
    val prefs = remember(context) { AppPreferences.getGeneral(context) }
    var currentSetting by remember {
        mutableStateOf(prefs.getString("pref_app_theme", "system") ?: "system")
    }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            if (key == "pref_app_theme") {
                currentSetting = sp.getString("pref_app_theme", "system") ?: "system"
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    return resolveAppDarkTheme(currentSetting, systemInDark)
}

internal fun resolveAppDarkTheme(pref: String, systemInDark: Boolean): Boolean = when (pref) {
    "light" -> false
    "dark" -> true
    else -> systemInDark
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val ReducedMotionScheme: MotionScheme = object : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = tween(
        durationMillis = M3Transitions.REDUCED_ENTER_MS,
        easing = M3Transitions.StandardDecelerateEasing
    )
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = tween(
        durationMillis = M3Transitions.REDUCED_EXIT_MS,
        easing = M3Transitions.StandardAccelerateEasing
    )
    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = tween(
        durationMillis = M3Transitions.REDUCED_ENTER_MS,
        easing = M3Transitions.StandardDecelerateEasing
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AournalppTheme(
    useDarkTheme: Boolean = rememberAppDarkTheme(),
    // Dynamic color is available on Android 12+
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val baseColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (useDarkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        useDarkTheme -> DarkColors
        else -> LightColors
    }

    // Harmonize background and surface across OEM dynamic color engines (e.g. Samsung OneUI AMOLED pure black vs navy surface)
    val colorScheme = baseColorScheme.copy(
        background = baseColorScheme.surface
    )

    val view = LocalView.current
    if (!view.isInEditMode && view.context is Activity) {
        SideEffect {
            val window = (view.context as Activity).window
            @Suppress("DEPRECATION")
            window.statusBarColor = colorScheme.surface.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !useDarkTheme
        }
    }

    val folderAccentThemingEnabled = AppPreferences.rememberFolderAccentThemingEnabled()
    val folderPaletteStyleKey = AppPreferences.rememberFolderPaletteStyleKey()
    val folderPaletteStyle = remember(folderPaletteStyleKey) {
        FolderPaletteStyle.fromPrefValue(folderPaletteStyleKey).paletteStyle
    }

    // Wrap ProvideMotionPreferences OUTSIDE MaterialTheme so motionScheme reacts live to both
    // the in-app "Reduce animations" setting and Android's Accessibility "Remove animations" flags.
    ProvideMotionPreferences {
        val reduceAnimations = LocalMotionPreferences.current.reduceAnimations
        val activeMotionScheme = if (reduceAnimations) ReducedMotionScheme else MotionScheme.expressive()
        val overscrollFactory = if (reduceAnimations) null else rememberSpringOverscrollFactory()
        MaterialTheme(
            colorScheme = colorScheme,
            motionScheme = activeMotionScheme
        ) {
            CompositionLocalProvider(
                LocalOverscrollFactory provides overscrollFactory,
                LocalAppDarkTheme provides useDarkTheme,
                LocalFolderAccentThemingEnabled provides folderAccentThemingEnabled,
                LocalFolderPaletteStyle provides folderPaletteStyle
            ) {
                content()
            }
        }
    }
}

@Composable
fun AournalTheme(
    useDarkTheme: Boolean = rememberAppDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) = AournalppTheme(useDarkTheme = useDarkTheme, dynamicColor = dynamicColor, content = content)

