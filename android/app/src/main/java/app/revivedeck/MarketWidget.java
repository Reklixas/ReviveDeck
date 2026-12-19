package app.revivedeck;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.os.Vibrator;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/**
 * Piyasa: currencies, gold and crypto in lira with the day's change and the last 24 hours as a small line; the
 * portfolio's total on top. Small (1×1, 2×1): one asset big, a tap shows the next. Bigger: a list, a tap switches
 * between the change and the line. A price alarm makes the card glow and the tablet buzz once. Data only: no advice.
 */
final class MarketWidget extends Widgets.Widget {
    private static final int GREEN = 0xFF2ECC71, RED = 0xFFFF5A5F, GOLD = 0xFFF5B83D;
    /** Alarms already buzzed for (by every market card: a layout rebuild must not buzz again). */
    private static final HashSet<String> buzzed = new HashSet<String>();
    private static final DecimalFormatSymbols TR = new DecimalFormatSymbols(new Locale("tr", "TR"));

    private final List<String> codes = new ArrayList<String>();
    private final boolean showPf, hide;
    private final String view;
    private final Face face;
    // from the PC, by code
    private JSONObject items = new JSONObject();
    private boolean hasPf;
    private double pfTotal, pfChg;
    private final List<String> alertText = new ArrayList<String>();
    private long glowUntil;
    // on the tablet
    private int index;
    private boolean graph;
    private long revealUntil;

    MarketWidget(Widgets.Host h, JSONObject s) {
        super(h, s);
        String list = opt("assets").trim();
        for (String a : (list.length() == 0 ? "USD,EUR,GRAM,BTC,ETH,SOL,BNB,XRP" : list).split(",")) {
            String c = code(a);
            if (c.length() > 0 && !codes.contains(c) && codes.size() < 12) codes.add(c);
        }
        // grouped: gold, currencies, silver, crypto (in the order written within each group)
        java.util.Collections.sort(codes, new java.util.Comparator<String>() {
            @Override public int compare(String a, String b) { return catOrder(cat(a)) - catOrder(cat(b)); }
        });
        showPf = on("portfolio", true);
        hide = on("hide", false);
        view = opt("view");
        face = new Face(c());
        addView(face, fill());
    }

    /** The same names the PC takes: "gram altın" → GRAM, "dolar" → USD, "btc" → BTC. */
    static String code(String word) {
        String w = word.trim().toLowerCase(new Locale("tr", "TR")).replace("ı", "i").replace("ç", "c").replace("ş", "s")
                .replace("ü", "u").replace("ö", "o").replace("ğ", "g");
        w = w.replace(" altin", "").replace("altin", "gram").trim();
        if (w.equals("gram") || w.equals("ga") || w.equals("gr") || w.equals("g")) return "GRAM";
        if (w.equals("ceyrek")) return "CEYREK";
        if (w.equals("yarim")) return "YARIM";
        if (w.equals("tam")) return "TAM";
        if (w.equals("ata") || w.equals("atai")) return "ATA";
        if (w.equals("cumhuriyet") || w.equals("cumhuriyeti")) return "CUMHURIYET";
        if (w.equals("resat") || w.equals("resati")) return "RESAT";
        if (w.equals("gremse") || w.equals("gremsei")) return "GREMSE";
        if (w.equals("besli") || w.equals("beslii")) return "BESLI";
        if (w.equals("22 ayar") || w.equals("bilezik")) return "AYAR22";
        if (w.equals("14 ayar")) return "AYAR14";
        if (w.equals("ons") || w.equals("xau")) return "ONS";
        if (w.equals("gumus") || w.equals("gram gumus") || w.equals("xag")) return "GUMUS";
        if (w.equals("dolar") || w.equals("$")) return "USD";
        if (w.equals("euro") || w.equals("avro") || w.equals("€")) return "EUR";
        if (w.equals("sterlin") || w.equals("£")) return "GBP";
        return w.toUpperCase(Locale.US);
    }

    private static final java.util.List<String> GOLD_CODES = java.util.Arrays.asList("GRAM", "CEYREK", "YARIM", "TAM", "ATA", "CUMHURIYET", "RESAT", "GREMSE", "BESLI", "AYAR22", "AYAR14", "ONS");
    private static final java.util.List<String> FIAT = java.util.Arrays.asList("USD", "EUR", "GBP", "CHF", "JPY", "SAR", "AED", "RUB", "CNY", "CAD", "AUD");

    /** "gold", "fx", "silver" or "crypto" (the PC says so too; this is for before its first message). */
    static String cat(String code) {
        if (GOLD_CODES.contains(code)) return "gold";
        if (code.equals("GUMUS")) return "silver";
        return FIAT.contains(code) ? "fx" : "crypto";
    }

    private static int catOrder(String cat) { return "gold".equals(cat) ? 0 : "fx".equals(cat) ? 1 : "silver".equals(cat) ? 2 : 3; }

    private static final String[] CAT_NAMES = {"Altın", "Döviz", "Gümüş", "Kripto"};

    /** Price estimated from the ounce and the lira (gold and silver): noted as approximate. */
    private static boolean gold(String code) { return GOLD_CODES.contains(code) || code.equals("GUMUS"); }

    /** The group's small icon and its colour, deepened on light themes so it stays readable. */
    static void catIcon(Canvas c, Paint p, String cat, float cx, float cy, float size) {
        String icon = "crypto".equals(cat) ? "currency_bitcoin" : "fx".equals(cat) ? "payments" : "toll-fill";
        int col = "gold".equals(cat) ? 0xFFF5B83D : "silver".equals(cat) ? 0xFFB4BCC8 : "crypto".equals(cat) ? 0xFF9B87FF : Ui.hue();
        if (Ui.light) col = Ui.deep(col);
        if (!Icons.has(icon)) { p.setColor(col); c.drawCircle(cx, cy, size * 0.36f, p); return; }
        p.setColor(col);
        Icons.draw(c, icon, cx, cy, size, p);
    }

    /** 51,24 ₺ · 6.068 ₺ · 0,3341 ₺ · $3.683 */
    static String money(double v, boolean usd) {
        double a = Math.abs(v);
        DecimalFormat f = new DecimalFormat(a >= 1000 ? "#,##0" : a >= 10 ? "#,##0.00" : "#,##0.0000", TR);
        return usd ? "$" + f.format(v) : f.format(v) + " ₺";
    }

    private static String pct(double v) {
        return (v >= 0 ? "↑ %" : "↓ %") + new DecimalFormat("0.00", TR).format(Math.abs(v));
    }

    @Override void update(String type, JSONObject m) {
        if (!"market".equals(type)) return;
        JSONObject ic = m.optJSONObject("icons");
        if (ic != null) { java.util.Iterator<String> it = ic.keys(); while (it.hasNext()) { String k = it.next(); Icons.put(k, ic.optString(k)); } }
        items = new JSONObject();
        JSONArray list = m.optJSONArray("items");
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o != null) try { items.put(o.optString("id"), o); } catch (Exception ignored) { }
        }
        JSONObject pf = m.optJSONObject("pf");
        hasPf = pf != null;
        if (pf != null) { pfTotal = pf.optDouble("total"); pfChg = pf.optDouble("chg"); }
        alertText.clear();
        JSONArray al = m.optJSONArray("alerts");
        long now = m.optLong("now");
        for (int i = 0; al != null && i < al.length(); i++) {
            JSONObject a = al.optJSONObject(i);
            if (a == null) continue;
            alertText.add(a.optString("text"));
            long age = now - a.optLong("at");
            String key = a.optString("id") + "@" + a.optLong("at");
            // a new alarm: glow for half a minute and buzz once (not for one that rang long before this connect)
            if (age < 120_000 && buzzed.add(key)) {
                glowUntil = SystemClock.uptimeMillis() + 30_000;
                try {
                    Vibrator v = (Vibrator) c().getSystemService(Context.VIBRATOR_SERVICE);
                    if (v != null) v.vibrate(500);
                } catch (Exception ignored) { }
            }
        }
        face.invalidate();
        invalidate();
    }

    private boolean single() {
        if ("one".equals(view)) return true;
        if ("list".equals(view)) return false;
        return ch <= 1 || (cw <= 1 && ch <= 2);
    }

    // ------------------------------------------------------------------ the face

    private final class Face extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF r = new RectF();
        private float pfBottom;

        Face(Context c) {
            super(c);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_DOWN) return true;
            if (hide && hasPf && showPf && !single() && e.getY() < pfBottom) revealUntil = SystemClock.uptimeMillis() + 10_000;
            else if (single()) index = (index + 1) % Math.max(1, codes.size());
            else graph = !graph;
            if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            invalidate();
            if (revealUntil > 0) postInvalidateDelayed(10_100);
            return true;
        }

        private int up(double v) { return v >= 0 ? (Ui.light ? Ui.deep(GREEN) : GREEN) : RED; }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), pad = Ui.dp(14);
            p.setTextAlign(Paint.Align.LEFT);
            if (codes.isEmpty()) return;
            if (single()) { one(c, w, h, pad); return; }

            float y = pad;
            pfBottom = 0;
            if (hasPf && showPf) {
                p.setTypeface(Ui.regular);
                p.setTextSize(Ui.dp(11));
                p.setColor(muted);
                c.drawText("PORTFÖY", pad, y - p.ascent(), p);
                y += Ui.dp(15);
                boolean shown = !hide || SystemClock.uptimeMillis() < revealUntil;
                p.setTypeface(Ui.bold);
                p.setTextSize(Ui.dp(26));
                p.setColor(ink);
                String total = shown ? money(pfTotal, false) : "•••••• ₺";
                c.drawText(total, pad, y - p.ascent(), p);
                float tw = p.measureText(total);
                p.setTextSize(Ui.dp(13));
                p.setColor(up(pfChg));
                c.drawText(pct(pfChg), pad + tw + Ui.dp(10), y - p.ascent() + Ui.dp(10), p);
                y += Ui.dp(48); // room under the total before the line, so the line never touches the digits
                pfBottom = y;
                p.setColor(Ui.alpha(muted, 0.25f));
                c.drawRect(pad, y - Ui.dp(7), w - pad, y - Ui.dp(6), p);
                y += Ui.dp(4);
            }

            boolean note = false;
            for (String code : codes) if (gold(code) && items.has(code)) note = true;
            float foot = (note ? Ui.dp(16) : 0) + (alertText.isEmpty() ? 0 : Ui.dp(18));
            int groups = 0;
            String last = null;
            for (String code : codes) { String k = cat(code); if (!k.equals(last)) { groups++; last = k; } }
            float headH = Ui.dp(18);
            boolean heads = groups > 1 && (h - y - pad - foot - groups * headH) / Math.max(1, codes.size()) >= Ui.dp(34);
            float rowH = Math.max(Ui.dp(34), Math.min(Ui.dp(48), (h - y - pad - foot - (heads ? groups * headH : 0)) / Math.max(1, codes.size())));
            last = null;
            for (String code : codes) {
                String k = cat(code);
                if (heads && !k.equals(last)) {
                    if (y + headH + rowH > h - pad - foot + 1) break;
                    p.setTypeface(Ui.bold);
                    p.setTextSize(Ui.dp(10.5f));
                    p.setColor(muted);
                    c.drawText(CAT_NAMES[catOrder(k)].toUpperCase(new Locale("tr", "TR")), pad, y + headH - Ui.dp(5), p);
                    y += headH;
                }
                last = k;
                if (y + rowH > h - pad - foot + 1) break;
                row(c, code, pad, y, w - pad, rowH);
                y += rowH;
            }

            float fy = h - pad;
            p.setTypeface(Ui.regular);
            p.setTextSize(Ui.dp(10.5f));
            if (note) {
                p.setColor(Ui.alpha(muted, 0.8f));
                c.drawText("Altın: ons ve kurdan yaklaşık hesap, kuyumcu fiyatı değil", pad, fy, p);
                fy -= Ui.dp(16);
            }
            if (!alertText.isEmpty()) {
                p.setTypeface(Ui.bold);
                p.setTextSize(Ui.dp(12));
                p.setColor(GOLD);
                float bs = Ui.dp(14);
                if (Icons.has("notifications")) Icons.draw(c, "notifications", pad + bs / 2, fy - bs * 0.35f, bs, p);
                c.drawText(fit(join(alertText), p, w - pad * 2 - bs - Ui.dp(6)), pad + bs + Ui.dp(6), fy, p);
            }
        }

        private void row(Canvas c, String code, float x0, float y, float x1, float rh) {
            JSONObject o = items.optJSONObject(code);
            float mid = y + rh / 2;
            float is = Ui.dp(18);
            catIcon(c, p, o != null && o.has("cat") ? o.optString("cat") : cat(code), x0 + is / 2, mid, is);
            float nameW = (x1 - x0) * 0.38f - is - Ui.dp(8);
            x0 += is + Ui.dp(8);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(14));
            p.setColor(ink);
            String name = o == null ? code : o.optString("name", code);
            c.drawText(fit(name, p, nameW), x0, mid - (p.ascent() + p.descent()) / 2, p);
            if (o == null) {
                p.setTypeface(Ui.regular);
                p.setColor(muted);
                p.setTextAlign(Paint.Align.RIGHT);
                c.drawText("–", x1, mid - (p.ascent() + p.descent()) / 2, p);
                p.setTextAlign(Paint.Align.LEFT);
                return;
            }
            double price = o.optDouble("price");
            boolean hasChg = !o.isNull("chg") && o.has("chg");
            double chg = o.optDouble("chg", 0);
            long ago = o.optLong("ago");
            // the change sits in the middle chip unless the line is shown there (or there is no room for it)
            float gx0 = x0 + nameW + Ui.dp(8), gx1 = x1 - Ui.dp(96);
            boolean chip = !graph && gx1 - gx0 >= Ui.dp(24);
            String sub = ago > 300 ? ago / 60 + " dk önce" : hasChg && !chip ? pct(chg) : "";
            // right: the price, and under it the change or the age of a price the source no longer sends
            p.setTextAlign(Paint.Align.RIGHT);
            p.setTextSize(Ui.dp(15));
            c.drawText(money(price, o.optBoolean("usd")), x1, sub.length() > 0 ? mid - Ui.dp(2) : mid - (p.ascent() + p.descent()) / 2, p);
            p.setTypeface(Ui.regular);
            p.setTextSize(Ui.dp(11.5f));
            p.setColor(ago > 300 || !hasChg ? muted : up(chg));
            if (sub.length() > 0) c.drawText(sub, x1, mid + Ui.dp(13), p);
            p.setTextAlign(Paint.Align.LEFT);
            // middle: the day's line, or the change big
            if (gx1 - gx0 < Ui.dp(24)) return;
            if (graph) spark(c, o.optJSONArray("pts"), gx0, y + rh * 0.2f, gx1, y + rh * 0.8f, hasChg ? up(chg) : muted);
            else if (hasChg) {
                p.setTypeface(Ui.bold);
                p.setTextSize(Ui.dp(12));
                String t = pct(chg);
                float tw = p.measureText(t) + Ui.dp(14), th = Ui.dp(22);
                float cx = (gx0 + gx1) / 2;
                r.set(cx - tw / 2, mid - th / 2, cx + tw / 2, mid + th / 2);
                p.setColor(Ui.alpha(up(chg), 0.16f));
                c.drawRoundRect(r, th / 2, th / 2, p);
                p.setColor(up(chg));
                p.setTextAlign(Paint.Align.CENTER);
                c.drawText(t, cx, mid - (p.ascent() + p.descent()) / 2, p);
                p.setTextAlign(Paint.Align.LEFT);
            }
        }

        /** One asset, big: its name, the price, the change, and the day's line along the bottom. */
        private void one(Canvas c, float w, float h, float pad) {
            String code = codes.get(index % codes.size());
            JSONObject o = items.optJSONObject(code);
            p.setTypeface(Ui.regular);
            p.setTextSize(Ui.dp(12));
            p.setColor(muted);
            String name = o == null ? code : o.optString("name", code);
            float is1 = Ui.dp(14);
            catIcon(c, p, o != null && o.has("cat") ? o.optString("cat") : cat(code), pad + is1 / 2, pad + is1 / 2, is1);
            p.setColor(muted);
            float nx = pad + is1 + Ui.dp(6);
            c.drawText(fit(name + (codes.size() > 1 ? "  " + (index % codes.size() + 1) + "/" + codes.size() : ""), p, w - nx - pad), nx, pad - p.ascent(), p);
            if (o == null) return;
            double price = o.optDouble("price");
            boolean hasChg = o.has("chg") && !o.isNull("chg");
            double chg = o.optDouble("chg", 0);
            long ago = o.optLong("ago");
            p.setTypeface(Ui.bold);
            String m = money(price, o.optBoolean("usd"));
            // the name on top, the change at the bottom: the price takes what is left between them
            float top = pad + Ui.dp(16), bottom = h - pad - Ui.dp(18);
            float size = Math.max(Ui.dp(12), Math.min(Ui.dp(34), (bottom - top) * 1.15f));
            p.setTextSize(size);
            while (p.measureText(m) > w - pad * 2 && size > Ui.dp(12)) p.setTextSize(size -= Ui.dp(1));
            p.setColor(ink);
            float py = Math.min(Math.max(h * 0.52f, top - p.ascent() * 0.9f), bottom);
            c.drawText(m, pad, py, p);
            p.setTypeface(Ui.regular);
            p.setTextSize(Ui.dp(12));
            p.setColor(ago > 300 || !hasChg ? muted : up(chg));
            String sub = ago > 300 ? ago / 60 + " dk önce" : hasChg ? pct(chg) : "";
            if (gold(code)) sub += (sub.length() > 0 ? "  ·  " : "") + "yaklaşık";
            c.drawText(sub, pad, py + Ui.dp(18), p);
            if (!alertText.isEmpty()) {
                p.setTypeface(Ui.bold);
                p.setColor(GOLD);
                if (Icons.has("notifications")) Icons.draw(c, "notifications", w - pad - Ui.dp(7), pad + Ui.dp(7), Ui.dp(14), p);
            }
            if (h > Ui.dp(90)) spark(c, o.optJSONArray("pts"), pad, py + Ui.dp(28), w - pad, h - pad * 0.7f, hasChg ? up(chg) : muted);
        }

        private void spark(Canvas c, JSONArray pts, float x0, float y0, float x1, float y1, int color) {
            int n = pts == null ? 0 : pts.length();
            if (n < 2 || y1 - y0 < Ui.dp(8)) return;
            double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
            for (int i = 0; i < n; i++) { double v = pts.optDouble(i); lo = Math.min(lo, v); hi = Math.max(hi, v); }
            double span = Math.max(hi - lo, Math.abs(hi) * 1e-4);
            lo = (hi + lo) / 2 - span / 2; // a flat day sits in the middle, not on the floor
            path.reset();
            for (int i = 0; i < n; i++) {
                float x = x0 + (x1 - x0) * i / (n - 1);
                float y = (float) (y1 - (pts.optDouble(i) - lo) / span * (y1 - y0));
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            line.setColor(color);
            line.setStrokeWidth(Ui.dp(1.8f));
            c.drawPath(path, line);
        }
    }

    private static String join(List<String> list) {
        StringBuilder b = new StringBuilder();
        for (String s : list) { if (b.length() > 0) b.append("  ·  "); b.append(s); }
        return b.toString();
    }

    private static String fit(String s, Paint p, float max) {
        if (p.measureText(s) <= max) return s;
        int n = p.breakText(s, true, Math.max(0, max - p.measureText("…")), null);
        return s.substring(0, Math.max(0, n)) + "…";
    }

    // the glow of a new alarm: a soft gold pulse over the card
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF all = new RectF();

    @Override protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        long t = SystemClock.uptimeMillis();
        if (t > glowUntil) return;
        float a = 0.5f + 0.5f * (float) Math.cos(t / 1000.0 * Math.PI * 2);
        glow.setColor(Ui.alpha(GOLD, 0.10f + 0.20f * a));
        all.set(0, 0, getWidth(), getHeight());
        float r = Ui.dp(radius);
        c.drawRoundRect(all, r, r, glow);
        postInvalidateDelayed(50);
    }
}
