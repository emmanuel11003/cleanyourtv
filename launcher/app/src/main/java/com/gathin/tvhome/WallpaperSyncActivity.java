package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Built-in TV-first Wi-Fi Wallpaper & Backup Sync screen.
 * Requires explicit user activation ("Start server"), displays an ephemeral 6-digit session PIN,
 * auto-shuts down after 5 minutes of inactivity, and prompts on TV before applying remote backups.
 */
public final class WallpaperSyncActivity extends Activity {
    private TextView statusBadge;
    private TextView urlText;
    private TextView pinText;
    private TextView homeStatus;
    private TextView ssStatus;
    private QrView qrView;
    private TextView toggleBtn;
    private boolean animateTransitions;
    private TvOsTheme.Palette palette = TvOsTheme.DARK_GLASS;

    private WallpaperSyncService service;
    private boolean bound;
    private boolean bindRequested;
    private AlertDialog confirmRestoreDialog;
    private long lastPromptTimestamp;

    private final ServiceConnection conn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            if (!bindRequested || isFinishing() || isDestroyed()) return;
            service = ((WallpaperSyncService.LocalBinder) binder).service();
            bound = true;
            refreshUi();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            bound = false;
            service = null;
        }
    };

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            refreshUi();
        }
    };

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Config cfg = Config.load(this);
        animateTransitions = cfg.animations && !cfg.reducedMotion;
        if (animateTransitions) {
            Motion.applyEnterTransition(this, true);
        } else {
            Motion.applyFadeTransition(this, cfg.animations);
        }
        getWindow().setFormat(android.graphics.PixelFormat.RGBA_8888);
        getWindow().setBackgroundDrawable(null);
        View root = buildLayout(cfg);
        setContentView(root);
    }

    @Override
    public void finish() {
        super.finish();
        if (animateTransitions) {
            Motion.applyExitTransition(this, true);
        } else {
            Motion.applyFadeTransition(this, Config.load(this).animations);
        }
    }

    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag")
    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(WallpaperSyncService.ACTION_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(stateReceiver, filter);
        }
        bindRequested = bindService(new Intent(this, WallpaperSyncService.class), conn, Context.BIND_AUTO_CREATE);
        refreshUi();
    }

    @Override
    protected void onStop() {
        super.onStop();
        dismissConfirmDialog();
        try {
            unregisterReceiver(stateReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        if (bindRequested) {
            try {
                unbindService(conn);
            } catch (IllegalArgumentException ignored) {
            }
            bindRequested = false;
        }
        bound = false;
        service = null;
    }

    private View buildLayout(Config cfg) {
        palette = TvOsTheme.resolve(this, cfg);
        AppleTvUi.invalidatePaletteCaches();
        float d = getResources().getDisplayMetrics().density;
        int padH = Math.round(64 * d);
        int padV = Math.round(36 * d);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackground(AppleTvUi.screenBgDrawable(palette));
        root.setPadding(padH, padV, padH, padV);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setClipChildren(false);
        root.setClipToPadding(false);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setClipChildren(false);
        left.setClipToPadding(false);
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.35f);
        leftLp.setMarginEnd(Math.round(36 * d));
        root.addView(left, leftLp);

        TextView title = new TextView(this);
        title.setText(R.string.wallpaper_sync_title);
        title.setTextColor(palette.textPrimary);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32f);
        left.addView(title);

        TextView sub = new TextView(this);
        sub.setText(R.string.wallpaper_sync_subtitle);
        sub.setTextColor(palette.textSecondary);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        sub.setPadding(0, Math.round(4 * d), 0, Math.round(16 * d));
        left.addView(sub);

        statusBadge = new TextView(this);
        statusBadge.setTextColor(palette.textSecondary);
        statusBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        statusBadge.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        statusBadge.setPadding(0, 0, 0, Math.round(8 * d));
        left.addView(statusBadge);

        urlText = new TextView(this);
        urlText.setTextColor(palette.accent);
        urlText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f);
        urlText.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL);
        urlText.setPadding(0, Math.round(4 * d), 0, Math.round(6 * d));
        left.addView(urlText);

        pinText = new TextView(this);
        pinText.setTextColor(palette.textPrimary);
        pinText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        pinText.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL);
        pinText.setPadding(0, 0, 0, Math.round(14 * d));
        left.addView(pinText);

        homeStatus = new TextView(this);
        homeStatus.setTextColor(palette.textSecondary);
        homeStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        left.addView(homeStatus);

        ssStatus = new TextView(this);
        ssStatus.setTextColor(palette.textSecondary);
        ssStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        ssStatus.setPadding(0, Math.round(4 * d), 0, Math.round(18 * d));
        left.addView(ssStatus);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setClipChildren(false);
        row1.setClipToPadding(false);
        left.addView(row1);

        toggleBtn = makeActionBtn(d, getString(R.string.sync_start), palette, v -> {
            if (service != null && service.isRunning()) {
                service.stopServer();
            } else {
                try {
                    startForegroundService(new Intent(this, WallpaperSyncService.class));
                } catch (Throwable ignored) {
                }
            }
            refreshUi();
        });
        row1.addView(toggleBtn, btnLp(d, 176, true));

        TextView pinBtn = makeActionBtn(d, getString(R.string.sync_new_pin), palette, v -> {
            if (service != null) {
                service.rotatePin();
                refreshUi();
            }
        });
        row1.addView(pinBtn, btnLp(d, 176, false));

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setClipChildren(false);
        row2.setClipToPadding(false);
        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2Lp.topMargin = Math.round(10 * d);
        left.addView(row2, r2Lp);

        row2.addView(makeActionBtn(d, getString(R.string.sync_clear_home), palette, v -> {
            WallpaperSyncService.directClear(this, "home");
            Toast.makeText(this, R.string.sync_cleared, Toast.LENGTH_SHORT).show();
            refreshUi();
        }), btnLp(d, 176, true));

        row2.addView(makeActionBtn(d, getString(R.string.sync_clear_ss), palette, v -> {
            WallpaperSyncService.directClear(this, "screensaver");
            Toast.makeText(this, R.string.sync_cleared, Toast.LENGTH_SHORT).show();
            refreshUi();
        }), btnLp(d, 176, false));

        int qrSide = Math.round(240 * d);
        qrView = new QrView(this);
        qrView.setBorderColor(palette.light ? palette.panelBorder : 0);
        LinearLayout.LayoutParams qrLp = new LinearLayout.LayoutParams(qrSide, qrSide);
        qrLp.gravity = Gravity.CENTER;
        root.addView(qrView, qrLp);

        toggleBtn.requestFocus();
        return root;
    }

    private TextView makeActionBtn(float d, String text, TvOsTheme.Palette palette, View.OnClickListener listener) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        b.setTypeface(AppleTvUi.sansMedium());
        b.setTextColor(AppleTvUi.rowTitleColors(palette));
        b.setBackground(AppleTvUi.actionButtonDrawable(this, palette));
        b.setGravity(Gravity.CENTER);
        b.setFocusable(true);
        b.setClickable(true);
        b.setPadding(Math.round(16 * d), Math.round(11 * d), Math.round(16 * d), Math.round(11 * d));
        b.setOnClickListener(listener);
        Motion.attachSmoothFocus(b, animateTransitions, Motion.ROW_FOCUS_SCALE);
        return b;
    }

    private static LinearLayout.LayoutParams btnLp(float d, int minWidthDp, boolean endMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                Math.round(minWidthDp * d), ViewGroup.LayoutParams.WRAP_CONTENT);
        if (endMargin) lp.setMarginEnd(Math.round(12 * d));
        return lp;
    }

    private void refreshUi() {
        boolean running = service != null && service.isRunning();
        int port = service != null ? service.getPort() : 8765;
        String pin = running ? service.getPin() : "—";
        String ip = NetworkAddress.localIpv4(this);

        if (running && ip != null) {
            String url = "http://" + ip + ":" + port;
            statusBadge.setText(R.string.sync_running);
            statusBadge.setTextColor(palette.statusOk);
            urlText.setText(url);
            qrView.setText(url);
            qrView.setVisibility(View.VISIBLE);
        } else if (running) {
            statusBadge.setText(R.string.sync_no_network);
            statusBadge.setTextColor(palette.statusErr);
            urlText.setText("http://<tv-ip>:" + port);
            qrView.setVisibility(View.INVISIBLE);
        } else {
            String err = service != null ? service.getLastError() : null;
            statusBadge.setText(err != null ? err : getString(R.string.sync_press_start));
            statusBadge.setTextColor(err != null ? palette.statusErr : palette.textSecondary);
            urlText.setText("—");
            qrView.setVisibility(View.INVISIBLE);
        }

        pinText.setText(getString(R.string.sync_pin_fmt, pin));
        toggleBtn.setText(running ? R.string.sync_stop : R.string.sync_start);

        boolean[] st = WallpaperSyncService.directStatus(this);
        homeStatus.setText(getString(R.string.sync_home_status,
                getString(st[0] ? R.string.sync_custom : R.string.wallpaper_theme_default)));
        ssStatus.setText(getString(R.string.sync_ss_status,
                getString(st[1] ? R.string.sync_custom : R.string.sync_follows_home)));

        maybeShowPendingRestorePrompt();
    }

    private void maybeShowPendingRestorePrompt() {
        if (service == null || isFinishing() || isDestroyed()) return;
        WallpaperSyncService.PendingRestore pending = service.getPendingRestore();
        if (pending == null) {
            dismissConfirmDialog();
            return;
        }
        if (confirmRestoreDialog != null && confirmRestoreDialog.isShowing()
                && lastPromptTimestamp == pending.receivedAtMs) {
            return;
        }
        dismissConfirmDialog();
        lastPromptTimestamp = pending.receivedAtMs;
        confirmRestoreDialog = new AlertDialog.Builder(this)
                .setTitle(R.string.sync_restore_confirm_title)
                .setMessage(getString(R.string.sync_restore_confirm_msg, pending.settingCount, pending.orderCount))
                .setCancelable(true)
                .setPositiveButton(R.string.sync_restore_accept, (d, w) -> {
                    if (service == null) return;
                    SettingsBackup.Summary s = service.confirmPendingRestore();
                    Toast.makeText(this, s.ok ? getString(R.string.sync_restore_confirmed)
                            : getString(R.string.backup_failed, s.error), Toast.LENGTH_LONG).show();
                    refreshUi();
                })
                .setNegativeButton(R.string.sync_restore_decline, (d, w) -> {
                    if (service != null) service.declinePendingRestore();
                    Toast.makeText(this, R.string.sync_restore_declined, Toast.LENGTH_SHORT).show();
                    refreshUi();
                })
                .setOnCancelListener(d -> {
                    if (service != null) service.declinePendingRestore();
                })
                .show();
    }

    private void dismissConfirmDialog() {
        if (confirmRestoreDialog != null && confirmRestoreDialog.isShowing()) {
            try {
                confirmRestoreDialog.dismiss();
            } catch (IllegalArgumentException ignored) {
            }
        }
        confirmRestoreDialog = null;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        super.onBackPressed();
    }
}
