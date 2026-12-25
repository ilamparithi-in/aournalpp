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
        const val PREF_KEY_AUDIO_ENABLED = "pref_audio_enabled"
        const val PREF_KEY_AUDIO_INPUT_CHANNELS = "pref_audio_input_channels"
        const val PREF_KEY_AUDIO_INPUT_DEVICE_MODE = "pref_audio_input_device_mode"
        const val PREF_KEY_AUDIO_SAMPLE_RATE = "pref_audio_sample_rate"
        const val PREF_KEY_AUDIO_GAIN = "pref_audio_gain"
        const val PREF_KEY_AUDIO_SEEK_TIME = "pref_audio_seek_time"
        const val PREF_KEY_AUDIO_BITRATE_KBPS = "pref_audio_bitrate_kbps"
        const val PREF_KEY_AUDIO_OPT_IN = "pref_audio_opt_in"
        const val PREF_KEY_MIC_PERMISSION_REQUESTED = "pref_mic_permission_requested"
        const val PREF_KEY_NOTIFICATION_PERMISSION_REQUESTED = "pref_notification_permission_requested"
        const val PREF_KEY_AUTO_DELETE_EMPTY_NOTES_ON_CLOSE = "pref_auto_delete_empty_notes_on_close"

        fun getGeneralPrefs(context: Context): SharedPreferences =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val prefs: SharedPreferences
        get() = getGeneralPrefs(context)

    fun isAudioEnabled(): Boolean =
        prefs.getBoolean(PREF_KEY_AUDIO_ENABLED, AudioBridgePolicy.DEFAULT_AUDIO_ENABLED)

    fun setAudioEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(PREF_KEY_AUDIO_ENABLED, enabled).apply()
    }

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

    fun getAudioInputDeviceMode(): String =
        AudioBridgePolicy.normalizeInputDevicePreference(
            prefs.getString(PREF_KEY_AUDIO_INPUT_DEVICE_MODE, AudioBridgePolicy.DEFAULT_INPUT_DEVICE_MODE)
        )

    fun setAudioInputDeviceMode(mode: String) {
        prefs.edit().putString(
            PREF_KEY_AUDIO_INPUT_DEVICE_MODE,
            AudioBridgePolicy.normalizeInputDevicePreference(mode)
        ).apply()
    }

    fun getAudioSampleRateHz(): Int =
        AudioBridgePolicy.clampSampleRate(
            prefs.getInt(PREF_KEY_AUDIO_SAMPLE_RATE, AudioBridgePolicy.DEFAULT_SAMPLE_RATE_HZ)
        )

    fun setAudioSampleRateHz(rateHz: Int) {
        prefs.edit().putInt(
            PREF_KEY_AUDIO_SAMPLE_RATE,
            AudioBridgePolicy.clampSampleRate(rateHz)
        ).apply()
    }

    fun getAudioGain(): Double =
        AudioBridgePolicy.clampGain(
            prefs.getFloat(PREF_KEY_AUDIO_GAIN, AudioBridgePolicy.DEFAULT_AUDIO_GAIN.toFloat()).toDouble()
        )

    fun setAudioGain(gain: Double) {
        prefs.edit().putFloat(
            PREF_KEY_AUDIO_GAIN,
            AudioBridgePolicy.clampGain(gain).toFloat()
        ).apply()
    }

    fun getAudioSeekTimeSeconds(): Int =
        AudioBridgePolicy.clampSeekTimeSeconds(
            prefs.getInt(PREF_KEY_AUDIO_SEEK_TIME, AudioBridgePolicy.DEFAULT_SEEK_TIME_SECONDS)
        )

    fun setAudioSeekTimeSeconds(seconds: Int) {
        prefs.edit().putInt(
            PREF_KEY_AUDIO_SEEK_TIME,
            AudioBridgePolicy.clampSeekTimeSeconds(seconds)
        ).apply()
    }

    fun getAudioBitrateKbps(): Int =
        AudioBridgePolicy.clampBitrateKbps(
            prefs.getInt(PREF_KEY_AUDIO_BITRATE_KBPS, AudioBridgePolicy.DEFAULT_AUDIO_BITRATE_KBPS)
        )

    fun setAudioBitrateKbps(kbps: Int) {
        prefs.edit().putInt(
            PREF_KEY_AUDIO_BITRATE_KBPS,
            AudioBridgePolicy.clampBitrateKbps(kbps)
        ).apply()
    }

    fun isAudioOptIn(): Boolean =
        prefs.getBoolean(PREF_KEY_AUDIO_OPT_IN, false)

    fun setAudioOptIn(enabled: Boolean) {
        prefs.edit().putBoolean(PREF_KEY_AUDIO_OPT_IN, enabled).apply()
    }

    fun wasMicPermissionRequested(): Boolean =
        prefs.getBoolean(PREF_KEY_MIC_PERMISSION_REQUESTED, false)

    fun setMicPermissionRequested(requested: Boolean) {
        prefs.edit().putBoolean(PREF_KEY_MIC_PERMISSION_REQUESTED, requested).apply()
    }

    fun wasNotificationPermissionRequested(): Boolean =
        prefs.getBoolean(PREF_KEY_NOTIFICATION_PERMISSION_REQUESTED, false)

    fun setNotificationPermissionRequested(requested: Boolean) {
        prefs.edit().putBoolean(PREF_KEY_NOTIFICATION_PERMISSION_REQUESTED, requested).apply()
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

    fun isAutoDeleteEmptyNotesOnClose(): Boolean =
        prefs.getBoolean(PREF_KEY_AUTO_DELETE_EMPTY_NOTES_ON_CLOSE, false)

    fun setAutoDeleteEmptyNotesOnClose(enabled: Boolean) {
        prefs.edit().putBoolean(PREF_KEY_AUTO_DELETE_EMPTY_NOTES_ON_CLOSE, enabled).apply()
    }
}
