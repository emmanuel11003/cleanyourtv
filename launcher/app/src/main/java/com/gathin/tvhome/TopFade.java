package com.gathin.tvhome;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

/**
 * fade_rows: the rows fade out as they scroll up under the clock, instead of being cut off at the grid's top
 * edge. It erases the top of the grid's own picture, so whatever is behind Home (a wallpaper, the sky) shows
 * through; the grid draws into a hardware layer for that ({@link #attach}), or the erasing would punch through
 * the whole window. Android's own requiresFadingEdge draws its fade in the wrong place with this grid's
 * clipChildren=false, so it is not used. The fade grows in over the first pixels of scrolling, so the dock at
 * rest is untouched.
 */
final class TopFade extends RecyclerView.ItemDecoration {

    private final float length;
    private final Paint paint = new Paint();
    private final LinearGradient baseShader;
    private final Matrix matrix = new Matrix();

    private TopFade(float length) {
        this.length = length;
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        this.baseShader = new LinearGradient(0f, 0f, 0f, length, 0xFF000000, 0x00000000, Shader.TileMode.CLAMP);
        paint.setShader(baseShader);
    }

    static void attach(RecyclerView grid, float length) {
        TopFade decoration = new TopFade(length);
        syncLayer(grid, length);
        grid.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                syncLayer(rv, length);
            }
        });
        grid.addItemDecoration(decoration);
    }

    /** Only allocate the offscreen hardware layer while scrolled; at rest on the dock, draw directly to screen. */
    private static void syncLayer(RecyclerView grid, float length) {
        int desired = height(grid.computeVerticalScrollOffset(), length) > 0f
                ? View.LAYER_TYPE_HARDWARE : View.LAYER_TYPE_NONE;
        if (grid.getLayerType() != desired) {
            grid.setLayerType(desired, null);
        }
    }

    /** How tall the fade is after scrolling {@code scrolled} pixels: nothing at rest, then up to {@code length}. */
    static float height(int scrolled, float length) {
        return Math.max(0f, Math.min(length, scrolled));
    }

    @Override
    public void onDrawOver(@NonNull Canvas c, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        float fade = height(parent.computeVerticalScrollOffset(), length);
        if (fade <= 0f || parent.getLayerType() != View.LAYER_TYPE_HARDWARE) return;
        matrix.setScale(1f, fade / length);
        baseShader.setLocalMatrix(matrix);
        c.drawRect(0f, 0f, parent.getWidth(), fade, paint);
    }
}
