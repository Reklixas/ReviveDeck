package app.revivedeck;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.os.SystemClock;
import android.os.Vibrator;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** Widgets added in v0.5: computer control, timers, more clocks and weather, OBS extras. */
final class MoreWidgets {
    private MoreWidgets() {}

    static Widgets.Widget create(Widgets.Host h, JSONObject spec) {
        switch (spec.optString("type")) {
            case "touchpad": return new Touchpad(h, spec);
            case "netq": return new NetQWidget(h, spec);
            case "market": return new MarketWidget(h, spec);
            case "usage": return new UsageWidget(h, spec);
            case "notify": return new NotifyWidget(h, spec);
            case "mail": return new MailWidget(h, spec);
            case "agents": return new AgentWidget(h, spec);
            case "vault": return new VaultWidget(h, spec);
            case "keyboard": return new KeyboardWidget(h, spec);
            case "mixer": return new MixerWidget(h, spec);
            case "mic": return new Mic(h, spec);
            case "power": return new PowerWidget(h, spec);
            case "procs": return new ProcsWidget(h, spec);
            case "disks": return new Disks(h, spec);
            case "countdown": return new Countdown(h, spec);
            case "stopwatch": return new StopwatchWidget(h, spec);
            case "pomodoro": return new Pomodoro(h, spec);
            case "worldclock": return new WorldClock(h, spec);
            case "analog": return new AnalogW(h, spec);
            case "forecast": return new WeatherWidget(h, spec);
            case "onair": return new OnAirW(h, spec);
            case "obs-replay": return new ObsReplay(h, spec);
            case "obs-sources": return new ObsSources(h, spec);
            case "obs-mixer": return new ObsMixer(h, spec);
            default: return null;
        }
    }

    // ================================================================== shared helpers

    /** The last 90 seconds of the PC's numbers, kept whatever page is showing (fed by every "sys" message). */
    static final class History {
        static final int N = 90;
        static final float[] cpu = new float[N], gpu = new float[N], ram = new float[N], net = new float[N];
        static int count;

        static void add(JSONObject m) {
            shift(cpu, (float) m.optDouble("cpu", 0));
            JSONObject g = m.optJSONObject("gpu");
            shift(gpu, g == null ? 0 : (float) g.optDouble("load", 0));
            JSONObject r = m.optJSONObject("ram");
            shift(ram, r == null || r.optDouble("total") <= 0 ? 0 : (float) (100 * r.optDouble("used") / r.optDouble("total")));
            JSONObject n = m.optJSONObject("net");
            shift(net, n == null ? 0 : (float) n.optDouble("down", 0));
            count = Math.min(N, count + 1);
        }

        private static void shift(float[] a, float v) {
            System.arraycopy(a, 1, a, 0, a.length - 1);
            a[a.length - 1] = v;
        }

        static float[] last(float[] a) {
            float[] out = new float[count];
            System.arraycopy(a, N - count, out, 0, count);
            return out;
        }
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("widgets", Context.MODE_PRIVATE); }

    /** The notification sound, plus a buzz where the tablet can vibrate. */
    static void ring(Context c) {
        try {
            Ringtone r = RingtoneManager.getRingtone(c, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION));
            if (r != null) r.play();
        } catch (Exception ignored) { }
        try {
            Vibrator v = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null) v.vibrate(new long[] {0, 400, 200, 400}, -1);
        } catch (Exception ignored) { }
    }

    /** 3725 s → "1:02:05", 125 s → "2:05". */
    static String hms(long seconds) {
        seconds = Math.max(0, seconds);
        long h = seconds / 3600, m = seconds % 3600 / 60, s = seconds % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, s) : String.format(Locale.US, "%d:%02d", m, s);
    }

    static Ui.Tile tile(Context c, String label, int color) {
        Ui.Tile t = new Ui.Tile(c);
        t.label = label;
        t.color = color;
        t.radiusDp = 12;
        return t;
    }

    static LinearLayout.LayoutParams cellLp(float weight, int heightDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, heightDp <= 0 ? ViewGroup.LayoutParams.MATCH_PARENT : Ui.dp(heightDp), weight);
        lp.setMargins(0, 0, Ui.dp(8), 0);
        return lp;
    }

    // ================================================================== touchpad

    /**
     * One finger moves (with a little acceleration), a tap clicks, two fingers scroll, a two-finger tap right-clicks,
     * tap-then-hold drags. Moves are gathered and sent every 16 ms: smooth, and never more than 60 messages a second.
     */
    static final class Touchpad extends Widgets.Widget {
        Touchpad(Widgets.Host h, JSONObject s) {
            super(h, s);
            setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(8), Ui.dp(8));
            Pad pad = new Pad(c(), h);
            try { if (opt("speed").length() > 0) pad.speed = Float.parseFloat(opt("speed")); } catch (NumberFormatException ignored) { }
            addView(pad, fill());
            LinearLayout buttons = row();
            buttons.setPadding(0, Ui.dp(8), 0, 0);
            Ui.Tile left = tile(c(), c().getString(R.string.tp_left), Ui.PANEL2);
            Ui.Tile right = tile(c(), c().getString(R.string.tp_right), Ui.PANEL2);
            left.onPress(t -> host.send("click", "b", "left", "a", "click"));
            right.onPress(t -> host.send("click", "b", "right", "a", "click"));
            buttons.addView(left, cellLp(1, 44));
            buttons.addView(right, cellLp(1, 44));
            addView(buttons);
        }
    }

    static final class Pad extends View {
        private final Widgets.Host host;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float lastX, lastY, sendX, sendY, scrollY, downX, downY;
        private long downAt, lastTapAt;
        private int maxPointers;
        private boolean moved, dragging, flushQueued;
        private final float slop;
        float speed = 1f;

        Pad(Context c, Widgets.Host host) {
            super(c);
            this.host = host;
            slop = Ui.dp(6);
        }

        private final Runnable flush = new Runnable() {
            @Override public void run() {
                flushQueued = false;
                int dx = Math.round(sendX), dy = Math.round(sendY);
                if (dx != 0 || dy != 0) {
                    host.send("mouse", "dx", dx, "dy", dy);
                    sendX -= dx;
                    sendY -= dy;
                }
                int sy = Math.round(scrollY);
                if (sy != 0) {
                    host.send("scroll", "dy", sy);
                    scrollY -= sy;
                }
            }
        };

        private void queue() {
            if (flushQueued) return;
            flushQueued = true;
            postDelayed(flush, 16);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    lastX = downX = e.getX();
                    lastY = downY = e.getY();
                    downAt = SystemClock.uptimeMillis();
                    moved = false;
                    maxPointers = 1;
                    // tap, then touch again quickly and hold: drag
                    if (downAt - lastTapAt < 300) { dragging = true; host.send("click", "b", "left", "a", "down"); }
                    invalidate();
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                    maxPointers = Math.max(maxPointers, e.getPointerCount());
                    lastY = avgY(e);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (e.getPointerCount() >= 2) {
                        float y = avgY(e);
                        scrollY += (y - lastY) * 3f; // natural direction: content follows the fingers
                        lastY = y;
                        moved = true;
                        queue();
                        return true;
                    }
                    float dx = e.getX() - lastX, dy = e.getY() - lastY;
                    lastX = e.getX();
                    lastY = e.getY();
                    if (!moved && Math.abs(e.getX() - downX) < slop && Math.abs(e.getY() - downY) < slop) return true;
                    moved = true;
                    // the cursor moves the finger's distance times the chosen speed (Fare hızı), with only a light
                    // boost for quick flicks; a local "speed" here used to hide the setting and square the motion
                    float v = (float) Math.sqrt(dx * dx + dy * dy) / Ui.density;
                    float gain = 2f * speed * (1f + Math.min(0.5f, v * 0.02f));
                    sendX += dx / Ui.density * gain;
                    sendY += dy / Ui.density * gain;
                    queue();
                    return true;
                case MotionEvent.ACTION_POINTER_UP:
                    if (e.getPointerCount() == 2) {
                        int keep = e.getActionIndex() == 0 ? 1 : 0;
                        lastX = e.getX(keep);
                        lastY = e.getY(keep);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    long held = SystemClock.uptimeMillis() - downAt;
                    if (dragging) {
                        dragging = false;
                        host.send("click", "b", "left", "a", "up");
                    } else if (!moved && held < 250 && e.getActionMasked() == MotionEvent.ACTION_UP) {
                        host.send("click", "b", maxPointers >= 2 ? "right" : "left", "a", "click");
                        lastTapAt = SystemClock.uptimeMillis();
                    }
                    invalidate();
                    return true;
            }
            return true;
        }

        private static float avgY(MotionEvent e) {
            float y = 0;
            for (int i = 0; i < e.getPointerCount(); i++) y += e.getY(i);
            return y / e.getPointerCount();
        }

        @Override protected void onDraw(Canvas c) {
            r.set(0, 0, getWidth(), getHeight());
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Ui.skin == null ? Ui.PANEL2 : Ui.track(Ui.hue()));
            c.drawRoundRect(r, Ui.corner(Ui.dp(14)), Ui.corner(Ui.dp(14)), paint);
            paint.setColor(0x10FFFFFF);
            float step = Ui.dp(24);
            for (float x = step; x < getWidth(); x += step)
                for (float y = step; y < getHeight(); y += step) c.drawCircle(x, y, Ui.dp(1.2f), paint);
            if (dragging) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Ui.dp(2));
                paint.setColor(Ui.accent);
                c.drawRoundRect(r, Ui.corner(Ui.dp(14)), Ui.corner(Ui.dp(14)), paint);
            }
        }
    }

    // ================================================================== app volumes

    // ================================================================== microphone

    static final class Mic extends Widgets.Widget {
        private final Ui.Tile big;
        private final Ui.Slider slider;
        private final TextView name;
        private boolean muted;

        Mic(Widgets.Host h, JSONObject s) {
            super(h, s);
            name = text(12, Ui.MUTED, false);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            addView(name);
            big = tile(c(), c().getString(R.string.mic_on), Ui.PANEL2);
            big.onPress(t -> host.track(t, host.send("mic", "mute", !muted)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            lp.topMargin = Ui.dp(6);
            addView(big, lp);
            slider = new Ui.Slider(c());
            slider.onChange((v, done) -> host.send("mic", "v", v));
            if (ch >= 2) addView(slider);
            if (ch >= 2 || cw >= 3) {
                Ui.Tile panic = tile(c(), c().getString(R.string.mic_panic), 0xFF4A1A22);
                panic.onPress(t -> host.track(t, host.send("mic", "mute", true, "all", true)));
                LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(44));
                plp.topMargin = Ui.dp(6);
                addView(panic, plp);
            }
        }

        @Override void update(String type, JSONObject m) {
            if (!"mic".equals(type)) return;
            JSONObject mic = m.optJSONObject("mic");
            if (mic == null || !mic.optBoolean("has")) {
                name.setText(R.string.mic_none);
                return;
            }
            muted = mic.optBoolean("muted");
            name.setText(mic.optString("name"));
            big.label = c().getString(muted ? R.string.mic_off : R.string.mic_on);
            big.color = muted ? 0xFFB3261E : 0xFF0F5132;
            big.invalidate();
            slider.set(mic.optInt("vol"));
        }
    }

    // ================================================================== power

    // ================================================================== processes

    // ================================================================== memory and disks

    static final class Disks extends Widgets.Widget {
        private final LinearLayout rows;
        private final TextView uptime;

        Disks(Widgets.Host h, JSONObject s) {
            super(h, s);
            LinearLayout head = row();
            head.addView(title(c().getString(R.string.disks_title)), weight(1));
            uptime = text(11, Ui.MUTED, false);
            head.addView(uptime);
            addView(head);
            ScrollView sc = new ScrollView(c());
            sc.setVerticalScrollBarEnabled(false);
            rows = new LinearLayout(c());
            rows.setOrientation(VERTICAL);
            sc.addView(rows);
            addView(sc, fill());
        }

        @Override void update(String type, JSONObject m) {
            if (!"sys".equals(type)) return;
            rows.removeAllViews();
            index = 0;
            JSONObject r = m.optJSONObject("ram");
            if (r != null) bar("RAM", r.optDouble("used"), r.optDouble("total"));
            JSONObject g = m.optJSONObject("gpu");
            if (g != null && !g.isNull("memUsed") && !g.isNull("memTotal")) bar("VRAM", g.optDouble("memUsed"), g.optDouble("memTotal"));
            JSONArray disks = m.optJSONArray("disks");
            for (int i = 0; disks != null && i < disks.length(); i++) {
                JSONObject d = disks.optJSONObject(i);
                if (d != null) bar(d.optString("name"), d.optDouble("used"), d.optDouble("total"));
            }
            long up = m.optLong("uptime");
            uptime.setText(up > 0 ? c().getString(R.string.uptime, Widgets.duration(c(), up * 1000)) : "");
        }

        private int index;

        /** [● RAM ............ 11.9 / 31.8 GB  (37%)], and under it a bar in the row's own colour. */
        private void bar(String label, double used, double total) {
            if (total <= 0) return;
            double p = 100 * used / total;
            int col = p >= 90 ? Ui.DANGER : Ui.stat(index++);
            LinearLayout r = row();
            r.setPadding(0, Ui.dp(rows.getChildCount() == 0 ? 6 : 12), 0, Ui.dp(6));
            View dot = new View(c());
            dot.setBackgroundDrawable(Ui.round(col, 4));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(8), Ui.dp(8));
            dlp.rightMargin = Ui.dp(8);
            r.addView(dot, dlp);
            TextView l = text(13, Ui.TEXT, true);
            l.setText(label);
            l.setSingleLine(true);
            r.addView(l, weight(1));
            TextView v = text(12, Ui.MUTED, false);
            v.setText(Widgets.fmt1(used) + " / " + Widgets.fmt1(total) + " GB");
            v.setSingleLine(true);
            r.addView(v);
            TextView pill = text(11, Ui.TEXT, true);
            pill.setText(Math.round(p) + "%");
            pill.setTextColor(Ui.light ? Ui.mix(col, 0xFF000000, 0.3f) : Ui.mix(col, 0xFFFFFFFF, 0.25f));
            android.graphics.drawable.GradientDrawable pg = new android.graphics.drawable.GradientDrawable();
            pg.setColor(Ui.alpha(col, 0.18f));
            pg.setStroke(Math.max(1, Ui.dp(1)), Ui.alpha(col, 0.4f));
            pg.setCornerRadius(Ui.corner(Ui.dp(8)));
            pill.setBackgroundDrawable(pg);
            pill.setPadding(Ui.dp(7), Ui.dp(2), Ui.dp(7), Ui.dp(2));
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            plp.leftMargin = Ui.dp(8);
            r.addView(pill, plp);
            rows.addView(r);
            Ui.Bar b = new Ui.Bar(c());
            b.tint = col;
            b.set(p);
            rows.addView(b);
        }
    }

    // ================================================================== countdown

    static final class Countdown extends Widgets.Widget {
        private final TextView label, left;
        private long target;

        Countdown(Widgets.Host h, JSONObject s) {
            super(h, s);
            setGravity(Gravity.CENTER);
            float size = 16;
            try { size = Math.max(10, Math.min(32, Float.parseFloat(opt("labelSize")))); } catch (Exception ignored) { }
            label = text(size, Ui.MUTED, true);
            label.setGravity(Gravity.CENTER);
            left = text(ch >= 2 ? 34 : 24, Ui.TEXT, true);
            left.setGravity(Gravity.CENTER);
            addView(label);
            addView(left);
            String name = opt("label");
            label.setText(name.length() > 0 ? name : c().getString(R.string.countdown_title));
            try {
                // "2026-12-31T20:00" from the editor's date-time box, in the tablet's time zone
                SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US);
                target = f.parse(opt("at")).getTime();
            } catch (Exception e) {
                target = 0;
            }
            tick();
        }

        @Override void tick() {
            if (target == 0) { left.setText(R.string.countdown_set); left.setTextSize(13); return; }
            long s = (target - System.currentTimeMillis()) / 1000;
            if (s <= 0) { left.setText(R.string.countdown_done); left.setTextColor(Ui.accent); return; }
            long d = s / 86400;
            left.setText(d >= 1 ? c().getString(R.string.dur_dh, (int) d, (int) (s % 86400 / 3600)) : hms(s));
        }
    }

    // ================================================================== pomodoro

    static final class Pomodoro extends Widgets.Widget {
        private final TextView phase, time;
        private final Ui.Bar bar;
        private final Ui.Tile startStop;
        private final String key;
        private final int focusMin, breakMin;
        private boolean onBreak;
        private long endAt, leftMs; // running: endAt > 0; paused: leftMs > 0

        Pomodoro(Widgets.Host h, JSONObject s) {
            super(h, s);
            key = "pomo_" + s.optString("id");
            focusMin = parse(opt("focus"), 25);
            breakMin = parse(opt("break"), 5);
            SharedPreferences p = prefs(c());
            onBreak = p.getBoolean(key + "_break", false);
            endAt = p.getLong(key + "_end", 0);
            leftMs = p.getLong(key + "_left", 0);
            phase = text(13, Ui.MUTED, true);
            phase.setGravity(Gravity.CENTER);
            addView(phase);
            time = text(ch >= 2 ? 40 : 28, Ui.TEXT, true);
            time.setGravity(Gravity.CENTER);
            addView(time, fill());
            bar = new Ui.Bar(c());
            addView(bar);
            LinearLayout buttons = row();
            buttons.setPadding(0, Ui.dp(8), 0, 0);
            startStop = tile(c(), "", Ui.PANEL2);
            startStop.onPress(t -> {
                long now = System.currentTimeMillis();
                if (endAt > 0) { leftMs = endAt - now; endAt = 0; }
                else { endAt = now + (leftMs > 0 ? leftMs : length()); leftMs = 0; }
                save();
            });
            Ui.Tile skip = tile(c(), c().getString(R.string.pomo_skip), Ui.PANEL2);
            skip.onPress(t -> next(false));
            buttons.addView(startStop, cellLp(1, 42));
            buttons.addView(skip, cellLp(1, 42));
            addView(buttons);
            save();
        }

        private static int parse(String s, int fallback) {
            try { int v = Integer.parseInt(s.trim()); return v > 0 ? v : fallback; } catch (Exception e) { return fallback; }
        }

        private long length() { return (onBreak ? breakMin : focusMin) * 60000L; }

        private void next(boolean autoStart) {
            onBreak = !onBreak;
            endAt = autoStart ? System.currentTimeMillis() + length() : 0;
            leftMs = 0;
            save();
        }

        private void save() {
            prefs(c()).edit().putBoolean(key + "_break", onBreak).putLong(key + "_end", endAt).putLong(key + "_left", leftMs).apply();
            phase.setText(onBreak ? R.string.pomo_break : R.string.pomo_focus);
            phase.setTextColor(onBreak ? 0xFF4FC3F7 : Ui.accent);
            startStop.label = c().getString(endAt > 0 ? R.string.sw_stop : R.string.sw_start);
            startStop.invalidate();
            tick();
        }

        @Override void tick() {
            long left = endAt > 0 ? endAt - System.currentTimeMillis() : leftMs > 0 ? leftMs : length();
            if (endAt > 0 && left <= 0) {
                ring(c());
                next(true); // the break starts by itself, and so does the next focus
                return;
            }
            time.setText(hms((left + 999) / 1000));
            bar.set(100.0 * (length() - left) / length());
        }
    }

    // ================================================================== world clocks

    /**
     * World clocks as a list: per row the city, "Bugün, 3 saat geride" under it, a sun or a moon, and the time large
     * and thin at the right: in the accent colour by day (07–19), quiet by night. Rows split by hairlines.
     */
    static final class WorldClock extends Widgets.Widget {
        private final List<TimeZone> zones = new ArrayList<>();
        private final List<String> names = new ArrayList<>();
        private final View board;

        WorldClock(Widgets.Host h, JSONObject s) {
            super(h, s);
            String raw = opt("zones").length() > 0 ? opt("zones") : "Europe/London, America/New_York, Asia/Tokyo";
            for (String id : raw.split(",")) {
                id = id.trim();
                if (id.length() == 0 || zones.size() >= 6) continue;
                zones.add(TimeZone.getTimeZone(id));
                String name = id.contains("/") ? id.substring(id.lastIndexOf('/') + 1) : id;
                names.add(name.replace('_', ' '));
            }
            board = new View(c()) {
                private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                private final Typeface thin = Typeface.create("sans-serif-light", Typeface.NORMAL);

                @Override protected void onDraw(Canvas c) {
                    float w = getWidth(), ht = getHeight();
                    int n = zones.size();
                    if (n == 0 || w <= 0) return;
                    boolean h24 = DateFormat.is24HourFormat(getContext());
                    long now = System.currentTimeMillis();
                    TimeZone here = TimeZone.getDefault();
                    int hereDay = dayOf(here, now);
                    float rowH = ht / n;
                    boolean roomy = w > Ui.dp(200) && rowH > Ui.dp(34);
                    float timeSize = Math.min(rowH * 0.62f, Ui.dp(40));
                    for (int i = 0; i < n; i++) {
                        TimeZone tz = zones.get(i);
                        float top = i * rowH, mid = top + rowH / 2;
                        if (i > 0) {
                            p.setColor(Ui.alpha(ink, 0.12f));
                            c.drawRect(0, top, w, top + Math.max(1, Ui.dp(1) / 2f), p);
                        }
                        Calendar cal = Calendar.getInstance(tz);
                        cal.setTimeInMillis(now);
                        int hour = cal.get(Calendar.HOUR_OF_DAY);
                        boolean day = hour >= 7 && hour < 19;
                        SimpleDateFormat f = new SimpleDateFormat(h24 ? "HH:mm" : "h:mm", Locale.getDefault());
                        f.setTimeZone(tz);
                        String time = f.format(new Date(now));
                        // the time at the right, thin and large
                        p.setTypeface(thin);
                        p.setTextSize(timeSize);
                        p.setTextAlign(Paint.Align.RIGHT);
                        p.setColor(day ? (Ui.light ? Ui.deep(Ui.accent) : Ui.accent) : muted);
                        float tw = p.measureText(time);
                        c.drawText(time, w, mid - (p.ascent() + p.descent()) / 2, p);
                        // sun or moon left of the time
                        float is = Math.min(rowH * 0.36f, Ui.dp(20)), ix = w - tw - is * 1.1f;
                        if (roomy) {
                            String icon = day ? "light_mode" : "bedtime";
                            if (Icons.has(icon)) {
                                p.setColor(day ? 0xFFF5C518 : muted);
                                Icons.draw(c, icon, ix, mid, is, p);
                            }
                        }
                        // the city and how far from here
                        float textRight = (roomy ? ix - is : w - tw) - Ui.dp(10);
                        p.setTypeface(Ui.bold);
                        p.setTextAlign(Paint.Align.LEFT);
                        p.setColor(ink);
                        p.setTextSize(Math.min(Ui.dp(16), rowH * 0.3f));
                        String sub = roomy ? offset(dayOf(tz, now) - hereDay, (tz.getOffset(now) - here.getOffset(now)) / 60000) : "";
                        float nameY = sub.length() > 0 ? mid - Ui.dp(1) : mid - (p.ascent() + p.descent()) / 2;
                        c.drawText(Ui.fit(p, names.get(i), textRight), 0, nameY, p);
                        if (sub.length() > 0) {
                            p.setTypeface(Ui.regular);
                            p.setColor(muted);
                            p.setTextSize(Math.min(Ui.dp(12.5f), rowH * 0.24f));
                            c.drawText(Ui.fit(p, sub, textRight), 0, mid - p.ascent() + Ui.dp(2), p);
                        }
                    }
                }
            };
            addView(board, fill());
            tick();
        }

        private static int dayOf(TimeZone tz, long now) {
            Calendar c = Calendar.getInstance(tz);
            c.setTimeInMillis(now);
            return c.get(Calendar.YEAR) * 400 + c.get(Calendar.DAY_OF_YEAR);
        }

        /** "Bugün, 3 saat geride", "Yarın, 5,5 saat ileride", "Bugün, aynı saat". */
        static String offset(int dayDiff, int minutes) {
            String d = dayDiff > 0 ? "Yarın" : dayDiff < 0 ? "Dün" : "Bugün";
            if (minutes == 0) return d + ", aynı saat";
            int m = Math.abs(minutes);
            String amount = m % 60 == 0 ? String.valueOf(m / 60) : String.format(Locale.getDefault(), "%.1f", m / 60f).replace('.', ',');
            return d + ", " + amount + " saat " + (minutes > 0 ? "ileride" : "geride");
        }

        @Override void tick() { board.invalidate(); }
    }

    // ================================================================== analog clock

    static final class AnalogW extends Widgets.Widget {
        private final Faces.Dial face;

        AnalogW(Widgets.Host h, JSONObject s) {
            super(h, s);
            face = new Faces.Dial(c());
            face.style = opt("style");
            // every dial brings its own face: no card behind it
            setBackgroundDrawable(null);
            setPadding(0, 0, 0, 0);
            if (opt("zone").length() > 0) face.zone = TimeZone.getTimeZone(opt("zone").trim());
            face.seconds = on("seconds", true);
            addView(face, fill());
        }

        @Override void tick() { face.invalidate(); }
    }

    // ================================================================== next calendar event, big

    // ================================================================== on air

    static final class OnAirW extends Widgets.Widget {
        private final TextView big, detail;
        private boolean mic, cam, live, rec;

        OnAirW(Widgets.Host h, JSONObject s) {
            super(h, s);
            setGravity(Gravity.CENTER);
            big = text(ch >= 2 ? 30 : 22, Ui.MUTED, true);
            big.setGravity(Gravity.CENTER);
            detail = text(12, Ui.MUTED, false);
            detail.setGravity(Gravity.CENTER);
            addView(big);
            addView(detail);
            draw();
        }

        @Override void update(String type, JSONObject m) {
            if ("onair".equals(type)) { mic = m.optBoolean("mic"); cam = m.optBoolean("cam"); draw(); }
            else if ("obs".equals(type)) { live = m.optBoolean("on") && m.optBoolean("streaming"); rec = m.optBoolean("on") && m.optBoolean("recording"); draw(); }
        }

        private void draw() {
            boolean on = mic || cam || live || rec;
            big.setText(on ? R.string.onair_on : R.string.onair_off);
            big.setTextColor(on ? 0xFFFFFFFF : Ui.MUTED);
            List<String> parts = new ArrayList<>();
            if (live) parts.add(c().getString(R.string.onair_live));
            if (rec) parts.add(c().getString(R.string.onair_rec));
            if (cam) parts.add(c().getString(R.string.onair_cam));
            if (mic) parts.add(c().getString(R.string.onair_mic));
            detail.setText(TextUtils.join(" · ", parts));
            detail.setTextColor(on ? 0xFFFFD6D6 : Ui.MUTED);
            android.graphics.drawable.GradientDrawable bg = Ui.card();
            if (on) { bg.setColor(0xFFB3261E); bg.setStroke(Ui.dp(2), 0xFFFF5D6C); }
            setBackgroundDrawable(bg);
        }
    }

    // ================================================================== OBS extras

    /** Shared by the OBS widgets: the agent's clock, so timers do not depend on the tablet's (often wrong) clock. */
    static long obsOffset(JSONObject m) {
        long agentNow = m.optLong("now");
        return agentNow > 0 ? agentNow - System.currentTimeMillis() : 0;
    }

    static final class ObsReplay extends Widgets.Widget {
        private final Ui.Tile replay, save, vcam;
        private final TextView status;

        ObsReplay(Widgets.Host h, JSONObject s) {
            super(h, s);
            LinearLayout head = row();
            head.addView(title("OBS"), weight(1));
            status = text(12, Ui.MUTED, false);
            head.addView(status);
            addView(head);
            LinearLayout r = row();
            r.setPadding(0, Ui.dp(8), 0, 0);
            replay = button(c().getString(R.string.obs_replay), "obs", "a", "replay");
            save = button(c().getString(R.string.obs_save_replay), "obs", "a", "save-replay");
            vcam = button(c().getString(R.string.obs_vcam), "obs", "a", "vcam");
            r.addView(replay, cellLp(1, 0));
            r.addView(save, cellLp(1.3f, 0));
            r.addView(vcam, cellLp(1, 0));
            addView(r, fill());
            showOff(true, r);
        }

        @Override void update(String type, JSONObject m) {
            if (!"obs".equals(type)) return;
            boolean on = m.optBoolean("on");
            showOff(!on, (View) replay.getParent());
            if (!on) return;
            boolean connected = m.optBoolean("connected");
            boolean hasReplay = !m.isNull("replay");
            boolean replayOn = m.optBoolean("replay");
            status.setText(!connected ? c().getString(R.string.obs_offline) : !hasReplay ? c().getString(R.string.obs_no_replay) : "");
            status.setTextColor(Ui.WARN);
            replay.setToggle(replayOn, 0xFF30D158);
            save.color = replayOn ? Ui.alpha(0xFFFF9F0A, 0.75f) : Ui.PANEL2;
            vcam.setToggle(m.optBoolean("virtualCam"), 0xFF30D158);
            save.invalidate();
        }
    }

    static final class ObsSources extends Widgets.Widget {
        private final Ui.TileGrid grid;

        ObsSources(Widgets.Host h, JSONObject s) {
            super(h, s);
            addView(title(c().getString(R.string.obs_sources)));
            ScrollView sc = new ScrollView(c());
            sc.setVerticalScrollBarEnabled(false);
            grid = new Ui.TileGrid(c());
            grid.minTileDp = 96;
            grid.aspect = 0.42f;
            grid.gapDp = 8;
            sc.addView(grid);
            LinearLayout.LayoutParams lp = fill();
            lp.topMargin = Ui.dp(8);
            addView(sc, lp);
            showOff(true, sc);
        }

        @Override void update(String type, JSONObject m) {
            if (!"obs".equals(type)) return;
            boolean on = m.optBoolean("on") && m.optBoolean("connected");
            showOff(!on, (View) grid.getParent());
            grid.removeAllViews();
            JSONArray list = m.optJSONArray("sources");
            for (int i = 0; on && list != null && i < list.length(); i++) {
                JSONObject src = list.optJSONObject(i);
                if (src == null) continue;
                final int id = src.optInt("id");
                Ui.Tile t = tile(c(), src.optString("name"), Ui.PANEL2);
                t.setToggle(src.optBoolean("enabled"), 0);
                t.onPress(x -> host.track(x, host.send("obs", "a", "source", "id", id)));
                grid.addView(t);
            }
        }
    }

    static final class ObsMixer extends Widgets.Widget {
        private final LinearLayout rows;
        private final List<Ui.Tile> mutes = new ArrayList<>();
        private final List<Ui.Slider> sliders = new ArrayList<>();
        private String drawnKey = "";

        ObsMixer(Widgets.Host h, JSONObject s) {
            super(h, s);
            addView(title(c().getString(R.string.obs_mixer)));
            rows = new LinearLayout(c());
            rows.setOrientation(VERTICAL);
            addView(rows);
            showOff(true, rows);
        }

        @Override void update(String type, JSONObject m) {
            if (!"obs".equals(type)) return;
            boolean on = m.optBoolean("on") && m.optBoolean("connected");
            showOff(!on, rows);
            JSONArray list = on ? m.optJSONArray("inputs") : null;
            StringBuilder key = new StringBuilder();
            for (int i = 0; list != null && i < list.length(); i++) key.append(list.optJSONObject(i) == null ? "" : list.optJSONObject(i).optString("name")).append('|');
            if (!key.toString().equals(drawnKey)) {
                drawnKey = key.toString();
                rows.removeAllViews();
                mutes.clear();
                sliders.clear();
                for (int i = 0; list != null && i < list.length(); i++) {
                    JSONObject in = list.optJSONObject(i);
                    if (in == null) continue;
                    final String name = in.optString("name");
                    TextView label = text(12, Ui.MUTED, true);
                    label.setText(name);
                    label.setPadding(0, Ui.dp(6), 0, 0);
                    rows.addView(label);
                    LinearLayout line = row();
                    Ui.Tile mute = new Ui.Tile(c());
                    mute.color = 0x00000000;
                    mute.onPress(t -> host.track(t, host.send("obs", "a", "input-mute", "name", name)));
                    line.addView(mute, new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(40)));
                    Ui.Slider slider = new Ui.Slider(c());
                    slider.onChange((v, done) -> host.send("obs", "a", "input-vol", "name", name, "v", v));
                    line.addView(slider, weight(1));
                    rows.addView(line);
                    mutes.add(mute);
                    sliders.add(slider);
                }
            }
            for (int i = 0; list != null && i < list.length() && i < mutes.size(); i++) {
                JSONObject in = list.optJSONObject(i);
                if (in == null) continue;
                mutes.get(i).symbol = in.optBoolean("muted") ? Ui.SYM_MUTED : Ui.SYM_SPEAKER;
                mutes.get(i).invalidate();
                sliders.get(i).set(in.optInt("vol")); // ignored while the finger is on it
            }
        }
    }
}
