package com.gathin.tvhome;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DisplayProfileTest {
    @Test
    public void normalizeProfileDistinguishes1080pAnd4k() {
        assertEquals(DisplayProfile.PROFILE_1080P, DisplayProfile.normalizeProfile(null));
        assertEquals(DisplayProfile.PROFILE_1080P, DisplayProfile.normalizeProfile(""));
        assertEquals(DisplayProfile.PROFILE_1080P, DisplayProfile.normalizeProfile("1080p"));
        assertEquals(DisplayProfile.PROFILE_4K, DisplayProfile.normalizeProfile("4k"));
        assertEquals(DisplayProfile.PROFILE_4K, DisplayProfile.normalizeProfile("4K"));
        assertEquals(DisplayProfile.PROFILE_4K, DisplayProfile.normalizeProfile("uhd4k"));
        assertTrue(DisplayProfile.is4kProfile("2160p"));
        assertFalse(DisplayProfile.is4kProfile("1080p"));
    }

    @Test
    public void wallpaperTargetBoundsRespectsEditionCap() {
        // 4K UI running 1080p APK clamps wallpaper memory decode to 1920x1080.
        assertArrayEquals(new int[]{1920, 1080}, WallpaperSize.targetBounds(3840, 2160, 1920, 1080));
        // 4K UI running 4K APK unlocks full 3840x2160 UHD decoding.
        assertArrayEquals(new int[]{3840, 2160}, WallpaperSize.targetBounds(3840, 2160, 3840, 2160));
        // 1080p surface running 4K APK keeps sharp 1920x1080 target instead of wasting upscaled pixels.
        assertArrayEquals(new int[]{1920, 1080}, WallpaperSize.targetBounds(1920, 1080, 3840, 2160));
        // Uninitialized display metrics fall back to edition defaults.
        assertArrayEquals(new int[]{3840, 2160}, WallpaperSize.targetBounds(0, 0, 3840, 2160));
    }

    @Test
    public void tileAndIconClampsScaleFor4kWhileProtecting1080p() {
        // 1080p caps at 440x248 tiles and 160px icons
        assertEquals(440, DisplayProfile.clampTileWidth(600, 440));
        assertEquals(248, DisplayProfile.clampTileHeight(340, 248));
        assertEquals(160, DisplayProfile.clampIconSide(3.0f, 160));

        // 4K edition allows up to 880x496 banners and 320px icons
        assertEquals(600, DisplayProfile.clampTileWidth(600, 880));
        assertEquals(338, DisplayProfile.clampTileHeight(338, 496));
        assertEquals(256, DisplayProfile.clampIconSide(4.0f, 320));
        assertEquals(880, DisplayProfile.clampTileWidth(1000, 880));
        assertEquals(320, DisplayProfile.clampIconSide(6.0f, 320));
    }

    @Test
    public void displaySpecNormalizesInvalidInputs() {
        DisplayProfile.Spec spec = new DisplayProfile.Spec("uhd", 0, -1, 10, 10, 10, false);
        assertEquals("4K", spec.resolutionProfile);
        assertEquals(1920, spec.wallpaperMaxDecodeWidth);
        assertEquals(1080, spec.wallpaperMaxDecodeHeight);
        assertEquals(440, spec.tileMaxWidthPx);
        assertEquals(248, spec.tileMaxHeightPx);
        assertEquals(160, spec.iconMaxSidePx);
        assertFalse(spec.tileDownscaleRgb565);
    }

    @Test
    public void wallpaperDefaultChoiceLeavesCollectionIntact() {
        assertEquals(null, WallpaperRotation.chosen(
                java.util.Collections.emptyList(), null, WallpaperRotation.CHOICE_DEFAULT));
    }
}
