package app.revivedeck;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The music card. The cover grows with the card (beside the text when the card is wide, above it when it is tall),
 * and with "Kapak renkleri" the card takes the colours of the cover: a soft, blurred copy of it behind everything
 * and the play button in its strongest colour.
 */
final class MediaWidget extends Widgets.Widget {
    private final Body body;
    private final Art art;
    private final Header header;
    private final Wave wave;
    private final TextView title, artist;
    private final Ui.Tile shuffle, prev, play, next, mute, repeat, sleep;
    private final Ui.Slider volume;
    private final Lyrics lyrics;
    private final Picker picker;
    private final boolean coverColours, showVolume, showApp, wantLyrics, showLoop, showSleep;
    private String repeatMode; // "off", "list", "one"; null: the player has no repeat
    private boolean canSeek;
    private long sleepAt; // elapsedRealtime when the music stops by itself; -1: at the end of the song; 0: none
    private int sleepIdx = -1;
    private static final int[] SLEEP = {15, 30, 60, -1, 0};
    private String songKey = "", lyricsKey = "", source = "";
    private long[] lineMs = new long[0];
    private String[] lineText = new String[0];
    private JSONArray sources = new JSONArray();
    private boolean lyricsOn;
    private Backdrop backdrop;
    private Bitmap shownArt;
    private boolean isMuted, playing, has;
    private Boolean shuffleOn;
    private double pos, dur;
    private long posAt;
    private int tint;

    MediaWidget(Widgets.Host h, JSONObject s) {
        super(h, s);
        coverColours = "art".equals(opt("style"));
        showVolume = on("volume", true);
        showApp = on("app", true);
        wantLyrics = on("lyrics", true);
        showLoop = on("loop", true);
        showSleep = on("sleep", true);
        lyricsOn = wantLyrics && MoreWidgets.prefs(h.ctx()).getBoolean("lyrics." + s.optString("id"), false);
        tint = Ui.hue();
        if (coverColours) {
            backdrop = new Backdrop(radius);
            setBackgroundDrawable(backdrop);
        }

        body = new Body(c());
        art = new Art(c());
        String r = opt("cover");
        art.radiusDp = "0".equals(r) ? 0 : "round".equals(r) ? -1 : r.length() > 0 ? parse(r, 16) : 16;
        body.addView(art);
        lyrics = new Lyrics(c());
        body.addView(lyrics);
        // a tap on the cover shows the lyrics in its place (when the song has them), a tap on them the cover again
        View.OnClickListener flip = new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!wantLyrics || (lineMs.length == 0 && !lyricsOn)) return;
                lyricsOn = !lyricsOn;
                MoreWidgets.prefs(c()).edit().putBoolean("lyrics." + spec.optString("id"), lyricsOn).apply();
                body.requestLayout();
            }
        };
        art.setOnClickListener(flip);
        lyrics.setOnClickListener(flip);

        header = new Header(c());
        body.addView(header);
        title = text(17, ink, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setIncludeFontPadding(false);
        artist = text(13, muted, false);
        artist.setSingleLine(true);
        artist.setEllipsize(TextUtils.TruncateAt.END);
        body.addView(title);
        body.addView(artist);
        wave = new Wave(c());
        body.addView(wave);

        shuffle = button("shuffle", "shuffle");
        prev = button("skip_previous-fill", "prev");
        play = button("play_arrow-fill", "toggle");
        next = button("skip_next-fill", "next");
        // next / previous: big glyphs without a disc, a little smaller than the play button
        prev.iconScale = next.iconScale = 1.6f;
        // held for half a second: 10 seconds back / ahead
        prev.longPress = new Ui.Press() { @Override public void onPress(Ui.Tile t) { host.track(t, host.send("media", "a", "skip", "v", -10)); } };
        next.longPress = new Ui.Press() { @Override public void onPress(Ui.Tile t) { host.track(t, host.send("media", "a", "skip", "v", 10)); } };
        repeat = button("repeat", "repeat");
        sleep = new Ui.Tile(c());
        sleep.iconName = "bedtime";
        sleep.color = 0x00000000;
        sleep.ink = muted;
        sleep.radiusDp = 999;
        sleep.onPress(new Ui.Press() {
            @Override public void onPress(Ui.Tile t) {
                // off → 15 → 30 → 60 min → the end of the song → off
                sleepIdx = (sleepIdx + 1) % SLEEP.length;
                host.track(t, host.send("media", "a", "sleep", "v", SLEEP[sleepIdx]));
            }
        });
        picker = new Picker(c());
        play.color = tint;
        play.ink = luminance(tint) > 0.6f ? 0xFF101317 : 0xFFFFFFFF;
        body.addView(shuffle);
        body.addView(prev);
        body.addView(play);
        body.addView(next);
        body.addView(repeat);
        body.addView(picker);

        mute = new Ui.Tile(c());
        mute.iconName = "volume_up-fill";
        mute.color = 0x00000000;
        mute.ink = muted;
        mute.radiusDp = 999;
        mute.onPress(new Ui.Press() {
            @Override public void onPress(Ui.Tile t) { host.track(t, host.send("vol", "mute", !isMuted)); }
        });
        body.addView(mute);
        volume = new Ui.Slider(c());
        volume.tint = tint;
        volume.onChange(new Ui.Change() {
            @Override public void onChange(int value, boolean done) { host.send("vol", "v", value); }
        });
        body.addView(volume);
        body.addView(sleep);
        addView(body, fill());
        title.setText(R.string.nothing_playing);
    }

    private static float parse(String s, float fallback) {
        try { return Float.parseFloat(s); } catch (NumberFormatException e) { return fallback; }
    }

    private Ui.Tile button(String icon, final String action) {
        Ui.Tile t = new Ui.Tile(c());
        t.iconName = icon;
        t.color = 0x00000000;
        t.ink = ink;
        t.radiusDp = 999; // a circle, whatever the size
        t.onPress(new Ui.Press() {
            @Override public void onPress(Ui.Tile tile) { if (tile.isEnabled()) host.track(tile, host.send("media", "a", action)); }
        });
        return t;
    }

    // ------------------------------------------------------------------ the music's own rhythm

    /** The PC's latest 24 frequency bands (0–100, bass first) and when they came. */
    static final int[] BANDS = new int[24];
    static long bandsAt;

    static void bands(String b64) {
        try {
            byte[] b = android.util.Base64.decode(b64, android.util.Base64.DEFAULT);
            for (int i = 0; i < BANDS.length && i < b.length; i++) BANDS[i] = b[i] & 0xFF;
            bandsAt = android.os.SystemClock.uptimeMillis();
        } catch (Throwable ignored) { }
    }

    /** True while the PC sends the music's bands (it does so while music plays). */
    static boolean live() { return android.os.SystemClock.uptimeMillis() - bandsAt < 500; }

    /** A band's level 0..1 at a place 0..1 along the bars (bass on the left), smoothly between bands. */
    static float level(float at) {
        float x = Math.max(0, Math.min(1, at)) * (BANDS.length - 1);
        int i = (int) x;
        float f = x - i, a = BANDS[i], b = BANDS[Math.min(BANDS.length - 1, i + 1)];
        return (a + (b - a) * f) / 100f;
    }

    void onBands() { wave.invalidate(); header.invalidate(); }

    /** Where the song is now, in seconds (counted on from the last message while playing). */
    double position() {
        double p = pos + (playing ? (android.os.SystemClock.elapsedRealtime() - posAt) / 1000.0 : 0);
        return dur > 0 ? Math.min(p, dur) : p;
    }

    @Override void tick() {
        if (playing && dur > 0) wave.invalidate();
        if (sleepAt != 0) header.invalidate();
    }

    @Override void update(String type, JSONObject m) {
        if ("lyrics".equals(type)) {
            JSONArray l = m.optJSONArray("lines");
            int n = l == null ? 0 : l.length();
            lineMs = new long[n];
            lineText = new String[n];
            for (int i = 0; i < n; i++) {
                JSONArray one = l.optJSONArray(i);
                lineMs[i] = one == null ? 0 : one.optLong(0);
                lineText[i] = one == null ? "" : one.optString(1);
            }
            lyricsKey = m.optString("key");
            body.requestLayout();
            lyrics.invalidate();
            return;
        }
        if (!"media".equals(type)) return;
        songKey = m.optString("key");
        repeatMode = m.isNull("repeat") || !m.has("repeat") ? null : m.optString("repeat");
        canSeek = m.optBoolean("canSeek");
        long at = m.optLong("sleepAt");
        // the PC's time: counted from the difference to its "now", the tablet's own clock may be off
        sleepAt = at > 0 ? android.os.SystemClock.elapsedRealtime() + (at - m.optLong("now", at)) : at;
        if (at == 0) sleepIdx = -1;
        sleep.ink = at != 0 ? tint : muted;
        sleep.invalidate();
        JSONArray src = m.optJSONArray("sources");
        sources = src == null ? new JSONArray() : src;
        source = m.optString("source");
        picker.invalidate();
        repeat.iconName = "one".equals(repeatMode) ? "repeat_one" : "repeat";
        repeat.ink = repeatMode != null && !"off".equals(repeatMode) ? tint : muted;
        repeat.setAlpha(repeatMode == null ? 0.35f : 1f);
        repeat.setEnabled(repeatMode != null);
        repeat.invalidate();
        has = m.optBoolean("has") && m.optString("title").length() > 0;
        if (has) {
            title.setText(m.optString("title"));
            String ar = m.optString("artist"), album = m.optString("album"), app = showApp ? m.optString("app") : "";
            StringBuilder sb = new StringBuilder(ar);
            for (String part : new String[] {album, app})
                if (part.length() > 0 && !part.equals(ar)) sb.append(sb.length() > 0 ? "  •  " : "").append(part);
            artist.setText(sb.toString());
        } else {
            title.setText(R.string.nothing_playing);
            artist.setText("");
        }
        playing = has && m.optBoolean("playing");
        pos = m.optDouble("pos", 0);
        dur = has ? m.optDouble("dur", 0) : 0;
        posAt = android.os.SystemClock.elapsedRealtime();
        shuffleOn = m.isNull("shuffle") || !m.has("shuffle") ? null : m.optBoolean("shuffle");
        shuffle.ink = Boolean.TRUE.equals(shuffleOn) ? tint : muted;
        shuffle.setAlpha(shuffleOn == null ? 0.35f : 1f);
        shuffle.setEnabled(shuffleOn != null);
        shuffle.invalidate();
        play.iconName = playing ? "pause-fill" : "play_arrow-fill";
        play.invalidate();
        String artId = m.isNull("artId") ? null : m.optString("artId");
        Bitmap b = has && artId != null ? host.art(artId) : null;
        if (b != shownArt) {
            shownArt = b;
            art.set(b);
            tint = b != null ? vivid(b, Ui.hue()) : Ui.hue();
            if (coverColours) backdrop.set(b, tint);
            play.color = tint;
            play.ink = luminance(tint) > 0.6f ? 0xFF101317 : 0xFFFFFFFF;
            volume.tint = tint;
            wave.seed = m.optString("title").hashCode();
            body.invalidate();
        }
        wave.seed = m.optString("title").hashCode();
        isMuted = m.optBoolean("muted");
        mute.iconName = isMuted ? "volume_off-fill" : "volume_up-fill";
        mute.invalidate();
        volume.set(m.optInt("vol"));
        header.invalidate();
        wave.invalidate();
        lyrics.invalidate(); // a new position (a seek, a pause) moves the words at once
        body.requestLayout();
    }

    /** "1:32", "1:02:05". */
    static String clock(double seconds) {
        int t = (int) Math.max(0, Math.round(seconds));
        int h = t / 3600, m = (t / 60) % 60, s = t % 60;
        return h > 0 ? h + ":" + (m < 10 ? "0" : "") + m + ":" + (s < 10 ? "0" : "") + s : m + ":" + (s < 10 ? "0" : "") + s;
    }

    // ------------------------------------------------------------------ "now playing" with a small equaliser

    /** Four little bars dancing while the music plays, and "ŞİMDİ ÇALIYOR" in the cover's colour. */
    final class Header extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Header(Context c) { super(c); p.setTypeface(Ui.bold); }

        @Override protected void onDraw(Canvas c) {
            float h = getHeight(), bw = Math.max(Ui.dp(2.5f), h * 0.16f), gap = bw * 0.8f;
            long t = android.os.SystemClock.uptimeMillis();
            p.setColor(tint);
            for (int i = 0; i < 4; i++) {
                float f = live() ? 0.2f + 0.8f * level((i + 0.5f) / 5f)
                        : playing ? 0.35f + 0.65f * (float) Math.abs(Math.sin(t / (210.0 + i * 47) + i * 1.3)) : new float[] {0.45f, 0.8f, 0.6f, 0.35f}[i];
                float bh = h * 0.8f * f, x = i * (bw + gap);
                r.set(x, (h - bh) / 2, x + bw, (h + bh) / 2);
                c.drawRoundRect(r, Ui.corner(bw / 2), Ui.corner(bw / 2), p);
            }
            p.setTextSize(Math.min(Ui.dp(12), h * 0.78f));
            p.setTextAlign(Paint.Align.LEFT);
            String label = getContext().getString(playing ? R.string.media_playing : has ? R.string.media_paused : R.string.media_idle);
            // the sleep timer: minutes left, or the end of the song
            if (sleepAt == -1) label += "  ·  Şarkı Sonu";
            else if (sleepAt > 0) label += "  ·  " + Math.max(1, (sleepAt - android.os.SystemClock.elapsedRealtime() + 59_999) / 60_000) + " dk";
            c.drawText(Ui.fit(p, label.toUpperCase(java.util.Locale.getDefault()), getWidth() - 4 * (bw + gap) - Ui.dp(6)), 4 * (bw + gap) + Ui.dp(6), h / 2 - (p.ascent() + p.descent()) / 2, p);
            if (playing && !live() && getWindowToken() != null) postInvalidateDelayed(90);
        }
    }

    // ------------------------------------------------------------------ waveform progress

    /**
     * The song as a waveform: the part already played in the cover's colour, the rest faint, a thin line with a
     * dot under it and the times. When the player does not tell the length, the bars dance as an equaliser.
     */
    final class Wave extends View {
        int seed;
        boolean times = true;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Wave(Context c) { super(c); }

        private boolean dragging;
        private float dragAt; // 0..1

        /** Touch or drag along the song to choose where it plays (when the player allows it). */
        @Override public boolean onTouchEvent(android.view.MotionEvent e) {
            if (!canSeek || dur <= 1) return false;
            float at = Math.max(0, Math.min(1, e.getX() / Math.max(1, getWidth())));
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    dragging = true;
                    dragAt = at;
                    invalidate();
                    return true;
                case android.view.MotionEvent.ACTION_MOVE:
                    dragAt = at;
                    invalidate();
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                    dragging = false;
                    pos = dragAt * dur;
                    posAt = android.os.SystemClock.elapsedRealtime(); // shows the new place at once
                    host.send("media", "a", "seek", "v", Math.round(pos * 10) / 10.0);
                    lyrics.invalidate();
                    if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    invalidate();
                    return true;
                case android.view.MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    invalidate();
                    return true;
            }
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            boolean known = dur > 1;
            p.setTextSize(Ui.dp(11));
            p.setTypeface(Ui.regular);
            float textH = times && known ? p.descent() - p.ascent() + Ui.dp(3) : 0;
            float barsH = h - textH - Ui.dp(6);
            int n = Math.max(16, (int) (w / Ui.dp(5.5f)));
            float step = w / n, bw = Math.max(Ui.dp(2), step * 0.55f);
            float played = known ? dragging ? dragAt : (float) (position() / dur) : 0;
            long t = android.os.SystemClock.uptimeMillis();
            boolean viz = live();
            for (int i = 0; i < n; i++) {
                float f;
                if (viz) {
                    // the real music: bass on the left, treble on the right
                    f = 0.06f + 0.94f * level((i + 0.5f) / n);
                } else if (known || !playing) {
                    double a = Math.sin(i * 0.9 + seed * 0.001) * Math.cos(i * 0.31 + seed * 0.0007);
                    double b = Math.sin(i * 0.13 + seed);
                    f = (float) (0.22 + 0.78 * Math.min(1, Math.abs(a) * 0.75 + Math.abs(b) * 0.35));
                    if (!known) f *= 0.5f;
                } else {
                    f = 0.2f + 0.8f * (float) Math.abs(Math.sin(t / (180.0 + (i % 7) * 31) + i * 0.7));
                }
                float bh = Math.max(Ui.dp(3), barsH * f), x = i * step + (step - bw) / 2;
                boolean done = known && (i + 0.5f) / n <= played;
                p.setColor(done || (!known && playing) ? tint : Ui.alpha(tint, viz ? 0.45f : Ui.light ? 0.25f : 0.3f));
                r.set(x, (barsH - bh) / 2, x + bw, (barsH + bh) / 2);
                c.drawRoundRect(r, Ui.corner(bw / 2), Ui.corner(bw / 2), p);
            }
            if (!known) { if (playing && !viz && getWindowToken() != null) postInvalidateDelayed(80); return; }
            // the line and the dot
            float ly = barsH + Ui.dp(3);
            p.setColor(Ui.alpha(tint, 0.22f));
            r.set(0, ly - Ui.dp(1), w, ly + Ui.dp(1));
            c.drawRoundRect(r, Ui.corner(Ui.dp(1)), Ui.corner(Ui.dp(1)), p);
            p.setColor(tint);
            r.set(0, ly - Ui.dp(1), w * played, ly + Ui.dp(1));
            c.drawRoundRect(r, Ui.corner(Ui.dp(1)), Ui.corner(Ui.dp(1)), p);
            c.drawCircle(Math.max(Ui.dp(3), w * played), ly, Ui.dp(dragging ? 6 : 3.5f), p);
            if (dragging) {
                // the time under the finger, in a small bubble over the bars
                String t0 = clock(dragAt * dur);
                p.setTextSize(Ui.dp(12));
                p.setTypeface(Ui.bold);
                float bw2 = p.measureText(t0) + Ui.dp(14), bh2 = Ui.dp(20);
                float bx = Math.max(0, Math.min(w - bw2, w * played - bw2 / 2));
                r.set(bx, 0, bx + bw2, bh2);
                p.setColor(tint);
                c.drawRoundRect(r, Ui.corner(bh2 / 2), Ui.corner(bh2 / 2), p);
                p.setColor(luminance(tint) > 0.6f ? 0xFF101317 : 0xFFFFFFFF);
                p.setTextAlign(Paint.Align.CENTER);
                c.drawText(t0, r.centerX(), r.centerY() - (p.ascent() + p.descent()) / 2, p);
                p.setTypeface(Ui.regular);
                p.setTextSize(Ui.dp(11));
            }
            if (times) {
                p.setColor(muted);
                float y = h - p.descent();
                p.setTextAlign(Paint.Align.LEFT);
                c.drawText(clock(position()), 0, y, p);
                p.setTextAlign(Paint.Align.RIGHT);
                c.drawText(clock(dur), w, y, p);
            }
        }
    }

    // ------------------------------------------------------------------ layout

    /**
     * Places everything by the card's shape. Wide: the cover on the left, as tall as the card. Tall: the cover on
     * top. What does not fit is left out in this order: the volume row, the "now playing" line, the times, the
     * waveform, the shuffle button; texts never overlap the buttons.
     */
    final class Body extends ViewGroup {
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);

        Body(Context c) { super(c); setWillNotDraw(false); }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec), h = MeasureSpec.getSize(hSpec);
            setMeasuredDimension(w, h);
            place(w, h, true);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) { place(r - l, b - t, false); }

        @Override protected void onDraw(Canvas c) {
            // a soft glow of the cover's colour under the play button
            if (play.getVisibility() != VISIBLE || play.getWidth() == 0) return;
            float cx = play.getLeft() + play.getWidth() / 2f, cy = play.getTop() + play.getHeight() / 2f, rad = play.getWidth() * 0.95f;
            glow.setShader(new android.graphics.RadialGradient(cx, cy + play.getHeight() * 0.12f, rad, Ui.alpha(tint, 0.5f), Ui.alpha(tint, 0f), Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy + play.getHeight() * 0.12f, rad, glow);
        }

        private void put(View v, int x, int y, int w, int h, boolean measure) {
            if (v.getParent() != this) return;
            v.setVisibility(VISIBLE);
            w = Math.max(0, w);
            h = Math.max(0, h);
            if (measure) v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
            else v.layout(x, y, x + w, y + h);
        }

        private void hide(View... vs) { for (View v : vs) v.setVisibility(GONE); }

        private void place(int W, int H, boolean measure) {
            int gap = Ui.dp(14);
            float m = Math.min(W, H) / Ui.density; // card size in dp, for text sizes
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, m > 260 ? 24 : m > 160 ? 19 : 15);
            artist.setTextSize(TypedValue.COMPLEX_UNIT_SP, m > 260 ? 15 : 13);
            int titleH = lineHeight(title, 1), artistH = lineHeight(artist, 1);
            int chips = sources.length() > 1 ? sources.length() : 0;
            int headH = Ui.dp(chips > 0 ? 24 : 16), waveH = Ui.dp(m > 200 ? 44 : 38), volH = Ui.dp(40);
            int ctrl = Math.max(Ui.dp(46), Math.min(Ui.dp(70), Math.round(Math.min(W, H) * 0.26f)));

            boolean wide = W >= H * 1.15f;
            int x0 = 0, cw = W, y = 0, avail;
            if (wide) {
                int s = Math.min(H, Math.round(W * 0.4f));
                if (s >= Ui.dp(56)) { cover(0, (H - s) / 2, s, measure); x0 = s + gap; } else hide(art, lyrics);
                cw = W - x0;
                avail = H;
            } else {
                // tall: the cover takes what the rest leaves (at least the texts and the buttons)
                int need = titleH + artistH + Ui.dp(4) + ctrl + Ui.dp(8);
                int s = Math.min(W, H - need - gap - waveH - Ui.dp(6));
                if (s < Ui.dp(64)) s = Math.min(W, H - need - gap);
                if (s >= Ui.dp(64)) { cover((W - s) / 2, 0, s, measure); y = s + gap; } else hide(art, lyrics);
                avail = H - y;
            }
            title.setGravity(wide ? Gravity.LEFT : Gravity.CENTER_HORIZONTAL);
            artist.setGravity(wide ? Gravity.LEFT : Gravity.CENTER_HORIZONTAL);

            int texts = titleH + Ui.dp(4) + artistH;
            if (wide && avail < texts + ctrl + Ui.dp(10)) {
                // very short: the texts and the three main buttons side by side
                hide(header, wave, shuffle, repeat, mute, volume, sleep, picker);
                int b = Math.min(ctrl, avail), bw = Math.min(b * 3, cw / 2);
                b = bw / 3;
                put(title, x0, (H - texts) / 2, cw - bw - Ui.dp(6), titleH, measure);
                put(artist, x0, (H - texts) / 2 + titleH + Ui.dp(4), cw - bw - Ui.dp(6), artistH, measure);
                int bx = W - bw, by = (H - b) / 2;
                put(prev, bx, by, b, b, measure);
                put(play, bx + b, by, b, b, measure);
                put(next, bx + 2 * b, by, b, b, measure);
                return;
            }
            // what fits, in order of importance
            int left = avail - texts - ctrl - Ui.dp(8);
            boolean showWave = left >= waveH + Ui.dp(6);
            if (showWave) left -= waveH + Ui.dp(6);
            boolean showHead = left >= headH + Ui.dp(8);
            if (showHead) left -= headH + Ui.dp(8);
            boolean showVol = showVolume && left >= volH;
            if (showVol) left -= volH;
            wave.times = true;
            // spread what is left over evenly between the blocks
            int blocks = 2 + (showWave ? 1 : 0) + (showHead ? 1 : 0) + (showVol ? 1 : 0);
            int extra = Math.max(0, left) / blocks;
            int cy = y;
            if (wide) cy += extra / 2;
            if (showHead) {
                // the players open now, as small round chips at the end of the row (only when there are several)
                int chip = Ui.dp(22), pw = chips > 0 ? Math.min(cw / 2, chips * (chip + Ui.dp(6))) : 0;
                int hw = Math.min(cw - pw, Ui.dp(chips > 0 ? 300 : 220));
                put(header, wide || chips > 0 ? x0 : (W - hw) / 2, cy, hw, headH, measure);
                if (chips > 0) put(picker, x0 + cw - pw, cy, pw, headH, measure); else hide(picker);
                cy += headH + Ui.dp(8);
            } else hide(header, picker);
            put(title, x0, cy, cw, titleH, measure);
            put(artist, x0, cy + titleH + Ui.dp(4), cw, artistH, measure);
            cy += texts + extra;
            if (showWave) {
                put(wave, x0, cy + Ui.dp(6), cw, waveH, measure);
                cy += waveH + Ui.dp(6) + extra;
            } else hide(wave);
            buttons(x0, cy + Ui.dp(4), cw, ctrl, measure);
            cy += ctrl + Ui.dp(4) + extra;
            if (showVol) volumeRow(x0, Math.min(cy, H - volH), cw, measure);
            else hide(mute, volume, sleep);
        }

        /** [shuffle]  prev  ( PLAY )  next  [repeat]: the play button big and round, the others smaller, mirrored. */
        private void buttons(int x, int y, int w, int size, boolean measure) {
            int big = size, small = Math.round(size * 0.82f), sp = Ui.dp(12);
            boolean side = w >= big + small * 4 + sp * 4;
            boolean loop = side && showLoop && (shuffleOn != null || repeatMode != null);
            int total = big + small * 2 + sp * 2;
            int left = x + (w - total) / 2;
            put(prev, left, y + (big - small) / 2, small, small, measure);
            put(play, left + small + sp, y, big, big, measure);
            put(next, left + small + big + sp * 2, y + (big - small) / 2, small, small, measure);
            if (loop) {
                int off = Math.max(0, (left - x - small) / 2 - Ui.dp(4));
                put(shuffle, x + off, y + (big - small) / 2, small, small, measure);
                put(repeat, x + w - off - small, y + (big - small) / 2, small, small, measure);
            } else hide(shuffle, repeat);
        }

        private void volumeRow(int x, int y, int w, boolean measure) {
            int b = Ui.dp(40);
            put(mute, x, y, b, b, measure);
            int sw = showSleep ? b : 0;
            put(volume, x + b, y, w - b - sw, b, measure);
            if (showSleep) put(sleep, x + w - b, y, b, b, measure); else hide(sleep);
        }

        /** The cover, or the lyrics in its place. */
        private void cover(int x, int y, int s, boolean measure) {
            boolean words = lyricsOn && lineMs.length > 0 && lyricsKey.equals(songKey);
            if (words) { hide(art); put(lyrics, x, y, s, s, measure); }
            else { hide(lyrics); put(art, x, y, s, s, measure); }
        }

        private int lineHeight(TextView t, int lines) {
            Paint.FontMetricsInt f = t.getPaint().getFontMetricsInt();
            return (f.descent - f.ascent) * lines + Ui.dp(2);
        }
    }

    // ------------------------------------------------------------------ lyrics

    /**
     * The song's words in time: the line sung now big and bright, the one before and the ones after faint. A new line
     * slides up in a third of a second. It redraws only at the next line's time (and while sliding), and only while shown.
     */
    final class Lyrics extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int shown = -1;
        private long slideAt;

        Lyrics(Context c) { super(c); }

        private int lineAt(long ms) {
            int i = -1;
            for (int k = 0; k < lineMs.length && lineMs[k] <= ms; k++) i = k;
            return i;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || lineMs.length == 0) return;
            long now = Math.round(position() * 1000) + 250; // a quarter second early: the eye leads the voice
            int cur = lineAt(now);
            long t = android.os.SystemClock.uptimeMillis();
            if (cur != shown) { slideAt = shown < 0 ? 0 : t; shown = cur; }
            float k = slideAt == 0 ? 1 : Math.min(1, (t - slideAt) / 320f);
            float ease = k * k * (3 - 2 * k);
            float big = Math.max(Ui.dp(15), Math.min(Ui.dp(26), w * 0.085f)), small = big * 0.72f;
            float step = big * 1.9f, mid = h / 2 + (1 - ease) * step;
            p.setTextAlign(Paint.Align.CENTER);
            for (int d = -2; d <= 3; d++) {
                int i = cur + d;
                if (i < 0 || i >= lineText.length) continue;
                String text = lineText[i].length() == 0 ? "♪" : lineText[i];
                boolean now0 = d == 0;
                p.setTypeface(now0 ? Ui.bold : Ui.regular);
                p.setTextSize(now0 ? big : small);
                float y = mid + d * step;
                if (y < -step || y > h + step) continue;
                float fade = now0 ? 1 : Math.max(0, 0.55f - 0.15f * Math.abs(d));
                p.setColor(now0 ? ink : Ui.alpha(muted, fade));
                float room = w - Ui.dp(8);
                if (now0 && p.measureText(text) > room) {
                    // the line sung now is never cut: smaller, then on two lines split at a space
                    p.setTextSize(big * 0.84f);
                    if (p.measureText(text) > room) {
                        // the space closest to the middle
                        int cut = -1, half = text.length() / 2;
                        for (int q = 0; q < text.length(); q++)
                            if (text.charAt(q) == ' ' && (cut < 0 || Math.abs(q - half) < Math.abs(cut - half))) cut = q;
                        if (cut > 0) {
                            p.setTextSize(big * 0.76f);
                            float lh = p.getTextSize() * 1.15f, base = y - (p.ascent() + p.descent()) / 2;
                            c.drawText(Ui.fit(p, text.substring(0, cut), room), w / 2, base - lh / 2, p);
                            c.drawText(Ui.fit(p, text.substring(cut + 1), room), w / 2, base + lh / 2, p);
                            continue;
                        }
                    }
                }
                c.drawText(Ui.fit(p, text, room), w / 2, y - (p.ascent() + p.descent()) / 2, p);
            }
            if (getWindowToken() == null) return;
            if (k < 1) postInvalidateDelayed(30);
            else if (playing && cur + 1 < lineMs.length) postInvalidateDelayed(Math.max(30, lineMs[cur + 1] - now + 20));
        }
    }

    // ------------------------------------------------------------------ the player to control

    /** One round chip per open player (its first letter), the chosen one in the cover's colour. Tap: control it. */
    final class Picker extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Picker(Context c) { super(c); }

        @Override public boolean onTouchEvent(android.view.MotionEvent e) {
            if (e.getActionMasked() != android.view.MotionEvent.ACTION_DOWN) return true;
            int n = sources.length();
            if (n == 0) return false;
            float chip = getHeight() * 0.92f, gap = Ui.dp(6), start = getWidth() - n * (chip + gap) + gap;
            int i = (int) ((e.getX() - start) / (chip + gap));
            if (i < 0 || i >= n) return true;
            String id = sources.optJSONObject(i).optString("id");
            // the chosen one again: back to automatic
            host.send("media", "a", "source", "id", id.equals(source) ? "" : id);
            if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            int n = sources.length();
            float h = getHeight(), chip = h * 0.92f, gap = Ui.dp(6), x = getWidth() - n * (chip + gap) + gap;
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Ui.bold);
            p.setTextSize(chip * 0.5f);
            for (int i = 0; i < n; i++) {
                JSONObject o = sources.optJSONObject(i);
                String name = o == null ? "?" : o.optString("name", "?");
                boolean on = o != null && o.optString("id").equals(source);
                float cx = x + i * (chip + gap) + chip / 2, cy = h / 2;
                p.setColor(on ? tint : Ui.alpha(ink, 0.12f));
                c.drawCircle(cx, cy, chip / 2, p);
                p.setColor(on ? (luminance(tint) > 0.6f ? 0xFF101317 : 0xFFFFFFFF) : muted);
                String letter = name.length() == 0 ? "?" : name.substring(0, 1).toUpperCase(java.util.Locale.getDefault());
                c.drawText(letter, cx, cy - (p.ascent() + p.descent()) / 2, p);
            }
        }
    }

    // ------------------------------------------------------------------ colours from the cover

    /** The cover's strongest colour (bright enough and saturated), for the play button. */
    static int vivid(Bitmap b, int fallback) {
        Bitmap small = Bitmap.createScaledBitmap(b, 16, 16, true);
        float best = -1;
        int pick = fallback;
        float[] hsv = new float[3];
        for (int y = 0; y < 16; y++)
            for (int x = 0; x < 16; x++) {
                int c = small.getPixel(x, y);
                Color.colorToHSV(c, hsv);
                if (hsv[2] < 0.35f) continue;
                float score = hsv[1] * (0.6f + 0.4f * hsv[2]);
                if (score > best) { best = score; pick = c; }
            }
        if (small != b) small.recycle();
        if (best < 0.18f) return fallback; // a grey cover: keep the accent
        Color.colorToHSV(pick, hsv);
        hsv[1] = Math.min(1f, Math.max(0.45f, hsv[1]));
        hsv[2] = Math.max(0.75f, hsv[2]);
        return Color.HSVToColor(hsv);
    }

    static float luminance(int c) {
        return (0.299f * ((c >> 16) & 0xFF) + 0.587f * ((c >> 8) & 0xFF) + 0.114f * (c & 0xFF)) / 255f;
    }

    // ------------------------------------------------------------------ cover

    /** The cover with rounded corners (or round), a soft shadow; a note when there is none. */
    static final class Art extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint icon = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Matrix mx = new Matrix();
        private Bitmap bitmap;
        private BitmapShader shader;
        float radiusDp = 14; // -1 = round

        Art(Context c) { super(c); icon.setColor(Ui.MUTED); }

        void set(Bitmap b) {
            bitmap = b;
            shader = b == null ? null : new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float rad = radiusDp < 0 ? Math.min(w, h) / 2 : Ui.dp(radiusDp);
            r.set(0, 0, w, h);
            if (shader == null) {
                shade.setColor(Ui.track(Ui.hue()));
                c.drawRoundRect(r, Ui.corner(rad), Ui.corner(rad), shade);
                icon.setColor(Ui.MUTED);
                Icons.draw(c, "music_note-fill", w / 2, h / 2, Math.min(w, h) * 0.42f, icon);
                return;
            }
            float scale = Math.max(w / bitmap.getWidth(), h / bitmap.getHeight());
            mx.setScale(scale, scale);
            mx.postTranslate((w - bitmap.getWidth() * scale) / 2, (h - bitmap.getHeight() * scale) / 2);
            shader.setLocalMatrix(mx);
            p.setShader(shader);
            c.drawRoundRect(r, Ui.corner(rad), Ui.corner(rad), p);
        }
    }

    // ------------------------------------------------------------------ background from the cover

    /**
     * The cover shrunk to a few pixels and stretched back over the card: a smooth blur that costs nothing on old
     * tablets, darkened from top to bottom so the text stays readable.
     */
    static final class Backdrop extends Drawable {
        private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        private final Paint dark = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint plain = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Matrix matrix = new Matrix();
        private final float radiusDp;
        private Bitmap tiny;
        private BitmapShader shader;

        Backdrop(float radiusDp) {
            this.radiusDp = radiusDp;
            plain.setColor(Ui.PANEL);
        }

        private int tint = Ui.hue();

        void set(Bitmap cover, int tint) {
            this.tint = tint;
            tiny = cover == null ? null : Bitmap.createScaledBitmap(cover, 6, 6, true);
            shader = tiny == null ? null : new BitmapShader(tiny, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            invalidateSelf();
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            r.set(b);
            float rad = Ui.dp(radiusDp);
            if (tiny == null) { c.drawRoundRect(r, Ui.corner(rad), Ui.corner(rad), plain); return; }
            // the middle 4 × 4 pixels of the tiny cover stretched over the card, smoothed by bitmap filtering
            // (a shader, not a clip: clipping to a path is not supported on Android 4.1–4.2 with the GPU)
            float sx = b.width() / 4f, sy = b.height() / 4f;
            matrix.setScale(sx, sy);
            matrix.postTranslate(b.left - sx, b.top - sy);
            shader.setLocalMatrix(matrix);
            p.setShader(shader);
            c.drawRoundRect(r, Ui.corner(rad), Ui.corner(rad), p);
            // darkened towards the bottom with the cover's own colour (not a grey), so the texts stay readable
            int deep = Ui.mix(0xFF000000, tint, 0.18f);
            dark.setShader(new LinearGradient(0, b.top, 0, b.bottom, Ui.alpha(deep, 0.45f), Ui.alpha(deep, 0.86f), Shader.TileMode.CLAMP));
            c.drawRoundRect(r, Ui.corner(rad), Ui.corner(rad), dark);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
