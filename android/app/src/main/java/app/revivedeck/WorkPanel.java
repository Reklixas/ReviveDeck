package app.revivedeck;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.Base64;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Çalışma Modu's panel: slides up over the page when a program with a shortcut pack comes to the front on the PC.
 * On top the program's icon and name and a close button (a tap: closed while this program stays in front; a hold:
 * "never for this program"); under it the pack's keys as shortcut tiles in an even grid.
 */
final class WorkPanel extends ViewGroup {
    interface Actions {
        void close(boolean never);
    }

    private final Widgets.Host host;
    private final Actions actions;
    private final Head head;
    private final ScrollView scroll;
    private final Ui.TileGrid grid;
    String app = "";
    private String error = "";
    private long errorUntil;
    private final android.graphics.drawable.Drawable card;

    WorkPanel(Context c, Widgets.Host host, Actions actions) {
        super(c);
        this.host = host;
        this.actions = actions;
        // opaque (the page under it never shows through a glass card) and a shade off the tiles, so they stand out
        card = Ui.widgetCard(Ui.light ? Ui.mix(Ui.BG | 0xFF000000, 0xFF000000, 0.03f) : Ui.BG | 0xFF000000, 24);
        setBackgroundDrawable(card);
        head = new Head(c);
        addView(head);
        scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        grid = new Ui.TileGrid(c);
        grid.minTileDp = 96;
        grid.gapDp = 10;
        scroll.addView(grid);
        addView(scroll);
        setClickable(true); // touches on the panel stay on the panel
    }

    /** The PC's message: this program's pack. */
    void set(JSONObject m) {
        app = m.optString("app");
        head.name = m.optString("name");
        head.icon = null;
        String icon = m.isNull("icon") ? "" : m.optString("icon");
        if (icon.length() > 0) {
            try {
                byte[] b = Base64.decode(icon, Base64.DEFAULT);
                head.icon = BitmapFactory.decodeByteArray(b, 0, b.length);
            } catch (Exception ignored) { }
        }
        error = "";
        grid.removeAllViews();
        JSONArray keys = m.optJSONArray("keys");
        for (int i = 0; keys != null && i < keys.length(); i++) {
            JSONObject k = keys.optJSONObject(i);
            if (k == null) continue;
            Ui.Tile t = new Ui.Tile(getContext());
            t.label = k.optString("n");
            t.color = Widgets.shortcutColor("");
            t.glossy = true;
            t.radiusDp = 14;
            String glyph = k.optString("i");
            if (Icons.has(glyph)) t.iconName = glyph;
            else t.letter = t.label.length() > 0 ? t.label.substring(0, 1) : "?";
            final int index = i;
            t.onPress(new Ui.Press() {
                @Override public void onPress(Ui.Tile tile) { host.track(tile, host.send("work", "a", "key", "app", app, "i", index)); }
            });
            grid.addView(t);
        }
        head.invalidate();
        requestLayout();
    }

    /** "Photoshop önde değil" and the like, for a few seconds under the name. */
    void error(String text) {
        error = text;
        errorUntil = SystemClock.uptimeMillis() + 4000;
        head.invalidate();
        head.postInvalidateDelayed(4100);
    }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec), max = MeasureSpec.getSize(hSpec);
        int pad = Ui.dp(16), headH = Ui.dp(56);
        head.measure(MeasureSpec.makeMeasureSpec(w - pad * 2, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(headH, MeasureSpec.EXACTLY));
        grid.measure(MeasureSpec.makeMeasureSpec(w - pad * 2, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int body = Math.min(grid.getMeasuredHeight(), max - headH - pad * 2);
        scroll.measure(MeasureSpec.makeMeasureSpec(w - pad * 2, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Math.max(0, body), MeasureSpec.EXACTLY));
        setMeasuredDimension(w, headH + body + pad * 2);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int pad = Ui.dp(16);
        head.layout(pad, pad / 2, pad + head.getMeasuredWidth(), pad / 2 + head.getMeasuredHeight());
        int y = pad / 2 + head.getMeasuredHeight() + pad / 2;
        scroll.layout(pad, y, pad + scroll.getMeasuredWidth(), y + scroll.getMeasuredHeight());
    }

    /** The top bar's switch: a small round button with a briefcase, lit while the mode is on. */
    static final class Switch extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean on;

        Switch(Context c) { super(c); }

        private static final String LABEL = "Çalışma Modu";

        /** A pill: the icon and "Çalışma Modu" beside it, as wide as the label needs. */
        @Override protected void onMeasure(int ws, int hs) {
            int h = View.MeasureSpec.getSize(hs);
            p.setTypeface(Ui.bold);
            p.setTextSize(h * 0.42f);
            // the space after the label matches the space before the icon's visible edge (about 0.3 × the height)
            setMeasuredDimension(Math.round(h * 0.95f + p.measureText(LABEL) + h * 0.30f), h);
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = h / 2;
            int accent = Ui.hue();
            p.setColor(on ? Ui.alpha(accent, 0.22f) : Ui.alpha(Ui.TEXT, 0.08f));
            c.drawRoundRect(new android.graphics.RectF(0, 0, w, h), r, r, p);
            int fg = on ? (Ui.light ? Ui.deep(accent) : accent) : Ui.MUTED;
            p.setColor(fg);
            if (Icons.has("work")) Icons.draw(c, "work", r * 1.05f, r, r * 1.1f, p);
            p.setTypeface(Ui.bold);
            p.setTextSize(h * 0.42f);
            p.setTextAlign(Paint.Align.LEFT);
            c.drawText(LABEL, h * 0.95f, r - (p.ascent() + p.descent()) / 2, p);
        }
    }

    private final class Head extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF(), x = new RectF();
        private final android.graphics.Rect src = new android.graphics.Rect();
        String name = "";
        Bitmap icon;
        private final Runnable hold = new Runnable() {
            @Override public void run() { held = true; if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); actions.close(true); }
        };
        private boolean held;

        Head(Context c) { super(c); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            boolean onX = x.contains(e.getX(), e.getY());
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (!onX) return true;
                    held = false;
                    postDelayed(hold, 600);
                    return true;
                case MotionEvent.ACTION_UP:
                    removeCallbacks(hold);
                    if (onX && !held) actions.close(false);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(hold);
                    return true;
            }
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), s = Ui.dp(32), cy = h / 2;
            float tx = 0;
            if (icon != null) {
                src.set(0, 0, icon.getWidth(), icon.getHeight());
                r.set(0, cy - s / 2, s, cy + s / 2);
                c.drawBitmap(icon, src, r, null);
                tx = s + Ui.dp(12);
            } else if (Icons.has("work")) {
                p.setColor(Ui.hue());
                Icons.draw(c, "work", s / 2, cy, s * 0.8f, p);
                tx = s + Ui.dp(12);
            }
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(18));
            p.setColor(Ui.TEXT);
            boolean err = error.length() > 0 && SystemClock.uptimeMillis() < errorUntil;
            c.drawText(name, tx, err ? cy - Ui.dp(3) : cy - (p.ascent() + p.descent()) / 2, p);
            if (err) {
                p.setTypeface(Ui.regular);
                p.setTextSize(Ui.dp(12.5f));
                p.setColor(Ui.DANGER);
                c.drawText(Ui.fit(p, error, w - tx - Ui.dp(56)), tx, cy + Ui.dp(15), p);
            }
            // the close button: a soft round button with an ×
            float b = Ui.dp(36);
            x.set(w - b, cy - b / 2, w, cy + b / 2);
            p.setColor(Ui.alpha(Ui.TEXT, 0.10f));
            c.drawCircle(x.centerX(), x.centerY(), b / 2, p);
            p.setColor(Ui.TEXT);
            p.setStrokeWidth(Ui.dp(2));
            p.setStrokeCap(Paint.Cap.ROUND);
            float d = Ui.dp(6.5f);
            c.drawLine(x.centerX() - d, x.centerY() - d, x.centerX() + d, x.centerY() + d, p);
            c.drawLine(x.centerX() + d, x.centerY() - d, x.centerX() - d, x.centerY() + d, p);
        }
    }
}
