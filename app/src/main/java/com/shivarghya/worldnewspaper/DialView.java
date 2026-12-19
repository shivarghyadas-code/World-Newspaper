package com.shivarghya.worldnewspaper;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/**
 * A glass clock dial for choosing the daily time: hours 1–12, then minutes (labels every 5). Tap or drag; the hand
 * glides to the new place.
 */
final class DialView extends View {
    interface Listener {
        void changed(int value, boolean finished);
    }

    boolean minutes;          // false = hours (1..12), true = minutes (0..59)
    int value = 7;            // hour 1..12 or minute 0..59
    int accent = 0xFF4F6BD8, ink = 0xFF0F172A, face = 0x22FFFFFF, faceEdge = 0x66FFFFFF;
    Listener listener;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float shownAngle = Float.NaN;            // the hand's drawn angle (glides to the target)
    private final float density;

    DialView(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        t.setTextAlign(Paint.Align.CENTER);
        t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
    }

    void set(boolean minutes, int value) {
        this.minutes = minutes;
        this.value = value;
        invalidate();
    }

    private float targetAngle() {
        return minutes ? value * 6f : (value % 12) * 30f;     // degrees from 12 o'clock
    }

    @Override
    protected void onMeasure(int w, int h) {
        int s = MeasureSpec.getSize(w);
        setMeasuredDimension(s, Math.min(s, (int) (280 * density)));
    }

    @Override
    protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy) - 4 * density;
        // glass face: lighter at the top, thin bright edge
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, cy - r, 0, cy + r, lighten(face), face, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, r, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * density);
        p.setColor(faceEdge);
        c.drawCircle(cx, cy, r, p);

        float target = targetAngle();
        if (Float.isNaN(shownAngle)) shownAngle = target;
        float diff = ((target - shownAngle + 540f) % 360f) - 180f;
        if (Math.abs(diff) > 0.5f) {
            shownAngle += diff * 0.28f;                       // glide
            postInvalidateOnAnimation();
        } else {
            shownAngle = target;
        }
        double a = Math.toRadians(shownAngle - 90);
        float rr = r - 30 * density;
        float hx = cx + (float) Math.cos(a) * rr, hy = cy + (float) Math.sin(a) * rr;
        // the hand with a soft glow
        p.setColor((accent & 0x00FFFFFF) | 0x33000000);
        p.setStrokeWidth(10 * density);
        p.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(cx, cy, hx, hy, p);
        p.setColor(accent);
        p.setStrokeWidth(2.5f * density);
        c.drawLine(cx, cy, hx, hy, p);
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(cx, cy, 4.5f * density, p);
        p.setShader(new RadialGradient(hx, hy - 6 * density, 26 * density, lighten(accent), accent, Shader.TileMode.CLAMP));
        c.drawCircle(hx, hy, 21 * density, p);
        p.setShader(null);

        // numbers
        t.setTextSize(16 * density);
        for (int i = 0; i < 12; i++) {
            int label = minutes ? i * 5 : (i == 0 ? 12 : i);
            double b = Math.toRadians(i * 30 - 90);
            float x = cx + (float) Math.cos(b) * rr, y = cy + (float) Math.sin(b) * rr;
            boolean on = Math.abs(((i * 30 - shownAngle + 540f) % 360f) - 180f) < 10f;
            t.setColor(on ? Color.WHITE : ink);
            c.drawText(minutes ? String.format(java.util.Locale.ROOT, "%02d", label) : String.valueOf(label),
                    x, y - (t.descent() + t.ascent()) / 2, t);
        }
        if (minutes && value % 5 != 0) {            // a minute between the labels: show it on the knob
            t.setColor(Color.WHITE);
            t.setTextSize(13 * density);
            c.drawText(String.format(java.util.Locale.ROOT, "%02d", value), hx, hy - (t.descent() + t.ascent()) / 2, t);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int act = e.getActionMasked();
        if (act != MotionEvent.ACTION_DOWN && act != MotionEvent.ACTION_MOVE && act != MotionEvent.ACTION_UP) return true;
        getParent().requestDisallowInterceptTouchEvent(true);
        float dx = e.getX() - getWidth() / 2f, dy = e.getY() - getHeight() / 2f;
        double deg = (Math.toDegrees(Math.atan2(dy, dx)) + 90 + 360) % 360;
        int v;
        if (minutes) {
            v = (int) Math.round(deg / 6) % 60;
            if (act == MotionEvent.ACTION_UP && Math.abs(v - Math.round(v / 5f) * 5) <= 1) v = (Math.round(v / 5f) * 5) % 60;
        } else {
            v = (int) Math.round(deg / 30) % 12;
            if (v == 0) v = 12;
        }
        if (v != value) {
            value = v;
            performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            invalidate();
        }
        if (listener != null) listener.changed(value, act == MotionEvent.ACTION_UP);
        return true;
    }

    private static int lighten(int c) {
        int a = Math.min(255, (c >>> 24) + 0x18);
        int r = Math.min(255, ((c >> 16) & 0xFF) + 26), g = Math.min(255, ((c >> 8) & 0xFF) + 26), b = Math.min(255, (c & 0xFF) + 26);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
