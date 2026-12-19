package com.shivarghya.worldnewspaper;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;

/**
 * The macOS "Genie" effect: a window bends into a funnel and pours into the button it belongs to (closing), or pours
 * out of that button and opens into the full window (opening). A picture of the window is drawn bent through a mesh.
 */
final class Genie extends View {
    private static final int COLS = 10, ROWS = 48;
    static final long OPEN_MS = 560, CLOSE_MS = 500;

    private final Bitmap pic;
    private final float left, top, w, h, tx, ty, tipW;
    private final float[] verts = new float[(COLS + 1) * (ROWS + 1) * 2];
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private float p;        // 0 = the full window, 1 = all inside the button

    private Genie(Context c, Bitmap pic, float left, float top, float tx, float ty, float tipW) {
        super(c);
        this.pic = pic;
        this.left = left;
        this.top = top;
        this.w = pic.getWidth();
        this.h = pic.getHeight();
        this.tx = tx;
        this.ty = ty;
        this.tipW = tipW;
    }

    /** The window {@code v} pours out of the point (tx, ty) of {@code host}; then {@code done} runs. */
    static void open(FrameLayout host, View v, float tx, float ty, Runnable done) {
        v.setVisibility(View.INVISIBLE);
        v.post(() -> {
            Genie g = make(host, v, tx, ty);
            if (g == null) {
                v.setVisibility(View.VISIBLE);
                if (done != null) done.run();
                return;
            }
            g.run(1f, 0f, OPEN_MS, () -> {
                v.setVisibility(View.VISIBLE);
                host.removeView(g);
                g.pic.recycle();
                if (done != null) done.run();
            });
        });
    }

    /** The window {@code v} pours into the point (tx, ty) of {@code host}; then {@code done} runs (it removes v). */
    static void close(FrameLayout host, View v, float tx, float ty, Runnable done) {
        Genie g = make(host, v, tx, ty);
        if (g == null) {
            if (done != null) done.run();
            return;
        }
        v.setVisibility(View.INVISIBLE);
        g.run(0f, 1f, CLOSE_MS, () -> {
            host.removeView(g);
            g.pic.recycle();
            if (done != null) done.run();
        });
    }

    private static Genie make(FrameLayout host, View v, float tx, float ty) {
        int vw = v.getWidth(), vh = v.getHeight();
        if (vw <= 0 || vh <= 0 || !host.isAttachedToWindow()) return null;
        Bitmap b;
        try {
            b = Bitmap.createBitmap(vw, vh, Bitmap.Config.ARGB_8888);
            v.draw(new Canvas(b));
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
        int[] a = new int[2], r = new int[2];
        v.getLocationInWindow(a);
        host.getLocationInWindow(r);
        float tip = Math.max(10f, 16f * host.getResources().getDisplayMetrics().density);
        Genie g = new Genie(host.getContext(), b, a[0] - r[0], a[1] - r[1], tx, ty, tip);
        g.setClickable(true);           // no taps go through while it moves
        host.addView(g, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return g;
    }

    private void run(float from, float to, long baseMs, Runnable end) {
        p = from;
        long ms = Motion.ms(baseMs);
        if (Motion.ownClock) {                             // tablet with system animations off: our own frame clock
            long t0 = System.nanoTime();
            android.view.Choreographer.FrameCallback[] cb = new android.view.Choreographer.FrameCallback[1];
            cb[0] = now -> {
                float k = Math.min(1f, (now - t0) / 1e6f / ms);
                p = from + (to - from) * k;
                invalidate();
                if (k < 1f) android.view.Choreographer.getInstance().postFrameCallback(cb[0]);
                else end.run();
            };
            android.view.Choreographer.getInstance().postFrameCallback(cb[0]);
            return;
        }
        ValueAnimator va = ValueAnimator.ofFloat(from, to);
        va.setDuration(ms);
        va.setInterpolator(new LinearInterpolator());      // the phases below have their own easing
        va.addUpdateListener(an -> {
            p = (float) an.getAnimatedValue();
            invalidate();
        });
        va.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                end.run();
            }
        });
        va.start();
    }

    private static float clamp(float x) {
        return x < 0 ? 0 : (x > 1 ? 1 : x);
    }

    private static float smooth(float x) {
        return x * x * (3 - 2 * x);
    }

    @Override
    protected void onDraw(Canvas c) {
        if (pic.isRecycled()) return;
        float cx = left + w / 2f;
        boolean up = ty < top + h / 2f;                       // the button is above the window's middle
        float d = Math.max(1f, up ? top + h - ty : ty - top);  // from the button to the far edge
        float a = smooth(clamp(p / 0.4f));                     // 1st: the sides curve into a funnel
        float bb = clamp((p - 0.25f) / 0.75f);
        float b = bb * bb;                                     // 2nd: the window slides into the button, faster and faster
        int k = 0;
        for (int j = 0; j <= ROWS; j++) {
            float yo = top + h * j / ROWS;
            float u0 = up ? yo - ty : ty - yo;
            float u = u0 >= 0 ? Math.max(u0 - b * d, 0) : u0 * (1 - b);
            float y = up ? ty + u : ty - u;
            float s = smooth(clamp(Math.max(u, 0) / d));
            float fw = tipW + (w - tipW) * s, fx = tx + (cx - tx) * s;
            float width = w + (fw - w) * a, centre = cx + (fx - cx) * a;
            for (int i = 0; i <= COLS; i++) {
                verts[k++] = centre + ((float) i / COLS - 0.5f) * width;
                verts[k++] = y;
            }
        }
        paint.setAlpha((int) (255 * (1 - clamp((p - 0.86f) / 0.14f))));
        c.drawBitmapMesh(pic, COLS, ROWS, verts, 0, null, 0, paint);
    }
}
