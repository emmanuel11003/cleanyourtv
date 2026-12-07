package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Persists user visibility choices for Quick Settings optional tiles in {@link Config#SETTINGS_NAME}
 * so they survive restarts and participate in {@link SettingsBackup}.
 * Original tiles use hidden IDs. New switches use +key for explicit opt-in in the same backup field.
 */
final class QuickSettingsPrefs {
    static final String TILE_SCREENSAVER = "screensaver";
    static final String TILE_INPUTS = "inputs";
    static final String TILE_DISPLAY = "display";
    static final String TILE_SOUND = "sound";
    static final String TILE_WIFI = "wifi";
    static final String TILE_BLUETOOTH = "bluetooth";
    static final String TILE_SLEEP_TIMER = "sleep_timer";
    static final String TILE_REARRANGE = "rearrange";
    static final String TILE_NOTIFICATIONS = "notifications";
    static final String TILE_BOOST_RAM = "boost_ram";

    static final List<String> DEFAULT_TILES = Collections.unmodifiableList(Arrays.asList(
            TILE_SCREENSAVER,
            TILE_INPUTS,
            TILE_DISPLAY,
            TILE_SOUND,
            TILE_WIFI,
            TILE_BLUETOOTH,
            TILE_SLEEP_TIMER,
            TILE_REARRANGE,
            TILE_NOTIFICATIONS,
            TILE_BOOST_RAM
    ));

    static final List<String> ALL_TILES;
    private static final List<String> CANONICAL_ORDER;
    static {
        List<String> tiles = new ArrayList<>(DEFAULT_TILES);
        for (QuickToggle toggle : QuickToggle.values()) tiles.add(toggle.key);
        ALL_TILES = Collections.unmodifiableList(tiles);
        List<String> ordered = new ArrayList<>(tiles);
        ordered.remove(TILE_NOTIFICATIONS);
        ordered.add(TILE_NOTIFICATIONS);
        CANONICAL_ORDER = Collections.unmodifiableList(ordered);
    }

    private QuickSettingsPrefs() {}

    static List<String> loadOrder(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
        return decodeOrder(prefs.getString(Config.QS_TILE_ORDER_KEY, ""));
    }

    // Keep unknown, duplicate or missing IDs from older backups out of the rendered grid.
    static List<String> decodeOrder(String saved) {
        if (saved == null || saved.trim().isEmpty()) return new ArrayList<>(CANONICAL_ORDER);
        Set<String> order = new LinkedHashSet<>(decodeSet(saved));
        order.retainAll(ALL_TILES);
        order.addAll(ALL_TILES);
        order.remove(TILE_NOTIFICATIONS);
        order.add(TILE_NOTIFICATIONS);
        return new ArrayList<>(order);
    }

    static void saveOrder(Context ctx, List<String> order) {
        ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE).edit()
                .putString(Config.QS_TILE_ORDER_KEY, encodeSet(new LinkedHashSet<>(order))).apply();
    }

    static Set<String> loadHiddenTiles(Context ctx) {
        if (ctx == null) return Collections.emptySet();
        SharedPreferences prefs = ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
        return decodeSet(prefs.getString(Config.QS_HIDDEN_TILES_KEY, ""));
    }

    static boolean isTileVisible(Set<String> hiddenTiles, String tileId) {
        if (tileId == null || tileId.isEmpty()) return false;
        if (QuickToggle.find(tileId) != null) {
            return hiddenTiles != null && hiddenTiles.contains("+" + tileId);
        }
        return hiddenTiles == null || !hiddenTiles.contains(tileId);
    }

    static boolean isTileVisible(Context ctx, String tileId) {
        return isTileVisible(loadHiddenTiles(ctx), tileId);
    }

    static void setTileVisible(Context ctx, String tileId, boolean visible) {
        if (ctx == null || tileId == null || tileId.isEmpty()) return;
        SharedPreferences prefs = ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
        Set<String> hidden = new LinkedHashSet<>(decodeSet(prefs.getString(Config.QS_HIDDEN_TILES_KEY, "")));
        if (!updateVisibility(hidden, tileId, visible)) return;
        prefs.edit()
                .putString(Config.QS_HIDDEN_TILES_KEY, encodeSet(hidden))
                .apply();
    }

    static boolean updateVisibility(Set<String> choices, String id, boolean visible) {
        boolean optIn = QuickToggle.find(id) != null;
        String token = optIn ? "+" + id : id;
        return visible == optIn ? choices.add(token) : choices.remove(token);
    }

    static void resetDefaults(Context ctx) {
        if (ctx == null) return;
        SharedPreferences prefs = ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
        prefs.edit()
                .remove(Config.QS_HIDDEN_TILES_KEY)
                .remove(Config.QS_TILE_ORDER_KEY)
                .apply();
    }

    static int visibleTileCount(Set<String> hiddenTiles) {
        int count = 0;
        for (String id : ALL_TILES) {
            if (isTileVisible(hiddenTiles, id)) count++;
        }
        return count;
    }

    static Set<String> decodeSet(String raw) {
        if (raw == null || raw.trim().isEmpty()) return Collections.emptySet();
        Set<String> out = new LinkedHashSet<>();
        for (String token : raw.split("[,\\n]")) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty()) out.add(trimmed);
        }
        return out;
    }

    static String encodeSet(Set<String> hidden) {
        if (hidden == null || hidden.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String id : hidden) {
            if (id == null) continue;
            String t = id.trim();
            if (t.isEmpty()) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(t);
        }
        return sb.toString();
    }
}
