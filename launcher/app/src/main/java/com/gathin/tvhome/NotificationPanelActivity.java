package com.gathin.tvhome;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.text.DateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Built-in translucent Google TV–styled Notification Center panel matching Quick Settings.
 * Reads notifications cached locally by {@link GuardRevival}.
 */
public final class NotificationPanelActivity extends Activity implements GuardRevival.Callback {

    static final String EXTRA_FROM_QUICK_SETTINGS = "from_quick_settings";

    private boolean animationsEnabled;
    private boolean reducedMotion;
    private boolean animateTransitions;
    private boolean reduceTransparency;
    private TvOsTheme.Palette palette = TvOsTheme.DARK_GLASS;
    private boolean closing;
    private final int[] drawerAnimToken = {0};
    private View scrimBackdrop;
    private FrameLayout panel;
    private ScrollView scrollView;
    private LinearLayout listLayout;
    private LinearLayout emptyView;
    private LinearLayout accessOffView;
    private TextView clearAllBtn;
    private View grantAccessCard;

    private PackageManager pm;
    private float density;
    private static final android.util.LruCache<String, Drawable> ICON_CACHE = new android.util.LruCache<>(32);
    private static final Map<String, CharSequence> LABEL_CACHE = new HashMap<>(32);
    private static Typeface sansLightCache;

    static void clearCache() {
        synchronized (ICON_CACHE) {
            ICON_CACHE.evictAll();
        }
        synchronized (LABEL_CACHE) {
            LABEL_CACHE.clear();
        }
    }

    private static Typeface sansLight() {
        if (sansLightCache == null) sansLightCache = Typeface.create("sans-serif-light", Typeface.NORMAL);
        return sansLightCache;
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Config cfg = Config.load(this);
        animationsEnabled = cfg.animations;
        reducedMotion = cfg.reducedMotion;
        animateTransitions = cfg.animations && !cfg.reducedMotion;
        reduceTransparency = cfg.reduceTransparency;
        palette = TvOsTheme.resolve(this, cfg);
        AppleTvUi.invalidatePaletteCaches();
        Motion.applyNoneTransition(this);
        density = getResources().getDisplayMetrics().density;
        pm = getPackageManager();

        FrameLayout scrim = new FrameLayout(this);
        scrim.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        scrim.setClipChildren(false);
        scrim.setClipToPadding(false);
        scrim.setOnClickListener(v -> closeWithMorph());
        scrim.setFocusable(false);

        scrimBackdrop = new View(this);
        scrimBackdrop.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        scrimBackdrop.setBackgroundColor(palette.scrimColor);
        scrimBackdrop.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        scrim.addView(scrimBackdrop);

        panel = new FrameLayout(this);
        FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams(
                dp(326), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END | Gravity.CENTER_VERTICAL);
        panelLp.topMargin = dp(18);
        panelLp.bottomMargin = dp(18);
        panelLp.setMarginEnd(dp(24));
        panel.setLayoutParams(panelLp);
        panel.setBackground(AppleTvUi.panelDrawable(this, palette));
        panel.setPaddingRelative(dp(14), dp(16), dp(14), dp(14));
        panel.setClipChildren(true);
        panel.setClipToPadding(true);
        panel.setElevation(dp(6));
        panel.setOnClickListener(v -> {});
        panel.setFocusable(false);
        scrim.addView(panel);

        LinearLayout content = new LinearLayout(this);
        content.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        content.setOrientation(LinearLayout.VERTICAL);
        content.setClipChildren(true);
        content.setClipToPadding(true);
        panel.addView(content);

        content.addView(buildHeader());

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(1, dp(10)));
        content.addView(spacer);

        // Center body area holding Access Off / Empty / List states
        FrameLayout body = new FrameLayout(this);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        body.setLayoutParams(bodyLp);
        body.setClipChildren(true);
        body.setClipToPadding(true);
        content.addView(body);

        accessOffView = buildAccessOffView();
        body.addView(accessOffView);

        emptyView = buildEmptyView();
        body.addView(emptyView);

        scrollView = new ScrollView(this);
        scrollView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        scrollView.setVerticalScrollBarEnabled(false);
        scrollView.setVerticalFadingEdgeEnabled(true);
        scrollView.setFadingEdgeLength(dp(18));
        scrollView.setClipChildren(true);
        scrollView.setClipToPadding(true);

        listLayout = new LinearLayout(this);
        listLayout.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        listLayout.setOrientation(LinearLayout.VERTICAL);
        listLayout.setClipChildren(false);
        listLayout.setClipToPadding(false);
        listLayout.setPadding(dp(6), dp(4), dp(6), dp(6));
        scrollView.addView(listLayout);
        body.addView(scrollView);

        content.addView(buildFooter());

        setContentView(scrim);
        boolean fromQuickSettings = getIntent() != null
                && getIntent().getBooleanExtra(EXTRA_FROM_QUICK_SETTINGS, false);
        if (fromQuickSettings) {
            Motion.animateDrawerSwapIn(scrimBackdrop, panel, animationsEnabled, reducedMotion, density, drawerAnimToken);
        } else {
            Motion.animateDrawerOpen(scrimBackdrop, panel, animationsEnabled, reducedMotion, density, drawerAnimToken, false);
        }
    }

    private View buildHeader() {
        LinearLayout header = new LinearLayout(this);
        LinearLayout.LayoutParams headerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headerLp.setMarginStart(dp(4));
        headerLp.setMarginEnd(dp(4));
        header.setLayoutParams(headerLp);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setGravity(Gravity.CENTER_HORIZONTAL);
        header.setClipChildren(false);
        header.setClipToPadding(false);

        TextView title = new TextView(this);
        title.setText(R.string.tile_notifications);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f);
        title.setTextColor(palette.textPrimary);
        title.setTypeface(AppleTvUi.sansMedium());
        title.setGravity(Gravity.CENTER);
        title.setIncludeFontPadding(false);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        header.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView date = new TextView(this);
        date.setText(DateFormat.getDateInstance(DateFormat.MEDIUM).format(new Date()));
        date.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        date.setTextColor(palette.textSecondary);
        date.setTypeface(AppleTvUi.sansRegular());
        date.setGravity(Gravity.CENTER);
        date.setIncludeFontPadding(false);
        date.setSingleLine(true);
        date.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.topMargin = dp(3);
        header.addView(date, dLp);

        clearAllBtn = new TextView(this);
        clearAllBtn.setId(View.generateViewId());
        clearAllBtn.setText("Clear all");
        clearAllBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        clearAllBtn.setTextColor(AppleTvUi.rowTitleColors(palette));
        clearAllBtn.setTypeface(AppleTvUi.sansMedium());
        clearAllBtn.setBackground(AppleTvUi.actionButtonDrawable(this, palette));
        clearAllBtn.setPaddingRelative(dp(12), dp(6), dp(12), dp(6));
        clearAllBtn.setFocusable(true);
        clearAllBtn.setClickable(true);
        clearAllBtn.setVisibility(View.GONE);
        Motion.attachSmoothFocus(clearAllBtn, animateTransitions, Motion.ROW_FOCUS_SCALE);
        clearAllBtn.setOnClickListener(v -> {
            GuardRevival.dismissAll();
            closeWithMorph();
        });
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btnLp.topMargin = dp(8);
        header.addView(clearAllBtn, btnLp);

        View divider = new View(this);
        divider.setBackgroundColor(palette.dividerColor);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(density)));
        divLp.topMargin = dp(10);
        header.addView(divider, divLp);
        return header;
    }

    private LinearLayout buildAccessOffView() {
        LinearLayout box = new LinearLayout(this);
        box.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        box.setGravity(Gravity.CENTER);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPaddingRelative(dp(4), dp(4), dp(4), dp(4));
        box.setClipChildren(false);
        box.setClipToPadding(false);

        LinearLayout card = new LinearLayout(this);
        card.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(AppleTvUi.tileDrawable(this, palette));
        card.setPadding(dp(16), dp(18), dp(16), dp(18));
        card.setFocusable(true);
        card.setClickable(true);
        Motion.attachSmoothFocus(card, animateTransitions, 1.03f);
        card.setOnClickListener(v -> {
            Intent permIntent = SystemSettings.intent(this, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
            if (permIntent == null) {
                permIntent = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
            }
            permIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                startActivity(permIntent);
                finish();
            } catch (ActivityNotFoundException | SecurityException ignored) {
                android.widget.Toast.makeText(this, R.string.not_available, android.widget.Toast.LENGTH_SHORT).show();
            }
        });

        ImageView bell = new ImageView(this);
        bell.setImageResource(R.drawable.ic_notifications);
        bell.setImageTintList(AppleTvUi.tileIconColors(palette));
        bell.setImageTintMode(PorterDuff.Mode.SRC_IN);
        bell.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dp(28), dp(28));
        bLp.bottomMargin = dp(10);
        card.addView(bell, bLp);

        TextView head = new TextView(this);
        head.setText("Notification access is off");
        head.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        head.setTextColor(AppleTvUi.tileTextColors(palette));
        head.setTypeface(AppleTvUi.sansMedium());
        head.setGravity(Gravity.CENTER);
        head.setDuplicateParentStateEnabled(true);
        card.addView(head);

        TextView sub = new TextView(this);
        sub.setText("Press OK to grant access in Settings");
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        sub.setTextColor(AppleTvUi.tileSubColors(palette));
        sub.setGravity(Gravity.CENTER);
        sub.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(4);
        card.addView(sub, subLp);

        grantAccessCard = card;
        box.addView(card);
        return box;
    }

    private LinearLayout buildEmptyView() {
        LinearLayout box = new LinearLayout(this);
        box.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        box.setGravity(Gravity.CENTER);
        box.setOrientation(LinearLayout.VERTICAL);

        ImageView bell = new ImageView(this);
        bell.setImageResource(R.drawable.ic_notifications);
        bell.setImageTintList(ColorStateList.valueOf(palette.accent));
        LinearLayout.LayoutParams bellLp = new LinearLayout.LayoutParams(dp(36), dp(36));
        box.addView(bell, bellLp);

        TextView txt = new TextView(this);
        txt.setText("No notifications");
        txt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        txt.setTextColor(palette.textSecondary);
        LinearLayout.LayoutParams txtLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        txtLp.topMargin = dp(10);
        box.addView(txt, txtLp);
        return box;
    }

    private View buildFooter() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        boxLp.setMarginStart(dp(4));
        boxLp.setMarginEnd(dp(4));
        box.setLayoutParams(boxLp);

        View divider = new View(this);
        divider.setBackgroundColor(palette.dividerColor);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(density)));
        dLp.topMargin = dp(6);
        dLp.bottomMargin = dp(8);
        box.addView(divider, dLp);

        TextView footer = new TextView(this);
        footer.setText("Notification Center");
        footer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        footer.setTextColor(palette.textMuted);
        footer.setTypeface(AppleTvUi.sansRegular());
        footer.setGravity(Gravity.CENTER);
        box.addView(footer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!GuardRevival.isConnected()) {
            LauncherExecutors.io().execute(this::ensureNotificationAccess);
        }
        GuardRevival.registerCallback(this);
        refreshUi();
    }

    @Override
    protected void onPause() {
        GuardRevival.unregisterCallback(this);
        super.onPause();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (closing && !isFinishing()) {
            closing = false;
            Motion.animateDrawerOpen(scrimBackdrop, panel, animationsEnabled, reducedMotion, density, drawerAnimToken, true);
            return;
        }
        closeWithMorph();
    }

    @Override
    protected void onStop() {
        Motion.cancelDrawer(scrimBackdrop, panel, drawerAnimToken);
        super.onStop();
    }

    @Override
    public void onBackPressed() {
        closeWithMorph();
    }

    @Override
    protected void onDestroy() {
        Motion.cancelDrawer(scrimBackdrop, panel, drawerAnimToken);
        super.onDestroy();
    }

    @Override
    public void onNotificationsChanged() {
        if (!isFinishing() && !isDestroyed()) {
            runOnUiThread(this::refreshUi);
        }
    }

    private void closeWithMorph() {
        if (closing || isFinishing()) return;
        closing = true;
        Motion.animateDrawerClose(scrimBackdrop, panel, animationsEnabled, reducedMotion, density, drawerAnimToken, () -> {
            if (!isFinishing()) {
                finish();
                Motion.applyNoneTransition(this);
            }
        });
    }

    private void ensureNotificationAccess() {
        if (GuardRevival.isConnected()) return;
        ComponentName cn = new ComponentName(this, GuardRevival.class);
        String flat = cn.flattenToString();
        String shortFlat = cn.flattenToShortString();
        String current = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        if (hasEntry(current, flat, shortFlat, cn)) return;
        String next = (current == null || current.trim().isEmpty()) ? flat : current + ":" + flat;
        try {
            Settings.Secure.putString(getContentResolver(), "enabled_notification_listeners", next);
        } catch (SecurityException ignored) {
        }
    }

    private boolean isNotificationAccessGranted() {
        if (GuardRevival.isConnected()) return true;
        String current = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        ComponentName target = new ComponentName(this, GuardRevival.class);
        return hasEntry(current, target.flattenToString(), target.flattenToShortString(), target);
    }

    private static boolean hasEntry(String list, String flat, String shortFlat, ComponentName target) {
        if (list == null || list.isEmpty()) return false;
        for (String entry : list.split(":")) {
            String trimmed = entry.trim();
            if (flat.equals(trimmed) || shortFlat.equals(trimmed)) return true;
            ComponentName parsed = ComponentName.unflattenFromString(trimmed);
            if (target.equals(parsed)) return true;
        }
        return false;
    }

    private void refreshUi() {
        if (!isNotificationAccessGranted()) {
            accessOffView.setVisibility(View.VISIBLE);
            scrollView.setVisibility(View.GONE);
            emptyView.setVisibility(View.GONE);
            clearAllBtn.setVisibility(View.GONE);
            if (grantAccessCard != null) grantAccessCard.requestFocus();
            return;
        }

        accessOffView.setVisibility(View.GONE);
        List<GuardRevival.Item> items = GuardRevival.snapshot();
        if (items.isEmpty()) {
            emptyView.setVisibility(View.VISIBLE);
            scrollView.setVisibility(View.GONE);
            clearAllBtn.setVisibility(View.GONE);
            return;
        }

        emptyView.setVisibility(View.GONE);
        scrollView.setVisibility(View.VISIBLE);
        clearAllBtn.setVisibility(View.VISIBLE);

        String focusedNotifKey = null;
        View curFocus = getCurrentFocus();
        if (curFocus != null && curFocus.getTag() instanceof String) {
            focusedNotifKey = (String) curFocus.getTag();
        }
        boolean keepClearFocus = curFocus == clearAllBtn;

        listLayout.removeAllViews();
        View firstRow = null;
        View restoreRow = null;
        long now = System.currentTimeMillis();
        for (int i = 0; i < items.size(); i++) {
            GuardRevival.Item it = items.get(i);
            View row = buildRow(it, now);
            row.setTag(it.key);
            listLayout.addView(row);
            if (firstRow == null) firstRow = row;
            if (focusedNotifKey != null && focusedNotifKey.equals(it.key)) restoreRow = row;
        }
        if (keepClearFocus) clearAllBtn.requestFocus();
        else if (restoreRow != null) restoreRow.requestFocus();
        else if (firstRow != null) firstRow.requestFocus();
    }

    private View buildRow(GuardRevival.Item item, long now) {
        LinearLayout row = new LinearLayout(this);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.bottomMargin = dp(8);
        row.setLayoutParams(rowLp);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(AppleTvUi.tileDrawable(this, palette));
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setFocusable(true);
        row.setClickable(true);
        Motion.attachSmoothFocus(row, animateTransitions, Motion.QS_ROW_FOCUS_SCALE);

        ImageView iconView = new ImageView(this);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(28), dp(28));
        iconLp.setMarginEnd(dp(10));
        iconView.setLayoutParams(iconLp);
        iconView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        bindAppIconAsync(iconView, item.packageName);
        row.addView(iconView);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setDuplicateParentStateEnabled(true);

        LinearLayout topLine = new LinearLayout(this);
        topLine.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        topLine.setOrientation(LinearLayout.HORIZONTAL);
        topLine.setGravity(Gravity.CENTER_VERTICAL);
        topLine.setDuplicateParentStateEnabled(true);

        TextView titleView = new TextView(this);
        titleView.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        String resolvedTitle = item.title != null ? item.title.toString().trim() : "";
        if (resolvedTitle.isEmpty()) {
            CharSequence cachedLabel = getCachedLabel(item.packageName);
            if (cachedLabel != null) {
                resolvedTitle = cachedLabel.toString().trim();
            } else {
                resolvedTitle = item.packageName != null ? item.packageName : "";
                bindAppLabelAsync(titleView, item.packageName);
            }
        }
        if (resolvedTitle.isEmpty()) {
            resolvedTitle = item.packageName != null ? item.packageName : "";
        }
        titleView.setText(resolvedTitle);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        titleView.setTextColor(AppleTvUi.tileTextColors(palette));
        titleView.setTypeface(AppleTvUi.sansRegular());
        titleView.setMaxLines(1);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleView.setDuplicateParentStateEnabled(true);
        topLine.addView(titleView);

        TextView timeView = new TextView(this);
        LinearLayout.LayoutParams timeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        timeLp.setMarginStart(dp(6));
        timeView.setLayoutParams(timeLp);
        long diff = Math.max(0L, now - item.postTime);
        timeView.setText(diff < 60_000L ? "Just now"
                : DateUtils.getRelativeTimeSpanString(item.postTime, now,
                        DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE));
        timeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        timeView.setTextColor(AppleTvUi.tileSubColors(palette));
        timeView.setDuplicateParentStateEnabled(true);
        topLine.addView(timeView);
        textCol.addView(topLine);

        if (item.text != null && item.text.length() > 0) {
            TextView bodyView = new TextView(this);
            LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bodyLp.topMargin = dp(2);
            bodyView.setLayoutParams(bodyLp);
            bodyView.setText(item.text);
            bodyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            bodyView.setTextColor(AppleTvUi.tileSubColors(palette));
            bodyView.setMaxLines(2);
            bodyView.setEllipsize(TextUtils.TruncateAt.END);
            bodyView.setDuplicateParentStateEnabled(true);
            textCol.addView(bodyView);
        }

        row.addView(textCol);
        row.setOnClickListener(v -> launchNotification(item));
        row.setOnLongClickListener(v -> {
            GuardRevival.dismiss(item.key);
            return true;
        });
        return row;
    }

    private void bindAppIconAsync(ImageView target, String pkg) {
        target.setTag(pkg);
        if (pkg == null || pkg.isEmpty()) {
            target.setImageTintList(AppleTvUi.tileIconColors(palette));
            target.setImageTintMode(PorterDuff.Mode.SRC_IN);
            target.setImageResource(R.drawable.ic_notifications);
            return;
        }
        Drawable cached;
        synchronized (ICON_CACHE) {
            cached = ICON_CACHE.get(pkg);
        }
        if (cached != null) {
            Drawable.ConstantState cs = cached.getConstantState();
            target.setImageTintList(null);
            target.setImageDrawable(cs != null ? cs.newDrawable(getResources()) : cached);
            return;
        }
        target.setImageTintList(AppleTvUi.tileIconColors(palette));
        target.setImageTintMode(PorterDuff.Mode.SRC_IN);
        target.setImageResource(R.drawable.ic_notifications);
        final PackageManager localPm = getApplicationContext().getPackageManager();
        final WeakReference<ImageView> targetRef = new WeakReference<>(target);
        final Resources res = getApplicationContext().getResources();
        final int iconPx = Math.max(24, dp(36));
        LauncherExecutors.io().execute(() -> {
            Drawable loaded;
            try {
                loaded = AppAdapter.optimizeDrawable(getApplicationContext(),
                        localPm.getApplicationIcon(pkg), iconPx, iconPx);
            } catch (PackageManager.NameNotFoundException | RuntimeException e) {
                loaded = null;
            }
            if (loaded != null) {
                synchronized (ICON_CACHE) {
                    ICON_CACHE.put(pkg, loaded);
                }
                final Drawable finalIcon = loaded;
                LauncherExecutors.main().post(() -> {
                    ImageView iv = targetRef.get();
                    if (iv != null && !isFinishing() && !isDestroyed() && iv.isAttachedToWindow()
                            && pkg.equals(iv.getTag())) {
                        Drawable.ConstantState cs = finalIcon.getConstantState();
                        iv.setImageTintList(null);
                        iv.setImageDrawable(cs != null ? cs.newDrawable(res) : finalIcon);
                    }
                });
            }
        });
    }

    private static CharSequence getCachedLabel(String pkg) {
        if (pkg == null) return null;
        synchronized (LABEL_CACHE) {
            return LABEL_CACHE.get(pkg);
        }
    }

    private void bindAppLabelAsync(TextView target, String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        target.setTag(pkg);
        final PackageManager localPm = getApplicationContext().getPackageManager();
        final WeakReference<TextView> targetRef = new WeakReference<>(target);
        LauncherExecutors.io().execute(() -> {
            CharSequence label = pkg;
            try {
                ApplicationInfo ai = localPm.getApplicationInfo(pkg, 0);
                CharSequence resolved = localPm.getApplicationLabel(ai);
                if (resolved != null && !resolved.toString().trim().isEmpty()) {
                    label = resolved.toString().trim();
                }
            } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
            }
            synchronized (LABEL_CACHE) {
                LABEL_CACHE.put(pkg, label);
            }
            final String text = label.toString().trim();
            if (!text.isEmpty()) {
                LauncherExecutors.main().post(() -> {
                    TextView tv = targetRef.get();
                    if (tv != null && !isFinishing() && !isDestroyed() && tv.isAttachedToWindow()
                            && pkg.equals(tv.getTag())) {
                        tv.setText(text);
                    }
                });
            }
        });
    }

    private void launchNotification(GuardRevival.Item item) {
        if (item.contentIntent != null) {
            try {
                item.contentIntent.send();
                finish();
                return;
            } catch (android.app.PendingIntent.CanceledException | RuntimeException ignored) {
            }
        }
        if (item.packageName == null || item.packageName.isEmpty()) {
            finish();
            Motion.applyNoneTransition(this);
            return;
        }
        Intent launch = pm.getLeanbackLaunchIntentForPackage(item.packageName);
        if (launch == null) launch = pm.getLaunchIntentForPackage(item.packageName);
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                if (animateTransitions && Motion.animatorsEnabled()) {
                    startActivity(launch, android.app.ActivityOptions.makeCustomAnimation(
                            this, R.anim.app_open_enter, R.anim.app_open_exit).toBundle());
                } else {
                    startActivity(launch);
                }
            } catch (ActivityNotFoundException | SecurityException ignored) {
            }
        }
        finish();
        Motion.applyNoneTransition(this);
    }

    private int dp(int value) {
        return Math.round(value * density);
    }
}
