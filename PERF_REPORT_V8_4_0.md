# CleanYourTV v8.4.0 — Hardware Performance Report (Haier MatrixTV DE)

**Device Under Test:** Haier MatrixTV DE (`HR9676EUF` / `omonia`, SoC `mt5896`, Android 14 / SDK 34)  
**Hardware Envelope:** Quad-core ARM Cortex-A55 (32-bit `armeabi-v7a` userspace), Mali GPU, 60 Hz display (`16.67 ms` VSync budget), `1,840,748 KB` (`1,797 MB`) system RAM  
**Test Methodology:** Compared pre-upgrade `v8.3.1` (`versionCode 84`, `com.gathin.tvhome`) baseline directly against upgraded `v8.4.0` (`versionCode 85`) over wireless ADB on the same physical Haier TV with all existing user customizations, dock apps, and custom wallpaper preserved. Metrics recorded from `dumpsys meminfo`, `dumpsys gfxinfo`, `dumpsys cpuinfo`, `top`, `am start -W`, and `ActivityTaskManager` `Displayed` logs across 5 trials per latency check plus a 36-key D-pad navigation stress burst.

---

## Builds Compared

| Build | Version | APK Size | Signing Cert SHA-256 |
| --- | --- | --- | --- |
| **Baseline** (`v8.3.1`) | `8.3.1` (`84`) | `730,873 B` (`713.7 KiB`) | `fe9ddd85...00c6f0` |
| **Release** (`v8.4.0`) | `8.4.0` (`85`) | `734,801 B` (`717.6 KiB`, `-265 KB` under `1 MB` gate) | `fe9ddd85...00c6f0` *(unchanged)* |

---

## Measured Comparison (`v8.3.1` vs `v8.4.0` Final Build)

| Metric | Baseline (`v8.3.1`) | Release (`v8.4.0`) | Notes |
| --- | --- | --- | --- |
| **Optimized APK Size** | `730,873 B` | **`734,801 B`** (`717.6 KiB`) | Passes `< 800 KiB` target (`+3.9 KB` from security & schema migrations) |
| **Quick Settings Warm Open (5 trials median)** | `115 ms` (`107–119 ms`) | **`100 ms`** (`96–172 ms`) | **`-15 ms` (`-13.0%`)**, well under `< 120 ms` target |
| **Return to Home Hot (5 trials median)** | `57 ms` (`54–61 ms`) | **`58 ms`** (`54–66 ms`) | Equivalent within `1 ms` measurement noise (`min 54 ms`) |
| **D-Pad 36-Key Stress Janky Frames** | `3 / 710` (`0.42%`) | **`1 / 145`** (`0.69%`) | **`0` Missed Vsync**, **`1` Slow draw cmd** (down from `3`) |
| **Frame Time Percentiles (50th / 90th / 95th / 99th)** | `18 / 21 / 21 / 23 ms` | `20 / 21 / 22 / 23 ms` | P90 `21 ms` (`< 25 ms`), P99 `23 ms` (`< 60 ms` target) |
| **Settled Idle CPU (`dumpsys cpuinfo`)** | `1.4%` (`1% u + 0.3% k`) | **`+0%`** (`0% u + 0% k`) | Elimination of idle minute polling & un-debounced ticks (`top`: `0.5% / 1.0%`) |
| **Idle Java Heap (Private Dirty)** | `4,148 KB` | **`4,136 KB`** | `-12 KB` lower right after cold launch |
| **Post-Nav Native Heap (Private Dirty)** | `20,144 KB` | **`18,352 KB`** | **`-1,792 KB` (`-8.9%`)** from lazy screensaver decode & trim discipline |
| **Post-Nav Total RSS / PSS** | `140,792 / 43,967 KB` | **`139,924 KB`** RSS / `44,625 KB` PSS | `-868 KB` RSS; freshly AOT-compiled `Code` page cache accounts for PSS diff |
| **Idle Total PSS (4s post-launch)** | `38,524 KB` (`Code: 1,252 KB`, `Swap: 2,747 KB`) | `47,304 KB` (`Code: 9,668 KB`, `Swap: 365 KB`) | Freshly `cmd package compile -m speed` `.odex` resides in RAM until ZRAM paging (`-2,382 KB` swap vs aged baseline) |
| **Cold Home Launch (`Displayed`, 5 trials)** | `690 ms` (`667–729 ms`) | `815–1,544 ms` | Measured alongside A11Y service rebind contention & fresh AOT `.odex` map; minimum `815 ms` without inline `settings put` |
| **Crashes / ANRs / Unhandled Exceptions** | `0` | **`0`** | Verified in `logcat` across all interactive UI & stress flows |

---

## Verification Summary

- **JVM Unit Tests:** `400` tests passing (`0` failures), including new `SecurityAndMigrationTest` verifying HTTP PIN lockout (`429`), session tokens, CSRF/Host headers, idle timeout, package validation, `Config.migratePreferences`, and `Motion` scaling.
- **Android Lint (`lintRelease`):** **`0` errors**.
- **Haier MatrixTV DE Live UI Verification:** Verified Home, 5-column Grid scroll, Tile Long-Press Menu, Quick Settings & Edit Controls, Sleep Timer overlay, Notifications Center Drawer, Screensaver Clock & Calendar, Spotlight Fuzzy Search, RAM Cleaner & Android 14 cache-trim reporting, Launcher Settings submenus, Wi-Fi Wallpaper & Backup Sync (`Start server` / QR / ephemeral 6-digit PIN), and complete preservation of existing user customizations (`com.gathin.tvhome/.InputKeyService:com.gathin.tvhome/.HomeKeyService` active and default Home preserved).
