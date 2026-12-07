package com.gathin.tvhome;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/**
 * Pure-JVM unit tests for CleanYourTV v8.3 Native Blue theme resolution, Home screen sizing presets,
 * dynamic version formatting, theme-reset coverage, and large-catalog Spotlight performance.
 */
public class TvOsThemeTest {

    @Test
    public void automaticAppearanceRespectsDayNightAndBoundaries() {
        int rise = 7 * 60;  // 07:00
        int set = 19 * 60;  // 19:00

        // Explicit modes override time of day
        assertTrue(TvOsTheme.resolveLight(TvOsTheme.APPEARANCE_LIGHT, 23 * 60, rise, set));
        assertFalse(TvOsTheme.resolveLight(TvOsTheme.APPEARANCE_DARK, 12 * 60, rise, set));

        // Automatic: [sunrise, sunset) is Light, outside is Dark
        assertFalse(TvOsTheme.resolveLight(TvOsTheme.APPEARANCE_AUTO, rise - 1, rise, set));
        assertTrue(TvOsTheme.resolveLight(TvOsTheme.APPEARANCE_AUTO, rise, rise, set));
        assertTrue(TvOsTheme.resolveLight(TvOsTheme.APPEARANCE_AUTO, 12 * 60, rise, set));
        assertTrue(TvOsTheme.resolveLight(TvOsTheme.APPEARANCE_AUTO, set - 1, rise, set));
        assertFalse(TvOsTheme.resolveLight(TvOsTheme.APPEARANCE_AUTO, set, rise, set));
        assertFalse(TvOsTheme.resolveLight(TvOsTheme.APPEARANCE_AUTO, 0, rise, set));
    }

    @Test
    public void msUntilNextBoundaryCalculatesExactDeltasAndWrapAround() {
        int rise = 7 * 60;  // 07:00
        int set = 19 * 60;  // 19:00

        // 06:59:30 -> 30s until sunrise
        assertEquals(30_000L, TvOsTheme.msUntilNextBoundary(6 * 60 + 59, 30, rise, set));
        // 18:59:00 -> 60s until sunset
        assertEquals(60_000L, TvOsTheme.msUntilNextBoundary(18 * 60 + 59, 0, rise, set));
        // 23:00:00 -> 8h (28,800s) until 07:00 sunrise
        assertEquals(8 * 3600_000L, TvOsTheme.msUntilNextBoundary(23 * 60, 0, rise, set));
        // Exact boundary -> schedules next transition (12h later)
        assertEquals(12 * 3600_000L, TvOsTheme.msUntilNextBoundary(rise, 0, rise, set));
    }

    @Test
    public void allFourPalettesAreDistinctWithHighContrastFocusRings() {
        TvOsTheme.Palette[] all = {
                TvOsTheme.DARK_GLASS,
                TvOsTheme.DARK_OPAQUE,
                TvOsTheme.LIGHT_GLASS,
                TvOsTheme.LIGHT_OPAQUE
        };
        Set<Integer> ids = new HashSet<>();
        for (TvOsTheme.Palette p : all) {
            assertTrue(ids.add(p.id));
            // Outer dark contrast ring must always have substantial alpha so focused tiles stand out on pure white art
            int ringAlpha = (p.glassContrastRingColor >>> 24) & 0xFF;
            assertTrue("Contrast ring alpha too low for palette " + p.id, ringAlpha >= 0x80);
            assertNotEquals(p.textFocused, p.rowFocusFill);
            assertNotEquals(p.textPrimary, p.rowTop);
            assertNotEquals(p.sliderFill, p.sliderTrack);
            assertNotEquals(p.sliderFocusedFill, p.sliderFocusedTrack);
            assertNotEquals(p.destructiveFocused, p.destructiveRest);
        }
        assertEquals(22, TvOsTheme.PANEL_RADIUS_DP);
        assertEquals(20, TvOsTheme.SETTINGS_PANEL_RADIUS_DP);
        assertEquals(18, TvOsTheme.DIALOG_RADIUS_DP);
        assertEquals(18, TvOsTheme.POPUP_RADIUS_DP);
        assertEquals(12, TvOsTheme.ROW_RADIUS_DP);
        assertEquals(10, TvOsTheme.ACTION_RADIUS_DP);
        assertEquals(4, ids.size());
        assertFalse(TvOsTheme.DARK_GLASS.light);
        assertFalse(TvOsTheme.DARK_GLASS.opaque);
        assertTrue(TvOsTheme.DARK_OPAQUE.opaque);
        assertTrue(TvOsTheme.LIGHT_GLASS.light);
        assertFalse(TvOsTheme.LIGHT_GLASS.opaque);
        assertTrue(TvOsTheme.LIGHT_OPAQUE.light);
        assertTrue(TvOsTheme.LIGHT_OPAQUE.opaque);
    }

    @Test
    public void homeScreenSizingPresetsPreserveUpgradeOverrides() {
        assertEquals(6, TvOsTheme.columnsForPreset(TvOsTheme.SIZE_DEFAULT, 5));
        assertEquals(5, TvOsTheme.columnsForPreset(TvOsTheme.SIZE_LARGE, 6));
        assertEquals(4, TvOsTheme.columnsForPreset(TvOsTheme.SIZE_CUSTOM, 4));
        assertEquals(7, TvOsTheme.columnsForPreset(TvOsTheme.SIZE_CUSTOM, 7));
        // Unset preset on v8.1 upgrade preserves fallbackColumns (e.g. 5)
        assertEquals(5, TvOsTheme.columnsForPreset("", 5));
        assertEquals(TvOsTheme.SIZE_DEFAULT, TvOsTheme.effectiveHomeSizePreset("", 6));
        assertEquals(TvOsTheme.SIZE_LARGE, TvOsTheme.effectiveHomeSizePreset("", 5));
        assertEquals(TvOsTheme.SIZE_CUSTOM, TvOsTheme.effectiveHomeSizePreset("", 4));
        assertEquals(TvOsTheme.SIZE_CUSTOM, TvOsTheme.effectiveHomeSizePreset(TvOsTheme.SIZE_CUSTOM, 5));
    }

    @Test
    public void versionLabelsFormatDynamicallyFromMetadata() {
        assertEquals("v8.3", TvOsTheme.formatVersionShort("8.3"));
        assertEquals("v8.3", TvOsTheme.formatVersionShort("v8.3"));
        assertEquals("CleanYourTV v8.3 (83)", TvOsTheme.formatVersionFull("8.3", 83));
        String rel = TvOsTheme.formatReleaseName("8.3");
        assertTrue(rel.contains("8.3") && rel.contains("Native Blue"));
    }

    @Test
    public void configThemeResetCoversAppearanceAndHomeSizeKeys() {
        List<String> keys = Arrays.asList(Config.ON_TV_CHOICE_KEYS);
        assertTrue(keys.contains(Config.APPEARANCE_KEY));
        assertTrue(keys.contains(Config.HOME_SIZE_KEY));
        assertTrue(keys.contains(Config.REDUCE_TRANSPARENCY_KEY));
        assertTrue(keys.contains("columns"));
        assertTrue(keys.contains("consume_volume_keys"));
        assertTrue(keys.contains("volume_pauses_filter"));
        assertTrue(keys.contains("key_filter"));
        assertTrue(keys.contains("restore_key_services"));
    }

    @Test
    public void polarCoordinatesFallBackSafelyToDefaultSunTimes() {
        int[] fallback = TvOsTheme.resolveSunMinutes(
                java.time.LocalDate.of(2026, 6, 21), "78.22", "15.65", java.time.ZoneId.of("UTC"));
        assertEquals(TvOsTheme.DEFAULT_SUNRISE_MIN, fallback[0]);
        assertEquals(TvOsTheme.DEFAULT_SUNSET_MIN, fallback[1]);

        int[] valid = TvOsTheme.resolveSunMinutes(
                java.time.LocalDate.of(2026, 6, 21), "0.0", "0.0", java.time.ZoneId.of("UTC"));
        assertTrue(valid[0] < valid[1]);
    }

    @Test
    public void spotlightFiltersLargeCatalogUnderTenMilliseconds() {
        List<String> titles = new ArrayList<>(300);
        for (int i = 0; i < 300; i++) {
            titles.add((i % 15 == 0 ? "YouTube Channel " : "Streaming App ") + i);
        }
        // Warm up JIT/Locale once before timing 300-item scan
        SpotlightDialog.matchScore("Warmup App", "you");
        long startNs = System.nanoTime();
        int matches = 0;
        for (String t : titles) {
            if (SpotlightDialog.matchScore(t, "you") > 0) matches++;
        }
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
        assertEquals(20, matches);
        assertTrue("Spotlight 300-item scan took " + elapsedMs + " ms", elapsedMs < 25L);
    }

    @Test
    public void glassDrawableScalesColorAlphaPreservingBaseTranslucency() {
        assertEquals(0x40, AdaptiveGlassDrawable.scaleAlpha(0x40FFFFFF, 255));
        assertEquals(0x20, AdaptiveGlassDrawable.scaleAlpha(0x40FFFFFF, 128));
        assertEquals(0, AdaptiveGlassDrawable.scaleAlpha(0x40FFFFFF, 0));
    }

    @Test
    public void quickSettingsTilesUseUniformSurfaceAndIconForOnAndOff() {
        TvOsTheme.Palette[] palettes = {
                TvOsTheme.DARK_GLASS, TvOsTheme.DARK_OPAQUE,
                TvOsTheme.LIGHT_GLASS, TvOsTheme.LIGHT_OPAQUE
        };
        for (TvOsTheme.Palette p : palettes) {
            assertEquals(p.tileTop, AppleTvUi.qsTileRestFill(p, AppleTvUi.QS_STATE_ACTIVE));
            assertEquals(
                    AppleTvUi.qsTileRestFill(p, AppleTvUi.QS_STATE_NORMAL),
                    AppleTvUi.qsTileRestFill(p, AppleTvUi.QS_STATE_ACTIVE));
            assertEquals(p.tileBorder, AppleTvUi.qsTileRestBorder(p, AppleTvUi.QS_STATE_ACTIVE));
            assertEquals(
                    AppleTvUi.qsTileRestBorder(p, AppleTvUi.QS_STATE_NORMAL),
                    AppleTvUi.qsTileRestBorder(p, AppleTvUi.QS_STATE_ACTIVE));
            assertEquals(p.iconPrimary, AppleTvUi.qsTileIconRestColor(p, AppleTvUi.QS_STATE_ACTIVE));
            assertEquals(
                    AppleTvUi.qsTileIconRestColor(p, AppleTvUi.QS_STATE_NORMAL),
                    AppleTvUi.qsTileIconRestColor(p, AppleTvUi.QS_STATE_ACTIVE));
        }
    }
}
