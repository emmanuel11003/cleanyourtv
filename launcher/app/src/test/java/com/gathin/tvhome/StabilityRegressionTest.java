package com.gathin.tvhome;

import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;

import org.junit.Test;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Pure-JVM regression tests for stability fixes:
 * - SpotlightDialog.highlightMatch bounds safety with case-expanding Unicode characters
 * - SettingsBackup.putTypedPref strict type validation
 * - WallpaperHttpServer image header sniffing and JSON error escaping
 */
public class StabilityRegressionTest {

    @Test
    public void highlightMatchHandlesCaseExpandingUnicodeSafely() {
        String title = "\u0130\u0130a";
        String lower = title.toLowerCase(Locale.ROOT);
        assertTrue(lower.length() > title.length());
        assertEquals(title, SpotlightDialog.highlightMatch(title, lower, "a", 0xFF000000));
        assertEquals("Netflix", SpotlightDialog.highlightMatch("Netflix", "netflix", "", 0));
        assertEquals("Netflix", SpotlightDialog.highlightMatch("Netflix", "netflix", "xyz", 0));
        assertNull(SpotlightDialog.highlightMatch(null, null, "a", 0));
    }

    @Test
    public void wallpaperHttpServerRecognizesSupportedHeaders() {
        byte[] jpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};
        byte[] png = new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
        byte[] webp = new byte[]{'R', 'I', 'F', 'F', 1, 2, 3, 4, 'W', 'E', 'B', 'P'};
        byte[] bad = new byte[]{'G', 'I', 'F', '8', '9', 'a'};

        assertTrue(WallpaperHttpServer.isSupportedImageHeader(jpeg, jpeg.length));
        assertTrue(WallpaperHttpServer.isSupportedImageHeader(png, png.length));
        assertTrue(WallpaperHttpServer.isSupportedImageHeader(webp, webp.length));
        assertFalse(WallpaperHttpServer.isSupportedImageHeader(bad, bad.length));
        assertFalse(WallpaperHttpServer.isSupportedImageHeader(new byte[]{1, 2}, 2));
        assertFalse(WallpaperHttpServer.isSupportedImageHeader(null, 0));
    }

    @Test
    public void wallpaperHttpServerEscapesErrorJson() {
        assertEquals("{\"ok\":false,\"error\":\"Failed\"}", WallpaperHttpServer.formatErrorJson(null));
        assertEquals("{\"ok\":false,\"error\":\"Bad \\\"quote\\\"\\nline\\\\path\"}",
                WallpaperHttpServer.formatErrorJson("Bad \"quote\"\nline\\path"));
    }

    @Test
    public void settingsBackupPutTypedPrefRejectsMismatchedTypes() {
        FakeEditor ed = new FakeEditor();

        assertTrue(SettingsBackup.putTypedPref(ed, "flag", "bool", Boolean.TRUE));
        assertEquals(Boolean.TRUE, ed.values.get("flag"));

        assertFalse(SettingsBackup.putTypedPref(ed, "flag", "bool", "true"));
        assertFalse(SettingsBackup.putTypedPref(ed, "cols", "int", Double.NaN));
        assertFalse(SettingsBackup.putTypedPref(ed, "cols", "int", Double.POSITIVE_INFINITY));
        assertFalse(SettingsBackup.putTypedPref(ed, "cols", "int", "6"));

        assertTrue(SettingsBackup.putTypedPref(ed, "cols", "int", 6));
        assertEquals(6, ed.values.get("cols"));

        assertTrue(SettingsBackup.putTypedPref(ed, "rev", "long", 42L));
        assertEquals(42L, ed.values.get("rev"));

        assertTrue(SettingsBackup.putTypedPref(ed, "scale", "float", 1.5d));
        assertEquals(1.5f, ed.values.get("scale"));

        assertTrue(SettingsBackup.putTypedPref(ed, "mode", "string", "dark"));
        assertEquals("dark", ed.values.get("mode"));
        assertFalse(SettingsBackup.putTypedPref(ed, "mode", "string", 123));
        assertFalse(SettingsBackup.putTypedPref(ed, "", "string", "x"));
    }

    @Test
    public void systemSettingsFiltersTvStubResolvers() {
        assertTrue(SystemSettings.isStub(null));
        assertTrue(SystemSettings.isStub(new ResolveInfo()));
        assertTrue(SystemSettings.isStub(resolve("com.android.tv.frameworkpackagestubs",
                "com.android.tv.frameworkpackagestubs.Stubs$DocumentsStub")));
        assertTrue(SystemSettings.isStub(resolve("com.android.tv.frameworkpackagestubs",
                "com.android.tv.frameworkpackagestubs.Stubs$SettingsStub")));
        assertTrue(SystemSettings.isStub(resolve("com.android.tv.settings",
                "com.android.tv.settings.EmptyStubActivity")));
        assertTrue(SystemSettings.isStub(resolve("com.amazon.tv.settings",
                "com.amazon.tv.settings.CTSDummy")));
        assertFalse(SystemSettings.isStub(resolve("com.android.tv.settings",
                "com.android.tv.settings.MainSettings")));
        assertFalse(SystemSettings.isStub(resolve("com.google.android.providers.media.module",
                "com.android.providers.media.photopicker.PhotoPickerActivity")));
    }

    private static ResolveInfo resolve(String pkg, String cls) {
        ResolveInfo ri = new ResolveInfo();
        ri.activityInfo = new ActivityInfo();
        ri.activityInfo.packageName = pkg;
        ri.activityInfo.name = cls;
        return ri;
    }

    private static final class FakeEditor implements SharedPreferences.Editor {
        final Map<String, Object> values = new HashMap<>();

        @Override public SharedPreferences.Editor putString(String k, String v) { values.put(k, v); return this; }
        @Override public SharedPreferences.Editor putStringSet(String k, Set<String> v) { values.put(k, v); return this; }
        @Override public SharedPreferences.Editor putInt(String k, int v) { values.put(k, v); return this; }
        @Override public SharedPreferences.Editor putLong(String k, long v) { values.put(k, v); return this; }
        @Override public SharedPreferences.Editor putFloat(String k, float v) { values.put(k, v); return this; }
        @Override public SharedPreferences.Editor putBoolean(String k, boolean v) { values.put(k, v); return this; }
        @Override public SharedPreferences.Editor remove(String k) { values.remove(k); return this; }
        @Override public SharedPreferences.Editor clear() { values.clear(); return this; }
        @Override public boolean commit() { return true; }
        @Override public void apply() {}
    }
}
