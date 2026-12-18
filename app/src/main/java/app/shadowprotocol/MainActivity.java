package app.shadowprotocol;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;

public class MainActivity extends Activity implements ShadowView.Listener {
    private ShadowView view;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable poll = new Runnable() {
        @Override public void run() { refresh(); h.postDelayed(this, 1000); }
    };

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        view = new ShadowView(this);
        view.setListener(this);
        setContentView(view);
        if (Radios.isDark(this)) view.setMode(ShadowView.Mode.DARK);
    }

    @Override protected void onResume() {
        super.onResume();
        if (Radios.isDark(this) && view.mode == ShadowView.Mode.IDLE) view.setMode(ShadowView.Mode.DARK);
        if (!Radios.isDark(this) && view.mode == ShadowView.Mode.DARK) view.setMode(ShadowView.Mode.IDLE);
        h.post(poll);
    }

    @Override protected void onPause() {
        super.onPause();
        h.removeCallbacks(poll);
    }

    private void refresh() {
        SharedPreferences p = Radios.prefs(this);
        view.radios = Radios.state(this);
        view.alerts = Radios.alerts(this);
        view.auto = Radios.autoSever(this);
        view.granted = Radios.canWriteSecure(this);
        view.breaches = p.getInt("breaches", 0);
        view.lastBreach = p.getString("last_breach", "");
    }

    @Override public void onMain() {
        Vibrator v = getSystemService(Vibrator.class);
        if (!Radios.isDark(this)) {
            if (v != null) v.vibrate(VibrationEffect.createWaveform(new long[]{0, 40, 60, 40, 60, 220}, -1));
            Radios.goDark(this);
            Sentinel.sync(this);
            view.setMode(ShadowView.Mode.COLLAPSE);
        } else {
            if (v != null) v.vibrate(VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE));
            Radios.restore(this);
            Sentinel.sync(this);
            view.setMode(ShadowView.Mode.EXPAND);
        }
        refresh();
    }

    @Override public void onToggleAlerts() {
        Radios.prefs(this).edit().putBoolean("alerts", !Radios.alerts(this)).apply();
        refresh();
    }

    @Override public void onToggleAuto() {
        Radios.prefs(this).edit().putBoolean("auto", !Radios.autoSever(this)).apply();
        refresh();
    }
}
