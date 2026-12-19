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
     * "flip": two rounded cards split by a see-through gap across the middle, like a flip clock; the date and the
     * day in small letters at their top corners, the seconds small at the bottom right.
     * "lcd": a seven-segment bedside clock, the unlit segments faint, the week underneath.
     * "duo": bold hour, light minutes in the accent colour.
     * "ring": the time inside a rounded square of 60 ticks that light up one by one with the seconds.
     * "color": a card in one bold colour, the date at the top, the time large at the bottom, AM/PM (or the day)
     * huge and faint behind it.
     */
    static final class Digital extends View {
        final String style;
        boolean h24 = true, seconds;
        String temp = "";
        /** The "bold" face's colours (the night clock's palettes). */
        String palette = "red";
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
            else if ("duo".equals(style)) duo(c, w, ht, hh, mm, t);
            else if ("ring".equals(style)) secondsRing(c, w, ht, hh, mm, t);
            else if ("color".equals(style)) colour(c, w, ht, hh, mm, t);
            else if ("dots".equals(style)) dots(c, w, ht, t);
            else if ("bold".equals(style)) Desk.bold(c, w, ht, 0, Ui.dp(10), t, "", palette, h24, 1.45f);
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

        /** The card colour chosen in the widget's settings (0 = the style's dark card). */
        int card;
        // the flip animation: per card, what was shown and when it changed
        private final String[] shown = new String[3], before = new String[3];
        private final long[] changed = new long[3];
        private static final long FLIP_MS = 420;

        private void flip(Canvas c, float w, float h, String hh, String mm, Calendar t) {
            // with seconds: three equal cards (hours, minutes, seconds); the seconds card flips every second too
            int n = seconds ? 3 : 2;
            float gap = Math.max(Ui.dp(8), w * (n == 3 ? 0.028f : 0.035f));
            float cw = (w - gap * (n - 1)) / n, ch = h, top = 0; // full height: the cards line up with the widgets beside
            // the card: the colour chosen in the widget's settings, else dark cards in dark mode and white ones in light
            int base = card != 0 ? card | 0xFF000000 : Ui.light ? 0xFFFFFFFF : Ui.grey(0xFF1C1D21);
            int digits = ink != Ui.TEXT ? ink : Ui.lum(base) > 0.6f ? Ui.mix(Ui.accent, 0xFF000000, 0.08f) : Ui.mix(Ui.accent, 0xFFFFFFFF, 0.55f);
            String[] parts = {hh, mm, String.format(Locale.US, "%02d", t.get(Calendar.SECOND))};
            long now = android.os.SystemClock.uptimeMillis();
            boolean moving = false;
            for (int i = 0; i < n; i++) {
                if (shown[i] == null) shown[i] = parts[i];
                if (!parts[i].equals(shown[i])) { before[i] = shown[i]; shown[i] = parts[i]; changed[i] = now; }
                float k = before[i] == null ? 1f : Math.min(1f, (now - changed[i]) / (float) FLIP_MS);
                if (k >= 1f) before[i] = null; else moving = true;
                flipCard(c, i * (cw + gap), top, cw, ch, before[i], shown[i], k, base, digits);
            }
            // small letters in the cards' corners: the date and AM/PM on the hours, the day and the seconds on the minutes
            Paint s = new Paint(Paint.ANTI_ALIAS_FLAG);
            s.setTypeface(Ui.bold);
            s.setColor(Ui.alpha(digits, 0.9f));
            s.setTextSize(Math.max(Ui.dp(9), ch * 0.075f));
            float in = Math.min(cw, ch) * 0.08f, ty = top + in - s.ascent() * 0.85f, by = top + ch - in;
            s.setTextAlign(Paint.Align.LEFT);
            if (showDate) c.drawText(day("dd/MM/yy"), in, ty, s);
            if (!h24) c.drawText(t.get(Calendar.AM_PM) == Calendar.AM ? "AM" : "PM", in, by, s);
            s.setTextAlign(Paint.Align.RIGHT);
            if (showDate) c.drawText(cap(day("EEEE")), w - in, ty, s);
            // ~30 frames a second while a card falls: smooth enough, and light on old tablets
            if (moving) postInvalidateDelayed(33);
        }

        /**
         * One card. While it changes (k from 0 to 1) the old top half falls down to the middle and the new bottom
         * half falls open below it, darkening as it turns, as the flaps of a real flip clock. Between the halves a
         * thin see-through gap: the background shows through, no drawn line.
         */
        private void flipCard(Canvas c, float left, float top, float cw, float ch, String old, String now, float k, int base, int digits) {
            float rad = Ui.dp(Ui.WIDGET_RADIUS_DP); // the same corner as every widget card
            int topCol = Ui.mix(base, Ui.lum(base) > 0.6f ? 0xFF000000 : 0xFFFFFFFF, 0.03f);
            p.setStyle(Paint.Style.FILL);
            p.setTextSize(fit(p, "00", cw * 0.86f, ch * 0.80f));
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
        }

        /** The top or bottom half of a card showing {@code text}, squashed towards the middle by {@code scale}. */
        private void half(Canvas c, float left, float top, float cw, float ch, float rad, String text, boolean upper,
                          float scale, int col, int digits, float shade) {
            if (scale <= 0.01f) return;
            float mid = top + ch / 2, gh = Math.max(Ui.dp(1.5f), ch * 0.012f);
            c.save();
            if (upper) c.clipRect(left, top, left + cw, mid - gh); else c.clipRect(left, mid + gh, left + cw, top + ch);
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

        // ---- dots: a dot-matrix clock, 5 × 7 square dots per digit, the unlit dots faintly visible

        /** 5 × 7 glyphs, one row per entry, bit 4 = the left column. */
        private static final int[][] MATRIX = {
                {0x0E, 0x11, 0x13, 0x15, 0x19, 0x11, 0x0E}, // 0
                {0x04, 0x0C, 0x04, 0x04, 0x04, 0x04, 0x0E}, // 1
                {0x0E, 0x11, 0x01, 0x02, 0x04, 0x08, 0x1F}, // 2
                {0x1F, 0x02, 0x04, 0x02, 0x01, 0x11, 0x0E}, // 3
                {0x02, 0x06, 0x0A, 0x12, 0x1F, 0x02, 0x02}, // 4
                {0x1F, 0x10, 0x1E, 0x01, 0x01, 0x11, 0x0E}, // 5
                {0x06, 0x08, 0x10, 0x1E, 0x11, 0x11, 0x0E}, // 6
                {0x1F, 0x01, 0x02, 0x04, 0x08, 0x08, 0x08}, // 7
                {0x0E, 0x11, 0x11, 0x0E, 0x11, 0x11, 0x0E}, // 8
                {0x0E, 0x11, 0x11, 0x0F, 0x01, 0x02, 0x0C}, // 9
        };
        private static final int[] GLYPH_A = {0x0E, 0x11, 0x11, 0x1F, 0x11, 0x11, 0x11};
        private static final int[] GLYPH_P = {0x1E, 0x11, 0x11, 0x1E, 0x10, 0x10, 0x10};
        private static final int[] GLYPH_M = {0x11, 0x1B, 0x15, 0x15, 0x11, 0x11, 0x11};

        /** One 5 × 7 glyph with its top-left at x, y; {@code u} is the pitch of a dot. */
        private void glyph(Canvas c, int[] rows, float x, float y, float u, int on, int off, boolean glowOn) {
            float d = u * 0.78f, rr = d * 0.22f;
            for (int row = 0; row < 7; row++)
                for (int col = 0; col < 5; col++) {
                    boolean lit = (rows[row] >> (4 - col) & 1) == 1;
                    float l = x + col * u, t = y + row * u;
                    if (lit && glowOn) { // a soft halo: one bigger, faint square behind the dot (no blur, cheap)
                        p.setColor(Ui.alpha(on, 0.16f));
                        r.set(l - d * 0.18f, t - d * 0.18f, l + d * 1.18f, t + d * 1.18f);
                        c.drawRoundRect(r, rr * 1.6f, rr * 1.6f, p);
                    }
                    p.setColor(lit ? on : off);
                    r.set(l, t, l + d, t + d);
                    c.drawRoundRect(r, rr, rr, p);
                }
        }

        private void dots(Canvas c, float w, float h, Calendar t) {
            int hr = t.get(h24 ? Calendar.HOUR_OF_DAY : Calendar.HOUR);
            if (!h24 && hr == 0) hr = 12;
            int mn = t.get(Calendar.MINUTE);
            int[] ds = {hr / 10, hr % 10, mn / 10, mn % 10};
            // width in dot pitches: 4 digits of 5, a gap of 1 between digits, 3 around the colon; height: 7 (+ AM/PM)
            float cols = 4 * 5 + 2 * 1 + 2 * 3 + 1, rowsH = 7 + (h24 ? 0 : 5.5f);
            float u = Math.min(w * 0.97f / cols, h * 0.96f / rowsH); // frameless: the dots fill the widget
            float x0 = (w - cols * u) / 2, y0 = (h - rowsH * u) / 2 + (h24 ? 0 : 5.5f * u);
            int on = ink != Ui.TEXT ? ink : Ui.light ? 0xFF1A1C21 : 0xFFF4F4F4;
            int off = Ui.alpha(on, Ui.light ? 0.07f : 0.09f);
            p.setStyle(Paint.Style.FILL);
            float x = x0;
            for (int i = 0; i < 4; i++) {
                glyph(c, MATRIX[ds[i]], x, y0, u, on, off, !Ui.light);
                x += 6 * u;
                if (i == 1) {
                    // the colon: two dots in the middle of a 3-dot gap
                    float cx = x + u * 0.5f, d = u * 0.78f, rr = d * 0.22f;
                    p.setColor(on);
                    r.set(cx, y0 + 1.6f * u, cx + d, y0 + 1.6f * u + d);
                    c.drawRoundRect(r, rr, rr, p);
                    r.set(cx, y0 + 4.6f * u, cx + d, y0 + 4.6f * u + d);
                    c.drawRoundRect(r, rr, rr, p);
                    x += 3 * u;
                }
            }
            if (!h24) {
                // AM / PM in small dots above the hours
                float su = u * 0.55f;
                boolean am = t.get(Calendar.AM_PM) == Calendar.AM;
                glyph(c, am ? GLYPH_A : GLYPH_P, x0, y0 - 5.5f * u, su, on, Ui.alpha(on, 0.05f), false);
                glyph(c, GLYPH_M, x0 + 6 * su, y0 - 5.5f * u, su, on, Ui.alpha(on, 0.05f), false);
            }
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
            c.drawRoundRect(r, Ui.widgetCorner(), Ui.widgetCorner(), p);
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

        // ---- ring: 60 ticks around a rounded square that light up one by one with the seconds

        /** The two colours of the "ring" and "color" faces from the widget's settings (0 = the face's default). */
        int col1, col2;

        private void secondsRing(Canvas c, float w, float h, String hh, String mm, Calendar t) {
            int tick = col1 != 0 ? col1 | 0xFF000000 : ink;
            int digits = col2 != 0 ? col2 | 0xFF000000 : ink;
            float m = Math.min(w, h), len = Math.max(Ui.dp(5), m * 0.075f), pad = Math.max(Ui.dp(4), m * 0.05f);
            float left = pad, top = pad, right = w - pad, bottom = h - pad;
            float rad = Math.min((right - left), (bottom - top)) * 0.24f;
            int sec = t.get(Calendar.SECOND);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(Math.max(Ui.dp(1.5f), len * 0.26f));
            float[] pt = new float[4];
            float total = perimeter(left, top, right, bottom, rad);
            for (int i = 0; i < 60; i++) {
                pointOn(left, top, right, bottom, rad, total * i / 60f, pt);
                p.setColor(i <= sec ? (i == sec ? tick : Ui.alpha(tick, 0.85f)) : Ui.alpha(tick, 0.2f));
                c.drawLine(pt[0], pt[1], pt[0] + pt[2] * len, pt[1] + pt[3] * len, p);
            }
            p.setStyle(Paint.Style.FILL);
            String time = hh + ":" + mm;
            p.setTypeface(Ui.bold);
            float inner = pad + len * 1.9f;
            p.setTextSize(fitInk(p, time, w - inner * 2, (h - inner * 2) * 0.62f));
            p.setColor(digits);
            drawTop(c, p, time, w / 2, (h - inkH(p, time)) / 2);
            p.setTypeface(condensed());
        }

        private static float perimeter(float l, float t, float r, float b, float rad) {
            return 2 * (r - l - 2 * rad) + 2 * (b - t - 2 * rad) + (float) (2 * Math.PI * rad);
        }

        /**
         * The point {@code d} along a rounded rectangle's edge, clockwise from the middle of the top edge, and the
         * direction pointing inwards there: out = {x, y, nx, ny}.
         */
        private static void pointOn(float l, float t, float r, float b, float rad, float d, float[] out) {
            float cx = (l + r) / 2, halfTop = cx - l - rad, side = b - t - 2 * rad, flat = r - l - 2 * rad, arc = (float) (Math.PI * rad / 2);
            float[] lens = {halfTop, arc, side, arc, flat, arc, side, arc, halfTop};
            int seg = 0;
            while (seg < 8 && d > lens[seg]) { d -= lens[seg]; seg++; }
            float k = lens[seg] <= 0 ? 0 : Math.min(1, d / lens[seg]);
            double a;
            switch (seg) {
                case 0: out[0] = cx + d; out[1] = t; out[2] = 0; out[3] = 1; return;
                case 1: a = -Math.PI / 2 + k * Math.PI / 2; corner(out, r - rad, t + rad, rad, a); return;
                case 2: out[0] = r; out[1] = t + rad + d; out[2] = -1; out[3] = 0; return;
                case 3: a = k * Math.PI / 2; corner(out, r - rad, b - rad, rad, a); return;
                case 4: out[0] = r - rad - d; out[1] = b; out[2] = 0; out[3] = -1; return;
                case 5: a = Math.PI / 2 + k * Math.PI / 2; corner(out, l + rad, b - rad, rad, a); return;
                case 6: out[0] = l; out[1] = b - rad - d; out[2] = 1; out[3] = 0; return;
                case 7: a = Math.PI + k * Math.PI / 2; corner(out, l + rad, t + rad, rad, a); return;
                default: out[0] = l + rad + d; out[1] = t; out[2] = 0; out[3] = 1;
            }
        }

        private static void corner(float[] out, float cx, float cy, float rad, double a) {
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            out[0] = cx + ca * rad; out[1] = cy + sa * rad; out[2] = -ca; out[3] = -sa;
        }

        // ---- color: one bold colour, the date at the top, the time at the bottom, AM/PM huge and faint behind

        private void colour(Canvas c, float w, float h, String hh, String mm, Calendar t) {
            int bg = col1 != 0 ? col1 | 0xFF000000 : Ui.accent | 0xFF000000;
            int fg = col2 != 0 ? col2 | 0xFF000000 : Ui.lum(bg) > 0.62f ? 0xFF15181D : 0xFFFFFFFF;
            float m = Math.min(w, h), pad = Math.max(Ui.dp(10), m * 0.13f);
            r.set(0, 0, w, h);
            p.setStyle(Paint.Style.FILL);
            p.setColor(bg);
            c.drawRoundRect(r, Ui.widgetCorner(), Ui.widgetCorner(), p);
            // behind: AM/PM (12-hour) or the short day name, as tall as the card allows, very faint
            String big = !h24 ? (t.get(Calendar.AM_PM) == Calendar.AM ? "AM" : "PM") : cap(day("EEE")).replace(".", "");
            p.setTypeface(Ui.bold);
            p.setTextSize(fitInk(p, big, w * 0.62f, h * 0.78f));
            p.setColor(Ui.alpha(fg, 0.14f));
            p.setTextAlign(Paint.Align.RIGHT);
            c.drawText(big, w - pad * 0.45f, h - pad * 0.45f, p);
            // the date at the top left
            Paint s = new Paint(Paint.ANTI_ALIAS_FLAG);
            s.setTypeface(Ui.bold);
            s.setColor(Ui.alpha(fg, 0.95f));
            s.setTextAlign(Paint.Align.LEFT);
            String d = showDate ? cap(day("EEEE, d MMM")) : "";
            float ds = 0;
            if (d.length() > 0) {
                s.setTextSize(Math.max(Ui.dp(10), m * 0.13f));
                d = Ui.fit(s, d, w - pad * 2);
                ds = inkH(s, d);
                c.drawText(d, pad, pad + inkTop(s, d), s);
            }
            // the time at the bottom left, as big as the rest of the card allows
            String time = hh + ":" + mm + (seconds ? String.format(Locale.US, ":%02d", t.get(Calendar.SECOND)) : "");
            p.setTextSize(fitInk(p, time, w - pad * 2, (h - pad * 2 - (ds > 0 ? ds + pad * 0.5f : 0)) * 0.95f));
            p.setColor(fg);
            p.setTextAlign(Paint.Align.LEFT);
            c.drawText(time, pad, h - pad, p);
            p.setTypeface(condensed());
        }
    }

    // ================================================================== analog dials

    /**
     * "classic": the round face. "square": a rounded square with long and short bars and 12/3/6/9.
     * "numbers": all twelve hours and the minutes around them. "lines": rays across the whole widget with the
     * date beside the centre. "minimal": dots for the hours and slim hands.
     */
    static final class Dial extends View {
        String style = "square";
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
            if ("numbers".equals(style)) { numbers(c, cx, cy, rr); handsBold(c, cx, cy, rr * 0.92f, hour, min, sec); }
            else if ("chrono".equals(style)) { chrono(c, cx, cy, rr, t); handsBold(c, cx, cy, rr * 0.9f, hour, min, sec); }
            else if ("ring".equals(style)) { ring(c, cx, cy, rr, sec); handsSlim(c, cx, cy, rr * 0.86f, hour, min, sec, false); }
            else if ("pure".equals(style)) { pure(c, cx, cy, rr); handsPure(c, cx, cy, rr, hour, min, sec); }
            else if ("fragment".equals(style)) { fragment(c, w, h, cx, cy, rr); handsFlat(c, cx, cy, rr, hour, min, sec, fg(), Ui.accent, 1f); }
            else if ("bauhaus".equals(style)) { bauhaus(c, w, h, cx, cy, rr); handsFlat(c, cx, cy, rr * 0.8f, hour, min, sec, fg(), fg(), 1.1f); }
            else if ("duotone".equals(style)) { duotone(c, w, h, cx, cy, rr); handsFlat(c, cx, cy, rr * 0.78f, hour, min, sec, 0xFFF7C948, 0xFFF7C948, 1.4f); }
            else if ("petal".equals(style)) { petal(c, w, h, cx, cy, rr); handsFlat(c, cx, cy, rr * 0.9f, hour, min, sec, Ui.light ? 0xFF5A1830 : 0xFFFFFFFF, Ui.light ? 0xFF5A1830 : 0xFFFFFFFF, 0.8f); }
            else if ("rays".equals(style)) { rays(c, w, h, cx, cy, rr); handsFlat(c, cx, cy, rr * 0.86f, hour, min, sec, fg(), fg(), 0.7f); }
            else if ("wavy".equals(style)) { wavy(c, w, h, cx, cy, rr); handsFlat(c, cx, cy, rr * 0.74f, hour, min, sec, Ui.light ? 0xFF5C4310 : 0xFFFFF8E1, Ui.light ? 0xFF5C4310 : 0xFFFFF8E1, 1.3f); }
            // "square", and "" / "classic" / "minimal" / "pebble" of earlier versions
            else { square(c, cx, cy, rr); handsBold(c, cx, cy, rr, hour, min, sec); }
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

        // the dial's colours: a light face in the style's tint in light mode, a dark one in dark mode; numbers, ticks
        // and hands always in the opposite tone, so they stay readable on both
        private int face() { return Ui.light ? Ui.mix(0xFFFFFFFF, Ui.hue(), 0.10f) : Ui.grey(0xFF1F2024); }
        private int fg() { return Ui.light ? 0xFF1A1C21 : 0xFFF2F2F2; }
        private int dim() { return Ui.light ? 0xFF8C9097 : 0xFF77787C; }
        /** A card over the whole widget (the designed dials bring their own). */
        private void card(Canvas c, float w, float h, int col) {
            r.set(0, 0, w, h);
            p.setStyle(Paint.Style.FILL);
            p.setColor(col);
            float k = Ui.widgetCorner();
            c.drawRoundRect(r, k, k, p);
        }

        // ---- square: rounded square, bars that follow the square's edge
        private void square(Canvas c, float cx, float cy, float rr) {
            r.set(cx - rr, cy - rr, cx + rr, cy + rr);
            p.setStyle(Paint.Style.FILL);
            p.setColor(face());
            c.drawRoundRect(r, Ui.widgetCorner(), Ui.widgetCorner(), p);
            for (int i = 0; i < 60; i++) {
                double a = Math.PI * 2 * i / 60;
                // distance from the centre to the square's edge in this direction
                float edge = (rr * 0.9f) / (float) Math.max(Math.abs(Math.sin(a)), Math.abs(Math.cos(a)));
                edge = Math.min(edge, rr * 1.12f) * 0.93f;
                boolean hr = i % 5 == 0;
                float len = hr ? rr * 0.17f : rr * 0.09f;
                line(c, cx, cy, i / 60.0, edge - len, edge, hr ? rr * 0.035f : rr * 0.022f, hr ? fg() : dim());
            }
            num.setColor(fg());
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
            p.setColor(Ui.light ? face() : 0xFF000000);
            c.drawCircle(cx, cy, rr, p);
            for (int i = 0; i < 60; i++) {
                if (i % 5 == 0) continue;
                line(c, cx, cy, i / 60.0, rr * 0.8f, rr * 0.86f, rr * 0.012f, dim());
            }
            num.setColor(Ui.light ? 0xFF5B5F66 : Ui.grey(0xFFB9BABD));
            num.setTextSize(rr * 0.085f);
            for (int i = 0; i < 12; i++) {
                float[] q = at(cx, cy, i / 12.0, rr * 0.88f);
                centred(c, num, String.format(Locale.US, "%02d", i == 0 ? 60 : i * 5), q[0], q[1]);
            }
            num.setColor(fg());
            num.setTextSize(rr * 0.24f);
            for (int i = 1; i <= 12; i++) {
                float[] q = at(cx, cy, i / 12.0, rr * 0.64f);
                centred(c, num, String.valueOf(i), q[0], q[1]);
            }
        }

        // ---- lines: rays to the widget's edges, numerals, the day beside the centre
        private void lines(Canvas c, float w, float h, float cx, float cy, Calendar t) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.light ? face() : 0xFF000000);
            r.set(0, 0, w, h);
            c.drawRoundRect(r, Ui.widgetCorner(), Ui.widgetCorner(), p);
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
                p.setColor(hr ? fg() : dim());
                c.drawLine(cx + sx * (edge - len), cy + sy * (edge - len), cx + sx * edge, cy + sy * edge, p);
            }
            num.setColor(fg());
            num.setTextSize(Math.min(w, h) * 0.13f);
            centred(c, num, "12", cx, inset + Math.min(w, h) * 0.12f);
            centred(c, num, "6", cx, h - inset - Math.min(w, h) * 0.12f);
            centred(c, num, "3", w - inset - Math.min(w, h) * 0.12f, cy);
            centred(c, num, "9", inset + Math.min(w, h) * 0.12f, cy);
        }

        // ---- chrono: a sports watch: a coloured bezel with minute numbers, two small dials and the date window
        private void chrono(Canvas c, float cx, float cy, float rr, Calendar t) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.mix(Ui.light ? 0xFFFFFFFF : 0xFF0E1118, Ui.accent, 0.35f));
            c.drawCircle(cx, cy, rr, p);
            p.setColor(Ui.light ? face() : 0xFF0B0D12);
            c.drawCircle(cx, cy, rr * 0.8f, p);
            num.setColor(Ui.alpha(fg(), 0.8f));
            num.setTextSize(rr * 0.08f);
            for (int i = 0; i < 12; i++) {
                float[] q = at(cx, cy, i / 12.0, rr * 0.9f);
                centred(c, num, String.valueOf(i == 0 ? 60 : i * 5), q[0], q[1]);
            }
            for (int i = 0; i < 60; i++) {
                boolean hr = i % 5 == 0;
                line(c, cx, cy, i / 60.0, rr * (hr ? 0.66f : 0.73f), rr * 0.78f, hr ? rr * 0.03f : rr * 0.01f, hr ? fg() : Ui.alpha(fg(), 0.55f));
            }
            // two sub-dials: seconds (left) and the day of the week (right)
            float sr = rr * 0.17f;
            for (int k = 0; k < 2; k++) {
                float sx = cx + (k == 0 ? -1 : 1) * rr * 0.36f;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(rr * 0.012f);
                p.setColor(Ui.alpha(fg(), 0.35f));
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

        // ---- fragment: the twelve numbers scattered at different sizes and angles, 12-3-6-9 big and coloured
        private void fragment(Canvas c, float w, float h, float cx, float cy, float rr) {
            card(c, w, h, Ui.light ? face() : 0xFF000000);
            int[] big = Ui.light ? new int[] {0xFF1F8A5B, 0xFF2F78C4, 0xFFD9A21E, 0xFFD6452F} : new int[] {0xFF2E9E6B, 0xFF3B8EDB, 0xFFF2C14E, 0xFFE8553E};
            float[] tilt = {0, -12, 9, -6, 14, -10, 0, 8, -14, 0, 11, -8};
            for (int i = 1; i <= 12; i++) {
                boolean main = i % 3 == 0;
                float[] q = at(cx, cy, (i % 12) / 12.0, rr * (main ? 0.66f : 0.78f));
                num.setTextSize(rr * (main ? 0.46f : 0.2f + (i % 2) * 0.05f));
                num.setColor(main ? big[(i / 3) % 4] : i % 2 == 0 ? dim() : Ui.alpha(fg(), 0.75f));
                c.save();
                c.rotate(tilt[i % 12], q[0], q[1]);
                centred(c, num, String.valueOf(i), q[0], q[1]);
                c.restore();
            }
        }

        // ---- bauhaus: a red and a yellow half, a navy centre and a thick ring cut at the top and bottom
        private void bauhaus(Canvas c, float w, float h, float cx, float cy, float rr) {
            card(c, w, h, Ui.light ? face() : 0xFF000000);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.BUTT);
            p.setStrokeWidth(rr * 0.13f);
            p.setColor(fg());
            r.set(cx - rr * 0.86f, cy - rr * 0.86f, cx + rr * 0.86f, cy + rr * 0.86f);
            c.drawArc(r, -86, 172, false, p);
            c.drawArc(r, 94, 172, false, p);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStyle(Paint.Style.FILL);
            r.set(cx - rr * 0.64f, cy - rr * 0.64f, cx + rr * 0.64f, cy + rr * 0.64f);
            p.setColor(0xFFC8402A);
            c.drawArc(r, 90, 180, true, p);
            p.setColor(0xFFF1C84B);
            c.drawArc(r, -90, 180, true, p);
            p.setColor(0xFF1E2A78);
            c.drawCircle(cx, cy, rr * 0.27f, p);
        }

        // ---- duotone: a two-colour card, a big blue dial with a soft shadow and yellow 12-3-6-9
        private void duotone(Canvas c, float w, float h, float cx, float cy, float rr) {
            card(c, w, h, Ui.light ? 0xFFF8CDBF : 0xFFE9907C);
            p.setColor(Ui.light ? 0xFFC3CDF2 : 0xFF1E2A6E);
            float k = Ui.widgetCorner();
            r.set(0, 0, w * 0.52f, h * 0.36f);
            c.drawRoundRect(r, k, k, p);
            c.drawRect(k, 0, w * 0.52f, h * 0.36f, p);
            c.drawRect(0, k, w * 0.52f, h * 0.36f, p);
            float d = rr * 0.86f;
            p.setColor(0x40000000);
            c.drawCircle(cx + rr * 0.07f, cy + rr * 0.09f, d, p);
            p.setColor(0xFF3046B0);
            c.drawCircle(cx, cy, d, p);
            num.setColor(0xFFF7C948);
            String[] n = {"12", "3", "6", "9"};
            for (int i = 0; i < 4; i++) {
                num.setTextSize(rr * (i % 2 == 0 ? 0.3f : 0.2f));
                float[] q = at(cx, cy, i / 4.0, d * 0.76f);
                centred(c, num, n[i], q[0], q[1]);
            }
        }

        // ---- petal: a flower of soft overlapping petals on a deep (light: pale) rose card
        private void petal(Canvas c, float w, float h, float cx, float cy, float rr) {
            card(c, w, h, Ui.light ? 0xFFF7E1E7 : 0xFF4E1A2E);
            p.setStyle(Paint.Style.FILL);
            int petal = Ui.light ? 0x55D9577E : 0x66F2A7BD;
            for (int i = 0; i < 8; i++) {
                c.save();
                c.rotate(i * 45 + 22.5f, cx, cy);
                r.set(cx - rr * 0.24f, cy - rr * 0.86f, cx + rr * 0.24f, cy - rr * 0.04f);
                p.setColor(petal);
                c.drawOval(r, p);
                c.restore();
            }
            p.setColor(Ui.light ? 0x33D9577E : 0x44FFFFFF);
            c.drawCircle(cx, cy, rr * 0.16f, p);
        }

        // ---- rays: fine rays from the centre, dots for the hours and serif 12-3-6-9
        private void rays(Canvas c, float w, float h, float cx, float cy, float rr) {
            r.set(0, 0, w, h);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            p.setShader(new LinearGradient(0, 0, 0, h, Ui.light ? 0xFFEEF0F3 : 0xFF45494D, Ui.light ? 0xFFD3D8DE : 0xFF1C1E21, Shader.TileMode.CLAMP));
            float k = Ui.widgetCorner();
            c.drawRoundRect(r, k, k, p);
            p.setShader(null);
            for (int i = 0; i < 48; i++) line(c, cx, cy, i / 48.0, rr * 0.12f, rr * 0.7f, Math.max(1, rr * 0.006f), Ui.alpha(fg(), 0.12f));
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.alpha(fg(), 0.75f));
            for (int i = 0; i < 12; i++) {
                if (i % 3 == 0) continue;
                float[] q = at(cx, cy, i / 12.0, rr * 0.82f);
                c.drawCircle(q[0], q[1], rr * 0.025f, p);
            }
            Typeface keep = num.getTypeface();
            num.setTypeface(Typeface.create(Typeface.SERIF, Typeface.NORMAL));
            num.setTextSize(rr * 0.24f);
            num.setColor(fg());
            String[] n = {"12", "3", "6", "9"};
            for (int i = 0; i < 4; i++) {
                float[] q = at(cx, cy, i / 4.0, rr * 0.8f);
                centred(c, num, n[i], q[0], q[1]);
            }
            num.setTypeface(keep);
        }

        // ---- wavy: a scalloped golden face on a deeper gold card, twelve pale dots
        private void wavy(Canvas c, float w, float h, float cx, float cy, float rr) {
            card(c, w, h, Ui.light ? 0xFFF3E2A6 : 0xFFC29A2E);
            path.reset();
            for (int i = 0; i <= 240; i++) {
                double a = Math.PI * 2 * i / 240;
                float rad = rr * 0.86f * (1 + 0.045f * (float) Math.cos(a * 12));
                float x = cx + (float) Math.sin(a) * rad, y = cy - (float) Math.cos(a) * rad;
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close();
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.light ? 0xFFFFD866 : 0xFFF4CC55);
            c.drawPath(path, p);
            p.setColor(Ui.light ? 0x995C4310 : 0xCCFFF6DA);
            for (int i = 0; i < 12; i++) {
                float[] q = at(cx, cy, i / 12.0, rr * 0.7f);
                c.drawCircle(q[0], q[1], rr * (i % 3 == 0 ? 0.035f : 0.022f), p);
            }
        }

        /** Plain rounded hands in one colour, the second hand thin (scale: how thick). */
        private void handsFlat(Canvas c, float cx, float cy, float rr, float hour, float min, float sec, int col, int secCol, float scale) {
            p.setStrokeCap(Paint.Cap.ROUND);
            line(c, cx, cy, hour / 12f, 0, rr * 0.5f, Math.max(Ui.dp(3), rr * 0.055f * scale), col);
            line(c, cx, cy, min / 60f, 0, rr * 0.78f, Math.max(Ui.dp(2.5f), rr * 0.04f * scale), col);
            if (seconds) line(c, cx, cy, sec / 60f, -rr * 0.12f, rr * 0.86f, Math.max(1, Ui.dp(1.2f)), secCol);
            p.setStyle(Paint.Style.FILL);
            p.setColor(col);
            c.drawCircle(cx, cy, Math.max(Ui.dp(3), rr * 0.05f * scale), p);
            p.setColor(secCol);
            c.drawCircle(cx, cy, Math.max(Ui.dp(1.5f), rr * 0.022f), p);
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
            p.setColor(fg());
            c.drawCircle(cx, cy, rr * 0.05f, p);
            p.setColor(seconds ? second : face());
            c.drawCircle(cx, cy, rr * 0.03f, p);
            p.setColor(0xFF000000);
            c.drawCircle(cx, cy, rr * 0.012f, p);
        }

        private void blade(Canvas c, float cx, float cy, float turn, float len, float width) {
            line(c, cx, cy, turn, 0, len * 0.2f, width * 0.35f, fg());
            line(c, cx, cy, turn, len * 0.2f, len, width, fg());
        }

        private void handsSlim(Canvas c, float cx, float cy, float rr, float hour, float min, float sec, boolean white) {
            int ink = white ? fg() : Ui.TEXT;
            line(c, cx, cy, hour / 12f, 0, rr * 0.48f, Math.max(Ui.dp(3), rr * 0.035f), ink);
            line(c, cx, cy, min / 60f, 0, rr * 0.74f, Math.max(Ui.dp(2.5f), rr * 0.028f), ink);
            if (seconds) line(c, cx, cy, sec / 60f, -rr * 0.1f, rr * 0.8f, Ui.dp(1.2f), white ? second : Ui.accent);
            p.setStyle(Paint.Style.FILL);
            p.setColor(white ? second : Ui.accent);
            c.drawCircle(cx, cy, Math.max(Ui.dp(3), rr * 0.03f), p);
        }
    }
}
