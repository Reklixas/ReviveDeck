package app.revivedeck;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Clock faces drawn in code: digital styles for the clock widget, dial styles for the analog clock. */
final class Faces {
    private Faces() {}

    /** Tall, bold, narrow digits (Android's condensed sans), the look of flip and bedside clocks. */
    static Typeface condensed() {
        try { return Typeface.create("sans-serif-condensed", Typeface.BOLD); } catch (Exception e) { return Ui.bold; }
    }

    /** The biggest text size at which {@code text} fits in w × h. */
    static float fit(Paint p, String text, float w, float h) {
        p.setTextSize(100);
        float tw = Math.max(1, p.measureText(text));
        Paint.FontMetrics f = p.getFontMetrics();
        float th = Math.max(1, -f.ascent * 0.92f); // digits are about as tall as the ascent
        return Math.min(100 * w / tw, 100 * h / th);
    }

    static void centred(Canvas c, Paint p, String t, float cx, float cy) {
        Paint.FontMetrics f = p.getFontMetrics();
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText(t, cx, cy - (f.ascent + f.descent) / 2, p);
    }

    // ================================================================== digital

    /**
     * "flip": two dark cards split across the middle, like a flip clock.
     * "standby": huge digits in the accent colour, the day and the temperature beside them.
     * "stack": hours above minutes, minutes in the accent colour (for tall widgets).
     * "lcd": a seven-segment bedside clock, the unlit segments faint, the week underneath.
     */
    static final class Digital extends View {
        final String style;
        boolean h24 = true, seconds;
        String temp = "";
        int ink = Ui.TEXT;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Digital(Context c, String style) {
            super(c);
            this.style = style;
            p.setTypeface(condensed());
        }

        @Override protected void onDraw(Canvas c) {
            Calendar t = Calendar.getInstance();
            int h = t.get(h24 ? Calendar.HOUR_OF_DAY : Calendar.HOUR);
            if (!h24 && h == 0) h = 12;
            String hh = h24 ? String.format(Locale.US, "%02d", h) : String.valueOf(h);
            String mm = String.format(Locale.US, "%02d", t.get(Calendar.MINUTE));
            float w = getWidth(), ht = getHeight();
            if ("flip".equals(style)) flip(c, w, ht, hh, mm, t);
            else if ("lcd".equals(style)) lcd(c, w, ht, t);
            else if ("stack".equals(style)) stack(c, w, ht, hh, mm);
            else if ("dash".equals(style)) dash(c, w, ht, hh, mm, t);
            else if ("neon".equals(style)) neon(c, w, ht, hh, mm, t);
            else if ("duo".equals(style)) duo(c, w, ht, hh, mm, t);
            else if ("pill".equals(style)) pill(c, w, ht, hh, mm, t);
            else if ("standby".equals(style)) standby(c, w, ht, hh, mm, t);
            else plain(c, w, ht, hh, mm, t);
        }

        private String day(String pattern) {
            return new SimpleDateFormat(pattern, Locale.getDefault()).format(new Date());
        }

        /** Visible height of {@code text} at the paint's current size (its ink, not the font's line box). */
        private final android.graphics.Rect tb = new android.graphics.Rect();
        private float inkH(Paint q, String text) {
            q.getTextBounds(text, 0, text.length(), tb);
            return Math.max(1, tb.height());
        }
        /** Distance from the top of {@code text}'s ink to its baseline at the paint's current size. */
        private float inkTop(Paint q, String text) {
            q.getTextBounds(text, 0, text.length(), tb);
            return -tb.top;
        }
        /** Biggest size at which the ink of {@code text} fits in w × h. */
        private float fitInk(Paint q, String text, float w, float h) {
            q.setTextSize(100);
            float tw = Math.max(1, q.measureText(text));
            return Math.min(100 * w / tw, 100 * h / inkH(q, text));
        }
        /** Draws {@code text} centred on cx with the top of its ink at y. */
        private void drawTop(Canvas c, Paint q, String text, float cx, float y) {
            q.setTextAlign(Paint.Align.CENTER);
            c.drawText(text, cx, y + inkTop(q, text), q);
        }

        /**
         * The time size for a face with the time over a smaller line: the digits fill about 62 % of the height
         * (70 % without the line) and at most 88 % of the width, and shrink if time, gap, extra and line together
         * would leave less than 5 % above and below. Returns {time size, line size}; leaves the paints at them.
         */
        private float[] sizes(Paint tp, String time, Paint lp, String line, float w, float h, float lineRatio, float extra, float scale) {
            boolean has = line != null && line.length() > 0;
            float s = fitInk(tp, time, w * 0.88f, h * (has ? 0.62f : 0.70f) * scale);
            float ls = 0;
            for (int i = 0; i < 2; i++) {
                tp.setTextSize(s);
                float total = inkH(tp, time) + extra * s;
                if (has) {
                    ls = Math.max(Ui.dp(9), s * lineRatio);
                    lp.setTextSize(100);
                    ls = Math.min(ls, 100 * w * 0.9f / Math.max(1, lp.measureText(line)));
                    lp.setTextSize(ls);
                    total += s * 0.14f + inkH(lp, line);
                }
                if (total <= h * 0.9f) break;
                s *= h * 0.9f / total;
            }
            tp.setTextSize(s);
            if (has) lp.setTextSize(ls);
            return new float[] {s, ls};
        }

        /** Top of a block of the given height centred in h. */
        private static float topOf(float h, float block) { return (h - block) / 2; }

        // plain: the user's alignment, size, seconds and date
        int gravity = android.view.Gravity.LEFT;
        float scale = 1f;
        boolean showDate = true;

        /** "": plain text, the time and the date under it (beside it on a wide, short card), aligned as chosen. */
        private void plain(Canvas c, float w, float h, String hh, String mm, Calendar t) {
            String time = hh + ":" + mm + (seconds ? String.format(Locale.US, ":%02d", t.get(Calendar.SECOND)) : "");
            String d = showDate ? cap(day("EEEE, d MMMM")) : "";
            p.setTypeface(Ui.bold);
            Paint s = new Paint(Paint.ANTI_ALIAS_FLAG);
            s.setTypeface(Ui.regular);
            s.setColor(Ui.alpha(ink, 0.62f));
            p.setColor(ink);
            boolean side = showDate && w > h * 4f;
            if (side) {
                // time on the left at 66 % of the height, the date in the rest of the width
                float size = fitInk(p, time, w * 0.58f, h * 0.66f * scale);
                p.setTextSize(size);
                float tw = p.measureText(time), gap = size * 0.3f;
                s.setTextSize(Math.max(Ui.dp(10), size * 0.3f));
                float room = w - tw - gap;
                if (s.measureText(d) > room) s.setTextSize(Math.max(Ui.dp(9), s.getTextSize() * room / Math.max(1, s.measureText(d))));
                float dw = Math.min(room, s.measureText(d)), x = alignX(w, tw + gap + dw);
                p.setTextAlign(Paint.Align.LEFT);
                s.setTextAlign(Paint.Align.LEFT);
                float th = inkH(p, time), y = topOf(h, th);
                c.drawText(time, x, y + inkTop(p, time), p);
                c.drawText(Ui.fit(s, d, room), x + tw + gap, y + th / 2 + inkH(s, d) / 2, s);
            } else {
                float[] z = sizes(p, time, s, d, w, h, 0.2f, 0, scale);
                float th = inkH(p, time), dh = d.length() > 0 ? inkH(s, d) : 0, gap = d.length() > 0 ? z[0] * 0.14f : 0;
                float y = topOf(h, th + gap + dh);
                p.setTextAlign(Paint.Align.LEFT);
                s.setTextAlign(Paint.Align.LEFT);
                c.drawText(time, alignX(w, p.measureText(time)), y + inkTop(p, time), p);
                if (dh > 0) c.drawText(d, alignX(w, s.measureText(d)), y + th + gap + inkTop(s, d), s);
            }
            p.setTypeface(condensed());
        }

        private float alignX(float w, float tw) {
            if (gravity == android.view.Gravity.RIGHT) return w - tw;
            if (gravity == android.view.Gravity.CENTER_HORIZONTAL) return (w - tw) / 2;
            return 0;
        }

        private static String cap(String s) { return s.length() > 0 ? Character.toUpperCase(s.charAt(0)) + s.substring(1) : s; }

        /** "dash": a car dashboard: thin wide digits, a hairline and the date in small spaced capitals. */
        private void dash(Canvas c, float w, float h, String hh, String mm, Calendar t) {
            String time = hh + ":" + mm;
            p.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
            Paint s = new Paint(Paint.ANTI_ALIAS_FLAG);
            s.setTypeface(Ui.regular);
            String d = spaced(day("EEE d MMM").toUpperCase(Locale.getDefault()).replace(".", "")) + (temp.isEmpty() ? "" : "   " + temp);
            // the hairline sits in the gap between time and date: it costs 0.1 of the time size
            float[] z = sizes(p, time, s, d, w, h, 0.17f, 0.1f, 1f);
            float th = inkH(p, time), dh = inkH(s, d), gap = z[0] * 0.12f;
            float y = topOf(h, th + gap * 2 + dh);
            p.setColor(ink);
            drawTop(c, p, time, w / 2, y);
            float lw = Math.min(w * 0.6f, p.measureText(time) * 0.8f), ly = y + th + gap;
            p.setStrokeWidth(Math.max(1, Ui.dp(1)));
            p.setColor(Ui.alpha(Ui.accent, 0.9f));
            c.drawLine(w / 2 - lw / 2, ly, w / 2 + lw / 2, ly, p);
            s.setColor(Ui.alpha(ink, 0.6f));
            drawTop(c, s, d, w / 2, ly + gap);
            p.setTypeface(condensed());
        }

        private String spaced(String s) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < s.length(); i++) { if (i > 0) b.append('\u2009'); b.append(s.charAt(i)); }
            return b.toString();
        }

        /** "neon": digits filled with a gradient of the accent colour, a soft glow behind them, the seconds as a bar. */
        private void neon(Canvas c, float w, float h, String hh, String mm, Calendar t) {
            String time = hh + ":" + mm;
            p.setTypeface(Ui.bold);
            Paint s = new Paint(Paint.ANTI_ALIAS_FLAG);
            s.setTypeface(Ui.regular);
            String d = cap(day("EEEE, d MMMM"));
            float[] z = sizes(p, time, s, d, w, h, 0.16f, 0.2f, 1f);
            float size = z[0], th = inkH(p, time), dh = inkH(s, d), gap = size * 0.1f, bh = Math.max(Ui.dp(3), size * 0.05f);
            float y = topOf(h, th + gap + bh + gap + dh);
            int a = Ui.accent, b = Ui.mix(a, 0xFFFFFFFF, 0.55f);
            p.setColor(0xFFFFFFFF);
            p.setShader(new LinearGradient(0, y, 0, y + th, b, a, Shader.TileMode.CLAMP));
            p.setShadowLayer(size * 0.18f, 0, 0, Ui.alpha(a, 0.55f));
            drawTop(c, p, time, w / 2, y);
            p.clearShadowLayer();
            p.setShader(null);
            // the minute's progress
            float bw = Math.min(w * 0.6f, p.measureText(time)), by = y + th + gap;
            r.set(w / 2 - bw / 2, by, w / 2 + bw / 2, by + bh);
            p.setColor(Ui.alpha(a, 0.18f));
            c.drawRoundRect(r, bh / 2, bh / 2, p);
            r.right = r.left + bw * (t.get(Calendar.SECOND) + 1) / 60f;
            p.setColor(a);
            c.drawRoundRect(r, bh / 2, bh / 2, p);
            s.setColor(Ui.alpha(ink, 0.65f));
            drawTop(c, s, d, w / 2, by + bh + gap);
            p.setTypeface(condensed());
        }

        /** "duo": the hour bold in the text colour, the minutes light in the accent colour; the day and date on the left. */
        private void duo(Canvas c, float w, float h, String hh, String mm, Calendar t) {
            boolean wide = w > h * 1.6f;
            p.setTypeface(Ui.bold);
            Paint thin = new Paint(p);
            thin.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
            Paint s = new Paint(Paint.ANTI_ALIAS_FLAG);
            s.setTypeface(Ui.bold);
            String dayName = cap(day("EEEE")), date = day("d MMMM");
            if (wide) {
                // the date column takes what its text needs (between 28 and 40 % of the width), the time the rest
                float ts = Math.max(Ui.dp(11), h * 0.17f);
                s.setTextSize(ts);
                // the date column (at most 36 % of the width) and the time are centred together as one group
                float need = Math.max(s.measureText(dayName), s.measureText(date));
                if (need > w * 0.36f) { ts *= w * 0.36f / need; s.setTextSize(ts); need = w * 0.36f; }
                float sep = ts * 1.2f, tw = w * 0.94f - need - sep;
                float size = Math.min(fitInk(p, hh + mm + " ", tw, h * 0.68f), fitInk(thin, hh + mm + " ", tw, h * 0.68f));
                p.setTextSize(size);
                thin.setTextSize(size);
                float hw = p.measureText(hh), mw = thin.measureText(mm), gap = size * 0.12f;
                float th = inkH(p, hh + mm), y = topOf(h, th);
                float left = (w - need - sep - hw - gap - mw) / 2;
                float x = left + need + sep;
                p.setTextAlign(Paint.Align.LEFT);
                thin.setTextAlign(Paint.Align.LEFT);
                p.setColor(ink);
                c.drawText(hh, x, y + inkTop(p, hh + mm), p);
                thin.setColor(Ui.accent);
                c.drawText(mm, x + hw + gap, y + inkTop(p, hh + mm), thin);
                // day over date, the pair centred on the middle
                s.setTextAlign(Paint.Align.LEFT);
                Paint s2 = new Paint(s);
                s2.setTypeface(Ui.regular);
                float h1 = inkH(s, dayName), h2 = inkH(s2, date), lg = ts * 0.35f, yy = topOf(h, h1 + lg + h2);
                s.setColor(Ui.accent);
                c.drawText(dayName, left, yy + inkTop(s, dayName), s);
                s2.setColor(Ui.alpha(ink, 0.7f));
                c.drawText(date, left, yy + h1 + lg + inkTop(s2, date), s2);
            } else {
                String d = dayName + ", " + date;
                s.setTypeface(Ui.regular);
                float[] z = sizes(p, hh + mm + " ", s, d, w, h, 0.2f, 0, 1f);
                thin.setTextSize(z[0]);
                float hw = p.measureText(hh), mw = thin.measureText(mm), gap = z[0] * 0.12f;
                float th = inkH(p, hh + mm), dh = inkH(s, d), lg = z[0] * 0.14f, y = topOf(h, th + lg + dh);
                float x = (w - hw - gap - mw) / 2;
                p.setTextAlign(Paint.Align.LEFT);
                thin.setTextAlign(Paint.Align.LEFT);
                p.setColor(ink);
                c.drawText(hh, x, y + inkTop(p, hh + mm), p);
                thin.setColor(Ui.accent);
                c.drawText(mm, x + hw + gap, y + inkTop(p, hh + mm), thin);
                s.setColor(Ui.alpha(ink, 0.7f));
                drawTop(c, s, d, w / 2, y + th + lg);
            }
            p.setTypeface(condensed());
        }

        /** "pill": the time inside a rounded capsule, with a thin bar for how much of the day has passed. */
        private void pill(Canvas c, float w, float h, String hh, String mm, Calendar t) {
            float bh = Math.max(Ui.dp(3), h * 0.03f), bg = Math.max(Ui.dp(6), h * 0.07f);
            // the capsule fills the card: up to 92 % of the width and, with the bar under it, 88 % of the height
            float ph = Math.min(h * 0.88f - bg - bh, w * 0.92f / 2.6f), pw = Math.min(w * 0.92f, ph * 2.6f);
            float top = topOf(h, ph + bg + bh);
            r.set((w - pw) / 2, top, (w + pw) / 2, top + ph);
            p.setColor(0xFFFFFFFF);
            int base = Ui.solid(Ui.PANEL2);
            p.setShader(new LinearGradient(0, r.top, 0, r.bottom, Ui.mix(base, Ui.accent, 0.22f), Ui.mix(base, Ui.accent, 0.08f), Shader.TileMode.CLAMP));
            c.drawRoundRect(r, ph / 2, ph / 2, p);
            p.setShader(null);
            String time = hh + ":" + mm;
            p.setTypeface(Ui.bold);
            p.setTextSize(fitInk(p, time, pw - ph * 0.9f, ph * 0.6f));
            p.setColor(ink);
            drawTop(c, p, time, r.centerX(), r.centerY() - inkH(p, time) / 2);
            float minutes = t.get(Calendar.HOUR_OF_DAY) * 60 + t.get(Calendar.MINUTE);
            float by = r.bottom + bg;
            RectF bar = new RectF(r.left + ph * 0.3f, by, r.right - ph * 0.3f, by + bh);
            p.setColor(Ui.alpha(Ui.accent, 0.2f));
            c.drawRoundRect(bar, bh / 2, bh / 2, p);
            bar.right = bar.left + bar.width() * minutes / 1440f;
            p.setColor(Ui.accent);
            c.drawRoundRect(bar, bh / 2, bh / 2, p);
            p.setTypeface(condensed());
        }

        /** The card colour chosen in the widget's settings (0 = the style's dark card). */
        int card;
        // the flip animation: per card, what was shown and when it changed
        private final String[] shown = new String[3], before = new String[3];
        private final long[] changed = new long[3];
        private static final long FLIP_MS = 520;

        private void flip(Canvas c, float w, float h, String hh, String mm, Calendar t) {
            String ss = String.format(Locale.US, "%02d", t.get(Calendar.SECOND));
            int n = seconds ? 3 : 2;
            float gap = Math.max(Ui.dp(8), w * 0.03f);
            // hours and minutes the same size; seconds a smaller card at the right, level with their bottom
            float small = 0.56f;
            float units = n == 3 ? 2 + small : 2;
            float cw = (w - gap * (n - 1)) / units, ch = Math.min(h, cw * 0.95f), top = (h - ch) / 2;
            int base = card != 0 ? card | 0xFF000000 : Ui.light ? Ui.grey(0xFF2A2C31) : Ui.grey(0xFF1C1D21);
            int digits = ink != Ui.TEXT ? ink : 0xFFF4F4F4;
            String[] parts = {hh, mm, ss};
            long now = android.os.SystemClock.uptimeMillis();
            boolean moving = false;
            float x = 0;
            for (int i = 0; i < n; i++) {
                float wi = i == 2 ? cw * small : cw, hi = i == 2 ? ch * small : ch;
                float ti = i == 2 ? top + ch - hi : top;
                if (shown[i] == null) shown[i] = parts[i];
                if (!parts[i].equals(shown[i])) { before[i] = shown[i]; shown[i] = parts[i]; changed[i] = now; }
                float k = before[i] == null ? 1f : Math.min(1f, (now - changed[i]) / (float) FLIP_MS);
                if (k >= 1f) before[i] = null; else moving = true;
                flipCard(c, x, ti, wi, hi, before[i], shown[i], k, base, digits);
                x += wi + gap;
            }
            if (!h24) {
                p.setTextSize(Math.max(Ui.dp(10), ch * 0.1f));
                p.setColor(Ui.alpha(digits, 0.8f));
                p.setTextAlign(Paint.Align.LEFT);
                c.drawText(t.get(Calendar.AM_PM) == Calendar.AM ? "AM" : "PM", Ui.dp(10), top + ch - ch * 0.08f, p);
            }
            if (moving) postInvalidateDelayed(16);
        }

        /**
         * One card. While it changes (k from 0 to 1) the old top half falls down to the middle and the new bottom
         * half falls open below it, darkening as it turns, as the flaps of a real flip clock.
         */
        private void flipCard(Canvas c, float left, float top, float cw, float ch, String old, String now, float k, int base, int digits) {
            float rad = Math.min(cw, ch) * 0.1f, mid = top + ch / 2;
            int topCol = Ui.mix(base, 0xFFFFFFFF, 0.06f);
            // the line across the middle: the card's own colour, much darker (only a black card gets a black line)
            int split = Ui.mix(base, 0xFF000000, 0.55f);
            p.setStyle(Paint.Style.FILL);
            p.setTextSize(fit(p, "00", cw * 0.82f, ch * 0.78f));
            if (old == null) {
                half(c, left, top, cw, ch, rad, now, true, 1f, topCol, digits, 0f);
                half(c, left, top, cw, ch, rad, now, false, 1f, base, digits, 0f);
            } else {
                float ease = k < 0.5f ? k * 2 : (k - 0.5f) * 2;
                ease = ease * ease * (3 - 2 * ease);
                // behind: the new top half above, the old bottom half below
                half(c, left, top, cw, ch, rad, now, true, 1f, topCol, digits, 0f);
                half(c, left, top, cw, ch, rad, k < 0.5f ? old : now, false, 1f, base, digits, 0f);
                if (k < 0.5f) half(c, left, top, cw, ch, rad, old, true, 1f - ease, topCol, digits, ease * 0.5f);
                else half(c, left, top, cw, ch, rad, now, false, ease, base, digits, (1f - ease) * 0.5f);
            }
            p.setColor(split);
            c.drawRect(left, mid - Ui.dp(1.5f), left + cw, mid + Ui.dp(1.5f), p);
            c.drawRect(left, mid - Ui.dp(5), left + Ui.dp(3), mid + Ui.dp(5), p);
            c.drawRect(left + cw - Ui.dp(3), mid - Ui.dp(5), left + cw, mid + Ui.dp(5), p);
        }

        /** The top or bottom half of a card showing {@code text}, squashed towards the middle by {@code scale}. */
        private void half(Canvas c, float left, float top, float cw, float ch, float rad, String text, boolean upper,
                          float scale, int col, int digits, float shade) {
            if (scale <= 0.01f) return;
            float mid = top + ch / 2;
            c.save();
            if (upper) c.clipRect(left, top, left + cw, mid); else c.clipRect(left, mid, left + cw, top + ch);
            c.scale(1f, scale, left + cw / 2, mid);
            r.set(left, top, left + cw, top + ch);
            p.setColor(col);
            c.drawRoundRect(r, Ui.corner(rad), Ui.corner(rad), p);
            p.setColor(digits);
            centred(c, p, text, left + cw / 2, mid);
            if (shade > 0) {
                p.setColor(Ui.alpha(0xFF000000, shade));
                c.drawRoundRect(r, Ui.corner(rad), Ui.corner(rad), p);
            }
            c.restore();
        }

        // ---- lcd: a seven-segment bedside clock with the unlit segments faintly visible

        private static final int[] SEGS = {0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F}; // gfedcba
        private final Path seg = new Path();
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        /** Its colour (0 = the style's colour). */
        int lcdColor;

        private void lcd(Canvas c, float w, float h, Calendar t) {
            int col = lcdColor != 0 ? lcdColor | 0xFF000000 : Ui.hue();
            // its own dark panel with a glow of the colour in the middle
            r.set(0, 0, w, h);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new android.graphics.RadialGradient(w / 2, h * 0.45f, Math.max(w, h) * 0.7f,
                    Ui.mix(0xFF000000, col, 0.16f), Ui.mix(0xFF000000, col, 0.03f), android.graphics.Shader.TileMode.CLAMP));
            c.drawRoundRect(r, Ui.corner(Ui.dp(18)), Ui.corner(Ui.dp(18)), p);
            p.setShader(null);

            int hour = t.get(h24 ? Calendar.HOUR_OF_DAY : Calendar.HOUR);
            if (!h24 && hour == 0) hour = 12;
            int min = t.get(Calendar.MINUTE), sec = t.get(Calendar.SECOND);
            boolean days = h > Ui.dp(96) && h > w * 0.28f;
            boolean ampm = !h24;
            float pad = Math.min(w, h) * 0.08f;
            float top = pad + (ampm && days ? h * 0.1f : 0), bottom = h - pad - (days ? h * 0.18f : 0);
            // four digits + colon (+ two small digits for the seconds)
            // in digit widths: 4 digits, 3 gaps of 0.42, the colon 0.5, the seconds 0.42 + 0.55 + 0.21 + 0.55
            float units = 4 + 3 * 0.42f + 0.5f + (seconds ? 1.73f : 0);
            float dh = bottom - top, dw = Math.min(dh * 0.52f, (w - 2 * pad) / units);
            dh = Math.min(dh, dw / 0.52f);
            float gap = dw * 0.42f, total = dw * units;
            float x = (w - total) / 2, y = top + (bottom - top - dh) / 2;
            int[] d = {hour / 10, hour % 10, min / 10, min % 10};
            for (int i = 0; i < 4; i++) {
                boolean blank = i == 0 && !h24 && d[0] == 0;
                digit(c, x, y, dw, dh, blank ? -1 : d[i], col);
                x += dw + gap;
                if (i == 1) {
                    // the colon blinks with the seconds
                    float cs = dw * 0.16f, cx = x - gap / 2 + dw * 0.17f;
                    p.setColor(sec % 2 == 0 ? col : Ui.alpha(col, 0.14f));
                    r.set(cx, y + dh * 0.28f, cx + cs, y + dh * 0.28f + cs);
                    c.drawRect(r, p);
                    r.set(cx - dh * 0.03f, y + dh * 0.66f, cx - dh * 0.03f + cs, y + dh * 0.66f + cs);
                    c.drawRect(r, p);
                    x += dw * 0.5f;
                }
            }
            if (seconds) {
                float sw = dw * 0.55f, sh = dh * 0.5f;
                digit(c, x, y + dh - sh, sw, sh, sec / 10, col);
                digit(c, x + sw + dw * 0.21f, y + dh - sh, sw, sh, sec % 10, col);
            }
            Paint.FontMetrics f;
            if (ampm) {
                p.setTypeface(condensed());
                p.setTextSize(Math.max(Ui.dp(10), dh * 0.16f));
                p.setColor(col);
                p.setTextAlign(Paint.Align.RIGHT);
                f = p.getFontMetrics();
                c.drawText(t.get(Calendar.AM_PM) == Calendar.AM ? "AM" : "PM", w - pad, top - (days ? h * 0.03f : -f.ascent), p);
            }
            if (days) {
                // the week, today lit
                String[] names = new java.text.DateFormatSymbols(Locale.getDefault()).getShortWeekdays();
                int today = t.get(Calendar.DAY_OF_WEEK);
                int[] order = {Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY};
                float row = h - pad - h * 0.09f, cell = (w - 2 * pad) / 7f;
                p.setTypeface(condensed());
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(Math.min(h * 0.09f, cell * 0.42f));
                for (int i = 0; i < 7; i++) {
                    String name = names[order[i]].replace(".", "").toUpperCase(Locale.getDefault());
                    if (name.length() > 3) name = name.substring(0, 3);
                    p.setColor(order[i] == today ? col : Ui.alpha(col, 0.18f));
                    centred(c, p, name, pad + cell * (i + 0.5f), row);
                }
                p.setTypeface(condensed());
            }
        }

        /** A seven-segment digit; -1 = all off. Unlit segments are drawn faintly, as on a real LCD. */
        private void digit(Canvas c, float x, float y, float w, float h, int value, int col) {
            int on = value < 0 ? 0 : SEGS[value];
            float t = w * 0.17f, half = h / 2, skew = w * 0.1f;
            // a: top, b: top right, c: bottom right, d: bottom, e: bottom left, f: top left, g: middle
            float[][] s = {
                {x + t * 0.6f, y, x + w - t * 0.6f, y, 0},
                {x + w, y + t * 0.6f, x + w, y + half - t * 0.35f, 1},
                {x + w, y + half + t * 0.35f, x + w, y + h - t * 0.6f, 1},
                {x + t * 0.6f, y + h, x + w - t * 0.6f, y + h, 0},
                {x, y + half + t * 0.35f, x, y + h - t * 0.6f, 1},
                {x, y + t * 0.6f, x, y + half - t * 0.35f, 1},
                {x + t * 0.6f, y + half, x + w - t * 0.6f, y + half, 0},
            };
            for (int i = 0; i < 7; i++) {
                boolean lit = (on & (1 << i)) != 0;
                float[] q = s[i];
                // slant: x moves right the higher it is
                float x1 = q[0] + skew * (1 - (q[1] - y) / h), x2 = q[2] + skew * (1 - (q[3] - y) / h);
                segment(x1, q[1], x2, q[3], t, q[4] == 1);
                if (lit) {
                    glow.setStyle(Paint.Style.STROKE);
                    glow.setStrokeWidth(t * 0.9f);
                    glow.setStrokeJoin(Paint.Join.ROUND);
                    glow.setColor(Ui.alpha(col, 0.16f));
                    c.drawPath(seg, glow);
                }
                p.setStyle(Paint.Style.FILL);
                p.setColor(lit ? col : Ui.alpha(col, 0.09f));
                c.drawPath(seg, p);
            }
        }

        /** A segment from (x1,y1) to (x2,y2) with pointed ends. */
        private void segment(float x1, float y1, float x2, float y2, float t, boolean vertical) {
            float h = t / 2;
            seg.reset();
            if (vertical) {
                float dx = (x2 - x1);
                seg.moveTo(x1, y1 - h * 0.2f);
                seg.lineTo(x1 + h, y1 + h * 0.8f);
                seg.lineTo(x2 + h, y2 - h * 0.8f);
                seg.lineTo(x2, y2 + h * 0.2f);
                seg.lineTo(x2 - h, y2 - h * 0.8f);
                seg.lineTo(x1 - h, y1 + h * 0.8f);
            } else {
                seg.moveTo(x1 - h * 0.2f, y1);
                seg.lineTo(x1 + h * 0.8f, y1 - h);
                seg.lineTo(x2 - h * 0.8f, y2 - h);
                seg.lineTo(x2 + h * 0.2f, y2);
                seg.lineTo(x2 - h * 0.8f, y2 + h);
                seg.lineTo(x1 + h * 0.8f, y1 + h);
            }
            seg.close();
        }

        private void standby(Canvas c, float w, float h, String hh, String mm, Calendar t) {
            String time = hh + ":" + mm;
            boolean side = w > h * 1.9f;
            String day = new SimpleDateFormat("EEE", Locale.getDefault()).format(new Date()).toUpperCase(Locale.getDefault()).replace(".", "");
            String num = String.valueOf(t.get(Calendar.DAY_OF_MONTH));
            Paint s = new Paint(Paint.ANTI_ALIAS_FLAG);
            s.setTypeface(Ui.bold);
            p.setTextAlign(Paint.Align.LEFT);
            s.setTextAlign(Paint.Align.LEFT);
            if (side) {
                // the time on the left (70 % of the height), the day and the temperature in a column beside it
                float size = fitInk(p, time, w * 0.68f, h * 0.70f);
                p.setTextSize(size);
                float tw = p.measureText(time), th = inkH(p, time), y = topOf(h, th);
                float ss = Math.max(Ui.dp(12), size * 0.24f);
                s.setTextSize(ss);
                float colW = Math.max(s.measureText(day + " " + num), s.measureText(temp));
                float gap = size * 0.18f, x0 = (w - tw - gap - colW) / 2;
                p.setColor(Ui.accent);
                c.drawText(time, x0, y + inkTop(p, time), p);
                float lh = inkH(s, day + num), lg = ss * 0.45f, lines = temp.length() > 0 ? 2 : 1;
                float yy = topOf(h, lh * lines + lg * (lines - 1)) + inkTop(s, day + num);
                float x = x0 + tw + gap;
                s.setColor(Ui.accent);
                c.drawText(day, x, yy, s);
                s.setColor(ink);
                c.drawText(" " + num, x + s.measureText(day), yy, s);
                if (temp.length() > 0) c.drawText(temp, x, yy + lh + lg, s);
            } else {
                String line = day + " " + num + (temp.length() > 0 ? "  " + temp : "");
                float[] z = sizes(p, time, s, line, w, h, 0.2f, 0, 1f);
                float th = inkH(p, time), lh = inkH(s, line), lg = z[0] * 0.14f, y = topOf(h, th + lg + lh);
                p.setColor(Ui.accent);
                c.drawText(time, (w - p.measureText(time)) / 2, y + inkTop(p, time), p);
                float x = (w - s.measureText(line)) / 2, yy = y + th + lg + inkTop(s, line);
                s.setColor(Ui.accent);
                c.drawText(day, x, yy, s);
                s.setColor(ink);
                c.drawText(line.substring(day.length()), x + s.measureText(day), yy, s);
            }
        }

        private void stack(Canvas c, float w, float h, String hh, String mm) {
            if (w > h * 2.2f) {
                // too short to stack: hours and minutes side by side, same colours
                float size = fitInk(p, hh + " " + mm, w * 0.88f, h * 0.70f);
                p.setTextSize(size);
                float hw = p.measureText(hh), sp = p.measureText(" "), mw = p.measureText(mm), ih = inkH(p, "00");
                float x = (w - hw - sp - mw) / 2, base = topOf(h, ih) + inkTop(p, "00");
                p.setTextAlign(Paint.Align.LEFT);
                p.setColor(ink);
                c.drawText(hh, x, base, p);
                p.setColor(Ui.accent);
                c.drawText(mm, x + hw + sp, base, p);
                return;
            }
            // two lines filling 86 % of the height together, the gap between them 6 %
            float lineH = h * 0.43f;
            p.setTextSize(Math.min(fitInk(p, "00", w * 0.88f, lineH), fitInk(p, hh, w * 0.88f, lineH)));
            float ih = inkH(p, "00"), gap = h * 0.06f, y = topOf(h, ih * 2 + gap);
            p.setColor(ink);
            drawTop(c, p, hh, w / 2, y);
            p.setColor(Ui.accent);
            drawTop(c, p, mm, w / 2, y + ih + gap);
        }
    }

    // ================================================================== analog dials

    /**
     * "classic": the round face. "square": a rounded square with long and short bars and 12/3/6/9.
     * "numbers": all twelve hours and the minutes around them. "lines": rays across the whole widget with the
     * date beside the centre. "minimal": dots for the hours and slim hands.
     */
    static final class Dial extends View {
        String style = "classic";
        boolean seconds = true;
        TimeZone zone = TimeZone.getDefault();
        int second = 0xFFFF9500; // orange second hand, as on the classic watches
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint num = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Path path = new Path();

        Dial(Context c) {
            super(c);
            p.setStrokeCap(Paint.Cap.ROUND);
            num.setTypeface(Ui.bold);
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), cx = w / 2, cy = h / 2;
            Calendar t = Calendar.getInstance(zone);
            float sec = t.get(Calendar.SECOND), min = t.get(Calendar.MINUTE) + sec / 60f;
            float hour = t.get(Calendar.HOUR) + min / 60f;
            if ("lines".equals(style)) { lines(c, w, h, cx, cy, t); handsSlim(c, cx, cy, Math.min(w, h) / 2, hour, min, sec, true); return; }
            float rr = Math.min(cx, cy) - Ui.dp(2);
            if ("square".equals(style)) { square(c, cx, cy, rr); handsBold(c, cx, cy, rr, hour, min, sec); }
            else if ("numbers".equals(style)) { numbers(c, cx, cy, rr); handsBold(c, cx, cy, rr * 0.92f, hour, min, sec); }
            else if ("minimal".equals(style)) { minimal(c, cx, cy, rr); handsSlim(c, cx, cy, rr, hour, min, sec, false); }
            else if ("chrono".equals(style)) { chrono(c, cx, cy, rr, t); handsBold(c, cx, cy, rr * 0.9f, hour, min, sec); }
            else if ("ring".equals(style)) { ring(c, cx, cy, rr, sec); handsSlim(c, cx, cy, rr * 0.86f, hour, min, sec, false); }
            else if ("pure".equals(style)) { pure(c, cx, cy, rr); handsPure(c, cx, cy, rr, hour, min, sec); }
            else if ("pebble".equals(style)) { pebble(c, cx, cy, rr); handsSlim(c, cx, cy, rr * 0.9f, hour, min, sec, false); }
            else { classic(c, cx, cy, rr); handsClassic(c, cx, cy, rr, hour, min, sec); }
        }

        private float[] at(float cx, float cy, double turn, float radius) {
            double a = Math.PI * 2 * turn;
            return new float[] {cx + (float) Math.sin(a) * radius, cy - (float) Math.cos(a) * radius};
        }

        private void line(Canvas c, float cx, float cy, double turn, float from, float to, float width, int color) {
            float[] a = at(cx, cy, turn, from), b = at(cx, cy, turn, to);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(width);
            p.setColor(color);
            c.drawLine(a[0], a[1], b[0], b[1], p);
        }

        private int face() { return Ui.light ? Ui.grey(0xFF26282D) : Ui.grey(0xFF1F2024); }

        // ---- classic (the original)
        private void classic(Canvas c, float cx, float cy, float rr) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.PANEL2);
            c.drawCircle(cx, cy, rr, p);
            for (int i = 0; i < 12; i++) {
                float len = i % 3 == 0 ? rr * 0.14f : rr * 0.07f;
                line(c, cx, cy, i / 12.0, rr - len - Ui.dp(4), rr - Ui.dp(4), i % 3 == 0 ? Ui.dp(3) : Ui.dp(1.5f), Ui.MUTED);
            }
        }

        private void handsClassic(Canvas c, float cx, float cy, float rr, float hour, float min, float sec) {
            line(c, cx, cy, hour / 12f, 0, rr * 0.5f, Ui.dp(6), Ui.TEXT);
            line(c, cx, cy, min / 60f, 0, rr * 0.75f, Ui.dp(4), Ui.TEXT);
            if (seconds) line(c, cx, cy, sec / 60f, 0, rr * 0.82f, Ui.dp(1.5f), Ui.accent);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.accent);
            c.drawCircle(cx, cy, Ui.dp(4), p);
        }

        // ---- square: rounded square, bars that follow the square's edge
        private void square(Canvas c, float cx, float cy, float rr) {
            r.set(cx - rr, cy - rr, cx + rr, cy + rr);
            p.setStyle(Paint.Style.FILL);
            p.setColor(face());
            c.drawRoundRect(r, Ui.corner(rr * 0.36f), Ui.corner(rr * 0.36f), p);
            for (int i = 0; i < 60; i++) {
                double a = Math.PI * 2 * i / 60;
                // distance from the centre to the square's edge in this direction
                float edge = (rr * 0.9f) / (float) Math.max(Math.abs(Math.sin(a)), Math.abs(Math.cos(a)));
                edge = Math.min(edge, rr * 1.12f) * 0.93f;
                boolean hr = i % 5 == 0;
                float len = hr ? rr * 0.17f : rr * 0.09f;
                line(c, cx, cy, i / 60.0, edge - len, edge, hr ? rr * 0.035f : rr * 0.022f, hr ? Ui.grey(0xFFF2F2F2) : Ui.grey(0xFF7A7B80));
            }
            num.setColor(Ui.grey(0xFFF2F2F2));
            num.setTextSize(rr * 0.22f);
            String[] n = {"12", "3", "6", "9"};
            for (int i = 0; i < 4; i++) {
                float[] q = at(cx, cy, i / 4.0, rr * 0.5f);
                centred(c, num, n[i], q[0], q[1]);
            }
        }

        // ---- numbers: twelve hours, minute numerals outside
        private void numbers(Canvas c, float cx, float cy, float rr) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF000000);
            c.drawCircle(cx, cy, rr, p);
            for (int i = 0; i < 60; i++) {
                if (i % 5 == 0) continue;
                line(c, cx, cy, i / 60.0, rr * 0.8f, rr * 0.86f, rr * 0.012f, Ui.grey(0xFF77787C));
            }
            num.setColor(Ui.grey(0xFFB9BABD));
            num.setTextSize(rr * 0.085f);
            for (int i = 0; i < 12; i++) {
                float[] q = at(cx, cy, i / 12.0, rr * 0.88f);
                centred(c, num, String.format(Locale.US, "%02d", i == 0 ? 60 : i * 5), q[0], q[1]);
            }
            num.setColor(0xFFFFFFFF);
            num.setTextSize(rr * 0.24f);
            for (int i = 1; i <= 12; i++) {
                float[] q = at(cx, cy, i / 12.0, rr * 0.64f);
                centred(c, num, String.valueOf(i), q[0], q[1]);
            }
        }

        // ---- lines: rays to the widget's edges, numerals, the day beside the centre
        private void lines(Canvas c, float w, float h, float cx, float cy, Calendar t) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF000000);
            r.set(0, 0, w, h);
            c.drawRoundRect(r, Ui.corner(Ui.dp(14)), Ui.corner(Ui.dp(14)), p);
            float inset = Ui.dp(10);
            for (int i = 0; i < 60; i++) {
                double a = Math.PI * 2 * i / 60;
                float sx = (float) Math.sin(a), sy = (float) -Math.cos(a);
                // where this ray leaves the rectangle
                float tx = sx == 0 ? Float.MAX_VALUE : (cx - inset) / Math.abs(sx);
                float ty = sy == 0 ? Float.MAX_VALUE : (cy - inset) / Math.abs(sy);
                float edge = Math.min(tx, ty);
                boolean hr = i % 5 == 0;
                float len = hr ? Math.min(w, h) * 0.2f : Math.min(w, h) * 0.06f;
                if (i % 15 == 0) continue; // 12, 3, 6, 9 are numbers
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(hr ? Ui.dp(2.2f) : Ui.dp(1.2f));
                p.setColor(hr ? Ui.grey(0xFFDADADA) : Ui.grey(0xFF5C5D61));
                c.drawLine(cx + sx * (edge - len), cy + sy * (edge - len), cx + sx * edge, cy + sy * edge, p);
            }
            num.setColor(Ui.grey(0xFFF2F2F2));
            num.setTextSize(Math.min(w, h) * 0.13f);
            centred(c, num, "12", cx, inset + Math.min(w, h) * 0.12f);
            centred(c, num, "6", cx, h - inset - Math.min(w, h) * 0.12f);
            centred(c, num, "3", w - inset - Math.min(w, h) * 0.12f, cy);
            centred(c, num, "9", inset + Math.min(w, h) * 0.12f, cy);
            String day = new SimpleDateFormat("EEE", Locale.getDefault()).format(new Date()).toUpperCase(Locale.getDefault()).replace(".", "");
            num.setTextSize(Math.min(w, h) * 0.075f);
            num.setTextAlign(Paint.Align.LEFT);
            float dx = cx + Math.min(w, h) * 0.32f;
            num.setColor(0xFFFF453A);
            c.drawText(day, dx, cy + num.getTextSize() * 0.35f, num);
            num.setColor(Ui.grey(0xFFF2F2F2));
            c.drawText(" " + t.get(Calendar.DAY_OF_MONTH), dx + num.measureText(day), cy + num.getTextSize() * 0.35f, num);
        }

        // ---- minimal: twelve dots
        private void minimal(Canvas c, float cx, float cy, float rr) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.PANEL2);
            c.drawCircle(cx, cy, rr, p);
            for (int i = 0; i < 12; i++) {
                float[] q = at(cx, cy, i / 12.0, rr * 0.84f);
                p.setColor(i == 0 ? Ui.accent : Ui.MUTED);
                c.drawCircle(q[0], q[1], i % 3 == 0 ? rr * 0.045f : rr * 0.025f, p);
            }
        }

        // ---- chrono: a sports watch: a coloured bezel with minute numbers, two small dials and the date window
        private void chrono(Canvas c, float cx, float cy, float rr, Calendar t) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.mix(0xFF0E1118, Ui.accent, 0.35f));
            c.drawCircle(cx, cy, rr, p);
            p.setColor(0xFF0B0D12);
            c.drawCircle(cx, cy, rr * 0.8f, p);
            num.setColor(0xCCFFFFFF);
            num.setTextSize(rr * 0.08f);
            for (int i = 0; i < 12; i++) {
                float[] q = at(cx, cy, i / 12.0, rr * 0.9f);
                centred(c, num, String.valueOf(i == 0 ? 60 : i * 5), q[0], q[1]);
            }
            for (int i = 0; i < 60; i++) {
                boolean hr = i % 5 == 0;
                line(c, cx, cy, i / 60.0, rr * (hr ? 0.66f : 0.73f), rr * 0.78f, hr ? rr * 0.03f : rr * 0.01f, hr ? 0xFFFFFFFF : 0x88FFFFFF);
            }
            // two sub-dials: seconds (left) and the day of the week (right)
            float sr = rr * 0.17f;
            for (int k = 0; k < 2; k++) {
                float sx = cx + (k == 0 ? -1 : 1) * rr * 0.36f;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(rr * 0.012f);
                p.setColor(0x55FFFFFF);
                c.drawCircle(sx, cy, sr, p);
                double turn = k == 0 ? t.get(Calendar.SECOND) / 60.0 : (t.get(Calendar.DAY_OF_WEEK) - 1) / 7.0;
                line(c, sx, cy, turn, 0, sr * 0.85f, rr * 0.018f, k == 0 ? second : Ui.accent);
            }
            // date window at six
            float dw = rr * 0.2f, dh = rr * 0.13f, dy = cy + rr * 0.42f;
            r.set(cx - dw / 2, dy - dh / 2, cx + dw / 2, dy + dh / 2);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFF2F2F2);
            c.drawRoundRect(r, dh * 0.2f, dh * 0.2f, p);
            num.setColor(0xFF111111);
            num.setTextSize(dh * 0.75f);
            centred(c, num, String.valueOf(t.get(Calendar.DAY_OF_MONTH)), cx, dy);
        }

        // ---- ring: a thin dial and a gradient ring that fills as the minute passes
        private void ring(Canvas c, float cx, float cy, float rr, float sec) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.PANEL2);
            c.drawCircle(cx, cy, rr, p);
            float rw = rr * 0.07f, ri = rr - rw;
            r.set(cx - ri, cy - ri, cx + ri, cy + ri);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(rw);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(Ui.alpha(Ui.accent, 0.15f));
            c.drawCircle(cx, cy, ri, p);
            p.setColor(0xFFFFFFFF);
            p.setShader(new android.graphics.SweepGradient(cx, cy, new int[] {Ui.mix(Ui.accent, 0xFF22D3EE, 0.5f), Ui.accent, Ui.mix(Ui.accent, 0xFFFFFFFF, 0.3f)}, null));
            c.save();
            c.rotate(-90, cx, cy);
            c.drawArc(r, 0, Math.max(2, 360f * (sec + 1) / 60f), false, p);
            c.restore();
            p.setShader(null);
            for (int i = 0; i < 12; i++)
                line(c, cx, cy, i / 12.0, rr * (i % 3 == 0 ? 0.7f : 0.76f), rr * 0.82f, i % 3 == 0 ? rr * 0.03f : rr * 0.015f, i % 3 == 0 ? Ui.TEXT : Ui.MUTED);
        }

        // ---- pure: a white face with nothing but four bars, black hands and a red second hand
        private void pure(Canvas c, float cx, float cy, float rr) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFF4F5F7);
            c.drawCircle(cx, cy, rr, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(rr * 0.02f);
            p.setColor(0x14000000);
            c.drawCircle(cx, cy, rr * 0.99f, p);
            for (int i = 0; i < 4; i++) line(c, cx, cy, i / 4.0, rr * 0.78f, rr * 0.9f, rr * 0.03f, 0xFF15171A);
        }

        private void handsPure(Canvas c, float cx, float cy, float rr, float hour, float min, float sec) {
            line(c, cx, cy, hour / 12f, -rr * 0.08f, rr * 0.48f, rr * 0.05f, 0xFF15171A);
            line(c, cx, cy, min / 60f, -rr * 0.08f, rr * 0.76f, rr * 0.035f, 0xFF15171A);
            if (seconds) line(c, cx, cy, sec / 60f, -rr * 0.16f, rr * 0.84f, rr * 0.012f, 0xFFE31937);
            p.setStyle(Paint.Style.FILL);
            p.setColor(seconds ? 0xFFE31937 : 0xFF15171A);
            c.drawCircle(cx, cy, rr * 0.04f, p);
        }

        // ---- pebble: a soft rounded square in the accent tint, big 12, 3, 6, 9
        private void pebble(Canvas c, float cx, float cy, float rr) {
            r.set(cx - rr, cy - rr, cx + rr, cy + rr);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            p.setShader(new LinearGradient(0, r.top, 0, r.bottom, Ui.mix(Ui.PANEL2, Ui.accent, 0.25f), Ui.mix(Ui.PANEL2, Ui.accent, 0.08f), Shader.TileMode.CLAMP));
            c.drawRoundRect(r, rr * 0.45f, rr * 0.45f, p);
            p.setShader(null);
            num.setColor(Ui.TEXT);
            num.setTextSize(rr * 0.26f);
            String[] n = {"12", "3", "6", "9"};
            for (int i = 0; i < 4; i++) {
                float[] q = at(cx, cy, i / 4.0, rr * 0.72f);
                centred(c, num, n[i], q[0], q[1]);
            }
            p.setColor(Ui.alpha(Ui.TEXT, 0.4f));
            for (int i = 0; i < 12; i++) {
                if (i % 3 == 0) continue;
                float[] q = at(cx, cy, i / 12.0, rr * 0.76f);
                c.drawCircle(q[0], q[1], rr * 0.03f, p);
            }
        }

        // ---- hands
        /** Watch hands: a thin stem from the centre, then a wide rounded blade; an orange second hand. */
        private void handsBold(Canvas c, float cx, float cy, float rr, float hour, float min, float sec) {
            blade(c, cx, cy, hour / 12f, rr * 0.5f, rr * 0.075f);
            blade(c, cx, cy, min / 60f, rr * 0.8f, rr * 0.06f);
            if (seconds) {
                line(c, cx, cy, sec / 60f + 0.5, 0, rr * 0.16f, rr * 0.018f, second);
                line(c, cx, cy, sec / 60f, 0, rr * 0.86f, rr * 0.018f, second);
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(cx, cy, rr * 0.05f, p);
            p.setColor(seconds ? second : face());
            c.drawCircle(cx, cy, rr * 0.03f, p);
            p.setColor(0xFF000000);
            c.drawCircle(cx, cy, rr * 0.012f, p);
        }

        private void blade(Canvas c, float cx, float cy, float turn, float len, float width) {
            line(c, cx, cy, turn, 0, len * 0.2f, width * 0.35f, 0xFFFFFFFF);
            line(c, cx, cy, turn, len * 0.2f, len, width, 0xFFFFFFFF);
        }

        private void handsSlim(Canvas c, float cx, float cy, float rr, float hour, float min, float sec, boolean white) {
            int ink = white ? 0xFFFFFFFF : Ui.TEXT;
            line(c, cx, cy, hour / 12f, 0, rr * 0.48f, Math.max(Ui.dp(3), rr * 0.035f), ink);
            line(c, cx, cy, min / 60f, 0, rr * 0.74f, Math.max(Ui.dp(2.5f), rr * 0.028f), ink);
            if (seconds) line(c, cx, cy, sec / 60f, -rr * 0.1f, rr * 0.8f, Ui.dp(1.2f), white ? second : Ui.accent);
            p.setStyle(Paint.Style.FILL);
            p.setColor(white ? second : Ui.accent);
            c.drawCircle(cx, cy, Math.max(Ui.dp(3), rr * 0.03f), p);
        }
    }
}
