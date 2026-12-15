package app.revivedeck;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.Base64;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * App volumes as tall rounded sliders, like a phone's control centre: one pill per channel (the main volume first,
 * then each app playing sound) that fills from the bottom, the app's own icon at the foot of the pill, and a round
 * mute button under it whose speaker shows the state. Slide up or down on a pill to set its volume; with many apps
 * the row scrolls sideways.
 */
final class MixerWidget extends Widgets.Widget {
    /** Icons of the apps by name, decoded once (the PC sends them only when a new app appears). */
    private static final Map<String, Bitmap> ICONS = new HashMap<>();

    static void putIcons(JSONObject m) {
        JSONObject icons = m.optJSONObject("icons");
        if (icons == null) return;
        Iterator<String> it = icons.keys();
        while (it.hasNext()) {
            String name = it.next();
            if (ICONS.containsKey(name)) continue;
            try {
                byte[] b = Base64.decode(icons.optString(name), Base64.DEFAULT);
                Bitmap bmp = BitmapFactory.decodeByteArray(b, 0, b.length);
                if (bmp != null) ICONS.put(name, bmp);
            } catch (Exception ignored) { }
        }
    }

    private static final class Channel {
        String id, name;   // id null: the main volume
        int vol;
        boolean muted, system;
        long sentAt, heldUntil;
    }

    private final List<Channel> channels = new ArrayList<>();
    private final Board board;
    /** Settings › "Sadece Ana Ses": one bar for the main volume, no apps. */
    private final boolean masterOnly;

    MixerWidget(Widgets.Host h, JSONObject s) {
        super(h, s);
        masterOnly = "master".equals(opt("show"));
        // a narrow card (one grid column) needs every pixel for the bar: a thinner margin
        if (cw <= 1 || masterOnly) { int pad = Ui.dp(cw <= 1 ? 8 : 12); setPadding(pad, pad, pad, pad); }
        board = new Board();
        addView(board, fill());
        Channel master = new Channel();
        master.name = "Ana Ses";
        channels.add(master);
    }

    @Override void update(String type, JSONObject m) {
        long now = SystemClock.uptimeMillis();
        if ("mixicons".equals(type)) { putIcons(m); board.invalidate(); return; }
        if ("media".equals(type)) {
            Channel master = channels.get(0);
            if (now > master.heldUntil) { master.vol = m.optInt("vol"); master.muted = m.optBoolean("muted"); }
            board.invalidate();
            return;
        }
        if (!"mixer".equals(type) || masterOnly) return;
        JSONArray apps = m.optJSONArray("apps");
        List<Channel> next = new ArrayList<>();
        next.add(channels.get(0));
        for (int i = 0; apps != null && i < apps.length(); i++) {
            JSONObject a = apps.optJSONObject(i);
            if (a == null) continue;
            Channel ch = find(a.optString("id"));
            if (ch == null) { ch = new Channel(); ch.id = a.optString("id"); }
            ch.name = a.optString("name");
            ch.system = "Sistem sesleri".equals(ch.name);
            // the finger on a pill wins over a report that crossed it on the way
            if (now > ch.heldUntil) { ch.vol = a.optInt("vol"); ch.muted = a.optBoolean("muted"); }
            next.add(ch);
        }
        channels.clear();
        channels.addAll(next);
        board.invalidate();
    }

    private Channel find(String id) {
        for (Channel c : channels) if (id.equals(c.id)) return c;
        return null;
    }

    private void sendVolume(Channel ch, boolean last) {
        long now = SystemClock.uptimeMillis();
        ch.heldUntil = now + 1500;
        if (!last && now - ch.sentAt < 60) return; // about 16 a second while dragging
        ch.sentAt = now;
        if (ch.id == null) host.send("vol", "v", ch.vol);
        else host.send("appvol", "id", ch.id, "v", ch.vol);
    }

    private void toggleMute(Channel ch) {
        ch.muted = !ch.muted;
        ch.heldUntil = SystemClock.uptimeMillis() + 1500;
        if (ch.id == null) host.send("vol", "mute", ch.muted);
        else host.send("appvol", "id", ch.id, "mute", ch.muted);
    }

    // ------------------------------------------------------------------ drawing and touch

    private final class Board extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF r = new RectF(), pill = new RectF();
        private final Rect src = new Rect();
        private final Path path = new Path();
        private final int slop;
        private float scroll, downX, downY, downScroll;
        private int downVol, active = -1;
        private boolean decided, sliding, scrolling;

        Board() {
            super(MixerWidget.this.getContext());
            slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        }

        // layout of one column: pill on top, mute button under it
        private float colW() {
            float h = getHeight(), w = getWidth();
            // the main volume alone: the bar as wide as the card allows (a single column: all of it)
            if (masterOnly) return Math.min(w, Math.max(Ui.dp(56), Math.min(Ui.dp(120), h * 0.42f)));
            return Math.min(w, Math.max(Ui.dp(44), Math.min(Ui.dp(84), h * 0.30f)));
        }
        private float gap() { return Math.max(Ui.dp(10), colW() * 0.22f); }
        /** Height of the mute button under each bar (as wide as the bar). */
        private float muteD() { return Math.min(Ui.dp(44), Math.max(Ui.dp(30), getHeight() * 0.14f)); }
        private float pillBottom() { return getHeight() - muteD() - Ui.dp(10); }
        private float contentW() { return channels.size() * colW() + (channels.size() - 1) * gap(); }
        private float startX() { return Math.max(0, (getWidth() - contentW()) / 2f) - scroll; }

        private int columnAt(float x) {
            float cw = colW(), g = gap(), x0 = startX();
            for (int i = 0; i < channels.size(); i++) {
                float l = x0 + i * (cw + g);
                if (x >= l - g / 2 && x <= l + cw + g / 2) return i;
            }
            return -1;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = x; downY = y; downScroll = scroll;
                    active = columnAt(x);
                    decided = sliding = scrolling = false;
                    if (active >= 0) downVol = channels.get(active).vol;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = x - downX, dy = y - downY;
                    if (!decided && (Math.abs(dx) > slop || Math.abs(dy) > slop)) {
                        decided = true;
                        sliding = Math.abs(dy) >= Math.abs(dx) && active >= 0 && downY < pillBottom();
                        scrolling = !sliding && contentW() > getWidth();
                        if (!sliding && !scrolling && getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    if (sliding) {
                        Channel ch = channels.get(active);
                        float span = Math.max(1, pillBottom() - Ui.dp(2));
                        int v = Math.max(0, Math.min(100, Math.round(downVol - dy / span * 100f)));
                        if (v != ch.vol) {
                            ch.vol = v;
                            sendVolume(ch, false);
                            invalidate();
                        }
                    } else if (scrolling) {
                        scroll = Math.max(0, Math.min(contentW() - getWidth(), downScroll - dx));
                        invalidate();
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (sliding && active >= 0) sendVolume(channels.get(active), true);
                    else if (!decided && active >= 0 && y >= pillBottom()) {
                        // a tap on the round button under the pill
                        if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                        toggleMute(channels.get(active));
                        invalidate();
                    }
                    active = -1;
                    sliding = scrolling = false;
                    invalidate();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    active = -1;
                    sliding = scrolling = false;
                    invalidate();
                    return true;
            }
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0) return;
            float cw = colW(), g = gap(), md = muteD(), pb = pillBottom();
            float x0 = startX();
            int accent = Ui.hue();
            for (int i = 0; i < channels.size(); i++) {
                float l = x0 + i * (cw + g);
                if (l > w || l + cw < 0) continue;
                drawColumn(c, channels.get(i), l, cw, pb, md, accent, i == active && sliding);
            }
            // fades at the edges when the row scrolls
            if (contentW() > w) {
                int bg = Ui.PANEL | 0xFF000000;
                float fw = Ui.dp(18);
                if (scroll > 1) {
                    p.setShader(new LinearGradient(0, 0, fw, 0, bg, bg & 0x00FFFFFF, Shader.TileMode.CLAMP));
                    c.drawRect(0, 0, fw, h, p);
                }
                if (scroll < contentW() - w - 1) {
                    p.setShader(new LinearGradient(w - fw, 0, w, 0, bg & 0x00FFFFFF, bg, Shader.TileMode.CLAMP));
                    c.drawRect(w - fw, 0, w, h, p);
                }
                p.setShader(null);
            }
        }

        private void drawColumn(Canvas c, Channel ch, float l, float cw, float pb, float md, int accent, boolean held) {
            pill.set(l, 0, l + cw, pb);
            float rad = Ui.corner(cw * 0.42f);
            // the track
            p.setShader(null);
            p.setColor(Ui.light ? 0x14000000 : 0x1FFFFFFF);
            if (Ui.light) p.setColor(Ui.alpha(Ui.deep(accent), 0.10f));
            c.drawRoundRect(pill, rad, rad, p);
            // the fill, from the bottom: white in the dark, the style's colour in the light
            float f = ch.vol / 100f;
            if (f > 0) {
                float top = pill.bottom - pill.height() * f;
                c.save();
                c.clipRect(pill.left, top, pill.right, pill.bottom);
                int a = Ui.light ? Ui.mix(Ui.deep(accent), 0xFFFFFFFF, 0.15f) : 0xFFF4F6FA;
                int b = Ui.light ? Ui.deep(accent) : Ui.mix(0xFFE4E9F0, accent, 0.18f);
                p.setColor(0xFFFFFFFF);
                p.setShader(new LinearGradient(0, top, 0, pill.bottom, a, b, Shader.TileMode.CLAMP));
                p.setAlpha(ch.muted ? 90 : 255);
                c.drawRoundRect(pill, rad, rad, p);
                p.setShader(null);
                p.setAlpha(255);
                c.restore();
            }
            if (held) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1.5f, Ui.dp(2)));
                p.setColor(Ui.alpha(accent, 0.8f));
                c.drawRoundRect(pill, rad, rad, p);
                p.setStyle(Paint.Style.FILL);
            }
            // the value at the top while it is not covered by the fill
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Ui.bold);
            p.setTextSize(Math.max(Ui.dp(10), Math.min(Ui.dp(14), cw * 0.22f)));
            float ty = pill.top + cw * 0.36f;
            boolean onFill = f > 1 - (ty + Ui.dp(4)) / pill.height();
            p.setColor(onFill ? (Ui.light ? 0xFFFFFFFF : 0xFF2A3140) : Ui.MUTED);
            c.drawText(String.valueOf(ch.vol), pill.centerX(), ty, p);

            // the icon at the foot of the pill
            float is = Math.min(cw * 0.56f, Ui.dp(40)), icx = pill.centerX(), icy = pill.bottom - cw * 0.5f;
            Bitmap icon = ch.name == null ? null : ICONS.get(ch.name);
            boolean covered = f > (cw * 0.5f + is * 0.5f) / pill.height();
            int glyph = covered ? (Ui.light ? 0xFFFFFFFF : 0xFF4A5263) : Ui.MUTED;
            if (icon != null && ch.id != null && !ch.system) {
                // the program's own icon, its corners rounded like the pill's
                r.set(icx - is / 2, icy - is / 2, icx + is / 2, icy + is / 2);
                path.reset();
                path.addRoundRect(r, Ui.corner(is * 0.26f), Ui.corner(is * 0.26f), Path.Direction.CW);
                c.save();
                c.clipPath(path);
                src.set(0, 0, icon.getWidth(), icon.getHeight());
                p.setAlpha(ch.muted ? 120 : 255);
                c.drawBitmap(icon, src, r, p);
                p.setAlpha(255);
                c.restore();
            } else if (ch.system) {
                drawBell(c, icx, icy, is * 0.8f, glyph);
            } else if (ch.id == null) {
                drawSpeaker(c, icx, icy, is * 0.9f, glyph, false);
            } else {
                // no icon: the app's first letter
                p.setColor(glyph);
                p.setTextSize(is * 0.7f);
                String letter = ch.name == null || ch.name.isEmpty() ? "?" : ch.name.substring(0, 1).toUpperCase();
                c.drawText(letter, icx, icy + is * 0.25f, p);
            }

            // the mute button under the pill: exactly as wide as the pill, with the same rounding
            float mcx = pill.centerX(), mcy = pb + Ui.dp(10) + md / 2f;
            r.set(pill.left, mcy - md / 2f, pill.right, mcy + md / 2f);
            p.setColor(ch.muted ? Ui.alpha(Ui.DANGER, 0.22f) : (Ui.light ? 0x10000000 : 0x1AFFFFFF));
            float br = Ui.corner(Math.min(md / 2f, cw * 0.42f));
            c.drawRoundRect(r, br, br, p);
            drawSpeaker(c, mcx, mcy, Math.min(md * 0.55f, cw * 0.5f), ch.muted ? Ui.DANGER : Ui.TEXT, ch.muted);
        }

        /** A speaker: muted with a cross, otherwise with two sound waves. */
        private void drawSpeaker(Canvas c, float cx, float cy, float s, int color, boolean muted) {
            p.setColor(color);
            p.setStyle(Paint.Style.FILL);
            float u = s / 2f, lx = cx - u * 0.55f;
            path.reset();
            path.moveTo(lx - u * 0.45f, cy - u * 0.28f);
            path.lineTo(lx - u * 0.05f, cy - u * 0.28f);
            path.lineTo(lx + u * 0.42f, cy - u * 0.7f);
            path.lineTo(lx + u * 0.42f, cy + u * 0.7f);
            path.lineTo(lx - u * 0.05f, cy + u * 0.28f);
            path.lineTo(lx - u * 0.45f, cy + u * 0.28f);
            path.close();
            c.drawPath(path, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(Math.max(1.5f, s * 0.09f));
            float wx = lx + u * 0.65f;
            if (muted) {
                float k = u * 0.3f, mx = wx + u * 0.35f;
                c.drawLine(mx - k, cy - k, mx + k, cy + k, p);
                c.drawLine(mx + k, cy - k, mx - k, cy + k, p);
            } else {
                r.set(wx - u * 0.45f, cy - u * 0.45f, wx + u * 0.45f, cy + u * 0.45f);
                c.drawArc(r, -45, 90, false, p);
                r.set(wx - u * 0.85f, cy - u * 0.85f, wx + u * 0.85f, cy + u * 0.85f);
                c.drawArc(r, -45, 90, false, p);
            }
            p.setStyle(Paint.Style.FILL);
        }

        /** A bell, for Windows' system sounds. */
        private void drawBell(Canvas c, float cx, float cy, float s, int color) {
            p.setColor(color);
            float u = s / 2f;
            path.reset();
            path.moveTo(cx - u * 0.7f, cy + u * 0.45f);
            path.quadTo(cx - u * 0.55f, cy + u * 0.2f, cx - u * 0.55f, cy - u * 0.1f);
            path.quadTo(cx - u * 0.55f, cy - u * 0.8f, cx, cy - u * 0.8f);
            path.quadTo(cx + u * 0.55f, cy - u * 0.8f, cx + u * 0.55f, cy - u * 0.1f);
            path.quadTo(cx + u * 0.55f, cy + u * 0.2f, cx + u * 0.7f, cy + u * 0.45f);
            path.close();
            c.drawPath(path, p);
            c.drawCircle(cx, cy + u * 0.68f, u * 0.17f, p);
        }
    }
}
