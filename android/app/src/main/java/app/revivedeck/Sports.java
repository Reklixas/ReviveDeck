package app.revivedeck;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * The sports cards' own atmosphere, drawn behind them: a floodlit pitch for football, a wooden court for basketball,
 * carbon fibre and a red stripe for Formula 1. Always dark (the texts on them are white), in the sport's own colours.
 * The card draws it itself, under its content (not as a view background), so it looks the same on every tablet.
 */
final class Sports {
    private Sports() {}

    static final String FOOTBALL = "football", BASKETBALL = "basketball", F1 = "f1";

    /** The "live" pill: lime for football, orange for basketball, red for F1. */
    static int liveColor(String sport) {
        return BASKETBALL.equals(sport) ? 0xFFFF7A1A : F1.equals(sport) ? 0xFFE10600 : 0xFFB8F02E;
    }

    /** The sport's own highlight colour (the theme is not used on sports cards). */
    static int accent(String sport) {
        return BASKETBALL.equals(sport) ? 0xFFFFA24C : F1.equals(sport) ? 0xFFFF5A4F : 0xFF9BE15D;
    }

    /** Text on the live pill. */
    static int liveInk(String sport) { return FOOTBALL.equals(sport) ? 0xFF14200A : 0xFFFFFFFF; }

    static final int TEXT = 0xFFFFFFFF, MUTED = 0xB3FFFFFF, FAINT = 0x66FFFFFF;

    static final class Backdrop extends Drawable {
        private final String sport;
        private final float radiusDp;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Backdrop(String sport, float radiusDp) {
            this.sport = sport;
            this.radiusDp = radiusDp;
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float w = b.width(), h = b.height(), rad = Ui.corner(Ui.dp(radiusDp));
            r.set(b);
            int base, glow;
            // the sport's own colours only: the theme is not mixed in
            if (BASKETBALL.equals(sport)) { base = 0xFF2A1406; glow = 0xFFF97316; }
            else if (F1.equals(sport)) { base = 0xFF0E0E10; glow = 0xFFE10600; }
            else { base = 0xFF0E3A1F; glow = 0xFF86EFAC; }
            // the base, a little lighter at the top
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            p.setShader(new LinearGradient(0, b.top, 0, b.bottom, Ui.mix(base, 0xFFFFFFFF, 0.05f), Ui.mix(base, 0xFF000000, 0.25f), Shader.TileMode.CLAMP));
            c.drawRoundRect(r, rad, rad, p);
            // the light: floodlights over the pitch, warm light on the court, a red glow behind the car
            float gx = b.left + w / 2, gy = BASKETBALL.equals(sport) ? b.bottom : b.top;
            if (F1.equals(sport)) { gx = b.left; gy = b.top; }
            p.setColor(0xFFFFFFFF);
            p.setShader(new RadialGradient(gx, gy, Math.max(w, h) * 0.75f, Ui.alpha(glow, 0.30f), Ui.alpha(glow, 0f), Shader.TileMode.CLAMP));
            c.drawRoundRect(r, rad, rad, p);
            p.setShader(null);
            // patterns stay inside the rounded card (a square clip showed sharp corners behind it)
            c.save();
            android.graphics.Path round = new android.graphics.Path();
            round.addRoundRect(r, rad, rad, android.graphics.Path.Direction.CW);
            c.clipPath(round);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, Ui.dp(1.2f)));
            if (FOOTBALL.equals(sport)) {
                // the halfway line and the centre circle, very faint
                p.setColor(0x14FFFFFF);
                c.drawLine(gx, b.top, gx, b.bottom, p);
                c.drawCircle(gx, b.top + h / 2, Math.min(w, h) * 0.32f, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(gx, b.top + h / 2, Ui.dp(2.5f), p);
                // mown stripes
                p.setColor(0x0DFFFFFF);
                float sw = w / 8f;
                for (int i = 0; i < 8; i += 2) c.drawRect(b.left + i * sw, b.top, b.left + (i + 1) * sw, b.bottom, p);
            } else if (BASKETBALL.equals(sport)) {
                // the boards of the floor, the centre circle and the three-point arcs
                p.setColor(0x0CFFB070);
                float plank = Math.max(Ui.dp(14), h / 7f);
                for (float y = b.top + plank; y < b.bottom; y += plank) c.drawLine(b.left, y, b.right, y, p);
                p.setColor(0x1FFFA050);
                c.drawCircle(gx, b.top + h / 2, Math.min(w, h) * 0.28f, p);
                c.drawLine(gx, b.top, gx, b.bottom, p);
                RectF arc = new RectF(b.left - h * 0.55f, b.top + h * 0.05f, b.left + h * 0.45f, b.bottom - h * 0.05f);
                c.drawArc(arc, -90, 180, false, p);
                arc.set(b.right - h * 0.45f, b.top + h * 0.05f, b.right + h * 0.55f, b.bottom - h * 0.05f);
                c.drawArc(arc, 90, 180, false, p);
            } else {
                // carbon fibre: a fine diagonal weave, and a red stripe
                p.setColor(0x09FFFFFF);
                float step = Ui.dp(6);
                for (float x = b.left - h; x < b.right; x += step) c.drawLine(x, b.bottom, x + h, b.top, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xCCE10600);
                android.graphics.Path s = new android.graphics.Path();
                float sw = Ui.dp(10);
                // across the bottom right corner (the F1 mark sits at the top left)
                s.moveTo(b.right, b.bottom - Ui.dp(30));
                s.lineTo(b.right - Ui.dp(30), b.bottom);
                s.lineTo(b.right - Ui.dp(30) - sw, b.bottom);
                s.lineTo(b.right, b.bottom - Ui.dp(30) - sw);
                s.close();
                c.drawPath(s, p);
                // a chequered strip at the bottom left
                float cell = Ui.dp(4);
                for (int row = 0; row < 3; row++)
                    for (int col = 0; col < 8; col++) {
                        p.setColor(((row + col) % 2 == 0) ? 0x22FFFFFF : 0x08FFFFFF);
                        float x = b.left + col * cell + Ui.dp(10), y = b.bottom - (row + 1) * cell - Ui.dp(8);
                        c.drawRect(x, y, x + cell, y + cell, p);
                    }
            }
            c.restore();
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
