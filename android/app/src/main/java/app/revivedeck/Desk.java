package app.revivedeck;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import java.util.List;

/** Away from the desk: the night clock the tablet shows, and the "Sen Yokken" card when the user is back. */
final class Desk {
    private Desk() {}

    /**
     * Black screen, a big dim clock, the date and the temperature. Drawn once a second; every two minutes it moves a
     * few pixels along the screen care loop, so no pixel burns in.
     */
    static final class NightClock extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final long start = SystemClock.uptimeMillis();
        String temp = ""; // "12°" or ""
        /** "" (dim grey digits) or "bold" (big overlapping coloured digits, each in its own colour). */
        String face = "";
        /** The bold face's palette (see {@link #palette}). */
        String color = "red";
        /** The digits' size, 0.4–1 of the biggest that fits ("Rakam Boyutu"). */
        float size = 1f;

        NightClock(Context c) {
            super(c);
            setClickable(true); // a touch goes to the activity's dispatch (it closes this), not to the page under it
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            c.drawColor(0xFF000000);
            int step = (int) ((SystemClock.uptimeMillis() - start) / 120_000) % ScreenCare.LOOP.length;
            float dx = ScreenCare.LOOP[step][0] * Ui.dp(6), dy = ScreenCare.LOOP[step][1] * Ui.dp(6);
            java.util.Calendar now = java.util.Calendar.getInstance();
            String time = String.format(java.util.Locale.ROOT, "%02d:%02d", now.get(java.util.Calendar.HOUR_OF_DAY), now.get(java.util.Calendar.MINUTE));
            String date = new java.text.SimpleDateFormat("d MMMM EEEE", new java.util.Locale("tr")).format(now.getTime());
            if (temp.length() > 0) date += "  ·  " + temp;

            if ("bold".equals(face)) { bold(c, w, h, dx, dy, now, date, color, true, size); postInvalidateDelayed(1000 - System.currentTimeMillis() % 1000 + 20); return; }
            p.setTypeface(Ui.bold);
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(0xFF9AA0A8); // dim grey: readable in a dark room, gentle on the panel
            float size = Math.min(h * 0.34f, w * 0.30f) * this.size;
            p.setTextSize(size);
            float tw = p.measureText(time);
            if (tw > w * 0.8f) { size *= w * 0.8f / tw; p.setTextSize(size); }
            Paint.FontMetrics fm = p.getFontMetrics();
            float cy = h / 2 + dy - Ui.dp(14);
            c.drawText(time, w / 2 + dx, cy - (fm.ascent + fm.descent) / 2, p);
            p.setTypeface(Ui.regular);
            p.setColor(0xFF5E646C);
            p.setTextSize(Math.max(Ui.dp(16), size * 0.16f));
            c.drawText(date, w / 2 + dx, cy + size * 0.42f + p.getTextSize(), p);
            // the next frame just after the minute may have turned; seconds are not shown, so once a second is plenty
            postInvalidateDelayed(1000 - System.currentTimeMillis() % 1000 + 20);
        }
    }

    /** Two (or four) colours that take turns digit by digit. */
    static int[] palette(String name) {
        if ("blue".equals(name)) return new int[] {0xFF4AA3F0, 0xFF1F78D1};
        if ("mix".equals(name)) return new int[] {0xFF4AA3F0, 0xFFFF9F4A, 0xFF1F6FD1, 0xFFF27A1A};
        if ("green".equals(name)) return new int[] {0xFF4CD964, 0xFF2FB24A};
        if ("purple".equals(name)) return new int[] {0xFFB18CFF, 0xFF8A5CF5};
        if ("pink".equals(name)) return new int[] {0xFFFF7AB6, 0xFFE0559A};
        if ("yellow".equals(name)) return new int[] {0xFFFFD84A, 0xFFF2B705};
        if ("grey".equals(name)) return new int[] {0xFFB8BEC6, 0xFF8E959E};
        return new int[] {0xFFFF5A4E, 0xFFFF8A80};
    }

    /**
     * The bold night clock: four huge rounded digits that overlap a little, each in its own colour and slightly
     * see-through (where two meet, they blend), the colon as two pale dots over them, the date small underneath.
     */
    private static final Paint BP = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** k: the size, 1 = the biggest that fits (0.62 of the height in the night clock, more on a frameless widget). */
    static void bold(Canvas c, float w, float h, float dx, float dy, java.util.Calendar now, String date, String color, boolean h24, float k) {
        Paint p = BP;
        int[] pal = palette(color);
        int hr = now.get(h24 ? java.util.Calendar.HOUR_OF_DAY : java.util.Calendar.HOUR);
        if (!h24 && hr == 0) hr = 12;
        String digits = String.format(java.util.Locale.ROOT, "%02d%02d", hr, now.get(java.util.Calendar.MINUTE));
        p.setTypeface(Ui.bold);
        p.setTextAlign(Paint.Align.LEFT);
        p.setTextSize(100);
        float overlap = 0.8f; // each digit starts at 80 % of the one before it
        float total = 0;
        for (int i = 0; i < 4; i++) total += p.measureText(digits.substring(i, i + 1)) * (i < 3 ? overlap : 1f);
        android.graphics.Rect b = new android.graphics.Rect();
        p.getTextBounds("0", 0, 1, b);
        // k above 1 lets the digits grow taller (still within the width); below 1 shrinks the fitted size
        float size = Math.min(100 * w * 0.94f / total, 100 * h * 0.62f * Math.max(1f, k) / Math.max(1, b.height())) * Math.min(1f, k);
        p.setTextSize(size);
        p.getTextBounds("0", 0, 1, b);
        float capH = b.height(), width = total * size / 100;
        float x = (w - width) / 2 + dx, base = (h + capH) / 2 + dy - Ui.dp(10);
        float colonX = 0;
        for (int i = 0; i < 4; i++) {
            String d = digits.substring(i, i + 1);
            p.setColor(Ui.alpha(pal[i % pal.length], 0.88f));
            c.drawText(d, x, base, p);
            float adv = p.measureText(d);
            if (i == 1) colonX = x + adv * (overlap + (1 - overlap) / 2);
            x += adv * overlap;
        }
        // pale dots on the night clock's black; on a light widget card a dark grey reads instead
        p.setColor(date.length() == 0 && Ui.light ? 0xB0454B55 : 0xD0DADDE2);
        float r = size * 0.075f;
        c.drawCircle(colonX, base - capH * 0.70f, r, p);
        c.drawCircle(colonX, base - capH * 0.26f, r, p);
        if (date.length() == 0) return;
        p.setTypeface(Ui.regular);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(0xFF5E646C);
        p.setTextSize(Math.max(Ui.dp(16), size * 0.11f));
        c.drawText(date, w / 2 + dx, Math.min(h - Ui.dp(12), base + p.getTextSize() * 1.8f), p);
    }

    /** A short card at the top: what happened while the user was away. A tap, or eight seconds, closes it. */
    static final class Welcome extends View {
        private static final long SHOW_MS = 8000, FADE_MS = 300;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF card = new RectF();
        private final List<String> lines;
        private final Runnable close;
        private final long start = SystemClock.uptimeMillis();
        private final String title;
        /** Stays until tapped (the weekly summary) instead of fading after 8 seconds. */
        private final boolean hold;

        Welcome(Context c, String title, boolean hold, List<String> lines, Runnable close) {
            super(c);
            this.title = title;
            this.hold = hold;
            this.lines = lines;
            this.close = close;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (!card.contains(e.getX(), e.getY())) return false; // the page under it stays usable
            if (e.getAction() == MotionEvent.ACTION_UP) close.run();
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            long t = SystemClock.uptimeMillis() - start;
            if (!hold && t >= SHOW_MS) { close.run(); return; }
            float a = hold ? ConnectUi.ease(Math.min(1, t / (float) FADE_MS)) : Math.min(ConnectUi.ease(t / (float) FADE_MS), ConnectUi.ease((SHOW_MS - t) / (float) FADE_MS));
            float w = getWidth();
            int accent = Ui.hue();
            float lh = Ui.dp(26), cw = Math.min(w - Ui.dp(32), Ui.dp(440)), ch = Ui.dp(58) + lines.size() * lh;
            float top = Ui.dp(14) - (1 - a) * Ui.dp(16);
            card.set((w - cw) / 2, top, (w + cw) / 2, top + ch);
            int save = c.saveLayerAlpha(card.left - 1, card.top - 1, card.right + 1, card.bottom + 1, Math.round(a * 255), Canvas.ALL_SAVE_FLAG);
            ConnectUi.panel(c, p, card, Ui.flat() ? 0 : Ui.dp(20), accent);
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(17));
            p.setColor(Ui.TEXT);
            float x = card.left + Ui.dp(22), y = card.top + Ui.dp(34);
            c.drawText(title, x, y, p);
            p.setTypeface(Ui.regular);
            p.setTextSize(Ui.dp(15));
            for (String line : lines) {
                y += lh;
                p.setColor(accent);
                c.drawCircle(x + Ui.dp(4), y - Ui.dp(5), Ui.dp(3.5f), p);
                p.setColor(Ui.TEXT);
                c.drawText(line, x + Ui.dp(16), y, p);
            }
            // a thin bar that runs out with the time left
            p.setColor(Ui.alpha(accent, 0.7f));
            if (!hold) {
                float bw = (card.width() - Ui.dp(44)) * (1 - t / (float) SHOW_MS);
                c.drawRect(x, card.bottom - Ui.dp(10), x + bw, card.bottom - Ui.dp(8), p);
            }
            c.restoreToCount(save);
            if (!hold || t < FADE_MS) postInvalidateDelayed(33);
        }
    }
}
