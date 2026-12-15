package app.revivedeck;

import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.View;

/**
 * Screen care for a tablet that is on day and night: the pixel-shift loop, the brightness curve over the day, and
 * the night refresh (a slow colour cycle).
 */
final class ScreenCare {
    private ScreenCare() {}

    /**
     * Nine positions around the centre, in a loop that comes back to it (their average is the centre itself):
     * centre, right, down-right, down, down-left, left, up-left, up, up-right. Units of the shift step.
     */
    static final int[][] LOOP = {{0, 0}, {1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};

    /**
     * Brightness (0-1) for the minute of the day {@code m}: full by day, down to 30 % at night, easing over the
     * half hour before sunset to 90 minutes after it, and from 30 minutes before sunrise to an hour after it.
     */
    static float byTime(int m, int rise, int set) {
        final float low = 0.30f;
        float a = ramp(m, set - 30, set + 90);   // 0 → 1 as evening comes
        float b = ramp(m, rise - 30, rise + 60); // 0 → 1 as morning comes
        boolean day = m >= rise - 30 && m < set + 90;
        if (!day) return m >= set ? low : low + (1 - low) * b;
        if (m >= set - 30) return 1 - (1 - low) * a;
        if (m < rise + 60) return low + (1 - low) * b;
        return 1f;
    }

    private static float ramp(int m, int from, int to) {
        if (m <= from) return 0;
        if (m >= to) return 1;
        return (m - from) / (float) (to - from);
    }

    /** Brightness (0.08-1) for {@code lux} from the light sensor: a log curve, a dark room dim, daylight full. */
    static float byLux(float lux) {
        float b = 0.08f + (float) (Math.log10(Math.max(0, lux) + 1) / 3.2);
        return Math.max(0.08f, Math.min(1f, b));
    }

    // ================================================================== night refresh

    /** 30 seconds of slow full-screen colour: black → red → green → blue → white → black. A touch ends it. */
    static final class Refresh extends View {
        static final long MS = 30_000;
        private static final int[] KEYS = {0xFF000000, 0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0xFFFFFFFF, 0xFF000000};
        private final long start = SystemClock.uptimeMillis();
        private final Runnable done;

        Refresh(Context c, Runnable done) {
            super(c);
            this.done = done;
        }

        @Override protected void onDraw(Canvas c) {
            float t = (SystemClock.uptimeMillis() - start) / (float) MS;
            if (t >= 1) { done.run(); return; }
            float x = t * (KEYS.length - 1);
            int i = Math.min(KEYS.length - 2, (int) x);
            c.drawColor(Ui.mix(KEYS[i], KEYS[i + 1], x - i));
            postInvalidateDelayed(40);
        }
    }
}
