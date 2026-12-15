# Changelog - Equinox Music

All notable changes, bug fixes, and feature additions to Equinox are documented here.
Every release increments `equinoxVersionCode` and `equinoxVersionName` in `build.gradle.kts`, updates this changelog, and publishes signed APKs to GitHub Releases. GitHub Releases automatically retains only the 5 newest published releases via `.github/workflows/prune-releases.yml`.

## [v1.0.4] - 2026-12-15
### Spotify-Style Equi Connect (Live Sync, Remote Control & 1-Tap Output Switch)
- **Live Main-Player Mirroring**: When Equinox Desktop (Windows) or another Equinox device plays on the same Wi-Fi, the Android MiniPlayer, Now Playing screen, synced lyrics, queue, and dynamic artwork accent automatically mirror the active song and live progress.
- **Free Cross-Device Control**: Tap Play/Pause, Next, Previous, Seek, Shuffle, Repeat, Volume, or pick any song, album, playlist, or search result on Android to immediately control playback on your PC (and vice versa).
- **1-Tap Audio Output Switching**: Added a live `Listening on <Device>` bar above the MiniPlayer and redesigned the **Connect to a device** picker (plus integrated Equi Connect directly into the Now Playing Audio Output / Cast picker) to move audio between Phone and PC at the exact millisecond.
- **Resilient Local Discovery**: Upgraded the LAN sync engine with IPv4 multicast, continuous bidirectional heartbeat sync with command mailbox delivery (works even behind NAT/emulators and strict routers), saved host auto-reconnect, and a collapsible manual IP fallback while keeping `usesCleartextTraffic="false"`.

## [v1.0.3] - 2026-12-15
### Equi Connect (Device Remote, Handoff & Jam) + Desktop Companion Link
- **Equi Connect (Same Wi-Fi Auto-Discovery, Zero QR)**:
  - Automatically discovers Equinox Desktop (Windows) and other Equinox Android devices on the same Wi-Fi network using UDP beacons and a private-LAN TCP control server (while keeping `usesCleartextTraffic="false"` for all internet traffic).
  - Control Play/Pause, Next, Previous, and Volume on your laptop directly from your phone (and control your phone from your laptop) in real time.
  - **1-Tap Playback Handoff**: Tap **Play on Laptop** or **Continue Here** to move the active track, queue, and exact millisecond position seamlessly between Android and Windows.
  - **Equi Connect Music Jam**: Join active Music Jam rooms (`EQX-XXXX`) straight from the Equi Connect sheet in Settings.
- **Equinox Desktop Companion**:
  - Added a direct **Equinox for Windows (Alpha)** shortcut inside Settings and the Equi Connect sheet linking to the dedicated [MeksWo/Equinox-Desktop](https://github.com/MeksWo/Equinox-Desktop) repository.

## [v1.0.2] - 2026-12-08
### Rich Update Notifications, Release Retention & Reliability Fixes
- **Rich Changelog Notifications (`BigTextStyle`)**: Status-bar update notifications now display the new version title (`Equinox vX.Y.Z`), matched APK size in the subtext, a concise lead-change preview when collapsed, and a clean multi-bullet changelog summary when expanded (skipping boilerplate APK tables and raw compare URLs).
- **Cleaner In-App Update Notes**: Reused the shared markdown cleaner in `UpdateDialog` so bullets render with `•`, markdown links strip to readable labels, and redundant APK architecture tables stay out of the scrollable dialog card.
- **Cold-Start Notification Tap Fix**: Added `AppUpdateChecker.consumeIntent(intent)` in `MainActivity.onCreate` so tapping an update notification when Equinox is completely closed opens the update dialog immediately.
- **Accurate Notification Tracking**: `postUpdateNotification` now returns whether Android actually posted the notification before saving `last_notified_version`, ensuring users who grant `POST_NOTIFICATIONS` later still get notified.
- **Automatic 5-Release Retention**: Added `.github/workflows/prune-releases.yml` to automatically keep only the 5 newest published GitHub Releases and delete older release entries/APK assets whenever a new release is published.
- **Copy Consistency**: Replaced remaining em dashes in `listen_together_away` (`sharedUi` EN/ID/IN) and user-facing addon/module validation messages (`AddonSource`, `ModuleSource`).

## [v1.0.1] - 2026-12-08
### Localization, UI & Release Polish
- **Indonesian Localization Encoding Fix**: Repaired 30 double-encoded CP1252 UTF-8 mojibake strings across both `values-id` and `values-in` (60 lines total: smart quotes, ellipses, `×` widget size labels, `↓` downgrade indicators, and punctuation), and localized 4 remaining English fallback strings (`settings_search_empty`, `paxsenix_api_key_configured`, `paxsenix_api_key_missing`, `personal_phone`).
- **Settings Row Polish**: Shortened `advanced_options` from `Advanced & experimental options` to `Advanced` in English (`values/strings.xml`) so the label no longer truncates with an ellipsis on 1080p screens.
- **Copy Consistency**: Replaced em dashes across English and Indonesian UI strings (`values`, `values-id`, `values-in`) with clean colons, commas, semicolons, and periods.
- **GitHub Visuals & Download Links**: Updated `README.md` direct APK links to `v1.0.1` and refreshed `docs/images/banner.png` to show a timeless `Open Source` chip while the live release badge displays the latest tag automatically.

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
