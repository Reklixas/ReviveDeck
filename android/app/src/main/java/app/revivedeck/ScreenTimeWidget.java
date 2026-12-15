package app.revivedeck;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONObject;

/**
 * Screen time: a little monitor whose face gets tired the longer you sit at the PC without a break. The PC measures
 * it from its own keyboard and mouse (five idle minutes count as a break). The faces follow the usual advice:
 * fresh for the first 20 minutes, then a reminder every 20 minutes to look 20 feet away for 20 seconds; tired after
 * an hour (time for a 5–10 minute break); worn out after two hours (time for a 15–20 minute break). "AFK" blanks the
 * screen and starts the count over; tapping the screen brings the face back.
 */
final class ScreenTimeWidget extends Widgets.Widget {
    private long since = System.currentTimeMillis(), today;
    private boolean afk;
    private final Face face;

    ScreenTimeWidget(Widgets.Host h, JSONObject s) {
        super(h, s);
        face = new Face();
        addView(face, fill());
    }

    /** A daily limit of the usage report is passed: the face is sad whatever the count says. */
    private boolean overGoal;

    @Override void update(String type, JSONObject m) {
        if ("usage".equals(type)) { overGoal = m.optBoolean("over"); face.invalidate(); return; }
        if (!"screen".equals(type)) return;
        // the PC sends how long ago the count started: the tablet's own clock may be wrong
        if (m.has("ago")) since = System.currentTimeMillis() - m.optLong("ago");
        else if (m.has("since")) since = m.optLong("since");
        afk = m.optBoolean("afk");
        today = m.optLong("today");
        face.invalidate();
    }

    @Override void tick() { face.invalidate(); }

    /** 0 fresh, 1 fine, 2 tired, 3 worn out. */
    static int mood(long minutes) {
        if (minutes < 20) return 0;
        if (minutes < 60) return 1;
        if (minutes < 120) return 2;
        return 3;
    }

    static String duration(long minutes) {
        if (minutes < 60) return minutes + " dk";
        return (minutes / 60) + " sa " + (minutes % 60) + " dk";
    }

    private final class Face extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF(), screen = new RectF(), afkBtn = new RectF();
        private final Path path = new Path();

        Face() { super(ScreenTimeWidget.this.getContext()); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_DOWN) return true;
            if (afkBtn.contains(e.getX(), e.getY()) && !afk) {
                afk = true;
                host.send("screen", "a", "afk");
            } else if (afk && (screen.contains(e.getX(), e.getY()) || afkBtn.contains(e.getX(), e.getY()))) {
                afk = false;
                since = System.currentTimeMillis();
                host.send("screen", "a", "back");
            } else return true;
            if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            invalidate();
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            int accent = Ui.hue();
            long minutes = Math.max(0, (System.currentTimeMillis() - since) / 60000);
            int mood = overGoal && !afk ? 3 : mood(minutes);
            boolean wide = w > h * 1.35f;

            // layout: monitor on the left (wide) or on top, the texts and the AFK button beside / under it
            float textH = wide ? 0 : Math.min(Ui.dp(58), h * 0.30f);
            float mw, mh;
            float areaW = wide ? w * 0.56f : w, areaH = h - textH;
            mw = Math.min(areaW, areaH / 0.86f);
            mh = mw * 0.86f;
            float mx = wide ? 0 : (w - mw) / 2f, my = wide ? (h - mh) / 2f : Math.max(0, (areaH - mh) / 2f);

            // the monitor: bezel, screen, neck and foot
            float standH = mh * 0.16f, bezel = mw * 0.045f;
            r.set(mx, my, mx + mw, my + mh - standH);
            float br = Ui.corner(mw * 0.06f);
            p.setColor(0xFFFFFFFF);
            p.setShader(new LinearGradient(0, r.top, 0, r.bottom, Ui.light ? 0xFF3A4250 : 0xFF2A303C, Ui.light ? 0xFF1F242D : 0xFF12151B, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, br, br, p);
            p.setShader(null);
            screen.set(r.left + bezel, r.top + bezel, r.right - bezel, r.bottom - bezel * 1.6f);
            float sr = Ui.corner(mw * 0.03f);
            int top = afk ? 0xFF0B0E14 : Ui.mix(0xFF0E1526, accent, 0.30f), bottom = afk ? 0xFF05070A : Ui.mix(0xFF070A12, accent, 0.12f);
            p.setColor(0xFFFFFFFF);
            p.setShader(new LinearGradient(0, screen.top, 0, screen.bottom, top, bottom, Shader.TileMode.CLAMP));
            c.drawRoundRect(screen, sr, sr, p);
            p.setShader(null);
            // a soft reflection across the glass
            path.reset();
            path.moveTo(screen.left, screen.top);
            path.lineTo(screen.left + screen.width() * 0.45f, screen.top);
            path.lineTo(screen.left + screen.width() * 0.18f, screen.bottom);
            path.lineTo(screen.left, screen.bottom);
            path.close();
            p.setColor(0x0DFFFFFF);
            c.drawPath(path, p);
            // power light
            p.setColor(afk ? 0xFFFFB020 : 0xFF34D399);
            c.drawCircle(r.centerX(), r.bottom - bezel * 0.8f, Math.max(Ui.dp(1.5f), bezel * 0.22f), p);
            // neck and foot
            p.setColor(Ui.light ? 0xFF4A5261 : 0xFF2A303C);
            float nw = mw * 0.12f;
            c.drawRect(r.centerX() - nw / 2f, r.bottom, r.centerX() + nw / 2f, my + mh - standH * 0.25f, p);
            r.set(r.centerX() - mw * 0.22f, my + mh - standH * 0.3f, r.centerX() + mw * 0.22f, my + mh);
            c.drawRoundRect(r, standH * 0.15f, standH * 0.15f, p);

            // on the screen: the face, or AFK
            float cx = screen.centerX(), cy = screen.centerY(), fr = Math.min(screen.width(), screen.height()) * 0.33f;
            if (afk) {
                p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(Ui.bold);
                p.setTextSize(fr * 0.9f);
                p.setColor(0xFFFFB020);
                p.setShadowLayer(Ui.dp(8), 0, 0, 0x99FFB020);
                c.drawText("AFK", cx, cy + fr * 0.3f, p);
                p.clearShadowLayer();
                p.setTypeface(Ui.regular);
                p.setTextSize(Math.max(Ui.dp(9), fr * 0.22f));
                p.setColor(0x99FFFFFF);
                c.drawText("Dönünce dokun", cx, cy + fr * 0.75f, p);
            } else drawFace(c, cx, cy, fr, mood);

            // texts
            float tx, ty, tw;
            if (wide) { tx = mx + mw + Ui.dp(14); tw = w - tx; ty = h / 2f - Ui.dp(14); }
            else { tx = w / 2f; tw = w; ty = my + mh + Ui.dp(4) + Math.min(Ui.dp(22), textH * 0.42f); }
            p.setTextAlign(wide ? Paint.Align.LEFT : Paint.Align.CENTER);
            p.setTypeface(Ui.bold);
            p.setTextSize(Math.min(Ui.dp(22), wide ? h * 0.18f : textH * 0.36f));
            p.setColor(ink);
            c.drawText(Ui.fit(p, afk ? "Mola" : duration(minutes), tw - Ui.dp(4)), tx, ty, p);
            p.setTypeface(Ui.regular);
            p.setTextSize(Math.min(Ui.dp(12), wide ? h * 0.10f : textH * 0.21f));
            p.setColor(mood >= 2 && !afk ? (mood == 3 ? 0xFFFF7A87 : 0xFFFFB020) : muted);
            String tip;
            long s = (System.currentTimeMillis() - since) / 1000;
            if (afk) tip = "Sayaç sıfırlandı";
            else if (overGoal) tip = "Günlük hedef aşıldı";
            else if (minutes >= 20 && minutes % 20 == 0 && s % 60 < 40) tip = "20 saniye uzağa bak";
            else if (mood == 0) tip = "Zinde";
            else if (mood == 1) tip = "Arada uzağa bakmayı unutma";
            else if (mood == 2) tip = "5–10 dakika mola ver";
            else tip = "15–20 dakika mola ver";
            float tipY = ty + p.getTextSize() + Ui.dp(6);
            c.drawText(Ui.fit(p, tip, tw - Ui.dp(4)), tx, tipY, p);

            // the AFK button: next to the texts (wide) or in the top right corner
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(12));
            String label = afk ? "Döndüm" : "AFK";
            float bw = p.measureText(label) + Ui.dp(22), bh = Ui.dp(28);
            if (wide) afkBtn.set(tx, tipY + Ui.dp(10), tx + bw, tipY + Ui.dp(10) + bh);
            else {
                bh = Math.min(bh, screen.height() * 0.24f);
                bw = Math.min(bw, screen.width() * 0.4f);
                float pad = Math.max(Ui.dp(4), screen.height() * 0.05f);
                afkBtn.set(screen.right - pad - bw, screen.top + pad, screen.right - pad, screen.top + pad + bh);
            }
            if (afkBtn.bottom <= h) {
                p.setColor(afk ? Ui.alpha(0xFF34D399, 0.22f) : Ui.alpha(accent, 0.16f));
                c.drawRoundRect(afkBtn, Ui.corner(bh / 2f), Ui.corner(bh / 2f), p);
                p.setColor(afk ? 0xFF34D399 : (Ui.light ? Ui.mix(accent, 0xFF000000, 0.3f) : Ui.mix(accent, 0xFFFFFFFF, 0.3f)));
                p.setTextAlign(Paint.Align.CENTER);
                c.drawText(label, afkBtn.centerX(), afkBtn.centerY() + Ui.dp(4.2f), p);
            } else afkBtn.setEmpty();
        }

        /** A round face: bright and smiling when fresh; heavy eyelids, a flat mouth and a sweat drop as it tires. */
        private void drawFace(Canvas c, float cx, float cy, float r, int mood) {
            int[] tops = {0xFFFFE066, 0xFFFFD43B, 0xFFF5B83A, 0xFFE6A257};
            int[] bottoms = {0xFFFFB400, 0xFFF59F00, 0xFFD9822B, 0xFFB86B3A};
            p.setColor(0xFFFFFFFF);
            p.setShader(new LinearGradient(cx, cy - r, cx, cy + r, tops[mood], bottoms[mood], Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r, p);
            p.setShader(null);
            int line = 0xFF5A3A12;
            float ex = r * 0.36f, ey = cy - r * 0.15f, er = r * 0.12f;
            p.setColor(line);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(Math.max(1.5f, r * 0.09f));
            switch (mood) {
                case 0: // happy eyes ^ ^ and a big smile, a sparkle
                    for (int sgn = -1; sgn <= 1; sgn += 2) {
                        r_(cx + sgn * ex - er, ey - er * 0.6f, cx + sgn * ex + er, ey + er * 1.4f);
                        c.drawArc(this.r, 200, 140, false, p);
                    }
                    r_(cx - r * 0.42f, cy - r * 0.15f, cx + r * 0.42f, cy + r * 0.55f);
                    c.drawArc(this.r, 20, 140, false, p);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0xFFFFFFFF);
                    c.drawCircle(cx - r * 0.95f, cy - r * 0.85f, r * 0.08f, p);
                    c.drawCircle(cx - r * 1.12f, cy - r * 0.62f, r * 0.05f, p);
                    break;
                case 1: // open eyes and a calm smile
                    p.setStyle(Paint.Style.FILL);
                    c.drawCircle(cx - ex, ey, er, p);
                    c.drawCircle(cx + ex, ey, er, p);
                    p.setStyle(Paint.Style.STROKE);
                    r_(cx - r * 0.32f, cy - r * 0.05f, cx + r * 0.32f, cy + r * 0.45f);
                    c.drawArc(this.r, 30, 120, false, p);
                    break;
                case 2: // half-closed eyelids and a flat mouth
                    for (int sgn = -1; sgn <= 1; sgn += 2) {
                        c.drawLine(cx + sgn * ex - er * 1.1f, ey, cx + sgn * ex + er * 1.1f, ey, p);
                        p.setStyle(Paint.Style.FILL);
                        r_(cx + sgn * ex - er, ey - er * 0.2f, cx + sgn * ex + er, ey + er * 1.4f);
                        c.drawArc(this.r, 0, 180, true, p);
                        p.setStyle(Paint.Style.STROKE);
                    }
                    c.drawLine(cx - r * 0.26f, cy + r * 0.38f, cx + r * 0.26f, cy + r * 0.38f, p);
                    break;
                default: // closed, tired eyes, a frown, a sweat drop
                    for (int sgn = -1; sgn <= 1; sgn += 2) {
                        r_(cx + sgn * ex - er, ey - er * 1.2f, cx + sgn * ex + er, ey + er * 0.8f);
                        c.drawArc(this.r, 20, 140, false, p);
                        c.drawLine(cx + sgn * ex - er * 1.3f, ey - er * (sgn < 0 ? 2.4f : 1.6f), cx + sgn * ex + er * 1.1f, ey - er * (sgn < 0 ? 1.6f : 2.4f), p);
                    }
                    r_(cx - r * 0.30f, cy + r * 0.30f, cx + r * 0.30f, cy + r * 0.80f);
                    c.drawArc(this.r, 200, 140, false, p);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0xFF7DD3FC);
                    float dx = cx + r * 0.72f, dy = cy - r * 0.35f, ds = r * 0.16f;
                    path.reset();
                    path.moveTo(dx, dy - ds * 1.6f);
                    path.quadTo(dx + ds * 1.1f, dy, dx, dy + ds);
                    path.quadTo(dx - ds * 1.1f, dy, dx, dy - ds * 1.6f);
                    path.close();
                    c.drawPath(path, p);
            }
            p.setStyle(Paint.Style.FILL);
            // cheeks when fresh
            if (mood == 0) {
                p.setColor(0x40FF6B6B);
                c.drawCircle(cx - r * 0.55f, cy + r * 0.18f, r * 0.13f, p);
                c.drawCircle(cx + r * 0.55f, cy + r * 0.18f, r * 0.13f, p);
            }
        }

        private void r_(float l, float t, float rr, float b) { this.r.set(l, t, rr, b); }
    }
}
