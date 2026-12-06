package com.gathin.tvhome;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.provider.Settings;

/** The standard settings intent, or, when nothing usable answers it, the first vendor settings entry
 *  from settings_fallback_components that is installed (Xiaomi China, TCL / FFALCON, Fire OS), else the
 *  AOSP TV settings app's main screen where it is installed. */
final class SystemSettings {
    private SystemSettings() {}

    static boolean isStub(ResolveInfo ri) {
        if (ri == null || ri.activityInfo == null) return true;
        String pkg = ri.activityInfo.packageName;
        String cls = ri.activityInfo.name;
        return "com.android.tv.frameworkpackagestubs".equals(pkg)
                || "com.android.cts.priv.ctsshim".equals(pkg)
                || (cls != null && (cls.contains("CTSDummy")
                    || cls.endsWith(".EmptyStubActivity")
                    || cls.contains("Stubs$")));
    }

    private static Intent resolveNonStub(Context context, Intent candidate) {
        PackageManager pm = context.getPackageManager();
        ResolveInfo resolved = pm.resolveActivity(candidate, PackageManager.MATCH_DEFAULT_ONLY);
        if (!isStub(resolved)) return candidate;
        ResolveInfo any = pm.resolveActivity(candidate, 0);
        return !isStub(any) ? candidate : null;
    }

    static Intent intent(Context context, String action) {
        PackageManager pm = context.getPackageManager();
        Intent standard = new Intent(action);
        ResolveInfo resolved = pm.resolveActivity(standard, PackageManager.MATCH_DEFAULT_ONLY);
        // Fire OS and Android TV package stubs resolve standard actions to no-op screens;
        // treat stubs as missing so the vendor or AOSP TV fallback runs.
        if (!isStub(resolved)) return standard;
        Intent vendor = vendorIntent(context);
        if (vendor != null) return vendor;
        // Some firmware ships the AOSP TV settings app with no filter for the standard actions (HY300 Pro+
        // projector, rk3566, Android 14): open its main screen directly. Not a vendor entry, so the Settings
        // menu's "Native settings" row stays as it was.
        Intent aosp = new Intent().setComponent(AOSP_TV_SETTINGS);
        if (!isStub(pm.resolveActivity(aosp, 0))) {
            return aosp;
        }
        return standard;
    }

    private static final ComponentName AOSP_TV_SETTINGS =
            new ComponentName("com.android.tv.settings", "com.android.tv.settings.MainSettings");

    /** The first vendor settings entry from settings_fallback_components that is installed, or null
     *  when none is. China-market firmware keeps pages the AOSP TV settings has no row for -
     *  Xiaomi's Account & Security, where the ADB switch lives - in the vendor's own settings app;
     *  MainActivity's Settings menu offers it as "Native settings" while one is installed. */
    static Intent vendorIntent(Context context) {
        PackageManager pm = context.getPackageManager();
        for (String value : context.getResources().getStringArray(R.array.settings_fallback_components)) {
            ComponentName component = ComponentName.unflattenFromString(value);
            if (component == null) continue;
            Intent candidate = new Intent().setComponent(component);
            if (!isStub(pm.resolveActivity(candidate, 0))) {
                return candidate;
            }
        }
        return null;
    }

    /** The TV's App info page for pkg, or null where the firmware has none (CVTE's settings app, #1202). */
    static Intent appInfo(Context context, String pkg) {
        Intent info = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg));
        return !isStub(context.getPackageManager().resolveActivity(info, PackageManager.MATCH_DEFAULT_ONLY)) ? info : null;
    }

    /** System uninstall confirmation dialog for user-installed apps, or null if unavailable. */
    static Intent uninstall(Context context, String pkg) {
        Intent del = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg));
        return !isStub(context.getPackageManager().resolveActivity(del, PackageManager.MATCH_DEFAULT_ONLY)) ? del : null;
    }

    /** True when pkg is preinstalled on the system partition (cannot be uninstalled directly). */
    static boolean isSystemApp(Context context, String pkg) {
        try {
            ApplicationInfo ai = context.getPackageManager().getApplicationInfo(pkg, 0);
            return (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /**
     * The TV's display or picture settings. On Xiaomi sets, the AOSP DISPLAY_SETTINGS action resolves to
     * an empty stub in DroidTvSettings; on AOSP Android TV 14, Display & Sound share DisplaySoundActivity.
     */
    static Intent displayIntent(Context context) {
        PackageManager pm = context.getPackageManager();
        ComponentName xiaomi = new ComponentName("com.android.tv.settings",
                "com.xiaomi.mitv.settings.picture.PictureActivity");
        if (!isStub(pm.resolveActivity(new Intent().setComponent(xiaomi), 0))) {
            return new Intent().setComponent(xiaomi);
        }
        Intent direct = resolveNonStub(context, new Intent(Settings.ACTION_DISPLAY_SETTINGS));
        if (direct != null) return direct;
        ComponentName aospDisplaySound = new ComponentName("com.android.tv.settings",
                "com.android.tv.settings.device.displaysound.DisplaySoundActivity");
        if (!isStub(pm.resolveActivity(new Intent().setComponent(aospDisplaySound), 0))) {
            return new Intent().setComponent(aospDisplaySound);
        }
        Intent sound = resolveNonStub(context, new Intent(Settings.ACTION_SOUND_SETTINGS));
        if (sound != null) return sound;
        return intent(context, Settings.ACTION_SETTINGS);
    }

    /** The TV's sound settings, falling back from TV sound action to Android TV DisplaySound / Settings. */
    static Intent soundIntent(Context context) {
        Intent tvSound = resolveNonStub(context, new Intent("com.android.tv.action.VIEW_SOUND_SETTINGS"));
        if (tvSound != null) return tvSound;
        Intent sound = resolveNonStub(context, new Intent(Settings.ACTION_SOUND_SETTINGS));
        if (sound != null) return sound;
        ComponentName aospDisplaySound = new ComponentName("com.android.tv.settings",
                "com.android.tv.settings.device.displaysound.DisplaySoundActivity");
        if (!isStub(context.getPackageManager().resolveActivity(new Intent().setComponent(aospDisplaySound), 0))) {
            return new Intent().setComponent(aospDisplaySound);
        }
        return intent(context, Settings.ACTION_SETTINGS);
    }

    /** Remotes & Accessories / Bluetooth settings across Google TV, AOSP TV, and standard Android. */
    static Intent bluetoothIntent(Context context) {
        Intent sliceIntent = new Intent("android.settings.SLICE_SETTINGS")
                .addCategory(Intent.CATEGORY_DEFAULT)
                .putExtra("slice_uri", "content://com.android.tv.settings.accessories.sliceprovider/general");
        if (resolveNonStub(context, sliceIntent) != null) return sliceIntent;

        Intent addAccessory = new Intent()
                .setClassName("com.android.tv.settings", "com.android.tv.settings.accessories.AddAccessoryActivity");
        if (!isStub(context.getPackageManager().resolveActivity(addAccessory, 0))) return addAccessory;

        Intent pairer = new Intent("com.google.android.tv.googletvremotepairer.action.BLUETOOTH_PAIRING");
        if (resolveNonStub(context, pairer) != null) return pairer;

        Intent bt = resolveNonStub(context, new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        if (bt != null) return bt;

        return intent(context, Settings.ACTION_SETTINGS);
    }

    /** System screensaver / Ambient mode settings on Google TV, AOSP TV, and Dream-capable devices. */
    static Intent screensaverIntent(Context context) {
        Intent ambient = resolveNonStub(context, new Intent("com.google.android.tv.settings.ambient"));
        if (ambient != null) return ambient;
        Intent dream = resolveNonStub(context, new Intent(Settings.ACTION_DREAM_SETTINGS));
        if (dream != null) return dream;
        return intent(context, Settings.ACTION_SETTINGS);
    }

    /** Wi-Fi / Network settings, avoiding missing ACTION_WIRELESS_SETTINGS on Android TV. */
    static Intent wifiIntent(Context context) {
        Intent wifi = resolveNonStub(context, new Intent(Settings.ACTION_WIFI_SETTINGS));
        if (wifi != null) return wifi;
        Intent wireless = resolveNonStub(context, new Intent(Settings.ACTION_WIRELESS_SETTINGS));
        if (wireless != null) return wireless;
        return intent(context, Settings.ACTION_SETTINGS);
    }

    /** VPN settings, landing inside Network & Internet when Android TV omits a standalone VPN screen. */
    static Intent vpnIntent(Context context) {
        Intent vpn = resolveNonStub(context, new Intent(Settings.ACTION_VPN_SETTINGS));
        if (vpn != null) return vpn;
        return wifiIntent(context);
    }
}
