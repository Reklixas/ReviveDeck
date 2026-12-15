package app.revivedeck;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.Base64;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONObject;

/**
 * Photo frame: the pictures of a folder on the PC as a slide show, or one photo. The PC sends each picture already
 * shrunk to this card's size, so the tablet holds two at most (the one shown and the one fading out) and frees the
 * old one at once. A tap shows the next picture.
 */
final class PhotoWidget extends Widgets.Widget {
    private static final int MIN_SECONDS = 5, DEFAULT_SECONDS = 10;

    private final Frame frame;
    private final String id;
    private final boolean single, fill;
    private final int seconds;
    private Bitmap shown, fading;
    private long shownAt, nextAt, askedAt;
    private int index, count = -1;
    private boolean waiting;

    PhotoWidget(Widgets.Host h, JSONObject s) {
        super(h, s);
        id = s.optString("id");
        single = "one".equals(opt("mode"));
        fill = !"fit".equals(opt("fit"));
        int sec = DEFAULT_SECONDS;
        try { if (opt("secs").length() > 0) sec = Integer.parseInt(opt("secs").trim()); } catch (NumberFormatException ignored) { }
        seconds = Math.max(MIN_SECONDS, Math.min(3600, sec));
        setPadding(0, 0, 0, 0);
        frame = new Frame();
        Ui.soft(frame); // rounded clipping on every old GPU
        addView(frame, fill());
    }

    private void ask(int n) {
        int px = Math.max(getWidth(), getHeight());
        px = Math.max(320, Math.min(1280, px <= 0 ? 800 : px));
        waiting = true;
        askedAt = SystemClock.uptimeMillis();
        host.send("photo", "w", id, "n", n, "px", px);
    }

    @Override void tick() {
        long now = SystemClock.uptimeMillis();
        if (waiting && now - askedAt > 20000) waiting = false; // the PC never answered: ask again
        if (waiting || getWidth() == 0) return;
        if (count < 0 || (now >= nextAt && count > 1)) ask(count < 0 ? 0 : index + 1);
        else if (count <= 1 && now >= nextAt) ask(0); // a single photo or an empty folder: look again now and then
    }

    @Override void update(String type, JSONObject m) {
        if (!"photo".equals(type) || !id.equals(m.optString("w"))) return;
        waiting = false;
        count = m.optInt("count");
        index = m.optInt("n");
        long now = SystemClock.uptimeMillis();
        nextAt = now + (count > 1 ? seconds * 1000L : single ? 600000L : 60000L);
        String data = m.optString("data");
        if (data.length() == 0) { frame.invalidate(); return; }
        try {
            byte[] bytes = Base64.decode(data, Base64.DEFAULT);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.RGB_565; // half the memory of a full-colour picture
            Bitmap b = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
            if (b == null) return;
            if (fading != null && fading != shown) fading.recycle();
            fading = shown;
            shown = b;
            shownAt = now;
        } catch (Throwable ignored) { } // out of memory on a very old tablet: keep the picture we have
        frame.invalidate();
    }

    private final class Frame extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Rect src = new Rect();
        private final RectF dst = new RectF(), card = new RectF();
        private final Path clip = new Path();

        Frame() { super(PhotoWidget.this.getContext()); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP && count > 1 && !waiting) {
                if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                ask(index + 1);
            }
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0) return;
            float r = Ui.corner(Ui.dp(radius));
            card.set(0, 0, w, h);
            clip.reset();
            clip.addRoundRect(card, r, r, Path.Direction.CW);
            c.save();
            c.clipPath(clip);
            if (shown == null) {
                p.setColor(Ui.alpha(Ui.hue(), 0.10f));
                c.drawRect(card, p);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(Ui.regular);
                p.setTextSize(Math.max(Ui.dp(11), Math.min(Ui.dp(14), w * 0.06f)));
                p.setColor(muted);
                String t = count == 0 ? (single ? "Ayarlardan bir fotoğraf seç" : "Klasörde fotoğraf yok") : "Fotoğraf yükleniyor…";
                c.drawText(Ui.fit(p, t, w - Ui.dp(16)), w / 2f, h / 2f + p.getTextSize() * 0.35f, p);
                c.restore();
                return;
            }
            p.setColor(0xFF000000);
            if (!fill) c.drawRect(card, p);
            float t = Math.min(1f, (SystemClock.uptimeMillis() - shownAt) / 600f);
            if (fading != null && t < 1f && !fading.isRecycled()) {
                draw(c, fading, w, h, 255);
                draw(c, shown, w, h, Math.round(255 * t));
                postInvalidateDelayed(30);
            } else {
                if (fading != null && t >= 1f) { fading.recycle(); fading = null; }
                draw(c, shown, w, h, 255);
            }
            c.restore();
        }

        /** Fill: cover the whole card and crop the edges. Fit: the whole picture, black bars at the sides. */
        private void draw(Canvas c, Bitmap b, float w, float h, int alpha) {
            if (b == null || b.isRecycled()) return;
            float bw = b.getWidth(), bh = b.getHeight();
            if (fill) {
                float s = Math.max(w / bw, h / bh), cw = w / s, ch = h / s;
                src.set(Math.round((bw - cw) / 2), Math.round((bh - ch) / 2), Math.round((bw + cw) / 2), Math.round((bh + ch) / 2));
                dst.set(0, 0, w, h);
            } else {
                float s = Math.min(w / bw, h / bh), dw = bw * s, dh = bh * s;
                src.set(0, 0, (int) bw, (int) bh);
                dst.set((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2);
            }
            p.setAlpha(alpha);
            c.drawBitmap(b, src, dst, p);
            p.setAlpha(255);
        }
    }
}
