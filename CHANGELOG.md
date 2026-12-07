# Changelog

All notable releases for the **CleanYourTV for Haier MatrixTV** fork.

## [v8.4.1](V8_4_1_RELEASE_NOTES.md) (2026-12-07)
- **Version:** `8.4.1` (`versionCode 86`) · `CleanYourTV-v8.4.1.apk` (`742,993 B` optimized · `SHA-256: FCAF9C8A726CFF05B05D548444B119E75EC474BD28486273958332D2B97B855C`).
- **Quick Settings 8 Optional Switches & 18 Controls:** Added opt-in Quick Settings switches for **Interface Sounds**, **Always Show App Names**, **Greeting**, **Wallpaper Captions**, **Dock Ambient Glow**, **Tile Focus Glow**, **Home Network Button**, and **Memory Statistics**, sharing live keys with Launcher Settings, preserving hidden settings & existing layouts, wrapping long labels cleanly without truncation, and applying Interface Sounds without unnecessary Home restarts.
- **Edit Controls D-Pad Tile Rearrangement:** Added **Rearrange tiles** mode (Up/Down selects, Left/Right moves earlier/later RTL-aware with instant in-place row swap and immediate `qs_tile_order` save, OK finishes rearranging, Back restores focus cleanly), preserving hidden tile positions and keeping **Notifications** anchored in its dedicated bottom strip.
- **Optimizations & Tests ([PERF_REPORT_V8_4_1.md](PERF_REPORT_V8_4_1.md)):** Batched Quick Settings Wi-Fi/Bluetooth/RAM queries into a single detached IO job, added `O(1)` `QuickToggle.find` and `CANONICAL_ORDER` decode fast-path; added opt-in **Long-Press Volume Repeat** (`volume_hold_repeat`) in **Device Compatibility** (`350 ms` hold -> `70 ms` smooth Volume Up/Down repeat while preserving `+/-1` short taps); verified `115 ms` Quick Settings warm median, `39,668 KB` (`38.74 MiB`) post-nav PSS, `1.39%` D-pad stress jank (`0` missed Vsync), `406` JVM tests (`0` failures), `0` lint errors, and `0` crashes/ANRs on Haier MatrixTV DE.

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
