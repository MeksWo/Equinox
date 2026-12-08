# DESIGN.md (Equinox Music)

## Design Read
Reading this as: Native Android music player (Equinox) for daily listeners who want audiophile control without clutter, in an Artwork-First Smoked Obsidian and Eclipse Motif visual language, dial `ENERGY 2 / RHYTHM 2 / MOTION 2`.

- **Dial:** `ENERGY 2 / RHYTHM 2 / MOTION 2`
- **Brand Essence:** Astronomical equilibrium between shadow and light, aligned with the Obsidian & Liquid Platinum X-Vinyl emblem. Music artwork supplies the color; Equinox supplies calm obsidian structure and precision Eclipse geometry.

---

## Color System (R-01, R-21, R-25, R-29)
- **Dark Theme (Primary, Listening-First):**
  - Ground: `#000000` (pure OLED obsidian)
  - Elevated Surface: `#121216` (matte obsidian card)
  - Secondary Surface: `#1E1E24`
  - Primary Ink: `#FAFAFC`
  - Secondary Ink: `#9A9AA3` (WCAG AA compliant on `#000000` and `#121216`)
  - Hairline Divider: `#2E2E36`
- **Light Theme (Full Parity, R-34):**
  - Ground: `#F6F6F9` (cool alabaster)
  - Elevated Surface: `#FFFFFF`
  - Secondary Surface: `#EBEBF0`
  - Primary Ink: `#0A0A0D`
  - Secondary Ink: `#63636B`
  - Hairline Divider: `#DADAE0`
- **One Deliberate Accent (Artwork-First):**
  - When a track is active on the default Equinox (`MONOCHROME`) theme, `MaterialTheme.colorScheme.primary` dynamically adopts `ArtworkPalette.accent` extracted from the current track's cover art.
  - Contrast clamp: dark theme lightness `0.62..0.78`, light theme lightness `0.30..0.44` (ensuring >= 4.5:1 text/icon legibility); grayscale sleeves stay neutral silver/white without artificial hue tinting.
  - Accent dose: reserved strictly for focal moments (active tab Eclipse arc, MiniPlayer progress & Eclipse node, currently playing row & Eclipse indicator, Home Eclipse Horizon). Never flooded across card backgrounds or static chrome.
- **Forbidden:** Unmotivated neon purple-pink-blue cycling gradients (`WelcomeMeshPalettes` replaced with matte obsidian + Eclipse geometry).

---

## Surface & Glass Restraint (R-10, R-12, R-13)
- **Smoked Obsidian Glass (Dialed-Back Refracting Glass):**
  - Preserves floating chrome ergonomics without loud glass-bubble distortion.
  - Optical settings: `chromaticAberration = false`, `depthEffect = false`, `vibrancy = 0.45`, `lensHeight = 0.16`, `lensAmount = 0.14`, `blurRadius = 14dp`, `surfaceOpacityDark = 0.72`, `surfaceOpacityLight = 0.80`.
  - Specular rims kept whisper-subtle (`0.6dp` at `<= 0.14` alpha dark / `0.35` alpha light).
- **Dose Cap:** Translucent frost is restricted strictly to the floating navigation/mini-player chrome and top-bar floating pills. Feed cards, banners, lists, and settings groups stay matte and grounded.

---

## Shape & Radius Scale (R-11)
- `9dp..10dp`: Track row thumbnails (`50dp` square or `16:9` video), Settings icon badges (`32dp`), dynamic toggle switch tracks (`54x28dp`), active segmented tab pill
- `12dp`: Active Now Playing bottom utility tiles, emphasized alert dialog buttons, compact Home `SignInBanner` CTA, USB DAC volume HUD
- `14dp`: Floating top-bar controls (`Back`, `Profile`, `History`, `Detail` actions), Onboarding Sign-In buttons, search fields, segmented control tracks, `DetailScreen` action buttons, Mood tiles, Explore duotone sleeves, Music Video player frame, active Bottom Nav slot
- `16dp`: Top Picks hero cards, Sign-In matte obsidian banner, Settings group cards, docked `MiniPlayer` squircle, Now Playing queue mode bar, `DetailScreen` album sleeve
- `18dp`: Orbit Vinyl Sleeve cards (`1.68:1` ratio), context menus, alert dialogs
- `20dp`: Floating Bottom Navigation architectural squircle (`GlassNavBar` and `FloatingBottomBar`) and standalone Search tile
- `50%`: `EclipsePlayButton` disc (`78dp`) and `Eclipse` playhead rings only

## Iconography & Open-Source Licensing (R-04)
- **Bottom Navigation:** Custom stroked geometric Equinox vectors (`Home` with Eclipse aperture window, `TabExplore` compass orbit, `TabLibrary` staggered vinyl jacket, `TabSearch` aperture magnifier).
- **Settings, Controls & Share:** 100% Apache-2.0 `Icons.Rounded` / `Icons.Outlined` (`Jetpack_SF_Symbols` removed; universal `Icons.Rounded.Share` replaces `IosShare`).

---

## Signature Identity Motif: The Eclipse Ring (R-04, R-20, R-30)
One specific geometric motif, never stacked with glow or endless pulsing loops:
1. **Home Eclipse Horizon:** A `6dp` hollow Eclipse Ring anchored to a hairline horizontal rule fading smoothly to the right below the Home title, tinted with the active artwork accent.
2. **Eclipse Playing Indicator:** A dark circular plate ringed by a crisp `1.2dp` artwork-accented Eclipse Ring containing 3 micro-bars that animate only while audio is actively playing.
3. **Now Playing Eclipse Playhead & Transport Disc:** `ThinSlider` preserves frictionless gesture scrubbing while keeping a precision hollow Eclipse Ring node visible even at `0:00`, expanding smoothly while dragging. The central Play/Pause control is framed in a `78dp` smoked obsidian `EclipsePlayButton` disc ringed by a dual astronomical orbit (`1.6dp` primary ring + `0.8dp` outer halo).
4. **Bottom Navigation Architectural Squircle & MiniPlayer Node:** Floating navigation uses a `20dp` squircle with a calm `14dp` active slot wash (zero chromatic aberration on drag) and an `18dp x 2.5dp` artwork-accented Eclipse arc beneath the label; `MiniPlayer` uses a `16dp` squircle whose `MiniPlayerProgressBar` finishes in a crisp hollow Eclipse node.
5. **Vinyl Sleeve Orbit Card & Geometric Watermarks:** Library Orbit cards replace the wallet credit-card format with an editorial matte record sleeve (`1.68:1`) featuring an etched obsidian vinyl record emerging from the right edge (concentric grooves + accented center Eclipse ring) and an Eclipse Horizon divider. Matte cards (Sign-In Banner, Onboarding, Explore duotone sleeves, Local Folder cards) carry faint, static geometric Eclipse arcs (`alpha <= 0.14`).

---

## Typography & Motion (R-06, R-19)
- **Typeface:** 100% open-source SIL OFL 1.1 typography. Architectural **Space Grotesk** (`displayLarge` `33sp W700 -0.6sp`, `headlineLarge` `29sp W700 -0.5sp`, `headlineMedium` `21sp W700 -0.3sp`, `titleLarge` `19sp W600 -0.2sp`) paired with **Inter** (`400..800`) for dense track rows, metadata, widgets, share posters, Android TV, and clean multi-script legibility, alongside the Gothic spear-pointed `EQUINOX` wordmark (`800:479`). Users can opt into `Classic` all-Inter weights in Settings (proprietary SF Pro, Google Sans, and Minecraft fonts removed).
- **Motion (`MOTION 2`):** State-driven transitions only (tab indicator spring, artwork accent crossfade, scrubber drag expansion, audio playing bars while playing). Continuous idle loops on static cards (`SignInBanner`, `ServiceCard`) are removed.

---

## Purpose Reasons Log (R-31)
- **Why Smoked Obsidian + Artwork Accent:** Music artwork is colorful by nature; neutral obsidian framing lets every album define the mood without clashing with fixed brand neon.
- **Why Eclipse Ring Motif:** Directly echoes the `EQUINOX` X-Vinyl monogram's eclipse circle, replacing copied Apple Music/BitChord visual signatures with an original, minimal language.
- **Why Dialed-Back Glass:** Keeps the spatial clarity and thumb ergonomics of floating navigation while removing visual distortion and glossy distraction.
