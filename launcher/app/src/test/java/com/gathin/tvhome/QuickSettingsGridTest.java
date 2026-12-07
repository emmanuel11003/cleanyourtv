package com.gathin.tvhome;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Pure-JVM unit tests for the Quick Settings two-column grid planner, Now Playing focus omission,
 * Edit Controls restoration, and single-column checklist focus wiring.
 */
public class QuickSettingsGridTest {

    private static final int HEADER = 100;
    private static final int MEDIA_OPEN = 200;
    private static final int MEDIA_PLAY = 201;
    private static final int MEDIA_NEXT = 202;
    private static final int NOTIF = 300;
    private static final int FOOTER = 400;

    @Test
    public void rearrangeSkipsHiddenTilesAndKeepsNotificationStripFixed() {
        List<String> order = QuickSettingsPrefs.decodeOrder("");
        Set<String> hidden = new HashSet<>(Arrays.asList("inputs", "+show_stats"));
        assertFalse(QuickSettingsGrid.move(order, hidden, "screensaver", -1));
        assertFalse(QuickSettingsGrid.move(order, hidden, "inputs", 1));
        assertFalse(QuickSettingsGrid.move(order, hidden, "notifications", -1));
        assertFalse(QuickSettingsGrid.move(order, hidden, "show_stats", 1));
        assertTrue(QuickSettingsGrid.move(order, hidden, "screensaver", 1));
        assertEquals(Arrays.asList("display", "inputs", "screensaver"), order.subList(0, 3));
        assertTrue(QuickSettingsGrid.move(order, hidden, "show_stats", -1));
        List<String> restored = QuickSettingsPrefs.decodeOrder(String.join(",", order));
        assertEquals(order, restored);
        List<String> visible = QuickSettingsGrid.visibleTilesInDisplayOrder(hidden, restored);
        assertEquals("display", visible.get(0));
        assertEquals("notifications", visible.get(visible.size() - 1));
        assertEquals("show_stats", visible.get(visible.size() - 3));
        assertTrue(QuickSettingsGrid.move(restored, hidden, "screensaver", -1));
        assertEquals("screensaver", restored.get(0));
    }

    @Test
    public void savedOrderIgnoresStaleAndDuplicateIdsAndAddsMissingTiles() {
        List<String> order = QuickSettingsPrefs.decodeOrder("wifi,obsolete,notifications,wifi,display");
        assertEquals(Arrays.asList("wifi", "display"), order.subList(0, 2));
        assertEquals(QuickSettingsPrefs.ALL_TILES.size(), order.size());
        assertTrue(order.containsAll(QuickSettingsPrefs.ALL_TILES));
        assertEquals("notifications", order.get(order.size() - 1));
        assertEquals(QuickSettingsGrid.visibleTilesInDisplayOrder(Collections.emptySet()),
                QuickSettingsGrid.visibleTilesInDisplayOrder(Collections.emptySet(), QuickSettingsPrefs.decodeOrder("")));
    }

    @Test
    public void optionalSwitchesRoundTripWithoutChangingOldChoices() {
        Set<String> choices = new HashSet<>(QuickSettingsPrefs.decodeSet("wifi,unknown"));
        assertEquals(18, new HashSet<>(QuickSettingsPrefs.ALL_TILES).size());
        for (QuickToggle toggle : QuickToggle.values()) {
            assertFalse(QuickSettingsPrefs.isTileVisible(choices, toggle.key));
            assertTrue(QuickSettingsPrefs.updateVisibility(choices, toggle.key, true));
            assertFalse(QuickSettingsPrefs.updateVisibility(choices, toggle.key, true));
        }
        choices = QuickSettingsPrefs.decodeSet(QuickSettingsPrefs.encodeSet(choices));
        assertEquals(16, QuickSettingsGrid.primaryTiles(choices).size());
        assertFalse(QuickSettingsPrefs.isTileVisible(choices, QuickSettingsPrefs.TILE_WIFI));
        for (QuickToggle toggle : QuickToggle.values()) {
            assertTrue(QuickSettingsPrefs.isTileVisible(choices, toggle.key));
            assertTrue(QuickSettingsPrefs.updateVisibility(choices, toggle.key, false));
        }
        assertEquals(QuickSettingsPrefs.decodeSet("wifi,unknown"), choices);
    }

    @Test
    public void rearrangeFocusRestoresAndAllEightSwitchesShareKeys() {
        List<String> order = QuickSettingsPrefs.decodeOrder(
                QuickToggle.STATS.key + ",screensaver," + QuickToggle.SOUNDS.key);
        Set<String> choices = new HashSet<>(QuickSettingsPrefs.decodeSet("+" + QuickToggle.STATS.key));
        assertTrue(QuickSettingsGrid.move(order, choices, "screensaver", -1));
        List<String> visible = QuickSettingsGrid.visibleTilesInDisplayOrder(choices, order);
        assertEquals("screensaver", visible.get(0));
        assertEquals(QuickToggle.STATS.key, visible.get(1));
        assertEquals("screensaver", QuickSettingsGrid.resolveRestoreTileId("screensaver", visible, order));
        assertEquals(8, QuickToggle.values().length);
        assertEquals(UiFeedback.KEY_UI_SOUNDS, QuickToggle.SOUNDS.key);
        assertEquals("always_show_names", QuickToggle.NAMES.key);
        assertEquals("show_greeting", QuickToggle.GREETING.key);
        assertEquals("wallpaper_captions", QuickToggle.CAPTIONS.key);
        assertEquals("ambient_glow", QuickToggle.DOCK.key);
        assertEquals("app_glow", QuickToggle.FOCUS.key);
        assertEquals("show_network_pill", QuickToggle.NETWORK.key);
        assertEquals("show_stats", QuickToggle.STATS.key);
    }

    @Test
    public void defaultTilesVisibleIncompleteLastRowNavigation() {
        Set<String> hidden = Collections.emptySet();
        List<String> primary = QuickSettingsGrid.primaryTiles(hidden);
        assertEquals(9, primary.size());
        assertFalse(primary.contains(QuickSettingsPrefs.TILE_NOTIFICATIONS));
        assertTrue(QuickSettingsGrid.isNotificationsVisible(hidden));

        List<String> display = QuickSettingsGrid.visibleTilesInDisplayOrder(hidden);
        assertEquals(10, display.size());
        assertEquals(QuickSettingsPrefs.TILE_NOTIFICATIONS, display.get(display.size() - 1));

        int[] grid = {1, 2, 3, 4, 5, 6, 7, 8, 9};
        Map<Integer, QuickSettingsGrid.FocusLinks> links =
                QuickSettingsGrid.computeGridFocus(HEADER, new int[0], grid, NOTIF, FOOTER, false);

        // Header links straight to row 0 col 0 when media is hidden
        assertEquals(1, links.get(HEADER).down);
        assertEquals(HEADER, links.get(1).up);
        assertEquals(HEADER, links.get(2).up);

        // Horizontal pairs and clamping at edges (including incomplete row 4 tile 9)
        assertEquals(1, links.get(1).left);
        assertEquals(2, links.get(1).right);
        assertEquals(1, links.get(2).left);
        assertEquals(2, links.get(2).right);
        assertEquals(7, links.get(8).left);
        assertEquals(8, links.get(8).right);
        assertEquals(9, links.get(9).left);
        assertEquals(9, links.get(9).right);

        // Vertical column traversal + incomplete final row fallback (tile 8 -> down -> tile 9)
        assertEquals(3, links.get(1).down);
        assertEquals(5, links.get(3).down);
        assertEquals(7, links.get(5).down);
        assertEquals(9, links.get(7).down);
        assertEquals(9, links.get(8).down);
        assertEquals(7, links.get(9).up);

        // Notifications strip & footer reachability
        assertEquals(NOTIF, links.get(9).down);
        assertEquals(9, links.get(NOTIF).up);
        assertEquals(FOOTER, links.get(NOTIF).down);
        assertEquals(NOTIF, links.get(FOOTER).up);
    }

    @Test
    public void oneHiddenTileMakesCompleteLastRow() {
        Set<String> hidden = new HashSet<>(Collections.singletonList(QuickSettingsPrefs.TILE_DISPLAY));
        List<String> primary = QuickSettingsGrid.primaryTiles(hidden);
        assertEquals(8, primary.size());
        assertFalse(primary.contains(QuickSettingsPrefs.TILE_DISPLAY));

        int[] grid = {1, 2, 3, 4, 5, 6, 7, 8};
        Map<Integer, QuickSettingsGrid.FocusLinks> links =
                QuickSettingsGrid.computeGridFocus(HEADER, null, grid, NOTIF, FOOTER, false);

        assertEquals(NOTIF, links.get(7).down);
        assertEquals(NOTIF, links.get(8).down);
        assertEquals(7, links.get(NOTIF).up);
    }

    @Test
    public void notificationsHiddenConnectsBottomRowToFooter() {
        int[] grid = {1, 2, 3, 4, 5, 6, 7, 8, 9};
        Map<Integer, QuickSettingsGrid.FocusLinks> links =
                QuickSettingsGrid.computeGridFocus(HEADER, null, grid, 0, FOOTER, false);

        assertFalse(links.containsKey(NOTIF));
        assertEquals(FOOTER, links.get(9).down);
        assertEquals(9, links.get(FOOTER).up);
    }

    @Test
    public void onlyNotificationsVisibleWiresHeaderToNotificationsToFooter() {
        Map<Integer, QuickSettingsGrid.FocusLinks> links =
                QuickSettingsGrid.computeGridFocus(HEADER, null, new int[0], NOTIF, FOOTER, false);

        assertEquals(NOTIF, links.get(HEADER).down);
        assertEquals(HEADER, links.get(NOTIF).up);
        assertEquals(FOOTER, links.get(NOTIF).down);
        assertEquals(NOTIF, links.get(FOOTER).up);
    }

    @Test
    public void allTilesHiddenConnectsHeaderDirectlyToFooter() {
        Map<Integer, QuickSettingsGrid.FocusLinks> links =
                QuickSettingsGrid.computeGridFocus(HEADER, null, new int[0], 0, FOOTER, false);

        assertEquals(FOOTER, links.get(HEADER).down);
        assertEquals(HEADER, links.get(FOOTER).up);
        assertNull(QuickSettingsGrid.resolveRestoreTileId(
                QuickSettingsPrefs.TILE_WIFI, Collections.emptyList(), QuickSettingsPrefs.ALL_TILES));
    }

    @Test
    public void nowPlayingVisibleVsHiddenUpdatesFocusLinks() {
        int[] grid = {1, 2, 3, 4};
        int[] media = {MEDIA_OPEN, MEDIA_PLAY, MEDIA_NEXT};

        Map<Integer, QuickSettingsGrid.FocusLinks> withMedia =
                QuickSettingsGrid.computeGridFocus(HEADER, media, grid, NOTIF, FOOTER, false);
        assertEquals(MEDIA_OPEN, withMedia.get(HEADER).down);
        assertEquals(HEADER, withMedia.get(MEDIA_OPEN).up);
        assertEquals(MEDIA_PLAY, withMedia.get(MEDIA_OPEN).right);
        assertEquals(MEDIA_NEXT, withMedia.get(MEDIA_PLAY).right);
        assertEquals(MEDIA_NEXT, withMedia.get(MEDIA_NEXT).right);
        assertEquals(1, withMedia.get(MEDIA_OPEN).down);
        assertEquals(2, withMedia.get(MEDIA_PLAY).down);
        assertEquals(2, withMedia.get(MEDIA_NEXT).down);
        assertEquals(MEDIA_OPEN, withMedia.get(1).up);
        assertEquals(MEDIA_PLAY, withMedia.get(2).up);

        Map<Integer, QuickSettingsGrid.FocusLinks> withoutMedia =
                QuickSettingsGrid.computeGridFocus(HEADER, new int[0], grid, NOTIF, FOOTER, false);
        assertFalse(withoutMedia.containsKey(MEDIA_OPEN));
        assertFalse(withoutMedia.containsKey(MEDIA_PLAY));
        assertEquals(1, withoutMedia.get(HEADER).down);
        assertEquals(HEADER, withoutMedia.get(1).up);
        assertEquals(HEADER, withoutMedia.get(2).up);
    }

    @Test
    public void rtlSwapsLeftAndRightWithinGridAndMediaRows() {
        int[] grid = {1, 2, 3};
        int[] media = {MEDIA_OPEN, MEDIA_PLAY, MEDIA_NEXT};
        Map<Integer, QuickSettingsGrid.FocusLinks> rtlLinks =
                QuickSettingsGrid.computeGridFocus(HEADER, media, grid, NOTIF, FOOTER, true);

        assertEquals(2, rtlLinks.get(1).left);
        assertEquals(1, rtlLinks.get(1).right);
        assertEquals(2, rtlLinks.get(2).left);
        assertEquals(1, rtlLinks.get(2).right);
        assertEquals(3, rtlLinks.get(3).left);
        assertEquals(3, rtlLinks.get(3).right);

        assertEquals(MEDIA_PLAY, rtlLinks.get(MEDIA_OPEN).left);
        assertEquals(MEDIA_OPEN, rtlLinks.get(MEDIA_OPEN).right);
        assertEquals(MEDIA_NEXT, rtlLinks.get(MEDIA_PLAY).left);
        assertEquals(MEDIA_OPEN, rtlLinks.get(MEDIA_PLAY).right);
    }

    @Test
    public void resolveRestoreTileIdReturnsOriginWhenVisibleOtherwiseClosestNeighbor() {
        List<String> allVisible = QuickSettingsGrid.visibleTilesInDisplayOrder(Collections.emptySet());
        assertEquals(QuickSettingsPrefs.TILE_WIFI,
                QuickSettingsGrid.resolveRestoreTileId(QuickSettingsPrefs.TILE_WIFI, allVisible, QuickSettingsPrefs.ALL_TILES));

        List<String> wifiHidden = QuickSettingsGrid.visibleTilesInDisplayOrder(
                new HashSet<>(Collections.singletonList(QuickSettingsPrefs.TILE_WIFI)));
        assertEquals(QuickSettingsPrefs.TILE_BLUETOOTH,
                QuickSettingsGrid.resolveRestoreTileId(QuickSettingsPrefs.TILE_WIFI, wifiHidden, QuickSettingsPrefs.ALL_TILES));

        List<String> firstHidden = QuickSettingsGrid.visibleTilesInDisplayOrder(
                new HashSet<>(Collections.singletonList(QuickSettingsPrefs.TILE_SCREENSAVER)));
        assertEquals(QuickSettingsPrefs.TILE_INPUTS,
                QuickSettingsGrid.resolveRestoreTileId(QuickSettingsPrefs.TILE_SCREENSAVER, firstHidden, QuickSettingsPrefs.ALL_TILES));

        List<String> tailHidden = QuickSettingsGrid.visibleTilesInDisplayOrder(
                new HashSet<>(Arrays.asList(QuickSettingsPrefs.TILE_BOOST_RAM, QuickSettingsPrefs.TILE_NOTIFICATIONS)));
        assertEquals(QuickSettingsPrefs.TILE_REARRANGE,
                QuickSettingsGrid.resolveRestoreTileId(QuickSettingsPrefs.TILE_BOOST_RAM, tailHidden, QuickSettingsPrefs.ALL_TILES));
    }

    @Test
    public void computeEditListFocusWiresSingleColumnVertically() {
        int[] rows = {10, 11, 12};
        Map<Integer, QuickSettingsGrid.FocusLinks> links =
                QuickSettingsGrid.computeEditListFocus(HEADER, rows, FOOTER);

        assertEquals(10, links.get(HEADER).down);
        assertEquals(HEADER, links.get(10).up);
        assertEquals(11, links.get(10).down);
        assertEquals(10, links.get(10).left);
        assertEquals(10, links.get(10).right);
        assertEquals(12, links.get(11).down);
        assertEquals(FOOTER, links.get(12).down);
        assertEquals(12, links.get(FOOTER).up);
    }
}
