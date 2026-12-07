package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorSpace;
import android.util.DisplayMetrics;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Compact 2-slot GPU-backed wallpaper cache (Home slot + Screensaver slot) supporting both
 * external wallpaper files and the bundled {@code R.drawable.default_wallpaper} resource.
 *
 * Pre-warming the Screensaver slot off-thread while Home is visible eliminates the multi-hop
 * decode delay when opening ClockActivity / ClockDream so Frame 1 already renders the wallpaper.
 */
final class WallpaperCache {
    static final int SLOT_HOME = 0;
    static final int SLOT_SCREENSAVER = 1;

    private static final Object LOCK = new Object();
    private static final String[] KEYS = new String[2];
    private static final Bitmap[] BITMAPS = new Bitmap[2];

    private WallpaperCache() {}

    static String keyFor(File file, int resId, int screenW, int screenH, int shade, Bitmap.Config cfg) {
        String src = (file != null && file.isFile())
                ? "f:" + file.getAbsolutePath() + "@" + file.length() + "@" + file.lastModified()
                : "r:" + resId;
        return src + "|" + screenW + "x" + screenH + "|" + shade + "|" + cfg.name();
    }

    /** Returns cached GPU bitmap for this slot or decodes synchronously (instant on cache hit). */
    static Bitmap getOrDecode(int slot, Context ctx, File file, int fallbackResId,
                              int screenW, int screenH, int shade, Bitmap.Config cfg) {
        if (ctx == null || screenW <= 0 || screenH <= 0) return null;
        String key = keyFor(file, fallbackResId, screenW, screenH, shade, cfg);
        synchronized (LOCK) {
            Bitmap cached = BITMAPS[slot];
            if (key.equals(KEYS[slot]) && cached != null && !cached.isRecycled()) {
                return cached;
            }
        }
        Bitmap decoded = (file != null && file.isFile())
                ? decodeFile(file, screenW, screenH, shade, cfg)
                : decodeResource(ctx.getResources(), fallbackResId, screenW, screenH, shade, cfg);
        if (decoded == null && file != null && fallbackResId != 0) {
            decoded = decodeResource(ctx.getResources(), fallbackResId, screenW, screenH, shade, cfg);
        }
        if (decoded != null) {
            synchronized (LOCK) {
                KEYS[slot] = key;
                BITMAPS[slot] = decoded;
            }
        }
        return decoded;
    }

    /** Releases cached wallpaper references on memory pressure or wallpaper replacement. */
    static void clear() {
        synchronized (LOCK) {
            for (int i = 0; i < BITMAPS.length; i++) {
                KEYS[i] = null;
                BITMAPS[i] = null;
            }
        }
    }

    /** Releases a single cached wallpaper slot (e.g. screensaver slot on UI_HIDDEN). */
    static void clearSlot(int slot) {
        if (slot < 0 || slot >= BITMAPS.length) return;
        synchronized (LOCK) {
            KEYS[slot] = null;
            BITMAPS[slot] = null;
        }
    }

    /** Resolves which external file (or null for bundled default_wallpaper) the screensaver should show. */
    static File resolveScreensaverFile(Context ctx, Config cfg) {
        SharedPreferences choices = ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
        String customScreensaver = choices.getString(Config.SCREENSAVER_WALLPAPER_KEY, null);
        if (customScreensaver != null && !customScreensaver.isEmpty()) {
            File ssFile = new File(customScreensaver);
            if (ssFile.isFile() && ssFile.length() > 0) return ssFile;
        }
        List<File> available = cfg.wallpapers;
        if (available.isEmpty()) {
            if ("none".equals(choices.getString(Config.WALLPAPER_CHOICE_KEY, null))) {
                return null;
            }
            available = new ArrayList<>();
            for (File root : new File[]{Config.dir(ctx), ctx.getFilesDir()}) {
                if (root == null) continue;
                File homeCustom = new File(root, "home_wallpaper.jpg");
                if (homeCustom.isFile() && homeCustom.length() > 0) available.add(homeCustom);
                File custom = new File(root, "custom_wallpaper.jpg");
                if (custom.isFile() && custom.length() > 0 && !available.contains(custom)) available.add(custom);
                File single = new File(root, Config.WALLPAPER_NAME);
                if (single.isFile() && single.length() > 0 && !available.contains(single)) available.add(single);
                for (File img : WallpaperRotation.images(new File(root, "wallpapers"))) {
                    if (!available.contains(img)) available.add(img);
                }
            }
        }
        if (available.isEmpty()) return null;
        String shown = ctx.getSharedPreferences("wallpaper_rotation", Context.MODE_PRIVATE).getString("image", "");
        File current = WallpaperRotation.find(available, shown);
        return current != null ? current : available.get(0);
    }

    /** Off-thread warmup so opening Screensaver renders its dimmed wallpaper on Frame 1 with 0 ms decode lag. */
    static void prewarmScreensaver(Context ctx, Config cfg) {
        if (ctx == null || cfg == null) return;
        SharedPreferences choices = ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
        String bgChoice = choices.getString(Config.SCREENSAVER_BG_KEY, null);
        boolean wantWallpaper = "wallpaper".equals(bgChoice) || (bgChoice == null && cfg.clockWallpaper);
        if (!wantWallpaper) return;
        final Context appCtx = ctx.getApplicationContext();
        final int shade = cfg.clockWallpaperDim > 0 ? (cfg.clockWallpaperDim * 255 / 100) << 24 : 0;
        final DisplayMetrics dm = appCtx.getResources().getDisplayMetrics();
        final int[] target = WallpaperSize.targetBounds(dm.widthPixels, dm.heightPixels,
                cfg.displayProfile.wallpaperMaxDecodeWidth, cfg.displayProfile.wallpaperMaxDecodeHeight);
        final int w = target[0], h = target[1];
        final Bitmap.Config wpCfg = cfg.wallpaperTrueColor ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565;
        LauncherExecutors.main().postDelayed(() -> LauncherExecutors.io().execute(() -> {
            File file = resolveScreensaverFile(appCtx, cfg);
            getOrDecode(SLOT_SCREENSAVER, appCtx, file, R.drawable.default_wallpaper,
                    w, h, shade, wpCfg);
        }), 1200L);
    }

    static Bitmap decodeFile(File file, int screenW, int screenH, int shade, Bitmap.Config bitmapConfig) {
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getPath(), options);
            int width = options.outWidth, height = options.outHeight;
            if (width <= 0 || height <= 0) return null;
            int sample = WallpaperSize.sampleSize(width, height, screenW, screenH);
            if (!WallpaperSize.accepted(width / sample, height / sample)) return null;
            options.inJustDecodeBounds = false;
            options.inSampleSize = sample;
            int[] scale = WallpaperSize.coverScale(width / sample, height / sample, screenW, screenH);
            if (scale != null) {
                options.inScaled = true;
                options.inDensity = scale[0];
                options.inTargetDensity = scale[1];
            }
            options.inPreferredConfig = bitmapConfig;
            options.inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB);
            options.inMutable = shade != 0;
            Bitmap decoded = BitmapFactory.decodeFile(file.getPath(), options);
            return finalizeGpuBitmap(decoded, shade);
        } catch (Exception | OutOfMemoryError failure) {
            return null;
        }
    }

    static Bitmap decodeResource(Resources res, int resId, int screenW, int screenH,
                                 int shade, Bitmap.Config bitmapConfig) {
        if (res == null || resId == 0) return null;
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inScaled = false;
            if (screenW > 0 && screenH > 0) {
                options.inJustDecodeBounds = true;
                BitmapFactory.decodeResource(res, resId, options);
                int w = options.outWidth, h = options.outHeight;
                if (w > 0 && h > 0) {
                    int sample = WallpaperSize.sampleSize(w, h, screenW, screenH);
                    options.inSampleSize = sample;
                    int[] scale = WallpaperSize.coverScale(w / sample, h / sample, screenW, screenH);
                    if (scale != null) {
                        options.inScaled = true;
                        options.inDensity = scale[0];
                        options.inTargetDensity = scale[1];
                    }
                }
                options.inJustDecodeBounds = false;
            }
            options.inPreferredConfig = bitmapConfig;
            options.inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB);
            options.inMutable = shade != 0;
            Bitmap decoded = BitmapFactory.decodeResource(res, resId, options);
            return finalizeGpuBitmap(decoded, shade);
        } catch (Exception | OutOfMemoryError failure) {
            return null;
        }
    }

    private static Bitmap finalizeGpuBitmap(Bitmap decoded, int shade) {
        if (decoded == null) return null;
        if (shade != 0) {
            if (!decoded.isMutable()) {
                Bitmap.Config mutableCfg = decoded.getConfig() == Bitmap.Config.RGB_565
                        ? Bitmap.Config.RGB_565 : Bitmap.Config.ARGB_8888;
                Bitmap copy = decoded.copy(mutableCfg, true);
                if (copy != null) {
                    decoded.recycle();
                    decoded = copy;
                }
            }
            if (decoded.isMutable()) {
                new Canvas(decoded).drawColor(shade);
            }
        }
        // Opaque wallpapers never need alpha blending over the screen; dropping the alpha flag disables GL_BLEND.
        if (shade == 0 && !decoded.hasAlpha() && decoded.getConfig() != Bitmap.Config.HARDWARE) {
            decoded.setHasAlpha(false);
        }
        Bitmap gpu = decoded.copy(Bitmap.Config.HARDWARE, false);
        if (gpu != null) {
            decoded.recycle();
            return gpu;
        }
        return decoded;
    }
}
