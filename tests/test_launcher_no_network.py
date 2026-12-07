"""Network policy & permission audit for CleanYourTV.

In CleanYourTV v8.x+, the launcher adds an opt-in, on-demand local Wi-Fi HTTP server
(`WallpaperHttpServer` + `WallpaperSyncService`) for phone-to-TV wallpaper transfer and JSON backup/restore
with zero outbound internet requests, plus explicit local TV UX grants (`BLUETOOTH_CONNECT`,
`KILL_BACKGROUND_PROCESSES` for API < 34, `PACKAGE_USAGE_STATS`, `REQUEST_DELETE_PACKAGES`,
`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`).

This suite still holds two strict security invariants:
1. Only the explicitly reviewed permissions in `SHIPPED` (and `android.permission.INTERNET` for the local
   LAN server) may appear in `launcher/app/src/main/AndroidManifest.xml`.
2. Outbound HTTP/client libraries (`HttpURLConnection`, `openConnection`, `okhttp3`, `retrofit2`, `volley`,
   `WebView`, `javax.net.ssl.`, `SocketChannel`) are forbidden everywhere in `launcher/`, and `java.net.` is
   restricted strictly to `WallpaperHttpServer.java` and `NetworkAddress.java`.
"""
import re
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
LAUNCHER = ROOT / "launcher" / "app" / "src" / "main"
MANIFEST = LAUNCHER / "AndroidManifest.xml"
SOURCES = LAUNCHER / "java"

ANDROID = "{http://schemas.android.com/apk/res/android}name"
PERMISSION_TAGS = ("uses-permission", "uses-permission-sdk-23")

INTERNET = "android.permission.INTERNET"
SHIPPED = {
    "android.permission.ACCESS_NETWORK_STATE",
    "android.permission.ACCESS_WIFI_STATE",
    "android.permission.INTERNET",
    "android.permission.FOREGROUND_SERVICE",
    "android.permission.FOREGROUND_SERVICE_DATA_SYNC",
    "android.permission.KILL_BACKGROUND_PROCESSES",
    "android.permission.ACCESS_FINE_LOCATION",
    "android.permission.WRITE_SECURE_SETTINGS",
    "android.permission.BLUETOOTH_CONNECT",
    "android.permission.REQUEST_DELETE_PACKAGES",
    "android.permission.PACKAGE_USAGE_STATS",
    "yandex.tv.permission.ACCESS_TV_SOURCE",
}

ALLOWED_JAVA_NET_FILES = {"WallpaperHttpServer.java", "NetworkAddress.java"}

NETWORK_CODE = (
    "java.net.",
    "HttpURLConnection",
    "openConnection",
    "okhttp3",
    "okhttp4",
    "retrofit2",
    "com.android.volley",
    "java.nio.channels.SocketChannel",
    "WebView",
    "javax.net.ssl.",
)
CAPABILITY = "NET_CAPABILITY_INTERNET"


def permissions_in(text):
    """The permissions a manifest's text declares, as `{name: tag}`, or raises ValueError on bad XML."""
    root = ET.fromstring(text)
    found = {}
    for element in root.iter():
        if element.tag in PERMISSION_TAGS:
            name = element.get(ANDROID)
            if name:
                found[name] = element.tag
    return found


def network_permissions(names):
    """The declared permissions that let the launcher open a connection on its own, or []."""
    return sorted(name for name in names
                  if name == INTERNET or name.rsplit(".", 1)[-1] == "INTERNET")


def unreviewed_permissions(names):
    """The declared permissions not in SHIPPED."""
    return sorted(set(names) - SHIPPED)


def network_calls(text, filename=None):
    """The forbidden network shapes in one Java file's text, allowing `java.net.` only in approved LAN server files."""
    body = text.replace(CAPABILITY, "")
    found = [shape for shape in NETWORK_CODE if shape in body]
    if filename in ALLOWED_JAVA_NET_FILES and "java.net." in found:
        found = [s for s in found if s != "java.net."]
    return found


def java_files(root=None):
    """Every Java source the launcher ships."""
    return sorted((root or SOURCES).rglob("*.java"))


class TreeTest(unittest.TestCase):
    def test_the_launcher_declares_no_network_permission(self):
        found = network_permissions(permissions_in(MANIFEST.read_text(encoding="utf-8")))
        self.assertEqual([INTERNET], found,
                         "launcher/app/src/main/AndroidManifest.xml must declare only standard INTERNET "
                         "(used solely for the on-demand local Wi-Fi server), got: %s" % ", ".join(found))

    def test_the_manifest_declares_only_the_permissions_it_ships(self):
        names = permissions_in(MANIFEST.read_text(encoding="utf-8"))
        self.assertGreaterEqual(len(names), 5, "no permission was read out of the manifest")
        added = unreviewed_permissions(names)
        self.assertEqual([], added,
                         "AndroidManifest.xml asks for %s, which is not reviewed in SHIPPED" % ", ".join(added))

    def test_no_java_source_opens_a_connection(self):
        files = java_files()
        self.assertGreaterEqual(len(files), 60, "the sweep read %d Java files" % len(files))
        bad = []
        for path in files:
            for shape in network_calls(path.read_text(encoding="utf-8"), filename=path.name):
                bad.append("%s: %s" % (path.relative_to(ROOT), shape))
        self.assertEqual([], bad, "a launcher source makes unapproved network calls:\n" + "\n".join(bad))


class TheManifestReader(unittest.TestCase):
    """permissions_in() and its filters over synthetic manifests."""

    HEAD = ('<?xml version="1.0" encoding="utf-8"?>\n'
            '<manifest xmlns:android="http://schemas.android.com/apk/res/android">\n')
    TAIL = "</manifest>\n"

    def manifest(self, *lines):
        return self.HEAD + "".join("    %s\n" % line for line in lines) + self.TAIL

    def test_an_internet_permission_is_reported(self):
        text = self.manifest('<uses-permission android:name="android.permission.INTERNET" />')
        self.assertEqual({"android.permission.INTERNET": "uses-permission"}, permissions_in(text))
        self.assertEqual(["android.permission.INTERNET"], network_permissions(permissions_in(text)))

    def test_the_sdk_23_tag_is_read_too(self):
        text = self.manifest('<uses-permission-sdk-23 android:name="android.permission.INTERNET" />')
        self.assertEqual(["android.permission.INTERNET"], network_permissions(permissions_in(text)))

    def test_a_vendors_copy_of_the_name_is_reported(self):
        text = self.manifest('<uses-permission android:name="com.example.permission.INTERNET" />')
        self.assertEqual(["com.example.permission.INTERNET"], network_permissions(permissions_in(text)))

    def test_a_permission_that_reports_on_the_network_is_not_one(self):
        text = self.manifest('<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />',
                             '<uses-permission android:name="android.permission.ACCESS_WIFI_STATE" />')
        self.assertEqual([], network_permissions(permissions_in(text)))

    def test_a_grant_the_launcher_does_not_ship_is_reported(self):
        text = self.manifest('<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />',
                             '<uses-permission android:name="android.permission.READ_CONTACTS" />')
        self.assertEqual(["android.permission.READ_CONTACTS"],
                         unreviewed_permissions(permissions_in(text)))

    def test_the_shipped_manifest_is_quiet(self):
        names = permissions_in(MANIFEST.read_text(encoding="utf-8"))
        self.assertEqual([INTERNET], network_permissions(names))
        self.assertEqual([], unreviewed_permissions(names))


class TheSweepOverTheSources(unittest.TestCase):
    """network_calls() over Java written here, so a connection cannot come back unnoticed."""

    def test_an_import_of_java_net_is_reported(self):
        self.assertEqual(["java.net."], network_calls("import java.net.URL;\nclass A {}\n"))

    def test_a_socket_library_is_reported(self):
        self.assertEqual(["okhttp3"], network_calls("import okhttp3.OkHttpClient;\n"))
        self.assertEqual(["WebView"], network_calls("  WebView view = new WebView(this);\n"))
        self.assertEqual(["WebView"], network_calls("import android.webkit.WebView;\n"))

    def test_the_capability_the_launcher_reads_is_not_a_connection(self):
        self.assertEqual([], network_calls(
            "if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue;\n"))
        self.assertEqual(["java.net."], network_calls(
            "if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue;\n"
            "new java.net.URL(\"http://example\");\n"))


if __name__ == "__main__":
    unittest.main()
