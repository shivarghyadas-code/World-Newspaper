package com.shivarghya.worldnewspaper;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

/**
 * One printed page on the screen. It fits the page into the space; pinch with two fingers (or double-tap) to bring the
 * small print close, and drag to move around the page while it is zoomed in.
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

    ZoomPage(Context c, int paperColor, int noteColor) {
        super(c);
        paper = paperColor;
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
    }

    /** Where the page sits on the screen at normal size (for the curl's picture). */
    RectF pageRect() {
        if (bmp == null) return new RectF(0, 0, getWidth(), getHeight());
        float s = Math.min(getWidth() / (float) bmp.getWidth(), getHeight() / (float) bmp.getHeight());
        float dw = bmp.getWidth() * s, dh = bmp.getHeight() * s;
        return new RectF((getWidth() - dw) / 2, (getHeight() - dh) / 2, (getWidth() + dw) / 2, (getHeight() + dh) / 2);
    }
}
