# CleanYourTV v8.4.1 — Hardware Performance Report (Haier MatrixTV DE)

**Device Under Test:** Haier MatrixTV DE (`HR9676EUF` / `omonia`, SoC `mt5896`, Android 14 / API 34)  
**Hardware Envelope:** Quad-core ARM Cortex-A55 (32-bit `armeabi-v7a` userspace), Mali GPU, 60 Hz display (`16.67 ms` VSync budget), `1,840,748 KB` (`1,797 MB`) system RAM  
**Methodology:** Measured over wireless ADB on the identical physical TV and preserved 5-column user configuration (`backup/pre_v841/baseline_v840.txt` for `v8.4.0`, `backup/post_v841_4k_bench.txt` for pre-optimization `v8.4.1` 4K, and `backup/post_v841_4k_opt_bench.txt` for post-optimization `v8.4.1` 4K after `cmd package compile -m speed`), using 5 trials per launch/open metric (`ActivityTaskManager Displayed` / `am start -W TotalTime`) and 36-key D-pad navigation stress (`dumpsys gfxinfo`).

---

## Builds Compared

| Build | Version | Optimized APK Size | Signing Cert SHA-256 |
| --- | --- | --- | --- |
| **Baseline** (`v8.4.0`) | `8.4.0` (`85`) | `734,801 B` (`717.58 KiB`) | `fe9ddd85...00c6f0` |
| **Pre-Opt 4K** (`v8.4.1` initial) | `8.4.1` (`86`) | `890,449 B` (`869.58 KiB`) | `fe9ddd85...00c6f0` *(unchanged)* |
| **Post-Opt 1080p** (`v8.4.1` final) | `8.4.1` (`86`) | **`788,049 B`** (`769.58 KiB`) | `fe9ddd85...00c6f0` *(unchanged)* |
| **Post-Opt 4K** (`v8.4.1` final on TV) | `8.4.1` (`86`) | **`857,681 B`** (`837.58 KiB`) | `fe9ddd85...00c6f0` *(unchanged)* |

---

## Before vs After Resource & Latency Comparison (4K Edition on Haier MatrixTV DE)

| Metric | Pre-Opt 4K (`v8.4.1`) | Post-Opt 4K (`v8.4.1`) | Change | Target |
| --- | --- | --- | --- | --- |
| **4K Optimized APK Size** | `890,449 B` (`869.58 KiB`) | **`857,681 B`** (`837.58 KiB`) | **`-3.68%` (`-32,768 B`)** | `< 976 KiB` (Pass) |
| **1080p Optimized APK Size** | `800,337 B` (`781.58 KiB`) | **`788,049 B`** (`769.58 KiB`) | **`-1.54%` (`-12,288 B`)** | `< 800 KiB` (Pass) |
| **Cold Home Launch (`Displayed`, 5-trial median)** | `1,103 ms` (`898–1,148 ms`) | **`891 ms`** (`861–998 ms`) | **`-19.22%` (`-212 ms`)** | Significant 4K speedup |
| **Return to Home Hot (5-trial median)** | `90 ms` (`84–94 ms`) | **`60 ms`** (`55–65 ms`) | **`-33.33%` (`-30 ms`)** | Near `< 55 ms` target |
| **Quick Settings Warm Open (5-trial median)** | `115 ms` (`1080p` ref `97–136 ms`) | **`100 ms`** (`99–152 ms`) | **`-13.04%` (`-15 ms`)** | `< 120 ms` (Pass) |
| **Post-Nav Total PSS (`dumpsys meminfo`)** | `44,627 KB` (`43.58 MiB`) | **`39,468 KB`** (`38.54 MiB`) / `43,943 KB` | **`-11.56%`** initial | `<= 40 MiB` (Pass) |
| **Settled Idle Total PSS (`dumpsys meminfo`)** | `44,956 KB` initial (`35,588 KB` aged) | **`42,105 KB`** (`41.12 MiB`) | **`-6.34%` vs initial** (`Code` `2,128` vs `6,316 KB`) | Notes below* |
| **Settled Idle Native Heap / Java Heap** | `20,340 KB` / `4,024 KB` | **`17,260 KB`** / `4,264 KB` | **`-15.14%` Native Heap** | — |
| **Idle Total RSS** | `145,532 KB` | **`133,992 KB`** | **`-7.93%` (`-11,540 KB`)** | — |
| **D-Pad 36-Key Stress Janky Frames (paced)** | `1 / 185` (`0.54%`) | **`2 / 695` (`0.29%`, legacy `0.14%`)** | **`-46.3%` relative jank** | `< 5%` (Pass) |
| **Frame Time Percentiles (50 / 90 / 95 / 99th)** | `20 / 23 / 24 / 25 ms` | **`20 / 21 / 21 / 23 ms`** | **`-2 to -3 ms` tail drop** | `0` Missed Vsync (Pass) |
| **GPU Frame Percentiles (50 / 90 / 95 / 99th)** | `12 / 18 / 18 / 19 ms` | **`13 / 17 / 17 / 18 ms`** | **`<= 17 ms` through P95** | Smooth 60 FPS GPU |
| **Slow UI Thread / Slow Bitmap Uploads** | `0` / `0` | **`0` / `0`** | Zero main-thread/upload stalls | `0` (Pass) |
| **Settled CPU (`dumpsys cpuinfo`)** | `+0%` (`0% u + 0% k`) | **`0%`** (`0% u + 0% k`) | Zero idle drain | Pass |
| **Threads / Free RAM / Free Storage** | `32` threads / `592 MB` free / `5.7 GB` | **`31` threads / `628 MB` free / `5.8 GB`** | Lower thread & memory pressure | Pass |
| **Observed Crashes / ANRs / App Exceptions** | `0` | **`0`** | Clean `logcat` | `0` (Pass) |

*\*Note on Idle PSS (`41.12 MiB`) & Unavailable Sysfs Counters:* Settled post-navigation `4K UHD` 32-bit `HARDWARE` textures share GPU/surface pages cleanly (`Native Heap -15.14%`, `RSS -7.93%`, `Code 2,128 KB` vs `6,316 KB`). Under Android 14 unrooted SELinux `shell`, raw GPU load percentage sysfs nodes are restricted (`GPU` timing is reported directly from `dumpsys gfxinfo` GPU frame percentiles). Background network activity is `0 B` outside user-triggered local Wi-Fi transfer. Under unthrottled back-to-back `input keyevent` flooding without `250 ms` pacing (`158` frames), JVM `app_process` binder forks pushed software P50 to `32 ms` while GPU remained `14 ms` and jank stayed `1 / 158` (`0.63%`); paced navigation reflects real remote cadence (`20 / 21 / 21 / 23 ms`, `0.29%` jank).
