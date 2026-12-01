package com.gathin.tvhome;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Locale;

/**
 * Single source of truth for CleanYourTV v8.2 tvOS 27 appearance palettes (Light, Dark, Automatic,
 * and Reduce Transparency opaque modes), spacing/typography tokens, home grid sizing presets,
 * local sunrise/sunset day-night resolution, and dynamic installed package version labels.
 *
 * All core resolution helpers are pure Java so they run directly in plain JVM unit tests.
 */
final class TvOsTheme {
    static final String APPEARANCE_DARK = "dark";
    static final String APPEARANCE_LIGHT = "light";
    static final String APPEARANCE_AUTO = "auto";

    static final String SIZE_DEFAULT = "default";
    static final String SIZE_LARGE = "large";
    static final String SIZE_CUSTOM = "custom";

    static final int DEFAULT_PRESET_COLUMNS = 6;
    static final int LARGE_PRESET_COLUMNS = 5;

    static final int DEFAULT_SUNRISE_MIN = 7 * 60;   // 07:00 local time
    static final int DEFAULT_SUNSET_MIN = 19 * 60;   // 19:00 local time

    // Shared tvOS 27 geometry & motion constants (defined once)
    static final int PANEL_RADIUS_DP = 24;
    static final int DIALOG_RADIUS_DP = 24;
    static final int GROUP_RADIUS_DP = 16;
    static final int ROW_RADIUS_DP = 14;
    static final int TILE_RADIUS_DP = 16;
    static final int PILL_RADIUS_DP = 21;
    static final int MIN_ROW_HEIGHT_DP = 40;
    static final float ROW_FOCUS_SCALE = 1.02f;

    static final class Palette {
        final int id;
        final boolean light;
        final boolean opaque;

        final int screenBgTop;
        final int screenBgBottom;
        final int scrimColor;

        final int panelTop;
        final int panelBottom;
        final int panelBorder;
        final int panelSpecular;

        final int groupBg;
        final int groupBorder;
        final int dividerColor;

        final int rowTop;
        final int rowBottom;
        final int rowBorder;
        final int rowFocusFill;
        final int rowFocusBorder;

        final int tileTop;
        final int tileBottom;
        final int tileBorder;

        final int textPrimary;
        final int textSecondary;
        final int textMuted;
        final int textFocused;
        final int textFocusedSecondary;

        final int accent;
        final int accentFill;
        final int accentFocusFill;
        final int accentOnFill;

        final int switchOnTrack;
        final int switchOffTrack;

        final int pillTop;
        final int pillBottom;
        final int pillBorder;
        final int pillFocusFill;
        final int pillFocusBorder;
        final int pillTextRest;
        final int pillTextFocused;

        final int dockTop;
        final int dockBottom;
        final int dockBorder;
        final int dockContrastBorder;

        final int glassRimColor;
        final int glassContrastRingColor;
        final int glassGlowAlpha;

        final int statusOk;
        final int statusWarn;
        final int statusErr;

        private Palette(
                int id, boolean light, boolean opaque,
                int screenBgTop, int screenBgBottom, int scrimColor,
                int panelTop, int panelBottom, int panelBorder, int panelSpecular,
                int groupBg, int groupBorder, int dividerColor,
                int rowTop, int rowBottom, int rowBorder, int rowFocusFill, int rowFocusBorder,
                int tileTop, int tileBottom, int tileBorder,
                int textPrimary, int textSecondary, int textMuted, int textFocused, int textFocusedSecondary,
                int accent, int accentFill, int accentFocusFill, int accentOnFill,
                int switchOnTrack, int switchOffTrack,
                int pillTop, int pillBottom, int pillBorder, int pillFocusFill, int pillFocusBorder,
                int pillTextRest, int pillTextFocused,
                int dockTop, int dockBottom, int dockBorder, int dockContrastBorder,
                int glassRimColor, int glassContrastRingColor, int glassGlowAlpha,
                int statusOk, int statusWarn, int statusErr) {
            this.id = id;
            this.light = light;
            this.opaque = opaque;
            this.screenBgTop = screenBgTop;
            this.screenBgBottom = screenBgBottom;
            this.scrimColor = scrimColor;
            this.panelTop = panelTop;
            this.panelBottom = panelBottom;
            this.panelBorder = panelBorder;
            this.panelSpecular = panelSpecular;
            this.groupBg = groupBg;
            this.groupBorder = groupBorder;
            this.dividerColor = dividerColor;
            this.rowTop = rowTop;
            this.rowBottom = rowBottom;
            this.rowBorder = rowBorder;
            this.rowFocusFill = rowFocusFill;
            this.rowFocusBorder = rowFocusBorder;
            this.tileTop = tileTop;
            this.tileBottom = tileBottom;
            this.tileBorder = tileBorder;
            this.textPrimary = textPrimary;
            this.textSecondary = textSecondary;
            this.textMuted = textMuted;
            this.textFocused = textFocused;
            this.textFocusedSecondary = textFocusedSecondary;
            this.accent = accent;
            this.accentFill = accentFill;
            this.accentFocusFill = accentFocusFill;
            this.accentOnFill = accentOnFill;
            this.switchOnTrack = switchOnTrack;
            this.switchOffTrack = switchOffTrack;
            this.pillTop = pillTop;
            this.pillBottom = pillBottom;
            this.pillBorder = pillBorder;
            this.pillFocusFill = pillFocusFill;
            this.pillFocusBorder = pillFocusBorder;
            this.pillTextRest = pillTextRest;
            this.pillTextFocused = pillTextFocused;
            this.dockTop = dockTop;
            this.dockBottom = dockBottom;
            this.dockBorder = dockBorder;
            this.dockContrastBorder = dockContrastBorder;
            this.glassRimColor = glassRimColor;
            this.glassContrastRingColor = glassContrastRingColor;
            this.glassGlowAlpha = glassGlowAlpha;
            this.statusOk = statusOk;
            this.statusWarn = statusWarn;
            this.statusErr = statusErr;
        }
    }

    /** tvOS 27 Dark Liquid Glass. */
    static final Palette DARK_GLASS = new Palette(
            0, false, false,
            0xFF13161E, 0xFF0A0C12, 0xB806080E,
            0xE6181C26, 0xE011141C, 0x3AFFFFFF, 0x48FFFFFF,
            0x18FFFFFF, 0x22FFFFFF, 0x20FFFFFF,
            0x1EFFFFFF, 0x12FFFFFF, 0x26FFFFFF, 0xF8FFFFFF, 0xFFFFFFFF,
            0x22FFFFFF, 0x14FFFFFF, 0x28FFFFFF,
            0xFFF4F6FA, 0xFFB0B7C6, 0xFF8C94A6, 0xFF10131A, 0xFF424A5C,
            0xFF7CB4FF, 0xFF2858C8, 0xFF3E78FF, 0xFFFFFFFF,
            0xFF30D158, 0x42FFFFFF,
            0x30FFFFFF, 0x16FFFFFF, 0x40FFFFFF, 0xF8FFFFFF, 0xFFFFFFFF,
            0xFFF6F7FB, 0xFF10131A,
            0x28FFFFFF, 0x10FFFFFF, 0x3EFFFFFF, 0x33000000,
            0xE8FFFFFF, 0x8A050810, 0x36,
            0xFF4CD964, 0xFFFFB340, 0xFFFF6961
    );

    /** tvOS 27 Dark Reduce Transparency (high-contrast opaque surfaces). */
    static final Palette DARK_OPAQUE = new Palette(
            1, false, true,
            0xFF0C0E14, 0xFF080A0F, 0xEB05070B,
            0xFF151923, 0xFF10131B, 0x62FFFFFF, 0x70FFFFFF,
            0xFF191D28, 0x44FFFFFF, 0x38FFFFFF,
            0xFF1F2430, 0xFF1B1F2A, 0x4AFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF,
            0xFF222836, 0xFF1D222E, 0x4EFFFFFF,
            0xFFFFFFFF, 0xFFD4DAE6, 0xFFADB5C6, 0xFF0A0D12, 0xFF2E3545,
            0xFF8CC0FF, 0xFF2352C4, 0xFF4482FF, 0xFFFFFFFF,
            0xFF34D85E, 0x66FFFFFF,
            0xFF232836, 0xFF1C212D, 0x66FFFFFF, 0xFFFFFFFF, 0xFFFFFFFF,
            0xFFFFFFFF, 0xFF0A0D12,
            0xFF181C26, 0xFF12151E, 0x5CFFFFFF, 0x88000000,
            0xFFFFFFFF, 0xBA000000, 0x26,
            0xFF4CD964, 0xFFFFB340, 0xFFFF6961
    );

    /** tvOS 27 Light Liquid Glass. */
    static final Palette LIGHT_GLASS = new Palette(
            2, true, false,
            0xFFEEF1F7, 0xFFDFE5EF, 0x6E0F1624,
            0xF7F8FAFD, 0xF3ECEFF7, 0x300D1420, 0xD8FFFFFF,
            0xA8FFFFFF, 0x200D1420, 0x1E0D1420,
            0xAEFFFFFF, 0x88FFFFFF, 0x220D1420, 0xFFFFFFFF, 0xB8007AFF,
            0xB8FFFFFF, 0x90FFFFFF, 0x240D1420,
            0xFF11151F, 0xFF4C5568, 0xFF667085, 0xFF0A0E17, 0xFF2B3548,
            0xFF0066E5, 0xFF0066E5, 0xFF0051CC, 0xFFFFFFFF,
            0xFF28B84E, 0x330D1420,
            0xB4FFFFFF, 0x88FFFFFF, 0x320D1420, 0xFFFFFFFF, 0xCC0D1420,
            0xFF121722, 0xFF0A0E17,
            0x9CFFFFFF, 0x72FFFFFF, 0xCCFFFFFF, 0x2C0D1420,
            0xFFFFFFFF, 0xB80A1220, 0x3A,
            0xFF1E9E46, 0xFFD97706, 0xFFD92D20
    );

    /** tvOS 27 Light Reduce Transparency (high-contrast opaque light surfaces). */
    static final Palette LIGHT_OPAQUE = new Palette(
            3, true, true,
            0xFFE9EDF4, 0xFFDCE2EC, 0xCC0E131E,
            0xFFF7F9FC, 0xFFECEFF6, 0x520D1420, 0xFFFFFFFF,
            0xFFFFFFFF, 0x3A0D1420, 0x300D1420,
            0xFFE3E8F1, 0xFFDCE2EC, 0x3E0D1420, 0xFF141923, 0xFF0066E5,
            0xFFE5EAF3, 0xFFDDE3EE, 0x400D1420,
            0xFF0E131D, 0xFF3E4658, 0xFF535D70, 0xFFFFFFFF, 0xFFD6DCE8,
            0xFF0058CC, 0xFF0058CC, 0xFF0044A3, 0xFFFFFFFF,
            0xFF1FA643, 0x4D0D1420,
            0xFFF1F4F9, 0xFFE3E8F1, 0x520D1420, 0xFF141923, 0xFF141923,
            0xFF0E131D, 0xFFFFFFFF,
            0xFFF0F3F8, 0xFFE4E9F2, 0x520D1420, 0x660D1420,
            0xFFFFFFFF, 0xDD0A101C, 0x26,
            0xFF15803D, 0xFFB45309, 0xFFB91C1C
    );

    private static LocalDate cachedSunDay;
    private static int[] cachedSunTimes;

    private TvOsTheme() {}

    static Palette palette(boolean light, boolean opaque) {
        if (light) return opaque ? LIGHT_OPAQUE : LIGHT_GLASS;
        return opaque ? DARK_OPAQUE : DARK_GLASS;
    }

    /** Normalizes any appearance preference value to dark, light, or auto (defaulting safely to dark). */
    static String normalizeAppearance(String raw) {
        if (raw == null) return APPEARANCE_DARK;
        String v = raw.trim().toLowerCase(Locale.ROOT);
        if (APPEARANCE_LIGHT.equals(v)) return APPEARANCE_LIGHT;
        if (APPEARANCE_AUTO.equals(v) || "automatic".equals(v)) return APPEARANCE_AUTO;
        return APPEARANCE_DARK;
    }

    /** Normalizes any home size preset string to default, large, custom, or empty (unset). */
    static String normalizeHomeSize(String raw) {
        if (raw == null) return "";
        String v = raw.trim().toLowerCase(Locale.ROOT);
        if (SIZE_DEFAULT.equals(v)) return SIZE_DEFAULT;
        if (SIZE_LARGE.equals(v)) return SIZE_LARGE;
        if (SIZE_CUSTOM.equals(v)) return SIZE_CUSTOM;
        return "";
    }

    /** Returns the column count implied by a preset, or fallbackColumns when custom/unset. */
    static int columnsForPreset(String preset, int fallbackColumns) {
        String p = normalizeHomeSize(preset);
        if (SIZE_DEFAULT.equals(p)) return DEFAULT_PRESET_COLUMNS;
        if (SIZE_LARGE.equals(p)) return LARGE_PRESET_COLUMNS;
        return Math.max(4, Math.min(7, fallbackColumns));
    }

    /** Resolves which preset label matches the current saved preset and effective column count. */
    static String effectiveHomeSizePreset(String savedPreset, int effectiveColumns) {
        String p = normalizeHomeSize(savedPreset);
        if (SIZE_DEFAULT.equals(p) && effectiveColumns == DEFAULT_PRESET_COLUMNS) return SIZE_DEFAULT;
        if (SIZE_LARGE.equals(p) && effectiveColumns == LARGE_PRESET_COLUMNS) return SIZE_LARGE;
        if (SIZE_CUSTOM.equals(p)) return SIZE_CUSTOM;
        if (effectiveColumns == DEFAULT_PRESET_COLUMNS) return SIZE_DEFAULT;
        if (effectiveColumns == LARGE_PRESET_COLUMNS) return SIZE_LARGE;
        return SIZE_CUSTOM;
    }

    /** Pure local day/night decision: daytime is [sunriseMin, sunsetMin). */
    static boolean isDaytime(int minuteOfDay, int sunriseMin, int sunsetMin) {
        int m = ((minuteOfDay % 1440) + 1440) % 1440;
        if (sunriseMin < sunsetMin) {
            return m >= sunriseMin && m < sunsetMin;
        }
        return m >= sunriseMin || m < sunsetMin;
    }

    /** Resolves whether the UI should render Light mode for the given appearance mode and local minute. */
    static boolean resolveLight(String appearanceMode, int minuteOfDay, int sunriseMin, int sunsetMin) {
        String mode = normalizeAppearance(appearanceMode);
        if (APPEARANCE_LIGHT.equals(mode)) return true;
        if (APPEARANCE_DARK.equals(mode)) return false;
        return isDaytime(minuteOfDay, sunriseMin, sunsetMin);
    }

    /** Milliseconds until the next local sunrise or sunset transition (always >= 1000 ms). */
    static long msUntilNextBoundary(int minuteOfDay, int secondOfMinute, int sunriseMin, int sunsetMin) {
        int nowSec = (((minuteOfDay % 1440) + 1440) % 1440) * 60 + Math.max(0, Math.min(59, secondOfMinute));
        int riseSec = (((sunriseMin % 1440) + 1440) % 1440) * 60;
        int setSec = (((sunsetMin % 1440) + 1440) % 1440) * 60;
        int dRise = riseSec - nowSec;
        if (dRise <= 0) dRise += 86400;
        int dSet = setSec - nowSec;
        if (dSet <= 0) dSet += 86400;
        int nextSec = Math.min(dRise, dSet);
        return Math.max(1000L, nextSec * 1000L);
    }

    /** Computes today's local {sunrise, sunset} in minutes from midnight (no network). */
    static int[] sunMinutes(Context ctx) {
        LocalDate today = LocalDate.now();
        if (today.equals(cachedSunDay) && cachedSunTimes != null) return cachedSunTimes;
        int[] result = new int[]{DEFAULT_SUNRISE_MIN, DEFAULT_SUNSET_MIN};
        if (ctx != null) {
            try {
                String lat = ctx.getString(R.string.latitude).trim();
                String lon = ctx.getString(R.string.longitude).trim();
                if (!lat.isEmpty() && !lon.isEmpty()) {
                    result = Sun.riseAndSet(today, Double.parseDouble(lat), Double.parseDouble(lon),
                            ZoneId.systemDefault());
                }
            } catch (Throwable ignored) {
            }
        }
        cachedSunDay = today;
        cachedSunTimes = result;
        return result;
    }

    /** Resolves the active tvOS 27 palette consistently across every visible surface. */
    static Palette resolve(Context ctx, Config cfg) {
        String mode = cfg != null ? cfg.appearance : APPEARANCE_DARK;
        boolean opaque = cfg != null && cfg.reduceTransparency;
        LocalDateTime now = LocalDateTime.now();
        int[] sun = sunMinutes(ctx);
        boolean light = resolveLight(mode, now.getHour() * 60 + now.getMinute(), sun[0], sun[1]);
        return palette(light, opaque);
    }

    /** Milliseconds until Automatic appearance would cross its next day/night boundary. */
    static long msUntilNextBoundary(Context ctx) {
        LocalDateTime now = LocalDateTime.now();
        int[] sun = sunMinutes(ctx);
        return msUntilNextBoundary(now.getHour() * 60 + now.getMinute(), now.getSecond(), sun[0], sun[1]);
    }

    static String formatVersionShort(String versionName) {
        if (versionName == null || versionName.trim().isEmpty()) return "v?";
        String trimmed = versionName.trim();
        return trimmed.startsWith("v") || trimmed.startsWith("V") ? trimmed : "v" + trimmed;
    }

    static String formatVersionFull(String versionName, long versionCode) {
        String shortLabel = formatVersionShort(versionName);
        return versionCode > 0 ? "CleanYourTV " + shortLabel + " (" + versionCode + ")" : "CleanYourTV " + shortLabel;
    }

    /** Reads installed versionName dynamically from PackageManager metadata. */
    static String versionShort(Context ctx) {
        PackageInfo pi = readPackageInfo(ctx);
        return formatVersionShort(pi != null ? pi.versionName : null);
    }

    /** Reads installed versionName & versionCode dynamically from PackageManager metadata. */
    @SuppressWarnings("deprecation")
    static String versionFull(Context ctx) {
        PackageInfo pi = readPackageInfo(ctx);
        if (pi == null) return "CleanYourTV";
        long code = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ? pi.getLongVersionCode() : pi.versionCode;
        return formatVersionFull(pi.versionName, code);
    }

    private static PackageInfo readPackageInfo(Context ctx) {
        if (ctx == null) return null;
        try {
            PackageManager pm = ctx.getPackageManager();
            if (pm == null) return null;
            return pm.getPackageInfo(ctx.getPackageName(), 0);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
