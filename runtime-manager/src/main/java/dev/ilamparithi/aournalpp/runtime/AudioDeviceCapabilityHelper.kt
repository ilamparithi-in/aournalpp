package dev.ilamparithi.aournalpp.runtime

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

/**
 * Queries Android [AudioManager] input devices and delegates device selection
 * and stereo capability decisions to the pure helpers in [AudioBridgePolicy].
 */
object AudioDeviceCapabilityHelper {

    data class ResolvedInputDeviceInfo(
        val deviceId: Int,
        val deviceName: String,
        val deviceType: Int,
        val isExternalMic: Boolean,
        val supportsStereo: Boolean,
        val effectiveChannels: Int
    )

    fun queryInputDeviceCandidates(context: Context): List<AudioBridgePolicy.AudioInputDeviceCandidate> {
        return try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return emptyList()
            val devices = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
            devices.map { info ->
                AudioBridgePolicy.AudioInputDeviceCandidate(
                    id = info.id,
                    type = info.type,
                    productName = friendlyDeviceLabel(info),
                    channelCounts = info.channelCounts
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun resolveInputDevice(
        context: Context,
        preference: String? = null,
        requestedChannels: Int? = null
    ): ResolvedInputDeviceInfo {
        val prefs = AppPreferences(context)
        val effectivePref = AudioBridgePolicy.normalizeInputDevicePreference(
            preference ?: prefs.getAudioInputDeviceMode()
        )
        val reqChannels = AudioBridgePolicy.clampInputChannels(
            requestedChannels ?: prefs.getAudioInputChannels()
        )
        val candidates = queryInputDeviceCandidates(context)
        val selected = AudioBridgePolicy.selectPreferredInputDevice(candidates, effectivePref)
        val supportsStereo = if (selected != null) {
            AudioBridgePolicy.deviceSupportsStereo(selected.channelCounts)
        } else {
            true
        }
        val effectiveChannels = AudioBridgePolicy.resolveEffectiveInputChannels(
            requestedChannels = reqChannels,
            supportsStereo = supportsStereo
        )
        return if (selected != null) {
            ResolvedInputDeviceInfo(
                deviceId = selected.id,
                deviceName = selected.productName,
                deviceType = selected.type,
                isExternalMic = selected.isExternal,
                supportsStereo = supportsStereo,
                effectiveChannels = effectiveChannels
            )
        } else {
            ResolvedInputDeviceInfo(
                deviceId = 0,
                deviceName = "System Default Microphone",
                deviceType = AudioBridgePolicy.DEVICE_TYPE_BUILTIN_MIC,
                isExternalMic = false,
                supportsStereo = true,
                effectiveChannels = effectiveChannels
            )
        }
    }

    private fun friendlyDeviceLabel(info: AudioDeviceInfo): String {
        val rawName = info.productName?.toString()?.trim().orEmpty()
        val typeLabel = when (info.type) {
            AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Built-in Microphone"
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired Headset Mic"
            AudioDeviceInfo.TYPE_USB_HEADSET -> "USB Headset Mic"
            AudioDeviceInfo.TYPE_USB_DEVICE -> "USB Audio Input"
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth Headset Mic"
            else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                info.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            ) {
                "Bluetooth LE Headset Mic"
            } else {
                "Audio Input"
            }
        }
        return if (rawName.isNotEmpty() && !rawName.equals(android.os.Build.MODEL, ignoreCase = true)) {
            "$rawName ($typeLabel)"
        } else {
            typeLabel
        }
    }
}
