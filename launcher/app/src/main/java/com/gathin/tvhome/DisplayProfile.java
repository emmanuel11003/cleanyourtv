package com.gathin.tvhome;

/**
 * Pure-JVM helpers for the 1080p and 4K launcher editions: validates resolution labels and computes
 * physical tile banner / app icon decode caps scaled from the active build tier.
 */
final class DisplayProfile {
    static final String PROFILE_1080P = "1080p";
    static final String PROFILE_4K = "4K";

    static final int DEFAULT_MAX_TILE_W_1080P = 440;
    static final int DEFAULT_MAX_TILE_H_1080P = 248;
    static final int DEFAULT_MAX_ICON_1080P = 160;

    static final class Spec {
        final String resolutionProfile;
        final int wallpaperMaxDecodeWidth;
        final int wallpaperMaxDecodeHeight;
        final int tileMaxWidthPx;
        final int tileMaxHeightPx;
        final int iconMaxSidePx;
        final boolean tileDownscaleRgb565;

        Spec(String resolutionProfile, int wallpaperMaxDecodeWidth, int wallpaperMaxDecodeHeight,
             int tileMaxWidthPx, int tileMaxHeightPx, int iconMaxSidePx, boolean tileDownscaleRgb565) {
            this.resolutionProfile = normalizeProfile(resolutionProfile);
            this.wallpaperMaxDecodeWidth = wallpaperMaxDecodeWidth > 0 ? wallpaperMaxDecodeWidth : 1920;
            this.wallpaperMaxDecodeHeight = wallpaperMaxDecodeHeight > 0 ? wallpaperMaxDecodeHeight : 1080;
            this.tileMaxWidthPx = tileMaxWidthPx >= 160 ? tileMaxWidthPx : DEFAULT_MAX_TILE_W_1080P;
            this.tileMaxHeightPx = tileMaxHeightPx >= 90 ? tileMaxHeightPx : DEFAULT_MAX_TILE_H_1080P;
            this.iconMaxSidePx = iconMaxSidePx >= 96 ? iconMaxSidePx : DEFAULT_MAX_ICON_1080P;
            this.tileDownscaleRgb565 = tileDownscaleRgb565;
        }
    }

    private DisplayProfile() {
    }

    static String normalizeProfile(String raw) {
        if (raw == null) return PROFILE_1080P;
        String t = raw.trim();
        if ("4k".equalsIgnoreCase(t) || "2160p".equalsIgnoreCase(t) || "uhd".equalsIgnoreCase(t) || "uhd4k".equalsIgnoreCase(t)) {
            return PROFILE_4K;
        }
        return PROFILE_1080P;
    }

    static boolean is4kProfile(String raw) {
        return PROFILE_4K.equals(normalizeProfile(raw));
    }

    static int clampTileWidth(int computedTileW, int maxCapPx) {
        int cap = maxCapPx >= 160 ? maxCapPx : DEFAULT_MAX_TILE_W_1080P;
        return Math.max(160, Math.min(cap, computedTileW));
    }

    static int clampTileHeight(int computedTileH, int maxCapPx) {
        int cap = maxCapPx >= 90 ? maxCapPx : DEFAULT_MAX_TILE_H_1080P;
        return Math.max(90, Math.min(cap, computedTileH));
    }

    static int clampIconSide(float density, int maxCapPx) {
        int cap = maxCapPx >= 96 ? maxCapPx : DEFAULT_MAX_ICON_1080P;
        float d = density > 0f ? density : 2f;
        return Math.max(96, Math.min(cap, Math.round(64f * d)));
    }
}
