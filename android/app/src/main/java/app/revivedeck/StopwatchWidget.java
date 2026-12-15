package app.revivedeck;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONObject;

/**
 * A stopwatch in the spirit of a phone's clock app: large tabular digits with hundredths, a thin ring that sweeps
 * once a minute, and two round buttons (reset, start/stop). Running time is measured on the uptime clock, so it never
 * jumps when the tablet's clock is corrected; it survives an app restart through the wall clock.
 */
final class StopwatchWidget extends Widgets.Widget {
    private final Face face;
    private final String key;
    private long kept;          // ms collected before the current run
    private long runWall;       // wall clock at the current start (0 = stopped), for restarts
    private long runUp;         // uptime at the current start

    StopwatchWidget(Widgets.Host h, JSONObject s) {
        super(h, s);
        key = "sw_" + s.optString("id");
        SharedPreferences p = prefs();
        kept = Math.max(0, p.getLong(key + "_kept", 0));
        runWall = p.getLong(key + "_wall", 0);
        if (runWall > 0) {
            // started before the app was (re)opened: carry on from the wall clock
            long since = Math.max(0, System.currentTimeMillis() - runWall);
            runUp = SystemClock.uptimeMillis() - since;
        }
        face = new Face();
        addView(face, fill());
    }

    private SharedPreferences prefs() {
        return c().getSharedPreferences("deck", android.content.Context.MODE_PRIVATE);
    }

    private boolean running() { return runWall > 0; }

    private long elapsed() { return kept + (running() ? SystemClock.uptimeMillis() - runUp : 0); }

    private void toggle() {
        if (running()) { kept = elapsed(); runWall = 0; }
        else { runWall = System.currentTimeMillis(); runUp = SystemClock.uptimeMillis(); }
        save();
    }

    private void reset() {
        kept = 0;
        if (running()) { runWall = System.currentTimeMillis(); runUp = SystemClock.uptimeMillis(); }
        save();
    }

    private void save() {
        prefs().edit().putLong(key + "_kept", kept).putLong(key + "_wall", runWall).apply();
        face.invalidate();
    }

    @Override void tick() { if (!running()) face.invalidate(); }

    /** "04:07,32", or "1:04:07" past an hour. */
    static String format(long ms) {
        long cs = ms / 10, s = ms / 1000, m = s / 60, hr = m / 60;
        if (hr > 0) return String.format(java.util.Locale.US, "%d:%02d:%02d", hr, m % 60, s % 60);
        return String.format(java.util.Locale.US, "%02d:%02d,%02d", m, s % 60, cs % 100);
    }

    private final class Face extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF ring = new RectF(), left = new RectF(), right = new RectF();
        private int down; // 1 reset, 2 start/stop

        Face() { super(StopwatchWidget.this.getContext()); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY();
            int hit = left.contains(x, y) ? 1 : right.contains(x, y) ? 2 : 0;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down = hit;
                    if (hit == 0) return false;
                    if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    // act on touch-down, like every button in the app
                    if (hit == 1) reset(); else toggle();
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    down = 0;
                    invalidate();
                    return true;
            }
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            long ms = elapsed();
            int accent = Ui.hue();
            boolean run = running();
            boolean wide = w > h * 1.7f;

            // buttons: two circles, reset (quiet) and start/stop (accent when idle, red-tinted while running)
            float b = Math.min(wide ? h * 0.62f : h * 0.30f, Ui.dp(64));
            float gap = Ui.dp(12);
            if (wide) {
                float cy = h / 2f;
                right.set(w - b, cy - b / 2, w, cy + b / 2);
                left.set(w - 2 * b - gap, cy - b / 2, w - b - gap, cy + b / 2);
            } else {
                float cy = h - b / 2;
                left.set(0, cy - b / 2, b, cy + b / 2);
                right.set(w - b, cy - b / 2, w, cy + b / 2);
            }

            // the time, with a ring sweeping once a minute behind it
            float areaR = wide ? left.left - gap : w;
            float areaB = wide ? h : left.top - Ui.dp(6);
            float cx = areaR / 2f, cy = areaB / 2f;
            float rr = Math.min(areaR, areaB) / 2f - Ui.dp(4);
            boolean showRing = !wide && rr > Ui.dp(40);
            if (showRing) {
                ring.set(cx - rr, cy - rr, cx + rr, cy + rr);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Ui.dp(4));
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setColor(Ui.alpha(accent, 0.16f));
                c.drawOval(ring, p);
                float sweep = (ms % 60000) / 60000f * 360f;
                if (ms > 0) {
                    p.setColor(accent);
                    c.drawArc(ring, -90, Math.max(2f, sweep), false, p);
                }
                p.setStyle(Paint.Style.FILL);
            }
            String t = format(ms);
            p.setTypeface(Ui.bold);
            p.setTextAlign(Paint.Align.CENTER);
            float maxW = showRing ? rr * 1.6f : areaR - Ui.dp(4);
            float size = Math.min(showRing ? rr * 0.42f : areaB * 0.5f, Ui.dp(64));
            p.setTextSize(size);
            float tw = p.measureText(t);
            if (tw > maxW) { size *= maxW / tw; p.setTextSize(size); }
            p.setColor(ink);
            c.drawText(t, cx, cy + size * 0.36f, p);
            p.setTypeface(Ui.regular);
            p.setTextSize(Math.max(Ui.dp(10), size * 0.26f));
            p.setColor(muted);
            String state = run ? "Çalışıyor" : ms > 0 ? "Duraklatıldı" : "Kronometre";
            if (showRing || areaB > size * 2.2f) c.drawText(state, cx, cy + size * 0.36f + p.getTextSize() + Ui.dp(8), p);

            // reset button
            p.setColor(Ui.alpha(ink, down == 1 ? 0.22f : 0.10f));
            c.drawOval(left, p);
            p.setTypeface(Ui.bold);
            p.setTextSize(Math.min(Ui.dp(13), b * 0.22f));
            p.setColor(ms > 0 ? ink : Ui.alpha(ink, 0.4f));
            c.drawText("Sıfırla", left.centerX(), left.centerY() + p.getTextSize() * 0.36f, p);

            // start / stop button
            int col = run ? 0xFFFF5D6C : accent;
            p.setColor(Ui.alpha(col, down == 2 ? 0.40f : 0.24f));
            c.drawOval(right, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, Ui.dp(1.2f)));
            p.setColor(Ui.alpha(col, 0.55f));
            c.drawOval(right, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.light ? Ui.mix(col, 0xFF000000, 0.25f) : Ui.mix(col, 0xFFFFFFFF, 0.25f));
            c.drawText(run ? "Durdur" : ms > 0 ? "Devam" : "Başlat", right.centerX(), right.centerY() + p.getTextSize() * 0.36f, p);

            if (run) postInvalidateDelayed(33); // hundredths move while running
        }
    }
}
