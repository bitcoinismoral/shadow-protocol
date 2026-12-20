package app.shadowprotocol;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.util.Calendar;

/**
 * Night blackout: goes dark at 23:00 and reconnects at 07:00, every night.
 * The morning reconnect only undoes a blackout the schedule started; one you started
 * yourself with GO DARK stays until you tap RECONNECT. Overnight breaches are severed silently.
 */
public final class Night {
    static final int START_HOUR = 23, END_HOUR = 7;
    private static final String ACTION_START = "app.shadowprotocol.NIGHT_START";
    private static final String ACTION_END = "app.shadowprotocol.NIGHT_END";

    private Night() {}

    static boolean enabled(Context c) { return Radios.prefs(c).getBoolean("night", true); }

    static void setEnabled(Context c, boolean on) {
        Radios.prefs(c).edit().putBoolean("night", on).apply();
        schedule(c);
        if (!on && Radios.nightBlackout(c)) { Radios.restore(c); Sentinel.sync(c); }
    }

    static boolean inWindow(Calendar t) {
        int h = t.get(Calendar.HOUR_OF_DAY);
        return h >= START_HOUR || h < END_HOUR;
    }

    /** (Re)arms both alarms. Also catches up if the schedule is switched on (or the watch boots) mid-night. */
    static void schedule(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent start = pi(c, ACTION_START), end = pi(c, ACTION_END);
        am.cancel(start);
        am.cancel(end);
        if (!enabled(c)) return;
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next(START_HOUR), start);
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next(END_HOUR), end);
        if (inWindow(Calendar.getInstance()) && !Radios.isDark(c) && !Radios.prefs(c).getBoolean("night_skip", false)) {
            Radios.goDark(c, "night");
            Sentinel.sync(c);
        }
    }

    private static long next(int hour) {
        Calendar t = Calendar.getInstance();
        t.set(Calendar.HOUR_OF_DAY, hour);
        t.set(Calendar.MINUTE, 0);
        t.set(Calendar.SECOND, 0);
        t.set(Calendar.MILLISECOND, 0);
        if (t.getTimeInMillis() <= System.currentTimeMillis() + 1000) t.add(Calendar.DAY_OF_YEAR, 1);
        return t.getTimeInMillis();
    }

    private static PendingIntent pi(Context c, String action) {
        return PendingIntent.getBroadcast(c, action.hashCode(), new Intent(c, Receiver.class).setAction(action),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** RECONNECT pressed during the night: stay connected until tomorrow's 23:00. */
    static void userReconnected(Context c) {
        if (inWindow(Calendar.getInstance())) Radios.prefs(c).edit().putBoolean("night_skip", true).apply();
    }

    public static class Receiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (ACTION_START.equals(a)) {
                Radios.prefs(c).edit().putBoolean("night_skip", false).apply();
                if (enabled(c) && !Radios.isDark(c)) { Radios.goDark(c, "night"); Sentinel.sync(c); }
            } else if (ACTION_END.equals(a)) {
                Radios.prefs(c).edit().putBoolean("night_skip", false).apply();
                if (Radios.nightBlackout(c)) {
                    int n = Radios.prefs(c).getInt("breaches", 0);
                    Radios.restore(c);
                    Sentinel.sync(c);
                    if (n > 0) morningNote(c, n);
                }
            }
            schedule(c);
        }
    }

    private static void morningNote(Context c, int n) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("night", "Night report", NotificationManager.IMPORTANCE_LOW));
        nm.notify(3, new Notification.Builder(c, "night")
                .setSmallIcon(R.drawable.ic_stat_shadow)
                .setContentTitle("Night blackout ended")
                .setContentText(n + " radio" + (n == 1 ? "" : "s") + " tried to come back overnight · severed silently")
                .setAutoCancel(true)
                .build());
    }
}
