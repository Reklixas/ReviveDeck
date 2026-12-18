package app.revivedeck;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

/**
 * The tablet's update prompt, drawn in the current style's colours: a card in the middle of a dimmed screen with a
 * download badge, the versions, a "Hemen Güncelle" button (which turns into the download's progress bar) and a
 * close button; and the small "Hemen Güncelle" pill that waits in the header once the card has been closed.
 */
final class UpdateUi {
    private UpdateUi() {}

    interface Actions {
        void updateNow();
        void updateClose();
    }

    /** Dark or light text, whichever reads on {@code c}. */
    static int onColor(int c) {
        float l = (((c >> 16) & 0xFF) * 0.299f + ((c >> 8) & 0xFF) * 0.587f + (c & 0xFF) * 0.114f) / 255f;
        return l > 0.62f ? 0xFF0E1218 : 0xFFFFFFFF;
    }

    /** A download glyph (arrow into a tray) centred on cx, cy, {@code s} wide. */
    static void download(Canvas c, float cx, float cy, float s, Paint p) {
        Paint.Style st = p.getStyle();
        float sw = p.getStrokeWidth();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.5f, s * 0.11f));
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        Path path = new Path();
        path.moveTo(cx, cy - s * 0.42f);
        path.lineTo(cx, cy + s * 0.12f);
        path.moveTo(cx - s * 0.22f, cy - s * 0.08f);
        path.lineTo(cx, cy + s * 0.14f);
        path.lineTo(cx + s * 0.22f, cy - s * 0.08f);
        path.moveTo(cx - s * 0.40f, cy + s * 0.18f);
        path.lineTo(cx - s * 0.40f, cy + s * 0.40f);
        path.lineTo(cx + s * 0.40f, cy + s * 0.40f);
        path.lineTo(cx + s * 0.40f, cy + s * 0.18f);
        c.drawPath(path, p);
        p.setStyle(st);
        p.setStrokeWidth(sw);
    }

    // ================================================================== the popup

    static final class Popup extends View {
        private final Actions actions;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF card = new RectF(), button = new RectF(), close = new RectF();
        private final String ver, mine;
        private final long size;
        private int progress = -1;   // -1: not downloading
        private String error;
        private int pressed;         // 1 button, 2 close

        Popup(Context ctx, String ver, String mine, long size, Actions actions) {
            super(ctx);
            this.ver = ver;
            this.mine = mine;
            this.size = size;
            this.actions = actions;
            setClickable(true);
        }

        void progress(int percent) { progress = percent; error = null; invalidate(); }
        void failed(String message) { progress = -1; error = message; invalidate(); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pressed = button.contains(x, y) ? 1 : close.contains(x, y) ? 2 : 0;
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                    int hit = button.contains(x, y) ? 1 : close.contains(x, y) ? 2 : 0;
                    int was = pressed;
                    pressed = 0;
                    invalidate();
                    if (hit != 0 && hit == was) {
                        if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                        if (hit == 1 && progress < 0) actions.updateNow();
                        else if (hit == 2 && progress < 0) actions.updateClose();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    pressed = 0;
                    invalidate();
                    return true;
            }
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            int accent = Ui.hue();
            int ink = Ui.TEXT, muted = Ui.mix(Ui.MUTED, Ui.TEXT, 0.35f); // stronger than plain muted: readable on every style
            // the dimmed screen behind
            c.drawColor(0xA6000000);

            float cw = Math.min(w - Ui.dp(48), Ui.dp(380)), chh = Ui.dp(error != null ? 330 : 312);
            card.set((w - cw) / 2f, (h - chh) / 2f, (w + cw) / 2f, (h + chh) / 2f);
            float r = Ui.flat() ? 0 : Ui.dp(26);

            // the card: the style's panel, a soft accent glow from the top, a thin edge
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.PANEL | 0xFF000000);
            if (Ui.skin != null && !Ui.light) p.setColor(Ui.mix(0xFF0A0D14, accent, 0.10f));
            c.drawRoundRect(card, r, r, p);
            p.setColor(0xFFFFFFFF);
            p.setShader(new RadialGradient(card.centerX(), card.top, cw * 0.75f,
                    Ui.alpha(accent, Ui.light ? 0.14f : 0.26f), 0x00000000, Shader.TileMode.CLAMP));
            c.drawRoundRect(card, r, r, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, Ui.dp(1)));
            p.setColor(Ui.alpha(accent, 0.45f));
            c.drawRoundRect(card, r, r, p);
            p.setStyle(Paint.Style.FILL);

            // close button, top right
            float cs = Ui.dp(34), m = Ui.dp(14);
            close.set(card.right - m - cs, card.top + m, card.right - m, card.top + m + cs);
            p.setColor(Ui.alpha(ink, pressed == 2 ? 0.16f : 0.08f));
            c.drawOval(close, p);
            p.setColor(progress >= 0 ? Ui.alpha(muted, 0.4f) : muted);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.5f, Ui.dp(2)));
            p.setStrokeCap(Paint.Cap.ROUND);
            float xr = cs * 0.2f;
            c.drawLine(close.centerX() - xr, close.centerY() - xr, close.centerX() + xr, close.centerY() + xr, p);
            c.drawLine(close.centerX() + xr, close.centerY() - xr, close.centerX() - xr, close.centerY() + xr, p);
            p.setStyle(Paint.Style.FILL);

            // the badge: a glowing accent disc with the download glyph
            float bx = card.centerX(), by = card.top + Ui.dp(70), br = Ui.dp(32);
            p.setColor(0xFFFFFFFF);
            p.setShader(new RadialGradient(bx, by, br * 2.1f, Ui.alpha(accent, 0.45f), 0x00000000, Shader.TileMode.CLAMP));
            c.drawCircle(bx, by, br * 2.1f, p);
            p.setColor(0xFFFFFFFF);
            p.setShader(new LinearGradient(bx, by - br, bx, by + br, Ui.mix(accent, 0xFFFFFFFF, 0.22f), Ui.mix(accent, 0xFF000000, 0.12f), Shader.TileMode.CLAMP));
            c.drawCircle(bx, by, br, p);
            p.setShader(null);
            p.setColor(onColor(accent));
            download(c, bx, by, br * 0.95f, p);

            // title and versions
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(21));
            p.setColor(ink);
            float ty = by + br + Ui.dp(40);
            c.drawText("Güncelleme Hazır", bx, ty, p);
            p.setTypeface(Ui.regular);
            p.setTextSize(Ui.dp(14));
            p.setColor(muted);
            String mb = size > 0 ? String.format(java.util.Locale.US, " · %.1f MB", size / 1048576f) : "";
            c.drawText("Revive Deck v" + ver + mb, bx, ty + Ui.dp(26), p);
            c.drawText("Şu an v" + mine + " kullanıyorsun. Ayarların korunur.", bx, ty + Ui.dp(46), p);
            if (error != null) {
                p.setColor(Ui.light ? 0xFFC62828 : 0xFFFF6B6B);
                p.setTextSize(Ui.dp(12.5f));
                String msg = error.length() > 60 ? error.substring(0, 57) + "…" : error;
                c.drawText(msg, bx, ty + Ui.dp(68), p);
            }

            // the button: accent gradient with the glyph, or the download's progress
            float bh = Ui.dp(50), pad = Ui.dp(24);
            button.set(card.left + pad, card.bottom - pad - bh, card.right - pad, card.bottom - pad);
            float rr = Ui.flat() ? 0 : bh / 2f;
            if (progress >= 0) {
                p.setColor(Ui.alpha(accent, 0.18f));
                c.drawRoundRect(button, rr, rr, p);
                RectF fill = new RectF(button.left, button.top, button.left + button.width() * Math.max(0.06f, progress / 100f), button.bottom);
                c.save();
                c.clipRect(fill);
                p.setColor(0xFFFFFFFF);
                p.setShader(new LinearGradient(button.left, 0, button.right, 0, Ui.mix(accent, 0xFFFFFFFF, 0.12f), accent, Shader.TileMode.CLAMP));
                c.drawRoundRect(button, rr, rr, p);
                p.setShader(null);
                c.restore();
                p.setTypeface(Ui.bold);
                p.setTextSize(Ui.dp(15));
                p.setColor(progress > 55 ? onColor(accent) : ink);
                c.drawText(progress >= 100 ? "Yükleyici açılıyor…" : "İndiriliyor… %" + progress, button.centerX(), button.centerY() + Ui.dp(5.5f), p);
            } else {
                int top = Ui.mix(accent, 0xFFFFFFFF, pressed == 1 ? 0.02f : 0.14f), bottom = Ui.mix(accent, 0xFF000000, pressed == 1 ? 0.22f : 0.08f);
                p.setColor(0xFFFFFFFF);
                p.setShader(new LinearGradient(0, button.top, 0, button.bottom, top, bottom, Shader.TileMode.CLAMP));
                c.drawRoundRect(button, rr, rr, p);
                p.setShader(null);
                int on = onColor(accent);
                p.setTypeface(Ui.bold);
                p.setTextSize(Ui.dp(16));
                String label = error != null ? "Tekrar Dene" : "Hemen Güncelle";
                float tw = p.measureText(label), gs = Ui.dp(20), gap = Ui.dp(10);
                float start = button.centerX() - (tw + gs + gap) / 2f;
                p.setColor(on);
                download(c, start + gs / 2f, button.centerY(), gs, p);
                p.setTextAlign(Paint.Align.LEFT);
                c.drawText(label, start + gs + gap, button.centerY() + Ui.dp(5.5f), p);
            }
        }
    }

    // ================================================================== About (three taps on the logo)

    interface AboutActions {
        void checkUpdates();
        void openGitHub();
        void closeAbout();
    }

    /**
     * About Revive Deck: the logo, the name, this app's version (and the PC's when it differs), and two buttons:
     * check for updates and open the project's GitHub page. A tap outside the card closes it.
     */
    static final class About extends View {
        private final AboutActions actions;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF card = new RectF(), check = new RectF(), github = new RectF(), close = new RectF(), tmp = new RectF();
        private final String mine, pc;
        private final boolean hasRepo;
        private String status = "";
        private boolean busy;
        private int pressed; // 1 check, 2 github, 3 close

        About(Context ctx, String mine, String pc, boolean hasRepo, AboutActions actions) {
            super(ctx);
            this.mine = mine;
            this.pc = pc;
            this.hasRepo = hasRepo;
            this.actions = actions;
            setClickable(true);
        }

        void status(String text, boolean working) { status = text; busy = working; invalidate(); }

        private int hit(float x, float y) {
            if (check.contains(x, y)) return 1;
            if (hasRepo && github.contains(x, y)) return 2;
            if (close.contains(x, y)) return 3;
            return card.contains(x, y) ? 0 : 4; // 4: outside the card
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pressed = hit(e.getX(), e.getY());
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                    int h = hit(e.getX(), e.getY()), was = pressed;
                    pressed = 0;
                    invalidate();
                    if (h != was || h == 0) return true;
                    if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    if (h == 1 && !busy) actions.checkUpdates();
                    else if (h == 2) actions.openGitHub();
                    else if (h >= 3) actions.closeAbout();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    pressed = 0;
                    invalidate();
                    return true;
            }
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            int accent = Ui.hue(), ink = Ui.TEXT, muted = Ui.MUTED;
            c.drawColor(0xA6000000);
            float bh = Ui.dp(48), gap = Ui.dp(12), pad = Ui.dp(24);
            float cw = Math.min(w - Ui.dp(48), Ui.dp(360));
            // laid out from the top: logo, name, version, status line, then the buttons
            float ls = Math.min(Ui.dp(72), Math.max(Ui.dp(40), h * 0.14f));
            float chh = Ui.dp(30) + ls + Ui.dp(34) + Ui.dp(24) + Ui.dp(22) + Ui.dp(22) + bh + (hasRepo ? gap + bh : 0) + pad;
            card.set((w - cw) / 2f, (h - chh) / 2f, (w + cw) / 2f, (h + chh) / 2f);
            float r = Ui.flat() ? 0 : Ui.dp(26);
            p.setShader(null);
            p.setColor(Ui.skin != null && !Ui.light ? Ui.mix(0xFF0A0D14, accent, 0.10f) : Ui.PANEL | 0xFF000000);
            c.drawRoundRect(card, r, r, p);
            p.setColor(0xFFFFFFFF);
            p.setShader(new RadialGradient(card.centerX(), card.top, cw * 0.75f, Ui.alpha(accent, Ui.light ? 0.14f : 0.24f), 0x00000000, Shader.TileMode.CLAMP));
            c.drawRoundRect(card, r, r, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, Ui.dp(1)));
            p.setColor(Ui.alpha(accent, 0.45f));
            c.drawRoundRect(card, r, r, p);
            p.setStyle(Paint.Style.FILL);

            // close, top right
            float cs = Ui.dp(34), m = Ui.dp(14);
            close.set(card.right - m - cs, card.top + m, card.right - m, card.top + m + cs);
            p.setColor(Ui.alpha(ink, pressed == 3 ? 0.16f : 0.08f));
            c.drawOval(close, p);
            p.setColor(muted);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.5f, Ui.dp(2)));
            p.setStrokeCap(Paint.Cap.ROUND);
            float xr = cs * 0.2f;
            c.drawLine(close.centerX() - xr, close.centerY() - xr, close.centerX() + xr, close.centerY() + xr, p);
            c.drawLine(close.centerX() + xr, close.centerY() - xr, close.centerX() - xr, close.centerY() + xr, p);
            p.setStyle(Paint.Style.FILL);

            // the logo with a soft glow
            float lx = card.centerX() - ls / 2f, ly = card.top + Ui.dp(30);
            p.setColor(0xFFFFFFFF);
            p.setShader(new RadialGradient(card.centerX(), ly + ls / 2f, ls * 1.2f, Ui.alpha(accent, 0.32f), 0x00000000, Shader.TileMode.CLAMP));
            c.drawCircle(card.centerX(), ly + ls / 2f, ls * 1.2f, p);
            p.setShader(null);
            Ui.Logo.paint(c, lx, ly, ls, p, path, tmp);

            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(22));
            p.setColor(ink);
            float ty = ly + ls + Ui.dp(34);
            c.drawText("Revive Deck", card.centerX(), ty, p);
            p.setTypeface(Ui.regular);
            p.setTextSize(Ui.dp(14));
            p.setColor(muted);
            String ver = "Sürüm " + mine + (pc.length() > 0 && !pc.equals(mine) ? "  ·  PC " + pc : "");
            c.drawText(ver, card.centerX(), ty + Ui.dp(24), p);
            if (status.length() > 0) {
                p.setTextSize(Ui.dp(13));
                p.setColor(busy ? muted : Ui.light ? Ui.deep(accent) : accent);
                c.drawText(Ui.fit(p, status, cw - 2 * pad), card.centerX(), ty + Ui.dp(46), p);
            }

            // the buttons: check (filled), GitHub (outlined)
            float by = ty + Ui.dp(24) + Ui.dp(22) + Ui.dp(22);
            check.set(card.left + pad, by, card.right - pad, by + bh);
            if (hasRepo) github.set(card.left + pad, check.bottom + gap, card.right - pad, check.bottom + gap + bh);
            else github.setEmpty();
            float rr = Ui.flat() ? 0 : bh / 2f;
            int top = Ui.mix(accent, 0xFFFFFFFF, pressed == 1 ? 0.02f : 0.14f), bot = Ui.mix(accent, 0xFF000000, pressed == 1 ? 0.22f : 0.08f);
            p.setColor(0xFFFFFFFF);
            p.setShader(new LinearGradient(0, check.top, 0, check.bottom, top, bot, Shader.TileMode.CLAMP));
            c.drawRoundRect(check, rr, rr, p);
            p.setShader(null);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(15));
            p.setColor(onColor(accent));
            c.drawText(busy ? "Denetleniyor…" : "Güncellemeleri Denetle", check.centerX(), check.centerY() + Ui.dp(5.2f), p);
            if (hasRepo) {
                p.setColor(Ui.alpha(accent, pressed == 2 ? 0.20f : 0.08f));
                c.drawRoundRect(github, rr, rr, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1, Ui.dp(1.2f)));
                p.setColor(Ui.alpha(accent, 0.5f));
                c.drawRoundRect(github, rr, rr, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(Ui.light ? Ui.deep(accent) : Ui.mix(accent, 0xFFFFFFFF, 0.3f));
                c.drawText("GitHub Sayfası", github.centerX(), github.centerY() + Ui.dp(5.2f), p);
            }
        }
    }

    // ================================================================== the header button

    static final class Pill extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private static final String LABEL = "Hemen Güncelle";
        private boolean down;

        Pill(Context ctx, final Actions actions) {
            super(ctx);
            setClickable(true);
            setOnClickListener(new OnClickListener() {
                @Override public void onClick(View v) {
                    if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    actions.updateNow();
                }
            });
        }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(12.5f));
            int w = (int) (p.measureText(LABEL) + Ui.dp(14 + 16 + 8 + 14));
            setMeasuredDimension(w, Ui.dp(30));
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) { down = true; invalidate(); }
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { down = false; invalidate(); }
            return super.onTouchEvent(e);
        }

        @Override protected void onDraw(Canvas c) {
            int accent = Ui.hue();
            float w = getWidth(), h = getHeight(), rr = Ui.flat() ? 0 : h / 2f;
            r.set(Ui.dp(1), Ui.dp(1), w - Ui.dp(1), h - Ui.dp(1));
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            p.setShader(new LinearGradient(0, 0, w, 0, Ui.alpha(accent, down ? 0.34f : 0.24f), Ui.alpha(accent, down ? 0.22f : 0.12f), Shader.TileMode.CLAMP));
            c.drawRoundRect(r, rr, rr, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, Ui.dp(1)));
            p.setColor(Ui.alpha(accent, 0.7f));
            c.drawRoundRect(r, rr, rr, p);
            p.setStyle(Paint.Style.FILL);
            int fg = Ui.light ? Ui.mix(accent, 0xFF000000, 0.35f) : Ui.mix(accent, 0xFFFFFFFF, 0.35f);
            p.setColor(fg);
            download(c, Ui.dp(14) + Ui.dp(8), h / 2f, Ui.dp(15), p);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(12.5f));
            p.setTextAlign(Paint.Align.LEFT);
            c.drawText(LABEL, Ui.dp(14 + 16 + 8), h / 2f + Ui.dp(4.5f), p);
        }
    }
}
