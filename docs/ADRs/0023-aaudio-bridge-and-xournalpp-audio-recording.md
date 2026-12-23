# ADR 0023: AAudio Bridge Architecture for Xournal++ Audio Recording and Playback

## Status
Accepted

## Context
Aournal++ ships Xournal++ (`1.3.8-2`) inside an embedded Linux userland (`bootstrap.tar.xz`), with audio currently disabled via a no-op stub (`scripts/portaudio_stub.c` compiled as `libportaudio.so.2`). Users expect Xournal++'s native audio recording, playback, and stroke-synchronized "Play Object" workflow to work on Android tablets.

### Upstream Xournal++ Audio Contract
Inspection of the packaged Termux binaries (`xournalpp_1.3.8-2`, `portaudio_19.07.00-3`, `libsndfile_1.2.2-3`) and Xournal++ `1.3.7` audio sources (`src/core/audio/`, `src/core/control/AudioController.cpp`) establishes the exact contract:

1. **Link Chain**: `xournalpp` links `libportaudiocpp.so.0` and `libportaudio.so.2`. Only `Pa_OpenStream` is imported directly from C by `xournalpp`; all other calls go through `libportaudiocpp.so.0`, which consumes only the standard C `Pa_*` API from `libportaudio.so.2`.
2. **Stream Model**: Both `PortAudioProducer` (capture) and `PortAudioConsumer` (playback) use callback streams (`MemFunCallbackStream`) exclusively, with **interleaved `paFloat32` (`0x00000001`)** samples and `FRAMES_PER_BUFFER = 64`. Blocking I/O (`Pa_ReadStream` / `Pa_WriteStream`) is unused.
3. **Channel & Rate Rules**:
   - Capture clamps channels to `min(2, device.maxInputChannels)` and requests `settings.audioSampleRate` (default `44100.0`).
   - Playback rejects any file where `device.maxOutputChannels < file.channels` (must report `>= 2` output channels so stereo `.ogg` files from desktop Xournal++ play back) and requests `sfInfo.samplerate`.
   - Callbacks return `paContinue (0)`, `paComplete (1)` (EOF on playback), or `paAbort (2)` (error).
4. **Encoding & Storage**: `AudioController` records ISO-timestamped Ogg Vorbis files (`YYYY-MM-DD_HH-MM-SS.ogg`) into `settings.audioFolder` via `VorbisConsumer` (`SF_FORMAT_OGG | SF_FORMAT_VORBIS`). The packaged `libsndfile.so` already links `libvorbis`, `libvorbisenc`, `libogg`, `libflac`, `libopus`, `libmpg123`, and `libmp3lame`.

### Android Platform Constraints
- **`minSdk = 26` / `targetSdk = 36`**: Android's native `AAudio` API (`libaaudio.so`) is available on every supported device (with internal OpenSL ES fallback on hardware without MMAP).
- **Child Process vs. App Component Context**: `xournalpp` executes as a spawned native child process under the `:canvas` UID. On modern Android, calling `AAudio` capture directly from a standalone child binary without an Android component `AttributionSource` / active AppOps context risks `audioserver` / `AudioFlinger` permission denials (`RECORD_AUDIO` failures).
- **Foreground Service Type (Android 14+)**: Reliable microphone capture under `targetSdk = 36` — especially if recording continues when the app moves to background — requires `FOREGROUND_SERVICE_MICROPHONE` and the `microphone` foreground service type.

### Alternatives Considered
* **PulseAudio Daemon**: Adds a background daemon, extra IPC/buffering, larger `bootstrap.tar.xz` footprint, socket hardening overhead, and process supervision complexity (in contrast to ADR 0019 and ADR 0020). Rejected as default for Xournal++ audio; only warranted if arbitrary third-party Linux apps in the rootfs ever need shared audio.
* **Direct AAudio inside `libportaudio.so.2` (child process)**: Simpler single-library layout, but exposed to `AudioFlinger` / `NativePermissionController` / `AttributionSource` rejections across Android versions and OEMs, with no clean Android permission or FGS lifecycle hook.

---

## Decision

### 1. Split Audio Bridge (`libportaudio.so.2` Client + `:canvas` AAudio Host)
Keep `libportaudiocpp.so.0` unmodified and split audio I/O across the same process boundary already established by the GTK IME focus bridge ([ADR 0005](0005-gtk-focus-bridge-and-ime-auto-toggle.md)):

1. **PortAudio C Client (`libportaudio.so.2`, replacing `scripts/portaudio_stub.c`)**:
   - Compiled with NDK (`-Wl,-z,max-page-size=16384`, per [ADR 0011](0011-targetsdk-modernization-and-native-binary-execution.md)).
   - Implements the `Pa_*` surface required by `libportaudiocpp.so.0` and `xournalpp`:
     - Lifecycle & errors: `Pa_Initialize`, `Pa_Terminate`, `Pa_GetVersion`, `Pa_GetVersionText`, `Pa_GetVersionInfo`, `Pa_GetErrorText`, `Pa_GetLastHostErrorInfo`, `Pa_GetSampleSize`, `Pa_Sleep`.
     - Topology: 1 host API (`"AAudio Bridge"`), 1 full-duplex virtual default device (or 1 input + 1 output device) reporting `maxInputChannels = 1` (or `2`), **`maxOutputChannels = 2`**, default sample rate `48000.0`, and realistic low-latency hints.
     - Streams: `Pa_IsFormatSupported`, `Pa_OpenStream`, `Pa_OpenDefaultStream`, `Pa_CloseStream`, `Pa_SetStreamFinishedCallback`, `Pa_StartStream`, `Pa_StopStream`, `Pa_AbortStream`, `Pa_IsStreamStopped`, `Pa_IsStreamActive`, `Pa_GetStreamInfo`, `Pa_GetStreamTime`, `Pa_GetStreamCpuLoad`.
   - Runs a lightweight pump thread per active stream that exchanges framed PCM messages with the Android host and invokes the Xournal++ `PaStreamCallback` with interleaved `float32` buffers, honoring `paContinue`, `paComplete`, and `paAbort`.
   - If the bridge is unavailable or `RECORD_AUDIO` permission is denied, `Pa_OpenStream` / `Pa_StartStream` fails gracefully with a valid `PaError` so Xournal++ reports an error instead of crashing or hanging.

2. **Android-Side AAudio Host (`libaournal_audio.so` + `AudioBridgeServer` in `:canvas`)**:
   - Loaded via JNI inside the `:canvas` process where the app owns a valid Android context, runtime permissions, and foreground service lifecycle.
   - Opens real `AAudio` input (`AAUDIO_DIRECTION_INPUT`, `AAUDIO_INPUT_PRESET_VOICE_RECOGNITION` or `CAMCORDER`) and output (`AAUDIO_DIRECTION_OUTPUT`, `AAUDIO_USAGE_MEDIA`) streams.
   - Performs format conversion (`int16` <-> `float32` if required by hardware) and linear sample-rate conversion when the granted AAudio native rate differs from the requested rate (e.g. `44100 Hz` <-> `48000 Hz`).
   - Handles `AAUDIO_ERROR_DISCONNECTED` (wired headset plug/unplug, Bluetooth route changes) by transparently rebuilding the underlying `AAudio` stream without tearing down the PortAudio stream.
   - Exposes exact active recording state to Kotlin (`StateFlow<Boolean>`) so UI recording indicators no longer rely solely on filesystem polling.

### 2. Secure Private Unix Domain Socket Protocol
Following [ADR 0019](0019-security-hardening-and-future-security-architecture.md):
- **Transport**: File-backed `AF_UNIX` `SOCK_STREAM` socket placed in an app-private runtime directory with `0700` permissions (path passed to `xournalpp` via an environment variable, e.g. `AOURNAL_AUDIO_SOCKET`).
- **Authentication**: The Android server verifies connecting peers with `SO_PEERCRED` (`peerCredentials.uid == Process.myUid()`), closing unauthorized connections immediately.
- **Framing**: Minimal little-endian binary frames:
  - Control messages (client <-> server): `HELLO`, `OPEN_STREAM` (direction, sampleRate, channels, framesPerBuffer), `START`, `STOP`, `ABORT`, `CLOSE`, `STATUS` / `ERROR` (including `PERMISSION_DENIED`), `STREAM_ENDED`.
  - Audio data messages: raw interleaved `float32` PCM payload framed with byte length / frame count.
- Bounded ring buffer / backpressure between the socket thread and AAudio callback thread to avoid blocking the real-time audio callback (no allocations or mutex contention inside AAudio callbacks).

### 3. Android Permissions, UX & Foreground Service Lifecycle
In alignment with [ADR 0020](0020-notifications-and-foreground-service-lifecycle.md):
- **Manifest**: Add `android.permission.RECORD_AUDIO` and `android.permission.FOREGROUND_SERVICE_MICROPHONE`.
- **`CanvasSessionService`**: Update `android:foregroundServiceType="dataSync|microphone"`. Only pass `FOREGROUND_SERVICE_TYPE_MICROPHONE` to `startForeground()` when `RECORD_AUDIO` is granted and an audio recording session is actively starting/running (avoiding unnecessary microphone FGS activation or `SecurityException` when permission is not granted).
- **Runtime Permission Flow**: Follow the existing `ActivityResultContracts.RequestPermission()` pattern (as used for `CAMERA`). Prompt on demand when audio recording is requested and permission is missing, and send a status response back so Xournal++ surfaces a clean failure if denied.
- **Recording State Integration**: Prefer the bridge's live recording state; keep `ProcessSupervisor.isAudioRecordingActive()` as a fallback for file-based detection.

### 4. Configuration, Packaging & Sidecar Sync
- **`settings.xml` Provisioning**: Update `LinuxEnvironment.ensureXournalppSettings()` to set `audioFolder` to `env.getAudioDirectory().absolutePath` whenever missing or invalid, preventing Xournal++'s *"Audio folder not set or invalid!"* error. Keep `audioInputDevice` and `audioOutputDevice` at `-1` (default) when unset, and default `audioSampleRate` to `48000.0` when unset (matching most Android hardware natively while remaining user-editable in Xournal++ Preferences).
- **Library Loading Order**: Keep `usr/lib/libportaudio.so.2` inside `bootstrap.tar.xz` as the single authoritative runtime library, rebuilding `bootstrap.tar.xz` whenever `libportaudio.so.2` changes. Remove or keep in sync any divergent `jniLibs/<abi>/libportaudio.so` copy produced by `compileShims*` (which lacks the `.2` SONAME and is shadowed by `usr/lib` in `LD_LIBRARY_PATH`).
- **Configurable Input Channels**: Xournal++ does not expose a recording channel count selector in its Preferences UI; it always records `min(2, device.maxInputChannels)`. Expose a mono (`1`) vs. stereo (`2`) preference in Aournal++ settings (default: **`1` / mono**), passed to the `libportaudio.so.2` bridge so the virtual input device advertises `1` or `2` channels accordingly (output always advertises `2` channels for stereo playback compatibility). If `AAudio` grants a 2-channel capture stream when mono is requested, the host downmixes `(L + R) * 0.5f` to mono (and similarly duplicates mono to L/R if stereo is requested from a mono mic).
- **Cloud Sync**: Include `"ogg"` in `BackupScanner.DEFAULT_NOTES_EXTENSIONS` by default so sidecar audio recordings in `Audio/` synchronize alongside `.xopp` notes across cloud providers.
- **Vorbis Comment Tagging (`xopp-shim.c`)**: Intercept `libsndfile`'s `sf_open()` in `libxopp_shim.so` when opened with `SFM_WRITE` (`0x20`) for `.ogg` files and embed standard Vorbis comments via `sf_set_string()` before audio frames are written: `SOFTWARE=Aournal++`, plus `TITLE` and `COMMENT` set to the active `.xopp` path relative to the Notes root (e.g. `Sem2/Physics.xopp`) read from `AOURNALPP_ACTIVE_NOTE_FILE` (`cacheDir/a_ipc/active_note_rel.txt`). Zero re-encoding and lossless.

### 5. Testability ([ADR 0018](0018-testing-strategy-testability-architecture-and-code-guidelines.md))
- Extract pure protocol framing/validation, permission-to-FGS-type decision logic, and `settings.xml` `audioFolder` XML injection helpers into pure functions covered by host JVM unit tests (`:runtime-manager:testDebugUnitTest` and `:app:testArm64DebugUnitTest`).
- Keep Android-specific `AAudio` stream checks and end-to-end record/playback verification on physical devices (automated tests must not rely on shadow implementations).

### 6. Audio Folder UI, Persistent Note–Audio Cache, Badges & Sharing
1. **Persistent, Async Room Cache (No In-Memory Recomputation on Open)**:
   - Extend `NoteIndexDatabase` (v2) with audio reference fields on `IndexedNoteEntity` (`audioFilesCsv`, `audioCount`, `missingAudioCount`) and a dedicated `indexed_audio` cache table (`path`, `fileName`, `lastModifiedMs`, `sizeBytes`, `durationMs`, `sampleRate`, `channels`, `vorbisNoteRelPath`).
   - All `.xopp`/`.xoj` `<audio>` / `<timestamp fn="..."/>` extraction and `.ogg` Vorbis comment/duration inspection run **asynchronously off the main thread**, gated by `lastModifiedMs` (consistent with [ADR 0022](0022-notes-hub-and-thumbnail-rendering-performance.md)).
   - **PDFs cannot have linked audio**; `.pdf` notes (including PDFs exported from `.xopp` notes with audio) are excluded from audio reference parsing, headphone badges, and audio context menu actions.
   - **Audio link resolution order** (Audio folder): (1) reverse lookup from cached `.xopp`/`.xoj` `audioFilesCsv` (authoritative); (2) fallback to cached `.ogg` Vorbis `TITLE`/`COMMENT` tags for unsaved/in-progress recordings. Clicking **Open Note** reports whether the target note exists on disk.
2. **Cardless Section Layout & Navigation (Designated `audioFolder` Only)**:
   - Detected via canonical path match against `settings.xml` `audioFolder` / `LinuxEnvironment.getAudioDirectory()`.
   - **No separate top bar**: reuses the standard Notes Hub search bar (filtering by note title/path or `.ogg` filename) and global view-mode cycle button (extending the cycle sequence with **Grouped** view inside the Audio folder).
   - **4th `OGG` file type toggle**: placed at the start of the **Notes in Audio Folder** section, styled identically to `NoteFileTypeFilterRow`'s `MultiSelectConnectedButtonGroup`, scoped locally to the Audio folder (never mutating global `PREF_VISIBLE_FILE_TYPES`).
   - **Flat sections laid directly on the background** (no outer wrapper cards). Section headers appear across **all** view modes (Grouped, Grid, List) and are **hidden whenever empty**:
     - **Linked Note Sections**: mini note thumbnail, file type pill (`.xopp`/`.xoj`), note title, homepage-style folder pill (folder icon/emoji + color tint, **no status dot**), icon buttons for **Open Note** (`Icons.AutoMirrored.Filled.OpenInNew` -> triggers standard PDF/XOPP chooser or "not found" message) and **Share ZIP** (`Icons.Default.Share`). Items below respect the active view mode.
     - **Untagged Recordings Section**: includes a **double-confirmation** cleanup action (no "Link to a note" workflow) and displays the Audio folder summary stats (total recordings, linked notes, total duration, total size) at the end of the section.
     - **Notes in Audio Folder Section**: houses the `XOPP / XOJ / PDF / OGG` filter group and any non-`.ogg` documents inside `audioFolder`.
   - **No provenance badges** (`Linked in .xopp` / `Tagged only`) on audio items.
3. **Standard Audio Player (`androidx.media3`)**:
   - Do not build a custom audio player or waveform renderer from scratch. Use **AndroidX Media3** (`media3-exoplayer` with official Media3 UI components such as `media3-ui-compose` / `PlayerControlView`) for `.ogg` preview playback, seeking, duration display, and audio focus handling.
4. **Notes Hub Headphone Badge & Context Menus**:
   - `.xopp` / `.xoj` notes with cached audio display a Material vector **Headphones icon badge** (`Icons.Default.Headphones`) with clip count.
   - If any referenced `.ogg` is missing from `audioFolder`, display the **Headphones icon with an exclamation mark** beside it in a distinct warning/error color.
   - Note context menu additions (only when audio exists):
     - **Go to Audio**: opens the Audio folder focused/scrolled to the note's first `.ogg` file.
     - **Recordings**: opens the Audio folder filtered to that note.
     - **Share Note + Audio (.zip)**: packages `<note>.xopp` (or `.xoj`), `Audio/<clips>.ogg`, and a `README.md` with desktop & Android playback instructions.
5. **Deferred**: A Notes-Hub-wide **Sort** selector (in the same row as the view selector for all folders) is intentionally deferred to a separate change.

---

## Consequences

### Positive
- Zero background audio daemon (`pulseaudio`), keeping `bootstrap.tar.xz` small and process supervision simple.
- Native `AAudio` low-latency path with direct access to Android app `RECORD_AUDIO` permissions, `AttributionSource`, `microphone` FGS compliance, and audio route disconnect recovery.
- Works transparently with unmodified `xournalpp` and `libportaudiocpp.so.0` binaries and preserves full desktop `.xopp` + `.ogg` format compatibility.
- Exact, low-overhead active recording state available to `:canvas` UI and notifications.

### Negative / Trade-offs
- Requires maintaining two small native components (`libportaudio.so.2` C client + `libaournal_audio.so` AAudio JNI host) and a versioned binary socket protocol between them.
- Sample-rate conversion (e.g., `44100 Hz` <-> `48000 Hz`) and ring-buffer tuning must be handled in our native host.
- Audio playback/recording is scoped to PortAudio consumers (Xournal++), not arbitrary third-party Linux tools inside the userland.
- Full end-to-end verification requires real Android hardware (microphone, speaker, wired/Bluetooth route switching, and backgrounding).
