package app.revivedeck;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A Turkish Q keyboard for the PC. Letters and signs are sent as text (Windows types them whatever the PC's own
 * keyboard layout is); Esc, Tab, Enter, Sil, the arrows and anything with Ctrl, Alt or Win are sent as key combos.
 * Shift, Ctrl, Alt and Win hold for the next key (Caps keeps capitals); a modifier tapped
 * twice with no key between is sent alone (Win: the Start menu). Keys act on touch-down and repeat while held.
 */
final class KeyboardWidget extends Widgets.Widget {
    KeyboardWidget(Widgets.Host h, JSONObject s) {
        super(h, s);
        setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(8), Ui.dp(8));
        Keys k = new Keys(h);
        k.userInk = opt("fg").length() > 0 ? ink : 0; // the widget's Yazı rengi, used where it reads on the keys
        addView(k, fill());
    }

    /** One key: what it shows (and with Shift), what it sends, and its width in key units. */
    private static final class Key {
        final String label, shifted, action;
        final float units;
        final RectF r = new RectF();

        Key(String label, String shifted, String action, float units) {
            this.label = label;
            this.shifted = shifted;
            this.action = action;
            this.units = units;
        }
    }

    // action: "c:x" types x (its Shift form with Shift), "k:name" presses a key, "m:name" is a modifier
    private static Key ch(String c, String shifted) { return new Key(c, shifted, "c:", 1); }
    private static Key letter(String c) { return new Key(c, c.toUpperCase(TR), "c:", 1); }
    private static Key key(String label, String name, float units) { return new Key(label, label, "k:" + name, units); }
    private static Key mod(String label, String name, float units) { return new Key(label, label, "m:" + name, units); }

    private static final Locale TR = new Locale("tr", "TR");

    private static Key[][] turkishQ() {
        List<Key[]> rows = new ArrayList<>();
        rows.add(new Key[] {key("Esc", "esc", 1), ch("1", "!"), ch("2", "'"), ch("3", "^"), ch("4", "+"), ch("5", "%"),
                ch("6", "&"), ch("7", "/"), ch("8", "("), ch("9", ")"), ch("0", "="), ch("*", "?"), ch("-", "_"), key("Sil", "backspace", 2)});
        rows.add(new Key[] {key("Tab", "tab", 1.5f), letter("q"), letter("w"), letter("e"), letter("r"), letter("t"), letter("y"),
                letter("u"), letter("ı"), letter("o"), letter("p"), letter("ğ"), letter("ü"), key("Del", "delete", 1.5f)});
        rows.add(new Key[] {mod("Caps", "caps", 1.75f), letter("a"), letter("s"), letter("d"), letter("f"), letter("g"), letter("h"),
                letter("j"), letter("k"), letter("l"), letter("ş"), letter("i"), ch(",", ";"), key("Enter", "enter", 1.25f)});
        rows.add(new Key[] {mod("Shift", "shift", 1.25f), ch("<", ">"), letter("z"), letter("x"), letter("c"), letter("v"), letter("b"),
                letter("n"), letter("m"), letter("ö"), letter("ç"), ch(".", ":"), mod("Shift", "shift", 2.75f)});
        rows.add(new Key[] {mod("Ctrl", "ctrl", 1.5f), mod("Win", "win", 1.25f), mod("Alt", "alt", 1.25f), new Key(" ", " ", "c:", 6),
                key("←", "left", 1.25f), key("↑", "up", 1.25f), key("↓", "down", 1.25f), key("→", "right", 1.25f)});
        return rows.toArray(new Key[0][]);
    }

    private static final class Keys extends View {
        private final Widgets.Host host;
        int userInk;
        private final Key[][] rows = turkishQ();
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean shift, caps, ctrl, alt, win;
        /** A modifier was just tapped and no key has used it yet: tapped again, it is sent alone. */
        private String armed;
        private Key down;
        private int downPointer = -1;
        private final Runnable repeat = new Runnable() {
            @Override public void run() {
                if (down == null) return;
                fire(down, true);
                postDelayed(this, 55);
            }
        };

        Keys(Widgets.Host host) {
            super(host.ctx());
            this.host = host;
            text.setTextAlign(Paint.Align.CENTER);
            text.setTypeface(Ui.bold);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            float gap = Math.max(Ui.dp(3), Math.min(w, h) * 0.012f);
            float rowH = (h - gap * (rows.length - 1)) / rows.length;
            for (int i = 0; i < rows.length; i++) {
                float units = 0;
                for (Key k : rows[i]) units += k.units;
                float unitW = (w - gap * (rows[i].length - 1)) / units;
                float x = 0, y = i * (rowH + gap);
                for (Key k : rows[i]) {
                    k.r.set(x, y, x + unitW * k.units, y + rowH);
                    x += unitW * k.units + gap;
                }
            }
        }

        private Key at(float x, float y) {
            for (Key[] row : rows) for (Key k : row) if (k.r.contains(x, y)) return k;
            return null;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                int i = e.getActionIndex();
                Key k = at(e.getX(i), e.getY(i));
                if (k == null) return true;
                removeCallbacks(repeat);
                down = k;
                downPointer = e.getPointerId(i);
                if (Ui.haptics) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                fire(k, false);
                if (!k.action.startsWith("m:")) postDelayed(repeat, 420);
                invalidate();
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL
                    || (a == MotionEvent.ACTION_POINTER_UP && e.getPointerId(e.getActionIndex()) == downPointer)) {
                removeCallbacks(repeat);
                down = null;
                downPointer = -1;
                invalidate();
            }
            return true;
        }

        private String mods() {
            StringBuilder b = new StringBuilder();
            if (ctrl) b.append("ctrl+");
            if (alt) b.append("alt+");
            if (win) b.append("win+");
            return b.toString();
        }

        private void fire(Key k, boolean repeated) {
            if (k.action.startsWith("m:")) {
                String m = k.action.substring(2);
                if (m.equals("caps")) { caps = !caps; shift = false; }
                else if (m.equals(armed)) {
                    // the same modifier twice in a row: send it alone and let go
                    host.send("kb", "k", m);
                    clearMods();
                } else {
                    if (m.equals("shift")) shift = !shift;
                    else if (m.equals("ctrl")) ctrl = !ctrl;
                    else if (m.equals("alt")) alt = !alt;
                    else if (m.equals("win")) win = !win;
                    armed = m;
                }
                invalidate();
                return;
            }
            armed = null;
            boolean upper = shift ^ caps;
            if (k.action.startsWith("k:")) {
                String name = k.action.substring(2);
                host.send("kb", "k", mods() + (shift && !"enter".equals(name) ? "shift+" : "") + name);
            } else {
                String c = upper ? k.shifted : k.label;
                if (ctrl || alt || win) {
                    // a combo uses the key's own name (ctrl+c); letters Windows has no key name for are skipped
                    String base = k.label.equals(" ") ? "space" : k.label;
                    if (base.length() == 1 && (Character.isLetterOrDigit(base.charAt(0)) && base.charAt(0) < 128 || "-.".contains(base)))
                        host.send("kb", "k", mods() + (shift ? "shift+" : "") + base);
                    else if (base.equals("space")) host.send("kb", "k", mods() + "space");
                } else {
                    host.send("kb", "s", c);
                }
            }
            if (!repeated) {
                // Shift, Ctrl, Alt and Win last for one key
                shift = false;
                ctrl = alt = win = false;
                invalidate();
            }
        }

        private void clearMods() {
            shift = ctrl = alt = win = false;
            armed = null;
        }

        private boolean on(Key k) {
            switch (k.action) {
                case "m:shift": return shift;
                case "m:caps": return caps;
                case "m:ctrl": return ctrl;
                case "m:alt": return alt;
                case "m:win": return win;
                default: return false;
            }
        }

        @Override protected void onDraw(Canvas c) {
            int hue = Ui.hue();
            // solid key colours (a theme's see-through panel colour would leave the keys' tone to chance), and the
            // labels picked from each key's own lightness, so they read on every theme
            int keyBg = Ui.light ? Ui.mix(0xFFFFFFFF, hue, 0.06f) : Ui.mix(Ui.solid(Ui.PANEL2), hue, 0.08f);
            int specialBg = Ui.light ? Ui.mix(0xFFE6EAF1, hue, 0.12f) : Ui.mix(Ui.solid(Ui.PANEL), hue, 0.16f);
            boolean upper = shift ^ caps;
            for (Key[] row : rows) {
                for (Key k : row) {
                    boolean letterKey = k.action.equals("c:");
                    float r = Ui.corner(Math.min(Ui.dp(8), k.r.height() * 0.22f));
                    int bg = on(k) ? hue : letterKey ? keyBg : specialBg;
                    if (k == down) bg = Ui.mix(bg, Ui.light ? 0xFF000000 : 0xFFFFFFFF, 0.18f);
                    fill.setColor(bg);
                    c.drawRoundRect(k.r, r, r, fill);
                    String label = letterKey ? (upper ? k.shifted : k.label) : k.label;
                    if (label.equals(" ")) continue;
                    float size = letterKey ? Math.min(k.r.height() * 0.46f, k.r.width() * 0.62f) : Math.min(k.r.height() * 0.32f, Ui.dp(15));
                    text.setTextSize(size);
                    int fg = Ui.lum(bg) > 0.55f ? 0xFF15181D : 0xFFF4F6F8;
                    if (letterKey && userInk != 0 && Math.abs(Ui.lum(userInk) - Ui.lum(bg)) > 0.35f) fg = userInk;
                    text.setColor(letterKey || on(k) ? fg : Ui.alpha(fg, 0.72f));
                    c.drawText(Ui.fit(text, label, k.r.width() - Ui.dp(4)), k.r.centerX(), k.r.centerY() - (text.ascent() + text.descent()) / 2, text);
                }
            }
        }
    }
}
