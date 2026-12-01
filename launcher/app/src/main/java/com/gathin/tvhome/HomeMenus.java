package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/**
 * Package-private popup and header menu builder for {@link MainActivity}: glass dropdowns,
 * top gear menu, and settings long-press menu.
 */
final class HomeMenus {
    private static final DecelerateInterpolator DROP_INTERPOLATOR = new DecelerateInterpolator(1.6f);

    private HomeMenus() {
    }

    static PopupWindow glassPopup(MainActivity host, View panel, int width) {
        TvOsTheme.Palette p = TvOsTheme.resolve(host, Config.load(host));
        panel.setBackground(AppleTvUi.popupPanelDrawable(host, p));
        panel.forceHasOverlappingRendering(false);
        final boolean[] dismissing = {false};
        final PopupWindow popup = new PopupWindow(panel, width, ViewGroup.LayoutParams.WRAP_CONTENT, true) {
            @Override
            public void dismiss() {
                if (dismissing[0] || !isShowing() || !host.animations || !Motion.animatorsEnabled()) {
                    panel.animate().cancel();
                    dismissing[0] = false;
                    if (isShowing()) {
                        try {
                            super.dismiss();
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                    return;
                }
                dismissing[0] = true;
                panel.animate().cancel();
                panel.setPivotY(0f);
                long dur = host.reducedMotion ? 65L : 105L;
                panel.animate()
                        .alpha(0f)
                        .scaleY(host.reducedMotion ? 1f : 0.96f)
                        .translationY(host.reducedMotion ? 0f : -5f * host.density)
                        .setDuration(dur)
                        .setInterpolator(DROP_INTERPOLATOR)
                        .withEndAction(() -> {
                            dismissing[0] = false;
                            if (isShowing()) {
                                try {
                                    super.dismiss();
                                } catch (IllegalArgumentException ignored) {
                                }
                            }
                        })
                        .start();
            }
        };
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT)); // needed for Back to dismiss
        popup.setOutsideTouchable(true);
        popup.setAnimationStyle(0);
        popup.setElevation(0f);
        popup.setOnDismissListener(() -> {
            if (host.openPopup == popup) host.openPopup = null;
        });
        host.openPopup = popup;
        return popup;
    }

    /** Drop in: fade and unfold from the top edge, hanging under the anchor pill. */
    static void dropIn(PopupWindow popup, View panel, View anchor, int gravity,
                       float density, boolean animations, boolean reducedMotion) {
        if (!animations || !Motion.animatorsEnabled()) {
            panel.setAlpha(1f);
            panel.setScaleY(1f);
            panel.setTranslationY(0f);
            popup.showAsDropDown(anchor, 0, (int) (10 * density), gravity);
            return;
        }
        panel.setAlpha(0f);
        panel.setPivotY(0f);
        panel.setScaleY(reducedMotion ? 1f : 0.95f);
        panel.setTranslationY(reducedMotion ? 0f : -6 * density);
        popup.showAsDropDown(anchor, 0, (int) (10 * density), gravity);
        springIn(panel, reducedMotion);
    }

    /** Smoothly springs a popup panel into place (scaleY + translationY) with alpha fade. */
    static void springIn(View panel, boolean reducedMotion) {
        if (!Motion.animatorsEnabled()) {
            panel.setAlpha(1f);
            panel.setScaleY(1f);
            panel.setTranslationY(0f);
            return;
        }
        if (reducedMotion) {
            panel.animate().alpha(1f).scaleY(1f).translationY(0f)
                    .setDuration(Motion.REDUCED_MS)
                    .setInterpolator(DROP_INTERPOLATOR).start();
            return;
        }
        panel.animate().alpha(1f).setDuration(95).setInterpolator(DROP_INTERPOLATOR).start();
        SpringAnimation sy = new SpringAnimation(panel, DynamicAnimation.SCALE_Y, 1f);
        SpringAnimation ty = new SpringAnimation(panel, DynamicAnimation.TRANSLATION_Y, 0f);
        sy.setSpring(new SpringForce(1f).setStiffness(640f).setDampingRatio(0.88f));
        ty.setSpring(new SpringForce(0f).setStiffness(640f).setDampingRatio(0.88f));
        sy.start();
        ty.start();
    }

    static View addSeparator(Context ctx, LinearLayout rows, float density) {
        TvOsTheme.Palette p = TvOsTheme.resolve(ctx, Config.load(ctx));
        View line = new View(ctx);
        line.setBackgroundColor(p.dividerColor);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, (int) density));
        int m = (int) (2 * density), h = (int) (10 * density);
        lp.setMargins(h, m, h, m);
        rows.addView(line, lp);
        return line;
    }

    static View addInputRow(LayoutInflater inflater, LinearLayout rows, PopupWindow popup,
                            int iconRes, String title, int state, Runnable action) {
        Context ctx = inflater.getContext();
        TvOsTheme.Palette p = TvOsTheme.resolve(ctx, Config.load(ctx));
        View row = inflater.inflate(R.layout.item_input, rows, false);
        ImageView icon = row.findViewById(R.id.icon);
        TextView titleView = row.findViewById(R.id.title);
        TextView status = row.findViewById(R.id.status);
        icon.setImageResource(iconRes);
        titleView.setText(title);
        View dot = row.findViewById(R.id.dot);
        if (state == android.media.tv.TvInputManager.INPUT_STATE_CONNECTED) {
            status.setText(R.string.connected);
            dot.setVisibility(View.VISIBLE);
        } else if (state == android.media.tv.TvInputManager.INPUT_STATE_DISCONNECTED) {
            status.setText(R.string.not_connected);
            dot.setVisibility(View.GONE);
        } else {
            status.setVisibility(View.GONE);
            dot.setVisibility(View.GONE);
        }
        AppleTvUi.applyPopupRowVisual(ctx, row, titleView, status, icon, p);
        boolean anim = !(ctx instanceof MainActivity) || ((MainActivity) ctx).animations;
        boolean red = (ctx instanceof MainActivity) && ((MainActivity) ctx).reducedMotion;
        AppleTvUi.attachRowFocus(row, anim, red, null);
        row.setOnClickListener(v -> {
            UiFeedback.playClick(v);
            popup.dismiss();
            action.run();
        });
        rows.addView(row);
        return row;
    }

    static void addSettingsMenuRow(LayoutInflater inflater, LinearLayout rows, PopupWindow popup,
                                   int title, Runnable action) {
        Context ctx = inflater.getContext();
        TvOsTheme.Palette p = TvOsTheme.resolve(ctx, Config.load(ctx));
        View row = inflater.inflate(R.layout.item_input, rows, false);
        row.findViewById(R.id.icon).setVisibility(View.GONE);
        row.findViewById(R.id.dot).setVisibility(View.GONE);
        row.findViewById(R.id.status).setVisibility(View.GONE);
        TextView titleView = row.findViewById(R.id.title);
        titleView.setText(title);
        AppleTvUi.applyPopupRowVisual(ctx, row, titleView, null, null, p);
        boolean anim = !(ctx instanceof MainActivity) || ((MainActivity) ctx).animations;
        boolean red = (ctx instanceof MainActivity) && ((MainActivity) ctx).reducedMotion;
        AppleTvUi.attachRowFocus(row, anim, red, null);
        row.setOnClickListener(v -> {
            UiFeedback.playClick(v);
            popup.dismiss();
            action.run();
        });
        // The OK-up after opening the menu must not activate its first row.
        final boolean[] pressed = {false};
        row.setOnKeyListener((v, code, event) -> {
            if (code != KeyEvent.KEYCODE_DPAD_CENTER && code != KeyEvent.KEYCODE_ENTER) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) pressed[0] = true;
                return true;
            }
            boolean activate = pressed[0];
            pressed[0] = false;
            if (activate) {
                UiFeedback.playClick(v);
                popup.dismiss();
                action.run();
            }
            return true;
        });
        rows.addView(row);
    }

    /** top_menu: the gear's dropdown, standing in for the Inputs, Wi-Fi and Settings pills. */
    static void showTopMenu(MainActivity host) {
        View anchor = host.findViewById(R.id.btnSettings);
        LayoutInflater inflater = host.getLayoutInflater();
        View panel = inflater.inflate(R.layout.popup_inputs, host.root, false);
        LinearLayout rows = panel.findViewById(R.id.rows);
        PopupWindow popup = glassPopup(host, panel, (int) (220 * host.density));
        if (host.showInputsMenuRow) {
            addInputRow(inflater, rows, popup, R.drawable.ic_input, host.getString(R.string.inputs), -1,
                    () -> host.root.post(() -> TvInputRouter.showInputs(host)));
        }
        addInputRow(inflater, rows, popup, R.drawable.ic_wifi, host.getString(R.string.quick_network), -1,
                host::openNetworkPill);
        CharSequence network = host.wifiIconOnly ? host.btnWifi.getContentDescription() : host.btnWifi.getText();
        if (!TextUtils.isEmpty(network)) {
            TextView status = rows.getChildAt(rows.getChildCount() - 1).findViewById(R.id.status);
            status.setText(network);
            status.setVisibility(View.VISIBLE);
        }
        addInputRow(inflater, rows, popup, R.drawable.ic_swap_vert, host.getString(R.string.reorder), -1,
                host::toggleReorder);
        if (host.launcherSettingsButton) {
            addInputRow(inflater, rows, popup, R.drawable.ic_home_settings_pill,
                    host.getString(R.string.launcher_settings), -1,
                    () -> host.openOwnedActivity(new Intent(host, LauncherSettingsActivity.class),
                            anchor, MainActivity.LAUNCHER_SETTINGS_REQUEST));
        } else {
            addInputRow(inflater, rows, popup, R.drawable.ic_settings, host.getString(R.string.settings), -1,
                    () -> host.open(host.systemIntent(Settings.ACTION_SETTINGS)));
        }
        panel.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        popup.setWidth(Math.max((int) (220 * host.density),
                Math.min(panel.getMeasuredWidth(), (int) (360 * host.density))));
        dropIn(popup, panel, anchor,
                host.getResources().getBoolean(R.bool.rtl_menu_bar) ? Gravity.START : Gravity.END,
                host.density, host.animations, host.reducedMotion);
        rows.getChildAt(0).requestFocus();
    }

    /** The header opens launcher settings directly; hold OK keeps the extra home actions available. */
    static void showSettingsMenu(MainActivity host) {
        View anchor = host.findViewById(R.id.btnSettings);
        LayoutInflater inflater = host.getLayoutInflater();
        View panel = inflater.inflate(R.layout.popup_inputs, host.root, false);
        LinearLayout rows = panel.findViewById(R.id.rows);
        PopupWindow popup = glassPopup(host, panel, (int) (200 * host.density));
        if (!host.launcherSettingsButton) {
            addSettingsMenuRow(inflater, rows, popup, R.string.launcher_settings,
                    () -> host.openOwnedActivity(new Intent(host, LauncherSettingsActivity.class),
                            anchor, MainActivity.LAUNCHER_SETTINGS_REQUEST));
        }
        Intent vendor = SystemSettings.vendorIntent(host);
        if (vendor != null) {
            addSettingsMenuRow(inflater, rows, popup, R.string.native_settings, () -> host.open(vendor));
        }
        if (host.moduleCards) {
            addSettingsMenuRow(inflater, rows, popup, R.string.module_cards,
                    () -> host.moduleCardController.showModuleCards(host));
        }
        if (host.dockRow) {
            addSettingsMenuRow(inflater, rows, popup, R.string.dock_edit, host::startDockEdit);
        }
        addSettingsMenuRow(inflater, rows, popup, R.string.search, () -> SpotlightDialog.show(host));
        addSettingsMenuRow(inflater, rows, popup, R.string.wallpaper_sync_title,
                () -> host.openOwnedActivity(new Intent(host, WallpaperSyncActivity.class), anchor, -1));
        addSettingsMenuRow(inflater, rows, popup, R.string.reorder, host::toggleReorder);
        if (HomeKeyService.canOpenPowerMenu()) {
            addSettingsMenuRow(inflater, rows, popup, R.string.power_menu, HomeKeyService::openPowerMenu);
        }
        panel.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        popup.setWidth(Math.max((int) (200 * host.density), panel.getMeasuredWidth()));
        dropIn(popup, panel, anchor,
                host.getResources().getBoolean(R.bool.rtl_menu_bar) ? Gravity.START : Gravity.END,
                host.density, host.animations, host.reducedMotion);
        rows.getChildAt(0).requestFocus();
    }
}
