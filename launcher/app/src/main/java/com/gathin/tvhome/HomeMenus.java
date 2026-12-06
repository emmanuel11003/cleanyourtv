package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

/**
 * Package-private Native Blue popup and header menu builder for {@link MainActivity}:
 * top dropdown menus, app tile long-press context menu, and settings long-press menu.
 */
final class HomeMenus {
    private HomeMenus() {
    }

    private static final class GlassPopup extends PopupWindow {
        private final View panel;
        private final MainActivity host;
        private boolean dismissing;

        GlassPopup(MainActivity host, View panel, int width) {
            super(panel, width, ViewGroup.LayoutParams.WRAP_CONTENT, true);
            this.host = host;
            this.panel = panel;
        }

        @Override
        public void dismiss() {
            if (dismissing || !isShowing() || !host.animations || !Motion.animatorsEnabled()) {
                dismissImmediate();
                return;
            }
            dismissing = true;
            Motion.animatePopupClose(panel, true, host.reducedMotion, () -> {
                dismissing = false;
                if (isShowing()) {
                    try {
                        super.dismiss();
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            });
        }

        void dismissImmediate() {
            panel.animate().cancel();
            dismissing = false;
            if (isShowing()) {
                try {
                    super.dismiss();
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
    }

    static void dismissImmediate(PopupWindow popup) {
        if (popup == null) return;
        if (popup instanceof GlassPopup) {
            ((GlassPopup) popup).dismissImmediate();
        } else if (popup.isShowing()) {
            try {
                popup.dismiss();
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    static PopupWindow glassPopup(MainActivity host, View panel, int width) {
        if (host.openPopup != null) dismissImmediate(host.openPopup);
        TvOsTheme.Palette p = TvOsTheme.resolve(host, Config.load(host));
        panel.setBackground(AppleTvUi.popupPanelDrawable(host, p));
        panel.forceHasOverlappingRendering(false);
        final PopupWindow popup = new GlassPopup(host, panel, width);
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

    /** Populates the optional Native Blue icon + title + subtitle header inside popup_inputs.xml. */
    static void bindPopupHeader(Context ctx, View panel, Drawable icon, String title,
                                String subtitle, TvOsTheme.Palette p) {
        View header = panel.findViewById(R.id.menuHeader);
        View divider = panel.findViewById(R.id.menuHeaderDivider);
        ImageView iconView = panel.findViewById(R.id.menuHeaderIcon);
        TextView titleView = panel.findViewById(R.id.menuHeaderTitle);
        TextView subView = panel.findViewById(R.id.menuHeaderSubtitle);
        if (header == null || titleView == null) return;
        header.setVisibility(View.VISIBLE);
        if (divider != null) {
            divider.setBackgroundColor(p.dividerColor);
            divider.setVisibility(View.VISIBLE);
        }
        titleView.setText(title != null ? title : "");
        titleView.setTextColor(p.textPrimary);
        if (subView != null) {
            if (subtitle != null && !subtitle.trim().isEmpty()) {
                subView.setText(subtitle.trim());
                subView.setTextColor(p.textSecondary);
                subView.setVisibility(View.VISIBLE);
            } else {
                subView.setVisibility(View.GONE);
            }
        }
        if (iconView != null) {
            if (icon != null) {
                iconView.setImageDrawable(icon);
                iconView.setVisibility(View.VISIBLE);
                final float r = AppleTvUi.dp(ctx, 8);
                iconView.setOutlineProvider(new ViewOutlineProvider() {
                    @Override
                    public void getOutline(View view, Outline outline) {
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
                    }
                });
                iconView.setClipToOutline(true);
            } else {
                iconView.setVisibility(View.GONE);
            }
        }
    }

    /** Drop in: scales smoothly from 0.94 -> 1.00 and fades in over 175ms under anchor pill. */
    static void dropIn(PopupWindow popup, View panel, View anchor, int gravity,
                       float density, boolean animations, boolean reducedMotion) {
        popup.showAsDropDown(anchor, 0, (int) (10 * density), gravity);
        Motion.animatePopupOpen(panel, animations, reducedMotion);
    }

    /** Centered/positioned popup reveal with 0.94 -> 1.00 scale + fade over 175ms. */
    static void springIn(View panel, boolean reducedMotion) {
        Motion.animatePopupOpen(panel, true, reducedMotion);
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
        Config cfg = Config.load(ctx);
        TvOsTheme.Palette p = TvOsTheme.resolve(ctx, cfg);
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
        AppleTvUi.applyPopupRowVisual(ctx, row, titleView, status, icon, p, false);
        AppleTvUi.attachRowFocus(row, cfg.animations, cfg.reducedMotion,
                Motion.POPUP_ROW_FOCUS_SCALE, Motion.POPUP_ROW_FOCUS_MS, null);
        row.setOnClickListener(v -> {
            UiFeedback.playClick(v);
            dismissImmediate(popup);
            action.run();
        });
        rows.addView(row);
        return row;
    }

    static void addSettingsMenuRow(LayoutInflater inflater, LinearLayout rows, PopupWindow popup,
                                   int title, Runnable action) {
        addActionMenuRow(inflater, rows, popup, 0, title, false, action);
    }

    static void addActionMenuRow(LayoutInflater inflater, LinearLayout rows, PopupWindow popup,
                                 int iconRes, int title, boolean destructive, Runnable action) {
        Context ctx = inflater.getContext();
        Config cfg = Config.load(ctx);
        TvOsTheme.Palette p = TvOsTheme.resolve(ctx, cfg);
        View row = inflater.inflate(R.layout.item_input, rows, false);
        ImageView icon = row.findViewById(R.id.icon);
        if (iconRes != 0) {
            icon.setImageResource(iconRes);
            icon.setVisibility(View.VISIBLE);
        } else {
            icon.setVisibility(View.GONE);
        }
        row.findViewById(R.id.dot).setVisibility(View.GONE);
        row.findViewById(R.id.status).setVisibility(View.GONE);
        TextView titleView = row.findViewById(R.id.title);
        titleView.setText(title);
        AppleTvUi.applyPopupRowVisual(ctx, row, titleView, null, iconRes != 0 ? icon : null, p, destructive);
        boolean animFocus = cfg.animations && !cfg.reducedMotion;
        AppleTvUi.attachRowFocus(row, cfg.animations, cfg.reducedMotion,
                Motion.POPUP_ROW_FOCUS_SCALE, Motion.POPUP_ROW_FOCUS_MS, null);
        row.setOnClickListener(v -> {
            UiFeedback.playClick(v);
            dismissImmediate(popup);
            action.run();
        });
        // Contain focus strictly inside the menu AND ignore held OK release from opening long-press.
        final boolean[] pressed = {false};
        row.setOnKeyListener((v, code, event) -> {
            if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                return true;
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                int idx = rows.indexOfChild(v);
                if (code == KeyEvent.KEYCODE_DPAD_UP && idx == 0) return true;
                if (code == KeyEvent.KEYCODE_DPAD_DOWN && idx == rows.getChildCount() - 1) return true;
            }
            if (code != KeyEvent.KEYCODE_DPAD_CENTER && code != KeyEvent.KEYCODE_ENTER) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) {
                    pressed[0] = true;
                    Motion.animateButtonPressDown(v, animFocus);
                }
                return true;
            }
            boolean activate = pressed[0];
            pressed[0] = false;
            Motion.animateButtonPressUp(v, animFocus, Motion.POPUP_ROW_FOCUS_SCALE);
            if (activate && !event.isCanceled()) {
                UiFeedback.playClick(v);
                dismissImmediate(popup);
                action.run();
            }
            return true;
        });
        rows.addView(row);
    }

    /** Clamps popup height cleanly within available screen viewport so long menus scroll rather than clip. */
    static void boundPopupHeight(PopupWindow popup, View panel, int maxHeightPx) {
        if (maxHeightPx > 0 && panel.getMeasuredHeight() > maxHeightPx) {
            popup.setHeight(maxHeightPx);
        }
    }

    /** top_menu: the gear's dropdown, standing in for the Inputs, Wi-Fi and Settings pills. */
    static void showTopMenu(MainActivity host) {
        View anchor = host.findViewById(R.id.btnSettings);
        LayoutInflater inflater = host.getLayoutInflater();
        View panel = inflater.inflate(R.layout.popup_inputs, host.root, false);
        LinearLayout rows = panel.findViewById(R.id.rows);
        PopupWindow popup = glassPopup(host, panel, (int) (236 * host.density));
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
        popup.setWidth(Math.max((int) (236 * host.density),
                Math.min(panel.getMeasuredWidth(), (int) (360 * host.density))));
        boundPopupHeight(popup, panel, Math.round(host.root.getHeight() * 0.72f));
        dropIn(popup, panel, anchor,
                host.getResources().getBoolean(R.bool.rtl_menu_bar) ? Gravity.START : Gravity.END,
                host.density, host.animations, host.reducedMotion);
        rows.getChildAt(0).requestFocus();
    }

    /** The header opens launcher settings directly; hold OK keeps extra home actions in Native Blue. */
    static void showSettingsMenu(MainActivity host) {
        View anchor = host.findViewById(R.id.btnSettings);
        LayoutInflater inflater = host.getLayoutInflater();
        View panel = inflater.inflate(R.layout.popup_inputs, host.root, false);
        LinearLayout rows = panel.findViewById(R.id.rows);
        TvOsTheme.Palette p = TvOsTheme.resolve(host, Config.load(host));
        bindPopupHeader(host, panel, host.getDrawable(R.drawable.ic_settings),
                host.getString(R.string.settings), host.getString(R.string.qs_subtitle_home), p);
        PopupWindow popup = glassPopup(host, panel, (int) (240 * host.density));
        if (!host.launcherSettingsButton) {
            addActionMenuRow(inflater, rows, popup, R.drawable.ic_home_settings_pill,
                    R.string.launcher_settings, false,
                    () -> host.openOwnedActivity(new Intent(host, LauncherSettingsActivity.class),
                            anchor, MainActivity.LAUNCHER_SETTINGS_REQUEST));
        }
        Intent vendor = SystemSettings.vendorIntent(host);
        if (vendor != null) {
            addActionMenuRow(inflater, rows, popup, R.drawable.ic_settings,
                    R.string.native_settings, false, () -> host.open(vendor));
        }
        if (host.moduleCards) {
            addActionMenuRow(inflater, rows, popup, R.drawable.ic_apps,
                    R.string.module_cards, false, () -> host.moduleCardController.showModuleCards(host));
        }
        if (host.dockRow) {
            addActionMenuRow(inflater, rows, popup, R.drawable.ic_dock,
                    R.string.dock_edit, false, host::startDockEdit);
        }
        addActionMenuRow(inflater, rows, popup, R.drawable.ic_search,
                R.string.search, false, () -> SpotlightDialog.show(host));
        addActionMenuRow(inflater, rows, popup, R.drawable.ic_sync,
                R.string.wallpaper_sync_title, false,
                () -> host.openOwnedActivity(new Intent(host, WallpaperSyncActivity.class), anchor, -1));
        addActionMenuRow(inflater, rows, popup, R.drawable.ic_swap_vert,
                R.string.reorder, false, host::toggleReorder);
        if (HomeKeyService.canOpenPowerMenu()) {
            addActionMenuRow(inflater, rows, popup, R.drawable.ic_power,
                    R.string.power_menu, true, HomeKeyService::openPowerMenu);
        }
        popup.setOnDismissListener(() -> {
            if (host.openPopup == popup) host.openPopup = null;
            if (anchor != null && anchor.isAttachedToWindow()) anchor.requestFocus();
        });
        panel.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        popup.setWidth(Math.max((int) (240 * host.density),
                Math.min(panel.getMeasuredWidth(), (int) (340 * host.density))));
        boundPopupHeight(popup, panel, Math.round(host.root.getHeight() * 0.72f));
        dropIn(popup, panel, anchor,
                host.getResources().getBoolean(R.bool.rtl_menu_bar) ? Gravity.START : Gravity.END,
                host.density, host.animations, host.reducedMotion);
        if (rows.getChildCount() > 0) rows.getChildAt(0).requestFocus();
    }
}
