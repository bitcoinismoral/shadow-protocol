package app.shadowprotocol;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Store mode: a one-tap "digital bubble" for shops. Goes dark immediately (Bluetooth, Wi-Fi,
 * location and background scanning off) so your own phone/watch stop advertising and probing,
 * which is how stores and their analytics vendors follow you aisle to aisle. Radios that try to
 * come back are severed silently, with no buzz while you shop.
 *
 * It restores on its own after DURATION_MS so you never leave the radios off all day; tap
 * RECONNECT to end it sooner. It does NOT transmit anything and does NOT jam the store's own
 * equipment (that is illegal and impossible on this hardware): it only silences your devices.
 */
public final class Store {
    static final long DURATION_MS = 2 * 60 * 60_000L;   // auto-restore after 2 hours
    private static final String ACTION_END = "app.shadowprotocol.STORE_END";

    private Store() {}

    static void start(Context c) {
        Radios.goDark(c, "store");
        Radios.prefs(c).edit().putLong("store_until", System.currentTimeMillis() + DURATION_MS).apply();
        AlarmManager am = c.getSystemService(AlarmManager.class);
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + DURATION_MS, pi(c));
        Sentinel.sync(c);
    }

    /** Ends store mode. If it's inside the night window, Night re-darks as night instead. */
    static void end(Context c) {
        c.getSystemService(AlarmManager.class).cancel(pi(c));
        Radios.prefs(c).edit().remove("store_until").apply();
        Radios.restore(c);
        Night.schedule(c);          // re-darks as night if we ended inside the night window
        Sentinel.sync(c);
    }

    /** Minutes left, or 0 if not in store mode. */
    static long minutesLeft(Context c) {
        long until = Radios.prefs(c).getLong("store_until", 0);
        long ms = until - System.currentTimeMillis();
        return ms > 0 ? (ms + 59_000) / 60_000 : 0;
    }

    private static PendingIntent pi(Context c) {
        return PendingIntent.getBroadcast(c, ACTION_END.hashCode(), new Intent(c, Receiver.class).setAction(ACTION_END),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    public static class Receiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            if (ACTION_END.equals(i.getAction()) && Radios.storeBlackout(c)) end(c);
        }
    }
}
