# CleanYourTV v8.4.1 — Quick Settings & Performance Release Notes

**Release Name:** CleanYourTV v8.4.1 (1080p & 4K Editions)  
**Version:** `8.4.1` (`versionCode 86`)  
**Package ID:** `com.gathin.tvhome` (both editions — in-place upgrade compatible with `v8.2` – `v8.4.0`)  
**Minimum SDK:** Android 8.0 Oreo (`minSdk 26`), Target SDK `34`  
**Signing Certificate SHA-256:** `fe9ddd8525d00a2d8dee7381845bc761e8923b9b3cacf93d85153f320f00c6f0` *(preserved)*

### Edition Artifacts (`assembleRelease` builds both automatically)
| Edition | APK | Size | Verified SHA-256 | Tuning Highlights |
| --- | --- | --- | --- | --- |
| **1080p Full HD** | `CleanYourTV-v8.4.1-1080p.apk` | `788,049 B` (`769.58 KiB`) | `4EC97BABE9434CE4D16C012B7251F853686644AB1B2538057984555E742F6FF8` | `1920x1080` baseline `SOF0` wallpaper, `RGB_565` RAM optimization, `1920x1080` wallpaper / `440x248` tile / `160px` icon bounds, `5` columns |
| **4K Ultra HD** | `CleanYourTV-v8.4.1-4k.apk` | `857,681 B` (`837.58 KiB`) | `E80DBCB046D590BDDD904B8A94D08567EDB50A1B1109FD4FE4CD1703D0F57935` | `3840x2160` baseline `SOF0` wallpaper, direct `HARDWARE` / 32-bit `ARGB_8888` opaque wallpapers & banners (`tile_downscale_rgb565=false`), `3840x2160` / `880x496` tile / `320px` icon bounds, `5` columns |

---

## What Changed in v8.4.1

### 1. Quick Settings — 8 New Optional ON/OFF Switches (`QuickToggle.java`, `QuickSettingsActivity.java`, `QuickSettingsPrefs.java`)
- Integrated `feature/quick-toggles` onto the hardened `v8.4.0` baseline while preserving every security, migration, and performance fix.
- All **18 optional controls** (10 default tiles + 8 new optional switches opt-in inside **Edit Controls**) are supported cleanly without changing existing user layouts by default:
  - **Interface Sounds** (`ui_focus_sounds`)
  - **Always Show App Names** (`always_show_names`)
  - **Greeting** (`show_greeting`)
  - **Wallpaper Captions** (`wallpaper_captions`)
  - **Dock Ambient Glow** (`ambient_glow`)
  - **Tile Focus Glow** (`app_glow`)
  - **Home Network Button** (`show_network_pill`)
  - **Memory Statistics** (`show_stats`)
- Tapping any enabled switch tile in the 2-column Quick Settings grid updates live `On` / `Off` state and synchronizes bidirectionally with full Launcher Settings using the exact same `SharedPreferences` keys (`ON_TV_CHOICE_KEYS`).
- Toggling **Interface Sounds** refreshes `UiFeedback` directly without unnecessarily bumping `SETTINGS_REVISION_KEY` or recreating `MainActivity`.
- Updated Quick Settings 2-column tile title wrapping (`11.5sp`, up to `2` lines inside uniform `56dp` rows) so longer labels (`Wallpaper captions`, `Network button`, `Interface Sounds`) display cleanly with zero ellipsis truncation, and unified ON/OFF tile card surfaces and icon colors (`AppleTvUi.qsTileDrawable`, `qsTileIconColors`).

### 2. Edit Controls — D-Pad Tile Rearrangement (`QuickSettingsActivity.java`, `QuickSettingsGrid.java`, `QuickSettingsPrefs.java`)
- **Rearrange tiles** toggle in **Edit Controls** lets users reorder visible primary tiles cleanly:
  - **Up / Down** selects a tile row.
  - **Left / Right** moves the tile earlier/later (RTL-aware matching 2-column layout), saving immediately via `QuickSettingsPrefs.saveOrder`.
  - **OK** plays click feedback and finishes rearranging back to Edit Controls visibility switches; **Back** exits safely to Quick Settings restoring focus onto the moved tile (`QuickSettingsGrid.resolveRestoreTileId`).
  - Preserves hidden tile positions in `qs_tile_order`, keeps **Notifications** anchored in its dedicated bottom strip (`CANONICAL_ORDER`), keeps Home app rearrangement (`Order`) independent, and participates cleanly in JSON backup/restore (`Config.ON_TV_CHOICE_KEYS`).
  - Performs in-place neighbor row swapping (`swapRearrangeRowViews`) with zero view rebuild, zero focus drop, and zero scroll jumps inside `ScrollView`.

### 3. Performance, Batch I/O & Regression Coverage
- Batched Quick Settings Wi-Fi, Bluetooth, and RAM badge queries into a single detached `LauncherExecutors.io()` job and main-thread post (`QuickSettingsActivity.refreshTileBadges`).
- Eliminated duplicate tile drawable application during `QuickSettingsActivity.buildGridTile` for switch tiles, added `O(1)` lookup in `QuickToggle.find`, and fast-pathed empty saved order decoding via static `CANONICAL_ORDER`.
- Expanded JVM unit test suites in [`DisplayProfileTest.java`](launcher/app/src/test/java/com/gathin/tvhome/DisplayProfileTest.java), [`QuickSettingsGridTest.java`](launcher/app/src/test/java/com/gathin/tvhome/QuickSettingsGridTest.java), [`VolumeKeysTest.java`](launcher/app/src/test/java/com/gathin/tvhome/VolumeKeysTest.java), [`TvOsThemeTest.java`](launcher/app/src/test/java/com/gathin/tvhome/TvOsThemeTest.java), and [`SecurityAndMigrationTest.java`](launcher/app/src/test/java/com/gathin/tvhome/SecurityAndMigrationTest.java) to **416** passing tests per flavor (`0` failures) plus **0** Android lint errors.
- Added `p1080` (`1080p`) and `uhd4k` (`4K`) Gradle product flavors (`launcher/app/build.gradle`) preserving the `5`-column default layout on both editions, baseline `SOF0` `default_wallpaper.jpg` for fast hardware decode, `DisplayProfile` decode/tile clamping, `ClockScene` + `WallpaperCache.finalizeGpuBitmap` 32-bit screensaver fidelity, and `1080p` / `4K` About & `DeviceHeroView` edition labels.
- Hardened core stability, rendering, and security across `WallpaperCache` (single-flight + direct `HARDWARE` decode), `AdaptiveGlassDrawable` (frosted rim alpha scaling), `MainActivity` (dock pre-padding, sub-8dp `TopFade` snap, off-thread `ServiceRepair`), `WallpaperHttpServer` (fail-closed empty PIN, mandatory `Host` check, `401` expired session handling), `SettingsBackup` / `LibraryApps` atomic rollback & theme wallpaper filenames, `VolumeKeys` opposite-key release protection, `ButtonMapper` key-capture pass-through, and mutual exclusion between conflicting volume toggles.

### 4. Long-Press Volume Repeat (`VolumeKeys.java`, `HomeKeyService.java`, `InputKeyService.java`, `Config.java`)
- Added opt-in **Long-Press Volume Repeat** (`volume_hold_repeat`, off by default in `config.xml`, exposed in **System → Advanced → Device Compatibility** and backed up via `Config.ON_TV_CHOICE_KEYS`).
- Passes initial Volume Up/Down short taps and releases through cleanly (`+/-1`), while holding Volume Up continuously increases volume and holding Volume Down continuously decreases volume every `70 ms` after `350 ms` (deduplicated across both accessibility helpers) when volume key events reach accessibility services.

See [PERF_REPORT_V8_4_1.md](PERF_REPORT_V8_4_1.md) for the measured before/after benchmark on the Haier MatrixTV DE.
