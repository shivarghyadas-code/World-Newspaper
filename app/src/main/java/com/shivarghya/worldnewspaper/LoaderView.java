package com.shivarghya.worldnewspaper;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.view.View;

/**
 * The loading animation that takes the place of the ↻ icon while news is collected, with the percentage:
 * a glowing pearl orbits (01) → it stretches into a shimmering swirl (02) → tilted rainbow rings (03–04) → one bright
 * ring (05) → a sparkle in the middle when it is done (06).
 */
final class LoaderView extends View {
    private int progress;            // target 0..100
    private float shown;             // what is drawn (glides to the target)
    private boolean waiting;         // waiting for the internet: a slow, soft pearl
    private long doneAt;             // when 100% was reached (sparkle), 0 = still working
    private Runnable onDone;
    private final long start = System.currentTimeMillis();
    private final float dens;
    private int[] colors = {0xFFF9C9E6, 0xFFC7B8FF, 0xFF9FF3E3, 0xFFFFE4B0, 0xFFF9C9E6};
    private int ink = 0xFFF1F5F9, faint = 0x40FFFFFF;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG),
            t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix m = new Matrix();

    LoaderView(Context c) {
        super(c);
        dens = c.getResources().getDisplayMetrics().density;
        setLayerType(LAYER_TYPE_SOFTWARE, null);        // for the soft glow
        t.setTextAlign(Paint.Align.CENTER);
        t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        glow.setStyle(Paint.Style.STROKE);
        glow.setStrokeCap(Paint.Cap.ROUND);
    }

    void palette(boolean dark) {
        if (dark) {
            colors = new int[]{0xFFF9C9E6, 0xFFC7B8FF, 0xFF9FF3E3, 0xFFFFE4B0, 0xFFF9C9E6};
            ink = 0xFFF1F5F9;
            faint = 0x40FFFFFF;
        } else {
            colors = new int[]{0xFFE879B9, 0xFF8B7CF6, 0xFF2BB6A3, 0xFFF0A94B, 0xFFE879B9};
            ink = 0xFF1E293B;
            faint = 0x401E3A8A;
        }
    }

    void setProgress(int pct, boolean waitingForInternet) {
        progress = Math.max(progress, Math.min(100, pct));
        waiting = waitingForInternet;
        invalidate();
    }

    /** 100%: the sparkle shows for a moment, then {@code then} runs (the ↻ comes back). */
    void finish(Runnable then) {
        progress = 100;
        onDone = then;
        if (doneAt == 0) doneAt = System.currentTimeMillis();
        invalidate();
    }

    void reset() {
        progress = 0;
        shown = 0;
        doneAt = 0;
        onDone = null;
    }

    private static float clamp(float x) {
        return Math.max(0f, Math.min(1f, x));
    }

    /** 0 outside [a, d], rising a→b, 1 between b and c, falling c→d. */
    private static float band(float x, float a, float b, float c, float d) {
        if (x <= a || x >= d) return 0;
        if (x < b) return (x - a) / (b - a);
        if (x <= c) return 1;
        return (d - x) / (d - c);
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f, R = Math.min(w, h) * 0.44f;
        long now = System.currentTimeMillis();
        float time = (now - start) / 1000f;
        shown += (progress - shown) * 0.08f;
        if (Math.abs(progress - shown) < 0.3f) shown = progress;
        float pc = waiting ? 8 : shown;

        // faint guide circles (01–02)
        float rings = 1f - clamp((pc - 40) / 15f);
        if (rings > 0) {
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(0.8f * dens);
            p.setColor(faint);
            p.setAlpha((int) (((faint >>> 24) & 0xFF) * rings));
            for (float k : new float[]{0.42f, 0.7f, 0.98f}) cv.drawCircle(cx, cy, R * k, p);
        }

        // 01 the pearl and its glittering trail
        float a1 = band(pc, -1, 0, 22, 32);
        if (a1 > 0) {
            float ang = time * (waiting ? 2.2f : 4.2f);
            float orbit = R * 0.55f;
            for (int i = 14; i >= 1; i--) {
                float aa = ang - i * 0.11f;
                p.setShader(null);
                p.setStyle(Paint.Style.FILL);
                p.setColor(colors[i % 4]);
                p.setAlpha((int) (a1 * 180 * (1f - i / 15f)));
                cv.drawCircle(cx + (float) Math.cos(aa) * orbit, cy + (float) Math.sin(aa) * orbit, dens * (1.3f - i * 0.06f), p);
            }
            float ox = cx + (float) Math.cos(ang) * orbit, oy = cy + (float) Math.sin(ang) * orbit, orb = R * 0.26f;
            p.setShader(new RadialGradient(ox - orb * 0.3f, oy - orb * 0.35f, orb * 1.3f,
                    new int[]{0xFFFFFFFF, colors[1], colors[0]}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            p.setAlpha((int) (255 * a1));
            glow.setMaskFilter(new BlurMaskFilter(orb, BlurMaskFilter.Blur.NORMAL));
            cv.drawCircle(ox, oy, orb, p);
        }

        // 02 the swirl: an arc that grows and turns
        float a2 = band(pc, 20, 30, 50, 62);
        if (a2 > 0) {
            float sweep = 70 + clamp((pc - 25) / 35f) * 230;
            float rot = (time * 200) % 360;
            ring(cv, cx, cy, R * 0.72f, 1f, rot, sweep, R * 0.17f, a2, rot);
        }

        // 03–04 tilted rainbow rings, turning
        float a3 = band(pc, 50, 60, 84, 94);
        if (a3 > 0) {
            float tilt = 0.32f + 0.6f * clamp((pc - 60) / 30f);         // they open up as it goes
            ring(cv, cx, cy, R * 0.9f, tilt, -25 + (float) Math.sin(time) * 8, 360, R * 0.12f, a3, time * 160);
            ring(cv, cx, cy, R * 0.78f, tilt * 0.9f, -38 + (float) Math.cos(time * 0.8f) * 10, 360, R * 0.09f, a3 * 0.8f, -time * 120);
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            for (int k = 0; k < 3; k++) {
                double aa = time * 1.4 + k * 2.1;
                p.setColor(colors[k + 1]);
                p.setAlpha((int) (220 * a3));
                cv.drawCircle(cx + (float) Math.cos(aa) * R * 0.98f, cy + (float) Math.sin(aa) * R * 0.98f * tilt, 1.8f * dens, p);
            }
        }

        // 05 one bright ring
        float a4 = band(pc, 84, 94, 101, 102);
        if (a4 > 0) ring(cv, cx, cy, R * 0.78f, 1f, 0, 360, R * 0.16f, a4, time * 140);

        // 06 the sparkle, then back to ↻
        if (doneAt != 0) {
            float k = (now - doneAt) / 650f;
            if (k >= 1f) {
                Runnable r = onDone;
                onDone = null;
                if (r != null) post(r);
            } else {
                float s = (float) Math.sin(Math.PI * k);
                star(cv, cx, cy, R * (0.25f + 0.45f * s), 0xFFFFF3D6, s);
            }
        } else if (!waiting) {
            t.setColor(ink);
            t.setTextSize(Math.min(w, h) * 0.27f);
            cv.drawText(Math.round(shown) + "%", cx, cy - (t.descent() + t.ascent()) / 2, t);
        }
        postInvalidateOnAnimation();
    }

    /** A glowing rainbow ring (or arc), squashed by {@code tilt} to look tilted, rotated by {@code rot}. */
    private void ring(Canvas cv, float cx, float cy, float r, float tilt, float rot, float sweep, float width, float alpha, float spin) {
        cv.save();
        cv.translate(cx, cy);
        cv.rotate(rot);
        cv.scale(1f, tilt);
        SweepGradient sg = new SweepGradient(0, 0, colors, null);
        m.setRotate(spin);
        sg.setLocalMatrix(m);
        RectF o = new RectF(-r, -r, r, r);
        glow.setShader(sg);
        glow.setStrokeWidth(width * 1.9f / Math.max(0.35f, tilt));
        glow.setMaskFilter(new BlurMaskFilter(width * 1.2f, BlurMaskFilter.Blur.NORMAL));
        glow.setAlpha((int) (110 * alpha));
        cv.drawArc(o, 0, sweep, false, glow);
        glow.setMaskFilter(null);
        glow.setStrokeWidth(width / Math.max(0.35f, tilt));
        glow.setAlpha((int) (255 * alpha));
        cv.drawArc(o, 0, sweep, false, glow);
        cv.restore();
    }

    private void star(Canvas cv, float cx, float cy, float r, int color, float alpha) {
        Path s = new Path();
        float in = r * 0.16f;
        s.moveTo(cx, cy - r);
        s.lineTo(cx + in, cy - in);
        s.lineTo(cx + r, cy);
        s.lineTo(cx + in, cy + in);
        s.lineTo(cx, cy + r);
        s.lineTo(cx - in, cy + in);
        s.lineTo(cx - r, cy);
        s.lineTo(cx - in, cy - in);
        s.close();
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        p.setMaskFilter(new BlurMaskFilter(r * 0.5f, BlurMaskFilter.Blur.NORMAL));
        p.setAlpha((int) (200 * alpha));
        cv.drawPath(s, p);
        p.setMaskFilter(null);
        p.setAlpha((int) (255 * alpha));
        cv.drawPath(s, p);
    }
}
