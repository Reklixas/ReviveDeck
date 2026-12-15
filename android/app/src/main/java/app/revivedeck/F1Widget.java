package app.revivedeck;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Formula 1: the Grand Prix of the week. During a session the order (as many rows as fit); before it the weekend's
 * sessions with the next one marked and a countdown; after the race the podium; off-season the last podium and the
 * first race of the next season.
 */
final class F1Widget extends Widgets.Widget {
    private static final int RED = 0xFFE10600;
    private final Board board;
    private final Sports.Backdrop backdrop;

    F1Widget(Widgets.Host h, JSONObject s) {
        super(h, s);
        // carbon fibre drawn by the board itself, under everything
        setBackgroundDrawable(null);
        setPadding(0, 0, 0, 0);
        backdrop = new Sports.Backdrop(Sports.F1, radius);
        board = new Board();
        addView(board, fill());
    }

    @Override void update(String type, JSONObject m) { if ("f1".equals(type)) board.show(m); }

    @Override void tick() { board.invalidate(); }

    private final class Board extends View {
        private JSONObject state;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Board() { super(F1Widget.this.getContext()); Ui.soft(this); }

        void show(JSONObject m) { state = m; invalidate(); }

        @Override protected void onDraw(Canvas c) {
            if (getWidth() <= 0 || getHeight() <= 0) return;
            backdrop.setBounds(0, 0, getWidth(), getHeight());
            backdrop.draw(c);
            int p = Ui.dp(12);
            c.save();
            c.translate(p, p);
            content(c, getWidth() - 2 * p, getHeight() - 2 * p);
            c.restore();
        }

        private void content(Canvas c, float w, float h) {
            float head = Math.min(Ui.dp(40), Math.max(Ui.dp(30), h * 0.22f));
            // header: a red F1 mark, the Grand Prix, the status pill
            ink.setTypeface(Ui.bold);
            ink.setTextAlign(Paint.Align.LEFT);
            float markH = Math.min(Ui.dp(18), head * 0.5f);
            fill.setColor(RED);
            r.set(0, (head - markH) / 2 - Ui.dp(6), markH * 1.6f, (head + markH) / 2 - Ui.dp(6));
            c.drawRoundRect(r, Ui.corner(Ui.dp(3)), Ui.corner(Ui.dp(3)), fill);
            ink.setColor(0xFFFFFFFF);
            ink.setTextSize(markH * 0.7f);
            ink.setTextAlign(Paint.Align.CENTER);
            c.drawText("F1", r.centerX(), r.centerY() - (ink.ascent() + ink.descent()) / 2, ink);
            ink.setTextAlign(Paint.Align.LEFT);
            if (state == null || !state.optBoolean("ok")) {
                text(c, c().getString(R.string.fb_loading), 0, head + Ui.dp(10), w, Ui.dp(14), Sports.MUTED, false);
                return;
            }
            boolean over = state.optBoolean("seasonOver");
            String live = str(state, "live");
            String gp = over ? c().getString(R.string.f1_season_over) : str(state, "gp");
            String pill = live.length() > 0 ? live : over ? "" : nextSessionLabel();
            // narrow: the pill goes under the name, so the name is not cut
            boolean narrow = w < Ui.dp(250);
            float y = head;
            float pillW = 0;
            if (pill.length() > 0) {
                int col = live.length() > 0 ? RED : Sports.accent(Sports.F1);
                if (narrow) {
                    pill(c, w, y - Ui.dp(4), Ui.dp(22), pill, col, live.length() > 0);
                    y += Ui.dp(24);
                } else pillW = pill(c, w, (head - Ui.dp(22)) / 2 - Ui.dp(6), Ui.dp(22), pill, col, live.length() > 0);
            }
            float tx = markH * 1.6f + Ui.dp(8);
            text(c, gp, tx, (head - markH) / 2 - Ui.dp(6), w - tx - pillW - Ui.dp(8), markH, Sports.TEXT, true);

            JSONArray order = state.optJSONArray("order");
            JSONArray sessions = state.optJSONArray("sessions");
            if (live.length() > 0 && order != null && order.length() > 0) rows(c, order, y, w, h, false);
            else if (!over && sessions != null && sessions.length() > 0 && hasUpcoming(sessions)) sessionList(c, sessions, y, w, h);
            else if (order != null && order.length() > 0) {
                // podium (after the race, and off-season), then the next season's first race
                float bottom = h;
                if (over && str(state, "nextGp").length() > 0) {
                    float lh = Ui.dp(16);
                    bottom = h - lh - Ui.dp(4);
                    text(c, c().getString(R.string.f1_next_season, str(state, "nextGp"), str(state, "nextWhen")), 0, bottom + Ui.dp(4), w, lh * 0.8f, Sports.MUTED, false);
                }
                rows(c, order, y, w, bottom, true);
            } else text(c, c().getString(R.string.f1_nothing), 0, y + Ui.dp(8), w, Ui.dp(14), Sports.MUTED, false);
        }

        private boolean hasUpcoming(JSONArray s) {
            for (int i = 0; i < s.length(); i++) if ("pre".equals(s.optJSONObject(i).optString("state"))) return true;
            return false;
        }

        /** "Yarış · 2 g 4 sa": the next session and how long until it. */
        private String nextSessionLabel() {
            JSONArray s = state.optJSONArray("sessions");
            if (s == null) return "";
            for (int i = 0; i < s.length(); i++) {
                JSONObject x = s.optJSONObject(i);
                if (x.optBoolean("next")) {
                    long left = x.optLong("start") - System.currentTimeMillis();
                    return left > 0 ? Widgets.duration(c(), left) : x.optString("name");
                }
            }
            return "";
        }

        /** The weekend: a row per session, the next one in the style's colour, the finished ones faint. */
        private void sessionList(Canvas c, JSONArray s, float y, float w, float h) {
            int n = s.length();
            float rowH = Math.max(Ui.dp(18), Math.min(Ui.dp(30), (h - y) / n));
            int fit = (int) Math.max(1, (h - y) / rowH);
            int first = 0;
            // when not all fit, start so that the next session is in view
            for (int i = 0; i < n; i++) if (s.optJSONObject(i).optBoolean("next")) { first = Math.max(0, Math.min(i - 1, n - fit)); break; }
            for (int i = first; i < Math.min(n, first + fit); i++) {
                JSONObject x = s.optJSONObject(i);
                boolean next = x.optBoolean("next"), done = "post".equals(x.optString("state")), now = "in".equals(x.optString("state"));
                float top = y + (i - first) * rowH;
                if (next || now) {
                    fill.setColor(Ui.alpha(now ? RED : Sports.accent(Sports.F1), 0.16f));
                    r.set(-Ui.dp(6), top + Ui.dp(1), w + Ui.dp(6), top + rowH - Ui.dp(1));
                    c.drawRoundRect(r, Ui.corner(Ui.dp(8)), Ui.corner(Ui.dp(8)), fill);
                }
                int col = done ? Ui.alpha(Sports.TEXT, 0.4f) : Sports.TEXT;
                float size = Math.min(Ui.dp(14), rowH * 0.5f);
                text(c, x.optString("name"), 0, top + (rowH - size) / 2, w * 0.5f, size, col, next || now);
                rightText(c, x.optString("when"), w, top + (rowH - size) / 2, w * 0.5f, size, next ? Sports.accent(Sports.F1) : done ? Ui.alpha(Sports.MUTED, 0.6f) : Sports.MUTED);
            }
        }

        /** The order: position, driver, team; the podium with gold, silver and bronze. */
        private void rows(Canvas c, JSONArray o, float y, float w, float h, boolean podium) {
            int n = podium ? Math.min(3, o.length()) : o.length();
            float rowH = Math.max(Ui.dp(20), Math.min(podium ? Ui.dp(40) : Ui.dp(28), (h - y) / Math.max(1, Math.min(n, podium ? 3 : 10))));
            int fit = (int) Math.max(1, (h - y) / rowH);
            if (podium && str(state, "orderOf").length() > 0 && fit > n) {
                text(c, str(state, "orderOf"), 0, y + Ui.dp(2), w, Ui.dp(11), Sports.MUTED, false);
                y += Ui.dp(18);
                fit = (int) Math.max(1, (h - y) / rowH);
            }
            int[] medal = {0xFFFFC83D, 0xFFC9D1DB, 0xFFD58A4A};
            for (int i = 0; i < Math.min(n, fit); i++) {
                JSONObject d = o.optJSONObject(i);
                float top = y + i * rowH, size = Math.min(Ui.dp(podium ? 16 : 13), rowH * 0.5f);
                int pos = d.optInt("pos", i + 1);
                float badge = rowH * 0.72f;
                fill.setColor(pos <= 3 ? medal[pos - 1] : 0x26FFFFFF);
                c.drawCircle(badge / 2, top + rowH / 2, badge / 2, fill);
                ink.setTypeface(Ui.bold);
                ink.setTextAlign(Paint.Align.CENTER);
                ink.setTextSize(badge * 0.5f);
                ink.setColor(pos <= 3 ? 0xFF1A1206 : Sports.TEXT);
                c.drawText(String.valueOf(pos), badge / 2, top + rowH / 2 - (ink.ascent() + ink.descent()) / 2, ink);
                float x = badge + Ui.dp(10);
                String team = str(d, "team");
                float teamW = team.length() > 0 && w > Ui.dp(220) ? w * 0.36f : 0;
                text(c, str(d, "name"), x, top + (rowH - size) / 2, w - x - teamW - Ui.dp(6), size, Sports.TEXT, true);
                if (teamW > 0) rightText(c, team, w, top + (rowH - size * 0.85f) / 2, teamW, size * 0.85f, Sports.MUTED);
            }
        }

        private float pill(Canvas c, float w, float y, float hgt, String text, int col, boolean dot) {
            ink.setTypeface(Ui.bold);
            ink.setTextSize(Math.min(Ui.dp(12), hgt * 0.56f));
            float dotW = dot ? Ui.dp(12) : 0;
            float pw = Math.min(w * 0.5f, ink.measureText(text) + dotW + Ui.dp(16));
            r.set(w - pw, y, w, y + hgt);
            fill.setColor(Ui.alpha(col, 0.18f));
            c.drawRoundRect(r, Ui.corner(hgt / 2), Ui.corner(hgt / 2), fill);
            float x = w - pw + Ui.dp(8);
            if (dot) {
                boolean bright = (SystemClock.uptimeMillis() / 600) % 2 == 0;
                fill.setColor(Ui.alpha(col, bright ? 1f : 0.35f));
                c.drawCircle(x + Ui.dp(4), y + hgt / 2, Ui.dp(3.5f), fill);
                x += dotW;
            }
            ink.setColor(Ui.light ? Ui.mix(col, 0xFF000000, 0.25f) : Ui.mix(col, 0xFFFFFFFF, 0.25f));
            ink.setTextAlign(Paint.Align.LEFT);
            c.drawText(Ui.fit(ink, text, pw - (x - (w - pw)) - Ui.dp(6)), x, y + hgt / 2 - (ink.ascent() + ink.descent()) / 2, ink);
            return pw;
        }

        /** Text in a box: top-left at (x, y), cut to the width, {@code size} is the text height. */
        private void text(Canvas c, String t, float x, float y, float width, float size, int col, boolean bold) {
            if (width <= 0) return;
            ink.setTypeface(bold ? Ui.bold : Ui.regular);
            ink.setTextAlign(Paint.Align.LEFT);
            ink.setTextSize(size);
            ink.setColor(col);
            c.drawText(Ui.fit(ink, t, width), x, y - ink.ascent() * 0.92f, ink);
        }

        private void rightText(Canvas c, String t, float right, float y, float width, float size, int col) {
            ink.setTypeface(Ui.regular);
            ink.setTextAlign(Paint.Align.RIGHT);
            ink.setTextSize(size);
            ink.setColor(col);
            c.drawText(Ui.fit(ink, t, width), right, y - ink.ascent() * 0.92f, ink);
            ink.setTextAlign(Paint.Align.LEFT);
        }
    }

    private static String str(JSONObject o, String k) { return o == null || o.isNull(k) ? "" : o.optString(k); }
}
