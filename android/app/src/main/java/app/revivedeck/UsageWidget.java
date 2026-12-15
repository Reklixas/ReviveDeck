package app.revivedeck;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.Base64;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Uygulama Kullanımı: today's (or the week's) time at the PC as a ring by category, the five programs used most
 * with their icons and thin bars, and the daily limits. A tap switches between today and the last 7 days.
 */
final class UsageWidget extends Widgets.Widget {
    static final int[] COLORS = {0xFF4F8CFF, 0xFFB36BFF, 0xFF3DD6A3, 0xFFFFB020, 0xFF8A94A6};
    /** The programs' own icons (64 px), by program name; sent by the PC once. */
    static final Map<String, Bitmap> ICONS = new HashMap<String, Bitmap>();

    private final Face face;
    private final boolean showGoals;
    private boolean week;
    private JSONObject data;

    UsageWidget(Widgets.Host h, JSONObject s) {
        super(h, s);
        week = "week".equals(opt("range"));
        showGoals = on("goals", true);
        face = new Face(c());
        addView(face, fill());
    }

    static void putIcons(JSONObject m) {
        JSONObject icons = m.optJSONObject("icons");
        if (icons == null) return;
        Iterator<String> it = icons.keys();
        while (it.hasNext()) {
            String k = it.next();
            if (ICONS.containsKey(k)) continue;
            try {
                byte[] b = Base64.decode(icons.optString(k), Base64.DEFAULT);
                Bitmap bmp = BitmapFactory.decodeByteArray(b, 0, b.length);
                if (bmp != null) ICONS.put(k, bmp);
            } catch (Exception ignored) { }
        }
    }

    @Override void update(String type, JSONObject m) {
        if ("usageicons".equals(type)) { putIcons(m); face.invalidate(); return; }
        if (!"usage".equals(type)) return;
        data = m;
        face.invalidate();
    }

    static String hm(long s) {
        if (s < 60) return s > 0 ? "<1 dk" : "0 dk";
        if (s < 3600) return s / 60 + " dk";
        return s / 3600 + " sa " + s % 3600 / 60 + " dk";
    }

    private final class Face extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Rect src = new Rect();

        Face(Context c) {
            super(c);
            arc.setStyle(Paint.Style.STROKE);
            arc.setStrokeCap(Paint.Cap.BUTT);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                week = !week;
                if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                invalidate();
            }
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), pad = Ui.dp(14);
            p.setTextAlign(Paint.Align.LEFT);
            if (data == null || !data.optBoolean("on")) {
                p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(Ui.bold);
                p.setTextSize(Ui.dp(14));
                p.setColor(ink);
                c.drawText("Kullanım Raporu Kapalı", w / 2, h / 2 - Ui.dp(4), p);
                p.setTypeface(Ui.regular);
                p.setTextSize(Ui.dp(11.5f));
                p.setColor(muted);
                c.drawText(fit("PC ayarlarından aç: Ayarlar › Kullanım", p, w - pad * 2), w / 2, h / 2 + Ui.dp(14), p);
                return;
            }
            JSONObject rep = data.optJSONObject(week ? "week" : "today");
            if (rep == null) return;
            long total = rep.optLong("total");
            JSONArray cats = rep.optJSONArray("cats");
            JSONArray goals = showGoals ? data.optJSONArray("goals") : null;
            boolean over = data.optBoolean("over");
            boolean wide = cw >= 3 && w > h * 1.15f; // 2×2: the ring alone

            // the ring: one arc per category, the total in the middle
            float ring = wide ? Math.min(h - pad * 2, w * 0.42f) : Math.min(w, h) - pad * 2 - (h > w * 1.2f ? 0 : Ui.dp(4));
            if (!wide && h > w * 1.25f) ring = Math.min(ring, h * 0.55f);
            float cx = wide ? pad + ring / 2 : w / 2, cy = wide ? h / 2 : pad + ring / 2;
            float stroke = Math.max(Ui.dp(6), ring * 0.11f);
            r.set(cx - ring / 2 + stroke / 2, cy - ring / 2 + stroke / 2, cx + ring / 2 - stroke / 2, cy + ring / 2 - stroke / 2);
            arc.setStrokeWidth(stroke);
            arc.setColor(Ui.alpha(muted, 0.15f));
            c.drawArc(r, 0, 360, false, arc);
            float start = -90;
            for (int i = 0; cats != null && i < cats.length() && total > 0; i++) {
                float sweep = 360f * cats.optLong(i) / total;
                if (sweep <= 0) continue;
                arc.setColor(COLORS[i % COLORS.length]);
                c.drawArc(r, start, Math.max(0.5f, sweep - (sweep > 4 ? 1.5f : 0)), false, arc);
                start += sweep;
            }
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Ui.regular);
            p.setTextSize(Math.max(Ui.dp(9), ring * 0.085f));
            p.setColor(muted);
            c.drawText(week ? "7 GÜN" : "BUGÜN", cx, cy - ring * 0.13f, p);
            p.setTypeface(Ui.bold);
            String t = hm(total);
            p.setTextSize(Math.max(Ui.dp(11), ring * 0.15f));
            while (p.measureText(t) > ring - stroke * 2.6f && p.getTextSize() > Ui.dp(9)) p.setTextSize(p.getTextSize() - 1);
            p.setColor(ink);
            c.drawText(t, cx, cy + ring * 0.06f, p);
            p.setTypeface(Ui.regular);
            p.setTextSize(Math.max(Ui.dp(9), ring * 0.08f));
            if (over) {
                p.setColor(Ui.WARN);
                c.drawText("Hedef aşıldı", cx, cy + ring * 0.2f, p);
            } else if (!week) {
                p.setColor(muted);
                c.drawText("Odak " + data.optInt("focus"), cx, cy + ring * 0.2f, p);
            }
            p.setTextAlign(Paint.Align.LEFT);
            if (!wide) return;

            // the five programs used most, then the limits
            float x0 = pad * 2 + ring, x1 = w - pad, y = pad;
            JSONArray apps = rep.optJSONArray("apps");
            int goalRows = goals == null ? 0 : Math.min(goals.length(), 3);
            float goalsH = goalRows * Ui.dp(18) + (goalRows > 0 ? Ui.dp(6) : 0);
            int n = apps == null ? 0 : apps.length();
            float rowH = n == 0 ? 0 : Math.min(Ui.dp(40), (h - pad * 2 - goalsH) / n);
            long top = n > 0 ? Math.max(1, apps.optJSONObject(0).optLong("s")) : 1;
            if (n == 0) {
                p.setColor(muted);
                p.setTextSize(Ui.dp(12));
                c.drawText("Henüz kayıt yok", x0, h / 2, p);
            }
            for (int i = 0; i < n; i++) {
                if (rowH < Ui.dp(20)) break;
                JSONObject a = apps.optJSONObject(i);
                float icon = Math.min(Ui.dp(22), rowH * 0.62f);
                float mid = y + rowH * 0.42f;
                Bitmap b = ICONS.get(a.optString("key"));
                float tx = x0;
                if (b != null) {
                    src.set(0, 0, b.getWidth(), b.getHeight());
                    r.set(x0, mid - icon / 2, x0 + icon, mid + icon / 2);
                    c.drawBitmap(b, src, r, null);
                    tx += icon + Ui.dp(8);
                }
                p.setTypeface(Ui.bold);
                p.setTextSize(Ui.dp(12.5f));
                String time = hm(a.optLong("s"));
                p.setTypeface(Ui.regular);
                float tw = p.measureText(time);
                p.setColor(muted);
                p.setTextAlign(Paint.Align.RIGHT);
                c.drawText(time, x1, mid - (p.ascent() + p.descent()) / 2, p);
                p.setTextAlign(Paint.Align.LEFT);
                p.setTypeface(Ui.bold);
                p.setColor(ink);
                c.drawText(fit(a.optString("name"), p, x1 - tx - tw - Ui.dp(8)), tx, mid - (p.ascent() + p.descent()) / 2, p);
                // a thin bar under it, as long as its share of the top program
                float by = mid + icon / 2 + Ui.dp(3), bw = (x1 - tx) * a.optLong("s") / top;
                p.setColor(Ui.alpha(muted, 0.15f));
                c.drawRect(tx, by, x1, by + Ui.dp(3), p);
                p.setColor(COLORS[Math.max(0, a.optInt("cat")) % COLORS.length]);
                c.drawRect(tx, by, tx + Math.max(Ui.dp(2), bw), by + Ui.dp(3), p);
                y += rowH;
            }
            float gy = h - pad - goalsH + Ui.dp(14);
            for (int i = 0; i < goalRows; i++) {
                JSONObject g = goals.optJSONObject(i);
                boolean o = g.optBoolean("over");
                p.setTypeface(o ? Ui.bold : Ui.regular);
                p.setTextSize(Ui.dp(11.5f));
                p.setColor(o ? Ui.WARN : muted);
                String line = (o ? "⚠ " : "") + g.optString("name") + "  " + hm(g.optLong("used")) + " / " + hm(g.optLong("limit"));
                c.drawText(fit(line, p, x1 - x0), x0, gy, p);
                gy += Ui.dp(18);
            }
        }
    }

    private static String fit(String s, Paint p, float max) {
        if (p.measureText(s) <= max) return s;
        int n = p.breakText(s, true, Math.max(0, max - p.measureText("…")), null);
        return s.substring(0, Math.max(0, n)) + "…";
    }
}
