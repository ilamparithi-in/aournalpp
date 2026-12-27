# ADR 0026: Cross-Platform Native Desktop Wrapper in Rust

## Status
Accepted (December 2026) — tracks [Issue #3](https://github.com/ilamparithi-in/aournalpp/issues/3)

## Context
Aournal++ currently targets Android exclusively across `:app`, `:runtime-manager`, and `:x11-core` (see [ADR 0001](0001-architecture-foundation.md)). Because Android cannot execute GTK3/Cairo desktop binaries natively, the Android build embeds a Linux userland bootstrap (`bootstrap.tar.xz`), a custom Termux-X11 display server (`libXlorie.so`), Openbox, and native audio/shim bridges (`libaournal_audio.so`, `libxopp_shim.so`).

Users on native Linux tablets with active pens (e.g., Starlite 5 x86_64 running standard desktop Linux, reported in [Issue #3](https://github.com/ilamparithi-in/aournalpp/issues/3)) want Aournal++'s companion features—Document Hub, folder metadata, templates, trash/recovery, multi-provider cloud sync, config sync, and PDF export—**without** Waydroid or an embedded X11 server/rootfs. On desktop platforms (Linux first, with Windows and macOS planned later), the wrapper launches the user's system-installed `xournalpp` binary directly.

### Core Product Priorities
The desktop companion optimizes strictly for **best user experience**—not OS-widget mimicry and not short-term code reuse at the expense of runtime quality:
1. **Minimal memory footprint:** `<15 MB` idle RAM for the headless background daemon (`aournalpp-daemon`); thin on-demand GUI (`aournalpp-desktop`) exits cleanly back to `0` UI RAM when closed.
2. **Instant startup & zero GC pauses:** Sub-100 ms cold launch and smooth, frame-accurate GPU-rendered animations (including 120 Hz displays).
3. **Custom Material 3 Expressive UX:** Consistent visual identity, dynamic tonal palettes, and fluid motion across Linux, macOS, and Windows rather than wrapping native GTK/Qt/WinUI widgets.
4. **Zero impact on `xopp-android`:** Keep the Android repository's Gradle/AGP/KSP/Weblate pipeline Android-only.

### Android Hook Audit (Desktop Necessity)
Auditing `scripts/` and `runtime-manager/` confirmed that most Android shims exist solely for Android's sandbox, SELinux W^X, or Termux-X11 and are **not needed** on desktop:

| Hook / Bridge | Android Purpose | Needed on Desktop? |
| :--- | :--- | :--- |
| `xopp-shim.c` § 1 (`/proc/self/exe`) | Fakes executable path for `libxournalpp.so` | **No** — real system binary |
| `xopp-shim.c` § 2 + `gtk-android-ime.c` | Auto-toggles Android soft keyboard | **No** — hardware keyboard / Wayland IME |
| `xopp-shim.c` § 3 (gettext/GLib `.mo` mmap) | Sandbox i18n catalog loader | **No** — system locale |
| `xopp-shim.c` § 4 (`execve` → `lib*.so`) | SELinux W^X subprocess redirection | **No** |
| `xopp-shim.c` § 5 (X11 socket `connect`) | Redirects `/tmp/.X11-unix/X*` to `TMPDIR` | **No** — host Wayland/X11 socket |
| `portaudio_aaudio_bridge.c` + `aournal_audio_host.c` | PortAudio → Android AAudio bridge | **No** — PipeWire / PulseAudio / ALSA / CoreAudio / WASAPI |
| `xopp-wallpaper.c` | X11 root backdrop during canvas transitions | **No** — host desktop compositor |
| `xopp-title-watcher.c` | Openbox stacking, modal tracking, snap rects | **No** — OS/Wayland manages windows |
| `xopp-shim.c` § 6 (`gzwrite` creator tag) | Injects device name into `.xopp` `creator="..."` | **Yes (via post-close rewrite)** — see § 4 |
| `xopp-shim.c` § 7 (`sf_open` audio VBR & Vorbis tags) | Sets `VBR_ENCODING_QUALITY` + `SOFTWARE`/`TITLE`/`COMMENT` tags | **Yes (via post-close re-encode)** — see § 4 |

---

## Decision

### 1. Repository, License, and Spec Topology
- **Separate GPL-3.0 repository:** Create a standalone Rust workspace repository (`aournalpp-desktop`), matching `xopp-android`'s GPL-3.0 license.
- **Shared platform-agnostic `spec/` in `xopp-android/spec/`:** `xopp-android` remains Android-only and hosts the strictly platform- and language-agnostic specification (normative `MUST`/`SHOULD`/`MAY` rules, JSON Schemas, and golden test fixtures) under `spec/`, versioned by `spec/VERSION` and git tags. `aournalpp-desktop` pins these fixtures by tag to prevent protocol drift without adding KMP/Gradle coupling.
  - **Ownership boundary:** `spec/` defines *what* every client must do and produce (zero Android, Kotlin, Rust, Linux, XDG, or library names). Platform implementation details live strictly in `docs/ADRs/` (Android) and `aournalpp-desktop/docs/` (desktop).
  - **Forward compatibility:** Clients MUST preserve unknown JSON fields and unknown platform-scoped files under `.config/` rather than stripping or deleting them during sync.
- **Day-1 platform matrix:** **Linux-first** (`x86_64` and `aarch64`), with clean OS-trait boundaries ready for Windows and macOS in Phase 2+.

### 2. Split Process Architecture: Headless Daemon + Thin GUI
To keep background sync/watching cheap on tablets alongside Xournal++, the desktop app splits cleanly into two processes:

- **`aournalpp-daemon` (always-on optional background service, target `<15 MB` idle RAM)** — single owner of all background state, file mutations, and long-lived I/O:
  1. Workspace file watcher (`notify`) and single-writer ownership of `notes_index.db` and `sync_metadata.db` (eliminates cross-process SQLite contention).
  2. Host `xournalpp` PID spawning and lifecycle tracking.
  3. Guarded post-close pipeline (`.xopp` creator-tag rewrite and `.ogg` Vorbis re-encode/tagging).
  4. Cloud sync scheduler & transfer engine (3-way reconciliation, tombstones, mass-deletion circuit breaker, config sync).
  5. Bounded, cancellable thumbnail & PDF export job pool shelling out to `xournalpp` with disk caching.
  6. Unlocked credential vault & OAuth token refresh host (so passphrase-unlocked sessions persist across GUI open/close cycles).
  7. Emergency recovery / autosave scanning and desktop notifications.
- **`aournalpp-desktop` (stateless, on-demand GUI, exits to `0` UI RAM)** — connects to the daemon when open and owns only:
  - GPU-accelerated Material 3 Expressive UI and motion.
  - Decoded image textures, search/filter UI state, and modal dialogs.
  - Audio clip preview playback.

#### Daemon Lifecycle
- **On-demand start** whenever `aournalpp-desktop` launches (if no daemon is running).
- **Optional background persistence** via `systemd --user` unit or XDG autostart entry so scheduled/on-save sync and external-edit monitoring continue when the GUI is closed.

### 3. Daemon ↔ GUI IPC: Authenticated Localhost gRPC
- **Protocol:** **gRPC (`tonic` + `protobuf`)** — single cross-platform stack with strongly typed RPCs and server-streaming updates (live sync progress, watcher invalidations, thumbnail readiness, process state).
- **Binding & Authentication:**
  - Daemon binds strictly to `127.0.0.1:0` (ephemeral port; zero fixed-port conflicts, never exposed to LAN).
  - Generates a CSPRNG bearer token on startup and atomically writes `{ port, token, pid }` to a `0600` runtime file inside a `0700` directory (`$XDG_RUNTIME_DIR/aournalpp/` on Linux, equivalent private runtime dir on Windows/macOS).
  - A `tonic` interceptor verifies the bearer token on **every** unary and streaming RPC (fail-closed).

### 4. Host-Native Xournal++ Integration & Post-Close Pipeline
Zero `LD_PRELOAD`, `DYLD_INSERT_LIBRARIES`, Windows DLL injection, or upstream Xournal++ forks/patches are required:
1. **Binary Discovery (in order):**
   1. Explicit user-configured path.
   2. `PATH` lookup (native package: `apt`, `dnf`, `pacman`, `zypper`, Nix).
   3. Flatpak fallback (`flatpak info com.github.xournalpp.xournalpp` → `flatpak run`).
   4. Windows (`xournalpp.exe`) / macOS (`Xournal++.app`) resolvers added in Phase 2+.
   5. Probe `xournalpp --version` and show actionable onboarding guidance if missing.
2. **Direct Process Spawning:**
   - `aournalpp-daemon` launches notes via `std::process::Command` using explicit argument arrays (**never** `sh -c`), inheriting the host's `WAYLAND_DISPLAY` / `DISPLAY`, `XDG_RUNTIME_DIR`, and libinput tablet stack for native pressure, tilt, barrel buttons, and palm rejection.
   - Wayland/OS manages Xournal++ windows directly (no Openbox-style window control).
3. **Guarded Post-Close Pipeline (Creator Tag & Audio VBR/Tagging):**
   - **Triggers:**
     - Tracked PID exit / document close for sessions launched by `aournalpp-daemon`.
     - Quiet-window debounce + open-fd/lock check fallback for files edited externally (e.g., opened via Dolphin, Nautilus, or CLI).
   - **Safety guardrails (all mandatory):**
     - Hold cloud upload for the affected file until post-close processing finishes (prevents double uploads or false sync conflicts).
     - Verify no active lock or open write file descriptor before mutating.
     - Always write to a temp file in the same directory, verify integrity, then atomically rename into place (updating the local SQLite SHA-256 base hash immediately after).
     - **`.xopp` creator tag (`creator="Xournal++ <ver> (<device>)"`):** Stream-update the root `<xournal>` header attribute; **skip automatically** when the file exceeds a configurable size cap (default: `50 MB`) to avoid slow rewrites on large embedded-PDF notes.
     - **`.ogg` Vorbis VBR quality & tags:** Re-encode at configured target quality and stamp `SOFTWARE=Aournal++`, `TITLE`, and `COMMENT` tags (matching ADR 0023); **skip** any `.ogg` already tagged `SOFTWARE=Aournal++`.
4. **Thumbnails & Headless PDF Export:**
   - Verified on host `xournalpp 1.3.8`: `xournalpp --create-img` supports `--export-range=RANGE`, `--export-png-width=N`, and `--export-png-height=N`, and `--create-pdf` supports `--export-pdf-backend=cairo|qpdf`.
   - Zero duplicate vector/PDF renderer in v1; daemon schedules thumbnail jobs in a bounded, cancellable worker pool with disk caching so fast scrolling never triggers process storms.

### 5. Cargo Workspace Architecture
```text
aournalpp-desktop/
├── proto/                      # Shared gRPC .proto definitions (daemon <-> GUI <-> CLI)
├── crates/
│   ├── aournalpp-core/         # OS-agnostic domain models & pure logic
│   │                           # .aoppfolder, .trash_manifest.json, .xopp header/XML parser,
│   │                           # templates, empty-note detection, file-name templates,
│   │                           # config semantic JSON diffing, path safety (SEC-03)
│   ├── aournalpp-sync/         # Multi-provider sync engine (tokio + rustls)
│   │                           # 3-way reconciler, tombstones, mass-deletion circuit breaker,
│   │                           # rusqlite (WAL) sync_metadata store,
│   │                           # providers: v1 Google Drive + Nextcloud/WebDAV; v1.1 SFTP/SMB3/FTP
│   ├── aournalpp-xopp/         # Host Xournal++ discovery, argv spawning, PID tracking,
│   │                           # autosave/recovery scanner, --create-img / --create-pdf runner,
│   │                           # guarded post-close .xopp creator & .ogg Vorbis pipeline
│   ├── aournalpp-platform/     # Thin OS adapters (Linux / macOS / Windows)
│   │                           # XDG/platform dirs, SecretStore (OS keyring + Argon2id/XChaCha20 vault),
│   │                           # notify watcher, open-fd/lock checks, OAuth loopback launcher,
│   │                           # systemd --user / XDG autostart helpers, desktop notifications
│   ├── aournalpp-ipc/          # tonic/prost generated bindings + bearer-token interceptor & client
│   ├── aournalpp-ui/           # Pure-Rust GPU M3 Expressive UI (selected after benchmark spike) + Fluent i18n
│   └── aournalpp-cli/          # Thin gRPC CLI client (`aournalpp-cli`) for scripting/headless control
└── apps/
    ├── aournalpp-daemon/       # Always-on headless background service (`<15 MB` idle RAM)
    └── aournalpp-desktop/      # On-demand thin GUI client (`0` UI RAM when closed)
```

### 6. Key Technology & Library Decisions

| Layer | Choice | Notes |
| :--- | :--- | :--- |
| **Language & Runtime** | Rust (stable) + `tokio` | Predictable memory, zero GC pauses, native single binaries, strong async I/O. |
| **GUI Toolkit** | Pure-Rust GPU UI — **`Slint` vs. `Iced` vs. `GPUI`** decided by spike | Benchmark 200+ thumbnails, custom M3 Expressive spring/vertical-expand motion, idle RAM, and Wayland fractional scaling before committing. **Explicitly excludes Electron, Tauri/WebKitGTK, and JVM.** |
| **IPC** | `tonic` + `prost` (gRPC over `127.0.0.1:0`) | Single cross-platform stack, typed streaming, CSPRNG bearer token in `0600` file. |
| **SQLite** | `rusqlite` (WAL mode) | Owned exclusively by `aournalpp-daemon`. |
| **XML / `.xopp` / JSON** | `flate2` + `quick-xml` (DTD/entities disabled) + `serde` / `serde_json` | Hardened against XML entity expansion (SEC-08); streaming header rewrite for creator tag. |
| **Cloud HTTP & TLS** | `reqwest` (`rustls`) | Google Drive REST v3 (PKCE via system browser + ephemeral `127.0.0.1` loopback), WebDAV/Nextcloud in v1; `suppaftp`, SFTP (`russh`/`libssh2`), SMB3 (`libsmbclient`/FFI fallback) in v1.1. |
| **Credentials Vault (SEC-02)** | OS keyring primary (`keyring`: `org.freedesktop.secrets`, Keychain, Credential Manager) + optional passphrase-encrypted vault file (`Argon2id` + `XChaCha20-Poly1305`) | Supports headless/minimal WMs (e.g., Sway/Hyprland) without a running keyring daemon. Falls back to volatile RAM-only storage if neither is unlocked—never plaintext on disk. |
| **File Watching & Guards** | `notify` + OS lock/open-fd checks (`flock` / `/proc/*/fd` on Linux) | Feeds Document Hub refresh and external-edit post-close triggers. |
| **Localization** | **Project Fluent (`.ftl`)** | Native Rust ICU/pluralization, Weblate-supported (mirrors Android's Weblate workflow in [ADR 0014](0014-localization-and-string-resource-architecture.md)). |
| **Accessibility** | `accesskit` (where supported by chosen UI toolkit) | Preserves semantic navigation parity with [ADR 0015](0015-accessibility-and-talkback-semantic-architecture.md). |

### 7. Interoperability Contract with `xopp-android`
Pinned via the platform-agnostic [`spec/`](../../spec/) directory (versioned in `spec/VERSION`, with JSON Schemas in `spec/schemas/` and golden vectors in `spec/fixtures/`):

| Shared Artifact | Location / Schema | Compatibility Rule |
| :--- | :--- | :--- |
| **Notes Workspace** | `Notes/` (`*.xopp`, `*.xoj`, `*.pdf`, `Emergency Saves/`) | Mirror directly to `<RemoteRoot>/Notes/`; share `exclusion_filter.schema.json`. |
| **Folder Metadata** | `<Folder>/.aoppfolder` (`aoppfolder.schema.json`) | Classified as config (semantic JSON diffing + Local-Authoritative Config Rule while staying in-folder; see [spec/config-sync.md](../../spec/config-sync.md)). |
| **Trash Quarantine** | `.Trash/` + `.trash_manifest.json` (`trash_manifest.schema.json`) | Identical manifest schema for cross-device restore metadata. |
| **Sync Metadata & Reconciliation** | 3-way state ($S_L$, $S_B$, $S_R$), tombstones, mass-deletion circuit breaker | Primary key `(serviceId, scope, relativePath)`; independent scopes (`notes`, `config`, `custom_<mappingId>`). Must pass `spec/fixtures/reconciliation_cases.json`. |
| **Device-Isolated Config Sync** | `.devices/<stable_device_uuid>/device_info.json` + `.config/` | Each installation registers its own UUID (`device_info.schema.json`). Desktop syncs `$XDG_CONFIG_HOME/xournalpp/` (`*.xml`, `*.ini`, `*.gpl`, `*.lua`, `palettes/*.gpl`, `plugins/<name>/*.lua`). Unknown or platform-scoped files under `.config/` (e.g., `x11_prefs.json`, `openbox/*.xml`) are preserved on remote without applying them locally. |
| **Creator Fingerprint** | `creator="Xournal++ <ver> (<device>)"` | Matches `spec/fixtures/creator_fingerprints.json` and Android `FingerprintParser.kt`. |
| **Account Keys** | Deterministic `getAccountKey()` strings | Same normalization (`gdrive::`, `nextcloud::`, `webdav::`, `sftp::`, `ftp::`, `smb3::`); verified against `spec/fixtures/account_keys.json`. |

### 8. Security Invariants ([ADR 0019](0019-security-hardening-and-future-security-architecture.md) Parity)
- **Fail-closed credential vault (SEC-02):** OS keyring or Argon2id + XChaCha20-Poly1305 encrypted vault; RAM-only fallback when locked/unavailable. Zero plaintext tokens on flash.
- **Canonical path traversal defense (SEC-03):** All sync, import, trash, thumbnail, and post-close paths canonicalize strictly inside their configured root; reject `..`, absolute overrides, and escaping symlinks.
- **Hardened XML parsing (SEC-08):** Disable DTD/external entity expansion across WebDAV `PROPFIND`, `.xopp`, and `settings.xml`.
- **Authenticated IPC:** Ephemeral `127.0.0.1:0` gRPC server requiring a CSPRNG bearer token on every unary and streaming call; runtime file `0600` in a `0700` directory.
- **Strict Unix permissions:** `0700` for private app state/runtime/cache dirs; `0600` for config, vault, token, and SQLite DB files.
- **Safe process execution:** Argv-only `Command::new(bin).args([...])`; never pass paths or URLs through a shell.

### 9. Phased Roadmap & Packaging
1. **Phase 0 — Build Platform-Agnostic `xopp-android/spec/` (in `xopp-android`):**
   - Publish `spec/VERSION`, normative docs (`workspace.md`, `file-formats.md`, `sync.md`, `config-sync.md`), formal JSON Schemas (`spec/schemas/`), and golden test vectors (`spec/fixtures/`).
   - Keep platform-specific implementation notes strictly inside `docs/ADRs/` and `aournalpp-desktop/docs/`.
2. **Phase 1 — Daemon Core & v1 Sync (`aournalpp-desktop`):**
   - Scaffold workspace + `proto/` + `aournalpp-core`, `aournalpp-xopp`, `aournalpp-platform`, `aournalpp-ipc`, `aournalpp-sync`, `aournalpp-daemon`, `aournalpp-cli`.
   - Ship Google Drive + WebDAV/Nextcloud sync passing all `xopp-android/spec/` golden fixtures, guarded post-close pipeline (`.xopp` creator tag + `.ogg` Vorbis re-encode/tagging), and throttled `xournalpp --create-img` / `--create-pdf` runner.
3. **Phase 2 — UI Framework Spike & v1 Linux GUI:**
   - Benchmark **`Slint` vs. `Iced` vs. `GPUI`** on a 200+ thumbnail grid with M3 Expressive spring/vertical-expand motion, measuring idle RAM, cold start, 1% low frame times, and Wayland fractional scaling.
   - Build Document Hub, search, templates, folder metadata, emergency recovery, Cloud Sync UI, PDF export, Fluent `.ftl` i18n, and launch-in-`xournalpp`.
   - Package **AppImage** (`x86_64` & `aarch64`) + native distro packages first (`systemd --user` + XDG autostart templates included).
4. **Phase 3 — v1.1 Parity & Cross-Platform Expansion:**
   - Add SFTP, FTP/FTPS, SMB3 (`libsmbclient` FFI fallback if needed), config diff UI, Nextcloud QR import (image paste/drop via pure-Rust decoder), and audio clip preview playback.
   - Evaluate Flatpak packaging (considering host `xournalpp` sandbox trade-offs).
   - Add Windows and macOS `aournalpp-platform` / `aournalpp-xopp` implementations and native installers.

---

## Alternatives Considered

### A. Kotlin / Compose Multiplatform (JVM)
- **Rejected.** Would reuse significant Kotlin business logic, but bundles a JVM + Skia runtime (~180–350 MB RAM, ~0.8–2 s cold start, ~80–150 MB package, GC pauses) and introduces KMP/CMP/Room-KMP Gradle coupling into `xopp-android`.

### B. Electron / Tauri
- **Rejected.** Electron bundles Chromium (~200–500+ MB RAM). Tauri uses WebKitGTK on Linux (~120–250+ MB RAM) with weaker blur/animation smoothness on Linux tablets.

### C. C++ + Qt/QML
- **Not selected.** Strong performance and mature libraries (`poppler`, `libsmbclient`, QML animations), though Rust was chosen for memory safety, modern async tooling (`cargo`/`tokio`), and clean single-binary packaging. Native C libraries remain usable via FFI where helpful (e.g., `libsmbclient`).

### D. `LD_PRELOAD` / `DYLD_INSERT_LIBRARIES` / DLL Injection for Hooks
- **Rejected.** Breaks under Flatpak, macOS SIP/hardened runtime, and Windows antivirus/code-signing policies. Guarded post-close rewriting/re-encoding achieves parity cross-platform without runtime injection.

### E. Embedded Vector/PDF Thumbnail Renderer (`tiny-skia` + `pdfium`)
- **Deferred / not selected for v1.** Shelling out to `xournalpp --create-img --export-range=... --export-png-width=...` eliminates duplicate rendering code, guarantees 100% visual parity with desktop Xournal++, and keeps binary size minimal. Can be revisited later only if profiling shows thumbnail throughput bottlenecks.

### F. Fixing Waydroid Only
- **Rejected as primary solution.** Waydroid adds container, graphics, and input-translation overhead on top of a Linux kernel that already runs `xournalpp` natively.

---

## Consequences

### Positive
- **Lowest RAM & fastest UX:** Always-on daemon targets `<15 MB` idle RAM; GUI exits cleanly to `0` UI RAM; GPU-rendered custom Material 3 Expressive UX with zero GC or WebView overhead.
- **Native pen & tablet input on Linux:** Direct host Wayland/X11 `xournalpp` execution with zero translation layers or patching.
- **Full cross-platform hook parity:** Creator device tags and audio VBR/Vorbis tagging work identically on Linux, Flatpak, macOS, and Windows—including for files opened outside Aournal++.
- **Zero Android repo churn:** `xopp-android` stays Android-only, contributing only versioned specs and golden fixtures under `spec/`.
- **Clean security boundary:** Authenticated ephemeral gRPC, single-writer SQLite daemon, fail-closed OS keyring + Argon2id/XChaCha20 vault, and argv-only spawning.

### Trade-offs & Risks
- **Full reimplementation of sync & domain logic:** Higher upfront effort than KMP; mitigated by `xopp-android/spec/` golden test fixtures and scoping v1 to Google Drive + WebDAV/Nextcloud first.
- **Post-close rewrite/re-encode overhead:** Rewriting `.xopp` or re-encoding `.ogg` happens asynchronously after close (with a minor Vorbis→Vorbis generation loss and a configurable size cap for huge `.xopp` files). Upstream Xournal++ PRs could eventually eliminate the need if accepted.
- **External-edit race detection:** Files opened outside Aournal++ rely on quiet-window debouncing and open-fd/lock checks; the daemon must fail safe (defer/skip) if a file is still held open.
- **Thumbnail generation latency:** First-time thumbnails spawn `xournalpp --create-img` (mitigated by bounded concurrency, exact-size rendering, and persistent disk caching).
- **Custom M3 Expressive UI effort:** Rust GPU toolkits do not ship M3 Expressive widgets out of the box, requiring custom components and motion primitives.
- **SMB2/3 crate maturity (v1.1):** Pure-Rust SMB3 crates are less battle-tested than `smbj`; wrapping `libsmbclient` via FFI is the planned fallback.

---

## References
- [Issue #3: Cross-platform Wrapper (Linux desktop)](https://github.com/ilamparithi-in/aournalpp/issues/3)
- [Cloud Synchronization Architecture Specification](../CLOUD_SYNC_SPECIFICATION.md)
- [ADR 0001: Architectural Foundation](0001-architecture-foundation.md)
- [ADR 0013: Modular Cloud Backup and Restore Subsystem](0013-modular-cloud-backup-and-restore-subsystem.md)
- [ADR 0014: Localization and String Resource Architecture](0014-localization-and-string-resource-architecture.md)
- [ADR 0015: Accessibility and TalkBack Semantic Architecture](0015-accessibility-and-talkback-semantic-architecture.md)
- [ADR 0018: Testing Strategy, Testability Architecture, and Code Guidelines](0018-testing-strategy-testability-architecture-and-code-guidelines.md)
- [ADR 0019: Security Hardening and Future Security Architecture](0019-security-hardening-and-future-security-architecture.md)
- [ADR 0023: AAudio Bridge and Xournal++ Audio Recording](0023-aaudio-bridge-and-xournalpp-audio-recording.md)
- [ADR 0025: Reusable Material 3 In-Bounds Motion Primitives](0025-m3-vertical-expand-transitions-and-motion-components.md)
