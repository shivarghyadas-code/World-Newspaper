package com.shivarghya.worldnewspaper;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

/**
 * One printed page on the screen. It fits the page into the space; pinch with two fingers to bring the small print
 * close, and drag to move around the page while it is zoomed in. Double-tap a story to save it: the saved stories of
 * the page are shown highlighted, with a line round them.
 */
final class ZoomPage extends View {

    private Bitmap bmp;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Matrix m = new Matrix();
    private float zoom = 1f, fit = 1f;
    private float panX, panY;            // where the zoomed page is moved to
    private final ScaleGestureDetector scaler;
    private final GestureDetector taps;
    private final int paper;
    private String note = "";
    private final Paint notePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    interface OnZoom { void changed(boolean zoomed); }
    private OnZoom onZoom;

    /** A double-tap on the page, at (fx, fy) as fractions of the page (0..1). */
    interface OnDouble { void at(float fx, float fy); }
    private OnDouble onDouble;

    /** The saved stories on this page: each story is one or more boxes, in fractions of the page. */
    private final java.util.List<RectF[]> marks = new java.util.ArrayList<>();
    private RectF[] flash;
    private long flashAt;
    private final Paint markFill = new Paint(Paint.ANTI_ALIAS_FLAG), markLine = new Paint(Paint.ANTI_ALIAS_FLAG),
            tagPaint = new Paint(Paint.ANTI_ALIAS_FLAG), tagText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dens;

    ZoomPage(Context c, int paperColor, int noteColor) {
        super(c);
        paper = paperColor;
        dens = c.getResources().getDisplayMetrics().density;
        markLine.setStyle(Paint.Style.STROKE);
        markLine.setStrokeWidth(2.5f * dens);
        markLine.setColor(0xFFD99A00);
        tagPaint.setColor(0xFFD99A00);
        tagText.setColor(0xFFFFFFFF);
        tagText.setFakeBoldText(true);
        tagText.setTextSize(10.5f * c.getResources().getDisplayMetrics().scaledDensity);
        notePaint.setColor(noteColor);
        notePaint.setTextAlign(Paint.Align.CENTER);
        notePaint.setTextSize(15 * c.getResources().getDisplayMetrics().scaledDensity);
        scaler = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                zoomAt(zoom * d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        taps = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (onDouble != null) {
                    float[] f = toPage(e.getX(), e.getY());
                    if (f != null) onDouble.at(f[0], f[1]);
                    return true;
                }
                if (zoom > 1.05f) reset();
                else zoomAt(2.6f, e.getX(), e.getY());
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                if (zoom <= 1.01f) return false;
                panX -= dx;
                panY -= dy;
                clamp();
                invalidate();
                return true;
            }
        });
    }

    void setOnZoom(OnZoom z) { onZoom = z; }

    void setOnDouble(OnDouble d) { onDouble = d; }

    /** The saved stories to show highlighted. */
    void setMarks(java.util.List<RectF[]> m) {
        marks.clear();
        if (m != null) marks.addAll(m);
        invalidate();
    }

    /** A story just saved: it glows for a moment, then stays highlighted. */
    void flash(RectF[] story) {
        flash = story;
        flashAt = SystemClock.uptimeMillis();
        postInvalidateOnAnimation();
    }

    /** A point on the screen as fractions of the page, or null when it is off the page. */
    private float[] toPage(float x, float y) {
        if (bmp == null || bmp.isRecycled()) return null;
        Matrix inv = new Matrix();
        if (!m.invert(inv)) return null;
        float[] p = {x, y};
        inv.mapPoints(p);
        float fx = p[0] / bmp.getWidth(), fy = p[1] / bmp.getHeight();
        return fx < 0 || fy < 0 || fx > 1 || fy > 1 ? null : new float[]{fx, fy};
    }

    void setNote(String s) {
        note = s == null ? "" : s;
        invalidate();
    }

    void setBitmap(Bitmap b) {
        bmp = b;
        note = "";
        reset();
    }

    Bitmap bitmap() { return bmp; }

    boolean zoomed() { return zoom > 1.01f; }

    void reset() {
        boolean was = zoomed();
        zoom = 1f;
        panX = 0;
        panY = 0;
        invalidate();
        if (was && onZoom != null) onZoom.changed(false);
    }

    private void zoomAt(float z, float fx, float fy) {
        boolean was = zoomed();
        z = Math.max(1f, Math.min(5f, z));
        // keep the point under the fingers where it is
        float k = z / zoom;
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        panX = (panX - (fx - cx)) * k + (fx - cx);
        panY = (panY - (fy - cy)) * k + (fy - cy);
        zoom = z;
        clamp();
        invalidate();
        if (was != zoomed() && onZoom != null) onZoom.changed(zoomed());
    }

    private void clamp() {
        if (bmp == null) return;
        float w = bmp.getWidth() * fit * zoom, h = bmp.getHeight() * fit * zoom;
        float mx = Math.max(0, (w - getWidth()) / 2f), my = Math.max(0, (h - getHeight()) / 2f);
        panX = Math.max(-mx, Math.min(mx, panX));
        panY = Math.max(-my, Math.min(my, panY));
        if (zoom <= 1.01f) { panX = 0; panY = 0; }
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        scaler.onTouchEvent(ev);
        taps.onTouchEvent(ev);
        if (zoomed() || ev.getPointerCount() > 1) getParent().requestDisallowInterceptTouchEvent(true);
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(paper);
        if (bmp == null || bmp.isRecycled()) {
            if (!note.isEmpty()) c.drawText(note, getWidth() / 2f, getHeight() / 2f, notePaint);
            return;
        }
        float w = getWidth(), h = getHeight();
        fit = Math.min(w / bmp.getWidth(), h / bmp.getHeight());
        float s = fit * zoom;
        float dw = bmp.getWidth() * s, dh = bmp.getHeight() * s;
        m.reset();
        m.postScale(s, s);
        m.postTranslate((w - dw) / 2f + panX, (h - dh) / 2f + panY);
        c.drawBitmap(bmp, m, paint);
        // saved stories: a soft highlighter wash and a line round the story, with a small "SAVED" tab
        float glow = 0f;
        if (flash != null) {
            float t = (SystemClock.uptimeMillis() - flashAt) / 900f;
            if (t >= 1f) flash = null;
            else { glow = (float) Math.sin(Math.PI * t); postInvalidateOnAnimation(); }
        }
        RectF r = new RectF();
        float bw = bmp.getWidth(), bh = bmp.getHeight(), rad = 3 * dens;
        for (RectF[] story : marks) {
            boolean lit = flash == story || (flash != null && story.length > 0 && flash.length > 0 && story[0].equals(flash[0]));
            markFill.setColor(lit ? (((int) (0x30 + 0x50 * glow)) << 24) | 0xFFC107 : 0x30FFC107);
            RectF first = null;
            for (RectF f : story) {
                r.set(f.left * bw, f.top * bh, f.right * bw, f.bottom * bh);
                m.mapRect(r);
                r.inset(-3 * dens, -3 * dens);
                c.drawRoundRect(r, rad, rad, markFill);
                c.drawRoundRect(r, rad, rad, markLine);
                if (first == null) first = new RectF(r);
            }
            if (first != null) {
                String t = "\u2702 SAVED";
                float tw = tagText.measureText(t) + 10 * dens, th = 16 * dens;
                RectF tag = new RectF(first.left, first.top - th, first.left + tw, first.top + 1);
                if (tag.top < 0) tag.offsetTo(first.left, first.top);          // no room above: inside the box
                c.drawRoundRect(tag, rad, rad, tagPaint);
                c.drawText(t, tag.left + 5 * dens, tag.bottom - 4.5f * dens, tagText);
            }
        }
    }

    /** Where the page sits on the screen at normal size (for the curl's picture). */
    RectF pageRect() {
        if (bmp == null) return new RectF(0, 0, getWidth(), getHeight());
        float s = Math.min(getWidth() / (float) bmp.getWidth(), getHeight() / (float) bmp.getHeight());
        float dw = bmp.getWidth() * s, dh = bmp.getHeight() * s;
        return new RectF((getWidth() - dw) / 2, (getHeight() - dh) / 2, (getWidth() + dw) / 2, (getHeight() + dh) / 2);
    }
}
