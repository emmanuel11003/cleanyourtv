package com.gathin.tvhome;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.BitmapFactory;
import android.os.Binder;
import android.os.IBinder;
import android.util.DisplayMetrics;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.Locale;

/**
 * On-demand foreground service hosting the built-in local Wi-Fi Wallpaper & Backup Sync server.
 * Consumes 0% CPU and opens no port when stopped, enforces session-scoped 6-digit PINs,
 * shuts down automatically after 5 minutes of inactivity, and requires TV-side confirmation
 * before applying remote settings backups.
 */
public final class WallpaperSyncService extends Service {
    static final String ACTION_STATE_CHANGED = "com.gathin.tvhome.SYNC_STATE_CHANGED";
    static final String ACTION_STOP = "com.gathin.tvhome.SYNC_STOP";
    private static final String CHANNEL_ID = "tvhome_wifi_sync";
    private static final int NOTIF_ID = 4102;
    private static final int DEFAULT_PORT = 8765;
    private static final int MAX_RAW_DIMENSION = 16384;
    private static final long MAX_DECODED_MEMORY_BYTES = 48L * 1024L * 1024L;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    static final class PendingRestore {
        final String json;
        final int settingCount;
        final int orderCount;
        final long receivedAtMs;

        PendingRestore(String json, int settingCount, int orderCount, long receivedAtMs) {
            this.json = json;
            this.settingCount = settingCount;
            this.orderCount = orderCount;
            this.receivedAtMs = receivedAtMs;
        }
    }

    private final IBinder binder = new LocalBinder();
    private static volatile WallpaperSyncService activeInstance;
    private static volatile String sessionPin;
    private WallpaperHttpServer server;
    private volatile PendingRestore pendingRestore;
    private volatile String lastRestoreState = "";

    static boolean isRunningNow() {
        WallpaperSyncService inst = activeInstance;
        return inst != null && inst.isRunning();
    }

    private String currentPin;
    private String lastError;

    final class LocalBinder extends Binder {
        WallpaperSyncService service() {
            return WallpaperSyncService.this;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        currentPin = loadOrCreatePin(this);
        ensureChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopServer();
            stopSelf();
            return START_NOT_STICKY;
        }
        // Satisfy Android 8+ startForegroundService() contract immediately before binding socket.
        if (!isRunning()) {
            try {
                startForeground(NOTIF_ID, buildNotification(getString(R.string.sync_running)));
            } catch (Throwable ignored) {
            }
        }
        startServer();
        if (!isRunning()) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public void onDestroy() {
        stopServerInternal(false, false);
        super.onDestroy();
    }

    synchronized void startServer() {
        if (server != null && server.isRunning()) return;
        lastError = null;
        pendingRestore = null;
        lastRestoreState = "";
        currentPin = generateSessionPin();
        sessionPin = currentPin;
        WallpaperHttpServer s = new WallpaperHttpServer(new DirectHandler(), currentPin,
                () -> LauncherExecutors.main().post(() -> handleInactivityTimeout()));
        try {
            int port = s.start(DEFAULT_PORT);
            server = s;
            activeInstance = this;
            String ip = NetworkAddress.localIpv4(this);
            String url = ip != null ? "http://" + ip + ":" + port : "port " + port;
            try {
                startForeground(NOTIF_ID, buildNotification(url));
            } catch (RuntimeException e) {
                s.stop();
                server = null;
                if (activeInstance == this) activeInstance = null;
                lastError = "Unable to start foreground service";
            }
        } catch (IOException e) {
            lastError = "Could not bind local sync port";
            server = null;
            if (activeInstance == this) activeInstance = null;
        }
        notifyUi();
    }

    private void handleInactivityTimeout() {
        lastError = getString(R.string.sync_timeout_stopped);
        stopServerInternal(true, true);
    }

    synchronized void stopServer() {
        lastError = null;
        stopServerInternal(true, true);
    }

    private synchronized void stopServerInternal(boolean stopService, boolean clearSessionCreds) {
        if (server != null) {
            server.stop();
            server = null;
        }
        if (clearSessionCreds) {
            sessionPin = null;
            currentPin = null;
            pendingRestore = null;
        }
        if (activeInstance == this) activeInstance = null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        if (stopService) stopSelf();
        notifyUi();
    }

    synchronized boolean isRunning() {
        return server != null && server.isRunning();
    }

    synchronized int getPort() {
        return server != null ? server.getPort() : DEFAULT_PORT;
    }

    synchronized String getPin() {
        if (currentPin == null || currentPin.length() < 6) {
            currentPin = loadOrCreatePin(this);
        }
        return currentPin;
    }

    synchronized String rotatePin() {
        currentPin = generateSessionPin();
        sessionPin = currentPin;
        if (server != null) server.setPin(currentPin);
        notifyUi();
        return currentPin;
    }

    static String rotatePinNow(Context ctx) {
        WallpaperSyncService inst = activeInstance;
        if (inst != null) return inst.rotatePin();
        String pin = generateSessionPin();
        sessionPin = pin;
        return pin;
    }

    static String currentPinNow(Context ctx) {
        WallpaperSyncService inst = activeInstance;
        if (inst != null) return inst.getPin();
        return loadOrCreatePin(ctx);
    }

    PendingRestore getPendingRestore() {
        return pendingRestore;
    }

    synchronized SettingsBackup.Summary confirmPendingRestore() {
        PendingRestore pr = pendingRestore;
        pendingRestore = null;
        if (pr == null) {
            notifyUi();
            return new SettingsBackup.Summary(false, null, 0, 0, "No pending restore");
        }
        SettingsBackup.Summary res = SettingsBackup.importJson(this, pr.json);
        if (res.ok) {
            lastRestoreState = "confirmed";
            HomeKeyService.reloadConfigFromHost();
            InputKeyService.reloadConfigFromHost();
            notifyLauncher(this);
        } else {
            lastRestoreState = "failed";
        }
        notifyUi();
        return res;
    }

    synchronized void declinePendingRestore() {
        pendingRestore = null;
        lastRestoreState = "declined";
        notifyUi();
    }

    synchronized String getLastError() {
        return lastError;
    }

    private void notifyUi() {
        sendBroadcast(new Intent(ACTION_STATE_CHANGED).setPackage(getPackageName()));
    }

    private Notification buildNotification(String url) {
        Intent openIntent = new Intent(this, WallpaperSyncActivity.class);
        PendingIntent contentPi = PendingIntent.getActivity(this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stopIntent = new Intent(this, WallpaperSyncService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_sync)
                .setContentTitle(getString(R.string.wallpaper_sync_title))
                .setContentText(url)
                .setContentIntent(contentPi)
                .addAction(new Notification.Action.Builder(null, getString(R.string.sync_stop), stopPi).build())
                .setOngoing(true)
                .build();
    }

    private void ensureChannel() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm == null) return;
        nm.createNotificationChannel(new NotificationChannel(
                CHANNEL_ID, getString(R.string.wallpaper_sync_title), NotificationManager.IMPORTANCE_LOW));
    }

    static String loadOrCreatePin(Context ctx) {
        String existing = sessionPin;
        if (existing != null && existing.length() == 6) return existing;
        String pin = generateSessionPin();
        sessionPin = pin;
        return pin;
    }

    static String generateSessionPin() {
        return String.format(Locale.ROOT, "%06d", SECURE_RANDOM.nextInt(1_000_000));
    }

    private final class DirectHandler implements WallpaperHttpServer.Handler {
        @Override
        public String statusJson() {
            boolean[] st = WallpaperSyncService.directStatus(WallpaperSyncService.this);
            String pendingState = pendingRestore != null ? "pending" : lastRestoreState;
            return "{\"ok\":true,\"bridgeAvailable\":true,\"homeSet\":" + st[0]
                    + ",\"screensaverSet\":" + st[1]
                    + ",\"restoreState\":\"" + pendingState + "\"}";
        }

        @Override
        public WallpaperHttpServer.Result applyWallpaper(String target, byte[] imageBytes) {
            if (!WallpaperHttpServer.isSupportedImageHeader(imageBytes, imageBytes.length)) {
                return WallpaperHttpServer.Result.fail(415, "Unsupported image format (use JPG, PNG, or WebP)");
            }
            boolean ok = true;
            if ("home".equals(target) || "both".equals(target)) {
                ok &= WallpaperSyncService.directApply(WallpaperSyncService.this, "home", imageBytes);
            }
            if ("screensaver".equals(target) || "both".equals(target)) {
                ok &= WallpaperSyncService.directApply(WallpaperSyncService.this, "screensaver", imageBytes);
            }
            notifyUi();
            return ok ? WallpaperHttpServer.Result.success()
                    : WallpaperHttpServer.Result.fail(400, "Invalid image dimensions or storage error");
        }

        @Override
        public WallpaperHttpServer.Result clearWallpaper(String target) {
            boolean ok = true;
            if ("home".equals(target) || "both".equals(target)) {
                ok &= WallpaperSyncService.directClear(WallpaperSyncService.this, "home");
            }
            if ("screensaver".equals(target) || "both".equals(target)) {
                ok &= WallpaperSyncService.directClear(WallpaperSyncService.this, "screensaver");
            }
            notifyUi();
            return ok ? WallpaperHttpServer.Result.success()
                    : WallpaperHttpServer.Result.fail(500, "Could not clear wallpaper");
        }

        @Override
        public String exportBackupJson() {
            try {
                return SettingsBackup.exportJson(WallpaperSyncService.this);
            } catch (Exception e) {
                return null;
            }
        }

        @Override
        public WallpaperHttpServer.Result importBackupJson(String json) {
            SettingsBackup.Summary validated = SettingsBackup.validatePayload(WallpaperSyncService.this, json);
            if (!validated.ok) {
                return WallpaperHttpServer.Result.fail(400, validated.error);
            }
            pendingRestore = new PendingRestore(
                    json, validated.settingCount, validated.orderCount, System.currentTimeMillis());
            lastRestoreState = "pending";
            notifyUi();
            return WallpaperHttpServer.Result.pendingConfirmation();
        }
    }

    static final String ACTION_WALLPAPER_UPDATED = "com.gathin.tvhome.ACTION_WALLPAPER_UPDATED";
    static final long MAX_BYTES = 15L * 1024L * 1024L;
    private static final String TARGET_HOME = "home";
    private static final String TARGET_SCREENSAVER = "screensaver";
    private static final String HOME_FILE = "home_wallpaper.jpg";
    private static final String SCREENSAVER_FILE = "screensaver_wallpaper.jpg";

    private static String fileNameFor(String target) {
        if (TARGET_HOME.equals(target)) return HOME_FILE;
        if (TARGET_SCREENSAVER.equals(target)) return SCREENSAVER_FILE;
        return null;
    }

    private static File resolveStorageDir(Context ctx) {
        File dir = Config.dir(ctx);
        if (dir != null && (dir.isDirectory() || dir.mkdirs())) return dir;
        File internal = ctx.getFilesDir();
        if (internal != null && !internal.isDirectory()) internal.mkdirs();
        return internal;
    }

    /** Validates image file header bytes, raw dimensions, sampled dimensions, and estimated decode memory. */
    static boolean isSafeImageFile(Context ctx, File file) {
        if (ctx == null || file == null || !file.isFile() || file.length() <= 0 || file.length() > MAX_BYTES) {
            return false;
        }
        byte[] head = new byte[24];
        try (FileInputStream in = new FileInputStream(file)) {
            int n = in.read(head);
            if (!WallpaperHttpServer.isSupportedImageHeader(head, Math.max(0, n))) {
                return false;
            }
        } catch (IOException e) {
            return false;
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0
                || bounds.outWidth > MAX_RAW_DIMENSION || bounds.outHeight > MAX_RAW_DIMENSION) {
            return false;
        }
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        int sample = WallpaperSize.sampleSize(bounds.outWidth, bounds.outHeight, dm.widthPixels, dm.heightPixels);
        int sampledW = Math.max(1, bounds.outWidth / sample);
        int sampledH = Math.max(1, bounds.outHeight / sample);
        long decodedBytes = (long) sampledW * sampledH * 4L;
        return decodedBytes <= MAX_DECODED_MEMORY_BYTES && WallpaperSize.accepted(sampledW, sampledH);
    }

    static boolean[] directStatus(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
        String homePath = prefs.getString(Config.WALLPAPER_CHOICE_KEY, null);
        String ssPath = prefs.getString(Config.SCREENSAVER_WALLPAPER_KEY, null);
        File homeFile = homePath != null && !"none".equals(homePath) ? new File(homePath) : null;
        File ssFile = ssPath != null ? new File(ssPath) : null;
        return new boolean[]{
                homeFile != null && homeFile.isFile() && homeFile.length() > 0,
                ssFile != null && ssFile.isFile() && ssFile.length() > 0
        };
    }

    static final Object FILE_LOCK = new Object();

    static void removeAlternateCustomFile(Context ctx, boolean isScreensaver, File keep) {
        if (ctx == null) return;
        String[] names = isScreensaver
                ? new String[]{SCREENSAVER_FILE, "custom_screensaver_wallpaper.jpg"}
                : new String[]{HOME_FILE, "custom_wallpaper.jpg"};
        String keepPath = null;
        if (keep != null) {
            try {
                keepPath = keep.getCanonicalPath();
            } catch (IOException e) {
                keepPath = keep.getAbsolutePath();
            }
        }
        synchronized (FILE_LOCK) {
            for (File root : new File[]{Config.dir(ctx), ctx.getFilesDir()}) {
                if (root == null) continue;
                for (String n : names) {
                    File candidate = new File(root, n);
                    if (!candidate.exists()) continue;
                    String candPath;
                    try {
                        candPath = candidate.getCanonicalPath();
                    } catch (IOException e) {
                        candPath = candidate.getAbsolutePath();
                    }
                    if (keepPath != null && keepPath.equals(candPath)) continue;
                    //noinspection ResultOfMethodCallIgnored
                    candidate.delete();
                }
            }
        }
    }

    static boolean directApply(Context ctx, String target, byte[] imageBytes) {
        synchronized (FILE_LOCK) {
            String name = fileNameFor(target);
            if (ctx == null || name == null || imageBytes == null || imageBytes.length == 0 || imageBytes.length > MAX_BYTES) {
                return false;
            }
            if (!WallpaperHttpServer.isSupportedImageHeader(imageBytes, imageBytes.length)) {
                return false;
            }
            File dir = resolveStorageDir(ctx);
            if (dir == null) return false;
            File tmp = new File(dir, name + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(imageBytes);
                out.flush();
            } catch (IOException e) {
                //noinspection ResultOfMethodCallIgnored
                if (tmp.exists()) tmp.delete();
                return false;
            }
            if (!isSafeImageFile(ctx, tmp)) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                return false;
            }
            File dest = new File(dir, name);
            boolean moved = tmp.renameTo(dest);
            if (!moved && dest.exists() && dest.delete()) {
                moved = tmp.renameTo(dest);
            }
            if (!moved) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                return false;
            }
            removeAlternateCustomFile(ctx, !TARGET_HOME.equals(target), dest);
            SharedPreferences prefs = ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
            SharedPreferences.Editor ed = prefs.edit();
            if (TARGET_HOME.equals(target)) {
                ed.putString(Config.WALLPAPER_CHOICE_KEY, dest.getAbsolutePath())
                        .remove("prev_wallpaper_choice");
            } else {
                ed.putString(Config.SCREENSAVER_WALLPAPER_KEY, dest.getAbsolutePath());
                ed.putString(Config.SCREENSAVER_BG_KEY, "wallpaper");
            }
            long rev = prefs.getLong(Config.SETTINGS_REVISION_KEY, 0L) + 1L;
            ed.putLong(Config.SETTINGS_REVISION_KEY, rev).apply();
            Config.invalidateCache();
            WallpaperCache.clear();
            notifyLauncher(ctx);
            return true;
        }
    }

    static boolean directClear(Context ctx, String target) {
        synchronized (FILE_LOCK) {
            String name = fileNameFor(target);
            File dir = ctx == null ? null : resolveStorageDir(ctx);
            if (name == null || dir == null) return false;
            File tmp = new File(dir, name + ".tmp");
            File dest = new File(dir, name);
            //noinspection ResultOfMethodCallIgnored
            if (tmp.exists()) tmp.delete();
            //noinspection ResultOfMethodCallIgnored
            if (dest.exists()) dest.delete();
            removeAlternateCustomFile(ctx, !TARGET_HOME.equals(target), null);
            SharedPreferences prefs = ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
            SharedPreferences.Editor ed = prefs.edit();
            if (TARGET_HOME.equals(target)) {
                ed.remove(Config.WALLPAPER_CHOICE_KEY);
                ed.remove("prev_wallpaper_choice");
            } else {
                ed.remove(Config.SCREENSAVER_WALLPAPER_KEY);
                ed.remove(Config.SCREENSAVER_BG_KEY);
            }
            long rev = prefs.getLong(Config.SETTINGS_REVISION_KEY, 0L) + 1L;
            ed.putLong(Config.SETTINGS_REVISION_KEY, rev).apply();
            Config.invalidateCache();
            WallpaperCache.clear();
            notifyLauncher(ctx);
            return true;
        }
    }

    static void notifyLauncher(Context ctx) {
        Intent intent = new Intent(ACTION_WALLPAPER_UPDATED).setPackage(ctx.getPackageName());
        ctx.sendBroadcast(intent);
    }
}
