package com.shivarghya.worldnewspaper;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The newspaper on the table: the printed pages, exactly as printed. Drag the edge of a page with a finger (or tap ▶)
 * and it curls over like paper; the back of the sheet shows the print faintly through. On a wide screen (the Samsung Tab
 * in landscape) two pages lie side by side like an open newspaper, and the right-hand page turns over onto the left.
 * Pinch a page to read the small print; double-tap a story to save it; ⤢ on a page opens it full screen. Each turn
 * sounds like a sheet of newsprint going over.
 */
final class PaperBook extends FrameLayout {

    interface Host {
        /** Shows page i (0 = the front page) in the view, now or when it arrives. */
        void load(int i, ZoomPage into);
        /** The page shown changed (to update "Page 3 of 68"). */
        void moved(int page, boolean spread);
        /** ⤢ on a page: show it full screen. */
        void maximize(int page);
        /** A double-tap on a page, at (fx, fy) in fractions of the page: highlight and save the story there. */
        void doubleTap(int page, ZoomPage view, float fx, float fy);
    }

    // ------------------------------------------------------------------ the sound of a page turning

    /** Page-turn sound on or off (Settings). */
    static boolean sound = true;
    private static SoundPool pool;
    private static int soundId;

    static void initSound(android.content.Context c) {
        if (pool != null) return;
        pool = new SoundPool.Builder().setMaxStreams(3).setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
        soundId = pool.load(c.getApplicationContext(), R.raw.page_turn, 1);
    }

    /** The rustle of a sheet of newsprint going over, a little different each time, as with real paper. */
    static void rustle(float volume) {
        if (!sound || pool == null) return;
        pool.play(soundId, volume, volume, 1, 0, 1f);                 // its natural speed: the smoothest sound
    }

    private final Activity act;
    private final Host host;
    private final boolean dark;
    private final float dens;
    private final int PAPER;
    private final FrameLayout book;
    /** The ⤢ buttons, one at the top corner of each page on the table. */
    private final FrameLayout buttons;
    private int page;
    private boolean spread;
    private boolean turning;
    private final int total;
    /** Width / height of a printed page. */
    private final float aspect;
    /** One page at a time, even on a wide screen (the page full screen). */
    private final boolean single;
    /** The button at the top corner of each page: ⤢ (full screen), or ⤡ (back) when the book is full screen. */
    private String cornerText = "\u2922", cornerWhat = "Show page %d full screen";

    PaperBook(Activity a, Host host, int total, int start, float aspect, boolean dark) {
        this(a, host, total, start, aspect, dark, false);
    }

    PaperBook(Activity a, Host host, int total, int start, float aspect, boolean dark, boolean single) {
        super(a);
        this.single = single;
        this.act = a;
        this.host = host;
        this.total = Math.max(1, total);
        this.dark = dark;
        this.aspect = aspect > 0.2f ? aspect : 0.6466f;
        this.dens = a.getResources().getDisplayMetrics().density;
        PAPER = dark ? 0xFF2A2925 : 0xFFF4F1EA;
        book = new FrameLayout(a) {
            @Override
            protected void onMeasure(int ws, int hs) {
                // the book is exactly the shape of the page (or of two pages side by side), centred on the table
                int W = MeasureSpec.getSize(ws), H = MeasureSpec.getSize(hs);
                float ar = spread ? aspect() * 2 : aspect();
                int w = W, h = Math.round(W / ar);
                if (h > H) { h = H; w = Math.round(H * ar); }
                super.onMeasure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
            }
        };
        book.setElevation(dp(6));
        initSound(a);
        LayoutParams lp = new LayoutParams(-1, -1);
        lp.gravity = Gravity.CENTER;
        FrameLayout table = new FrameLayout(a);
        table.setPadding(dp(10), dp(6), dp(10), dp(10));
        // the book, and over it (exactly its size) the ⤢ buttons of its pages
        FrameLayout shape = new FrameLayout(a);
        shape.addView(book, new LayoutParams(-2, -2));
        buttons = new FrameLayout(a);
        buttons.setElevation(dp(8));
        shape.addView(buttons, new LayoutParams(-1, -1));
        LayoutParams blp = new LayoutParams(-2, -2);
        blp.gravity = Gravity.CENTER;
        table.addView(shape, blp);
        addView(table, lp);
        spread = wide();
        page = spread ? start - (start % 2) : start;
        showStill();
    }

    private float aspect() { return aspect; }

    int page() { return page; }
    boolean spread() { return spread; }
    int total() { return total; }

    /** Two pages side by side on a wide screen (tablet in landscape, a foldable opened flat). */
    private boolean wide() {
        if (single) return false;
        android.content.res.Configuration c = act.getResources().getConfiguration();
        return c.screenWidthDp > c.screenHeightDp && c.screenWidthDp >= 600;
    }

    /** The screen was turned: one page or two. */
    void refit() {
        boolean w = wide();
        if (w == spread || turning) return;
        spread = w;
        if (spread) page -= page % 2;
        showStill();
        book.requestLayout();
    }

    /** The corner button of each page: its sign and what it does (for a screen reader; %d is the page number). */
    void setCorner(String text, String what) {
        cornerText = text;
        cornerWhat = what;
        updateButtons();
    }

    /** Shows a page at once, without turning (coming back from the full-screen page). */
    void goTo(int target) {
        if (turning || target < 0 || target >= total) return;
        int t = spread ? target - (target % 2) : target;
        if (t == page) return;
        page = t;
        showStill();
    }

    /** Every page lying open on the table, with its number (to highlight a story saved on the facing page too). */
    void eachPage(java.util.function.BiConsumer<Integer, ZoomPage> f) {
        if (still != null) eachPage(still, f);
    }

    private static void eachPage(View v, java.util.function.BiConsumer<Integer, ZoomPage> f) {
        if (v instanceof ZoomPage && v.getTag() instanceof Integer) f.accept((Integer) v.getTag(), (ZoomPage) v);
        else if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int k = 0; k < g.getChildCount(); k++) eachPage(g.getChildAt(k), f);
        }
    }

    /** Lays the pages on the table out again (to show a story just saved highlighted). */
    void refresh() {
        if (!turning) showStill();
    }

    /** Opens straight at a page (from the list of sections). */
    void jump(int target) {
        if (turning) return;
        turnTo(target);
    }

    // ------------------------------------------------------------------ the still pages

    /** What is on the table now: one page, or a left and a right page with the fold between them. */
    private FrameLayout still;

    private void showStill() {
        book.removeAllViews();
        still = holder(page);
        book.addView(still, new LayoutParams(-1, -1));
        updateBar();
    }

    /** One page, or the pair of pages that starts at i, laid out the size of the book. */
    private FrameLayout holder(int i) {
        FrameLayout f = new FrameLayout(act);
        if (spread) {
            LinearLayout two = new LinearLayout(act);
            two.addView(makePage(i), new LinearLayout.LayoutParams(0, -1, 1));
            View right = i + 1 < total ? makePage(i + 1) : new View(act);
            two.addView(right, new LinearLayout.LayoutParams(0, -1, 1));
            f.addView(two, new LayoutParams(-1, -1));
            f.addView(spine());
        } else {
            f.addView(makePage(i), new LayoutParams(-1, -1));
        }
        return f;
    }

    /** The fold in the middle of the open newspaper: a soft shadow. */
    private View spine() {
        View s = new View(act);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0x00000000, 0x40000000, 0x00000000});
        s.setBackground(g);
        LayoutParams lp = new LayoutParams(dp(26), -1);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        s.setLayoutParams(lp);
        return s;
    }

    private void updateBar() {
        host.moved(page, spread);
        updateButtons();
    }

    /** ⤢ at the top corner of each page on the table. */
    private void updateButtons() {
        buttons.removeAllViews();
        buttons.setVisibility(VISIBLE);
        LinearLayout row = new LinearLayout(act);
        int n = spread ? 2 : 1;
        for (int k = 0; k < n; k++) {
            FrameLayout cell = new FrameLayout(act);
            int idx = page + k;
            if (idx < total) {
                TextView b = new TextView(act);
                b.setText(cornerText);
                b.setTextColor(0xFFFFFFFF);
                b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
                b.setGravity(Gravity.CENTER);
                b.setContentDescription(String.format(java.util.Locale.US, cornerWhat, idx + 1));
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(0x99000000);
                b.setBackground(g);
                b.setOnClickListener(v -> { if (!turning) host.maximize(idx); });
                LayoutParams p = new LayoutParams(dp(42), dp(42));
                p.gravity = Gravity.TOP | Gravity.END;
                p.setMargins(0, dp(10), dp(10), 0);
                cell.addView(b, p);
            }
            row.addView(cell, new LinearLayout.LayoutParams(0, -1, 1));
        }
        buttons.addView(row, new LayoutParams(-1, -1));
    }

    // ------------------------------------------------------------------ turning the page (it curls like paper)

    private CurlView curl;
    private FrameLayout under;
    private Bitmap frontBmp, backBmp;
    private boolean curlForward;
    private int curlTarget;

    private Bitmap snap(View v) {
        int w = Math.max(1, book.getWidth()), h = Math.max(1, book.getHeight());
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        return b;
    }

    /** Turn one page (or one pair of pages) forward (+1) or back (-1), by itself. */
    void turn(int dir) {
        int step = spread ? 2 : 1;
        int target = page + dir * step;
        if (dir > 0 && target >= total) return;
        if (dir < 0 && page == 0) return;
        turnTo(Math.max(0, target));
    }

    /** Turn straight to a page (from "Inside today"). */
    void turnTo(int target) {
        if (turning) return;
        if (spread) target -= target % 2;
        if (target == page || target < 0 || target >= total) return;
        boolean forward = target > page;
        begin(target, false, () -> autoPlay(forward));
    }

    /**
     * Gets a turn ready: the page underneath is laid out for real (so its pictures load), the page being turned is
     * photographed, and the curl is put on top. Forward: the current page curls away and the target is underneath.
     * Back: the target page comes back over the current one (the same curl, played the other way).
     */
    private void begin(int target, boolean top, Runnable ready) {
        turning = true;
        buttons.setVisibility(INVISIBLE);
        curlForward = target > page;
        curlTarget = target;
        float hingeX = spread ? book.getWidth() / 2f : 0f;
        if (curlForward) {
            frontBmp = snap(still);
            under = holder(target);
            book.addView(under, 0, new LayoutParams(-1, -1));
            book.post(() -> {
                backBmp = spread ? snap(under) : null;
                book.removeView(still);
                startCurl(hingeX, top, ready);
            });
        } else {
            backBmp = spread ? snap(still) : null;
            FrameLayout ghost = holder(target);
            ghost.setAlpha(0f);                       // laid out and drawn into a picture, never seen
            book.addView(ghost, new LayoutParams(-1, -1));
            book.post(() -> {
                frontBmp = snap(ghost);
                book.removeView(ghost);
                under = still;
                startCurl(hingeX, top, ready);
            });
        }
    }

    private void startCurl(float hingeX, boolean top, Runnable ready) {
        curl = new CurlView(act, dark);
        book.addView(curl, new LayoutParams(-1, -1));
        rustle(0.7f);
        curl.post(() -> {
            curl.set(frontBmp, backBmp, hingeX);
            curl.corner(top);
            if (curlForward) curl.pull(curl.cornerX(), curl.cornerY());
            else curl.pull(curl.doneX(), curl.cornerY());
            ready.run();
        });
    }

    /** ▶ ◀ or a tap: the corner lifts and the page sweeps over in a gentle arc. */
    private void autoPlay(boolean forward) {
        float w = curl.getWidth(), h = curl.getHeight();
        float sx = curl.cornerX(), sy = curl.cornerY(), ex = curl.doneX();
        animate(Motion.ms(spread ? 900 : 760), t -> {
            float k = forward ? t : 1f - t;
            float x = sx + (ex - sx) * k;
            float y = sy - (float) Math.sin(Math.PI * k) * h * 0.22f;
            curl.pull(x, y);
        }, () -> finish(forward));
    }

    /** The finger let go: the page falls the rest of the way over, or back where it was. */
    private void release(float vx) {
        float x = curlNowX, y = curlNowY;
        float mid = (curl.cornerX() + curl.doneX()) / 2f;
        boolean over = vx < -600 || (vx < 600 && x < mid);
        float tx = over ? curl.doneX() : curl.cornerX(), ty = curl.cornerY();
        animate(Motion.ms(320), t -> curl.pull(x + (tx - x) * t, y + (ty - y) * t), () -> {
            // "over" means the turning sheet ends on the left: forward it is the target, back it stays the current page
            finish(curlForward == over);
        });
    }

    private float curlNowX, curlNowY;

    /** Ends the turn: changed = the target page is now the one shown. */
    private void finish(boolean changed) {
        Runnable done = () -> {
            if (curl != null) book.removeView(curl);
            curl = null;
            if (frontBmp != null) frontBmp.recycle();
            if (backBmp != null) backBmp.recycle();
            frontBmp = null;
            backBmp = null;
            turning = false;
            updateBar();
        };
        boolean showTarget = changed;
        boolean underIsTarget = curlForward;     // forward: the target lies underneath; back: the current page does
        if (showTarget == underIsTarget) {
            // what lies underneath is what stays: it becomes the still page
            if (!curlForward) {
                // back, cancelled: the current page stays
            } else {
                page = curlTarget;
            }
            still = under;
            under = null;
            for (int i = book.getChildCount() - 1; i >= 0; i--) {
                View v = book.getChildAt(i);
                if (v != still && v != curl) book.removeViewAt(i);
            }
            done.run();
        } else {
            // the curled sheet lies flat again on top: lay out its real page, then take the picture away
            int keep = curlForward ? page : curlTarget;
            page = keep;
            FrameLayout real = holder(keep);
            book.addView(real, book.indexOfChild(curl), new LayoutParams(-1, -1));
            book.post(() -> {
                if (under != null) book.removeView(under);
                under = null;
                still = real;
                done.run();
            });
        }
    }

    // ------------------------------------------------------------------ your finger on the page

    private final int[] loc = new int[2];
    private float downX, downY;
    private boolean dragging, maybeDrag;
    private android.view.VelocityTracker vt;

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (turning && !dragging) return true;
        int a = ev.getActionMasked();
        book.getLocationOnScreen(loc);
        float x = ev.getRawX() - loc[0], y = ev.getRawY() - loc[1];
        if (a == MotionEvent.ACTION_DOWN) {
            downX = x;
            downY = y;
            int w = book.getWidth();
            boolean rightEdge = x > w - dp(80) && x <= w + dp(12) && page + (spread ? 2 : 1) < total;
            boolean leftEdge = x < dp(64) && x >= -dp(12) && page > 0;
            maybeDrag = (rightEdge || leftEdge) && y > 0 && y < book.getHeight() && !anyZoomed();
            return false;
        }
        if (a == MotionEvent.ACTION_MOVE && maybeDrag) {
            float dx = x - downX, dy = y - downY;
            if (Math.abs(dx) > dp(12) && Math.abs(dx) > Math.abs(dy)) {
                maybeDrag = false;
                startDrag(dx < 0, downY < book.getHeight() / 2f);
                return true;
            }
        }
        return false;
    }

    private void startDrag(boolean forward, boolean top) {
        dragging = true;
        vt = android.view.VelocityTracker.obtain();
        int step = spread ? 2 : 1;
        int target = forward ? page + step : Math.max(0, page - step);
        begin(target, top, () -> { });
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (!dragging) return true;
        if (vt != null) vt.addMovement(ev);
        book.getLocationOnScreen(loc);
        float x = ev.getRawX() - loc[0], y = ev.getRawY() - loc[1];
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_MOVE) {
            if (curl != null && curl.getWidth() > 0) {
                curlNowX = x;
                curlNowY = y;
                curl.pull(x, y);
            }
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            dragging = false;
            float vx = 0;
            if (vt != null) {
                vt.computeCurrentVelocity(1000);
                vx = vt.getXVelocity();
                vt.recycle();
                vt = null;
            }
            float fvx = vx;
            if (curl == null || curl.getWidth() == 0) {
                // the finger was quicker than the curl: let the page fall over by itself
                book.post(() -> { if (curl != null) autoPlay(curlForward); });
            } else {
                curlNowX = x;
                curlNowY = y;
                release(fvx);
            }
        }
        return true;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (turning && !dragging) return true;          // no taps while a page is in the air
        return super.dispatchTouchEvent(ev);
    }

    private interface Frame { void at(float t); }

    /** Runs the turn on the app's own clock, so it plays even when the tablet's system animations are switched off. */
    private void animate(long ms, Frame f, Runnable end) {
        long start = SystemClock.uptimeMillis();
        Runnable step = new Runnable() {
            @Override
            public void run() {
                float t = Math.min(1f, (SystemClock.uptimeMillis() - start) / (float) Math.max(1, ms));
                float e = (float) (0.5 - 0.5 * Math.cos(Math.PI * t));       // ease in and out, like a hand
                f.at(e);
                if (t < 1f) postOnAnimation(this);
                else end.run();
            }
        };
        f.at(0f);
        postOnAnimation(step);
    }

    // ------------------------------------------------------------------ making a page

    private View makePage(int i) {
        FrameLayout sheet = new FrameLayout(act);
        sheet.setBackgroundColor(PAPER);
        ZoomPage zp = new ZoomPage(act, PAPER, dark ? 0xFFA8A296 : 0xFF6B665C);
        zp.setNote("Page " + (i + 1) + " \u2022 bringing it in\u2026");
        sheet.addView(zp, new LayoutParams(-1, -1));
        sheet.setTag(zp);
        zp.setTag(i);
        zp.setOnDouble((fx, fy) -> { if (!turning) host.doubleTap(i, zp, fx, fy); });
        host.load(i, zp);
        return sheet;
    }

    /** True while a page on the table is zoomed in (then a drag moves around the page, not the page corner). */
    private boolean anyZoomed() {
        if (still == null) return false;
        return zoomedIn(still);
    }

    private static boolean zoomedIn(View v) {
        if (v instanceof ZoomPage) return ((ZoomPage) v).zoomed();
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (zoomedIn(g.getChildAt(i))) return true;
        }
        return false;
    }

    private int dp(float v) {
        return Math.round(v * dens);
    }
}
