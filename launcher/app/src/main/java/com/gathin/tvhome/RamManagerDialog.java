package com.gathin.tvhome;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * Interactive TV RAM Cleaner & Memory Manager dialog.
 * Shows live /proc/meminfo usage bar, one-tap MemoryBooster action, and a list of
 * recently active apps with direct 1-click access to Android's App Info / Force Stop.
 */
final class RamManagerDialog {
    private RamManagerDialog() {}

    static void show(Context ctx, Runnable onMemoryChanged) {
        if (ctx == null) return;
        if (ctx instanceof android.app.Activity
                && (((android.app.Activity) ctx).isFinishing() || ((android.app.Activity) ctx).isDestroyed())) {
            return;
        }
        final float d = ctx.getResources().getDisplayMetrics().density;
        final Config cfg = Config.load(ctx);
        final boolean reduceTransparency = cfg.reduceTransparency;
        final TvOsTheme.Palette palette = TvOsTheme.resolve(ctx, cfg);
        final boolean animations = cfg.animations;
        final boolean reducedMotion = cfg.reducedMotion;
        final boolean[] dismissing = {false};
        final boolean[] skipAnim = {false};
        final int[] animToken = {0};
        final View[] animRefs = new View[2];
        final Dialog dialog = new Dialog(ctx, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {
            @Override
            public void dismiss() {
                if (skipAnim[0] || dismissing[0] || !isShowing() || !animations || !Motion.animatorsEnabled() || animRefs[1] == null) {
                    animToken[0]++;
                    if (animRefs[0] != null) animRefs[0].animate().cancel();
                    if (animRefs[1] != null) animRefs[1].animate().cancel();
                    dismissing[0] = false;
                    skipAnim[0] = false;
                    if (isShowing()) {
                        try {
                            super.dismiss();
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                    return;
                }
                dismissing[0] = true;
                Motion.animateModalClose(animRefs[0], animRefs[1], true, reducedMotion, animToken, () -> {
                    dismissing[0] = false;
                    if (isShowing()) {
                        try {
                            super.dismiss();
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                });
            }
        };
        final Runnable dismissImmediate = () -> {
            skipAnim[0] = true;
            dismissing[0] = false;
            dialog.dismiss();
        };
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            win.setDimAmount(0f);
        }

        android.widget.FrameLayout outer = new android.widget.FrameLayout(ctx);
        outer.setClipChildren(false);
        outer.setClipToPadding(false);

        View scrimBackdrop = new View(ctx);
        scrimBackdrop.setFocusable(false);
        scrimBackdrop.setBackgroundColor(palette.scrimColor);
        scrimBackdrop.setOnClickListener(v -> dialog.dismiss());
        outer.addView(scrimBackdrop, new android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout card = new LinearLayout(ctx);
        animRefs[0] = scrimBackdrop;
        animRefs[1] = card;
        card.setFocusable(false);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(d, 20), dp(d, 22), dp(d, 20), dp(d, 20));
        card.setClickable(true);
        card.setClipChildren(true);
        card.setClipToPadding(true);
        card.setClipToOutline(true);
        card.setBackground(AppleTvUi.dialogDrawable(ctx, palette));
        android.widget.FrameLayout.LayoutParams cardLp = new android.widget.FrameLayout.LayoutParams(
                dp(d, 640), android.view.ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        cardLp.leftMargin = dp(d, 48);
        cardLp.rightMargin = dp(d, 48);
        cardLp.topMargin = dp(d, 28);
        cardLp.bottomMargin = dp(d, 28);
        outer.addView(card, cardLp);

        int insetH = dp(d, 6);

        // Header row
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setBaselineAligned(true);
        header.setGravity(Gravity.BOTTOM);
        LinearLayout.LayoutParams headerLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        headerLp.setMarginStart(insetH);
        headerLp.setMarginEnd(insetH);
        card.addView(header, headerLp);

        TextView title = new TextView(ctx);
        title.setText(R.string.ram_manager_title);
        title.setTextSize(22f);
        title.setTextColor(palette.textPrimary);
        title.setTypeface(AppleTvUi.sansMedium());
        header.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final TextView pctBadge = new TextView(ctx);
        pctBadge.setTextSize(15f);
        pctBadge.setTextColor(palette.textSecondary);
        pctBadge.setTypeface(AppleTvUi.sansRegular());
        header.addView(pctBadge);

        // Memory summary text
        final TextView summary = new TextView(ctx);
        summary.setTextSize(14f);
        summary.setTextColor(palette.textPrimary);
        summary.setTypeface(AppleTvUi.sansRegular());
        LinearLayout.LayoutParams sumLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sumLp.topMargin = dp(d, 8);
        sumLp.setMarginStart(insetH);
        sumLp.setMarginEnd(insetH);
        card.addView(summary, sumLp);

        // Visual RAM bar track + fill
        LinearLayout barTrack = new LinearLayout(ctx);
        barTrack.setOrientation(LinearLayout.HORIZONTAL);
        barTrack.setBackground(roundRect(palette.sliderTrack, dp(d, 5), 0, 0));
        LinearLayout.LayoutParams trackLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(d, 10));
        trackLp.topMargin = dp(d, 10);
        trackLp.setMarginStart(insetH);
        trackLp.setMarginEnd(insetH);
        card.addView(barTrack, trackLp);

        final View barFill = new View(ctx);
        final View barRest = new View(ctx);
        barTrack.addView(barFill, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 50f));
        barTrack.addView(barRest, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 50f));

        // Status feedback line
        final TextView statusLine = new TextView(ctx);
        statusLine.setTextSize(13f);
        statusLine.setTextColor(palette.accent);
        statusLine.setTypeface(AppleTvUi.sansRegular());
        statusLine.setVisibility(View.GONE);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = dp(d, 10);
        stLp.setMarginStart(insetH);
        stLp.setMarginEnd(insetH);
        card.addView(statusLine, stLp);

        // Primary Boost button
        final TextView boostBtn = new TextView(ctx);
        boostBtn.setText(R.string.ram_manager_boost_btn);
        boostBtn.setTextSize(15.5f);
        boostBtn.setTextColor(new android.content.res.ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_focused},
                        new int[]{android.R.attr.state_pressed},
                        new int[]{}
                },
                new int[]{palette.textFocused, palette.textFocused, palette.accentOnFill}
        ));
        boostBtn.setTypeface(AppleTvUi.sansMedium());
        boostBtn.setGravity(Gravity.CENTER);
        boostBtn.setPadding(dp(d, 18), dp(d, 12), dp(d, 18), dp(d, 12));
        boostBtn.setFocusable(true);
        boostBtn.setFocusableInTouchMode(true);
        boostBtn.setBackground(pillSelector(d, palette.accentFill, palette.accentFocusFill, palette.cardPressed, palette.rowBorder));
        AppleTvUi.attachRowFocus(boostBtn, animations, reducedMotion, Motion.ROW_FOCUS_SCALE, Motion.ROW_FOCUS_MS, null);
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        btnLp.topMargin = dp(d, 14);
        btnLp.setMarginStart(insetH);
        btnLp.setMarginEnd(insetH);
        card.addView(boostBtn, btnLp);

        // Android 14+ informational note (transparent & honest)
        if (!MemoryBooster.canKillOtherApps()) {
            TextView note = new TextView(ctx);
            note.setText(R.string.ram_manager_api34_note);
            note.setTextSize(12f);
            note.setTextColor(palette.textSecondary);
            note.setTypeface(AppleTvUi.sansRegular());
            LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            noteLp.topMargin = dp(d, 10);
            noteLp.setMarginStart(insetH);
            noteLp.setMarginEnd(insetH);
            card.addView(note, noteLp);
        }

        // Section label for recent apps
        TextView secLabel = new TextView(ctx);
        secLabel.setText(R.string.ram_manager_recent_apps);
        secLabel.setTextSize(13f);
        secLabel.setTextColor(palette.textPrimary);
        secLabel.setTypeface(AppleTvUi.sansRegular());
        LinearLayout.LayoutParams secLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        secLp.topMargin = dp(d, 14);
        secLp.bottomMargin = dp(d, 6);
        secLp.setMarginStart(insetH);
        secLp.setMarginEnd(insetH);
        card.addView(secLabel, secLp);

        AppleTvUi.MaxHeightScrollView scroll = new AppleTvUi.MaxHeightScrollView(ctx, dp(d, 286));
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(d, 18));
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        card.addView(scroll, scrollLp);

        final LinearLayout listBox = new LinearLayout(ctx);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setClipChildren(false);
        listBox.setClipToPadding(false);
        listBox.setPadding(dp(d, 8), dp(d, 4), dp(d, 8), dp(d, 8));
        scroll.addView(listBox, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));

        final boolean[] busy = {false};
        final Context appCtx = ctx.getApplicationContext();
        boostBtn.setOnClickListener(v -> {
            if (busy[0]) return;
            busy[0] = true;
            boostBtn.setText(R.string.boost_ram_running);
            LauncherExecutors.io().execute(() -> {
                MemoryBooster.BoostResult res = MemoryBooster.boost(appCtx);
                LauncherExecutors.main().post(() -> {
                    busy[0] = false;
                    if (!hostAlive(ctx) || !dialog.isShowing()) return;
                    boostBtn.setText(R.string.ram_manager_boost_btn);
                    applySnapshot(d, palette, res.after, summary, pctBadge, barFill, barRest);
                    statusLine.setText(MemoryBooster.formatResultMessage(ctx, res));
                    statusLine.setVisibility(View.VISIBLE);
                    if (onMemoryChanged != null) onMemoryChanged.run();
                });
            });
        });

        // Populate recent / background apps asynchronously
        final int rowIconSide = Math.max(24, dp(d, 28));
        LauncherExecutors.io().execute(() -> {
            MemoryBooster.Snapshot snap = MemoryBooster.readSnapshot(appCtx);
            List<MemoryBooster.RecentApp> apps = MemoryBooster.recentHeavyApps(appCtx, 12);
            PackageManager pm = appCtx.getPackageManager();
            Drawable[] icons = new Drawable[apps.size()];
            for (int i = 0; i < apps.size(); i++) {
                try {
                    icons[i] = AppAdapter.optimizeDrawable(appCtx,
                            pm.getApplicationIcon(apps.get(i).packageName), rowIconSide, rowIconSide);
                } catch (Throwable ignored) {
                }
            }
            LauncherExecutors.main().post(() -> {
                if (!hostAlive(ctx) || !dialog.isShowing()) return;
                applySnapshot(d, palette, snap, summary, pctBadge, barFill, barRest);
                listBox.removeAllViews();
                if (apps.isEmpty()) {
                    TextView empty = new TextView(ctx);
                    empty.setText(R.string.ram_manager_no_recent);
                    empty.setTextSize(14f);
                    empty.setTextColor(palette.textSecondary);
                    empty.setPadding(dp(d, 8), dp(d, 12), dp(d, 8), dp(d, 12));
                    listBox.addView(empty);
                } else {
                    for (int i = 0; i < apps.size(); i++) {
                        listBox.addView(buildAppRow(ctx, d, palette, icons[i], apps.get(i),
                                dismissImmediate, animations, reducedMotion, i == apps.size() - 1));
                    }
                }
            });
        });

        dialog.setContentView(outer);
        dialog.setOnShowListener(di -> {
            dismissing[0] = false;
            Motion.animateModalOpen(scrimBackdrop, card, animations, reducedMotion, animToken);
            boostBtn.requestFocus();
        });
        dialog.show();
    }

    private static void applySnapshot(float d, TvOsTheme.Palette palette, MemoryBooster.Snapshot snap,
                                      TextView summary, TextView pctBadge, View barFill, View barRest) {
        summary.setText(snap.usedMb + " / " + snap.totalMb + " MB used  ·  " + snap.freeMb + " MB free");
        pctBadge.setText(snap.usedPercent + "% used");
        int barColor = snap.usedPercent >= 82 ? palette.statusErr
                : (snap.usedPercent >= 65 ? palette.statusWarn : palette.statusOk);
        barFill.setBackground(roundRect(barColor, dp(d, 5), 0, 0));
        ((LinearLayout.LayoutParams) barFill.getLayoutParams()).weight = Math.max(1f, snap.usedPercent);
        ((LinearLayout.LayoutParams) barRest.getLayoutParams()).weight = Math.max(0.1f, 100f - snap.usedPercent);
        barFill.requestLayout();
        barRest.requestLayout();
    }

    private static boolean hostAlive(Context ctx) {
        return !(ctx instanceof android.app.Activity)
                || (!((android.app.Activity) ctx).isFinishing() && !((android.app.Activity) ctx).isDestroyed());
    }

    private static View buildAppRow(Context ctx, float d, TvOsTheme.Palette palette,
                                    Drawable preloadedIcon, MemoryBooster.RecentApp app,
                                    Runnable dismissImmediate, boolean animations,
                                    boolean reducedMotion, boolean isLast) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(d, 14), dp(d, 9), dp(d, 14), dp(d, 9));
        row.setFocusable(true);
        row.setClickable(true);
        row.setDescendantFocusability(LinearLayout.FOCUS_BLOCK_DESCENDANTS);
        row.setBackground(AppleTvUi.rowDrawable(ctx, palette));
        AppleTvUi.attachRowFocus(row, animations, reducedMotion, null);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = isLast ? 0 : dp(d, 6);
        row.setLayoutParams(rlp);

        ImageView icon = new ImageView(ctx);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (preloadedIcon != null) {
            icon.setImageDrawable(preloadedIcon);
        }
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(d, 28), dp(d, 28));
        ilp.setMarginEnd(dp(d, 12));
        row.addView(icon, ilp);

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setDuplicateParentStateEnabled(true);
        row.addView(textCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView name = new TextView(ctx);
        name.setText(app.label);
        name.setTextSize(15f);
        name.setTextColor(AppleTvUi.rowTitleColors(palette));
        name.setTypeface(Typeface.SANS_SERIF, Typeface.NORMAL);
        name.setSingleLine(true);
        name.setDuplicateParentStateEnabled(true);
        textCol.addView(name);

        if (app.lastUsedMs > 0L) {
            TextView sub = new TextView(ctx);
            sub.setText(LastOpened.describe(ctx, app.lastUsedMs));
            sub.setTextSize(12f);
            sub.setTextColor(AppleTvUi.rowValueColors(palette));
            sub.setTypeface(Typeface.SANS_SERIF, Typeface.NORMAL);
            sub.setSingleLine(true);
            sub.setDuplicateParentStateEnabled(true);
            textCol.addView(sub);
        }

        TextView action = new TextView(ctx);
        action.setText(R.string.ram_manager_app_info);
        action.setTextSize(13f);
        action.setTextColor(AppleTvUi.rowValueColors(palette));
        action.setTypeface(Typeface.SANS_SERIF, Typeface.NORMAL);
        action.setDuplicateParentStateEnabled(true);
        row.addView(action);

        row.setOnClickListener(v -> {
            Intent info = SystemSettings.appInfo(ctx, app.packageName);
            if (info != null) {
                dismissImmediate.run();
                try {
                    info.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(info);
                } catch (Throwable ignored) {
                    Toast.makeText(ctx, R.string.not_available, Toast.LENGTH_SHORT).show();
                }
            } else {
                Toast.makeText(ctx, R.string.not_available, Toast.LENGTH_SHORT).show();
            }
        });
        return row;
    }

    private static StateListDrawable pillSelector(float d, int normalColor, int focusedColor,
                                              int pressedColor, int restBorder) {
        int r = dp(d, TvOsTheme.ACTION_RADIUS_DP);
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_pressed}, roundRect(pressedColor, r, Color.TRANSPARENT, 0));
        sld.addState(new int[]{android.R.attr.state_focused}, roundRect(focusedColor, r, Color.TRANSPARENT, 0));
        sld.addState(new int[]{}, roundRect(normalColor, r, restBorder, Math.max(1, dp(d, 1))));
        return sld;
    }

    private static GradientDrawable roundRect(int fillColor, int radiusPx, int strokeColor, int strokePx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fillColor);
        gd.setCornerRadius(radiusPx);
        if (strokePx > 0) gd.setStroke(strokePx, strokeColor);
        return gd;
    }

    private static int dp(float d, int v) {
        return Math.round(v * d);
    }
}
