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
 * the whole window. The fade grows in over the first pixels of scrolling, so the dock at rest draws directly.
 */
final class TopFade extends RecyclerView.ItemDecoration {

    private final float length;
    private final Paint paint = new Paint();
    private final LinearGradient baseShader;
    private final Matrix matrix = new Matrix();
    private float currentFade;

    private TopFade(float length) {
        this.length = length;
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        this.baseShader = new LinearGradient(0f, 0f, 0f, Math.max(1f, length), 0xFF000000, 0x00000000, Shader.TileMode.CLAMP);
        paint.setShader(baseShader);
    }

    static void attach(RecyclerView grid, float length) {
        if (grid == null || length <= 0f) return;
        TopFade decoration = new TopFade(length);
        decoration.syncLayer(grid);
        grid.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                decoration.syncLayer(rv);
            }

            @Override
            public void onScrollStateChanged(@NonNull RecyclerView rv, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    decoration.syncLayer(rv);
                }
            }
        });
        grid.addItemDecoration(decoration);
    }

    /** Only allocate the offscreen hardware layer while scrolled; at rest on the dock, draw directly to screen. */
    private void syncLayer(RecyclerView grid) {
        currentFade = height(grid.computeVerticalScrollOffset(), length);
        int desired = currentFade > 0f ? View.LAYER_TYPE_HARDWARE : View.LAYER_TYPE_NONE;
        if (grid.getLayerType() != desired) {
            grid.setLayerType(desired, null);
        }
    }

    /** How tall the fade is after scrolling {@code scrolled} pixels: nothing at rest, then up to {@code length}. */
    static float height(int scrolled, float length) {
        return length > 0f ? Math.max(0f, Math.min(length, scrolled)) : 0f;
    }

    @Override
    public void onDrawOver(@NonNull Canvas c, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        if (length <= 0f) return;
        if (parent.computeVerticalScrollOffset() <= 0) {
            currentFade = 0f;
            if (parent.getLayerType() != View.LAYER_TYPE_NONE) {
                parent.post(() -> {
                    if (parent.computeVerticalScrollOffset() <= 0 && parent.getLayerType() != View.LAYER_TYPE_NONE) {
                        parent.setLayerType(View.LAYER_TYPE_NONE, null);
                    }
                });
            }
            return;
        }
        float fade = currentFade;
        if (fade <= 0f || parent.getLayerType() != View.LAYER_TYPE_HARDWARE) return;
        matrix.setScale(1f, fade / length);
        baseShader.setLocalMatrix(matrix);
        c.drawRect(0f, 0f, parent.getWidth(), fade, paint);
    }
}
