package app.shadowprotocol;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.location.LocationManager;
import android.net.wifi.WifiManager;
import android.nfc.NfcAdapter;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;

/**
 * Runs while blackout is engaged. Watches every radio; if one comes back on that we didn't
 * turn on, it buzzes and posts a BREACH alert, and (if auto-sever is on) kills it again.
 */
public class Sentinel extends Service {
    private static final String CH_STATUS = "blackout", CH_ALERT = "breach";
    private static final int NID_STATUS = 1, NID_ALERT = 2;

    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean[] last;
    private BroadcastReceiver rx;
    private ContentObserver obs;

    static void sync(Context c) {
        Intent i = new Intent(c, Sentinel.class);
        if (Radios.isDark(c)) c.startForegroundService(i); else c.stopService(i);
    }

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel s = new NotificationChannel(CH_STATUS, "Blackout status", NotificationManager.IMPORTANCE_LOW);
        s.setShowBadge(false);
        nm.createNotificationChannel(s);
        NotificationChannel a = new NotificationChannel(CH_ALERT, "Radio breach alerts", NotificationManager.IMPORTANCE_HIGH);
        a.enableVibration(true);
        nm.createNotificationChannel(a);

        last = Radios.state(this);
        rx = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { h.postDelayed(Sentinel.this::check, 400); }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        f.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
        f.addAction(LocationManager.MODE_CHANGED_ACTION);
        f.addAction(LocationManager.PROVIDERS_CHANGED_ACTION);
        f.addAction(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED);
        f.addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED);
        f.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(rx, f);
        obs = new ContentObserver(h) {
            @Override public void onChange(boolean self) { h.postDelayed(Sentinel.this::check, 400); }
        };
        getContentResolver().registerContentObserver(Settings.Global.getUriFor("wifi_scan_always_enabled"), false, obs);
        getContentResolver().registerContentObserver(Settings.Global.getUriFor("ble_scan_always_enabled"), false, obs);
        getContentResolver().registerContentObserver(Settings.Global.getUriFor("mobile_data"), false, obs);
        getContentResolver().registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.LOCATION_MODE), false, obs);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (!Radios.isDark(this)) { stopSelf(); return START_NOT_STICKY; }
        startForeground(NID_STATUS, status());
        Radios.sever(this);          // re-assert after boot / restart
        last = Radios.state(this);
        return START_STICKY;
    }

    private void check() {
        if (!Radios.isDark(this)) { stopSelf(); return; }
        boolean[] now = Radios.state(this);
        StringBuilder breached = new StringBuilder();
        for (int i = 0; i < now.length; i++) {
            if (now[i] && !last[i]) {
                if (breached.length() > 0) breached.append(", ");
                breached.append(Radios.LABELS[i]);
            }
        }
        last = now;
        if (breached.length() == 0) return;

        int n = Radios.prefs(this).getInt("breaches", 0) + 1;
        Radios.prefs(this).edit().putInt("breaches", n)
                .putString("last_breach", breached.toString())
                .putLong("last_breach_at", System.currentTimeMillis()).apply();

        boolean silent = Radios.silentBlackout(this);         // night or store: always sever, never buzz
        boolean auto = silent || Radios.autoSever(this);
        if (auto) {
            Radios.sever(this);
            h.postDelayed(() -> last = Radios.state(this), 1500);
        }
        if (Radios.alerts(this) && !silent) {
            Vibrator v = getSystemService(Vibrator.class);
            if (v != null) v.vibrate(VibrationEffect.createWaveform(new long[]{0, 120, 80, 120, 80, 400}, -1));
            PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification a = new Notification.Builder(this, CH_ALERT)
                    .setSmallIcon(R.drawable.ic_stat_shadow)
                    .setContentTitle("⚠ BREACH: " + breached)
                    .setContentText(auto ? "Reactivated without you · severed again" : "Reactivated without you · tap to review")
                    .setColor(0xFFFF2BD6)
                    .setAutoCancel(true)
                    .setContentIntent(open)
                    .build();
            getSystemService(NotificationManager.class).notify(NID_ALERT, a);
        }
        getSystemService(NotificationManager.class).notify(NID_STATUS, status());
    }

    private Notification status() {
        PendingIntent open = PendingIntent.getActivity(this, 1, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        int n = Radios.prefs(this).getInt("breaches", 0);
        return new Notification.Builder(this, CH_STATUS)
                .setSmallIcon(R.drawable.ic_stat_shadow)
                .setContentTitle("BLACKOUT ENGAGED")
                .setContentText(n == 0 ? "corp net severed" : "corp net severed · " + n + " breach" + (n == 1 ? "" : "es"))
                .setColor(0xFFFF2BD6)
                .setOngoing(true)
                .setContentIntent(open)
                .build();
    }

    @Override public void onDestroy() {
        super.onDestroy();
        h.removeCallbacksAndMessages(null);
        try { unregisterReceiver(rx); } catch (Exception ignored) {}
        try { getContentResolver().unregisterContentObserver(obs); } catch (Exception ignored) {}
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
