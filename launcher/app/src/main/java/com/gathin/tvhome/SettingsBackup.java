package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * Single-file JSON backup and restore for CleanYourTV launcher layout, settings,
 * custom app labels, hidden apps, app library selections, custom button mappings,
 * and optional config.json overlay with strict schema validation and atomic rollback.
 */
final class SettingsBackup {
    static final String BACKUP_FILE_NAME = "cleanyourtv-backup.json";
    static final int SCHEMA_VERSION = 1;
    static final int MAX_BACKUP_BYTES = 512 * 1024;
    private static final int MAX_SETTINGS_COUNT = 256;
    private static final int MAX_KEY_LENGTH = 128;
    private static final int MAX_STRING_VAL_LENGTH = 16 * 1024;

    private SettingsBackup() {}

    static final class Summary {
        final boolean ok;
        final String path;
        final int settingCount;
        final int orderCount;
        final String error;

        Summary(boolean ok, String path, int settingCount, int orderCount, String error) {
            this.ok = ok;
            this.path = path;
            this.settingCount = settingCount;
            this.orderCount = orderCount;
            this.error = error;
        }
    }

    private static final class ParsedBackup {
        final JSONObject settingsObj;
        final JSONObject typesObj;
        final Order decodedOrder;
        final Set<String> libraryAdded;
        final Set<String> libraryRemoved;
        final boolean hasLibrarySection;
        final String compactOverlay;
        final Map<Integer, String> buttonMappings;
        final boolean hasButtonMappings;
        final int validatedSettingCount;
        final int orderCount;

        ParsedBackup(JSONObject settingsObj, JSONObject typesObj, Order decodedOrder,
                     Set<String> libraryAdded, Set<String> libraryRemoved, boolean hasLibrarySection,
                     String compactOverlay, Map<Integer, String> buttonMappings, boolean hasButtonMappings,
                     int validatedSettingCount, int orderCount) {
            this.settingsObj = settingsObj;
            this.typesObj = typesObj;
            this.decodedOrder = decodedOrder;
            this.libraryAdded = libraryAdded;
            this.libraryRemoved = libraryRemoved;
            this.hasLibrarySection = hasLibrarySection;
            this.compactOverlay = compactOverlay;
            this.buttonMappings = buttonMappings;
            this.hasButtonMappings = hasButtonMappings;
            this.validatedSettingCount = validatedSettingCount;
            this.orderCount = orderCount;
        }
    }

    static File primaryFile(Context ctx) {
        File dir = Config.dir(ctx);
        if (dir != null && (dir.isDirectory() || dir.mkdirs())) {
            return new File(dir, BACKUP_FILE_NAME);
        }
        return new File(ctx.getFilesDir(), BACKUP_FILE_NAME);
    }

    static File downloadMirrorFile() {
        try {
            File dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (dl != null && (dl.isDirectory() || dl.mkdirs())) {
                return new File(dl, BACKUP_FILE_NAME);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** Serializes the full launcher configuration into a portable JSON string. */
    static String exportJson(Context ctx) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("schema", SCHEMA_VERSION);
        root.put("app", ctx.getPackageName());
        root.put("exported_ms", System.currentTimeMillis());

        SharedPreferences prefs = ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
        JSONObject settingsObj = new JSONObject();
        JSONObject typesObj = new JSONObject();
        for (Map.Entry<String, ?> e : prefs.getAll().entrySet()) {
            String key = e.getKey();
            Object val = e.getValue();
            if (key == null || val == null || Config.SETTINGS_REVISION_KEY.equals(key)
                    || Config.THEME_SIGNATURE_KEY.equals(key)) continue;
            if (val instanceof Boolean) {
                settingsObj.put(key, val);
                typesObj.put(key, "bool");
            } else if (val instanceof Integer) {
                settingsObj.put(key, val);
                typesObj.put(key, "int");
            } else if (val instanceof Long) {
                settingsObj.put(key, val);
                typesObj.put(key, "long");
            } else if (val instanceof Float) {
                settingsObj.put(key, ((Float) val).doubleValue());
                typesObj.put(key, "float");
            } else if (val instanceof String) {
                settingsObj.put(key, val);
                typesObj.put(key, "string");
            }
        }
        root.put("settings", settingsObj);
        root.put("setting_types", typesObj);

        Order order = Order.load(ctx);
        if (order != null) {
            root.put("order", Order.encode(order));
        }

        JSONArray libAdded = new JSONArray();
        for (String pkg : LibraryApps.load(ctx)) libAdded.put(pkg);
        JSONArray libRemoved = new JSONArray();
        for (String pkg : LibraryApps.loadRemoved(ctx)) libRemoved.put(pkg);
        root.put("library_added", libAdded);
        root.put("library_removed", libRemoved);

        File dir = Config.dir(ctx);
        File cfgFile = dir != null ? new File(dir, Config.FILE_NAME) : null;
        if (cfgFile != null && cfgFile.isFile() && cfgFile.length() > 0 && cfgFile.length() <= 64 * 1024) {
            try {
                String rawCfg = readText(cfgFile);
                if (rawCfg != null) {
                    root.put("config_overlay", new JSONObject(rawCfg));
                }
            } catch (Exception ignored) {
            }
        }

        JSONObject btnObj = new JSONObject();
        for (Map.Entry<Integer, String> e : ButtonMapper.snapshotMappings(ctx).entrySet()) {
            btnObj.put("kc_" + e.getKey(), e.getValue());
        }
        root.put("button_mappings", btnObj);

        return root.toString(2);
    }

    /** Writes backup JSON to app external dir (and mirrors to Download if writable). */
    static Summary exportToDisk(Context ctx) {
        try {
            String json = exportJson(ctx);
            JSONObject parsed = new JSONObject(json);
            int settingsCount = parsed.optJSONObject("settings") != null ? parsed.optJSONObject("settings").length() : 0;
            Order order = Order.decode(parsed.optString("order", null));
            int orderCount = order != null ? order.keys.size() : 0;

            File primary = primaryFile(ctx);
            writeText(primary, json);
            File mirror = downloadMirrorFile();
            if (mirror != null && !mirror.equals(primary)) {
                try {
                    writeText(mirror, json);
                } catch (IOException ignored) {
                }
            }
            return new Summary(true, primary.getAbsolutePath(), settingsCount, orderCount, null);
        } catch (Exception e) {
            return new Summary(false, null, 0, 0, e.getMessage());
        }
    }

    /** Restores from the newest available backup file on disk. */
    static Summary restoreFromDisk(Context ctx) {
        File primary = primaryFile(ctx);
        File mirror = downloadMirrorFile();
        File src = null;
        if (primary.isFile() && primary.length() > 0) src = primary;
        if (mirror != null && mirror.isFile() && mirror.length() > 0) {
            if (src == null || mirror.lastModified() > src.lastModified()) src = mirror;
        }
        if (src == null) {
            return new Summary(false, primary.getAbsolutePath(), 0, 0, "No backup file found");
        }
        try {
            String json = readText(src);
            Summary res = importJson(ctx, json);
            return new Summary(res.ok, src.getAbsolutePath(), res.settingCount, res.orderCount, res.error);
        } catch (Exception e) {
            return new Summary(false, src.getAbsolutePath(), 0, 0, e.getMessage());
        }
    }

    /** Strictly validates backup JSON schema and constraints without mutating TV state. */
    static Summary validatePayload(Context ctx, String rawJson) {
        try {
            ParsedBackup parsed = parseAndValidate(ctx, rawJson);
            return new Summary(true, null, parsed.validatedSettingCount, parsed.orderCount, null);
        } catch (IllegalArgumentException e) {
            return new Summary(false, null, 0, 0, e.getMessage());
        }
    }

    private static ParsedBackup parseAndValidate(Context ctx, String rawJson) {
        if (rawJson == null || rawJson.trim().isEmpty()) {
            throw new IllegalArgumentException("Empty backup payload");
        }
        if (rawJson.getBytes(StandardCharsets.UTF_8).length > MAX_BACKUP_BYTES) {
            throw new IllegalArgumentException("Backup payload exceeds 512 KB limit");
        }
        final JSONObject root;
        try {
            root = new JSONObject(rawJson);
        } catch (JSONException e) {
            throw new IllegalArgumentException("Malformed JSON backup");
        }
        int schema = root.optInt("schema", -1);
        if (schema != SCHEMA_VERSION) {
            throw new IllegalArgumentException("Unsupported backup version");
        }
        String appName = root.optString("app", "");
        if (!appName.isEmpty() && ctx != null && !ctx.getPackageName().equals(appName)) {
            throw new IllegalArgumentException("Backup belongs to another app");
        }

        Order decodedOrder = null;
        if (root.has("order") && !root.isNull("order")) {
            Object rawOrder = root.opt("order");
            if (!(rawOrder instanceof String)) {
                throw new IllegalArgumentException("Invalid tile order type");
            }
            decodedOrder = Order.decode((String) rawOrder);
            if (decodedOrder == null) {
                throw new IllegalArgumentException("Invalid tile order in backup");
            }
        }

        JSONObject settingsObj = root.optJSONObject("settings");
        if (root.has("settings") && !root.isNull("settings") && settingsObj == null) {
            throw new IllegalArgumentException("Invalid settings object");
        }
        JSONObject typesObj = root.optJSONObject("setting_types");
        int settingCount = 0;
        if (settingsObj != null) {
            if (settingsObj.length() > MAX_SETTINGS_COUNT) {
                throw new IllegalArgumentException("Too many settings keys in backup");
            }
            Iterator<String> it = settingsObj.keys();
            while (it.hasNext()) {
                String k = it.next();
                if (!isValidPrefKey(k)) {
                    throw new IllegalArgumentException("Invalid setting key in backup");
                }
                if (Config.SETTINGS_REVISION_KEY.equals(k) || Config.THEME_SIGNATURE_KEY.equals(k)) {
                    continue;
                }
                Object v = settingsObj.opt(k);
                if (v instanceof String && ((String) v).length() > MAX_STRING_VAL_LENGTH) {
                    throw new IllegalArgumentException("Setting string value too large");
                }
                String type = typesObj != null ? typesObj.optString(k, "") : "";
                if (!type.isEmpty() && !("bool".equals(type) || "int".equals(type) || "long".equals(type)
                        || "float".equals(type) || "string".equals(type))) {
                    throw new IllegalArgumentException("Unsupported setting type in backup");
                }
                settingCount++;
            }
        }

        Set<String> addedSet = new HashSet<>();
        Set<String> removedSet = new HashSet<>();
        boolean hasLib = root.has("library_added") || root.has("library_removed");
        if (hasLib) {
            JSONArray libAdded = root.optJSONArray("library_added");
            JSONArray libRemoved = root.optJSONArray("library_removed");
            if ((root.has("library_added") && !root.isNull("library_added") && libAdded == null)
                    || (root.has("library_removed") && !root.isNull("library_removed") && libRemoved == null)) {
                throw new IllegalArgumentException("Invalid library list in backup");
            }
            if (libAdded != null) {
                for (int i = 0; i < libAdded.length(); i++) {
                    String pkg = libAdded.optString(i, "").trim();
                    if (!pkg.isEmpty() && LibraryApps.validPackage(pkg)) addedSet.add(pkg);
                }
            }
            if (libRemoved != null) {
                for (int i = 0; i < libRemoved.length(); i++) {
                    String pkg = libRemoved.optString(i, "").trim();
                    if (!pkg.isEmpty() && LibraryApps.validPackage(pkg)) removedSet.add(pkg);
                }
            }
        }

        String compactOverlay = null;
        if (root.has("config_overlay") && !root.isNull("config_overlay")) {
            JSONObject overlay = root.optJSONObject("config_overlay");
            if (overlay == null) {
                throw new IllegalArgumentException("Invalid config_overlay object");
            }
            compactOverlay = overlay.toString();
            if (compactOverlay.getBytes(StandardCharsets.UTF_8).length > 64 * 1024) {
                throw new IllegalArgumentException("config_overlay exceeds 64 KB limit");
            }
        }

        Map<Integer, String> parsedButtons = null;
        boolean hasButtons = root.has("button_mappings") && !root.isNull("button_mappings");
        if (hasButtons) {
            JSONObject btnObj = root.optJSONObject("button_mappings");
            if (btnObj == null) {
                throw new IllegalArgumentException("Invalid button_mappings object");
            }
            parsedButtons = ButtonMapper.parseMappingsJson(btnObj);
        }

        return new ParsedBackup(settingsObj, typesObj, decodedOrder, addedSet, removedSet, hasLib,
                compactOverlay, parsedButtons, hasButtons, settingCount,
                decodedOrder != null ? decodedOrder.keys.size() : 0);
    }

    /** Validates and applies a backup JSON payload atomically with rollback if any store fails. */
    static Summary importJson(Context ctx, String rawJson) {
        final ParsedBackup parsed;
        try {
            parsed = parseAndValidate(ctx, rawJson);
        } catch (IllegalArgumentException e) {
            return new Summary(false, null, 0, 0, e.getMessage());
        }

        SharedPreferences prefs = ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
        Map<String, Object> prevPrefs = new HashMap<>(prefs.getAll());
        Order prevOrder = Order.load(ctx);
        Set<String> prevLibAdded = parsed.hasLibrarySection ? new HashSet<>(LibraryApps.load(ctx)) : null;
        Set<String> prevLibRemoved = parsed.hasLibrarySection ? new HashSet<>(LibraryApps.loadRemoved(ctx)) : null;
        Map<Integer, String> prevButtons = parsed.hasButtonMappings ? ButtonMapper.snapshotMappings(ctx) : null;
        File dir = Config.dir(ctx);
        File cfgFile = dir != null ? new File(dir, Config.FILE_NAME) : null;
        String prevCfgText = null;
        boolean hadCfgFile = cfgFile != null && cfgFile.isFile();
        if (hadCfgFile && cfgFile.length() <= 64 * 1024) {
            try {
                prevCfgText = readText(cfgFile);
            } catch (IOException ignored) {
            }
        }

        try {
            int restoredSettings = 0;
            long nextRev = prefs.getLong(Config.SETTINGS_REVISION_KEY, 0L) + 1L;
            String existingSig = prefs.getString(Config.THEME_SIGNATURE_KEY, null);
            SharedPreferences.Editor ed = prefs.edit();
            if (parsed.settingsObj != null) {
                ed.clear();
                Iterator<String> it = parsed.settingsObj.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    if (k == null || k.isEmpty() || Config.SETTINGS_REVISION_KEY.equals(k)
                            || Config.THEME_SIGNATURE_KEY.equals(k)) continue;
                    String type = parsed.typesObj != null ? parsed.typesObj.optString(k, "") : "";
                    Object v = parsed.settingsObj.opt(k);
                    if ((Config.WALLPAPER_CHOICE_KEY.equals(k) || Config.SCREENSAVER_WALLPAPER_KEY.equals(k)
                            || "prev_wallpaper_choice".equals(k)) && v instanceof String) {
                        v = sanitizeRestoredWallpaperPath(ctx, (String) v);
                        if (v == null) continue;
                    }
                    if (putTypedPref(ed, k, type, v)) restoredSettings++;
                }
            }

            int restoredOrder = 0;
            if (parsed.decodedOrder != null) {
                if (!Order.save(Order.file(ctx), parsed.decodedOrder)) {
                    throw new IOException("Failed to write tile order");
                }
                restoredOrder = parsed.decodedOrder.keys.size();
            }

            if (parsed.hasLibrarySection && !LibraryApps.replaceAll(ctx, parsed.libraryAdded, parsed.libraryRemoved)) {
                throw new IOException("Failed to write library shortcuts");
            }

            if (parsed.compactOverlay != null && dir != null && (dir.isDirectory() || dir.mkdirs())) {
                writeText(new File(dir, Config.FILE_NAME), parsed.compactOverlay);
            }

            String sig = Config.currentThemeSignature(ctx);
            if (sig != null) {
                ed.putString(Config.THEME_SIGNATURE_KEY, sig);
            } else if (existingSig != null) {
                ed.putString(Config.THEME_SIGNATURE_KEY, existingSig);
            }
            if (!ed.putLong(Config.SETTINGS_REVISION_KEY, nextRev).commit()) {
                throw new IOException("Failed to commit restored preferences");
            }

            if (parsed.hasButtonMappings) {
                ButtonMapper.replaceAll(ctx, parsed.buttonMappings);
            }

            Config.invalidateCache();
            WallpaperCache.clear();
            UiFeedback.refresh(ctx);
            HomeKeyService.reloadConfigFromHost();
            InputKeyService.reloadConfigFromHost();
            WallpaperSyncService.notifyLauncher(ctx);
            return new Summary(true, null, restoredSettings, restoredOrder, null);
        } catch (Exception e) {
            rollback(ctx, prefs, prevPrefs, prevOrder, prevLibAdded, prevLibRemoved, prevButtons, cfgFile, hadCfgFile, prevCfgText);
            return new Summary(false, null, 0, 0, e.getMessage() != null ? e.getMessage() : "Restore failed");
        }
    }

    private static void rollback(Context ctx, SharedPreferences prefs, Map<String, Object> prevPrefs,
                                 Order prevOrder, Set<String> prevLibAdded, Set<String> prevLibRemoved,
                                 Map<Integer, String> prevButtons, File cfgFile,
                                 boolean hadCfgFile, String prevCfgText) {
        try {
            SharedPreferences.Editor ed = prefs.edit().clear();
            for (Map.Entry<String, Object> e : prevPrefs.entrySet()) {
                putTypedPref(ed, e.getKey(), "", e.getValue());
            }
            ed.commit();
        } catch (Throwable ignored) {
        }
        try {
            if (prevOrder != null) {
                Order.save(Order.file(ctx), prevOrder);
            } else {
                File orderFile = Order.file(ctx);
                if (orderFile != null && orderFile.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    orderFile.delete();
                }
            }
        } catch (Throwable ignored) {
        }
        if (prevLibAdded != null && prevLibRemoved != null) {
            try {
                LibraryApps.replaceAll(ctx, prevLibAdded, prevLibRemoved);
            } catch (Throwable ignored) {
            }
        }
        if (cfgFile != null) {
            try {
                if (hadCfgFile && prevCfgText != null) {
                    writeText(cfgFile, prevCfgText);
                } else if (!hadCfgFile && cfgFile.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    cfgFile.delete();
                }
            } catch (Throwable ignored) {
            }
        }
        if (prevButtons != null) {
            try {
                ButtonMapper.replaceAll(ctx, prevButtons);
            } catch (Throwable ignored) {
            }
        }
        Config.invalidateCache();
    }

    static boolean isValidPrefKey(String key) {
        if (key == null || key.isEmpty() || key.length() > MAX_KEY_LENGTH || key.contains("..")) return false;
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (c < 0x20 || c >= 0x7F) return false;
        }
        return true;
    }

    /** Ensures restored wallpaper paths do not escape app storage or point to missing files on disk. */
    static String sanitizeRestoredWallpaperPath(Context ctx, String path) {
        if (path == null) return null;
        String trimmed = path.trim();
        if (trimmed.isEmpty()) return null;
        if (WallpaperRotation.CHOICE_NONE.equals(trimmed)
                || WallpaperRotation.CHOICE_DEFAULT.equals(trimmed)) return trimmed;
        if (trimmed.contains("..") || trimmed.indexOf('\0') >= 0) return null;
        try {
            File appExt = ctx != null ? Config.dir(ctx) : null;
            File appInt = ctx != null ? ctx.getFilesDir() : null;
            String extRoot = appExt != null ? appExt.getCanonicalPath() + File.separator : null;
            String intRoot = appInt != null ? appInt.getCanonicalPath() + File.separator : null;
            if (trimmed.indexOf('/') < 0 && trimmed.indexOf('\\') < 0) {
                if (extRoot == null) return null;
                for (File cand : new File[]{new File(new File(appExt, "wallpapers"), trimmed), new File(appExt, trimmed)}) {
                    if (cand.getCanonicalPath().startsWith(extRoot) && cand.isFile() && cand.length() > 0) {
                        return trimmed;
                    }
                }
                return null;
            }
            File f = new File(trimmed);
            String canonical = f.getCanonicalPath();
            boolean inAppDir = (extRoot != null && canonical.startsWith(extRoot))
                    || (intRoot != null && canonical.startsWith(intRoot));
            if (!inAppDir) return null;
            return (f.isFile() && f.length() > 0) ? f.getAbsolutePath() : null;
        } catch (IOException e) {
            return null;
        }
    }

    static boolean putTypedPref(SharedPreferences.Editor ed, String k, String type, Object v) {
        if (ed == null || k == null || k.isEmpty() || v == null || v == JSONObject.NULL) return false;
        if ("bool".equals(type)) {
            if (!(v instanceof Boolean)) return false;
            ed.putBoolean(k, (Boolean) v);
            return true;
        }
        if ("int".equals(type)) {
            if (!(v instanceof Number)) return false;
            double d = ((Number) v).doubleValue();
            if (!Double.isFinite(d)) return false;
            ed.putInt(k, ((Number) v).intValue());
            return true;
        }
        if ("long".equals(type)) {
            if (!(v instanceof Number)) return false;
            double d = ((Number) v).doubleValue();
            if (!Double.isFinite(d)) return false;
            ed.putLong(k, ((Number) v).longValue());
            return true;
        }
        if ("float".equals(type)) {
            if (!(v instanceof Number)) return false;
            double d = ((Number) v).doubleValue();
            if (!Double.isFinite(d)) return false;
            ed.putFloat(k, (float) d);
            return true;
        }
        if ("string".equals(type)) {
            if (!(v instanceof String)) return false;
            ed.putString(k, (String) v);
            return true;
        }
        if (type == null || type.isEmpty()) {
            if (v instanceof Boolean) {
                ed.putBoolean(k, (Boolean) v);
                return true;
            }
            if (v instanceof Integer) {
                ed.putInt(k, (Integer) v);
                return true;
            }
            if (v instanceof Long) {
                ed.putLong(k, (Long) v);
                return true;
            }
            if (v instanceof Number) {
                double d = ((Number) v).doubleValue();
                if (!Double.isFinite(d)) return false;
                if (d == Math.rint(d) && d >= Integer.MIN_VALUE && d <= Integer.MAX_VALUE) {
                    ed.putInt(k, (int) d);
                } else if (d == Math.rint(d) && d >= Long.MIN_VALUE && d <= Long.MAX_VALUE) {
                    ed.putLong(k, (long) d);
                } else {
                    ed.putFloat(k, (float) d);
                }
                return true;
            }
            if (v instanceof String) {
                ed.putString(k, (String) v);
                return true;
            }
        }
        return false;
    }

    private static String readText(File f) throws IOException {
        if (f.length() > MAX_BACKUP_BYTES) throw new IOException("Backup file too large");
        try (FileInputStream in = new FileInputStream(f);
             ByteArrayOutputStream out = new ByteArrayOutputStream((int) f.length())) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static void writeText(File dest, String text) throws IOException {
        File tmp = new File(dest.getParentFile(), dest.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.flush();
        }
        if (!tmp.renameTo(dest)) {
            if (!dest.exists() || !dest.delete() || !tmp.renameTo(dest)) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                throw new IOException("Cannot finalize " + dest.getName());
            }
        }
    }
}
