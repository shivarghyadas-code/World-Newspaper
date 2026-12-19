package com.shivarghya.worldnewspaper;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

/**
 * A page that curls like paper under your finger (as in the picture: the corner is lifted, the page folds back along a
 * slanted line, and the back of the sheet shows the printing faintly, the wrong way round).
 *
 * The page lies flat; its corner C is pulled to the point P. The fold is the line half-way between C and P, at right
 * angles to CP. The part of the page beyond the fold is lifted off (the page underneath shows through, because this
 * view leaves that part empty), and is drawn again mirrored across the fold: that is the flap.
 *
 * One page: the sheet is hinged on its left edge and the back of the flap is this page's own printing, seen through the
 * paper. Two pages side by side: the right-hand page is hinged on the middle fold, and the back of the flap is the next
 * left-hand page, so when the sheet lands on the left it is the next page.
 */
final class CurlView extends View {

    private Bitmap front;       // the page(s) being turned, as they looked flat
    private Bitmap back;        // two pages: the next pair (its left half is the back of the turning sheet); one page: null
    private float hinge;        // x of the edge the sheet turns on: 0 (one page) or the middle (two pages)
    private float cx, cy;       // the corner being pulled
    private float px, py;       // where the corner is now
    private final float dens;
    private final int paperBack;
    private final Paint plain = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint wash = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lift = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix m = new Matrix();
    private final Path folded = new Path();

    CurlView(Context c, boolean dark) {
        super(c);
        dens = c.getResources().getDisplayMetrics().density;
        paperBack = dark ? 0xCC1F1E1B : 0xC8FBF7EC;      // the back of the paper: the print shows through faintly
        wash.setColor(paperBack);
        lift.setColor(dark ? 0xFF1F1E1B : 0xFFFBF7EC);
        lift.setShadowLayer(14 * dens, 0, 3 * dens, 0x66000000);
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    void set(Bitmap front, Bitmap back, float hinge) {
        this.front = front;
        this.back = back;
        this.hinge = hinge;
    }

    /** Which corner is pulled: the bottom-right (or top-right) of the page. */
    void corner(boolean top) {
        cx = getWidth();
        cy = top ? 0 : getHeight();
    }

    float cornerX() { return cx; }
    float cornerY() { return cy; }

    /** Where the corner must go for the page to be turned all the way over. */
    float doneX() { return 2 * hinge - getWidth(); }

    /** Moves the corner to (x, y), kept so that the page never tears away from its hinge. */
    void pull(float x, float y) {
        float w = getWidth(), h = getHeight();
        float span = w - hinge;
        // the corner stays within one page-width of the hinge at its own edge...
        float hy = cy;
        float dx = x - hinge, dy = y - hy;
        float d = (float) Math.hypot(dx, dy);
        if (d > span) {
            x = hinge + dx * span / d;
            y = hy + dy * span / d;
        }
        // ...and within the page's diagonal of the hinge's other end
        float oy = h - cy;
        float diag = (float) Math.hypot(span, h);
        dx = x - hinge;
        dy = y - oy;
        d = (float) Math.hypot(dx, dy);
        if (d > diag) {
            x = hinge + dx * diag / d;
            y = oy + dy * diag / d;
        }
        px = x;
        py = y;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (front == null || front.isRecycled()) return;
        float w = getWidth(), h = getHeight();
        float dx = px - cx, dy = py - cy;
        float len = (float) Math.hypot(dx, dy);
        if (len < 0.5f) {               // not lifted at all
            canvas.drawBitmap(front, 0, 0, plain);
            return;
        }
        float nx = dx / len, ny = dy / len;             // from the corner towards the finger
        float mx = (cx + px) / 2, my = (cy + py) / 2;   // a point on the fold
        float tx = -ny, ty = nx;                        // along the fold
        float big = 4 * (w + h);

        // the part of the page beyond the fold (on the corner's side)
        folded.reset();
        folded.moveTo(mx + tx * big, my + ty * big);
        folded.lineTo(mx - tx * big, my - ty * big);
        folded.lineTo(mx - tx * big - nx * big, my - ty * big - ny * big);
        folded.lineTo(mx + tx * big - nx * big, my + ty * big - ny * big);
        folded.close();

        // 1. the flat part of the page (the lifted part is left empty: the next page shows through)
        canvas.save();
        clipOut(canvas, folded);
        if (hinge > 0) canvas.clipRect(0, 0, w, h);
        canvas.drawBitmap(front, 0, 0, plain);
        canvas.restore();

        // 2. a shadow on the next page, along the fold, where the sheet is lifted off it
        float sh = 34 * dens;
        canvas.save();
        canvas.clipPath(folded);
        canvas.clipRect(hinge, 0, w, h);
        shade.setShader(new LinearGradient(mx, my, mx - nx * sh, my - ny * sh, 0x55000000, 0x00000000, Shader.TileMode.CLAMP));
        canvas.drawRect(hinge, 0, w, h, shade);
        canvas.restore();

        // 3. the flap: the lifted part, mirrored across the fold
        float k = 2 * (mx * nx + my * ny);
        m.setValues(new float[]{
                1 - 2 * nx * nx, -2 * nx * ny, k * nx,
                -2 * nx * ny, 1 - 2 * ny * ny, k * ny,
                0, 0, 1});
        Path flap = new Path();
        Path sheet = new Path(folded);
        Path inPage = new Path();
        inPage.addRect(hinge, 0, w, h, Path.Direction.CW);
        sheet.op(inPage, Path.Op.INTERSECT);
        sheet.transform(m, flap);
        // the lifted sheet casts a soft shadow on what lies under it
        canvas.save();
        canvas.clipRect(0, 0, w, h);
        canvas.drawPath(flap, lift);
        canvas.restore();
        canvas.save();
        canvas.concat(m);                     // from here on, drawing at X shows up at its mirror across the fold
        canvas.clipPath(folded);
        canvas.clipRect(hinge, 0, w, h);      // only the sheet itself (on two pages: the right-hand one)
        if (back != null && !back.isRecycled()) {
            // the back of the sheet is the next left-hand page: point X shows that page at X mirrored across the middle
            canvas.save();
            canvas.scale(-1, 1, hinge, 0);
            canvas.drawBitmap(back, 0, 0, plain);
            canvas.restore();
            canvas.drawColor(0x14000000);     // a touch darker: it is turned away from the light
        } else {
            canvas.drawBitmap(front, 0, 0, plain);      // seen through the paper, the wrong way round
            canvas.drawRect(-big, -big, big, big, wash);
        }
        canvas.restore();

        // 4. light and shade on the flap, so it looks curved: darker where it bends, lighter at its edge
        canvas.save();
        canvas.clipPath(flap);
        float fw = Math.min(len / 2, 60 * dens);
        shade.setShader(new LinearGradient(mx, my, mx + nx * fw, my + ny * fw,
                new int[]{0x40000000, 0x10000000, 0x00FFFFFF}, new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(-big, -big, big, big, shade);
        canvas.restore();
        shade.setShader(null);
    }

    private static void clipOut(Canvas c, Path p) {
        if (android.os.Build.VERSION.SDK_INT >= 26) c.clipOutPath(p);
        else c.clipPath(p, android.graphics.Region.Op.DIFFERENCE);
    }
}
