package com.shivarghya.worldnewspaper;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 📰 Read as newspaper: one day of one newspaper as real pages. The front page comes first (masthead, the lead story
 * and "Inside today"); every article is a page of its own. Tap ▶ or swipe and the page turns over at the spine like
 * paper. On a wide screen (Samsung Tab in landscape, a foldable opened flat) two pages lie side by side like an open
 * newspaper, and the right-hand page flips over onto the left.
 */
final class PaperPages extends FrameLayout {

    interface Host {
        void close();
        void openArticle(long id);
    }

    private final Activity act;
    private final Host host;
    private final List<Db.News> items;
    private final Papers.Paper paper;
    private final String day;
    private final boolean dark;
    private final float dens;

    private final int PAPER, INK, SUB, RULE, ACCENT;

    private final FrameLayout book;
    private final TextView pageLabel;
    private TextView prevBtn, nextBtn;
    /** The page on the left (or the only page when one page is shown). */
    private int page;
    private boolean spread;
    private boolean turning;
    private final int total;

    PaperPages(Activity a, Host host, Papers.Paper paper, String day, List<Db.News> items, int startArticle, boolean dark) {
        super(a);
        this.act = a;
        this.host = host;
        this.paper = paper;
        this.day = day;
        this.items = items;
        this.dark = dark;
        this.dens = a.getResources().getDisplayMetrics().density;
        this.total = items.size() + 1;          // the front page, then one page per article
        PAPER = dark ? 0xFF1F1E1B : 0xFFFBF7EC;
        INK = dark ? 0xFFEAE5D8 : 0xFF1A1A1A;
        SUB = dark ? 0xFFA8A296 : 0xFF5B5549;
        RULE = dark ? 0xFF6B665C : 0xFF2A2A2A;
        ACCENT = paper.color;

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(dark ? 0xFF0E0E0D : 0xFF5E5A52);      // the table the paper lies on
        addView(col, new LayoutParams(-1, -1));

        // the bar: ✕, the paper's name, page x of n, ◀ ▶
        LinearLayout bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(6), dp(6), dp(6), dp(6));
        TextView close = roundBtn("\u2715");
        close.setOnClickListener(v -> host.close());
        bar.addView(close, new LinearLayout.LayoutParams(dp(42), dp(42)));
        TextView name = new TextView(a);
        name.setText(Papers.flag(paper.country) + "  " + paper.name);
        name.setTextColor(0xFFFFFFFF);
        name.setTextSize(16);
        name.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setPadding(dp(10), 0, dp(6), 0);
        bar.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        pageLabel = new TextView(a);
        pageLabel.setTextColor(0xDDFFFFFF);
        pageLabel.setTextSize(13);
        pageLabel.setPadding(dp(6), 0, dp(8), 0);
        bar.addView(pageLabel);
        prevBtn = roundBtn("\u25C0");
        prevBtn.setOnClickListener(v -> turn(-1));
        nextBtn = roundBtn("\u25B6");
        nextBtn.setOnClickListener(v -> turn(1));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(42), dp(42));
        blp.setMargins(dp(4), 0, 0, 0);
        bar.addView(prevBtn, blp);
        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(dp(42), dp(42));
        blp2.setMargins(dp(6), 0, 0, 0);
        bar.addView(nextBtn, blp2);
        col.addView(bar);

        book = new FrameLayout(a);
        FrameLayout table = new FrameLayout(a);
        table.setPadding(dp(8), dp(2), dp(8), dp(10));
        table.addView(book, new LayoutParams(-1, -1));
        col.addView(table, new LinearLayout.LayoutParams(-1, 0, 1));


        int at = startArticle < 0 ? 0 : startArticle + 1;
        spread = wide();
        page = spread ? at - (at % 2) : at;
        showStill();
    }

    /** Two pages side by side on a wide screen (tablet in landscape, a foldable opened flat). */
    private boolean wide() {
        android.content.res.Configuration c = act.getResources().getConfiguration();
        return c.screenWidthDp >= 840 || (c.screenWidthDp >= 700 && c.screenWidthDp > c.screenHeightDp);
    }

    /** The screen was turned or resized: one page or two. */
    void refit() {
        boolean w = wide();
        if (w == spread || turning) return;
        spread = w;
        if (spread) page -= page % 2;
        showStill();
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
        String label;
        if (spread && page + 1 < total) label = "Pages " + (page + 1) + "\u2013" + (page + 2) + " of " + total;
        else label = "Page " + (page + 1) + " of " + total;
        pageLabel.setText(label);
        int step = spread ? 2 : 1;
        prevBtn.setAlpha(page > 0 ? 1f : 0.35f);
        nextBtn.setAlpha(page + step < total ? 1f : 0.35f);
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
            boolean rightEdge = x > w - dp(64) && page + (spread ? 2 : 1) < total;
            boolean leftEdge = x < dp(48) && page > 0;
            maybeDrag = (rightEdge || leftEdge) && y > 0 && y < book.getHeight();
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
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(PAPER);
        bg.setCornerRadius(dp(3));
        sheet.setBackground(bg);
        sheet.setElevation(dp(4));
        ScrollView sv = new ScrollView(act);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(16), dp(20), dp(18));
        sv.addView(col);
        sheet.addView(sv, new LayoutParams(-1, -1));
        if (i == 0) frontPage(col);
        else articlePage(col, items.get(i - 1), i);
        // the page number, at the foot like a printed page
        TextView foot = txt("\u2014 " + (i + 1) + " \u2014", 11.5f, SUB, false, false);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, dp(18), 0, 0);
        col.addView(foot);
        // a turned-up corner at the bottom right: tap it to turn the page
        TextView corner = new TextView(act);
        GradientDrawable cg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{PAPER, dark ? 0xFF3A3833 : 0xFFDCD5C3});
        cg.setCornerRadii(new float[]{dp(18), dp(18), 0, 0, 0, 0, 0, 0});
        corner.setBackground(cg);
        corner.setElevation(dp(6));
        corner.setText("\u25B6");
        corner.setTextColor(SUB);
        corner.setTextSize(11);
        corner.setGravity(Gravity.CENTER);
        LayoutParams clp = new LayoutParams(dp(38), dp(38));
        clp.gravity = Gravity.BOTTOM | Gravity.END;
        corner.setOnClickListener(v -> turn(1));
        if (i + 1 < total) sheet.addView(corner, clp);
        return sheet;
    }

    private void frontPage(LinearLayout col) {
        // masthead
        col.addView(rule(2));
        TextView mast = txt(paper.name, 34, INK, true, true);
        mast.setGravity(Gravity.CENTER);
        mast.setPadding(0, dp(8), 0, dp(6));
        mast.setLetterSpacing(0.01f);
        col.addView(mast);
        col.addView(rule(1));
        LinearLayout dateRow = new LinearLayout(act);
        dateRow.setPadding(0, dp(4), 0, dp(4));
        String pretty = Db.prettyDay(day);
        dateRow.addView(txt(pretty.toUpperCase(Locale.ENGLISH), 11, SUB, true, false), new LinearLayout.LayoutParams(0, -2, 1));
        dateRow.addView(txt(Papers.flag(paper.country) + " " + Papers.countryName(paper.country).toUpperCase(Locale.ENGLISH), 11, SUB, true, false));
        col.addView(dateRow);
        col.addView(rule(2));

        if (items.isEmpty()) {
            TextView none = txt("No articles of this paper are saved for this day.", 16, SUB, false, true);
            none.setPadding(0, dp(30), 0, 0);
            col.addView(none);
            return;
        }
        // the lead story: the first article that has a picture (or simply the first)
        int lead = 0;
        for (int k = 0; k < Math.min(items.size(), 8); k++) {
            if (!Media.split(items.get(k).pics).isEmpty()) { lead = k; break; }
        }
        Db.News n = items.get(lead);
        int leadPage = lead + 1;
        TextView kick = txt(section(n).toUpperCase(Locale.ENGLISH), 11.5f, ACCENT, true, false);
        kick.setPadding(0, dp(14), 0, dp(2));
        col.addView(kick);
        TextView h = txt(n.title, 26, INK, true, true);
        h.setLineSpacing(0, 1.05f);
        h.setOnClickListener(v -> turnTo(leadPage));
        col.addView(h);
        addPicture(col, n);
        List<String> ps = n.pointList();
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < Math.min(2, ps.size()); k++) {
            if (sb.length() > 0) sb.append("\n\n");
            sb.append(ps.get(k));
        }
        if (sb.length() > 0) col.addView(body(sb.toString(), true));
        TextView cont = txt("Continued on page " + (leadPage + 1) + "  \u25B6", 13, ACCENT, true, false);
        cont.setPadding(0, dp(8), 0, dp(6));
        cont.setOnClickListener(v -> turnTo(leadPage));
        col.addView(cont);

        // inside today: every other article, with its page number
        col.addView(rule(2));
        TextView inside = txt("INSIDE TODAY", 13, INK, true, false);
        inside.setLetterSpacing(0.15f);
        inside.setPadding(0, dp(8), 0, dp(4));
        col.addView(inside);
        col.addView(rule(1));
        for (int k = 0; k < items.size(); k++) {
            if (k == lead) continue;
            Db.News m = items.get(k);
            int pg = k + 1;
            LinearLayout row = new LinearLayout(act);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(7), 0, dp(7));
            LinearLayout txts = new LinearLayout(act);
            txts.setOrientation(LinearLayout.VERTICAL);
            txts.addView(txt(section(m).toUpperCase(Locale.ENGLISH), 10, ACCENT, true, false));
            TextView t = txt(m.title, 15, INK, true, true);
            t.setMaxLines(3);
            txts.addView(t);
            row.addView(txts, new LinearLayout.LayoutParams(0, -2, 1));
            TextView num = txt("p. " + (pg + 1), 13, SUB, true, false);
            num.setPadding(dp(10), 0, 0, 0);
            row.addView(num);
            row.setOnClickListener(v -> turnTo(pg));
            col.addView(row);
            View thin = rule(1);
            thin.setAlpha(0.25f);
            col.addView(thin);
        }
    }

    private void articlePage(LinearLayout col, Db.News n, int i) {
        // running head: paper · date, like the top of a printed page
        LinearLayout head = new LinearLayout(act);
        head.addView(txt(paper.name, 11.5f, INK, true, true), new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(txt(Db.prettyDay(n.day), 11, SUB, false, false));
        col.addView(head);
        col.addView(rule(1));
        TextView kick = txt(section(n).toUpperCase(Locale.ENGLISH), 11.5f, ACCENT, true, false);
        kick.setLetterSpacing(0.08f);
        kick.setPadding(0, dp(14), 0, dp(4));
        col.addView(kick);
        TextView h = txt(n.title, 25, INK, true, true);
        h.setLineSpacing(0, 1.06f);
        col.addView(h);
        String when = new SimpleDateFormat("EEE, d MMM yyyy \u2022 h:mm a", Locale.ENGLISH).format(new Date(n.time));
        TextView by = txt(when, 12, SUB, false, false);
        by.setPadding(0, dp(6), 0, dp(4));
        col.addView(by);
        addPicture(col, n);
        List<String> ps = n.pointList();
        if (ps.isEmpty()) {
            TextView w = txt("This article's text is not saved yet. Tap \u201COpen article\u201D to bring it in.", 15, SUB, false, true);
            w.setPadding(0, dp(12), 0, 0);
            col.addView(w);
        } else {
            col.addView(body(String.join("\n\n", ps), true));
        }
        if (n.checked.contains("only this part")) {
            TextView paid = txt("The newspaper gives only this part for free.", 12.5f, SUB, false, false);
            paid.setTypeface(Typeface.create(Typeface.SERIF, Typeface.ITALIC));
            paid.setPadding(0, dp(8), 0, 0);
            col.addView(paid);
        }
        TextView open = txt("Open article (words, star, share)  \u2197", 13, ACCENT, true, false);
        open.setPadding(0, dp(14), 0, 0);
        open.setOnClickListener(v -> host.openArticle(n.id));
        col.addView(open);
    }

    private void addPicture(LinearLayout col, Db.News n) {
        List<String[]> pics = Media.split(n.pics);
        if (pics.isEmpty()) return;
        String[] p = pics.get(0);
        LinearLayout w = new LinearLayout(act);
        w.setOrientation(LinearLayout.VERTICAL);
        w.setPadding(0, dp(10), 0, dp(4));
        ImageView iv = new ImageView(act);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setMaxHeight(dp(300));
        iv.setMinimumHeight(dp(150));
        iv.setBackgroundColor(dark ? 0xFF2A2925 : 0xFFE9E3D3);
        w.addView(iv, new LinearLayout.LayoutParams(-1, dp(220)));
        if (p.length > 1 && !p[1].isEmpty()) {
            TextView cap = txt(p[1], 12, SUB, false, true);
            cap.setTypeface(Typeface.create(Typeface.SERIF, Typeface.ITALIC));
            cap.setPadding(0, dp(4), 0, 0);
            w.addView(cap);
        }
        col.addView(w);
        Pics.load(act, iv, p[0], () -> w.setVisibility(GONE));
        iv.setOnClickListener(v -> Pics.view(act, p[0], p.length > 1 ? p[1] : ""));
    }

    /** Newspaper text: serif, justified, with a large first letter. */
    private TextView body(String s, boolean dropCap) {
        TextView t = new TextView(act);
        t.setTextColor(INK);
        t.setTextSize(16.5f);
        t.setTypeface(Typeface.SERIF);
        t.setLineSpacing(0, 1.32f);
        t.setTextIsSelectable(true);
        t.setPadding(0, dp(10), 0, 0);
        if (Build.VERSION.SDK_INT >= 26) t.setJustificationMode(android.text.Layout.JUSTIFICATION_MODE_INTER_WORD);
        if (dropCap && s.length() > 1) {
            SpannableString ss = new SpannableString(s);
            ss.setSpan(new RelativeSizeSpan(2.3f), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            ss.setSpan(new StyleSpan(Typeface.BOLD), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            t.setText(ss);
        } else {
            t.setText(s);
        }
        return t;
    }

    private String section(Db.News n) {
        String s = n.checked == null ? "" : n.checked.split(" \u2022 ")[0].trim();
        return s.isEmpty() ? "News" : s;
    }

    private View rule(int thick) {
        View v = new View(act);
        v.setBackgroundColor(RULE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(thick) / 2));
        lp.setMargins(0, dp(2), 0, dp(2));
        v.setLayoutParams(lp);
        return v;
    }

    private TextView txt(String s, float sp, int color, boolean bold, boolean serif) {
        TextView t = new TextView(act);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.create(serif ? Typeface.SERIF : Typeface.SANS_SERIF, bold ? Typeface.BOLD : Typeface.NORMAL));
        return t;
    }

    private TextView roundBtn(String glyph) {
        TextView b = new TextView(act);
        b.setText(glyph);
        b.setTextColor(0xFFFFFFFF);
        b.setTextSize(15);
        b.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(0x33FFFFFF);
        b.setBackground(g);
        return b;
    }

    private int dp(float v) {
        return Math.round(v * dens);
    }

    /** Sorts one day's articles the way the paper is laid out: by its sections, front page first. */
    static List<Db.News> arrange(Papers.Paper p, List<Db.News> day) {
        List<Db.News> out = new ArrayList<>(day);
        java.util.Collections.sort(out, (a, b) -> {
            int sa = sectionIndex(p, a), sb = sectionIndex(p, b);
            if (sa != sb) return Integer.compare(sa, sb);
            return Long.compare(b.time, a.time);
        });
        return out;
    }

    private static int sectionIndex(Papers.Paper p, Db.News n) {
        String s = n.checked == null ? "" : n.checked.split(" \u2022 ")[0].trim();
        for (int i = 0; i < p.sections.length; i++) if (p.sections[i][0].equalsIgnoreCase(s)) return i;
        return p.sections.length;
    }

}
