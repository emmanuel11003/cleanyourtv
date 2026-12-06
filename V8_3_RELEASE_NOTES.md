# CleanYourTV v8.3 — Native Blue Release Notes

**Release Name:** CleanYourTV v8.3 — Native Blue  
**Version:** `8.3` (`versionCode 83`)  
**Package ID:** `com.gathin.tvhome` (preserved for seamless in-place upgrade over `v8.2`)  
**Minimum SDK:** Android 8.0 Oreo (`minSdk 26`), Target SDK `34`

---

## What's New in v8.3 — Native Blue

### 1. Unified Native Blue UI Across Panels & Controls (with v8.2 Home Screen Preserved)
- Kept the **`v8.2` tvOS frosted-glass Home Screen** intact: translucent frosted top bar (`24dp`), circular glass top-bar shortcut pills (`19dp`), frosted dock container, and white-rimmed tile focus animation (`1.045x`).
- Replaced legacy frosted/white-pill chrome across **Quick Settings**, **Launcher Settings**, **long-press menus**, **dialogs**, **Notification Center**, **Spotlight search**, **RAM Boost**, and **Wallpaper Sync** with the **Native Blue** visual language:
  - Deep midnight-navy panels (`#F20C2035` Dark / `#FF0C2035` Dark Opaque / `#F5E1F1F9` Light), dark canvas (`#081827`), slate-blue rectangular cards (`#1C3953`), pale ice-blue focus highlights (`#B9F3FF`) with high-contrast dark teal text (`#082D3B`), and soft cyan accents (`#70D9F0` / `#83E8FA`).
  - Rectangular rounded geometry across panels & controls (`22dp` floating panels, `20dp` Settings split panels, `18dp` modals/popups, `16dp` grouped cards, `12dp` cards/rows/search/notifications, `10dp` overlay buttons/chips/popup rows).
  - Switched panel, row, and tile chrome from gradient shaders to solid tonal drawables (`GradientDrawable` + `StateListDrawable`) paired with crisp hairline borders (`#5542647E` / `#3342647E`), lowering GPU shader work and avoiding runtime bitmap allocation.

### 2. Redesigned Quick Settings Panel
- Converted Quick Settings (`QuickSettingsActivity`) from a multi-column tile grid to a sleek **`326dp` floating right-side single-column panel**:
  - Centered title (`Quick Settings`) and live context subtitle (`Home · <time> · <date>`).
  - Consistent crisp white outline icons across all controls, focused row indicator (`>`) in pale cyan, and live readouts for **Wi-Fi / Ethernet** (async `ConnectivityManager` / `WifiManager`), **Bluetooth** (`Settings.Global.BLUETOOTH_ON` + `BluetoothManager` fallback), **Sleep Timer** (`< Off >` / `< N min >` with direct D-pad Left/Right stepping), **Notifications** count badge, and **Boost** live available RAM readout.
  - Separated footer with `Edit Controls` and `All settings` actions (`10dp` rounded focus masks), smooth D-pad containment (`wireFocusOrder`), and two-part pill switches in **Edit Controls** (`Done | All settings`).

### 3. Redesigned Launcher Settings & Haier-Style Sliders
- Redesigned `LauncherSettingsActivity` around Native Blue split-pane navigation:
  - Subtle `32dp` horizontal crossfade transitions (`200ms` forward / `180ms` back, zero movement under Reduced Motion).
  - Created `NativeBlueSliderView`: custom zero-allocation Haier Display-style slider cards (`68dp` min height, label + live value readout above an `8dp` track with pale cyan active fill and minimal `5dp` cap, supporting D-pad Left/Right & OK stepping plus accessibility `RangeInfo`).
  - Added inline `< Value >` selectors for **Appearance**, **Home Screen Size**, **Clock Format**, **Columns**, **Rows Below Dock**, **Focus Highlight Style**, **Ambient Glow Shape**, **Idle Timeout**, **Screensaver Background**, **Sleep Timer**, and **Startup Destination**.
  - Updated **About** to display `CleanYourTV v8.3 (83)` and `Theme Style: Native Blue`, while preserving Light, Dark, Automatic sunrise/sunset, and Reduce Transparency modes cleanly across every submenu.

### 4. Updated Long-Press Menus, Popups & Overlays
- Redesigned `HomeMenus`, `MainActivity` tile/Now Playing menus, `AppLibraryDialog`, `TvInputRouter`, `NotificationPanelActivity`, `SpotlightDialog`, `RamManagerDialog`, and `WallpaperSyncActivity`:
  - Structured app context menus with icon + title + status subtitle header, `1dp` divider, `ScrollView`-bounded rows, crisp `20dp` white outline icons (`ic_open`, `ic_dock`, `ic_edit`, `ic_visibility_off`, `ic_info`, `ic_delete`, `ic_power`), coral destructive row styling (`Remove from Home`, `Uninstall`, `Disable`, `Restart`), OK-release activation guard, and deterministic focus restoration on dismiss.
  - Fixed a `GradientDrawable` `ConstantState.newDrawable(Resources)` density-scaling defect in `AppleTvUi` and `AppLibraryDialog` where programmatic px radii/strokes were inadvertently multiplied by `densityDpi / 160` (`2x` on 320 dpi).
  - Updated `SpotlightDialog` search match spans to bold + underline so matched text stays readable on `#B9F3FF` focused cards.

### 5. Tuned Motion System
- Centralized Native Blue panel, modal, and list motion in `Motion.java` with smooth deceleration (`DecelerateInterpolator`), cancellation before reversing/retargeting, and full support for launcher/system Reduced Motion and animation scale `0` (while keeping the `v8.2` Home tile focus curve):
  - Home app tile focus: `1.045x` (`135ms` in / `110ms` out, `v8.2` Home behavior)
  - Settings & popup rows: `1.02x` (`120ms`); Quick Settings rows: `1.025x` (`135ms`); Button press: `0.97x` (`70ms`)
  - Quick Settings drawer: `230ms` open / `170ms` close; Long-press popups: `175ms` open / `135ms` close; Modals: `155ms` open / `125ms` close; Settings forward/back navigation: `200ms` / `180ms` (`32dp` travel).

---

- **Alignment & Visual Polish Pass:**
  - **Quick Settings:** Wrap-content panel height with `MaxHeightScrollView`, full `HH:MM` clock without dropped seconds, unified row icon/text spacing and centered `38dp` footer buttons, symmetric inline selector arrows and trailing chevrons.
  - **Launcher Settings:** Unified left/right axis alignment across breadcrumbs, titles, section headers, action rows, and `NativeBlueSliderView` tracks/thumbs; normalized icon presence per screen and refined `DeviceHeroView` badge typography.
  - **Dialogs, Notification Center, Spotlight & Long-Press:** Solid opaque modal cards with high-contrast destructive styling, centered Notification Center header/empty-state/footer symmetry, aligned Spotlight search bar, filter chips, and flush-right result count badge, and tighter `popup_inputs` spacing while keeping the restored `v8.2` Home screen untouched.

## Upgrade & Build Verification

- **APK Outputs (`launcher/app/build/outputs/apk/release/`):**
  - `CleanYourTV-v8.3-NativeBlue.apk`: **718,585 bytes** (`tvhome-v8.3-release.apk`: **718,585 bytes**; gate: `1,000,000` bytes)
  - Size delta vs `v8.2` (`701,890` bytes): **+16,695 bytes (+2.38%)**
- **Signing:** Existing project debug keystore in `launcher/app/build.gradle` (verified direct `adb install -r` upgrade over `v8.2` with `firstInstallTime`, default Home assignment, wallpaper, and dock preferences preserved).
- **Automated Checks (`./gradlew.bat --no-daemon testReleaseUnitTest lintRelease assembleRelease`):**
  - **Unit tests:** `378` run, **`0` failures**, **`0` errors**, **`0` skipped**.
  - **Android Lint (`lintRelease`):** **`0` errors** (`169` non-blocking warnings).

---

## Emulator Benchmarks (`emulator-5554` Only)

> **Important Note:** Emulator benchmarks ran on Android TV API 34 (`emulator-5554`, `3840x2160` physical / `1920x1080` override at `320 dpi`) using **Software SwiftShader GPU**. Frame timings below reflect software rasterization on the emulator; hardware Mali GPU gains on a physical MediaTek MT9676 TV are **expected** from eliminating gradient shaders and per-draw allocations, not yet measured on physical TV hardware.

| Metric | `v8.2` Measured (Emulator) | `v8.3` Measured (Emulator) | Notes |
| --- | --- | --- | --- |
| APK Size (optimized release) | `701,890` bytes | **`718,585` bytes** | `+16,695` bytes (`+2.38%`) for new icons & slider view |
| Idle RAM (`dumpsys meminfo`, Home) | `50,021 KB` Total PSS | `45,346 KB` (steady pre-nav) / `51,583 KB` (post cold restart) | `Java Heap 1,692–2,500 KB`, `Native Heap 29,400–32,020 KB` |
| Memory after 3x QS+Settings nav cycles | Not measured | `59,184 KB` PSS / `165,964 KB` RSS | `-1,092 KB` RSS vs cold baseline; `0` leaks/crashes |
| Idle CPU (`top -n 1`) | Not measured | **`0.0%`** | Zero background polling/services |
| Cold Home Launch (`Displayed`) | Not measured | **`+660 ms`** | Measured via `am force-stop` + `ActivityTaskManager` |
| Quick Settings Warm Open | `137 ms` (`WaitTime 145 ms`) | `113–162 ms` (`WaitTime 127–178 ms`) | Smooth single-column floating drawer |
| Launcher Settings Warm Open | `146 ms` (`WaitTime 155 ms`) | `307 ms` (1st open) / `129–173 ms` (steady warm) | Pre-warmed view & drawable caches active on 2nd+ open |
| Settings D-pad Scroll (`gfxinfo`, 8 Down + 8 Up) | `80` frames, **`75` janky (`93.75%`)** | `114` frames, **`10` janky (`8.77%`)** | Huge frame-pacing improvement even under SwiftShader |
| Settings Frame Percentiles (`50th / 90th / 95th / 99th`) | `89 / 121 / 150 / 200 ms` | **`27 / 40 / 48 / 53 ms`** | ~3.0x–3.8x lower frame latency on Settings D-pad moves |
| Crash Log (`logcat -b crash -d`) | `0` crashes | **`0` crashes** | Clean across all navigation & theme switches |
