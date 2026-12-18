package app.revivedeck;

import android.content.Context;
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

/**
 * Ajan Paneli: Claude's quota rings on top, the Claude Code sessions under them (project, state, time, last tool),
 * and, when one asks, a big permission card with İzin Ver / Reddet (risky ones need "Eminim" first). Only metadata
 * reaches the tablet; with no answer the decision stays on Claude Code's own screen.
 */
final class AgentWidget extends Widgets.Widget {
    private final Face face;
    private JSONObject agents, quota;
    private String sure = "", answered = "";
    private long doneAt;

    AgentWidget(Widgets.Host h, JSONObject s) {
        super(h, s);
        face = new Face(c());
        addView(face, fill());
    }

    @Override void update(String type, JSONObject m) {
        if ("quota".equals(type)) quota = m;
        else if ("agents".equals(type)) agents = m;
        else if ("agentdone".equals(type)) {
            doneAt = SystemClock.uptimeMillis(); // the tablet buzzes from MainActivity, on any page
        } else return;
        face.invalidate();
    }

    static String elapsed(long s) {
        if (s < 60) return "<1 dk";
        if (s < 3600) return s / 60 + " dk";
        return s / 3600 + " sa " + s % 3600 / 60 + " dk";
    }

    private final class Face extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF(), allow = new RectF(), deny = new RectF();

        Face(Context c) { super(c); }

        private JSONObject pending() {
            JSONObject pd = agents == null ? null : agents.optJSONObject("pending");
            return pd == null || pd.optString("id").equals(answered) ? null : pd;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
            JSONObject pd = pending();
            if (pd == null) return true;
            String id = pd.optString("id");
            float x = e.getX(), y = e.getY();
            if (deny.contains(x, y)) {
                answered = id;
                host.send("agentok", "id", id, "allow", false);
            } else if (allow.contains(x, y)) {
                if (pd.optBoolean("risky") && !sure.equals(id)) sure = id; // first step: "Eminim"
                else { answered = id; host.send("agentok", "id", id, "allow", true); }
            } else return true;
            if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            invalidate();
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0) return;
            int accent = Ui.hue();
            final int green = 0xFF3DD6A3, amber = 0xFFFFB020;
            long since = SystemClock.uptimeMillis() - doneAt;
            if (doneAt > 0 && since < 2500) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(Ui.alpha(green, 0.2f * (1 - since / 2500f)));
                r.set(0, 0, w, h);
                c.drawRoundRect(r, Ui.dp(12), Ui.dp(12), p);
                postInvalidateDelayed(40);
            }
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(15));
            p.setColor(ink);
            c.drawText("Ajan Paneli", 0, Ui.dp(18), p);
            float y = Ui.dp(30);

            // quota rings (from the Claude usage card's data)
            JSONArray limits = quota == null || !quota.optBoolean("on") ? null : quota.optJSONArray("limits");
            if (limits != null && limits.length() > 0) {
                int n = Math.min(2, limits.length());
                float rr = Ui.dp(17), slot = w / n;
                for (int i = 0; i < n; i++) {
                    JSONObject l = limits.optJSONObject(i);
                    if (l == null) continue;
                    double pct = Math.max(0, Math.min(100, l.optDouble("percent")));
                    float cx = slot * i + Ui.dp(4) + rr, cy = y + rr;
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(Ui.dp(4));
                    p.setStrokeCap(Paint.Cap.ROUND);
                    p.setColor(Ui.alpha(ink, 0.12f));
                    c.drawCircle(cx, cy, rr, p);
                    p.setColor(pct >= 90 ? Ui.DANGER : pct >= 70 ? amber : accent);
                    r.set(cx - rr, cy - rr, cx + rr, cy + rr);
                    c.drawArc(r, -90, (float) (pct * 3.6), false, p);
                    p.setStyle(Paint.Style.FILL);
                    p.setTypeface(Ui.bold);
                    p.setTextSize(Ui.dp(10.5f));
                    p.setTextAlign(Paint.Align.CENTER);
                    p.setColor(ink);
                    c.drawText(Math.round(pct) + "%", cx, cy - (p.ascent() + p.descent()) / 2, p);
                    p.setTextAlign(Paint.Align.LEFT);
                    p.setTypeface(Ui.regular);
                    p.setTextSize(Ui.dp(12));
                    p.setColor(muted);
                    String k = l.optString("kind");
                    String label = "session".equals(k) ? "Oturum" : "weekly".equals(k) ? "Haftalık" : k;
                    c.drawText(Ui.fit(p, label, slot - rr * 2 - Ui.dp(14)), cx + rr + Ui.dp(8), cy - (p.ascent() + p.descent()) / 2, p);
                }
                y += rr * 2 + Ui.dp(10);
            }

            if (agents == null || !agents.optBoolean("linked")) {
                center(c, w, y, h, "Claude Code'a Bağlı Değil", "PC ayarları › Ajan Paneli › Claude Code'a Bağla");
                allow.setEmpty(); deny.setEmpty();
                return;
            }

            // a permission request: the big card first
            JSONObject pd = pending();
            allow.setEmpty(); deny.setEmpty();
            if (pd != null) {
                boolean risky = pd.optBoolean("risky");
                float ch = Math.min(Ui.dp(150), h - y);
                r.set(0, y, w, y + ch);
                p.setColor(Ui.alpha(risky ? Ui.DANGER : amber, 0.16f));
                c.drawRoundRect(r, Ui.dp(12), Ui.dp(12), p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Ui.dp(1.5f));
                p.setColor(Ui.alpha(risky ? Ui.DANGER : amber, 0.7f));
                c.drawRoundRect(r, Ui.dp(12), Ui.dp(12), p);
                p.setStyle(Paint.Style.FILL);
                float pad = Ui.dp(12), ty = y + Ui.dp(24);
                p.setTypeface(Ui.bold);
                p.setTextSize(Ui.dp(14));
                p.setColor(ink);
                c.drawText(Ui.fit(p, (risky ? "Riskli İşlem · " : "İzin İsteği · ") + pd.optString("project"), w - pad * 2), pad, ty, p);
                String summary = pd.isNull("summary") ? "" : pd.optString("summary");
                p.setTypeface(Ui.regular);
                p.setTextSize(Ui.dp(13));
                p.setColor(muted);
                c.drawText(Ui.fit(p, pd.optString("tool") + (summary.length() > 0 ? ": " + summary : ""), w - pad * 2), pad, ty + Ui.dp(22), p);
                // time left before Claude Code's own dialog takes over
                long left = pd.optLong("at") + pd.optLong("timeout", 60) - System.currentTimeMillis() / 1000;
                float frac = Math.max(0, Math.min(1, left / (float) pd.optLong("timeout", 60)));
                r.set(pad, ty + Ui.dp(34), w - pad, ty + Ui.dp(38));
                p.setColor(Ui.alpha(ink, 0.1f));
                c.drawRoundRect(r, Ui.dp(2), Ui.dp(2), p);
                r.right = pad + (w - pad * 2) * frac;
                p.setColor(risky ? Ui.DANGER : amber);
                c.drawRoundRect(r, Ui.dp(2), Ui.dp(2), p);
                if (left > 0) postInvalidateDelayed(1000);
                float bh = Ui.dp(40), by = y + ch - bh - pad, bw = (w - pad * 3) / 2;
                deny.set(pad, by, pad + bw, by + bh);
                allow.set(pad * 2 + bw, by, pad * 2 + bw * 2, by + bh);
                button(c, deny, "Reddet", Ui.alpha(ink, 0.12f), ink);
                boolean step2 = !risky || sure.equals(pd.optString("id"));
                button(c, allow, step2 ? "İzin Ver" : "Eminim", risky ? Ui.DANGER : green, 0xFFFFFFFF);
                y += ch + Ui.dp(10);
            }

            // sessions
            JSONArray ss = agents.optJSONArray("sessions");
            if (ss == null || ss.length() == 0) {
                if (pd == null) center(c, w, y, h, "Açık Oturum Yok", "Claude Code'da bir oturum başlayınca burada görünür");
                return;
            }
            long now = agents.optLong("now", System.currentTimeMillis() / 1000);
            float rh = Ui.dp(46);
            for (int i = 0; i < ss.length() && y + rh <= h + 1; i++) {
                JSONObject s = ss.optJSONObject(i);
                if (s == null) continue;
                String st = s.optString("state");
                int col = "done".equals(st) ? green : "waiting".equals(st) ? amber : "error".equals(st) ? Ui.DANGER : accent;
                String label = "done".equals(st) ? "Bitti" : "waiting".equals(st) ? "İzin Bekliyor" : "error".equals(st) ? "Hata" : "Çalışıyor";
                r.set(0, y, w, y + rh - Ui.dp(6));
                p.setColor(Ui.alpha(col, "done".equals(st) ? 0.18f : 0.1f));
                c.drawRoundRect(r, Ui.dp(10), Ui.dp(10), p);
                float cy = r.centerY();
                p.setColor(col);
                c.drawCircle(Ui.dp(14), cy, Ui.dp(5), p);
                p.setTextAlign(Paint.Align.RIGHT);
                p.setTypeface(Ui.regular);
                p.setTextSize(Ui.dp(12));
                p.setColor(muted);
                String time = elapsed(Math.max(0, now - s.optLong("started")));
                c.drawText(time, w - Ui.dp(10), cy - Ui.dp(2), p);
                float timeW = p.measureText(time);
                p.setTextAlign(Paint.Align.LEFT);
                p.setTypeface(Ui.bold);
                p.setTextSize(Ui.dp(13.5f));
                p.setColor(ink);
                c.drawText(Ui.fit(p, s.optString("project"), w - Ui.dp(30) - timeW - Ui.dp(16)), Ui.dp(28), cy - Ui.dp(2), p);
                String tool = s.isNull("tool") ? "" : s.optString("tool");
                p.setTypeface(Ui.regular);
                p.setTextSize(Ui.dp(11.5f));
                p.setColor(col);
                c.drawText(Ui.fit(p, label + (tool.length() > 0 && !"done".equals(st) ? " · " + tool : ""), w - Ui.dp(40)), Ui.dp(28), cy + Ui.dp(13), p);
                y += rh;
            }
        }

        private void button(Canvas c, RectF b, String text, int fill, int fg) {
            p.setColor(fill);
            c.drawRoundRect(b, Ui.dp(10), Ui.dp(10), p);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(14));
            p.setColor(fg);
            c.drawText(text, b.centerX(), b.centerY() - (p.ascent() + p.descent()) / 2, p);
            p.setTextAlign(Paint.Align.LEFT);
        }

        private void center(Canvas c, float w, float top, float h, String title, String sub) {
            float cy = (top + h) / 2;
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(14));
            p.setColor(ink);
            c.drawText(Ui.fit(p, title, w - Ui.dp(8)), w / 2, cy - Ui.dp(2), p);
            p.setTypeface(Ui.regular);
            p.setTextSize(Ui.dp(11.5f));
            p.setColor(muted);
            c.drawText(Ui.fit(p, sub, w - Ui.dp(8)), w / 2, cy + Ui.dp(16), p);
            p.setTextAlign(Paint.Align.LEFT);
        }
    }
}
