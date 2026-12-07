package com.gathin.tvhome;

import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.TextView;
import android.widget.Toast;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Native Blue floating right-side Quick Settings overlay using a compact two-column Google TV tile
 * grid, single-column Edit Controls checklist, optional Now Playing card, and compact Sleep Timer
 * modal stepper.
 */
public final class QuickSettingsActivity extends Activity {

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));
    }

    private static volatile int lastAmbientColor = 0xFFFFFFFF;
    private static DateFormat cachedDateFormat;
    private static Locale cachedDateLocale;

    static void setLastAmbientColor(int color) {
        lastAmbientColor = color;
    }

    private static final class TileViewHolder {
        final String tileId;
        final View root;
        final ImageView icon;
        final TextView title;
        final TextView sub;
        final ImageView chevron;
        int visualState;

        TileViewHolder(String tileId, View root, ImageView icon, TextView title,
                       TextView sub, ImageView chevron, int visualState) {
            this.tileId = tileId;
            this.root = root;
            this.icon = icon;
            this.title = title;
            this.sub = sub;
            this.chevron = chevron;
            this.visualState = visualState;
        }
    }

    private static final class LiveStatus {
        final String label;
        final int visualState;

        LiveStatus(String label, int visualState) {
            this.label = label;
            this.visualState = visualState;
        }
    }

    private Config cfg;
    private View layoutMainPanel;
    private View panel;
    private View scrimBackdrop;
    private ScrollView quickScroll;
    private LinearLayout quickTilesContainer;
    private View btnAllSettings;
    private ImageView btnAllSettingsIcon;
    private TextView btnAllSettingsLabel;
    private LinearLayout btnEditControls;
    private ImageView btnEditControlsIcon;
    private TextView btnEditControlsLabel;

    private boolean animateTransitions;
    private boolean animationsEnabled;
    private boolean reducedMotion;
    private boolean reduceTransparency;
    private TvOsTheme.Palette palette = TvOsTheme.DARK_GLASS;
    private int[] settingsKeycodes = new int[0];
    private boolean launchingChild;
    private boolean awaitingSettingsReturn;
    private String pendingReturnTileId;
    private boolean editMode;
    private boolean closing;
    private boolean reopenedInFlight;
    private final int[] drawerAnimToken = {0};
    private boolean firstResume = true;

    private MediaNowPlaying mediaNowPlaying;
    private MediaNowPlaying.State lastMediaState;
    private View quickMediaCard;
    private View quickMediaOpen;
    private TextView quickMediaTitle, quickMediaArtist, quickMediaPlayPause, quickMediaNext;

    private final Map<String, TileViewHolder> tileHolders = new HashMap<>();
    private final List<String> renderedGridTileIds = new ArrayList<>();
    private boolean renderedNotificationsBar;
    private final List<View> renderedEditRows = new ArrayList<>();
    private String lastFocusedTileId;
    private String editOriginTileId;
    private static final String REARRANGE_CONTROLS = "rearrange_controls";
    private boolean rearranging;

    private FrameLayout sleepTimerOverlay;
    private View sleepOverlayScrim;
    private LinearLayout sleepOverlayCard;
    private ImageView sleepOverlayHeaderIcon;
    private TextView sleepOverlayTitle;
    private TextView sleepOverlayStatus;
    private LinearLayout sleepOverlayStepper;
    private ImageView sleepOverlayLeftArr;
    private TextView sleepOverlayValue;
    private ImageView sleepOverlayRightArr;
    private View[] sleepOverlayDots;
    private TextView sleepOverlayHint;
    private boolean sleepOverlayOpen;
    private int sleepInitialMinutes;
    private final int[] sleepOverlayAnimToken = {0};

    private volatile boolean boostingRam;
    private Toast sleepToast;
    private final GuardRevival.Callback notifCallback =
            () -> LauncherExecutors.main().post(this::refreshNotificationsBadge);

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        cfg = Config.load(this);
        animationsEnabled = cfg.animations;
        animateTransitions = cfg.animations && !cfg.reducedMotion;
        reducedMotion = cfg.reducedMotion;
        reduceTransparency = cfg.reduceTransparency;
        settingsKeycodes = cfg.settingsKeycodes;
        Motion.setAnimationScale(cfg.animationScale);
        Motion.applyNoneTransition(this);

        setContentView(R.layout.activity_quick_settings);
        ClockFormat.apply(getWindow().getDecorView(), cfg.clockFormat);

        panel = findViewById(R.id.panel);
        layoutMainPanel = panel;
        scrimBackdrop = findViewById(R.id.scrimBackdrop);
        quickScroll = findViewById(R.id.quickScroll);
        quickTilesContainer = findViewById(R.id.quickTilesContainer);
        sleepTimerOverlay = findViewById(R.id.sleepTimerOverlay);
        if (quickTilesContainer != null) quickTilesContainer.forceHasOverlappingRendering(false);
        btnAllSettings = findViewById(R.id.btnAllSettings);
        btnAllSettingsIcon = findViewById(R.id.btnAllSettingsIcon);
        btnAllSettingsLabel = findViewById(R.id.btnAllSettingsLabel);
        btnEditControls = findViewById(R.id.btnEditControls);
        btnEditControlsIcon = findViewById(R.id.btnEditControlsIcon);
        btnEditControlsLabel = findViewById(R.id.btnEditControlsLabel);
        quickMediaCard = findViewById(R.id.quickMediaCard);
        quickMediaOpen = findViewById(R.id.quickMediaOpen);
        quickMediaTitle = findViewById(R.id.quickMediaTitle);
        quickMediaArtist = findViewById(R.id.quickMediaArtist);
        quickMediaPlayPause = findViewById(R.id.quickMediaPlayPause);
        quickMediaNext = findViewById(R.id.quickMediaNext);

        View scrim = findViewById(R.id.scrim);
        scrim.setOnClickListener(v -> {
            if (!sleepOverlayOpen) closeWithMorph();
        });

        applyThemeSurface();
        updateHeaderClock();

        // Always reachable All Settings: opens Android TV System Settings (long-press for Launcher Settings)
        btnAllSettings.setOnClickListener(v -> {
            UiFeedback.playClick(v);
            launchSystemSettings(SystemSettings.intent(this, Settings.ACTION_SETTINGS), null);
        });
        btnAllSettings.setOnLongClickListener(v -> {
            UiFeedback.playClick(v);
            safeStart(new Intent(this, LauncherSettingsActivity.class));
            return true;
        });
        AppleTvUi.attachRowFocus(btnAllSettings, animateTransitions, reducedMotion,
                Motion.ROW_FOCUS_SCALE, Motion.ROW_FOCUS_MS, null);

        btnEditControls.setOnClickListener(v -> {
            UiFeedback.playClick(v);
            toggleEditMode();
        });
        AppleTvUi.attachRowFocus(btnEditControls, animateTransitions, reducedMotion,
                Motion.ROW_FOCUS_SCALE, Motion.ROW_FOCUS_MS, null);

        setupMediaCard();
        renderTileArea(null);
        Motion.animateDrawerOpen(scrimBackdrop, panel, animationsEnabled, reducedMotion,
                getResources().getDisplayMetrics().density, drawerAnimToken, false);
        focusFirstControl();
    }

    private void toggleEditMode() {
        if (!editMode) {
            editOriginTileId = lastFocusedTileId;
            editMode = true;
            renderMediaState(lastMediaState);
            renderTileArea(REARRANGE_CONTROLS);
            animateTileAreaSwap();
        } else {
            exitEditMode();
        }
    }

    private void exitEditMode() {
        editMode = false;
        rearranging = false;
        renderMediaState(lastMediaState);
        renderTileArea(null);
        animateTileAreaSwap();
        List<String> order = QuickSettingsPrefs.loadOrder(this);
        List<String> visibleOrder = QuickSettingsGrid.visibleTilesInDisplayOrder(
                QuickSettingsPrefs.loadHiddenTiles(this), order);
        String restoreTarget = QuickSettingsGrid.resolveRestoreTileId(
                editOriginTileId, visibleOrder, order);
        quickTilesContainer.post(() -> restoreFocusByTileId(restoreTarget));
    }

    private void applyThemeSurface() {
        palette = TvOsTheme.resolve(this, cfg);
        AppleTvUi.invalidatePaletteCaches();
        if (scrimBackdrop != null) {
            scrimBackdrop.setBackgroundColor(palette.scrimColor);
        }
        if (panel != null) {
            panel.setBackground(AppleTvUi.panelDrawable(this, palette));
        }
        TextView quickDate = findViewById(R.id.quickDate);
        if (quickDate != null) quickDate.setTextColor(palette.textSecondary);
        TextView quickClock = findViewById(R.id.quickClock);
        if (quickClock != null) quickClock.setTextColor(palette.textPrimary);
        TextView quickAmPm = findViewById(R.id.quickAmPm);
        if (quickAmPm != null) quickAmPm.setTextColor(palette.textSecondary);

        View footerDiv = findViewById(R.id.quickFooterDivider);
        if (footerDiv != null) footerDiv.setBackgroundColor(palette.dividerColor);

        if (btnEditControls != null) {
            btnEditControls.setBackground(AppleTvUi.footerActionDrawable(this, palette));
        }
        if (btnEditControlsIcon != null) {
            btnEditControlsIcon.setImageTintList(AppleTvUi.tileIconColors(palette));
            btnEditControlsIcon.setImageTintMode(PorterDuff.Mode.SRC_IN);
        }
        if (btnEditControlsLabel != null) {
            btnEditControlsLabel.setTextColor(AppleTvUi.footerTextColors(palette));
        }

        if (btnAllSettings != null) {
            btnAllSettings.setBackground(AppleTvUi.actionButtonDrawable(this, palette));
        }
        if (btnAllSettingsIcon != null) {
            btnAllSettingsIcon.setImageTintList(AppleTvUi.tileIconColors(palette));
            btnAllSettingsIcon.setImageTintMode(PorterDuff.Mode.SRC_IN);
        }
        if (btnAllSettingsLabel != null) {
            btnAllSettingsLabel.setTextColor(AppleTvUi.footerTextColors(palette));
        }

        ImageView mediaIcon = findViewById(R.id.quickMediaIcon);
        if (mediaIcon != null) mediaIcon.setImageTintList(ColorStateList.valueOf(palette.iconPrimary));
        if (quickMediaCard != null) {
            quickMediaCard.setBackground(AppleTvUi.tileDrawable(this, palette));
        }
        if (quickMediaOpen != null) {
            quickMediaOpen.setBackground(AppleTvUi.popupRowDrawable(this, palette));
        }
        if (quickMediaTitle != null) {
            quickMediaTitle.setTextColor(AppleTvUi.rowTitleColors(palette));
        }
        if (quickMediaArtist != null) {
            quickMediaArtist.setTextColor(AppleTvUi.rowValueColors(palette));
        }
        if (quickMediaPlayPause != null) {
            quickMediaPlayPause.setBackground(AppleTvUi.actionButtonDrawable(this, palette));
            quickMediaPlayPause.setTextColor(AppleTvUi.tileTextColors(palette));
        }
        if (quickMediaNext != null) {
            quickMediaNext.setBackground(AppleTvUi.actionButtonDrawable(this, palette));
            quickMediaNext.setTextColor(AppleTvUi.tileTextColors(palette));
        }

        for (TileViewHolder h : tileHolders.values()) {
            applyTileVisualColors(h, h.visualState);
        }
        if (sleepOverlayCard != null) {
            themeSleepOverlay();
        }
    }

    private void setupMediaCard() {
        if (quickMediaOpen != null) {
            AppleTvUi.attachRowFocus(quickMediaOpen, animateTransitions, reducedMotion, null);
        }

        if (!cfg.showNowPlayingQuickSettings) {
            setMediaCardVisible(false);
            mediaNowPlaying = null;
            return;
        }

        setMediaCardVisible(false);
        mediaNowPlaying = new MediaNowPlaying(this, this::renderMediaState);
        if (quickMediaOpen != null) {
            quickMediaOpen.setOnClickListener(v -> {
                Intent i = mediaNowPlaying.openAppIntent();
                if (i != null) safeStart(i);
            });
        }
        if (quickMediaPlayPause != null) {
            quickMediaPlayPause.setOnClickListener(v -> mediaNowPlaying.togglePlayPause());
            AppleTvUi.attachRowFocus(quickMediaPlayPause, animateTransitions, reducedMotion, null);
        }
        if (quickMediaNext != null) {
            quickMediaNext.setOnClickListener(v -> mediaNowPlaying.next());
            AppleTvUi.attachRowFocus(quickMediaNext, animateTransitions, reducedMotion, null);
        }
    }

    private void setMediaCardVisible(boolean visible) {
        if (quickMediaCard != null) {
            quickMediaCard.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
        if (quickMediaOpen != null) quickMediaOpen.setFocusable(visible);
        if (quickMediaPlayPause != null) quickMediaPlayPause.setFocusable(visible);
        if (quickMediaNext != null) quickMediaNext.setFocusable(visible);
    }

    private void renderTileArea(String restoreKey) {
        quickTilesContainer.removeAllViews();
        tileHolders.clear();
        renderedGridTileIds.clear();
        renderedNotificationsBar = false;
        renderedEditRows.clear();

        if (btnEditControlsLabel != null) {
            btnEditControlsLabel.setText(editMode ? R.string.qs_done : R.string.qs_edit_controls);
        }
        if (btnEditControlsIcon != null) {
            btnEditControlsIcon.setImageResource(editMode ? R.drawable.ic_check : R.drawable.ic_edit);
        }

        if (editMode) {
            renderEditControlsList(restoreKey);
        } else {
            renderQuickTilesGrid();
        }
        wireFocusOrder();
    }

    private void renderQuickTilesGrid() {
        Set<String> hidden = QuickSettingsPrefs.loadHiddenTiles(this);
        List<String> primary = QuickSettingsGrid.primaryTiles(hidden, QuickSettingsPrefs.loadOrder(this));
        boolean showNotifications = QuickSettingsGrid.isNotificationsVisible(hidden);

        if (primary.isEmpty() && !showNotifications) {
            TextView empty = new TextView(this);
            empty.setText(R.string.qs_all_hidden_hint);
            empty.setTextColor(palette.textSecondary);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(12), dp(28), dp(12), dp(28));
            quickTilesContainer.addView(empty);
            return;
        }

        int totalRows = (primary.size() + QuickSettingsGrid.COLUMNS - 1) / QuickSettingsGrid.COLUMNS;
        for (int r = 0; r < totalRows; r++) {
            LinearLayout rowLayout = new LinearLayout(this);
            rowLayout.setOrientation(LinearLayout.HORIZONTAL);
            rowLayout.setClipChildren(false);
            rowLayout.setClipToPadding(false);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = (r == totalRows - 1) ? 0 : dp(8);
            rowLayout.setLayoutParams(rowLp);

            int startIdx = r * QuickSettingsGrid.COLUMNS;
            for (int c = 0; c < QuickSettingsGrid.COLUMNS; c++) {
                int idx = startIdx + c;
                if (idx < primary.size()) {
                    String tileId = primary.get(idx);
                    TileViewHolder holder = buildGridTile(tileId, c > 0);
                    rowLayout.addView(holder.root);
                    tileHolders.put(tileId, holder);
                    renderedGridTileIds.add(tileId);
                } else {
                    Space spacer = new Space(this);
                    LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(0, dp(56), 1f);
                    sLp.setMarginStart(dp(6));
                    spacer.setLayoutParams(sLp);
                    rowLayout.addView(spacer);
                }
            }
            quickTilesContainer.addView(rowLayout);
        }

        if (showNotifications) {
            TileViewHolder notifHolder = buildNotificationsStrip(!primary.isEmpty());
            quickTilesContainer.addView(notifHolder.root);
            tileHolders.put(QuickSettingsPrefs.TILE_NOTIFICATIONS, notifHolder);
            renderedNotificationsBar = true;
        }

        showSleepTimer();
        refreshTileBadges();
    }

    private TileViewHolder buildGridTile(String id, boolean hasStartGap) {
        LinearLayout tile = new LinearLayout(this);
        tile.setId(viewIdForTile(id));
        tile.setOrientation(LinearLayout.HORIZONTAL);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setPaddingRelative(dp(8), dp(6), dp(6), dp(6));
        tile.setFocusable(true);
        tile.setClickable(true);
        tile.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(56), 1f);
        if (hasStartGap) lp.setMarginStart(dp(6));
        tile.setLayoutParams(lp);

        ImageView icon = new ImageView(this);
        icon.setImageResource(tileIconRes(id));
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dp(18), dp(18));
        iLp.setMarginEnd(dp(6));
        tile.addView(icon, iLp);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(Gravity.CENTER_VERTICAL);
        textCol.setDuplicateParentStateEnabled(true);
        tile.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = new TextView(this);
        title.setText(tileLabelRes(id));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        title.setTypeface(AppleTvUi.sansMedium());
        title.setIncludeFontPadding(false);
        title.setSingleLine(false);
        title.setMaxLines(2);
        title.setLineSpacing(0f, 0.92f);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setDuplicateParentStateEnabled(true);
        textCol.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView sub = new TextView(this);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        sub.setTypeface(AppleTvUi.sansRegular());
        sub.setIncludeFontPadding(false);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        sub.setDuplicateParentStateEnabled(true);
        sub.setVisibility(View.GONE);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(2);
        textCol.addView(sub, subLp);

        TileViewHolder holder = new TileViewHolder(id, tile, icon, title, sub, null, AppleTvUi.QS_STATE_NORMAL);
        if (QuickToggle.find(id) == null) {
            applyTileVisualState(holder, "", AppleTvUi.QS_STATE_NORMAL);
        }
        bindTileActions(holder);

        AppleTvUi.attachRowFocus(tile, animateTransitions, reducedMotion,
                Motion.QS_ROW_FOCUS_SCALE, Motion.QS_ROW_FOCUS_MS,
                (v, hasFocus) -> {
                    if (hasFocus) lastFocusedTileId = id;
                });
        return holder;
    }

    private TileViewHolder buildNotificationsStrip(boolean addTopGap) {
        LinearLayout strip = new LinearLayout(this);
        strip.setId(R.id.tileNotifications);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setPaddingRelative(dp(10), dp(8), dp(10), dp(8));
        strip.setFocusable(true);
        strip.setClickable(true);
        strip.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        if (addTopGap) lp.topMargin = dp(10);
        strip.setLayoutParams(lp);

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_notifications);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dp(18), dp(18));
        iLp.setMarginEnd(dp(8));
        strip.addView(icon, iLp);

        TextView title = new TextView(this);
        title.setText(R.string.tile_notifications);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        title.setTypeface(AppleTvUi.sansMedium());
        title.setIncludeFontPadding(false);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setDuplicateParentStateEnabled(true);
        strip.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView sub = new TextView(this);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        sub.setTypeface(AppleTvUi.sansMedium());
        sub.setIncludeFontPadding(false);
        sub.setSingleLine(true);
        sub.setDuplicateParentStateEnabled(true);
        sub.setVisibility(View.GONE);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.setMarginStart(dp(6));
        strip.addView(sub, sLp);

        ImageView chevron = new ImageView(this);
        chevron.setImageResource(R.drawable.ic_chevron_right);
        chevron.setScaleType(ImageView.ScaleType.FIT_CENTER);
        chevron.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(dp(13), dp(13));
        cLp.setMarginStart(dp(4));
        strip.addView(chevron, cLp);

        TileViewHolder holder = new TileViewHolder(
                QuickSettingsPrefs.TILE_NOTIFICATIONS, strip, icon, title, sub, chevron, AppleTvUi.QS_STATE_NORMAL);
        applyTileVisualState(holder, "", AppleTvUi.QS_STATE_NORMAL);
        strip.setOnClickListener(v -> {
            UiFeedback.playClick(v);
            openNotifications();
        });
        AppleTvUi.attachRowFocus(strip, animateTransitions, reducedMotion,
                Motion.QS_ROW_FOCUS_SCALE, Motion.QS_ROW_FOCUS_MS,
                (v, hasFocus) -> {
                    if (hasFocus) lastFocusedTileId = QuickSettingsPrefs.TILE_NOTIFICATIONS;
                });
        return holder;
    }

    private void showToggle(TileViewHolder holder, QuickToggle toggle) {
        boolean enabled = toggle.enabled(this, cfg);
        String state = getString(enabled ? R.string.on : R.string.off);
        applyTileVisualState(holder, state, enabled ? AppleTvUi.QS_STATE_ACTIVE : AppleTvUi.QS_STATE_NORMAL);
        holder.root.setContentDescription(getString(toggle.label) + ", " + state);
    }

    private void bindTileActions(TileViewHolder holder) {
        QuickToggle toggle = QuickToggle.find(holder.tileId);
        if (toggle != null) {
            showToggle(holder, toggle);
            holder.root.setOnClickListener(view -> {
                UiFeedback.playClick(view);
                toggle.setEnabled(this, !toggle.enabled(this, cfg));
                cfg = Config.load(this);
                showToggle(holder, toggle);
            });
            return;
        }
        View v = holder.root;
        switch (holder.tileId) {
            case QuickSettingsPrefs.TILE_SCREENSAVER:
                v.setOnClickListener(view -> {
                    UiFeedback.playClick(view);
                    openScreensaver();
                });
                break;
            case QuickSettingsPrefs.TILE_INPUTS:
                v.setOnClickListener(view -> {
                    UiFeedback.playClick(view);
                    openInputs();
                });
                break;
            case QuickSettingsPrefs.TILE_DISPLAY:
                v.setOnClickListener(view -> {
                    UiFeedback.playClick(view);
                    openDisplay();
                });
                break;
            case QuickSettingsPrefs.TILE_SOUND:
                v.setOnClickListener(view -> {
                    UiFeedback.playClick(view);
                    openSound();
                });
                break;
            case QuickSettingsPrefs.TILE_WIFI:
                v.setOnClickListener(view -> {
                    UiFeedback.playClick(view);
                    openWifi();
                });
                break;
            case QuickSettingsPrefs.TILE_BLUETOOTH:
                v.setOnClickListener(view -> {
                    UiFeedback.playClick(view);
                    openBluetooth();
                });
                break;
            case QuickSettingsPrefs.TILE_SLEEP_TIMER:
                v.setOnClickListener(view -> {
                    UiFeedback.playClick(view);
                    openSleepTimerControl();
                });
                break;
            case QuickSettingsPrefs.TILE_REARRANGE:
                v.setOnClickListener(view -> {
                    UiFeedback.playClick(view);
                    openRearrange();
                });
                break;
            case QuickSettingsPrefs.TILE_NOTIFICATIONS:
                v.setOnClickListener(view -> {
                    UiFeedback.playClick(view);
                    openNotifications();
                });
                break;
            case QuickSettingsPrefs.TILE_BOOST_RAM:
                v.setOnClickListener(view -> {
                    UiFeedback.playClick(view);
                    runRamBoost();
                });
                v.setOnLongClickListener(view -> {
                    UiFeedback.playClick(view);
                    RamManagerDialog.show(this, this::refreshTileBadges);
                    return true;
                });
                break;
            default:
                v.setOnClickListener(view -> {
                    UiFeedback.playClick(view);
                    launchSystemSettings(SystemSettings.intent(this, Settings.ACTION_SETTINGS), holder.tileId);
                });
                break;
        }
    }

    private void applyTileVisualState(TileViewHolder h, String subText, int visualState) {
        if (h == null) return;
        applyTileVisualColors(h, visualState);
        if (h.sub != null) {
            if (subText != null && !subText.isEmpty()) {
                h.sub.setText(subText);
                h.sub.setVisibility(View.VISIBLE);
            } else {
                h.sub.setText("");
                h.sub.setVisibility(View.GONE);
            }
        }
    }

    private void applyTileVisualColors(TileViewHolder h, int visualState) {
        if (h == null) return;
        h.visualState = visualState;
        h.root.setBackground(AppleTvUi.qsTileDrawable(this, palette, visualState));
        if (h.icon != null) {
            h.icon.setImageTintList(AppleTvUi.qsTileIconColors(palette, visualState));
            h.icon.setImageTintMode(PorterDuff.Mode.SRC_IN);
        }
        if (h.title != null) {
            h.title.setTextColor(AppleTvUi.qsTileTitleColors(palette, visualState));
        }
        if (h.sub != null) {
            h.sub.setTextColor(AppleTvUi.qsTileSubColors(palette, visualState));
        }
        if (h.chevron != null) {
            h.chevron.setImageTintList(AppleTvUi.qsTileSubColors(palette, visualState));
            h.chevron.setImageTintMode(PorterDuff.Mode.SRC_IN);
            h.chevron.setScaleX(h.root.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? -1f : 1f);
        }
    }

    private void renderEditControlsList(String restoreKey) {
        Set<String> hidden = QuickSettingsPrefs.loadHiddenTiles(this);
        View focusTarget = null;
        List<String> order = QuickSettingsPrefs.loadOrder(this);
        List<String> rows = new ArrayList<>();
        List<String> primary = QuickSettingsGrid.primaryTiles(hidden, order);
        rows.add(REARRANGE_CONTROLS);
        rows.addAll(rearranging ? primary : order);
        int total = rows.size();
        for (int i = 0; i < total; i++) {
            final String tileId = rows.get(i);
            boolean modeRow = REARRANGE_CONTROLS.equals(tileId);
            final boolean[] visible = {modeRow ? rearranging : QuickSettingsPrefs.isTileVisible(hidden, tileId)};

            LinearLayout row = new LinearLayout(this);
            row.setId(View.generateViewId());
            row.setTag(tileId);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(36));
            row.setPaddingRelative(dp(10), dp(6), dp(10), dp(6));
            row.setFocusable(true);
            row.setClickable(true);
            row.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = (i == total - 1) ? 0 : dp(4);
            row.setLayoutParams(lp);

            ImageView icon = new ImageView(this);
            icon.setImageResource(modeRow ? R.drawable.ic_swap_vert : tileIconRes(tileId));
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            icon.setImageTintList(AppleTvUi.tileIconColors(palette));
            icon.setImageTintMode(PorterDuff.Mode.SRC_IN);
            icon.setDuplicateParentStateEnabled(true);
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dp(18), dp(18));
            iLp.setMarginEnd(dp(10));
            row.addView(icon, iLp);

            TextView title = new TextView(this);
            title.setText(modeRow ? R.string.qs_rearrange_controls : tileLabelRes(tileId));
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            title.setTypeface(AppleTvUi.sansMedium());
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setDuplicateParentStateEnabled(true);
            row.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (rearranging && !modeRow) {
                TextView hint = new TextView(this);
                hint.setText(R.string.qs_move_hint);
                hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                hint.setSingleLine(true);
                hint.setIncludeFontPadding(false);
                hint.setTextColor(AppleTvUi.rowValueColors(palette));
                hint.setDuplicateParentStateEnabled(true);
                LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                hLp.setMarginStart(dp(8));
                row.addView(hint, hLp);
                row.setOnKeyListener((v, key, event) -> {
                    if (key != KeyEvent.KEYCODE_DPAD_LEFT && key != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
                    boolean rtl = layoutMainPanel != null
                            && layoutMainPanel.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
                    int step = (key == KeyEvent.KEYCODE_DPAD_LEFT) ? (rtl ? 1 : -1) : (rtl ? -1 : 1);
                    if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0
                            && QuickSettingsGrid.move(order, hidden, tileId, step)) {
                        UiFeedback.playClick(v);
                        QuickSettingsPrefs.saveOrder(this, order);
                        editOriginTileId = tileId;
                        swapRearrangeRowViews(v, step);
                    }
                    return true;
                });
                row.setOnClickListener(v -> {
                    UiFeedback.playClick(v);
                    rearranging = false;
                    renderTileArea(tileId);
                });
            } else {
                View toggle = AppleTvUi.buildSwitchWidget(this, palette, visible[0]);
                row.addView(toggle);
                row.setOnClickListener(v -> {
                    UiFeedback.playClick(v);
                    if (modeRow) {
                        if (rearranging) {
                            rearranging = false;
                            renderTileArea(REARRANGE_CONTROLS);
                            return;
                        }
                        List<String> current = QuickSettingsGrid.primaryTiles(
                                QuickSettingsPrefs.loadHiddenTiles(this), order);
                        if (current.size() < 2) {
                            Toast.makeText(this, R.string.qs_need_two_tiles, Toast.LENGTH_SHORT).show();
                            return;
                        }
                        rearranging = true;
                        renderTileArea(current.get(0));
                        return;
                    }
                    visible[0] = !visible[0];
                    QuickSettingsPrefs.setTileVisible(this, tileId, visible[0]);
                    AppleTvUi.updateSwitchWidget(toggle, palette, visible[0], animateTransitions);
                });
            }

            AppleTvUi.applyRowVisual(this, row, title, null, null, palette);
            AppleTvUi.attachRowFocus(row, animateTransitions, reducedMotion,
                    Motion.QS_ROW_FOCUS_SCALE, Motion.QS_ROW_FOCUS_MS, null);

            quickTilesContainer.addView(row);
            renderedEditRows.add(row);
            if (tileId.equals(restoreKey) || (restoreKey == null && focusTarget == null)) {
                focusTarget = row;
            }
        }
        if (focusTarget == null && !renderedEditRows.isEmpty()) {
            focusTarget = renderedEditRows.get(0);
        }
        if (focusTarget != null) {
            final View ft = focusTarget;
            quickTilesContainer.post(ft::requestFocus);
        }
    }

    private void swapRearrangeRowViews(View focusedRow, int step) {
        int a = renderedEditRows.indexOf(focusedRow);
        int b = a + step;
        if (a <= 0 || b <= 0 || b >= renderedEditRows.size()
                || quickTilesContainer.getChildCount() != renderedEditRows.size()) {
            return;
        }
        View otherRow = quickTilesContainer.getChildAt(b);
        quickTilesContainer.removeViewAt(b);
        quickTilesContainer.addView(otherRow, a);
        Collections.swap(renderedEditRows, a, b);
        updateEditRowMargin(renderedEditRows.get(a), a == renderedEditRows.size() - 1);
        updateEditRowMargin(renderedEditRows.get(b), b == renderedEditRows.size() - 1);
        wireFocusOrder();
        focusedRow.requestRectangleOnScreen(
                new Rect(0, 0, focusedRow.getWidth(), focusedRow.getHeight()), false);
    }

    private void updateEditRowMargin(View row, boolean isLast) {
        if (row.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) row.getLayoutParams();
            int nextBottom = isLast ? 0 : dp(4);
            if (lp.bottomMargin != nextBottom) {
                lp.bottomMargin = nextBottom;
                row.setLayoutParams(lp);
            }
        }
    }

    private void wireFocusOrder() {
        boolean rtl = layoutMainPanel != null && layoutMainPanel.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        Map<Integer, QuickSettingsGrid.FocusLinks> links;
        if (editMode) {
            int[] rowIds = new int[renderedEditRows.size()];
            for (int i = 0; i < renderedEditRows.size(); i++) {
                rowIds[i] = renderedEditRows.get(i).getId();
            }
            links = QuickSettingsGrid.computeEditListFocus(R.id.btnAllSettings, rowIds, R.id.btnEditControls);
        } else {
            boolean showMedia = quickMediaCard != null && quickMediaCard.getVisibility() == View.VISIBLE;
            int[] mediaIds = showMedia
                    ? new int[]{R.id.quickMediaOpen, R.id.quickMediaPlayPause, R.id.quickMediaNext}
                    : new int[0];
            int[] gridIds = new int[renderedGridTileIds.size()];
            for (int i = 0; i < renderedGridTileIds.size(); i++) {
                TileViewHolder h = tileHolders.get(renderedGridTileIds.get(i));
                gridIds[i] = h != null ? h.root.getId() : View.NO_ID;
            }
            int notifId = renderedNotificationsBar ? R.id.tileNotifications : 0;
            links = QuickSettingsGrid.computeGridFocus(
                    R.id.btnAllSettings, mediaIds, gridIds, notifId, R.id.btnEditControls, rtl);
        }
        applyFocusLinks(links);
    }

    private void applyFocusLinks(Map<Integer, QuickSettingsGrid.FocusLinks> links) {
        if (links == null) return;
        for (Map.Entry<Integer, QuickSettingsGrid.FocusLinks> entry : links.entrySet()) {
            View v = findViewById(entry.getKey());
            if (v == null) continue;
            QuickSettingsGrid.FocusLinks fl = entry.getValue();
            v.setNextFocusLeftId(fl.left);
            v.setNextFocusRightId(fl.right);
            v.setNextFocusUpId(fl.up);
            v.setNextFocusDownId(fl.down);
        }
    }

    private void focusFirstControl() {
        if (!renderedGridTileIds.isEmpty()) {
            TileViewHolder first = tileHolders.get(renderedGridTileIds.get(0));
            if (first != null && first.root.isFocusable()) {
                first.root.requestFocus();
                return;
            }
        }
        if (renderedNotificationsBar) {
            TileViewHolder notif = tileHolders.get(QuickSettingsPrefs.TILE_NOTIFICATIONS);
            if (notif != null && notif.root.isFocusable()) {
                notif.root.requestFocus();
                return;
            }
        }
        if (btnEditControls != null) btnEditControls.requestFocus();
        else if (btnAllSettings != null) btnAllSettings.requestFocus();
    }

    private void restoreFocusByTileId(String tileId) {
        if (tileId != null) {
            TileViewHolder h = tileHolders.get(tileId);
            if (h != null && h.root.isAttachedToWindow() && h.root.isFocusable()) {
                h.root.requestFocus();
                return;
            }
        }
        focusFirstControl();
    }

    private int dp(int dp) {
        return AppleTvUi.dp(this, dp);
    }

    private static int viewIdForTile(String id) {
        QuickToggle toggle = QuickToggle.find(id);
        if (toggle != null) return toggle.viewId;
        switch (id) {
            case QuickSettingsPrefs.TILE_SCREENSAVER: return R.id.tileScreensaver;
            case QuickSettingsPrefs.TILE_INPUTS: return R.id.tileInputs;
            case QuickSettingsPrefs.TILE_DISPLAY: return R.id.tileDisplay;
            case QuickSettingsPrefs.TILE_SOUND: return R.id.tileSound;
            case QuickSettingsPrefs.TILE_WIFI: return R.id.tileWifi;
            case QuickSettingsPrefs.TILE_BLUETOOTH: return R.id.tileBluetooth;
            case QuickSettingsPrefs.TILE_SLEEP_TIMER: return R.id.tileSleepTimer;
            case QuickSettingsPrefs.TILE_REARRANGE: return R.id.tileRearrange;
            case QuickSettingsPrefs.TILE_NOTIFICATIONS: return R.id.tileNotifications;
            case QuickSettingsPrefs.TILE_BOOST_RAM: return R.id.tileBoostRam;
            default: return View.generateViewId();
        }
    }

    private static int tileIconRes(String id) {
        QuickToggle toggle = QuickToggle.find(id);
        if (toggle != null) return toggle.icon;
        switch (id) {
            case QuickSettingsPrefs.TILE_SCREENSAVER: return R.drawable.ic_screensaver;
            case QuickSettingsPrefs.TILE_INPUTS: return R.drawable.ic_input;
            case QuickSettingsPrefs.TILE_DISPLAY: return R.drawable.ic_picture;
            case QuickSettingsPrefs.TILE_SOUND: return R.drawable.ic_sound;
            case QuickSettingsPrefs.TILE_WIFI: return R.drawable.ic_wifi;
            case QuickSettingsPrefs.TILE_BLUETOOTH: return R.drawable.ic_bluetooth;
            case QuickSettingsPrefs.TILE_SLEEP_TIMER: return R.drawable.ic_timer;
            case QuickSettingsPrefs.TILE_REARRANGE: return R.drawable.ic_swap_vert;
            case QuickSettingsPrefs.TILE_NOTIFICATIONS: return R.drawable.ic_notifications;
            case QuickSettingsPrefs.TILE_BOOST_RAM: return R.drawable.ic_boost;
            default: return R.drawable.ic_settings;
        }
    }

    private static int tileLabelRes(String id) {
        QuickToggle toggle = QuickToggle.find(id);
        if (toggle != null) return toggle.label;
        switch (id) {
            case QuickSettingsPrefs.TILE_SCREENSAVER: return R.string.tile_screensaver;
            case QuickSettingsPrefs.TILE_INPUTS: return R.string.tile_inputs;
            case QuickSettingsPrefs.TILE_DISPLAY: return R.string.tile_display;
            case QuickSettingsPrefs.TILE_SOUND: return R.string.tile_sound;
            case QuickSettingsPrefs.TILE_WIFI: return R.string.tile_wifi;
            case QuickSettingsPrefs.TILE_BLUETOOTH: return R.string.tile_bluetooth;
            case QuickSettingsPrefs.TILE_SLEEP_TIMER: return R.string.tile_sleep_timer;
            case QuickSettingsPrefs.TILE_REARRANGE: return R.string.reorder;
            case QuickSettingsPrefs.TILE_NOTIFICATIONS: return R.string.tile_notifications;
            case QuickSettingsPrefs.TILE_BOOST_RAM: return R.string.tile_boost_short;
            default: return R.string.settings;
        }
    }

    private void updateHeaderClock() {
        TextView date = findViewById(R.id.quickDate);
        if (date != null) {
            Locale loc = Locale.getDefault();
            if (cachedDateFormat == null || !loc.equals(cachedDateLocale)) {
                cachedDateLocale = loc;
                cachedDateFormat = new SimpleDateFormat("EEE, MMM d", loc);
            }
            date.setText(cachedDateFormat.format(new Date()));
        }
        View quickClock = findViewById(R.id.quickClock);
        if (quickClock instanceof LiveClockView) {
            ((LiveClockView) quickClock).setShowSeconds(false);
            ((LiveClockView) quickClock).startTicking();
        }
    }

    private void openScreensaver() {
        launchingChild = true;
        Intent screensaver = new Intent(this, ClockActivity.class);
        try {
            startActivity(screensaver);
            finish();
            Motion.applyFadeTransition(this, animationsEnabled);
        } catch (ActivityNotFoundException | SecurityException e) {
            launchingChild = false;
        }
    }

    private void openInputs() {
        Intent inputsIntent = new Intent("com.android.tv.action.VIEW_INPUTS");
        if (!SystemSettings.isStub(getPackageManager().resolveActivity(inputsIntent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY))
                && safeStart(inputsIntent)) {
            return;
        }

        Intent localInputs = new Intent(this, MainActivity.class)
                .setAction(MainActivity.ACTION_VIEW_INPUTS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        launchingChild = true;
        try {
            startActivity(localInputs);
            finish();
            applyOpenTransition();
        } catch (Exception ignored) {
            launchingChild = false;
        }
    }

    private void openDisplay() {
        if (launchSystemSettings(SystemSettings.displayIntent(this), QuickSettingsPrefs.TILE_DISPLAY)) return;
        launchSystemSettings(SystemSettings.intent(this, Settings.ACTION_SETTINGS), QuickSettingsPrefs.TILE_DISPLAY);
    }

    private void openSound() {
        launchSystemSettings(SystemSettings.soundIntent(this), QuickSettingsPrefs.TILE_SOUND);
    }

    private void openWifi() {
        launchSystemSettings(SystemSettings.wifiIntent(this), QuickSettingsPrefs.TILE_WIFI);
    }

    private void openBluetooth() {
        launchSystemSettings(SystemSettings.bluetoothIntent(this), QuickSettingsPrefs.TILE_BLUETOOTH);
    }

    private void openSleepTimerControl() {
        if (sleepTimerOverlay == null || sleepOverlayOpen) return;
        ensureSleepTimerOverlayViews();
        sleepOverlayOpen = true;
        sleepInitialMinutes = SleepTimer.chosen(this);
        if (panel instanceof ViewGroup) {
            ((ViewGroup) panel).setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        }
        themeSleepOverlay();
        refreshSleepOverlayUi();
        sleepTimerOverlay.setVisibility(View.VISIBLE);
        Motion.animateModalOpen(sleepOverlayScrim, sleepOverlayCard, animationsEnabled, reducedMotion,
                sleepOverlayAnimToken);
        sleepTimerOverlay.post(() -> {
            if (sleepOverlayOpen && sleepOverlayStepper != null) {
                sleepOverlayStepper.requestFocus();
            }
        });
    }

    private void ensureSleepTimerOverlayViews() {
        if (sleepOverlayCard != null || sleepTimerOverlay == null) return;

        sleepOverlayScrim = new View(this);
        sleepOverlayScrim.setOnClickListener(v -> closeSleepTimerControl(true));
        sleepTimerOverlay.addView(sleepOverlayScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        sleepOverlayCard = new LinearLayout(this);
        sleepOverlayCard.setOrientation(LinearLayout.VERTICAL);
        sleepOverlayCard.setPadding(dp(16), dp(16), dp(16), dp(14));
        sleepOverlayCard.setClickable(true);
        sleepOverlayCard.setClipChildren(false);
        sleepOverlayCard.setClipToPadding(false);
        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(
                dp(256), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.CENTER_VERTICAL);
        cardLp.setMarginEnd(dp(32));
        cardLp.topMargin = dp(24);
        cardLp.bottomMargin = dp(24);
        sleepTimerOverlay.addView(sleepOverlayCard, cardLp);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        sleepOverlayCard.addView(header);

        sleepOverlayHeaderIcon = new ImageView(this);
        sleepOverlayHeaderIcon.setImageResource(R.drawable.ic_timer);
        sleepOverlayHeaderIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams hiLp = new LinearLayout.LayoutParams(dp(18), dp(18));
        hiLp.setMarginEnd(dp(8));
        header.addView(sleepOverlayHeaderIcon, hiLp);

        sleepOverlayTitle = new TextView(this);
        sleepOverlayTitle.setText(R.string.tile_sleep_timer);
        sleepOverlayTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
        sleepOverlayTitle.setTypeface(AppleTvUi.sansMedium());
        sleepOverlayTitle.setIncludeFontPadding(false);
        header.addView(sleepOverlayTitle);

        sleepOverlayStatus = new TextView(this);
        sleepOverlayStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        sleepOverlayStatus.setTypeface(AppleTvUi.sansRegular());
        sleepOverlayStatus.setIncludeFontPadding(false);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = dp(5);
        stLp.bottomMargin = dp(14);
        sleepOverlayCard.addView(sleepOverlayStatus, stLp);

        sleepOverlayStepper = new LinearLayout(this);
        sleepOverlayStepper.setId(View.generateViewId());
        sleepOverlayStepper.setOrientation(LinearLayout.HORIZONTAL);
        sleepOverlayStepper.setGravity(Gravity.CENTER_VERTICAL);
        sleepOverlayStepper.setMinimumHeight(dp(48));
        sleepOverlayStepper.setPaddingRelative(dp(14), dp(8), dp(14), dp(8));
        sleepOverlayStepper.setFocusable(true);
        sleepOverlayStepper.setClickable(true);
        sleepOverlayStepper.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        sleepOverlayCard.addView(sleepOverlayStepper, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        sleepOverlayLeftArr = new ImageView(this);
        sleepOverlayLeftArr.setImageResource(R.drawable.ic_chevron_left);
        sleepOverlayLeftArr.setScaleType(ImageView.ScaleType.FIT_CENTER);
        sleepOverlayLeftArr.setDuplicateParentStateEnabled(true);
        sleepOverlayStepper.addView(sleepOverlayLeftArr, new LinearLayout.LayoutParams(dp(16), dp(16)));

        sleepOverlayValue = new TextView(this);
        sleepOverlayValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        sleepOverlayValue.setTypeface(AppleTvUi.sansMedium());
        sleepOverlayValue.setGravity(Gravity.CENTER);
        sleepOverlayValue.setIncludeFontPadding(false);
        sleepOverlayValue.setSingleLine(true);
        sleepOverlayValue.setDuplicateParentStateEnabled(true);
        sleepOverlayStepper.addView(sleepOverlayValue, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        sleepOverlayRightArr = new ImageView(this);
        sleepOverlayRightArr.setImageResource(R.drawable.ic_chevron_right);
        sleepOverlayRightArr.setScaleType(ImageView.ScaleType.FIT_CENTER);
        sleepOverlayRightArr.setDuplicateParentStateEnabled(true);
        sleepOverlayStepper.addView(sleepOverlayRightArr, new LinearLayout.LayoutParams(dp(16), dp(16)));

        sleepOverlayStepper.setOnClickListener(v -> {
            UiFeedback.playClick(v);
            closeSleepTimerControl(true);
        });
        sleepOverlayStepper.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            boolean rtl = v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            if (keyCode == (rtl ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT)) {
                UiFeedback.playFocus(v.getContext());
                stepSleepTimer(-1);
                return true;
            }
            if (keyCode == (rtl ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT)) {
                UiFeedback.playFocus(v.getContext());
                stepSleepTimer(1);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                return true;
            }
            return false;
        });

        LinearLayout dotsRow = new LinearLayout(this);
        dotsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams drLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        drLp.topMargin = dp(12);
        sleepOverlayCard.addView(dotsRow, drLp);

        sleepOverlayDots = new View[SleepTimer.STEPS.length];
        for (int i = 0; i < SleepTimer.STEPS.length; i++) {
            View dot = new View(this);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(0, dp(4), 1f);
            if (i > 0) dLp.setMarginStart(dp(4));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(2));
            dot.setBackground(bg);
            dotsRow.addView(dot, dLp);
            sleepOverlayDots[i] = dot;
        }

        sleepOverlayHint = new TextView(this);
        sleepOverlayHint.setText(R.string.qs_sleep_adjust_hint);
        sleepOverlayHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        sleepOverlayHint.setTypeface(AppleTvUi.sansRegular());
        sleepOverlayHint.setMaxLines(2);
        sleepOverlayHint.setGravity(Gravity.CENTER);
        sleepOverlayHint.setIncludeFontPadding(false);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.topMargin = dp(12);
        sleepOverlayCard.addView(sleepOverlayHint, hLp);
    }

    private void themeSleepOverlay() {
        if (sleepOverlayCard == null) return;
        sleepOverlayScrim.setBackgroundColor(palette.light ? 0x55081827 : 0x77040E18);
        sleepOverlayCard.setBackground(AppleTvUi.dialogDrawable(this, palette));
        sleepOverlayHeaderIcon.setImageTintList(ColorStateList.valueOf(palette.accent));
        sleepOverlayHeaderIcon.setImageTintMode(PorterDuff.Mode.SRC_IN);
        sleepOverlayTitle.setTextColor(palette.textPrimary);
        sleepOverlayStatus.setTextColor(palette.textSecondary);
        sleepOverlayStepper.setBackground(AppleTvUi.rowDrawable(this, palette));
        sleepOverlayLeftArr.setImageTintList(AppleTvUi.rowValueColors(palette));
        sleepOverlayLeftArr.setImageTintMode(PorterDuff.Mode.SRC_IN);
        sleepOverlayValue.setTextColor(AppleTvUi.rowTitleColors(palette));
        sleepOverlayRightArr.setImageTintList(AppleTvUi.rowValueColors(palette));
        sleepOverlayRightArr.setImageTintMode(PorterDuff.Mode.SRC_IN);
        sleepOverlayHint.setTextColor(palette.textMuted);
        refreshSleepOverlayDots(SleepTimer.chosen(this));
    }

    private void stepSleepTimer(int delta) {
        int current = SleepTimer.chosen(this);
        int minutes = delta < 0 ? SleepTimer.prev(current) : SleepTimer.next(current);
        SleepTimer.set(this, minutes);
        showSleepTimer();
        refreshSleepOverlayUi();
    }

    private void refreshSleepOverlayUi() {
        if (sleepOverlayCard == null) return;
        int chosen = SleepTimer.chosen(this);
        int left = SleepTimer.minutesLeft(this);
        if (left > 0) {
            sleepOverlayValue.setText(getString(R.string.qs_sleep_min_fmt, left));
            sleepOverlayStatus.setText(getString(R.string.sleep_timer_left, left));
        } else {
            sleepOverlayValue.setText(R.string.opt_off);
            sleepOverlayStatus.setText(R.string.sleep_timer_off);
        }
        refreshSleepOverlayDots(chosen);
    }

    private void refreshSleepOverlayDots(int chosenMinutes) {
        if (sleepOverlayDots == null) return;
        int activeIdx = 0;
        for (int i = 0; i < SleepTimer.STEPS.length; i++) {
            if (SleepTimer.STEPS[i] == chosenMinutes) {
                activeIdx = i;
                break;
            }
        }
        for (int i = 0; i < sleepOverlayDots.length; i++) {
            View dot = sleepOverlayDots[i];
            if (dot != null && dot.getBackground() instanceof GradientDrawable) {
                boolean active = activeIdx > 0 && i <= activeIdx;
                ((GradientDrawable) dot.getBackground()).setColor(active ? palette.accent : palette.sliderTrack);
            }
        }
    }

    private void closeSleepTimerControl(boolean showChangeToast) {
        if (!sleepOverlayOpen || sleepTimerOverlay == null) return;
        sleepOverlayOpen = false;
        if (panel instanceof ViewGroup) {
            ((ViewGroup) panel).setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        }
        int finalMinutes = SleepTimer.chosen(this);
        if (showChangeToast && finalMinutes != sleepInitialMinutes) {
            String msg = finalMinutes == 0 ? getString(R.string.sleep_timer_off)
                    : getString(SleepTimer.helper() != null ? R.string.sleep_timer_set : R.string.sleep_timer_no_helper,
                            finalMinutes);
            if (sleepToast != null) sleepToast.cancel();
            sleepToast = Toast.makeText(this, msg,
                    finalMinutes != 0 && SleepTimer.helper() == null ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT);
            sleepToast.show();
        }
        showSleepTimer();
        Motion.animateModalClose(sleepOverlayScrim, sleepOverlayCard, animationsEnabled, reducedMotion,
                sleepOverlayAnimToken, () -> {
                    if (!sleepOverlayOpen && sleepTimerOverlay != null) {
                        sleepTimerOverlay.setVisibility(View.GONE);
                    }
                });
        restoreFocusByTileId(QuickSettingsPrefs.TILE_SLEEP_TIMER);
    }

    private void showSleepTimer() {
        TileViewHolder h = tileHolders.get(QuickSettingsPrefs.TILE_SLEEP_TIMER);
        if (h == null) return;
        int left = SleepTimer.minutesLeft(this);
        if (left > 0) {
            applyTileVisualState(h, getString(R.string.qs_sleep_min_fmt, left), AppleTvUi.QS_STATE_ACTIVE);
        } else {
            applyTileVisualState(h, getString(R.string.opt_off), AppleTvUi.QS_STATE_NORMAL);
        }
    }

    private void openNotifications() {
        Intent builtIn = new Intent(this, NotificationPanelActivity.class)
                .putExtra(NotificationPanelActivity.EXTRA_FROM_QUICK_SETTINGS, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        launchingChild = true;
        try {
            startActivity(builtIn);
            Motion.cancelDrawer(scrimBackdrop, panel, drawerAnimToken);
            finish();
            Motion.applyNoneTransition(this);
        } catch (ActivityNotFoundException | SecurityException e) {
            launchingChild = false;
        }
    }

    private void runRamBoost() {
        if (boostingRam) return;
        boostingRam = true;
        TileViewHolder holder = tileHolders.get(QuickSettingsPrefs.TILE_BOOST_RAM);
        if (holder != null) {
            applyTileVisualState(holder, getString(R.string.boost_ram_running), AppleTvUi.QS_STATE_ACTIVE);
        }
        final Context appCtx = getApplicationContext();
        LauncherExecutors.io().execute(() -> {
            MemoryBooster.BoostResult res = MemoryBooster.boost(appCtx);
            LauncherExecutors.main().post(() -> {
                boostingRam = false;
                if (isFinishing() || isDestroyed()) return;
                TileViewHolder target = tileHolders.get(QuickSettingsPrefs.TILE_BOOST_RAM);
                if (target != null) {
                    applyTileVisualState(target, getString(R.string.qs_boost_free_fmt, res.after.freeMb),
                            AppleTvUi.QS_STATE_NORMAL);
                }
                Toast.makeText(this, MemoryBooster.formatResultMessage(this, res), Toast.LENGTH_LONG).show();
            });
        });
    }

    private void refreshNotificationsBadge() {
        TileViewHolder holder = tileHolders.get(QuickSettingsPrefs.TILE_NOTIFICATIONS);
        if (holder == null) return;
        int count = GuardRevival.snapshot().size();
        if (count > 0) {
            applyTileVisualState(holder, String.valueOf(count), AppleTvUi.QS_STATE_ACTIVE);
        } else if (GuardRevival.isConnected()) {
            applyTileVisualState(holder, "0", AppleTvUi.QS_STATE_NORMAL);
        } else {
            applyTileVisualState(holder, getString(R.string.qs_unavailable), AppleTvUi.QS_STATE_UNAVAILABLE);
        }
    }

    private void refreshTileBadges() {
        refreshNotificationsBadge();

        final TileViewHolder wifiTarget = tileHolders.get(QuickSettingsPrefs.TILE_WIFI);
        final TileViewHolder btTarget = tileHolders.get(QuickSettingsPrefs.TILE_BLUETOOTH);
        final TileViewHolder ramTarget = !boostingRam ? tileHolders.get(QuickSettingsPrefs.TILE_BOOST_RAM) : null;
        if (wifiTarget == null && btTarget == null && ramTarget == null) return;

        final Context appCtx = getApplicationContext();
        LauncherExecutors.io().execute(() -> {
            final LiveStatus wifiStatus = wifiTarget != null ? readRealWifiStatus(appCtx) : null;
            final LiveStatus btStatus = btTarget != null ? readRealBluetoothStatus(appCtx) : null;
            String ramTextTmp = null;
            int ramStateTmp = AppleTvUi.QS_STATE_UNAVAILABLE;
            if (ramTarget != null) {
                MemoryBooster.Snapshot snap = MemoryBooster.readSnapshot(appCtx);
                boolean valid = snap != null && !(snap.usedMb == 0L && snap.totalMb == 1024L && snap.freeMb == 1024L);
                ramTextTmp = valid ? appCtx.getString(R.string.qs_boost_free_fmt, snap.freeMb)
                        : appCtx.getString(R.string.qs_unavailable);
                ramStateTmp = valid ? AppleTvUi.QS_STATE_NORMAL : AppleTvUi.QS_STATE_UNAVAILABLE;
            }
            final String ramText = ramTextTmp;
            final int ramState = ramStateTmp;
            LauncherExecutors.main().post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (wifiStatus != null && tileHolders.get(QuickSettingsPrefs.TILE_WIFI) == wifiTarget) {
                    applyTileVisualState(wifiTarget, wifiStatus.label, wifiStatus.visualState);
                }
                if (btStatus != null && tileHolders.get(QuickSettingsPrefs.TILE_BLUETOOTH) == btTarget) {
                    applyTileVisualState(btTarget, btStatus.label, btStatus.visualState);
                }
                if (ramText != null && !boostingRam && tileHolders.get(QuickSettingsPrefs.TILE_BOOST_RAM) == ramTarget) {
                    applyTileVisualState(ramTarget, ramText, ramState);
                }
            });
        });
    }

    private LiveStatus readRealWifiStatus(Context appCtx) {
        try {
            ConnectivityManager cm = appCtx.getSystemService(ConnectivityManager.class);
            if (cm != null) {
                Network net = cm.getActiveNetwork();
                NetworkCapabilities caps = net != null ? cm.getNetworkCapabilities(net) : null;
                if (caps != null) {
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                        return new LiveStatus(appCtx.getString(R.string.ethernet), AppleTvUi.QS_STATE_ACTIVE);
                    }
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                        return new LiveStatus(appCtx.getString(R.string.opt_on), AppleTvUi.QS_STATE_ACTIVE);
                    }
                }
            }
            WifiManager wm = appCtx.getSystemService(WifiManager.class);
            if (wm != null) {
                int ws = wm.getWifiState();
                if (ws == WifiManager.WIFI_STATE_ENABLED || ws == WifiManager.WIFI_STATE_ENABLING) {
                    return new LiveStatus(appCtx.getString(R.string.opt_on), AppleTvUi.QS_STATE_ACTIVE);
                }
                if (ws == WifiManager.WIFI_STATE_DISABLED || ws == WifiManager.WIFI_STATE_DISABLING) {
                    return new LiveStatus(appCtx.getString(R.string.opt_off), AppleTvUi.QS_STATE_NORMAL);
                }
            }
        } catch (Throwable ignored) {
        }
        return new LiveStatus(appCtx.getString(R.string.qs_unavailable), AppleTvUi.QS_STATE_UNAVAILABLE);
    }

    private LiveStatus readRealBluetoothStatus(Context appCtx) {
        try {
            BluetoothManager bm = appCtx.getSystemService(BluetoothManager.class);
            BluetoothAdapter adapter = bm != null ? bm.getAdapter() : null;
            if (adapter == null) {
                return new LiveStatus(appCtx.getString(R.string.qs_unavailable), AppleTvUi.QS_STATE_UNAVAILABLE);
            }
            int val = Settings.Global.getInt(appCtx.getContentResolver(), Settings.Global.BLUETOOTH_ON, -1);
            if (val == 1) {
                return new LiveStatus(appCtx.getString(R.string.opt_on), AppleTvUi.QS_STATE_ACTIVE);
            }
            if (val == 0) {
                return new LiveStatus(appCtx.getString(R.string.opt_off), AppleTvUi.QS_STATE_NORMAL);
            }
            return adapter.isEnabled()
                    ? new LiveStatus(appCtx.getString(R.string.opt_on), AppleTvUi.QS_STATE_ACTIVE)
                    : new LiveStatus(appCtx.getString(R.string.opt_off), AppleTvUi.QS_STATE_NORMAL);
        } catch (SecurityException ignored) {
        } catch (Throwable ignored) {
        }
        return new LiveStatus(appCtx.getString(R.string.qs_unavailable), AppleTvUi.QS_STATE_UNAVAILABLE);
    }

    private void renderMediaState(MediaNowPlaying.State st) {
        lastMediaState = st;
        if (quickMediaCard == null) return;
        boolean show = !editMode && cfg != null && cfg.showNowPlayingQuickSettings && st != null;
        boolean wasVisible = quickMediaCard.getVisibility() == View.VISIBLE;
        if (!show) {
            boolean hadFocus = quickMediaCard.hasFocus();
            setMediaCardVisible(false);
            if (wasVisible) {
                wireFocusOrder();
                if (hadFocus) restoreFocusByTileId(lastFocusedTileId);
            }
            return;
        }
        setMediaCardVisible(true);
        if (quickMediaTitle != null) quickMediaTitle.setText(st.title);
        if (quickMediaArtist != null) {
            quickMediaArtist.setText(st.artist);
            quickMediaArtist.setVisibility(st.artist.isEmpty() ? View.GONE : View.VISIBLE);
        }
        if (quickMediaPlayPause != null) {
            quickMediaPlayPause.setText(st.playing ? "\u23F8" : "\u25B6");
        }
        if (!wasVisible) {
            wireFocusOrder();
        }
    }

    private void openRearrange() {
        Intent reorderIntent = new Intent(this, MainActivity.class)
                .setAction(MainActivity.ACTION_REORDER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        launchingChild = true;
        try {
            startActivity(reorderIntent);
            finish();
            applyOpenTransition();
        } catch (Exception ignored) {
            launchingChild = false;
        }
    }

    private boolean launchSystemSettings(Intent intent, String returnTileId) {
        if (intent == null) return false;
        launchingChild = true;
        awaitingSettingsReturn = true;
        pendingReturnTileId = returnTileId;
        try {
            startActivity(intent);
            applyOpenTransition();
            if (panel != null) panel.setVisibility(View.INVISIBLE);
            if (scrimBackdrop != null) scrimBackdrop.setVisibility(View.INVISIBLE);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            launchingChild = false;
            awaitingSettingsReturn = false;
            pendingReturnTileId = null;
            if (panel != null) panel.setVisibility(View.VISIBLE);
            if (scrimBackdrop != null) scrimBackdrop.setVisibility(View.VISIBLE);
            return false;
        }
    }

    private boolean safeStart(Intent intent) {
        if (intent == null) return false;
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        launchingChild = true;
        try {
            startActivity(intent);
            finish();
            applyOpenTransition();
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            launchingChild = false;
            return false;
        }
    }

    private void animateTileAreaSwap() {
        if (!animationsEnabled || !Motion.animatorsEnabled() || quickTilesContainer == null) return;
        quickTilesContainer.animate().cancel();
        quickTilesContainer.setAlpha(0f);
        quickTilesContainer.setTranslationY(reducedMotion ? 0f : dp(8));
        quickTilesContainer.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(reducedMotion ? Motion.REDUCED_MS : Motion.CONTROL_ANIM_MS)
                .setInterpolator(Motion.EASE_OUT)
                .start();
    }

    private void applyOpenTransition() {
        boolean sysAnim = Motion.animatorsEnabled();
        if (animateTransitions && sysAnim) {
            overridePendingTransition(R.anim.app_open_enter, R.anim.app_open_exit);
        } else if (animationsEnabled && sysAnim) {
            overridePendingTransition(R.anim.screen_fade_in, R.anim.screen_fade_out);
        } else {
            overridePendingTransition(0, 0);
        }
    }

    private void applyCloseTransition() {
        Motion.applyNoneTransition(this);
    }

    private boolean isSettingsCloseKey(int kc) {
        if (kc == KeyEvent.KEYCODE_SETTINGS || kc == KeyEvent.KEYCODE_NOTIFICATION
                || kc == KeyEvent.KEYCODE_FOCUS) {
            return true;
        }
        for (int code : settingsKeycodes) {
            if (kc == code) return true;
        }
        return false;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK
                && event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
            if (sleepOverlayOpen) {
                closeSleepTimerControl(true);
                return true;
            }
            if (editMode) {
                exitEditMode();
                return true;
            }
            closeWithMorph();
            return true;
        }
        if (isSettingsCloseKey(event.getKeyCode())) {
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
                if (sleepOverlayOpen) closeSleepTimerControl(false);
                closeWithMorph();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (sleepOverlayOpen) {
            closeSleepTimerControl(true);
            return;
        }
        if (editMode) {
            exitEditMode();
            return;
        }
        closeWithMorph();
    }

    private void closeWithMorph() {
        if (closing || isFinishing()) return;
        closing = true;
        Motion.animateDrawerClose(scrimBackdrop, panel, animationsEnabled, reducedMotion,
                getResources().getDisplayMetrics().density, drawerAnimToken, () -> {
                    if (!isFinishing()) {
                        finish();
                        applyCloseTransition();
                    }
                });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (awaitingSettingsReturn) {
            awaitingSettingsReturn = false;
            launchingChild = false;
            pendingReturnTileId = null;
            if (panel != null) panel.setVisibility(View.VISIBLE);
            if (scrimBackdrop != null) scrimBackdrop.setVisibility(View.VISIBLE);
            cfg = Config.load(this);
            Motion.setAnimationScale(cfg.animationScale);
            ClockFormat.apply(getWindow().getDecorView(), cfg.clockFormat);
            applyThemeSurface();
            updateHeaderClock();
            renderTileArea(null);
            Motion.animateDrawerOpen(scrimBackdrop, panel, animationsEnabled, reducedMotion,
                    getResources().getDisplayMetrics().density, drawerAnimToken, false);
            quickTilesContainer.post(this::focusFirstControl);
            return;
        }
        if (closing && !isFinishing()) {
            closing = false;
            reopenedInFlight = true;
            Motion.animateDrawerOpen(scrimBackdrop, panel, animationsEnabled, reducedMotion,
                    getResources().getDisplayMetrics().density, drawerAnimToken, true);
            return;
        }
        closeWithMorph();
    }

    @Override
    protected void onStart() {
        super.onStart();
        GuardRevival.registerCallback(notifCallback);
        if (mediaNowPlaying != null && layoutMainPanel != null) {
            layoutMainPanel.post(() -> {
                if (!isFinishing() && !isDestroyed() && mediaNowPlaying != null) {
                    mediaNowPlaying.start();
                }
            });
        }
    }

    @Override
    protected void onStop() {
        GuardRevival.unregisterCallback(notifCallback);
        Motion.cancelDrawer(scrimBackdrop, panel, drawerAnimToken);
        if (mediaNowPlaying != null) mediaNowPlaying.stop();
        if (!awaitingSettingsReturn && !isFinishing()) {
            finish();
            if (!launchingChild) {
                applyCloseTransition();
            }
        }
        super.onStop();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        String focusedId = lastFocusedTileId;
        cfg = Config.load(this);
        applyThemeSurface();
        renderTileArea(null);
        quickTilesContainer.post(() -> restoreFocusByTileId(focusedId));
    }

    @Override
    protected void onResume() {
        super.onResume();
        launchingChild = false;
        if (firstResume) {
            firstResume = false;
            return;
        }
        if (awaitingSettingsReturn) {
            String returnTile = pendingReturnTileId;
            awaitingSettingsReturn = false;
            pendingReturnTileId = null;
            if (panel != null) panel.setVisibility(View.VISIBLE);
            if (scrimBackdrop != null) scrimBackdrop.setVisibility(View.VISIBLE);
            cfg = Config.load(this);
            animationsEnabled = cfg.animations;
            animateTransitions = cfg.animations && !cfg.reducedMotion;
            reducedMotion = cfg.reducedMotion;
            reduceTransparency = cfg.reduceTransparency;
            Motion.setAnimationScale(cfg.animationScale);
            ClockFormat.apply(getWindow().getDecorView(), cfg.clockFormat);
            applyThemeSurface();
            updateHeaderClock();
            showSleepTimer();
            refreshTileBadges();
            View target = returnTile != null
                    ? (tileHolders.get(returnTile) != null ? tileHolders.get(returnTile).root : null)
                    : btnAllSettings;
            if (target != null && target.isFocusable()) {
                target.post(target::requestFocus);
            } else {
                quickTilesContainer.post(() -> restoreFocusByTileId(lastFocusedTileId));
            }
            return;
        }
        if (reopenedInFlight) {
            reopenedInFlight = false;
            updateHeaderClock();
            showSleepTimer();
            refreshTileBadges();
            return;
        }
        cfg = Config.load(this);
        animationsEnabled = cfg.animations;
        animateTransitions = cfg.animations && !cfg.reducedMotion;
        reducedMotion = cfg.reducedMotion;
        reduceTransparency = cfg.reduceTransparency;
        Motion.setAnimationScale(cfg.animationScale);
        ClockFormat.apply(getWindow().getDecorView(), cfg.clockFormat);
        applyThemeSurface();
        updateHeaderClock();
        if (!editMode) {
            String focused = lastFocusedTileId;
            renderTileArea(null);
            quickTilesContainer.post(() -> restoreFocusByTileId(focused));
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        View quickClock = findViewById(R.id.quickClock);
        if (quickClock instanceof LiveClockView) {
            ((LiveClockView) quickClock).stopTicking();
        }
    }

    @Override
    protected void onDestroy() {
        GuardRevival.unregisterCallback(notifCallback);
        Motion.cancelDrawer(scrimBackdrop, panel, drawerAnimToken);
        if (sleepTimerOverlay != null && sleepOverlayScrim != null && sleepOverlayCard != null) {
            sleepOverlayScrim.animate().cancel();
            sleepOverlayCard.animate().cancel();
        }
        if (layoutMainPanel != null) {
            layoutMainPanel.animate().cancel();
        }
        super.onDestroy();
    }
}
