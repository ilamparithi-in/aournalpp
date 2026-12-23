package dev.ilamparithi.aournalpp.runtime

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.system.Os
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Android-side AAudio bridge server hosted inside the `:canvas` process (ADR 0023).
 *
 * Manages a private `0700` file-backed Unix domain socket authenticated via `SO_PEERCRED`
 * in native code (`libaournal_audio.so`), enforces `RECORD_AUDIO` permission checks before
 * opening capture streams, and exposes real-time recording state to the UI and foreground service.
 */
class AudioBridgeServer(
    private val context: Context,
    private val onPermissionRequired: () -> Unit = {},
    private val onRecordingStateCallback: (Boolean) -> Unit = {}
) {
    companion object {
        private const val TAG = "AudioBridgeServer"

        @Volatile
        private var nativeLoaded: Boolean = false

        @Synchronized
        private fun ensureNativeLoaded(): Boolean {
            if (nativeLoaded) return true
            return try {
                System.loadLibrary("aournal_audio")
                nativeLoaded = true
                true
            } catch (e: UnsatisfiedLinkError) {
                Log.w(TAG, "libaournal_audio.so could not be loaded; audio bridge disabled", e)
                false
            }
        }

        /**
         * Resolves and prepares the app-private `0700` socket file path shared with `libportaudio.so.2`.
         */
        fun resolveSocketFile(context: Context): File {
            val ipcDir = File(context.cacheDir, AudioBridgePolicy.SOCKET_DIR_NAME)
            if (!ipcDir.exists()) {
                ipcDir.mkdirs()
            }
            try {
                Os.chmod(ipcDir.absolutePath, 448) // 0700
            } catch (e: Exception) {
                Log.w(TAG, "Failed to chmod audio IPC directory", e)
            }
            return AudioBridgePolicy.resolveSafeAudioSocketFile(ipcDir)
        }

        /**
         * Resolves the app-private metadata file read by `xopp-shim.c` (`sf_open` hook)
         * to embed the active note's path relative to the Notes root as Vorbis comments.
         */
        fun resolveActiveNoteTagFile(context: Context): File {
            val ipcDir = File(context.cacheDir, AudioBridgePolicy.SOCKET_DIR_NAME)
            if (!ipcDir.exists()) {
                ipcDir.mkdirs()
            }
            try {
                Os.chmod(ipcDir.absolutePath, 448) // 0700
            } catch (_: Exception) {
            }
            return File(ipcDir, AudioBridgePolicy.ACTIVE_NOTE_TAG_FILE_NAME)
        }

        /**
         * Resolves the app-private metadata file read by `xopp-shim.c` (`sf_open` hook)
         * to apply the configured Ogg Vorbis VBR encoding quality on new `.ogg` recordings.
         */
        fun resolveAudioQualityFile(context: Context): File {
            val ipcDir = File(context.cacheDir, AudioBridgePolicy.SOCKET_DIR_NAME)
            if (!ipcDir.exists()) {
                ipcDir.mkdirs()
            }
            try {
                Os.chmod(ipcDir.absolutePath, 448) // 0700
            } catch (_: Exception) {
            }
            return File(ipcDir, AudioBridgePolicy.AUDIO_QUALITY_FILE_NAME)
        }

        /**
         * Atomically writes the Vorbis VBR encoding quality (`0.000`–`1.000`) read by
         * `libxopp_shim.so` when Xournal++ creates a new `.ogg` recording.
         */
        fun writeAudioQuality(context: Context, bitrateKbps: Int) {
            try {
                val target = resolveAudioQualityFile(context)
                val tmp = File(target.parentFile, "${target.name}.tmp")
                val formatted = AudioBridgePolicy.formatVorbisQualityEnv(bitrateKbps)
                tmp.writeText(formatted, Charsets.UTF_8)
                try {
                    Os.chmod(tmp.absolutePath, 384) // 0600
                } catch (_: Exception) {
                }
                if (!tmp.renameTo(target)) {
                    target.writeText(formatted, Charsets.UTF_8)
                    tmp.delete()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to update audio quality file", e)
            }
        }

        /**
         * Atomically updates the active relative note path file read by `libxopp_shim.so`.
         * Writes an empty file when no saved note is active (e.g. untitled canvas).
         */
        fun writeActiveNoteTag(context: Context, relativeNotePath: String?) {
            try {
                val target = resolveActiveNoteTagFile(context)
                val tmp = File(target.parentFile, "${target.name}.tmp")
                tmp.writeText(relativeNotePath.orEmpty(), Charsets.UTF_8)
                try {
                    Os.chmod(tmp.absolutePath, 384) // 0600
                } catch (_: Exception) {
                }
                if (!tmp.renameTo(target)) {
                    target.writeText(relativeNotePath.orEmpty(), Charsets.UTF_8)
                    tmp.delete()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to update active note tag file", e)
            }
        }
    }

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    @Volatile
    private var running = false

    val socketFile: File by lazy { resolveSocketFile(context) }

    fun start(): Boolean {
        if (running) return true
        if (!ensureNativeLoaded()) return false

        val path = try {
            socketFile.absolutePath
        } catch (e: Exception) {
            Log.e(TAG, "Failed to resolve audio bridge socket path", e)
            return false
        }

        val resolvedInput = AudioDeviceCapabilityHelper.resolveInputDevice(context)
        val inputChannels = resolvedInput.effectiveChannels
        return try {
            val ok = nativeStartServer(path, inputChannels)
            if (ok) {
                running = true
                Log.i(TAG, "AAudio bridge server listening at $path (inputDevice=${resolvedInput.deviceName}[${resolvedInput.deviceId}], effectiveChannels=$inputChannels, supportsStereo=${resolvedInput.supportsStereo})")
            } else {
                Log.w(TAG, "AAudio bridge nativeStartServer returned false for $path")
            }
            ok
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start AAudio bridge server", e)
            false
        }
    }

    fun updateInputChannels(channels: Int) {
        val resolved = AudioDeviceCapabilityHelper.resolveInputDevice(context, requestedChannels = channels)
        if (running && nativeLoaded) {
            try {
                nativeSetInputChannels(resolved.effectiveChannels)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to update audio input channels", e)
            }
        }
    }

    fun refreshInputRouting() {
        val resolved = AudioDeviceCapabilityHelper.resolveInputDevice(context)
        if (running && nativeLoaded) {
            try {
                nativeSetInputChannels(resolved.effectiveChannels)
                Log.i(TAG, "Refreshed audio input routing: device=${resolved.deviceName}[${resolved.deviceId}], effectiveChannels=${resolved.effectiveChannels}, supportsStereo=${resolved.supportsStereo}")
            } catch (e: Exception) {
                Log.w(TAG, "Failed to refresh audio input routing", e)
            }
        }
    }

    fun stop() {
        if (!running) return
        running = false
        try {
            if (nativeLoaded) {
                nativeStopServer()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to stop AAudio bridge server cleanly", e)
        } finally {
            if (_isRecording.value) {
                _isRecording.value = false
                onRecordingStateCallback(false)
            }
            try {
                socketFile.delete()
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Invoked from native code before opening an `AAUDIO_DIRECTION_INPUT` stream.
     * Triggers the runtime permission prompt if `RECORD_AUDIO` has not been granted.
     */
    @Suppress("unused")
    fun onCheckRecordPermission(): Boolean {
        val granted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) {
            Log.i(TAG, "RECORD_AUDIO permission missing; requesting via host callback")
            onPermissionRequired()
        }
        return granted
    }

    /**
     * Invoked from native code immediately before opening an `AAUDIO_DIRECTION_INPUT` stream
     * (including on route-change reopens) to resolve the preferred Android input device id.
     * Returns `0` (`AAUDIO_UNSPECIFIED`) when no specific device should be pinned.
     */
    @Suppress("unused")
    fun onResolveInputDeviceId(): Int {
        return try {
            val resolved = AudioDeviceCapabilityHelper.resolveInputDevice(context)
            Log.i(TAG, "Resolved input device: ${resolved.deviceName} (id=${resolved.deviceId}, external=${resolved.isExternalMic}, supportsStereo=${resolved.supportsStereo})")
            resolved.deviceId
        } catch (e: Exception) {
            Log.w(TAG, "Failed to resolve input device id; falling back to system default", e)
            0
        }
    }

    /**
     * Invoked from native code on `HELLO_ACK` and before opening an input stream so stereo
     * is never attempted on mono-only microphones.
     */
    @Suppress("unused")
    fun onResolveInputChannels(): Int {
        return try {
            AudioDeviceCapabilityHelper.resolveInputDevice(context).effectiveChannels
        } catch (e: Exception) {
            Log.w(TAG, "Failed to resolve effective input channels; defaulting to mono", e)
            AudioBridgePolicy.DEFAULT_INPUT_CHANNELS
        }
    }

    /**
     * Invoked from native code whenever the count of active recording streams transitions
     * between `0` and `> 0`.
     */
    @Suppress("unused")
    fun onRecordingStateChanged(recording: Boolean) {
        Log.i(TAG, "AAudio bridge recording state changed: recording=$recording")
        _isRecording.value = recording
        onRecordingStateCallback(recording)
    }

    private external fun nativeStartServer(socketPath: String, inputChannels: Int): Boolean
    private external fun nativeSetInputChannels(inputChannels: Int)
    private external fun nativeStopServer()
}
