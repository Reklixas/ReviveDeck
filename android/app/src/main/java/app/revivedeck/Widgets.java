package app.revivedeck;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * The widgets a page is made of. Each one is a card that draws itself from the PC's messages; the page grid gives it
 * its size (w × h cells) and the host gives it the connection.
 */
final class Widgets {
    private Widgets() {}

    /** What a widget needs from the activity. */
    interface Host {
        Context ctx();
        /** Sends a command; returns its sequence number, or -1 when offline. */
        int send(String type, Object... keyValues);
        /** Flashes the tile when the PC answers command n (red at once when n &lt; 0). */
        void track(Ui.Tile tile, int n);
        Bitmap art(String id);
        Bitmap cover(String id);
    }

    static Widget create(Host host, JSONObject spec) {
        String type = spec.optString("type");
        switch (type) {
            case "clock": return new Clock(host, spec);
            case "system": return new SystemW(host, spec);
            case "media": return new MediaWidget(host, spec);
            case "football": case "basketball": return new FootballWidget(host, spec);
            case "f1": return new F1Widget(host, spec);
            case "quote": return new QuoteWidget(host, spec);
            case "water": return new WaterWidget(host, spec);
            case "todo": return new TodoWidget(host, spec);
            case "screen": return new ScreenTimeWidget(host, spec);
            case "photo": return new PhotoWidget(host, spec);
            case "shortcuts": return new Shortcuts(host, spec);
            case "shortcut": return new OneShortcut(host, spec);
            case "games": return new Games(host, spec);
            case "weather": return new WeatherWidget(host, spec);
            case "calendar": return new MonthWidget(host, spec);
            case "quota": case "codex": case "copilot": return new Quota(host, spec);
            case "obs": return new Obs(host, spec);
            case "discord": return new Discord(host, spec);
            default:
                Widget more = MoreWidgets.create(host, spec);
                return more != null ? more : new Widget(host, spec);
        }
    }

    // ================================================================== base

    static class Widget extends LinearLayout {
        final Host host;
        final JSONObject spec;
        final int cw, ch; // size in cells
        private TextView offText;
        /** The user's colours for this widget (settings page → widget → Görünüm). */
        final int ink, muted;
        /** Corner radius of the card, dp. */
        final float radius;

        Widget(Host host, JSONObject spec) {
            super(host.ctx());
            this.host = host;
            this.spec = spec;
            cw = Math.max(1, spec.optInt("w", 1));
            ch = Math.max(1, spec.optInt("h", 1));
            setOrientation(VERTICAL);
            ink = Ui.parseColor(opt("fg"), Ui.TEXT);
            muted = opt("fg").length() > 0 ? Ui.alpha(ink, 0.62f) : Ui.MUTED;
            float r = 16;
            try { if (opt("round").length() > 0) r = Float.parseFloat(opt("round")); } catch (NumberFormatException ignored) { }
            radius = Ui.flat() ? 0 : r; // flat cards: square, even when the widget asks for round corners
            setBackgroundDrawable(cardBackground());
            int p = Ui.dp(14);
            setPadding(p, p, p, p);
        }

        /** The card: the default panel, a colour of the user's, or none at all. */
        android.graphics.drawable.Drawable cardBackground() {
            String bg = opt("bg");
            if ("none".equals(bg)) return null;
            return Ui.widgetCard(bg.startsWith("#") ? Ui.parseColor(bg, Ui.PANEL) | 0xFF000000 : 0, radius);
        }

        /** Horizontal alignment chosen by the user ("left", "center", "right"), else {@code fallback}. */
        int align(int fallback) {
            String a = opt("align");
            if ("left".equals(a)) return Gravity.LEFT;
            if ("right".equals(a)) return Gravity.RIGHT;
            if ("center".equals(a)) return Gravity.CENTER_HORIZONTAL;
            return fallback;
        }

        boolean on(String key, boolean fallback) {
            String v = opt(key);
            return v.length() == 0 ? fallback : "1".equals(v) || "true".equals(v) || "on".equals(v);
        }

        /** A message from the PC (only the types this widget cares about matter). */
        void update(String type, JSONObject m) {}

        /** Once a second. */
        void tick() {}

        String opt(String key) {
            JSONObject o = spec.optJSONObject("opt");
            return o == null ? "" : o.optString(key, "");
        }

        Context c() { return getContext(); }

        TextView text(float sp, int color, boolean bold) {
            if (color == Ui.TEXT) color = ink;
            else if (color == Ui.MUTED) color = muted;
            TextView t = new TextView(getContext());
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
            t.setTextColor(color);
            t.setTypeface(bold ? Ui.bold : Ui.regular);
            return t;
        }

        TextView title(String s) {
            TextView t = text(14, Ui.TEXT, true);
            t.setText(s);
            return t;
        }

        LinearLayout row() {
            LinearLayout l = new LinearLayout(getContext());
            l.setOrientation(HORIZONTAL);
            l.setGravity(Gravity.CENTER_VERTICAL);
            return l;
        }

        static LinearLayout.LayoutParams weight(float w) {
            return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
        }

        static LinearLayout.LayoutParams fill() {
            return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        }

        /** "Turn this on in the settings on the PC", shown instead of the content while a card is off. */
        void showOff(boolean off, View content) {
            if (offText == null) {
                offText = text(13, Ui.MUTED, false);
                offText.setText(R.string.widget_off);
                offText.setPadding(0, Ui.dp(6), 0, 0);
                addView(offText);
            }
            offText.setVisibility(off ? VISIBLE : GONE);
            if (content != null) content.setVisibility(off ? GONE : VISIBLE);
        }

        Ui.Tile button(String label, final String type, final String key, final String value) {
            Ui.Tile t = new Ui.Tile(getContext());
            t.label = label;
            t.color = Ui.PANEL2;
            t.radiusDp = 12;
            t.onPress(new Ui.Press() {
                @Override public void onPress(Ui.Tile tile) { host.track(tile, host.send(type, key, value)); }
            });
            return t;
        }
    }

    // ================================================================== clock

    static final class Clock extends Widget {
        private final TextView time, date;
        private final boolean seconds, showDate;
        private final String hours;

        private Faces.Digital face;

        Clock(Host h, JSONObject s) {
            super(h, s);
            seconds = on("seconds", false);
            showDate = on("date", true);
            hours = opt("hours"); // "", "24" or "12"
            String style = opt("style");
            if (java.util.Arrays.asList("", "flip", "standby", "stack", "lcd", "dash", "neon", "duo", "pill").contains(style)) {
                // every face is drawn to fill the card ("" is the plain one: alignment, size and date apply)
                face = new Faces.Digital(c(), style);
                face.gravity = align(Gravity.LEFT);
                face.scale = "s".equals(opt("size")) ? 0.78f : "l".equals(opt("size")) ? 1f : 0.9f;
                face.showDate = showDate;
                face.ink = ink;
                face.seconds = seconds;
                // flip and lcd draw their own cards / panel: no frame around them (as the designed analog dials)
                if (style.equals("flip") || style.equals("lcd")) {
                    face.card = Ui.parseColor(opt("bg"), 0);
                    face.lcdColor = Ui.parseColor(opt("fg"), 0);
                    setBackgroundDrawable(null);
                    setPadding(0, 0, 0, 0);
                }
                addView(face, fill());
                time = null;
                date = null;
                tick();
                return;
            }
            int g = align(Gravity.LEFT);
            setGravity(Gravity.CENTER_VERTICAL | g);
            float scale = "s".equals(opt("size")) ? 0.75f : "l".equals(opt("size")) ? 1.3f : 1f;
            time = text((ch >= 2 ? 72 : 46) * scale * (seconds ? 0.85f : 1f), Ui.TEXT, true);
            time.setIncludeFontPadding(false);
            time.setSingleLine(true);
            date = text((ch >= 2 ? 18 : 14) * Math.min(1.15f, scale), Ui.MUTED, false);
            date.setSingleLine(true);
            date.setEllipsize(TextUtils.TruncateAt.END);
            time.setGravity(g);
            date.setGravity(g);
            if (cw >= 4 && ch == 1 && showDate) {
                // wide and short: time and date side by side
                LinearLayout r = row();
                r.setGravity(Gravity.CENTER_VERTICAL | g);
                r.addView(time);
                date.setPadding(Ui.dp(16), 0, 0, 0);
                r.addView(date, g == Gravity.LEFT ? weight(1) : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            } else {
                addView(time, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                if (showDate) addView(date, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            tick();
        }

        @Override void update(String type, JSONObject m) {
            if (face != null && "weather".equals(type)) {
                face.temp = m.optBoolean("on") ? Math.round(m.optDouble("temp")) + "°" : "";
                face.invalidate();
            }
        }

        @Override void tick() {
            Date now = new Date();
            boolean h24 = "24".equals(hours) || (!"12".equals(hours) && DateFormat.is24HourFormat(getContext()));
            if (face != null) {
                face.h24 = h24;
                face.invalidate();
                return;
            }
            String f = (h24 ? "HH:mm" : "h:mm") + (seconds ? ":ss" : "");
            time.setText(new SimpleDateFormat(f, Locale.getDefault()).format(now));
            if (!showDate) return;
            String d = new SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now);
            date.setText(d.length() > 0 ? Character.toUpperCase(d.charAt(0)) + d.substring(1) : d);
        }
    }

    // ================================================================== system

    /**
     * Performance: a coloured card per chosen metric (CPU, GPU, RAM, network: the user picks which) with its value,
     * a detail line and small bars of the last seconds; below, when there is room, a smooth history curve of the
     * card touched last.
     */
    static final class SystemW extends Widget {
        private final Perf perf;

        SystemW(Host h, JSONObject s) {
            super(h, s);
            java.util.List<Integer> show = new java.util.ArrayList<>();
            String[] keys = {"cpu", "gpu", "ram", "net"};
            for (int i = 0; i < 4; i++) if (on(keys[i], true)) show.add(i);
            if (show.isEmpty()) show.add(0);
            int[] slots = new int[show.size()];
            for (int i = 0; i < slots.length; i++) slots[i] = show.get(i);
            perf = new Perf(c(), slots, on("chart", true), "perf." + s.optString("id"));
            addView(perf, fill());
        }

        @Override void update(String type, JSONObject m) {
            if ("sys".equals(type)) perf.update(m);
            else if ("netq".equals(type) && on("ping", false)) {
                // Bağlantı Kalitesi's ping to 1.1.1.1, beside the upload speed on the network tile
                JSONArray list = m.optJSONArray("targets");
                for (int i = 0; list != null && i < list.length(); i++) {
                    JSONObject o = list.optJSONObject(i);
                    if (o != null && "1.1.1.1".equals(o.optString("host"))) { int ms = o.optInt("ms", -1); perf.ping = ms < 0 ? "ping ×" : ms + " ms"; perf.invalidate(); }
                }
            }
        }
    }

    static final class Perf extends View {
        private final int[] slots;
        private final boolean chart;
        private final String key;
        private final String[] names = new String[4];
        private final String[] value = {"–", "–", "–", "–"}, sub = {"", "", "", ""};
        private final boolean[] hot = new boolean[4];
        String ping = "";
        private final RectF[] rects;
        private int sel;
        private final Paint card = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG), big = new Paint(Paint.ANTI_ALIAS_FLAG), small = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint area = new Paint(Paint.ANTI_ALIAS_FLAG), grid = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF r = new RectF();

        Perf(Context c, int[] slots, boolean chart, String key) {
            super(c);
            this.slots = slots;
            this.chart = chart;
            this.key = key;
            names[0] = "CPU"; names[1] = "GPU"; names[2] = "RAM"; names[3] = c.getString(R.string.chart_net);
            rects = new RectF[slots.length];
            for (int i = 0; i < rects.length; i++) rects[i] = new RectF();
            int saved = MoreWidgets.prefs(c).getInt(key, slots[0]);
            sel = slots[0];
            for (int s : slots) if (s == saved) sel = s;
            edge.setStyle(Paint.Style.STROKE);
            label.setTypeface(Ui.bold);
            big.setTypeface(Ui.bold);
            small.setTypeface(Ui.regular);
        }

        void update(JSONObject m) {
            double cpu = m.optDouble("cpu", -1);
            value[0] = cpu >= 0 ? Math.round(cpu) + "%" : "–";
            hot[0] = cpu >= 90;
            float[] h = MoreWidgets.History.last(MoreWidgets.History.cpu);
            if (h.length > 3) {
                float sum = 0;
                int n = Math.min(60, h.length);
                for (int i = h.length - n; i < h.length; i++) sum += h[i];
                sub[0] = getContext().getString(R.string.perf_avg, Math.round(sum / n));
            }
            JSONObject g = m.optJSONObject("gpu");
            double load = g == null ? -1 : g.optDouble("load", -1);
            value[1] = load >= 0 ? Math.round(load) + "%" : "–";
            hot[1] = load >= 90;
            StringBuilder gs = new StringBuilder();
            if (g != null && !g.isNull("temp")) gs.append(Math.round(g.optDouble("temp"))).append("°C");
            if (g != null && !g.isNull("memUsed") && !g.isNull("memTotal")) {
                if (gs.length() > 0) gs.append("  ·  ");
                gs.append(fmt1(g.optDouble("memUsed"))).append(" / ").append(fmt1(g.optDouble("memTotal"))).append(" GB");
            }
            sub[1] = gs.toString();
            JSONObject ram = m.optJSONObject("ram");
            if (ram != null && ram.optDouble("total") > 0) {
                double p = 100 * ram.optDouble("used") / ram.optDouble("total");
                value[2] = Math.round(p) + "%";
                hot[2] = p >= 90;
                sub[2] = fmt1(ram.optDouble("used")) + " / " + fmt1(ram.optDouble("total")) + " GB";
            }
            JSONObject net = m.optJSONObject("net");
            if (net != null) {
                value[3] = "↓ " + rate(net.optDouble("down"));
                sub[3] = "↑ " + rate(net.optDouble("up"));
            }
            invalidate();
        }

        private static float[] series(int i) {
            return MoreWidgets.History.last(i == 0 ? MoreWidgets.History.cpu : i == 1 ? MoreWidgets.History.gpu : i == 2 ? MoreWidgets.History.ram : MoreWidgets.History.net);
        }

        /** The top of the scale: network grows with its peak; a percentage with its peak too (the curve fills the space). */
        private static float maxOf(int i, float[] v, int from) {
            float max = i == 3 ? 64 * 1024 : 25;
            for (int k = Math.max(0, from); k < v.length; k++) max = Math.max(max, v[k]);
            return i == 3 ? max * 1.15f : Math.min(100, max * 1.25f);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_DOWN) return true;
            for (int i = 0; i < slots.length; i++) {
                if (rects[i].contains(e.getX(), e.getY())) {
                    if (sel != slots[i]) {
                        sel = slots[i];
                        MoreWidgets.prefs(getContext()).edit().putInt(key, sel).apply();
                        if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                        invalidate();
                    }
                    return true;
                }
            }
            return false;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), gap = Ui.dp(10);
            int n = slots.length;
            boolean showChart = chart && h >= Ui.dp(160);
            int cols = n, rows = 1;
            if (n > 2 && w / n < Ui.dp(100)) { cols = (n + 1) / 2; rows = 2; }
            float tilesH = !showChart ? h : rows == 1 ? Math.max(Ui.dp(78), Math.min(Ui.dp(112), h * 0.44f)) : Math.min(h * 0.62f, Ui.dp(200));
            if (showChart && h - tilesH - gap < Ui.dp(60)) { showChart = false; tilesH = h; }
            float tw = (w - gap * (cols - 1)) / cols, th = (tilesH - gap * (rows - 1)) / rows;
            for (int k = 0; k < n; k++) {
                int col = k % cols, row = k / cols;
                // a last row with fewer cards spreads them over the whole width
                int inRow = row == rows - 1 ? n - cols * (rows - 1) : cols;
                float rw = (w - gap * (inRow - 1)) / inRow;
                float x = rows == 1 ? col * (tw + gap) : col * (rw + gap);
                float cw = rows == 1 ? tw : rw;
                rects[k].set(x, row * (th + gap), x + cw, row * (th + gap) + th);
                tile(c, slots[k], rects[k]);
            }
            if (!showChart) return;
            int col = Ui.light ? Ui.deep(Ui.stat(sel)) : Ui.stat(sel);
            float top = tilesH + gap;
            small.setTextSize(Ui.dp(12));
            small.setColor(Ui.light ? Ui.mix(Ui.TEXT, col, 0.5f) : Ui.mix(Ui.TEXT, col, 0.45f));
            float base = top - small.ascent();
            c.drawText(names[sel] + "  ·  " + getContext().getString(R.string.perf_window), 0, base, small);
            float[] v = series(sel);
            Ui.history(c, 0, base + Ui.dp(8), w, h - Ui.dp(2), v, maxOf(sel, v, 0), hot[sel] ? Ui.DANGER : col, line, area, grid, path);
        }

        private void tile(Canvas c, int i, RectF b) {
            boolean on = i == sel && chart && slots.length > 1;
            int col = hot[i] ? Ui.DANGER : Ui.stat(i);
            float w = b.width(), h = b.height(), rad = Math.min(Ui.dp(16), h * 0.24f);
            // the card: faint in its colour; the chosen one filled with a gradient of it
            // light mode: white text cannot sit on a pale tint, so the colour is deepened and the text drawn in it
            boolean pale = Ui.light;
            if (pale) col = Ui.deep(col);
            if (on && pale) {
                card.setColor(0xFFFFFFFF);
                card.setShader(new android.graphics.LinearGradient(b.left, b.top, b.right, b.bottom, Ui.alpha(col, 0.26f), Ui.alpha(col, 0.14f), android.graphics.Shader.TileMode.CLAMP));
            } else if (on) {
                card.setColor(0xFFFFFFFF);
                card.setShader(new android.graphics.LinearGradient(b.left, b.top, b.right, b.bottom, Ui.alpha(col, 0.62f), Ui.alpha(Ui.mix(col, 0xFF000000, 0.35f), 0.42f), android.graphics.Shader.TileMode.CLAMP));
            } else {
                card.setShader(null);
                card.setColor(Ui.alpha(col, Ui.light ? 0.10f : 0.13f));
            }
            c.drawRoundRect(b, Ui.corner(rad), Ui.corner(rad), card);
            card.setShader(null);
            edge.setStrokeWidth(Math.max(1, Ui.dp(1)));
            edge.setColor(Ui.alpha(col, on ? 0.8f : 0.28f));
            r.set(b.left + 0.5f, b.top + 0.5f, b.right - 0.5f, b.bottom - 0.5f);
            c.drawRoundRect(r, Ui.corner(rad), Ui.corner(rad), edge);

            float pad = Math.min(Ui.dp(12), Math.min(w, h) * 0.12f);
            int head, strong, quiet;
            if (pale) {
                head = col;
                strong = Ui.mix(Ui.TEXT, col, on ? 0.55f : 0.25f);
                quiet = Ui.alpha(Ui.mix(Ui.TEXT, col, 0.4f), 0.85f);
            } else {
                head = on ? Ui.mix(0xFFFFFFFF, col, 0.12f) : Ui.mix(Ui.TEXT, col, 0.55f);
                strong = on ? 0xFFFFFFFF : Ui.TEXT;
                quiet = on ? 0xD9FFFFFF : Ui.alpha(Ui.mix(Ui.TEXT, col, 0.3f), 0.85f);
            }

            label.setTextSize(Math.max(Ui.dp(10), Math.min(Ui.dp(13), h * 0.16f)));
            label.setColor(head);
            float labelBase = b.top + pad - label.ascent();
            c.drawText(names[i], b.left + pad, labelBase, label);

            boolean roomSub = sub[i].length() > 0 && h >= Ui.dp(72);
            small.setTextSize(Math.max(Ui.dp(9.5f), Math.min(Ui.dp(12), h * 0.135f)));
            float subBase = b.bottom - pad - small.descent();
            float bottomLimit = roomSub ? subBase + small.ascent() - Ui.dp(2) : b.bottom - pad;

            boolean bars = w >= Ui.dp(84);
            float bw = bars ? Math.min(w * 0.34f, Ui.dp(48)) : 0;
            float avail = w - 2 * pad;
            float size = Math.min((bottomLimit - labelBase) * 0.95f, Math.min(Ui.dp(34), w * 0.26f));
            big.setTextSize(Math.max(Ui.dp(12), size));
            while (big.measureText(value[i]) > avail && big.getTextSize() > Ui.dp(11)) big.setTextSize(big.getTextSize() * 0.92f);
            big.setColor(strong);
            float bigBase = (labelBase + Ui.dp(2) + bottomLimit) / 2f - (big.ascent() + big.descent()) / 2f;
            c.drawText(value[i], b.left + pad, bigBase, big);

            if (roomSub) {
                small.setColor(quiet);
                String t = i == 3 && ping.length() > 0 ? sub[i] + "  ·  " + ping : sub[i];
                // "53°C · 1.0 / 4.0 GB" too long for the card: the first part alone, never a cut-off line
                int dot = t.indexOf("  ·  ");
                if (dot > 0 && small.measureText(t) > w - 2 * pad) t = t.substring(0, dot);
                c.drawText(Ui.fit(small, t, w - 2 * pad), b.left + pad, subBase, small);
            }

            if (bars) {
                // the last few seconds as small rounded bars, the newest one solid
                float[] v = series(i);
                int count = 6;
                // in the top right corner, level with the label
                float bb = labelBase, bt = Math.max(b.top + pad * 0.6f, bb - Math.max(Ui.dp(14), h * 0.2f));
                float right = b.right - pad, step = bw / count, barW = Math.max(Ui.dp(3), step * 0.55f);
                float max = maxOf(i, v, v.length - count);
                for (int k = 0; k < count; k++) {
                    int idx = v.length - count + k;
                    float f = idx >= 0 ? Math.max(0.08f, Math.min(1f, v[idx] / max)) : 0.08f;
                    float x = right - bw + k * step + (step - barW) / 2;
                    boolean last = k == count - 1;
                    bar.setColor(on && !pale ? (last ? 0xFFFFFFFF : 0x66FFFFFF) : (last ? col : Ui.alpha(col, 0.38f)));
                    r.set(x, bb - (bb - bt) * f, x + barW, bb);
                    c.drawRoundRect(r, Ui.corner(barW / 2), Ui.corner(barW / 2), bar);
                }
            }
        }
    }

    // ================================================================== shortcuts

    /** Ids of the program shortcuts open on the PC (from the "running" message). */
    static final java.util.Set<String> RUNNING = new java.util.HashSet<>();

    static void running(JSONObject m) {
        RUNNING.clear();
        JSONArray ids = m.optJSONArray("ids");
        for (int i = 0; ids != null && i < ids.length(); i++) RUNNING.add(ids.optString(i));
    }

    /** A shortcut's colour (its tint and icon): the user's own, or (left at the default) the style's colour. */
    static int shortcutColor(String hex) {
        if (hex == null || hex.length() == 0 || "#1E2633".equalsIgnoreCase(hex))
            return Ui.hue();
        return Ui.parseColor(hex, Ui.PANEL2);
    }

    static Ui.Tile shortcutTile(final Host host, JSONObject s) {
        Ui.Tile tile = new Ui.Tile(host.ctx());
        tile.id = s.optString("id");
        tile.label = s.optString("label");
        tile.color = shortcutColor(s.optString("color"));
        tile.glossy = true;
        tile.radiusDp = 14;
        tile.running = RUNNING.contains(tile.id);
        String kind = s.optString("kind");
        String icon = s.isNull("icon") ? null : s.optString("icon", null);
        if (icon != null && icon.length() > 0) {
            try {
                byte[] bytes = android.util.Base64.decode(icon, android.util.Base64.DEFAULT);
                tile.icon = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            } catch (Exception ignored) { }
        }
        if (tile.icon == null) {
            String glyph = s.optString("glyph", "");
            if (Icons.has(glyph) && !("apps".equals(glyph) && "app".equals(kind))) tile.iconName = glyph;
            else tile.letter = tile.label.length() > 0 ? tile.label.substring(0, 1).toUpperCase(Locale.getDefault()) : "?";
        }
        tile.onPress(new Ui.Press() {
            @Override public void onPress(Ui.Tile t) { host.track(t, host.send("run", "id", t.id)); }
        });
        return tile;
    }

    /** All shortcuts, as many columns as fit, scrolling when there are more. */
    static final class Shortcuts extends Widget {
        private final Ui.TileGrid grid;
        private final TextView empty;

        Shortcuts(Host h, JSONObject s) {
            super(h, s);
            setBackgroundDrawable(null); // the tiles are the card
            setPadding(0, 0, 0, 0);
            ScrollView scroll = new ScrollView(c());
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setOverScrollMode(OVER_SCROLL_NEVER);
            FrameLayout box = new FrameLayout(c());
            grid = new Ui.TileGrid(c());
            grid.minTileDp = "s".equals(opt("tile")) ? 84 : "l".equals(opt("tile")) ? 150 : 112;
            // cards a little taller than wide, columns about a quarter of a card apart and rows a little more
            grid.aspect = 1.06f;
            grid.gapDp = Math.round(grid.minTileDp * 0.2f);
            grid.rowGapDp = Math.round(grid.minTileDp * 0.3f);
            box.addView(grid);
            empty = text(15, Ui.MUTED, false);
            empty.setText(R.string.no_shortcuts);
            empty.setVisibility(GONE);
            box.addView(empty);
            scroll.addView(box);
            addView(scroll, fill());
        }

        @Override void update(String type, JSONObject m) {
            if ("running".equals(type)) {
                running(m);
                for (int i = 0; i < grid.getChildCount(); i++) {
                    View v = grid.getChildAt(i);
                    if (v instanceof Ui.Tile) { Ui.Tile t = (Ui.Tile) v; t.running = RUNNING.contains(t.id); t.invalidate(); }
                }
                return;
            }
            if (!"layout".equals(type)) return;
            grid.removeAllViews();
            JSONArray list = m.optJSONArray("shortcuts");
            int n = list == null ? 0 : list.length();
            for (int i = 0; i < n; i++) {
                JSONObject s = list.optJSONObject(i);
                if (s == null) continue;
                Ui.Tile t = shortcutTile(host, s);
                t.radiusDp = radius;
                if (!on("labels", true)) t.label = "";
                grid.addView(t);
            }
            empty.setVisibility(n == 0 ? VISIBLE : GONE);
        }
    }

    /** One shortcut filling its cells. */
    static final class OneShortcut extends Widget {
        OneShortcut(Host h, JSONObject s) {
            super(h, s);
            setBackgroundDrawable(null);
            setPadding(0, 0, 0, 0);
        }

        @Override void update(String type, JSONObject m) {
            if ("running".equals(type)) {
                running(m);
                if (getChildCount() > 0 && getChildAt(0) instanceof Ui.Tile) {
                    Ui.Tile t = (Ui.Tile) getChildAt(0);
                    t.running = RUNNING.contains(t.id);
                    t.invalidate();
                }
                return;
            }
            if (!"layout".equals(type)) return;
            removeAllViews();
            JSONArray list = m.optJSONArray("shortcuts");
            String want = opt("shortcut");
            for (int i = 0; list != null && i < list.length(); i++) {
                JSONObject s = list.optJSONObject(i);
                if (s != null && want.equals(s.optString("id"))) {
                    Ui.Tile t = shortcutTile(host, s);
                    t.radiusDp = radius;
                    if (!on("labels", true)) t.label = "";
                    addView(t, fill());
                    return;
                }
            }
            Ui.Tile missing = new Ui.Tile(c());
            missing.label = "?";
            addView(missing, fill());
        }
    }

    // ================================================================== games

    static final class Games extends Widget {
        private final Ui.TileGrid steam, others;
        private final TextView steamTitle, othersTitle, empty;

        Games(Host h, JSONObject s) {
            super(h, s);
            setBackgroundDrawable(null);
            setPadding(0, 0, 0, 0);
            ScrollView scroll = new ScrollView(c());
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setOverScrollMode(OVER_SCROLL_NEVER);
            LinearLayout box = new LinearLayout(c());
            box.setOrientation(VERTICAL);
            steamTitle = title(R.string.games_steam);
            box.addView(steamTitle);
            steam = grid();
            box.addView(steam);
            othersTitle = title(R.string.games_other);
            box.addView(othersTitle);
            others = grid();
            box.addView(others);
            empty = text(15, Ui.MUTED, false);
            empty.setText(R.string.no_games);
            empty.setVisibility(GONE);
            box.addView(empty);
            scroll.addView(box);
            addView(scroll, fill());
        }

        private TextView title(int res) {
            TextView t = text(13, Ui.MUTED, true);
            t.setText(res);
            t.setPadding(Ui.dp(4), Ui.dp(6), 0, Ui.dp(6));
            t.setVisibility(GONE);
            return t;
        }

        private Ui.TileGrid grid() {
            Ui.TileGrid g = new Ui.TileGrid(c());
            g.aspect = 1.5f;
            g.minTileDp = "s".equals(opt("tile")) ? 76 : "l".equals(opt("tile")) ? 136 : 100;
            return g;
        }

        @Override void update(String type, JSONObject m) {
            if ("cover".equals(type)) {
                String id = m.optString("id");
                Bitmap b = host.cover(id);
                for (Ui.TileGrid g : new Ui.TileGrid[] {steam, others})
                    for (int i = 0; i < g.getChildCount(); i++) {
                        Ui.Tile t = (Ui.Tile) g.getChildAt(i);
                        if (id.equals(t.id)) { t.cover = b; t.invalidate(); }
                    }
                return;
            }
            if (!"games".equals(type)) return;
            boolean on = m.optBoolean("on");
            int a = fill(steam, on ? m.optJSONArray("games") : null);
            int b = fill(others, on && !"steam".equals(opt("show")) ? m.optJSONArray("others") : null);
            // titles only when both kinds are there; "other games" hides itself when there are none
            steamTitle.setVisibility(a > 0 && b > 0 ? VISIBLE : GONE);
            othersTitle.setVisibility(a > 0 && b > 0 ? VISIBLE : GONE);
            steam.setVisibility(a > 0 ? VISIBLE : GONE);
            others.setVisibility(b > 0 ? VISIBLE : GONE);
            empty.setVisibility(a + b == 0 ? VISIBLE : GONE);
        }

        private int fill(Ui.TileGrid grid, JSONArray games) {
            grid.removeAllViews();
            int n = games == null ? 0 : games.length();
            for (int i = 0; i < n; i++) {
                JSONObject g = games.optJSONObject(i);
                if (g == null) continue;
                Ui.Tile tile = new Ui.Tile(c());
                tile.id = g.optString("id");
                tile.label = g.optString("name");
                tile.letter = tile.label.length() > 0 ? tile.label.substring(0, 1).toUpperCase(Locale.getDefault()) : "?";
                tile.cover = host.cover(tile.id);
                tile.radiusDp = 12;
                tile.onPress(new Ui.Press() {
                    @Override public void onPress(Ui.Tile t) { host.track(t, host.send("game", "id", t.id)); }
                });
                grid.addView(tile);
            }
            return grid.getChildCount();
        }
    }

    // ================================================================== weather

    static int weatherText(int code) {
        if (code == 0) return R.string.wx_clear;
        if (code == 1) return R.string.wx_mostly_clear;
        if (code == 2) return R.string.wx_partly;
        if (code == 3) return R.string.wx_cloudy;
        if (code == 45 || code == 48) return R.string.wx_fog;
        if (code >= 51 && code <= 57) return R.string.wx_drizzle;
        if (code >= 61 && code <= 67) return R.string.wx_rain;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return R.string.wx_snow;
        if (code >= 80 && code <= 82) return R.string.wx_showers;
        if (code >= 95) return R.string.wx_thunder;
        return R.string.wx_cloudy;
    }

    // ================================================================== Claude usage

    /**
     * An AI tool's usage limits: Claude (type "quota"), Codex or GitHub Copilot. A bar per limit in the tool's own
     * colour, when it resets, and a plain sentence when the PC cannot read them (no sign-in, expired, offline).
     */
    static final class Quota extends Widget {
        private final String provider;
        private final int brand;
        private final TextView plan;
        private final LinearLayout rows;
        private JSONObject last;

        Quota(Host h, JSONObject s) {
            super(h, s);
            String type = s.optString("type");
            provider = "codex".equals(type) ? "codex" : "copilot".equals(type) ? "copilot" : "claude";
            brand = "codex".equals(provider) ? 0xFF10A37F : "copilot".equals(provider) ? 0xFF8957E5 : 0xFFD97757;
            LinearLayout head = row();
            head.setGravity(Gravity.CENTER_VERTICAL);
            View dot = new View(c());
            dot.setBackgroundDrawable(Ui.round(brand, 5));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(10), Ui.dp(10));
            dlp.rightMargin = Ui.dp(8);
            head.addView(dot, dlp);
            head.addView(title("codex".equals(provider) ? "Codex" : "copilot".equals(provider) ? "GitHub Copilot" : "Claude"), weight(1));
            plan = text(12, Ui.MUTED, false);
            plan.setSingleLine(true);
            head.addView(plan);
            addView(head);
            ScrollView sc = new ScrollView(c());
            sc.setVerticalScrollBarEnabled(false);
            rows = new LinearLayout(c());
            rows.setOrientation(VERTICAL);
            sc.addView(rows);
            addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            note(c().getString(R.string.fb_loading));
        }

        @Override void tick() {
            if (last != null && System.currentTimeMillis() / 1000 % 60 == 0) draw(last); // reset countdowns
        }

        @Override void update(String type, JSONObject m) {
            if ("claude".equals(provider) ? !"quota".equals(type) : !"ai".equals(type)) return;
            last = "claude".equals(provider) ? m : m.optJSONObject(provider);
            if (last != null) draw(last);
        }

        private void note(String text) {
            rows.removeAllViews();
            TextView t = text(13, Ui.MUTED, false);
            t.setText(text);
            t.setPadding(0, Ui.dp(8), 0, 0);
            rows.addView(t);
        }

        private void draw(JSONObject m) {
            String err = m.isNull("error") ? null : m.optString("error");
            String p = m.isNull("plan") ? "" : m.optString("plan");
            plan.setText(p.length() > 0 ? Character.toUpperCase(p.charAt(0)) + p.substring(1) : "");
            if ("claude".equals(provider) && !m.optBoolean("on")) { note(c().getString(R.string.widget_off)); return; }
            JSONArray limits = m.optJSONArray("limits");
            int count = limits == null ? 0 : Math.min(4, limits.length());
            if (count == 0) { note(message(err)); return; }
            rows.removeAllViews();
            long now = System.currentTimeMillis();
            for (int i = 0; i < count; i++) {
                JSONObject l = limits.optJSONObject(i);
                if (l == null) continue;
                LinearLayout r = row();
                r.setPadding(0, Ui.dp(i == 0 ? 6 : 10), 0, Ui.dp(5));
                String label = kind(l.optString("kind"));
                if (!l.isNull("model") && l.optString("model").length() > 0) label += " · " + l.optString("model");
                TextView name = text(12, Ui.MUTED, true);
                name.setText(label);
                name.setSingleLine(true);
                name.setEllipsize(TextUtils.TruncateAt.END);
                r.addView(name, weight(1));
                double pct = l.optDouble("percent", 0);
                TextView value = text(13, pct >= 90 ? Ui.DANGER : Ui.TEXT, true);
                value.setText(Math.round(pct) + "%");
                r.addView(value);
                rows.addView(r);
                Ui.Bar bar = new Ui.Bar(c());
                bar.tint = brand;
                bar.set(pct);
                rows.addView(bar);
                if (!l.isNull("resetsAt")) {
                    long left = l.optLong("resetsAt") - now;
                    if (left > 0) {
                        TextView reset = text(11, Ui.MUTED, false);
                        reset.setText(c().getString(R.string.quota_resets, duration(c(), left)));
                        reset.setPadding(0, Ui.dp(4), 0, 0);
                        rows.addView(reset);
                    }
                }
            }
            String foot = null;
            if ("log".equals(m.optString("source")) && !m.isNull("updated"))
                foot = c().getString(R.string.ai_from_log, duration(c(), Math.max(60000, now - m.optLong("updated"))));
            else if ("expired".equals(err)) foot = message(err);
            else if ("offline".equals(err)) foot = c().getString(R.string.quota_offline);
            if (foot != null) {
                TextView e = text(11, "offline".equals(err) || "expired".equals(err) ? Ui.WARN : Ui.MUTED, false);
                e.setText(foot);
                e.setPadding(0, Ui.dp(8), 0, 0);
                rows.addView(e);
            }
        }

        private String kind(String k) {
            switch (k) {
                case "session": return c().getString(R.string.quota_session);
                case "weekly": return c().getString(R.string.quota_weekly);
                case "premium": return c().getString(R.string.ai_premium);
                case "chat": return c().getString(R.string.ai_chat);
                case "completions": return c().getString(R.string.ai_completions);
                default: return k;
            }
        }

        /** Why there are no bars, in a sentence. */
        private String message(String err) {
            if (err == null) return c().getString(R.string.ai_no_data);
            switch (err) {
                case "no-signin": return c().getString(R.string.ai_claude_signin);
                case "expired": return c().getString("claude".equals(provider) ? R.string.ai_claude_expired : R.string.ai_expired);
                case "offline": return c().getString(R.string.quota_offline);
                case "not-found": return c().getString("codex".equals(provider) ? R.string.ai_codex_missing : R.string.ai_copilot_missing);
                case "unlimited": return c().getString(R.string.ai_unlimited);
                case "no-data": return c().getString("codex".equals(provider) ? R.string.ai_codex_nodata : R.string.ai_no_data);
                default: return c().getString(R.string.ai_unreadable, err);
            }
        }
    }

    // ================================================================== OBS

    static final class Obs extends Widget {
        private final TextView status;
        private long streamStart, recordStart, offset;
        private boolean connected;
        private final LinearLayout body, scenes;
        private final Ui.Tile stream, record;

        Obs(Host h, JSONObject s) {
            super(h, s);
            LinearLayout head = row();
            head.addView(title("OBS"), weight(1));
            status = text(12, Ui.MUTED, false);
            head.addView(status);
            addView(head);
            body = new LinearLayout(c());
            body.setOrientation(VERTICAL);
            LinearLayout buttons = row();
            buttons.setPadding(0, Ui.dp(8), 0, 0);
            stream = button(c().getString(R.string.obs_stream), "obs", "a", "stream");
            record = button(c().getString(R.string.obs_record), "obs", "a", "record");
            for (Ui.Tile t : new Ui.Tile[] {stream, record}) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(52), 1f);
                lp.setMargins(0, 0, Ui.dp(8), 0);
                buttons.addView(t, lp);
            }
            body.addView(buttons);
            HorizontalScrollView sc = new HorizontalScrollView(c());
            sc.setHorizontalScrollBarEnabled(false);
            scenes = new LinearLayout(c());
            scenes.setOrientation(HORIZONTAL);
            scenes.setPadding(0, Ui.dp(8), 0, 0);
            sc.addView(scenes);
            body.addView(sc);
            addView(body);
            showOff(true, body);
        }

        @Override void tick() {
            if (status.getVisibility() != VISIBLE) return;
            long now = System.currentTimeMillis() + offset;
            if (!connected) { status.setText(R.string.obs_offline); status.setTextColor(Ui.WARN); return; }
            StringBuilder sb = new StringBuilder();
            if (streamStart > 0) sb.append("● ").append(c().getString(R.string.obs_live)).append(' ').append(MoreWidgets.hms((now - streamStart) / 1000));
            if (recordStart > 0) { if (sb.length() > 0) sb.append("   "); sb.append("⏺ ").append(MoreWidgets.hms((now - recordStart) / 1000)); }
            status.setText(sb.toString());
            status.setTextColor(streamStart > 0 || recordStart > 0 ? Ui.DANGER : Ui.MUTED);
        }

        @Override void update(String type, JSONObject m) {
            if (!"obs".equals(type)) return;
            boolean on = m.optBoolean("on");
            showOff(!on, body);
            status.setVisibility(on ? VISIBLE : GONE);
            if (!on) return;
            connected = m.optBoolean("connected");
            boolean streaming = m.optBoolean("streaming"), recording = m.optBoolean("recording");
            streamStart = streaming ? m.optLong("streamStart") : 0;
            recordStart = recording ? m.optLong("recordStart") : 0;
            offset = MoreWidgets.obsOffset(m);
            tick();
            stream.setToggle(streaming, 0xFFFF453A);
            record.setToggle(recording, m.optBoolean("recordPaused") ? 0xFFFFB020 : 0xFFFF453A);
            scenes.removeAllViews();
            JSONArray list = m.optJSONArray("scenes");
            String current = m.isNull("scene") ? "" : m.optString("scene");
            int n = list == null ? 0 : Math.min(16, list.length());
            for (int i = 0; i < n; i++) {
                final String name = list.optString(i);
                Ui.Tile t = new Ui.Tile(c());
                t.label = name;
                t.radiusDp = 10;
                boolean live = name.equals(current);
                t.color = live ? Ui.alpha(Ui.hue(), 0.85f) : Ui.PANEL2;
                if (live) t.ink = 0xFFFFFFFF;
                t.onPress(new Ui.Press() {
                    @Override public void onPress(Ui.Tile tile) { host.track(tile, host.send("obs", "a", "scene", "scene", name)); }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(118), Ui.dp(44));
                lp.rightMargin = Ui.dp(8);
                scenes.addView(t, lp);
            }
        }
    }

    // ================================================================== Discord

    static final class Discord extends Widget {
        private final TextView status;
        private final LinearLayout body, members;
        private final Ui.Tile mic, deaf;

        Discord(Host h, JSONObject s) {
            super(h, s);
            LinearLayout head = row();
            head.addView(title("Discord"));
            status = text(12, Ui.MUTED, false);
            status.setSingleLine(true);
            status.setEllipsize(TextUtils.TruncateAt.END);
            status.setGravity(Gravity.RIGHT);
            head.addView(status, weight(1));
            addView(head);
            body = new LinearLayout(c());
            body.setOrientation(VERTICAL);
            LinearLayout buttons = row();
            buttons.setPadding(0, Ui.dp(8), 0, 0);
            mic = button(c().getString(R.string.discord_mic), "discord", "a", "mute");
            deaf = button(c().getString(R.string.discord_deaf), "discord", "a", "deaf");
            for (Ui.Tile t : new Ui.Tile[] {mic, deaf}) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(52), 1f);
                lp.setMargins(0, 0, Ui.dp(8), 0);
                buttons.addView(t, lp);
            }
            body.addView(buttons);
            members = new LinearLayout(c());
            members.setOrientation(VERTICAL);
            members.setPadding(0, Ui.dp(6), 0, 0);
            body.addView(members);
            addView(body);
            showOff(true, body);
        }

        @Override void update(String type, JSONObject m) {
            if (!"discord".equals(type)) return;
            boolean on = m.optBoolean("on");
            showOff(!on, body);
            status.setVisibility(on ? VISIBLE : GONE);
            if (!on) return;
            boolean authorized = m.optBoolean("authorized");
            String channel = m.isNull("channel") ? null : m.optString("channel");
            status.setText(!m.optBoolean("connected") ? c().getString(R.string.discord_offline)
                    : !authorized ? c().getString(R.string.discord_authorize)
                    : channel != null ? channel : c().getString(R.string.discord_no_channel));
            status.setTextColor(authorized ? Ui.MUTED : Ui.WARN);
            // switches: on = the microphone / headset is open
            mic.setToggle(!m.optBoolean("mute"), 0xFF23A55A);
            deaf.setToggle(!m.optBoolean("deaf"), 0xFF23A55A);
            members.removeAllViews();
            JSONArray list = m.optJSONArray("members");
            int n = list == null ? 0 : Math.min(Math.max(2, ch * 2), list.length());
            for (int i = 0; i < n; i++) {
                JSONObject mem = list.optJSONObject(i);
                if (mem == null) continue;
                LinearLayout r = row();
                r.setPadding(0, Ui.dp(3), 0, 0);
                View dot = new View(c());
                boolean speaking = mem.optBoolean("speaking");
                dot.setBackgroundDrawable(Ui.round(speaking ? 0xFF23A55A : Ui.track(Ui.hue()), 4));
                r.addView(dot, new LinearLayout.LayoutParams(Ui.dp(8), Ui.dp(8)));
                TextView name = text(13, speaking ? Ui.TEXT : Ui.MUTED, speaking);
                String label = mem.optString("name");
                if (mem.optBoolean("deafened")) label += "  (x)";
                else if (mem.optBoolean("muted")) label += "  (-)";
                name.setText(label);
                name.setSingleLine(true);
                name.setPadding(Ui.dp(8), 0, 0, 0);
                r.addView(name);
                members.addView(r);
            }
        }
    }

    // ================================================================== helpers

    static String fmt1(double v) { return String.format(Locale.US, "%.1f", v); }

    static String rate(double b) {
        if (b > 1048576) return String.format(Locale.US, "%.1f MB/s", b / 1048576);
        if (b > 1024) return Math.round(b / 1024) + " KB/s";
        return Math.round(b) + " B/s";
    }

    static String duration(Context c, long ms) {
        long minutes = Math.max(1, ms / 60000);
        if (minutes >= 24 * 60) return c.getString(R.string.dur_dh, (int) (minutes / 1440), (int) (minutes % 1440 / 60));
        if (minutes >= 60) return c.getString(R.string.dur_hm, (int) (minutes / 60), (int) (minutes % 60));
        return c.getString(R.string.dur_m, (int) minutes);
    }
}
