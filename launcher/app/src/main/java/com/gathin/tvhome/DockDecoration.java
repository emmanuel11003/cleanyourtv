package com.gathin.tvhome;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

/** Draws the tvOS style lighter band behind the first (dock) row and adds a gap below it. */
public class DockDecoration extends RecyclerView.ItemDecoration {

    private final int dockSize;
    private final float density;
    private final Paint band = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint outerEdge = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final RectF rect = new RectF();
    private final boolean translucent;
    private final int opacity;
    private TvOsTheme.Palette palette = TvOsTheme.DARK_GLASS;

    /** Extra band below the tiles for their names (always_show_names), in px. */
    private final float namesRoom;
    /** Light glass like the top bar's pills (config.xml dock_glass): a white tint that fades downwards. */
    private final boolean lightGlass;
    /** Padding all round the tiles equal to the gap between them (config.xml dock_even_padding). */
    private final boolean evenPadding;
    /** Cached shader and translation matrix to avoid per-frame allocations during scrolling. */
    private final Matrix shaderMatrix = new Matrix();
    private LinearGradient glassShader;
    private float lastShaderHeight = -1f;
    private float cachedDockLeft = Float.NaN;
    private float cachedDockRight = Float.NaN;
    private int lastParentWidth = -1;
    /** Draw the band and its edge (config.xml dock_band); false leaves the tiles floating on the wallpaper. */
    private final boolean bandVisible;
    /** single_row: the tiles after the dock share its row, so they take the same offsets to stay level with it. */
    private final boolean singleRow;
    /** dock_band_all: in a single row, the band runs behind every app instead of the dock apps only. */
    private final boolean bandAll;

    /**
     * @param translucent the cinematic shelf's band: the artwork and the glow show through it.
     * @param names       the dock tiles show their names, so the band reaches down over them.
     * @param opacity     the plain band's opacity in percent (dock_opacity), so a wallpaper can show through it.
     * @param lightGlass  a light frosted band like the pills, for a sky or wallpaper behind it.
     * @param evenPadding the band's padding is the gap between the tiles on all four sides (dock_even_padding).
     * @param bandVisible false skips the band and its edge, so the tiles float on the wallpaper (dock_band).
     * @param singleRow   every app sits in the dock's row (single_row); the band covers the dock apps only, unless bandAll.
     * @param bandAll     with singleRow, the band runs behind every app in the row (dock_band_all).
     */
    DockDecoration(int dockSize, float density, boolean translucent, boolean names, int opacity, boolean lightGlass,
                   boolean evenPadding, boolean bandVisible, boolean singleRow, boolean bandAll) {
        this.dockSize = dockSize;
        this.singleRow = singleRow;
        this.bandAll = singleRow && bandAll;
        this.density = density;
        this.namesRoom = names ? 22 * density : 0;
        this.lightGlass = lightGlass;
        this.evenPadding = evenPadding;
        this.bandVisible = bandVisible;
        this.translucent = translucent;
        this.opacity = opacity;
        outerEdge.setStyle(Paint.Style.STROKE);
        outerEdge.setStrokeWidth(density);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(density);
        applyPaletteColors();
    }

    void setPalette(TvOsTheme.Palette p) {
        TvOsTheme.Palette next = p != null ? p : TvOsTheme.DARK_GLASS;
        if (this.palette.id == next.id) return;
        this.palette = next;
        glassShader = null;
        lastShaderHeight = -1f;
        applyPaletteColors();
    }

    void invalidateDockBounds() {
        cachedDockLeft = Float.NaN;
        cachedDockRight = Float.NaN;
    }

    private void applyPaletteColors() {
        if (palette.opaque || palette.light) {
            band.setShader(null);
            band.setColor(palette.dockTop);
            edge.setColor(palette.dockBorder);
            outerEdge.setColor(palette.dockContrastBorder);
        } else {
            band.setShader(null);
            band.setColor(translucent ? 0x8C121014 : (Math.round(opacity * 2.55f) << 24) | 0x141416);
            edge.setColor(lightGlass ? 0x38FFFFFF : translucent ? 0x26FFFFFF : 0x1FFFFFFF);
            outerEdge.setColor(0x00000000);
        }
    }

    /** Concentric corners: the band's radius is the tiles' radius plus the band's padding around them. */
    static float radiusPx(float tileRadiusPx, float paddingPx) {
        return tileRadiusPx + paddingPx;
    }

    /**
     * The band's padding on every side for dock_even_padding: the gap between two dock tiles (a cell minus its tile, as
     * AppAdapter.tileWidthPx lays them out), capped by the room the grid leaves at its edges.
     */
    static float evenPaddingPx(int innerWidthPx, int columns, int tileWidthPx, float roomPx) {
        float gap = columns > 0 ? innerWidthPx / (float) columns - tileWidthPx : 0f;
        return Math.max(0f, Math.min(gap, roomPx));
    }

    @Override
    public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent,
                               @NonNull RecyclerView.State state) {
        int pos = parent.getChildAdapterPosition(view);
        if (pos >= 0 && (singleRow || pos < dockSize)) {
            outRect.top = (int) (6 * density);
            outRect.bottom = (int) (12 * density);
        }
    }

    @Override
    public void onDraw(@NonNull Canvas c, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        if (!bandVisible) return;
        int parentWidth = parent.getWidth();
        if (lastParentWidth != parentWidth) {
            lastParentWidth = parentWidth;
            cachedDockLeft = Float.NaN;
            cachedDockRight = Float.NaN;
        }
        boolean any = false;
        int cardWidth = 0;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            RecyclerView.ViewHolder vh = parent.getChildViewHolder(child);
            int pos = vh != null ? vh.getBindingAdapterPosition() : RecyclerView.NO_POSITION;
            if (pos < 0 || (!bandAll && pos >= dockSize)) continue;
            View card = vh instanceof AppAdapter.Holder ? ((AppAdapter.Holder) vh).card : child.findViewById(R.id.card);
            if (card == null) continue;
            float l = child.getLeft() + card.getLeft();
            float t = child.getTop() + card.getTop() + child.getTranslationY();
            float r = l + card.getWidth();
            float b = t + card.getHeight();
            cardWidth = card.getWidth();
            if (pos == 0 || pos == dockSize - 1) {
                cachedDockLeft = Float.isNaN(cachedDockLeft) ? l : Math.min(cachedDockLeft, l);
                cachedDockRight = Float.isNaN(cachedDockRight) ? r : Math.max(cachedDockRight, r);
            }
            if (!any) {
                rect.set(l, t, r, b);
                any = true;
            } else {
                rect.union(l, t, r, b);
            }
        }
        if (!any) return;

        // In a vertical grid, preserve the horizontal dock width even if edge tiles temporarily detach while scrolling
        if (!singleRow) {
            if (!Float.isNaN(cachedDockLeft)) rect.left = Math.min(rect.left, cachedDockLeft);
            if (!Float.isNaN(cachedDockRight)) rect.right = Math.max(rect.right, cachedDockRight);
        }

        float cardTop = rect.top;
        float pad = 14 * density;
        // The band can only draw inside the grid, and the first and last dock tiles sit 12dp in from its
        // edges: a full 14dp at the sides sliced the rounded ends flat (#454). Keep the sides, with the
        // 1dp edge line, inside the grid; the top and bottom have room.
        // 22dp at the sides (the grid's 10dp padding makes room): a focused first or last tile grows about 7dp
        // outwards and still keeps about the band's top margin from its rounded end.
        float sidePad = 22 * density;
        float side = Math.max(0f, Math.min(sidePad, Math.min(rect.left, parent.getWidth() - rect.right) - density));
        float radius = AppAdapter.cornerRadius(cardWidth, density);
        if (evenPadding) {
            // The same padding on all four sides, so the band's corners are concentric with the tiles' everywhere.
            int inner = parent.getWidth() - parent.getPaddingLeft() - parent.getPaddingRight();
            // In a single row, the row scrolls horizontally so its top limits the padding;
            // in a vertical grid, the dock scrolls vertically, so only the horizontal room limits the padding.
            float sideRoom = Math.min(rect.left, parent.getWidth() - rect.right) - density;
            float room = singleRow ? rect.top - density : sideRoom;
            float even = evenPaddingPx(inner, dockSize, cardWidth, room);
            rect.inset(-even, -even);
            radius = radiusPx(radius, even);
        } else {
            // dock_even_padding off: the band as before, with its fixed 26 dp corners.
            rect.inset(singleRow ? -sidePad : -side, -pad);
            radius = 26 * density;
        }
        if (singleRow) {
            // Tiles past the screen's edge: the band stops at the grid's edge with its rounded end instead of being
            // sliced square there.
            rect.left = Math.max(rect.left, density);
            rect.right = Math.min(rect.right, parent.getWidth() - density);
        } else if (cardTop > 0f && rect.top < density) {
            // Keep the rounded top border intact while the dock tiles are still visible below the top bar.
            rect.top = density;
        }
        rect.bottom += namesRoom;
        if (!palette.opaque && (lightGlass || palette.light)) {
            float bandHeight = rect.height();
            int topC = palette.light ? palette.dockTop : lightGlassColor(0x24, 245, 2.3f);
            int botC = palette.light ? palette.dockBottom : lightGlassColor(0x0D, 200, 1.6f);
            if (glassShader == null || Math.abs(bandHeight - lastShaderHeight) > 1f) {
                glassShader = new LinearGradient(0f, 0f, 0f, bandHeight, topC, botC, Shader.TileMode.CLAMP);
                lastShaderHeight = bandHeight;
                band.setShader(glassShader);
            }
            shaderMatrix.setTranslate(0f, rect.top);
            glassShader.setLocalMatrix(shaderMatrix);
        } else {
            band.setShader(null);
        }
        c.drawRoundRect(rect, radius, radius, band);
        if ((outerEdge.getColor() >>> 24) > 0) {
            rect.inset(-density, -density);
            c.drawRoundRect(rect, radius + density, radius + density, outerEdge);
            rect.inset(density, density);
        }
        c.drawRoundRect(rect, radius, radius, edge);
    }

    private int lightGlassColor(int defaultAlpha, int maxAlpha, float slope) {
        if (opacity <= 30) return (defaultAlpha << 24) | 0xFFFFFF;
        int a = Math.min(maxAlpha, Math.round(defaultAlpha + (opacity - 30) * slope));
        return (a << 24) | 0xFFFFFF;
    }
}
