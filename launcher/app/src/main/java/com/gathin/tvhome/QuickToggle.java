package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;

/** Direct switches share the same keys and resolved defaults as Launcher Settings. */
enum QuickToggle {
    SOUNDS(UiFeedback.KEY_UI_SOUNDS, R.id.tileUiSounds, R.string.set_interface_sounds, R.drawable.ic_music),
    NAMES("always_show_names", R.id.tileNames, R.string.qs_app_names, R.drawable.ic_apps),
    GREETING("show_greeting", R.id.tileGreeting, R.string.qs_greeting, R.drawable.ic_timer),
    CAPTIONS("wallpaper_captions", R.id.tileCaptions, R.string.qs_captions, R.drawable.ic_picture),
    DOCK("ambient_glow", R.id.tileDockGlow, R.string.qs_dock_glow, R.drawable.ic_dock),
    FOCUS("app_glow", R.id.tileFocusGlow, R.string.qs_focus_glow, R.drawable.ic_apps_pill),
    NETWORK("show_network_pill", R.id.tileNetworkButton, R.string.qs_network_button, R.drawable.ic_ethernet),
    STATS("show_stats", R.id.tileStats, R.string.qs_stats, R.drawable.ic_info);

    final String key;
    final int viewId;
    final int label;
    final int icon;

    QuickToggle(String key, int viewId, int label, int icon) {
        this.key = key;
        this.viewId = viewId;
        this.label = label;
        this.icon = icon;
    }

    static QuickToggle find(String id) {
        if (id == null) return null;
        switch (id) {
            case UiFeedback.KEY_UI_SOUNDS: return SOUNDS;
            case "always_show_names": return NAMES;
            case "show_greeting": return GREETING;
            case "wallpaper_captions": return CAPTIONS;
            case "ambient_glow": return DOCK;
            case "app_glow": return FOCUS;
            case "show_network_pill": return NETWORK;
            case "show_stats": return STATS;
            default: return null;
        }
    }

    boolean enabled(Context context, Config config) {
        switch (this) {
            case SOUNDS: return UiFeedback.isSoundsEnabled(context);
            case NAMES: return config.alwaysShowNames;
            case GREETING: return config.showGreeting;
            case CAPTIONS: return config.wallpaperCaptions;
            case DOCK: return config.ambientGlow;
            case FOCUS: return config.appGlow;
            case NETWORK: return config.showNetworkPill;
            case STATS: return config.showStats;
            default: throw new AssertionError(this);
        }
    }

    void setEnabled(Context context, boolean enabled) {
        SharedPreferences prefs = context.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit().putBoolean(key, enabled);
        if (this != SOUNDS) {
            long revision = prefs.getLong(Config.SETTINGS_REVISION_KEY, 0L);
            editor.putLong(Config.SETTINGS_REVISION_KEY, revision + 1);
        }
        editor.apply();
        if (this == SOUNDS) UiFeedback.refresh(context);
        Config.invalidateCache();
    }
}
