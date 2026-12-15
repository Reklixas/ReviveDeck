package app.revivedeck;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The heaviest apps on the PC: a coloured initial, the name, a small CPU bar, CPU and memory, and a close button.
 * Closing takes two taps (the button turns red and asks "Kapat?"), and the list holds still while a finger is on it
 * or a close is waiting, so a row never slides away from under the finger as the numbers change.
 */
final class ProcsWidget extends Widgets.Widget {
    private static final long ARM_MS = 4000, HOLD_MS = 1500;

    private static final class Row {
        String name;
        int count;
        double cpu, ram;
    }

    private final List<Row> rows = new ArrayList<>();
    private JSONObject pending;   // an update that arrived while the list was held still
    private boolean canKill;
    private String armed;         // the app waiting for its second tap
    private long armedAt, touchedAt;
    private String closed;        // the app just closed (shown briefly)
    private long closedAt;
    private final List_ list;
    /** The list held still by the pause button; it plays again 10 s after the last close (or after 2 idle minutes). */
    private boolean paused;
    private long pausedAt, killedAt;
    private final RectF pauseBtn = new RectF();

    ProcsWidget(Widgets.Host h, JSONObject s) {
        super(h, s);
        list = new List_();
        addView(list, fill());
    }

    private boolean holding() {
        long now = SystemClock.uptimeMillis();
        return paused || (armed != null && now - armedAt < ARM_MS) || now - touchedAt < HOLD_MS;
    }

    @Override void update(String type, JSONObject m) {
        if (!"procs".equals(type)) return;
        if (holding()) { pending = m; return; }
        apply(m);
    }

    @Override void tick() {
        if (paused) {
            long now = SystemClock.uptimeMillis();
            boolean afterClose = killedAt > pausedAt && now - killedAt >= 10000;
            boolean idle = now - Math.max(pausedAt, Math.max(touchedAt, killedAt)) >= 120000;
            if (afterClose || idle) { paused = false; list.invalidate(); }
        }
        if (armed != null && SystemClock.uptimeMillis() - armedAt >= ARM_MS) { armed = null; list.invalidate(); }
        if (pending != null && !holding()) { JSONObject m = pending; pending = null; apply(m); }
    }

    private void apply(JSONObject m) {
        rows.clear();
        canKill = m.optBoolean("canKill");
        JSONArray a = m.optJSONArray("list");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject p = a.optJSONObject(i);
            if (p == null) continue;
            Row r = new Row();
            r.name = p.optString("name");
            r.count = p.optInt("count");
            r.cpu = p.optDouble("cpu");
            r.ram = p.optDouble("ram");
            if (r.name.equals(closed) && SystemClock.uptimeMillis() - closedAt < 6000) continue; // gone, the PC lags a beat
            rows.add(r);
        }
        list.invalidate();
    }

    private static int avatarColor(String name) {
        int[] palette = {0xFF6366F1, 0xFF0EA5E9, 0xFF10B981, 0xFFF59E0B, 0xFFEF4444, 0xFFEC4899, 0xFF8B5CF6, 0xFF14B8A6};
        return palette[Math.abs(name.toLowerCase(Locale.ROOT).hashCode()) % palette.length];
    }

    private final class List_ extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final List<RectF> buttons = new ArrayList<>();
        private float scroll, downY, downScroll;
        private boolean dragging;

        List_() { super(ProcsWidget.this.getContext()); }

        private float rowH() { return Math.max(Ui.dp(40), Math.min(Ui.dp(52), getHeight() / 6.5f)); }
        private float headH() { return Ui.dp(30); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            touchedAt = SystemClock.uptimeMillis();
            float x = e.getX(), y = e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downY = y;
                    downScroll = scroll;
                    dragging = false;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.abs(y - downY) > Ui.dp(8)) dragging = true;
                    if (dragging) {
                        float max = Math.max(0, headH() + rows.size() * rowH() - getHeight());
                        scroll = Math.max(0, Math.min(max, downScroll - (y - downY)));
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!dragging && pauseBtn.contains(x, y)) {
                        // pause: the rows stop moving so the right one can be closed
                        paused = !paused;
                        pausedAt = SystemClock.uptimeMillis();
                        if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                        if (!paused && pending != null) { JSONObject m = pending; pending = null; apply(m); }
                        invalidate();
                        return true;
                    }
                    if (!dragging && canKill) {
                        for (int i = 0; i < buttons.size() && i < rows.size(); i++) {
                            if (!buttons.get(i).contains(x, y)) continue;
                            String name = rows.get(i).name;
                            if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                            if (name.equals(armed) && SystemClock.uptimeMillis() - armedAt < ARM_MS) {
                                host.send("kill", "name", name);
                                killedAt = SystemClock.uptimeMillis();
                                closed = name;
                                closedAt = SystemClock.uptimeMillis();
                                armed = null;
                                rows.remove(i);
                            } else {
                                armed = name;
                                armedAt = SystemClock.uptimeMillis();
                            }
                            invalidate();
                            break;
                        }
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    return true;
            }
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0) return;
            int accent = Ui.hue();
            float rh = rowH(), hh = headH();

            // header: title and the two column names
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(14));
            p.setColor(ink);
            String title = getContext().getString(R.string.procs_title);
            c.drawText(title, 0, Ui.dp(16), p);
            // the pause / play button right after the title
            float bs = Ui.dp(24), bx = p.measureText(title) + Ui.dp(10);
            pauseBtn.set(bx - Ui.dp(6), 0, bx + bs + Ui.dp(6), Ui.dp(28)); // a larger area to tap
            r.set(bx, Ui.dp(16) - bs * 0.78f, bx + bs, Ui.dp(16) + bs * 0.22f);
            p.setColor(paused ? accent : Ui.alpha(ink, 0.10f));
            c.drawRoundRect(r, bs / 2f, bs / 2f, p);
            p.setColor(paused ? UpdateUi.onColor(accent) : ink);
            float gx = r.centerX(), gy = r.centerY(), g = bs * 0.2f;
            if (paused) {
                android.graphics.Path tri = new android.graphics.Path();
                tri.moveTo(gx - g * 0.7f, gy - g);
                tri.lineTo(gx + g, gy);
                tri.lineTo(gx - g * 0.7f, gy + g);
                tri.close();
                c.drawPath(tri, p);
            } else {
                c.drawRect(gx - g * 0.8f, gy - g, gx - g * 0.2f, gy + g, p);
                c.drawRect(gx + g * 0.2f, gy - g, gx + g * 0.8f, gy + g, p);
            }
            if (paused) {
                p.setTypeface(Ui.regular);
                p.setTextSize(Ui.dp(10.5f));
                p.setColor(muted);
                p.setTextAlign(Paint.Align.LEFT);
                float lx = r.right + Ui.dp(6);
                String held = "Durduruldu";
                if (lx + p.measureText(held) < w - Ui.dp(150)) c.drawText(held, lx, Ui.dp(15), p);
            }
            p.setTypeface(Ui.bold);
            float btn = canKill ? Ui.dp(30) : 0, gapB = canKill ? Ui.dp(10) : 0;
            float ramX = w - btn - gapB, cpuX = ramX - Ui.dp(64);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(10.5f));
            p.setColor(muted);
            p.setTextAlign(Paint.Align.RIGHT);
            c.drawText("CPU", cpuX, Ui.dp(16), p);
            c.drawText("RAM", ramX, Ui.dp(16), p);

            c.save();
            c.clipRect(0, hh, w, h);
            buttons.clear();
            if (closed != null && SystemClock.uptimeMillis() - closedAt < 2500) {
                p.setTextAlign(Paint.Align.LEFT);
                p.setTypeface(Ui.regular);
                p.setTextSize(Ui.dp(11.5f));
                p.setColor(0xFF34D399);
                c.drawText(closed + " kapatıldı", 0, h - Ui.dp(4), p);
                postInvalidateDelayed(500);
            }
            for (int i = 0; i < rows.size(); i++) {
                Row row = rows.get(i);
                float top = hh + i * rh - scroll, cy = top + rh / 2f;
                if (top > h || top + rh < hh) { buttons.add(new RectF()); continue; }
                boolean isArmed = row.name.equals(armed);
                // row background on alternate rows / armed
                if (isArmed) {
                    p.setColor(Ui.alpha(0xFFFF5D6C, 0.14f));
                    r.set(-Ui.dp(4), top + Ui.dp(2), w + Ui.dp(4), top + rh - Ui.dp(2));
                    c.drawRoundRect(r, Ui.corner(Ui.dp(10)), Ui.corner(Ui.dp(10)), p);
                }
                // avatar: a soft disc with the app's initial
                float av = Math.min(rh * 0.62f, Ui.dp(30));
                int col = avatarColor(row.name);
                p.setColor(Ui.alpha(col, 0.22f));
                c.drawCircle(av / 2f, cy, av / 2f, p);
                p.setColor(Ui.light ? Ui.mix(col, 0xFF000000, 0.2f) : Ui.mix(col, 0xFFFFFFFF, 0.35f));
                p.setTypeface(Ui.bold);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(av * 0.46f);
                String initial = row.name.length() > 0 ? row.name.substring(0, 1).toUpperCase(Locale.getDefault()) : "?";
                c.drawText(initial, av / 2f, cy + av * 0.16f, p);
                // name and a slim CPU bar under it
                float nx = av + Ui.dp(10), nameW = cpuX - Ui.dp(44) - nx;
                p.setTextAlign(Paint.Align.LEFT);
                p.setTypeface(Ui.bold);
                p.setTextSize(Ui.dp(13));
                p.setColor(ink);
                String label = row.count > 1 ? row.name + " (" + row.count + ")" : row.name;
                c.drawText(Ui.fit(p, label, nameW), nx, cy - Ui.dp(1), p);
                float barY = cy + Ui.dp(7), bw = Math.max(Ui.dp(30), nameW);
                p.setColor(Ui.alpha(accent, 0.15f));
                r.set(nx, barY, nx + bw, barY + Ui.dp(4));
                c.drawRoundRect(r, Ui.corner(Ui.dp(2)), Ui.corner(Ui.dp(2)), p);
                float f = (float) Math.max(0.02, Math.min(1, row.cpu / 100.0));
                p.setColor(row.cpu >= 50 ? Ui.WARN : accent);
                r.set(nx, barY, nx + bw * f, barY + Ui.dp(4));
                c.drawRoundRect(r, Ui.corner(Ui.dp(2)), Ui.corner(Ui.dp(2)), p);
                // numbers
                p.setTextAlign(Paint.Align.RIGHT);
                p.setTypeface(Ui.bold);
                p.setTextSize(Ui.dp(12.5f));
                p.setColor(row.cpu >= 50 ? Ui.WARN : ink);
                c.drawText(String.format(Locale.US, "%.1f%%", row.cpu), cpuX, cy + Ui.dp(4.5f), p);
                p.setTypeface(Ui.regular);
                p.setColor(muted);
                c.drawText(row.ram >= 1024 ? String.format(Locale.US, "%.1f GB", row.ram / 1024) : Math.round(row.ram) + " MB", ramX, cy + Ui.dp(4.5f), p);
                // close button
                RectF b = new RectF();
                if (canKill) {
                    float bwid = isArmed ? Ui.dp(64) : btn;
                    b.set(w - bwid, cy - btn / 2f, w, cy + btn / 2f);
                    float rr = Ui.corner(btn / 2f);
                    p.setColor(isArmed ? 0xFFFF5D6C : Ui.alpha(ink, 0.08f));
                    c.drawRoundRect(b, rr, rr, p);
                    if (isArmed) {
                        p.setTextAlign(Paint.Align.CENTER);
                        p.setTypeface(Ui.bold);
                        p.setTextSize(Ui.dp(12));
                        p.setColor(0xFFFFFFFF);
                        c.drawText("Kapat?", b.centerX(), b.centerY() + Ui.dp(4), p);
                        postInvalidateDelayed(250);
                    } else {
                        p.setColor(muted);
                        p.setStyle(Paint.Style.STROKE);
                        p.setStrokeWidth(Math.max(1.5f, Ui.dp(1.8f)));
                        p.setStrokeCap(Paint.Cap.ROUND);
                        float s = btn * 0.18f;
                        c.drawLine(b.centerX() - s, b.centerY() - s, b.centerX() + s, b.centerY() + s, p);
                        c.drawLine(b.centerX() + s, b.centerY() - s, b.centerX() - s, b.centerY() + s, p);
                        p.setStyle(Paint.Style.FILL);
                    }
                    // a bigger target than the drawing, for fingers
                    b.inset(-Ui.dp(8), -Ui.dp(6));
                    if (isArmed) b.left -= Ui.dp(4);
                }
                buttons.add(b);
            }
            c.restore();
            if (rows.isEmpty()) {
                p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(Ui.regular);
                p.setTextSize(Ui.dp(13));
                p.setColor(muted);
                c.drawText("Yükleniyor…", w / 2f, hh + (h - hh) / 2f, p);
            }
        }
    }
}
