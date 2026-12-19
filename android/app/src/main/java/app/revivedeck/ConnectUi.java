package app.revivedeck;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

/**
 * The connection's own controls: the link icon (linked while connected, broken when not), the settings popup with
 * the PC and the connection, a themed "disconnect?" question, and the overlay shown while a lost connection is
 * retried: the broken link in a ring that fills until the tablet gives up and opens the connection screen.
 */
final class ConnectUi {
    private ConnectUi() {}

    /**
     * Plug (coming from the left) and socket (on the right), centred on cx, cy, {@code s} wide. {@code apart}: 0 =
     * plugged in, 1 = pulled out by a gap of about a third of the width.
     */
    static void plug(Canvas c, float cx, float cy, float s, float apart, int plugColor, int socketColor, Paint p) {
        // the set's own "link" / "link_off" icons; while it changes, one fades into the other
        Paint.Style st = p.getStyle();
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        float size = s * 0.62f;
        if (apart < 1) { p.setColor(Ui.alpha(socketColor, 1 - apart)); Icons.draw(c, "link", cx, cy, size, p); }
        if (apart > 0) { p.setColor(Ui.alpha(plugColor, apart)); Icons.draw(c, "link_off", cx, cy, size, p); }
        p.setStyle(st);
    }

    /** One step of a 300-400 ms move between 0 and 1, eased. */
    static float ease(float t) { t = Math.max(0, Math.min(1, t)); return t * t * (3 - 2 * t); }

    // ================================================================== the header button

    static final class PlugButton extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean connected;
        private float from, to = 1;
        private long animStart;
        private static final long ANIM_MS = 340;

        PlugButton(Context c) {
            super(c);
            setClickable(true);
            setContentDescription("Bağlantı");
        }

        private float now() {
            float t = (SystemClock.uptimeMillis() - animStart) / (float) ANIM_MS;
            return t >= 1 ? to : from + (to - from) * ease(t);
        }

        /** Plugged in (connected) or apart; animated when it changes. */
        void set(boolean on) {
            if (on == connected && animStart != 0) return;
            from = now();
            to = on ? 0 : 1;
            connected = on;
            animStart = animStart == 0 ? SystemClock.uptimeMillis() - ANIM_MS : SystemClock.uptimeMillis();
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float a = now();
            float w = getWidth(), h = getHeight(), s = Math.min(w, h * 1.6f) * 0.82f;
            boolean pressed = isPressed();
            if (pressed) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(Ui.alpha(Ui.TEXT, 0.10f));
                c.drawRoundRect(new RectF(0, 0, w, h), h / 2, h / 2, p);
            }
            int on = connected ? Ui.hue() : Ui.alpha(Ui.MUTED, 0.9f);
            if (Ui.light && connected) on = Ui.deep(on);
            int plugC = connected ? on : 0xFFFF6B6B;
            plug(c, w / 2, h / 2, s, a, plugC, on, p);
            if (SystemClock.uptimeMillis() - animStart < ANIM_MS) postInvalidateDelayed(16);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            boolean r = super.onTouchEvent(e);
            invalidate();
            return r;
        }
    }

    // ================================================================== a themed question with two buttons

    interface Answer { void yes(); void no(); }

    /** A card over the dimmed screen: title, message, [no] [yes]; the yes button in the danger colour. */
    static final class Confirm extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF card = new RectF(), noB = new RectF(), yesB = new RectF();
        private final String title, message, no, yes;
        private final Answer answer;
        private int pressed;

        Confirm(Context c, String title, String message, String no, String yes, Answer answer) {
            super(c);
            this.title = title;
            this.message = message;
            this.no = no;
            this.yes = yes;
            this.answer = answer;
            setClickable(true);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY();
            int hit = yesB.contains(x, y) ? 2 : noB.contains(x, y) ? 1 : card.contains(x, y) ? 0 : 3;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: pressed = hit; invalidate(); return true;
                case MotionEvent.ACTION_UP:
                    int was = pressed;
                    pressed = 0;
                    invalidate();
                    if (hit == was && hit != 0) {
                        if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                        if (hit == 2) answer.yes(); else answer.no(); // a tap outside the card counts as no
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL: pressed = 0; invalidate(); return true;
            }
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            int accent = Ui.hue();
            c.drawColor(0xA6000000);
            float cw = Math.min(w - Ui.dp(48), Ui.dp(380)), ch = Ui.dp(250);
            card.set((w - cw) / 2, (h - ch) / 2, (w + cw) / 2, (h + ch) / 2);
            float r = Ui.flat() ? 0 : Ui.dp(24);
            panel(c, p, card, r, accent);

            float cx = card.centerX(), iy = card.top + Ui.dp(52);
            p.setColor(0xFFFFFFFF);
            p.setShader(new RadialGradient(cx, iy, Ui.dp(52), Ui.alpha(accent, 0.30f), 0, Shader.TileMode.CLAMP));
            c.drawCircle(cx, iy, Ui.dp(52), p);
            p.setShader(null);
            plug(c, cx, iy, Ui.dp(56), 1, 0xFFFF6B6B, Ui.light ? Ui.deep(accent) : accent, p);

            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(20));
            p.setColor(Ui.TEXT);
            c.drawText(title, cx, iy + Ui.dp(58), p);
            p.setTypeface(Ui.regular);
            p.setTextSize(Ui.dp(14));
            p.setColor(Ui.MUTED);
            c.drawText(Ui.fit(p, message, cw - Ui.dp(40)), cx, iy + Ui.dp(84), p);

            float bh = Ui.dp(48), pad = Ui.dp(22), gap = Ui.dp(12), bw = (cw - pad * 2 - gap) / 2;
            noB.set(card.left + pad, card.bottom - pad - bh, card.left + pad + bw, card.bottom - pad);
            yesB.set(noB.right + gap, noB.top, card.right - pad, noB.bottom);
            float rr = Ui.flat() ? 0 : bh / 2;
            p.setColor(Ui.alpha(Ui.TEXT, pressed == 1 ? 0.16f : 0.09f));
            c.drawRoundRect(noB, rr, rr, p);
            int danger = pressed == 2 ? Ui.mix(Ui.DANGER, 0xFF000000, 0.18f) : Ui.DANGER;
            p.setColor(danger);
            c.drawRoundRect(yesB, rr, rr, p);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(15));
            p.setColor(Ui.TEXT);
            c.drawText(no, noB.centerX(), noB.centerY() + Ui.dp(5), p);
            p.setColor(0xFFFFFFFF);
            c.drawText(yes, yesB.centerX(), yesB.centerY() + Ui.dp(5), p);
        }
    }

    /** The cards' look: the style's panel (opaque), an accent glow from the top and a thin accent edge. */
    static void panel(Canvas c, Paint p, RectF card, float r, int accent) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.PANEL | 0xFF000000);
        if (Ui.skin != null && !Ui.light) p.setColor(Ui.mix(0xFF0A0D14, accent, 0.10f));
        c.drawRoundRect(card, r, r, p);
        p.setColor(0xFFFFFFFF);
        p.setShader(new RadialGradient(card.centerX(), card.top, card.width() * 0.75f,
                Ui.alpha(accent, Ui.light ? 0.14f : 0.26f), 0x00000000, Shader.TileMode.CLAMP));
        c.drawRoundRect(card, r, r, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1, Ui.dp(1)));
        p.setColor(Ui.alpha(accent, 0.45f));
        c.drawRoundRect(card, r, r, p);
        p.setStyle(Paint.Style.FILL);
    }

    // ================================================================== the reconnect overlay

    interface Retry { void now(); void toConnectScreen(); }

    /**
     * Over the dashboard while a lost connection is retried: the plug apart in a ring that fills in {@code totalMs},
     * the seconds left inside it, "Bağlantı Koptu · Yeniden Deneniyor" with the attempt count, and two buttons.
     * Draws at most 30 frames a second, and only while it is shown.
     */
    static final class Overlay extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF card = new RectF(), ring = new RectF(), tryB = new RectF(), backB = new RectF();
        private final Retry retry;
        private final long since, totalMs;
        int attempts;
        private int pressed;
        /** Set when the connection is back: the plug goes in, then the owner fades this out. */
        long joinedAt;

        Overlay(Context c, long since, long totalMs, Retry retry) {
            super(c);
            this.since = since;
            this.totalMs = totalMs;
            this.retry = retry;
            setClickable(true);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (joinedAt != 0) return true;
            float x = e.getX(), y = e.getY();
            int hit = tryB.contains(x, y) ? 1 : backB.contains(x, y) ? 2 : 0;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: pressed = hit; invalidate(); return true;
                case MotionEvent.ACTION_UP:
                    int was = pressed;
                    pressed = 0;
                    invalidate();
                    if (hit != 0 && hit == was) {
                        if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                        if (hit == 1) retry.now(); else retry.toConnectScreen();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL: pressed = 0; invalidate(); return true;
            }
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            int accent = Ui.hue(), ink = Ui.TEXT;
            long now = SystemClock.uptimeMillis();
            float f = Math.min(1f, (now - since) / (float) totalMs);
            int left = (int) Math.ceil(Math.max(0, totalMs - (now - since)) / 1000f);
            c.drawColor(Ui.light ? 0x99EEF1F6 : 0x99000000);

            float cw = Math.min(w - Ui.dp(32), Ui.dp(460)), ch = Ui.dp(372);
            card.set((w - cw) / 2, (h - ch) / 2, (w + cw) / 2, (h + ch) / 2);
            float r = Ui.flat() ? 0 : Ui.dp(26);
            panel(c, p, card, r, accent);

            // ring
            float cx = card.centerX(), cy = card.top + Ui.dp(112), rr = Ui.dp(72), sw = Ui.dp(7);
            ring.set(cx - rr, cy - rr, cx + rr, cy + rr);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(sw);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(Ui.alpha(accent, 0.16f));
            c.drawOval(ring, p);
            int ringC = Ui.light ? Ui.deep(accent) : accent;
            if (joinedAt != 0) {
                p.setColor(0xFF34D399);
                c.drawOval(ring, p);
            } else if (f > 0) {
                p.setColor(0xFFFFFFFF);
                p.setShader(new LinearGradient(ring.left, ring.top, ring.right, ring.bottom, Ui.mix(ringC, 0xFFFFFFFF, 0.25f), ringC, Shader.TileMode.CLAMP));
                c.drawArc(ring, -90, 360 * f, false, p);
                p.setShader(null);
            }
            p.setStyle(Paint.Style.FILL);
            // the plug inside, apart (in again once connected), and the seconds under it
            float apart = joinedAt != 0 ? 1 - ease((now - joinedAt) / 340f) : 1;
            plug(c, cx, cy - Ui.dp(10), Ui.dp(64), apart, joinedAt != 0 ? 0xFF34D399 : 0xFFFF6B6B, ringC, p);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(22));
            p.setColor(ink);
            c.drawText(joinedAt != 0 ? "✓" : String.valueOf(left), cx, cy + Ui.dp(38), p);

            // texts
            p.setTextSize(Ui.dp(19));
            float ty = ring.bottom + Ui.dp(38);
            c.drawText(joinedAt != 0 ? "Bağlandı" : "Bağlantı Koptu · Yeniden Deneniyor", cx, ty, p);
            p.setTypeface(Ui.regular);
            p.setTextSize(Ui.dp(14));
            p.setColor(Ui.MUTED);
            c.drawText(joinedAt != 0 ? "Panel geri geliyor" : attempts + ". deneme · " + left + " sn sonra bağlantı ekranı", cx, ty + Ui.dp(24), p);

            // buttons
            float bh = Ui.dp(48), pad = Ui.dp(22), gap = Ui.dp(12), bw = (cw - pad * 2 - gap) / 2;
            tryB.set(card.left + pad, card.bottom - pad - bh, card.left + pad + bw, card.bottom - pad);
            backB.set(tryB.right + gap, tryB.top, card.right - pad, tryB.bottom);
            float br = Ui.flat() ? 0 : bh / 2;
            int top = Ui.mix(accent, 0xFFFFFFFF, pressed == 1 ? 0.02f : 0.14f), bottom = Ui.mix(accent, 0xFF000000, pressed == 1 ? 0.22f : 0.08f);
            p.setColor(0xFFFFFFFF);
            p.setShader(new LinearGradient(0, tryB.top, 0, tryB.bottom, top, bottom, Shader.TileMode.CLAMP));
            c.drawRoundRect(tryB, br, br, p);
            p.setShader(null);
            p.setColor(Ui.alpha(ink, pressed == 2 ? 0.16f : 0.09f));
            c.drawRoundRect(backB, br, br, p);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(14.5f));
            p.setColor(UpdateUi.onColor(accent));
            c.drawText("Şimdi Dene", tryB.centerX(), tryB.centerY() + Ui.dp(5), p);
            p.setColor(ink);
            c.drawText(Ui.fit(p, "Bağlantı Ekranına Dön", backB.width() - Ui.dp(12)), backB.centerX(), backB.centerY() + Ui.dp(5), p);

            postInvalidateDelayed(33); // 30 frames a second at most, and only while attached
        }
    }

    // ================================================================== the settings popup

    /** What the settings popup can do. */
    interface Panel {
        void disconnect();
        void about();
        void close();
    }

    /**
     * The settings button's popup: the connected PC with the link icon, the delay, this tablet's battery and version,
     * and two buttons: About and Disconnect. A tap outside the card closes it.
     */
    static final class Settings extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF card = new RectF(), aboutB = new RectF(), offB = new RectF();
        private final Panel panel;
        private int pressed;
        String pc = "", state = "", tablet = "", version = "";
        boolean online;
        int stateColor;

        Settings(Context c, Panel panel) {
            super(c);
            this.panel = panel;
            setClickable(true);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY();
            int hit = offB.contains(x, y) ? 2 : aboutB.contains(x, y) ? 1 : card.contains(x, y) ? 0 : 3;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: pressed = hit; invalidate(); return true;
                case MotionEvent.ACTION_UP:
                    int was = pressed;
                    pressed = 0;
                    invalidate();
                    if (hit == was && hit != 0) {
                        if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                        if (hit == 2) panel.disconnect(); else if (hit == 1) panel.about(); else panel.close();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL: pressed = 0; invalidate(); return true;
            }
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            int accent = Ui.hue(), ink = Ui.TEXT;
            c.drawColor(0xA6000000);
            float cw = Math.min(w - Ui.dp(48), Ui.dp(400)), ch = Ui.dp(300);
            card.set((w - cw) / 2, (h - ch) / 2, (w + cw) / 2, (h + ch) / 2);
            panel(c, p, card, Ui.flat() ? 0 : Ui.dp(24), accent);
            float pad = Ui.dp(22), x = card.left + pad;
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(19));
            p.setColor(ink);
            c.drawText("Ayarlar", x, card.top + Ui.dp(40), p);

            // the PC: link icon in a soft circle, its name and the connection's state
            float iy = card.top + Ui.dp(92), ir = Ui.dp(26);
            int on = Ui.light ? Ui.deep(accent) : accent;
            p.setColor(online ? Ui.alpha(accent, 0.16f) : Ui.alpha(Ui.DANGER, 0.14f));
            c.drawCircle(x + ir, iy, ir, p);
            plug(c, x + ir, iy, ir * 2.2f, online ? 0 : 1, Ui.DANGER, on, p);
            float tx = x + ir * 2 + Ui.dp(14), right = card.right - pad;
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(17));
            p.setColor(ink);
            c.drawText(Ui.fit(p, pc, right - tx), tx, iy - Ui.dp(3), p);
            p.setTypeface(Ui.regular);
            p.setTextSize(Ui.dp(14));
            p.setColor(stateColor);
            c.drawText(Ui.fit(p, state, right - tx), tx, iy + Ui.dp(17), p);

            // this tablet
            p.setColor(Ui.alpha(ink, 0.10f));
            float ly = iy + ir + Ui.dp(16);
            c.drawRect(x, ly, right, ly + Math.max(1, Ui.dp(1)), p);
            p.setTextSize(Ui.dp(14));
            p.setColor(Ui.MUTED);
            c.drawText("Tablet", x, ly + Ui.dp(28), p);
            c.drawText("Uygulama", x, ly + Ui.dp(52), p);
            p.setTextAlign(Paint.Align.RIGHT);
            p.setColor(ink);
            c.drawText(tablet, right, ly + Ui.dp(28), p);
            c.drawText(version, right, ly + Ui.dp(52), p);

            // buttons
            float bh = Ui.dp(46), gap = Ui.dp(12), bw = (cw - pad * 2 - gap) / 2;
            aboutB.set(x, card.bottom - pad - bh, x + bw, card.bottom - pad);
            offB.set(aboutB.right + gap, aboutB.top, right, aboutB.bottom);
            float rr = Ui.flat() ? 0 : bh / 2;
            p.setColor(Ui.alpha(ink, pressed == 1 ? 0.16f : 0.09f));
            c.drawRoundRect(aboutB, rr, rr, p);
            p.setColor(online ? (pressed == 2 ? Ui.mix(Ui.DANGER, 0xFF000000, 0.18f) : Ui.DANGER) : Ui.alpha(ink, 0.06f));
            c.drawRoundRect(offB, rr, rr, p);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(14.5f));
            p.setColor(ink);
            c.drawText("Hakkında", aboutB.centerX(), aboutB.centerY() + Ui.dp(5), p);
            p.setColor(online ? 0xFFFFFFFF : Ui.MUTED);
            c.drawText("Bağlantıyı Kes", offB.centerX(), offB.centerY() + Ui.dp(5), p);
        }
    }
}
