package com.shivarghya.worldnewspaper;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Loads the articles' pictures (kept in the phone's cache so stories you have opened show them offline too). */
final class Pics {
    private Pics() {}

    private static final ExecutorService POOL = Executors.newFixedThreadPool(3);
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> MEM = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override
        protected int sizeOf(String k, Bitmap b) {
            return b.getByteCount();
        }
    };
    private static final int MAX_SIDE = 1440;
    /** Where the last touch was (set by the screen): a picture opens growing from there. */
    static float fromX = -1, fromY = -1;

    interface Done {
        void got(Bitmap b);
    }

    /** Puts the picture into {@code iv}; {@code failed} runs (on the UI thread) if it can't be loaded. */
    static void load(Activity a, ImageView iv, String url, Runnable failed) {
        load(a, iv, url, failed, null);
    }

    /** Same, and {@code loaded} gets the picture once it is shown. */
    static void load(Activity a, ImageView iv, String url, Runnable failed, Done loaded) {
        iv.setTag(url);
        get(a, url, b -> {
            if (!url.equals(iv.getTag())) return;
            if (b == null) {
                if (failed != null) failed.run();
            } else {
                iv.setImageBitmap(b);
                if (loaded != null) loaded.got(b);
            }
        });
    }

    /** 64-bit difference hash of a picture: the same photo resized or re-compressed by another site gives almost the
     *  same number. */
    static void get(Activity a, String url, Done done) {
        Bitmap m = MEM.get(url);
        if (m != null) {
            done.got(m);
            return;
        }
        File dir = new File(a.getCacheDir(), "pics");
        POOL.execute(() -> {
            Bitmap b = null;
            try {
                if (!dir.exists()) dir.mkdirs();
                File f = new File(dir, hash(url));
                byte[] data;
                if (f.exists() && f.length() > 0) {
                    data = Files.readAllBytes(f.toPath());
                } else {
                    data = Net.image(url, 8 << 20);
                    try (FileOutputStream os = new FileOutputStream(f)) {
                        os.write(data);
                    }
                }
                if (Media.aiMade(data)) throw new IOException("Made by AI");     // labelled inside the file
                b = decode(data);
                if (b != null && (b.getWidth() < 120 || b.getHeight() < 80)) b = null;      // icons, tracking dots
                if (b != null) MEM.put(url, b);
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                b = null;
            }
            Bitmap res = b;
            UI.post(() -> done.got(res));
        });
    }

    /** A small grey copy of a picture, for finding the same photo in two newspapers. */
    static final class Thumb {
        final int w, h;
        final float[] g;

        Thumb(int w, int h, float[] g) {
            this.w = w;
            this.h = h;
            this.g = g;
        }
    }

    private static final int SIDE = 64, P = 16;
    private static final float[] SCALES = {1f, 0.92f, 0.84f, 0.76f, 0.68f, 0.6f, 0.52f, 0.45f, 0.38f};

    static Thumb thumb(Bitmap b) {
        float s = (float) SIDE / Math.max(b.getWidth(), b.getHeight());
        int w = Math.max(1, Math.round(b.getWidth() * s)), h = Math.max(1, Math.round(b.getHeight() * s));
        Bitmap small = Bitmap.createScaledBitmap(b, w, h, true);
        int[] px = new int[w * h];
        small.getPixels(px, 0, w, 0, 0, w, h);
        float[] g = new float[w * h];
        for (int i = 0; i < px.length; i++) {
            int p = px[i];
            g[i] = (((p >> 16) & 255) * 299 + ((p >> 8) & 255) * 587 + (p & 255) * 114) / 1000f;
        }
        return new Thumb(w, h, g);
    }

    private static float[] sample(Thumb t, float x0, float y0, float w, float h) {
        float[] out = new float[P * P];
        for (int j = 0; j < P; j++) {
            float y = Math.max(0, Math.min(t.h - 1, y0 + (j + 0.5f) * h / P - 0.5f));
            int ya = (int) y, yb = Math.min(ya + 1, t.h - 1);
            float fy = y - ya;
            for (int i = 0; i < P; i++) {
                float x = Math.max(0, Math.min(t.w - 1, x0 + (i + 0.5f) * w / P - 0.5f));
                int xa = (int) x, xb = Math.min(xa + 1, t.w - 1);
                float fx = x - xa;
                out[j * P + i] = t.g[ya * t.w + xa] * (1 - fy) * (1 - fx) + t.g[ya * t.w + xb] * (1 - fy) * fx
                        + t.g[yb * t.w + xa] * fy * (1 - fx) + t.g[yb * t.w + xb] * fy * fx;
            }
        }
        return out;
    }

    private static float[] grid(Thumb t, int n) {
        float[] out = new float[n * n];
        for (int j = 0; j < n; j++)
            for (int i = 0; i < n; i++) {
                int x = Math.min(t.w - 1, (int) ((i + 0.5f) * t.w / n)), y = Math.min(t.h - 1, (int) ((j + 0.5f) * t.h / n));
                out[j * n + i] = t.g[y * t.w + x];
            }
        return out;
    }

    /** How alike two patches are (1 = the same light and dark pattern); 0 for an almost plain patch. */
    /** Takes away a smooth tilt of light (like sky getting lighter towards the horizon): only real detail counts. */
    private static float[] flatten(float[] a) {
        double m = 0, sx = 0, sy = 0, c = (P - 1) / 2.0, q = 0;
        for (int j = 0; j < P; j++)
            for (int i = 0; i < P; i++) {
                float v = a[j * P + i];
                m += v;
                sx += v * (i - c);
                sy += v * (j - c);
            }
        for (int i = 0; i < P; i++) q += (i - c) * (i - c);
        q *= P;
        m /= P * P;
        double bx = sx / q, by = sy / q;
        float[] out = new float[a.length];
        for (int j = 0; j < P; j++)
            for (int i = 0; i < P; i++) out[j * P + i] = (float) (a[j * P + i] - m - bx * (i - c) - by * (j - c));
        return out;
    }

    private static double ncc(float[] a, float[] b) {
        a = flatten(a);
        b = flatten(b);
        double ma = 0, mb = 0;
        for (int i = 0; i < a.length; i++) {
            ma += a[i];
            mb += b[i];
        }
        ma /= a.length;
        mb /= b.length;
        double sab = 0, saa = 0, sbb = 0;
        for (int i = 0; i < a.length; i++) {
            double x = a[i] - ma, y = b[i] - mb;
            sab += x * y;
            saa += x * x;
            sbb += y * y;
        }
        if (Math.sqrt(saa / a.length) < 6 || Math.sqrt(sbb / b.length) < 6) return 0;
        return sab / Math.sqrt(saa * sbb);
    }

    /** Is the whole of {@code small} somewhere inside {@code big} (the same photo, maybe trimmed)? */
    private static double inside(Thumb big, Thumb small) {
        float r = (float) small.w / small.h;
        float[] whole = sample(small, 0, 0, small.w, small.h);
        double best = -1;
        for (float sc : SCALES) {
            float cw = big.w * sc, ch = cw / r;
            if (ch > big.h) {
                ch = big.h * sc;
                cw = ch * r;
            }
            if (cw > big.w + 0.5f || ch > big.h + 0.5f) continue;
            for (int a = 0; a <= 6; a++)
                for (int c = 0; c <= 6; c++) {
                    double v = ncc(sample(big, (big.w - cw) * a / 6f, (big.h - ch) * c / 6f, cw, ch), whole);
                    if (v > best) best = v;
                }
        }
        return best;
    }

    /** True when two pictures are the same photo: resized, re-compressed, or one trimmed from the other. */
    static boolean samePicture(Thumb a, Thumb b) {
        if (a == null || b == null) return false;
        if (Math.abs((float) a.w / a.h - (float) b.w / b.h) < 0.04) {
            // the same shape: almost the same shades everywhere is the same photo (also a nearly plain one, like sky)
            float[] x = grid(a, 32), y = grid(b, 32);
            double d = 0;
            int far = 0;
            for (int i = 0; i < x.length; i++) {
                float e = Math.abs(x[i] - y[i]);
                d += e;
                if (e > 12) far++;                       // a spot that differs strongly: something moved, another photo
            }
            if (d / x.length < 4.5 && far <= 1) return true;
        }
        if (Math.max(inside(a, b), inside(b, a)) >= 0.85) return true;
        // a newspaper's "share" copy often has a logo or a coloured band at an edge: compare the middles too
        return Math.max(inside(a, centre(b)), inside(b, centre(a))) >= 0.85;
    }

    /** The middle of a picture (the edges, where logos and bands sit, left out). */
    private static Thumb centre(Thumb t) {
        int w = Math.max(2, Math.round(t.w * 0.64f)), h = Math.max(2, Math.round(t.h * 0.64f));
        float[] g = new float[w * h];
        for (int j = 0; j < h; j++)
            for (int i = 0; i < w; i++) {
                int x = Math.min(t.w - 1, (int) (t.w * 0.18f + (i + 0.5f) * t.w * 0.64f / w));
                int y = Math.min(t.h - 1, (int) (t.h * 0.18f + (j + 0.5f) * t.h * 0.64f / h));
                g[j * w + i] = t.g[y * t.w + x];
            }
        return new Thumb(w, h, g);
    }

    /** A picture for the PDF (from the picture store, downloaded if needed; real photos only), at most 1200 px. */
    static Bitmap forPdf(Context ctx, String url) {
        try {
            File dir = new File(ctx.getCacheDir(), "pics");
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, hash(url));
            byte[] data;
            if (f.exists() && f.length() > 0) data = Files.readAllBytes(f.toPath());
            else {
                data = Net.image(url, 8 << 20);
                try (FileOutputStream os = new FileOutputStream(f)) {
                    os.write(data);
                }
            }
            if (Media.aiMade(data)) return null;            // labelled inside the file as made by AI
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            if (o.outWidth < 120 || o.outHeight < 80) return null;
            int s = 1;
            while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= 1200) s *= 2;
            BitmapFactory.Options d = new BitmapFactory.Options();
            d.inSampleSize = s;
            return BitmapFactory.decodeByteArray(data, 0, data.length, d);
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /** The small grey copy of a picture on the web (cached on the phone); null if it can't be had. */
    static Thumb fingerprint(Context ctx, String url) {
        try {
            File dir = new File(ctx.getCacheDir(), "pics");
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, hash(url));
            byte[] data;
            if (f.exists() && f.length() > 0) data = Files.readAllBytes(f.toPath());
            else {
                data = Net.image(url, 8 << 20);
                try (FileOutputStream os = new FileOutputStream(f)) {
                    os.write(data);
                }
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            if (o.outWidth < 120 || o.outHeight < 80) return null;
            int s = 1;
            while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= 128) s *= 2;
            BitmapFactory.Options d = new BitmapFactory.Options();
            d.inSampleSize = s;
            Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, d);
            return b == null ? null : thumb(b);
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    private static Bitmap decode(byte[] data) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        int s = 1;
        while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= MAX_SIDE) s *= 2;
        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = s;
        return BitmapFactory.decodeByteArray(data, 0, data.length, d);
    }

    private static String hash(String s) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-1").digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte x : h) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    /** Full-screen picture: pinch or double-tap to zoom, drag to move, tap ✕ or Back to close. */
    static void view(Activity a, String url, String caption) {
        Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(Color.BLACK);
        ImageView iv = new ImageView(a);
        iv.setScaleType(ImageView.ScaleType.MATRIX);
        root.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        float dp = a.getResources().getDisplayMetrics().density;
        if (caption != null && !caption.isEmpty()) {
            TextView cap = new TextView(a);
            cap.setText(caption);
            cap.setTextColor(0xFFE5E7EB);
            cap.setTextSize(14);
            cap.setBackgroundColor(0xAA000000);
            cap.setPadding((int) (16 * dp), (int) (10 * dp), (int) (16 * dp), (int) (14 * dp));
            root.addView(cap, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        }
        Runnable shrinkAway = () -> root.animate().scaleX(0.05f).scaleY(0.05f).alpha(0f).setDuration(Motion.ms(260))
                .setInterpolator(new android.view.animation.AccelerateInterpolator(1.5f)).withEndAction(d::dismiss).start();
        TextView close = new TextView(a);
        close.setText("✕");
        close.setTextColor(Color.WHITE);
        close.setTextSize(22);
        close.setGravity(Gravity.CENTER);
        close.setBackgroundColor(0x66000000);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams((int) (48 * dp), (int) (48 * dp), Gravity.TOP | Gravity.END);
        clp.setMargins(0, (int) (24 * dp), (int) (12 * dp), 0);
        root.addView(close, clp);
        close.setOnClickListener(v -> shrinkAway.run());
        d.setOnKeyListener((dd, code, ev) -> {
            if (code == android.view.KeyEvent.KEYCODE_BACK && ev.getAction() == android.view.KeyEvent.ACTION_UP) {
                shrinkAway.run();
                return true;
            }
            return code == android.view.KeyEvent.KEYCODE_BACK;
        });

        Matrix mx = new Matrix();
        float[] base = {1f};
        Bitmap[] bmp = new Bitmap[1];
        Runnable fit = () -> {
            if (bmp[0] == null || iv.getWidth() == 0) return;
            float s = Math.min(iv.getWidth() / (float) bmp[0].getWidth(), iv.getHeight() / (float) bmp[0].getHeight());
            base[0] = s;
            mx.reset();
            mx.postScale(s, s);
            mx.postTranslate((iv.getWidth() - bmp[0].getWidth() * s) / 2f, (iv.getHeight() - bmp[0].getHeight() * s) / 2f);
            iv.setImageMatrix(mx);
        };
        Runnable keepIn = () -> {
            if (bmp[0] == null) return;
            RectF r = new RectF(0, 0, bmp[0].getWidth(), bmp[0].getHeight());
            mx.mapRect(r);
            float dx = 0, dy = 0, w = iv.getWidth(), h = iv.getHeight();
            if (r.width() <= w) dx = (w - r.width()) / 2f - r.left;
            else if (r.left > 0) dx = -r.left;
            else if (r.right < w) dx = w - r.right;
            if (r.height() <= h) dy = (h - r.height()) / 2f - r.top;
            else if (r.top > 0) dy = -r.top;
            else if (r.bottom < h) dy = h - r.bottom;
            mx.postTranslate(dx, dy);
            iv.setImageMatrix(mx);
        };
        ScaleGestureDetector sg = new ScaleGestureDetector(a, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector g) {
                float[] v = new float[9];
                mx.getValues(v);
                float cur = v[Matrix.MSCALE_X];
                float f = g.getScaleFactor();
                float target = Math.max(base[0], Math.min(base[0] * 6f, cur * f));
                f = target / cur;
                mx.postScale(f, f, g.getFocusX(), g.getFocusY());
                keepIn.run();
                return true;
            }
        });
        GestureDetector gd = new GestureDetector(a, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                mx.postTranslate(-dx, -dy);
                keepIn.run();
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                float[] v = new float[9];
                mx.getValues(v);
                if (v[Matrix.MSCALE_X] > base[0] * 1.1f) fit.run();
                else {
                    mx.postScale(2.5f, 2.5f, e.getX(), e.getY());
                    keepIn.run();
                }
                return true;
            }
        });
        iv.setOnTouchListener((v, ev) -> {
            sg.onTouchEvent(ev);
            if (!sg.isInProgress()) gd.onTouchEvent(ev);
            return true;
        });
        iv.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) fit.run();
        });
        get(a, url, b -> {
            if (b == null) {
                close.post(d::dismiss);
                return;
            }
            bmp[0] = b;
            iv.setImageBitmap(b);
            iv.post(fit);
        });
        d.setContentView(root);
        Window w = d.getWindow();
        if (w != null) {
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            w.setWindowAnimations(0);       // the picture itself grows from where you touched (below)
        }
        float sx = fromX, sy = fromY;
        root.setAlpha(0f);
        d.show();
        root.post(() -> {
            int[] loc = new int[2];
            root.getLocationOnScreen(loc);
            root.setPivotX(sx < 0 ? root.getWidth() / 2f : sx - loc[0]);
            root.setPivotY(sy < 0 ? root.getHeight() / 2f : sy - loc[1]);
            root.setScaleX(0.05f);
            root.setScaleY(0.05f);
            root.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(Motion.ms(420))
                    .setInterpolator(new android.view.animation.OvershootInterpolator(0.7f)).start();
        });
    }
}
