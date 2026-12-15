package app.revivedeck;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.Base64;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;

/**
 * Live score of the chosen team. The league and the team are set in the widget's settings on the PC; the PC asks
 * ESPN and sends the match. During a match: both clubs with their logos, the score, the minute and the goals;
 * before it: the kick-off time; with no match today: "Şu an maç yok" and the next match.
 */
final class FootballWidget extends Widgets.Widget {
    /** Club logos by ESPN id (sent once by the PC as small PNGs). */
    static final HashMap<String, Bitmap> logos = new HashMap<>();

    static void putLogo(JSONObject m) {
        try {
            byte[] b = Base64.decode(m.optString("data"), Base64.DEFAULT);
            Bitmap bmp = BitmapFactory.decodeByteArray(b, 0, b.length);
            if (bmp != null) logos.put(m.optString("id"), bmp);
        } catch (Throwable ignored) { }
    }

    private final Board board;
    private final String key;
    private final String sport;
    private final Sports.Backdrop backdrop;

    FootballWidget(Widgets.Host h, JSONObject s) {
        super(h, s);
        key = opt("league") + "/" + opt("team");
        sport = "basketball".equals(s.optString("type")) ? Sports.BASKETBALL : Sports.FOOTBALL;
        // its own atmosphere (a floodlit pitch, a wooden court) is drawn by the board itself, under everything
        setBackgroundDrawable(null);
        setPadding(0, 0, 0, 0);
        backdrop = new Sports.Backdrop(sport, radius);
        board = new Board();
        board.set = opt("league").length() > 0 && opt("team").length() > 0;
        board.teamName = opt("teamName");
        addView(board, fill());
    }

    @Override void update(String type, JSONObject m) {
        if ("flogo".equals(type)) { board.invalidate(); return; }
        if (!"football".equals(type)) return;
        JSONArray list = m.optJSONArray("matches");
        JSONObject mine = null;
        if (list != null) for (int i = 0; i < list.length(); i++) {
            JSONObject x = list.optJSONObject(i);
            if (x != null && key.equals(x.optString("key"))) { mine = x; break; }
        }
        board.show(mine);
    }

    @Override void tick() { if (board.live) board.invalidate(); }

    private final class Board extends View {
        boolean set, live;
        String teamName = "";
        private JSONObject match;
        private int lastGoals = -1;
        private long flashAt;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF r = new RectF();
        private final Rect src = new Rect();

        Board() { super(FootballWidget.this.getContext()); Ui.soft(this); }

        void show(JSONObject m) {
            match = m;
            live = m != null && "live".equals(m.optString("state"));
            if (m != null && str(m, "teamName").length() > 0) teamName = str(m, "teamName");
            // a goal: the card lights up for a few seconds
            int goals = -1;
            if (m != null && m.optJSONObject("home") != null && !m.optJSONObject("home").isNull("score")) {
                goals = m.optJSONObject("home").optInt("score") + m.optJSONObject("away").optInt("score");
            }
            if (live && lastGoals >= 0 && goals > lastGoals) {
                flashAt = SystemClock.uptimeMillis();
                if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            }
            lastGoals = goals;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            if (getWidth() <= 0 || getHeight() <= 0) return;
            backdrop.setBounds(0, 0, getWidth(), getHeight());
            backdrop.draw(c);
            // the content inside a margin; the status pill hangs from the top edge
            int p = Ui.dp(12);
            c.save();
            c.translate(p, 0);
            content(c, getWidth() - 2 * p, getHeight() - p);
            c.restore();
        }

        private void content(Canvas c, float w, float h) {
            if (!set) { message(c, w, h, c().getString(R.string.fb_setup), null); return; }
            if (match == null) { message(c, w, h, c().getString(R.string.fb_loading), null); return; }
            JSONObject home = match.optJSONObject("home"), away = match.optJSONObject("away");
            if (home == null || away == null) { noMatch(c, w, h); return; }

            // goal flash
            long since = SystemClock.uptimeMillis() - flashAt;
            if (flashAt > 0 && since < 4000) {
                float a = 1f - since / 4000f;
                fill.setColor(Ui.alpha(Sports.accent(sport), 0.35f * a));
                r.set(-Ui.dp(12), -Ui.dp(12), w + Ui.dp(12), h + Ui.dp(12));
                c.drawRoundRect(r, Ui.corner(Ui.dp(16)), Ui.corner(Ui.dp(16)), fill);
                postInvalidateDelayed(40);
            }

            String state = match.optString("state");
            boolean live = "live".equals(state);
            // top centre: the status pill (lime "Canlı 67'" for football, orange for basketball), the competition under it
            float ph = Math.max(Ui.dp(18), Math.min(Ui.dp(24), h * 0.13f));
            String pill = live ? (c().getString(R.string.fb_live) + "  " + str(match, "status")).trim() : pillText(state);
            int pillBg = live ? Sports.liveColor(sport) : 0x33FFFFFF; // before and after: white glass
            int pillInk = live ? Sports.liveInk(sport) : 0xFFFFFFFF;
            centrePill(c, w, ph, pill, pillBg, pillInk, live);
            ink.setTypeface(Ui.regular);
            ink.setTextAlign(Paint.Align.CENTER);
            float compSize = Math.max(Ui.dp(10), Math.min(Ui.dp(13), h * 0.075f));
            ink.setTextSize(compSize);
            ink.setColor(Sports.MUTED);
            float compBase = ph + Ui.dp(5) - ink.ascent();
            boolean comp = h > Ui.dp(110);
            if (comp) c.drawText(Ui.fit(ink, str(match, "competition"), w * 0.5f), w / 2, compBase, ink);
            float header = comp ? compBase + ink.descent() + Ui.dp(2) : ph + Ui.dp(4);

            // goals at the bottom, if there is room (football)
            JSONArray goals = match.optJSONArray("goals");
            int goalCount = goals == null ? 0 : goals.length();
            float goalLine = Math.max(Ui.dp(14), Math.min(Ui.dp(17), h * 0.1f));
            int lines = 0;
            if (goalCount > 0) {
                int homeN = 0, awayN = 0;
                for (int i = 0; i < goalCount; i++) { if (goals.optJSONObject(i).optBoolean("home")) homeN++; else awayN++; }
                lines = (int) Math.max(0, Math.min(Math.max(homeN, awayN), (h - header - Ui.dp(96)) / goalLine));
            }
            float bottom = h - lines * goalLine - (lines > 0 ? Ui.dp(4) : 0);

            // clubs: a big logo with the name under it in capitals; the score between them
            float side = w * 0.32f;
            float nameSize = Math.max(Ui.dp(10), Math.min(Ui.dp(15), (bottom - header) * 0.11f));
            float nameH = nameSize * 1.4f;
            float logo = Math.min(side * 0.78f, Math.min(Ui.dp(84), (bottom - header - nameH - Ui.dp(8)) * 0.92f));
            float logoY = header + (bottom - header - nameH - Ui.dp(6) - logo) / 2 + logo / 2;
            ink.setTypeface(Ui.bold);
            ink.setTextSize(nameSize);
            java.util.Locale loc = java.util.Locale.getDefault();
            String hn = str(home, "name").toUpperCase(loc), an = str(away, "name").toUpperCase(loc);
            while ((ink.measureText(hn) > side || ink.measureText(an) > side) && ink.getTextSize() > Ui.dp(8))
                ink.setTextSize(ink.getTextSize() * 0.93f);
            float ns = ink.getTextSize();
            club(c, home, hn, side / 2, logoY, logo, side, ns);
            club(c, away, an, w - side / 2, logoY, logo, side, ns);

            String centre = "pre".equals(state) ? timeOf(str(match, "when")) : score(home) + " : " + score(away);
            ink.setTypeface(Ui.bold);
            ink.setTextAlign(Paint.Align.CENTER);
            ink.setColor(Sports.TEXT);
            float size = Math.min(Ui.dp(56), (bottom - header) * 0.4f);
            ink.setTextSize(size);
            float room = w - 2 * side - Ui.dp(6);
            while (ink.measureText(centre) > room && ink.getTextSize() > Ui.dp(12)) ink.setTextSize(ink.getTextSize() * 0.92f);
            size = ink.getTextSize();
            c.drawText(centre, w / 2, logoY - (ink.ascent() + ink.descent()) / 2, ink);
            // under the score: penalties, or the day of the match before it starts
            String under = !home.isNull("pens") && !away.isNull("pens")
                    ? "(" + home.optInt("pens") + " - " + away.optInt("pens") + " " + c().getString(R.string.fb_pens) + ")"
                    : "pre".equals(state) ? "" : "post".equals(state) ? "" : "";
            if (under.length() > 0) {
                ink.setTypeface(Ui.regular);
                ink.setTextSize(Math.max(Ui.dp(10), Math.min(Ui.dp(13), size * 0.3f)));
                ink.setColor(Sports.MUTED);
                c.drawText(under, w / 2, logoY + size * 0.55f + Ui.dp(12), ink);
            }

            // goal list: home's under home (left), away's under away (right)
            if (lines > 0) {
                ink.setTypeface(Ui.regular);
                ink.setTextSize(goalLine * 0.72f);
                float y0 = h - lines * goalLine;
                int hi = 0, ai = 0;
                for (int i = 0; i < goalCount; i++) {
                    JSONObject g = goals.optJSONObject(i);
                    boolean isHome = g.optBoolean("home");
                    int row = isHome ? hi++ : ai++;
                    if (row >= lines) continue;
                    String t = goalText(g);
                    float cy = y0 + row * goalLine + goalLine / 2;
                    float y = cy - (ink.ascent() + ink.descent()) / 2;
                    float ball = goalLine * 0.22f;
                    ball(c, isHome ? ball : w - ball, cy, ball);
                    ink.setColor(Sports.MUTED);
                    ink.setTextAlign(isHome ? Paint.Align.LEFT : Paint.Align.RIGHT);
                    float gap = ball * 2 + Ui.dp(6);
                    c.drawText(Ui.fit(ink, t, w / 2 - gap - Ui.dp(6)), isHome ? gap : w - gap, y, ink);
                }
            }
        }

        /** A pill at the top centre, as a tab hanging from the card's edge. */
        private void centrePill(Canvas c, float w, float hgt, String text, int bg, int fg, boolean dot) {
            ink.setTypeface(Ui.bold);
            ink.setTextSize(Math.min(Ui.dp(13), hgt * 0.58f));
            float dotW = dot ? Ui.dp(12) : 0;
            float pw = Math.min(w * 0.6f, ink.measureText(text) + dotW + Ui.dp(24));
            r.set((w - pw) / 2, -Ui.dp(12), (w + pw) / 2, hgt);
            fill.setColor(bg);
            c.drawRoundRect(r, Ui.corner(hgt / 2), Ui.corner(hgt / 2), fill);
            float x = (w - pw) / 2 + Ui.dp(12);
            if (dot) {
                boolean bright = (SystemClock.uptimeMillis() / 600) % 2 == 0;
                fill.setColor(Ui.alpha(fg, bright ? 1f : 0.3f));
                c.drawCircle(x + Ui.dp(4), hgt / 2, Ui.dp(3.5f), fill);
                x += dotW;
            }
            ink.setColor(fg);
            ink.setTextAlign(Paint.Align.LEFT);
            c.drawText(Ui.fit(ink, text, pw - (x - (w - pw) / 2) - Ui.dp(10)), x, hgt / 2 - (ink.ascent() + ink.descent()) / 2, ink);
        }

        private String pillText(String state) {
            String s = str(match, "status");
            if ("pre".equals(state)) {
                if (s.length() > 0) return s; // "Ertelendi"
                String when = str(match, "when");
                int sp = when.lastIndexOf(' ');
                return sp > 0 ? when.substring(0, sp) : when; // "Bugün" (the time is in the middle)
            }
            return s.length() > 0 ? s : state;
        }

        /** The status in a small pill at the top right; returns its width. Live: a blinking red dot. */
        private float pill(Canvas c, float w, float y, float hgt, String text, int col, boolean dot) {
            ink.setTypeface(Ui.bold);
            ink.setTextSize(Math.min(Ui.dp(12), hgt * 0.56f));
            float dotW = dot ? Ui.dp(12) : 0;
            float pw = ink.measureText(text) + dotW + Ui.dp(16);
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
            ink.setColor(Ui.light ? Ui.mix(col, 0xFF000000, 0.25f) : Ui.mix(col, 0xFFFFFFFF, 0.2f));
            ink.setTextAlign(Paint.Align.LEFT);
            c.drawText(text, x, y + hgt / 2 - (ink.ascent() + ink.descent()) / 2, ink);
            return pw;
        }

        private void club(Canvas c, JSONObject team, String name, float cx, float cy, float size, float width, float nameSize) {
            float logoY = cy;
            String lk = str(team, "logo");
            drawLogo(c, lk.length() > 0 ? lk : team.optString("id"), str(team, "abbr"), str(team, "color"), cx, logoY, size);
            ink.setTypeface(Ui.bold);
            ink.setTextAlign(Paint.Align.CENTER);
            ink.setColor(Sports.TEXT);
            ink.setTextSize(nameSize);
            c.drawText(Ui.fit(ink, name, width - Ui.dp(4)), cx, logoY + size / 2 + Ui.dp(6) - ink.ascent(), ink);
        }

        /** The club's logo; until it arrives a circle in its colour with its short name. */
        private void drawLogo(Canvas c, String id, String abbr, String color, float cx, float cy, float size) {
            Bitmap b = logos.get(id);
            if (b != null) {
                src.set(0, 0, b.getWidth(), b.getHeight());
                r.set(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2);
                c.drawBitmap(b, src, r, bmp);
                return;
            }
            int col = Ui.parseColor(color, Sports.accent(sport)) | 0xFF000000;
            fill.setColor(Ui.alpha(col, 0.85f));
            c.drawCircle(cx, cy, size * 0.42f, fill);
            ink.setTypeface(Ui.bold);
            ink.setTextAlign(Paint.Align.CENTER);
            ink.setColor(0xFFFFFFFF);
            ink.setTextSize(size * 0.24f);
            c.drawText(abbr, cx, cy - (ink.ascent() + ink.descent()) / 2, ink);
        }

        /** No match today: the team, "Şu an maç yok", and the next match if known. */
        private void noMatch(Canvas c, float w, float h) {
            String nextOpp = str(match, "nextOpponent");
            float logo = Math.min(h * 0.62f, Math.min(Ui.dp(64), w * 0.26f));
            String lk = str(match, "teamLogo");
            drawLogo(c, lk.length() > 0 ? lk : str(match, "teamId"), initials(teamName), null, logo / 2, h / 2, logo);
            float x = logo + Ui.dp(14), room = w - x;
            float big = Math.max(Ui.dp(13), Math.min(Ui.dp(19), h * 0.17f));
            ink.setTextAlign(Paint.Align.LEFT);
            ink.setTypeface(Ui.bold);
            ink.setColor(Sports.TEXT);
            ink.setTextSize(big);
            boolean next = nextOpp.length() > 0 && h > Ui.dp(70);
            boolean two = next && h > Ui.dp(96);
            float total = big * (next ? (two ? 4.3f : 3.4f) : 2.3f);
            float y = h / 2 - total / 2 - ink.ascent();
            c.drawText(Ui.fit(ink, teamName, room), x, y, ink);
            ink.setTypeface(Ui.regular);
            ink.setTextSize(big * 0.82f);
            ink.setColor(Sports.accent(sport));
            y += big * 1.25f;
            c.drawText(Ui.fit(ink, c().getString(R.string.fb_none), room), x, y, ink);
            if (next) {
                ink.setTextSize(big * 0.7f);
                ink.setColor(Sports.MUTED);
                y += big * 1.1f;
                String where = c().getString(match.optBoolean("nextHome") ? R.string.fb_home : R.string.fb_away);
                if (two) {
                    c.drawText(Ui.fit(ink, c().getString(R.string.fb_next2, nextOpp, where), room), x, y, ink);
                    y += big * 0.95f;
                    c.drawText(Ui.fit(ink, str(match, "nextWhen"), room), x, y, ink);
                } else {
                    c.drawText(Ui.fit(ink, c().getString(R.string.fb_next, nextOpp, where, str(match, "nextWhen")), room), x, y, ink);
                }
            }
        }

        /** A small football: a white disc with a dark centre patch in the style's colour ring. */
        private void ball(Canvas c, float cx, float cy, float r) {
            fill.setColor(Sports.accent(sport));
            c.drawCircle(cx, cy, r, fill);
            fill.setColor(0xFFFFFFFF);
            c.drawCircle(cx, cy, r * 0.78f, fill);
            fill.setColor(0xFF1A1A1A);
            c.drawCircle(cx, cy, r * 0.3f, fill);
        }

        private void message(Canvas c, float w, float h, String text, String sub) {
            ink.setTypeface(Ui.regular);
            ink.setTextAlign(Paint.Align.CENTER);
            ink.setColor(Sports.MUTED);
            ink.setTextSize(Math.min(Ui.dp(14), h * 0.16f));
            c.drawText(Ui.fit(ink, text, w), w / 2, h / 2 - (ink.ascent() + ink.descent()) / 2, ink);
        }

        private String goalText(JSONObject g) {
            String extra = g.optBoolean("penalty") ? " (P)" : g.optBoolean("own") ? " (K.K.)" : "";
            String who = g.optString("player") + extra, when = g.optString("minute");
            return g.optBoolean("home") ? who + "  " + when : when + "  " + who;
        }
    }

    /** A text field; "" for a missing or JSON-null one. */
    private static String str(JSONObject o, String k) { return o == null || o.isNull(k) ? "" : o.optString(k); }

    /** The score; "–" while it is not known (a game whose score comes only at the end). */
    private static String score(JSONObject side) { return side.isNull("score") ? "–" : String.valueOf(side.optInt("score")); }

    /** "Bugün 19:00" → "19:00". */
    private static String timeOf(String when) {
        int sp = when.lastIndexOf(' ');
        return sp >= 0 ? when.substring(sp + 1) : when;
    }

    private static String initials(String name) {
        if (name == null || name.length() == 0) return "";
        return name.length() <= 3 ? name.toUpperCase() : name.substring(0, 3).toUpperCase();
    }
}
