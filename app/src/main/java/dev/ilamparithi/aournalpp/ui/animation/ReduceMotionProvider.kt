package dev.ilamparithi.aournalpp.ui.animation

import android.content.SharedPreferences
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.ilamparithi.aournalpp.data.AppPreferences
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment

@Stable
data class MotionPreferences(
    val reduceAnimations: Boolean
)

val LocalMotionPreferences = compositionLocalOf { MotionPreferences(reduceAnimations = false) }

/**
 * Pure helper combining the in-app "Reduce animations" setting with Android's
 * Accessibility "Remove animations" system settings (`ANIMATOR_DURATION_SCALE` and
 * `TRANSITION_ANIMATION_SCALE`).
 */
fun combineReduceMotion(
    inAppReducePref: Boolean,
    systemAnimatorDurationScale: Float,
    systemTransitionAnimationScale: Float = 1f
): Boolean = inAppReducePref || systemAnimatorDurationScale <= 0f || systemTransitionAnimationScale <= 0f

@Composable
fun ProvideMotionPreferences(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { AppPreferences.getGeneral(context) }
    val contentResolver = remember(context) { context.contentResolver }

    fun readScale(key: String): Float = try {
        Settings.Global.getFloat(contentResolver, key, 1f)
    } catch (_: Exception) {
        1f
    }

    var inAppReduce by remember {
        mutableStateOf(prefs.getBoolean(LinuxEnvironment.PREF_KEY_REDUCE_ANIMATIONS, false))
    }
    var systemAnimatorScale by remember {
        mutableFloatStateOf(readScale(Settings.Global.ANIMATOR_DURATION_SCALE))
    }
    var systemTransitionScale by remember {
        mutableFloatStateOf(readScale(Settings.Global.TRANSITION_ANIMATION_SCALE))
    }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            if (key == LinuxEnvironment.PREF_KEY_REDUCE_ANIMATIONS) {
                inAppReduce = sp.getBoolean(LinuxEnvironment.PREF_KEY_REDUCE_ANIMATIONS, false)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    DisposableEffect(contentResolver) {
        val animatorUri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        val transitionUri = Settings.Global.getUriFor(Settings.Global.TRANSITION_ANIMATION_SCALE)
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                systemAnimatorScale = readScale(Settings.Global.ANIMATOR_DURATION_SCALE)
                systemTransitionScale = readScale(Settings.Global.TRANSITION_ANIMATION_SCALE)
            }
        }
        try {
            if (animatorUri != null) {
                contentResolver.registerContentObserver(animatorUri, false, observer)
            }
            if (transitionUri != null) {
                contentResolver.registerContentObserver(transitionUri, false, observer)
            }
        } catch (_: Exception) {
        }
        onDispose {
            try {
                contentResolver.unregisterContentObserver(observer)
            } catch (_: Exception) {
            }
        }
    }

    val reduce = combineReduceMotion(inAppReduce, systemAnimatorScale, systemTransitionScale)
    val motion = remember(reduce) { MotionPreferences(reduceAnimations = reduce) }
    CompositionLocalProvider(LocalMotionPreferences provides motion) {
        content()
    }
}
