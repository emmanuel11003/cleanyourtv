package com.gathin.tvhome;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Hardened pure-Java local Wi-Fi HTTP/1.1 server for the built-in wallpaper-sync module,
 * hosting PIN-authenticated session pairing, wallpaper uploads, and JSON settings backup/restore.
 */
final class WallpaperHttpServer {
    static final long INACTIVITY_TIMEOUT_MS = 5L * 60L * 1000L;
    static final long SESSION_TTL_MS = 30L * 60L * 1000L;
    static final int MAX_FAILED_ATTEMPTS = 5;
    static final long LOCKOUT_MS = 60L * 1000L;
    private static final int MAX_TRACKED_IPS = 64;
    private static final int MAX_SESSIONS = 16;
    private static final int SOCKET_TIMEOUT_MS = 15_000;
    private static final int MAX_METHOD_LINE_BYTES = 2048;
    private static final Pattern IPV4_HOST = Pattern.compile("^(\\d{1,3}\\.){3}\\d{1,3}(:\\d{1,5})?$");
    private static final Pattern LOCALHOST_HOST = Pattern.compile("^localhost(:\\d{1,5})?$");

    interface Handler {
        String statusJson();
        Result applyWallpaper(String target, byte[] imageBytes);
        Result clearWallpaper(String target);
        String exportBackupJson();
        Result importBackupJson(String json);
    }

    interface LongSupplier {
        long nowMs();
    }

    static final class Result {
        final boolean ok;
        final int httpCode;
        final String error;
        final String rawJsonBody;

        Result(boolean ok, int httpCode, String error) {
            this(ok, httpCode, error, null);
        }

        Result(boolean ok, int httpCode, String error, String rawJsonBody) {
            this.ok = ok;
            this.httpCode = httpCode;
            this.error = error;
            this.rawJsonBody = rawJsonBody;
        }

        static Result success() {
            return new Result(true, 200, null);
        }

        static Result pendingConfirmation() {
            return new Result(true, 202, null,
                    "{\"ok\":true,\"pendingConfirmation\":true,\"message\":\"Confirm restore on TV screen\"}");
        }

        static Result fail(int code, String error) {
            return new Result(false, code, error);
        }
    }

    private static final class Session {
        final String clientIp;
        final long expiresAtMs;

        Session(String clientIp, long expiresAtMs) {
            this.clientIp = clientIp;
            this.expiresAtMs = expiresAtMs;
        }
    }

    private static final class FailureWindow {
        int count;
        long lockedUntilMs;
    }

    private final Handler handler;
    private final Runnable onInactivityTimeout;
    private final LongSupplier clockMs;
    private final SecureRandom secureRandom = new SecureRandom();
    private final Object authLock = new Object();
    private final Map<String, Session> sessions = new HashMap<>();
    private final Map<String, FailureWindow> failuresByIp = new HashMap<>();

    private volatile String pin;
    private ServerSocket serverSocket;
    private ExecutorService pool;
    private ScheduledExecutorService watchdog;
    private volatile boolean running;
    private volatile long lastActivityMs;
    private int port;

    WallpaperHttpServer(Handler handler, String pin) {
        this(handler, pin, null, System::currentTimeMillis);
    }

    WallpaperHttpServer(Handler handler, String pin, Runnable onInactivityTimeout) {
        this(handler, pin, onInactivityTimeout, System::currentTimeMillis);
    }

    WallpaperHttpServer(Handler handler, String pin, Runnable onInactivityTimeout, LongSupplier clockMs) {
        this.handler = handler;
        this.pin = pin;
        this.onInactivityTimeout = onInactivityTimeout;
        this.clockMs = clockMs != null ? clockMs : System::currentTimeMillis;
        this.lastActivityMs = this.clockMs.nowMs();
    }

    void setPin(String pin) {
        synchronized (authLock) {
            this.pin = pin;
            sessions.clear();
            failuresByIp.clear();
        }
    }

    int getPort() {
        return port;
    }

    boolean isRunning() {
        return running;
    }

    long getLastActivityMs() {
        return lastActivityMs;
    }

    void touchActivity() {
        lastActivityMs = clockMs.nowMs();
    }

    synchronized int start(int preferredPort) throws IOException {
        if (running) return port;
        IOException last = null;
        for (int p = preferredPort; p < preferredPort + 10; p++) {
            try {
                ServerSocket ss = new ServerSocket();
                ss.setReuseAddress(true);
                ss.bind(new InetSocketAddress(p), 16);
                serverSocket = ss;
                port = p;
                break;
            } catch (IOException e) {
                last = e;
            }
        }
        if (serverSocket == null) {
            throw last != null ? last : new IOException("No free port");
        }
        running = true;
        touchActivity();
        ThreadPoolExecutor exec = new ThreadPoolExecutor(2, 4, 30L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(16), r -> {
            Thread t = new Thread(r, "tvhome-sync-io");
            t.setDaemon(true);
            return t;
        });
        exec.allowCoreThreadTimeOut(true);
        pool = exec;

        ScheduledExecutorService wd = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "tvhome-sync-watchdog");
            t.setDaemon(true);
            return t;
        });
        wd.scheduleAtFixedRate(this::checkIdleTimeout, 15L, 15L, TimeUnit.SECONDS);
        watchdog = wd;

        final ServerSocket ss = serverSocket;
        Thread acceptThread = new Thread(() -> {
            while (running && !ss.isClosed()) {
                try {
                    Socket client = ss.accept();
                    try {
                        exec.execute(() -> handleClient(client));
                    } catch (RuntimeException rejected) {
                        closeQuietly(client);
                    }
                } catch (IOException e) {
                    if (!running || ss.isClosed()) break;
                }
            }
        }, "tvhome-sync-accept");
        acceptThread.setDaemon(true);
        acceptThread.start();
        return port;
    }

    synchronized void stop() {
        running = false;
        synchronized (authLock) {
            sessions.clear();
            failuresByIp.clear();
        }
        if (watchdog != null) {
            watchdog.shutdownNow();
            watchdog = null;
        }
        if (serverSocket != null) {
            closeQuietly(serverSocket);
            serverSocket = null;
        }
        if (pool != null) {
            pool.shutdownNow();
            pool = null;
        }
    }

    void checkIdleTimeout() {
        if (!running) return;
        long elapsed = clockMs.nowMs() - lastActivityMs;
        if (elapsed >= INACTIVITY_TIMEOUT_MS) {
            stop();
            if (onInactivityTimeout != null) {
                onInactivityTimeout.run();
            }
        }
    }

    private void handleClient(Socket socket) {
        try (Socket s = socket) {
            InetAddress remote = s.getInetAddress();
            if (!isTrustedLocalAddress(remote)) {
                return;
            }
            String clientIp = remote.getHostAddress();
            s.setSoTimeout(SOCKET_TIMEOUT_MS);
            try (BufferedInputStream in = new BufferedInputStream(s.getInputStream());
                 OutputStream out = s.getOutputStream()) {
                String requestLine = readLine(in);
                if (requestLine == null || requestLine.isEmpty()) return;

                String[] parts = requestLine.split(" ");
                if (parts.length != 3 || !parts[2].startsWith("HTTP/1.")) {
                    writeJson(out, 400, "{\"ok\":false,\"error\":\"Malformed HTTP request\"}");
                    return;
                }
                String method = parts[0].toUpperCase(Locale.ROOT);
                String rawPath = parts[1];

                Map<String, String> headers = new HashMap<>();
                String line;
                int headerCount = 0;
                while ((line = readLine(in)) != null && !line.isEmpty()) {
                    if (++headerCount > 48) {
                        writeJson(out, 400, "{\"ok\":false,\"error\":\"Too many headers\"}");
                        return;
                    }
                    int colon = line.indexOf(':');
                    if (colon > 0) {
                        String key = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
                        if (!key.isEmpty()) {
                            headers.put(key, line.substring(colon + 1).trim());
                        }
                    }
                }

                dispatch(method, rawPath, headers, in, out, clientIp);
            }
        } catch (IOException | RuntimeException | OutOfMemoryError ignored) {
        }
    }

    void dispatch(String method, String rawPath, Map<String, String> headers, InputStream body, OutputStream out)
            throws IOException {
        dispatch(method, rawPath, headers, body, out, "127.0.0.1");
    }

    void dispatch(String method, String rawPath, Map<String, String> headers, InputStream body,
                  OutputStream out, String clientIp) throws IOException {
        if (rawPath == null || rawPath.isEmpty() || rawPath.length() > MAX_METHOD_LINE_BYTES || rawPath.contains("..")) {
            writeJson(out, 400, "{\"ok\":false,\"error\":\"Invalid path\"}");
            return;
        }
        if (!"GET".equals(method) && !"POST".equals(method)) {
            writeJson(out, 405, "{\"ok\":false,\"error\":\"Method not allowed\"}");
            return;
        }
        String hostHeader = headers.get("host");
        if (hostHeader == null || !isAllowedHostHeader(hostHeader, port)) {
            writeJson(out, 403, "{\"ok\":false,\"error\":\"Invalid Host header\"}");
            return;
        }
        if (!isAllowedCsrfHeaders(method, headers, hostHeader)) {
            writeJson(out, 403, "{\"ok\":false,\"error\":\"Cross-origin request blocked\"}");
            return;
        }
        String te = headers.get("transfer-encoding");
        if (te != null && !te.trim().isEmpty()) {
            writeJson(out, 411, "{\"ok\":false,\"error\":\"Chunked transfer not supported\"}");
            return;
        }

        String path = rawPath;
        String query = "";
        int qIdx = rawPath.indexOf('?');
        if (qIdx >= 0) {
            path = rawPath.substring(0, qIdx);
            query = rawPath.substring(qIdx + 1);
        }

        if ("GET".equals(method) && "/".equals(path)) {
            touchActivity();
            writeResponse(out, 200, "text/html; charset=utf-8", WebUi.HTML_BYTES, null);
            return;
        }
        if ("GET".equals(method) && "/api/status".equals(path)) {
            writeJson(out, 200, handler.statusJson());
            return;
        }
        if ("POST".equals(method) && "/api/pair".equals(path)) {
            if (!checkPinOnly(headers, out, clientIp)) return;
            touchActivity();
            String token = issueSessionToken(clientIp);
            writeJson(out, 200, "{\"ok\":true,\"token\":\"" + token + "\",\"ttlSeconds\":"
                    + (SESSION_TTL_MS / 1000L) + "}");
            return;
        }
        if ("GET".equals(method) && "/api/backup".equals(path)) {
            if (!checkAuth(headers, out, clientIp)) return;
            touchActivity();
            String backup = handler.exportBackupJson();
            if (backup == null) {
                writeJson(out, 500, "{\"ok\":false,\"error\":\"Export failed\"}");
            } else {
                writeResponse(out, 200, "application/json; charset=utf-8",
                        backup.getBytes(StandardCharsets.UTF_8), null);
            }
            return;
        }
        if ("POST".equals(method) && "/api/backup".equals(path)) {
            if (!checkAuth(headers, out, clientIp)) return;
            int contentLength = parseInt(headers.get("content-length"), -1);
            if (contentLength <= 0 || contentLength > SettingsBackup.MAX_BACKUP_BYTES) {
                writeJson(out, 413, "{\"ok\":false,\"error\":\"Invalid backup size\"}");
                return;
            }
            touchActivity();
            byte[] data = readBounded(body, contentLength, SettingsBackup.MAX_BACKUP_BYTES);
            Result r = handler.importBackupJson(new String(data, StandardCharsets.UTF_8));
            writeResult(out, r);
            return;
        }

        if ("POST".equals(method) && ("/api/wallpaper".equals(path) || "/api/clear".equals(path))) {
            if (!checkAuth(headers, out, clientIp)) return;
            String target = queryParam(query, "target");
            if (!"home".equals(target) && !"screensaver".equals(target) && !"both".equals(target)) {
                writeJson(out, 400, "{\"ok\":false,\"error\":\"Invalid target\"}");
                return;
            }
            touchActivity();
            if ("/api/clear".equals(path)) {
                writeResult(out, handler.clearWallpaper(target));
                return;
            }
            int contentLength = parseInt(headers.get("content-length"), -1);
            if (contentLength <= 0 || contentLength > WallpaperSyncService.MAX_BYTES) {
                writeJson(out, 413, "{\"ok\":false,\"error\":\"Image must be between 1 B and 15 MB\"}");
                return;
            }
            byte[] imageBytes = readBounded(body, contentLength, WallpaperSyncService.MAX_BYTES);
            writeResult(out, handler.applyWallpaper(target, imageBytes));
            return;
        }

        writeJson(out, 404, "{\"ok\":false,\"error\":\"Not found\"}");
    }

    private boolean checkPinOnly(Map<String, String> headers, OutputStream out, String clientIp) throws IOException {
        return checkCredentials(headers, out, clientIp, false);
    }

    private boolean checkAuth(Map<String, String> headers, OutputStream out, String clientIp) throws IOException {
        return checkCredentials(headers, out, clientIp, true);
    }

    private boolean checkCredentials(Map<String, String> headers, OutputStream out, String clientIp,
                                     boolean allowToken) throws IOException {
        long now = clockMs.nowMs();
        String ip = clientIp != null ? clientIp : "unknown";
        synchronized (authLock) {
            FailureWindow fw = failuresByIp.get(ip);
            if (fw != null && fw.lockedUntilMs > now) {
                long retrySec = Math.max(1L, (fw.lockedUntilMs - now + 999L) / 1000L);
                writeResponse(out, 429, "application/json; charset=utf-8",
                        ("{\"ok\":false,\"error\":\"Too many failed attempts. Wait " + retrySec + "s\"}")
                                .getBytes(StandardCharsets.UTF_8),
                        "Retry-After: " + retrySec + "\r\n");
                return false;
            }

            String expectedPin = pin;
            if (expectedPin == null || expectedPin.isEmpty()) {
                writeJson(out, 503, "{\"ok\":false,\"error\":\"Pairing unavailable\"}");
                return false;
            }
            String givenPin = headers.get("x-pin");
            boolean hasPin = givenPin != null && !givenPin.trim().isEmpty();

            if (allowToken) {
                String token = headers.get("x-session-token");
                if (token != null && !token.trim().isEmpty()) {
                    purgeExpiredSessionsLocked(now);
                    Session session = sessions.get(token.trim());
                    if (session != null && session.clientIp.equals(ip) && session.expiresAtMs > now) {
                        sessions.put(token.trim(), new Session(ip, now + SESSION_TTL_MS));
                        failuresByIp.remove(ip);
                        return true;
                    }
                    if (!hasPin) {
                        writeJson(out, 401, "{\"ok\":false,\"error\":\"Session expired. Please re-pair with PIN.\"}");
                        return false;
                    }
                }
            }

            byte[] a = expectedPin.getBytes(StandardCharsets.UTF_8);
            byte[] b = (givenPin == null ? "" : givenPin.trim()).getBytes(StandardCharsets.UTF_8);
            if (MessageDigest.isEqual(a, b)) {
                failuresByIp.remove(ip);
                return true;
            }
            if (fw == null) {
                if (failuresByIp.size() >= MAX_TRACKED_IPS) {
                    Iterator<String> it = failuresByIp.keySet().iterator();
                    if (it.hasNext()) {
                        it.next();
                        it.remove();
                    }
                }
                fw = new FailureWindow();
                failuresByIp.put(ip, fw);
            }
            fw.count++;
            if (fw.count >= MAX_FAILED_ATTEMPTS) {
                fw.lockedUntilMs = now + LOCKOUT_MS;
                fw.count = 0;
                writeResponse(out, 429, "application/json; charset=utf-8",
                        "{\"ok\":false,\"error\":\"Too many failed PIN attempts. Locked for 60s\"}"
                                .getBytes(StandardCharsets.UTF_8),
                        "Retry-After: 60\r\n");
                return false;
            }
            writeJson(out, 403, "{\"ok\":false,\"error\":\"Invalid pairing PIN\"}");
            return false;
        }
    }

    private String issueSessionToken(String clientIp) {
        byte[] raw = new byte[32];
        secureRandom.nextBytes(raw);
        StringBuilder sb = new StringBuilder(64);
        for (byte b : raw) {
            sb.append(String.format(Locale.ROOT, "%02x", b & 0xFF));
        }
        String token = sb.toString();
        long now = clockMs.nowMs();
        synchronized (authLock) {
            purgeExpiredSessionsLocked(now);
            if (sessions.size() >= MAX_SESSIONS) {
                Iterator<String> it = sessions.keySet().iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                }
            }
            sessions.put(token, new Session(clientIp != null ? clientIp : "unknown", now + SESSION_TTL_MS));
        }
        return token;
    }

    private void purgeExpiredSessionsLocked(long now) {
        Iterator<Map.Entry<String, Session>> it = sessions.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue().expiresAtMs <= now) {
                it.remove();
            }
        }
    }

    static boolean isTrustedLocalAddress(InetAddress addr) {
        return addr != null && (addr.isLoopbackAddress() || addr.isSiteLocalAddress() || addr.isLinkLocalAddress());
    }

    static boolean isAllowedHostHeader(String hostHeader, int activePort) {
        if (hostHeader == null) return false;
        String h = hostHeader.trim().toLowerCase(Locale.ROOT);
        if (h.isEmpty()) return false;
        if (IPV4_HOST.matcher(h).matches() || LOCALHOST_HOST.matcher(h).matches()) {
            int colon = h.indexOf(':');
            if (colon > 0 && activePort > 0) {
                int p = parseInt(h.substring(colon + 1), -1);
                return p == activePort;
            }
            return true;
        }
        return false;
    }

    static boolean isAllowedCsrfHeaders(String method, Map<String, String> headers, String hostHeader) {
        String fetchSite = headers.get("sec-fetch-site");
        if (fetchSite != null && "cross-site".equalsIgnoreCase(fetchSite.trim())) {
            return false;
        }
        if ("POST".equals(method)) {
            String origin = headers.get("origin");
            if (origin != null && !origin.trim().isEmpty()) {
                if ("null".equalsIgnoreCase(origin.trim())) return false;
                if (hostHeader != null && !origin.equalsIgnoreCase("http://" + hostHeader.trim())) {
                    return false;
                }
            }
        }
        return true;
    }

    static boolean isSupportedImageHeader(byte[] head, int len) {
        if (head == null || len < 4) return false;
        if ((head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xD8 && (head[2] & 0xFF) == 0xFF) return true;
        if (len >= 24 && (head[0] & 0xFF) == 0x89 && head[1] == 'P' && head[2] == 'N' && head[3] == 'G'
                && head[4] == 0x0D && head[5] == 0x0A && head[6] == 0x1A && head[7] == 0x0A
                && head[12] == 'I' && head[13] == 'H' && head[14] == 'D' && head[15] == 'R') {
            return true;
        }
        if (len >= 8 && len < 24 && (head[0] & 0xFF) == 0x89 && head[1] == 'P' && head[2] == 'N' && head[3] == 'G'
                && head[4] == 0x0D && head[5] == 0x0A && head[6] == 0x1A && head[7] == 0x0A) {
            return true;
        }
        return len >= 12 && head[0] == 'R' && head[1] == 'I' && head[2] == 'F' && head[3] == 'F'
                && head[8] == 'W' && head[9] == 'E' && head[10] == 'B' && head[11] == 'P';
    }

    private static byte[] readBounded(InputStream in, int contentLength, long maxBytes) throws IOException {
        if (contentLength <= 0 || contentLength > maxBytes) throw new IOException("Invalid content length");
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(65536, contentLength));
        byte[] chunk = new byte[Math.min(32768, contentLength)];
        int total = 0;
        while (total < contentLength) {
            int want = Math.min(chunk.length, contentLength - total);
            int n = in.read(chunk, 0, want);
            if (n < 0) throw new IOException("Unexpected EOF");
            out.write(chunk, 0, n);
            total += n;
        }
        return out.toByteArray();
    }

    static String formatErrorJson(String error) {
        String raw = error == null ? "Failed" : error;
        StringBuilder sb = new StringBuilder(raw.length() + 32);
        sb.append("{\"ok\":false,\"error\":\"");
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '"' || c == '\\') {
                sb.append('\\').append(c);
            } else if (c == '\n') {
                sb.append("\\n");
            } else if (c == '\r') {
                sb.append("\\r");
            } else if (c == '\t') {
                sb.append("\\t");
            } else if (c < 0x20) {
                sb.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
            } else {
                sb.append(c);
            }
        }
        sb.append("\"}");
        return sb.toString();
    }

    private static void writeResult(OutputStream out, Result r) throws IOException {
        if (r.rawJsonBody != null) {
            writeJson(out, r.httpCode, r.rawJsonBody);
        } else if (r.ok) {
            writeJson(out, r.httpCode, "{\"ok\":true}");
        } else {
            writeJson(out, r.httpCode, formatErrorJson(r.error));
        }
    }

    private static void writeJson(OutputStream out, int code, String json) throws IOException {
        writeResponse(out, code, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8), null);
    }

    private static void writeResponse(OutputStream out, int code, String contentType, byte[] body, String extraHeaders)
            throws IOException {
        String status = code == 200 ? "OK"
                : code == 202 ? "Accepted"
                : code == 401 ? "Unauthorized"
                : code == 403 ? "Forbidden"
                : code == 404 ? "Not Found"
                : code == 405 ? "Method Not Allowed"
                : code == 429 ? "Too Many Requests"
                : code == 503 ? "Service Unavailable"
                : "Error";
        StringBuilder sb = new StringBuilder(256);
        sb.append("HTTP/1.1 ").append(code).append(' ').append(status).append("\r\n")
                .append("Content-Type: ").append(contentType).append("\r\n")
                .append("Content-Length: ").append(body.length).append("\r\n")
                .append("Connection: close\r\n")
                .append("Cache-Control: no-store\r\n")
                .append("X-Content-Type-Options: nosniff\r\n")
                .append("X-Frame-Options: DENY\r\n")
                .append("Referrer-Policy: no-referrer\r\n");
        if (extraHeaders != null && !extraHeaders.isEmpty()) {
            sb.append(extraHeaders);
        }
        sb.append("\r\n");
        out.write(sb.toString().getBytes(StandardCharsets.US_ASCII));
        out.write(body);
        out.flush();
    }

    static String queryParam(String query, String key) {
        if (query == null || query.isEmpty()) return "";
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && key.equals(pair.substring(0, eq))) return pair.substring(eq + 1);
        }
        return "";
    }

    private static int parseInt(String s, int fallback) {
        if (s == null) return fallback;
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') break;
            if (b != '\r') buf.write(b);
            if (buf.size() > 8192) throw new IOException("Header line too long");
        }
        if (b == -1 && buf.size() == 0) return null;
        return new String(buf.toByteArray(), StandardCharsets.US_ASCII);
    }

    private static void closeQuietly(java.io.Closeable c) {
        if (c == null) return;
        try {
            c.close();
        } catch (IOException ignored) {
        }
    }
}
