package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ChangedPackages;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.os.Build;
import android.provider.Settings;
import android.text.Editable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Instant offline Spotlight Search overlay:
 * fuzzy-searches installed TV + sideloaded apps (including hidden apps),
 * HDMI / Tuner inputs, and built-in launcher & system actions with category filters,
 * recent-app prioritization, keyword matching, and matched-text highlighting.
 */
final class SpotlightDialog {
    static final int CAT_ALL = 0;
    static final int CAT_APPS = 1;
    static final int CAT_INPUTS = 2;
    static final int CAT_ACTIONS = 3;

    private static final int MAX_RESULTS = 16;
    private static final Object CATALOG_LOCK = new Object();
    private static List<AppMeta> cachedApps;
    private static List<InputMeta> cachedInputs;
    private static int cachedPkgSeq;
    private static int cachedCustomHash;
    private static final LruCache<String, Drawable> ICON_CACHE = new LruCache<>(48);

    static void clearCache() {
        synchronized (CATALOG_LOCK) {
            cachedApps = null;
            cachedInputs = null;
            cachedPkgSeq = 0;
            cachedCustomHash = 0;
        }
        ICON_CACHE.evictAll();
    }

    private static final class AppMeta {
        final String title;
        final String subtitle;
        final String keywords;
        final String packageName;
        final boolean leanback;

        AppMeta(String title, String subtitle, String keywords, String packageName, boolean leanback) {
            this.title = title;
            this.subtitle = subtitle;
            this.keywords = keywords;
            this.packageName = packageName;
            this.leanback = leanback;
        }
    }

    private static final class InputMeta {
        final String name;
        final String id;

        InputMeta(String name, String id) {
            this.name = name;
            this.id = id;
        }
    }

    static final class Item {
        final int category;
        final String title;
        final String titleLower;
        final String subtitle;
        final String subtitleLower;
        final String keywords;
        final String keywordsLower;
        final String packageName;
        final Drawable icon;
        final int iconRes;
        final long lastUsedMs;
        final Runnable action;

        Item(int category, String title, String subtitle, String keywords, String packageName,
             Drawable icon, int iconRes, long lastUsedMs, Runnable action) {
            this.category = category;
            this.title = title == null ? "" : title;
            this.titleLower = this.title.toLowerCase(Locale.ROOT);
            this.subtitle = subtitle == null ? "" : subtitle;
            this.subtitleLower = this.subtitle.toLowerCase(Locale.ROOT);
            this.keywords = keywords == null ? "" : keywords;
            this.keywordsLower = this.keywords.toLowerCase(Locale.ROOT);
            this.packageName = packageName;
            this.icon = icon;
            this.iconRes = iconRes;
            this.lastUsedMs = lastUsedMs;
            this.action = action;
        }
    }

    private static final class RowHolder {
        final LinearLayout row;
        final ImageView iconView;
        final TextView title;
        final TextView sub;
        final TextView hint;
        Item boundItem;
        boolean isFirst;

        RowHolder(LinearLayout row, ImageView iconView, TextView title, TextView sub, TextView hint) {
            this.row = row;
            this.iconView = iconView;
            this.title = title;
            this.sub = sub;
            this.hint = hint;
        }
    }

    private final MainActivity host;
    private final float density;
    private final List<Item> catalog = new ArrayList<>();
    private final List<RowHolder> rowPool = new ArrayList<>();
    private int visibleResultCount;
    private final FrameLayout scrim;
    private final View scrimBackdrop;
    private final LinearLayout panel;
    private final LinearLayout resultsBox;
    private final AppleTvUi.MaxHeightScrollView scroll;
    private final EditText input;
    private final TextView clearBtn;
    private final TextView countBadge;
    private final TextView emptyView;
    private final TextView[] filterChips = new TextView[4];
    private final TvOsTheme.Palette palette;
    final PopupWindow popup;
    private final int imeScrollCap;
    private final int expandedScrollCap;
    private int liveImeInsetPx;
    private int activeCategory = CAT_ALL;
    private boolean catalogReady;
    private boolean dismissing;
    private boolean actionLaunched;
    private final int[] animToken = {0};
    private final View originFocus;
    private Runnable pendingFilter;

    private SpotlightDialog(MainActivity host) {
        this.originFocus = host.getCurrentFocus();
        this.host = host;
        this.density = host.density;
        boolean smooth = host.animations && !host.reducedMotion;
        Config cfg = Config.load(host);
        palette = TvOsTheme.resolve(host, cfg);
        AppleTvUi.invalidatePaletteCaches();
        int rootH = host.root.getHeight();
        if (rootH <= 0) rootH = host.getResources().getDisplayMetrics().heightPixels;
        this.imeScrollCap = dp(136);
        this.expandedScrollCap = Math.min(dp(320), Math.max(dp(180), rootH - dp(200)));

        scrim = new FrameLayout(host);
        scrim.setClipChildren(false);
        scrimBackdrop = new View(host);
        scrimBackdrop.setBackgroundColor(palette.scrimColor);
        scrimBackdrop.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        scrimBackdrop.setFocusable(false);
        scrimBackdrop.setOnClickListener(v -> dismiss());
        scrim.addView(scrimBackdrop, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        panel = new LinearLayout(host);
        panel.forceHasOverlappingRendering(false);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(AppleTvUi.dialogDrawable(host, palette));
        panel.setPadding(dp(16), dp(14), dp(16), dp(14));
        panel.setClickable(true);
        panel.setFocusable(false);
        panel.setClipChildren(true);
        panel.setClipToPadding(true);
        panel.setClipToOutline(true);

        // Search input bar with Native Blue elevated container, icon, EditText, and clear button
        LinearLayout searchBar = new LinearLayout(host);
        searchBar.setOrientation(LinearLayout.HORIZONTAL);
        searchBar.setGravity(Gravity.CENTER_VERTICAL);
        android.graphics.drawable.GradientDrawable searchBg = new android.graphics.drawable.GradientDrawable();
        searchBg.setColor(palette.groupBg);
        searchBg.setCornerRadius(dp(TvOsTheme.SEARCH_RADIUS_DP));
        searchBg.setStroke(Math.max(1, dp(1)), palette.groupBorder);
        searchBar.setBackground(searchBg);
        searchBar.setPadding(dp(14), dp(8), dp(10), dp(8));

        ImageView searchIcon = new ImageView(host);
        searchIcon.setImageResource(R.drawable.ic_search);
        searchIcon.setColorFilter(palette.iconPrimary);
        LinearLayout.LayoutParams siLp = new LinearLayout.LayoutParams(dp(20), dp(20));
        siLp.setMarginEnd(dp(10));
        searchBar.addView(searchIcon, siLp);

        input = new EditText(host);
        input.setHint(R.string.spotlight_hint);
        input.setHintTextColor(palette.textMuted);
        input.setTextColor(palette.textPrimary);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        input.setBackground(null);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setFocusable(true);
        input.setFocusableInTouchMode(true);
        try {
            input.setTypeface(UiFont.get(host, R.string.font_regular));
        } catch (Exception ignored) {
        }
        searchBar.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        clearBtn = new TextView(host);
        clearBtn.setText("\u2715");
        clearBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        clearBtn.setTextColor(AppleTvUi.rowTitleColors(palette));
        clearBtn.setBackground(AppleTvUi.actionButtonDrawable(host, palette));
        clearBtn.setGravity(Gravity.CENTER);
        clearBtn.setFocusable(true);
        clearBtn.setClickable(true);
        clearBtn.setVisibility(View.GONE);
        LinearLayout.LayoutParams clrLp = new LinearLayout.LayoutParams(dp(28), dp(28));
        clrLp.setMarginStart(dp(8));
        clearBtn.setOnClickListener(v -> {
            UiFeedback.playClick(v);
            input.setText("");
            input.requestFocus();
        });
        Motion.attachSmoothFocus(clearBtn, smooth, 1f);
        searchBar.addView(clearBtn, clrLp);

        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.setMarginStart(dp(4));
        sbLp.setMarginEnd(dp(4));
        panel.addView(searchBar, sbLp);

        // Category filter pills row: All | Apps | Inputs | Actions + flush-right count badge
        LinearLayout filterRow = new LinearLayout(host);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        filterRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams frLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        frLp.topMargin = dp(10);
        frLp.setMarginStart(dp(4));
        frLp.setMarginEnd(dp(4));
        String[] chipLabels = {"All", "Apps", "Inputs", "Actions"};
        for (int i = 0; i < filterChips.length; i++) {
            final int cat = i;
            TextView chip = new TextView(host);
            chip.setText(chipLabels[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            chip.setTextColor(new android.content.res.ColorStateList(
                    new int[][]{{android.R.attr.state_focused}, {android.R.attr.state_pressed},
                            {android.R.attr.state_selected}, {}},
                    new int[]{palette.textFocused, palette.textFocused, palette.accentOnFill,
                            palette.textPrimary}));
            chip.setFocusable(true);
            chip.setClickable(true);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i < filterChips.length - 1) cLp.setMarginEnd(dp(8));
            chip.setOnClickListener(v -> {
                UiFeedback.playClick(v);
                if (activeCategory != cat) {
                    activeCategory = cat;
                    updateFilterChips();
                    renderMatches(input.getText() == null ? "" : input.getText().toString());
                    animateCategorySwitch();
                }
            });
            chip.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                        input.requestFocus();
                        return true;
                    }
                    if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                        focusFirstResult();
                        return true;
                    }
                    if ((keyCode == KeyEvent.KEYCODE_DPAD_LEFT && cat == 0)
                            || (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && cat == filterChips.length - 1)) {
                        return true;
                    }
                } else if (event.getAction() == KeyEvent.ACTION_UP && keyCode == KeyEvent.KEYCODE_BACK) {
                    dismiss();
                    return true;
                }
                return false;
            });
            Motion.attachSmoothFocus(chip, smooth, Motion.ROW_FOCUS_SCALE);
            filterChips[i] = chip;
            filterRow.addView(chip, cLp);
        }
        updateFilterChips();
        View chipSpacer = new View(host);
        filterRow.addView(chipSpacer, new LinearLayout.LayoutParams(0, 1, 1f));
        countBadge = new TextView(host);
        countBadge.setTextColor(palette.textSecondary);
        countBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        countBadge.setTypeface(AppleTvUi.sansRegular());
        countBadge.setGravity(Gravity.END);
        countBadge.setPaddingRelative(dp(8), 0, dp(2), 0);
        filterRow.addView(countBadge, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(filterRow, frLp);

        emptyView = new TextView(host);
        emptyView.setText(R.string.spotlight_empty);
        emptyView.setTextColor(palette.textSecondary);
        emptyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding(0, dp(28), 0, dp(28));
        emptyView.setVisibility(View.GONE);
        panel.addView(emptyView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        scroll = new AppleTvUi.MaxHeightScrollView(host, imeScrollCap);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(18));
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);
        scroll.setClipToOutline(true);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scrollLp.topMargin = dp(8);
        resultsBox = new LinearLayout(host);
        resultsBox.setOrientation(LinearLayout.VERTICAL);
        resultsBox.setClipChildren(false);
        resultsBox.setClipToPadding(false);
        resultsBox.setPadding(dp(4), dp(4), dp(4), dp(4));
        scroll.addView(resultsBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.setVisibility(View.GONE);
        panel.addView(scroll, scrollLp);

        int width = Math.min(dp(600), Math.max(dp(360), host.root.getWidth() - dp(96)));
        FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams(
                width, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        panelLp.topMargin = dp(24);
        scrim.addView(panel, panelLp);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            scrim.setOnApplyWindowInsetsListener((v, insets) -> {
                int imeBottom = insets.getInsets(WindowInsets.Type.ime()).bottom;
                if (imeBottom != liveImeInsetPx) {
                    liveImeInsetPx = imeBottom;
                    updateScrollMaxHeight(input.hasFocus());
                }
                return insets;
            });
        }

        popup = new PopupWindow(scrim, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, true) {
            @Override
            public void dismiss() {
                // Back and outside touches go through the animated close as well.
                if (forceClose || !isShowing()) super.dismiss();
                else SpotlightDialog.this.dismiss();
            }
        };
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        popup.setAnimationStyle(0);
        popup.setOnDismissListener(() -> {
            animToken[0]++;
            cancelPendingFilter();
            hideIme();
            if (host.openPopup == popup) host.openPopup = null;
            if (!actionLaunched && !host.isFinishing() && !host.isDestroyed() && host.hasWindowFocus()) {
                if (originFocus != null && originFocus.isAttachedToWindow()
                        && originFocus.getVisibility() == View.VISIBLE && originFocus.isFocusable()) {
                    originFocus.requestFocus();
                } else {
                    host.restoreFocus();
                }
            }
        });

        input.setOnFocusChangeListener((v, hasFocus) -> updateScrollMaxHeight(hasFocus));
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                String q = s == null ? "" : s.toString();
                clearBtn.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
                scheduleFilter(q);
            }
        });
        input.setOnEditorActionListener((v, actionId, event) -> {
            boolean submit = actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
                    || actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    && event.getAction() == KeyEvent.ACTION_DOWN);
            if (submit && visibleResultCount > 0 && !rowPool.isEmpty()) {
                hideIme();
                rowPool.get(0).row.performClick();
                return true;
            }
            return false;
        });
        input.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                hideIme();
                if (visibleResultCount > 0 && !rowPool.isEmpty()) {
                    rowPool.get(0).row.requestFocus();
                } else {
                    filterChips[activeCategory].requestFocus();
                }
                return true;
            } else if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                return true;
            } else if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                    && clearBtn.getVisibility() == View.VISIBLE
                    && input.getSelectionStart() == input.length()) {
                clearBtn.requestFocus();
                return true;
            } else if (event.getAction() == KeyEvent.ACTION_UP && keyCode == KeyEvent.KEYCODE_BACK) {
                dismiss();
                return true;
            }
            return false;
        });
    }

    static void show(MainActivity host) {
        if (host == null || host.isFinishing() || host.isDestroyed()
                || host.root == null || !host.root.isAttachedToWindow()) return;
        if (host.openPopup != null) {
            host.openPopup.dismiss();
        }
        SpotlightDialog dlg = new SpotlightDialog(host);
        host.openPopup = dlg.popup;
        dlg.popup.showAtLocation(host.root, Gravity.NO_GRAVITY, 0, 0);
        if (host.animations && Motion.animatorsEnabled()) {
            long dur = host.reducedMotion ? Motion.REDUCED_MS : Motion.MODAL_OPEN_MS;
            dlg.scrimBackdrop.setAlpha(0f);
            dlg.scrimBackdrop.animate().alpha(1f).setDuration(dur).setInterpolator(Motion.EASE_OUT).start();
            dlg.panel.setAlpha(0f);
            if (!host.reducedMotion) {
                dlg.panel.setTranslationY(-dlg.dp(8));
                dlg.panel.setScaleX(Motion.MODAL_OPEN_START_SCALE);
                dlg.panel.setScaleY(Motion.MODAL_OPEN_START_SCALE);
            }
            dlg.panel.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(dur)
                    .setInterpolator(Motion.EASE_OUT)
                    .start();
        } else {
            dlg.scrimBackdrop.setAlpha(1f);
            dlg.panel.setAlpha(1f);
            dlg.panel.setTranslationY(0f);
            dlg.panel.setScaleX(1f);
            dlg.panel.setScaleY(1f);
        }
        dlg.loadCatalogAsync();
        dlg.input.requestFocus();
    }

    private void updateFilterChips() {
        for (int i = 0; i < filterChips.length; i++) {
            TextView chip = filterChips[i];
            if (chip == null) continue;
            boolean selected = (i == activeCategory);
            chip.setAlpha(selected ? 1f : 0.78f);
            chip.setTypeface(selected ? AppleTvUi.sansMedium() : AppleTvUi.sansRegular());
            chip.setSelected(selected);
        }
    }

    private void animateCategorySwitch() {
        if (host.animations && Motion.animatorsEnabled() && scroll != null && resultsBox != null
                && scroll.getVisibility() == View.VISIBLE) {
            resultsBox.animate().cancel();
            resultsBox.setAlpha(0.35f);
            resultsBox.animate().alpha(1f).setDuration(host.reducedMotion ? 60L : 90L)
                    .setInterpolator(Motion.EASE_OUT).start();
        }
    }

    private boolean forceClose;

    private void closePopupNow() {
        forceClose = true;
        try {
            popup.dismiss();
        } finally {
            forceClose = false;
        }
    }

    private void cancelPendingFilter() {
        if (pendingFilter != null) {
            LauncherExecutors.main().removeCallbacks(pendingFilter);
            pendingFilter = null;
        }
    }

    private static final long FILTER_DEBOUNCE_MS = 45L;

    private void scheduleFilter(String query) {
        cancelPendingFilter();
        if (!popup.isShowing() || host.isFinishing() || host.isDestroyed()) return;
        if (query == null || query.trim().isEmpty()) {
            renderMatches("");
            return;
        }
        final String targetQuery = query;
        pendingFilter = () -> {
            pendingFilter = null;
            if (popup.isShowing() && !host.isFinishing() && !host.isDestroyed()) {
                renderMatches(targetQuery);
            }
        };
        LauncherExecutors.main().postDelayed(pendingFilter, FILTER_DEBOUNCE_MS);
    }

    void dismiss() {
        cancelPendingFilter();
        hideIme();
        if (!popup.isShowing() || dismissing) return;
        if (!host.animations || !Motion.animatorsEnabled()) {
            animToken[0]++;
            scrimBackdrop.animate().cancel();
            panel.animate().cancel();
            closePopupNow();
            return;
        }
        dismissing = true;
        final int myToken = ++animToken[0];
        long dur = host.reducedMotion ? 70L : Motion.MODAL_CLOSE_MS;
        scrimBackdrop.animate().cancel();
        scrimBackdrop.animate().alpha(0f).setDuration(dur).setInterpolator(Motion.EASE_OUT).start();
        panel.animate().cancel();
        panel.animate()
                .alpha(0f)
                .translationY(host.reducedMotion ? 0f : -dp(6))
                .scaleX(host.reducedMotion ? 1f : Motion.MODAL_CLOSE_END_SCALE)
                .scaleY(host.reducedMotion ? 1f : Motion.MODAL_CLOSE_END_SCALE)
                .setDuration(dur)
                .setInterpolator(Motion.EASE_OUT)
                .withEndAction(() -> {
                    if (animToken[0] != myToken) return;
                    dismissing = false;
                    if (popup.isShowing()) {
                        try {
                            closePopupNow();
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                })
                .start();
    }

    private boolean focusFirstResult() {
        if (visibleResultCount > 0 && !rowPool.isEmpty()) {
            hideIme();
            rowPool.get(0).row.requestFocus();
            return true;
        }
        return false;
    }

    private void updateScrollMaxHeight(boolean inputFocused) {
        if (scroll == null) return;
        int cap = expandedScrollCap;
        if (liveImeInsetPx > dp(80)) {
            int rootH = host.root.getHeight();
            if (rootH <= 0) rootH = host.getResources().getDisplayMetrics().heightPixels;
            int aboveIme = rootH - liveImeInsetPx - dp(176);
            cap = Math.min(cap, Math.max(dp(108), aboveIme));
        } else if (inputFocused) {
            cap = Math.min(cap, imeScrollCap);
        }
        scroll.setMaxHeightPx(cap);
    }

    private void hideIme() {
        try {
            InputMethodManager imm = (InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && input.getWindowToken() != null) {
                imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
            }
        } catch (Throwable ignored) {
        }
        liveImeInsetPx = 0;
        updateScrollMaxHeight(false);
    }

    private void loadCatalogAsync() {
        LauncherExecutors.io().execute(() -> {
            List<Item> built = buildCatalog();
            LauncherExecutors.main().post(() -> {
                if (!popup.isShowing() || host.isFinishing() || host.isDestroyed()) return;
                catalog.clear();
                catalog.addAll(built);
                catalogReady = true;
                renderMatches(input.getText() == null ? "" : input.getText().toString());
            });
        });
    }

    private List<Item> buildCatalog() {
        List<Item> out = new ArrayList<>();
        PackageManager pm = host.getPackageManager();
        Set<String> userHidden = AppCustomizations.loadHidden(host);
        Map<String, String> customLabels = AppCustomizations.loadLabels(host);
        int customHash = userHidden.hashCode() * 31 + customLabels.hashCode();
        String selfPkg = host.getPackageName();

        List<AppMeta> apps;
        List<InputMeta> inputs;
        synchronized (CATALOG_LOCK) {
            boolean fresh = cachedApps != null && cachedCustomHash == customHash;
            if (fresh) {
                ChangedPackages changed = pm.getChangedPackages(cachedPkgSeq);
                if (changed != null && !changed.getPackageNames().isEmpty()) {
                    fresh = false;
                }
            }
            if (fresh) {
                apps = cachedApps;
                inputs = cachedInputs;
            } else {
                apps = new ArrayList<>();
                Set<String> seen = new HashSet<>();
                Intent[] queries = {
                        new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER),
                        new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                };
                for (int q = 0; q < queries.length; q++) {
                    boolean leanback = (q == 0);
                    for (ResolveInfo ri : pm.queryIntentActivities(queries[q], 0)) {
                        if (ri.activityInfo == null || !ri.activityInfo.exported) continue;
                        String pkg = ri.activityInfo.packageName;
                        if (pkg.equals(selfPkg) || !seen.add(pkg)) continue;
                        String baseLabel;
                        try {
                            baseLabel = String.valueOf(ri.loadLabel(pm)).trim();
                        } catch (RuntimeException e) {
                            baseLabel = pkg;
                        }
                        String custom = customLabels.get(pkg);
                        String label = (custom != null && !custom.isEmpty()) ? custom : baseLabel;
                        if (label.isEmpty()) label = pkg;
                        boolean hidden = userHidden.contains(pkg);
                        String sub = hidden ? "Hidden App \u00B7 OK to open" : (leanback ? "TV App" : "App");
                        apps.add(new AppMeta(label, sub, baseLabel + " " + pkg, pkg, leanback));
                    }
                }
                inputs = new ArrayList<>();
                TvInputManager tim = (TvInputManager) host.getSystemService(Context.TV_INPUT_SERVICE);
                if (tim != null) {
                    try {
                        for (TvInputInfo info : tim.getTvInputList()) {
                            if (info == null || !info.isPassthroughInput() || info.isHidden(host)) continue;
                            CharSequence customName = info.loadCustomLabel(host);
                            CharSequence rawName = customName != null ? customName : info.loadLabel(host);
                            String name = rawName != null ? rawName.toString().trim() : info.getId();
                            if (name.isEmpty()) continue;
                            inputs.add(new InputMeta(name, info.getId()));
                        }
                    } catch (Throwable ignored) {
                    }
                }
                ChangedPackages latest = pm.getChangedPackages(cachedPkgSeq);
                if (latest != null) cachedPkgSeq = latest.getSequenceNumber();
                cachedApps = apps;
                cachedInputs = inputs;
                cachedCustomHash = customHash;
            }
        }

        // 1. Installed TV + sideloaded apps (icons decoded lazily only for visible matched rows)
        for (AppMeta app : apps) {
            final String targetPkg = app.packageName;
            final boolean isLeanback = app.leanback;
            long usedMs = LastOpened.get(host, targetPkg);
            out.add(new Item(CAT_APPS, app.title, app.subtitle, app.keywords, targetPkg, null, 0, usedMs, () -> {
                Intent launch = isLeanback ? pm.getLeanbackLaunchIntentForPackage(targetPkg) : null;
                if (launch == null) launch = pm.getLaunchIntentForPackage(targetPkg);
                if (launch != null) {
                    host.open(launch);
                } else {
                    Toast.makeText(host, R.string.not_available, Toast.LENGTH_SHORT).show();
                }
            }));
        }

        // 2. HDMI / TV Inputs
        if (inputs != null) {
            for (InputMeta in : inputs) {
                final String id = in.id;
                out.add(new Item(CAT_INPUTS, in.name, "TV Input", "hdmi av source input", null,
                        null, R.drawable.ic_input, 0L, () -> TvInputRouter.openInput(host, id)));
            }
        }

        // 3. Built-in Launcher & Quick Settings Actions
        out.add(new Item(CAT_ACTIONS, host.getString(R.string.quick_settings_title), "Quick Controls",
                "toggles panel sound display wifi bluetooth", null, null, R.drawable.ic_settings, 0L,
                () -> host.openOwnedActivity(new Intent(host, QuickSettingsActivity.class), null, -1)));
        out.add(new Item(CAT_ACTIONS, host.getString(R.string.launcher_settings), "Customize Launcher",
                "columns dock wallpaper clock theme preferences", null, null, R.drawable.ic_home_settings_pill, 0L,
                () -> host.openOwnedActivity(new Intent(host, LauncherSettingsActivity.class),
                        null, MainActivity.LAUNCHER_SETTINGS_REQUEST)));
        out.add(new Item(CAT_ACTIONS, host.getString(R.string.wallpaper_sync_title), "Wi-Fi Wallpapers & Backup",
                "upload photo browser qr sync", null, null, R.drawable.ic_sync, 0L,
                () -> host.openOwnedActivity(new Intent(host, WallpaperSyncActivity.class), null, -1)));
        out.add(new Item(CAT_ACTIONS, host.getString(R.string.tile_notifications), "Notification Center",
                "alerts messages unread", null, null, R.drawable.ic_notifications, 0L,
                () -> host.openOwnedActivity(new Intent(host, NotificationPanelActivity.class), null, -1)));
        out.add(new Item(CAT_ACTIONS, host.getString(R.string.tile_screensaver), "Calendar & Clock Screensaver",
                "ambient clock dream calendar", null, null, R.drawable.ic_screensaver, 0L,
                () -> host.startActivity(new Intent(host, ClockActivity.class))));
        out.add(new Item(CAT_ACTIONS, host.getString(R.string.tile_boost_ram), "Trim Background Apps & Cache",
                "memory ram boost clean free speed", null, null, R.drawable.ic_boost, 0L,
                () -> LauncherExecutors.io().execute(() -> {
                    MemoryBooster.BoostResult res = MemoryBooster.boost(host);
                    LauncherExecutors.main().post(() -> Toast.makeText(
                            host, MemoryBooster.formatResultMessage(host, res), Toast.LENGTH_LONG).show());
                })));
        out.add(new Item(CAT_ACTIONS, host.getString(R.string.ram_manager_title), "Live Memory Bar & Force Stop Apps",
                "ram memory cleaner manager force stop heavy apps cache", null, null, R.drawable.ic_boost, 0L,
                () -> RamManagerDialog.show(host, null)));
        out.add(new Item(CAT_ACTIONS, host.getString(R.string.reorder), "Rearrange Home Grid",
                "move sort order tiles", null, null, R.drawable.ic_swap_vert, 0L, host::toggleReorder));
        out.add(new Item(CAT_ACTIONS, host.getString(R.string.button_mapper), "Customize Remote Buttons",
                "remote key map button shortcut", null, null, R.drawable.ic_remote, 0L,
                () -> ButtonMapper.showButtonMapperMenu(host, null)));
        out.add(new Item(CAT_ACTIONS, host.getString(R.string.backup_export), "Save Layout & Settings JSON",
                "export backup restore json", null, null, R.drawable.ic_sync, 0L,
                () -> LauncherExecutors.io().execute(() -> {
                    SettingsBackup.Summary s = SettingsBackup.exportToDisk(host);
                    LauncherExecutors.main().post(() -> Toast.makeText(host,
                            s.ok ? host.getString(R.string.backup_saved, s.settingCount, s.orderCount)
                                    : host.getString(R.string.backup_failed, s.error),
                            Toast.LENGTH_LONG).show());
                })));
        out.add(new Item(CAT_ACTIONS, host.getString(R.string.tile_wifi), "Network Settings",
                "internet ethernet connection", null, null, R.drawable.ic_wifi, 0L,
                () -> host.open(SystemSettings.wifiIntent(host))));
        out.add(new Item(CAT_ACTIONS, host.getString(R.string.tile_display), "Picture Settings",
                "brightness contrast hdr screen", null, null, R.drawable.ic_picture, 0L,
                () -> host.open(SystemSettings.displayIntent(host))));
        out.add(new Item(CAT_ACTIONS, host.getString(R.string.tile_sound), "Sound Settings",
                "audio volume speakers", null, null, R.drawable.ic_sound, 0L,
                () -> host.open(SystemSettings.soundIntent(host))));
        out.add(new Item(CAT_ACTIONS, host.getString(R.string.tile_bluetooth), "Remotes & Accessories",
                "pair controller headphones", null, null, R.drawable.ic_bluetooth, 0L,
                () -> host.open(SystemSettings.bluetoothIntent(host))));
        out.add(new Item(CAT_ACTIONS, host.getString(R.string.tv_settings), "Android TV System Settings",
                "system preferences device", null, null, R.drawable.ic_settings, 0L,
                () -> host.open(SystemSettings.intent(host, Settings.ACTION_SETTINGS))));

        Collections.sort(out, (a, b) -> {
            int usedCmp = Long.compare(b.lastUsedMs, a.lastUsedMs);
            if (usedCmp != 0) return usedCmp;
            int catCmp = Integer.compare(a.category, b.category);
            if (catCmp != 0) return catCmp;
            return a.title.compareToIgnoreCase(b.title);
        });
        return out;
    }

    /** Fuzzy score: 4 = exact prefix, 3 = word-start, 2 = substring, 1 = subsequence, 0 = no match. */
    static int matchScore(String text, String query) {
        if (query == null || query.isEmpty()) return 1;
        if (text == null || text.isEmpty()) return 0;
        String q = query.toLowerCase(Locale.ROOT).trim();
        if (q.isEmpty()) return 1;
        return matchScoreLower(text.toLowerCase(Locale.ROOT), q);
    }

    private static int matchScoreLower(String t, String q) {
        if (q == null || q.isEmpty()) return 1;
        if (t == null || t.isEmpty()) return 0;
        if (t.startsWith(q)) return 4;
        int idx = t.indexOf(q);
        if (idx > 0) {
            char prev = t.charAt(idx - 1);
            if (prev == ' ' || prev == '-' || prev == '_' || prev == '.') return 3;
            return 2;
        }
        // Subsequence fuzzy match (e.g., "yt" -> "YouTube", "ws" -> "Wallpaper Sync")
        int qi = 0;
        for (int ti = 0; ti < t.length() && qi < q.length(); ti++) {
            if (t.charAt(ti) == q.charAt(qi)) qi++;
        }
        return qi == q.length() ? 1 : 0;
    }

    private void renderMatches(String rawQuery) {
        String q = rawQuery == null ? "" : rawQuery.trim();
        if (q.isEmpty()) {
            hidePooledRowsFrom(0);
            visibleResultCount = 0;
            countBadge.setText("");
            emptyView.setVisibility(View.GONE);
            scroll.setVisibility(View.GONE);
            return;
        }
        if (!catalogReady) return;
        String qLower = q.toLowerCase(Locale.ROOT);
        List<Item> matched = new ArrayList<>();
        List<Integer> scores = new ArrayList<>();
        for (Item item : catalog) {
            if (activeCategory != CAT_ALL && item.category != activeCategory) continue;
            int titleScore = matchScoreLower(item.titleLower, qLower);
            int subScore = matchScoreLower(item.subtitleLower, qLower) > 1 ? 1 : 0;
            int kwScore = matchScoreLower(item.keywordsLower, qLower) >= 2 ? 2 : 0;
            int score = Math.max(titleScore, Math.max(subScore, kwScore));
            if (score > 0) {
                matched.add(item);
                scores.add(score);
            }
        }
        // Sort by descending match score, then recent usage, then alphabetical
        List<Integer> idx = new ArrayList<>(matched.size());
        for (int i = 0; i < matched.size(); i++) idx.add(i);
        Collections.sort(idx, (a, b) -> {
            int cmp = Integer.compare(scores.get(b), scores.get(a));
            if (cmp != 0) return cmp;
            Item ia = matched.get(a);
            Item ib = matched.get(b);
            int usedCmp = Long.compare(ib.lastUsedMs, ia.lastUsedMs);
            if (usedCmp != 0) return usedCmp;
            return ia.title.compareToIgnoreCase(ib.title);
        });

        int limit = Math.min(idx.size(), MAX_RESULTS);
        visibleResultCount = limit;
        countBadge.setText(idx.size() == 1 ? "1 result" : idx.size() + " results");
        emptyView.setVisibility(limit == 0 ? View.VISIBLE : View.GONE);
        scroll.setVisibility(limit == 0 ? View.GONE : View.VISIBLE);
        boolean smooth = host.animations && !host.reducedMotion;
        for (int i = 0; i < limit; i++) {
            RowHolder holder = obtainRowHolder(i, smooth);
            bindRowHolder(holder, matched.get(idx.get(i)), qLower, i == 0, i == limit - 1);
            if (holder.row.getVisibility() != View.VISIBLE) {
                holder.row.setVisibility(View.VISIBLE);
            }
        }
        hidePooledRowsFrom(limit);
        updateScrollMaxHeight(input.hasFocus());
        scroll.scrollTo(0, 0);
    }

    private void hidePooledRowsFrom(int start) {
        for (int i = start; i < rowPool.size(); i++) {
            RowHolder h = rowPool.get(i);
            h.boundItem = null;
            h.iconView.setTag(null);
            if (h.row.getVisibility() != View.GONE) {
                h.row.setVisibility(View.GONE);
            }
        }
    }

    private RowHolder obtainRowHolder(int index, boolean smooth) {
        if (index < rowPool.size()) return rowPool.get(index);
        LinearLayout row = new LinearLayout(host);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        row.setLayoutParams(lp);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(AppleTvUi.tileDrawable(host, palette));
        row.setPadding(dp(12), dp(9), dp(14), dp(9));
        row.setFocusable(true);
        row.setClickable(true);

        ImageView iconView = new ImageView(host);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dp(26), dp(26));
        iLp.setMarginEnd(dp(12));
        iconView.setLayoutParams(iLp);
        iconView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        row.addView(iconView);

        LinearLayout col = new LinearLayout(host);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.setOrientation(LinearLayout.VERTICAL);
        col.setDuplicateParentStateEnabled(true);

        TextView title = new TextView(host);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        title.setTextColor(AppleTvUi.tileTextColors(palette));
        title.setTypeface(AppleTvUi.sansRegular());
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setDuplicateParentStateEnabled(true);
        col.addView(title);

        TextView sub = new TextView(host);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        sub.setTextColor(AppleTvUi.tileSubColors(palette));
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        sub.setDuplicateParentStateEnabled(true);
        col.addView(sub);
        row.addView(col);

        TextView hint = new TextView(host);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        hint.setTextColor(AppleTvUi.tileSubColors(palette));
        hint.setDuplicateParentStateEnabled(true);
        hint.setPadding(dp(10), 0, 0, 0);
        row.addView(hint);

        final RowHolder holder = new RowHolder(row, iconView, title, sub, hint);
        row.setOnClickListener(v -> {
            if (dismissing || actionLaunched) return;
            UiFeedback.playClick(v);
            actionLaunched = true;
            dismiss();
            if (holder.boundItem != null && holder.boundItem.action != null) {
                holder.boundItem.action.run();
            }
        });
        row.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN
                    && (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)) {
                return true;
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN && holder.isFirst && keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                filterChips[activeCategory].requestFocus();
                return true;
            }
            if (event.getAction() == KeyEvent.ACTION_UP && keyCode == KeyEvent.KEYCODE_BACK) {
                dismiss();
                return true;
            }
            return false;
        });
        Motion.attachSmoothFocus(row, smooth, Motion.ROW_FOCUS_SCALE);
        resultsBox.addView(row);
        rowPool.add(holder);
        return holder;
    }

    private void bindRowHolder(RowHolder holder, Item item, String queryLower, boolean isFirst, boolean isLast) {
        holder.boundItem = item;
        holder.isFirst = isFirst;
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) holder.row.getLayoutParams();
        int wantMargin = isLast ? 0 : dp(6);
        if (lp.bottomMargin != wantMargin) {
            lp.bottomMargin = wantMargin;
            holder.row.setLayoutParams(lp);
        }
        if (!holder.row.isFocused()) {
            holder.row.animate().cancel();
            holder.row.setScaleX(1f);
            holder.row.setScaleY(1f);
        }

        if (item.icon != null) {
            holder.iconView.setTag(null);
            holder.iconView.setImageTintList(null);
            holder.iconView.setDuplicateParentStateEnabled(false);
            holder.iconView.setImageDrawable(item.icon);
        } else if (item.packageName != null) {
            holder.iconView.setImageTintList(null);
            holder.iconView.setDuplicateParentStateEnabled(false);
            bindAppIconAsync(holder.iconView, item.packageName);
        } else if (item.iconRes != 0) {
            holder.iconView.setTag(null);
            holder.iconView.setImageResource(item.iconRes);
            holder.iconView.setImageTintList(AppleTvUi.tileIconColors(palette));
            holder.iconView.setDuplicateParentStateEnabled(true);
        } else {
            holder.iconView.setTag(null);
            holder.iconView.setImageDrawable(null);
        }

        holder.title.setText(highlightMatch(item.title, item.titleLower, queryLower, palette.accent));
        if (!item.subtitle.isEmpty()) {
            holder.sub.setText(item.subtitle);
            if (holder.sub.getVisibility() != View.VISIBLE) holder.sub.setVisibility(View.VISIBLE);
        } else if (holder.sub.getVisibility() != View.GONE) {
            holder.sub.setVisibility(View.GONE);
        }
        holder.hint.setText(item.category == CAT_APPS ? "Open" : item.category == CAT_INPUTS ? "Switch" : "Run");
    }

    private void bindAppIconAsync(ImageView iconView, String pkg) {
        Drawable cached = ICON_CACHE.get(pkg);
        if (cached != null) {
            iconView.setTag(pkg);
            Drawable.ConstantState cs = cached.getConstantState();
            iconView.setImageDrawable(cs != null ? cs.newDrawable(host.getResources()) : cached);
            return;
        }
        iconView.setTag(pkg);
        iconView.setImageDrawable(null);
        LauncherExecutors.io().execute(() -> {
            Drawable loaded = null;
            try {
                loaded = host.getPackageManager().getApplicationIcon(pkg);
            } catch (Throwable ignored) {
            }
            if (loaded != null) {
                ICON_CACHE.put(pkg, loaded);
            }
            final Drawable icon = loaded;
            LauncherExecutors.main().post(() -> {
                if (!popup.isShowing() || host.isFinishing() || host.isDestroyed()) return;
                if (!pkg.equals(iconView.getTag())) return;
                if (icon != null) {
                    Drawable.ConstantState cs = icon.getConstantState();
                    iconView.setImageDrawable(cs != null ? cs.newDrawable(host.getResources()) : icon);
                }
            });
        });
    }

    static CharSequence highlightMatch(String title, String titleLower, String queryLower, int accentColor) {
        if (title == null || titleLower == null || queryLower == null || queryLower.isEmpty()) return title;
        int idx = titleLower.indexOf(queryLower);
        // Lower-casing can change the length (e.g. Turkish dotted I), so offsets may not map onto title.
        if (idx < 0 || titleLower.length() != title.length()) return title;
        int end = Math.min(title.length(), idx + queryLower.length());
        if (end <= idx) return title;
        SpannableString span = new SpannableString(title);
        span.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), idx, end,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        span.setSpan(new android.text.style.UnderlineSpan(), idx, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return span;
    }

    private int dp(int v) {
        return Math.round(v * density);
    }
}
