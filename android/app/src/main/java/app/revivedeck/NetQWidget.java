package app.revivedeck;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.SystemClock;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Bağlantı Kalitesi: the ping in big coloured digits (green, yellow, red by the card's limits), the last hour as a
 * small line, loss and jitter, the game's server while a game is open, and this tablet's own Wi-Fi signal. When the
 * last ping got no answer the card blinks red. 1×1: the number only; one row high: number and title; taller: all.
 */
final class NetQWidget extends Widgets.Widget {
    private static final int GREEN = 0xFF2ECC71, YELLOW = 0xFFF5B83D, RED = 0xFFFF5A5F;
    private final String target;
    private final int good, bad;
    private final boolean wifi;
    private final Face face;
    // from the PC
    private int ms = -2, loss, jitter; // -2: nothing yet, -1: no answer
    private int[] hour = new int[0];
    private String game, gameHost;
    private int gameMs = -2;
    private boolean gameClosed;
    private long downSince;
    // this tablet
    private int rssi = Integer.MIN_VALUE, speed;

    NetQWidget(Widgets.Host h, JSONObject s) {
        super(h, s);
        String t = opt("target").trim();
        target = t.length() == 0 ? "1.1.1.1" : t;
        good = num(opt("good"), 60);
        bad = Math.max(good + 1, num(opt("bad"), 120));
        wifi = on("wifi", true);
        face = new Face(c());
        addView(face, fill());
        readWifi();
    }

    private static String fit(String s, Paint p, float max) {
        if (s == null) return "";
        if (p.measureText(s) <= max) return s;
        int n = p.breakText(s, true, Math.max(0, max - p.measureText("…")), null);
        return s.substring(0, Math.max(0, n)) + "…";
    }

    private static int num(String s, int def) {
        try { return s.length() == 0 ? def : Integer.parseInt(s); } catch (NumberFormatException e) { return def; }
    }

    @Override void update(String type, JSONObject m) {
        if (!"netq".equals(type)) return;
        JSONArray list = m.optJSONArray("targets");
        JSONObject mine = null;
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o != null && target.equalsIgnoreCase(o.optString("host"))) mine = o;
        }
        if (mine != null) {
            ms = mine.optInt("ms", -1);
            loss = mine.optInt("loss");
            jitter = mine.optInt("jitter");
            JSONArray hr = mine.optJSONArray("hour");
            hour = new int[hr == null ? 0 : hr.length()];
            for (int i = 0; i < hour.length; i++) hour[i] = hr.optInt(i, -1);
        }
        JSONObject g = m.optJSONObject("game");
        if (g != null && on("game", true)) {
            game = g.optString("name");
            gameHost = g.optString("host");
            gameMs = g.optInt("ms", -1);
            gameClosed = g.optBoolean("closed");
        } else game = null;
        int shown = shownMs();
        if (shown == -1 && downSince == 0) downSince = SystemClock.uptimeMillis();
        else if (shown != -1) downSince = 0;
        readWifi();
        face.invalidate();
    }

    /** The number the card shows: the game server's while it answers, otherwise the internet's. */
    private int shownMs() { return game != null && !gameClosed && gameMs != -2 ? gameMs : ms; }

    private void readWifi() {
        if (!wifi) return;
        try {
            WifiManager wm = (WifiManager) c().getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            WifiInfo info = wm == null ? null : wm.getConnectionInfo();
            // newer Androids hide the network id without location access, the signal stays readable
            if (info != null && info.getRssi() > -127 && info.getRssi() < 0) { rssi = info.getRssi(); speed = info.getLinkSpeed(); }
            else rssi = Integer.MIN_VALUE;
        } catch (Exception e) { rssi = Integer.MIN_VALUE; }
    }

    private int colorOf(int v) {
        int c = v < 0 ? RED : v < good ? GREEN : v < bad ? YELLOW : RED;
        return Ui.light ? Ui.deep(c) : c;
    }

    private final class Face extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        Face(Context c) { super(c); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            int v = shownMs();
            int col = v == -2 ? muted : colorOf(v);
            String num = v == -2 ? "–" : v == -1 ? "×" : String.valueOf(v);
            boolean tiny = cw < 2 || h < Ui.dp(60);
            boolean tall = h >= Ui.dp(120) && !tiny;
            p.setTextAlign(Paint.Align.LEFT);

            // title: the game and its server, or "İnternet" and the target
            float y = 0;
            if (!tiny) {
                p.setTypeface(Ui.bold);
                p.setTextSize(Ui.dp(13));
                p.setColor(muted);
                String title = game != null ? game : "İnternet";
                String sub = game != null ? (gameClosed ? "Sunucu ping'e kapalı" : gameHost) : target;
                c.drawText(fit(title, p, w * 0.6f), 0, Ui.dp(13), p);
                p.setTypeface(Ui.regular);
                p.setTextAlign(Paint.Align.RIGHT);
                c.drawText(fit(sub, p, w * 0.38f), w, Ui.dp(13), p);
                p.setTextAlign(Paint.Align.LEFT);
                y = Ui.dp(20);
            }

            // the number
            float numH = tiny ? h : tall ? Math.min(h * 0.34f, Ui.dp(96)) : h - y;
            p.setTypeface(Ui.bold);
            p.setTextSize(numH * 0.9f);
            float unitSize = Math.max(Ui.dp(11), numH * 0.28f);
            Paint.FontMetrics fm = p.getFontMetrics();
            float nw = p.measureText(num);
            Paint up = new Paint(p);
            up.setTypeface(Ui.regular);
            up.setTextSize(unitSize);
            float room = tiny ? w : w * (tall ? 1f : 0.62f);
            float uw = v >= 0 ? up.measureText(" ms") : 0;
            if (nw + uw > room) { p.setTextSize(p.getTextSize() * room / (nw + uw)); up.setTextSize(up.getTextSize() * room / (nw + uw)); fm = p.getFontMetrics(); nw = p.measureText(num); uw = v >= 0 ? up.measureText(" ms") : 0; }
            float base = y + numH / 2 - (fm.ascent + fm.descent) / 2;
            float x = tiny ? (w - nw - uw) / 2 : 0;
            p.setColor(col);
            c.drawText(num, x, base, p);
            if (v >= 0) { up.setColor(muted); c.drawText(" ms", x + nw, base, up); }
            if (tiny) return;

            // loss and jitter: beside the number in a short card, under it in a tall one
            p.setTypeface(Ui.regular);
            p.setTextSize(Ui.dp(13));
            String l1 = "Kayıp %" + loss, l2 = "Jitter " + jitter + " ms";
            if (!tall) {
                p.setTextAlign(Paint.Align.RIGHT);
                p.setColor(loss > 0 ? colorOf(loss >= 5 ? -1 : bad - 1) : muted);
                c.drawText(l1, w, y + numH / 2 - Ui.dp(2), p);
                p.setColor(muted);
                c.drawText(l2, w, y + numH / 2 + Ui.dp(15), p);
                p.setTextAlign(Paint.Align.LEFT);
                return;
            }
            float ly = y + numH + Ui.dp(16);
            p.setColor(loss > 0 ? colorOf(loss >= 5 ? -1 : bad - 1) : muted);
            c.drawText(l1, 0, ly, p);
            p.setColor(muted);
            c.drawText("  ·  " + l2, p.measureText(l1), ly, p);

            // the Wi-Fi line at the bottom, the hour's line between
            float bottom = h;
            if (wifi && rssi != Integer.MIN_VALUE) {
                int level = WifiManager.calculateSignalLevel(rssi, 5); // 0–4
                float bh = Ui.dp(12), bw = Ui.dp(4), bx = 0, by = h - Ui.dp(2);
                for (int i = 0; i < 4; i++) {
                    p.setColor(i < level ? ink : Ui.alpha(muted, 0.35f));
                    float hh = bh * (i + 1) / 4f;
                    c.drawRect(bx + i * (bw + Ui.dp(2)), by - hh, bx + i * (bw + Ui.dp(2)) + bw, by, p);
                }
                p.setColor(muted);
                c.drawText("Tablet Wi-Fi  " + rssi + " dBm" + (speed > 0 ? "  ·  " + speed + " Mbps" : ""), Ui.dp(26), by, p);
                bottom = h - Ui.dp(22);
            }
            float gTop = ly + Ui.dp(10);
            if (bottom - gTop >= Ui.dp(30) && hour.length > 1) graph(c, 0, gTop, w, bottom, col);
        }

        /** The last hour: a soft line over a fading fill; minutes with no answer leave a gap. */
        private void graph(Canvas c, float l, float t, float r, float b, int col) {
            int max = bad;
            for (int v : hour) max = Math.max(max, v);
            max = (int) (max * 1.15f);
            float step = (r - l) / Math.max(1, hour.length - 1);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Ui.dp(1));
            p.setColor(Ui.alpha(muted, 0.25f));
            float gy = b - (b - t) * good / (float) max;
            c.drawLine(l, gy, r, gy, p);
            path.reset();
            boolean pen = false;
            for (int i = 0; i < hour.length; i++) {
                if (hour[i] < 0) { pen = false; continue; }
                float x = l + i * step, y = b - (b - t) * hour[i] / (float) max;
                if (pen) path.lineTo(x, y); else path.moveTo(x, y);
                pen = true;
            }
            p.setStrokeWidth(Ui.dp(2));
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(col);
            c.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    @Override void tick() { readWifi(); face.invalidate(); }

    private final Paint blink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.RectF all = new android.graphics.RectF();

    /** No answer: the whole card blinks red, once a second. */
    @Override protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        if (downSince == 0) return;
        float a = 0.5f + 0.5f * (float) Math.cos((SystemClock.uptimeMillis() - downSince) / 1000.0 * Math.PI * 2);
        blink.setColor(Ui.alpha(RED, 0.08f + 0.18f * a));
        all.set(0, 0, getWidth(), getHeight());
        float r = Ui.dp(radius);
        c.drawRoundRect(all, r, r, blink);
        postInvalidateDelayed(50);
    }
}
