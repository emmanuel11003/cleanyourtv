# Changelog

All notable releases for the **CleanYourTV for Haier MatrixTV** fork.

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
