# Changelog - Equinox Music

All notable changes, bug fixes, and feature additions to Equinox are documented here.
Every release increments `equinoxVersionCode` and `equinoxVersionName` in `build.gradle.kts`, updates this changelog, and publishes signed APKs to GitHub Releases.

## [v1.0.0] - 2026-12-08
### Initial Public Release
- **Equinox Visual Identity (`DESIGN.md`)**:
  - **Smoked Obsidian Glass** floating chrome (restrained optional refracting glass on Android 12+), matte obsidian/alabaster feed surfaces, and full Dark & Light theme parity.
  - **Artwork-First Dynamic Accent**: live color extraction from the active track with WCAG AA contrast clamping (`MONOCHROME` default, plus `Midnight`, `Emerald`, `Amber`, `Neon`, and `Crimson` themes).
  - **Eclipse Ring & Horizon Motif**: consistent geometric details across Home & Settings headers, `EclipsePlayButton` disc, `ThinSlider` playhead ring, active Queue playing indicator, bottom-nav `Eclipse Arc`, and home-screen widgets.
  - **100% Open-Source Typography & Icons**: SIL OFL 1.1 **Space Grotesk** display headings paired with **Inter** body text (plus optional `Classic` all-Inter mode), custom geometric stroked Equinox bottom-nav icons, and Apache-2.0 Material icons across Settings, menus, and controls.
- **Playback, High-Res Audio & Smart Data**:
  - YouTube Music browsing (`For You`, `Explore`, `Library`, `Search` across `YouTube`, `Library`, and `Addons`), Google sign-in, and playlist management/import.
  - Local library & folder playback, FLAC/ALAC/DSD decoding (native C++ / FFmpeg), USB DAC bit-perfect output (Android 14 mixer attributes, AAudio exclusive, direct USB driver), parametric/dynamic equalizer, spatial audio, and smart Automix transitions.
  - Independent Wi-Fi and mobile-data streaming quality ceilings, Data-Saver mode (`~64 kbps`, lean buffer, no prefetch), offline downloads to `Music/Equinox/`, and configurable song caching.
- **Accurate Synced Lyrics & Sharing**:
  - Multi-provider word- and line-synced lyrics backed by unified `LyricsMatcher` identity validation (normalized titles, recording-variant parity, multi-script artist overlap, duration and timestamp sanity checks), live translation, and shareable PNG lyric cards.
- **Equinox Orbit (On-Device Listening Recap)**:
  - Private weekly, monthly, yearly, and lifetime listening summaries presented on an editorial `1.68:1` Vinyl Sleeve card with interactive stories and shareable PNG posters.
- **Built-In GitHub Auto-Updater**:
  - Automatic startup & periodic `WorkManager` checks against `MeksWo/Equinox` GitHub Releases (`ETag`-cached) with one-shot notifications per release tag, plus manual **Settings -> Software Update** check and toggle.
  - Supports **both** install modes inside the Equinox Update Dialog: **Option A** (in-app ABI-matched APK download with progress bar, package verification, and `FileProvider` install) and **Option B** (direct browser / GitHub Release download).
- **Ecosystem**:
  - Android Auto browsing, Google Cast support, 3 home-screen widget formats (`2x2`, `4x2`, compact squircle), and a dedicated `:tv` Android TV / Google TV module with browser-based QR sign-in and remote control.
- **Release Signing**:
  - Signed with the dedicated 4096-bit RSA **`CN=Equinox`** release certificate across `arm64-v8a`, `armeabi-v7a`, `x86_64`, and `universal` APKs.
