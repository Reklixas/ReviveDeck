package app.revivedeck;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONObject;

import java.util.Calendar;

/**
 * A month calendar drawn on the tablet itself (no PC data needed): round arrow buttons around the month's name,
 * Monday-first weekday names over a hairline, the neighbouring months' days faded, today in an accent disc and
 * Turkey's fixed public holidays marked with a dot. The arrows (or either half) change the month; after half a
 * minute it returns to today.
 */
final class MonthWidget extends Widgets.Widget {
    // month and weekday names in the tablet's language (Calendar.SUNDAY = 1 ... SATURDAY = 7, shown Monday first)
    private static final java.text.DateFormatSymbols NAMES = java.text.DateFormatSymbols.getInstance();
    private static final String[] MONTHS = NAMES.getMonths();
    private static final String[] DAYS = new String[7];
    static {
        String[] w = NAMES.getShortWeekdays();
        for (int i = 0; i < 7; i++) DAYS[i] = w[i == 6 ? Calendar.SUNDAY : Calendar.MONDAY + i];
    }
    /** Fixed-date official holidays (month, day): New Year, 23 April, 1 May, 19 May, 15 July, 30 August, 29 October. */
    private static final int[][] HOLIDAYS = {{1, 1}, {4, 23}, {5, 1}, {5, 19}, {7, 15}, {8, 30}, {10, 29}};

    private final Grid grid;
    /** "" the month, "week" this week in one row, "page" a wall-calendar leaf. */
    private final String style;
    private int shift;          // months away from the current one
    private long shiftedAt;
    private int drawnDay = -1;  // redraw when the date changes

    MonthWidget(Widgets.Host h, JSONObject s) {
        super(h, s);
        style = opt("style");
        if (style.startsWith("week") || style.equals("page")) { setBackgroundDrawable(null); setPadding(0, 0, 0, 0); } // the strip and the leaf are their own cards
        grid = new Grid();
        addView(grid, fill());
    }

    @Override void tick() {
        Calendar now = Calendar.getInstance();
        int day = now.get(Calendar.DAY_OF_YEAR);
        if (shift != 0 && System.currentTimeMillis() - shiftedAt > 30_000L) { shift = 0; grid.invalidate(); }
        else if (day != drawnDay) grid.invalidate();
    }

    /** Dark or light digits, whichever reads on the accent. */
    private static int onAccent(int c) {
        float l = (((c >> 16) & 0xFF) * 0.299f + ((c >> 8) & 0xFF) * 0.587f + (c & 0xFF) * 0.114f) / 255f;
        return l > 0.6f ? 0xFF10141A : 0xFFFFFFFF;
    }

    private static boolean holiday(int month1, int day) {
        for (int[] d : HOLIDAYS) if (d[0] == month1 && d[1] == day) return true;
        return false;
    }

    private final class Grid extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF prev = new RectF(), next = new RectF(), r = new RectF();
        private int down; // -1 previous, 1 next

        Grid() { super(MonthWidget.this.getContext()); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (style.length() > 0) return false; // the week strip and the leaf always show today
            float x = e.getX(), y = e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    // the arrows, or anywhere on the left / right half
                    int hit = prev.contains(x, y) ? -1 : next.contains(x, y) ? 1 : x > getWidth() / 2f ? 1 : -1;
                    down = hit;
                    shift += hit;
                    shiftedAt = System.currentTimeMillis();
                    if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    down = 0;
                    invalidate();
                    return true;
            }
            return true;
        }

        private void chevron(Canvas c, RectF b, boolean right, int color) {
            float cx = b.centerX(), cy = b.centerY(), s = b.width() * 0.16f;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.5f, b.width() * 0.08f));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(color);
            float d = right ? s * 0.5f : -s * 0.5f;
            android.graphics.Path path = new android.graphics.Path();
            path.moveTo(cx - d, cy - s);
            path.lineTo(cx + d, cy);
            path.lineTo(cx - d, cy + s);
            c.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
        }

        /**
         * A date strip as in a date picker: eight days in one row (three before today, four after) on its own card,
         * short day names in capitals over the dates, Saturday and Sunday in red, today in a filled tile, the days
         * after tomorrow faded. "week" is the white card with a purple tile, "weekdark" the navy card with a lighter
         * navy tile.
         */
        private void week(Canvas c, float w, float h, Calendar today, boolean dark) {
            int cardCol = dark ? 0xFF0F1729 : 0xFFFFFFFF;
            int tile = dark ? 0xFF1E293B : 0xFF5B3FA3;
            int text = dark ? 0xFFF1F5F9 : 0xFF111827;
            int faded = dark ? 0xFF94A3B8 : 0xFFCBD0DA;
            int red = 0xFFEF4444;
            r.set(0, 0, w, h);
            p.setStyle(Paint.Style.FILL);
            p.setColor(cardCol);
            c.drawRoundRect(r, Ui.widgetCorner(), Ui.widgetCorner(), p);
            Calendar d = (Calendar) today.clone();
            d.add(Calendar.DAY_OF_MONTH, -3);
            float pad = Math.min(Ui.dp(14), w * 0.03f);
            float colW = (w - pad * 2) / 8f;
            float label = Math.min(Math.min(colW * 0.24f, h * 0.17f), Ui.dp(13));
            float num = Math.min(Math.min(colW * 0.36f, h * 0.30f), Ui.dp(26));
            float gap = Math.max(Ui.dp(4), h * 0.07f), block = label + gap + num;
            float top = (h - block) / 2;
            java.util.Locale loc = java.util.Locale.getDefault();
            for (int i = 0; i < 8; i++) {
                float cx = pad + colW * (i + 0.5f);
                int dow = d.get(Calendar.DAY_OF_WEEK);
                boolean weekend = dow == Calendar.SATURDAY || dow == Calendar.SUNDAY;
                boolean isToday = i == 3;
                if (isToday) {
                    float tw = Math.min(colW * 0.92f, block * 1.3f), th = Math.min(h * 0.86f, block + Ui.dp(20));
                    r.set(cx - tw / 2, (h - th) / 2, cx + tw / 2, (h + th) / 2);
                    p.setColor(tile);
                    float tr = Ui.corner(Math.min(Ui.dp(10), tw * 0.22f));
                    c.drawRoundRect(r, tr, tr, p);
                }
                boolean later = i >= 5; // after tomorrow
                int fg = isToday ? 0xFFFFFFFF : weekend ? red : later ? faded : text;
                if (isToday && dark) fg = 0xFFE2E8F0;
                p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(Ui.bold);
                p.setTextSize(label);
                p.setColor(fg);
                String name = DAYS[(dow + 5) % 7].replace(".", "").toUpperCase(loc);
                c.drawText(Ui.fit(p, name, colW * 0.9f), cx, top + label * 0.85f, p);
                p.setTextSize(num);
                c.drawText(String.valueOf(d.get(Calendar.DAY_OF_MONTH)), cx, top + label + gap + num * 0.82f, p);
                d.add(Calendar.DAY_OF_MONTH, 1);
            }
        }

        /** A wall-calendar leaf: the month on a red band, the day large and thin under it, the weekday small. */
        private void page(Canvas c, float w, float h, Calendar today) {
            float s = Math.min(w, h), left = (w - s) / 2, top = (h - s) / 2;
            float rr = Ui.widgetCorner();
            r.set(left, top, left + s, top + s);
            p.setColor(Ui.light ? 0xFFF7F7F7 : 0xFFF2F2F2);
            c.drawRoundRect(r, rr, rr, p);
            float band = s * 0.28f;
            c.save();
            c.clipRect(left, top, left + s, top + band);
            p.setColor(0xFFF0574E);
            c.drawRoundRect(r, rr, rr, p);
            c.restore();
            String mon = new java.text.SimpleDateFormat("MMM", java.util.Locale.getDefault()).format(today.getTime()).replace(".", "").toUpperCase(java.util.Locale.getDefault());
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Ui.bold);
            p.setTextSize(band * 0.58f);
            p.setColor(0xFFFFFFFF);
            c.drawText(mon, left + s / 2, top + band / 2 - (p.ascent() + p.descent()) / 2, p);
            p.setTypeface(android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL));
            p.setTextSize(s * 0.50f);
            p.setColor(0xFF2B2B2B);
            float bodyMid = top + band + (s - band) * 0.44f;
            c.drawText(String.valueOf(today.get(Calendar.DAY_OF_MONTH)), left + s / 2, bodyMid - (p.ascent() + p.descent()) / 2, p);
            p.setTypeface(Ui.regular);
            p.setTextSize(s * 0.075f);
            p.setColor(0xFF8A8A8A);
            String day = new java.text.SimpleDateFormat("EEEE", java.util.Locale.getDefault()).format(today.getTime());
            c.drawText(day, left + s / 2, top + s - s * 0.07f, p);
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            Calendar today = Calendar.getInstance();
            if (style.startsWith("week")) { drawnDay = today.get(Calendar.DAY_OF_YEAR); week(c, w, h, today, "weekdark".equals(style)); return; }
            if ("page".equals(style)) { drawnDay = today.get(Calendar.DAY_OF_YEAR); page(c, w, h, today); return; }
            drawnDay = today.get(Calendar.DAY_OF_YEAR);
            Calendar m = (Calendar) today.clone();
            m.set(Calendar.DAY_OF_MONTH, 1);
            m.add(Calendar.MONTH, shift);
            int year = m.get(Calendar.YEAR), month = m.get(Calendar.MONTH);
            boolean thisMonth = year == today.get(Calendar.YEAR) && month == today.get(Calendar.MONTH);
            int todayNum = today.get(Calendar.DAY_OF_MONTH);
            int lead = (m.get(Calendar.DAY_OF_WEEK) + 5) % 7;              // Monday = 0
            int days = m.getActualMaximum(Calendar.DAY_OF_MONTH);
            Calendar before = (Calendar) m.clone();
            before.add(Calendar.MONTH, -1);
            int prevDays = before.getActualMaximum(Calendar.DAY_OF_MONTH);
            int rows = (lead + days + 6) / 7;

            int accent = Ui.hue();
            int soft = Ui.light ? Ui.mix(accent, 0xFFFFFFFF, 0.86f) : Ui.alpha(accent, 0.18f);
            int arrowInk = Ui.light ? Ui.mix(accent, 0xFF000000, 0.15f) : Ui.mix(accent, 0xFFFFFFFF, 0.25f);

            // header: ‹  Aralık 2026  ›  with round, softly tinted arrow buttons
            float head = Math.min(Math.max(h * 0.15f, Ui.dp(26)), Ui.dp(40));
            float bs = head;
            prev.set(0, 0, bs, bs);
            next.set(w - bs, 0, w, bs);
            p.setStyle(Paint.Style.FILL);
            p.setColor(down == -1 ? Ui.alpha(accent, 0.34f) : soft);
            if (Ui.flat()) c.drawRect(prev, p); else c.drawOval(prev, p);
            p.setColor(down == 1 ? Ui.alpha(accent, 0.34f) : soft);
            if (Ui.flat()) c.drawRect(next, p); else c.drawOval(next, p);
            chevron(c, prev, false, arrowInk);
            chevron(c, next, true, arrowInk);
            String name = MONTHS[month];
            String title = Character.toUpperCase(name.charAt(0)) + name.substring(1) + " " + year;
            p.setTypeface(Ui.bold);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(Math.min(head * 0.56f, Ui.dp(20)));
            float tw = p.measureText(title), room = w - 2 * bs - Ui.dp(12);
            if (tw > room) p.setTextSize(p.getTextSize() * room / tw);
            p.setColor(ink);
            c.drawText(title, w / 2f, bs / 2f + p.getTextSize() * 0.36f, p);

            // weekday names in the accent's soft tone, then a hairline
            float colW = w / 7f;
            float top = bs + Math.max(Ui.dp(8), h * 0.04f);
            float label = Math.min(colW * 0.34f, Ui.dp(13));
            p.setTypeface(Ui.regular);
            p.setTextSize(label);
            float widest = 0;
            for (String d : DAYS) widest = Math.max(widest, p.measureText(d));
            if (widest > colW * 0.9f) p.setTextSize(label * colW * 0.9f / widest);
            int dayInk = Ui.light ? Ui.mix(accent, 0xFFFFFFFF, 0.35f) : Ui.mix(accent, 0xFFFFFFFF, 0.45f);
            for (int i = 0; i < 7; i++) {
                p.setColor(i >= 5 ? dayInk : Ui.alpha(dayInk, 0.85f));
                c.drawText(DAYS[i], colW * (i + 0.5f), top + label, p);
            }
            float lineY = top + label + Ui.dp(8);
            p.setColor(Ui.alpha(ink, Ui.light ? 0.10f : 0.12f));
            c.drawRect(0, lineY, w, lineY + Math.max(1, Ui.dp(1)), p);

            // the days: this month in full colour, the neighbours' days faded, today in an accent pill
            float gridTop = lineY + Ui.dp(6);
            float rowH = (h - gridTop) / rows;
            float num = Math.min(rowH * 0.42f, colW * 0.38f);
            float dot = Math.max(Ui.dp(2), num * 0.11f);
            p.setTextSize(num);
            for (int cell = 0; cell < rows * 7; cell++) {
                int col = cell % 7, row = cell / 7;
                int d = cell - lead + 1;
                boolean inMonth = d >= 1 && d <= days;
                int shown = inMonth ? d : d < 1 ? prevDays + d : d - days;
                float cx = colW * (col + 0.5f), cy = gridTop + rowH * (row + 0.5f);
                boolean isToday = inMonth && thisMonth && d == todayNum;
                if (isToday) {
                    float pr = Math.min(colW * 0.44f, rowH * 0.46f);
                    r.set(cx - pr, cy - pr, cx + pr, cy + pr);
                    p.setColor(0xFFFFFFFF);
                    p.setShader(new android.graphics.LinearGradient(r.left, r.top, r.right, r.bottom,
                            Ui.mix(accent, 0xFFFFFFFF, 0.18f), Ui.mix(accent, 0xFF000000, 0.10f), android.graphics.Shader.TileMode.CLAMP));
                    float tr = Ui.flat() ? 0 : pr * 0.42f;
                    c.drawRoundRect(r, tr, tr, p);
                    p.setShader(null);
                }
                p.setTypeface(isToday ? Ui.bold : Ui.regular);
                int color;
                if (isToday) color = onAccent(accent);
                else if (!inMonth) color = Ui.alpha(ink, 0.22f);
                else if (col >= 5) color = Ui.mix(ink, accent, 0.30f);
                else color = ink;
                p.setColor(color);
                c.drawText(String.valueOf(shown), cx, cy + num * 0.36f, p);
                if (inMonth && holiday(month + 1, d)) {
                    p.setColor(isToday ? onAccent(accent) : accent);
                    c.drawCircle(cx, cy + num * 0.36f + dot * 2.6f, dot, p);
                }
            }
        }
    }
}
