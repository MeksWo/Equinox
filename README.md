# Equinox Music

Equinox is an open-source, high-fidelity music player for **Android** and **Android TV / Google TV**, built with Jetpack Compose and Kotlin Multiplatform. Its visual identity pairs **Smoked Obsidian Glass** chrome, dynamic **Artwork-First** accent tinting, geometric **Eclipse Ring & Horizon** motifs, custom stroked navigation icons, and **Space Grotesk + Inter** typography (SIL OFL).

## Download

Prebuilt signed APKs are published on **[GitHub Releases](https://github.com/MeksWo/Equinox/releases/latest)**:

- `Equinox-vX.Y.Z-arm64-v8a.apk`: Recommended for most modern Android phones (64-bit ARM).
- `Equinox-vX.Y.Z-armeabi-v7a.apk`: Older 32-bit ARM Android devices.
- `Equinox-vX.Y.Z-x86_64.apk`: Android emulators and x86_64 tablets/Chromebooks.
- `Equinox-vX.Y.Z-universal.apk`: Single APK containing all ABIs.

## Highlights

- **Equinox Design System**: Architectural squircle chrome (`7dp` to `20dp`), restrained Smoked Obsidian Glass on floating bars (with optional refracting shader on Android 12+), matte feed surfaces, full Dark & Light parity, and live color extraction from the active track.
- **YouTube Music Integration**: Browse For You, Explore, Library, Search (`YouTube`, `Library`, `Addons`), playlists, and Google account sign-in directly inside the app.
- **High-Resolution & Lossless Audio**: Local library playback, FLAC/ALAC/DSD decoding (native C++ / FFmpeg), USB DAC bit-perfect output (Android 14 mixer attributes, AAudio exclusive, and direct USB driver), custom parametric/dynamic equalizer, and spatial audio.
- **Accurate Synced Lyrics & Translation**: Word- and line-synced lyrics across multiple providers backed by unified `LyricsMatcher` identity validation (normalized titles, recording-variant parity, multi-script artist checks, duration checks), live translation, and shareable PNG lyric cards.
- **Equinox Orbit (Listening Recap)**: Private, on-device weekly, monthly, yearly, and lifetime listening summaries presented on an editorial Vinyl Sleeve card with shareable stories and PNG posters.
- **Smart Data Management**: Separate Wi-Fi and mobile-data streaming quality ceilings (including Data-Saver), offline downloads to `Music/Equinox/`, and configurable song caching.
- **Android Auto, Cast, Widgets & Android TV**: Home-screen widgets (square, wide, and compact squircle), Google Cast support, Android Auto browsing, and a dedicated remote-first `:tv` build with browser-based QR sign-in and remote control.

## Project Modules

| Module | Description |
| --- | --- |
| `:app` | Android phone/tablet client, playback service, USB DAC bit-perfect engine, widgets, and Android Auto |
| `:tv` | Android TV / Google TV Leanback interface (see [tv/README.md](tv/README.md)) |
| `:shared` | Shared Kotlin data, InnerTube integration, lyrics matching, audio analysis, and Automix planner |
| `:sharedUi` | Shared Compose UI components, icons, themes, and localized resources |

## Building

Requires **JDK 21** and Android SDK (configured in `local.properties` or via `ANDROID_HOME`).

```bash
# Run unit tests
./gradlew :shared:jvmTest :sharedUi:jvmTest :app:testProdDebugUnitTest

# Build Android phone release APKs (per-ABI + universal)
./gradlew :app:assembleProdRelease

# Build Android TV debug APK
./gradlew :tv:assembleProdDebug
```

### Release Signing & Optional Keys

- Copy `keystore.properties.example` to `keystore.properties` and point it to your release keystore (`.jks` / `.p12`). Without `keystore.properties`, release builds complete unsigned.
- Never commit `keystore.properties`, `*.jks`, `*.keystore`, `*.p12`, or `local.properties` (all are ignored by `.gitignore`).
- Optional Last.fm scrobbling credentials (`LASTFM_API_KEY`, `LASTFM_SECRET`) can be supplied via `local.properties` or environment variables.

## Open-Source Credits & Attributions

Equinox stands on the work of the open-source audio and Android communities (all upstream license headers are preserved in source):

- **Upstream Foundation**: Originally forked from the GPL-3.0 BitChord lineage and substantially redesigned with an independent Equinox UI, Eclipse design system, Apache-2.0 / custom icons, SIL OFL typography, hardened lyrics matching, and new release signing identity.
- **[Mornye](https://github.com/mornyeapp/Mornye)** (GPL-3.0): USB DAC direct-transport and bit-perfect PCM logic references.
- **[Orchard](https://github.com/SFG5453/Orchard)** (GPL-3.0): Beat/vocal analysis and smart Automix transition modeling.
- **[Convx](https://github.com/cosmictaserdev-creator/Convx)** (GPL-3.0): Spring overscroll foundation (`EquinoxOverscroll.kt`).
- **[Kyant0/backdrop](https://github.com/Kyant0/backdrop)** (Apache-2.0): Backdrop blur and shader pipeline (`ui/components/backdrop`).
- **[compose-floating-tab-bar](https://github.com/elyesmansour/compose-floating-tab-bar)**: Floating navigation bar layout primitives.
- **[dsd-nexus / libdst](https://github.com/wichers/dsd-nexus)** & **FFmpeg / Oboe**: Native DSD/DST and audio decoding/output.
- **[NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor)** & **[InnerTubeX](https://github.com/MetrolistGroup/innertubex)**: Stream extraction utilities.
- **Typography & Icons**: **Space Grotesk**, **Inter**, and **Vazirmatn** (SIL Open Font License 1.1); **Material Icons** (Apache-2.0) and custom Equinox vector icons.

## License

Equinox is licensed under the [GNU General Public License v3.0](LICENSE).
