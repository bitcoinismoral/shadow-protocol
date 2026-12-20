package app.shadowprotocol;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.wifi.WifiManager;
import android.nfc.NfcAdapter;
import android.provider.Settings;

/** Reads and switches the watch's radios. Everything here is local; nothing is sent anywhere. */
@SuppressWarnings("deprecation")
final class Radios {
    // Index order used by the UI
    static final int BT = 0, WIFI = 1, GPS = 2, SCAN = 3, CELL = 4, NFC = 5;
    /** Wear OS globals: 1 = Wi-Fi mediator disabled; auto_wifi 1 = Wi-Fi turns on when phone is away. */
    static final String MEDIATOR_OFF = "cw_disable_wifimediator", AUTO_WIFI = "auto_wifi";
    static final String[] LABELS = {"BT", "WIFI", "GPS", "SCAN", "CELL", "NFC"};

    private Radios() {}

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("shadow", Context.MODE_PRIVATE);
    }

    static boolean isDark(Context c) { return prefs(c).getBoolean("dark", false); }
    static boolean alerts(Context c) { return prefs(c).getBoolean("alerts", true); }
    static boolean autoSever(Context c) { return prefs(c).getBoolean("auto", false); }
    /** Who started the current blackout: "manual" (GO DARK) or "night" (the schedule). */
    static String origin(Context c) { return prefs(c).getString("origin", "manual"); }
    static boolean nightBlackout(Context c) { return isDark(c) && "night".equals(origin(c)); }
    static boolean storeBlackout(Context c) { return isDark(c) && "store".equals(origin(c)); }
    /** Blackouts that should sever silently and not buzz: night and store. */
    static boolean silentBlackout(Context c) { return nightBlackout(c) || storeBlackout(c); }

    static boolean canWriteSecure(Context c) {
        return c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED;
    }

    // ---------- state ----------

    static boolean[] state(Context c) {
        boolean[] s = new boolean[6];
        s[BT] = bt(c);
        s[WIFI] = wifi(c);
        s[GPS] = location(c);
        s[SCAN] = scanning(c);
        s[CELL] = cell(c);
        s[NFC] = nfc(c);
        return s;
    }

    static boolean bt(Context c) {
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        return a != null && (a.isEnabled() || a.getState() == BluetoothAdapter.STATE_TURNING_ON);
    }

    static boolean wifi(Context c) {
        WifiManager w = c.getApplicationContext().getSystemService(WifiManager.class);
        if (w == null) return false;
        int st = w.getWifiState();
        return st == WifiManager.WIFI_STATE_ENABLED || st == WifiManager.WIFI_STATE_ENABLING;
    }

    static boolean location(Context c) {
        return Settings.Secure.getInt(c.getContentResolver(), Settings.Secure.LOCATION_MODE, 0) != 0;
    }

    static boolean scanning(Context c) {
        ContentResolver r = c.getContentResolver();
        return Settings.Global.getInt(r, "wifi_scan_always_enabled", 0) != 0
                || Settings.Global.getInt(r, "ble_scan_always_enabled", 0) != 0;
    }

    /** Cellular can't be switched by apps; we report whether it's allowed to carry data / not in airplane mode. */
    static boolean cell(Context c) {
        ContentResolver r = c.getContentResolver();
        boolean airplane = Settings.Global.getInt(r, Settings.Global.AIRPLANE_MODE_ON, 0) != 0;
        boolean data = Settings.Global.getInt(r, "mobile_data", 0) != 0;
        return !airplane && data;
    }

    static boolean nfc(Context c) {
        try {
            NfcAdapter n = NfcAdapter.getDefaultAdapter(c);
            return n != null && n.isEnabled();
        } catch (Exception e) {
            return false;
        }
    }

    // ---------- switching ----------

    /** Severs every radio we are allowed to touch. Remembers what was on so RECONNECT can restore it. */
    static void goDark(Context c) { goDark(c, "manual"); }

    static void goDark(Context c, String origin) {
        SharedPreferences.Editor e = prefs(c).edit();
        e.putString("origin", origin);
        if (!isDark(c)) {
            e.putBoolean("prev_bt", bt(c))
             .putBoolean("prev_wifi", wifi(c))
             .putInt("prev_loc", Settings.Secure.getInt(c.getContentResolver(), Settings.Secure.LOCATION_MODE, 0))
             .putInt("prev_mediator", Settings.Global.getInt(c.getContentResolver(), MEDIATOR_OFF, 0))
             .putInt("prev_auto_wifi", Settings.Global.getInt(c.getContentResolver(), AUTO_WIFI, 1));
        }
        e.putBoolean("dark", true).putLong("dark_since", System.currentTimeMillis()).putInt("breaches", 0).apply();
        sever(c);
    }

    /** Turns radios off again. Also used by auto-sever after a breach. */
    static void sever(Context c) {
        // Wear OS's "Wi-Fi mediator" turns Wi-Fi back on when the phone link drops. Switch it off first.
        if (canWriteSecure(c)) {
            try {
                Settings.Global.putInt(c.getContentResolver(), MEDIATOR_OFF, 1);
                Settings.Global.putInt(c.getContentResolver(), AUTO_WIFI, 0);
            } catch (Exception ignored) {}
        }
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a != null && a.isEnabled()) try { a.disable(); } catch (Exception ignored) {}
        WifiManager w = c.getApplicationContext().getSystemService(WifiManager.class);
        if (w != null && w.isWifiEnabled()) try { w.setWifiEnabled(false); } catch (Exception ignored) {}
        if (canWriteSecure(c)) {
            ContentResolver r = c.getContentResolver();
            try {
                Settings.Secure.putInt(r, Settings.Secure.LOCATION_MODE, 0);
                Settings.Global.putInt(r, "wifi_scan_always_enabled", 0);
                Settings.Global.putInt(r, "ble_scan_always_enabled", 0);
                Settings.Global.putInt(r, "mobile_data", 0);
            } catch (Exception ignored) {}
        }
    }

    /** RECONNECT: brings back whatever was on before blackout. Background scanning stays off. */
    static void restore(Context c) {
        SharedPreferences p = prefs(c);
        p.edit().putBoolean("dark", false).apply();
        if (canWriteSecure(c)) {
            try {
                Settings.Global.putInt(c.getContentResolver(), MEDIATOR_OFF, p.getInt("prev_mediator", 0));
                Settings.Global.putInt(c.getContentResolver(), AUTO_WIFI, p.getInt("prev_auto_wifi", 1));
            } catch (Exception ignored) {}
        }
        if (p.getBoolean("prev_bt", true)) {
            BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            if (a != null && !a.isEnabled()) try { a.enable(); } catch (Exception ignored) {}
        }
        if (p.getBoolean("prev_wifi", true)) {
            WifiManager w = c.getApplicationContext().getSystemService(WifiManager.class);
            if (w != null) try { w.setWifiEnabled(true); } catch (Exception ignored) {}
        }
        int loc = p.getInt("prev_loc", 0);
        if (loc != 0 && canWriteSecure(c)) {
            try { Settings.Secure.putInt(c.getContentResolver(), Settings.Secure.LOCATION_MODE, loc); } catch (Exception ignored) {}
        }
    }
}
