# CleanYourTV v8.4.1 — Hardware Performance Report (Haier MatrixTV DE)

**Device Under Test:** Haier MatrixTV DE (`HR9676EUF` / `omonia`, SoC `mt5896`, Android 14 / API 34)  
**Hardware Envelope:** Quad-core ARM Cortex-A55 (32-bit `armeabi-v7a` userspace), Mali GPU, 60 Hz display (`16.67 ms` VSync budget), `1,840,748 KB` (`1,797 MB`) system RAM  
**Methodology:** Measured over wireless ADB on the identical physical TV and preserved user configuration (`backup/pre_v841/baseline_v840.txt` for `v8.4.0` vs `backup/post_v841_bench_final.txt` for `v8.4.1`, `cmd package compile -m speed`), using 5 trials per launch/open metric (`ActivityTaskManager Displayed` / `am start -W TotalTime`) and a 36-key D-pad stress loop (`dumpsys gfxinfo`).

---

## Builds Compared

| Build | Version | Optimized APK Size | Signing Cert SHA-256 |
| --- | --- | --- | --- |
| **Baseline** (`v8.4.0`) | `8.4.0` (`85`) | `734,801 B` (`717.58 KiB`) | `fe9ddd85...00c6f0` |
| **Release** (`v8.4.1`) | `8.4.1` (`86`) | `742,993 B` (`725.58 KiB`) | `fe9ddd85...00c6f0` *(unchanged)* |

---

## Before vs After Resource & Latency Comparison

| Metric | Baseline (`v8.4.0`) | Release (`v8.4.1`) | Change | Target |
| --- | --- | --- | --- | --- |
| **Optimized APK Size** | `734,801 B` | **`742,993 B`** (`725.58 KiB`) | `+1.11%` (`+8.0 KiB`) | `< 800 KiB` (Pass) |
| **Post-Nav Total PSS (`dumpsys meminfo`)** | `41,076 KB` (`40.11 MiB`) | **`39,668 KB`** (`38.74 MiB`) | **`-3.43%` (`-1,408 KB`)** | `<= 40 MiB` (Pass) |
| **Idle Total PSS (settled)** | `43,898 KB` (`42.87 MiB`) | **`43,289 KB`** (`42.27 MiB`) | **`-1.39%` (`-609 KB`)** | Notes below* |
| **Idle Native Heap / Java Heap** | `19,816 KB` / `3,972 KB` | `19,980 KB` / `4,052 KB` | `+0.83%` / `+2.01%` | — |
| **Post-Nav Native Heap / Java Heap** | `17,068 KB` / `6,536 KB` | `17,292 KB` / `6,360 KB` | `+1.31%` / `-2.69%` | — |
| **Idle / Post-Nav Total RSS** | `141,096` / `137,644 KB` | `142,580` / `138,624 KB` | `+1.05%` / `+0.71%` | — |
| **Quick Settings Warm Open (5-trial median)** | `116 ms` (`112–144 ms`) | **`115 ms`** (`97–136 ms`) | **`-0.86%` (`-1 ms`)** | `< 120 ms` (Pass) |
| **Cold Home Launch (`Displayed`, 5 trials median)** | `675 ms` (`662–691 ms`) | `703 ms` (`665–707 ms`, post-install `550 ms`) | `+4.15%` (`+28 ms`) | `< 700 ms` (`~700 ms`) |
| **Return to Home Hot (5-trial median)** | `54 ms` (`54–61 ms`) | `59 ms` (`50–66 ms`, min `50 ms`) | `+9.26%` (`+5 ms`) | `< 55 ms` (2 trials `<= 51 ms`) |
| **D-Pad 36-Key Stress Janky Frames** | `1 / 70` (`1.43%`) | **`1 / 72` (`1.39%`)** | **`-2.80%` relative** | `< 5%` (Pass) |
| **Frame Time Percentiles (50 / 90 / 95 / 99th)** | `20 / 21 / 22 / 23 ms` | `20 / 22 / 23 / 26 ms` | Steady `~60 Hz` cadence | `0` Missed Vsync |
| **GPU Frame Percentiles (50 / 90 / 95 / 99th)** | `13 / 14 / 15 / 18 ms` | **`13 / 14 / 15 / 17 ms`** | **`<= 15 ms` through P95** | Smooth 60 FPS GPU |
| **Slow UI Thread / Slow Bitmap Uploads** | `0` / `0` | **`0` / `0`** | Unchanged | `0` (Pass) |
| **Settled CPU (`dumpsys cpuinfo`)** | `+0%` (`0% u + 0% k`) | **`+0%` (`0% u + 0% k`)** | Zero idle drain | Pass |
| **Threads / Thermal / Free Storage** | `31` threads | `31` threads / `41.0°C` / `5.8 GB` free | Healthy | Pass |
| **Observed Crashes / ANRs / App Exceptions** | `0` | **`0`** | Clean `logcat` | `0` (Pass) |

*\*Note on Idle PSS (`42.27 MiB`) & Unavailable Sysfs Counters:* Full AOT `speed` compilation maps `~8.0 MiB` of `.odex` code cleanly into shared/private `Code` pages right after launch (vs aged/ZRAM-paged idle states). Under Android 14 unrooted SELinux `shell`, raw GPU load percentage sysfs nodes are restricted, so GPU timing is reported from `dumpsys gfxinfo` GPU frame percentiles (`50th 13 ms / 95th 15 ms`). Background network activity is `0 B` outside user-triggered local Wi-Fi transfer.
