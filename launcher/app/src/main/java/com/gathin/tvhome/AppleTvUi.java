package com.gathin.tvhome;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.HashMap;
import java.util.List;

/**
 * Shared Apple TV-style dark frosted / opaque-accessibility row styling, focus lift, and dialogs.
 * Reuses static selector drawables with zero per-focus bitmap allocation.
 */
final class AppleTvUi {
    private static Typeface sansRegularCache;
    private static Typeface sansMediumCache;
    private static final HashMap<Integer, ColorStateList> COLOR_STATE_CACHE = new HashMap<>(12);
    private static final HashMap<Integer, ColorStateList> PALETTE_TEXT_CACHE = new HashMap<>(24);
    private static final HashMap<Long, Drawable.ConstantState> DRAWABLE_STATE_CACHE = new HashMap<>(48);
    private static final int[][] FOCUS_STATES = new int[][]{
            new int[]{android.R.attr.state_focused},
            new int[]{android.R.attr.state_pressed},
            new int[]{}
    };

    /** Kept for call-site compatibility; palette caches are keyed by immutable palette.id + density. */
    static void invalidatePaletteCaches() {
    }

    static void clearDrawableCaches() {
        DRAWABLE_STATE_CACHE.clear();
    }

    private static Drawable obtainCachedDrawable(Context ctx, int paletteId, int kind,
                                                 java.util.function.Supplier<Drawable> factory) {
        int densityKey = ctx != null ? Math.round(ctx.getResources().getDisplayMetrics().density * 100f) : 0;
        long key = (((long) densityKey) << 24) | (((long) paletteId) << 8) | (kind & 0xFFL);
        Drawable.ConstantState state = DRAWABLE_STATE_CACHE.get(key);
        if (state != null) {
            // Do not pass Resources here: programmatic GradientDrawables start at DENSITY_DEFAULT (160)
            // while radii/strokes are already sized in px for densityKey, so newDrawable(res) would
            // multiply every corner radius and stroke width by (densityDpi / 160).
            return state.newDrawable();
        }
        Drawable created = factory.get();
        if (created != null) {
            Drawable.ConstantState cs = created.getConstantState();
            if (cs != null) {
                DRAWABLE_STATE_CACHE.put(key, cs);
                return cs.newDrawable();
            }
        }
        return created;
    }

    static Typeface sansRegular() {
        if (sansRegularCache == null) sansRegularCache = Typeface.create("sans-serif", Typeface.NORMAL);
        return sansRegularCache;
    }

    static Typeface sansMedium() {
        if (sansMediumCache == null) sansMediumCache = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        return sansMediumCache;
    }

    /** Caches immutable selector ColorStateLists so Settings & Quick Settings avoid 20-45 XML parses per open. */
    static ColorStateList colorStateList(Context ctx, int resId) {
        ColorStateList cached = COLOR_STATE_CACHE.get(resId);
        if (cached != null) return cached;
        ColorStateList loaded = ctx.getColorStateList(resId);
        if (loaded != null) COLOR_STATE_CACHE.put(resId, loaded);
        return loaded;
    }

    private AppleTvUi() {}

    static int dp(Context ctx, int dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    static int panelBgRes(boolean reduceTransparency) {
        return reduceTransparency ? R.drawable.quick_panel_opaque_bg : R.drawable.quick_panel_frosted_bg;
    }

    static int dialogBgRes(boolean reduceTransparency) {
        return reduceTransparency ? R.drawable.quick_panel_opaque_bg : R.drawable.appletv_dialog_frosted_bg;
    }

    static int dialogScrimColor(boolean reduceTransparency) {
        return reduceTransparency ? 0xEB040E1A : 0xCC06101B;
    }

    static final class MaxHeightScrollView extends ScrollView {
        private int maxHeightPx;

        MaxHeightScrollView(Context context, int maxHeightPx) {
            super(context);
            this.maxHeightPx = maxHeightPx;
        }

        void setMaxHeightPx(int maxHeightPx) {
            if (this.maxHeightPx != maxHeightPx) {
                this.maxHeightPx = maxHeightPx;
                requestLayout();
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            if (maxHeightPx > 0) {
                int mode = MeasureSpec.getMode(heightMeasureSpec);
                int size = MeasureSpec.getSize(heightMeasureSpec);
                int bounded = (mode == MeasureSpec.UNSPECIFIED) ? maxHeightPx : Math.min(size, maxHeightPx);
                heightMeasureSpec = MeasureSpec.makeMeasureSpec(bounded, MeasureSpec.AT_MOST);
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }
    }

    static int rowBgRes(boolean reduceTransparency) {
        return reduceTransparency ? R.drawable.appletv_row_opaque : R.drawable.appletv_row_frosted;
    }

    static int tileBgRes(boolean reduceTransparency) {
        return reduceTransparency ? R.drawable.quick_tile_opaque_bg : R.drawable.quick_tile_frosted_bg;
    }

    static int rowTitleColorRes(boolean reduceTransparency) {
        return reduceTransparency ? R.color.appletv_row_opaque_title_color : R.color.appletv_row_title_color;
    }

    static int rowValueColorRes(boolean reduceTransparency) {
        return reduceTransparency ? R.color.appletv_row_opaque_value_color : R.color.appletv_row_value_color;
    }

    static int tileTextColorRes(boolean reduceTransparency) {
        return reduceTransparency ? R.color.quick_tile_opaque_text_color : R.color.quick_tile_text_color;
    }

    static int tileSubColorRes(boolean reduceTransparency) {
        return reduceTransparency ? R.color.quick_tile_opaque_sub_color : R.color.quick_tile_sub_color;
    }

    static int tileIconColorRes(boolean reduceTransparency) {
        return reduceTransparency ? R.color.quick_tile_opaque_icon_color : R.color.quick_tile_icon_color;
    }

    static void applyRowVisual(Context ctx, View row, TextView title, TextView value,
                               ImageView chevron, boolean reduceTransparency) {
        row.setBackgroundResource(rowBgRes(reduceTransparency));
        if (title != null) title.setTextColor(colorStateList(ctx, rowTitleColorRes(reduceTransparency)));
        if (value != null) value.setTextColor(colorStateList(ctx, rowValueColorRes(reduceTransparency)));
        if (chevron != null) {
            chevron.setImageTintList(colorStateList(ctx, rowValueColorRes(reduceTransparency)));
            chevron.setImageTintMode(PorterDuff.Mode.SRC_IN);
        }
    }

    static TvOsTheme.Palette resolvePalette(Context ctx, boolean reduceTransparency) {
        TvOsTheme.Palette p = TvOsTheme.resolve(ctx, Config.load(ctx));
        return p.opaque == reduceTransparency ? p : TvOsTheme.palette(p.light, reduceTransparency);
    }

    private static ColorStateList cachedColorState(int paletteId, int role, int focusedColor, int restColor) {
        int key = (paletteId << 8) | role;
        ColorStateList cached = PALETTE_TEXT_CACHE.get(key);
        if (cached != null) return cached;
        ColorStateList created = new ColorStateList(FOCUS_STATES, new int[]{focusedColor, focusedColor, restColor});
        PALETTE_TEXT_CACHE.put(key, created);
        return created;
    }

    static ColorStateList rowTitleColors(TvOsTheme.Palette p) {
        return cachedColorState(p.id, 1, p.textFocused, p.textPrimary);
    }

    static ColorStateList rowValueColors(TvOsTheme.Palette p) {
        return cachedColorState(p.id, 2, p.textFocusedSecondary, p.textSecondary);
    }

    static ColorStateList tileTextColors(TvOsTheme.Palette p) {
        return cachedColorState(p.id, 3, p.textFocused, p.textPrimary);
    }

    static ColorStateList tileSubColors(TvOsTheme.Palette p) {
        return cachedColorState(p.id, 4, p.textFocusedSecondary, p.textSecondary);
    }

    static ColorStateList tileIconColors(TvOsTheme.Palette p) {
        return cachedColorState(p.id, 5, p.textFocused, p.iconPrimary);
    }

    static ColorStateList pillTextColors(TvOsTheme.Palette p) {
        return cachedColorState(p.id, 6, p.pillTextFocused, p.pillTextRest);
    }

    static ColorStateList footerTextColors(TvOsTheme.Palette p) {
        return cachedColorState(p.id, 7, p.textFocused, p.textPrimary);
    }

    static ColorStateList destructiveRowColors(TvOsTheme.Palette p) {
        return cachedColorState(p.id, 8, p.destructiveFocused, p.destructiveRest);
    }

    static final int QS_STATE_NORMAL = 0;
    static final int QS_STATE_ACTIVE = 1;
    static final int QS_STATE_UNAVAILABLE = 2;

    static ColorStateList qsTileTitleColors(TvOsTheme.Palette p, int state) {
        if (state == QS_STATE_UNAVAILABLE) {
            return cachedColorState(p.id, 9, p.textFocused, p.textSecondary);
        }
        return tileTextColors(p);
    }

    static ColorStateList qsTileSubColors(TvOsTheme.Palette p, int state) {
        if (state == QS_STATE_ACTIVE) {
            return cachedColorState(p.id, 10, p.textFocusedSecondary, p.accent);
        }
        if (state == QS_STATE_UNAVAILABLE) {
            return cachedColorState(p.id, 11, p.textFocusedSecondary, p.light ? p.textDisabled : p.textMuted);
        }
        return tileSubColors(p);
    }

    static ColorStateList qsTileIconColors(TvOsTheme.Palette p, int state) {
        if (state == QS_STATE_ACTIVE) {
            return cachedColorState(p.id, 12, p.textFocused, p.accent);
        }
        if (state == QS_STATE_UNAVAILABLE) {
            return cachedColorState(p.id, 13, p.textFocused, p.light ? p.textDisabled : p.textMuted);
        }
        return tileIconColors(p);
    }

    static Drawable screenBgDrawable(TvOsTheme.Palette p) {
        return obtainCachedDrawable(null, p.id, 1, () -> {
            GradientDrawable d = new GradientDrawable();
            d.setColor(p.screenBgTop);
            return d;
        });
    }

    static Drawable panelDrawable(Context ctx, TvOsTheme.Palette p) {
        return obtainCachedDrawable(ctx, p.id, 2, () -> {
            GradientDrawable d = new GradientDrawable();
            d.setColor(p.panelTop);
            d.setCornerRadius(dp(ctx, TvOsTheme.PANEL_RADIUS_DP));
            d.setStroke(Math.max(1, dp(ctx, 1)), p.panelBorder);
            return d;
        });
    }

    static Drawable settingsPanelDrawable(Context ctx, TvOsTheme.Palette p) {
        return obtainCachedDrawable(ctx, p.id, 14, () -> {
            GradientDrawable d = new GradientDrawable();
            d.setColor(p.panelTop);
            d.setCornerRadius(dp(ctx, TvOsTheme.SETTINGS_PANEL_RADIUS_DP));
            d.setStroke(Math.max(1, dp(ctx, 1)), p.panelBorder);
            return d;
        });
    }

    static Drawable dialogDrawable(Context ctx, TvOsTheme.Palette p) {
        return obtainCachedDrawable(ctx, p.id, 3, () -> {
            GradientDrawable d = new GradientDrawable();
            d.setColor(p.light ? 0xFFF2F9FD : 0xFF0E2338);
            d.setCornerRadius(dp(ctx, TvOsTheme.DIALOG_RADIUS_DP));
            d.setStroke(Math.max(1, dp(ctx, 1)), p.light ? 0x88135879 : 0xFF3A5E7A);
            return d;
        });
    }

    static Drawable popupPanelDrawable(Context ctx, TvOsTheme.Palette p) {
        return obtainCachedDrawable(ctx, p.id, 4, () -> {
            GradientDrawable d = new GradientDrawable();
            d.setColor(p.panelTop);
            d.setCornerRadius(dp(ctx, TvOsTheme.POPUP_RADIUS_DP));
            d.setStroke(Math.max(1, dp(ctx, 1)), p.panelBorder);
            return d;
        });
    }

    /** Native Blue long-press / popover action row: slate-blue at rest, pale cyan on focus, pressed mask. */
    static Drawable popupRowDrawable(Context ctx, TvOsTheme.Palette p) {
        return obtainCachedDrawable(ctx, p.id, 5, () -> {
            float r = dp(ctx, TvOsTheme.ACTION_RADIUS_DP);
            int border = Math.max(1, dp(ctx, 1));

            GradientDrawable focused = new GradientDrawable();
            focused.setColor(p.rowFocusFill);
            focused.setCornerRadius(r);

            GradientDrawable pressed = new GradientDrawable();
            pressed.setColor(p.cardPressed);
            pressed.setCornerRadius(r);

            GradientDrawable rest = new GradientDrawable();
            rest.setColor(p.rowTop);
            rest.setCornerRadius(r);
            rest.setStroke(border, p.rowBorder);

            StateListDrawable sld = new StateListDrawable();
            sld.addState(new int[]{android.R.attr.state_pressed}, pressed);
            sld.addState(new int[]{android.R.attr.state_focused}, focused);
            sld.addState(new int[]{}, rest);
            return sld;
        });
    }

    static void applyPopupRowVisual(Context ctx, View row, TextView title, TextView value,
                                    ImageView icon, TvOsTheme.Palette p) {
        applyPopupRowVisual(ctx, row, title, value, icon, p, false);
    }

    static void applyPopupRowVisual(Context ctx, View row, TextView title, TextView value,
                                    ImageView icon, TvOsTheme.Palette p, boolean destructive) {
        row.setBackground(popupRowDrawable(ctx, p));
        ColorStateList titleColors = destructive ? destructiveRowColors(p) : rowTitleColors(p);
        if (title != null) title.setTextColor(titleColors);
        if (value != null) value.setTextColor(rowValueColors(p));
        if (icon != null) {
            icon.setImageTintList(destructive ? destructiveRowColors(p) : tileIconColors(p));
            icon.setImageTintMode(PorterDuff.Mode.SRC_IN);
        }
    }

    static Drawable groupCardDrawable(Context ctx, TvOsTheme.Palette p) {
        return obtainCachedDrawable(ctx, p.id, 6, () -> {
            GradientDrawable d = new GradientDrawable();
            d.setColor(p.groupBg);
            d.setCornerRadius(dp(ctx, TvOsTheme.GROUP_RADIUS_DP));
            d.setStroke(Math.max(1, dp(ctx, 1)), p.groupBorder);
            return d;
        });
    }

    static Drawable rowDrawable(Context ctx, TvOsTheme.Palette p) {
        return obtainCachedDrawable(ctx, p.id, 7, () -> {
            float r = dp(ctx, TvOsTheme.ROW_RADIUS_DP);
            int border = Math.max(1, dp(ctx, 1));

            GradientDrawable focused = new GradientDrawable();
            focused.setColor(p.rowFocusFill);
            focused.setCornerRadius(r);

            GradientDrawable pressed = new GradientDrawable();
            pressed.setColor(p.cardPressed);
            pressed.setCornerRadius(r);

            GradientDrawable rest = new GradientDrawable();
            rest.setColor(p.rowTop);
            rest.setCornerRadius(r);
            rest.setStroke(border, p.rowBorder);

            StateListDrawable sld = new StateListDrawable();
            sld.addState(new int[]{android.R.attr.state_pressed}, pressed);
            sld.addState(new int[]{android.R.attr.state_focused}, focused);
            sld.addState(new int[]{}, rest);
            return sld;
        });
    }

    static Drawable tileDrawable(Context ctx, TvOsTheme.Palette p) {
        return obtainCachedDrawable(ctx, p.id, 8, () -> {
            float r = dp(ctx, TvOsTheme.TILE_RADIUS_DP);
            int border = Math.max(1, dp(ctx, 1));

            GradientDrawable focused = new GradientDrawable();
            focused.setColor(p.rowFocusFill);
            focused.setCornerRadius(r);

            GradientDrawable pressed = new GradientDrawable();
            pressed.setColor(p.cardPressed);
            pressed.setCornerRadius(r);

            GradientDrawable rest = new GradientDrawable();
            rest.setColor(p.tileTop);
            rest.setCornerRadius(r);
            rest.setStroke(border, p.tileBorder);

            StateListDrawable sld = new StateListDrawable();
            sld.addState(new int[]{android.R.attr.state_pressed}, pressed);
            sld.addState(new int[]{android.R.attr.state_focused}, focused);
            sld.addState(new int[]{}, rest);
            return sld;
        });
    }

    static Drawable qsTileDrawable(Context ctx, TvOsTheme.Palette p, int state) {
        int kind = state == QS_STATE_ACTIVE ? 17 : (state == QS_STATE_UNAVAILABLE ? 18 : 16);
        return obtainCachedDrawable(ctx, p.id, kind, () -> {
            float r = dp(ctx, TvOsTheme.TILE_RADIUS_DP);
            int border = Math.max(1, dp(ctx, 1));

            GradientDrawable focused = new GradientDrawable();
            focused.setColor(p.rowFocusFill);
            focused.setCornerRadius(r);

            GradientDrawable pressed = new GradientDrawable();
            pressed.setColor(p.cardPressed);
            pressed.setCornerRadius(r);

            GradientDrawable rest = new GradientDrawable();
            if (state == QS_STATE_ACTIVE) {
                rest.setColor(p.light ? p.sliderTrack : p.accentFill);
                rest.setStroke(border, p.secondaryAccent);
            } else if (state == QS_STATE_UNAVAILABLE) {
                rest.setColor(p.groupBg);
                rest.setStroke(border, p.dividerColor);
            } else {
                rest.setColor(p.tileTop);
                rest.setStroke(border, p.tileBorder);
            }
            rest.setCornerRadius(r);

            StateListDrawable sld = new StateListDrawable();
            sld.addState(new int[]{android.R.attr.state_pressed}, pressed);
            sld.addState(new int[]{android.R.attr.state_focused}, focused);
            sld.addState(new int[]{}, rest);
            return sld;
        });
    }

    /** 10dp softly rounded rectangular button (action buttons, header buttons, confirmation actions). */
    static Drawable circleDrawable(Context ctx, TvOsTheme.Palette p) {
        return actionButtonDrawable(ctx, p);
    }

    static Drawable actionButtonDrawable(Context ctx, TvOsTheme.Palette p) {
        return obtainCachedDrawable(ctx, p.id, 9, () -> {
            float r = dp(ctx, TvOsTheme.ACTION_RADIUS_DP);
            int border = Math.max(1, dp(ctx, 1));

            GradientDrawable focused = new GradientDrawable();
            focused.setColor(p.rowFocusFill);
            focused.setCornerRadius(r);

            GradientDrawable pressed = new GradientDrawable();
            pressed.setColor(p.cardPressed);
            pressed.setCornerRadius(r);

            GradientDrawable selected = new GradientDrawable();
            selected.setColor(p.accentFill);
            selected.setCornerRadius(r);
            selected.setStroke(border, p.secondaryAccent);

            GradientDrawable rest = new GradientDrawable();
            rest.setColor(p.rowTop);
            rest.setCornerRadius(r);
            rest.setStroke(border, p.rowBorder);

            StateListDrawable sld = new StateListDrawable();
            sld.addState(new int[]{android.R.attr.state_pressed}, pressed);
            sld.addState(new int[]{android.R.attr.state_focused}, focused);
            sld.addState(new int[]{android.R.attr.state_selected}, selected);
            sld.addState(new int[]{}, rest);
            return sld;
        });
    }

    /** Footer action button inside Quick Settings: clean rest state with 10dp rounded Native Blue focus. */
    static Drawable footerActionDrawable(Context ctx, TvOsTheme.Palette p) {
        return obtainCachedDrawable(ctx, p.id, 15, () -> {
            float r = dp(ctx, TvOsTheme.ACTION_RADIUS_DP);

            GradientDrawable focused = new GradientDrawable();
            focused.setColor(p.rowFocusFill);
            focused.setCornerRadius(r);

            GradientDrawable pressed = new GradientDrawable();
            pressed.setColor(p.cardPressed);
            pressed.setCornerRadius(r);

            GradientDrawable rest = new GradientDrawable();
            rest.setColor(Color.TRANSPARENT);
            rest.setCornerRadius(r);

            StateListDrawable sld = new StateListDrawable();
            sld.addState(new int[]{android.R.attr.state_pressed}, pressed);
            sld.addState(new int[]{android.R.attr.state_focused}, focused);
            sld.addState(new int[]{}, rest);
            return sld;
        });
    }

    static Drawable switchTrackDrawable(Context ctx, TvOsTheme.Palette p, boolean on) {
        return obtainCachedDrawable(ctx, p.id, on ? 10 : 11, () -> {
            float radius = dp(ctx, 11);
            int stroke = Math.max(1, dp(ctx, 1));

            GradientDrawable rest = new GradientDrawable();
            rest.setColor(on ? p.switchOnTrack : p.switchOffTrack);
            rest.setCornerRadius(radius);
            if (!on) {
                rest.setStroke(stroke, p.light ? 0xFF8AB5CA : 0xFF42647E);
            }

            GradientDrawable focused = new GradientDrawable();
            if (on) {
                focused.setColor(p.light ? 0xFF83E8FA : 0xFF135879);
            } else {
                focused.setColor(p.switchOffTrack);
                focused.setStroke(stroke, p.light ? 0x88FFFFFF : 0x66082D3B);
            }
            focused.setCornerRadius(radius);

            StateListDrawable sld = new StateListDrawable();
            sld.addState(new int[]{android.R.attr.state_focused}, focused);
            sld.addState(new int[]{android.R.attr.state_pressed}, focused);
            sld.addState(new int[]{}, rest);
            return sld;
        });
    }

    static Drawable switchThumbDrawable(Context ctx, TvOsTheme.Palette p, boolean on) {
        return obtainCachedDrawable(ctx, p.id, on ? 12 : 13, () -> {
            GradientDrawable rest = new GradientDrawable();
            rest.setShape(GradientDrawable.OVAL);
            rest.setColor(on ? (p.light ? 0xFFFFFFFF : 0xFF082D3B) : 0xFFF5F9FF);

            GradientDrawable focused = new GradientDrawable();
            focused.setShape(GradientDrawable.OVAL);
            focused.setColor(p.light ? 0xFFFFFFFF : (on ? 0xFFF5F9FF : 0xFF082D3B));

            StateListDrawable sld = new StateListDrawable();
            sld.addState(new int[]{android.R.attr.state_focused}, focused);
            sld.addState(new int[]{android.R.attr.state_pressed}, focused);
            sld.addState(new int[]{}, rest);
            return sld;
        });
    }

    /** Native Blue two-part pill switch (40dp x 22dp, single parent focus stop, 120ms thumb glide). */
    static View buildSwitchWidget(Context ctx, TvOsTheme.Palette p, boolean initialOn) {
        android.widget.FrameLayout root = new android.widget.FrameLayout(ctx);
        root.setTag("switch_indicator");
        root.setDuplicateParentStateEnabled(true);
        int w = dp(ctx, 40);
        int h = dp(ctx, 22);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.setMarginStart(dp(ctx, 10));
        root.setLayoutParams(lp);
        root.setBackground(switchTrackDrawable(ctx, p, initialOn));

        View thumb = new View(ctx);
        thumb.setDuplicateParentStateEnabled(true);
        int thumbSz = dp(ctx, 16);
        int pad = dp(ctx, 3);
        android.widget.FrameLayout.LayoutParams tLp = new android.widget.FrameLayout.LayoutParams(
                thumbSz, thumbSz, Gravity.CENTER_VERTICAL | Gravity.START);
        tLp.setMarginStart(pad);
        thumb.setBackground(switchThumbDrawable(ctx, p, initialOn));
        float travel = dp(ctx, 18);
        boolean rtl = root.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL
                || ctx.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        thumb.setTranslationX(initialOn ? (rtl ? -travel : travel) : 0f);
        root.addView(thumb, tLp);
        return root;
    }

    static void updateSwitchWidget(View switchRoot, TvOsTheme.Palette p, boolean on, boolean animate) {
        if (switchRoot == null) return;
        Context ctx = switchRoot.getContext();
        switchRoot.setBackground(switchTrackDrawable(ctx, p, on));
        if (!(switchRoot instanceof android.widget.FrameLayout)) return;
        android.widget.FrameLayout fl = (android.widget.FrameLayout) switchRoot;
        if (fl.getChildCount() == 0) return;
        View thumb = fl.getChildAt(0);
        thumb.setBackground(switchThumbDrawable(ctx, p, on));
        float travel = dp(ctx, 18);
        boolean rtl = fl.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        float targetX = on ? (rtl ? -travel : travel) : 0f;
        thumb.animate().cancel();
        if (animate && Motion.animatorsEnabled()) {
            thumb.animate().translationX(targetX).setDuration(Motion.CONTROL_ANIM_MS)
                    .setInterpolator(Motion.EASE_OUT).start();
        } else {
            thumb.setTranslationX(targetX);
        }
    }

    static void applyRowVisual(Context ctx, View row, TextView title, TextView value,
                               ImageView chevron, TvOsTheme.Palette p) {
        row.setBackground(rowDrawable(ctx, p));
        if (title != null) title.setTextColor(rowTitleColors(p));
        if (value != null) value.setTextColor(rowValueColors(p));
        if (chevron != null) {
            chevron.setImageTintList(rowValueColors(p));
            chevron.setImageTintMode(PorterDuff.Mode.SRC_IN);
            boolean mirrorRtl = !"no_rtl_mirror".equals(chevron.getTag());
            chevron.setScaleX(mirrorRtl && row.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? -1f : 1f);
        }
    }

    /**
     * Lightweight hardware-accelerated focus lift & sound cue without bitmap allocations.
     * Preserves any supplied focus callback.
     */
    static void attachRowFocus(View view, boolean animations, boolean reducedMotion,
                               View.OnFocusChangeListener onFocus) {
        attachRowFocus(view, animations, reducedMotion, Motion.ROW_FOCUS_SCALE, Motion.ROW_FOCUS_MS, onFocus);
    }

    static void attachRowFocus(View view, boolean animations, boolean reducedMotion,
                               float liftScale, long durationMs, View.OnFocusChangeListener onFocus) {
        final float targetLift = liftScale > 1f ? liftScale : 1f;
        final long dur = durationMs > 0L ? durationMs : Motion.ROW_FOCUS_MS;
        view.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) UiFeedback.playFocus(v.getContext());
            boolean canAnimate = animations && !reducedMotion && Motion.animatorsEnabled();
            if (canAnimate) {
                float target = hasFocus ? targetLift : 1f;
                if (Math.abs(v.getScaleX() - target) > 0.0005f || Math.abs(v.getScaleY() - target) > 0.0005f) {
                    v.animate().cancel();
                    v.animate()
                            .scaleX(target)
                            .scaleY(target)
                            .setDuration(dur)
                            .setInterpolator(Motion.EASE_OUT)
                            .start();
                }
            } else if (v.getScaleX() != 1f || v.getScaleY() != 1f) {
                v.animate().cancel();
                v.setScaleX(1f);
                v.setScaleY(1f);
            }
            if (onFocus != null) onFocus.onFocusChange(v, hasFocus);
        });
    }

    private static final class AnimatedDialog extends Dialog {
        private View scrimView;
        private View cardView;
        private boolean animations;
        private boolean reducedMotion;
        private boolean dismissing;
        private final int[] animToken = {0};

        AnimatedDialog(Activity activity, boolean animations, boolean reducedMotion) {
            super(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
            this.animations = animations;
            this.reducedMotion = reducedMotion;
        }

        void bindAnimatedViews(View scrim, View card) {
            this.scrimView = scrim;
            this.cardView = card;
            setOnShowListener(d -> {
                dismissing = false;
                Motion.animateModalOpen(scrimView, cardView, animations, reducedMotion, animToken);
            });
        }

        @Override
        public void dismiss() {
            if (dismissing || !isShowing() || !animations || !Motion.animatorsEnabled() || cardView == null) {
                dismissImmediate();
                return;
            }
            dismissing = true;
            Motion.animateModalClose(scrimView, cardView, true, reducedMotion, animToken, () -> {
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
            animToken[0]++;
            if (scrimView != null) scrimView.animate().cancel();
            if (cardView != null) cardView.animate().cancel();
            dismissing = false;
            if (isShowing()) {
                try {
                    super.dismiss();
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
    }

    static void dismissDialogImmediate(Dialog dialog) {
        if (dialog instanceof AnimatedDialog) {
            ((AnimatedDialog) dialog).dismissImmediate();
        } else if (dialog != null && dialog.isShowing()) {
            try {
                dialog.dismiss();
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    interface ItemClick {
        void onClick(int index);
    }

    static Dialog showListDialog(Activity activity, String titleText, String subtitleText,
                                 List<String> items, int selectedIndex, boolean reduceTransparency,
                                 boolean animations, boolean reducedMotion, ItemClick onPick) {
        return showListDialog(activity, titleText, subtitleText, items, selectedIndex,
                resolvePalette(activity, reduceTransparency), animations, reducedMotion, onPick);
    }

    static Dialog showListDialog(Activity activity, String titleText, String subtitleText,
                                 List<String> items, int selectedIndex, TvOsTheme.Palette palette,
                                 boolean animations, boolean reducedMotion, ItemClick onPick) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return null;
        AnimatedDialog dialog = baseDialog(activity, animations, reducedMotion);
        LinearLayout card = makeDialogCard(activity, palette, 540);

        addDialogHeader(activity, card, titleText, subtitleText, palette);

        int maxH = Math.round(activity.getResources().getDisplayMetrics().heightPixels * 0.56f);
        MaxHeightScrollView scroll = new MaxHeightScrollView(activity, maxH);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(activity, 18));
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setClipChildren(false);
        list.setClipToPadding(false);
        list.setPadding(dp(activity, 6), dp(activity, 4), dp(activity, 6), dp(activity, 4));
        scroll.addView(list, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(scroll, scrollLp);

        View initialFocus = null;
        for (int i = 0; i < items.size(); i++) {
            final int idx = i;
            boolean isChecked = i == selectedIndex;
            View row = buildChoiceRow(activity, items.get(i), isChecked, true, palette, animations, reducedMotion, v -> {
                UiFeedback.playClick(v);
                dialog.dismiss();
                if (onPick != null) onPick.onClick(idx);
            });
            list.addView(row);
            if (isChecked || (selectedIndex < 0 && i == 0)) initialFocus = row;
        }

        View cancel = buildChoiceRow(activity, activity.getString(android.R.string.cancel), false, false,
                palette, animations, reducedMotion, v -> {
                    UiFeedback.playClick(v);
                    dialog.dismiss();
                });
        LinearLayout.LayoutParams cancelLp = (LinearLayout.LayoutParams) cancel.getLayoutParams();
        cancelLp.topMargin = dp(activity, 6);
        cancelLp.bottomMargin = 0;
        list.addView(cancel);

        View[] wrapped = wrapCentered(activity, card, dialog, palette);
        dialog.bindAnimatedViews(wrapped[1], card);
        ((ViewGroup) dialog.getWindow().getDecorView().findViewById(android.R.id.content)).addView(wrapped[0]);
        dialog.show();
        if (initialFocus != null) initialFocus.requestFocus();
        return dialog;
    }

    static Dialog showConfirmDialog(Activity activity, String titleText, String messageText,
                                    String confirmLabel, boolean reduceTransparency,
                                    boolean animations, boolean reducedMotion, Runnable onConfirm) {
        return showConfirmDialog(activity, titleText, messageText, confirmLabel,
                resolvePalette(activity, reduceTransparency), animations, reducedMotion, onConfirm);
    }

    static Dialog showConfirmDialog(Activity activity, String titleText, String messageText,
                                    String confirmLabel, TvOsTheme.Palette palette,
                                    boolean animations, boolean reducedMotion, Runnable onConfirm) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return null;
        AnimatedDialog dialog = baseDialog(activity, animations, reducedMotion);
        LinearLayout card = makeDialogCard(activity, palette, 480);
        addDialogHeader(activity, card, titleText, messageText, palette);

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setClipChildren(false);
        actions.setClipToPadding(false);
        actions.setPadding(dp(activity, 6), dp(activity, 4), dp(activity, 6), dp(activity, 4));
        card.addView(actions);

        View okBtn = buildChoiceRow(activity, confirmLabel, false, false, palette, animations, reducedMotion, v -> {
            UiFeedback.playClick(v);
            dialog.dismiss();
            if (onConfirm != null) onConfirm.run();
        });
        if (confirmLabel != null && confirmLabel.toLowerCase(java.util.Locale.ROOT)
                .matches(".*\\b(reset|clear|delete|remove|uninstall|disable|restart)\\b.*")
                && okBtn instanceof ViewGroup && ((ViewGroup) okBtn).getChildCount() > 0) {
            View first = ((ViewGroup) okBtn).getChildAt(0);
            if (first instanceof TextView) {
                ((TextView) first).setTextColor(destructiveRowColors(palette));
            }
        }
        actions.addView(okBtn);

        View cancelBtn = buildChoiceRow(activity, activity.getString(android.R.string.cancel), false, false,
                palette, animations, reducedMotion, v -> {
                    UiFeedback.playClick(v);
                    dialog.dismiss();
                });
        ((LinearLayout.LayoutParams) cancelBtn.getLayoutParams()).bottomMargin = 0;
        actions.addView(cancelBtn);

        View[] wrapped = wrapCentered(activity, card, dialog, palette);
        dialog.bindAnimatedViews(wrapped[1], card);
        ((ViewGroup) dialog.getWindow().getDecorView().findViewById(android.R.id.content)).addView(wrapped[0]);
        dialog.show();
        cancelBtn.requestFocus();
        return dialog;
    }

    interface InputSubmit {
        void onSubmit(String text);
    }

    static Dialog showInputDialog(Activity activity, String titleText, String hintText,
                                  String initialText, String positiveLabel, String neutralLabel,
                                  boolean reduceTransparency, boolean animations, boolean reducedMotion,
                                  InputSubmit onSubmit, Runnable onNeutral) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return null;
        final View originFocus = activity.getCurrentFocus();
        TvOsTheme.Palette palette = resolvePalette(activity, reduceTransparency);
        AnimatedDialog dialog = baseDialog(activity, animations, reducedMotion);
        LinearLayout card = makeDialogCard(activity, palette, 480);
        addDialogHeader(activity, card, titleText, null, palette);

        android.widget.EditText input = new android.widget.EditText(activity);
        input.setSingleLine(true);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setHint(hintText);
        input.setHintTextColor(tileSubColors(palette));
        input.setTextColor(tileTextColors(palette));
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        input.setTypeface(sansRegular());
        input.setBackground(tileDrawable(activity, palette));
        input.setPaddingRelative(dp(activity, 14), dp(activity, 10), dp(activity, 14), dp(activity, 10));
        if (initialText != null) {
            input.setText(initialText);
            input.setSelection(initialText.length());
        }
        LinearLayout.LayoutParams inLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        inLp.setMarginStart(dp(activity, 6));
        inLp.setMarginEnd(dp(activity, 6));
        inLp.bottomMargin = dp(activity, 10);
        card.addView(input, inLp);

        Runnable hideIme = () -> {
            try {
                android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
                        activity.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null && input.getWindowToken() != null) {
                    imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
                }
            } catch (Throwable ignored) {
            }
        };

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setClipChildren(false);
        actions.setClipToPadding(false);
        actions.setPadding(dp(activity, 6), dp(activity, 4), dp(activity, 6), dp(activity, 4));
        card.addView(actions);

        View okBtn = buildChoiceRow(activity, positiveLabel, false, false, palette, animations, reducedMotion, v -> {
            UiFeedback.playClick(v);
            hideIme.run();
            String val = input.getText() == null ? "" : input.getText().toString().trim();
            dialog.dismiss();
            if (onSubmit != null) onSubmit.onSubmit(val);
        });
        actions.addView(okBtn);

        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                    || actionId == android.view.inputmethod.EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER
                        && event.getAction() == android.view.KeyEvent.ACTION_DOWN)) {
                okBtn.performClick();
                return true;
            }
            return false;
        });
        input.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == android.view.KeyEvent.ACTION_DOWN
                    && keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN) {
                hideIme.run();
                okBtn.requestFocus();
                return true;
            }
            return false;
        });

        if (neutralLabel != null && !neutralLabel.isEmpty()) {
            View resetBtn = buildChoiceRow(activity, neutralLabel, false, false, palette, animations, reducedMotion, v -> {
                UiFeedback.playClick(v);
                hideIme.run();
                dialog.dismiss();
                if (onNeutral != null) onNeutral.run();
            });
            actions.addView(resetBtn);
        }

        View cancelBtn = buildChoiceRow(activity, activity.getString(android.R.string.cancel), false, false,
                palette, animations, reducedMotion, v -> {
                    UiFeedback.playClick(v);
                    hideIme.run();
                    dialog.dismiss();
                });
        ((LinearLayout.LayoutParams) cancelBtn.getLayoutParams()).bottomMargin = 0;
        actions.addView(cancelBtn);

        dialog.setOnDismissListener(d -> {
            hideIme.run();
            if (!activity.isFinishing() && !activity.isDestroyed() && originFocus != null
                    && originFocus.isAttachedToWindow() && originFocus.getVisibility() == View.VISIBLE
                    && originFocus.isFocusable()) {
                originFocus.requestFocus();
            }
        });

        View[] wrapped = wrapCentered(activity, card, dialog, palette);
        ((android.widget.FrameLayout.LayoutParams) card.getLayoutParams()).gravity =
                Gravity.CENTER_HORIZONTAL | Gravity.TOP;
        ((android.widget.FrameLayout.LayoutParams) card.getLayoutParams()).topMargin = dp(activity, 24);
        dialog.bindAnimatedViews(wrapped[1], card);
        ((ViewGroup) dialog.getWindow().getDecorView().findViewById(android.R.id.content)).addView(wrapped[0]);
        dialog.show();
        input.requestFocus();
        return dialog;
    }

    static Dialog showKeyCaptureDialog(Activity activity, String titleText, String messageText,
                                       boolean reduceTransparency, boolean animations, boolean reducedMotion,
                                       Dialog.OnKeyListener keyListener) {
        return showKeyCaptureDialog(activity, titleText, messageText,
                resolvePalette(activity, reduceTransparency), animations, reducedMotion, keyListener);
    }

    static Dialog showKeyCaptureDialog(Activity activity, String titleText, String messageText,
                                       TvOsTheme.Palette palette, boolean animations, boolean reducedMotion,
                                       Dialog.OnKeyListener keyListener) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return null;
        AnimatedDialog dialog = baseDialog(activity, animations, reducedMotion);
        LinearLayout card = makeDialogCard(activity, palette, 480);
        addDialogHeader(activity, card, titleText, messageText, palette);

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setClipChildren(false);
        actions.setClipToPadding(false);
        actions.setPadding(dp(activity, 6), dp(activity, 4), dp(activity, 6), dp(activity, 4));
        card.addView(actions);

        View cancelBtn = buildChoiceRow(activity, activity.getString(android.R.string.cancel), false, false,
                palette, animations, reducedMotion, v -> {
                    UiFeedback.playClick(v);
                    dialog.dismiss();
                });
        ((LinearLayout.LayoutParams) cancelBtn.getLayoutParams()).bottomMargin = 0;
        actions.addView(cancelBtn);
        dialog.setOnKeyListener(keyListener);

        View[] wrapped = wrapCentered(activity, card, dialog, palette);
        dialog.bindAnimatedViews(wrapped[1], card);
        ((ViewGroup) dialog.getWindow().getDecorView().findViewById(android.R.id.content)).addView(wrapped[0]);
        dialog.show();
        cancelBtn.requestFocus();
        return dialog;
    }

    private static AnimatedDialog baseDialog(Activity activity, boolean animations, boolean reducedMotion) {
        AnimatedDialog dialog = new AnimatedDialog(activity, animations, reducedMotion);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }
        return dialog;
    }

    /** Returns {rootFrame, leafScrimBackdrop} so fade animates only a leaf view (zero saveLayerAlpha). */
    private static View[] wrapCentered(Context ctx, LinearLayout card, Dialog dialog, TvOsTheme.Palette palette) {
        android.widget.FrameLayout root = new android.widget.FrameLayout(ctx);
        root.setClipChildren(false);
        root.setClipToPadding(false);

        View scrimBackdrop = new View(ctx);
        scrimBackdrop.setBackgroundColor(palette.light ? 0x88081827 : dialogScrimColor(palette.opaque));
        scrimBackdrop.setOnClickListener(v -> dialog.dismiss());
        root.addView(scrimBackdrop, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        android.widget.FrameLayout.LayoutParams cardLp = new android.widget.FrameLayout.LayoutParams(
                card.getLayoutParams().width, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        cardLp.setMarginStart(dp(ctx, 48));
        cardLp.setMarginEnd(dp(ctx, 48));
        cardLp.topMargin = dp(ctx, 32);
        cardLp.bottomMargin = dp(ctx, 32);
        root.addView(card, cardLp);
        return new View[]{root, scrimBackdrop};
    }

    private static LinearLayout makeDialogCard(Context ctx, TvOsTheme.Palette palette, int widthDp) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(dialogDrawable(ctx, palette));
        card.setPadding(dp(ctx, 24), dp(ctx, 24), dp(ctx, 24), dp(ctx, 22));
        card.setClipChildren(true);
        card.setClipToPadding(true);
        card.setClipToOutline(true);
        card.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(ctx, widthDp), ViewGroup.LayoutParams.WRAP_CONTENT);
        card.setLayoutParams(lp);
        return card;
    }

    private static void addDialogHeader(Context ctx, LinearLayout card, String titleText,
                                        String subtitleText, TvOsTheme.Palette palette) {
        TextView title = new TextView(ctx);
        title.setText(titleText);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f);
        title.setTextColor(palette.textPrimary);
        title.setTypeface(sansMedium());
        title.setPadding(dp(ctx, 6), 0, dp(ctx, 6), dp(ctx, subtitleText == null ? 14 : 6));
        card.addView(title);
        if (subtitleText != null && !subtitleText.isEmpty()) {
            TextView sub = new TextView(ctx);
            sub.setText(subtitleText);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            sub.setTextColor(palette.textSecondary);
            sub.setLineSpacing(0f, 1.25f);
            sub.setPadding(dp(ctx, 6), 0, dp(ctx, 6), dp(ctx, 18));
            card.addView(sub);
        }
    }

    private static View buildChoiceRow(Context ctx, String label, boolean checked, boolean isRadio,
                                       TvOsTheme.Palette palette, boolean animations, boolean reducedMotion,
                                       View.OnClickListener click) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(ctx, 46));
        row.setPaddingRelative(dp(ctx, 16), dp(ctx, 11), dp(ctx, 16), dp(ctx, 11));
        row.setFocusable(true);
        row.setClickable(true);
        row.setContentDescription(label);
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(isRadio ? "android.widget.RadioButton" : "android.widget.Button");
                if (isRadio) {
                    info.setCheckable(true);
                    info.setChecked(checked);
                }
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 8);
        row.setLayoutParams(lp);

        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        tv.setTypeface(sansMedium());
        tv.setMaxLines(2);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setDuplicateParentStateEnabled(true);
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView check = null;
        if (checked) {
            check = new ImageView(ctx);
            check.setTag("no_rtl_mirror");
            check.setImageResource(R.drawable.ic_check);
            check.setDuplicateParentStateEnabled(true);
            int sz = dp(ctx, 18);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(sz, sz);
            clp.setMarginStart(dp(ctx, 10));
            row.addView(check, clp);
        }

        applyRowVisual(ctx, row, tv, null, check, palette);
        attachRowFocus(row, animations, reducedMotion, null);
        row.setOnClickListener(click);
        return row;
    }
}
