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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Native Blue floating right-side Quick Settings panel matching the Haier Native Blue mockup.
 * Renders a single-column list of slate-blue rectangular rows with outline icons, real-time
 * connectivity / memory / notification states, paired-arrow Sleep Timer selector, and a clearly
 * separated Edit Controls | All settings footer.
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
    private boolean editMode;
    private boolean closing;
    private boolean reopenedInFlight;
    private final int[] drawerAnimToken = {0};
    private boolean firstResume = true;

    private MediaNowPlaying mediaNowPlaying;
    private View quickMediaCard;
    private View quickMediaOpen;
    private TextView quickMediaTitle, quickMediaArtist, quickMediaPlayPause, quickMediaNext;
    private TextView wifiValueView, bluetoothValueView, sleepTimerValueView, notificationsValueView, boostRamValueView;
    private final List<View> renderedRows = new ArrayList<>();
    private volatile boolean boostingRam;
    private Toast sleepToast;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        cfg = Config.load(this);
        animationsEnabled = cfg.animations;
        animateTransitions = cfg.animations && !cfg.reducedMotion;
        reducedMotion = cfg.reducedMotion;
        reduceTransparency = cfg.reduceTransparency;
        settingsKeycodes = cfg.settingsKeycodes;
        Motion.applyNoneTransition(this);

        setContentView(R.layout.activity_quick_settings);
        ClockFormat.apply(getWindow().getDecorView(), cfg.clockFormat);

        layoutMainPanel = findViewById(R.id.layoutMainPanel);
        panel = findViewById(R.id.panel);
        scrimBackdrop = findViewById(R.id.scrimBackdrop);
        quickScroll = findViewById(R.id.quickScroll);
        quickTilesContainer = findViewById(R.id.quickTilesContainer);
        if (quickTilesContainer != null) quickTilesContainer.forceHasOverlappingRendering(false);
        if (quickScroll != null && quickTilesContainer != null) {
            int maxScrollH = Math.max(dp(180), getResources().getDisplayMetrics().heightPixels - dp(156));
            ViewGroup scrollParent = (ViewGroup) quickScroll.getParent();
            int idx = scrollParent.indexOfChild(quickScroll);
            ViewGroup.LayoutParams sLp = quickScroll.getLayoutParams();
            quickScroll.removeView(quickTilesContainer);
            scrollParent.removeViewAt(idx);
            AppleTvUi.MaxHeightScrollView bounded = new AppleTvUi.MaxHeightScrollView(this, maxScrollH);
            bounded.setId(R.id.quickScroll);
            bounded.setVerticalScrollBarEnabled(false);
            bounded.setVerticalFadingEdgeEnabled(true);
            bounded.setFadingEdgeLength(dp(16));
            bounded.setOverScrollMode(View.OVER_SCROLL_NEVER);
            bounded.setClipChildren(true);
            bounded.setClipToPadding(true);
            bounded.addView(quickTilesContainer);
            scrollParent.addView(bounded, idx, sLp);
            quickScroll = bounded;
        }
        btnAllSettings = findViewById(R.id.btnAllSettings);
        btnAllSettingsIcon = findViewById(R.id.btnAllSettingsIcon);
        btnAllSettingsLabel = findViewById(R.id.btnAllSettingsLabel);
        btnEditControls = findViewById(R.id.btnEditControls);
        btnEditControlsIcon = findViewById(R.id.btnEditControlsIcon);
        btnEditControlsLabel = findViewById(R.id.btnEditControlsLabel);

        View scrim = findViewById(R.id.scrim);
        scrim.setOnClickListener(v -> closeWithMorph());

        applyThemeSurface();
        updateHeaderClock();

        // Always reachable All Settings: opens Android TV System Settings (long-press for Launcher Settings)
        btnAllSettings.setOnClickListener(v -> {
            UiFeedback.playClick(v);
            safeStart(SystemSettings.intent(this, Settings.ACTION_SETTINGS));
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
            editMode = !editMode;
            renderTileArea(null);
            animateTileAreaSwap();
            if (!editMode) quickTilesContainer.post(this::focusFirstControl);
        });
        AppleTvUi.attachRowFocus(btnEditControls, animateTransitions, reducedMotion,
                Motion.ROW_FOCUS_SCALE, Motion.ROW_FOCUS_MS, null);

        setupMediaCard();
        renderTileArea(null);
        Motion.animateDrawerOpen(scrimBackdrop, panel, animationsEnabled, reducedMotion,
                getResources().getDisplayMetrics().density, drawerAnimToken, false);
        quickTilesContainer.post(this::focusFirstControl);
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
        TextView quickTitle = findViewById(R.id.quickTitle);
        if (quickTitle != null) quickTitle.setTextColor(palette.textPrimary);
        TextView quickContext = findViewById(R.id.quickContext);
        if (quickContext != null) quickContext.setTextColor(palette.textSecondary);
        TextView sep1 = findViewById(R.id.quickSubSep1);
        if (sep1 != null) sep1.setTextColor(palette.textMuted);
        TextView sep2 = findViewById(R.id.quickSubSep2);
        if (sep2 != null) sep2.setTextColor(palette.textMuted);
        TextView quickDate = findViewById(R.id.quickDate);
        if (quickDate != null) quickDate.setTextColor(palette.textSecondary);
        TextView quickClock = findViewById(R.id.quickClock);
        if (quickClock != null) quickClock.setTextColor(palette.textSecondary);
        TextView quickAmPm = findViewById(R.id.quickAmPm);
        if (quickAmPm != null) quickAmPm.setTextColor(palette.textSecondary);

        View footerDiv = findViewById(R.id.quickFooterDivider);
        if (footerDiv != null) footerDiv.setBackgroundColor(palette.dividerColor);
        View footerVertDiv = findViewById(R.id.quickFooterVertDivider);
        if (footerVertDiv != null) footerVertDiv.setBackgroundColor(palette.dividerColor);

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
            btnAllSettings.setBackground(AppleTvUi.footerActionDrawable(this, palette));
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
    }

    private void setupMediaCard() {
        quickMediaCard = findViewById(R.id.quickMediaCard);
        quickMediaOpen = findViewById(R.id.quickMediaOpen);
        quickMediaTitle = findViewById(R.id.quickMediaTitle);
        quickMediaArtist = findViewById(R.id.quickMediaArtist);
        quickMediaPlayPause = findViewById(R.id.quickMediaPlayPause);
        quickMediaNext = findViewById(R.id.quickMediaNext);

        if (quickMediaCard != null) {
            quickMediaCard.setBackground(AppleTvUi.tileDrawable(this, palette));
        }
        if (quickMediaOpen != null) {
            quickMediaOpen.setBackground(AppleTvUi.popupRowDrawable(this, palette));
            AppleTvUi.attachRowFocus(quickMediaOpen, animateTransitions, reducedMotion, null);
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

        if (!cfg.showNowPlayingQuickSettings) {
            if (quickMediaCard != null) quickMediaCard.setVisibility(View.GONE);
            mediaNowPlaying = null;
            return;
        }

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

    private void renderTileArea(String restoreKey) {
        quickTilesContainer.removeAllViews();
        renderedRows.clear();
        wifiValueView = null;
        bluetoothValueView = null;
        sleepTimerValueView = null;
        notificationsValueView = null;
        boostRamValueView = null;

        if (btnEditControlsLabel != null) {
            btnEditControlsLabel.setText(editMode ? R.string.qs_done : R.string.qs_edit_controls);
        }
        if (btnEditControlsIcon != null) {
            btnEditControlsIcon.setImageResource(editMode ? R.drawable.ic_check : R.drawable.ic_edit);
        }

        if (editMode) {
            renderEditControlsList(restoreKey);
        } else {
            renderQuickTilesList();
        }
        wireFocusOrder();
    }

    private void renderQuickTilesList() {
        Set<String> hidden = QuickSettingsPrefs.loadHiddenTiles(this);
        List<String> visible = new ArrayList<>();
        for (String id : QuickSettingsPrefs.ALL_TILES) {
            if (QuickSettingsPrefs.isTileVisible(hidden, id)) {
                visible.add(id);
            }
        }

        if (visible.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(R.string.qs_all_hidden_hint);
            empty.setTextColor(palette.textSecondary);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(12), dp(28), dp(12), dp(28));
            quickTilesContainer.addView(empty);
            return;
        }

        for (int i = 0; i < visible.size(); i++) {
            String tileId = visible.get(i);
            View row = buildQuickRow(tileId, i == visible.size() - 1);
            quickTilesContainer.addView(row);
            renderedRows.add(row);
        }
        showSleepTimer();
        refreshTileBadges();
    }

    private View buildQuickRow(String id, boolean isLast) {
        LinearLayout row = new LinearLayout(this);
        row.setId(viewIdForTile(id));
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(34));
        row.setPaddingRelative(dp(14), dp(6), dp(14), dp(6));
        row.setBackground(AppleTvUi.rowDrawable(this, palette));
        row.setFocusable(true);
        row.setClickable(true);
        row.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = isLast ? 0 : dp(4);
        row.setLayoutParams(lp);

        ImageView icon = new ImageView(this);
        icon.setImageResource(tileIconRes(id));
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setImageTintList(AppleTvUi.tileIconColors(palette));
        icon.setImageTintMode(PorterDuff.Mode.SRC_IN);
        icon.setDuplicateParentStateEnabled(true);
        row.addView(icon, new LinearLayout.LayoutParams(dp(19), dp(19)));

        TextView label = new TextView(this);
        label.setText(tileLabelRes(id));
        label.setTextColor(AppleTvUi.rowTitleColors(palette));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        label.setTypeface(AppleTvUi.sansMedium());
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        llp.setMarginStart(dp(12));
        row.addView(label, llp);

        switch (id) {
            case QuickSettingsPrefs.TILE_SCREENSAVER:
                addTrailingChevron(row);
                row.setOnClickListener(v -> openScreensaver());
                break;
            case QuickSettingsPrefs.TILE_INPUTS:
                addTrailingChevron(row);
                row.setOnClickListener(v -> openInputs());
                break;
            case QuickSettingsPrefs.TILE_DISPLAY:
                addTrailingChevron(row);
                row.setOnClickListener(v -> openDisplay());
                break;
            case QuickSettingsPrefs.TILE_SOUND:
                addTrailingChevron(row);
                row.setOnClickListener(v -> openSound());
                break;
            case QuickSettingsPrefs.TILE_WIFI:
                wifiValueView = addTrailingValue(row, "");
                row.setOnClickListener(v -> openWifi());
                break;
            case QuickSettingsPrefs.TILE_BLUETOOTH:
                bluetoothValueView = addTrailingValue(row, "");
                row.setOnClickListener(v -> openBluetooth());
                break;
            case QuickSettingsPrefs.TILE_SLEEP_TIMER:
                addSleepTimerTrailing(row);
                row.setOnClickListener(v -> openSleepTimer(1));
                row.setOnKeyListener((v, keyCode, event) -> {
                    boolean rtl = v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        if (keyCode == (rtl ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT)) {
                            UiFeedback.playFocus(v.getContext());
                            openSleepTimer(-1);
                            return true;
                        }
                        if (keyCode == (rtl ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT)) {
                            UiFeedback.playFocus(v.getContext());
                            openSleepTimer(1);
                            return true;
                        }
                    }
                    return false;
                });
                break;
            case QuickSettingsPrefs.TILE_REARRANGE:
                row.setOnClickListener(v -> openRearrange());
                break;
            case QuickSettingsPrefs.TILE_NOTIFICATIONS:
                notificationsValueView = addTrailingValue(row, "");
                row.setOnClickListener(v -> openNotifications());
                break;
            case QuickSettingsPrefs.TILE_BOOST_RAM:
                boostRamValueView = addTrailingValue(row, "");
                row.setOnClickListener(v -> runRamBoost());
                row.setOnLongClickListener(v -> {
                    RamManagerDialog.show(this, this::refreshTileBadges);
                    return true;
                });
                break;
        }
        AppleTvUi.attachRowFocus(row, animateTransitions, reducedMotion,
                Motion.QS_ROW_FOCUS_SCALE, Motion.QS_ROW_FOCUS_MS, null);
        return row;
    }

    private void addTrailingChevron(LinearLayout row) {
        ImageView chevron = new ImageView(this);
        chevron.setImageResource(R.drawable.ic_chevron_right);
        chevron.setScaleType(ImageView.ScaleType.FIT_CENTER);
        chevron.setImageTintList(AppleTvUi.rowValueColors(palette));
        chevron.setImageTintMode(PorterDuff.Mode.SRC_IN);
        chevron.setDuplicateParentStateEnabled(true);
        chevron.setScaleX(row.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? -1f : 1f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(14), dp(14));
        lp.setMarginStart(dp(8));
        row.addView(chevron, lp);
    }

    private TextView addTrailingValue(LinearLayout row, String initialText) {
        TextView tv = new TextView(this);
        tv.setText(initialText);
        tv.setTextColor(AppleTvUi.rowValueColors(palette));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tv.setTypeface(AppleTvUi.sansRegular());
        tv.setSingleLine(true);
        tv.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(10));
        row.addView(tv, lp);
        return tv;
    }

    private void addSleepTimerTrailing(LinearLayout row) {
        ImageView leftArr = new ImageView(this);
        leftArr.setImageResource(R.drawable.ic_chevron_left);
        leftArr.setScaleType(ImageView.ScaleType.FIT_CENTER);
        leftArr.setImageTintList(AppleTvUi.rowValueColors(palette));
        leftArr.setImageTintMode(PorterDuff.Mode.SRC_IN);
        leftArr.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(dp(14), dp(14));
        lLp.setMarginStart(dp(8));
        lLp.setMarginEnd(dp(6));
        row.addView(leftArr, lLp);

        sleepTimerValueView = new TextView(this);
        sleepTimerValueView.setTextColor(AppleTvUi.rowValueColors(palette));
        sleepTimerValueView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        sleepTimerValueView.setTypeface(AppleTvUi.sansRegular());
        sleepTimerValueView.setGravity(Gravity.CENTER);
        sleepTimerValueView.setMinWidth(dp(44));
        sleepTimerValueView.setSingleLine(true);
        sleepTimerValueView.setDuplicateParentStateEnabled(true);
        row.addView(sleepTimerValueView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ImageView rightArr = new ImageView(this);
        rightArr.setImageResource(R.drawable.ic_chevron_right);
        rightArr.setScaleType(ImageView.ScaleType.FIT_CENTER);
        rightArr.setImageTintList(AppleTvUi.rowValueColors(palette));
        rightArr.setImageTintMode(PorterDuff.Mode.SRC_IN);
        rightArr.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(dp(14), dp(14));
        rLp.setMarginStart(dp(6));
        row.addView(rightArr, rLp);
    }

    private void renderEditControlsList(String restoreKey) {
        Set<String> hidden = QuickSettingsPrefs.loadHiddenTiles(this);
        View focusTarget = null;
        int total = QuickSettingsPrefs.ALL_TILES.size();
        for (int i = 0; i < total; i++) {
            final String tileId = QuickSettingsPrefs.ALL_TILES.get(i);
            final boolean[] visible = {QuickSettingsPrefs.isTileVisible(hidden, tileId)};

            LinearLayout row = new LinearLayout(this);
            row.setId(View.generateViewId());
            row.setTag(tileId);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(34));
            row.setPaddingRelative(dp(14), dp(6), dp(14), dp(6));
            row.setFocusable(true);
            row.setClickable(true);
            row.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = (i == total - 1) ? 0 : dp(4);
            row.setLayoutParams(lp);

            ImageView icon = new ImageView(this);
            icon.setImageResource(tileIconRes(tileId));
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            icon.setImageTintList(AppleTvUi.tileIconColors(palette));
            icon.setImageTintMode(PorterDuff.Mode.SRC_IN);
            icon.setDuplicateParentStateEnabled(true);
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dp(19), dp(19));
            iLp.setMarginEnd(dp(12));
            row.addView(icon, iLp);

            TextView title = new TextView(this);
            title.setText(tileLabelRes(tileId));
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            title.setTypeface(AppleTvUi.sansMedium());
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setDuplicateParentStateEnabled(true);
            row.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            View toggle = AppleTvUi.buildSwitchWidget(this, palette, visible[0]);
            row.addView(toggle);

            AppleTvUi.applyRowVisual(this, row, title, null, null, palette);
            AppleTvUi.attachRowFocus(row, animateTransitions, reducedMotion,
                    Motion.QS_ROW_FOCUS_SCALE, Motion.QS_ROW_FOCUS_MS, null);
            row.setOnClickListener(v -> {
                UiFeedback.playClick(v);
                visible[0] = !visible[0];
                QuickSettingsPrefs.setTileVisible(this, tileId, visible[0]);
                AppleTvUi.updateSwitchWidget(toggle, palette, visible[0], animateTransitions);
            });

            quickTilesContainer.addView(row);
            renderedRows.add(row);
            if (tileId.equals(restoreKey) || (restoreKey == null && focusTarget == null)) {
                focusTarget = row;
            }
        }
        if (focusTarget != null) {
            final View ft = focusTarget;
            quickTilesContainer.post(ft::requestFocus);
        }
    }

    private void wireFocusOrder() {
        int n = renderedRows.size();
        for (int i = 0; i < n; i++) {
            View row = renderedRows.get(i);
            int id = row.getId();
            if (!QuickSettingsPrefs.TILE_SLEEP_TIMER.equals(tileIdForViewId(id))) {
                row.setNextFocusLeftId(id);
                row.setNextFocusRightId(id);
            }
            row.setNextFocusUpId(i > 0 ? renderedRows.get(i - 1).getId() : id);
            row.setNextFocusDownId(i + 1 < n ? renderedRows.get(i + 1).getId() : R.id.btnEditControls);
        }
        if (btnEditControls != null && btnAllSettings != null) {
            int lastRowId = n > 0 ? renderedRows.get(n - 1).getId() : R.id.btnEditControls;
            btnEditControls.setNextFocusUpId(lastRowId);
            btnEditControls.setNextFocusDownId(R.id.btnEditControls);
            btnEditControls.setNextFocusLeftId(R.id.btnEditControls);
            btnEditControls.setNextFocusRightId(R.id.btnAllSettings);

            btnAllSettings.setNextFocusUpId(lastRowId);
            btnAllSettings.setNextFocusDownId(R.id.btnAllSettings);
            btnAllSettings.setNextFocusLeftId(R.id.btnEditControls);
            btnAllSettings.setNextFocusRightId(R.id.btnAllSettings);
        }
    }

    private static String tileIdForViewId(int viewId) {
        if (viewId == R.id.tileSleepTimer) return QuickSettingsPrefs.TILE_SLEEP_TIMER;
        return "";
    }

    private void focusFirstControl() {
        if (!renderedRows.isEmpty() && renderedRows.get(0).isFocusable()) {
            renderedRows.get(0).requestFocus();
            return;
        }
        if (btnEditControls != null) btnEditControls.requestFocus();
        else if (btnAllSettings != null) btnAllSettings.requestFocus();
    }

    private int dp(int dp) {
        return AppleTvUi.dp(this, dp);
    }

    private static int viewIdForTile(String id) {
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
        if (safeStart(inputsIntent)) return;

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
        if (safeStart(SystemSettings.displayIntent(this))) return;
        safeStart(SystemSettings.intent(this, Settings.ACTION_SETTINGS));
    }

    private void openSound() {
        Intent soundIntent = new Intent("com.android.tv.action.VIEW_SOUND_SETTINGS");
        if (safeStart(soundIntent)) return;
        if (safeStart(SystemSettings.intent(this, Settings.ACTION_SOUND_SETTINGS))) return;
        safeStart(SystemSettings.intent(this, Settings.ACTION_SETTINGS));
    }

    private void openWifi() {
        if (safeStart(SystemSettings.intent(this, Settings.ACTION_WIFI_SETTINGS))) return;
        safeStart(SystemSettings.intent(this, Settings.ACTION_WIRELESS_SETTINGS));
    }

    private void openBluetooth() {
        Intent sliceIntent = new Intent("android.settings.SLICE_SETTINGS")
                .addCategory(Intent.CATEGORY_DEFAULT)
                .putExtra("slice_uri", "content://com.android.tv.settings.accessories.sliceprovider/general");
        if (safeStart(sliceIntent)) return;

        Intent addAccessory = new Intent()
                .setClassName("com.android.tv.settings", "com.android.tv.settings.accessories.AddAccessoryActivity");
        if (safeStart(addAccessory)) return;

        Intent pairer = new Intent("com.google.android.tv.googletvremotepairer.action.BLUETOOTH_PAIRING");
        if (safeStart(pairer)) return;

        safeStart(SystemSettings.intent(this, Settings.ACTION_SETTINGS));
    }

    private void openSleepTimer(int delta) {
        int current = SleepTimer.chosen(this);
        int minutes = delta < 0 ? SleepTimer.prev(current) : SleepTimer.next(current);
        SleepTimer.set(this, minutes);
        showSleepTimer();
        String msg = minutes == 0 ? getString(R.string.sleep_timer_off)
                : getString(SleepTimer.helper() != null ? R.string.sleep_timer_set : R.string.sleep_timer_no_helper, minutes);
        if (sleepToast != null) sleepToast.cancel();
        sleepToast = Toast.makeText(this, msg, minutes != 0 && SleepTimer.helper() == null ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT);
        sleepToast.show();
    }

    private void showSleepTimer() {
        if (sleepTimerValueView == null) return;
        int left = SleepTimer.minutesLeft(this);
        sleepTimerValueView.setText(left == 0
                ? getString(R.string.opt_off)
                : getString(R.string.qs_sleep_min_fmt, left));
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
        if (boostRamValueView != null) {
            boostRamValueView.setText(R.string.boost_ram_running);
        }
        LauncherExecutors.io().execute(() -> {
            MemoryBooster.BoostResult res = MemoryBooster.boost(this);
            LauncherExecutors.main().post(() -> {
                boostingRam = false;
                if (isFinishing() || isDestroyed()) return;
                if (boostRamValueView != null) {
                    boostRamValueView.setText(getString(R.string.qs_boost_free_fmt, res.after.freeMb));
                }
                Toast.makeText(this, MemoryBooster.formatResultMessage(this, res), Toast.LENGTH_LONG).show();
            });
        });
    }

    private void refreshTileBadges() {
        if (notificationsValueView != null) {
            int count = GuardRevival.snapshot().size();
            notificationsValueView.setText(count > 0 ? String.valueOf(count)
                    : (GuardRevival.isConnected() ? "0" : ""));
        }
        if (wifiValueView != null) {
            final TextView wifiTarget = wifiValueView;
            LauncherExecutors.io().execute(() -> {
                String label = readRealWifiState();
                LauncherExecutors.main().post(() -> {
                    if (!isFinishing() && !isDestroyed() && wifiValueView == wifiTarget) {
                        wifiTarget.setText(label);
                    }
                });
            });
        }
        if (bluetoothValueView != null) {
            final TextView btTarget = bluetoothValueView;
            LauncherExecutors.io().execute(() -> {
                String label = readRealBluetoothState();
                LauncherExecutors.main().post(() -> {
                    if (!isFinishing() && !isDestroyed() && bluetoothValueView == btTarget) {
                        btTarget.setText(label);
                    }
                });
            });
        }
        if (boostRamValueView != null) {
            final TextView target = boostRamValueView;
            LauncherExecutors.io().execute(() -> {
                MemoryBooster.Snapshot snap = MemoryBooster.readSnapshot(this);
                LauncherExecutors.main().post(() -> {
                    if (!isFinishing() && !isDestroyed() && boostRamValueView == target) {
                        target.setText(getString(R.string.qs_boost_free_fmt, snap.freeMb));
                    }
                });
            });
        }
    }

    private String readRealWifiState() {
        try {
            ConnectivityManager cm = getApplicationContext().getSystemService(ConnectivityManager.class);
            if (cm != null) {
                Network net = cm.getActiveNetwork();
                NetworkCapabilities caps = net != null ? cm.getNetworkCapabilities(net) : null;
                if (caps != null) {
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                        return getString(R.string.ethernet);
                    }
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                        return getString(R.string.opt_on);
                    }
                }
            }
            WifiManager wm = getApplicationContext().getSystemService(WifiManager.class);
            if (wm != null) {
                return wm.isWifiEnabled() ? getString(R.string.opt_on) : getString(R.string.opt_off);
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private String readRealBluetoothState() {
        try {
            int val = Settings.Global.getInt(getContentResolver(), Settings.Global.BLUETOOTH_ON, -1);
            if (val == 1) return getString(R.string.opt_on);
            if (val == 0) return getString(R.string.opt_off);
            BluetoothManager bm = getApplicationContext().getSystemService(BluetoothManager.class);
            BluetoothAdapter adapter = bm != null ? bm.getAdapter() : null;
            if (adapter != null) {
                return adapter.isEnabled() ? getString(R.string.opt_on) : getString(R.string.opt_off);
            }
        } catch (SecurityException ignored) {
        } catch (Throwable ignored) {
        }
        return "";
    }

    private void renderMediaState(MediaNowPlaying.State st) {
        if (quickMediaCard == null) return;
        boolean show = cfg != null && cfg.showNowPlayingQuickSettings && st != null;
        if (quickScroll instanceof AppleTvUi.MaxHeightScrollView) {
            int maxScrollH = Math.max(dp(180), getResources().getDisplayMetrics().heightPixels - dp(show ? 212 : 156));
            ((AppleTvUi.MaxHeightScrollView) quickScroll).setMaxHeightPx(maxScrollH);
        }
        if (!show) {
            quickMediaCard.setVisibility(View.GONE);
            return;
        }
        quickMediaCard.setVisibility(View.VISIBLE);
        if (quickMediaTitle != null) quickMediaTitle.setText(st.title);
        if (quickMediaArtist != null) {
            quickMediaArtist.setText(st.artist);
            quickMediaArtist.setVisibility(st.artist.isEmpty() ? View.GONE : View.VISIBLE);
        }
        if (quickMediaPlayPause != null) {
            quickMediaPlayPause.setText(st.playing ? "\u23F8" : "\u25B6");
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
            if (editMode) {
                editMode = false;
                renderTileArea(null);
                animateTileAreaSwap();
                focusFirstControl();
                return true;
            }
            closeWithMorph();
            return true;
        }
        if (isSettingsCloseKey(event.getKeyCode())) {
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
                closeWithMorph();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (editMode) {
            editMode = false;
            renderTileArea(null);
            animateTileAreaSwap();
            focusFirstControl();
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
        Motion.cancelDrawer(scrimBackdrop, panel, drawerAnimToken);
        if (mediaNowPlaying != null) mediaNowPlaying.stop();
        if (!isFinishing()) {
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
        cfg = Config.load(this);
        applyThemeSurface();
        renderTileArea(null);
    }

    @Override
    protected void onResume() {
        super.onResume();
        launchingChild = false;
        if (firstResume) {
            firstResume = false;
            return;
        }
        if (reopenedInFlight) {
            reopenedInFlight = false;
            updateHeaderClock();
            return;
        }
        cfg = Config.load(this);
        animationsEnabled = cfg.animations;
        animateTransitions = cfg.animations && !cfg.reducedMotion;
        reducedMotion = cfg.reducedMotion;
        reduceTransparency = cfg.reduceTransparency;
        applyThemeSurface();
        updateHeaderClock();
        if (!editMode) renderTileArea(null);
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
        Motion.cancelDrawer(scrimBackdrop, panel, drawerAnimToken);
        if (layoutMainPanel != null) {
            layoutMainPanel.animate().cancel();
        }
        super.onDestroy();
    }
}
