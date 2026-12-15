package app.revivedeck;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * The to-do list written on the settings page: a round check per item, open items first, finished ones faded and
 * struck through at the bottom. A tap ticks an item off (or back); a small progress ring at the top counts them.
 */
final class TodoWidget extends Widgets.Widget {
    private static final class Item { String id, text; boolean done; long doneAt; }

    private final List<Item> items = new ArrayList<>();
    private final List_ list;

    TodoWidget(Widgets.Host h, JSONObject s) {
        super(h, s);
        list = new List_();
        addView(list, fill());
    }

    @Override void update(String type, JSONObject m) {
        if (!"todo".equals(type)) return;
        items.clear();
        JSONArray a = m.optJSONArray("items");
        List<Item> done = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            Item it = new Item();
            it.id = o.optString("id");
            it.text = o.optString("text");
            it.done = o.optBoolean("done");
            it.doneAt = o.optLong("doneAt");
            if (it.done) done.add(it); else items.add(it);
        }
        java.util.Collections.sort(done, new java.util.Comparator<Item>() {
            @Override public int compare(Item x, Item y) { return Long.compare(y.doneAt, x.doneAt); }
        });
        items.addAll(done);
        list.invalidate();
    }

    private final class List_ extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final List<RectF> rows = new ArrayList<>();
        private float scroll, downY, downScroll;
        private boolean dragging;
        private long tickedAt;
        private String ticked;

        List_() { super(TodoWidget.this.getContext()); }

        private float rowH() { return Math.max(Ui.dp(40), Math.min(Ui.dp(50), getHeight() / 6f)); }
        private float headH() { return Ui.dp(38); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float y = e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downY = y;
                    downScroll = scroll;
                    dragging = false;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.abs(y - downY) > Ui.dp(8)) dragging = true;
                    if (dragging) {
                        float max = Math.max(0, headH() + items.size() * rowH() - getHeight());
                        scroll = Math.max(0, Math.min(max, downScroll - (y - downY)));
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (dragging) return true;
                    for (int i = 0; i < rows.size() && i < items.size(); i++) {
                        if (!rows.get(i).contains(e.getX(), y)) continue;
                        Item it = items.get(i);
                        it.done = !it.done;
                        it.doneAt = it.done ? System.currentTimeMillis() : 0;
                        ticked = it.id;
                        tickedAt = SystemClock.uptimeMillis();
                        if (Ui.haptics) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                        host.send("todo", "id", it.id, "done", it.done);
                        invalidate();
                        break;
                    }
                    return true;
            }
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0) return;
            int accent = Ui.hue();
            int doneCount = 0;
            for (Item it : items) if (it.done) doneCount++;

            // header: title, count and a small progress ring
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(Ui.bold);
            p.setTextSize(Ui.dp(15));
            p.setColor(ink);
            c.drawText("Yapılacaklar", 0, Ui.dp(18), p);
            float ringR = Ui.dp(11), rx = w - ringR - Ui.dp(2), ry = Ui.dp(13);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Ui.dp(3));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(Ui.alpha(accent, 0.18f));
            c.drawCircle(rx, ry, ringR, p);
            if (!items.isEmpty() && doneCount > 0) {
                p.setColor(accent);
                r.set(rx - ringR, ry - ringR, rx + ringR, ry + ringR);
                c.drawArc(r, -90, 360f * doneCount / items.size(), false, p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.RIGHT);
            p.setTypeface(Ui.regular);
            p.setTextSize(Ui.dp(12));
            p.setColor(muted);
            c.drawText(doneCount + "/" + items.size(), rx - ringR - Ui.dp(8), Ui.dp(17), p);

            float hh = headH(), rh = rowH();
            c.save();
            c.clipRect(0, hh, w, h);
            rows.clear();
            for (int i = 0; i < items.size(); i++) {
                Item it = items.get(i);
                float top = hh + i * rh - scroll, cy = top + rh / 2f;
                RectF row = new RectF(0, top, w, top + rh);
                rows.add(row);
                if (top > h || top + rh < hh) continue;
                // a soft row card
                r.set(0, top + Ui.dp(3), w, top + rh - Ui.dp(3));
                p.setColor(Ui.alpha(accent, it.done ? 0.04f : 0.08f));
                c.drawRoundRect(r, Ui.corner(Ui.dp(12)), Ui.corner(Ui.dp(12)), p);
                // the check
                float cr = Math.min(Ui.dp(11), rh * 0.24f), cx = Ui.dp(10) + cr;
                boolean pop = it.id.equals(ticked) && SystemClock.uptimeMillis() - tickedAt < 220;
                float scale = pop ? 1.15f : 1f;
                if (it.done) {
                    p.setColor(accent);
                    c.drawCircle(cx, cy, cr * scale, p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(Math.max(1.5f, Ui.dp(2)));
                    p.setStrokeCap(Paint.Cap.ROUND);
                    p.setStrokeJoin(Paint.Join.ROUND);
                    p.setColor(UpdateUi.onColor(accent));
                    android.graphics.Path tick = new android.graphics.Path();
                    tick.moveTo(cx - cr * 0.45f, cy + cr * 0.02f);
                    tick.lineTo(cx - cr * 0.1f, cy + cr * 0.38f);
                    tick.lineTo(cx + cr * 0.5f, cy - cr * 0.35f);
                    c.drawPath(tick, p);
                } else {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(Math.max(1.5f, Ui.dp(2)));
                    p.setColor(Ui.alpha(accent, 0.75f));
                    c.drawCircle(cx, cy, cr * scale, p);
                }
                p.setStyle(Paint.Style.FILL);
                if (pop) postInvalidateDelayed(60);
                // the text: struck through and faded when done
                float tx = cx + cr + Ui.dp(12);
                p.setTextAlign(Paint.Align.LEFT);
                p.setTypeface(it.done ? Ui.regular : Ui.bold);
                p.setTextSize(Math.min(Ui.dp(14), rh * 0.34f));
                p.setColor(it.done ? Ui.alpha(muted, 0.75f) : ink);
                String t = Ui.fit(p, it.text, w - tx - Ui.dp(10));
                float ty = cy + p.getTextSize() * 0.36f;
                c.drawText(t, tx, ty, p);
                if (it.done) {
                    p.setStrokeWidth(Math.max(1, Ui.dp(1.4f)));
                    c.drawLine(tx, cy, tx + p.measureText(t), cy, p);
                }
            }
            c.restore();
            if (items.isEmpty()) {
                p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(Ui.regular);
                p.setTextSize(Ui.dp(13));
                p.setColor(muted);
                c.drawText("Liste boş · Ayar sayfası › Yapılacaklar", w / 2f, hh + (h - hh) / 2f, p);
            }
        }
    }
}
