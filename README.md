<div align="center">

<a href="https://github.com/MeksWo/Equinox/releases/latest">
  <img src="docs/images/banner.png" alt="Equinox Music Banner" width="100%" />
</a>

<br /><br />

<p>
  <a href="https://github.com/MeksWo/Equinox/releases/latest">
    <img src="https://img.shields.io/github/v/release/MeksWo/Equinox?style=flat-square&color=14141A&labelColor=09090D&label=Release" alt="Latest Release" />
  </a>
  <a href="https://github.com/MeksWo/Equinox/releases">
    <img src="https://img.shields.io/github/downloads/MeksWo/Equinox/total?style=flat-square&color=14141A&labelColor=09090D&label=Downloads" alt="Total Downloads" />
  </a>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20%7C%20TV-14141A?style=flat-square&labelColor=09090D&logo=android&logoColor=FAFAFC" alt="Android 8.0+ and Android TV" />
  <a href="https://github.com/MeksWo/Equinox-Desktop">
    <img src="https://img.shields.io/badge/Windows-Equinox%20Desktop%20(Alpha)-14141A?style=flat-square&labelColor=09090D&logo=windows&logoColor=FAFAFC" alt="Equinox Desktop for Windows (Alpha)" />
  </a>
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Kotlin%20MP-14141A?style=flat-square&labelColor=09090D&logo=kotlin&logoColor=FAFAFC" alt="Jetpack Compose & Kotlin Multiplatform" />
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-GPL--3.0-14141A?style=flat-square&labelColor=09090D" alt="GPL-3.0 License" />
  </a>
</p>

<p>
  <a href="#screenshots"><b>Screenshots</b></a> &nbsp;·&nbsp;
  <a href="#features"><b>Features</b></a> &nbsp;·&nbsp;
  <a href="#download"><b>Download</b></a> &nbsp;·&nbsp;
  <a href="https://github.com/MeksWo/Equinox-Desktop"><b>Windows Desktop (Alpha)</b></a> &nbsp;·&nbsp;
  <a href="#automatic-updates"><b>Auto-Updates</b></a> &nbsp;·&nbsp;
  <a href="#architecture"><b>Architecture</b></a> &nbsp;·&nbsp;
  <a href="#building-from-source"><b>Build</b></a> &nbsp;·&nbsp;
  <a href="#open-source-credits--attributions"><b>Credits</b></a>
</p>

</div>

---

## Screenshots

<div align="center">
  <img src="docs/images/showcase.png" alt="Equinox Music Primary Screens: For You, Now Playing, Synced Lyrics, Light Mode" width="100%" />
  <br /><br />
  <img src="docs/images/showcase_more.png" alt="Equinox Music Secondary Screens: Library, Settings, Orbit, Typography" width="100%" />
</div>

---

## Features

| Area | Highlights |
| :--- | :--- |
| **Equinox Design System** | Restrained **Smoked Obsidian Glass** on floating chrome (optional refracting glass on Android 12+), matte obsidian/alabaster feed surfaces, dynamic **Artwork-First** accent extraction with WCAG AA contrast clamping, full Dark & Light parity, and geometric **Eclipse Ring & Horizon** motifs. |
| **Open-Source Type & Icons** | 100% SIL OFL 1.1 typography pairing **Space Grotesk** display headings with **Inter** body text (plus optional `Classic` all-Inter mode), custom stroked Equinox bottom-nav vectors, and Apache-2.0 Material icons throughout. |
| **High-Res & Bit-Perfect Audio** | Local library & folder playback, FLAC/ALAC/DSD decoding (native C++ / FFmpeg), **USB DAC bit-perfect output** (Android 14 mixer attributes, AAudio exclusive, and direct USB driver), parametric/dynamic equalizer, spatial audio, and smart beat-aligned Automix. |
| **YouTube Music Integration** | Browse `For You`, `Explore`, `Library`, and `Search` (`YouTube`, `Library`, `Addons`), sign in with Google directly in-app, import public Spotify playlists, and manage offline downloads to `Music/Equinox/`. |
| **Accurate Synced Lyrics** | Word- and line-synced multi-provider lyrics protected by unified `LyricsMatcher` identity validation (title normalization, live/remix/instrumental parity, multi-script artist overlap, duration & timestamp checks), live translation, and shareable PNG lyric cards. |
| **Equinox Orbit** | Private, on-device weekly, monthly, yearly, and lifetime listening recaps rendered on a `1.68:1` Vinyl Sleeve card with interactive stories and shareable PNG posters. |
| **Smart Data Management** | Separate Wi-Fi and cellular quality ceilings, dedicated **Data-Saver** mode (`~64 kbps`, lean buffer, prefetch & video disabled), and configurable local song caching. |
| **Equi Connect & Ecosystem** | **Equi Connect** automatic same-Wi-Fi discovery (zero QR) with live player mirroring, bidirectional track/playback control, and 1-tap audio output switching with **[Equinox Desktop for Windows (Alpha)](https://github.com/MeksWo/Equinox-Desktop)**; plus Android Auto browsing, Google Cast, 3 home-screen widget formats (`2x2`, `4x2`, compact squircle), and `:tv` Android TV / Google TV support. |

---

## Download

Grab the latest signed APK from **[GitHub Releases](https://github.com/MeksWo/Equinox/releases/latest)**:

| Variant | Target Devices | Direct Download |
| :--- | :--- | :--- |
| **`arm64-v8a`** *(Recommended)* | Most modern 64-bit Android phones | [Download `arm64-v8a`](https://github.com/MeksWo/Equinox/releases/latest/download/Equinox-v1.0.4-arm64-v8a.apk) |
| **`armeabi-v7a`** | Older 32-bit ARM Android phones | [Download `armeabi-v7a`](https://github.com/MeksWo/Equinox/releases/latest/download/Equinox-v1.0.4-armeabi-v7a.apk) |
| **`x86_64`** | Android emulators & x86_64 tablets | [Download `x86_64`](https://github.com/MeksWo/Equinox/releases/latest/download/Equinox-v1.0.4-x86_64.apk) |
| **`universal`** | All Android ABIs in one package | [Download `universal`](https://github.com/MeksWo/Equinox/releases/latest/download/Equinox-v1.0.4-universal.apk) |

> Looking for the PC / Windows version? Visit the dedicated repository: **[Equinox Desktop for Windows (Alpha)](https://github.com/MeksWo/Equinox-Desktop)**.
>
> All official Android releases are signed with the `CN=Equinox` 4096-bit RSA certificate so future updates install directly over existing data. GitHub Releases retains the **5 latest published releases** automatically (older release assets are pruned on publish).

---

## Automatic Updates

Equinox includes a built-in **GitHub Releases Auto-Updater** with zero external servers or tracking:

- **Automatic Notifications**: Periodically checks `MeksWo/Equinox` (`releases/latest`, cached via `ETag` to save data) on startup and in the background via `WorkManager`, posting a single expandable `BigTextStyle` notification per new tag with changelog highlights and APK size (tapping opens the update dialog even on cold start).
- **Manual Control**: Open **Settings -> Software Update** anytime to check manually or toggle automatic update notifications.
- **Both Install Methods Built In**:
  1. **Download & install in app**: Automatically selects your device's ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`, or `universal`), downloads with live progress into private `cache/updates/`, verifies the Equinox APK package, and hands it to Android's installer via `FileProvider`.
  2. **Download via browser**: One tap opens the direct APK download or GitHub Release page in your browser without needing install-unknown-apps permission.

---

## Architecture

```mermaid
flowchart LR
    subgraph UI["Compose Interfaces"]
        APP[":app (Android Phone / Tablet / Auto / Widgets)"]
        TV[":tv (Android TV / Google TV + QR Web Remote)"]
    end

    subgraph KMP["Shared Kotlin Multiplatform"]
        SHAREDUI[":sharedUi (Components, Eclipse Icons, Themes, l10n)"]
        SHARED[":shared (InnerTube, LyricsMatcher, Automix, Stats)"]
    end

    subgraph NATIVE["Native & Services"]
        CPP["C++ / JNI (Bit-Perfect USB, DSD/DST, FFmpeg, ONNX)"]
        UPD["AppUpdateChecker + WorkManager (GitHub Releases)"]
    end

    APP --> SHAREDUI
    TV --> SHAREDUI
    APP --> SHARED
    TV --> SHARED
    APP --> CPP
    APP --> UPD
```

| Module | Description |
| :--- | :--- |
| `:app` | Android phone/tablet app, `PlaybackService`, USB DAC bit-perfect engine, widgets, Android Auto, and GitHub Auto-Updater |
| `:tv` | Android TV / Google TV Leanback interface (see [tv/README.md](tv/README.md)) |
| `:shared` | Shared Kotlin data layer, InnerTube integration, `LyricsMatcher`, audio feature extraction, and Automix planner |
| `:sharedUi` | Shared Compose UI components, custom Equinox vector icons, design tokens, and multi-locale resources |

---

## Building from Source

<details>
<summary><b>Click to expand build, test, and signing instructions</b></summary>

<br />

Requires **JDK 21** and an Android SDK (configured via `local.properties` or `ANDROID_HOME`).

```bash
# Run unit tests across shared, sharedUi, and app
./gradlew :shared:jvmTest :sharedUi:jvmTest :app:testProdDebugUnitTest

# Build signed/unsigned Android phone release APKs (per-ABI + universal)
./gradlew :app:assembleProdRelease

# Build Android TV debug APK
./gradlew :tv:assembleProdDebug
```

### Release Signing & Optional Credentials

- Copy `keystore.properties.example` to `keystore.properties` and point it to your release keystore (`.jks` / `.p12`). Without `keystore.properties`, release builds complete unsigned.
- Never commit `keystore.properties`, `*.jks`, `*.keystore`, `*.p12`, or `local.properties` (all are ignored in `.gitignore`).
- Optional Last.fm scrobbling credentials (`LASTFM_API_KEY`, `LASTFM_SECRET`) can be supplied through `local.properties` or environment variables.

</details>

---

## Open-Source Credits & Attributions

Equinox builds upon the work of the open-source audio and Android communities (all upstream copyright and license headers are preserved in source):

- **Upstream Foundation**: Originally forked from the GPL-3.0 BitChord lineage and substantially redesigned with an independent Equinox UI, Eclipse design system, Apache-2.0 / custom vector icons, SIL OFL typography, unified `LyricsMatcher`, built-in GitHub Release updater, and a dedicated `CN=Equinox` signing identity.
- **[Mornye](https://github.com/mornyeapp/Mornye)** (GPL-3.0): USB DAC direct-transport and bit-perfect PCM logic references.
- **[Orchard](https://github.com/SFG5453/Orchard)** (GPL-3.0): Beat/vocal analysis and smart Automix transition modeling.
- **[Convx](https://github.com/cosmictaserdev-creator/Convx)** (GPL-3.0): Spring overscroll foundation (`EquinoxOverscroll.kt`).
- **[Kyant0/backdrop](https://github.com/Kyant0/backdrop)** (Apache-2.0): Backdrop blur and shader pipeline (`ui/components/backdrop`).
- **[compose-floating-tab-bar](https://github.com/elyesmansour/compose-floating-tab-bar)**: Floating navigation bar layout primitives.
- **[dsd-nexus / libdst](https://github.com/wichers/dsd-nexus)** & **FFmpeg / Oboe**: Native DSD/DST and audio decoding/output.
- **[NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor)** & **[InnerTubeX](https://github.com/MetrolistGroup/innertubex)**: Stream extraction utilities.
- **Typography & Icons**: **Space Grotesk**, **Inter**, and **Vazirmatn** (SIL Open Font License 1.1); **Material Icons** (Apache-2.0) and custom Equinox vector icons.

---

## License

Equinox is free software licensed under the **[GNU General Public License v3.0](LICENSE)**.
