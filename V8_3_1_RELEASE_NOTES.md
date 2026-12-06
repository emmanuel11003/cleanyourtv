# CleanYourTV v8.3.1 — Stability & Performance Release Notes

**Release Name:** CleanYourTV v8.3.1 — Stability & Performance  
**Version:** `8.3.1` (`versionCode 84`)  
**Package ID:** `com.gathin.tvhome` (in-place upgrade compatible with `v8.2` and `v8.3`)  
**Minimum SDK:** Android 8.0 Oreo (`minSdk 26`), Target SDK `34`  
**Optimized Release APK (`tvhome-v8.3.1-release.apk` / `CleanYourTV-v8.3.1-NativeBlue.apk`):** `730,873` bytes (`< 1,000,000` bytes CI size gate)  
**Verified APK SHA-256:** `C0224FAFC69BB25E7DDAAB90F54A96F26FB94DA387C613487D00FC2E80EBC854`

---

## What Changed in v8.3.1

### 1. Quick Settings Two-Column Sizing & UI Alignment
- Tuned the floating **Quick Settings** overlay (`QuickSettingsActivity`) to the compact **two-column Native Blue layout** matching Settings width/proportions while keeping `All settings`, live **Now Playing** controls, **Sleep Timer** overlay, **Notifications** center link, **Boost / RAM Manager**, and **Edit Controls** cleanly navigable via TV D-pad.

### 2. Custom Wallpaper Picker & Stability Fixes
- Fixed Android TV custom wallpaper selection (`LauncherSettingsActivity` -> `Appearance` -> `Wallpaper` -> `Pick image from storage…`) with safe `ACTION_OPEN_DOCUMENT` / `ACTION_GET_CONTENT` resolution and stub-activity filtering (`SystemSettings.isStub`), verified launching cleanly on Android TV 14 (`File Manager +`) with zero crashes.
- Fixed Settings hardware hero card version readout ([`DeviceHeroView.java`](launcher/app/src/main/java/com/gathin/tvhome/DeviceHeroView.java)) to resolve the installed `versionName` dynamically (`v8.3.1 · Native Blue`) instead of displaying a hardcoded `v8.3` string.
- Hardened backup/restore preference handling ([`SettingsBackup.java`](launcher/app/src/main/java/com/gathin/tvhome/SettingsBackup.java)) so older JSON backups preserve theme signature fidelity, handle typed & fallback numeric/boolean/string values safely without precision loss, keep `SETTINGS_REVISION_KEY` in sync, and preserve remote button mappings when omitted in `v1` exports.
- Fixed GitHub Actions APK size gate check in [`.github/workflows/ci.yml`](.github/workflows/ci.yml) to check `tvhome-release-optimized.apk` cleanly against the `1,000,000`-byte budget, and added [`.gitmodules`](.gitmodules) for the `tv-launcher` submodule reference.

### 3. Hardware Performance Optimizations (Haier `mt5896`, Android 14)
Measured across three comparable stages (**Stage A:** `v8.2`, **Stage B:** `v8.3.1` pre-opt, **Stage C:** `v8.3.1` final optimized) on physical TV hardware ([full benchmark report](PERF_REPORT_V8_3_1.md)):
- **Single-Pass Backdrop Overlay (`MainActivity.java`):** Added `singlePassOverlay` compositing `HeroArt` + `ambientGlow` + `heroScrim` into one `128x72` GPU quad when wallpaper is active, reducing fullscreen blended passes and `glTexImage2D`/`setTint` storms while retaining static GPU-resident `ALPHA_8` masks in `GlassView.java`.
- **Opaque Hardware Wallpaper Flags (`WallpaperCache.java`):** Downsamples oversized bundled drawable resources to screen dimensions and drops unnecessary alpha (`setHasAlpha(false)`) before `Bitmap.Config.HARDWARE` upload so Skia disables alpha blending on opaque wallpapers.
- **Zero-Relayout Stats & Thread Reuse (`MainActivity.java`, `activity_main.xml`, `MemInfo.java`):** Switched `#stats` to `match_parent` width so memory/storage updates never re-trigger `topBar` layout passes, reused `HandlerThread("stats")` across pause/resume cycles instead of spawning/quitting OS threads on every overlay open, and replaced `/proc/meminfo` `ArrayList` + regex splitting with streaming integer parsing.
- **Zero-Allocation Focus Metadata (`LastOpened.java`):** Moved `UsageStatsManager` sync onto `LauncherExecutors.io()` and memoized relative `"last used …"` date formatting across rapid dock focus moves.
- **Deferred Non-Critical Binder IPC (`MainActivity.java`):** Deferred initial Wi-Fi & TV input pill refresh cleanly behind the first rendered frame via `refreshPillsAfterNextDraw()`.

---

## Real Haier TV Verification Summary

- **In-Place Upgrade & Data Preservation:** Installed via `adb install -r` over `v8.2` (`versionCode 82` -> `84`); verified `com.gathin.tvhome` retained default Home role, `firstInstallTime`, `InputKeyService` & `HomeKeyService` accessibility helpers, custom wallpaper, dock apps (`SmartTube`, `YouTube`, `JioHotstar`, `SONY liv`, `Google Play Store`), hidden apps, `Appearance: Dark`, and `Full-White Date & Divider: On`.
- **Functional & Stress Verification:** Verified Home, 5-column App Grid & scrolling, long-press context menu, two-column Quick Settings & focus navigation, Edit Controls toggles, Boost toast & RAM Cleaner dialog, Sleep Timer overlay, Notifications Center, Wallpaper Sync QR/server screen, Clock Screensaver, Dark/Light/Automatic live theme switching + Dark restoration, Wallpaper menu & Custom Storage Image Picker, Remote Button Mapper, sleep/wake recovery, and multi-cycle rapid D-pad/activity churn with **`0` crashes / `0` ANRs** in `logcat -b crash`.
- **Measured Performance (`Stage C` vs `Stage A` `v8.2`):**
  - Idle Launcher PSS: **`43,496 KB`** (`-8.84%` vs `v8.2`'s `47,713 KB`)
  - Post-Navigation PSS (after 3x QS+Settings churn): **`42,156 KB`** (`0` memory leak)
  - Slow UI Thread Frames: **`9.67`** (`-17.14%` vs `11.67`)
  - Janky Frame Rate: **`8.48%`** (`-7.02%` relative reduction vs `9.12%`)
  - Frame Times (`50th / 90th / GPU 50th / GPU 90th`): **`19 / 33 / 9 / 14.33 ms`** (active `SurfaceFlinger` scroll/focus **`60.00 fps`**, `0` dropped frames `> 25 ms`)
  - Slow Bitmap Uploads: **`0`**
  - Automated Build Checks: `./gradlew.bat --no-daemon testReleaseUnitTest lintRelease assembleRelease optimizeReleaseApk` passed with **`0` test failures** and **`0` lint errors**.
