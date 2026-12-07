package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

/**
 * Lightweight, zero-allocation-per-draw vector illustration of the CleanYourTV streaming hardware box,
 * matching the Apple TV Settings left-pane hardware showcase.
 */
public final class DeviceHeroView extends View {
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint skirtPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint topPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF shadowRect = new RectF();
    private final RectF skirtRect = new RectF();
    private final RectF topRect = new RectF();
    private float cornerRadius;
    private float textX, textY, subTextY;
    private TvOsTheme.Palette palette = TvOsTheme.DARK_GLASS;
    private final String versionSubtitle;

    public DeviceHeroView(Context context) {
        this(context, null);
    }

    public DeviceHeroView(Context context, AttributeSet attrs) {
        super(context, attrs);
        String vName = "8.4.1";
        try {
            vName = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
            if (vName == null || vName.isEmpty()) vName = "8.4.1";
        } catch (Exception ignored) {
        }
        versionSubtitle = "v" + vName + " \u00b7 " + TvOsTheme.resolutionProfile(context) + " \u00b7 Native Blue";
        rimPaint.setStyle(Paint.Style.STROKE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setColor(0xFF9095A1);
        textPaint.setTypeface(AppleTvUi.sansMedium());
        textPaint.setLetterSpacing(0.015f);
        subTextPaint.setTextAlign(Paint.Align.CENTER);
        subTextPaint.setColor(0xFF7090A6);
        subTextPaint.setTypeface(AppleTvUi.sansRegular());
        subTextPaint.setLetterSpacing(0.04f);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        // Cache vector box on a GPU texture so D-pad focus moves never re-shade the gradients on mt5896.
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    void setPalette(TvOsTheme.Palette p) {
        TvOsTheme.Palette next = p != null ? p : TvOsTheme.DARK_GLASS;
        if (this.palette.id == next.id) return;
        this.palette = next;
        rebuildShaders(getWidth(), getHeight());
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rebuildShaders(w, h);
    }

    private void rebuildShaders(int w, int h) {
        if (w <= 0 || h <= 0) return;
        float side = Math.min(w * 0.68f, h * 0.68f);
        float left = (w - side) * 0.5f;
        float top = (h - side) * 0.48f;
        cornerRadius = side * 0.18f;

        topRect.set(left, top, left + side, top + side);
        float depth = side * 0.08f;
        skirtRect.set(left + side * 0.01f, top + depth, left + side * 0.99f, top + side + depth);

        float shadowSpread = side * 0.22f;
        shadowRect.set(left - shadowSpread, top + side * 0.14f,
                left + side + shadowSpread, top + side + depth + shadowSpread * 1.15f);

        float shadowRadius = Math.min(shadowRect.width(), shadowRect.height()) * 0.48f;
        boolean light = palette.light;
        shadowPaint.setShader(new RadialGradient(
                shadowRect.centerX(), shadowRect.centerY(), Math.max(1f, shadowRadius),
                light ? new int[]{0x38081827, 0x16081827, 0x00081827}
                      : new int[]{0xB0040E18, 0x55061422, 0x00081827},
                new float[]{0.32f, 0.68f, 0.96f},
                Shader.TileMode.CLAMP));

        skirtPaint.setShader(new LinearGradient(
                skirtRect.left, skirtRect.top, skirtRect.right, skirtRect.bottom,
                light ? new int[]{0xFF9EC4D8, 0xFFCDE5F2, 0xFF9EC4D8}
                      : new int[]{0xFF061320, 0xFF102A43, 0xFF061320},
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP));

        topPaint.setShader(new LinearGradient(
                topRect.left, topRect.top, topRect.right, topRect.bottom,
                light ? new int[]{0xFFF5FBFF, 0xFFE1F1F9, 0xFFD5EAF5}
                      : new int[]{0xFF224B68, 0xFF1C3953, 0xFF0C2035},
                new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP));

        float d = getResources().getDisplayMetrics().density;
        rimPaint.setStrokeWidth(Math.max(1f, 1.25f * d));
        rimPaint.setShader(new LinearGradient(
                topRect.left, topRect.top, topRect.right, topRect.bottom,
                light ? new int[]{0xFFFFFFFF, 0x88135879, 0x22081827}
                      : new int[]{0x66B9F3FF, 0x3342647E, 0x10000000},
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP));

        textPaint.setColor(light ? 0xFF126E91 : 0xFFE4F5FF);
        textPaint.setTextSize(side * 0.115f);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        subTextPaint.setColor(light ? 0xFF41657A : 0xFF829CAE);
        subTextPaint.setTextSize(side * 0.068f);
        Paint.FontMetrics sfm = subTextPaint.getFontMetrics();
        textX = topRect.centerX();
        textY = topRect.centerY() - side * 0.03f - (fm.ascent + fm.descent) * 0.5f;
        subTextY = topRect.centerY() + side * 0.085f - (sfm.ascent + sfm.descent) * 0.5f;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (topRect.isEmpty()) return;
        canvas.drawOval(shadowRect, shadowPaint);
        canvas.drawRoundRect(skirtRect, cornerRadius, cornerRadius, skirtPaint);
        canvas.drawRoundRect(topRect, cornerRadius, cornerRadius, topPaint);
        canvas.drawRoundRect(topRect, cornerRadius, cornerRadius, rimPaint);
        canvas.drawText("CleanYourTV", textX, textY, textPaint);
        canvas.drawText(versionSubtitle, textX, subTextY, subTextPaint);
    }
}
