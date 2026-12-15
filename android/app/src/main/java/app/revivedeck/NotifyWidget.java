package app.revivedeck;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.Base64;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Bildirimler: the PC's notifications from the programs the user allowed, newest first. Unread ones are bright,
 * read ones faded; a tap brings the program up on the PC, a swipe to the left takes one off the list. 1×1 shows only
 * the unread count. The list lives in the PC's memory (at most 50) and is never written anywhere.
 */
final class NotifyWidget extends Widgets.Widget {
    /** The programs' icons by name, sent by the PC once. */
    static final Map<String, Bitmap> ICONS = new HashMap<String, Bitmap>();

    private final Face face;
    private final boolean showText;
    private JSONObject data;
    private long glowAt;

    NotifyWidget(Widgets.Host h, JSONObject s) {
        super(h, s);
        showText = on("text", true);
        face = new Face(c());
        addView(face, fill());
    }

    static void putIcons(JSONObject m) {
        JSONObject icons = m.optJSONObject("icons");
        if (icons == null) return;
        Iterator<String> it = icons.keys();
        while (it.hasNext()) {
            String k = it.next();
            String v = icons.optString(k);
            if (ICONS.containsKey(k) || v.length() == 0) continue;
            try {
                byte[] b = Base64.decode(v, Base64.DEFAULT);
                Bitmap bmp = BitmapFactory.decodeByteArray(b, 0, b.length);
                if (bmp != null) ICONS.put(k, bmp);
            } catch (Exception ignored) { }
        }
    }

    @Override void update(String type, JSONObject m) {
        if ("notifyicons".equals(type)) { putIcons(m); face.invalidate(); return; }
        if ("notify".equals(type)) { glowAt = SystemClock.uptimeMillis(); face.invalidate(); return; }
        if (!"notifylist".equals(type)) return;
        data = m;
        face.items.clear();
        JSONArray a = m.optJSONArray("items");
        for (int i = 0; a != null && i < a.length(); i++) if (a.optJSONObject(i) != null) face.items.add(a.optJSONObject(i));
        face.invalidate();
    }

    static String ago(long at) {
        long s = Math.max(0, System.currentTimeMillis() / 1000 - at);
        if (s < 60) return "şimdi";
        if (s < 3600) return s / 60 + " dk önce";
        if (s < 86400) return s / 3600 + " sa önce";
        return s / 86400 + " gün önce";
    }

    private final class Face extends View {
        final List<JSONObject> items = new ArrayList<JSONObject>();
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF(), clear = new RectF();
        private final Rect src = new Rect();
        private float scroll, downX, downY, downScroll, swipe;
        private int swipeRow = -1;
        private boolean dragging, swiping;

        Face(Context c) { super(c); }

        private boolean small() { return cw < 2 || ch < 2; }
        private float rowH() { return Ui.dp(showText ? 56 : 44); }
        private float headH() { return Ui.dp(34); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = x; downY = y; downScroll = scroll; dragging = false; swipe = 0;
                    swipeRow = y > headH() ? (int) ((y - headH() + scroll) / rowH()) : -1;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = x - downX, dy = y - downY;
                    if (!dragging && (Math.abs(dx) > Ui.dp(10) || Math.abs(dy) > Ui.dp(10))) {
                        dragging = true;
                        // the first clear move decides: sideways to the left takes a row off, otherwise it scrolls
                        swiping = dx < 0 && Math.abs(dx) > Math.abs(dy) && swipeRow >= 0 && swipeRow < items.size();
                    }
                    if (!dragging || small()) return true;
                    if (swiping) swipe = Math.min(0, dx);
                    else {
                        float max = Math.max(0, headH() + items.size() * rowH() - getHeight());
                        scroll = Math.max(0, Math.min(max, downScroll - dy));
                    }
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                    if (small()) { if (!dragging) host.send("notif", "a", "read"); return true; }
                    if (swipe < -getWidth() * 0.3f && swipeRow >= 0 && swipeRow < items.size()) {
                        JSONObject it = items.remove(swipeRow);
                        host.send("notif", "a", "dismiss", "id", it.optLong("id"));
                        if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    } else if (!dragging) {
                        if (clear.contains(x, y) && items.size() > 0) {
                            items.clear();
                            host.send("notif", "a", "clear");
                        } else if (swipeRow >= 0 && swipeRow < items.size()) {
                            JSONObject it = items.get(swipeRow);
                            try { it.put("read", true); } catch (Exception ignored) { }
                            host.send("notif", "a", "open", "id", it.optLong("id"));
                            if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                        }
                    }
                    swipe = 0;
                    invalidate();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    swipe = 0;
                    invalidate();
                    return true;
            }
            return true;
        }

        private int unread() {
            int n = 0;
            for (JSONObject it : items) if (!it.optBoolean("read")) n++;
            return n;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0) return;
            int accent = Ui.hue();
            long since = SystemClock.uptimeMillis() - glowAt;
            if (since < 900) {
                // a short glow when something new arrives
                p.setStyle(Paint.Style.FILL);
                p.setColor(Ui.alpha(accent, 0.18f * (1 - since / 900f)));
                r.set(0, 0, w, h);
                c.drawRoundRect(r, Ui.dp(12), Ui.dp(12), p);
                postInvalidateDelayed(30);
            }
            p.setStyle(Paint.Style.FILL);
            if (data != null && !data.optBoolean("on")) {
                if (small()) {
                    p.setColor(Ui.alpha(muted, 0.6f));
                    if (Icons.has("notifications_off")) Icons.draw(c, "notifications_off", w / 2, h / 2, Math.min(w, h) * 0.5f, p);
                    return;
                }
                center(c, w, h, "Bildirim Merkezi Kapalı", "PC ayarlarından aç: Ayarlar › Bildirimler");
                return;
            }
            int unread = unread();
            if (small()) {
                float s = Math.min(w, h) * 0.5f;
                p.setColor(unread > 0 ? accent : muted);
                if (Icons.has("notifications")) Icons.draw(c, "notifications", w / 2, h / 2, s, p);
                if (unread > 0) {
                    float br = Ui.dp(11), bx = w / 2 + s * 0.38f, by = h / 2 - s * 0.38f;
                    p.setColor(Ui.DANGER);
                    c.drawCircle(bx, by, br, p);
                    p.setColor(0xFFFFFFFF);
                    p.setTypeface(Ui.bold);
                    p.setTextSize(Ui.dp(11));
                    p.setTextAlign(Paint.Align.CENTER);
                    c.drawText(unread > 99 ? "99+" : String.valueOf(unread), bx, by - (p.ascent() + p.descent()) / 2, p);
                }
                return;
            }
            // header: title, unread count, clear all
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(15));
            p.setColor(ink);
            c.drawText("Bildirimler", 0, Ui.dp(18), p);
            if (unread > 0) {
                float tw = p.measureText("Bildirimler");
                p.setTextSize(Ui.dp(12));
                String n = String.valueOf(unread);
                float bw = Math.max(Ui.dp(20), p.measureText(n) + Ui.dp(10));
                r.set(tw + Ui.dp(8), Ui.dp(5), tw + Ui.dp(8) + bw, Ui.dp(23));
                p.setColor(accent);
                c.drawRoundRect(r, Ui.dp(9), Ui.dp(9), p);
                p.setColor(Ui.light ? 0xFFFFFFFF : Ui.deep(accent));
                p.setTextAlign(Paint.Align.CENTER);
                c.drawText(n, r.centerX(), r.centerY() - (p.ascent() + p.descent()) / 2, p);
            }
            clear.setEmpty();
            if (items.size() > 0) {
                p.setTypeface(Ui.regular);
                p.setTextSize(Ui.dp(12.5f));
                p.setTextAlign(Paint.Align.RIGHT);
                p.setColor(accent);
                c.drawText("Tümünü Temizle", w, Ui.dp(18), p);
                clear.set(w - p.measureText("Tümünü Temizle") - Ui.dp(8), 0, w, headH());
            }
            if (items.isEmpty()) {
                center(c, w, h + headH(), "Yeni Bildirim Yok", null);
                return;
            }
            c.save();
            c.clipRect(0, headH(), w, h);
            float rh = rowH(), is = Ui.dp(30);
            for (int i = 0; i < items.size(); i++) {
                float top = headH() + i * rh - scroll;
                if (top + rh < headH() || top > h) continue;
                JSONObject it = items.get(i);
                float off = i == swipeRow ? swipe : 0;
                boolean read = it.optBoolean("read");
                int fg = read ? Ui.alpha(ink, 0.5f) : ink;
                c.save();
                c.translate(off, 0);
                if (off < 0) {
                    p.setColor(Ui.alpha(Ui.DANGER, Math.min(1f, -off / (w * 0.3f)) * 0.25f));
                    r.set(0, top + Ui.dp(2), w, top + rh - Ui.dp(2));
                    c.drawRoundRect(r, Ui.dp(10), Ui.dp(10), p);
                }
                float cy = top + rh / 2;
                Bitmap icon = ICONS.get(it.optString("app"));
                r.set(0, cy - is / 2, is, cy + is / 2);
                if (icon != null) {
                    src.set(0, 0, icon.getWidth(), icon.getHeight());
                    p.setAlpha(read ? 128 : 255);
                    c.drawBitmap(icon, src, r, p);
                    p.setAlpha(255);
                } else {
                    p.setColor(Ui.alpha(accent, read ? 0.12f : 0.22f));
                    c.drawRoundRect(r, Ui.dp(8), Ui.dp(8), p);
                    p.setColor(fg);
                    p.setTypeface(Ui.bold);
                    p.setTextSize(Ui.dp(14));
                    p.setTextAlign(Paint.Align.CENTER);
                    String app = it.optString("app");
                    c.drawText(app.length() > 0 ? app.substring(0, 1).toUpperCase() : "?", r.centerX(), r.centerY() - (p.ascent() + p.descent()) / 2, p);
                }
                if (!read) {
                    p.setColor(accent);
                    c.drawCircle(w - Ui.dp(4), cy, Ui.dp(3.5f), p);
                }
                float tx = is + Ui.dp(10), right = w - Ui.dp(14);
                p.setTextAlign(Paint.Align.RIGHT);
                p.setTypeface(Ui.regular);
                p.setTextSize(Ui.dp(11));
                p.setColor(read ? Ui.alpha(muted, 0.6f) : muted);
                String ago = ago(it.optLong("at"));
                float agoW = p.measureText(ago);
                String title = it.isNull("title") ? "" : it.optString("title");
                String text = it.isNull("text") ? "" : it.optString("text");
                String app = it.optString("app");
                boolean twoLines = showText;
                float line1 = twoLines ? cy - Ui.dp(3) : cy + Ui.dp(5);
                c.drawText(ago, right, line1, p);
                p.setTextAlign(Paint.Align.LEFT);
                p.setTypeface(Ui.bold);
                p.setTextSize(Ui.dp(13.5f));
                p.setColor(fg);
                c.drawText(Ui.fit(p, title.length() > 0 ? title : app, right - tx - agoW - Ui.dp(8)), tx, line1, p);
                if (twoLines) {
                    p.setTypeface(Ui.regular);
                    p.setTextSize(Ui.dp(12));
                    p.setColor(read ? Ui.alpha(muted, 0.6f) : muted);
                    String sub = text.length() > 0 ? text : title.length() > 0 ? app : "";
                    c.drawText(Ui.fit(p, sub, right - tx), tx, cy + Ui.dp(15), p);
                }
                c.restore();
            }
            c.restore();
        }

        private void center(Canvas c, float w, float h, String title, String sub) {
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(14));
            p.setColor(ink);
            c.drawText(Ui.fit(p, title, w - Ui.dp(8)), w / 2, h / 2 - (sub == null ? -Ui.dp(5) : Ui.dp(2)), p);
            if (sub == null) return;
            p.setTypeface(Ui.regular);
            p.setTextSize(Ui.dp(11.5f));
            p.setColor(muted);
            c.drawText(Ui.fit(p, sub, w - Ui.dp(8)), w / 2, h / 2 + Ui.dp(16), p);
        }
    }

    /** The 4-second banner at the top of the screen, for a notification while the list is not on the page. */
    static final class Banner extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Rect src = new Rect();
        private final String app, title, text;

        Banner(Context c, JSONObject m) {
            super(c);
            app = m.optString("app");
            title = m.isNull("title") ? "" : m.optString("title");
            text = m.isNull("text") ? "" : m.optString("text");
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), pad = Ui.dp(14), is = Ui.dp(34), cy = h / 2;
            // opaque, so the top bar under it never shows through; an accent edge ties it to the theme
            r.set(0, 0, w, h);
            p.setColor(Ui.BG | 0xFF000000);
            c.drawRoundRect(r, Ui.dp(18), Ui.dp(18), p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Ui.dp(1.5f));
            p.setColor(Ui.alpha(Ui.hue(), 0.6f));
            r.inset(Ui.dp(0.75f), Ui.dp(0.75f));
            c.drawRoundRect(r, Ui.dp(18), Ui.dp(18), p);
            p.setStyle(Paint.Style.FILL);
            Bitmap icon = ICONS.get(app);
            float tx = pad;
            if (icon != null) {
                src.set(0, 0, icon.getWidth(), icon.getHeight());
                r.set(pad, cy - is / 2, pad + is, cy + is / 2);
                c.drawBitmap(icon, src, r, null);
                tx = pad + is + Ui.dp(12);
            } else if (Icons.has("notifications")) {
                p.setColor(Ui.hue());
                Icons.draw(c, "notifications", pad + is / 2, cy, is * 0.8f, p);
                tx = pad + is + Ui.dp(12);
            }
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(14));
            p.setColor(Ui.TEXT);
            String first = title.length() > 0 ? app + " · " + title : app;
            String second = text;
            c.drawText(Ui.fit(p, first, w - tx - pad), tx, second.length() > 0 ? cy - Ui.dp(3) : cy + Ui.dp(5), p);
            if (second.length() > 0) {
                p.setTypeface(Ui.regular);
                p.setTextSize(Ui.dp(12.5f));
                p.setColor(Ui.MUTED);
                c.drawText(Ui.fit(p, second, w - tx - pad), tx, cy + Ui.dp(15), p);
            }
        }
    }
}
