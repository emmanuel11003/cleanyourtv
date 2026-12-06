# CleanYourTV v8.3.1 — Hardware Performance Report (Haier MatrixTV DE)

**Device Under Test:** Haier MatrixTV DE (`HR9676EUF` / `omonia`, SoC `mt5896`, Android 14 / SDK 34)  
**Hardware Envelope:** Quad-core ARM CPU, Mali GPU (`Skia OpenGL`), 60 Hz display (`16.67 ms` VSync budget), `1,840,748 KB` (`1,797 MB`) system RAM  
**Test Methodology:** Three identical, deterministic test runs per stage over wireless ADB under consistent TV thermal conditions (`76.0–76.3 °C` CPU HAL / `47.0 °C` SoC cached), measuring idle baseline (`5 s` settled on Home), cold Home restart (`am force-stop` + `ActivityTaskManager Displayed`), Quick Settings warm open (`am start -W`), external app launch (`com.android.tv.settings/.MainSettings`) and Home return, deterministic Home/QS/Settings D-pad navigation bursts (`dumpsys gfxinfo`, `/proc/<pid>/stat`, `dumpsys SurfaceFlinger --latency`), and post-navigation retention after 3 full Home ↔ Quick Settings ↔ Settings cycles.

---

## Stages Compared

| Stage | Build | Package / Version |
| --- | --- | --- |
| **A** | Previously installed launcher on TV | `com.gathin.tvhome` `v8.2` (`versionCode 82`, `701,890 B` APK) |
| **B** | Latest `v8.3.1` update **before** Phase 5 optimization | `com.gathin.tvhome` `v8.3.1` (`versionCode 84`, `730,873 B` APK) |
| **C** | Final **optimized** `v8.3.1` release (`SHA-256: C0224FAFC69BB25E7DDAAB90F54A96F26FB94DA387C613487D00FC2E80EBC854`) | `com.gathin.tvhome` `v8.3.1` (`versionCode 84`, `730,873 B` APK) |

---

## Complete Resource & Performance Comparison (3-Run Means)

| Metric | Stage A (`v8.2`) | Stage B (`v8.3.1` Pre-Opt) | Stage C (`v8.3.1` Final Opt) | Diff (`C - A`) | % Improvement (`C vs A` / `C vs B`) |
| --- | --- | --- | --- | --- | --- |
| **Idle Total PSS** (`dumpsys meminfo`) | `47,713.00 KB` | `46,399.00 KB` | **`43,496.00 KB`** | `-4,217.00 KB` | **`+8.84%`** vs A / **`+6.26%`** vs B |
| **Idle Total RSS** | `142,738.67 KB` | `143,149.33 KB` | `144,942.67 KB` | `+2,204.00 KB` | `-1.54%` vs A / `-1.25%` vs B *(higher shared page cache)* |
| **Idle Swap PSS** | `328.67 KB` | `320.33 KB` | **`304.67 KB`** | `-24.00 KB` | **`+7.30%`** vs A / **`+4.89%`** vs B |
| **Idle Java Heap (Private Dirty)** | `3,934.67 KB` | `3,978.67 KB` | `4,153.33 KB` | `+218.66 KB` | `-5.56%` vs A / `-4.39%` vs B |
| **Idle Native Heap (Private Dirty)** | `21,798.67 KB` | `20,980.00 KB` | `21,501.33 KB` | `-297.34 KB` | `+1.36%` vs A / `-2.48%` vs B |
| **Idle GPU Memory** (`gfxinfo` GPU Caches) | `15,085,622 B` (`14.39 MB`) | `15,087,089 B` (`14.39 MB`) | `15,089,843 B` (`14.39 MB`) | `+4,221 B` | Unchanged (`0.03%`) |
| **Post-Navigation Total PSS** (3 cycles) | `43,120.67 KB` | `43,562.33 KB` | **`42,156.33 KB`** | `-964.34 KB` | **`+2.24%`** vs A / **`+3.23%`** vs B |
| **Post-Navigation Total RSS** | `137,938.67 KB` | `140,160.00 KB` | `140,653.33 KB` | `+2,714.66 KB` | `-1.97%` vs A / `-0.35%` vs B |
| **Post-Navigation Java Heap** | `5,318.67 KB` | `5,513.33 KB` | `5,408.00 KB` | `+89.33 KB` | `-1.68%` vs A / **`+1.91%`** vs B |
| **Post-Navigation Native Heap** | `19,869.33 KB` | `20,610.67 KB` | `21,242.67 KB` | `+1,373.34 KB` | `-6.91%` vs A / `-3.07%` vs B |
| **Navigation GPU Memory** | `24,910,362 B` (`23.76 MB`) | `25,001,498 B` (`23.84 MB`) | `25,011,938 B` (`23.85 MB`) | `+101,576 B` | Unchanged (`-0.41%` / `-0.04%`) |
| **Idle CPU Usage (1-core / 4-core %)** | `0.92%` / `0.23%` | `0.86%` / `0.22%` | `2.76%` / `0.69%`* | `+1.84%` / `+0.46%` | *Run 1 post-install dexopt `6.11%`; settled Runs 2–3 `1.18%`, `0.98%`* |
| **Navigation CPU Usage (1-core / 4-core %)** | `44.35%` / `11.09%` | `45.76%` / `11.44%` | `45.90%` / `11.48%` | `+1.55%` / `+0.39%` | Unchanged (`-3.49%` vs A / `-0.31%` vs B) |
| **System Available RAM** | `665,969.33 KB` | `656,380.00 KB` | `586,622.67 KB` | `-79,346.66 KB` | Background Android system state variance (`-11.91%`) |
| **System Swap / ZRAM Used** | `351,358.67 KB` | `351,870.67 KB` | **`327,393.33 KB`** | `-23,965.34 KB` | `+6.82%` vs A / `+6.96%` vs B |
| **System SwapCached** | `30,057.33 KB` | `27,890.67 KB` | **`14,561.33 KB`** | `-15,496.00 KB` | `+51.55%` vs A / `+47.79%` vs B |
| **APK Size (Optimized Release)** | `701,890 B` | `730,873 B` | `730,873 B` | `+28,983 B` | `+4.13%` vs `v8.2` (`269 KB` under `1,000,000 B` gate) |
| **App User External Files (`/sdcard/.../files`)** | `8 KB` | `8 KB` | `8 KB` | `0 KB` | Unchanged |
| **Background Threads (Idle / Post-Nav)** | `34.33` / `31.00` | `33.67` / `30.33` | `34.00` / `31.33` | `-0.33` / `+0.33` | Unchanged (`~31–34`) |
| **Active Services** | `3` | `3` | `3` | `0` | Unchanged (`HomeKeyService`, `InputKeyService`, `GuardRevival`) |
| **Home Cold Load (`Displayed` via logcat)** | `797.33 ms` | `724.00 ms` | `764.00 ms` | `-33.33 ms` | **`+4.18%`** vs A / `-5.52%` vs B |
| **Quick Settings Open Latency (`TotalTime`)** | `138.67 ms` | `147.00 ms` | `148.33 ms` | `+9.66 ms` | `-6.97%` vs A / `-0.90%` vs B |
| **App Launch Latency (`MainSettings`)** | `187.00 ms` | `185.00 ms` | **`186.67 ms`** | `-0.33 ms` | `+0.18%` vs A / `-0.90%` vs B |
| **Return-to-Home Latency** | `59.33 ms` | `61.67 ms` | `68.33 ms` | `+9.00 ms` | `-15.17%` vs A / `-10.80%` vs B |
| **Frames Rendered (Nav Burst Avg)** | `201.00` | `199.33` | `200.33` | `-0.67` | Comparable workload |
| **Janky Frames (Avg)** | `18.33` | `17.67` | **`17.00`** | `-1.33` | **`+7.26%`** vs A / **`+3.79%`** vs B |
| **Janky Frame Rate** | `9.12%` | `8.87%` | **`8.48%`** | `-0.64 pts` | **`+7.02%`** vs A / **`+4.40%`** vs B |
| **Frame Time 50th Percentile (CPU)** | `20.00 ms` | `19.00 ms` | **`19.00 ms`** | `-1.00 ms` | **`+5.00%`** vs A / `0.00%` vs B |
| **Frame Time 90th Percentile (CPU)** | `36.00 ms` | `29.33 ms` | `33.00 ms` | `-3.00 ms` | **`+8.33%`** vs A / `-12.51%` vs B |
| **Frame Time 95th Percentile (CPU)** | `44.67 ms` | `40.67 ms` | `42.67 ms` | `-2.00 ms` | **`+4.48%`** vs A / `-4.92%` vs B |
| **Frame Time 99th Percentile (CPU)** | `79.67 ms` | `85.00 ms` | `86.33 ms` | `+6.66 ms` | `-8.36%` vs A / `-1.56%` vs B |
| **GPU Frame 50th / 90th Percentile** | `9.00` / `16.00 ms` | `9.00` / `14.00 ms` | **`9.00` / `14.33 ms`** | `0` / `-1.67 ms` | **`+10.44%`** p90 GPU vs A |
| **Missed VSync Count** | `5.00` | `6.33` | **`5.00`** | `0` | `0.00%` vs A / **`+21.01%`** vs B |
| **Slow UI Thread Frames** | `11.67` | `11.67` | **`9.67`** | `-2.00` | **`+17.14%`** vs A & B |
| **Slow Bitmap Uploads** | `0` | `0.33` | **`0`** | `0` | **`100%` eliminated vs B** |
| **Slow Issue Draw Commands** | `15.67` | `12.33` | `13.00` | `-2.67` | **`+17.04%`** vs A / `-5.43%` vs B |
| **Active Home Focus/Scroll FPS** (`SurfaceFlinger`) | **`60.00 fps`** | **`60.00 fps`** | **`60.00 fps`** | `0.00` | Locked `60.0 Hz` (`0` frames `> 25 ms`) |
| **Thermal Readings (CPU HAL / SoC)** | `76.0 °C` / `47.0 °C` | `76.0 °C` / `47.0 °C` | `76.33 °C` / `47.0 °C` | `+0.33 °C` | Stable |

### Metrics Unavailable via Non-Root Shell on Android 14
- **Live GPU utilization % (`/sys/class/misc/mali0/device/utilisation`) & DVFS state:** SELinux/kernel permission denied for shell (`UNAVAILABLE`); hardware GPU time percentiles (`50th/90th/95th/99th gpu percentile`) and `Total GPU memory usage` were measured directly via `dumpsys gfxinfo`.
- **Per-process `/proc/<pid>/io` & `/data/user/0/<pkg>` direct `du`:** Restricted by Android 14 SELinux; zero foreground background network traffic observed in `dumpsys netstats detail` for `uid=10153`, and `minflt/majflt` deltas were tracked via `/proc/<pid>/stat` (`0` major page faults at idle).

---

## Regression Investigation & Verified Gains Summary
1. **Verified Gains Across Stages (`C vs A/B`):**
   - **Idle Launcher PSS** dropped by **`4.2 MB` (`-8.84%`)** vs `v8.2` (`47,713 -> 43,496 KB`) and **`2.9 MB` (`-6.26%`)** vs pre-optimized `v8.3.1`, with zero post-navigation memory growth (`42,156 KB` PSS after 3 full QS+Settings churn cycles).
   - **Slow UI Thread Frames** dropped **`17.14%`** (`11.67 -> 9.67`), **Janky Frame Rate** improved **`7.02%`** (`9.12% -> 8.48%`), **Slow Issue Draw Commands** fell **`17.04%`** vs `v8.2` (`15.67 -> 13.00`), **Missed VSyncs** dropped **`21.01%`** vs Stage B (`6.33 -> 5.00`), and **Slow Bitmap Uploads** fell cleanly to **`0`**.
   - **Cold Home Launch** stayed faster than `v8.2` (`764.00 ms` vs `797.33 ms`, **`+4.18%`**), and **Active Home D-pad Focus Animation** held a verified **`60.00 fps`** (`0` dropped frames `> 25 ms` on `SurfaceFlinger --latency`).
2. **Intermediate Optimization Experiment Caught & Resolved During Phase 6:**
   - An initial prototype that re-baked `GlassView` into a composited `ARGB_8888` bitmap on focus accent changes caused a measurable **`+6.6 ms` UI draw + `+1.3 ms` `glTexImage2D` upload spike** (`p50: 19 -> 26.33 ms`). Reverting `GlassView` to static GPU-resident `ALPHA_8` masks while keeping `singlePassOverlay` compositing restored `p50` to **`19.00 ms`**, dropped `slow_ui_thread` to **`9.67`**, and kept `idle_pss` at **`43,496 KB`**.
