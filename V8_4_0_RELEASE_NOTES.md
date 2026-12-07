# CleanYourTV v8.4.0 — Stability, Performance & Security Edition Release Notes

**Release Name:** CleanYourTV v8.4.0 — Stability, Performance & Security Edition  
**Version:** `8.4.0` (`versionCode 85`)  
**Package ID:** `com.gathin.tvhome` (in-place upgrade compatible with `v8.2`, `v8.3`, and `v8.3.1`)  
**Minimum SDK:** Android 8.0 Oreo (`minSdk 26`), Target SDK `34`  
**Optimized Release APK (`tvhome-v8.4.0-release.apk` / `CleanYourTV-v8.4.0-NativeBlue.apk`):** `734,801` bytes (`717.58 KiB`, under `800 KiB` target and `< 1,000,000 B` CI gate)  
**Verified APK SHA-256:** `AA8BB1E6D986EAD8ABEE05693A96DB85375ADCB8DCD35F3A4698376FB86FD175`  
**Signing Certificate SHA-256:** `fe9ddd8525d00a2d8dee7381845bc761e8923b9b3cacf93d85153f320f00c6f0` (unchanged across upgrades)

---

## What Changed in v8.4.0

### 1. Security Hardening & Least-Privilege Surface
- **Hardened Wi-Fi Wallpaper & Backup Sync (`WallpaperHttpServer.java`, `WallpaperSyncActivity.java`, `WallpaperSyncService.java`, `WebUi.java`):**
  - Replaced auto-start server behavior with explicit on-TV **Start server / Stop server** controls and a **5-minute inactivity auto-shutdown** watchdog.
  - Upgraded from static 4-digit PINs to a `SecureRandom` **6-digit ephemeral pairing PIN** exchanging via `/api/pair` for a 256-bit `X-Session-Token` bound to the pairing client's IP (with constant-time PIN comparison and a 5-attempt / 60-second `429 Retry-After` IP lockout).
  - Enforced strict **LAN/loopback/link-local client address filtering**, **Host header DNS-rebinding rejection**, **Origin / `Sec-Fetch-Site` CSRF checks**, `Transfer-Encoding: chunked` rejection, and magic-byte + safe image verification before persisting uploaded wallpapers (also wired into `LauncherSettingsActivity.copyPickedWallpaper`).
  - Required explicit **on-TV user confirmation dialog** (`202 Accepted` + web status polling) before applying remote JSON settings backups pushed from the browser.
- **Least-Privilege Manifest & Activity Exports (`AndroidManifest.xml`, `AppLaunchActivity.java`):**
  - Set `LauncherSettingsActivity`, `WallpaperSyncActivity`, and `ClockActivity` to `android:exported="false"`; fixed `HomeSettingsActivity` fullscreen theme; validated external launch packages in `AppLaunchActivity.isSafeLaunchPackage`.
- **Atomic Backup Validation & Rollback (`SettingsBackup.java`, `ButtonMapper.java`):**
  - Added schema/key/path-traversal validation (`validatePayload`, `isValidPrefKey`, `sanitizeRestoredWallpaperPath`), pre-restore snapshotting with full rollback on error, `.commit()` durability checks, and automatic reload of `HomeKeyService` / `InputKeyService`.

### 2. Stability, Preference Migrations & Feature Bug Fixes
- **Idempotent Preference Schema Migration (`Config.java`):** Added `Config.migratePreferences` (`prefs_schema_version = 4`) preserving all existing user customizations across `v8.2` -> `v8.3` -> `v8.3.1` -> `v8.4.0`, reconciling legacy `columns` / `home_size_preset`, `startup_destination`, `screensaver_bg`, and `qs_hidden_tiles`.
- **Android 14+ Accurate RAM Booster (`MemoryBooster.java`, `RamManagerDialog.java`):** Removed forced `Runtime.getRuntime().gc()` calls and fake 350ms background-process sweeps on Android 14+ (`!canKillOtherApps()`), protecting paused/buffering media sessions, configured Live TV packages, and the active IME, while accurately reporting launcher cache bytes freed (`Cleared X KB cache`).
- **Fixed Settings & Visual Switches:**
  - Wired `Config.animationScale` cleanly into `Motion.java`, `AppAdapter.java`, `NativeBlueSliderView.java`, and `LauncherSettingsActivity.java`.
  - Fixed `btnReorder` visibility ignoring `cfg.reorderButton` in `MainActivity.java`.
  - Fixed `DockDecoration` respecting `reduce_transparency` (`palette.opaque`), `dock_opacity` slider with `dock_glass`, and RTL dock corner bounds.
  - Fixed `Config.reduceTransparency` parsing from theme `config.json`, `NativeBlueSliderView` RTL progress fill rendering, `ClockScene` `clock_glow` toggle interaction with `glow` / `black` modes, and `Startup Destination` double `popScreen()` / stale `open_on_start_choice` retention.
- **Accessibility Helper Lifecycle Fixes (`HomeKeyService.java`, `InputKeyService.java`, `VolumeKeys.java`, `MediaNowPlaying.java`):**
  - Stored `powerOnHomeTask` runnable reference for clean callback cancellation, cleared `TYPE_WINDOW_STATE_CHANGED` when no longer required, cleared `running` & stopped `VolumeKeys` on `onUnbind()`, capped held-volume repeats at `MAX_REPEATS = 120`, and refreshed secondary paused sessions on playback stop in `MediaNowPlaying`.

### 3. Performance, Rendering & Repository Hygiene
- **Bounded 2-Thread Background Pool (`LauncherExecutors.java`):** Eliminated head-of-line blocking between 4K wallpaper decodes and tile icon / RAM / settings queries while keeping thread count strictly bounded at 2.
- **Memory & Startup Refinements (`MainActivity.java`, `AppAdapter.java`, `AppLibraryDialog.java`, `WallpaperCache.java`, `WallpaperPlayer.java`, `LiveClockView.java`, `QuickSettingsActivity.java`, `TopFade.java`, `SkyView.java`):**
  - Bounded `AppAdapter.ART_CACHE` by both count (48) and allocation bytes (`4 MiB`), sized `iconBanner()` dynamically to target tile dimensions, made `containsPackage()` `O(1)`, and deferred secondary screen/wallpaper caches cleanly (trimming `SLOT_SCREENSAVER` / notification / Spotlight caches on `UI_HIDDEN` and `releaseSinglePassBackdrop()` on background trim).
  - Flattened `activity_quick_settings.xml` and `activity_launcher_settings.xml` hierarchies (`UselessParent` / `Overdraw` lint fixes), initialized Quick Settings media bindings cleanly before `applyThemeSurface()`, coalesced network pill callbacks (`120 ms`), stopped unnecessary `LiveClockView` 12/24h cache invalidation on every minute tick, and cached `TopFade` scroll offset cleanly.
- **CI & Repository Cleanup:** Untracked generated Gradle/build artifacts (`liquid-glass-launcher/`), fixed failing repository CI validation scripts (`tests/`), added [`docs/switches/animation_scale.jpg`](docs/switches/animation_scale.jpg) and [`docs/switches.md`](docs/switches.md) coverage, and added `SecurityAndMigrationTest.java` (bringing the JVM suite to **400 passing unit tests**).

See [PERF_REPORT_V8_4_0.md](PERF_REPORT_V8_4_0.md) for measured Haier MatrixTV DE hardware benchmarks.
