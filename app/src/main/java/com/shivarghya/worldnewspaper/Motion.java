package com.shivarghya.worldnewspaper;

import android.content.Context;
import android.provider.Settings;

/**
 * Animation speed for tablets only (Samsung Tab and others): a big screen needs slower, smoother motion, and Samsung
 * tablets often run system animations fast ("Reduce animations" / 0.5x). On phones every duration stays exactly as it is.
 */
final class Motion {
    private Motion() { }

    /** 1 on phones; on tablets, longer, and making up for a sped-up system animation setting. */
    static float factor = 1f;
    /** true on a tablet whose system animations are switched off: the Genie then runs on its own clock. */
    static boolean ownClock;

    static void init(Context c) {
        boolean tablet = c.getResources().getConfiguration().smallestScreenWidthDp >= 600;
        float sys = 1f;
        try {
            sys = Settings.Global.getFloat(c.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        } catch (RuntimeException ignored) {
        }
        if (!tablet) {
            factor = 1f;
            ownClock = false;
            return;
        }
        float f = 1.6f;                                  // tablets: 60% longer, so the motion is seen
        if (sys > 0f && sys < 1f) f /= sys;              // 0.5x in Settings would halve it again: undo that
        factor = Math.min(f, 4f);
        ownClock = sys == 0f;
    }

    static long ms(long base) {
        return factor == 1f ? base : Math.round(base * factor);
    }
}
