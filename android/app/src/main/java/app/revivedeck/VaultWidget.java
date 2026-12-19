package app.revivedeck;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Şifreler: the PC's password vault. Locked, it shows a 3 × 3 pattern pad; the PC checks the pattern. Open, a list of
 * titles and user names; a tap on one shows "Göster" (the password here for 10 seconds). It locks itself after the
 * PC's auto-lock time without a touch, when the page changes and when the screen goes off.
 */
final class VaultWidget extends Widgets.Widget {
    private final Face face;
    private boolean has = true, open, asked;
    private JSONArray items = new JSONArray();
    private String err = "";
    private int errValue;
    private long errUntil, lastTouch, autolockMs = 60_000;
    private int selected = -1;
    private String shownId = "", shownPw = "";
    private long shownUntil;

    VaultWidget(Widgets.Host h, JSONObject s) {
        super(h, s);
        face = new Face(c());
        addView(face, fill());
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!asked) { asked = true; host.send("vault", "a", "state"); }
    }

    /** A page change or a rebuild: the vault closes. */
    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (open) host.send("vault", "a", "lock");
        forget();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility != VISIBLE && open) { host.send("vault", "a", "lock"); forget(); face.invalidate(); }
    }

    private void forget() {
        open = false;
        items = new JSONArray();
        selected = -1;
        shownId = shownPw = "";
    }

    @Override void update(String type, JSONObject m) {
        if ("vault".equals(type)) {
            has = m.optBoolean("has", true);
            boolean was = open;
            open = m.optBoolean("open");
            autolockMs = Math.max(15, m.optInt("autolock", 60)) * 1000L;
            JSONArray a = m.optJSONArray("items");
            items = open && a != null ? a : new JSONArray();
            if (!open) { selected = -1; shownId = shownPw = ""; }
            if (open && !was) { lastTouch = SystemClock.uptimeMillis(); face.scroll = 0; }
            String e = m.isNull("err") ? "" : m.optString("err");
            if (e.length() > 0) { err = e; errValue = m.optInt("value"); errUntil = SystemClock.uptimeMillis() + 4000; }
            face.invalidate();
        } else if ("vaultpw".equals(type)) {
            shownId = m.optString("id");
            shownPw = m.optString("pw");
            shownUntil = SystemClock.uptimeMillis() + 10_000;
            face.invalidate();
        }
    }

    @Override void tick() {
        long now = SystemClock.uptimeMillis();
        if (open && now - lastTouch > autolockMs) { host.send("vault", "a", "lock"); forget(); }
        if (shownPw.length() > 0 && now > shownUntil) shownId = shownPw = "";
        face.invalidate();
    }

    private final class Face extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF(), lockBtn = new RectF(), bShow = new RectF();
        private final Path path = new Path();
        private final float[] dx = new float[9], dy = new float[9];
        private final List<Integer> seq = new ArrayList<Integer>();
        private float px, py, downY, downScroll, dotR, step = 1;
        private boolean drawing, dragged;
        float scroll;

        Face(Context c) {
            super(c);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
        }

        private float headH() { return Ui.dp(34); }
        private float rowH() { return Ui.dp(50); }
        private float openH() { return Ui.dp(96); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY();
            lastTouch = SystemClock.uptimeMillis();
            if (!open) return pad(e, x, y);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downY = y; downScroll = scroll; dragged = false;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.abs(y - downY) > Ui.dp(8)) dragged = true;
                    if (dragged) { scroll = clampScroll(downScroll - (y - downY)); invalidate(); }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!dragged) tap(x, y);
                    return true;
            }
            return true;
        }

        private float contentH() { return items.length() * rowH() + (selected >= 0 ? openH() - rowH() : 0); }
        private float clampScroll(float s) { return Math.max(0, Math.min(s, Math.max(0, contentH() - (getHeight() - headH())))); }

        private void tap(float x, float y) {
            if (lockBtn.contains(x, y)) { host.send("vault", "a", "lock"); forget(); haptic(); invalidate(); return; }
            if (selected >= 0) {
                String id = items.optJSONObject(selected) == null ? "" : items.optJSONObject(selected).optString("id");
                if (bShow.contains(x, y)) {
                    if (shownId.equals(id)) shownId = shownPw = "";
                    else host.send("vault", "a", "show", "id", id);
                    haptic(); invalidate(); return;
                }
            }
            if (y < headH()) return;
            // which row: rows above the open one are one row high
            float cy = y - headH() + scroll;
            int i = 0;
            float top = 0;
            for (; i < items.length(); i++) {
                float hgt = i == selected ? openH() : rowH();
                if (cy < top + hgt) break;
                top += hgt;
            }
            if (i >= items.length()) return;
            selected = selected == i ? -1 : i;
            shownId = shownPw = "";
            haptic();
            scroll = clampScroll(scroll);
            invalidate();
        }

        private void haptic() { if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); }

        /**
         * Samples the stroke from the last point to (x, y) so a fast move cannot skip a dot, and joins a dot jumped over
         * between two others. The PC's pad (vault.js) uses the same rules and radius (0.3 of the dot spacing).
         */
        private void hitLine(float x, float y) {
            int n = Math.max(1, (int) Math.ceil(Math.hypot(x - px, y - py) / (step * 0.075f)));
            for (int s = 1; s <= n; s++) {
                float sx = px + (x - px) * s / n, sy = py + (y - py) * s / n;
                for (int i = 0; i < 9; i++) if (!seq.contains(i) && Math.hypot(dx[i] - sx, dy[i] - sy) < step * 0.3f) join(i);
            }
            px = x; py = y;
        }

        private void join(int i) {
            if (!seq.isEmpty()) {
                int last = seq.get(seq.size() - 1);
                if ((last + i) % 2 == 0 && (last / 3 + i / 3) % 2 == 0 && (last % 3 + i % 3) % 2 == 0 && !seq.contains((last + i) / 2)) seq.add((last + i) / 2);
            }
            seq.add(i);
            haptic();
        }

        /** The pattern pad: dots joined by dragging, sent to the PC on lift (4 dots or more). */
        private boolean pad(MotionEvent e, float x, float y) {
            if (!has) return true;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    seq.clear(); drawing = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    px = x; py = y;
                    hitLine(x, y);
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!drawing) return true;
                    for (int k = 0; k < e.getHistorySize(); k++) hitLine(e.getHistoricalX(k), e.getHistoricalY(k));
                    hitLine(x, y);
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    drawing = false;
                    if (seq.size() >= 4) {
                        StringBuilder b = new StringBuilder();
                        for (int i : seq) { if (b.length() > 0) b.append(','); b.append(i); }
                        host.send("vault", "a", "unlock", "p", b.toString());
                    } else if (!seq.isEmpty()) { err = "short"; errUntil = SystemClock.uptimeMillis() + 2500; }
                    seq.clear();
                    invalidate();
                    return true;
            }
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0) return;
            int accent = Ui.hue();
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(15));
            p.setColor(ink);
            float is = Ui.dp(18);
            if (Icons.has("lock")) { p.setColor(open ? accent : muted); Icons.draw(c, "lock", is / 2, Ui.dp(12), is, p); p.setColor(ink); }
            c.drawText("Şifreler", is + Ui.dp(8), Ui.dp(18), p);
            lockBtn.setEmpty(); bShow.setEmpty();

            if (!has) { center(c, w, h, "Desen Belirlenmedi", "PC: Şifreler › Desen Belirle"); return; }
            if (!open) { drawPad(c, w, h, accent); return; }

            // header: the lock button and the time left before it locks itself
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(12.5f));
            String lk = "Kilitle";
            float lw = p.measureText(lk) + Ui.dp(22);
            lockBtn.set(w - lw, 0, w, Ui.dp(26));
            p.setColor(Ui.alpha(accent, 0.16f));
            c.drawRoundRect(lockBtn, Ui.dp(13), Ui.dp(13), p);
            p.setColor(Ui.light ? Ui.deep(accent) : accent);
            p.setTextAlign(Paint.Align.CENTER);
            c.drawText(lk, lockBtn.centerX(), lockBtn.centerY() - (p.ascent() + p.descent()) / 2, p);
            long left = Math.max(0, (autolockMs - (SystemClock.uptimeMillis() - lastTouch)) / 1000);
            p.setTypeface(Ui.regular);
            p.setTextSize(Ui.dp(11));
            p.setColor(muted);
            p.setTextAlign(Paint.Align.RIGHT);
            c.drawText(left + " sn", lockBtn.left - Ui.dp(8), lockBtn.centerY() - (p.ascent() + p.descent()) / 2, p);
            p.setTextAlign(Paint.Align.LEFT);

            if (items.length() == 0) { center(c, w, h, "Kayıt Yok", "PC: Şifreler"); return; }
            c.save();
            c.clipRect(0, headH(), w, h);
            float y = headH() - scroll;
            for (int i = 0; i < items.length(); i++) {
                JSONObject it = items.optJSONObject(i);
                boolean sel = i == selected;
                float hgt = sel ? openH() : rowH();
                if (y + hgt >= headH() && y <= h && it != null) row(c, it, sel, y, w, hgt, accent);
                y += hgt;
            }
            c.restore();
            // a thin scroll bar on the right when the list is longer than the card
            float view = h - headH(), all = contentH();
            if (all > view + 1) {
                float th = Math.max(Ui.dp(24), view * view / all), ty = headH() + (view - th) * (scroll / (all - view)), bw = Ui.dp(3);
                p.setColor(Ui.alpha(ink, 0.10f));
                r.set(w - bw, headH(), w, h);
                c.drawRoundRect(r, bw, bw, p);
                p.setColor(Ui.alpha(accent, 0.75f));
                r.set(w - bw, ty, w, ty + th);
                c.drawRoundRect(r, bw, bw, p);
            }
        }

        private void row(Canvas c, JSONObject it, boolean sel, float y, float w, float hgt, int accent) {
            r.set(0, y + Ui.dp(2), w - Ui.dp(8), y + hgt - Ui.dp(2));
            p.setColor(sel ? Ui.alpha(accent, 0.12f) : Ui.alpha(ink, 0.05f));
            c.drawRoundRect(r, Ui.dp(10), Ui.dp(10), p);
            float tx = Ui.dp(12), top = y + Ui.dp(2);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(14));
            p.setColor(ink);
            c.drawText(Ui.fit(p, it.optString("title"), w - tx * 2 - Ui.dp(8)), tx, top + Ui.dp(20), p);
            p.setTypeface(Ui.regular);
            p.setTextSize(Ui.dp(12));
            p.setColor(muted);
            boolean showing = shownPw.length() > 0 && shownId.equals(it.optString("id"));
            String sub = showing ? shownPw : it.optString("user");
            if (showing) { p.setColor(Ui.light ? Ui.deep(accent) : accent); p.setTypeface(Ui.bold); }
            c.drawText(Ui.fit(p, sub, w - tx * 2 - Ui.dp(8)), tx, top + Ui.dp(38), p);
            if (!sel) return;
            float bh = Ui.dp(34), by = y + hgt - bh - Ui.dp(10);
            bShow.set(tx, by, w - Ui.dp(8) - tx, by + bh);
            button(c, bShow, showing ? "Gizle" : "Göster", accent, true);
        }

        private void button(Canvas c, RectF b, String text, int accent, boolean strong) {
            p.setColor(strong ? accent : Ui.alpha(accent, 0.18f));
            c.drawRoundRect(b, Ui.dp(10), Ui.dp(10), p);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(12.5f));
            p.setColor(strong ? (Ui.lum(accent) > 0.6f ? 0xFF101317 : 0xFFFFFFFF) : (Ui.light ? Ui.deep(accent) : ink));
            c.drawText(Ui.fit(p, text, b.width() - Ui.dp(8)), b.centerX(), b.centerY() - (p.ascent() + p.descent()) / 2, p);
            p.setTextAlign(Paint.Align.LEFT);
        }

        private void drawPad(Canvas c, float w, float h, int accent) {
            float top = headH() + Ui.dp(4), bottom = h - Ui.dp(22);
            float size = Math.min(w, bottom - top);
            step = Math.max(1, size / 3f);
            float ox = (w - size) / 2f, oy = top + (bottom - top - size) / 2f;
            dotR = Math.max(Ui.dp(6), step * 0.1f);
            for (int i = 0; i < 9; i++) { dx[i] = ox + step * (i % 3 + 0.5f); dy[i] = oy + step * (i / 3 + 0.5f); }
            if (!seq.isEmpty()) {
                path.reset();
                for (int k = 0; k < seq.size(); k++) { int i = seq.get(k); if (k == 0) path.moveTo(dx[i], dy[i]); else path.lineTo(dx[i], dy[i]); }
                if (drawing) path.lineTo(px, py);
                line.setColor(Ui.alpha(accent, 0.8f));
                line.setStrokeWidth(dotR * 0.7f);
                c.drawPath(path, line);
            }
            for (int i = 0; i < 9; i++) {
                boolean on = seq.contains(i);
                p.setColor(on ? accent : Ui.alpha(ink, 0.25f));
                c.drawCircle(dx[i], dy[i], on ? dotR * 1.25f : dotR, p);
            }
            String note;
            int col = muted;
            if (SystemClock.uptimeMillis() < errUntil) {
                col = Ui.DANGER;
                note = "wait".equals(err) ? "Çok fazla deneme · " + errValue + " sn bekle" : "short".equals(err) ? "En az 4 nokta birleştir"
                        : "error".equals(err) ? "Kasa açılamadı" : "Yanlış desen · " + errValue + " deneme kaldı";
                postInvalidateDelayed(500);
            } else note = "Açmak için deseni çiz";
            p.setTypeface(Ui.regular);
            p.setTextSize(Ui.dp(12));
            p.setColor(col);
            p.setTextAlign(Paint.Align.CENTER);
            c.drawText(Ui.fit(p, note, w - Ui.dp(8)), w / 2, h - Ui.dp(6), p);
            p.setTextAlign(Paint.Align.LEFT);
        }

        private void center(Canvas c, float w, float h, String title, String sub) {
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(14));
            p.setColor(ink);
            c.drawText(Ui.fit(p, title, w - Ui.dp(8)), w / 2, h / 2, p);
            p.setTypeface(Ui.regular);
            p.setTextSize(Ui.dp(11.5f));
            p.setColor(muted);
            c.drawText(Ui.fit(p, sub, w - Ui.dp(8)), w / 2, h / 2 + Ui.dp(18), p);
            p.setTextAlign(Paint.Align.LEFT);
        }
    }
}
