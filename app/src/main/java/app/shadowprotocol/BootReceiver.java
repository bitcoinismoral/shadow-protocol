package app.shadowprotocol;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Radios often come back on at boot: if blackout was engaged, re-sever and keep watching. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        Night.schedule(c);
        if (Radios.isDark(c)) Sentinel.sync(c);
    }
}
