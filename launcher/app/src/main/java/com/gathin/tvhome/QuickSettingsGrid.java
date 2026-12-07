package com.gathin.tvhome;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java layout and D-pad focus planner for Quick Settings' two-column grid and Edit Controls list.
 * Kept free of Android framework dependencies so every navigation edge can be verified in JVM unit tests.
 */
final class QuickSettingsGrid {
    static final int COLUMNS = 2;

    static final class FocusLinks {
        final int left;
        final int right;
        final int up;
        final int down;

        FocusLinks(int left, int right, int up, int down) {
            this.left = left;
            this.right = right;
            this.up = up;
            this.down = down;
        }
    }

    private QuickSettingsGrid() {
    }

    /** Visible primary grid tile IDs in canonical order, keeping Notifications for its dedicated strip. */
    static List<String> primaryTiles(Set<String> hidden) {
        return primaryTiles(hidden, QuickSettingsPrefs.ALL_TILES);
    }

    static List<String> primaryTiles(Set<String> hidden, List<String> order) {
        List<String> out = new ArrayList<>();
        for (String id : order) {
            if (QuickSettingsPrefs.TILE_NOTIFICATIONS.equals(id)) continue;
            if (QuickSettingsPrefs.isTileVisible(hidden, id)) {
                out.add(id);
            }
        }
        return Collections.unmodifiableList(out);
    }

    /** Swap adjacent visible controls, leaving hidden positions and the notification strip intact. */
    static boolean move(List<String> order, Set<String> hidden, String id, int step) {
        List<String> visible = primaryTiles(hidden, order);
        int from = visible.indexOf(id);
        if (from < 0 || (step != -1 && step != 1)) return false;
        int to = from + step;
        if (to < 0 || to >= visible.size()) return false;
        Collections.swap(order, order.indexOf(id), order.indexOf(visible.get(to)));
        return true;
    }

    static boolean isNotificationsVisible(Set<String> hidden) {
        return QuickSettingsPrefs.isTileVisible(hidden, QuickSettingsPrefs.TILE_NOTIFICATIONS);
    }

    /** Full display order matching what the user sees on the panel: 2-column primary grid followed by Notifications. */
    static List<String> visibleTilesInDisplayOrder(Set<String> hidden) {
        return visibleTilesInDisplayOrder(hidden, QuickSettingsPrefs.ALL_TILES);
    }

    static List<String> visibleTilesInDisplayOrder(Set<String> hidden, List<String> order) {
        List<String> out = new ArrayList<>(primaryTiles(hidden, order));
        if (isNotificationsVisible(hidden)) {
            out.add(QuickSettingsPrefs.TILE_NOTIFICATIONS);
        }
        return Collections.unmodifiableList(out);
    }

    /**
     * Resolves which tile should regain focus after Edit Controls closes: the originating tile if still visible,
     * otherwise the closest visible neighbor in {@code allTiles} (preferring the following tile on ties).
     */
    static String resolveRestoreTileId(String originId, List<String> visibleDisplayOrder, List<String> allTiles) {
        if (visibleDisplayOrder == null || visibleDisplayOrder.isEmpty()) return null;
        if (originId != null && visibleDisplayOrder.contains(originId)) return originId;
        int originIdx = (originId != null && allTiles != null) ? allTiles.indexOf(originId) : -1;
        if (originIdx < 0) return visibleDisplayOrder.get(0);

        String best = visibleDisplayOrder.get(0);
        int bestDist = Integer.MAX_VALUE;
        int bestIdx = -1;
        for (String candidate : visibleDisplayOrder) {
            int idx = allTiles.indexOf(candidate);
            int dist = idx >= 0 ? Math.abs(idx - originIdx) : Integer.MAX_VALUE;
            if (dist < bestDist || (dist == bestDist && idx > originIdx && bestIdx <= originIdx)) {
                bestDist = dist;
                bestIdx = idx;
                best = candidate;
            }
        }
        return best;
    }

    /**
     * Computes D-pad focus links for the two-column Quick Settings overlay.
     * Pass {@code mediaIds} as empty/null when Now Playing is hidden, and {@code notificationsId = 0} when hidden.
     */
    static Map<Integer, FocusLinks> computeGridFocus(
            int headerId,
            int[] mediaIds,
            int[] gridIds,
            int notificationsId,
            int footerId,
            boolean rtl) {
        Map<Integer, FocusLinks> out = new LinkedHashMap<>();
        boolean mediaVisible = mediaIds != null && mediaIds.length > 0;
        int g = gridIds != null ? gridIds.length : 0;
        int lastRow = g > 0 ? (g - 1) / COLUMNS : -1;

        int belowHeader = mediaVisible
                ? mediaIds[0]
                : (g > 0 ? gridIds[0] : (notificationsId != 0 ? notificationsId : footerId));
        out.put(headerId, new FocusLinks(headerId, headerId, headerId, belowHeader));

        if (mediaVisible) {
            int mediaCol0Down = g > 0 ? gridIds[0] : (notificationsId != 0 ? notificationsId : footerId);
            int mediaCol1Down = g >= 2 ? gridIds[1] : (g > 0 ? gridIds[0] : (notificationsId != 0 ? notificationsId : footerId));
            for (int m = 0; m < mediaIds.length; m++) {
                int start = m > 0 ? mediaIds[m - 1] : mediaIds[m];
                int end = m + 1 < mediaIds.length ? mediaIds[m + 1] : mediaIds[m];
                int left = rtl ? end : start;
                int right = rtl ? start : end;
                int down = m == 0 ? mediaCol0Down : mediaCol1Down;
                out.put(mediaIds[m], new FocusLinks(left, right, headerId, down));
            }
        }

        for (int i = 0; i < g; i++) {
            int row = i / COLUMNS;
            int col = i % COLUMNS;
            int start = col == 1 ? gridIds[i - 1] : gridIds[i];
            int end = (col == 0 && i + 1 < g) ? gridIds[i + 1] : gridIds[i];
            int left = rtl ? end : start;
            int right = rtl ? start : end;

            int up;
            if (row > 0) {
                up = gridIds[i - COLUMNS];
            } else if (mediaVisible) {
                int mediaCol = col == 0 ? 0 : Math.min(1, mediaIds.length - 1);
                up = mediaIds[mediaCol];
            } else {
                up = headerId;
            }

            int down;
            if (row < lastRow) {
                int target = i + COLUMNS;
                down = target < g ? gridIds[target] : gridIds[g - 1];
            } else {
                down = notificationsId != 0 ? notificationsId : footerId;
            }

            out.put(gridIds[i], new FocusLinks(left, right, up, down));
        }

        int bottomGridFocus = g > 0
                ? gridIds[lastRow * COLUMNS]
                : (mediaVisible ? mediaIds[0] : headerId);

        if (notificationsId != 0) {
            out.put(notificationsId, new FocusLinks(notificationsId, notificationsId, bottomGridFocus, footerId));
        }

        int aboveFooter = notificationsId != 0 ? notificationsId : bottomGridFocus;
        out.put(footerId, new FocusLinks(footerId, footerId, aboveFooter, footerId));
        return out;
    }

    /** Computes vertical single-column D-pad focus links for Edit Controls mode. */
    static Map<Integer, FocusLinks> computeEditListFocus(int headerId, int[] rowIds, int footerId) {
        Map<Integer, FocusLinks> out = new LinkedHashMap<>();
        int n = rowIds != null ? rowIds.length : 0;
        out.put(headerId, new FocusLinks(headerId, headerId, headerId, n > 0 ? rowIds[0] : footerId));
        for (int i = 0; i < n; i++) {
            int id = rowIds[i];
            int up = i > 0 ? rowIds[i - 1] : headerId;
            int down = i + 1 < n ? rowIds[i + 1] : footerId;
            out.put(id, new FocusLinks(id, id, up, down));
        }
        int aboveFooter = n > 0 ? rowIds[n - 1] : headerId;
        out.put(footerId, new FocusLinks(footerId, footerId, aboveFooter, footerId));
        return out;
    }
}
