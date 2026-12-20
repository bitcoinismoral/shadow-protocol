package app.shadowprotocol;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import java.util.Random;

/**
 * The whole UI, drawn by hand.
 *  IDLE     neon perspective grid scrolling toward you, GO DARK button, radio status ring
 *  COLLAPSE grid implodes into the centre with RGB-split glitch bands and static, SIGNAL LOST flickers in
 *  DARK     black, scanlines, BLACKOUT ENGAGED / CORP NET SEVERED, RECONNECT
 *  EXPAND   grid glitches back out of the centre
 */
public class ShadowView extends View {
    interface Listener { void onMain(); void onToggleAlerts(); void onToggleAuto(); void onToggleNight(); void onStore(); }

    enum Mode { IDLE, COLLAPSE, DARK, EXPAND }

    static final int CYAN = 0xFF00F0FF, MAGENTA = 0xFFFF2BD6, RED = 0xFFFF3355, GREEN = 0xFF39FF88, DIM = 0xFF3A3A48;
    private static final long COLLAPSE_MS = 1900, EXPAND_MS = 1000;

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random rnd = new Random();

    Mode mode = Mode.IDLE;
    private long modeStart;
    private Listener listener;

    boolean[] radios = new boolean[6];
    boolean alerts = true, auto = false, granted = true, night = true, nightDark = false, storeDark = false;
    long storeLeft = 0;
    int breaches;
    String lastBreach = "";

    public ShadowView(Context c) {
        super(c);
        line.setStyle(Paint.Style.STROKE);
        glow.setStyle(Paint.Style.STROKE);
        glow.setMaskFilter(new BlurMaskFilter(6f, BlurMaskFilter.Blur.NORMAL));
        text.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        text.setTextAlign(Paint.Align.CENTER);
        setLayerType(LAYER_TYPE_SOFTWARE, null);   // BlurMaskFilter needs software rendering
        setKeepScreenOn(true);
    }

    void setListener(Listener l) { listener = l; }

    void setMode(Mode m) {
        mode = m;
        modeStart = SystemClock.uptimeMillis();
        invalidate();
    }

    // ---------------------------------------------------------------- drawing

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f, r = Math.min(w, h) / 2f;
        long now = SystemClock.uptimeMillis();
        float t = (now - modeStart);
        c.drawColor(Color.BLACK);

        switch (mode) {
            case IDLE:
                drawGrid(c, cx, cy, r, 1f, 1f, now);
                drawIdleHud(c, cx, cy, r, now);
                postInvalidateOnAnimation();
                break;

            case COLLAPSE: {
                float p = Math.min(1f, t / COLLAPSE_MS);
                float s = 1f - ease(Math.min(1f, p / 0.75f));          // grid scale → 0 over first 75%
                float a = 1f - Math.min(1f, p / 0.8f);
                if (s > 0.01f) drawGlitchedGrid(c, cx, cy, r, s, a, now, 0.35f + p);
                drawStatic(c, w, h, 0.25f + 0.6f * p);
                if (p > 0.45f) drawSignalLost(c, cx, cy, r, p);
                if (p >= 1f) setMode(Mode.DARK); else postInvalidateOnAnimation();
                break;
            }

            case DARK:
                drawDark(c, w, h, cx, cy, r, now);
                postInvalidateDelayed(90);   // slow flicker, easy on the battery
                break;

            case EXPAND: {
                float p = Math.min(1f, t / EXPAND_MS);
                float s = ease(p);
                drawGlitchedGrid(c, cx, cy, r, s, s, now, 0.8f * (1f - p));
                drawStatic(c, w, h, 0.5f * (1f - p));
                if (p >= 1f) setMode(Mode.IDLE); else postInvalidateOnAnimation();
                break;
            }
        }
    }

    private static float ease(float x) { return x * x * (3 - 2 * x); }

    /** Synthwave floor + ceiling converging on a vanishing point, scrolling toward the viewer. */
    private void drawGrid(Canvas c, float cx, float cy, float r, float scale, float alpha, long now) {
        c.save();
        c.scale(scale, scale, cx, cy);
        int a = (int) (255 * alpha);
        float horizon = r * 0.10f;                    // gap above/below centre
        float span = r * 1.05f;
        float scroll = (now % 1600) / 1600f;          // 0..1 loop
        for (int side = -1; side <= 1; side += 2) {   // -1 ceiling, +1 floor
            int col = side > 0 ? CYAN : MAGENTA;
            // receding horizontal lines (perspective spacing)
            for (int i = 0; i < 9; i++) {
                float z = (i + scroll) / 9f;          // 0 far .. 1 near
                float y = cy + side * (horizon + (span - horizon) * z * z);
                float half = r * (0.15f + 1.1f * z);
                stroke(c, cx - half, y, cx + half, y, col, a * (0.25f + 0.75f * z), 1.5f + 1.5f * z);
            }
            // converging verticals
            for (int k = -6; k <= 6; k++) {
                float xFar = cx + k * r * 0.03f;
                float xNear = cx + k * r * 0.32f;
                stroke(c, xFar, cy + side * horizon, xNear, cy + side * span, col, a * 0.55f, 1.4f);
            }
        }
        c.restore();
    }

    private void stroke(Canvas c, float x0, float y0, float x1, float y1, int color, float alpha, float width) {
        int al = Math.max(0, Math.min(255, (int) alpha));
        glow.setColor(color); glow.setAlpha(al / 2); glow.setStrokeWidth(width * 4);
        c.drawLine(x0, y0, x1, y1, glow);
        line.setColor(color); line.setAlpha(al); line.setStrokeWidth(width);
        c.drawLine(x0, y0, x1, y1, line);
    }

    /** Grid with horizontal tear bands shifted sideways and an RGB-split ghost. */
    private void drawGlitchedGrid(Canvas c, float cx, float cy, float r, float s, float a, long now, float intensity) {
        float w = getWidth(), h = getHeight();
        // chromatic ghosts
        c.save(); c.translate(-6 * intensity, 0); drawGridTinted(c, cx, cy, r, s, a * 0.5f, now, RED); c.restore();
        c.save(); c.translate(6 * intensity, 0); drawGridTinted(c, cx, cy, r, s, a * 0.5f, now, CYAN); c.restore();
        drawGrid(c, cx, cy, r, s, a, now);
        // tear bands
        int bands = 2 + (int) (6 * intensity);
        for (int i = 0; i < bands; i++) {
            float y = rnd.nextFloat() * h, bh = 4 + rnd.nextFloat() * 22 * intensity;
            float dx = (rnd.nextFloat() - 0.5f) * 90 * intensity;
            c.save();
            c.clipRect(0, y, w, y + bh);
            c.drawColor(Color.BLACK);
            c.translate(dx, 0);
            drawGrid(c, cx, cy, r, s, Math.min(1f, a + 0.3f), now);
            c.restore();
        }
    }

    private void drawGridTinted(Canvas c, float cx, float cy, float r, float s, float a, long now, int tint) {
        c.save();
        c.scale(s, s, cx, cy);
        int al = (int) (255 * a);
        line.setColor(tint); line.setAlpha(al); line.setStrokeWidth(1.5f);
        float horizon = r * 0.10f, span = r * 1.05f;
        for (int side = -1; side <= 1; side += 2)
            for (int k = -6; k <= 6; k++)
                c.drawLine(cx + k * r * 0.03f, cy + side * horizon, cx + k * r * 0.32f, cy + side * span, line);
        c.restore();
    }

    private void drawStatic(Canvas c, float w, float h, float amount) {
        int n = (int) (220 * amount);
        for (int i = 0; i < n; i++) {
            fill.setColor(Color.WHITE);
            fill.setAlpha(20 + rnd.nextInt(90));
            float x = rnd.nextFloat() * w, y = rnd.nextFloat() * h;
            c.drawRect(x, y, x + 1 + rnd.nextInt(3), y + 1, fill);
        }
    }

    private void glitchText(Canvas c, String s, float x, float y, float size, int color, float jitter) {
        text.setTextSize(size);
        text.setMaskFilter(null);
        float j = jitter * (rnd.nextFloat() - 0.5f) * 8;
        text.setColor(RED); text.setAlpha(170); c.drawText(s, x - 3 + j, y, text);
        text.setColor(CYAN); text.setAlpha(170); c.drawText(s, x + 3 - j, y, text);
        text.setColor(color); text.setAlpha(255); c.drawText(s, x, y, text);
    }

    private void drawSignalLost(Canvas c, float cx, float cy, float r, float p) {
        if (rnd.nextFloat() < 0.18f) return;                 // flicker
        float k = Math.min(1f, (p - 0.45f) / 0.25f);
        fill.setColor(Color.BLACK); fill.setAlpha((int) (200 * k));
        c.drawRect(cx - r * 0.78f, cy - r * 0.16f, cx + r * 0.78f, cy + r * 0.14f, fill);
        line.setColor(RED); line.setAlpha((int) (255 * k)); line.setStrokeWidth(2);
        c.drawRect(cx - r * 0.78f, cy - r * 0.16f, cx + r * 0.78f, cy + r * 0.14f, line);
        glitchText(c, "SIGNAL LOST", cx, cy + r * 0.05f, r * 0.17f, Color.WHITE, 1f);
    }

    private void drawIdleHud(Canvas c, float cx, float cy, float r, long now) {
        // title
        text.setMaskFilter(null);
        text.setTextSize(r * 0.075f); text.setColor(CYAN); text.setAlpha(220);
        c.drawText("SHADOW PROTOCOL", cx, cy - r * 0.68f, text);
        text.setTextSize(r * 0.06f); text.setColor(granted ? DIM : RED); text.setAlpha(255);
        c.drawText(granted ? "// radios exposed" : "// GPS+SCAN need grant", cx, cy - r * 0.58f, text);

        // STORE pill (one-tap digital bubble for shops)
        float sw = r * 0.46f, sh = r * 0.11f, sy = cy - r * 0.45f;
        line.setColor(CYAN); line.setAlpha(255); line.setStrokeWidth(2);
        android.graphics.RectF pill = new android.graphics.RectF(cx - sw, sy - sh, cx + sw, sy + sh);
        c.drawRoundRect(pill, sh, sh, line);
        text.setTextSize(r * 0.07f); text.setColor(CYAN); text.setAlpha(255);
        c.drawText("STORE MODE", cx, sy + r * 0.025f, text);

        // button
        float br = r * 0.30f, pulse = 0.5f + 0.5f * (float) Math.sin(now / 300.0);
        fill.setColor(Color.BLACK); fill.setAlpha(235);
        c.drawCircle(cx, cy, br, fill);
        glow.setColor(MAGENTA); glow.setAlpha((int) (120 + 100 * pulse)); glow.setStrokeWidth(10);
        c.drawCircle(cx, cy, br, glow);
        line.setColor(MAGENTA); line.setAlpha(255); line.setStrokeWidth(3);
        c.drawCircle(cx, cy, br, line);
        text.setTextSize(r * 0.13f); text.setColor(Color.WHITE);
        c.drawText("GO", cx, cy - r * 0.01f, text);
        c.drawText("DARK", cx, cy + r * 0.13f, text);

        drawRadioRow(c, cx, cy + r * 0.50f, r, false);
        drawToggles(c, cx, cy + r * 0.72f, r);
    }

    private void drawRadioRow(Canvas c, float cx, float y, float r, boolean dark) {
        float gap = r * 0.27f;
        for (int i = 0; i < 6; i++) {
            int row = i / 3, col = i % 3;
            float x = cx + (col - 1) * gap, yy = y + row * r * 0.11f;
            boolean on = radios[i];
            int colr = on ? RED : (dark ? GREEN : DIM);
            fill.setColor(colr); fill.setAlpha(255);
            c.drawCircle(x - r * 0.10f, yy - r * 0.022f, r * 0.018f, fill);
            text.setTextSize(r * 0.055f); text.setColor(on ? Color.WHITE : 0xFF8A8A9A);
            text.setTextAlign(Paint.Align.LEFT);
            c.drawText(Radios.LABELS[i], x - r * 0.07f, yy, text);
            text.setTextAlign(Paint.Align.CENTER);
        }
    }

    private void drawToggles(Canvas c, float cx, float y, float r) {
        text.setTextSize(r * 0.052f);
        text.setColor(alerts ? CYAN : DIM);
        c.drawText("ALERTS " + (alerts ? "ON" : "OFF"), cx - r * 0.25f, y, text);
        text.setColor(auto ? MAGENTA : DIM);
        c.drawText("AUTO-SEVER " + (auto ? "ON" : "OFF"), cx + r * 0.27f, y, text);
        text.setColor(night ? CYAN : DIM);
        c.drawText("NIGHT 23-07 " + (night ? "ON" : "OFF"), cx, y + r * 0.10f, text);
    }

    private void drawDark(Canvas c, float w, float h, float cx, float cy, float r, long now) {
        // scanlines
        fill.setColor(0xFF101018);
        for (float y = 0; y < h; y += 4) c.drawRect(0, y, w, y + 1, fill);
        drawStatic(c, w, h, 0.05f);
        boolean twitch = rnd.nextFloat() < 0.07f;
        glitchText(c, "BLACKOUT", cx, cy - r * 0.40f, r * 0.17f, MAGENTA, twitch ? 2f : 0.2f);
        glitchText(c, "ENGAGED", cx, cy - r * 0.23f, r * 0.17f, MAGENTA, twitch ? 2f : 0.2f);
        text.setTextSize(r * 0.075f); text.setColor(CYAN); text.setAlpha(twitch ? 120 : 230);
        String sub = nightDark ? "night mode · until 07:00"
                : storeDark ? ("store bubble · " + (storeLeft >= 60 ? (storeLeft / 60) + "h " + (storeLeft % 60) + "m" : storeLeft + "m") + " left")
                : "corp net severed";
        c.drawText(sub, cx, cy - r * 0.08f, text);

        // reconnect button
        float br = r * 0.17f;
        line.setColor(DIM); line.setAlpha(255); line.setStrokeWidth(2);
        c.drawCircle(cx, cy + r * 0.13f, br, line);
        text.setTextSize(r * 0.06f); text.setColor(0xFF9A9AB0); text.setAlpha(255);
        c.drawText("RECON", cx, cy + r * 0.12f, text);
        c.drawText("NECT", cx, cy + r * 0.19f, text);

        drawRadioRow(c, cx, cy + r * 0.45f, r, true);
        if (breaches > 0) {
            text.setTextSize(r * 0.055f); text.setColor(RED);
            c.drawText(breaches + " BREACH" + (breaches == 1 ? "" : "ES") + " · " + lastBreach, cx, cy + r * 0.69f, text);
        }
        drawToggles(c, cx, cy + r * 0.80f, r);
    }

    // ---------------------------------------------------------------- input

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_UP || listener == null) return true;
        if (mode == Mode.COLLAPSE || mode == Mode.EXPAND) return true;
        float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(getWidth(), getHeight()) / 2f;
        float x = e.getX(), y = e.getY();
        float btnY = mode == Mode.DARK ? cy + r * 0.13f : cy;
        float btnR = mode == Mode.DARK ? r * 0.17f : r * 0.30f;
        float toggleY = mode == Mode.DARK ? cy + r * 0.80f : cy + r * 0.72f;
        if (mode == Mode.IDLE && Math.abs(y - (cy - r * 0.45f)) < r * 0.12f && Math.abs(x - cx) < r * 0.48f) {
            listener.onStore();
        } else if (Math.hypot(x - cx, y - btnY) < btnR * 1.25f) {
            listener.onMain();
        } else if (y > toggleY + r * 0.05f && y < toggleY + r * 0.17f) {
            listener.onToggleNight();
        } else if (Math.abs(y - toggleY) < r * 0.06f) {
            if (x < cx) listener.onToggleAlerts(); else listener.onToggleAuto();
        }
        return true;
    }
}
