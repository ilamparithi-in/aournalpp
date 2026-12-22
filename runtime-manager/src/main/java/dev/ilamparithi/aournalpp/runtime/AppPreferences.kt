package dev.ilamparithi.aournalpp.runtime

import android.content.Context
import android.content.SharedPreferences

/**
 * Dedicated manager for user-facing application preferences, such as animation settings,
 * onboarding completion, and shared preference keys across runtime components.
 */
class AppPreferences(private val context: Context) {

    companion object {
        const val PREFS_NAME = "aournal_prefs"
        const val PREF_KEY_APP_THEME = "pref_app_theme"
        const val PREF_KEY_ONBOARDING_COMPLETED = "pref_onboarding_completed"
        const val PREF_KEY_REDUCE_ANIMATIONS = "pref_reduce_animations"
        const val PREF_KEY_WALLPAPER_MODE = "pref_canvas_wallpaper_mode"
        const val PREF_KEY_PENDING_AUTOLOAD_NOTIFICATION = "pref_pending_autoload_conflict_notification"
        const val PREF_KEY_AUDIO_INPUT_CHANNELS = "pref_audio_input_channels"

        fun getGeneralPrefs(context: Context): SharedPreferences =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val prefs: SharedPreferences
        get() = getGeneralPrefs(context)

    fun getAudioInputChannels(): Int =
        AudioBridgePolicy.clampInputChannels(
            prefs.getInt(PREF_KEY_AUDIO_INPUT_CHANNELS, AudioBridgePolicy.DEFAULT_INPUT_CHANNELS)
        )

    fun setAudioInputChannels(channels: Int) {
        prefs.edit().putInt(
            PREF_KEY_AUDIO_INPUT_CHANNELS,
            AudioBridgePolicy.clampInputChannels(channels)
        ).apply()
    }

    fun isReduceAnimations(): Boolean =
        prefs.getBoolean(PREF_KEY_REDUCE_ANIMATIONS, false)

    fun setReduceAnimations(reduce: Boolean) {
        prefs.edit().putBoolean(PREF_KEY_REDUCE_ANIMATIONS, reduce).apply()
    }

    fun isOnboardingCompleted(): Boolean =
        prefs.getBoolean(PREF_KEY_ONBOARDING_COMPLETED, false)

    fun setOnboardingCompleted(completed: Boolean) {
        prefs.edit().putBoolean(PREF_KEY_ONBOARDING_COMPLETED, completed).apply()
    }
}
