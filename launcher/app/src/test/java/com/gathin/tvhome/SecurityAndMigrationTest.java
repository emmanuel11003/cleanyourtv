package com.gathin.tvhome;

import android.content.SharedPreferences;

import org.junit.After;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Pure-JVM verification of v8.4.0 security hardening, preference schema migrations,
 * package launch validation, and animation scaling.
 */
public class SecurityAndMigrationTest {

    @After
    public void resetMotionScale() {
        Motion.setAnimationScale(1f);
    }

    @Test
    public void trustedLocalAddressesOnlyAllowLanLoopbackAndLinkLocal() throws Exception {
        assertTrue(WallpaperHttpServer.isTrustedLocalAddress(InetAddress.getByName("127.0.0.1")));
        assertTrue(WallpaperHttpServer.isTrustedLocalAddress(InetAddress.getByName("192.168.31.51")));
        assertTrue(WallpaperHttpServer.isTrustedLocalAddress(InetAddress.getByName("10.0.0.5")));
        assertTrue(WallpaperHttpServer.isTrustedLocalAddress(InetAddress.getByName("169.254.1.2")));
        assertFalse(WallpaperHttpServer.isTrustedLocalAddress(InetAddress.getByName("8.8.8.8")));
        assertFalse(WallpaperHttpServer.isTrustedLocalAddress(null));
    }

    @Test
    public void hostHeaderGuardBlocksDnsRebindingAndWrongPorts() {
        assertTrue(WallpaperHttpServer.isAllowedHostHeader("192.168.1.50:8787", 8787));
        assertTrue(WallpaperHttpServer.isAllowedHostHeader("localhost:8787", 8787));
        assertTrue(WallpaperHttpServer.isAllowedHostHeader("127.0.0.1", 8787));
        assertFalse(WallpaperHttpServer.isAllowedHostHeader("192.168.1.50:9999", 8787));
        assertFalse(WallpaperHttpServer.isAllowedHostHeader("evil.example:8787", 8787));
        assertFalse(WallpaperHttpServer.isAllowedHostHeader("evil.example", 8787));
        assertFalse(WallpaperHttpServer.isAllowedHostHeader("", 8787));
        assertFalse(WallpaperHttpServer.isAllowedHostHeader(null, 8787));
    }

    @Test
    public void csrfHeaderGuardRejectsCrossSiteRequestsAndMismatchedOrigins() {
        Map<String, String> headers = new HashMap<>();
        headers.put("sec-fetch-site", "cross-site");
        assertFalse(WallpaperHttpServer.isAllowedCsrfHeaders("POST", headers, "192.168.1.50:8787"));

        headers.clear();
        headers.put("origin", "https://attacker.example");
        assertFalse(WallpaperHttpServer.isAllowedCsrfHeaders("POST", headers, "192.168.1.50:8787"));

        headers.put("origin", "null");
        assertFalse(WallpaperHttpServer.isAllowedCsrfHeaders("POST", headers, "192.168.1.50:8787"));

        headers.put("origin", "http://192.168.1.50:8787");
        headers.put("sec-fetch-site", "same-origin");
        assertTrue(WallpaperHttpServer.isAllowedCsrfHeaders("POST", headers, "192.168.1.50:8787"));
    }

    @Test
    public void wallpaperServerEnforcesPinLockoutSessionTokenAndIdleShutdown() throws Exception {
        final long[] now = {1_000_000L};
        CountDownLatch timedOut = new CountDownLatch(1);
        WallpaperHttpServer server = new WallpaperHttpServer(
                new WallpaperHttpServer.Handler() {
                    @Override public String statusJson() {
                        return "{\"ok\":true}";
                    }
                    @Override public WallpaperHttpServer.Result applyWallpaper(String target, byte[] bytes) {
                        return WallpaperHttpServer.Result.success();
                    }
                    @Override public WallpaperHttpServer.Result clearWallpaper(String target) {
                        return WallpaperHttpServer.Result.success();
                    }
                    @Override public String exportBackupJson() {
                        return "{\"format\":\"cleanyourtv_backup\"}";
                    }
                    @Override public WallpaperHttpServer.Result importBackupJson(String json) {
                        return WallpaperHttpServer.Result.pendingConfirmation();
                    }
                },
                "654321",
                timedOut::countDown,
                () -> now[0]);

        int port = server.start(18790);
        try {
            // 1. Unauthenticated /api/wallpaper must be rejected with 403
            String unauth = rawHttp(port, "POST /api/wallpaper HTTP/1.1\r\nHost: 127.0.0.1:" + port
                    + "\r\nContent-Length: 4\r\nConnection: close\r\n\r\ntest");
            assertTrue("Expected 403 on unauthenticated POST, got: " + unauth, unauth.contains(" 403 "));

            // 2. Host header DNS rebinding attempt rejected with 403
            String evilHost = rawHttp(port, "GET /api/backup HTTP/1.1\r\nHost: evil.example:" + port
                    + "\r\nConnection: close\r\n\r\n");
            assertTrue(evilHost.contains(" 403 "));

            // 3. Total 4 failed auth/PIN attempts return 403 (unauth above = 1st attempt + 3 here), 5th returns 429 lockout
            for (int i = 0; i < 3; i++) {
                String bad = rawHttp(port, "POST /api/pair HTTP/1.1\r\nHost: 127.0.0.1:" + port
                        + "\r\nX-Pin: 000000\r\nContent-Length: 0\r\nConnection: close\r\n\r\n");
                assertTrue("Expected 403 on attempt " + (i + 2) + ", got: " + bad, bad.contains(" 403 "));
            }
            String locked = rawHttp(port, "POST /api/pair HTTP/1.1\r\nHost: 127.0.0.1:" + port
                    + "\r\nX-Pin: 000000\r\nContent-Length: 0\r\nConnection: close\r\n\r\n");
            assertTrue("Expected 429 lockout, got: " + locked, locked.contains(" 429 "));

            // Advance past 60s lockout and pair cleanly with valid PIN
            now[0] += WallpaperHttpServer.LOCKOUT_MS + 10L;
            String paired = rawHttp(port, "POST /api/pair HTTP/1.1\r\nHost: 127.0.0.1:" + port
                    + "\r\nX-Pin: 654321\r\nContent-Length: 0\r\nConnection: close\r\n\r\n");
            assertTrue("Expected 200 after valid PIN, got: " + paired, paired.contains(" 200 "));
            int tokIdx = paired.indexOf("\"token\":\"");
            assertTrue(tokIdx > 0);
            String token = paired.substring(tokIdx + 9, paired.indexOf('"', tokIdx + 9));
            assertEquals(64, token.length());

            // Authenticated backup GET succeeds
            String backup = rawHttp(port, "GET /api/backup HTTP/1.1\r\nHost: 127.0.0.1:" + port
                    + "\r\nX-Session-Token: " + token + "\r\nConnection: close\r\n\r\n");
            assertTrue(backup.contains(" 200 "));
            assertTrue(backup.contains("cleanyourtv_backup"));

            // Authenticated backup POST returns 202 confirmation required
            String restore = rawHttp(port, "POST /api/backup HTTP/1.1\r\nHost: 127.0.0.1:" + port
                    + "\r\nX-Session-Token: " + token
                    + "\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}");
            assertTrue("Expected 202 Accepted for remote restore, got: " + restore, restore.contains(" 202 "));

            // Advance past 5-minute idle timeout -> stops server and fires callback
            now[0] += WallpaperHttpServer.INACTIVITY_TIMEOUT_MS + 100L;
            server.checkIdleTimeout();
            assertTrue(timedOut.await(2, TimeUnit.SECONDS));
            assertFalse(server.isRunning());
        } finally {
            server.stop();
        }
    }

    @Test
    public void safeLaunchPackageAndPrefKeyValidationWork() {
        assertTrue(AppLaunchActivity.isSafeLaunchPackage("com.netflix.ninja", "com.gathin.tvhome"));
        assertFalse(AppLaunchActivity.isSafeLaunchPackage("com.gathin.tvhome", "com.gathin.tvhome"));
        assertFalse(AppLaunchActivity.isSafeLaunchPackage("", "com.gathin.tvhome"));
        assertFalse(AppLaunchActivity.isSafeLaunchPackage("com.bad/../pkg", "com.gathin.tvhome"));

        assertTrue(SettingsBackup.isValidPrefKey("dock_opacity"));
        assertTrue(SettingsBackup.isValidPrefKey("home_size_preset"));
        assertTrue(SettingsBackup.isValidPrefKey("com.netflix.ninja/.MainActivity"));
        assertFalse(SettingsBackup.isValidPrefKey(""));
        assertFalse(SettingsBackup.isValidPrefKey("../escape"));
        assertFalse(SettingsBackup.isValidPrefKey("bad\nkey"));
        assertNull(SettingsBackup.sanitizeRestoredWallpaperPath(null, "/data/local/tmp/wp.jpg"));
        assertEquals("none", SettingsBackup.sanitizeRestoredWallpaperPath(null, "none"));
        assertEquals("default", SettingsBackup.sanitizeRestoredWallpaperPath(null, "default"));
        assertNull(SettingsBackup.sanitizeRestoredWallpaperPath(null, "../evil.jpg"));
        assertNull(SettingsBackup.sanitizeRestoredWallpaperPath(null, "bad\0path.jpg"));
    }

    @Test
    public void httpServerFailsClosedWhenPinMissingRejectsMissingHostAndDoesNotLockOutExpiredToken() throws Exception {
        WallpaperHttpServer.Handler stub = new WallpaperHttpServer.Handler() {
            @Override public String statusJson() { return "{}"; }
            @Override public WallpaperHttpServer.Result applyWallpaper(String target, byte[] imageBytes) {
                return WallpaperHttpServer.Result.success();
            }
            @Override public WallpaperHttpServer.Result clearWallpaper(String target) {
                return WallpaperHttpServer.Result.success();
            }
            @Override public String exportBackupJson() { return "{}"; }
            @Override public WallpaperHttpServer.Result importBackupJson(String json) {
                return WallpaperHttpServer.Result.success();
            }
        };
        final long[] now = {2_000_000L};
        WallpaperHttpServer emptyPinServer = new WallpaperHttpServer(stub, "", () -> {}, () -> now[0]);
        int p1 = emptyPinServer.start(18791);
        try {
            String noHost = rawHttp(p1, "GET /api/status HTTP/1.1\r\nConnection: close\r\n\r\n");
            assertTrue("Missing Host header must be rejected with 403, got: " + noHost, noHost.contains(" 403 "));

            String pairEmpty = rawHttp(p1, "POST /api/pair HTTP/1.1\r\nHost: 127.0.0.1:" + p1
                    + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n");
            assertTrue("Empty PIN must fail closed (503), got: " + pairEmpty, pairEmpty.contains(" 503 "));
        } finally {
            emptyPinServer.stop();
        }

        WallpaperHttpServer tokenServer = new WallpaperHttpServer(stub, "123456", () -> {}, () -> now[0]);
        int p2 = tokenServer.start(18792);
        try {
            String paired = rawHttp(p2, "POST /api/pair HTTP/1.1\r\nHost: 127.0.0.1:" + p2
                    + "\r\nX-Pin: 123456\r\nContent-Length: 0\r\nConnection: close\r\n\r\n");
            int tokIdx = paired.indexOf("\"token\":\"");
            String token = paired.substring(tokIdx + 9, paired.indexOf('"', tokIdx + 9));

            now[0] += WallpaperHttpServer.SESSION_TTL_MS + 100L;
            for (int i = 0; i < 6; i++) {
                String expired = rawHttp(p2, "GET /api/backup HTTP/1.1\r\nHost: 127.0.0.1:" + p2
                        + "\r\nX-Session-Token: " + token + "\r\nConnection: close\r\n\r\n");
                assertTrue("Expired token must return 401 without PIN lockout, got: " + expired,
                        expired.contains(" 401 "));
            }
            String repair = rawHttp(p2, "POST /api/pair HTTP/1.1\r\nHost: 127.0.0.1:" + p2
                    + "\r\nX-Pin: 123456\r\nContent-Length: 0\r\nConnection: close\r\n\r\n");
            assertTrue("Valid PIN after expired tokens must pair (200), got: " + repair, repair.contains(" 200 "));
        } finally {
            tokenServer.stop();
        }
    }

    @Test
    public void preferenceMigrationPreservesLegacyChoicesAndIsIdempotent() {
        InMemoryPrefs prefs = new InMemoryPrefs();
        prefs.map.put("columns", 5);
        prefs.map.put("boot_to_live_tv", true);
        prefs.map.put("clock_wallpaper", true);
        prefs.map.put(Config.APPEARANCE_KEY, "LIGHT");

        Config.migratePreferences(prefs);

        assertEquals(Config.CURRENT_PREFS_SCHEMA_VERSION,
                prefs.getInt(Config.PREFS_SCHEMA_VERSION_KEY, 0));
        assertEquals(5, prefs.getInt("columns", -1));
        assertEquals(TvOsTheme.SIZE_LARGE, prefs.getString(Config.HOME_SIZE_KEY, ""));
        assertEquals(Config.STARTUP_LIVE_TV, prefs.getString(Config.STARTUP_DEST_KEY, ""));
        assertEquals("wallpaper", prefs.getString(Config.SCREENSAVER_BG_KEY, ""));
        assertEquals(TvOsTheme.APPEARANCE_LIGHT, prefs.getString(Config.APPEARANCE_KEY, ""));

        // Second pass leaves migrated values untouched
        prefs.map.put("columns", 6);
        Config.migratePreferences(prefs);
        assertEquals(6, prefs.getInt("columns", -1));
    }

    @Test
    public void quickTogglesAndOrderParticipateInBackupKeysAndMigrations() {
        java.util.List<String> backupKeys = java.util.Arrays.asList(Config.ON_TV_CHOICE_KEYS);
        assertTrue(backupKeys.contains(Config.QS_HIDDEN_TILES_KEY));
        assertTrue(backupKeys.contains(Config.QS_TILE_ORDER_KEY));
        assertTrue(backupKeys.contains("volume_hold_repeat"));
        for (QuickToggle toggle : QuickToggle.values()) {
            assertTrue("Missing ON_TV_CHOICE_KEYS entry for " + toggle.key, backupKeys.contains(toggle.key));
        }

        InMemoryPrefs prefs = new InMemoryPrefs();
        prefs.map.put(Config.QS_HIDDEN_TILES_KEY, "wifi,+show_stats,+show_greeting");
        prefs.map.put(Config.QS_TILE_ORDER_KEY, "show_stats,screensaver,wifi,notifications");
        prefs.map.put(QuickToggle.STATS.key, true);
        prefs.map.put(QuickToggle.SOUNDS.key, true);

        Config.migratePreferences(prefs);
        assertEquals("wifi,+show_stats,+show_greeting", prefs.getString(Config.QS_HIDDEN_TILES_KEY, ""));
        assertEquals("show_stats,screensaver,wifi,notifications", prefs.getString(Config.QS_TILE_ORDER_KEY, ""));
        assertTrue(prefs.getBoolean(QuickToggle.STATS.key, false));
        assertTrue(prefs.getBoolean(QuickToggle.SOUNDS.key, false));
    }

    @Test
    public void motionAnimationScaleControlsDurations() {
        Motion.setAnimationScale(1.5f);
        assertEquals(300L, Motion.scaleDuration(200L));
        Motion.setAnimationScale(0f);
        assertFalse(Motion.animatorsEnabled());
        assertEquals(0L, Motion.scaleDuration(200L));
    }

    private static String rawHttp(int port, String request) throws Exception {
        try (Socket s = new Socket("127.0.0.1", port)) {
            s.setSoTimeout(3000);
            OutputStream out = s.getOutputStream();
            out.write(request.getBytes(StandardCharsets.UTF_8));
            out.flush();
            InputStream in = s.getInputStream();
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[2048];
            int n;
            while ((n = in.read(buf)) > 0) baos.write(buf, 0, n);
            return new String(baos.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static final class InMemoryPrefs implements SharedPreferences {
        final Map<String, Object> map = new HashMap<>();

        @Override public Map<String, ?> getAll() { return new HashMap<>(map); }
        @Override public String getString(String k, String d) {
            Object v = map.get(k); return v instanceof String ? (String) v : d;
        }
        @Override public Set<String> getStringSet(String k, Set<String> d) { return d; }
        @Override public int getInt(String k, int d) {
            Object v = map.get(k); return v instanceof Integer ? (Integer) v : d;
        }
        @Override public long getLong(String k, long d) {
            Object v = map.get(k); return v instanceof Long ? (Long) v : d;
        }
        @Override public float getFloat(String k, float d) {
            Object v = map.get(k); return v instanceof Float ? (Float) v : d;
        }
        @Override public boolean getBoolean(String k, boolean d) {
            Object v = map.get(k); return v instanceof Boolean ? (Boolean) v : d;
        }
        @Override public boolean contains(String k) { return map.containsKey(k); }
        @Override public Editor edit() {
            return new Editor() {
                private final Map<String, Object> staged = new HashMap<>();
                private boolean clear = false;
                @Override public Editor putString(String k, String v) { staged.put(k, v); return this; }
                @Override public Editor putStringSet(String k, Set<String> v) { staged.put(k, v); return this; }
                @Override public Editor putInt(String k, int v) { staged.put(k, v); return this; }
                @Override public Editor putLong(String k, long v) { staged.put(k, v); return this; }
                @Override public Editor putFloat(String k, float v) { staged.put(k, v); return this; }
                @Override public Editor putBoolean(String k, boolean v) { staged.put(k, v); return this; }
                @Override public Editor remove(String k) { staged.put(k, null); return this; }
                @Override public Editor clear() { clear = true; return this; }
                @Override public boolean commit() {
                    if (clear) map.clear();
                    for (Map.Entry<String, Object> e : staged.entrySet()) {
                        if (e.getValue() == null) map.remove(e.getKey());
                        else map.put(e.getKey(), e.getValue());
                    }
                    return true;
                }
                @Override public void apply() { commit(); }
            };
        }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
    }
}
