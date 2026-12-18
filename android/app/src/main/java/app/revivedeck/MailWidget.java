package app.revivedeck;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Posta Kutusu: one row per mail account in its own colour with its unread count; a star (and, when the card asks,
 * the sender's name) when an important sender wrote. New important mail makes the card glow softly for half a
 * minute and buzz once, except in the quiet hours. 1×1 shows the total in a big badge. A tap opens the account's
 * web mail on the PC. Mail content never reaches the tablet: the PC only asks the server for counts.
 */
final class MailWidget extends Widgets.Widget {
    /** Important counts already buzzed for, by account, so a page change or a new card does not buzz again. */
    private static final Map<String, Integer> seenStars = new HashMap<String, Integer>();

    private final Face face;
    private final List<String> only = new ArrayList<String>();
    private final List<JSONObject> rows = new ArrayList<JSONObject>();
    private boolean loaded;
    private long glowUntil;

    MailWidget(Widgets.Host h, JSONObject s) {
        super(h, s);
        for (String n : opt("accounts").split(",")) if (n.trim().length() > 0) only.add(n.trim().toLowerCase());
        face = new Face(c());
        addView(face, fill());
    }

    @Override void update(String type, JSONObject m) {
        if (!"mail".equals(type)) return;
        loaded = true;
        rows.clear();
        boolean fresh = false;
        JSONArray a = m.optJSONArray("accounts");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject r = a.optJSONObject(i);
            if (r == null || (!only.isEmpty() && !only.contains(r.optString("name").toLowerCase()))) continue;
            rows.add(r);
            String id = r.optString("id");
            int star = r.optInt("star");
            Integer before = seenStars.get(id);
            if (before != null && star > before) fresh = true;
            if (before == null && star > 0 && !r.optBoolean("wait")) fresh = true;
            seenStars.put(id, star);
        }
        if (fresh && !m.optBoolean("quiet")) {
            glowUntil = SystemClock.uptimeMillis() + 30000;
            if (Ui.haptics) face.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        }
        face.invalidate();
    }

    private static int color(String hex) {
        try { return Color.parseColor(hex); } catch (Exception e) { return 0xFF4F8CFF; }
    }

    private final class Face extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final List<RectF> hits = new ArrayList<RectF>();

        Face(Context c) { super(c); }

        private boolean small() { return cw < 2 || ch < 2; }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
            String id = null;
            if (small()) {
                for (JSONObject row : rows) if (row.optInt("unread") > 0) { id = row.optString("id"); break; }
                if (id == null && !rows.isEmpty()) id = rows.get(0).optString("id");
            } else {
                for (int i = 0; i < hits.size() && i < rows.size(); i++) if (hits.get(i).contains(e.getX(), e.getY())) id = rows.get(i).optString("id");
            }
            if (id == null) return true;
            if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            host.send("mailopen", "id", id);
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0) return;
            int accent = Ui.hue();
            long left = glowUntil - SystemClock.uptimeMillis();
            if (left > 0) {
                // a slow, soft breathing glow
                float k = 0.5f + 0.5f * (float) Math.sin(SystemClock.uptimeMillis() / 400.0);
                p.setStyle(Paint.Style.FILL);
                p.setColor(Ui.alpha(0xFFFFC23D, (0.06f + 0.12f * k) * Math.min(1f, left / 3000f)));
                r.set(0, 0, w, h);
                c.drawRoundRect(r, Ui.dp(12), Ui.dp(12), p);
                postInvalidateDelayed(50);
            }
            p.setStyle(Paint.Style.FILL);
            int total = 0, stars = 0;
            for (JSONObject row : rows) { total += row.optInt("unread"); stars += row.optInt("star"); }
            if (!loaded || rows.isEmpty()) {
                if (small()) {
                    p.setColor(Ui.alpha(muted, 0.6f));
                    if (Icons.has("mail")) Icons.draw(c, "mail", w / 2, h / 2, Math.min(w, h) * 0.42f, p);
                    return;
                }
                center(c, w, h, loaded ? "Posta Hesabı Yok" : "Posta Kutusu", "PC ayarlarından ekle: Ayarlar › Posta");
                return;
            }
            if (small()) {
                float s = Math.min(w, h);
                p.setColor(total > 0 ? accent : muted);
                if (Icons.has("mail")) Icons.draw(c, "mail", w / 2, h / 2 - s * 0.06f, s * 0.42f, p);
                if (total > 0) {
                    String n = total > 999 ? "999+" : String.valueOf(total);
                    p.setTypeface(Ui.bold);
                    p.setTextSize(s * 0.2f);
                    float bw = Math.max(s * 0.34f, p.measureText(n) + s * 0.14f), bh = s * 0.3f;
                    float bx = w / 2 + s * 0.2f, by = h / 2 - s * 0.24f;
                    r.set(bx - bw / 2, by - bh / 2, bx + bw / 2, by + bh / 2);
                    p.setColor(stars > 0 ? 0xFFFFB020 : Ui.DANGER);
                    c.drawRoundRect(r, bh / 2, bh / 2, p);
                    p.setColor(0xFFFFFFFF);
                    p.setTextAlign(Paint.Align.CENTER);
                    c.drawText(n, bx, by - (p.ascent() + p.descent()) / 2, p);
                }
                return;
            }
            // header
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(15));
            p.setColor(ink);
            c.drawText("Posta Kutusu", 0, Ui.dp(18), p);
            p.setTextAlign(Paint.Align.RIGHT);
            p.setTypeface(Ui.regular);
            p.setTextSize(Ui.dp(12.5f));
            p.setColor(muted);
            c.drawText(total == 0 ? "Okunmamış Yok" : total + " Okunmamış", w, Ui.dp(18), p);

            float top = Ui.dp(30), gap = Ui.dp(6);
            int n = rows.size();
            float rh = Math.min(Ui.dp(52), (h - top - gap * (n - 1)) / n);
            hits.clear();
            for (int i = 0; i < n; i++) {
                JSONObject row = rows.get(i);
                float y = top + i * (rh + gap);
                int col = color(row.optString("color"));
                r.set(0, y, w, y + rh);
                hits.add(new RectF(r));
                p.setColor(Ui.alpha(col, 0.14f));
                c.drawRoundRect(r, Ui.dp(10), Ui.dp(10), p);
                p.setColor(col);
                r.set(0, y, Ui.dp(5), y + rh);
                c.drawRoundRect(r, Ui.dp(3), Ui.dp(3), p);
                float cy = y + rh / 2;
                String err = row.isNull("err") ? "" : row.optString("err");
                String from = row.isNull("from") ? "" : row.optString("from");
                int unread = row.optInt("unread"), star = row.optInt("star");
                // count on the right
                p.setTextAlign(Paint.Align.RIGHT);
                p.setTypeface(Ui.bold);
                p.setTextSize(Math.min(Ui.dp(22), rh * 0.48f));
                p.setColor(err.length() > 0 ? muted : unread > 0 ? ink : Ui.alpha(ink, 0.4f));
                String count = err.length() > 0 ? "!" : row.optBoolean("wait") ? "…" : String.valueOf(unread);
                float cx = w - Ui.dp(12);
                c.drawText(count, cx, cy - (p.ascent() + p.descent()) / 2, p);
                float countW = p.measureText(count);
                float nameRight = cx - countW - Ui.dp(10);
                if (star > 0) {
                    p.setColor(0xFFFFB020);
                    float ss = Ui.dp(16);
                    if (Icons.has("star")) Icons.draw(c, "star", nameRight - ss / 2, cy, ss, p);
                    nameRight -= ss + Ui.dp(6);
                }
                String sub = err.length() > 0 ? err : from.length() > 0 ? "★ " + from : "";
                p.setTextAlign(Paint.Align.LEFT);
                p.setTypeface(Ui.bold);
                p.setTextSize(Ui.dp(14));
                p.setColor(ink);
                float tx = Ui.dp(16);
                c.drawText(Ui.fit(p, row.optString("name"), nameRight - tx), tx, sub.length() > 0 && rh > Ui.dp(40) ? cy - Ui.dp(3) : cy - (p.ascent() + p.descent()) / 2, p);
                if (sub.length() > 0 && rh > Ui.dp(40)) {
                    p.setTypeface(Ui.regular);
                    p.setTextSize(Ui.dp(11.5f));
                    p.setColor(err.length() > 0 ? Ui.DANGER : muted);
                    c.drawText(Ui.fit(p, sub, nameRight - tx), tx, cy + Ui.dp(14), p);
                }
            }
        }

        private void center(Canvas c, float w, float h, String title, String sub) {
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(14));
            p.setColor(ink);
            c.drawText(Ui.fit(p, title, w - Ui.dp(8)), w / 2, h / 2 - Ui.dp(2), p);
            p.setTypeface(Ui.regular);
            p.setTextSize(Ui.dp(11.5f));
            p.setColor(muted);
            c.drawText(Ui.fit(p, sub, w - Ui.dp(8)), w / 2, h / 2 + Ui.dp(16), p);
        }
    }
}
