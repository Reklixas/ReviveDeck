package app.revivedeck;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONObject;

/**
 * Screen time: how long you have sat at the PC without a real break, measured by the PC from its own keyboard and
 * mouse. The whole card turns from a pastel green through yellow and orange to red as the time grows, with one word
 * for the state. The steps follow common ergonomic advice (a short break every 30 minutes, a real one after an hour,
 * no more than 90 minutes in one go): under 30 minutes Zinde, under 60 Dikkat, under 90 Yorgun, then Mola. Each step
 * up beeps on the tablet; orange and red beep several times and make the card flash. "Mola Veriyorum" starts a break:
 * the count is at zero and the card waits for "Geri Döndüm", after which the count starts fresh.
 */
final class ScreenTimeWidget extends Widgets.Widget {
    private long since = System.currentTimeMillis(), today;
    private boolean onBreak, loaded;
    private final Face face;
    private final boolean sound;
    /** The step last seen (-1 before the first message, so connecting never beeps). */
    private int shownLevel = -1;
    private int flashes;
    private boolean flashOn;
    private final Handler handler = new Handler(Looper.getMainLooper());

    /** Minutes where each step starts: Dikkat, Yorgun, Mola. */
    static final int[] STEPS = {30, 60, 90};
    static final String[] WORDS = {"Zinde", "Dikkat", "Yorgun", "Mola"};
    /** Green, yellow, orange, red (a warm wave palette): mixed with the theme to a pastel for the card. */
    static final int[] COLOURS = {0xFF7CCB2B, 0xFFF8DC1F, 0xFFF7931C, 0xFFE52A12};
    /** Above the word: one emoji per step, and a cup of tea on a break. */
    static final String[] EMOJI = {"\uD83D\uDE0A", "\uD83D\uDE10", "\uD83D\uDE29", "\uD83D\uDE2B"};
    static final String BREAK_EMOJI = "\u2615";

    ScreenTimeWidget(Widgets.Host h, JSONObject s) {
        super(h, s);
        sound = on("sound", true);
        face = new Face();
        addView(face, fill());
    }

    @Override void update(String type, JSONObject m) {
        if (!"screen".equals(type)) return;
        // the PC sends how long ago the count started: the tablet's own clock may be wrong
        if (m.has("ago")) since = System.currentTimeMillis() - m.optLong("ago");
        else if (m.has("since")) since = m.optLong("since");
        onBreak = m.has("brk") ? m.optBoolean("brk") : m.optBoolean("afk");
        today = m.optLong("today");
        loaded = true;
        check();
        face.invalidate();
    }

    @Override void tick() { check(); face.invalidate(); }

    static int level(long minutes) {
        int l = 0;
        while (l < STEPS.length && minutes >= STEPS[l]) l++;
        return l;
    }

    private long minutes() { return Math.max(0, (System.currentTimeMillis() - since) / 60000); }

    /** A step up: beeps (more at orange and red) and a flashing card; a step down (a break) just changes colour. */
    private void check() {
        if (!loaded) return;
        int l = level(minutes());
        int was = shownLevel;
        shownLevel = l;
        if (was < 0 || l <= was) { if (l != was) applyCard(); return; }
        applyCard();
        if (sound) beep(l == 1 ? 1 : l == 2 ? 2 : 3);
        if (l >= 2) { flashes = l == 2 ? 6 : 10; handler.removeCallbacks(flash); handler.post(flash); }
    }

    private final Runnable flash = new Runnable() {
        @Override public void run() {
            if (flashes-- <= 0) { flashOn = false; applyCard(); return; }
            flashOn = !flashOn;
            applyCard();
            handler.postDelayed(this, 380);
        }
    };

    /** Rounds of two short beeps, half a second apart; the tone generator is let go right after. */
    private void beep(final int rounds) {
        final ToneGenerator tg;
        try { tg = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 85); } catch (RuntimeException e) { return; }
        for (int i = 0; i < rounds; i++)
            handler.postDelayed(new Runnable() {
                @Override public void run() { try { tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 260); } catch (RuntimeException ignored) { } }
            }, i * 650L);
        handler.postDelayed(new Runnable() { @Override public void run() { tg.release(); } }, rounds * 650L + 400);
    }

    /** The step's pastel, made from the theme's card colour so it suits light and dark themes alike. */
    static int pastel(int level, boolean strong) {
        int base = Ui.light ? 0xFFFFFFFF : Ui.PANEL | 0xFF000000;
        return Ui.mix(base, COLOURS[level], strong ? (Ui.light ? 0.62f : 0.55f) : (Ui.light ? 0.30f : 0.26f));
    }

    private void applyCard() {
        if ("none".equals(opt("bg"))) return;
        int l = Math.max(0, shownLevel);
        setBackgroundDrawable(Ui.widgetCard(pastel(l, flashOn), radius));
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        handler.removeCallbacksAndMessages(null);
    }

    private final class Face extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF btn = new RectF(), r = new RectF();

        Face() { super(ScreenTimeWidget.this.getContext()); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_DOWN) return true;
            if (!btn.contains(e.getX(), e.getY())) return true;
            onBreak = !onBreak;
            since = System.currentTimeMillis(); // a break starts at zero, and so does the count after it
            host.send("screen", "a", onBreak ? "break" : "back");
            if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            check();
            invalidate();
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            long minutes = minutes();
            int l = level(minutes);
            // text in the step's deep colour on a light pastel, near-white on a dark one: always high contrast
            int strong = Ui.light ? Ui.mix(COLOURS[l], 0xFF000000, 0.55f) : Ui.mix(COLOURS[l], 0xFFFFFFFF, 0.55f);
            int soft = Ui.alpha(strong, 0.72f);
            boolean wide = w > h * 1.6f;
            float bh = Math.min(Ui.dp(40), h * 0.26f);

            // Mola Veriyorum / Geri Döndüm
            String label = onBreak ? "Geri Döndüm" : "Mola Veriyorum";
            p.setTypeface(Ui.bold);
            p.setTextSize(Math.min(Ui.dp(15), bh * 0.42f));
            float bw = Math.min(wide ? w * 0.38f : w, p.measureText(label) + Ui.dp(32));
            if (wide) btn.set(w - bw, (h - bh) / 2f, w, (h + bh) / 2f);
            else btn.set(0, h - bh, w, h);
            p.setColor(onBreak ? strong : Ui.alpha(strong, 0.14f));
            c.drawRoundRect(btn, Ui.corner(bh / 2f), Ui.corner(bh / 2f), p);
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(onBreak ? pastel(l, false) : strong);
            c.drawText(Ui.fit(p, label, btn.width() - Ui.dp(12)), btn.centerX(), btn.centerY() - (p.ascent() + p.descent()) / 2, p);
            boolean bars = !wide && h > Ui.dp(120);

            // the emoji, the word and the time, sized to the room they have so they never spill out
            String word = onBreak ? "Moladasın" : WORDS[l];
            String sub = onBreak ? "Geri Dönünce Sayaç Sıfırdan Başlar" : minutes < 60 ? minutes + " dk" : minutes / 60 + " sa " + minutes % 60 + " dk";
            float textW = wide ? w - bw - Ui.dp(12) : w;
            float room = wide ? h : btn.top - Ui.dp(bars ? 22 : 8);
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(Ui.bold);
            float big = Math.min(room * 0.24f, Ui.dp(32));
            p.setTextSize(big);
            float ww = p.measureText(word);
            if (ww > textW) big *= textW / ww;
            big = Math.max(big, Ui.dp(9));
            float small = Math.max(Ui.dp(8), Math.min(big * 0.55f, Ui.dp(16)));
            float emo = Math.min(big * 1.2f, room * 0.30f);
            float gap = Math.max(Ui.dp(2), big * 0.15f);
            float top = Math.max(0, (room - (emo + gap + big + gap + small)) / 2f);
            p.setTextSize(emo);
            p.setColor(strong); // only for fonts with plain emoji
            c.drawText(onBreak ? BREAK_EMOJI : EMOJI[l], 0, top - p.ascent(), p);
            top += emo + gap;
            p.setTextSize(big);
            c.drawText(word, 0, top - p.ascent() * 0.92f, p);
            top += big + gap;
            p.setTypeface(Ui.regular);
            p.setTextSize(small);
            p.setColor(soft);
            c.drawText(Ui.fit(p, sub, textW), 0, top - p.ascent() * 0.92f, p);

            // the steps as four small bars, the current one filled
            if (bars) {
                float bg = Ui.dp(4), bw4 = (w - bg * 3) / 4f, bt = btn.top - Ui.dp(14);
                for (int i = 0; i < 4; i++) {
                    r.set(i * (bw4 + bg), bt, i * (bw4 + bg) + bw4, bt + Ui.dp(5));
                    p.setColor(i <= l ? Ui.light ? Ui.mix(COLOURS[i], 0xFF000000, 0.15f) : COLOURS[i] : Ui.alpha(strong, 0.15f));
                    c.drawRoundRect(r, Ui.dp(3), Ui.dp(3), p);
                }
            }
            p.setTextAlign(Paint.Align.LEFT);
        }
    }
}
