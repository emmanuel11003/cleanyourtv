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
 * Single source of truth for CleanYourTV v8.3 Native Blue palettes (Dark, Light, Automatic,
 * and Reduce Transparency opaque modes), spacing/shape tokens, home grid sizing presets,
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

    // Shared Native Blue global shape & spacing constants (defined once)
    static final int PANEL_RADIUS_DP = 22;
    static final int SETTINGS_PANEL_RADIUS_DP = 20;
    static final int DIALOG_RADIUS_DP = 18;
    static final int POPUP_RADIUS_DP = 18;
    static final int GROUP_RADIUS_DP = 16;
    static final int HOME_INFO_RADIUS_DP = 24;
    static final int DOCK_RADIUS_DP = 26;
    static final int ROW_RADIUS_DP = 12;
    static final int TILE_RADIUS_DP = 12;
    static final int SEARCH_RADIUS_DP = 12;
    static final int NOTIFICATION_RADIUS_DP = 12;
    static final int ACTION_RADIUS_DP = 10;
    static final int PILL_RADIUS_DP = 21;
    static final int MIN_ROW_HEIGHT_DP = 48;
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
        final int cardPressed;

        final int tileTop;
        final int tileBottom;
        final int tileBorder;

        final int textPrimary;
        final int textSecondary;
        final int textMuted;
        final int textDisabled;
        final int textFocused;
        final int textFocusedSecondary;

        final int iconPrimary;
        final int iconSecondary;

        final int accent;
        final int secondaryAccent;
        final int accentFill;
        final int accentFocusFill;
        final int accentOnFill;

        final int switchOnTrack;
        final int switchOffTrack;

        final int sliderTrack;
        final int sliderFill;
        final int sliderFocusedTrack;
        final int sliderFocusedFill;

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
        final int destructiveRest;
        final int destructiveFocused;

        private Palette(
                int id, boolean light, boolean opaque,
                int screenBgTop, int screenBgBottom, int scrimColor,
                int panelTop, int panelBottom, int panelBorder, int panelSpecular,
                int groupBg, int groupBorder, int dividerColor,
                int rowTop, int rowBottom, int rowBorder, int rowFocusFill, int rowFocusBorder, int cardPressed,
                int tileTop, int tileBottom, int tileBorder,
                int textPrimary, int textSecondary, int textMuted, int textDisabled,
                int textFocused, int textFocusedSecondary,
                int iconPrimary, int iconSecondary,
                int accent, int secondaryAccent, int accentFill, int accentFocusFill, int accentOnFill,
                int switchOnTrack, int switchOffTrack,
                int sliderTrack, int sliderFill, int sliderFocusedTrack, int sliderFocusedFill,
                int pillTop, int pillBottom, int pillBorder, int pillFocusFill, int pillFocusBorder,
                int pillTextRest, int pillTextFocused,
                int dockTop, int dockBottom, int dockBorder, int dockContrastBorder,
                int glassRimColor, int glassContrastRingColor, int glassGlowAlpha,
                int statusOk, int statusWarn, int statusErr,
                int destructiveRest, int destructiveFocused) {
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
            this.cardPressed = cardPressed;
            this.tileTop = tileTop;
            this.tileBottom = tileBottom;
            this.tileBorder = tileBorder;
            this.textPrimary = textPrimary;
            this.textSecondary = textSecondary;
            this.textMuted = textMuted;
            this.textDisabled = textDisabled;
            this.textFocused = textFocused;
            this.textFocusedSecondary = textFocusedSecondary;
            this.iconPrimary = iconPrimary;
            this.iconSecondary = iconSecondary;
            this.accent = accent;
            this.secondaryAccent = secondaryAccent;
            this.accentFill = accentFill;
            this.accentFocusFill = accentFocusFill;
            this.accentOnFill = accentOnFill;
            this.switchOnTrack = switchOnTrack;
            this.switchOffTrack = switchOffTrack;
            this.sliderTrack = sliderTrack;
            this.sliderFill = sliderFill;
            this.sliderFocusedTrack = sliderFocusedTrack;
            this.sliderFocusedFill = sliderFocusedFill;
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
            this.destructiveRest = destructiveRest;
            this.destructiveFocused = destructiveFocused;
        }
    }

    /** Native Blue Default Dark theme (deep navy panels + slate-blue cards + pale ice-blue focus). */
    static final Palette DARK_GLASS = new Palette(
            0, false, false,
            0xFF081827, 0xFF081827, 0x8A040E18,
            0xF20C2035, 0xF20C2035, 0x5542647E, 0x22B9F3FF,
            0xFF102A43, 0xFF294760, 0xFF294760,
            0xFF1C3953, 0xFF1C3953, 0x3342647E, 0xFFB9F3FF, 0xFFB9F3FF, 0xFF98DCEB,
            0xFF1C3953, 0xFF19364E, 0x3342647E,
            0xFFF5F9FF, 0xFFAFC9DD, 0xFF829CAE, 0xFF829CAE,
            0xFF082D3B, 0xFF123C4D,
            0xFFE4F5FF, 0xFFB5D9EE,
            0xFFB9F3FF, 0xFF70D9F0, 0xFF224B68, 0xFFB9F3FF, 0xFFF5F9FF,
            0xFF83E8FA, 0xFF456279,
            0xFF345772, 0xFFC0F5FF, 0xFF6CC5D9, 0xFF082D3B,
            0x30FFFFFF, 0x16FFFFFF, 0x40FFFFFF, 0xF8FFFFFF, 0xFFFFFFFF,
            0xFFF6F7FB, 0xFF10131A,
            0x28FFFFFF, 0x10FFFFFF, 0x3EFFFFFF, 0x33000000,
            0xE8FFFFFF, 0x8A050810, 0x36,
            0xFF7CE2B3, 0xFFFFD38C, 0xFFFFADAD,
            0xFFFFADAD, 0xFF6B141C
    );

    /** Native Blue Dark Reduce Transparency (high-contrast opaque navy surfaces). */
    static final Palette DARK_OPAQUE = new Palette(
            1, false, true,
            0xFF081827, 0xFF081827, 0xE0040E18,
            0xFF0C2035, 0xFF0C2035, 0xFF42647E, 0x33B9F3FF,
            0xFF102A43, 0xFF42647E, 0xFF294760,
            0xFF1C3953, 0xFF1C3953, 0x8842647E, 0xFFB9F3FF, 0xFFB9F3FF, 0xFF98DCEB,
            0xFF1C3953, 0xFF19364E, 0x8842647E,
            0xFFF5F9FF, 0xFFAFC9DD, 0xFF829CAE, 0xFF829CAE,
            0xFF082D3B, 0xFF123C4D,
            0xFFE4F5FF, 0xFFB5D9EE,
            0xFFB9F3FF, 0xFF70D9F0, 0xFF224B68, 0xFFB9F3FF, 0xFFF5F9FF,
            0xFF83E8FA, 0xFF456279,
            0xFF345772, 0xFFC0F5FF, 0xFF6CC5D9, 0xFF082D3B,
            0xFF232836, 0xFF1C212D, 0x66FFFFFF, 0xFFFFFFFF, 0xFFFFFFFF,
            0xFFFFFFFF, 0xFF0A0D12,
            0xFF181C26, 0xFF12151E, 0x5CFFFFFF, 0x88000000,
            0xFFFFFFFF, 0xBA000000, 0x26,
            0xFF7CE2B3, 0xFFFFD38C, 0xFFFFADAD,
            0xFFFFADAD, 0xFF6B141C
    );

    /** Native Blue Light theme. */
    static final Palette LIGHT_GLASS = new Palette(
            2, true, false,
            0xFFEDF7FC, 0xFFEDF7FC, 0x66081827,
            0xF5E1F1F9, 0xF5E1F1F9, 0x55135879, 0xAAFFFFFF,
            0xFFF5FBFF, 0xFFB7D7E7, 0xFFB7D7E7,
            0xFFD5EAF5, 0xFFD5EAF5, 0x44135879, 0xFF135879, 0xFF135879, 0xFF1B6B91,
            0xFFD5EAF5, 0xFFCDE5F2, 0x44135879,
            0xFF102D40, 0xFF41657A, 0xFF5A7D91, 0xFF7B99AA,
            0xFFFFFFFF, 0xFFD5EFFA,
            0xFF102D40, 0xFF41657A,
            0xFF126E91, 0xFF187DA0, 0xFF126E91, 0xFF135879, 0xFFFFFFFF,
            0xFF187DA0, 0xFF9ABED1,
            0xFFB7D7E7, 0xFF187DA0, 0xFF2B779A, 0xFFB9F3FF,
            0xB4FFFFFF, 0x88FFFFFF, 0x320D1420, 0xFFFFFFFF, 0xCC0D1420,
            0xFF121722, 0xFF0A0E17,
            0x9CFFFFFF, 0x72FFFFFF, 0xCCFFFFFF, 0x2C0D1420,
            0xFFFFFFFF, 0xB80A1220, 0x3A,
            0xFF1E8E5A, 0xFFC27803, 0xFFC83232,
            0xFFC83232, 0xFFFFD6D6
    );

    /** Native Blue Light Reduce Transparency (high-contrast opaque light surfaces). */
    static final Palette LIGHT_OPAQUE = new Palette(
            3, true, true,
            0xFFEDF7FC, 0xFFEDF7FC, 0xCC081827,
            0xFFE1F1F9, 0xFFE1F1F9, 0x88135879, 0xFFFFFFFF,
            0xFFF5FBFF, 0xFF8AB5CA, 0xFFB7D7E7,
            0xFFD5EAF5, 0xFFD5EAF5, 0x66135879, 0xFF135879, 0xFF135879, 0xFF1B6B91,
            0xFFD5EAF5, 0xFFCDE5F2, 0x66135879,
            0xFF102D40, 0xFF41657A, 0xFF5A7D91, 0xFF7B99AA,
            0xFFFFFFFF, 0xFFD5EFFA,
            0xFF102D40, 0xFF41657A,
            0xFF126E91, 0xFF187DA0, 0xFF126E91, 0xFF135879, 0xFFFFFFFF,
            0xFF187DA0, 0xFF9ABED1,
            0xFFB7D7E7, 0xFF187DA0, 0xFF2B779A, 0xFFB9F3FF,
            0xFFF1F4F9, 0xFFE3E8F1, 0x520D1420, 0xFF141923, 0xFF141923,
            0xFF0E131D, 0xFFFFFFFF,
            0xFFF0F3F8, 0xFFE4E9F2, 0x520D1420, 0x660D1420,
            0xFFFFFFFF, 0xDD0A101C, 0x26,
            0xFF1E8E5A, 0xFFC27803, 0xFFC83232,
            0xFFC83232, 0xFFFFD6D6
    );

    private static final class SunCache {
        final LocalDate day;
        final int[] times;

        SunCache(LocalDate day, int[] times) {
            this.day = day;
            this.times = times;
        }
    }

    private static volatile SunCache sunCache;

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

    /** Resolves sunrise/sunset minutes safely from string coordinates, falling back cleanly at polar latitudes. */
    static int[] resolveSunMinutes(LocalDate date, String latRaw, String lonRaw, ZoneId zone) {
        int[] fallback = new int[]{DEFAULT_SUNRISE_MIN, DEFAULT_SUNSET_MIN};
        if (date == null || latRaw == null || lonRaw == null || zone == null) return fallback;
        try {
            String lat = latRaw.trim();
            String lon = lonRaw.trim();
            if (!lat.isEmpty() && !lon.isEmpty()) {
                int[] computed = Sun.riseAndSet(date, Double.parseDouble(lat), Double.parseDouble(lon), zone);
                if (computed != null && computed.length >= 2) return computed;
            }
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    /** Computes today's local {sunrise, sunset} in minutes from midnight (no network). */
    static int[] sunMinutes(Context ctx) {
        LocalDate today = LocalDate.now();
        SunCache cached = sunCache;
        if (cached != null && today.equals(cached.day)) return cached.times;
        int[] result = new int[]{DEFAULT_SUNRISE_MIN, DEFAULT_SUNSET_MIN};
        if (ctx != null) {
            try {
                result = resolveSunMinutes(today, ctx.getString(R.string.latitude),
                        ctx.getString(R.string.longitude), ZoneId.systemDefault());
            } catch (Throwable ignored) {
            }
        }
        sunCache = new SunCache(today, result);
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

    static String formatReleaseName(String versionName) {
        return "CleanYourTV " + formatVersionShort(versionName) + " \u2014 Native Blue";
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

    /** Returns the normalized build resolution profile ("1080p" or "4K"). */
    static String resolutionProfile(Context ctx) {
        if (ctx == null) return DisplayProfile.PROFILE_1080P;
        try {
            return DisplayProfile.normalizeProfile(ctx.getResources().getString(R.string.build_resolution_profile));
        } catch (Throwable ignored) {
            return DisplayProfile.PROFILE_1080P;
        }
    }

    /** Reads installed versionName, versionCode, and active edition profile ("1080p" or "4K"). */
    static String versionFullWithProfile(Context ctx) {
        return versionFull(ctx) + " \u00b7 " + resolutionProfile(ctx);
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
