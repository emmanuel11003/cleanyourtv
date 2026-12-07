# Changelog

All notable releases for the **CleanYourTV for Haier MatrixTV** fork.

## [v8.4.1](V8_4_1_RELEASE_NOTES.md) (2026-12-07)
- **Version:** `8.4.1` (`versionCode 86`) — dual resolution builds sharing package `com.gathin.tvhome` & signing cert:
  - `CleanYourTV-v8.4.1-1080p.apk` (`788,049 B` / `769.58 KiB` · `SHA-256: 4EC97BABE9434CE4D16C012B7251F853686644AB1B2538057984555E742F6FF8`)
  - `CleanYourTV-v8.4.1-4k.apk` (`857,681 B` / `837.58 KiB` · `SHA-256: E80DBCB046D590BDDD904B8A94D08567EDB50A1B1109FD4FE4CD1703D0F57935`)
- **Dual 1080p & 4K Build Flavors (`p1080` / `uhd4k`):** `./gradlew assembleRelease` builds both editions simultaneously with resolution-specific baseline `SOF0` `default_wallpaper.jpg` (`1920x1080` vs `3840x2160`), `5`-column default on both editions, quality tiers (`RGB_565` memory saver vs direct `HARDWARE` / `ARGB_8888` opaque wallpapers and banners without quantization), decode bounds (`440x248`/`160px` vs `880x496`/`320px`), `DisplayProfile` clamping, screensaver `ARGB_8888` parity (`ClockScene` + `WallpaperCache.finalizeGpuBitmap`), and Settings About / `DeviceHeroView` edition labels.
- **Quick Settings 8 Optional Switches & 18 Controls:** Added opt-in Quick Settings switches for **Interface Sounds**, **Always Show App Names**, **Greeting**, **Wallpaper Captions**, **Dock Ambient Glow**, **Tile Focus Glow**, **Home Network Button**, and **Memory Statistics**, sharing live keys with Launcher Settings, preserving hidden settings & existing layouts, wrapping long labels cleanly without truncation, and applying Interface Sounds without unnecessary Home restarts.
- **Edit Controls D-Pad Tile Rearrangement:** Added **Rearrange tiles** mode (Up/Down selects, Left/Right moves earlier/later RTL-aware with instant in-place row swap and immediate `qs_tile_order` save, OK finishes rearranging, Back restores focus cleanly), preserving hidden tile positions and keeping **Notifications** anchored in its dedicated bottom strip.
- **Hardening, Memory/Rendering Fixes & Tests ([PERF_REPORT_V8_4_1.md](PERF_REPORT_V8_4_1.md)):** Single-flight `WallpaperCache` decoding + direct `HARDWARE` decode fast-path, `MainActivity` initial dock padding & sub-8dp `TopFade` hardware-layer snap, `AdaptiveGlassDrawable` frosted rim alpha scaling, uniform ON/OFF Quick Settings tile styling (`AppleTvUi.qsTileDrawable` / `qsTileIconColors`), safe bitmap lifecycle (no mid-frame `recycle()`), fail-closed `WallpaperHttpServer` empty PIN + mandatory `Host` header + `401` expired session handling, `SettingsBackup` theme-filename preservation & atomic `LibraryApps` rollback, safe `VolumeKeys` release matching, `ButtonMapper` key-capture pass-through + device-compatibility overrides in `ON_TV_CHOICE_KEYS`, **Long-Press Volume Repeat** (`volume_hold_repeat`, `350 ms` hold -> `70 ms` smooth repeat while preserving `+/-1` short taps). Verified on Haier MatrixTV DE (`4K`): **`891 ms`** Cold Home (`-19.22%`), **`60 ms`** Return Home (`-33.33%`), **`100 ms`** Quick Settings warm (`-13.04%`), **`0.29%`** paced D-pad jank (`2 / 695`, `0` Missed Vsync), **`416`** JVM tests per flavor (`0` failures), **`0`** lint errors, and **`0`** crashes/ANRs.

## [v8.4.0 — Stability, Performance & Security Edition](V8_4_0_RELEASE_NOTES.md) (2026-12-07)
- **Version:** `8.4.0` (`versionCode 85`) · `734,801 B` optimized APK (`SHA-256: AA8BB1E6D986EAD8ABEE05693A96DB85375ADCB8DCD35F3A4698376FB86FD175`).
- **Security Hardening:** Converted Wi-Fi Wallpaper Sync to manual Start/Stop + 5-minute idle auto-shutdown with 6-digit `SecureRandom` pairing PINs, `/api/pair` 256-bit IP-bound session tokens, 5-attempt `429` lockouts, LAN-only + CSRF + Host rebinding checks, TV confirmation modal for remote JSON restore, `exported="false"` on internal activities, and safe launch package validation.
- **Stability, Migrations & Fixes:** Added idempotent `Config.migratePreferences` schema versioning, removed Android 14+ misleading RAM kill claims/`Runtime.gc()`, wired `animation_scale` into `Motion`, fixed `btnReorder`, `DockDecoration` opaque/opacity/RTL handling, `NativeBlueSliderView` RTL fill, `ClockScene` glow toggle interplay, accessibility service unbind/window-event cleanup, and atomic backup rollback.
- **Verified Hardware & Test Checks ([PERF_REPORT_V8_4_0.md](PERF_REPORT_V8_4_0.md)):** Quick Settings warm open `-13.0%` (`100 ms` median), idle CPU reduced to `0% u + 0% k`, post-nav Native Heap `-8.9%` (`18,352 KB`), `0.69%` jank (`0` missed Vsync), `400` JVM unit tests passing, `0` Android lint errors, and `0` crashes/ANRs on the Haier MatrixTV DE.

## [v8.3.1 — Stability & Performance](V8_3_1_RELEASE_NOTES.md) (2026-12-06)
- **Version:** `8.3.1` (`versionCode 84`) · `730,873 B` optimized APK (`SHA-256: C0224FAFC69BB25E7DDAAB90F54A96F26FB94DA387C613487D00FC2E80EBC854`).
- **Two-Column Quick Settings:** Refined floating Quick Settings dimensions and 2-column layout matching Settings proportions.
- **Custom Wallpaper Picker & Stability Fixes:** Verified Android TV document/file picker flow (`Pick image from storage…`), hardened `SettingsBackup` preference typing/revision updates, fixed dynamic `DeviceHeroView` version display (`v8.3.1 · Native Blue`), fixed `.github/workflows/ci.yml` optimized APK gate check, and added `.gitmodules` for `tv-launcher`.
- **Haier `mt5896` Performance Optimizations:** Added `singlePassOverlay` backdrop compositor, opaque `HARDWARE` wallpaper flags (`setHasAlpha(false)`), zero-relayout `#stats` + reused `statsThread` + streaming `MemInfo` parser, pooled & memoized `LastOpened` formatting, and deferred initial pill binder calls.
- **Verified Hardware Gains ([PERF_REPORT_V8_3_1.md](PERF_REPORT_V8_3_1.md)):** Idle PSS `-8.84%` (`43,496 KB` vs `47,713 KB`), Slow UI Thread frames `-17.14%`, Janky Frame Rate `-7.02%` (`8.48%`), `0` Slow Bitmap Uploads, `60.00 fps` verified `SurfaceFlinger` Home focus cadence, and `0` crashes across full TV verification.

## [v8.3 — Native Blue](V8_3_RELEASE_NOTES.md)
- Introduced Native Blue Dark/Light/Automatic/High-Contrast UI, redesigned Quick Settings, split-pane Apple TV–style Settings with `NativeBlueSliderView`, Remote Button Mapper, and Wi-Fi Wallpaper & Backup Sync.

## Earlier Releases
- [v6.2 Release Notes](V6_2_RELEASE_NOTES.md)
- [v6.1 Release Notes](V6_1_RELEASE_NOTES.md)
- [v6.0 Release Notes](V6_RELEASE_NOTES.md)
