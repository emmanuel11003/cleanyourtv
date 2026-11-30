package com.gathin.tvhome;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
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
        return reduceTransparency ? 0xEE06070A : 0xD6080A10;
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

    /**
     * Lightweight hardware-accelerated focus lift & sound cue without bitmap allocations.
     * Preserves any supplied focus callback.
     */
    static void attachRowFocus(View view, boolean animations, boolean reducedMotion,
                               View.OnFocusChangeListener onFocus) {
        final float liftScale = (animations && !reducedMotion) ? 1.018f : 1.0f;
        view.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) UiFeedback.playFocus(v.getContext());
            if (animations && !reducedMotion && liftScale != 1.0f) {
                float target = hasFocus ? liftScale : 1f;
                if (Math.abs(v.getScaleX() - target) > 0.0005f || Math.abs(v.getScaleY() - target) > 0.0005f) {
                    v.animate().cancel();
                    v.animate()
                            .scaleX(target)
                            .scaleY(target)
                            .setDuration(130)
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

        AnimatedDialog(Activity activity, boolean animations, boolean reducedMotion) {
            super(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
            this.animations = animations;
            this.reducedMotion = reducedMotion;
        }

        void bindAnimatedViews(View scrim, View card) {
            this.scrimView = scrim;
            this.cardView = card;
            setOnShowListener(d -> Motion.animateModalOpen(scrimView, cardView, animations, reducedMotion));
        }

        @Override
        public void dismiss() {
            if (dismissing || !isShowing() || !animations || cardView == null) {
                super.dismiss();
                return;
            }
            dismissing = true;
            Motion.animateModalClose(scrimView, cardView, true, reducedMotion, () -> {
                dismissing = false;
                if (isShowing()) {
                    try {
                        super.dismiss();
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            });
        }
    }

    interface ItemClick {
        void onClick(int index);
    }

    static Dialog showListDialog(Activity activity, String titleText, String subtitleText,
                                 List<String> items, int selectedIndex, boolean reduceTransparency,
                                 boolean animations, boolean reducedMotion, ItemClick onPick) {
        AnimatedDialog dialog = baseDialog(activity, reduceTransparency, animations, reducedMotion);
        LinearLayout card = makeDialogCard(activity, reduceTransparency, 540);

        addDialogHeader(activity, card, titleText, subtitleText, reduceTransparency);

        int maxH = Math.round(activity.getResources().getDisplayMetrics().heightPixels * 0.56f);
        MaxHeightScrollView scroll = new MaxHeightScrollView(activity, maxH);
        scroll.setVerticalScrollBarEnabled(false);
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
            View row = buildChoiceRow(activity, items.get(i), i == selectedIndex, reduceTransparency, animations, reducedMotion, v -> {
                UiFeedback.playClick(v);
                dialog.dismiss();
                if (onPick != null) onPick.onClick(idx);
            });
            list.addView(row);
            if (i == selectedIndex || (selectedIndex < 0 && i == 0)) initialFocus = row;
        }

        View cancel = buildChoiceRow(activity, activity.getString(android.R.string.cancel), false,
                reduceTransparency, animations, reducedMotion, v -> {
                    UiFeedback.playClick(v);
                    dialog.dismiss();
                });
        LinearLayout.LayoutParams cancelLp = (LinearLayout.LayoutParams) cancel.getLayoutParams();
        cancelLp.topMargin = dp(activity, 6);
        cancelLp.bottomMargin = 0;
        list.addView(cancel);

        View[] wrapped = wrapCentered(activity, card, dialog, reduceTransparency);
        dialog.bindAnimatedViews(wrapped[1], card);
        ((ViewGroup) dialog.getWindow().getDecorView().findViewById(android.R.id.content)).addView(wrapped[0]);
        dialog.show();
        if (initialFocus != null) initialFocus.requestFocus();
        return dialog;
    }

    static Dialog showConfirmDialog(Activity activity, String titleText, String messageText,
                                    String confirmLabel, boolean reduceTransparency,
                                    boolean animations, boolean reducedMotion, Runnable onConfirm) {
        AnimatedDialog dialog = baseDialog(activity, reduceTransparency, animations, reducedMotion);
        LinearLayout card = makeDialogCard(activity, reduceTransparency, 480);
        addDialogHeader(activity, card, titleText, messageText, reduceTransparency);

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setClipChildren(false);
        actions.setClipToPadding(false);
        actions.setPadding(dp(activity, 6), dp(activity, 4), dp(activity, 6), dp(activity, 4));
        card.addView(actions);

        View okBtn = buildChoiceRow(activity, confirmLabel, false, reduceTransparency, animations, reducedMotion, v -> {
            UiFeedback.playClick(v);
            dialog.dismiss();
            if (onConfirm != null) onConfirm.run();
        });
        actions.addView(okBtn);

        View cancelBtn = buildChoiceRow(activity, activity.getString(android.R.string.cancel), false,
                reduceTransparency, animations, reducedMotion, v -> {
                    UiFeedback.playClick(v);
                    dialog.dismiss();
                });
        ((LinearLayout.LayoutParams) cancelBtn.getLayoutParams()).bottomMargin = 0;
        actions.addView(cancelBtn);

        View[] wrapped = wrapCentered(activity, card, dialog, reduceTransparency);
        dialog.bindAnimatedViews(wrapped[1], card);
        ((ViewGroup) dialog.getWindow().getDecorView().findViewById(android.R.id.content)).addView(wrapped[0]);
        dialog.show();
        cancelBtn.requestFocus();
        return dialog;
    }

    static Dialog showKeyCaptureDialog(Activity activity, String titleText, String messageText,
                                       boolean reduceTransparency, boolean animations, boolean reducedMotion,
                                       Dialog.OnKeyListener keyListener) {
        AnimatedDialog dialog = baseDialog(activity, reduceTransparency, animations, reducedMotion);
        LinearLayout card = makeDialogCard(activity, reduceTransparency, 480);
        addDialogHeader(activity, card, titleText, messageText, reduceTransparency);

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setClipChildren(false);
        actions.setClipToPadding(false);
        actions.setPadding(dp(activity, 6), dp(activity, 4), dp(activity, 6), dp(activity, 4));
        card.addView(actions);

        View cancelBtn = buildChoiceRow(activity, activity.getString(android.R.string.cancel), false,
                reduceTransparency, animations, reducedMotion, v -> {
                    UiFeedback.playClick(v);
                    dialog.dismiss();
                });
        ((LinearLayout.LayoutParams) cancelBtn.getLayoutParams()).bottomMargin = 0;
        actions.addView(cancelBtn);
        dialog.setOnKeyListener(keyListener);

        View[] wrapped = wrapCentered(activity, card, dialog, reduceTransparency);
        dialog.bindAnimatedViews(wrapped[1], card);
        ((ViewGroup) dialog.getWindow().getDecorView().findViewById(android.R.id.content)).addView(wrapped[0]);
        dialog.show();
        cancelBtn.requestFocus();
        return dialog;
    }

    private static AnimatedDialog baseDialog(Activity activity, boolean reduceTransparency,
                                             boolean animations, boolean reducedMotion) {
        AnimatedDialog dialog = new AnimatedDialog(activity, animations, reducedMotion);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }
        return dialog;
    }

    /** Returns {rootFrame, leafScrimBackdrop} so fade animates only a leaf view (zero saveLayerAlpha). */
    private static View[] wrapCentered(Context ctx, LinearLayout card, Dialog dialog, boolean reduceTransparency) {
        android.widget.FrameLayout root = new android.widget.FrameLayout(ctx);
        root.setClipChildren(false);
        root.setClipToPadding(false);

        View scrimBackdrop = new View(ctx);
        scrimBackdrop.setBackgroundColor(dialogScrimColor(reduceTransparency));
        scrimBackdrop.setOnClickListener(v -> dialog.dismiss());
        root.addView(scrimBackdrop, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        android.widget.FrameLayout.LayoutParams cardLp = new android.widget.FrameLayout.LayoutParams(
                card.getLayoutParams().width, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        cardLp.leftMargin = dp(ctx, 48);
        cardLp.rightMargin = dp(ctx, 48);
        cardLp.topMargin = dp(ctx, 32);
        cardLp.bottomMargin = dp(ctx, 32);
        root.addView(card, cardLp);
        return new View[]{root, scrimBackdrop};
    }

    private static LinearLayout makeDialogCard(Context ctx, boolean reduceTransparency, int widthDp) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(dialogBgRes(reduceTransparency));
        card.setPadding(dp(ctx, 22), dp(ctx, 22), dp(ctx, 22), dp(ctx, 20));
        card.setClipChildren(true);
        card.setClipToPadding(true);
        card.setClipToOutline(true);
        card.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(ctx, widthDp), ViewGroup.LayoutParams.WRAP_CONTENT);
        card.setLayoutParams(lp);
        return card;
    }

    private static void addDialogHeader(Context ctx, LinearLayout card, String titleText,
                                        String subtitleText, boolean reduceTransparency) {
        TextView title = new TextView(ctx);
        title.setText(titleText);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f);
        title.setTextColor(0xFFF5F6FA);
        title.setTypeface(sansMedium());
        title.setPadding(dp(ctx, 6), 0, dp(ctx, 6), dp(ctx, subtitleText == null ? 14 : 6));
        card.addView(title);
        if (subtitleText != null && !subtitleText.isEmpty()) {
            TextView sub = new TextView(ctx);
            sub.setText(subtitleText);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            sub.setTextColor(reduceTransparency ? 0xFFD4D8E2 : 0xFFA4AAB8);
            sub.setPadding(dp(ctx, 6), 0, dp(ctx, 6), dp(ctx, 14));
            card.addView(sub);
        }
    }

    private static View buildChoiceRow(Context ctx, String label, boolean checked, boolean reduceTransparency,
                                       boolean animations, boolean reducedMotion, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(dp(ctx, 16), dp(ctx, 11), dp(ctx, 16), dp(ctx, 11));
        row.setFocusable(true);
        row.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 6);
        row.setLayoutParams(lp);

        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        tv.setTypeface(sansRegular());
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setDuplicateParentStateEnabled(true);
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView check = null;
        if (checked) {
            check = new ImageView(ctx);
            check.setImageResource(R.drawable.ic_check);
            check.setDuplicateParentStateEnabled(true);
            int sz = dp(ctx, 18);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(sz, sz);
            clp.setMarginStart(dp(ctx, 10));
            row.addView(check, clp);
        }

        applyRowVisual(ctx, row, tv, null, check, reduceTransparency);
        attachRowFocus(row, animations, reducedMotion, null);
        row.setOnClickListener(click);
        return row;
    }
}
