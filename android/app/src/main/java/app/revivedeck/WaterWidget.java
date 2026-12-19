package app.revivedeck;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * A water reminder: a drawn glass that fills as the day's glasses add up, its surface gently moving. Tap the glass
 * after a drink (+1); "Geri al" (or holding the glass) takes the last one back. Every so often during waking hours it asks for the next
 * glass: the glass glows, the tablet buzzes once and the card says "Su içme zamanı". The count starts over each day.
 */
final class WaterWidget extends Widgets.Widget {
    private static final int WATER_TOP = 0xFF7DD3FC, WATER_BOTTOM = 0xFF0A84FF;

    private final Face face;
    private final String key;
    private final int goal, everyMin, fromMin, toMin;
    private int count;
    private long lastAt;
    private long remindedFor; // the due time already announced (buzz once)

    WaterWidget(Widgets.Host h, JSONObject s) {
        super(h, s);
        key = "water_" + s.optString("id");
        goal = clamp(parse(opt("goal"), 8), 1, 30);
        everyMin = clamp(parse(opt("every"), 60), 10, 600);
        fromMin = minutes(opt("from"), 9 * 60);
        toMin = minutes(opt("to"), 22 * 60);
        SharedPreferences p = prefs();
        if (today().equals(p.getString(key + "_day", ""))) count = p.getInt(key + "_n", 0);
        lastAt = p.getLong(key + "_at", 0);
        face = new Face();
        addView(face, fill());
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
    private static int parse(String s, int d) { try { return Integer.parseInt(s.trim()); } catch (Exception e) { return d; } }
    private static int minutes(String hhmm, int d) {
        try { String[] p = hhmm.split(":"); return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]); } catch (Exception e) { return d; }
    }
    private static String today() { return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()); }

    private SharedPreferences prefs() { return c().getSharedPreferences("deck", android.content.Context.MODE_PRIVATE); }

    private void save() {
        prefs().edit().putString(key + "_day", today()).putInt(key + "_n", count).putLong(key + "_at", lastAt).apply();
        face.invalidate();
    }

    private void drink(int delta) {
        if (!today().equals(prefs().getString(key + "_day", ""))) count = 0;
        count = Math.max(0, count + delta);
        if (delta > 0) lastAt = System.currentTimeMillis();
        save();
    }

    /** When the next glass is due (wall clock ms), or 0 outside waking hours / with the goal reached. */
    private long nextDue() {
        if (count >= goal) return 0;
        Calendar now = Calendar.getInstance();
        int nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        if (nowMin < fromMin || nowMin >= toMin) return 0;
        Calendar start = (Calendar) now.clone();
        start.set(Calendar.HOUR_OF_DAY, fromMin / 60);
        start.set(Calendar.MINUTE, fromMin % 60);
        start.set(Calendar.SECOND, 0);
        long base = Math.max(lastAt, start.getTimeInMillis());
        return base + everyMin * 60000L;
    }

    private boolean due() { long d = nextDue(); return d > 0 && System.currentTimeMillis() >= d; }

    @Override void tick() {
        if (!today().equals(prefs().getString(key + "_day", "")) && count > 0) { count = 0; save(); }
        long d = nextDue();
        if (d > 0 && System.currentTimeMillis() >= d && remindedFor != d) {
            remindedFor = d;
            if (Ui.haptics) face.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        }
        face.invalidate();
    }

    private final class Face extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path glass = new Path(), water = new Path();
        private final RectF glassBox = new RectF(), undo = new RectF();
        private boolean longDone;
        private final Runnable longPress = new Runnable() {
            @Override public void run() {
                longDone = true;
                if (count > 0) drink(-1); // hold the glass: take the last glass back
                if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            }
        };

        Face() { super(WaterWidget.this.getContext()); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    longDone = false;
                    if (undo.contains(x, y) && count > 0) {
                        drink(-1);
                        if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                        longDone = true;
                    } else postDelayed(longPress, 650);
                    return true;
                case MotionEvent.ACTION_UP:
                    removeCallbacks(longPress);
                    if (!longDone) {
                        drink(+1);
                        Plop.play();
                        if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(longPress);
                    return true;
            }
            return true;
        }

        // the tumbler's shape: rim width gw at the top, 74 % of it at the base, gh tall
        private float cx, top, gw, gh;
        private float half(float y) { float f = Math.max(0, Math.min(1, (y - top) / gh)); return gw / 2f + (gw * 0.37f - gw / 2f) * f; }

        private void glassPath(Path out, float inset) {
            float bottom = top + gh - inset, t = top + inset, rr = gw * 0.10f;
            float topHalf = half(t) - inset, botHalf = gw * 0.37f - inset;
            out.reset();
            out.moveTo(cx - topHalf, t);
            out.lineTo(cx - botHalf, bottom - rr);
            out.quadTo(cx - botHalf + rr * 0.15f, bottom, cx - botHalf + rr, bottom);
            out.lineTo(cx + botHalf - rr, bottom);
            out.quadTo(cx + botHalf - rr * 0.15f, bottom, cx + botHalf, bottom - rr);
            out.lineTo(cx + topHalf, t);
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            long now = SystemClock.uptimeMillis();
            boolean isDue = due();
            boolean wide = w > h * 1.25f;

            // layout: the glass as large as its space allows, keeping its own proportions
            float textH = wide ? 0 : Math.min(Ui.dp(60), h * 0.30f);
            float areaW = wide ? w * 0.42f : w, areaH = h - textH - (wide ? 0 : Ui.dp(6));
            gh = Math.min(areaH, areaW * 0.9f / 0.72f);
            gw = gh * 0.72f;
            cx = wide ? areaW / 2f : w / 2f;
            // tall card: the glass and the texts as one group, centred top to bottom
            top = wide ? (areaH - gh) / 2f : Math.max(0, (h - (gh + Ui.dp(6) + textH)) / 2f);
            glassBox.set(cx - gw / 2f, top, cx + gw / 2f, top + gh);

            // the inside of the glass, faintly tinted; when a glass is due it glows softly in its own shape
            float in = Ui.dp(3);
            float pulse = isDue ? 0.5f + 0.5f * (float) Math.sin((now % 1600) / 1600f * Math.PI * 2) : 0;
            if (isDue) {
                glassPath(glass, 0);
                glass.close();
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeJoin(Paint.Join.ROUND);
                for (int i = 3; i >= 1; i--) {
                    p.setStrokeWidth(Ui.dp(2) + i * Ui.dp(3));
                    p.setColor(Ui.alpha(0xFF38BDF8, (0.05f + 0.07f * pulse) * (4 - i) / 3f));
                    c.drawPath(glass, p);
                }
                p.setStyle(Paint.Style.FILL);
            }
            glassPath(glass, in);
            glass.close();
            p.setColor(isDue ? Ui.alpha(0xFF38BDF8, 0.08f + 0.10f * pulse) : (Ui.light ? 0x100A84FF : 0x180A84FF));
            c.drawPath(glass, p);

            // the water: a polygon following the glass's walls, its surface gently moving
            float level = Math.min(1f, count / (float) goal);
            if (level > 0) {
                float bottom = top + gh - in;
                float surface = top + in + (gh - in * 2) * (1 - level * 0.92f);
                float t = (now % 3000) / 3000f * (float) Math.PI * 2;
                float amp = Math.max(Ui.dp(1.2f), gh * 0.014f);
                float sl = cx - (half(surface) - in), sr = cx + (half(surface) - in);
                float bh = gw * 0.37f - in, rr = gw * 0.10f;
                water.reset();
                int steps = 20;
                for (int i = 0; i <= steps; i++) {
                    float x = sl + (sr - sl) * i / steps;
                    float y = surface + (float) Math.sin(t + i * 0.6f) * amp * (i == 0 || i == steps ? 0.3f : 1f);
                    if (i == 0) water.moveTo(x, y); else water.lineTo(x, y);
                }
                water.lineTo(cx + bh, bottom - rr);
                water.quadTo(cx + bh - rr * 0.15f, bottom, cx + bh - rr, bottom);
                water.lineTo(cx - bh + rr, bottom);
                water.quadTo(cx - bh + rr * 0.15f, bottom, cx - bh, bottom - rr);
                water.close();
                p.setColor(0xFFFFFFFF);
                p.setShader(new LinearGradient(0, surface, 0, bottom, WATER_TOP, WATER_BOTTOM, Shader.TileMode.CLAMP));
                c.drawPath(water, p);
                p.setShader(null);
                // the bright line of the surface
                p.setColor(0x80FFFFFF);
                p.setStrokeWidth(Math.max(1, Ui.dp(1.2f)));
                for (int i = 0; i < steps; i++) {
                    float x0 = sl + (sr - sl) * i / steps, x1 = sl + (sr - sl) * (i + 1) / steps;
                    c.drawLine(x0, surface + (float) Math.sin(t + i * 0.6f) * amp, x1, surface + (float) Math.sin(t + (i + 1) * 0.6f) * amp, p);
                }
                // bubbles rising inside the water
                for (int i = 0; i < 6; i++) {
                    float ph = ((now / 40 + i * 37) % 100) / 100f;
                    float by = bottom - Ui.dp(6) - (bottom - surface - Ui.dp(8)) * ph;
                    if (by < surface + Ui.dp(4)) continue;
                    float bx = cx + (float) Math.sin(i * 1.7f) * (half(by) - in) * 0.5f;
                    p.setColor(0x60FFFFFF);
                    c.drawCircle(bx, by, Ui.dp(1.2f + (i % 3) * 0.7f), p);
                }
            }

            // the glass itself: a light edge, a thicker base and a reflection
            int edge = Ui.light ? Ui.alpha(0xFF3B4A5E, 0.55f) : 0x99FFFFFF;
            glassPath(glass, 0);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.5f, Ui.dp(2)));
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(edge);
            c.drawPath(glass, p);
            p.setStrokeWidth(Math.max(2f, Ui.dp(3.5f)));
            c.drawLine(cx - gw * 0.27f, top + gh - Ui.dp(1), cx + gw * 0.27f, top + gh - Ui.dp(1), p);
            p.setStrokeWidth(Math.max(1.5f, gw * 0.035f));
            p.setColor(Ui.light ? 0x80FFFFFF : 0x40FFFFFF);
            float ry0 = top + gh * 0.12f, ry1 = top + gh * 0.70f;
            c.drawLine(cx - half(ry0) + gw * 0.12f, ry0, cx - half(ry1) + gw * 0.10f, ry1, p);
            p.setStyle(Paint.Style.FILL);

            // texts: the count, and when the next glass is due
            float tx, ty, tw;
            if (wide) { tx = areaW + Ui.dp(12); tw = w - tx; ty = h / 2f - Ui.dp(10); }
            else { tx = w / 2f; tw = w; ty = top + gh + Ui.dp(6) + Math.min(Ui.dp(28), textH * 0.5f); }
            p.setTextAlign(wide ? Paint.Align.LEFT : Paint.Align.CENTER);
            p.setTypeface(Ui.bold);
            p.setTextSize(Math.min(Ui.dp(30), wide ? h * 0.24f : textH * 0.46f));
            p.setColor(ink);
            c.drawText(count + " / " + goal, tx, ty, p);
            p.setTypeface(Ui.regular);
            p.setTextSize(Math.min(Ui.dp(12.5f), wide ? h * 0.11f : textH * 0.22f));
            p.setColor(muted);
            String line;
            long next = nextDue();
            if (count >= goal) line = "Bugünkü hedef tamam";
            else if (isDue) line = "Su içme zamanı";
            else if (next > 0) line = "Sıradaki: " + new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(next));
            else line = "İçince bardağa dokun";
            if (isDue) { p.setColor(Ui.light ? 0xFF0A6ED1 : 0xFF7DD3FC); p.setTypeface(Ui.bold); }
            float lineY = ty + p.getTextSize() + Ui.dp(8);
            c.drawText(Ui.fit(p, line, tw - Ui.dp(4)), tx, lineY, p);

            // "Geri al": a quiet pill under the texts on a wide card, in the corner when there is room beside the glass
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(11.5f));
            String u = "Geri al";
            float uw = p.measureText(u) + Ui.dp(20), uh = Ui.dp(26);
            if (wide) undo.set(tx, lineY + Ui.dp(12), tx + uw, lineY + Ui.dp(12) + uh);
            else if ((w - gw) / 2f > uw + Ui.dp(4)) undo.set(w - uw, 0, w, uh);
            else undo.setEmpty();
            if (count > 0 && !undo.isEmpty() && undo.bottom <= h) {
                p.setColor(Ui.alpha(ink, 0.08f));
                c.drawRoundRect(undo, Ui.corner(uh / 2f), Ui.corner(uh / 2f), p);
                p.setColor(muted);
                p.setTextAlign(Paint.Align.CENTER);
                c.drawText(u, undo.centerX(), undo.centerY() + Ui.dp(4), p);
            } else undo.setEmpty();

            if (level > 0 || isDue) postInvalidateDelayed(60);
        }
    }

    /**
     * A water drop's "plop", made in code (no sound file): a short tone that sweeps up fast and dies away, like a
     * drop landing in water. Built once (~0.2 s, 18 KB of samples) and played from a static buffer on a worker
     * thread, so the tap never waits on the audio.
     */
    static final class Plop {
        private static android.media.AudioTrack track;
        private static final java.util.concurrent.Executor ONE = java.util.concurrent.Executors.newSingleThreadExecutor();

        static void play() {
            ONE.execute(new Runnable() {
                @Override public void run() {
                    try {
                        if (track == null) track = build();
                        track.stop();
                        track.reloadStaticData();
                        track.play();
                    } catch (Exception ignored) { } // no sound is better than a crash
                }
            });
        }

        private static android.media.AudioTrack build() {
            int rate = 22050, n = rate / 5;
            short[] pcm = new short[n];
            double phase = 0;
            for (int i = 0; i < n; i++) {
                double t = i / (double) rate;
                double f = 380 + 1500 * (1 - Math.exp(-t * 28));  // sweeps up quickly, then holds
                phase += 2 * Math.PI * f / rate;
                double env = Math.min(1, t * 400) * Math.exp(-t * 22); // a 2.5 ms rise, then dies away
                pcm[i] = (short) (Math.sin(phase) * env * 0.55 * Short.MAX_VALUE);
            }
            android.media.AudioTrack a = new android.media.AudioTrack(android.media.AudioManager.STREAM_MUSIC, rate,
                    android.media.AudioFormat.CHANNEL_OUT_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, n * 2,
                    android.media.AudioTrack.MODE_STATIC);
            a.write(pcm, 0, n);
            return a;
        }
    }
}
