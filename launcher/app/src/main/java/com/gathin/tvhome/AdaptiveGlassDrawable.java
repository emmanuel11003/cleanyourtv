package com.gathin.tvhome;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Clean 6.3-style frosted glass drawable matching {@link DockDecoration} and {@code pill_bg}:
 * light translucent top-to-bottom sheen (#2EFFFFFF -> #14FFFFFF) with a crisp 1dp #38FFFFFF border,
 * and solid #F5FFFFFF focus highlight for stateful pills.
 */
final class AdaptiveGlassDrawable extends Drawable {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final RectF rect = new RectF();
    private final float density;
    private final float radius;
    private final boolean oval;
    private final boolean stateful;
    private boolean focused;
    private LinearGradient unfocusedShader;
    private int shaderTop = Integer.MIN_VALUE;
    private int shaderBottom = Integer.MIN_VALUE;
    private int currentAlpha = 255;
    private TvOsTheme.Palette palette = TvOsTheme.DARK_GLASS;

    AdaptiveGlassDrawable(float density, float radiusPx, boolean oval, boolean stateful) {
        this.density = density;
        this.radius = radiusPx;
        this.oval = oval;
        this.stateful = stateful;
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(density);
        rim.setColor(palette.pillBorder);
    }

    void setPalette(TvOsTheme.Palette palette) {
        TvOsTheme.Palette next = palette != null ? palette : TvOsTheme.DARK_GLASS;
        if (this.palette.id == next.id) return;
        this.palette = next;
        unfocusedShader = null;
        shaderTop = Integer.MIN_VALUE;
        shaderBottom = Integer.MIN_VALUE;
        rebuildShaders(getBounds());
        invalidateSelf();
    }

    @Override
    public boolean isStateful() {
        return stateful;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        if (!stateful) return false;
        boolean next = false;
        if (state != null) {
            for (int s : state) {
                if (s == android.R.attr.state_focused || s == android.R.attr.state_pressed) {
                    next = true;
                    break;
                }
            }
        }
        if (next == focused) return false;
        focused = next;
        rebuildShaders(getBounds());
        invalidateSelf();
        return true;
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        super.onBoundsChange(bounds);
        rect.set(bounds);
        float halfStroke = 0.5f * density;
        rect.inset(halfStroke, halfStroke);
        rebuildShaders(bounds);
    }

    private void rebuildShaders(Rect bounds) {
        if (bounds.width() <= 0 || bounds.height() <= 0) return;
        if (focused) {
            fill.setShader(null);
            fill.setColor(palette.pillFocusFill);
            rim.setStrokeWidth(1.5f * density);
            rim.setColor(palette.pillFocusBorder);
        } else {
            fill.setColor(0xFFFFFFFF);
            if (unfocusedShader == null || shaderTop != bounds.top || shaderBottom != bounds.bottom) {
                shaderTop = bounds.top;
                shaderBottom = bounds.bottom;
                unfocusedShader = new LinearGradient(bounds.left, bounds.top, bounds.left, bounds.bottom,
                        palette.pillTop, palette.pillBottom, Shader.TileMode.CLAMP);
            }
            fill.setShader(unfocusedShader);
            rim.setStrokeWidth(density);
            rim.setColor(palette.pillBorder);
        }
        applyEffectiveAlpha();
    }

    static int scaleAlpha(int argb, int drawableAlpha) {
        int a = Math.max(0, Math.min(255, drawableAlpha));
        return (((argb >>> 24) & 0xFF) * a) / 255;
    }

    private void applyEffectiveAlpha() {
        if (focused) {
            fill.setAlpha(scaleAlpha(palette.pillFocusFill, currentAlpha));
            rim.setAlpha(scaleAlpha(palette.pillFocusBorder, currentAlpha));
        } else {
            fill.setAlpha(currentAlpha);
            rim.setAlpha(scaleAlpha(palette.pillBorder, currentAlpha));
        }
    }

    @Override
    public void draw(Canvas canvas) {
        float r = oval ? Math.min(rect.width(), rect.height()) * 0.5f : radius;
        canvas.drawRoundRect(rect, r, r, fill);
        canvas.drawRoundRect(rect, r, r, rim);
    }

    @Override
    public void setAlpha(int alpha) {
        currentAlpha = Math.max(0, Math.min(255, alpha));
        applyEffectiveAlpha();
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        fill.setColorFilter(cf);
        rim.setColorFilter(cf);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
