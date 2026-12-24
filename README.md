<a id="readme-top"></a>

<!-- PROJECT SHIELDS -->
[![Forks][forks-shield]][forks-url]
[![Stargazers][stars-shield]][stars-url]
[![Issues][issues-shield]][issues-url]
[![project_license][license-shield]][license-url]
[![CI Build][ci-shield]][ci-url]

<!-- PROJECT LOGO -->
<br />
<div align="center">
  <a href="https://github.com/ilamparithi-in/aournalpp">
    <img src=".github/assets/logo.png" alt="Logo" width="96" height="96">
  </a>

  <h1 align="center">Aournal++</h1>

  <p align="center">
    Android host and companion UI for <a href="https://xournalpp.github.io/">Xournal++</a>, embedding Termux-X11 and a self-contained Linux userland.
    <br />
    <a href="https://github.com/ilamparithi-in/aournalpp/issues/new?labels=bug&template=bug_report.md">Report Bug</a>
    &middot;
    <a href="https://github.com/ilamparithi-in/aournalpp/issues/new?labels=enhancement&template=feature_request.md">Request Feature</a>
  </p>
</div>

<!-- TABLE OF CONTENTS -->
<details>
  <summary>Table of Contents</summary>
  <ol>
    <li>
      <a href="#about-the-project">About The Project</a>
      <ul>
        <li><a href="#built-with">Built with</a></li>
      </ul>
    </li>
    <li><a href="#features">Features</a></li>
    <li>
      <a href="#building">Building</a>
      <ul>
        <li><a href="#prerequisites">Prerequisites</a></li>
        <li><a href="#clone">Clone</a></li>
        <li><a href="#compile">Compile</a></li>
      </ul>
    </li>
    <li><a href="#licensing">Licensing</a></li>
    <li><a href="#discuss">Discuss</a></li>
    <li><a href="#donate">Donate</a></li>
  </ol>
</details>

<!-- ABOUT THE PROJECT -->
## About the Project

![Aournal++ Document Hub](.github/assets/hub_screen.png)

Aournal++ runs upstream [Xournal++](https://xournalpp.github.io/) directly on Android tablets without root, chroot scripts, or an external Termux installation.

The APK bundles a compiled Termux-X11 display server (`libXlorie.so`) and a compressed Linux rootfs (`bootstrap.tar.xz`) unpacked into private app storage at runtime. A Kotlin / Jetpack Compose companion handles document indexing, stylus/display configuration, autosave recovery, and cloud synchronization.

To keep rendering and UI concerns isolated, the app splits into two Android processes:
- `:main` - Document Hub, file browser, Room index database, settings, and background sync workers.
- `:canvas` - Dedicated X11 surface hosting `libXlorie.so`, Openbox, and Xournal++.

### Built with

[![Kotlin][Kotlin.js]][Kotlin-url]
[![Jetpack Compose][Compose.js]][Compose-url]
[![Android][Android.js]][Android-url]
[![Termux-X11][Termux.js]][Termux-url]
[![C++][Cpp.js]][Cpp-url]
[![Material 3][Material3.js]][Material3-url]
[![Gradle][Gradle.js]][Gradle-url]

<p align="right">(<a href="#readme-top">back to top</a>)</p>

<!-- FEATURES -->
## Features

### Document Hub
- **Recent Notes**: Collage and grid layouts with `.xopp`, `.xoj`, and `.pdf` type filters, thumbnail previews, and modification timestamps.
- **Session Resume**: One-tap resume card for the last opened document.
- **Note Creation & Import**: Create blank `.xopp` notebooks from naming patterns or import PDFs directly into the sandboxed notes directory.

---

### Xournal++ Canvas
- Configurable GTK themes (Adwaita Light / Dark), canvas backdrops, and interface scaling.
- Finger-as-stylus input routing for drawing without an active pen.

![Xournal++ Active Canvas](.github/assets/canvas_screen.png)

---

### Stylus & Input Routing
- Carried over all Termux:X11 preferences.
- **Finger-as-Stylus**: Toolbar toggle to switch finger input between drawing and pan/zoom navigation, with automatic disable on physical stylus hover.

![Stylus & Input Settings](.github/assets/stylus_screen.png)

---

### Files & Folder Organization
- **Folder Customization**: Assign custom icons and colors to notebook directories.
- **Search & Filtering**: Full-text search across notes and folders with format filter chips (`.xopp`, `.xoj`, `.pdf`).
- **File Actions**: Rename, move, export to PDF, trash/restore, and share documents.

![Files & Folders Hub](.github/assets/files_screen.png)

---

### Cloud Backup & Sync
- **Providers**: Nextcloud, Google Drive, generic WebDAV, FTP, SMB, and local directory targets.
- **Mapping Sets**: Reusable folder-to-remote sync mapping templates shared across configured services.
- **Transfer Queue**: Live queue view tracking in-progress, queued, and completed uploads/downloads.
- **Scheduling & Conflict Handling**: Periodic background sync or manual triggers, resolving conflicts using file modification timestamps.

![Cloud Sync & Backup Engine](.github/assets/cloud_screen.png)

---

### Display & Keyboard Calibration
- **Safe Area Insets**: Per-edge margin calibration (`L`/`T`/`R`/`B`) to prevent clipping around camera cutouts, rounded corners, and system bars.

![Safe Area Calibration on Lenovo Idea Tab Pro](.github/assets/settings_screen.png)

<p align="right">(<a href="#readme-top">back to top</a>)</p>

<!-- BUILDING -->
## Building

### Prerequisites

- **JDK 17** (e.g., OpenJDK 17)
- **Android SDK** (Compile SDK `36`, Target SDK `36`, Min SDK `26`)
- **Android NDK** (`r27d` / `27.3.13750724`)
- **CMake** (`3.22.1+`)
- **Host Tools**: `python3`, `bison`, `patch`, `make`, and `gcc` / `build-essential`

On Debian/Ubuntu:
```bash
sudo apt update
sudo apt install -y openjdk-17-jdk python3 bison patch cmake build-essential
```

### Clone

Aournal++ tracks `termux-x11` and native dependencies (`pixman`, `libxkbfile`, `libepoxy`, etc.) as recursive Git submodules. Always clone recursively:

```bash
git clone --recurse-submodules https://github.com/ilamparithi-in/aournalpp.git
cd aournalpp
```

If already cloned without submodules:
```bash
git submodule update --init --recursive
```

### Compile

Build and install the ARM64 debug APK (standard for Android tablets and phones):
```bash
./gradlew assembleArm64Debug

# Install directly to connected device(s) over ADB (auto-detects ARM64 / x86_64 per device)
./gradlew :app:installDebug
```

Build for x86_64 emulators or tablets:
```bash
./gradlew assembleX86_64Debug
```

> [!TIP]
> For advanced build topics, automated patch synchronization, and bootstrap rootfs packaging, check out the comprehensive **[Building Guide](BUILDING.md)**.

<p align="right">(<a href="#readme-top">back to top</a>)</p>

<!-- LICENSING -->
## Licensing

Aournal++ is an independent open-source project and is not affiliated with upstream Xournal++. It is licensed under the [GNU General Public License v3.0 (GPL-3.0)](LICENSE). Submodules and bundled third-party components retain their respective licenses.

<p align="right">(<a href="#readme-top">back to top</a>)</p>

<!-- CONTACT & COMMUNITY -->
## Discuss

- [GitHub Discussions](https://github.com/ilamparithi-in/aournalpp/discussions)
- [Issue Tracker](https://github.com/ilamparithi-in/aournalpp/issues)

## Donate

Like my work? Consider buying me a Biriyani! [Donate](https://pseudosmp.github.io/donate)

<p align="right">(<a href="#readme-top">back to top</a>)</p>

<!-- MARKDOWN LINKS & IMAGES -->
[forks-shield]: https://img.shields.io/github/forks/ilamparithi-in/aournalpp.svg?style=for-the-badge
[forks-url]: https://github.com/ilamparithi-in/aournalpp/network/members
[stars-shield]: https://img.shields.io/github/stars/ilamparithi-in/aournalpp.svg?style=for-the-badge
[stars-url]: https://github.com/ilamparithi-in/aournalpp/stargazers
[issues-shield]: https://img.shields.io/github/issues/ilamparithi-in/aournalpp.svg?style=for-the-badge
[issues-url]: https://github.com/ilamparithi-in/aournalpp/issues
[license-shield]: https://img.shields.io/github/license/ilamparithi-in/aournalpp.svg?style=for-the-badge
[license-url]: https://github.com/ilamparithi-in/aournalpp/blob/main/LICENSE
[ci-shield]: https://img.shields.io/github/actions/workflow/status/ilamparithi-in/aournalpp/debug.yml?style=for-the-badge
[ci-url]: https://github.com/ilamparithi-in/aournalpp/actions/workflows/debug.yml

<!-- Technology Badges -->
[Kotlin.js]: https://img.shields.io/badge/Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white
[Kotlin-url]: https://kotlinlang.org/
[Compose.js]: https://img.shields.io/badge/Jetpack%20Compose-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white
[Compose-url]: https://developer.android.com/jetpack/compose
[Android.js]: https://img.shields.io/badge/Android-34A853?style=for-the-badge&logo=android&logoColor=white
[Android-url]: https://developer.android.com/
[Termux.js]: https://img.shields.io/badge/Termux--X11-000000?style=for-the-badge&logo=termux&logoColor=white
[Termux-url]: https://github.com/termux/termux-x11
[Cpp.js]: https://img.shields.io/badge/C%2B%2B-00599C?style=for-the-badge&logo=c%2B%2B&logoColor=white
[Cpp-url]: https://isocpp.org/
[Material3.js]: https://img.shields.io/badge/Material%20Design%203-757575?style=for-the-badge&logo=materialdesign&logoColor=white
[Material3-url]: https://m3.material.io/
[Gradle.js]: https://img.shields.io/badge/Gradle-02303A?style=for-the-badge&logo=gradle&logoColor=white
[Gradle-url]: https://gradle.org/
