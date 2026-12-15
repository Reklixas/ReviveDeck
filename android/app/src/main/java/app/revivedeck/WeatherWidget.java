package app.revivedeck;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Random;

/**
 * Weather as a little window: the card is the sky itself (a sunny blue with a glowing sun, grey rain with streaks,
 * falling snow, a starry night with the moon, storm clouds with lightning, layered clouds) with the place, the
 * temperature and the condition on it. A wide card adds the next days in a glass column at its right.
 */
final class WeatherWidget extends Widgets.Widget {
    static final int SUNNY = 0, NIGHT = 1, PARTLY = 2, PARTLY_NIGHT = 3, CLOUDY = 4, RAIN = 5, SNOW = 6, THUNDER = 7, FOG = 8;

    private final Sky sky;
    private final boolean forecast;
    private JSONObject last;

    WeatherWidget(Widgets.Host h, JSONObject s) {
        super(h, s);
        forecast = "forecast".equals(s.optString("type"));
        setBackgroundDrawable(null);
        setPadding(0, 0, 0, 0);
        sky = new Sky();
        addView(sky, fill());
    }

    @Override void update(String type, JSONObject m) {
        if (!"weather".equals(type)) return;
        last = m;
        sky.invalidate();
    }

    static int kind(int code, boolean day) {
        if (code == 0 || code == 1) return day ? SUNNY : NIGHT;
        if (code == 2) return day ? PARTLY : PARTLY_NIGHT;
        if (code == 45 || code == 48) return FOG;
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) return RAIN;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return SNOW;
        if (code >= 95) return THUNDER;
        return CLOUDY;
    }

    // ------------------------------------------------------------------ small glyphs (white)

    static void cloud(Canvas c, float cx, float cy, float s, Paint p) {
        c.drawCircle(cx - s * 0.22f, cy + s * 0.05f, s * 0.22f, p);
        c.drawCircle(cx + s * 0.05f, cy - s * 0.08f, s * 0.29f, p);
        c.drawCircle(cx + s * 0.28f, cy + s * 0.07f, s * 0.19f, p);
        c.drawRect(cx - s * 0.22f, cy + s * 0.05f, cx + s * 0.28f, cy + s * 0.27f, p);
    }

    static void glyph(Canvas c, int kind, float cx, float cy, float s, Paint p) {
        int color = p.getColor();
        switch (kind) {
            case SUNNY: {
                p.setColor(0xFFFFD43B);
                c.drawCircle(cx, cy, s * 0.22f, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(s * 0.08f);
                p.setStrokeCap(Paint.Cap.ROUND);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI * i / 4;
                    c.drawLine(cx + (float) Math.cos(a) * s * 0.33f, cy + (float) Math.sin(a) * s * 0.33f,
                            cx + (float) Math.cos(a) * s * 0.45f, cy + (float) Math.sin(a) * s * 0.45f, p);
                }
                p.setStyle(Paint.Style.FILL);
                break;
            }
            case NIGHT: case PARTLY_NIGHT: {
                // a crescent: the moon with a bite cut out on its own layer
                int save = c.saveLayer(cx - s, cy - s, cx + s, cy + s, null, Canvas.ALL_SAVE_FLAG);
                p.setColor(0xFFFFF4C2);
                c.drawCircle(cx, cy, s * 0.30f, p);
                p.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR));
                c.drawCircle(cx + s * 0.16f, cy - s * 0.12f, s * 0.26f, p);
                p.setXfermode(null);
                c.restoreToCount(save);
                if (kind == PARTLY_NIGHT) { p.setColor(0xFFFFFFFF); cloud(c, cx + s * 0.12f, cy + s * 0.12f, s * 0.6f, p); }
                break;
            }
            case PARTLY: {
                p.setColor(0xFFFFD43B);
                c.drawCircle(cx - s * 0.12f, cy - s * 0.12f, s * 0.22f, p);
                p.setColor(0xFFFFFFFF);
                cloud(c, cx + s * 0.08f, cy + s * 0.08f, s * 0.62f, p);
                break;
            }
            case RAIN: case SNOW: case THUNDER: {
                p.setColor(0xFFFFFFFF);
                cloud(c, cx, cy - s * 0.10f, s * 0.7f, p);
                if (kind == RAIN) {
                    p.setStrokeWidth(s * 0.07f);
                    p.setStrokeCap(Paint.Cap.ROUND);
                    p.setColor(0xFF9ED3FF);
                    for (int i = -1; i <= 1; i++) c.drawLine(cx + i * s * 0.17f, cy + s * 0.20f, cx + i * s * 0.17f - s * 0.06f, cy + s * 0.38f, p);
                } else if (kind == SNOW) {
                    p.setColor(0xFFFFFFFF);
                    for (int i = -1; i <= 1; i++) c.drawCircle(cx + i * s * 0.17f, cy + s * 0.30f + (i == 0 ? s * 0.06f : 0), s * 0.05f, p);
                } else {
                    p.setColor(0xFFFFD43B);
                    Path b = new Path();
                    b.moveTo(cx + s * 0.04f, cy + s * 0.08f);
                    b.lineTo(cx - s * 0.10f, cy + s * 0.30f);
                    b.lineTo(cx + s * 0.01f, cy + s * 0.30f);
                    b.lineTo(cx - s * 0.06f, cy + s * 0.48f);
                    b.lineTo(cx + s * 0.14f, cy + s * 0.22f);
                    b.lineTo(cx + s * 0.03f, cy + s * 0.22f);
                    b.close();
                    c.drawPath(b, p);
                }
                break;
            }
            default:
                p.setColor(0xFFFFFFFF);
                cloud(c, cx, cy, s * 0.8f, p);
        }
        p.setColor(color);
    }

    // ------------------------------------------------------------------ the sky

    private final class Sky extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clip = new Path();
        private final RectF r = new RectF();
        private final float[] flakes = new float[90]; // x, y, size triples in 0..1
        private long flash;

        Sky() {
            super(WeatherWidget.this.getContext());
            Ui.soft(this);
            Random rnd = new Random(7);
            for (int i = 0; i < flakes.length; i++) flakes[i] = rnd.nextFloat();
        }

        private void softCloud(Canvas c, float cx, float cy, float s, int color) {
            p.setColor(color);
            c.drawCircle(cx - s * 0.35f, cy + s * 0.05f, s * 0.32f, p);
            c.drawCircle(cx, cy - s * 0.12f, s * 0.42f, p);
            c.drawCircle(cx + s * 0.38f, cy + s * 0.02f, s * 0.30f, p);
            r.set(cx - s * 0.7f, cy, cx + s * 0.7f, cy + s * 0.34f);
            c.drawRoundRect(r, s * 0.17f, s * 0.17f, p);
        }

        /**
         * The week: today's place, date, condition and temperature (with sunrise, sunset and wind) over the sky,
         * and a glass column per day with its name, picture, high and low.
         */
        private void drawForecast(Canvas c, float w, float h, JSONObject m, boolean on, int kind, int code) {
            float pad = Ui.dp(14);
            JSONArray days = on ? m.optJSONArray("days") : null;
            int count = days == null ? 0 : days.length();
            // columns: as many days as fit at a comfortable width
            float gap = Ui.dp(8);
            int cols = Math.max(1, Math.min(Math.min(7, Math.max(count, 1)), (int) ((w - pad * 2 + gap) / (Ui.dp(58) + gap))));
            float colsTop = h * 0.46f;
            boolean showCols = count > 0 && h - colsTop - pad > Ui.dp(70);
            if (!showCols) colsTop = h;

            // top left: pin + place, the date, the condition
            p.setColor(0xFFFFFFFF);
            p.setShadowLayer(Ui.dp(5), 0, Ui.dp(1), 0x40000000);
            p.setTextAlign(Paint.Align.LEFT);
            float headH = colsTop - pad;
            float s1 = Math.min(Ui.dp(15), headH * 0.16f);
            float y = pad + s1;
            // pin
            float pr = s1 * 0.36f, px = pad + pr;
            c.drawCircle(px, y - s1 * 0.45f, pr, p);
            Path pin = new Path();
            pin.moveTo(px - pr * 0.95f, y - s1 * 0.35f);
            pin.lineTo(px, y + s1 * 0.12f);
            pin.lineTo(px + pr * 0.95f, y - s1 * 0.35f);
            pin.close();
            c.drawPath(pin, p);
            p.setTypeface(Ui.bold);
            p.setTextSize(s1);
            String city = on ? m.optString("city") : "Hava Durumu";
            c.drawText(Ui.fit(p, city.toUpperCase(Locale.getDefault()), w * 0.5f), pad + pr * 2 + Ui.dp(6), y, p);
            p.setTypeface(Ui.regular);
            float s2 = Math.min(Ui.dp(22), headH * 0.22f);
            p.setTextSize(s2);
            String date = new SimpleDateFormat("d MMMM EEEE", Locale.getDefault()).format(new Date());
            c.drawText(Ui.fit(p, date, w * 0.55f), pad, y + s2 + Ui.dp(6), p);
            p.setTextSize(Math.min(Ui.dp(14), headH * 0.15f));
            p.setColor(0xE6FFFFFF);
            float gs = p.getTextSize() * 1.5f;
            p.clearShadowLayer();
            glyph(c, kind, pad + gs / 2f, y + s2 + Ui.dp(14) + gs / 2f, gs, p);
            p.setShadowLayer(Ui.dp(4), 0, Ui.dp(1), 0x40000000);
            p.setColor(0xFFFFFFFF);
            if (on) c.drawText(getContext().getString(Widgets.weatherText(code)), pad + gs + Ui.dp(6), y + s2 + Ui.dp(14) + gs / 2f + p.getTextSize() * 0.36f, p);

            // top right: the temperature, sunrise / sunset and wind
            p.setTextAlign(Paint.Align.RIGHT);
            float tSize = Math.min(Ui.dp(56), headH * 0.62f);
            p.setTypeface(Ui.regular);
            p.setTextSize(tSize);
            String temp = on ? Math.round(m.optDouble("temp")) + "°" : "–";
            float tBase = pad + tSize * 0.86f;
            c.drawText(temp, w - pad, tBase, p);
            JSONObject today = days == null ? null : days.optJSONObject(0);
            p.setTextSize(Math.min(Ui.dp(12.5f), headH * 0.13f));
            p.setColor(0xE6FFFFFF);
            float ly = tBase + p.getTextSize() + Ui.dp(8);
            SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.getDefault());
            if (today != null && today.optLong("sunrise") > 0 && ly < colsTop - Ui.dp(4)) {
                c.drawText("Gün doğumu " + hm.format(new Date(today.optLong("sunrise"))) + "   Gün batımı " + hm.format(new Date(today.optLong("sunset"))), w - pad, ly, p);
                ly += p.getTextSize() + Ui.dp(5);
            }
            if (on && !Double.isNaN(m.optDouble("wind")) && ly < colsTop - Ui.dp(4))
                c.drawText("Rüzgâr " + Math.round(m.optDouble("wind")) + " km/s", w - pad, ly, p);
            p.clearShadowLayer();

            if (!showCols) return;
            // the days: glass columns
            int n = Math.min(cols, count);
            float colW = (w - pad * 2 - gap * (n - 1)) / n, colH = h - colsTop - pad;
            float cr = Ui.corner(Ui.dp(12));
            SimpleDateFormat wd = new SimpleDateFormat("EEE", Locale.getDefault());
            for (int i = 0; i < n; i++) {
                JSONObject d = days.optJSONObject(i);
                if (d == null) continue;
                float x = pad + i * (colW + gap);
                r.set(x, colsTop, x + colW, colsTop + colH);
                p.setColor(i == 0 ? 0x731B3FA0 : 0x5C16388F);
                c.drawRoundRect(r, cr, cr, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1, Ui.dp(1)));
                p.setColor(i == 0 ? 0x66FFFFFF : 0x26FFFFFF);
                c.drawRoundRect(r, cr, cr, p);
                p.setStyle(Paint.Style.FILL);
                float cx = r.centerX();
                float fs = Math.min(Ui.dp(14), Math.min(colW * 0.24f, colH * 0.12f));
                p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(Ui.bold);
                p.setTextSize(fs);
                p.setColor(0xFFFFFFFF);
                String name = i == 0 ? "Bugün" : wd.format(new Date(d.optLong("date")));
                name = name.toUpperCase(Locale.getDefault());
                c.drawText(Ui.fit(p, name, colW - Ui.dp(6)), cx, r.top + colH * 0.17f, p);
                float gsz = Math.min(colW * 0.62f, colH * 0.34f);
                glyph(c, kind(d.optInt("code"), true), cx, r.top + colH * 0.44f, gsz, p);
                p.setTypeface(Ui.regular);
                p.setTextSize(fs * 1.25f);
                p.setColor(0xFFFFFFFF);
                c.drawText(Math.round(d.optDouble("max")) + "°", cx, r.top + colH * 0.74f, p);
                p.setColor(0xB3FFFFFF);
                p.setTextSize(fs * 1.1f);
                c.drawText(Math.round(d.optDouble("min")) + "°", cx, r.top + colH * 0.90f, p);
            }
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            JSONObject m = last;
            boolean on = m != null && m.optBoolean("on");
            int code = on ? m.optInt("code", 3) : 3;
            int kind = kind(code, !on || m.optBoolean("isDay", true));

            float rad = Ui.corner(Ui.dp(radius));
            clip.reset();
            r.set(0, 0, w, h);
            clip.addRoundRect(r, rad, rad, Path.Direction.CW);
            c.save();
            c.clipPath(clip);
            long now = SystemClock.uptimeMillis();
            boolean animate = false;

            // background gradients per condition
            int top, bottom;
            switch (kind) {
                case SUNNY: top = 0xFF1C55D6; bottom = 0xFF63AEF7; break;
                case PARTLY: top = 0xFF2A62C9; bottom = 0xFF7FB2E6; break;
                case NIGHT: top = 0xFF070D24; bottom = 0xFF1C2F5E; break;
                case PARTLY_NIGHT: top = 0xFF0C1430; bottom = 0xFF2A3A62; break;
                case RAIN: top = 0xFF4B5563; bottom = 0xFF8592A1; break;
                case SNOW: top = 0xFF57536F; bottom = 0xFF9A96B3; break;
                case THUNDER: top = 0xFF141925; bottom = 0xFF3A4253; break;
                case FOG: top = 0xFF8A939E; bottom = 0xFFC3C9D0; break;
                default: top = 0xFF6C7886; bottom = 0xFFB0B9C3;
            }
            p.setColor(0xFFFFFFFF);
            p.setShader(new LinearGradient(0, 0, 0, h, top, bottom, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);

            switch (kind) {
                case SUNNY: case PARTLY: {
                    float sx = forecast ? w * 0.42f : w * 0.72f, sy = forecast ? h * 0.20f : h * 0.42f, sr = Math.min(w, h) * 0.13f;
                    p.setColor(0xFFFFFFFF);
                    p.setShader(new RadialGradient(sx, sy, sr * 5f, 0x99FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
                    c.drawCircle(sx, sy, sr * 5f, p);
                    p.setColor(0xFFFFFFFF);
                    p.setShader(new RadialGradient(sx, sy, sr * 1.6f, 0xFFFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
                    c.drawCircle(sx, sy, sr * 1.6f, p);
                    p.setShader(null);
                    float s = Math.min(w, h);
                    if (forecast) {
                        if (kind == PARTLY) softCloud(c, w * 0.52f, h * 0.27f, s * 0.26f, 0xE6F2F6FB);
                    } else {
                        softCloud(c, w * 0.86f, h * 0.96f, s * 0.26f, 0xB3FFFFFF);
                        softCloud(c, w * 0.62f, h * 1.02f, s * 0.20f, 0x80FFFFFF);
                        if (kind == PARTLY) softCloud(c, w * 0.80f, h * 0.60f, s * 0.24f, 0xE6F2F6FB);
                    }
                    break;
                }
                case NIGHT: case PARTLY_NIGHT: {
                    Random rnd = new Random(3);
                    for (int i = 0; i < 46; i++) {
                        float x = rnd.nextFloat() * w, y = rnd.nextFloat() * h * 0.78f, a = 0.35f + rnd.nextFloat() * 0.65f;
                        p.setColor(Ui.alpha(0xFFFFFFFF, a));
                        c.drawCircle(x, y, Ui.dp(0.6f + rnd.nextFloat() * 1.0f), p);
                    }
                    // a dark hill along the bottom right
                    Path hill = new Path();
                    hill.moveTo(w * 0.35f, h);
                    hill.cubicTo(w * 0.55f, h * 0.86f, w * 0.75f, h * 0.80f, w, h * 0.70f);
                    hill.lineTo(w, h);
                    hill.close();
                    p.setColor(0xFF0A1022);
                    c.drawPath(hill, p);
                    if (kind == PARTLY_NIGHT) softCloud(c, w * 0.72f, h * 0.36f, Math.min(w, h) * 0.30f, 0x667E8BAA);
                    break;
                }
                case CLOUDY: case FOG: {
                    float s = Math.min(w, h);
                    softCloud(c, w * 0.82f, h * 0.30f, s * 0.36f, 0x40FFFFFF);
                    softCloud(c, w * 0.70f, h * 0.86f, s * 0.42f, 0x66E9EDF2);
                    softCloud(c, w * 0.20f, h * 1.02f, s * 0.30f, 0x4DF4F6F8);
                    if (kind == FOG) {
                        p.setColor(0x66FFFFFF);
                        for (int i = 0; i < 4; i++) c.drawRect(0, h * (0.35f + i * 0.15f), w, h * (0.35f + i * 0.15f) + Ui.dp(5), p);
                    }
                    break;
                }
                case RAIN: {
                    // streaks falling, and drops resting on the glass
                    p.setStrokeWidth(Math.max(1, Ui.dp(1.2f)));
                    p.setStrokeCap(Paint.Cap.ROUND);
                    float t = (now % 1200) / 1200f;
                    for (int i = 0; i < 30; i++) {
                        float x = flakes[i * 3] * w, len = h * (0.06f + flakes[i * 3 + 2] * 0.06f);
                        float y = ((flakes[i * 3 + 1] + t * (1.2f + flakes[i * 3 + 2])) % 1.2f) * h - len;
                        p.setColor(0x55FFFFFF);
                        c.drawLine(x, y, x - len * 0.25f, y + len, p);
                    }
                    Random rnd = new Random(11);
                    for (int i = 0; i < 26; i++) {
                        float x = rnd.nextFloat() * w, y = rnd.nextFloat() * h, s = Ui.dp(1.2f + rnd.nextFloat() * 2.4f);
                        p.setColor(0x40FFFFFF);
                        c.drawCircle(x, y, s, p);
                        p.setColor(0x30000000);
                        c.drawCircle(x + s * 0.3f, y + s * 0.35f, s * 0.6f, p);
                    }
                    animate = true;
                    break;
                }
                case SNOW: {
                    float t = (now % 6000) / 6000f;
                    for (int i = 0; i < 30; i++) {
                        float sz = Ui.dp(1.2f + flakes[i * 3 + 2] * 2.6f);
                        float y = ((flakes[i * 3 + 1] + t * (0.6f + flakes[i * 3 + 2] * 0.6f)) % 1.1f) * h - sz;
                        float x = flakes[i * 3] * w + (float) Math.sin((t * 6.28f + i) * 1.3f) * Ui.dp(6);
                        p.setColor(Ui.alpha(0xFFFFFFFF, 0.55f + flakes[i * 3 + 2] * 0.45f));
                        c.drawCircle(x, y, sz, p);
                    }
                    animate = true;
                    break;
                }
                case THUNDER: {
                    float s = Math.min(w, h);
                    softCloud(c, w * 0.25f, h * 0.30f, s * 0.45f, 0x553E4657);
                    softCloud(c, w * 0.75f, h * 0.40f, s * 0.52f, 0x66515A6D);
                    softCloud(c, w * 0.50f, h * 0.85f, s * 0.60f, 0x55232936);
                    if (flash == 0 || now - flash > 7000) flash = now;
                    long age = now - flash;
                    if (age < 260) {
                        p.setColor(Ui.alpha(0xFFFFFFFF, 0.25f * (1 - age / 260f)));
                        c.drawRect(0, 0, w, h, p);
                        // the bolt itself
                        Path b = new Path();
                        float bx = w * 0.70f, bs = h * 0.55f, by0 = h * 0.30f;
                        b.moveTo(bx, by0);
                        b.lineTo(bx - bs * 0.16f, by0 + bs * 0.45f);
                        b.lineTo(bx - bs * 0.02f, by0 + bs * 0.42f);
                        b.lineTo(bx - bs * 0.12f, by0 + bs * 0.90f);
                        b.lineTo(bx + bs * 0.12f, by0 + bs * 0.32f);
                        b.lineTo(bx - bs * 0.01f, by0 + bs * 0.35f);
                        b.close();
                        p.setColor(Ui.alpha(0xFFFFF3B0, 0.9f * (1 - age / 260f)));
                        c.drawPath(b, p);
                    }
                    animate = true;
                    break;
                }
            }
            if (kind == SUNNY || kind == PARTLY) {
                // keep text readable on the bright sky
                p.setColor(0xFFFFFFFF);
                p.setShader(new LinearGradient(0, 0, 0, h * 0.55f, 0x33000000, 0x00000000, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h * 0.55f, p);
                p.setShader(null);
            }

            if (forecast) {
                drawForecast(c, w, h, m, on, kind, code);
                c.restore();
                if (animate) postInvalidateDelayed(kind == THUNDER ? 150 : 80);
                return;
            }

            // texts
            float pad = Ui.dp(14);
            JSONArray days = on ? m.optJSONArray("days") : null;
            boolean wide = w > h * 1.8f && days != null && days.length() > 1;
            float textW = wide ? w * 0.48f : w;
            p.setColor(0xFFFFFFFF);
            p.setShadowLayer(Ui.dp(6), 0, Ui.dp(1), 0x40000000);
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(Ui.bold);
            float citySize = Math.min(Ui.dp(17), h * 0.11f);
            p.setTextSize(citySize);
            String city = on ? m.optString("city") : "Hava Durumu";
            c.drawText(Ui.fit(p, city, textW - pad * 2), pad, pad + citySize * 0.9f, p);
            String temp = on ? Math.round(m.optDouble("temp")) + "°" : "–";
            float tempSize = Math.min(Ui.dp(58), h * 0.36f);
            p.setTypeface(Ui.regular);
            p.setTextSize(tempSize);
            c.drawText(temp, pad - tempSize * 0.04f, pad + citySize + tempSize * 0.95f, p);
            // bottom: glyph and condition (and today's range when there is room)
            float gs = Math.min(Ui.dp(22), h * 0.14f);
            float by = h - pad - gs / 2f;
            p.clearShadowLayer();
            glyph(c, kind, pad + gs / 2f, by, gs, p);
            p.setColor(0xFFFFFFFF);
            p.setShadowLayer(Ui.dp(4), 0, Ui.dp(1), 0x40000000);
            p.setTypeface(Ui.bold);
            p.setTextSize(Math.min(Ui.dp(14), h * 0.095f));
            String cond = on ? getContext().getString(Widgets.weatherText(code)) : "";
            JSONObject today = days == null ? null : days.optJSONObject(0);
            if (today != null && h > Ui.dp(120) && !wide)
                cond += "  ·  " + Math.round(today.optDouble("max")) + "° / " + Math.round(today.optDouble("min")) + "°";
            c.drawText(Ui.fit(p, cond, textW - pad * 2 - gs - Ui.dp(8)), pad + gs + Ui.dp(8), by + p.getTextSize() * 0.36f, p);
            p.clearShadowLayer();

            // wide: the next days in a glass column
            if (wide) {
                float gx = w * 0.52f, gTop = Ui.dp(10), gBot = h - Ui.dp(10);
                r.set(gx, gTop, w - Ui.dp(10), gBot);
                float gr = Ui.corner(Ui.dp(Math.max(0, radius - 6)));
                p.setColor(0x33000000);
                c.drawRoundRect(r, gr, gr, p);
                p.setColor(0x1FFFFFFF);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1, Ui.dp(1)));
                c.drawRoundRect(r, gr, gr, p);
                p.setStyle(Paint.Style.FILL);
                int n = Math.min(5, days.length() - 1);
                n = Math.max(1, Math.min(n, (int) ((r.height() - Ui.dp(12)) / Ui.dp(22))));
                float rowH = (r.height() - Ui.dp(12)) / n;
                float fs = Math.min(Ui.dp(14), rowH * 0.48f);
                SimpleDateFormat wd = new SimpleDateFormat("EEE", Locale.getDefault());
                for (int i = 0; i < n; i++) {
                    JSONObject d = days.optJSONObject(i + 1);
                    if (d == null) continue;
                    float cy = r.top + Ui.dp(6) + rowH * (i + 0.5f);
                    p.setTypeface(Ui.bold);
                    p.setTextSize(fs);
                    p.setColor(0xFFFFFFFF);
                    p.setTextAlign(Paint.Align.LEFT);
                    String name = wd.format(new Date(d.optLong("date")));
                    if (name.length() > 0) name = Character.toUpperCase(name.charAt(0)) + name.substring(1);
                    c.drawText(name, r.left + Ui.dp(12), cy + fs * 0.36f, p);
                    glyph(c, kind(d.optInt("code"), true), r.left + r.width() * 0.42f, cy, fs * 1.5f, p);
                    p.setTextAlign(Paint.Align.RIGHT);
                    p.setColor(0xFFFFFFFF);
                    c.drawText(Math.round(d.optDouble("max")) + "", r.right - Ui.dp(12), cy + fs * 0.36f, p);
                    p.setTypeface(Ui.regular);
                    p.setColor(0x99FFFFFF);
                    c.drawText(Math.round(d.optDouble("min")) + "", r.right - Ui.dp(12) - fs * 2.2f, cy + fs * 0.36f, p);
                }
            }
            c.restore();
            if (animate) postInvalidateDelayed(kind == THUNDER ? 150 : 80);
        }
    }
}
