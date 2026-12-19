package app.revivedeck;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Power buttons as bright coloured tiles, each with its icon at the top left and its name at the bottom left.
 * The user picks which buttons the card shows. Sleep, restart and shutdown need the finger held for a second (a
 * light sweeps across the tile meanwhile), so a stray touch never turns the PC off. Airplane mode switches every
 * radio of the PC (Wi-Fi, Bluetooth) off or back on, and its tile shows the state.
 */
final class PowerWidget extends Widgets.Widget {
    private static final String[] ACTIONS = {"lock", "monitors", "sleep", "airplane", "restart", "shutdown"};
    private static final String[] NAMES = {"Kilitle", "Ekranı Kapat", "Uyku", "Uçak Modu", "Yeniden Başlat", "Kapat"};
    private static final String[] ICONS = {"lock", "desktop_access_disabled", "bedtime", "flight", "restart_alt", "power_settings_new"};
    private static final int[] COLORS = {0xFFB05CE6, 0xFF1DC9A4, 0xFF2F8BF5, 0xFFF5B000, 0xFFF06FC8, 0xFFF25C6E};

    /** Airplane mode as the PC last reported it (shared by every power card). */
    static boolean airplane;

    private final List<Integer> shown = new ArrayList<>();
    private final Board board;

    PowerWidget(Widgets.Host h, JSONObject s) {
        super(h, s);
        boolean safe = "safe".equals(opt("buttons"));
        for (int i = 0; i < ACTIONS.length; i++) {
            boolean risky = i == 2 || i >= 4;
            String v = opt("b_" + ACTIONS[i]);
            boolean on = v.length() > 0 ? "1".equals(v) : !(safe && risky);
            if (on) shown.add(i);
        }
        if (shown.isEmpty()) shown.add(0);
        board = new Board();
        addView(board, fill());
    }

    @Override void update(String type, JSONObject m) {
        if ("airplane".equals(type)) { airplane = m.optBoolean("on"); board.invalidate(); }
    }

    private final class Board extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF[] rects;
        private final RectF r = new RectF();
        private int down = -1;
        private long downAt;
        private boolean fired;
        private final Runnable hold = new Runnable() {
            @Override public void run() {
                if (down < 0 || fired) return;
                fired = true;
                if (Ui.haptics) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                fire(shown.get(down));
                invalidate();
            }
        };

        Board() {
            super(PowerWidget.this.getContext());
            rects = new RectF[shown.size()];
            for (int i = 0; i < rects.length; i++) rects[i] = new RectF();
        }

        private boolean risky(int action) { return action == 2 || action >= 4; }

        private void fire(int action) {
            // turning airplane mode on cuts the PC's Wi-Fi, and with it this tablet's link: ask first
            if (action == 3 && !airplane) {
                new android.app.AlertDialog.Builder(getContext(), android.app.AlertDialog.THEME_HOLO_DARK)
                        .setTitle("Uçak Modu")
                        .setMessage("Uçak Modunu açtığınızda bilgisayarın Wi-Fi bağlantısı kesilir ve Revive Deck bağlantısı kopar. Yine de devam etmek istiyor musunuz?")
                        .setPositiveButton("Devam Et", new android.content.DialogInterface.OnClickListener() {
                            @Override public void onClick(android.content.DialogInterface d, int w) { send(3); }
                        })
                        .setNegativeButton("Vazgeç", null)
                        .show();
                return;
            }
            send(action);
        }

        private void send(int action) {
            if (action == 3) airplane = !airplane; // shown at once; the PC's report follows
            host.send("power", "a", ACTIONS[action]);
            invalidate();
        }

        /** Rows and columns that make the tiles closest to the wide shape of the reference (about 1.5 : 1). */
        private void layout(float w, float h) {
            int n = rects.length, bestCols = 1;
            float gap = Ui.dp(10), best = Float.MAX_VALUE;
            for (int cols = 1; cols <= n; cols++) {
                int rows = (n + cols - 1) / cols;
                float tw = (w - gap * (cols - 1)) / cols, th = (h - gap * (rows - 1)) / rows;
                if (tw <= 0 || th <= 0) continue;
                float score = Math.abs((float) Math.log((tw / th) / 1.5f)) + (rows * cols - n) * 0.15f;
                if (score < best) { best = score; bestCols = cols; }
            }
            int cols = bestCols, rows = (n + cols - 1) / cols;
            float tw = (w - gap * (cols - 1)) / cols, th = (h - gap * (rows - 1)) / rows;
            for (int i = 0; i < n; i++) {
                int row = i / cols, col = i % cols;
                // a short last row is centred
                int inRow = row == rows - 1 ? n - cols * (rows - 1) : cols;
                float x0 = (w - (inRow * tw + (inRow - 1) * gap)) / 2f;
                rects[i].set(x0 + col * (tw + gap), row * (th + gap), x0 + col * (tw + gap) + tw, row * (th + gap) + th);
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down = -1;
                    for (int i = 0; i < rects.length; i++) if (rects[i].contains(e.getX(), e.getY())) down = i;
                    if (down < 0) return true;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    if (Ui.haptics) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    fired = false;
                    downAt = SystemClock.uptimeMillis();
                    int action = shown.get(down);
                    if (risky(action)) postDelayed(hold, 1000);
                    else { fired = true; fire(action); }
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(hold);
                    down = -1;
                    invalidate();
                    return true;
            }
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0) return;
            layout(w, h);
            long now = SystemClock.uptimeMillis();
            // one text size for every tile (they are all the same size): the largest at which every name fits
            RectF t0 = rects[0];
            float pad0 = Math.max(Ui.dp(10), Math.min(Ui.dp(16), Math.min(t0.width(), t0.height()) * 0.14f));
            p.setTypeface(Ui.bold);
            float labelSize = Math.max(Ui.dp(12), Math.min(Ui.dp(17), t0.height() * 0.17f));
            for (int a : shown) {
                p.setTextSize(labelSize);
                while (p.measureText(NAMES[a]) > t0.width() - 2 * pad0 && labelSize > Ui.dp(10.5f)) { labelSize *= 0.94f; p.setTextSize(labelSize); }
            }
            for (int i = 0; i < rects.length; i++) {
                int a = shown.get(i);
                RectF b = rects[i];
                boolean pressed = i == down;
                r.set(b);
                if (pressed) r.inset(b.width() * 0.025f, b.height() * 0.025f);
                float rad = Ui.corner(Math.min(Ui.dp(22), Math.min(r.width(), r.height()) * 0.24f));
                int col = COLORS[a];
                boolean dim = a == 3 && !airplane;
                if (dim) col = Ui.mix(col, Ui.light ? 0xFFB8BEC8 : 0xFF3A4150, 0.55f);
                p.setColor(0xFFFFFFFF);
                p.setShader(new LinearGradient(r.left, r.top, r.left, r.bottom, Ui.mix(col, 0xFFFFFFFF, 0.10f), Ui.mix(col, 0xFF000000, 0.10f), Shader.TileMode.CLAMP));
                c.drawRoundRect(r, rad, rad, p);
                p.setShader(null);
                // hold progress: a light sweeping across from the left
                if (pressed && risky(a) && !fired) {
                    float f = Math.min(1f, (now - downAt) / 1000f);
                    c.save();
                    c.clipRect(r.left, r.top, r.left + r.width() * f, r.bottom);
                    p.setColor(0x40FFFFFF);
                    c.drawRoundRect(r, rad, rad, p);
                    c.restore();
                    postInvalidateDelayed(16);
                }
                float pad = Math.max(Ui.dp(10), Math.min(Ui.dp(16), Math.min(r.width(), r.height()) * 0.14f));
                float is = Math.max(Ui.dp(18), Math.min(Ui.dp(30), r.height() * 0.26f));
                p.setColor(0xFFFFFFFF);
                Icons.draw(c, ICONS[a], r.left + pad + is / 2f, r.top + pad + is / 2f, is, p);
                // airplane: a small on/off pill at the top right
                if (a == 3) {
                    p.setTypeface(Ui.bold);
                    p.setTextSize(Math.max(Ui.dp(9.5f), Math.min(Ui.dp(12), r.height() * 0.11f)));
                    String st = airplane ? "Açık" : "Kapalı";
                    float pw = p.measureText(st) + Ui.dp(14), ph = p.getTextSize() + Ui.dp(8);
                    RectF pill = new RectF(r.right - pad - pw, r.top + pad, r.right - pad, r.top + pad + ph);
                    p.setColor(airplane ? 0x40FFFFFF : 0x26000000);
                    c.drawRoundRect(pill, ph / 2f, ph / 2f, p);
                    p.setColor(0xFFFFFFFF);
                    p.setTextAlign(Paint.Align.CENTER);
                    c.drawText(st, pill.centerX(), pill.centerY() + p.getTextSize() * 0.35f, p);
                }
                p.setTextAlign(Paint.Align.LEFT);
                p.setTypeface(Ui.bold);
                p.setTextSize(labelSize);
                p.setColor(0xFFFFFFFF);
                String name = Ui.fit(p, NAMES[a], r.width() - 2 * pad);
                c.drawText(name, r.left + pad, r.bottom - pad - p.descent(), p);
            }
        }
    }
}
