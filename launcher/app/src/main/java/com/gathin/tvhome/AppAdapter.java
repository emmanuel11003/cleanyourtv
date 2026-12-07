package com.gathin.tvhome;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * App tiles. The first {@link MainActivity#COLUMNS} positions are the pinned dock (favourites, fixed order,
 * then empty slots up to a full row, see {@link DockSlots}), then the module cards the owner chose to show
 * (by label), the rest is alphabetical.
 */
public class AppAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    interface TileListener {
        void onTileFocused(int position, View card);

        /** Called for a D-pad direction key on a tile. Return true when handled (focus stays put). */
        boolean onTileVerticalKey(int position, int keyCode);

        void onLibraryRequested();
        void onLibraryFocused();
        /** Hold OK on a tile: the activity shows the tile menu (move, remove from Home, app info). */
        void onTileLongPress(int position, View card);
        void onLibraryUp();
        /** A tile whose launch_actions entry is "input:<id>": switch to that TV input instead of opening an app. */
        void onOpenInput(String inputId);
        default void onAppLaunching(View card) {}
        default void onAppLaunchCancelled() {}
    }

    static final class Entry {
        static final int APP = 0, HOME_SETTINGS = 1, CARD = 2, EMPTY = 3;

        final int kind;
        final String label;
        final ComponentName component;
        final String pkg;
        final String key;
        Drawable banner;
        Drawable icon;
        /** Deferred off-screen art decode fields: null once banner/icon are resolved. */
        volatile ResolveInfo pendingResolveInfo;
        boolean pendingUniform;
        String pendingCustomBanner;
        String pendingArtKey;
        /** Text under the tile when it is focused in the grid: the label, plus the caption for a card. */
        final String name;
        /** Ambient glow colour; 0 until sampled from the banner, or the card's accent from the start. */
        volatile int ambient;
        /** uniform_tiles card fill, top and bottom colour; null until sampled from the icon. */
        volatile int[] backdrop;
        Drawable backdropDrawable;

        Entry(String label, ComponentName component, Drawable banner, Drawable icon) {
            this(APP, label, component, banner, icon, null, 0);
        }

        Entry(int kind, String label, ComponentName component, Drawable banner, Drawable icon, String caption, int accent) {
            this.kind = kind;
            this.label = label;
            this.component = component;
            this.pkg = component.getPackageName();
            this.key = component.flattenToShortString();
            this.banner = banner;
            this.icon = icon;
            this.name = caption == null ? label : label + " \u00B7 " + caption;
            this.ambient = accent;
        }
    }

    private static final class CachedArt {
        final Bitmap bannerBmp;
        final Bitmap iconBmp;
        final int bytes;
        volatile int ambient;

        CachedArt(Bitmap bannerBmp, Bitmap iconBmp) {
            this.bannerBmp = bannerBmp;
            this.iconBmp = iconBmp;
            this.bytes = allocationBytes(bannerBmp) + allocationBytes(iconBmp);
        }

        private static int allocationBytes(Bitmap b) {
            if (b == null || b.isRecycled()) return 0;
            return b.getAllocationByteCount();
        }
    }

    /**
     * Reuses already-decoded RGB_565/clamped tile bitmaps & ambient colours across Settings/reorder
     * reloads so returning to Home avoids re-decoding every APK PNG on the main thread. Cleared on
     * package installs/updates and background memory pressure, bounded by both item count and bytes.
     */
    private static final int ART_CACHE_MAX = 48;
    private static final int ART_CACHE_MAX_BYTES = 4 * 1024 * 1024;
    private static int artCacheBytes = 0;
    private static final LinkedHashMap<String, CachedArt> ART_CACHE =
            new LinkedHashMap<>(32, 0.75f, true);

    static void clearArtCache() {
        synchronized (ART_CACHE) {
            ART_CACHE.clear();
            artCacheBytes = 0;
        }
    }

    private static CachedArt getCachedArt(String key) {
        synchronized (ART_CACHE) {
            return ART_CACHE.get(key);
        }
    }

    private static void putCachedArt(String key, CachedArt value) {
        synchronized (ART_CACHE) {
            CachedArt prev = ART_CACHE.remove(key);
            if (prev != null) artCacheBytes = Math.max(0, artCacheBytes - prev.bytes);
            artCacheBytes += value.bytes;
            ART_CACHE.put(key, value);
            Iterator<Map.Entry<String, CachedArt>> it = ART_CACHE.entrySet().iterator();
            while ((ART_CACHE.size() > ART_CACHE_MAX || artCacheBytes > ART_CACHE_MAX_BYTES) && it.hasNext()) {
                CachedArt old = it.next().getValue();
                it.remove();
                if (old != null) artCacheBytes = Math.max(0, artCacheBytes - old.bytes);
            }
        }
    }

    private static Bitmap bitmapOf(Drawable d) {
        if (d instanceof BitmapDrawable) {
            Bitmap b = ((BitmapDrawable) d).getBitmap();
            if (b != null && !b.isRecycled()) return b;
        }
        return null;
    }

    private static Drawable wrapBitmap(Context ctx, Bitmap b) {
        if (b == null || b.isRecycled()) return null;
        BitmapDrawable bd = new BitmapDrawable(ctx.getResources(), b);
        bd.setFilterBitmap(true);
        return bd;
    }

    private static final DecelerateInterpolator DECEL_1_0 = new DecelerateInterpolator(1.0f);
    private static final DecelerateInterpolator DECEL_1_5 = new DecelerateInterpolator(1.5f);
    private static final OvershootInterpolator OVERSHOOT_ADVANCED = new OvershootInterpolator(0.7f);
    private static final OvershootInterpolator OVERSHOOT_STANDARD = new OvershootInterpolator(1.6f);
    private static final OvershootInterpolator OVERSHOOT_ZERO = new OvershootInterpolator(0f);

    private static final ViewOutlineProvider SHARED_CARD_OUTLINE_PROVIDER = new ViewOutlineProvider() {
        @Override
        public void getOutline(View view, Outline outline) {
            float density = view.getResources().getDisplayMetrics().density;
            outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), cornerRadius(view.getWidth(), density));
        }
    };

    static final float FOCUS_SCALE = 1.10f;
    /** Design size of a tile (dp); tiles shrink from here when the columns don't fit, see tileWidthPx. */
    static final float DESIGN_W_DP = 180f, DESIGN_H_DP = 101f;

    /**
     * Tile width for a grid of this inner width: the cell minus room for the focus zoom and the glass
     * highlight, capped at the design size so 4 columns on a 1080p TV look exactly as before.
     */
    static int tileWidthPx(int innerWidthPx, int columns, float density) {
        int design = Math.round(DESIGN_W_DP * density);
        if (innerWidthPx <= 0 || columns <= 0) return design;
        int cell = innerWidthPx / columns;
        int fit = (int) ((cell - 12 * density) / FOCUS_SCALE);
        return Math.max(Math.round(80 * density), Math.min(design, fit));
    }

    static int tileHeightPx(int tileWidthPx) {
        return Math.round(tileWidthPx * DESIGN_H_DP / DESIGN_W_DP);
    }

    /** Height of one grid item: the tile, the name label under it and the item's own padding. */
    static int itemHeightPx(int tileHeightPx, float density) {
        return itemHeightPx(tileHeightPx, true, density);
    }

    /** The same for either layout: the plain grid (dock_row false) uses the compact spacing. */
    static int itemHeightPx(int tileHeightPx, boolean dockRow, float density) {
        return tileHeightPx + Math.round((dockRow ? ITEM_EXTRA_DP : COMPACT_ITEM_EXTRA_DP) * density);
    }

    /**
     * dock_row false: 4dp padding above and below, a 4dp gap and a 20dp name label, and 16dp kept under the last
     * row. The plain grid fits more rows on the screen, and with item_app.xml's roomier spacing the tiles came
     * out small with wide gaps between them.
     */
    static final float COMPACT_ITEM_EXTRA_DP = 4 + 4 + 4 + 20;
    static final float COMPACT_BOTTOM_ROOM_DP = 16;

    /** item_app.xml: 8dp padding above and below, a 7dp gap and the 22dp name label under the tile. */
    static final float ITEM_EXTRA_DP = 45;
    /** DockDecoration's offsets above and below the dock row. */
    static final float DOCK_EXTRA_DP = 6 + 12;
    /** Room kept under the last row rows_below_dock asks for (MainActivity places the dock with the same). */
    static final float BOTTOM_ROOM_DP = 30;
    /** Room kept above the dock for the dock title (48sp hero name plus its 40dp gap) when dock_title is on. */
    static final float TITLE_ROOM_DP = 104;
    /** dock_row false: room above the first row for its zoom and glass (MainActivity places the grid with it). */
    static final float TOP_ROOM_DP = 12;

    /**
     * Tile width that fits the columns across and, with rows_below_dock > 0, the dock (with its title above it,
     * if shown) plus that many rows down the grid's height; the smaller wins. With rows_below_dock = 0, or before
     * the grid has a height, only the width counts, as before. Without this, 2 or 3 rows below the dock did not
     * fit: the dock was pushed to the top and its title drew over the clock. With dock_row false there is no band
     * or title to make room for: the first row plus rows_below_dock rows fit under a small top margin.
     */
    static int tileWidthPx(int innerWidthPx, int gridHeightPx, int columns, int rowsBelowDock, boolean dockTitle,
                           boolean dockRow, float density) {
        int w = tileWidthPx(innerWidthPx, columns, density);
        if (gridHeightPx <= 0 || rowsBelowDock <= 0) return w;
        float reserved = (dockRow ? DOCK_EXTRA_DP + BOTTOM_ROOM_DP + (dockTitle ? TITLE_ROOM_DP : 0)
                : TOP_ROOM_DP + COMPACT_BOTTOM_ROOM_DP) * density;
        float perItem = (gridHeightPx - reserved) / (rowsBelowDock + 1);
        float tileH = perItem - (dockRow ? ITEM_EXTRA_DP : COMPACT_ITEM_EXTRA_DP) * density;
        int byHeight = Math.round(tileH * DESIGN_W_DP / DESIGN_H_DP);
        // Shrink at most to MIN_HEIGHT_FIT of the width-only size. Below that the tiles look lost in their wide
        // columns (2 rows under a titled dock came out at 80dp); the rows that still don't fit run off the bottom
        // and scroll, and MainActivity keeps the title's room above the dock.
        return Math.max(Math.max(Math.round(80 * density), Math.round(w * MIN_HEIGHT_FIT)), Math.min(w, byHeight));
    }

    /** The smallest share of the width-only tile size that fitting rows_below_dock into the height may go to. */
    static final float MIN_HEIGHT_FIT = 0.85f;

    private final Context ctx;
    private final int rowsBelowDock;
    private final boolean dockTitle;
    /** The owner's saved order (reorder button, Order): key -> rank. Empty when there is none or it no longer applies. */
    private Map<String, Integer> savedRanks = Collections.emptyMap();
    /** Dock size recorded with the saved order (Order.docked), or -1: then dock_apps says which tiles are docked. */
    private int savedDocked = -1;
    /** Reorder mode: no empty dock slots, so every position holds a tile that can move. */
    private boolean reordering;
    /** Stable key of the tile currently picked up in reorder mode, or null. */
    private String carriedKey;
    private final TileListener listener;
    private final int dockSize;
    private int tileNameColor = Color.WHITE;
    private boolean tileNameShadow;
    /** config dock_row: false makes the dock apps the first tiles of one plain grid (names shown, no empty slots). */
    private final boolean dockRow;
    /** config single_row: tiles sit in one sideways row, each as wide as a grid column would be. */
    private final boolean singleRow;
    /** config always_show_names: the alpha of an unfocused tile's name (0 hides it). */
    private final float restNameAlpha;
    /** cinematic_home: only then does a launch record the last-opened app the shelf uses. */
    private final boolean cinematic;
    /** Dock order (config.xml dock_apps, or a theme's config.json). */
    private final List<String> favourites;
    /** Grid apps fill the dock slots dock_apps leaves free (config.xml, fill_dock). */
    private final boolean fillDock;
    /** Dock apps found at the last reload, and the empty slots after them. */
    private int docked, emptySlots;
    /** Never shown as tiles (res/values/config.xml, hidden_apps). */
    private final Set<String> hidden;
    /** Apps pre-seeded into the App library's "added" set (config.xml library_apps); empty by default. */
    private final Set<String> libraryPreload;
    private final boolean animations;
    private final boolean advancedEffects;
    private final boolean showLibrary;
    /** Packages with a leanback entry at the last reload(): their tiles launch with the leanback category. */
    private Set<String> leanbackPackages = new HashSet<>();
    private final boolean showHomeSettings;
    /** Calmer motion for weak GPUs (config.xml, reduced_motion): no overshoot, shorter fades. */
    private final boolean reducedMotion;
    /** The focus zoom may overshoot (config.xml, focus_overshoot). */
    private final boolean focusOvershoot;
    /** Package to the action its tile sends instead of the start screen (config.xml, launch_actions). */
    private final Map<String, String> launchActions;
    /** Hold OK opens the activity's tile menu (config.xml, tile_menu); false opens App info, as before. */
    private final boolean tileMenu;
    /** Tile names and bundled banners that replace the app's own (config.xml, app_labels and app_banners). */
    private final Map<String, String> appLabels, appBanners;
    /** Every app tile is its icon on a card tinted from that icon, never its banner (config.xml, uniform_tiles). */
    private final boolean uniformTiles;
    private final int tileMaxWidthPx;
    private final int tileMaxHeightPx;
    private final int iconMaxSidePx;
    private final boolean tileDownscaleRgb565;
    /** Packages drawn from their icon and name even when they have a banner (config.xml icon_tiles). */
    private final Set<String> iconTiles;
    final float density;
    final float liftTranslationY;
    final float liftTranslationZ;
    private final List<Entry> items = new ArrayList<>();
    private final Set<String> itemPackages = new HashSet<>();
    private final Map<String, Long> stableIds = new HashMap<>();
    private long nextStableId = 1L;
    private volatile int reloadGeneration;
    private int measuredTileW;
    private int measuredTileH;
    private int measuredInnerW;
    final AppLaunchController launchController = new AppLaunchController();

    AppAdapter(Context ctx, TileListener listener, int dockSize, Config cfg) {
        this.ctx = ctx;
        this.listener = listener;
        this.density = ctx.getResources().getDisplayMetrics().density;
        this.liftTranslationY = -4f * density;
        this.liftTranslationZ = 8f * density;
        this.dockSize = dockSize;
        this.favourites = cfg.dockApps;
        this.fillDock = cfg.fillDock;
        this.hidden = new HashSet<>(cfg.hiddenApps);
        this.libraryPreload = new HashSet<>(cfg.libraryApps);
        this.animations = cfg.animations;
        this.advancedEffects = cfg.animations && cfg.advancedEffects;
        this.showHomeSettings = cfg.showHomeSettingsShortcut;
        this.showLibrary = LibraryApps.showPill(cfg.appLibrary, cfg.libraryButton, cfg.showLibraryPill);
        this.reducedMotion = cfg.reducedMotion;
        this.focusOvershoot = cfg.focusOvershoot;
        this.rowsBelowDock = cfg.rowsBelowDock;
        this.dockTitle = cfg.dockTitle;
        this.dockRow = cfg.dockRow;
        this.singleRow = cfg.singleRow;
        this.restNameAlpha = cfg.alwaysShowNames ? 1f : 0f;
        this.cinematic = cfg.cinematicHome;
        this.launchActions = cfg.launchActions;
        this.iconTiles = new HashSet<>(Arrays.asList(ctx.getResources().getStringArray(R.array.icon_tiles)));
        this.tileMenu = cfg.tileMenu;
        this.appLabels = cfg.appLabels;
        this.appBanners = cfg.appBanners;
        this.uniformTiles = cfg.uniformTiles;
        this.tileMaxWidthPx = cfg.displayProfile.tileMaxWidthPx;
        this.tileMaxHeightPx = cfg.displayProfile.tileMaxHeightPx;
        this.iconMaxSidePx = cfg.displayProfile.iconMaxSidePx;
        this.tileDownscaleRgb565 = cfg.displayProfile.tileDownscaleRgb565;
        // Tiles keep their identity across reload(), so a focused tile stays on its app instead of
        // its view being rebound to whatever app now sits in that slot.
        setHasStableIds(true);
    }

    /**
     * Rebuilds the tiles. A shown module card stands in for every tile of its package (same component,
     * so focus follows it); hidden_apps wins over a card, and a card's package in dock_apps takes that slot.
     */
    private static final Object PAYLOAD_ART = new Object();
    private int lastTargetTileW = 320;
    private int lastTargetTileH = 180;
    private int lastTargetIconSide = 128;

    private String artKeyFor(ComponentName component, boolean useUniform, String customBanner, int tileW, int tileH) {
        return component.flattenToShortString() + "|" + (useUniform ? "u" : "b")
                + "|" + tileW + "x" + tileH + "|" + (tileDownscaleRgb565 ? 565 : 8888)
                + "|" + (customBanner != null ? customBanner : "");
    }

    /** Shared decode path used by both visible Frame-1 binding and deferred IO precomputation. */
    private boolean resolveEntryArt(PackageManager pm, Entry e, int targetTileW, int targetTileH, int targetIconSide,
                                    Drawable[] outBannerIcon, int[] outAmbient) {
        ResolveInfo ri;
        boolean useUniform;
        String customBanner;
        String artKey;
        synchronized (e) {
            ri = e.pendingResolveInfo;
            if (ri == null) return false;
            useUniform = e.pendingUniform;
            customBanner = e.pendingCustomBanner;
            artKey = e.pendingArtKey;
        }
        CachedArt cached = artKey != null ? getCachedArt(artKey) : null;
        if (cached != null && ((cached.bannerBmp != null && !cached.bannerBmp.isRecycled())
                || (cached.iconBmp != null && !cached.iconBmp.isRecycled()))) {
            Drawable banner = wrapBitmap(ctx, cached.bannerBmp);
            Drawable icon = banner == null ? wrapBitmap(ctx, cached.iconBmp) : null;
            outBannerIcon[0] = banner;
            outBannerIcon[1] = icon;
            outAmbient[0] = cached.ambient;
            return true;
        }
        Drawable banner = null;
        if (!useUniform) {
            banner = bundledBanner(customBanner);
            if (banner == null) banner = iconTiles.contains(e.pkg)
                    ? iconBanner(ri.loadIcon(pm), targetTileW, targetTileH)
                    : loadBanner(pm, ri);
        }
        Drawable icon = banner == null ? ri.loadIcon(pm) : null;
        banner = optimizeDrawable(ctx, banner, targetTileW, targetTileH, tileDownscaleRgb565);
        icon = optimizeDrawable(ctx, icon, targetIconSide, targetIconSide, tileDownscaleRgb565);
        Bitmap bBmp = bitmapOf(banner);
        Bitmap iBmp = bitmapOf(icon);
        if (artKey != null && (bBmp != null || iBmp != null)) {
            putCachedArt(artKey, new CachedArt(bBmp, iBmp));
        }
        outBannerIcon[0] = banner;
        outBannerIcon[1] = icon;
        outAmbient[0] = 0;
        return true;
    }

    private void decodeEntryArt(PackageManager pm, Entry e, int targetTileW, int targetTileH, int targetIconSide) {
        Drawable[] pair = new Drawable[2];
        int[] amb = new int[1];
        if (!resolveEntryArt(pm, e, targetTileW, targetTileH, targetIconSide, pair, amb)) return;
        synchronized (e) {
            if (e.pendingResolveInfo == null) return;
            e.banner = pair[0];
            e.icon = pair[1];
            if (amb[0] != 0 && e.ambient == 0) e.ambient = amb[0];
            e.pendingResolveInfo = null;
        }
    }

    void reload(List<Cards.Card> cards, List<ResolveInfo> leanback) {
        PackageManager pm = ctx.getPackageManager();
        // The LEANBACK query is shared with the module-card check (MainActivity); copy it before adding
        // library apps so the caller's list stays as it was.
        List<ResolveInfo> found = new ArrayList<>(leanback);
        Set<String> tvPackages = new HashSet<>();
        for (ResolveInfo ri : found) if (ri.activityInfo != null) tvPackages.add(ri.activityInfo.packageName);
        leanbackPackages = tvPackages;
        // Copy before merging: LibraryApps.load() may return an immutable empty set (#419).
        Set<String> added = new HashSet<>(LibraryApps.load(ctx));
        added.addAll(libraryPreload);
        Set<String> removed = LibraryApps.loadRemoved(ctx);
        if (!added.isEmpty()) {
            Set<String> seen = new HashSet<>(tvPackages);
            for (ResolveInfo ri : pm.queryIntentActivities(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
                if (ri.activityInfo != null && added.contains(ri.activityInfo.packageName)
                        && seen.add(ri.activityInfo.packageName)) found.add(ri);
            }
        }
        Map<String, Cards.Card> cardByPkg = new HashMap<>();
        for (Cards.Card c : cards) cardByPkg.put(c.pkg, c);
        List<Entry> fresh = new ArrayList<>();
        // Some system apps declare two leanback entry points under one name (Sony's Timers & Clock on the
        // BRAVIA VU31), which would show as two identical tiles: keep the first per package and label.
        Set<String> seen = new HashSet<>();
        final int windowInnerW = Math.max(1, ctx.getResources().getDisplayMetrics().widthPixels - Math.round(132f * this.density));
        final int targetTileW = DisplayProfile.clampTileWidth(tileWidthPx(windowInnerW, Math.max(1, dockSize), this.density), tileMaxWidthPx);
        final int targetTileH = DisplayProfile.clampTileHeight(tileHeightPx(targetTileW), tileMaxHeightPx);
        final int targetIconSide = DisplayProfile.clampIconSide(this.density, iconMaxSidePx);
        lastTargetTileW = targetTileW;
        lastTargetTileH = targetTileH;
        lastTargetIconSide = targetIconSide;
        for (ResolveInfo ri : found) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(ctx.getPackageName()) || !ri.activityInfo.exported
                    || !LibraryApps.visible(tvPackages.contains(pkg), hidden.contains(pkg), added.contains(pkg), removed.contains(pkg))) continue;
            ComponentName component = new ComponentName(pkg, ri.activityInfo.name);
            Cards.Card card = cardByPkg.get(pkg);
            if (card != null && !card.component.equals(component)) continue;   // the card stands in for this tile
            // Same cleaner as the card prompt: an app label with a bidi override or line separator must not
            // redraw the tile name as something else (#117).
            String label = card != null ? card.label : Cards.cleanLabel(
                    appLabels.containsKey(pkg) ? appLabels.get(pkg) : String.valueOf(ri.loadLabel(pm)), pkg);
            if (!seen.add(pkg + '\n' + label)) continue;
            String customBanner = appBanners.get(pkg);
            boolean useUniform = uniformTiles && card == null;
            String artKey = artKeyFor(component, useUniform, customBanner, targetTileW, targetTileH);
            Drawable banner = null;
            Drawable icon = null;
            int cachedAmbient = 0;
            boolean cacheHit = false;
            CachedArt cached = getCachedArt(artKey);
            if (cached != null && ((cached.bannerBmp != null && !cached.bannerBmp.isRecycled())
                    || (cached.iconBmp != null && !cached.iconBmp.isRecycled()))) {
                banner = wrapBitmap(ctx, cached.bannerBmp);
                icon = banner == null ? wrapBitmap(ctx, cached.iconBmp) : null;
                cachedAmbient = cached.ambient;
                cacheHit = true;
            }
            Entry entry;
            if (card != null) {
                entry = new Entry(Entry.CARD, label, component, banner, icon, card.caption, card.accent);
            } else {
                entry = new Entry(label, component, banner, icon);
                if (cachedAmbient != 0) entry.ambient = cachedAmbient;
            }
            if (!cacheHit) {
                entry.pendingResolveInfo = ri;
                entry.pendingUniform = useUniform;
                entry.pendingCustomBanner = customBanner;
                entry.pendingArtKey = artKey;
            }
            fresh.add(entry);
        }
        final Map<String, Integer> favRank = new HashMap<>(favourites.size() * 2 + 1);
        for (int i = 0, n = favourites.size(); i < n; i++) {
            favRank.putIfAbsent(favourites.get(i), i);
        }
        Collections.sort(fresh, (a, b) -> {
            // The owner's own order first; tiles it does not know (new installs) follow by the rule below.
            int saved = Order.compare(savedRanks, a.key, b.key);
            if (saved != 0) return saved;
            Integer faObj = favRank.get(a.pkg), fbObj = favRank.get(b.pkg);
            int fa = faObj != null ? faObj : -1, fb = fbObj != null ? fbObj : -1;
            if (fa >= 0 || fb >= 0) {
                if (fa < 0) return 1;
                if (fb < 0) return -1;
                return Integer.compare(fa, fb);
            }
            // Cards come right after the configured dock apps, before the alphabetical grid.
            boolean ca = a.kind == Entry.CARD, cb = b.kind == Entry.CARD;
            if (ca != cb) return ca ? -1 : 1;
            return a.label.compareToIgnoreCase(b.label);
        });
        // Retain the optional Default-home tile until dependent tile-ordering work is merged.
        if (showHomeSettings
                && !SystemSettings.isStub(pm.resolveActivity(new Intent(Settings.ACTION_HOME_SETTINGS), 0))) {
            fresh.add(new Entry(Entry.HOME_SETTINGS, ctx.getString(R.string.home_settings),
                    new ComponentName(ctx, HomeSettingsActivity.class), null,
                    ctx.getDrawable(R.drawable.ic_home_settings), null, 0));
        }
        docked = 0;
        while (docked < fresh.size() && isDocked(fresh.get(docked))) docked++;
        emptySlots = dockRow && !reordering ? DockSlots.empty(docked, dockSize, fresh.size(), fillDock) : 0;
        for (int i = 0; i < emptySlots; i++) {
            fresh.add(docked + i, new Entry(Entry.EMPTY, "", new ComponentName(ctx, "empty-dock-slot-" + i),
                    null, null, null, 0));
        }
        // Eagerly decode only the visible rows on Frame 1 (dock + configured rowsBelowDock);
        // off-screen rows decode immediately off-thread in precomputeTileVisuals().
        int visibleRows = dockRow ? (1 + Math.max(0, Math.min(rowsBelowDock, 2))) : 2;
        int eagerLimit = Math.min(fresh.size(), Math.max(dockSize, dockSize * visibleRows));
        for (int i = 0; i < eagerLimit; i++) {
            Entry e = fresh.get(i);
            if (e.kind != Entry.EMPTY && e.pendingResolveInfo != null) {
                decodeEntryArt(pm, e, targetTileW, targetTileH, targetIconSide);
            }
        }
        items.clear();
        items.addAll(fresh);
        itemPackages.clear();
        for (Entry e : fresh) {
            if (e.kind != Entry.EMPTY && e.pkg != null) itemPackages.add(e.pkg);
        }
        final int gen = ++reloadGeneration;
        notifyDataSetChanged();
        LauncherExecutors.main().post(() -> {
            if (reloadGeneration == gen) {
                precomputeTileVisuals(fresh, gen, targetTileW, targetTileH, targetIconSide);
            }
        });
    }

    private void precomputeTileVisuals(List<Entry> entries, int gen, int targetTileW, int targetTileH, int targetIconSide) {
        final List<Entry> todo = new ArrayList<>();
        final List<Integer> todoIndices = new ArrayList<>();
        for (int idx = 0; idx < entries.size(); idx++) {
            Entry e = entries.get(idx);
            if (e.kind == Entry.EMPTY) continue;
            boolean needArt = e.pendingResolveInfo != null;
            boolean needBackdrop = uniformTiles && e.banner == null && e.icon != null
                    && e.icon.getConstantState() != null && e.backdrop == null;
            boolean needAmbient = e.ambient == 0 && (needArt || e.banner != null || e.icon != null);
            if (needArt || needBackdrop || needAmbient) {
                todo.add(e);
                todoIndices.add(idx);
            }
        }
        if (todo.isEmpty()) return;
        final PackageManager pm = ctx.getPackageManager();
        LauncherExecutors.io().execute(() -> {
            final List<int[]> computed = new ArrayList<>(todo.size());
            final int[] ambients = new int[todo.size()];
            final boolean[] artDecoded = new boolean[todo.size()];
            final Drawable[] decodedBanners = new Drawable[todo.size()];
            final Drawable[] decodedIcons = new Drawable[todo.size()];
            Drawable[] pair = new Drawable[2];
            int[] pairAmb = new int[1];
            for (int i = 0; i < todo.size(); i++) {
                if (reloadGeneration != gen) return;
                Entry e = todo.get(i);
                Drawable b = e.banner;
                Drawable ic = e.icon;
                int amb = e.ambient;
                if (resolveEntryArt(pm, e, targetTileW, targetTileH, targetIconSide, pair, pairAmb)) {
                    b = pair[0];
                    ic = pair[1];
                    decodedBanners[i] = b;
                    decodedIcons[i] = ic;
                    artDecoded[i] = true;
                    if (amb == 0 && pairAmb[0] != 0) amb = pairAmb[0];
                }
                if (amb == 0 && (b != null || ic != null)) {
                    amb = uniformTiles && b == null
                            ? dominantColor(ic)
                            : vividColor(b != null ? b : ic);
                }
                ambients[i] = amb;
                boolean needBackdrop = uniformTiles && b == null && ic != null
                        && ic.getConstantState() != null && e.backdrop == null;
                computed.add(needBackdrop ? backdrop(ic, amb) : null);
            }
            LauncherExecutors.main().post(() -> {
                if (reloadGeneration != gen) return;
                for (int i = 0; i < todo.size(); i++) {
                    Entry e = todo.get(i);
                    boolean changed = false;
                    synchronized (e) {
                        if (artDecoded[i] && e.pendingResolveInfo != null) {
                            e.banner = decodedBanners[i];
                            e.icon = decodedIcons[i];
                            e.pendingResolveInfo = null;
                            changed = true;
                        }
                    }
                    if (e.ambient == 0 && ambients[i] != 0) {
                        e.ambient = ambients[i];
                        String customBanner = appBanners.get(e.pkg);
                        String artKey = artKeyFor(e.component, uniformTiles && e.kind != Entry.CARD, customBanner,
                                targetTileW, targetTileH);
                        CachedArt cached = getCachedArt(artKey);
                        if (cached != null) cached.ambient = e.ambient;
                    }
                    int[] bd = computed.get(i);
                    if (bd != null && e.backdrop == null) {
                        e.backdrop = bd;
                        e.backdropDrawable = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, e.backdrop);
                        changed = true;
                    }
                    if (changed) {
                        int hintPos = todoIndices.get(i);
                        int pos = (hintPos >= 0 && hintPos < items.size() && items.get(hintPos) == e)
                                ? hintPos : items.indexOf(e);
                        if (pos >= 0) notifyItemChanged(pos, PAYLOAD_ART);
                    }
                }
            });
        });
    }

    /** icon_tiles: the app's icon centred on a dark banner-shaped tile, for apps whose own banner crops badly. */
    private Drawable iconBanner(Drawable icon, int targetW, int targetH) {
        if (icon == null) return null;
        int w = targetW > 0 ? DisplayProfile.clampTileWidth(targetW, tileMaxWidthPx) : 320;
        int h = targetH > 0 ? DisplayProfile.clampTileHeight(targetH, tileMaxHeightPx) : 180;
        int side = Math.round(h * (104f / 180f));
        Bitmap.Config cfg = tileDownscaleRgb565 ? Bitmap.Config.RGB_565 : Bitmap.Config.ARGB_8888;
        Bitmap bmp = Bitmap.createBitmap(w, h, cfg);
        bmp.setHasAlpha(false);
        Canvas canvas = new Canvas(bmp);
        canvas.drawColor(0xFF15202B);
        Drawable drawTarget = icon.getConstantState() != null
                ? icon.getConstantState().newDrawable(ctx.getResources()).mutate()
                : icon;
        drawTarget.setBounds((w - side) / 2, (h - side) / 2, (w + side) / 2, (h + side) / 2);
        drawTarget.draw(canvas);
        return new BitmapDrawable(ctx.getResources(), bmp);
    }

    /** A banner_* drawable bundled with the launcher, or null for none or a name that is not one. */
    private Drawable bundledBanner(String name) {
        if (name == null || !name.startsWith("banner_")) return null;
        int id = ctx.getResources().getIdentifier(name, "drawable", ctx.getPackageName());
        return id != 0 ? ctx.getDrawable(id) : null;
    }

    private Drawable loadBanner(PackageManager pm, ResolveInfo ri) {
        int id = ri.activityInfo.banner;
        if (id == 0) id = ri.activityInfo.applicationInfo.banner;
        Drawable banner = null;
        if (id != 0) {
            try {
                Resources resources = pm.getResourcesForApplication(ri.activityInfo.applicationInfo);
                // Keep at least xhdpi detail rather than downsampling artwork before the focus zoom.
                int density = Math.max(DisplayMetrics.DENSITY_XHIGH, ctx.getResources().getDisplayMetrics().densityDpi);
                banner = resources.getDrawableForDensity(id, density, null);
            } catch (PackageManager.NameNotFoundException | Resources.NotFoundException ignored) {
            }
        }
        if (banner == null) banner = ri.activityInfo.loadBanner(pm);
        // A square "banner" counts as none: the tile shows the app's icon and name instead of a blur.
        return banner != null && isBannerShaped(banner.getIntrinsicWidth(), banner.getIntrinsicHeight()) ? banner : null;
    }

    /**
     * Some apps declare a small square image as their banner (Rockchip's Media Center ships a 64 px one). Cropped
     * over a 16:9 tile it is a blur. A drawable with no intrinsic size (a colour, a shape) still fills the tile.
     */
    static boolean isBannerShaped(int width, int height) {
        return width <= 0 || height <= 0 || width >= height * 1.4f;
    }

    /**
     * Clamps oversized banners and icons to the maximum physical card resolution on TV.
     * Rendering oversized 1080p/720p drawables directly into Native Heap wastes dozens of megabytes
     * while offering zero visual benefit on ~350x195px cards. Downscaling with bilinear filtering
     * preserves 100% visual sharpness and eliminates GPU moiré/aliasing.
     */
    static Drawable optimizeDrawable(Context ctx, Drawable live, int maxW, int maxH) {
        return optimizeDrawable(ctx, live, maxW, maxH, true);
    }

    static Drawable optimizeDrawable(Context ctx, Drawable live, int maxW, int maxH, boolean allowRgb565) {
        if (live == null) return null;
        int w = live.getIntrinsicWidth();
        int h = live.getIntrinsicHeight();
        if (w <= 0 || h <= 0) return live;
        boolean opaqueHint = live.getOpacity() == PixelFormat.OPAQUE;
        if (live instanceof BitmapDrawable) {
            Bitmap src = ((BitmapDrawable) live).getBitmap();
            if (src != null && !src.isRecycled()) {
                int sw = src.getWidth(), sh = src.getHeight();
                boolean canInspect = src.getConfig() != Bitmap.Config.HARDWARE;
                if (sw <= maxW && sh <= maxH) {
                    if (allowRgb565) {
                        if (src.getConfig() == Bitmap.Config.RGB_565) return live;
                        if (src.getConfig() == Bitmap.Config.ARGB_8888 && (opaqueHint || isOpaqueBitmap(src))) {
                            try {
                                Bitmap rgb565 = src.copy(Bitmap.Config.RGB_565, false);
                                if (rgb565 != null) return wrapBitmap(ctx, rgb565);
                            } catch (Throwable ignored) {
                            }
                        }
                        return live;
                    }
                    // 4K mode: preserve 32-bit ARGB_8888 color while clearing alpha on opaque banners so tile_bg is culled.
                    if (opaqueHint || !src.hasAlpha()) return live;
                    if (src.getConfig() == Bitmap.Config.ARGB_8888 && isOpaqueBitmap(src)) {
                        try {
                            Bitmap opaqueCopy = src.copy(Bitmap.Config.ARGB_8888, false);
                            if (opaqueCopy != null) {
                                opaqueCopy.setHasAlpha(false);
                                return wrapBitmap(ctx, opaqueCopy);
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                    return live;
                }
                if (!opaqueHint && canInspect && isOpaqueBitmap(src)) {
                    opaqueHint = true;
                }
            }
        }
        if (w <= maxW && h <= maxH && opaqueHint) {
            return live;
        }
        float ratio = (w <= maxW && h <= maxH) ? 1f : Math.min((float) maxW / w, (float) maxH / h);
        int targetW = Math.max(1, Math.round(w * ratio));
        int targetH = Math.max(1, Math.round(h * ratio));
        try {
            Drawable drawTarget = live.getConstantState() != null
                    ? live.getConstantState().newDrawable(ctx.getResources()).mutate()
                    : live;
            Bitmap bmp = Bitmap.createBitmap(targetW, targetH,
                    (allowRgb565 && opaqueHint) ? Bitmap.Config.RGB_565 : Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            Rect saved = new Rect(drawTarget.getBounds());
            drawTarget.setBounds(0, 0, targetW, targetH);
            drawTarget.draw(canvas);
            drawTarget.setBounds(saved);
            boolean detectedOpaque = opaqueHint || isOpaqueBitmap(bmp);
            if (detectedOpaque) {
                if (allowRgb565 && bmp.getConfig() != Bitmap.Config.RGB_565) {
                    Bitmap rgb565 = bmp.copy(Bitmap.Config.RGB_565, false);
                    if (rgb565 != null) {
                        bmp.recycle();
                        bmp = rgb565;
                    }
                } else {
                    bmp.setHasAlpha(false);
                }
            }
            return wrapBitmap(ctx, bmp);
        } catch (Throwable ignored) {
            return live;
        }
    }

    /** Fast corner/edge/center opacity probe so opaque banners drop alpha and skip cardBackground overdraw. */
    private static boolean isOpaqueBitmap(Bitmap bmp) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        if (w < 4 || h < 4) return false;
        int mx = w / 2, my = h / 2;
        return Color.alpha(bmp.getPixel(0, 0)) == 255
                && Color.alpha(bmp.getPixel(w - 1, 0)) == 255
                && Color.alpha(bmp.getPixel(0, h - 1)) == 255
                && Color.alpha(bmp.getPixel(w - 1, h - 1)) == 255
                && Color.alpha(bmp.getPixel(mx, 0)) == 255
                && Color.alpha(bmp.getPixel(mx, h - 1)) == 255
                && Color.alpha(bmp.getPixel(0, my)) == 255
                && Color.alpha(bmp.getPixel(w - 1, my)) == 255
                && Color.alpha(bmp.getPixel(mx, my)) == 255;
    }

    /** Lets go of every tile and its artwork (Home is in the background and memory is short). */
    void clear() {
        clearItems();
        notifyDataSetChanged();
    }

    /** Clears items without issuing a redundant full rebind when detaching the adapter under memory trim. */
    void clearForTrim() {
        clearItems();
    }

    private void clearItems() {
        reloadGeneration++;
        items.clear();
        itemPackages.clear();
    }

    /**
     * Synchronizes tile dimensions once the grid receives its true measured bounds on cold start,
     * fixing any ViewHolders created while RecyclerView width was still 0.
     */
    boolean updateTileSize(int w, int h, int innerWidth, RecyclerView grid) {
        if (w <= 0 || h <= 0) return false;
        boolean changed = (w != measuredTileW || h != measuredTileH || innerWidth != measuredInnerW);
        measuredTileW = w;
        measuredTileH = h;
        measuredInnerW = innerWidth;
        if (!changed || grid == null) return false;
        boolean resizedAny = false;
        for (int i = 0; i < grid.getChildCount(); i++) {
            View child = grid.getChildAt(i);
            RecyclerView.ViewHolder vh = grid.getChildViewHolder(child);
            if (vh instanceof Holder) {
                View card = ((Holder) vh).card;
                ViewGroup.LayoutParams clp = card.getLayoutParams();
                if (clp.width != w || clp.height != h) {
                    applyTileMetrics(child, w, h, innerWidth, density);
                    resizedAny = true;
                }
            }
        }
        grid.getRecycledViewPool().clear();
        if (resizedAny) {
            grid.invalidateItemDecorations();
            grid.requestLayout();
        }
        return resizedAny;
    }

    private void applyTileMetrics(View v, int w, int h, int inner, float density) {
        View card = v.findViewById(R.id.card);
        ViewGroup.LayoutParams cardLp = card.getLayoutParams();
        cardLp.width = w;
        cardLp.height = h;
        card.setLayoutParams(cardLp);
        View name = v.findViewById(R.id.name);
        ViewGroup.MarginLayoutParams nameLp = (ViewGroup.MarginLayoutParams) name.getLayoutParams();
        nameLp.width = w;
        nameLp.topMargin = h + Math.round((dockRow ? 7 : 4) * density);
        if (!dockRow) {
            // Compact spacing (COMPACT_ITEM_EXTRA_DP): 4dp item padding and a 20dp name instead of 8dp and 22dp.
            nameLp.height = Math.round(20 * density);
            int pad = Math.round(4 * density);
            v.setPadding(v.getPaddingLeft(), pad, v.getPaddingRight(), pad);
        }
        name.setLayoutParams(nameLp);
        // A sideways row would stretch a match_parent item across the whole screen: give it a grid column's width.
        if (singleRow && inner > 0) v.getLayoutParams().width = inner / Math.max(1, dockSize);
        if (uniformTiles) {
            // tvOS-style tile: a large centred mark, no caption inside the card.
            View icon = v.findViewById(R.id.icon);
            FrameLayout.LayoutParams iconLp = (FrameLayout.LayoutParams) icon.getLayoutParams();
            iconLp.width = iconLp.height = Math.round(h * ICON_SHARE);
            iconLp.bottomMargin = 0;
            icon.setLayoutParams(iconLp);
        } else if (h < Math.round(DESIGN_H_DP * density)) {
            // Shrunk tiles (e.g. 5 or 6 columns): scale icon and bottom margin proportionally with tile height so the label does not overlap the icon.
            View icon = v.findViewById(R.id.icon);
            FrameLayout.LayoutParams iconLp = (FrameLayout.LayoutParams) icon.getLayoutParams();
            float scale = (float) h / (DESIGN_H_DP * density);
            iconLp.width = iconLp.height = Math.round(48f * density * scale);
            iconLp.bottomMargin = Math.round(14f * density * scale);
            icon.setLayoutParams(iconLp);
            View label = v.findViewById(R.id.label);
            label.setPadding(label.getPaddingLeft(), label.getPaddingTop(), label.getPaddingRight(), Math.round(4f * density));
        }
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        if (viewType == 1) {
            View row = LayoutInflater.from(ctx).inflate(R.layout.row_app_library, parent, false);
            View button = row.findViewById(R.id.btnLibrary);
            button.setOnClickListener(v -> listener.onLibraryRequested());
            button.setOnFocusChangeListener((v, focused) -> { if (focused) listener.onLibraryFocused(); });
            button.setOnKeyListener((v, key, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (key == KeyEvent.KEYCODE_DPAD_UP) listener.onLibraryUp();
                return key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN
                        || key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT;
            });
            return new RecyclerView.ViewHolder(row) { };
        }
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_app, parent, false);
        v.forceHasOverlappingRendering(false);
        DisplayMetrics dm = parent.getResources().getDisplayMetrics();
        float density = dm.density;
        int width = parent.getWidth() > 0 ? parent.getWidth() : parent.getMeasuredWidth();
        int inner = width > 0
                ? width - parent.getPaddingLeft() - parent.getPaddingRight()
                : (measuredInnerW > 0 ? measuredInnerW : Math.max(0, dm.widthPixels - Math.round(132f * density)));
        int w = (width <= 0 && measuredTileW > 0)
                ? measuredTileW
                : tileWidthPx(inner, parent.getHeight(), dockSize, rowsBelowDock, dockTitle, dockRow, density);
        int h = (width <= 0 && measuredTileH > 0) ? measuredTileH : tileHeightPx(w);
        applyTileMetrics(v, w, h, inner, density);
        return new Holder(this, v, listener, animations, advancedEffects, reducedMotion, restNameAlpha, focusOvershoot);
    }

    void setTileNameColor(int color, boolean shadow, RecyclerView grid) {
        if (tileNameColor == color && tileNameShadow == shadow) return;
        tileNameColor = color;
        tileNameShadow = shadow;
        if (grid != null) {
            for (int i = 0; i < grid.getChildCount(); i++) {
                RecyclerView.ViewHolder vh = grid.getChildViewHolder(grid.getChildAt(i));
                if (vh instanceof Holder) {
                    applyTileNameStyle(((Holder) vh).name);
                }
            }
        }
    }

    private void applyTileNameStyle(TextView tv) {
        tv.setTextColor(tileNameColor);
        if (tileNameShadow) {
            tv.setShadowLayer(4f * density, 0f, 1.5f * density, 0x78000000);
        } else {
            tv.setShadowLayer(0f, 0f, 0f, 0);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (!payloads.isEmpty() && !isLibraryAt(position) && holder instanceof Holder) {
            Entry e = items.get(position);
            if (e.kind != Entry.EMPTY) {
                if (e.pendingResolveInfo != null) {
                    decodeEntryArt(ctx.getPackageManager(), e, lastTargetTileW, lastTargetTileH, lastTargetIconSide);
                }
                bindEntryVisuals((Holder) holder, e, position);
                return;
            }
        }
        onBindViewHolder(holder, position);
    }

    @SuppressWarnings("deprecation")
    private void bindEntryVisuals(Holder h, Entry e, int position) {
        // A fully opaque banner covers the whole card (centerCrop), so the card's own fill under it is drawn for
        // nothing on every frame; keep it under banners with transparent parts and under icon tiles.
        h.card.setBackground(e.banner != null && e.banner.getOpacity() == PixelFormat.OPAQUE ? null : h.cardBackground);
        if (uniformTiles && e.banner == null) {
            if (e.backdropDrawable != null) {
                h.card.setBackground(e.backdropDrawable);
            } else if (e.icon != null && e.icon.getConstantState() != null) {
                h.card.setBackground(h.cardBackground);
            } else {
                e.backdrop = backdrop(e.icon, ambientColorAt(position));
                e.backdropDrawable = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, e.backdrop);
                h.card.setBackground(e.backdropDrawable);
            }
        }
        if (e.banner != null) {
            h.icon.setImageDrawable(null);
            h.banner.setImageDrawable(e.banner);
            h.banner.setVisibility(View.VISIBLE);
            h.icon.setVisibility(View.GONE);
            h.label.setVisibility(View.GONE);
        } else {
            h.banner.setImageDrawable(null);
            h.banner.setVisibility(View.GONE);
            h.icon.setImageDrawable(e.icon);
            h.icon.setVisibility(View.VISIBLE);
            h.label.setText(e.label);
            h.label.setVisibility(uniformTiles ? View.GONE : View.VISIBLE);
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (isLibraryAt(position)) return;
        Holder h = (Holder) holder;
        Entry e = items.get(position);
        if (e.kind == Entry.EMPTY) {
            // A free dock slot keeps its place in the row and the band, but shows nothing and takes no focus.
            h.card.setVisibility(View.INVISIBLE);
            h.card.setFocusable(false);
            h.name.setVisibility(View.INVISIBLE);
            h.banner.setImageDrawable(null);
            h.icon.setImageDrawable(null);
            h.card.setOnClickListener(null);
            h.card.setOnLongClickListener(null);
            return;
        }
        if (e.pendingResolveInfo != null) {
            decodeEntryArt(ctx.getPackageManager(), e, lastTargetTileW, lastTargetTileH, lastTargetIconSide);
        }
        h.card.setOnClickListener(h);
        h.card.setOnLongClickListener(h);
        h.card.setVisibility(View.VISIBLE);
        h.card.setFocusable(true);
        h.name.setText(e.name);
        applyTileNameStyle(h.name);
        // The dock has no labels, unless always_show_names asks for them (DockDecoration then makes room in the band).
        // In a single row every tile is the dock's kind: the big title above names it.
        boolean dockKind = DockSlots.inDockRow(dockRow, singleRow, position, dockSize);
        h.name.setVisibility(dockKind && restNameAlpha == 0f ? View.INVISIBLE : View.VISIBLE);
        h.inDock = dockKind;
        boolean focused = h.card.isFocused();   // a rebind after reload() can hit the focused tile
        boolean carried = isCarriedKey(e.key);
        boolean animateNow = animations && !reducedMotion && Motion.animatorsEnabled();
        h.card.animate().cancel();
        h.banner.animate().cancel();
        h.name.animate().cancel();
        h.name.setAlpha(focused ? 1f : restNameAlpha);
        float d = this.density;
        h.name.setTranslationY(focused ? d * 4f : (animateNow ? -d * 4f : 0f));
        float baseScale = focused ? focusScale() : 1f;
        float tileScale = carried && animateNow ? baseScale * 1.035f : baseScale;
        h.card.setScaleX(tileScale);
        h.card.setScaleY(tileScale);
        h.card.setTranslationX(0f);
        h.card.setRotationX(0f);
        h.card.setRotationY(0f);
        float restLiftY = carried && animateNow ? -6f * d
                : (focused && animateNow && advancedEffects && !dockKind ? -3f * d : 0f);
        h.card.setTranslationY(restLiftY);
        h.card.setTranslationZ(carried ? 8f * d : (focused && animateNow ? 2f * d : 0f));
        h.banner.setScaleX(focused && animateNow && advancedEffects ? 1.02f : 1f);
        h.banner.setScaleY(focused && animateNow && advancedEffects ? 1.02f : 1f);
        bindEntryVisuals(h, e, position);
    }

    @Override
    public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
        super.onViewRecycled(holder);
        if (!(holder instanceof Holder)) return;
        Holder h = (Holder) holder;
        h.itemView.animate().cancel();
        h.itemView.setAlpha(1f);
        h.itemView.setTranslationX(0f);
        h.itemView.setTranslationY(0f);
        h.card.animate().cancel();
        h.card.setScaleX(1f);
        h.card.setScaleY(1f);
        h.card.setTranslationX(0f);
        h.card.setTranslationY(0f);
        h.card.setTranslationZ(0f);
        h.card.setRotationX(0f);
        h.card.setRotationY(0f);
        h.card.setAlpha(1f);
        h.banner.animate().cancel();
        h.banner.setScaleX(1f);
        h.banner.setScaleY(1f);
        h.name.animate().cancel();
        h.name.setAlpha(restNameAlpha);
        h.name.setTranslationY(0f);
    }

    boolean isCarriedKey(String key) {
        return carriedKey != null && carriedKey.equals(key);
    }

    boolean isCarriedPosition(int pos) {
        return pos >= 0 && pos < items.size() && isCarriedKey(items.get(pos).key);
    }

    /** Updates the picked-up tile visual state smoothly across visible tiles during reorder mode. */
    void setCarriedKey(String key, RecyclerView grid) {
        if ((carriedKey == null && key == null) || (carriedKey != null && carriedKey.equals(key))) return;
        carriedKey = key;
        if (grid == null) return;
        boolean animateNow = animations && !reducedMotion && Motion.animatorsEnabled();
        for (int i = 0; i < grid.getChildCount(); i++) {
            RecyclerView.ViewHolder vh = grid.getChildViewHolder(grid.getChildAt(i));
            if (!(vh instanceof Holder)) continue;
            Holder h = (Holder) vh;
            int pos = h.getBindingAdapterPosition();
            if (pos < 0 || pos >= items.size()) continue;
            boolean carried = isCarriedKey(items.get(pos).key);
            boolean focused = h.card.isFocused();
            float baseScale = focused ? focusScale() : 1f;
            float targetScale = carried && animateNow ? baseScale * 1.035f : baseScale;
            float targetY = carried && animateNow ? -6f * density
                    : (focused && animateNow && advancedEffects && !h.inDock ? -3f * density : 0f);
            float targetZ = carried ? 8f * density : (focused && animateNow ? 2f * density : 0f);
            h.card.animate().cancel();
            h.card.setTranslationZ(targetZ);
            if (animateNow) {
                h.card.animate()
                        .scaleX(targetScale)
                        .scaleY(targetScale)
                        .translationY(targetY)
                        .setDuration(135)
                        .setInterpolator(Motion.EASE_OUT)
                        .start();
            } else {
                h.card.setScaleX(targetScale);
                h.card.setScaleY(targetScale);
                h.card.setTranslationY(targetY);
            }
        }
    }

    void launch(Entry e) {
        launch(e, null);
    }

    /** Opens the tile's activity by explicit component, with no extras: a card can name nothing else. */
    @SuppressWarnings("deprecation")
    void launch(Entry e, View v) {
        if (e.kind == Entry.HOME_SETTINGS) {
            Intent settings = new Intent(ctx, HomeSettingsActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            boolean sysAnim = Motion.animatorsEnabled();
            Bundle opts = (animations && !reducedMotion && sysAnim)
                    ? ActivityOptions.makeCustomAnimation(ctx, R.anim.app_open_enter, R.anim.app_open_exit).toBundle()
                    : (animations && sysAnim)
                    ? ActivityOptions.makeCustomAnimation(ctx, R.anim.screen_fade_in, R.anim.screen_fade_out).toBundle()
                    : ActivityOptions.makeCustomAnimation(ctx, 0, 0).toBundle();
            ctx.startActivity(settings, opts);
            return;
        }
        Intent i = new Intent(Intent.ACTION_MAIN)
                .setComponent(e.component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        // TV apps launch with the same leanback intent as from the stock launcher or the remote, so an app
        // already running resumes instead of restarting; only phone apps added from the library use plain MAIN.
        if (leanbackPackages.contains(e.pkg)) i.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        String action = launchActions.get(e.pkg);
        String inputId = LaunchActions.inputId(action);
        if (inputId != null) {
            listener.onOpenInput(inputId);
            return;
        }
        if (action != null) {
            // NEW_TASK only: with RESET_TASK_IF_NEEDED, Android just brings a running task of the app to the front
            // ("Activity not started"), so the screen never opens while the app is up, e.g. MagentaTV's boot-time task.
            Intent byAction = LaunchActions.intent(e.pkg, action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (ctx.getPackageManager().resolveActivity(byAction, 0) != null) i = byAction;
        }
        final Intent launchIntent = i;
        if (animations && !reducedMotion && v != null && !launchController.isLaunching()) {
            listener.onAppLaunching(v);
        }
        launchController.requestLaunch(e, v, animations, reducedMotion, focusScale(), (entry, animated) -> {
            try {
                boolean sysAnim = Motion.animatorsEnabled();
                Bundle opts;
                if (animations && !reducedMotion && sysAnim) {
                    opts = ActivityOptions.makeCustomAnimation(ctx, R.anim.app_open_enter, R.anim.app_open_exit).toBundle();
                } else if (animations && sysAnim) {
                    opts = ActivityOptions.makeCustomAnimation(ctx, R.anim.screen_fade_in, R.anim.screen_fade_out).toBundle();
                } else {
                    opts = ActivityOptions.makeCustomAnimation(ctx, 0, 0).toBundle();
                }
                ctx.startActivity(launchIntent, opts);
                if (cinematic) LastOpened.record(ctx, e.pkg);
                if (v != null) {
                    v.postDelayed(() -> launchController.resetIfSameEntry(entry), 450L);
                } else {
                    launchController.reset();
                }
            } catch (Exception ex) {
                launchController.onLaunchFailed();
                listener.onAppLaunchCancelled();
                Toast.makeText(ctx, ctx.getString(R.string.cant_open, e.label), Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size() + (showLibrary ? 1 : 0);
    }

    int appCount() { return items.size(); }

    boolean isLibraryAt(int position) { return showLibrary && position == items.size(); }

    @Override public int getItemViewType(int position) { return isLibraryAt(position) ? 1 : 0; }

    boolean containsPackage(String pkg) {
        return pkg != null && itemPackages.contains(pkg);
    }

    @Override
    public long getItemId(int position) {
        if (isLibraryAt(position)) return Long.MIN_VALUE;
        String key = items.get(position).key;
        Long id = stableIds.get(key);
        if (id == null) {
            id = nextStableId++;
            stableIds.put(key, id);
        }
        return id;
    }

    /** Uses this saved order and dock size from the next reload() (Order.ranks, Order.docked). */
    void setSavedOrder(Map<String, Integer> ranks, int docked) {
        savedRanks = ranks;
        savedDocked = docked;
    }

    /**
     * A tile in the dock: one of the first savedDocked tiles of the saved order when one was recorded, so an app
     * the owner moved into the dock stays there (#499); else a dock_apps entry.
     */
    private boolean isDocked(Entry e) {
        if (savedDocked < 0) return favourites.contains(e.pkg);
        Integer rank = savedRanks.get(e.key);
        return rank != null && rank < savedDocked;
    }

    /** Reorder mode on or off; takes effect at the next reload() (empty dock slots are left out while on). */
    void setReordering(boolean on) {
        reordering = on;
    }

    boolean hasEmptySlots() {
        return emptySlots > 0;
    }

    /** Tiles that can be moved: everything but the "Default home" tile, which always stays last. */
    int movableCount() {
        int n = items.size();
        return n > 0 && items.get(n - 1).kind == Entry.HOME_SETTINGS ? n - 1 : n;
    }

    /** Keys of the movable tiles in their current order, for Order (empty dock slots are not tiles). */
    List<String> movableKeys() {
        List<String> keys = new ArrayList<>();
        for (int i = 0; i < movableCount(); i++) {
            Entry e = items.get(i);
            if (e.kind != Entry.EMPTY) keys.add(e.key);
        }
        return keys;
    }

    /** Moves one tile; the others shift by one. Stable ids keep the moved tile's view (and its focus). */
    void move(int from, int to) {
        if (from == to || from < 0 || to < 0 || from >= movableCount() || to >= movableCount()) return;
        items.add(to, items.remove(from));
        notifyItemMoved(from, to);
        // The dock row hides names by position: rebind the tiles whose side of the dock edge changed.
        if (from < dockSize || to < dockSize) {
            int lo = Math.min(from, to), hi = Math.max(from, to);
            notifyItemRangeChanged(lo, hi - lo + 1);
        }
    }

    /** Stable key for the app at a position (its component), or null. */
    String keyAt(int position) {
        return position >= 0 && position < items.size() ? items.get(position).key : null;
    }

    /** Position of the app with this key, or -1 when it is gone. */
    int positionOf(String key) {
        if (key == null) return -1;
        for (int i = 0; i < items.size(); i++) {
            if (key.equals(items.get(i).key)) return i;
        }
        return -1;
    }

    /** Dock slots that hold an app: the whole dock unless some slots are empty. */
    int dockFilled() {
        return emptySlots > 0 ? docked : dockSize;
    }

    /** A position focus can land on: an empty dock slot gives the last dock app. */
    int focusablePosition(int position) {
        return DockSlots.focusable(position, docked, emptySlots);
    }

    String labelAt(int position) {
        return position >= 0 && position < items.size() ? items.get(position).label : "";
    }

    String packageAt(int position) {
        return position >= 0 && position < items.size() ? items.get(position).pkg : null;
    }

    /** The tile's artwork, its banner or else its icon, for the cinematic shelf's backdrop (HeroArt). */
    Drawable artworkAt(int position) {
        if (position < 0 || position >= items.size()) return null;
        Entry e = items.get(position);
        return e.banner != null ? e.banner : e.icon;
    }

    float focusScale() {
        return (!animations || reducedMotion || !Motion.animatorsEnabled()) ? 1f : 1.045f;
    }

    /** A vivid colour sampled from the app's banner (or icon), cached per entry; a card's accent when it set one. */
    int ambientColorAt(int position) {
        if (position < 0 || position >= items.size()) return 0xFF444444;
        Entry e = items.get(position);
        if (e.ambient == 0) {
            e.ambient = uniformTiles && e.banner == null ? dominantColor(e.icon) : vividColor(e.banner != null ? e.banner : e.icon);
        }
        return e.ambient;
    }

    /** Share of the tile height the icon takes in uniform_tiles mode (onCreateViewHolder). */
    private static final float ICON_SHARE = 0.62f;

    /**
     * The colour covering most of an icon, for a card that should read as that app: a small saturated badge
     * (a red "new" corner on a blue icon) must not win, as it can with {@link #vividColor}. Grey if none.
     */
    private static int dominantColor(Drawable live) {
        if (live == null) return 0xFF6E6E73;
        Bitmap bmp = null;
        try {
            Drawable d = live.getConstantState() != null ? live.getConstantState().newDrawable().mutate() : live;
            Rect saved = new Rect(d.getBounds());
            int n = 24;
            bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, n, n);
            d.draw(new Canvas(bmp));
            d.setBounds(saved);
            float[] weight = new float[12];
            float[] sum = new float[36];
            float[] hsv = new float[3];
            float totalWeight = 0;
            int[] px = new int[n * n];
            bmp.getPixels(px, 0, n, 0, 0, n, n);
            for (int p : px) {
                if (Color.alpha(p) < 128) continue;
                Color.colorToHSV(p, hsv);
                if (hsv[1] < 0.3f || hsv[2] < 0.25f) continue;   // white, grey and black carry no hue
                int bin = (int) (hsv[0] / 30f) % 12;
                float w = hsv[1] * hsv[2];
                weight[bin] += w;
                totalWeight += w;
                int idx = bin * 3;
                sum[idx] += Color.red(p) * w;
                sum[idx + 1] += Color.green(p) * w;
                sum[idx + 2] += Color.blue(p) * w;
            }
            if (totalWeight < n * n * 0.03f) return 0xFF6E6E73;   // a monochrome icon, like a grey gear
            int best = 0;
            for (int i = 1; i < 12; i++) if (weight[i] > weight[best]) best = i;
            if (weight[best] < n * n * 0.03f) {
                return vividColor(live);
            }
            float w = weight[best];
            int bestIdx = best * 3;
            return Color.rgb((int) (sum[bestIdx] / w), (int) (sum[bestIdx + 1] / w), (int) (sum[bestIdx + 2] / w));
        } catch (Throwable ignored) {
            return 0xFF6E6E73;
        } finally {
            if (bmp != null && !bmp.isRecycled()) bmp.recycle();
        }
    }

    /**
     * The uniform tile's fill. Where the icon sits on a flat colour of its own (a white or coloured rounded
     * square), the card takes that colour, so the mark reads as filling the tile as on tvOS. Otherwise a
     * gradient of the icon's main colour, deepened so the mark stands out. The card clips the corners.
     */
    private static int[] backdrop(Drawable live, int fallback) {
        int[] plate = iconPlate(live);
        if (plate != null) return plate;
        float[] hsv = new float[3];
        Color.colorToHSV(fallback, hsv);
        // Yellow darkened turns olive: lean it to amber instead.
        if (hsv[0] > 42f && hsv[0] < 70f && hsv[1] > 0.3f) hsv[0] = 36f;
        hsv[2] = Math.min(hsv[2], 0.62f);
        int top = Color.HSVToColor(hsv);
        hsv[2] *= 0.6f;
        return new int[]{top, Color.HSVToColor(hsv)};
    }

    /**
     * The plate an icon's artwork sits on (a flat or vertically graded rounded square), carried out to the
     * card's top and bottom edges so the mark reads as filling the tile; null when the icon has no
     * opaque plate (a bare mark on transparency).
     */
    private static int[] iconPlate(Drawable live) {
        if (live == null) return null;
        Drawable d = live.getConstantState() != null ? live.getConstantState().newDrawable().mutate() : live;
        Rect saved = new Rect(d.getBounds());
        int n = 48;
        Bitmap bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        int topRow = 7, bottomRow = n - 8;
        int a, b;
        try {
            d.setBounds(0, 0, n, n);
            d.draw(new Canvas(bmp));
            // Just inside a rounded square's corners; one side may go a step further in, past a corner badge.
            // An icon padded on both sides is a small plate in the middle, which no fill would meet.
            a = plateColor(bmp, topRow, n);
            b = plateColor(bmp, bottomRow, n);
            if (a == 0) {
                for (int r : new int[]{5, 6, 4, 10}) {
                    int c = plateColor(bmp, r, n);
                    if (c != 0) { a = c; topRow = r; break; }
                }
            }
            if (b == 0) {
                for (int r : new int[]{n - 6, n - 7, n - 5, n - 11}) {
                    int c = plateColor(bmp, r, n);
                    if (c != 0) { b = c; bottomRow = r; break; }
                }
            }
        } catch (RuntimeException e) {
            return null;
        } finally {
            d.setBounds(saved);
            bmp.recycle();
        }
        if (a == 0 || b == 0) return null;
        // The sampled rows sit at these heights of the tile; extend the line through them to its edges. A row
        // taken further in sits on artwork-side plate, so its slope is less certain: cap how far it reaches.
        float margin = (1f - ICON_SHARE) / 2f;
        float yA = margin + ICON_SHARE * topRow / n, yB = margin + ICON_SHARE * bottomRow / n;
        float t0 = -yA / (yB - yA), t1 = (1f - yA) / (yB - yA);
        if (topRow != 7 || bottomRow != n - 8) {
            t0 = Math.max(-0.35f, t0);
            t1 = Math.min(1.35f, t1);
        }
        return new int[]{mix(a, b, t0), mix(a, b, t1)};
    }

    /** {@link #plateColor(int[])} of row y, between the same insets as the row's distance from the edge. */
    private static int plateColor(Bitmap bmp, int y, int n) {
        int inset = Math.min(y, n - 1 - y);
        int[] row = new int[n - 2 * inset];
        bmp.getPixels(row, 0, row.length, inset, y, row.length, 1);
        return plateColor(row);
    }

    /** The colour most of a row shares, ignoring artwork that crosses it; 0 if the row is not mostly plate. */
    private static int plateColor(int[] row) {
        int[] r = new int[row.length], g = new int[row.length], b = new int[row.length];
        int opaque = 0;
        for (int p : row) {
            if (Color.alpha(p) < 240) continue;
            r[opaque] = Color.red(p);
            g[opaque] = Color.green(p);
            b[opaque] = Color.blue(p);
            opaque++;
        }
        if (opaque < row.length * 0.9f) return 0;
        int mr = median(r, opaque), mg = median(g, opaque), mb = median(b, opaque);
        long sr = 0, sg = 0, sb = 0;
        int close = 0;
        for (int i = 0; i < opaque; i++) {
            if (Math.abs(r[i] - mr) + Math.abs(g[i] - mg) + Math.abs(b[i] - mb) >= 48) continue;
            sr += r[i];
            sg += g[i];
            sb += b[i];
            close++;
        }
        if (close < row.length * 0.7f) return 0;
        return Color.rgb((int) (sr / close), (int) (sg / close), (int) (sb / close));
    }

    private static int median(int[] values, int count) {
        int[] sorted = Arrays.copyOf(values, count);
        Arrays.sort(sorted);
        return sorted[count / 2];
    }

    /** a + (b - a) * t per channel, clamped; t outside 0..1 extrapolates. */
    private static int mix(int a, int b, float t) {
        return Color.rgb(clamp(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                clamp(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                clamp(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    private static int clamp(float v) {
        return Math.max(0, Math.min(255, Math.round(v)));
    }

    private static int vividColor(Drawable live) {
        if (live == null) return 0xFF444444;
        Bitmap bmp = null;
        try {
            // Draw a private copy: changing the bounds of the drawable an ImageView shows would blank the tile.
            Drawable d = live.getConstantState() != null ? live.getConstantState().newDrawable().mutate() : live;
            Rect saved = new Rect(d.getBounds());
            int n = 12;
            bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            d.setBounds(0, 0, n, n);
            d.draw(c);
            d.setBounds(saved);
            int[] px = new int[n * n];
            bmp.getPixels(px, 0, n, 0, 0, n, n);
            float[] hsv = new float[3];
            int best = 0xFF444444;
            float bestScore = -1f;
            long r = 0, g = 0, b = 0;
            for (int p : px) {
                int pr = (p >> 16) & 0xFF, pg = (p >> 8) & 0xFF, pb = p & 0xFF;
                r += pr;
                g += pg;
                b += pb;
                int max = Math.max(pr, Math.max(pg, pb));
                int min = Math.min(pr, Math.min(pg, pb));
                float sat = max == 0 ? 0f : (max - min) / (float) max;
                float val = max / 255f;
                float score = sat * Math.min(1f, val * 1.4f);   // saturated and not too dark
                if (score > bestScore) {
                    bestScore = score;
                    best = p;
                }
            }
            if (bestScore < 0.25f) {   // nearly monochrome banner (e.g. white): use its average, lifted
                int avg = Color.rgb((int) (r / (n * n)), (int) (g / (n * n)), (int) (b / (n * n)));
                Color.colorToHSV(avg, hsv);
                hsv[2] = Math.max(hsv[2], 0.55f);
                return Color.HSVToColor(hsv);
            }
            Color.colorToHSV(best, hsv);
            hsv[1] = Math.min(1f, hsv[1] * 1.1f);
            hsv[2] = Math.max(0.5f, hsv[2]);
            return Color.HSVToColor(hsv);
        } catch (Throwable ignored) {
            return 0xFF444444;
        } finally {
            if (bmp != null && !bmp.isRecycled()) bmp.recycle();
        }
    }

    /** Corner radius for a tile of this width: 16dp at the design width, proportionally less when smaller. */
    static float cornerRadius(int tileWidthPx, float density) {
        return 16f * density * Math.min(1f, tileWidthPx / (DESIGN_W_DP * density));
    }

    static final class Holder extends RecyclerView.ViewHolder
            implements View.OnClickListener, View.OnLongClickListener, View.OnKeyListener {
        final AppAdapter adapter;
        final View card;
        /** item_app.xml's tile_bg: the dark card behind an icon tile, or behind a banner that has transparent parts. */
        final Drawable cardBackground;
        final ImageView banner;
        final ImageView icon;
        final TextView label;
        final TextView name;
        final TileListener listener;
        final boolean animations;
        final boolean advancedEffects;
        final boolean reducedMotion;
        /** Alpha of the name while the tile is not focused (always_show_names). */
        final float restNameAlpha;
        final boolean overshoot;
        /** A dock tile: it grows in place without advanced_effects' lift, which reads as off-centre in the band (#2135). */
        boolean inDock;

        Holder(AppAdapter adapter, View v, TileListener listener, boolean animations, boolean advancedEffects,
               boolean reducedMotion, float restNameAlpha, boolean overshoot) {
            super(v);
            this.adapter = adapter;
            this.listener = listener;
            card = v.findViewById(R.id.card);
            cardBackground = card.getBackground();
            banner = v.findViewById(R.id.banner);
            icon = v.findViewById(R.id.icon);
            label = v.findViewById(R.id.label);
            name = v.findViewById(R.id.name);
            this.animations = animations;
            this.advancedEffects = advancedEffects;
            this.reducedMotion = reducedMotion;
            this.restNameAlpha = restNameAlpha;
            this.overshoot = overshoot;

            final float density = adapter.density;

            card.setOutlineProvider(SHARED_CARD_OUTLINE_PROVIDER);
            card.setClipToOutline(true);
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                // GlassView draws the optical halo; zero shadow tint so Z-ordering costs 0 GPU shadow passes.
                card.setOutlineAmbientShadowColor(0);
                card.setOutlineSpotShadowColor(0);
            }

            card.setOnClickListener(this);
            card.setOnLongClickListener(this);
            card.setOnKeyListener(this);

            card.setOnFocusChangeListener((view, focused) -> {
                view.animate().cancel();
                banner.animate().cancel();
                name.animate().cancel();
                int pos = getBindingAdapterPosition();
                boolean carried = pos != RecyclerView.NO_POSITION && adapter.isCarriedPosition(pos);
                boolean sysAnim = Motion.animatorsEnabled();
                float scale = adapter.focusScale();
                float s = focused ? (carried && scale > 1f ? scale * 1.035f : scale) : 1f;
                if (!animations || !sysAnim) {
                    view.setScaleX(1f);
                    view.setScaleY(1f);
                    view.setTranslationY(0f);
                    view.setTranslationZ(carried ? 8f * density : 0f);
                    banner.setScaleX(1f);
                    banner.setScaleY(1f);
                    name.setAlpha(focused ? 1f : restNameAlpha);
                    name.setTranslationY(focused ? density * 4f : 0f);
                } else if (reducedMotion) {
                    view.setScaleX(1f);
                    view.setScaleY(1f);
                    view.setTranslationY(0f);
                    view.setTranslationZ(carried ? 8f * density : 0f);
                    banner.setScaleX(1f);
                    banner.setScaleY(1f);
                    name.animate()
                            .alpha(focused ? 1f : restNameAlpha)
                            .setDuration(Motion.scaleDuration(focused ? Motion.REDUCED_MS : 60))
                            .setInterpolator(DECEL_1_0)
                            .start();
                    name.setTranslationY(focused ? density * 4f : 0f);
                } else {
                    float liftY = carried ? -6f * density
                            : (focused && advancedEffects && !inDock ? -3f * density : 0f);
                    view.setTranslationZ(carried ? 8f * density : (focused ? 2f * density : 0f));
                    view.animate().scaleX(s).scaleY(s)
                            .translationY(liftY)
                            .setDuration(Motion.scaleDuration(focused ? 135 : 110))
                            .setInterpolator(focused && !overshoot ? DECEL_1_5
                                    : focused ? (advancedEffects ? OVERSHOOT_ADVANCED : OVERSHOOT_STANDARD)
                                    : OVERSHOOT_ZERO)
                            .start();
                    if (advancedEffects) {
                        banner.animate().scaleX(focused ? 1.02f : 1f).scaleY(focused ? 1.02f : 1f)
                                .setDuration(Motion.scaleDuration(focused ? 135 : 110))
                                .setInterpolator(DECEL_1_5)
                                .start();
                    }
                    name.animate().alpha(focused ? 1f : restNameAlpha)
                            .translationY(focused ? density * 4f : -density * 4f)
                            .setDuration(Motion.scaleDuration(120))
                            .setInterpolator(DECEL_1_5)
                            .start();
                }
                if (focused && listener != null && pos != RecyclerView.NO_POSITION) {
                    UiFeedback.playFocus(view.getContext());
                    listener.onTileFocused(pos, view);
                }
            });
        }

        @Override
        public void onClick(View v) {
            int pos = getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && pos < adapter.items.size()) {
                Entry e = adapter.items.get(pos);
                if (e.kind != Entry.EMPTY) {
                    UiFeedback.playClick(v);
                    adapter.launch(e, v);
                }
            }
        }

        @Override
        public boolean onLongClick(View v) {
            int pos = getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION || pos >= adapter.items.size()) return false;
            Entry e = adapter.items.get(pos);
            if (e.kind == Entry.EMPTY) return false;
            if (adapter.tileMenu) {
                if (listener != null) listener.onTileLongPress(pos, v);
                return true;
            }
            Intent i = SystemSettings.appInfo(adapter.ctx, e.pkg);
            if (i == null) return true;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                adapter.ctx.startActivity(i);
            } catch (ActivityNotFoundException | SecurityException ignored) {
            }
            return true;
        }

        @Override
        public boolean onKey(View view, int keyCode, KeyEvent event) {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (keyCode != KeyEvent.KEYCODE_DPAD_LEFT
                    && keyCode != KeyEvent.KEYCODE_DPAD_RIGHT
                    && keyCode != KeyEvent.KEYCODE_DPAD_UP
                    && keyCode != KeyEvent.KEYCODE_DPAD_DOWN) {
                return false;
            }
            int pos = getBindingAdapterPosition();
            return listener != null && pos != RecyclerView.NO_POSITION && listener.onTileVerticalKey(pos, keyCode);
        }
    }
}
