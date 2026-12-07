package com.gathin.tvhome;

import android.accessibilityservice.AccessibilityService;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Apple TV-inspired Launcher Settings screen.
 * Preserves all CleanYourTV v8 preferences, device compatibility switches, backup/restore,
 * and Wi-Fi transfer routing with single-stop D-pad focus and exact focus/scroll restoration.
 */
public final class LauncherSettingsActivity extends Activity {
    static final String EXTRA_REORDER = "reorder";
    static final int[] DOCK_OPACITIES = {100, 70, 50, 30};

    private static final int PICK_WALLPAPER_REQUEST = 1042;
    private static final int PICK_SCREENSAVER_WALLPAPER_REQUEST = 1043;
    private static final int MAX_WALLPAPER_BYTES = 15 * 1024 * 1024;
    private static final String PREV_WALLPAPER_KEY = "prev_wallpaper_choice";

    private static final String STATE_SCREEN_IDS = "nav_ids";
    private static final String STATE_FOCUSED_KEYS = "nav_focus";
    private static final String STATE_SCROLL_YS = "nav_scrolls";
    private static final String STATE_PENDING_KEY = "pending_focus";
    private static final String STATE_PENDING_SCROLL = "pending_scroll";

    private static final String SCR_ROOT = "root";
    private static final String SCR_GENERAL = "general";
    private static final String SCR_APPEARANCE = "appearance";
    private static final String SCR_APPEARANCE_MODE = "appearance_mode";
    private static final String SCR_HOME_SIZE = "home_size";
    private static final String SCR_WALLPAPER_PICKER = "wallpaper_picker";
    private static final String SCR_WALLPAPER_DIM = "wallpaper_dim";
    private static final String SCR_GLASS_GLOW = "glass_glow";
    private static final String SCR_CLOCK_HEADER = "clock_header";
    private static final String SCR_CLOCK_FORMAT = "clock_format";
    private static final String SCR_ACCESSIBILITY = "accessibility";
    private static final String SCR_ABOUT = "about";
    private static final String SCR_HOME_SCREEN = "home_screen";
    private static final String SCR_HOME_LAYOUT = "home_layout";
    private static final String SCR_COLUMNS = "columns";
    private static final String SCR_ROWS_BELOW = "rows_below";
    private static final String SCR_DOCK_OPACITY = "dock_opacity";
    private static final String SCR_CINEMATIC = "cinematic";
    private static final String SCR_CINEMATIC_ART = "cinematic_art";
    private static final String SCR_CINEMATIC_SCRIM = "cinematic_scrim";
    private static final String SCR_SKY_INTENSITY = "sky_intensity";
    private static final String SCR_LIBRARY_OPTIONS = "library_options";
    private static final String SCR_TILE_INPUT_OPTIONS = "tile_input_options";
    private static final String SCR_VIDEO_AUDIO = "video_audio";
    private static final String SCR_NOW_PLAYING = "now_playing";
    private static final String SCR_EDIT_QS_CONTROLS = "edit_qs_controls";
    private static final String SCR_SCREENSAVER = "screensaver";
    private static final String SCR_SS_IDLE_TIMEOUT = "ss_idle_timeout";
    private static final String SCR_SS_BACKGROUND = "ss_background";
    private static final String SCR_SS_WALLPAPER_PICKER = "ss_wallpaper_picker";
    private static final String SCR_SS_DIM = "ss_dim";
    private static final String SCR_NOTIFICATIONS = "notifications";
    private static final String SCR_REMOTES_DEVICES = "remotes_devices";
    private static final String SCR_APPS = "apps";
    private static final String SCR_HIDDEN_APPS = "hidden_apps";
    private static final String SCR_NETWORK = "network";
    private static final String SCR_NETWORK_APPEARANCE = "network_appearance";
    private static final String SCR_TRANSFER_BACKUP = "transfer_backup";
    private static final String SCR_SYSTEM = "system";
    private static final String SCR_SLEEP_TIMER = "sleep_timer";
    private static final String SCR_STARTUP_DEST = "startup_dest";
    private static final String SCR_STARTUP_APP_PICKER = "startup_app_picker";
    private static final String SCR_ADVANCED = "advanced";
    private static final String SCR_STARTUP_NET_WAIT = "startup_net_wait";
    private static final String SCR_DEVICE_COMPAT = "device_compat";

    private static final class NavFrame {
        final String id;
        String focusedKey;
        int scrollY;

        NavFrame(String id, String focusedKey, int scrollY) {
            this.id = id;
            this.focusedKey = focusedKey;
            this.scrollY = scrollY;
        }
    }

    private SharedPreferences choices;
    private Config config;
    private boolean animateTransitions;
    private boolean anyChange;

    private View settingsRoot;
    private View leftPane;
    private View rightPane;
    private DeviceHeroView deviceHero;
    private View submenuHeroBox;
    private ImageView heroIcon;
    private TextView heroHeading;
    private TextView heroSummary;
    private View wallpaperPreviewBox;
    private View wallpaperPreviewFrame;
    private ImageView wallpaperPreviewImg;
    private TextView wallpaperPreviewCaption;
    private boolean backPressedDown;
    private boolean backupBusy;
    private TextView settingsBreadcrumb;
    private TextView settingsTitle;
    private ScrollView settingsScroll;
    private LinearLayout settingsRows;

    private final ArrayList<NavFrame> navStack = new ArrayList<>();
    private final List<View> renderedRows = new ArrayList<>();
    private String pendingFocusKey;
    private int pendingScrollY = -1;
    private int previewLoadGeneration;
    private Bitmap currentPreviewBitmap;
    private Runnable pendingPreviewTask;
    private Runnable pendingScrollRestore;
    private String lastLeftVisualKey;
    private static final long PREVIEW_DWELL_MS = 65L;
    private boolean firstResume = true;
    private TvOsTheme.Palette palette = TvOsTheme.DARK_GLASS;
    private int appliedBackdropPaletteId = -1;
    private String cachedVersionShort;
    private android.graphics.drawable.Drawable.ConstantState chevronIconState;
    private android.graphics.drawable.Drawable.ConstantState checkIconState;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable appearanceBoundaryCheck = this::checkAppearanceBoundary;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        choices = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        config = Config.load(this);
        animateTransitions = config.animations && !config.reducedMotion;
        if (animateTransitions) {
            Motion.applyEnterTransition(this, true);
        } else {
            Motion.applyFadeTransition(this, config.animations);
        }
        setContentView(R.layout.activity_launcher_settings);
        getWindow().setFormat(android.graphics.PixelFormat.RGBA_8888);
        getWindow().setBackgroundDrawable(null);

        settingsRoot = findViewById(R.id.settingsRoot);
        leftPane = findViewById(R.id.leftPane);
        rightPane = findViewById(R.id.rightPane);
        if (leftPane != null) leftPane.forceHasOverlappingRendering(false);
        if (rightPane != null) rightPane.forceHasOverlappingRendering(false);
        deviceHero = findViewById(R.id.deviceHero);
        submenuHeroBox = findViewById(R.id.submenuHeroBox);
        heroIcon = findViewById(R.id.heroIcon);
        heroHeading = findViewById(R.id.heroHeading);
        heroSummary = findViewById(R.id.heroSummary);
        wallpaperPreviewBox = findViewById(R.id.wallpaperPreviewBox);
        wallpaperPreviewImg = findViewById(R.id.wallpaperPreviewImg);
        wallpaperPreviewCaption = findViewById(R.id.wallpaperPreviewCaption);
        settingsBreadcrumb = findViewById(R.id.settingsBreadcrumb);
        settingsTitle = findViewById(R.id.settingsTitle);
        settingsScroll = findViewById(R.id.settingsScroll);
        settingsRows = findViewById(R.id.settingsRows);

        View previewFrame = findViewById(R.id.wallpaperPreviewFrame);
        wallpaperPreviewFrame = previewFrame;
        if (previewFrame != null) {
            final float r = AppleTvUi.dp(this, TvOsTheme.ROW_RADIUS_DP);
            previewFrame.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
                }
            });
            previewFrame.setClipToOutline(true);
        }

        if (savedInstanceState != null) {
            ArrayList<String> ids = savedInstanceState.getStringArrayList(STATE_SCREEN_IDS);
            ArrayList<String> keys = savedInstanceState.getStringArrayList(STATE_FOCUSED_KEYS);
            int[] scrolls = savedInstanceState.getIntArray(STATE_SCROLL_YS);
            if (ids != null && !ids.isEmpty()) {
                for (int i = 0; i < ids.size(); i++) {
                    String k = (keys != null && i < keys.size()) ? keys.get(i) : null;
                    int sy = (scrolls != null && i < scrolls.length) ? scrolls[i] : 0;
                    navStack.add(new NavFrame(ids.get(i), k, sy));
                }
            }
            pendingFocusKey = savedInstanceState.getString(STATE_PENDING_KEY, null);
            pendingScrollY = savedInstanceState.getInt(STATE_PENDING_SCROLL, -1);
        }
        if (navStack.isEmpty()) {
            navStack.add(new NavFrame(SCR_ROOT, "cat_general", 0));
        }

        applyRootBackdrop();
        renderCurrentScreen(pendingFocusKey, pendingScrollY);
        pendingFocusKey = null;
        pendingScrollY = -1;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (firstResume) {
            firstResume = false;
            UiFeedback.refresh(this);
            scheduleAppearanceBoundary();
            return;
        }
        UiFeedback.refresh(this);
        config = Config.load(this);
        animateTransitions = config.animations && !config.reducedMotion;
        applyRootBackdrop();
        if (pendingFocusKey != null || pendingScrollY >= 0) {
            renderCurrentScreen(pendingFocusKey, pendingScrollY, false);
            pendingFocusKey = null;
            pendingScrollY = -1;
        } else if (!navStack.isEmpty()) {
            String curKey = currentFocusedKey();
            int curScroll = settingsScroll != null ? settingsScroll.getScrollY() : 0;
            renderCurrentScreen(curKey, curScroll, false);
        }
        scheduleAppearanceBoundary();
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(appearanceBoundaryCheck);
        super.onPause();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        checkAppearanceBoundary();
    }

    private void scheduleAppearanceBoundary() {
        handler.removeCallbacks(appearanceBoundaryCheck);
        if (config != null && TvOsTheme.APPEARANCE_AUTO.equals(config.appearance)) {
            handler.postDelayed(appearanceBoundaryCheck, TvOsTheme.msUntilNextBoundary(this));
        }
    }

    private void checkAppearanceBoundary() {
        if (config == null) return;
        TvOsTheme.Palette next = TvOsTheme.resolve(this, config);
        if (next.id != palette.id) {
            applyRootBackdrop();
            if (!navStack.isEmpty()) {
                String curKey = currentFocusedKey();
                int curScroll = settingsScroll != null ? settingsScroll.getScrollY() : 0;
                renderCurrentScreen(curKey, curScroll, false);
            }
        }
        scheduleAppearanceBoundary();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        captureCurrentFocusToTop();
        ArrayList<String> ids = new ArrayList<>(navStack.size());
        ArrayList<String> keys = new ArrayList<>(navStack.size());
        int[] scrolls = new int[navStack.size()];
        for (int i = 0; i < navStack.size(); i++) {
            ids.add(navStack.get(i).id);
            keys.add(navStack.get(i).focusedKey);
            scrolls[i] = navStack.get(i).scrollY;
        }
        outState.putStringArrayList(STATE_SCREEN_IDS, ids);
        outState.putStringArrayList(STATE_FOCUSED_KEYS, keys);
        outState.putIntArray(STATE_SCROLL_YS, scrolls);
        outState.putString(STATE_PENDING_KEY, pendingFocusKey);
        outState.putInt(STATE_PENDING_SCROLL, pendingScrollY);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (deviceHero != null) {
            deviceHero.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        }
    }

    @Override
    protected void onStop() {
        if (rightPane != null) {
            rightPane.animate().cancel();
            rightPane.setLayerType(View.LAYER_TYPE_NONE, null);
        }
        if (leftPane != null) leftPane.animate().cancel();
        if (settingsScroll != null && pendingScrollRestore != null) {
            settingsScroll.removeCallbacks(pendingScrollRestore);
            pendingScrollRestore = null;
        }
        if (deviceHero != null) {
            deviceHero.setLayerType(View.LAYER_TYPE_NONE, null);
        }
        releaseWallpaperPreviewBitmap();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (rightPane != null) {
            rightPane.animate().cancel();
            rightPane.setLayerType(View.LAYER_TYPE_NONE, null);
        }
        if (leftPane != null) leftPane.animate().cancel();
        handler.removeCallbacksAndMessages(null);
        releaseWallpaperPreviewBitmap();
        super.onDestroy();
    }

    @Override
    public void finish() {
        if (anyChange) setResult(RESULT_OK);
        super.finish();
        if (animateTransitions) {
            Motion.applyExitTransition(this, true);
        } else {
            Motion.applyFadeTransition(this, config != null && config.animations);
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) backPressedDown = true;
                return true;
            }
            if (event.getAction() == KeyEvent.ACTION_UP) {
                boolean valid = backPressedDown && !event.isCanceled();
                backPressedDown = false;
                if (!valid) return true;
                if (popScreen()) return true;
                finish();
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (!popScreen()) {
            super.onBackPressed();
        }
    }

    private void applyRootBackdrop() {
        TvOsTheme.Palette next = TvOsTheme.resolve(this, config);
        if (next.id == appliedBackdropPaletteId && palette.id == next.id) return;
        palette = next;
        appliedBackdropPaletteId = next.id;
        AppleTvUi.invalidatePaletteCaches();
        if (settingsRoot != null) {
            settingsRoot.setBackground(AppleTvUi.screenBgDrawable(palette));
        }
        if (deviceHero != null) deviceHero.setPalette(palette);
        if (heroIcon != null) heroIcon.setImageTintList(ColorStateList.valueOf(palette.iconPrimary));
        if (heroHeading != null) heroHeading.setTextColor(palette.textPrimary);
        if (heroSummary != null) heroSummary.setTextColor(palette.textSecondary);
        if (wallpaperPreviewFrame != null) wallpaperPreviewFrame.setBackgroundColor(palette.groupBg);
        if (wallpaperPreviewCaption != null) wallpaperPreviewCaption.setTextColor(palette.textSecondary);
        if (settingsBreadcrumb != null) settingsBreadcrumb.setTextColor(palette.accent);
        if (settingsTitle != null) settingsTitle.setTextColor(palette.textPrimary);
    }

    private NavFrame currentFrame() {
        return navStack.get(navStack.size() - 1);
    }

    private void captureCurrentFocusToTop() {
        if (navStack.isEmpty()) return;
        NavFrame top = currentFrame();
        String k = currentFocusedKey();
        if (k != null) top.focusedKey = k;
        if (settingsScroll != null) top.scrollY = settingsScroll.getScrollY();
    }

    private String currentFocusedKey() {
        View focused = getCurrentFocus();
        if (focused != null && focused.getTag() instanceof String) {
            return (String) focused.getTag();
        }
        for (View row : renderedRows) {
            if (row.hasFocus() && row.getTag() instanceof String) {
                return (String) row.getTag();
            }
        }
        return currentFrame().focusedKey;
    }

    private void pushScreen(String screenId) {
        String prevLeftKey = lastLeftVisualKey;
        captureCurrentFocusToTop();
        pendingFocusKey = null;
        pendingScrollY = -1;
        navStack.add(new NavFrame(screenId, null, 0));
        renderCurrentScreen(null, 0, false);
        boolean leftChanged = prevLeftKey == null || !prevLeftKey.equals(lastLeftVisualKey);
        animateSubmenuTransition(1, leftChanged);
    }

    private boolean popScreen() {
        if (navStack.size() <= 1) return false;
        String prevLeftKey = lastLeftVisualKey;
        pendingFocusKey = null;
        pendingScrollY = -1;
        navStack.remove(navStack.size() - 1);
        NavFrame target = currentFrame();
        renderCurrentScreen(target.focusedKey, target.scrollY, false);
        boolean leftChanged = prevLeftKey == null || !prevLeftKey.equals(lastLeftVisualKey);
        animateSubmenuTransition(-1, leftChanged);
        return true;
    }

    /**
     * Seamless Apple TV-style directional depth slide + crossfade when drilling into or back out of submenus.
     * Keeps the left illustration steady when its graphic stays relevant, fading locally only when it changes.
     */
    private void animateSubmenuTransition(int direction, boolean leftChanged) {
        if (direction == 0 || config == null) return;
        boolean animOn = config.animations && Motion.animatorsEnabled();
        if (!animOn) {
            if (rightPane != null) {
                rightPane.animate().cancel();
                rightPane.setAlpha(1f);
                rightPane.setTranslationX(0f);
            }
            if (leftPane != null) {
                leftPane.animate().cancel();
                leftPane.setAlpha(1f);
            }
            return;
        }
        boolean rtl = getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        long dur = Motion.scaleDuration(config.reducedMotion ? Motion.REDUCED_MS
                : (direction > 0 ? Motion.SETTINGS_NAV_FWD_MS : Motion.SETTINGS_NAV_BACK_MS));
        if (rightPane != null) {
            rightPane.animate().cancel();
            rightPane.setAlpha(0f);
            float dx = config.reducedMotion ? 0f
                    : AppleTvUi.dp(this, direction > 0 ? Motion.SETTINGS_NAV_TRAVEL_DP : -Motion.SETTINGS_NAV_TRAVEL_DP)
                    * (rtl ? -1f : 1f);
            rightPane.setTranslationX(dx);
            rightPane.animate()
                    .alpha(1f)
                    .translationX(0f)
                    .setDuration(dur)
                    .setInterpolator(Motion.EASE_OUT)
                    .start();
        }
        if (leftPane != null) {
            leftPane.animate().cancel();
            if (leftChanged) {
                leftPane.setAlpha(0.35f);
                leftPane.animate()
                        .alpha(1f)
                        .setDuration(config.reducedMotion ? Motion.REDUCED_MS : 120L)
                        .setInterpolator(Motion.EASE_OUT)
                        .start();
            } else {
                leftPane.setAlpha(1f);
            }
        }
    }

    private void renderCurrentScreen(String restoreFocusKey, int restoreScrollY) {
        renderCurrentScreen(restoreFocusKey, restoreScrollY, true);
    }

    private void renderCurrentScreen(String restoreFocusKey, int restoreScrollY, boolean reloadConfig) {
        if (reloadConfig || config == null) {
            config = Config.load(this);
            animateTransitions = config.animations && !config.reducedMotion;
            applyRootBackdrop();
        }

        if (settingsScroll != null && pendingScrollRestore != null) {
            settingsScroll.removeCallbacks(pendingScrollRestore);
            pendingScrollRestore = null;
        }

        String screenId = currentFrame().id;
        renderedRows.clear();
        settingsRows.removeAllViews();

        updateHeaderAndLeftPane(screenId);
        populateScreen(screenId);
        wireFocusChain();

        final View targetFocus = findRowByKey(restoreFocusKey);
        final View focusTarget = targetFocus != null ? targetFocus
                : (renderedRows.isEmpty() ? null : renderedRows.get(0));
        final int targetScroll = Math.max(0, restoreScrollY);
        // Commit focus immediately so the destination focus indicator and OK/Back routing are active on Frame 0.
        if (focusTarget != null) {
            focusTarget.requestFocus();
        }
        final String expectedScreenId = screenId;
        Runnable restoreTask = () -> {
            pendingScrollRestore = null;
            if (isFinishing() || isDestroyed() || navStack.isEmpty()
                    || !expectedScreenId.equals(currentFrame().id)) return;
            settingsScroll.scrollTo(0, targetScroll);
            if (focusTarget != null && focusTarget.isAttachedToWindow() && getCurrentFocus() == null) {
                focusTarget.requestFocus();
            }
        };
        pendingScrollRestore = restoreTask;
        settingsScroll.post(restoreTask);
    }

    private View findRowByKey(String key) {
        if (key == null) return null;
        for (View v : renderedRows) {
            if (key.equals(v.getTag())) return v;
        }
        return null;
    }

    private void wireFocusChain() {
        int count = renderedRows.size();
        for (int i = 0; i < count; i++) {
            View row = renderedRows.get(i);
            int id = row.getId();
            row.setNextFocusLeftId(id);
            row.setNextFocusRightId(id);
            row.setNextFocusUpId(i > 0 ? renderedRows.get(i - 1).getId() : id);
            row.setNextFocusDownId(i + 1 < count ? renderedRows.get(i + 1).getId() : id);
        }
    }

    private void updateHeaderAndLeftPane(String screenId) {
        boolean isRoot = SCR_ROOT.equals(screenId);
        boolean isWallpaperPicker = SCR_WALLPAPER_PICKER.equals(screenId)
                || SCR_SS_WALLPAPER_PICKER.equals(screenId);

        settingsTitle.setText(titleForScreen(screenId));
        if (isRoot || navStack.size() <= 1) {
            settingsBreadcrumb.setVisibility(View.GONE);
        } else {
            boolean rtl = getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            String sep = rtl ? " \u2039 " : " \u203A ";
            StringBuilder crumb = new StringBuilder();
            for (int i = 0; i < navStack.size() - 1; i++) {
                if (i > 0) crumb.append(sep);
                crumb.append(titleForScreen(navStack.get(i).id));
            }
            settingsBreadcrumb.setText(crumb.toString());
            settingsBreadcrumb.setTextColor(palette.accent);
            settingsBreadcrumb.setVisibility(View.VISIBLE);
        }

        if (isRoot) {
            lastLeftVisualKey = "root";
            releaseWallpaperPreviewBitmap();
            deviceHero.setVisibility(View.VISIBLE);
            submenuHeroBox.setVisibility(View.GONE);
            wallpaperPreviewBox.setVisibility(View.GONE);
        } else if (isWallpaperPicker) {
            lastLeftVisualKey = "wp";
            deviceHero.setVisibility(View.GONE);
            submenuHeroBox.setVisibility(View.GONE);
            wallpaperPreviewBox.setVisibility(View.VISIBLE);
        } else {
            int iconRes = iconForScreen(screenId);
            lastLeftVisualKey = "icon:" + iconRes;
            releaseWallpaperPreviewBitmap();
            deviceHero.setVisibility(View.GONE);
            wallpaperPreviewBox.setVisibility(View.GONE);
            submenuHeroBox.setVisibility(View.VISIBLE);
            heroIcon.setImageResource(iconRes);
            heroHeading.setText(titleForScreen(screenId));
            heroSummary.setText(defaultSummaryForScreen(screenId));
            heroSummary.setTextColor(palette.textSecondary);
        }
    }

    private String titleForScreen(String id) {
        switch (id) {
            case SCR_ROOT: return getString(R.string.settings_root_title);
            case SCR_GENERAL: return getString(R.string.cat_general);
            case SCR_APPEARANCE: return getString(R.string.sec_appearance);
            case SCR_APPEARANCE_MODE: return getString(R.string.set_appearance_mode);
            case SCR_HOME_SIZE: return getString(R.string.set_home_size);
            case SCR_WALLPAPER_PICKER: return getString(R.string.wallpaper_label);
            case SCR_WALLPAPER_DIM: return "Wallpaper Dimming";
            case SCR_GLASS_GLOW: return "Glass & Glow Effects";
            case SCR_CLOCK_HEADER: return getString(R.string.sec_clock_header);
            case SCR_CLOCK_FORMAT: return "Clock Format";
            case SCR_ACCESSIBILITY: return getString(R.string.sec_accessibility);
            case SCR_ABOUT: return getString(R.string.sec_about);
            case SCR_HOME_SCREEN: return getString(R.string.cat_home_screen);
            case SCR_HOME_LAYOUT: return getString(R.string.sec_home_layout);
            case SCR_COLUMNS: return getString(R.string.columns_label);
            case SCR_ROWS_BELOW: return getString(R.string.rows_below_dock_label);
            case SCR_DOCK_OPACITY: return getString(R.string.dock_opacity_label);
            case SCR_CINEMATIC: return getString(R.string.sec_cinematic_shelf);
            case SCR_CINEMATIC_ART: return "Shelf Artwork Opacity";
            case SCR_CINEMATIC_SCRIM: return "Shelf Scrim Strength";
            case SCR_SKY_INTENSITY: return "Time-of-Day Sky Glow";
            case SCR_LIBRARY_OPTIONS: return getString(R.string.sec_library_options);
            case SCR_TILE_INPUT_OPTIONS: return getString(R.string.sec_tile_input_options);
            case SCR_VIDEO_AUDIO: return getString(R.string.cat_video_audio);
            case SCR_NOW_PLAYING: return getString(R.string.sec_now_playing);
            case SCR_EDIT_QS_CONTROLS: return getString(R.string.qs_edit_controls);
            case SCR_SCREENSAVER: return getString(R.string.cat_screensaver);
            case SCR_SS_IDLE_TIMEOUT: return "Idle Timeout";
            case SCR_SS_BACKGROUND: return getString(R.string.set_ss_background);
            case SCR_SS_WALLPAPER_PICKER: return "Screensaver Wallpaper";
            case SCR_SS_DIM: return "Screensaver Dimming";
            case SCR_NOTIFICATIONS: return getString(R.string.cat_notifications);
            case SCR_REMOTES_DEVICES: return getString(R.string.cat_remotes_devices);
            case SCR_APPS: return getString(R.string.cat_apps);
            case SCR_HIDDEN_APPS: return getString(R.string.hidden_apps_label);
            case SCR_NETWORK: return getString(R.string.cat_network);
            case SCR_NETWORK_APPEARANCE: return "Top Bar Network Options";
            case SCR_TRANSFER_BACKUP: return getString(R.string.cat_transfer_backup);
            case SCR_SYSTEM: return getString(R.string.cat_system);
            case SCR_SLEEP_TIMER: return getString(R.string.tile_sleep_timer);
            case SCR_STARTUP_DEST: return getString(R.string.set_startup_dest);
            case SCR_STARTUP_APP_PICKER: return getString(R.string.opt_selected_app);
            case SCR_ADVANCED: return getString(R.string.sec_advanced);
            case SCR_STARTUP_NET_WAIT: return "Startup Network Wait";
            case SCR_DEVICE_COMPAT: return getString(R.string.sec_device_compatibility);
            default: return getString(R.string.settings_root_title);
        }
    }

    private int iconForScreen(String id) {
        switch (id) {
            case SCR_APPEARANCE:
            case SCR_APPEARANCE_MODE:
            case SCR_WALLPAPER_DIM:
            case SCR_GLASS_GLOW:
            case SCR_SKY_INTENSITY:
                return R.drawable.ic_picture;
            case SCR_VIDEO_AUDIO:
            case SCR_NOW_PLAYING:
                return R.drawable.ic_music;
            case SCR_SCREENSAVER:
            case SCR_SS_IDLE_TIMEOUT:
            case SCR_SS_BACKGROUND:
            case SCR_SS_DIM:
                return R.drawable.ic_screensaver;
            case SCR_NOTIFICATIONS:
                return R.drawable.ic_notifications;
            case SCR_REMOTES_DEVICES:
            case SCR_DEVICE_COMPAT:
                return R.drawable.ic_remote;
            case SCR_APPS:
            case SCR_HIDDEN_APPS:
            case SCR_HOME_SCREEN:
            case SCR_HOME_LAYOUT:
            case SCR_HOME_SIZE:
            case SCR_COLUMNS:
            case SCR_ROWS_BELOW:
            case SCR_DOCK_OPACITY:
            case SCR_CINEMATIC:
            case SCR_CINEMATIC_ART:
            case SCR_CINEMATIC_SCRIM:
            case SCR_LIBRARY_OPTIONS:
            case SCR_TILE_INPUT_OPTIONS:
                return R.drawable.ic_apps;
            case SCR_NETWORK:
            case SCR_NETWORK_APPEARANCE:
                return R.drawable.ic_wifi;
            case SCR_TRANSFER_BACKUP:
                return R.drawable.ic_sync;
            case SCR_SLEEP_TIMER:
                return R.drawable.ic_timer;
            default:
                return R.drawable.ic_settings;
        }
    }

    private String defaultSummaryForScreen(String id) {
        switch (id) {
            case SCR_GENERAL: return "Appearance, clock display, accessibility, language and device details.";
            case SCR_APPEARANCE: return "Configure Light/Dark/Automatic theme, Home screen size, wallpaper, motion and sounds.";
            case SCR_APPEARANCE_MODE: return getString(R.string.set_appearance_desc);
            case SCR_HOME_SIZE: return getString(R.string.set_home_size_desc);
            case SCR_ACCESSIBILITY: return getString(R.string.set_reduce_transparency_desc);
            case SCR_HOME_SCREEN: return "Customize top bar buttons, stats readout, grid layout and App Library.";
            case SCR_VIDEO_AUDIO: return "Now Playing visibility on Home and Quick Settings, plus Android display and audio.";
            case SCR_NOW_PLAYING: return "Toggle Now Playing independently on Home and Quick Settings. Media keeps playing when hidden.";
            case SCR_SCREENSAVER: return "Configure idle clock activation, monthly calendar, background style and dimming.";
            case SCR_NOTIFICATIONS: return "View cached notifications or configure notification access in Android.";
            case SCR_REMOTES_DEVICES: return "Remap remote keys, edit Quick Settings tiles, or pair Bluetooth accessories.";
            case SCR_APPS: return "Manage hidden Home apps and open Android application management.";
            case SCR_NETWORK: return "View live connection status and open Android network and VPN settings.";
            case SCR_TRANSFER_BACKUP: return "Start local Wi-Fi transfer, manage pairing PIN, or back up and restore settings.";
            case SCR_SYSTEM: return "Sleep timer, startup behavior, memory optimization, and TV system settings.";
            case SCR_DEVICE_COMPAT: return "Hardware-specific remote key filtering, volume handling, and power-on behavior.";
            default: return "";
        }
    }

    private void populateScreen(String id) {
        switch (id) {
            case SCR_ROOT: buildRootScreen(); break;
            case SCR_GENERAL: buildGeneralScreen(); break;
            case SCR_APPEARANCE: buildAppearanceScreen(); break;
            case SCR_APPEARANCE_MODE: buildAppearanceModeScreen(); break;
            case SCR_HOME_SIZE: buildHomeSizeScreen(); break;
            case SCR_WALLPAPER_PICKER: buildWallpaperPickerScreen(); break;
            case SCR_WALLPAPER_DIM: buildPercentPickerScreen("wallpaper_dim", config.wallpaperDim, 0, 90, 10, false); break;
            case SCR_GLASS_GLOW: buildGlassGlowScreen(); break;
            case SCR_CLOCK_HEADER: buildClockHeaderScreen(); break;
            case SCR_CLOCK_FORMAT: buildClockFormatScreen(); break;
            case SCR_ACCESSIBILITY: buildAccessibilityScreen(); break;
            case SCR_ABOUT: buildAboutScreen(); break;
            case SCR_HOME_SCREEN: buildHomeScreen(); break;
            case SCR_HOME_LAYOUT: buildHomeLayoutScreen(); break;
            case SCR_COLUMNS: buildIntChoiceScreen("columns", config.columns, new int[]{4, 5, 6, 7}, "%d apps per row"); break;
            case SCR_ROWS_BELOW: buildIntChoiceScreen(Config.ROWS_BELOW_DOCK_KEY, config.rowsBelowDock, new int[]{0, 1, 2, 3}, "%d rows"); break;
            case SCR_DOCK_OPACITY: buildDockOpacityScreen(); break;
            case SCR_CINEMATIC: buildCinematicScreen(); break;
            case SCR_CINEMATIC_ART: buildPercentPickerScreen("cinematic_art", config.cinematicArt, 0, 100, 10, false); break;
            case SCR_CINEMATIC_SCRIM: buildPercentPickerScreen("cinematic_scrim", config.cinematicScrim, 0, 100, 10, false); break;
            case SCR_SKY_INTENSITY: buildPercentPickerScreen("sky_intensity", config.skyIntensity, 0, 100, 10, false); break;
            case SCR_LIBRARY_OPTIONS: buildLibraryOptionsScreen(); break;
            case SCR_TILE_INPUT_OPTIONS: buildTileInputOptionsScreen(); break;
            case SCR_VIDEO_AUDIO: buildVideoAudioScreen(); break;
            case SCR_NOW_PLAYING: buildNowPlayingScreen(); break;
            case SCR_EDIT_QS_CONTROLS: buildEditQsControlsScreen(); break;
            case SCR_SCREENSAVER: buildScreensaverScreen(); break;
            case SCR_SS_IDLE_TIMEOUT: buildIdleTimeoutScreen(); break;
            case SCR_SS_BACKGROUND: buildScreensaverBgScreen(); break;
            case SCR_SS_WALLPAPER_PICKER: buildScreensaverWallpaperPickerScreen(); break;
            case SCR_SS_DIM: buildPercentPickerScreen("clock_wallpaper_dim", config.clockWallpaperDim, 0, 90, 10, false); break;
            case SCR_NOTIFICATIONS: buildNotificationsScreen(); break;
            case SCR_REMOTES_DEVICES: buildRemotesDevicesScreen(); break;
            case SCR_APPS: buildAppsScreen(); break;
            case SCR_HIDDEN_APPS: buildHiddenAppsScreen(); break;
            case SCR_NETWORK: buildNetworkScreen(); break;
            case SCR_NETWORK_APPEARANCE: buildNetworkAppearanceScreen(); break;
            case SCR_TRANSFER_BACKUP: buildTransferBackupScreen(); break;
            case SCR_SYSTEM: buildSystemScreen(); break;
            case SCR_SLEEP_TIMER: buildSleepTimerScreen(); break;
            case SCR_STARTUP_DEST: buildStartupDestScreen(); break;
            case SCR_STARTUP_APP_PICKER: buildStartupAppPickerScreen(); break;
            case SCR_ADVANCED: buildAdvancedScreen(); break;
            case SCR_STARTUP_NET_WAIT: buildStartupNetWaitScreen(); break;
            case SCR_DEVICE_COMPAT: buildDeviceCompatScreen(); break;
        }
    }

    private void buildRootScreen() {
        addNavRow("cat_general", R.drawable.ic_settings, getString(R.string.cat_general), null, null, () -> pushScreen(SCR_GENERAL));
        addNavRow("cat_home_screen", R.drawable.ic_apps, getString(R.string.cat_home_screen), null, null, () -> pushScreen(SCR_HOME_SCREEN));
        addNavRow("cat_video_audio", R.drawable.ic_sound, getString(R.string.cat_video_audio), null, null, () -> pushScreen(SCR_VIDEO_AUDIO));
        addNavRow("cat_screensaver", R.drawable.ic_screensaver, getString(R.string.cat_screensaver), null, null, () -> pushScreen(SCR_SCREENSAVER));
        addNavRow("cat_notifications", R.drawable.ic_notifications, getString(R.string.cat_notifications), null, null, () -> pushScreen(SCR_NOTIFICATIONS));
        addNavRow("cat_remotes_devices", R.drawable.ic_remote, getString(R.string.cat_remotes_devices), null, null, () -> pushScreen(SCR_REMOTES_DEVICES));
        addNavRow("cat_apps", R.drawable.ic_apps, getString(R.string.cat_apps), null, null, () -> pushScreen(SCR_APPS));
        addNavRow("cat_network", R.drawable.ic_wifi, getString(R.string.cat_network), null, null, () -> pushScreen(SCR_NETWORK));
        addNavRow("cat_transfer_backup", R.drawable.ic_sync, getString(R.string.cat_transfer_backup), null, null, () -> pushScreen(SCR_TRANSFER_BACKUP));
        addNavRow("cat_system", R.drawable.ic_boost, getString(R.string.cat_system), null, null, () -> pushScreen(SCR_SYSTEM));
    }

    private void buildGeneralScreen() {
        addNavRow("sec_appearance", R.drawable.ic_picture, getString(R.string.sec_appearance), appearanceSummaryLabel(),
                "Light, Dark, Automatic appearance, Home screen size, wallpaper, motion, and sounds.",
                () -> pushScreen(SCR_APPEARANCE));
        addNavRow("sec_clock_header", R.drawable.ic_timer, getString(R.string.sec_clock_header), clockFormatLabel(config.clockFormat),
                "Clock 12/24-hour format and top header date styling.", () -> pushScreen(SCR_CLOCK_HEADER));
        addNavRow("sec_accessibility", R.drawable.ic_info, getString(R.string.sec_accessibility),
                config.reduceTransparency ? "Reduce Transparency On" : null,
                getString(R.string.set_reduce_transparency_desc), () -> pushScreen(SCR_ACCESSIBILITY));
        addNavRow("sys_language", R.drawable.ic_settings, "Language (Android Settings)", Locale.getDefault().getDisplayName(),
                "Opens Android language preferences.", () -> launchAndroidSettings(Settings.ACTION_LOCALE_SETTINGS));
        if (cachedVersionShort == null) cachedVersionShort = TvOsTheme.versionShort(this);
        addNavRow("sec_about", R.drawable.ic_info, getString(R.string.sec_about), cachedVersionShort,
                "Launcher version and TV hardware details.", () -> pushScreen(SCR_ABOUT));
    }

    private String appearanceSummaryLabel() {
        if (TvOsTheme.APPEARANCE_LIGHT.equals(config.appearance)) {
            return getString(R.string.opt_appearance_light);
        }
        if (TvOsTheme.APPEARANCE_AUTO.equals(config.appearance)) {
            String resolved = palette.light
                    ? getString(R.string.opt_appearance_light)
                    : getString(R.string.opt_appearance_dark);
            return getString(R.string.set_appearance_auto_fmt, resolved);
        }
        return getString(R.string.opt_appearance_dark);
    }

    private String homeSizeSummaryLabel() {
        String preset = TvOsTheme.effectiveHomeSizePreset(config.homeSizePreset, config.columns);
        if (TvOsTheme.SIZE_DEFAULT.equals(preset)) return getString(R.string.opt_size_default);
        if (TvOsTheme.SIZE_LARGE.equals(preset)) return getString(R.string.opt_size_large);
        return getString(R.string.opt_size_custom_fmt, config.columns);
    }

    private void buildAppearanceScreen() {
        addSectionHeader("Theme & Sizing");
        addInlineSelectorRow("pick_appearance_mode", R.drawable.ic_picture,
                getString(R.string.set_appearance_mode), appearanceSummaryLabel(),
                getString(R.string.set_appearance_desc), delta -> {
                    String[] modes = {TvOsTheme.APPEARANCE_DARK, TvOsTheme.APPEARANCE_LIGHT, TvOsTheme.APPEARANCE_AUTO};
                    String cur = TvOsTheme.normalizeAppearance(config.appearance);
                    int idx = 0;
                    for (int i = 0; i < modes.length; i++) if (modes[i].equals(cur)) { idx = i; break; }
                    String next = modes[(idx + delta + modes.length) % modes.length];
                    choices.edit().putString(Config.APPEARANCE_KEY, next).apply();
                    markChanged();
                    refreshSurfacePaletteInPlace();
                    scheduleAppearanceBoundary();
                    return appearanceSummaryLabel();
                }, () -> pushScreen(SCR_APPEARANCE_MODE));
        addInlineSelectorRow("pick_home_size", R.drawable.ic_apps,
                getString(R.string.set_home_size), homeSizeSummaryLabel(),
                getString(R.string.set_home_size_desc), delta -> {
                    stepHomeSizePreset(delta);
                    return homeSizeSummaryLabel();
                }, () -> pushScreen(SCR_HOME_SIZE));

        addSectionHeader("Wallpaper & Motion");
        boolean wpOn = isHomeWallpaperOn();
        addSwitchRow("sw_home_wallpaper", R.drawable.ic_picture, getString(R.string.set_home_wallpaper), wpOn,
                "Show wallpaper behind the Home screen grid.", v -> {
                    if (v) {
                        String prev = choices.getString(PREV_WALLPAPER_KEY, null);
                        if (isSelectableWallpaperChoice(prev, Config.dir(this))) {
                            choices.edit().putString(Config.WALLPAPER_CHOICE_KEY, prev).remove(PREV_WALLPAPER_KEY).apply();
                        } else {
                            choices.edit().putString(Config.WALLPAPER_CHOICE_KEY, WallpaperRotation.CHOICE_DEFAULT)
                                    .remove(PREV_WALLPAPER_KEY).apply();
                        }
                    } else {
                        String cur = choices.getString(Config.WALLPAPER_CHOICE_KEY, null);
                        if (cur != null && !WallpaperRotation.CHOICE_NONE.equals(cur)
                                && !WallpaperRotation.CHOICE_DEFAULT.equals(cur)) {
                            choices.edit().putString(PREV_WALLPAPER_KEY, cur).apply();
                        }
                        choices.edit().putString(Config.WALLPAPER_CHOICE_KEY, WallpaperRotation.CHOICE_NONE).apply();
                    }
                    markChanged();
                    updateRowValue("pick_wallpaper", currentWallpaperLabel());
                });

        addNavRow("pick_wallpaper", R.drawable.ic_picture, getString(R.string.wallpaper_label), currentWallpaperLabel(),
                "Choose a wallpaper, pick an image from storage, or upload from your phone.",
                () -> pushScreen(SCR_WALLPAPER_PICKER));

        addSliderRow("pick_wallpaper_dim", R.drawable.ic_picture, "Wallpaper Dimming", config.wallpaperDim,
                0, 90, 10, "%", "Darken the Home wallpaper to improve app icon legibility.",
                val -> {
                    choices.edit().putInt("wallpaper_dim", val).apply();
                    markChanged();
                });

        addSwitchRow("sw_animations", R.drawable.ic_boost, getString(R.string.animations), config.animations,
                getString(R.string.animations_summary), v -> {
                    choices.edit().putBoolean("animations", v).apply();
                    markChanged();
                });

        addSwitchRow("sw_advanced_effects", R.drawable.ic_screensaver, getString(R.string.advanced_effects), config.advancedEffects,
                getString(R.string.advanced_effects_summary), v -> {
                    choices.edit().putBoolean("advanced_effects", v).apply();
                    markChanged();
                });

        addSwitchRow("sw_interface_sounds", R.drawable.ic_sound, getString(R.string.set_interface_sounds),
                UiFeedback.isSoundsEnabled(this),
                getString(R.string.ui_sounds_summary), v -> {
                    choices.edit().putBoolean(UiFeedback.KEY_UI_SOUNDS, v).apply();
                    UiFeedback.refresh(this);
                    Config.invalidateCache();
                    config = Config.load(this);
                    anyChange = true;
                });

        addNavRow("sec_glass_glow", R.drawable.ic_picture, "Glass & Glow Effects", null,
                "Focus ring style, dock glow color, and time-of-day sky.", () -> pushScreen(SCR_GLASS_GLOW));
    }

    private void buildAppearanceModeScreen() {
        String cur = TvOsTheme.normalizeAppearance(config.appearance);
        addChoiceRow("app_light", getString(R.string.opt_appearance_light),
                TvOsTheme.APPEARANCE_LIGHT.equals(cur),
                () -> setHeroSummaryText("Native Blue Light palette across Home, Settings, Quick Settings, and overlays."), () -> {
                    choices.edit().putString(Config.APPEARANCE_KEY, TvOsTheme.APPEARANCE_LIGHT).apply();
                    markChanged();
                    applyRootBackdrop();
                    scheduleAppearanceBoundary();
                    popScreen();
                });
        addChoiceRow("app_dark", getString(R.string.opt_appearance_dark),
                TvOsTheme.APPEARANCE_DARK.equals(cur),
                () -> setHeroSummaryText("Native Blue Dark navy palette optimized for TV rooms and evening viewing."), () -> {
                    choices.edit().putString(Config.APPEARANCE_KEY, TvOsTheme.APPEARANCE_DARK).apply();
                    markChanged();
                    applyRootBackdrop();
                    scheduleAppearanceBoundary();
                    popScreen();
                });
        String autoResolved = TvOsTheme.resolveLight(TvOsTheme.APPEARANCE_AUTO,
                java.time.LocalDateTime.now().getHour() * 60 + java.time.LocalDateTime.now().getMinute(),
                TvOsTheme.sunMinutes(this)[0], TvOsTheme.sunMinutes(this)[1])
                ? getString(R.string.opt_appearance_light) : getString(R.string.opt_appearance_dark);
        addChoiceRow("app_auto", getString(R.string.set_appearance_auto_fmt, autoResolved),
                TvOsTheme.APPEARANCE_AUTO.equals(cur),
                () -> setHeroSummaryText("Switches automatically between Light during local daytime and Dark at night."), () -> {
                    choices.edit().putString(Config.APPEARANCE_KEY, TvOsTheme.APPEARANCE_AUTO).apply();
                    markChanged();
                    applyRootBackdrop();
                    scheduleAppearanceBoundary();
                    popScreen();
                });
    }

    private void buildHomeSizeScreen() {
        String preset = TvOsTheme.effectiveHomeSizePreset(config.homeSizePreset, config.columns);
        addChoiceRow("size_default", getString(R.string.opt_size_default),
                TvOsTheme.SIZE_DEFAULT.equals(preset),
                () -> setHeroSummaryText("tvOS 27 Default layout: 6 app tiles per row."), () -> {
                    choices.edit()
                            .putString(Config.HOME_SIZE_KEY, TvOsTheme.SIZE_DEFAULT)
                            .putInt("columns", TvOsTheme.DEFAULT_PRESET_COLUMNS)
                            .apply();
                    markChanged();
                    popScreen();
                });
        addChoiceRow("size_large", getString(R.string.opt_size_large),
                TvOsTheme.SIZE_LARGE.equals(preset),
                () -> setHeroSummaryText("tvOS 27 Large layout: bigger 5-column app tiles."), () -> {
                    choices.edit()
                            .putString(Config.HOME_SIZE_KEY, TvOsTheme.SIZE_LARGE)
                            .putInt("columns", TvOsTheme.LARGE_PRESET_COLUMNS)
                            .apply();
                    markChanged();
                    popScreen();
                });
        addNavRow("size_custom", getString(R.string.opt_size_custom_choose),
                TvOsTheme.SIZE_CUSTOM.equals(preset) ? getString(R.string.opt_size_custom_fmt, config.columns) : null,
                "Choose any custom column count from 4 to 7 tiles per row.",
                () -> pushScreen(SCR_COLUMNS));
    }

    private void setHeroSummaryText(String text) {
        if (heroSummary != null && submenuHeroBox != null && submenuHeroBox.getVisibility() == View.VISIBLE) {
            heroSummary.setText(text);
        }
    }

    private void buildWallpaperPickerScreen() {
        String chosen = choices.getString(Config.WALLPAPER_CHOICE_KEY, null);
        File dir = Config.dir(this);
        List<File> collection = dir == null ? Collections.emptyList()
                : WallpaperRotation.images(new File(dir, "wallpapers"));
        File customFile = findCustomWallpaperFile();
        String customPath = customFile != null ? customFile.getAbsolutePath() : null;
        boolean isCustomSelected = customFile != null && (customPath.equals(chosen)
                || customFile.getName().equals(chosen)
                || config.wallpapers.contains(customFile));
        boolean isCollectionSelected = chosen != null && WallpaperRotation.find(collection, chosen) != null;
        boolean defaultSelected = chosen == null || (!"none".equals(chosen) && !isCustomSelected && !isCollectionSelected);

        Runnable previewCurrent = () -> {
            if ("none".equals(chosen)) {
                updatePreview(null, getString(R.string.wallpaper_none));
            } else if (isCustomSelected) {
                updatePreview(customFile, getString(R.string.sync_custom));
            } else if (isCollectionSelected) {
                File f = WallpaperRotation.find(collection, chosen);
                updatePreview(f, R.drawable.default_wallpaper, f != null ? f.getName() : getString(R.string.wallpaper_theme_default));
            } else {
                updatePreview(findThemeDefaultFile(dir), R.drawable.default_wallpaper,
                        getString(R.string.wallpaper_theme_default));
            }
        };

        addChoiceRow("wp_default", getString(R.string.wallpaper_theme_default), defaultSelected,
                () -> updatePreview(findThemeDefaultFile(dir), R.drawable.default_wallpaper,
                        getString(R.string.wallpaper_theme_default)), () -> {
                    choices.edit().remove(Config.WALLPAPER_CHOICE_KEY).remove(PREV_WALLPAPER_KEY).apply();
                    markChanged();
                    popScreen();
                });

        addChoiceRow("wp_none", getString(R.string.wallpaper_none), "none".equals(chosen),
                () -> updatePreview(null, getString(R.string.wallpaper_none)), () -> {
                    choices.edit().putString(Config.WALLPAPER_CHOICE_KEY, "none").apply();
                    markChanged();
                    popScreen();
                });

        if (customFile != null) {
            final String path = customPath;
            addChoiceRow("wp_custom_saved", "Uploaded / Custom Image", isCustomSelected,
                    () -> updatePreview(customFile, "Custom Wallpaper"), () -> {
                        choices.edit().putString(Config.WALLPAPER_CHOICE_KEY, path)
                                .remove(PREV_WALLPAPER_KEY).apply();
                        markChanged();
                        popScreen();
                    });
            createRow("wp_clear_custom", R.drawable.ic_delete, getString(R.string.wallpaper_clear_custom),
                    null, "Delete the saved custom Home wallpaper and restore the default.",
                    RowKind.ACTION, false, () -> {
                        WallpaperSyncService.directClear(this, "home");
                        Toast.makeText(this, R.string.sync_cleared, Toast.LENGTH_SHORT).show();
                        markChanged();
                        renderCurrentScreen("wp_default", settingsScroll != null ? settingsScroll.getScrollY() : 0);
                    }, () -> updatePreview(customFile, "Custom Wallpaper"));
        }

        for (File f : collection) {
            final String name = f.getName();
            addChoiceRow("wp_file_" + name, name, name.equals(chosen),
                    () -> updatePreview(f, name), () -> {
                        choices.edit().putString(Config.WALLPAPER_CHOICE_KEY, name)
                                .remove(PREV_WALLPAPER_KEY).apply();
                        markChanged();
                        popScreen();
                    });
        }

        createRow("wp_pick_storage", 0, getString(R.string.wallpaper_custom_browse), null,
                "Open Android photo/image picker to import a JPG, PNG, or WebP image.",
                RowKind.ACTION, false, () -> launchDocumentImagePicker(PICK_WALLPAPER_REQUEST), previewCurrent);

        createRow("wp_upload_phone", 0, getString(R.string.set_upload_from_phone), syncServerStatusLabel(),
                "Start local Wi-Fi server to upload wallpapers from your phone.",
                RowKind.CHEVRON, false, () -> launchOwnedExternal(new Intent(this, WallpaperSyncActivity.class)), previewCurrent);
        previewCurrent.run();
    }

    private void buildGlassGlowScreen() {
        addInlineSelectorRow("glass_style_cycle", 0, "Focus Highlight Style", config.glassStyle,
                "Cycle between glass, rim, or halo highlight.", delta -> {
                    String[] opts = {Config.GLASS_DEFAULT, Config.GLASS_RIM, Config.GLASS_HALO};
                    int idx = 0;
                    for (int i = 0; i < opts.length; i++) if (opts[i].equals(config.glassStyle)) { idx = i; break; }
                    String next = opts[(idx + delta + opts.length) % opts.length];
                    choices.edit().putString("glass_style", next).apply();
                    markChanged();
                    return config.glassStyle;
                }, null);
        addInlineSelectorRow("glow_style_cycle", 0, "Ambient Glow Shape", config.glowStyle,
                "Switch between radial and horizon glow shapes.", delta -> {
                    String next = Config.GLOW_RADIAL.equals(config.glowStyle) ? Config.GLOW_HORIZON : Config.GLOW_RADIAL;
                    choices.edit().putString("glow_style", next).apply();
                    markChanged();
                    return config.glowStyle;
                }, null);
        addSwitchRow("sw_ambient_glow", "Dock Ambient Glow", config.ambientGlow,
                "Tint the background with the focused dock app's accent color.", v -> {
                    choices.edit().putBoolean("ambient_glow", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_app_glow", "Tile Focus Glow", config.appGlow,
                "Match each focused app tile's highlight to its icon color.", v -> {
                    choices.edit().putBoolean("app_glow", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_glow_snap", "Instant Glow Transitions", config.glowSnap,
                "Snap ambient glow color immediately instead of cross-fading.", v -> {
                    choices.edit().putBoolean("glow_snap", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_wp_true_color", "32-bit True Color Wallpaper", config.wallpaperTrueColor,
                "Higher gradient fidelity on 4K TVs (uses more memory).", v -> {
                    choices.edit().putBoolean("wallpaper_true_color", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_wp_captions", "Wallpaper Captions", config.wallpaperCaptions,
                "Display caption names for theme wallpaper collections.", v -> {
                    choices.edit().putBoolean("wallpaper_captions", v).apply();
                    markChanged();
                });
        addSliderRow("pick_sky", 0, "Time-of-Day Sky Glow", config.skyIntensity,
                0, 100, 10, "%", "Subtle ambient sky gradient when no wallpaper is shown.",
                val -> {
                    choices.edit().putInt("sky_intensity", val).apply();
                    markChanged();
                });
    }

    private void buildClockHeaderScreen() {
        addInlineSelectorRow("pick_clock_format", 0, "Clock Format", clockFormatLabel(config.clockFormat),
                "Choose System, 12-hour, or 24-hour clock format.", delta -> {
                    String[] opts = {"system", "12", "24"};
                    int idx = "12".equals(config.clockFormat) ? 1 : ("24".equals(config.clockFormat) ? 2 : 0);
                    String next = opts[(idx + delta + opts.length) % opts.length];
                    choices.edit().putString(Config.CLOCK_FORMAT_KEY, next).apply();
                    markChanged();
                    return clockFormatLabel(config.clockFormat);
                }, () -> pushScreen(SCR_CLOCK_FORMAT));
        addSwitchRow("sw_show_greeting", "Show Greeting", config.showGreeting,
                "Show time-of-day greeting above the clock.", v -> {
                    choices.edit().putBoolean("show_greeting", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_date_below", "Date Below Clock", config.dateBelowClock,
                "Place the date on its own line under the clock.", v -> {
                    choices.edit().putBoolean("date_below_clock", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_header_white", "Full-White Date & Divider", config.headerWhite,
                "Render the date in full bright white for extra contrast.", v -> {
                    choices.edit().putBoolean("header_white", v).apply();
                    markChanged();
                });
    }

    private void buildClockFormatScreen() {
        String cur = config.clockFormat;
        addChoiceRow("cf_system", getString(R.string.clock_format_system), !"12".equals(cur) && !"24".equals(cur),
                null, () -> {
                    choices.edit().putString(Config.CLOCK_FORMAT_KEY, "system").apply();
                    markChanged();
                    popScreen();
                });
        addChoiceRow("cf_12", getString(R.string.clock_format_12), "12".equals(cur), null, () -> {
            choices.edit().putString(Config.CLOCK_FORMAT_KEY, "12").apply();
            markChanged();
            popScreen();
        });
        addChoiceRow("cf_24", getString(R.string.clock_format_24), "24".equals(cur), null, () -> {
            choices.edit().putString(Config.CLOCK_FORMAT_KEY, "24").apply();
            markChanged();
            popScreen();
        });
    }

    private void buildAccessibilityScreen() {
        addSwitchRow("sw_reduce_transparency", getString(R.string.set_reduce_transparency), config.reduceTransparency,
                getString(R.string.set_reduce_transparency_desc), v -> {
                    choices.edit().putBoolean(Config.REDUCE_TRANSPARENCY_KEY, v).apply();
                    markChanged();
                    refreshSurfacePaletteInPlace();
                });
        addSwitchRow("sw_reduced_motion", "Reduced Motion", config.reducedMotion,
                "Replace spring bounce animations with short, calm transitions.", v -> {
                    choices.edit().putBoolean("reduced_motion", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_focus_overshoot", "Focus Spring Overshoot", config.focusOvershoot,
                "Allow focus highlights to slightly overshoot before settling.", v -> {
                    choices.edit().putBoolean("focus_overshoot", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_always_names", "Always Show App Names", config.alwaysShowNames,
                "Keep labels visible beneath every tile instead of only when focused.", v -> {
                    choices.edit().putBoolean("always_show_names", v).apply();
                    markChanged();
                });
    }

    private void buildAboutScreen() {
        addInfoRow("about_app", "Launcher", TvOsTheme.versionFullWithProfile(this));
        addInfoRow("about_theme_style", "Theme Style", getString(R.string.about_theme_native_blue));
        String mfg = Build.MANUFACTURER != null ? Build.MANUFACTURER.trim() : "";
        String mdl = Build.MODEL != null ? Build.MODEL.trim() : "";
        String deviceName = (!mfg.isEmpty() && mdl.toLowerCase(Locale.ROOT).startsWith(mfg.toLowerCase(Locale.ROOT)))
                ? mdl : (mfg.isEmpty() ? mdl : mfg + " " + mdl);
        addInfoRow("about_device", "Device", deviceName);
        addInfoRow("about_android", "Android Version", "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");
        addInfoRow("about_theme", "Theme Overlay", config.overlayApplied ? "Active (config.json)" : "Built-in defaults");
    }

    private void buildHomeScreen() {
        addSwitchRow("sw_inputs_btn", getString(R.string.set_show_inputs_btn), config.showInputsPill,
                "Show or hide the Inputs button on Home. Remote Input button keeps working.", v -> {
                    choices.edit().putBoolean("show_inputs_pill", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_network_btn", getString(R.string.set_show_network_btn), config.showNetworkPill,
                "Show or hide the Network button on Home.", v -> {
                    choices.edit().putBoolean("show_network_pill", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_stats", getString(R.string.set_show_memory_storage), config.showStats,
                getString(R.string.stats_summary), v -> {
                    choices.edit().putBoolean("show_stats", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_app_library", getString(R.string.set_enable_app_library), config.appLibrary,
                "Enable the full-catalog App Library drawer on Home.", v -> {
                    choices.edit().putBoolean("app_library", v).apply();
                    markChanged();
                });
        addActionRow("act_reorder", getString(R.string.reorder_apps), null,
                getString(R.string.reorder_apps_summary), () -> {
                    setResult(RESULT_OK, new Intent().putExtra(EXTRA_REORDER, true));
                    finish();
                });
        addNavRow("sec_home_layout", getString(R.string.sec_home_layout),
                config.columns + " col · " + config.dockOpacity + "%",
                "Grid columns, rows below dock, dock band opacity, and top bar appearance.",
                () -> pushScreen(SCR_HOME_LAYOUT));
        addNavRow("sec_cinematic", getString(R.string.sec_cinematic_shelf),
                config.cinematicHome ? getString(R.string.opt_on) : getString(R.string.opt_off),
                "Focused dock artwork banner and scrim opacity.", () -> pushScreen(SCR_CINEMATIC));
        addNavRow("sec_library_opts", getString(R.string.sec_library_options), null,
                "Top bar library shortcut and OK click behavior.", () -> pushScreen(SCR_LIBRARY_OPTIONS));
        addNavRow("sec_tile_input_opts", getString(R.string.sec_tile_input_options), null,
                "Hold-OK tile menu, uniform tiles, module cards, and input list filtering.",
                () -> pushScreen(SCR_TILE_INPUT_OPTIONS));
    }

    private void stepHomeSizePreset(int delta) {
        String cur = TvOsTheme.effectiveHomeSizePreset(config.homeSizePreset, config.columns);
        boolean nextLarge;
        if (TvOsTheme.SIZE_DEFAULT.equals(cur)) {
            nextLarge = true;
        } else if (TvOsTheme.SIZE_LARGE.equals(cur)) {
            nextLarge = false;
        } else {
            nextLarge = delta >= 0;
        }
        choices.edit()
                .putString(Config.HOME_SIZE_KEY, nextLarge ? TvOsTheme.SIZE_LARGE : TvOsTheme.SIZE_DEFAULT)
                .putInt("columns", nextLarge ? TvOsTheme.LARGE_PRESET_COLUMNS : TvOsTheme.DEFAULT_PRESET_COLUMNS)
                .apply();
        markChanged();
    }

    private void buildHomeLayoutScreen() {
        addInlineSelectorRow("pick_home_size_layout", 0, getString(R.string.set_home_size),
                homeSizeSummaryLabel(), getString(R.string.set_home_size_desc), delta -> {
                    stepHomeSizePreset(delta);
                    updateInlineRowValue("pick_columns", String.valueOf(config.columns));
                    return homeSizeSummaryLabel();
                }, () -> pushScreen(SCR_HOME_SIZE));
        addInlineSelectorRow("pick_columns", 0, getString(R.string.columns_label),
                String.valueOf(config.columns), "Number of app tiles shown per row (4 to 7).", delta -> {
                    int next = Math.max(4, Math.min(7, config.columns + delta));
                    choices.edit().putInt("columns", next).putString(Config.HOME_SIZE_KEY, TvOsTheme.SIZE_CUSTOM).apply();
                    markChanged();
                    updateInlineRowValue("pick_home_size_layout", homeSizeSummaryLabel());
                    return String.valueOf(config.columns);
                }, () -> pushScreen(SCR_COLUMNS));
        addInlineSelectorRow("pick_rows_below", 0, getString(R.string.rows_below_dock_label),
                String.valueOf(config.rowsBelowDock), "Visible grid rows beneath the dock band (0 to 3).", delta -> {
                    int next = Math.max(0, Math.min(3, config.rowsBelowDock + delta));
                    choices.edit().putInt(Config.ROWS_BELOW_DOCK_KEY, next).apply();
                    markChanged();
                    return String.valueOf(config.rowsBelowDock);
                }, () -> pushScreen(SCR_ROWS_BELOW));
        addSliderRow("pick_dock_opacity", 0, getString(R.string.dock_opacity_label), config.dockOpacity,
                30, 100, 10, "%", "Dock band transparency level.", val -> {
                    choices.edit().putInt(Config.DOCK_OPACITY_KEY, val).apply();
                    markChanged();
                });
        addSwitchRow("sw_dock_row", "Separate Dock Row", config.dockRow,
                "Keep the dock in its own dedicated row above the grid.", v -> {
                    SharedPreferences.Editor ed = choices.edit().putBoolean("dock_row", v);
                    if (!v) ed.putBoolean("single_row", false);
                    ed.apply();
                    markChanged();
                    if (!v) setSwitchRowState("sw_single_row", false);
                });
        addSwitchRow("sw_dock_title", "Show Focused App Title", config.dockTitle,
                "Show large title above the focused dock app.", v -> {
                    choices.edit().putBoolean("dock_title", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_dock_glass", "Frosted Glass Dock Band", config.dockGlass,
                "Use translucent glass styling on the dock band.", v -> {
                    choices.edit().putBoolean("dock_glass", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_dock_band", "Draw Dock Background Band", config.dockBand,
                "Show a subtle backing band behind dock tiles.", v -> {
                    choices.edit().putBoolean("dock_band", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_dock_even", "Even Dock Padding", config.dockEvenPadding,
                "Match horizontal dock padding to tile spacing.", v -> {
                    choices.edit().putBoolean("dock_even_padding", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_single_row", "Single-Row Horizontal Dock", config.singleRow,
                "Place all apps into one sideways-scrolling dock row.", v -> {
                    SharedPreferences.Editor ed = choices.edit().putBoolean("single_row", v);
                    if (v) ed.putBoolean("dock_row", true);
                    ed.apply();
                    markChanged();
                    if (v) setSwitchRowState("sw_dock_row", true);
                });
        addSwitchRow("sw_fill_dock", "Fill Empty Dock Slots", config.fillDock,
                "Automatically fill unused dock slots with grid apps.", v -> {
                    choices.edit().putBoolean("fill_dock", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_fade_rows", "Fade Rows Under Clock", config.fadeRows,
                "Softly fade grid rows as they scroll up under the header.", v -> {
                    choices.edit().putBoolean("fade_rows", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_top_menu", "Combine Top Bar into Gear Menu", config.topMenu,
                "Fold Inputs, Network, and Settings into a single gear dropdown.", v -> {
                    choices.edit().putBoolean("top_menu", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_launcher_btn", "Top Bar Opens Launcher Settings", config.launcherSettingsButton,
                "Make clicking top-bar Settings open Launcher Settings directly.", v -> {
                    choices.edit().putBoolean("launcher_settings_button", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_reorder_btn", "Show Reorder Top Button", config.reorderButton,
                "Place an explicit Reorder button in the top bar.", v -> {
                    choices.edit().putBoolean("reorder_button", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_icon_only_btns", "Icon-Only Top Buttons", config.iconOnlyButtons,
                "Render top-bar Network and Settings pills as compact round icons.", v -> {
                    choices.edit().putBoolean("icon_only_buttons", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_icon_only_inputs", "Icon-Only Inputs Button", config.iconOnlyInputs,
                "Render the Inputs pill as a compact round icon.", v -> {
                    choices.edit().putBoolean("icon_only_inputs", v).apply();
                    markChanged();
                });
    }

    private void buildDockOpacityScreen() {
        for (int op : DOCK_OPACITIES) {
            final int val = op;
            addChoiceRow("dock_op_" + op, op + "%", config.dockOpacity == op, null, () -> {
                choices.edit().putInt(Config.DOCK_OPACITY_KEY, val).apply();
                markChanged();
                popScreen();
            });
        }
    }

    private void buildCinematicScreen() {
        addSwitchRow("sw_cinematic_home", R.drawable.ic_screensaver, "Cinematic Top Shelf", config.cinematicHome,
                "Display large artwork backdrop behind the dock shelf.", v -> {
                    choices.edit().putBoolean("cinematic_home", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_cinematic_dots", R.drawable.ic_dock, "Show Dock Position Dots", config.cinematicDots,
                "Display position dots under the focused shelf app title.", v -> {
                    choices.edit().putBoolean("cinematic_dots", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_cinematic_white", R.drawable.ic_picture, "White Shelf Focus Ring", config.cinematicWhiteFocus,
                "Keep focus border crisp white instead of app accent color.", v -> {
                    choices.edit().putBoolean("cinematic_white_focus", v).apply();
                    markChanged();
                });
        addSliderRow("pick_cinematic_art", R.drawable.ic_picture, "Shelf Artwork Opacity", config.cinematicArt,
                0, 100, 10, "%", "Opacity of focused app artwork on the shelf.", val -> {
                    choices.edit().putInt("cinematic_art", val).apply();
                    markChanged();
                });
        addSliderRow("pick_cinematic_scrim", R.drawable.ic_picture, "Shelf Dark Scrim", config.cinematicScrim,
                0, 100, 10, "%", "Strength of the dark readability scrim behind shelf text.", val -> {
                    choices.edit().putInt("cinematic_scrim", val).apply();
                    markChanged();
                });
    }

    private void buildLibraryOptionsScreen() {
        addSwitchRow("sw_lib_btn", "Top Bar App Library Button", config.libraryButton,
                "Show quick App Library button in the top bar when library is enabled.", v -> {
                    choices.edit().putBoolean("library_button", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_lib_pill", "Grid Bottom Library Pill", config.showLibraryPill,
                "Show App Library button below the last app row.", v -> {
                    choices.edit().putBoolean("show_library_pill", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_lib_ok_opens", "OK Opens Apps Directly", config.libraryOkOpens,
                "Launch apps on OK press inside App Library instead of toggling Home.", v -> {
                    choices.edit().putBoolean("library_ok_opens", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_lib_selection", "Quick Toggle Home Membership", config.appLibrarySelection,
                "Allow adding/removing Home apps directly from App Library.", v -> {
                    choices.edit().putBoolean("app_library_selection", v).apply();
                    markChanged();
                });
    }

    private void buildTileInputOptionsScreen() {
        addSwitchRow("sw_tile_menu", "Hold OK Tile Options Menu", config.tileMenu,
                "Long-press OK on any tile for Move, Rename, Hide, and App Info.", v -> {
                    choices.edit().putBoolean("tile_menu", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_uniform_tiles", "Uniform Tinted Tiles", config.uniformTiles,
                "Render app icons on uniform tinted cards instead of banners.", v -> {
                    choices.edit().putBoolean("uniform_tiles", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_module_cards", "Addon Module Cards", config.moduleCards,
                "Allow companion CleanYourTV addons to display cards on Home.", v -> {
                    choices.edit().putBoolean("module_cards", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_home_picker_tile", "Show Default Home Shortcut", config.showHomeSettingsShortcut,
                "Show a Default Home picker tile on the Home screen when multiple launchers are installed.", v -> {
                    choices.edit().putBoolean("show_home_settings_shortcut", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_inputs_conn_only", "Show Connected Inputs Only", config.inputsConnectedOnly,
                "Fold disconnected HDMI/AV ports under More inputs.", v -> {
                    choices.edit().putBoolean("inputs_connected_only", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_inputs_cec_only", "CEC State Only in Inputs", config.inputsCecStateOnly,
                "Show connected status only on active CEC devices.", v -> {
                    choices.edit().putBoolean("inputs_cec_state_only", v).apply();
                    markChanged();
                });
    }

    private void buildVideoAudioScreen() {
        addNavRow("sec_now_playing", getString(R.string.sec_now_playing),
                (config.showNowPlayingHome || config.showNowPlayingQuickSettings) ? getString(R.string.opt_on) : getString(R.string.opt_off),
                "Control Now Playing visibility on Home and Quick Settings independently.",
                () -> pushScreen(SCR_NOW_PLAYING));
        addNavRow("android_display", "Display Settings (Android)", null,
                "Opens Android TV picture mode, resolution, and HDR settings.",
                () -> launchAndroidSettings(SystemSettings.displayIntent(this)));
        addNavRow("android_sound", "Sound Settings (Android)", null,
                "Opens Android TV audio output, surround, and speaker settings.",
                () -> launchAndroidSettings(SystemSettings.soundIntent(this)));
        addNavRow("open_qs", getString(R.string.quick_settings_title), null,
                "Open the Quick Settings overlay.",
                () -> launchOwnedExternal(new Intent(this, QuickSettingsActivity.class)));
        addNavRow("edit_qs", getString(R.string.qs_edit_controls), null,
                "Choose which optional control tiles appear in Quick Settings.",
                () -> pushScreen(SCR_EDIT_QS_CONTROLS));
    }

    private void buildNowPlayingScreen() {
        addSwitchRow("sw_np_home", getString(R.string.set_show_now_playing_home), config.showNowPlayingHome,
                "Display live track pill on Home when media is active. Playback continues when hidden.", v -> {
                    choices.edit().putBoolean(Config.SHOW_NOW_PLAYING_HOME_KEY, v).apply();
                    markChanged();
                });
        addSwitchRow("sw_np_qs", getString(R.string.set_show_now_playing_qs), config.showNowPlayingQuickSettings,
                "Display Now Playing playback card in Quick Settings. Playback continues when hidden.", v -> {
                    choices.edit().putBoolean(Config.SHOW_NOW_PLAYING_QS_KEY, v).apply();
                    markChanged();
                });
    }

    private void buildEditQsControlsScreen() {
        Set<String> hidden = QuickSettingsPrefs.loadHiddenTiles(this);
        for (String tileId : QuickSettingsPrefs.loadOrder(this)) {
            final String id = tileId;
            boolean vis = QuickSettingsPrefs.isTileVisible(hidden, id);
            addSwitchRow("qs_tile_" + id, labelForQuickTile(id), vis,
                    "All Settings remains available in Quick Settings even if all tiles are hidden.", v -> {
                        QuickSettingsPrefs.setTileVisible(this, id, v);
                        anyChange = true;
                        refreshTopHeaderHint();
                    });
        }
    }

    private void buildScreensaverScreen() {
        boolean idleOn = config.homeIdleClockMinutes > 0;
        addSwitchRow("sw_ss_idle", R.drawable.ic_timer, getString(R.string.set_ss_start_idle), idleOn,
                getString(R.string.screensaver_summary), v -> {
                    int mins = v ? (config.homeIdleClockMinutes > 0 ? config.homeIdleClockMinutes : 5) : 0;
                    choices.edit()
                            .putBoolean("screensaver_enabled", v)
                            .putInt("home_idle_clock_minutes", mins)
                            .apply();
                    markChanged();
                    updateInlineRowValue("pick_ss_timeout",
                            config.homeIdleClockMinutes <= 0 ? getString(R.string.opt_off) : config.homeIdleClockMinutes + " min");
                });

        boolean showCalendar = "calendar".equals(choices.getString(Config.SCREENSAVER_STYLE_KEY, "calendar"));
        addSwitchRow("sw_ss_calendar", R.drawable.ic_screensaver, getString(R.string.set_ss_show_calendar), showCalendar,
                getString(R.string.screensaver_calendar_summary), v -> {
                    choices.edit().putString(Config.SCREENSAVER_STYLE_KEY, v ? "calendar" : "clock").apply();
                    markChanged();
                });

        addInlineSelectorRow("pick_ss_timeout", R.drawable.ic_timer, "Idle Timeout",
                config.homeIdleClockMinutes <= 0 ? getString(R.string.opt_off) : config.homeIdleClockMinutes + " min",
                "Minutes of inactivity on Home before Screen Saver starts.", delta -> {
                    int[] steps = {0, 1, 2, 5, 10, 15, 30};
                    int idx = 0;
                    for (int i = 0; i < steps.length; i++) if (steps[i] == config.homeIdleClockMinutes) { idx = i; break; }
                    int next = steps[(idx + delta + steps.length) % steps.length];
                    choices.edit().putBoolean("screensaver_enabled", next > 0).putInt("home_idle_clock_minutes", next).apply();
                    markChanged();
                    setSwitchRowState("sw_ss_idle", next > 0);
                    return config.homeIdleClockMinutes <= 0 ? getString(R.string.opt_off) : config.homeIdleClockMinutes + " min";
                }, () -> pushScreen(SCR_SS_IDLE_TIMEOUT));

        addInlineSelectorRow("pick_ss_bg", R.drawable.ic_screensaver, getString(R.string.set_ss_background),
                currentScreensaverBgLabel(), "Choose between Black, Glow, or Wallpaper behind the Screen Saver clock.",
                delta -> {
                    String[] bgs = {"black", "glow", "wallpaper"};
                    String cur = effectiveScreensaverBg();
                    int idx = 0;
                    for (int i = 0; i < bgs.length; i++) if (bgs[i].equals(cur)) { idx = i; break; }
                    String next = bgs[(idx + delta + bgs.length) % bgs.length];
                    SharedPreferences.Editor ed = choices.edit().putString(Config.SCREENSAVER_BG_KEY, next);
                    if ("glow".equals(next)) ed.putBoolean("clock_glow", true);
                    ed.apply();
                    markChanged();
                    if ("glow".equals(next)) setSwitchRowState("sw_ss_glow", true);
                    return currentScreensaverBgLabel();
                }, () -> pushScreen(SCR_SS_BACKGROUND));

        addNavRow("pick_ss_wp", R.drawable.ic_picture, "Screensaver Wallpaper", currentScreensaverWallpaperLabel(),
                "Choose custom screensaver artwork or upload from your phone.",
                () -> pushScreen(SCR_SS_WALLPAPER_PICKER));

        addSliderRow("pick_ss_dim", R.drawable.ic_screensaver, "Screensaver Dimming", config.clockWallpaperDim,
                0, 90, 10, "%", "Darken wallpaper behind the Screen Saver clock.", val -> {
                    choices.edit().putInt("clock_wallpaper_dim", val).apply();
                    WallpaperCache.clearSlot(WallpaperCache.SLOT_SCREENSAVER);
                    markChanged();
                });

        addSwitchRow("sw_ss_glow", R.drawable.ic_screensaver, "Ambient Color Glow", config.clockGlow,
                "Slowly shifting ambient glow when using Glow mode.", v -> {
                    SharedPreferences.Editor ed = choices.edit().putBoolean("clock_glow", v);
                    String bg = effectiveScreensaverBg();
                    if (!v && "glow".equals(bg)) {
                        ed.putString(Config.SCREENSAVER_BG_KEY, "black");
                    } else if (v && "black".equals(bg)) {
                        ed.putString(Config.SCREENSAVER_BG_KEY, "glow");
                    }
                    ed.apply();
                    markChanged();
                    updateInlineRowValue("pick_ss_bg", currentScreensaverBgLabel());
                });

        addSwitchRow("sw_ss_back_clock", R.drawable.ic_remote, "Back on Home Opens Screen Saver", config.backOpensClock,
                "Pressing Back on the Home screen opens the Screen Saver.", v -> {
                    choices.edit().putBoolean("back_opens_clock", v).apply();
                    markChanged();
                });

        addActionRow("act_ss_now", R.drawable.ic_screensaver, "Start Screen Saver Now", null,
                "Preview CleanYourTV Clock Screen Saver immediately.",
                () -> launchOwnedExternal(new Intent(this, ClockActivity.class)));

        addNavRow("android_dream", R.drawable.ic_settings, "Screen Saver Settings (Android)", null,
                "Select the system Daydream / Screen Saver in Android TV settings.",
                () -> launchAndroidSettings(SystemSettings.screensaverIntent(this)));
    }

    private void buildIdleTimeoutScreen() {
        int[] steps = {0, 1, 2, 5, 10, 15, 30};
        for (int mins : steps) {
            final int val = mins;
            String label = mins == 0 ? getString(R.string.opt_off) : mins + " minutes";
            addChoiceRow("ss_to_" + mins, label, config.homeIdleClockMinutes == mins, null, () -> {
                choices.edit()
                        .putBoolean("screensaver_enabled", val > 0)
                        .putInt("home_idle_clock_minutes", val)
                        .apply();
                markChanged();
                popScreen();
            });
        }
    }

    private void buildScreensaverBgScreen() {
        String bg = effectiveScreensaverBg();
        addChoiceRow("ss_bg_black", getString(R.string.set_ss_bg_black), "black".equals(bg), null, () -> {
            choices.edit().putString(Config.SCREENSAVER_BG_KEY, "black").apply();
            markChanged();
            popScreen();
        });
        addChoiceRow("ss_bg_glow", getString(R.string.set_ss_bg_glow), "glow".equals(bg), null, () -> {
            choices.edit().putString(Config.SCREENSAVER_BG_KEY, "glow").putBoolean("clock_glow", true).apply();
            markChanged();
            popScreen();
        });
        addChoiceRow("ss_bg_wallpaper", getString(R.string.set_ss_bg_wallpaper), "wallpaper".equals(bg), null, () -> {
            choices.edit().putString(Config.SCREENSAVER_BG_KEY, "wallpaper").apply();
            markChanged();
            popScreen();
        });
    }

    private void buildScreensaverWallpaperPickerScreen() {
        File curFile = findCustomScreensaverFile();
        String savedChoice = choices.getString(Config.SCREENSAVER_WALLPAPER_KEY, null);
        boolean followsHome = curFile == null || savedChoice == null || savedChoice.isEmpty();
        File fallbackHome = !config.wallpapers.isEmpty() ? config.wallpapers.get(0) : null;
        Runnable previewCurrent = () -> {
            if (!followsHome) {
                updatePreview(curFile, curFile.getName());
            } else {
                updatePreview(fallbackHome, R.drawable.default_wallpaper, getString(R.string.sync_follows_home));
            }
        };

        addChoiceRow("sswp_follow_home", getString(R.string.sync_follows_home), followsHome,
                () -> updatePreview(fallbackHome, R.drawable.default_wallpaper, getString(R.string.sync_follows_home)), () -> {
                    choices.edit().remove(Config.SCREENSAVER_WALLPAPER_KEY).apply();
                    WallpaperCache.clearSlot(WallpaperCache.SLOT_SCREENSAVER);
                    markChanged();
                    popScreen();
                });

        if (curFile != null) {
            final String path = curFile.getAbsolutePath();
            addChoiceRow("sswp_custom", "Custom Screensaver Image", !followsHome,
                    () -> updatePreview(curFile, curFile.getName()), () -> {
                        choices.edit().putString(Config.SCREENSAVER_WALLPAPER_KEY, path)
                                .putString(Config.SCREENSAVER_BG_KEY, "wallpaper").apply();
                        WallpaperCache.clearSlot(WallpaperCache.SLOT_SCREENSAVER);
                        markChanged();
                        popScreen();
                    });
            createRow("sswp_clear_custom", R.drawable.ic_delete, getString(R.string.wallpaper_clear_custom),
                    null, "Delete the dedicated screensaver image and follow Home wallpaper.",
                    RowKind.ACTION, false, () -> {
                        WallpaperSyncService.directClear(this, "screensaver");
                        Toast.makeText(this, R.string.sync_cleared, Toast.LENGTH_SHORT).show();
                        markChanged();
                        renderCurrentScreen("sswp_follow_home", settingsScroll != null ? settingsScroll.getScrollY() : 0);
                    }, () -> updatePreview(curFile, curFile.getName()));
        }

        createRow("sswp_pick_storage", 0, getString(R.string.wallpaper_custom_browse), null,
                "Choose a dedicated screensaver image from storage.",
                RowKind.ACTION, false, () -> launchDocumentImagePicker(PICK_SCREENSAVER_WALLPAPER_REQUEST), previewCurrent);

        createRow("sswp_upload_phone", 0, getString(R.string.set_upload_from_phone), syncServerStatusLabel(),
                "Upload a screensaver image over Wi-Fi from your phone.",
                RowKind.CHEVRON, false, () -> launchOwnedExternal(new Intent(this, WallpaperSyncActivity.class)), previewCurrent);
        previewCurrent.run();
    }

    private void buildNotificationsScreen() {
        addNavRow("notif_open_panel", "Open Notification Center", null,
                "View active TV notifications cached by CleanYourTV.",
                () -> launchOwnedExternal(new Intent(this, NotificationPanelActivity.class)));
        addNavRow("notif_listener_perm", "Notification Access (Android)",
                GuardRevival.isConnected() ? "Allowed" : "Off",
                "Allow CleanYourTV to read notifications and display Now Playing metadata.",
                () -> launchAndroidSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        addNavRow("notif_android_apps", "App Notifications (Android)", null,
                "Manage Android system notification permissions per app.",
                () -> launchAndroidSettings(Settings.ACTION_APPLICATION_SETTINGS));
    }

    private void buildRemotesDevicesScreen() {
        int mapped = ButtonMapper.getMappedCount(this);
        addNavRow("rem_button_mapper", getString(R.string.button_mapper),
                mapped > 0 ? getString(R.string.button_mapper_mapped, mapped) : getString(R.string.button_mapper_reset),
                getString(R.string.button_mapper_summary), () -> {
                    final int sy = settingsScroll != null ? settingsScroll.getScrollY() : 0;
                    ButtonMapper.showButtonMapperMenu(this, () -> renderCurrentScreen("rem_button_mapper", sy));
                });
        addNavRow("rem_edit_qs", getString(R.string.qs_edit_controls), null,
                "Choose which optional tiles appear in Gear Quick Settings.",
                () -> pushScreen(SCR_EDIT_QS_CONTROLS));
        addNavRow("rem_bluetooth", "Remotes & Accessories (Android)", null,
                "Pair or configure Bluetooth remotes, controllers, and audio devices.",
                () -> launchAndroidSettings(SystemSettings.bluetoothIntent(this)));
    }

    private void buildAppsScreen() {
        Set<String> hidden = AppCustomizations.loadHidden(this);
        addNavRow("apps_hidden", getString(R.string.hidden_apps_label),
                hidden.isEmpty() ? "None" : hidden.size() + " hidden",
                getString(R.string.hidden_apps_summary), () -> pushScreen(SCR_HIDDEN_APPS));
        addNavRow("apps_android_manage", "Apps & Permissions (Android)", null,
                "Open Android TV installed applications list.",
                () -> launchAndroidSettings(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS));
        addNavRow("apps_default_home", getString(R.string.home_settings), null,
                getString(R.string.home_settings_help),
                () -> launchAndroidSettings(Settings.ACTION_HOME_SETTINGS));
    }

    private void buildHiddenAppsScreen() {
        Set<String> hidden = AppCustomizations.loadHidden(this);
        if (hidden.isEmpty()) {
            addInfoRow("hidden_none", getString(R.string.hidden_apps_none), "");
            return;
        }
        PackageManager pm = getPackageManager();
        List<String> pkgs = new ArrayList<>(hidden);
        Collections.sort(pkgs);
        for (String pkg : pkgs) {
            String label = pkg;
            try {
                label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
            } catch (Exception ignored) {
            }
            final String appLabel = label;
            addActionRow("unhide_" + pkg, label, "Restore",
                    "Tap OK to show " + label + " on the Home screen again.", () -> {
                        AppCustomizations.setHidden(this, pkg, false);
                        Toast.makeText(this, getString(R.string.unhide_toast, appLabel), Toast.LENGTH_SHORT).show();
                        markChangedAndRefresh();
                    });
        }
    }

    private void buildNetworkScreen() {
        String ip = NetworkAddress.localIpv4(this);
        boolean online = OpenOnStart.online(this);
        String status = online
                ? (ip != null ? "Connected · " + ip : "Connected")
                : (ip != null ? "No Internet · " + ip : "Disconnected");
        addInfoRow("net_status", "Connection Status", status);
        addNavRow("net_wifi_settings", "Wi-Fi & Internet (Android)", null,
                "Open Android TV network and Wi-Fi connection settings.",
                () -> launchAndroidSettings(SystemSettings.wifiIntent(this)));
        addNavRow("net_vpn", "VPN Settings (Android)",
                config.vpnApp.isEmpty() ? null : config.vpnApp,
                "Open configured VPN app or Android VPN settings.", () -> {
                    if (!config.vpnApp.isEmpty()) {
                        Intent i = OpenOnStart.intent(getPackageManager(), config.vpnApp);
                        if (i != null) {
                            launchOwnedExternal(i);
                            return;
                        }
                    }
                    launchAndroidSettings(SystemSettings.vpnIntent(this));
                });
        addNavRow("net_appearance", "Top Bar Network Options", null,
                "Control Home top-bar network pill and status color warnings.",
                () -> pushScreen(SCR_NETWORK_APPEARANCE));
    }

    private void buildNetworkAppearanceScreen() {
        addSwitchRow("sw_net_pill", getString(R.string.set_show_network_btn), config.showNetworkPill,
                "Show or hide the Network button on Home.", v -> {
                    choices.edit().putBoolean("show_network_pill", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_net_color", "Color Icon by Status", config.wifiStatusColor,
                "Tint the Home network icon green while online.", v -> {
                    choices.edit().putBoolean("wifi_status_color", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_net_warn", "Warn When Offline or Captive", config.wifiStatusWarnings,
                "Tint orange without internet and red while disconnected.", v -> {
                    choices.edit().putBoolean("wifi_status_warnings", v).apply();
                    markChanged();
                });
        addSwitchRow("sw_vpn_pill", "Dedicated VPN Pill", config.vpnPill,
                "Show VPN lock indicator as its own top-bar button.", v -> {
                    choices.edit().putBoolean("vpn_pill", v).apply();
                    markChanged();
                });
    }

    private void buildTransferBackupScreen() {
        addNavRow("tb_wifi_transfer", getString(R.string.set_wifi_transfer), syncServerStatusLabel(),
                "Open QR pairing and browser transfer portal on local Wi-Fi.",
                () -> launchOwnedExternal(new Intent(this, WallpaperSyncActivity.class)));

        String curPin = WallpaperSyncService.currentPinNow(this);
        addActionRow("tb_change_pin", getString(R.string.set_change_pin), "PIN " + curPin,
                "Generate a fresh 6-digit pairing PIN for browser uploads.", () -> {
                    String newPin = WallpaperSyncService.rotatePinNow(this);
                    Toast.makeText(this, getString(R.string.pin_rotated_fmt, newPin), Toast.LENGTH_SHORT).show();
                    renderCurrentScreen("tb_change_pin", settingsScroll.getScrollY());
                });

        addActionRow("tb_export", getString(R.string.backup_export), null,
                "Save settings, layout, hidden apps, and button mappings to JSON.", () -> {
                    if (backupBusy) return;
                    backupBusy = true;
                    final Context appCtx = getApplicationContext();
                    LauncherExecutors.io().execute(() -> {
                        SettingsBackup.Summary res = SettingsBackup.exportToDisk(appCtx);
                        LauncherExecutors.main().post(() -> {
                            backupBusy = false;
                            if (isFinishing() || isDestroyed()) return;
                            if (res.ok) {
                                Toast.makeText(this, getString(R.string.backup_saved, res.settingCount, res.orderCount), Toast.LENGTH_LONG).show();
                            } else {
                                Toast.makeText(this, getString(R.string.backup_failed, res.error), Toast.LENGTH_LONG).show();
                            }
                        });
                    });
                });

        addActionRow("tb_restore", getString(R.string.backup_restore), null,
                "Restore layout, button mappings, and settings from backup file.", () -> {
                    AppleTvUi.showConfirmDialog(this, getString(R.string.backup_restore),
                            getString(R.string.backup_summary), getString(R.string.backup_restore),
                            config.reduceTransparency, animateTransitions, config.reducedMotion, () -> {
                                if (backupBusy) return;
                                backupBusy = true;
                                final Context appCtx = getApplicationContext();
                                LauncherExecutors.io().execute(() -> {
                                    SettingsBackup.Summary res = SettingsBackup.restoreFromDisk(appCtx);
                                    LauncherExecutors.main().post(() -> {
                                        backupBusy = false;
                                        if (isFinishing() || isDestroyed()) return;
                                        if (res.ok) {
                                            Toast.makeText(this, getString(R.string.backup_restored, res.settingCount, res.orderCount), Toast.LENGTH_LONG).show();
                                            markChangedAndSyncHelpers();
                                            renderCurrentScreen(currentFocusedKey(), settingsScroll != null ? settingsScroll.getScrollY() : 0);
                                            scheduleAppearanceBoundary();
                                        } else {
                                            Toast.makeText(this, getString(R.string.backup_failed, res.error), Toast.LENGTH_LONG).show();
                                        }
                                    });
                                });
                            });
                });

        addActionRow("tb_reset_theme", getString(R.string.set_reset_theme_defaults), null,
                getString(R.string.follow_theme_hint), () -> {
                    AppleTvUi.showConfirmDialog(this, getString(R.string.set_reset_theme_defaults),
                            getString(R.string.set_reset_confirm_msg), getString(R.string.set_reset_theme_defaults),
                            config.reduceTransparency, animateTransitions, config.reducedMotion, () -> {
                                SharedPreferences.Editor ed = Config.clearOnTvChoices(choices.edit());
                                long rev = choices.getLong(Config.SETTINGS_REVISION_KEY, 0L) + 1L;
                                ed.putLong(Config.SETTINGS_REVISION_KEY, rev).apply();
                                Config.invalidateCache();
                                WallpaperCache.clear();
                                UiFeedback.refresh(this);
                                HomeKeyService.reloadConfigFromHost();
                                InputKeyService.reloadConfigFromHost();
                                Toast.makeText(this, getString(R.string.set_reset_theme_defaults), Toast.LENGTH_SHORT).show();
                                anyChange = true;
                                renderCurrentScreen("tb_reset_theme", settingsScroll != null ? settingsScroll.getScrollY() : 0);
                                scheduleAppearanceBoundary();
                            });
                });
    }

    private void buildSystemScreen() {
        int sleepMin = SleepTimer.minutesLeft(this);
        addInlineSelectorRow("sys_sleep_timer", R.drawable.ic_timer, getString(R.string.tile_sleep_timer),
                sleepMin > 0 ? sleepMin + " min" : getString(R.string.opt_off),
                "Automatically turn off or open Screen Saver after the selected duration.", delta -> {
                    int cur = SleepTimer.chosen(this);
                    int next = delta < 0 ? SleepTimer.prev(cur) : SleepTimer.next(cur);
                    SleepTimer.set(this, next);
                    return next > 0 ? next + " min" : getString(R.string.opt_off);
                }, () -> pushScreen(SCR_SLEEP_TIMER));

        addInlineSelectorRow("sys_startup_dest", R.drawable.ic_open, getString(R.string.set_startup_dest),
                startupDestLabel(), "Choose where CleanYourTV lands on the first launch after boot.", delta -> {
                    String appPkg = choices.getString(OpenOnStart.KEY, "");
                    String[] opts = appPkg.isEmpty()
                            ? new String[]{Config.STARTUP_HOME, Config.STARTUP_LIVE_TV}
                            : new String[]{Config.STARTUP_HOME, Config.STARTUP_LIVE_TV, Config.STARTUP_APP};
                    String cur = effectiveStartupDest();
                    int idx = 0;
                    for (int i = 0; i < opts.length; i++) if (opts[i].equals(cur)) { idx = i; break; }
                    String next = opts[(idx + delta + opts.length) % opts.length];
                    choices.edit()
                            .putString(Config.STARTUP_DEST_KEY, next)
                            .putBoolean("boot_to_live_tv", Config.STARTUP_LIVE_TV.equals(next))
                            .putBoolean("open_on_start_choice", Config.STARTUP_APP.equals(next))
                            .apply();
                    markChanged();
                    return startupDestLabel();
                }, () -> pushScreen(SCR_STARTUP_DEST));

        addSwitchRow("sw_open_on_wake", R.drawable.ic_power, getString(R.string.set_open_on_wake), config.openOnStartOnWake,
                "Open the selected app or destination when the TV wakes from standby (independent of Startup Destination).",
                v -> {
                    choices.edit().putBoolean("open_on_start_on_wake", v).apply();
                    markChanged();
                });

        addNavRow("sys_ram", R.drawable.ic_boost, "Memory & RAM Cleaner", null,
                "View memory usage and stop background apps to free RAM.", () -> {
                    RamManagerDialog.show(this, null);
                });

        boolean helperOn = HomeKeyService.bound() != null || InputKeyService.bound() != null;
        addNavRow("sys_a11y_svc", R.drawable.ic_remote, "Accessibility Key Helpers (Android)",
                helperOn ? "Running" : "Off",
                "Manage Home and Input remote button accessibility services in Android.",
                () -> launchAndroidSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS));

        addActionRow("sys_restart", R.drawable.ic_power, getString(R.string.power_menu), null,
                "Open the Android TV power / restart dialog.", () -> {
                    if (HomeKeyService.canOpenPowerMenu()) {
                        HomeKeyService.openPowerMenu();
                        return;
                    }
                    Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show();
                });

        addNavRow("sys_android_settings", R.drawable.ic_settings, getString(R.string.tv_settings), null,
                "Open Android TV's built-in System Settings.",
                () -> launchAndroidSettings(Settings.ACTION_SETTINGS));

        addNavRow("sys_advanced", R.drawable.ic_settings, getString(R.string.sec_advanced), null,
                "Startup network wait and Device Compatibility overrides.",
                () -> pushScreen(SCR_ADVANCED));
    }

    private void buildSleepTimerScreen() {
        int cur = SleepTimer.chosen(this);
        for (int min : SleepTimer.STEPS) {
            final int val = min;
            String label = min == 0 ? getString(R.string.opt_off) : min + " minutes";
            addChoiceRow("sleep_" + min, label, cur == min, null, () -> {
                SleepTimer.set(this, val);
                if (val == 0) {
                    Toast.makeText(this, R.string.sleep_timer_off, Toast.LENGTH_SHORT).show();
                } else {
                    int msgRes = SleepTimer.helper() != null ? R.string.sleep_timer_set : R.string.sleep_timer_no_helper;
                    Toast.makeText(this, getString(msgRes, val), Toast.LENGTH_LONG).show();
                }
                popScreen();
            });
        }
    }

    private void buildStartupDestScreen() {
        String dest = effectiveStartupDest();
        addChoiceRow("sd_home", getString(R.string.opt_home), Config.STARTUP_HOME.equals(dest), null, () -> {
            choices.edit()
                    .putString(Config.STARTUP_DEST_KEY, Config.STARTUP_HOME)
                    .putBoolean("boot_to_live_tv", false)
                    .putBoolean("open_on_start_choice", false)
                    .apply();
            markChanged();
            popScreen();
        });
        addChoiceRow("sd_livetv", getString(R.string.opt_live_tv), Config.STARTUP_LIVE_TV.equals(dest), null, () -> {
            choices.edit()
                    .putString(Config.STARTUP_DEST_KEY, Config.STARTUP_LIVE_TV)
                    .putBoolean("boot_to_live_tv", true)
                    .putBoolean("open_on_start_choice", false)
                    .apply();
            markChanged();
            popScreen();
        });
        String appPkg = choices.getString(OpenOnStart.KEY, "");
        String appLabel = appPkg.isEmpty() ? getString(R.string.opt_selected_app)
                : getString(R.string.opt_selected_app) + " (" + resolveAppLabel(appPkg) + ")";
        addChoiceRow("sd_app", appLabel, Config.STARTUP_APP.equals(dest), null,
                () -> pushScreen(SCR_STARTUP_APP_PICKER));
    }

    private void buildStartupAppPickerScreen() {
        PackageManager pm = getPackageManager();
        List<ResolveInfo> apps = queryLaunchableApps(pm);
        String current = choices.getString(OpenOnStart.KEY, "");
        for (ResolveInfo ri : apps) {
            final String pkg = ri.activityInfo.packageName;
            final String label = ri.loadLabel(pm).toString();
            addChoiceRow("sa_" + pkg, label, pkg.equals(current), null, () -> {
                choices.edit()
                        .putString(OpenOnStart.KEY, pkg)
                        .putBoolean("open_on_start_choice", true)
                        .putBoolean("boot_to_live_tv", false)
                        .putString(Config.STARTUP_DEST_KEY, Config.STARTUP_APP)
                        .apply();
                OpenOnStart.skipThisBoot(this);
                markChanged();
                if (navStack.size() > 2) navStack.remove(navStack.size() - 1);
                popScreen();
            });
        }
    }

    private void buildAdvancedScreen() {
        addNavRow("adv_net_wait", "Startup Network Wait", config.openOnStartNetworkWait + "s",
                "Seconds to wait for network validation before launching startup app.",
                () -> pushScreen(SCR_STARTUP_NET_WAIT));
        addNavRow("adv_compat", getString(R.string.sec_device_compatibility), null,
                "Hardware-specific key filtering, volume handling, service repair, and power-on routing.",
                () -> pushScreen(SCR_DEVICE_COMPAT));
    }

    private void buildStartupNetWaitScreen() {
        int[] waits = {0, 15, 30, 60, 120};
        for (int sec : waits) {
            final int val = sec;
            addChoiceRow("nw_" + sec, sec == 0 ? "No wait (0s)" : sec + " seconds",
                    config.openOnStartNetworkWait == sec, null, () -> {
                        choices.edit().putInt("open_on_start_network_wait", val).apply();
                        markChanged();
                        popScreen();
                    });
        }
    }

    private void buildDeviceCompatScreen() {
        addSwitchRow("compat_key_filter", "Remote Key Filtering", config.keyFilter,
                "Intercept remote shortcuts via Accessibility key filter.", v -> {
                    choices.edit().putBoolean("key_filter", v).apply();
                    markChangedAndSyncHelpers();
                });
        addSwitchRow("compat_gamepad", "Gamepad Passthrough", config.gamepadPassthrough,
                "Pause key filtering automatically while a game controller is connected.", v -> {
                    choices.edit().putBoolean("gamepad_passthrough", v).apply();
                    markChangedAndSyncHelpers();
                });
        addSwitchRow("compat_consume_vol", "Consume Volume Keys", config.consumeVolumeKeys,
                "Handle Volume Up/Down in launcher helpers for consistent auto-repeat.", v -> {
                    SharedPreferences.Editor ed = choices.edit().putBoolean("consume_volume_keys", v);
                    if (v) {
                        ed.putBoolean("volume_hold_repeat", false);
                        ed.putBoolean("volume_pauses_filter", false);
                    }
                    ed.apply();
                    if (v) {
                        setSwitchRowState("compat_vol_hold_repeat", false);
                        setSwitchRowState("compat_vol_pause", false);
                    }
                    markChangedAndSyncHelpers();
                });
        addSwitchRow("compat_vol_pause", "Pause Key Filter on Volume", config.volumePausesFilter,
                "Briefly pause key filtering after volume presses.", v -> {
                    SharedPreferences.Editor ed = choices.edit().putBoolean("volume_pauses_filter", v);
                    if (v) ed.putBoolean("consume_volume_keys", false);
                    ed.apply();
                    if (v) setSwitchRowState("compat_consume_vol", false);
                    markChangedAndSyncHelpers();
                });
        addSwitchRow("compat_vol_hold_repeat", "Long-Press Volume Repeat", config.volumeHoldRepeat,
                "Keep +/-1 short press and smoothly repeat while holding Volume Up or Down.", v -> {
                    SharedPreferences.Editor ed = choices.edit().putBoolean("volume_hold_repeat", v);
                    if (v) ed.putBoolean("consume_volume_keys", false);
                    ed.apply();
                    if (v) setSwitchRowState("compat_consume_vol", false);
                    markChangedAndSyncHelpers();
                });
        addSwitchRow("compat_ch_ignore", "Ignore Channel Keys on Home", config.homeIgnoreChannelKeys,
                "Prevent Ch+/Ch- from launching Live TV while on Home.", v -> {
                    choices.edit().putBoolean("home_ignore_channel_keys", v).apply();
                    markChanged();
                });
        addSwitchRow("compat_repair", "Auto-Repair Key Services", config.restoreKeyServices,
                "Re-enable CleanYourTV Accessibility helpers after firmware force-stop.", v -> {
                    choices.edit().putBoolean("restore_key_services", v).apply();
                    markChangedAndSyncHelpers();
                });
        addSwitchRow("compat_power_home", "Power-On Return to Home", config.powerOnHome,
                "Return to CleanYourTV when firmware auto-launches Live TV at power-on.", v -> {
                    choices.edit().putBoolean("power_on_home", v).apply();
                    markChangedAndSyncHelpers();
                });
        addSwitchRow("compat_power_always", "Force Home on Every Wake", config.powerOnHomeAlways,
                "Always bring CleanYourTV forward when powering TV back on.", v -> {
                    choices.edit().putBoolean("power_on_home_always", v).apply();
                    markChangedAndSyncHelpers();
                });
        addSwitchRow("compat_home_hold", "Long-Press Home Opens Launcher", config.homeLongPressHome,
                "Keep long-pressing Home opening CleanYourTV instead of system ALL_APPS.", v -> {
                    choices.edit().putBoolean("home_long_press_home", v).apply();
                    markChangedAndSyncHelpers();
                });
        addSwitchRow("compat_gear_qs", "Gear Key Opens Quick Settings", config.settingsKeyPanel,
                "Route remote Gear button to CleanYourTV Quick Settings instead of TV settings.", v -> {
                    choices.edit().putBoolean("settings_key_panel", v).apply();
                    markChangedAndSyncHelpers();
                });
        addSwitchRow("compat_clear_task", "Clear Settings Task on Gear", config.settingsKeyClearTask,
                "Clear system Settings back stack when Gear opens system Settings.", v -> {
                    choices.edit().putBoolean("settings_key_clear_task", v).apply();
                    markChangedAndSyncHelpers();
                });
        addSwitchRow("compat_view_inputs", "Handle System VIEW_INPUTS", config.handleViewInputs,
                "Forward Android VIEW_INPUTS intent to CleanYourTV source picker (disable for stock Google TV selector).",
                v -> {
                    choices.edit().putBoolean("handle_view_inputs", v).apply();
                    markChangedAndSyncHelpers();
                });
    }

    private void buildIntChoiceScreen(String key, int currentVal, int[] options, String fmt) {
        for (int opt : options) {
            final int val = opt;
            addChoiceRow(key + "_" + opt, String.format(Locale.getDefault(), fmt, opt),
                    currentVal == opt, null, () -> {
                        SharedPreferences.Editor ed = choices.edit().putInt(key, val);
                        if ("columns".equals(key)) {
                            ed.putString(Config.HOME_SIZE_KEY, TvOsTheme.SIZE_CUSTOM);
                        }
                        ed.apply();
                        markChanged();
                        popScreen();
                    });
        }
    }

    private void buildPercentPickerScreen(String key, int currentVal, int min, int max, int step, boolean popTwo) {
        for (int pct = min; pct <= max; pct += step) {
            final int val = pct;
            addChoiceRow(key + "_" + pct, pct + "%", Math.abs(currentVal - pct) < step, null, () -> {
                choices.edit().putInt(key, val).apply();
                markChanged();
                popScreen();
                if (popTwo) popScreen();
            });
        }
    }

    // ---- Row Factory ----

    private View addNavRow(String key, int titleRes, String value, Runnable onClick) {
        return addNavRow(key, 0, getString(titleRes), value, null, onClick);
    }

    private View addNavRow(String key, String title, String value, String desc, Runnable onClick) {
        return addNavRow(key, 0, title, value, desc, onClick);
    }

    private View addNavRow(String key, int iconRes, String title, String value, String desc, Runnable onClick) {
        return createRow(key, iconRes, title, value, desc, RowKind.CHEVRON, false, onClick, null);
    }

    private View addActionRow(String key, String title, String value, String desc, Runnable onClick) {
        return createRow(key, 0, title, value, desc, RowKind.ACTION, false, onClick, null);
    }

    private View addActionRow(String key, int iconRes, String title, String value, String desc, Runnable onClick) {
        return createRow(key, iconRes, title, value, desc, RowKind.ACTION, false, onClick, null);
    }

    private View addInfoRow(String key, String title, String value) {
        return createRow(key, 0, title, value, null, RowKind.ACTION, false, null, null);
    }

    private View addChoiceRow(String key, String title, boolean checked, Runnable onFocused, Runnable onClick) {
        return createRow(key, 0, title, null, null, checked ? RowKind.CHECKED : RowKind.ACTION, checked, onClick, onFocused);
    }

    private interface BoolCallback {
        void onToggle(boolean nextValue);
    }

    private interface StepSelector {
        String onStep(int delta);
    }

    private void addSectionHeader(String label) {
        TextView tv = new TextView(this);
        tv.setTag("section_header");
        tv.setText(label.toUpperCase(Locale.getDefault()));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tv.setTypeface(AppleTvUi.sansMedium());
        tv.setLetterSpacing(0.06f);
        tv.setTextColor(palette.textMuted);
        tv.setFocusable(false);
        tv.setClickable(false);
        tv.setPaddingRelative(AppleTvUi.dp(this, 2), AppleTvUi.dp(this, renderedRows.isEmpty() ? 2 : 18),
                AppleTvUi.dp(this, 2), AppleTvUi.dp(this, 8));
        settingsRows.addView(tv);
    }

    private void addSliderRow(String key, int iconRes, String title, int value, int min, int max, int step,
                              String unitSuffix, String desc, NativeBlueSliderView.OnValueChangedListener onChange) {
        NativeBlueSliderView slider = new NativeBlueSliderView(
                this, key, iconRes, title, value, min, max, step, unitSuffix,
                palette, config.animations, config.reducedMotion, desc,
                (v, hasFocus) -> {
                    if (hasFocus && desc != null && heroSummary != null && submenuHeroBox.getVisibility() == View.VISIBLE) {
                        heroSummary.setText(desc);
                    }
                },
                onChange);
        settingsRows.addView(slider);
        renderedRows.add(slider);
    }

    private void addInlineSelectorRow(String key, int iconRes, String title, String initialValue,
                                      String desc, StepSelector onStep, Runnable onOk) {
        LinearLayout row = makeBaseRowLayout(key);
        addOptionalLeftIcon(row, iconRes);

        TextView titleView = makeTitleView(title);
        row.addView(titleView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView leftArrow = makeInlineArrow(R.drawable.ic_chevron_left);
        LinearLayout.LayoutParams lLp = (LinearLayout.LayoutParams) leftArrow.getLayoutParams();
        lLp.setMarginStart(AppleTvUi.dp(this, 12));
        leftArrow.setLayoutParams(lLp);
        row.addView(leftArrow);

        TextView valueView = makeValueView(initialValue);
        valueView.setGravity(Gravity.CENTER);
        valueView.setMinWidth(AppleTvUi.dp(this, 68));
        LinearLayout.LayoutParams vLp = (LinearLayout.LayoutParams) valueView.getLayoutParams();
        vLp.setMarginStart(AppleTvUi.dp(this, 8));
        vLp.setMarginEnd(AppleTvUi.dp(this, 8));
        valueView.setLayoutParams(vLp);
        valueView.setTag("inline_value");
        row.addView(valueView);

        ImageView rightArrow = makeInlineArrow(R.drawable.ic_chevron_right);
        row.addView(rightArrow);

        row.setContentDescription(title + ", " + initialValue);
        AppleTvUi.applyRowVisual(this, row, titleView, valueView, null, palette);
        AppleTvUi.attachRowFocus(row, config.animations, config.reducedMotion,
                Motion.ROW_FOCUS_SCALE, Motion.ROW_FOCUS_MS, (v, hasFocus) -> {
                    if (hasFocus && desc != null && heroSummary != null && submenuHeroBox.getVisibility() == View.VISIBLE) {
                        heroSummary.setText(desc);
                    }
                });

        row.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            boolean rtl = v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            int decKey = rtl ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT;
            int incKey = rtl ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT;
            if (keyCode == decKey || keyCode == incKey) {
                UiFeedback.playFocus(v.getContext());
                String nextVal = onStep != null ? onStep.onStep(keyCode == incKey ? 1 : -1) : null;
                if (nextVal != null) {
                    valueView.setText(nextVal);
                    row.setContentDescription(title + ", " + nextVal);
                }
                return true;
            }
            return false;
        });

        row.setOnClickListener(v -> {
            UiFeedback.playClick(v);
            if (onOk != null) {
                onOk.run();
            } else if (onStep != null) {
                String nextVal = onStep.onStep(1);
                if (nextVal != null) {
                    valueView.setText(nextVal);
                    row.setContentDescription(title + ", " + nextVal);
                }
            }
        });

        settingsRows.addView(row);
        renderedRows.add(row);
    }

    private ImageView makeInlineArrow(int resId) {
        ImageView arrow = new ImageView(this);
        arrow.setTag("inline_arrow");
        arrow.setImageResource(resId);
        arrow.setScaleType(ImageView.ScaleType.FIT_CENTER);
        arrow.setImageTintList(AppleTvUi.rowValueColors(palette));
        arrow.setImageTintMode(android.graphics.PorterDuff.Mode.SRC_IN);
        arrow.setDuplicateParentStateEnabled(true);
        int sz = AppleTvUi.dp(this, 15);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(sz, sz);
        arrow.setLayoutParams(lp);
        return arrow;
    }

    private void addOptionalLeftIcon(LinearLayout row, int iconRes) {
        if (iconRes == 0) return;
        ImageView icon = new ImageView(this);
        icon.setTag("left_icon");
        icon.setImageResource(iconRes);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setImageTintList(AppleTvUi.tileIconColors(palette));
        icon.setImageTintMode(android.graphics.PorterDuff.Mode.SRC_IN);
        icon.setDuplicateParentStateEnabled(true);
        int sz = AppleTvUi.dp(this, 22);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(sz, sz);
        iLp.setMarginEnd(AppleTvUi.dp(this, 12));
        row.addView(icon, iLp);
    }

    private void addSwitchRow(String key, String title, boolean initialValue, String desc, BoolCallback onToggle) {
        addSwitchRow(key, 0, title, initialValue, desc, onToggle);
    }

    private void addSwitchRow(String key, int iconRes, String title, boolean initialValue, String desc, BoolCallback onToggle) {
        final boolean[] state = {initialValue};
        LinearLayout row = makeBaseRowLayout(key);
        addOptionalLeftIcon(row, iconRes);

        TextView titleView = makeTitleView(title);
        row.addView(titleView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        View indicator = AppleTvUi.buildSwitchWidget(this, palette, state[0]);
        row.addView(indicator);

        row.setContentDescription(title + ", " + getString(state[0] ? R.string.opt_on : R.string.opt_off));
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.Switch");
                info.setCheckable(true);
                info.setChecked(state[0]);
            }
        });

        AppleTvUi.applyRowVisual(this, row, titleView, null, null, palette);
        AppleTvUi.attachRowFocus(row, config.animations, config.reducedMotion,
                Motion.ROW_FOCUS_SCALE, Motion.ROW_FOCUS_MS, (v, hasFocus) -> {
                    if (hasFocus && desc != null && heroSummary != null && submenuHeroBox.getVisibility() == View.VISIBLE) {
                        heroSummary.setText(desc);
                    }
                });

        row.setTag(R.id.settingsRows, state);
        row.setOnClickListener(v -> {
            UiFeedback.playClick(v);
            state[0] = !state[0];
            String stateStr = getString(state[0] ? R.string.opt_on : R.string.opt_off);
            row.setContentDescription(title + ", " + stateStr);
            AppleTvUi.updateSwitchWidget(indicator, palette, state[0],
                    config.animations && !config.reducedMotion);
            row.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SELECTED);
            onToggle.onToggle(state[0]);
        });

        settingsRows.addView(row);
        renderedRows.add(row);
    }

    private enum RowKind { CHEVRON, CHECKED, ACTION }

    private View createRow(String key, int iconRes, String title, String value, String desc, RowKind kind,
                           boolean checked, Runnable onClick, Runnable onFocused) {
        LinearLayout row = makeBaseRowLayout(key);
        addOptionalLeftIcon(row, iconRes);

        TextView titleView = makeTitleView(title);
        row.addView(titleView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView valueView = null;
        if (value != null && !value.isEmpty()) {
            valueView = makeValueView(value);
            valueView.setTag("nav_value");
            row.addView(valueView);
        }

        ImageView trailing = null;
        if (kind == RowKind.CHEVRON || kind == RowKind.CHECKED) {
            trailing = new ImageView(this);
            if (kind == RowKind.CHECKED) trailing.setTag("no_rtl_mirror");
            trailing.setImageDrawable(obtainTrailingIcon(kind == RowKind.CHECKED));
            trailing.setDuplicateParentStateEnabled(true);
            int sz = AppleTvUi.dp(this, 16);
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(sz, sz);
            tLp.setMarginStart(AppleTvUi.dp(this, 8));
            row.addView(trailing, tLp);
        }

        row.setContentDescription(value != null && !value.isEmpty() ? title + ", " + value : title);
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(kind == RowKind.CHECKED ? "android.widget.RadioButton" : "android.widget.Button");
                if (kind == RowKind.CHECKED) {
                    info.setCheckable(true);
                    info.setChecked(checked);
                }
            }
        });

        AppleTvUi.applyRowVisual(this, row, titleView, valueView, trailing, palette);
        AppleTvUi.attachRowFocus(row, config.animations, config.reducedMotion,
                Motion.ROW_FOCUS_SCALE, Motion.ROW_FOCUS_MS, (v, hasFocus) -> {
                    if (hasFocus) {
                        if (desc != null && heroSummary != null && submenuHeroBox.getVisibility() == View.VISIBLE) {
                            heroSummary.setText(desc);
                        }
                        if (onFocused != null) onFocused.run();
                    }
                });

        row.setOnClickListener(v -> {
            if (onClick != null) {
                UiFeedback.playClick(v);
                onClick.run();
            }
        });

        settingsRows.addView(row);
        renderedRows.add(row);
        return row;
    }

    private android.graphics.drawable.Drawable obtainTrailingIcon(boolean checked) {
        android.graphics.drawable.Drawable.ConstantState state = checked ? checkIconState : chevronIconState;
        if (state != null) return state.newDrawable(getResources());
        android.graphics.drawable.Drawable loaded = getDrawable(checked ? R.drawable.ic_check : R.drawable.ic_chevron_right);
        if (loaded != null) {
            android.graphics.drawable.Drawable.ConstantState cs = loaded.getConstantState();
            if (cs != null) {
                if (checked) checkIconState = cs;
                else chevronIconState = cs;
                return cs.newDrawable(getResources());
            }
        }
        return loaded;
    }

    private LinearLayout makeBaseRowLayout(String key) {
        LinearLayout row = new LinearLayout(this);
        row.setId(View.generateViewId());
        row.setTag(key);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(AppleTvUi.dp(this, TvOsTheme.MIN_ROW_HEIGHT_DP));
        row.setPaddingRelative(AppleTvUi.dp(this, 16), AppleTvUi.dp(this, 10),
                AppleTvUi.dp(this, 16), AppleTvUi.dp(this, 10));
        row.setFocusable(true);
        row.setClickable(true);
        row.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = AppleTvUi.dp(this, 6);
        row.setLayoutParams(lp);
        return row;
    }

    private TextView makeTitleView(String title) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
        tv.setTypeface(AppleTvUi.sansMedium());
        boolean largeText = getResources().getConfiguration().fontScale > 1.15f;
        if (largeText) {
            tv.setMaxLines(2);
        } else {
            tv.setSingleLine(true);
        }
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setDuplicateParentStateEnabled(true);
        return tv;
    }

    private TextView makeValueView(String value) {
        TextView tv = new TextView(this);
        tv.setText(value);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        tv.setTypeface(AppleTvUi.sansRegular());
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setMaxWidth(AppleTvUi.dp(this, 190));
        tv.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(AppleTvUi.dp(this, 12));
        tv.setLayoutParams(lp);
        return tv;
    }

    // ---- Helpers & Persistence ----

    private void markChanged() {
        anyChange = true;
        long rev = choices.getLong(Config.SETTINGS_REVISION_KEY, 0L) + 1L;
        choices.edit().putLong(Config.SETTINGS_REVISION_KEY, rev).apply();
        Config.invalidateCache();
        config = Config.load(this);
        animateTransitions = config.animations && !config.reducedMotion;
        Motion.setAnimationScale(config.animationScale);
    }

    /** Updates row/backdrop visuals in-place (e.g. Appearance/Reduce Transparency) without rebuilding views or moving focus. */
    private void refreshSurfacePaletteInPlace() {
        applyRootBackdrop();
        if (settingsRows != null) {
            for (int i = 0; i < settingsRows.getChildCount(); i++) {
                View child = settingsRows.getChildAt(i);
                if ("section_header".equals(child.getTag()) && child instanceof TextView) {
                    ((TextView) child).setTextColor(palette.textMuted);
                }
            }
        }
        for (View row : renderedRows) {
            if (row instanceof NativeBlueSliderView) {
                ((NativeBlueSliderView) row).setPalette(palette);
                continue;
            }
            if (!(row instanceof ViewGroup)) continue;
            ViewGroup vg = (ViewGroup) row;
            TextView titleView = null;
            TextView valueView = null;
            ImageView trailing = null;
            ImageView leftIcon = null;
            View switchInd = null;
            List<ImageView> inlineArrows = null;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View c = vg.getChildAt(i);
                if ("switch_indicator".equals(c.getTag())) {
                    switchInd = c;
                } else if ("left_icon".equals(c.getTag()) && c instanceof ImageView) {
                    leftIcon = (ImageView) c;
                } else if ("inline_arrow".equals(c.getTag()) && c instanceof ImageView) {
                    if (inlineArrows == null) inlineArrows = new ArrayList<>(2);
                    inlineArrows.add((ImageView) c);
                } else if (c instanceof TextView) {
                    if (titleView == null) titleView = (TextView) c;
                    else valueView = (TextView) c;
                } else if (c instanceof ImageView) {
                    trailing = (ImageView) c;
                }
            }
            AppleTvUi.applyRowVisual(this, row, titleView, valueView, trailing, palette);
            if (leftIcon != null) {
                leftIcon.setImageTintList(AppleTvUi.tileIconColors(palette));
                leftIcon.setImageTintMode(android.graphics.PorterDuff.Mode.SRC_IN);
            }
            if (inlineArrows != null) {
                for (ImageView arr : inlineArrows) {
                    arr.setImageTintList(AppleTvUi.rowValueColors(palette));
                    arr.setImageTintMode(android.graphics.PorterDuff.Mode.SRC_IN);
                }
            }
            if (switchInd != null) {
                Object st = row.getTag(R.id.settingsRows);
                boolean on = (st instanceof boolean[]) && ((boolean[]) st)[0];
                AppleTvUi.updateSwitchWidget(switchInd, palette, on, false);
            }
        }
    }

    private void updateInlineRowValue(String key, String text) {
        View row = findRowByKey(key);
        if (row == null) return;
        View val = row.findViewWithTag("inline_value");
        if (val instanceof TextView) {
            ((TextView) val).setText(text);
        }
    }

    private void updateRowValue(String key, String text) {
        View row = findRowByKey(key);
        if (row == null) return;
        View val = row.findViewWithTag("nav_value");
        if (val instanceof TextView) {
            ((TextView) val).setText(text);
        }
    }

    private void setSwitchRowState(String key, boolean on) {
        View row = findRowByKey(key);
        if (row == null) return;
        Object st = row.getTag(R.id.settingsRows);
        if (st instanceof boolean[]) {
            ((boolean[]) st)[0] = on;
        }
        View ind = row.findViewWithTag("switch_indicator");
        if (ind != null) {
            AppleTvUi.updateSwitchWidget(ind, palette, on, config != null && config.animations && !config.reducedMotion);
        }
    }

    private void markChangedAndRefresh() {
        String key = currentFocusedKey();
        int sy = settingsScroll != null ? settingsScroll.getScrollY() : 0;
        markChanged();
        renderCurrentScreen(key, sy);
    }

    private void markChangedAndSyncHelpers() {
        markChanged();
        HomeKeyService.reloadConfigFromHost();
        InputKeyService.reloadConfigFromHost();
    }

    private void refreshTopHeaderHint() {
        if (heroSummary != null && submenuHeroBox.getVisibility() == View.VISIBLE) {
            int count = QuickSettingsPrefs.visibleTileCount(QuickSettingsPrefs.loadHiddenTiles(this));
            heroSummary.setText(count == 0 ? getString(R.string.qs_all_hidden_hint)
                    : count + " of " + QuickSettingsPrefs.ALL_TILES.size() + " optional controls shown in Quick Settings.");
        }
    }

    private void launchAndroidSettings(String action) {
        Intent intent = SystemSettings.intent(this, action);
        if (intent == null) {
            intent = new Intent(action);
        }
        launchAndroidSettings(intent);
    }

    private void launchAndroidSettings(Intent intent) {
        if (intent == null) {
            Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show();
            return;
        }
        captureCurrentFocusToTop();
        pendingFocusKey = currentFocusedKey();
        pendingScrollY = settingsScroll != null ? settingsScroll.getScrollY() : 0;
        try {
            boolean sysAnim = Motion.animatorsEnabled();
            if (animateTransitions && sysAnim) {
                startActivity(intent, android.app.ActivityOptions.makeCustomAnimation(
                        this, R.anim.app_open_enter, R.anim.app_open_exit).toBundle());
            } else if (config != null && config.animations && sysAnim) {
                startActivity(intent, android.app.ActivityOptions.makeCustomAnimation(
                        this, R.anim.screen_fade_in, R.anim.screen_fade_out).toBundle());
            } else {
                startActivity(intent);
            }
        } catch (ActivityNotFoundException | SecurityException e) {
            pendingFocusKey = null;
            pendingScrollY = -1;
            Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show();
        }
    }

    private void launchOwnedExternal(Intent intent) {
        captureCurrentFocusToTop();
        pendingFocusKey = currentFocusedKey();
        pendingScrollY = settingsScroll != null ? settingsScroll.getScrollY() : 0;
        try {
            startActivity(intent);
            boolean isOverlay = intent.getComponent() != null
                    && (QuickSettingsActivity.class.getName().equals(intent.getComponent().getClassName())
                    || NotificationPanelActivity.class.getName().equals(intent.getComponent().getClassName()));
            if (isOverlay) {
                Motion.applyNoneTransition(this);
            } else {
                Motion.applyEnterTransition(this, animateTransitions);
            }
        } catch (ActivityNotFoundException | SecurityException e) {
            pendingFocusKey = null;
            pendingScrollY = -1;
            Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show();
        }
    }

    private Intent resolveNonStubImagePicker() {
        PackageManager pm = getPackageManager();
        Intent[] candidates = new Intent[]{
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("image/*"),
                new Intent(Intent.ACTION_GET_CONTENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("image/*"),
                new Intent("android.provider.action.PICK_IMAGES")
                        .setType("image/*")
        };
        for (Intent candidate : candidates) {
            ResolveInfo ri = pm.resolveActivity(candidate, 0);
            if (ri != null && ri.activityInfo != null && !isStubPicker(ri)) {
                return candidate;
            }
        }
        return null;
    }

    private static boolean isStubPicker(ResolveInfo ri) {
        String pkg = ri.activityInfo.packageName;
        String cls = ri.activityInfo.name;
        return "com.android.tv.frameworkpackagestubs".equals(pkg)
                || "com.android.cts.priv.ctsshim".equals(pkg)
                || (cls != null && cls.contains("DocumentsStub"));
    }

    private void launchDocumentImagePicker(int requestCode) {
        Intent picker = resolveNonStubImagePicker();
        if (picker == null) {
            pendingFocusKey = null;
            pendingScrollY = -1;
            Toast.makeText(this, R.string.wallpaper_picker_unavailable, Toast.LENGTH_LONG).show();
            return;
        }
        captureCurrentFocusToTop();
        pendingFocusKey = currentFocusedKey();
        pendingScrollY = settingsScroll != null ? settingsScroll.getScrollY() : 0;
        try {
            startActivityForResult(picker, requestCode);
        } catch (ActivityNotFoundException | SecurityException e) {
            pendingFocusKey = null;
            pendingScrollY = -1;
            Toast.makeText(this, R.string.wallpaper_picker_unavailable, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        if (requestCode == PICK_WALLPAPER_REQUEST) {
            copyPickedWallpaper(data.getData(), Config.WALLPAPER_CHOICE_KEY, "custom_wallpaper.jpg", false);
        } else if (requestCode == PICK_SCREENSAVER_WALLPAPER_REQUEST) {
            copyPickedWallpaper(data.getData(), Config.SCREENSAVER_WALLPAPER_KEY, "custom_screensaver_wallpaper.jpg", true);
        }
    }

    private void copyPickedWallpaper(Uri uri, String prefKey, String fileName, boolean isScreensaver) {
        pendingFocusKey = null;
        pendingScrollY = -1;
        final Context appCtx = getApplicationContext();
        LauncherExecutors.io().execute(() -> {
            File dir = Config.dir(appCtx);
            File targetDir = dir != null && (dir.isDirectory() || dir.mkdirs()) ? dir : appCtx.getFilesDir();
            if (targetDir == null) {
                LauncherExecutors.main().post(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        Toast.makeText(this, R.string.wallpaper_finalize_error, Toast.LENGTH_SHORT).show();
                    }
                });
                return;
            }
            if (!targetDir.isDirectory()) targetDir.mkdirs();
            File dst = new File(targetDir, fileName);
            File tmp = new File(targetDir, fileName + ".tmp");
            int errResId = 0;
            String errMsg = null;
            try (InputStream in = appCtx.getContentResolver().openInputStream(uri)) {
                if (in == null) {
                    errResId = R.string.wallpaper_open_error;
                } else {
                    byte[] buf = new byte[16384];
                    int total = 0, read;
                    try (FileOutputStream out = new FileOutputStream(tmp)) {
                        while ((read = in.read(buf)) > 0) {
                            total += read;
                            if (total > MAX_WALLPAPER_BYTES) {
                                tmp.delete();
                                errResId = R.string.wallpaper_size_limit;
                                break;
                            }
                            out.write(buf, 0, read);
                        }
                    }
                    if (errResId == 0 && !WallpaperSyncService.isSafeImageFile(appCtx, tmp)) {
                        tmp.delete();
                        errResId = R.string.wallpaper_invalid_image;
                    }
                    if (errResId == 0) {
                        synchronized (WallpaperSyncService.FILE_LOCK) {
                            boolean moved = tmp.renameTo(dst);
                            if (!moved && dst.exists() && dst.delete()) {
                                moved = tmp.renameTo(dst);
                            }
                            if (!moved) {
                                tmp.delete();
                                errResId = R.string.wallpaper_finalize_error;
                            } else {
                                WallpaperSyncService.removeAlternateCustomFile(appCtx, isScreensaver, dst);
                            }
                        }
                    }
                }
            } catch (Exception e) {
                if (tmp.exists()) tmp.delete();
                errMsg = e.getMessage();
            }
            final int finalErrRes = errResId;
            final String finalErrMsg = errMsg;
            LauncherExecutors.main().post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (finalErrRes != 0) {
                    Toast.makeText(this, finalErrRes, Toast.LENGTH_SHORT).show();
                    return;
                }
                if (finalErrMsg != null) {
                    Toast.makeText(this, getString(R.string.wallpaper_error, finalErrMsg), Toast.LENGTH_SHORT).show();
                    return;
                }
                SharedPreferences.Editor ed = choices.edit();
                if (isScreensaver) {
                    ed.putString(prefKey, dst.getAbsolutePath())
                            .putString(Config.SCREENSAVER_BG_KEY, "wallpaper");
                } else {
                    ed.putString(prefKey, dst.getAbsolutePath())
                            .remove(PREV_WALLPAPER_KEY);
                }
                ed.apply();
                WallpaperCache.clearSlot(isScreensaver ? WallpaperCache.SLOT_SCREENSAVER : WallpaperCache.SLOT_HOME);
                markChanged();
                WallpaperSyncService.notifyLauncher(this);
                Toast.makeText(this, R.string.wallpaper_applied, Toast.LENGTH_SHORT).show();
                String targetKey = isScreensaver ? "sswp_custom" : "wp_custom_saved";
                String expectedScreen = isScreensaver ? SCR_SS_WALLPAPER_PICKER : SCR_WALLPAPER_PICKER;
                if (expectedScreen.equals(currentFrame().id)) {
                    renderCurrentScreen(targetKey, settingsScroll != null ? settingsScroll.getScrollY() : 0);
                }
            });
        });
    }

    private void updatePreview(File file, String caption) {
        updatePreview(file, 0, caption);
    }

    private void updatePreview(File file, int fallbackResId, String caption) {
        if (wallpaperPreviewCaption != null) {
            wallpaperPreviewCaption.setText(caption != null ? caption : "");
        }
        if (pendingPreviewTask != null) {
            handler.removeCallbacks(pendingPreviewTask);
            pendingPreviewTask = null;
        }
        final int gen = ++previewLoadGeneration;
        boolean hasFile = file != null && file.isFile() && file.length() > 0;
        if (!hasFile && fallbackResId == 0) {
            wallpaperPreviewImg.setImageDrawable(null);
            wallpaperPreviewImg.setBackgroundColor(palette.light ? 0xFFE3E8F1 : 0xFF0A0B0F);
            releaseWallpaperPreviewBitmap();
            return;
        }
        final int reqW = (wallpaperPreviewImg != null && wallpaperPreviewImg.getWidth() > 0)
                ? wallpaperPreviewImg.getWidth() : AppleTvUi.dp(this, 360);
        final int reqH = (wallpaperPreviewImg != null && wallpaperPreviewImg.getHeight() > 0)
                ? wallpaperPreviewImg.getHeight() : AppleTvUi.dp(this, 202);
        long dwell = currentPreviewBitmap != null ? PREVIEW_DWELL_MS : 0L;
        Runnable decodeTask = () -> {
            pendingPreviewTask = null;
            if (isDestroyed() || isFinishing() || gen != previewLoadGeneration
                    || wallpaperPreviewBox == null || wallpaperPreviewBox.getVisibility() != View.VISIBLE) {
                return;
            }
            LauncherExecutors.io().execute(() -> {
                Bitmap bmp = hasFile ? decodeSampledBitmap(file, reqW, reqH) : decodeSampledResource(fallbackResId, reqW, reqH);
                LauncherExecutors.main().post(() -> {
                    if (isDestroyed() || isFinishing() || gen != previewLoadGeneration
                            || wallpaperPreviewBox == null || wallpaperPreviewBox.getVisibility() != View.VISIBLE) {
                        if (bmp != null) bmp.recycle();
                        return;
                    }
                    Bitmap old = currentPreviewBitmap;
                    currentPreviewBitmap = bmp;
                    wallpaperPreviewImg.animate().cancel();
                    wallpaperPreviewImg.setImageBitmap(bmp);
                    if (old != null && config != null && config.animations && Motion.animatorsEnabled()) {
                        wallpaperPreviewImg.setAlpha(0.35f);
                        wallpaperPreviewImg.animate()
                                .alpha(1f)
                                .setDuration(config.reducedMotion ? Motion.REDUCED_MS : 110L)
                                .setInterpolator(Motion.EASE_OUT)
                                .start();
                    } else {
                        wallpaperPreviewImg.setAlpha(1f);
                    }
                    if (old != null && old != bmp) old.recycle();
                });
            });
        };
        pendingPreviewTask = decodeTask;
        if (dwell > 0L) {
            handler.postDelayed(decodeTask, dwell);
        } else {
            decodeTask.run();
        }
    }

    private Bitmap decodeSampledResource(int resId, int reqW, int reqH) {
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeResource(getResources(), resId, opts);
            int sample = 1;
            while ((opts.outWidth / sample) > reqW * 2 || (opts.outHeight / sample) > reqH * 2) {
                sample *= 2;
            }
            opts.inJustDecodeBounds = false;
            opts.inSampleSize = sample;
            opts.inScaled = false;
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeResource(getResources(), resId, opts);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void releaseWallpaperPreviewBitmap() {
        previewLoadGeneration++;
        if (pendingPreviewTask != null) {
            handler.removeCallbacks(pendingPreviewTask);
            pendingPreviewTask = null;
        }
        if (wallpaperPreviewImg != null) wallpaperPreviewImg.setImageDrawable(null);
        if (currentPreviewBitmap != null) {
            currentPreviewBitmap.recycle();
            currentPreviewBitmap = null;
        }
    }

    private static Bitmap decodeSampledBitmap(File file, int reqW, int reqH) {
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
            int sample = 1;
            while ((opts.outWidth / sample) > reqW * 2 || (opts.outHeight / sample) > reqH * 2) {
                sample *= 2;
            }
            opts.inJustDecodeBounds = false;
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private boolean isHomeWallpaperOn() {
        String c = choices.getString(Config.WALLPAPER_CHOICE_KEY, null);
        return !WallpaperRotation.CHOICE_NONE.equals(c) && (config.wallpaperEnabled || (c != null && !c.isEmpty()));
    }

    private boolean isSelectableWallpaperChoice(String c, File dir) {
        if (c == null || c.isEmpty() || WallpaperRotation.CHOICE_NONE.equals(c)
                || WallpaperRotation.CHOICE_DEFAULT.equals(c)) return false;
        if (c.contains("/") || c.contains("\\")) return new File(c).isFile();
        if (dir == null) return false;
        File single = new File(dir, Config.WALLPAPER_NAME);
        if ((c.equals(single.getName()) || c.equals(single.getAbsolutePath())) && single.isFile()) return true;
        return WallpaperRotation.find(WallpaperRotation.images(new File(dir, "wallpapers")), c) != null;
    }

    private String currentWallpaperLabel() {
        String c = choices.getString(Config.WALLPAPER_CHOICE_KEY, null);
        if (WallpaperRotation.CHOICE_NONE.equals(c)) return getString(R.string.opt_off);
        if (c == null || WallpaperRotation.CHOICE_DEFAULT.equals(c)) {
            return config.wallpaperEnabled ? getString(R.string.wallpaper_theme_default) : getString(R.string.opt_off);
        }
        if (c.contains("/") || c.contains("\\") || "home_wallpaper.jpg".equals(c) || "custom_wallpaper.jpg".equals(c)) {
            if ((c.contains("/") || c.contains("\\")) && !new File(c).isFile()) {
                return config.wallpaperEnabled ? getString(R.string.wallpaper_theme_default) : getString(R.string.opt_off);
            }
            return getString(R.string.sync_custom);
        }
        return c;
    }

    private String effectiveScreensaverBg() {
        String saved = choices.getString(Config.SCREENSAVER_BG_KEY, null);
        if (saved != null && !saved.isEmpty()) return saved;
        if (config.clockWallpaper) return "wallpaper";
        return config.clockGlow ? "glow" : "black";
    }

    private String currentScreensaverBgLabel() {
        String bg = effectiveScreensaverBg();
        if ("black".equals(bg)) return getString(R.string.set_ss_bg_black);
        if ("wallpaper".equals(bg)) return getString(R.string.set_ss_bg_wallpaper);
        return getString(R.string.set_ss_bg_glow);
    }

    private String currentScreensaverWallpaperLabel() {
        String path = choices.getString(Config.SCREENSAVER_WALLPAPER_KEY, null);
        if (path != null && !path.isEmpty() && new File(path).isFile()) return getString(R.string.sync_custom);
        return getString(R.string.sync_follows_home);
    }

    private String clockFormatLabel(String mode) {
        if ("12".equals(mode)) return getString(R.string.clock_format_12);
        if ("24".equals(mode)) return getString(R.string.clock_format_24);
        return getString(R.string.clock_format_system);
    }

    private String syncServerStatusLabel() {
        if (WallpaperSyncService.isRunningNow()) {
            String ip = NetworkAddress.localIpv4(this);
            return ip != null ? "Running (" + ip + ")" : "Running";
        }
        return "Stopped";
    }

    private String effectiveStartupDest() {
        if (!config.startupDestination.isEmpty()) return config.startupDestination;
        if (config.bootToLiveTv) return Config.STARTUP_LIVE_TV;
        String pkg = choices.getString(OpenOnStart.KEY, "");
        return (config.openOnStartChoice && !pkg.isEmpty()) ? Config.STARTUP_APP : Config.STARTUP_HOME;
    }

    private String startupDestLabel() {
        String dest = effectiveStartupDest();
        if (Config.STARTUP_LIVE_TV.equals(dest)) return getString(R.string.opt_live_tv);
        if (Config.STARTUP_APP.equals(dest)) {
            String pkg = choices.getString(OpenOnStart.KEY, "");
            return pkg.isEmpty() ? getString(R.string.opt_selected_app) : resolveAppLabel(pkg);
        }
        return getString(R.string.opt_home);
    }

    private String resolveAppLabel(String pkg) {
        if (pkg == null || pkg.isEmpty()) return "";
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    private File findCustomScreensaverFile() {
        String saved = choices.getString(Config.SCREENSAVER_WALLPAPER_KEY, null);
        if (saved != null && !saved.isEmpty()) {
            File direct = new File(saved);
            if (direct.isFile() && direct.length() > 0) return direct;
        }
        File dir = Config.dir(this);
        for (File root : new File[]{dir, getFilesDir()}) {
            if (root == null) continue;
            for (String name : new String[]{"screensaver_wallpaper.jpg", "custom_screensaver_wallpaper.jpg"}) {
                File f = new File(root, name);
                if (f.isFile() && f.length() > 0) return f;
            }
        }
        return null;
    }

    private File findCustomWallpaperFile() {
        String saved = choices.getString(Config.WALLPAPER_CHOICE_KEY, null);
        if (saved != null && !saved.isEmpty() && !"none".equals(saved)) {
            File direct = new File(saved);
            if (direct.isFile() && direct.length() > 0) return direct;
        }
        File dir = Config.dir(this);
        for (File root : new File[]{dir, getFilesDir()}) {
            if (root == null) continue;
            for (String name : new String[]{"home_wallpaper.jpg", "custom_wallpaper.jpg"}) {
                File f = new File(root, name);
                if (f.isFile() && f.length() > 0) return f;
            }
        }
        return null;
    }

    private File findThemeDefaultFile(File dir) {
        if (dir == null) return null;
        File w = new File(dir, Config.WALLPAPER_NAME);
        if (w.isFile() && w.length() > 0) return w;
        List<File> list = WallpaperRotation.images(new File(dir, "wallpapers"));
        return list.isEmpty() ? null : list.get(0);
    }

    private List<ResolveInfo> queryLaunchableApps(PackageManager pm) {
        List<ResolveInfo> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Intent query : new Intent[]{
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER),
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        }) {
            for (ResolveInfo ri : pm.queryIntentActivities(query, 0)) {
                if (ri == null || ri.activityInfo == null) continue;
                String pkg = ri.activityInfo.packageName;
                if (pkg != null && !pkg.equals(getPackageName()) && seen.add(pkg)) out.add(ri);
            }
        }
        Collections.sort(out, (a, b) -> safeLoadLabel(pm, a).compareToIgnoreCase(safeLoadLabel(pm, b)));
        return out;
    }

    private static String safeLoadLabel(PackageManager pm, ResolveInfo ri) {
        String pkg = ri.activityInfo != null ? ri.activityInfo.packageName : "";
        try {
            return String.valueOf(ri.loadLabel(pm));
        } catch (RuntimeException unavailable) {
            return pkg != null ? pkg : "";
        }
    }

    private String labelForQuickTile(String id) {
        QuickToggle toggle = QuickToggle.find(id);
        if (toggle != null) return getString(toggle.label);
        switch (id) {
            case QuickSettingsPrefs.TILE_SCREENSAVER: return getString(R.string.tile_screensaver);
            case QuickSettingsPrefs.TILE_INPUTS: return getString(R.string.tile_inputs);
            case QuickSettingsPrefs.TILE_DISPLAY: return getString(R.string.tile_display);
            case QuickSettingsPrefs.TILE_SOUND: return getString(R.string.tile_sound);
            case QuickSettingsPrefs.TILE_WIFI: return getString(R.string.tile_wifi);
            case QuickSettingsPrefs.TILE_BLUETOOTH: return getString(R.string.tile_bluetooth);
            case QuickSettingsPrefs.TILE_SLEEP_TIMER: return getString(R.string.tile_sleep_timer);
            case QuickSettingsPrefs.TILE_REARRANGE: return getString(R.string.reorder);
            case QuickSettingsPrefs.TILE_NOTIFICATIONS: return getString(R.string.tile_notifications);
            case QuickSettingsPrefs.TILE_BOOST_RAM: return getString(R.string.tile_boost_ram);
            default: return id;
        }
    }
}
